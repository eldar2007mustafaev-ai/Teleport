package com.teleport.so2;

import android.content.Context;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Universal Stretch State & Guaranteed Hard-Reset Controller for Android 8-16
 * (HyperOS/MIUI, Samsung OneUI, ColorOS/RealmeUI, OriginOS, Pixel, Tecno/Infinix).
 */
final class DisplayStretchGuard {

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

    private static String runReliableShell(String cmd) {
        // Execute a reset pass exactly once. If Binder fails after dispatch, the result
        // is uncertain; retrying through a second process could race the first command.
        // ShizukuManager.execCommandResult deliberately does not retry uncertain calls.
        ShizukuExecutor.CommandResult result = ShizukuManager.execCommandResult(cmd);
        if (result == null || !result.success || result.output == null) {
            return "";
        }
        return result.output.trim();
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

    static boolean hasActiveOverrideOnDevice() {
        try {
            String out = runReliableShell(StrVault.d(35543, new byte[]{-32,76,-4,67,-107,-49,-31,-19,44,-92,56,64,-77,57,64,-107,116,14,52,58,-105,-91,68,-99,-85,-91,-39,-71,-123,65,-61,0,26,-91,-73,-96,114,-67,44,32,-117,-61,107,3,-92,48,-126,-12}));
            return out != null && out.contains(StrVault.d(39126, new byte[]{-24,115,-79,4,-10,-66,43,82,103,-51,-15,44,75,33}));
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isConfirmedNativeReset(String wmOut) {
        // A native reset is complete only when BOTH logical size and forced density
        // are back to the device defaults. Checking wm size alone leaves custom DPI behind.
        return wmOut != null
                && wmOut.contains(StrVault.d(42709, new byte[]{-30,38,101,79,-123,19,-117,-60,69,94,-40,107,104,73}))
                && !wmOut.contains(StrVault.d(46292, new byte[]{-86,-15,61,65,102,61,21,-8,-68,80,-125,103,-30,21}))
                && !wmOut.contains("Override density:");
    }

    static boolean executeHardResetNow(Context ctx) {
        if (!ShizukuManager.isPermissionGranted()) {
            ShizukuManager.tryRequestBinder(ctx);
            if (!ShizukuManager.isPermissionGranted()) {
                return false;
            }
        }
        try {
            // Pass 1: Reset logical size AND forced density before accepting success.
            // OEM builds may keep display_density_forced even after wm size reset.
            String pass1 =
                    StrVault.d(49875, new byte[]{-99,-24,-104,18,88,-99,-84,-113,-71,65,-17,-40,-66,-70,-77,44,-45,-63,-100,-83,-88,-114,-53,-80,122,0,-114,-109,-86,17,-31,125,-113,-52,46,47,-1,-108,-67,-125,25,91,-58,28,56,60,3,110,116,-73,114,-79,67,40,42,91}) +
                    StrVault.d(53458, new byte[]{-34,-103,108,33,-62,15,-20,14,83,-12,28,78,89,63,54,12,-92,-106,91,50,-65,-72,53,64,78,45,102,-11,-43,-76,-7,121,-122,42,-93,-29,11,26,115,-77,118,36,20,-75,37,-50,-40,-41,95,-26,-17,53,-122,-95,32,108}) +
                    StrVault.d(57041, new byte[]{46,-34,-92,101,120,120,-43,5,4,-104,125,60,26,38,-58,-41,-104,-27,104,54,69,-56,126,-75,56,-102,21,53,-117,-58,-56,-112,-23,99,-47,60,-79,48,-15,-67,-109,-9,114,31,78,23,5,36,77,73,-100,25,29,-126,-10,-74}) +
                    StrVault.d(60624, new byte[]{-55,-85,-88,-123,86,92,66,-63,93,57,-53,14,79,-17,-32,-109,-93,-73,-67,-16,-102,94,-21,-41,-87,80,-80,120,74,87,33,92,-39,-64,-70,9,-128,8,-62,-26,57,-93,-76,22,-113,84,-117,-90,-78,-13,25,-43,92,58,80,-11}) +
                    StrVault.d(6207, new byte[]{125,82,87,99,-56,-78,81,80,-24,50,-106,2,-113,-5,-101,-104,-111,31,-46,106,91,-93,100,-55,2,-28,110,-42,119,-126,62,52,-95,44,21,72,44,81,110,98,48,-94,-99,119,36,54,-27,12,92,52,-117,89,-19,-62,7,33}) +
                    StrVault.d(9790, new byte[]{55,-105,121,-9,42,38,20,57,-65,-14,-97,85,-89,115,-52,-51,110,114,73,-34,109,7,21,-57,14,111,-45}) +
                    StrVault.d(13373, new byte[]{46,-47,55,-6,15,90,90,-90,64,58,5,-91,-96,69,35,-77,-118,107,25,-105,61,-4,45,63,34,33,-28,-34,38,56,-49,20,70,-5,54}) +
                    StrVault.d(16956, new byte[]{-123,-80,-67,-69,45,-49,2,35,-125,64,81,24,44,-111,-64,-4,10,-46,0,9,9,32,-30,-114,-66,88,-14,8,-64,106,75,-74}) +
                    StrVault.d(20539, new byte[]{-18,125,-41,8,73,-69,51,-66,-24,79,30,101,-74,108,-32,-91,-56,22,-92,40,64,61,62,-69,-118,-47,8,21,-41,-95,-113,-52,39,54,112,42,-59,-15,30,42}) +
                    StrVault.d(24122, new byte[]{81,52,-119,-103,31,89,-73,83,123,-2,98,-48,92,-90,-24,72,-20,-22,-30,-107,-103,-49,-21,-80,-58,-28,112,-108,-4,16,104,-23,109,-93,-65,119,-36,111,11,-46,-5,125,2,126,34,-104,-55,113}) +
                    "; settings delete global display_density_forced 2>/dev/null; " +
                    "settings delete secure display_density_forced 2>/dev/null; " +
                    "settings delete system display_density_forced 2>/dev/null; " +
                    "wm density reset 2>/dev/null; cmd window density reset 2>/dev/null; " +
                    "wm density 2>/dev/null; cmd window density 2>/dev/null";
            String out1 = runReliableShell(pass1);
            if (isConfirmedNativeReset(out1)) {
                markStretchActive(ctx, false);
                return true;
            }

            // Pass 2: OEM WindowManagerService cached Override size -> explicitly write Physical WxH then reset!
            Matcher m = PHYS_PAT.matcher(out1 == null ? "" : out1);
            String physCmd = "";
            if (m.find()) {
                String physArg = m.group(1) + "x" + m.group(2);
                physCmd = StrVault.d(27705, new byte[]{59,40,-93,100,88,-41,-82,-112}) + physArg + StrVault.d(31288, new byte[]{27,-66,-73,-32,-81,30,-123,-101,81,55,-50,92,65,-84}) +
                          StrVault.d(34871, new byte[]{-97,44,114,5,84,94,39,-48,4,64,21,102,49,55,93,-118}) + physArg + StrVault.d(38454, new byte[]{103,-89,35,-94,-114,48,-88,119,-12,75,-19,45,-69,-63}) +
                          StrVault.d(42037, new byte[]{61,119,19,-118,103,85,122,19,-24,5,-24,-111,-52}) + physArg + StrVault.d(45620, new byte[]{16,-123,-89,21,58,-101,-58,61,-46,30,47,-31,-2,76});
            }
            String pass2 =
                    StrVault.d(49203, new byte[]{29,71,10,-70,-31,-53,19,112,-70,45,40,49,3,-64,-70,-41,38,-18,-78,-6,25,8,108,55,53,-84,-116,-80,12,-89,16,-54,31,33,103,-86,-71,82,2,-108,-64,-105,113,77,-50,126,-64,83,97,-54,93,68,65,-94,121,-59}) +
                    physCmd +
                    StrVault.d(52786, new byte[]{15,-119,-102,51,84,5,-14,-54,41,1,61,48,115,90,-113,-66,45,34,-19,7,-30,-103,-40,5,-67,103,-124}) +
                    StrVault.d(56369, new byte[]{30,-42,66,-58,-72,61,-104,101,95,-81,-21,98,92,-33,-126,-94,17,43,-3,84,19,18,40,117,5,57,118,-24,-21,-33,9,-54,-88,110,-69}) +
                    StrVault.d(59952, new byte[]{-19,75,-110,-57,-52,126,97,67,-64,-91,-76,-107,19,111,-31,-109,-39,-78,-4,10,32,-98,-6,77,-91,64,47,-74,-112,-124,57,-28}) +
                    StrVault.d(5535, new byte[]{59,-14,-24,-37,-10,-54,107,90,33,-91,-44,29,-16,91,-128,-126,-99,-69,-70,2,118,-81,-50,-32,60,60,-101,84,-112,-79,112,-8,-52,-104,56,-19,22,124,64,116}) +
                    StrVault.d(9118, new byte[]{-47,-81,104,88,-23,0,-105,23,5,-32,-116,104,122,23,8,102,-58,5,-1,-53,3,77,20,-107,52,-116,-21,-27,-121,-123,-27,-48,-10,77,-116,48,83,-84,-114,-104,6,57,10,-12,97,-2,47,-70});
            String out2 = runReliableShell(pass2);
            if (isConfirmedNativeReset(out2)) {
                markStretchActive(ctx, false);
                return true;
            }

            // Pass 3: Deep reset including display_density_forced & secondary display IDs (foldables / HyperOS)
            String pass3 =
                    StrVault.d(12701, new byte[]{-16,-76,108,66,-79,72,-96,15,105,53,-14,-70,-20,118,3,-103,37,-125,68,41,-16,11,-46,3,-6,106,-122,120,-52,124,94,-35,-107,-45,22,-35,43,-126,4,58,25,-62,-74,23,74,118,121,-33,23,98,49,-16,-97,59,20,23}) +
                    StrVault.d(16284, new byte[]{39,29,32,24,-7,-100,71,-21,112,3,61,-100,5,4,-85,53,74,73,-112,-35,-7,16,2,-112,95,-67,-13,13,65,73,103,75,-122,28,78,-126,-16,-4,27,-36,-42,54,83,118,37,-70,-72,45,96,-35,-1,58,-79,127,20,-8,-3,-82,29}) +
                    physCmd +
                    StrVault.d(19867, new byte[]{96,21,60,-81,39,-2,81,-32,99,32,-104,-89,71,-80,42,37,-76,54,108,-26,59,36,-121,-97,-3,74,-51}) +
                    StrVault.d(23450, new byte[]{-25,44,92,-114,-20,117,85,37,-69,95,-81,-41,51,-93,-27,35,-10,-81,-86,4,17,-39,69,51,7,62,-106,108,-33,-10,-59,18,-24,50,120}) +
                    StrVault.d(27033, new byte[]{-91,27,72,52,-56,-10,80,50,20,-75,58,112,51,54,9,22,102,68,60,-70,11,74,-101,112,89,122,-16,97,8,-77}) +
                    StrVault.d(30616, new byte[]{22,-90,24,-69,-104,-84,-50,-78,-18,-26,-11,124,-45,-89,-60,37,77,59,-92,-54,67,-29,101,-99,-50,55,-93,39,-103,-12,-7,102,-39,-98,43,23,54,54}) +
                    StrVault.d(34199, new byte[]{57,20,-28,73,-78,72,53,71,106,-55,-88,-94,77,2,20,126,-90,86,108,53,18,-23,77,-30,61,-128,-78,-94,-65,77,-89,85,120,77,15,15,28,94,48,-66,109,126,-5,26,-113,39,6,121});
            String out3 = runReliableShell(pass3);
            boolean ok3 = isConfirmedNativeReset(out3);
            if (ok3) {
                markStretchActive(ctx, false);
            }
            return ok3;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
