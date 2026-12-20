#![allow(non_camel_case_types)]

use so2_evdev::{
    boost_realtime_priority, clamp_f, clamp_i, discover_touchscreen, drop_background_priority, is_point_in_aim_zone,
    last_errno, monotonic_ms, monotonic_us, query_current_slot, wait_until_fingers_released, InputEvent, PendingKey, PollFd,
    SlotState, ABS_MT_POSITION_X, ABS_MT_POSITION_Y, ABS_MT_PRESSURE, ABS_MT_SLOT,
    ABS_MT_TOUCH_MAJOR, ABS_MT_TRACKING_ID, ABS_MT_WIDTH_MAJOR, CLOCK_MONOTONIC, EAGAIN, EINTR, EVIOCGRAB, EVIOCSCLOCKID, EV_ABS, EV_KEY, EV_SYN,
    O_NONBLOCK, O_RDONLY, O_RDWR, POLLERR, POLLHUP, POLLIN, POLLNVAL, SIGHUP, SIGINT, SIGPIPE,
    SIGTERM, SIGUSR1, SIG_IGN, BTN_TOOL_FINGER, BTN_TOUCH, SYN_DROPPED, SYN_MT_REPORT, SYN_REPORT,
};
use so2_ipc_cfg::{
    build_stat_json, unlink_file, verify_host_libso2, verify_launch_token, write_pid_file, write_status_json,
    LiveConfigWatcher, RelayTuningConfig, TelemetrySnapshot, CLONE_NAME, pid_path,
};
use so2_fortress_rt::{current_uid, decode_rt_str, harden_process_anti_dump, is_relay_being_traced, set_worker_comm_name};
use so2_pulse_guard::{apply_pulse_degrade, should_halt_on_pulse_loss};
use so2_trap_matrix::evaluate_trap_matrix;
use so2_snap_dsp::{process_razor_delta, settle_exact_remainder};
use so2_uinput::{
    create_uinput_clone, destroy_uinput_clone, emit_cached_aux, emit_down_aux, ensure_slot, push_brake_anchor,
    release_all_slots, FrameBatch,
};
use std::env;
use std::ffi::{c_int, CString};
use std::io::{self, BufRead};
use std::mem::size_of;
use std::process::Command;
use std::sync::atomic::{AtomicBool, AtomicI32, AtomicU32, AtomicU8, Ordering};
use std::thread;
use std::time::Duration;

// POSIX syscalls provided directly via audited `libc` crate.

static G_STOP: AtomicBool = AtomicBool::new(false);
static G_RELOAD_CFG: AtomicBool = AtomicBool::new(false);
static G_SURFACE_ROT: AtomicU8 = AtomicU8::new(0); // Default ROTATION_90 (standard landscape shooter hold)
static G_GAME_ACTIVE: AtomicBool = AtomicBool::new(false);
static G_SRC_FD: AtomicI32 = AtomicI32::new(-1);
static G_GAME_AWARE_ENABLED: AtomicBool = AtomicBool::new(false);
static G_FINGERS_DOWN: AtomicI32 = AtomicI32::new(0);
static G_TOUCH_EPOCH: AtomicU32 = AtomicU32::new(0);
static G_MONITOR_NEEDED: AtomicBool = AtomicBool::new(true);

extern "C" fn on_stop_signal(_sig: c_int) {
    G_STOP.store(true, Ordering::Relaxed);
}

extern "C" fn on_reload_signal(_sig: c_int) {
    G_RELOAD_CFG.store(true, Ordering::Relaxed);
}

fn notify_parent(pipe_fd: c_int, js: &str) {
    if pipe_fd >= 0 {
        unsafe {
            libc::write(pipe_fd, js.as_ptr().cast(), js.len());
            libc::close(pipe_fd);
        }
    }
}

fn is_target_game_window(line_lower: &str) -> bool {
    line_lower.contains("axlebolt")
        || line_lower.contains("standoff")
        || line_lower.contains("standleo")
        || line_lower.contains("standknife")
        || line_lower.contains("standrise")
        || line_lower.contains("standchill")
        || line_lower.contains("privatka")
        || line_lower.contains("unityplayer")
}

fn is_in_lower_right_aim_box(
    x: i32,
    y: i32,
    min_x: i32,
    max_x: i32,
    min_y: i32,
    max_y: i32,
    rot: u8,
) -> bool {
    let sx = (max_x - min_x).max(1) as f32;
    let sy = (max_y - min_y).max(1) as f32;
    let nx = ((x - min_x) as f32 / sx).clamp(0.0, 1.0);
    let ny = ((y - min_y) as f32 / sy).clamp(0.0, 1.0);

    // Map raw touch coordinates to normalized landscape screen (0..1 left->right, 0..1 top->bottom)
    let (screen_x, screen_y) = if sx <= sy {
        match rot & 3 {
            1 => (ny, 1.0 - nx), // ROTATION_90
            3 => (1.0 - ny, nx), // ROTATION_270
            _ => return false,   // Portrait: never intercept
        }
    } else {
        match rot & 3 {
            0 => (nx, ny),             // Natural-landscape tablet ROTATION_0
            2 => (1.0 - nx, 1.0 - ny), // Natural-landscape tablet ROTATION_180
            _ => return false,
        }
    };

    // Full right-hand aim area (supports both thumb and 3/4-finger claw; left joystick stays 1:1)
    screen_x >= 0.30 && screen_x <= 1.0 && screen_y >= 0.0 && screen_y <= 1.0
}

fn is_non_game_window(line_lower: &str) -> bool {
    line_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0xa1, 0xc2, 0x88, 0xfe, 0x8f, 0x7e, 0x64, 0x78], 0x69, 0x04))
        || line_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0x0f, 0x8b, 0xa0, 0x01, 0x88, 0xfb, 0xf3, 0x8d, 0xa3], 0x33, 0x8f))
        || line_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0x75, 0x4f, 0xb0, 0xfc, 0x79, 0x2e, 0x1e, 0xad, 0x36], 0x5b, 0x09))
        || line_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0x5d, 0x2b, 0x5a, 0xc5, 0xe1, 0xe5, 0x5e, 0x9d, 0xf6], 0x1d, 0x06))
        || line_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0xed, 0xba, 0xcf, 0x32, 0x3c, 0x6e, 0xac, 0x4b], 0x1b, 0x80))
        || line_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0x56, 0xfb, 0x7c, 0x65, 0x4e, 0xc7, 0x0d, 0x44, 0x1f, 0x84, 0x01, 0x80, 0xc6, 0x77, 0x26, 0xe3, 0x72, 0x01, 0xcf, 0x2d], 0x71, 0xd7))
        || line_lower.contains(&decode_rt_str(&[0x9f, 0x48, 0x6f, 0x43, 0x3c, 0xd6, 0xf2, 0x9c, 0x54, 0x60, 0x18, 0x21, 0x9e, 0xe8, 0xa9, 0x13], 0xa7))
        || line_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0x1a, 0xb5, 0xc5, 0xa5, 0xe4, 0x4d, 0x0e, 0x90, 0xb8, 0x74, 0x8e], 0xc0, 0x40))
        || line_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0x3b, 0xf6, 0xe1, 0x6b, 0x71, 0x02], 0x99, 0x9f))
        || line_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0xb5, 0x34, 0x48, 0x1d, 0xd1, 0x35, 0x63, 0xab], 0xc1, 0x98))
        || line_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0xf7, 0xc2, 0x1a, 0x7e, 0x73, 0x45, 0xaf, 0x07], 0x1c, 0xfa))
        || line_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0x71, 0x75, 0xf6, 0x0e, 0xad, 0xfc, 0x01, 0x91, 0xb4], 0x2e, 0x63))
        || line_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0x7d, 0xa3, 0x5d, 0xa6, 0x67, 0x82], 0x24, 0x56))
        || line_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0x7f, 0x59, 0xbc, 0x16, 0x88, 0x27, 0xb7], 0x33, 0xb5))
        || line_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0x12, 0x63, 0x63, 0x4d, 0x88, 0x68], 0x45, 0x5b))
}

/// Low-priority background monitor for SurfaceOrientation (Aim-Zone Split) & Game-Aware Mode.
/// Never runs while fingers are touching the screen (zero gunfight interference!).
fn parse_rotation_token(line: &str) -> Option<u8> {
    if line.contains("ROTATION_90") {
        return Some(1);
    }
    if line.contains("ROTATION_270") {
        return Some(3);
    }
    if line.contains("ROTATION_180") {
        return Some(2);
    }
    if line.contains("ROTATION_0") {
        return Some(0);
    }
    for key in [
        "SurfaceOrientation:",
        "mCurrentRotation=",
        "mCurrentOrientation=",
        "currentRotation=",
        "mRotation=",
        "rotation=",
    ] {
        if let Some(pos) = line.find(key) {
            let rest = line[pos + key.len()..].trim();
            if let Some(ch) = rest.chars().next() {
                if let Some(d) = ch.to_digit(10) {
                    return Some((d & 3) as u8);
                }
            }
        }
    }
    None
}

fn parse_landscape_from_cur_size(line: &str) -> Option<bool> {
    let pos = line.find("cur=")?;
    let rest = &line[pos + 4..];
    let tok = rest.split_whitespace().next()?;
    let (ws, hs) = tok.split_once('x')?;
    let w = ws.parse::<i32>().ok()?;
    let h = hs.parse::<i32>().ok()?;
    if w > 0 && h > 0 && w != h {
        Some(w > h)
    } else {
        None
    }
}

