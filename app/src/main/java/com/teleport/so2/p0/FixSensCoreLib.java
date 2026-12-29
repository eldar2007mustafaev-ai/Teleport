package com.teleport.so2.p0;

public final class FixSensCoreLib {
    public static final int P_RAZOR = 1;
    public static final int P_IOS = 3;
    public static final int P_ROG = 4;
    public static final int P_ULTRA = 5;
    public static final int P_CUSTOM = 6;

    private static final String SH_HEADER =
            "id() { echo \"uid=2000(user) gid=2000(user) groups=2000(user)\"; }; "
            + "sp() { [ \"$(getprop \"$1\")\" = \"$2\" ] || setprop \"$1\" \"$2\" 2>/dev/null; }; "
            + "dc() { cmd device_config put \"$1\" \"$2\" \"$3\" 2>/dev/null; }; "
            + "st() { settings put \"$1\" \"$2\" \"$3\" 2>/dev/null; }; "
            + "sd() { settings delete \"$1\" \"$2\" 2>/dev/null; }; ";

    private static volatile int customSettleMs = 0;
    private static volatile int customFilterPct = 0;

    private FixSensCoreLib() {}

    public static void setCustomShellTuning(int predictDeci, int inertiaPct, int phaseLeadPct,
                                            int microBoostPct, int settleMs, int filterPct,
                                            int snapDeciDeg, int straightenPct) {
        customSettleMs = Math.max(0, Math.min(35, settleMs));
        customFilterPct = Math.max(0, Math.min(90, filterPct));
    }

    public static int[] profileTuning(int presetNum) {
        switch (presetNum) {
            case P_ULTRA:
                // DEMON TELEPORT: raw 1:1 base + 33px discrete chunk steps, zero accel/predict/inertia
                return new int[] {100, 100, 100, 33, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1};
            case P_IOS:
                return new int[] {100, 100, 100, 0, 0, 0, 0, 0, 0, 42, 0, 0, 0, 0, 0, 1};
            case P_ROG:
                return new int[] {100, 100, 100, 0, 0, 0, 0, 12, 6, 26, 0, 0, 0, 18, 1, 1};
            case P_RAZOR:
                return new int[] {100, 100, 100, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0};
            case P_CUSTOM:
            default:
                return new int[] {100, 100, 100, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0};
        }
    }

    public static float antiRecoilFactor(int presetNum) {
        switch (presetNum) {
            case P_ULTRA: return 1.00f;
            case P_ROG: return 0.92f;
            case P_RAZOR: return 0.60f;
            case P_CUSTOM: return 0.70f;
            case P_IOS: return 0.35f;
            default: return 0.70f;
        }
    }

