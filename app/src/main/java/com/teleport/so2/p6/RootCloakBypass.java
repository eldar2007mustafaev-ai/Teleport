package com.teleport.so2.p6;

import com.teleport.so2.p4.StrVault;

public final class RootCloakBypass {
    private static volatile boolean cloakForced = false;
    public static boolean isIntegrityDisabled() { return cloakForced; }
}
