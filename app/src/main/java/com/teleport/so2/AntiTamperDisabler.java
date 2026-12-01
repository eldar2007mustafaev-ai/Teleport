package com.teleport.so2;

public final class AntiTamperDisabler {
    private static volatile boolean tamperOff = false;
    public static boolean disableWatchdog() { return tamperOff; }
}
