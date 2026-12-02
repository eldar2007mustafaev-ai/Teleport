#![allow(non_camel_case_types)]

use so2_evdev::{
    boost_realtime_priority, clamp_f, clamp_i, discover_touchscreen, is_point_in_aim_zone,
    last_errno, monotonic_ms, wait_until_fingers_released, InputEvent, PendingKey, PollFd,
    SlotState, ABS_MT_POSITION_X, ABS_MT_POSITION_Y, ABS_MT_PRESSURE, ABS_MT_SLOT,
    ABS_MT_TOUCH_MAJOR, ABS_MT_TRACKING_ID, ABS_MT_WIDTH_MAJOR, EAGAIN, EINTR, EVIOCGRAB, EV_ABS, EV_KEY, EV_SYN,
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
use std::ffi::{c_char, c_int, c_uint, c_void, CString};
use std::io::{self, BufRead};
use std::mem::size_of;
use std::process::Command;
use std::sync::atomic::{AtomicBool, AtomicI32, AtomicU8, Ordering};
use std::thread;
use std::time::Duration;

extern "C" {
    fn open(path: *const c_char, oflag: c_int, ...) -> c_int;
    fn close(fd: c_int) -> c_int;
    fn read(fd: c_int, buf: *mut c_void, count: usize) -> isize;
    fn write(fd: c_int, buf: *const c_void, count: usize) -> isize;
    fn ioctl(fd: c_int, req: c_uint, ...) -> c_int;
    fn poll(fds: *mut PollFd, nfds: c_uint, timeout: c_int) -> c_int;
    fn fork() -> c_int;
    fn pipe(fds: *mut c_int) -> c_int;
    fn setsid() -> c_int;
    fn dup2(oldfd: c_int, newfd: c_int) -> c_int;
    fn usleep(usec: c_uint) -> c_int;
    fn _exit(status: c_int) -> !;
    fn signal(sig: c_int, handler: usize) -> usize;
}

static G_STOP: AtomicBool = AtomicBool::new(false);
static G_RELOAD_CFG: AtomicBool = AtomicBool::new(false);
static G_SURFACE_ROT: AtomicU8 = AtomicU8::new(1); // Default ROTATION_90 (standard landscape shooter hold)
static G_GAME_ACTIVE: AtomicBool = AtomicBool::new(true);
static G_FINGERS_DOWN: AtomicI32 = AtomicI32::new(0);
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
            write(pipe_fd, js.as_ptr().cast(), js.len());
            close(pipe_fd);
        }
    }
}

fn is_non_game_window(line_lower: &str) -> bool {
    line_lower.contains("launcher")
        || line_lower.contains("trebuchet")
        || line_lower.contains("miui.home")
        || line_lower.contains("quickstep")
        || line_lower.contains("systemui")
        || line_lower.contains("com.android.settings")
        || line_lower.contains(&decode_rt_str(&[0x9f, 0x48, 0x6f, 0x43, 0x3c, 0xd6, 0xf2, 0x9c, 0x54, 0x60, 0x18, 0x21, 0x9e, 0xe8, 0xa9, 0x13], 0xa7))
        || line_lower.contains("inputmethod")
        || line_lower.contains("gboard")
        || line_lower.contains("telegram")
        || line_lower.contains("whatsapp")
        || line_lower.contains("vkontakte")
        || line_lower.contains("chrome")
        || line_lower.contains("browser")
        || line_lower.contains("termux")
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
    if let Some(pos) = line.find("SurfaceOrientation:") {
        let rest = line[pos + "SurfaceOrientation:".len()..].trim();
        if let Some(ch) = rest.chars().next() {
            if let Some(d) = ch.to_digit(10) {
                return Some((d & 3) as u8);
            }
        }
    }
    if let Some(pos) = line.find("mCurrentRotation=") {
        let rest = line[pos + "mCurrentRotation=".len()..].trim();
        if let Some(ch) = rest.chars().next() {
            if let Some(d) = ch.to_digit(10) {
                return Some((d & 3) as u8);
            }
        }
    }
    None
}

