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
    if edge1 <= edge0 {
        return if x >= edge1 { 1.0 } else { 0.0 };
    }
    let u = clamp_f((x - edge0) / (edge1 - edge0), 0.0, 1.0);
    u * u * (3.0 - 2.0 * u)
}

#[inline]
fn exp_alpha(dt_sec: f32, tau_sec: f32) -> f32 {
    1.0 - (-dt_sec.max(1e-4) / tau_sec.max(1e-4)).exp()
}

#[inline]
pub fn shape_axis_and_deadzone(
    raw_dx: f32,
    raw_dy: f32,
    effective_dz: f32,
    cfg: &RelayTuningConfig,
    cs: f32,
    swapped_hv_screen: bool,
    v_level_scale: f32,
) -> (f32, f32) {
    let mag = (raw_dx * raw_dx + raw_dy * raw_dy).sqrt();
    if mag < effective_dz {
        return (0.0, 0.0);
    }
    let cone_deg = clamp_f(cfg.snap_deg, 0.0, 15.0);
    if cone_deg <= 0.25 || v_level_scale <= 0.01 {
        return (raw_dx, raw_dy);
    }

    let (h, mut v) = if swapped_hv_screen { (raw_dy, raw_dx) } else { (raw_dx, raw_dy) };
    let ah = h.abs();
    let av = v.abs();

    if ah > av && ah >= (0.35 * cs) {
        let deg = av.atan2(ah).to_degrees();
        if deg <= cone_deg {
            let core = (cone_deg * 0.55).min(9.5);
            let bell = if deg <= core {
                1.0
            } else {
                1.0 - smoothstep_hermite(core, cone_deg, deg)
            };
            let max_pull = clamp_f(0.55 + (cone_deg / 15.0) * 0.45, 0.0, 1.0);
            let pull = clamp_f(bell * max_pull * v_level_scale, 0.0, 1.0);
            if pull > 0.001 {
                v *= 1.0 - pull;
            }
        }
    }
    if swapped_hv_screen { (v, h) } else { (h, v) }
}

