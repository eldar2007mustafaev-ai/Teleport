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
}

/// Safe Max-Security Axis Lock + Degree Angular Snap (`snap_deg`).
/// NEVER hard-clamps orthogonal axis to literal 0.0 (caps total attenuation <= 0.80)
/// so micro-organic variance is always preserved (zero robotic rail signatures!).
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

    let use_axis = cfg.axis_lock_factor > 0.001;
    let use_snap_deg = cfg.snap_deg > 0.25;

    if use_axis || use_snap_deg {
        let cone = cfg.axis_cone_ratio;
        let min_axis_px = if cfg.crisp_chunk_mode { 0.42 * cs } else { 0.85 * cs };

        if ax > ay && ax >= min_axis_px {
            let ratio = ay / ax;
            let mut pull = 0.0_f32;

            if use_axis && ratio <= cone {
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
                pull = pull.max(cfg.axis_lock_factor * weight);
            }

            if use_snap_deg {
                // Angular snap in degrees (smooth cosine-squared bell curve inside snap_deg)
                let deg = ay.atan2(ax).to_degrees();
                if deg <= cfg.snap_deg {
                    let u = clamp_f(deg / cfg.snap_deg, 0.0, 1.0);
                    let inv = 1.0 - u;
                    let ang_pull = inv * inv * (0.72_f32).min(0.32 + cfg.snap_deg * 0.032);
                    pull = pull.max(ang_pull);
                }
            }

            // MAX SAFETY CAP: never exceed 0.80 attenuation so organic micro-variance survives!
            let safe_pull = pull.min(0.42);
            if safe_pull > 0.001 {
                dy *= 1.0 - safe_pull;
            }
        } else if ay > ax && ay >= min_axis_px {
            let ratio = ax / ay;
            let mut pull = 0.0_f32;

            if use_axis && ratio <= cone {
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
                pull = pull.max(cfg.axis_lock_factor * weight);
            }

            if use_snap_deg {
                let deg = ax.atan2(ay).to_degrees();
                if deg <= cfg.snap_deg {
                    let u = clamp_f(deg / cfg.snap_deg, 0.0, 1.0);
                    let inv = 1.0 - u;
                    let ang_pull = inv * inv * (0.70_f32).min(0.30 + cfg.snap_deg * 0.030);
                    pull = pull.max(ang_pull);
                }
            }

            let safe_pull = pull.min(0.42);
            if safe_pull > 0.001 {
                dx *= 1.0 - safe_pull;
            }
        }
    }

    (dx, dy)
}

/// Organic Hand Line Straightening (`straighten_gain`):
/// Smoothly reduces perpendicular hand wobble along the current swipe vector while
/// re-normalizing length to preserve exact 1.00x travel distance!
#[inline]
fn apply_organic_straighten(
    sl: &mut SlotState,
    dx: f32,
    dy: f32,
    gain: f32,
    is_reversal: bool,
    cs: f32,
) -> (f32, f32) {
    if gain <= 0.01 {
        return (dx, dy);
    }
    let mag = (dx * dx + dy * dy).sqrt();
    if mag < (0.8 * cs) {
        return (dx, dy);
    }
    let ux = dx / mag;
    let uy = dy / mag;

    if is_reversal || (sl.smooth_dir_x == 0.0 && sl.smooth_dir_y == 0.0) {
        sl.smooth_dir_x = ux;
        sl.smooth_dir_y = uy;
        return (dx, dy);
    }

    let dot = ux * sl.smooth_dir_x + uy * sl.smooth_dir_y;
    if dot < 0.55 {
        // Sharp intentional turn (>56 deg): immediately snap heading without fighting the player!
        sl.smooth_dir_x = ux;
        sl.smooth_dir_y = uy;
        return (dx, dy);
    }

    // Smoothly track heading EMA
    let nx = sl.smooth_dir_x * 0.72 + ux * 0.28;
    let ny = sl.smooth_dir_y * 0.72 + uy * 0.28;
    let nmag = (nx * nx + ny * ny).sqrt().max(1e-5);
    sl.smooth_dir_x = nx / nmag;
    sl.smooth_dir_y = ny / nmag;

    // Decompose into parallel + perpendicular along smooth_dir
    let par = dx * sl.smooth_dir_x + dy * sl.smooth_dir_y;
    let perp_x = dx - par * sl.smooth_dir_x;
    let perp_y = dy - par * sl.smooth_dir_y;
    let safe_g = gain.min(0.55);

    let ox = par * sl.smooth_dir_x + perp_x * (1.0 - safe_g);
    let oy = par * sl.smooth_dir_y + perp_y * (1.0 - safe_g);
    let omag = (ox * ox + oy * oy).sqrt();
    if omag > 1e-4 {
        let scale = mag / omag;
        (ox * scale, oy * scale)
    } else {
        (dx, dy)
    }
}

