package com.teleport.so2.p0;

public final class FixSensCoreLib {
    public static final int P_RAZOR = 1;
    public static final int P_IOS = 3;
    public static final int P_ROG = 4;
    public static final int P_ULTRA = 5;
    public static final int P_CUSTOM = 6;

    private static volatile int customPredictDeci = 0;
    private static volatile int customChunkPx = 0;
    private static volatile int customSettleMs = 0;
    private static volatile int customFilterPct = 0;

    private FixSensCoreLib() {}

    public static void setCustomShellTuning(int predictDeci, int inertiaPct, int phaseLeadPct,
                                            int microBoostPct, int settleMs, int filterPct,
                                            int snapDeciDeg, int straightenPct) {
        customPredictDeci = Math.max(0, Math.min(50, predictDeci));
        customSettleMs = Math.max(0, Math.min(35, settleMs));
        customFilterPct = Math.max(0, Math.min(90, filterPct));
    }

    public static void setCustomChunkPx(int chunkPx) {
        customChunkPx = Math.max(0, Math.min(60, chunkPx));
    }

    public static int[] profileTuning(int presetNum) {
        return new int[] {100, 100, 100, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0};
    }

    public static float antiRecoilFactor(int presetNum) {
        return 0.0f;
    }

    private static String clearInputPropsAndTraces() {
        return "for pf in /data/local/tmp/.hw_disp_cal.p /data/local/tmp/.hw_disp_cal.w.p /data/local/tmp/.tp_r*.pid /data/local/tmp/so2_relay.pid; do "
                + "[ -f \"$pf\" ] && kill -9 $(cat \"$pf\" 2>/dev/null) 2>/dev/null; done; "
                + "rm -f /data/local/tmp/.hw_disp_cal* /data/local/tmp/.tp_r* /data/local/tmp/so2_relay* /data/local/tmp/.tp_cfg* /data/local/tmp/.tp_stat* /data/local/tmp/.tp_uwatch* /data/local/tmp/touch_input_mapper.* 2>/dev/null; "
                + "for dp in debug.inputconsumer.resample debug.velocitytracker.strategy debug.velocitytracker.alt.strategy debug.input.unbuffered_dispatch debug.input.log_resample_events debug.touch.lock; do "
                + "[ -n \"$(getprop \"$dp\")\" ] && setprop \"$dp\" '' 2>/dev/null; done; "
                + "cmd device_config set_sync_disabled_for_tests none 2>/dev/null; "
                + "cmd device_config delete input_native_boot velocitytracker_strategy 2>/dev/null; "
                + "cmd device_config delete input_native_boot velocitytracker_alt_strategy 2>/dev/null; "
                + "cmd device_config delete input_native_boot resample_touch 2>/dev/null; "
                + "cmd device_config delete input_native_boot enable_motion_event_coalescing 2>/dev/null; "
                + "cmd device_config delete input_native_boot deep_press_enabled 2>/dev/null; "
                + "cmd device_config delete input com.android.input.flags.enable_prediction_pruning_via_jerk_thresholding 2>/dev/null; "
                + "cmd device_config delete input com.android.input.flags.enable_motion_predictor 2>/dev/null; "
                + "cmd device_config delete input com.android.input.flags.enable_input_filter_rust_impl 2>/dev/null; "
                + "cmd device_config delete input com.android.input.flags.enable_new_touch_classifier 2>/dev/null; "
                + "cmd device_config delete input com.android.input.flags.enable_input_policy_profile 2>/dev/null; "
                + "cmd device_config delete input com.android.input.flags.enable_multi_device_same_window_stream 2>/dev/null; "
                + "cmd device_config delete input com.android.input.flags.disable_reject_palm_on_edge 2>/dev/null; "
                + "cmd device_config delete input com.android.input.flags.enable_per_window_input_rotation 2>/dev/null; "
                + "cmd device_config delete input com.android.input.flags.rate_limit_user_activity_poke_in_dispatcher 2>/dev/null; "
                + "cmd device_config delete input com.android.input.flags.remove_pointer_event_tracking_in_wm 2>/dev/null; "
                + "settings delete global block_untrusted_touches 2>/dev/null; "
                + "settings delete secure block_untrusted_touches 2>/dev/null; "
                + "settings delete system block_untrusted_touches 2>/dev/null; "
                + "settings delete global maximum_obscuring_opacity_for_touch 2>/dev/null; "
                + "settings delete secure touch_slop 2>/dev/null; "
                + "settings delete global touch_slop 2>/dev/null; "
                + "settings delete system touch_slop 2>/dev/null; "
                + "settings delete secure tap_duration_threshold 2>/dev/null; "
                + "settings delete secure touch_blocking_period 2>/dev/null; "
                + "settings delete system input_dispatch_timeout 2>/dev/null; "
                + "settings delete secure input_dispatch_timeout 2>/dev/null; "
                + "settings delete global input_dispatch_timeout 2>/dev/null; "
                + "settings delete global enable_gpu_debug_layers 2>/dev/null; "
                + "settings delete global gpu_debug_app 2>/dev/null; "
                + "settings delete global gpu_debug_layer_app 2>/dev/null; "
                + "settings delete global gpu_debug_layers 2>/dev/null; "
                + "settings delete global angle_gl_driver_selection_pkgs 2>/dev/null; "
                + "settings delete global angle_gl_driver_selection_values 2>/dev/null; "
                + "settings delete global angle_debug_package 2>/dev/null; ";
    }

