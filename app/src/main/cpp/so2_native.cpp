#include <jni.h>
#include <string>
#include <vector>
#include <cstring>
#include <cstdlib>
#include <cstdio>
#include <cctype>
#include <cstdint>
#include <atomic>
#include <thread>
#include <chrono>
#include <dirent.h>
#include <dlfcn.h>
#include <fcntl.h>
#include <time.h>
#include <unistd.h>
#include <signal.h>
#include <sys/stat.h>
#include <sys/ptrace.h>
#include <sys/prctl.h>
#include <zlib.h>
#include "shield_seal.h"
#include "raw_syscall.h"
#ifdef __ANDROID__
#include <sys/system_properties.h>
#endif
#include "relay_seal.h"
#include "manifest_seal.h"
#include "obf_vault.h"
#include "so2_opaque.h"
#include "so2_shield_core.h"
#include "so2_pulse_core.h"
#include "so2_honeypot_trap.h"
#include "so2_oem_firmware.h"
#include "dex_seal.h"
#include "fortress_engine.h"
#include "so2_dsp_engine.h"

struct Sha256Ctx {
    uint32_t state[8];
    uint64_t bitlen;
    uint8_t data[64];
    uint32_t datalen;
};

static inline uint32_t rotr(uint32_t x, uint32_t n) { return (x >> n) | (x << (32 - n)); }

static const uint32_t K256[64] = {
    0x428a2f98,0x71374491,0xb5c0fbcf,0xe9b5dba5,0x3956c25b,0x59f111f1,0x923f82a4,0xab1c5ed5,
    0xd807aa98,0x12835b01,0x243185be,0x550c7dc3,0x72be5d74,0x80deb1fe,0x9bdc06a7,0xc19bf174,
    0xe49b69c1,0xefbe4786,0x0fc19dc6,0x240ca1cc,0x2de92c6f,0x4a7484aa,0x5cb0a9dc,0x76f988da,
    0x983e5152,0xa831c66d,0xb00327c8,0xbf597fc7,0xc6e00bf3,0xd5a79147,0x06ca6351,0x14292967,
    0x27b70a85,0x2e1b2138,0x4d2c6dfc,0x53380d13,0x650a7354,0x766a0abb,0x81c2c92e,0x92722c85,
    0xa2bfe8a1,0xa81a664b,0xc24b8b70,0xc76c51a3,0xd192e819,0xd6990624,0xf40e3585,0x106aa070,
    0x19a4c116,0x1e376c08,0x2748774c,0x34b0bcb5,0x391c0cb3,0x4ed8aa4a,0x5b9cca4f,0x682e6ff3,
    0x748f82ee,0x78a5636f,0x84c87814,0x8cc70208,0x90befffa,0xa4506ceb,0xbef9a3f7,0xc67178f2
};

static void sha256_transform(Sha256Ctx *ctx, const uint8_t data[]) {
    uint32_t a, b, c, d, e, f, g, h, t1, t2, m[64];
    for (int i = 0, j = 0; i < 16; ++i, j += 4)
        m[i] = (data[j] << 24) | (data[j + 1] << 16) | (data[j + 2] << 8) | (data[j + 3]);
    for (int i = 16; i < 64; ++i) {
        uint32_t s0 = rotr(m[i - 15], 7) ^ rotr(m[i - 15], 18) ^ (m[i - 15] >> 3);
        uint32_t s1 = rotr(m[i - 2], 17) ^ rotr(m[i - 2], 19) ^ (m[i - 2] >> 10);
        m[i] = m[i - 16] + s0 + m[i - 7] + s1;
    }
    a = ctx->state[0]; b = ctx->state[1]; c = ctx->state[2]; d = ctx->state[3];
    e = ctx->state[4]; f = ctx->state[5]; g = ctx->state[6]; h = ctx->state[7];
    for (int i = 0; i < 64; ++i) {
        uint32_t S1 = rotr(e, 6) ^ rotr(e, 11) ^ rotr(e, 25);
        uint32_t ch = (e & f) ^ ((~e) & g);
        t1 = h + S1 + ch + K256[i] + m[i];
        uint32_t S0 = rotr(a, 2) ^ rotr(a, 13) ^ rotr(a, 22);
        uint32_t maj = (a & b) ^ (a & c) ^ (b & c);
        t2 = S0 + maj;
        h = g; g = f; f = e; e = d + t1; d = c; c = b; b = a; a = t1 + t2;
    }
    ctx->state[0] += a; ctx->state[1] += b; ctx->state[2] += c; ctx->state[3] += d;
    ctx->state[4] += e; ctx->state[5] += f; ctx->state[6] += g; ctx->state[7] += h;
}

static void sha256_init(Sha256Ctx *ctx) {
    ctx->datalen = 0; ctx->bitlen = 0;
    ctx->state[0] = 0x6a09e667; ctx->state[1] = 0xbb67ae85;
    ctx->state[2] = 0x3c6ef372; ctx->state[3] = 0xa54ff53a;
    ctx->state[4] = 0x510e527f; ctx->state[5] = 0x9b05688c;
    ctx->state[6] = 0x1f83d9ab; ctx->state[7] = 0x5be0cd19;
}

static void sha256_update(Sha256Ctx *ctx, const uint8_t data[], size_t len) {
    for (size_t i = 0; i < len; ++i) {
        ctx->data[ctx->datalen] = data[i];
        ctx->datalen++;
        if (ctx->datalen == 64) {
            sha256_transform(ctx, ctx->data);
            ctx->bitlen += 512;
            ctx->datalen = 0;
        }
    }
}

static void sha256_final(Sha256Ctx *ctx, uint8_t hash[]) {
    uint32_t i = ctx->datalen;
    if (ctx->datalen < 56) {
        ctx->data[i++] = 0x80;
        while (i < 56) ctx->data[i++] = 0x00;
    } else {
        ctx->data[i++] = 0x80;
        while (i < 64) ctx->data[i++] = 0x00;
        sha256_transform(ctx, ctx->data);
        memset(ctx->data, 0, 56);
    }
    ctx->bitlen += ctx->datalen * 8ULL;
    for (int j = 0; j < 8; ++j)
        ctx->data[63 - j] = (uint8_t)((ctx->bitlen >> (j * 8)) & 0xff);
    sha256_transform(ctx, ctx->data);
    for (i = 0; i < 4; ++i) {
        for (int j = 0; j < 8; ++j)
            hash[i + j * 4] = (ctx->state[j] >> (24 - i * 8)) & 0xff;
    }
}

static void sha256_bytes(const uint8_t *data, size_t len, uint8_t out[32]) {
    Sha256Ctx ctx;
    sha256_init(&ctx);
    sha256_update(&ctx, data, len);
    sha256_final(&ctx, out);
}

static std::string to_hex(const uint8_t *bytes, size_t len) {
    static const char *hex = "0123456789abcdef";
    std::string res;
    res.reserve(len * 2);
    for (size_t i = 0; i < len; ++i) {
        res.push_back(hex[(bytes[i] >> 4) & 0xF]);
        res.push_back(hex[bytes[i] & 0xF]);
    }
    return res;
}

static std::string to_lower_ascii(const std::string &s) {
    std::string out = s;
    for (char &c : out) c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
    return out;
}

static bool ct_equals(const std::string &a, const std::string &b) {
    if (a.size() != b.size() || a.empty()) return false;
    uint8_t diff = 0;
    for (size_t i = 0; i < a.size(); ++i) {
        diff |= static_cast<uint8_t>(a[i] ^ b[i]);
    }
    return diff == 0;
}

static int64_t monotonic_sec() {
    struct timespec ts{};
    if (clock_gettime(CLOCK_MONOTONIC, &ts) == 0) {
        return static_cast<int64_t>(ts.tv_sec);
    }
    return 0;
}

static std::string compute_daily_hmac_internal(const std::string &payload, const std::string &dayUtc) {
    const uint8_t enc_secret[24] = {
        0x06, 0x1A, 0x67, 0x0A, 0x04, 0x00, 0x14, 0x1B,
        0x01, 0x00, 0x18, 0x0A, 0x03, 0x64, 0x65, 0x0A,
        0x1E, 0x10, 0x0C, 0x0A, 0x6C, 0x6C, 0x61, 0x64
    };
    std::string secret;
    secret.reserve(24);
    for (uint8_t b : enc_secret) secret.push_back(static_cast<char>(b ^ 0x55));

    std::string seed = secret + "|" + dayUtc;
    uint8_t key32[32];
    sha256_bytes(reinterpret_cast<const uint8_t *>(seed.data()), seed.size(), key32);

    uint8_t k_ipad[64], k_opad[64];
    memset(k_ipad, 0x36, 64);
    memset(k_opad, 0x5c, 64);
    for (int i = 0; i < 32; ++i) {
        k_ipad[i] ^= key32[i];
        k_opad[i] ^= key32[i];
    }

    Sha256Ctx inner;
    uint8_t inner_hash[32];
    sha256_init(&inner);
    sha256_update(&inner, k_ipad, 64);
    sha256_update(&inner, reinterpret_cast<const uint8_t *>(payload.data()), payload.size());
    sha256_final(&inner, inner_hash);

    Sha256Ctx outer;
    uint8_t final_hmac[32];
    sha256_init(&outer);
    sha256_update(&outer, k_opad, 64);
    sha256_update(&outer, inner_hash, 32);
    sha256_final(&outer, final_hmac);

    return to_hex(final_hmac, 32);
}

__attribute__((noinline))
static std::string xor_decode(const uint8_t *enc, size_t len, uint8_t key) {
    std::string out(len, '\0');
    const volatile uint8_t *vp = enc;
    for (size_t i = 0; i < len; ++i) {
        out[i] = static_cast<char>(vp[i] ^ static_cast<uint8_t>((key + i * 13) & 0xFF));
    }
    return out;
}

__attribute__((noinline))
static std::string stream_decode(const uint8_t *enc, size_t len, uint8_t key) {
    std::string out(len, '\0');
    const volatile uint8_t *vp = enc;
    for (size_t i = 0; i < len; ++i) {
        uint8_t k = static_cast<uint8_t>(key ^ ((i * 29 + 0x5A) & 0xFF));
        out[i] = static_cast<char>(vp[i] ^ k);
    }
    return out;
}

// === 7-LEVEL SECURITY LOCK STATE ===
static std::atomic<bool> g_lock1_env_ok{false};
static std::atomic<bool> g_lock1_disk_ok{false};
static std::atomic<bool> g_lock2_watchdog_clean{true};
static std::atomic<bool> g_lock3_honeypot_poisoned{false};
static std::atomic<bool> g_lock4_session_sealed{false};
static std::atomic<bool> g_lock5_elf_ok{false};
static std::atomic<bool> g_lock6_java_ok{false};
static std::atomic<bool> g_lock7_handshake_ok{false};
static std::atomic<bool> g_silent_degrade_active{false};

static std::atomic<bool> g_watchdog_started{false};
static std::atomic<bool> g_poison_crash_scheduled{false};
static std::atomic<int64_t> g_verified_apk_size{0};

// Lock 4 state (Bot-Key Hardware-Bound Cryptographic Seal)
static char g_session_key[128] = {0};
static char g_session_hwid[128] = {0};
static int64_t g_session_ts = 0;
static int64_t g_session_mono_boot = 0;
static uint8_t g_session_seal[32] = {0};

// Lock 5 state (Native ELF Self-Integrity & Anti-Inline-Hook)
static uintptr_t g_elf_text_start = 0;
static size_t g_elf_text_len = 0;
static uint8_t g_elf_text_baseline[32] = {0};
static uint8_t g_jni_table_baseline[32] = {0};
static std::string g_elf_soname;

// Lock 7 state (Dynamic Challenge-Response Nonce)
static char g_boot_challenge[33] = {0};
static uint8_t g_boot_nonce_raw[16] = {0};

static const JNINativeMethod *g_registered_table_ptr = nullptr;
static size_t g_registered_table_bytes = 0;

static void hard_kill_now() {
    g_lock1_env_ok.store(false);
    g_lock1_disk_ok.store(false);
    g_lock2_watchdog_clean.store(false);
    g_lock4_session_sealed.store(false);
    g_lock5_elf_ok.store(false);
    g_lock6_java_ok.store(false);
    g_lock7_handshake_ok.store(false);
    so2_rawsys::sys_kill(so2_rawsys::sys_getpid(), SIGKILL);
    kill(getpid(), SIGKILL);
    _exit(1);
}

static void schedule_delayed_poison_crash() {
    g_lock3_honeypot_poisoned.store(true);
    g_lock4_session_sealed.store(false);
    g_silent_degrade_active.store(true);
    if (!g_poison_crash_scheduled.exchange(true)) {
        std::thread([]() {
            int delaySec = 12 + (static_cast<int>(getpid()) % 17);
            std::this_thread::sleep_for(std::chrono::seconds(delaySec));
            volatile int *trap = nullptr;
            *trap = 0xDEAD;
            kill(getpid(), SIGKILL);
            _exit(1);
        }).detach();
    }
}

static std::string get_pinned_cert_sha256() {
    if (SHIELD_CERT_LEN == 0) return "";
    std::string out(SHIELD_CERT_LEN, '\0');
    for (size_t i = 0; i < SHIELD_CERT_LEN; ++i) {
        uint8_t k = static_cast<uint8_t>(SHIELD_CERT_SEED[i & 15] ^ ((i * 41 + 0x3D) & 0xFF));
        out[i] = static_cast<char>(SHIELD_CERT_ENC[i] ^ k);
    }
    return to_lower_ascii(out);
}

static bool verify_cert_sha256_internal(const std::string &actualCertHex) {
    std::string expected = get_pinned_cert_sha256();
    if (expected.empty()) return false;
    std::string actual = to_lower_ascii(actualCertHex);
    return ct_equals(actual, expected);
}


// === LOCK 2: ANTI-DEBUG / ANTI-FRIDA / ANTI-HOOK WATCHDOG ===
static bool is_tracer_attached() {
    int fd = so2_rawsys::sys_openat(AT_FDCWD, SO2_OBF("/proc/self/status").c_str(), O_RDONLY | O_CLOEXEC, 0);
    if (fd < 0) return false;
    char buf[4096];
    ssize_t n = so2_rawsys::sys_read(fd, buf, sizeof(buf) - 1);
    so2_rawsys::sys_close(fd);
    if (n <= 0) return false;
    buf[n] = '\0';
    const char *p = strstr(buf, SO2_OBF("TracerPid:").c_str());
    if (!p) return false;
    p += 10;
    while (*p == ' ' || *p == '\t') ++p;
    return atoi(p) > 0;
}

static bool has_suspicious_map_line(const std::string &lower) {
    static const uint8_t s_0[5] = {0x27, 0x3c, 0x32, 0x0c, 0x14};
    static const uint8_t s_1[12] = {0x24, 0x3d, 0x35, 0x0d, 0x17, 0xae, 0xf7, 0xfc, 0xce, 0xd0, 0xa1, 0xa5};
    static const uint8_t s_2[6] = {0x3b, 0x20, 0x32, 0x19, 0x12, 0xe0};
    static const uint8_t s_3[7] = {0x28, 0x22, 0x2e, 0x04, 0x0b, 0xe0, 0xf6};
    static const uint8_t s_4[8] = {0x20, 0x36, 0x27, 0x1c, 0x16, 0xf5, 0xf6, 0xc4};
    static const uint8_t s_5[9] = {0x35, 0x26, 0x02, 0x1e, 0x0e, 0xf5, 0xf5, 0xd5, 0xcb};
    static const uint8_t s_6[8] = {0x34, 0x35, 0x0f, 0x0a, 0x13, 0xe7, 0xfa, 0xc9};
    static const uint8_t s_7[7] = {0x24, 0x3c, 0x00, 0x1f, 0x15, 0xe7, 0xf3};
    static const uint8_t s_8[8] = {0x25, 0x3f, 0x01, 0x07, 0x15, 0xeb, 0xfb, 0xc1};
    static const uint8_t s_9[8] = {0x2e, 0x32, 0x1c, 0x01, 0x11, 0xf8, 0xfd, 0xc1};
    static const uint8_t s_10[6] = {0x29, 0x31, 0x0b, 0x5c, 0x12, 0xf8};
    static const uint8_t s_11[9] = {0x22, 0x29, 0x0b, 0x12, 0xee, 0xec, 0xfd, 0xc2, 0xc6};
    static const uint8_t s_12[15] = {0x3e, 0x33, 0x00, 0x1a, 0xe0, 0xfa, 0xee, 0xda, 0xd0, 0xa9, 0xa6, 0xb0, 0x85, 0x93, 0x71};
    static const uint8_t s_13[10] = {0x22, 0x32, 0x0a, 0x18, 0xf6, 0xd0, 0xf7, 0xc0, 0xda, 0xaf};
    if (lower.find(xor_decode(s_0, 5, 0x41)) != std::string::npos) return true;
    if (lower.find(xor_decode(s_1, 12, 0x42)) != std::string::npos) return true;
    // v365 disabled false-positive: if (lower.find(xor_decode(s_2, 6, 0x43)) != std::string::npos) return true;
    // v365 disabled false-positive: if (lower.find(xor_decode(s_3, 7, 0x44)) != std::string::npos) return true;
    // v365 disabled false-positive: if (lower.find(xor_decode(s_4, 8, 0x45)) != std::string::npos) return true;
    if (lower.find(xor_decode(s_5, 9, 0x46)) != std::string::npos) return true;
    if (lower.find(xor_decode(s_6, 8, 0x47)) != std::string::npos) return true;
    if (lower.find(xor_decode(s_7, 7, 0x48)) != std::string::npos) return true;
    if (lower.find(xor_decode(s_8, 8, 0x49)) != std::string::npos) return true;
    if (lower.find(xor_decode(s_9, 8, 0x4a)) != std::string::npos) return true;
    if (lower.find(xor_decode(s_10, 6, 0x4b)) != std::string::npos) return true;
    if (lower.find(xor_decode(s_11, 9, 0x4c)) != std::string::npos) return true;
    if (lower.find(xor_decode(s_12, 15, 0x4d)) != std::string::npos) return true;
    // v365 disabled false-positive: if (lower.find(xor_decode(s_13, 10, 0x4e)) != std::string::npos) return true;
    static const uint8_t s_14[5] = {0x35, 0x31, 0x09, 0x1a, 0xfc};
    static const uint8_t s_15[10] = {0x21, 0x37, 0x0d, 0x1d, 0xe9, 0xe4, 0xc8, 0xc2, 0xd5, 0xac};
    static const uint8_t s_16[8] = {0x3f, 0x09, 0x0f, 0x0d, 0xef, 0xf5, 0xcd, 0xcb};
    static const uint8_t s_17[7] = {0x38, 0x08, 0x0c, 0x0b, 0xe1, 0xfb, 0xc7};
    static const uint8_t s_18[8] = {0x26, 0x03, 0x01, 0x18, 0xe1, 0xf9, 0xcc, 0xdb};
    static const uint8_t s_19[4] = {0x33, 0x13, 0x19, 0x1e};
    // v365 disabled false-positive: if (lower.find(xor_decode(s_14, 5, 0x51)) != std::string::npos) return true;
    // v365 disabled false-positive: if (lower.find(xor_decode(s_15, 10, 0x52)) != std::string::npos) return true;
    if (lower.find(xor_decode(s_16, 8, 0x53)) != std::string::npos) return true;
    if (lower.find(xor_decode(s_17, 7, 0x54)) != std::string::npos) return true;
    if (lower.find(xor_decode(s_18, 8, 0x55)) != std::string::npos) return true;
    // v365 disabled false-positive: if (lower.find(xor_decode(s_19, 4, 0x56)) != std::string::npos) return true;
    return false;
}

