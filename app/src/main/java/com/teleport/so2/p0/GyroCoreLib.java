package com.teleport.so2.p0;

import android.content.Context;
import android.os.Build;
import java.util.Set;

public final class GyroCoreLib {
    public static final String PROFILE_IOS_RAW = "gyro_ios_raw";
    public static final String PROFILE_SNIPER = "gyro_sniper";
    public static final String PROFILE_TOURNEY = "gyro_tourney";

    private static final String SCRIPT_PATH = "/data/local/tmp/tp_gyro.sh";
    private static final String RESET_PATH = "/data/local/tmp/tp_gyro_reset.sh";

    private GyroCoreLib() {}

    private static void ln(StringBuilder sb, String s) { sb.append(s).append('\n'); }
    private static void sp(StringBuilder sb, String k, String v) {
        ln(sb, "setprop " + k + " " + ((v == null || v.isEmpty()) ? "\"\"" : v) + " >/dev/null 2>&1");
    }
    private static void st(StringBuilder sb, String ns, String k, String v) {
        ln(sb, "settings put " + ns + " " + k + " " + v + " >/dev/null 2>&1");
    }

    public static void applyProfile(Context ctx, String profileId, boolean lockRot, boolean sfLowLat, boolean coolBg, int devHz) {
        String p = (profileId == null || profileId.isEmpty()) ? PROFILE_IOS_RAW : profileId;
        boolean iosRaw = PROFILE_IOS_RAW.equals(p);
        boolean tourney = PROFILE_TOURNEY.equals(p);

        StringBuilder sb = new StringBuilder(2048);
        // 1. Снятие ограничений датчиков и энергосбережения
        st(sb, "global", "low_power", "0");
        st(sb, "global", "adaptive_battery_management_enabled", "0");
        st(sb, "global", "sensor_privacy_enabled", "0");
        ln(sb, "cmd power set-fixed-performance-mode-enabled true >/dev/null 2>&1");
        if (OemRefreshUnlockLib.isSamsungFamily()) {
            st(sb, "system", "sem_enhanced_cpu_responsiveness", "1");
            st(sb, "secure", "game_auto_temperature_control", "0");
        }

        // 2. Блокировка автоповорота (чтобы резкий наклон вбок не дёргал экран)
        st(sb, "system", "accelerometer_rotation", lockRot ? "0" : "1");

        // 3. Минимальный Gyro-to-Photon лаг (SurfaceFlinger Low-Latency, без 60 FPS лока)
        if (sfLowLat || iosRaw) {
            sp(sb, "debug.sf.latch_unsignaled", "1");
            sp(sb, "debug.sf.disable_backpressure", "1");
            sp(sb, "debug.sf.enable_gl_backpressure", "0");
            sp(sb, "debug.sf.predict_hwc_composition_strategy", "0");
            sp(sb, "debug.sf.enable_adpf_cpu_hint", "true");
            if (iosRaw) {
                sp(sb, "debug.sf.auto_latch_unsignaled", "true");
                sp(sb, "debug.sf.enable_advanced_sf_phase_offset", "0");
            }
        } else {
            sp(sb, "debug.sf.latch_unsignaled", "0");
            sp(sb, "debug.sf.disable_backpressure", "0");
            sp(sb, "debug.sf.enable_gl_backpressure", "1");
        }

        // 4. Анти-перегрев датчика (чтобы гироскоп не начинал плыть в долгих катках)
        if (coolBg || tourney) {
            st(sb, "global", "wifi_scan_always_enabled", "0");
            st(sb, "global", "ble_scan_always_enabled", "0");
            st(sb, "global", "disable_window_blurs", "1");
            st(sb, "global", "app_standby_enabled", "1");
        }

        // 5. Анти-LTPO >= 90 Гц для плавного ведения гироскопом
        if (devHz >= 90 && devHz <= 240) {
            String dh = String.valueOf(devHz);
            st(sb, "system", "peak_refresh_rate", dh + ".0");
            st(sb, "system", "min_refresh_rate", dh + ".0");
        }

        // 6. Фоновый GameMode + Doze whitelist для всех шутеров (не даёт резать Гц датчика)
        if (Build.VERSION.SDK_INT >= 31) {
            Set<String> pkgs = FixSensCoreLib.collectInstalledGamePackages(ctx);
            if (!pkgs.isEmpty()) {
                ln(sb, "(");
                int c = 0;
                for (String pkg : pkgs) {
                    ln(sb, "cmd game mode performance " + pkg + " >/dev/null 2>&1");
                    ln(sb, "am set-standby-bucket " + pkg + " active >/dev/null 2>&1");
                    ln(sb, "cmd deviceidle whitelist +" + pkg + " >/dev/null 2>&1");
                    if (++c >= 40) break;
                }
                ln(sb, ") </dev/null >/dev/null 2>&1 &");
            }
        }

        sp(sb, "debug.tp.gyro_profile", p);
        sp(sb, "debug.tp.gyro_active", "1");
        TeleportEngine.execShizukuCommand(TouchInputMapper.wrapBase64Sh(SCRIPT_PATH, sb.toString()));
    }

    public static void resetProfile(Context ctx) {
        StringBuilder sb = new StringBuilder(1024);
        sp(sb, "debug.tp.gyro_active", "0");
        sp(sb, "debug.tp.gyro_profile", "off");
        st(sb, "system", "accelerometer_rotation", "1");
        sp(sb, "debug.sf.latch_unsignaled", "0");
        sp(sb, "debug.sf.auto_latch_unsignaled", "");
        sp(sb, "debug.sf.disable_backpressure", "0");
        sp(sb, "debug.sf.enable_gl_backpressure", "1");
        ln(sb, "cmd power set-fixed-performance-mode-enabled false >/dev/null 2>&1");
        st(sb, "global", "disable_window_blurs", "0");
        st(sb, "global", "adaptive_battery_management_enabled", "1");
        st(sb, "global", "wifi_scan_always_enabled", "1");
        st(sb, "global", "ble_scan_always_enabled", "1");
        ln(sb, "settings delete system min_refresh_rate >/dev/null 2>&1");
        TeleportEngine.execShizukuCommand(TouchInputMapper.wrapBase64Sh(RESET_PATH, sb.toString()));
    }
}
