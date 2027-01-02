package com.teleport.so2.p0;

import android.content.Context;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.util.Set;

/**
 * Профили сенсы через SH (без создания файлов в /data/local/tmp):
 * - green_sharp   : Максимально резкий чистый SH (Зелёный траст, без debug.*)
 * - green_predict : Резкий флик + предсказание ввода (Зелёный траст)
 * - yellow_debug  : Дёрганный / Godmode SH с форсированным impulse+debug.* (Жёлтый траст)
 * - green_stock   : Полная очистка всех триггеров для Warden (Зелёный сток)
 */
public final class SensShProfiles {
    public static final String MODE_GREEN_SHARP = "green_sharp";
    public static final String MODE_GREEN_PREDICT = "green_predict";
    public static final String MODE_YELLOW_DEBUG = "yellow_debug";
    public static final String MODE_GREEN_STOCK = "green_stock";

    private SensShProfiles() {}

    public static String buildCommand(Context ctx, String mode) {
        return buildCommand(ctx, mode, 25, 48);
    }

    public static String buildCommand(Context ctx, String mode, int predictDeci, int chunkPx) {
        String m = (mode == null || mode.trim().isEmpty()) ? MODE_GREEN_SHARP : mode.trim().toLowerCase();
        if (MODE_GREEN_STOCK.equals(m) || m.contains("stock") || m.contains("сток")) {
            return buildWardenCleanCommand();
        }
        boolean predict = MODE_GREEN_PREDICT.equals(m) || m.contains("predict") || predictDeci >= 15;
        boolean debugSh = MODE_YELLOW_DEBUG.equals(m) || m.contains("yellow") || m.contains("debug") || m.contains("дерг") || m.contains("дёрг") || m.contains("jitter");
        long maxPredictNs = Math.max(1500000L, Math.min(6000000L, (long) Math.max(15, predictDeci) * 120000L));

        StringBuilder sb = new StringBuilder(3072);
        sb.append("#!/system/bin/sh\n");

        // 1. Максимально быстрые чистые системные пороги тача (Зелёный траст)
        sb.append("settings put secure tap_duration_threshold 0 2>/dev/null\n");
        sb.append("settings put secure touch_blocking_period 0 2>/dev/null\n");
        sb.append("settings put secure long_press_timeout 120 2>/dev/null\n");
        sb.append("settings put secure multi_press_timeout 120 2>/dev/null\n");
        sb.append("settings put secure touch_exploration_enabled 0 2>/dev/null\n");
        sb.append("settings put secure accessibility_interactive_ui_timeout_ms 0 2>/dev/null\n");
        sb.append("settings put secure accessibility_non_interactive_ui_timeout_ms 0 2>/dev/null\n");

        // 2. Убираем мёртвые зоны краёв (81px) и анти-мистач
        sb.append("settings put secure back_gesture_inset_scale_left 0 2>/dev/null\n");
        sb.append("settings put secure back_gesture_inset_scale_right 0 2>/dev/null\n");
        sb.append("settings put secure gesture_mistouch_prevention_enable 0 2>/dev/null\n");
        sb.append("settings put secure gesture_mistouch_in_game_mode 0 2>/dev/null\n");

        // 3. Буст чувствительности и отклика (Samsung One UI + AOSP + ColorOS/HyperOS, БЕЗ DPI и БЕЗ ломки анимаций)
        sb.append("settings put system pointer_speed 7 2>/dev/null\n");
        sb.append("settings put system touch_sensitivity_enabled 1 2>/dev/null\n");
        sb.append("settings put system sem_enhanced_cpu_responsiveness 1 2>/dev/null\n");
        sb.append("settings put system enhanced_processing 1 2>/dev/null\n");
        sb.append("settings put system touch_response_delay 0 2>/dev/null\n");
        sb.append("settings put system touch_minor_interval 1 2>/dev/null\n");
        sb.append("settings put system haptic_feedback_enabled 0 2>/dev/null\n");
        sb.append("settings put system touch_prediction_enabled ").append(predict ? "1" : "0").append(" 2>/dev/null\n");
        sb.append("settings put system game_touch_mode 2 2>/dev/null\n");
        sb.append("settings put secure game_touch_mode 2 2>/dev/null\n");
        sb.append("settings put system touch_panel_report_rate 480 2>/dev/null\n");
        sb.append("settings put global oplus_customize_touch_report_rate 480 2>/dev/null\n");
        sb.append("settings put global game_driver_mode 1 2>/dev/null\n");

        // 4. InputFlinger / VelocityTracker — импульсный мгновенный срыв без склейки пакетов
        sb.append("cmd device_config put input_native_boot velocitytracker_strategy impulse 2>/dev/null\n");
        sb.append("cmd device_config put input_native_boot velocitytracker_alt_strategy impulse 2>/dev/null\n");
        sb.append("cmd device_config put input_native_boot enable_motion_event_coalescing false 2>/dev/null\n");
        sb.append("cmd device_config put input_native_boot deep_press_enabled false 2>/dev/null\n");
        sb.append("cmd device_config put input com.android.input.flags.enable_input_policy_profile true 2>/dev/null\n");
        sb.append("cmd device_config put input com.android.input.flags.enable_multi_device_same_window_stream true 2>/dev/null\n");
        sb.append("cmd device_config put input com.android.input.flags.disable_reject_palm_on_edge true 2>/dev/null\n");
        sb.append("cmd device_config put input com.android.input.flags.remove_pointer_event_tracking_in_wm true 2>/dev/null\n");
        sb.append("cmd device_config put input com.android.input.flags.enable_new_touch_classifier false 2>/dev/null\n");
        sb.append("cmd device_config put input com.android.input.flags.enable_input_filter_rust_impl false 2>/dev/null\n");
        sb.append("cmd looper_stats disable 2>/dev/null\n");

        if (predict) {
            sb.append("cmd device_config put input_native_boot resample_touch true 2>/dev/null\n");
            sb.append("cmd device_config put input com.android.input.flags.enable_motion_predictor true 2>/dev/null\n");
            sb.append("cmd device_config put input com.android.input.flags.enable_prediction_pruning_via_jerk_thresholding true 2>/dev/null\n");
        } else {
            sb.append("cmd device_config put input_native_boot resample_touch false 2>/dev/null\n");
            sb.append("cmd device_config put input com.android.input.flags.enable_motion_predictor false 2>/dev/null\n");
            sb.append("cmd device_config put input com.android.input.flags.enable_prediction_pruning_via_jerk_thresholding false 2>/dev/null\n");
        }

        // 5. Режим максимальной производительности GameManager для всех шутеров и приваток
        try {
            Set<String> pkgs = FixSensCoreLib.collectInstalledGamePackages(ctx);
            if (pkgs != null) {
                for (String pkg : pkgs) {
                    if (pkg != null && pkg.matches("[a-zA-Z0-9._]{3,120}")) {
                        sb.append("cmd game mode performance ").append(pkg).append(" 2>/dev/null\n");
                    }
                }
            }
        } catch (Throwable ignored) {}

        // 6. Жёлтый режим (Дёрганный / Godmode SH) — жёсткий мгновенный рывок через debug.*
        if (debugSh) {
            sb.append("sp() { setprop \"$1\" \"$2\" 2>/dev/null; }\n");
            sb.append("sp debug.input.disable_smoothing 1\n");
            sb.append("sp debug.input.smoothing 0\n");
            sb.append("sp debug.input.smoothing.enabled 0\n");
            sb.append("sp debug.input.kalman_filter 0\n");
            sb.append("sp debug.input.kalman.enabled 0\n");
            sb.append("sp debug.input.one_euro_filter 0\n");
            sb.append("sp debug.touch.smoothing 0\n");
            sb.append("sp debug.touch.kalman_filter 0\n");
            sb.append("sp debug.pointer.smoothing 0\n");
            sb.append("sp debug.motion_event.smoothing 0\n");
            sb.append("sp debug.oplus.touch.smooth_level 0\n");
            sb.append("sp debug.oplus.touch.kalman_filter 0\n");
            sb.append("sp debug.oplus.touch.edge_filter 0\n");
            sb.append("sp debug.oplus.touch.anti_mistouch_filter 0\n");
            sb.append("sp debug.oplus.touch.game_mode 1\n");
            sb.append("sp debug.oplus.touch.report_rate 480\n");
            sb.append("sp debug.vendor.touch.kalman_filter 0\n");
            sb.append("sp debug.input.coalesce_motion_events 0\n");
            sb.append("sp debug.input.unbuffered_dispatch 1\n");
            sb.append("sp debug.input.events.latency_tracking 0\n");
            sb.append("sp debug.velocitytracker.strategy impulse\n");
            sb.append("sp debug.velocitytracker.alt.strategy impulse\n");
            sb.append("sp debug.velocitytracker.impulse.initial_velocity 1\n");
            if (predict) {
                sb.append("sp debug.input.motion_predictor.enabled 1\n");
                sb.append("sp debug.input.resample 1\n");
                sb.append("sp debug.inputconsumer.resample 1\n");
                sb.append("sp debug.input.resampling.enabled 1\n");
                sb.append("sp debug.input.resampling.latency_ns 0\n");
                sb.append("sp debug.input.resampling.min_delay_ns 0\n");
                sb.append("sp debug.input.resampling.max_predict_ns ").append(maxPredictNs).append("\n");
            } else {
                sb.append("sp debug.input.motion_predictor.enabled 0\n");
                sb.append("sp debug.input.resample 0\n");
                sb.append("sp debug.inputconsumer.resample 0\n");
                sb.append("sp debug.input.resampling.enabled 0\n");
            }
        }

        return wrapInline(sb.toString());
    }

