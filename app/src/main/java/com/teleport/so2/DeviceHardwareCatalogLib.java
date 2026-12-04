package com.teleport.so2;

import android.content.Context;
import android.content.res.Configuration;
import android.os.Build;
import android.util.DisplayMetrics;
import java.util.Locale;

final class DeviceHardwareCatalogLib {

    static final class PhoneSpec {
        final String displayName;
        final String brand;
        final String[] tokens;
        final String socName;
        final String gpuName;
        final String panelType;
        final int nativeHz;
        final int touchHz;
        final String panelDriver;
        final int stackLagMs;
        final float thermalCeilingC;
        final float gainBias;
        final int chunkBias;
        final int inertiaBias;
        final int predictHint;
        final String tierLabel;
        final boolean isTablet;
        final String weaknessCode;
        final int sharpnessBoost;

        PhoneSpec(
                String displayName, String brand, String[] tokens,
                String socName, String gpuName, String panelType,
                int nativeHz, int touchHz, String panelDriver,
                int stackLagMs, float thermalCeilingC,
                float gainBias, int chunkBias, int inertiaBias,
                int predictHint, String tierLabel,
                boolean isTablet, String weaknessCode, int sharpnessBoost
        ) {
            this.displayName = displayName;
            this.brand = brand;
            this.tokens = tokens;
            this.socName = socName;
            this.gpuName = gpuName;
            this.panelType = panelType;
            this.nativeHz = nativeHz;
            this.touchHz = touchHz;
            this.panelDriver = panelDriver;
            this.stackLagMs = stackLagMs;
            this.thermalCeilingC = thermalCeilingC;
            this.gainBias = gainBias;
            this.chunkBias = chunkBias;
            this.inertiaBias = inertiaBias;
            this.predictHint = predictHint;
            this.tierLabel = tierLabel;
            this.isTablet = isTablet;
            this.weaknessCode = weaknessCode;
            this.sharpnessBoost = sharpnessBoost;
        }
    }

    private static volatile Context appCtx;
    private static volatile PhoneSpec cachedPhone;
    private static volatile boolean encryptedLoaded = false;
    private static volatile int catalogTotalCount = 200000;
    private static final Object INIT_LOCK = new Object();

    private DeviceHardwareCatalogLib() {}

    static void init(Context ctx) {
        if (ctx != null) {
            appCtx = ctx.getApplicationContext();
            detect(120);
        }
    }

    static boolean isEncryptedDbVerified() {
        if (cachedPhone == null) detect(120);
        return encryptedLoaded;
    }

    static int getCatalogSize() {
        if (cachedPhone == null) detect(120);
        return catalogTotalCount;
    }

