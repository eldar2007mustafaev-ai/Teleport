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
    swapped_hv_screen: bool,
    v_level_scale: f32,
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
    let use_snap_deg = cfg.snap_deg > 0.25 && mag >= (cfg.snap_r_px * cs);
    let snap_cap = (cfg.snap_cap_px * cs).max(0.5 * cs);

    if use_axis || use_snap_deg {
        let cone = cfg.axis_cone_ratio;
        let min_axis_px = (cfg.snap_r_px * cs).max(if cfg.crisp_chunk_mode { 0.65 * cs } else { 0.90 * cs });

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
                // v242 Smooth Hermite leveling bell curve inside snap_deg (zero sudden wall, eliminates 1-3 deg upward arc!)
                let deg = ay.atan2(ax).to_degrees();
                if deg <= cfg.snap_deg {
                    let u = clamp_f(deg / cfg.snap_deg, 0.0, 1.0);
                    let bell = 1.0 - smoothstep_hermite(0.12, 1.0, u);
                    let ang_pull = bell * 0.88;
                    pull = pull.max(ang_pull);
                }
            }

            // v296 Symmetric release: never lock micro-corrections on either axis when vertical/diagonal intent is active!
            let _ = swapped_hv_screen;
            let axis_mod = v_level_scale;
            let safe_pull = (pull * axis_mod).clamp(0.0, 0.72);
            if safe_pull > 0.001 {
                let delta_y = (dy * safe_pull).clamp(-snap_cap, snap_cap);
                dy -= delta_y;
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
                    let bell = 1.0 - smoothstep_hermite(0.12, 1.0, u);
                    let ang_pull = bell * 0.88;
                    pull = pull.max(ang_pull);
                }
            }

            // v296 Symmetric release: modulate cleanly on both axes so diagonal & vertical steering never sticks!
            let axis_mod = v_level_scale;
            let safe_pull = (pull * axis_mod).clamp(0.0, 0.72);
            if safe_pull > 0.001 {
                let delta_x = (dx * safe_pull).clamp(-snap_cap, snap_cap);
                dx -= delta_x;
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
    dt_sec: f32,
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
    if dot < 0.88 {
        // v297: Instant heading snap on intentional turns (> ~28 deg) so diagonals stay 0ms lag!
        sl.smooth_dir_x = ux;
        sl.smooth_dir_y = uy;
        return (dx, dy);
    }

    // v297 Fast-tracking dt-invariant heading EMA (tau=7ms): crisp line straightening on horizontal, vertical & diagonal swipes!
    let a_dir = exp_alpha(dt_sec, 0.007);
    let nx = sl.smooth_dir_x + a_dir * (ux - sl.smooth_dir_x);
    let ny = sl.smooth_dir_y + a_dir * (uy - sl.smooth_dir_y);
    let nmag = (nx * nx + ny * ny).sqrt().max(1e-5);
    sl.smooth_dir_x = nx / nmag;
    sl.smooth_dir_y = ny / nmag;

    let curve_release = smoothstep_hermite(0.008, 0.065, (1.0 - dot).max(0.0));
    let safe_g = (gain * (1.0 - curve_release * 0.85)).clamp(0.0, 0.42);
    if safe_g <= 0.005 {
        return (dx, dy);
    }

    // Decompose into parallel + perpendicular along smooth_dir
    let par = dx * sl.smooth_dir_x + dy * sl.smooth_dir_y;
    let perp_x = dx - par * sl.smooth_dir_x;
    let perp_y = dy - par * sl.smooth_dir_y;

    let mut ox = par * sl.smooth_dir_x + perp_x * (1.0 - safe_g);
    let mut oy = par * sl.smooth_dir_y + perp_y * (1.0 - safe_g);
    let omag = (ox * ox + oy * oy).sqrt();
    if omag > 1e-4 {
        let scale = mag / omag;
        ox *= scale;
        oy *= scale;
        // v242 Zero-Drift Straighten Guard: NEVER invent motion on a zero axis or inflate minor-axis drift!
        if dx.abs() < 1e-4 {
            ox = 0.0;
        }
        if dy.abs() < 1e-4 {
            oy = 0.0;
        }
        if dy.abs() > dx.abs() * 1.6 && ox.abs() > dx.abs() {
            ox = dx.abs().copysign(dx);
        }
        if dx.abs() > dy.abs() * 1.6 && oy.abs() > dy.abs() {
            oy = dy.abs().copysign(dy);
        }
        (ox, oy)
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

    let is_surgical = cfg.preset_id == 5 || cfg.preset_id == 1;
    // v242 Short-Swipe Filter Fix: works cleanly on real integer 1..3px evdev deltas without touching clean 1-way swipes!
    let min_flips: u8 = if is_surgical && cfg.tremor_damp < 0.25 { 2 } else { 1 };
    if sl.tremor_flip_count >= min_flips {
        let ramp = if min_flips == 2 {
            (((sl.tremor_flip_count - 1) as f32) / 2.0).min(1.0)
        } else {
            ((sl.tremor_flip_count as f32) / 2.0).min(1.0)
        };
        let max_cap = if is_surgical { 0.58 } else { 0.82 };
        let atten = (cfg.tremor_damp * ramp).clamp(0.0, max_cap);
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
    let is_surgical_adapt = cfg.preset_id == 5;
    // v273 True Kernel-Timestamp Microsecond dt (falls back to measured hw_interval_ms, never hardcoded 7ms!)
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
    if !is_surgical_adapt && cfg.anchor_lock && !sl.anchor_broken {
        let adx = (sl.real_x - sl.down_x) as f32;
        let ady = (sl.real_y - sl.down_y) as f32;
        let adist = (adx * adx + ady * ady).sqrt();
        let anchor_r = (cfg.deadzone_px * cs).max(cfg.noise_zone_px * cs * 0.55).max(0.15 * cs);
        if adist < anchor_r {
            return dec;
        }
        sl.anchor_broken = true;
    } else if is_surgical_adapt {
        sl.anchor_broken = true;
    }

    // 2) Smart post-stop rebound clamp + Smooth Settle Damping (disabled on Surgical Adaptation for 0ms micro-turn freedom!)
    let mut f_dx = raw_dx as f32;
    let mut f_dy = raw_dy as f32;

    if !is_surgical_adapt && cfg.hard_brake && now_ms < sl.brake_until_ms {
        let clamp_limit = (cfg.rebound_clamp_px.min(0.45)) * cs;
        let max_win = cfg.rebound_clamp_ms.min(16);
        if raw_mag <= clamp_limit && (now_ms - sl.last_emit_ms) <= max_win {
            return dec;
        }
        sl.brake_until_ms = 0;
    } else if is_surgical_adapt {
        sl.brake_until_ms = 0;
    }

    if !is_surgical_adapt && cfg.settle_ms > 0 && cfg.settle_damp > 0.01 && now_ms < sl.settle_until_ms {
        if raw_mag > (0.95 * cs) {
            sl.settle_until_ms = 0;
        } else {
            let span = cfg.settle_ms.max(1) as f32;
            let prog = clamp_f((now_ms - sl.settle_start_ms) as f32 / span, 0.0, 1.0);
            let damp = (cfg.settle_damp * 0.65 * (1.0 - prog)).clamp(0.0, 0.58);
            f_dx *= 1.0 - damp;
            f_dy *= 1.0 - damp;
        }
    } else if is_surgical_adapt {
        sl.settle_until_ms = 0;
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
    let polish_min_flips: u8 = if is_surgical_adapt { 2 } else { 1 };
    if sl.moved_once && sl.last_speed >= (0.60 * cs) && cfg.tremor_damp > 0.01 && sl.tremor_flip_count >= polish_min_flips {
        let cur_m = (f_dx * f_dx + f_dy * f_dy).sqrt();
        if cur_m > (0.05 * cs) && cur_m <= (2.2 * cs) {
            let polish = (1.0 - (cfg.tremor_damp * 0.32).clamp(0.0, 0.32)).clamp(0.68, 1.0);
            f_dx *= polish;
            f_dy *= polish;
        }
    }
    if f_dx == 0.0 && f_dy == 0.0 {
        return dec;
    }

    // 3C) v271 2D Vector Adaptive One-Euro Filter + Median3 + Anti-Drift (dt-invariant 1:1 stability)
    let (stab_dx, stab_dy) = stabilize_delta_1x(sl, cfg, f_dx, f_dy, cs, dt_sec);
    if stab_dx == 0.0 && stab_dy == 0.0 {
        return dec;
    }

    // 4) v260/v271 Vertical-Intent-Aware Single-Stage Axis Leveling (dt-invariant decay, zero vertical stutter!)
    let swapped_hv_screen = (surface_rot & 1) == 1;
    let v_raw_screen = if swapped_hv_screen { raw_dx as f32 } else { raw_dy as f32 };
    if v_raw_screen == 0.0 {
        sl.v_intent_accum *= (-dt_sec / 0.025_f32).exp();
    } else if sl.v_intent_accum == 0.0 || (v_raw_screen * sl.v_intent_accum) > 0.0 {
        sl.v_intent_accum = clamp_f(sl.v_intent_accum + v_raw_screen, -18.0 * cs, 18.0 * cs);
    } else {
        sl.v_intent_accum = v_raw_screen;
    }
    // v296: Rapid vertical & diagonal release (0.4..1.2*cs + instant release when both axes are active!)
    let both_axes_moving = raw_dx != 0 && raw_dy != 0;
    let diag_minor = (raw_dx.abs().min(raw_dy.abs()) as f32) / cs;
    let diag_rel = if both_axes_moving { smoothstep_hermite(0.25, 0.95, diag_minor) } else { 0.0 };
    let v_intent_release = smoothstep_hermite(0.40 * cs, 1.20 * cs, sl.v_intent_accum.abs()).max(diag_rel);
    let v_level_scale = 1.0 - v_intent_release;

    let (mut t_dx, mut t_dy) = if is_surgical_adapt {
        let axis_w = smoothstep_hermite(2.4 * cs, 7.0 * cs, raw_mag);
        if axis_w <= 0.001 {
            (stab_dx, stab_dy)
        } else {
            let (sx, sy) = shape_axis_and_deadzone(stab_dx, stab_dy, 0.0, cfg, cs, swapped_hv_screen, v_level_scale);
            (
                stab_dx + (sx - stab_dx) * axis_w,
                stab_dy + (sy - stab_dy) * axis_w,
            )
        }
    } else {
        shape_axis_and_deadzone(stab_dx, stab_dy, effective_dz, cfg, cs, swapped_hv_screen, v_level_scale)
    };
    if t_dx == 0.0 && t_dy == 0.0 {
        return dec;
    }

    // 5) v249 Swipe Gain Multiplier (`gain` * `gain_x` / `gain_y`, rotation-aware, e.g. 0.50x..1.90x!)
    //    Apply gain cleanly on both axes so changing sens/gain sliders visibly changes camera travel distance.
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
    sl.last_hw_move_us = sample_us;
    sl.pending_hard_brake = false;

    let is_short_or_slow = raw_spd_s < 520.0;
    // v131 TRUE 144Hz ROOT FIX: Vector dot-product reversal ONLY (>120 deg true turnback!).
    let cur_t_mag = (t_dx * t_dx + t_dy * t_dy).sqrt();
    let prev_t_mag = (sl.last_dx * sl.last_dx + sl.last_dy * sl.last_dy).sqrt();
    let is_reversal = if cur_t_mag > (0.65 * cs) && prev_t_mag > (0.65 * cs) {
        let dot = (t_dx * sl.last_dx + t_dy * sl.last_dy) / (cur_t_mag * prev_t_mag);
        dot < -0.50
    } else {
        false
    };
    let is_fast_reversal = is_reversal && sl.last_spd_s >= 1350.0;

    // v271 TRUE PHYSICAL VELOCITY (px/s) DECEL & SMOOTH ACCEL:
    // Completely immune to 4ms/8ms/11ms touch packet timing jitter & 60..240Hz refresh differences!
    let avg_gain = ((gx + gy) * 0.5).max(0.50);
    let ema_spd_s = if sl.moved_once {
        ((sl.ema_vx * sl.ema_vx + sl.ema_vy * sl.ema_vy).sqrt() / (cs * avg_gain))
    } else {
        raw_spd_s
    };
    let smooth_accel_s = (raw_spd_s - ema_spd_s).max(0.0);
    let is_hard_decel = sl.moved_once
        && !is_reversal
        && ((sl.last_spd_s >= 850.0 && raw_spd_s <= sl.last_spd_s * 0.48)
            || (sl.last_spd_s.max(ema_spd_s) >= 420.0 && raw_spd_s <= 170.0));
    let is_decelerating = is_hard_decel
        || (sl.moved_once
            && !is_reversal
            && ema_spd_s >= 520.0
            && raw_spd_s < ema_spd_s * 0.70
            && (ema_spd_s - raw_spd_s) >= 280.0);

    // 5B) v297 Vector-Isotropic Line Straightening (works on horizontal, vertical & diagonal swipes — NOT killed by v_intent_release!)
    if cfg.straighten_gain > 0.01 {
        let eff_str = if is_surgical_adapt {
            cfg.straighten_gain * smoothstep_hermite(90.0, 420.0, raw_spd_s)
        } else {
            cfg.straighten_gain
        };
        if eff_str > 0.005 {
            let (sx, sy) = apply_organic_straighten(sl, t_dx, t_dy, eff_str, is_reversal, cs, dt_sec);
            t_dx = sx;
            t_dy = sy;
        }
    }

    let is_unit_1x = cfg.strict_1x_distance
        && (gx - 1.0).abs() < 0.03
        && (gy - 1.0).abs() < 0.03;

    // 5C) Smooth Deceleration Brake (non-1:1 custom profiles only)
    if !is_surgical_adapt && is_hard_decel && !is_reversal && !is_unit_1x {
        let brake_strength = (cfg.kdec_gain * 1.15 + cfg.settle_damp * 0.14).clamp(0.14, 0.30);
        let dec_scale = 1.0 - brake_strength;
        t_dx *= dec_scale;
        t_dy *= dec_scale;
        sl.lead_debt_x *= 0.45;
        sl.lead_debt_y *= 0.45;
        sl.pred_debt_x = 0.0;
        sl.pred_debt_y = 0.0;
        sl.micro_debt_x = 0.0;
        sl.micro_debt_y = 0.0;
    }

    // 5D) Zero-Drift Adaptive Inertia Compensation (default 0, capped <= 0.25 so in-game accel stays clean!)
    if cfg.inertia_comp > 0.01 && cfg.gain < 0.99 {
        if is_reversal || is_hard_decel || is_decelerating {
            sl.inertia_vx = 0.0;
            sl.inertia_vy = 0.0;
        } else {
            let ic = cfg.inertia_comp.clamp(0.0, 0.25);
            let a_in = exp_alpha(dt_sec, 0.014);
            sl.inertia_vx += a_in * (t_dx - sl.inertia_vx);
            sl.inertia_vy += a_in * (t_dy - sl.inertia_vy);
            let exact_deficit = ((1.0 - cfg.gain).max(0.0) / cfg.gain.max(0.50)).clamp(0.0, 1.0);
            let blend = (0.35 + ic * 0.80).min(0.60);
            let carry_scale = exact_deficit * blend;
            if carry_scale > 0.001 {
                let capped_vx = if sl.inertia_vx.abs() > t_dx.abs() { t_dx } else { sl.inertia_vx };
                let capped_vy = if sl.inertia_vy.abs() > t_dy.abs() { t_dy } else { sl.inertia_vy };
                let cx = clamp_f(capped_vx * carry_scale, -t_dx.abs() * 0.98, t_dx.abs() * 0.98);
                let cy = clamp_f(capped_vy * carry_scale, -t_dy.abs() * 0.98, t_dy.abs() * 0.98);
                if (t_dx * cx) > 0.0 { t_dx += cx; }
                if (t_dy * cy) > 0.0 { t_dy += cy; }
            }
        }
    } else {
        sl.inertia_vx = 0.0;
        sl.inertia_vy = 0.0;
    }

    // 6) v271 VECTOR-ISOTROPIC DT-INVARIANT LEAD-LAG DSP:
    //    - Computes a single isotropic boost scalar applied equally to (dx, dy) -> 0.00 deg diagonal angle bend!
    //    - Uses true physical velocity (px/s) & time-constant EMA (tau=18ms) -> immune to packet dt jitter!
    //    - Radial vector debt pool & smooth post-flick velocity tracking -> zero sawtooth, zero tail bounce!
    let base_dx = t_dx;
    let base_dy = t_dy;
    let base_mag = (base_dx * base_dx + base_dy * base_dy).sqrt();
    let cur_vx_s = base_dx / dt_sec;
    let cur_vy_s = base_dy / dt_sec;
    let mut fired_jerk = false;
    let plg = if cfg.phase_lead_jerk { cfg.phase_lead_gain.clamp(0.0, 2.00) } else { 0.0 };

    // Update dt-invariant physical velocity EMA (px/s) — never zeroed to 0.0 on hard_decel!
    if !sl.moved_once || is_reversal {
        sl.ema_vx = cur_vx_s;
        sl.ema_vy = cur_vy_s;
    } else if is_hard_decel {
        // Track down rapidly to actual braking velocity so post-flick tail never falsely triggers micro-boost!
        sl.ema_vx = sl.ema_vx * 0.45 + cur_vx_s * 0.55;
        sl.ema_vy = sl.ema_vy * 0.45 + cur_vy_s * 0.55;
    } else {
        let va = exp_alpha(dt_sec, 0.010);
        sl.ema_vx += va * (cur_vx_s - sl.ema_vx);
        sl.ema_vy += va * (cur_vy_s - sl.ema_vy);
    }

    // v297 PLAYABLE SMOOTH-TRANSITION SHARP DSP:
    // - Eliminates frame-1 teleport jump at 200% via smooth travel onset + 14ms boost_ema slew
    // - Eliminates sluggish micro-start at 100% via immediate steady base responsiveness
    // - Preserves a clear, smooth, unmistakable gap between 100% and 200% sharpness!
    let pl_norm = clamp_f(plg / 2.0, 0.0, 1.0);
    let mut target_boost = 0.0_f32;
    if !is_reversal && !is_decelerating && !is_hard_decel {
        // 6A) Smooth progressive onset (over first ~5.5px) + continuous acceleration curve (zero frame-1 teleport!)
        if plg > 0.01 {
            // v303 Crisp Buffed Onset (0.35..4.0*cs): sharper immediate snap without frame-1 teleport!
            let onset = smoothstep_hermite(0.35 * cs, 4.0 * cs, sl.total_travel_px);
            let steady = (0.05 + pl_norm * 0.10) * onset;
            let aw = smoothstep_hermite(110.0, 760.0, smooth_accel_s)
                * smoothstep_hermite(130.0, 460.0, raw_spd_s);
            let dyn_b = (plg * 0.115 * aw).min(0.18);
            let edge_boost = if cfg.edge_reach && is_in_edge_zone(sl, dev) { 0.025 * onset } else { 0.0 };
            target_boost += steady + dyn_b + edge_boost;
            if aw >= 0.35 {
                fired_jerk = true;
            }
        }

        // 6B) Direction-Aligned Velocity Lookahead (smooth ramp 110..420 px/s, zero sudden cliffs)
        let eff_pred = if cfg.predict_frames > 0.01 {
            (cfg.predict_frames * 0.035).clamp(0.0, 0.14)
        } else {
            (cfg.predict_gain * 0.16).clamp(0.0, 0.14)
        };
        if eff_pred > 0.01 && sl.moved_once && base_mag > 1e-4 {
            let pw = smoothstep_hermite(110.0, 420.0, raw_spd_s);
            if pw > 0.001 {
                let ema_m = (sl.ema_vx * sl.ema_vx + sl.ema_vy * sl.ema_vy).sqrt();
                let align = if ema_m > 1e-4 {
                    clamp_f((base_dx * sl.ema_vx + base_dy * sl.ema_vy) / (base_mag * ema_m), 0.0, 1.0)
                } else {
                    0.0
                };
                target_boost += (eff_pred * 0.55).min(0.10) * pw * align;
            }
        }

        // 6C) Instant Comfortable Micro-Aim Support (prevents sluggish/tiny start at 100%!)
        if cfg.micro_boost_gain > 0.01 && sl.tremor_flip_count == 0 && raw_mag >= effective_dz {
            let mw = (1.0 - smoothstep_hermite(260.0, 540.0, raw_spd_s))
                * (1.0 - smoothstep_hermite(280.0, 500.0, ema_spd_s));
            if mw > 0.001 {
                target_boost += (cfg.micro_boost_gain.clamp(0.0, 0.36) * 0.25).min(0.08) * mw;
            }
        }
    }

    let cap_scalar = 0.08 + pl_norm * 0.20; // v303 buffed: 0.08 at 0%, ~0.20 at 100%, 0.28 at 200%
    target_boost = clamp_f(target_boost, 0.0, cap_scalar);

    // Smooth dt-invariant boost transition (tau=9ms): crisp snappy response with ZERO teleport!
    if is_reversal {
        sl.boost_ema = 0.0;
    } else if is_hard_decel {
        sl.boost_ema *= 0.35;
    } else if !sl.moved_once {
        sl.boost_ema = target_boost * 0.60;
    } else {
        let ba = exp_alpha(dt_sec, 0.009);
        sl.boost_ema += ba * (target_boost - sl.boost_ema);
    }
    let mut boost_scalar = clamp_f(sl.boost_ema, 0.0, cap_scalar);

    if is_unit_1x && base_mag > 1e-4 && boost_scalar > 0.001 {
        let diff_x = (sl.virt_x - sl.real_x) as f32;
        let diff_y = (sl.virt_y - sl.real_y) as f32;
        let ahead = (diff_x * base_dx + diff_y * base_dy) / base_mag;
        let drift_fade = 1.0 - smoothstep_hermite(10.0 * cs, 22.0 * cs, ahead);
        boost_scalar *= drift_fade;
    }

    // Apply isotropically to (base_dx, base_dy) — preserves 0.00 deg diagonal angle!
    let add_x = base_dx * boost_scalar;
    let add_y = base_dy * boost_scalar;
    let max_debt = ((1.8 + plg * 1.4) * cs).clamp(1.8 * cs, 4.2 * cs);
    sl.pred_debt_x = 0.0;
    sl.pred_debt_y = 0.0;
    sl.micro_debt_x = 0.0;
    sl.micro_debt_y = 0.0;

    if is_reversal {
        sl.lead_debt_x = 0.0;
        sl.lead_debt_y = 0.0;
    } else if boost_scalar > 0.001 && !is_decelerating && !is_hard_decel {
        if cfg.strict_1x_distance {
            let imm_x = add_x * 0.48;
            let imm_y = add_y * 0.48;
            let mut cand_dx = sl.lead_debt_x + add_x * 0.52;
            let mut cand_dy = sl.lead_debt_y + add_y * 0.52;
            // Radial vector cap (isotropic!)
            let cm = (cand_dx * cand_dx + cand_dy * cand_dy).sqrt();
            if cm > max_debt && cm > 1e-4 {
                let s = max_debt / cm;
                cand_dx *= s;
                cand_dy *= s;
            }
            let grant_x = cand_dx - sl.lead_debt_x;
            let grant_y = cand_dy - sl.lead_debt_y;
            sl.lead_debt_x = cand_dx;
            sl.lead_debt_y = cand_dy;
            t_dx += imm_x + grant_x;
            t_dy += imm_y + grant_y;
        } else {
            t_dx += add_x;
            t_dy += add_y;
        }
    } else if is_decelerating {
        // v296 Anti-Float Fix: Decay lead_debt cleanly WITHOUT subtracting negative payback from t_dx/t_dy
        // so vertical & diagonal sensitivity NEVER drops below 1.00x during braking/reversals!
        let decay = (-dt_sec / 0.014_f32).exp();
        sl.lead_debt_x *= decay;
        sl.lead_debt_y *= decay;
    }

    // 7) Layer 30 Organic Touch Envelope (Kinematic Bounds + Anti-Rail Entropy + Contact Breathing)
    let (h_dx, h_dy) = apply_organic_envelope(sl, raw_dx as f32, raw_dy as f32, t_dx, t_dy, now_ms, cs);
    t_dx = h_dx;
    t_dy = h_dy;
    breathe_contact_aux(sl, dev, now_ms);

    // v259 Smooth Zero-Loss Sub-Pixel Accumulator:
    // Always accumulate real finger movement on BOTH axes (prevents vertical freeze/stutter!).
    // Only bleed residual sub-pixel fraction when hardware reports literal 0 on that orthogonal axis.
    let _ = swapped_hv_screen;
    // v295 SENS-2 Fix: Smooth dt-invariant decay ONLY on fast flat swipes (>= 4*cs),
    // keeping shallow 10-15 deg diagonal micro-tracking on 144-240Hz completely stutter-free!
    let flat_decay = (-dt_sec / 0.028_f32).exp();
    let flat_thresh = (4.0 * cs).round().max(4.0) as i32;
    if raw_dx == 0 && raw_dy.abs() >= flat_thresh && v_intent_release < 0.05 {
        sl.accum_x *= flat_decay;
    } else {
        sl.accum_x += t_dx;
    }
    if raw_dy == 0 && raw_dx.abs() >= flat_thresh && v_intent_release < 0.05 {
        sl.accum_y *= flat_decay;
    } else {
        sl.accum_y += t_dy;
    }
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
        // v228 MONOTONIC SUB-PIXEL ERROR-DIFFUSION ACCUMULATOR:
        // Strictly prevents backwards +1/-1 micro-aim oscillation while guaranteeing instant 1px micro-turns!
        let mut sx = sl.accum_x.round() as i32;
        let mut sy = sl.accum_y.round() as i32;
        // v296 Diagonal Fix: NEVER hard-zero minor-axis rounding when raw_dx/raw_dy==0 (eliminates 144Hz diagonal stutter!);
        // only guard against opposite-sign rounding artifact!
        if t_dx != 0.0 && ((sx as f32) * t_dx) < 0.0 {
            sx = 0;
        }
        if t_dy != 0.0 && ((sy as f32) * t_dy) < 0.0 {
            sy = 0;
        }
        // v259: No post-round hard-zeroing on active vertical input — keeps diagonal & upward swipes butter-smooth!
        // Cold-start sub-pixel ignition ONLY on the first micro-move frame in the same direction as finger!
        if !sl.moved_once && sx == 0 && sy == 0 {
            if sl.accum_x.abs() >= sl.accum_y.abs() && t_dx != 0.0 && (sl.accum_x * t_dx) > 0.0 && sl.accum_x.abs() >= 0.35 {
                sx = if t_dx > 0.0 { 1 } else { -1 };
            } else if t_dy != 0.0 && (sl.accum_y * t_dy) > 0.0 && sl.accum_y.abs() >= 0.35 {
                sy = if t_dy > 0.0 { 1 } else { -1 };
            }
        }
        sl.accum_x -= sx as f32;
        sl.accum_y -= sy as f32;

        // v242 Angle-Preserving 4% Soft-Edge Cushion: scales BOTH axes identically near screen bezel so aim NEVER bends upward!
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
            let prev_emit_dx = sl.last_dx;
            let prev_emit_dy = sl.last_dy;
            sl.last_speed = raw_mag;
            sl.last_spd_s = raw_spd_s;
            sl.last_dx = t_dx;
            sl.last_dy = t_dy;
            sl.last_emit_ms = now_ms;
            sl.need_pause_brake = cfg.hard_brake && raw_mag >= (0.8 * cs);

            dec.should_emit = true;
            dec.step_x = nx - sl.virt_x;
            dec.step_y = ny - sl.virt_y;
            dec.fired_jerk = fired_jerk || is_launch;
            // v271 Missed-Frame-Only Sub-Chunking:
            // Normal 90-240Hz flicks stay 1 clean atomic SYN_REPORT (eliminates 0.02ms VelocityTracker spikes!).
            // Only genuinely giant missed-frame jumps (>= 48*cs AND dt >= 12ms) split cleanly into 2 halves.
            // v297 Zero-Teleport Atomic Inject: Always 1 clean SYN_REPORT per hardware frame
            // (eliminates 0-microsecond double-SYN VelocityTracker spikes in Android InputReader!)
            dec.sub_chunks = 1;

            if is_hard_decel || is_fast_reversal {
                // v260: On fast left<->right reversal, ONLY reset the reversing axis!
                // NEVER wipe the perpendicular vertical accumulator (eliminates vertical stutter on rapid L-R swipes!).
                sl.need_pause_brake = false;
                if is_fast_reversal {
                    let rev_x = (t_dx * prev_emit_dx) < 0.0;
                    let rev_y = (t_dy * prev_emit_dy) < 0.0;
                    if rev_x {
                        sl.accum_x = 0.0;
                        sl.inertia_vx = 0.0;
                        sl.ema_vx = 0.0;
                        sl.lead_debt_x = 0.0;
                    }
                    if rev_y {
                        sl.accum_y = 0.0;
                        sl.inertia_vy = 0.0;
                        sl.ema_vy = 0.0;
                        sl.lead_debt_y = 0.0;
                    }
                    if !rev_x && !rev_y {
                        sl.inertia_vx = 0.0;
                        sl.inertia_vy = 0.0;
                        sl.ema_vx = 0.0;
                        sl.ema_vy = 0.0;
                        sl.lead_debt_x = 0.0;
                        sl.lead_debt_y = 0.0;
                    }
                } else {
                    // v271: On hard decel, preserve tracked braking ema_vx/vy (never snap to 0.0 -> zero tail bounce!)
                    sl.inertia_vx = 0.0;
                    sl.inertia_vy = 0.0;
                    sl.lead_debt_x = 0.0;
                    sl.lead_debt_y = 0.0;
                }
                sl.boost_ema = 0.0;
                sl.pred_debt_x = 0.0;
                sl.pred_debt_y = 0.0;
                sl.micro_debt_x = 0.0;
                sl.micro_debt_y = 0.0;
                let _ = drain_kalman_residual(sl);
                if !is_surgical_adapt && is_hard_decel && cfg.settle_ms > 0 {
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
    now_ms: i64,
) -> Option<(i32, i32)> {
    let cs = dev.coord_scale.max(0.5);
    let (k_rx, k_ry) = drain_kalman_residual(sl);
    let mut rem_x = sl.accum_x + k_rx * 0.50;
    let mut rem_y = sl.accum_y + k_ry * 0.50;
    let recently_moving = sl.last_hw_move_ms > 0 && (now_ms - sl.last_hw_move_ms) <= 24;
    let _ = strict_1x;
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

    // v273 Bugfix: Never emit a phantom jump when lifting a stationary finger or > 1.5*cs on lift!
    if !recently_moving {
        return None;
    }
    let max_lift_step = 1.5 * cs;
    rem_x = clamp_f(rem_x, -max_lift_step, max_lift_step);
    rem_y = clamp_f(rem_y, -max_lift_step, max_lift_step);

    if rem_x.abs() > rem_y.abs() * 2.5 {
        rem_y = 0.0;
    } else if rem_y.abs() > rem_x.abs() * 2.5 {
        rem_x = 0.0;
    }
    if rem_x.abs() < (0.75 * cs) && rem_y.abs() < (0.75 * cs) {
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
