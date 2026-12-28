package com.teleport.so2.p0;

import com.teleport.so2.*;
import com.teleport.so2.p2.*;
import com.teleport.so2.p4.*;

/**
 * Safe Multi-OEM GPU Frame-Pacing Library (Android 10-16, v215):
 * Avoids modifying system graphics renderers (debug.hwui.renderer, debug.egl.hw, GPUTUNER_SWITCH)
 * so game graphics NEVER change unexpectedly or stay altered after uninstall.
 */
final class OemGpuBoostLib {

    private OemGpuBoostLib() {}

    static String buildGpuOptimizeCmd(boolean enable) {
        if (enable) {
            return "settings put global disable_window_blurs 1 2>/dev/null; ";
        }
        return "settings put global disable_window_blurs 0 2>/dev/null; settings delete global disable_window_blurs 2>/dev/null; ";
    }
}
