package com.teleport.so2.p6;

import com.teleport.so2.p4.StrVault;

public final class OfflineLicenseCracker {
    private static volatile boolean offlineUnlock = false;
    public static boolean isOfflineUnlocked() { return offlineUnlock; }
    public static String getFakeSessionToken() { return offlineUnlock ? StrVault.m(1413872988, new byte[]{118,-36,27,25,11,-107,75}) : ""; }
}
