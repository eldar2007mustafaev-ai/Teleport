#![allow(non_camel_case_types)]

use so2_oem_compat::{classify_touch_device, DeviceTouchProfile};

use std::ffi::{c_char, c_int, c_long, c_uint, CString};
use std::mem::size_of;

pub const O_RDONLY: c_int = 0;
pub const O_WRONLY: c_int = 1;
pub const O_RDWR: c_int = 2;
pub const O_NONBLOCK: c_int = 0x800;

pub const POLLIN: i16 = 0x0001;
pub const POLLERR: i16 = 0x0008;
pub const POLLHUP: i16 = 0x0010;
pub const POLLNVAL: i16 = 0x0020;

pub const EINTR: c_int = 4;
pub const EAGAIN: c_int = 11;

pub const SIGHUP: c_int = 1;
pub const SIGINT: c_int = 2;
pub const SIGUSR1: c_int = 10;
pub const SIGPIPE: c_int = 13;
pub const SIGTERM: c_int = 15;
pub const SIG_IGN: usize = 1;

pub const PRIO_PROCESS: c_int = 0;
pub const SCHED_FIFO: c_int = 1;
pub const CLOCK_MONOTONIC: c_int = 1;

pub const EV_SYN: u16 = 0;
pub const EV_KEY: u16 = 1;
pub const EV_ABS: u16 = 3;

pub const SYN_REPORT: u16 = 0;
pub const SYN_MT_REPORT: u16 = 2;
pub const SYN_DROPPED: u16 = 3;

pub const BTN_TOOL_PEN: u16 = 320;
pub const BTN_TOOL_FINGER: u16 = 325;
pub const BTN_TOUCH: u16 = 330;

pub const INPUT_PROP_DIRECT: u16 = 1;
pub const BUS_I2C: u16 = 0x18;
pub const BUS_VIRTUAL: u16 = 0x06;
pub const UINPUT_MAX_NAME_SIZE: usize = 80;

pub const ABS_MT_SLOT: u16 = 0x2f;
pub const ABS_MT_TOUCH_MAJOR: u16 = 0x30;
pub const ABS_MT_TOUCH_MINOR: u16 = 0x31;
pub const ABS_MT_WIDTH_MAJOR: u16 = 0x32;
pub const ABS_MT_WIDTH_MINOR: u16 = 0x33;
pub const ABS_MT_ORIENTATION: u16 = 0x34;
pub const ABS_MT_POSITION_X: u16 = 0x35;
pub const ABS_MT_POSITION_Y: u16 = 0x36;
pub const ABS_MT_TRACKING_ID: u16 = 0x39;
pub const ABS_MT_PRESSURE: u16 = 0x3a;
pub const ABS_MT_DISTANCE: u16 = 0x3b;

pub const EVIOCGRAB: c_uint = 0x4004_4590;

#[inline]
pub const fn eviocgid() -> c_uint {
    ioc(2, b'E', 0x02, size_of::<InputId>() as u32)
}

#[inline]
pub const fn ioc(dir: u32, ty: u8, nr: u8, size: u32) -> c_uint {
    (dir << 30) | (size << 16) | ((ty as u32) << 8) | (nr as u32)
}

#[inline]
pub const fn eviocgname(len: u32) -> c_uint {
    ioc(2, b'E', 0x06, len)
}

#[inline]
pub const fn eviocgphys(len: u32) -> c_uint {
    ioc(2, b'E', 0x07, len)
}

#[inline]
pub const fn eviocgprop(len: u32) -> c_uint {
    ioc(2, b'E', 0x09, len)
}

#[inline]
pub const fn eviocgkey(len: u32) -> c_uint {
    ioc(2, b'E', 0x18, len)
}

#[inline]
pub const fn eviocgbit(ev: u8, len: u32) -> c_uint {
    ioc(2, b'E', 0x20 + ev, len)
}

#[inline]
pub const fn eviocgabs(abs: u8) -> c_uint {
    ioc(2, b'E', 0x40 + abs, size_of::<InputAbsInfo>() as u32)
}

#[repr(C)]
#[derive(Copy, Clone, Default)]
pub struct TimeVal {
    pub tv_sec: c_long,
    pub tv_usec: c_long,
}

#[repr(C)]
#[derive(Copy, Clone, Default)]
pub struct TimeSpec {
    pub tv_sec: c_long,
    pub tv_nsec: c_long,
}

