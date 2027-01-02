package com.teleport.so2.p0;

import android.content.Context;
import android.os.Build;
import android.util.Base64;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Set;

/**
 * Гибридный Java + SH движок:
 * Java вычисляет параметры из ползунков/профиля -> подгружает .sh из APK assets ->
 * запускает в памяти через `base64 -d | sh -s` (0 файлов в /data/local/tmp, без test-mode).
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
            ByteArrayOutputStream out = new ByteArrayOutputStream(4096);
            byte[] buf = new byte[1024];
            int r;
            while ((r = in.read(buf)) != -1) out.write(buf, 0, r);
            return out.toString("UTF-8");
        } catch (Throwable ignored) {
            return "";
        }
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
        boolean perebros = (presetNum == FixSensCoreLib.P_RAZOR || presetNum == FixSensCoreLib.P_ULTRA || chunkPx >= 45);
        boolean flickStop = (presetNum == FixSensCoreLib.P_SPRAY || presetNum == FixSensCoreLib.P_ROG);
        boolean balance = (presetNum == FixSensCoreLib.P_IOS);
        boolean rawOnly = (presetNum == FixSensCoreLib.P_RAW_IOS);

        // 1. Ползунок «Сила рывка / Переброс» (0..9 -> 0..4.5 мс)
        int predSteps = (predictDeci >= 10) ? (predictDeci / 10) : predictDeci;
        predSteps = Math.max(0, Math.min(9, predSteps));
        int effPredSteps = rawOnly ? 0
                : (perebros ? (predSteps > 0 ? predSteps : 6)
                : (flickStop ? (predSteps > 0 ? predSteps : 3) : predSteps));
        int predNs = Math.min(4500000, effPredSteps * 500000);
        int latNs = flickStop ? 500000 : 0;

        // 2. Ползунок «Характер ввода» (трекер скорости)
        String vt;
        if (rawOnly) vt = "raw";
        else if (perebros || chunkPx >= 35) vt = "impulse";
        else if (flickStop || chunkPx >= 15) vt = "int1";
        else vt = balance ? "int1" : "impulse";

        // 3. Ползунок «Профиль OEM» (240 / 360 / 480 Гц)
        int nzLvl = (nzCenti >= 100) ? (nzCenti / 100) : nzCenti;
        int oemHz = (nzLvl >= 5) ? 480 : (nzLvl >= 3 ? 360 : 240);

        // 4. Ползунок «Пайплайн кадра SF»
        int effSf = perebros ? Math.max(sfLevel, 200) : sfLevel;

        // 5. Безопасные системные таймауты (100..400 мс / 35..125 мс)
        int baseLp = perebros ? 100 : (balance ? 220 : (rawOnly ? 300 : 140));
        int lpMs = Math.max(100, Math.min(400, baseLp + settleMs * 6));
        int mpMs = Math.max(35, Math.min(125, 35 + filterPct));
        int minor = (perebros || (!flickStop && !balance && !rawOnly)) ? 0 : 1;
        int zeroSlop = (dzCenti == 0) ? 1 : 0;
        int safeHz = (devHz >= 90 && devHz <= 240) ? devHz : 0;

        String body = loadAssetScript(ctx, "sens/engine_apply.sh");
        if (body.isEmpty()) {
            // Fallback если ctx == null
            body = "settings put system increase_touch_sensitivity 1 >/dev/null 2>&1\n"
                 + "settings put secure long_press_timeout " + lpMs + " >/dev/null 2>&1\n"
                 + "setprop debug.input.disable_smoothing 1 >/dev/null 2>&1\n"
                 + "setprop debug.input.unbuffered_dispatch 1 >/dev/null 2>&1\n";
        }

        StringBuilder env = new StringBuilder(512);
        env.append("TP_RAW=").append(rawNoSmooth ? "1" : "0").append('\n');
        env.append("TP_OEM_BOOST=").append(oemBoost ? "1" : "0").append('\n');
        env.append("TP_VT=").append(vt).append('\n');
        env.append("TP_PRED_NS=").append(predNs).append('\n');
        env.append("TP_LAT_NS=").append(latNs).append('\n');
        env.append("TP_SF_LVL=").append(effSf).append('\n');
        env.append("TP_OEM_HZ=").append(oemHz).append('\n');
        env.append("TP_OEM_FAM=").append(detectOemFamily()).append('\n');
        env.append("TP_LP_MS=").append(lpMs).append('\n');
        env.append("TP_MP_MS=").append(mpMs).append('\n');
        env.append("TP_MINOR=").append(minor).append('\n');
        env.append("TP_ZERO_SLOP=").append(zeroSlop).append('\n');
        env.append("TP_DEV_HZ=").append(safeHz).append('\n');
        env.append("TP_GAMES='").append(collectGamesLine(ctx)).append("'\n");

        return wrapBase64Sh(null, env.toString() + body);
    }

    public static String buildResetCommand(Context ctx) {
        sApplied = false;
        String body = loadAssetScript(ctx, "sens/engine_reset.sh");
        if (body.isEmpty()) {
            body = "settings delete secure long_press_timeout >/dev/null 2>&1\n"
                 + "settings delete system min_refresh_rate >/dev/null 2>&1\n"
                 + "setprop debug.sf.latch_unsignaled 0 >/dev/null 2>&1\n";
        }
        String env = "TP_GAMES='" + collectGamesLine(ctx) + "'\n";
        return wrapBase64Sh(null, env + body);
    }

    public static boolean isApplied() {
        return sApplied;
    }
}
