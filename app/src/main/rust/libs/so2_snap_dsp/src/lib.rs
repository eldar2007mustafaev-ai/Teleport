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
    if effective_dz > 0.001 && (raw_dx * raw_dx + raw_dy * raw_dy).sqrt() < effective_dz { return (0.0, 0.0); }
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
        if (400..=250_000).contains(&dus) { clamp_f((dus as f32) * 1e-6_f32, 0.0015, 0.025) } else { default_dt }
    } else { default_dt };
    let raw_spd_s = (raw_mag / cs) / dt_sec;
    let prev_spd_s = sl.last_spd_s;

    if cfg.spike_filter {
        let short_span = (dev.max_x - dev.min_x).min(dev.max_y - dev.min_y) as f32;
        if raw_mag > (short_span / 3.5).max(260.0 * cs) && sl.last_speed < (raw_mag * 0.28) {
            dec.blocked_spike = true; return dec;
        }
    }

    // Zero brakes, zero settle, zero inertia
    sl.tap_lock_broken = true; sl.anchor_broken = true;
    sl.brake_until_ms = 0; sl.settle_until_ms = 0;
    sl.pending_hard_brake = false; sl.need_pause_brake = false;
    sl.inertia_vx = 0.0; sl.inertia_vy = 0.0;
    sl.pred_debt_x = 0.0; sl.pred_debt_y = 0.0;
    sl.micro_debt_x = 0.0; sl.micro_debt_y = 0.0;

    // Fresh flick after micro-pause (>=22ms): instant reset, zero lag
    if sl.last_hw_move_ms > 0 && (now_ms - sl.last_hw_move_ms) >= 22 {
        sl.total_travel_px = 0.0;
        sl.lead_debt_x = 0.0;
        sl.lead_debt_y = 0.0;
    }

    let prev_mag = (sl.last_dx * sl.last_dx + sl.last_dy * sl.last_dy).sqrt();
    let is_rev = sl.moved_once && prev_mag > 0.5 && raw_mag > 0.5
        && (((raw_dx as f32) * sl.last_dx + (raw_dy as f32) * sl.last_dy) / (raw_mag * prev_mag)) < -0.15;

    if is_rev {
        sl.total_travel_px = 0.0;
        sl.lead_debt_x = 0.0;
        sl.lead_debt_y = 0.0;
        sl.accum_x = 0.0;
        sl.accum_y = 0.0;
    }

    let chunk_val = clamp_f(cfg.chunk_px, 0.0, 60.0);
    let is_teleport_cfg = chunk_val >= 10.0;

    // Dead-still anti-float micro-gate during tap-shooting
    if is_teleport_cfg && raw_spd_s < 38.0 && raw_mag < (1.15 * cs) {
        sl.last_hw_move_ms = now_ms;
        sl.last_hw_move_us = sample_us;
        sl.lead_debt_x = 0.0;
        sl.lead_debt_y = 0.0;
        return dec;
    }

    let swapped = (surface_rot & 1) == 1;
    let gx = clamp_f(cfg.gain * cfg.gain_x * cfg.axis_scale_x, 0.50, 2.50);
    let gy = clamp_f(cfg.gain * cfg.gain_y * cfg.axis_scale_y, 0.50, 2.50);
    let (mut t_dx, mut t_dy) = if swapped {
        ((raw_dx as f32) * gy, (raw_dy as f32) * gx)
    } else {
        ((raw_dx as f32) * gx, (raw_dy as f32) * gy)
    };

    // Subtle head-level horizontal rail on fast horizontal flicks (untouched on vertical recoil)
    if is_teleport_cfg && raw_spd_s >= 380.0 {
        if swapped {
            if t_dy.abs() > t_dx.abs() * 3.2 { t_dx *= 0.68; }
        } else {
            if t_dx.abs() > t_dy.abs() * 3.2 { t_dy *= 0.68; }
        }
    }

    sl.total_travel_px = (sl.total_travel_px + raw_mag).min(100_000.0);
    let mut fired_snap = false;

    // FRONT-LOADED LIGHTNING TELEPORT (0ms lag, 3.15x 1st-frame jump, exact 1:1 payback, zero end-stop!)
    if is_teleport_cfg {
        if raw_spd_s < 165.0 {
            // Slow micro-aim: clear debt immediately so zero stop or sluggishness
            sl.lead_debt_x = 0.0;
            sl.lead_debt_y = 0.0;
        } else {
            let chunk_norm = clamp_f((chunk_val - 10.0) / 50.0, 0.0, 1.0);
            let phase_norm = clamp_f(cfg.phase_lead_gain / 4.0, 0.0, 1.0);
            let power = clamp_f(phase_norm * 0.60 + chunk_norm * 0.40, 0.0, 1.0);
            let short_px = ((dev.max_x - dev.min_x).min(dev.max_y - dev.min_y) as f32 / cs).max(480.0);
            let screen_scale = clamp_f(short_px / 1080.0, 0.85, 1.40);
            let max_lead = (16.0 + power * 62.0) * screen_scale * cs;
            let snap_mult = 1.0 + power * 2.15;
            let flick_spd_th = 240.0 - power * 80.0;

            let t_mag = (t_dx * t_dx + t_dy * t_dy).sqrt();
            let debt_mag = (sl.lead_debt_x * sl.lead_debt_x + sl.lead_debt_y * sl.lead_debt_y).sqrt();
            let slowing = prev_spd_s >= 260.0 && raw_spd_s < (prev_spd_s * 0.84);

            if raw_spd_s >= flick_spd_th && !slowing && debt_mag < max_lead && sl.total_travel_px <= (max_lead * 1.35) {
                let extra_mag = (t_mag * (snap_mult - 1.0)).min((max_lead - debt_mag).max(0.0));
                if extra_mag > 0.5 && t_mag > 1e-4 {
                    let k = extra_mag / t_mag;
                    let ex_x = t_dx * k;
                    let ex_y = t_dy * k;
                    t_dx += ex_x;
                    t_dy += ex_y;
                    sl.lead_debt_x += ex_x;
                    sl.lead_debt_y += ex_y;
                    fired_snap = true;
                }
            } else if debt_mag > 0.5 {
                if (t_dx * sl.lead_debt_x) > 0.0 {
                    let pay = (t_dx.abs() * 0.72).min(sl.lead_debt_x.abs()) * t_dx.signum();
                    t_dx -= pay;
                    sl.lead_debt_x -= pay;
                } else {
                    sl.lead_debt_x = 0.0;
                }
                if (t_dy * sl.lead_debt_y) > 0.0 {
                    let pay = (t_dy.abs() * 0.72).min(sl.lead_debt_y.abs()) * t_dy.signum();
                    t_dy -= pay;
                    sl.lead_debt_y -= pay;
                } else {
                    sl.lead_debt_y = 0.0;
                }
            }
        }
    } else {
        sl.lead_debt_x = 0.0;
        sl.lead_debt_y = 0.0;
    }

    // Immediate 0ms emit (zero buffering float!)
    sl.accum_x += t_dx;
    sl.accum_y += t_dy;
    let sx = sl.accum_x.trunc() as i32;
    let sy = sl.accum_y.trunc() as i32;
    sl.accum_x -= sx as f32;
    sl.accum_y -= sy as f32;

    sl.last_hw_move_ms = now_ms;
    sl.last_hw_move_us = sample_us;
    sl.prev_speed = sl.last_speed;
    sl.last_speed = raw_mag;
    sl.last_spd_s = raw_spd_s;
    sl.last_dx = raw_dx as f32;
    sl.last_dy = raw_dy as f32;
    breathe_contact_aux(sl, dev, now_ms);

    if sx != 0 || sy != 0 {
        sl.moved_once = true;
        sl.last_emit_ms = now_ms;
        dec.should_emit = true;
        dec.step_x = sx;
        dec.step_y = sy;
        dec.fired_jerk = fired_snap;
        dec.sub_chunks = 1;
    }
    dec
}

#[inline]
pub fn settle_exact_remainder(sl: &mut SlotState, dev: &TouchDevice, _strict_1x: bool, now_ms: i64) -> Option<(i32, i32)> {
    let _ = drain_kalman_residual(sl);
    sl.lead_debt_x = 0.0;
    sl.lead_debt_y = 0.0;
    let rx = sl.accum_x.round() as i32;
    let ry = sl.accum_y.round() as i32;
    let recent = sl.last_hw_move_ms > 0 && (now_ms - sl.last_hw_move_ms) <= 30;
    sl.accum_x = 0.0;
    sl.accum_y = 0.0;
    if !recent || (rx == 0 && ry == 0) { return None; }
    let nx = clamp_i(sl.virt_x + rx, dev.min_x + 1, dev.max_x - 1);
    let ny = clamp_i(sl.virt_y + ry, dev.min_y + 1, dev.max_y - 1);
    if nx != sl.virt_x || ny != sl.virt_y { Some((nx, ny)) } else { None }
}
