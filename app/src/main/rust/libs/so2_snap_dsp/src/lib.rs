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
    _hw_interval_ms: f32, _razor_chunk_px: f32, surface_rot: u8,
) -> SnapDecision {
    let mut dec = SnapDecision::default();
    if raw_dx == 0 && raw_dy == 0 { return dec; }

    let short_span = (dev.max_x - dev.min_x).min(dev.max_y - dev.min_y).max(480) as f32;
    let raw_mag = ((raw_dx * raw_dx + raw_dy * raw_dy) as f32).sqrt();

    if cfg.spike_filter && raw_mag > (short_span / 2.2) && sl.last_speed < (raw_mag * 0.22) {
        dec.blocked_spike = true;
        return dec;
    }

    sl.tap_lock_broken = true; sl.anchor_broken = true;
    sl.brake_until_ms = 0; sl.settle_until_ms = 0;
    sl.pending_hard_brake = false; sl.need_pause_brake = false;
    sl.inertia_vx = 0.0; sl.inertia_vy = 0.0;
    sl.lead_debt_x = 0.0; sl.lead_debt_y = 0.0;
    sl.pred_debt_x = 0.0; sl.pred_debt_y = 0.0;
    sl.micro_debt_x = 0.0; sl.micro_debt_y = 0.0;

    let prev_mag = (sl.last_dx * sl.last_dx + sl.last_dy * sl.last_dy).sqrt();
    let is_rev = sl.moved_once && prev_mag > 0.5 && raw_mag > 0.5
        && (((raw_dx as f32) * sl.last_dx + (raw_dy as f32) * sl.last_dy) / (raw_mag * prev_mag)) < -0.20;

    // Strict 1:1 linear base (zero speed acceleration)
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
    sl.last_dx = raw_dx as f32;
    sl.last_dy = raw_dy as f32;
    breathe_contact_aux(sl, dev, now_ms);

    let chunk_val = clamp_f(cfg.chunk_px, 0.0, 60.0);

    // iOS Smooth (<10): immediate smooth 1:1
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

    // MEGA QUANTIZED TELEPORT CHUNKS (0.08 .. 0.48 * short_span -> ~3-4.5 tiles at high/max!)
    let chunk_norm = clamp_f((chunk_val - 10.0) / 50.0, 0.0, 1.0);
    let phase_norm = clamp_f(cfg.phase_lead_gain / 4.0, 0.0, 1.0);
    let step_h = short_span * (0.08 + chunk_norm * 0.28 + phase_norm * 0.12);

    let (acc_h, acc_v) = if swapped { (sl.accum_y, sl.accum_x) } else { (sl.accum_x, sl.accum_y) };
    let pure_vertical = acc_v.abs() > (acc_h.abs() * 1.55);
    let req_step = if pure_vertical { step_h * 0.35 } else { step_h };

    let accum_mag = (sl.accum_x * sl.accum_x + sl.accum_y * sl.accum_y).sqrt();
    if accum_mag < req_step {
        return dec;
    }

    // Keep fast horizontal teleport flat on head level
    let (mut emit_x, mut emit_y) = (sl.accum_x, sl.accum_y);
    if !pure_vertical && acc_h.abs() > (acc_v.abs() * 3.0) {
        if swapped { emit_x *= 0.50; } else { emit_y *= 0.50; }
    }

    let sx = emit_x.round() as i32;
    let sy = emit_y.round() as i32;
    sl.accum_x = 0.0;
    sl.accum_y = 0.0;

    if sx != 0 || sy != 0 {
        sl.moved_once = true;
        sl.last_emit_ms = now_ms;
        dec.should_emit = true;
        dec.step_x = sx;
        dec.step_y = sy;
        dec.fired_jerk = true;
        dec.sub_chunks = 1;
    }
    dec
}

#[inline]
pub fn settle_exact_remainder(sl: &mut SlotState, _dev: &TouchDevice, _strict_1x: bool, _now_ms: i64) -> Option<(i32, i32)> {
    let _ = drain_kalman_residual(sl);
    sl.accum_x = 0.0;
    sl.accum_y = 0.0;
    None
}
