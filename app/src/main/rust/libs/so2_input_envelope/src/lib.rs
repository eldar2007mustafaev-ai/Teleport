#![allow(non_camel_case_types)]

use so2_evdev::{clamp_f, clamp_i, SlotState, TouchDevice};

/// Layer 30 Organic Touch Envelope (v134):
/// Zero-allocation, <15ns per-frame natural touch-stream shaping (100% 144-240Hz safe):
/// 1) Human Kinematic Velocity Envelope: bounds synthetic displacement smoothly inside
///    natural finger velocity limits without clipping normal flicks.
/// 2) Anti-Rail Sub-Pixel Micro-Entropy: prevents artificial zero-variance straight lines
///    when axis-lock / straightening holds an orthogonal axis flat for >= 4 consecutive frames.
/// 3) Organic Contact Micro-Breathing: preserves natural ±1 sensor variation on touch_major & pressure.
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
fn unit_signed(r: u64) -> f32 {
    let norm = ((r & 0xFFFF) as f32) / 32767.5 - 1.0;
    clamp_f(norm, -1.0, 1.0)
}

#[inline]
pub fn apply_organic_envelope(
    sl: &mut SlotState,
    raw_dx: f32,
    raw_dy: f32,
    mut out_dx: f32,
    mut out_dy: f32,
    now_ms: i64,
    cs: f32,
) -> (f32, f32) {
    let raw_mag = (raw_dx * raw_dx + raw_dy * raw_dy).sqrt();
    let out_mag = (out_dx * out_dx + out_dy * out_dy).sqrt();

    // 1. Human Kinematic Velocity Envelope
    if raw_mag >= (1.5 * cs) {
        let max_human_mag = raw_mag * 1.48 + (4.5 * cs);
        if out_mag > max_human_mag && out_mag > 1e-4 {
            let scale = max_human_mag / out_mag;
            out_dx *= scale;
            out_dy *= scale;
        }
    }

    // 2. Anti-Rail Sub-Pixel Micro-Entropy
    let ax = out_dx.abs();
    let ay = out_dy.abs();
    let flat_y = ax >= (2.2 * cs) && ay <= (0.04 * cs);
    let flat_x = ay >= (2.2 * cs) && ax <= (0.04 * cs);

    if flat_y || flat_x {
        if sl.anti_rail_streak < 250 {
            sl.anti_rail_streak += 1;
        }
        if sl.anti_rail_streak >= 4 {
            let salt = (now_ms as u64)
                .wrapping_add((sl.virt_x as u64).wrapping_shl(16))
                .wrapping_add(sl.virt_y as u64);
            let r = next_prng(&mut sl.entropy_seed, salt);
            let jitter = unit_signed(r) * (0.12 * cs);
            if flat_y {
                out_dy += jitter;
            } else {
                out_dx += jitter;
            }
            sl.anti_rail_streak = 1;
        }
    } else {
        sl.anti_rail_streak = 0;
    }

    (out_dx, out_dy)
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
