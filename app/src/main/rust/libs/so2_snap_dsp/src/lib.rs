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

    // HUD button tap protection (< 0.5% screen) while keeping timestamp for instant flick catch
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

    // 1. Fast symmetric velocity tracker (used only for flick detection & jump scaling)
    let inst_vx = (raw_dx as f32 / short_span) / dt_sec;
    let inst_vy = (raw_dy as f32 / short_span) / dt_sec;
    let prev_vmag = sl.kalman_vx.hypot(sl.kalman_vy);
    let inst_vmag = inst_vx.hypot(inst_vy);

    let mut reversed = false;
    if prev_vmag > 0.12 && inst_vmag > 0.12 {
        let dot = (inst_vx * sl.kalman_vx + inst_vy * sl.kalman_vy) / (inst_vmag * prev_vmag);
        if dot < -0.25 {
            reversed = true;
            sl.kalman_vx = inst_vx * 0.70;
            sl.kalman_vy = inst_vy * 0.70;
            // Instant 1:1 micro-aim on reversal (zero drag / zero pullback)
            sl.lead_debt_x = 0.0; sl.lead_debt_y = 0.0;
            sl.settle_until_ms = 0;
            sl.anti_rail_streak = 0;
            sl.med_x1 = 0.0;
            if (sl.brake_until_ms - now_ms) <= 85 {
                sl.brake_until_ms = 0;
            }
        }
    }
    if !reversed {
        let alpha_v = if inst_vmag > prev_vmag {
            clamp_f(dt_sec / (0.0022 + dt_sec), 0.50, 0.88)
        } else {
            clamp_f(dt_sec / (0.0045 + dt_sec), 0.28, 0.78)
        };
        sl.kalman_vx += (inst_vx - sl.kalman_vx) * alpha_v;
        sl.kalman_vy += (inst_vy - sl.kalman_vy) * alpha_v;
    }
    let smooth_spd = sl.kalman_vx.hypot(sl.kalman_vy);

    sl.last_hw_move_ms = now_ms; sl.last_hw_move_us = sample_us;
    sl.prev_speed = sl.last_speed; sl.last_speed = raw_mag; sl.last_spd_s = smooth_spd;
    sl.last_dx = raw_dx as f32; sl.last_dy = raw_dy as f32;
    sl.total_travel_px = (sl.total_travel_px + raw_mag).min(100_000.0);
    sl.boost_ema = 0.0; // NEVER freeze or hold frames -> pure 120Hz zero-lag feel!
    sl.v_intent_accum = 0.0;
    sl.ema_vx = 0.0; sl.ema_vy = 0.0;
    sl.kalman_res_x = 0.0; sl.kalman_res_y = 0.0;
    breathe_contact_aux(sl, dev, now_ms);

    // 2. Pure 100% lossless 1:1 base sensitivity (exact match to stock Standoff 2 sens)
    let swapped = (surface_rot & 1) == 1;
    let gx = clamp_f(cfg.gain * cfg.gain_x * cfg.axis_scale_x, 0.50, 2.20);
    let gy = clamp_f(cfg.gain * cfg.gain_y * cfg.axis_scale_y, 0.50, 2.20);
    let (mut t_dx, mut t_dy) = if swapped {
        ((raw_dx as f32) * gy, (raw_dy as f32) * gx)
    } else {
        ((raw_dx as f32) * gx, (raw_dy as f32) * gy)
    };

    // 3. Strict tail debt repayment -> crosshair teleports and dead-stops on target!
    if sl.settle_until_ms > 0 {
        let debt_mag = sl.lead_debt_x.hypot(sl.lead_debt_y);
        if now_ms > sl.settle_until_ms || debt_mag < 0.5 {
            sl.lead_debt_x = 0.0;
            sl.lead_debt_y = 0.0;
            sl.settle_until_ms = 0;
        } else {
            let ux = sl.lead_debt_x / debt_mag;
            let uy = sl.lead_debt_y / debt_mag;
            let proj = t_dx * ux + t_dy * uy;
            if proj > 0.0 {
                // Absorb 96% of forward flick tail into debt -> zero fly-past, 4% live keepalive
                let pay = (proj * 0.96).min(debt_mag);
                t_dx -= ux * pay;
                t_dy -= uy * pay;
                sl.lead_debt_x -= ux * pay;
                sl.lead_debt_y -= uy * pay;
            } else {
                // Finger reversed -> immediate 1:1 micro-aim correction
                sl.lead_debt_x = 0.0;
                sl.lead_debt_y = 0.0;
                sl.settle_until_ms = 0;
            }
        }
    }

    // 4. Buffed v351 Zero-Lag 1-Frame Leading-Edge Flick Teleport
    let chunk_val = clamp_f(cfg.chunk_px, 0.0, 60.0);
    let (cur_h, cur_v) = if swapped { (t_dy, t_dx) } else { (t_dx, t_dy) };
    let pure_vert = cfg.recoil_grip && cur_v.abs() > (cur_h.abs() * 1.60);

    if sl.med_x1 > 0.5 && smooth_spd < 0.45 {
        sl.med_x1 = 0.0;
    }

    if chunk_val >= 1.0 && !pure_vert && smooth_spd >= 0.72 && inst_vmag >= 0.68 {
        sl.anti_rail_streak = sl.anti_rail_streak.saturating_add(1);
    } else {
        sl.anti_rail_streak = 0;
    }

    let quick_flick = smooth_spd >= 0.86 && inst_vmag >= 0.98 && from_d >= (short_span * 0.008);
    let can_teleport = chunk_val >= 1.0
        && !pure_vert
        && sl.med_x1 < 0.5
        && sl.settle_until_ms == 0
        && now_ms >= sl.brake_until_ms
        && (sl.anti_rail_streak >= 2 || quick_flick);

    if can_teleport {
        let cur_mag = t_dx.hypot(t_dy);
        if cur_mag > 0.5 {
            let cn = clamp_f((chunk_val - 6.0) / 54.0, 0.0, 1.0);
            let ux = t_dx / cur_mag;
            let uy = t_dy / cur_mag;

            // v362: Restores v351 instant 1-frame teleport + clean buff:
            // 10%: 22ms / 10.5% | 50%: ~45ms / ~21.2% (v351 100%+) | 100%: 68ms / 32.0%
            let lead_time_sec = 0.022_f32 + cn * 0.046_f32;
            let vel_cap = 5.4_f32 + cn * 0.8_f32;
            let vel_px_s = smooth_spd.min(vel_cap) * short_span;
            let min_jump = short_span * (0.024_f32 + cn * 0.018_f32);
            let max_jump = short_span * (0.105_f32 + cn * 0.215_f32);
            let lead_len = clamp_f(vel_px_s * lead_time_sec, min_jump, max_jump);

            let lx = ux * lead_len;
            let ly = uy * lead_len;
            t_dx += lx;
            t_dy += ly;

            sl.lead_debt_x = lx;
            sl.lead_debt_y = ly;
            sl.settle_until_ms = now_ms + 115;
            sl.brake_until_ms = now_ms + 165;
            sl.med_x1 = 1.0;
            sl.anti_rail_streak = 0;
            dec.fired_jerk = true;
        }
    }

    sl.accum_x += t_dx;
    sl.accum_y += t_dy;
    let sx = sl.accum_x.trunc() as i32;
    let sy = sl.accum_y.trunc() as i32;
    sl.accum_x -= sx as f32;
    sl.accum_y -= sy as f32;

    if sx != 0 || sy != 0 {
        sl.moved_once = true;
        sl.last_emit_ms = now_ms;
        dec.should_emit = true;
        dec.step_x = sx;
        dec.step_y = sy;
        dec.sub_chunks = 1;
    }
    dec
}

#[inline]
pub fn flush_end_of_flick(
    sl: &mut SlotState, _dev: &TouchDevice, _cfg: &RelayTuningConfig,
    _now_ms: i64, _surface_rot: u8,
) -> Option<(i32, i32)> {
    sl.boost_ema = 0.0;
    sl.v_intent_accum = 0.0;
    None
}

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
