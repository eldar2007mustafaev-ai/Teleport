package com.teleport.so2;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Multi-OEM Display Stretch & Physical Panel Library (Android 10-16):
 * 4-pass WindowManagerService size override + real stderr diagnostics across HyperOS/MIUI,
 * RealmeUI/ColorOS/OxygenOS, Samsung OneUI, Vivo OriginOS, Transsion XOS/HiOS, Honor & AOSP.
 */
final class OemDisplayStretchLib {

    private static final Pattern PHYS_WM_PAT = Pattern.compile(StrVault.d(59964, new byte[]{-78,-119,-32,19,37,2,-122,-1,-86,119,92,-26,-11,113,-67,-124,5,-98,76,-125,16,122,14,-65,-128,-109,-45,76}));
    private static final Pattern ANY_WM_PAT = Pattern.compile(StrVault.d(5561, new byte[]{4,92,124,82,26,-113,64,-126,29,69,84,-88,-112,-18,-48,-35,-82,30,-84,-114,-98,-74,-94,-94,68,26,124,-57,35,68,-101,-8,-89,-106,14,-112,-76,-33,-128,101,-115}));
    private static final Pattern DUMPSYS_INIT_PAT = Pattern.compile(StrVault.d(9158, new byte[]{81,104,-33,40,62,2,-122,-36,-34,83,92,-14,-120,-73,-55,-94}));

    private static volatile String lastStretchErrorRu = "";

    private OemDisplayStretchLib() {}

    static String getLastStretchErrorRu() {
        return lastStretchErrorRu;
    }

    private static String runReliableWmShell(String cmd) {
        String out = ShizukuManager.execCommandOutput(cmd);
        if (out != null && (out.contains(StrVault.d(12755, new byte[]{-5,-24,-22,-124,-29,-123,-21,-31,-2,-113,44,-13,1,95})) || out.contains(StrVault.d(16352, new byte[]{67,89,81,115,-56,83,-32,-42,-75,111,65,-14,-97,-9})) || out.contains(StrVault.d(19949, new byte[]{36,-39,14,28,121,103,-31,-105,-114,-70,-110,114,54,-77,8,126,72})))) {
            return out;
        }
        ShizukuExecutor.CommandResult direct = ShizukuManager.execDirectWithOutput(cmd);
        if (direct != null && direct.output != null && !direct.output.trim().isEmpty()) {
            return direct.output.trim();
        }
        return out == null ? "" : out;
    }

