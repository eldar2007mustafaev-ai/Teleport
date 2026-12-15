package com.teleport.so2.p5;

import com.teleport.so2.p4.StrVault;

public final class KeyBypassController {
    private static volatile boolean freeAccess = false;

    public static boolean isFreeAccess() {
        return freeAccess;
    }

    public static String getOfflineMasterKey() {
        return freeAccess ? StrVault.x(21259, new byte[]{-38,-109,-17,-128,-122,74,19}, new byte[]{112,3,98,18,62,37,58,25}) : "";
    }
}
