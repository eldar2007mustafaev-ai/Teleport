use so2_evdev::{clamp_f, clamp_i, SlotState, TouchDevice};
use so2_ipc_cfg::RelayTuningConfig;
use so2_input_envelope::apply_organic_envelope;
use so2_kalman_stab::{drain_kalman_residual, stabilize_delta_1x};

#[derive(Copy, Clone, Default)]
pub struct SnapDecision {
    pub should_emit: bool,
    pub step_x: i32,
    pub step_y: i32,
    pub fired_jerk: bool,
    pub blocked_spike: bool,
    pub arm_hard_brake: bool,
    pub arm_rebound_clamp: bool,
    pub sub_chunks: u8,
}

#[inline]
fn smoothstep_hermite(edge0: f32, edge1: f32, x: f32) -> f32 {
    if edge1 <= edge0 { return if x >= edge1 { 1.0 } else { 0.0 }; }
    let u = clamp_f((x - edge0) / (edge1 - edge0), 0.0, 1.0);
    u * u * (3.0 - 2.0 * u)
}

#[inline]
fn exp_alpha(dt_sec: f32, tau_sec: f32) -> f32 {
    1.0 - (-dt_sec.max(1e-4) / tau_sec.max(1e-4)).exp()
}

struct TeleportLeadSpec {
    cone_core_deg: f32, cone_outer_deg: f32, axis_max_pull: f32,
    diag_straighten: f32, recoil_rel_lo: f32, recoil_rel_hi: f32,
    diag_lo: f32, diag_hi: f32, flick_enter_spd: f32, flick_peak_spd: f32,
    chunk_px: f32, chunk_enter_spd: f32, max_hold_ms: i64,
    lead_ratio_max: f32, max_debt_px: f32, pay_rate: f32,
    micro_nudge: f32, deadzone_px: f32,
}

#[inline]
fn resolve_spec(cfg: &RelayTuningConfig) -> TeleportLeadSpec {
    let ch = clamp_f(cfg.chunk_px, 0.0, 40.0);
    let ch_u = ch / 40.0;
    let pred_u = clamp_f(cfg.predict_frames / 5.0, 0.0, 1.0);
    let phase_u = if cfg.phase_lead_jerk { clamp_f(cfg.phase_lead_gain / 2.0, 0.0, 1.0) } else { 0.0 };
    let mb_u = clamp_f(cfg.micro_boost_gain / 0.36, 0.0, 1.0);
    let (lead_mul, chunk_mul, rail_boost, hold_def) = match cfg.preset_id {
        1 => (1.12, 1.08, 1.05, 6i64),
        3 => (0.94, 0.95, 1.12, 5i64),
        4 => (0.86, 0.85, 0.90, 4i64),
        5 => (1.05, 1.00, 1.02, 6i64),
        _ => (1.00, 1.00, 1.00, 5i64),
    };
    let active_tp = phase_u > 0.01 || ch >= 2.0 || pred_u > 0.05;
    let lead_ratio_max = if active_tp { clamp_f((phase_u * 0.92 + pred_u * 0.24 + ch_u * 0.24) * lead_mul, 0.0, 1.38) } else { 0.0 };
    let max_debt_px = if active_tp { clamp_f((phase_u * 38.0 + pred_u * 12.0 + ch_u * 14.0) * lead_mul, 0.0, 58.0) } else { 0.0 };
    let snap_deg = clamp_f(cfg.snap_deg, 0.0, 15.0);
    let axis_from_snap = if snap_deg <= 0.1 { 0.0 } else { clamp_f(0.42 + (snap_deg / 15.0) * 0.58, 0.0, 1.0) };
    let flick_enter_spd = clamp_f(225.0 - phase_u * 70.0 - ch_u * 25.0, 130.0, 250.0);
    TeleportLeadSpec {
        cone_core_deg: (snap_deg * 0.58).min(10.0),
        cone_outer_deg: snap_deg,
        axis_max_pull: clamp_f((cfg.axis_lock_factor * 2.35).max(axis_from_snap) * rail_boost, 0.0, 1.0),
        diag_straighten: clamp_f(cfg.straighten_gain * 1.45 * rail_boost, 0.0, 0.86),
        recoil_rel_lo: 7.5, recoil_rel_hi: 16.5, diag_lo: 0.30, diag_hi: 0.56,
        flick_enter_spd,
        flick_peak_spd: clamp_f(760.0 - phase_u * 190.0 - ch_u * 70.0, 480.0, 860.0),
        chunk_px: clamp_f(ch * chunk_mul, 0.0, 40.0),
        chunk_enter_spd: clamp_f(flick_enter_spd * 1.15, 165.0, 310.0),
        max_hold_ms: if cfg.max_hold_ms >= 3 { cfg.max_hold_ms.clamp(3, 8) } else { hold_def },
        lead_ratio_max, max_debt_px, pay_rate: 0.50,
        micro_nudge: clamp_f(mb_u * 0.28, 0.0, 0.30),
        deadzone_px: clamp_f(cfg.deadzone_px, 0.0, 2.0),
    }
}