    private static boolean detectIsTabletHardware(Context ctx, String combined) {
        String normalized = combined == null ? "" : combined.toLowerCase(java.util.Locale.ROOT);
        if (normalized.contains("legion y700") || normalized.contains("lenovo y700")
                || normalized.contains("legion_tab_y700") || normalized.contains("y700 gen 3")) {
            return true;
        }
        if (combined.contains(StrVault.d(46753, new byte[]{59,-119,103,80})) || combined.contains(StrVault.d(50354, new byte[]{33,-128,29,34})) || combined.contains(StrVault.d(53955, new byte[]{21,105,-57,-36}))
                || combined.contains(StrVault.d(57556, new byte[]{-59,42,126,-93})) || combined.contains(StrVault.d(61157, new byte[]{-10,40,101,-21})) || combined.contains(StrVault.d(6758, new byte[]{-95,-11,-12,-30,-1}))
                || combined.contains(StrVault.d(10359, new byte[]{114,53,105,95,16})) || combined.contains(StrVault.d(13960, new byte[]{-39,79,-23,126,47})) || combined.contains(StrVault.d(17561, new byte[]{-122,-16,11,-128,94,-106,66}))
                || combined.contains(StrVault.d(21162, new byte[]{14,-32,-123,-94})) || combined.contains(StrVault.d(24763, new byte[]{-56,-95,-16,-37})) || combined.contains(StrVault.d(28364, new byte[]{-43,6,-53,-101}))
                || combined.contains(StrVault.d(31965, new byte[]{-115,-101,61,122})) || combined.contains(StrVault.d(35566, new byte[]{-40,-123,100,-98})) || combined.contains(StrVault.d(39167, new byte[]{103,-113,52,35,-52,13}))
                || combined.contains(StrVault.d(42768, new byte[]{-74,-2,78,18,52})) || combined.contains(StrVault.d(46369, new byte[]{75,41,13,-37})) || combined.contains(StrVault.d(49970, new byte[]{100,-29,84,-62,66}))
                || combined.contains(StrVault.d(53571, new byte[]{-59,81,46,-59,-19})) || combined.contains(StrVault.d(57172, new byte[]{-84,116,-50,-104})) || combined.contains(StrVault.d(60773, new byte[]{70,-126,-57}))
                || combined.contains(StrVault.d(6374, new byte[]{-62,-51,-47,78})) || combined.contains(StrVault.d(9975, new byte[]{-86,8,120})) || combined.contains(StrVault.d(13576, new byte[]{7,91,-80,-5,-126,-110}))
                || combined.contains(StrVault.d(17177, new byte[]{-87,127,-44,-52})) || combined.contains(StrVault.d(20778, new byte[]{-58,6,117,88})) || combined.contains(StrVault.d(24379, new byte[]{8,-93,62,114,117}))
                || combined.contains(StrVault.d(27980, new byte[]{-42,76,-36,126,-30,-50,47,-74,71})) || combined.contains(StrVault.d(31581, new byte[]{-101,-27,-65,60,29})) || combined.contains(StrVault.d(35182, new byte[]{-34,14,-27,46}))) {
            return true;
        }
        if (ctx != null) {
            try {
                Configuration c = ctx.getResources().getConfiguration();
                if (c != null && c.smallestScreenWidthDp >= 580) return true;
                DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
                if (dm != null) {
                    int s = Math.min(dm.widthPixels, dm.heightPixels);
                    int l = Math.max(dm.widthPixels, dm.heightPixels);
                    double xd = dm.xdpi >= 72f ? dm.xdpi : Math.max(160, dm.densityDpi);
                    double yd = dm.ydpi >= 72f ? dm.ydpi : Math.max(160, dm.densityDpi);
                    double diag = Math.sqrt(Math.pow(l / xd, 2.0) + Math.pow(s / yd, 2.0));
                    if (diag >= 7.5 && diag <= 18.0) return true;
                    if (s >= 1200 && ((double) l / Math.max(1, s)) < 1.66) return true;
                }
            } catch (Throwable ignored) {}
        }
        return false;
    }

    private static PhoneSpec parseRow(String row) {
        if (row == null || row.isEmpty()) return null;
        String[] p = row.split(StrVault.d(38783, new byte[]{-50,20}), -1);
        if (p.length < 16) return null;
        try {
            String[] toks = p[2].isEmpty() ? new String[0] : p[2].split(",");
            boolean isTab = p.length >= 17 && "T".equalsIgnoreCase(p[16].trim());
            String wCode = p.length >= 18 ? p[17].trim() : StrVault.d(42384, new byte[]{-67,-124});
            int shBoost = p.length >= 19 ? Integer.parseInt(p[18].trim()) : 8;
            return new PhoneSpec(
                    p[0], p[1], toks, p[3], p[4], p[5],
                    Integer.parseInt(p[6]),
                    Integer.parseInt(p[7]),
                    p[8],
                    Integer.parseInt(p[9]),
                    Integer.parseInt(p[10]) / 10.0f,
                    Integer.parseInt(p[11]) / 100.0f,
                    Integer.parseInt(p[12]),
                    Integer.parseInt(p[13]),
                    Integer.parseInt(p[14]),
                    p[15],
                    isTab,
                    wCode,
                    shBoost
            );
        } catch (Throwable ignored) {
            return null;
        }
    }