fn spawn_display_and_game_monitor(natural_landscape: bool) {
    let _ = thread::Builder::new()
        .name("hwc-vsync".to_string())
        .spawn(move || {
            drop_background_priority();
            let mut first_run = true;
            let mut deferred_by_finger = false;
            let mut last_rot: u8 = G_SURFACE_ROT.load(Ordering::Relaxed);
            let mut last_landscape_rot: u8 = 1;
            while !G_STOP.load(Ordering::Relaxed) {
                if !first_run {
                    let is_active = G_GAME_ACTIVE.load(Ordering::Relaxed) && ((last_rot & 1) == 1);
                    let target_ticks: u8 = if deferred_by_finger {
                        2  // 0.4s retry once fingers lift
                    } else if is_active {
                        8  // 1.6s calm check while playing
                    } else {
                        4  // 0.8s fast pickup when entering/leaving game or keyboard
                    };
                    for _ in 0..target_ticks {
                        if G_STOP.load(Ordering::Relaxed) {
                            return;
                        }
                        thread::sleep(Duration::from_millis(200));
                    }
                }
                first_run = false;
                if G_STOP.load(Ordering::Relaxed) {
                    break;
                }
                if !G_MONITOR_NEEDED.load(Ordering::Relaxed) {
                    deferred_by_finger = false;
                    continue;
                }
                if G_FINGERS_DOWN.load(Ordering::Relaxed) > 0 {
                    deferred_by_finger = true;
                    continue;
                }
                deferred_by_finger = false;

                let _ = G_GAME_AWARE_ENABLED.load(Ordering::Relaxed);
                let mon_cmd = r#"dumpsys input 2>/dev/null | grep -m1 "SurfaceOrientation:"; dumpsys window displays 2>/dev/null | grep -E "mCurrentRotation=|cur=[0-9]+x[0-9]+" | head -n 10; dumpsys input_method 2>/dev/null | grep -m1 "mInputShown="; dumpsys activity activities 2>/dev/null | grep -E "topResumedActivity|mResumedActivity" | head -n 4; dumpsys window 2>/dev/null | grep -E "mCurrentFocus|mFocusedApp" | head -n 4"#;
                let out = Command::new("sh").args(["-c", mon_cmd]).output();
                if let Ok(o) = out {
                    let text = String::from_utf8_lossy(&o.stdout);
                    let mut ime_shown = false;
                    let mut current_focus_game = false;
                    let mut current_focus_non_game = false;
                    let mut focused_app_game = false;
                    let mut top_resumed_game = false;
                    let mut shade_open = false;
                    let mut rot_from_input: Option<u8> = None;
                    let mut rot_from_token: Option<u8> = None;
                    let mut cur_is_landscape: Option<bool> = None;

                    for raw_line in text.lines() {
                        let line = raw_line.trim();
                        if line.contains("mInputShown=true") {
                            ime_shown = true;
                        }
                        if rot_from_input.is_none() && line.contains("SurfaceOrientation:") {
                            rot_from_input = parse_rotation_token(line);
                        }
                        if cur_is_landscape.is_none() {
                            if let Some(ls) = parse_landscape_from_cur_size(line) {
                                cur_is_landscape = Some(ls);
                            }
                        }
                        if rot_from_token.is_none() && line.contains("mCurrentRotation=") {
                            rot_from_token = parse_rotation_token(line);
                        }
                        let low = line.to_ascii_lowercase();
                        if line.contains("topResumedActivity") || line.contains("mResumedActivity") {
                            if is_target_game_window(&low) {
                                top_resumed_game = true;
                            }
                        } else if line.contains("mCurrentFocus") {
                            if low.contains("notificationshade") || low.contains("statusbar") {
                                shade_open = true;
                            } else if is_target_game_window(&low) {
                                current_focus_game = true;
                            } else if is_non_game_window(&low) {
                                current_focus_non_game = true;
                            }
                        } else if line.contains("mFocusedApp") {
                            if is_target_game_window(&low) {
                                focused_app_game = true;
                            }
                        }
                    }

                    let is_rot_land = |r: u8| -> bool {
                        if natural_landscape { (r & 1) == 0 } else { (r & 1) == 1 }
                    };
                    let best_rot_token = rot_from_input.or(rot_from_token);
                    let resolved_rot = match (cur_is_landscape, best_rot_token) {
                        (Some(false), Some(r)) if !is_rot_land(r) => r,
                        (Some(false), _) => if natural_landscape { 1u8 } else { 0u8 },
                        (Some(true), Some(r)) if is_rot_land(r) => r,
                        (Some(true), _) => if is_rot_land(last_landscape_rot) { last_landscape_rot } else if natural_landscape { 0u8 } else { 1u8 },
                        (None, Some(r)) => r,
                        (None, None) => last_rot,
                    };
                    if is_rot_land(resolved_rot) {
                        last_landscape_rot = resolved_rot;
                    }
                    last_rot = resolved_rot;
                    G_SURFACE_ROT.store(resolved_rot, Ordering::Relaxed);

                    let saw_focus_info = current_focus_game || current_focus_non_game || focused_app_game || top_resumed_game;
                    let active_now = !ime_shown
                        && !shade_open
                        && is_rot_land(resolved_rot)
                        && !current_focus_non_game
                        && (current_focus_game || top_resumed_game || focused_app_game || !saw_focus_info);
                    G_GAME_ACTIVE.store(active_now, Ordering::Relaxed);
                }
            }
        });
}

fn open_and_grab_source(path: &str) -> (c_int, bool) {
    let Ok(cpath) = CString::new(path) else {
        return (-1, false);
    };
    let fd = unsafe { libc::open(cpath.as_ptr(), O_RDONLY | O_NONBLOCK) };
    if fd < 0 {
        return (-1, false);
    }
    wait_until_fingers_released(fd, 280);
    if unsafe { libc::ioctl(fd, (EVIOCGRAB) as _, 1 as c_int) } < 0 {
        unsafe { libc::close(fd); }
        return (-2, false);
    }
    // v295 SENS-1 Fix: Verify EVIOCSCLOCKID return code so CLOCK_REALTIME never mixes with CLOCK_MONOTONIC!
    let clk_id: c_int = CLOCK_MONOTONIC as c_int;
    let mono_ok = unsafe { libc::ioctl(fd, (EVIOCSCLOCKID) as _, &clk_id) } == 0;
    (fd, mono_ok)
}

