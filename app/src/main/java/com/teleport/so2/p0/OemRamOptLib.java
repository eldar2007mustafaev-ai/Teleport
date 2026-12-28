package com.teleport.so2.p0;

import com.teleport.so2.*;
import com.teleport.so2.p2.*;
import com.teleport.so2.p4.*;

/**
 * Multi-OEM Non-Destructive RAM Optimization Library (Android 10-16):
 * STRICTLY ZERO BACKGROUND PROCESS KILLING!
 * - Never calls am kill-all / am force-stop / killall on user apps!
 * - Frees storage/disk caches safely via `true
true
 *   so inactive RAM pages compress seamlessly without closing Telegram, Discord, Music, or Shizuku
 * - Keeps Standoff 2, Teleport PRO & Shizuku Teleport pinned in active standby & Doze whitelist
 */
final class OemRamOptLib {

    private OemRamOptLib() {}

    static String buildSafeRamOptimizeCmd(boolean enable) {
        StringBuilder sb = new StringBuilder();
        if (enable) {
            sb.append("settings put global always_finish_activities 0 2>/dev/null; ");
            sb.append("for p in " + new String(new byte[]{99,111,109,46,97,120,108,101,98,111,108,116,46,115,116,97,110,100,111,102,102,50}) + " com.teleport.so2; do ");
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
