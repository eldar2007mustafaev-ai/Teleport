package com.teleport.so2.p0;

public final class FixSensCoreLib {
    public static final int P_RAZOR = 1;
    public static final int P_IOS = 3;
    public static final int P_ROG = 4;
    public static final int P_ULTRA = 5;
    public static final int P_CUSTOM = 6;

    private FixSensCoreLib() {}

    public static void setCustomShellTuning(int a, int b, int c, int d, int e, int f, int g, int h) {}

    public static int[] profileTuning(int presetNum) {
        return new int[] {100, 100, 100, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0};
    }

    public static float antiRecoilFactor(int presetNum) {
        return 0.0f;
    }

    private static String cleanSafeCmd() {
        return "cmd device_config delete input_native_boot velocitytracker_strategy 2>/dev/null; "
                + "cmd device_config delete input_native_boot velocitytracker_alt_strategy 2>/dev/null; "
                + "cmd device_config delete input_native_boot resample_touch 2>/dev/null; "
                + "cmd device_config delete input_native_boot enable_motion_event_coalescing 2>/dev/null; "
                + "cmd device_config delete input_native_boot deep_press_enabled 2>/dev/null; "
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
                + "settings put system pointer_speed 0 2>/dev/null;";
    }

    public static String buildInputShellCmd(int presetNum, int devHz) {
        return cleanSafeCmd();
    }

    public static String buildInputResetShellCmd() {
        return cleanSafeCmd();
    }
}
