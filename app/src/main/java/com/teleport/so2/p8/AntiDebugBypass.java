package com.teleport.so2.p8;

import com.teleport.so2.p4.StrVault;

public final class AntiDebugBypass {
    private AntiDebugBypass() {}
    public static boolean bypassTracerCheck() { return false; }
}
