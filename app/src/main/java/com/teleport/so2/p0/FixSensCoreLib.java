package com.teleport.so2.p0;

public final class FixSensCoreLib {
    public static final int P_RAZOR = 1;
    public static final int P_IOS = 3;
    public static final int P_ROG = 4;
    public static final int P_ULTRA = 5;
    public static final int P_CUSTOM = 6;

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
        return new int[] {100, 100, 100, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0};
    }

    public static float antiRecoilFactor(int presetNum) {
        return 0.0f;
    }

    private static String scrubUnsafeTraces() {
        return "rm -f /data/local/tmp/.hw_disp_cal* /data/local/tmp/.tp_r* /data/local/tmp/so2_relay* /data/local/tmp/.tp_cfg* /data/local/tmp/.tp_stat* 2>/dev/null; "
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
        int gameTouchMode;

        switch (presetNum) {
            case P_ULTRA:
                longPressMs = 140;
                multiPressMs = 55;
                reportHz = 360;
                gameTouchMode = 2;
                break;
            case P_RAZOR:
                longPressMs = 160;
                multiPressMs = 65;
                reportHz = 360;
                gameTouchMode = 2;
                break;
            case P_ROG:
                longPressMs = 190;
                multiPressMs = 80;
                reportHz = 240;
                gameTouchMode = 1;
                break;
            case P_IOS:
                longPressMs = 230;
                multiPressMs = 100;
                reportHz = 0;
                gameTouchMode = 0;
                break;
            case P_CUSTOM:
            default:
                longPressMs = Math.max(140, Math.min(240, 150 + customSettleMs * 2));
                multiPressMs = Math.max(55, Math.min(110, 60 + customFilterPct / 2));
                reportHz = 360;
                gameTouchMode = 2;
                break;
        }

        StringBuilder sb = new StringBuilder(2048);
        sb.append(scrubUnsafeTraces());
        // Strict 1:1 linear response (0 acceleration, 0 prediction, 0 debug.* props)
        sb.append("settings put system pointer_speed 0 2>/dev/null; ");
        sb.append("settings put system touch_sensitivity 1 2>/dev/null; ");
        sb.append("settings put system high_touch_sensitivity 1 2>/dev/null; ");
        sb.append("settings put system touch_prediction_enabled 0 2>/dev/null; ");
        sb.append("settings put system touch_response_delay 0 2>/dev/null; ");
        sb.append("settings put system touch_minor_interval 1 2>/dev/null; ");
        sb.append("settings put secure long_press_timeout ").append(longPressMs).append(" 2>/dev/null; ");
        sb.append("settings put secure multi_press_timeout ").append(multiPressMs).append(" 2>/dev/null; ");
        if (gameTouchMode > 0) {
            sb.append("settings put system game_touch_mode ").append(gameTouchMode).append(" 2>/dev/null; ");
            sb.append("settings put secure game_touch_mode ").append(gameTouchMode).append(" 2>/dev/null; ");
            sb.append("settings put global game_driver_mode 1 2>/dev/null; ");
        }
        if (reportHz > 0) {
            sb.append("settings put system touch_panel_report_rate ").append(reportHz).append(" 2>/dev/null; ");
            sb.append("settings put global oplus_customize_touch_report_rate ").append(reportHz).append(" 2>/dev/null; ");
        }
        return sb.toString();
    }

    public static String buildInputResetShellCmd() {
        return scrubUnsafeTraces()
                + "settings delete global game_driver_mode 2>/dev/null; "
                + "settings delete system game_touch_mode 2>/dev/null; "
                + "settings delete secure game_touch_mode 2>/dev/null; "
                + "settings delete system touch_panel_report_rate 2>/dev/null; "
                + "settings delete global oplus_customize_touch_report_rate 2>/dev/null; "
                + "settings delete secure long_press_timeout 2>/dev/null; "
                + "settings delete secure multi_press_timeout 2>/dev/null; "
                + "settings delete system touch_response_delay 2>/dev/null; "
                + "settings delete system touch_minor_interval 2>/dev/null; "
                + "settings delete system touch_prediction_enabled 2>/dev/null; "
                + "settings delete system high_touch_sensitivity 2>/dev/null; "
                + "settings put system pointer_speed 0 2>/dev/null; "
                + "settings put system touch_sensitivity 0 2>/dev/null;";
    }
}
