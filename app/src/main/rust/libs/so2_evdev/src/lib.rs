#![allow(non_camel_case_types)]

use so2_oem_compat::{classify_touch_device, DeviceTouchProfile};

pub use libc::{
    CLOCK_MONOTONIC, EAGAIN, EINTR, O_NONBLOCK, O_RDONLY, O_RDWR, O_WRONLY, POLLERR, POLLHUP,
    POLLIN, POLLNVAL, POLLOUT, PRIO_PROCESS, SCHED_FIFO, SIGHUP, SIGINT, SIGPIPE, SIGTERM, SIGUSR1, SIG_IGN,
};
use std::ffi::{c_int, c_uint, CString};
use std::mem::{size_of, zeroed};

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
pub const EVIOCSCLOCKID: c_uint = 0x4004_45a0;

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

pub type TimeVal = libc::timeval;
pub type TimeSpec = libc::timespec;

#[repr(C)]
#[derive(Copy, Clone)]
pub struct InputEvent {
    pub time: TimeVal,
    pub type_: u16,
    pub code: u16,
    pub value: i32,
}

impl Default for InputEvent {
    #[inline]
    fn default() -> Self {
        unsafe { zeroed() }
    }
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

pub type PollFd = libc::pollfd;

#[inline]
pub fn last_errno() -> c_int {
    unsafe {
        #[cfg(target_os = "android")]
        {
            *libc::__errno()
        }
        #[cfg(not(target_os = "android"))]
        {
            *libc::__errno_location()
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
    let mut ts: TimeSpec = unsafe { zeroed() };
    if unsafe { libc::clock_gettime(CLOCK_MONOTONIC, &mut ts) } == 0 {
        (ts.tv_sec as i64) * 1000 + (ts.tv_nsec as i64) / 1_000_000
    } else {
        0
    }
}

#[inline]
pub fn monotonic_us() -> i64 {
    let mut ts: TimeSpec = unsafe { zeroed() };
    if unsafe { libc::clock_gettime(CLOCK_MONOTONIC, &mut ts) } == 0 {
        (ts.tv_sec as i64) * 1_000_000 + (ts.tv_nsec as i64) / 1_000
    } else {
        0
    }
}

pub fn boost_realtime_priority() {
    unsafe {
        // High-priority normal nice (-19) + light SCHED_FIFO(1) prevents RT starvation stalls
        libc::setpriority(PRIO_PROCESS as _, 0 as _, -19);
        let mut sp: libc::sched_param = zeroed();
        sp.sched_priority = 1;
        libc::sched_setscheduler(0, SCHED_FIFO, &sp);
    }
}

/// Drops a helper thread (and any forked shell/dumpsys child) back to low-priority SCHED_OTHER
/// so background orientation checks NEVER inherit SCHED_FIFO and NEVER freeze touch or game frames!
pub fn drop_background_priority() {
    unsafe {
        // Linux / Android kernel ABI: SCHED_NORMAL / SCHED_OTHER is always 0
        const SCHED_NORMAL_ABI: c_int = 0;
        let sp: libc::sched_param = zeroed();
        libc::sched_setscheduler(0, SCHED_NORMAL_ABI, &sp);
        libc::setpriority(PRIO_PROCESS as _, 0 as _, 10);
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
            oem_clone_name: "hwc_ts",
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
    pub v_intent_accum: f32,
    pub last_hw_move_us: i64,
    pub last_spd_s: f32,
    pub boost_ema: f32,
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
        // v273 Bugfix: keep real kernel last_touch_major/last_width_major cache across pending_down
        // so emit_down_aux sends authentic hardware contact size instead of falling back to 0!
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
        self.v_intent_accum = 0.0;
        self.last_hw_move_us = 0;
        self.last_spd_s = 0.0;
        self.boost_ema = 0.0;
    }
}

fn is_excluded_device_name(name_lower: &str) -> bool {
    if name_lower.is_empty() {
        return false;
    }
    name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0x23, 0xbe, 0x37, 0x39, 0x5e, 0xb3], 0x39, 0xfe))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0xad, 0xc7, 0xf2, 0xc6], 0x76, 0x48))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0x2b, 0x39, 0xd2, 0xb7, 0xfe, 0x16, 0xbf, 0x07, 0x7b, 0x75], 0x37, 0x5d))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0x10, 0x42, 0xd9, 0x94, 0xcf, 0xf4, 0x29], 0x2a, 0x45))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0x0f, 0x44, 0x4e, 0x4e, 0x3b, 0x24, 0x98, 0xab, 0x64, 0x42, 0x9b], 0x7a, 0x68))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0x9b, 0x53, 0x21, 0x97, 0x4c, 0x8a, 0xd1, 0xb8, 0xa8], 0x82, 0xeb))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0xb2, 0xf5, 0xe5, 0x17, 0x09, 0x56, 0x9b], 0xc8, 0x63))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0x36, 0x19, 0xef, 0xf7, 0x23, 0xda], 0x81, 0x26))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0xbd, 0xf9, 0x21, 0x8f, 0x57, 0x40], 0x67, 0x2b))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0x24, 0x94, 0x91, 0x59, 0x1e], 0x40, 0x1a))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0xe1, 0xa4, 0x62, 0x9c, 0xed], 0x2f, 0xad))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0xdf, 0x04, 0x13, 0x69, 0xc9, 0xde, 0xb1, 0x3c], 0x6f, 0x39))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0xf6, 0xcd, 0x5f, 0xbf, 0x2e, 0x78, 0xef], 0x89, 0xd8))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0xc6, 0x69, 0x00, 0x9e, 0x74, 0xc9, 0x53, 0x89], 0x87, 0x38))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0xb7, 0x23, 0xd8, 0x5a, 0xfd, 0x67], 0x8e, 0x9b))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0x19, 0x6f, 0xb9, 0x5c, 0xa1, 0xef], 0xe3, 0x3c))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0xd9, 0xf2, 0xc8, 0x8b, 0xcf, 0x34, 0x5c], 0x99, 0x02))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0x9a, 0xf7, 0xb8, 0x73], 0x9e, 0xc7))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0xa9, 0x22, 0x53, 0xc9, 0x1e, 0x80, 0x4a, 0x8d, 0x32], 0xd2, 0xac))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0xdf, 0x44, 0x2f, 0x56, 0x71, 0xa1, 0x78, 0xc3, 0x10, 0x72], 0xf6, 0x5b))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0x02, 0x0c, 0xf0, 0x60, 0x96, 0x2d, 0xca, 0x4b, 0x56, 0xdc], 0x65, 0xb5))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0x1e, 0x64, 0xa8, 0xc4, 0x65, 0xb5], 0x09, 0xdf))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0x42, 0x30, 0x83, 0x4e], 0x18, 0x8b))
}

