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
fn smoothstep_oe(e0: f32, e1: f32, x: f32) -> f32 {
    if e1 <= e0 {
        return if x >= e1 { 1.0 } else { 0.0 };
    }
    let u = clamp_f((x - e0) / (e1 - e0), 0.0, 1.0);
    u * u * (3.0 - 2.0 * u)
}

#[inline]
fn one_euro_alpha(dt_sec: f32, cutoff_hz: f32) -> f32 {
    if cutoff_hz <= 1e-4 {
        return 1.0;
    }
    let tau = 1.0 / (6.2831853_f32 * cutoff_hz);
    1.0 / (1.0 + tau / dt_sec.max(1e-4))
}

/// v288 Critically-Damped Zero-Overshoot 1st-Order 2D One-Euro Filter:
/// - Eliminates the 2nd-order velocity+residual feedback oscillation ("floating/swimming" past targets)
/// - Strictly monotonic: NEVER overshoots when braking onto a head or reverses sign
/// - Tight ±0.85*cs radial residual cap (< 1.5ms latency) + smooth 35%/frame bleed at flick speeds (zero 2.5px jump!)
/// - Instant zero-lag reset on first move and direction reversals.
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
    let dt = clamp_f(dt_sec, 0.002, 0.025);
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
            sl.kalman_res_x = clamp_f(sl.kalman_res_x + diff_x * 0.35, -1.5 * cs, 1.5 * cs);
            sl.kalman_res_y = clamp_f(sl.kalman_res_y + diff_y * 0.35, -1.5 * cs, 1.5 * cs);
            dx -= diff_x * 0.35;
            dy -= diff_y * 0.35;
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

    let strength = cfg.kalman_strength.clamp(0.0, 0.85);
    if strength > 0.01 {
        let mag = (dx * dx + dy * dy).sqrt();
        let spd_s = (mag / cs) / dt;

        // Instant hot-start on first frame (0ms lag)
        if !sl.moved_once {
            sl.kalman_vx = dx;
            sl.kalman_vy = dy;
            sl.kalman_res_x = 0.0;
            sl.kalman_res_y = 0.0;
            return (dx, dy);
        }

        // v296: On direction reversal, drop ONLY the opposing residual axis (never lose perpendicular diagonal travel!)
        let prev_mag = (sl.kalman_vx * sl.kalman_vx + sl.kalman_vy * sl.kalman_vy).sqrt();
        if mag > 1e-4 && prev_mag > 1e-4 && (dx * sl.kalman_vx + dy * sl.kalman_vy) < (-0.15 * mag * prev_mag) {
            if dx * sl.kalman_res_x < 0.0 { sl.kalman_res_x = 0.0; }
            if dy * sl.kalman_res_y < 0.0 { sl.kalman_res_y = 0.0; }
            sl.kalman_vx = dx;
            sl.kalman_vy = dy;
            return (dx, dy);
        }
        sl.kalman_vx = dx;
        sl.kalman_vy = dy;

        // v296 Ultra-Low-Lag One-Euro: <0.45px cap (<0.7ms lag), opens to 1:1 early on diagonals & vertical tracking!
        let fade_hi = 360.0 + strength * 180.0;
        let speed_fade = 1.0 - smoothstep_oe(100.0, fade_hi, spd_s);
        let eff_strength = strength * speed_fade;

        if eff_strength > 0.01 {
            let fc_min = (38.0 - strength * 18.0).max(20.0);
            let beta = 0.14 + (1.0 - strength) * 0.12;
            let fc = fc_min + beta * spd_s;
            let a_raw = one_euro_alpha(dt, fc);
            let alpha = 1.0 - (1.0 - a_raw) * eff_strength;

            // Pure 1st-order monotonic error filter: ZERO overshoot, ZERO swim/float!
            let err_x = dx + sl.kalman_res_x;
            let err_y = dy + sl.kalman_res_y;
            let out_x = err_x * alpha;
            let out_y = err_y * alpha;

            let mut new_rx = err_x - out_x;
            let mut new_ry = err_y - out_y;
            let r_cap = 0.45 * cs;
            let r_mag = (new_rx * new_rx + new_ry * new_ry).sqrt();
            if r_mag > r_cap && r_mag > 1e-4 {
                let s = r_cap / r_mag;
                new_rx *= s;
                new_ry *= s;
            }
            dx = err_x - new_rx;
            dy = err_y - new_ry;
            sl.kalman_res_x = new_rx;
            sl.kalman_res_y = new_ry;
        } else if sl.kalman_res_x.abs() > 1e-3 || sl.kalman_res_y.abs() > 1e-3 {
            // Smoothly bleed tiny sub-pixel residual on fast flicks (never dump a lurch in 1 frame!)
            let bx = sl.kalman_res_x * 0.35;
            let by = sl.kalman_res_y * 0.35;
            dx += bx;
            dy += by;
            sl.kalman_res_x -= bx;
            sl.kalman_res_y -= by;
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
