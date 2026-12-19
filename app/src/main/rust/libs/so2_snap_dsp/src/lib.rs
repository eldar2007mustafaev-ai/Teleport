use so2_evdev::{clamp_f, clamp_i, SlotState, TouchDevice};
use so2_ipc_cfg::RelayTuningConfig;
use so2_input_envelope::breathe_contact_aux;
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

struct ChunkSpec {
    chunk_h_px: f32,
    chunk_v_px: f32,
    micro_chunk_px: f32,
    micro_hold_ms: i64,
    cone_deg: f32,
    axis_max_pull: f32,
    v_flat_cut_px: f32,
    recoil_rel_lo: f32,
    recoil_rel_hi: f32,
    diag_lo: f32,
    diag_hi: f32,
    use_custom_gain: bool,
    deadzone_px: f32,
}

#[inline]
fn resolve_chunk_spec(cfg: &RelayTuningConfig) -> ChunkSpec {
    match cfg.preset_id {
        // 1: БРИТВА • ТЕЛЕПОРТ — жёсткие чёткие куски (по умолчанию 22 px, или с ползунка) • 0% ускорения
        1 => {
            let c = if cfg.chunk_px >= 2.0 { clamp_f(cfg.chunk_px, 6.0, 40.0) } else { 22.0 };
            ChunkSpec {
                chunk_h_px: c,
                chunk_v_px: clamp_f(c * 0.58, 5.0, 22.0),
                micro_chunk_px: clamp_f(c * 0.36, 4.5, 9.0),
                micro_hold_ms: 44,
                cone_deg: cfg.snap_deg.max(13.0).min(15.0),
                axis_max_pull: 0.94,
                v_flat_cut_px: 4.0,
                recoil_rel_lo: 5.0,
                recoil_rel_hi: 13.0,
                diag_lo: 0.30,
                diag_hi: 0.54,
                use_custom_gain: false,
                deadzone_px: 0.0,
            }
        }
        // 3: ЛИПКИЙ ХЕДШОТ — плотные куски (16 px) + макс. ровная линия головы (15°) • 0% ускорения
        3 => {
            let c = if cfg.chunk_px >= 2.0 { clamp_f(cfg.chunk_px, 6.0, 40.0) } else { 16.0 };
            ChunkSpec {
                chunk_h_px: c,
                chunk_v_px: clamp_f(c * 0.65, 5.5, 22.0),
                micro_chunk_px: clamp_f(c * 0.34, 4.0, 7.5),
                micro_hold_ms: 48,
                cone_deg: cfg.snap_deg.max(14.5).min(15.0),
                axis_max_pull: 0.96,
                v_flat_cut_px: 4.6,
                recoil_rel_lo: 5.8,
                recoil_rel_hi: 14.5,
                diag_lo: 0.34,
                diag_hi: 0.58,
                use_custom_gain: false,
                deadzone_px: 0.0,
            }
        }
        // 4: КИБЕРСПОРТ • ROG — лёгкие быстрые куски (14 px) • 0% ускорения
        4 => {
            let c = if cfg.chunk_px >= 2.0 { clamp_f(cfg.chunk_px, 5.0, 40.0) } else { 14.0 };
            ChunkSpec {
                chunk_h_px: c,
                chunk_v_px: clamp_f(c * 0.55, 4.5, 18.0),
                micro_chunk_px: clamp_f(c * 0.38, 4.0, 7.0),
                micro_hold_ms: 38,
                cone_deg: cfg.snap_deg.max(10.5).min(14.0),
                axis_max_pull: 0.80,
                v_flat_cut_px: 3.0,
                recoil_rel_lo: 4.5,
                recoil_rel_hi: 11.0,
                diag_lo: 0.25,
                diag_hi: 0.46,
                use_custom_gain: false,
                deadzone_px: 0.0,
            }
        }
        // 5: АВТОПОДБОР — эталонные куски как на видео 2 (18 px на 100%, 8..30 px от ползунка) • 0% ускорения
        5 => {
            let c = if cfg.chunk_px >= 2.0 { clamp_f(cfg.chunk_px, 6.0, 40.0) } else { 18.0 };
            ChunkSpec {
                chunk_h_px: c,
                chunk_v_px: clamp_f(c * 0.58, 5.0, 20.0),
                micro_chunk_px: clamp_f(c * 0.36, 4.2, 8.5),
                micro_hold_ms: 42,
                cone_deg: cfg.snap_deg.max(12.5).min(15.0),
                axis_max_pull: 0.92,
                v_flat_cut_px: 3.8,
                recoil_rel_lo: 5.0,
                recoil_rel_hi: 13.0,
                diag_lo: 0.28,
                diag_hi: 0.52,
                use_custom_gain: false,
                deadzone_px: 0.0,
            }
        }
        // 6: СВОЙ КОНФИГ — точный размер кусков 0..40 px напрямую с ползунка • 0% ускорения
        _ => {
            let c = clamp_f(cfg.chunk_px, 0.0, 40.0);
            ChunkSpec {
                chunk_h_px: c,
                chunk_v_px: if c >= 2.0 { clamp_f(c * 0.58, 4.0, 24.0) } else { 0.0 },
                micro_chunk_px: if c >= 4.0 { clamp_f(c * 0.36, 4.0, 9.5) } else { 0.0 },
                micro_hold_ms: 42,
                cone_deg: clamp_f(cfg.snap_deg, 0.0, 15.0),
                axis_max_pull: clamp_f(cfg.axis_lock_factor * 2.1, 0.0, 0.96),
                v_flat_cut_px: if cfg.snap_deg >= 3.0 { 3.5 } else { 0.0 },
                recoil_rel_lo: 5.0,
                recoil_rel_hi: 13.0,
                diag_lo: 0.28,
                diag_hi: 0.52,
                use_custom_gain: true,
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
    let spec = resolve_chunk_spec(cfg);

    let (h, mut v) = if swapped_hv_screen {
        (raw_dy, raw_dx)
    } else {
        (raw_dx, raw_dy)
    };
    let ah = h.abs();
    let av = v.abs();

    if spec.cone_deg > 0.25 && spec.axis_max_pull > 0.01 && v_level_scale > 0.01 && ah > av && ah >= (0.40 * cs) {
        let deg = av.atan2(ah).to_degrees();
        if deg <= spec.cone_deg {
            let u = clamp_f(deg / spec.cone_deg, 0.0, 1.0);
            let bell = 1.0 - smoothstep_hermite(0.45, 1.0, u);
            let pull = clamp_f(bell * spec.axis_max_pull * v_level_scale, 0.0, 0.96);
            if pull > 0.001 {
                let cap = (ah * 0.50).max(6.5 * cs);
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

/// Pure Zero-Acceleration 1:1 Quantized Step-Chunk DSP ("куски" как на видео 2):
/// - ZERO acceleration (no phase-lead burst, no velocity gain, no micro-grip speed curve, no prediction)
/// - Holds sub-chunk motion silently so crosshair stays rock-steady without micro-jitter
/// - Emits exact quantized multiples of `chunk_h` in one atomic SYN_REPORT packet
/// - Flattens vertical wobble on horizontal head-level swipes; releases vertical on recoil / balcony aim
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
    let spec = resolve_chunk_spec(cfg);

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

    // Spike guard only (drops impossible hardware EMI teleports)
    if cfg.spike_filter {
        let short_span = (dev.max_x - dev.min_x).min(dev.max_y - dev.min_y) as f32;
        let spike_limit = (short_span / 5.5).max(165.0 * cs);
        if raw_mag > spike_limit && sl.last_speed < (raw_mag * 0.42) {
            dec.blocked_spike = true;
            return dec;
        }
    }

    // Hard-zero ALL acceleration, prediction, inertia, and slowdown states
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
    sl.tremor_flip_count = 0;
    sl.smooth_dir_x = 0.0;
    sl.smooth_dir_y = 0.0;

    let (stab_dx, stab_dy) = stabilize_delta_1x(sl, cfg, raw_dx as f32, raw_dy as f32, cs, dt_sec);
    if stab_dx == 0.0 && stab_dy == 0.0 {
        return dec;
    }

    let swapped = (surface_rot & 1) == 1;
    let v_raw_screen = if swapped { raw_dx as f32 } else { raw_dy as f32 };
    let h_raw_screen = if swapped { raw_dy as f32 } else { raw_dx as f32 };
    let av_s = v_raw_screen.abs();
    let ah_s = h_raw_screen.abs();

    // Instant recoil / balcony release when player intentionally moves vertically
    let diag_ratio = if ah_s > 0.1 { av_s / ah_s } else { 1.0 };
    if av_s == 0.0 || (ah_s >= (1.5 * cs) && diag_ratio <= 0.38) {
        sl.v_intent_accum *= (-dt_sec / 0.015_f32).exp();
    } else if sl.v_intent_accum == 0.0 || (v_raw_screen * sl.v_intent_accum) > 0.0 {
        sl.v_intent_accum = clamp_f(sl.v_intent_accum + v_raw_screen, -28.0 * cs, 28.0 * cs);
    } else {
        sl.v_intent_accum = v_raw_screen * 0.4;
    }

    let diag_release = smoothstep_hermite(spec.diag_lo, spec.diag_hi, diag_ratio);
    let v_intent_release = smoothstep_hermite(spec.recoil_rel_lo * cs, spec.recoil_rel_hi * cs, sl.v_intent_accum.abs()).max(diag_release);
    let v_level_scale = 1.0 - v_intent_release;

    let (mut t_dx, mut t_dy) = shape_axis_and_deadzone(
        stab_dx,
        stab_dy,
        spec.deadzone_px * cs,
        cfg,
        cs,
        swapped,
        v_level_scale,
    );
    if t_dx == 0.0 && t_dy == 0.0 {
        return dec;
    }

    // Strict 1.00x linear on built-in presets; optional linear gain only in Custom Config (preset 6)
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

    // Clear stale opposite-axis remainder immediately on direction reversal (0ms crisp turn-around)
    if (t_dx * sl.accum_x) < 0.0 && t_dx.abs() >= (0.6 * cs) {
        sl.accum_x = 0.0;
    }
    if (t_dy * sl.accum_y) < 0.0 && t_dy.abs() >= (0.6 * cs) {
        sl.accum_y = 0.0;
    }

    sl.accum_x += t_dx;
    sl.accum_y += t_dy;

    let chunk_h = if spec.chunk_h_px >= 2.0 {
        spec.chunk_h_px * cs
    } else if cfg.crisp_chunk_mode && razor_chunk_px >= (2.0 * cs) {
        razor_chunk_px.min(40.0 * cs)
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
            (chunk_h * 0.58).max(4.5 * cs)
        };
        let micro_c = if spec.micro_chunk_px >= 2.0 {
            spec.micro_chunk_px * cs
        } else {
            (chunk_h * 0.36).max(4.0 * cs)
        };

        let (acc_h, acc_v) = if swapped { (sl.accum_y, sl.accum_x) } else { (sl.accum_x, sl.accum_y) };
        let abs_h = acc_h.abs();
        let abs_v = acc_v.abs();
        let acc_mag = (acc_h * acc_h + acc_v * acc_v).sqrt();
        let held_ms = if sl.last_emit_ms > 0 { now_ms - sl.last_emit_ms } else { 0 };

        let is_horizontal_dominant = v_level_scale > 0.35 && abs_h >= abs_v * 1.4;

        if is_horizontal_dominant {
            if abs_h >= chunk_h {
                // Exact quantized horizontal chunk jump (like grid in video_2)
                let steps = (abs_h / chunk_h).floor().max(1.0);
                let eh = (steps * chunk_h).copysign(acc_h);
                let ev = if spec.v_flat_cut_px > 0.1 && abs_v <= (spec.v_flat_cut_px * cs) {
                    if swapped { sl.accum_x = 0.0; } else { sl.accum_y = 0.0; }
                    0.0
                } else if abs_v >= chunk_v {
                    let vs = (abs_v / chunk_v).floor().max(1.0);
                    (vs * chunk_v).copysign(acc_v)
                } else {
                    0.0
                };
                if swapped { emit_fy = eh; emit_fx = ev; } else { emit_fx = eh; emit_fy = ev; }
                chunk_fired = true;
            } else if raw_spd_s < 85.0 && held_ms >= spec.micro_hold_ms && abs_h >= micro_c {
                // Deliberate slow micro-aim step onto distant head (still 1:1 linear, zero accel)
                let eh = micro_c.copysign(acc_h);
                let ev = if spec.v_flat_cut_px > 0.1 && abs_v <= (spec.v_flat_cut_px * cs) {
                    if swapped { sl.accum_x = 0.0; } else { sl.accum_y = 0.0; }
                    0.0
                } else {
                    0.0
                };
                if swapped { emit_fy = eh; emit_fx = ev; } else { emit_fx = eh; emit_fy = ev; }
                chunk_fired = true;
            } else {
                // Hold silently -> crosshair stays completely frozen between chunks
                sl.prev_speed = sl.last_speed;
                sl.last_speed = raw_mag;
                sl.last_spd_s = raw_spd_s;
                sl.last_dx = t_dx;
                sl.last_dy = t_dy;
                return dec;
            }
        } else {
            // Vertical recoil pull or diagonal flick (balcony / elevation)
            let eff_th = if abs_v > abs_h * 1.3 { chunk_v } else { chunk_h };
            if acc_mag >= eff_th {
                let steps = (acc_mag / eff_th).floor().max(1.0);
                let jump = (steps * eff_th).min(acc_mag);
                let ux = sl.accum_x / acc_mag;
                let uy = sl.accum_y / acc_mag;
                emit_fx = ux * jump;
                emit_fy = uy * jump;
                chunk_fired = true;
            } else if raw_spd_s < 85.0 && held_ms >= spec.micro_hold_ms && acc_mag >= micro_c {
                let ux = sl.accum_x / acc_mag;
                let uy = sl.accum_y / acc_mag;
                emit_fx = ux * micro_c;
                emit_fy = uy * micro_c;
                chunk_fired = true;
            } else {
                sl.prev_speed = sl.last_speed;
                sl.last_speed = raw_mag;
                sl.last_spd_s = raw_spd_s;
                sl.last_dx = t_dx;
                sl.last_dy = t_dy;
                return dec;
            }
        }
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
        sl.last_spd_s = raw_spd_s;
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
    // Clean reset on finger lift without creeping off the head by partial sub-chunk pixels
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
