#include "so2_dsp_engine.h"
#include <algorithm>
#include <cmath>
#include <cstdint>

namespace so2_dsp {

struct PhaseLeadState {
    float leadDebtX = 0.0f;
    float leadDebtY = 0.0f;
    float lastSpeed = 0.0f;
};

static inline float smoothstep_hermite(float edge0, float edge1, float x) noexcept {
    if (edge1 <= edge0) return (x >= edge1) ? 1.0f : 0.0f;
    float u = std::clamp((x - edge0) / (edge1 - edge0), 0.0f, 1.0f);
    return u * u * (3.0f - 2.0f * u);
}

// High-speed C++17 native Phase-Lead Sharp Jerk & symmetric horizontal-drift clamp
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
    float mag = std::hypot(rawDx, rawDy);
    if (mag < deadzonePx) {
        outDx = 0.0f;
        outDy = 0.0f;
        return;
    }

    float dx = rawDx;
    float dy = rawDy;
    float ax = std::fabs(dx);
    float ay = std::fabs(dy);
    constexpr float kCone = 0.42f;

    if (axisLockFactor > 0.001f) {
        if (ax > ay && ax >= 1.15f) {
            float ratio = ay / ax;
            if (ratio <= kCone) {
                float rel = smoothstep_hermite(0.18f, kCone, ratio);
                float pull = std::clamp(axisLockFactor * (1.0f - rel * 0.72f), 0.0f, 0.92f);
                dy *= (1.0f - pull);
            }
        } else if (ay > ax && ay >= 1.15f) {
            float ratio = ax / ay;
            if (ratio <= kCone) {
                float rel = smoothstep_hermite(0.18f, kCone, ratio);
                float pull = std::clamp(axisLockFactor * (1.0f - rel * 0.72f), 0.0f, 0.92f);
                dx *= (1.0f - pull);
            }
        }
    }

    float accel = mag - st.lastSpeed;
    st.lastSpeed = mag;

    if (phaseLeadGain > 0.01f) {
        if (accel >= 3.2f && mag >= 4.5f) {
            float norm = std::clamp(accel / 14.0f, 0.25f, 1.0f);
            float strength = std::min(0.90f, phaseLeadGain * norm);
            float lx = dx * strength;
            float ly = dy * strength;
            if (strict1x) {
                constexpr float kMaxDebt = 24.0f;
                float ndx = std::clamp(st.leadDebtX + lx, -kMaxDebt, kMaxDebt);
                float ndy = std::clamp(st.leadDebtY + ly, -kMaxDebt, kMaxDebt);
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
