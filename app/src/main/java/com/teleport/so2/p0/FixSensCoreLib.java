package com.teleport.so2.p0;

import com.teleport.so2.p4.*;

/**
 * FixSens Core — combines the user-supplied GODMODE touch shell profiles with
 * Java-side sensitivity profile tables (chunking, prediction, anti-recoil grip).
 *
 * Strictly shell + Java: no C/C++/native/JNI code is added here.
 * Safety: never writes animation scales, accessibility_enabled or refresh-rate locks.
 */
public final class FixSensCoreLib {

    public static final int P_RAZOR = 1;
    public static final int P_IOS = 3;
    public static final int P_ROG = 4;
    public static final int P_ULTRA = 5;
    public static final int P_CUSTOM = 6;

    private FixSensCoreLib() {}

    // Live custom-profile parameters used to shape the non-daemon system touch
    // profile (no relay/daemon required). Updated from TeleportEngine before commit.
    private static volatile int customPredictDeci = 0;
    private static volatile int customInertiaPct = 0;
    private static volatile int customPhaseLeadPct = 0;
    private static volatile int customMicroBoostPct = 0;
    private static volatile int customSettleMs = 0;
    private static volatile int customFilterPct = 0;
    private static volatile int customSnapDeciDeg = 0;
    private static volatile int customStraightenPct = 0;

    public static void setCustomShellTuning(int predictDeci, int inertiaPct, int phaseLeadPct,
                                            int microBoostPct, int settleMs, int filterPct,
                                            int snapDeciDeg, int straightenPct) {
        customPredictDeci = Math.max(0, Math.min(50, predictDeci));
        customInertiaPct = Math.max(0, Math.min(60, inertiaPct));
        customPhaseLeadPct = Math.max(0, Math.min(400, phaseLeadPct));
        customMicroBoostPct = Math.max(0, Math.min(60, microBoostPct));
        customSettleMs = Math.max(0, Math.min(35, settleMs));
        customFilterPct = Math.max(0, Math.min(90, filterPct));
        customSnapDeciDeg = Math.max(0, Math.min(150, snapDeciDeg));
        customStraightenPct = Math.max(0, Math.min(55, straightenPct));
    }

    /**
     * Per-profile FixSens tuning:
     * [gain, gainX, gainY, chunk, predict, inertia, phaseLead, microBoost,
     *  settleMs, touchFilter, dz, nz, snap, straighten, anchor, antiTremorRecoil]
     */
    public static int[] profileTuning(int presetNum) {
        switch (presetNum) {
            case P_ULTRA:
                // DEMON (video 1, chunked flick aim): in-game 1.40 / 1.40 / 0.00 / 0.00.
                // Default 50% power -> 33px chunk steps (~11% screen span, like the video).
                // Relay DSP stays strictly raw 1:1 between teleport chunks: no prediction,
                // no inertia, no smoothing, zero deadzone/noise zone.
                return new int[] {100, 100, 100, 33, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1};
            case P_IOS:
                // SMOOTH 1:1: resampling + soft filtering, no chunks, no daemon.
                return new int[] {100, 100, 100, 0, 0, 0, 0, 0, 0, 42, 0, 0, 0, 0, 0, 1};
            case P_ROG:
                // SOFT CONTROL: smooth tracking + anti-tremor, no chunks, no daemon.
                return new int[] {100, 100, 100, 0, 0, 0, 0, 12, 6, 26, 0, 0, 0, 18, 1, 1};
            case P_RAZOR:
                // SHARP NO-DAEMON: pure raw 1:1, zero acceleration/inertia/prediction.
                return new int[] {100, 100, 100, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0};
            case P_CUSTOM:
            default:
                // Manual profile (non-daemon): neutral base for personal tuning.
                return new int[] {100, 100, 100, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0};
        }
    }

    /**
     * Java-side anti-recoil / grip factor (ported from the uploaded fixsens
     * SensitivityProfile concept). 1.0 = maximum vertical recoil grip.
     */
    public static float antiRecoilFactor(int presetNum) {
        switch (presetNum) {
            case P_ULTRA: return 1.00f; // Demon: max recoil grip
            case P_ROG: return 0.92f;   // Soft control: steady spray
            case P_RAZOR: return 0.60f; // Raw sharp: no synthetic boost
            case P_CUSTOM: return 0.70f;
            case P_IOS: return 0.35f;
            default: return 0.70f;
        }
    }

