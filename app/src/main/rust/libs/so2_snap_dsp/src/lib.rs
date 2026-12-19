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

struct ChunkSpec {
    chunk_h_px: f32,
    chunk_v_px: f32,
    cone_deg: f32,
    use_custom_gain: bool,
}

#[inline]
fn resolve_chunk_spec(cfg: &RelayTuningConfig) -> ChunkSpec {
    match cfg.preset_id {
        // 1: БРИТВА • ТЕЛЕПОРТ — крупные жёсткие куски (64 px по умолчанию, 0% ускорения)
        1 => {
            let c = if cfg.chunk_px >= 2.0 { clamp_f(cfg.chunk_px, 16.0, 120.0) } else { 64.0 };
            ChunkSpec {
                chunk_h_px: c,
                chunk_v_px: clamp_f(c * 0.48, 12.0, 56.0),
                cone_deg: cfg.snap_deg.max(13.0).min(15.0),
                use_custom_gain: false,
            }
        }
        // 3: ЛИПКИЙ ХЕДШОТ — плотные куски (44 px) + жёсткая линия головы 15° (0% ускорения)
        3 => {
            let c = if cfg.chunk_px >= 2.0 { clamp_f(cfg.chunk_px, 14.0, 120.0) } else { 44.0 };
            ChunkSpec {
                chunk_h_px: c,
                chunk_v_px: clamp_f(c * 0.55, 12.0, 56.0),
                cone_deg: cfg.snap_deg.max(14.5).min(15.0),
                use_custom_gain: false,
            }
        }
        // 4: КИБЕРСПОРТ • ROG — средние быстрые куски (36 px, 0% ускорения)
        4 => {
            let c = if cfg.chunk_px >= 2.0 { clamp_f(cfg.chunk_px, 12.0, 120.0) } else { 36.0 };
            ChunkSpec {
                chunk_h_px: c,
                chunk_v_px: clamp_f(c * 0.48, 10.0, 48.0),
                cone_deg: cfg.snap_deg.max(11.0).min(15.0),
                use_custom_gain: false,
            }
        }
        // 5: АВТОПОДБОР — эталонные куски как на video_2 (56 px на 100%, 24..88 px от ползунка, 0% ускорения)
        5 => {
            let c = if cfg.chunk_px >= 2.0 { clamp_f(cfg.chunk_px, 16.0, 120.0) } else { 56.0 };
            ChunkSpec {
                chunk_h_px: c,
                chunk_v_px: clamp_f(c * 0.48, 12.0, 52.0),
                cone_deg: cfg.snap_deg.max(13.5).min(15.0),
                use_custom_gain: false,
            }
        }
        // 6: СВОЙ КОНФИГ — точный размер кусков 0..120 px с ползунка (0% ускорения)
        _ => {
            let c = clamp_f(cfg.chunk_px, 0.0, 120.0);
            ChunkSpec {
                chunk_h_px: c,
                chunk_v_px: if c >= 2.0 { clamp_f(c * 0.48, 8.0, 60.0) } else { 0.0 },
                cone_deg: clamp_f(cfg.snap_deg, 0.0, 15.0),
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

/// Pure Zero-Acceleration Quantized Teleport Chunks:
/// - ZERO acceleration (strict 1.00x linear distance)
/// - ZERO micro-chunk jitter / ZERO timer leaks
/// - Crosshair stays completely frozen until cumulative finger travel hits `chunk_h` (or `chunk_v`)
/// - Emits exact whole-chunk atomic jumps in a single SYN_REPORT; snaps horizontal chunks flat within `cone_deg`
#[inline]
pub fn process_razor_delta(
    sl: &mut SlotState,
    dev: &TouchDevice,
    cfg: &RelayTuningConfig,
    raw_dx: i32,
    raw_dy: i32,
    now_ms: i64,
    sample_us: i64,
    _hw_interval_ms: f32,
    razor_chunk_px: f32,
    surface_rot: u8,
) -> SnapDecision {
    let mut dec = SnapDecision::default();
    if raw_dx == 0 && raw_dy == 0 {
        return dec;
    }

    let cs = dev.coord_scale.max(0.5);
    let raw_mag = ((raw_dx * raw_dx + raw_dy * raw_dy) as f32).sqrt();
    let spec = resolve_chunk_spec(cfg);
    sl.total_travel_px = (sl.total_travel_px + raw_mag).min(100_000.0);

    // Block impossible hardware EMI spikes only
    if cfg.spike_filter {
        let short_span = (dev.max_x - dev.min_x).min(dev.max_y - dev.min_y) as f32;
        let spike_limit = (short_span / 5.0).max(180.0 * cs);
        if raw_mag > spike_limit && sl.last_speed < (raw_mag * 0.40) {
            dec.blocked_spike = true;
            return dec;
        }
    }

    // Zero all acceleration / inertia / settle / lead states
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

    breathe_contact_aux(sl, dev, now_ms);
    sl.last_hw_move_ms = now_ms;
    sl.last_hw_move_us = sample_us;

    // Pure algebraic accumulation — NEVER wiped by 1px sensor jitter!
    sl.accum_x += t_dx;
    sl.accum_y += t_dy;

    let chunk_h = if spec.chunk_h_px >= 2.0 {
        spec.chunk_h_px * cs
    } else if cfg.crisp_chunk_mode && razor_chunk_px >= (2.0 * cs) {
        razor_chunk_px.min(120.0 * cs)
    } else {
        0.0
    };

    let mut emit_fx = sl.accum_x;
    let mut emit_fy = sl.accum_y;
    let mut chunk_fired = false;

    if chunk_h >= (2.0 * cs) {
        let chunk_v = if spec.chunk_v_px >= 2.0 {
            spec.chunk_v_px * cs
        } else {
            (chunk_h * 0.48).max(10.0 * cs)
        };

        let (acc_h, acc_v) = if swapped { (sl.accum_y, sl.accum_x) } else { (sl.accum_x, sl.accum_y) };
        let abs_h = acc_h.abs();
        let abs_v = acc_v.abs();

        let hit_h = abs_h >= chunk_h;
        let hit_v = abs_v >= chunk_v;

        if !hit_h && !hit_v {
            // Completely frozen until full chunk threshold is reached!
            sl.prev_speed = sl.last_speed;
            sl.last_speed = raw_mag;
            sl.last_dx = t_dx;
            sl.last_dy = t_dy;
            return dec;
        }

        let eh = if hit_h {
            let steps_h = (abs_h / chunk_h).floor().max(1.0);
            (steps_h * chunk_h).copysign(acc_h)
        } else {
            0.0
        };

        // On horizontal chunk jump within head-line cone, drop vertical wobble cleanly to 0
        let ev = if hit_h && !hit_v {
            let deg = abs_v.atan2(abs_h).to_degrees();
            if spec.cone_deg > 0.5 && deg <= spec.cone_deg {
                if swapped { sl.accum_x = 0.0; } else { sl.accum_y = 0.0; }
            }
            0.0
        } else if hit_v {
            let steps_v = (abs_v / chunk_v).floor().max(1.0);
            (steps_v * chunk_v).copysign(acc_v)
        } else {
            0.0
        };

        if swapped {
            emit_fy = eh;
            emit_fx = ev;
        } else {
            emit_fx = eh;
            emit_fy = ev;
        }
        chunk_fired = true;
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
    let _ = (dev, strict_1x, now_ms);
    let _ = drain_kalman_residual(sl);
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
    None
}
