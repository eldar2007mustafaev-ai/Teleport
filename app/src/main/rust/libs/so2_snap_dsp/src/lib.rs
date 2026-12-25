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
fn apply_head_snap(
    mut ex: f32, mut ey: f32, swapped: bool,
    snap_deg: f32, straighten_gain: f32, axis_lock: f32,
) -> (i32, i32) {
    let (fh, fv) = if swapped { (ey, ex) } else { (ex, ey) };
    if (snap_deg > 0.5 || straighten_gain > 0.01) && fh.abs() > 1.0 {
        let cone = (snap_deg.clamp(1.0, 20.0)).to_radians().tan();
        if (fv.abs() / fh.abs()) <= cone.max(0.18) {
            let keep = 1.0 - clamp_f(axis_lock + straighten_gain * 0.70, 0.0, 0.78);
            if swapped { ex *= keep; } else { ey *= keep; }
        }
    }
    (ex.round() as i32, ey.round() as i32)
}

#[inline]
fn clear_charge(sl: &mut SlotState) {
    sl.boost_ema = 0.0;
    sl.v_intent_accum = 0.0;
    sl.anti_rail_streak = 0;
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

    // Button-tap protection before aim swipe starts
    let from_d = ((sl.real_x - sl.down_x) as f32).hypot((sl.real_y - sl.down_y) as f32);
    if !sl.moved_once && from_d < (short_span * 0.014) {
        dec.should_emit = true; dec.step_x = raw_dx; dec.step_y = raw_dy; dec.sub_chunks = 1;
        return dec;
    }

    let raw_mag = ((raw_dx * raw_dx + raw_dy * raw_dy) as f32).sqrt();
    let default_dt = clamp_f(hw_interval_ms * 1e-3_f32, 0.002, 0.017);
    let dt_sec = if sl.moved_once && sl.last_hw_move_us > 0 && sample_us > sl.last_hw_move_us {
        let dus = sample_us - sl.last_hw_move_us;
        if (400..=250_000).contains(&dus) { clamp_f((dus as f32) * 1e-6_f32, 0.0015, 0.025) } else { default_dt }
    } else { default_dt };

    if cfg.spike_filter && raw_mag > (short_span * 0.72) && sl.last_speed < (raw_mag * 0.15) {
        dec.blocked_spike = true; return dec;
    }

    let in_free_cooldown = sl.brake_until_ms > now_ms;
    if !in_free_cooldown && cfg.deadzone_px > 0.01 && raw_mag < (cfg.deadzone_px * cs) {
        sl.last_hw_move_ms = now_ms; sl.last_hw_move_us = sample_us; return dec;
    }
    if !sl.anchor_broken && cfg.noise_zone_px > 0.05 && from_d < (cfg.noise_zone_px * cs * 1.5) {
        sl.last_hw_move_ms = now_ms; sl.last_hw_move_us = sample_us; return dec;
    }
    sl.anchor_broken = true;

    // 1. Symmetric jitter-proof velocity EMA (tau = 8ms)
    let inst_vx = (raw_dx as f32 / short_span) / dt_sec;
    let inst_vy = (raw_dy as f32 / short_span) / dt_sec;
    let prev_vmag = sl.kalman_vx.hypot(sl.kalman_vy);
    let inst_vmag = inst_vx.hypot(inst_vy);

    let mut reversed = false;
    let mut rev_flush_x = 0i32;
    let mut rev_flush_y = 0i32;
    if prev_vmag > 0.12 && inst_vmag > 0.12 {
        let dot = (inst_vx * sl.kalman_vx + inst_vy * sl.kalman_vy) / (inst_vmag * prev_vmag);
        if dot < -0.25 {
            reversed = true;
            sl.kalman_vx = inst_vx * 0.55;
            sl.kalman_vy = inst_vy * 0.55;
            sl.ema_vx = 0.0; sl.ema_vy = 0.0;
            sl.kalman_res_x = 0.0; sl.kalman_res_y = 0.0;
            // Flush any held pixels strictly 1:1 on instant reversal so zero distance is dropped
            if sl.boost_ema > 0.0 {
                rev_flush_x = sl.accum_x.round() as i32;
                rev_flush_y = sl.accum_y.round() as i32;
                sl.accum_x = 0.0; sl.accum_y = 0.0;
                clear_charge(sl);
            }
        }
    }
    if !reversed {
        let alpha_v = clamp_f(dt_sec / (0.008 + dt_sec), 0.18, 0.72);
        sl.kalman_vx += (inst_vx - sl.kalman_vx) * alpha_v;
        sl.kalman_vy += (inst_vy - sl.kalman_vy) * alpha_v;
    }
    let smooth_spd = sl.kalman_vx.hypot(sl.kalman_vy);

    sl.last_hw_move_ms = now_ms; sl.last_hw_move_us = sample_us;
    sl.prev_speed = sl.last_speed; sl.last_speed = raw_mag; sl.last_spd_s = smooth_spd;
    sl.last_dx = raw_dx as f32; sl.last_dy = raw_dy as f32;
    sl.total_travel_px = (sl.total_travel_px + raw_mag).min(100_000.0);
    breathe_contact_aux(sl, dev, now_ms);

    // 2. Strictly uniform 1:1 base sensitivity (ZERO hidden acceleration!)
    let swapped = (surface_rot & 1) == 1;
    let gx = clamp_f(cfg.gain * cfg.gain_x * cfg.axis_scale_x, 0.50, 2.20);
    let gy = clamp_f(cfg.gain * cfg.gain_y * cfg.axis_scale_y, 0.50, 2.20);
    let (mut t_dx, mut t_dy) = if swapped {
        ((raw_dx as f32) * gy, (raw_dy as f32) * gx)
    } else {
        ((raw_dx as f32) * gx, (raw_dy as f32) * gy)
    };

    let smooth_k = clamp_f(cfg.kalman_strength.max(cfg.tremor_damp * 0.55), 0.0, 0.75);
    if smooth_k > 0.01 {
        let a = clamp_f((1.0 - smooth_k * 0.65) + smooth_spd * 0.30, 0.28, 1.0);
        let fx = sl.ema_vx + (t_dx - sl.ema_vx) * a;
        let fy = sl.ema_vy + (t_dy - sl.ema_vy) * a;
        sl.ema_vx = fx; sl.ema_vy = fy;
        sl.kalman_res_x += t_dx - fx; sl.kalman_res_y += t_dy - fy;
        let dr = if smooth_spd < 0.25 { 0.18 } else { 0.60 };
        let rx = sl.kalman_res_x * dr; let ry = sl.kalman_res_y * dr;
        sl.kalman_res_x -= rx; sl.kalman_res_y -= ry;
        t_dx = fx + rx; t_dy = fy + ry;
    }

    // 3. TRUE 1:1 TELEPORT CHUNKS (zero acceleration: slider 10%..100% controls chunk size!)
    let chunk_val = clamp_f(cfg.chunk_px, 0.0, 60.0);
    let cn = clamp_f((chunk_val - 6.0) / 54.0, 0.0, 1.0);
    let flick_spd_th = 1.15; // Calm aim stays smooth 1:1; flicks quantize into crisp teleport chunks
    let (cur_h, cur_v) = if swapped { (t_dy, t_dx) } else { (t_dx, t_dy) };
    let pure_vert = cfg.recoil_grip && cur_v.abs() > (cur_h.abs() * 1.55);

    if reversed && in_free_cooldown && inst_vmag >= (flick_spd_th * 1.10) {
        sl.brake_until_ms = 0;
    }
    let in_free_now = sl.brake_until_ms > now_ms;

    if chunk_val >= 1.0 && !pure_vert && smooth_spd >= flick_spd_th && inst_vmag >= (flick_spd_th * 0.70) {
        sl.anti_rail_streak = sl.anti_rail_streak.saturating_add(1);
    } else if sl.boost_ema <= 0.0 {
        sl.anti_rail_streak = 0;
    }

    let charging = sl.boost_ema > 0.0;
    let start_chunk = chunk_val >= 1.0 && !in_free_now && !pure_vert && sl.anti_rail_streak >= 2;

    // SMOOTH 1:1 AIM (calm tracking + 200ms free follow-through right after flick chunk)
    if !charging && !start_chunk {
        sl.accum_x += t_dx; sl.accum_y += t_dy;
        let sx = rev_flush_x + (sl.accum_x.trunc() as i32);
        let sy = rev_flush_y + (sl.accum_y.trunc() as i32);
        sl.accum_x -= (sl.accum_x.trunc() as i32) as f32;
        sl.accum_y -= (sl.accum_y.trunc() as i32) as f32;
        if sx != 0 || sy != 0 {
            sl.moved_once = true; sl.last_emit_ms = now_ms;
            dec.should_emit = true; dec.step_x = sx; dec.step_y = sy; dec.sub_chunks = 1;
        }
        return dec;
    }

    // QUANTIZE FLICK INTO 1 INSTANT 1:1 TELEPORT CHUNK (10% -> ~3.2% span, 50% -> ~10% span, 100% -> ~20% span)
    if !charging {
        sl.v_intent_accum = 0.0;
    }
    sl.accum_x += t_dx; sl.accum_y += t_dy;
    sl.v_intent_accum += dt_sec * 1000.0;
    if smooth_spd > sl.boost_ema { sl.boost_ema = smooth_spd; }

    let chunk_step = short_span * (0.032 + cn * 0.168);
    let max_hold_ms = 14.0 + cn * 30.0; // 14ms at 10% -> 44ms at 100%
    let accum_mag = sl.accum_x.hypot(sl.accum_y);
    let decelerating = pure_vert || smooth_spd < (sl.boost_ema * 0.60) || inst_vmag < (flick_spd_th * 0.55);

    if !decelerating && accum_mag < chunk_step && sl.v_intent_accum < max_hold_ms {
        if rev_flush_x != 0 || rev_flush_y != 0 {
            sl.moved_once = true; sl.last_emit_ms = now_ms;
            dec.should_emit = true; dec.step_x = rev_flush_x; dec.step_y = rev_flush_y; dec.sub_chunks = 1;
        }
        return dec;
    }

    // FIRE EXACT 1:1 TELEPORT CHUNK (ZERO ACCELERATION!) + 200ms FREE FOLLOW-THROUGH
    let (jx, jy) = apply_head_snap(
        sl.accum_x, sl.accum_y, swapped,
        cfg.snap_deg, cfg.straighten_gain, cfg.axis_lock_factor,
    );
    let sx = rev_flush_x + jx;
    let sy = rev_flush_y + jy;
    sl.accum_x = 0.0; sl.accum_y = 0.0;
    clear_charge(sl);
    sl.brake_until_ms = now_ms + 200;
    if sx != 0 || sy != 0 {
        sl.moved_once = true; sl.last_emit_ms = now_ms;
        dec.should_emit = true; dec.step_x = sx; dec.step_y = sy;
        dec.fired_jerk = true; dec.sub_chunks = 1;
    }
    dec
}

