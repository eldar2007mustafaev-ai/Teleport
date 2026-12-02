package com.teleport.so2;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.lang.ref.WeakReference;

/**
 * Premium Notification Shade Controller for Teleport PRO.
 * - Shows active config name, live uptime chronometer & status
 * - Actions: [Pause / Resume] (keeps notification, turns OFF in app) & [Stop] (turns OFF & dismisses)
 */
public final class TeleportNotifControl {

    public static final String ACTION_PAUSE  = "com.teleport.so2.action.NOTIF_PAUSE";
    public static final String ACTION_RESUME = "com.teleport.so2.action.NOTIF_RESUME";
    public static final String ACTION_STOP   = "com.teleport.so2.action.NOTIF_STOP";

    private static final String CHANNEL_ID = "so2_engine_ctrl_v92";
    private static final int NOTIF_ID = 9201;

    public interface UiStateSyncListener {
        void onNotifEngineStateChanged(boolean isRunning, boolean isPaused, String presetId);
    }

    private static final Handler mainHandler = new Handler(Looper.getMainLooper());
    private static volatile WeakReference<UiStateSyncListener> uiListenerRef = new WeakReference<>(null);
    private static volatile String lastPresetId = "hyper_direct";
    private static volatile boolean isShown = false;
    private static volatile boolean isPausedState = false;
    private static volatile long activeSinceMs = 0L;

    private TeleportNotifControl() {}

    public static void attachUiListener(UiStateSyncListener listener) {
        uiListenerRef = new WeakReference<>(listener);
    }

    public static String getLastPresetId() {
        return lastPresetId;
    }

    public static boolean isPaused() {
        return isPausedState;
    }

    public static String formatPresetDisplayName(String presetId) {
        if (presetId == null) return "1 · БРИТВА PRO";
        switch (presetId) {
            case "hyper_direct":     return "1 · БРИТВА PRO";
            case "direct_1to1":      return "2 · ТОЧНЫЙ 1:1";
            case "vacuum_flick":     return "3 · ВАКУУМ-ФЛИК";
            case "magnet_head":      return "4 · МАГНИТ-ХЭД";
            case "stable_kalman":    return "5 · ЛЁГКИЙ СПРЕЙ";
            case "stable_antidrift": return "6 · СТАЛЬНОЙ ЗАЖИМ";
            default:                 return "1 · БРИТВА PRO";
        }
    }

