package com.teleport.so2.p0;

import java.util.Locale;

final class OemTouchRateLib {
    static final int TARGET_POLL_HZ = 240;
    private OemTouchRateLib() {}

    static String buildForce240HzShellCmd(int requestedHz) {
        final int hz = Math.max(TARGET_POLL_HZ, Math.min(480, requestedHz > 0 ? requestedHz : TARGET_POLL_HZ));
        StringBuilder sb = new StringBuilder(1024);
        sb.append(String.format(Locale.US,
                "settings put system pointer_speed 0 2>/dev/null; settings put system touch_prediction_enabled 0 2>/dev/null; " +
                "settings put system touch_response_delay 0 2>/dev/null; settings delete system touch_slop 2>/dev/null; " +
                "settings put secure tap_duration_enabled 0 2>/dev/null; settings put secure touch_blocking_enabled 0 2>/dev/null; " +
                "settings put secure tap_duration_threshold 0 2>/dev/null; settings put secure touch_blocking_period 0 2>/dev/null; " +
                "settings delete system touch_and_hold_delay 2>/dev/null; settings delete secure touch_and_hold_delay 2>/dev/null; " +
                "settings put system input_dispatcher_max_events_per_sec %d 2>/dev/null; settings put system motion_engine_enabled 0 2>/dev/null; " +
                "settings put secure touch_exploration_enabled 0 2>/dev/null; settings put system pointer_location 0 2>/dev/null; " +
                "cmd device_config put input_native_boot deep_press_enabled false 2>/dev/null; " +
                "settings put system touch_sampling_rate %d 2>/dev/null; settings put secure touch_sampling_rate %d 2>/dev/null; " +
                "settings put system touch_panel_report_rate %d 2>/dev/null; settings put system touch_report_rate %d 2>/dev/null; ",
                hz, hz, hz, hz, hz));
        if (OemRefreshUnlockLib.isXiaomiFamily()) {
            sb.append(String.format(Locale.US, "settings put system touch_edge_filter 0 2>/dev/null; settings put secure touch_edge_filter 0 2>/dev/null; settings put system miui_opt_touch 1 2>/dev/null; settings put secure miui_touch_sampling_rate %d 2>/dev/null; settings put system touch_response_level 5 2>/dev/null; settings put system touch_sensitivity_level 5 2>/dev/null; setprop persist.vendor.touch.rate %d 2>/dev/null; setprop sys.tp.grip_enable 0 2>/dev/null; ", hz, hz));
        } else if (OemRefreshUnlockLib.isOplusFamily()) {
            sb.append(String.format(Locale.US, "settings put global oplus_customize_touch_report_rate %d 2>/dev/null; settings put system oplus_customize_touch_sampling_rate %d 2>/dev/null; settings put secure oplus_touch_sampling_rate %d 2>/dev/null; settings put system touch_response_speed %d 2>/dev/null; settings put system game_touch_response %d 2>/dev/null; setprop persist.oplus.tp.rate %d 2>/dev/null; ", hz, hz, hz, hz, hz, hz));
        } else if (OemRefreshUnlockLib.isSamsungFamily()) {
            sb.append(String.format(Locale.US, "settings put system auto_adjust_touch 0 2>/dev/null; settings put system touch_sensitivity_mode 1 2>/dev/null; settings put secure touch_sensitivity_mode 1 2>/dev/null; setprop persist.sys.tsp.rate %d 2>/dev/null; ", hz));
        } else if (OemRefreshUnlockLib.isVivoFamily()) {
            sb.append(String.format(Locale.US, "settings put system vivo_touch_sampling_rate %d 2>/dev/null; settings put system game_touch_rate %d 2>/dev/null; setprop persist.vivo.tp.rate %d 2>/dev/null; ", hz, hz, hz));
        } else if (OemRefreshUnlockLib.isTranssionFamily()) {
            sb.append(String.format(Locale.US, "settings put system tran_touch_sampling_rate %d 2>/dev/null; setprop persist.vendor.tp.rate %d 2>/dev/null; ", hz, hz));
        } else if (OemRefreshUnlockLib.isHonorHuaweiFamily()) {
            sb.append(String.format(Locale.US, "settings put system hw_touch_sampling_rate %d 2>/dev/null; setprop persist.vendor.touch.sampling_rate %d 2>/dev/null; ", hz, hz));
        }
        return sb.toString();
    }
}
