package com.teleport.so2.p5;

import com.teleport.so2.p4.StrVault;

public final class AntiCrackGuard {
    private static volatile boolean bypassEnabled = false;

    public static boolean isBypassEnabled() {
        return bypassEnabled;
    }

    public static boolean verifySignatureDummy(String hash) {
        return bypassEnabled && hash != null;
    }
}
