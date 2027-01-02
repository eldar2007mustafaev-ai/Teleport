package com.teleport.so2.p0;

import android.content.Context;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;

/**
 * Чистый Java + SH движок сенсы (без демона, без DPI, без ломки анимаций).
 * Перед применением КАЖДОГО профиля выполняется полный атомарный сброс,
 * чтобы конфиги никогда не накладывались друг на друга.
 */
public final class SensShProfiles {
    public static final int PROFILE_STOCK = 0;
    public static final int PROFILE_RAW = 1;
    public static final int PROFILE_SPRAY = 2;
    public static final int PROFILE_SHARP = 3;
    public static final int PROFILE_FLICK_MAX = 4;
    public static final int PROFILE_CUSTOM = 5;

    // Совместимость со старыми вызовами
    public static final String MODE_GREEN_SHARP = "sharp";
    public static final String MODE_GREEN_PREDICT = "flick";
    public static final String MODE_YELLOW_DEBUG = "flick";
    public static final String MODE_GREEN_STOCK = "stock";

    private SensShProfiles() {}

    public static String buildCommand(Context ctx, String mode) {
        return buildCommand(ctx, mode, 25, 48);
    }

    public static String buildCommand(Context ctx, String mode, int predictDeci, int chunkPx) {
        String m = mode == null ? "" : mode.trim().toLowerCase(Locale.US);
        if (m.contains("stock") || m.contains("clean") || m.contains("сток")) {
            return buildPresetCommand(ctx, PROFILE_STOCK, 120, 0, 0, false);
        }
        if (m.contains("raw")) {
            return buildPresetCommand(ctx, PROFILE_RAW, 240, 0, 0, false);
        }
        if (m.contains("spray") || m.contains("ctrl") || m.contains("спрей")) {
            return buildPresetCommand(ctx, PROFILE_SPRAY, 360, 25, 0, true);
        }
        if (m.contains("predict") || m.contains("flick") || m.contains("yellow") || m.contains("debug") || m.contains("дерг") || m.contains("дёрг")) {
            return buildPresetCommand(ctx, PROFILE_FLICK_MAX, 480, Math.max(48, chunkPx), Math.max(30, predictDeci), true);
        }
        return buildPresetCommand(ctx, PROFILE_SHARP, 480, Math.max(40, chunkPx), 0, true);
    }

