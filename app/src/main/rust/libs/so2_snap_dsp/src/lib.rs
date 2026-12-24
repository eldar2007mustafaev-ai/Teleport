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

    let sp_x = (dev.max_x - dev.min_x).max(480) as f32;
    let sp_y = (dev.max_y - dev.min_y).max(480) as f32;
    let short_span = sp_x.min(sp_y);
    let cs = dev.coord_scale.max(0.5);

    // 100% HUD button protection: tiny taps never hold or recenter
    let fdx = (sl.real_x - sl.down_x) as f32;
    let fdy = (sl.real_y - sl.down_y) as f32;
    if !sl.moved_once && (fdx * fdx + fdy * fdy).sqrt() < (short_span * 0.0085) {
        dec.should_emit = true; dec.step_x = raw_dx; dec.step_y = raw_dy; dec.sub_chunks = 1;
        return dec;
    }

    let raw_mag = ((raw_dx * raw_dx + raw_dy * raw_dy) as f32).sqrt();
    let default_dt = clamp_f(hw_interval_ms * 1e-3_f32, 0.002, 0.017);
    let dt_sec = if sl.moved_once && sl.last_hw_move_us > 0 && sample_us > sl.last_hw_move_us {
        let dus = sample_us - sl.last_hw_move_us;
        if (400..=250_000).contains(&dus) { clamp_f((dus as f32) * 1e-6_f32, 0.0015, 0.025) } else { default_dt }
    } else { default_dt };
    let norm_spd = (raw_mag / short_span) / dt_sec;

    if cfg.spike_filter && raw_mag > (short_span / 2.0) && sl.last_speed < (raw_mag * 0.22) {
        dec.blocked_spike = true; return dec;
    }

    let prev_mag = (sl.last_dx * sl.last_dx + sl.last_dy * sl.last_dy).sqrt();
    let is_rev = sl.moved_once && prev_mag > 0.5 && raw_mag > 0.5
        && (((raw_dx as f32) * sl.last_dx + (raw_dy as f32) * sl.last_dy) / (raw_mag * prev_mag)) < -0.20;
    if is_rev {
        sl.accum_x = 0.0; sl.accum_y = 0.0; sl.brake_until_ms = 0; sl.last_emit_ms = 0;
    }

    let pid = cfg.preset_id; // 1=Резкая, 3=iOS, 4=ROG Phone, 5=Ультра, 6=Свой
    let dz_px = cfg.deadzone_px * cs;
    if dz_px > 0.05 && raw_mag < dz_px {
        sl.last_hw_move_ms = now_ms; sl.last_hw_move_us = sample_us;
        return dec;
    }

    let swapped = (surface_rot & 1) == 1;
    let gx = clamp_f(cfg.gain * cfg.gain_x * cfg.axis_scale_x, 0.50, 2.80);
    let gy = clamp_f(cfg.gain * cfg.gain_y * cfg.axis_scale_y, 0.50, 2.80);
    let (mut t_dx, mut t_dy) = if swapped {
        ((raw_dx as f32) * gy, (raw_dy as f32) * gx)
    } else {
        ((raw_dx as f32) * gx, (raw_dy as f32) * gy)
    };

    sl.last_hw_move_ms = now_ms; sl.last_hw_move_us = sample_us;
    sl.prev_speed = sl.last_speed; sl.last_speed = raw_mag; sl.last_spd_s = norm_spd;
    sl.last_dx = raw_dx as f32; sl.last_dy = raw_dy as f32;
    sl.total_travel_px = (sl.total_travel_px + raw_mag).min(100_000.0);
    breathe_contact_aux(sl, dev, now_ms);

    let chunk_val = clamp_f(cfg.chunk_px, 0.0, 60.0);

    // === 3 · iOS (Smooth 1:1 with silky micro-tremor stabilization, zero chunks) ===
    if pid == 3 || chunk_val < 10.0 {
        let alpha = clamp_f(0.42 + norm_spd * 0.48, 0.42, 1.0);
        let fx = sl.ema_vx + (t_dx - sl.ema_vx) * alpha;
        let fy = sl.ema_vy + (t_dy - sl.ema_vy) * alpha;
        sl.ema_vx = fx; sl.ema_vy = fy;
        sl.kalman_res_x += t_dx - fx; sl.kalman_res_y += t_dy - fy;
        let drain = if norm_spd < 0.25 { 0.18 } else { 0.55 };
        let rx = sl.kalman_res_x * drain; let ry = sl.kalman_res_y * drain;
        sl.kalman_res_x -= rx; sl.kalman_res_y -= ry;
        sl.accum_x += fx + rx; sl.accum_y += fy + ry;
        let sx = sl.accum_x.trunc() as i32; let sy = sl.accum_y.trunc() as i32;
        sl.accum_x -= sx as f32; sl.accum_y -= sy as f32;
        if sx != 0 || sy != 0 {
            sl.moved_once = true; sl.last_emit_ms = now_ms;
            dec.should_emit = true; dec.step_x = sx; dec.step_y = sy; dec.sub_chunks = 1;
        }
        return dec;
    }

    // Post-flick stop window (Резкая / Свой with settle_ms): locks crosshair on head
    if sl.brake_until_ms > now_ms && norm_spd < 1.35 {
        t_dx *= 0.18; t_dy *= 0.18;
    }
    // Dead-still tap lock for Резкая & Ультра (zero crosshair float while tapping)
    if (pid == 1 || pid == 5) && norm_spd < 0.14 && raw_mag < (short_span * 0.0028) {
        return dec;
    }
    // ROG Phone micro-aim boost on slow fine tracking
    if pid == 4 && norm_spd < 0.45 {
        t_dx *= 1.16; t_dy *= 1.16;
    }

    sl.accum_x += t_dx; sl.accum_y += t_dy;
    let chunk_norm = clamp_f((chunk_val - 10.0) / 50.0, 0.0, 1.0);
    let phase_norm = clamp_f(cfg.phase_lead_gain / 4.0, 0.0, 1.0);

    // Per-preset physics: (min_step, span_step, max_step, flick_th, flick_boost, v_rail, v_recoil_k, stop_ms)
    let (s_min, s_add, max_s, f_th, f_boost, v_rail, v_rec, stop_ms): (f32, f32, f32, f32, f32, f32, f32, i64) = match pid {
        4 => (0.09, 0.10, 0.28, 2.00, 1.60 + phase_norm * 0.45, 0.52, 0.30, 0),   // ROG Phone
        1 => (0.15, 0.15, 0.40, 2.15, 2.05 + phase_norm * 0.70, 0.28, 0.28, 16),  // Резкая
        5 => (0.22, 0.24, 0.54, 1.90, 2.35 + phase_norm * 0.85, 0.30, 0.28, 10),  // Ультра
        _ => (0.06, 0.38, 0.50, 2.20 - phase_norm * 0.45, 1.25 + phase_norm * 1.45, 0.38, 0.30, cfg.settle_ms as i64),
    };

    let max_step = short_span * max_s;
    let step_h = (short_span * (s_min + chunk_norm * s_add + phase_norm * 0.04)).min(max_step);
    let (acc_h, acc_v) = if swapped { (sl.accum_y, sl.accum_x) } else { (sl.accum_x, sl.accum_y) };
    let pure_vert = acc_v.abs() > (acc_h.abs() * 1.40);
    let req_step = if pure_vert { step_h * v_rec } else { step_h };
    let accum_mag = (sl.accum_x * sl.accum_x + sl.accum_y * sl.accum_y).sqrt();

    let flick_trig = short_span * (0.055 + chunk_norm * 0.025);
    let flick_ready = !sl.moved_once || sl.last_emit_ms == 0 || (now_ms - sl.last_emit_ms) >= 52;
    let is_flick = !pure_vert && flick_ready && norm_spd >= f_th && accum_mag >= flick_trig;

    if !is_flick && accum_mag < req_step { return dec; }

    let (mut ex, mut ey) = (sl.accum_x, sl.accum_y);
    if is_flick && accum_mag > 1e-4 {
        let tgt = (accum_mag * f_boost).max(step_h * 0.92).min(max_step);
        let k = tgt / accum_mag; ex *= k; ey *= k;
        if stop_ms > 0 { sl.brake_until_ms = now_ms + stop_ms; }
    } else if accum_mag > max_step && accum_mag > 1e-4 {
        let k = max_step / accum_mag; ex *= k; ey *= k;
    }

    if !pure_vert && acc_h.abs() > (acc_v.abs() * 2.3) {
        if swapped { ex *= v_rail; } else { ey *= v_rail; }
    }

    let sx = ex.round() as i32; let sy = ey.round() as i32;
    sl.accum_x = 0.0; sl.accum_y = 0.0;
    if sx != 0 || sy != 0 {
        sl.moved_once = true; sl.last_emit_ms = now_ms;
        dec.should_emit = true; dec.step_x = sx; dec.step_y = sy;
        dec.fired_jerk = true; dec.sub_chunks = 1;
    }
    dec
}

#[inline]
pub fn settle_exact_remainder(sl: &mut SlotState, _dev: &TouchDevice, _strict_1x: bool, _now_ms: i64) -> Option<(i32, i32)> {
    let _ = drain_kalman_residual(sl);
    sl.accum_x = 0.0; sl.accum_y = 0.0; sl.ema_vx = 0.0; sl.ema_vy = 0.0;
    None
}
