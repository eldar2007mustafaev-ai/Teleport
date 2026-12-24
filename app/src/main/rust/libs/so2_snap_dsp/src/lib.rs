#![allow(unused_imports, unused_variables, dead_code)]
use so2_evdev::{clamp_f, clamp_i, SlotState, TouchDevice};
use so2_ipc_cfg::RelayTuningConfig;
use so2_input_envelope::breathe_contact_aux;
use so2_kalman_stab::drain_kalman_residual;

#[derive(Copy, Clone, Default)]
pub struct SnapDecision {
    pub should_emit: bool, pub step_x: i32, pub step_y: i32,
    pub fired_jerk: bool, pub blocked_spike: bool,
    pub arm_hard_brake: bool, pub arm_rebound_clamp: bool, pub sub_chunks: u8,
}

#[inline]
pub fn shape_axis_and_deadzone(
    raw_dx: f32, raw_dy: f32, effective_dz: f32,
    _cfg: &RelayTuningConfig, _cs: f32, _swapped: bool, _v_scale: f32,
) -> (f32, f32) {
    if effective_dz > 0.001 && (raw_dx * raw_dx + raw_dy * raw_dy).sqrt() < effective_dz {
        return (0.0, 0.0);
    }
    (raw_dx, raw_dy)
}

#[inline]
pub fn process_razor_delta(
    sl: &mut SlotState, dev: &TouchDevice, cfg: &RelayTuningConfig,
    raw_dx: i32, raw_dy: i32, now_ms: i64, sample_us: i64,
    hw_interval_ms: f32, _razor_chunk_px: f32, surface_rot: u8,
) -> SnapDecision {
    let mut dec = SnapDecision::default();
    if raw_dx == 0 && raw_dy == 0 { return dec; }

    let cs = dev.coord_scale.max(0.5);
    let raw_mag = ((raw_dx * raw_dx + raw_dy * raw_dy) as f32).sqrt();
    let default_dt = clamp_f(hw_interval_ms * 1e-3_f32, 0.002, 0.017);
    let dt_sec = if sl.moved_once && sl.last_hw_move_us > 0 && sample_us > sl.last_hw_move_us {
        let dus = sample_us - sl.last_hw_move_us;
        if (400..=250_000).contains(&dus) {
            clamp_f((dus as f32) * 1e-6_f32, 0.0015, 0.025)
        } else { default_dt }
    } else { default_dt };
    let raw_spd_s = (raw_mag / cs) / dt_sec;
    let prev_spd_s = sl.last_spd_s;

    if cfg.spike_filter {
        let short_span = (dev.max_x - dev.min_x).min(dev.max_y - dev.min_y) as f32;
        if raw_mag > (short_span / 3.5).max(260.0 * cs) && sl.last_speed < (raw_mag * 0.28) {
            dec.blocked_spike = true; return dec;
        }
    }

    // Zero brakes, zero settle, zero inertia, zero debt
    sl.tap_lock_broken = true; sl.anchor_broken = true;
    sl.brake_until_ms = 0; sl.settle_until_ms = 0;
    sl.pending_hard_brake = false; sl.need_pause_brake = false;
    sl.inertia_vx = 0.0; sl.inertia_vy = 0.0;
    sl.lead_debt_x = 0.0; sl.lead_debt_y = 0.0;
    sl.pred_debt_x = 0.0; sl.pred_debt_y = 0.0;
    sl.micro_debt_x = 0.0; sl.micro_debt_y = 0.0;

    let prev_mag = (sl.last_dx * sl.last_dx + sl.last_dy * sl.last_dy).sqrt();
    let is_rev = sl.moved_once && prev_mag > 0.5 && raw_mag > 0.5
        && (((raw_dx as f32) * sl.last_dx + (raw_dy as f32) * sl.last_dy) / (raw_mag * prev_mag)) < -0.25;

    // Pure 1:1 linear base (zero speed acceleration)
    let swapped = (surface_rot & 1) == 1;
    let gx = clamp_f(cfg.gain * cfg.gain_x * cfg.axis_scale_x, 0.50, 2.50);
    let gy = clamp_f(cfg.gain * cfg.gain_y * cfg.axis_scale_y, 0.50, 2.50);
    let (t_dx, t_dy) = if swapped {
        ((raw_dx as f32) * gy, (raw_dy as f32) * gx)
    } else {
        ((raw_dx as f32) * gx, (raw_dy as f32) * gy)
    };

    if is_rev {
        if (t_dx * sl.accum_x) < 0.0 { sl.accum_x = 0.0; }
        if (t_dy * sl.accum_y) < 0.0 { sl.accum_y = 0.0; }
    }

    sl.accum_x += t_dx;
    sl.accum_y += t_dy;
    sl.last_hw_move_ms = now_ms;
    sl.last_hw_move_us = sample_us;
    sl.prev_speed = sl.last_speed;
    sl.last_speed = raw_mag;
    sl.last_spd_s = raw_spd_s;
    sl.last_dx = raw_dx as f32;
    sl.last_dy = raw_dy as f32;
    breathe_contact_aux(sl, dev, now_ms);

    let chunk_val = clamp_f(cfg.chunk_px, 0.0, 60.0);

    // iOS Smooth (<10): immediate 1:1 emit
    if chunk_val < 10.0 {
        let sx = sl.accum_x.trunc() as i32;
        let sy = sl.accum_y.trunc() as i32;
        sl.accum_x -= sx as f32;
        sl.accum_y -= sy as f32;
        if sx != 0 || sy != 0 {
            sl.moved_once = true; sl.last_emit_ms = now_ms;
            dec.should_emit = true; dec.step_x = sx; dec.step_y = sy; dec.sub_chunks = 1;
        }
        return dec;
    }

    // TRUE IMPULSE-ACCUMULATOR CHUNKS:
    // Holds movement until accumulated impulse reaches `step`, then throws ENTIRE chunk in 1 frame!
    let chunk_norm = clamp_f((chunk_val - 10.0) / 50.0, 0.0, 1.0);
    let phase_norm = clamp_f(cfg.phase_lead_gain / 4.0, 0.0, 1.0);
    let short_px = ((dev.max_x - dev.min_x).min(dev.max_y - dev.min_y) as f32 / cs).max(480.0);
    let screen_scale = clamp_f(short_px / 1080.0, 0.85, 1.35);
    let step = (18.0 + chunk_norm * 36.0 + phase_norm * 12.0) * screen_scale * cs;

    let accum_mag = (sl.accum_x * sl.accum_x + sl.accum_y * sl.accum_y).sqrt();
    let flick_end_brake = prev_spd_s >= 380.0 && raw_spd_s < (prev_spd_s * 0.42);

    let (sx, sy, fired) = if accum_mag >= step {
        // Throw the entire accumulated impulse out in 1 single teleport jump!
        (sl.accum_x.round() as i32, sl.accum_y.round() as i32, true)
    } else if flick_end_brake && accum_mag >= (step * 0.35) {
        // End of fast flick: dump remaining impulse immediately -> zero post-flick stop
        (sl.accum_x.round() as i32, sl.accum_y.round() as i32, true)
    } else {
        // Keep holding & accumulating impulse (NO mid-drag 16ms smooth fallback!)
        return dec;
    };

    sl.accum_x -= sx as f32;
    sl.accum_y -= sy as f32;
    if sx != 0 || sy != 0 {
        sl.moved_once = true;
        sl.last_emit_ms = now_ms;
        dec.should_emit = true;
        dec.step_x = sx;
        dec.step_y = sy;
        dec.fired_jerk = fired;
        dec.sub_chunks = 1;
    }
    dec
}

#[inline]
pub fn settle_exact_remainder(sl: &mut SlotState, dev: &TouchDevice, _strict_1x: bool, now_ms: i64) -> Option<(i32, i32)> {
    let _ = drain_kalman_residual(sl);
    let rx = sl.accum_x.round() as i32;
    let ry = sl.accum_y.round() as i32;
    let recent = sl.last_hw_move_ms > 0 && (now_ms - sl.last_hw_move_ms) <= 60;
    sl.accum_x = 0.0;
    sl.accum_y = 0.0;
    if !recent || (rx == 0 && ry == 0) { return None; }
    let nx = clamp_i(sl.virt_x + rx, dev.min_x + 1, dev.max_x - 1);
    let ny = clamp_i(sl.virt_y + ry, dev.min_y + 1, dev.max_y - 1);
    if nx != sl.virt_x || ny != sl.virt_y { Some((nx, ny)) } else { None }
}
