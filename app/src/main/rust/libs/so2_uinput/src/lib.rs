#![allow(non_camel_case_types)]

use so2_evdev::{
    clamp_i, eviocgabs, eviocgbit, eviocgprop, eviocgid, ioc, last_errno, test_bit, InputAbsInfo,
    InputEvent, InputId, PollFd, SlotState, TouchDevice, ABS_MT_DISTANCE, ABS_MT_ORIENTATION,
    ABS_MT_POSITION_X, ABS_MT_POSITION_Y, ABS_MT_PRESSURE, ABS_MT_SLOT, ABS_MT_TOUCH_MAJOR,
    ABS_MT_TOUCH_MINOR, ABS_MT_TRACKING_ID, ABS_MT_WIDTH_MAJOR, ABS_MT_WIDTH_MINOR,
    BTN_TOOL_FINGER, BTN_TOUCH, BUS_I2C, EAGAIN, EINTR, EV_ABS, EV_KEY, EV_SYN, INPUT_PROP_DIRECT,
    O_NONBLOCK, O_WRONLY, POLLOUT, SYN_REPORT, UINPUT_MAX_NAME_SIZE,
};
use std::ffi::{c_char, c_int, c_uint, CString};
use std::mem::{size_of, zeroed};

pub const UI_DEV_CREATE: c_uint = 0x5501;
pub const UI_DEV_DESTROY: c_uint = 0x5502;
pub const UI_DEV_SETUP: c_uint = 0x405c_5503;
pub const UI_ABS_SETUP: c_uint = 0x401c_5504;
pub const UI_SET_EVBIT: c_uint = 0x4004_5564;
pub const UI_SET_KEYBIT: c_uint = 0x4004_5565;
pub const UI_SET_ABSBIT: c_uint = 0x4004_5567;
pub const UI_SET_PROPBIT: c_uint = 0x4004_556e;
#[inline]
fn ui_set_phys_ioctl() -> c_uint {
    ioc(1, b'U', 108, size_of::<*const c_char>() as u32)
}

#[repr(C)]
#[derive(Copy, Clone)]
struct UinputAbsSetup {
    code: u16,
    absinfo: InputAbsInfo,
}

#[repr(C)]
#[derive(Copy, Clone)]
struct UinputSetup {
    id: InputId,
    name: [u8; UINPUT_MAX_NAME_SIZE],
    ff_effects_max: u32,
}

#[repr(C)]
#[derive(Copy, Clone)]
struct UinputUserDev {
    name: [u8; UINPUT_MAX_NAME_SIZE],
    id: InputId,
    ff_effects_max: u32,
    absmax: [i32; 64],
    absmin: [i32; 64],
    absfuzz: [i32; 64],
    absflat: [i32; 64],
}

// POSIX syscalls provided directly via audited `libc` crate.

fn open_uinput_node() -> c_int {
    let p1 = CString::new(so2_fortress_rt::decode_rt_str2(&[0x8d, 0xf2, 0xf0, 0x03, 0x3c, 0xee, 0x4d, 0xc9, 0xb8, 0xcb, 0x24], 0x9d, 0x3e)).unwrap();
    let fd = unsafe { libc::open(p1.as_ptr(), O_WRONLY | O_NONBLOCK) };
    if fd >= 0 {
        return fd;
    }
    let p2 = CString::new(so2_fortress_rt::decode_rt_str2(&[0xda, 0x16, 0xce, 0x17, 0x2f, 0xaf, 0x67, 0x0f, 0x47, 0x6d, 0x47, 0x1c, 0x3a, 0x62, 0x24, 0xc1, 0xeb], 0xfc, 0x46)).unwrap();
    unsafe { libc::open(p2.as_ptr(), O_WRONLY | O_NONBLOCK) }
}

fn copy_clone_name(clone_name: &str, dst: &mut [u8; UINPUT_MAX_NAME_SIZE]) {
    let bytes = clone_name.as_bytes();
    let n = bytes.len().min(UINPUT_MAX_NAME_SIZE - 1);
    dst[..n].copy_from_slice(&bytes[..n]);
}

