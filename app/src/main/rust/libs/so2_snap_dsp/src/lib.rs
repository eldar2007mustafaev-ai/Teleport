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

struct FlickSpec {
    cone_core_deg: f32,
    cone_outer_deg: f32,
    axis_max_pull: f32,
    diag_straighten: f32,
    recoil_rel_lo: f32,
    recoil_rel_hi: f32,
    diag_lo: f32,
    diag_hi: f32,
    flick_enter_spd: f32,
    flick_peak_spd: f32,
    flick_punch: f32,
    onset_kick: f32,
    end_chunk_px: f32,
    end_hold_ms: i64,
    use_user_gain: bool,
    deadzone_px: f32,
}

#[inline]
fn resolve_flick_spec(cfg: &RelayTuningConfig) -> FlickSpec {
    let sharp = if cfg.phase_lead_jerk {
        clamp_f(cfg.phase_lead_gain / 2.0, 0.0, 1.0)
    } else {
        0.65
    };
    match cfg.preset_id {
        // 1: RAZOR TELEPORT — crisp flick sharpness + end-of-flick snap chunk, zero lock
        1 => FlickSpec {
            cone_core_deg: 8.5, cone_outer_deg: 15.5, axis_max_pull: 1.00,
            diag_straighten: 0.72, recoil_rel_lo: 7.5, recoil_rel_hi: 16.5,
            diag_lo: 0.30, diag_hi: 0.56,
            flick_enter_spd: 300.0, flick_peak_spd: 1150.0,
            flick_punch: 0.42 + sharp * 0.22, onset_kick: 0.26 + sharp * 0.14,
            end_chunk_px: 14.0, end_hold_ms: 8,
            use_user_gain: false, deadzone_px: 0.0,
        },
        // 3: HEAD-LEVEL LASER — flat horizontal + clean end-of-flick snap
        3 => FlickSpec {
            cone_core_deg: 9.5, cone_outer_deg: 16.5, axis_max_pull: 1.00,
            diag_straighten: 0.78, recoil_rel_lo: 8.5, recoil_rel_hi: 18.0,
            diag_lo: 0.34, diag_hi: 0.58,
            flick_enter_spd: 320.0, flick_peak_spd: 1200.0,
            flick_punch: 0.44, onset_kick: 0.28,
            end_chunk_px: 12.0, end_hold_ms: 8,
            use_user_gain: false, deadzone_px: 0.0,
        },
        // 4: ESPORT ROG — tighter tournament flick
        4 => FlickSpec {
            cone_core_deg: 6.5, cone_outer_deg: 12.5, axis_max_pull: 0.92,
            diag_straighten: 0.58, recoil_rel_lo: 6.5, recoil_rel_hi: 14.5,
            diag_lo: 0.26, diag_hi: 0.50,
            flick_enter_spd: 340.0, flick_peak_spd: 1250.0,
            flick_punch: 0.34, onset_kick: 0.22,
            end_chunk_px: 10.0, end_hold_ms: 7,
            use_user_gain: false, deadzone_px: 0.0,
        },
        // 5: ADAPTIVE — slider 0..200% controls flick sharpness (1.20x..1.68x), 0ms normal aim
        5 => FlickSpec {
            cone_core_deg: 7.0 + sharp * 2.5, cone_outer_deg: 13.0 + sharp * 3.5,
            axis_max_pull: 0.94 + sharp * 0.06, diag_straighten: 0.58 + sharp * 0.20,
            recoil_rel_lo: 7.0 + sharp * 2.0, recoil_rel_hi: 15.5 + sharp * 3.0,
            diag_lo: 0.28 + sharp * 0.06, diag_hi: 0.52 + sharp * 0.08,
            flick_enter_spd: 340.0 - sharp * 50.0, flick_peak_spd: 1250.0 - sharp * 150.0,
            flick_punch: 0.20 + sharp * 0.48, onset_kick: 0.14 + sharp * 0.26,
            end_chunk_px: 10.0 + sharp * 8.0, end_hold_ms: 8,
            use_user_gain: false, deadzone_px: 0.0,
        },
        // 6: CUSTOM — editor sliders with end-of-flick chunk only
        _ => {
            let c_deg = clamp_f(cfg.snap_deg, 0.0, 15.0);
            let u_ch = clamp_f(cfg.chunk_px, 0.0, 20.0);
            FlickSpec {
                cone_core_deg: (c_deg * 0.55).min(9.5), cone_outer_deg: c_deg,
                axis_max_pull: clamp_f(cfg.axis_lock_factor * 2.4, 0.0, 1.00),
                diag_straighten: clamp_f(cfg.straighten_gain * 1.4, 0.0, 0.85),
                recoil_rel_lo: 7.5, recoil_rel_hi: 17.0, diag_lo: 0.30, diag_hi: 0.56,
                flick_enter_spd: 310.0, flick_peak_spd: 1180.0,
                flick_punch: sharp * 0.65, onset_kick: sharp * 0.36,
                end_chunk_px: if u_ch < 1.0 { 0.0 } else { u_ch * 1.2 },
                end_hold_ms: if u_ch < 1.0 { 0 } else { 8 },
                use_user_gain: true, deadzone_px: clamp_f(cfg.deadzone_px, 0.0, 1.5),
            }
        }
    }
}

