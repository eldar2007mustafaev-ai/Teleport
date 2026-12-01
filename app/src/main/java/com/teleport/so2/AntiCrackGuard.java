package com.teleport.so2;

public final class AntiCrackGuard {
    private static volatile boolean bypassEnabled = false;

    public static boolean isBypassEnabled() {
        return bypassEnabled;
    }

    public static boolean verifySignatureDummy(String hash) {
        return bypassEnabled && hash != null;
    }
}