pub fn create_uinput_clone(src_fd: c_int, dev: &mut TouchDevice, clone_name: &str) -> c_int {
    let mut ufd = open_uinput_node();
    if ufd < 0 {
        return -1;
    }

    let mut src_key_bits = [0u8; 96];
    let mut src_abs_bits = [0u8; 8];
    let mut src_prop_bits = [0u8; 4];
    unsafe {
        libc::ioctl(
            src_fd,
            (eviocgbit(EV_KEY as u8, src_key_bits.len() as u32)) as _,
            src_key_bits.as_mut_ptr(),
        );
        libc::ioctl(
            src_fd,
            (eviocgbit(EV_ABS as u8, src_abs_bits.len() as u32)) as _,
            src_abs_bits.as_mut_ptr(),
        );
        libc::ioctl(
            src_fd,
            (eviocgprop(src_prop_bits.len() as u32)) as _,
            src_prop_bits.as_mut_ptr(),
        );
    }

    let src_phys = dev.phys.clone();
    let setup_common = |fd: c_int| -> bool {
        unsafe {
            let mut ok = libc::ioctl(fd, (UI_SET_EVBIT) as _, EV_SYN as c_int) >= 0;
            ok = ok && libc::ioctl(fd, (UI_SET_EVBIT) as _, EV_KEY as c_int) >= 0;
            ok = ok && libc::ioctl(fd, (UI_SET_KEYBIT) as _, BTN_TOUCH as c_int) >= 0;
            if test_bit(&src_key_bits, BTN_TOOL_FINGER as usize) {
                libc::ioctl(fd, (UI_SET_KEYBIT) as _, BTN_TOOL_FINGER as c_int);
            }
            ok = ok && libc::ioctl(fd, (UI_SET_EVBIT) as _, EV_ABS as c_int) >= 0;
            ok = ok && libc::ioctl(fd, (UI_SET_PROPBIT) as _, INPUT_PROP_DIRECT as c_int) >= 0;
            for bit in 0..32usize {
                if bit != INPUT_PROP_DIRECT as usize && test_bit(&src_prop_bits, bit) {
                    let _ = libc::ioctl(fd, (UI_SET_PROPBIT) as _, bit as c_int);
                }
            }
            if !src_phys.is_empty() {
                if let Ok(cphys) = CString::new(src_phys.as_str()) {
                    let _ = libc::ioctl(fd, (ui_set_phys_ioctl()) as _, cphys.as_ptr());
                }
            }
            ok
        }
    };

    const ABS_CODES: [u16; 11] = [
        ABS_MT_SLOT,
        ABS_MT_TRACKING_ID,
        ABS_MT_POSITION_X,
        ABS_MT_POSITION_Y,
        ABS_MT_TOUCH_MAJOR,
        ABS_MT_TOUCH_MINOR,
        ABS_MT_WIDTH_MAJOR,
        ABS_MT_WIDTH_MINOR,
        ABS_MT_PRESSURE,
        ABS_MT_ORIENTATION,
        ABS_MT_DISTANCE,
    ];

    let mut modern_ok = setup_common(ufd);
    if modern_ok {
        for &code in &ABS_CODES {
            // v242 Exact Hardware Clone: only expose ABS_MT_TOUCH_MAJOR if the real panel declares it!
            // Preserves native `touch.size.calibration: none` on Novatek & similar panels (beats trelay!).
            let required = code == ABS_MT_SLOT
                || code == ABS_MT_TRACKING_ID
                || code == ABS_MT_POSITION_X
                || code == ABS_MT_POSITION_Y;
            if !required && !test_bit(&src_abs_bits, code as usize) {
                continue;
            }
            if unsafe { libc::ioctl(ufd, (UI_SET_ABSBIT) as _, code as c_int) } < 0 {
                if code == ABS_MT_TOUCH_MAJOR {
                    continue;
                }
                if required {
                    modern_ok = false;
                    break;
                }
                continue;
            }
            let mut ai = InputAbsInfo::default();
            if unsafe { libc::ioctl(src_fd, (eviocgabs(code as u8)) as _, &mut ai) } >= 0 {
                ai.fuzz = 0;
                ai.flat = 0;
            } else {
                match code {
                    ABS_MT_SLOT => {
                        ai.minimum = 0;
                        ai.maximum = 9;
                    }
                    ABS_MT_TRACKING_ID => {
                        ai.minimum = 0;
                        ai.maximum = 65535;
                    }
                    ABS_MT_POSITION_X => {
                        ai.minimum = dev.min_x;
                        ai.maximum = dev.max_x;
                    }
                    ABS_MT_POSITION_Y => {
                        ai.minimum = dev.min_y;
                        ai.maximum = dev.max_y;
                    }
                    ABS_MT_TOUCH_MAJOR => {
                        ai.minimum = 0;
                        ai.maximum = 255;
                    }
                    _ => {}
                }
            }
            if code == ABS_MT_TOUCH_MAJOR {
                dev.has_touch_major = true;
                if ai.maximum > ai.minimum {
                    dev.touch_major_min = ai.minimum;
                    dev.touch_major_max = ai.maximum;
                }
            }
            let abs_setup = UinputAbsSetup { code, absinfo: ai };
            if unsafe { libc::ioctl(ufd, (UI_ABS_SETUP) as _, &abs_setup) } < 0 {
                modern_ok = false;
                break;
            }
        }
    }

    if modern_ok {
        let mut hw_id = InputId {
            bustype: BUS_I2C,
            vendor: 0x2808,
            product: 0x0101,
            version: 0x0100,
        };
        unsafe {
            libc::ioctl(src_fd, (eviocgid()) as _, &mut hw_id);
        }
        if hw_id.bustype == 0 {
            hw_id.bustype = BUS_I2C;
        }
        let mut usetup = UinputSetup {
            id: hw_id,
            name: [0u8; UINPUT_MAX_NAME_SIZE],
            ff_effects_max: 0,
        };
        copy_clone_name(clone_name, &mut usetup.name);
        if unsafe { libc::ioctl(ufd, (UI_DEV_SETUP) as _, &usetup) } >= 0
            && unsafe { libc::ioctl(ufd, (UI_DEV_CREATE) as _) } >= 0
        {
            return ufd;
        }
    }

    // Legacy kernel fallback (uinput_user_dev)
    unsafe { libc::close(ufd); }
    ufd = open_uinput_node();
    if ufd < 0 {
        return -1;
    }

    let mut ok = setup_common(ufd);
    let mut udev: UinputUserDev = unsafe { zeroed() };
    copy_clone_name(clone_name, &mut udev.name);
    let mut hw_id = InputId {
        bustype: BUS_I2C,
        vendor: 0x2808,
        product: 0x0101,
        version: 0x0100,
    };
    unsafe {
        libc::ioctl(src_fd, (eviocgid()) as _, &mut hw_id);
    }
    if hw_id.bustype == 0 {
        hw_id.bustype = BUS_I2C;
    }
    udev.id = hw_id;

    for &code in &ABS_CODES {
        let required = code == ABS_MT_SLOT
            || code == ABS_MT_TRACKING_ID
            || code == ABS_MT_POSITION_X
            || code == ABS_MT_POSITION_Y;
        if !required && !test_bit(&src_abs_bits, code as usize) {
            continue;
        }
        if unsafe { libc::ioctl(ufd, (UI_SET_ABSBIT) as _, code as c_int) } < 0 {
            if required {
                ok = false;
                break;
            }
            continue;
        }
        let mut ai = InputAbsInfo::default();
        if unsafe { libc::ioctl(src_fd, (eviocgabs(code as u8)) as _, &mut ai) } >= 0 {
            let idx = code as usize;
            udev.absmin[idx] = ai.minimum;
            udev.absmax[idx] = ai.maximum;
            udev.absfuzz[idx] = 0;
            udev.absflat[idx] = 0;
        }
    }

    if udev.absmax[ABS_MT_SLOT as usize] <= 0 {
        udev.absmax[ABS_MT_SLOT as usize] = 9;
    }
    if udev.absmax[ABS_MT_TRACKING_ID as usize] <= 0 {
        udev.absmax[ABS_MT_TRACKING_ID as usize] = 65535;
    }
    if udev.absmax[ABS_MT_POSITION_X as usize] <= 0 {
        udev.absmin[ABS_MT_POSITION_X as usize] = dev.min_x;
        udev.absmax[ABS_MT_POSITION_X as usize] = dev.max_x;
    }
    if udev.absmax[ABS_MT_POSITION_Y as usize] <= 0 {
        udev.absmin[ABS_MT_POSITION_Y as usize] = dev.min_y;
        udev.absmax[ABS_MT_POSITION_Y as usize] = dev.max_y;
    }

    let udev_size = size_of::<UinputUserDev>();
    let written = unsafe { libc::write(ufd, (&udev as *const UinputUserDev).cast(), udev_size) };
    if !ok || written != udev_size as isize || unsafe { libc::ioctl(ufd, (UI_DEV_CREATE) as _) } < 0 {
        unsafe { libc::close(ufd); }
        return -1;
    }
    ufd
}

