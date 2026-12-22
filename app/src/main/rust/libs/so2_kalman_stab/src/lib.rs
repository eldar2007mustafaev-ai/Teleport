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

/// Zero-lag micro-jitter guard:
/// - Never buffers residual coordinates (zero float / zero overshoot on stop)
/// - Only softly attenuates sub-pixel ADC buzz on abrupt 1px sign-flips
/// - Preserves 100% instantaneous 120-240Hz finger tracking and flicks
#[inline]
pub fn stabilize_delta_1x(
    sl: &mut SlotState,
    cfg: &RelayTuningConfig,
    raw_dx: f32,
    raw_dy: f32,
    coord_scale: f32,
    dt_sec: f32,
) -> (f32, f32) {
    let _ = dt_sec;
    let cs = coord_scale.max(0.5);

    // Guarantee zero residual lag / drift accumulation
    sl.kalman_res_x = 0.0;
    sl.kalman_res_y = 0.0;
    sl.drift_accum_x = 0.0;
    sl.drift_accum_y = 0.0;

    if !sl.moved_once {
        sl.kalman_vx = raw_dx;
        sl.kalman_vy = raw_dy;
        return (raw_dx, raw_dy);
    }

    let mut dx = raw_dx;
    let mut dy = raw_dy;
    let strength = clamp_f(cfg.kalman_strength, 0.0, 1.0);

    if strength > 0.01 {
        let mag = (dx * dx + dy * dy).sqrt();
        let prev_mag = (sl.kalman_vx * sl.kalman_vx + sl.kalman_vy * sl.kalman_vy).sqrt();
        if mag > 1e-4 && mag < (0.75 * cs) && prev_mag > 1e-4 && prev_mag < (1.25 * cs) {
            let dot = (dx * sl.kalman_vx + dy * sl.kalman_vy) / (mag * prev_mag);
            if dot < -0.55 {
                let damp = 1.0 - (0.22 * strength);
                dx *= damp;
                dy *= damp;
            }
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