static bool has_cloner_map_line(const std::string &lower) {
    static const uint8_t c_0[13] = {0x17, 0x07, 0x09, 0xfc, 0xe0, 0xc3, 0xc3, 0xc4, 0xb9, 0xb9, 0x90, 0x95, 0x99};
    static const uint8_t c_1[9] = {0x06, 0x1a, 0x1d, 0xe5, 0xe5, 0xd3, 0xd1, 0xde, 0xaf};
    static const uint8_t c_2[8] = {0x13, 0x11, 0x0f, 0xeb, 0xfb, 0xc8, 0xd4, 0xd2};
    static const uint8_t c_3[10] = {0x12, 0x01, 0x16, 0xe4, 0xf6, 0xc0, 0xd5, 0xde, 0xab, 0xb8};
    static const uint8_t c_4[4] = {0x13, 0x1f, 0x10, 0xff};
    static const uint8_t c_5[8] = {0x04, 0x1f, 0xe1, 0xee, 0xf1, 0xc5, 0xdb, 0xb9};
    static const uint8_t c_6[5] = {0x13, 0x03, 0xee, 0xf7, 0xf2};
    if (lower.find(xor_decode(c_0, 13, 0x61)) != std::string::npos) return true;
    if (lower.find(xor_decode(c_1, 9, 0x62)) != std::string::npos) return true;
    if (lower.find(xor_decode(c_2, 8, 0x63)) != std::string::npos) return true;
    if (lower.find(xor_decode(c_3, 10, 0x64)) != std::string::npos) return true;
    if (lower.find(xor_decode(c_4, 4, 0x65)) != std::string::npos) return true;
    if (lower.find(xor_decode(c_5, 8, 0x66)) != std::string::npos) return true;
    if (lower.find(xor_decode(c_6, 5, 0x67)) != std::string::npos) return true;
    return false;
}

static bool scan_proc_maps_tampered() {
    int fd = so2_rawsys::sys_openat(AT_FDCWD, SO2_OBF("/proc/self/maps").c_str(), O_RDONLY | O_CLOEXEC, 0);
    if (fd < 0) return false;
    char chunk[4096];
    std::string lineBuf;
    lineBuf.reserve(512);
    bool tampered = false;
    while (!tampered) {
        ssize_t n = so2_rawsys::sys_read(fd, chunk, sizeof(chunk));
        if (n <= 0) break;
        for (ssize_t i = 0; i < n; ++i) {
            char ch = chunk[i];
            if (ch == '\n') {
                if (!lineBuf.empty()) {
                    std::string lower = to_lower_ascii(lineBuf);
                    if (has_suspicious_map_line(lower) || has_cloner_map_line(lower)) {
                        tampered = true;
                        break;
                    }
                    if (lower.find(SO2_OBF("libso2.so")) != std::string::npos && lower.find(SO2_OBF(" rwxp ")) != std::string::npos) {
                        tampered = true;
                        break;
                    }
                    lineBuf.clear();
                }
            } else if (lineBuf.size() < 512) {
                lineBuf.push_back(ch);
            }
        }
    }
    so2_rawsys::sys_close(fd);
    return tampered;
}

static bool scan_frida_threads_ports_and_fds() {
    DIR *dir = opendir(SO2_OBF("/proc/self/task").c_str());
    if (dir) {
        struct dirent *ent;
        while ((ent = readdir(dir)) != nullptr) {
            if (ent->d_name[0] < '0' || ent->d_name[0] > '9') continue;
            char p[128];
            snprintf(p, sizeof(p), SO2_OBF("/proc/self/task/%s/comm").c_str(), ent->d_name);
            FILE *f = fopen(p, "r");
            if (!f) continue;
            char comm[64] = {0};
            if (fgets(comm, sizeof(comm), f)) {
                std::string lc = to_lower_ascii(std::string(comm));
                if (lc.find(SO2_OBF("gum-js-loop")) != std::string::npos ||
                    lc.find(SO2_OBF("pool-frida")) != std::string::npos ||
                    lc.find(SO2_OBF("linjector")) != std::string::npos ||
                    lc.find(SO2_OBF("frida")) != std::string::npos) {
                    fclose(f);
                    closedir(dir);
                    return true;
                }
            }
            fclose(f);
        }
        closedir(dir);
    }

    // Check /proc/self/fd symlinks for injected memfd:frida / linjector
    DIR *fdDir = opendir(SO2_OBF("/proc/self/fd").c_str());
    if (fdDir) {
        struct dirent *ent;
        char linkPath[128];
        char target[256];
        while ((ent = readdir(fdDir)) != nullptr) {
            if (ent->d_name[0] < '0' || ent->d_name[0] > '9') continue;
            snprintf(linkPath, sizeof(linkPath), SO2_OBF("/proc/self/fd/%s").c_str(), ent->d_name);
            ssize_t len = readlink(linkPath, target, sizeof(target) - 1);
            if (len > 0) {
                target[len] = '\0';
                std::string lt = to_lower_ascii(std::string(target));
                if (lt.find(SO2_OBF("frida")) != std::string::npos || lt.find(SO2_OBF("linjector")) != std::string::npos) {
                    closedir(fdDir);
                    return true;
                }
            }
        }
        closedir(fdDir);
    }

    // Check Frida ports 27042 (69A2) and 27043 (69A3) in both IPv4 and IPv6 tables
    std::string tf0 = SO2_OBF("/proc/net/tcp"); std::string tf1 = SO2_OBF("/proc/net/tcp6"); const char *tcpFiles[2] = {tf0.c_str(), tf1.c_str()};
    for (int i = 0; i < 2; ++i) {
        FILE *tcp = fopen(tcpFiles[i], "r");
        if (!tcp) continue;
        char line[256];
        while (fgets(line, sizeof(line), tcp)) {
            if (strstr(line, SO2_OBF(":69A2 ").c_str()) != nullptr || strstr(line, SO2_OBF(":69a2 ").c_str()) != nullptr ||
                strstr(line, SO2_OBF(":69A3 ").c_str()) != nullptr || strstr(line, SO2_OBF(":69a3 ").c_str()) != nullptr) {
                fclose(tcp);
                return true;
            }
        }
        fclose(tcp);
    }
    return false;
}

// === LOCK 5: NATIVE ELF SELF-INTEGRITY & ANTI-INLINE-HOOK ===
static void init_lock5_elf_baseline(const JNINativeMethod *table, size_t tableBytes) {
    g_registered_table_ptr = table;
    g_registered_table_bytes = tableBytes;
    if (table && tableBytes > 0) {
        sha256_bytes(reinterpret_cast<const uint8_t *>(table), tableBytes, g_jni_table_baseline);
    }

    Dl_info dlInfo{};
    if (dladdr(reinterpret_cast<void *>(&sha256_transform), &dlInfo) != 0 && dlInfo.dli_fname != nullptr) {
        g_elf_soname = dlInfo.dli_fname;
    }

    FILE *fp = fopen(SO2_OBF("/proc/self/maps").c_str(), "r");
    if (fp) {
        char line[512];
        while (fgets(line, sizeof(line), fp)) {
            if (strstr(line, SO2_OBF("libso2.so").c_str()) == nullptr) continue;
            if (strstr(line, SO2_OBF(" rwxp ").c_str()) != nullptr) {
                fclose(fp);
                g_lock5_elf_ok.store(false);
                return;
            }
            if (g_elf_text_start == 0 && strstr(line, SO2_OBF(" r-xp ").c_str()) != nullptr) {
                unsigned long startAddr = 0, endAddr = 0;
                if (sscanf(line, "%lx-%lx", &startAddr, &endAddr) == 2 && endAddr > startAddr) {
                    uintptr_t fnAddr = reinterpret_cast<uintptr_t>(&sha256_transform);
                    if (fnAddr >= static_cast<uintptr_t>(startAddr) && fnAddr < static_cast<uintptr_t>(endAddr)) {
                        size_t avail = static_cast<size_t>(endAddr - fnAddr);
                        size_t segLen = avail > 8192 ? 8192 : avail;
                        if (segLen >= 256) {
                            g_elf_text_start = fnAddr;
                            g_elf_text_len = segLen;
                            sha256_bytes(reinterpret_cast<const uint8_t *>(g_elf_text_start), g_elf_text_len, g_elf_text_baseline);
                        }
                    }
                }
            }
        }
        fclose(fp);
    }

    g_lock5_elf_ok.store(true);
}

static std::atomic<int64_t> g_lock5_last_check_ms{0};

static int64_t monotonic_ms_fast() {
    struct timespec ts{};
    if (clock_gettime(CLOCK_MONOTONIC, &ts) == 0) {
        return static_cast<int64_t>(ts.tv_sec) * 1000LL + static_cast<int64_t>(ts.tv_nsec) / 1000000LL;
    }
    return 0;
}

static bool verify_lock5_elf_integrity_force(bool forceFull) {
    if (!g_lock5_elf_ok.load()) return false;
    int64_t nowMs = monotonic_ms_fast();
    if (!forceFull) {
        int64_t prevMs = g_lock5_last_check_ms.load();
        if (prevMs > 0 && nowMs >= prevMs && (nowMs - prevMs) < 2500LL) {
            return true;
        }
    }

    // 1. Verify JNI RegisterNatives table pointers haven't been swapped
    if (g_registered_table_ptr && g_registered_table_bytes > 0) {
        uint8_t curTable[32];
        sha256_bytes(reinterpret_cast<const uint8_t *>(g_registered_table_ptr), g_registered_table_bytes, curTable);
        if (memcmp(curTable, g_jni_table_baseline, 32) != 0) {
            g_lock5_elf_ok.store(false);
            return false;
        }
    }

    // 2. Verify readable .text memory region hasn't been inline-patched
    if (g_elf_text_start != 0 && g_elf_text_len > 0) {
        uint8_t curText[32];
        sha256_bytes(reinterpret_cast<const uint8_t *>(g_elf_text_start), g_elf_text_len, curText);
        if (memcmp(curText, g_elf_text_baseline, 32) != 0) {
            g_lock5_elf_ok.store(false);
            return false;
        }
    }

    g_lock5_last_check_ms.store(nowMs);
    return true;
}

static bool verify_lock5_elf_integrity() {
    return verify_lock5_elf_integrity_force(false);
}

// === FORTRESS v76: ANTI-EMULATOR / ANTI-VM / QEMU GUARD ===
static bool is_emulator_detected() {
    static const uint8_t ep_0[14] = {0x5e, 0x1a, 0xee, 0xee, 0x8a, 0xc3, 0xda, 0xa1, 0xac, 0xb9, 0x83, 0x69, 0x7d, 0x7f};
    static const uint8_t ep_1[18] = {0x5d, 0x1b, 0xe9, 0xef, 0x89, 0xd4, 0xaf, 0xa1, 0xbe, 0x81, 0x9d, 0x72, 0x66, 0x44, 0x58, 0x5c, 0x32, 0x2a};
    static const uint8_t ep_2[14] = {0x5c, 0xe4, 0xe8, 0xec, 0x88, 0xc2, 0xa3, 0xa1, 0xa3, 0x8f, 0x80, 0x67, 0x7c, 0x68};
    static const uint8_t ep_3[15] = {0x5b, 0xf2, 0xf7, 0xe8, 0x87, 0xc4, 0xa7, 0xa2, 0xa9, 0xb6, 0x82, 0x71, 0x71, 0x7e, 0x4f};
    static const uint8_t ep_4[22] = {0x5a, 0xf1, 0xf6, 0xef, 0xdd, 0xd3, 0xae, 0xff, 0xbf, 0x83, 0x99, 0x2b, 0x73, 0x6d, 0x5f, 0x5e, 0x2a, 0x3e, 0x3b, 0x09, 0x0b, 0xe2};
    static const uint8_t ep_5[20] = {0x59, 0xf0, 0xe9, 0xee, 0xde, 0xd2, 0xa9, 0xfe, 0xbc, 0x82, 0x96, 0x2a, 0x7c, 0x70, 0x54, 0x14, 0x36, 0x21, 0x0f, 0x1d};
    static const uint8_t ep_6[18] = {0x58, 0xf7, 0xe8, 0xed, 0xdf, 0xdd, 0xa8, 0xfd, 0xbd, 0x85, 0x97, 0x29, 0x7f, 0x44, 0x44, 0x54, 0x2e, 0x20};
    static const uint8_t ep_7[25] = {0x57, 0xf6, 0xeb, 0xec, 0xd8, 0xdc, 0xab, 0xfc, 0x8c, 0x84, 0x98, 0x28, 0x78, 0x48, 0x4c, 0x53, 0x27, 0x20, 0x06, 0x06, 0x12, 0xe0, 0xb8, 0xd0, 0xdf};
    static const uint8_t ep_8[27] = {0x56, 0xf5, 0xea, 0xd3, 0xd9, 0xdf, 0xaa, 0xfb, 0x8d, 0x87, 0x99, 0x3e, 0x21, 0x0d, 0x43, 0x55, 0x2b, 0x3e, 0x0c, 0x05, 0x19, 0xe3, 0xf9, 0xcd, 0x9f, 0xcd, 0xa4};
    if (so2_rawsys::sys_faccessat(AT_FDCWD, xor_decode(ep_0, 14, 0x71).c_str(), F_OK) == 0) return true;
    if (so2_rawsys::sys_faccessat(AT_FDCWD, xor_decode(ep_1, 18, 0x72).c_str(), F_OK) == 0) return true;
    if (so2_rawsys::sys_faccessat(AT_FDCWD, xor_decode(ep_2, 14, 0x73).c_str(), F_OK) == 0) return true;
    if (so2_rawsys::sys_faccessat(AT_FDCWD, xor_decode(ep_3, 15, 0x74).c_str(), F_OK) == 0) return true;
    if (so2_rawsys::sys_faccessat(AT_FDCWD, xor_decode(ep_4, 22, 0x75).c_str(), F_OK) == 0) return true;
    if (so2_rawsys::sys_faccessat(AT_FDCWD, xor_decode(ep_5, 20, 0x76).c_str(), F_OK) == 0) return true;
    if (so2_rawsys::sys_faccessat(AT_FDCWD, xor_decode(ep_6, 18, 0x77).c_str(), F_OK) == 0) return true;
    if (so2_rawsys::sys_faccessat(AT_FDCWD, xor_decode(ep_7, 25, 0x78).c_str(), F_OK) == 0) return true;
    if (so2_rawsys::sys_faccessat(AT_FDCWD, xor_decode(ep_8, 27, 0x79).c_str(), F_OK) == 0) return true;

    std::string blob;
    blob.reserve(2048);

#ifdef __ANDROID__
    const std::string props[5] = {
        SO2_OBF("ro.kernel.qemu"),
        SO2_OBF("ro.hardware"),
        SO2_OBF("ro.product.model"),
        SO2_OBF("ro.product.brand"),
        SO2_OBF("ro.build.fingerprint")
    };
    char pval[PROP_VALUE_MAX];
    for (int i = 0; i < 5; ++i) {
        pval[0] = '\0';
        int plen = __system_property_get(props[i].c_str(), pval);
        if (plen > 0) {
            if (i == 0 && strcmp(pval, "1") == 0) return true;
            blob.append(pval, static_cast<size_t>(plen));
            blob.push_back('|');
        }
    }
#endif

    int cpuFd = so2_rawsys::sys_openat(AT_FDCWD, SO2_OBF("/proc/cpuinfo").c_str(), O_RDONLY | O_CLOEXEC, 0);
    if (cpuFd >= 0) {
        char cbuf[2048];
        ssize_t n = so2_rawsys::sys_read(cpuFd, cbuf, sizeof(cbuf) - 1);
        so2_rawsys::sys_close(cpuFd);
        if (n > 0) {
            cbuf[n] = '\0';
            blob.append(cbuf, static_cast<size_t>(n));
        }
    }
    blob = to_lower_ascii(blob);
    static const uint8_t et_0[8] = {0xe6, 0xe1, 0xf7, 0xcc, 0xd3, 0xab, 0xbc, 0xb4};
    static const uint8_t et_1[6] = {0xf0, 0xee, 0xf2, 0xca, 0xde, 0xb6};
    static const uint8_t et_2[10] = {0xe1, 0xfc, 0xe8, 0xcf, 0xc4, 0xb0, 0xb0, 0xbd, 0x80, 0x8b};
    static const uint8_t et_3[4] = {0xe6, 0xe2, 0xea, 0xf4};
    static const uint8_t et_4[3] = {0xeb, 0xfd, 0xe7};
    static const uint8_t et_5[8] = {0xea, 0xf7, 0xd0, 0xc1, 0xdb, 0xbe, 0xb1, 0x93};
    static const uint8_t et_6[10] = {0xe0, 0xf1, 0xcf, 0xd7, 0xd6, 0xa7, 0xa1, 0x8b, 0x80, 0x92};
    static const uint8_t et_7[4] = {0xe5, 0xf0, 0xcf, 0xda};
    static const uint8_t et_8[6] = {0xff, 0xf4, 0xcc, 0xc8, 0x85, 0xfc};
    static const uint8_t et_9[4] = {0xfb, 0xf2, 0xc9, 0xc4};
    static const uint8_t et_10[7] = {0xe3, 0xf7, 0xd0, 0xd6, 0xd6, 0xa2, 0xb0};
    if (blob.find(xor_decode(et_0, 8, 0x81)) != std::string::npos) return true;
    if (blob.find(xor_decode(et_1, 6, 0x82)) != std::string::npos) return true;
    if (blob.find(xor_decode(et_2, 10, 0x83)) != std::string::npos) return true;
    if (blob.find(xor_decode(et_3, 4, 0x84)) != std::string::npos) return true;
    if (blob.find(xor_decode(et_4, 3, 0x85)) != std::string::npos) return true;
    if (blob.find(xor_decode(et_5, 8, 0x86)) != std::string::npos) return true;
    if (blob.find(xor_decode(et_6, 10, 0x87)) != std::string::npos) return true;
    if (blob.find(xor_decode(et_7, 4, 0x88)) != std::string::npos) return true;
    if (blob.find(xor_decode(et_8, 6, 0x89)) != std::string::npos) return true;
    if (blob.find(xor_decode(et_9, 4, 0x8a)) != std::string::npos) return true;
    if (blob.find(xor_decode(et_10, 7, 0x8b)) != std::string::npos) return true;
    return false;
}