    public static String buildPresetCommand(
            Context ctx,
            int profile,
            int devHz,
            int chunkPx,
            int predictDeci,
            boolean oemTouch
    ) {
        StringBuilder sb = new StringBuilder(4096);
        sb.append("#!/system/bin/sh\n");

        // 1. ОБЯЗАТЕЛЬНЫЙ АТОМАРНЫЙ СБРОС ПРОШЛОГО КОНФИГА (никакого наложения!)
        appendAtomicReset(sb);

        if (profile == PROFILE_STOCK) {
            sb.append("cmd looper_stats enable >/dev/null 2>&1\n");
            return wrapInline(sb.toString());
        }

        // 2. Общая чистая база: убираем сглаживание, Калмана, склейку пакетов и мёртвые зоны краёв
        sb.append("sp() { setprop \"$1\" \"$2\" >/dev/null 2>&1; }\n");
        sb.append("sp debug.input.disable_smoothing 1\n");
        sb.append("sp debug.input.smoothing 0\n");
        sb.append("sp debug.input.smoothing.enabled 0\n");
        sb.append("sp debug.input.kalman_filter 0\n");
        sb.append("sp debug.input.kalman.enabled 0\n");
        sb.append("sp debug.input.one_euro_filter 0\n");
        sb.append("sp debug.touch.smoothing 0\n");
        sb.append("sp debug.touch.kalman_filter 0\n");
        sb.append("sp debug.pointer.smoothing 0\n");
        sb.append("sp debug.pointer.kalman_filter 0\n");
        sb.append("sp debug.motion_event.smoothing 0\n");
        sb.append("sp debug.oplus.touch.smooth_level 0\n");
        sb.append("sp debug.oplus.touch.kalman_filter 0\n");
        sb.append("sp debug.oplus.touch.edge_filter 0\n");
        sb.append("sp debug.oplus.touch.anti_mistouch_filter 0\n");
        sb.append("sp debug.vendor.touch.kalman_filter 0\n");
        sb.append("sp debug.input.coalesce_motion_events 0\n");
        sb.append("sp debug.input.unbuffered_dispatch 1\n");
        sb.append("sp debug.input.events.latency_tracking 0\n");
        sb.append("sp debug.touch.pressure.calibration none\n");
        sb.append("sp debug.touch.orientation.calibration none\n");

        sb.append("cmd device_config put input_native_boot enable_motion_event_coalescing false >/dev/null 2>&1\n");
        sb.append("cmd device_config put input_native_boot deep_press_enabled false >/dev/null 2>&1\n");
        sb.append("cmd device_config put input com.android.input.flags.enable_input_policy_profile true >/dev/null 2>&1\n");
        sb.append("cmd device_config put input com.android.input.flags.enable_multi_device_same_window_stream true >/dev/null 2>&1\n");
        sb.append("cmd device_config put input com.android.input.flags.disable_reject_palm_on_edge true >/dev/null 2>&1\n");
        sb.append("cmd device_config put input com.android.input.flags.remove_pointer_event_tracking_in_wm true >/dev/null 2>&1\n");
        sb.append("cmd device_config put input com.android.input.flags.enable_input_filter_rust_impl false >/dev/null 2>&1\n");
        sb.append("cmd device_config put input com.android.input.flags.enable_new_touch_classifier false >/dev/null 2>&1\n");
        sb.append("cmd looper_stats disable >/dev/null 2>&1\n");

        sb.append("settings put secure tap_duration_threshold 0 >/dev/null 2>&1\n");
        sb.append("settings put secure touch_blocking_period 0 >/dev/null 2>&1\n");
        sb.append("settings put secure back_gesture_inset_scale_left 0 >/dev/null 2>&1\n");
        sb.append("settings put secure back_gesture_inset_scale_right 0 >/dev/null 2>&1\n");
        sb.append("settings put secure gesture_mistouch_prevention_enable 0 >/dev/null 2>&1\n");
        sb.append("settings put secure gesture_mistouch_in_game_mode 0 >/dev/null 2>&1\n");
        sb.append("settings put secure touch_exploration_enabled 0 >/dev/null 2>&1\n");
        sb.append("settings put secure accessibility_interactive_ui_timeout_ms 0 >/dev/null 2>&1\n");
        sb.append("settings put secure accessibility_non_interactive_ui_timeout_ms 0 >/dev/null 2>&1\n");
        sb.append("settings put system touch_response_delay 0 >/dev/null 2>&1\n");
        sb.append("settings put system touch_minor_interval 1 >/dev/null 2>&1\n");
        sb.append("settings put system haptic_feedback_enabled 0 >/dev/null 2>&1\n");

        int rate = devHz >= 360 ? devHz : (profile == PROFILE_RAW ? 240 : (profile == PROFILE_SPRAY ? 360 : 480));

        // 3. Индивидуальная физика каждого профиля
        switch (profile) {
            case PROFILE_RAW: {
                // Сырой линейный 1:1 без ускорения, предикта и подмены трекера
                sb.append("sp debug.input.resample 0\n");
                sb.append("sp debug.inputconsumer.resample 0\n");
                sb.append("sp debug.input.resampling.enabled 0\n");
                sb.append("sp debug.input.motion_predictor.enabled 0\n");
                sb.append("cmd device_config put input_native_boot resample_touch false >/dev/null 2>&1\n");
                sb.append("cmd device_config put input com.android.input.flags.enable_motion_predictor false >/dev/null 2>&1\n");
                sb.append("cmd device_config put input com.android.input.flags.enable_prediction_pruning_via_jerk_thresholding false >/dev/null 2>&1\n");
                sb.append("settings put system pointer_speed 0 >/dev/null 2>&1\n");
                sb.append("settings put system touch_prediction_enabled 0 >/dev/null 2>&1\n");
                sb.append("settings put secure long_press_timeout 180 >/dev/null 2>&1\n");
                sb.append("settings put secure multi_press_timeout 180 >/dev/null 2>&1\n");
                sb.append("settings put system touch_sensitivity_enabled 1 >/dev/null 2>&1\n");
                break;
            }
            case PROFILE_SPRAY: {
                // Спрей · Контроль: стабильная ровная доводка (int1) без рывков
                sb.append("sp debug.velocitytracker.strategy int1\n");
                sb.append("sp debug.velocitytracker.alt.strategy int1\n");
                sb.append("sp debug.input.resample 0\n");
                sb.append("sp debug.inputconsumer.resample 0\n");
                sb.append("sp debug.input.resampling.enabled 0\n");
                sb.append("sp debug.input.motion_predictor.enabled 0\n");
                sb.append("cmd device_config put input_native_boot velocitytracker_strategy int1 >/dev/null 2>&1\n");
                sb.append("cmd device_config put input_native_boot velocitytracker_alt_strategy int1 >/dev/null 2>&1\n");
                sb.append("cmd device_config put input_native_boot resample_touch false >/dev/null 2>&1\n");
                sb.append("cmd device_config put input com.android.input.flags.enable_motion_predictor false >/dev/null 2>&1\n");
                sb.append("cmd device_config put input com.android.input.flags.enable_prediction_pruning_via_jerk_thresholding false >/dev/null 2>&1\n");
                sb.append("settings put system pointer_speed 4 >/dev/null 2>&1\n");
                sb.append("settings put system touch_prediction_enabled 0 >/dev/null 2>&1\n");
                sb.append("settings put secure long_press_timeout 170 >/dev/null 2>&1\n");
                sb.append("settings put secure multi_press_timeout 170 >/dev/null 2>&1\n");
                appendOemBoost(sb, rate);
                break;
            }
            case PROFILE_SHARP: {
                // Срыв · Резкий 1:1: сухой мгновенный старт/стоп на impulse, 0 ресэмплинга, 480 Гц
                sb.append("sp debug.velocitytracker.strategy impulse\n");
                sb.append("sp debug.velocitytracker.alt.strategy impulse\n");
                sb.append("sp debug.velocitytracker.impulse.initial_velocity 1\n");
                sb.append("sp debug.input.resample 0\n");
                sb.append("sp debug.inputconsumer.resample 0\n");
                sb.append("sp debug.input.resampling.enabled 0\n");
                sb.append("sp debug.input.motion_predictor.enabled 0\n");
                sb.append("sp debug.oplus.touch.prediction 0\n");
                sb.append("sp debug.touch.size.calibration none\n");
                sb.append("cmd device_config put input_native_boot velocitytracker_strategy impulse >/dev/null 2>&1\n");
                sb.append("cmd device_config put input_native_boot velocitytracker_alt_strategy impulse >/dev/null 2>&1\n");
                sb.append("cmd device_config put input_native_boot resample_touch false >/dev/null 2>&1\n");
                sb.append("cmd device_config put input com.android.input.flags.enable_motion_predictor false >/dev/null 2>&1\n");
                sb.append("cmd device_config put input com.android.input.flags.enable_prediction_pruning_via_jerk_thresholding false >/dev/null 2>&1\n");
                sb.append("settings put system pointer_speed 7 >/dev/null 2>&1\n");
                sb.append("settings put system touch_prediction_enabled 0 >/dev/null 2>&1\n");
                sb.append("settings put secure long_press_timeout 110 >/dev/null 2>&1\n");
                sb.append("settings put secure multi_press_timeout 110 >/dev/null 2>&1\n");
                appendOemBoost(sb, rate);
                break;
            }
            case PROFILE_FLICK_MAX: {
                // Дёрганный · Резкий / Телепорт: взрывной переброс (impulse + предикция 4.5 мс + отсечка)
                long maxPredNs = Math.max(2500000L, Math.min(6000000L, (long) Math.max(30, predictDeci) * 150000L));
                sb.append("sp debug.velocitytracker.strategy impulse\n");
                sb.append("sp debug.velocitytracker.alt.strategy impulse\n");
                sb.append("sp debug.velocitytracker.impulse.initial_velocity 1\n");
                sb.append("sp debug.touch.size.calibration geometric\n");
                sb.append("sp debug.input.motion_predictor.enabled 1\n");
                sb.append("sp debug.oplus.touch.prediction 1\n");
                sb.append("sp debug.input.resample 1\n");
                sb.append("sp debug.inputconsumer.resample 1\n");
                sb.append("sp debug.input.resampling.enabled 1\n");
                sb.append("sp debug.input.resampling.latency_ns 0\n");
                sb.append("sp debug.input.resample_latency_ns 0\n");
                sb.append("sp debug.input.resampling.min_delay_ns 0\n");
                sb.append("sp debug.input.resampling.max_predict_ns ").append(maxPredNs).append("\n");
                sb.append("cmd device_config put input_native_boot velocitytracker_strategy impulse >/dev/null 2>&1\n");
                sb.append("cmd device_config put input_native_boot velocitytracker_alt_strategy impulse >/dev/null 2>&1\n");
                sb.append("cmd device_config put input_native_boot resample_touch true >/dev/null 2>&1\n");
                sb.append("cmd device_config put input com.android.input.flags.enable_motion_predictor true >/dev/null 2>&1\n");
                sb.append("cmd device_config put input com.android.input.flags.enable_prediction_pruning_via_jerk_thresholding true >/dev/null 2>&1\n");
                sb.append("settings put system pointer_speed 7 >/dev/null 2>&1\n");
                sb.append("settings put system touch_prediction_enabled 1 >/dev/null 2>&1\n");
                sb.append("settings put secure long_press_timeout 100 >/dev/null 2>&1\n");
                sb.append("settings put secure multi_press_timeout 100 >/dev/null 2>&1\n");
                appendOemBoost(sb, rate);
                break;
            }
            case PROFILE_CUSTOM:
            default: {
                // Свой профиль: полностью управляется ползунками (chunkPx = характер, predictDeci = переброс)
                int pSpeed;
                int lpMs;
                if (chunkPx < 15) {
                    pSpeed = 2;
                    lpMs = 180;
                } else if (chunkPx < 35) {
                    sb.append("sp debug.velocitytracker.strategy int1\n");
                    sb.append("sp debug.velocitytracker.alt.strategy int1\n");
                    sb.append("cmd device_config put input_native_boot velocitytracker_strategy int1 >/dev/null 2>&1\n");
                    sb.append("cmd device_config put input_native_boot velocitytracker_alt_strategy int1 >/dev/null 2>&1\n");
                    pSpeed = 4;
                    lpMs = 150;
                } else if (chunkPx < 45) {
                    sb.append("sp debug.velocitytracker.strategy impulse\n");
                    sb.append("sp debug.velocitytracker.alt.strategy impulse\n");
                    sb.append("cmd device_config put input_native_boot velocitytracker_strategy impulse >/dev/null 2>&1\n");
                    sb.append("cmd device_config put input_native_boot velocitytracker_alt_strategy impulse >/dev/null 2>&1\n");
                    pSpeed = 6;
                    lpMs = 120;
                } else {
                    sb.append("sp debug.velocitytracker.strategy impulse\n");
                    sb.append("sp debug.velocitytracker.alt.strategy impulse\n");
                    sb.append("sp debug.velocitytracker.impulse.initial_velocity 1\n");
                    sb.append("cmd device_config put input_native_boot velocitytracker_strategy impulse >/dev/null 2>&1\n");
                    sb.append("cmd device_config put input_native_boot velocitytracker_alt_strategy impulse >/dev/null 2>&1\n");
                    pSpeed = 7;
                    lpMs = 100;
                }

                if (predictDeci > 0) {
                    long maxPredNs = Math.max(1000000L, Math.min(6000000L, (long) predictDeci * 150000L));
                    sb.append("sp debug.touch.size.calibration geometric\n");
                    sb.append("sp debug.input.motion_predictor.enabled 1\n");
                    sb.append("sp debug.oplus.touch.prediction 1\n");
                    sb.append("sp debug.input.resample 1\n");
                    sb.append("sp debug.inputconsumer.resample 1\n");
                    sb.append("sp debug.input.resampling.enabled 1\n");
                    sb.append("sp debug.input.resampling.latency_ns 0\n");
                    sb.append("sp debug.input.resample_latency_ns 0\n");
                    sb.append("sp debug.input.resampling.min_delay_ns 0\n");
                    sb.append("sp debug.input.resampling.max_predict_ns ").append(maxPredNs).append("\n");
                    sb.append("cmd device_config put input_native_boot resample_touch true >/dev/null 2>&1\n");
                    sb.append("cmd device_config put input com.android.input.flags.enable_motion_predictor true >/dev/null 2>&1\n");
                    sb.append("cmd device_config put input com.android.input.flags.enable_prediction_pruning_via_jerk_thresholding true >/dev/null 2>&1\n");
                    sb.append("settings put system touch_prediction_enabled 1 >/dev/null 2>&1\n");
                } else {
                    sb.append("sp debug.input.motion_predictor.enabled 0\n");
                    sb.append("sp debug.oplus.touch.prediction 0\n");
                    sb.append("sp debug.input.resample 0\n");
                    sb.append("sp debug.inputconsumer.resample 0\n");
                    sb.append("sp debug.input.resampling.enabled 0\n");
                    sb.append("cmd device_config put input_native_boot resample_touch false >/dev/null 2>&1\n");
                    sb.append("cmd device_config put input com.android.input.flags.enable_motion_predictor false >/dev/null 2>&1\n");
                    sb.append("cmd device_config put input com.android.input.flags.enable_prediction_pruning_via_jerk_thresholding false >/dev/null 2>&1\n");
                    sb.append("settings put system touch_prediction_enabled 0 >/dev/null 2>&1\n");
                }

                sb.append("settings put system pointer_speed ").append(pSpeed).append(" >/dev/null 2>&1\n");
                sb.append("settings put secure long_press_timeout ").append(lpMs).append(" >/dev/null 2>&1\n");
                sb.append("settings put secure multi_press_timeout ").append(lpMs).append(" >/dev/null 2>&1\n");
                if (oemTouch) {
                    appendOemBoost(sb, Math.max(240, devHz));
                }
                break;
            }
        }

        // 4. Режим производительности Android GameManager для всех шутеров и приваток
        try {
            Set<String> pkgs = FixSensCoreLib.collectInstalledGamePackages(ctx);
            if (pkgs != null) {
                for (String pkg : pkgs) {
                    if (pkg != null && pkg.matches("[a-zA-Z0-9._]{3,120}")) {
                        sb.append("cmd game mode performance ").append(pkg).append(" >/dev/null 2>&1\n");
                    }
                }
            }
        } catch (Throwable ignored) {}

        return wrapInline(sb.toString());
    }

