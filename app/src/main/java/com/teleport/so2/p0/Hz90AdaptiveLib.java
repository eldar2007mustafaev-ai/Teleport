package com.teleport.so2.p0;

import com.teleport.so2.*;
import com.teleport.so2.p2.*;
import com.teleport.so2.p4.*;

/**
 * Dedicated 90 Hz Display & Touch Adaptation Library (11.11 ms frame cadence):
 * Tailored for 90 Hz IPS/AMOLED devices (Realme Note 50, Redmi Note 11/12/13 90Hz,
 * Infinix Hot/Note, Tecno Spark/Pova, Galaxy A15/A24/A25) with 180-240 Hz touch panels.
 */
final class Hz90AdaptiveLib {

    private Hz90AdaptiveLib() {}

    static HzAdaptiveRouter.HzSpec getSpec() {
        return new HzAdaptiveRouter.HzSpec(
                90,
                11.11f,
                StrVault.d(41070, new byte[]{-91,-83,-36,61,-34,-127,-125,118,-117,-120,56,122,120,111,19}),
                StrVault.d(44667, new byte[]{55,-76,-100,110,108,-105,56,75,-14,-96,-119,-101,117,-29,-8,-77,-10,-26,-24,123,113,39,30,-106,-88,85,117,68,-71}),
                0.82f,  // dzScale
                1.12f,  // phaseBoost
                1.14f,  // predictScale
                1,      // maxHoldMs
                5,      // chunkDivBoost
                0.98f,  // adaptiveGainBias
                6,      // adaptiveBaseChunk (5..9)
                2,      // recommendedPredict
                12,     // adaptiveInertiaBias
                StrVault.d(48264, new byte[]{-66,35,80,39,-17,76,-33,97,52,-17,107,-24,55,47,74,-95,-28,-60,36,113,-98,113,-5,-3,-102,86,102,15,-76,62,10,-13,4,-90,-45,-1,-36,102,-48,32,57,84,-44,120,-3,108,44,-14,-1,106,37,-71,-45,-90,94,-45,78,58,66,-76,54,82,-115,-19,99,90,47,116,105,-114,99,103,-25,-51,-109,-36,20,56,-62,-73,39,-91,-33,111,1,102,118,118,4,22,89,-18,39,-28,-99,6,-85,-119,-107,33,46,108,19,95,37,-54,56,97,119,124,-10,-42,75,116,96,117,-109,124,15,-84,25,20,-7,102,-24,-30,117,-35,47,-128,-68,14,-128,109,26,-52,24,-33,-72,-123,118,25,121,70,30,43,-107,-24,-16,-128,-107}),
                ""
        );
    }
}
