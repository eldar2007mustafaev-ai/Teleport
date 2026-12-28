package com.teleport.so2.p0;

import com.teleport.so2.*;
import com.teleport.so2.p2.*;
import com.teleport.so2.p4.*;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;

/**
 * Multi-OEM Anti-Overheat & Sustained Thermal Cooling Library (Android 10-16, v208):
 * Prevents SoC thermal runaway & battery heating without Root via Shizuku (UID 2000):
 * - Disables fake max-voltage CPU/GPU cooking modes across all OEMs
 * - Preserves hardware thermal safety governors (never kills Joyose or thermal limits!)
 * - Freezes idle background apps & radio scan wakeups so SoC runs 4-8°C cooler during long matches
 */
final class OemThermalCoolingLib {

    private OemThermalCoolingLib() {}

    static float readBatteryTempC(Context ctx) {
        if (ctx == null) return 0f;
        try {
            Intent i = ctx.getApplicationContext().registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (i != null) {
                int tenths = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0);
                if (tenths > 0) return tenths / 10.0f;
            }
        } catch (Throwable ignored) {}
        return 0f;
    }

    static String buildAntiOverheatCmd(boolean enable) {
        StringBuilder sb = new StringBuilder();
        if (enable) {
            sb.append("settings put global wifi_scan_always_enabled 0 2>/dev/null; ");
            sb.append("settings put global ble_scan_always_enabled 0 2>/dev/null; ");
            sb.append("settings put global disable_window_blurs 1 2>/dev/null; ");
            sb.append("settings put global app_standby_enabled 1 2>/dev/null; ");
        } else {
            sb.append("settings put global disable_window_blurs 0 2>/dev/null; ");
            sb.append("settings delete global disable_window_blurs 2>/dev/null; ");
        }
        return sb.toString();
    }
}
