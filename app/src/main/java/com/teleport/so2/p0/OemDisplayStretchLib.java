package com.teleport.so2.p0;

import com.teleport.so2.*;
import com.teleport.so2.p2.*;
import com.teleport.so2.p4.*;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Universal Multi-OEM Display Stretch & Physical Panel Library (Android 10-16, v198):
 * - Fixes `-d <displayId>` flag ordering (`wm size WxH -d 0` & `cmd window size WxH -d 0`)
 * - Auto-detects active display ID for foldables & secondary panels
 * - Tolerates OEM 8/16px hardware alignment & portrait/landscape swap in verification
 *   so Pass 3 NEVER resets an already-applied stretch!
 */
final class OemDisplayStretchLib {

    private static final Pattern PHYS_WM_PAT = Pattern.compile(StrVault.d(41028, new byte[]{39,-88,5,34,27,-31,-24,-6,117,-51,-118,-56,-74,-68,-9,123,25,-93,13,14,123,59,-126,-124,33,-1,-49,80}));
    private static final Pattern OVERRIDE_WM_PAT = Pattern.compile(StrVault.d(44635, new byte[]{-37,120,55,-43,71,-87,-22,92,-56,-53,-77,116,-115,-99,95,122,-99,-67,-16,102,-118,-59,122,-18,62,-102,-37,-70,105,20,49,22,-13,104,93,9,24,-25,49,73,-128}));
    private static final Pattern DUMPSYS_INIT_PAT = Pattern.compile(StrVault.d(48242, new byte[]{30,89,8,-118,41,-49,-3,52,89,-2,-103,-33,-110,81,-113,-41}));
    private static final Pattern DISPLAY_ID_PAT = Pattern.compile(StrVault.d(51849, new byte[]{27,103,59,-128,-20,14,-28,40,56,-71,-97,-121,19,70,37,90,-46}));

    private static final Pattern PHYS_DENSITY_PAT = Pattern.compile(StrVault.d(47488, new byte[]{-57,-12,85,-18,-95,114,-101,-91,-96,-15,81,-62,-61,-11,36,53,15,56,117,-33,-76,2,-125,101,58}));
    private static final Pattern OVERRIDE_DENSITY_PAT = Pattern.compile(StrVault.d(51159, new byte[]{-27,28,104,-3,-111,-69,-55,61,109,27,21,53,82,-75,20,35,-10,-1,70,-98,-62,-13,-118,51,-77}));
    private static volatile String lastStretchErrorRu = "";

    private OemDisplayStretchLib() {}

    static String getLastStretchErrorRu() {
        return lastStretchErrorRu;
    }

    private static String runReliableWmShell(String cmd) {
        String out = ShizukuManager.execCommandOutput(cmd);
        if (out != null && (out.contains(StrVault.d(59063, new byte[]{11,123,102,-4,-25,69,64,-26,-14,-2,-9,33,57,-99}))
                || out.contains(StrVault.d(62670, new byte[]{69,-103,88,-62,48,-87,76,-17,-80,-102,99,88,-2,111}))
                || out.contains(StrVault.d(4868, new byte[]{-118,86,-21,57,-42,124,-67,100,54,-106,7,-80,-119,-86,42,-39,115})))) {
            return out;
        }
        ShizukuExecutor.CommandResult direct = ShizukuManager.execDirectWithOutput(cmd);
        if (direct != null && direct.output != null && !direct.output.trim().isEmpty()) {
            return direct.output.trim();
        }
        return out == null ? "" : out;
    }

