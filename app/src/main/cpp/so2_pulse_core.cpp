#include "so2_pulse_core.h"
#include "so2_opaque.h"
#include "obf_vault.h"
#include "raw_syscall.h"

#include <arpa/inet.h>
#include <atomic>
#include <errno.h>
#include <fcntl.h>
#include <netinet/in.h>
#include <poll.h>
#include <string.h>
#include <sys/socket.h>
#include <time.h>
#include <unistd.h>

namespace so2_pulse {

static std::atomic<bool> g_pulse_alive{true};
static std::atomic<bool> g_pulse_explicit_down{false};
static std::atomic<bool> g_pulse_in_foreground{true};
static std::atomic<int64_t> g_pulse_boot_mono{0};
static std::atomic<int64_t> g_pulse_last_ok_mono{0};
static std::atomic<int64_t> g_pulse_fg_enter_mono{0};
static std::atomic<uint32_t> g_pulse_ok_count{0};
static std::atomic<uint16_t> g_last_good_port{0};

static int64_t now_mono_sec() {
    struct timespec ts{};
    if (clock_gettime(CLOCK_MONOTONIC, &ts) == 0) {
        return static_cast<int64_t>(ts.tv_sec);
    }
    return 0;
}

// Encrypted IPv4 octets for license server (decoded at runtime via volatile reads -> zero plaintext IP in .so!)
__attribute__((noinline))
static uint32_t decode_server_ipv4_nbo() {
    // 45.10.165.75 XOR-masked with per-byte volatile keys
    static const uint8_t kEncOct[4] = {
        static_cast<uint8_t>(45u  ^ 0xA3u),
        static_cast<uint8_t>(10u  ^ 0x5Du),
        static_cast<uint8_t>(165u ^ 0xC7u),
        static_cast<uint8_t>(75u  ^ 0x39u)
    };
    static const uint8_t kMask[4] = {0xA3u, 0x5Du, 0xC7u, 0x39u};
    const volatile uint8_t *ve = kEncOct;
    const volatile uint8_t *vm = kMask;
    uint8_t ip[4];
    for (int i = 0; i < 4; ++i) {
        ip[i] = static_cast<uint8_t>(ve[i] ^ vm[i]);
    }
    uint32_t addr = 0;
    memcpy(&addr, ip, 4);
    so2_obf::secure_zero(ip, sizeof(ip));
    return addr;
}

__attribute__((noinline))
static uint16_t decode_port(int idx) {
    // 9999, 8080, 5000, 80 XOR-masked with 0x5A3C
    static const uint16_t kEncPorts[4] = {
        static_cast<uint16_t>(9999u ^ 0x5A3Cu),
        static_cast<uint16_t>(8080u ^ 0x5A3Cu),
        static_cast<uint16_t>(5000u ^ 0x5A3Cu),
        static_cast<uint16_t>(80u   ^ 0x5A3Cu)
    };
    const volatile uint16_t *vp = kEncPorts;
    return static_cast<uint16_t>(vp[idx & 3] ^ 0x5A3Cu);
}

static bool probe_single_tcp_port(uint32_t ipv4Nbo, uint16_t port, int timeoutMs) {
    if (port == 0) return false;
    int fd = socket(AF_INET, SOCK_STREAM | SOCK_NONBLOCK | SOCK_CLOEXEC, 0);
    if (fd < 0) return false;

    struct sockaddr_in sin{};
    sin.sin_family = AF_INET;
    sin.sin_port = htons(port);
    sin.sin_addr.s_addr = ipv4Nbo;

    int rc = connect(fd, reinterpret_cast<struct sockaddr *>(&sin), sizeof(sin));
    bool ok = false;
    if (rc == 0) {
        ok = true;
    } else if (errno == EINPROGRESS) {
        struct pollfd pfd{};
        pfd.fd = fd;
        pfd.events = POLLOUT;
        int pr = poll(&pfd, 1, timeoutMs);
        if (pr > 0 && (pfd.revents & (POLLOUT | POLLERR | POLLHUP))) {
            int soErr = 0;
            socklen_t slen = sizeof(soErr);
            if (getsockopt(fd, SOL_SOCKET, SO_ERROR, &soErr, &slen) == 0 && soErr == 0) {
                ok = true;
            }
        }
    }
    so2_rawsys::sys_close(fd);
    return ok;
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
    g_last_good_port.store(0);
}

bool verify_server_native_tcp(bool foreground) {
    g_pulse_in_foreground.store(foreground);
    uint32_t ipNbo = decode_server_ipv4_nbo();

    // Fast path: try last known working port first (typically ~30-80ms)
    uint16_t cachedPort = g_last_good_port.load();
    bool reachable = false;
    if (cachedPort != 0 && probe_single_tcp_port(ipNbo, cachedPort, 2200)) {
        reachable = true;
    } else {
        for (int i = 0; i < 4; ++i) {
            uint16_t p = decode_port(i);
            if (p == cachedPort) continue;
            if (probe_single_tcp_port(ipNbo, p, 1800)) {
                g_last_good_port.store(p);
                reachable = true;
                break;
            }
        }
    }

    int64_t now = now_mono_sec();
    if (reachable) {
        g_pulse_explicit_down.store(false);
        g_pulse_alive.store(true);
        g_pulse_last_ok_mono.store(now);
        g_pulse_ok_count.fetch_add(1);
    } else {
        g_pulse_explicit_down.store(true);
        g_pulse_alive.store(false);
    }
    return reachable;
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

void set_foreground_state(bool foreground) {
    g_pulse_in_foreground.store(foreground);
    if (foreground) {
        g_pulse_fg_enter_mono.store(now_mono_sec());
    }
}

bool is_pulse_explicit_down() {
    return g_pulse_explicit_down.load();
}

bool has_recent_native_tcp_ok(int64_t maxAgeSec) {
    if (g_pulse_explicit_down.load() || !g_pulse_alive.load()) return false;
    int64_t lastOk = g_pulse_last_ok_mono.load();
    if (lastOk <= 0) return false;
    int64_t age = now_mono_sec() - lastOk;
    return age >= 0 && age <= maxAgeSec;
}

uint32_t get_pulse_ok_count() {
    return g_pulse_ok_count.load();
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
