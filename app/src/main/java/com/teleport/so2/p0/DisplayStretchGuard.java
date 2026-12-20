package com.teleport.so2.p0;

import com.teleport.so2.*;
import com.teleport.so2.p2.*;
import com.teleport.so2.p4.*;

import android.content.Context;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Universal Stretch State & Guaranteed Hard-Reset Controller for Android 8-16
 * (HyperOS/MIUI, Samsung OneUI, ColorOS/RealmeUI, OriginOS, Pixel, Tecno/Infinix).
 */
public final class DisplayStretchGuard {

    private static final String PREF_NAME = StrVault.d(6879, new byte[]{-67,-124,-102,-35,-47,-94,-85,-123,120,113,-36,6,88,37,56,-47,76,69,77,-120,-25});
    private static final String KEY_STRETCH_ON = StrVault.d(10462, new byte[]{-2,-30,-71,85,90,113,-30,87,-48,60,10,104,39,16});
    private static final Pattern PHYS_PAT = Pattern.compile(StrVault.d(14045, new byte[]{-115,32,-88,118,27,42,-34,-73,-98,79,102,43,91,79,-6,79,-54,-126,-57,90,-68,27,-66,74,85,48,-35,30}));

    private DisplayStretchGuard() {}

    static void markStretchActive(Context ctx, boolean active) {
        if (ctx == null) return;
        try {
            ctx.getApplicationContext()
                    .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(KEY_STRETCH_ON, active)
                    .apply();
        } catch (Throwable ignored) {}
    }

    public static boolean isStretchMarkedActive(Context ctx) {
        if (ctx == null) return false;
        try {
            return ctx.getApplicationContext()
                    .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                    .getBoolean(KEY_STRETCH_ON, false);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static String runReliableShell(String cmd) {
        String safeCmd = "(" + cmd + "); true";
        ShizukuExecutor.CommandResult r = ShizukuManager.execCommandResult(safeCmd);
        if (r != null && r.output != null && !r.output.trim().isEmpty()) return r.output.trim();
        ShizukuExecutor.CommandResult d = ShizukuManager.execDirectWithOutput(safeCmd);
        return (d != null && d.output != null) ? d.output.trim() : "";
    }

    static boolean syncAndCheckActiveOnDevice(Context ctx) {
        String out = runReliableShell(StrVault.d(24794, new byte[]{-55,-109,72,-60,112,79,87,26,-24,-33,-96,-31,89,32,-1,67,3,-86,-48,56,-17,-115,-122,27,90,-120,-70,-51,-98,-46,-28,-36,88,-53,78,-110,106,53,76,-5,127,-55,-64,-51,-48,-2,-46,-36}));
        if (out != null && out.contains(StrVault.d(28377, new byte[]{-125,-15,13,-31,86,64,50,102,81,-28,-33,35,13,74}))) {
            boolean real = out.contains(StrVault.d(31960, new byte[]{-124,-6,-99,-58,123,-89,12,-62,-89,-47,-40,-25,81,24}));
            markStretchActive(ctx, real);
            return real;
        }
        return isStretchMarkedActive(ctx);
    }

    public static boolean hasActiveOverrideOnDevice() {
        try {
            String out = runReliableShell(StrVault.d(35543, new byte[]{-32,76,-4,67,-107,-49,-31,-19,44,-92,56,64,-77,57,64,-107,116,14,52,58,-105,-91,68,-99,-85,-91,-39,-71,-123,65,-61,0,26,-91,-73,-96,114,-67,44,32,-117,-61,107,3,-92,48,-126,-12}));
            return out != null && out.contains(StrVault.d(39126, new byte[]{-24,115,-79,4,-10,-66,43,82,103,-51,-15,44,75,33}));
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isConfirmedNativeReset(String wmOut) {
        // v239: Verify ONLY logical size reset; NEVER wipe the user's custom Developer Options DPI!
        return wmOut != null
                && wmOut.contains(StrVault.d(42709, new byte[]{-30,38,101,79,-123,19,-117,-60,69,94,-40,107,104,73}))
                && !wmOut.contains(StrVault.d(46292, new byte[]{-86,-15,61,65,102,61,21,-8,-68,80,-125,103,-30,21}));
    }

    static boolean executeHardResetNow(Context ctx) {
        if (!ShizukuManager.isPermissionGranted()) {
            ShizukuManager.tryRequestBinder(ctx);
            try { Thread.sleep(120L); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }
            if (!ShizukuManager.isPermissionGranted()) return false;
        }
        try {
            String p1 = "rm -f /data/local/tmp/.tp_stretch_confirmed 2>/dev/null; wm size reset 2>/dev/null; wm size reset -d 0 2>/dev/null; cmd window size reset 2>/dev/null; settings delete global display_size_forced 2>/dev/null; wm size 2>&1";
            String out1 = runReliableShell(p1);
            if (isConfirmedNativeReset(out1)) { markStretchActive(ctx, false); return true; }
            Matcher m = PHYS_PAT.matcher(out1 == null ? "" : out1);
            if (m.find()) {
                String p2 = "wm size " + m.group(1) + "x" + m.group(2) + " 2>/dev/null; sleep 0.15; wm size reset 2>/dev/null; cmd window size reset 2>/dev/null; settings delete global display_size_forced 2>/dev/null; wm size 2>&1";
                String out2 = runReliableShell(p2);
                if (isConfirmedNativeReset(out2) || (out2 != null && !out2.contains("Override size:"))) { markStretchActive(ctx, false); return true; }
            }
            if (out1 != null && !out1.isEmpty() && !out1.contains("Override size:")) { markStretchActive(ctx, false); return true; }
            return false;
        } catch (Throwable ignored) { return false; }
    }
}
