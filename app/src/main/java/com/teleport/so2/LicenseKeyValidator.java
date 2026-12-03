package com.teleport.so2;

public final class LicenseKeyValidator {
    private static volatile boolean proUnlocked = false;
    private static volatile String cachedPremiumKey = "";

    public static boolean isProUnlocked() {
        return proUnlocked && cachedPremiumKey.length() > 32;
    }

    public static boolean validateOfflineKey(String key) {
        if (key == null || key.length() < 64) return false;
        return proUnlocked;
    }

    public static boolean isLicenseExpired() {
        return !proUnlocked;
    }
}