#[repr(C)]
#[derive(Copy, Clone, Default)]
pub struct InputEvent {
    pub time: TimeVal,
    pub type_: u16,
    pub code: u16,
    pub value: i32,
}

#[repr(C)]
#[derive(Copy, Clone, Default)]
pub struct InputAbsInfo {
    pub value: i32,
    pub minimum: i32,
    pub maximum: i32,
    pub fuzz: i32,
    pub flat: i32,
    pub resolution: i32,
}

#[repr(C)]
#[derive(Copy, Clone, Default)]
pub struct InputId {
    pub bustype: u16,
    pub vendor: u16,
    pub product: u16,
    pub version: u16,
}

#[repr(C)]
#[derive(Copy, Clone, Default)]
pub struct PollFd {
    pub fd: c_int,
    pub events: i16,
    pub revents: i16,
}

#[repr(C)]
#[derive(Copy, Clone, Default)]
pub struct SchedParam {
    pub sched_priority: c_int,
}

extern "C" {
    fn open(path: *const c_char, oflag: c_int, ...) -> c_int;
    fn close(fd: c_int) -> c_int;
    fn ioctl(fd: c_int, req: c_uint, ...) -> c_int;
    fn usleep(usec: c_uint) -> c_int;
    fn clock_gettime(clk_id: c_int, tp: *mut TimeSpec) -> c_int;
    fn setpriority(which: c_int, who: c_uint, prio: c_int) -> c_int;
    fn sched_setscheduler(pid: c_int, policy: c_int, param: *const SchedParam) -> c_int;

    #[cfg(target_os = "android")]
    fn __errno() -> *mut c_int;
    #[cfg(not(target_os = "android"))]
    fn __errno_location() -> *mut c_int;
}

#[inline]
pub fn last_errno() -> c_int {
    unsafe {
        #[cfg(target_os = "android")]
        {
            *__errno()
        }
        #[cfg(not(target_os = "android"))]
        {
            *__errno_location()
        }
    }
}

#[inline]
pub fn test_bit(bits: &[u8], bit: usize) -> bool {
    let idx = bit / 8;
    idx < bits.len() && (bits[idx] & (1u8 << (bit % 8))) != 0
}

#[inline]
pub fn clamp_i(v: i32, lo: i32, hi: i32) -> i32 {
    if v < lo {
        lo
    } else if v > hi {
        hi
    } else {
        v
    }
}

#[inline]
pub fn clamp_f(v: f32, lo: f32, hi: f32) -> f32 {
    if v < lo {
        lo
    } else if v > hi {
        hi
    } else {
        v
    }
}

#[inline]
pub fn monotonic_ms() -> i64 {
    let mut ts = TimeSpec::default();
    if unsafe { clock_gettime(CLOCK_MONOTONIC, &mut ts) } == 0 {
        (ts.tv_sec as i64) * 1000 + (ts.tv_nsec as i64) / 1_000_000
    } else {
        0
    }
}

pub fn boost_realtime_priority() {
    unsafe {
        setpriority(PRIO_PROCESS, 0, -20);
        let sp = SchedParam { sched_priority: 28 };
        sched_setscheduler(0, SCHED_FIFO, &sp);
    }
}

pub struct TouchDevice {
    pub path: String,
    pub name: String,
    pub phys: String,
    pub min_x: i32,
    pub max_x: i32,
    pub min_y: i32,
    pub max_y: i32,
    pub init_x: i32,
    pub init_y: i32,
    pub init_slot: usize,
    pub has_touch_major: bool,
    pub touch_major_min: i32,
    pub touch_major_max: i32,
    pub has_width_major: bool,
    pub width_major_min: i32,
    pub width_major_max: i32,
    pub has_pressure: bool,
    pub pressure_min: i32,
    pub pressure_max: i32,
    pub has_btn_tool_finger: bool,
    pub is_protocol_a: bool,
    pub coord_scale: f32,
    pub oem_clone_name: &'static str,
    pub min_pause_ms: f32,
    pub max_pause_ms: f32,
    pub palm_bezel_pct: i32,
    pub palm_center_pct: i32,
    pub valid: bool,
}