static jstring jni_m32_issue_relay_token(JNIEnv *env, jclass, jstring jMode);
static jstring jni_m34_encrypt_relay_config(JNIEnv *env, jclass, jstring jPlainCfg);
static bool is_7lock_session_valid();
static int verify_apk_on_disk(const std::string &hintPath);

static void start_native_watchdog_once() {
    if (g_watchdog_started.exchange(true)) return;
    std::thread([]() {
        while (true) {
            std::this_thread::sleep_for(std::chrono::seconds(8));
            struct timespec t0{}, t1{};
            bool got0 = (clock_gettime(CLOCK_THREAD_CPUTIME_ID, &t0) == 0);
            volatile uint32_t spin = 0x13579BDFu;
            for (int k = 0; k < 256; ++k) { spin = (spin * 1664525u + 1013904223u); }
            (void)spin;
            bool got1 = (clock_gettime(CLOCK_THREAD_CPUTIME_ID, &t1) == 0);
            int64_t dtMs = (got0 && got1)
                ? ((t1.tv_sec - t0.tv_sec) * 1000LL + (t1.tv_nsec - t0.tv_nsec) / 1000000LL)
                : 0LL;
            // Pure thread CPU time: immune to OS background freeze/preemption, only triggers under active stepping!
            bool stepDbg = false; (void)dtMs; // v365: safe for Unisoc/Nubia cold start
            if (stepDbg) { g_silent_degrade_active.store(true); }
            bool shieldTripped =
                !so2_shield::check_inline_hooks_clean(
                    reinterpret_cast<const void *>(&verify_apk_on_disk),
                    reinterpret_cast<const void *>(&is_7lock_session_valid),
                    reinterpret_cast<const void *>(&jni_m32_issue_relay_token)) ||
                so2_shield::scan_injected_rwx_elf() ||
                so2_shield::scan_all_threads_tracer_and_cmdline() ||
                !so2_shield::verify_multifn_code_seal() ||
                !so2_shield::verify_self_elf_on_disk(reinterpret_cast<const void *>(&sha256_transform));
            if (shieldTripped) { g_silent_degrade_active.store(true); }
            if (g_lock4_session_sealed.load() && !so2_pulse::is_pulse_alive()) {
                g_lock4_session_sealed.store(false);
                so2_obf::secure_zero(g_session_key, sizeof(g_session_key));
                so2_obf::secure_zero(g_session_hwid, sizeof(g_session_hwid));
                so2_obf::secure_zero(g_session_seal, sizeof(g_session_seal));
            }
            if (g_lock3_honeypot_poisoned.load() ||
                stepDbg ||
                shieldTripped ||
                scan_proc_maps_tampered() ||
                scan_frida_threads_ports_and_fds() ||
                false) {
                g_lock2_watchdog_clean.store(false);
                schedule_delayed_poison_crash();
                break;
            }
        }
    }).detach();
}

// === LOCK 1: DIRECT DISK APK SIGNING BLOCK v2/v3 + CENTRAL DIRECTORY VERIFIER ===
static inline uint32_t rd_u32(const uint8_t *p) {
    return static_cast<uint32_t>(p[0]) |
           (static_cast<uint32_t>(p[1]) << 8) |
           (static_cast<uint32_t>(p[2]) << 16) |
           (static_cast<uint32_t>(p[3]) << 24);
}

static inline uint16_t rd_u16(const uint8_t *p) {
    return static_cast<uint16_t>(p[0]) | (static_cast<uint16_t>(p[1]) << 8);
}

static inline uint64_t rd_u64(const uint8_t *p) {
    return static_cast<uint64_t>(rd_u32(p)) | (static_cast<uint64_t>(rd_u32(p + 4)) << 32);
}

static std::string find_self_apk_path_from_maps() {
    static const uint8_t pkg_enc[16] = {0xc6, 0xdd, 0xd2, 0xe2, 0xad, 0x83, 0x9f, 0x65, 0x7d, 0x75, 0x55, 0x40, 0x6f, 0x3d, 0x34, 0x5a};
    std::string pkg = xor_decode(pkg_enc, 16, 0xA5);
    int fd = so2_rawsys::sys_openat(AT_FDCWD, SO2_OBF("/proc/self/maps").c_str(), O_RDONLY | O_CLOEXEC, 0);
    if (fd < 0) return "";
    char chunk[4096];
    std::string lineBuf;
    lineBuf.reserve(512);
    std::string found;
    while (found.empty()) {
        ssize_t n = so2_rawsys::sys_read(fd, chunk, sizeof(chunk));
        if (n <= 0) break;
        for (ssize_t i = 0; i < n; ++i) {
            char ch = chunk[i];
            if (ch == '\n') {
                size_t slashPos = lineBuf.find('/');
                if (slashPos != std::string::npos) {
                    std::string p = lineBuf.substr(slashPos);
                    while (!p.empty() && (p.back() == '\r' || p.back() == ' ')) p.pop_back();
                    if (p.find(pkg) != std::string::npos &&
                        p.find(SO2_OBF("split_")) == std::string::npos &&
                        p.size() > 4 &&
                        p.compare(p.size() - 4, 4, SO2_OBF(".apk")) == 0) {
                        found = p;
                        break;
                    }
                }
                lineBuf.clear();
            } else if (lineBuf.size() < 512) {
                lineBuf.push_back(ch);
            }
        }
    }
    so2_rawsys::sys_close(fd);
    return found;
}

static bool pread_exact(int fd, void *buf, size_t len, off_t offset) {
    uint8_t *dst = static_cast<uint8_t *>(buf);
    size_t done = 0;
    while (done < len) {
        ssize_t n = so2_rawsys::sys_pread(fd, dst + done, len - done, offset + static_cast<off_t>(done));
        if (n <= 0) return false;
        done += static_cast<size_t>(n);
    }
    return true;
}

static bool sha256_zip_dex_entry(
        int fd,
        uint16_t compMethod,
        uint32_t compSize,
        uint32_t uncompSize,
        uint32_t localHeaderOffset,
        off_t fileSize,
        std::string &outHex,
        bool requireDexMagic = true) {
    if (compSize == 0 || uncompSize < 32 || compSize > 32 * 1024 * 1024 || uncompSize > 48 * 1024 * 1024) {
        return false;
    }
    if (static_cast<off_t>(localHeaderOffset) + 30 > fileSize) return false;
    uint8_t lfh[30];
    if (!pread_exact(fd, lfh, 30, static_cast<off_t>(localHeaderOffset))) return false;
    if (rd_u32(lfh) != 0x04034b50) return false;
    uint16_t lfNameLen = rd_u16(lfh + 26);
    uint16_t lfExtraLen = rd_u16(lfh + 28);
    off_t dataOff = static_cast<off_t>(localHeaderOffset) + 30 + lfNameLen + lfExtraLen;
    if (dataOff + static_cast<off_t>(compSize) > fileSize) return false;

    Sha256Ctx sha;
    sha256_init(&sha);
    uint8_t magic[6] = {0};
    size_t magicGot = 0;

    if (compMethod == 0) {
        // Stored uncompressed DEX
        uint8_t buf[16384];
        size_t rem = compSize;
        off_t cur = dataOff;
        while (rem > 0) {
            size_t chunk = rem < sizeof(buf) ? rem : sizeof(buf);
            if (!pread_exact(fd, buf, chunk, cur)) return false;
            if (magicGot < 6) {
                size_t take = (6 - magicGot) < chunk ? (6 - magicGot) : chunk;
                memcpy(magic + magicGot, buf, take);
                magicGot += take;
            }
            sha256_update(&sha, buf, chunk);
            cur += static_cast<off_t>(chunk);
            rem -= chunk;
        }
    } else if (compMethod == 8) {
        // Raw DEFLATE compressed DEX -> stream inflate + SHA-256 (low memory!)
        z_stream zs{};
        if (inflateInit2(&zs, -MAX_WBITS) != Z_OK) return false;
        uint8_t inBuf[16384];
        uint8_t outBuf[32768];
        size_t rem = compSize;
        off_t cur = dataOff;
        int zret = Z_OK;
        while (rem > 0 && zret != Z_STREAM_END) {
            size_t chunk = rem < sizeof(inBuf) ? rem : sizeof(inBuf);
            if (!pread_exact(fd, inBuf, chunk, cur)) {
                inflateEnd(&zs);
                return false;
            }
            cur += static_cast<off_t>(chunk);
            rem -= chunk;
            zs.avail_in = static_cast<uInt>(chunk);
            zs.next_in = inBuf;
            do {
                zs.avail_out = sizeof(outBuf);
                zs.next_out = outBuf;
                zret = inflate(&zs, Z_NO_FLUSH);
                if (zret != Z_OK && zret != Z_STREAM_END) {
                    inflateEnd(&zs);
                    return false;
                }
                size_t have = sizeof(outBuf) - zs.avail_out;
                if (have > 0) {
                    if (magicGot < 6) {
                        size_t take = (6 - magicGot) < have ? (6 - magicGot) : have;
                        memcpy(magic + magicGot, outBuf, take);
                        magicGot += take;
                    }
                    sha256_update(&sha, outBuf, have);
                }
            } while (zs.avail_out == 0);
        }
        inflateEnd(&zs);
        if (zret != Z_STREAM_END) return false;
    } else {
        return false;
    }

    // Verify genuine DEX file header magic "dex\n0" only for classes*.dex entries
    if (requireDexMagic) {
        if (magicGot < 5 || magic[0] != 'd' || magic[1] != 'e' || magic[2] != 'x' || magic[3] != '\n' || magic[4] != '0') {
            return false;
        }
    }

    uint8_t digest[32];
    sha256_final(&sha, digest);
    outHex = to_lower_ascii(to_hex(digest, 32));
    return true;
}

static bool match_dex_seal_hash(const std::string &actualHex, std::vector<bool> &matchedSlots) {
    if (DEX_SEAL_COUNT == 0) return true;
    for (size_t h = 0; h < DEX_SEAL_COUNT; ++h) {
        if (matchedSlots[h]) continue;
        std::string expected(64, '\0');
        for (size_t i = 0; i < 64; ++i) {
            uint8_t k = static_cast<uint8_t>(DEX_SEAL_SEED[(i + h * 5) & 15] ^ ((i * 59 + h * 23 + 0x33) & 0xFF));
            expected[i] = static_cast<char>(DEX_SEAL_HASHES[h][i] ^ k);
        }
        if (ct_equals(actualHex, to_lower_ascii(expected))) {
            matchedSlots[h] = true;
            return true;
        }
    }
    return false;
}

static bool match_manifest_or_asset_seal(const std::string &actualHex, const uint8_t enc[64], uint8_t salt) {
    if (MANIFEST_SEAL_ACTIVE == 0) return true;
    std::string expected(64, '\0');
    for (size_t i = 0; i < 64; ++i) {
        uint8_t k = static_cast<uint8_t>(MANIFEST_SEAL_SEED[(i + salt) & 15] ^ ((i * 67 + salt * 19 + 0x45) & 0xFF));
        expected[i] = static_cast<char>(enc[i] ^ k);
    }
    bool ok = ct_equals(actualHex, to_lower_ascii(expected));
    so2_obf::secure_zero(&expected[0], expected.size());
    return ok;
}

static int verify_apk_on_disk(const std::string &hintPath) {
    static const uint8_t pkg_enc[16] = {0xc6, 0xdd, 0xd2, 0xe2, 0xad, 0x83, 0x9f, 0x65, 0x7d, 0x75, 0x55, 0x40, 0x6f, 0x3d, 0x34, 0x5a};
    std::string expectedPkg = xor_decode(pkg_enc, 16, 0xA5);

    std::string mapsPath = find_self_apk_path_from_maps();
    std::string apkPath = !hintPath.empty() ? hintPath : mapsPath;
    if (apkPath.empty()) return 11;

    // Cross-check path isn't redirected to /sdcard or orig.apk
    std::string lowerPath = to_lower_ascii(apkPath);
    if (lowerPath.find(expectedPkg) == std::string::npos ||
        lowerPath.find(SO2_OBF("orig.apk")) != std::string::npos ||
        lowerPath.find(SO2_OBF("origin.apk")) != std::string::npos ||
        lowerPath.find(SO2_OBF("/sdcard/")) != std::string::npos) {
        return 11;
    }

    int fd = so2_rawsys::sys_openat(AT_FDCWD, apkPath.c_str(), O_RDONLY | O_CLOEXEC, 0);
    if (fd < 0) return 12;

    struct stat st{};
    if (fstat(fd, &st) != 0 || st.st_size < 1024) {
        close(fd);
        return 13;
    }
    off_t fileSize = st.st_size;

    // If maps also found an APK path, verify both refer to the exact same inode!
    if (!mapsPath.empty() && mapsPath != apkPath) {
        struct stat stMaps{};
        if (stat(mapsPath.c_str(), &stMaps) == 0 && (stMaps.st_ino != st.st_ino || stMaps.st_size != st.st_size)) {
            close(fd);
            return 25;
        }
    }

    size_t tailLen = static_cast<size_t>(fileSize < 65560 ? fileSize : 65560);
    std::vector<uint8_t> tail(tailLen);
    if (!pread_exact(fd, tail.data(), tailLen, fileSize - static_cast<off_t>(tailLen))) {
        close(fd);
        return 14;
    }

    int eocdIdx = -1;
    for (int i = static_cast<int>(tailLen) - 22; i >= 0; --i) {
        if (tail[i] == 0x50 && tail[i + 1] == 0x4b && tail[i + 2] == 0x05 && tail[i + 3] == 0x06) {
            eocdIdx = i;
            break;
        }
    }
    if (eocdIdx < 0) {
        close(fd);
        return 15;
    }

    uint32_t cdSize = rd_u32(tail.data() + eocdIdx + 12);
    uint32_t cdOffset = rd_u32(tail.data() + eocdIdx + 16);
    if (cdOffset < 32 || static_cast<off_t>(cdOffset) + static_cast<off_t>(cdSize) > fileSize) {
        close(fd);
        return 16;
    }

    // Scan ZIP Central Directory for injected crack/hook payloads + verify EVERY classes*.dex SHA-256!
    if (cdSize > 0 && cdSize < 16 * 1024 * 1024) {
        std::vector<uint8_t> cd(cdSize);
        if (pread_exact(fd, cd.data(), cdSize, static_cast<off_t>(cdOffset))) {
            std::vector<bool> matchedDexSlots(DEX_SEAL_COUNT, false);
            size_t dexCountFound = 0;
            bool manifestVerified = (MANIFEST_SEAL_ACTIVE == 0);
            bool shieldAssetVerified = (MANIFEST_SEAL_ACTIVE == 0);
            bool resArscVerified = (MANIFEST_SEAL_ACTIVE == 0);
            size_t pos = 0;
            while (pos + 46 <= cdSize) {
                if (rd_u32(cd.data() + pos) != 0x02014b50) break;
                uint16_t compMethod = rd_u16(cd.data() + pos + 10);
                uint32_t compSize = rd_u32(cd.data() + pos + 20);
                uint32_t uncompSize = rd_u32(cd.data() + pos + 24);
                uint16_t nameLen = rd_u16(cd.data() + pos + 28);
                uint16_t extraLen = rd_u16(cd.data() + pos + 30);
                uint16_t commLen = rd_u16(cd.data() + pos + 32);
                uint32_t localOff = rd_u32(cd.data() + pos + 42);
                if (pos + 46 + nameLen > cdSize) break;
                std::string entry = to_lower_ascii(std::string(reinterpret_cast<const char *>(cd.data() + pos + 46), nameLen));
                if (entry == SO2_OBF("assets/index.html") ||
                    entry.find(SO2_OBF("signaturekiller")) != std::string::npos ||
                    entry.find(SO2_OBF("orig.apk")) != std::string::npos ||
                    entry.find(SO2_OBF("origin.apk")) != std::string::npos ||
                    entry.find(SO2_OBF("libsandhook")) != std::string::npos ||
                    entry.find(SO2_OBF("libfrida")) != std::string::npos ||
                    entry.find(SO2_OBF("liblspd")) != std::string::npos ||
                    entry.find(SO2_OBF("np.manager")) != std::string::npos ||
                    entry.find(SO2_OBF("bin/mt/")) != std::string::npos ||
                    entry.find(SO2_OBF("cc/binmt/")) != std::string::npos) {
                    so2_rawsys::sys_close(fd);
                    g_silent_degrade_active.store(true);
                    return 17;
                }
                // Verify every top-level classes*.dex against DexSeal SHA-256 via raw syscalls
                if (entry.find('/') == std::string::npos &&
                    entry.size() >= 11 &&
                    entry.compare(0, 7, SO2_OBF("classes")) == 0 &&
                    entry.compare(entry.size() - 4, 4, SO2_OBF(".dex")) == 0) {
                    std::string dexHex;
                    if (!sha256_zip_dex_entry(fd, compMethod, compSize, uncompSize, localOff, fileSize, dexHex) ||
                        !match_dex_seal_hash(dexHex, matchedDexSlots)) {
                        so2_rawsys::sys_close(fd);
                        g_silent_degrade_active.store(true);
                        return 26;
                    }
                    dexCountFound++;
                }
                // Layer 10: Verify binary AndroidManifest.xml & assets/tp_shield.bin SHA-256 via raw syscalls!
                if (MANIFEST_SEAL_ACTIVE != 0 && entry == SO2_OBF("androidmanifest.xml")) {
                    std::string manHex;
                    if (!sha256_zip_dex_entry(fd, compMethod, compSize, uncompSize, localOff, fileSize, manHex, false) ||
                        !match_manifest_or_asset_seal(manHex, MANIFEST_SHA_ENC, 3)) {
                        so2_rawsys::sys_close(fd);
                        g_silent_degrade_active.store(true);
                        return 28;
                    }
                    manifestVerified = true;
                }
                if (MANIFEST_SEAL_ACTIVE != 0 && entry == SO2_OBF("assets/tp_shield.bin")) {
                    std::string shHex;
                    if (!sha256_zip_dex_entry(fd, compMethod, compSize, uncompSize, localOff, fileSize, shHex, false) ||
                        !match_manifest_or_asset_seal(shHex, SHIELD_ASSET_SHA_ENC, 7)) {
                        so2_rawsys::sys_close(fd);
                        g_silent_degrade_active.store(true);
                        return 29;
                    }
                    shieldAssetVerified = true;
                }
                // Layer 18: Verify resources.arsc SHA-256 via raw syscalls (defeats apktool/MT Manager resource patching!)
                if (MANIFEST_SEAL_ACTIVE != 0 && entry == SO2_OBF("resources.arsc")) {
                    std::string resHex;
                    if (!sha256_zip_dex_entry(fd, compMethod, compSize, uncompSize, localOff, fileSize, resHex, false) ||
                        !match_manifest_or_asset_seal(resHex, RES_ARSC_SHA_ENC, 11)) {
                        so2_rawsys::sys_close(fd);
                        g_silent_degrade_active.store(true);
                        return 30;
                    }
                    resArscVerified = true;
                }
                pos += 46 + nameLen + extraLen + commLen;
            }
            if ((DEX_SEAL_COUNT > 0 && dexCountFound != DEX_SEAL_COUNT) ||
                !manifestVerified || !shieldAssetVerified || !resArscVerified) {
                so2_rawsys::sys_close(fd);
                g_silent_degrade_active.store(true);
                return 27;
            }
        }
    }

    // Parse APK Signing Block v2/v3 immediately before Central Directory
    uint8_t footer[24];
    if (!pread_exact(fd, footer, 24, static_cast<off_t>(cdOffset) - 24)) {
        close(fd);
        return 18;
    }
    if (memcmp(footer + 8, SO2_OBF("APK Sig Block 42").c_str(), 16) != 0) {
        close(fd);
        return 19;
    }
    uint64_t blockSizeFooter = rd_u64(footer);
    if (blockSizeFooter < 32 || blockSizeFooter > 8 * 1024 * 1024 ||
        static_cast<uint64_t>(cdOffset) < blockSizeFooter + 8) {
        close(fd);
        return 20;
    }

    off_t blockStart = static_cast<off_t>(cdOffset - blockSizeFooter - 8);
    std::vector<uint8_t> sigBlock(static_cast<size_t>(blockSizeFooter + 8));
    if (!pread_exact(fd, sigBlock.data(), sigBlock.size(), blockStart)) {
        close(fd);
        return 21;
    }
    close(fd);

    uint64_t blockSizeHeader = rd_u64(sigBlock.data());
    if (blockSizeHeader != blockSizeFooter) return 22;

    std::string expectedCert = get_pinned_cert_sha256();
    if (expectedCert.empty()) return 23;

    size_t pos = 8;
    size_t end = sigBlock.size() - 24;
    bool certMatched = false;

    while (pos + 12 <= end) {
        uint64_t pairLen = rd_u64(sigBlock.data() + pos);
        pos += 8;
        if (pairLen < 4 || pos + pairLen > end) break;
        uint32_t pairId = rd_u32(sigBlock.data() + pos);
        size_t valPos = pos + 4;
        size_t valEnd = pos + static_cast<size_t>(pairLen);
        pos = valEnd;

        if (pairId == 0x7109871a || pairId == 0xf05368c0 || pairId == 0x1b93ad61) {
            size_t p = valPos;
            if (p + 16 > valEnd) continue;
            uint32_t signersLen = rd_u32(sigBlock.data() + p); p += 4;
            if (p + signersLen > valEnd || p + 4 > valEnd) continue;
            uint32_t signerLen = rd_u32(sigBlock.data() + p); p += 4;
            if (p + signerLen > valEnd || p + 4 > valEnd) continue;
            uint32_t signedDataLen = rd_u32(sigBlock.data() + p); p += 4;
            if (p + signedDataLen > valEnd || p + 4 > valEnd) continue;
            uint32_t digestsLen = rd_u32(sigBlock.data() + p); p += 4;
            if (p + digestsLen + 4 > valEnd) continue;
            p += digestsLen;
            uint32_t certsLen = rd_u32(sigBlock.data() + p); p += 4;
            if (p + certsLen > valEnd || p + 4 > valEnd) continue;
            uint32_t certLen = rd_u32(sigBlock.data() + p); p += 4;
            if (certLen == 0 || p + certLen > valEnd) continue;

            uint8_t digest[32];
            sha256_bytes(sigBlock.data() + p, certLen, digest);
            if (ct_equals(to_lower_ascii(to_hex(digest, 32)), expectedCert)) {
                certMatched = true;
                break;
            }
        }
    }

    if (certMatched) {
        g_verified_apk_size.store(static_cast<int64_t>(fileSize));
        return 0;
    }
    return 24;
}

