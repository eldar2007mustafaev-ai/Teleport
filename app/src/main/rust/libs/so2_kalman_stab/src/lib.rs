use so2_evdev::{clamp_f, SlotState};
use so2_ipc_cfg::RelayTuningConfig;

#[inline]
pub fn median3(a: f32, b: f32, c: f32) -> f32 {
    if a <= b {
        if b <= c { b } else if a <= c { c } else { a }
    } else if a <= c {
        a
    } else if b <= c {
        c
    } else {
        b
    }
}

#[inline]
pub fn stabilize_delta_1x(
    sl: &mut SlotState,
    cfg: &RelayTuningConfig,
    raw_dx: f32,
    raw_dy: f32,
    coord_scale: f32,
    dt_sec: f32,
) -> (f32, f32) {
    let cs = coord_scale.max(0.5);
    sl.kalman_res_x = 0.0;
    sl.kalman_res_y = 0.0;
    sl.drift_accum_x = 0.0;
    sl.drift_accum_y = 0.0;

    // 0% filtration + anti-tremor OFF -> 100% raw unfiltered touch matrix
    if cfg.kalman_strength <= 0.01 && cfg.tremor_damp <= 0.01 && !cfg.recoil_grip {
        sl.kalman_vx = raw_dx;
        sl.kalman_vy = raw_dy;
        return (raw_dx, raw_dy);
    }

    if !sl.moved_once {
        sl.kalman_vx = raw_dx;
        sl.kalman_vy = raw_dy;
        return (raw_dx, raw_dy);
    }

    let mut dx = raw_dx;
    let mut dy = raw_dy;
    let mag = (dx * dx + dy * dy).sqrt();
    let prev_mag = (sl.kalman_vx * sl.kalman_vx + sl.kalman_vy * sl.kalman_vy).sqrt();

    // 1. Anti-tremor sign-flip suppression (controlled by tremor_th_px / tremor_damp / recoil_grip)
    let th = if cfg.tremor_th_px > 0.05 { cfg.tremor_th_px } else if cfg.recoil_grip { 1.25 } else { 0.0 };
    let td = if cfg.tremor_damp > 0.01 { cfg.tremor_damp } else if cfg.recoil_grip { 0.45 } else { 0.0 };
    if th > 0.05 && td > 0.01 && mag > 1e-4 && prev_mag > 1e-4 {
        let dot = (dx * sl.kalman_vx + dy * sl.kalman_vy) / (mag * prev_mag);
        if mag <= (th * cs) && prev_mag <= (th * 1.8 * cs) && dot < -0.25 {
            let keep = clamp_f(1.0 - td, 0.12, 1.0);
            dx *= keep;
            dy *= keep;
        }
    }

    // 2. Adaptive speed-gated touch filtration (kalman_strength: 0 = off, >0 = smooth micro-aim only)
    if cfg.kalman_strength > 0.01 {
        let spd = (mag / cs) / dt_sec.max(0.002);
        let fast_u = clamp_f((spd - 140.0) / 360.0, 0.0, 1.0);
        let smooth_w = clamp_f(cfg.kalman_strength * (1.0 - fast_u), 0.0, 0.72);
        if smooth_w > 0.01 {
            dx = dx * (1.0 - smooth_w) + sl.kalman_vx * smooth_w;
            dy = dy * (1.0 - smooth_w) + sl.kalman_vy * smooth_w;
        }
    }

    sl.kalman_vx = dx;
    sl.kalman_vy = dy;
    (dx, dy)
}

#[inline]
pub fn drain_kalman_residual(sl: &mut SlotState) -> (f32, f32) {
    sl.kalman_res_x = 0.0;
    sl.kalman_res_y = 0.0;
    sl.drift_accum_x = 0.0;
    sl.drift_accum_y = 0.0;
    sl.kalman_vx = 0.0;
    sl.kalman_vy = 0.0;
    sl.kalman_p = 1.0;
    (0.0, 0.0)
}
