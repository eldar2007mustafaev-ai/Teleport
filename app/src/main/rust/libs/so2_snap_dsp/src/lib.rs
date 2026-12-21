use so2_evdev::{clamp_f, clamp_i, SlotState, TouchDevice};
use so2_ipc_cfg::RelayTuningConfig;
use so2_input_envelope::apply_organic_envelope;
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

#[inline]
fn mix_entropy_unit(sample_us: i64, travel_bits: u32, salt: u64) -> f32 {
    let mut x = (sample_us as u64) ^ ((travel_bits as u64) << 17) ^ salt ^ 0x9E37_79B9_7F4A_7C15;
    x ^= x << 13;
    x ^= x >> 7;
    x ^= x << 17;
    ((x & 0xFFFF) as f32) / 32767.5 - 1.0
}

struct TeleportLeadSpec {
    cone_core_deg: f32,
    cone_outer_deg: f32,
    axis_max_pull: f32,
    diag_straighten: f32,
    recoil_rel_lo: f32,
    recoil_rel_hi: f32,
    diag_lo: f32,
    diag_hi: f32,
    flick_enter_spd: f32,
    flick_peak_spd: f32,
    lead_ratio_max: f32,
    max_debt_px: f32,
    pay_rate: f32,
    chunk_q_px: f32,
    deadzone_px: f32,
}

#[inline]
fn resolve_spec(cfg: &RelayTuningConfig) -> TeleportLeadSpec {
    let ch = clamp_f(cfg.chunk_px, 0.0, 36.0);
    let ch_u = (ch / 20.0).min(1.0);
    let pred_u = clamp_f(cfg.predict_frames / 4.0, 0.0, 1.0);
    let phase_u = if cfg.phase_lead_jerk {
        clamp_f(cfg.phase_lead_gain / 2.0, 0.0, 1.0)
    } else {
        0.0
    };
    let tp_u = if ch < 0.5 && phase_u < 0.02 {
        0.0
    } else {
        clamp_f(ch_u * 0.55 + phase_u * 0.35 + pred_u * 0.10, 0.08, 1.0)
    };
    let lead_base = if tp_u <= 0.001 { 0.0 } else { clamp_f(0.35 + tp_u * 1.05, 0.0, 1.40) };
    let debt_base = if tp_u <= 0.001 { 0.0 } else { clamp_f(tp_u * 48.0, 0.0, 48.0) };
    let pay_base = clamp_f(0.74 + tp_u * 0.08, 0.74, 0.82);
    let chunk_q = if ch < 1.0 { 0.0 } else { clamp_f(ch * 0.36, 3.0, 9.5) };
    let enter_spd = 185.0 - tp_u * 55.0;
    let peak_spd = 600.0 - tp_u * 180.0;

    match cfg.preset_id {
        1 => TeleportLeadSpec {
            cone_core_deg: 9.0, cone_outer_deg: 16.0, axis_max_pull: 1.00,
            diag_straighten: 0.78, recoil_rel_lo: 8.5, recoil_rel_hi: 18.0,
            diag_lo: 0.32, diag_hi: 0.58,
            flick_enter_spd: (enter_spd - 10.0).max(115.0), flick_peak_spd: peak_spd,
            lead_ratio_max: (lead_base * 1.06).min(1.48),
            max_debt_px: (debt_base * 1.08).min(52.0),
            pay_rate: pay_base, chunk_q_px: chunk_q,
            deadzone_px: clamp_f(cfg.deadzone_px, 0.0, 1.5),
        },
        3 => TeleportLeadSpec {
            cone_core_deg: 9.5, cone_outer_deg: 16.5, axis_max_pull: 1.00,
            diag_straighten: 0.80, recoil_rel_lo: 9.0, recoil_rel_hi: 19.0,
            diag_lo: 0.34, diag_hi: 0.60,
            flick_enter_spd: enter_spd, flick_peak_spd: peak_spd,
            lead_ratio_max: lead_base, max_debt_px: debt_base,
            pay_rate: pay_base, chunk_q_px: chunk_q * 0.85,
            deadzone_px: clamp_f(cfg.deadzone_px, 0.0, 1.5),
        },
        4 => TeleportLeadSpec {
            cone_core_deg: 6.5, cone_outer_deg: 12.5, axis_max_pull: 0.92,
            diag_straighten: 0.62, recoil_rel_lo: 6.5, recoil_rel_hi: 15.0,
            diag_lo: 0.28, diag_hi: 0.52,
            flick_enter_spd: enter_spd + 10.0, flick_peak_spd: peak_spd + 30.0,
            lead_ratio_max: (lead_base * 0.90).min(1.25),
            max_debt_px: (debt_base * 0.88).min(42.0),
            pay_rate: 0.76, chunk_q_px: chunk_q * 0.90,
            deadzone_px: clamp_f(cfg.deadzone_px, 0.0, 1.5),
        },
        5 => TeleportLeadSpec {
            cone_core_deg: 9.5, cone_outer_deg: 16.5, axis_max_pull: 1.00,
            diag_straighten: 0.80, recoil_rel_lo: 9.0, recoil_rel_hi: 19.0,
            diag_lo: 0.34, diag_hi: 0.60,
            flick_enter_spd: enter_spd, flick_peak_spd: peak_spd,
            lead_ratio_max: lead_base, max_debt_px: debt_base,
            pay_rate: pay_base, chunk_q_px: chunk_q,
            deadzone_px: clamp_f(cfg.deadzone_px, 0.0, 1.5),
        },
        _ => {
            let c_deg = clamp_f(cfg.snap_deg, 0.0, 15.0);
            TeleportLeadSpec {
                cone_core_deg: (c_deg * 0.60).min(10.0), cone_outer_deg: c_deg,
                axis_max_pull: clamp_f(cfg.axis_lock_factor * 2.4, 0.0, 1.00),
                diag_straighten: clamp_f(cfg.straighten_gain * 1.4, 0.0, 0.85),
                recoil_rel_lo: 8.5, recoil_rel_hi: 18.0, diag_lo: 0.32, diag_hi: 0.58,
                flick_enter_spd: enter_spd, flick_peak_spd: peak_spd,
                lead_ratio_max: lead_base, max_debt_px: debt_base,
                pay_rate: pay_base, chunk_q_px: chunk_q,
                deadzone_px: clamp_f(cfg.deadzone_px, 0.0, 1.5),
            }
        }
    }
}

