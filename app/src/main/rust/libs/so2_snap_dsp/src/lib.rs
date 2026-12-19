use so2_evdev::{clamp_f, clamp_i, SlotState, TouchDevice};
use so2_ipc_cfg::RelayTuningConfig;
use so2_input_envelope::{apply_organic_envelope, breathe_contact_aux};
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

struct PresetInjectSpec {
    cone_deg: f32,
    axis_max_pull: f32,
    recoil_rel_lo: f32,
    recoil_rel_hi: f32,
    diag_lo: f32,
    diag_hi: f32,
    micro_grip_mult: f32,
    micro_grip_spd: f32,
    v_sticky_extra: f32,
    chunk_px: f32,
    chunk_min_spd: f32,
    chunk_hold_ms: i64,
    settle_ms: i64,
    settle_damp: f32,
    snap_start_spd: f32,
    snap_peak_spd: f32,
    lead_base: f32,
    lead_cap: f32,
    max_debt_px: f32,
    brake_pay: f32,
    use_user_gain: bool,
    deadzone_px: f32,
}

#[inline]
fn resolve_preset_spec(cfg: &RelayTuningConfig) -> PresetInjectSpec {
    let sharp = if cfg.phase_lead_jerk {
        clamp_f(cfg.phase_lead_gain / 2.0, 0.25, 1.0)
    } else {
        0.75
    };

    match cfg.preset_id {
        // 1: БРИТВА • ТЕЛЕПОРТ — плотные резкие «куски» + 0мс старт + жёсткий стоп на голове
        1 => PresetInjectSpec {
            cone_deg: cfg.snap_deg.max(11.5).min(15.0),
            axis_max_pull: 0.86,
            recoil_rel_lo: 5.0,
            recoil_rel_hi: 13.5,
            diag_lo: 0.28,
            diag_hi: 0.54,
            micro_grip_mult: 0.82,
            micro_grip_spd: 175.0,
            v_sticky_extra: 0.88,
            chunk_px: if cfg.chunk_px >= 4.0 { clamp_f(cfg.chunk_px, 5.0, 18.0) } else { 11.5 },
            chunk_min_spd: 90.0,
            chunk_hold_ms: 8,
            settle_ms: cfg.settle_ms.max(14).min(30),
            settle_damp: cfg.settle_damp.max(0.56).min(0.85),
            snap_start_spd: 58.0,
            snap_peak_spd: 235.0,
            lead_base: 1.02 + sharp * 0.34,
            lead_cap: 1.40,
            max_debt_px: 78.0 + sharp * 34.0,
            brake_pay: 0.90,
            use_user_gain: true,
            deadzone_px: 0.0,
        },
        // 3: ЛИПКИЙ ХЕДШОТ — макс. липкость на голове + лазерная горизонталь 15° + магнитный тормоз + мягкие куски
        3 => PresetInjectSpec {
            cone_deg: cfg.snap_deg.max(14.5).min(15.0),
            axis_max_pull: 0.92,
            recoil_rel_lo: 6.0,
            recoil_rel_hi: 15.5,
            diag_lo: 0.34,
            diag_hi: 0.60,
            micro_grip_mult: 0.62,
            micro_grip_spd: 225.0,
            v_sticky_extra: 0.76,
            chunk_px: clamp_f(cfg.chunk_px.max(6.5), 6.5, 14.0),
            chunk_min_spd: 115.0,
            chunk_hold_ms: 7,
            settle_ms: cfg.settle_ms.max(22).min(35),
            settle_damp: cfg.settle_damp.max(0.74).min(0.90),
            snap_start_spd: 72.0,
            snap_peak_spd: 255.0,
            lead_base: 0.92,
            lead_cap: 1.12,
            max_debt_px: 76.0,
            brake_pay: 0.94,
            use_user_gain: true,
            deadzone_px: 0.0,
        },
        // 4: КИБЕРСПОРТ • ROG — турнирные чёткие куски + лёгкая липкость + контроль
        4 => PresetInjectSpec {
            cone_deg: cfg.snap_deg.max(9.0).min(14.0),
            axis_max_pull: 0.66,
            recoil_rel_lo: 4.2,
            recoil_rel_hi: 10.5,
            diag_lo: 0.22,
            diag_hi: 0.44,
            micro_grip_mult: 0.86,
            micro_grip_spd: 155.0,
            v_sticky_extra: 0.90,
            chunk_px: clamp_f(cfg.chunk_px.max(7.5), 7.5, 15.0),
            chunk_min_spd: 105.0,
            chunk_hold_ms: 6,
            settle_ms: cfg.settle_ms.max(12).min(28),
            settle_damp: cfg.settle_damp.max(0.48).min(0.80),
            snap_start_spd: 82.0,
            snap_peak_spd: 290.0,
            lead_base: 0.72,
            lead_cap: 0.88,
            max_debt_px: 58.0,
            brake_pay: 0.80,
            use_user_gain: true,
            deadzone_px: 0.0,
        },
        // 5: АВТОПОДБОР — масштабирует и куски, и липкость, и рывок от ползунка резкости (0..200%)
        5 => PresetInjectSpec {
            cone_deg: (9.5 + sharp * 5.0).max(cfg.snap_deg).min(15.0),
            axis_max_pull: 0.72 + sharp * 0.18,
            recoil_rel_lo: 4.5 + sharp * 1.8,
            recoil_rel_hi: 11.5 + sharp * 3.8,
            diag_lo: 0.26 + sharp * 0.07,
            diag_hi: 0.48 + sharp * 0.10,
            micro_grip_mult: clamp_f(0.84 - sharp * 0.16, 0.66, 0.86),
            micro_grip_spd: 165.0 + sharp * 45.0,
            v_sticky_extra: 0.86 - sharp * 0.08,
            chunk_px: clamp_f(cfg.chunk_px.max(7.0 + sharp * 4.5), 6.0, 16.0),
            chunk_min_spd: 110.0 - sharp * 22.0,
            chunk_hold_ms: 7,
            settle_ms: cfg.settle_ms.max(15).min(30),
            settle_damp: cfg.settle_damp.max(0.58).min(0.85),
            snap_start_spd: 82.0 - sharp * 24.0,
            snap_peak_spd: 295.0 - sharp * 60.0,
            lead_base: 0.70 + sharp * 0.62,
            lead_cap: 0.80 + sharp * 0.58,
            max_debt_px: 54.0 + sharp * 56.0,
            brake_pay: 0.80 + sharp * 0.14,
            use_user_gain: true,
            deadzone_px: 0.0,
        },
        // 6: СВОЙ КОНФИГ — полностью управляется ползунками редактора
        _ => PresetInjectSpec {
            cone_deg: clamp_f(cfg.snap_deg, 0.0, 15.0),
            axis_max_pull: clamp_f(cfg.axis_lock_factor * 2.0, 0.0, 0.92),
            recoil_rel_lo: 5.0,
            recoil_rel_hi: 13.0,
            diag_lo: 0.26,
            diag_hi: 0.50,
            micro_grip_mult: clamp_f(1.0 - cfg.settle_damp * 0.40, 0.60, 1.00),
            micro_grip_spd: 195.0,
            v_sticky_extra: clamp_f(1.0 - cfg.straighten_gain * 0.42, 0.74, 1.00),
            chunk_px: clamp_f(cfg.chunk_px, 0.0, 20.0),
            chunk_min_spd: 95.0,
            chunk_hold_ms: clamp_i(cfg.max_hold_ms as i32, 4, 10) as i64,
            settle_ms: cfg.settle_ms.clamp(0, 35),
            settle_damp: cfg.settle_damp.clamp(0.0, 0.90),
            snap_start_spd: 68.0,
            snap_peak_spd: 255.0,
            lead_base: sharp * 1.25,
            lead_cap: clamp_f(sharp * 1.38, 0.0, 1.40),
            max_debt_px: 24.0 + sharp * 86.0,
            brake_pay: 0.86,
            use_user_gain: true,
            deadzone_px: clamp_f(cfg.deadzone_px, 0.0, 1.5),
        },
    }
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
    let spec = resolve_preset_spec(cfg);

    let (h, mut v) = if swapped_hv_screen {
        (raw_dy, raw_dx)
    } else {
        (raw_dx, raw_dy)
    };
    let ah = h.abs();
    let av = v.abs();

    if spec.cone_deg > 0.25 && spec.axis_max_pull > 0.01 && v_level_scale > 0.01 && ah > av && ah >= (0.55 * cs) {
        let deg = av.atan2(ah).to_degrees();
        if deg <= spec.cone_deg {
            let u = clamp_f(deg / spec.cone_deg, 0.0, 1.0);
            let bell = 1.0 - smoothstep_hermite(0.42, 1.0, u);
            let pull = clamp_f(bell * spec.axis_max_pull * v_level_scale, 0.0, 0.92);
            if pull > 0.001 {
                let cap = (ah * 0.40).max(5.5 * cs);
                let corr = clamp_f(v * pull, -cap, cap);
                v -= corr;
            }
        }
    }

    if swapped_hv_screen {
        (v, h)
    } else {
        (h, v)
    }
}

