#include "so2_pulse_core.h"
#include "so2_opaque.h"

#include <atomic>
#include <time.h>

namespace so2_pulse {

static std::atomic<bool> g_pulse_alive{true};
static std::atomic<bool> g_pulse_explicit_down{false};
static std::atomic<bool> g_pulse_in_foreground{true};
static std::atomic<int64_t> g_pulse_boot_mono{0};
static std::atomic<int64_t> g_pulse_last_ok_mono{0};
static std::atomic<int64_t> g_pulse_fg_enter_mono{0};
static std::atomic<uint32_t> g_pulse_ok_count{0};

static int64_t now_mono_sec() {
    struct timespec ts{};
    if (clock_gettime(CLOCK_MONOTONIC, &ts) == 0) {
        return static_cast<int64_t>(ts.tv_sec);
    }
    return 0;
}

void init_pulse_core() {
    int64_t now = now_mono_sec();
    g_pulse_boot_mono.store(now);
    g_pulse_fg_enter_mono.store(now);
    g_pulse_last_ok_mono.store(0);
    g_pulse_ok_count.store(0);
    g_pulse_explicit_down.store(false);
    g_pulse_alive.store(true);
    g_pulse_in_foreground.store(true);
}

void mark_pulse_ok_from_auth() {
    int64_t now = now_mono_sec();
    g_pulse_explicit_down.store(false);
    g_pulse_alive.store(true);
    g_pulse_last_ok_mono.store(now);
    g_pulse_ok_count.fetch_add(1);
}

void report_pulse(bool reachable, bool foreground) {
    bool prevFg = g_pulse_in_foreground.exchange(foreground);
    int64_t now = now_mono_sec();
    if (foreground && !prevFg) {
        g_pulse_fg_enter_mono.store(now);
    }
    if (!foreground) {
        // App is in background (user is playing Standoff 2): NEVER trip kill-switch on Android background net throttling!
        if (reachable) {
            g_pulse_explicit_down.store(false);
            g_pulse_alive.store(true);
            g_pulse_last_ok_mono.store(now);
        }
        return;
    }
    if (!reachable) {
        g_pulse_explicit_down.store(true);
        g_pulse_alive.store(false);
        return;
    }
    // Trust verified OkHttp + NetSecurityGuard reachability (works over IPv4, IPv6/NAT64 & VPNs!)
    g_pulse_explicit_down.store(false);
    g_pulse_alive.store(true);
    g_pulse_last_ok_mono.store(now);
    g_pulse_ok_count.fetch_add(1);
}

bool is_pulse_alive() {
    if (g_pulse_explicit_down.load() || !g_pulse_alive.load()) {
        return false;
    }
    int64_t now = now_mono_sec();
    uint32_t salt = static_cast<uint32_t>(now & 0xFFFF);

    if (g_pulse_in_foreground.load()) {
        uint32_t okCnt = g_pulse_ok_count.load();
        int64_t boot = g_pulse_boot_mono.load();
        if (okCnt == 0) {
            if (boot > 0 && (now - boot) > 60) {
                g_pulse_alive.store(false);
                return false;
            }
        } else {
            int64_t lastOk = g_pulse_last_ok_mono.load();
            int64_t fgEnter = g_pulse_fg_enter_mono.load();
            if (lastOk > 0 && (now - lastOk) > 65 && (now - fgEnter) > 35) {
                g_pulse_alive.store(false);
                return false;
            }
        }
    }
    return so2_opaque::guard_and(g_pulse_alive.load(), salt);
}

} // namespace so2_pulse