#[inline]
pub fn shape_axis_and_deadzone(
    raw_dx: f32, raw_dy: f32, effective_dz: f32,
    cfg: &RelayTuningConfig, cs: f32, swapped_hv_screen: bool, v_level_scale: f32,
) -> (f32, f32) {
    let mag = (raw_dx * raw_dx + raw_dy * raw_dy).sqrt();
    if mag < effective_dz {
        return (0.0, 0.0);
    }
    let spec = resolve_flick_spec(cfg);
    let (h, mut v) = if swapped_hv_screen { (raw_dy, raw_dx) } else { (raw_dx, raw_dy) };
    let ah = h.abs();
    let av = v.abs();

    if spec.cone_outer_deg > 0.25 && spec.axis_max_pull > 0.01 && v_level_scale > 0.01 && ah > av && ah >= (0.35 * cs) {
        let deg = av.atan2(ah).to_degrees();
        if deg <= spec.cone_outer_deg {
            let bell = if deg <= spec.cone_core_deg {
                1.0
            } else {
                1.0 - smoothstep_hermite(spec.cone_core_deg, spec.cone_outer_deg, deg)
            };
            let pull = clamp_f(bell * spec.axis_max_pull * v_level_scale, 0.0, 1.0);
            if pull > 0.001 {
                v *= 1.0 - pull;
            }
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
    let _ = razor_chunk_px;
    let mut dec = SnapDecision::default();
    if raw_dx == 0 && raw_dy == 0 {
        return dec;
    }

    let cs = dev.coord_scale.max(0.5);
    let raw_mag = ((raw_dx * raw_dx + raw_dy * raw_dy) as f32).sqrt();
    let spec = resolve_flick_spec(cfg);

    let default_dt = clamp_f(hw_interval_ms * 1e-3_f32, 0.002, 0.017);
    let dt_sec = if sl.moved_once && sl.last_hw_move_us > 0 && sample_us > sl.last_hw_move_us {
        let delta_us = sample_us - sl.last_hw_move_us;
        if delta_us >= 500 && delta_us <= 200_000 {
            clamp_f((delta_us as f32) * 1e-6_f32, 0.002, 0.025)
        } else { default_dt }
    } else { default_dt };

    let raw_spd_s = (raw_mag / cs) / dt_sec;
    sl.total_travel_px = (sl.total_travel_px + raw_mag).min(100_000.0);

    let span_x = (dev.max_x - dev.min_x).max(200);
    let span_y = (dev.max_y - dev.min_y).max(200);
    let short_span = span_x.min(span_y) as f32;
    if cfg.spike_filter {
        let spike_limit = (short_span / 4.5).max(200.0 * cs);
        if raw_mag > spike_limit && sl.last_speed < (raw_mag * 0.35) {
            dec.blocked_spike = true;
            return dec;
        }
    }

    sl.tap_lock_broken = true;
    sl.anchor_broken = true;
    sl.brake_until_ms = 0;
    sl.settle_until_ms = 0;
    sl.pending_hard_brake = false;
    sl.need_pause_brake = false;
    sl.noise_acc_x = 0.0; sl.noise_acc_y = 0.0;
    sl.inertia_vx = 0.0; sl.inertia_vy = 0.0;
    sl.lead_debt_x = 0.0; sl.lead_debt_y = 0.0;
    sl.pred_debt_x = 0.0; sl.pred_debt_y = 0.0;
    sl.micro_debt_x = 0.0; sl.micro_debt_y = 0.0;
    sl.tremor_flip_count = 0;

    let (stab_dx, stab_dy) = stabilize_delta_1x(sl, cfg, raw_dx as f32, raw_dy as f32, cs, dt_sec);
    if stab_dx == 0.0 && stab_dy == 0.0 {
        return dec;
    }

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

    let diag_release = smoothstep_hermite(spec.diag_lo, spec.diag_hi, diag_ratio);
    let v_intent_release = smoothstep_hermite(
        spec.recoil_rel_lo * cs, spec.recoil_rel_hi * cs, sl.v_intent_accum.abs(),
    ).max(diag_release);
    let v_level_scale = 1.0 - v_intent_release;

    let (mut t_dx, mut t_dy) = shape_axis_and_deadzone(
        stab_dx, stab_dy, spec.deadzone_px * cs, cfg, cs, swapped, v_level_scale,
    );
    if t_dx == 0.0 && t_dy == 0.0 {
        return dec;
    }

    if spec.use_user_gain {
        let gx = clamp_f(cfg.gain * cfg.gain_x * cfg.axis_scale_x, 0.50, 1.95);
        let gy = clamp_f(cfg.gain * cfg.gain_y * cfg.axis_scale_y, 0.50, 1.95);
        if swapped { t_dy *= gx; t_dx *= gy; } else { t_dx *= gx; t_dy *= gy; }
    }

    let cur_mag = (t_dx * t_dx + t_dy * t_dy).sqrt();
    let prev_mag = (sl.last_dx * sl.last_dx + sl.last_dy * sl.last_dy).sqrt();
    let is_reversal = if sl.moved_once && cur_mag > (0.45 * cs) && prev_mag > (0.45 * cs) {
        ((t_dx * sl.last_dx + t_dy * sl.last_dy) / (cur_mag * prev_mag)) < -0.18
    } else { false };

    let prev_spd = if !sl.moved_once || sl.last_hw_move_us == 0 || is_reversal { 0.0 } else { sl.last_spd_s };
    let spd_env = if !sl.moved_once || is_reversal || raw_spd_s >= prev_spd || raw_spd_s < (prev_spd * 0.78) {
        raw_spd_s
    } else {
        prev_spd + exp_alpha(dt_sec, 0.003) * (raw_spd_s - prev_spd)
    };

    if cur_mag > 1e-4 {
        let ux = t_dx / cur_mag;
        let uy = t_dy / cur_mag;
        let dn = (sl.smooth_dir_x * sl.smooth_dir_x + sl.smooth_dir_y * sl.smooth_dir_y).sqrt();
        if !sl.moved_once || is_reversal || dn < 0.5 || (ux * sl.smooth_dir_x + uy * sl.smooth_dir_y) < 0.25 {
            sl.smooth_dir_x = ux;
            sl.smooth_dir_y = uy;
        } else {
            if spd_env >= 220.0 && v_level_scale < 0.65 && spec.diag_straighten > 0.01 {
                let par = t_dx * sl.smooth_dir_x + t_dy * sl.smooth_dir_y;
                let px = t_dx - par * sl.smooth_dir_x;
                let py = t_dy - par * sl.smooth_dir_y;
                let pm = (px * px + py * py).sqrt();
                if pm <= (4.0 * cs) && par > 0.0 {
                    let keep = 1.0 - spec.diag_straighten * (1.0 - smoothstep_hermite(2.0 * cs, 4.0 * cs, pm));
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

    // Track peak flick speed in boost_ema (used ONLY to detect end-of-flick decel tail)
    let mut peak = if is_reversal { 0.0 } else { sl.boost_ema };
    if raw_spd_s >= spec.flick_enter_spd {
        peak = peak.max(raw_spd_s);
    }
    let in_end_tail = peak >= (spec.flick_enter_spd * 1.25)
        && raw_spd_s < (peak * 0.72)
        && raw_spd_s >= (spec.flick_enter_spd * 0.25);

    // Controlled flick sharpness + instant onset kick (zero speedup on slow/normal aim!)
    let curve_u = smoothstep_hermite(spec.flick_enter_spd, spec.flick_peak_spd, spd_env);
    let base_mult = 1.0 + spec.flick_punch * curve_u;
    let onset_add = if spec.onset_kick > 0.01
        && raw_spd_s >= spec.flick_enter_spd
        && (is_reversal || !sl.moved_once || raw_spd_s > (prev_spd * 1.18))
    {
        spec.onset_kick * clamp_f((raw_spd_s - prev_spd).max(0.0) / 500.0, 0.0, 1.0)
    } else { 0.0 };

    let mult = clamp_f(base_mult + onset_add, 1.0, 1.95);
    let fired_jerk = mult >= 1.18;
    t_dx *= mult;
    t_dy *= mult;

    let (h_dx, h_dy) = apply_organic_envelope(sl, raw_dx as f32, raw_dy as f32, t_dx, t_dy, now_ms, cs);
    t_dx = h_dx;
    t_dy = h_dy;

    sl.last_hw_move_ms = now_ms;
    sl.last_hw_move_us = sample_us;
    sl.last_spd_s = spd_env;
    sl.prev_speed = sl.last_speed;
    sl.last_speed = raw_mag;
    sl.last_dx = t_dx;
    sl.last_dy = t_dy;
    sl.moved_once = true;

    if is_reversal {
        if (t_dx * sl.accum_x) < 0.0 { sl.accum_x = 0.0; }
        if (t_dy * sl.accum_y) < 0.0 { sl.accum_y = 0.0; }
    }

    sl.accum_x += t_dx;
    sl.accum_y += t_dy;

    // Normal aim & active flick: 0ms immediate emit!
    // ONLY on end-of-flick decel tail: coalesce into 1 crisp landing chunk, then reset peak -> zero lock!
    let acc_mag = (sl.accum_x * sl.accum_x + sl.accum_y * sl.accum_y).sqrt();
    let hold_elapsed = if sl.last_emit_ms > 0 { now_ms - sl.last_emit_ms } else { spec.end_hold_ms };

    let ready = if in_end_tail && spec.end_chunk_px >= 2.0 {
        let hit_ch = acc_mag >= (spec.end_chunk_px * cs);
        let hit_tm = spec.end_hold_ms > 0 && hold_elapsed >= spec.end_hold_ms;
        if hit_ch || hit_tm || is_reversal {
            peak = 0.0; // Immediately release flick state so next transfer starts with 0ms lag!
            true
        } else {
            false
        }
    } else {
        if raw_spd_s < (spec.flick_enter_spd * 0.50) {
            peak = 0.0;
        }
        acc_mag >= 0.5
    };
    sl.boost_ema = peak;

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
    let rem_x = clamp_f(sl.accum_x, -40.0 * cs, 40.0 * cs);
    let rem_y = clamp_f(sl.accum_y, -40.0 * cs, 40.0 * cs);
    let rem_mag = (rem_x * rem_x + rem_y * rem_y).sqrt();
    let recent = sl.last_hw_move_ms > 0 && (now_ms - sl.last_hw_move_ms) <= 25;

    sl.accum_x = 0.0; sl.accum_y = 0.0;
    sl.lead_debt_x = 0.0; sl.lead_debt_y = 0.0;
    sl.pred_debt_x = 0.0; sl.pred_debt_y = 0.0;
    sl.micro_debt_x = 0.0; sl.micro_debt_y = 0.0;
    sl.noise_acc_x = 0.0; sl.noise_acc_y = 0.0;
    sl.boost_ema = 0.0; sl.last_spd_s = 0.0;
    sl.smooth_dir_x = 0.0; sl.smooth_dir_y = 0.0;
    sl.v_intent_accum = 0.0;

    if !recent || rem_mag < (1.5 * cs) {
        return None;
    }
    let nx = clamp_i(sl.virt_x + rem_x.round() as i32, dev.min_x + 1, dev.max_x - 1);
    let ny = clamp_i(sl.virt_y + rem_y.round() as i32, dev.min_y + 1, dev.max_y - 1);
    if nx != sl.virt_x || ny != sl.virt_y { Some((nx, ny)) } else { None }
}
