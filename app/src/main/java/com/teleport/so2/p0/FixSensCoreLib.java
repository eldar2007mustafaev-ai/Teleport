package com.teleport.so2.p0;

public final class FixSensCoreLib {
    public static final int P_RAZOR = 1;
    public static final int P_IOS = 3;
    public static final int P_ROG = 4;
    public static final int P_ULTRA = 5;
    public static final int P_CUSTOM = 6;

    private static volatile int customChunkPx = 0;
    private static volatile int customSettleMs = 0;
    private static volatile int customFilterPct = 0;
    private static volatile int customGainPct = 100;
    private static volatile int customPredictDeci = 0;
    private static volatile int customDzCenti = 0;
    private static volatile int customNzCenti = 0;

    private FixSensCoreLib() {}

    public static void setCustomShellTuning(int predictDeci, int inertiaPct, int phaseLeadPct,
                                            int microBoostPct, int settleMs, int filterPct,
                                            int snapDeciDeg, int straightenPct) {
        customSettleMs = Math.max(0, Math.min(35, settleMs));
        customFilterPct = Math.max(0, Math.min(90, filterPct));
        customPredictDeci = Math.max(0, Math.min(50, predictDeci));
    }

    public static void setCustomChunkPx(int chunkPx) {
        customChunkPx = Math.max(0, Math.min(60, chunkPx));
    }

    public static void setCustomSensTuning(int gainPct, int gainXPct, int gainYPct, int dzCenti, int nzCenti) {
        customGainPct = Math.max(50, Math.min(250, gainPct));
        // gainX/gainY/dz/nz kept for config compatibility (no separate system axis/deadzone API).
        customDzCenti = Math.max(0, Math.min(400, dzCenti));
        customNzCenti = Math.max(0, Math.min(800, nzCenti));
    }

    public static int[] profileTuning(int presetNum) {
        return new int[] {100, 100, 100, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0};
    }

    public static float antiRecoilFactor(int presetNum) {
        return 0.0f;
    }

    private static String clearInputFlagsOnly() {
        return "setprop debug.inputconsumer.resample '' 2>/dev/null; "
                + "setprop debug.velocitytracker.strategy '' 2>/dev/null; "
                + "setprop debug.velocitytracker.alt.strategy '' 2>/dev/null; "
                + "setprop debug.input.unbuffered_dispatch '' 2>/dev/null; "
                + "setprop debug.input.log_resample_events '' 2>/dev/null; "
                + "cmd device_config set_sync_disabled_for_tests none 2>/dev/null; "
                + "cmd device_config delete input_native_boot velocitytracker_strategy 2>/dev/null; "
                + "cmd device_config delete input_native_boot velocitytracker_alt_strategy 2>/dev/null; "
                + "cmd device_config delete input_native_boot resample_touch 2>/dev/null; "
                + "cmd device_config delete input_native_boot enable_motion_event_coalescing 2>/dev/null; "
                + "cmd device_config delete input_native_boot deep_press_enabled 2>/dev/null; "
                + "cmd device_config delete input com.android.input.flags.enable_outbound_event_verification 2>/dev/null; "
                + "cmd device_config delete input com.android.input.flags.enable_inbound_event_verification 2>/dev/null; "
                + "cmd device_config delete input com.android.input.flags.enable_prediction_pruning_via_jerk_thresholding 2>/dev/null; "
                + "cmd device_config delete input com.android.input.flags.enable_motion_predictor 2>/dev/null; "
                + "cmd device_config delete input com.android.input.flags.enable_input_filter_rust_impl 2>/dev/null; "
                + "cmd device_config delete input com.android.input.flags.enable_new_touch_classifier 2>/dev/null; "
                + "cmd device_config delete input com.android.input.flags.enable_input_policy_profile 2>/dev/null; "
                + "cmd device_config delete input com.android.input.flags.enable_multi_device_same_window_stream 2>/dev/null; "
                + "cmd device_config delete input com.android.input.flags.disable_reject_palm_on_edge 2>/dev/null; "
                + "cmd device_config delete input com.android.input.flags.enable_per_window_input_rotation 2>/dev/null; "
                + "cmd device_config delete input com.android.input.flags.rate_limit_user_activity_poke_in_dispatcher 2>/dev/null; "
                + "cmd device_config delete input com.android.input.flags.remove_pointer_event_tracking_in_wm 2>/dev/null; ";
    }

