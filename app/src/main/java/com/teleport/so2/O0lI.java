package com.teleport.so2;

import com.teleport.so2.p0.*;
import com.teleport.so2.p4.*;

import android.app.Notification;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.os.Build;
import android.os.IBinder;

public class O0lI extends Service {

    public static final String ACTION_START = StrVault.d(18114, new byte[]{59,-51,41,-60,-83,116,12,12,-79,127,-96,53,31,-34,-45,-101,76,68,77,-93,-36,59,8,78,-47,-128,-28,26,69,-70,31,120,-99});
    public static final String ACTION_STOP  = StrVault.d(54152, new byte[]{-91,23,124,20,19,-69,114,9,-108,120,6,-11,103,-101,-80,-2,-95,-73,26,124,-77,-30,-24,117,-97,43,-84,-38,-113,13,-32,-14});
    public static final String ACTION_SAVE  = StrVault.d(48727, new byte[]{-63,23,-20,-5,-37,-24,70,-81,-43,33,-10,17,-85,37,-58,101,97,-56,69,74,95,50,-128,23,0,5,-7,16,64,-48,-20,21});
    public static final String EXTRA_CODE   = StrVault.d(12424, new byte[]{33,-108});
    public static final String EXTRA_DATA   = StrVault.d(32027, new byte[]{71,-12});

    public static void requestStart(Context ctx, int resultCode, Intent resultData) {
        if (ctx == null || resultData == null) return;
        Intent i = new Intent(ctx.getApplicationContext(), O0lI.class);
        i.setAction(ACTION_START);
        i.putExtra(EXTRA_CODE, resultCode);
        i.putExtra(EXTRA_DATA, resultData);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ctx.getApplicationContext().startForegroundService(i);
            } else {
                ctx.getApplicationContext().startService(i);
            }
        } catch (Throwable ignored) {}
    }

    public static void requestStop(Context ctx) {
        if (ctx == null) return;
        try {
            ReplayBufferEngine.stop(ctx);
            Intent i = new Intent(ctx.getApplicationContext(), O0lI.class);
            i.setAction(ACTION_STOP);
            ctx.getApplicationContext().stopService(i);
        } catch (Throwable ignored) {}
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    @SuppressWarnings("deprecation")
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : null;
        boolean fgStarted = false;
        if (ACTION_START.equals(action)) {
            try {
                Notification n = TeleportNotifControl.buildNotificationForReplayService(this);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                            TeleportNotifControl.NOTIF_ID,
                            n,
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                    );
                } else {
                    startForeground(TeleportNotifControl.NOTIF_ID, n);
                }
                fgStarted = true;
            } catch (Throwable t) {
                stopSelfSafely();
                return START_NOT_STICKY;
            }
        }
        if (!NativeGuard.isIntegrityOk() || !NativeGuard.isSessionActive() || !O0Il.m16() || !ServerPulseGuard.isServerReachable()) {
            stopSelfSafely();
            return START_NOT_STICKY;
        }
        if (ACTION_STOP.equals(action)) {
            ReplayBufferEngine.stop(this);
            stopSelfSafely();
            return START_NOT_STICKY;
        }
        if (ACTION_SAVE.equals(action)) {
            ReplayBufferEngine.saveLast60SecondsAsync(this);
            return START_STICKY;
        }
        if (ACTION_START.equals(action)) {
            int code = intent.getIntExtra(EXTRA_CODE, 0);
            Intent data = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
                    ? intent.getParcelableExtra(EXTRA_DATA, Intent.class)
                    : intent.getParcelableExtra(EXTRA_DATA);
            if (data == null) {
                stopSelfSafely();
                return START_NOT_STICKY;
            }
            if (!fgStarted) {
                stopSelfSafely();
                return START_NOT_STICKY;
            }

            boolean ok = ReplayBufferEngine.start(this, code, data);
            if (!ok) {
                stopSelfSafely();
                return START_NOT_STICKY;
            }
            return START_STICKY;
        }
        return START_NOT_STICKY;
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        ReplayBufferEngine.handleOrientationChange(this);
    }

    @Override
    public void onDestroy() {
        ReplayBufferEngine.stop(this);
        super.onDestroy();
    }

    @SuppressWarnings("deprecation")
    private void stopSelfSafely() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE);
            } else {
                stopForeground(true);
            }
        } catch (Throwable ignored) {}
        stopSelf();
        TeleportNotifControl.refreshAfterReplayStopped(this);
    }
}
