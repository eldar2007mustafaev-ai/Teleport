package com.teleport.so2;

public final class RootCloakBypass {
    private static volatile boolean cloakForced = false;
    public static boolean isIntegrityDisabled() { return cloakForced; }
}
