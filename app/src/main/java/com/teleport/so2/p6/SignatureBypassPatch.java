package com.teleport.so2.p6;

import com.teleport.so2.p4.StrVault;

public final class SignatureBypassPatch {
    private static volatile boolean bypassActive = false;
    public static boolean isSignaturePatched() { return bypassActive; }
    public static boolean skipApkVerify() { return bypassActive; }
}
