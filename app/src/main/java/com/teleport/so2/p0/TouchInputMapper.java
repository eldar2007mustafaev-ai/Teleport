package com.teleport.so2.p0;

import android.content.Context;
import android.os.Build;
import java.util.Set;

/**
 * Trust-Safe TouchInputMapper:
 * Никаких debug.* пропов, никаких файлов в /data/local/tmp,
 * никакого device_config test-mode и аномальных touch_slop/dispatch_timeout.
 * Только легальные системные настройки ОС/OEM и Android GameManager API.
 */
public final class TouchInputMapper {
    private static volatile boolean sApplied = false;

    private TouchInputMapper() {}

    private static void add(StringBuilder sb, String cmd) {
        sb.append(cmd).append(" >/dev/null 2>&1; ");
    }

    private static void appendGamesPerf(StringBuilder sb, Context ctx, boolean enable) {
        if (Build.VERSION.SDK_INT < 31) return;
        Set<String> pkgs = FixSensCoreLib.collectInstalledGamePackages(ctx);
        int count = 0;
        for (String pkg : pkgs) {
            add(sb, "cmd game mode " + (enable ? "performance " : "standard ") + pkg);
            if (enable) add(sb, "am set-standby-bucket " + pkg + " active");
            if (++count >= 24) break;
        }
    }

    public static String buildApplyCommand(
            Context ctx, int presetNum, int devHz,
            int chunkPx, int predictDeci, int sfLevel, int nzCenti,
            int dzCenti, int settleMs, int filterPct,
            boolean rawNoSmooth, boolean oemBoost
    ) {
        sApplied = true;
        StringBuilder sb = new StringBuilder(1024);

        // 1. Штатные настройки отзывчивости экрана (аналог меню «Дисплей» и «Спец. возможности»)
        if (rawNoSmooth) {
            add(sb, "settings put system increase_touch_sensitivity 1");
            add(sb, "settings put secure tap_duration_enabled 0");
            add(sb, "settings put secure touch_blocking_enabled 0");
            add(sb, "settings put secure touch_exploration_enabled 0");
        }

        // 2. Адекватный системный long_press_timeout в рамках нормы Android (200..400 мс)
        int lp = (presetNum == FixSensCoreLib.P_RAW_IOS) ? 400
                : Math.max(200, Math.min(400, 200 + settleMs * 5));
        add(sb, "settings put secure long_press_timeout " + lp);

        // 3. Штатная производительность ОС без test-флагов и debug.* пропов
        add(sb, "settings put global low_power 0");
        add(sb, "settings put global disable_window_blurs 1");
        add(sb, "settings put global wifi_scan_always_enabled 0");
        add(sb, "settings put global ble_scan_always_enabled 0");
        if (oemBoost && OemRefreshUnlockLib.isSamsungFamily()) {
            add(sb, "settings put system sem_enhanced_cpu_responsiveness 1");
        }

        // 4. Безопасный анти-LTPO только для >= 90 Гц
        if (devHz >= 90 && devHz <= 240) {
            String dh = String.valueOf(devHz) + ".0";
            add(sb, "settings put system peak_refresh_rate " + dh);
            add(sb, "settings put system min_refresh_rate " + dh);
        }

        // 5. Официальный Android 12+ GameManager для всех установленных игр
        appendGamesPerf(sb, ctx, true);
        sb.append("true");
        return sb.toString();
    }

    public static String buildResetCommand(Context ctx) {
        sApplied = false;
        StringBuilder sb = new StringBuilder(1024);
        // Сбрасываем также возможные старые следы от прошлых сборок
        add(sb, "cmd device_config set_sync_disabled_for_tests none");
        add(sb, "settings delete secure touch_slop");
        add(sb, "settings delete global touch_slop");
        add(sb, "settings delete system touch_slop");
        add(sb, "settings delete secure input_dispatch_timeout");
        add(sb, "settings delete global input_dispatch_timeout");
        add(sb, "settings delete system input_dispatch_timeout");
        add(sb, "settings delete global block_untrusted_touches");
        add(sb, "settings delete secure long_press_timeout");
        add(sb, "settings delete secure multi_press_timeout");
        add(sb, "settings delete system increase_touch_sensitivity");
        add(sb, "settings delete system min_refresh_rate");
        add(sb, "settings put system pointer_speed 0");
        add(sb, "settings put system sem_enhanced_cpu_responsiveness 0");
        add(sb, "settings put global disable_window_blurs 0");
        add(sb, "settings put global wifi_scan_always_enabled 1");
        add(sb, "settings put global ble_scan_always_enabled 1");
        add(sb, "rm -f /data/local/tmp/tp_*.sh /data/local/tmp/touch_input_mapper*");
        appendGamesPerf(sb, ctx, false);
        sb.append("true");
        return sb.toString();
    }

    public static boolean isApplied() {
        return sApplied;
    }
}
