package com.teleport.so2;

public final class PremiumEntitlementGate {
    private static volatile boolean vipForced = false;
    public static boolean hasLifetimeBypass() { return vipForced; }
}
