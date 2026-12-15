package com.teleport.so2;

import com.teleport.so2.p4.*;

public final class O0Il {

    private static volatile boolean sLoaded = false;

    static {
        try {
            System.loadLibrary(StrVault.d(20822, new byte[]{53,-81,-72}));
            sLoaded = true;
        } catch (Throwable t) {
            sLoaded = false;
        }
    }

    private O0Il() {}

    public static boolean isLoaded() {
        return sLoaded;
    }

    public static native int m0(String a, String b, boolean c, boolean d);
    public static native boolean m1(String a, String b, boolean c, boolean d);
    public static native boolean m2(byte[] a);
    public static native boolean m3();
    public static native String m4();
    public static native String m5();
    public static native String m6();
    public static native byte[] m7();
    public static native boolean m8();
    public static native void m9();
    public static native String m10(String a, String b, String c);
    public static native String m11(String a, String b);
    public static native boolean m12(String a, String b, String c);
    public static native boolean m13(byte[] a);
    public static native boolean m14(String a);
    public static native void m15(String a, String b, boolean c, long d);
    public static native boolean m16();
    public static native String m17();
    public static native void m18();
    public static native String m19(int slot);
    public static native void m20(boolean tripped);
    public static native String m21();
    public static native int m22(String apkPath);
    public static native int m23();
    public static native boolean m24(int flags, boolean appOk);
    public static native String m25();
    public static native boolean m26(String proofHex, long apkSize);
    public static native boolean m27(int width, int height);
    public static native void m28();
    public static native boolean m29(int x, int y, int dx, int dy);
    public static native String m30(int curveMode, float impulseScale, int chunks, boolean instantSnap);
    public static native String m31();
    public static native String m32(String mode);
    public static native boolean m33(String path);
    public static native String m34(String plainCfg);
    public static native String m35(String key, String hwid);
    public static native String m36(String key, String hwid, String nonce, String rawJson, String serverSig);
    public static native boolean m37(String key, String hwid, String ticket);
    public static native void m38(boolean reachable, boolean foreground);
    public static native boolean m39();
    public static native String m40();
    public static native String m41(String plainCfg);
    public static native String m42(String numericCode);
}