/// 0ms Launch Breakaway + Crisp Stepped Chunks ("куски") + Sticky Head-Lock & Magnetic Brake ("липкость"):
/// - Frame 1 of any swipe fires at 0ms with front-loaded burst (zero input lag)
/// - Active swipes pack cleanly into crisp `chunk_px` steps (capped at 6..8ms hold)
/// - Slow head-tracking drops into smooth micro-grip + vertical head-level stickiness
/// - Deceleration onto target flushes chunk + triggers 1ms hard brake anchor & settle damping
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
    let mut dec = SnapDecision::default();
    if raw_dx == 0 && raw_dy == 0 {
        return dec;
    }

    let cs = dev.coord_scale.max(0.5);
    let raw_mag = ((raw_dx * raw_dx + raw_dy * raw_dy) as f32).sqrt();
    let spec = resolve_preset_spec(cfg);

    let default_dt = clamp_f(hw_interval_ms * 1e-3_f32, 0.002, 0.017);
    let dt_sec = if sl.moved_once && sl.last_hw_move_us > 0 && sample_us > sl.last_hw_move_us {
        let delta_us = sample_us - sl.last_hw_move_us;
        if delta_us >= 500 && delta_us <= 250_000 {
            clamp_f((delta_us as f32) * 1e-6_f32, 0.002, 0.025)
        } else {
            default_dt
        }
    } else {
        default_dt
    };

    let raw_spd_s = (raw_mag / cs) / dt_sec;
    sl.total_travel_px = (sl.total_travel_px + raw_mag).min(100_000.0);

    if cfg.spike_filter {
        let short_span = (dev.max_x - dev.min_x).min(dev.max_y - dev.min_y) as f32;
        let spike_limit = (short_span / 5.5).max(165.0 * cs);
        if raw_mag > spike_limit && sl.last_speed < (raw_mag * 0.42) {
            dec.blocked_spike = true;
            return dec;
        }
    }

    sl.tap_lock_broken = true;
    sl.anchor_broken = true;
    sl.pending_hard_brake = false;
    sl.need_pause_brake = false;
    sl.noise_acc_x = 0.0;
    sl.noise_acc_y = 0.0;
    sl.inertia_vx = 0.0;
    sl.inertia_vy = 0.0;
    sl.pred_debt_x = 0.0;
    sl.pred_debt_y = 0.0;
    sl.micro_debt_x = 0.0;
    sl.micro_debt_y = 0.0;
    sl.tremor_flip_count = 0;
    sl.smooth_dir_x = 0.0;
    sl.smooth_dir_y = 0.0;

    let (stab_dx, stab_dy) = stabilize_delta_1x(sl, cfg, raw_dx as f32, raw_dy as f32, cs, dt_sec);
    if stab_dx == 0.0 && stab_dy == 0.0 {
        return dec;
    }

    let natural_landscape = (dev.max_x - dev.min_x) > (dev.max_y - dev.min_y);
    let swapped = if natural_landscape { (surface_rot & 1) == 1 } else { (surface_rot & 1) == 1 };
    let v_raw_screen = if swapped { raw_dx as f32 } else { raw_dy as f32 };
    let h_raw_screen = if swapped { raw_dy as f32 } else { raw_dx as f32 };
    let av_s = v_raw_screen.abs();
    let ah_s = h_raw_screen.abs();

    // Instant recoil release: pulling down to control spray releases vertical lock smoothly
    let diag_ratio = if ah_s > 0.1 { av_s / ah_s } else { 1.0 };
    if av_s == 0.0 || (ah_s >= (1.5 * cs) && diag_ratio <= 0.36) {
        sl.v_intent_accum *= (-dt_sec / 0.015_f32).exp();
    } else if sl.v_intent_accum == 0.0 || (v_raw_screen * sl.v_intent_accum) > 0.0 {
        sl.v_intent_accum = clamp_f(sl.v_intent_accum + v_raw_screen, -28.0 * cs, 28.0 * cs);
    } else {
        sl.v_intent_accum = v_raw_screen * 0.4;
    }

    let diag_release = smoothstep_hermite(spec.diag_lo, spec.diag_hi, diag_ratio);
    let v_intent_release = smoothstep_hermite(spec.recoil_rel_lo * cs, spec.recoil_rel_hi * cs, sl.v_intent_accum.abs()).max(diag_release);
    let v_level_scale = 1.0 - v_intent_release;

    let ddx = (sl.real_x - sl.down_x) as f32;
    let ddy = (sl.real_y - sl.down_y) as f32;
    let dist_from_down = (ddx * ddx + ddy * ddy).sqrt();
    let is_tap_guard = dist_from_down < (3.0 * cs);

    let (mut t_dx, mut t_dy) = if is_tap_guard {
        (stab_dx, stab_dy)
    } else {
        shape_axis_and_deadzone(stab_dx, stab_dy, spec.deadzone_px * cs, cfg, cs, swapped, v_level_scale)
    };
    if t_dx == 0.0 && t_dy == 0.0 {
        return dec;
    }

    if spec.use_user_gain {
        let gx = clamp_f(cfg.gain * cfg.gain_x * cfg.axis_scale_x, 0.50, 1.95);
        let gy = clamp_f(cfg.gain * cfg.gain_y * cfg.axis_scale_y, 0.50, 1.95);
        if swapped {
            t_dy *= gx;
            t_dx *= gy;
        } else {
            t_dx *= gx;
            t_dy *= gy;
        }
    }

    let cur_mag = (t_dx * t_dx + t_dy * t_dy).sqrt();
    let prev_mag = (sl.last_dx * sl.last_dx + sl.last_dy * sl.last_dy).sqrt();
    let is_reversal = if sl.moved_once && cur_mag > (0.40 * cs) && prev_mag > (0.40 * cs) {
        let dot = (t_dx * sl.last_dx + t_dy * sl.last_dy) / (cur_mag * prev_mag);
        dot < -0.25
    } else {
        false
    };

    let prev_ema_spd = if sl.moved_once && sl.last_hw_move_us > 0 {
        (sl.ema_vx * sl.ema_vx + sl.ema_vy * sl.ema_vy).sqrt() / cs
    } else {
        raw_spd_s
    };

    let cur_vx = t_dx / dt_sec;
    let cur_vy = t_dy / dt_sec;
    let va = exp_alpha(dt_sec, 0.008);
    let cand_ema_vx = if !sl.moved_once || sl.last_hw_move_us == 0 || is_reversal {
        cur_vx
    } else {
        sl.ema_vx + va * (cur_vx - sl.ema_vx)
    };
    let cand_ema_vy = if !sl.moved_once || sl.last_hw_move_us == 0 || is_reversal {
        cur_vy
    } else {
        sl.ema_vy + va * (cur_vy - sl.ema_vy)
    };
    let cand_ema_spd = (cand_ema_vx * cand_ema_vx + cand_ema_vy * cand_ema_vy).sqrt() / cs;

    let is_braking = sl.moved_once
        && !is_reversal
        && prev_ema_spd >= 180.0
        && raw_spd_s < (prev_ema_spd * 0.60)
        && cand_ema_spd < (prev_ema_spd * 0.88);

    if !sl.moved_once || sl.last_hw_move_us == 0 || is_reversal || is_braking {
        sl.ema_vx = cur_vx;
        sl.ema_vy = cur_vy;
    } else {
        sl.ema_vx = cand_ema_vx;
        sl.ema_vy = cand_ema_vy;
    }

    let ema_spd = (sl.ema_vx * sl.ema_vx + sl.ema_vy * sl.ema_vy).sqrt() / cs;
    let vel_s = raw_spd_s * 0.70 + ema_spd * 0.30;

    // 1. ЛИПКОСТЬ (Micro-Aim Sticky Grip + Head-Level Vertical Glue)
    if !is_tap_guard && spec.micro_grip_mult < 0.995 && vel_s < spec.micro_grip_spd {
        let u = smoothstep_hermite(38.0, spec.micro_grip_spd, vel_s);
        let mg = spec.micro_grip_mult + (1.0 - spec.micro_grip_mult) * u;
        let vg = if v_level_scale > 0.25 {
            mg * (spec.v_sticky_extra + (1.0 - spec.v_sticky_extra) * u)
        } else {
            mg
        };
        if swapped {
            t_dy *= mg;
            t_dx *= vg;
        } else {
            t_dx *= mg;
            t_dy *= vg;
        }
    }

    // 2. Post-Flick Settle Damping (kills micro-overshoot right after stopping on head)
    if sl.settle_until_ms > now_ms {
        if vel_s >= 260.0 || is_reversal {
            // Instant release if player starts a new fast flick
            sl.settle_until_ms = 0;
            sl.brake_until_ms = 0;
        } else if spec.settle_damp > 0.01 && cur_mag < (4.0 * cs) {
            let total = (sl.settle_until_ms - sl.settle_start_ms).max(1) as f32;
            let rem = clamp_f((sl.settle_until_ms - now_ms) as f32 / total, 0.0, 1.0);
            let damp = clamp_f(1.0 - spec.settle_damp * 0.62 * rem, 0.34, 1.0);
            t_dx *= damp;
            t_dy *= damp;
        }
    }

    // 3. Split-Second Front-Load Burst (0ms delay!) + Hard Magnetic Brake on Target
    let mut fired_jerk = false;
    if is_reversal || is_tap_guard {
        sl.lead_debt_x = 0.0;
        sl.lead_debt_y = 0.0;
        sl.boost_ema = 0.0;
    } else if !is_braking && spec.lead_cap > 0.01 && vel_s >= spec.snap_start_spd {
        let spd_w = smoothstep_hermite(spec.snap_start_spd, spec.snap_peak_spd, vel_s);
        let target_lead = clamp_f(spec.lead_base * (0.55 + 0.45 * spd_w), 0.0, spec.lead_cap);
        sl.boost_ema = target_lead;

        let max_debt = spec.max_debt_px * cs;
        let mut cand_x = sl.lead_debt_x + t_dx * target_lead;
        let mut cand_y = sl.lead_debt_y + t_dy * target_lead;
        let cm = (cand_x * cand_x + cand_y * cand_y).sqrt();
        if cm > max_debt && cm > 1e-4 {
            let s = max_debt / cm;
            cand_x *= s;
            cand_y *= s;
        }
        let grant_x = cand_x - sl.lead_debt_x;
        let grant_y = cand_y - sl.lead_debt_y;
        sl.lead_debt_x = cand_x;
        sl.lead_debt_y = cand_y;
        t_dx += grant_x;
        t_dy += grant_y;
        if (grant_x * grant_x + grant_y * grant_y).sqrt() >= (1.5 * cs) {
            fired_jerk = true;
        }
    } else {
        sl.boost_ema = 0.0;
        let pay_cap = if is_braking { spec.brake_pay } else { 0.45 };
        if sl.lead_debt_x.abs() > 0.04 && (t_dx * sl.lead_debt_x) > 0.0 {
            let pay = sl.lead_debt_x.abs().min(t_dx.abs() * pay_cap).copysign(sl.lead_debt_x);
            t_dx -= pay;
            sl.lead_debt_x -= pay;
        } else {
            sl.lead_debt_x *= (-dt_sec / 0.012_f32).exp();
        }
        if sl.lead_debt_y.abs() > 0.04 && (t_dy * sl.lead_debt_y) > 0.0 {
            let pay = sl.lead_debt_y.abs().min(t_dy.abs() * pay_cap).copysign(sl.lead_debt_y);
            t_dy -= pay;
            sl.lead_debt_y -= pay;
        } else {
            sl.lead_debt_y *= (-dt_sec / 0.012_f32).exp();
        }
    }

    let (h_dx, h_dy) = apply_organic_envelope(sl, raw_dx as f32, raw_dy as f32, t_dx, t_dy, now_ms, cs);
    t_dx = h_dx;
    t_dy = h_dy;
    breathe_contact_aux(sl, dev, now_ms);

    sl.last_hw_move_ms = now_ms;
    sl.last_hw_move_us = sample_us;

    if is_reversal {
        if (t_dx * sl.accum_x) < 0.0 { sl.accum_x = 0.0; }
        if (t_dy * sl.accum_y) < 0.0 { sl.accum_y = 0.0; }
    }

    sl.accum_x += t_dx;
    sl.accum_y += t_dy;

    // 4. КУСКИ (Crisp Adaptive Chunking):
    // - 0ms instant emit on frame 1, reversal, braking, or slow micro-aim
    // - Stepped crisp chunks (`chunk_px`) on active swipes with tight 6..8ms hold ceiling
    let chunk_target_px = if spec.chunk_px >= 2.0 {
        spec.chunk_px * cs
    } else if cfg.crisp_chunk_mode && razor_chunk_px >= (2.0 * cs) {
        razor_chunk_px.min(18.0 * cs)
    } else {
        0.0
    };

    let acc_mag = (sl.accum_x * sl.accum_x + sl.accum_y * sl.accum_y).sqrt();
    let held_ms = if sl.last_emit_ms > 0 { now_ms - sl.last_emit_ms } else { 999 };
    let immediate_bypass = !sl.moved_once
        || is_reversal
        || is_braking
        || is_tap_guard
        || chunk_target_px < (2.0 * cs)
        || vel_s < spec.chunk_min_spd;

    if !immediate_bypass && acc_mag < chunk_target_px && held_ms < spec.chunk_hold_ms {
        sl.prev_speed = sl.last_speed;
        sl.last_speed = raw_mag;
        sl.last_spd_s = raw_spd_s;
        sl.last_dx = t_dx;
        sl.last_dy = t_dy;
        return dec;
    }

    let sx = sl.accum_x.round() as i32;
    let sy = sl.accum_y.round() as i32;
    if sx == 0 && sy == 0 {
        return dec;
    }

    sl.accum_x -= sx as f32;
    sl.accum_y -= sy as f32;

    let nx = clamp_i(sl.virt_x + sx, dev.min_x + 1, dev.max_x - 1);
    let ny = clamp_i(sl.virt_y + sy, dev.min_y + 1, dev.max_y - 1);

    if nx != sl.virt_x || ny != sl.virt_y {
        sl.moved_once = true;
        sl.prev_speed = sl.last_speed;
        sl.last_speed = raw_mag;
        sl.last_spd_s = raw_spd_s;
        sl.last_dx = t_dx;
        sl.last_dy = t_dy;
        sl.last_emit_ms = now_ms;

        dec.should_emit = true;
        dec.step_x = nx - sl.virt_x;
        dec.step_y = ny - sl.virt_y;
        dec.fired_jerk = fired_jerk;
        dec.sub_chunks = 1;
        dec.arm_hard_brake = is_braking && cfg.hard_brake;
        dec.arm_rebound_clamp = is_braking && spec.settle_ms > 0;
        if dec.arm_rebound_clamp {
            sl.settle_start_ms = now_ms;
            sl.settle_until_ms = now_ms + spec.settle_ms;
            sl.brake_until_ms = now_ms + spec.settle_ms;
        }
    }

    dec
}