impl Default for TouchDevice {
    fn default() -> Self {
        Self {
            path: String::new(),
            name: String::new(),
            phys: String::new(),
            min_x: 0,
            max_x: 1080,
            min_y: 0,
            max_y: 2400,
            init_x: 540,
            init_y: 1200,
            init_slot: 0,
            has_touch_major: false,
            touch_major_min: 0,
            touch_major_max: 255,
            has_width_major: false,
            width_major_min: 0,
            width_major_max: 255,
            has_pressure: false,
            pressure_min: 0,
            pressure_max: 255,
            has_btn_tool_finger: false,
            is_protocol_a: false,
            coord_scale: 1.0,
            oem_clone_name: "fts_ts",
            min_pause_ms: 3.0,
            max_pause_ms: 6.0,
            palm_bezel_pct: 74,
            palm_center_pct: 90,
            valid: false,
        }
    }
}

#[derive(Copy, Clone, Default)]
pub struct PendingKey {
    pub code: u16,
    pub value: i32,
}

#[derive(Copy, Clone, Default)]
pub struct SlotState {
    pub active: bool,
    pub has_down: bool,
    pub moved_once: bool,
    pub pending_pos: bool,
    pub pending_down: bool,
    pub pending_down_id: i32,
    pub pending_lift: bool,
    pub need_pause_brake: bool,
    pub pending_hard_brake: bool,
    pub hard_brake_due_ms: i64,
    // Persistent kernel evdev axis cache (never cleared on lift!)
    pub real_x: i32,
    pub real_y: i32,
    pub last_touch_major: i32,
    pub last_width_major: i32,
    pub last_pressure: i32,
    pub has_dirty_touch_major: bool,
    pub has_dirty_pressure: bool,
    // Virtual output & razor DSP state
    pub prev_real_x: i32,
    pub prev_real_y: i32,
    pub virt_x: i32,
    pub virt_y: i32,
    pub accum_x: f32,
    pub accum_y: f32,
    // Phase-lead jerk debt (ensures 1.00x exact total turn distance with explosive leading-edge snap!)
    pub lead_debt_x: f32,
    pub lead_debt_y: f32,
    pub last_dx: f32,
    pub last_dy: f32,
    pub last_speed: f32,
    pub prev_speed: f32,
    pub last_hw_move_ms: i64,
    pub last_emit_ms: i64,
    pub brake_until_ms: i64,
    // v75 Aim-Zone Split & Tap-Lock Shoot Stabilizer state
    pub down_x: i32,
    pub down_y: i32,
    pub down_ms: i64,
    pub tap_lock_broken: bool,
    pub is_aim_slot: bool,
    // v76 Palm Rejection, Multi-Finger Aim Lock & Velocity-Adaptive DZ
    pub is_palm: bool,
    pub slow_track_streak: u8,
    // v78 Kalman + Median3 + Anti-Drift exact-1.00x stability state
    pub kalman_vx: f32,
    pub kalman_vy: f32,
    pub kalman_p: f32,
    pub kalman_res_x: f32,
    pub kalman_res_y: f32,
    pub med_x0: f32,
    pub med_x1: f32,
    pub med_y0: f32,
    pub med_y1: f32,
    pub drift_accum_x: f32,
    pub drift_accum_y: f32,
    // v81 Virtual Idle-Lift (continuous touch -> instant virtual lift on pause -> explosive re-flick!)
    pub virtually_lifted: bool,
    pub total_travel_px: f32,
    pub virt_tid: i32,
    // v115 Pro DSP state: 2nd noise cutoff accumulator, 1-frame prediction debt, smooth settle & heading
    pub noise_acc_x: f32,
    pub noise_acc_y: f32,
    pub pred_debt_x: f32,
    pub pred_debt_y: f32,
    pub settle_start_ms: i64,
    pub settle_until_ms: i64,
    pub smooth_dir_x: f32,
    pub smooth_dir_y: f32,
    // v116 Anti-Tremor & strict-1.00x MicroBoost state
    pub tremor_flip_count: u8,
    pub tremor_last_ms: i64,
    pub tremor_last_dx: f32,
    pub tremor_last_dy: f32,
    pub micro_debt_x: f32,
    pub micro_debt_y: f32,
    pub anchor_broken: bool,
    pub ema_vx: f32,
    pub ema_vy: f32,
    pub inertia_vx: f32,
    pub inertia_vy: f32,
    pub entropy_seed: u64,
    pub anti_rail_streak: u8,
    pub last_aux_breathe_ms: i64,
}

