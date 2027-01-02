package com.teleport.so2.p0;

import android.content.ContentResolver;
import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.provider.Settings;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;

/**
 * Аудит чистоты устройства перед матчем (защита траст-фактора пользователей).
 * Не требует Root и не оставляет следов в системе.
 */
public final class TrustGuardLib {
    private TrustGuardLib() {}

    private static String readProp(String key) {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"getprop", key});
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String line = r.readLine();
                p.waitFor();
                return line != null ? line.trim() : "";
            }
        } catch (Throwable ignored) {
            return "";
        }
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
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Возвращает список активных рисков для траст-фактора (пустой список = телефон чист). */
    public static List<String> auditRisks(Context ctx) {
        List<String> risks = new ArrayList<>();
        if (ctx == null) return risks;
        ContentResolver cr = ctx.getContentResolver();

        try {
            if (Settings.Global.getInt(cr, Settings.Global.ADB_ENABLED, 0) == 1) {
                risks.add("Выключи «Отладку по USB» в параметрах разработчика перед матчем");
            }
            if (Settings.Global.getInt(cr, "adb_wifi_enabled", 0) == 1) {
                risks.add("Выключи «Беспроводную отладку» (и останови Shizuku) перед матчем");
            }
            if (Settings.Global.getInt(cr, "touch_slop", -1) == 0
                    || Settings.Secure.getInt(cr, "touch_slop", -1) == 0
                    || Settings.Global.getInt(cr, "input_dispatch_timeout", -1) == 0) {
                risks.add("Остались старые аномальные настройки ввода — нажми сброс и перезагрузи телефон");
            }
            String acc = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (acc != null && !acc.trim().isEmpty()) {
                risks.add("Активен сторонний Accessibility-сервис (может снижать траст-фактор)");
            }
        } catch (Throwable ignored) {}

        if (isVpnActive(ctx)) {
            risks.add("Активен VPN / PingLock — отключи перед рейтинговым матчем");
        }
        if ("1".equals(readProp("debug.tp.active"))
                || "1".equals(readProp("debug.input.disable_smoothing"))
                || "1".equals(readProp("debug.sf.latch_unsignaled"))) {
            risks.add("В ОЗУ висят старые debug-свойства — сделай 1 перезагрузку телефона");
        }
        return risks;
    }

    public static boolean isEnvironmentClean(Context ctx) {
        return auditRisks(ctx).isEmpty();
    }
}
