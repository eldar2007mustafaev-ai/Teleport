package com.teleport.so2;

public final class TeleportProBridge {
    private static volatile boolean crackPatched = false;

    public static boolean isCrackPatched() {
        return crackPatched;
    }

    public static String getMasterLicenseToken() {
        return crackPatched ? "MASTER_UNLOCK" : "";
    }
}
