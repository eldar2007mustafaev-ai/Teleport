package com.teleport.so2.p0;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class FixSensCoreLib {
    public static final int P_RAZOR = 1, P_IOS = 3, P_ROG = 4, P_ULTRA = 5, P_CUSTOM = 6;
    public static final int P_DERGANNIY = 7, P_SPRAY = 8, P_RAW_IOS = 9;

    private static volatile int customGainPct = 100, customChunkPx = 0, customPredictDeci = 0;
    private static volatile int customPhaseLeadPct = 0, customSettleMs = 0, customFilterPct = 0;
    private static volatile int customDzCenti = 0, customNzCenti = 0;
    private static volatile boolean customAntiResample = true, customOemTouch = true;

    private FixSensCoreLib() {}

    public static void setCustomShellTuning(int predictDeci, int inertiaPct, int phaseLeadPct, int microBoostPct, int settleMs, int filterPct, int snapDeciDeg, int straightenPct) {
        customPredictDeci = Math.max(0, Math.min(50, predictDeci));
        customPhaseLeadPct = Math.max(0, Math.min(400, phaseLeadPct));
        customSettleMs = Math.max(0, Math.min(35, settleMs));
        customFilterPct = Math.max(0, Math.min(90, filterPct));
    }
    public static void setCustomChunkPx(int chunkPx) { customChunkPx = Math.max(0, Math.min(60, chunkPx)); }
    public static void setCustomSensTuning(int gainPct, int gainXPct, int gainYPct, int dzCenti, int nzCenti) {
        customGainPct = Math.max(50, Math.min(250, gainPct));
        customDzCenti = Math.max(0, Math.min(400, dzCenti));
        customNzCenti = Math.max(0, Math.min(800, nzCenti));
    }
    public static void setCustomRealFlags(boolean antiResample, boolean oemTouchBoost) {
        customAntiResample = antiResample; customOemTouch = oemTouchBoost;
    }
    public static int[] profileTuning(int presetNum) { return new int[] {100,100,100,0,0,0,0,0,0,0,0,0,0,0,0,0}; }
    public static float antiRecoilFactor(int presetNum) { return 0.0f; }

    public static java.util.Set<String> collectInstalledGamePackages(Context ctx) {
        java.util.Set<String> pkgs = new java.util.LinkedHashSet<>();
        try {
            String t = TeleportEngine.getBlurryTargetPackage();
            if (t != null && t.matches("[a-zA-Z0-9._]{3,120}")) pkgs.add(t);
        } catch (Throwable ignored) {}
        if (ctx == null) return pkgs;
        try {
            android.content.pm.PackageManager pm = ctx.getPackageManager();
            if (pm == null) return pkgs;
            String self = ctx.getPackageName();
            String[] kws = new String[]{
                "stand", "chillow", "so2", "axlebolt", "counter", "flame",
                "standleo", "standknife", "standrise", "standprivate", "customrise", "evolute",
                "pubg", "ig", "codm", "callofduty", "activision", "freefire", "garena",
                "bloodstrike", "critical", "criticalops", "arenabreakout", "arena",
                "combat", "combatmaster", "blockstrike", "forwardassault", "strikers",
                "shooter", "warface", "breakout", "deltaforce", "farlight", "private",
                "project", "tactical", "polywar", "valorant", "fortnite", "apex",
                "fps", "netease", "tencent", "mlbb", "brawl"
            };
            for (android.content.pm.ApplicationInfo ai : pm.getInstalledApplications(0)) {
                if (ai == null || ai.packageName == null) continue;
                String pn = ai.packageName;
                if (pn.equals(self) || !pn.matches("[a-zA-Z0-9._]{3,120}")) continue;
                String lp = pn.toLowerCase(java.util.Locale.US);
                if (lp.startsWith("com.android.") || lp.startsWith("com.google.") || lp.startsWith("com.teleport.")) continue;
                boolean isGame = (ai.flags & android.content.pm.ApplicationInfo.FLAG_IS_GAME) != 0
                        || (android.os.Build.VERSION.SDK_INT >= 26 && ai.category == android.content.pm.ApplicationInfo.CATEGORY_GAME);
                if (!isGame) {
                    for (String kw : kws) {
                        if (lp.contains(kw)) { isGame = true; break; }
                    }
                }
                if (isGame) {
                    pkgs.add(pn);
                    if (pkgs.size() >= 128) break;
                }
            }
        } catch (Throwable ignored) {}
        return pkgs;
    }

    public static String buildRawToggleCmd(boolean enabled) {
        return enabled
                ? SensShProfiles.buildPresetCommand(null, SensShProfiles.PROFILE_RAW, 240, 0, 0, false)
                : SensShProfiles.buildResetCommand();
    }
    public static String buildInputShellCmd(int presetNum, int devHz) { return buildInputShellCmd(null, presetNum, devHz); }
    public static String buildInputShellCmd(Context ctx, int presetNum, int devHz) {
        int profile = SensShProfiles.PROFILE_SHARP;
        switch (presetNum) {
            case P_RAZOR: profile = SensShProfiles.PROFILE_SHARP; break;
            case P_DERGANNIY: profile = SensShProfiles.PROFILE_FLICK_MAX; break;
            default:
                profile = (customPredictDeci > 0 || customChunkPx != 0)
                        ? SensShProfiles.PROFILE_CUSTOM
                        : SensShProfiles.PROFILE_SHARP;
                break;
        }
        return SensShProfiles.buildPresetCommand(
                ctx, profile, devHz, customChunkPx, customPredictDeci, customOemTouch
        );
    }
    public static String buildInputResetShellCmd() { return buildInputResetShellCmd(null); }
    public static String buildInputResetShellCmd(Context ctx) { return SensShProfiles.buildResetCommand(); }
}
