package com.teleport.so2.p0;

import com.teleport.so2.*;
import com.teleport.so2.p2.*;
import com.teleport.so2.p4.*;

import android.os.Build;
import org.json.JSONObject;
import java.lang.reflect.Method;
import java.util.Locale;

/**
 * Unified Dynamic Adaptation Orchestrator (v127):
 * Combines:
 * - Refresh-Rate Libraries: Hz60AdaptiveLib / Hz90AdaptiveLib / Hz120AdaptiveLib / Hz144AdaptiveLib
 * - Firmware Libraries: RomMiuiHyperOsLib / RomOplusColorOxygenLib / RomSamsungOneUiLib /
 *   RomTranssionXosHiosLib / RomVivoHonorGamingAospLib
 * - Hardware Catalog: DeviceHardwareCatalogLib (85+ phones/tablets + SoC fallback)
 */
final class OemDynamicDeviceLib {

    enum DeviceProfile {
        XIAOMI_HIGH_HZ_MIUI,
        MIUI_14_GENERIC,
        REALME_NOTE_50_UNISOC,
        INFINIX_EDGE_XOS,
        HYPEROS_XIAOMI,
        SAMSUNG_ONEUI,
        OPLUS_REALME_OPPO,
        VIVO_IQOO,
        HONOR_HUAWEI,
        GENERIC_ANDROID
    }

    static final class DynamicDspHints {
        final float deadzoneScale;
        final float phaseGainBoost;
        final float predictScale;
        final int maxHoldMs;
        final int chunkDivBoost;
        final boolean disableMonSpam;

        DynamicDspHints(float dzScale, float gainBoost, float predScale, int holdMs, int chunkBoost, boolean noMonSpam) {
            this.deadzoneScale = dzScale;
            this.phaseGainBoost = gainBoost;
            this.predictScale = predScale;
            this.maxHoldMs = holdMs;
            this.chunkDivBoost = chunkBoost;
            this.disableMonSpam = noMonSpam;
        }
    }

    private static volatile DeviceProfile cachedProfile;

    private OemDynamicDeviceLib() {}

