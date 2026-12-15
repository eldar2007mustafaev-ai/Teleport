package com.teleport.so2;

import com.teleport.so2.p4.*;
import com.teleport.so2.p0.*;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class lI0O extends BroadcastReceiver {

    private static final ExecutorService bgExec = Executors.newSingleThreadExecutor();

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null || intent.getAction() == null) return;
        final Context appCtx = context.getApplicationContext();
        final String action = intent.getAction();
        final SharedPreferences uiPrefs = appCtx.getSharedPreferences(StrVault.d(47636, new byte[]{32,67,90,-85,73,12,-12,-21,8,-11,-2,66,92,8,-30,-30,-33}), Context.MODE_PRIVATE);
        final SharedPreferences bridgePrefs = appCtx.getSharedPreferences(StrVault.d(51219, new byte[]{55,30,-70,-64,10,-62,89,90,-64,-106,-94,-1,-61,-96,-60,-127,13,-41,23,95,-13}), Context.MODE_PRIVATE);

        String presetTmp = bridgePrefs.getString(StrVault.d(54802, new byte[]{22,80,7,-43,109,-65,43,-41,-91,-28,-114,-113,-90,35,112,35,-87,-75,-82,-64,-68,-34}), "");
        if (presetTmp == null || presetTmp.trim().isEmpty()) {
            presetTmp = uiPrefs.getString(StrVault.d(58385, new byte[]{-81,-127,-28,53,-51,-88,-103,85,-120,-86,10,-114,108}), TeleportNotifControl.getLastPresetId());
        }
        final String preset = (presetTmp == null || presetTmp.trim().isEmpty()) ? StrVault.d(3968, new byte[]{53,-21,-18,-14,-16,80,-100,6,-40,14,45,122}) : presetTmp.trim();

        if (TeleportNotifControl.ACTION_PAUSE.equals(action)) {
            TouchRelayController.markExplicitStopRequested();
            uiPrefs.edit().putString(StrVault.d(7551, new byte[]{-47,-41,-86,-69,0,-82,12,93,127,-65,-102,58,-25,93,-35,91,-54}), StrVault.d(11134, new byte[]{-20,13,-41})).apply();
            bridgePrefs.edit().putString(StrVault.d(14717, new byte[]{-46,-79,-48,-18,-70,58,92,60,55,-99,-97,-100,-95,65,-42,120,-107,-32,60,-48,-96,103,-76,-69,-94,-30}), StrVault.d(18300, new byte[]{19,-84,-90})).apply();
            TeleportNotifControl.showPaused(appCtx, preset);
            TeleportNotifControl.notifyUiState(false, true, preset);

            final PendingResult pr = goAsync();
            bgExec.execute(() -> {
                try {
                    TeleportEngine.init(appCtx);
                    TeleportEngine.stopTeleport();
                } catch (Throwable ignored) {
                } finally {
                    try { pr.finish(); } catch (Throwable ignored) {}
                }
            });
        } else if (TeleportNotifControl.ACTION_SAVE_CLIP.equals(action)) {
            ReplayBufferEngine.saveLast60SecondsAsync(appCtx);
        } else if (TeleportNotifControl.ACTION_STOP.equals(action)) {
            O0lI.requestStop(appCtx);
            TouchRelayController.markExplicitStopRequested();
            uiPrefs.edit().putString(StrVault.d(21883, new byte[]{110,-122,122,13,15,84,-53,99,-52,5,-53,47,61,-26,6,70,-27}), StrVault.d(25466, new byte[]{-37,-60,55})).apply();
            bridgePrefs.edit().putString(StrVault.d(29049, new byte[]{-112,72,120,-7,-9,81,-48,-22,11,115,-16,-71,50,-50,67,-83,-118,-120,31,14,-58,-32,-83,-124,-98,27}), StrVault.d(32632, new byte[]{-22,115,-21})).apply();
            TeleportNotifControl.dismissAll(appCtx);
            TeleportNotifControl.notifyUiState(false, false, preset);

            final PendingResult pr = goAsync();
            bgExec.execute(() -> {
                try {
                    TeleportEngine.init(appCtx);
                    TeleportEngine.stopTeleport();
                } catch (Throwable ignored) {
                } finally {
                    try { pr.finish(); } catch (Throwable ignored) {}
                }
            });
        } else if (TeleportNotifControl.ACTION_RESUME.equals(action)) {
            final PendingResult pr = goAsync();
            bgExec.execute(() -> {
                try {
                    TeleportEngine.init(appCtx);
                    if (!NativeGuard.isIntegrityOk() || !NativeGuard.isSessionActive() || !O0Il.m16() || !ServerPulseGuard.isServerReachable()) {
                        TouchRelayController.markExplicitStopRequested();
                        uiPrefs.edit().putString(StrVault.d(36215, new byte[]{-88,9,-70,-14,31,-62,47,-92,5,36,-33,-73,-74,83,-37,-83,9}), StrVault.d(39798, new byte[]{50,119,-121})).apply();
                        bridgePrefs.edit().putString(StrVault.d(43381, new byte[]{-103,-36,16,36,-76,35,103,-101,-64,68,-31,-63,-81,54,-52,122,78,32,-54,115,-12,-79,-125,60,90,-103}), StrVault.d(46964, new byte[]{-32,114,-45})).apply();
                        TeleportNotifControl.dismiss(appCtx);
                        TeleportNotifControl.notifyUiState(false, false, preset);
                        return;
                    }
                    uiPrefs.edit().putString(StrVault.d(50547, new byte[]{49,64,23,-97,106,85,-106,-118,-102,-46,-92,-49,28,116,-124,-128,-19}), StrVault.d(54130, new byte[]{97,38})).apply();
                    bridgePrefs.edit().putString(StrVault.d(57713, new byte[]{50,59,8,-110,-119,22,-53,-127,-95,-22,74,89,29,83,-87,-33,50,-40,72,89,-126,-91,-76,-71,-90,98}), StrVault.d(61296, new byte[]{83,-31})).apply();
                    TeleportEngine.startTeleport(preset);
                    TeleportNotifControl.showActive(appCtx, preset);
                    TeleportNotifControl.notifyUiState(true, false, preset);
                } catch (Throwable ignored) {
                } finally {
                    try { pr.finish(); } catch (Throwable ignored) {}
                }
            });
        }
    }
}