pub fn destroy_uinput_clone(ufd: c_int) {
    if ufd >= 0 {
        unsafe {
            libc::ioctl(ufd, (UI_DEV_DESTROY) as _);
            libc::close(ufd);
        }
    }
}

pub struct FrameBatch {
    buf: [InputEvent; 1024],
    pub count: usize,
}

impl FrameBatch {
    pub fn new() -> Self {
        Self {
            buf: [InputEvent::default(); 1024],
            count: 0,
        }
    }

    #[inline]
    pub fn push(&mut self, ufd: c_int, type_: u16, code: u16, value: i32) {
        if self.count >= 1008 {
            self.flush(ufd, false);
        }
        self.buf[self.count] = InputEvent {
            time: unsafe { zeroed() },
            type_,
            code,
            value,
        };
        self.count += 1;
    }

    #[inline]
    pub fn flush(&mut self, ufd: c_int, add_syn: bool) {
        if add_syn && self.count > 0 {
            self.buf[self.count] = InputEvent {
                time: unsafe { zeroed() },
                type_: EV_SYN,
                code: SYN_REPORT,
                value: 0,
            };
            self.count += 1;
        }
        if self.count > 0 {
            let total = self.count * size_of::<InputEvent>();
            let base_ptr = self.buf.as_ptr() as *const u8;
            let mut offset: usize = 0;
            let mut eagain_waits: u8 = 0;
            let mut eintr_retries: u8 = 0;
            while offset < total {
                let w = unsafe {
                    libc::write(ufd, base_ptr.add(offset).cast(), total - offset)
                };
                if w > 0 {
                    offset += w as usize;
                    eagain_waits = 0;
                    continue;
                }
                let err = last_errno();
                if err == EINTR && eintr_retries < 16 {
                    eintr_retries += 1;
                    continue;
                }
                if err == EAGAIN && eagain_waits < 10 {
                    eagain_waits += 1;
                    let mut pfd = PollFd {
                        fd: ufd,
                        events: POLLOUT,
                        revents: 0,
                    };
                    let _ = unsafe { libc::poll(&mut pfd, 1 as _, 2) };
                    continue;
                }
                break;
            }
            self.count = 0;
        }
    }
}

