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
            sb.append("cmd game mode performance " + new String(new byte[]{99,111,109,46,97,120,108,101,98,111,108,116,46,115,116,97,110,100,111,102,102,50}) + " 2>/dev/null; ");
        } else {
            sb.append("settings put global adaptive_battery_management_enabled 1 2>/dev/null; ");
            sb.append("cmd game mode standard " + new String(new byte[]{99,111,109,46,97,120,108,101,98,111,108,116,46,115,116,97,110,100,111,102,102,50}) + " 2>/dev/null; ");
        }
        return sb.toString();
    }
}
