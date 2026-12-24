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
    let max_unity_step = short_span * 0.24;

    // 100% BUTTON GUARD: taps & held HUD buttons (fire/crouch/jump/scope) never trigger chunks!
    let from_down_x = (sl.real_x - sl.down_x) as f32;
    let from_down_y = (sl.real_y - sl.down_y) as f32;
    let dist_from_down = (from_down_x * from_down_x + from_down_y * from_down_y).sqrt();
    if !sl.moved_once && dist_from_down < (short_span * 0.011) {
        dec.should_emit = true;
        dec.step_x = raw_dx;
        dec.step_y = raw_dy;
        dec.sub_chunks = 1;
        return dec;
    }

    let raw_mag = ((raw_dx * raw_dx + raw_dy * raw_dy) as f32).sqrt();
    let default_dt = clamp_f(hw_interval_ms * 1e-3_f32, 0.002, 0.017);
    let dt_sec = if sl.moved_once && sl.last_hw_move_us > 0 && sample_us > sl.last_hw_move_us {
        let dus = sample_us - sl.last_hw_move_us;
        if (400..=250_000).contains(&dus) {
            clamp_f((dus as f32) * 1e-6_f32, 0.0015, 0.025)
        } else { default_dt }
    } else { default_dt };
    let norm_spd = (raw_mag / short_span) / dt_sec;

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

    let chunk_val = clamp_f(cfg.chunk_px, 0.0, 60.0);
    let swapped = (surface_rot & 1) == 1;
    let phase_norm = clamp_f(cfg.phase_lead_gain / 4.0, 0.0, 1.0);

    // Crisp punch boost for non-iOS teleport presets (never sluggish)
    let sharp_boost = if chunk_val >= 10.0 { 1.18 + phase_norm * 0.34 } else { 1.0 };
    let gx = clamp_f(cfg.gain * cfg.gain_x * cfg.axis_scale_x * sharp_boost, 0.50, 3.20);
    let gy = clamp_f(cfg.gain * cfg.gain_y * cfg.axis_scale_y * (1.0 + (sharp_boost - 1.0) * 0.55), 0.50, 2.80);

    let (t_dx, t_dy) = if swapped {
        ((raw_dx as f32) * gy, (raw_dy as f32) * gx)
    } else {
        ((raw_dx as f32) * gx, (raw_dy as f32) * gy)
    };

    if is_rev {
        if (t_dx * sl.accum_x) < 0.0 { sl.accum_x = 0.0; }
        if (t_dy * sl.accum_y) < 0.0 { sl.accum_y = 0.0; }
        sl.last_emit_ms = 0;
    }

    sl.accum_x += t_dx;
    sl.accum_y += t_dy;
    sl.total_travel_px = (sl.total_travel_px + raw_mag).min(100_000.0);
    sl.last_hw_move_ms = now_ms;
    sl.last_hw_move_us = sample_us;
    sl.prev_speed = sl.last_speed;
    sl.last_speed = raw_mag;
    sl.last_spd_s = norm_spd;
    sl.last_dx = raw_dx as f32;
    sl.last_dy = raw_dy as f32;
    breathe_contact_aux(sl, dev, now_ms);

    // iOS Smooth (<10): clean immediate 1:1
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

    // RAZOR-SHARP TELEPORT CHUNKS (Unity-safe 5%..14% short_span + instant 1-frame flick snap)
    let chunk_norm = clamp_f((chunk_val - 10.0) / 50.0, 0.0, 1.0);
    let step_h = short_span * (0.048 + chunk_norm * 0.068 + phase_norm * 0.024);

    let (acc_h, acc_v) = if swapped { (sl.accum_y, sl.accum_x) } else { (sl.accum_x, sl.accum_y) };
    let pure_vertical = acc_v.abs() > (acc_h.abs() * 1.45);
    let req_step = if pure_vertical { step_h * 0.25 } else { step_h };

    let accum_mag = (sl.accum_x * sl.accum_x + sl.accum_y * sl.accum_y).sqrt();

    // Instant flick snap: triggers on fast whip without waiting for full chunk drag
    let flick_th = 1.65 - phase_norm * 0.45;
    let flick_trigger = short_span * 0.022;
    let flick_ready = !sl.moved_once || sl.last_emit_ms == 0 || (now_ms - sl.last_emit_ms) >= 24;
    let is_instant_flick = !pure_vertical && flick_ready && norm_spd >= flick_th && accum_mag >= flick_trigger;

    if !is_instant_flick && accum_mag < req_step {
        return dec;
    }

    let (mut emit_x, mut emit_y) = (sl.accum_x, sl.accum_y);

    if is_instant_flick && accum_mag > 1e-4 {
        let flick_boost = 1.85 + phase_norm * 0.80;
        let target_mag = (accum_mag * flick_boost).max(step_h).min(max_unity_step);
        let scale = target_mag / accum_mag;
        emit_x *= scale;
        emit_y *= scale;
    } else if accum_mag > max_unity_step && accum_mag > 1e-4 {
        let scale = max_unity_step / accum_mag;
        emit_x *= scale;
        emit_y *= scale;
    }

    // Head-level horizontal rail on fast flicks & chunks
    if !pure_vertical && acc_h.abs() > (acc_v.abs() * 2.4) {
        let v_keep = if is_instant_flick { 0.35 } else { 0.48 };
        if swapped { emit_x *= v_keep; } else { emit_y *= v_keep; }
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
