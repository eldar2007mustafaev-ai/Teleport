package com.teleport.so2.p0;

import com.teleport.so2.*;
import com.teleport.so2.p2.*;
import com.teleport.so2.p4.*;

/**
 * Smart Refresh-Rate Library Router:
 * Selects the exact timing/DSP library for 60 Hz, 90 Hz, 120 Hz, or 144/165 Hz displays.
 */
final class HzAdaptiveRouter {

    static final class HzSpec {
        final int tierHz;
        final float frameTimeMs;
        final String libName;
        final String badgeLabel;
        final float dzScale;
        final float phaseBoost;
        final float predictScale;
        final int maxHoldMs;
        final int chunkDivBoost;
        final float adaptiveGainBias;
        final int adaptiveBaseChunk;
        final int recommendedPredict;
        final int adaptiveInertiaBias;
        final String hintRu;
        final String shellCmd;

        HzSpec(
                int tierHz, float frameTimeMs, String libName, String badgeLabel,
                float dzScale, float phaseBoost, float predictScale, int maxHoldMs,
                int chunkDivBoost, float adaptiveGainBias, int adaptiveBaseChunk,
                int recommendedPredict, int adaptiveInertiaBias, String hintRu, String shellCmd
        ) {
            this.tierHz = tierHz;
            this.frameTimeMs = frameTimeMs;
            this.libName = libName;
            this.badgeLabel = badgeLabel;
            this.dzScale = dzScale;
            this.phaseBoost = phaseBoost;
            this.predictScale = predictScale;
            this.maxHoldMs = maxHoldMs;
            this.chunkDivBoost = chunkDivBoost;
            this.adaptiveGainBias = adaptiveGainBias;
            this.adaptiveBaseChunk = adaptiveBaseChunk;
            this.recommendedPredict = recommendedPredict;
            this.adaptiveInertiaBias = adaptiveInertiaBias;
            this.hintRu = hintRu;
            this.shellCmd = shellCmd;
        }
    }

    private HzAdaptiveRouter() {}

    static HzSpec resolve(int detectedHz) {
        if (detectedHz >= 136) {
            return Hz144AdaptiveLib.getSpec(detectedHz);
        } else if (detectedHz >= 108) {
            return Hz120AdaptiveLib.getSpec();
        } else if (detectedHz >= 80) {
            return Hz90AdaptiveLib.getSpec();
        } else {
            return Hz60AdaptiveLib.getSpec();
        }
    }
}
