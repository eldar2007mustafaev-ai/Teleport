package com.teleport.so2.p0;

import android.content.Context;
import android.os.Build;
import java.util.Set;

/**
 * Trust-Safe GyroCoreLib:
 * Без debug.* пропов и без записи файлов в /data/local/tmp.
 * Только штатная блокировка поворота, GameMode и защита от энергосбережения.
 */
public final class GyroCoreLib {
    public static final String PROFILE_IOS_RAW = "gyro_ios_raw";
    public static final String PROFILE_SNIPER = "gyro_sniper";
    public static final String PROFILE_TOURNEY = "gyro_tourney";

    private GyroCoreLib() {}

    private static void add(StringBuilder sb, String cmd) {
        sb.append(cmd).append(" >/dev/null 2>&1; ");
    }

    public static void applyProfile(Context ctx, String profileId, boolean lockRot, boolean sfLowLat, boolean coolBg, int devHz) {
        String p = (profileId == null || profileId.isEmpty()) ? PROFILE_IOS_RAW : profileId;
        boolean tourney = PROFILE_TOURNEY.equals(p);

        StringBuilder sb = new StringBuilder(1024);
        add(sb, "settings put global low_power 0");
        add(sb, "settings put system accelerometer_rotation " + (lockRot ? "0" : "1"));
        if (OemRefreshUnlockLib.isSamsungFamily()) {
            add(sb, "settings put system sem_enhanced_cpu_responsiveness 1");
        }
        if (coolBg || tourney) {
            add(sb, "settings put global wifi_scan_always_enabled 0");
            add(sb, "settings put global ble_scan_always_enabled 0");
            add(sb, "settings put global disable_window_blurs 1");
        }
        if (devHz >= 90 && devHz <= 240) {
            String dh = String.valueOf(devHz) + ".0";
            add(sb, "settings put system peak_refresh_rate " + dh);
            add(sb, "settings put system min_refresh_rate " + dh);
        }
        if (Build.VERSION.SDK_INT >= 31) {
            Set<String> pkgs = FixSensCoreLib.collectInstalledGamePackages(ctx);
            int c = 0;
            for (String pkg : pkgs) {
                add(sb, "cmd game mode performance " + pkg);
                add(sb, "am set-standby-bucket " + pkg + " active");
                if (++c >= 24) break;
            }
        }
        sb.append("true");
        TeleportEngine.execShizukuCommand(sb.toString());
    }

    public static void resetProfile(Context ctx) {
        StringBuilder sb = new StringBuilder(512);
        add(sb, "settings put system accelerometer_rotation 1");
        add(sb, "settings put system sem_enhanced_cpu_responsiveness 0");
        add(sb, "settings put global disable_window_blurs 0");
        add(sb, "settings put global wifi_scan_always_enabled 1");
        add(sb, "settings put global ble_scan_always_enabled 1");
        add(sb, "settings delete system min_refresh_rate");
        sb.append("true");
        TeleportEngine.execShizukuCommand(sb.toString());
    }
}
