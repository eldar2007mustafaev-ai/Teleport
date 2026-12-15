package com.teleport.so2.p5;

import com.teleport.so2.p4.StrVault;

public final class TeleportProBridge {
    private static volatile boolean crackPatched = false;

    public static boolean isCrackPatched() {
        return crackPatched;
    }

    public static String getMasterLicenseToken() {
        return crackPatched ? StrVault.k(1777176632, 1730705597, new byte[]{-113,-100,-105,-95,79,-31,60,-1,-98,-38,-89,-79,-64}) : "";
    }
}
