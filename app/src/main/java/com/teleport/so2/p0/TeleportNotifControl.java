package com.teleport.so2.p0;

import com.teleport.so2.*;
import com.teleport.so2.p2.*;
import com.teleport.so2.p4.*;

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

public final class TeleportNotifControl {

    public static final String ACTION_PAUSE     = StrVault.d(40925, new byte[]{-57,-110,-69,34,25,47,64,-121,9,-98,-90,-60,19,29,-72,61,-43,-70,-13,21,27,-28,-99,-117,122,-2,-37,-101,-72,-78,110,-59,-108,38,21});
    public static final String ACTION_RESUME    = StrVault.d(5202, new byte[]{41,-1,18,70,60,-9,86,-107,45,-85,-67,13,64,-5,-93,-44,-34,110,-42,26,28,-46,-102,-71,-67,-94,93,-36,-39,-50,-120,-54,8,-100,-122,85});
    public static final String ACTION_STOP      = StrVault.d(58161, new byte[]{93,-103,60,-27,-8,102,-39,-113,61,100,72,-42,-92,-61,9,-11,-38,-128,22,114,9,86,-29,-122,-11,107,-18,86,83,115,32,-69,-26,12});
    public static final String ACTION_SAVE_CLIP = StrVault.d(33768, new byte[]{-102,42,38,90,104,8,-61,-11,-61,-109,-59,43,-61,112,-65,-42,-61,-30,104,-58,54,-5,65,-71,-50,127,-102,65,-94,123,-68,39,-11,57,8,-58,14,-117,81});

    private static final String CHANNEL_ID = StrVault.d(40945, new byte[]{105,98,1,5,125,68,24,95,35,-20,7,-50,-102,52,-116,-123,54,-14,17});
    public static final int NOTIF_ID = 9201;

    public interface UiStateSyncListener {
        void onNotifEngineStateChanged(boolean isRunning, boolean isPaused, String presetId);
    }

