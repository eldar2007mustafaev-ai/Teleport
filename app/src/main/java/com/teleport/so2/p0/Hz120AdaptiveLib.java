package com.teleport.so2.p0;

import com.teleport.so2.*;
import com.teleport.so2.p2.*;
import com.teleport.so2.p4.*;

/**
 * Dedicated 120 Hz Display & Touch Adaptation Library (8.33 ms frame cadence):
 * Tailored for 120 Hz flagship & mid-range AMOLED/LCD phones (POCO X3/X6/F5/F6,
 * Galaxy S22-S25 Ultra, OnePlus 11-13, Realme GT, iQOO, Pixel 7-9 Pro) with 240-480 Hz touch.
 */
final class Hz120AdaptiveLib {

    private Hz120AdaptiveLib() {}

    static HzAdaptiveRouter.HzSpec getSpec() {
        return new HzAdaptiveRouter.HzSpec(
                120,
                8.33f,
                StrVault.d(27130, new byte[]{56,110,77,8,33,-8,85,46,-84,51,-111,-46,33,-98,-41,111}),
                StrVault.d(30727, new byte[]{-23,57,23,32,2,-92,35,32,73,29,80,108,25,-37,37,-62,17,12,114,-40,101,127,81,-38,-74,-125,13,-51,-96}),
                0.78f,  // dzScale
                1.08f,  // phaseBoost
                1.08f,  // predictScale
                1,      // maxHoldMs
                6,      // chunkDivBoost
                1.00f,  // adaptiveGainBias
                8,      // adaptiveBaseChunk (6..11)
                2,      // recommendedPredict
                10,     // adaptiveInertiaBias
                StrVault.d(34324, new byte[]{-94,-66,-16,104,111,46,73,-64,78,45,60,-65,-109,14,-68,65,-74,127,-116,-127,24,13,-53,119,-38,117,-101,115,38,103,-8,11,57,-123,-1,98,116,-84,-128,-1,115,-4,26,-18,-2,93,-85,38,60,49,-112,-32,78,-114,-92,-3,-19,-33,20,-40,-109,-99,23,-24,-117,127,22,117,75,-42,-59,-79,69,49,52,92,-56,-109,50,49,14,102,-30,118,124,27,117,-109,-83,98,-109,77,10,-61,-33,-23,-10,122,19,94,75,-79,-85,101,-120,-35,-50,59,-95,127,-38,36,83,-81,-4,35,120,-58,-28,110,-114,117,-73,0,90,-28,57,-57,-53,66,78,-93,-101,-108,-34,-69,-72,-74,42,-54,-25,99,-125,-3,21,10,23,-40,5,-118,39,-35,37,51,59,-43,68,-39,64}),
                ""
        );
    }
}