    static int queryActiveDisplayId() {
        try {
            String out = ShizukuManager.execCommandOutput(StrVault.d(8475, new byte[]{17,69,4,29,15,-99,41,65,-9,-39,-77,46,-46,111,61,-65,-109,65,-45,65,-125,-112,-28,-73,82,19,76,-36,-98,-26,-96,-22,-76,125,-123,-116,75,111,81,-49,-30,98,-75,-51,29,33,18,-96,-128,124,111,-35,104,-2,-100,-35,-53,-114}));
            if (out != null && !out.isEmpty()) {
                Matcher m = DISPLAY_ID_PAT.matcher(out);
                if (m.find()) {
                    int id = Integer.parseInt(m.group(1));
                    if (id >= 0 && id <= 8) return id;
                }
            }
        } catch (Throwable ignored) {}
        return 0;
    }

    static int[] queryTruePhysicalSize() {
        try {
            String out = runReliableWmShell(StrVault.d(12082, new byte[]{-26,-6,-27,-50,35,40,3,-73,-122,33,51,-5,-89,97,83,-72,-113,9,96,23,24,10,39,-115,-62,-12,18,-112,25,38,12,-28,-40,-34}));
            if (out != null && !out.isEmpty()) {
                Matcher explicitPhysical = Pattern.compile(StrVault.d(55456, new byte[]{15,75,-49,-113,-61,29,-62,59,114,-15,126,73,-115,-9,-49,126,118,-36,99,-1,-88,5,14,105,-56,-91,8,-21,-105,-18,-60,54,-95,36,77,76,13,-116,98,-83,15})).matcher(out);
                if (explicitPhysical.find()) {
                    int w = Integer.parseInt(explicitPhysical.group(1));
                    int h = Integer.parseInt(explicitPhysical.group(2));
                    if (w >= 480 && h >= 480) return new int[]{w, h};
                }
                Matcher m1 = PHYS_WM_PAT.matcher(out);
                if (m1.find()) {
                    int w = Integer.parseInt(m1.group(1));
                    int h = Integer.parseInt(m1.group(2));
                    if (w >= 480 && h >= 480) return new int[]{w, h};
                }
            }
            String out2 = ShizukuManager.execCommandOutput(StrVault.d(15689, new byte[]{114,-10,-95,105,-83,41,78,-7,53,-14,89,-91,102,-76,-115,-61,-112,-25,-119,-90,-3,-127,-100,-59,-1,72,-59,-112,79,55,-25,-74,65,-35,56,-89,12,-80,1,-58,-22,-10,-99,23,-105,96,-109,-106,95,-98,89,26,-95,-35}));
            if (out2 != null && !out2.isEmpty()) {
                Matcher m2 = DUMPSYS_INIT_PAT.matcher(out2);
                if (m2.find()) {
                    int w = Integer.parseInt(m2.group(1));
                    int h = Integer.parseInt(m2.group(2));
                    if (w >= 480 && h >= 480) return new int[]{w, h};
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    static String buildOemStretchPrepCmd() {
        StringBuilder sb = new StringBuilder();
        sb.append(StrVault.d(19296, new byte[]{18,106,35,109,-75,20,77,16,-58,100,-46,-101,-8,-2,28,41,45,-103,17,37,58,-12,-46,19,-116,-103,-106,103,6,73,-48,28,53,-53,-17,73,-65,92,-15,107,111,-90,-15,-64,30,34,-2,47,59,-49,8,-49,-56,75,27,-62,36,-21,-84,77,-83,-54}));
        sb.append(StrVault.d(22903, new byte[]{-82,25,127,-96,-103,53,-26,4,76,58,-37,24,-54,-49,36,111,85,-80,107,-43,13,-15,-116,-56,-71,-112,-99,-36,-114,-99,-26,-33,38,120,77,-45,67,50,-117,32,46,-49,61,0,74,62,68,102,-98,-104,-102,44,40,-101,-104,-69,-74,37,44,76,-18,-10,-71,-121,36,-2,122,6,123}));
        return sb.toString();
    }

    private static boolean matchesTargetWithOemTolerance(int w, int h, int targetW, int targetH) {
        boolean direct = (Math.abs(w - targetW) <= 16 && Math.abs(h - targetH) <= 16);
        boolean swapped = (Math.abs(w - targetH) <= 16 && Math.abs(h - targetW) <= 16);
        return direct || swapped;
    }

    private static boolean checkOutputHasOverride(String state, int targetW, int targetH) {
        if (state == null || state.isEmpty()) return false;
        Matcher matcher = OVERRIDE_WM_PAT.matcher(state);
        while (matcher.find()) {
            try {
                int w = Integer.parseInt(matcher.group(1));
                int h = Integer.parseInt(matcher.group(2));
                if (matchesTargetWithOemTolerance(w, h, targetW, targetH)) return true;
            } catch (Throwable ignored) {}
        }
        return false;
    }

    private static boolean isRequestedSizeActive(String combinedOutput, int targetW, int targetH, int displayId) {
        if (checkOutputHasOverride(combinedOutput, targetW, targetH)) return true;
        try {
            String queryCmd = (displayId > 0)
                    ? (StrVault.d(26510, new byte[]{-105,-57,-71,53,89,73,125,109,-57,101,94}) + displayId + StrVault.d(30117, new byte[]{-98,69,-109,-118,-61,-76,-8,20,-65,52,-61,-86,4,74,-40,-63,25,49,11,33,69,-78,-12,88,75,-3,-24,89,-88,102,-66,110,29,-54,-119,57,127,-57,-107,-73,35}))
                    : StrVault.d(12082, new byte[]{-26,-6,-27,-50,35,40,3,-73,-122,33,51,-5,-89,97,83,-72,-113,9,96,23,24,10,39,-115,-62,-12,18,-112,25,38,12,-28,-40,-34});
            String state = runReliableWmShell(queryCmd);
            return checkOutputHasOverride(state, targetW, targetH);
        } catch (Throwable ignored) {}
        return false;
    }

    private static String classifyShellErrorRu(String diag) {
        if (diag == null || diag.trim().isEmpty()) {
            return StrVault.d(33724, new byte[]{-86,-57,-4,112,-14,75,30,-64,-62,-10,74,47,87,-63,-4,-4,-16,17,74,-123,18,99,-4,108,91,53,55,15,73,77,-32,-77,-75,-98,-110,-96,-3,-117,-60,71,118,56,-74,21,-92,52,4,72,53,117,38,-97,-19,-46,32,106,-10,-47,102,16,107,37,-127,-15,11,-6,13,-117,97,-40,-33,-45,-24,-5,-5,-97,-100,-94,24});
        }
        String low = diag.toLowerCase();
        if (low.contains(StrVault.d(37331, new byte[]{84,-50,26,-85,63,113,-19,84,-27,13,-25,-108,119,-118,112,-23,-123,97,36,-49,125}))
                || low.contains(StrVault.d(40938, new byte[]{17,55,66,-126,91,-39,-34,71,48,80,-111,-117,-7,-67,-41}))
                || low.contains(StrVault.d(44545, new byte[]{-34,74,-99,18,38,-48,-49,77,47,53,-102,111,-76,-7,100,-93,54,-13,82,-30,-69,-9}))
                || low.contains(StrVault.d(48152, new byte[]{-49,-46,18,-78,24,-43,-2,-13,-79,53,-28,-79,73,16,-56,-105,106}))
                || low.contains(StrVault.d(51759, new byte[]{63,-55,-6,-109,42,66,-127,34,52,-5,-66,87,20,39,-91,-125,14}))) {
            if (OemRefreshUnlockLib.isXiaomiFamily()) {
                return StrVault.d(55366, new byte[]{-18,-109,-123,70,87,96,35,77,122,109,-69,44,37,92,-111,-113,-87,57,-51,45,-29,99,20,47,-78,83,-93,39,-27,-123,-16,40,9,-86,21,-90,27,-96,15,-111,36,15,-17,-51,58,-122,122,-72,-26,96,53,40,48,-45,-84,-2,95,106,118,-84,10,69,-109,5,-90,-98,-123,98,1,73,-57,-112,-5,53,-76,2,-13,-83,16,-54,-113,-120,32,127,122,87,34,29,109,3,-7,-128,5,-107,-68,80,68,-100,-37,99,41,-119,-52,99,64,-10,-23,103,89,76,-43,-77,-89,66,-92,-55,10,-12,51,24,-36,115,11,-96,-30,-58,-112,83,-88,-21,-46,-127,-20,-48,-51,-18,-78,83,-48,-127,-51,107,80});
            }
            return StrVault.d(58973, new byte[]{43,67,-61,-54,125,-113,0,-28,-111,-112,-124,-84,-55,-42,51,105,-54,85,78,-122,81,61,-99,79,-124,40,70,99,-85,108,55,-88,-40,-76,111,-71,-69,19,-88,-95,-58,-127,-84,-8,115,117,-77,-58,-64,-27,-48,64,73,-22,-79,-14,117,41,89,-6,-10,118,60,9,40,15,99,-71,-124,28,-89,-81,-16,111,-49,-89,32,25,82,72,96,13,54,-124,-66,-61,-33,-59,94,-18,87,68,75,50,-3,-98,58,82,0,99,-95,-77,-94,-85,100,79,47,52,-34,-56,-57,104,-112,74,6,-85,-78,107,19,20,45,-66,-7,-110,41,13,-103,-92,-46,28,123,45,122,79,25,-128,121,-124,116,-127,-52,102,-108,-95,-27,6,97,65,-44,84,34});
        }
        return StrVault.d(62580, new byte[]{36,-19,-27,40,97,114,103,77,-37,45,22,27,104,11,87,-21,92,-89,-93,-40,-113,76,-73,-18,31,-80,125,39,-42,-118,-40,88,93,-80,44,-118,29,-119,-77,-104,50,-65,39,7,108,47,27,72,61,-95,-51,-68,-120,25,-65,52,38,77,-128,-111,-81,87,-25,105,-113,106,-74,-106,-65,-9,28,51,-120,-121,39,-62,14,-27,-92,0,26,-100,-113,-126,95,27,-99,88,-72,-75,32,-41,-10,94,-95,49,-113,-89,103,16,104,86,-92});
    }

    /**
     * Universal 4-pass multi-OEM `wm size` override (Android 10-16):
     * Uses Android-compliant `wm size WxH -d <id>` syntax, avoids resetting already-applied sizes,
     * and works across MIUI/HyperOS, Samsung OneUI, RealmeUI/ColorOS/OxygenOS, Vivo, Transsion, Honor & AOSP.
     */

    static int queryTruePhysicalDensity() {
        try {
            String out = runReliableWmShell(StrVault.d(54830, new byte[]{33,-26,-102,-73,-35,116,-100,73,20,-76,-113,-33,115,61,107,40,102,40,-13,83,31,61,74,35,105,-52,113,-16,105,-92,15,72,61,69,-23,-76,-115,-24,111,1}));
            if (out != null && !out.isEmpty()) {
                Matcher m = PHYS_DENSITY_PAT.matcher(out);
                if (m.find()) {
                    int dpi = Integer.parseInt(m.group(1));
                    if (dpi >= 120 && dpi <= 960) return dpi;
                }
            }
        } catch (Throwable ignored) {}
        return 0;
    }

    static int queryCurrentOverrideDensity() {
        try {
            String out = runReliableWmShell(StrVault.d(65040, new byte[]{-53,98,-96,-69,43,-31,-18,-50,11,103,-90,-39,90,-38,-100,-41,111,-124,-77,3,70,-45,-122,19,-46,64,-109,-55,-99,-18,-108,91,51,-58,114,115,-62,-26,41,78}));
            if (out != null && !out.isEmpty()) {
                Matcher m = OVERRIDE_DENSITY_PAT.matcher(out);
                if (m.find()) {
                    int dpi = Integer.parseInt(m.group(1));
                    if (dpi >= 120 && dpi <= 960) return dpi;
                }
            }
        } catch (Throwable ignored) {}
        return 0;
    }

    static boolean applyUniversalWmDensity(int targetDpi) {
        final int safeDpi = Math.max(160, Math.min(720, targetDpi));
        final int dispId = queryActiveDisplayId();
        try {
            String cmd1 =
                    StrVault.d(58501, new byte[]{-65,-12,30,79,104,-106,-95,-36,-94,120,25,102,115,34,57,-123,45,-96,-106}) + safeDpi + StrVault.d(62172, new byte[]{48,-51,103,81,81,-18,-3,43,-24,66,126,-26,126,60,-19,104,60,-8}) + safeDpi + StrVault.d(4560, new byte[]{31,-125,-43,-100,-3,14,-64,76,-105,-44,33,18,65,-7,-95,-56,56,49,-57,44,-29,-13});
            String res1 = runReliableWmShell(cmd1);
            if (res1 != null) {
                Matcher m = OVERRIDE_DENSITY_PAT.matcher(res1);
                if (m.find() && Math.abs(Integer.parseInt(m.group(1)) - safeDpi) <= 8) {
                    return true;
                }
            }
            String cmd2 =
                    StrVault.d(8231, new byte[]{53,117,117,114,-51,107,8,106,64,-93,-122,20,-81,-12,27,-100,-92,40,121}) + safeDpi + StrVault.d(11902, new byte[]{102,65,-6,16}) + dispId
                    + StrVault.d(15573, new byte[]{108,-46,108,24,35,-7,88,77,14,-69,95,34,-107,-126,-101,8,8,-64}) + safeDpi + StrVault.d(19244, new byte[]{-56,121,101,20}) + dispId
                    + StrVault.d(22915, new byte[]{3,0,68,-118,-30,-15,-83,-12,17,111,23,-39,-115,-40,13,-95,-3,63,29,18,76,98,78,6,7,-2,2,-48,-10,34,94,-13,50,42,41,-122,-117,28,-66,22,43,-96,-68,-88,101,-90,-96,-11,-77,-47}) + safeDpi
                    + StrVault.d(26586, new byte[]{113,-99,-57,-79,28,111,-71,-110,115,95,116,0,116,-117,90,105,-51,-109,0,-80,-39,106,80,51,-19,-58,-86,108,20});
            String res2 = runReliableWmShell(cmd2);
            if (res2 != null) {
                Matcher m = OVERRIDE_DENSITY_PAT.matcher(res2);
                if (m.find() && Math.abs(Integer.parseInt(m.group(1)) - safeDpi) <= 8) {
                    return true;
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    static void resetWmDensity() {
        try {
            runReliableWmShell(
                    StrVault.d(30257, new byte[]{-64,48,-20,108,12,-12,-33,92,14,118,-28,103,18,51,-72,72,-78,-112,79,25,108,-116,-84,-79,109,36,-119,-104,-5,-74,-127,48,91,-35,-106,-73,-53,-74,-54,-75,-93,-17,-83,69,88,-104,37,28,-47,124,63,-3,-54,93,-102,-109,-93,19,-91})
                    + StrVault.d(33928, new byte[]{16,-22,68,11,-103,-13,-86,-94,-111,18,114,-38,-61,-37,35,-71,-25,-28,111,-64,61,-99,65,-92,111,-23,123,54,-28,-99,53,-73,-56,100,-88,34,-125,75,-65,-86,-25,71,114,-7,17,-93,26,35,-32,94,20,-99,-20,-75,55,-43,-121,-68,55})
                    + StrVault.d(37599, new byte[]{-11,90,88,94,-17,116,-46,-81,28,-58,-99,29,-38,-3,-44,-115,94,111,-84,-47,-99,-15,-52,114,-98,-120,-61,-7,-115,76,-57,112,5,-8,-63,114,-60,-23,-8,-8,-30,116,-36,-76,71,-21,102,0,54,63,-85,21,-20,30,-115,86,-42,-90,96})
                    + StrVault.d(41270, new byte[]{81,23,70,68,92,112,80,42,97,26,-114,90,10,-39,124,-104,125,-75,-110,84,-34,113,102,-68,59,27,7,17,94,114,57,-21,-83,124,-122,-105,62,54,66,-53,29,53,26,-27,76,-120,30,52,69,82,89,-39,58,-106,-108,27,116,-19,-70,-124,-19,112,-14,-108,55,-70})
            );
        } catch (Throwable ignored) {}
    }

    static boolean applyUniversalWmSize(int outW, int outH) {
        final String wmArg = outW + StrVault.m(455059180, new byte[]{12}) + outH;
        final String forcedArg = outW + StrVault.m(1737220828, new byte[]{105}) + outH;
        final int dispId = queryActiveDisplayId();
        lastStretchErrorRu = "";

        // Pass 1: Standard `cmd window size WxH` + `wm size WxH`
        String pass1 =
                buildOemStretchPrepCmd() +
                StrVault.d(4778, new byte[]{-50,-8,-80,30,8,-94,86,57,-17,94,-4,-2,-57,107,-112,-22,18,74,-53,-85,-106,121,-2,66,1,-50,25,-20,28,-113,47,54,-65,-4,69,17,-32,-75,87,31,-80,-58,88,97,90,95,-93,-89,22,-102,100,-118,127,-91,12,-101}) +
                StrVault.d(8385, new byte[]{50,52,-24,-36,25,-2,-20,118,-47,116,103,86,75,-65,101,-23}) + wmArg + StrVault.d(15599, new byte[]{-23,-109,-10,-79,-108,54,-75}) +
                StrVault.d(11992, new byte[]{-30,-121,-2,89,94,-110,-33,-47}) + wmArg + StrVault.d(15599, new byte[]{-23,-109,-10,-79,-108,54,-75}) +
                StrVault.d(12082, new byte[]{-26,-6,-27,-50,35,40,3,-73,-122,33,51,-5,-89,97,83,-72,-113,9,96,23,24,10,39,-115,-62,-12,18,-112,25,38,12,-28,-40,-34});
        String res1 = runReliableWmShell(pass1);
        if (isRequestedSizeActive(res1, outW, outH, dispId)) {
            return true;
        }

        // Pass 2: Android 12-16 compliant `-d <id>` AFTER size + `display_size_forced`
        String pass2 =
                StrVault.d(19206, new byte[]{-81,-48,60,63,-50,-42,103,-109,-35,0,-37,77,-16,-95,-60,-43,17,-86,-14,-118,53,54,-90,39,-76,-103,14,-95,-58,95,98,21,-104,-99,97,-77,52,-27,-47,68}) + forcedArg + StrVault.d(15599, new byte[]{-23,-109,-10,-79,-108,54,-75}) +
                StrVault.d(8385, new byte[]{50,52,-24,-36,25,-2,-20,118,-47,116,103,86,75,-65,101,-23}) + wmArg + StrVault.d(22813, new byte[]{57,8,-118,-29}) + dispId + StrVault.d(15599, new byte[]{-23,-109,-10,-79,-108,54,-75}) +
                StrVault.d(11992, new byte[]{-30,-121,-2,89,94,-110,-33,-47}) + wmArg + StrVault.d(22813, new byte[]{57,8,-118,-29}) + dispId + StrVault.d(15599, new byte[]{-23,-109,-10,-79,-108,54,-75}) +
                StrVault.d(12082, new byte[]{-26,-6,-27,-50,35,40,3,-73,-122,33,51,-5,-89,97,83,-72,-113,9,96,23,24,10,39,-115,-62,-12,18,-112,25,38,12,-28,-40,-34});
        String res2 = runReliableWmShell(pass2);
        if (isRequestedSizeActive(res2, outW, outH, dispId)) {
            return true;
        }

        // Pass 3: Direct Shizuku.newProcess (breaks sticky WMS cache on Android 14-16)
        ShizukuExecutor.CommandResult direct = ShizukuManager.execDirectWithOutput(
                StrVault.d(4778, new byte[]{-50,-8,-80,30,8,-94,86,57,-17,94,-4,-2,-57,107,-112,-22,18,74,-53,-85,-106,121,-2,66,1,-50,25,-20,28,-113,47,54,-65,-4,69,17,-32,-75,87,31,-80,-58,88,97,90,95,-93,-89,22,-102,100,-118,127,-91,12,-101}) +
                StrVault.d(26420, new byte[]{-78,-77,80,32,-34,-65,10,35,11,79,29,11,78,-45,-60,-116,126,101,108,-86,-34,91,101,-71,-27,116,-118}) +
                StrVault.d(11992, new byte[]{-30,-121,-2,89,94,-110,-33,-47}) + wmArg + StrVault.d(30027, new byte[]{-89,116,17,-40,38,-30,-81,97,-82,12,125,-10,35,73,-127,-92,-112,-68,-50,-8,47,-89,124}) + wmArg + StrVault.d(15599, new byte[]{-23,-109,-10,-79,-108,54,-75}) +
                StrVault.d(19206, new byte[]{-81,-48,60,63,-50,-42,103,-109,-35,0,-37,77,-16,-95,-60,-43,17,-86,-14,-118,53,54,-90,39,-76,-103,14,-95,-58,95,98,21,-104,-99,97,-77,52,-27,-47,68}) + forcedArg + StrVault.d(33634, new byte[]{-68,75,-95,59,79,-125,-121,18,-69,54,-119,-89,-120,6}) +
                StrVault.d(12082, new byte[]{-26,-6,-27,-50,35,40,3,-73,-122,33,51,-5,-89,97,83,-72,-113,9,96,23,24,10,39,-115,-62,-12,18,-112,25,38,12,-28,-40,-34})
        );
        String res3 = (direct != null && direct.output != null) ? direct.output : "";
        if (isRequestedSizeActive(res3, outW, outH, dispId)) {
            return true;
        }

        // Pass 4: Legacy `-d` prefix order for older Android 10-11 vendor binaries
        String pass4 =
                StrVault.d(26510, new byte[]{-105,-57,-71,53,89,73,125,109,-57,101,94}) + dispId + StrVault.k(630535482, 1418019409, new byte[]{-64}) + wmArg + StrVault.d(15599, new byte[]{-23,-109,-10,-79,-108,54,-75}) +
                StrVault.d(37241, new byte[]{66,92,-21,-78,-28,-87,-66,79,-101,45,-35,87,-115,-1,35,71,-60,121,-35}) + dispId + StrVault.m(1194925570, new byte[]{38}) + wmArg + StrVault.d(15599, new byte[]{-23,-109,-10,-79,-108,54,-75}) +
                StrVault.d(12082, new byte[]{-26,-6,-27,-50,35,40,3,-73,-122,33,51,-5,-89,97,83,-72,-113,9,96,23,24,10,39,-115,-62,-12,18,-112,25,38,12,-28,-40,-34});
        String res4 = runReliableWmShell(pass4);
        if (isRequestedSizeActive(res4, outW, outH, dispId)) {
            return true;
        }

        String combinedDiag = (res1 == null ? "" : res1) + StrVault.m(700675433, new byte[]{-126}) + (res2 == null ? "" : res2) + StrVault.k(471179809, 575865349, new byte[]{-10}) + res3 + StrVault.m(1377650972, new byte[]{-49}) + (res4 == null ? "" : res4);
        lastStretchErrorRu = classifyShellErrorRu(combinedDiag);
        return false;
    }
}