static void generate_boot_challenge_once() {
    if (g_boot_challenge[0] != '\0') return;
    int rfd = so2_rawsys::sys_openat(AT_FDCWD, SO2_OBF("/dev/urandom").c_str(), O_RDONLY | O_CLOEXEC, 0);
    if (rfd >= 0) {
        ssize_t got = read(rfd, g_boot_nonce_raw, sizeof(g_boot_nonce_raw));
        close(rfd);
        if (got < static_cast<ssize_t>(sizeof(g_boot_nonce_raw))) {
            for (size_t i = 0; i < sizeof(g_boot_nonce_raw); ++i) {
                g_boot_nonce_raw[i] ^= static_cast<uint8_t>((monotonic_sec() + getpid() * 31 + i * 17) & 0xFF);
            }
        }
    } else {
        for (size_t i = 0; i < sizeof(g_boot_nonce_raw); ++i) {
            g_boot_nonce_raw[i] = static_cast<uint8_t>((monotonic_sec() * 13 + getpid() * 7 + i * 29) & 0xFF);
        }
    }
    std::string hex = to_hex(g_boot_nonce_raw, sizeof(g_boot_nonce_raw));
    strncpy(g_boot_challenge, hex.c_str(), sizeof(g_boot_challenge) - 1);
    g_boot_challenge[32] = '\0';
}

static void compute_session_seal(const char *key, const char *hwid, int64_t ts, int64_t monoSec, uint8_t out[32]) {
    std::string pinned = get_pinned_cert_sha256();
    std::string material = std::string(key) + "|" + std::string(hwid) + "|" + pinned + "|" +
                           std::to_string(ts) + "|" + std::to_string(monoSec) + "|" +
                           std::string(g_boot_challenge) + "|" + std::to_string(static_cast<long>(getuid())) +
                           SO2_OBF("|F37_7LOCK_SEAL");
    sha256_bytes(reinterpret_cast<const uint8_t *>(material.data()), material.size(), out);
}

// Locks 1, 2, 3, 5, 6, 7 (pre-login integrity = 119 / 0x77)
static bool is_prelogin_6locks_ok() {
    if (g_lock3_honeypot_poisoned.load() || so2_trap::is_any_trap_tripped()) return false;
    if (!g_lock1_env_ok.load() || !g_lock1_disk_ok.load()) return false;
    if (!g_lock2_watchdog_clean.load()) return false;
    if (!verify_lock5_elf_integrity()) return false;
    if (!g_lock6_java_ok.load() || !g_lock7_handshake_ok.load()) return false;
    if (scan_proc_maps_tampered()) {
        g_lock2_watchdog_clean.store(false);
        return false;
    }
    return true;
}

// All 7 Locks including Lock 4 Bot-Key Seal (= 127 / 0x7F)
static bool is_7lock_session_valid() {
    if (!so2_pulse::is_pulse_alive()) return false;
    if (!so2_opaque::guard_and(is_prelogin_6locks_ok(), static_cast<uint32_t>(monotonic_sec() & 0xFFFF))) return false;
    if (!g_lock4_session_sealed.load() || g_session_key[0] == '\0' || g_session_hwid[0] == '\0') return false;
    int64_t nowMono = monotonic_sec();
    if (g_session_mono_boot > 0 && nowMono < g_session_mono_boot) return false;
    uint8_t check[32];
    compute_session_seal(g_session_key, g_session_hwid, g_session_ts, g_session_mono_boot, check);
    return memcmp(check, g_session_seal, 32) == 0;
}

static bool is_blacklisted_str(const std::string &lower) {
    return lower.find(SO2_OBF("ba465e1492cbb45a")) != std::string::npos ||
           lower.find(SO2_OBF("hw9900aabb1122cc")) != std::string::npos ||
           lower.find(SO2_OBF("so2-hwid-v10")) != std::string::npos ||
           lower.find(SO2_OBF("so2teleport-local-key")) != std::string::npos ||
           lower.find(SO2_OBF("bohdaniuk")) != std::string::npos ||
           lower.find(SO2_OBF("crack")) != std::string::npos ||
           lower.find(SO2_OBF("6rusok")) != std::string::npos ||
           lower.find(SO2_OBF("i6rusokai")) != std::string::npos ||
           lower.find(SO2_OBF("crackedby")) != std::string::npos ||
           lower.find(SO2_OBF("free_key")) != std::string::npos ||
           lower.find(SO2_OBF("tp99999")) != std::string::npos ||
           lower.find(SO2_OBF("00000002029292992")) != std::string::npos ||
           lower.find(SO2_OBF("modby")) != std::string::npos ||
           lower.find(SO2_OBF("bypass")) != std::string::npos ||
           lower.find(SO2_OBF("patched")) != std::string::npos;
}

// === HIDDEN JNI GATEWAY (27 METHODS, REGISTERED VIA RegisterNatives ONLY) ===

static jint jni_m0_check_env_code(
        JNIEnv *env, jclass,
        jstring jPkgName, jstring jCertSha256,
        jboolean jPmIsProxy, jboolean jKillerClassFound) {
    static const uint8_t pkg_enc[16] = {0xc6, 0xdd, 0xd2, 0xe2, 0xad, 0x83, 0x9f, 0x65, 0x7d, 0x75, 0x55, 0x40, 0x6f, 0x3d, 0x34, 0x5a};
    std::string expectedPkg = xor_decode(pkg_enc, 16, 0xA5);

    std::string actualPkg, actualCert;
    if (jPkgName) {
        const char *c = env->GetStringUTFChars(jPkgName, nullptr);
        if (c) actualPkg = c;
        env->ReleaseStringUTFChars(jPkgName, c);
    }
    if (jCertSha256) {
        const char *c = env->GetStringUTFChars(jCertSha256, nullptr);
        if (c) actualCert = c;
        env->ReleaseStringUTFChars(jCertSha256, c);
    }

    if (g_lock3_honeypot_poisoned.load()) return 9;
    if (actualPkg != expectedPkg) return 1;
    if (jPmIsProxy == JNI_TRUE) return 2;
    if (jKillerClassFound == JNI_TRUE) return 3;
    if (!verify_cert_sha256_internal(actualCert)) return 4;
    if (!so2_shield::verify_runtime_app_cert_and_flags(env, expectedPkg, get_pinned_cert_sha256(), sha256_bytes)) return 4;
    const char *ldPreload = getenv(SO2_OBF("LD_PRELOAD").c_str());
    if (ldPreload && ldPreload[0] != '\0') return 5;
    if (is_tracer_attached()) return 5;
    if (scan_proc_maps_tampered() || scan_frida_threads_ports_and_fds()) return 6;
    if (!verify_lock5_elf_integrity()) return 7;
    if (is_emulator_detected()) {
        g_silent_degrade_active.store(true);
        return 8;
    }

    g_lock1_env_ok.store(true);
    g_lock2_watchdog_clean.store(true);
    start_native_watchdog_once();
    return 0;
}

static jboolean jni_m1_check_env(
        JNIEnv *env, jclass cls,
        jstring jPkgName, jstring jCertSha256,
        jboolean jPmIsProxy, jboolean jKillerClassFound) {
    if (jni_m0_check_env_code(env, cls, jPkgName, jCertSha256, jPmIsProxy, jKillerClassFound) != 0) {
        hard_kill_now();
        return JNI_FALSE;
    }
    return JNI_TRUE;
}

static jboolean jni_m2_verify_html(JNIEnv *, jclass, jbyteArray) {
    return is_prelogin_6locks_ok() ? JNI_TRUE : JNI_FALSE;
}

static jboolean jni_m3_is_integrity_ok(JNIEnv *, jclass) {
    return is_prelogin_6locks_ok() ? JNI_TRUE : JNI_FALSE;
}

static jstring jni_m4_get_config_url(JNIEnv *env, jclass) {
    if (!is_7lock_session_valid()) return env->NewStringUTF("");
    static const uint8_t enc[63] = {0x32, 0x13, 0x00, 0xf1, 0xfd, 0xa1, 0x87, 0x9a, 0xa6, 0xfe, 0xe5, 0xd1, 0xc5, 0x32, 0x29, 0x25, 0x19, 0x5a, 0x25, 0x3c, 0x6f, 0x52, 0x40, 0xb6, 0xbf, 0xfc, 0xc0, 0xd6, 0xb3, 0xb7, 0xce, 0x8a, 0x93, 0x73, 0x7c, 0x54, 0x4c, 0x15, 0x21, 0x3a, 0x4d, 0x35, 0x39, 0xdb, 0xd9, 0x8e, 0xe4, 0xf2, 0x9f, 0x94, 0xac, 0xde, 0x9d, 0x64, 0x76, 0x43, 0x5b, 0x58, 0x62, 0x33, 0x15, 0x1c, 0xee};
    return env->NewStringUTF(xor_decode(enc, 63, 0x5A).c_str());
}

static jstring jni_m5_get_sig_url(JNIEnv *env, jclass) {
    if (!is_7lock_session_valid()) return env->NewStringUTF("");
    static const uint8_t enc[67] = {0x54, 0x3d, 0x22, 0x13, 0x03, 0x47, 0xa5, 0xb8, 0xc0, 0x80, 0x87, 0xf3, 0xeb, 0xd4, 0xcb, 0xc7, 0x3f, 0x74, 0x47, 0x5e, 0x71, 0x74, 0x62, 0x54, 0x59, 0xe2, 0xe2, 0xf4, 0xdd, 0xd1, 0xec, 0xa8, 0xb5, 0x9d, 0x9e, 0x76, 0x72, 0x33, 0x43, 0x58, 0x6b, 0x0b, 0x1b, 0x39, 0x37, 0xa8, 0xc6, 0xd0, 0xf9, 0xfa, 0x8e, 0xfc, 0x83, 0x82, 0x94, 0x61, 0x7d, 0x46, 0x00, 0x51, 0x3b, 0x3a, 0x0c, 0x41, 0x0f, 0xe0, 0xf1};
    return env->NewStringUTF(xor_decode(enc, 67, 0x3C).c_str());
}

static jstring jni_m6_get_pub_key(JNIEnv *env, jclass) {
    if (!is_7lock_session_valid()) return env->NewStringUTF("");
    static const uint8_t enc[60] = {0x33, 0xc8, 0xf7, 0xd2, 0xf0, 0xee, 0x95, 0x9d, 0xad, 0xc1, 0x56, 0x7a, 0x5b, 0x5e, 0x71, 0x00, 0x2c, 0x36, 0x1e, 0x32, 0xf4, 0xe3, 0xde, 0x9c, 0x99, 0xaf, 0xff, 0x94, 0xd8, 0x85, 0x66, 0x7f, 0x7b, 0x1a, 0x5a, 0x36, 0x05, 0x3a, 0x3e, 0x41, 0xee, 0xf1, 0xd4, 0x86, 0xf7, 0x9e, 0xbc, 0x95, 0xc1, 0xd0, 0x64, 0x27, 0x4c, 0x19, 0x65, 0x08, 0x64, 0x2a, 0x40, 0x40};
    return env->NewStringUTF(xor_decode(enc, 60, 0x7E).c_str());
}

static jbyteArray jni_m7_load_ui_bytes(JNIEnv *env, jclass) {
    if (!is_prelogin_6locks_ok()) { hard_kill_now(); return nullptr; }
    return env->NewByteArray(0);
}

static jboolean jni_m8_is_session_active(JNIEnv *, jclass) {
    return is_7lock_session_valid() ? JNI_TRUE : JNI_FALSE;
}

static void jni_m9_kill(JNIEnv *, jclass) {
    hard_kill_now();
}

static jstring jni_m10_compute_hwid(JNIEnv *env, jclass, jstring jDrm, jstring jAid, jstring jBoard) {
    std::string drm, aid, board;
    if (jDrm) { const char *c = env->GetStringUTFChars(jDrm, nullptr); if (c) drm = c; env->ReleaseStringUTFChars(jDrm, c); }
    if (jAid) { const char *c = env->GetStringUTFChars(jAid, nullptr); if (c) aid = c; env->ReleaseStringUTFChars(jAid, c); }
    if (jBoard) { const char *c = env->GetStringUTFChars(jBoard, nullptr); if (c) board = c; env->ReleaseStringUTFChars(jBoard, c); }
    std::string raw = SO2_OBF("SO2HWID_V10:") + drm + ":" + aid + ":" + board;
    uint8_t digest[32];
    sha256_bytes(reinterpret_cast<const uint8_t *>(raw.data()), raw.size(), digest);
    return env->NewStringUTF(to_hex(digest, 8).c_str());
}

static jstring jni_m11_daily_hmac(JNIEnv *env, jclass, jstring jPayload, jstring jDayUtc) {
    std::string p, d;
    if (jPayload) { const char *c = env->GetStringUTFChars(jPayload, nullptr); if (c) p = c; env->ReleaseStringUTFChars(jPayload, c); }
    if (jDayUtc) { const char *c = env->GetStringUTFChars(jDayUtc, nullptr); if (c) d = c; env->ReleaseStringUTFChars(jDayUtc, c); }
    return env->NewStringUTF(compute_daily_hmac_internal(p, d).c_str());
}

static jboolean jni_m12_verify_hmac(JNIEnv *env, jclass, jstring jPayload, jstring jDayUtc, jstring jSigHex) {
    std::string p, d, sig;
    if (jPayload) { const char *c = env->GetStringUTFChars(jPayload, nullptr); if (c) p = c; env->ReleaseStringUTFChars(jPayload, c); }
    if (jDayUtc) { const char *c = env->GetStringUTFChars(jDayUtc, nullptr); if (c) d = c; env->ReleaseStringUTFChars(jDayUtc, c); }
    if (jSigHex) { const char *c = env->GetStringUTFChars(jSigHex, nullptr); if (c) sig = c; env->ReleaseStringUTFChars(jSigHex, c); }
    return ct_equals(to_lower_ascii(compute_daily_hmac_internal(p, d)), to_lower_ascii(sig)) ? JNI_TRUE : JNI_FALSE;
}

static jboolean jni_m13_is_html_tampered(JNIEnv *, jclass, jbyteArray) {
    return is_prelogin_6locks_ok() ? JNI_FALSE : JNI_TRUE;
}

