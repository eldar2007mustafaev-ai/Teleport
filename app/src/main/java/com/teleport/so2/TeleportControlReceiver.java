package com.teleport.so2;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

public final class TeleportControlReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null || intent.getAction() == null) return;
        final Context appCtx = context.getApplicationContext();
        final String action = intent.getAction();
        final SharedPreferences uiPrefs = appCtx.getSharedPreferences("so2_native_ui_v71", Context.MODE_PRIVATE);
        final SharedPreferences bridgePrefs = appCtx.getSharedPreferences("SO2TeleportPrefs_V410", Context.MODE_PRIVATE);

        String preset = bridgePrefs.getString("ui_state_active_preset", "");
        if (preset == null || preset.trim().isEmpty()) {
            preset = uiPrefs.getString("active_preset", TeleportNotifControl.getLastPresetId());
        }

        if (TeleportNotifControl.ACTION_PAUSE.equals(action)) {
            // Pause: turn OFF engine & switch in BOTH stores, keep Paused notification in shade
            uiPrefs.edit().putString("main_engine_power", "off").commit();
            bridgePrefs.edit().putString("ui_state_main_engine_power", "off").commit();
            TeleportEngine.stopTeleport();
            TeleportNotifControl.showPaused(appCtx, preset);
            TeleportNotifControl.notifyUiState(false, true, preset);
        } else if (TeleportNotifControl.ACTION_STOP.equals(action)) {
            // Stop: turn OFF engine & switch in BOTH stores AND remove notification completely
            uiPrefs.edit().putString("main_engine_power", "off").commit();
            bridgePrefs.edit().putString("ui_state_main_engine_power", "off").commit();
            TeleportEngine.stopTeleport();
            TeleportNotifControl.dismiss(appCtx);
            TeleportNotifControl.notifyUiState(false, false, preset);
        } else if (TeleportNotifControl.ACTION_RESUME.equals(action)) {
            // Resume from Paused notification (only if session & server pulse are valid!)
            if (!NativeGuard.isSessionActive() || !ServerPulseGuard.isServerReachable()) {
                uiPrefs.edit().putString("main_engine_power", "off").commit();
                bridgePrefs.edit().putString("ui_state_main_engine_power", "off").commit();
                TeleportNotifControl.dismiss(appCtx);
                TeleportNotifControl.notifyUiState(false, false, preset);
                return;
            }
            uiPrefs.edit().putString("main_engine_power", "on").commit();
            bridgePrefs.edit().putString("ui_state_main_engine_power", "on").commit();
            TeleportEngine.startTeleport(preset);
            TeleportNotifControl.showActive(appCtx, preset);
            TeleportNotifControl.notifyUiState(true, false, preset);
        }
    }
}
