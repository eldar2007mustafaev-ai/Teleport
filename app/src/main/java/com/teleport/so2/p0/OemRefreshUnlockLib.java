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

    /**
     * Builds the OEM-specific shell command to request a display refresh mode:
     * - Realme/OPPO/OnePlus: min_refresh_rate = 1.0, peak_refresh_rate = targetHz.0
     * - All other OEMs: min_refresh_rate = targetHz.0, peak_refresh_rate = targetHz.0 (100% lock)
     */
    static String buildRefreshUnlockShellCmd(int targetHz) {
        final int safeHz = Math.max(60, Math.min(240, targetHz));
        StringBuilder sb = new StringBuilder();
        sb.append(StrVault.d(49173, new byte[]{-61,-104,120,110,-37,-126,116,48,70,20,88,127,95,-3,120,-22,-89,-72,-99,-11,-112,-84,83,79,71,-39,84,42,-21,44,-119,-88,59,-57,-40,78,-21,-56,109,10,-1,14,-127,-79,-58}));
        sb.append(StrVault.d(52770, new byte[]{-75,45,51,111,-29,-82,29,-92,38,-41,-41,37,56,-106,1,82,-24,-83,-32,-96,-43,-11,12,-60,123,57,-98,123,12,-79,-113,52,64,-20,18,-77,-46,-40,-82,4,-119,-29,25,0,29,39,-88,46,-96,-67,41,-87,17,22,-35,-22,-80,24,-40,-77,-85,-128,-16,-120,-27,10,7,-102,29,30,-66,104,-86,97,4,-20}));

        if (isOplusFamily()) {
            // Realme / OPPO / OnePlus: preserve dynamic minimum and request target peak refresh.
            int oplusMode = (safeHz <= 60) ? 2 : (safeHz <= 90 ? 1 : 0);
            sb.append(String.format(Locale.US,
                    StrVault.d(56367, new byte[]{50,-89,-114,116,120,73,-45,-110,101,87,-19,117,-21,52,55,123,-64,104,-75,111,-9,-44,-116,48,-122,-48,61,-49,117,-113,-27,-100,121,-88,55,-23,-34,65,124,127,-18,-95,-128,-49,-96,-117,75,-6,-22,-2,-48,-59,-26,21}) +
                    StrVault.d(59964, new byte[]{65,64,81,-68,37,75,100,40,-86,-4,-8,-76,4,68,-92,-124,-41,103,-39,87,43,118,-21,76,11,-31,25,-37,-30,-113,75,-90,58,-64,-93,15,73,52,-26,-48,-71,92,-123,38,99,14,49,-40,-25,46,109,21,-58,-28,-9,-78}) +
                    StrVault.d(5561, new byte[]{-25,-22,-74,-90,-97,112,-116,4,46,24,9,-112,7,-97,20,96,-76,106,-55,127,-126,77,-112,-23,85,-75,-101,73,-90,3,96,-68,68,-93,-26,-92,53,123,77,66,48,58,120,118,-96,-112,53,18,-101,90,-109,31,-85,57}) +
                    StrVault.d(9158, new byte[]{-57,-13,30,40,66,-32,117,-93,109,-2,-19,-66,68,-104,-37,92,-5,38,17,126,-31,-1,110,102,-9,-117,124,5,111,126,120,57,101,19,-19,18,-41,1,-35,-91,-67,-123,99,-17,-52,115,88,-121,117,-67,-52,-82,-95,86}) +
                    StrVault.d(12755, new byte[]{-120,65,-109,11,-29,-36,-31,38,-2,60,72,-7,112,42,80,54,-32,-126,-113,80,73,85,-126,-28,-49,-51,-126,53,-77,123,42,86,-6,55,-13,-2,117,25,-120,32,12,28,-10,-51,-2,48,36,-63,104,-73,84,31,109,35,-11,100,-40,26,-109,-70,126,-102,72,-95,-11,-60,-117,73,69,-27,113,-127}) +
                    StrVault.d(16352, new byte[]{-65,122,-100,105,-93,60,107,-84,-75,-28,-115,-128,-82,-62,63,-39,-62,-6,-25,-55,-12,-111,-57,60,-60,100,-11,61,96,124,-87,107,-100,96,-80,-108,-127,61,-28,3,-36,102,49,-17,0,37,118,-2,63,-112,67,-102,69,13,-54,111,34,-27,-108,-17,-27,-47,-60,-40}) +
                    StrVault.d(19949, new byte[]{-124,-39,97,-103,42,-24,-102,-15,-1,-126,40,39,6,44,28,106,-5,-93,-58,-94,99,-82,120,-24,-86,-79,14,20,76,89,1,-103,76,-105,-87,28,-64,57,103,70,-31,87,77,-34,-24,-9,53,51,39,100,-60,14,-104,60,-101,-67,-29,-103,-11,86}),
                    safeHz, safeHz, safeHz, oplusMode, oplusMode, oplusMode));
        } else {
            // Request a fixed system refresh range on other Android/OEM families.
            sb.append(String.format(Locale.US,
                    StrVault.d(23546, new byte[]{-27,3,-102,-40,110,89,116,-50,66,-79,-45,66,-6,35,65,-96,22,-17,102,120,125,121,-126,-26,57,117,11,106,-25,-6,-113,-13,-124,120,-29,-60,89,37,7,-53,-26,28,73,-83,-82,-78,-109,-98,11,98,115,-24,36,-64,78,54}) +
                    StrVault.d(27143, new byte[]{61,44,105,-38,13,-45,47,-17,51,121,-105,44,7,78,-76,-104,103,87,-52,35,90,-36,11,-125,110,-32,-107,80,-73,-16,-54,79,86,125,22,-122,-63,-126,-118,-4,35,125,-34,-6,-45,31,17,-29,60,81,-104,14,62,-22,-27}) +
                    StrVault.d(30740, new byte[]{-94,103,118,78,-112,-91,-43,99,-64,-26,-2,-91,43,102,79,108,-108,-116,-90,-21,111,-84,94,28,-21,-7,57,-78,31,114,101,-68,-98,-19,58,-75,88,86,-50,-15,-75,-103,-115,95,96,58,-125,85,36,-116,-34,72,87,124}) +
                    StrVault.d(34337, new byte[]{49,28,107,109,16,-85,9,62,15,-65,75,-78,-7,-56,28,127,-79,-99,122,76,-35,36,95,121,-25,26,-53,-111,-58,98,-75,52,-6,-91,-115,114,-118,73,-22,108,109,-92,-51,-40,46,-96,29,-123,106,46,-115,80,-50,-71}),
                    safeHz, safeHz, safeHz, safeHz));

            if (isXiaomiFamily()) {
                sb.append(String.format(Locale.US,
                        StrVault.d(37934, new byte[]{43,4,56,49,111,50,58,-95,34,63,40,127,7,-78,-123,-22,-15,103,-99,-7,20,-55,-76,50,-48,47,105,-120,29,-66,0,-71,61,-127,107,98,-32,-124,-62,-50,-66,-125,-100,85,59,-99,39,105,67,-128,108,-123,-123,-22}) +
                        StrVault.d(41531, new byte[]{92,-109,85,-54,105,42,4,-113,17,-26,13,-48,-15,-1,-26,84,-9,33,-53,-58,-1,-128,88,-25,74,37,-49,-101,21,-23,110,-89,48,-31,-83,-35,-42,23,78,-32,-84,50,-41,-70,19,-7,58,49,-117,-34,31,-22,104,19}) +
                        StrVault.d(45128, new byte[]{53,-80,-73,46,-10,126,-26,110,108,113,-105,58,92,25,-97,-34,-41,-75,110,84,84,-53,-102,-6,8,43,-34,-115,109,-13,-7,-117,-77,-11,-127,-77,72,-68,125,68,-127,-59,-58,-20,86,-108,-120,87,-101,65,60,-4,66}) +
                        StrVault.d(48725, new byte[]{-58,-85,-15,-20,-124,19,-96,13,-109,112,101,30,-83,112,45,-27,75,36,-116,3,-62,49,-93,-10,-38,-93,-13,23,82,41,-63,56,121,86,-35,-128,-21,-99,-123,53,-81,123,-32,-77,-99,87,1,-37,79,87}) +
                        StrVault.d(52322, new byte[]{82,109,-46,-83,-86,122,-96,26,30,-81,-90,39,-95,-86,4,124,-59,-78,-106,111,19,-62,120,21,-61,-127,-45,62,-45,-42,-92,43,102,94,118,-4,-101,-121,-29,117,-82,-87,-117,-109,-80,-87,19,4,71,62,-48,17,51,56,111,-119}) +
                        StrVault.d(55919, new byte[]{3,42,27,7,118,-119,-22,38,3,103,97,109,-88,-117,84,118,96,44,77,29,31,-78,122,-115,95,55,127,58,-70,-21,-17,108,-6,-40,46,34,14,63,52,-105,-65,-24,-76,61,-24}),
                        safeHz, safeHz, safeHz, safeHz));
            } else if (isSamsungFamily()) {
                int samMode = (safeHz <= 60) ? 0 : 1;
                sb.append(String.format(Locale.US,
                        StrVault.d(59516, new byte[]{82,-128,35,38,-102,95,-87,-66,-95,-108,-103,22,35,-123,109,42,71,104,86,-31,-71,-22,90,-49,90,-28,39,27,-91,63,-42,-31,-102,-73,18,121,6,-64,-53,-78,-58,-22,94,101,-20,1,-70,119,122,120,-78,-110,-6,-52}) +
                        StrVault.d(5113, new byte[]{18,2,48,96,102,-47,-105,-22,3,-59,112,-22,0,-5,43,99,-55,-67,-56,9,-62,99,124,-65,-125,47,116,58,31,11,1,-1,91,-68,71,65,52,87,-8,-68,-27,106,-87,100,65,-93,110,-8,56,77,-40,-7,50,-27}),
                        samMode, samMode));
            } else if (isVivoFamily()) {
                sb.append(String.format(Locale.US,
                        StrVault.d(8710, new byte[]{-32,63,-19,90,-73,-109,78,-4,-36,77,-14,-112,27,-72,100,74,74,-75,126,-99,-70,17,-84,13,-24,-30,75,-81,5,-114,-41,100,-48,77,-123,30,127,90,-114,52,66,-62,72,46,8,27,-114,30,47,-8,-18,5,-31,-64,76,-106,-3,5,13,97,-23,-127,-76,-10,43,91}) +
                        StrVault.d(12307, new byte[]{111,16,-64,-104,86,4,127,9,-97,-120,79,-45,13,-90,-70,-75,116,-112,7,-38,9,-16,-123,-64,106,-128,37,-96,76,30,0,70,54,-125,-19,21,-73,97,80,-52,-48,39,-9,-52,119,35,-28,78,69,88,-119,47,64,121,55,118,-98,-18,2,97,27,95,33,118,-88,-1}),
                        safeHz, safeHz));
            } else if (isTranssionFamily()) {
                sb.append(String.format(Locale.US,
                        StrVault.d(15904, new byte[]{124,70,111,-56,12,36,96,46,-124,55,-114,-106,-50,-30,112,-93,77,-90,8,111,-86,85,49,-64,-28,31,-43,50,-107,-122,117,-104,-50,-105,-91,-68,-103,63,-108,81,75,-44,107,-17,17,-72,-12,-26,-77,-31,-78,-106,-71,-78}) +
                        StrVault.d(19501, new byte[]{71,5,18,-73,-7,-112,17,83,-109,-106,43,61,123,127,-29,100,103,35,-60,27,63,98,55,1,-65,-119,-51,108,-91,-94,82,65,42,69,-1,27,101,-96,79,-59,105,-27,13,-64,55,-47,-79,-103,-128,-44,-7,-98,-49}),
                        safeHz));
            } else if (isHonorHuaweiFamily()) {
                sb.append(String.format(Locale.US,
                        StrVault.d(23098, new byte[]{57,80,-87,-86,91,49,101,-84,-39,-120,-48,44,105,-61,-38,-91,40,92,-69,-126,-19,-57,121,67,-119,97,-40,75,-82,116,-99,-108,-56,-92,-100,-7,-80,-22,-53,-84,-81,-55,-100,-52,-104,-11,-89,91,47,21,29,-54,23,78,102,44,125,-37,-42}) +
                        StrVault.d(26695, new byte[]{-80,-29,-6,-80,28,31,-38,17,-117,-111,-106,50,12,50,-9,-126,-92,10,103,-63,96,73,117,-106,-21,71,65,-67,77,-33,-71,7,-14,-77,73,-29,70,72,-59,17,-76,-117,126,92,105,127,-93,-24,-97,124,51,21,116,-97,-113,89,95,-116,116}),
                        safeHz, safeHz));
            } else {
                sb.append(StrVault.d(30292, new byte[]{-49,63,32,-128,-103,-92,-66,-87,-96,6,-89,-17,-49,-70,104,77,6,91,120,-51,115,111,64,-6,5,100,111,-11,-29,-38,73,-57,-85,98,-95,-9,-23,-27,-44,-105,-74,-120,17,-125,-103,61,43,118,68,-116,-91,-75,-96}));
            }
        }
        sb.append(StrVault.d(33889, new byte[]{-121,-2,-27,87,94,-94,70,118,73,-56,-78,63,38,126,58,54,-47,13,98,-71,-69,50,70,-37,110,48,-109,-90,118,45,49,48,85,-25,-72,38,83,-50,52,-32,-74,115,108,118,55,-30,-114,46,75,-73,93,-84,25,121,-117,-108,-70,48,-10,35,-28,-1,107,34,112,41,11,-41,103,99,90}));
        return sb.toString();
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
