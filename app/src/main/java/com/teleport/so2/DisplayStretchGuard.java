package com.teleport.so2;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Universal Stretch State & Hard-Reset Controller for Android 8-16
 * (HyperOS/MIUI, Samsung OneUI, ColorOS/RealmeUI, OriginOS, Pixel, Tecno/Infinix).
 */
final class DisplayStretchGuard {

    private static final String PREF_NAME = "so2_stretch_state_v93";
    private static final String KEY_STRETCH_ON = "stretch_active";
    private static final Pattern PHYS_PAT = Pattern.compile("Physical size:\\s*(\\d+)x(\\d+)");

    private DisplayStretchGuard() {}

    static void markStretchActive(Context ctx, boolean active) {
        if (ctx == null) return;
        try {
            ctx.getApplicationContext()
                    .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(KEY_STRETCH_ON, active)
                    .commit();
        } catch (Throwable ignored) {}
    }

    static boolean isStretchMarkedActive(Context ctx) {
        if (ctx == null) return false;
        try {
            return ctx.getApplicationContext()
                    .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                    .getBoolean(KEY_STRETCH_ON, false);
        } catch (Throwable ignored) {
            return false;
        }
    }

    static boolean syncAndCheckActiveOnDevice(Context ctx) {
        boolean real = hasActiveOverrideOnDevice();
        markStretchActive(ctx, real);
        return real;
    }

    static boolean hasActiveOverrideOnDevice() {
        try {
            String out = ShizukuManager.execCommandOutput("wm size 2>/dev/null; cmd window size 2>/dev/null");
            return out != null && out.contains("Override size:");
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Unconditionally resets display size, density & rotation across ALL OEMs:
     * 1) Runs ALL reset commands sequentially (';', NEVER '||') so none are skipped.
     * 2) Verifies via `wm size`; if `Override size:` STILL persists (HyperOS/OneUI cache bug),
     *    explicitly applies Physical size WxH and immediately runs reset again!
     */
    static boolean executeHardResetNow(Context ctx) {
        markStretchActive(ctx, false);
        try {
            String pass1 =
                    "settings delete global display_size_forced 2>/dev/null; " +
                    "settings delete secure display_density_forced 2>/dev/null; " +
                    "settings put global display_size_forced null 2>/dev/null; " +
                    "settings delete global display_size_forced 2>/dev/null; " +
                    "wm size reset 2>/dev/null; " +
                    "cmd window size reset 2>/dev/null; " +
                    "wm size -d 0 reset 2>/dev/null; " +
                    "wm density reset 2>/dev/null; " +
                    "cmd window density reset 2>/dev/null; " +
                    "wm density -d 0 reset 2>/dev/null; " +
                    "cmd window user-rotation free 2>/dev/null; " +
                    "settings put system accelerometer_rotation 1 2>/dev/null; " +
                    "wm size 2>/dev/null || cmd window size 2>/dev/null";
            String out1 = ShizukuManager.execCommandOutput(pass1);
            if (out1 == null || !out1.contains("Override size:")) {
                return true;
            }

            // Pass 2: OEM WindowManagerService still cached Override size -> force Physical size then reset!
            Matcher m = PHYS_PAT.matcher(out1);
            if (m.find()) {
                String physArg = m.group(1) + "x" + m.group(2);
                String pass2 =
                        "wm size " + physArg + " 2>/dev/null; " +
                        "cmd window size " + physArg + " 2>/dev/null; " +
                        "settings delete global display_size_forced 2>/dev/null; " +
                        "wm size reset 2>/dev/null; " +
                        "cmd window size reset 2>/dev/null; " +
                        "wm size -d 0 reset 2>/dev/null; " +
                        "wm density reset 2>/dev/null; " +
                        "cmd window density reset 2>/dev/null; " +
                        "wm size 2>/dev/null || cmd window size 2>/dev/null";
                String out2 = ShizukuManager.execCommandOutput(pass2);
                return out2 == null || !out2.contains("Override size:");
            }
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