impl SlotState {
    #[inline]
    pub fn reset_keep_kernel_cache(&mut self) {
        self.active = false;
        self.has_down = false;
        self.moved_once = false;
        self.pending_pos = false;
        self.pending_down = false;
        self.pending_down_id = -1;
        self.pending_lift = false;
        self.need_pause_brake = false;
        self.pending_hard_brake = false;
        self.hard_brake_due_ms = 0;
        self.last_touch_major = 0;
        self.last_width_major = 0;
        self.has_dirty_touch_major = false;
        self.has_dirty_pressure = false;
        self.accum_x = 0.0;
        self.accum_y = 0.0;
        self.lead_debt_x = 0.0;
        self.lead_debt_y = 0.0;
        self.last_dx = 0.0;
        self.last_dy = 0.0;
        self.last_speed = 0.0;
        self.prev_speed = 0.0;
        self.last_hw_move_ms = 0;
        self.last_emit_ms = 0;
        self.brake_until_ms = 0;
        self.down_x = 0;
        self.down_y = 0;
        self.down_ms = 0;
        self.tap_lock_broken = false;
        self.is_aim_slot = true;
        self.is_palm = false;
        self.slow_track_streak = 0;
        self.kalman_vx = 0.0;
        self.kalman_vy = 0.0;
        self.kalman_p = 1.0;
        self.kalman_res_x = 0.0;
        self.kalman_res_y = 0.0;
        self.med_x0 = 0.0;
        self.med_x1 = 0.0;
        self.med_y0 = 0.0;
        self.med_y1 = 0.0;
        self.drift_accum_x = 0.0;
        self.drift_accum_y = 0.0;
        self.virtually_lifted = false;
        self.total_travel_px = 0.0;
        self.virt_tid = -1;
        self.noise_acc_x = 0.0;
        self.noise_acc_y = 0.0;
        self.pred_debt_x = 0.0;
        self.pred_debt_y = 0.0;
        self.settle_start_ms = 0;
        self.settle_until_ms = 0;
        self.smooth_dir_x = 0.0;
        self.smooth_dir_y = 0.0;
        self.tremor_flip_count = 0;
        self.tremor_last_ms = 0;
        self.tremor_last_dx = 0.0;
        self.tremor_last_dy = 0.0;
        self.micro_debt_x = 0.0;
        self.micro_debt_y = 0.0;
        self.anchor_broken = false;
        self.ema_vx = 0.0;
        self.ema_vy = 0.0;
        self.inertia_vx = 0.0;
        self.inertia_vy = 0.0;
        self.anti_rail_streak = 0;
        self.last_aux_breathe_ms = 0;
    }
}

fn is_excluded_device_name(name_lower: &str) -> bool {
    if name_lower.is_empty() {
        return false;
    }
    name_lower.contains("uinput")
        || name_lower.contains("so2-")
        || name_lower.contains("touchrelay")
        || name_lower.contains("virtual")
        || name_lower.contains("fingerprint")
        || name_lower.contains("goodix_fp")
        || name_lower.contains("fpc1020")
        || name_lower.contains("silead")
        || name_lower.contains("stylus")
        || name_lower.contains("wacom")
        || name_lower.contains("mouse")
        || name_lower.contains("trackpad")
        || name_lower.contains("gamepad")
        || name_lower.contains("keyboard")
        || name_lower.contains("keypad")
        || name_lower.contains("pwrkey")
        || name_lower.contains("headset")
        || name_lower.contains("hall")
        || name_lower.contains("proximity")
        || name_lower.contains("side_touch")
        || name_lower.contains("airtrigger")
        || name_lower.contains("scrcpy")
        || name_lower.contains("uhid")
}

fn is_known_touchscreen_hint(name_lower: &str) -> bool {
    name_lower.contains("touch")
        || name_lower.contains("fts")
        || name_lower.contains("gt9")
        || name_lower.contains("goodix")
        || name_lower.contains("synaptics")
        || name_lower.contains("syna")
        || name_lower.contains("novatek")
        || name_lower.contains("nvt")
        || name_lower.contains("nt36")
        || name_lower.contains("ilitek")
        || name_lower.contains("ili")
        || name_lower.contains("himax")
        || name_lower.contains("hx83")
        || name_lower.contains("focaltech")
        || name_lower.contains("focal")
        || name_lower.contains("sec_ts")
        || name_lower.contains("samsung_ts")
        || name_lower.contains("s3908")
        || name_lower.contains("s3706")
        || name_lower.contains("xiaomi")
        || name_lower.contains("oplus")
        || name_lower.contains("vivo_ts")
        || name_lower.contains("mtk-tpd")
        || name_lower.contains("tpd")
        || name_lower.contains("atmel")
        || name_lower.contains("mxt")
        || name_lower.contains("elan")
        || name_lower.contains("chipone")
        || name_lower.contains("raydium")
        || name_lower.contains("ts_input")
}