#[inline]
pub fn settle_exact_remainder(
    sl: &mut SlotState,
    dev: &TouchDevice,
    strict_1x: bool,
    now_ms: i64,
) -> Option<(i32, i32)> {
    let _ = strict_1x;
    let cs = dev.coord_scale.max(0.5);
    let _ = drain_kalman_residual(sl);
    // Flush full buffered chunk remainder on finger lift (up to 20px) so zero pixels are lost!
    let rem_x = clamp_f(sl.accum_x, -20.0 * cs, 20.0 * cs);
    let rem_y = clamp_f(sl.accum_y, -20.0 * cs, 20.0 * cs);
    let recently_moving = sl.last_hw_move_ms > 0 && (now_ms - sl.last_hw_move_ms) <= 35;

    sl.accum_x = 0.0;
    sl.accum_y = 0.0;
    sl.lead_debt_x = 0.0;
    sl.lead_debt_y = 0.0;
    sl.pred_debt_x = 0.0;
    sl.pred_debt_y = 0.0;
    sl.micro_debt_x = 0.0;
    sl.micro_debt_y = 0.0;
    sl.noise_acc_x = 0.0;
    sl.noise_acc_y = 0.0;

    if !recently_moving {
        return None;
    }
    if rem_x.abs() < 0.5 && rem_y.abs() < 0.5 {
        return None;
    }
    let nx = clamp_i(sl.virt_x + rem_x.round() as i32, dev.min_x + 1, dev.max_x - 1);
    let ny = clamp_i(sl.virt_y + rem_y.round() as i32, dev.min_y + 1, dev.max_y - 1);
    if nx != sl.virt_x || ny != sl.virt_y {
        Some((nx, ny))
    } else {
        None
    }
}
