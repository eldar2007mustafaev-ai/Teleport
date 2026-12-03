package com.teleport.so2;

public final class AntiDebugBypass {
    private AntiDebugBypass() {}
    public static boolean bypassTracerCheck() { return false; }
}