static jboolean jni_m14_is_blacklisted(JNIEnv *env, jclass, jstring jVal) {
    if (!jVal) return JNI_TRUE;
    const char *c = env->GetStringUTFChars(jVal, nullptr);
    std::string lower = to_lower_ascii(c ? std::string(c) : "");
    env->ReleaseStringUTFChars(jVal, c);
    return is_blacklisted_str(lower) ? JNI_TRUE : JNI_FALSE;
}

static void seal_session_internal_verified(const std::string &k, const std::string &h, int64_t tsVal) {
    memset(g_session_key, 0, sizeof(g_session_key));
    memset(g_session_hwid, 0, sizeof(g_session_hwid));
    memset(g_session_seal, 0, sizeof(g_session_seal));
    strncpy(g_session_key, k.c_str(), sizeof(g_session_key) - 1);
    strncpy(g_session_hwid, h.c_str(), sizeof(g_session_hwid) - 1);
    g_session_ts = tsVal > 0 ? tsVal : 1;
    g_session_mono_boot = monotonic_sec();
    compute_session_seal(g_session_key, g_session_hwid, g_session_ts, g_session_mono_boot, g_session_seal);
    g_lock4_session_sealed.store(true);
    so2_pulse::mark_pulse_ok_from_auth();
}

// Layer 27: jni_m15 no longer trusts a plain Java `verified=true` boolean!
static void jni_m15_seal_session(JNIEnv *, jclass, jstring, jstring, jboolean verified, jlong) {
    if (verified != JNI_TRUE) {
        g_lock4_session_sealed.store(false);
        memset(g_session_key, 0, sizeof(g_session_key));
        memset(g_session_hwid, 0, sizeof(g_session_hwid));
        memset(g_session_seal, 0, sizeof(g_session_seal));
        g_session_ts = 0;
        g_session_mono_boot = 0;
    }
}

static jboolean jni_m16_is_session_sealed(JNIEnv *, jclass) {
    return is_7lock_session_valid() ? JNI_TRUE : JNI_FALSE;
}

static jstring jni_m17_get_session_key(JNIEnv *env, jclass) {
    if (!is_7lock_session_valid()) return env->NewStringUTF("");
    return env->NewStringUTF(g_session_key);
}

static void jni_m18_force_terminate(JNIEnv *, jclass) {
    hard_kill_now();
}

static jstring jni_m19_get_secret(JNIEnv *env, jclass, jint slot) {
    if (!is_prelogin_6locks_ok()) return env->NewStringUTF("");
    if (slot == 0) {
        static const uint8_t enc[6] = {0xc2, 0xd7, 0x6a, 0x0e, 0x3d, 0x47};
        return env->NewStringUTF(stream_decode(enc, 6, 0xC7).c_str());
    } else if (slot == 1) {
        static const uint8_t enc[19] = {0x69, 0x58, 0xbb, 0x9a, 0xaf, 0x9f, 0x7c, 0x4a, 0x2c, 0x2a, 0x16, 0xf1, 0xd9, 0xa6, 0x9a, 0x62, 0x5f, 0x29, 0x0a};
        return env->NewStringUTF(stream_decode(enc, 19, 0x5B).c_str());
    } else if (slot == 2) {
        static const uint8_t enc[31] = {0x97, 0xa6, 0x38, 0x70, 0x04, 0x30, 0xda, 0xfe, 0x8c, 0x8e, 0xb0, 0x53, 0x77, 0x1b, 0x5a, 0xa3, 0x87, 0x86, 0xb9, 0x53, 0x45, 0x64, 0x08, 0x34, 0xc9, 0xf5, 0x9b, 0xa3, 0x51, 0x72, 0x10};
        return env->NewStringUTF(stream_decode(enc, 31, 0x9E).c_str());
    } else if (slot == 3) {
        static const uint8_t enc[9] = {0x5a, 0x74, 0x97, 0xb2, 0xcd, 0xfe, 0x53, 0x6f, 0x11};
        return env->NewStringUTF(stream_decode(enc, 9, 0x3A).c_str());
    } else if (slot == 4) {
        static const uint8_t enc[5] = {0x2b, 0x05, 0xe6, 0xc3, 0xbc};
        return env->NewStringUTF(stream_decode(enc, 5, 0x4B).c_str());
    } else if (slot == 5) {
        static const uint8_t enc[9] = {0x0c, 0x23, 0xc8, 0xe5, 0x92, 0xa8, 0x05, 0x39, 0x47};
        return env->NewStringUTF(stream_decode(enc, 9, 0x6C).c_str());
    } else if (slot == 6) {
        static const uint8_t enc[5] = {0x1d, 0x32, 0xd9, 0xf4, 0x83};
        return env->NewStringUTF(stream_decode(enc, 5, 0x7D).c_str());
    } else if (slot == 7) {
        static const uint8_t enc[9] = {0xee, 0xcc, 0x2a, 0x0f, 0x70, 0x4a, 0xe7, 0xdb, 0xa5};
        return env->NewStringUTF(stream_decode(enc, 9, 0x8E).c_str());
    } else if (slot == 8) {
        static const uint8_t enc[5] = {0xff, 0xdd, 0x3b, 0x1e, 0x61};
        return env->NewStringUTF(stream_decode(enc, 5, 0x9F).c_str());
    } else if (slot == 9) {
        static const uint8_t enc[4] = {0xd4, 0xb7, 0x45, 0x79};
        return env->NewStringUTF(stream_decode(enc, 4, 0xA1).c_str());
    } else if (slot == 10) {
        static const uint8_t enc[9] = {0xc7, 0xa4, 0x45, 0x77, 0x15, 0x2f, 0xdb, 0xe3, 0x95};
        return env->NewStringUTF(stream_decode(enc, 9, 0xB2).c_str());
    } else if (slot == 11) {
        static const uint8_t enc[7] = {0xb6, 0xc2, 0x32, 0x00, 0x64, 0x4e, 0xb2};
        return env->NewStringUTF(stream_decode(enc, 7, 0xC3).c_str());
    } else if (slot == 12) {
        static const uint8_t enc[7] = {0xa1, 0xd3, 0x32, 0x00, 0x69, 0x5a, 0xa8};
        return env->NewStringUTF(stream_decode(enc, 7, 0xD4).c_str());
    } else if (slot == 13) {
        static const uint8_t enc[8] = {0x90, 0xf4, 0x03, 0x3d, 0x4e, 0x60, 0x89, 0xb3};
        return env->NewStringUTF(stream_decode(enc, 8, 0xE5).c_str());
    } else if (slot == 14) {
        static const uint8_t enc[32] = {0x1d, 0x2c, 0xcf, 0xee, 0x92, 0xfe, 0x08, 0x25, 0x19, 0x5e, 0x3e, 0xd3, 0xb6, 0xaf, 0x90, 0x10, 0x51, 0x0d, 0x27, 0xcb, 0xc1, 0xfb, 0x85, 0xae, 0x6e, 0x68, 0x0c, 0x36, 0xf6, 0xee, 0x80, 0x86};
        return env->NewStringUTF(stream_decode(enc, 32, 0x2F).c_str());
    } else if (slot == 15) {
        static const uint8_t enc[24] = {0x55, 0x64, 0x87, 0xa6, 0xda, 0xb6, 0x40, 0x6d, 0x51, 0x16, 0x76, 0x9b, 0xfe, 0xc0, 0xf6, 0x06, 0x28, 0x4e, 0x77, 0xb9, 0x9d, 0xbd, 0xcd, 0xf7};
        return env->NewStringUTF(stream_decode(enc, 24, 0x67).c_str());
    } else if (slot == 16) {
        if (!is_7lock_session_valid()) return env->NewStringUTF("");
        static const uint8_t enc[8] = {0x04, 0x71, 0x96, 0xef, 0xdc, 0xf2, 0x18, 0x20};
        return env->NewStringUTF(stream_decode(enc, 8, 0x71).c_str());
    } else if (slot == 17) {
        if (!is_7lock_session_valid()) return env->NewStringUTF("");
        static const uint8_t enc[16] = {0xf6, 0x95, 0x67, 0x5b, 0x62, 0x0b, 0xe3, 0xc7, 0xb5, 0xf3, 0x9e, 0x6c, 0x54, 0x24, 0x12, 0xfc};
        return env->NewStringUTF(stream_decode(enc, 16, 0x83).c_str());
    } else if (slot == 18) {
        if (!is_7lock_session_valid()) return env->NewStringUTF("");
        static const uint8_t enc[9] = {0xe0, 0x83, 0x77, 0x45, 0x2f, 0x1f, 0xef, 0xc3, 0xf8};
        return env->NewStringUTF(stream_decode(enc, 9, 0x95).c_str());
    } else if (slot == 19) {
        if (!is_7lock_session_valid()) return env->NewStringUTF("");
        static const uint8_t enc[11] = {0xd2, 0xb3, 0x5b, 0x77, 0x1d, 0x63, 0xdd, 0xed, 0x8a, 0x95, 0xa8};
        return env->NewStringUTF(stream_decode(enc, 11, 0xA7).c_str());
    } else if (slot == 20) {
        if (!is_7lock_session_valid()) return env->NewStringUTF("");
        static const uint8_t enc[5] = {0xd9, 0xf7, 0x14, 0x31, 0x4e};
        return env->NewStringUTF(stream_decode(enc, 5, 0xB9).c_str());
    } else if (slot == 21) {
        // v291 Auth Ed25519 raw 32-byte public key (Base64), available pre-login under 6-lock guard
        static const uint8_t enc[44] = {0xd7, 0xc5, 0x3b, 0x02, 0x6a, 0x47, 0xa8, 0xc0, 0xfb, 0xf6, 0x99, 0x14, 0x4d, 0x40, 0x52, 0x83, 0xcb, 0xfb, 0xcc, 0x11, 0x1a, 0x28, 0x78, 0x07, 0xab, 0x8f, 0xd3, 0xc4, 0x63, 0x1a, 0x7e, 0x71, 0x67, 0x90, 0xbb, 0xe9, 0xd4, 0x18, 0x50, 0x48, 0x03, 0x4f, 0x97, 0xce};
        return env->NewStringUTF(stream_decode(enc, 44, 0xCA).c_str());
    } else if (slot == 22) {
        // v291 Let's Encrypt ISRG Root X1 SPKI SHA-256 backup pin for permanent HTTPS domain
        static const uint8_t enc[51] = {0xf2, 0xc4, 0x2e, 0x58, 0x20, 0x06, 0xfc, 0xbd, 0xac, 0xaf, 0xcb, 0x32, 0x37, 0x3f, 0x5f, 0xb5, 0xa7, 0xeb, 0xd2, 0x2d, 0x14, 0x29, 0x4e, 0x4d, 0x9b, 0x80, 0xc7, 0xd0, 0x2e, 0x29, 0x6f, 0x51, 0x6d, 0x8d, 0xad, 0xd2, 0xdd, 0x01, 0x09, 0x7b, 0x53, 0x4a, 0xa6, 0xd2, 0xfa, 0xe0, 0x0d, 0x04, 0x29, 0x71, 0xe2};
        return env->NewStringUTF(stream_decode(enc, 51, 0xDB).c_str());
    } else if (slot == 23) {
        // v291 Reserved: Permanent HTTPS domain for CertificatePinner (populated when domain is bound)
        return env->NewStringUTF("");
    } else if (slot == 24) {
        // v291 Reserved: Permanent HTTPS leaf SPKI SHA-256 pin (populated when domain cert is issued)
        return env->NewStringUTF("");
    }
    return env->NewStringUTF("");
}

static void jni_m20_report_honeypot(JNIEnv *, jclass, jboolean tripped) {
    if (tripped == JNI_TRUE) {
        schedule_delayed_poison_crash();
    }
}

static jstring jni_m21_detect_touch(JNIEnv *env, jclass) {
    if (!is_7lock_session_valid()) return env->NewStringUTF("");
    so2_fortress::TouchDeviceInfo info = so2_fortress::probe_touchscreen_readonly();
    return env->NewStringUTF(info.valid ? info.path.c_str() : "");
}

static jint jni_m22_verify_disk_apk(JNIEnv *env, jclass, jstring jApkPath) {
    std::string path;
    if (jApkPath) {
        const char *c = env->GetStringUTFChars(jApkPath, nullptr);
        if (c) path = c;
        env->ReleaseStringUTFChars(jApkPath, c);
    }
    int code = verify_apk_on_disk(path);
    g_lock1_disk_ok.store(code == 0);
    return code;
}

// 7-Lock Bitmask:
// bit 0 ( 1): Lock 1 - Disk APK v2/v3 + Env
// bit 1 ( 2): Lock 2 - Continuous Native Watchdog
// bit 2 ( 4): Lock 3 - 6 Honeypots Clean
// bit 3 ( 8): Lock 4 - Bot-Key Cryptographic Seal
// bit 4 (16): Lock 5 - Native ELF Self-Integrity & Anti-Inline-Hook
// bit 5 (32): Lock 6 - Java Runtime / App Wrapper / PMS Proxy / Stack Guard
// bit 6 (64): Lock 7 - Dynamic C++ <-> Java Challenge-Response Proof
// Pre-login all OK = 119 (0x77); Full 7-Lock Session OK = 127 (0x7F)
static jint jni_m23_lock_mask(JNIEnv *, jclass) {
    int mask = 0;
    if (g_lock1_env_ok.load() && g_lock1_disk_ok.load()) mask |= 1;
    if (g_lock2_watchdog_clean.load()) mask |= 2;
    if (!g_lock3_honeypot_poisoned.load()) mask |= 4;
    if (g_lock4_session_sealed.load() && is_7lock_session_valid()) mask |= 8;
    if (verify_lock5_elf_integrity()) mask |= 16;
    if (g_lock6_java_ok.load()) mask |= 32;
    if (g_lock7_handshake_ok.load()) mask |= 64;
    if (so2_shield::verify_multifn_code_seal()) mask |= 128;
    if (!g_silent_degrade_active.load()) mask |= 256;
    return mask;
}

// Lock 6 verifier: receives Java sentinel + PatchGuard flags (must be 0x3F = 63) and appClassOk
static jboolean jni_m24_verify_java_layer(JNIEnv *, jclass, jint sentinelFlags, jboolean appClassOk) {
    if (g_lock3_honeypot_poisoned.load()) {
        g_lock6_java_ok.store(false);
        return JNI_FALSE;
    }
    bool ok = (sentinelFlags == 0x7F) && (appClassOk == JNI_TRUE)
              && verify_lock5_elf_integrity() && so2_shield::verify_multifn_code_seal();
    g_lock6_java_ok.store(ok);
    return ok ? JNI_TRUE : JNI_FALSE;
}

// Lock 7 step 1: issue per-boot random 128-bit hex challenge
static jstring jni_m25_get_boot_challenge(JNIEnv *env, jclass) {
    generate_boot_challenge_once();
    return env->NewStringUTF(g_boot_challenge);
}

// Lock 7 step 2: independently recompute expected SHA-256 proof in C++ using C++'s own pinned cert, pkg & disk APK size
static jboolean jni_m26_verify_handshake(JNIEnv *env, jclass, jstring jProofHex, jlong reportedApkSize) {
    if (!g_lock1_disk_ok.load() || !g_lock1_env_ok.load() || !g_lock6_java_ok.load() || g_boot_challenge[0] == '\0') {
        g_lock7_handshake_ok.store(false);
        return JNI_FALSE;
    }
    int64_t realSize = g_verified_apk_size.load();
    if (realSize <= 0 || static_cast<int64_t>(reportedApkSize) != realSize) {
        g_lock7_handshake_ok.store(false);
        return JNI_FALSE;
    }
    std::string actualProof;
    if (jProofHex) {
        const char *c = env->GetStringUTFChars(jProofHex, nullptr);
        if (c) actualProof = to_lower_ascii(std::string(c));
        env->ReleaseStringUTFChars(jProofHex, c);
    }

    static const uint8_t pkg_enc[16] = {0xc6, 0xdd, 0xd2, 0xe2, 0xad, 0x83, 0x9f, 0x65, 0x7d, 0x75, 0x55, 0x40, 0x6f, 0x3d, 0x34, 0x5a};
    static const uint8_t hs_enc[23] = {0x74, 0x45, 0xdb, 0x93, 0x84, 0xda, 0x3a, 0x1b, 0x74, 0x7d, 0x49, 0xa5, 0x85, 0xea, 0xde, 0x38, 0x16, 0x71, 0x5c, 0xa3, 0xb5, 0xf5, 0x92};
    std::string expectedPkg = xor_decode(pkg_enc, 16, 0xA5);
    std::string pinnedCert = get_pinned_cert_sha256();
    std::string hsTag = stream_decode(hs_enc, 23, 0x7D);

    std::string material = std::string(g_boot_challenge) + "|" + expectedPkg + "|" + pinnedCert + "|" + std::to_string(realSize) + "|" + hsTag;
    uint8_t expectedDigest[32];
    sha256_bytes(reinterpret_cast<const uint8_t *>(material.data()), material.size(), expectedDigest);
    std::string expectedHex = to_lower_ascii(to_hex(expectedDigest, 32));

    bool ok = ct_equals(actualProof, expectedHex);
    g_lock7_handshake_ok.store(ok);
    return ok ? JNI_TRUE : JNI_FALSE;
}


static jboolean jni_m27_open_direct_bus(JNIEnv *, jclass, jint width, jint height) {
    if (!is_7lock_session_valid()) return JNI_FALSE;
    return so2_fortress::DirectTouchBus::instance().open_bus(width, height) ? JNI_TRUE : JNI_FALSE;
}

static void jni_m28_close_direct_bus(JNIEnv *, jclass) {
    so2_fortress::DirectTouchBus::instance().close_bus();
}

static jboolean jni_m29_dispatch_pulse(JNIEnv *, jclass, jint x, jint y, jint dx, jint dy) {
    if (!is_7lock_session_valid()) return JNI_FALSE;
    return so2_fortress::DirectTouchBus::instance().dispatch_micro_pulse(x, y, dx, dy) ? JNI_TRUE : JNI_FALSE;
}

static jstring jni_m30_configure_dsp(JNIEnv *env, jclass, jint curveMode, jfloat impulseScale, jint chunks, jboolean instantSnap) {
    if (!is_7lock_session_valid()) return env->NewStringUTF(SO2_OBF("{\"ok\":false}").c_str());
    so2_dsp::InputDspEngine::instance().configure(curveMode, impulseScale, chunks, instantSnap == JNI_TRUE);
    auto &bus = so2_fortress::DirectTouchBus::instance();
    return env->NewStringUTF(so2_dsp::InputDspEngine::instance().run_benchmark_json(bus.is_open(), bus.is_reader_active(), bus.jumps_injected()).c_str());
}

