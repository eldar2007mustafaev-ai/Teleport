package com.teleport.so2.p0;

import com.teleport.so2.*;
import com.teleport.so2.p2.*;
import com.teleport.so2.p4.*;

import android.app.ActivityManager;
import android.content.Context;
import org.json.JSONObject;
import java.util.Locale;

/** Conservative device profile for public builds. Telemetry is informational;
 * the profile only requests an Android-reported display refresh tier. */
final class OemDeviceOptimizerLib {

    static final String[][] MASTER_OPT_KEYS = new String[][]{
            {StrVault.d(36129, new byte[]{-72,-96,77,-84,-41,44}), StrVault.d(39726, new byte[]{-25,11,-70,-127,87,-107,83,2,34,-51,-88,6,-107,89,-34,54,-105,-77,-49,27})},
            {StrVault.d(43323, new byte[]{43,93,51,33,-124,127}), StrVault.d(46920, new byte[]{58,46,-47,90,-38,68,84,-107,-52,-39,55,84,-94,42,-35,-109,-88,-40,4})},
            {StrVault.d(50517, new byte[]{-15,-87,71,-69,-62,31}), StrVault.d(54114, new byte[]{-104,-94,108,123,59,85,74,28,31})},
            {StrVault.d(57711, new byte[]{-124,94,65,28,39,-46}), StrVault.d(61308, new byte[]{-121,107,87,53,-5,-94,-76,-55,116,77,62,34,-116,-7,-104,-71,-21,-66,74})},
            {StrVault.d(6905, new byte[]{25,-38,32,-73,65,-22}), StrVault.d(10502, new byte[]{-21,-113,2,58,10,106,115,-92,123,-128,81,-4,119,106,-101,-98,85,68,-68})},
            {StrVault.d(14099, new byte[]{-114,-36,-96,91,113,-19}), StrVault.d(17696, new byte[]{-99,-31,-102,122,27,28,27,41,-119,107,-31,33,-10,63,-85,76,59,21,-60,-61,-105,56,-80,-35})},
            {StrVault.d(21293, new byte[]{-34,83,-14,-62,84,61}), StrVault.d(24890, new byte[]{107,-2,-105,74,-26,-85,-70,124,75,-108,-18,72,113,-44,-93,-90,45,-31,114,-81,116,64,7})},
            {StrVault.d(28487, new byte[]{-49,109,-114,59,-81,64}), StrVault.d(32084, new byte[]{78,4,-94,10,68,43,-77,-27,0,120,-69,-111,-19,115,64,104,60,102,-97,48})},
            {StrVault.d(35681, new byte[]{-97,56,-20,-46,30,-32}), StrVault.d(39278, new byte[]{28,-1,52,-64,116,91,-83,57,84,41,-113,-83,-92,101,-56,-127,54,-1,58,10,-36,-121,-33,-50,9})},
            {StrVault.d(42875, new byte[]{110,-43,-30,-29,11,-5}), StrVault.d(46472, new byte[]{87,91,-115,-124,90,35,-13,91,12,0,59,62,-1,-73,18,108,2,3,80,127,-40,62})},
            {StrVault.d(50069, new byte[]{41,-127,53,9,77,-5}), StrVault.d(53666, new byte[]{-13,123,-84,-56,-111,56,103,81,19,-83,91,-85,-96,15,-31,-70,17,122,103,2,80,-86,33,-121,-42,126})},
            {StrVault.d(57263, new byte[]{111,118,-48,-50,-50,70}), StrVault.d(60860, new byte[]{46,-9,118,41,-4,54,58,-16,-37,41,125,62,48,47,-55,24,-6,-88,37,12,44,84,1})},
            {StrVault.d(6457, new byte[]{-100,26,51,-88,-11,70}), StrVault.d(10054, new byte[]{-24,-38,100,45,-94,-122,-79,-3,116,-9,82,117,62,-48,49,95,-23,60,41,-116,-65,75,-104,-107,17,-59})},
            {StrVault.d(13651, new byte[]{-11,37,-45,-113,-124,12}), StrVault.d(17248, new byte[]{-11,107,118,-121,-55,-37,30,92,106,-15,114,-118,-52,30,-114,-105,9,18,-68,-18,72,28,-70,-59,121,-41})},
            {StrVault.d(20845, new byte[]{-31,90,113,-38,35,108}), StrVault.d(24442, new byte[]{112,-83,-82,-47,63,-76,-83,5,-70,-85,7,-28,65,-72,41,-28,-75,28,108,-112,87,84,-127,94,-88,82,106})},
            {StrVault.d(28039, new byte[]{3,72,-15,-86,16,4}), StrVault.d(31636, new byte[]{118,45,-41,-96,24,12,-55,122,108,45,-11,-126,-104,-109,-18,-68,91,125,68,105,32,106,21,45,-74,-54,-12})}
    };

