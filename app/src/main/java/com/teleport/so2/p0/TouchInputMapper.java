package com.teleport.so2.p0;

import android.content.Context;
import android.os.Build;
import android.util.Base64;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Set;

/**
 * Trust-Safe Java + SH движок:
 * Читает чистый .sh из APK assets -> передаёт параметры профиля/ползунков ->
 * запускает в памяти через stdin (0 файлов в /data/local/tmp, 0 debug.* пропов, 0 device_config).
 */
public final class TouchInputMapper {
    private static volatile boolean sApplied = false;

    private TouchInputMapper() {}

    static String wrapBase64Sh(String ignoredPath, String scriptText) {
        String b64 = Base64.encodeToString(scriptText.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
        return "echo '" + b64 + "' | base64 -d | sh -s >/dev/null 2>&1; true";
    }

    private static String loadAssetScript(Context ctx, String assetPath) {
        if (ctx == null) return "";
        try (InputStream in = ctx.getApplicationContext().getAssets().open(assetPath)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream(2048);
            byte[] buf = new byte[1024];
            int r;
            while ((r = in.read(buf)) != -1) out.write(buf, 0, r);
            return out.toString("UTF-8");
        } catch (Throwable ignored) { return ""; }
    }

    private static String detectOemFamily() {
        if (OemRefreshUnlockLib.isSamsungFamily()) return "samsung";
        if (OemRefreshUnlockLib.isXiaomiFamily()) return "xiaomi";
        if (OemRefreshUnlockLib.isOplusFamily()) return "oplus";
        if (OemRefreshUnlockLib.isVivoFamily()) return "vivo";
        if (OemRefreshUnlockLib.isHonorHuaweiFamily()) return "honor";
        if (OemRefreshUnlockLib.isTranssionFamily()) return "transsion";
        return "generic";
    }

    private static String collectGamesLine(Context ctx) {
        if (Build.VERSION.SDK_INT < 31) return "";
        Set<String> pkgs = FixSensCoreLib.collectInstalledGamePackages(ctx);
        StringBuilder sb = new StringBuilder();
        int c = 0;
        for (String p : pkgs) {
            if (p == null || !p.matches("[a-zA-Z0-9._]{3,120}")) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(p);
            if (++c >= 32) break;
        }
        return sb.toString();
    }

    public static String buildApplyCommand(
            Context ctx, int presetNum, int devHz,
            int chunkPx, int predictDeci, int sfLevel, int nzCenti,
            int dzCenti, int settleMs, int filterPct,
            boolean rawNoSmooth, boolean oemBoost
    ) {
        sApplied = true;
        boolean sharp = (presetNum == FixSensCoreLib.P_RAZOR || presetNum == FixSensCoreLib.P_ULTRA
                || presetNum == FixSensCoreLib.P_DERGANNIY || chunkPx >= 35);
        boolean rawOnly = (presetNum == FixSensCoreLib.P_RAW_IOS);

        int nzLvl = (nzCenti >= 100) ? (nzCenti / 100) : nzCenti;
        int oemLvl = rawOnly ? 2 : (sharp ? 5 : Math.max(3, Math.min(5, nzLvl > 0 ? nzLvl : 4)));
        int oemHz = (oemLvl >= 5) ? 480 : (oemLvl >= 3 ? 360 : 240);

        // Строго безопасные системные пределы Android (200..400 мс и 40..100 мс)
        int baseLp = sharp ? 200 : (rawOnly ? 360 : 260);
        int lpMs = Math.max(200, Math.min(400, baseLp + settleMs * 5));
        int mpMs = Math.max(40, Math.min(100, 40 + (filterPct / 2)));
        int safeHz = (devHz >= 90 && devHz <= 240) ? devHz : 0;

        String body = loadAssetScript(ctx, "sens/engine_apply.sh");
        if (body.isEmpty()) {
            body = "settings put system increase_touch_sensitivity 1 >/dev/null 2>&1\n"
                 + "settings put secure long_press_timeout " + lpMs + " >/dev/null 2>&1\n";
        }

        StringBuilder env = new StringBuilder(384);
        env.append("TP_RAW=").append(rawNoSmooth ? "1" : "0").append('\n');
        env.append("TP_OEM_BOOST=").append(oemBoost ? "1" : "0").append('\n');
        env.append("TP_OEM_LVL=").append(oemLvl).append('\n');
        env.append("TP_OEM_HZ=").append(oemHz).append('\n');
        env.append("TP_OEM_FAM=").append(detectOemFamily()).append('\n');
        env.append("TP_LP_MS=").append(lpMs).append('\n');
        env.append("TP_MP_MS=").append(mpMs).append('\n');
        env.append("TP_DEV_HZ=").append(safeHz).append('\n');
        env.append("TP_GAMES='").append(collectGamesLine(ctx)).append("'\n");

        return wrapBase64Sh(null, env.toString() + body);
    }

    public static String buildResetCommand(Context ctx) {
        sApplied = false;
        String body = loadAssetScript(ctx, "sens/engine_reset.sh");
        if (body.isEmpty()) {
            body = "settings delete secure long_press_timeout >/dev/null 2>&1\n"
                 + "settings delete system min_refresh_rate >/dev/null 2>&1\n";
        }
        return wrapBase64Sh(null, "TP_GAMES='" + collectGamesLine(ctx) + "'\n" + body);
    }

    public static boolean isApplied() {
        return sApplied;
    }
}
