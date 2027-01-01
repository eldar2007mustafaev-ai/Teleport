package com.teleport.so2.p0;

final class OemLightAutoOptLib {
    static final String[][] LIGHT_OPT_KEYS = new String[][]{
            {"global", "disable_window_blurs"},
            {"global", "low_power"},
            {"global", "wifi_scan_always_enabled"},
            {"global", "ble_scan_always_enabled"}
    };
    private OemLightAutoOptLib() {}

    static String buildLightAutoOptCmd(boolean enable) {
        StringBuilder sb = new StringBuilder();
        if (enable) {
            sb.append("settings put global low_power 0 2>/dev/null; ");
            sb.append("settings put global disable_window_blurs 1 2>/dev/null; ");
            sb.append("settings put global wifi_scan_always_enabled 0 2>/dev/null; ");
            sb.append("settings put global ble_scan_always_enabled 0 2>/dev/null; ");
        } else {
            sb.append("settings put global disable_window_blurs 0 2>/dev/null; ");
            sb.append("settings put global wifi_scan_always_enabled 1 2>/dev/null; ");
            sb.append("settings put global ble_scan_always_enabled 1 2>/dev/null; ");
        }
        return sb.toString();
    }
}