fn run_relay_loop(is_razor_mode: bool, mut notify_pipe_write_fd: c_int, host_lib_path: &str) -> i32 {
    unsafe {
        libc::signal(SIGTERM, on_stop_signal as libc::sighandler_t);
        libc::signal(SIGINT, on_stop_signal as libc::sighandler_t);
        libc::signal(SIGHUP, SIG_IGN);
        libc::signal(SIGUSR1, on_reload_signal as libc::sighandler_t);
        libc::signal(SIGPIPE, SIG_IGN);
    }
    // v133 CRITICAL FIX: Verify own SO2L89 trailer & host libso2.so BEFORE PR_SET_DUMPABLE=0!
    // Setting PR_SET_DUMPABLE=0 first turns /proc/self/exe root:root -> EACCES under Shizuku uid=2000!
    let mut host_lib_tampered = !verify_host_libso2(host_lib_path);
    // Strict privilege gate: only execute under authorized Shizuku (2000) or root (0)
    let uid = current_uid();
    if uid != 0 && uid != 2000 {
        std::process::exit(11);
    }
    let is_miui_panel = host_lib_path.to_ascii_lowercase().contains("xiaomi") || std::path::Path::new("/system/etc/device_features").exists();
    set_worker_comm_name(is_miui_panel);
    harden_process_anti_dump();
    std::panic::set_hook(Box::new(|_| {
        let fd = G_SRC_FD.swap(-1, Ordering::SeqCst);
        if fd >= 0 {
            unsafe {
                libc::ioctl(fd, (EVIOCGRAB) as _, 0 as c_int);
                libc::close(fd);
            }
        }
    }));
    boost_realtime_priority();

    let mode_name = if is_razor_mode {
        so2_fortress_rt::decode_rt_str2(&[0x50, 0x82, 0x6f, 0x30, 0x47, 0xd2], 0xc6, 0x22)
    } else {
        so2_fortress_rt::decode_rt_str2(&[0xba, 0x7d, 0x48, 0x12, 0x73, 0x3e], 0x96, 0x57)
    };

    let mut cfg = RelayTuningConfig::default();
    let mut cfg_watcher = LiveConfigWatcher::new();
    cfg_watcher.poll_reload(true, &mut cfg);
    G_MONITOR_NEEDED.store(is_razor_mode, Ordering::Relaxed);

    let mut dev = discover_touchscreen();
    if !dev.valid {
        unsafe { libc::usleep(60_000); }
        dev = discover_touchscreen();
    }
    if !dev.valid {
        let js = build_stat_json(&TelemetrySnapshot {
            ok: false,
            status: &so2_fortress_rt::decode_rt_str2(&[0xd5, 0xd2, 0x61, 0xe6, 0x1d, 0x4a], 0xf6, 0xa1),
            mode_name: &mode_name,
            preset_id: cfg.preset_id,
            node: "",
            events: 0,
            chunks_sent: 0,
            jerks_fired: 0,
            brakes_fired: 0,
            spikes_blocked: 0,
            palms_blocked: 0,
            reconnects: 0,
            hw_hz: 0,
            surface_rot: G_SURFACE_ROT.load(Ordering::Relaxed),
            game_active: true,
            strict_1x: cfg.strict_1x_distance,
            degraded: cfg.degrade_trap,
            cfg_reloads: cfg_watcher.reload_count,
            err_msg: &so2_fortress_rt::decode_rt_str2(&[0x42, 0x29, 0x3a, 0x44, 0xf1, 0x03], 0x92, 0x2e),
        });
        write_status_json(&js);
        notify_parent(notify_pipe_write_fd, &js);
        return 2;
    }

    let src_cpath = CString::new(dev.path.as_str()).unwrap();
    let mut src_fd = unsafe { libc::open(src_cpath.as_ptr(), O_RDONLY | O_NONBLOCK) };
    if src_fd < 0 {
        let js = build_stat_json(&TelemetrySnapshot {
            ok: false,
            status: &so2_fortress_rt::decode_rt_str2(&[0x16, 0x80, 0x17, 0xf6, 0x34, 0x77], 0x54, 0x2f),
            mode_name: &mode_name,
            preset_id: cfg.preset_id,
            node: &dev.path,
            events: 0,
            chunks_sent: 0,
            jerks_fired: 0,
            brakes_fired: 0,
            spikes_blocked: 0,
            palms_blocked: 0,
            reconnects: 0,
            hw_hz: 0,
            surface_rot: G_SURFACE_ROT.load(Ordering::Relaxed),
            game_active: true,
            strict_1x: cfg.strict_1x_distance,
            degraded: cfg.degrade_trap,
            cfg_reloads: cfg_watcher.reload_count,
            err_msg: &so2_fortress_rt::decode_rt_str2(&[0x71, 0x5a, 0xb4, 0xfe, 0xdd, 0xc1], 0x87, 0x2f),
        });
        write_status_json(&js);
        notify_parent(notify_pipe_write_fd, &js);
        return 3;
    }

    let clone_label: String = if !dev.name.is_empty() { dev.name.clone() } else if !dev.oem_clone_name.is_empty() { dev.oem_clone_name.to_string() } else { CLONE_NAME.to_string() };
    let ufd = create_uinput_clone(src_fd, &mut dev, &clone_label);
    if ufd < 0 {
        unsafe { libc::close(src_fd); }
        let js = build_stat_json(&TelemetrySnapshot {
            ok: false,
            status: &so2_fortress_rt::decode_rt_str2(&[0x81, 0xb3, 0x2e, 0xaf, 0xe6, 0x34], 0xfa, 0x6f),
            mode_name: &mode_name,
            preset_id: cfg.preset_id,
            node: &dev.path,
            events: 0,
            chunks_sent: 0,
            jerks_fired: 0,
            brakes_fired: 0,
            spikes_blocked: 0,
            palms_blocked: 0,
            reconnects: 0,
            hw_hz: 0,
            surface_rot: G_SURFACE_ROT.load(Ordering::Relaxed),
            game_active: true,
            strict_1x: cfg.strict_1x_distance,
            degraded: cfg.degrade_trap,
            cfg_reloads: cfg_watcher.reload_count,
            err_msg: &so2_fortress_rt::decode_rt_str2(&[0xa8, 0x31, 0x2d, 0xbd, 0x05, 0x37], 0x9f, 0x16),
        });
        write_status_json(&js);
        notify_parent(notify_pipe_write_fd, &js);
        return 4;
    }

    unsafe { libc::usleep(45_000); }
    wait_until_fingers_released(src_fd, 280);

    let init_clk_id: c_int = CLOCK_MONOTONIC as c_int;
    let mut ev_uses_monotonic: bool = unsafe { libc::ioctl(src_fd, (EVIOCSCLOCKID) as _, &init_clk_id) } == 0;
    if unsafe { libc::ioctl(src_fd, (EVIOCGRAB) as _, 1 as c_int) } < 0 {
        destroy_uinput_clone(ufd);
        unsafe { libc::close(src_fd); }
        let js = build_stat_json(&TelemetrySnapshot {
            ok: false,
            status: &so2_fortress_rt::decode_rt_str2(&[0x85, 0x34, 0x9a, 0x41, 0xdb, 0x27], 0xbb, 0x95),
            mode_name: &mode_name,
            preset_id: cfg.preset_id,
            node: &dev.path,
            events: 0,
            chunks_sent: 0,
            jerks_fired: 0,
            brakes_fired: 0,
            spikes_blocked: 0,
            palms_blocked: 0,
            reconnects: 0,
            hw_hz: 0,
            surface_rot: G_SURFACE_ROT.load(Ordering::Relaxed),
            game_active: true,
            strict_1x: cfg.strict_1x_distance,
            degraded: cfg.degrade_trap,
            cfg_reloads: cfg_watcher.reload_count,
            err_msg: &so2_fortress_rt::decode_rt_str2(&[0x6c, 0x1a, 0xe2, 0x22, 0xca, 0x37], 0xef, 0xfa),
        });
        write_status_json(&js);
        notify_parent(notify_pipe_write_fd, &js);
        return 5;
    }

    G_SRC_FD.store(src_fd, Ordering::SeqCst);
    write_pid_file();
    let natural_landscape = (dev.max_x - dev.min_x) > (dev.max_y - dev.min_y);
    if is_razor_mode {
        spawn_display_and_game_monitor(natural_landscape);
    }

    let mut total_events: u64 = 0;
    let mut chunks_sent: u64 = 0;
    let mut jerks_fired: u64 = 0;
    let mut brakes_fired: u64 = 0;
    let mut spikes_blocked: u64 = 0;
    let mut palms_blocked: u64 = 0;
    let mut reconnects: u64 = 0;
    let mut primary_aim_slot: Option<usize> = None;

    let live_js = build_stat_json(&TelemetrySnapshot {
        ok: true,
        status: &so2_fortress_rt::decode_rt_str2(&[0xe1, 0x2e, 0x82, 0x95], 0xbd, 0x5e),
        mode_name: &mode_name,
        preset_id: cfg.preset_id,
        node: &dev.path,
        events: 0,
        chunks_sent: 0,
        jerks_fired: 0,
        brakes_fired: 0,
        spikes_blocked: 0,
        palms_blocked: 0,
        reconnects: 0,
        hw_hz: 120,
        surface_rot: G_SURFACE_ROT.load(Ordering::Relaxed),
        game_active: true,
        strict_1x: cfg.strict_1x_distance,
        degraded: cfg.degrade_trap,
        cfg_reloads: cfg_watcher.reload_count,
        err_msg: "",
    });
    write_status_json(&live_js);
    if notify_pipe_write_fd >= 0 {
        notify_parent(notify_pipe_write_fd, &live_js);
        notify_pipe_write_fd = -1;
    }

    let mut slots = [SlotState::default(); 16];
    let init_tm = clamp_i(5, dev.touch_major_min, dev.touch_major_max);
    let init_pr = clamp_i(32, dev.pressure_min, dev.pressure_max);
    for sl in &mut slots {
        sl.real_x = dev.init_x;
        sl.real_y = dev.init_y;
        sl.last_touch_major = init_tm;
        sl.last_pressure = init_pr;
    }

    let mut cur_slot: usize = dev.init_slot;
    let mut last_emitted_slot: i32 = -1;
    let mut active_finger_count: i32 = 0;
    let mut virt_touch_down: bool = false;
    let mut next_virt_tid: i32 = 1;
    let mut proto_a_slot: usize = 0;
    let mut proto_a_seen = [false; 16];
    let mut last_stat_write_ms = monotonic_ms();
    let mut last_cfg_poll_ms = last_stat_write_ms;

    let mut hw_interval_ms: f32 = 8.0;
    let mut last_hw_syn_us: i64 = 0;
    let mut last_touch_mono_ms: i64 = 0;

    let mut short_span = (dev.max_x - dev.min_x).min(dev.max_y - dev.min_y).max(200);
    let calc_chunk = |span: i32, c: &RelayTuningConfig, cs: f32| -> f32 {
        if c.chunk_px >= 1.0 {
            return (c.chunk_px * cs).clamp(2.0 * cs, 40.0 * cs);
        }
        let min_c = (12.0 * cs).round() as i32;
        let max_c = (34.0 * cs).round() as i32;
        clamp_i(span / c.chunk_divisor.max(24), min_c.max(8), max_c.max(16)) as f32
    };
    let mut razor_chunk_px = calc_chunk(short_span, &cfg, dev.coord_scale);

    let mut evs = [InputEvent::default(); 2048];
    let mut batch = FrameBatch::new();
    let mut pending_keys = [PendingKey::default(); 64];
    let mut pending_key_count: usize = 0;

    // Outer Suspend/Resume Auto-Reconnect Loop
    while !G_STOP.load(Ordering::Relaxed) {
        let mut pfd = PollFd {
            fd: src_fd,
            events: POLLIN,
            revents: 0,
        };
        let mut need_reconnect = false;

        while !G_STOP.load(Ordering::Relaxed) {
            // v208 Anti-Overheat Smart Poll Timeout:
            // Hardware touches (POLLIN) ALWAYS wake poll() in <0.01ms regardless of timeout_ms!
            // Only use 14ms timeout when an aim-zone finger actively has pending brake/kinetic state.
            // Static movement joystick holds use 120ms, idle uses 350ms -> cuts CPU wakeups by 95%+!
            let rot_peek = G_SURFACE_ROT.load(Ordering::Relaxed);
            let land_peek = if natural_landscape { (rot_peek & 1) == 0 } else { (rot_peek & 1) == 1 };
            let fast_allowed = is_razor_mode && land_peek && G_GAME_ACTIVE.load(Ordering::Relaxed);
            let need_fast_timer = fast_allowed && active_finger_count > 0 && slots.iter().any(|st| {
                st.active && st.is_aim_slot && !st.virtually_lifted && (
                    st.pending_hard_brake
                        || st.need_pause_brake
                        || st.last_speed > 0.0
                        || st.lead_debt_x.abs() > 0.03
                        || st.lead_debt_y.abs() > 0.03
                        || st.accum_x.abs() >= 0.5
                        || st.accum_y.abs() >= 0.5
                )
            });
            let timeout_ms = if need_fast_timer {
                3
            } else if active_finger_count > 0 {
                120
            } else {
                350
            };
            let pr = unsafe { libc::poll(&mut pfd, 1 as _, timeout_ms) };
            let now_us = monotonic_us();
            let now_ms = now_us / 1000;

            let sig_reload = G_RELOAD_CFG.swap(false, Ordering::Relaxed);
            if sig_reload || (active_finger_count == 0 && (now_ms - last_cfg_poll_ms >= 2000)) {
                last_cfg_poll_ms = now_ms;
                if cfg_watcher.poll_reload(sig_reload, &mut cfg) {
                    if !cfg.dep_chain_ok { cfg.degrade_trap = true; }
                    if apply_pulse_degrade(cfg.server_pulse_ok, host_lib_tampered, &mut cfg.degrade_trap) {
                        G_STOP.store(true, Ordering::Relaxed);
                    }
                    razor_chunk_px = calc_chunk(short_span, &cfg, dev.coord_scale);
                    G_MONITOR_NEEDED.store(is_razor_mode, Ordering::Relaxed);
                    G_GAME_AWARE_ENABLED.store(cfg.game_aware, Ordering::Relaxed);
                    // cfg_reload_stat_sync
                    let est_hz_r = if hw_interval_ms > 0.5 { (1000.0 / hw_interval_ms).round() as u32 } else { 120 };
                    write_status_json(&build_stat_json(&TelemetrySnapshot {
                        ok: true,
                        status: &so2_fortress_rt::decode_rt_str2(&[0xe1, 0x2e, 0x82, 0x95], 0xbd, 0x5e),
                        mode_name: &mode_name,
                        preset_id: cfg.preset_id,
                        node: &dev.path,
                        events: total_events,
                        chunks_sent,
                        jerks_fired,
                        brakes_fired,
                        spikes_blocked,
                        palms_blocked,
                        reconnects,
                        hw_hz: est_hz_r,
                        surface_rot: G_SURFACE_ROT.load(Ordering::Relaxed),
                        game_active: G_GAME_ACTIVE.load(Ordering::Relaxed),
                        strict_1x: cfg.strict_1x_distance,
                        degraded: cfg.degrade_trap,
                        cfg_reloads: cfg_watcher.reload_count,
                        err_msg: "",
                    }));
                }
            }

            let cur_rot = G_SURFACE_ROT.load(Ordering::Relaxed);
            let in_landscape = if natural_landscape { (cur_rot & 1) == 0 } else { (cur_rot & 1) == 1 };
            let game_active = G_GAME_ACTIVE.load(Ordering::Relaxed);
            let effective_razor = is_razor_mode && in_landscape && game_active;

            // CRITICAL LONG-SWIPE FIX: Defer disk I/O & ELF integrity hashing until fingers are lifted!
            // Running 1MB disk reads + SHA-256 mid-swipe overflowed kernel evdev -> SYN_DROPPED -> dropped finger!
            if active_finger_count == 0 && (now_ms - last_stat_write_ms >= 2_000) && (last_touch_mono_ms <= 0 || (now_ms - last_touch_mono_ms) >= 400) {
                if is_relay_being_traced() { host_lib_tampered = true; }
                if should_halt_on_pulse_loss(cfg.server_pulse_ok) {
                    G_STOP.store(true, Ordering::Relaxed);
                }
                if evaluate_trap_matrix(host_lib_tampered) { host_lib_tampered = true; cfg.degrade_trap = true; }
                let est_hz = if hw_interval_ms > 0.5 {
                    (1000.0 / hw_interval_ms).round() as u32
                } else {
                    120
                };
                write_status_json(&build_stat_json(&TelemetrySnapshot {
                    ok: true,
                    status: &so2_fortress_rt::decode_rt_str2(&[0xe1, 0x2e, 0x82, 0x95], 0xbd, 0x5e),
                    mode_name: &mode_name,
                    preset_id: cfg.preset_id,
                    node: &dev.path,
                    events: total_events,
                    chunks_sent,
                    jerks_fired,
                    brakes_fired,
                    spikes_blocked,
                    palms_blocked,
                    reconnects,
                    hw_hz: est_hz,
                    surface_rot: cur_rot,
                    game_active,
                    strict_1x: cfg.strict_1x_distance,
                    degraded: cfg.degrade_trap,
                    cfg_reloads: cfg_watcher.reload_count,
                    err_msg: "",
                }));
                last_stat_write_ms = now_ms;
            }

            // Service scheduled 2ms-spaced hard brakes + real finger-pause stops (Aim Zone slots only!)
            if effective_razor && active_finger_count > 0 {
                // v289: Must comfortably exceed slow micro-aim packet gaps (~30ms) so holding/tracking slowly
                // NEVER triggers a false pause reset or cold-start launch surge!
                let base_min_pause = dev.max_pause_ms.max(42.0);
                let pause_threshold_ms = if cfg.crisp_chunk_mode {
                    clamp_f(hw_interval_ms * 3.50, base_min_pause, 54.0) as i64
                } else {
                    clamp_f(hw_interval_ms * 3.80, 44.0, 58.0) as i64
                };
                let mut did_timer_emit = false;

                for s in 0..16 {
                    let sl = &mut slots[s];
                    if !sl.active || !sl.is_aim_slot {
                        continue;
                    }

                    if sl.pending_hard_brake && now_ms >= sl.hard_brake_due_ms {
                        push_brake_anchor(&mut batch, ufd, &dev, sl, s as i32, &mut last_emitted_slot);
                        sl.pending_hard_brake = false;
                        sl.need_pause_brake = false;
                        sl.last_speed = 0.0;
                        sl.prev_speed = 0.0;
                        sl.last_dx = 0.0;
                        sl.last_dy = 0.0;
                        brakes_fired += 1;
                        did_timer_emit = true;
                        continue;
                    }

                    if sl.virtually_lifted {
                        continue;
                    }

                    let chunk_flush_ms = cfg.max_hold_ms.clamp(3, 8);
                    if pr == 0 && sl.last_hw_move_ms > 0 && (now_ms - sl.last_hw_move_ms) >= chunk_flush_ms {
                        let (fx, fy) = (sl.accum_x.round() as i32, sl.accum_y.round() as i32);
                        if fx != 0 || fy != 0 {
                            sl.accum_x -= fx as f32; sl.accum_y -= fy as f32;
                            let nx = clamp_i(sl.virt_x + fx, dev.min_x + 1, dev.max_x - 1);
                            let ny = clamp_i(sl.virt_y + fy, dev.min_y + 1, dev.max_y - 1);
                            if nx != sl.virt_x || ny != sl.virt_y {
                                sl.virt_x = nx; sl.virt_y = ny; sl.last_emit_ms = now_ms;
                                ensure_slot(&mut batch, ufd, s as i32, &mut last_emitted_slot);
                                emit_cached_aux(&mut batch, ufd, sl);
                                batch.push(ufd, EV_ABS, ABS_MT_POSITION_X, nx);
                                batch.push(ufd, EV_ABS, ABS_MT_POSITION_Y, ny);
                                chunks_sent += 1; did_timer_emit = true;
                                if cfg.hard_brake && sl.boost_ema >= 300.0 {
                                    sl.pending_hard_brake = true; sl.hard_brake_due_ms = now_ms + 1; sl.boost_ema = 0.0;
                                }
                            }
                        }
                    }

                    if pr == 0 && sl.last_hw_move_ms > 0 && (now_ms - sl.last_hw_move_ms) >= pause_threshold_ms {
                        if sl.need_pause_brake || sl.last_speed > 0.0 || sl.inertia_vx != 0.0 || sl.inertia_vy != 0.0 || sl.boost_ema > 0.001 {
                            // v297 Zero-Loss Pause Reset: Reset velocity, heading, boost & debt WITHOUT discarding
                            // sub-pixel accum_x/y (fixes silent micro-aim pixel loss on slow tracking pauses!).
                            sl.need_pause_brake = false;
                            sl.last_speed = 0.0;
                            sl.prev_speed = 0.0;
                            sl.last_dx = 0.0;
                            sl.last_dy = 0.0;
                            sl.ema_vx = 0.0;
                            sl.ema_vy = 0.0;
                            sl.inertia_vx = 0.0;
                            sl.inertia_vy = 0.0;
                            sl.lead_debt_x = 0.0;
                            sl.lead_debt_y = 0.0;
                            sl.kalman_res_x = 0.0;
                            sl.kalman_res_y = 0.0;
                            sl.boost_ema = 0.0;
                            sl.last_spd_s = 0.0;
                            sl.last_hw_move_us = 0;
                            sl.v_intent_accum = 0.0;
                            sl.settle_start_ms = 0;
                            sl.smooth_dir_x = 0.0;
                            sl.smooth_dir_y = 0.0;
                            sl.tremor_flip_count = 0;
                        }
                    }

                    // v81 Virtual Idle-Lift (ONLY on confirmed aim-swipe fingers that moved >= 10 logical px -> never breaks static buttons!)
                    if pr == 0
                        && cfg.virtual_idle_lift_ms > 0
                        && !sl.pending_hard_brake
                        && sl.moved_once
                        && sl.last_hw_move_ms > 0
                        && sl.total_travel_px >= (4.0 * dev.coord_scale)
                        && (now_ms - sl.last_hw_move_ms) >= cfg.virtual_idle_lift_ms
                    {
                        sl.virtually_lifted = true;
                        sl.moved_once = false;
                        sl.need_pause_brake = false;
                        sl.last_speed = 0.0;
                        sl.prev_speed = 0.0;
                        sl.last_dx = 0.0;
                        sl.last_dy = 0.0;
                        sl.accum_x = 0.0;
                        sl.accum_y = 0.0;
                        sl.lead_debt_x = 0.0;
                        sl.lead_debt_y = 0.0;
                        sl.ema_vx = 0.0;
                        sl.ema_vy = 0.0;
                        sl.inertia_vx = 0.0;
                        sl.inertia_vy = 0.0;
                        sl.kalman_vx = 0.0;
                        sl.kalman_vy = 0.0;
                        sl.kalman_res_x = 0.0;
                        sl.kalman_res_y = 0.0;
                        sl.v_intent_accum = 0.0;
                        sl.boost_ema = 0.0;
                        sl.last_hw_move_us = 0;
                        sl.brake_until_ms = 0; // Zero clamp so next 0.11px move re-flicks instantly!
                        ensure_slot(&mut batch, ufd, s as i32, &mut last_emitted_slot);
                        batch.push(ufd, EV_ABS, ABS_MT_TRACKING_ID, -1);
                        did_timer_emit = true;
                    }
                }
                if did_timer_emit {
                    let any_virt = slots.iter().any(|st| st.active && !st.virtually_lifted);
                    if virt_touch_down && !any_virt {
                        batch.push(ufd, EV_KEY, BTN_TOUCH, 0);
                        if dev.has_btn_tool_finger {
                            batch.push(ufd, EV_KEY, BTN_TOOL_FINGER, 0);
                        }
                        virt_touch_down = false;
                    }
                    batch.flush(ufd, true);
                }
            }

            if pr == 0 {
                continue;
            }
            if pr < 0 {
                if last_errno() == EINTR {
                    continue;
                }
                need_reconnect = true;
                break;
            }
            if (pfd.revents & (POLLERR | POLLHUP | POLLNVAL)) != 0 {
                need_reconnect = true;
                break;
            }

            let n = unsafe {
                libc::read(
                    src_fd,
                    evs.as_mut_ptr().cast(),
                    evs.len() * size_of::<InputEvent>(),
                )
            };
            if n <= 0 {
                let err = last_errno();
                if err == EAGAIN || err == EINTR {
                    continue;
                }
                need_reconnect = true;
                break;
            }

            let count = (n as usize) / size_of::<InputEvent>();
            total_events += count as u64;

            for e in &evs[..count] {
                if e.type_ == EV_SYN && e.code == SYN_DROPPED {
                    batch.count = 0;
                    pending_key_count = 0;
                    release_all_slots(ufd, &mut slots, &mut last_emitted_slot);
                    last_emitted_slot = -1;
                    last_hw_syn_us = 0;
                    last_touch_mono_ms = now_ms;
                    active_finger_count = 0;
                    virt_touch_down = false;
                    proto_a_slot = 0;
                    proto_a_seen = [false; 16];
                    primary_aim_slot = None;
                    cur_slot = query_current_slot(src_fd, 0);
                    G_FINGERS_DOWN.store(0, Ordering::Relaxed);
                    continue;
                }

                if dev.is_protocol_a && e.type_ == EV_SYN && e.code == SYN_MT_REPORT {
                    let s = proto_a_slot.min(15);
                    if slots[s].pending_pos {
                        proto_a_seen[s] = true;
                        if !slots[s].active {
                            slots[s].pending_down = true;
                            next_virt_tid = if next_virt_tid >= 64000 { 1000 } else { next_virt_tid + 1 };
                            slots[s].pending_down_id = next_virt_tid;
                        }
                        proto_a_slot = (proto_a_slot + 1).min(15);
                        cur_slot = proto_a_slot;
                    }
                    continue;
                }

                if e.type_ == EV_ABS {
                    match e.code {
                        ABS_MT_SLOT => {
                            cur_slot = clamp_i(e.value, 0, 15) as usize;
                        }
                        ABS_MT_TRACKING_ID => {
                            let sl = &mut slots[cur_slot];
                            if e.value < 0 {
                                sl.pending_lift = true;
                            } else {
                                sl.pending_down = true;
                                sl.pending_down_id = e.value;
                                sl.pending_lift = false;
                                sl.pending_pos = true;
                            }
                        }
                        ABS_MT_POSITION_X => {
                            slots[cur_slot].real_x = clamp_i(e.value, dev.min_x, dev.max_x);
                            slots[cur_slot].pending_pos = true;
                        }
                        ABS_MT_POSITION_Y => {
                            slots[cur_slot].real_y = clamp_i(e.value, dev.min_y, dev.max_y);
                            slots[cur_slot].pending_pos = true;
                        }
                        ABS_MT_TOUCH_MAJOR => {
                            slots[cur_slot].last_touch_major = e.value;
                            slots[cur_slot].has_dirty_touch_major = true;
                        }
                        ABS_MT_WIDTH_MAJOR => {
                            slots[cur_slot].last_width_major = e.value;
                        }
                        ABS_MT_PRESSURE => {
                            slots[cur_slot].last_pressure = e.value;
                            slots[cur_slot].has_dirty_pressure = true;
                        }
                        _ => {}
                    }
                } else if e.type_ == EV_KEY {
                    if pending_key_count < pending_keys.len() {
                        pending_keys[pending_key_count] = PendingKey {
                            code: e.code,
                            value: e.value,
                        };
                        pending_key_count += 1;
                    }
                } else if e.type_ == EV_SYN && e.code == SYN_REPORT {
                    let ev_us = (e.time.tv_sec as i64)
                        .saturating_mul(1_000_000)
                        .saturating_add(e.time.tv_usec as i64);
                    let sample_us = if ev_uses_monotonic && ev_us > 0 { ev_us } else { now_us };
                    last_touch_mono_ms = now_ms;
                    if active_finger_count > 0 && last_hw_syn_us > 0 && sample_us > last_hw_syn_us {
                        let dt_us = sample_us - last_hw_syn_us;
                        if dt_us >= 1500 && dt_us <= 18_000 {
                            let dt_ms = (dt_us as f32) * 1e-3_f32;
                            hw_interval_ms = clamp_f(hw_interval_ms * 0.80 + dt_ms * 0.20, 2.0, 16.7);
                        }
                    }
                    last_hw_syn_us = sample_us;

                    if dev.is_protocol_a {
                        for s in 0..16 {
                            if slots[s].active && !proto_a_seen[s] {
                                slots[s].pending_lift = true;
                            }
                        }
                        proto_a_slot = 0;
                        cur_slot = 0;
                        proto_a_seen = [false; 16];
                    }

                    // STEP 1: Pre-lift exact remainder settlement for aim-zone fingers
                    if effective_razor {
                        let mut pre_lift_flushed = false;
                        for s in 0..16 {
                            let sl = &mut slots[s];
                            if sl.pending_lift && sl.active && sl.is_aim_slot && !sl.virtually_lifted {
                                if let Some((nx, ny)) = settle_exact_remainder(sl, &dev, cfg.strict_1x_distance, now_ms) {
                                    sl.virt_x = nx;
                                    sl.virt_y = ny;
                                    ensure_slot(&mut batch, ufd, s as i32, &mut last_emitted_slot);
                                    emit_cached_aux(&mut batch, ufd, sl);
                                    batch.push(ufd, EV_ABS, ABS_MT_POSITION_X, nx);
                                    batch.push(ufd, EV_ABS, ABS_MT_POSITION_Y, ny);
                                    chunks_sent += 1;
                                    pre_lift_flushed = true;
                                }
                            }
                        }
                        if pre_lift_flushed {
                            batch.flush(ufd, true);
                        }

                        // STEP 1B (v82 Bugfix #1): Atomic Virtual Re-Touch pre-pass BEFORE Step 2!
                        // Emits clean down-anchor frame with synced BTN_TOUCH without corrupting other slots' frames.
                        let mut pre_wake_flushed = false;
                        for s in 0..16 {
                            let sl = &mut slots[s];
                            if sl.active && sl.pending_pos && !sl.pending_lift && !sl.pending_down && sl.virtually_lifted {
                                let rdx = sl.real_x - sl.prev_real_x;
                                let rdy = sl.real_y - sl.prev_real_y;
                                let rmag = ((rdx * rdx + rdy * rdy) as f32).sqrt();
                                let wake_dz = (cfg.deadzone_px * dev.coord_scale).max(0.08 * dev.coord_scale);
                                if rmag >= wake_dz {
                                    sl.virtually_lifted = false;
                                    sl.moved_once = false;
                                    sl.virt_x = sl.prev_real_x;
                                    sl.virt_y = sl.prev_real_y;
                                    sl.down_x = sl.prev_real_x;
                                    sl.down_y = sl.prev_real_y;
                                    sl.down_ms = now_ms;
                                    sl.has_down = true;
                                    sl.tap_lock_broken = true;
                                    sl.anchor_broken = true;
                                    sl.last_hw_move_ms = now_ms;
                                    sl.last_hw_move_us = sample_us;
                                    sl.brake_until_ms = 0;
                                    next_virt_tid = if next_virt_tid >= 64000 { 1 } else { next_virt_tid + 1 };
                                    sl.virt_tid = next_virt_tid;
                                    ensure_slot(&mut batch, ufd, s as i32, &mut last_emitted_slot);
                                    batch.push(ufd, EV_ABS, ABS_MT_TRACKING_ID, sl.virt_tid);
                                    emit_down_aux(&mut batch, ufd, &dev, sl);
                                    batch.push(ufd, EV_ABS, ABS_MT_POSITION_X, sl.virt_x);
                                    batch.push(ufd, EV_ABS, ABS_MT_POSITION_Y, sl.virt_y);
                                    pre_wake_flushed = true;
                                }
                            }
                        }
                        if pre_wake_flushed {
                            if !virt_touch_down {
                                batch.push(ufd, EV_KEY, BTN_TOUCH, 1);
                                if dev.has_btn_tool_finger {
                                    batch.push(ufd, EV_KEY, BTN_TOOL_FINGER, 1);
                                }
                                virt_touch_down = true;
                            }
                            batch.flush(ufd, true);
                        }
                    }

                    // STEP 1C (v118 Multi-Touch Button Reliability Pre-Pass):
                    // 1) If a slot has BOTH pending_down AND pending_lift (ultra-fast claw tap), emit DOWN first!
                    // 2) If a slot gets pending_down while already active, close old tracking ID (-1) first!
                    {
                        let mut pre_reopen_flushed = false;
                        for s in 0..16 {
                            let sl = &mut slots[s];
                            if sl.pending_down && sl.active && !sl.virtually_lifted {
                                ensure_slot(&mut batch, ufd, s as i32, &mut last_emitted_slot);
                                batch.push(ufd, EV_ABS, ABS_MT_TRACKING_ID, -1);
                                sl.active = false;
                                if primary_aim_slot == Some(s) {
                                    primary_aim_slot = None;
                                }
                                if active_finger_count > 0 {
                                    active_finger_count -= 1;
                                    G_FINGERS_DOWN.store(active_finger_count, Ordering::Relaxed);
                                    G_TOUCH_EPOCH.fetch_add(1, Ordering::Relaxed);
                                }
                                pre_reopen_flushed = true;
                            }
                        }
                        if pre_reopen_flushed {
                            let any_virt = slots.iter().any(|st| st.active && !st.virtually_lifted);
                            if !any_virt && virt_touch_down {
                                batch.push(ufd, EV_KEY, BTN_TOUCH, 0);
                                if dev.has_btn_tool_finger {
                                    batch.push(ufd, EV_KEY, BTN_TOOL_FINGER, 0);
                                }
                                virt_touch_down = false;
                            }
                            batch.flush(ufd, true);
                        }

                        let mut fast_tap_flushed = false;
                        for s in 0..16 {
                            let sl = &mut slots[s];
                            if sl.pending_down && sl.pending_lift {
                                sl.pending_down = false;
                                next_virt_tid = if next_virt_tid >= 64000 { 1 } else { next_virt_tid + 1 };
                                sl.virt_tid = next_virt_tid;
                                sl.active = true;
                                sl.virtually_lifted = false;
                                sl.virt_x = sl.real_x;
                                sl.virt_y = sl.real_y;
                                active_finger_count += 1;
                                G_FINGERS_DOWN.store(active_finger_count, Ordering::Relaxed);
                                    G_TOUCH_EPOCH.fetch_add(1, Ordering::Relaxed);
                                ensure_slot(&mut batch, ufd, s as i32, &mut last_emitted_slot);
                                batch.push(ufd, EV_ABS, ABS_MT_TRACKING_ID, sl.virt_tid);
                                emit_down_aux(&mut batch, ufd, &dev, sl);
                                batch.push(ufd, EV_ABS, ABS_MT_POSITION_X, sl.virt_x);
                                batch.push(ufd, EV_ABS, ABS_MT_POSITION_Y, sl.virt_y);
                                fast_tap_flushed = true;
                            }
                        }
                        if fast_tap_flushed {
                            if !virt_touch_down {
                                batch.push(ufd, EV_KEY, BTN_TOUCH, 1);
                                if dev.has_btn_tool_finger {
                                    batch.push(ufd, EV_KEY, BTN_TOOL_FINGER, 1);
                                }
                                virt_touch_down = true;
                            }
                            batch.flush(ufd, true);
                        }
                    }

                    // STEP 2: Atomic MT Protocol B frame assembly
                    for s in 0..16 {
                        let other_virt = (0..16).any(|j| j != s && slots[j].active && !slots[j].virtually_lifted);
                        let sl = &mut slots[s];

                        if sl.pending_lift {
                            sl.pending_lift = false;
                            if primary_aim_slot == Some(s) {
                                primary_aim_slot = None;
                            }
                            let was_active = sl.active;
                            if was_active && active_finger_count > 0 {
                                active_finger_count -= 1;
                                G_FINGERS_DOWN.store(active_finger_count, Ordering::Relaxed);
                                G_TOUCH_EPOCH.fetch_add(1, Ordering::Relaxed);
                            }
                            let was_vlifted = sl.virtually_lifted;
                            sl.reset_keep_kernel_cache();
                            if was_active && !was_vlifted {
                                ensure_slot(&mut batch, ufd, s as i32, &mut last_emitted_slot);
                                batch.push(ufd, EV_ABS, ABS_MT_TRACKING_ID, -1);
                            }
                            continue;
                        }

                        if sl.pending_down {
                            let was_active = sl.active;
                            sl.reset_keep_kernel_cache();
                            next_virt_tid = if next_virt_tid >= 64000 { 1 } else { next_virt_tid + 1 };
                            let tid = next_virt_tid;
                            sl.virt_tid = tid;
                            if !was_active {
                                active_finger_count += 1;
                                G_FINGERS_DOWN.store(active_finger_count, Ordering::Relaxed);
                                    G_TOUCH_EPOCH.fetch_add(1, Ordering::Relaxed);
                            }
                            sl.active = true;
                            sl.has_down = true;
                            sl.prev_real_x = sl.real_x;
                            sl.virt_x = sl.real_x;
                            sl.prev_real_y = sl.real_y;
                            sl.virt_y = sl.real_y;
                            sl.down_x = sl.real_x;
                            sl.down_y = sl.real_y;
                            sl.down_ms = now_ms;
                            sl.tap_lock_broken = cfg.tap_lock_ms <= 0;
                            // v122 Zero-Lockout Touch Guarantee: NEVER swallow finger movement via palm cache!
                            sl.is_palm = false;
                            let in_aim = effective_razor && !sl.is_palm
                                && is_in_lower_right_aim_box(sl.real_x, sl.real_y, dev.min_x, dev.max_x, dev.min_y, dev.max_y, cur_rot);
                            // v255: Every finger in the active right half (landscape) / full screen (portrait) gets DSP cleanly!
                            // Static fire/scope/crouch buttons never generate MOVE drift, so camera finger is NEVER blocked by claw holds!
                            if in_aim {
                                sl.is_aim_slot = true;
                                if primary_aim_slot.is_none() {
                                    primary_aim_slot = Some(s);
                                }
                            } else {
                                sl.is_aim_slot = false;
                            }
                            if sl.is_palm {
                                palms_blocked += 1;
                            }
                            sl.last_emit_ms = now_ms;

                            ensure_slot(&mut batch, ufd, s as i32, &mut last_emitted_slot);
                            batch.push(ufd, EV_ABS, ABS_MT_TRACKING_ID, tid);
                            // ALWAYS emit non-zero TOUCH_MAJOR & PRESSURE on finger DOWN (fixes missed multi-touch buttons!)
                            emit_down_aux(&mut batch, ufd, &dev, sl);
                            batch.push(ufd, EV_ABS, ABS_MT_POSITION_X, sl.virt_x);
                            batch.push(ufd, EV_ABS, ABS_MT_POSITION_Y, sl.virt_y);
                            continue;
                        }

                        if !sl.active || !sl.pending_pos {
                            continue;
                        }
                        sl.pending_pos = false;

                        if !sl.has_down {
                            sl.prev_real_x = sl.real_x;
                            sl.virt_x = sl.real_x;
                            sl.prev_real_y = sl.real_y;
                            sl.virt_y = sl.real_y;
                            sl.down_x = sl.real_x;
                            sl.down_y = sl.real_y;
                            sl.down_ms = now_ms;
                            sl.is_aim_slot = effective_razor
                                && is_in_lower_right_aim_box(sl.real_x, sl.real_y, dev.min_x, dev.max_x, dev.min_y, dev.max_y, cur_rot);
                            sl.has_down = true;
                            sl.last_emit_ms = now_ms;
                            ensure_slot(&mut batch, ufd, s as i32, &mut last_emitted_slot);
                            emit_cached_aux(&mut batch, ufd, sl);
                            batch.push(ufd, EV_ABS, ABS_MT_POSITION_X, sl.virt_x);
                            batch.push(ufd, EV_ABS, ABS_MT_POSITION_Y, sl.virt_y);
                            continue;
                        }

                        // v122: Never drop MOVE events on any finger (eliminates ROG Phone camera lockup!)

                        // === RAW 1:1 PATH (Mode 2 OR outside right-1/3 aim zone OR secondary claw finger OR portrait/non-game) ===
                        if effective_razor && !sl.is_aim_slot && is_in_lower_right_aim_box(sl.real_x, sl.real_y, dev.min_x, dev.max_x, dev.min_y, dev.max_y, cur_rot) {
                            sl.is_aim_slot = true;
                        }
                        if !effective_razor || !sl.is_aim_slot {
                            if sl.virtually_lifted {
                                sl.virtually_lifted = false;
                                next_virt_tid = if next_virt_tid >= 64000 { 1 } else { next_virt_tid + 1 };
                                sl.virt_tid = next_virt_tid;
                                sl.prev_real_x = sl.real_x;
                                sl.prev_real_y = sl.real_y;
                                sl.virt_x = sl.real_x;
                                sl.virt_y = sl.real_y;
                                ensure_slot(&mut batch, ufd, s as i32, &mut last_emitted_slot);
                                batch.push(ufd, EV_ABS, ABS_MT_TRACKING_ID, sl.virt_tid);
                                emit_down_aux(&mut batch, ufd, &dev, sl);
                                batch.push(ufd, EV_ABS, ABS_MT_POSITION_X, sl.virt_x);
                                batch.push(ufd, EV_ABS, ABS_MT_POSITION_Y, sl.virt_y);
                                continue;
                            }
                            // v289: If effective_razor toggled off mid-aim, step smoothly by relative delta instead of teleporting!
                            let raw_dx = sl.real_x - sl.prev_real_x;
                            let raw_dy = sl.real_y - sl.prev_real_y;
                            let (nx, ny) = if sl.is_aim_slot && (sl.virt_x != sl.prev_real_x || sl.virt_y != sl.prev_real_y) {
                                (
                                    clamp_i(sl.virt_x + raw_dx, dev.min_x + 1, dev.max_x - 1),
                                    clamp_i(sl.virt_y + raw_dy, dev.min_y + 1, dev.max_y - 1),
                                )
                            } else {
                                (sl.real_x, sl.real_y)
                            };
                            sl.prev_real_x = sl.real_x;
                            sl.prev_real_y = sl.real_y;
                            if nx != sl.virt_x || ny != sl.virt_y {
                                sl.virt_x = nx;
                                sl.virt_y = ny;
                                sl.last_emit_ms = now_ms;
                                ensure_slot(&mut batch, ufd, s as i32, &mut last_emitted_slot);
                                emit_cached_aux(&mut batch, ufd, sl);
                                batch.push(ufd, EV_ABS, ABS_MT_POSITION_X, sl.virt_x);
                                batch.push(ufd, EV_ABS, ABS_MT_POSITION_Y, sl.virt_y);
                                chunks_sent += 1;
                            }
                            continue;
                        }

                        // === RAZOR SHARP-JERK PATH (Aim Zone) ===
                        let raw_dx = sl.real_x - sl.prev_real_x;
                        let raw_dy = sl.real_y - sl.prev_real_y;
                        let raw_step_mag = ((raw_dx * raw_dx + raw_dy * raw_dy) as f32).sqrt();

                        // Still virtually lifted (micro-tremor below 0.11px wake threshold -> stay cleanly lifted!)
                        if sl.virtually_lifted {
                            let _ = raw_step_mag;
                            continue;
                        }

                        sl.prev_real_x = sl.real_x;
                        sl.prev_real_y = sl.real_y;

                        let dec = process_razor_delta(
                            sl,
                            &dev,
                            &cfg,
                            raw_dx,
                            raw_dy,
                            now_ms,
                            sample_us,
                            hw_interval_ms,
                            razor_chunk_px,
                            cur_rot,
                        );

                        if dec.blocked_spike {
                            spikes_blocked += 1;
                        }
                        if dec.should_emit {
                            if dec.sub_chunks > 1 {
                                // Exact integer sub-packet split for high-speed flicks (0px loss, 100% 1:1!)
                                let n_parts = dec.sub_chunks as i32;
                                let start_x = sl.virt_x;
                                let start_y = sl.virt_y;
                                let target_x = start_x + dec.step_x;
                                let target_y = start_y + dec.step_y;
                                for part in 1..=n_parts {
                                    let px = if part == n_parts {
                                        target_x
                                    } else {
                                        start_x + (dec.step_x * part) / n_parts
                                    };
                                    let py = if part == n_parts {
                                        target_y
                                    } else {
                                        start_y + (dec.step_y * part) / n_parts
                                    };
                                    if px != sl.virt_x || py != sl.virt_y {
                                        sl.virt_x = px;
                                        sl.virt_y = py;
                                        ensure_slot(&mut batch, ufd, s as i32, &mut last_emitted_slot);
                                        emit_cached_aux(&mut batch, ufd, sl);
                                        batch.push(ufd, EV_ABS, ABS_MT_POSITION_X, sl.virt_x);
                                        batch.push(ufd, EV_ABS, ABS_MT_POSITION_Y, sl.virt_y);
                                        chunks_sent += 1;
                                        if part < n_parts {
                                            if !virt_touch_down {
                                                batch.push(ufd, EV_KEY, BTN_TOUCH, 1);
                                                if dev.has_btn_tool_finger {
                                                    batch.push(ufd, EV_KEY, BTN_TOOL_FINGER, 1);
                                                }
                                                virt_touch_down = true;
                                            }
                                            batch.flush(ufd, true);
                                        }
                                    }
                                }
                            } else {
                                // seamless_edge_reanchor
                                let span_x = (dev.max_x - dev.min_x).max(200);
                                let span_y = (dev.max_y - dev.min_y).max(200);
                                let emx = (span_x / 25).max(16);
                                let emy = (span_y / 25).max(16);
                                let cx = sl.virt_x + dec.step_x;
                                let cy = sl.virt_y + dec.step_y;
                                let hit = (cx <= dev.min_x + emx && dec.step_x < 0) || (cx >= dev.max_x - emx && dec.step_x > 0)
                                    || (cy <= dev.min_y + emy && dec.step_y < 0) || (cy >= dev.max_y - emy && dec.step_y > 0);
                                if hit && sl.moved_once && (now_ms - sl.settle_start_ms) >= 35 {
                                    if batch.count > 0 { batch.flush(ufd, true); }
                                    ensure_slot(&mut batch, ufd, s as i32, &mut last_emitted_slot);
                                    batch.push(ufd, EV_ABS, ABS_MT_TRACKING_ID, -1);
                                    if !other_virt && virt_touch_down {
                                        batch.push(ufd, EV_KEY, BTN_TOUCH, 0);
                                        if dev.has_btn_tool_finger { batch.push(ufd, EV_KEY, BTN_TOOL_FINGER, 0); }
                                        virt_touch_down = false;
                                    }
                                    batch.flush(ufd, true);
                                    let mut rx = sl.down_x;
                                    let mut ry = sl.down_y;
                                    if (dec.step_x > 0 && rx > dev.max_x - span_x / 4) || (dec.step_x < 0 && rx < dev.min_x + span_x / 4) { rx = dev.min_x + span_x / 2; }
                                    if (dec.step_y > 0 && ry > dev.max_y - span_y / 4) || (dec.step_y < 0 && ry < dev.min_y + span_y / 4) { ry = dev.min_y + span_y * 55 / 100; }
                                    let px = (span_x / 10).max(20);
                                    let py = (span_y / 10).max(20);
                                    next_virt_tid = if next_virt_tid >= 64000 { 1 } else { next_virt_tid + 1 };
                                    sl.virt_tid = next_virt_tid;
                                    sl.virt_x = clamp_i(rx, dev.min_x + px, dev.max_x - px);
                                    sl.virt_y = clamp_i(ry, dev.min_y + py, dev.max_y - py);
                                    sl.settle_start_ms = now_ms;
                                    ensure_slot(&mut batch, ufd, s as i32, &mut last_emitted_slot);
                                    batch.push(ufd, EV_ABS, ABS_MT_TRACKING_ID, sl.virt_tid);
                                    emit_down_aux(&mut batch, ufd, &dev, sl);
                                    batch.push(ufd, EV_ABS, ABS_MT_POSITION_X, sl.virt_x);
                                    batch.push(ufd, EV_ABS, ABS_MT_POSITION_Y, sl.virt_y);
                                    if !virt_touch_down {
                                        batch.push(ufd, EV_KEY, BTN_TOUCH, 1);
                                        if dev.has_btn_tool_finger { batch.push(ufd, EV_KEY, BTN_TOOL_FINGER, 1); }
                                        virt_touch_down = true;
                                    }
                                    batch.flush(ufd, true);
                                }
                                let nx = clamp_i(sl.virt_x + dec.step_x, dev.min_x + 1, dev.max_x - 1);
                                let ny = clamp_i(sl.virt_y + dec.step_y, dev.min_y + 1, dev.max_y - 1);
                                if nx != sl.virt_x || ny != sl.virt_y {
                                    sl.virt_x = nx;
                                    sl.virt_y = ny;
                                    ensure_slot(&mut batch, ufd, s as i32, &mut last_emitted_slot);
                                    emit_cached_aux(&mut batch, ufd, sl);
                                    batch.push(ufd, EV_ABS, ABS_MT_POSITION_X, sl.virt_x);
                                    batch.push(ufd, EV_ABS, ABS_MT_POSITION_Y, sl.virt_y);
                                    chunks_sent += 1;
                                }
                            }
                            if dec.fired_jerk {
                                jerks_fired += 1;
                            }
                            if dec.arm_hard_brake {
                                sl.pending_hard_brake = true;
                                sl.hard_brake_due_ms = now_ms + 1;
                                if dec.arm_rebound_clamp {
                                    let clamp_ms = cfg.rebound_clamp_ms.max(14);
                                    sl.brake_until_ms = now_ms + clamp_ms;
                                    let eff_settle = cfg.settle_ms.max(14);
                                    sl.settle_start_ms = now_ms;
                                    sl.settle_until_ms = now_ms + eff_settle;
                                }
                            }
                        }
                    }

                    for k in 0..pending_key_count {
                        let kc = pending_keys[k].code;
                        if kc != BTN_TOUCH && kc != BTN_TOOL_FINGER {
                            batch.push(ufd, EV_KEY, kc, pending_keys[k].value);
                        }
                    }
                    pending_key_count = 0;

                    let any_virt = slots.iter().any(|st| st.active && !st.virtually_lifted);
                    if any_virt && !virt_touch_down {
                        batch.push(ufd, EV_KEY, BTN_TOUCH, 1);
                        if dev.has_btn_tool_finger {
                            batch.push(ufd, EV_KEY, BTN_TOOL_FINGER, 1);
                        }
                        virt_touch_down = true;
                    } else if !any_virt && virt_touch_down {
                        batch.push(ufd, EV_KEY, BTN_TOUCH, 0);
                        if dev.has_btn_tool_finger {
                            batch.push(ufd, EV_KEY, BTN_TOOL_FINGER, 0);
                        }
                        virt_touch_down = false;
                    }

                    batch.flush(ufd, true);
                }
            }
        }

        if !need_reconnect || G_STOP.load(Ordering::Relaxed) {
            break;
        }

        // Suspend / Resume Auto-Reconnect Guard: survive screen lock & digitizer suspend!
        batch.count = 0;
        pending_key_count = 0;
        release_all_slots(ufd, &mut slots, &mut last_emitted_slot);
        last_emitted_slot = -1;
        last_hw_syn_us = 0;
        active_finger_count = 0;
        primary_aim_slot = None;
        G_FINGERS_DOWN.store(0, Ordering::Relaxed);
        G_SRC_FD.store(-1, Ordering::SeqCst);
        unsafe {
            libc::ioctl(src_fd, (EVIOCGRAB) as _, 0 as c_int);
            libc::close(src_fd);
        }
        src_fd = -1;

        write_status_json(&build_stat_json(&TelemetrySnapshot {
            ok: true,
            status: "RECONNECTING",
            mode_name: &mode_name,
            preset_id: cfg.preset_id,
            node: &dev.path,
            events: total_events,
            chunks_sent,
            jerks_fired,
            brakes_fired,
            spikes_blocked,
            palms_blocked,
            reconnects,
            hw_hz: 0,
            surface_rot: G_SURFACE_ROT.load(Ordering::Relaxed),
            game_active: true,
            strict_1x: cfg.strict_1x_distance,
            degraded: cfg.degrade_trap,
            cfg_reloads: cfg_watcher.reload_count,
            err_msg: "Screen suspend / node reset — reconnecting",
        }));

        let prev_hw_path = dev.path.clone();
        while !G_STOP.load(Ordering::Relaxed) {
            unsafe { libc::usleep(250_000); }
            let (direct_fd, direct_mono) = if !prev_hw_path.is_empty() { open_and_grab_source(&prev_hw_path) } else { (-1, false) };
            if direct_fd >= 0 {
                src_fd = direct_fd;
                G_SRC_FD.store(src_fd, Ordering::SeqCst);
                ev_uses_monotonic = direct_mono;
                last_touch_mono_ms = 0;
                cur_slot = query_current_slot(src_fd, dev.init_slot);
                virt_touch_down = false;
                short_span = (dev.max_x - dev.min_x).min(dev.max_y - dev.min_y).max(200);
                razor_chunk_px = calc_chunk(short_span, &cfg, dev.coord_scale);
                reconnects += 1;
                break;
            }
            let candidate = discover_touchscreen();
            if !candidate.valid {
                continue;
            }
            let (new_fd, new_mono) = open_and_grab_source(&candidate.path);
            if new_fd >= 0 {
                dev = candidate;
                src_fd = new_fd;
                G_SRC_FD.store(src_fd, Ordering::SeqCst);
                ev_uses_monotonic = new_mono;
                last_touch_mono_ms = 0;
                cur_slot = query_current_slot(src_fd, dev.init_slot);
                virt_touch_down = false;
                short_span = (dev.max_x - dev.min_x).min(dev.max_y - dev.min_y).max(200);
                razor_chunk_px = calc_chunk(short_span, &cfg, dev.coord_scale);
                reconnects += 1;
                break;
            }
        }
        if src_fd < 0 {
            break;
        }
    }

    release_all_slots(ufd, &mut slots, &mut last_emitted_slot);
    G_SRC_FD.store(-1, Ordering::SeqCst);
    if src_fd >= 0 {
        unsafe {
            libc::ioctl(src_fd, (EVIOCGRAB) as _, 0 as c_int);
            libc::close(src_fd);
        }
    }
    destroy_uinput_clone(ufd);
    unlink_file(&pid_path());

    write_status_json(&build_stat_json(&TelemetrySnapshot {
        ok: false,
        status: &so2_fortress_rt::decode_rt_str2(&[0x30, 0x7f, 0xda, 0x96, 0x7b, 0xe0, 0x52], 0xea, 0xf2),
        mode_name: &mode_name,
        preset_id: cfg.preset_id,
        node: &dev.path,
        events: total_events,
        chunks_sent,
        jerks_fired,
        brakes_fired,
        spikes_blocked,
        palms_blocked,
        reconnects,
        hw_hz: 0,
        surface_rot: G_SURFACE_ROT.load(Ordering::Relaxed),
        game_active: false,
        strict_1x: cfg.strict_1x_distance,
        degraded: cfg.degrade_trap,
        cfg_reloads: cfg_watcher.reload_count,
        err_msg: "",
    }));
    0
}

