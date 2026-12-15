package com.teleport.so2.p0;

import com.teleport.so2.*;
import com.teleport.so2.p2.*;
import com.teleport.so2.p4.*;

/**
 * Dedicated 60 Hz Display & Touch Adaptation Library (16.67 ms frame cadence):
 * Compensates longer 60 Hz scanout/render stack latency with tighter chunks (4-8 px),
 * stronger 1-to-3 frame lookahead compensation, and zero resampling/batching lag.
 */
final class Hz60AdaptiveLib {

    private Hz60AdaptiveLib() {}

    static HzAdaptiveRouter.HzSpec getSpec() {
        return new HzAdaptiveRouter.HzSpec(
                60,
                16.67f,
                StrVault.d(23085, new byte[]{-122,108,6,-111,23,-112,5,34,41,9,34,30,-75,75,-66}),
                StrVault.d(26682, new byte[]{94,127,-97,-96,-17,-48,-94,117,53,54,29,-94,98,-56,83,-69,91,20,-119,-71,-29,58,114,22,92,61,-97,113,2}),
                0.88f,  // dzScale
                1.14f,  // phaseBoost (snappier breakaway for 60Hz)
                1.18f,  // predictScale (erases 16.7ms frame delay)
                1,      // maxHoldMs
                4,      // chunkDivBoost
                0.96f,  // adaptiveGainBias
                5,      // adaptiveBaseChunk (4..8)
                2,      // recommendedPredict (2-3 frames)
                14,     // adaptiveInertiaBias
                StrVault.d(30279, new byte[]{75,52,48,-82,72,110,57,96,-44,-118,73,-114,-77,-49,-48,127,-50,52,-96,-77,7,102,-30,-44,-26,119,-105,75,-68,24,69,33,61,-70,-33,-110,-104,-59,2,2,39,108,-39,-33,-26,-123,-63,-96,39,-6,49,2,101,124,-55,-61,89,48,-122,82,111,102,-22,-94,-108,-105,-117,-49,77,63,-13,118,105,20,45,80,-9,16,-112,53,82,123,-93,-23,-40,39,-84,-100,-64,123,-53,-74,-121,-25,45,-29,-46,-7,-81,-36,-30,-16,55,-25,90,-16,9,30,64,123,48,19,-104,-57,-109,127,-4,-93,-8,42,43,49,111,107,-58,51,-17,58,116,-128,-118,57,75,91,-68,80,96,5,-5,70,-74,106,57,38,-95,-7,123,-34,-13,86,6,16,-30,62,25,-19,-53,-100,66,-32,-95,1}),
                StrVault.d(33876, new byte[]{-15,-111,-82,-58,-125,-10,36,87,102,112,-75,37,97,76,-98,-125,9,78,-82,-29,31,-107,33,125,-123,63,20,2,-47,-92,-44,0,45,115,57,-19,-53,-37,-98,-71,-20,-60,92,-29,112,82,-86,-97,113,5,-35,-83,-58,61,109,-102}) +
                StrVault.d(37473, new byte[]{-14,-38,78,-75,121,109,114,-38,66,-66,-16,-62,96,-14,-71,-69,30,-16,95,52,10,72,-121,-4,57,118,43,21,-66,109,-91,-64,1,76,35,-49,114,-114,-54,126,7,-35,-71,88,-50,-77,-1,-92,72,-17,120,-56,-8,-116,-44}) 
        );
    }
}