    private static String clearOemTouchOnly() {
        return "settings delete global game_driver_mode 2>/dev/null; "
                + "settings delete system game_touch_mode 2>/dev/null; "
                + "settings delete secure game_touch_mode 2>/dev/null; "
                + "settings delete system game_speed_up_switch 2>/dev/null; "
                + "settings delete system auto_adjust_touch 2>/dev/null; "
                + "settings delete system touch_panel_report_rate 2>/dev/null; "
                + "settings delete global oplus_customize_touch_report_rate 2>/dev/null; "
                + "settings delete system touch_report_rate 2>/dev/null; "
                + "settings delete system oplus_customize_touch_response_speed 2>/dev/null; "
                + "settings delete global oplus_customize_touch_response_speed 2>/dev/null; "
                + "settings delete secure touch_sensitive_level 2>/dev/null; "
                + "settings delete secure touch_follow_level 2>/dev/null; "
                + "settings delete system touch_sensitive_level 2>/dev/null; "
                + "settings delete system touch_follow_level 2>/dev/null; "
                + "settings delete secure touch_resistance_area 2>/dev/null; "
                + "settings delete global gb_boosting 2>/dev/null; "
                + "settings delete secure game_touch_sensitivity 2>/dev/null; "
                + "settings delete system surface_palm_touch 2>/dev/null; "
                + "settings delete system surface_palm_swipe 2>/dev/null; "
                + "settings put system sem_enhanced_cpu_responsiveness 0 2>/dev/null; "
                + "settings put global sem_enhanced_cpu_responsiveness 0 2>/dev/null; ";
    }

    private static String clearHardPerfOnly() {
        return "setprop debug.sf.latch_unsignaled 0 2>/dev/null; "
                + "setprop debug.sf.disable_backpressure 0 2>/dev/null; "
                + "setprop debug.sf.enable_gl_backpressure 1 2>/dev/null; "
                + "setprop debug.sf.predict_hwc_composition_strategy 1 2>/dev/null; "
                + "cmd power set-fixed-performance-mode-enabled false 2>/dev/null; "
                + "settings put global adaptive_battery_management_enabled 1 2>/dev/null; "
                + "settings put global wifi_scan_always_enabled 1 2>/dev/null; "
                + "settings put global ble_scan_always_enabled 1 2>/dev/null; "
                + "settings delete secure refresh_rate_mode 2>/dev/null; "
                + "settings delete system min_refresh_rate 2>/dev/null; "
                + "settings delete system peak_refresh_rate 2>/dev/null; "
                + "settings delete system user_refresh_rate 2>/dev/null; "
                + "settings delete secure user_refresh_rate 2>/dev/null; ";
    }

    public static String buildRawToggleCmd(boolean enabled) {
        if (enabled) {
            return "settings put system pointer_speed 0 2>/dev/null; "
                    + "settings put system touch_sensitivity 1 2>/dev/null; "
                    + "settings put system touch_prediction_enabled 0 2>/dev/null; "
                    + "settings put system touch_response_delay 0 2>/dev/null; "
                    + "cmd device_config put input_native_boot enable_motion_event_coalescing false 2>/dev/null; "
                    + "cmd device_config put input_native_boot resample_touch false 2>/dev/null; "
                    + "cmd device_config put input com.android.input.flags.enable_motion_predictor false 2>/dev/null; "
                    + "setprop debug.inputconsumer.resample 0 2>/dev/null; "
                    + "setprop debug.input.unbuffered_dispatch 1 2>/dev/null;";
        }
        return clearInputFlagsOnly()
                + "settings put system pointer_speed 0 2>/dev/null; "
                + "settings delete system touch_prediction_enabled 2>/dev/null; "
                + "settings delete system touch_response_delay 2>/dev/null;";
    }