    private OemDeviceOptimizerLib() {}

    static String getLiveTelemetryJson(Context ctx, int maxHz) {
        JSONObject o = new JSONObject();
        try {
            long freeMb = 0L;
            long totalMb = 0L;
            if (ctx != null) {
                ActivityManager am = (ActivityManager) ctx.getApplicationContext().getSystemService(Context.ACTIVITY_SERVICE);
                if (am != null) {
                    ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                    am.getMemoryInfo(mi);
                    freeMb = mi.availMem / (1024L * 1024L);
                    totalMb = mi.totalMem / (1024L * 1024L);
                }
            }
            float tempC = OemThermalCoolingLib.readBatteryTempC(ctx);
            RomAdaptiveRouter.RomSpec rom = RomAdaptiveRouter.detect();
            DeviceHardwareCatalogLib.PhoneSpec phone = DeviceHardwareCatalogLib.detect(maxHz);
            o.put(StrVault.d(35233, new byte[]{2,-22,-52,56,-87,21,-23,39,67}), freeMb);
            o.put(StrVault.d(38830, new byte[]{85,-34,-113,61,-121,2,85,32,-30,6}), totalMb);
            o.put(StrVault.d(42427, new byte[]{74,-56,103,38,-55}), Math.round(tempC * 10f) / 10f);
            o.put(StrVault.d(46024, new byte[]{57,80,6,-110,-105}), maxHz);
            o.put(StrVault.d(49621, new byte[]{101,-78,-6,-69,92,106,-12}), rom.romName);
            o.put(StrVault.d(53218, new byte[]{-102,56,63,39,31,27,-45,-69,86}), phone.displayName);
            o.put(StrVault.d(56815, new byte[]{83,-67,102,-60,-91,-65,83}), phone.socName);
            o.put(StrVault.d(60412, new byte[]{-71,69,-85,96,-128,-96,89}), phone.gpuName);
            o.put(StrVault.d(6009, new byte[]{15,-29,-76,-98,120,-77,-22,-74,111,117,95,-49,-60,4,-73}), phone.thermalCeilingC);
            o.put(StrVault.d(9606, new byte[]{-49,103,-104,11,-80,-79,24,121,-91,87,23,99}), DeviceHardwareCatalogLib.getCatalogSize());
            o.put(StrVault.d(13203, new byte[]{13,49,-32,-120,-52,-108,-104}), String.format(
                    Locale.US,
                    StrVault.d(16800, new byte[]{-52,-71,97,4,-97,113,-81,109,4,-128,-126,96,107,93,-57,-116,-109,-66,-81,33,-25,-15,43,99,58,27,-123,-66,20,19,-8,67,-34,12,64,-16,-7,63,-56,-24,-123,96,-100,22,-20,53,55,114,-106,98,57,2,118,-114,-83,-9,-100,14,-113,4,118,3,58,-50,-54,18,-59,13,-114,3}),
                    freeMb, totalMb, tempC, phone.thermalCeilingC, maxHz, phone.socName
            ));
        } catch (Throwable ignored) {}
        return o.toString();
    }

    /**
     * Conservative public-device profile.
     * Only requests a refresh mode already detected by Android. It deliberately
     * avoids opaque CPU/GPU/RAM/thermal/property tweaks: those are OEM-specific,
     * can be ignored by the system, and may cause heat or frame-time regressions.
     */
    static String buildFullDeviceOptimizeCmd(boolean enable, int targetHz) {
        if (enable) {
            int safeHz = Math.max(60, Math.min(240, targetHz));
            return OemLightAutoOptLib.buildLightAutoOptCmd(true)
                    + " "
                    + OemDynamicDeviceLib.buildDynamicDeviceFixShellCmd(I0lO.getInstance(), safeHz);
        }
        return OemLightAutoOptLib.buildLightAutoOptCmd(false)
                + " "
                + OemRefreshUnlockLib.buildRefreshResetShellCmd();
    }

}
