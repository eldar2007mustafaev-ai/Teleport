package com.teleport.so2;

import android.app.ActivityManager;
import android.content.Context;
import java.util.ArrayList;
import java.util.List;

/**
 * Jubilee v130 Device Weakness Extraction & Counter-Measure Library:
 * Pinpoints exact hardware/firmware bottlenecks (60Hz frame lag, Unisoc/MTK touch latency,
 * subpixel EMI jitter, thermal throttling risk, OEM edge-smoothing, low RAM) and outputs
 * targeted sharpness polish + dual noise-cutoff fixes for the Adaptive Calibration engine.
 */
final class DeviceWeaknessDiagnosticLib {

    static final class WeaknessReport {
        final String weaknessesSummary;
        final String fixesSummary;
        final int dualNoiseStrength;  // 0..100
        final int sharpnessPolishPct; // -8..+8
        final int enduranceTier;      // 1=light, 2=balanced, 3=aggressive-cool

        WeaknessReport(String w, String f, int dn, int sp, int et) {
            this.weaknessesSummary = w;
            this.fixesSummary = f;
            this.dualNoiseStrength = dn;
            this.sharpnessPolishPct = sp;
            this.enduranceTier = et;
        }
    }

    private DeviceWeaknessDiagnosticLib() {}

    static WeaknessReport diagnose(
            Context ctx,
            DeviceHardwareCatalogLib.PhoneSpec phone,
            HzAdaptiveRouter.HzSpec hz,
            RomAdaptiveRouter.RomSpec rom
    ) {
        List<String> weaknesses = new ArrayList<>();
        List<String> fixes = new ArrayList<>();
        int dualNoise = 35;
        int sharpPolish = 0;
        int enduranceTier = 2;

        // 1. Display frame cadence bottleneck
        if (hz.tierHz <= 60) {
            weaknesses.add(StrVault.d(42414, new byte[]{25,39,29,-62,34,99,100,103,109,-104,-99,-67,-49,-61,-16,-102,64,-37,93,-87,106,-64,-79,-87,122,6,108,28,109,117,63,-94,-63,67}));
            fixes.add(StrVault.d(46011, new byte[]{-20,77,-16,10,36,-99,-97,29,-10,125,-120,-113,-52,-24,-6,-11,77,91,9,-56,-37,-88,-80,56,41,68,-46,-82,75,-71,-59,77,-115,-16,-48,43,89,-95,34,106,-79,-22,93,-32,124,-118,-16,68,62,86,-121,111,44,4,66,4,-21,84,32,113,70,-62,-93,99,22,10,-41,-1,-1,-99,60,-101,88,12,-80,-91,36,74,-68}));
            sharpPolish += 3;
        } else if (hz.tierHz <= 90) {
            weaknesses.add(StrVault.d(49608, new byte[]{-117,-105,-92,24,112,-117,-73,10,28,64,-17,115,-12,-123,26,27,-42,-103,-51,94,-3,49,68,84,-37,-106,-9,-20,-50,-96,-4}));
            fixes.add(StrVault.d(53205, new byte[]{5,-18,-103,116,63,38,15,127,100,-116,42,41,24,-99,-99,-64,111,100,-6,96,114,69,0,-100,72,75,-34,41,54,6,-11,-52,-121,-81,122,55,86,-28,102,20,90,-125,93,-54,47,-4,-47,108,76,-54,-21,102,-47,103,100,-9,127,-48,101,-19,-96,-74,-35,-85,33,63,18,-85,-101,-6,-25}));
            sharpPolish += 2;
        }

        // 2. High touch-stack latency (Unisoc / budget MTK / older LCD)
        int avgLag = (phone.stackLagMs + rom.stackLagMs) / 2;
        if (avgLag >= 24) {
            weaknesses.add(StrVault.d(56802, new byte[]{28,-119,34,-9,92,-41,28,-39,-100,8,81,-28,-44,-31,108,84,74,120,-77,104,-68,18,49,31,114,-88,-82,44,-52,121,-38,-73,109,-13,38,45}) + avgLag + StrVault.d(60399, new byte[]{102,-40,90,117}));
            fixes.add(StrVault.d(5996, new byte[]{93,-30,94,42,118,-37,-28,118,-40,13,-100,-112,64,-3,-115,60,-117,-54,72,18,84,109,-40,-113,110,87,-103,-92,-66,-34,78,71,-85,75,-84,55,-7,70,-128,-125,-95,-29,-96,32,69,-93,-55,115,40,80,-36,-3,-115,-37,-41,117,79,65,-87,26,82,94,33,115,-47,-47,98,79,-59,117,-26,16,-50}));
            dualNoise += 20;
            sharpPolish += 2;
            enduranceTier = 3;
        }

        // 3. Touch controller EMI / subpixel noise
        if (phone.touchHz <= 180 || rom.subpixelFactor >= 10) {
            weaknesses.add(rom.subpixelFactor >= 10 ? StrVault.d(9593, new byte[]{120,-119,-69,-34,114,109,53,-116,8,43,105,-49,124,-107,-66,53,-52,-28,-127,-78,-3,-105,67,27,3,96,86,-60,85,21,-96,36,12,-61,-112,36,55,-92,1,118,107,24,118,-119,-108,-17,44,12,86,-76,115,-10,-91,-88,89,-13}) : StrVault.d(13190, new byte[]{-98,-127,-82,104,26,-81,-27,-114,-116,-52,111,124,78,98,79,-6,-122,43,-69,-54,-107,103,98,120,66,-83,-108,-122,33,-87,-34,17,-127,-85}) + phone.touchHz + StrVault.d(16787, new byte[]{92,-46,-24,-74,9,-27}));
            fixes.add(StrVault.d(20384, new byte[]{58,25,31,-65,73,82,59,18,-101,87,-117,-89,-108,76,-15,50,-77,96,-101,56,-108,-59,100,97,49,-56,35,-90,22,30,111,109,9,-94,30,106,11,-95,-54,-22,27,-88,-45,53,-25,-13,-81,121,-31,-85,74,-62,18,-61,-64,114,14,-87,45,-12,47,-68,-46,56,4,116,49,51,21,91,60,33,-125,-29,62}));
            dualNoise += 25;
        }

        // 4. OEM touch filtering / thermal risk
        if (rom.libName.contains(StrVault.d(23981, new byte[]{21,32,83,-5})) || rom.libName.contains(StrVault.d(27578, new byte[]{-75,-43,-118,-7,-96}))) {
            weaknesses.add(StrVault.d(31175, new byte[]{-13,62,18,-67,73,-44,1,-8,104,-67,-21,16,73,24,118,-28,-24,45,66,35,48,70,-83,64,51,-49,-105,11,87,-44,62,9,99,126}) + rom.romName);
            fixes.add(StrVault.d(34772, new byte[]{84,-15,-51,-101,34,-86,-21,114,-97,77,11,-37,-85,41,8,95,15,-21,-70,88,-88,-63,3,-48,-50,117,19,-5,8,-36,-49,-72,90,-22,-42,-44,120,20,47,-103,72,-123,-41,-87,-2,7,21,-87,-32,-43,64,-117,-21,24,-96,-21,-97,-94,33,-47,43,-43,-29,65,-49,72}));
            enduranceTier = 3;
        } else if (rom.libName.contains(StrVault.d(38369, new byte[]{7,69,-101})) || rom.libName.contains(StrVault.d(41966, new byte[]{-58,66,100,-69}))) {
            weaknesses.add(StrVault.d(45563, new byte[]{108,79,123,126,-19,-2,-48,-81,-50,-65,25,-128,-48,15,-30,-24,6,-77,48,76,-17,-7,27,-113,78,-86,10,95}));
            fixes.add(StrVault.d(49160, new byte[]{-103,52,-25,-82,11,107,-92,24,34,77,-70,-79,119,-4,71,-91,55,-43,-122,-124,117,65,-128,-108,-128,-56,125,28,-98,54,-112,-95,-9,-29,16,-122,69,11,29,12,54,-39,-94,123,-114,56,22,85,100,-57,-20,-85,124,-52,5,57,-105,22,45,-74,39}));
            enduranceTier = 3;
        }

        // 5. Low RAM check
        try {
            if (ctx != null) {
                ActivityManager am = (ActivityManager) ctx.getApplicationContext().getSystemService(Context.ACTIVITY_SERVICE);
                if (am != null) {
                    ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                    am.getMemoryInfo(mi);
                    long totalMb = mi.totalMem / (1024L * 1024L);
                    if (totalMb > 0 && totalMb <= 4500) {
                        weaknesses.add(StrVault.d(52757, new byte[]{26,-125,42,64,-28,105,-40,-98,72,127,-121,-23,-46,-108,14,23,-12,-5,-121,-90,-105,21,126,8,105,43,-71,18,91,110}) + totalMb + StrVault.d(56354, new byte[]{64,18,-107,-127,-26,-82}));
                        fixes.add(StrVault.d(59951, new byte[]{-95,-23,26,-67,-74,-70,95,-77,103,33,-114,-111,-107,74,-112,-43,98,-96,-90,65,-29,-14,25,29,77,-21,-9,-85,-98,-30,-26,-63,-64,19,125,-120,48,-117,36,-97,-20,-9,81,-119,22,-19,111,62,54,73,-89,43,77,11,4,89,-39}));
                        enduranceTier = 3;
                    }
                }
            }
        } catch (Throwable ignored) {}

        if (weaknesses.isEmpty()) {
            weaknesses.add(StrVault.d(5548, new byte[]{88,-50,64,43,2,113,-119,28,47,53,-78,21,35,-6,24,123,28,-9,45,23,93,73,47,-12,-8,-87,-26,-56,-85,2,-38,49,-11,-85,-127,18,15,-116,48,60,-36,-76,-30,-116,53,-39,84,38,-70,-20}));
            fixes.add(StrVault.d(9145, new byte[]{14,-3,-56,-74,16,78,-19,-76,-40,-105,118,122,-56,-111,3,-11,104,108,-72,16,84,-24,74,12,-109,89,86,9,-10,-60,0,-42,-8,32,41,98,90,77,46,83,82,79,22,-14,-14,27,38,111,73,81,-90,17,22,22,54,-102,114,3,38,-36,-73,96,-91,66,81,-79,-23,106,-96,-51,-61,105,-48,51,-56,-11,-114,63,-77,101}));
        }

        StringBuilder wSb = new StringBuilder();
        StringBuilder fSb = new StringBuilder();
        for (int i = 0; i < weaknesses.size() && i < 3; i++) {
            if (i > 0) wSb.append(StrVault.d(12742, new byte[]{-18,-10,36,-64,61}));
            wSb.append(weaknesses.get(i));
        }
        for (int i = 0; i < fixes.size() && i < 3; i++) {
            if (i > 0) fSb.append(StrVault.d(16339, new byte[]{-87,76,121,103,96}));
            fSb.append(fixes.get(i));
        }

        if (phone != null) {
            sharpPolish += Math.max(4, Math.min(12, phone.sharpnessBoost));
            String wc = phone.weaknessCode != null ? phone.weaknessCode : StrVault.d(30045, new byte[]{-37,-25});
            if (phone.isTablet || StrVault.d(33646, new byte[]{-53,-80}).equals(wc) || StrVault.d(37247, new byte[]{-69,-85}).equals(wc)) {
                weaknesses.add(StrVault.d(40848, new byte[]{84,30,92,27,-115,-94,-55,-76,47,-63,-6,-45,-77,-62,-59,-61,79,-122,-75,16,-2,83,-14,-26,121,-98,48,32,28,98,-73,109,77,-116,93,49,39,15,-3,-82,-95,23,97,102,95,-38,95,-65,42,-45,-80,-121,82,-11,80,122,-90,99,-35,123,111,-19,-94,-112,-106,-121,99,-121,-110,-109,-14,-119,56,13,109,56,-92,-69,-126,-102,-56,37,-15,-70,-94,0,9,79,2,23,116,-74,-22,-93,-61,41}));
                fixes.add(StrVault.d(44449, new byte[]{-12,6,81,-41,99,96,116,-123,57,-66,43,-106,10,-50,35,64,-81,17,40,53,26,-27,84,28,-13,-39,55,-49,85,115,39,-104,-1,107,61,-89,85,-15,-68,-15,95,123,113,-84,109,-6,117,-61,-17,-86,-93,117,126,4,69,-91,53,-95,-8,-106,-105,-56,46,80,121,-32,80,-34,13,16,-62,112,-39,-10,70,121,-126,39,-74,92,-47,-68,21,-63,-64,-57,102,-5,93,87,-77,117,-108,-105,39}));
                dualNoise += 15;
            } else if (StrVault.d(48050, new byte[]{27,11}).equals(wc)) {
                weaknesses.add(StrVault.d(51651, new byte[]{119,-20,110,82,-57,-99,-120,84,119,-48,106,21,31,26,-3,-76,-94,-36,29,-16,-95,21,68,45,-111,50,22,70,-109,49,120,-121,-2,71,-35,-115,-71,47,-72,2,51,19,122,94,108,-90,-18,36,86,-128,-102,58,-57,-7,50,-68,67,-76,-8,-91,-110,80,20,32,33,-6,-106,-68,-109,-116,-118,-61,-30,-95,59,-113,1,-33,-9}));
                fixes.add(StrVault.d(55252, new byte[]{-124,1,29,-84,-41,-4,59,-12,98,93,114,-76,-6,65,-43,44,127,-115,106,51,-3,-88,-18,62,-36,16,-61,-56,-47,-63,-3,-43,46,-6,-68,68,-80,4,97,36,107,-43,-7,32,43,116,-97,-60,40,-61,85,-85,-98,34,-107,69,66,-128,-15,-35,-98,118,-109,107,58,-49,-58,-110,-112,36,55,-113,-68,-27,2,-59,-113,-90,106,-80,90,-22,109,-56,-104,-37,-101,67,20,-33,43,50,42,113,44,-28}));
                dualNoise += 18;
            } else if (StrVault.d(58853, new byte[]{-5,101}).equals(wc)) {
                weaknesses.add(StrVault.d(4454, new byte[]{8,97,29,-47,-102,-91,-22,104,90,86,11,-77,-49,110,59,115,-29,-24,-114,31,-55,44,-41,12,34,23,-86,31,5,69,-105,-21,123,-20,118,-36,-1,-84,7,9,-34,14,-86,-116,48,-66,-26,85,76,-2,116,22,-4,-5,-47,41,9,-82,83,-110,42,-84,-26,-115,90,62,-120,75,96,119,13,89,-108,-23,29,98,107,11,-65,15,-103,38,-18,49,50,-124,125,71,104,-11,-73,37,5,-11,-46,-59,-123,87,-106,-51,67,61,-19,-57,-65,-103}));
                fixes.add(StrVault.d(8055, new byte[]{51,-42,109,0,14,-105,-105,-80,50,93,108,28,-116,35,-2,-37,89,-46,-30,23,-86,-79,45,28,92,-29,-2,0,103,-19,-25,-1,59,85,2,98,14,-78,-36,63,36,125,-22,-2,75,57,-84,-12,-68,-23,88,-83,-15,18,-101,112,-50,80,-115,82,9,-53,84,51,-9,28,-120,63,-69,-99,-113,-75,82,72,69,49,103,-77,-62,49,15,-91,124,48,-78,96,-13,-83,-43,-101,-19,-43,-109,10,56,-2,34,111,3,-68,40,92,-40,-38,19,12,75}));
                dualNoise += 24;
            } else if (StrVault.d(11656, new byte[]{79,-118}).equals(wc) || StrVault.d(15257, new byte[]{-49,-115}).equals(wc) || StrVault.d(18858, new byte[]{95,24}).equals(wc) || StrVault.d(22459, new byte[]{-121,120}).equals(wc)) {
                weaknesses.add(StrVault.d(26060, new byte[]{31,-47,-103,0,65,-127,101,-98,-5,-95,-126,-97,125,65,13,-117,14,104,63,-24,-93,-1,-61,29,-7,5,85,64,-10,-10,55,-26,-122,47,-127,-80,-100,39,-105,46,30,-126,94,-113,26,5,73,117,-55,-28,38,57,93,-57,59,-56,-43,123,-41,-125,-33,-69,5,110,-103,42,-29,31,37,-8,-118,-123,112,-58,-85,-20,72,99,51,-24,127,20,72,106,59,-73,76,-62,26,-56,101,-15,-75,66,71,96,114,97,31,102}));
                fixes.add(StrVault.d(29661, new byte[]{-56,-93,-26,105,-44,-37,-40,64,-67,65,100,-125,-20,107,18,42,115,-93,93,24,119,-9,106,-51,88,125,116,-22,-83,17,-126,-52,48,-111,35,112,105,-83,-24,31,-84,77,-45,-81,-120,-29,-82,-75,124,-110,113,-97,0,-55,-18,-83,-111,-67,110,-2,25,-65,98,-78,-118,125,-34,-56,76,-89,-33,-7,-87,77,-6,-63,-12,-111,-68,-127,96,-101,44,-88,104,120,-68,-44,-90,-52,6,58,-60,43,-46,26,-2,-49,-32,-54,55,36,104,-82,-64,99}));
                dualNoise += 12;
            }
        }
        sharpPolish = Math.max(2, Math.min(16, sharpPolish));
        dualNoise = Math.max(25, Math.min(95, dualNoise));

        return new WeaknessReport(
                wSb.toString(),
                fSb.toString(),
                Math.max(15, Math.min(85, dualNoise)),
                Math.max(-6, Math.min(6, sharpPolish)),
                enduranceTier
        );
    }
}