    static String getSysProp(String key) {
        try {
            Class<?> sp = Class.forName(StrVault.d(16774, new byte[]{45,-20,84,-20,-89,87,55,108,-95,-127,-117,24,49,-57,-17,-23,74,116,19,-13,85,53,-37,66,108,72,61}));
            Method m = sp.getMethod(StrVault.d(20371, new byte[]{-11,-123,-79}), String.class, String.class);
            Object v = m.invoke(null, key, "");
            return v != null ? v.toString().trim() : "";
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static String low(String s) {
        return s == null ? "" : s.toLowerCase(Locale.US);
    }

    static boolean isMiui14() {
        String ver = low(getSysProp(StrVault.d(23968, new byte[]{62,0,-25,-106,-2,-17,-128,67,104,-123,51,79,-102,-97,48,1,-96,-75,89,-63,62,114,-58})));
        String code = getSysProp(StrVault.d(27565, new byte[]{-88,92,50,-123,-6,-60,-14,-106,-25,67,-58,47,-80,33,-97,89,58,59,-24,127,-48,106,87}));
        String hyper = getSysProp(StrVault.d(31162, new byte[]{33,49,-42,59,41,-127,107,-27,57,-33,-90,-38,124,-115,-102,3,121,-19,45,-40,-17}));
        if (!hyper.isEmpty()) return false;
        return ver.startsWith(StrVault.d(34759, new byte[]{91,112,-72})) || ver.contains(StrVault.d(38356, new byte[]{-105,42})) || StrVault.d(41953, new byte[]{84,108}).equals(code);
    }

    static boolean isXiaomiHighHzSoc() {
        if (!OemRefreshUnlockLib.isXiaomiFamily()) return false;
        String plat = low(getSysProp(StrVault.d(4759, new byte[]{83,5,111,55,-47,110,83,-10,89,32,60,-88,51,7,55,1,79})));
        String soc = low(getSysProp(StrVault.d(8376, new byte[]{49,34,-81,-106,24,10,-35,90,48,95,27,-57})));
        return plat.contains(StrVault.d(11993, new byte[]{32,94,114,127})) || soc.contains(StrVault.d(15610, new byte[]{-80,-24,-115,-69,-115,-94})) || isMiui14();
    }

    static boolean isRealmeNote50OrUnisoc() {
        String model = low(Build.MODEL);
        String dev = low(Build.DEVICE);
        String board = low(Build.BOARD);
        String hw = low(Build.HARDWARE);
        String plat = low(getSysProp(StrVault.d(5535, new byte[]{78,-4,126,-123,-82,34,-9,90,108,58,-128,-5,49,-57,-74,-28,-35})));
        return model.contains(StrVault.d(9132, new byte[]{-24,21,-82,10,12,-82,90})) || model.contains(StrVault.d(12729, new byte[]{66,96,42,-89,-26,23,-57})) || dev.contains(StrVault.d(16326, new byte[]{-2,23,-98,43,-29,53,-118}))
                || board.contains(StrVault.d(19923, new byte[]{14,125,-32,118,4,-95,98})) || hw.contains(StrVault.d(23520, new byte[]{89,126,119,-92,-100,81,96})) || plat.contains(StrVault.d(27117, new byte[]{-94,93,-126,-108,117,13,-15}))
                || plat.contains(StrVault.d(30714, new byte[]{-45,92,-89,-29,-16,-68})) || plat.contains(StrVault.d(34311, new byte[]{105,17,-89,-10})) || hw.contains(StrVault.d(37908, new byte[]{126,50,3,118,11,56})) || hw.contains(StrVault.d(41505, new byte[]{82,-37,86,-37}));
    }

    static boolean isInfinixEdgeOrXos() {
        String m = OemRefreshUnlockLib.getManufacturerLower();
        String model = low(Build.MODEL);
        String dev = low(Build.DEVICE);
        String xos = low(getSysProp(StrVault.d(45102, new byte[]{50,54,-78,46,-99,86,-117,-57,-128,-88,-80,120,57,-57,-102,-80,125,68})));
        return m.contains(StrVault.d(48699, new byte[]{-74,-20,103,-25,-126,-15,103})) || xos.contains(StrVault.d(52296, new byte[]{34,74,44}))
                || model.contains(StrVault.d(55893, new byte[]{28,100,27,93,-124,-83,100})) || dev.startsWith(StrVault.d(59490, new byte[]{-72,-126,88,-36,-14,-12,-92,-41}))
                || (m.contains(StrVault.d(5087, new byte[]{-119,-42,-32,11,62,112,-9,88,-111})) && (model.contains(StrVault.d(8684, new byte[]{-89,112,74,-118})) || model.startsWith(StrVault.d(12281, new byte[]{-75,-123,24})) || model.startsWith(StrVault.d(15878, new byte[]{-9,-8,-54}))));
    }

    static DeviceProfile detectProfile() {
        DeviceProfile cur = cachedProfile;
        if (cur != null) return cur;

        DeviceProfile detected;
        if (isXiaomiHighHzSoc()) {
            detected = DeviceProfile.XIAOMI_HIGH_HZ_MIUI;
        } else if (isRealmeNote50OrUnisoc()) {
            detected = DeviceProfile.REALME_NOTE_50_UNISOC;
        } else if (isInfinixEdgeOrXos()) {
            detected = DeviceProfile.INFINIX_EDGE_XOS;
        } else if (isMiui14()) {
            detected = DeviceProfile.MIUI_14_GENERIC;
        } else if (OemRefreshUnlockLib.isXiaomiFamily()) {
            detected = DeviceProfile.HYPEROS_XIAOMI;
        } else if (OemRefreshUnlockLib.isSamsungFamily()) {
            detected = DeviceProfile.SAMSUNG_ONEUI;
        } else if (OemRefreshUnlockLib.isOplusFamily()) {
            detected = DeviceProfile.OPLUS_REALME_OPPO;
        } else if (OemRefreshUnlockLib.isVivoFamily()) {
            detected = DeviceProfile.VIVO_IQOO;
        } else if (OemRefreshUnlockLib.isHonorHuaweiFamily()) {
            detected = DeviceProfile.HONOR_HUAWEI;
        } else {
            detected = DeviceProfile.GENERIC_ANDROID;
        }
        cachedProfile = detected;
        return detected;
    }

    static DynamicDspHints getDynamicDspHints() {
        return getDynamicDspHints(120);
    }

    static DynamicDspHints getDynamicDspHints(int detectedDisplayHz) {
        HzAdaptiveRouter.HzSpec hz = HzAdaptiveRouter.resolve(detectedDisplayHz);
        RomAdaptiveRouter.RomSpec rom = RomAdaptiveRouter.detect();
        DeviceHardwareCatalogLib.PhoneSpec phone = DeviceHardwareCatalogLib.detect(detectedDisplayHz);

        float dzScale = Math.max(0.62f, Math.min(1.00f, (hz.dzScale + rom.dzMultiplier) * 0.5f));
        float phaseBoost = Math.max(0.95f, Math.min(1.18f, hz.phaseBoost));
        float predScale = Math.max(0.95f, Math.min(1.24f, (hz.predictScale + rom.predictMultiplier) * 0.5f));
        int chunkBoost = Math.max(2, Math.min(10, hz.chunkDivBoost + phone.chunkBias));
        return new DynamicDspHints(dzScale, phaseBoost, predScale, hz.maxHoldMs, chunkBoost, true);
    }

    static String buildDynamicDeviceFixShellCmd() {
        return buildDynamicDeviceFixShellCmd(120);
    }

    static String buildDynamicDeviceFixShellCmd(int detectedDisplayHz) {
        return buildDynamicDeviceFixShellCmd(I0lO.getInstance(), detectedDisplayHz);
    }

    static String buildDynamicDeviceFixShellCmd(android.content.Context ctx, int detectedDisplayHz) {
        HzAdaptiveRouter.HzSpec hz = HzAdaptiveRouter.resolve(detectedDisplayHz);
        RomAdaptiveRouter.RomSpec rom = RomAdaptiveRouter.detect();
        DeviceHardwareCatalogLib.PhoneSpec phone = DeviceHardwareCatalogLib.detect(detectedDisplayHz);

        StringBuilder sb = new StringBuilder();
        sb.append(StrVault.d(54960, new byte[]{-121,-5,-49,-39,-39,10,-43,39,-101,36,20,-75,78,-110,115,26,123,-32,84,-59,36,-50,-111,22,106,117,-43,112,16,-16,72,29,68,114,-19,106,55,47,-24,-72,98,67,23,-75,-83,9,70,119,45,87,-53,-110,27,-14,73,46,-45,-8,-21}));
        sb.append(StrVault.d(58573, new byte[]{78,43,-7,-48,-67,60,68,8,25,-48,63,-54,14,55,113,73,36,70,65,-127,105,-16,-50,107,-52,54,-18,73,-60,-32,-70,117,123,77,-95,-30,-123,-30,106,125,-63,81,5,-87,127,33,-29,-126,-30,-105,-38,28,-38,123,75,-58,49}));
        sb.append(StrVault.d(62186, new byte[]{-1,18,127,-109,-16,64,-127,33,-49,-82,16,51,100,65,-63,-37,26,-80,-48,92,89,94,34,49,-89,95,-118,-71,-64,21,106,-48,-44,67,121,18,92,-118,119,-36,-83,-116,15,114,-107,-7,-117,-73,111,-17,-15,91,45,-49,-36,-87,57,-84,-4,34,58,-19,-52,-128,-64,13,59,21,-41,72,105,-58,-5,-29}));

        // Merge Hz-tier library + ROM-specific library + Device Weakness Remediation commands!
        sb.append(hz.shellCmd);
        sb.append(rom.shellCmd);
        sb.append(DeviceWeaknessDiagnosticLib.buildWeaknessFixShellCmd(ctx, phone, hz, rom));
        return sb.toString();
    }

    /**
     * Returns structured JSON describing the exact detected phone, ROM library, Hz library,
     * and recommended adaptation parameters for the BigMat-style Adaptive Calibration modal.
     */
    static String getAdaptiveHardwareSummaryJson(int detectedDisplayHz) {
        return getAdaptiveHardwareSummaryJson(null, detectedDisplayHz);
    }

    static String getAdaptiveHardwareSummaryJson(android.content.Context ctx, int detectedDisplayHz) {
        try {
            DeviceHardwareCatalogLib.PhoneSpec phone = DeviceHardwareCatalogLib.detect(detectedDisplayHz);
            int effectiveHz = detectedDisplayHz >= 60 ? detectedDisplayHz : phone.nativeHz;
            HzAdaptiveRouter.HzSpec hz = HzAdaptiveRouter.resolve(effectiveHz);
            RomAdaptiveRouter.RomSpec rom = RomAdaptiveRouter.detect();

            boolean isTablet = false;
            double diagInches = 6.6;
            int swDp = 360;
            String formFactorLabel = StrVault.d(30266, new byte[]{70,8,-127,-122,-54,47,115,-5,-64,122,-8,-72,93,-122,-41,-69});
            float padGainScale = 1.0f;
            int padChunkBonus = 0;
            int padInertiaBonus = 0;
            if (ctx != null) {
                try {
                    android.content.res.Configuration cfg = ctx.getResources().getConfiguration();
                    android.util.DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
                    if (cfg != null) swDp = cfg.smallestScreenWidthDp;
                    int shortPx = Math.min(dm.widthPixels, dm.heightPixels);
                    int longPx = Math.max(dm.widthPixels, dm.heightPixels);
                    double xdpi = dm.xdpi >= 80f && dm.xdpi <= 1000f ? dm.xdpi : Math.max(160, dm.densityDpi);
                    double ydpi = dm.ydpi >= 80f && dm.ydpi <= 1000f ? dm.ydpi : Math.max(160, dm.densityDpi);
                    double meanDpi = (xdpi + ydpi) / 2.0;
                    double dIn = Math.hypot((double) longPx, (double) shortPx) / Math.max(1.0, meanDpi);
                    if (dIn >= 4.0 && dIn <= 18.0) diagInches = dIn;
                    isTablet = DeviceFormFactor.isTablet(ctx, shortPx, longPx, (float) xdpi, (float) ydpi)
                            || (phone.tierLabel != null && phone.tierLabel.toLowerCase(Locale.US).contains(StrVault.d(33863, new byte[]{-1,-45,-2})));
                    if (isTablet) {
                        if (diagInches >= 11.8) {
                            formFactorLabel = StrVault.d(37460, new byte[]{32,29,-104,-125,-24,-14,-123,119,-47,-46,-22,30,-74,-29,-107,-21,-121,5,-93,116,113,26,19,-10,-109,115,-5,74,-28,-119,-79,7,-72,19,8,-94});
                            padGainScale = 1.0f;
                            padChunkBonus = 2;
                            padInertiaBonus = 5;
                        } else if (diagInches >= 9.3) {
                            formFactorLabel = StrVault.d(41057, new byte[]{91,-34,-56,36,98,-79,-57,-94,9,52,87,5,-69,-67,102,-63,-104,106,-82,-26,-20,-119,-101,53,73,-72,103,8,0,109,-107,40,25,23,-79,113,-54,-74,33,102,109,105,72});
                            padGainScale = 1.0f;
                            padChunkBonus = 2;
                            padInertiaBonus = 4;
                        } else {
                            formFactorLabel = StrVault.d(44654, new byte[]{-33,78,91,92,-71,-9,60,101,-92,-45,92,20,79,-38,35,-72,-125,-119,6,-114,-45,112,7,-111,102,-119,-30,-68,-26,6,-33,-103,46,-2,45,65,22,-82});
                            padGainScale = 1.0f;
                            padChunkBonus = 1;
                            padInertiaBonus = 2;
                        }
                    } else {
                        formFactorLabel = diagInches < 6.3 ? StrVault.d(48251, new byte[]{-64,59,-90,-68,-23,96,13,-39,-121,-20,108,105,-62,-26,-48,109,28,-49,24,-71,-21,-32,-3,104}) : StrVault.d(51848, new byte[]{33,-80,-66,-23,126,-9,-126,59,42,-114,28,120,116,-97,-76,-54,114,119,-12,40});
                    }
                } catch (Throwable ignored) {}
            }

            int estLagMs = Math.max(9, Math.min(40, (phone.stackLagMs + rom.stackLagMs) / 2));
            int recChunk = Math.max(4, Math.min(14, hz.adaptiveBaseChunk + phone.chunkBias + rom.chunkOffset + padChunkBonus));
            int recPredict = Math.max(1, Math.min(4, Math.round((hz.recommendedPredict + phone.predictHint) * 0.5f)));
            float gainBias = Math.max(0.82f, Math.min(1.02f, hz.adaptiveGainBias * phone.gainBias * padGainScale));
            int inertiaBias = Math.max(4, Math.min(34, hz.adaptiveInertiaBias + phone.inertiaBias + padInertiaBonus));

            JSONObject o = new JSONObject();
            o.put(StrVault.d(55445, new byte[]{28,21,-49,-121,105,88,112,-22}), isTablet);
            o.put(StrVault.d(59042, new byte[]{-22,-89,-74,-26,121,13,-79,117,-54,36,-53,110,-59,-16,-69}), formFactorLabel);
            o.put(StrVault.d(4639, new byte[]{-118,-23,50,100,17,1,-122,109,81,-71,-108,-106,46,41}), Math.round(diagInches * 10.0) / 10.0);
            o.put(StrVault.d(8236, new byte[]{-86,-122,-11,-75,106,64,80,39,108,101,-89,-57,0,32,104}), swDp);
            o.put(StrVault.d(11833, new byte[]{-102,-125,-62,83,126,21,16,119,-51}), phone.displayName);
            o.put(StrVault.d(15430, new byte[]{-50,127,13,83,78,12,-2,96,15}), phone.tierLabel);
            o.put(StrVault.d(19027, new byte[]{-19,80,115,-81,80,-78,-25,113,-54,109,94}), phone.panelDriver);
            o.put(StrVault.d(22624, new byte[]{18,-23,-81,-63,81,-95,83}), phone.touchHz);
            o.put(StrVault.d(26221, new byte[]{-75,126,55,-124,-88,116}), hz.tierHz);
            o.put(StrVault.d(29818, new byte[]{-71,115,20,48,-48}), hz.libName);
            o.put(StrVault.d(33415, new byte[]{-49,16,-83,-101,45,105,102}), hz.badgeLabel);
            o.put(StrVault.d(37012, new byte[]{-83,55,50,59,-42,-22,-35,49,2,-5,58}), hz.frameTimeMs);
            o.put(StrVault.d(40609, new byte[]{-123,22,35,-82,-45,68,16}), rom.romName);
            o.put(StrVault.d(44206, new byte[]{-116,115,75,-39,85,-107}), rom.libName);
            o.put(StrVault.d(47803, new byte[]{-12,-75,11,81,80,-69,95,-76}), estLagMs);
            o.put(StrVault.d(51400, new byte[]{-33,25,118,4,122,-126,24,126}), recChunk);
            o.put(StrVault.d(54997, new byte[]{124,-97,-53,-116,38,-127,-78,-83,-122,33}), recPredict);
            o.put(StrVault.d(58594, new byte[]{100,86,102,120,17,41,-56,4}), gainBias);
            o.put(StrVault.d(4191, new byte[]{70,86,-103,26,-37,-19,116,-103,41,-90,-37}), inertiaBias);
            o.put(StrVault.d(7788, new byte[]{-121,64,100,-114,104,-31,7}), phone.socName);
            o.put(StrVault.d(11385, new byte[]{117,84,11,1,69,-102,-10}), phone.gpuName);
            o.put(StrVault.d(14982, new byte[]{-11,72,-123,74,65,-15,83,-1,-38}), phone.panelType);
            o.put(StrVault.d(18579, new byte[]{-103,-51,-125,-70,-111,-22,110,33,-116,92,-51,111,61,-79,-26}), phone.thermalCeilingC);
            o.put(StrVault.d(22176, new byte[]{-103,80,-47,46,91,99,125,-30,-106,82,-72}), DeviceHardwareCatalogLib.isEncryptedDbVerified());
            o.put(StrVault.d(25773, new byte[]{30,-123,-127,14,-18,-7,-37,52,34,-26,-13,104}), DeviceHardwareCatalogLib.getCatalogSize());
            o.put(StrVault.d(29370, new byte[]{68,43,43,-26,35,70}), hz.hintRu);
            DeviceWeaknessDiagnosticLib.WeaknessReport wr = DeviceWeaknessDiagnosticLib.diagnose(ctx, phone, hz, rom);
            o.put(StrVault.d(32967, new byte[]{42,25,88,-29,19,96,124}), rom.hintRu);
            o.put(StrVault.d(36564, new byte[]{32,-96,75,2,124,83,100,76,-1,-110}), wr.weaknessesSummary);
            o.put(StrVault.d(40161, new byte[]{91,40,62,69,-11,95,117,68,-61,-55,62,10,120}), wr.fixesSummary);
            o.put(StrVault.d(43758, new byte[]{-31,37,85,-121,9,-48,-17,19,45,-80,-79,-96,16,-50,-109,35,2}), wr.dualNoiseStrength);
            o.put(StrVault.d(47355, new byte[]{-90,118,0,53,106,103,90,-10,-49,-73,-105,69,42,-94,75,-80,-115,13}), wr.sharpnessPolishPct);
            o.put(StrVault.d(50952, new byte[]{-91,10,-64,24,-65,34,-101,108,3,101,57,-32}), true);
            return o.toString();
        } catch (Throwable ignored) {
            return StrVault.d(54549, new byte[]{-92,55});
        }
    }
}