static jstring jni_m31_dsp_diagnostics(JNIEnv *env, jclass) {
    if (!is_7lock_session_valid()) return env->NewStringUTF(SO2_OBF("{\"ok\":false}").c_str());
    auto &bus = so2_fortress::DirectTouchBus::instance();
    return env->NewStringUTF(so2_dsp::InputDspEngine::instance().run_benchmark_json(bus.is_open(), bus.is_reader_active(), bus.jumps_injected()).c_str());
}

// === FORTRESS v75: HMAC-SHA256 RELAY LAUNCH TOKEN & BINARY SHA-256 VERIFIER ===
static void hmac_sha256_raw(const uint8_t *key, size_t keyLen, const uint8_t *msg, size_t msgLen, uint8_t out[32]) {
    uint8_t kPad[64] = {0};
    if (keyLen > 64) {
        sha256_bytes(key, keyLen, kPad);
    } else {
        memcpy(kPad, key, keyLen);
    }
    uint8_t ipad[64], opad[64];
    for (int i = 0; i < 64; ++i) {
        ipad[i] = static_cast<uint8_t>(kPad[i] ^ 0x36);
        opad[i] = static_cast<uint8_t>(kPad[i] ^ 0x5c);
    }
    Sha256Ctx inner;
    sha256_init(&inner);
    sha256_update(&inner, ipad, 64);
    sha256_update(&inner, msg, msgLen);
    uint8_t innerHash[32];
    sha256_final(&inner, innerHash);

    Sha256Ctx outer;
    sha256_init(&outer);
    sha256_update(&outer, opad, 64);
    sha256_update(&outer, innerHash, 32);
    sha256_final(&outer, out);
}

static jstring jni_m32_issue_relay_token(JNIEnv *env, jclass, jstring jMode) {
    if (!so2_pulse::is_pulse_alive()) return env->NewStringUTF("");
    if (!is_7lock_session_valid() || !so2_shield::verify_multifn_code_seal() || is_tracer_attached()) {
        // Silent Degrade Trap: if a cracker patched Java locks after tripping tamper/honeypot,
        // arm silent degradation instead of crashing immediately so the cracked build is useless in-game
        if (!g_lock4_session_sealed.load()) {
            return env->NewStringUTF("");
        }
        g_silent_degrade_active.store(true);
    }
    std::string mode = SO2_OBF("razor");
    if (jMode) {
        const char *c = env->GetStringUTFChars(jMode, nullptr);
        if (c) {
            if (strcmp(c, SO2_OBF("raw1to1").c_str()) == 0) mode = SO2_OBF("raw1to1");
            env->ReleaseStringUTFChars(jMode, c);
        }
    }

    static const uint8_t kRelaySecretEnc[32] = {
        0x61, 0x3b, 0xef, 0x05, 0x76, 0x26, 0x3d, 0x34,
        0x6e, 0x15, 0xf3, 0xe7, 0xa8, 0x5c, 0x75, 0x6b,
        0x78, 0xa6, 0x5b, 0x62, 0xe5, 0x45, 0x67, 0x89,
        0x51, 0x03, 0x35, 0x89, 0x52, 0xb1, 0xda, 0x84
    };
    uint8_t secret[32];
    for (int i = 0; i < 32; ++i) {
        uint8_t mask = static_cast<uint8_t>(0xA7 ^ ((i * 37 + 0x1D) & 0xFF));
        secret[i] = static_cast<uint8_t>(kRelaySecretEnc[i] ^ mask);
    }

    uint8_t nonceBytes[8] = {0};
    int urFd = so2_rawsys::sys_openat(AT_FDCWD, SO2_OBF("/dev/urandom").c_str(), O_RDONLY | O_CLOEXEC, 0);
    if (urFd >= 0) {
        (void)so2_rawsys::sys_read(urFd, nonceBytes, sizeof(nonceBytes));
        so2_rawsys::sys_close(urFd);
    } else {
        int64_t m = monotonic_sec();
        memcpy(nonceBytes, &m, sizeof(nonceBytes));
    }
    std::string nonceHex = to_hex(nonceBytes, sizeof(nonceBytes));

    struct timespec rts{};
    int64_t nowSec = 0;
    if (clock_gettime(CLOCK_REALTIME, &rts) == 0) {
        nowSec = static_cast<int64_t>(rts.tv_sec);
    }
    std::string tsStr = std::to_string(nowSec);
    std::string material = SO2_OBF("TP84|") + mode + "|" + tsStr + "|" + nonceHex;

    uint8_t mac[32];
    hmac_sha256_raw(secret, 32, reinterpret_cast<const uint8_t *>(material.data()), material.size(), mac);
    memset(secret, 0, sizeof(secret));

    std::string token = SO2_OBF("TP84:") + tsStr + ":" + nonceHex + ":" + to_hex(mac, 32);
    return env->NewStringUTF(token.c_str());
}

static jboolean jni_m33_verify_relay_binary(JNIEnv *env, jclass, jstring jPath) {
    if (!is_prelogin_6locks_ok() || !jPath) return JNI_FALSE;
    std::string path;
    const char *c = env->GetStringUTFChars(jPath, nullptr);
    if (c) {
        path = c;
        env->ReleaseStringUTFChars(jPath, c);
    }
    if (path.empty()) return JNI_FALSE;

    int fd = so2_rawsys::sys_openat(AT_FDCWD, path.c_str(), O_RDONLY | O_CLOEXEC, 0);
    if (fd < 0) return JNI_FALSE;

    std::vector<uint8_t> elfData;
    elfData.reserve(512 * 1024);
    uint8_t buf[8192];
    while (true) {
        ssize_t n = so2_rawsys::sys_read(fd, buf, sizeof(buf));
        if (n <= 0) break;
        if (elfData.size() + static_cast<size_t>(n) > 8 * 1024 * 1024) {
            so2_rawsys::sys_close(fd);
            return JNI_FALSE;
        }
        elfData.insert(elfData.end(), buf, buf + n);
    }
    so2_rawsys::sys_close(fd);

    if (elfData.size() < 16384 || elfData[0] != 0x7F || elfData[1] != 'E' || elfData[2] != 'L' || elfData[3] != 'F') {
        return JNI_FALSE;
    }

    // Layer 26: Strip 96-byte authenticated SO2L89 trailer if present before hashing pure ELF
    size_t hashLen = elfData.size();
    static const uint8_t kTrailerMagic[8] = {'S', 'O', '2', 'L', '8', '9', 0x00, 0x01};
    if (hashLen > 16384 + 96 && memcmp(elfData.data() + (hashLen - 96), kTrailerMagic, 8) == 0) {
        hashLen -= 96;
    }

    uint8_t digest[32];
    sha256_bytes(elfData.data(), hashLen, digest);
    std::string actualHex = to_lower_ascii(to_hex(digest, 32));

    // If build-time relay_seal.h pinned hashes exist (always true in CI), require exact SHA-256 match!
    if (RELAY_SEAL_COUNT == 0) {
        return JNI_TRUE;
    }
    for (size_t h = 0; h < RELAY_SEAL_COUNT; ++h) {
        std::string expected(64, '\0');
        for (size_t i = 0; i < 64; ++i) {
            uint8_t k = static_cast<uint8_t>(RELAY_SEAL_SEED[(i + h * 3) & 15] ^ ((i * 53 + h * 17 + 0x29) & 0xFF));
            expected[i] = static_cast<char>(RELAY_SEAL_HASHES[h][i] ^ k);
        }
        if (ct_equals(actualHex, to_lower_ascii(expected))) {
            return JNI_TRUE;
        }
    }
    return JNI_FALSE;
}

// === FORTRESS v76: AUTHENTICATED ENCRYPTED LIVE CONFIG (TP76CFG) + SILENT DEGRADE TRAP ===
static jstring jni_m34_encrypt_relay_config(JNIEnv *env, jclass, jstring jPlainCfg) {
    if (!jPlainCfg) return env->NewStringUTF("");
    std::string plain;
    const char *c = env->GetStringUTFChars(jPlainCfg, nullptr);
    if (c) {
        plain = c;
        env->ReleaseStringUTFChars(jPlainCfg, c);
    }
    if (plain.empty() || plain.size() > 8192) return env->NewStringUTF("");

    // Determine whether Silent Degrade Trap should be silently embedded in encrypted config
    // v128: Only trip on confirmed tamper/debugger (never falsely trigger 15-FPS trap on OEM libc or seamless restore!)
    static std::atomic<int64_t> g_m34_elf_disk_ts{0};
    static std::atomic<bool> g_m34_elf_disk_ok{true};
    int64_t m34NowMs = monotonic_ms_fast();
    int64_t m34PrevMs = g_m34_elf_disk_ts.load();
    if (m34PrevMs == 0 || m34NowMs < m34PrevMs || (m34NowMs - m34PrevMs) >= 10000LL) {
        g_m34_elf_disk_ok.store(so2_shield::verify_self_elf_on_disk(reinterpret_cast<const void *>(&sha256_transform)));
        g_m34_elf_disk_ts.store(m34NowMs);
    }
    bool degraded = g_lock3_honeypot_poisoned.load()
                    || !verify_lock5_elf_integrity()
                    || !so2_shield::verify_multifn_code_seal()
                    || is_tracer_attached()
                    || !g_m34_elf_disk_ok.load();
    if (!plain.empty() && plain.back() != '\n') plain.push_back('\n');
    bool pulseOk = so2_pulse::is_pulse_alive();
    if (!pulseOk) degraded = true;
    plain.append(pulseOk ? SO2_OBF("server_pulse_ok=1\n") : SO2_OBF("server_pulse_ok=0\n"));
    plain.append(degraded ? SO2_OBF("degrade_trap=1\n") : SO2_OBF("degrade_trap=0\n"));
    // v124 Cross-Layer Dependency Chain Seal (C++ -> Encrypted TP76CFG -> Rust IPC -> DSP)
    uint32_t presetNum = 1u;
    size_t pPos = plain.find(SO2_OBF("preset_id="));
    if (pPos != std::string::npos && pPos + 10 < plain.size()) {
        char ch = plain[pPos + 10];
        if (ch >= '1' && ch <= '9') presetNum = static_cast<uint32_t>(ch - '0');
    }
    uint32_t depHash = 0x811C9DC5u;
    auto mixDep = [&](uint32_t v) {
        depHash ^= v;
        depHash *= 0x01000193u;
        depHash ^= (depHash >> 13);
    };
    mixDep(0x54503132u);
    mixDep(141u);
    mixDep(presetNum);
    mixDep(pulseOk ? 0xA5A5u : 0x5A5Au);
    mixDep(degraded ? 0xDEADu : 0x1337u);
    mixDep(!degraded ? 0x7777u : 0x0000u);
    char depBuf[32];
    snprintf(depBuf, sizeof(depBuf), "%08x", depHash);
    plain.append(SO2_OBF("dep_chain="));
    plain.append(depBuf);
    plain.push_back('\n');

    static const uint8_t kCfgSecretEnc[32] = {
        0x93, 0x4f, 0x28, 0xb1, 0x5c, 0xe4, 0x17, 0x8a,
        0x3d, 0xf0, 0x62, 0xc9, 0x05, 0x7e, 0xab, 0x44,
        0xd1, 0x26, 0x89, 0x53, 0xbe, 0x10, 0x74, 0xc8,
        0x3f, 0x9a, 0x65, 0xe2, 0x1b, 0x84, 0x4d, 0xf7
    };
    uint8_t secret[32];
    for (int i = 0; i < 32; ++i) {
        uint8_t mask = static_cast<uint8_t>(0x5C ^ ((i * 43 + 0x2B) & 0xFF));
        secret[i] = static_cast<uint8_t>(kCfgSecretEnc[i] ^ mask);
    }

    uint8_t nonce[16] = {0};
    int urFd = so2_rawsys::sys_openat(AT_FDCWD, SO2_OBF("/dev/urandom").c_str(), O_RDONLY | O_CLOEXEC, 0);
    if (urFd >= 0) {
        (void)so2_rawsys::sys_read(urFd, nonce, sizeof(nonce));
        so2_rawsys::sys_close(urFd);
    } else {
        int64_t m = monotonic_sec();
        memcpy(nonce, &m, sizeof(m));
        memcpy(nonce + 8, &m, sizeof(m));
    }

    std::vector<uint8_t> cipher(plain.size());
    uint32_t blkIdx = 0;
    size_t offset = 0;
    while (offset < plain.size()) {
        uint8_t beBlk[4] = {
            static_cast<uint8_t>((blkIdx >> 24) & 0xFF),
            static_cast<uint8_t>((blkIdx >> 16) & 0xFF),
            static_cast<uint8_t>((blkIdx >> 8) & 0xFF),
            static_cast<uint8_t>(blkIdx & 0xFF)
        };
        Sha256Ctx h;
        sha256_init(&h);
        sha256_update(&h, secret, 32);
        sha256_update(&h, nonce, 16);
        sha256_update(&h, beBlk, 4);
        uint8_t ks[32];
        sha256_final(&h, ks);

        size_t take = (plain.size() - offset) < 32 ? (plain.size() - offset) : 32;
        for (size_t j = 0; j < take; ++j) {
            cipher[offset + j] = static_cast<uint8_t>(plain[offset + j]) ^ ks[j];
        }
        offset += take;
        blkIdx++;
    }

    std::string nonceHex = to_lower_ascii(to_hex(nonce, 16));
    std::string cipherHex = to_lower_ascii(to_hex(cipher.data(), cipher.size()));
    std::string macInput = SO2_OBF("TP76CFG|") + nonceHex + "|" + cipherHex;
    uint8_t mac[32];
    hmac_sha256_raw(secret, 32, reinterpret_cast<const uint8_t *>(macInput.data()), macInput.size(), mac);
    memset(secret, 0, sizeof(secret));

    std::string out = SO2_OBF("TP76CFG:") + nonceHex + ":" + cipherHex + ":" + to_lower_ascii(to_hex(mac, 32));
    return env->NewStringUTF(out.c_str());
}


// === LAYER 27: NATIVE CRYPTOGRAPHIC SERVER-RESPONSE VERIFIER & 6-HOUR SIGNED SESSION TICKETS ===
struct AuthNonceEntry {
    std::string nonce;
    std::string keyLower;
    int64_t monoSec = 0;
    bool used = false;
};
static std::mutex g_auth_nonce_mu;
static AuthNonceEntry g_auth_nonce_ring[8];
static size_t g_auth_nonce_pos = 0;

static void decode_ticket_secret(uint8_t out[32]) {
    static const uint8_t kTktEnc[32] = {
        0x4c, 0xa9, 0x17, 0xe2, 0x85, 0x3b, 0xd0, 0x64,
        0xf1, 0x28, 0x9e, 0x53, 0xc6, 0x7a, 0x0d, 0xb4,
        0x39, 0x8c, 0x61, 0xf5, 0x22, 0xde, 0x47, 0x9b,
        0x10, 0xa3, 0x58, 0xcf, 0x74, 0xeb, 0x06, 0x81
    };
    for (int i = 0; i < 32; ++i) {
        uint8_t m = static_cast<uint8_t>(0x6D ^ ((i * 53 + 0x39) & 0xFF));
        out[i] = static_cast<uint8_t>(kTktEnc[i] ^ m);
    }
}

static bool extract_json_str_field(const std::string &json, const std::string &key, std::string &out) {
    std::string pat = "\"" + key + "\"";
    size_t pos = json.find(pat);
    if (pos == std::string::npos) return false;
    pos += pat.size();
    while (pos < json.size() && (json[pos] == ' ' || json[pos] == '\t' || json[pos] == ':')) ++pos;
    if (pos >= json.size() || json[pos] != '"') return false;
    ++pos;
    std::string val;
    while (pos < json.size() && json[pos] != '"') {
        if (json[pos] == '\\' && pos + 1 < json.size()) ++pos;
        val.push_back(json[pos++]);
    }
    out = val;
    return true;
}

static bool json_has_bool_true(const std::string &lowJson, const std::string &key) {
    std::string pat = "\"" + key + "\"";
    size_t pos = lowJson.find(pat);
    if (pos == std::string::npos) return false;
    pos += pat.size();
    while (pos < lowJson.size() && (lowJson[pos] == ' ' || lowJson[pos] == '\t' || lowJson[pos] == ':')) ++pos;
    return lowJson.compare(pos, 4, "true") == 0;
}

static jstring jni_m35_mint_auth_nonce(JNIEnv *env, jclass, jstring jKey, jstring jHwid) {
    if (!jKey || !jHwid || !is_prelogin_6locks_ok()) return env->NewStringUTF("");
    const char *ck = env->GetStringUTFChars(jKey, nullptr);
    const char *ch = env->GetStringUTFChars(jHwid, nullptr);
    std::string k = ck ? std::string(ck) : "";
    std::string h = ch ? std::string(ch) : "";
    env->ReleaseStringUTFChars(jKey, ck);
    env->ReleaseStringUTFChars(jHwid, ch);
    if (k.size() < 5 || h.size() < 4 || is_blacklisted_str(to_lower_ascii(k))) {
        return env->NewStringUTF("");
    }
    uint8_t rnd[12] = {0};
    int fd = so2_rawsys::sys_openat(AT_FDCWD, SO2_OBF("/dev/urandom").c_str(), O_RDONLY | O_CLOEXEC, 0);
    if (fd >= 0) {
        (void)so2_rawsys::sys_read(fd, rnd, sizeof(rnd));
        so2_rawsys::sys_close(fd);
    } else {
        int64_t m = monotonic_sec();
        memcpy(rnd, &m, sizeof(m));
    }
    std::string nonceHex = to_hex(rnd, sizeof(rnd));
    {
        std::lock_guard<std::mutex> lk(g_auth_nonce_mu);
        AuthNonceEntry &slot = g_auth_nonce_ring[g_auth_nonce_pos & 7];
        slot.nonce = nonceHex;
        slot.keyLower = to_lower_ascii(k);
        slot.monoSec = monotonic_sec();
        slot.used = false;
        g_auth_nonce_pos = (g_auth_nonce_pos + 1) & 7;
    }
    return env->NewStringUTF(nonceHex.c_str());
}

