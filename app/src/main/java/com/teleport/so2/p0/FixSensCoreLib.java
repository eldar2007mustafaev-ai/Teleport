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

    public static Set<String> collectInstalledGamePackages(Context ctx) {
        Set<String> pkgs = new LinkedHashSet<>();
        try {
            String t = TeleportEngine.getBlurryTargetPackage();
            if (t != null && t.matches("[a-zA-Z0-9._]{3,120}")) pkgs.add(t);
        } catch (Throwable ignored) {}
        if (ctx == null) 
        try {
            if (ctx != null && ctx.getPackageManager() != null) {
                
        try {
            if (ctx != null && ctx.getPackageManager() != null) {
                String[] kws = new String[]{
                    "stand", "chillow", "so2", "axlebolt", "counter", "flame",
                    "standleo", "standknife", "standrise", "standprivate",
                    "pubg", "ig", "codm", "callofduty", "freefire", "bloodstrike",
                    "criticalops", "arenabreakout", "combatmaster", "blockstrike",
                    "forwardassault", "strikers", "shooter", "fps", "valorant"
                };
                for (android.content.pm.ApplicationInfo ai : ctx.getPackageManager().getInstalledApplications(0)) {
                    if (ai == null || ai.packageName == null) continue;
                    String pn = ai.packageName.toLowerCase(java.util.Locale.US);
                    if (pn.startsWith("com.android.") || pn.startsWith("com.google.") || pn.startsWith("com.teleport.")) continue;
                    for (String kw : kws) {
                        if (pn.contains(kw)) { pkgs.add(ai.packageName); break; }
                    }
                }
            }
        } catch (Throwable ignored) {}
        return pkgs;
        try {
            PackageManager pm = ctx.getPackageManager();
            if (pm == null) return pkgs;
            String self = ctx.getPackageName();
            List<ResolveInfo> list = pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
            if (list != null) for (ResolveInfo ri : list) {
                if (ri == null || ri.activityInfo == null || ri.activityInfo.applicationInfo == null) continue;
                ApplicationInfo ai = ri.activityInfo.applicationInfo;
                String p = ai.packageName;
                if (p == null || p.equals(self) || !p.matches("[a-zA-Z0-9._]{3,120}")) continue;
                boolean isGame = (ai.flags & ApplicationInfo.FLAG_IS_GAME) != 0 || (Build.VERSION.SDK_INT >= 26 && ai.category == ApplicationInfo.CATEGORY_GAME);
                if (!isGame && (ai.flags & ApplicationInfo.FLAG_SYSTEM) == 0) {
                    String lp = p.toLowerCase(Locale.US);
                    if (lp.contains("stand") || lp.contains("so2") || lp.contains("axlebolt") || lp.contains("chillow")
                            || lp.contains("customrise") || lp.contains("counterflame") || lp.contains("evolute")
                            || lp.contains("pubg") || lp.contains("codm") || lp.contains("callofduty") || lp.contains("activision")
                            || lp.contains("freefire") || lp.contains("garena") || lp.contains("bloodstrike") || lp.contains("critical")
                            || lp.contains("shooter") || lp.contains("warface") || lp.contains("breakout") || lp.contains("arena")
                            || lp.contains("deltaforce") || lp.contains("farlight") || lp.contains("private") || lp.contains("project")
                            || lp.contains("combat") || lp.contains("tactical") || lp.contains("blockstrike") || lp.contains("polywar")
                            || lp.contains("valorant") || lp.contains("fortnite") || lp.contains("apex") || lp.contains("fps")
                            || lp.contains("netease") || lp.contains("tencent") || lp.contains("mlbb") || lp.contains("brawl")) {
                        isGame = true;
                    }
                }
                if (isGame) { pkgs.add(p); if (pkgs.size() >= 128) break; }
            }
        } catch (Throwable ignored) {}
        return pkgs;
    }

    public static String buildRawToggleCmd(boolean enabled) {
        return enabled ? TouchInputMapper.buildApplyCommand(null, P_RAW_IOS, 120, 0, 0, 0, 200, 0, 0, 0, true, true)
                       : TouchInputMapper.buildResetCommand(null);
    }
    public static String buildInputShellCmd(int presetNum, int devHz) { return buildInputShellCmd(null, presetNum, devHz); }
    public static String buildInputShellCmd(Context ctx, int presetNum, int devHz) {
        return TouchInputMapper.buildApplyCommand(ctx, presetNum, devHz, customChunkPx, customPredictDeci, customPhaseLeadPct, customNzCenti, customDzCenti, customSettleMs, customFilterPct, customAntiResample, customOemTouch);
    }
    public static String buildInputResetShellCmd() { return buildInputResetShellCmd(null); }
    public static String buildInputResetShellCmd(Context ctx) { return TouchInputMapper.buildResetCommand(ctx); }
}