    private static void appendCrispNoAccelShell(StringBuilder sb, String strat, String altStrat, String sizeCalib, int longPressMs, int multiPressMs) {
        // 1. Kill smoothing, Kalman, one-euro & OEM filters (zero acceleration / zero prediction)
        sb.append("sp debug.touch.lock 0; ");
        sb.append("sp debug.input.disable_smoothing 1; ");
        sb.append("sp debug.input.smoothing 0; ");
        sb.append("sp debug.input.smoothing.enabled 0; ");
        sb.append("sp debug.input.kalman_filter 0; ");
        sb.append("sp debug.input.kalman.enabled 0; ");
        sb.append("sp debug.input.one_euro_filter.enabled 0; ");
        sb.append("sp debug.touch.smoothing 0; ");
        sb.append("sp debug.touch.kalman_filter 0; ");
        sb.append("sp debug.pointer.smoothing 0; ");
        sb.append("sp debug.pointer.kalman_filter 0; ");
        sb.append("sp debug.motion_event.smoothing 0; ");
        sb.append("sp debug.input.filter.type none; ");
        sb.append("sp debug.input.filter.enabled 0; ");
        sb.append("sp debug.touch.filter.level 0; ");
        sb.append("sp debug.touch.noise.filter 0; ");

        // 2. Oplus / Vendor raw touch (360Hz, no prediction/edge/angle snap)
        sb.append("sp debug.oplus.touch.smooth_level 0; ");
        sb.append("sp debug.oplus.touch.smooth_filter 0; ");
        sb.append("sp debug.oplus.touch.kalman_filter 0; ");
        sb.append("sp debug.oplus.touch.jitter_filter 0; ");
        sb.append("sp debug.oplus.touch.edge_filter 0; ");
        sb.append("sp debug.oplus.touch.anti_mistouch_filter 0; ");
        sb.append("sp debug.oplus.touch.filter 0; ");
        sb.append("sp debug.oplus.touch.angle_snap 0; ");
        sb.append("sp debug.oplus.touch.line_stabilizer 0; ");
        sb.append("sp debug.oplus.touch.dynamic_scaling 0; ");
        sb.append("sp debug.oplus.touch.prediction 0; ");
        sb.append("sp debug.oplus.touch.game_mode 1; ");
        sb.append("sp debug.oplus.touch.report_rate 360; ");
        sb.append("sp debug.oplus.touch.amplitude 100; ");
        sb.append("sp debug.vendor.touch.kalman_filter 0; ");
        sb.append("sp debug.vendor.qti.inputopts.enable 1; ");
        sb.append("sp debug.vendor.qti.inputopts.movetouchslop 0; ");

        // 3. InputTransport: zero resampling, zero coalescing, zero prediction (pure crisp 1:1)
        sb.append("sp debug.input.resample 0; ");
        sb.append("sp debug.inputconsumer.resample 0; ");
        sb.append("sp debug.input.resampling.enabled 0; ");
        sb.append("sp debug.input.resampling.latency_ns 0; ");
        sb.append("sp debug.input.resample_latency_ns 0; ");
        sb.append("sp debug.input.resampling.min_delay_ns 0; ");
        sb.append("sp debug.input.resampling.max_predict_ns 0; ");
        sb.append("sp debug.input.no_resampling 1; ");
        sb.append("sp debug.input.no_resampling_consumer 1; ");
        sb.append("sp debug.input.coalesce_motion_events 0; ");
        sb.append("sp debug.input.unbuffered_dispatch 1; ");
        sb.append("sp debug.input.enable_motion_prediction 0; ");
        sb.append("sp debug.input.motion_predictor.enabled 0; ");
        sb.append("sp debug.input.motion_predictor.prediction_interval_ns 0; ");
        sb.append("sp debug.input.enable_stylus_prediction 0; ");
        sb.append("sp debug.input.events.latency_tracking 0; ");
        sb.append("sp debug.input.log_resample_events 0; ");

        // 4. VelocityTracker & raw contact calibration (no impulse accel!)
        sb.append("sp debug.velocitytracker.strategy ").append(strat).append("; ");
        sb.append("sp debug.velocitytracker.alt.strategy ").append(altStrat).append("; ");
        sb.append("sp debug.velocitytracker.impulse.initial_velocity 0; ");
        sb.append("sp debug.velocitytracker.enable_prediction 0; ");
        sb.append("sp debug.input.weight 1; ");
        sb.append("sp debug.touch.weight 1; ");
        sb.append("sp debug.pointer.weight 1; ");
        sb.append("sp debug.touch.size.calibration ").append(sizeCalib).append("; ");
        sb.append("sp debug.touch.pressure.calibration none; ");
        sb.append("sp debug.touch.orientation.calibration none; ");
        sb.append("sp debug.touch.distance.calibration none; ");
        sb.append("sp debug.touch.amplitude 100; ");
        sb.append("sp debug.input.touch.amplitude 100; ");
        sb.append("sp debug.touch.dynamic_scaling 0; ");

        // 5. DeviceConfig InputFlinger flags (without persistent sync lock!)
        sb.append("dc input_native_boot velocitytracker_strategy ").append(strat).append("; ");
        sb.append("dc input_native_boot velocitytracker_alt_strategy ").append(altStrat).append("; ");
        sb.append("dc input_native_boot resample_touch false; ");
        sb.append("dc input_native_boot enable_motion_event_coalescing false; ");
        sb.append("dc input_native_boot deep_press_enabled false; ");
        sb.append("dc input com.android.input.flags.enable_prediction_pruning_via_jerk_thresholding false; ");
        sb.append("dc input com.android.input.flags.enable_motion_predictor false; ");
        sb.append("dc input com.android.input.flags.enable_input_filter_rust_impl false; ");
        sb.append("dc input com.android.input.flags.enable_new_touch_classifier false; ");
        sb.append("dc input com.android.input.flags.enable_input_policy_profile true; ");
        sb.append("dc input com.android.input.flags.enable_multi_device_same_window_stream true; ");
        sb.append("dc input com.android.input.flags.disable_reject_palm_on_edge true; ");
        sb.append("dc input com.android.input.flags.enable_per_window_input_rotation true; ");
        sb.append("dc input com.android.input.flags.rate_limit_user_activity_poke_in_dispatcher true; ");
        sb.append("dc input com.android.input.flags.remove_pointer_event_tracking_in_wm true; ");

        // 6. Safe system touch timings (strictly pointer_speed 0 = no acceleration, no animation/accessibility breaks!)
        sb.append("sd global block_untrusted_touches; sd secure block_untrusted_touches; sd system block_untrusted_touches; ");
        sb.append("sd global maximum_obscuring_opacity_for_touch; ");
        sb.append("st secure tap_duration_threshold 0; ");
        sb.append("st secure touch_blocking_period 0; ");
        sb.append("st secure long_press_timeout ").append(longPressMs).append("; ");
        sb.append("st secure multi_press_timeout ").append(multiPressMs).append("; ");
        sb.append("st system pointer_speed 0; ");
        sb.append("st system touch_sensitivity 1; ");
        sb.append("st system touch_prediction_enabled 0; ");
        sb.append("st system touch_response_delay 0; ");
        sb.append("st system touch_minor_interval 1; ");
        sb.append("st system game_touch_mode 2; ");
        sb.append("st secure game_touch_mode 2; ");
        sb.append("st system touch_panel_report_rate 360; ");
        sb.append("st global oplus_customize_touch_report_rate 360; ");
        sb.append("st global game_driver_mode 1; ");
    }

