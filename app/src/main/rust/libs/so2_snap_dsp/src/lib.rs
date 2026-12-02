use so2_evdev::{clamp_f, clamp_i, SlotState, TouchDevice};
use so2_ipc_cfg::RelayTuningConfig;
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
}

#[inline]
pub fn shape_axis_and_deadzone(
    raw_dx: f32,
    raw_dy: f32,
    effective_dz: f32,
    cfg: &RelayTuningConfig,
    cs: f32,
) -> (f32, f32) {
    let mag = (raw_dx * raw_dx + raw_dy * raw_dy).sqrt();
    if mag < effective_dz {
        return (0.0, 0.0);
    }

    let mut dx = raw_dx;
    let mut dy = raw_dy;
    let ax = dx.abs();
    let ay = dy.abs();

    if cfg.axis_lock_factor > 0.001 {
        let cone = cfg.axis_cone_ratio;
        let min_axis_px = if cfg.crisp_chunk_mode { 0.45 * cs } else { 1.00 * cs };
        if ax > ay && ax >= min_axis_px {
            let ratio = ay / ax;
            if ratio <= cone {
                let weight = if cfg.axis_release_ramp {
                    let u = clamp_f(ratio / cone, 0.0, 1.0);
                    let inv = 1.0 - u;
                    let mut w = inv * inv * (1.0 + 2.0 * u);
                    if ay >= (4.2 * cs) && ratio > cone * 0.55 {
                        w *= 0.45;
                    }
                    w
                } else {
                    1.0
                };
                dy *= 1.0 - (cfg.axis_lock_factor * weight).min(1.0);
            }
        } else if ay > ax && ay >= min_axis_px {
            let ratio = ax / ay;
            if ratio <= cone {
                let weight = if cfg.axis_release_ramp {
                    let u = clamp_f(ratio / cone, 0.0, 1.0);
                    let inv = 1.0 - u;
                    let mut w = inv * inv * (1.0 + 2.0 * u);
                    if ax >= (4.2 * cs) && ratio > cone * 0.55 {
                        w *= 0.45;
                    }
                    w
                } else {
                    1.0
                };
                let extra = if cfg.recoil_grip && dy > 0.0 { 0.14 } else { 0.0 };
                let lock = (cfg.axis_lock_factor + extra).min(1.0);
                dx *= 1.0 - (lock * weight).min(1.0);
            }
        }
    }

    (dx, dy)
}

#[inline]
fn is_in_edge_zone(sl: &SlotState, dev: &TouchDevice) -> bool {
    let span_x = (dev.max_x - dev.min_x).max(1);
    let span_y = (dev.max_y - dev.min_y).max(1);
    let mx = span_x / 10;
    let my = span_y / 10;
    sl.real_x <= (dev.min_x + mx)
        || sl.real_x >= (dev.max_x - mx)
        || sl.real_y <= (dev.min_y + my)
        || sl.real_y >= (dev.max_y - my)
}