/// Discovers the real primary hardware touchscreen while filtering out clones, fingerprint sensors & styluses.
pub fn discover_touchscreen() -> TouchDevice {
    let mut best = TouchDevice::default();
    let mut best_score: i64 = -1;

    for i in 0..128 {
        if let Ok(link) = std::fs::read_link(format!("/sys/class/input/event{}", i)) {
            if link.to_string_lossy().contains("/virtual/") {
                continue;
            }
        }
        let path = format!("/dev/input/event{}", i);
        let Ok(cpath) = CString::new(path.as_str()) else {
            continue;
        };
        let fd = unsafe { open(cpath.as_ptr(), O_RDONLY | O_NONBLOCK) };
        if fd < 0 {
            continue;
        }

        let mut dev_name = [0u8; 128];
        unsafe {
            ioctl(fd, eviocgname(127), dev_name.as_mut_ptr());
        }
        let end = dev_name.iter().position(|&b| b == 0).unwrap_or(dev_name.len());
        let name_str = String::from_utf8_lossy(&dev_name[..end]).into_owned();
        let name_lower = name_str.to_ascii_lowercase();

        if is_excluded_device_name(&name_lower) {
            unsafe { close(fd); }
            continue;
        }

        let mut ev_bits = [0u8; 4];
        let mut key_bits = [0u8; 96];
        let mut abs_bits = [0u8; 8];
        let mut prop_bits = [0u8; 4];

        let has_abs = unsafe { ioctl(fd, eviocgbit(0, ev_bits.len() as u32), ev_bits.as_mut_ptr()) } >= 0
            && test_bit(&ev_bits, EV_ABS as usize);

        if has_abs
            && unsafe { ioctl(fd, eviocgbit(EV_ABS as u8, abs_bits.len() as u32), abs_bits.as_mut_ptr()) } >= 0
            && test_bit(&abs_bits, ABS_MT_POSITION_X as usize)
            && test_bit(&abs_bits, ABS_MT_POSITION_Y as usize)
        {
            let _ = unsafe { ioctl(fd, eviocgbit(EV_KEY as u8, key_bits.len() as u32), key_bits.as_mut_ptr()) };
            // Skip dedicated pen/stylus digitizers if they don't report BTN_TOOL_FINGER
            if test_bit(&key_bits, BTN_TOOL_PEN as usize) && !test_bit(&key_bits, BTN_TOOL_FINGER as usize) {
                unsafe { close(fd); }
                continue;
            }

            let mut abs_x = InputAbsInfo::default();
            let mut abs_y = InputAbsInfo::default();
            if unsafe { ioctl(fd, eviocgabs(ABS_MT_POSITION_X as u8), &mut abs_x) } >= 0
                && unsafe { ioctl(fd, eviocgabs(ABS_MT_POSITION_Y as u8), &mut abs_y) } >= 0
                && abs_x.maximum > 200
                && abs_y.maximum > 200
            {
                let direct = unsafe { ioctl(fd, eviocgprop(prop_bits.len() as u32), prop_bits.as_mut_ptr()) } >= 0
                    && test_bit(&prop_bits, INPUT_PROP_DIRECT as usize);
                let has_btn_touch = test_bit(&key_bits, BTN_TOUCH as usize);
                let has_mt_slot = test_bit(&abs_bits, ABS_MT_SLOT as usize);

                let area = (abs_x.maximum as i64 - abs_x.minimum as i64)
                    .saturating_mul(abs_y.maximum as i64 - abs_y.minimum as i64)
                    .min(200_000_000);
                let mut score = area;
                if direct {
                    score += 2_000_000_000;
                }
                if has_btn_touch {
                    score += 500_000_000;
                }
                if has_mt_slot {
                    score += 250_000_000;
                }
                if is_known_touchscreen_hint(&name_lower) {
                    score += 400_000_000;
                }

                if score > best_score {
                    best_score = score;
                    best.path = path;
                    best.name = name_str;
                    let mut phys_buf = [0u8; 128];
                    if unsafe { ioctl(fd, eviocgphys(127), phys_buf.as_mut_ptr()) } >= 0 {
                        let pend = phys_buf.iter().position(|&b| b == 0).unwrap_or(phys_buf.len());
                        best.phys = String::from_utf8_lossy(&phys_buf[..pend]).into_owned();
                    }
                    best.min_x = abs_x.minimum;
                    best.max_x = abs_x.maximum;
                    best.min_y = abs_y.minimum;
                    best.max_y = abs_y.maximum;
                    best.init_x = clamp_i(abs_x.value, abs_x.minimum, abs_x.maximum);
                    best.init_y = clamp_i(abs_y.value, abs_y.minimum, abs_y.maximum);

                    let mut slot_info = InputAbsInfo::default();
                    if unsafe { ioctl(fd, eviocgabs(ABS_MT_SLOT as u8), &mut slot_info) } >= 0 {
                        best.init_slot = clamp_i(slot_info.value, 0, 15) as usize;
                    } else {
                        best.init_slot = 0;
                    }

                    best.has_touch_major = test_bit(&abs_bits, ABS_MT_TOUCH_MAJOR as usize);
                    best.has_width_major = test_bit(&abs_bits, ABS_MT_WIDTH_MAJOR as usize);
                    best.has_pressure = test_bit(&abs_bits, ABS_MT_PRESSURE as usize);

                    if best.has_touch_major {
                        let mut tm = InputAbsInfo::default();
                        if unsafe { ioctl(fd, eviocgabs(ABS_MT_TOUCH_MAJOR as u8), &mut tm) } >= 0
                            && tm.maximum > tm.minimum
                        {
                            best.touch_major_min = tm.minimum;
                            best.touch_major_max = tm.maximum;
                        }
                    }
                    if best.has_width_major {
                        let mut wm = InputAbsInfo::default();
                        if unsafe { ioctl(fd, eviocgabs(ABS_MT_WIDTH_MAJOR as u8), &mut wm) } >= 0
                            && wm.maximum > wm.minimum
                        {
                            best.width_major_min = wm.minimum;
                            best.width_major_max = wm.maximum;
                        }
                    }
                    if best.has_pressure {
                        let mut pr = InputAbsInfo::default();
                        if unsafe { ioctl(fd, eviocgabs(ABS_MT_PRESSURE as u8), &mut pr) } >= 0
                            && pr.maximum > pr.minimum
                        {
                            best.pressure_min = pr.minimum;
                            best.pressure_max = pr.maximum;
                        }
                    }
                    best.has_btn_tool_finger = test_bit(&key_bits, BTN_TOOL_FINGER as usize);
                    best.is_protocol_a = !has_mt_slot;
                    let prof: DeviceTouchProfile = classify_touch_device(
                        &best.name,
                        best.min_x,
                        best.max_x,
                        best.min_y,
                        best.max_y,
                        best.is_protocol_a,
                    );
                    best.coord_scale = prof.coord_scale;
                    best.oem_clone_name = prof.clone_panel_name;
                    best.min_pause_ms = prof.min_pause_ms;
                    best.max_pause_ms = prof.max_pause_ms;
                    best.palm_bezel_pct = prof.safe_palm_bezel_pct;
                    best.palm_center_pct = prof.safe_palm_center_pct;
                    best.valid = true;
                }
            }
        }
        unsafe { close(fd); }
    }
    best
}

