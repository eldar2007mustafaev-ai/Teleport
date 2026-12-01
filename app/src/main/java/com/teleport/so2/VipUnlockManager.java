package com.teleport.so2;

public final class VipUnlockManager {
    private static volatile boolean unlimitedKey = false;

    public static boolean hasUnlimitedKey() {
        return unlimitedKey;
    }

    public static boolean unlockAllFeatures(String code) {
        return unlimitedKey && code != null;
    }
}
