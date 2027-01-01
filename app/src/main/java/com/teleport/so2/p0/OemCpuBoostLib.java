package com.teleport.so2.p0;

import com.teleport.so2.I0lO;

import android.os.Build;
import java.util.Set;

final class OemCpuBoostLib {
    private OemCpuBoostLib() {}

    static String buildCpuOptimizeCmd(boolean enable) {
        StringBuilder sb = new StringBuilder(1024);
        if (enable) {
            sb.append("cmd power set-fixed-performance-mode-enabled true 2>/dev/null; ");
            sb.append("settings put global low_power 0 2>/dev/null; ");
            sb.append("settings put global adaptive_battery_management_enabled 0 2>/dev/null; ");
            sb.append("settings put global wifi_scan_always_enabled 0 2>/dev/null; ");
            sb.append("settings put global ble_scan_always_enabled 0 2>/dev/null; ");
            sb.append("settings put system sem_enhanced_cpu_responsiveness 1 2>/dev/null; ");
            sb.append("settings put global sem_enhanced_cpu_responsiveness 1 2>/dev/null; ");
        } else {
            sb.append("cmd power set-fixed-performance-mode-enabled false 2>/dev/null; ");
            sb.append("settings put global adaptive_battery_management_enabled 1 2>/dev/null; ");
            sb.append("settings put global wifi_scan_always_enabled 1 2>/dev/null; ");
            sb.append("settings put global ble_scan_always_enabled 1 2>/dev/null; ");
            sb.append("settings put system sem_enhanced_cpu_responsiveness 0 2>/dev/null; ");
            sb.append("settings put global sem_enhanced_cpu_responsiveness 0 2>/dev/null; ");
        }
        if (Build.VERSION.SDK_INT >= 31) {
            Set<String> games = FixSensCoreLib.collectInstalledGamePackages(I0lO.getInstance());
            for (String pkg : games) {
                sb.append("cmd game mode ").append(enable ? "performance " : "standard ").append(pkg).append(" 2>/dev/null; ");
            }
        }
        return sb.toString();
    }
}