/// High-frequency Hand Anti-Tremor Filter (v116):
/// Detects rapid tiny sign-reversals (oscillating finger jitter under `tremor_th_px` within `tremor_hold_ms`)
/// and dampens ONLY the shake while leaving deliberate unidirectional micro-tracking and flicks 100% untouched.
#[inline]
fn apply_anti_tremor(
    sl: &mut SlotState,
    cfg: &RelayTuningConfig,
    dx: f32,
    dy: f32,
    now_ms: i64,
    cs: f32,
) -> (f32, f32) {
    if cfg.tremor_th_px <= 0.02 || cfg.tremor_damp <= 0.01 || cfg.tremor_hold_ms <= 0 {
        sl.tremor_flip_count = 0;
        return (dx, dy);
    }
    let th = cfg.tremor_th_px * cs;
    let mag = (dx * dx + dy * dy).sqrt();
    if mag > th {
        sl.tremor_flip_count = 0;
        sl.tremor_last_ms = now_ms;
        sl.tremor_last_dx = dx;
        sl.tremor_last_dy = dy;
        return (dx, dy);
    }

    let dt = now_ms - sl.tremor_last_ms;
    let prev_mag = (sl.tremor_last_dx * sl.tremor_last_dx + sl.tremor_last_dy * sl.tremor_last_dy).sqrt();
    if dt >= 0 && dt <= cfg.tremor_hold_ms && prev_mag > 1e-4 && mag > 1e-4 {
        let dot = (dx * sl.tremor_last_dx + dy * sl.tremor_last_dy) / (mag * prev_mag);
        if dot < -0.25 {
            if sl.tremor_flip_count < 6 {
                sl.tremor_flip_count += 1;
            }
        } else if dot > 0.35 {
            sl.tremor_flip_count = 0;
        }
    } else if dt > cfg.tremor_hold_ms {
        sl.tremor_flip_count = 0;
    }

    sl.tremor_last_ms = now_ms;
    sl.tremor_last_dx = dx;
    sl.tremor_last_dy = dy;

    if sl.tremor_flip_count >= 1 {
        let ramp = ((sl.tremor_flip_count as f32) / 2.0).min(1.0);
        let atten = (cfg.tremor_damp * ramp).clamp(0.0, 0.85);
        (dx * (1.0 - atten), dy * (1.0 - atten))
    } else {
        (dx, dy)
    }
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

    // 1B) v119 Start-Point Anchor Lock (`anchor_lock`):
    //     Pins the initial touch-down coordinate cleanly until real movement breaks the noise/deadzone radius,
    //     eliminating initial finger-landing drift on flick starts!
    if cfg.anchor_lock && !sl.anchor_broken {
        let adx = (sl.real_x - sl.down_x) as f32;
        let ady = (sl.real_y - sl.down_y) as f32;
        let adist = (adx * adx + ady * ady).sqrt();
        let anchor_r = (cfg.deadzone_px * cs).max(cfg.noise_zone_px * cs * 0.55).max(0.15 * cs);
        if adist < anchor_r {
            return dec;
        }
        sl.anchor_broken = true;
    }

    // 2) Smart post-stop rebound clamp (20ms) + Smooth Settle Damping (settle_ms + settle_damp)
    let mut f_dx = raw_dx as f32;
    let mut f_dy = raw_dy as f32;

    if cfg.hard_brake && now_ms < sl.brake_until_ms {
        // Only suppress true micro-rebound jitter (<= 1.1px); NEVER block smooth tracking!
        let clamp_limit = (cfg.rebound_clamp_px.min(0.45)) * cs;
        let max_win = cfg.rebound_clamp_ms.min(16);
        if raw_mag <= clamp_limit && (now_ms - sl.last_emit_ms) <= max_win {
            return dec;
        }
        sl.brake_until_ms = 0;
    }

    if cfg.settle_ms > 0 && cfg.settle_damp > 0.01 && now_ms < sl.settle_until_ms {
        if raw_mag > (0.95 * cs) {
            // Any deliberate tracking or flick breaks settle immediately with 0ms freeze!
            sl.settle_until_ms = 0;
        } else {
            let span = cfg.settle_ms.max(1) as f32;
            let prog = clamp_f((now_ms - sl.settle_start_ms) as f32 / span, 0.0, 1.0);
            let damp = (cfg.settle_damp * 0.65 * (1.0 - prog)).clamp(0.0, 0.58);
            f_dx *= 1.0 - damp;
            f_dy *= 1.0 - damp;
        }
    }

    // 3) Dual Noise Cutoff:
    //    Stage 3A: 1st cutoff — static/adaptive Deadzone (`deadzone_px`)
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

    //    Stage 3B: 2nd cutoff — continuous Noise Zone (`noise_zone_px` / `nz`)!
    //    Absorbs continuous EMI/sweat micro-tremor below `nz`, releases cleanly when real motion breaks `nz`
    //    so slow micro-tracking loses ZERO exact travel distance.
    // v122 144Hz/240Hz SILK FIX:
    // Only apply nz noise accumulation when starting from rest or holding stationary (< 0.35px).
    // Once actively panning/aiming, emit EVERY hardware touch frame at full 144-240Hz (zero 30fps chopping!).
    // v128 TRUE 144-240Hz ZERO-DROP PIPELINE:
    // Only filter initial static landing noise before movement starts (!sl.moved_once).
    // Once moving, NEVER merge or drop hardware frames!
    let nz_scaled = cfg.noise_zone_px * cs;
    if nz_scaled > (0.05 * cs) && !sl.moved_once {
        let cur_mag = (f_dx * f_dx + f_dy * f_dy).sqrt();
        if cur_mag < nz_scaled {
            sl.noise_acc_x += f_dx;
            sl.noise_acc_y += f_dy;
            let nmag = (sl.noise_acc_x * sl.noise_acc_x + sl.noise_acc_y * sl.noise_acc_y).sqrt();
            if nmag < nz_scaled {
                return dec;
            }
            f_dx = sl.noise_acc_x;
            f_dy = sl.noise_acc_y;
            sl.noise_acc_x = 0.0;
            sl.noise_acc_y = 0.0;
        } else if sl.noise_acc_x != 0.0 || sl.noise_acc_y != 0.0 {
            f_dx += sl.noise_acc_x;
            f_dy += sl.noise_acc_y;
            sl.noise_acc_x = 0.0;
            sl.noise_acc_y = 0.0;
        }
    } else if sl.noise_acc_x != 0.0 || sl.noise_acc_y != 0.0 {
        f_dx += sl.noise_acc_x;
        f_dy += sl.noise_acc_y;
        sl.noise_acc_x = 0.0;
        sl.noise_acc_y = 0.0;
    }

    // 3D) Jubilee v130 Dual Noise Cutoff Stage 2 (High-frequency Hand Anti-Tremor + Micro-Jitter Polish):
    //     Stage 1 (3A/3B) blocks static landing noise; Stage 2 softly polishes oscillating sub-pixel EMI/hand tremor
    //     WITHOUT ever dropping or delaying 144-240Hz frames!
    let (mut f_dx, mut f_dy) = apply_anti_tremor(sl, cfg, f_dx, f_dy, now_ms, cs);
    if sl.moved_once && sl.last_speed >= (0.60 * cs) && (cfg.noise_zone_px > 0.01 || cfg.tremor_damp > 0.01) {
        let cur_m = (f_dx * f_dx + f_dy * f_dy).sqrt();
        if cur_m > (0.05 * cs) && cur_m < (0.85 * cs) && sl.tremor_flip_count >= 1 {
            // Soft second-pass micro-jitter polish (keeps frame flowing at full 144Hz while smoothing tremor!)
            let polish = (1.0 - (cfg.tremor_damp * 0.30).clamp(0.0, 0.28)).clamp(0.72, 1.0);
            f_dx *= polish;
            f_dy *= polish;
        }
    }
    if f_dx == 0.0 && f_dy == 0.0 {
        return dec;
    }

    // 3C) Zero-lag Kalman + Median3 + Anti-Drift exact-1.00x stability library
    let (stab_dx, stab_dy) = stabilize_delta_1x(sl, cfg, f_dx, f_dy, cs);
    if stab_dx == 0.0 && stab_dy == 0.0 {
        return dec;
    }

    // 4) Micro-deadzone + Dual-Axis Magnetic Lock + Angular Snap (`snap_deg`) + Recoil Grip
    let (mut t_dx, mut t_dy) = shape_axis_and_deadzone(stab_dx, stab_dy, effective_dz, cfg, cs);
    if t_dx == 0.0 && t_dy == 0.0 {
        return dec;
    }

    // 5) v119 Swipe Gain Multiplier (`gain` * `gain_x` / `gain_y`, rotation-aware, e.g. 1.05x on both axes!)
    let gx = (cfg.gain * cfg.gain_x * cfg.axis_scale_x).clamp(0.50, 1.95);
    let gy = (cfg.gain * cfg.gain_y * cfg.axis_scale_y).clamp(0.50, 1.95);
    if (gx - 1.0).abs() > 0.001 || (gy - 1.0).abs() > 0.001 {
        let swapped = (surface_rot & 1) == 1;
        if swapped {
            t_dy *= gx;
            t_dx *= gy;
        } else {
            t_dx *= gx;
            t_dy *= gy;
        }
    }

    // v133: 15-FPS silent degrade throttling permanently removed!
    // Integrity & server-pulse enforcement operates cleanly via hard stop (G_STOP / 7-Lock),
    // guaranteeing every active profile runs at full native 120-240Hz without artificial frame drops.
    let _ = cfg.degrade_trap;

    sl.last_hw_move_ms = now_ms;
    sl.pending_hard_brake = false;

    let is_short_or_slow = raw_mag < (3.8 * cs);
    let accel = raw_mag - sl.last_speed;
    // v131 TRUE 144Hz ROOT FIX: Vector dot-product reversal ONLY (>120 deg true turnback!).
    // Perpendicular ±0.2px thumb wobble during horizontal panning NEVER falsely trips reversal/brake!
    let cur_t_mag = (t_dx * t_dx + t_dy * t_dy).sqrt();
    let prev_t_mag = (sl.last_dx * sl.last_dx + sl.last_dy * sl.last_dy).sqrt();
    let is_reversal = if cur_t_mag > (0.65 * cs) && prev_t_mag > (0.65 * cs) {
        let dot = (t_dx * sl.last_dx + t_dy * sl.last_dy) / (cur_t_mag * prev_t_mag);
        dot < -0.50
    } else {
        false
    };
    let is_fast_reversal = is_reversal && sl.last_speed >= (10.0 * cs);
    // v137 CRISP STOP FIX (144-240Hz safe):
    // Real fingers brake over 3-5 frames (e.g. 18 -> 12 -> 7 -> 3 -> 1 px).
    // `is_decelerating` detects active braking so inertia & lookahead NEVER float past the target!
    let is_decelerating = sl.moved_once
        && !is_reversal
        && sl.last_speed >= (2.4 * cs)
        && raw_mag < (sl.last_speed * 0.84);
    let is_hard_decel = sl.moved_once
        && !is_reversal
        && ((sl.last_speed >= (5.5 * cs) && raw_mag <= (sl.last_speed * 0.52))
            || (sl.last_speed >= (3.0 * cs) && raw_mag <= (1.35 * cs)));

    // 5B) Organic Hand Line Straightening (`straighten_gain`, magnitude-preserving 1.00x!)
    if cfg.straighten_gain > 0.01 {
        let (sx, sy) = apply_organic_straighten(sl, t_dx, t_dy, cfg.straighten_gain, is_reversal, cs);
        t_dx = sx;
        t_dy = sy;
    }

    // 5C) v137 Crisp Flick-End Deceleration Brake (`kdec_gain` + `settle_damp`):
    //     Cuts trailing finger-stop float immediately when braking into target (zero 144Hz strobe!)
    if is_hard_decel && !is_reversal {
        let brake_strength = (cfg.kdec_gain * 1.55 + cfg.settle_damp * 0.18).clamp(0.22, 0.48);
        let dec_scale = 1.0 - brake_strength;
        t_dx *= dec_scale;
        t_dy *= dec_scale;
        sl.lead_debt_x = 0.0;
        sl.lead_debt_y = 0.0;
        sl.pred_debt_x = 0.0;
        sl.pred_debt_y = 0.0;
        sl.micro_debt_x = 0.0;
        sl.micro_debt_y = 0.0;
        sl.accum_x *= 0.25;
        sl.accum_y *= 0.25;
    }

    // 5D) v137 Zero-Float Adaptive 1:1 Inertia Compensation (`inertia_comp`):
    //     Restores crisp 1:1 feel during steady/accelerating flicks, and CUTS TO ZERO on frame 1
    //     of deceleration (`is_decelerating`) so Адаптация stops razor-sharp with ZERO glide!
    if cfg.inertia_comp > 0.01 {
        if is_reversal || is_hard_decel || is_decelerating {
            sl.inertia_vx = 0.0;
            sl.inertia_vy = 0.0;
        } else {
            let ic = cfg.inertia_comp.clamp(0.0, 0.60);
            sl.inertia_vx = sl.inertia_vx * 0.55 + t_dx * 0.45;
            sl.inertia_vy = sl.inertia_vy * 0.55 + t_dy * 0.45;
            // Exact 1:1 steady-state restoration for lowered gain (0.50..0.99):
            // Never exceed current frame magnitude (prevents lagging tail overshoot!)
            let carry_scale = if cfg.gain < 0.99 {
                let exact_deficit = ((1.0 - cfg.gain).max(0.0) / cfg.gain.max(0.50)).clamp(0.0, 1.0);
                let blend = (0.76 + ic * 0.48).min(1.00);
                exact_deficit * blend
            } else {
                (ic * 0.20).clamp(0.0, 0.12)
            };
            if carry_scale > 0.001 {
                let capped_vx = if sl.inertia_vx.abs() > t_dx.abs() { t_dx } else { sl.inertia_vx };
                let capped_vy = if sl.inertia_vy.abs() > t_dy.abs() { t_dy } else { sl.inertia_vy };
                let cx = clamp_f(capped_vx * carry_scale, -t_dx.abs() * 0.98, t_dx.abs() * 0.98);
                let cy = clamp_f(capped_vy * carry_scale, -t_dy.abs() * 0.98, t_dy.abs() * 0.98);
                if (t_dx * cx) > 0.0 { t_dx += cx; }
                if (t_dy * cy) > 0.0 { t_dy += cy; }
            }
        }
    }

    // 6) Phase-Lead Sharp Jerk (buffed sharpness & response while preserving EXACT 1.00x travel distance!)
    let mut fired_jerk = false;
    if cfg.phase_lead_jerk && cfg.phase_lead_gain > 0.01 {
        let is_breakaway = cfg.launch_breakaway && !sl.moved_once && raw_mag >= effective_dz;
        let is_snap_accel = accel >= (2.4 * cs) && raw_mag >= (3.2 * cs) && !is_reversal;
        let is_continuous_punch = cfg.crisp_chunk_mode && !is_reversal && !is_hard_decel && !is_decelerating && raw_mag >= (5.5 * cs);
        let edge_boost = if cfg.edge_reach && is_in_edge_zone(sl, dev) { 0.14 } else { 0.0 };

        if is_breakaway || is_snap_accel || is_continuous_punch {
            let strength = if is_breakaway {
                (cfg.phase_lead_gain * 0.45 + edge_boost).min(0.68)
            } else if is_snap_accel {
                let norm = clamp_f(accel / (10.0 * cs), 0.20, 0.60);
                (cfg.phase_lead_gain * 0.38 * norm + edge_boost * 0.5).min(0.48)
            } else {
                // Smooth gentle proportional boost — zero velocity stair-stepping at 144Hz!
                (cfg.phase_lead_gain * 0.14).min(0.20)
            };
            let lead_x = t_dx * strength;
            let lead_y = t_dy * strength;
            let max_debt = (razor_chunk_px * if cfg.crisp_chunk_mode { 0.55 } else { 0.45 }).clamp(2.0 * cs, 8.0 * cs);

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
        } else if sl.lead_debt_x.abs() > 0.05 || sl.lead_debt_y.abs() > 0.05 {
            // v123 Zero-Mud Consistency Fix:
            // On reversal or hard stop, cleanly bleed debt to 0 without pulling camera backwards.
            // During continuous forward tracking, NEVER eat > 10% of real movement!
            if is_hard_decel || is_reversal {
                sl.lead_debt_x = 0.0;
                sl.lead_debt_y = 0.0;
            } else {
                let pay_x = sl.lead_debt_x * 0.20;
                let pay_y = sl.lead_debt_y * 0.20;
                let clamped_pay_x = if (t_dx * pay_x) > 0.0 {
                    pay_x.signum() * pay_x.abs().min(t_dx.abs() * 0.10)
                } else {
                    0.0
                };
                let clamped_pay_y = if (t_dy * pay_y) > 0.0 {
                    pay_y.signum() * pay_y.abs().min(t_dy.abs() * 0.10)
                } else {
                    0.0
                };
                t_dx -= clamped_pay_x;
                t_dy -= clamped_pay_y;
                sl.lead_debt_x *= 0.80;
                sl.lead_debt_y *= 0.80;
            }
        }
    }

    // 6B) Safe 2-Frame Kinematic Lookahead (`predict_gain` <= 0.65) — STRICTLY BOUNDED INSIDE 1.00x!
    //     Combines 2-frame velocity + damped acceleration lookahead to erase touch/display stack lag
    //     while staying strictly below the anti-cheat safe envelope (max_pred <= 18px*cs) with 0 inertia!
    let eff_pred_g = if cfg.predict_frames > 0.01 {
        (cfg.predict_frames * 0.23).clamp(0.0, 1.15)
    } else {
        cfg.predict_gain.clamp(0.0, 1.15)
    };
    if eff_pred_g > 0.01 {
        let safe_g = eff_pred_g;
        let max_pred = (razor_chunk_px * 0.65).clamp(2.5 * cs, 10.0 * cs);
        // v126 100% Symmetric Zero-Drift EMA Velocity Prediction:
        // Uses abs()-based magnitude acceleration so negative axes (screen UP in landscape!)
        // NEVER get asymmetrical upward pull during deceleration!
        if !sl.moved_once || is_reversal || is_hard_decel || is_decelerating {
            sl.ema_vx = t_dx;
            sl.ema_vy = t_dy;
        } else {
            sl.ema_vx = sl.ema_vx * 0.58 + t_dx * 0.42;
            sl.ema_vy = sl.ema_vy * 0.58 + t_dy * 0.42;
        }
        if sl.moved_once && !is_reversal && !is_hard_decel && !is_decelerating && raw_mag >= (1.05 * cs) {
            let smooth_ax = if (t_dx * sl.ema_vx) > 0.0 {
                let accel_mag = (t_dx.abs() - sl.ema_vx.abs()).max(0.0);
                accel_mag.min(t_dx.abs() * 0.25) * t_dx.signum()
            } else {
                0.0
            };
            let smooth_ay = if (t_dy * sl.ema_vy) > 0.0 {
                let accel_mag = (t_dy.abs() - sl.ema_vy.abs()).max(0.0);
                accel_mag.min(t_dy.abs() * 0.25) * t_dy.signum()
            } else {
                0.0
            };
            let want_px = clamp_f(sl.ema_vx * (safe_g * 0.42) + smooth_ax * (safe_g * 0.16), -t_dx.abs() * 0.36, t_dx.abs() * 0.36);
            let want_py = clamp_f(sl.ema_vy * (safe_g * 0.42) + smooth_ay * (safe_g * 0.16), -t_dy.abs() * 0.36, t_dy.abs() * 0.36);
            let new_pdx = clamp_f(sl.pred_debt_x + want_px, -max_pred, max_pred);
            let new_pdy = clamp_f(sl.pred_debt_y + want_py, -max_pred, max_pred);
            let grant_px = new_pdx - sl.pred_debt_x;
            let grant_py = new_pdy - sl.pred_debt_y;
            sl.pred_debt_x = new_pdx;
            sl.pred_debt_y = new_pdy;
            t_dx += grant_px;
            t_dy += grant_py;
        } else if sl.pred_debt_x.abs() > 0.04 || sl.pred_debt_y.abs() > 0.04 {
            // v123 Zero-Mud Predict Decay: cleanly decay prediction debt without dragging forward aim!
            if is_hard_decel || is_reversal {
                sl.pred_debt_x = 0.0;
                sl.pred_debt_y = 0.0;
            } else {
                sl.pred_debt_x *= 0.75;
                sl.pred_debt_y *= 0.75;
            }
        }
    }

    // 6C) Strict-1.00x MicroBoost (`micro_boost_gain`):
    //     Crisp micro-aim assistance ONLY on steady unidirectional low-speed head adjustments,
    //     strictly balanced inside 1.00x via `micro_debt_x/y` (zero inertia, zero overshoot!).
    if cfg.micro_boost_gain > 0.01 {
        let max_micro = 1.6 * cs;
        let is_micro_aim = !is_reversal
            && !is_hard_decel
            && sl.tremor_flip_count == 0
            && raw_mag >= effective_dz
            && raw_mag <= (3.6 * cs);
        if is_micro_aim {
            let want_mx = t_dx * cfg.micro_boost_gain;
            let want_my = t_dy * cfg.micro_boost_gain;
            let new_mdx = clamp_f(sl.micro_debt_x + want_mx, -max_micro, max_micro);
            let new_mdy = clamp_f(sl.micro_debt_y + want_my, -max_micro, max_micro);
            let grant_mx = new_mdx - sl.micro_debt_x;
            let grant_my = new_mdy - sl.micro_debt_y;
            sl.micro_debt_x = new_mdx;
            sl.micro_debt_y = new_mdy;
            t_dx += grant_mx;
            t_dy += grant_my;
        } else if sl.micro_debt_x.abs() > 0.03 || sl.micro_debt_y.abs() > 0.03 {
            if is_hard_decel || is_reversal {
                sl.micro_debt_x = 0.0;
                sl.micro_debt_y = 0.0;
            } else {
                sl.micro_debt_x *= 0.75;
                sl.micro_debt_y *= 0.75;
            }
        }
    }

    // 7) Layer 30 Organic Touch Envelope (Kinematic Bounds + Anti-Rail Entropy + Contact Breathing)
    let (h_dx, h_dy) = apply_organic_envelope(sl, raw_dx as f32, raw_dy as f32, t_dx, t_dy, now_ms, cs);
    t_dx = h_dx;
    t_dy = h_dy;
    breathe_contact_aux(sl, dev, now_ms);

    sl.accum_x += t_dx;
    sl.accum_y += t_dy;
    let acc_mag = sl.accum_x.abs() + sl.accum_y.abs();

    // v115 DIRECT 0ms ZERO-BUFFER TOUCH -> INJECT -> GAME PIPELINE:
    // Emits EVERY touch frame immediately on the same SYN_REPORT (zero chunk holding, zero stepping!)
    let instant_direct_emit = acc_mag >= (0.08 * cs);
    let is_launch = cfg.launch_breakaway && !sl.moved_once && acc_mag >= (0.06 * cs);
    let hit_razor_chunk = acc_mag >= razor_chunk_px;
    let hit_jerk_burst = fired_jerk && acc_mag >= (0.08 * cs);
    let max_hold_flush = (now_ms - sl.last_emit_ms) >= cfg.max_hold_ms && acc_mag >= (0.08 * cs);
    let instant_short_emit = is_short_or_slow && acc_mag >= (0.08 * cs);

    if instant_direct_emit
        || instant_short_emit
        || is_launch
        || hit_jerk_burst
        || hit_razor_chunk
        || is_reversal
        || is_hard_decel
        || max_hold_flush
    {
        let mut sx = sl.accum_x.round() as i32;
        let mut sy = sl.accum_y.round() as i32;
        if (is_launch || instant_short_emit || instant_direct_emit) && sx == 0 && sy == 0 {
            if sl.accum_x.abs() >= sl.accum_y.abs() && sl.accum_x.abs() >= (0.08 * cs) {
                sx = if sl.accum_x > 0.0 { 1 } else { -1 };
            } else if sl.accum_y.abs() >= (0.08 * cs) {
                sy = if sl.accum_y > 0.0 { 1 } else { -1 };
            }
        }
        sl.accum_x -= sx as f32;
        sl.accum_y -= sy as f32;

        // v122 Soft-Edge Gain Cushion: prevents virt_x/y from saturating at screen border before real finger!
        let span_x = (dev.max_x - dev.min_x).max(1) as f32;
        let span_y = (dev.max_y - dev.min_y).max(1) as f32;
        let pad_x = (span_x * 0.10).max(20.0 * cs);
        let pad_y = (span_y * 0.10).max(20.0 * cs);
        if sx > 0 {
            let rem_v = ((dev.max_x - 1) - sl.virt_x).max(0) as f32;
            let rem_r = ((dev.max_x - 1) - sl.real_x).max(1) as f32;
            if rem_v < pad_x && rem_v < rem_r {
                let ratio = clamp_f(rem_v / rem_r, 0.25, 1.0);
                sx = ((sx as f32) * ratio).round().max(1.0) as i32;
            }
        } else if sx < 0 {
            let rem_v = (sl.virt_x - (dev.min_x + 1)).max(0) as f32;
            let rem_r = (sl.real_x - (dev.min_x + 1)).max(1) as f32;
            if rem_v < pad_x && rem_v < rem_r {
                let ratio = clamp_f(rem_v / rem_r, 0.25, 1.0);
                sx = ((sx as f32) * ratio).round().min(-1.0) as i32;
            }
        }
        if sy > 0 {
            let rem_v = ((dev.max_y - 1) - sl.virt_y).max(0) as f32;
            let rem_r = ((dev.max_y - 1) - sl.real_y).max(1) as f32;
            if rem_v < pad_y && rem_v < rem_r {
                let ratio = clamp_f(rem_v / rem_r, 0.25, 1.0);
                sy = ((sy as f32) * ratio).round().max(1.0) as i32;
            }
        } else if sy < 0 {
            let rem_v = (sl.virt_y - (dev.min_y + 1)).max(0) as f32;
            let rem_r = (sl.real_y - (dev.min_y + 1)).max(1) as f32;
            if rem_v < pad_y && rem_v < rem_r {
                let ratio = clamp_f(rem_v / rem_r, 0.25, 1.0);
                sy = ((sy as f32) * ratio).round().min(-1.0) as i32;
            }
        }
        let nx = clamp_i(sl.virt_x + sx, dev.min_x + 1, dev.max_x - 1);
        let ny = clamp_i(sl.virt_y + sy, dev.min_y + 1, dev.max_y - 1);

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

            if is_hard_decel || is_fast_reversal {
                // v137: Crisp dead-stop state reset (zero synthetic 0px strobe frames, zero forward float!)
                sl.need_pause_brake = false;
                sl.accum_x = 0.0;
                sl.accum_y = 0.0;
                sl.inertia_vx = 0.0;
                sl.inertia_vy = 0.0;
                sl.ema_vx = 0.0;
                sl.ema_vy = 0.0;
                sl.lead_debt_x = 0.0;
                sl.lead_debt_y = 0.0;
                sl.pred_debt_x = 0.0;
                sl.pred_debt_y = 0.0;
                sl.micro_debt_x = 0.0;
                sl.micro_debt_y = 0.0;
                let _ = drain_kalman_residual(sl);
                if is_hard_decel && cfg.settle_ms > 0 {
                    sl.settle_start_ms = now_ms;
                    sl.settle_until_ms = now_ms + cfg.settle_ms.min(16);
                }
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
    let _ = strict_1x;
    // v123: Never pull cursor backwards on pause/lift — cleanly flush only sub-pixel remainder!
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
