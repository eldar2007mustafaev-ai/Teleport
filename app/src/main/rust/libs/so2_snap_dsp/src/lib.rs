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
    if effective_dz > 0.001 && raw_dx.hypot(raw_dy) < effective_dz { return (0.0, 0.0); }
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

    let from_d = ((sl.real_x - sl.down_x) as f32).hypot((sl.real_y - sl.down_y) as f32);
    if !sl.moved_once && from_d < (short_span * 0.015) {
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

    if cfg.spike_filter && raw_mag > (short_span * 0.48) && sl.last_speed < (raw_mag * 0.22) {
        dec.blocked_spike = true; return dec;
    }

    let in_free_cooldown = sl.brake_until_ms > now_ms;

    // Never block micro-adjustments during post-flick free glide
    if !in_free_cooldown && cfg.deadzone_px > 0.01 && raw_mag < (cfg.deadzone_px * cs) {
        sl.last_hw_move_ms = now_ms; sl.last_hw_move_us = sample_us; return dec;
    }
    if !sl.anchor_broken && cfg.noise_zone_px > 0.05 && from_d < (cfg.noise_zone_px * cs * 1.5) {
        sl.last_hw_move_ms = now_ms; sl.last_hw_move_us = sample_us; return dec;
    }
    sl.anchor_broken = true;

    let chunk_val = clamp_f(cfg.chunk_px, 0.0, 60.0);
    let cn = clamp_f(chunk_val / 60.0, 0.0, 1.0);
    let pn = clamp_f(cfg.phase_lead_gain / 4.0, 0.0, 1.0);
    let flick_spd_th = 1.95 - cn * 0.30; // 1.65..1.95 spans/sec: calm aim stays free, true flick teleports

    // Reversal handling: abort active charge cleanly, but NEVER kill free-glide on calm micro-corrections!
    let prev_mag = sl.last_dx.hypot(sl.last_dy);
    if sl.moved_once && prev_mag > 0.5 && raw_mag > 0.5 {
        let dot = ((raw_dx as f32) * sl.last_dx + (raw_dy as f32) * sl.last_dy) / (raw_mag * prev_mag);
        if dot < -0.26 && sl.boost_ema > 0.0 {
            sl.accum_x = 0.0; sl.accum_y = 0.0; sl.boost_ema = 0.0; sl.v_intent_accum = 0.0;
        } else if dot < -0.35 && in_free_cooldown && norm_spd >= (flick_spd_th * 1.25) {
            sl.brake_until_ms = 0; sl.accum_x = 0.0; sl.accum_y = 0.0;
        }
    }

    let prev_spd = sl.last_spd_s;
    sl.last_hw_move_ms = now_ms; sl.last_hw_move_us = sample_us;
    sl.prev_speed = sl.last_speed; sl.last_speed = raw_mag; sl.last_spd_s = norm_spd;
    sl.last_dx = raw_dx as f32; sl.last_dy = raw_dy as f32;
    sl.total_travel_px = (sl.total_travel_px + raw_mag).min(100_000.0);
    breathe_contact_aux(sl, dev, now_ms);

    let in_free_now = sl.brake_until_ms > now_ms;
    let swapped = (surface_rot & 1) == 1;

    // Calm 1:1 tracking right after flick (no harsh micro/inertia surges!)
    let (gx, gy) = if in_free_now {
        let base_g = clamp_f(cfg.gain, 0.70, 1.15);
        (base_g, base_g)
    } else {
        let micro_k = if cfg.micro_boost_gain > 0.005 && norm_spd < 0.50 {
            1.0 + cfg.micro_boost_gain * 0.55 * (1.0 - norm_spd / 0.50)
        } else { 1.0 };
        let inertia_k = if cfg.inertia_comp > 0.005 && norm_spd >= (flick_spd_th * 0.75) && norm_spd > (prev_spd * 1.20) {
            1.0 + cfg.inertia_comp * 0.55
        } else { 1.0 };
        (
            clamp_f(cfg.gain * cfg.gain_x * cfg.axis_scale_x * micro_k * inertia_k, 0.50, 2.80),
            clamp_f(cfg.gain * cfg.gain_y * cfg.axis_scale_y * micro_k * inertia_k, 0.50, 2.80),
        )
    };

    let (mut t_dx, mut t_dy) = if swapped {
        ((raw_dx as f32) * gy, (raw_dy as f32) * gx)
    } else {
        ((raw_dx as f32) * gx, (raw_dy as f32) * gy)
    };

    let smooth_k = clamp_f(cfg.kalman_strength.max(cfg.tremor_damp * 0.60), 0.0, 0.85);
    if smooth_k > 0.01 {
        let a = clamp_f((1.0 - smooth_k * 0.72) + norm_spd * 0.35, 0.22, 1.0);
        let fx = sl.ema_vx + (t_dx - sl.ema_vx) * a;
        let fy = sl.ema_vy + (t_dy - sl.ema_vy) * a;
        sl.ema_vx = fx; sl.ema_vy = fy;
        sl.kalman_res_x += t_dx - fx; sl.kalman_res_y += t_dy - fy;
        let dr = if norm_spd < 0.25 { 0.16 } else { 0.55 };
        let rx = sl.kalman_res_x * dr; let ry = sl.kalman_res_y * dr;
        sl.kalman_res_x -= rx; sl.kalman_res_y -= ry;
        t_dx = fx + rx; t_dy = fy + ry;
    }

    let (cur_h, cur_v) = if swapped { (t_dy, t_dx) } else { (t_dx, t_dy) };
    let pure_vert = cfg.recoil_grip && cur_v.abs() > (cur_h.abs() * 1.45);

    let charging = sl.boost_ema > 0.0;
    let start_flick = chunk_val >= 1.0 && !in_free_now && !pure_vert && norm_spd >= flick_spd_th;

    // CALM FREE 1:1 AIM (normal tracking + 340ms free glide right after every flick!)
    if !charging && !start_flick {
        sl.accum_x += t_dx; sl.accum_y += t_dy;
        let sx = sl.accum_x.trunc() as i32; let sy = sl.accum_y.trunc() as i32;
        sl.accum_x -= sx as f32; sl.accum_y -= sy as f32;
        if sx != 0 || sy != 0 {
            sl.moved_once = true; sl.last_emit_ms = now_ms;
            dec.should_emit = true; dec.step_x = sx; dec.step_y = sy; dec.sub_chunks = 1;
        }
        return dec;
    }

    // SAME CRISP SINGLE-FLICK TELEPORT CHUNKS
    if !charging {
        sl.accum_x = 0.0; sl.accum_y = 0.0; sl.v_intent_accum = 0.0;
    }
    sl.accum_x += t_dx; sl.accum_y += t_dy;
    sl.v_intent_accum += dt_sec * 1000.0;
    if norm_spd > sl.boost_ema { sl.boost_ema = norm_spd; }

    let step_h = short_span * (0.040 + cn * 0.120);
    let max_charge_ms = 14.0 + cn * 14.0;
    let accum_mag = sl.accum_x.hypot(sl.accum_y);
    let still_fast = !pure_vert && norm_spd >= (flick_spd_th * 0.82);

    if still_fast && accum_mag < step_h && sl.v_intent_accum < max_charge_ms {
        return dec;
    }

    // FIRE 1 TELEPORT JUMP + LOCK 340ms CALM FREE-AIM GLIDE
    let (mut ex, mut ey) = (sl.accum_x, sl.accum_y);
    let max_safe = short_span * (0.14 + cn * 0.18);
    if accum_mag > 1e-4 {
        let punch = 1.12 + pn * 0.95 + clamp_f(cfg.predict_gain, 0.0, 1.0) * 0.35;
        let tgt = (accum_mag * punch).min(max_safe);
        let k = tgt / accum_mag;
        ex *= k; ey *= k;
    }

    let (acc_h, acc_v) = if swapped { (sl.accum_y, sl.accum_x) } else { (sl.accum_x, sl.accum_y) };
    if (cfg.snap_deg > 0.5 || cfg.straighten_gain > 0.01) && acc_h.abs() > 1.0 {
        let cone = (cfg.snap_deg.clamp(1.0, 20.0)).to_radians().tan();
        if (acc_v.abs() / acc_h.abs()) <= cone.max(0.18) {
            let keep = 1.0 - clamp_f(cfg.axis_lock_factor + cfg.straighten_gain * 0.80, 0.0, 0.85);
            if swapped { ex *= keep; } else { ey *= keep; }
        }
    }

    let sx = ex.round() as i32; let sy = ey.round() as i32;
    sl.accum_x = 0.0; sl.accum_y = 0.0; sl.boost_ema = 0.0; sl.v_intent_accum = 0.0;
    sl.brake_until_ms = now_ms + 340;
    if sx != 0 || sy != 0 {
        sl.moved_once = true; sl.last_emit_ms = now_ms;
        dec.should_emit = true; dec.step_x = sx; dec.step_y = sy;
        dec.fired_jerk = true; dec.sub_chunks = 1;
    }
    dec
}

