package com.teleport.so2.p0;

import com.teleport.so2.*;
import com.teleport.so2.p2.*;
import com.teleport.so2.p4.*;

/**
 * Multi-OEM Non-Destructive RAM Optimization Library (Android 10-16):
 * STRICTLY ZERO BACKGROUND PROCESS KILLING!
 * - Never calls am kill-all / am force-stop / killall on user apps!
 * - Keeps background activities alive (always_finish_activities=0)
 * - Pins Standoff 2 & Teleport PRO in active standby & the Doze whitelist,
 *   so apps stay resident in RAM without closing Telegram, Discord, Music, or Shizuku
 */
final class OemRamOptLib {

    private OemRamOptLib() {}

    static String buildSafeRamOptimizeCmd(boolean enable) {
        StringBuilder sb = new StringBuilder();
        if (enable) {
            sb.append("settings put global always_finish_activities 0 2>/dev/null; ");
            sb.append("for p in " + StrVault.d(53917, new byte[]{-59,13,-68,-25,-14,-53,-96,78,26,105,-72,-23,-110,-56,75,125,83,72,-21,4,98,-82}) + " com.teleport.so2; do ");
            sb.append("cmd deviceidle whitelist +\"$p\" 2>/dev/null; ");
            sb.append("am set-standby-bucket \"$p\" active 2>/dev/null; ");
            sb.append("cmd appops set \"$p\" RUN_IN_BACKGROUND allow 2>/dev/null; ");
            sb.append("done; ");
        } else {
            sb.append("settings put global always_finish_activities 0 2>/dev/null; ");
        }
        return sb.toString();
    }
}