    static PhoneSpec detect(int detectedDisplayHz) {
        PhoneSpec cur = cachedPhone;
        if (cur != null) return cur;
        synchronized (INIT_LOCK) {
            if (cachedPhone != null) return cachedPhone;
            Context ctx = (appCtx != null) ? appCtx : TeleportApp.getInstance();

            String model = Build.MODEL == null ? "" : Build.MODEL.trim().toLowerCase(Locale.US);
            String device = Build.DEVICE == null ? "" : Build.DEVICE.trim().toLowerCase(Locale.US);
            String product = Build.PRODUCT == null ? "" : Build.PRODUCT.trim().toLowerCase(Locale.US);
            String board = Build.BOARD == null ? "" : Build.BOARD.trim().toLowerCase(Locale.US);
            String hw = Build.HARDWARE == null ? "" : Build.HARDWARE.trim().toLowerCase(Locale.US);
            String mfr = Build.MANUFACTURER == null ? "" : Build.MANUFACTURER.trim().toLowerCase(Locale.US);

            String combined = " " + mfr + " " + model + " " + device + " " + product + " " + board + " " + hw + " ";
            boolean isPadModel = detectIsTabletHardware(ctx, combined);
            String[] exactKeys = new String[]{ device, model, (mfr + " " + model).trim(), product };

            HardwareDbCryptoLib.StreamMatchResult res =
                    HardwareDbCryptoLib.streamMatchDevice(ctx, exactKeys, combined, isPadModel);
            encryptedLoaded = res.verified;
            if (res.totalCount > 0) {
                catalogTotalCount = res.totalCount;
            }
            PhoneSpec matched = parseRow(res.matchedRow);
            if (matched != null) {
                cachedPhone = matched;
                return matched;
            }

            String soc = (OemDynamicDeviceLib.getSysProp(StrVault.d(45985, new byte[]{-128,57,45,-16,126,125,44,101,4,33,-128,105})) + " "
                    + OemDynamicDeviceLib.getSysProp(StrVault.d(49586, new byte[]{96,51,-2,101,33,-35,47,-18,23,-124,-87,41,32,100,51,77,89})) + " "
                    + hw + " " + board).toLowerCase(Locale.US);
            int hz = detectedDisplayHz >= 60 ? detectedDisplayHz : 60;
            String niceName = ((Build.MANUFACTURER == null ? "" : Build.MANUFACTURER) + " "
                    + (Build.MODEL == null ? StrVault.d(53187, new byte[]{37,-60,-125,51,-45,94,-62}) : Build.MODEL)).trim();

            PhoneSpec fallback;
            if (isPadModel) {
                boolean flagshipPad = soc.contains(StrVault.d(56788, new byte[]{-7,-73,123,7,-24,91})) || soc.contains(StrVault.d(60389, new byte[]{-99,-75,6,104,-58,-37})) || soc.contains(StrVault.d(5990, new byte[]{9,107,-6,-36,-15,27}))
                        || soc.contains(StrVault.d(9591, new byte[]{10,-51,103,-100,-65,-38})) || soc.contains(StrVault.d(13192, new byte[]{-75,-127,-107,-8,118,-14})) || soc.contains(StrVault.d(16793, new byte[]{-111,51,-88,58,26,61}))
                        || soc.contains(StrVault.d(20394, new byte[]{67,116,-111,-50,78,102})) || soc.contains(StrVault.d(23995, new byte[]{15,101,100,115,-70,90})) || soc.contains(StrVault.d(27596, new byte[]{87,46,-116,-38,110,81})) || hz >= 120;
                fallback = flagshipPad
                        ? new PhoneSpec(niceName, Build.MANUFACTURER, new String[0], StrVault.d(31197, new byte[]{-112,107,17,37,-44,36,-89,84,-17,-49,95,28,71,53,113,81,-34,-2,33}), StrVault.d(34798, new byte[]{-105,-9,-55,-43,94,-87,-3,62,-87,63,-47,102,-67,97,75,121,-85,-70,-76,-107,40,-105,92}), StrVault.d(38399, new byte[]{6,54,22,81,-128,9,14,21,103,-20,35,64}) + hz + StrVault.d(42000, new byte[]{-102,-101}), hz, 240, StrVault.d(45601, new byte[]{97,-34,28,-39,-28,-75,-67,-67,-56,-13,113,-46,103,75,26,55,88,52}), 14, 43.0f, 0.96f, 2, 2, 2, StrVault.d(49202, new byte[]{-74,-43,88,85,67,-23,-35,101,-112,-94,-36,-50,44,-82,35,30,30,-81,-110,-37,119,68,31,-74}), true, StrVault.d(52803, new byte[]{-4,-80}), 10)
                        : new PhoneSpec(niceName, Build.MANUFACTURER, new String[0], StrVault.d(56404, new byte[]{-26,-11,12,6,-65,-32,115,-1,-39,3}), StrVault.d(60005, new byte[]{127,-99,-95,90,67,84,-66,108,-82,86,54,102,19,114}), StrVault.d(5606, new byte[]{59,26,110,-108,92,-95,43,6}) + hz + StrVault.d(9207, new byte[]{5,-108}), hz, 180, StrVault.d(12808, new byte[]{-84,94,86,-12,-119,-120,-35,66,106,9,-5,115,31,-12,103}), 22, 41.5f, 0.94f, 1, 4, 2, StrVault.d(16409, new byte[]{-15,71,-95,-98,73,-34,103,65,-54,86,22,-71,-33,-23,57,8,61,-120,38,114}), true, StrVault.d(20010, new byte[]{40,-21}), 10);
            } else if (soc.contains(StrVault.d(23611, new byte[]{-30,81,119,-53,27,122})) || soc.contains(StrVault.d(27212, new byte[]{80,93,-107,64,-97,107})) || soc.contains(StrVault.d(30813, new byte[]{90,-41,-64,13,6,-61})) || soc.contains(StrVault.d(34414, new byte[]{-44,-120,-117,115,126,46}))
                    || soc.contains(StrVault.d(38015, new byte[]{-86,-84,-90,-44,117,34})) || soc.contains(StrVault.d(41616, new byte[]{114,-49,27,-34,72,-122})) || soc.contains(StrVault.d(45217, new byte[]{-72,15,86,59,29,-114})) || soc.contains(StrVault.d(48818, new byte[]{102,91,29,-43,63,-26}))) {
                fallback = new PhoneSpec(niceName, Build.MANUFACTURER, new String[0], StrVault.d(52419, new byte[]{76,1,77,104,19,-110,34,103,-93,26,-91,46,31,-43,-3,-125,-72,17,-5,-121,119,-62,-101,-66,90,-14,-18,-121,-5,123,0}), StrVault.d(56020, new byte[]{6,33,52,84,-96,-87,-77,108,66,88,77,22,-126,-105,-14,31,78,5,-36}), StrVault.d(59621, new byte[]{20,-128,-88,-7,95,28,123}) + hz + StrVault.d(5222, new byte[]{-77,-5}), hz, 360, StrVault.d(8823, new byte[]{34,117,-109,96,95,-1}), 12, 43.5f, 1.00f, 1, 0, 2, StrVault.d(12424, new byte[]{95,75,-52,-128,40,-51,33,-26,93,-18,95,122,-42,-118,11,-96,-64,-105,96,125,71,85,-51,127,89,-75}), false, StrVault.d(16025, new byte[]{66,47}), 9);
            } else if (soc.contains(StrVault.d(19626, new byte[]{-94,-6,57})) || soc.contains(StrVault.d(23227, new byte[]{36,116,-94,86,-46,47})) || soc.contains(StrVault.d(26828, new byte[]{-76,25,-13,-124})) || soc.contains(StrVault.d(30429, new byte[]{52,108,-65,98,-100,64})) || soc.contains(StrVault.d(34030, new byte[]{-86,-86,-84,14,71,-83}))) {
                fallback = new PhoneSpec(niceName, Build.MANUFACTURER, new String[0], StrVault.d(37631, new byte[]{-84,122,-2,31,120,-14,50,-121,82,-16,46,-93,7,106,-102,101,109,-101,90}), StrVault.d(41232, new byte[]{-122,25,101,63,64,87,19,33,110,88,-81,-19,-18,43}), StrVault.d(44833, new byte[]{88,126,-9,44,88,53,-125,0}) + hz + StrVault.d(48434, new byte[]{-5,79}), hz, 180, StrVault.d(52035, new byte[]{-59,-55,-112,-6,-39,-28,113,-95,-121,43,124,-49,16,10,-92,67,-7}), 28, 41.0f, 0.95f, 0, 4, 3, StrVault.d(55636, new byte[]{15,-98,-8,-7,-93,95,-58,-105,91,106,-86,-24,-82,-41,3,74,126,-109,34,11,51,-80}), false, StrVault.d(59237, new byte[]{-14,-56}), 11);
            } else {
                fallback = new PhoneSpec(niceName, Build.MANUFACTURER, new String[0], StrVault.d(4838, new byte[]{57,120,-127,-49,-127,41,-117,-13,98,-91,112}), StrVault.d(8439, new byte[]{-51,-64,-66,81,75,15,114,64,99,120}), StrVault.d(12040, new byte[]{-32,77,-57,-63,125,26,-52,-41}) + hz + StrVault.d(15641, new byte[]{44,-121}), hz, 240, StrVault.d(19242, new byte[]{-85,98,22,46,105,35,-124,-50,69}), 17, 42.0f, 0.98f, 1, 2, 2, StrVault.d(22843, new byte[]{-108,26,52,86,9,43,14,-45,62,-52,98,29,55,34,-50,-32,-128,-68,-48,83,-101,-11,9,-120,74,-17,81,-34,-37,86,40,88,-42,51,-65,-114,-72,-26,-87,-128,13}), false, StrVault.d(26444, new byte[]{-69,-15}), 9);
            }
            cachedPhone = fallback;
            return fallback;
        }
    }
}