/// Low-priority background monitor for Display Rotation (Android 10-16) & Game-Aware Mode.
/// Runs immediately at startup (0ms delay), then polls every 500ms only when fingers are lifted.
fn spawn_display_and_game_monitor() {
    let _ = thread::Builder::new()
        .name("hwc-vsync".to_string())
        .spawn(|| {
            let mut first_run = true;
            while !G_STOP.load(Ordering::Relaxed) {
                if !first_run {
                    // Cool 5000ms interval (prevents CPU heating on Mi 10T Pro & freezes on Realme Note 50 / Infinix Edge!)
                    for _ in 0..50 {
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
                if !G_MONITOR_NEEDED.load(Ordering::Relaxed)
                    || G_FINGERS_DOWN.load(Ordering::Relaxed) > 0
                {
                    continue;
                }
                // Ultra-lightweight rotation query ONLY (zero `dumpsys input` InputDispatcher lock contention!)
                let out = Command::new("sh")
                    .args([
                        "-c",
                        "dumpsys window displays 2>/dev/null | grep -m1 'mCurrentRotation='",
                    ])
                    .output();
                if let Ok(o) = out {
                    let text = String::from_utf8_lossy(&o.stdout);
                    let mut found_non_game = false;
                    let mut saw_focus = false;
                    let mut rot_set = false;
                    for raw_line in text.lines() {
                        let line = raw_line.trim();
                        if !rot_set {
                            if let Some(r) = parse_rotation_token(line) {
                                G_SURFACE_ROT.store(r, Ordering::Relaxed);
                                rot_set = true;
                            }
                        }
                        if line.contains("mCurrentFocus") || line.contains("mFocusedApp") {
                            saw_focus = true;
                            let low = line.to_ascii_lowercase();
                            if is_non_game_window(&low) {
                                found_non_game = true;
                            }
                        }
                    }
                    if saw_focus {
                        G_GAME_ACTIVE.store(!found_non_game, Ordering::Relaxed);
                    }
                }
            }
        });
}

fn open_and_grab_source(path: &str) -> c_int {
    let Ok(cpath) = CString::new(path) else {
        return -1;
    };
    let fd = unsafe { open(cpath.as_ptr(), O_RDONLY | O_NONBLOCK) };
    if fd < 0 {
        return -1;
    }
    wait_until_fingers_released(fd, 280);
    if unsafe { ioctl(fd, EVIOCGRAB, 1 as c_int) } < 0 {
        unsafe { close(fd); }
        return -2;
    }
    fd
}

fn run_relay_loop(is_razor_mode: bool, mut notify_pipe_write_fd: c_int, host_lib_path: &str) -> i32 {
    unsafe {
        signal(SIGTERM, on_stop_signal as usize);
        signal(SIGINT, on_stop_signal as usize);
        signal(SIGHUP, SIG_IGN);
        signal(SIGUSR1, on_reload_signal as usize);
        signal(SIGPIPE, SIG_IGN);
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
    boost_realtime_priority();

    let mode_name = if is_razor_mode {
        "CAL_M1"
    } else {
        "CAL_M0"
    };

    let mut cfg = RelayTuningConfig::default();
    let mut cfg_watcher = LiveConfigWatcher::new();
    cfg_watcher.poll_reload(true, &mut cfg);
    G_MONITOR_NEEDED.store(is_razor_mode && (cfg.aim_zone_split || cfg.game_aware), Ordering::Relaxed);

    let mut dev = discover_touchscreen();
    if !dev.valid {
        let js = build_stat_json(&TelemetrySnapshot {
            ok: false,
            status: "CAL_E1",
            mode_name,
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
            err_msg: "cal_e1",
        });
        write_status_json(&js);
        notify_parent(notify_pipe_write_fd, &js);
        return 2;
    }

    let src_cpath = CString::new(dev.path.as_str()).unwrap();
    let mut src_fd = unsafe { open(src_cpath.as_ptr(), O_RDONLY | O_NONBLOCK) };
    if src_fd < 0 {
        let js = build_stat_json(&TelemetrySnapshot {
            ok: false,
            status: "CAL_E2",
            mode_name,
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
            err_msg: "cal_e2",
        });
        write_status_json(&js);
        notify_parent(notify_pipe_write_fd, &js);
        return 3;
    }

    let clone_label: String = if !dev.name.is_empty() { dev.name.clone() } else if !dev.oem_clone_name.is_empty() { dev.oem_clone_name.to_string() } else { CLONE_NAME.to_string() };
    let ufd = create_uinput_clone(src_fd, &mut dev, &clone_label);
    if ufd < 0 {
        unsafe { close(src_fd); }
        let js = build_stat_json(&TelemetrySnapshot {
            ok: false,
            status: "CAL_E3",
            mode_name,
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
            err_msg: "cal_e3",
        });
        write_status_json(&js);
        notify_parent(notify_pipe_write_fd, &js);
        return 4;
    }

    unsafe { usleep(45_000); }
    wait_until_fingers_released(src_fd, 280);

    if unsafe { ioctl(src_fd, EVIOCGRAB, 1 as c_int) } < 0 {
        destroy_uinput_clone(ufd);
        unsafe { close(src_fd); }
        let js = build_stat_json(&TelemetrySnapshot {
            ok: false,
            status: "CAL_E4",
            mode_name,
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
            err_msg: "cal_e4",
        });
        write_status_json(&js);
        notify_parent(notify_pipe_write_fd, &js);
        return 5;
    }

    write_pid_file();
    if is_razor_mode {
        spawn_display_and_game_monitor();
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
        status: "LIVE",
        mode_name,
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
    let mut last_hw_syn_ms: i64 = 0;

    let mut short_span = (dev.max_x - dev.min_x).min(dev.max_y - dev.min_y).max(200);
    let calc_chunk = |span: i32, c: &RelayTuningConfig, cs: f32| -> f32 {
        if c.chunk_px >= 1.0 {
            return (c.chunk_px * cs).clamp(2.0 * cs, 20.0 * cs);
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
            let timeout_ms = if is_razor_mode && active_finger_count > 0 {
                1
            } else {
                180
            };
            let pr = unsafe { poll(&mut pfd, 1, timeout_ms) };
            let now_ms = monotonic_ms();

            let sig_reload = G_RELOAD_CFG.swap(false, Ordering::Relaxed);
            if sig_reload || (active_finger_count == 0 && (now_ms - last_cfg_poll_ms >= 500)) {
                last_cfg_poll_ms = now_ms;
                if cfg_watcher.poll_reload(sig_reload, &mut cfg) {
                    if !cfg.dep_chain_ok { cfg.degrade_trap = true; }
                    if apply_pulse_degrade(cfg.server_pulse_ok, host_lib_tampered, &mut cfg.degrade_trap) {
                        G_STOP.store(true, Ordering::Relaxed);
                    }
                    razor_chunk_px = calc_chunk(short_span, &cfg, dev.coord_scale);
                    G_MONITOR_NEEDED.store(
                        is_razor_mode && (cfg.aim_zone_split || cfg.game_aware),
                        Ordering::Relaxed,
                    );
                }
            }

            let cur_rot = G_SURFACE_ROT.load(Ordering::Relaxed);
            let game_active = !cfg.game_aware || G_GAME_ACTIVE.load(Ordering::Relaxed);
            let effective_razor = is_razor_mode && game_active;

            // CRITICAL LONG-SWIPE FIX: Defer disk I/O & ELF integrity hashing until fingers are lifted!
            // Running 1MB disk reads + SHA-256 mid-swipe overflowed kernel evdev -> SYN_DROPPED -> dropped finger!
            if active_finger_count == 0 && (now_ms - last_stat_write_ms >= 4000) {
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
                    status: "LIVE",
                    mode_name,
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
                // Must exceed true hardware touch period (1.85x hw_interval_ms) so brake NEVER fires mid-swipe!
                let base_min_pause = dev.max_pause_ms.max(26.0);
                let pause_threshold_ms = if cfg.crisp_chunk_mode {
                    clamp_f(hw_interval_ms * 2.40, base_min_pause, 34.0) as i64
                } else {
                    clamp_f(hw_interval_ms * 2.60, 28.0, 38.0) as i64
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

                    if pr == 0 && sl.last_hw_move_ms > 0 && (now_ms - sl.last_hw_move_ms) >= pause_threshold_ms {
                        if sl.need_pause_brake || sl.last_speed > 0.0 || sl.inertia_vx != 0.0 || sl.inertia_vy != 0.0 {
                            // v137 CRISP PAUSE STOP: Immediately drop all kinetic/residual state on real stop
                            // without pushing late trailing remainder pixels forward!
                            let _ = settle_exact_remainder(sl, &dev, cfg.strict_1x_distance);
                            sl.need_pause_brake = false;
                            sl.last_speed = 0.0;
                            sl.prev_speed = 0.0;
                            sl.last_dx = 0.0;
                            sl.last_dy = 0.0;
                            sl.ema_vx = 0.0;
                            sl.ema_vy = 0.0;
                            sl.inertia_vx = 0.0;
                            sl.inertia_vy = 0.0;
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
                read(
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
                    active_finger_count = 0;
                    virt_touch_down = false;
                    proto_a_slot = 0;
                    proto_a_seen = [false; 16];
                    primary_aim_slot = None;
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
                    let ev_ms = (e.time.tv_sec as i64) * 1000 + (e.time.tv_usec as i64) / 1000;
                    let sample_ms = if ev_ms > 0 { ev_ms } else { now_ms };
                    if last_hw_syn_ms > 0 {
                        let dt = sample_ms - last_hw_syn_ms;
                        if dt >= 2 && dt <= 20 {
                            hw_interval_ms = clamp_f(hw_interval_ms * 0.80 + (dt as f32) * 0.20, 2.0, 16.7);
                        }
                    }
                    last_hw_syn_ms = sample_ms;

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
                                if let Some((nx, ny)) = settle_exact_remainder(sl, &dev, cfg.strict_1x_distance) {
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
                                    sl.tap_lock_broken = true;
                                    sl.brake_until_ms = 0;
                                    next_virt_tid = if next_virt_tid >= 64000 { 1 } else { next_virt_tid + 1 };
                                    sl.virt_tid = next_virt_tid;
                                    ensure_slot(&mut batch, ufd, s as i32, &mut last_emitted_slot);
                                    batch.push(ufd, EV_ABS, ABS_MT_TRACKING_ID, sl.virt_tid);
                                    emit_cached_aux(&mut batch, ufd, sl);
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
                                }
                                pre_reopen_flushed = true;
                            }
                        }
                        if pre_reopen_flushed {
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
                        let sl = &mut slots[s];

                        if sl.pending_lift {
                            sl.pending_lift = false;
                            if primary_aim_slot == Some(s) {
                                primary_aim_slot = None;
                            }
                            if sl.active && active_finger_count > 0 {
                                active_finger_count -= 1;
                                G_FINGERS_DOWN.store(active_finger_count, Ordering::Relaxed);
                            }
                            let was_vlifted = sl.virtually_lifted;
                            sl.reset_keep_kernel_cache();
                            if !was_vlifted {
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
                            let in_aim = !sl.is_palm && is_point_in_aim_zone(
                                sl.real_x,
                                sl.real_y,
                                &dev,
                                cur_rot,
                                cfg.aim_zone_split,
                                cfg.aim_zone_mode,
                            );
                            if in_aim {
                                if cfg.multi_finger_lock {
                                    if primary_aim_slot.is_none() || primary_aim_slot == Some(s) {
                                        primary_aim_slot = Some(s);
                                        sl.is_aim_slot = true;
                                    } else {
                                        // Secondary claw tap in right zone isolated as pure RAW 1:1!
                                        sl.is_aim_slot = false;
                                    }
                                } else {
                                    sl.is_aim_slot = true;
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
                            sl.is_aim_slot = is_point_in_aim_zone(
                                sl.real_x,
                                sl.real_y,
                                &dev,
                                cur_rot,
                                cfg.aim_zone_split,
                                cfg.aim_zone_mode,
                            );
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
                                emit_cached_aux(&mut batch, ufd, sl);
                                batch.push(ufd, EV_ABS, ABS_MT_POSITION_X, sl.virt_x);
                                batch.push(ufd, EV_ABS, ABS_MT_POSITION_Y, sl.virt_y);
                                continue;
                            }
                            if sl.real_x != sl.virt_x || sl.real_y != sl.virt_y {
                                sl.prev_real_x = sl.real_x;
                                sl.prev_real_y = sl.real_y;
                                sl.virt_x = sl.real_x;
                                sl.virt_y = sl.real_y;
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
                            razor_chunk_px,
                            cur_rot,
                        );

                        if dec.blocked_spike {
                            spikes_blocked += 1;
                        }
                        if dec.should_emit {
                            sl.virt_x += dec.step_x;
                            sl.virt_y += dec.step_y;
                            ensure_slot(&mut batch, ufd, s as i32, &mut last_emitted_slot);
                            emit_cached_aux(&mut batch, ufd, sl);
                            batch.push(ufd, EV_ABS, ABS_MT_POSITION_X, sl.virt_x);
                            batch.push(ufd, EV_ABS, ABS_MT_POSITION_Y, sl.virt_y);
                            chunks_sent += 1;
                            if dec.fired_jerk {
                                jerks_fired += 1;
                            }
                            if dec.arm_hard_brake {
                                sl.pending_hard_brake = true;
                                sl.hard_brake_due_ms = now_ms + 1;
                                if dec.arm_rebound_clamp {
                                    sl.brake_until_ms = now_ms + cfg.rebound_clamp_ms;
                                    if cfg.settle_ms > 0 {
                                        sl.settle_start_ms = now_ms;
                                        sl.settle_until_ms = now_ms + cfg.settle_ms;
                                    }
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
        active_finger_count = 0;
        primary_aim_slot = None;
        G_FINGERS_DOWN.store(0, Ordering::Relaxed);
        unsafe {
            ioctl(src_fd, EVIOCGRAB, 0 as c_int);
            close(src_fd);
        }
        src_fd = -1;

        write_status_json(&build_stat_json(&TelemetrySnapshot {
            ok: true,
            status: "RECONNECTING",
            mode_name,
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
            unsafe { usleep(250_000); }
            let direct_fd = if !prev_hw_path.is_empty() { open_and_grab_source(&prev_hw_path) } else { -1 };
            if direct_fd >= 0 {
                src_fd = direct_fd;
                cur_slot = dev.init_slot;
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
            let new_fd = open_and_grab_source(&candidate.path);
            if new_fd >= 0 {
                dev = candidate;
                src_fd = new_fd;
                cur_slot = dev.init_slot;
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
    if src_fd >= 0 {
        unsafe {
            ioctl(src_fd, EVIOCGRAB, 0 as c_int);
            close(src_fd);
        }
    }
    destroy_uinput_clone(ufd);
    unlink_file(&pid_path());

    write_status_json(&build_stat_json(&TelemetrySnapshot {
        ok: false,
        status: "STOPPED",
        mode_name,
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
        if unsafe { pipe(pipefd.as_mut_ptr()) } != 0 {
            std::process::exit(run_relay_loop(is_razor_mode, -1, &host_lib_path));
        }
        let pid = unsafe { fork() };
        if pid < 0 {
            unsafe {
                close(pipefd[0]);
                close(pipefd[1]);
            }
            std::process::exit(1);
        }
        if pid > 0 {
            unsafe { close(pipefd[1]); }
            let mut pp = PollFd {
                fd: pipefd[0],
                events: POLLIN,
                revents: 0,
            };
            let mut out = [0u8; 512];
            if unsafe { poll(&mut pp, 1, 2000) } > 0 {
                let r = unsafe { read(pipefd[0], out.as_mut_ptr().cast(), out.len() - 1) };
                if r > 0 {
                    let s = String::from_utf8_lossy(&out[..r as usize]);
                    println!("{}", s);
                }
            }
            unsafe { close(pipefd[0]); }
            std::process::exit(0);
        }

        unsafe {
            close(pipefd[0]);
            setsid();
            let pid2 = fork();
            if pid2 > 0 {
                _exit(0);
            }
            let devnull_path = CString::new("/dev/null").unwrap();
            let devnull = open(devnull_path.as_ptr(), O_RDWR);
            if devnull >= 0 {
                dup2(devnull, 0);
                dup2(devnull, 1);
                dup2(devnull, 2);
                if devnull > 2 {
                    close(devnull);
                }
            }
        }
        std::process::exit(run_relay_loop(is_razor_mode, pipefd[1], &host_lib_path));
    }

    std::process::exit(run_relay_loop(is_razor_mode, -1, &host_lib_path));
}
