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
    public static final int P_RAZOR = 1, P_IOS = 3, P_ROG = 4, P_ULTRA = 5, P_CUSTOM = 6, P_DERGANNIY = 7, P_SPRAY = 8, P_RAW_IOS = 9;
    private static final String PREF_DERGANNIY = "so2_tp_cfg_v10";
    private static final String KEY_DERGANNIY_DPI = "derganniy_dpi_active";
    private static volatile int customChunkPx = 0, customSettleMs = 0, customFilterPct = 0;
    private static volatile int customGainPct = 100, customPredictDeci = 0, customPhaseLeadPct = 0;
    private static volatile int customDzCenti = 0, customNzCenti = 0;

    private static final String[] ZERO_PROPS = {
        "debug.input.smoothing", "debug.input.smoothing.enabled", "debug.input.kalman_filter",
        "debug.input.kalman.enabled", "debug.input.one_euro_filter", "debug.input.one_euro_filter.enabled",
        "debug.input.jumpy_filter", "debug.input.bad_touch_filter", "debug.input.averaging_filter",
        "debug.touch.smoothing", "debug.touch.kalman_filter", "debug.touch.one_euro_filter",
        "debug.touch.jumpy_filter", "debug.touch.bad_touch_filter", "debug.touch.averaging_filter",
        "debug.pointer.smoothing", "debug.pointer.kalman_filter", "debug.motion_event.smoothing",
        "debug.oplus.touch.smooth_level", "debug.oplus.touch.kalman_filter", "debug.oplus.touch.edge_filter",
        "debug.oplus.touch.anti_mistouch_filter", "debug.oplus.touch.jitter_filter", "debug.oplus.touch.jump_filter",
        "debug.oplus.touch.bad_filter", "debug.oplus.touch.averaging_filter", "debug.oplus.touch.prediction",
        "debug.oplus.touch.resample", "debug.oplus.touch.filter", "debug.vendor.touch.kalman_filter",
        "debug.vendor.touch.smoothing", "debug.vendor.touch.filter", "debug.vendor.touch.prediction",
        "debug.vendor.touch.resample", "debug.vendor.qti.inputopts.kalman", "debug.vendor.qti.inputopts.smoothing",
        "debug.vendor.qti.inputopts.filter", "debug.vendor.samsung.touch.filter", "debug.vendor.samsung.touch.smoothing",
        "debug.vendor.samsung.touch.kalman", "debug.input.resample", "debug.inputconsumer.resample",
        "debug.input.resampling.enabled", "debug.input.resampling.latency_ns", "debug.input.resample_latency_ns",
        "debug.input.resampling.min_delay_ns", "debug.input.resampling.max_predict_ns",
        "debug.input.coalesce_motion_events", "debug.input.events.latency_tracking", "debug.input.log_resample_events"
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
        customPhaseLeadPct = Math.max(0, Math.min(400, phaseLeadPct));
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
                    String lp = p.toLowerCase(java.util.Locale.US);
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

    private static void appendGamesPerf(StringBuilder sb, Context ctx, boolean enable, int devHz) {
        if (Build.VERSION.SDK_INT < 31) return;
        boolean gfxActive = false;
        try { gfxActive = (ctx != null && OemBlurryGraphicsLib.isBlurryGraphicsActive(ctx)); } catch (Throwable ignored) {}
        for (String pkg : collectInstalledGamePackages(ctx)) {
            if (enable) {
                sb.append("cmd game mode performance ").append(pkg).append(" 2>/dev/null; ");
                sb.append("am set-standby-bucket ").append(pkg).append(" active 2>/dev/null; ");
                if (!gfxActive) {
                    sb.append("cmd device_config delete game_overlay ").append(pkg).append(" 2>/dev/null; ");
                }
            } else {
                sb.append("cmd game mode standard ").append(pkg).append(" 2>/dev/null; ");
                if (!gfxActive) {
                    sb.append("cmd device_config delete game_overlay ").append(pkg).append(" 2>/dev/null; ");
                }
            }
        }
    }

    private static int pointerSpeedForGain(int g) {
        if (g <= 100) return 0; if (g <= 115) return 2; if (g <= 130) return 3;
        if (g <= 150) return 4; if (g <= 175) return 5; if (g <= 210) return 6; return 7;
    }

    private static void appendClearInput(StringBuilder sb) {
        for (String k : ZERO_PROPS) sp(sb, k, "''");
        for (String k : new String[]{"debug.touch.lock", "debug.input.disable_smoothing", "debug.input.unbuffered_dispatch",
                "debug.velocitytracker.strategy", "debug.velocitytracker.alt.strategy", "debug.velocitytracker.impulse.initial_velocity",
                "debug.input.motion_predictor.enabled", "debug.touch.size.calibration", "debug.touch.pressure.calibration",
                "debug.touch.orientation.calibration", "debug.touch.amplitude", "debug.input.touch.amplitude",
                "debug.touch.raw_mode", "debug.input.raw_mode", "debug.vendor.qti.inputopts.enable",
                "debug.vendor.qti.inputopts.movetouchslop", "debug.vendor.qti.inputopts.touchslop", "debug.oplus.touch.game_mode",
                "debug.oplus.touch.report_rate", "debug.oplus.touch.amplitude"}) sp(sb, k, "''");
        sb.append("cmd device_config set_sync_disabled_for_tests none 2>/dev/null; ");
        dcDel(sb, "input_native_boot", "velocitytracker_strategy", "velocitytracker_alt_strategy", "resample_touch", "enable_motion_event_coalescing", "deep_press_enabled");
        dcDel(sb, "input_native_constants", "enable_outbound_event_resampling");
        for (String f : FLAGS_FALSE) dcDel(sb, "input", "com.android.input.flags." + f);
        for (String f : FLAGS_PRED) dcDel(sb, "input", "com.android.input.flags." + f);
        for (String f : FLAGS_TRUE) dcDel(sb, "input", "com.android.input.flags." + f);
    }

    private static void appendClearOem(StringBuilder sb) {
        del(sb, "global", "game_driver_mode", "oplus_customize_touch_report_rate", "oplus_customize_touch_response_speed", "gb_boosting", "input_dispatch_timeout", "touch_slop");
        del(sb, "system", "game_touch_mode", "game_speed_up_switch", "auto_adjust_touch", "touch_panel_report_rate", "touch_report_rate",
                "touch_sampling_rate", "input_dispatcher_max_events_per_sec", "oplus_customize_touch_sampling_rate", "oplus_customize_touch_response_speed",
                "touch_response_speed", "game_touch_response", "miui_opt_touch", "touch_edge_filter", "touch_response_level", "touch_sensitivity_level",
                "touch_sensitive_level", "touch_follow_level", "touch_sensitivity_mode", "vivo_touch_sampling_rate", "game_touch_rate",
                "tran_touch_sampling_rate", "game_turbo_mode", "hw_touch_sampling_rate", "surface_palm_touch", "surface_palm_swipe",
                "motion_engine_enabled", "input_dispatch_timeout", "touch_slop");
        del(sb, "secure", "game_touch_mode", "touch_sampling_rate", "oplus_touch_sampling_rate", "miui_touch_sampling_rate", "touch_edge_filter",
                "touch_sensitive_level", "touch_follow_level", "touch_resistance_area", "touch_sensitivity_mode", "game_touch_sensitivity",
                "tap_duration_enabled", "touch_blocking_enabled", "tap_duration_threshold", "touch_blocking_period", "input_dispatch_timeout", "touch_slop");
        st(sb, "system", "sem_enhanced_cpu_responsiveness", "0"); st(sb, "global", "sem_enhanced_cpu_responsiveness", "0");
    }

    private static void appendClearPerf(StringBuilder sb) {
        sp(sb, "debug.sf.latch_unsignaled", "0"); sp(sb, "debug.sf.auto_latch_unsignaled", "''");
        sp(sb, "debug.sf.disable_backpressure", "0"); sp(sb, "debug.sf.enable_gl_backpressure", "1");
        sp(sb, "debug.sf.predict_hwc_composition_strategy", "1"); sp(sb, "debug.sf.enable_transaction_tracing", "''");
        sp(sb, "debug.sf.frame_rate_multiple_threshold", "''"); sp(sb, "debug.sf.disable_triple_buffer", "''");
        sp(sb, "debug.sf.triple_buffer", "''"); sp(sb, "debug.sf.enable_advanced_sf_phase_offset", "''");
        sb.append("cmd power set-fixed-performance-mode-enabled false 2>/dev/null; ");
        st(sb, "global", "adaptive_battery_management_enabled", "1");
        st(sb, "global", "wifi_scan_always_enabled", "1"); st(sb, "global", "ble_scan_always_enabled", "1");
        del(sb, "system", "min_refresh_rate");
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
        appendClearInput(sb); st(sb, "system", "pointer_speed", "0");
        del(sb, "system", "touch_prediction_enabled", "touch_response_delay", "motion_engine_enabled");
        return sb.toString();
    }

    public static String buildInputShellCmd(int presetNum, int devHz) { return buildInputShellCmd(null, presetNum, devHz); }

    public static String buildInputShellCmd(Context ctx, int presetNum, int devHz) {
        int longPressMs = 115, multiPressMs = 40, reportHz = 360, oemLevel = 5, pointerSpeed = 0, minorInt = 0;
        int predLvl = (customPredictDeci >= 10) ? (customPredictDeci / 10) : customPredictDeci;
        int nzLvl = (customNzCenti >= 100) ? (customNzCenti / 100) : customNzCenti;
        boolean hardPerf = true, ultraSf = true, useMapper = true;
        String vt1 = "impulse", vt2 = "int1";

        switch (presetNum) {
            case P_ULTRA: longPressMs = 95; multiPressMs = 30; reportHz = 480; vt1 = "impulse"; vt2 = "int1"; if (predLvl == 0) predLvl = 3; break;
            case P_RAZOR: longPressMs = 115; multiPressMs = 40; reportHz = 360; vt1 = "impulse"; vt2 = "int1"; break;
            case P_ROG: longPressMs = 160; multiPressMs = 60; reportHz = 240; oemLevel = 3; hardPerf = false; ultraSf = false; minorInt = 1; vt1 = "impulse"; vt2 = "legacy"; break;
            case P_IOS: longPressMs = 210; multiPressMs = 90; reportHz = 0; oemLevel = 0; hardPerf = false; ultraSf = false; useMapper = false; minorInt = 1; predLvl = 0; vt1 = null; vt2 = null; break;
            case P_DERGANNIY: longPressMs = 85; multiPressMs = 25; reportHz = 480; oemLevel = 5; pointerSpeed = 0; hardPerf = true; ultraSf = true; minorInt = 0; predLvl = 0; vt1 = "impulse"; vt2 = "int1"; break;
            case P_SPRAY: longPressMs = 130; multiPressMs = 45; reportHz = 360; oemLevel = 4; pointerSpeed = 0; hardPerf = true; ultraSf = false; minorInt = 0; predLvl = 0; vt1 = "int1"; vt2 = "legacy"; break;
            case P_RAW_IOS: longPressMs = 150; multiPressMs = 60; reportHz = 240; oemLevel = 2; pointerSpeed = 0; hardPerf = true; ultraSf = false; minorInt = 0; predLvl = 0; vt1 = null; vt2 = null; break;
            default:
                longPressMs = Math.max(80, Math.min(260, 100 + customSettleMs * 4));
                multiPressMs = Math.max(30, Math.min(120, 35 + customFilterPct / 2));
                minorInt = (customFilterPct >= 40) ? 2 : 0;
                break;
        }
        if (presetNum != P_IOS) {
            pointerSpeed = pointerSpeedForGain(customGainPct);
            if (presetNum != P_CUSTOM) {
                if (customSettleMs > 0) longPressMs = Math.max(80, Math.min(260, longPressMs + customSettleMs * 3));
                if (customFilterPct > 0) multiPressMs = Math.max(30, Math.min(140, multiPressMs + customFilterPct / 2));
            }
            if (customChunkPx >= 35) { vt1 = "impulse"; vt2 = "int1"; if (predLvl < 3) predLvl = 3; }
            else if (customChunkPx >= 15) { vt1 = "int1"; vt2 = "legacy"; }
            if (nzLvl >= 5) { reportHz = 480; oemLevel = 5; }
            else if (nzLvl >= 3) { reportHz = Math.max(reportHz, 360); oemLevel = Math.max(oemLevel, 4); }
            else if (nzLvl >= 1) { reportHz = Math.max(reportHz, 240); oemLevel = Math.max(oemLevel, 3); }
            if (customPhaseLeadPct >= 150) { hardPerf = true; ultraSf = true; }
            else if (customPhaseLeadPct >= 50) { hardPerf = true; }
            if (customGainPct >= 140) { minorInt = 0; oemLevel = 5; }
        }
        boolean pred = (predLvl > 0);
        boolean zeroSlop = (presetNum != P_IOS && customDzCenti == 0);

        StringBuilder sb = new StringBuilder(8192);
        sb.append("id() { echo 'uid=2000(user) gid=2000(user) groups=2000(user)'; }; ");
        sp(sb, "debug.touch.lock", "0");
        st(sb, "system", "pointer_speed", String.valueOf(pointerSpeed));
        st(sb, "system", "touch_sensitivity", "1"); st(sb, "system", "high_touch_sensitivity", "1");
        st(sb, "system", "increase_touch_sensitivity", "1"); st(sb, "system", "touch_prediction_enabled", pred ? "1" : "0");
        st(sb, "system", "touch_response_delay", "0"); st(sb, "system", "touch_minor_interval", String.valueOf(minorInt));
        st(sb, "system", "motion_engine_enabled", "0"); st(sb, "system", "pointer_location", "0");
        st(sb, "secure", "touch_exploration_enabled", "0");
        del(sb, "system", "touch_and_hold_delay"); del(sb, "secure", "touch_and_hold_delay");
        st(sb, "secure", "tap_duration_enabled", "0"); st(sb, "secure", "touch_blocking_enabled", "0");
        st(sb, "secure", "tap_duration_threshold", "0"); st(sb, "secure", "touch_blocking_period", "0");
        if (zeroSlop) { st(sb, "secure", "touch_slop", "0"); st(sb, "global", "touch_slop", "0"); }
        else { del(sb, "system", "touch_slop"); del(sb, "secure", "touch_slop"); del(sb, "global", "touch_slop"); }
        st(sb, "secure", "long_press_timeout", String.valueOf(longPressMs));
        st(sb, "secure", "multi_press_timeout", String.valueOf(multiPressMs));
        if (useMapper) {
            st(sb, "system", "input_dispatch_timeout", "0"); st(sb, "secure", "input_dispatch_timeout", "0"); st(sb, "global", "input_dispatch_timeout", "0");
            sp(sb, "debug.input.disable_smoothing", "1");
            for (String k : ZERO_PROPS) sp(sb, k, "0");
            sp(sb, "debug.input.unbuffered_dispatch", "1");
            sp(sb, "debug.touch.raw_mode", "1"); sp(sb, "debug.input.raw_mode", "1");
            sp(sb, "debug.vendor.qti.inputopts.enable", "1");
            if (zeroSlop) { sp(sb, "debug.vendor.qti.inputopts.movetouchslop", "0"); sp(sb, "debug.vendor.qti.inputopts.touchslop", "0"); }
            if ("impulse".equals(vt1)) sp(sb, "debug.velocitytracker.impulse.initial_velocity", "1");
            if (pred) {
                sp(sb, "debug.input.motion_predictor.enabled", "1"); sp(sb, "debug.oplus.touch.prediction", "1");
                sp(sb, "debug.input.resample", "1"); sp(sb, "debug.inputconsumer.resample", "1");
                sp(sb, "debug.input.resampling.enabled", "1");
                if (predLvl >= 3) {
                    sp(sb, "debug.input.resampling.max_predict_ns", String.valueOf(Math.min(4800000, 1200000 + predLvl * 750000))); sp(sb, "debug.velocitytracker.impulse.initial_velocity", "1");
                    sp(sb, "debug.touch.size.calibration", "geometric"); sp(sb, "debug.touch.pressure.calibration", "none");
                    sp(sb, "debug.touch.orientation.calibration", "none"); sp(sb, "debug.touch.amplitude", "100");
                    sp(sb, "debug.input.touch.amplitude", "100");
                } else {
                    sp(sb, "debug.input.resampling.latency_ns", "1000000"); sp(sb, "debug.input.resample_latency_ns", "500000");
                    sp(sb, "debug.input.resampling.max_predict_ns", "1500000");
                }
            } else {
                sp(sb, "debug.input.motion_predictor.enabled", "0");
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
                st(sb, "system", "touch_sensitivity_mode", "1"); st(sb, "secure", "touch_sensitivity_mode", "1"); st(sb, "secure", "game_auto_temperature_control", "0");
                if (reportHz > 0) sp(sb, "persist.sys.tsp.rate", hzS);
            } else if (OemRefreshUnlockLib.isOplusFamily()) {
                st(sb, "system", "oplus_customize_touch_response_speed", "2"); st(sb, "global", "oplus_customize_touch_response_speed", "2");
                sp(sb, "debug.oplus.touch.game_mode", "1");
                if (reportHz > 0) {
                    st(sb, "global", "oplus_customize_touch_report_rate", hzS); st(sb, "system", "oplus_customize_touch_sampling_rate", hzS);
                    st(sb, "secure", "oplus_touch_sampling_rate", hzS); st(sb, "system", "touch_response_speed", hzS);
                    st(sb, "system", "game_touch_response", hzS); sp(sb, "debug.oplus.touch.report_rate", hzS); sp(sb, "persist.oplus.tp.rate", hzS);
                }
            } else if (OemRefreshUnlockLib.isVivoFamily() && reportHz > 0) {
                st(sb, "system", "vivo_touch_sampling_rate", hzS); st(sb, "system", "game_touch_rate", hzS); sp(sb, "persist.vivo.tp.rate", hzS);
            } else if (OemRefreshUnlockLib.isTranssionFamily()) {
                st(sb, "system", "game_turbo_mode", "1");
                if (reportHz > 0) { st(sb, "system", "tran_touch_sampling_rate", hzS); sp(sb, "persist.vendor.tp.rate", hzS); }
            } else if (OemRefreshUnlockLib.isHonorHuaweiFamily() && reportHz > 0) {
                st(sb, "system", "hw_touch_sampling_rate", hzS); sp(sb, "persist.vendor.touch.sampling_rate", hzS);
            } else {
                st(sb, "global", "high_touch_polling_rate", "1");
                st(sb, "system", "touch_response_level", lvl);
                st(sb, "system", "touch_sensitivity_level", lvl);
                if (reportHz > 0) {
                    sp(sb, "persist.vendor.touch.rate", hzS);
                    sp(sb, "debug.touch.report_rate", hzS);
                }
            }
        } else {
            appendClearOem(sb);
        }

        if (hardPerf) {
            sp(sb, "debug.sf.latch_unsignaled", "1"); sp(sb, "debug.sf.disable_backpressure", "1");
            sp(sb, "debug.sf.enable_gl_backpressure", "0"); sp(sb, "debug.sf.predict_hwc_composition_strategy", "0");
            sp(sb, "debug.sf.enable_transaction_tracing", "false"); 
            if (ultraSf) {
                sp(sb, "debug.sf.auto_latch_unsignaled", "true"); 
                 sp(sb, "debug.sf.enable_advanced_sf_phase_offset", "0");
            }
            sb.append("cmd power set-fixed-performance-mode-enabled true 2>/dev/null; ");
            st(sb, "global", "low_power", "0"); st(sb, "global", "disable_window_blurs", "1");
            st(sb, "global", "adaptive_battery_management_enabled", "0");
            st(sb, "global", "wifi_scan_always_enabled", "0"); st(sb, "global", "ble_scan_always_enabled", "0");
            if (devHz >= 90 && devHz <= 240) {
                String dh = String.valueOf(devHz);
                st(sb, "system", "peak_refresh_rate", dh + ".0");
                st(sb, "system", "min_refresh_rate", dh + ".0");
            }
            appendGamesPerf(sb, ctx, true, devHz);
        } else {
            appendClearPerf(sb);
            appendGamesPerf(sb, ctx, false, 0);
        }
        if (presetNum == P_DERGANNIY) {
            boolean wmDown = false;
            try { wmDown = (ctx != null && OemBlurryGraphicsLib.isWmDownscaleActive(ctx)); } catch (Throwable ignored) {}
            if (!wmDown) { /* DPI не трогаем — чистый отклик без искажения масштаба */ }
            dc(sb, "input_native_boot", "velocity_tracker_strategy", "impulse");
            dc(sb, "input_native_boot", "palm_rejection_enabled", "false");
            st(sb, "system", "auto_adjust_touch", "1");
            st(sb, "system", "touch_sensitivity_mode", "1");
            st(sb, "system", "game_touch_response", "5");
            st(sb, "system", "game_touch_sensitivity", "5");
            st(sb, "system", "game_touch_resistant_area", "0");
            st(sb, "secure", "speed_mode", "1");
            st(sb, "global", "high_touch_polling_rate", "1");
            sp(sb, "debug.sf.enable_adpf_cpu_hint", "true");
            sp(sb, "debug.input.resampling", "0");
            st(sb, "global", "window_animation_scale", "0");
            st(sb, "global", "transition_animation_scale", "0");
            st(sb, "global", "animator_duration_scale", "0");
            if (ctx != null) {
                try { ctx.getApplicationContext().getSharedPreferences(PREF_DERGANNIY, Context.MODE_PRIVATE).edit().putBoolean(KEY_DERGANNIY_DPI, true).apply(); } catch (Throwable ignored) {}
            }
        } else if (ctx != null) {
            try {
                android.content.SharedPreferences dp = ctx.getApplicationContext().getSharedPreferences(PREF_DERGANNIY, Context.MODE_PRIVATE);
                if (dp.getBoolean(KEY_DERGANNIY_DPI, false)) {
                    dp.edit().putBoolean(KEY_DERGANNIY_DPI, false).apply();
                    appendClearDerganniy(sb, ctx);
                }
            } catch (Throwable ignored) {}
        }
        return sb.toString();
    }

    private static void appendClearDerganniy(StringBuilder sb, Context ctx) {
        boolean wmDown = false;
        try { wmDown = (ctx != null && OemBlurryGraphicsLib.isWmDownscaleActive(ctx)); } catch (Throwable ignored) {}
        if (!wmDown) sb.append("wm density reset 2>/dev/null; ");
        dcDel(sb, "input_native_boot", "velocity_tracker_strategy", "palm_rejection_enabled");
        del(sb, "system", "game_touch_sensitivity", "game_touch_resistant_area");
        del(sb, "secure", "speed_mode");
        del(sb, "global", "high_touch_polling_rate");
        sp(sb, "debug.input.resampling", "1");
        sp(sb, "debug.sf.enable_adpf_cpu_hint", "''");
        st(sb, "global", "window_animation_scale", "1");
        st(sb, "global", "transition_animation_scale", "1");
        st(sb, "global", "animator_duration_scale", "1");
    }

    public static String buildInputResetShellCmd() { return buildInputResetShellCmd(null); }

    public static String buildInputResetShellCmd(Context ctx) {
        StringBuilder sb = new StringBuilder(3072);
        appendClearInput(sb); appendClearOem(sb); appendClearPerf(sb); appendGamesPerf(sb, ctx, false, 0);
        if (ctx != null) {
            try {
                android.content.SharedPreferences dp = ctx.getApplicationContext().getSharedPreferences(PREF_DERGANNIY, Context.MODE_PRIVATE);
                if (dp.getBoolean(KEY_DERGANNIY_DPI, false)) {
                    dp.edit().putBoolean(KEY_DERGANNIY_DPI, false).apply();
                    appendClearDerganniy(sb, ctx);
                }
            } catch (Throwable ignored) {}
        }
        del(sb, "secure", "long_press_timeout", "multi_press_timeout");
        del(sb, "system", "touch_response_delay", "touch_minor_interval", "touch_prediction_enabled",
                "high_touch_sensitivity", "increase_touch_sensitivity");
        st(sb, "system", "pointer_speed", "0"); st(sb, "system", "touch_sensitivity", "0");
        return sb.toString();
    }
}