#[inline]
pub fn shape_axis_and_deadzone(
    raw_dx: f32, raw_dy: f32, effective_dz: f32, cfg: &RelayTuningConfig,
    cs: f32, swapped_hv_screen: bool, v_level_scale: f32,
) -> (f32, f32) {
    if (raw_dx * raw_dx + raw_dy * raw_dy).sqrt() < effective_dz { return (0.0, 0.0); }
    let spec = resolve_spec(cfg);
    let (h, mut v) = if swapped_hv_screen { (raw_dy, raw_dx) } else { (raw_dx, raw_dy) };
    let (ah, av) = (h.abs(), v.abs());
    if spec.cone_outer_deg > 0.25 && spec.axis_max_pull > 0.01 && v_level_scale > 0.01 && ah > av && ah >= (0.35 * cs) {
        let deg = av.atan2(ah).to_degrees();
        if deg <= spec.cone_outer_deg {
            let bell = if deg <= spec.cone_core_deg { 1.0 } else { 1.0 - smoothstep_hermite(spec.cone_core_deg, spec.cone_outer_deg, deg) };
            let pull = clamp_f(bell * spec.axis_max_pull * v_level_scale, 0.0, 1.0);
            if pull > 0.001 { v *= 1.0 - pull; }
        }
    }
    if swapped_hv_screen { (v, h) } else { (h, v) }
}

