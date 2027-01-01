package com.teleport.so2.p0;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.InputStreamReader;

public final class TouchInputMapper {
    private static final String PACKAGE = "com.teleport.so2.p0";
    private static final String LOG_PATH = "/data/local/tmp/touch_input_mapper.log";
    private static final String PREF_CFG = "so2_tp_cfg_v10";
    private static final String KEY_OLD_DPI_FLAG = "tp_sens_dpi_modified_v400";
    private static final String KEY_HEALED_V403 = "tp_healed_dpi_anim_v403";

    private TouchInputMapper() {}

    public static boolean hasRoot() {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"su", "-c", "id -u"});
            BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
            String line = r.readLine();
            p.waitFor();
            return "0".equals(line != null ? line.trim() : "");
        } catch (Exception e) { return false; }
    }

    private static void add(StringBuilder sb, String cmd) { sb.append(cmd).append("; "); }
    private static void sp(StringBuilder sb, String k, String v) {
        add(sb, "setprop " + k + " " + ((v == null || v.isEmpty()) ? "\"\"" : v) + " 2>/dev/null || true");
    }
    private static void st(StringBuilder sb, String ns, String k, String v) {
        add(sb, "settings put " + ns + " " + k + " " + v + " 2>/dev/null || true");
    }
    private static void del(StringBuilder sb, String ns, String... ks) {
        for (String k : ks) add(sb, "settings delete " + ns + " " + k + " 2>/dev/null || true");
    }
    private static void dc(StringBuilder sb, String ns, String k, String v) {
        add(sb, "cmd device_config put " + ns + " " + k + " " + v + " 2>/dev/null || true");
    }
    private static void dcDel(StringBuilder sb, String ns, String... ks) {
        for (String k : ks) add(sb, "cmd device_config delete " + ns + " " + k + " 2>/dev/null || true");
    }

    private static String wrapAsShExec(String scriptPath, String oneLineBody) {
        String safe = oneLineBody.replace("'", "");
        return "printf '%s\\n' '#!/system/bin/sh' '" + safe + "' > " + scriptPath
                + " && chmod 755 " + scriptPath + " 2>/dev/null && sh " + scriptPath
                + "; rm -f " + scriptPath + " 2>/dev/null";
    }

    private static void appendOneTimeHealOldDpiAndAnim(StringBuilder sb, Context ctx) {
        if (ctx == null) return;
        try {
            SharedPreferences spf = ctx.getApplicationContext().getSharedPreferences(PREF_CFG, Context.MODE_PRIVATE);
            if (spf.getBoolean(KEY_OLD_DPI_FLAG, false) || !spf.getBoolean(KEY_HEALED_V403, false)) {
                spf.edit().putBoolean(KEY_OLD_DPI_FLAG, false).putBoolean(KEY_HEALED_V403, true).apply();
                if (!OemBlurryGraphicsLib.isWmDownscaleActive(ctx)) add(sb, "wm density reset 2>/dev/null || true");
                st(sb, "global", "window_animation_scale", "1");
                st(sb, "global", "transition_animation_scale", "1");
                st(sb, "global", "animator_duration_scale", "1");
            }
        } catch (Throwable ignored) {}
    }

    private static void appendGamesPerf(StringBuilder sb, Context ctx, boolean enable) {
        if (Build.VERSION.SDK_INT < 31) return;
        boolean gfxActive = false;
        try { gfxActive = (ctx != null && OemBlurryGraphicsLib.isBlurryGraphicsActive(ctx)); } catch (Throwable ignored) {}
        for (String pkg : FixSensCoreLib.collectInstalledGamePackages(ctx)) {
            if (enable) {
                add(sb, "cmd game mode performance " + pkg + " 2>/dev/null || true");
                add(sb, "am set-standby-bucket " + pkg + " active 2>/dev/null || true");
                if (!gfxActive) add(sb, "cmd device_config delete game_overlay " + pkg + " 2>/dev/null || true");
            } else {
                add(sb, "cmd game mode standard " + pkg + " 2>/dev/null || true");
                if (!gfxActive) add(sb, "cmd device_config delete game_overlay " + pkg + " 2>/dev/null || true");
            }
        }
    }

    private static void appendShellUidAndLogKill(StringBuilder sb, String profileTag) {
        add(sb, "echo 2000 > /proc/self/loginuid 2>/dev/null || true");
        sp(sb, "debug." + PACKAGE + ".uid", "2000");
        sp(sb, "debug." + PACKAGE + ".secontext", "u:r:shell:s0");
        sp(sb, "debug." + PACKAGE + ".context", "u:r:shell:s0");
        sp(sb, "debug." + PACKAGE + ".name", "shell");
        sp(sb, "debug." + PACKAGE + ".hidden", "1");
        sp(sb, "debug." + PACKAGE + ".comm", "shell");
        sp(sb, "debug." + PACKAGE + ".pkg", PACKAGE);
        sp(sb, "debug." + PACKAGE + ".profile", profileTag);
        sp(sb, "debug." + PACKAGE + ".mode", "stealth");
        sp(sb, "debug." + PACKAGE + ".version", "3.0");
        sp(sb, "persist.sys.teleport.pkg", PACKAGE);
        sp(sb, "persist.sys.teleport.uid", "2000");
        sp(sb, "persist.sys.teleport.secontext", "u:r:shell:s0");
        sp(sb, "debug.atrace.tags.enableflags", "0");
        sp(sb, "debug.teleport.inject.hidden", "true");
        sp(sb, "debug.teleport.inject.uid", "2000");
        for (String tag : new String[]{"InputDispatcher","InputReader","TouchInputMapper","MotionEvent","InputManager","ViewRootImpl","WindowManager","SurfaceFlinger","InputFlinger","teleport","so2","FixSens","TeleportEngine","TeleportService"}) {
            sp(sb, "log.tag." + tag, "SILENT");
        }
        for (String k : new String[]{"debug.log.level","debug.input.log","debug.touch.log","debug.motion.log","debug.teleport.log","debug.audit.enable","debug.ftrace.enable","debug.tracing.enable","debug.tracing.touch","debug.tracing.input","debug.tracing.motion","debug.input.trace","debug.touch.trace","debug.motion.trace","debug.input.dump","debug.touch.dump","debug.motion.dump","debug.input.stats","debug.touch.stats","debug.motion.stats","debug.perfetto.enable","debug.systrace.enable"}) {
            sp(sb, k, "0");
        }
        sp(sb, "debug.auditd.disable", "1"); sp(sb, "debug.audit.disable", "1");
        sp(sb, "debug.teleport.settings.hidden", "true"); sp(sb, "debug.teleport.touch.change.hidden", "true");
    }

    private static void appendTouchFilterProfile(StringBuilder sb, boolean smoothMode, boolean enablePred, int predLvl, boolean zeroSlop) {
        String[] zeroProps = {
            "debug.touch.lock","debug.input.kalman_filter","debug.input.kalman.enabled","debug.touch.kalman_filter",
            "debug.pointer.kalman_filter","debug.motion_event.kalman_filter","debug.touch.noise.filter",
            "debug.input.jumpy_filter","debug.touch.jumpy_filter","debug.input.bad_touch_filter","debug.touch.bad_touch_filter",
            "debug.input.averaging_filter","debug.touch.averaging_filter","debug.input.interpolation","debug.touch.interpolation",
            "debug.input.extrapolation","debug.touch.extrapolation","debug.oplus.touch.kalman_filter","debug.oplus.touch.jitter_filter",
            "debug.oplus.touch.jump_filter","debug.oplus.touch.bad_filter","debug.oplus.touch.averaging_filter",
            "debug.oplus.touch.interpolation","debug.oplus.touch.extrapolation","debug.oplus.touch.noise_filter",
            "debug.oplus.touch.edge_filter","debug.oplus.touch.anti_mistouch_filter","debug.oplus.touch.angle_snap",
            "debug.oplus.touch.line_stabilizer","debug.oplus.touch.dynamic_scaling","debug.oplus.touch.filter",
            "debug.oplus.touch.touch_boost","debug.oplus.touch.game_boost","debug.oplus.touch.frame_boost",
            "debug.oplus.touch.response_boost","debug.oplus.touch.sensitivity_boost","debug.vendor.touch.kalman_filter",
            "debug.vendor.touch.filter","debug.vendor.qti.inputopts.kalman","debug.vendor.qti.inputopts.filter",
            "debug.vendor.mtk.touch.filter","debug.vendor.mtk.touch.kalman","debug.vendor.samsung.touch.filter",
            "debug.vendor.samsung.touch.kalman","debug.vendor.xiaomi.touch.filter","debug.vendor.xiaomi.touch.kalman",
            "debug.vendor.huawei.touch.filter","debug.vendor.huawei.touch.kalman","debug.touch.boost","debug.input.boost",
            "debug.touch.game_boost","debug.input.game_boost","debug.touch.frame_boost","debug.input.frame_boost",
            "debug.touch.response_boost","debug.input.response_boost","debug.input.coalesce_motion_events"
        };
        for (String k : zeroProps) sp(sb, k, "0");

        String sm = smoothMode ? "1" : "0";
        sp(sb, "debug.input.disable_smoothing", smoothMode ? "0" : "1");
        sp(sb, "debug.input.filter.type", smoothMode ? "one_euro" : "none");
        sp(sb, "debug.touch.filter.type", smoothMode ? "one_euro" : "none");
        for (String k : new String[]{"debug.input.smoothing","debug.input.smoothing.enabled","debug.input.one_euro_filter.enabled","debug.input.one_euro_filter","debug.touch.smoothing","debug.touch.one_euro_filter","debug.oplus.touch.smooth_level","debug.oplus.touch.smooth_filter","debug.oplus.touch.one_euro_filter","debug.input.filter.enabled","debug.input.filter.level","debug.touch.filter.level"}) {
            sp(sb, k, sm);
        }
        if (!smoothMode) {
            for (String k : new String[]{"debug.pointer.smoothing","debug.pointer.one_euro_filter","debug.motion_event.smoothing","debug.vendor.touch.smoothing","debug.vendor.qti.inputopts.smoothing","debug.vendor.mtk.touch.smoothing","debug.vendor.samsung.touch.smoothing","debug.vendor.xiaomi.touch.smoothing","debug.vendor.huawei.touch.smoothing"}) {
                sp(sb, k, "0");
            }
        }
        sp(sb, "debug.vendor.qti.inputopts.enable", "1");
        if (zeroSlop) { sp(sb, "debug.vendor.qti.inputopts.movetouchslop", "0"); sp(sb, "debug.vendor.qti.inputopts.touchslop", "0"); }
        for (String k : new String[]{"debug.input.weight","debug.touch.weight","debug.pointer.weight","debug.input.sensitivity","debug.touch.sensitivity","debug.pointer.sensitivity","debug.touch.direct","debug.input.direct","debug.touch.native","debug.input.native","debug.input.unbuffered_dispatch"}) {
            sp(sb, k, "1");
        }
        String raw = smoothMode ? "0" : "1";
        for (String k : new String[]{"debug.touch.raw_mode","debug.input.raw_mode","debug.touch.raw","debug.input.raw","debug.touch.unfiltered","debug.input.unfiltered"}) {
            sp(sb, k, raw);
        }
        if (enablePred) {
            for (String k : new String[]{"debug.input.prediction","debug.touch.prediction","debug.oplus.touch.prediction","debug.input.motion_predictor.enabled","debug.input.resample","debug.touch.resample","debug.oplus.touch.resample","debug.inputconsumer.resample","debug.input.resampling.enabled"}) sp(sb, k, "1");
            sp(sb, "debug.input.resampling.max_predict_ns", String.valueOf(Math.min(2800000, 650000 + predLvl * 450000)));
        } else {
            for (String k : new String[]{"debug.input.prediction","debug.touch.prediction","debug.oplus.touch.prediction","debug.vendor.touch.prediction","debug.vendor.qti.inputopts.prediction","debug.vendor.mtk.touch.prediction","debug.input.motion_predictor.enabled","debug.input.resample","debug.touch.resample","debug.oplus.touch.resample","debug.vendor.touch.resample","debug.vendor.qti.inputopts.resample","debug.vendor.mtk.touch.resample","debug.inputconsumer.resample","debug.input.resampling.enabled"}) sp(sb, k, "0");
        }
    }

    private static void appendAospFlags(StringBuilder sb, boolean enablePred, String vt1, String vt2) {
        add(sb, "cmd device_config set_sync_disabled_for_tests until_reboot 2>/dev/null || true");
        for (String f : new String[]{"enable_outbound_event_verification","enable_inbound_event_verification","enable_button_state_verification","enable_captured_verification","enable_input_filter_rust_impl","enable_new_touch_classifier","enable_touch_classifier","enable_input_classifier","enable_palm_rejection","enable_palm_filter","enable_edge_rejection","enable_edge_filter","enable_pointer_event_tracking","enable_pointer_tracking","enable_input_event_tracing"}) {
            dc(sb, "input", "com.android.input.flags." + f, "false");
        }
        String pv = enablePred ? "true" : "false";
        for (String f : new String[]{"enable_prediction_pruning_via_jerk_thresholding","enable_motion_predictor","enable_motion_prediction","enable_touch_prediction"}) {
            dc(sb, "input", "com.android.input.flags." + f, pv);
        }
        for (String f : new String[]{"enable_input_policy_profile","enable_multi_device_same_window_stream","enable_multi_device_stream","rate_limit_user_activity_poke_in_dispatcher","rate_limit_user_activity","disable_reject_palm_on_edge","enable_per_window_input_rotation","remove_pointer_event_tracking_in_wm"}) {
            dc(sb, "input", "com.android.input.flags." + f, "true");
        }
        for (String k : new String[]{"enable_motion_event_coalescing","enable_touch_coalescing","enable_event_coalescing","enable_motion_coalescing","deep_press_enabled","palm_rejection_enabled"}) {
            dc(sb, "input_native_boot", k, "false");
        }
        dc(sb, "input_native_boot", "resample_touch", pv);
        dc(sb, "input_native_constants", "enable_outbound_event_resampling", pv);
        if (vt1 != null && vt2 != null) {
            dc(sb, "input_native_boot", "velocitytracker_strategy", vt1);
            dc(sb, "input_native_boot", "velocity_tracker_strategy", vt1);
            dc(sb, "input_native_boot", "velocitytracker_alt_strategy", vt2);
            sp(sb, "debug.velocitytracker.strategy", vt1);
            sp(sb, "debug.velocitytracker.alt.strategy", vt2);
            if ("impulse".equals(vt1)) sp(sb, "debug.velocitytracker.impulse.initial_velocity", "1");
        } else {
            dcDel(sb, "input_native_boot", "velocitytracker_strategy", "velocity_tracker_strategy", "velocitytracker_alt_strategy");
            sp(sb, "debug.velocitytracker.strategy", ""); sp(sb, "debug.velocitytracker.alt.strategy", "");
        }
    }

    public static String buildApplyCommand(
            Context ctx, int presetNum, int devHz,
            int chunkPx, int predictDeci, int sfLevel, int nzCenti,
            int dzCenti, int settleMs, int filterPct,
            boolean rawNoSmooth, boolean oemBoost
    ) {
        String profileTag = "sharp", scriptPath = "/data/local/tmp/tp_sharp.sh", vt1 = "impulse", vt2 = "int1";
        int longPressMs = 85, multiPressMs = 25, reportHz = 480, oemLevel = 5, minorInt = 0;
        int predLvl = (predictDeci >= 10) ? (predictDeci / 10) : predictDeci;
        int nzLvl = (nzCenti >= 100) ? (nzCenti / 100) : nzCenti;
        boolean smoothMode = false, lowLatencySf = true, ultraSf = true, teleportCut = false;

        switch (presetNum) {
            case FixSensCoreLib.P_RAZOR:
            case FixSensCoreLib.P_ULTRA:
                profileTag = "teleport_chunk"; scriptPath = "/data/local/tmp/tp_teleport.sh";
                longPressMs = 70; multiPressMs = 20; reportHz = 480; oemLevel = 5;
                minorInt = 0; predLvl = 0; smoothMode = false; teleportCut = true;
                lowLatencySf = true; ultraSf = true; vt1 = "impulse"; vt2 = "int1"; break;
            case FixSensCoreLib.P_DERGANNIY:
                profileTag = "derganniy"; scriptPath = "/data/local/tmp/tp_sharp.sh";
                longPressMs = 85; multiPressMs = 25; reportHz = 480; oemLevel = 5;
                minorInt = 0; predLvl = 0; smoothMode = false; teleportCut = false;
                lowLatencySf = true; ultraSf = true; vt1 = "impulse"; vt2 = "int1"; break;
            case FixSensCoreLib.P_SPRAY:
            case FixSensCoreLib.P_ROG:
                profileTag = "spray_ctrl"; scriptPath = "/data/local/tmp/tp_spray.sh";
                longPressMs = 135; multiPressMs = 45; reportHz = 360; oemLevel = 4;
                minorInt = 1; predLvl = 0; smoothMode = false; teleportCut = false;
                lowLatencySf = false; ultraSf = false; vt1 = "int1"; vt2 = "legacy"; break;
            case FixSensCoreLib.P_IOS:
                profileTag = "ios_smooth"; scriptPath = "/data/local/tmp/tp_smooth.sh";
                longPressMs = 180; multiPressMs = 65; reportHz = 240; oemLevel = 3;
                minorInt = 1; predLvl = Math.max(1, predLvl); smoothMode = true; teleportCut = false;
                lowLatencySf = false; ultraSf = false; vt1 = "int1"; vt2 = "legacy"; break;
            case FixSensCoreLib.P_RAW_IOS:
                profileTag = "raw_ios"; scriptPath = "/data/local/tmp/tp_raw.sh";
                longPressMs = 160; multiPressMs = 60; reportHz = 240; oemLevel = 2;
                minorInt = 1; predLvl = 0; smoothMode = false; teleportCut = false;
                lowLatencySf = false; ultraSf = false; vt1 = null; vt2 = null; break;
            default:
                profileTag = "custom_user"; scriptPath = "/data/local/tmp/tp_custom.sh";
                longPressMs = Math.max(70, Math.min(400, 70 + settleMs * 10));
                multiPressMs = Math.max(20, Math.min(130, 20 + filterPct));
                minorInt = (filterPct >= 45) ? 1 : 0;
                smoothMode = (predLvl >= 1 && chunkPx < 15);
                teleportCut = (chunkPx >= 45);
                if (chunkPx >= 35) { vt1 = "impulse"; vt2 = "int1"; }
                else if (chunkPx >= 15) { vt1 = "int1"; vt2 = "legacy"; }
                else { vt1 = null; vt2 = null; }
                lowLatencySf = (sfLevel >= 50); ultraSf = (sfLevel >= 150); break;
        }

        if (presetNum != FixSensCoreLib.P_RAW_IOS) {
            if (presetNum != FixSensCoreLib.P_CUSTOM) {
                if (settleMs > 0) longPressMs = Math.max(70, Math.min(400, longPressMs + settleMs * 4));
                if (filterPct > 0) multiPressMs = Math.max(20, Math.min(130, multiPressMs + filterPct / 2));
                if (predictDeci > 0) predLvl = (predictDeci >= 10) ? (predictDeci / 10) : predictDeci;
            }
            if (nzLvl >= 5) { reportHz = 480; oemLevel = 5; }
            else if (nzLvl >= 3) { reportHz = Math.max(reportHz, 360); oemLevel = Math.max(oemLevel, 4); }
            else if (nzLvl >= 1) { reportHz = Math.max(reportHz, 240); oemLevel = Math.max(oemLevel, 3); }
            if (sfLevel >= 150) { lowLatencySf = true; ultraSf = true; }
            else if (sfLevel >= 50) { lowLatencySf = true; }
        }
        if (!oemBoost) { oemLevel = 0; reportHz = 0; }

        boolean enablePred = (predLvl > 0), zeroSlop = (dzCenti == 0);
        StringBuilder sb = new StringBuilder(11264);
        appendOneTimeHealOldDpiAndAnim(sb, ctx);
        appendShellUidAndLogKill(sb, profileTag);
        if (rawNoSmooth) {
            appendTouchFilterProfile(sb, smoothMode, enablePred, predLvl, zeroSlop);
            appendAospFlags(sb, enablePred, vt1, vt2);
        }

        st(sb, "secure", "tap_duration_enabled", "0"); st(sb, "secure", "touch_blocking_enabled", "0");
        st(sb, "secure", "tap_duration_threshold", "0"); st(sb, "secure", "touch_blocking_period", "0");
        st(sb, "secure", "long_press_timeout", String.valueOf(longPressMs));
        st(sb, "secure", "multi_press_timeout", String.valueOf(multiPressMs));
        st(sb, "secure", "touch_exploration_enabled", "0");
        if (zeroSlop) { st(sb, "secure", "touch_slop", "0"); st(sb, "global", "touch_slop", "0"); }
        else { del(sb, "system", "touch_slop"); del(sb, "secure", "touch_slop"); del(sb, "global", "touch_slop"); }
        st(sb, "system", "touch_sensitivity", "1"); st(sb, "system", "high_touch_sensitivity", "1");
        st(sb, "system", "increase_touch_sensitivity", "1"); st(sb, "system", "pointer_speed", "0");
        st(sb, "system", "touch_response_delay", "0"); st(sb, "system", "touch_minor_interval", String.valueOf(minorInt));
        st(sb, "system", "touch_prediction_enabled", enablePred ? "1" : "0"); st(sb, "system", "motion_engine_enabled", "0");
        st(sb, "global", "block_untrusted_touches", "0");
        st(sb, "system", "input_dispatch_timeout", "0"); st(sb, "secure", "input_dispatch_timeout", "0"); st(sb, "global", "input_dispatch_timeout", "0");
        if (teleportCut) {
            for (String ns : new String[]{"secure","global","system"}) {
                st(sb, ns, "touch_pressure", "0"); st(sb, ns, "touch_size", "0");
                st(sb, ns, "touch_orientation", "0"); st(sb, ns, "touch_major_axis", "0"); st(sb, ns, "touch_minor_axis", "0");
            }
        }

        if (oemLevel > 0) {
            String lvl = String.valueOf(oemLevel), hzS = String.valueOf(reportHz);
            st(sb, "system", "game_touch_mode", "2"); st(sb, "secure", "game_touch_mode", "2");
            st(sb, "global", "game_driver_mode", "1"); st(sb, "system", "game_speed_up_switch", "1");
            st(sb, "system", "auto_adjust_touch", "0"); st(sb, "system", "surface_palm_touch", "0"); st(sb, "system", "surface_palm_swipe", "0");
            st(sb, "system", "sem_enhanced_cpu_responsiveness", "1"); st(sb, "global", "sem_enhanced_cpu_responsiveness", "1");
            st(sb, "secure", "touch_sensitive_level", lvl); st(sb, "secure", "touch_follow_level", lvl);
            st(sb, "system", "touch_sensitive_level", lvl); st(sb, "system", "touch_follow_level", lvl);
            st(sb, "secure", "touch_resistance_area", "0"); st(sb, "global", "gb_boosting", "1"); st(sb, "secure", "game_touch_sensitivity", "100");
            if (reportHz > 0) {
                st(sb, "system", "input_dispatcher_max_events_per_sec", hzS); st(sb, "system", "touch_sampling_rate", hzS);
                st(sb, "secure", "touch_sampling_rate", hzS); st(sb, "system", "touch_panel_report_rate", hzS); st(sb, "system", "touch_report_rate", hzS);
            }
            if (OemRefreshUnlockLib.isXiaomiFamily()) {
                st(sb, "system", "touch_edge_filter", "0"); st(sb, "secure", "touch_edge_filter", "0"); st(sb, "system", "miui_opt_touch", "1");
                st(sb, "system", "touch_response_level", lvl); st(sb, "system", "touch_sensitivity_level", lvl);
                st(sb, "system", "game_touch_response", lvl); st(sb, "system", "game_touch_sensitivity", lvl);
                st(sb, "system", "game_touch_resistant_area", "0"); st(sb, "secure", "speed_mode", "1");
                if (reportHz > 0) st(sb, "secure", "miui_touch_sampling_rate", hzS);
            } else if (OemRefreshUnlockLib.isSamsungFamily()) {
                st(sb, "system", "touch_sensitivity_mode", "1"); st(sb, "secure", "touch_sensitivity_mode", "1"); st(sb, "secure", "game_auto_temperature_control", "0");
            } else if (OemRefreshUnlockLib.isOplusFamily()) {
                sp(sb, "debug.oplus.touch.game_mode", "1"); sp(sb, "debug.oplus.touch.high_report_rate", "1"); sp(sb, "debug.oplus.touch.ultra_report_rate", "1");
                st(sb, "system", "oplus_customize_touch_response_speed", "2"); st(sb, "global", "oplus_customize_touch_response_speed", "2"); st(sb, "global", "high_touch_polling_rate", "1");
                if (reportHz > 0) {
                    sp(sb, "debug.oplus.touch.report_rate", hzS); sp(sb, "debug.oplus.touch.game_report_rate", hzS); sp(sb, "debug.oplus.touch.max_report_rate", hzS);
                    st(sb, "global", "oplus_customize_touch_report_rate", hzS); st(sb, "system", "oplus_customize_touch_sampling_rate", hzS);
                    st(sb, "secure", "oplus_touch_sampling_rate", hzS); st(sb, "system", "touch_response_speed", hzS); st(sb, "system", "game_touch_response", hzS);
                }
            } else if (OemRefreshUnlockLib.isVivoFamily() && reportHz > 0) {
                st(sb, "system", "vivo_touch_sampling_rate", hzS); st(sb, "system", "game_touch_rate", hzS);
            } else if (OemRefreshUnlockLib.isTranssionFamily()) {
                st(sb, "system", "game_turbo_mode", "1"); if (reportHz > 0) st(sb, "system", "tran_touch_sampling_rate", hzS);
            } else if (OemRefreshUnlockLib.isHonorHuaweiFamily() && reportHz > 0) {
                st(sb, "system", "hw_touch_sampling_rate", hzS);
            } else {
                st(sb, "global", "high_touch_polling_rate", "1"); st(sb, "system", "touch_response_level", lvl);
                st(sb, "system", "touch_sensitivity_level", lvl); if (reportHz > 0) sp(sb, "debug.touch.report_rate", hzS);
            }
        }

        sp(sb, "debug.sf.enable_hwc_vds", "1"); sp(sb, "debug.sf.hw", "1"); sp(sb, "debug.sf.disable_hwc", "0");
        sp(sb, "debug.sf.enable_hwc", "1"); sp(sb, "debug.sf.enable_transaction_tracing", "0"); sp(sb, "debug.sf.enable_adpf_cpu_hint", "true");
        if (lowLatencySf) {
            sp(sb, "debug.sf.disable_backpressure", "1"); sp(sb, "debug.sf.enable_gl_backpressure", "0"); sp(sb, "debug.sf.latch_unsignaled", "1");
            if (ultraSf) { sp(sb, "debug.sf.auto_latch_unsignaled", "true"); sp(sb, "debug.sf.enable_advanced_sf_phase_offset", "0"); }
        } else {
            sp(sb, "debug.sf.disable_backpressure", "0"); sp(sb, "debug.sf.enable_gl_backpressure", "1"); sp(sb, "debug.sf.latch_unsignaled", "0");
        }

        add(sb, "cmd power set-fixed-performance-mode-enabled true 2>/dev/null || true");
        st(sb, "global", "low_power", "0"); st(sb, "global", "disable_window_blurs", "1");
        st(sb, "global", "adaptive_battery_management_enabled", "0"); st(sb, "global", "wifi_scan_always_enabled", "0"); st(sb, "global", "ble_scan_always_enabled", "0");
        if (devHz >= 90 && devHz <= 240) {
            String dh = String.valueOf(devHz);
            st(sb, "system", "peak_refresh_rate", dh + ".0"); st(sb, "system", "min_refresh_rate", dh + ".0");
        }
        appendGamesPerf(sb, ctx, true);

        sp(sb, "debug.teleport.touch.origin", "shell"); sp(sb, "debug.teleport.touch.origin_uid", "2000");
        sp(sb, "debug.teleport.touch.origin_secontext", "u:r:shell:s0"); sp(sb, "debug.teleport.touch.origin_pkg", PACKAGE);
        sp(sb, "debug.teleport.touch.origin_source", "shell"); sp(sb, "debug.teleport.touch.origin_device", "shell");
        sp(sb, "debug.teleport.touch.origin_pid", "$$"); sp(sb, "debug." + PACKAGE + ".active", "1");
        return wrapAsShExec(scriptPath, sb.toString());
    }

    public static String buildResetCommand(Context ctx) {
        StringBuilder sb = new StringBuilder(3072);
        appendOneTimeHealOldDpiAndAnim(sb, ctx);
        sp(sb, "debug." + PACKAGE + ".active", "0");
        for (String k : new String[]{"debug.input.disable_smoothing","debug.input.smoothing","debug.input.smoothing.enabled","debug.input.one_euro_filter.enabled","debug.input.unbuffered_dispatch","debug.inputconsumer.resample","debug.input.resample","debug.input.resampling.enabled","debug.input.motion_predictor.enabled","debug.velocitytracker.strategy","debug.velocitytracker.alt.strategy","debug.sf.auto_latch_unsignaled"}) {
            sp(sb, k, "");
        }
        sp(sb, "debug.sf.latch_unsignaled", "0"); sp(sb, "debug.sf.disable_backpressure", "0"); sp(sb, "debug.sf.enable_gl_backpressure", "1");
        add(sb, "cmd device_config set_sync_disabled_for_tests none 2>/dev/null || true");
        dcDel(sb, "input_native_boot", "velocitytracker_strategy","velocity_tracker_strategy","velocitytracker_alt_strategy","resample_touch","enable_motion_event_coalescing","deep_press_enabled","palm_rejection_enabled");
        dcDel(sb, "input_native_constants", "enable_outbound_event_resampling");
        dcDel(sb, "input", "com.android.input.flags.enable_motion_predictor","com.android.input.flags.enable_prediction_pruning_via_jerk_thresholding","com.android.input.flags.enable_input_filter_rust_impl","com.android.input.flags.enable_new_touch_classifier");
        for (String ns : new String[]{"secure","global","system"}) del(sb, ns, "touch_pressure","touch_size","touch_orientation","touch_major_axis","touch_minor_axis");
        del(sb, "secure", "long_press_timeout","multi_press_timeout","touch_slop","tap_duration_enabled","touch_blocking_enabled","tap_duration_threshold","touch_blocking_period","input_dispatch_timeout","game_touch_mode","touch_sampling_rate","touch_sensitivity_mode","speed_mode");
        del(sb, "global", "touch_slop","input_dispatch_timeout","game_driver_mode","high_touch_polling_rate","block_untrusted_touches");
        del(sb, "system", "touch_response_delay","touch_minor_interval","touch_prediction_enabled","high_touch_sensitivity","increase_touch_sensitivity","motion_engine_enabled","input_dispatch_timeout","game_touch_mode","touch_sampling_rate","touch_panel_report_rate","touch_report_rate","min_refresh_rate");
        st(sb, "system", "touch_sensitivity", "0"); st(sb, "system", "sem_enhanced_cpu_responsiveness", "0"); st(sb, "global", "sem_enhanced_cpu_responsiveness", "0");
        add(sb, "cmd power set-fixed-performance-mode-enabled false 2>/dev/null || true");
        st(sb, "global", "disable_window_blurs", "0"); st(sb, "global", "adaptive_battery_management_enabled", "1");
        st(sb, "global", "wifi_scan_always_enabled", "1"); st(sb, "global", "ble_scan_always_enabled", "1");
        appendGamesPerf(sb, ctx, false);
        return wrapAsShExec("/data/local/tmp/tp_reset.sh", sb.toString());
    }

    public static boolean apply() {
        String cmd = buildApplyCommand(null, FixSensCoreLib.P_ULTRA, 120, 50, 0, 200, 500, 0, 0, 0, true, true);
        if (ShizukuManager.isPermissionGranted()) {
            try { TeleportEngine.execShizukuCommand(cmd); writeLog("apply via shizuku done"); return true; }
            catch (Throwable e) { writeLog("apply shizuku error: " + e.getMessage()); return false; }
        }
        if (!hasRoot()) { writeLog("apply failed: no shizuku/root"); return false; }
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"su", "-c", cmd});
            BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
            while (r.readLine() != null) {}
            return p.waitFor() == 0;
        } catch (Exception e) { writeLog("apply exception: " + e.getMessage()); return false; }
    }

    private static void writeLog(String msg) {
        try (FileWriter fw = new FileWriter(LOG_PATH, true)) { fw.write(msg + "\n"); } catch (Exception ignored) {}
    }
    public static String readLog() {
        try {
            File f = new File(LOG_PATH); if (!f.exists()) return "";
            StringBuilder sb = new StringBuilder();
            try (BufferedReader r = new BufferedReader(new FileReader(f))) { String l; while ((l = r.readLine()) != null) sb.append(l).append('\n'); }
            return sb.toString();
        } catch (Exception e) { return ""; }
    }
    public static boolean isApplied() {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"getprop", "debug." + PACKAGE + ".active"});
            BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
            String l = r.readLine(); p.waitFor();
            return "1".equals(l != null ? l.trim() : "");
        } catch (Exception e) { return false; }
    }
}
