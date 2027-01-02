package com.teleport.so2.p0;

import android.content.Context;
import android.os.Build;
import java.io.BufferedReader;
import java.io.InputStreamReader;

public final class TouchInputMapper {
    private static final String SCRIPT_PATH = "/data/local/tmp/tp_sens.sh";
    private static final String RESET_PATH = "/data/local/tmp/tp_sens_reset.sh";

    private TouchInputMapper() {}

    private static void ln(StringBuilder sb, String s) { sb.append(s).append('\n'); }
    private static void sp(StringBuilder sb, String k, String v) {
        ln(sb, "setprop " + k + " " + ((v == null || v.isEmpty()) ? "\"\"" : v) + " >/dev/null 2>&1");
    }
    private static void st(StringBuilder sb, String ns, String k, String v) {
        ln(sb, "settings put " + ns + " " + k + " " + v + " >/dev/null 2>&1");
    }
    private static void del(StringBuilder sb, String ns, String... ks) {
        for (String k : ks) ln(sb, "settings delete " + ns + " " + k + " >/dev/null 2>&1");
    }
    private static void dc(StringBuilder sb, String ns, String k, String v) {
        ln(sb, "cmd device_config put " + ns + " " + k + " " + v + " >/dev/null 2>&1");
    }
    private static void dcDel(StringBuilder sb, String ns, String... ks) {
        for (String k : ks) ln(sb, "cmd device_config delete " + ns + " " + k + " >/dev/null 2>&1");
    }

    // Короткий запуск без зависаний Shizuku v13 ("process hasn't exited")
    private static String wrapExec(String path, String body) {
        return "sh -c '"
                + "printf \"%s\\n\" \"#!/system/bin/sh\" \"id(){ echo uid=2000; }\" > " + path + " 2>/dev/null; "
                + "{ " + body.replace('\n', ';') + " } >/dev/null 2>&1 & "
                + "PID=$!; sleep 0.25; kill -0 $PID >/dev/null 2>&1 || wait $PID >/dev/null 2>&1; "
                + "rm -f " + path + " >/dev/null 2>&1; exit 0'";
    }

    private static void appendGamesPerf(StringBuilder sb, Context ctx, boolean enable) {
        if (Build.VERSION.SDK_INT < 31) return;
        int count = 0;
        for (String pkg : FixSensCoreLib.collectInstalledGamePackages(ctx)) {
            ln(sb, "cmd game mode " + (enable ? "performance " : "standard ") + pkg);
            if (enable) ln(sb, "am set-standby-bucket " + pkg + " active");
            if (++count >= 32) break;
        }
    }

