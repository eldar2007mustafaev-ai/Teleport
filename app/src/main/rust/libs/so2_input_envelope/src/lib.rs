#![allow(non_camel_case_types)]

use so2_evdev::{clamp_i, SlotState, TouchDevice};

// v373: удалены невызываемые unit_signed и apply_organic_envelope — живой
// остаток модуля это next_prng + breathe_contact_aux (вызывается из snap_dsp).
#[inline]
fn next_prng(seed: &mut u64, salt: u64) -> u64 {
    let mut x = *seed ^ salt.wrapping_mul(0x9E37_79B9_7F4A_7C15);
    if x == 0 {
        x = 0xD1B5_4A32_D192_ED03;
    }
    x ^= x >> 12;
    x ^= x << 25;
    x ^= x >> 27;
    *seed = x;
    x.wrapping_mul(0x2545_F491_4F6C_DD1D)
}

#[inline]
pub fn breathe_contact_aux(sl: &mut SlotState, dev: &TouchDevice, now_ms: i64) {
    if !sl.moved_once || sl.has_dirty_touch_major || sl.has_dirty_pressure {
        return;
    }
    if (now_ms - sl.last_aux_breathe_ms) < 42 {
        return;
    }
    sl.last_aux_breathe_ms = now_ms;
    let r = next_prng(&mut sl.entropy_seed, (now_ms as u64) ^ (sl.virt_x as u64));
    let delta: i32 = match r & 3 {
        0 => -1,
        1 => 1,
        _ => 0,
    };
    if delta == 0 {
        return;
    }
    if dev.has_touch_major && (dev.touch_major_max - dev.touch_major_min) >= 8 {
        let lo = dev.touch_major_min + 2;
        let hi = dev.touch_major_max - 1;
        let next = clamp_i(sl.last_touch_major + delta, lo, hi);
        if next != sl.last_touch_major {
            sl.last_touch_major = next;
            sl.has_dirty_touch_major = true;
        }
    }
    if dev.has_pressure && (dev.pressure_max - dev.pressure_min) >= 16 {
        let lo = dev.pressure_min + 4;
        let hi = dev.pressure_max - 1;
        let next = clamp_i(sl.last_pressure + delta, lo, hi);
        if next != sl.last_pressure {
            sl.last_pressure = next;
            sl.has_dirty_pressure = true;
        }
    }
}
