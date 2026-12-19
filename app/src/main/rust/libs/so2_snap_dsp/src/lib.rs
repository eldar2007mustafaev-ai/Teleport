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

#[inline]
fn smoothstep_hermite(edge0: f32, edge1: f32, x: f32) -> f32 {
    if edge1 <= edge0 {
        return if x >= edge1 { 1.0 } else { 0.0 };
    }
    let u = clamp_f((x - edge0) / (edge1 - edge0), 0.0, 1.0);
    u * u * (3.0 - 2.0 * u)
}

struct LiveChunkSpec {
    chunk_px: f32,
    chunk_min_spd: f32,
    max_hold_ms: i64,
    cone_deg: f32,
    axis_pull: f32,
    use_custom_gain: bool,
}

#[inline]
fn resolve_spec(cfg: &RelayTuningConfig) -> LiveChunkSpec {
    match cfg.preset_id {
        // 1: БРИТВА • ТЕЛЕПОРТ — чёткие куски 22 px на свайпах, 0% ускорения, живой микроаим
        1 => {
            let c = if cfg.chunk_px >= 2.0 { clamp_f(cfg.chunk_px, 6.0, 60.0) } else { 22.0 };
            LiveChunkSpec {
                chunk_px: c,
                chunk_min_spd: 130.0,
                max_hold_ms: 15,
                cone_deg: cfg.snap_deg.max(10.0).min(13.0),
                axis_pull: 0.62,
                use_custom_gain: false,
            }
        }
        // 3: ЛИПКИЙ ХЕДШОТ — куски 15 px + мягкое удержание горизонтали без залипания
        3 => {
            let c = if cfg.chunk_px >= 2.0 { clamp_f(cfg.chunk_px, 6.0, 60.0) } else { 15.0 };
            LiveChunkSpec {
                chunk_px: c,
                chunk_min_spd: 145.0,
                max_hold_ms: 14,
                cone_deg: cfg.snap_deg.max(12.0).min(14.0),
                axis_pull: 0.68,
                use_custom_gain: false,
            }
        }
        // 4: КИБЕРСПОРТ • ROG — лёгкие быстрые куски 12 px, свободный перевод
        4 => {
            let c = if cfg.chunk_px >= 2.0 { clamp_f(cfg.chunk_px, 4.0, 60.0) } else { 12.0 };
            LiveChunkSpec {
                chunk_px: c,
                chunk_min_spd: 155.0,
                max_hold_ms: 12,
                cone_deg: cfg.snap_deg.max(8.0).min(11.0),
                axis_pull: 0.48,
                use_custom_gain: false,
            }
        }
        // 5: АВТОПОДБОР — 18 px на 100% (6..30 px от ползунка), 0% ускорения
        5 => {
            let c = if cfg.chunk_px >= 2.0 { clamp_f(cfg.chunk_px, 6.0, 60.0) } else { 18.0 };
            LiveChunkSpec {
                chunk_px: c,
                chunk_min_spd: 140.0,
                max_hold_ms: 14,
                cone_deg: cfg.snap_deg.max(10.0).min(13.0),
                axis_pull: 0.58,
                use_custom_gain: false,
            }
        }
        // 6: СВОЙ КОНФИГ — точный размер кусков 0..60 px с ползунка, 0% ускорения
        _ => {
            let c = clamp_f(cfg.chunk_px, 0.0, 60.0);
            LiveChunkSpec {
                chunk_px: c,
                chunk_min_spd: 135.0,
                max_hold_ms: 14,
                cone_deg: clamp_f(cfg.snap_deg, 0.0, 14.0),
                axis_pull: clamp_f(cfg.axis_lock_factor * 1.4, 0.0, 0.70),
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
    cfg: &RelayTuningConfig,
    cs: f32,
    swapped_hv_screen: bool,
    v_level_scale: f32,
) -> (f32, f32) {
    let mag = (raw_dx * raw_dx + raw_dy * raw_dy).sqrt();
    if mag < effective_dz {
        return (0.0, 0.0);
    }
    let spec = resolve_spec(cfg);
    let (h, mut v) = if swapped_hv_screen { (raw_dy, raw_dx) } else { (raw_dx, raw_dy) };
    let ah = h.abs();
    let av = v.abs();

    // Soft horizontal stabilization only on clean horizontal sweeps; never locks diagonal/vertical transfers
    if spec.cone_deg > 0.5 && spec.axis_pull > 0.01 && v_level_scale > 0.05 && ah > av && ah >= (1.2 * cs) {
        let deg = av.atan2(ah).to_degrees();
        if deg <= spec.cone_deg {
            let u = clamp_f(deg / spec.cone_deg, 0.0, 1.0);
            let bell = 1.0 - smoothstep_hermite(0.35, 1.0, u);
            let pull = clamp_f(bell * spec.axis_pull * v_level_scale, 0.0, 0.70);
            v -= v * pull;
        }
    }

    if swapped_hv_screen { (v, h) } else { (h, v) }
}

/// Always-Responsive 1:1 Linear Sensitivity + Crisp Active-Swipe Teleport Chunks:
/// - ZERO acceleration (1.00x linear at all speeds)
/// - ZERO heavy stop / ZERO post-flick lockup
/// - Micro-aim, start of motion, reversals & slow tracking emit immediately (1:1)
/// - Active swipes/flicks pack into crisp quantized `chunk_px` jumps capped at <= 15 ms hold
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

    // Strictly zero all acceleration, inertia, hard-brake, and settle-lock states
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
    sl.boost_ema = 0.0;

    let natural_landscape = (dev.max_x - dev.min_x) > (dev.max_y - dev.min_y);
    let swapped = if natural_landscape { false } else { (surface_rot & 1) == 1 };

    let v_raw = if swapped { raw_dx as f32 } else { raw_dy as f32 };
    let h_raw = if swapped { raw_dy as f32 } else { raw_dx as f32 };
    let diag_ratio = if h_raw.abs() > 0.1 { v_raw.abs() / h_raw.abs() } else { 1.0 };

    if v_raw == 0.0 || (h_raw.abs() >= (1.5 * cs) && diag_ratio <= 0.30) {
        sl.v_intent_accum *= (-dt_sec / 0.014_f32).exp();
    } else if sl.v_intent_accum == 0.0 || (v_raw * sl.v_intent_accum) > 0.0 {
        sl.v_intent_accum = clamp_f(sl.v_intent_accum + v_raw, -24.0 * cs, 24.0 * cs);
    } else {
        sl.v_intent_accum = v_raw * 0.5;
    }

    // Immediate vertical release on recoil control or diagonal transfer
    let diag_rel = smoothstep_hermite(0.22, 0.42, diag_ratio);
    let v_rel = smoothstep_hermite(3.5 * cs, 9.0 * cs, sl.v_intent_accum.abs()).max(diag_rel);
    let v_level_scale = 1.0 - v_rel;

    let (mut t_dx, mut t_dy) = shape_axis_and_deadzone(
        raw_dx as f32,
        raw_dy as f32,
        0.0,
        cfg,
        cs,
        swapped,
        v_level_scale,
    );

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
    let prev_mag = (sl.last_dx * sl.last_dx + sl.last_dy * sl.last_dy).sqrt();
    let is_reversal = sl.moved_once
        && cur_mag >= (0.75 * cs)
        && prev_mag >= (0.75 * cs)
        && ((t_dx * sl.last_dx + t_dy * sl.last_dy) / (cur_mag * prev_mag)) < -0.25;

    // Smooth speed estimate (for switching between instant 1:1 micro-aim and crisp swipe chunks)
    let ema_spd = if !sl.moved_once || sl.last_hw_move_us == 0 || is_reversal {
        raw_spd_s
    } else {
        sl.last_spd_s * 0.55 + raw_spd_s * 0.45
    };
    sl.last_spd_s = ema_spd;

    breathe_contact_aux(sl, dev, now_ms);
    sl.last_hw_move_ms = now_ms;
    sl.last_hw_move_us = sample_us;

    sl.accum_x += t_dx;
    sl.accum_y += t_dy;

    let chunk_target = if spec.chunk_px >= 2.0 {
        spec.chunk_px * cs
    } else if cfg.crisp_chunk_mode && razor_chunk_px >= (2.0 * cs) {
        razor_chunk_px.min(60.0 * cs)
    } else {
        0.0
    };

    let acc_mag = (sl.accum_x * sl.accum_x + sl.accum_y * sl.accum_y).sqrt();
    let held_ms = if sl.last_emit_ms > 0 { now_ms - sl.last_emit_ms } else { 999 };

    // Key rule:
    // 1) First move, direction reversal, slow micro-aim (< chunk_min_spd), or hold timeout (>= max_hold_ms)
    //    -> EMIT IMMEDIATELY 1:1! Crosshair ALWAYS responds to every movement and NEVER stalls after a flick!
    // 2) Active swipe/flick (>= chunk_min_spd)
    //    -> Pack into crisp quantized `chunk_target` steps (emits whole chunk in 1 frame, keeps remainder)!
    let is_active_swipe = sl.moved_once
        && !is_reversal
        && chunk_target >= (2.0 * cs)
        && ema_spd >= spec.chunk_min_spd;

    let mut emit_fx = sl.accum_x;
    let mut emit_fy = sl.accum_y;
    let mut chunk_fired = false;

    if is_active_swipe {
        if acc_mag >= chunk_target {
            // Crisp quantized chunk jump (exact 1:1 remainder stays in accum for the next chunk)
            let steps = (acc_mag / chunk_target).floor().max(1.0);
            let jump = (steps * chunk_target).min(acc_mag);
            emit_fx = (sl.accum_x / acc_mag) * jump;
            emit_fy = (sl.accum_y / acc_mag) * jump;
            chunk_fired = true;
        } else if held_ms < spec.max_hold_ms {
            // Brief pack window (<= 14-15 ms) to form the next crisp chunk
            sl.prev_speed = sl.last_speed;
            sl.last_speed = raw_mag;
            sl.last_dx = t_dx;
            sl.last_dy = t_dy;
            return dec;
        }
        // If held_ms >= max_hold_ms: fall through and flush immediately so crosshair never stalls!
    }

    let sx = emit_fx.round() as i32;
    let sy = emit_fy.round() as i32;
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
        dec.fired_jerk = chunk_fired;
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
    // Flush full buffered remainder on finger lift so short flicks land exact 1:1!
    let rem_x = clamp_f(sl.accum_x, -28.0 * cs, 28.0 * cs);
    let rem_y = clamp_f(sl.accum_y, -28.0 * cs, 28.0 * cs);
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