#[inline]
pub fn process_razor_delta(
    sl: &mut SlotState,
    dev: &TouchDevice,
    cfg: &RelayTuningConfig,
    raw_dx: i32,
    raw_dy: i32,
    now_ms: i64,
    sample_us: i64,
    hw_interval_ms: f32,
    razor_chunk_px: f32,
    surface_rot: u8,
) -> SnapDecision {
    let _ = razor_chunk_px;
    let mut dec = SnapDecision::default();
    if raw_dx == 0 && raw_dy == 0 {
        return dec;
    }

    let cs = dev.coord_scale.max(0.5);
    let raw_mag = ((raw_dx * raw_dx + raw_dy * raw_dy) as f32).sqrt();
    let span_x = (dev.max_x - dev.min_x).max(200);
    let span_y = (dev.max_y - dev.min_y).max(200);
    let short_span = span_x.min(span_y) as f32;

    let default_dt = clamp_f(hw_interval_ms * 1e-3_f32, 0.002, 0.017);
    let dt_sec = if sl.moved_once && sl.last_hw_move_us > 0 && sample_us > sl.last_hw_move_us {
        let delta_us = sample_us - sl.last_hw_move_us;
        if delta_us >= 500 && delta_us <= 200_000 {
            clamp_f((delta_us as f32) * 1e-6_f32, 0.002, 0.025)
        } else { default_dt }
    } else { default_dt };

    let raw_spd_s = (raw_mag / cs) / dt_sec;

    if cfg.spike_filter {
        let spike_limit = (short_span / 4.5).max(200.0 * cs);
        if raw_mag > spike_limit && sl.last_speed < (raw_mag * 0.35) {
            dec.blocked_spike = true;
            return dec;
        }
    }

    // 1. Anchor lock (Фиксация стартовой точки)
    if cfg.anchor_lock && !sl.anchor_broken {
        let ddx = (sl.real_x - sl.down_x) as f32;
        let ddy = (sl.real_y - sl.down_y) as f32;
        let from_down = (ddx * ddx + ddy * ddy).sqrt();
        if from_down < (3.5 * cs) && (now_ms - sl.down_ms) < 16 {
            return dec;
        }
        sl.anchor_broken = true;
    } else {
        sl.anchor_broken = true;
    }

    // 2. Start noise zone NZ (Отсечка шума старта)
    let nz_px = clamp_f(cfg.noise_zone_px, 0.0, 8.0) * cs;
    if nz_px > 0.25 && sl.total_travel_px < nz_px {
        sl.noise_acc_x += raw_dx as f32;
        sl.noise_acc_y += raw_dy as f32;
        let nm = (sl.noise_acc_x * sl.noise_acc_x + sl.noise_acc_y * sl.noise_acc_y).sqrt();
        if nm < nz_px {
            return dec;
        }
        sl.total_travel_px = nz_px;
        sl.noise_acc_x = 0.0;
        sl.noise_acc_y = 0.0;
    } else {
        sl.total_travel_px = (sl.total_travel_px + raw_mag).min(100_000.0);
    }

    sl.tap_lock_broken = true;
    sl.pending_hard_brake = false;
    sl.need_pause_brake = false;

    // 3. Touch filtration & Anti-tremor (Фильтрация касаний + Анти-тремор)
    let (stab_dx, stab_dy) = stabilize_delta_1x(sl, cfg, raw_dx as f32, raw_dy as f32, cs, dt_sec);
    if stab_dx == 0.0 && stab_dy == 0.0 {
        return dec;
    }

    // 4. Deadzone DZ + Axis snap (Мёртвая зона + Прилипание к осям + реліз при отдаче)
    let swapped = (surface_rot & 1) == 1;
    let v_raw_screen = if swapped { stab_dx } else { stab_dy };
    let h_raw_screen = if swapped { stab_dy } else { stab_dx };
    let av_s = v_raw_screen.abs();
    let ah_s = h_raw_screen.abs();
    let diag_ratio = if ah_s > 0.1 { av_s / ah_s } else { 1.0 };

    if av_s < (0.15 * cs) || (ah_s >= (1.0 * cs) && diag_ratio <= 0.28) {
        sl.v_intent_accum *= (-dt_sec / 0.012_f32).exp();
    } else if sl.v_intent_accum == 0.0 || (v_raw_screen * sl.v_intent_accum) > 0.0 {
        sl.v_intent_accum = clamp_f(sl.v_intent_accum + v_raw_screen, -32.0 * cs, 32.0 * cs);
    } else {
        sl.v_intent_accum = v_raw_screen * 0.20;
    }

    let recoil_lo = if cfg.recoil_grip { 6.5 } else { 8.5 };
    let recoil_hi = if cfg.recoil_grip { 15.0 } else { 18.0 };
    let v_intent_release = smoothstep_hermite(recoil_lo * cs, recoil_hi * cs, sl.v_intent_accum.abs())
        .max(smoothstep_hermite(0.32, 0.58, diag_ratio));
    let v_level_scale = 1.0 - v_intent_release;

    let (mut t_dx, mut t_dy) = shape_axis_and_deadzone(
        stab_dx, stab_dy, clamp_f(cfg.deadzone_px, 0.0, 4.0) * cs, cfg, cs, swapped, v_level_scale,
    );
    if t_dx == 0.0 && t_dy == 0.0 {
        return dec;
    }

    // 5. Gain / GainX / GainY (Резкость общая / X / Y — работает на всех профилях!)
    let gx = clamp_f(cfg.gain * cfg.gain_x, 0.35, 2.20);
    let gy = clamp_f(cfg.gain * cfg.gain_y, 0.35, 2.20);
    if swapped { t_dy *= gx; t_dx *= gy; } else { t_dx *= gx; t_dy *= gy; }

    let cur_mag = (t_dx * t_dx + t_dy * t_dy).sqrt();
    let prev_mag = (sl.last_dx * sl.last_dx + sl.last_dy * sl.last_dy).sqrt();
    let is_reversal = if sl.moved_once && cur_mag > (0.45 * cs) && prev_mag > (0.45 * cs) {
        ((t_dx * sl.last_dx + t_dy * sl.last_dy) / (cur_mag * prev_mag)) < -0.20
    } else { false };

    let prev_spd = if !sl.moved_once || sl.last_hw_move_us == 0 || is_reversal { 0.0 } else { sl.last_spd_s };
    let spd_env = if !sl.moved_once || is_reversal || raw_spd_s >= prev_spd || raw_spd_s < (prev_spd * 0.75) {
        raw_spd_s
    } else {
        prev_spd + exp_alpha(dt_sec, 0.005) * (raw_spd_s - prev_spd)
    };

    // 6. Trajectory straightening (Выпрямление траектории)
    if cfg.straighten_gain > 0.01 && cur_mag > 1e-4 {
        let ux = t_dx / cur_mag;
        let uy = t_dy / cur_mag;
        let dn = (sl.smooth_dir_x * sl.smooth_dir_x + sl.smooth_dir_y * sl.smooth_dir_y).sqrt();
        if !sl.moved_once || is_reversal || dn < 0.5 || (ux * sl.smooth_dir_x + uy * sl.smooth_dir_y) < 0.25 {
            sl.smooth_dir_x = ux; sl.smooth_dir_y = uy;
        } else {
            if spd_env >= 150.0 {
                let par = t_dx * sl.smooth_dir_x + t_dy * sl.smooth_dir_y;
                let px = t_dx - par * sl.smooth_dir_x;
                let py = t_dy - par * sl.smooth_dir_y;
                let pm = (px * px + py * py).sqrt();
                if pm <= (4.8 * cs) && par > 0.0 {
                    let sg = clamp_f(cfg.straighten_gain * 1.45, 0.0, 0.85);
                    let keep = 1.0 - sg * (1.0 - smoothstep_hermite(2.2 * cs, 4.8 * cs, pm));
                    t_dx = par * sl.smooth_dir_x + px * keep;
                    t_dy = par * sl.smooth_dir_y + py * keep;
                }
            }
            let da = exp_alpha(dt_sec, 0.012);
            let nx_d = sl.smooth_dir_x + da * (ux - sl.smooth_dir_x);
            let ny_d = sl.smooth_dir_y + da * (uy - sl.smooth_dir_y);
            let nm = (nx_d * nx_d + ny_d * ny_d).sqrt();
            if nm > 1e-4 { sl.smooth_dir_x = nx_d / nm; sl.smooth_dir_y = ny_d / nm; }
        }
    }

    // 7. Micro-boost (Микро-доводка в голову — только на медленном прицеливании < 190 px/s)
    if cfg.micro_boost_gain > 0.01 && raw_spd_s < 190.0 {
        let mw = 1.0 - smoothstep_hermite(80.0, 190.0, raw_spd_s);
        let mm = 1.0 + clamp_f(cfg.micro_boost_gain, 0.0, 0.36) * mw;
        t_dx *= mm;
        t_dy *= mm;
    }

    // 8. Onset Phase-Lead Launch (Стартовый рывок — ТОЛЬКО при старте/развороте, без постоянного ускорения!)
    let mut fired_jerk = false;
    if cfg.phase_lead_jerk && cfg.phase_lead_gain > 0.01 && raw_spd_s >= 140.0 {
        if is_reversal || !sl.moved_once || raw_spd_s > (prev_spd * 1.12) {
            let dv = (raw_spd_s - prev_spd).max(0.0);
            let aw = clamp_f(dv / 520.0, 0.0, 1.0);
            let kick = 1.0 + clamp_f(cfg.phase_lead_gain * 0.45 * aw, 0.0, 0.90);
            t_dx *= kick;
            t_dy *= kick;
            if kick >= 1.12 { fired_jerk = true; }
        }
    }

    // 9. Prediction (Упреждение 0..5 кадров — строго 1.00x с плавным возвратом)
    if is_reversal {
        sl.pred_debt_x = 0.0; sl.pred_debt_y = 0.0;
    } else if cfg.predict_frames > 0.05 {
        let pf = clamp_f(cfg.predict_frames, 0.0, 5.0);
        let max_pd = pf * 7.0 * cs;
        if raw_spd_s >= 90.0 && raw_spd_s >= (prev_spd * 0.85) {
            let lead_scale = pf * 0.14;
            let mut cx = sl.pred_debt_x + t_dx * lead_scale;
            let mut cy = sl.pred_debt_y + t_dy * lead_scale;
            let cm = (cx * cx + cy * cy).sqrt();
            if cm > max_pd && cm > 1e-4 { cx *= max_pd / cm; cy *= max_pd / cm; }
            t_dx += cx - sl.pred_debt_x;
            t_dy += cy - sl.pred_debt_y;
            sl.pred_debt_x = cx; sl.pred_debt_y = cy;
        } else {
            if sl.pred_debt_x.abs() > 0.05 && (t_dx * sl.pred_debt_x) > 0.0 {
                let p = sl.pred_debt_x.abs().min(t_dx.abs() * 0.30).copysign(sl.pred_debt_x);
                t_dx -= p; sl.pred_debt_x -= p;
            } else { sl.pred_debt_x *= (-dt_sec / 0.020_f32).exp(); }
            if sl.pred_debt_y.abs() > 0.05 && (t_dy * sl.pred_debt_y) > 0.0 {
                let p = sl.pred_debt_y.abs().min(t_dy.abs() * 0.30).copysign(sl.pred_debt_y);
                t_dy -= p; sl.pred_debt_y -= p;
            } else { sl.pred_debt_y *= (-dt_sec / 0.020_f32).exp(); }
        }
    }

    // 10. Inertia 1:1 (Инерция 1:1)
    if cfg.inertia_comp > 0.005 && !is_reversal {
        let ic = clamp_f(cfg.inertia_comp, 0.0, 0.25);
        let ia = exp_alpha(dt_sec, 0.016);
        sl.inertia_vx += ia * (t_dx - sl.inertia_vx);
        sl.inertia_vy += ia * (t_dy - sl.inertia_vy);
        t_dx = t_dx * (1.0 - ic) + sl.inertia_vx * ic;
        t_dy = t_dy * (1.0 - ic) + sl.inertia_vy * ic;
    } else {
        sl.inertia_vx = t_dx; sl.inertia_vy = t_dy;
    }

    // 11. Soft stop after flick (Мягкий стоп после флика — 0ms = полностью выключен!)
    let mut peak = if is_reversal { 0.0 } else { sl.boost_ema.max(raw_spd_s) };
    if cfg.settle_ms > 0 {
        if peak >= 450.0 && raw_spd_s < (peak * 0.42) {
            sl.settle_until_ms = now_ms + cfg.settle_ms;
            peak = 0.0;
        }
        if now_ms < sl.settle_until_ms {
            let damp = clamp_f(cfg.settle_damp, 0.15, 0.85) * 0.55;
            t_dx *= 1.0 - damp;
            t_dy *= 1.0 - damp;
        }
    } else {
        sl.settle_until_ms = 0;
        if raw_spd_s < 160.0 { peak = 0.0; }
    }
    sl.boost_ema = peak;

    let (h_dx, h_dy) = apply_organic_envelope(sl, raw_dx as f32, raw_dy as f32, t_dx, t_dy, now_ms, cs);
    t_dx = h_dx; t_dy = h_dy;

    sl.last_hw_move_ms = now_ms;
    sl.last_hw_move_us = sample_us;
    sl.last_spd_s = spd_env;
    sl.prev_speed = sl.last_speed;
    sl.last_speed = raw_mag;
    sl.last_dx = t_dx; sl.last_dy = t_dy;
    sl.moved_once = true;

    if is_reversal {
        if (t_dx * sl.accum_x) < 0.0 { sl.accum_x = 0.0; }
        if (t_dy * sl.accum_y) < 0.0 { sl.accum_y = 0.0; }
    }

    sl.accum_x += t_dx;
    sl.accum_y += t_dy;

    // 12. REAL DISCRETE CHUNKS (Чанки / Куски 0..20 -> 0..76px discrete jumps, zero speedup!)
    let ch = clamp_f(cfg.chunk_px, 0.0, 20.0);
    let acc_mag = (sl.accum_x * sl.accum_x + sl.accum_y * sl.accum_y).sqrt();
    let ready = if ch < 0.5 {
        acc_mag >= 0.5
    } else {
        let step_px = (ch * 3.8) * cs; // 10 -> 38px, 15 -> 57px, 20 -> 76px!
        let hold_ms = (18.0 + ch * 1.8) as i64; // 20..54ms real coalescing window
        let elapsed = if sl.last_emit_ms > 0 { now_ms - sl.last_emit_ms } else { 0 };
        if acc_mag >= step_px {
            fired_jerk = true;
            true
        } else {
            (is_reversal && acc_mag >= (1.5 * cs)) || (elapsed >= hold_ms && acc_mag >= (2.0 * cs))
        }
    };

    if !ready {
        return dec;
    }

    let mx = (span_x / 2).max(120);
    let my = (span_y / 2).max(120);
    let sx = (sl.accum_x.round() as i32).clamp(-mx, mx);
    let sy = (sl.accum_y.round() as i32).clamp(-my, my);
    if sx == 0 && sy == 0 {
        return dec;
    }

    sl.accum_x -= sx as f32;
    sl.accum_y -= sy as f32;
    sl.last_emit_ms = now_ms;

    dec.should_emit = true;
    dec.step_x = sx;
    dec.step_y = sy;
    dec.fired_jerk = fired_jerk;
    dec.sub_chunks = 1;
    dec
}

