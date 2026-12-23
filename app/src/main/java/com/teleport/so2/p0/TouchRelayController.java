package com.teleport.so2.p0;

import android.content.Context;

public final class TouchRelayController {
    private static final boolean TOUCH_RELAY_ENABLED = false;
    private static volatile boolean explicitStopRequested = false;

    private TouchRelayController() {}

    static boolean isRelayEnabled() {
        return TOUCH_RELAY_ENABLED;
    }

    static void pushLiveConfig(String cfgBody) {
        // Rust touch relay daemon removed; input pipeline runs directly via Shizuku + native DSP.
    }

    static String startRelayWithConfig(Context ctx, String mode, String plainCfgBody) {
        explicitStopRequested = false;
        return "";
    }

    public static void markExplicitStopRequested() {
        explicitStopRequested = true;
    }

    static boolean isExplicitStopRequested() {
        return explicitStopRequested;
    }

    static String startRelay(Context ctx, String mode) {
        explicitStopRequested = false;
        return "";
    }

    static boolean isRelayDaemonAlive() {
        return false;
    }

    static void stopRelay() {
        explicitStopRequested = true;
    }
}
