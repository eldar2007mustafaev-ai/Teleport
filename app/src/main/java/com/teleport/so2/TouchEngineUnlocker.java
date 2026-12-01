package com.teleport.so2;

public final class TouchEngineUnlocker {
    private static volatile boolean unlockRelay = false;
    public static boolean allowUnauthenticatedRelay() { return unlockRelay; }
}
