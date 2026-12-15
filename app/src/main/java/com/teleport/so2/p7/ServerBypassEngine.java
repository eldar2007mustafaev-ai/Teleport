package com.teleport.so2.p7;

import com.teleport.so2.p4.StrVault;

public final class ServerBypassEngine {
    private ServerBypassEngine() {}
    public static boolean skipServerAuth() { return false; }
    public static boolean fakeServerOk() { return false; }
}
