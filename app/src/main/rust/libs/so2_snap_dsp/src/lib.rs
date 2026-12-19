use so2_evdev::{clamp_f, clamp_i, SlotState, TouchDevice};
use so2_ipc_cfg::RelayTuningConfig;
use so2_input_envelope::breathe_contact_aux;
use so2_kalman_stab::drain_kalman_residual;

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

struct FlickSpec {
    max_flick_px: f32,
    max_flick_ms: i64,
    flick_enter_spd: f32,
    flick_exit_spd: f32,
    cone_deg: f32,
    use_custom_gain: bool,
}

#[inline]
fn resolve_spec(cfg: &RelayTuningConfig) -> FlickSpec {
    match cfg.preset_id {
        // 1: БРИТВА • ТЕЛЕПОРТ — цельный флик-телепорт в момент завершения флика (0% ускорения, 0 фиксации)
        1 => {
            let max_px = if cfg.chunk_px >= 2.0 { clamp_f(cfg.chunk_px, 40.0, 260.0) } else { 240.0 };
            FlickSpec {
                max_flick_px: max_px,
                max_flick_ms: 46,
                flick_enter_spd: 260.0,
                flick_exit_spd: 175.0,
                cone_deg: cfg.snap_deg.max(7.0).min(11.0),
                use_custom_gain: false,
            }
        }
        // 3: ЛИПКИЙ ХЕДШОТ — чистый флик-телепорт + ровная горизонталь на флике, 0 фиксации после
        3 => {
            let max_px = if cfg.chunk_px >= 2.0 { clamp_f(cfg.chunk_px, 40.0, 260.0) } else { 160.0 };
            FlickSpec {
                max_flick_px: max_px,
                max_flick_ms: 38,
                flick_enter_spd: 300.0,
                flick_exit_spd: 195.0,
                cone_deg: cfg.snap_deg.max(9.0).min(12.0),
                use_custom_gain: false,
            }
        }
        // 4: КИБЕРСПОРТ • ROG — срабатывает только на самых резких фликах, максимум свободы на переводках
        4 => {
            let max_px = if cfg.chunk_px >= 2.0 { clamp_f(cfg.chunk_px, 40.0, 260.0) } else { 140.0 };
            FlickSpec {
                max_flick_px: max_px,
                max_flick_ms: 34,
                flick_enter_spd: 350.0,
                flick_exit_spd: 215.0,
                cone_deg: cfg.snap_deg.max(5.0).min(9.0),
                use_custom_gain: false,
            }
        }
        // 5: АВТОПОДБОР — 180 px на 100% (ползунок 0..200% -> 80..260 px и чувствительность входа во флик)
        5 => {
            let max_px = if cfg.chunk_px >= 2.0 { clamp_f(cfg.chunk_px, 40.0, 260.0) } else { 180.0 };
            let t = clamp_f((max_px - 80.0) / 180.0, 0.0, 1.0);
            FlickSpec {
                max_flick_px: max_px,
                max_flick_ms: 36 + (t * 10.0) as i64,
                flick_enter_spd: 360.0 - t * 110.0,
                flick_exit_spd: 215.0 - t * 40.0,
                cone_deg: cfg.snap_deg.max(7.0).min(10.0),
                use_custom_gain: false,
            }
        }
        // 6: СВОЙ КОНФИГ — chunk_px = 0 выключает флик-куски (чистый 1:1), 2..260 = потолок цельного флика
        _ => {
            let max_px = clamp_f(cfg.chunk_px, 0.0, 260.0);
            let t = clamp_f((max_px - 40.0) / 220.0, 0.0, 1.0);
            FlickSpec {
                max_flick_px: max_px,
                max_flick_ms: 34 + (t * 12.0) as i64,
                flick_enter_spd: 360.0 - t * 110.0,
                flick_exit_spd: 210.0 - t * 35.0,
                cone_deg: clamp_f(cfg.snap_deg, 0.0, 12.0),
                use_custom_gain: true,
            }
        }
    }
}

