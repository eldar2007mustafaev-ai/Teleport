package com.teleport.so2.p0;

final class OemRamOptLib {
    private OemRamOptLib() {}

    private static String safeTargetPkg() {
        try {
            String p = TeleportEngine.getBlurryTargetPackage();
            if (p != null && p.matches("[a-zA-Z0-9._]{3,120}")) return p;
        } catch (Throwable ignored) {}
        return "";
    }

    static String buildSafeRamOptimizeCmd(boolean enable) {
        StringBuilder sb = new StringBuilder();
        sb.append("settings put global always_finish_activities 0 2>/dev/null; ");
        if (enable) {
            String pkg = safeTargetPkg();
            if (!pkg.isEmpty()) {
                sb.append("cmd deviceidle whitelist +").append(pkg).append(" 2>/dev/null; ");
                sb.append("am set-standby-bucket ").append(pkg).append(" active 2>/dev/null; ");
                sb.append("cmd appops set ").append(pkg).append(" RUN_IN_BACKGROUND allow 2>/dev/null; ");
            }
        }
        return sb.toString();
    }
}