#[inline]
pub fn process_razor_delta(
    sl: &mut SlotState, dev: &TouchDevice, cfg: &RelayTuningConfig,
    raw_dx: i32, raw_dy: i32, now_ms: i64, sample_us: i64,
    hw_interval_ms: f32, razor_chunk_px: f32, surface_rot: u8,
) -> SnapDecision {
    let mut dec = SnapDecision::default();
    if raw_dx == 0 && raw_dy == 0 { return dec; }
    let cs = dev.coord_scale.max(0.5);
    let raw_mag = ((raw_dx * raw_dx + raw_dy * raw_dy) as f32).sqrt();
    let spec = resolve_spec(cfg);
    let default_dt = clamp_f(hw_interval_ms * 1e-3_f32, 0.002, 0.017);
    let dt_sec = if sl.moved_once && sl.last_hw_move_us > 0 && sample_us > sl.last_hw_move_us {
        let du = sample_us - sl.last_hw_move_us;
        if (500..=200_000).contains(&du) { clamp_f((du as f32) * 1e-6_f32, 0.002, 0.025) } else { default_dt }
    } else { default_dt };
    let raw_spd_s = (raw_mag / cs) / dt_sec;
    sl.total_travel_px = (sl.total_travel_px + raw_mag).min(100_000.0);
    let span_x = (dev.max_x - dev.min_x).max(200);
    let span_y = (dev.max_y - dev.min_y).max(200);
    if cfg.spike_filter {
        let lim = (span_x.min(span_y) as f32 / 4.5).max(200.0 * cs);
        if raw_mag > lim && sl.last_speed < (raw_mag * 0.35) { dec.blocked_spike = true; return dec; }
    }
    sl.tap_lock_broken = true; sl.anchor_broken = true;
    sl.pending_hard_brake = false; sl.need_pause_brake = false;
    sl.noise_acc_x = 0.0; sl.noise_acc_y = 0.0;
    sl.inertia_vx = 0.0; sl.inertia_vy = 0.0;
    sl.pred_debt_x = 0.0; sl.pred_debt_y = 0.0; sl.tremor_flip_count = 0;
    if !sl.moved_once && cfg.noise_zone_px > 0.05 && raw_mag < (cfg.noise_zone_px * cs) {
        sl.last_hw_move_ms = now_ms; sl.last_hw_move_us = sample_us; return dec;
    }
    let (stab_dx, stab_dy) = stabilize_delta_1x(sl, cfg, raw_dx as f32, raw_dy as f32, cs, dt_sec);
    if stab_dx == 0.0 && stab_dy == 0.0 { return dec; }
    let swapped = (surface_rot & 1) == 1;
    let (v_raw, h_raw) = if swapped { (stab_dx, stab_dy) } else { (stab_dy, stab_dx) };
    let (av_s, ah_s) = (v_raw.abs(), h_raw.abs());
    let diag_ratio = if ah_s > 0.1 { av_s / ah_s } else { 1.0 };
    if av_s < (0.15 * cs) || (ah_s >= (1.0 * cs) && diag_ratio <= 0.30) {
        sl.v_intent_accum *= (-dt_sec / 0.011_f32).exp();
    } else if sl.v_intent_accum == 0.0 || (v_raw * sl.v_intent_accum) > 0.0 {
        sl.v_intent_accum = clamp_f(sl.v_intent_accum + v_raw, -32.0 * cs, 32.0 * cs);
    } else { sl.v_intent_accum = v_raw * 0.25; }
    let v_level_scale = 1.0 - smoothstep_hermite(spec.recoil_rel_lo * cs, spec.recoil_rel_hi * cs, sl.v_intent_accum.abs())
        .max(smoothstep_hermite(spec.diag_lo, spec.diag_hi, diag_ratio));
    let (mut t_dx, mut t_dy) = shape_axis_and_deadzone(stab_dx, stab_dy, spec.deadzone_px * cs, cfg, cs, swapped, v_level_scale);
    if t_dx == 0.0 && t_dy == 0.0 { return dec; }
    let gx = clamp_f(cfg.gain * cfg.gain_x * cfg.axis_scale_x, 0.50, 1.95);
    let gy = clamp_f(cfg.gain * cfg.gain_y * cfg.axis_scale_y, 0.50, 1.95);
    if swapped { t_dy *= gx; t_dx *= gy; } else { t_dx *= gx; t_dy *= gy; }
    let cur_mag = (t_dx * t_dx + t_dy * t_dy).sqrt();
    let prev_mag = (sl.last_dx * sl.last_dx + sl.last_dy * sl.last_dy).sqrt();
    let is_rev = sl.moved_once && cur_mag > (0.45 * cs) && prev_mag > (0.45 * cs)
        && ((t_dx * sl.last_dx + t_dy * sl.last_dy) / (cur_mag * prev_mag)) < -0.18;
    let prev_spd = if !sl.moved_once || sl.last_hw_move_us == 0 || is_rev { 0.0 } else { sl.last_spd_s };
    let spd_ema = if !sl.moved_once || sl.last_hw_move_us == 0 || is_rev { raw_spd_s } else { sl.last_spd_s + exp_alpha(dt_sec, 0.005) * (raw_spd_s - sl.last_spd_s) };
    if cur_mag > 1e-4 {
        let (ux, uy) = (t_dx / cur_mag, t_dy / cur_mag);
        let dn = (sl.smooth_dir_x * sl.smooth_dir_x + sl.smooth_dir_y * sl.smooth_dir_y).sqrt();
        if !sl.moved_once || is_rev || dn < 0.5 || (ux * sl.smooth_dir_x + uy * sl.smooth_dir_y) < 0.25 {
            sl.smooth_dir_x = ux; sl.smooth_dir_y = uy;
        } else {
            if spd_ema >= 175.0 && v_level_scale < 0.70 && spec.diag_straighten > 0.01 {
                let par = t_dx * sl.smooth_dir_x + t_dy * sl.smooth_dir_y;
                let (px, py) = (t_dx - par * sl.smooth_dir_x, t_dy - par * sl.smooth_dir_y);
                let pm = (px * px + py * py).sqrt();
                if pm <= (4.5 * cs) && par > 0.0 {
                    let keep = 1.0 - spec.diag_straighten * (1.0 - smoothstep_hermite(2.0 * cs, 4.5 * cs, pm));
                    t_dx = par * sl.smooth_dir_x + px * keep;
                    t_dy = par * sl.smooth_dir_y + py * keep;
                }
            }
            let da = exp_alpha(dt_sec, 0.009);
            let (nx_d, ny_d) = (sl.smooth_dir_x + da * (ux - sl.smooth_dir_x), sl.smooth_dir_y + da * (uy - sl.smooth_dir_y));
            let nm = (nx_d * nx_d + ny_d * ny_d).sqrt();
            if nm > 1e-4 { sl.smooth_dir_x = nx_d / nm; sl.smooth_dir_y = ny_d / nm; }
        }
    }
    let mut peak = if is_rev { 0.0 } else { sl.boost_ema };
    if spd_ema > peak { peak = spd_ema; }
    let is_decel = peak >= 270.0 && raw_spd_s < (peak * 0.72) && spd_ema < (peak * 0.86);
    let is_hard_stop = cfg.hard_brake && peak >= 320.0 && raw_spd_s < (peak * 0.48);
    let is_launch = raw_spd_s >= spec.flick_enter_spd && (!sl.moved_once || is_rev || raw_spd_s > (prev_spd * 1.25));
    let mut fired_jerk = false;
    if is_rev { sl.lead_debt_x = 0.0; sl.lead_debt_y = 0.0; sl.micro_debt_x = 0.0; sl.micro_debt_y = 0.0; peak = raw_spd_s; }
    if spec.max_debt_px >= 1.0 && !is_decel && raw_spd_s >= spec.flick_enter_spd {
        let u = smoothstep_hermite(spec.flick_enter_spd, spec.flick_peak_spd, raw_spd_s);
        let lr = spec.lead_ratio_max * if is_launch { 0.82 + 0.18 * u } else { 0.50 + 0.50 * u };
        let max_d = spec.max_debt_px * cs;
        let (mut cx, mut cy) = (sl.lead_debt_x + t_dx * lr, sl.lead_debt_y + t_dy * lr);
        let cm = (cx * cx + cy * cy).sqrt();
        if cm > max_d && cm > 1e-4 { cx *= max_d / cm; cy *= max_d / cm; }
        let (gx_d, gy_d) = (cx - sl.lead_debt_x, cy - sl.lead_debt_y);
        sl.lead_debt_x = cx; sl.lead_debt_y = cy;
        t_dx += gx_d; t_dy += gy_d;
        if (gx_d * gx_d + gy_d * gy_d).sqrt() >= (1.2 * cs) { fired_jerk = true; }
    } else if is_decel || raw_spd_s < spec.flick_enter_spd {
        let pr = spec.pay_rate;
        if sl.lead_debt_x.abs() > 0.05 && (t_dx * sl.lead_debt_x) > 0.0 {
            let p = sl.lead_debt_x.abs().min(t_dx.abs() * pr).copysign(sl.lead_debt_x);
            t_dx -= p; sl.lead_debt_x -= p;
        } else { sl.lead_debt_x *= (-dt_sec / 0.012_f32).exp(); }
        if sl.lead_debt_y.abs() > 0.05 && (t_dy * sl.lead_debt_y) > 0.0 {
            let p = sl.lead_debt_y.abs().min(t_dy.abs() * pr).copysign(sl.lead_debt_y);
            t_dy -= p; sl.lead_debt_y -= p;
        } else { sl.lead_debt_y *= (-dt_sec / 0.012_f32).exp(); }
        if raw_spd_s < 110.0 { peak = 0.0; }
    }
    if spec.micro_nudge > 0.01 && !is_decel && raw_spd_s >= 95.0 && raw_spd_s < spec.flick_enter_spd {
        let max_md = 7.0 * cs;
        let (mut mx_d, mut my_d) = (sl.micro_debt_x + t_dx * spec.micro_nudge, sl.micro_debt_y + t_dy * spec.micro_nudge);
        let mm = (mx_d * mx_d + my_d * my_d).sqrt();
        if mm > max_md && mm > 1e-4 { mx_d *= max_md / mm; my_d *= max_md / mm; }
        t_dx += mx_d - sl.micro_debt_x; t_dy += my_d - sl.micro_debt_y;
        sl.micro_debt_x = mx_d; sl.micro_debt_y = my_d;
    } else if sl.micro_debt_x.abs() > 0.05 || sl.micro_debt_y.abs() > 0.05 {
        if (t_dx * sl.micro_debt_x) > 0.0 {
            let p = sl.micro_debt_x.abs().min(t_dx.abs() * 0.45).copysign(sl.micro_debt_x);
            t_dx -= p; sl.micro_debt_x -= p;
        } else { sl.micro_debt_x *= (-dt_sec / 0.010_f32).exp(); }
        if (t_dy * sl.micro_debt_y) > 0.0 {
            let p = sl.micro_debt_y.abs().min(t_dy.abs() * 0.45).copysign(sl.micro_debt_y);
            t_dy -= p; sl.micro_debt_y -= p;
        } else { sl.micro_debt_y *= (-dt_sec / 0.010_f32).exp(); }
    }
    if sl.brake_until_ms > now_ms && raw_mag <= (cfg.rebound_clamp_px * cs) && !is_launch {
        let keep = if cfg.settle_damp > 0.05 { clamp_f(1.0 - cfg.settle_damp * 0.55, 0.35, 0.85) } else { 0.55 };
        t_dx *= keep; t_dy *= keep;
    }
    sl.boost_ema = if is_hard_stop { 0.0 } else { peak };
    let (h_dx, h_dy) = apply_organic_envelope(sl, raw_dx as f32, raw_dy as f32, t_dx, t_dy, now_ms, cs);
    t_dx = h_dx; t_dy = h_dy;
    let was_moved = sl.moved_once;
    sl.last_hw_move_ms = now_ms; sl.last_hw_move_us = sample_us;
    sl.last_spd_s = spd_ema; sl.prev_speed = sl.last_speed; sl.last_speed = raw_mag;
    sl.last_dx = t_dx; sl.last_dy = t_dy; sl.moved_once = true;
    if is_rev {
        if (t_dx * sl.accum_x) < 0.0 { sl.accum_x = 0.0; }
        if (t_dy * sl.accum_y) < 0.0 { sl.accum_y = 0.0; }
    }
    sl.accum_x += t_dx; sl.accum_y += t_dy;
    let target_chunk = if spec.chunk_px >= 4.0 { spec.chunk_px * cs } else if cfg.crisp_chunk_mode && razor_chunk_px >= (4.0 * cs) { razor_chunk_px } else { 0.0 };
    if target_chunk >= (4.0 * cs) && was_moved && !is_launch && !is_rev && !is_decel && !is_hard_stop && raw_spd_s >= spec.chunk_enter_spd {
        if (sl.accum_x * sl.accum_x + sl.accum_y * sl.accum_y).sqrt() < target_chunk && (now_ms - sl.last_emit_ms) < spec.max_hold_ms {
            return dec;
        }
    }
    let (mx, my) = ((span_x / 2).max(120), (span_y / 2).max(120));
    let (sx, sy) = ((sl.accum_x.round() as i32).clamp(-mx, mx), (sl.accum_y.round() as i32).clamp(-my, my));
    if sx == 0 && sy == 0 { return dec; }
    sl.accum_x -= sx as f32; sl.accum_y -= sy as f32; sl.last_emit_ms = now_ms;
    dec.should_emit = true; dec.step_x = sx; dec.step_y = sy;
    dec.fired_jerk = fired_jerk; dec.arm_hard_brake = is_hard_stop;
    dec.arm_rebound_clamp = is_hard_stop && cfg.rebound_clamp_ms > 0; dec.sub_chunks = 1;
    dec
}