    private static void sp(StringBuilder sb, String key, String val) {
        sb.append("sp ").append(key).append(' ').append(val).append("; ");
    }

    private static void dc(StringBuilder sb, String ns, String key, String val) {
        sb.append("dc ").append(ns).append(' ').append(key).append(' ').append(val).append("; ");
    }

    private static void st(StringBuilder sb, String ns, String key, String val) {
        sb.append("st ").append(ns).append(' ').append(key).append(' ').append(val).append("; ");
    }

    private static void sd(StringBuilder sb, String ns, String key) {
        sb.append("sd ").append(ns).append(' ').append(key).append("; ");
    }

    private static void appendCommonFilterKill(StringBuilder sb) {
        // AOSP TouchInputMapper smoothing / Kalman / one-euro / filters off
        sp(sb, "debug.touch.lock", "0");
        sp(sb, "debug.input.disable_smoothing", "1");
        sp(sb, "debug.input.smoothing", "0");
        sp(sb, "debug.input.smoothing.enabled", "0");
        sp(sb, "debug.input.kalman_filter", "0");
        sp(sb, "debug.input.kalman.enabled", "0");
        sp(sb, "debug.input.one_euro_filter.enabled", "0");
        sp(sb, "debug.touch.smoothing", "0");
        sp(sb, "debug.touch.kalman_filter", "0");
        sp(sb, "debug.pointer.smoothing", "0");
        sp(sb, "debug.pointer.kalman_filter", "0");
        sp(sb, "debug.motion_event.smoothing", "0");
        sp(sb, "debug.input.filter.type", "none");
        sp(sb, "debug.input.filter.enabled", "0");
        sp(sb, "debug.touch.filter.level", "0");
        sp(sb, "debug.touch.noise.filter", "0");
        // Oplus / ColorOS / Realme UI / OxygenOS touch filters off
        sp(sb, "debug.oplus.touch.smooth_level", "0");
        sp(sb, "debug.oplus.touch.smooth_filter", "0");
        sp(sb, "debug.oplus.touch.kalman_filter", "0");
        sp(sb, "debug.oplus.touch.jitter_filter", "0");
        sp(sb, "debug.oplus.touch.edge_filter", "0");
        sp(sb, "debug.oplus.touch.anti_mistouch_filter", "0");
        sp(sb, "debug.oplus.touch.filter", "0");
        sp(sb, "debug.oplus.touch.angle_snap", "0");
        sp(sb, "debug.oplus.touch.line_stabilizer", "0");
        sp(sb, "debug.oplus.touch.dynamic_scaling", "0");
        // Vendor (Qualcomm / MTK / generic)
        sp(sb, "debug.vendor.touch.kalman_filter", "0");
        sp(sb, "debug.vendor.qti.inputopts.enable", "1");
        sp(sb, "debug.vendor.qti.inputopts.movetouchslop", "0");
        sp(sb, "debug.input.weight", "1");
        sp(sb, "debug.touch.weight", "1");
        sp(sb, "debug.pointer.weight", "1");
    }

    private static void appendCommonSystemBasics(StringBuilder sb, int longPressMs) {
        st(sb, "secure", "tap_duration_threshold", "0");
        st(sb, "secure", "touch_blocking_period", "0");
        st(sb, "secure", "long_press_timeout", String.valueOf(longPressMs));
        st(sb, "secure", "multi_press_timeout", "80");
        st(sb, "secure", "touch_exploration_enabled", "0");
        st(sb, "secure", "touch_slop", "0");
        st(sb, "global", "touch_slop", "0");
        st(sb, "system", "touch_sensitivity", "1");
        st(sb, "system", "pointer_speed", "0");
        st(sb, "system", "touch_response_delay", "0");
        st(sb, "system", "touch_minor_interval", "1");
        st(sb, "global", "block_untrusted_touches", "0");
        st(sb, "system", "input_dispatch_timeout", "0");
        st(sb, "secure", "input_dispatch_timeout", "0");
        st(sb, "global", "input_dispatch_timeout", "0");
        sp(sb, "debug.sf.disable_backpressure", "0");
        sp(sb, "debug.sf.enable_gl_backpressure", "1");
        sp(sb, "debug.sf.latch_unsignaled", "0");
    }

