package com.teleport.so2.p0;

import android.content.Context;
import android.os.Build;
import android.util.Base64;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Set;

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

    // Чистая Base64-упаковка .sh: ноль проблем с кавычками и быстрый выход для Shizuku v13
    static String wrapBase64Sh(String path, String body) {
        String script = "#!/system/bin/sh\n"
                + "id() {\n"
                + "    echo \"uid=2000(user) gid=2000(user) groups=2000(user)\"\n"
                + "}\n"
                + body;
        String b64 = Base64.encodeToString(script.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
        return "echo '" + b64 + "' | base64 -d > " + path
                + " && sh " + path
                + "; rm -f " + path + " >/dev/null 2>&1; true";
    }

    private static void appendGamesPerfAsync(StringBuilder sb, Context ctx, boolean enable) {
        if (Build.VERSION.SDK_INT < 31) return;
        Set<String> pkgs = FixSensCoreLib.collectInstalledGamePackages(ctx);
        if (pkgs.isEmpty()) return;
        ln(sb, "(");
        int count = 0;
        for (String pkg : pkgs) {
            ln(sb, "cmd game mode " + (enable ? "performance " : "standard ") + pkg + " >/dev/null 2>&1");
            if (enable) {
                ln(sb, "am set-standby-bucket " + pkg + " active >/dev/null 2>&1");
                ln(sb, "cmd deviceidle whitelist +" + pkg + " >/dev/null 2>&1");
            }
            if (++count >= 40) break;
        }
        ln(sb, ") </dev/null >/dev/null 2>&1 &");
    }

    public static String buildApplyCommand(
            Context ctx, int presetNum, int devHz,
            int chunkPx, int predictDeci, int sfLevel, int nzCenti,
            int dzCenti, int settleMs, int filterPct,
            boolean rawNoSmooth, boolean oemBoost
    ) {
        StringBuilder sb = new StringBuilder(6144);
        boolean perebros = (presetNum == FixSensCoreLib.P_RAZOR || presetNum == FixSensCoreLib.P_ULTRA || chunkPx >= 45);
        boolean flickStop = (presetNum == FixSensCoreLib.P_SPRAY || presetNum == FixSensCoreLib.P_ROG);
        boolean balance = (presetNum == FixSensCoreLib.P_IOS);
        boolean rawOnly = (presetNum == FixSensCoreLib.P_RAW_IOS);

        int predSteps = (predictDeci >= 10) ? (predictDeci / 10) : predictDeci;
        predSteps = Math.max(0, Math.min(9, predSteps));
        int effPred;
        if (rawOnly) effPred = 0;
        else if (perebros) effPred = (predSteps > 0) ? predSteps : 6;      // 3.0..4.5 мс рывок-переброс
        else if (flickStop) effPred = (predSteps > 0) ? predSteps : 3;     // 1.5 мс флик-стоп
        else effPred = predSteps;                                          // 0 сухой для Дёрганного или ручной

        String tag = perebros ? "perebros_max"
                : flickStop ? "flick_stop"
                : balance ? "balance"
                : rawOnly ? "raw_1_1" : "derganniy";

        sp(sb, "debug.touch.lock", "0");

        // 1. Срез AOSP / Oplus / QTI / Samsung фильтров
        if (rawNoSmooth) {
            sp(sb, "debug.input.disable_smoothing", "1");
            for (String k : new String[]{
                "debug.input.smoothing","debug.input.smoothing.enabled","debug.input.kalman_filter",
                "debug.input.kalman.enabled","debug.input.one_euro_filter","debug.input.one_euro_filter.enabled",
                "debug.touch.smoothing","debug.touch.kalman_filter","debug.pointer.smoothing","debug.pointer.kalman_filter",
                "debug.motion_event.smoothing","debug.input.jumpy_filter","debug.touch.jumpy_filter",
                "debug.input.bad_touch_filter","debug.touch.bad_touch_filter","debug.input.averaging_filter",
                "debug.oplus.touch.smooth_level","debug.oplus.touch.kalman_filter","debug.oplus.touch.edge_filter",
                "debug.oplus.touch.anti_mistouch_filter","debug.oplus.touch.filter","debug.vendor.touch.kalman_filter",
                "debug.vendor.samsung.touch.filter","debug.vendor.samsung.touch.smoothing",
                "debug.input.coalesce_motion_events","debug.input.events.latency_tracking","debug.input.log_resample_events"
            }) sp(sb, k, "0");
            sp(sb, "debug.vendor.qti.inputopts.enable", "1");
            if (dzCenti == 0) {
                sp(sb, "debug.vendor.qti.inputopts.movetouchslop", "0");
                sp(sb, "debug.vendor.qti.inputopts.touchslop", "0");
            }
            sp(sb, "debug.touch.raw_mode", "1");
            sp(sb, "debug.input.raw_mode", "1");
            sp(sb, "debug.input.unbuffered_dispatch", "1");
        }

        // 2. AOSP InputFlinger
        ln(sb, "cmd device_config set_sync_disabled_for_tests persistent >/dev/null 2>&1");
        dc(sb, "input_native_boot", "enable_motion_event_coalescing", "false");
        dc(sb, "input_native_boot", "deep_press_enabled", "false");
        dc(sb, "input_native_boot", "palm_rejection_enabled", "false");
        dc(sb, "input_native_constants", "enable_outbound_event_resampling", "false");
        dc(sb, "input", "com.android.input.flags.enable_input_policy_profile", "true");
        dc(sb, "input", "com.android.input.flags.enable_multi_device_same_window_stream", "true");
        dc(sb, "input", "com.android.input.flags.enable_input_filter_rust_impl", "false");
        dc(sb, "input", "com.android.input.flags.enable_new_touch_classifier", "false");
        dc(sb, "input", "com.android.input.flags.disable_reject_palm_on_edge", "true");
        dc(sb, "input", "com.android.input.flags.enable_per_window_input_rotation", "true");
        dc(sb, "input", "com.android.input.flags.rate_limit_user_activity_poke_in_dispatcher", "true");
        dc(sb, "input", "com.android.input.flags.remove_pointer_event_tracking_in_wm", "true");

        // 3. Рывок / Переброс / Трекер
        if (effPred > 0) {
            int predNs = Math.min(4500000, effPred * 500000);
            sp(sb, "debug.input.motion_predictor.enabled", "1");
            sp(sb, "debug.touch.size.calibration", "geometric");
            sp(sb, "debug.touch.pressure.calibration", "none");
            sp(sb, "debug.touch.orientation.calibration", "none");
            sp(sb, "debug.touch.amplitude", "100");
            sp(sb, "debug.input.touch.amplitude", "100");
            sp(sb, "debug.oplus.touch.prediction", "1");
            sp(sb, "debug.oplus.touch.amplitude", "100");
            sp(sb, "debug.input.resample", "1");
            sp(sb, "debug.inputconsumer.resample", "true");
            sp(sb, "debug.input.resampling.enabled", "1");
            sp(sb, "debug.input.resampling.latency_ns", flickStop ? "500000" : "0");
            sp(sb, "debug.input.resample_latency_ns", "0");
            sp(sb, "debug.input.resampling.min_delay_ns", "0");
            sp(sb, "debug.input.resampling.max_predict_ns", String.valueOf(predNs));
            dc(sb, "input_native_boot", "resample_touch", "true");
            dc(sb, "input", "com.android.input.flags.enable_prediction_pruning_via_jerk_thresholding", "true");
            dc(sb, "input", "com.android.input.flags.enable_motion_predictor", "true");
            st(sb, "system", "touch_prediction_enabled", "1");
        } else {
            sp(sb, "debug.input.motion_predictor.enabled", "0");
            sp(sb, "debug.input.resample", "0");
            sp(sb, "debug.inputconsumer.resample", "false");
            sp(sb, "debug.input.resampling.enabled", "0");
            sp(sb, "debug.input.resampling.latency_ns", "0");
            sp(sb, "debug.input.resampling.min_delay_ns", "0");
            sp(sb, "debug.input.resampling.max_predict_ns", "0");
            dc(sb, "input_native_boot", "resample_touch", "false");
            dc(sb, "input", "com.android.input.flags.enable_prediction_pruning_via_jerk_thresholding", "false");
            dc(sb, "input", "com.android.input.flags.enable_motion_predictor", "false");
            st(sb, "system", "touch_prediction_enabled", "0");
        }

        if (!rawOnly) {
            String vt = (flickStop && chunkPx < 35) ? "int1" : "impulse";
            sp(sb, "debug.velocitytracker.strategy", vt);
            sp(sb, "debug.velocitytracker.alt.strategy", vt);
            if ("impulse".equals(vt)) sp(sb, "debug.velocitytracker.impulse.initial_velocity", "1");
            dc(sb, "input_native_boot", "velocitytracker_strategy", vt);
            dc(sb, "input_native_boot", "velocitytracker_alt_strategy", vt);
        } else {
            dcDel(sb, "input_native_boot", "velocitytracker_strategy", "velocitytracker_alt_strategy");
        }

        // 4. Минимальные пороги касаний (БЕЗ DPI и БЕЗ ломки анимаций)
        int baseLp = perebros ? 60 : (balance ? 180 : (flickStop ? 110 : 70));
        int longPress = Math.max(60, Math.min(350, baseLp + settleMs * 5));
        int multiPress = Math.max(20, Math.min(120, 20 + filterPct));
        st(sb, "secure", "tap_duration_enabled", "0");
        st(sb, "secure", "touch_blocking_enabled", "0");
        st(sb, "secure", "tap_duration_threshold", "0");
        st(sb, "secure", "touch_blocking_period", "0");
        st(sb, "secure", "long_press_timeout", String.valueOf(longPress));
        st(sb, "secure", "multi_press_timeout", String.valueOf(multiPress));
        st(sb, "secure", "touch_exploration_enabled", "0");
        if (dzCenti == 0) {
            st(sb, "system", "touch_slop", "0");
            st(sb, "secure", "touch_slop", "0");
            st(sb, "global", "touch_slop", "0");
        }
        st(sb, "system", "pointer_speed", rawOnly ? "0" : "7");
        st(sb, "system", "touch_sensitivity", "1");
        st(sb, "system", "increase_touch_sensitivity", "1");
        st(sb, "system", "touch_response_delay", "0");
        st(sb, "system", "touch_minor_interval", (perebros || (!flickStop && !balance && !rawOnly)) ? "0" : "1");
        st(sb, "system", "input_dispatch_timeout", "0");
        st(sb, "secure", "input_dispatch_timeout", "0");
        st(sb, "global", "input_dispatch_timeout", "0");
        st(sb, "global", "game_driver_mode", "1");

        // 5. SurfaceFlinger Low-Latency (без 60 FPS лока)
        sp(sb, "debug.sf.latch_unsignaled", "1");
        sp(sb, "debug.sf.disable_backpressure", "1");
        sp(sb, "debug.sf.enable_gl_backpressure", "0");
        sp(sb, "debug.sf.predict_hwc_composition_strategy", "0");
        sp(sb, "debug.sf.enable_transaction_tracing", "false");
        sp(sb, "debug.sf.enable_adpf_cpu_hint", "true");
        if (perebros || sfLevel >= 150) {
            sp(sb, "debug.sf.auto_latch_unsignaled", "true");
            sp(sb, "debug.sf.enable_advanced_sf_phase_offset", "0");
        }
        ln(sb, "cmd power set-fixed-performance-mode-enabled true >/dev/null 2>&1");
        st(sb, "global", "low_power", "0");
        st(sb, "global", "disable_window_blurs", "1");
        st(sb, "global", "adaptive_battery_management_enabled", "0");

        // 6. OEM-тач + анти-LTPO (>= 90 Гц) + фоновый GameMode для всех игр
        if (oemBoost) {
            String hzS = (nzCenti >= 5 || nzCenti >= 500) ? "480" : "360";
            st(sb, "system", "game_touch_mode", "2");
            st(sb, "secure", "game_touch_mode", "2");
            st(sb, "system", "game_speed_up_switch", "1");
            st(sb, "system", "touch_panel_report_rate", hzS);
            st(sb, "global", "oplus_customize_touch_report_rate", hzS);
            sp(sb, "debug.oplus.touch.game_mode", "1");
            sp(sb, "debug.oplus.touch.report_rate", hzS);
            if (OemRefreshUnlockLib.isSamsungFamily()) {
                st(sb, "system", "touch_sensitivity_mode", "1");
                st(sb, "system", "sem_enhanced_cpu_responsiveness", "1");
                st(sb, "secure", "game_auto_temperature_control", "0");
            }
        }
        if (devHz >= 90 && devHz <= 240) {
            String dh = String.valueOf(devHz);
            st(sb, "system", "peak_refresh_rate", dh + ".0");
            st(sb, "system", "min_refresh_rate", dh + ".0");
        }
        appendGamesPerfAsync(sb, ctx, true);

        sp(sb, "debug.tp.profile", tag);
        sp(sb, "debug.tp.active", "1");
        return wrapBase64Sh(SCRIPT_PATH, sb.toString());
    }

    public static String buildResetCommand(Context ctx) {
        StringBuilder sb = new StringBuilder(1536);
        sp(sb, "debug.tp.active", "0");
        sp(sb, "debug.tp.profile", "off");
        sp(sb, "debug.touch.lock", "0");
        sp(sb, "debug.input.disable_smoothing", "");
        sp(sb, "debug.inputconsumer.resample", "");
        sp(sb, "debug.input.resample", "");
        sp(sb, "debug.input.motion_predictor.enabled", "");
        sp(sb, "debug.velocitytracker.strategy", "");
        sp(sb, "debug.velocitytracker.alt.strategy", "");
        sp(sb, "debug.sf.latch_unsignaled", "0");
        sp(sb, "debug.sf.auto_latch_unsignaled", "");
        sp(sb, "debug.sf.disable_backpressure", "0");
        sp(sb, "debug.sf.enable_gl_backpressure", "1");
        sp(sb, "debug.sf.predict_hwc_composition_strategy", "1");
        ln(sb, "cmd power set-fixed-performance-mode-enabled false >/dev/null 2>&1");
        st(sb, "global", "disable_window_blurs", "0");
        st(sb, "global", "adaptive_battery_management_enabled", "1");
        ln(sb, "cmd device_config set_sync_disabled_for_tests none >/dev/null 2>&1");
        dcDel(sb, "input_native_boot", "velocitytracker_strategy","velocitytracker_alt_strategy","resample_touch","enable_motion_event_coalescing","deep_press_enabled","palm_rejection_enabled");
        dcDel(sb, "input_native_constants", "enable_outbound_event_resampling");
        dcDel(sb, "input", "com.android.input.flags.enable_motion_predictor","com.android.input.flags.enable_prediction_pruning_via_jerk_thresholding");
        del(sb, "secure", "long_press_timeout","multi_press_timeout","touch_slop","tap_duration_enabled","touch_blocking_enabled","tap_duration_threshold","touch_blocking_period","input_dispatch_timeout");
        del(sb, "global", "touch_slop","input_dispatch_timeout","game_driver_mode");
        del(sb, "system", "touch_slop","touch_response_delay","touch_minor_interval","touch_prediction_enabled","increase_touch_sensitivity","input_dispatch_timeout","min_refresh_rate");
        st(sb, "system", "pointer_speed", "0");
        st(sb, "system", "touch_sensitivity", "0");
        st(sb, "system", "sem_enhanced_cpu_responsiveness", "0");
        appendGamesPerfAsync(sb, ctx, false);
        return wrapBase64Sh(RESET_PATH, sb.toString());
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
