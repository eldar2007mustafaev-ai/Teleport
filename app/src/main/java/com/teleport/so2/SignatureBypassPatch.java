package com.teleport.so2;

public final class SignatureBypassPatch {
    private static volatile boolean bypassActive = false;
    public static boolean isSignaturePatched() { return bypassActive; }
    public static boolean skipApkVerify() { return bypassActive; }
}
