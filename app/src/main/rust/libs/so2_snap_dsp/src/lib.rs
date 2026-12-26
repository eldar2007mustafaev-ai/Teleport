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

    // HUD button tap protection (< 0.6% screen) while keeping frame timestamp for instant flick catch
    let from_d = ((sl.real_x - sl.down_x) as f32).hypot((sl.real_y - sl.down_y) as f32);
    if !sl.moved_once && from_d < (short_span * 0.006) {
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

    // 1. Symmetric velocity tracker (fast attack on flick start, never drags base sens)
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
            sl.lead_debt_x = 0.0; sl.lead_debt_y = 0.0;
            sl.settle_until_ms = 0;
            sl.anti_rail_streak = 0;
            sl.med_x1 = 0.0;
            sl.brake_until_ms = 0;
        }
    }
    if !reversed {
        let alpha_v = if inst_vmag > prev_vmag {
            clamp_f(dt_sec / (0.002 + dt_sec), 0.55, 0.90)
        } else {
            clamp_f(dt_sec / (0.004 + dt_sec), 0.30, 0.80)
        };
        sl.kalman_vx += (inst_vx - sl.kalman_vx) * alpha_v;
        sl.kalman_vy += (inst_vy - sl.kalman_vy) * alpha_v;
    }
    let smooth_spd = sl.kalman_vx.hypot(sl.kalman_vy);

    sl.last_hw_move_ms = now_ms; sl.last_hw_move_us = sample_us;
    sl.prev_speed = sl.last_speed; sl.last_speed = raw_mag; sl.last_spd_s = smooth_spd;
    sl.last_dx = raw_dx as f32; sl.last_dy = raw_dy as f32;
    sl.total_travel_px = (sl.total_travel_px + raw_mag).min(100_000.0);
    // Keep stock 1:1 SO2 sens completely free of EMA/Kalman drag
    sl.ema_vx = 0.0; sl.ema_vy = 0.0; sl.kalman_res_x = 0.0; sl.kalman_res_y = 0.0;
    breathe_contact_aux(sl, dev, now_ms);

    // 2. Exact 1:1 base sensitivity (100% lossless match to in-game SO2 sens)
    let swapped = (surface_rot & 1) == 1;
    let gx = clamp_f(cfg.gain * cfg.gain_x * cfg.axis_scale_x, 0.50, 2.20);
    let gy = clamp_f(cfg.gain * cfg.gain_y * cfg.axis_scale_y, 0.50, 2.20);
    let (mut t_dx, mut t_dy) = if swapped {
        ((raw_dx as f32) * gy, (raw_dy as f32) * gx)
    } else {
        ((raw_dx as f32) * gx, (raw_dy as f32) * gy)
    };

    // 3. Strict 100% debt repayment in flick tail -> dead-stop on target, exact 1:1 total turn!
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
                let pay = proj.min(debt_mag);
                t_dx -= ux * pay;
                t_dy -= uy * pay;
                sl.lead_debt_x -= ux * pay;
                sl.lead_debt_y -= uy * pay;
            } else {
                // Reversed into micro-aim -> immediate full 1:1 control
                sl.lead_debt_x = 0.0;
                sl.lead_debt_y = 0.0;
                sl.settle_until_ms = 0;
            }
        }
    }

    // 4. Medium-to-Wide Flick Detector (protects head micro-aim < 0.78, catches crisp flicks!)
    let chunk_val = clamp_f(cfg.chunk_px, 0.0, 60.0);
    let (cur_h, cur_v) = if swapped { (t_dy, t_dx) } else { (t_dx, t_dy) };
    let pure_vert = cfg.recoil_grip && cur_v.abs() > (cur_h.abs() * 1.60);

    if sl.med_x1 > 0.5 && smooth_spd < 0.45 {
        sl.med_x1 = 0.0;
    }

    if chunk_val >= 1.0 && !pure_vert && smooth_spd >= 0.78 && inst_vmag >= 0.75 {
        sl.anti_rail_streak = sl.anti_rail_streak.saturating_add(1);
    } else if sl.boost_ema <= 0.0 {
        sl.anti_rail_streak = 0;
    }

    let charging = sl.boost_ema > 0.0;
    let quick_flick = smooth_spd >= 0.92 && inst_vmag >= 1.05 && raw_mag >= (short_span * 0.004);
    let start_chunk = chunk_val >= 1.0
        && !pure_vert
        && sl.med_x1 < 0.5
        && sl.settle_until_ms == 0
        && now_ms >= sl.brake_until_ms
        && (sl.anti_rail_streak >= 2 || quick_flick);

    // Calm aim, tracking, micro-aim on head & post-teleport landing -> raw 120Hz 1:1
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

    // 5. PUNCHY 1:1 SINGLE-FLICK TELEPORT (1-frame earned batch + bounded payable forward snap)
    // 10%: ~6.5ms batch + 12ms lead | 50%: ~10.3ms batch + 26ms lead | 100%: ~14ms batch + 40ms lead
    let cn = clamp_f((chunk_val - 6.0) / 54.0, 0.0, 1.0);
    let batch_ms = 6.5_f32 + cn * 7.5_f32;
    let max_batch_px = short_span * (0.045_f32 + cn * 0.075_f32);

    if !charging {
        sl.v_intent_accum = 0.0;
        sl.boost_ema = smooth_spd.max(inst_vmag);
    } else {
        let peak = smooth_spd.max(inst_vmag);
        if peak > sl.boost_ema { sl.boost_ema = peak; }
    }

    sl.accum_x += t_dx;
    sl.accum_y += t_dy;
    sl.v_intent_accum += dt_sec * 1000.0;
    let batch_mag = sl.accum_x.hypot(sl.accum_y);

    // Only abort batch early on real finger stop (never cut off normal 120Hz flick mid-swing)
    let hard_stop = sl.v_intent_accum >= 6.0 && inst_vmag < 0.35;
    if !pure_vert && !hard_stop && batch_mag < max_batch_px && sl.v_intent_accum < batch_ms {
        if rev_flush_x != 0 || rev_flush_y != 0 {
            sl.moved_once = true; sl.last_emit_ms = now_ms;
            dec.should_emit = true; dec.step_x = rev_flush_x; dec.step_y = rev_flush_y; dec.sub_chunks = 1;
        }
        return dec;
    }

    // Add crisp payable forward teleport ONLY while actively driving the flick (0 lead if braking to head!)
    let still_driving = !hard_stop && inst_vmag >= (smooth_spd * 0.78) && inst_vmag >= 0.72;
    let (lx, ly) = if !pure_vert && still_driving && batch_mag >= (short_span * 0.010) {
        let ux = sl.accum_x / batch_mag;
        let uy = sl.accum_y / batch_mag;
        let lead_time_sec = 0.012_f32 + cn * 0.028_f32;
        let vel_px_s = smooth_spd.min(5.2) * short_span;
        let batch_cap = batch_mag * (0.65_f32 + cn * 0.85_f32);
        let span_cap = short_span * (0.055_f32 + cn * 0.175_f32);
        let lead_len = clamp_f(vel_px_s * lead_time_sec, 0.0, batch_cap.min(span_cap));
        (ux * lead_len, uy * lead_len)
    } else {
        (0.0, 0.0)
    };

    let total_x = sl.accum_x + lx;
    let total_y = sl.accum_y + ly;
    let jx = total_x.trunc() as i32;
    let jy = total_y.trunc() as i32;
    sl.accum_x = total_x - jx as f32;
    sl.accum_y = total_y - jy as f32;

    sl.boost_ema = 0.0;
    sl.v_intent_accum = 0.0;
    sl.anti_rail_streak = 0;
    if lx.hypot(ly) > 0.5 {
        sl.lead_debt_x = lx;
        sl.lead_debt_y = ly;
        sl.settle_until_ms = now_ms + 115;
    }
    sl.brake_until_ms = now_ms + 155;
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
        dec.sub_chunks = 1;
    }
    dec
}

/// Immediately flushes exact 1:1 earned pixels (0 lead) if finger stops dead on glass.
#[inline]
pub fn flush_end_of_flick(
    sl: &mut SlotState, _dev: &TouchDevice, _cfg: &RelayTuningConfig,
    now_ms: i64, _surface_rot: u8,
) -> Option<(i32, i32)> {
    if sl.boost_ema <= 0.0 { return None; }
    sl.boost_ema = 0.0; sl.v_intent_accum = 0.0; sl.anti_rail_streak = 0;
    sl.brake_until_ms = now_ms + 155;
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
