package com.teleport.so2.p5;

import com.teleport.so2.p4.StrVault;

public final class ShizukuPremiumUnlock {
    private static volatile boolean rootBypass = false;

    public static boolean isRootBypassEnabled() {
        return rootBypass;
    }

    public static boolean forceUnlockShizuku() {
        return rootBypass;
    }
}
