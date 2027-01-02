package com.teleport.so2.p0;

import android.content.Context;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.util.Set;

/**
 * Профили сенсы через SH:
 * - green_sharp   : Максимальная резкость на Зелёном трасте (без setprop debug.*, без ломки анимаций/timeout)
 * - green_predict : Быстрый флик + предсказание с отсечкой на Зелёном трасте
 * - yellow_debug  : Godmode SH с setprop debug.* (Жёлтый траст, сбрасывается ребутом)
 */
public final class SensShProfiles {
    public static final String MODE_GREEN_SHARP = "green_sharp";
    public static final String MODE_GREEN_PREDICT = "green_predict";
    public static final String MODE_YELLOW_DEBUG = "yellow_debug";

    private SensShProfiles() {}

    public static String buildCommand(Context ctx, String mode) {
        String m = (mode == null || mode.trim().isEmpty()) ? MODE_GREEN_SHARP : mode.trim();
        boolean predict = MODE_GREEN_PREDICT.equals(m);
        boolean debugSh = MODE_YELLOW_DEBUG.equals(m);

        StringBuilder sb = new StringBuilder(2048);
        sb.append("#!/system/bin/sh\n");

        // 1. Чистые системные пороги тача и отклик (Зелёный траст — реально работают на AOSP / One UI / ColorOS / HyperOS)
        sb.append("settings put secure tap_duration_threshold 0 2>/dev/null\n");
        sb.append("settings put secure touch_blocking_period 0 2>/dev/null\n");
        sb.append("settings put secure long_press_timeout 150 2>/dev/null\n");
        sb.append("settings put secure multi_press_timeout 150 2>/dev/null\n");
        sb.append("settings put secure touch_exploration_enabled 0 2>/dev/null\n");
        sb.append("settings put secure accessibility_interactive_ui_timeout_ms 0 2>/dev/null\n");
        sb.append("settings put secure accessibility_non_interactive_ui_timeout_ms 0 2>/dev/null\n");

        // 2. Снятие 81px мёртвых зон краёв экрана и анти-мистача
        sb.append("settings put secure back_gesture_inset_scale_left 0 2>/dev/null\n");
        sb.append("settings put secure back_gesture_inset_scale_right 0 2>/dev/null\n");
        sb.append("settings put secure gesture_mistouch_prevention_enable 0 2>/dev/null\n");
        sb.append("settings put secure gesture_mistouch_in_game_mode 0 2>/dev/null\n");

        // 3. Скорость указателя, отклик сенсора, отключение тактильной задержки
        sb.append("settings put system pointer_speed 7 2>/dev/null\n");
        sb.append("settings put system touch_response_delay 0 2>/dev/null\n");
        sb.append("settings put system touch_minor_interval 1 2>/dev/null\n");
        sb.append("settings put system haptic_feedback_enabled 0 2>/dev/null\n");
        sb.append("settings put system touch_prediction_enabled ").append(predict ? "1" : "0").append(" 2>/dev/null\n");

        // 4. OEM-профиль максимальной частоты опроса тача (без палевного DPI и без отключения анимаций)
        sb.append("settings put system game_touch_mode 2 2>/dev/null\n");
        sb.append("settings put secure game_touch_mode 2 2>/dev/null\n");
        sb.append("settings put system touch_panel_report_rate 360 2>/dev/null\n");
        sb.append("settings put global oplus_customize_touch_report_rate 360 2>/dev/null\n");
        sb.append("settings put system sem_enhanced_cpu_responsiveness 1 2>/dev/null\n");
        sb.append("settings put global game_driver_mode 1 2>/dev/null\n");

        // 5. Импульсный VelocityTracker и конвейер InputFlinger БЕЗ persistent-блокировки
        sb.append("cmd device_config put input_native_boot velocitytracker_strategy impulse 2>/dev/null\n");
        sb.append("cmd device_config put input_native_boot velocitytracker_alt_strategy impulse 2>/dev/null\n");
        sb.append("cmd device_config put input_native_boot enable_motion_event_coalescing false 2>/dev/null\n");
        sb.append("cmd device_config put input_native_boot deep_press_enabled false 2>/dev/null\n");
        sb.append("cmd device_config put input com.android.input.flags.enable_input_policy_profile true 2>/dev/null\n");
        sb.append("cmd device_config put input com.android.input.flags.enable_multi_device_same_window_stream true 2>/dev/null\n");
        sb.append("cmd device_config put input com.android.input.flags.disable_reject_palm_on_edge true 2>/dev/null\n");
        sb.append("cmd device_config put input com.android.input.flags.remove_pointer_event_tracking_in_wm true 2>/dev/null\n");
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

        // 6. Режим производительности Android GameManager для всех найденных шутеров и приваток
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

        // 7. Только в Жёлтом режиме добавляем setprop debug.* (снятие сглаживания/Калмана в HAL)
        if (debugSh) {
            sb.append("sp() { setprop \"$1\" \"$2\" 2>/dev/null; }\n");
            sb.append("sp debug.input.disable_smoothing 1\n");
            sb.append("sp debug.input.smoothing 0\n");
            sb.append("sp debug.input.kalman_filter 0\n");
            sb.append("sp debug.input.one_euro_filter 0\n");
            sb.append("sp debug.touch.smoothing 0\n");
            sb.append("sp debug.touch.kalman_filter 0\n");
            sb.append("sp debug.oplus.touch.smooth_level 0\n");
            sb.append("sp debug.oplus.touch.kalman_filter 0\n");
            sb.append("sp debug.oplus.touch.edge_filter 0\n");
            sb.append("sp debug.oplus.touch.anti_mistouch_filter 0\n");
            sb.append("sp debug.vendor.touch.kalman_filter 0\n");
            sb.append("sp debug.input.resample 0\n");
            sb.append("sp debug.inputconsumer.resample 0\n");
            sb.append("sp debug.input.coalesce_motion_events 0\n");
            sb.append("sp debug.input.unbuffered_dispatch 1\n");
            sb.append("sp debug.velocitytracker.strategy impulse\n");
            sb.append("sp debug.velocitytracker.alt.strategy impulse\n");
            sb.append("sp debug.input.events.latency_tracking 0\n");
        }

        return wrapInline(sb.toString());
    }