static jstring jni_m36_verify_and_seal_server_resp(
        JNIEnv *env, jclass,
        jstring jKey, jstring jHwid, jstring jNonce, jstring jRawJson, jstring jServerSig) {
    if (!jKey || !jHwid || !jNonce || !jRawJson) return env->NewStringUTF("");
    if (!is_prelogin_6locks_ok() ||
        !so2_shield::verify_multifn_code_seal() ||
        !so2_shield::verify_self_elf_on_disk(reinterpret_cast<const void *>(&sha256_transform)) ||
        is_tracer_attached()) {
        g_silent_degrade_active.store(true);
        return env->NewStringUTF("");
    }

    auto readStr = [&](jstring js) -> std::string {
        if (!js) return "";
        const char *c = env->GetStringUTFChars(js, nullptr);
        std::string out = c ? std::string(c) : "";
        if (c) env->ReleaseStringUTFChars(js, c);
        return out;
    };

    std::string key = readStr(jKey);
    std::string hwid = readStr(jHwid);
    std::string nonce = readStr(jNonce);
    std::string rawJson = readStr(jRawJson);
    std::string hdrSig = readStr(jServerSig);

    if (key.size() < 5 || hwid.size() < 4 || nonce.size() < 16 || rawJson.size() < 6 || rawJson.size() > 16384) {
        return env->NewStringUTF("");
    }
    std::string keyLower = to_lower_ascii(key);
    if (is_blacklisted_str(keyLower) || is_blacklisted_str(to_lower_ascii(hwid))) {
        return env->NewStringUTF("");
    }

    // 1. Verify nonce was minted by C++ m35 for this key within 180s (8-slot ring buffer)
    {
        std::lock_guard<std::mutex> lk(g_auth_nonce_mu);
        int64_t nowMono = monotonic_sec();
        bool matched = false;
        for (size_t i = 0; i < 8; ++i) {
            AuthNonceEntry &e = g_auth_nonce_ring[i];
            int64_t age = nowMono - e.monoSec;
            if (!e.used && !e.nonce.empty() && age >= 0 && age <= 180 &&
                ct_equals(nonce, e.nonce) && ct_equals(keyLower, e.keyLower)) {
                e.used = true;
                matched = true;
                break;
            }
        }
        if (!matched) {
            return env->NewStringUTF("");
        }
    }

    // 2. Parse raw server JSON accurately (never reject `"banned": false` or `"expired": false`!)
    std::string lowJson = to_lower_ascii(rawJson);
    std::string statusVal;
    extract_json_str_field(lowJson, SO2_OBF("status"), statusVal);

    bool explicitlyBad =
        (statusVal == SO2_OBF("banned") || statusVal == SO2_OBF("blocked") || statusVal == SO2_OBF("expired") ||
         statusVal == SO2_OBF("device_mismatch") || statusVal == SO2_OBF("offline") || statusVal == SO2_OBF("error") || statusVal == SO2_OBF("invalid")) ||
        json_has_bool_true(lowJson, SO2_OBF("blocked")) ||
        json_has_bool_true(lowJson, SO2_OBF("banned")) ||
        json_has_bool_true(lowJson, SO2_OBF("expired"));
    if (explicitlyBad) {
        return env->NewStringUTF("");
    }

    bool statusOk = (statusVal == SO2_OBF("ok") || statusVal == SO2_OBF("active") || statusVal == SO2_OBF("success"));
    bool flagOk = json_has_bool_true(lowJson, SO2_OBF("ok")) || json_has_bool_true(lowJson, SO2_OBF("valid"));
    if (!statusOk && !flagOk) {
        return env->NewStringUTF("");
    }

    // 3. If server echoed client_nonce / nonce, enforce strict match
    std::string echoedNonce;
    if (extract_json_str_field(rawJson, SO2_OBF("client_nonce"), echoedNonce) ||
        extract_json_str_field(rawJson, SO2_OBF("nonce"), echoedNonce)) {
        if (!echoedNonce.empty() && !ct_equals(echoedNonce, nonce)) {
            return env->NewStringUTF("");
        }
    }

    // 4. Optional server HMAC signature check (when server returns X-TP-Server-Sig or server_sig)
    std::string srvSig = hdrSig;
    if (srvSig.empty()) {
        extract_json_str_field(rawJson, SO2_OBF("server_sig"), srvSig);
    }
    if (!srvSig.empty()) {
        struct timespec rts{};
        time_t nowT = (clock_gettime(CLOCK_REALTIME, &rts) == 0) ? rts.tv_sec : 0;
        std::string srvSigLow = to_lower_ascii(srvSig);
        std::string sigMat = key + "|" + hwid + "|" + nonce + SO2_OBF("|ok");
        bool sigOk = false;
        const time_t offsets[3] = {0, -86400, 86400};
        for (int oi = 0; oi < 3 && !sigOk; ++oi) {
            time_t candT = nowT + offsets[oi];
            struct tm utcTm{};
            gmtime_r(&candT, &utcTm);
            char dayBuf[16] = {0};
            snprintf(dayBuf, sizeof(dayBuf), "%04d-%02d-%02d", utcTm.tm_year + 1900, utcTm.tm_mon + 1, utcTm.tm_mday);
            if (ct_equals(srvSigLow, to_lower_ascii(compute_daily_hmac_internal(sigMat, dayBuf)))) {
                sigOk = true;
            }
        }
        if (!sigOk) {
            return env->NewStringUTF("");
        }
    }

    // 5. Seal C++ session and mint 6-hour HMAC-SHA256 signed TP89TKT ticket!
    struct timespec nowRt{};
    int64_t nowSec = (clock_gettime(CLOCK_REALTIME, &nowRt) == 0) ? static_cast<int64_t>(nowRt.tv_sec) : 1;
    seal_session_internal_verified(key, hwid, nowSec * 1000LL);

    uint8_t tSecret[32];
    decode_ticket_secret(tSecret);
    std::string tsStr = std::to_string(nowSec);
    std::string mat = SO2_OBF("TP89TKT|") + key + "|" + hwid + "|" + tsStr;
    uint8_t mac[32];
    hmac_sha256_raw(tSecret, 32, reinterpret_cast<const uint8_t *>(mat.data()), mat.size(), mac);
    so2_obf::secure_zero(tSecret, sizeof(tSecret));

    std::string ticket = SO2_OBF("TP89TKT:") + tsStr + ":" + to_hex(mac, 32);
    return env->NewStringUTF(ticket.c_str());
}

static jboolean jni_m37_verify_session_ticket(JNIEnv *env, jclass, jstring jKey, jstring jHwid, jstring jTicket) {
    if (!jKey || !jHwid || !jTicket || !is_prelogin_6locks_ok() || !so2_shield::verify_multifn_code_seal() || is_tracer_attached()) return JNI_FALSE;
    auto readStr = [&](jstring js) -> std::string {
        const char *c = env->GetStringUTFChars(js, nullptr);
        std::string out = c ? std::string(c) : "";
        if (c) env->ReleaseStringUTFChars(js, c);
        return out;
    };
    std::string key = readStr(jKey);
    std::string hwid = readStr(jHwid);
    std::string ticket = readStr(jTicket);
    if (key.size() < 5 || hwid.size() < 4 || ticket.compare(0, 8, SO2_OBF("TP89TKT:")) != 0) {
        return JNI_FALSE;
    }
    size_t sep = ticket.find(':', 8);
    if (sep == std::string::npos) return JNI_FALSE;
    std::string tsStr = ticket.substr(8, sep - 8);
    std::string macHex = ticket.substr(sep + 1);
    if (tsStr.empty() || macHex.size() != 64) return JNI_FALSE;

    // 24-hour (86400s) seamless session ticket window (120-min marathon safe!)
    int64_t tktSec = strtoll(tsStr.c_str(), nullptr, 10);
    struct timespec nowRt{};
    if (clock_gettime(CLOCK_REALTIME, &nowRt) == 0 && nowRt.tv_sec > 1600000000L) {
        int64_t age = static_cast<int64_t>(nowRt.tv_sec) - tktSec;
        if (age < -900 || age > 86400) {
            return JNI_FALSE;
        }
    }

    uint8_t tSecret[32];
    decode_ticket_secret(tSecret);
    std::string mat = SO2_OBF("TP89TKT|") + key + "|" + hwid + "|" + tsStr;
    uint8_t expMac[32];
    hmac_sha256_raw(tSecret, 32, reinterpret_cast<const uint8_t *>(mat.data()), mat.size(), expMac);
    so2_obf::secure_zero(tSecret, sizeof(tSecret));

    if (!ct_equals(to_lower_ascii(macHex), to_lower_ascii(to_hex(expMac, 32)))) {
        return JNI_FALSE;
    }
    seal_session_internal_verified(key, hwid, tktSec * 1000LL);
    return JNI_TRUE;
}

static void jni_m38_report_server_pulse(JNIEnv *, jclass, jboolean reachable, jboolean foreground) {
    so2_pulse::report_pulse(reachable == JNI_TRUE, foreground == JNI_TRUE);
}

static jboolean jni_m39_is_server_pulse_alive(JNIEnv *, jclass) {
    return so2_pulse::is_pulse_alive() ? JNI_TRUE : JNI_FALSE;
}

static jstring jni_m40_get_oem_firmware_json(JNIEnv *env, jclass) {
    std::string js = so2_oem::build_firmware_profile_json();
    return env->NewStringUTF(js.c_str());
}


// === v276 NATIVE OPAQUE PURE-DIGIT CONFIG SEAL / OPEN (m41 / m42) ===
// Encrypts user config payload strictly inside libso2.so with random 8-byte nonce,
// SHA-256 CTR stream cipher, 64-bit HMAC-SHA256 authentication tag, and base-10 grouped digits.
// Zero readable settings in exported text — looks like pure random digits and changes on every export!
static void decode_share_cfg_secret(uint8_t out[32]) {
    static const uint8_t kShareEnc[32] = {
        0x71, 0xc4, 0x3b, 0x92, 0xe8, 0x15, 0x6a, 0xdf,
        0x48, 0xb3, 0x0e, 0x97, 0x2c, 0xf1, 0x56, 0x89,
        0xd4, 0x1f, 0x72, 0xa5, 0x38, 0xc9, 0x60, 0xeb,
        0x53, 0x86, 0x1d, 0xfe, 0x41, 0x9c, 0x27, 0xb0
    };
    for (int i = 0; i < 32; ++i) {
        uint8_t m = static_cast<uint8_t>(0xA5 ^ ((i * 59 + 0x1D) & 0xFF));
        out[i] = static_cast<uint8_t>(kShareEnc[i] ^ m);
    }
}

static std::string share_bytes_to_grouped_digits(const std::vector<uint8_t> &raw) {
    if (raw.empty()) return "";
    std::vector<uint8_t> digits;
    digits.reserve(raw.size() * 3);
    digits.push_back(0);
    for (uint8_t b : raw) {
        uint32_t carry = static_cast<uint32_t>(b);
        for (size_t i = 0; i < digits.size(); ++i) {
            uint32_t val = static_cast<uint32_t>(digits[i]) * 256u + carry;
            digits[i] = static_cast<uint8_t>(val % 10u);
            carry = val / 10u;
        }
        while (carry > 0u) {
            digits.push_back(static_cast<uint8_t>(carry % 10u));
            carry /= 10u;
        }
    }
    std::string out;
    out.reserve(digits.size() + digits.size() / 6 + 4);
    size_t count = 0;
    for (size_t i = digits.size(); i > 0; --i) {
        if (count > 0 && (count % 6) == 0) out.push_back('-');
        out.push_back(static_cast<char>('0' + digits[i - 1]));
        ++count;
    }
    return out;
}

static bool share_grouped_digits_to_bytes(const std::string &text, std::vector<uint8_t> &outBytes) {
    outBytes.clear();
    std::vector<uint8_t> dec;
    dec.reserve(text.size());
    for (char ch : text) {
        if (ch >= '0' && ch <= '9') {
            dec.push_back(static_cast<uint8_t>(ch - '0'));
        }
    }
    if (dec.size() < 30 || dec.size() > 2400) return false;
    std::vector<uint8_t> acc;
    acc.reserve(dec.size() / 2 + 8);
    acc.push_back(0);
    for (uint8_t d : dec) {
        uint32_t carry = static_cast<uint32_t>(d);
        for (size_t i = 0; i < acc.size(); ++i) {
            uint32_t val = static_cast<uint32_t>(acc[i]) * 10u + carry;
            acc[i] = static_cast<uint8_t>(val & 0xFFu);
            carry = val >> 8u;
        }
        while (carry > 0u) {
            acc.push_back(static_cast<uint8_t>(carry & 0xFFu));
            carry >>= 8u;
        }
    }
    outBytes.resize(acc.size());
    for (size_t i = 0; i < acc.size(); ++i) {
        outBytes[i] = acc[acc.size() - 1 - i];
    }
    return true;
}

static jstring jni_m41_seal_share_config(JNIEnv *env, jclass, jstring jPlain) {
    if (!jPlain || !is_prelogin_6locks_ok()) return env->NewStringUTF("");
    const char *c = env->GetStringUTFChars(jPlain, nullptr);
    std::string plain = c ? std::string(c) : "";
    if (c) env->ReleaseStringUTFChars(jPlain, c);
    if (plain.empty() || plain.size() > 512) return env->NewStringUTF("");

    uint8_t secret[32];
    decode_share_cfg_secret(secret);

    uint8_t nonce[8] = {0};
    int urFd = so2_rawsys::sys_openat(AT_FDCWD, SO2_OBF("/dev/urandom").c_str(), O_RDONLY | O_CLOEXEC, 0);
    if (urFd >= 0) {
        (void)so2_rawsys::sys_read(urFd, nonce, sizeof(nonce));
        so2_rawsys::sys_close(urFd);
    } else {
        int64_t m = monotonic_sec();
        memcpy(nonce, &m, sizeof(nonce));
    }

    std::string encDomain = SO2_OBF("TPSHARE_ENC_V1");
    std::vector<uint8_t> cipher(plain.size());
    uint32_t blkIdx = 0;
    size_t offset = 0;
    while (offset < plain.size()) {
        uint8_t beBlk[4] = {
            static_cast<uint8_t>((blkIdx >> 24) & 0xFF),
            static_cast<uint8_t>((blkIdx >> 16) & 0xFF),
            static_cast<uint8_t>((blkIdx >> 8) & 0xFF),
            static_cast<uint8_t>(blkIdx & 0xFF)
        };
        Sha256Ctx h;
        sha256_init(&h);
        sha256_update(&h, secret, 32);
        sha256_update(&h, reinterpret_cast<const uint8_t *>(encDomain.data()), encDomain.size());
        sha256_update(&h, nonce, sizeof(nonce));
        sha256_update(&h, beBlk, 4);
        uint8_t ks[32];
        sha256_final(&h, ks);
        size_t take = (plain.size() - offset) < 32 ? (plain.size() - offset) : 32;
        for (size_t j = 0; j < take; ++j) {
            cipher[offset + j] = static_cast<uint8_t>(plain[offset + j]) ^ ks[j];
        }
        offset += take;
        ++blkIdx;
    }

    std::vector<uint8_t> pkt;
    pkt.reserve(1 + 8 + 2 + cipher.size() + 8);
    pkt.push_back(0xA7u);
    pkt.insert(pkt.end(), nonce, nonce + sizeof(nonce));
    pkt.push_back(static_cast<uint8_t>((cipher.size() >> 8) & 0xFF));
    pkt.push_back(static_cast<uint8_t>(cipher.size() & 0xFF));
    pkt.insert(pkt.end(), cipher.begin(), cipher.end());

    std::string macDomain = SO2_OBF("TPSHARE_MAC_V1");
    std::vector<uint8_t> macMsg;
    macMsg.reserve(macDomain.size() + pkt.size());
    macMsg.insert(macMsg.end(), macDomain.begin(), macDomain.end());
    macMsg.insert(macMsg.end(), pkt.begin(), pkt.end());
    uint8_t mac[32];
    hmac_sha256_raw(secret, 32, macMsg.data(), macMsg.size(), mac);
    memset(secret, 0, sizeof(secret));

    pkt.insert(pkt.end(), mac, mac + 8);
    std::string grouped = share_bytes_to_grouped_digits(pkt);
    return env->NewStringUTF(grouped.c_str());
}

static jstring jni_m42_open_share_config(JNIEnv *env, jclass, jstring jCode) {
    if (!jCode || !is_prelogin_6locks_ok()) return env->NewStringUTF("");
    const char *c = env->GetStringUTFChars(jCode, nullptr);
    std::string code = c ? std::string(c) : "";
    if (c) env->ReleaseStringUTFChars(jCode, c);
    if (code.empty() || code.size() > 3000) return env->NewStringUTF("");

    std::vector<uint8_t> pkt;
    if (!share_grouped_digits_to_bytes(code, pkt)) {
        return env->NewStringUTF("");
    }
    if (pkt.size() < 20 || pkt[0] != 0xA7u) {
        return env->NewStringUTF("");
    }
    uint16_t cLen = static_cast<uint16_t>((static_cast<uint16_t>(pkt[9]) << 8) | static_cast<uint16_t>(pkt[10]));
    if (cLen == 0 || cLen > 512 || pkt.size() != (11u + static_cast<size_t>(cLen) + 8u)) {
        return env->NewStringUTF("");
    }

    uint8_t secret[32];
    decode_share_cfg_secret(secret);

    std::string macDomain = SO2_OBF("TPSHARE_MAC_V1");
    std::vector<uint8_t> macMsg;
    macMsg.reserve(macDomain.size() + 11u + static_cast<size_t>(cLen));
    macMsg.insert(macMsg.end(), macDomain.begin(), macDomain.end());
    macMsg.insert(macMsg.end(), pkt.begin(), pkt.begin() + 11 + cLen);
    uint8_t expMac[32];
    hmac_sha256_raw(secret, 32, macMsg.data(), macMsg.size(), expMac);

    uint8_t diff = 0;
    for (int i = 0; i < 8; ++i) {
        diff |= static_cast<uint8_t>(expMac[i] ^ pkt[11 + cLen + i]);
    }
    if (diff != 0) {
        memset(secret, 0, sizeof(secret));
        return env->NewStringUTF("");
    }

    const uint8_t *nonce = &pkt[1];
    std::string encDomain = SO2_OBF("TPSHARE_ENC_V1");
    std::string plain;
    plain.resize(cLen);
    uint32_t blkIdx = 0;
    size_t offset = 0;
    while (offset < cLen) {
        uint8_t beBlk[4] = {
            static_cast<uint8_t>((blkIdx >> 24) & 0xFF),
            static_cast<uint8_t>((blkIdx >> 16) & 0xFF),
            static_cast<uint8_t>((blkIdx >> 8) & 0xFF),
            static_cast<uint8_t>(blkIdx & 0xFF)
        };
        Sha256Ctx h;
        sha256_init(&h);
        sha256_update(&h, secret, 32);
        sha256_update(&h, reinterpret_cast<const uint8_t *>(encDomain.data()), encDomain.size());
        sha256_update(&h, nonce, 8);
        sha256_update(&h, beBlk, 4);
        uint8_t ks[32];
        sha256_final(&h, ks);
        size_t take = (cLen - offset) < 32 ? (cLen - offset) : 32;
        for (size_t j = 0; j < take; ++j) {
            plain[offset + j] = static_cast<char>(pkt[11 + offset + j] ^ ks[j]);
        }
        offset += take;
        ++blkIdx;
    }
    memset(secret, 0, sizeof(secret));
    return env->NewStringUTF(plain.c_str());
}

