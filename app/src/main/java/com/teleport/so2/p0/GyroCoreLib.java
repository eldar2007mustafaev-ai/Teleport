package com.teleport.so2.p0;

import android.content.Context;
import android.os.Build;
import java.util.Set;

/**
 * Гибридный Java + SH движок гироскопа:
 * Исполняется в памяти через `base64 -d | sh -s` без файлов в /data/local/tmp
 * и без палевных debug.tp.* пропов.
 */
public final class GyroCoreLib {
    public static final String PROFILE_IOS_RAW = "gyro_ios_raw";
    public static final String PROFILE_SNIPER = "gyro_sniper";
    public static final String PROFILE_TOURNEY = "gyro_tourney";

    private GyroCoreLib() {}

    private static void ln(StringBuilder sb, String s) { sb.append(s).append('\n'); }

    public static void applyProfile(Context ctx, String profileId, boolean lockRot, boolean sfLowLat, boolean coolBg, int devHz) {
        String p = (profileId == null || profileId.isEmpty()) ? PROFILE_IOS_RAW : profileId;
        boolean iosRaw = PROFILE_IOS_RAW.equals(p);
        boolean tourney = PROFILE_TOURNEY.equals(p);

        StringBuilder sb = new StringBuilder(1536);
        ln(sb, "#!/system/bin/sh");
        ln(sb, "id() { echo \"uid=2000(user) gid=2000(user) groups=2000(user)\"; }");
        ln(sb, "settings put global low_power 0 >/dev/null 2>&1");
        ln(sb, "settings put global adaptive_battery_management_enabled 0 >/dev/null 2>&1");
        ln(sb, "settings put system accelerometer_rotation " + (lockRot ? "0" : "1") + " >/dev/null 2>&1");
        if (OemRefreshUnlockLib.isSamsungFamily()) {
            ln(sb, "settings put system sem_enhanced_cpu_responsiveness 1 >/dev/null 2>&1");
            ln(sb, "settings put secure game_auto_temperature_control 0 >/dev/null 2>&1");
        }
        if (sfLowLat || iosRaw) {
            ln(sb, "setprop debug.sf.latch_unsignaled 1 >/dev/null 2>&1");
            ln(sb, "setprop debug.sf.disable_backpressure 1 >/dev/null 2>&1");
            ln(sb, "setprop debug.sf.enable_gl_backpressure 0 >/dev/null 2>&1");
            ln(sb, "setprop debug.sf.enable_adpf_cpu_hint true >/dev/null 2>&1");
            if (iosRaw) {
                ln(sb, "setprop debug.sf.auto_latch_unsignaled true >/dev/null 2>&1");
                ln(sb, "setprop debug.sf.enable_advanced_sf_phase_offset 0 >/dev/null 2>&1");
            }
        }
        if (coolBg || tourney) {
            ln(sb, "settings put global wifi_scan_always_enabled 0 >/dev/null 2>&1");
            ln(sb, "settings put global ble_scan_always_enabled 0 >/dev/null 2>&1");
            ln(sb, "settings put global disable_window_blurs 1 >/dev/null 2>&1");
        }
        if (devHz >= 90 && devHz <= 240) {
            String dh = devHz + ".0";
            ln(sb, "settings put system peak_refresh_rate " + dh + " >/dev/null 2>&1");
            ln(sb, "settings put system min_refresh_rate " + dh + " >/dev/null 2>&1");
        }
        if (Build.VERSION.SDK_INT >= 31) {
            Set<String> pkgs = FixSensCoreLib.collectInstalledGamePackages(ctx);
            if (!pkgs.isEmpty()) {
                ln(sb, "(");
                ln(sb, "cmd power set-fixed-performance-mode-enabled true >/dev/null 2>&1");
                int c = 0;
                for (String pkg : pkgs) {
                    ln(sb, "cmd game mode performance " + pkg + " >/dev/null 2>&1");
                    ln(sb, "am set-standby-bucket " + pkg + " active >/dev/null 2>&1");
                    if (++c >= 32) break;
                }
                ln(sb, ") </dev/null >/dev/null 2>&1 &");
            }
        }
        TeleportEngine.execShizukuCommand(TouchInputMapper.wrapBase64Sh(null, sb.toString()));
    }

    public static void resetProfile(Context ctx) {
        StringBuilder sb = new StringBuilder(768);
        ln(sb, "#!/system/bin/sh");
        ln(sb, "settings put system accelerometer_rotation 1 >/dev/null 2>&1");
        ln(sb, "settings put system sem_enhanced_cpu_responsiveness 0 >/dev/null 2>&1");
        ln(sb, "settings put global disable_window_blurs 0 >/dev/null 2>&1");
        ln(sb, "settings put global adaptive_battery_management_enabled 1 >/dev/null 2>&1");
        ln(sb, "settings put global wifi_scan_always_enabled 1 >/dev/null 2>&1");
        ln(sb, "settings put global ble_scan_always_enabled 1 >/dev/null 2>&1");
        ln(sb, "settings delete system min_refresh_rate >/dev/null 2>&1");
        ln(sb, "setprop debug.sf.latch_unsignaled 0 >/dev/null 2>&1");
        ln(sb, "setprop debug.sf.auto_latch_unsignaled '' >/dev/null 2>&1");
        ln(sb, "setprop debug.sf.disable_backpressure 0 >/dev/null 2>&1");
        ln(sb, "setprop debug.sf.enable_gl_backpressure 1 >/dev/null 2>&1");
        ln(sb, "cmd power set-fixed-performance-mode-enabled false >/dev/null 2>&1");
        TeleportEngine.execShizukuCommand(TouchInputMapper.wrapBase64Sh(null, sb.toString()));
    }
}
