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
    v_rel_lo: f32,
    v_rel_hi: f32,
    diag_lo: f32,
    diag_hi: f32,
    micro_grip_mult: f32,
    tele_start_spd: f32,
    min_chunk_px: f32,
    max_chunk_px: f32,
    max_hold_ms: i64,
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
        0.60
    };

    match cfg.preset_id {
        // 1: БРИТВА • ТЕЛЕПОРТ — самый чёткий 1:1 телепорт-рывок (12-13мс / 24-46px)
        1 => PresetInjectSpec {
            cone_deg: 8.5,
            axis_max_pull: 0.58,
            v_rel_lo: 3.8,
            v_rel_hi: 10.0,
            diag_lo: 0.20,
            diag_hi: 0.42,
            micro_grip_mult: 1.00,
            tele_start_spd: 135.0,
            min_chunk_px: 20.0 + sharp * 6.0,
            max_chunk_px: 38.0 + sharp * 10.0,
            max_hold_ms: 13,
            lead_base: 0.30 + sharp * 0.10,
            lead_cap: 0.42,
            max_debt_px: 16.0 + sharp * 6.0,
            brake_pay: 0.52,
            use_user_gain: false,
            deadzone_px: 0.0,
        },
        // 3: ЛИПКИЙ ХЕДШОТ — ровная голова + липкий микроаим + 10мс флик-телепорт
        3 => PresetInjectSpec {
            cone_deg: 11.5,
            axis_max_pull: 0.76,
            v_rel_lo: 5.5,
            v_rel_hi: 14.0,
            diag_lo: 0.24,
            diag_hi: 0.48,
            micro_grip_mult: 0.82,
            tele_start_spd: 180.0,
            min_chunk_px: 16.0,
            max_chunk_px: 36.0,
            max_hold_ms: 10,
            lead_base: 0.22,
            lead_cap: 0.30,
            max_debt_px: 12.0,
            brake_pay: 0.58,
            use_user_gain: false,
            deadzone_px: 0.0,
        },
        // 4: КИБЕРСПОРТ • ROG — ультрабыстрый 8мс снэп 1:1, минимум вмешательства
        4 => PresetInjectSpec {
            cone_deg: 5.5,
            axis_max_pull: 0.36,
            v_rel_lo: 2.5,
            v_rel_hi: 7.0,
            diag_lo: 0.15,
            diag_hi: 0.32,
            micro_grip_mult: 1.00,
            tele_start_spd: 190.0,
            min_chunk_px: 14.0,
            max_chunk_px: 28.0,
            max_hold_ms: 8,
            lead_base: 0.16,
            lead_cap: 0.24,
            max_debt_px: 9.0,
            brake_pay: 0.40,
            use_user_gain: false,
            deadzone_px: 0.0,
        },
        // 5: АВТОПОДБОР — ощутим уже на 100% (11мс / 20-38px) и усиливается к 200%
        5 => PresetInjectSpec {
            cone_deg: 5.5 + sharp * 4.5,
            axis_max_pull: 0.38 + sharp * 0.30,
            v_rel_lo: 3.0 + sharp * 2.0,
            v_rel_hi: 8.0 + sharp * 4.0,
            diag_lo: 0.18 + sharp * 0.05,
            diag_hi: 0.38 + sharp * 0.08,
            micro_grip_mult: 1.00 - sharp * 0.04,
            tele_start_spd: 170.0 - sharp * 40.0,
            min_chunk_px: 13.0 + sharp * 12.0,
            max_chunk_px: 24.0 + sharp * 22.0,
            max_hold_ms: (8.0 + sharp * 5.0).round() as i64,
            lead_base: 0.14 + sharp * 0.24,
            lead_cap: 0.18 + sharp * 0.24,
            max_debt_px: 8.0 + sharp * 14.0,
            brake_pay: 0.38 + sharp * 0.18,
            use_user_gain: false,
            deadzone_px: 0.0,
        },
        // 6 (и остальные): СВОЙ КОНФИГ — полностью управляется ползунками редактора
        _ => {
            let cpx = clamp_f(cfg.chunk_px, 0.0, 20.0);
            let hold = if cpx >= 2.0 { (7.0 + (cpx / 20.0) * 6.0).round() as i64 } else { 0 };
            PresetInjectSpec {
                cone_deg: clamp_f(cfg.snap_deg, 0.0, 12.0),
                axis_max_pull: clamp_f(cfg.axis_lock_factor * 1.4, 0.0, 0.72),
                v_rel_lo: 3.5,
                v_rel_hi: 10.0,
                diag_lo: 0.18,
                diag_hi: 0.40,
                micro_grip_mult: 1.00,
                tele_start_spd: 155.0,
                min_chunk_px: (cpx * 1.4).max(10.0),
                max_chunk_px: (cpx * 2.4).max(18.0),
                max_hold_ms: hold,
                lead_base: sharp * 0.34,
                lead_cap: clamp_f(sharp * 0.42, 0.0, 0.44),
                max_debt_px: 6.0 + sharp * 16.0,
                brake_pay: 0.46,
                use_user_gain: true,
                deadzone_px: clamp_f(cfg.deadzone_px, 0.0, 1.5),
            }
        }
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

    if spec.cone_deg > 0.25 && spec.axis_max_pull > 0.01 && v_level_scale > 0.01 && ah > av && ah >= (0.8 * cs) {
        let deg = av.atan2(ah).to_degrees();
        if deg <= spec.cone_deg {
            let u = clamp_f(deg / spec.cone_deg, 0.0, 1.0);
            let bell = 1.0 - smoothstep_hermite(0.12, 1.0, u);
            let pull = clamp_f(bell * spec.axis_max_pull * v_level_scale, 0.0, 0.78);
            if pull > 0.001 {
                let cap = (ah * 0.24).max(2.4 * cs);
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
    let spec = resolve_preset_spec(cfg);

    // 1) True kernel-timestamp dt (immune to 60..250Hz differences)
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

    // 2) Hardware spike guard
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
    sl.brake_until_ms = 0;
    sl.settle_until_ms = 0;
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

    // 3) Sub-pixel buzz guard (0ms lag)
    let (stab_dx, stab_dy) = stabilize_delta_1x(sl, cfg, raw_dx as f32, raw_dy as f32, cs, dt_sec);
    if stab_dx == 0.0 && stab_dy == 0.0 {
        return dec;
    }

    // 4) Per-preset horizontal head-level alignment
    let swapped = (surface_rot & 1) == 1;
    let v_raw_screen = if swapped { raw_dx as f32 } else { raw_dy as f32 };
    let h_raw_screen = if swapped { raw_dy as f32 } else { raw_dx as f32 };

    if v_raw_screen == 0.0 {
        sl.v_intent_accum *= (-dt_sec / 0.022_f32).exp();
    } else if sl.v_intent_accum == 0.0 || (v_raw_screen * sl.v_intent_accum) > 0.0 {
        sl.v_intent_accum = clamp_f(sl.v_intent_accum + v_raw_screen, -24.0 * cs, 24.0 * cs);
    } else {
        sl.v_intent_accum = v_raw_screen * 0.5;
    }

    let diag_ratio = if h_raw_screen.abs() > 0.1 {
        v_raw_screen.abs() / h_raw_screen.abs()
    } else {
        1.0
    };
    let diag_release = smoothstep_hermite(spec.diag_lo, spec.diag_hi, diag_ratio);
    let v_intent_release = smoothstep_hermite(spec.v_rel_lo * cs, spec.v_rel_hi * cs, sl.v_intent_accum.abs()).max(diag_release);
    let v_level_scale = 1.0 - v_intent_release;

    let ddx = (sl.real_x - sl.down_x) as f32;
    let ddy = (sl.real_y - sl.down_y) as f32;
    let dist_from_down = (ddx * ddx + ddy * ddy).sqrt();
    let is_tap_guard = dist_from_down < (2.5 * cs);

    let (mut t_dx, mut t_dy) = if is_tap_guard {
        (stab_dx, stab_dy)
    } else {
        shape_axis_and_deadzone(stab_dx, stab_dy, spec.deadzone_px * cs, cfg, cs, swapped, v_level_scale)
    };
    if t_dx == 0.0 && t_dy == 0.0 {
        return dec;
    }

    // Apply user gain sliders only on Custom Config (preset 6); presets 1/3/4/5 keep strict 1:1 distance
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

    // 5) Reversal & braking detection
    let cur_mag = (t_dx * t_dx + t_dy * t_dy).sqrt();
    let prev_mag = (sl.last_dx * sl.last_dx + sl.last_dy * sl.last_dy).sqrt();
    let is_reversal = if sl.moved_once && cur_mag > (0.35 * cs) && prev_mag > (0.35 * cs) {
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
    let is_braking = sl.moved_once
        && !is_reversal
        && prev_ema_spd >= 240.0
        && raw_spd_s < (prev_ema_spd * 0.70);

    let cur_vx = t_dx / dt_sec;
    let cur_vy = t_dy / dt_sec;
    if !sl.moved_once || sl.last_hw_move_us == 0 || is_reversal || is_braking {
        sl.ema_vx = cur_vx;
        sl.ema_vy = cur_vy;
    } else {
        let va = exp_alpha(dt_sec, 0.008);
        sl.ema_vx += va * (cur_vx - sl.ema_vx);
        sl.ema_vy += va * (cur_vy - sl.ema_vy);
    }

    let ema_spd = (sl.ema_vx * sl.ema_vx + sl.ema_vy * sl.ema_vy).sqrt() / cs;
    let vel_s = raw_spd_s * 0.65 + ema_spd * 0.35;

    // Sticky micro-grip on Sticky Headshot (preset 3) / subtle on high Adaptation
    if !is_tap_guard && spec.micro_grip_mult < 0.995 && vel_s < 220.0 {
        let u = smoothstep_hermite(90.0, 220.0, vel_s);
        let mg = spec.micro_grip_mult + (1.0 - spec.micro_grip_mult) * u;
        t_dx *= mg;
        t_dy *= mg;
    }

    // 6) Zero-Sum Front-Load Launch + Magnetic Head-Stop Brake (keeps strict 1:1 total travel)
    if is_reversal {
        sl.lead_debt_x = 0.0;
        sl.lead_debt_y = 0.0;
        sl.boost_ema = 0.0;
    } else if !is_tap_guard && !is_braking && spec.lead_cap > 0.01 && vel_s >= spec.tele_start_spd {
        let spd_w = smoothstep_hermite(spec.tele_start_spd, 620.0, vel_s);
        let target_lead = clamp_f(spec.lead_base * spd_w, 0.0, spec.lead_cap);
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
    } else {
        sl.boost_ema = 0.0;
        let pay_cap = if is_braking { spec.brake_pay } else { 0.25 };
        if sl.lead_debt_x.abs() > 0.04 && (t_dx * sl.lead_debt_x) > 0.0 {
            let pay = sl.lead_debt_x.abs().min(t_dx.abs() * pay_cap).copysign(sl.lead_debt_x);
            t_dx -= pay;
            sl.lead_debt_x -= pay;
        } else {
            sl.lead_debt_x *= (-dt_sec / 0.016_f32).exp();
        }
        if sl.lead_debt_y.abs() > 0.04 && (t_dy * sl.lead_debt_y) > 0.0 {
            let pay = sl.lead_debt_y.abs().min(t_dy.abs() * pay_cap).copysign(sl.lead_debt_y);
            t_dy -= pay;
            sl.lead_debt_y -= pay;
        } else {
            sl.lead_debt_y *= (-dt_sec / 0.016_f32).exp();
        }
    }

    let (h_dx, h_dy) = apply_organic_envelope(sl, raw_dx as f32, raw_dy as f32, t_dx, t_dy, now_ms, cs);
    t_dx = h_dx;
    t_dy = h_dy;
    breathe_contact_aux(sl, dev, now_ms);

    // Track start timestamp of buffered micro-teleport packet
    let had_buffered = sl.accum_x.abs() >= 0.5 || sl.accum_y.abs() >= 0.5;
    if !had_buffered && !is_tap_guard && spec.max_hold_ms > 0 && vel_s >= spec.tele_start_spd {
        sl.last_emit_ms = now_ms;
    }

    sl.moved_once = true;
    sl.prev_speed = sl.last_speed;
    sl.last_speed = raw_mag;
    sl.last_spd_s = raw_spd_s;
    sl.last_dx = t_dx;
    sl.last_dy = t_dy;
    sl.last_hw_move_ms = now_ms;
    sl.last_hw_move_us = sample_us;

    sl.accum_x += t_dx;
    sl.accum_y += t_dy;
    let acc_dist = (sl.accum_x * sl.accum_x + sl.accum_y * sl.accum_y).sqrt();

    // 7) Sweet-Spot 8-13ms Micro-Packet Teleport Gate (2-3 frames at 250Hz -> crisp snap, zero choppiness!)
    let spd_t = smoothstep_hermite(spec.tele_start_spd, 1400.0, vel_s);
    let tele_chunk_px = (spec.min_chunk_px + (spec.max_chunk_px - spec.min_chunk_px) * spd_t) * cs;
    let held_ms = now_ms - sl.last_emit_ms;

    let is_micro_aim = vel_s < spec.tele_start_spd;
    let no_hold = spec.max_hold_ms <= 0;
    let hit_tele_chunk = acc_dist >= tele_chunk_px;
    let hit_hold_limit = held_ms >= spec.max_hold_ms && acc_dist >= (0.50 * cs);

    let should_flush = no_hold
        || is_tap_guard
        || is_micro_aim
        || is_reversal
        || is_braking
        || hit_tele_chunk
        || hit_hold_limit;

    if !should_flush {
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
        sl.last_emit_ms = now_ms;
        dec.should_emit = true;
        dec.step_x = nx - sl.virt_x;
        dec.step_y = ny - sl.virt_y;
        dec.fired_jerk = !is_tap_guard && !is_micro_aim && (hit_tele_chunk || acc_dist >= (spec.min_chunk_px * 0.75 * cs));
        dec.sub_chunks = 1;
        dec.arm_hard_brake = false;
        dec.arm_rebound_clamp = false;
    }

    dec
}

/// Flush 100% of any buffered 1:1 micro-teleport chunk cleanly on finger lift.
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
    let max_rem = 120.0 * cs;
    let rem_x = clamp_f(sl.accum_x, -max_rem, max_rem);
    let rem_y = clamp_f(sl.accum_y, -max_rem, max_rem);
    let recently_moving = sl.last_hw_move_ms > 0 && (now_ms - sl.last_hw_move_ms) <= 45;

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