    private static int pointerSpeedForGain(int gainPct) {
        // 100 = raw 0 (default). >100 gives stronger Android pointer response.
        // Range kept within Android's valid -7..7.
        if (gainPct <= 100) return 0;
        if (gainPct <= 110) return 2;
        if (gainPct <= 125) return 3;
        if (gainPct <= 140) return 4;
        if (gainPct <= 160) return 5;
        if (gainPct <= 190) return 6;
        return 7;
    }

    private static void appendSharpTouchProps(StringBuilder sb) {
        // Safe debug props (input/touch only) inspired by raw-sharp profiles.
        sb.append("setprop debug.input.disable_smoothing 1 2>/dev/null; ");
        sb.append("setprop debug.input.smoothing 0 2>/dev/null; ");
        sb.append("setprop debug.input.kalman_filter 0 2>/dev/null; ");
        sb.append("setprop debug.input.kalman.enabled 0 2>/dev/null; ");
        sb.append("setprop debug.touch.smoothing 0 2>/dev/null; ");
        sb.append("setprop debug.touch.kalman_filter 0 2>/dev/null; ");
        sb.append("setprop debug.pointer.smoothing 0 2>/dev/null; ");
        sb.append("setprop debug.pointer.kalman_filter 0 2>/dev/null; ");
        sb.append("setprop debug.motion_event.smoothing 0 2>/dev/null; ");
        sb.append("setprop debug.oplus.touch.smooth_level 0 2>/dev/null; ");
        sb.append("setprop debug.oplus.touch.kalman_filter 0 2>/dev/null; ");
        sb.append("setprop debug.oplus.touch.edge_filter 0 2>/dev/null; ");
        sb.append("setprop debug.oplus.touch.anti_mistouch_filter 0 2>/dev/null; ");
        sb.append("setprop debug.oplus.touch.jitter_filter 0 2>/dev/null; ");
        sb.append("setprop debug.oplus.touch.jump_filter 0 2>/dev/null; ");
        sb.append("setprop debug.oplus.touch.bad_filter 0 2>/dev/null; ");
        sb.append("setprop debug.oplus.touch.averaging_filter 0 2>/dev/null; ");
        sb.append("setprop debug.oplus.touch.prediction 0 2>/dev/null; ");
        sb.append("setprop debug.oplus.touch.resample 0 2>/dev/null; ");
        sb.append("setprop debug.vendor.touch.kalman_filter 0 2>/dev/null; ");
        sb.append("setprop debug.vendor.touch.smoothing 0 2>/dev/null; ");
        sb.append("setprop debug.vendor.touch.filter 0 2>/dev/null; ");
        sb.append("setprop debug.vendor.touch.prediction 0 2>/dev/null; ");
        sb.append("setprop debug.vendor.touch.resample 0 2>/dev/null; ");
        sb.append("setprop debug.input.resample 0 2>/dev/null; ");
        sb.append("setprop debug.inputconsumer.resample 0 2>/dev/null; ");
        sb.append("setprop debug.input.resampling.enabled 0 2>/dev/null; ");
        sb.append("setprop debug.input.resampling.latency_ns 0 2>/dev/null; ");
        sb.append("setprop debug.input.resampling.min_delay_ns 0 2>/dev/null; ");
        sb.append("setprop debug.input.resampling.max_predict_ns 0 2>/dev/null; ");
        sb.append("setprop debug.input.coalesce_motion_events 0 2>/dev/null; ");
        sb.append("setprop debug.input.unbuffered_dispatch 1 2>/dev/null; ");
        sb.append("setprop debug.input.log_resample_events 0 2>/dev/null; ");
        sb.append("setprop debug.velocitytracker.strategy impulse 2>/dev/null; ");
        sb.append("setprop debug.velocitytracker.alt.strategy impulse 2>/dev/null; ");
    }

