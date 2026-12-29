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
        return StrVault.d(37486, new byte[]{80,-20,-29,-113,-16,57,103,43,77,35,-111,-67,23,-44,-98,-81,75,41,113,107,-83,-95,67,36,-113,-82,-36,-2,-117,100,-48,6,9,79,-34,-1,29,-61,-113,64,-1,-38,-10,92,26,-51,-116,38,21,117,82,-68,9}) +
               StrVault.d(41083, new byte[]{79,83,6,-96,-8,-66,-45,94,62,-6,92,21,-89,-28,-59,72,27,45,120,-80,-66,88,-54,80,107,118,52,80,-119,109,84,-58,-19,-116,81,37,-46,-47,-108,11,-95,42,52,28,-24,64,119,-109,20,-50,-35,16,27,111}) +
               StrVault.d(44680, new byte[]{-98,-24,-114,-107,127,-55,-68,-124,99,80,-36,124,-87,-67,121,-81,-115,-122,69,63,-8,7,-49,-49,-41,-111,-101,-29,-87,115,90,-97,-62,-49,-43,-90,19,-19,-54,-1,34,-47,25,13,-1,116,-112,-8,-69,-79,27,13,-22,1}) +
               StrVault.d(48277, new byte[]{70,107,-61,122,62,98,10,-7,-4,45,89,59,112,67,-113,124,121,20,-52,-51,-48,114,54,-86,-53,58,-1,-24,-63,45,66,-19,-121,85,85,89,113,34,-56,114,52,108,-79,6,84,46,-120,-122,59,-26,96,86,-93,-92}) +
               StrVault.d(51874, new byte[]{103,5,-120,-33,-78,-2,-79,118,49,-38,18,115,46,-39,66,92,-71,103,20,-24,46,81,37,-126,-86,-33,-96,89,22,-9,118,7,-92,71,-107,60,19,95,54,-38,111,-21,16,52,34,-77,119,-101,-25,-72,-127,63,-80,80}) +
               StrVault.d(55471, new byte[]{96,-62,-64,103,115,-103,37,94,42,-32,23,12,-112,-84,-39,79,93,99,-8,-118,98,-80,17,-57,120,-88,4,82,-1,-96,-39,124,37,57,18,-37,-19,100,8,106,-69,98,67,91,37,11,5,59,-48,-26,-6,89,120,-123}) +
               StrVault.d(59068, new byte[]{-81,-75,74,109,19,107,-121,20,-127,80,70,61,59,-42,26,72,118,63,82,-107,-40,-10,47,52,-90,-2,120,-115,-123,5,104,121,-124,81,-122,101,53,-123,-74,-10,-58,-86,10,45,-19,-125,92,59,-99,-33,1,99,48,52,56,94,25,104,-77,-118,-5,-111,-85,98,45,-76,-106,-69,-101,26,122,-110}) +
               StrVault.d(4665, new byte[]{45,86,21,-127,78,-103,6,81,104,45,38,-104,9,116,-26,-90,-47,21,-12,-29,-80,-74,-73,85,25,-31,113,-38,-64,-8,-127,39,118,-57,-12,-46,48,-117,36,-49,8,70,77,-41,-94,125,115,45,-110,97,89,-72,-77,42,-74,-127,29,126,14,120,-19,62,-43,48}) +
               StrVault.d(8262, new byte[]{-27,-1,-84,93,-117,55,51,-66,87,81,-61,110,-21,27,62,-89,-70,-2,102,114,-35,41,-95,-126,-121,96,66,116,15,125,81,91,-17,45,-91,-74,102,19,-60,-59,46,-32,94,18,-30,-89,36,62,52,47,-111,94,-6,-114,-98,-26,-128,56,69,-4}) +
               StrVault.d(11859, new byte[]{50,72,-7,46,5,-128,58,-93,76,84,13,-79,99,65,125,-24,-84,-32,119,-76,105,27,96,111,-105,-71,-112,-77,1,104,38,-61,-111,16,71,39,38,84,-21,13,-112,-110,75,-8,-119,10,-120,-12,64,55,-110,-48,81,-3,-92,24,-117,-98,92,-61,-28,-117,23,7,115,23}) +
               StrVault.d(15456, new byte[]{121,-117,-18,66,16,103,-98,-81,-77,27,95,32,-68,108,-2,7,-37,-125,95,-92,-96,62,-29,-13,-125,115,-124,-80,-119,-96,-93,43,117,124,38,-103,-34,124,14,-10,-19,34,-1,-84,-103,-12,-100,100,53,31,41,64,89,-57,-42,17,-113,100,-95,105,-95,88,-36,44,-47,-51}) +
               StrVault.d(19053, new byte[]{-118,-3,11,73,112,92,-60,73,52,-118,-110,-113,30,-52,-22,-31,0,71,-7,-55,60,-26,114,-67,112,-113,-35,-17,-55,114,-7,39,116,39,18,-53,12,110,50,102,-8,-111,-7,38,83,-90,-103,50,32,33,-122,-125,-53,-41}) +
               StrVault.d(22650, new byte[]{-58,-112,-88,-123,39,-120,-73,62,-63,28,-122,111,-68,-56,-41,68,90,-13,19,49,50,-99,73,86,-110,-11,124,-106,-103,-90,-96,81,13,68,-27,-22,-11,29,27,24,49,-18,-9,55,-74,57,-70,53,-52,24,-58,-36,-28,106,35,2,-11,19,20}) +
               StrVault.d(26247, new byte[]{24,-69,-93,-114,-96,40,12,-104,-40,90,113,64,20,-47,-15,-81,86,110,15,86,-27,-61,111,-117,34,46,-118,97,-110,-107,12,-10,-110,107,56,4,-111,-30,50,34,-70,-124,-6,7,-128,4,-27,66,-6,116,114,63,-113,19,-46,-33,-68,-100});
    }
}