/// Immediately flushes any held 1:1 chunk if finger stops on glass for 14ms (zero stickiness).
#[inline]
pub fn flush_end_of_flick(
    sl: &mut SlotState, _dev: &TouchDevice, cfg: &RelayTuningConfig,
    now_ms: i64, surface_rot: u8,
) -> Option<(i32, i32)> {
    if sl.boost_ema <= 0.0 { return None; }
    let (ax, ay) = (sl.accum_x, sl.accum_y);
    sl.accum_x = 0.0; sl.accum_y = 0.0;
    clear_charge(sl);
    sl.brake_until_ms = now_ms + 200;
    if ax.hypot(ay) < 1.0 { return None; }
    let (jx, jy) = apply_head_snap(
        ax, ay, (surface_rot & 1) == 1,
        cfg.snap_deg, cfg.straighten_gain, cfg.axis_lock_factor,
    );
    if jx != 0 || jy != 0 { Some((jx, jy)) } else { None }
}

/// Flushes exact 1:1 held remainder if finger lifts off glass mid-flick (zero acceleration, zero loss).
#[inline]
pub fn settle_exact_remainder(sl: &mut SlotState, dev: &TouchDevice, _strict_1x: bool, now_ms: i64) -> Option<(i32, i32)> {
    let _ = drain_kalman_residual(sl);
    let was_charging = sl.boost_ema > 0.0;
    let recent = sl.last_hw_move_ms > 0 && (now_ms - sl.last_hw_move_ms) <= 60;
    let (ax, ay) = (sl.accum_x, sl.accum_y);
    sl.accum_x = 0.0; sl.accum_y = 0.0;
    clear_charge(sl);
    sl.brake_until_ms = 0; sl.ema_vx = 0.0; sl.ema_vy = 0.0;
    sl.kalman_vx = 0.0; sl.kalman_vy = 0.0;

    if !was_charging || !recent || ax.hypot(ay) < 1.5 { return None; }
    let nx = clamp_i(sl.virt_x + ax.round() as i32, dev.min_x + 1, dev.max_x - 1);
    let ny = clamp_i(sl.virt_y + ay.round() as i32, dev.min_y + 1, dev.max_y - 1);
    if nx != sl.virt_x || ny != sl.virt_y { Some((nx, ny)) } else { None }
}
