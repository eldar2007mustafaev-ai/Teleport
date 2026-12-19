use so2_evdev::{clamp_f, clamp_i, SlotState, TouchDevice};
use so2_ipc_cfg::RelayTuningConfig;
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

struct FlickTailSpec {
    enabled: bool,
    enter_spd: f32,      // Real fast flick speed threshold (normal transfers stay 100% free 1:1!)
    exit_spd: f32,       // Speed drop that finishes the flick immediately
    min_runup_px: f32,   // Let flick start moving freely before capturing the final snap tail
    max_tail_ms: i64,    // Hard ceiling so crosshair NEVER feels stuck at one point
    max_tail_px: f32,    // Hard distance cap for 180° turns
    cooldown_ms: i64,    // Mandatory free 1:1 window right after flick -> zero transfer lockup!
    tremor_px: f32,      // Anti-shake threshold ONLY for oscillating back-and-forth sensor jitter
    cone_deg: f32,       // Light horizontal clean-up ONLY on clean horizontal flick landings
    use_custom_gain: bool,
}

#[inline]
fn resolve_spec(cfg: &RelayTuningConfig) -> FlickTailSpec {
    let slider = clamp_f(cfg.chunk_px, 0.0, 40.0);
    match cfg.preset_id {
        // 1: БРИТВА • ТЕЛЕПОРТ — чёткий телепорт-кусок в конце флика + полная свобода на переводках
        1 => {
            let s = if slider >= 1.0 { slider } else { 26.0 };
            let t = clamp_f(s / 40.0, 0.0, 1.0);
            FlickTailSpec {
                enabled: true,
                enter_spd: 1120.0 - t * 260.0,
                exit_spd: 520.0,
                min_runup_px: 16.0,
                max_tail_ms: 14 + (t * 14.0) as i64,
                max_tail_px: 95.0 + t * 85.0,
                cooldown_ms: 110,
                tremor_px: 1.25,
                cone_deg: 8.5,
                use_custom_gain: false,
            }
        }
        // 3: ЛИПКИЙ ХЕДШОТ — сверхчистая без тряски на голове + мягкий кусок в конце флика
        3 => {
            let s = if slider >= 1.0 { slider } else { 18.0 };
            let t = clamp_f(s / 40.0, 0.0, 1.0);
            FlickTailSpec {
                enabled: true,
                enter_spd: 1200.0 - t * 240.0,
                exit_spd: 560.0,
                min_runup_px: 18.0,
                max_tail_ms: 12 + (t * 12.0) as i64,
                max_tail_px: 85.0 + t * 75.0,
                cooldown_ms: 125,
                tremor_px: 1.45,
                cone_deg: 10.0,
                use_custom_gain: false,
            }
        }
        // 4: КИБЕРСПОРТ • ROG — срабатывает только на самых быстрых фликах, максимум свободы
        4 => {
            let s = if slider >= 1.0 { slider } else { 14.0 };
            let t = clamp_f(s / 40.0, 0.0, 1.0);
            FlickTailSpec {
                enabled: true,
                enter_spd: 1320.0 - t * 220.0,
                exit_spd: 620.0,
                min_runup_px: 20.0,
                max_tail_ms: 10 + (t * 10.0) as i64,
                max_tail_px: 75.0 + t * 65.0,
                cooldown_ms: 140,
                tremor_px: 1.15,
                cone_deg: 6.5,
                use_custom_gain: false,
            }
        }
        // 5: АВТОПОДБОР — 100% = эталонный баланс (20): свободно на переводках, 1 кусок в конце флика, 0 тряски
        5 => {
            let s = if slider >= 1.0 { slider } else { 20.0 };
            let t = clamp_f(s / 40.0, 0.0, 1.0);
            FlickTailSpec {
                enabled: true,
                enter_spd: 1220.0 - t * 320.0,
                exit_spd: 540.0,
                min_runup_px: 18.0,
                max_tail_ms: 12 + (t * 14.0) as i64,
                max_tail_px: 85.0 + t * 85.0,
                cooldown_ms: 120,
                tremor_px: 1.30,
                cone_deg: 8.5,
                use_custom_gain: false,
            }
        }
        // 6: СВОЙ КОНФИГ — chunk=0 чистый 1:1 без тряски, 1..40 сила куска в конце флика
        _ => {
            let t = clamp_f(slider / 40.0, 0.0, 1.0);
            FlickTailSpec {
                enabled: slider >= 1.0,
                enter_spd: 1320.0 - t * 440.0,
                exit_spd: 540.0,
                min_runup_px: 18.0,
                max_tail_ms: 10 + (t * 18.0) as i64,
                max_tail_px: 75.0 + t * 95.0,
                cooldown_ms: 120,
                tremor_px: 1.25,
                cone_deg: clamp_f(cfg.snap_deg, 0.0, 11.0),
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

/// Zero-Shake Free 1:1 Aim + Single End-of-Flick Teleport Chunk:
/// 1) Anti-shake damper kills ONLY oscillating <=1.3px back-and-forth sensor jitter (zero deadzone on real moves).
/// 2) Normal tracking, micro-aim, spray control & transfers (< 950-1250 px/s): 0 ms pure 1:1 free motion.
/// 3) Fast flick (>= enter_spd after >= 18px run-up): captures ONLY the final 12-26ms tail of the flick,
///    then emits ONE atomic teleport chunk when the flick finishes (decel, turn, 10ms pause, or lift).
/// 4) Mandatory 110-140ms post-flick cooldown guarantees instant, completely free transfers to the next target!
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
    _razor_chunk_px: f32,
    surface_rot: u8,
) -> SnapDecision {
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

    // Block impossible EMI spikes only
    if cfg.spike_filter {
        let short_span = (dev.max_x - dev.min_x).min(dev.max_y - dev.min_y) as f32;
        let spike_limit = (short_span / 5.0).max(180.0 * cs);
        if raw_mag > spike_limit && sl.last_speed < (raw_mag * 0.40) {
            dec.blocked_spike = true;
            return dec;
        }
    }

    // Zero all acceleration / inertia / hard-brake / lead states (keep sl.brake_until_ms as post-flick cooldown!)
    sl.tap_lock_broken = true;
    sl.anchor_broken = true;
    sl.pending_hard_brake = false;
    sl.need_pause_brake = false;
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

    // 1. Zero-lag Anti-Shake: suppress ONLY tiny oscillating back-and-forth sensor tremor (<= 1.3 px).
    //    Any real intentional movement in one direction passes 100% untouched (zero sticking!).
    if sl.settle_start_ms == 0 && raw_mag <= (spec.tremor_px * cs) {
        let prev_tmag = (sl.tremor_last_dx * sl.tremor_last_dx + sl.tremor_last_dy * sl.tremor_last_dy).sqrt();
        if prev_tmag > 0.01 && prev_tmag <= (spec.tremor_px * 1.5 * cs) {
            let dot = (t_dx * sl.tremor_last_dx + t_dy * sl.tremor_last_dy) / (raw_mag * prev_tmag).max(1e-4);
            if dot < -0.35 {
                // Pure 1px back-and-forth jitter -> absorb silently so screen never shakes!
                sl.tremor_last_dx = t_dx;
                sl.tremor_last_dy = t_dy;
                sl.last_hw_move_ms = now_ms;
                sl.last_hw_move_us = sample_us;
                return dec;
            }
        }
    }
    sl.tremor_last_dx = t_dx;
    sl.tremor_last_dy = t_dy;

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

    sl.last_hw_move_ms = now_ms;
    sl.last_hw_move_us = sample_us;

    let mut fired_end_flick = false;
    let in_cooldown = now_ms < sl.brake_until_ms;

    if spec.enabled && !in_cooldown {
        let in_flick_tail = sl.settle_start_ms > 0;

        if !in_flick_tail {
            // Count consecutive genuinely fast packets (>= enter_spd) & track flick run-up distance
            // Crosshair moves 100% FREELY during run-up -> NEVER feels stuck!
            let fast_pkt = raw_spd_s >= spec.enter_spd && raw_mag >= (4.0 * cs);
            if fast_pkt {
                sl.slow_track_streak = sl.slow_track_streak.saturating_add(1);
                sl.v_intent_accum = (sl.v_intent_accum + raw_mag).min(1000.0 * cs);
            } else {
                sl.slow_track_streak = 0;
                sl.v_intent_accum = 0.0;
            }

            // Enter end-of-flick tail capture ONLY after a real fast flick is confirmed
            // (2+ fast packets AND >= min_runup_px already moved freely!)
            if sl.slow_track_streak >= 2 && sl.v_intent_accum >= (spec.min_runup_px * cs) {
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

            // Normal free 1:1 tracking / transfer / micro-aim!
            sl.accum_x += t_dx;
            sl.accum_y += t_dy;
        } else {
            // Inside the short 12-26ms end-of-flick tail -> fire as ONE atomic chunk the moment flick finishes!
            sl.accum_x += t_dx;
            sl.accum_y += t_dy;

            let peak_spd = sl.boost_ema.max(ema_spd);
            sl.boost_ema = peak_spd;

            let acc_mag = (sl.accum_x * sl.accum_x + sl.accum_y * sl.accum_y).sqrt();
            let tail_age_ms = now_ms - sl.settle_start_ms;

            let dir_changed = if cur_mag >= (2.0 * cs) && (sl.smooth_dir_x != 0.0 || sl.smooth_dir_y != 0.0) {
                let dot = (t_dx * sl.smooth_dir_x + t_dy * sl.smooth_dir_y) / cur_mag;
                dot < 0.45
            } else {
                false
            };

            let decel_done = raw_spd_s < spec.exit_spd || ema_spd < (peak_spd * 0.52);
            let time_done = tail_age_ms >= spec.max_tail_ms;
            let dist_done = acc_mag >= (spec.max_tail_px * cs);

            if !decel_done && !dir_changed && !time_done && !dist_done {
                sl.prev_speed = sl.last_speed;
                sl.last_speed = raw_mag;
                sl.last_dx = t_dx;
                sl.last_dy = t_dy;
                return dec;
            }

            // FLICK FINISHED -> emit ONE atomic teleport chunk + activate 110-140ms FREE transfer cooldown!
            sl.settle_start_ms = 0;
            sl.boost_ema = 0.0;
            sl.smooth_dir_x = 0.0;
            sl.smooth_dir_y = 0.0;
            sl.slow_track_streak = 0;
            sl.v_intent_accum = 0.0;
            sl.brake_until_ms = now_ms + spec.cooldown_ms;
            fired_end_flick = true;

            // Gentle horizontal wobble trim ONLY on clean horizontal flick landings (never fights diagonal/balcony!)
            if spec.cone_deg > 0.5 && acc_mag >= (18.0 * cs) {
                let (ah, av) = if swapped { (sl.accum_y.abs(), sl.accum_x.abs()) } else { (sl.accum_x.abs(), sl.accum_y.abs()) };
                if ah > av && av <= (9.0 * cs) && av.atan2(ah).to_degrees() <= spec.cone_deg {
                    if swapped {
                        sl.accum_x *= 0.45;
                    } else {
                        sl.accum_y *= 0.45;
                    }
                }
            }
        }
    } else {
        // Cooldown active or chunk=0 -> 100% FREE 1:1 linear aim & instant transfers!
        sl.settle_start_ms = 0;
        sl.slow_track_streak = 0;
        sl.v_intent_accum = 0.0;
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
        dec.fired_jerk = fired_end_flick;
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
    let was_in_flick = sl.settle_start_ms > 0;
    let rem_x = clamp_f(sl.accum_x, -220.0 * cs, 220.0 * cs);
    let rem_y = clamp_f(sl.accum_y, -220.0 * cs, 220.0 * cs);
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
    sl.settle_start_ms = 0;
    sl.brake_until_ms = 0;
    sl.boost_ema = 0.0;
    sl.smooth_dir_x = 0.0;
    sl.smooth_dir_y = 0.0;
    sl.last_spd_s = 0.0;
    sl.slow_track_streak = 0;
    sl.v_intent_accum = 0.0;

    if !was_in_flick || !recently_moving || (rem_x.abs() < 0.5 && rem_y.abs() < 0.5) {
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