    private static void ensureChannel(NotificationManager nm) {
        if (nm == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationChannel ch = new NotificationChannel(
                CHANNEL_ID,
                "Teleport PRO • Управление",
                NotificationManager.IMPORTANCE_LOW
        );
        ch.setDescription("Быстрая пауза и выключение активного конфига из шторки");
        ch.setShowBadge(false);
        ch.setSound(null, null);
        ch.enableVibration(false);
        ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(ch);
    }

    private static PendingIntent buildActionPi(Context ctx, String action, int reqCode) {
        Intent i = new Intent(ctx, TeleportControlReceiver.class);
        i.setAction(action);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        return PendingIntent.getBroadcast(ctx, reqCode, i, flags);
    }

    private static PendingIntent buildOpenAppPi(Context ctx) {
        Intent open = new Intent(ctx, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        return PendingIntent.getActivity(ctx, 9200, open, flags);
    }

    @SuppressWarnings("deprecation")
    public static void showActive(Context ctx, String presetId) {
        if (ctx == null) return;
        Context appCtx = ctx.getApplicationContext();
        if (presetId != null && !presetId.isEmpty()) {
            lastPresetId = presetId;
        }
        isShown = true;
        isPausedState = false;
        activeSinceMs = System.currentTimeMillis();
        renderNotification(appCtx, false);
    }

    public static void showPaused(Context ctx, String presetId) {
        if (ctx == null) return;
        Context appCtx = ctx.getApplicationContext();
        if (presetId != null && !presetId.isEmpty()) {
            lastPresetId = presetId;
        }
        isShown = true;
        isPausedState = true;
        renderNotification(appCtx, true);
    }

    public static void dismiss(Context ctx) {
        isShown = false;
        isPausedState = false;
        if (ctx == null) return;
        try {
            NotificationManager nm = (NotificationManager) ctx.getApplicationContext().getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.cancel(NOTIF_ID);
            }
        } catch (Throwable ignored) {}
    }

    @SuppressWarnings("deprecation")
    private static void renderNotification(Context appCtx, boolean paused) {
        try {
            NotificationManager nm = (NotificationManager) appCtx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            ensureChannel(nm);

            String cfgName = formatPresetDisplayName(lastPresetId);
            String title = paused
                    ? "⏸ Teleport PRO • НА ПАУЗЕ"
                    : "⚡ Teleport PRO • АКТИВЕН";
            String shortText = paused
                    ? "Конфиг: " + cfgName + " • В приложении выключено"
                    : "Конфиг: " + cfgName + " • Инжект 1.00x (18ms)";
            String bigText = paused
                    ? "Конфиг: " + cfgName + "\nСтатус: На паузе (выключено в приложении)\nНажми «Включить» для запуска или «Выключить», чтобы убрать."
                    : "Конфиг: " + cfgName + "\nСтатус: Активен • 1.00x • Стоп 18ms\nНажми «Пауза» или «Выключить» прямо из шторки.";

            Notification.Builder b = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                    ? new Notification.Builder(appCtx, CHANNEL_ID)
                    : new Notification.Builder(appCtx);

            b.setSmallIcon(R.drawable.ic_launcher_foreground)
             .setContentTitle(title)
             .setContentText(shortText)
             .setSubText(paused ? "ПАУЗА" : "LIVE 1.00x")
             .setStyle(new Notification.BigTextStyle().bigText(bigText))
             .setContentIntent(buildOpenAppPi(appCtx))
             .setOngoing(true)
             .setOnlyAlertOnce(true)
             .setAutoCancel(false);

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                b.setColor(paused ? 0xFFF59E0B : 0xFF38BDF8);
                b.setVisibility(Notification.VISIBILITY_PUBLIC);
                b.setCategory(Notification.CATEGORY_SERVICE);
            }
            if (!paused && activeSinceMs > 0L) {
                b.setWhen(activeSinceMs);
                b.setShowWhen(true);
                b.setUsesChronometer(true);
            } else {
                b.setShowWhen(false);
                b.setUsesChronometer(false);
            }

            try {
                Bitmap bmp = BitmapFactory.decodeResource(appCtx.getResources(), R.drawable.ic_launcher);
                if (bmp != null) {
                    b.setLargeIcon(bmp);
                }
            } catch (Throwable ignored) {}

            if (paused) {
                b.addAction(new Notification.Action.Builder(
                        android.R.drawable.ic_media_play,
                        "▶ Включить",
                        buildActionPi(appCtx, ACTION_RESUME, 9211)
                ).build());
                b.addAction(new Notification.Action.Builder(
                        android.R.drawable.ic_menu_close_clear_cancel,
                        "✕ Выключить",
                        buildActionPi(appCtx, ACTION_STOP, 9212)
                ).build());
            } else {
                b.addAction(new Notification.Action.Builder(
                        android.R.drawable.ic_media_pause,
                        "⏸ Пауза",
                        buildActionPi(appCtx, ACTION_PAUSE, 9213)
                ).build());
                b.addAction(new Notification.Action.Builder(
                        android.R.drawable.ic_lock_power_off,
                        "⏻ Выключить",
                        buildActionPi(appCtx, ACTION_STOP, 9214)
                ).build());
            }

            nm.notify(NOTIF_ID, b.build());
        } catch (Throwable ignored) {}
    }

    static void notifyUiState(final boolean running, final boolean paused, final String presetId) {
        final UiStateSyncListener l = uiListenerRef.get();
        if (l != null) {
            mainHandler.post(() -> {
                try {
                    l.onNotifEngineStateChanged(running, paused, presetId);
                } catch (Throwable ignored) {}
            });
        }
    }
}