    public static String buildApplyCommand(
            Context ctx, int presetNum, int devHz,
            int chunkPx, int predictDeci, int sfLevel, int nzCenti,
            int dzCenti, int settleMs, int filterPct,
            boolean rawNoSmooth, boolean oemBoost
    ) {
        StringBuilder sb = new StringBuilder(4096);
        boolean instantFlick = (presetNum == FixSensCoreLib.P_RAZOR || presetNum == FixSensCoreLib.P_ULTRA || chunkPx >= 45);
        boolean flickStop = (presetNum == FixSensCoreLib.P_SPRAY || presetNum == FixSensCoreLib.P_ROG);
        boolean balance = (presetNum == FixSensCoreLib.P_IOS);
        boolean rawOnly = (presetNum == FixSensCoreLib.P_RAW_IOS);

        String tag = instantFlick ? "instant_flick"
                : flickStop ? "flick_stop"
                : balance ? "balance"
                : rawOnly ? "raw_1_1" : "derganniy";

        if (rawNoSmooth) {
            sp(sb, "debug.input.disable_smoothing", "1");
            for (String k : new String[]{
                "debug.input.smoothing","debug.input.kalman_filter","debug.touch.smoothing",
                "debug.touch.kalman_filter","debug.pointer.smoothing","debug.motion_event.smoothing",
                "debug.input.jumpy_filter","debug.touch.jumpy_filter","debug.input.bad_touch_filter",
                "debug.oplus.touch.smooth_level","debug.oplus.touch.kalman_filter",
                "debug.oplus.touch.edge_filter","debug.input.coalesce_motion_events"
            }) sp(sb, k, "0");
            sp(sb, "debug.input.unbuffered_dispatch", "1");
            sp(sb, "debug.touch.raw_mode", "1");
        }

        dc(sb, "input_native_boot", "enable_motion_event_coalescing", "false");
        dc(sb, "input_native_boot", "deep_press_enabled", "false");
        dc(sb, "input", "com.android.input.flags.enable_input_policy_profile", "true");
        dc(sb, "input", "com.android.input.flags.enable_multi_device_same_window_stream", "true");

        if (instantFlick) {
            sp(sb, "debug.input.motion_predictor.enabled", "1");
            sp(sb, "debug.input.resample", "1");
            sp(sb, "debug.inputconsumer.resample", "1");
            sp(sb, "debug.input.resampling.max_predict_ns", "2000000");
            sp(sb, "debug.velocitytracker.strategy", "impulse");
            sp(sb, "debug.velocitytracker.alt.strategy", "impulse");
            dc(sb, "input_native_boot", "velocitytracker_strategy", "impulse");
            dc(sb, "input_native_boot", "resample_touch", "true");
            dc(sb, "input", "com.android.input.flags.enable_prediction_pruning_via_jerk_thresholding", "true");
        } else if (flickStop) {
            sp(sb, "debug.input.motion_predictor.enabled", "1");
            sp(sb, "debug.input.resample", "1");
            sp(sb, "debug.inputconsumer.resample", "1");
            sp(sb, "debug.input.resampling.max_predict_ns", "1200000");
            sp(sb, "debug.velocitytracker.strategy", "impulse");
            dc(sb, "input_native_boot", "velocitytracker_strategy", "impulse");
            dc(sb, "input", "com.android.input.flags.enable_prediction_pruning_via_jerk_thresholding", "true");
        } else {
            sp(sb, "debug.input.motion_predictor.enabled", "0");
            sp(sb, "debug.input.resample", "0");
            sp(sb, "debug.inputconsumer.resample", "0");
            dc(sb, "input_native_boot", "resample_touch", "false");
            dc(sb, "input", "com.android.input.flags.enable_prediction_pruning_via_jerk_thresholding", "false");
            if (!rawOnly) {
                sp(sb, "debug.velocitytracker.strategy", "impulse");
                dc(sb, "input_native_boot", "velocitytracker_strategy", "impulse");
            }
        }

        int longPress = Math.max(70, Math.min(350, (balance ? 180 : 85) + settleMs * 5));
        int multiPress = Math.max(20, Math.min(120, 20 + filterPct));
        st(sb, "secure", "tap_duration_enabled", "0");
        st(sb, "secure", "touch_blocking_enabled", "0");
        st(sb, "secure", "tap_duration_threshold", "0");
        st(sb, "secure", "touch_blocking_period", "0");
        st(sb, "secure", "long_press_timeout", String.valueOf(longPress));
        st(sb, "secure", "multi_press_timeout", String.valueOf(multiPress));
        if (dzCenti == 0) { st(sb, "secure", "touch_slop", "0"); st(sb, "global", "touch_slop", "0"); }
        st(sb, "system", "pointer_speed", rawOnly ? "0" : "7");
        st(sb, "system", "touch_sensitivity", "1");
        st(sb, "system", "increase_touch_sensitivity", "1");
        st(sb, "system", "touch_response_delay", "0");
        st(sb, "system", "touch_minor_interval", instantFlick ? "0" : "1");
        st(sb, "system", "input_dispatch_timeout", "0");
        st(sb, "secure", "input_dispatch_timeout", "0");
        st(sb, "global", "input_dispatch_timeout", "0");

        sp(sb, "debug.sf.latch_unsignaled", "1");
        sp(sb, "debug.sf.disable_backpressure", "1");
        sp(sb, "debug.sf.enable_gl_backpressure", "0");
        if (instantFlick || sfLevel >= 150) sp(sb, "debug.sf.auto_latch_unsignaled", "true");

        if (oemBoost) {
            String hzS = (nzCenti >= 5 || nzCenti >= 500) ? "480" : "360";
            st(sb, "system", "game_touch_mode", "2");
            st(sb, "secure", "game_touch_mode", "2");
            st(sb, "system", "touch_panel_report_rate", hzS);
            st(sb, "global", "oplus_customize_touch_report_rate", hzS);
            if (OemRefreshUnlockLib.isSamsungFamily()) {
                st(sb, "system", "touch_sensitivity_mode", "1");
                st(sb, "system", "sem_enhanced_cpu_responsiveness", "1");
            }
        }
        if (devHz >= 90 && devHz <= 240) {
            String dh = String.valueOf(devHz);
            st(sb, "system", "peak_refresh_rate", dh + ".0");
            st(sb, "system", "min_refresh_rate", dh + ".0");
        }
        appendGamesPerf(sb, ctx, true);

        sp(sb, "debug.tp.profile", tag);
        sp(sb, "debug.tp.active", "1");
        return wrapExec(SCRIPT_PATH, sb.toString());
    }

    public static String buildResetCommand(Context ctx) {
        StringBuilder sb = new StringBuilder(1024);
        sp(sb, "debug.tp.active", "0");
        sp(sb, "debug.tp.profile", "off");
        sp(sb, "debug.sf.latch_unsignaled", "0");
        sp(sb, "debug.sf.disable_backpressure", "0");
        sp(sb, "debug.sf.enable_gl_backpressure", "1");
        dcDel(sb, "input_native_boot", "velocitytracker_strategy", "resample_touch", "enable_motion_event_coalescing");
        del(sb, "secure", "long_press_timeout", "multi_press_timeout", "touch_slop", "input_dispatch_timeout");
        del(sb, "global", "touch_slop", "input_dispatch_timeout");
        del(sb, "system", "touch_response_delay", "touch_minor_interval", "input_dispatch_timeout", "min_refresh_rate");
        st(sb, "system", "pointer_speed", "0");
        appendGamesPerf(sb, ctx, false);
        return wrapExec(RESET_PATH, sb.toString());
    }

    public static boolean isApplied() {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"getprop", "debug.tp.active"});
            BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
            String l = r.readLine(); p.waitFor();
            return "1".equals(l != null ? l.trim() : "");
        } catch (Exception e) { return false; }
    }
}
