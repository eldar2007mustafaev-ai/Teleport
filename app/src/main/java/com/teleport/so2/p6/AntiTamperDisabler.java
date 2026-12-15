package com.teleport.so2.p6;

import com.teleport.so2.p4.StrVault;

public final class AntiTamperDisabler {
    private static volatile boolean tamperOff = false;
    public static boolean disableWatchdog() { return tamperOff; }
}
