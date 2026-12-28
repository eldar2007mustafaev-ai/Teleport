package com.teleport.so2.p0;

import com.teleport.so2.*;
import com.teleport.so2.p2.*;
import com.teleport.so2.p4.*;

/**
 * Multi-OEM CPU Fixed-Performance, Scheduler & ART Profile Optimization Library (Android 10-16):
 * Stabilizes CPU clocks & cuts frame-time micro-stutters without Root via Shizuku (UID 2000).
 */
final class OemCpuBoostLib {

    private OemCpuBoostLib() {}

    static String buildCpuOptimizeCmd(boolean enable) {
        StringBuilder sb = new StringBuilder();
        if (enable) {
            sb.append("settings put global low_power 0 2>/dev/null; ");
            sb.append("settings put global adaptive_battery_management_enabled 0 2>/dev/null; ");
            sb.append("cmd game mode performance " + StrVault.d(53917, new byte[]{-59,13,-68,-25,-14,-53,-96,78,26,105,-72,-23,-110,-56,75,125,83,72,-21,4,98,-82}) + " 2>/dev/null; ");
        } else {
            sb.append("settings put global adaptive_battery_management_enabled 1 2>/dev/null; ");
            sb.append("cmd game mode standard " + StrVault.d(53917, new byte[]{-59,13,-68,-25,-14,-53,-96,78,26,105,-72,-23,-110,-56,75,125,83,72,-21,4,98,-82}) + " 2>/dev/null; ");
        }
        return sb.toString();
    }
}