#[inline]
pub fn process_razor_delta(
    sl: &mut SlotState,
    dev: &TouchDevice,
    cfg: &RelayTuningConfig,
    raw_dx: i32,
    raw_dy: i32,
    now_ms: i64,
    razor_chunk_px: f32,
    surface_rot: u8,
) -> SnapDecision {
    let mut dec = SnapDecision::default();
    if raw_dx == 0 && raw_dy == 0 {
        return dec;
    }

    let cs = dev.coord_scale.max(0.5);
    let raw_mag = ((raw_dx * raw_dx + raw_dy * raw_dy) as f32).sqrt();
    sl.total_travel_px = (sl.total_travel_px + raw_mag).min(100_000.0);

    // 0) Spike Filter
    if cfg.spike_filter {
        let short_span = (dev.max_x - dev.min_x).min(dev.max_y - dev.min_y) as f32;
        let spike_limit = (short_span / 5.5).max(165.0 * cs);
        if raw_mag > spike_limit && sl.last_speed < (raw_mag * 0.42) {
            dec.blocked_spike = true;
            return dec;
        }
    }

    // 1) Tap-Lock (0ms on Бритва PRO)
    if cfg.tap_lock_ms > 0 && !sl.tap_lock_broken {
        let elapsed = now_ms - sl.down_ms;
        let ddx = (sl.real_x - sl.down_x) as f32;
        let ddy = (sl.real_y - sl.down_y) as f32;
        let dist_from_down = (ddx * ddx + ddy * ddy).sqrt();
        if elapsed <= cfg.tap_lock_ms && dist_from_down < (cfg.tap_lock_px * cs) {
            return dec;
        }
        sl.tap_lock_broken = true;
    }

    // 2) Smart post-stop rebound clamp: absorbs bounce for <= 14ms only on micro-jitter,
    //    breaks IMMEDIATELY on any intentional movement (> 2.4px) so micro-aim has ZERO freeze!
    if cfg.hard_brake && now_ms < sl.brake_until_ms {
        let clamp_limit = (cfg.rebound_clamp_px.min(2.6)) * cs;
        let max_win = cfg.rebound_clamp_ms.min(18);
        if raw_mag <= clamp_limit && (now_ms - sl.last_emit_ms) <= max_win {
            return dec;
        }
        sl.brake_until_ms = 0;
    }

    // 3) Effective Deadzone
    let dt_since_hw = now_ms - sl.last_hw_move_ms;
    let base_dz = cfg.deadzone_px * cs;
    let effective_dz = if cfg.adaptive_dz {
        if sl.moved_once && dt_since_hw <= 20 && raw_mag <= (3.2 * cs) {
            if sl.slow_track_streak < 6 {
                sl.slow_track_streak += 1;
            }
        } else if dt_since_hw > 24 || raw_mag > (4.5 * cs) {
            sl.slow_track_streak = 0;
        }
        if sl.slow_track_streak >= 1 {
            let frac = (sl.slow_track_streak as f32 / 3.0).min(1.0);
            let min_dz = (base_dz * 0.20).min(0.11 * cs);
            base_dz - (base_dz - min_dz) * frac
        } else {
            base_dz
        }
    } else {
        base_dz
    };

    // 3b) Zero-lag Kalman + Median3 + Anti-Drift exact-1.00x stability library
    let (stab_dx, stab_dy) = stabilize_delta_1x(sl, cfg, raw_dx as f32, raw_dy as f32, cs);
    if stab_dx == 0.0 && stab_dy == 0.0 {
        return dec;
    }

    // 4) Micro-deadzone + Dual-Axis Magnetic Lock + Recoil Grip
    let (mut t_dx, mut t_dy) = shape_axis_and_deadzone(stab_dx, stab_dy, effective_dz, cfg, cs);
    if t_dx == 0.0 && t_dy == 0.0 {
        return dec;
    }

    // 5) Stretch X/Y Axis Compensation (strictly 1.00x locked)
    if (cfg.axis_scale_x - 1.0).abs() > 0.005 || (cfg.axis_scale_y - 1.0).abs() > 0.005 {
        let swapped = (surface_rot & 1) == 1;
        if swapped {
            t_dy *= cfg.axis_scale_x;
            t_dx *= cfg.axis_scale_y;
        } else {
            t_dx *= cfg.axis_scale_x;
            t_dy *= cfg.axis_scale_y;
        }
    }

    // Fortress Silent Degrade Trap (ONLY active if libso2.so or so2_fortress_rt detected crack/tamper!)
    if cfg.degrade_trap {
        sl.last_hw_move_ms = now_ms;
        let phase_sign = if ((now_ms / 90) & 1) == 0 { 1.0 } else { -1.0 };
        sl.accum_x += t_dx * 0.78 + t_dy * 0.14 * phase_sign;
        sl.accum_y += t_dy * 0.78 - t_dx * 0.14 * phase_sign;
        if (now_ms - sl.last_emit_ms) >= 26 && (sl.accum_x.abs() + sl.accum_y.abs()) >= (3.0 * cs) {
            let sx = sl.accum_x.round() as i32;
            let sy = sl.accum_y.round() as i32;
            sl.accum_x = 0.0;
            sl.accum_y = 0.0;
            let nx = clamp_i(sl.virt_x + sx, dev.min_x + 1, dev.max_x - 1);
            let ny = clamp_i(sl.virt_y + sy, dev.min_y + 1, dev.max_y - 1);
            if nx != sl.virt_x || ny != sl.virt_y {
                sl.last_emit_ms = now_ms;
                dec.should_emit = true;
                dec.step_x = nx - sl.virt_x;
                dec.step_y = ny - sl.virt_y;
            }
        }
        return dec;
    }

    sl.last_hw_move_ms = now_ms;
    sl.pending_hard_brake = false;

    let is_short_or_slow = raw_mag < (3.8 * cs);
    let accel = raw_mag - sl.last_speed;
    let is_reversal = (sl.last_dx != 0.0 && (t_dx * sl.last_dx) < 0.0)
        || (sl.last_dy != 0.0 && (t_dy * sl.last_dy) < 0.0);
    let is_fast_reversal = is_reversal && sl.last_speed >= (6.0 * cs);
    let is_hard_decel = sl.last_speed >= (3.6 * cs) && raw_mag <= (sl.last_speed * 0.54);

    // 6) Phase-Lead Sharp Jerk (buffed sharpness & response while preserving EXACT 1.00x travel distance!)
    let mut fired_jerk = false;
    if cfg.phase_lead_jerk && cfg.phase_lead_gain > 0.01 {
        let is_breakaway = cfg.launch_breakaway && !sl.moved_once && raw_mag >= effective_dz;
        let is_snap_accel = accel >= (1.8 * cs) && raw_mag >= (2.6 * cs) && !is_reversal;
        let is_continuous_punch = cfg.crisp_chunk_mode && !is_reversal && !is_hard_decel && raw_mag >= (3.8 * cs);
        let edge_boost = if cfg.edge_reach && is_in_edge_zone(sl, dev) { 0.18 } else { 0.0 };

        if is_breakaway || is_snap_accel || is_continuous_punch {
            let strength = if is_breakaway {
                (cfg.phase_lead_gain + edge_boost).min(1.45)
            } else if is_snap_accel {
                let norm = clamp_f(accel / (9.5 * cs), 0.45, 1.0);
                (cfg.phase_lead_gain * norm + edge_boost).min(1.40)
            } else {
                (cfg.phase_lead_gain * 0.88).min(1.18)
            };
            let lead_x = t_dx * strength;
            let lead_y = t_dy * strength;
            let max_debt = razor_chunk_px * if cfg.crisp_chunk_mode { 1.75 } else { 1.25 };

            if cfg.strict_1x_distance {
                let new_debt_x = clamp_f(sl.lead_debt_x + lead_x, -max_debt, max_debt);
                let new_debt_y = clamp_f(sl.lead_debt_y + lead_y, -max_debt, max_debt);
                let granted_x = new_debt_x - sl.lead_debt_x;
                let granted_y = new_debt_y - sl.lead_debt_y;
                sl.lead_debt_x = new_debt_x;
                sl.lead_debt_y = new_debt_y;
                t_dx += granted_x;
                t_dy += granted_y;
            } else {
                t_dx += lead_x;
                t_dy += lead_y;
            }
            fired_jerk = true;
        } else if cfg.strict_1x_distance
            && (sl.lead_debt_x.abs() > 0.05 || sl.lead_debt_y.abs() > 0.05)
            && (!cfg.crisp_chunk_mode || is_hard_decel || is_reversal || is_short_or_slow)
        {
            let payback_rate = if is_hard_decel || is_reversal { 0.92 } else { 0.38 };
            let pay_x = sl.lead_debt_x * payback_rate;
            let pay_y = sl.lead_debt_y * payback_rate;
            let clamped_pay_x = if (t_dx * pay_x) > 0.0 {
                pay_x.signum() * pay_x.abs().min(t_dx.abs() * 0.60)
            } else {
                pay_x * 0.5
            };
            let clamped_pay_y = if (t_dy * pay_y) > 0.0 {
                pay_y.signum() * pay_y.abs().min(t_dy.abs() * 0.60)
            } else {
                pay_y * 0.5
            };
            t_dx -= clamped_pay_x;
            t_dy -= clamped_pay_y;
            sl.lead_debt_x -= clamped_pay_x;
            sl.lead_debt_y -= clamped_pay_y;
        }
    }

    sl.accum_x += t_dx;
    sl.accum_y += t_dy;
    let acc_mag = sl.accum_x.abs() + sl.accum_y.abs();
    let quant_scaled = cfg.quant_px * cs;

    // v84 ZERO-LAG SLOW/SHORT MOVEMENT PATH (0ms filtering delay on slow/short drags!)
    let instant_short_emit = is_short_or_slow && acc_mag >= (0.45 * cs);
    let is_launch = cfg.launch_breakaway && !sl.moved_once && acc_mag >= (0.11 * cs);
    let hit_razor_chunk = acc_mag >= razor_chunk_px;
    let hit_jerk_burst = if cfg.crisp_chunk_mode {
        fired_jerk && acc_mag >= (razor_chunk_px * 0.65).max(quant_scaled)
    } else {
        fired_jerk && acc_mag >= (razor_chunk_px * 0.38).max(4.0 * cs)
    };
    let max_hold_flush = (now_ms - sl.last_emit_ms) >= cfg.max_hold_ms && acc_mag >= (1.0 * cs);

    if instant_short_emit
        || is_launch
        || hit_jerk_burst
        || hit_razor_chunk
        || is_reversal
        || is_hard_decel
        || max_hold_flush
    {
        let use_quant = cfg.crisp_chunk_mode
            && !is_short_or_slow
            && quant_scaled >= (1.5 * cs)
            && !is_launch
            && !is_reversal
            && !is_hard_decel
            && (sl.accum_x.abs() >= quant_scaled || sl.accum_y.abs() >= quant_scaled);

        let (step_x, step_y) = if use_quant {
            let q = quant_scaled;
            let qx = ((sl.accum_x / q).trunc() * q).round() as i32;
            let qy = ((sl.accum_y / q).trunc() * q).round() as i32;
            if qx != 0 || qy != 0 {
                (qx, qy)
            } else {
                (sl.accum_x.round() as i32, sl.accum_y.round() as i32)
            }
        } else {
            let mut sx = sl.accum_x.round() as i32;
            let mut sy = sl.accum_y.round() as i32;
            if (is_launch || instant_short_emit) && sx == 0 && sy == 0 {
                if sl.accum_x.abs() >= sl.accum_y.abs() && sl.accum_x.abs() >= (0.11 * cs) {
                    sx = if sl.accum_x > 0.0 { 1 } else { -1 };
                } else if sl.accum_y.abs() >= (0.11 * cs) {
                    sy = if sl.accum_y > 0.0 { 1 } else { -1 };
                }
            }
            (sx, sy)
        };
        sl.accum_x -= step_x as f32;
        sl.accum_y -= step_y as f32;

        let nx = clamp_i(sl.virt_x + step_x, dev.min_x + 1, dev.max_x - 1);
        let ny = clamp_i(sl.virt_y + step_y, dev.min_y + 1, dev.max_y - 1);

        if nx != sl.virt_x || ny != sl.virt_y {
            sl.moved_once = true;
            sl.prev_speed = sl.last_speed;
            sl.last_speed = raw_mag;
            sl.last_dx = t_dx;
            sl.last_dy = t_dy;
            sl.last_emit_ms = now_ms;
            sl.need_pause_brake = cfg.hard_brake && raw_mag >= (0.8 * cs);

            dec.should_emit = true;
            dec.step_x = nx - sl.virt_x;
            dec.step_y = ny - sl.virt_y;
            dec.fired_jerk = fired_jerk || is_launch;

            if cfg.hard_brake && (is_hard_decel || is_fast_reversal) {
                sl.need_pause_brake = false;
                sl.accum_x = 0.0;
                sl.accum_y = 0.0;
                sl.lead_debt_x = 0.0;
                sl.lead_debt_y = 0.0;
                let _ = drain_kalman_residual(sl);
                dec.arm_hard_brake = true;
                dec.arm_rebound_clamp = is_hard_decel;
            }
        }
    }

    dec
}

#[inline]
pub fn settle_exact_remainder(
    sl: &mut SlotState,
    dev: &TouchDevice,
    strict_1x: bool,
) -> Option<(i32, i32)> {
    let cs = dev.coord_scale.max(0.5);
    let (k_rx, k_ry) = drain_kalman_residual(sl);
    let mut rem_x = sl.accum_x + k_rx;
    let mut rem_y = sl.accum_y + k_ry;
    if strict_1x {
        rem_x -= sl.lead_debt_x;
        rem_y -= sl.lead_debt_y;
    }
    sl.accum_x = 0.0;
    sl.accum_y = 0.0;
    sl.lead_debt_x = 0.0;
    sl.lead_debt_y = 0.0;

    if (rem_x.abs() + rem_y.abs()) < (0.65 * cs) {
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
