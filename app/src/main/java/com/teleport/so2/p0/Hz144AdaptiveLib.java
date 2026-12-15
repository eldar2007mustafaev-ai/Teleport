package com.teleport.so2.p0;

import com.teleport.so2.*;
import com.teleport.so2.p2.*;
import com.teleport.so2.p4.*;

/**
 * Dedicated 144 Hz / 165 Hz Esports Adaptation Library (6.94 ms / 6.06 ms cadence):
 * Tailored for ultra-high-Hz devices (Xiaomi 13T/14T Pro, ASUS ROG Phone 5-9,
 * RedMagic 7-10 Pro, Motorola Edge 40/50 Pro, Lenovo Legion Y700, Infinix GT 20 Pro).
 */
final class Hz144AdaptiveLib {

    private Hz144AdaptiveLib() {}

    static HzAdaptiveRouter.HzSpec getSpec(int rawHz) {
        int tier = (rawHz >= 220) ? 240 : ((rawHz >= 175) ? 185 : ((rawHz >= 155) ? 165 : 144));
        float ft = (tier == 240) ? 4.17f : ((tier == 185) ? 5.41f : ((tier == 165) ? 6.06f : 6.94f));
        String label = (tier == 165) ? StrVault.d(45115, new byte[]{32,-18,42,-24,-90,109,36,48,-97,118,-34,-80,-5,80,-29,24,65,78,-79,69,96,-77,-119,-120,-53,101,36,6,-115}) : StrVault.d(48712, new byte[]{-79,-9,-35,-120,85,-63,-114,-99,82,77,-4,34,-34,-22,-94,-14,-76,-103,-56,-9,-92,88,-108,-82,39,122,-8,-123,-35});
        return new HzAdaptiveRouter.HzSpec(
                tier,
                ft,
                StrVault.d(52309, new byte[]{71,102,-10,6,-84,-117,-66,-14,-51,-85,-108,49,-41,-63,-50,119}),
                label,
                0.72f,  // dzScale (ultra-tight deadzone for 144Hz+)
                1.10f,  // phaseBoost
                1.05f,  // predictScale (clean 144Hz lookahead with zero overshoot)
                1,      // maxHoldMs
                7,      // chunkDivBoost
                1.00f,  // adaptiveGainBias
                9,      // adaptiveBaseChunk (6..12)
                2,      // recommendedPredict (1-3 frames)
                8,      // adaptiveInertiaBias
                tier + StrVault.d(55906, new byte[]{-101,-54,-69,66,-16,87,-106,70,80,28,-62,-37,90,-86,75,124,36,-68,118,-102,-70,-68,109,59,-101,-78,-100,-54}) + String.format(java.util.Locale.US, StrVault.d(59503, new byte[]{45,-121,-80,117}), ft) + StrVault.d(5100, new byte[]{64,54,82,96,-36,5,-66,-125,54,-121,-62,23,106,-82,-33,13,105,-113,78,4,27,32,-43,-101,-127,-7,-112,-19,24,-18,9,-25,123,67,-80,-112,-47,63,122,44,43,85,78,-31,-56,-8,-94,103,-94,65,93,-75,-33,-49,-40,24,-33,-68,34,76,64,-114,-4,-31,-35,112,53,-45,1,88,-64,49,47,-52,88,118,57,-93,-47,42,-99,-104,-91,70,-115,19,-78,-116,-27,-125,-11,-24,-124,-80,12,-44,-38,49,100}),
                StrVault.d(8697, new byte[]{-48,-24,46,126,-100,71,13,-112,-59,115,-122,96,126,-111,-11,-39,-53,19,-122,87,-6,109,85,-72,19,20,59,105,1,-87,-20,24,-79,-107,115,-49,42,-63}) + tier + StrVault.d(12294, new byte[]{-97,92,59,94,-14,100,-37,-60,-52,36,127,-97,-91,-87,-100,39}) +
                StrVault.d(15891, new byte[]{97,-30,-118,-38,64,-114,113,-85,61,98,-111,-43,-113,68,-119,107,124,126,-60,20,-92,80,-4,-117,36,-101,33,-46,-71,-116,-69,-73,17,-46,-116,81,-63,-24}) + tier + StrVault.d(19488, new byte[]{-83,15,67,-83,-57,-27,83,-80,-80,56,33,4,-109,47}) 
        );
    }
}