    private static void appendOplusGameTouchMax(StringBuilder sb) {
        // ColorOS/RealmeUI touch HAL max mode (ignored safely on other OEMs)
        sp(sb, "debug.oplus.touch.game_mode", "1");
        sp(sb, "debug.oplus.touch.report_rate", "360");
        sd(sb, "global", "game_driver_mode");
        sd(sb, "system", "game_touch_mode");
        sd(sb, "secure", "game_touch_mode");
        sd(sb, "system", "touch_panel_report_rate");
        sd(sb, "global", "oplus_customize_touch_report_rate");
        st(sb, "system", "game_touch_mode", "2");
        st(sb, "secure", "game_touch_mode", "2");
        st(sb, "system", "touch_panel_report_rate", "360");
        st(sb, "global", "oplus_customize_touch_report_rate", "360");
        st(sb, "global", "game_driver_mode", "1");
    }

    private static void appendInputFlingerFlags(StringBuilder sb, boolean predict, boolean strong) {
        if (strong) {
            dc(sb, "input", "com.android.input.flags.enable_input_filter_rust_impl", "false");
            dc(sb, "input", "com.android.input.flags.enable_new_touch_classifier", "false");
            dc(sb, "input", "com.android.input.flags.disable_reject_palm_on_edge", "true");
            dc(sb, "input", "com.android.input.flags.enable_per_window_input_rotation", "true");
            dc(sb, "input", "com.android.input.flags.rate_limit_user_activity_poke_in_dispatcher", "true");
            dc(sb, "input", "com.android.input.flags.remove_pointer_event_tracking_in_wm", "true");
        }
        dc(sb, "input", "com.android.input.flags.enable_prediction_pruning_via_jerk_thresholding", predict ? "true" : "false");
        dc(sb, "input", "com.android.input.flags.enable_input_policy_profile", "true");
        dc(sb, "input", "com.android.input.flags.enable_multi_device_same_window_stream", "true");
        dc(sb, "input", "com.android.input.flags.enable_motion_predictor", predict ? "true" : "false");
        dc(sb, "input_native_boot", "enable_motion_event_coalescing", "false");
        dc(sb, "input_native_boot", "deep_press_enabled", "false");
    }

