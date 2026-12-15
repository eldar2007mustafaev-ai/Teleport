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

/// Gentle head-level horizontal stabilizer:
/// Softly calms minor vertical hand wobble during horizontal strafe/tracking
/// without creating robotic rails or blocking spray/recoil control.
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

    let (h, mut v) = if swapped_hv_screen {
        (raw_dy, raw_dx)
    } else {
        (raw_dx, raw_dy)
    };
    let ah = h.abs();
    let av = v.abs();

    let enabled = cfg.axis_lock_factor > 0.001 || cfg.snap_deg > 0.25;
    if enabled && v_level_scale > 0.01 && ah > av && ah >= (1.25 * cs) {
        let cone_deg = if cfg.snap_deg > 0.25 {
            clamp_f(cfg.snap_deg, 2.5, 8.0)
        } else {
            6.5
        };
        let deg = av.atan2(ah).to_degrees();
        if deg <= cone_deg {
            let u = clamp_f(deg / cone_deg, 0.0, 1.0);
            let bell = 1.0 - smoothstep_hermite(0.10, 1.0, u);
            let base_str = clamp_f(cfg.axis_lock_factor.max(0.32), 0.0, 0.52);
            let pull = clamp_f(bell * base_str * v_level_scale, 0.0, 0.42);
            if pull > 0.001 {
                let cap = (cfg.snap_cap_px.min(1.6) * cs).max(0.35 * cs);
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

    // 1) True kernel-timestamp dt (immune to 60/90/120/240Hz differences)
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

    // 2) Digitizer teleport-spike protection
    if cfg.spike_filter {
        let short_span = (dev.max_x - dev.min_x).min(dev.max_y - dev.min_y) as f32;
        let spike_limit = (short_span / 5.5).max(165.0 * cs);
        if raw_mag > spike_limit && sl.last_speed < (raw_mag * 0.42) {
            dec.blocked_spike = true;
            return dec;
        }
    }

    // Zero artificial start-lock or post-flick input lockout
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
    sl.lead_debt_x = 0.0;
    sl.lead_debt_y = 0.0;
    sl.pred_debt_x = 0.0;
    sl.pred_debt_y = 0.0;
    sl.micro_debt_x = 0.0;
    sl.micro_debt_y = 0.0;
    sl.tremor_flip_count = 0;
    sl.smooth_dir_x = 0.0;
    sl.smooth_dir_y = 0.0;

    // 3) Zero-lag micro-jitter polish
    let (stab_dx, stab_dy) = stabilize_delta_1x(sl, cfg, raw_dx as f32, raw_dy as f32, cs, dt_sec);
    if stab_dx == 0.0 && stab_dy == 0.0 {
        return dec;
    }

    // 4) Vertical-intent aware horizontal head-line stability
    let swapped = (surface_rot & 1) == 1;
    let v_raw_screen = if swapped { raw_dx as f32 } else { raw_dy as f32 };
    let h_raw_screen = if swapped { raw_dy as f32 } else { raw_dx as f32 };

    if v_raw_screen == 0.0 {
        sl.v_intent_accum *= (-dt_sec / 0.030_f32).exp();
    } else if sl.v_intent_accum == 0.0 || (v_raw_screen * sl.v_intent_accum) > 0.0 {
        sl.v_intent_accum = clamp_f(sl.v_intent_accum + v_raw_screen, -16.0 * cs, 16.0 * cs);
    } else {
        sl.v_intent_accum = v_raw_screen;
    }

    let diag_ratio = if h_raw_screen.abs() > 0.1 {
        v_raw_screen.abs() / h_raw_screen.abs()
    } else {
        1.0
    };
    let diag_release = smoothstep_hermite(0.14, 0.28, diag_ratio);
    let v_intent_release = smoothstep_hermite(1.6 * cs, 4.2 * cs, sl.v_intent_accum.abs()).max(diag_release);
    let v_level_scale = 1.0 - v_intent_release;

    // Keep tiny ADC noise floor only (never swallows real 1px micro-aim)
    let min_dz = (cfg.deadzone_px.min(0.18)) * cs;
    let (mut t_dx, mut t_dy) = shape_axis_and_deadzone(
        stab_dx,
        stab_dy,
        min_dz,
        cfg,
        cs,
        swapped,
        v_level_scale,
    );
    if t_dx == 0.0 && t_dy == 0.0 {
        return dec;
    }

    // 5) Reversal & instant braking detection
    let cur_mag = (t_dx * t_dx + t_dy * t_dy).sqrt();
    let prev_mag = (sl.last_dx * sl.last_dx + sl.last_dy * sl.last_dy).sqrt();
    let is_reversal = if sl.moved_once && cur_mag > (0.45 * cs) && prev_mag > (0.45 * cs) {
        let dot = (t_dx * sl.last_dx + t_dy * sl.last_dy) / (cur_mag * prev_mag);
        dot < -0.35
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
        && prev_ema_spd >= 420.0
        && raw_spd_s < (prev_ema_spd * 0.68);

    let cur_vx = t_dx / dt_sec;
    let cur_vy = t_dy / dt_sec;
    if !sl.moved_once || sl.last_hw_move_us == 0 || is_reversal || is_braking {
        sl.ema_vx = cur_vx;
        sl.ema_vy = cur_vy;
    } else {
        let va = exp_alpha(dt_sec, 0.006);
        sl.ema_vx += va * (cur_vx - sl.ema_vx);
        sl.ema_vy += va * (cur_vy - sl.ema_vy);
    }

    let ema_spd = (sl.ema_vx * sl.ema_vx + sl.ema_vy * sl.ema_vy).sqrt() / cs;
    let vel_s = raw_spd_s * 0.65 + ema_spd * 0.35;

    // 6) Three-Zone Sticky-Head + Crisp-Flick Velocity Curve (0ms lag, isotropic X/Y)
    let sharp_norm = if cfg.phase_lead_jerk {
        clamp_f(cfg.phase_lead_gain / 2.0, 0.0, 1.0)
    } else {
        0.35
    };

    // Slow micro-aim: heavy & sticky on head (0.78..0.84)
    let sticky_mult = 0.84 - sharp_norm * 0.06;
    // Fast flick: crisp & capped (1.08..1.26)
    let flick_mult = 1.08 + sharp_norm * 0.18;

    let mut fired_jerk = false;
    let target_mult = if is_braking || is_reversal || vel_s <= 240.0 {
        sticky_mult
    } else if vel_s <= 780.0 {
        let t = smoothstep_hermite(240.0, 780.0, vel_s);
        sticky_mult + (1.00 - sticky_mult) * t
    } else {
        let t = smoothstep_hermite(780.0, 2200.0, vel_s);
        if t >= 0.35 {
            fired_jerk = true;
        }
        1.00 + (flick_mult - 1.00) * t
    };

    // Fast upward slew (5ms) prevents frame-1 jump; instant downward drop locks onto head immediately!
    if !sl.moved_once || sl.last_hw_move_us == 0 || sl.boost_ema < 0.50 || target_mult <= sl.boost_ema {
        sl.boost_ema = target_mult;
    } else {
        let ba = exp_alpha(dt_sec, 0.005);
        sl.boost_ema += ba * (target_mult - sl.boost_ema);
    }
    let vel_mult = clamp_f(sl.boost_ema, 0.72, 1.32);

    // Apply user gain sliders (rotation-aware) * velocity curve
    let gx = clamp_f(cfg.gain * cfg.gain_x * cfg.axis_scale_x, 0.50, 1.95) * vel_mult;
    let gy = clamp_f(cfg.gain * cfg.gain_y * cfg.axis_scale_y, 0.50, 1.95) * vel_mult;
    if swapped {
        t_dy *= gx;
        t_dx *= gy;
    } else {
        t_dx *= gx;
        t_dy *= gy;
    }

    // 7) Organic kinematic safety envelope & contact breathing
    let (h_dx, h_dy) = apply_organic_envelope(sl, raw_dx as f32, raw_dy as f32, t_dx, t_dy, now_ms, cs);
    t_dx = h_dx;
    t_dy = h_dy;
    breathe_contact_aux(sl, dev, now_ms);

    sl.last_hw_move_ms = now_ms;
    sl.last_hw_move_us = sample_us;

    // 8) Monotonic sub-pixel accumulator (zero drift, zero backwards oscillation)
    if is_reversal {
        if (t_dx * sl.accum_x) < 0.0 {
            sl.accum_x = 0.0;
        }
        if (t_dy * sl.accum_y) < 0.0 {
            sl.accum_y = 0.0;
        }
    }

    sl.accum_x += t_dx;
    sl.accum_y += t_dy;

    let mut sx = sl.accum_x.round() as i32;
    let mut sy = sl.accum_y.round() as i32;
    if t_dx != 0.0 && ((sx as f32) * t_dx) < 0.0 {
        sx = 0;
    }
    if t_dy != 0.0 && ((sy as f32) * t_dy) < 0.0 {
        sy = 0;
    }

    // Instant first-frame sub-pixel ignition for ultra-responsive micro-aim
    if !sl.moved_once && sx == 0 && sy == 0 {
        if sl.accum_x.abs() >= sl.accum_y.abs() && t_dx != 0.0 && sl.accum_x.abs() >= 0.35 {
            sx = if t_dx > 0.0 { 1 } else { -1 };
        } else if t_dy != 0.0 && sl.accum_y.abs() >= 0.35 {
            sy = if t_dy > 0.0 { 1 } else { -1 };
        }
    }

    sl.accum_x -= sx as f32;
    sl.accum_y -= sy as f32;

    // Angle-preserving 2.5% soft-edge cushion near screen bezel
    let span_x = (dev.max_x - dev.min_x).max(1) as f32;
    let span_y = (dev.max_y - dev.min_y).max(1) as f32;
    let pad_x = (span_x * 0.025).max(12.0 * cs);
    let pad_y = (span_y * 0.025).max(12.0 * cs);
    let mut edge_ratio = 1.0_f32;
    if sx > 0 {
        let rem_v = ((dev.max_x - 1) - sl.virt_x).max(0) as f32;
        let rem_r = ((dev.max_x - 1) - sl.real_x).max(1) as f32;
        if rem_v < pad_x && rem_v < rem_r {
            edge_ratio = edge_ratio.min(clamp_f(rem_v / rem_r, 0.55, 1.0));
        }
    } else if sx < 0 {
        let rem_v = (sl.virt_x - (dev.min_x + 1)).max(0) as f32;
        let rem_r = (sl.real_x - (dev.min_x + 1)).max(1) as f32;
        if rem_v < pad_x && rem_v < rem_r {
            edge_ratio = edge_ratio.min(clamp_f(rem_v / rem_r, 0.55, 1.0));
        }
    }
    if sy > 0 {
        let rem_v = ((dev.max_y - 1) - sl.virt_y).max(0) as f32;
        let rem_r = ((dev.max_y - 1) - sl.real_y).max(1) as f32;
        if rem_v < pad_y && rem_v < rem_r {
            edge_ratio = edge_ratio.min(clamp_f(rem_v / rem_r, 0.55, 1.0));
        }
    } else if sy < 0 {
        let rem_v = (sl.virt_y - (dev.min_y + 1)).max(0) as f32;
        let rem_r = (sl.real_y - (dev.min_y + 1)).max(1) as f32;
        if rem_v < pad_y && rem_v < rem_r {
            edge_ratio = edge_ratio.min(clamp_f(rem_v / rem_r, 0.55, 1.0));
        }
    }
    if edge_ratio < 0.999 {
        if sx != 0 {
            let sxf = ((sx as f32) * edge_ratio).round();
            sx = if sx > 0 { sxf.max(1.0) as i32 } else { sxf.min(-1.0) as i32 };
        }
        if sy != 0 {
            let syf = ((sy as f32) * edge_ratio).round();
            sy = if sy > 0 { syf.max(1.0) as i32 } else { syf.min(-1.0) as i32 };
        }
    }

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
        dec.arm_hard_brake = false;
        dec.arm_rebound_clamp = false;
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
    let rem_x = clamp_f(sl.accum_x, -1.0 * cs, 1.0 * cs);
    let rem_y = clamp_f(sl.accum_y, -1.0 * cs, 1.0 * cs);
    let recently_moving = sl.last_hw_move_ms > 0 && (now_ms - sl.last_hw_move_ms) <= 20;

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
    if rem_x.abs() < (0.65 * cs) && rem_y.abs() < (0.65 * cs) {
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