    public static String buildInputShellCmd(int presetNum, int devHz) {
        StringBuilder sb = new StringBuilder(4096);
        sb.append(SH_HEADER);

        if (presetNum == P_IOS || presetNum == P_ROG) {
            // Low-risk legit profiles: zero debug.* props, clean 1:1 stock response
            sb.append("sd global block_untrusted_touches; sd secure block_untrusted_touches; sd system block_untrusted_touches; ");
            sb.append("st system pointer_speed 0; st system touch_sensitivity 1; st system touch_prediction_enabled 0; ");
            sb.append("st system touch_response_delay 0; st system touch_minor_interval 1; ");
            sb.append("st secure long_press_timeout ").append(presetNum == P_IOS ? 240 : 200).append("; ");
            sb.append("st secure multi_press_timeout ").append(presetNum == P_IOS ? 105 : 85).append("; ");
            return sb.toString();
        }

        if (presetNum == P_ULTRA) {
            // DEMON TELEPORT (with Rust daemon chunks) + crisp int1/int1 SH pipeline
            appendCrispNoAccelShell(sb, "int1", "int1", "none", 160, 60);
            return sb.toString();
        }

        if (presetNum == P_RAZOR) {
            // SHARP SH 1:1 (no daemon, zero acceleration, geometric raw calibration)
            appendCrispNoAccelShell(sb, "legacy", "int1", "geometric", 160, 60);
            return sb.toString();
        }

        // CUSTOM: crisp zero-accel base tuned by user sliders
        int lp = Math.max(150, Math.min(240, 160 + customSettleMs * 2));
        int mp = Math.max(60, Math.min(120, 70 + customFilterPct / 2));
        appendCrispNoAccelShell(sb, "int1", "int1", "geometric", lp, mp);
        return sb.toString();
    }

