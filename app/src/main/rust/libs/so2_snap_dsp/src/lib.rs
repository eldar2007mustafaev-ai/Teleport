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

    // HUD tap protection (< 0.5% screen) while keeping frame timestamp for immediate flick catch
    let from_d = ((sl.real_x - sl.down_x) as f32).hypot((sl.real_y - sl.down_y) as f32);
    if !sl.moved_once && from_d < (short_span * 0.005) {
        sl.last_hw_move_ms = now_ms;
        sl.last_hw_move_us = sample_us;
        dec.should_emit = true; dec.step_x = raw_dx; dec.step_y = raw_dy; dec.sub_chunks = 1;
        return dec;
    }

    let raw_mag = ((raw_dx * raw_dx + raw_dy * raw_dy) as f32).sqrt();
    let default_dt = clamp_f(hw_interval_ms * 1e-3_f32, 0.002, 0.017);
    let dt_sec = if sl.last_hw_move_us > 0 && sample_us > sl.last_hw_move_us {
        let dus = sample_us - sl.last_hw_move_us;
        if (400..=250_000).contains(&dus) { clamp_f((dus as f32) * 1e-6_f32, 0.0015, 0.025) } else { default_dt }
    } else { default_dt };

    if cfg.spike_filter && raw_mag > (short_span * 0.72) && sl.last_speed < (raw_mag * 0.15) {
        dec.blocked_spike = true; return dec;
    }

    if cfg.deadzone_px > 0.01 && raw_mag < (cfg.deadzone_px * cs) {
        sl.last_hw_move_ms = now_ms; sl.last_hw_move_us = sample_us; return dec;
    }
    if !sl.anchor_broken && cfg.noise_zone_px > 0.05 && from_d < (cfg.noise_zone_px * cs * 1.5) {
        sl.last_hw_move_ms = now_ms; sl.last_hw_move_us = sample_us; return dec;
    }
    sl.anchor_broken = true;

    // 1. Clean symmetric velocity tracker (flick detection only, never scales sens)
    let inst_vx = (raw_dx as f32 / short_span) / dt_sec;
    let inst_vy = (raw_dy as f32 / short_span) / dt_sec;
    let prev_vmag = sl.kalman_vx.hypot(sl.kalman_vy);
    let inst_vmag = inst_vx.hypot(inst_vy);

    let mut rev_flush_x = 0i32;
    let mut rev_flush_y = 0i32;
    let mut reversed = false;
    if prev_vmag > 0.12 && inst_vmag > 0.12 {
        let dot = (inst_vx * sl.kalman_vx + inst_vy * sl.kalman_vy) / (inst_vmag * prev_vmag);
        if dot < -0.25 {
            reversed = true;
            sl.kalman_vx = inst_vx * 0.75;
            sl.kalman_vy = inst_vy * 0.75;
            if sl.boost_ema > 0.0 && (sl.accum_x.abs() >= 1.0 || sl.accum_y.abs() >= 1.0) {
                rev_flush_x = sl.accum_x.trunc() as i32;
                rev_flush_y = sl.accum_y.trunc() as i32;
                sl.accum_x -= rev_flush_x as f32;
                sl.accum_y -= rev_flush_y as f32;
            }
            sl.boost_ema = 0.0;
            sl.v_intent_accum = 0.0;
            sl.anti_rail_streak = 0;
            sl.med_x1 = 0.0;
            sl.brake_until_ms = 0;
        }
    }
    if !reversed {
        let alpha_v = if inst_vmag > prev_vmag {
            clamp_f(dt_sec / (0.0018 + dt_sec), 0.58, 0.90)
        } else {
            clamp_f(dt_sec / (0.0040 + dt_sec), 0.30, 0.80)
        };
        sl.kalman_vx += (inst_vx - sl.kalman_vx) * alpha_v;
        sl.kalman_vy += (inst_vy - sl.kalman_vy) * alpha_v;
    }
    let smooth_spd = sl.kalman_vx.hypot(sl.kalman_vy);

    sl.last_hw_move_ms = now_ms; sl.last_hw_move_us = sample_us;
    sl.prev_speed = sl.last_speed; sl.last_speed = raw_mag; sl.last_spd_s = smooth_spd;
    sl.last_dx = raw_dx as f32; sl.last_dy = raw_dy as f32;
    sl.total_travel_px = (sl.total_travel_px + raw_mag).min(100_000.0);
    // Zero synthetic lead, zero debt drag, zero Kalman drag -> exact 1:1 stock sens
    sl.lead_debt_x = 0.0; sl.lead_debt_y = 0.0; sl.settle_until_ms = 0;
    sl.ema_vx = 0.0; sl.ema_vy = 0.0; sl.kalman_res_x = 0.0; sl.kalman_res_y = 0.0;
    breathe_contact_aux(sl, dev, now_ms);

    // 2. Strictly linear 1:1 base sensitivity
    let swapped = (surface_rot & 1) == 1;
    let gx = clamp_f(cfg.gain * cfg.gain_x * cfg.axis_scale_x, 0.50, 2.20);
    let gy = clamp_f(cfg.gain * cfg.gain_y * cfg.axis_scale_y, 0.50, 2.20);
    let (t_dx, t_dy) = if swapped {
        ((raw_dx as f32) * gy, (raw_dy as f32) * gx)
    } else {
        ((raw_dx as f32) * gx, (raw_dy as f32) * gy)
    };

    let chunk_val = clamp_f(cfg.chunk_px, 0.0, 60.0);
    let (cur_h, cur_v) = if swapped { (t_dy, t_dx) } else { (t_dx, t_dy) };
    let pure_vert = cfg.recoil_grip && cur_v.abs() > (cur_h.abs() * 1.60);

    // Re-arm once finger slows back to micro-aim/tracking speed
    if sl.med_x1 > 0.5 && smooth_spd < 0.42 {
        sl.med_x1 = 0.0;
    }

    // Short-to-medium flick detector (close micro-aim < 0.58 stays pure 120Hz 1:1)
    if chunk_val >= 1.0 && !pure_vert && smooth_spd >= 0.58 && inst_vmag >= 0.56 {
        sl.anti_rail_streak = sl.anti_rail_streak.saturating_add(1);
    } else if sl.boost_ema <= 0.0 {
        sl.anti_rail_streak = 0;
    }

    let charging = sl.boost_ema > 0.0;
    let quick_flick = smooth_spd >= 0.68 && inst_vmag >= 0.82 && raw_mag >= (short_span * 0.0035);
    let start_chunk = chunk_val >= 1.0
        && !pure_vert
        && sl.med_x1 < 0.5
        && now_ms >= sl.brake_until_ms
        && (sl.anti_rail_streak >= 2 || quick_flick);

    // 3. Close micro-aim, tracking & smooth post-teleport glide -> raw 120Hz 1:1 (ZERO hitch!)
    if (!charging && !start_chunk) || chunk_val < 1.0 {
        sl.boost_ema = 0.0;
        sl.v_intent_accum = 0.0;
        sl.accum_x += t_dx;
        sl.accum_y += t_dy;
        let tx = sl.accum_x.trunc() as i32;
        let ty = sl.accum_y.trunc() as i32;
        sl.accum_x -= tx as f32;
        sl.accum_y -= ty as f32;
        let sx = rev_flush_x + tx;
        let sy = rev_flush_y + ty;
        if sx != 0 || sy != 0 {
            sl.moved_once = true;
            sl.last_emit_ms = now_ms;
            dec.should_emit = true;
            dec.step_x = sx;
            dec.step_y = sy;
            dec.sub_chunks = 1;
        }
        return dec;
    }

    // 4. CRISP 1:1 TELEPORT CHUNK WITH SMOOTH POST-TELEPORT GLIDE (ZERO hard-brake stop!)
    // Slider scaling (cn = 0.10 @ 10%, 0.50 @ 50%, 1.00 @ 100%):
    //   10%:  5.4% span / 14.0ms
    //   50%: 11.0% span / 22.0ms
    //  100%: 18.0% span / 32.0ms
    let cn = clamp_f((chunk_val - 6.0) / 54.0, 0.0, 1.0);
    let target_chunk_px = short_span * (0.030_f32 + cn * 0.075_f32);
    let max_hold_ms = 10.0_f32 + cn * 12.0_f32;

    if !charging {
        sl.v_intent_accum = 0.0;
        sl.boost_ema = smooth_spd.max(inst_vmag);
        sl.moved_once = true;
    } else {
        let peak = smooth_spd.max(inst_vmag);
        if peak > sl.boost_ema { sl.boost_ema = peak; }
        sl.v_intent_accum += dt_sec * 1000.0;
    }

    sl.accum_x += t_dx;
    sl.accum_y += t_dy;
    let batch_mag = sl.accum_x.hypot(sl.accum_y);

    // Release immediately if finger slows to stop at target (>= 10ms elapsed)
    let braking = sl.v_intent_accum >= 10.0 && inst_vmag < 0.35;
    if !pure_vert && !braking && batch_mag < target_chunk_px && sl.v_intent_accum < max_hold_ms {
        if rev_flush_x != 0 || rev_flush_y != 0 {
            sl.moved_once = true; sl.last_emit_ms = now_ms;
            dec.should_emit = true; dec.step_x = rev_flush_x; dec.step_y = rev_flush_y; dec.sub_chunks = 1;
        }
        return dec;
    }

    // FIRE 100% EARNED 1:1 TELEPORT CHUNK — NO hard-brake anchor so crosshair glides smoothly right after!
    let jx = sl.accum_x.trunc() as i32;
    let jy = sl.accum_y.trunc() as i32;
    sl.accum_x -= jx as f32;
    sl.accum_y -= jy as f32;

    sl.boost_ema = 0.0;
    sl.v_intent_accum = 0.0;
    sl.anti_rail_streak = 0;
    sl.brake_until_ms = now_ms + 95;
    sl.med_x1 = 1.0;

    let sx = rev_flush_x + jx;
    let sy = rev_flush_y + jy;
    if sx != 0 || sy != 0 {
        sl.moved_once = true;
        sl.last_emit_ms = now_ms;
        dec.should_emit = true;
        dec.step_x = sx;
        dec.step_y = sy;
        dec.fired_jerk = true;
        dec.arm_hard_brake = false;
        dec.arm_rebound_clamp = false;
        dec.sub_chunks = if sx.abs().max(sy.abs()) > (short_span * 0.055) as i32 { 2 } else { 1 };
    }
    dec
}

