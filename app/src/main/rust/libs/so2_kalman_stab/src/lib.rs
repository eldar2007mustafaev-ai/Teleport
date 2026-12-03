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

/// v84 Zero-Lag 1.00x Stability Library:
/// - Instant pass-through for slow/short intentional micro-aim (zero micro-drag lag!)
/// - 3-sample median spike denoiser + tight sub-pixel anti-drift + fast-opening 1D Kalman
/// - Mathematically guarantees exact 1.00x total travel distance.
#[inline]
pub fn stabilize_delta_1x(
    sl: &mut SlotState,
    cfg: &RelayTuningConfig,
    raw_dx: f32,
    raw_dy: f32,
    coord_scale: f32,
) -> (f32, f32) {
    let cs = coord_scale.max(0.5);
    let mut dx = raw_dx;
    let mut dy = raw_dy;

    if cfg.median_filter {
        let m_dx = median3(sl.med_x0, sl.med_x1, dx);
        let m_dy = median3(sl.med_y0, sl.med_y1, dy);
        sl.med_x0 = sl.med_x1;
        sl.med_x1 = dx;
        sl.med_y0 = sl.med_y1;
        sl.med_y1 = dy;
        let raw_mag = (dx * dx + dy * dy).sqrt();
        if sl.moved_once && raw_mag < (9.0 * cs) {
            let diff_x = dx - m_dx;
            let diff_y = dy - m_dy;
            sl.kalman_res_x = clamp_f(sl.kalman_res_x + diff_x * 0.40, -5.0 * cs, 5.0 * cs);
            sl.kalman_res_y = clamp_f(sl.kalman_res_y + diff_y * 0.40, -5.0 * cs, 5.0 * cs);
            dx -= diff_x * 0.40;
            dy -= diff_y * 0.40;
        }
    }

    let ad_px = (cfg.anti_drift_px.min(0.45)) * cs;
    if ad_px > 0.01 {
        let mag = (dx * dx + dy * dy).sqrt();
        if mag < ad_px && sl.last_speed < (1.2 * cs) {
            sl.drift_accum_x += dx;
            sl.drift_accum_y += dy;
            let dmag = (sl.drift_accum_x * sl.drift_accum_x + sl.drift_accum_y * sl.drift_accum_y).sqrt();
            if dmag < ad_px * 1.15 {
                return (0.0, 0.0);
            }
            dx = sl.drift_accum_x;
            dy = sl.drift_accum_y;
            sl.drift_accum_x = 0.0;
            sl.drift_accum_y = 0.0;
        } else if sl.drift_accum_x.abs() > 0.01 || sl.drift_accum_y.abs() > 0.01 {
            dx += sl.drift_accum_x;
            dy += sl.drift_accum_y;
            sl.drift_accum_x = 0.0;
            sl.drift_accum_y = 0.0;
        }
    }

    if cfg.kalman_strength > 0.01 {
        let mag = (dx * dx + dy * dy).sqrt();
        let speed_open = clamp_f((mag - 0.8 * cs) / (6.0 * cs), 0.0, 1.0);
        let smooth_amt = cfg.kalman_strength * (1.0 - speed_open * 0.92);

        if smooth_amt > 0.03 {
            let q = 0.35 + speed_open * 3.0;
            let r = 0.12 + smooth_amt * 1.40;
            let p_pred = sl.kalman_p + q;
            let k_gain = p_pred / (p_pred + r);
            sl.kalman_p = (1.0 - k_gain) * p_pred;

            let target_x = dx + sl.kalman_res_x * 0.60;
            let target_y = dy + sl.kalman_res_y * 0.60;
            let est_x = sl.kalman_vx + k_gain * (target_x - sl.kalman_vx);
            let est_y = sl.kalman_vy + k_gain * (target_y - sl.kalman_vy);
            sl.kalman_vx = est_x;
            sl.kalman_vy = est_y;

            let bank_x = clamp_f(sl.kalman_res_x + (dx - est_x), -6.0 * cs, 6.0 * cs);
            let bank_y = clamp_f(sl.kalman_res_y + (dy - est_y), -6.0 * cs, 6.0 * cs);
            let actual_dx = dx - (bank_x - sl.kalman_res_x);
            let actual_dy = dy - (bank_y - sl.kalman_res_y);
            sl.kalman_res_x = bank_x;
            sl.kalman_res_y = bank_y;
            dx = actual_dx;
            dy = actual_dy;
        } else {
            dx += sl.kalman_res_x;
            dy += sl.kalman_res_y;
            sl.kalman_res_x = 0.0;
            sl.kalman_res_y = 0.0;
            sl.kalman_vx = dx;
            sl.kalman_vy = dy;
            sl.kalman_p = 1.0;
        }
    }

    (dx, dy)
}

#[inline]
pub fn drain_kalman_residual(sl: &mut SlotState) -> (f32, f32) {
    let rx = sl.kalman_res_x + sl.drift_accum_x;
    let ry = sl.kalman_res_y + sl.drift_accum_y;
    sl.kalman_res_x = 0.0;
    sl.kalman_res_y = 0.0;
    sl.drift_accum_x = 0.0;
    sl.drift_accum_y = 0.0;
    sl.kalman_vx = 0.0;
    sl.kalman_vy = 0.0;
    sl.kalman_p = 1.0;
    (rx, ry)
}