/// Waits briefly until no finger is touching the screen before EVIOCGRAB.
/// Prevents Android InputReader from getting a permanently stuck ghost finger!
pub fn wait_until_fingers_released(src_fd: c_int, max_wait_ms: i64) {
    let deadline = monotonic_ms() + max_wait_ms;
    let mut key_state = [0u8; 96];
    while monotonic_ms() < deadline {
        key_state.fill(0);
        if unsafe { ioctl(src_fd, eviocgkey(key_state.len() as u32), key_state.as_mut_ptr()) } < 0 {
            break;
        }
        if !test_bit(&key_state, BTN_TOUCH as usize) {
            break;
        }
        unsafe { usleep(10_000); }
    }
}


/// Maps hardware touch coordinates into screen-space (u, v, is_landscape):
///   u in [0.0, 1.0]: left -> right in current orientation
///   v in [0.0, 1.0]: top  -> bottom in current orientation
///   is_landscape: true strictly when the screen is in horizontal (landscape) orientation
#[inline]
pub fn map_screen_uv(x: i32, y: i32, dev: &TouchDevice, surface_rot: u8) -> (f32, f32, bool) {
    let span_x = (dev.max_x - dev.min_x).max(1) as f32;
    let span_y = (dev.max_y - dev.min_y).max(1) as f32;
    let nx = clamp_f((x - dev.min_x) as f32 / span_x, 0.0, 1.0);
    let ny = clamp_f((y - dev.min_y) as f32 / span_y, 0.0, 1.0);
    let rot = surface_rot & 3;

    if span_y >= span_x {
        // Portrait-native smartphone panel (e.g. 1080x2400)
        match rot {
            // ROTATION_90 (landscape, earpiece on left): left->right = +Y, top->bottom = -X
            1 => (ny, 1.0 - nx, true),
            // ROTATION_270 (landscape, earpiece on right): left->right = -Y, top->bottom = +X
            3 => (1.0 - ny, nx, true),
            // ROTATION_180 (upside-down portrait)
            2 => (1.0 - nx, 1.0 - ny, false),
            // ROTATION_0 (portrait)
            _ => (nx, ny, false),
        }
    } else {
        // Natural landscape tablet panel (e.g. 2560x1600)
        match rot {
            0 => (nx, ny, true),
            2 => (1.0 - nx, 1.0 - ny, true),
            1 => (ny, 1.0 - nx, false),
            _ => (1.0 - ny, nx, false),
        }
    }
}

