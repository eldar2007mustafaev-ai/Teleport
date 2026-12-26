package com.teleport.so2.p0;

import com.teleport.so2.*;
import com.teleport.so2.p2.*;
import com.teleport.so2.p4.*;

import java.util.Locale;

/**
 * Dedicated Oplus Firmware Library:
 * Covers Realme UI (2-6 / T-Edition / S-Edition), OPPO ColorOS (11-15) & OnePlus OxygenOS (11-15).
 * Unlocks 90/120Hz clamps, forces 240Hz touch sampling & disables Oplus touch smoothing buffers.
 */
final class RomOplusColorOxygenLib {

    private RomOplusColorOxygenLib() {}

    static RomAdaptiveRouter.RomSpec detect() {
        String m = OemRefreshUnlockLib.getManufacturerLower();
        String colorVer = OemDynamicDeviceLib.getSysProp(StrVault.d(6944, new byte[]{22,49,-68,107,-97,112,-82,-86,-77,52,115,-107,-128,37,7,-53,88,33,116,8,90,-31,-115,44,-27}));
        if (colorVer.isEmpty()) colorVer = OemDynamicDeviceLib.getSysProp(StrVault.d(10541, new byte[]{109,-110,65,-28,-50,-66,-33,87,-12,53,126,-26,-83,112,-124,100,4,68,-18,42,75,-38,-59,-25}));
        String oxygenVer = OemDynamicDeviceLib.getSysProp(StrVault.d(14138, new byte[]{-119,39,106,88,-21,63,-14,21,44,117,62,8,-100,-32,-93,48,4}));

        String romName;
        String libName;
        if (m.contains(StrVault.d(17735, new byte[]{1,89,18,-81,104,27,-83})) || !oxygenVer.isEmpty()) {
            romName = StrVault.d(21332, new byte[]{-98,-23,114,74,32,-65,35,16}) + (oxygenVer.isEmpty() ? "" : StrVault.m(1258287755, new byte[]{-43}) + oxygenVer);
            libName = StrVault.d(24929, new byte[]{-76,117,56,-51,41,67,-105,-33,-27,22,-57,99,88,126});
        } else if (m.contains(StrVault.d(28526, new byte[]{94,85,47,112,-1,27}))) {
            romName = StrVault.d(32123, new byte[]{-95,-54,-22,83,49,-84,-47,93,52}) + (colorVer.isEmpty() ? "" : StrVault.m(1037158655, new byte[]{-25}) + colorVer);
            libName = StrVault.d(35720, new byte[]{64,63,100,-32,-18,-49,106,73,-3,-74,61,37,16,118});
        } else {
            romName = StrVault.d(39317, new byte[]{27,28,60,-126,112,-50,-111}) + (colorVer.isEmpty() ? "" : StrVault.k(191877045, 1062503748, new byte[]{-74}) + colorVer);
            libName = StrVault.d(42914, new byte[]{-9,-100,50,-17,-17,75,118,-68,57,38,50,-83,-18});
        }

        boolean isBudgetT = OemDynamicDeviceLib.isRealmeNote50OrUnisoc();
        StringBuilder cmd = new StringBuilder();
        cmd.append(StrVault.d(46511, new byte[]{-51,-99,-3,-82,-56,-126,-104,23,-83,-43,-14,127,4,-14,120,69,117,126,89,73,-23,-90,30,-100,35,45,29,-115,-1,-62,-5,56,66,109,38,-32,82,89,-128,-31,-50,10,-91,-102,61,67,-20,22,15,-57,-108,-78,11,62,-72,-71,113,0,11,-39,117,-20,-66,104,-112,-4,67,118,-15,99,75,-73,-13}));
        cmd.append(StrVault.d(50108, new byte[]{-118,-66,-43,18,62,58,120,99,114,103,-13,34,-105,58,79,50,-1,63,-75,-43,124,-58,-90,-11,56,-126,80,-104,54,-74,28,68,6,28,43,-55,-36,86,-18,-119,-31,17,27,57,-59,-13,95,-57,80,-40,-51,-93,10,-50,-92,-114,1,90,7,57,82,22,122}));
        cmd.append(StrVault.d(53705, new byte[]{96,65,-94,-92,45,-114,-5,123,-33,-105,-53,105,123,51,57,-35,55,-83,17,94,17,-29,23,34,55,101,86,-111,-85,34,5,114,-35,27,-64,-35,-14,-12,-60,24,73,24,55,93,56,107,71,23,-20,-27,112,-46,-80,-34,117,38,109,19}));
        cmd.append(StrVault.d(57302, new byte[]{81,43,57,-59,-126,-86,-13,81,26,63,0,77,-39,-9,47,28,85,-50,14,71,51,30,92,7,38,-122,13,-124,-88,4,5,-53,108,51,-5,-100,124,-101,-32,75,-61,-43,10,15,16,-99,-11,-116,-57,-22,-24,-79,-28,81,-15,-101,91}));
        cmd.append(StrVault.d(60899, new byte[]{-61,100,60,-34,-18,-115,-62,84,-42,-18,93,22,111,-77,29,74,-7,80,87,-109,75,6,-17,-98,14,-79,25,-115,81,-45,-5,119,67,-79,-100,34,58,-22,11,-80,112,61,89,78,-117,14,30,57,-21,-121,82,-127,-64,44,89,-30}));
        // v364: refresh-rate clamp removed to preserve native max Hz));
            cmd.append(StrVault.d(13690, new byte[]{-119,57,103,110,-126,-121,-84,113,-114,-97,67,-96,-74,-108,-16,118,15,-25,-50,-127,118,-49,48,110,-15,-10,-39,-65,99,50,-93,33,-78,7,-22,-122,31,-28,45,-128,-110,45,-114,-110,121,-62,41,29,75,83,117,-15,-31,95,-108,-89,59,119,125,2,-97,-71,-60,75,-84,75,54,-27,-35,22,119}));
        }

        return new RomAdaptiveRouter.RomSpec(
                libName,
                romName,
                isBudgetT ? 32 : 18,
                isBudgetT ? 0.72f : 0.84f,
                isBudgetT ? 1.18f : 1.06f,
                1,
                isBudgetT ? -1 : 0,
                isBudgetT ? StrVault.d(20884, new byte[]{-118,-19,-5,-21,-111,104,-37,68,45,-39,124,90,-52,68,-1,-61,69,-17,68,-17,-72,65,-47,-7,-76,4,113,-87,-84,67,-105,35,-100,-38,64,79,-90,-55,19,-60,61,-81,-128,80,92,-70,-74,-9,-123,45,30,-13,92,-54,-90,100,-86,-107,-86,118,73,12,-20,6,-115,25,-20,-51,-71,-108,16,-32,42,-82,92,-114,-14,60,-47,81,-78,106,56,104,-114,-98,-39,-120,89,-34,-60,-57,8,87,98,-106,-38,116,-5})
                          : (romName + StrVault.d(24481, new byte[]{52,122,118,87,-67,42,34,-113,71,-108,-11,-78,105,107,105,72,40,21,119,15,89,10,114,108,61,-50,6,-88,-32,127,-63,38,-107,-69,102,59,-64,-102,-31,-57,69,-15,116,-67,55,-6,-37,-119,-97,12,-5,114,51,55,-46,70,15,54,-122,-115,121,60,48,14,85,114,15,-58,-57,-90,-72,23,-89,-109,-16,-107,4,39,92,83,-118,-104,-33,13,-118,-126,20,104,69,-13,46})),
                cmd.toString()
        );
    }
}
