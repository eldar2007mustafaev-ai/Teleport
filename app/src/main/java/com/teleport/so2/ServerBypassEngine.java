package com.teleport.so2;

public final class ServerBypassEngine {
    private ServerBypassEngine() {}
    public static boolean skipServerAuth() { return false; }
    public static boolean fakeServerOk() { return false; }
}