#[inline]
pub fn shape_axis_and_deadzone(
    raw_dx: f32,
    raw_dy: f32,
    effective_dz: f32,
    _cfg: &RelayTuningConfig,
    _cs: f32,
    _swapped_hv_screen: bool,
    _v_level_scale: f32,
) -> (f32, f32) {
    let mag = (raw_dx * raw_dx + raw_dy * raw_dy).sqrt();
    if mag < effective_dz {
        (0.0, 0.0)
    } else {
        (raw_dx, raw_dy)
    }
}

/// End-of-Flick Atomic Teleport DSP for Standoff 2:
/// - Normal tracking, micro-aim, spray control & smooth transfers: 0 ms pure 1:1 linear (0% accel, 0 chunk stutter)
/// - Fast flicks (>= flick_enter_spd & >= 3px/pkt): silently captures the entire flick stroke
/// - Flick completion (deceleration on target, direction change/transfer, 10-14ms stop timer, finger lift, or 180° cap):
///   emits ONE single atomic SYN_REPORT teleport jump for the whole flick (exact 1.00x distance)
///   and IMMEDIATELY returns to 0 ms 1:1 mode with ZERO post-flick fixation!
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
    let spec = resolve_spec(cfg);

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

    // Block only impossible hardware EMI spikes
    if cfg.spike_filter {
        let short_span = (dev.max_x - dev.min_x).min(dev.max_y - dev.min_y) as f32;
        let spike_limit = (short_span / 5.0).max(180.0 * cs);
        if raw_mag > spike_limit && sl.last_speed < (raw_mag * 0.40) {
            dec.blocked_spike = true;
            return dec;
        }
    }

    // Hard-zero ALL acceleration, inertia, hard-brake, and post-flick fixation states
    sl.tap_lock_broken = true;
    sl.anchor_broken = true;
    sl.pending_hard_brake = false;
    sl.need_pause_brake = false;
    sl.brake_until_ms = 0;
    sl.settle_until_ms = 0;
    sl.lead_debt_x = 0.0;
    sl.lead_debt_y = 0.0;
    sl.pred_debt_x = 0.0;
    sl.pred_debt_y = 0.0;
    sl.micro_debt_x = 0.0;
    sl.micro_debt_y = 0.0;
    sl.noise_acc_x = 0.0;
    sl.noise_acc_y = 0.0;
    sl.inertia_vx = 0.0;
    sl.inertia_vy = 0.0;

    let natural_landscape = (dev.max_x - dev.min_x) > (dev.max_y - dev.min_y);
    let swapped = if natural_landscape { false } else { (surface_rot & 1) == 1 };

    let mut t_dx = raw_dx as f32;
    let mut t_dy = raw_dy as f32;

    if spec.use_custom_gain {
        let gx = clamp_f(cfg.gain * cfg.gain_x, 0.50, 1.90);
        let gy = clamp_f(cfg.gain * cfg.gain_y, 0.50, 1.90);
        if swapped {
            t_dy *= gx;
            t_dx *= gy;
        } else {
            t_dx *= gx;
            t_dy *= gy;
        }
    }

    let cur_mag = (t_dx * t_dx + t_dy * t_dy).sqrt();
    let ema_spd = if !sl.moved_once || sl.last_hw_move_us == 0 {
        raw_spd_s
    } else {
        sl.last_spd_s * 0.45 + raw_spd_s * 0.55
    };
    sl.last_spd_s = ema_spd;

    breathe_contact_aux(sl, dev, now_ms);
    sl.last_hw_move_ms = now_ms;
    sl.last_hw_move_us = sample_us;

    let max_flick_px = spec.max_flick_px * cs;
    let flick_enabled = max_flick_px >= (20.0 * cs);

    let mut fired_flick_teleport = false;

    if flick_enabled {
        let in_flick = sl.settle_start_ms > 0;

        if !in_flick {
            // Enter flick-capture ONLY on real fast flicks (both high speed AND >= 3px packet so 240Hz 1-2px micro-aim stays 0ms 1:1!)
            let start_flick = raw_spd_s >= spec.flick_enter_spd
                && raw_mag >= (3.0 * cs)
                && ema_spd >= (spec.flick_enter_spd * 0.85);

            if start_flick {
                sl.settle_start_ms = now_ms;
                sl.boost_ema = ema_spd.max(raw_spd_s);
                if cur_mag > 1e-4 {
                    sl.smooth_dir_x = t_dx / cur_mag;
                    sl.smooth_dir_y = t_dy / cur_mag;
                }
                sl.accum_x += t_dx;
                sl.accum_y += t_dy;
                sl.prev_speed = sl.last_speed;
                sl.last_speed = raw_mag;
                sl.last_dx = t_dx;
                sl.last_dy = t_dy;
                return dec;
            }
            // Otherwise: normal 0ms 1:1 linear tracking / micro-aim / spray / transfer!
            sl.accum_x += t_dx;
            sl.accum_y += t_dy;
        } else {
            // Currently capturing a fast flick -> check if the flick just FINISHED!
            sl.accum_x += t_dx;
            sl.accum_y += t_dy;

            let peak_spd = sl.boost_ema.max(ema_spd);
            sl.boost_ema = peak_spd;

            let acc_mag = (sl.accum_x * sl.accum_x + sl.accum_y * sl.accum_y).sqrt();
            let flick_age_ms = now_ms - sl.settle_start_ms;

            let dir_changed = if cur_mag >= (1.5 * cs) && (sl.smooth_dir_x != 0.0 || sl.smooth_dir_y != 0.0) {
                let dot = (t_dx * sl.smooth_dir_x + t_dy * sl.smooth_dir_y) / cur_mag;
                dot < 0.35
            } else {
                false
            };

            let decel_finished = ema_spd < (peak_spd * 0.48) || raw_spd_s < spec.flick_exit_spd;
            let time_cap_hit = flick_age_ms >= spec.max_flick_ms;
            let dist_cap_hit = acc_mag >= max_flick_px;

            if !decel_finished && !dir_changed && !time_cap_hit && !dist_cap_hit {
                // Flick still in flight -> stay silent so crosshair teleports cleanly at the end!
                sl.prev_speed = sl.last_speed;
                sl.last_speed = raw_mag;
                sl.last_dx = t_dx;
                sl.last_dy = t_dy;
                return dec;
            }

            // FLICK COMPLETED -> fire ONE atomic teleport chunk for the full accumulated flick,
            // then immediately clear flick state (ZERO post-flick fixation -> instant transfers!)
            sl.settle_start_ms = 0;
            sl.boost_ema = 0.0;
            sl.smooth_dir_x = 0.0;
            sl.smooth_dir_y = 0.0;
            fired_flick_teleport = true;

            // Gentle head-line wobble trim ONLY on clean horizontal flicks (never fights diagonal/balcony/spray)
            if spec.cone_deg > 0.5 && acc_mag >= (14.0 * cs) {
                let (ah, av) = if swapped { (sl.accum_y.abs(), sl.accum_x.abs()) } else { (sl.accum_x.abs(), sl.accum_y.abs()) };
                if ah > av && av <= (12.0 * cs) && av.atan2(ah).to_degrees() <= spec.cone_deg {
                    if swapped {
                        sl.accum_x *= 0.25;
                    } else {
                        sl.accum_y *= 0.25;
                    }
                }
            }
        }
    } else {
        sl.accum_x += t_dx;
        sl.accum_y += t_dy;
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
        sl.last_dx = t_dx;
        sl.last_dy = t_dy;
        sl.last_emit_ms = now_ms;

        dec.should_emit = true;
        dec.step_x = nx - sl.virt_x;
        dec.step_y = ny - sl.virt_y;
        dec.fired_jerk = fired_flick_teleport;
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
    // Finger lifted right at the end of a flick -> fire the complete flick in ONE atomic jump!
    let rem_x = clamp_f(sl.accum_x, -320.0 * cs, 320.0 * cs);
    let rem_y = clamp_f(sl.accum_y, -320.0 * cs, 320.0 * cs);
    let recently_moving = sl.last_hw_move_ms > 0 && (now_ms - sl.last_hw_move_ms) <= 55;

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
    sl.settle_start_ms = 0;
    sl.boost_ema = 0.0;
    sl.smooth_dir_x = 0.0;
    sl.smooth_dir_y = 0.0;
    sl.last_spd_s = 0.0;
    sl.slow_track_streak = 0;

    if !recently_moving || (rem_x.abs() < 0.5 && rem_y.abs() < 0.5) {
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