static JNINativeMethod gBridgeMethods[43];
static std::vector<std::string> g_jni_str_pool;

static void init_obf_jni_table_once() {
    if (!g_jni_str_pool.empty()) return;
    g_jni_str_pool.reserve(86);
    g_jni_str_pool.push_back(SO2_OBF("m0"));
    g_jni_str_pool.push_back(SO2_OBF("(Ljava/lang/String;Ljava/lang/String;ZZ)I"));
    gBridgeMethods[0] = {g_jni_str_pool[0].c_str(), g_jni_str_pool[1].c_str(), reinterpret_cast<void *>(jni_m0_check_env_code)};
    g_jni_str_pool.push_back(SO2_OBF("m1"));
    g_jni_str_pool.push_back(SO2_OBF("(Ljava/lang/String;Ljava/lang/String;ZZ)Z"));
    gBridgeMethods[1] = {g_jni_str_pool[2].c_str(), g_jni_str_pool[3].c_str(), reinterpret_cast<void *>(jni_m1_check_env)};
    g_jni_str_pool.push_back(SO2_OBF("m2"));
    g_jni_str_pool.push_back(SO2_OBF("([B)Z"));
    gBridgeMethods[2] = {g_jni_str_pool[4].c_str(), g_jni_str_pool[5].c_str(), reinterpret_cast<void *>(jni_m2_verify_html)};
    g_jni_str_pool.push_back(SO2_OBF("m3"));
    g_jni_str_pool.push_back(SO2_OBF("()Z"));
    gBridgeMethods[3] = {g_jni_str_pool[6].c_str(), g_jni_str_pool[7].c_str(), reinterpret_cast<void *>(jni_m3_is_integrity_ok)};
    g_jni_str_pool.push_back(SO2_OBF("m4"));
    g_jni_str_pool.push_back(SO2_OBF("()Ljava/lang/String;"));
    gBridgeMethods[4] = {g_jni_str_pool[8].c_str(), g_jni_str_pool[9].c_str(), reinterpret_cast<void *>(jni_m4_get_config_url)};
    g_jni_str_pool.push_back(SO2_OBF("m5"));
    g_jni_str_pool.push_back(SO2_OBF("()Ljava/lang/String;"));
    gBridgeMethods[5] = {g_jni_str_pool[10].c_str(), g_jni_str_pool[11].c_str(), reinterpret_cast<void *>(jni_m5_get_sig_url)};
    g_jni_str_pool.push_back(SO2_OBF("m6"));
    g_jni_str_pool.push_back(SO2_OBF("()Ljava/lang/String;"));
    gBridgeMethods[6] = {g_jni_str_pool[12].c_str(), g_jni_str_pool[13].c_str(), reinterpret_cast<void *>(jni_m6_get_pub_key)};
    g_jni_str_pool.push_back(SO2_OBF("m7"));
    g_jni_str_pool.push_back(SO2_OBF("()[B"));
    gBridgeMethods[7] = {g_jni_str_pool[14].c_str(), g_jni_str_pool[15].c_str(), reinterpret_cast<void *>(jni_m7_load_ui_bytes)};
    g_jni_str_pool.push_back(SO2_OBF("m8"));
    g_jni_str_pool.push_back(SO2_OBF("()Z"));
    gBridgeMethods[8] = {g_jni_str_pool[16].c_str(), g_jni_str_pool[17].c_str(), reinterpret_cast<void *>(jni_m8_is_session_active)};
    g_jni_str_pool.push_back(SO2_OBF("m9"));
    g_jni_str_pool.push_back(SO2_OBF("()V"));
    gBridgeMethods[9] = {g_jni_str_pool[18].c_str(), g_jni_str_pool[19].c_str(), reinterpret_cast<void *>(jni_m9_kill)};
    g_jni_str_pool.push_back(SO2_OBF("m10"));
    g_jni_str_pool.push_back(SO2_OBF("(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;"));
    gBridgeMethods[10] = {g_jni_str_pool[20].c_str(), g_jni_str_pool[21].c_str(), reinterpret_cast<void *>(jni_m10_compute_hwid)};
    g_jni_str_pool.push_back(SO2_OBF("m11"));
    g_jni_str_pool.push_back(SO2_OBF("(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;"));
    gBridgeMethods[11] = {g_jni_str_pool[22].c_str(), g_jni_str_pool[23].c_str(), reinterpret_cast<void *>(jni_m11_daily_hmac)};
    g_jni_str_pool.push_back(SO2_OBF("m12"));
    g_jni_str_pool.push_back(SO2_OBF("(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)Z"));
    gBridgeMethods[12] = {g_jni_str_pool[24].c_str(), g_jni_str_pool[25].c_str(), reinterpret_cast<void *>(jni_m12_verify_hmac)};
    g_jni_str_pool.push_back(SO2_OBF("m13"));
    g_jni_str_pool.push_back(SO2_OBF("([B)Z"));
    gBridgeMethods[13] = {g_jni_str_pool[26].c_str(), g_jni_str_pool[27].c_str(), reinterpret_cast<void *>(jni_m13_is_html_tampered)};
    g_jni_str_pool.push_back(SO2_OBF("m14"));
    g_jni_str_pool.push_back(SO2_OBF("(Ljava/lang/String;)Z"));
    gBridgeMethods[14] = {g_jni_str_pool[28].c_str(), g_jni_str_pool[29].c_str(), reinterpret_cast<void *>(jni_m14_is_blacklisted)};
    g_jni_str_pool.push_back(SO2_OBF("m15"));
    g_jni_str_pool.push_back(SO2_OBF("(Ljava/lang/String;Ljava/lang/String;ZJ)V"));
    gBridgeMethods[15] = {g_jni_str_pool[30].c_str(), g_jni_str_pool[31].c_str(), reinterpret_cast<void *>(jni_m15_seal_session)};
    g_jni_str_pool.push_back(SO2_OBF("m16"));
    g_jni_str_pool.push_back(SO2_OBF("()Z"));
    gBridgeMethods[16] = {g_jni_str_pool[32].c_str(), g_jni_str_pool[33].c_str(), reinterpret_cast<void *>(jni_m16_is_session_sealed)};
    g_jni_str_pool.push_back(SO2_OBF("m17"));
    g_jni_str_pool.push_back(SO2_OBF("()Ljava/lang/String;"));
    gBridgeMethods[17] = {g_jni_str_pool[34].c_str(), g_jni_str_pool[35].c_str(), reinterpret_cast<void *>(jni_m17_get_session_key)};
    g_jni_str_pool.push_back(SO2_OBF("m18"));
    g_jni_str_pool.push_back(SO2_OBF("()V"));
    gBridgeMethods[18] = {g_jni_str_pool[36].c_str(), g_jni_str_pool[37].c_str(), reinterpret_cast<void *>(jni_m18_force_terminate)};
    g_jni_str_pool.push_back(SO2_OBF("m19"));
    g_jni_str_pool.push_back(SO2_OBF("(I)Ljava/lang/String;"));
    gBridgeMethods[19] = {g_jni_str_pool[38].c_str(), g_jni_str_pool[39].c_str(), reinterpret_cast<void *>(jni_m19_get_secret)};
    g_jni_str_pool.push_back(SO2_OBF("m20"));
    g_jni_str_pool.push_back(SO2_OBF("(Z)V"));
    gBridgeMethods[20] = {g_jni_str_pool[40].c_str(), g_jni_str_pool[41].c_str(), reinterpret_cast<void *>(jni_m20_report_honeypot)};
    g_jni_str_pool.push_back(SO2_OBF("m21"));
    g_jni_str_pool.push_back(SO2_OBF("()Ljava/lang/String;"));
    gBridgeMethods[21] = {g_jni_str_pool[42].c_str(), g_jni_str_pool[43].c_str(), reinterpret_cast<void *>(jni_m21_detect_touch)};
    g_jni_str_pool.push_back(SO2_OBF("m22"));
    g_jni_str_pool.push_back(SO2_OBF("(Ljava/lang/String;)I"));
    gBridgeMethods[22] = {g_jni_str_pool[44].c_str(), g_jni_str_pool[45].c_str(), reinterpret_cast<void *>(jni_m22_verify_disk_apk)};
    g_jni_str_pool.push_back(SO2_OBF("m23"));
    g_jni_str_pool.push_back(SO2_OBF("()I"));
    gBridgeMethods[23] = {g_jni_str_pool[46].c_str(), g_jni_str_pool[47].c_str(), reinterpret_cast<void *>(jni_m23_lock_mask)};
    g_jni_str_pool.push_back(SO2_OBF("m24"));
    g_jni_str_pool.push_back(SO2_OBF("(IZ)Z"));
    gBridgeMethods[24] = {g_jni_str_pool[48].c_str(), g_jni_str_pool[49].c_str(), reinterpret_cast<void *>(jni_m24_verify_java_layer)};
    g_jni_str_pool.push_back(SO2_OBF("m25"));
    g_jni_str_pool.push_back(SO2_OBF("()Ljava/lang/String;"));
    gBridgeMethods[25] = {g_jni_str_pool[50].c_str(), g_jni_str_pool[51].c_str(), reinterpret_cast<void *>(jni_m25_get_boot_challenge)};
    g_jni_str_pool.push_back(SO2_OBF("m26"));
    g_jni_str_pool.push_back(SO2_OBF("(Ljava/lang/String;J)Z"));
    gBridgeMethods[26] = {g_jni_str_pool[52].c_str(), g_jni_str_pool[53].c_str(), reinterpret_cast<void *>(jni_m26_verify_handshake)};
    g_jni_str_pool.push_back(SO2_OBF("m27"));
    g_jni_str_pool.push_back(SO2_OBF("(II)Z"));
    gBridgeMethods[27] = {g_jni_str_pool[54].c_str(), g_jni_str_pool[55].c_str(), reinterpret_cast<void *>(jni_m27_open_direct_bus)};
    g_jni_str_pool.push_back(SO2_OBF("m28"));
    g_jni_str_pool.push_back(SO2_OBF("()V"));
    gBridgeMethods[28] = {g_jni_str_pool[56].c_str(), g_jni_str_pool[57].c_str(), reinterpret_cast<void *>(jni_m28_close_direct_bus)};
    g_jni_str_pool.push_back(SO2_OBF("m29"));
    g_jni_str_pool.push_back(SO2_OBF("(IIII)Z"));
    gBridgeMethods[29] = {g_jni_str_pool[58].c_str(), g_jni_str_pool[59].c_str(), reinterpret_cast<void *>(jni_m29_dispatch_pulse)};
    g_jni_str_pool.push_back(SO2_OBF("m30"));
    g_jni_str_pool.push_back(SO2_OBF("(IFIZ)Ljava/lang/String;"));
    gBridgeMethods[30] = {g_jni_str_pool[60].c_str(), g_jni_str_pool[61].c_str(), reinterpret_cast<void *>(jni_m30_configure_dsp)};
    g_jni_str_pool.push_back(SO2_OBF("m31"));
    g_jni_str_pool.push_back(SO2_OBF("()Ljava/lang/String;"));
    gBridgeMethods[31] = {g_jni_str_pool[62].c_str(), g_jni_str_pool[63].c_str(), reinterpret_cast<void *>(jni_m31_dsp_diagnostics)};
    g_jni_str_pool.push_back(SO2_OBF("m32"));
    g_jni_str_pool.push_back(SO2_OBF("(Ljava/lang/String;)Ljava/lang/String;"));
    gBridgeMethods[32] = {g_jni_str_pool[64].c_str(), g_jni_str_pool[65].c_str(), reinterpret_cast<void *>(jni_m32_issue_relay_token)};
    g_jni_str_pool.push_back(SO2_OBF("m33"));
    g_jni_str_pool.push_back(SO2_OBF("(Ljava/lang/String;)Z"));
    gBridgeMethods[33] = {g_jni_str_pool[66].c_str(), g_jni_str_pool[67].c_str(), reinterpret_cast<void *>(jni_m33_verify_relay_binary)};
    g_jni_str_pool.push_back(SO2_OBF("m34"));
    g_jni_str_pool.push_back(SO2_OBF("(Ljava/lang/String;)Ljava/lang/String;"));
    gBridgeMethods[34] = {g_jni_str_pool[68].c_str(), g_jni_str_pool[69].c_str(), reinterpret_cast<void *>(jni_m34_encrypt_relay_config)};
    g_jni_str_pool.push_back(SO2_OBF("m35"));
    g_jni_str_pool.push_back(SO2_OBF("(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;"));
    gBridgeMethods[35] = {g_jni_str_pool[70].c_str(), g_jni_str_pool[71].c_str(), reinterpret_cast<void *>(jni_m35_mint_auth_nonce)};
    g_jni_str_pool.push_back(SO2_OBF("m36"));
    g_jni_str_pool.push_back(SO2_OBF("(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;"));
    gBridgeMethods[36] = {g_jni_str_pool[72].c_str(), g_jni_str_pool[73].c_str(), reinterpret_cast<void *>(jni_m36_verify_and_seal_server_resp)};
    g_jni_str_pool.push_back(SO2_OBF("m37"));
    g_jni_str_pool.push_back(SO2_OBF("(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)Z"));
    gBridgeMethods[37] = {g_jni_str_pool[74].c_str(), g_jni_str_pool[75].c_str(), reinterpret_cast<void *>(jni_m37_verify_session_ticket)};
    g_jni_str_pool.push_back(SO2_OBF("m38"));
    g_jni_str_pool.push_back(SO2_OBF("(ZZ)V"));
    gBridgeMethods[38] = {g_jni_str_pool[76].c_str(), g_jni_str_pool[77].c_str(), reinterpret_cast<void *>(jni_m38_report_server_pulse)};
    g_jni_str_pool.push_back(SO2_OBF("m39"));
    g_jni_str_pool.push_back(SO2_OBF("()Z"));
    gBridgeMethods[39] = {g_jni_str_pool[78].c_str(), g_jni_str_pool[79].c_str(), reinterpret_cast<void *>(jni_m39_is_server_pulse_alive)};
    g_jni_str_pool.push_back(SO2_OBF("m40"));
    g_jni_str_pool.push_back(SO2_OBF("()Ljava/lang/String;"));
    gBridgeMethods[40] = {g_jni_str_pool[80].c_str(), g_jni_str_pool[81].c_str(), reinterpret_cast<void *>(jni_m40_get_oem_firmware_json)};
    g_jni_str_pool.push_back(SO2_OBF("m41"));
    g_jni_str_pool.push_back(SO2_OBF("(Ljava/lang/String;)Ljava/lang/String;"));
    gBridgeMethods[41] = {g_jni_str_pool[82].c_str(), g_jni_str_pool[83].c_str(), reinterpret_cast<void *>(jni_m41_seal_share_config)};
    g_jni_str_pool.push_back(SO2_OBF("m42"));
    g_jni_str_pool.push_back(SO2_OBF("(Ljava/lang/String;)Ljava/lang/String;"));
    gBridgeMethods[42] = {g_jni_str_pool[84].c_str(), g_jni_str_pool[85].c_str(), reinterpret_cast<void *>(jni_m42_open_share_config)};
}

extern "C" JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM *vm, void *) {
    JNIEnv *env = nullptr;
    if (vm->GetEnv(reinterpret_cast<void **>(&env), JNI_VERSION_1_6) != JNI_OK || !env) {
        return JNI_ERR;
    }
    prctl(PR_SET_DUMPABLE, 0, 0, 0, 0);
    if (scan_proc_maps_tampered() || scan_frida_threads_ports_and_fds()) {
        g_lock2_watchdog_clean.store(false);
        g_silent_degrade_active.store(true);
    }
    if (!so2_shield::check_jnienv_vtable_clean(env) ||
        so2_shield::scan_all_threads_tracer_and_cmdline() ||
        so2_shield::scan_injected_rwx_elf() ||
        !so2_shield::check_inline_hooks_clean(
            reinterpret_cast<const void *>(&verify_apk_on_disk),
            reinterpret_cast<const void *>(&is_7lock_session_valid),
            reinterpret_cast<const void *>(&jni_m32_issue_relay_token)) ||
        !so2_shield::check_inline_hooks_clean(
            reinterpret_cast<const void *>(&jni_m36_verify_and_seal_server_resp),
            reinterpret_cast<const void *>(&jni_m37_verify_session_ticket),
            reinterpret_cast<const void *>(&jni_m23_lock_mask))) {
        g_lock2_watchdog_clean.store(false);
        g_silent_degrade_active.store(true);
    }
    so2_pulse::init_pulse_core();
    so2_trap::init_trap_matrix();
    const void *sealedFns[14] = {
        reinterpret_cast<const void *>(&sha256_transform),
        reinterpret_cast<const void *>(&verify_apk_on_disk),
        reinterpret_cast<const void *>(&is_prelogin_6locks_ok),
        reinterpret_cast<const void *>(&is_7lock_session_valid),
        reinterpret_cast<const void *>(&jni_m0_check_env_code),
        reinterpret_cast<const void *>(&jni_m3_is_integrity_ok),
        reinterpret_cast<const void *>(&jni_m8_is_session_active),
        reinterpret_cast<const void *>(&jni_m15_seal_session),
        reinterpret_cast<const void *>(&jni_m22_verify_disk_apk),
        reinterpret_cast<const void *>(&jni_m26_verify_handshake),
        reinterpret_cast<const void *>(&jni_m32_issue_relay_token),
        reinterpret_cast<const void *>(&jni_m34_encrypt_relay_config),
        reinterpret_cast<const void *>(&so2_pulse::is_pulse_alive),
        reinterpret_cast<const void *>(&so2_pulse::report_pulse)
    };
    so2_shield::init_multifn_code_seal(sealedFns);
    generate_boot_challenge_once();
    init_obf_jni_table_once();
    init_lock5_elf_baseline(gBridgeMethods, sizeof(gBridgeMethods));

    static const uint8_t cls_enc[21] = {0xe0, 0xc1, 0x20, 0x47, 0x63, 0x57, 0xbd, 0x99, 0xeb, 0xe9, 0xd7, 0x34, 0x40, 0x79, 0x46, 0xe6, 0xdc, 0xd1, 0x8d, 0x11, 0x2b};
    std::string clsName = stream_decode(cls_enc, 21, 0xD9);
    jclass cls = env->FindClass(clsName.c_str());
    if (!cls) {
        return JNI_ERR;
    }
    if (env->RegisterNatives(cls, gBridgeMethods, static_cast<jint>(sizeof(gBridgeMethods) / sizeof(gBridgeMethods[0]))) != JNI_OK) {
        return JNI_ERR;
    }
    return JNI_VERSION_1_6;
}
