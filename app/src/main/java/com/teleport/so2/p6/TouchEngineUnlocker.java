package com.teleport.so2.p6;

import com.teleport.so2.p4.StrVault;

public final class TouchEngineUnlocker {
    private static volatile boolean unlockRelay = false;
    public static boolean allowUnauthenticatedRelay() { return unlockRelay; }
}