    private static final Handler mainHandler = new Handler(Looper.getMainLooper());
    private static volatile WeakReference<UiStateSyncListener> uiListenerRef = new WeakReference<>(null);
    private static volatile String lastPresetId = StrVault.d(3232, new byte[]{123,37,-34,75,-92,-116,22,89,94,-84,-47,-108});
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
        if (presetId == null) return StrVault.d(23812, new byte[]{-98,53,60,-83,94,-93,-86,-33,17,124,118,-29,65,-96,67,-84,-125,-31,-125,-15,-25});
        if (StrVault.d(40260, new byte[]{-75,39,-114,-50,-17,4,58,-74,-127,-60,-29,75,59}).equals(presetId)) return StrVault.d(34064, new byte[]{-101,-80,85,-118,-19,-76,-66,45,98,21,51,102,3,51,82,67,-102,83,-41,123,71,56});
        if (StrVault.d(12328, new byte[]{78,43,-96,45,7,40,-116,81,46,-45,-36,119}).equals(presetId))  return StrVault.d(7442, new byte[]{106,-85,109,13,-28,3,100,119,-115,-108,-34,-38,-106,78,16,112});
        if (StrVault.d(17546, new byte[]{-57,-57,-117,1,-125,-27,3,-81,-4,-83}).equals(presetId))    return StrVault.d(42857, new byte[]{-73,125,11,-7,-75,-34,-108,64,2,-122,-88,-117,-52,-59,-109,14,-14,78});
        if (StrVault.d(57603, new byte[]{67,-70,-33,15,46,-90,-92,45,30}).equals(presetId))     return StrVault.d(60839, new byte[]{97,-71,62,-3,51,-13,-91,-49,-71});
        if (StrVault.d(61427, new byte[]{83,118,56,23,10,-26,-78,78,-76,-66,127}).equals(presetId))   return StrVault.d(30047, new byte[]{-90,40,-35,-95,-102,-5,-70,75,55,-108,51,10,-95,15,115,-94,-71,-44,27,-98,40});
        return StrVault.d(52834, new byte[]{-57,75,100,11,-34,-85,-22,90,84,94,46,-102,-90,-73,36,-121});
    }

    private static void ensureChannel(NotificationManager nm) {
        if (nm == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationChannel ch = new NotificationChannel(
                CHANNEL_ID,
                StrVault.d(31475, new byte[]{41,-121,50,-95,-10,113,-10,28,124,-10,-86,37,84,-29,-78,-126,-117,50,62,54,-95,104,87,-120,-38,-92,82,-18,55,-45,-73,-98,85,-121,-111,-6,68}),
                NotificationManager.IMPORTANCE_LOW
        );
        ch.setDescription(StrVault.d(46253, new byte[]{13,63,-35,43,-17,37,-108,96,5,47,93,-60,-52,86,-60,-92,88,32,-89,48,-89,21,-98,117,-97,66,-16,-97,-108,107,12,78,-54,93,-1,26,111,-4,-25,7,124,-107,-7,15,31,12,-23,-14,91,77,-96,68,-59,-124,48,91,117,-26,-57,-30,-109,65,120,-83,-41,-60,-21,74,-74,16,20,-14,81,52,-40,-114,-13,-73,-78,43,-93,-26,113,-72,95,-118,36,-35,-17,127,95,-12}));
        ch.setShowBadge(false);
        ch.setSound(null, null);
        ch.enableVibration(false);
        ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(ch);
    }

    private static PendingIntent buildActionPi(Context ctx, String action, int reqCode) {
        Intent i = new Intent(ctx, lI0O.class);
        i.setAction(action);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        return PendingIntent.getBroadcast(ctx, reqCode, i, flags);
    }

    private static PendingIntent buildOpenAppPi(Context ctx) {
        Intent open = new Intent(ctx, Il0O.class);
        open.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        return PendingIntent.getActivity(ctx, 9200, open, flags);
    }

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

    public static void refreshIfNeeded(Context ctx) {
        if (ctx == null) return;
        Context appCtx = ctx.getApplicationContext();
        if (ReplayBufferEngine.isRunning()) {
            boolean paused = !isShown || isPausedState;
            renderNotification(appCtx, paused);
        } else if (isShown) {
            renderNotification(appCtx, isPausedState);
        }
    }

    public static void refreshAfterReplayStopped(Context ctx) {
        if (ctx == null) return;
        Context appCtx = ctx.getApplicationContext();
        if (isShown) {
            renderNotification(appCtx, isPausedState);
        } else {
            dismissAll(appCtx);
        }
    }

    public static void dismiss(Context ctx) {
        isShown = false;
        isPausedState = false;
        if (ctx == null) return;
        Context appCtx = ctx.getApplicationContext();
        if (ReplayBufferEngine.isRunning()) {
            renderNotification(appCtx, true);
            return;
        }
        dismissAll(appCtx);
    }

    public static void dismissAll(Context ctx) {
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

    public static Notification buildNotificationForReplayService(Context ctx) {
        Context appCtx = ctx.getApplicationContext();
        NotificationManager nm = (NotificationManager) appCtx.getSystemService(Context.NOTIFICATION_SERVICE);
        ensureChannel(nm);
        boolean paused = !isShown || isPausedState;
        return buildNotificationObject(appCtx, paused, true);
    }

    private static void renderNotification(Context appCtx, boolean paused) {
        try {
            NotificationManager nm = (NotificationManager) appCtx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            ensureChannel(nm);
            nm.notify(NOTIF_ID, buildNotificationObject(appCtx, paused, ReplayBufferEngine.isRunning()));
        } catch (Throwable ignored) {}
    }

    @SuppressWarnings("deprecation")
    private static Notification buildNotificationObject(Context appCtx, boolean paused, boolean replayActive) {
        String cfgName = formatPresetDisplayName(lastPresetId);
        String title;
        String shortText;
        String bigText;

        if (replayActive) {
            title = paused
                    ? StrVault.d(9170, new byte[]{44,18,27,-44,38,-22,53,-20,-109,-79,-99,107,-60,-43,91,112,110,-88,26,-27,60,126,63,-43,65,-29,40,107,121,50,-56,-79,-56,-97,101,-107,62})
                    : StrVault.d(61241, new byte[]{91,-54,103,-28,-46,-27,-70,36,31,73,110,87,-77,33,90,22,17,-9,-128,64,124,80,76,53,-16,73,-84,45,52,108,-107,-9,41,70,-17,-54,54,-43,125,-71,124,-124});
            shortText = paused
                    ? StrVault.d(17611, new byte[]{-100,89,-19,-46,57,48,2,-65,-84,-4,41,-126,68,72,104,-30,18,51,-52,22,49,-86,58,43,6,4,112,-21,-94,-60,111,12,-25,-82,71,-107,-96,-80,123,-73,27,-94,-90,-34,-39,24,63,103,98,66,-51,-21,-64,-95,-60,53,71,-72,27,-103,18,-112})
                    : (StrVault.d(9286, new byte[]{-94,68,-76,-113,50,-24,-35,-67,83,113,126,-51,-96,107}) + cfgName + StrVault.d(58526, new byte[]{107,123,95,26,-119,81,-29,-23,-106,81,8,-83,-68,17,-116,-51,65,56,-58,-39,-36,-93,-16,-18,37,71,7,121}));
            bigText = paused
                    ? StrVault.d(16534, new byte[]{46,69,-82,-120,47,55,50,83,-36,74,15,91,-55,112,-59,125,21,-52,117,116,-12,96,-125,69,85,110,-72,81,19,-19,55,-25,59,-47,-47,120,54,62,-28,17,4,-91,-120,-110,-91,-36,102,-127,107,-112,70,85,-77,39,19,-39,-70,-46,-71,-49,68,-106,-85,-51,33,108,95,17,125,21,3,-69,-75,-23,33,-80,37,-29,25,121,-26,-24,17,-35,83,54,-103,79,16,124,75,-128,99,-57,58,46,62,-85,10,-14,116,-117,-108,36,-2,-76,9,102,108,-38,-35,118,97,-13,22,-28,-41,23,20,-41,62,96,-10,-115,21,92,-8,-72,16,126,-52,92,-114,121,98,89,69,-25,3,61,-62,-7,43,5,-27,-26,-60,7,-35,-19,-47,58})
                    : (StrVault.d(46459, new byte[]{119,-91,127,125,24,76,12,112,17,87,-110,-77,3,-79}) + cfgName + StrVault.d(23521, new byte[]{15,48,-28,-38,-70,93,-89,-52,-118,98,83,-14,48,-6,0,34,71,-5,122,-40,-72,100,57,93,-80,52,-17,-49,-59,19,-52,-124,-88,-88,-82,31,87,116,-89,67,-83,111,-3,-80,61,-80,107,21,-24,95,18,-54,81,16,-82,-121,-71,-79,109,-16,-111,-81,-41,-6,113,-51,39,-6,-41,93,-105,-116,-118,22,-81,122,-85,13,-24,117,9,66,39,80,-9,-13,118,53,-61,65,-87,91,6,62,-24,88,109,-125,-65,116,37,-125,90,49,38,75,109,-128,-39,67,-30,-77,-15,-112,40,-21,-8,77,34,73,-10,21,74,-55,-117,-27,52,-109,-107,85,-98,47,-64,58,77,-64,73,-85,123,94,118,-35,49,-22,-32,-109,47,-29,-75,-26,-27,66,79,-41,85}));
        } else {
            title = paused
                    ? StrVault.d(26910, new byte[]{-88,-33,52,-123,-9,5,30,-52,38,70,41,-115,86,-37,13,-51,-17,-90,-96,115,38,-95,-73,2,-68,50,34,-45,-66,-115,-34,-123,-11,104,-50,10})
                    : StrVault.d(16808, new byte[]{-56,-25,28,42,29,-96,-120,7,-8,42,54,69,70,3,-41,-35,94,-51,93,69,-109,-60,-24,13,-109,4,77,-59,53,-116,106,55,122,76,13});
            shortText = paused
                    ? (StrVault.d(7665, new byte[]{-28,61,-19,50,-22,-31,44,88,51,-53,102,-24,-78,-12}) + cfgName + StrVault.d(8781, new byte[]{70,69,-23,-103,-56,127,81,13,-111,-122,60,-100,35,-27,-21,42,-51,-37,-36,-91,5,57,46,-84,-92,38,64,94,19,-120,-75,-124,52,-117,-83,30,102,-65,120,-82,90,-61,104,-121,55,89,113}))
                    : (StrVault.d(52604, new byte[]{106,70,-46,105,60,-35,96,-46,122,7,-69,-56,38,5}) + cfgName + StrVault.d(44807, new byte[]{-23,-80,-70,-73,31,-58,77,83,-49,-46,33,11,-85,122,68,119,112,-113,-97,88,-122,-122,-38,-117,35,28,-76,104,-26,125}));
            bigText = paused
                    ? (StrVault.d(53004, new byte[]{-81,63,-25,96,70,85,-51,-118,-59,78,-114,-93,-127,-112}) + cfgName + StrVault.d(45434, new byte[]{40,-116,-46,59,5,41,-97,-93,28,78,-59,93,-105,101,-59,17,3,-99,-53,13,45,-76,-64,19,-37,62,14,5,108,-61,72,84,-53,-21,-30,14,64,-91,127,46,-110,25,88,95,-68,-75,-69,57,44,-3,110,-21,-82,-113,-15,-84,7,-53,-41,-12,-52,-102,33,-25,95,-73,-93,-100,85,0,51,-117,53,-78,57,71,-54,-68,-22,104,-17,-80,-12,-95,51,-65,11,126,-90,-56,-122,95,-21,-112,-99,-82,94,91,-76,-15,82,30,72,-128,67,-124,32,22,-124,-54,72,80,123,75,-2,14,105,-117,4,96,-34,-117,113,107,-128,-17,68,40,101,-90,-25,105,119,50,10,107,56,87,-84,-73,-84,31,92,38,-110,-113,47,77,96,-90,105,76,25,110,-23,-44,101,-77,-4,89,-19,31,-40,112,103,-93,63,-10,39,57,-23,-12,92,-12,93,108,-82,81,-50,-74,12,97,-118,88,-54}))
                    : (StrVault.d(9292, new byte[]{-51,-108,87,78,100,92,-15,111,-117,75,-58,74,12,65}) + cfgName + StrVault.d(15427, new byte[]{-113,26,-9,-128,107,31,61,109,-107,89,-63,103,75,-122,101,-86,0,-118,123,-86,92,-42,-108,49,126,-34,87,89,-8,-6,91,-8,123,96,-48,74,-67,107,85,68,75,6,-79,119,88,80,-93,43,117,120,-105,-109,-69,30,-118,34,30,60,72,-96,30,-80,-116,-69,13,-95,-63,-2,92,16,-14,-31,-113,-44,115,12,-27,57,0,124,-77,-113,67,100,-92,45,68,-14,94,7,51,-58,-75,111,-35,22,-70,22,-14,77,-128,-113,99,80,16,38,112,42,-109,-65,-76,-38,-66,4,-43,98,-117,55,87,-36,67,-73,-99,98,114,109,-38,-92,-29,123,13,36,-22,-25,101,87,-41,12,-44,-6,-69,-18,59}));
        }

        Notification.Builder b = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                ? new Notification.Builder(appCtx, CHANNEL_ID)
                : new Notification.Builder(appCtx);

        b.setSmallIcon(R.drawable.ic_launcher_foreground)
         .setContentTitle(title)
         .setContentText(shortText)
         .setSubText(replayActive ? StrVault.d(15250, new byte[]{120,-110,-90,-4,-9,73,65,-83}) : (paused ? StrVault.d(54310, new byte[]{-46,100,-47,46,76,-73,-54,-14,36,19}) : StrVault.d(25177, new byte[]{-6,116,-8,42,17,83,66,126,20,-94})))
         .setStyle(new Notification.BigTextStyle().bigText(bigText))
         .setContentIntent(buildOpenAppPi(appCtx))
         .setOngoing(true)
         .setOnlyAlertOnce(true)
         .setAutoCancel(false);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            b.setColor(replayActive ? 0xFFEF4444 : (paused ? 0xFFF59E0B : 0xFF38BDF8));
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

        // Action 1: Pause / Resume
        if (paused) {
            b.addAction(new Notification.Action.Builder(
                    android.R.drawable.ic_media_play,
                    StrVault.d(8902, new byte[]{53,125,65,23,-34,-127,-21,97,-92,-8,24,31,-110,91,-85,50,108,-125,116,53}),
                    buildActionPi(appCtx, ACTION_RESUME, 9211)
            ).build());
            // Action 2: Stop
            b.addAction(new Notification.Action.Builder(
                    android.R.drawable.ic_menu_close_clear_cancel,
                    StrVault.d(56583, new byte[]{-63,-124,109,-109,-87,-62,78,-110,-36,26,109,-42,17,74,29,95,44,49,-55,-102,61,-104}),
                    buildActionPi(appCtx, ACTION_STOP, 9212)
            ).build());
        } else {
            b.addAction(new Notification.Action.Builder(
                    android.R.drawable.ic_media_pause,
                    StrVault.d(56984, new byte[]{50,39,21,6,-122,81,5,-103,77,105,86,-40,113,98}),
                    buildActionPi(appCtx, ACTION_PAUSE, 9213)
            ).build());
            // Action 2: Stop
            b.addAction(new Notification.Action.Builder(
                    android.R.drawable.ic_lock_power_off,
                    StrVault.d(53360, new byte[]{87,125,111,-61,-16,18,26,-95,60,-113,-69,-124,-65,-113,-70,-123,-97,30,-93,101,-44,105}),
                    buildActionPi(appCtx, ACTION_STOP, 9214)
            ).build());
        }

        // Action 3 (RIGHT of Выключить!): Save last 60s clip!
        if (replayActive) {
            b.addAction(new Notification.Action.Builder(
                    android.R.drawable.ic_menu_save,
                    StrVault.d(7142, new byte[]{-43,10,122,84,-9,-45,120,-92,113,109,58,16,24,81,119,103,-51,-50}),
                    buildActionPi(appCtx, ACTION_SAVE_CLIP, 9215)
            ).build());
        }

        return b.build();
    }

    public static void notifyUiState(final boolean running, final boolean paused, final String presetId) {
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