#[inline]
pub fn settle_exact_remainder(
    sl: &mut SlotState, dev: &TouchDevice, strict_1x: bool, now_ms: i64,
) -> Option<(i32, i32)> {
    let _ = strict_1x;
    let cs = dev.coord_scale.max(0.5);
    let _ = drain_kalman_residual(sl);
    let rem_x = clamp_f(sl.accum_x, -120.0 * cs, 120.0 * cs);
    let rem_y = clamp_f(sl.accum_y, -120.0 * cs, 120.0 * cs);
    let rem_mag = (rem_x * rem_x + rem_y * rem_y).sqrt();
    let recent = sl.last_hw_move_ms > 0 && (now_ms - sl.last_hw_move_ms) <= 35;

    sl.accum_x = 0.0; sl.accum_y = 0.0;
    sl.lead_debt_x = 0.0; sl.lead_debt_y = 0.0;
    sl.pred_debt_x = 0.0; sl.pred_debt_y = 0.0;
    sl.micro_debt_x = 0.0; sl.micro_debt_y = 0.0;
    sl.noise_acc_x = 0.0; sl.noise_acc_y = 0.0;
    sl.boost_ema = 0.0; sl.last_spd_s = 0.0;
    sl.smooth_dir_x = 0.0; sl.smooth_dir_y = 0.0;
    sl.v_intent_accum = 0.0; sl.settle_until_ms = 0;

    if !recent || rem_mag < (1.5 * cs) {
        return None;
    }
    let nx = clamp_i(sl.virt_x + rem_x.round() as i32, dev.min_x + 1, dev.max_x - 1);
    let ny = clamp_i(sl.virt_y + rem_y.round() as i32, dev.min_y + 1, dev.max_y - 1);
    if nx != sl.virt_x || ny != sl.virt_y { Some((nx, ny)) } else { None }
}