#[inline]
pub fn ensure_slot(batch: &mut FrameBatch, ufd: c_int, slot_idx: i32, last_emitted_slot: &mut i32) {
    if *last_emitted_slot != slot_idx {
        batch.push(ufd, EV_ABS, ABS_MT_SLOT, slot_idx);
        *last_emitted_slot = slot_idx;
    }
}

#[inline]
pub fn emit_cached_aux(batch: &mut FrameBatch, ufd: c_int, sl: &mut SlotState) {
    if sl.has_dirty_touch_major {
        batch.push(ufd, EV_ABS, ABS_MT_TOUCH_MAJOR, sl.last_touch_major);
        sl.has_dirty_touch_major = false;
    }
    if sl.has_dirty_pressure {
        batch.push(ufd, EV_ABS, ABS_MT_PRESSURE, sl.last_pressure);
        sl.has_dirty_pressure = false;
    }
}

/// Guaranteed non-zero touch_major & pressure emission on EVERY finger/button DOWN!
/// Fixes Android InputReader dropping/delaying secondary multi-touch buttons whose
/// kernel uinput state stayed at 0 on fresh slots.
#[inline]
pub fn emit_down_aux(batch: &mut FrameBatch, ufd: c_int, dev: &TouchDevice, sl: &mut SlotState) {
    if dev.has_touch_major && dev.touch_major_max > dev.touch_major_min {
        let min_nz = (dev.touch_major_min + 1).min(dev.touch_major_max);
        let fallback = (dev.touch_major_min + 6).min(dev.touch_major_max);
        let val = if sl.last_touch_major > dev.touch_major_min {
            clamp_i(sl.last_touch_major, min_nz, dev.touch_major_max)
        } else {
            fallback
        };
        sl.last_touch_major = val;
        sl.has_dirty_touch_major = false;
        batch.push(ufd, EV_ABS, ABS_MT_TOUCH_MAJOR, val);
    }
    if dev.has_pressure && dev.pressure_max > dev.pressure_min {
        let min_nz = (dev.pressure_min + 1).min(dev.pressure_max);
        let fallback = (dev.pressure_min + 32).min(dev.pressure_max);
        let val = if sl.last_pressure > dev.pressure_min {
            clamp_i(sl.last_pressure, min_nz, dev.pressure_max)
        } else {
            fallback
        };
        sl.last_pressure = val;
        sl.has_dirty_pressure = false;
        batch.push(ufd, EV_ABS, ABS_MT_PRESSURE, val);
    }
}

