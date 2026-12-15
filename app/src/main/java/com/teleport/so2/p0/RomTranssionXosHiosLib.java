package com.teleport.so2.p0;

import com.teleport.so2.*;
import com.teleport.so2.p2.*;
import com.teleport.so2.p4.*;

import java.util.Locale;

/**
 * Dedicated Transsion Firmware Library:
 * Covers Infinix XOS (10-15), Tecno HiOS (10-15) & itelOS.
 * Eliminates Transsion freezer micro-stutters, optimizes mtk-tpd touch pipeline & stabilizes thermals.
 */
final class RomTranssionXosHiosLib {

    private RomTranssionXosHiosLib() {}

    static RomAdaptiveRouter.RomSpec detect() {
        String m = OemRefreshUnlockLib.getManufacturerLower();
        String osVer = OemDynamicDeviceLib.getSysProp(StrVault.d(13242, new byte[]{107,-1,-56,39,45,75,-12,113,31,-68,80,-75,91,-4,-99,-18,-104,-112}));
        String osType = OemDynamicDeviceLib.getSysProp(StrVault.d(16839, new byte[]{-123,-108,8,-102,95,114,3,-125,-45,-94,-76,58,75,-47,-19,22,-100,-127,42,-62})).toLowerCase(Locale.US);

        String romName;
        String libName;
        if (m.contains(StrVault.d(20436, new byte[]{41,126,-57,55,61,-96,102})) || osType.contains(StrVault.d(24033, new byte[]{-1,93,-93}))) {
            romName = StrVault.d(27630, new byte[]{67,21,-39,-75,-30,119,17,77,13,89,-105}) + (osVer.isEmpty() ? "" : StrVault.m(964522863, new byte[]{17}) + osVer);
            libName = StrVault.d(31227, new byte[]{34,-68,119,126,50,-3,100,53,109});
        } else if (m.contains(StrVault.d(34824, new byte[]{-3,-14,-116,52,49})) || osType.contains(StrVault.d(38421, new byte[]{-86,-78,-11,-5}))) {
            romName = StrVault.d(42018, new byte[]{-108,43,26,-45,68,19,75,111,63,31}) + (osVer.isEmpty() ? "" : StrVault.k(1019460424, 822551648, new byte[]{-126}) + osVer);
            libName = StrVault.d(45615, new byte[]{-15,15,-91,74,98,46,-39,-53,14,-41});
        } else {
            romName = StrVault.d(49212, new byte[]{-28,61,62,124,65,-124,72,98,-46,38,32,-27}) + (osVer.isEmpty() ? "" : StrVault.m(141113806, new byte[]{-100}) + osVer);
            libName = StrVault.d(52809, new byte[]{-85,-69,-92,36,55,80,88,83,106,-71,-109,-22,-112,73,100});
        }

        StringBuilder cmd = new StringBuilder();
        cmd.append(StrVault.d(56406, new byte[]{18,56,-105,45,-64,38,78,76,28,-21,-125,-59,-88,0,-93,16,-58,-50,-36,-20,108,95,108,123,-54,-22,55,55,-63,-49,111,-70,-11,-14,8,82,15,109,-91,59,-88,21,11,89,106,82,125,-84,96,-103,114,-113,56,-43,96,74,-25,80,-21,-29,127,72}));
        cmd.append(StrVault.d(60003, new byte[]{-43,64,18,-35,85,-50,56,-127,71,7,-90,-106,-68,66,0,127,-98,4,109,3,72,-30,48,70,95,-91,-9,-2,87,122,-18,-126,-75,-115,-119,-14,43,-82,-39,109,-10,-116,-121,-39,65,106,-27,-70,120,115,41,49,-14,-75,66,93}));
        cmd.append(StrVault.d(5600, new byte[]{-31,124,106,-1,13,86,9,-54,123,126,-77,110,-48,116,-55,95,72,-4,61,95,-55,79,37,4,-71,-93,-21,-55,-98,45,62,-65,-122,-51,-27,52,-97,31,-85,35,75,-123,-88,30,7,57,53,24,-116,104,27,53,61,49,-6,79,20,-43,-16,32,-32,107}));
        cmd.append(StrVault.d(9197, new byte[]{98,-9,-25,47,96,70,32,31,73,-96,-74,-35,124,-14,-78,-32,40,-54,-52,-128,-67,117,47,-30,84,48,111,-35,98,30,5,-19,-87,-110,-76,-113,55,-54,-4,-109,55,61,-21,78,-120,-1,-10,115,-45,-70,-74}));
        cmd.append(StrVault.d(12794, new byte[]{-21,1,-84,94,-65,-46,89,3,20,86,34,-101,-3,-47,-74,91,-90,-19,3,-122,-92,84,-25,-41,-32,99,-86,15,3,-44,90,23,-119,68,8,-108,28,-40,-64,28,12,117,-127,-60,-114,-45,-98,125}));
        cmd.append(StrVault.d(23585, new byte[]{-33,-94,17,-1,-117,-28,15,62,-17,-107,43,13,-77,4,109,83,-22,96,101,115,114,-128,-42,-45,85,36,73,4,20,-66,-111,-17,70,102,82,117,8,-62,-33,-121,89,-76,28,-63,-88,73,84,80,33,-68,-97,-100,-47,68,11,26,-24,-32,38,-95,-111,41,44,14}));

        return new RomAdaptiveRouter.RomSpec(
                libName,
                romName,
                24,
                0.78f,
                1.12f,
                1,
                -1,
                romName + StrVault.d(27182, new byte[]{108,-117,43,-92,-48,-9,54,80,68,-51,3,-92,-104,32,18,-6,46,114,54,123,51,70,-100,72,74,-17,30,-14,-28,-101,-126,-60,-15,74,-70,-48,5,-104,-128,-23,-34,18,-58,80,-107,-125,-128,-87,-114,79,-68,43,38,-7,-62,-53,-66,-114,116,-11,-74,57,-56,-101,-61,-104,-94,-6,-34,126,30,-23,14,24,-4,-38,70,25,5,41,-88,116,-118,-50,120,54,50,15,-71,-14,29,-46,-31,-33,-2,16,44}),
                cmd.toString()
        );
    }
}