/// Flushes 100% real earned pixels if finger stops dead on glass (14ms timer).
#[inline]
pub fn flush_end_of_flick(
    sl: &mut SlotState, _dev: &TouchDevice, _cfg: &RelayTuningConfig,
    now_ms: i64, _surface_rot: u8,
) -> Option<(i32, i32)> {
    if sl.boost_ema <= 0.0 { return None; }
    sl.boost_ema = 0.0; sl.v_intent_accum = 0.0; sl.anti_rail_streak = 0;
    sl.brake_until_ms = now_ms + 95;
    sl.med_x1 = 1.0;
    let jx = sl.accum_x.trunc() as i32;
    let jy = sl.accum_y.trunc() as i32;
    sl.accum_x -= jx as f32;
    sl.accum_y -= jy as f32;
    if jx != 0 || jy != 0 { Some((jx, jy)) } else { None }
}

/// Flushes 100% exact remaining pixels on finger lift (zero loss, zero overshoot).
#[inline]
pub fn settle_exact_remainder(sl: &mut SlotState, dev: &TouchDevice, _strict_1x: bool, _now_ms: i64) -> Option<(i32, i32)> {
    let _ = drain_kalman_residual(sl);
    let rx = sl.accum_x.round() as i32;
    let ry = sl.accum_y.round() as i32;
    sl.accum_x = 0.0; sl.accum_y = 0.0;
    sl.lead_debt_x = 0.0; sl.lead_debt_y = 0.0;
    sl.settle_until_ms = 0; sl.brake_until_ms = 0;
    sl.med_x1 = 0.0; sl.anti_rail_streak = 0;
    sl.boost_ema = 0.0; sl.v_intent_accum = 0.0;
    sl.ema_vx = 0.0; sl.ema_vy = 0.0;
    sl.kalman_vx = 0.0; sl.kalman_vy = 0.0;
    if rx == 0 && ry == 0 { return None; }
    let nx = clamp_i(sl.virt_x + rx, dev.min_x + 1, dev.max_x - 1);
    let ny = clamp_i(sl.virt_y + ry, dev.min_y + 1, dev.max_y - 1);
    if nx != sl.virt_x || ny != sl.virt_y { Some((nx, ny)) } else { None }
}
