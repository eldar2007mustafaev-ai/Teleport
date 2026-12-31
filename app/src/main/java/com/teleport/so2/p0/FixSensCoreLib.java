package com.teleport.so2.p0;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class FixSensCoreLib {
    public static final int P_RAZOR = 1, P_IOS = 3, P_ROG = 4, P_ULTRA = 5, P_CUSTOM = 6;
    private static volatile int customChunkPx = 0, customSettleMs = 0, customFilterPct = 0;
    private static volatile int customGainPct = 100, customPredictDeci = 0, customDzCenti = 0, customNzCenti = 0;

    private static final String[] ZERO_PROPS = {
        "debug.input.smoothing", "debug.input.kalman_filter", "debug.input.kalman.enabled",
        "debug.touch.smoothing", "debug.touch.kalman_filter", "debug.pointer.smoothing",
        "debug.pointer.kalman_filter", "debug.motion_event.smoothing", "debug.oplus.touch.smooth_level",
        "debug.oplus.touch.kalman_filter", "debug.oplus.touch.edge_filter", "debug.oplus.touch.anti_mistouch_filter",
        "debug.oplus.touch.jitter_filter", "debug.oplus.touch.jump_filter", "debug.oplus.touch.bad_filter",
        "debug.oplus.touch.averaging_filter", "debug.oplus.touch.prediction", "debug.oplus.touch.resample",
        "debug.vendor.touch.kalman_filter", "debug.vendor.touch.smoothing", "debug.vendor.touch.filter",
        "debug.vendor.touch.prediction", "debug.vendor.touch.resample", "debug.input.resample",
        "debug.inputconsumer.resample", "debug.input.resampling.enabled", "debug.input.resampling.latency_ns",
        "debug.input.resampling.min_delay_ns", "debug.input.resampling.max_predict_ns",
        "debug.input.coalesce_motion_events", "debug.input.log_resample_events"
    };
    private static final String[] FLAGS_FALSE = {
        "enable_outbound_event_verification", "enable_inbound_event_verification",
        "enable_input_filter_rust_impl", "enable_new_touch_classifier", "enable_input_event_tracing"
    };
    private static final String[] FLAGS_PRED = {
        "enable_motion_predictor", "enable_prediction_pruning_via_jerk_thresholding"
    };
    private static final String[] FLAGS_TRUE = {
        "disable_reject_palm_on_edge", "enable_input_policy_profile", "enable_multi_device_same_window_stream",
        "enable_per_window_input_rotation", "rate_limit_user_activity_poke_in_dispatcher", "remove_pointer_event_tracking_in_wm"
    };

    private FixSensCoreLib() {}

    public static void setCustomShellTuning(int predictDeci, int inertiaPct, int phaseLeadPct,
                                            int microBoostPct, int settleMs, int filterPct,
                                            int snapDeciDeg, int straightenPct) {
        customSettleMs = Math.max(0, Math.min(35, settleMs));
        customFilterPct = Math.max(0, Math.min(90, filterPct));
        customPredictDeci = Math.max(0, Math.min(50, predictDeci));
    }

    public static void setCustomChunkPx(int chunkPx) { customChunkPx = Math.max(0, Math.min(60, chunkPx)); }

    public static void setCustomSensTuning(int gainPct, int gainXPct, int gainYPct, int dzCenti, int nzCenti) {
        customGainPct = Math.max(50, Math.min(250, gainPct));
        customDzCenti = Math.max(0, Math.min(400, dzCenti));
        customNzCenti = Math.max(0, Math.min(800, nzCenti));
    }

    public static int[] profileTuning(int presetNum) { return new int[] {100,100,100,0,0,0,0,0,0,0,0,0,0,0,0,0}; }
    public static float antiRecoilFactor(int presetNum) { return 0.0f; }

    private static void sp(StringBuilder sb, String k, String v) { sb.append("setprop ").append(k).append(' ').append(v).append(" 2>/dev/null; "); }
    private static void st(StringBuilder sb, String ns, String k, String v) { sb.append("settings put ").append(ns).append(' ').append(k).append(' ').append(v).append(" 2>/dev/null; "); }
    private static void del(StringBuilder sb, String ns, String... ks) { for (String k : ks) sb.append("settings delete ").append(ns).append(' ').append(k).append(" 2>/dev/null; "); }
    private static void dc(StringBuilder sb, String ns, String k, String v) { sb.append("cmd device_config put ").append(ns).append(' ').append(k).append(' ').append(v).append(" 2>/dev/null; "); }
    private static void dcDel(StringBuilder sb, String ns, String... ks) { for (String k : ks) sb.append("cmd device_config delete ").append(ns).append(' ').append(k).append(" 2>/dev/null; "); }

    private static Set<String> collectInstalledGamePackages(Context ctx) {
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
            Intent it = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> list = pm.queryIntentActivities(it, 0);
            if (list != null) for (ResolveInfo ri : list) {
                if (ri == null || ri.activityInfo == null || ri.activityInfo.applicationInfo == null) continue;
                ApplicationInfo ai = ri.activityInfo.applicationInfo;
                String p = ai.packageName;
                if (p == null || p.equals(self) || !p.matches("[a-zA-Z0-9._]{3,120}")) continue;
                boolean isGame = (ai.flags & ApplicationInfo.FLAG_IS_GAME) != 0 || (Build.VERSION.SDK_INT >= 26 && ai.category == ApplicationInfo.CATEGORY_GAME);
                if (isGame) { pkgs.add(p); if (pkgs.size() >= 48) break; }
            }
        } catch (Throwable ignored) {}
        return pkgs;
    }

    private static void appendGamesPerf(StringBuilder sb, Context ctx, boolean enable) {
        if (Build.VERSION.SDK_INT < 31) return;
        for (String pkg : collectInstalledGamePackages(ctx)) {
            if (enable) {
                sb.append("cmd game mode performance ").append(pkg).append(" 2>/dev/null; ");
                sb.append("am set-standby-bucket ").append(pkg).append(" active 2>/dev/null; ");
            } else {
                sb.append("cmd game mode standard ").append(pkg).append(" 2>/dev/null; ");
            }
        }
    }

    private static int pointerSpeedForGain(int g) {
        if (g <= 100) return 0; if (g <= 110) return 2; if (g <= 125) return 3;
        if (g <= 140) return 4; if (g <= 160) return 5; if (g <= 190) return 6; return 7;
    }

    private static void appendClearInput(StringBuilder sb) {
        for (String k : ZERO_PROPS) sp(sb, k, "''");
        sp(sb, "debug.input.disable_smoothing", "''");
        sp(sb, "debug.input.unbuffered_dispatch", "''");
        sp(sb, "debug.velocitytracker.strategy", "''");
        sp(sb, "debug.velocitytracker.alt.strategy", "''");
        sb.append("cmd device_config set_sync_disabled_for_tests none 2>/dev/null; ");
        dcDel(sb, "input_native_boot", "velocitytracker_strategy", "velocitytracker_alt_strategy",
                "resample_touch", "enable_motion_event_coalescing", "deep_press_enabled");
        dcDel(sb, "input_native_constants", "enable_outbound_event_resampling");
        for (String f : FLAGS_FALSE) dcDel(sb, "input", "com.android.input.flags." + f);
        for (String f : FLAGS_PRED) dcDel(sb, "input", "com.android.input.flags." + f);
        for (String f : FLAGS_TRUE) dcDel(sb, "input", "com.android.input.flags." + f);
    }

    private static void appendClearOem(StringBuilder sb) {
        del(sb, "global", "game_driver_mode", "oplus_customize_touch_report_rate", "oplus_customize_touch_response_speed", "gb_boosting");
        del(sb, "system", "game_touch_mode", "game_speed_up_switch", "auto_adjust_touch", "touch_panel_report_rate",
                "touch_report_rate", "touch_sampling_rate", "input_dispatcher_max_events_per_sec",
                "oplus_customize_touch_sampling_rate", "oplus_customize_touch_response_speed", "touch_response_speed",
                "game_touch_response", "miui_opt_touch", "touch_edge_filter", "touch_response_level",
                "touch_sensitivity_level", "touch_sensitive_level", "touch_follow_level", "touch_sensitivity_mode",
                "vivo_touch_sampling_rate", "game_touch_rate", "tran_touch_sampling_rate", "game_turbo_mode",
                "hw_touch_sampling_rate", "surface_palm_touch", "surface_palm_swipe", "motion_engine_enabled");
        del(sb, "secure", "game_touch_mode", "touch_sampling_rate", "oplus_touch_sampling_rate", "miui_touch_sampling_rate",
                "touch_edge_filter", "touch_sensitive_level", "touch_follow_level", "touch_resistance_area",
                "touch_sensitivity_mode", "game_touch_sensitivity", "tap_duration_enabled", "touch_blocking_enabled",
                "tap_duration_threshold", "touch_blocking_period");
        st(sb, "system", "sem_enhanced_cpu_responsiveness", "0");
        st(sb, "global", "sem_enhanced_cpu_responsiveness", "0");
    }

    private static void appendClearPerf(StringBuilder sb) {
        sp(sb, "debug.sf.latch_unsignaled", "0");
        sp(sb, "debug.sf.auto_latch_unsignaled", "''");
        sp(sb, "debug.sf.disable_backpressure", "0");
        sp(sb, "debug.sf.enable_gl_backpressure", "1");
        sp(sb, "debug.sf.predict_hwc_composition_strategy", "1");
        sp(sb, "debug.sf.enable_transaction_tracing", "''");
        sp(sb, "debug.sf.frame_rate_multiple_threshold", "''");
        sb.append("cmd power set-fixed-performance-mode-enabled false 2>/dev/null; ");
        st(sb, "global", "adaptive_battery_management_enabled", "1");
        st(sb, "global", "wifi_scan_always_enabled", "1");
        st(sb, "global", "ble_scan_always_enabled", "1");
        del(sb, "secure", "refresh_rate_mode", "user_refresh_rate");
        del(sb, "system", "min_refresh_rate", "peak_refresh_rate", "user_refresh_rate");
    }

    public static String buildRawToggleCmd(boolean enabled) {
        StringBuilder sb = new StringBuilder(1024);
        if (enabled) {
            st(sb, "system", "pointer_speed", "0"); st(sb, "system", "touch_sensitivity", "1");
            st(sb, "system", "touch_prediction_enabled", "0"); st(sb, "system", "touch_response_delay", "0");
            st(sb, "system", "motion_engine_enabled", "0"); st(sb, "secure", "tap_duration_enabled", "0");
            st(sb, "secure", "touch_blocking_enabled", "0");
            dc(sb, "input_native_boot", "enable_motion_event_coalescing", "false");
            dc(sb, "input_native_boot", "resample_touch", "false");
            dc(sb, "input_native_constants", "enable_outbound_event_resampling", "false");
            dc(sb, "input", "com.android.input.flags.enable_motion_predictor", "false");
            sp(sb, "debug.inputconsumer.resample", "0"); sp(sb, "debug.input.unbuffered_dispatch", "1");
            return sb.toString();
        }
        appendClearInput(sb);
        st(sb, "system", "pointer_speed", "0");
        del(sb, "system", "touch_prediction_enabled", "touch_response_delay", "motion_engine_enabled");
        return sb.toString();
    }

    public static String buildInputShellCmd(int presetNum, int devHz) { return buildInputShellCmd(null, presetNum, devHz); }

    public static String buildInputShellCmd(Context ctx, int presetNum, int devHz) {
        int longPressMs = 115, multiPressMs = 40, reportHz = 360, oemLevel = 5, pointerSpeed = 0, minorInt = 0;
        boolean hardPerf = true, useMapper = true, pred = false;
        String vt1 = "impulse", vt2 = "int1";
        switch (presetNum) {
            case P_ULTRA: longPressMs = 100; multiPressMs = 35; reportHz = 480; vt1 = "int1"; vt2 = "legacy"; break;
            case P_RAZOR: longPressMs = 115; multiPressMs = 40; reportHz = 360; vt1 = "impulse"; vt2 = "int1"; break;
            case P_ROG: longPressMs = 160; multiPressMs = 60; reportHz = 240; oemLevel = 3; hardPerf = false; minorInt = 1; vt1 = "impulse"; vt2 = "legacy"; break;
            case P_IOS: longPressMs = 210; multiPressMs = 90; reportHz = 0; oemLevel = 0; hardPerf = false; useMapper = false; minorInt = 1; vt1 = null; vt2 = null; break;
            default:
                longPressMs = Math.max(80, Math.min(260, 110 + customSettleMs * 2));
                multiPressMs = Math.max(30, Math.min(120, 40 + customFilterPct / 2));
                reportHz = (customChunkPx >= 25) ? 480 : 360;
                hardPerf = (customSettleMs <= 15);
                minorInt = (customFilterPct >= 40) ? 2 : 0;
                if (customChunkPx >= 15) { vt1 = "int1"; vt2 = "legacy"; }
                break;
        }
        if (presetNum != P_IOS) {
            pointerSpeed = pointerSpeedForGain(customGainPct);
            if (presetNum != P_CUSTOM) {
                if (customSettleMs > 0) longPressMs = Math.max(80, Math.min(260, longPressMs + customSettleMs * 2));
                if (customFilterPct > 0) multiPressMs = Math.max(30, Math.min(140, multiPressMs + customFilterPct / 2));
            }
            if (customPredictDeci > 0) pred = true;
            if (customChunkPx >= 15) { vt1 = "int1"; vt2 = "legacy"; }
            if (customGainPct >= 140) { minorInt = 0; reportHz = Math.max(reportHz, 480); oemLevel = 5; hardPerf = true; }
            else if (customGainPct >= 115) { minorInt = Math.min(minorInt, 1); reportHz = Math.max(reportHz, 360); oemLevel = Math.max(oemLevel, 4); hardPerf = true; }
        }

        StringBuilder sb = new StringBuilder(6144);
        st(sb, "system", "pointer_speed", String.valueOf(pointerSpeed));
        st(sb, "system", "touch_sensitivity", "1"); st(sb, "system", "high_touch_sensitivity", "1");
        st(sb, "system", "increase_touch_sensitivity", "1"); st(sb, "system", "touch_prediction_enabled", pred ? "1" : "0");
        st(sb, "system", "touch_response_delay", "0"); st(sb, "system", "touch_minor_interval", String.valueOf(minorInt));
        st(sb, "system", "motion_engine_enabled", "0"); st(sb, "system", "pointer_location", "0");
        st(sb, "secure", "touch_exploration_enabled", "0");
        del(sb, "system", "touch_slop", "touch_and_hold_delay"); del(sb, "secure", "touch_and_hold_delay");
        st(sb, "secure", "tap_duration_enabled", "0"); st(sb, "secure", "touch_blocking_enabled", "0");
        st(sb, "secure", "tap_duration_threshold", "0"); st(sb, "secure", "touch_blocking_period", "0");
        st(sb, "secure", "long_press_timeout", String.valueOf(longPressMs));
        st(sb, "secure", "multi_press_timeout", String.valueOf(multiPressMs));

        if (useMapper) {
            sp(sb, "debug.input.disable_smoothing", "1");
            for (String k : ZERO_PROPS) sp(sb, k, "0");
            sp(sb, "debug.input.unbuffered_dispatch", "1");
            if (pred) {
                sp(sb, "debug.oplus.touch.prediction", "1"); sp(sb, "debug.input.resample", "1");
                sp(sb, "debug.inputconsumer.resample", "1"); sp(sb, "debug.input.resampling.enabled", "1");
                sp(sb, "debug.input.resampling.max_predict_ns", "1500000");
            }
            sb.append("cmd device_config set_sync_disabled_for_tests until_reboot 2>/dev/null; ");
            dc(sb, "input_native_boot", "enable_motion_event_coalescing", "false");
            dc(sb, "input_native_boot", "resample_touch", pred ? "true" : "false");
            dc(sb, "input_native_boot", "deep_press_enabled", "false");
            dc(sb, "input_native_constants", "enable_outbound_event_resampling", pred ? "true" : "false");
            for (String f : FLAGS_FALSE) dc(sb, "input", "com.android.input.flags." + f, "false");
            for (String f : FLAGS_PRED) dc(sb, "input", "com.android.input.flags." + f, pred ? "true" : "false");
            for (String f : FLAGS_TRUE) dc(sb, "input", "com.android.input.flags." + f, "true");
            if (vt1 != null && vt2 != null) {
                dc(sb, "input_native_boot", "velocitytracker_strategy", vt1);
                dc(sb, "input_native_boot", "velocitytracker_alt_strategy", vt2);
                sp(sb, "debug.velocitytracker.strategy", vt1); sp(sb, "debug.velocitytracker.alt.strategy", vt2);
            } else {
                dcDel(sb, "input_native_boot", "velocitytracker_strategy", "velocitytracker_alt_strategy");
                sp(sb, "debug.velocitytracker.strategy", "''"); sp(sb, "debug.velocitytracker.alt.strategy", "''");
            }
        } else {
            appendClearInput(sb);
        }

        if (oemLevel > 0) {
            String lvl = String.valueOf(oemLevel), hzS = String.valueOf(reportHz);
            st(sb, "system", "game_touch_mode", "2"); st(sb, "secure", "game_touch_mode", "2");
            st(sb, "global", "game_driver_mode", "1"); st(sb, "system", "game_speed_up_switch", "1");
            st(sb, "system", "auto_adjust_touch", "0"); st(sb, "system", "surface_palm_touch", "0");
            st(sb, "system", "surface_palm_swipe", "0"); st(sb, "system", "sem_enhanced_cpu_responsiveness", "1");
            st(sb, "global", "sem_enhanced_cpu_responsiveness", "1");
            st(sb, "secure", "touch_sensitive_level", lvl); st(sb, "secure", "touch_follow_level", lvl);
            st(sb, "system", "touch_sensitive_level", lvl); st(sb, "system", "touch_follow_level", lvl);
            st(sb, "secure", "touch_resistance_area", "0"); st(sb, "global", "gb_boosting", "1");
            st(sb, "secure", "game_touch_sensitivity", "100");
            if (reportHz > 0) {
                st(sb, "system", "input_dispatcher_max_events_per_sec", hzS);
                st(sb, "system", "touch_sampling_rate", hzS); st(sb, "secure", "touch_sampling_rate", hzS);
                st(sb, "system", "touch_panel_report_rate", hzS); st(sb, "system", "touch_report_rate", hzS);
            }
            if (OemRefreshUnlockLib.isXiaomiFamily()) {
                st(sb, "system", "touch_edge_filter", "0"); st(sb, "secure", "touch_edge_filter", "0");
                st(sb, "system", "miui_opt_touch", "1"); st(sb, "system", "touch_response_level", lvl);
                st(sb, "system", "touch_sensitivity_level", lvl); sp(sb, "sys.tp.grip_enable", "0");
                if (reportHz > 0) { st(sb, "secure", "miui_touch_sampling_rate", hzS); sp(sb, "persist.vendor.touch.rate", hzS); }
            } else if (OemRefreshUnlockLib.isSamsungFamily()) {
                st(sb, "system", "touch_sensitivity_mode", "1"); st(sb, "secure", "touch_sensitivity_mode", "1");
                if (reportHz > 0) sp(sb, "persist.sys.tsp.rate", hzS);
            } else if (OemRefreshUnlockLib.isOplusFamily()) {
                st(sb, "system", "oplus_customize_touch_response_speed", "2"); st(sb, "global", "oplus_customize_touch_response_speed", "2");
                if (reportHz > 0) {
                    st(sb, "global", "oplus_customize_touch_report_rate", hzS); st(sb, "system", "oplus_customize_touch_sampling_rate", hzS);
                    st(sb, "secure", "oplus_touch_sampling_rate", hzS); st(sb, "system", "touch_response_speed", hzS);
                    st(sb, "system", "game_touch_response", hzS); sp(sb, "persist.oplus.tp.rate", hzS);
                }
            } else if (OemRefreshUnlockLib.isVivoFamily() && reportHz > 0) {
                st(sb, "system", "vivo_touch_sampling_rate", hzS); st(sb, "system", "game_touch_rate", hzS); sp(sb, "persist.vivo.tp.rate", hzS);
            } else if (OemRefreshUnlockLib.isTranssionFamily()) {
                st(sb, "system", "game_turbo_mode", "1");
                if (reportHz > 0) { st(sb, "system", "tran_touch_sampling_rate", hzS); sp(sb, "persist.vendor.tp.rate", hzS); }
            } else if (OemRefreshUnlockLib.isHonorHuaweiFamily() && reportHz > 0) {
                st(sb, "system", "hw_touch_sampling_rate", hzS); sp(sb, "persist.vendor.touch.sampling_rate", hzS);
            }
        } else {
            appendClearOem(sb);
        }

        if (hardPerf) {
            sp(sb, "debug.sf.latch_unsignaled", "1"); sp(sb, "debug.sf.auto_latch_unsignaled", "true");
            sp(sb, "debug.sf.disable_backpressure", "1"); sp(sb, "debug.sf.enable_gl_backpressure", "0");
            sp(sb, "debug.sf.predict_hwc_composition_strategy", "0");
            sp(sb, "debug.sf.enable_transaction_tracing", "false"); sp(sb, "debug.sf.frame_rate_multiple_threshold", "0");
            sb.append("cmd power set-fixed-performance-mode-enabled true 2>/dev/null; ");
            st(sb, "global", "low_power", "0"); st(sb, "global", "disable_window_blurs", "1");
            st(sb, "global", "adaptive_battery_management_enabled", "0");
            st(sb, "global", "wifi_scan_always_enabled", "0"); st(sb, "global", "ble_scan_always_enabled", "0");
            if (devHz >= 90 && devHz <= 240) {
                String dh = String.valueOf(devHz);
                st(sb, "secure", "refresh_rate_mode", OemRefreshUnlockLib.isSamsungFamily() ? "1" : "2");
                st(sb, "system", "peak_refresh_rate", dh + ".0"); st(sb, "system", "min_refresh_rate", dh + ".0");
                st(sb, "system", "user_refresh_rate", dh); st(sb, "secure", "user_refresh_rate", dh);
            }
            appendGamesPerf(sb, ctx, true);
        } else {
            appendClearPerf(sb);
            appendGamesPerf(sb, ctx, false);
        }
        return sb.toString();
    }

    public static String buildInputResetShellCmd() { return buildInputResetShellCmd(null); }

    public static String buildInputResetShellCmd(Context ctx) {
        StringBuilder sb = new StringBuilder(3072);
        appendClearInput(sb); appendClearOem(sb); appendClearPerf(sb); appendGamesPerf(sb, ctx, false);
        del(sb, "secure", "long_press_timeout", "multi_press_timeout");
        del(sb, "system", "touch_response_delay", "touch_minor_interval", "touch_prediction_enabled",
                "high_touch_sensitivity", "increase_touch_sensitivity");
        st(sb, "system", "pointer_speed", "0"); st(sb, "system", "touch_sensitivity", "0");
        return sb.toString();
    }
}
