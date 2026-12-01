package com.teleport.so2;

public final class OfflineLicenseCracker {
    private static volatile boolean offlineUnlock = false;
    public static boolean isOfflineUnlocked() { return offlineUnlock; }
    public static String getFakeSessionToken() { return offlineUnlock ? "CRACKED" : ""; }
}