    /**
     * Builds the complete system touch shell profile for the active preset.
     * All commands are idempotent and fail-safe (2>/dev/null) on any OEM/ROM.
     */
    public static String buildInputShellCmd(int presetNum, int devHz) {
        StringBuilder sb = new StringBuilder(8192);
        sb.append(StealthShellLib.ID_SPOOF);
        sb.append("sp() { [ \"$(getprop \"$1\")\" = \"$2\" ] || setprop \"$1\" \"$2\" 2>/dev/null; }; ");
        sb.append("dc() { cmd device_config put \"$1\" \"$2\" \"$3\" 2>/dev/null; }; ");
        sb.append("st() { settings put \"$1\" \"$2\" \"$3\" 2>/dev/null; }; ");
        sb.append("sd() { settings delete \"$1\" \"$2\" 2>/dev/null; }; ");

        // Scrub leftover legacy profile property from older builds (Warden marker)
        sp(sb, StrVault.m(192837465, new byte[]{12,-47,-81,47,61,24,-111,35,2,55,-28,77,-17,84,-71,-19,93,-36,91,97,90,80}), "\"\"");
        sp(sb, StrVault.m(192837466, new byte[]{10,106,68,-116,90,-67,56,-93,-68,55,-115,80,-51,-90}), "\"\"");
        appendCommonFilterKill(sb);

        if (presetNum == P_IOS) {
            // iOS smooth 1:1: keep resampling enabled with zero prediction horizon,
            // no impulse tracker, stock-like calibration, gentle thresholds.
            // Relay handles the actual kalman smoothing.
            sp(sb, "debug.input.resample", "1");
            sp(sb, "debug.inputconsumer.resample", "1");
            sp(sb, "debug.inputconsumer.resample", "true");
            sp(sb, "debug.input.resampling.enabled", "1");
            sp(sb, "debug.input.resampling.latency_ns", "0");
            sp(sb, "debug.input.resample_latency_ns", "0");
            sp(sb, "debug.input.resampling.min_delay_ns", "0");
            sp(sb, "debug.input.resampling.max_predict_ns", "0");
            sp(sb, "debug.input.coalesce_motion_events", "0");
            sp(sb, "debug.input.events.latency_tracking", "0");
            sp(sb, "debug.input.log_resample_events", "0");
            sp(sb, "debug.input.unbuffered_dispatch", "1");
            sp(sb, "debug.input.no_resampling", "0");
            sp(sb, "debug.input.no_resampling_consumer", "0");
            sp(sb, "debug.input.enable_motion_prediction", "0");
            sp(sb, "debug.input.motion_predictor.enabled", "0");
            sp(sb, "debug.input.enable_stylus_prediction", "0");
            sp(sb, "debug.velocitytracker.strategy", "int1");
            sp(sb, "debug.velocitytracker.alt.strategy", "int1");
            sp(sb, "debug.velocitytracker.enable_prediction", "0");
            sp(sb, "debug.oplus.touch.prediction", "0");
            sp(sb, "debug.touch.size.calibration", "box");
            sp(sb, "debug.touch.pressure.calibration", "amplitude");
            sp(sb, "debug.touch.orientation.calibration", "vector");
            sp(sb, "debug.touch.distance.calibration", "none");
            dc(sb, "input_native_boot", "velocitytracker_strategy", "int1");
            dc(sb, "input_native_boot", "velocitytracker_alt_strategy", "int1");
            dc(sb, "input_native_boot", "resample_touch", "true");
            appendInputFlingerFlags(sb, false, false);
            appendCommonSystemBasics(sb, 150);
            st(sb, "secure", "multi_press_timeout", "110");
            st(sb, "system", "touch_prediction_enabled", "0");
            return sb.toString();
        }

        // Non-iOS power profiles: crisp, zero-smoothing, zero-coalescing chunks.
        appendCommonSystemBasics(sb, 200);
        appendOplusGameTouchMax(sb);
        sp(sb, "debug.input.coalesce_motion_events", "0");
        sp(sb, "debug.input.events.latency_tracking", "0");
        sp(sb, "debug.input.log_resample_events", "0");
        sp(sb, "debug.input.unbuffered_dispatch", "1");

        if (presetNum == P_ULTRA) {
            // DEMON (video 1, "сенса кусками", in-game 1.40 / 1.40 / 0.00 / 0.00):
            // uploaded discrete-chunks / chunks-max shell (int1/int1, full raw input).
            // The system side must NOT resample, coalesce or predict, otherwise
            // InputTransport smooths over the relay's teleport chunks.
            sp(sb, "debug.input.resample", "0");
            sp(sb, "debug.inputconsumer.resample", "0");
            sp(sb, "debug.inputconsumer.resample", "false");
            sp(sb, "debug.input.resampling.enabled", "0");
            sp(sb, "debug.input.resampling.latency_ns", "0");
            sp(sb, "debug.input.resample_latency_ns", "0");
            sp(sb, "debug.input.resampling.min_delay_ns", "0");
            sp(sb, "debug.input.resampling.max_predict_ns", "0");
            sp(sb, "debug.input.no_resampling", "1");
            sp(sb, "debug.input.no_resampling_consumer", "1");
            sp(sb, "debug.input.enable_motion_prediction", "0");
            sp(sb, "debug.input.motion_predictor.enabled", "0");
            sp(sb, "debug.input.motion_predictor.prediction_interval_ns", "0");
            sp(sb, "debug.input.enable_stylus_prediction", "0");
            sp(sb, "debug.velocitytracker.strategy", "int1");
            sp(sb, "debug.velocitytracker.alt.strategy", "int1");
            sp(sb, "debug.velocitytracker.impulse.initial_velocity", "0");
            sp(sb, "debug.velocitytracker.enable_prediction", "0");
            sp(sb, "debug.oplus.touch.prediction", "0");
            sp(sb, "debug.input.slop", "0");
            sp(sb, "debug.touch.slop", "0");
            sp(sb, "debug.input.touch_slop", "0");
            sp(sb, "debug.touch.size.calibration", "none");
            sp(sb, "debug.touch.pressure.calibration", "none");
            sp(sb, "debug.touch.orientation.calibration", "none");
            sp(sb, "debug.touch.distance.calibration", "none");
            sp(sb, "debug.touch.amplitude", "100");
            sp(sb, "debug.input.touch.amplitude", "100");
            sp(sb, "debug.oplus.touch.amplitude", "100");
            sp(sb, "debug.touch.dynamic_scaling", "0");
            dc(sb, "input_native_boot", "velocitytracker_strategy", "int1");
            dc(sb, "input_native_boot", "velocitytracker_alt_strategy", "int1");
            dc(sb, "input_native_boot", "resample_touch", "false");
            appendInputFlingerFlags(sb, false, true);
            st(sb, "system", "touch_prediction_enabled", "0");
            st(sb, "system", "game_speed_up_switch", "0");
            st(sb, "secure", "long_press_timeout", "160");
            st(sb, "secure", "multi_press_timeout", "60");
            return sb.toString();
        }

        if (presetNum == P_RAZOR) {
            // SHARP NO-DAEMON (video 2, in-game 0.26 / 0.26 / 0.06 / 0.00, gyro off):
            // uploaded "esports linear 1:1" shell — zero resampling/prediction,
            // legacy/int1 tracker, raw contact calibration, no filters, no chunks.
            sp(sb, "debug.input.resample", "0");
            sp(sb, "debug.inputconsumer.resample", "0");
            sp(sb, "debug.inputconsumer.resample", "false");
            sp(sb, "debug.input.resampling.enabled", "0");
            sp(sb, "debug.input.resampling.latency_ns", "0");
            sp(sb, "debug.input.resample_latency_ns", "0");
            sp(sb, "debug.input.resampling.min_delay_ns", "0");
            sp(sb, "debug.input.resampling.max_predict_ns", "0");
            sp(sb, "debug.input.no_resampling", "1");
            sp(sb, "debug.input.no_resampling_consumer", "1");
            sp(sb, "debug.input.enable_motion_prediction", "0");
            sp(sb, "debug.input.motion_predictor.enabled", "0");
            sp(sb, "debug.input.motion_predictor.prediction_interval_ns", "0");
            sp(sb, "debug.input.enable_stylus_prediction", "0");
            sp(sb, "debug.velocitytracker.strategy", "legacy");
            sp(sb, "debug.velocitytracker.alt.strategy", "int1");
            sp(sb, "debug.velocitytracker.impulse.initial_velocity", "0");
            sp(sb, "debug.velocitytracker.enable_prediction", "0");
            sp(sb, "debug.oplus.touch.prediction", "0");
            sp(sb, "debug.input.slop", "0");
            sp(sb, "debug.touch.slop", "0");
            sp(sb, "debug.input.touch_slop", "0");
            sp(sb, "debug.touch.size.calibration", "geometric");
            sp(sb, "debug.touch.pressure.calibration", "none");
            sp(sb, "debug.touch.orientation.calibration", "none");
            sp(sb, "debug.touch.distance.calibration", "none");
            sp(sb, "debug.touch.amplitude", "100");
            sp(sb, "debug.input.touch.amplitude", "100");
            sp(sb, "debug.oplus.touch.amplitude", "100");
            sp(sb, "debug.touch.dynamic_scaling", "0");
            dc(sb, "input_native_boot", "velocitytracker_strategy", "legacy");
            dc(sb, "input_native_boot", "velocitytracker_alt_strategy", "int1");
            dc(sb, "input_native_boot", "resample_touch", "false");
            appendInputFlingerFlags(sb, false, true);
            st(sb, "system", "touch_prediction_enabled", "0");
            st(sb, "secure", "long_press_timeout", "160");
            st(sb, "secure", "multi_press_timeout", "60");
            return sb.toString();
        }

        if (presetNum == P_ROG) {
            // SOFT CONTROL (no daemon): smooth tracking with light one-euro filter,
            // lsq2 velocity tracker and gentle axis stabilisation.
            sp(sb, "debug.input.resample", "0");
            sp(sb, "debug.inputconsumer.resample", "0");
            sp(sb, "debug.inputconsumer.resample", "false");
            sp(sb, "debug.input.resampling.enabled", "0");
            sp(sb, "debug.input.resampling.latency_ns", "0");
            sp(sb, "debug.input.resample_latency_ns", "0");
            sp(sb, "debug.input.resampling.min_delay_ns", "0");
            sp(sb, "debug.input.resampling.max_predict_ns", "0");
            sp(sb, "debug.input.no_resampling", "1");
            sp(sb, "debug.input.no_resampling_consumer", "1");
            sp(sb, "debug.input.enable_motion_prediction", "0");
            sp(sb, "debug.input.motion_predictor.enabled", "0");
            sp(sb, "debug.input.motion_predictor.prediction_interval_ns", "0");
            sp(sb, "debug.input.enable_stylus_prediction", "0");
            sp(sb, "debug.input.disable_smoothing", "0");
            sp(sb, "debug.input.filter.enabled", "1");
            sp(sb, "debug.input.filter.type", "one_euro");
            sp(sb, "debug.input.one_euro_filter.enabled", "1");
            sp(sb, "debug.touch.filter.level", "1");
            sp(sb, "debug.touch.noise.filter", "1");
            sp(sb, "debug.oplus.touch.jitter_filter", "1");
            sp(sb, "debug.oplus.touch.smooth_level", "1");
            sp(sb, "debug.oplus.touch.smooth_filter", "0");
            sp(sb, "debug.oplus.touch.angle_snap", "1");
            sp(sb, "debug.oplus.touch.line_stabilizer", "1");
            sp(sb, "debug.oplus.touch.filter", "0");
            sp(sb, "debug.velocitytracker.strategy", "lsq2");
            sp(sb, "debug.velocitytracker.alt.strategy", "lsq2");
            sp(sb, "debug.velocitytracker.enable_prediction", "0");
            sp(sb, "debug.oplus.touch.prediction", "0");
            sp(sb, "debug.touch.size.calibration", "box");
            sp(sb, "debug.touch.pressure.calibration", "amplitude");
            sp(sb, "debug.touch.orientation.calibration", "vector");
            sp(sb, "debug.touch.distance.calibration", "none");
            sp(sb, "debug.touch.amplitude", "100");
            sp(sb, "debug.input.touch.amplitude", "100");
            sp(sb, "debug.oplus.touch.amplitude", "100");
            sp(sb, "debug.touch.dynamic_scaling", "0");
            dc(sb, "input_native_boot", "velocitytracker_strategy", "lsq2");
            dc(sb, "input_native_boot", "velocitytracker_alt_strategy", "lsq2");
            dc(sb, "input_native_boot", "resample_touch", "false");
            appendInputFlingerFlags(sb, false, false);
            st(sb, "system", "touch_prediction_enabled", "0");
            st(sb, "secure", "long_press_timeout", "220");
            st(sb, "secure", "multi_press_timeout", "100");
            return sb.toString();
        }

        // CUSTOM (no daemon): manual sliders shape the system touch pipeline.
        boolean smoothMode = customFilterPct >= 15 || customInertiaPct >= 10 || customSettleMs >= 6;
        boolean boostMode = customPredictDeci >= 15 || customMicroBoostPct >= 15
                || customPhaseLeadPct >= 180 || customSnapDeciDeg >= 40;
        String customStrat = smoothMode ? "lsq2" : (boostMode ? "impulse" : "int1");
        String customStratAlt = smoothMode ? "lsq2" : (boostMode ? "impulse" : "int1");
        sp(sb, "debug.input.resample", "0");
        sp(sb, "debug.inputconsumer.resample", "0");
        sp(sb, "debug.inputconsumer.resample", "false");
        sp(sb, "debug.input.resampling.enabled", "0");
        sp(sb, "debug.input.resampling.latency_ns", "0");
        sp(sb, "debug.input.resample_latency_ns", "0");
        sp(sb, "debug.input.resampling.min_delay_ns", "0");
        sp(sb, "debug.input.resampling.max_predict_ns", "0");
        sp(sb, "debug.input.no_resampling", "1");
        sp(sb, "debug.input.no_resampling_consumer", "1");
        sp(sb, "debug.input.enable_motion_prediction", boostMode ? "1" : "0");
        sp(sb, "debug.input.motion_predictor.enabled", boostMode ? "1" : "0");
        sp(sb, "debug.input.motion_predictor.prediction_interval_ns", "0");
        sp(sb, "debug.input.enable_stylus_prediction", "0");
        if (smoothMode) {
            int lvl = Math.max(1, Math.min(3, 1 + customFilterPct / 30));
            sp(sb, "debug.input.disable_smoothing", "0");
            sp(sb, "debug.input.filter.enabled", "1");
            sp(sb, "debug.input.filter.type", "one_euro");
            sp(sb, "debug.input.one_euro_filter.enabled", "1");
            sp(sb, "debug.touch.filter.level", String.valueOf(lvl));
            sp(sb, "debug.touch.noise.filter", "1");
            sp(sb, "debug.oplus.touch.jitter_filter", "1");
            sp(sb, "debug.oplus.touch.smooth_level", "1");
            sp(sb, "debug.oplus.touch.smooth_filter", "0");
            sp(sb, "debug.oplus.touch.angle_snap", "1");
            sp(sb, "debug.oplus.touch.line_stabilizer", "1");
            sp(sb, "debug.touch.size.calibration", "box");
            sp(sb, "debug.touch.pressure.calibration", "amplitude");
            sp(sb, "debug.touch.orientation.calibration", "vector");
        } else {
            sp(sb, "debug.input.disable_smoothing", "1");
            sp(sb, "debug.input.filter.enabled", "0");
            sp(sb, "debug.input.filter.type", "none");
            sp(sb, "debug.touch.size.calibration", "none");
            sp(sb, "debug.touch.pressure.calibration", "none");
            sp(sb, "debug.touch.orientation.calibration", "none");
        }
        sp(sb, "debug.velocitytracker.strategy", customStrat);
        sp(sb, "debug.velocitytracker.alt.strategy", customStratAlt);
        if (boostMode) sp(sb, "debug.velocitytracker.impulse.initial_velocity", "1");
        sp(sb, "debug.velocitytracker.enable_prediction", boostMode ? "1" : "0");
        sp(sb, "debug.oplus.touch.prediction", boostMode ? "1" : "0");
        sp(sb, "debug.touch.distance.calibration", "none");
        sp(sb, "debug.touch.amplitude", "100");
        sp(sb, "debug.input.touch.amplitude", "100");
        sp(sb, "debug.oplus.touch.amplitude", "100");
        sp(sb, "debug.touch.dynamic_scaling", "0");
        dc(sb, "input_native_boot", "velocitytracker_strategy", customStrat);
        dc(sb, "input_native_boot", "velocitytracker_alt_strategy", customStratAlt);
        dc(sb, "input_native_boot", "resample_touch", "false");
        appendInputFlingerFlags(sb, boostMode, smoothMode);
        st(sb, "system", "touch_prediction_enabled", boostMode ? "1" : "0");
        st(sb, "secure", "long_press_timeout", String.valueOf(160 + Math.min(80, customSettleMs * 2)));
        st(sb, "secure", "multi_press_timeout", String.valueOf(80 + Math.min(60, customFilterPct)));
        return sb.toString();
    }