#[inline]
pub fn shape_axis_and_deadzone(
    raw_dx: f32, raw_dy: f32, effective_dz: f32,
    cfg: &RelayTuningConfig, cs: f32, swapped_hv_screen: bool, v_level_scale: f32,
) -> (f32, f32) {
    let mag = (raw_dx * raw_dx + raw_dy * raw_dy).sqrt();
    if mag < effective_dz { return (0.0, 0.0); }
    let spec = resolve_spec(cfg);
    let (h, mut v) = if swapped_hv_screen { (raw_dy, raw_dx) } else { (raw_dx, raw_dy) };
    let ah = h.abs();
    let av = v.abs();
    if spec.cone_outer_deg > 0.25 && spec.axis_max_pull > 0.01 && v_level_scale > 0.01 && ah > av && ah >= (0.35 * cs) {
        let deg = av.atan2(ah).to_degrees();
        if deg <= spec.cone_outer_deg {
            let bell = if deg <= spec.cone_core_deg { 1.0 } else { 1.0 - smoothstep_hermite(spec.cone_core_deg, spec.cone_outer_deg, deg) };
            let pull = clamp_f(bell * spec.axis_max_pull * v_level_scale, 0.0, 1.0);
            if pull > 0.001 { v *= 1.0 - pull; }
        }
    }
    if swapped_hv_screen { (v, h) } else { (h, v) }
}

