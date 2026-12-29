package com.teleport.so2.p0;

final class OemCpuBoostLib {
    private OemCpuBoostLib() {}

    private static String safeTargetPkg() {
        try {
            String p = TeleportEngine.getBlurryTargetPackage();
            if (p != null && p.matches("[a-zA-Z0-9._]{3,120}")) return p;
        } catch (Throwable ignored) {}
        return "";
    }

    static String buildCpuOptimizeCmd(boolean enable) {
        StringBuilder sb = new StringBuilder(512);
        String pkg = safeTargetPkg();
        if (enable) {
            sb.append("cmd power set-fixed-performance-mode-enabled true 2>/dev/null; ");
            sb.append("settings put global low_power 0 2>/dev/null; ");
            sb.append("settings put global adaptive_battery_management_enabled 0 2>/dev/null; ");
            sb.append("settings put global wifi_scan_always_enabled 0 2>/dev/null; ");
            sb.append("settings put global ble_scan_always_enabled 0 2>/dev/null; ");
            sb.append("settings put system sem_enhanced_cpu_responsiveness 1 2>/dev/null; ");
            sb.append("settings put global sem_enhanced_cpu_responsiveness 1 2>/dev/null; ");
            if (!pkg.isEmpty()) sb.append("cmd game mode performance ").append(pkg).append(" 2>/dev/null; ");
        } else {
            sb.append("cmd power set-fixed-performance-mode-enabled false 2>/dev/null; ");
            sb.append("settings put global adaptive_battery_management_enabled 1 2>/dev/null; ");
            sb.append("settings put global wifi_scan_always_enabled 1 2>/dev/null; ");
            sb.append("settings put global ble_scan_always_enabled 1 2>/dev/null; ");
            sb.append("settings put system sem_enhanced_cpu_responsiveness 0 2>/dev/null; ");
            sb.append("settings put global sem_enhanced_cpu_responsiveness 0 2>/dev/null; ");
            if (!pkg.isEmpty()) sb.append("cmd game mode standard ").append(pkg).append(" 2>/dev/null; ");
        }
        return sb.toString();
    }
}