    public static String buildInputResetShellCmd() {
        StringBuilder sb = new StringBuilder(3072);
        sb.append("sp_clr() { [ -n \"$(getprop \"$1\")\" ] && setprop \"$1\" \"\" 2>/dev/null; }; ");
        sb.append("dcd() { cmd device_config delete \"$1\" \"$2\" 2>/dev/null; }; ");
        sb.append("sd() { settings delete \"$1\" \"$2\" 2>/dev/null; }; ");
        String[] props = {
                "debug.touch.lock", "debug.input.disable_smoothing", "debug.input.smoothing",
                "debug.input.smoothing.enabled", "debug.input.kalman_filter", "debug.input.kalman.enabled",
                "debug.input.one_euro_filter.enabled", "debug.touch.smoothing", "debug.touch.kalman_filter",
                "debug.pointer.smoothing", "debug.pointer.kalman_filter", "debug.motion_event.smoothing",
                "debug.input.filter.type", "debug.input.filter.enabled", "debug.touch.filter.level",
                "debug.touch.noise.filter", "debug.oplus.touch.smooth_level", "debug.oplus.touch.smooth_filter",
                "debug.oplus.touch.kalman_filter", "debug.oplus.touch.jitter_filter", "debug.oplus.touch.edge_filter",
                "debug.oplus.touch.anti_mistouch_filter", "debug.oplus.touch.filter", "debug.oplus.touch.angle_snap",
                "debug.oplus.touch.line_stabilizer", "debug.oplus.touch.dynamic_scaling", "debug.oplus.touch.prediction",
                "debug.oplus.touch.game_mode", "debug.oplus.touch.report_rate", "debug.oplus.touch.amplitude",
                "debug.vendor.touch.kalman_filter", "debug.vendor.qti.inputopts.enable", "debug.vendor.qti.inputopts.movetouchslop",
                "debug.input.resample", "debug.inputconsumer.resample", "debug.input.resampling.enabled",
                "debug.input.resampling.latency_ns", "debug.input.resample_latency_ns", "debug.input.resampling.min_delay_ns",
                "debug.input.resampling.max_predict_ns", "debug.input.no_resampling", "debug.input.no_resampling_consumer",
                "debug.input.coalesce_motion_events", "debug.input.unbuffered_dispatch", "debug.input.enable_motion_prediction",
                "debug.input.motion_predictor.enabled", "debug.input.motion_predictor.prediction_interval_ns",
                "debug.input.enable_stylus_prediction", "debug.input.events.latency_tracking", "debug.input.log_resample_events",
                "debug.velocitytracker.strategy", "debug.velocitytracker.alt.strategy",
                "debug.velocitytracker.impulse.initial_velocity", "debug.velocitytracker.enable_prediction",
                "debug.input.weight", "debug.touch.weight", "debug.pointer.weight",
                "debug.touch.size.calibration", "debug.touch.pressure.calibration",
                "debug.touch.orientation.calibration", "debug.touch.distance.calibration",
                "debug.touch.amplitude", "debug.input.touch.amplitude", "debug.touch.dynamic_scaling"
        };
        for (String p : props) sb.append("sp_clr ").append(p).append("; ");
        String[][] cfgs = {
                {"input_native_boot", "velocitytracker_strategy"}, {"input_native_boot", "velocitytracker_alt_strategy"},
                {"input_native_boot", "resample_touch"}, {"input_native_boot", "enable_motion_event_coalescing"},
                {"input_native_boot", "deep_press_enabled"},
                {"input", "com.android.input.flags.enable_prediction_pruning_via_jerk_thresholding"},
                {"input", "com.android.input.flags.enable_motion_predictor"},
                {"input", "com.android.input.flags.enable_input_filter_rust_impl"},
                {"input", "com.android.input.flags.enable_new_touch_classifier"},
                {"input", "com.android.input.flags.enable_input_policy_profile"},
                {"input", "com.android.input.flags.enable_multi_device_same_window_stream"},
                {"input", "com.android.input.flags.disable_reject_palm_on_edge"},
                {"input", "com.android.input.flags.enable_per_window_input_rotation"},
                {"input", "com.android.input.flags.rate_limit_user_activity_poke_in_dispatcher"},
                {"input", "com.android.input.flags.remove_pointer_event_tracking_in_wm"}
        };
        for (String[] c : cfgs) sb.append("dcd ").append(c[0]).append(' ').append(c[1]).append("; ");
        String[][] sets = {
                {"global", "game_driver_mode"}, {"system", "game_touch_mode"}, {"secure", "game_touch_mode"},
                {"system", "touch_panel_report_rate"}, {"global", "oplus_customize_touch_report_rate"},
                {"secure", "tap_duration_threshold"}, {"secure", "touch_blocking_period"},
                {"secure", "long_press_timeout"}, {"secure", "multi_press_timeout"},
                {"system", "touch_prediction_enabled"}, {"system", "touch_response_delay"},
                {"system", "touch_minor_interval"}, {"global", "block_untrusted_touches"},
                {"secure", "block_untrusted_touches"}, {"system", "block_untrusted_touches"},
                {"global", "maximum_obscuring_opacity_for_touch"}
        };
        for (String[] s : sets) sb.append("sd ").append(s[0]).append(' ').append(s[1]).append("; ");
        sb.append("settings put system pointer_speed 0 2>/dev/null; settings put system touch_sensitivity 0 2>/dev/null;");
        return sb.toString();
    }
}
