package com.teleport.so2.p0;

import com.teleport.so2.*;
import com.teleport.so2.p2.*;
import com.teleport.so2.p4.*;

import android.os.Build;
import java.util.Locale;

/**
 * Multi-OEM display refresh-rate request library (Android 8+):
 * - Realme / OPPO / OnePlus (Realme UI, ColorOS, OxygenOS):
 *     min_refresh_rate = 1.0, peak_refresh_rate = targetHz.0 + Oplus OEM modes
 *     (requests the selected peak display mode where the OEM exposes it)
 * - Xiaomi / HyperOS / MIUI, Samsung OneUI, Vivo/iQOO OriginOS/Funtouch,
 *   Infinix/Tecno/itel XOS/HiOS, Honor/Huawei MagicOS, Pixel/ROG/RedMagic/AOSP:
 *     requests the selected display refresh mode through system/OEM settings.
 * - Uses integer refresh modes reported by Android, including OEM-specific rates such as 72/83 Hz.
 * - Caps requests at 240 Hz and never invents a mode absent from the reported mode list.
 */
final class OemRefreshUnlockLib {

    private static final int[] STANDARD_TIERS = new int[]{60, 90, 120, 144, 165, 185, 240};

    private OemRefreshUnlockLib() {}

    static String getManufacturerLower() {
        String m = Build.MANUFACTURER != null ? Build.MANUFACTURER.toLowerCase(Locale.US) : "";
        String b = Build.BRAND != null ? Build.BRAND.toLowerCase(Locale.US) : "";
        return m + StrVault.k(1717932247, 2089545132, new byte[]{125}) + b;
    }

    static boolean isOplusFamily() {
        String s = getManufacturerLower();
        return s.contains(StrVault.d(57263, new byte[]{86,-101,-30,20,-6,-5})) || s.contains(StrVault.d(60860, new byte[]{36,-19,-101,63})) || s.contains(StrVault.d(6457, new byte[]{-92,20,69,70,52,91,-1})) || s.contains(StrVault.d(10054, new byte[]{-42,-41,97,-79,54}));
    }

    static boolean isXiaomiFamily() {
        // Xiaomi, Redmi and POCO devices may report different MANUFACTURER/BRAND values.
        String values = ((Build.MANUFACTURER == null ? "" : Build.MANUFACTURER) + StrVault.m(1548868823, new byte[]{-127}) +
                (Build.BRAND == null ? "" : Build.BRAND) + StrVault.m(245860498, new byte[]{-61}) +
                (Build.PRODUCT == null ? "" : Build.PRODUCT) + StrVault.k(1521308167, 833100767, new byte[]{-3}) +
                (Build.DEVICE == null ? "" : Build.DEVICE)).toLowerCase(Locale.US);
        return values.contains(StrVault.x(37303, new byte[]{86,-123,-53}, new byte[]{72,-94,-115})) || values.contains(StrVault.m(2040933544, new byte[]{72,93,29,30,-42})) || values.contains(StrVault.k(1153227003, 1882697704, new byte[]{3,-23,-119,63}));
    }

    static boolean isSamsungFamily() {
        return getManufacturerLower().contains(StrVault.d(24442, new byte[]{67,7,88,99,80,9,34}));
    }

    static boolean isVivoFamily() {
        String s = getManufacturerLower();
        return s.contains(StrVault.d(28039, new byte[]{-110,60,-48,76})) || s.contains(StrVault.d(31636, new byte[]{-29,87,-49,62}));
    }

    static boolean isTranssionFamily() {
        String s = getManufacturerLower();
        return s.contains(StrVault.d(35233, new byte[]{85,-114,71,12,69,-51,16})) || s.contains(StrVault.d(38830, new byte[]{85,-120,-80,-86,12})) || s.contains(StrVault.d(42427, new byte[]{11,29,-65,-46})) || s.contains(StrVault.d(46024, new byte[]{36,-117,-93,-48,50,107,54,111,124}));
    }

    static boolean isHonorHuaweiFamily() {
        String s = getManufacturerLower();
        return s.contains(StrVault.d(49621, new byte[]{-29,-78,-119,-34,63})) || s.contains(StrVault.d(53218, new byte[]{-30,73,-11,-6,31,4}));
    }