    private static void appendPredictionProps(StringBuilder sb) {
        sb.append("setprop debug.input.disable_smoothing 1 2>/dev/null; ");
        sb.append("setprop debug.input.smoothing 0 2>/dev/null; ");
        sb.append("setprop debug.input.kalman_filter 0 2>/dev/null; ");
        sb.append("setprop debug.touch.smoothing 0 2>/dev/null; ");
        sb.append("setprop debug.oplus.touch.smooth_level 0 2>/dev/null; ");
        sb.append("setprop debug.oplus.touch.kalman_filter 0 2>/dev/null; ");
        sb.append("setprop debug.oplus.touch.prediction 1 2>/dev/null; ");
        sb.append("setprop debug.input.resample 1 2>/dev/null; ");
        sb.append("setprop debug.inputconsumer.resample 1 2>/dev/null; ");
        sb.append("setprop debug.input.resampling.enabled 1 2>/dev/null; ");
        sb.append("setprop debug.input.resampling.latency_ns 0 2>/dev/null; ");
        sb.append("setprop debug.input.resampling.min_delay_ns 0 2>/dev/null; ");
        sb.append("setprop debug.input.resampling.max_predict_ns 1500000 2>/dev/null; ");
        sb.append("setprop debug.input.coalesce_motion_events 0 2>/dev/null; ");
        sb.append("setprop debug.input.unbuffered_dispatch 1 2>/dev/null; ");
        sb.append("setprop debug.velocitytracker.strategy impulse 2>/dev/null; ");
        sb.append("setprop debug.velocitytracker.alt.strategy impulse 2>/dev/null; ");
    }

