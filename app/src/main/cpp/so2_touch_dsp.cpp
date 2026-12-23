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

// Strict 1:1 linear sharp-flick DSP with horizontal-line stabilization and hard dead-stop
void compute_phase_lead_snap(
    float rawDx,
    float rawDy,
    float deadzonePx,
    float axisLockFactor,
    float /*phaseLeadGain*/,
    bool /*strict1x*/,
    PhaseLeadState &st,
    float &outDx,
    float &outDy
) {
    float mag = std::hypot(rawDx, rawDy);
    if (mag < deadzonePx || mag <= 0.0001f) {
        st.leadDebtX = 0.0f;
        st.leadDebtY = 0.0f;
        st.lastSpeed = 0.0f;
        outDx = 0.0f;
        outDy = 0.0f;
        return;
    }

    float dx = rawDx;
    float dy = rawDy;
    float ax = std::fabs(dx);
    float ay = std::fabs(dy);
    constexpr float kCone = 0.36f;

    // Suppress parasitic vertical drift on fast horizontal swipes without hurting vertical/diagonal aim
    if (axisLockFactor > 0.001f && ax > ay && ax >= 1.25f) {
        float ratio = ay / ax;
        if (ratio <= kCone) {
            float rel = smoothstep_hermite(0.14f, kCone, ratio);
            float pull = std::clamp(axisLockFactor * (1.0f - rel * 0.78f), 0.0f, 0.90f);
            dy *= (1.0f - pull);
        }
    }

    // Hard dead-stop: zero accumulated debt, zero acceleration distortion, zero overshoot tail
    st.leadDebtX = 0.0f;
    st.leadDebtY = 0.0f;
    st.lastSpeed = mag;
    outDx = dx;
    outDy = dy;
}

} // namespace so2_dsp