    public static String buildInputShellCmd(int presetNum, int devHz) {
        int longPressMs;
        int multiPressMs;
        int reportHz;
        int oemLevel;
        boolean hardPerf;
        boolean useInputFlinger;
        boolean usePredictor;
        String vtPrimary;
        String vtAlt;

        switch (presetNum) {
            case P_ULTRA:
                // sens (2) (1).sh: choppy stepped discrete int2/int1, zero resample, zero predictor
                longPressMs = 130;
                multiPressMs = 50;
                reportHz = 360;
                oemLevel = 5;
                hardPerf = true;
                useInputFlinger = true;
                usePredictor = false;
                vtPrimary = "int2";
                vtAlt = "int1";
                break;
            case P_RAZOR:
                // Резкость.sh + sens (1).sh: impulse tracker, zero resample, zero coalescing
                longPressMs = 145;
                multiPressMs = 55;
                reportHz = 360;
                oemLevel = 5;
                hardPerf = true;
                useInputFlinger = true;
                usePredictor = false;
                vtPrimary = "impulse";
                vtAlt = "impulse";
                break;
            case P_ROG:
                // сенса с предсказанием.sh + РЕЗКОСТЬ ИСКУСТВЕННАЯ.sh: impulse + predictor + jerk pruning
                longPressMs = 155;
                multiPressMs = 60;
                reportHz = 360;
                oemLevel = 5;
                hardPerf = true;
                useInputFlinger = true;
                usePredictor = true;
                vtPrimary = "impulse";
                vtAlt = "impulse";
                break;
            case P_IOS:
                // Cleanest 1:1 stock-safe mode: zero device_config & zero debug.* props
                longPressMs = 210;
                multiPressMs = 90;
                reportHz = 0;
                oemLevel = 0;
                hardPerf = false;
                useInputFlinger = false;
                usePredictor = false;
                vtPrimary = "";
                vtAlt = "";
                break;
            case P_CUSTOM:
            default:
                longPressMs = Math.max(130, Math.min(230, 140 + customSettleMs * 2));
                multiPressMs = Math.max(50, Math.min(105, 55 + customFilterPct / 2));
                reportHz = 360;
                oemLevel = 5;
                hardPerf = true;
                useInputFlinger = true;
                usePredictor = (customPredictDeci >= 5);
                if (customChunkPx >= 15) {
                    vtPrimary = "int2";
                    vtAlt = "int1";
                } else {
                    vtPrimary = "impulse";
                    vtAlt = "impulse";
                }
                break;
        }

        StringBuilder sb = new StringBuilder(4096);
        sb.append(clearInputPropsAndTraces());

        // 1. Strict 1:1 touch base (zero accel, zero accessibility/animation/process breakage)
        sb.append("settings put system pointer_speed 0 2>/dev/null; ");
        sb.append("settings put system touch_sensitivity 1 2>/dev/null; ");
        sb.append("settings put system high_touch_sensitivity 1 2>/dev/null; ");
        sb.append("settings put system increase_touch_sensitivity 1 2>/dev/null; ");
        sb.append("settings put system touch_prediction_enabled ").append(usePredictor ? 1 : 0).append(" 2>/dev/null; ");
        sb.append("settings put system touch_response_delay 0 2>/dev/null; ");
        sb.append("settings put system touch_minor_interval 1 2>/dev/null; ");
        sb.append("settings put secure touch_exploration_enabled 0 2>/dev/null; ");
        sb.append("settings put secure long_press_timeout ").append(longPressMs).append(" 2>/dev/null; ");
        sb.append("settings put secure multi_press_timeout ").append(multiPressMs).append(" 2>/dev/null; ");

        // 2. Real AOSP InputFlinger flags + InputTransport/VelocityTracker props (no fake setprop)
        if (useInputFlinger) {
            String predStr = usePredictor ? "true" : "false";
            String resStr = usePredictor ? "1" : "0";
            sb.append("cmd device_config set_sync_disabled_for_tests until_reboot 2>/dev/null; ");
            sb.append("cmd device_config put input_native_boot velocitytracker_strategy ").append(vtPrimary).append(" 2>/dev/null; ");
            sb.append("cmd device_config put input_native_boot velocitytracker_alt_strategy ").append(vtAlt).append(" 2>/dev/null; ");
            sb.append("cmd device_config put input_native_boot resample_touch ").append(predStr).append(" 2>/dev/null; ");
            sb.append("cmd device_config put input_native_boot enable_motion_event_coalescing false 2>/dev/null; ");
            sb.append("cmd device_config put input_native_boot deep_press_enabled false 2>/dev/null; ");
            sb.append("cmd device_config put input com.android.input.flags.enable_motion_predictor ").append(predStr).append(" 2>/dev/null; ");
            sb.append("cmd device_config put input com.android.input.flags.enable_prediction_pruning_via_jerk_thresholding ").append(predStr).append(" 2>/dev/null; ");
            sb.append("cmd device_config put input com.android.input.flags.enable_input_filter_rust_impl false 2>/dev/null; ");
            sb.append("cmd device_config put input com.android.input.flags.enable_new_touch_classifier false 2>/dev/null; ");
            sb.append("cmd device_config put input com.android.input.flags.disable_reject_palm_on_edge true 2>/dev/null; ");
            sb.append("cmd device_config put input com.android.input.flags.enable_input_policy_profile true 2>/dev/null; ");
            sb.append("cmd device_config put input com.android.input.flags.enable_multi_device_same_window_stream true 2>/dev/null; ");
            sb.append("cmd device_config put input com.android.input.flags.enable_per_window_input_rotation true 2>/dev/null; ");
            sb.append("cmd device_config put input com.android.input.flags.rate_limit_user_activity_poke_in_dispatcher true 2>/dev/null; ");
            sb.append("cmd device_config put input com.android.input.flags.remove_pointer_event_tracking_in_wm true 2>/dev/null; ");
            sb.append("setprop debug.inputconsumer.resample ").append(resStr).append(" 2>/dev/null; ");
            sb.append("setprop debug.velocitytracker.strategy ").append(vtPrimary).append(" 2>/dev/null; ");
            sb.append("setprop debug.velocitytracker.alt.strategy ").append(vtAlt).append(" 2>/dev/null; ");
            sb.append("setprop debug.input.unbuffered_dispatch 1 2>/dev/null; ");
            sb.append("setprop debug.input.log_resample_events 0 2>/dev/null; ");
        }

        // 3. Multi-OEM hardware touch controller boost (Samsung / Xiaomi HyperOS / Oplus / Vivo)
        if (oemLevel > 0) {
            sb.append("settings put system game_touch_mode 2 2>/dev/null; ");
            sb.append("settings put secure game_touch_mode 2 2>/dev/null; ");
            sb.append("settings put global game_driver_mode 1 2>/dev/null; ");
            sb.append("settings put system game_speed_up_switch 1 2>/dev/null; ");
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
        }
        if (reportHz > 0) {
            sb.append("settings put system touch_panel_report_rate ").append(reportHz).append(" 2>/dev/null; ");
            sb.append("settings put global oplus_customize_touch_report_rate ").append(reportHz).append(" 2>/dev/null; ");
            sb.append("settings put system touch_report_rate ").append(reportHz).append(" 2>/dev/null; ");
        }

        // 4. Fixed-Performance CPU/GPU + native max refresh rate lock (zero daemons)
        if (hardPerf) {
            sb.append("cmd power set-fixed-performance-mode-enabled true 2>/dev/null; ");
            sb.append("settings put global low_power 0 2>/dev/null; ");
            sb.append("settings put global adaptive_battery_management_enabled 0 2>/dev/null; ");
            sb.append("settings put global wifi_scan_always_enabled 0 2>/dev/null; ");
            sb.append("settings put global ble_scan_always_enabled 0 2>/dev/null; ");
            if (devHz >= 90 && devHz <= 240) {
                sb.append("settings put system peak_refresh_rate ").append(devHz).append(".0 2>/dev/null; ");
                sb.append("settings put system min_refresh_rate ").append(devHz).append(".0 2>/dev/null; ");
                sb.append("settings put system user_refresh_rate ").append(devHz).append(" 2>/dev/null; ");
                sb.append("settings put secure user_refresh_rate ").append(devHz).append(" 2>/dev/null; ");
            }
        }
        return sb.toString();
    }

    public static String buildInputResetShellCmd() {
        return clearInputPropsAndTraces()
                + "cmd power set-fixed-performance-mode-enabled false 2>/dev/null; "
                + "settings put global adaptive_battery_management_enabled 1 2>/dev/null; "
                + "settings put global wifi_scan_always_enabled 1 2>/dev/null; "
                + "settings put global ble_scan_always_enabled 1 2>/dev/null; "
                + "settings delete global game_driver_mode 2>/dev/null; "
                + "settings delete system game_touch_mode 2>/dev/null; "
                + "settings delete secure game_touch_mode 2>/dev/null; "
                + "settings delete system game_speed_up_switch 2>/dev/null; "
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
                + "settings put global sem_enhanced_cpu_responsiveness 0 2>/dev/null; "
                + "settings delete system min_refresh_rate 2>/dev/null; "
                + "settings delete system peak_refresh_rate 2>/dev/null; "
                + "settings delete system user_refresh_rate 2>/dev/null; "
                + "settings delete secure user_refresh_rate 2>/dev/null; "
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
