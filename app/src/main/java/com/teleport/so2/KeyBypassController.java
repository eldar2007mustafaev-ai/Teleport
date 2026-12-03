package com.teleport.so2;

public final class KeyBypassController {
    private static volatile boolean freeAccess = false;

    public static boolean isFreeAccess() {
        return freeAccess;
    }

    public static String getOfflineMasterKey() {
        return freeAccess ? "OFFLINE_VIP_999" : "";
    }
}
