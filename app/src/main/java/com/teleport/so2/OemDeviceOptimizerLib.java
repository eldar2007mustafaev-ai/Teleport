package com.teleport.so2;

import android.app.ActivityManager;
import android.content.Context;
import org.json.JSONObject;
import java.util.Locale;

/**
 * Release-Grade Universal Device Optimizer Library (Android 9-16, Rootless via Shizuku):
 * Unifies thermal-safe GPU pipeline, CPU scheduler stability, Zero-Kill RAM optimization,
 * 144Hz frame-pacing preservation, background freezer, radio-scan suppression & TCP ping boost.
 * Zero overheating, zero aggressive app-kills, 100% exact factory rollback via OemSettingsSnapshotLib.
 */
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

    static String buildFullDeviceOptimizeCmd(boolean enable, int targetHz) {
        StringBuilder sb = new StringBuilder();
        if (enable) {
            // 1. Lightweight pacing & cooling baseline (144Hz-safe, zero SoC voltage cooking!)
            sb.append(OemLightAutoOptLib.buildLightAutoOptCmd(true));
            sb.append(OemThermalCoolingLib.buildAntiOverheatCmd(true));

            // 2. Unified ALL-IN-ONE: GPU Pipeline + CPU Scheduler + Zero-Kill RAM Optimization (zero lag!)
            sb.append(OemGpuBoostLib.buildGpuOptimizeCmd(true));
            sb.append(OemCpuBoostLib.buildCpuOptimizeCmd(true));
            sb.append(OemRamOptLib.buildSafeRamOptimizeCmd(true));

            // 3. Clean GPU rendering hint (SkiaGL + dirty regions ON + backpressure preserved!)
            sb.append(StrVault.d(20397, new byte[]{25,22,-96,-112,-19,38,115,-120,-74,-69,38,64,66,-31,-64,-73,-16,-128,-116,38,90,48,-66,-114,82,-121,-67,67,-2,117,-66,109,-44,-4,62,121,49,-37,42,-41,-12,92,117,29,-20,-53,-5,92}));
            sb.append(StrVault.d(23994, new byte[]{80,123,-36,-18,-58,96,-128,-126,43,32,5,41,-100,126,17,-78,62,-106,-58,67,-85,-29,-120,126,117,4,103,-97,115,99,20,-17,110,-65,7,47,6,19,51,-31,5,26,119,76,-27,-89,-106,-77,-86,76,-116,-76,3,84,-10,-53,84,57}));
            sb.append(StrVault.d(27591, new byte[]{-2,-16,-108,92,49,30,-21,122,-26,124,71,55,-88,-70,-69,36,-56,30,-43,-86,-125,103,59,-13,-128,-74,48,-22,-10,-101,115,66,-76,-113,12,-5,-11,102,105,-124,25,-77,116,-110,10,25,100,-67,99,-117,-45,3,113}));
            sb.append(StrVault.d(31188, new byte[]{-27,51,-45,20,-125,96,116,58,61,123,-57,-33,39,-24,120,19,115,61,81,-95,88,-1,-69,125,55,24,-8,-83,44,54,-13,111,-79,32,-76,62,0,-116,59,35,-61,-111,-34,-64,48,-89,-1,68,7}));
            sb.append(StrVault.d(34785, new byte[]{22,77,-58,35,-114,86,-83,80,82,58,119,89,-45,-15,111,-4,-111,-18,-52,27,-22,-18,-68,69,-69,124,30,-69,-58,-40,-109,-50,114,-117,25,78,-105,-25,-5,103,97,-42,-108,-5,-94,96,31,-66,67,-15,-91,2,68,-62,-28}));

            // 4. Refresh-rate & ROM-specific touch polish
            sb.append(OemRefreshUnlockLib.buildRefreshUnlockShellCmd(targetHz)).append(" ");
            sb.append(OemDynamicDeviceLib.buildDynamicDeviceFixShellCmd(targetHz)).append(" ");

            // 5. Rootless Wi-Fi Low-Latency Gaming Mode + Storage fstrim (UID 2000 Shizuku)
            sb.append(StrVault.d(38382, new byte[]{47,96,-115,-26,109,-59,-79,2,19,-54,-123,31,-21,40,-92,14,-98,58,80,-125,59,-88,-25,-9,43,96,44,73,36,-13,-67,-65,-86,97,-26,2,62,-107,40,72,124,-85,68,28,-79,-66,-47,78,-61,-79,49,76,99}));

            // 6. Background speed-profile ART compilation + Doze/Standby protection for Standoff 2 & Teleport PRO
            sb.append(StrVault.d(41979, new byte[]{-44,-106,26,-100,107,-112,-113,-32,-67,-15,56,19,54,49,34,-7,54,82,42,-112,-87,55,-100,-36,-68,120,-99,-72,44,69,-118,13,-107,-44,90,-99,-98,-90,-22,-37,-53,55,61,-89,13,-45,-92,-22,93,-48,-7,-24,116,106,24,63,100,50,-128,-107,18,-104,109,-78,-49,-6,-89,113,27,123,-110,-10,-102,-13,120,-43,-100,6,47,-9,-54,35,99,-122,-123,119,54,86,26,85,-4,25,51,-71,-53,-44,-16,-112,94,-20,45,50,42,93,-124,-124,108,-84,-44,86,-94,-18,-67,-82,-14,123,-6,127,-41,-68,-52,124,124,-58,71,24,58,-55,78,106,-60,-94,-31,-38,61,124,-96,-73,3,-91,-122,-72,31,-54,-25,-80,-38,-98,12,64,-101,-79,-28,68,-46,119,-87,122,67,-97,-2,11,-110,-54,41,123,90,4,-19,53,-17,-25,-124,-19,-58,96,58,-85,-33,-17,-123,-95,29,-97,18,-37,-8,36,-105,-41,24,-95,97,-45,99,-122,-52,64,61,-21,-30,-51,-14}));
            sb.append(StrVault.d(45576, new byte[]{24,-88,53,-64,72,1,-120,-53,-70,-8,49,39,-127,87,99,-127,59,-2,97,27,-38,22,5,118,122,-114,49,-44,116,92,14,94,-13,-26,-80,76,64,-70,14,35,36,59,-39,53}));
            sb.append(StrVault.d(49173, new byte[]{-99,112,92,-31,-49,-20,74,48,-54,121,59,-81,17,-9,-75,-77,-104,-122,66,-92,24,107,-118,-52,71,104,123,62,38,-112,68,82,68,-115,49,48,-99,22,-125,98,-103,24,36,94,-54,73,-128}));
            sb.append(StrVault.d(52770, new byte[]{90,75,125,78,6,105}));
        } else {
            sb.append(StrVault.d(56367, new byte[]{-126,-1,-34,80,114,54,94,4,101,-19,123,23,-48,-122,51,-84,-69,-82,-11,83,-53,21,127,77,-37,52,14,88,83,64,36,-101,51,64,-72,-11,16,-88,-33,3,-18,-95,-128,-49,-96,-117,75,-6,-22,-2,-48,-59,-26,21}));
            sb.append(OemLightAutoOptLib.buildLightAutoOptCmd(false));
            sb.append(OemThermalCoolingLib.buildAntiOverheatCmd(false));
            sb.append(OemGpuBoostLib.buildGpuOptimizeCmd(false));
            sb.append(OemCpuBoostLib.buildCpuOptimizeCmd(false));
            sb.append(OemRamOptLib.buildSafeRamOptimizeCmd(false));
            sb.append(OemRefreshUnlockLib.buildRefreshResetShellCmd());
        }
        return sb.toString();
    }
}