    public static String buildResetCommand() {
        String script = "#!/system/bin/sh\n"
                + "settings delete secure tap_duration_threshold 2>/dev/null\n"
                + "settings delete secure touch_blocking_period 2>/dev/null\n"
                + "settings put secure long_press_timeout 400 2>/dev/null\n"
                + "settings put secure multi_press_timeout 300 2>/dev/null\n"
                + "settings delete secure back_gesture_inset_scale_left 2>/dev/null\n"
                + "settings delete secure back_gesture_inset_scale_right 2>/dev/null\n"
                + "settings delete system touch_response_delay 2>/dev/null\n"
                + "settings delete system touch_minor_interval 2>/dev/null\n"
                + "settings put system pointer_speed 0 2>/dev/null\n"
                + "cmd device_config set_sync_disabled_for_tests none 2>/dev/null\n"
                + "cmd device_config delete input_native_boot velocitytracker_strategy 2>/dev/null\n"
                + "cmd device_config delete input_native_boot velocitytracker_alt_strategy 2>/dev/null\n"
                + "cmd device_config delete input_native_boot resample_touch 2>/dev/null\n"
                + "cmd device_config delete input_native_boot enable_motion_event_coalescing 2>/dev/null\n"
                + "rm -f /data/local/tmp/tp_*.sh /data/local/tmp/touch_input_mapper* 2>/dev/null\n";
        return wrapInline(script);
    }

    private static String wrapInline(String script) {
        String b64 = Base64.encodeToString(script.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
        return "echo '" + b64 + "' | base64 -d | sh";
    }
}
