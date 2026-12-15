package com.teleport.so2.p0;

import com.teleport.so2.*;
import com.teleport.so2.p2.*;
import com.teleport.so2.p4.*;

import android.os.Build;
import java.util.Locale;

/**
 * Dedicated Multi-ROM Library for Vivo/iQOO (OriginOS/FuntouchOS), Honor/Huawei (MagicOS/EMUI/HarmonyOS),
 * Gaming ROMs (ASUS ROG UI, Nubia RedMagic OS, Lenovo ZUI), Motorola HelloUI/MyUX, Nothing OS &
 * Pixel / LineageOS / crDroid / EvolutionX / AOSP.
 */
final class RomVivoHonorGamingAospLib {

    private RomVivoHonorGamingAospLib() {}

    static RomAdaptiveRouter.RomSpec detect() {
        String m = OemRefreshUnlockLib.getManufacturerLower();
        String disp = Build.DISPLAY == null ? "" : Build.DISPLAY.toLowerCase(Locale.US);
        String finger = Build.FINGERPRINT == null ? "" : Build.FINGERPRINT.toLowerCase(Locale.US);

        // 1. Vivo / iQOO (OriginOS / FuntouchOS)
        if (OemRefreshUnlockLib.isVivoFamily()) {
            String vOs = OemDynamicDeviceLib.getSysProp(StrVault.d(30779, new byte[]{-37,-13,-31,66,123,-76,126,32,-48,-37,124,-120,-86,47,-91,-39,35,-34,-111,27,24,-57,106,93,-47,56,-4}));
            boolean isOrigin = vOs.toLowerCase(Locale.US).contains(StrVault.d(34376, new byte[]{-85,5,-108,95,-120,48}));
            String name = isOrigin ? StrVault.d(37973, new byte[]{-64,-26,86,5,-35,68,-59,-84}) : StrVault.d(41570, new byte[]{73,115,-110,67,-27,102,-11,48,79,111});
            return new RomAdaptiveRouter.RomSpec(
                    StrVault.d(45167, new byte[]{-22,-46,124,-67,14,-49,-104,16,21,41,-64,-72,23,71}), name, 17, 0.82f, 1.06f, 1, 0,
                    name + StrVault.d(48764, new byte[]{49,3,-123,104,1,-83,-19,89,55,-82,62,-90,-75,68,-101,-29,52,-14,5,97,17,57,90,-78,73,-113,17,106,13,75,-47,-56,-85,109,93,27,1,-61,-93,-88,17,123,-99,-73,-83,-68,119,32,49,43,84,-68,99,-110,-118,-29,-68,62,8,119,-8,0,80,46,51,29,-80,-16,-107,-109,-15,32,-103,83,-14,-76,118,-116,72,-88,-21,-125,7,126,-103,-105,95,102,39,72,112,-63,-121,-122,51,-118,10,25,19}),
                    StrVault.d(52361, new byte[]{-50,29,-50,46,23,115,0,-111,65,-36,-57,94,-107,-61,-30,92,105,-92,61,-109,-98,68,91,-7,-90,-89,43,92,-63,63,-75,66,93,74,-106,79,-55,-40,79,42,61,122,35,14,-22,12,-95,-6,122,-109,-76,96,-80,102,-18,-124,-97,-39,-25,-17,38,-42}) +
                    StrVault.d(55958, new byte[]{-33,-48,45,56,-36,93,27,-90,-33,126,36,83,91,72,-113,-98,-113,-78,114,-70,-87,-29,20,104,-36,-38,17,-111,-82,43,-104,-27,18,35,-114,-66,-106,-61,-106,-119,-63,-70,-63,-10,78,-96,117,89,41,-21,-121,5,-89}) +
                    StrVault.d(59555, new byte[]{-48,-1,83,-69,68,114,-9,67,-36,111,1,-93,-19,-42,-67,25,-93,-117,91,81,41,-34,87,12,80,-102,-115,-112,-90,-90,-21,-72,85,-24,32,116,-72,-115,-74,-97,123,-12,64,-5,-67,-35,-98,16,45,110,118,20,110,-103,17,-13})
            );
        }

        // 2. Honor / Huawei (MagicOS / EMUI / HarmonyOS)
        if (OemRefreshUnlockLib.isHonorHuaweiFamily()) {
            String magic = OemDynamicDeviceLib.getSysProp(StrVault.d(5152, new byte[]{35,-26,-101,-28,18,-15,21,-109,-88,107,68,102,115,-62,-24,-24,21,-128,74,58,-67,-78}));
            String emui = OemDynamicDeviceLib.getSysProp(StrVault.d(8749, new byte[]{-64,-19,86,-113,-93,-111,124,-58,-89,70,-7,-119,90,-109,103,67,-41,-119,106,-80,-110}));
            String name = !magic.isEmpty() ? (StrVault.d(12346, new byte[]{-11,-70,-120,-123,-57,-22,-85,109}) + magic) : (!emui.isEmpty() ? emui : StrVault.d(15943, new byte[]{-72,73,-73,-109,80,-12,-72,120,38,67,-120,-7,111,-6}));
            return new RomAdaptiveRouter.RomSpec(
                    StrVault.d(19540, new byte[]{20,-17,-69,-69,-77,115,-26,-97,79,121,13,-84,101,122,93}), name, 19, 0.84f, 1.08f, 1, 0,
                    name + StrVault.d(23137, new byte[]{63,-13,106,3,-76,-88,-72,55,90,126,121,-46,-120,41,68,-25,-38,-103,27,-84,-109,95,-43,13,-89,47,57,122,-49,10,126,-72,4,-100,11,-26,63,-30,34,92,106,-6,102,-54,127,119,12,38,-66,-96,-65,25,20,111,-114,-32,68,-104,-90,5,-25,76,-7,40,122,-125,-61,57,-127,56,58,-86,126,33,50,55,20,12,-95,-27,-52,-67,-93,48,-28,-110,-33,-28,19,-63,16,118,-23,-123,97,-107,45,65,52,-49,29}),
                    StrVault.d(26734, new byte[]{94,98,-51,-127,-34,-97,-103,77,-33,69,-53,103,-20,41,-32,-58,-18,-21,-59,57,-118,-99,-122,-17,-61,107,-50,-94,63,-77,-127,60,100,-47,-18,-111,-79,-74,90,-13,-9,-9,-61,-100,117,89,-7,-36,4,120,-44,112,85,63,39,-77,78,-38,-73,-21}) +
                    StrVault.d(30331, new byte[]{-39,-27,-8,42,98,72,13,64,36,40,-66,-73,-80,-111,-122,41,112,-73,1,54,-43,34,-117,99,-74,33,-88,118,110,-9,86,-14,-67,-114,84,-110,82,35,40,115,111,-29,-40,107,52,-88,-33,123,118,22,89,-97,22,-23,-23,-12})
            );
        }

        // 3. ASUS ROG Phone / Nubia RedMagic / Lenovo Legion
        if (m.contains(StrVault.d(33928, new byte[]{-34,64,-39,116})) || m.contains(StrVault.d(37525, new byte[]{-51,-95,-5,-95,76})) || m.contains(StrVault.d(41122, new byte[]{64,3,-14,76,-120,-63,49,-32})) || m.contains(StrVault.d(44719, new byte[]{55,121,39})) || m.contains(StrVault.d(48316, new byte[]{126,119,-50,-24,-14,-64}))) {
            String name = m.contains(StrVault.d(51913, new byte[]{-13,26,66,-12})) ? StrVault.d(55510, new byte[]{-15,38,7,-38,-103,94,71,4,-89,8,117,-48,-37,-62})
                    : (m.contains(StrVault.d(59107, new byte[]{-97,-41,-89,50,108,-13})) ? StrVault.d(4704, new byte[]{-100,-91,-78,-101,-83,-60,-5,80,64,12}) : StrVault.d(8301, new byte[]{-91,-29,-127,114,-82,-81,-128,-65,22,-101,34}));
            return new RomAdaptiveRouter.RomSpec(
                    StrVault.d(11898, new byte[]{-15,104,127,44,-75,-51,91,-119,4,121,-14,41,54,96}), name, 12, 0.76f, 1.02f, 1, 1,
                    name + StrVault.d(15495, new byte[]{-41,76,-63,92,39,-45,124,-47,-90,-118,42,-104,55,-111,46,-72,-77,8,-109,33,112,56,-36,-55,101,67,-41,-39,-72,-14,-33,-89,-98,-1,-35,8,125,-15,23,68,107,-108,-95,76,107,-118,65,-70,115,-46,77,108,-25,11,33,32,-58,-69,76,-17,-4,54,-90,81,85,94,77,8,-102,39,-108,-61,-30,-76,-106,9,87,-15,8,-26,119,102,118,50,7,3,67,-51,69,-69,-44,-61,106,-125,-27,-12,-123,-28,-21,58,-69,12,-90,-56,81,32,-27,-84,60,39,-10,100,-14,-3,-5,-80,125,77,117,40,-74,-106,88,76,-7,-70,-76,-51,60,-114,58,118,-21}),
                    StrVault.d(19092, new byte[]{18,-34,109,-80,72,-102,73,117,-67,-88,-22,87,-64,84,105,-123,-37,82,42,-115,-105,85,-40,-56,-41,-64,110,-96,-55,-79,-64,110,30,-38,33,61,29,-18,-120,-93,102,-15,-125,-63,-29,54,-127,-119,12,-123,11,-73,117,-63,-18,-44}) 
            );
        }

        // 4. Motorola / Nothing / Sony / Google Pixel / Custom AOSP (LineageOS, crDroid, EvolutionX, PixelOS)
        String aospName;
        if (m.contains(StrVault.d(22689, new byte[]{48,4,8,1,-74,-108,3,118})) || m.contains(StrVault.d(26286, new byte[]{17,-23,-76,84}))) aospName = StrVault.d(29883, new byte[]{-65,-91,-15,-49,52,-1,5,89,-50,13,-36,-36,-3,-126});
        else if (m.contains(StrVault.d(33480, new byte[]{-79,-87,-77,1,-11,-9,-33}))) aospName = StrVault.d(37077, new byte[]{-102,55,-106,-42,15,20,-61,86,-52,-108});
        else if (m.contains(StrVault.d(40674, new byte[]{70,-30,-50,-113,69,-117}))) aospName = StrVault.d(44271, new byte[]{9,-88,-28,-78,-11,-35,-62,-9});
        else if (disp.contains(StrVault.d(47868, new byte[]{101,51,-87,-88,-127,113,-8})) || finger.contains(StrVault.d(51465, new byte[]{79,-84,18,72,-38,-87,-81}))) aospName = StrVault.d(55062, new byte[]{-61,1,-39,89,38,24,-77,53,-95});
        else if (disp.contains(StrVault.d(58659, new byte[]{-37,-24,-70,-120,-11,-120,15})) || finger.contains(StrVault.d(4256, new byte[]{20,26,-50,-16,-79,90,66}))) aospName = StrVault.d(7853, new byte[]{-24,4,-101,-29,11,113,-58,21,-42,54,0,126});
        else if (disp.contains(StrVault.d(11450, new byte[]{-85,-99,30,45,-78,124,-20,38,-60})) || finger.contains(StrVault.d(15047, new byte[]{63,94,-24,-59,-11,-80,-57,-112,97}))) aospName = StrVault.d(18644, new byte[]{-56,-35,-121,103,101,64,-8,-86,18,-49});
        else if (disp.contains(StrVault.d(22241, new byte[]{-78,-114,101,-111,-43,43,-65})) || disp.contains(StrVault.d(25838, new byte[]{-25,-1,24,-31,87,28,-33,-58}))) aospName = StrVault.d(29435, new byte[]{124,77,64,-107,63,110,101,-46,105,-90,14});
        else aospName = StrVault.d(33032, new byte[]{-29,20,-62,109,96,28,27,-67}) + Build.VERSION.RELEASE + StrVault.d(36629, new byte[]{-43,37,-84,16,-21});

        return new RomAdaptiveRouter.RomSpec(
                StrVault.d(40226, new byte[]{-81,34,73,35,63,109,58,-29,-52,1}), aospName, 16, 0.84f, 1.04f, 1, 0,
                aospName + StrVault.d(43823, new byte[]{104,-107,-72,102,-90,-78,-114,-73,95,24,2,-51,44,107,17,-4,52,-19,73,124,-38,-40,-61,-64,-80,-126,22,-48,22,98,100,-4,-12,-111,118,-64,19,-80,-91,79,-110,7,-84,-76,93,-67,-68,-66,-58,-125,-77,59,-40,-95,-19,124,-90,114,-28,40,-45,32,-54,-14,14,9,47,-122,20,-95,84,-110,-83,-22,-7,87,56,19,-49,-95,93,-35,70,-93,-55,-113,-93}),
                StrVault.d(47420, new byte[]{-30,-113,-122,71,-18,-80,-45,97,105,101,-49,79,119,-41,-106,-95,120,82,49,-106,-78,-35,-120,75,61,72,-116,71,-96,-54,79,17,127,24,60,-108,95,12,22,-80,-82,32,-70,117,-58,-3,-22,25,50,81,-66,-26,-127,-123,-22,105}) 
        );
    }
}