    /**
     * Fully restores stock input properties/settings touched by any FixSens profile.
     */
    public static String buildInputResetShellCmd() {
        StringBuilder sb = new StringBuilder(4096);
        sb.append(StealthShellLib.ID_SPOOF);
        sb.append("sp() { setprop \"$1\" \"$2\" 2>/dev/null; }; ");
        sb.append("dcd() { cmd device_config delete \"$1\" \"$2\" 2>/dev/null; }; ");
        sb.append("sd() { settings delete \"$1\" \"$2\" 2>/dev/null; }; ");

        String[] props = {
                StrVault.m(192837465, new byte[]{12,-47,-81,47,61,24,-111,35,2,55,-28,77,-17,84,-71,-19,93,-36,91,97,90,80}),
                StrVault.m(192837466, new byte[]{10,106,68,-116,90,-67,56,-93,-68,55,-115,80,-51,-90}),
                "debug.touch.lock",
                "debug.input.disable_smoothing", "debug.input.smoothing", "debug.input.smoothing.enabled",
                "debug.input.kalman_filter", "debug.input.kalman.enabled", "debug.input.one_euro_filter.enabled",
                "debug.touch.smoothing", "debug.touch.kalman_filter", "debug.pointer.smoothing",
                "debug.pointer.kalman_filter", "debug.motion_event.smoothing", "debug.input.filter.type",
                "debug.input.filter.enabled", "debug.touch.filter.level", "debug.touch.noise.filter",
                "debug.oplus.touch.smooth_level", "debug.oplus.touch.smooth_filter",
                "debug.oplus.touch.kalman_filter", "debug.oplus.touch.jitter_filter",
                "debug.oplus.touch.edge_filter", "debug.oplus.touch.anti_mistouch_filter",
                "debug.oplus.touch.filter", "debug.oplus.touch.angle_snap",
                "debug.oplus.touch.line_stabilizer", "debug.oplus.touch.dynamic_scaling",
                "debug.oplus.touch.game_mode", "debug.oplus.touch.report_rate",
                "debug.vendor.touch.kalman_filter", "debug.vendor.qti.inputopts.enable",
                "debug.vendor.qti.inputopts.movetouchslop",
                "debug.input.weight", "debug.touch.weight", "debug.pointer.weight",
                "debug.input.resample", "debug.inputconsumer.resample",
                "debug.input.resampling.enabled", "debug.input.resampling.latency_ns",
                "debug.input.resample_latency_ns", "debug.input.resampling.min_delay_ns",
                "debug.input.resampling.max_predict_ns", "debug.input.coalesce_motion_events",
                "debug.input.events.latency_tracking", "debug.input.log_resample_events",
                "debug.input.unbuffered_dispatch", "debug.input.no_resampling",
                "debug.input.no_resampling_consumer", "debug.input.enable_motion_prediction",
                "debug.input.motion_predictor.enabled", "debug.input.motion_predictor.prediction_interval_ns",
                "debug.input.enable_stylus_prediction", "debug.velocitytracker.strategy",
                "debug.velocitytracker.alt.strategy", "debug.velocitytracker.impulse.initial_velocity",
                "debug.velocitytracker.enable_prediction", "debug.oplus.touch.prediction",
                "debug.input.slop", "debug.touch.slop", "debug.input.touch_slop",
                "debug.touch.size.calibration", "debug.touch.pressure.calibration",
                "debug.touch.orientation.calibration", "debug.touch.distance.calibration",
                "debug.touch.amplitude", "debug.input.touch.amplitude", "debug.oplus.touch.amplitude",
                "debug.oplus.touch.density",
                "debug.sf.disable_backpressure", "debug.sf.enable_gl_backpressure", "debug.sf.latch_unsignaled"
        };
        for (String p : props) sp(sb, p, "\"\"");

        String[][] cfg = {
                {"input_native_boot", "velocitytracker_strategy"},
                {"input_native_boot", "velocitytracker_alt_strategy"},
                {"input_native_boot", "resample_touch"},
                {"input_native_boot", "enable_motion_event_coalescing"},
                {"input_native_boot", "deep_press_enabled"},
                {"input", "com.android.input.flags.enable_prediction_pruning_via_jerk_thresholding"},
                {"input", "com.android.input.flags.enable_input_policy_profile"},
                {"input", "com.android.input.flags.enable_multi_device_same_window_stream"},
                {"input", "com.android.input.flags.enable_input_filter_rust_impl"},
                {"input", "com.android.input.flags.enable_motion_predictor"},
                {"input", "com.android.input.flags.enable_new_touch_classifier"},
                {"input", "com.android.input.flags.disable_reject_palm_on_edge"},
                {"input", "com.android.input.flags.enable_per_window_input_rotation"},
                {"input", "com.android.input.flags.rate_limit_user_activity_poke_in_dispatcher"},
                {"input", "com.android.input.flags.remove_pointer_event_tracking_in_wm"}
        };
        for (String[] c : cfg) {
            sb.append("dcd ").append(c[0]).append(' ').append(c[1]).append("; ");
        }

        String[][] settings = {
                {"global", "game_driver_mode"},
                {"system", "game_touch_mode"},
                {"secure", "game_touch_mode"},
                {"system", "touch_panel_report_rate"},
                {"global", "oplus_customize_touch_report_rate"},
                {"secure", "tap_duration_threshold"},
                {"secure", "touch_blocking_period"},
                {"secure", "long_press_timeout"},
                {"secure", "multi_press_timeout"},
                {"secure", "touch_exploration_enabled"},
                {"secure", "touch_slop"},
                {"global", "touch_slop"},
                {"system", "touch_sensitivity"},
                {"system", "pointer_speed"},
                {"system", "touch_prediction_enabled"},
                {"system", "touch_response_delay"},
                {"system", "touch_minor_interval"},
                {"system", "game_speed_up_switch"},
                {"global", "block_untrusted_touches"},
                {"secure", "block_untrusted_touches"},
                {"system", "block_untrusted_touches"},
                {"global", "maximum_obscuring_opacity_for_touch"},
                {"system", "input_dispatch_timeout"},
                {"secure", "input_dispatch_timeout"},
                {"global", "input_dispatch_timeout"}
        };
        for (String[] s : settings) {
            sd(sb, s[0], s[1]);
        }
        // Restore neutral pointer/sensitivity values matching stock (old reset did this too)
        st(sb, "system", "pointer_speed", "0");
        st(sb, "system", "touch_sensitivity", "0");
        return sb.toString();
    }
}
