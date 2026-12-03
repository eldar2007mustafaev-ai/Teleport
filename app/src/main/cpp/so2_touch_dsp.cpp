#include "so2_dsp_engine.h"
#include <cmath>
#include <cstdint>

namespace so2_dsp {

struct PhaseLeadState {
    float leadDebtX = 0.0f;
    float leadDebtY = 0.0f;
    float lastSpeed = 0.0f;
};

// High-speed C++ native Phase-Lead Sharp Jerk & 1.00x distance-conserving snap transform
void compute_phase_lead_snap(
    float rawDx,
    float rawDy,
    float deadzonePx,
    float axisLockFactor,
    float phaseLeadGain,
    bool strict1x,
    PhaseLeadState &st,
    float &outDx,
    float &outDy
) {
    float mag = std::sqrt(rawDx * rawDx + rawDy * rawDy);
    if (mag < deadzonePx) {
        outDx = 0.0f;
        outDy = 0.0f;
        return;
    }

    float dx = rawDx;
    float dy = rawDy;
    float ax = std::fabs(dx);
    float ay = std::fabs(dy);
    constexpr float kCone = 0.38f;

    if (axisLockFactor > 0.001f) {
        if (ax > ay && ax >= 1.15f) {
            float ratio = ay / ax;
            if (ratio <= kCone) {
                float w = 1.0f - (ratio / kCone) * 0.30f;
                dy *= (1.0f - axisLockFactor * w);
            }
        } else if (ay > ax && ay >= 1.15f) {
            float ratio = ax / ay;
            if (ratio <= kCone) {
                float w = 1.0f - (ratio / kCone) * 0.30f;
                dx *= (1.0f - axisLockFactor * w);
            }
        }
    }

    float accel = mag - st.lastSpeed;
    st.lastSpeed = mag;

    if (phaseLeadGain > 0.01f) {
        if (accel >= 3.2f && mag >= 4.5f) {
            float norm = accel / 14.0f;
            if (norm < 0.25f) norm = 0.25f;
            if (norm > 1.0f) norm = 1.0f;
            float strength = phaseLeadGain * norm;
            if (strength > 0.90f) strength = 0.90f;
            float lx = dx * strength;
            float ly = dy * strength;
            if (strict1x) {
                constexpr float kMaxDebt = 24.0f;
                float ndx = st.leadDebtX + lx;
                float ndy = st.leadDebtY + ly;
                if (ndx > kMaxDebt) ndx = kMaxDebt;
                if (ndx < -kMaxDebt) ndx = -kMaxDebt;
                if (ndy > kMaxDebt) ndy = kMaxDebt;
                if (ndy < -kMaxDebt) ndy = -kMaxDebt;
                dx += (ndx - st.leadDebtX);
                dy += (ndy - st.leadDebtY);
                st.leadDebtX = ndx;
                st.leadDebtY = ndy;
            } else {
                dx += lx;
                dy += ly;
            }
        } else if (strict1x && (std::fabs(st.leadDebtX) > 0.05f || std::fabs(st.leadDebtY) > 0.05f)) {
            float px = st.leadDebtX * 0.34f;
            float py = st.leadDebtY * 0.34f;
            dx -= px;
            dy -= py;
            st.leadDebtX -= px;
            st.leadDebtY -= py;
        }
    }

    outDx = dx;
    outDy = dy;
}

} // namespace so2_dsp