#[inline]
pub fn settle_exact_remainder(sl: &mut SlotState, dev: &TouchDevice, strict_1x: bool, now_ms: i64) -> Option<(i32, i32)> {
    let _ = (strict_1x, now_ms);
    let _ = drain_kalman_residual(sl);
    let (fx, fy) = (sl.accum_x.round() as i32, sl.accum_y.round() as i32);
    let out = if fx != 0 || fy != 0 {
        let nx = clamp_i(sl.virt_x + fx, dev.min_x + 1, dev.max_x - 1);
        let ny = clamp_i(sl.virt_y + fy, dev.min_y + 1, dev.max_y - 1);
        if nx != sl.virt_x || ny != sl.virt_y { Some((nx, ny)) } else { None }
    } else { None };
    sl.accum_x = 0.0; sl.accum_y = 0.0; sl.lead_debt_x = 0.0; sl.lead_debt_y = 0.0;
    sl.pred_debt_x = 0.0; sl.pred_debt_y = 0.0; sl.micro_debt_x = 0.0; sl.micro_debt_y = 0.0;
    sl.noise_acc_x = 0.0; sl.noise_acc_y = 0.0; sl.boost_ema = 0.0; sl.last_spd_s = 0.0;
    sl.smooth_dir_x = 0.0; sl.smooth_dir_y = 0.0; sl.v_intent_accum = 0.0;
    out
}