#[inline]
pub fn process_razor_delta(
    sl: &mut SlotState, dev: &TouchDevice, cfg: &RelayTuningConfig,
    raw_dx: i32, raw_dy: i32, now_ms: i64, sample_us: i64,
    hw_interval_ms: f32, razor_chunk_px: f32, surface_rot: u8,
) -> SnapDecision {
    let _ = razor_chunk_px;
    let mut dec = SnapDecision::default();
    if raw_dx == 0 && raw_dy == 0 { return dec; }

    let cs = dev.coord_scale.max(0.5);
    let raw_mag = ((raw_dx * raw_dx + raw_dy * raw_dy) as f32).sqrt();
    let spec = resolve_spec(cfg);

    let default_dt = clamp_f(hw_interval_ms * 1e-3_f32, 0.002, 0.017);
    let dt_sec = if sl.moved_once && sl.last_hw_move_us > 0 && sample_us > sl.last_hw_move_us {
        let delta_us = sample_us - sl.last_hw_move_us;
        if delta_us >= 500 && delta_us <= 200_000 { clamp_f((delta_us as f32) * 1e-6_f32, 0.002, 0.025) } else { default_dt }
    } else { default_dt };

    let raw_spd_s = (raw_mag / cs) / dt_sec;
    sl.total_travel_px = (sl.total_travel_px + raw_mag).min(100_000.0);

    let span_x = (dev.max_x - dev.min_x).max(200);
    let span_y = (dev.max_y - dev.min_y).max(200);
    let short_span = span_x.min(span_y) as f32;
    if cfg.spike_filter {
        let spike_limit = (short_span / 4.5).max(200.0 * cs);
        if raw_mag > spike_limit && sl.last_speed < (raw_mag * 0.35) {
            dec.blocked_spike = true; return dec;
        }
    }

    sl.tap_lock_broken = true; sl.anchor_broken = true;
    sl.brake_until_ms = 0; sl.settle_until_ms = 0;
    sl.pending_hard_brake = false; sl.need_pause_brake = false;
    sl.noise_acc_x = 0.0; sl.noise_acc_y = 0.0;
    sl.inertia_vx = 0.0; sl.inertia_vy = 0.0;
    sl.pred_debt_x = 0.0; sl.pred_debt_y = 0.0;
    sl.micro_debt_x = 0.0; sl.micro_debt_y = 0.0;
    sl.tremor_flip_count = 0;

    let (stab_dx, stab_dy) = stabilize_delta_1x(sl, cfg, raw_dx as f32, raw_dy as f32, cs, dt_sec);
    if stab_dx == 0.0 && stab_dy == 0.0 { return dec; }

    let swapped = (surface_rot & 1) == 1;
    let v_raw_screen = if swapped { stab_dx } else { stab_dy };
    let h_raw_screen = if swapped { stab_dy } else { stab_dx };
    let av_s = v_raw_screen.abs();
    let ah_s = h_raw_screen.abs();

    let diag_ratio = if ah_s > 0.1 { av_s / ah_s } else { 1.0 };
    if av_s < (0.15 * cs) || (ah_s >= (1.0 * cs) && diag_ratio <= 0.28) {
        sl.v_intent_accum *= (-dt_sec / 0.012_f32).exp();
    } else if sl.v_intent_accum == 0.0 || (v_raw_screen * sl.v_intent_accum) > 0.0 {
        sl.v_intent_accum = clamp_f(sl.v_intent_accum + v_raw_screen, -32.0 * cs, 32.0 * cs);
    } else {
        sl.v_intent_accum = v_raw_screen * 0.20;
    }

    let diag_release = smoothstep_hermite(spec.diag_lo, spec.diag_hi, diag_ratio);
    let v_level_scale = 1.0 - smoothstep_hermite(spec.recoil_rel_lo * cs, spec.recoil_rel_hi * cs, sl.v_intent_accum.abs()).max(diag_release);

    let (mut t_dx, mut t_dy) = shape_axis_and_deadzone(stab_dx, stab_dy, spec.deadzone_px * cs, cfg, cs, swapped, v_level_scale);
    if t_dx == 0.0 && t_dy == 0.0 { return dec; }

    let gx = clamp_f(cfg.gain * cfg.gain_x * cfg.axis_scale_x, 0.50, 1.95);
    let gy = clamp_f(cfg.gain * cfg.gain_y * cfg.axis_scale_y, 0.50, 1.95);
    if swapped { t_dy *= gx; t_dx *= gy; } else { t_dx *= gx; t_dy *= gy; }

    let cur_mag = (t_dx * t_dx + t_dy * t_dy).sqrt();
    let prev_mag = (sl.last_dx * sl.last_dx + sl.last_dy * sl.last_dy).sqrt();
    let is_reversal = if sl.moved_once && cur_mag > (0.45 * cs) && prev_mag > (0.45 * cs) {
        ((t_dx * sl.last_dx + t_dy * sl.last_dy) / (cur_mag * prev_mag)) < -0.18
    } else { false };

    let prev_spd = if !sl.moved_once || sl.last_hw_move_us == 0 || is_reversal { 0.0 } else { sl.last_spd_s };
    let spd_ema = if !sl.moved_once || sl.last_hw_move_us == 0 || is_reversal {
        raw_spd_s
    } else {
        sl.last_spd_s + exp_alpha(dt_sec, 0.006) * (raw_spd_s - sl.last_spd_s)
    };

    // Стабилизатор спрея (гасит мелкую горизонтальную болтанку при вертикальном контроле отдачи)
    let is_spray_pull = sl.v_intent_accum.abs() >= (7.5 * cs) && av_s >= (ah_s * 0.55) && spd_ema < 520.0;
    if is_spray_pull {
        let (mut sh, sv) = if swapped { (t_dy, t_dx) } else { (t_dx, t_dy) };
        if sh.abs() < (3.0 * cs) {
            sh *= 0.68;
            if swapped { t_dy = sh; t_dx = sv; } else { t_dx = sh; t_dy = sv; }
        }
    } else if cur_mag > 1e-4 {
        let ux = t_dx / cur_mag; let uy = t_dy / cur_mag;
        let dn = (sl.smooth_dir_x * sl.smooth_dir_x + sl.smooth_dir_y * sl.smooth_dir_y).sqrt();
        if !sl.moved_once || is_reversal || dn < 0.5 || (ux * sl.smooth_dir_x + uy * sl.smooth_dir_y) < 0.25 {
            sl.smooth_dir_x = ux; sl.smooth_dir_y = uy;
        } else {
            if spd_ema >= 190.0 && v_level_scale < 0.65 && spec.diag_straighten > 0.01 {
                let par = t_dx * sl.smooth_dir_x + t_dy * sl.smooth_dir_y;
                let px = t_dx - par * sl.smooth_dir_x; let py = t_dy - par * sl.smooth_dir_y;
                let pm = (px * px + py * py).sqrt();
                if pm <= (4.0 * cs) && par > 0.0 {
                    let keep = 1.0 - spec.diag_straighten * (1.0 - smoothstep_hermite(2.0 * cs, 4.0 * cs, pm));
                    t_dx = par * sl.smooth_dir_x + px * keep; t_dy = par * sl.smooth_dir_y + py * keep;
                }
            }
            let da = exp_alpha(dt_sec, 0.010);
            let nx_d = sl.smooth_dir_x + da * (ux - sl.smooth_dir_x);
            let ny_d = sl.smooth_dir_y + da * (uy - sl.smooth_dir_y);
            let nm = (nx_d * nx_d + ny_d * ny_d).sqrt();
            if nm > 1e-4 { sl.smooth_dir_x = nx_d / nm; sl.smooth_dir_y = ny_d / nm; }
        }
    }

    // 1:1 Phase-Lead Snap (резкий старт флика без разгона дистанции)
    let mut peak = if is_reversal { 0.0 } else { sl.boost_ema };
    if spd_ema > peak { peak = spd_ema; }
    let is_decel = peak >= 260.0 && raw_spd_s < (peak * 0.74) && spd_ema < (peak * 0.88);
    let is_launch = !sl.moved_once || is_reversal || raw_spd_s > (prev_spd * 1.14);
    let snap_1mm = cfg.launch_breakaway && is_launch && cur_mag >= (1.5 * cs) && raw_spd_s >= 120.0;
    let mut fired_jerk = false;

    if (is_reversal && !snap_1mm) || spec.max_debt_px < 1.0 {
        sl.lead_debt_x = 0.0; sl.lead_debt_y = 0.0;
        peak = if is_reversal { raw_spd_s } else { 0.0 };
    } else if !snap_1mm && raw_spd_s < 125.0 {
        let dec_k = (-dt_sec / 0.014_f32).exp();
        sl.lead_debt_x *= dec_k; sl.lead_debt_y *= dec_k;
        peak = 0.0;
    } else if snap_1mm || (!is_decel && raw_spd_s >= spec.flick_enter_spd) {
        if is_reversal { sl.lead_debt_x = 0.0; sl.lead_debt_y = 0.0; peak = raw_spd_s; }
        let u = smoothstep_hermite(spec.flick_enter_spd, spec.flick_peak_spd, raw_spd_s);
        let lr = spec.lead_ratio_max * if is_launch { 0.80 + 0.20 * u } else { 0.52 + 0.48 * u };
        let max_d = spec.max_debt_px * cs;
        let mut cx = sl.lead_debt_x + t_dx * lr;
        let mut cy = sl.lead_debt_y + t_dy * lr;
        let cm = (cx * cx + cy * cy).sqrt();
        if cm > max_d && cm > 1e-4 { cx *= max_d / cm; cy *= max_d / cm; }
        let gx_d = cx - sl.lead_debt_x;
        let gy_d = cy - sl.lead_debt_y;
        sl.lead_debt_x = cx; sl.lead_debt_y = cy;
        t_dx += gx_d; t_dy += gy_d;
        if (gx_d * gx_d + gy_d * gy_d).sqrt() >= (1.5 * cs) { fired_jerk = true; }
    } else {
        let pr = spec.pay_rate;
        if sl.lead_debt_x.abs() > 0.05 && (t_dx * sl.lead_debt_x) > 0.0 {
            let pay = sl.lead_debt_x.abs().min(t_dx.abs() * pr).copysign(sl.lead_debt_x);
            t_dx -= pay; sl.lead_debt_x -= pay;
        } else { sl.lead_debt_x *= (-dt_sec / 0.014_f32).exp(); }
        if sl.lead_debt_y.abs() > 0.05 && (t_dy * sl.lead_debt_y) > 0.0 {
            let pay = sl.lead_debt_y.abs().min(t_dy.abs() * pr).copysign(sl.lead_debt_y);
            t_dy -= pay; sl.lead_debt_y -= pay;
        } else { sl.lead_debt_y *= (-dt_sec / 0.014_f32).exp(); }
    }
    sl.boost_ema = peak;

    // Микро-энтропия на быстрых фликах (ломает машинную регулярность, 0ms задержки, не трогает микроаим)
    let t_bits = sl.total_travel_px.to_bits();
    if !is_spray_pull && spd_ema >= 180.0 && cur_mag >= (2.0 * cs) {
        let jx = mix_entropy_unit(sample_us, t_bits, 0x2545_F491_4F6C_DD1D) * (0.22 * cs);
        let jy = mix_entropy_unit(sample_us ^ 0x55AA, t_bits, 0x94D0_49BB_1331_11EB) * (0.22 * cs);
        t_dx += jx;
        t_dy += jy;
    }

    let (h_dx, h_dy) = apply_organic_envelope(sl, raw_dx as f32, raw_dy as f32, t_dx, t_dy, now_ms, cs);
    t_dx = h_dx; t_dy = h_dy;

    sl.last_hw_move_ms = now_ms; sl.last_hw_move_us = sample_us;
    sl.last_spd_s = spd_ema; sl.prev_speed = sl.last_speed; sl.last_speed = raw_mag;
    sl.last_dx = t_dx; sl.last_dy = t_dy; sl.moved_once = true;

    if is_reversal {
        if (t_dx * sl.accum_x) < 0.0 { sl.accum_x = 0.0; }
        if (t_dy * sl.accum_y) < 0.0 { sl.accum_y = 0.0; }
    }

    sl.accum_x += t_dx; sl.accum_y += t_dy;

    // Дискретный кусковой инжект с рандомизированным порогом (макс. 4ms -> ноль лага, спрей 0ms)
    let acc_mag = (sl.accum_x * sl.accum_x + sl.accum_y * sl.accum_y).sqrt();
    let hold_ms = if sl.last_emit_ms > 0 { (now_ms - sl.last_emit_ms).max(0) } else { 999 };
    let mid_flick = !is_spray_pull && spd_ema >= 165.0 && !is_launch && !is_reversal;
    if mid_flick && spec.chunk_q_px >= 2.0 && hold_ms < 5 {
        let dyn_k = 1.0 + 0.14 * mix_entropy_unit(sample_us, t_bits, 0xA076_1D64_78BD_642F);
        if acc_mag < (spec.chunk_q_px * dyn_k * cs) {
            return dec;
        }
    }

    let mx = (span_x / 2).max(120); let my = (span_y / 2).max(120);
    let sx = (sl.accum_x.round() as i32).clamp(-mx, mx);
    let sy = (sl.accum_y.round() as i32).clamp(-my, my);
    if sx == 0 && sy == 0 { return dec; }
    sl.accum_x -= sx as f32; sl.accum_y -= sy as f32;
    sl.last_emit_ms = now_ms;

    dec.should_emit = true;
    dec.step_x = sx; dec.step_y = sy;
    dec.fired_jerk = fired_jerk;
    dec.arm_hard_brake = false;
    dec.sub_chunks = 1;
    dec
}