fn read_launch_token_from_stdin() -> String {
    let mut line = String::new();
    let stdin = io::stdin();
    let mut handle = stdin.lock();
    let _ = handle.read_line(&mut line);
    line.trim().to_string()
}

fn main() {
    let mut daemonize = false;
    let mut is_razor_mode = true;
    let mut host_lib_path = String::new();

    for arg in env::args().skip(1) {
        if let Some(p) = arg.strip_prefix("--lib=") {
            host_lib_path = p.to_string();
            continue;
        }
        match arg.as_str() {
            "--daemon" => daemonize = true,
            "--mode=raw1to1" => is_razor_mode = false,
            "--mode=razor" => is_razor_mode = true,
            _ => {}
        }
    }

    let mode_arg = if is_razor_mode { "razor" } else { "raw1to1" };
    let mode_name = if is_razor_mode { "CAL_M1" } else { "CAL_M0" };

    // Mandatory Fortress Launch Token Handshake via stdin pipe (prevents standalone extraction!)
    let token = read_launch_token_from_stdin();
    if !verify_launch_token(&token, mode_arg) {
        let js = build_stat_json(&TelemetrySnapshot {
            ok: false,
            status: "CAL_E0",
            mode_name,
            preset_id: 0,
            node: "",
            events: 0,
            chunks_sent: 0,
            jerks_fired: 0,
            brakes_fired: 0,
            spikes_blocked: 0,
            palms_blocked: 0,
            reconnects: 0,
            hw_hz: 0,
            surface_rot: 0,
            game_active: false,
            strict_1x: true,
            degraded: false,
            cfg_reloads: 0,
            err_msg: "cal_e0",
        });
        write_status_json(&js);
        println!("{}", js);
        std::process::exit(9);
    }

    if daemonize {
        let mut pipefd = [0 as c_int; 2];
        if unsafe { libc::pipe(pipefd.as_mut_ptr()) } != 0 {
            std::process::exit(run_relay_loop(is_razor_mode, -1, &host_lib_path));
        }
        let pid = unsafe { libc::fork() };
        if pid < 0 {
            unsafe {
                libc::close(pipefd[0]);
                libc::close(pipefd[1]);
            }
            std::process::exit(1);
        }
        if pid > 0 {
            unsafe { libc::close(pipefd[1]); }
            let mut pp = PollFd {
                fd: pipefd[0],
                events: POLLIN,
                revents: 0,
            };
            let mut out = [0u8; 512];
            if unsafe { libc::poll(&mut pp, 1 as _, 2000) } > 0 {
                let r = unsafe { libc::read(pipefd[0], out.as_mut_ptr().cast(), out.len() - 1) };
                if r > 0 {
                    let s = String::from_utf8_lossy(&out[..r as usize]);
                    println!("{}", s);
                }
            }
            unsafe { libc::close(pipefd[0]); }
            std::process::exit(0);
        }

        unsafe {
            libc::close(pipefd[0]);
            libc::setsid();
            let pid2 = libc::fork();
            if pid2 > 0 {
                libc::_exit(0);
            }
            let devnull_path = CString::new("/dev/null").unwrap();
            let devnull = libc::open(devnull_path.as_ptr(), O_RDWR);
            if devnull >= 0 {
                libc::dup2(devnull, 0);
                libc::dup2(devnull, 1);
                libc::dup2(devnull, 2);
                if devnull > 2 {
                    libc::close(devnull);
                }
            }
        }
        std::process::exit(run_relay_loop(is_razor_mode, pipefd[1], &host_lib_path));
    }

    std::process::exit(run_relay_loop(is_razor_mode, -1, &host_lib_path));
}