    public static String buildResetCommand() {
        return buildWardenCleanCommand();
    }

    /** Полная очистка всех триггеров Warden: демон, /data/local/tmp, debug.*, device_config, грязные settings. */
    public static String buildWardenCleanCommand() {
        String script = "#!/system/bin/sh\n"
                + "# 1. Остановка всех фоновых демонов тача\n"
                + "pkill -9 -f touch_relay >/dev/null 2>&1\n"
                + "pkill -9 -f teleport_relay >/dev/null 2>&1\n"
                + "# 2. Удаление временных файлов и .sh в /data/local/tmp\n"
                + "rm -rf /data/local/tmp/tp_* /data/local/tmp/touch_input_mapper* /data/local/tmp/touch_relay* /data/local/tmp/teleport_relay* >/dev/null 2>&1\n"
                + "# 3. Сброс device_config и снятие test-sync блокировки\n"
                + "cmd device_config set_sync_disabled_for_tests none >/dev/null 2>&1\n"
                + "for k in velocitytracker_strategy velocitytracker_alt_strategy resample_touch enable_motion_event_coalescing deep_press_enabled enable_motion_predictor; do\n"
                + "  cmd device_config delete input_native_boot \"$k\" >/dev/null 2>&1\n"
                + "done\n"
                + "for f in enable_prediction_pruning_via_jerk_thresholding enable_input_policy_profile enable_multi_device_same_window_stream enable_input_filter_rust_impl enable_motion_predictor enable_new_touch_classifier disable_reject_palm_on_edge remove_pointer_event_tracking_in_wm; do\n"
                + "  cmd device_config delete input \"com.android.input.flags.$f\" >/dev/null 2>&1\n"
                + "done\n"
                + "cmd looper_stats enable >/dev/null 2>&1\n"
                + "# 4. Сброс грязных settings-триггеров в сток\n"
                + "for k in touch_slop input_dispatch_timeout block_untrusted_touches tap_duration_threshold touch_blocking_period back_gesture_inset_scale_left back_gesture_inset_scale_right gesture_mistouch_prevention_enable gesture_mistouch_in_game_mode; do\n"
                + "  settings delete secure \"$k\" >/dev/null 2>&1\n"
                + "  settings delete global \"$k\" >/dev/null 2>&1\n"
                + "  settings delete system \"$k\" >/dev/null 2>&1\n"
                + "done\n"
                + "for k in touch_response_delay touch_minor_interval touch_prediction_enabled game_touch_mode touch_panel_report_rate oplus_customize_touch_report_rate game_driver_mode; do\n"
                + "  settings delete system \"$k\" >/dev/null 2>&1\n"
                + "  settings delete secure \"$k\" >/dev/null 2>&1\n"
                + "  settings delete global \"$k\" >/dev/null 2>&1\n"
                + "done\n"
                + "settings put system pointer_speed 0 >/dev/null 2>&1\n"
                + "settings put secure long_press_timeout 400 >/dev/null 2>&1\n"
                + "settings put secure multi_press_timeout 300 >/dev/null 2>&1\n"
                + "settings put global window_animation_scale 1 >/dev/null 2>&1\n"
                + "settings put global transition_animation_scale 1 >/dev/null 2>&1\n"
                + "settings put global animator_duration_scale 1 >/dev/null 2>&1\n"
                + "settings put global background_process_limit -1 >/dev/null 2>&1\n"
                + "# 5. Очистка debug.* свойств в ОЗУ\n"
                + "for p in debug.tp.active debug.touch.lock debug.input.disable_smoothing debug.input.smoothing debug.input.smoothing.enabled debug.input.kalman_filter debug.input.kalman.enabled debug.input.one_euro_filter debug.touch.smoothing debug.touch.kalman_filter debug.pointer.smoothing debug.motion_event.smoothing debug.oplus.touch.smooth_level debug.oplus.touch.kalman_filter debug.oplus.touch.edge_filter debug.oplus.touch.anti_mistouch_filter debug.oplus.touch.game_mode debug.oplus.touch.report_rate debug.vendor.touch.kalman_filter debug.input.coalesce_motion_events debug.input.unbuffered_dispatch debug.input.events.latency_tracking debug.velocitytracker.strategy debug.velocitytracker.alt.strategy debug.velocitytracker.impulse.initial_velocity debug.input.motion_predictor.enabled debug.input.resample debug.inputconsumer.resample debug.input.resampling.enabled debug.input.resampling.latency_ns debug.input.resampling.min_delay_ns debug.input.resampling.max_predict_ns debug.sf.latch_unsignaled; do\n"
                + "  setprop \"$p\" \"\" >/dev/null 2>&1\n"
                + "done\n";
        return wrapInline(script);
    }

    private static String wrapInline(String script) {
        String b64 = Base64.encodeToString(script.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
        return "echo '" + b64 + "' | base64 -d | sh";
    }
}