#[inline]
pub fn settle_exact_remainder(sl: &mut SlotState, dev: &TouchDevice, strict_1x: bool, now_ms: i64) -> Option<(i32, i32)> {
    let _ = (strict_1x, now_ms);
    let _ = drain_kalman_residual(sl);
    let rx = sl.accum_x.round() as i32;
    let ry = sl.accum_y.round() as i32;
    sl.accum_x = 0.0; sl.accum_y = 0.0; sl.lead_debt_x = 0.0; sl.lead_debt_y = 0.0;
    sl.pred_debt_x = 0.0; sl.pred_debt_y = 0.0; sl.micro_debt_x = 0.0; sl.micro_debt_y = 0.0;
    sl.noise_acc_x = 0.0; sl.noise_acc_y = 0.0; sl.boost_ema = 0.0; sl.last_spd_s = 0.0;
    sl.smooth_dir_x = 0.0; sl.smooth_dir_y = 0.0; sl.v_intent_accum = 0.0;
    if rx != 0 || ry != 0 {
        let nx = clamp_i(sl.virt_x + rx, dev.min_x + 1, dev.max_x - 1);
        let ny = clamp_i(sl.virt_y + ry, dev.min_y + 1, dev.max_y - 1);
        if nx != sl.virt_x || ny != sl.virt_y {
            return Some((nx, ny));
        }
    }
    None
}