    private static void appendOemBoost(StringBuilder sb, int rate) {
        sb.append("settings put system touch_sensitivity_enabled 1 >/dev/null 2>&1\n");
        sb.append("settings put system sem_enhanced_cpu_responsiveness 1 >/dev/null 2>&1\n");
        sb.append("settings put system enhanced_processing 1 >/dev/null 2>&1\n");
        sb.append("settings put system game_speed_up_switch 1 >/dev/null 2>&1\n");
        sb.append("settings put system game_touch_mode 2 >/dev/null 2>&1\n");
        sb.append("settings put secure game_touch_mode 2 >/dev/null 2>&1\n");
        sb.append("settings put system touch_panel_report_rate ").append(rate).append(" >/dev/null 2>&1\n");
        sb.append("settings put global oplus_customize_touch_report_rate ").append(rate).append(" >/dev/null 2>&1\n");
        sb.append("settings put global game_driver_mode 1 >/dev/null 2>&1\n");
        sb.append("sp debug.oplus.touch.game_mode 1\n");
        sb.append("sp debug.oplus.touch.report_rate ").append(rate).append("\n");
    }

    private static void appendAtomicReset(StringBuilder sb) {
        sb.append("pkill -9 -f touch_relay >/dev/null 2>&1\n");
        sb.append("pkill -9 -f teleport_relay >/dev/null 2>&1\n");
        sb.append("rm -rf /data/local/tmp/tp_* /data/local/tmp/touch_input_mapper* /data/local/tmp/touch_relay* /data/local/tmp/teleport_relay* >/dev/null 2>&1\n");
        sb.append("cmd device_config set_sync_disabled_for_tests none >/dev/null 2>&1\n");
        sb.append("for k in velocitytracker_strategy velocitytracker_alt_strategy resample_touch enable_motion_event_coalescing deep_press_enabled enable_motion_predictor; do\n");
        sb.append("  cmd device_config delete input_native_boot \"$k\" >/dev/null 2>&1\n");
        sb.append("done\n");
        sb.append("for f in enable_prediction_pruning_via_jerk_thresholding enable_input_policy_profile enable_multi_device_same_window_stream enable_input_filter_rust_impl enable_motion_predictor enable_new_touch_classifier disable_reject_palm_on_edge remove_pointer_event_tracking_in_wm; do\n");
        sb.append("  cmd device_config delete input \"com.android.input.flags.$f\" >/dev/null 2>&1\n");
        sb.append("done\n");
        sb.append("for k in touch_slop input_dispatch_timeout block_untrusted_touches tap_duration_threshold touch_blocking_period back_gesture_inset_scale_left back_gesture_inset_scale_right gesture_mistouch_prevention_enable gesture_mistouch_in_game_mode; do\n");
        sb.append("  settings delete secure \"$k\" >/dev/null 2>&1\n");
        sb.append("  settings delete global \"$k\" >/dev/null 2>&1\n");
        sb.append("  settings delete system \"$k\" >/dev/null 2>&1\n");
        sb.append("done\n");
        sb.append("for k in touch_response_delay touch_minor_interval touch_prediction_enabled game_touch_mode touch_panel_report_rate oplus_customize_touch_report_rate game_driver_mode game_speed_up_switch; do\n");
        sb.append("  settings delete system \"$k\" >/dev/null 2>&1\n");
        sb.append("  settings delete secure \"$k\" >/dev/null 2>&1\n");
        sb.append("  settings delete global \"$k\" >/dev/null 2>&1\n");
        sb.append("done\n");
        sb.append("settings put system pointer_speed 0 >/dev/null 2>&1\n");
        sb.append("settings put secure long_press_timeout 400 >/dev/null 2>&1\n");
        sb.append("settings put secure multi_press_timeout 300 >/dev/null 2>&1\n");
        sb.append("for p in debug.tp.active debug.touch.lock debug.input.disable_smoothing debug.input.smoothing debug.input.smoothing.enabled debug.input.kalman_filter debug.input.kalman.enabled debug.input.one_euro_filter debug.touch.smoothing debug.touch.kalman_filter debug.pointer.smoothing debug.pointer.kalman_filter debug.motion_event.smoothing debug.oplus.touch.smooth_level debug.oplus.touch.kalman_filter debug.oplus.touch.edge_filter debug.oplus.touch.anti_mistouch_filter debug.oplus.touch.game_mode debug.oplus.touch.report_rate debug.oplus.touch.prediction debug.vendor.touch.kalman_filter debug.input.coalesce_motion_events debug.input.unbuffered_dispatch debug.input.events.latency_tracking debug.velocitytracker.strategy debug.velocitytracker.alt.strategy debug.velocitytracker.impulse.initial_velocity debug.input.motion_predictor.enabled debug.input.resample debug.inputconsumer.resample debug.input.resampling.enabled debug.input.resampling.latency_ns debug.input.resample_latency_ns debug.input.resampling.min_delay_ns debug.input.resampling.max_predict_ns debug.touch.size.calibration debug.touch.pressure.calibration debug.touch.orientation.calibration; do\n");
        sb.append("  setprop \"$p\" \"\" >/dev/null 2>&1\n");
        sb.append("done\n");
    }

    public static String buildResetCommand() {
        return buildPresetCommand(null, PROFILE_STOCK, 120, 0, 0, false);
    }

    public static String buildWardenCleanCommand() {
        return buildResetCommand();
    }

    private static String wrapInline(String script) {
        String b64 = Base64.encodeToString(script.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
        return "echo '" + b64 + "' | base64 -d | sh";
    }
}
