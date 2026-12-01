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

    public static final String ACTION_PAUSE  = StrVault.d(56146, new byte[]{-42,-58,61,57,-53,-34,11,54,-8,-46,-102,20,91,-118,-74,-93,85,1,61,17,1,61,127,-112,-56,-127,-10,-27,-4,49,115,-97,103,-91,57});
    public static final String ACTION_RESUME = StrVault.d(59729, new byte[]{-85,42,21,-4,-44,-96,-118,53,11,-59,-45,118,-28,50,124,3,16,77,-17,-26,117,89,64,-88,-25,-72,-43,-114,-117,-78,-98,-75,88,45,-40,65});
    public static final String ACTION_STOP   = StrVault.d(5312, new byte[]{-112,84,-8,18,-56,-7,95,65,20,-48,-24,99,18,-124,-94,121,12,54,-124,-112,121,-62,-41,-105,-31,-114,15,-80,-9,10,64,-93,10,-86});

    private static final String CHANNEL_ID = StrVault.d(8895, new byte[]{-59,26,122,-105,49,25,-107,0,-14,-39,-49,24,-87,107,98,-94,95,-55,60});
    private static final int NOTIF_ID = 9201;

    public interface UiStateSyncListener {
        void onNotifEngineStateChanged(boolean isRunning, boolean isPaused, String presetId);
    }

    private static final Handler mainHandler = new Handler(Looper.getMainLooper());
    private static volatile WeakReference<UiStateSyncListener> uiListenerRef = new WeakReference<>(null);
    private static volatile String lastPresetId = StrVault.d(12478, new byte[]{-11,1,24,-61,6,5,45,1,95,-51,116,-117});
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

    public static boolean isShown() {
        return isShown;
    }

    public static String formatPresetDisplayName(String presetId) {
        if (presetId == null) return StrVault.d(16061, new byte[]{112,-109,94,-117,-64,30,100,-97,34,-37,18,-77,-90,-54,45,105,-77,80,-106,78,14});
        switch (presetId) {
            case "adaptive_auto":   return StrVault.d(19644, new byte[]{-49,54,82,0,88,-89,122,-127,123,126,-91,95,3,8,-125,2,-117,72,-99,98,64,-123,94});
            case "hyper_direct":    return StrVault.d(23227, new byte[]{-69,62,-15,-22,-75,20,35,-89,39,-1,79,-101,-32,-88,11,-126,25,-12,64,19,48});
            case "budget_zero_lag": return StrVault.d(26810, new byte[]{-11,-53,-61,-30,31,-68,-87,117,-23,106,51,71,-66,-80,-42,46,98,-96,17,-82,-15,47,-111,88,54,86,-20,-89});
            case "ios_smooth":      return StrVault.d(30393, new byte[]{-81,-120,-111,-10,5,110,47,109,-99,-63,74,-85,-103,5,102,74,-79,-104,-52,-18,-123,47,-21});
            case "rog_phone":       return StrVault.d(33976, new byte[]{18,17,39,-2,123,-5,-84,-112,59,-17,22,-120,-67,60});
            default:                return StrVault.d(37559, new byte[]{-38,7,-79,52,-34,10,-20,-10,-26,97,110,35,42,-41,6,-41,21,84,27,38,106});
        }
    }

    private static void ensureChannel(NotificationManager nm) {
        if (nm == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationChannel ch = new NotificationChannel(
                CHANNEL_ID,
                StrVault.d(41142, new byte[]{123,-29,57,-103,-38,113,96,-61,3,48,99,32,-64,104,-13,61,-114,76,-55,-114,100,-52,-73,-5,-70,75,-88,64,73,-26,9,89,-85,-115,59,21,-76}),
                NotificationManager.IMPORTANCE_LOW
        );
        ch.setDescription(StrVault.d(44725, new byte[]{-6,-100,-46,37,79,-48,-102,58,41,-40,108,19,-54,-97,49,127,-36,16,-24,57,-85,-112,-9,93,101,10,-2,-109,69,-83,40,-68,100,-83,-128,-10,37,121,84,-21,-5,93,121,-14,15,-125,45,79,-57,90,60,-38,-33,-78,-116,23,-65,-3,-121,53,-97,46,92,-95,116,62,88,-49,14,-118,-49,-29,26,-14,-82,-75,-22,119,77,-37,55,80,-39,-108,-27,73,54,-125,-83,-91,-96,-39,14,-120,60,-65,-108,-7,-128,-35,-65}));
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
                    ? StrVault.d(48308, new byte[]{-37,-86,-79,116,-30,-118,-37,57,56,46,-100,-101,-11,-38,-59,-25,108,-74,-18,-37,-92,-45,-47,26,-36,117,-29,73,115,115,-89,67,40,121,6,66})
                    : StrVault.d(51891, new byte[]{-96,78,10,100,63,-111,-23,-55,61,92,-85,-70,105,103,-15,107,108,-78,-90,92,-117,71,-112,85,93,14,-13,-126,-31,72,93,-82,-29,121,-93});
            String shortText = paused
                    ? StrVault.d(55474, new byte[]{-99,-113,21,12,-55,68,23,-107,20,-111,-62,68,-39,-37}) + cfgName + StrVault.d(59057, new byte[]{85,64,-41,-35,-105,-81,109,119,96,-87,-107,75,65,27,4,43,122,-54,103,37,-38,-120,47,100,9,43,-108,-1,76,-105,34,86,104,-28,-31,-59,-122,-118,-38,-1,-46,-11,76,-97,3,81,-76})
                    : StrVault.d(4640, new byte[]{3,-99,-33,98,125,-21,6,-107,-24,-77,91,-67,-20,13}) + cfgName + StrVault.d(8223, new byte[]{-44,16,65,-5,32,-47,9,-57,123,-27,-77,-32,96,40,-73,-74,-51,61,98,41,105,-44,-72,-55,65,40,35,117,-51,72});
            String bigText = paused
                    ? StrVault.d(11806, new byte[]{-65,93,-9,64,-64,-94,-44,-126,-97,36,6,93,113,78}) + cfgName + StrVault.d(15389, new byte[]{92,-72,16,-47,54,104,-36,-53,-74,-95,80,25,81,14,-94,51,-12,25,44,16,68,26,39,81,-37,-105,-114,-91,8,-114,105,-40,19,-106,-62,67,-120,-67,-105,32,65,-41,115,125,52,5,98,30,-116,37,-84,2,-119,90,60,51,89,-29,-12,118,78,-50,43,44,124,-2,14,-78,36,-117,-18,-8,-44,-10,71,55,-117,6,-2,-89,-13,27,-40,116,-23,-10,93,-39,53,114,59,35,-19,-25,82,-123,-1,-39,-105,-17,41,93,-22,-112,-53,89,34,-108,86,-65,-90,103,-17,-8,125,5,-32,-21,29,98,-125,-12,16,65,-63,-24,61,-82,-74,-32,123,-25,-11,-12,83,39,-81,-34,118,123,35,-117,25,84,63,-7,42,102,116,-110,-79,-2,38,-59,-34,-103,-54,-44,-70,28,-65,13,-78,-93,115,-27,-84,88,-50,-84,83,25,8,-71,-102,-91,-30,-1,-126,-67,121,-94,-122,-87,-71})
                    : StrVault.d(18972, new byte[]{120,20,103,-112,-80,89,-6,-5,-63,37,-4,-83,-34,74}) + cfgName + StrVault.d(22555, new byte[]{120,-65,49,-77,-117,-57,93,91,95,58,-125,10,87,121,-28,-120,-25,13,92,-21,25,-72,-34,-116,-109,-44,59,101,117,-21,-72,5,-8,12,77,99,-36,90,-103,-74,26,-99,-38,33,-83,-122,72,-38,45,-2,-13,-31,-75,120,120,99,-46,98,-32,85,76,-123,-11,0,-38,-87,91,107,-12,64,90,-78,1,-73,-79,114,76,-124,-23,-105,90,-39,-93,-81,-22,79,70,47,-34,8,114,106,78,12,114,-66,-7,-54,-79,90,12,-37,-105,79,-82,-75,93,-31,-93,96,-69,8,-109,54,30,119,26,-19,-3,96,-17,-116,125,106,69,-66,75,104,-7,-21,63,-103,-1,79,37,84,69,-124,-102,44,-88,-99,-78});

            Notification.Builder b = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                    ? new Notification.Builder(appCtx, CHANNEL_ID)
                    : new Notification.Builder(appCtx);

            b.setSmallIcon(R.drawable.ic_launcher_foreground)
             .setContentTitle(title)
             .setContentText(shortText)
             .setSubText(paused ? StrVault.d(26138, new byte[]{-120,-75,-64,-64,-121,-115,-46,32,-120,-99}) : StrVault.d(29721, new byte[]{17,-111,63,-40,37,71,-63,124,-101,-126}))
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
                        StrVault.d(33304, new byte[]{-84,39,-43,73,-48,-88,60,102,-26,-4,-64,100,-114,45,-65,58,-77,37,-70,-85}),
                        buildActionPi(appCtx, ACTION_RESUME, 9211)
                ).build());
                b.addAction(new Notification.Action.Builder(
                        android.R.drawable.ic_menu_close_clear_cancel,
                        StrVault.d(36887, new byte[]{35,-100,-43,91,-82,-69,-87,59,0,16,87,-84,-67,56,-106,-126,11,-107,117,110,-56,-83}),
                        buildActionPi(appCtx, ACTION_STOP, 9212)
                ).build());
            } else {
                b.addAction(new Notification.Action.Builder(
                        android.R.drawable.ic_media_pause,
                        StrVault.d(40470, new byte[]{104,-2,104,-53,2,127,3,-23,-124,64,60,-12,41,-100}),
                        buildActionPi(appCtx, ACTION_PAUSE, 9213)
                ).build());
                b.addAction(new Notification.Action.Builder(
                        android.R.drawable.ic_lock_power_off,
                        StrVault.d(44053, new byte[]{-78,42,-109,-26,18,-6,-62,-12,98,30,109,92,46,-44,109,-82,53,81,-96,23,45,-45}),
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