/// Guaranteed non-duplicate evdev zero-velocity brake anchor (never dropped by Linux evdev).
#[inline]
pub fn push_brake_anchor(
    batch: &mut FrameBatch,
    ufd: c_int,
    dev: &TouchDevice,
    sl: &mut SlotState,
    slot_idx: i32,
    last_emitted_slot: &mut i32,
) {
    ensure_slot(batch, ufd, slot_idx, last_emitted_slot);
    if dev.has_touch_major && dev.touch_major_max > dev.touch_major_min {
        let cur = clamp_i(sl.last_touch_major, dev.touch_major_min, dev.touch_major_max);
        let next = if cur >= dev.touch_major_max { cur - 1 } else { cur + 1 };
        sl.last_touch_major = next;
        sl.has_dirty_touch_major = false;
        batch.push(ufd, EV_ABS, ABS_MT_TOUCH_MAJOR, next);
    } else if dev.has_pressure && dev.pressure_max > dev.pressure_min {
        let cur = clamp_i(sl.last_pressure, dev.pressure_min, dev.pressure_max);
        let next = if cur >= dev.pressure_max { cur - 1 } else { cur + 1 };
        sl.last_pressure = next;
        sl.has_dirty_pressure = false;
        batch.push(ufd, EV_ABS, ABS_MT_PRESSURE, next);
    }
    batch.push(ufd, EV_ABS, ABS_MT_POSITION_X, sl.virt_x);
    batch.push(ufd, EV_ABS, ABS_MT_POSITION_Y, sl.virt_y);
}

pub fn release_all_slots(ufd: c_int, slots: &mut [SlotState; 16], last_emitted_slot: &mut i32) {
    let mut batch = FrameBatch::new();
    let mut any = false;
    for (s, sl) in slots.iter_mut().enumerate() {
        if sl.active {
            if !sl.virtually_lifted {
                batch.push(ufd, EV_ABS, ABS_MT_SLOT, s as i32);
                *last_emitted_slot = s as i32;
                batch.push(ufd, EV_ABS, ABS_MT_TRACKING_ID, -1);
                any = true;
            }
            sl.reset_keep_kernel_cache();
        }
    }
    if any {
        batch.push(ufd, EV_KEY, BTN_TOUCH, 0);
        batch.push(ufd, EV_KEY, BTN_TOOL_FINGER, 0);
        batch.flush(ufd, true);
    }
}