#[inline]
pub fn settle_exact_remainder(sl: &mut SlotState, dev: &TouchDevice, _strict_1x: bool, now_ms: i64) -> Option<(i32, i32)> {
    let _ = drain_kalman_residual(sl);
    let short_span = (dev.max_x - dev.min_x).min(dev.max_y - dev.min_y).max(480) as f32;
    let mag = sl.accum_x.hypot(sl.accum_y);
    let was_charging = sl.boost_ema > 0.0;
    let recent = sl.last_hw_move_ms > 0 && (now_ms - sl.last_hw_move_ms) <= 65;
    let (ax, ay) = (sl.accum_x, sl.accum_y);
    sl.accum_x = 0.0; sl.accum_y = 0.0; sl.boost_ema = 0.0; sl.v_intent_accum = 0.0;
    sl.brake_until_ms = 0; sl.ema_vx = 0.0; sl.ema_vy = 0.0;
    if !was_charging || !recent || mag < (short_span * 0.010) { return None; }
    let cap = short_span * 0.28;
    let k = if (mag * 1.45) > cap { cap / mag } else { 1.45 };
    let nx = clamp_i(sl.virt_x + (ax * k).round() as i32, dev.min_x + 1, dev.max_x - 1);
    let ny = clamp_i(sl.virt_y + (ay * k).round() as i32, dev.min_y + 1, dev.max_y - 1);
    if nx != sl.virt_x || ny != sl.virt_y { Some((nx, ny)) } else { None }
}