    static int[] queryTruePhysicalSize() {
        try {
            String out = runReliableWmShell(StrVault.d(23546, new byte[]{-47,-5,6,87,110,-75,10,45,36,-5,120,51,81,-40,-73,-126,102,54,48,101,-1,-28,-40,-14,-98,-16,23,70,-88,35,74,1,-55,-85}));
            if (out != null && !out.isEmpty()) {
                // Prefer the explicitly reported physical panel size. On some OEM builds
                // `wm size` prints the active override before the physical size; accepting
                // the first arbitrary WxH pair makes later stretch calculations compound
                // an earlier override (especially on tablets and after app relaunch).
                Matcher explicitPhysical = Pattern.compile("(?im)^\\s*Physical size:\\s*(\\d+)x(\\d+)\\s*$").matcher(out);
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
                // Do not fall back to an arbitrary WxH match here: it can be the
                // currently forced override rather than the panel's native dimensions.
            }
            String out2 = ShizukuManager.execCommandOutput(StrVault.d(27143, new byte[]{-62,-36,12,-10,-125,-20,107,-20,-4,124,-84,-36,48,50,41,103,-10,101,45,31,78,108,18,36,46,27,-16,98,-73,73,37,26,-39,-76,-82,47,-27,43,25,-120,26,109,-104,-39,45,-26,96,110,-122,81,-4,-122,-117,-82}));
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
        sb.append(StrVault.d(30740, new byte[]{-94,103,118,78,-112,-91,-43,99,-64,-26,-2,-91,43,2,-82,-8,-26,-104,35,-21,44,-40,33,81,-11,-40,22,1,-94,62,-64,97,-17,-73,14,-82,116,29,99,-72,71,-78,-45,-67,-19,-16,121,95,110,51,-72,-77,-112,-83,0,-98,69,-108,-22,6,-86,-73}));
        sb.append(StrVault.d(34337, new byte[]{49,28,107,109,16,-85,9,62,15,-65,75,-78,-7,-12,121,67,-114,94,39,76,45,-67,99,-87,-68,101,-43,-71,-41,-127,121,10,100,32,-27,64,-66,127,-97,-31,-38,-29,-58,11,-2,-44,-96,125,-107,-123,-91,-61,66,-71,104,65,6,115,-111,-26,22,-7,-14,22,78,1,48,-33,-43}));
        return sb.toString();
    }

    private static boolean hasAppliedSize(String out, String wmArg) {
        if (out == null || out.isEmpty()) return false;
        if (out.contains(StrVault.d(37934, new byte[]{-65,-25,109,59,108,-99,-79,115,34,-84,-12,77,-18,95}))) return true;
        int idx = out.indexOf(wmArg);
        while (idx >= 0) {
            // Make sure wmArg isn't just Physical size!
            int lineStart = out.lastIndexOf('\n', idx);
            String line = out.substring(lineStart + 1, Math.min(out.length(), idx + wmArg.length() + 4));
            if (!line.contains(StrVault.d(41531, new byte[]{111,-30,28,101,105,-29,62,40,17,109,17,-78,-96,90}))) {
                return true;
            }
            idx = out.indexOf(wmArg, idx + wmArg.length());
        }
        return false;
    }

    private static String classifyShellErrorRu(String diag) {
        if (diag == null || diag.trim().isEmpty()) {
            return StrVault.d(45128, new byte[]{-107,113,46,124,-70,-17,-104,-27,-36,-104,110,127,92,66,-52,96,-120,107,-31,-60,-85,-105,70,-108,9,-128,-59,-70,-99,-42,25,34,-124,107,-122,70,100,-36,107,-27,-9,32,1,104,119,-71,42,46,79,-80,-19,-127,-14,-83,28,75,-106,44,-62,-49,32,-24,50,44,78,-96,15,-68,-2,16,97,63,-71,-6,30,-13,74,90,108});
        }
        String low = diag.toLowerCase();
        if (low.contains(StrVault.d(48725, new byte[]{-38,84,-8,-64,-69,99,19,-44,-40,0,101,76,-73,112,0,-93,69,56,-116,-112,-34}))
                || low.contains(StrVault.d(52322, new byte[]{-120,89,108,-8,-117,-84,-121,118,27,-27,-80,0,-119,68,107}))
                || low.contains(StrVault.d(55919, new byte[]{-37,-79,-73,-116,127,77,-28,-37,101,103,-16,-7,92,90,118,-90,94,99,-89,116,21,74}))
                || low.contains(StrVault.d(59516, new byte[]{82,-128,92,91,57,48,-118,72,112,-84,-21,-61,83,10,41,118,-28}))
                || low.contains(StrVault.d(5113, new byte[]{-127,2,42,125,102,64,11,-68,-124,-113,113,90,41,58,-101,5,33}))) {
            if (OemRefreshUnlockLib.isXiaomiFamily()) {
                return StrVault.d(8710, new byte[]{43,123,12,89,-125,28,86,111,-111,77,66,-118,-20,88,55,-23,126,10,-81,-53,-72,-65,-45,104,34,6,-128,-55,-23,65,-83,-6,-50,-94,-116,-56,76,108,24,115,87,15,124,-17,75,18,-9,66,-50,-8,23,-26,113,12,70,-104,82,90,63,14,-125,73,-96,34,101,54,76,-112,-56,-91,12,25,72,21,109,-104,103,-23,34,-124,18,96,90,36,21,116,15,95,-64,83,-122,119,36,17,3,-70,-31,52,-94,-11,122,-27,-23,-67,-51,-87,-106,-124,-99,8,-102,13,-100,10,54,-121,-69,123,-35,-119,-119,3,-78,82,-5,-94,-51,-83,7,16,-53,43,-51,-68,-64,-8,-33,115,73,-13,-74,-73,-83});
            }
            return StrVault.d(12307, new byte[]{60,-122,-103,-4,115,-108,-19,42,47,-32,30,49,-67,63,78,-30,-126,-123,124,106,-21,13,106,-73,-34,51,-124,-74,-117,31,58,-108,-40,-70,37,67,72,-14,-88,-53,69,10,75,61,-65,35,-29,-127,121,46,-55,123,-106,-1,97,-79,58,17,-8,-40,121,-91,112,64,110,0,-85,58,31,79,60,18,25,29,-57,-30,70,51,117,-60,10,23,-58,-63,126,-3,110,23,-38,-57,26,-89,66,-27,122,95,-41,98,115,-126,-95,126,92,-41,24,62,-92,-114,-19,-104,109,-91,71,100,-61,64,-31,-110,13,-14,3,-120,120,-34,-50,-114,75,8,55,-3,-11,122,32,0,119,-1,-101,-88,-38,-9,-112,-30,5,-85,-67,73,31,125,-14,-8,121});
        }
        return StrVault.d(15904, new byte[]{-121,93,-2,68,97,-10,111,-40,52,17,71,-86,-50,22,52,-96,-30,98,71,62,78,101,-108,14,-45,33,-29,-19,51,47,28,80,39,-10,-53,5,-96,106,73,-56,-75,98,64,8,-80,-60,-85,127,113,56,67,-44,-9,41,84,25,-45,-10,-63,-31,74,60,101,103});
    }


    private static boolean isRequestedSizeActive(String wmArg) {
        try {
            // OEMs differ in whether `wm size` is implemented by the legacy wm
            // command or by cmd window. Query both independently; some builds return
            // an empty result for one command even though the other reports the state.
            String state = runReliableWmShell("wm size 2>&1; cmd window size 2>&1; wm size -d 0 2>&1; cmd window size -d 0 2>&1");
            if (state == null || state.isEmpty()) return false;
            Pattern override = Pattern.compile("(?im)^\\s*Override size:\\s*(\\d+)x(\\d+)\\s*$");
            Matcher matcher = override.matcher(state);
            while (matcher.find()) {
                if ((matcher.group(1) + "x" + matcher.group(2)).equals(wmArg)) return true;
            }
            // A few OEM implementations print the active logical size using a
            // different label. Never count the physical panel line as an override.
            Pattern logical = Pattern.compile("(?im)^\\s*(?:Current|Logical|Forced) size:\\s*(\\d+)x(\\d+)\\s*$");
            matcher = logical.matcher(state);
            while (matcher.find()) {
                if ((matcher.group(1) + "x" + matcher.group(2)).equals(wmArg)) return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static boolean trySimpleWmFallback(String wmArg) {
        // Last-resort compatibility path for OEMs whose shell accepts only one
        // WindowManager command per process (common on customized Android builds).
        final String[] commands = new String[] {
                "wm size " + wmArg,
                "cmd window size " + wmArg,
                "wm size -d 0 " + wmArg,
                "cmd window size -d 0 " + wmArg
        };
        for (String command : commands) {
            try {
                ShizukuExecutor.CommandResult result = ShizukuManager.execDirectWithOutput(command + " 2>&1");
                if (isRequestedSizeActive(wmArg)) return true;
                if (result != null && result.success && result.output != null
                        && (result.output.contains("Error") || result.output.contains("error"))) {
                    lastStretchErrorRu = classifyShellErrorRu(result.output);
                }
            } catch (Throwable ignored) {}
        }
        return isRequestedSizeActive(wmArg);
    }

    /**
     * Applies `wm size WxH` across 4 passes with real stderr diagnostics so MIUI/HyperOS
     * security-settings blocks are detected immediately instead of misreporting Shizuku access!
     */
    static boolean applyUniversalWmSize(int outW, int outH) {
        final String wmArg = outW + "x" + outH;
        final String forcedArg = outW + "," + outH;
        lastStretchErrorRu = "";

        // Pass 1: Clear stale OEM display_size_forced first so HyperOS/OneUI/ColorOS don't reject new override!
        String pass1 =
                buildOemStretchPrepCmd() +
                StrVault.d(19501, new byte[]{71,5,18,-73,-7,-112,17,83,-109,58,-101,101,-46,32,87,-97,-100,126,-46,-27,-4,-49,13,-69,-29,-119,-107,79,-34,90,-31,115,0,-70,-103,-128,-18,87,-113,-106,-122,115,-38,122,-52,28,82,2,123,47,-9,-4,-101,87,57,74}) +
                StrVault.d(23098, new byte[]{105,-120,-7,14,81,78,-80,-109,94,23,-23,-45,68,-82,-38,86}) + wmArg + StrVault.d(26695, new byte[]{-77,92,-92,-42,-44,-98,21}) +
                StrVault.d(30292, new byte[]{-69,23,60,15,-103,8,-120,-110}) + wmArg + StrVault.d(33889, new byte[]{-81,-45,-122,25,-77,-114,3}) +
                StrVault.d(37486, new byte[]{108,-44,-25,80,-16,-59,25,32,-77,-27,66,108,-75,-48,-108,-90,52,-116,-115,34,-26,-4,-76,2,-22,111,6,-42,-117,6,16,61,8,2});
        String res1 = runReliableWmShell(pass1);
        if (isRequestedSizeActive(wmArg)) {
            return true;
        }

        // Pass 2: Explicit display 0 (`-d 0`) + `display_size_forced` global setting (MIUI/HyperOS/ColorOS)
        String pass2 =
                StrVault.d(41083, new byte[]{79,83,6,-96,-8,-66,-45,94,62,30,12,61,-106,47,104,15,-58,5,47,-76,51,44,-55,80,-106,118,82,80,12,-87,-72,-7,99,-59,-34,-124,-25,-19,36,-14}) + forcedArg + StrVault.d(44680, new byte[]{-99,-105,24,115,-41,-24,3}) +
                StrVault.d(48277, new byte[]{22,-109,-109,-2,-20,-35,-25,-42,-101,110,-128,28,68,-79,-113,124,-29,-111,-105,-68,86}) + wmArg + StrVault.d(51874, new byte[]{-124,10,30,49,-102,-9,-18}) +
                StrVault.d(55471, new byte[]{76,-22,124,-40,115,69,43,85,-37,-32,-50,80,73}) + wmArg + StrVault.d(59068, new byte[]{4,122,-84,99,123,106,72}) +
                StrVault.d(4665, new byte[]{49,62,-119,-2,78,-3,16,-46,-114,-109,85,-87,27,120,-60,31,-2,8,-128,114,11,27,112,-35,-45,91,108,104,-112,-5,-56,62,39,28});
        String res2 = runReliableWmShell(pass2);
        if (isRequestedSizeActive(wmArg)) {
            return true;
        }

        // Pass 3: Reset-then-apply via direct Shizuku.newProcess (breaks sticky WMS cache on Android 14-16)
        ShizukuExecutor.CommandResult direct = ShizukuManager.execDirectWithOutput(
                StrVault.d(8262, new byte[]{-27,-1,-84,93,-117,55,51,-66,87,81,-61,110,-21,27,62,-89,-34,91,-110,93,30,-12,-95,-23,114,55,59,35,-3,54,-97,114,-28,42,15,41,-117,-30,-89,10,46,123,-89,-93,36,89,8,-79,-36,47,-113,-82,84,-35,-97,-113}) +
                StrVault.d(11859, new byte[]{6,-112,29,-95,5,36,44,-96,-14,-47,-9,-28,86,-35,66,-30,40,-71,-59,66,-9,-112,-31,89,62,56,-73}) +
                StrVault.d(15456, new byte[]{-123,99,106,-83,16,91,-112,-84}) + wmArg + StrVault.d(19053, new byte[]{-119,18,101,-49,56,-91,-21,-7,69,-118,67,52,82,-70,87,22,116,-126,-7,-24,-21,-50,114}) + wmArg + StrVault.d(22650, new byte[]{61,95,-114,-125,79,113,-40}) +
                StrVault.d(26247, new byte[]{24,-69,-93,-114,-96,40,12,-104,-40,30,-95,40,-91,18,92,-72,3,-10,-40,90,104,-41,-12,3,81,-44,-84,-123,23,81,11,85,-110,-9,30,64,-92,-30,93,-38}) + forcedArg + StrVault.d(29844, new byte[]{-53,91,-111,65,-105,35,94,-21,77,-73,-79,113,-3,125}) +
                StrVault.d(33441, new byte[]{-24,12,78,-125,71,55,36,81,-106,-94,-62,-25,125,24,-1,-90,121,116,-26,-43,-84,-69,-78,-4,46,-126,40,-60,-52,-120,-10,-115,-84,-2})
        );
        String res3 = (direct != null && direct.output != null) ? direct.output : "";
        if (isRequestedSizeActive(wmArg)) {
            return true;
        }

        String pass4 = "wm size -d 0 " + wmArg + "; cmd window size -d 0 " + wmArg + "; wm size -d 0; cmd window size -d 0";
        String res4 = runReliableWmShell(pass4);
        if (isRequestedSizeActive(wmArg)) return true;
        // Independent, single-command attempts avoid shell-chain parsing quirks on
        // vendor ROMs. Success is based on a fresh WindowManager read-back, not on
        // the process exit code alone.
        if (trySimpleWmFallback(wmArg)) return true;
        String stateDiag = runReliableWmShell("wm size; cmd window size");
        String combinedDiag = (res1 == null ? "" : res1) + "\n" + (res2 == null ? "" : res2) + "\n" + res3 + "\n" + (res4 == null ? "" : res4) + "\n" + (stateDiag == null ? "" : stateDiag);
        lastStretchErrorRu = classifyShellErrorRu(combinedDiag);
        return false;
    }
}
