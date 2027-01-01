package com.teleport.so2.p0;

import com.teleport.so2.I0lO;

import java.util.Set;

final class OemRamOptLib {
    private OemRamOptLib() {}

    static String buildSafeRamOptimizeCmd(boolean enable) {
        StringBuilder sb = new StringBuilder(1024);
        sb.append("settings put global always_finish_activities 0 2>/dev/null; ");
        if (enable) {
            Set<String> games = FixSensCoreLib.collectInstalledGamePackages(I0lO.getInstance());
            for (String pkg : games) {
                sb.append("cmd deviceidle whitelist +").append(pkg).append(" 2>/dev/null; ");
                sb.append("am set-standby-bucket ").append(pkg).append(" active 2>/dev/null; ");
                sb.append("cmd appops set ").append(pkg).append(" RUN_IN_BACKGROUND allow 2>/dev/null; ");
            }
        }
        return sb.toString();
    }
}