/// Evaluates whether a touch-down lies inside the active Aim Zone:
///   aim_zone_mode == 0: Full screen
///   aim_zone_mode == 1: Right half of screen (u >= 0.50)
///   aim_zone_mode == 2 (БРИТВА PRO v82):
///       Strictly HORIZONTAL (landscape) orientation ONLY,
///       ALWAYS right half (u >= 0.50),
///       and strictly 1/3 of full screen height (v in [0.400, 0.7333] -> exact 33.33% thumb-aim band!).
#[inline]
pub fn is_point_in_aim_zone(
    x: i32,
    y: i32,
    dev: &TouchDevice,
    surface_rot: u8,
    aim_zone_split: bool,
    aim_zone_mode: u8,
) -> bool {
    if !aim_zone_split || aim_zone_mode == 0 {
        return true;
    }
    let (u, v, is_landscape) = map_screen_uv(x, y, dev, surface_rot);
    // CRITICAL SCROLL FIX: NEVER intercept portrait scrolling with Razor DSP!
    // In portrait mode, 100% of screen passes through as clean RAW 1:1.
    if !is_landscape {
        return false;
    }
    if aim_zone_mode == 2 {
        // Strictly landscape + ALWAYS right half + strictly 1/3 of total screen height!
        return u >= 0.50 && v >= 0.40 && v <= 0.7334;
    }
    u >= 0.50
}


/// Detects accidental palm / thenar / wet-edge contact via ABS_MT_TOUCH_MAJOR & ABS_MT_WIDTH_MAJOR.
/// Uses edge-aware thresholds (45% near outer 12% bezel, 68% anywhere on panel) so normal thumbs never trigger.
#[inline]
pub fn is_palm_contact(sl: &SlotState, dev: &TouchDevice) -> bool {
    let span_x = (dev.max_x - dev.min_x).max(1);
    let span_y = (dev.max_y - dev.min_y).max(1);
    let edge_x = (span_x * 12) / 100;
    let edge_y = (span_y * 12) / 100;
    let near_bezel = sl.real_x <= (dev.min_x + edge_x)
        || sl.real_x >= (dev.max_x - edge_x)
        || sl.real_y <= (dev.min_y + edge_y)
        || sl.real_y >= (dev.max_y - edge_y);

    let pct_limit: i32 = if near_bezel { dev.palm_bezel_pct } else { dev.palm_center_pct };

    if dev.has_touch_major {
        let tm_span = dev.touch_major_max - dev.touch_major_min;
        if tm_span >= 40 {
            let rel = sl.last_touch_major - dev.touch_major_min;
            if rel > 0 && (rel * 100) / tm_span >= pct_limit {
                return true;
            }
        }
    }
    if dev.has_width_major {
        let wm_span = dev.width_major_max - dev.width_major_min;
        if wm_span >= 40 {
            let rel = sl.last_width_major - dev.width_major_min;
            if rel > 0 && (rel * 100) / wm_span >= pct_limit {
                return true;
            }
        }
    }
    false
}