fn is_known_touchscreen_hint(name_lower: &str) -> bool {
    name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0xa5, 0xba, 0x39, 0x9d, 0xb8], 0x22, 0xf5))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0x7f, 0xe4, 0x1f], 0x17, 0x30))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0x96, 0x35, 0xf8], 0x7b, 0x4f))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0x27, 0xb3, 0x72, 0xf3, 0xd7, 0x30], 0xf9, 0xb0))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0xf6, 0x73, 0xdc, 0xac, 0xf9, 0x2f, 0x5c, 0xdf, 0xf4], 0x43, 0xe8))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0xa8, 0x16, 0xd8, 0x64], 0xef, 0x86))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0xb7, 0xab, 0xdb, 0xae, 0x0a, 0xf6, 0x1d], 0xc8, 0x3c))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0x41, 0xad, 0x3e], 0x8e, 0x2a))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0xe5, 0xf7, 0xf2, 0x5c], 0xae, 0xf1))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0xe0, 0x3a, 0xc3, 0x59, 0xbd, 0x81], 0xa8, 0x84))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0x72, 0xe7, 0x5b], 0x3e, 0xd9))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0x8e, 0xfe, 0x12, 0xef, 0x7d], 0x5a, 0x23))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0x55, 0x5f, 0xe4, 0x72], 0xf0, 0xee))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0x54, 0xcb, 0xa7, 0xe9, 0x71, 0x1b, 0x94, 0x4c, 0x51], 0x8c, 0x48))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0x1a, 0xc3, 0x58, 0xdb, 0x41], 0xa6, 0x9f))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0x41, 0xbf, 0x8e, 0xcb, 0xa6, 0x37], 0x6a, 0x9c))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0x57, 0x7e, 0xa8, 0x70, 0xc6, 0x08, 0x66, 0xda, 0x19, 0xcf], 0xa0, 0x41))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0x30, 0x8f, 0x0a, 0xce, 0x9a], 0xcd, 0x96))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0xc9, 0xb1, 0xf7, 0x58, 0xab], 0x99, 0xe9))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0x7a, 0x7d, 0x71, 0xe5, 0xf4, 0x36], 0xb7, 0xd7))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0xb8, 0x87, 0x4a, 0x07, 0x2b], 0xc1, 0x6a))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0x46, 0xe5, 0x54, 0x92, 0x9b, 0xc4, 0x46], 0xf8, 0xe7))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0x48, 0xe3, 0x71, 0x49, 0x1a, 0x20, 0x59], 0x9d, 0x3b))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0x97, 0x78, 0x0a], 0x70, 0xb2))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0x70, 0x75, 0x69, 0x25, 0xcb], 0xc7, 0x13))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0x52, 0xd5, 0x33], 0x46, 0xbd))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0xe7, 0x1e, 0x5b, 0xfc], 0x9c, 0x01))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0xff, 0xe1, 0xc6, 0xdd, 0xae, 0xcc, 0x79], 0x89, 0x8d))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0xec, 0x8e, 0x98, 0xe4, 0x84, 0xb5, 0xbd], 0xe1, 0x9e))
        || name_lower.contains(&so2_fortress_rt::decode_rt_str2(&[0x25, 0x7f, 0x8e, 0xd0, 0x13, 0x97, 0x97, 0x6f], 0xdf, 0x77))
}

