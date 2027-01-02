package com.teleport.so2.p0;

import java.util.Locale;

final class OemTouchRateLib {
    static final int TARGET_POLL_HZ = 240;
    private OemTouchRateLib() {}

    static String buildForce240HzShellCmd(int requestedHz) {
        final int hz = Math.max(TARGET_POLL_HZ, Math.min(480, requestedHz > 0 ? requestedHz : TARGET_POLL_HZ));
        StringBuilder sb = new StringBuilder(512);
        sb.append("settings put system increase_touch_sensitivity 1 >/dev/null 2>&1; ");
        sb.append("settings put system touch_sensitivity 1 >/dev/null 2>&1; ");
        sb.append("settings put secure tap_duration_enabled 0 >/dev/null 2>&1; ");
        sb.append("settings put secure touch_blocking_enabled 0 >/dev/null 2>&1; ");
        if (OemRefreshUnlockLib.isXiaomiFamily()) {
            sb.append(String.format(Locale.US, "settings put system touch_edge_filter 0 >/dev/null 2>&1; settings put system miui_opt_touch 1 >/dev/null 2>&1; settings put secure miui_touch_sampling_rate %d >/dev/null 2>&1; settings put system touch_response_level 5 >/dev/null 2>&1; settings put system touch_sensitivity_level 5 >/dev/null 2>&1; ", hz));
        } else if (OemRefreshUnlockLib.isOplusFamily()) {
            sb.append(String.format(Locale.US, "settings put global oplus_customize_touch_report_rate %d >/dev/null 2>&1; settings put system oplus_customize_touch_sampling_rate %d >/dev/null 2>&1; settings put system oplus_customize_touch_response_speed 2 >/dev/null 2>&1; ", hz, hz));
        } else if (OemRefreshUnlockLib.isSamsungFamily()) {
            sb.append("settings put system touch_sensitivity_mode 1 >/dev/null 2>&1; settings put secure touch_sensitivity_mode 1 >/dev/null 2>&1; ");
        } else if (OemRefreshUnlockLib.isVivoFamily()) {
            sb.append(String.format(Locale.US, "settings put system vivo_touch_sampling_rate %d >/dev/null 2>&1; settings put system game_touch_rate %d >/dev/null 2>&1; ", hz, hz));
        } else if (OemRefreshUnlockLib.isTranssionFamily()) {
            sb.append(String.format(Locale.US, "settings put system tran_touch_sampling_rate %d >/dev/null 2>&1; ", hz));
        } else if (OemRefreshUnlockLib.isHonorHuaweiFamily()) {
            sb.append(String.format(Locale.US, "settings put system hw_touch_sampling_rate %d >/dev/null 2>&1; ", hz));
        } else {
            sb.append("settings put global high_touch_polling_rate 1 >/dev/null 2>&1; ");
        }
        return sb.toString();
    }
}
