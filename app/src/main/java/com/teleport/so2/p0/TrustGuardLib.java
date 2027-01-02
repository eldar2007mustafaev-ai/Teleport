package com.teleport.so2.p0;

import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Color;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.provider.Settings;
import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class TrustGuardLib {
    public static final int LEVEL_GREEN = 0;
    public static final int LEVEL_YELLOW = 1;
    public static final int LEVEL_RED = 2;

    public static final class TrustBadge {
        public final int level;
        public final String label;
        public final int textColor;
        public final int bgColor;

        public TrustBadge(int level, String label, int textColor, int bgColor) {
            this.level = level;
            this.label = label;
            this.textColor = textColor;
            this.bgColor = bgColor;
        }
    }

    private TrustGuardLib() {}

            /** Бейдж траста для Сенсы и карточек пресетов: Демон = Красный, Debug/Дёрганный = Жёлтый, Чистый SH/Сток = Зелёный. */
    public static TrustBadge badgeForConfig(String configId, boolean daemonEnabled) {
        String id = configId == null ? "" : configId.toLowerCase(Locale.US);
        if (daemonEnabled || id.contains("daemon") || id.contains("демон")) {
            return new TrustBadge(
                    LEVEL_RED,
                    "● Траст: Красный · Демон (Риск в рейтинге)",
                    Color.rgb(255, 115, 110),
                    Color.argb(66, 255, 68, 62)
            );
        }
        if (id.contains("yellow") || id.contains("debug") || id.contains("дёрган") || id.contains("дерган") || id.contains("jitter") || id.contains("godmode")) {
            return new TrustBadge(
                    LEVEL_YELLOW,
                    "● Траст: Жёлтый · Debug SH (сброс ребутом)",
                    Color.rgb(255, 214, 102),
                    Color.argb(54, 255, 196, 61)
            );
        }
        if (id.contains("clean") || id.contains("stock") || id.contains("чистый") || id.contains("сток")) {
            return new TrustBadge(
                    LEVEL_GREEN,
                    "● Траст: Зелёный · Чисто для Warden",
                    Color.rgb(110, 245, 168),
                    Color.argb(50, 56, 224, 130)
            );
        }
        return new TrustBadge(
                LEVEL_GREEN,
                "● Траст: Зелёный · Чистый SH (Безопасно)",
                Color.rgb(110, 245, 168),
                Color.argb(48, 56, 224, 130)
        );
    }

    /** Бейдж траста для раздела «Графика и текстуры». */
    public static TrustBadge badgeForGraphics(boolean enabled, int lodLevel, int scalePct, boolean downscaleOn) {
        if (!enabled && !downscaleOn && scalePct >= 100 && lodLevel <= 0) {
            return new TrustBadge(
                    LEVEL_GREEN,
                    "● Траст: Зелёный (Сток)",
                    Color.rgb(110, 245, 168),
                    Color.argb(46, 56, 224, 130)
            );
        }
        if (downscaleOn || scalePct <= 60 || lodLevel >= 20) {
            return new TrustBadge(
                    LEVEL_RED,
                    "● Траст: Красный (Риск графики)",
                    Color.rgb(255, 115, 110),
                    Color.argb(58, 255, 68, 62)
            );
        }
        return new TrustBadge(
                LEVEL_YELLOW,
                "● Траст: Средний (Лёгкий мод)",
                Color.rgb(255, 214, 102),
                Color.argb(48, 255, 196, 61)
        );
    }

    private static String readProp(String key) {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"getprop", key});
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String line = r.readLine();
                p.waitFor();
                return line != null ? line.trim() : "";
            }
        } catch (Throwable ignored) { return ""; }
    }

    public static boolean isVpnActive(Context ctx) {
        if (ctx == null) return false;
        try {
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            Network net = cm.getActiveNetwork();
            if (net == null) return false;
            NetworkCapabilities nc = cm.getNetworkCapabilities(net);
            return nc != null && nc.hasTransport(NetworkCapabilities.TRANSPORT_VPN);
        } catch (Throwable ignored) { return false; }
    }

    public static List<String> auditRisks(Context ctx) {
        List<String> risks = new ArrayList<>();
        if (ctx == null) return risks;
        ContentResolver cr = ctx.getContentResolver();

        try {
            if (Settings.Global.getInt(cr, Settings.Global.ADB_ENABLED, 0) == 1) {
                risks.add("Включена «Отладка по USB» — выключи перед матчем");
            }
            if (Settings.Global.getInt(cr, "adb_wifi_enabled", 0) == 1) {
                risks.add("Включена «Беспроводная отладка» / Shizuku — выключи перед матчем");
            }
            if (Settings.Global.getInt(cr, "touch_slop", -1) == 0
                    || Settings.Secure.getInt(cr, "touch_slop", -1) == 0
                    || Settings.Global.getInt(cr, "input_dispatch_timeout", -1) == 0
                    || Settings.Global.getInt(cr, "block_untrusted_touches", -1) == 0) {
                risks.add("Найдены старые грязные настройки ввода — нажми «Очистить следы»");
            }
            String acc = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (acc != null && !acc.trim().isEmpty()) {
                risks.add("Активен сторонний Accessibility-сервис (может снижать траст)");
            }
        } catch (Throwable ignored) {}

        if (isVpnActive(ctx)) {
            risks.add("Активен VPN / PingLock — отключи перед рейтингом");
        }
        if ("1".equals(readProp("debug.tp.active"))
                || "1".equals(readProp("debug.input.disable_smoothing"))
                || "1".equals(readProp("debug.sf.latch_unsignaled"))
                || !readProp("debug.velocitytracker.strategy").isEmpty()) {
            risks.add("В ОЗУ висят старые debug-свойства — сделай 1 перезагрузку телефона");
        }
        File tmp = new File("/data/local/tmp");
        File[] leftover = tmp.listFiles((d, name) ->
                name.startsWith("tp_") || name.startsWith("touch_input_mapper"));
        if (leftover != null && leftover.length > 0) {
            risks.add("В /data/local/tmp остались старые .sh — нажми «Очистить следы»");
        }
        if (!AppIntegrityGuard.isAppSafe(ctx)) {
            risks.add("Обнаружен отладчик/хук или модификация пакета APK");
        }
        return risks;
    }

    public static boolean isEnvironmentClean(Context ctx) {
        return auditRisks(ctx).isEmpty();
    }

    public static String buildQuickCleanCommand() {
        String script = "#!/system/bin/sh\n"
                + "cmd device_config set_sync_disabled_for_tests none >/dev/null 2>&1\n"
                + "for k in touch_slop input_dispatch_timeout; do\n"
                + "  settings delete secure \"$k\" >/dev/null 2>&1\n"
                + "  settings delete global \"$k\" >/dev/null 2>&1\n"
                + "  settings delete system \"$k\" >/dev/null 2>&1\n"
                + "done\n"
                + "settings delete global block_untrusted_touches >/dev/null 2>&1\n"
                + "settings put system pointer_speed 0 >/dev/null 2>&1\n"
                + "rm -f /data/local/tmp/tp_*.sh /data/local/tmp/touch_input_mapper* >/dev/null 2>&1\n";
        return TouchInputMapper.wrapBase64Sh(null, script);
    }
}
