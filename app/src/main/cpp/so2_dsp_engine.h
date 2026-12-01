#pragma once

#include <atomic>
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <string>
#include <time.h>

namespace so2_dsp {

struct OneEuroState {
    float prevVal = 0.0f;
    float prevDeriv = 0.0f;
    bool initialized = false;
};

static inline float alpha_from_cutoff(float cutoffHz, float dtSec) {
    constexpr float kTwoPi = 6.28318530718f;
    float tau = 1.0f / (kTwoPi * (cutoffHz > 0.01f ? cutoffHz : 0.01f));
    return 1.0f / (1.0f + tau / (dtSec > 0.0005f ? dtSec : 0.0005f));
}

static inline float filter_one_euro(OneEuroState &st, float x, float dtSec, float minCutoff, float beta) {
    if (!st.initialized) {
        st.prevVal = x;
        st.prevDeriv = 0.0f;
        st.initialized = true;
        return x;
    }
    float dt = dtSec > 0.0005f ? dtSec : 0.0005f;
    float dx = (x - st.prevVal) / dt;
    float aD = alpha_from_cutoff(1.0f, dt);
    float edx = aD * dx + (1.0f - aD) * st.prevDeriv;
    st.prevDeriv = edx;

    float cutoff = minCutoff + beta * std::fabs(edx);
    float a = alpha_from_cutoff(cutoff, dt);
    float out = a * x + (1.0f - a) * st.prevVal;
    st.prevVal = out;
    return out;
}

class InputDspEngine {
public:
    static InputDspEngine &instance() {
        static InputDspEngine inst;
        return inst;
    }

    void configure(int mode, float impulseScale, int chunks, bool instantSnap) {
        if (mode < 0) mode = 0;
        if (mode > 3) mode = 3;
        if (impulseScale < 1.0f) impulseScale = 1.0f;
        if (impulseScale > 20.0f) impulseScale = 20.0f;
        if (chunks < 1) chunks = 1;
        if (chunks > 250) chunks = 250;
        curveMode_.store(mode);
        impulseScale_.store(impulseScale);
        teleportChunks_.store(chunks);
        instantSnap_.store(instantSnap);
    }

    int curve_mode() const { return curveMode_.load(); }
    float impulse_scale() const { return impulseScale_.load(); }
    int teleport_chunks() const { return teleportChunks_.load(); }
    bool instant_snap() const { return instantSnap_.load(); }

    static const char *mode_name(int m) {
        switch (m) {
            case 0: return "LINEAR";
            case 1: return "SNAP";
            case 2: return "FLICK_PRO";
            case 3: return "ONE_EURO";
            default: return "SNAP";
        }
    }

    float map_delta(float rawDelta, OneEuroState &st, float dtSec) const {
        int m = curveMode_.load();
        float scale = impulseScale_.load();
        float absD = std::fabs(rawDelta);
        float sign = rawDelta < 0.0f ? -1.0f : 1.0f;

        if (m == 0) {
            return rawDelta * (1.0f + (scale - 1.0f) * 0.22f);
        } else if (m == 1) {
            float boost = 1.0f + (scale * 0.34f) / (1.0f + absD * 0.022f);
            return rawDelta * boost;
        } else if (m == 2) {
            float norm = absD / 16.0f;
            float accel = 1.0f + (scale - 1.0f) * 0.40f * (norm / (1.0f + norm));
            return sign * absD * accel;
        } else {
            float filtered = filter_one_euro(st, rawDelta, dtSec, 1.6f, 0.040f * scale);
            return filtered * (1.0f + (scale - 1.0f) * 0.20f);
        }
    }

    void compute_teleport_jump(float rawDx, float rawDy,
                               OneEuroState &stX, OneEuroState &stY,
                               float dtSec, int maxSpanX, int maxSpanY,
                               int &outJumpX, int &outJumpY) const {
        float mappedX = map_delta(rawDx, stX, dtSec);
        float mappedY = map_delta(rawDy, stY, dtSec);

        int chunks = teleportChunks_.load();
        float chunkMult = 1.0f + (static_cast<float>(chunks) / 250.0f) * 4.8f;

        float jx = mappedX * chunkMult;
        float jy = mappedY * chunkMult;

        if (instantSnap_.load()) {
            float step = 4.0f + (static_cast<float>(chunks) * 0.08f);
            if (std::fabs(jx) >= step) {
                jx = (jx >= 0.0f ? 1.0f : -1.0f) * std::round(std::fabs(jx) / step) * step;
            }
            if (std::fabs(jy) >= step) {
                jy = (jy >= 0.0f ? 1.0f : -1.0f) * std::round(std::fabs(jy) / step) * step;
            }
        }

        float limX = static_cast<float>(maxSpanX > 200 ? (maxSpanX * 45) / 100 : 480);
        float limY = static_cast<float>(maxSpanY > 200 ? (maxSpanY * 45) / 100 : 480);
        if (jx > limX) jx = limX;
        if (jx < -limX) jx = -limX;
        if (jy > limY) jy = limY;
        if (jy < -limY) jy = -limY;

        outJumpX = static_cast<int>(std::lround(jx));
        outJumpY = static_cast<int>(std::lround(jy));
    }

    std::string run_benchmark_json(bool directBusOpen, bool readerActive, uint64_t jumpsInjected) const {
        struct timespec t0{}, t1{};
        clock_gettime(CLOCK_MONOTONIC, &t0);

        OneEuroState stX{}, stY{};
        volatile float acc = 0.0f;
        int jx = 0, jy = 0;
        for (int i = 1; i <= 256; ++i) {
            float sample = std::sin(static_cast<float>(i) * 0.17f) * 18.5f;
            compute_teleport_jump(sample, sample * 0.5f, stX, stY, 0.004166f, 1080, 2400, jx, jy);
            acc += static_cast<float>(jx + jy);
        }

        clock_gettime(CLOCK_MONOTONIC, &t1);
        int64_t ns = (static_cast<int64_t>(t1.tv_sec - t0.tv_sec) * 1000000000LL) +
                     static_cast<int64_t>(t1.tv_nsec - t0.tv_nsec);
        if (ns < 100) ns = 100;
        double usPerSample = (static_cast<double>(ns) / 256.0) / 1000.0;

        char buf[384];
        snprintf(buf, sizeof(buf),
                 "{\"ok\":true,\"mode\":\"%s\",\"impulse\":%.1f,\"chunks\":%d,\"instant_snap\":%s,\"dsp_us\":%.2f,\"direct_bus\":%s,\"reader_active\":%s,\"jumps\":%llu,\"checksum\":%.1f}",
                 mode_name(curveMode_.load()),
                 static_cast<double>(impulseScale_.load()),
                 teleportChunks_.load(),
                 instantSnap_.load() ? "true" : "false",
                 usPerSample,
                 directBusOpen ? "true" : "false",
                 readerActive ? "true" : "false",
                 static_cast<unsigned long long>(jumpsInjected),
                 static_cast<double>(std::fabs(acc)));
        return std::string(buf);
    }

private:
    InputDspEngine() = default;
    std::atomic<int> curveMode_{1};
    std::atomic<float> impulseScale_{6.5f};
    std::atomic<int> teleportChunks_{75};
    std::atomic<bool> instantSnap_{true};
};

} // namespace so2_dsp