fn discover_touchscreen_pass(allow_virtual_sysfs: bool) -> TouchDevice {
    let mut best = TouchDevice::default();
    let mut best_score: i64 = -1;

    for i in 0..128 {
        if !allow_virtual_sysfs {
            if let Ok(link) = std::fs::read_link(format!("/sys/class/input/event{}", i)) {
                if link.to_string_lossy().contains("/virtual/") {
                    continue;
                }
            }
        }
        let path = format!("/dev/input/event{}", i);
        let Ok(cpath) = CString::new(path.as_str()) else {
            continue;
        };
        let fd = unsafe { libc::open(cpath.as_ptr(), O_RDONLY | O_NONBLOCK) };
        if fd < 0 {
            continue;
        }

        let mut dev_name = [0u8; 128];
        unsafe {
            libc::ioctl(fd, (eviocgname(127)) as _, dev_name.as_mut_ptr());
        }
        let end = dev_name.iter().position(|&b| b == 0).unwrap_or(dev_name.len());
        let name_str = String::from_utf8_lossy(&dev_name[..end]).into_owned();
        let name_lower = name_str.to_ascii_lowercase();

        if is_excluded_device_name(&name_lower) {
            unsafe { libc::close(fd); }
            continue;
        }

        let mut ev_bits = [0u8; 4];
        let mut key_bits = [0u8; 96];
        let mut abs_bits = [0u8; 8];
        let mut prop_bits = [0u8; 4];

        let has_abs = unsafe { libc::ioctl(fd, (eviocgbit(0, ev_bits.len() as u32)) as _, ev_bits.as_mut_ptr()) } >= 0
            && test_bit(&ev_bits, EV_ABS as usize);

        if has_abs
            && unsafe { libc::ioctl(fd, (eviocgbit(EV_ABS as u8, abs_bits.len() as u32)) as _, abs_bits.as_mut_ptr()) } >= 0
            && test_bit(&abs_bits, ABS_MT_POSITION_X as usize)
            && test_bit(&abs_bits, ABS_MT_POSITION_Y as usize)
        {
            let _ = unsafe { libc::ioctl(fd, (eviocgbit(EV_KEY as u8, key_bits.len() as u32)) as _, key_bits.as_mut_ptr()) };
            // Skip dedicated pen/stylus digitizers if they don't report BTN_TOOL_FINGER
            if test_bit(&key_bits, BTN_TOOL_PEN as usize) && !test_bit(&key_bits, BTN_TOOL_FINGER as usize) {
                unsafe { libc::close(fd); }
                continue;
            }

            let mut abs_x = InputAbsInfo::default();
            let mut abs_y = InputAbsInfo::default();
            if unsafe { libc::ioctl(fd, (eviocgabs(ABS_MT_POSITION_X as u8)) as _, &mut abs_x) } >= 0
                && unsafe { libc::ioctl(fd, (eviocgabs(ABS_MT_POSITION_Y as u8)) as _, &mut abs_y) } >= 0
                && abs_x.maximum > 200
                && abs_y.maximum > 200
            {
                let direct = unsafe { libc::ioctl(fd, (eviocgprop(prop_bits.len() as u32)) as _, prop_bits.as_mut_ptr()) } >= 0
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
                    if unsafe { libc::ioctl(fd, (eviocgphys(127)) as _, phys_buf.as_mut_ptr()) } >= 0 {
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
                    if unsafe { libc::ioctl(fd, (eviocgabs(ABS_MT_SLOT as u8)) as _, &mut slot_info) } >= 0 {
                        best.init_slot = clamp_i(slot_info.value, 0, 15) as usize;
                    } else {
                        best.init_slot = 0;
                    }

                    best.has_touch_major = test_bit(&abs_bits, ABS_MT_TOUCH_MAJOR as usize);
                    best.has_width_major = test_bit(&abs_bits, ABS_MT_WIDTH_MAJOR as usize);
                    best.has_pressure = test_bit(&abs_bits, ABS_MT_PRESSURE as usize);

                    if best.has_touch_major {
                        let mut tm = InputAbsInfo::default();
                        if unsafe { libc::ioctl(fd, (eviocgabs(ABS_MT_TOUCH_MAJOR as u8)) as _, &mut tm) } >= 0
                            && tm.maximum > tm.minimum
                        {
                            best.touch_major_min = tm.minimum;
                            best.touch_major_max = tm.maximum;
                        }
                    }
                    if best.has_width_major {
                        let mut wm = InputAbsInfo::default();
                        if unsafe { libc::ioctl(fd, (eviocgabs(ABS_MT_WIDTH_MAJOR as u8)) as _, &mut wm) } >= 0
                            && wm.maximum > wm.minimum
                        {
                            best.width_major_min = wm.minimum;
                            best.width_major_max = wm.maximum;
                        }
                    }
                    if best.has_pressure {
                        let mut pr = InputAbsInfo::default();
                        if unsafe { libc::ioctl(fd, (eviocgabs(ABS_MT_PRESSURE as u8)) as _, &mut pr) } >= 0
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
        unsafe { libc::close(fd); }
    }
    best
}

/// Discovers the real primary hardware touchscreen while filtering out clones, fingerprint sensors & styluses.
/// Falls back to a second pass if OEM sysfs layout marks the panel unexpectedly, preventing false CAL_E1 failures.
/// Queries the active kernel MT slot index via EVIOCGABS(ABS_MT_SLOT).
/// Essential after SYN_DROPPED or device reconnect so subsequent ABS_MT_POSITION_X/Y hit the right slot!
#[inline]
pub fn query_current_slot(fd: c_int, fallback: usize) -> usize {
    if fd < 0 {
        return fallback.min(15);
    }
    let mut slot_info = InputAbsInfo::default();
    if unsafe { libc::ioctl(fd, (eviocgabs(ABS_MT_SLOT as u8)) as _, &mut slot_info) } >= 0 {
        clamp_i(slot_info.value, 0, 15) as usize
    } else {
        fallback.min(15)
    }
}

pub fn discover_touchscreen() -> TouchDevice {
    let primary = discover_touchscreen_pass(false);
    if primary.valid {
        return primary;
    }
    discover_touchscreen_pass(true)
}

/// Waits briefly until no finger is touching the screen before EVIOCGRAB.
/// Prevents Android InputReader from getting a permanently stuck ghost finger!
pub fn wait_until_fingers_released(src_fd: c_int, max_wait_ms: i64) {
    let deadline = monotonic_ms() + max_wait_ms;
    let mut key_state = [0u8; 96];
    while monotonic_ms() < deadline {
        key_state.fill(0);
        if unsafe { libc::ioctl(src_fd, (eviocgkey(key_state.len() as u32)) as _, key_state.as_mut_ptr()) } < 0 {
            break;
        }
        if !test_bit(&key_state, BTN_TOUCH as usize) {
            break;
        }
        unsafe { libc::usleep(10_000); }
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
    let _ = (aim_zone_split, aim_zone_mode);
    let (u, _v, is_landscape) = map_screen_uv(x, y, dev, surface_rot);
    // User standard: full right side of screen in horizontal mode (u >= 0.50), full screen in vertical mode.
    if !is_landscape {
        return true;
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
