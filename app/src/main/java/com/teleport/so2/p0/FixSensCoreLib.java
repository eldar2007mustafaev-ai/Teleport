package com.teleport.so2.p0;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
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

    private static final String PREF_CFG = "so2_tp_cfg_v10";
    private static final String KEY_DPI_MODIFIED = "tp_sens_dpi_modified_v400";

    private static volatile int customGainPct = 100;      // 70..130 -> real wm density scale (200 - gain)%
    private static volatile int customSettleMs = 5;       // 0..30   -> real long_press_timeout (100..400 ms)
    private static volatile int customFilterPct = 20;     // 0..90   -> real multi_press_timeout (35..125 ms)
    private static volatile boolean customAntiResample = true;
    private static volatile boolean customOemTouch = true;

    private FixSensCoreLib() {}

    public static void setCustomShellTuning(int predictDeci, int inertiaPct, int phaseLeadPct,
                                            int microBoostPct, int settleMs, int filterPct,
                                            int snapDeciDeg, int straightenPct) {
        customSettleMs = Math.max(0, Math.min(30, settleMs));
        customFilterPct = Math.max(0, Math.min(90, filterPct));
    }

    public static void setCustomChunkPx(int chunkPx) {}

    public static void setCustomSensTuning(int gainPct, int gainXPct, int gainYPct, int dzCenti, int nzCenti) {
        customGainPct = Math.max(70, Math.min(130, gainPct));
    }

    public static void setCustomRealFlags(boolean antiResample, boolean oemTouchBoost) {
        customAntiResample = antiResample;
        customOemTouch = oemTouchBoost;
    }

    public static int[] profileTuning(int presetNum) { return new int[] {100,100,100,0,0,0,0,0,0,0,0,0,0,0,0,0}; }
    public static float antiRecoilFactor(int presetNum) { return 0.0f; }

    private static void sp(StringBuilder sb, String k, String v) { sb.append("setprop ").append(k).append(' ').append(v).append(" 2>/dev/null; "); }
    private static void st(StringBuilder sb, String ns, String k, String v) { sb.append("settings put ").append(ns).append(' ').append(k).append(' ').append(v).append(" 2>/dev/null; "); }
    private static void del(StringBuilder sb, String ns, String... ks) { for (String k : ks) sb.append("settings delete ").append(ns).append(' ').append(k).append(" 2>/dev/null; "); }
    private static void dc(StringBuilder sb, String ns, String k, String v) { sb.append("cmd device_config put ").append(ns).append(' ').append(k).append(' ').append(v).append(" 2>/dev/null; "); }
    private static void dcDel(StringBuilder sb, String ns, String... ks) { for (String k : ks) sb.append("cmd device_config delete ").append(ns).append(' ').append(k).append(" 2>/dev/null; "); }

    public static Set<String> collectInstalledGamePackages(Context ctx) {
        Set<String> pkgs = new LinkedHashSet<>();
        try {
            String t = TeleportEngine.getBlurryTargetPackage();
            if (t != null && t.matches("[a-zA-Z0-9._]{3,120}")) pkgs.add(t);
        } catch (Throwable ignored) {}
        if (ctx == null) return pkgs;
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
                boolean isGame = (ai.flags & ApplicationInfo.FLAG_IS_GAME) != 0
                        || (Build.VERSION.SDK_INT >= 26 && ai.category == ApplicationInfo.CATEGORY_GAME);
                if (!isGame && (ai.flags & ApplicationInfo.FLAG_SYSTEM) == 0) {
                    String lp = p.toLowerCase(Locale.US);
                    if (lp.contains("stand") || lp.contains("so2") || lp.contains("axlebolt")
                            || lp.contains("chillow") || lp.contains("customrise") || lp.contains("counterflame")
                            || lp.contains("evolute") || lp.contains("pubg") || lp.contains("codm")
                            || lp.contains("callofduty") || lp.contains("activision") || lp.contains("freefire")
                            || lp.contains("garena") || lp.contains("bloodstrike") || lp.contains("critical")
                            || lp.contains("shooter") || lp.contains("warface") || lp.contains("breakout")
                            || lp.contains("arena") || lp.contains("deltaforce") || lp.contains("farlight")
                            || lp.contains("private") || lp.contains("project") || lp.contains("strikers")
                            || lp.contains("combat") || lp.contains("tactical") || lp.contains("blockstrike")
                            || lp.contains("polywar") || lp.contains("forward") || lp.contains("modern")
                            || lp.contains("valorant") || lp.contains("fortnite") || lp.contains("apex")
                            || lp.contains("specialforces") || lp.contains("pixelgun") || lp.contains("fps")
                            || lp.contains("netease") || lp.contains("tencent") || lp.contains("mlbb")
                            || lp.contains("wildrift") || lp.contains("brawl") || lp.contains("carx")) {
                        isGame = true;
                    }
                }
                if (isGame) { pkgs.add(p); if (pkgs.size() >= 128) break; }
            }
        } catch (Throwable ignored) {}
        return pkgs;
    }

    private static void appendGamesPerf(StringBuilder sb, Context ctx, boolean enable) {
        if (Build.VERSION.SDK_INT < 31) return;
        boolean gfxActive = false;
        try { gfxActive = (ctx != null && OemBlurryGraphicsLib.isBlurryGraphicsActive(ctx)); } catch (Throwable ignored) {}
        for (String pkg : collectInstalledGamePackages(ctx)) {
            if (enable) {
                sb.append("cmd game mode performance ").append(pkg).append(" 2>/dev/null; ");
                sb.append("am set-standby-bucket ").append(pkg).append(" active 2>/dev/null; ");
                if (!gfxActive) sb.append("cmd device_config delete game_overlay ").append(pkg).append(" 2>/dev/null; ");
            } else {
                sb.append("cmd game mode standard ").append(pkg).append(" 2>/dev/null; ");
                if (!gfxActive) sb.append("cmd device_config delete game_overlay ").append(pkg).append(" 2>/dev/null; ");
            }
        }
    }

    private static void appendDpiResetIfModified(StringBuilder sb, Context ctx) {
        if (ctx == null) return;
        try {
            SharedPreferences spf = ctx.getApplicationContext().getSharedPreferences(PREF_CFG, Context.MODE_PRIVATE);
            if (spf.getBoolean(KEY_DPI_MODIFIED, false)) {
                spf.edit().putBoolean(KEY_DPI_MODIFIED, false).apply();
                if (!OemBlurryGraphicsLib.isWmDownscaleActive(ctx)) {
                    sb.append("wm density reset 2>/dev/null; ");
                }
            }
        } catch (Throwable ignored) {}
    }

    public static String buildRawToggleCmd(boolean enabled) {
        StringBuilder sb = new StringBuilder(768);
        if (enabled) {
            sp(sb, "debug.inputconsumer.resample", "0");
            sp(sb, "debug.input.unbuffered_dispatch", "1");
            dc(sb, "input_native_constants", "enable_outbound_event_resampling", "false");
            dc(sb, "input_native_boot", "enable_motion_event_coalescing", "false");
            dc(sb, "input_native_boot", "resample_touch", "false");
            dc(sb, "input", "com.android.input.flags.enable_motion_predictor", "false");
            st(sb, "system", "increase_touch_sensitivity", "1");
            st(sb, "system", "touch_sensitivity", "1");
            st(sb, "secure", "tap_duration_enabled", "0");
            st(sb, "secure", "touch_blocking_enabled", "0");
            st(sb, "secure", "tap_duration_threshold", "0");
            st(sb, "secure", "touch_blocking_period", "0");
            st(sb, "secure", "touch_exploration_enabled", "0");
        } else {
            sp(sb, "debug.inputconsumer.resample", "''");
            sp(sb, "debug.input.unbuffered_dispatch", "''");
            dcDel(sb, "input_native_constants", "enable_outbound_event_resampling");
            dcDel(sb, "input_native_boot", "enable_motion_event_coalescing", "resample_touch");
            dcDel(sb, "input", "com.android.input.flags.enable_motion_predictor");
            del(sb, "secure", "tap_duration_enabled", "touch_blocking_enabled", "tap_duration_threshold", "touch_blocking_period");
        }
        return sb.toString();
    }

    public static String buildInputShellCmd(int presetNum, int devHz) { return buildInputShellCmd(null, presetNum, devHz); }

    public static String buildInputShellCmd(Context ctx, int presetNum, int devHz) {
        StringBuilder sb = new StringBuilder(3072);

        // 1. Реальный масштаб отклика через системный DPI (wm density)
        int effGain = Math.max(70, Math.min(130, customGainPct));
        int dpiPct = Math.max(70, Math.min(130, 200 - effGain));
        boolean wmDown = false;
        try { wmDown = (ctx != null && OemBlurryGraphicsLib.isWmDownscaleActive(ctx)); } catch (Throwable ignored) {}
        if (!wmDown) {
            if (dpiPct != 100) {
                sb.append("PHYS_DPI=$(wm density 2>/dev/null | grep 'Physical density:' | sed 's/[^0-9]//g'); ");
                sb.append("if [ -n \"$PHYS_DPI\" ] && [ \"$PHYS_DPI\" -gt 160 ]; then ");
                sb.append("NEW_DPI=$(( PHYS_DPI * ").append(dpiPct).append(" / 100 )); ");
                sb.append("[ \"$NEW_DPI\" -lt 260 ] && NEW_DPI=260; [ \"$NEW_DPI\" -gt 720 ] && NEW_DPI=720; ");
                sb.append("wm density \"$NEW_DPI\" 2>/dev/null; fi; ");
                if (ctx != null) {
                    try { ctx.getApplicationContext().getSharedPreferences(PREF_CFG, Context.MODE_PRIVATE).edit().putBoolean(KEY_DPI_MODIFIED, true).apply(); } catch (Throwable ignored) {}
                }
            } else {
                appendDpiResetIfModified(sb, ctx);
            }
        }

        // 2. Реальные системные таймауты AOSP (Settings.Secure)
        int longPressMs = Math.max(100, Math.min(400, 100 + customSettleMs * 10));
        int multiPressMs = Math.max(35, Math.min(150, 35 + customFilterPct));
        st(sb, "secure", "long_press_timeout", String.valueOf(longPressMs));
        st(sb, "secure", "multi_press_timeout", String.valueOf(multiPressMs));

        // 3. Реальный анти-ресэмплинг InputConsumer + небуферизованный ввод
        if (customAntiResample) {
            sp(sb, "debug.inputconsumer.resample", "0");
            sp(sb, "debug.input.unbuffered_dispatch", "1");
            dc(sb, "input_native_constants", "enable_outbound_event_resampling", "false");
            dc(sb, "input_native_boot", "enable_motion_event_coalescing", "false");
            dc(sb, "input_native_boot", "resample_touch", "false");
            dc(sb, "input", "com.android.input.flags.enable_motion_predictor", "false");
        } else {
            sp(sb, "debug.inputconsumer.resample", "''");
            sp(sb, "debug.input.unbuffered_dispatch", "''");
            dcDel(sb, "input_native_constants", "enable_outbound_event_resampling");
            dcDel(sb, "input_native_boot", "enable_motion_event_coalescing", "resample_touch");
            dcDel(sb, "input", "com.android.input.flags.enable_motion_predictor");
        }

        // 4. Реальные системные и OEM настройки отклика экрана
        if (customOemTouch) {
            st(sb, "system", "increase_touch_sensitivity", "1");
            st(sb, "system", "touch_sensitivity", "1");
            st(sb, "secure", "tap_duration_enabled", "0");
            st(sb, "secure", "touch_blocking_enabled", "0");
            st(sb, "secure", "tap_duration_threshold", "0");
            st(sb, "secure", "touch_blocking_period", "0");
            st(sb, "secure", "touch_exploration_enabled", "0");
            if (OemRefreshUnlockLib.isSamsungFamily()) {
                st(sb, "system", "sem_enhanced_cpu_responsiveness", "1");
                st(sb, "secure", "game_auto_temperature_control", "0");
            }
        } else {
            st(sb, "system", "increase_touch_sensitivity", "0");
            del(sb, "secure", "tap_duration_enabled", "touch_blocking_enabled", "tap_duration_threshold", "touch_blocking_period");
        }

        // 5. Реальный игровой режим Android 12+, минимальная задержка кадра SF и безопасный анти-LTPO (>= 90 Гц)
        sp(sb, "debug.sf.latch_unsignaled", "1");
        sp(sb, "debug.sf.disable_backpressure", "1");
        sp(sb, "debug.sf.enable_gl_backpressure", "0");
        sb.append("cmd power set-fixed-performance-mode-enabled true 2>/dev/null; ");
        st(sb, "global", "low_power", "0");
        st(sb, "global", "disable_window_blurs", "1");
        st(sb, "global", "adaptive_battery_management_enabled", "0");
        st(sb, "global", "wifi_scan_always_enabled", "0");
        st(sb, "global", "ble_scan_always_enabled", "0");
        if (devHz >= 90 && devHz <= 240) {
            String dh = String.valueOf(devHz);
            st(sb, "system", "peak_refresh_rate", dh + ".0");
            st(sb, "system", "min_refresh_rate", dh + ".0");
        }
        appendGamesPerf(sb, ctx, true);
        return sb.toString();
    }

    public static String buildInputResetShellCmd() { return buildInputResetShellCmd(null); }

    public static String buildInputResetShellCmd(Context ctx) {
        StringBuilder sb = new StringBuilder(1536);
        appendDpiResetIfModified(sb, ctx);
        sb.append(buildRawToggleCmd(false));
        del(sb, "secure", "long_press_timeout", "multi_press_timeout");
        del(sb, "system", "increase_touch_sensitivity", "touch_sensitivity", "min_refresh_rate");
        st(sb, "system", "sem_enhanced_cpu_responsiveness", "0");
        sp(sb, "debug.sf.latch_unsignaled", "0");
        sp(sb, "debug.sf.disable_backpressure", "0");
        sp(sb, "debug.sf.enable_gl_backpressure", "1");
        sb.append("cmd power set-fixed-performance-mode-enabled false 2>/dev/null; ");
        st(sb, "global", "disable_window_blurs", "0");
        st(sb, "global", "adaptive_battery_management_enabled", "1");
        st(sb, "global", "wifi_scan_always_enabled", "1");
        st(sb, "global", "ble_scan_always_enabled", "1");
        appendGamesPerf(sb, ctx, false);
        return sb.toString();
    }
}
