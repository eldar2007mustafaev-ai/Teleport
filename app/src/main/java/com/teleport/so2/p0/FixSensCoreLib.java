package com.teleport.so2.p0;

public final class FixSensCoreLib {
    public static final int P_RAZOR = 1;
    public static final int P_IOS = 3;
    public static final int P_ROG = 4;
    public static final int P_ULTRA = 5;
    public static final int P_CUSTOM = 6;


    private FixSensCoreLib() {}


    public static int[] profileTuning(int presetNum) {
        switch (presetNum) {
            case P_ULTRA:
                // DEMON TELEPORT MAX: strict 1:1 linear (0 accel/predict/inertia/smoothing),
                // 38px teleport chunks + 1.00x distance-locked phaseLead (185) & microBoost (24)
                return new int[] {100, 100, 100, 38, 0, 0, 185, 24, 0, 0, 0, 0, 3, 22, 0, 1};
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


    private static String scrubBanTriggers() {
        return "cmd device_config delete input_native_boot velocitytracker_strategy 2>/dev/null; "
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
                + "settings delete global input_dispatch_timeout 2>/dev/null; ";
    }


    public static String buildInputResetShellCmd() {
        return scrubBanTriggers()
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
                + "settings put system pointer_speed 0 2>/dev/null; "
                + "settings put system touch_sensitivity 0 2>/dev/null;";
    }
}