    public static String buildInputShellCmd(int presetNum, int devHz) {
        int longPressMs;
        int multiPressMs;
        int reportHz;
        int oemLevel;
        boolean hardPerf;
        boolean useTouchMapper;
        boolean useInputReaderStepped;
        int pointerSpeed = 0;
        int touchMinorInterval = 1;
        boolean predictionEnabled = false;
        boolean impulseTracker = true;

        switch (presetNum) {
            case P_ULTRA:
                // Телепорт · Макс 1:1: max response
                longPressMs = 100;
                multiPressMs = 35;
                reportHz = 360;
                oemLevel = 5;
                hardPerf = true;
                useTouchMapper = true;
                useInputReaderStepped = true;
                pointerSpeed = 7;
                touchMinorInterval = 0;
                predictionEnabled = false;
                impulseTracker = true;
                break;
            case P_RAZOR:
                // Срыв · Резкий 1:1
                longPressMs = 120;
                multiPressMs = 45;
                reportHz = 360;
                oemLevel = 5;
                hardPerf = true;
                useTouchMapper = true;
                useInputReaderStepped = false;
                pointerSpeed = 6;
                touchMinorInterval = 0;
                predictionEnabled = true;
                impulseTracker = true;
                break;
            case P_ROG:
                // Баланс · Сухой 1:1
                longPressMs = 160;
                multiPressMs = 60;
                reportHz = 240;
                oemLevel = 3;
                hardPerf = false;
                useTouchMapper = true;
                useInputReaderStepped = false;
                pointerSpeed = 3;
                touchMinorInterval = 1;
                predictionEnabled = false;
                impulseTracker = true;
                break;
            case P_IOS:
                // Чистый 1:1 · Сток
                longPressMs = 210;
                multiPressMs = 90;
                reportHz = 0;
                oemLevel = 0;
                hardPerf = false;
                useTouchMapper = false;
                useInputReaderStepped = false;
                pointerSpeed = 0;
                touchMinorInterval = 1;
                predictionEnabled = false;
                impulseTracker = false;
                break;
            case P_CUSTOM:
            default:
                longPressMs = Math.max(80, Math.min(260, 115 + customSettleMs * 2));
                multiPressMs = Math.max(30, Math.min(120, 45 + customFilterPct / 2));
                reportHz = (customGainPct >= 120 || customChunkPx >= 10) ? 360 : 240;
                oemLevel = (customGainPct >= 110) ? 5 : 3;
                hardPerf = (customGainPct >= 120 || customSettleMs <= 10);
                useTouchMapper = true;
                useInputReaderStepped = (customChunkPx >= 15);
                pointerSpeed = pointerSpeedForGain(customGainPct);
                touchMinorInterval = (customFilterPct >= 40) ? 2 : ((customGainPct >= 140) ? 0 : 1);
                predictionEnabled = (customPredictDeci > 0);
                impulseTracker = true;
                break;
        }

        // Live slider overrides for all non-stock presets.
        if (presetNum != P_IOS) {
            pointerSpeed = Math.max(pointerSpeed, pointerSpeedForGain(customGainPct));
            if (customSettleMs > 0) longPressMs = Math.max(80, Math.min(260, longPressMs - (customSettleMs * 2)));
            if (customFilterPct > 0) multiPressMs = Math.max(30, Math.min(140, multiPressMs - (customFilterPct / 3)));
            if (customPredictDeci > 0) predictionEnabled = true;
            if (customChunkPx >= 15) useInputReaderStepped = true;
            if (customGainPct >= 140) { touchMinorInterval = 0; reportHz = Math.max(reportHz, 360); oemLevel = 5; hardPerf = true; }
            else if (customGainPct >= 115) { touchMinorInterval = Math.min(touchMinorInterval, 1); reportHz = Math.max(reportHz, 360); oemLevel = Math.max(oemLevel, 4); hardPerf = true; }
            else if (customGainPct >= 100) { reportHz = Math.max(reportHz, 240); oemLevel = Math.max(oemLevel, 3); }
        }

        StringBuilder sb = new StringBuilder(8192);

        // 1. Base touch response (applies real tunables)
        sb.append("settings put system pointer_speed ").append(pointerSpeed).append(" 2>/dev/null; ");
        sb.append("settings put system touch_sensitivity 1 2>/dev/null; ");
        sb.append("settings put system high_touch_sensitivity 1 2>/dev/null; ");
        sb.append("settings put system increase_touch_sensitivity 1 2>/dev/null; ");
        sb.append("settings put system touch_prediction_enabled ").append(predictionEnabled ? 1 : 0).append(" 2>/dev/null; ");
        sb.append("settings put system touch_response_delay 0 2>/dev/null; ");
        sb.append("settings put system touch_minor_interval ").append(touchMinorInterval).append(" 2>/dev/null; ");
        sb.append("settings put secure touch_exploration_enabled 0 2>/dev/null; ");
        sb.append("settings put secure tap_duration_threshold 0 2>/dev/null; ");
        sb.append("settings put secure touch_blocking_period 0 2>/dev/null; ");
        sb.append("settings put secure long_press_timeout ").append(longPressMs).append(" 2>/dev/null; ");
        sb.append("settings put secure multi_press_timeout ").append(multiPressMs).append(" 2>/dev/null; ");

        // Safe touch/input prop profiles
        if (useTouchMapper) {
            if (predictionEnabled) appendPredictionProps(sb);
            else appendSharpTouchProps(sb);
        }

        // 2. TouchInputMapper + InputReader AOSP layer
        if (useTouchMapper) {
            sb.append("cmd device_config set_sync_disabled_for_tests until_reboot 2>/dev/null; ");
            sb.append("cmd device_config put input_native_boot enable_motion_event_coalescing false 2>/dev/null; ");
            sb.append("cmd device_config put input_native_boot resample_touch ").append(predictionEnabled ? "true" : "false").append(" 2>/dev/null; ");
            sb.append("cmd device_config put input_native_boot deep_press_enabled false 2>/dev/null; ");
            sb.append("cmd device_config put input com.android.input.flags.enable_outbound_event_verification false 2>/dev/null; ");
            sb.append("cmd device_config put input com.android.input.flags.enable_inbound_event_verification false 2>/dev/null; ");
            sb.append("cmd device_config put input com.android.input.flags.enable_motion_predictor ").append(predictionEnabled ? "true" : "false").append(" 2>/dev/null; ");
            sb.append("cmd device_config put input com.android.input.flags.enable_prediction_pruning_via_jerk_thresholding ").append(predictionEnabled ? "true" : "false").append(" 2>/dev/null; ");
            sb.append("cmd device_config put input com.android.input.flags.enable_input_filter_rust_impl false 2>/dev/null; ");
            sb.append("cmd device_config put input com.android.input.flags.enable_new_touch_classifier false 2>/dev/null; ");
            sb.append("cmd device_config put input com.android.input.flags.disable_reject_palm_on_edge true 2>/dev/null; ");
            sb.append("cmd device_config put input com.android.input.flags.enable_input_policy_profile true 2>/dev/null; ");
            sb.append("cmd device_config put input com.android.input.flags.enable_multi_device_same_window_stream true 2>/dev/null; ");
            sb.append("cmd device_config put input com.android.input.flags.enable_per_window_input_rotation true 2>/dev/null; ");
            sb.append("cmd device_config put input com.android.input.flags.rate_limit_user_activity_poke_in_dispatcher true 2>/dev/null; ");
            sb.append("cmd device_config put input com.android.input.flags.remove_pointer_event_tracking_in_wm true 2>/dev/null; ");
            sb.append("setprop debug.inputconsumer.resample ").append(predictionEnabled ? "1" : "0").append(" 2>/dev/null; ");
            sb.append("setprop debug.input.unbuffered_dispatch 1 2>/dev/null; ");
            sb.append("setprop debug.input.log_resample_events 0 2>/dev/null; ");
            if (useInputReaderStepped) {
                sb.append("cmd device_config put input_native_boot velocitytracker_strategy int2 2>/dev/null; ");
                sb.append("cmd device_config put input_native_boot velocitytracker_alt_strategy int1 2>/dev/null; ");
                sb.append("setprop debug.velocitytracker.strategy int2 2>/dev/null; ");
                sb.append("setprop debug.velocitytracker.alt.strategy int1 2>/dev/null; ");
            } else if (impulseTracker) {
                sb.append("cmd device_config put input_native_boot velocitytracker_strategy impulse 2>/dev/null; ");
                sb.append("cmd device_config put input_native_boot velocitytracker_alt_strategy impulse 2>/dev/null; ");
                sb.append("setprop debug.velocitytracker.strategy impulse 2>/dev/null; ");
                sb.append("setprop debug.velocitytracker.alt.strategy impulse 2>/dev/null; ");
            } else {
                sb.append("cmd device_config delete input_native_boot velocitytracker_strategy 2>/dev/null; ");
                sb.append("cmd device_config delete input_native_boot velocitytracker_alt_strategy 2>/dev/null; ");
                sb.append("setprop debug.velocitytracker.strategy '' 2>/dev/null; ");
                sb.append("setprop debug.velocitytracker.alt.strategy '' 2>/dev/null; ");
            }
        } else {
            sb.append(clearInputFlagsOnly());
        }

        // 3. Multi-OEM hardware touch digitizer boost (Samsung OneUI / HyperOS / Oplus / Vivo / Honor)
        if (oemLevel > 0) {
            sb.append("settings put system game_touch_mode 2 2>/dev/null; ");
            sb.append("settings put secure game_touch_mode 2 2>/dev/null; ");
            sb.append("settings put global game_driver_mode 1 2>/dev/null; ");
            sb.append("settings put system game_speed_up_switch 1 2>/dev/null; ");
            sb.append("settings put system auto_adjust_touch 0 2>/dev/null; ");
            sb.append("settings put system surface_palm_touch 0 2>/dev/null; ");
            sb.append("settings put system surface_palm_swipe 0 2>/dev/null; ");
            sb.append("settings put system sem_enhanced_cpu_responsiveness 1 2>/dev/null; ");
            sb.append("settings put global sem_enhanced_cpu_responsiveness 1 2>/dev/null; ");
            sb.append("settings put secure touch_sensitive_level ").append(oemLevel).append(" 2>/dev/null; ");
            sb.append("settings put secure touch_follow_level ").append(oemLevel).append(" 2>/dev/null; ");
            sb.append("settings put system touch_sensitive_level ").append(oemLevel).append(" 2>/dev/null; ");
            sb.append("settings put system touch_follow_level ").append(oemLevel).append(" 2>/dev/null; ");
            sb.append("settings put secure touch_resistance_area 0 2>/dev/null; ");
            sb.append("settings put global gb_boosting 1 2>/dev/null; ");
            sb.append("settings put system oplus_customize_touch_response_speed 2 2>/dev/null; ");
            sb.append("settings put global oplus_customize_touch_response_speed 2 2>/dev/null; ");
            sb.append("settings put secure game_touch_sensitivity 100 2>/dev/null; ");
            if (reportHz > 0) {
                sb.append("settings put system touch_panel_report_rate ").append(reportHz).append(" 2>/dev/null; ");
                sb.append("settings put global oplus_customize_touch_report_rate ").append(reportHz).append(" 2>/dev/null; ");
                sb.append("settings put system touch_report_rate ").append(reportHz).append(" 2>/dev/null; ");
            }
        } else {
            sb.append(clearOemTouchOnly());
        }

        // 4. Touch-to-photon SurfaceFlinger zero-backpressure + Fixed-Performance + Max Hz lock
        if (hardPerf) {
            sb.append("setprop debug.sf.latch_unsignaled 1 2>/dev/null; ");
            sb.append("setprop debug.sf.disable_backpressure 1 2>/dev/null; ");
            sb.append("setprop debug.sf.enable_gl_backpressure 0 2>/dev/null; ");
            sb.append("setprop debug.sf.predict_hwc_composition_strategy 0 2>/dev/null; ");
            sb.append("cmd power set-fixed-performance-mode-enabled true 2>/dev/null; ");
            sb.append("settings put global low_power 0 2>/dev/null; ");
            sb.append("settings put global disable_window_blurs 1 2>/dev/null; ");
            sb.append("settings put global adaptive_battery_management_enabled 0 2>/dev/null; ");
            sb.append("settings put global wifi_scan_always_enabled 0 2>/dev/null; ");
            sb.append("settings put global ble_scan_always_enabled 0 2>/dev/null; ");
            if (devHz >= 90 && devHz <= 240) {
                sb.append("settings put secure refresh_rate_mode 2 2>/dev/null; ");
                sb.append("settings put system peak_refresh_rate ").append(devHz).append(".0 2>/dev/null; ");
                sb.append("settings put system min_refresh_rate ").append(devHz).append(".0 2>/dev/null; ");
                sb.append("settings put system user_refresh_rate ").append(devHz).append(" 2>/dev/null; ");
                sb.append("settings put secure user_refresh_rate ").append(devHz).append(" 2>/dev/null; ");
            }
        } else {
            sb.append(clearHardPerfOnly());
        }
        return sb.toString();
    }

    public static String buildInputResetShellCmd() {
        return clearInputFlagsOnly()
                + clearOemTouchOnly()
                + clearHardPerfOnly()
                + "settings delete secure long_press_timeout 2>/dev/null; "
                + "settings delete secure multi_press_timeout 2>/dev/null; "
                + "settings delete system touch_response_delay 2>/dev/null; "
                + "settings delete system touch_minor_interval 2>/dev/null; "
                + "settings delete system touch_prediction_enabled 2>/dev/null; "
                + "settings delete system high_touch_sensitivity 2>/dev/null; "
                + "settings delete system increase_touch_sensitivity 2>/dev/null; "
                + "settings put system pointer_speed 0 2>/dev/null; "
                + "settings put system touch_sensitivity 0 2>/dev/null;";
    }
}