    static String getDetectedOemStrategyLabel(int targetHz) {
        if (isOplusFamily()) return StrVault.d(56815, new byte[]{54,123,-8,58,1,39,-27,-64,20,-125,-128,-25,48,-97,54,38,1,56,5,-75,8,-63,-113,-97,-15,109}) + targetHz + StrVault.d(60412, new byte[]{22,101,-111,55,-97});
        if (isXiaomiFamily()) return StrVault.d(6009, new byte[]{-61,-34,21,17,-113,97,-99,98,-89,-43,-54,47,-42,29,-60,-57,-33,-106,-53,-99,-106,-30,44,-119,25,115,-99,-105,95,-21,-74}) + targetHz + StrVault.d(9606, new byte[]{-100,114,-73,91,38});
        if (isSamsungFamily()) return StrVault.d(13203, new byte[]{-31,-62,104,64,116,-102,-69,-121,32,68,93,-17,-20,100,60,47,37,-92,-19,31,60,-7,104,68}) + targetHz + StrVault.d(16800, new byte[]{-36,-77,42,78,-83});
        if (isVivoFamily()) return StrVault.d(20397, new byte[]{80,-62,78,103,-28,-92,110,-17,-83,-22,-90,97,-21,-61,-91,120,41,92,110,-48,23,-62,-110,-17,-22,-82,-34,67}) + targetHz + StrVault.d(23994, new byte[]{-77,122,99,115,10});
        if (isTranssionFamily()) return StrVault.d(27591, new byte[]{32,75,-110,-119,-11,-60,83,-51,86,-100,58,-92,-16,104,14,38,124,74,-3,-7,-74,88,-41,82,43,120,101,-87,75,-5,120,-21}) + targetHz + StrVault.d(31188, new byte[]{-58,58,-116,-71,-81});
        if (isHonorHuaweiFamily()) return StrVault.d(34785, new byte[]{125,-101,40,-60,46,-106,37,-55,3,92,56,-107,28,-3,-52,-88,-77,-62,86,-122,37,82,-3,-98,-92,-72,57,19,-13,6,-72}) + targetHz + StrVault.d(38382, new byte[]{124,-23,98,115,80});
        return StrVault.d(41979, new byte[]{-117,-53,-120,-38,-20,93,-122,-126,-61,-22,-79,10,97,4,90,-108,-25,116,89,-20,-35,-107,81,-32,-4,-78}) + targetHz + StrVault.d(45576, new byte[]{83,-87,106,77,126});
    }

    /** Returns the real reported maximum, not a marketing bucket (60/90/120/144). */
    static int getMaxSupportedTier(int rawDeviceMaxHz) {
        return Math.max(60, Math.min(240, rawDeviceMaxHz));
    }

    static int[] getAvailableTiers(int rawDeviceMaxHz) {
        // Fallback for callers without a Display.Mode list. Include the reported
        // maximum itself so non-standard panels (for example 72/83 Hz) are not lost.
        java.util.TreeSet<Integer> modes = new java.util.TreeSet<>();
        for (int rate : STANDARD_TIERS) {
            if (rate <= rawDeviceMaxHz) modes.add(rate);
        }
        if (rawDeviceMaxHz >= 60 && rawDeviceMaxHz <= 240) modes.add(rawDeviceMaxHz);
        return toSortedArray(modes);
    }

    /** Only expose modes reported by Android; do not invent OEM refresh tiers. */
    static int[] getAvailableTiers(int rawDeviceMaxHz, int[] supportedModes) {
        final int safeMax = Math.max(60, Math.min(240, rawDeviceMaxHz));
        java.util.TreeSet<Integer> available = new java.util.TreeSet<>();
        if (supportedModes != null) {
            for (int rate : supportedModes) {
                if (rate >= 60 && rate <= safeMax) available.add(rate);
            }
        }
        // Do not synthesize a selectable tier when Android returned a mode list.
        // Non-standard rates (including 72/83 Hz) are exposed only when the
        // physical display explicitly reports them in Display.getSupportedModes().
        if (available.isEmpty()) available.add(safeMax);
        return toSortedArray(available);
    }

    private static int[] toSortedArray(java.util.SortedSet<Integer> rates) {
        int[] out = new int[rates.size()];
        int i = 0;
        for (Integer rate : rates) out[i++] = rate;
        return out;
    }

    static int snapToNearestSystemTier(int rawFps, int rawDeviceMaxHz) {
        return snapToNearestSystemTier(rawFps, rawDeviceMaxHz, new int[]{60, 90, 120, 144, 165, 185, 240});
    }

    static int snapToNearestSystemTier(int rawFps, int rawDeviceMaxHz, int[] supportedModes) {
        int[] tiers = getAvailableTiers(rawDeviceMaxHz, supportedModes);
        if (tiers == null || tiers.length == 0) return 60;
        int best = tiers[0];
        int bestDiff = Math.abs(rawFps - best);
        for (int t : tiers) {
            int d = Math.abs(rawFps - t);
            if (d < bestDiff || (d == bestDiff && t > best)) {
                bestDiff = d;
                best = t;
            }
        }
        return best;
    }


    static String buildRefreshResetShellCmd() {
        return "";
    }
}
