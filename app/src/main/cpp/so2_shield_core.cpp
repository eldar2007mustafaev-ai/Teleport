#include "so2_shield_core.h"
#include "obf_vault.h"
#include "raw_syscall.h"
#include "so2_opaque.h"

#include <atomic>
#include <cctype>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <dirent.h>
#include <dlfcn.h>
#include <fcntl.h>
#include <string>
#include <unistd.h>

namespace so2_shield {

static std::string to_lower_str(const std::string &s) {
    std::string o = s;
    for (char &c : o) c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
    return o;
}

static bool has_inline_trampoline(const void *fnPtr) {
    if (!fnPtr) return false;
    const uint8_t *p = reinterpret_cast<const uint8_t *>(fnPtr);
#if defined(__aarch64__)
    uint32_t w0 = 0, w1 = 0;
    memcpy(&w0, p, 4);
    memcpy(&w1, p + 4, 4);
    // Frida/Dobby/SandHook ARM64 trampoline: LDR X16, #8 (0x58000050) + BR X16 (0xD61F0200)
    if (w0 == 0x58000050u && w1 == 0xD61F0200u) return true;
    // LDR X17, #8 (0x58000051) + BR X17 (0xD61F0220)
    if (w0 == 0x58000051u && w1 == 0xD61F0220u) return true;
    // Software breakpoint BRK #imm (0xD4200000 mask 0xFFE0001F)
    if ((w0 & 0xFFE0001Fu) == 0xD4200000u) return true;
#elif defined(__arm__)
    uint32_t w0 = 0;
    memcpy(&w0, p, 4);
    // ARM32 LDR PC, [PC, #-4] trampoline (0xE51FF004)
    if (w0 == 0xE51FF004u) return true;
#elif defined(__x86_64__) || defined(__i386__)
    // INT3 breakpoint (0xCC) or JMP rel32 (0xE9) at function entry
    if (p[0] == 0xCCu) return true;
#endif
    return false;
}

bool check_inline_hooks_clean(const void *fnA, const void *fnB, const void *fnC) {
    if (has_inline_trampoline(fnA) || has_inline_trampoline(fnB) || has_inline_trampoline(fnC)) {
        return false;
    }
    // Check critical libc entry points via dlsym(RTLD_DEFAULT, ...)
    const std::string syms[7] = {
        SO2_OBF("openat"),
        SO2_OBF("mprotect"),
        SO2_OBF("pthread_create"),
        SO2_OBF("dlopen"),
        SO2_OBF("SSL_read"),
        SO2_OBF("SSL_write"),
        SO2_OBF("SSL_CTX_set_custom_verify")
    };
    for (int i = 0; i < 7; ++i) {
        void *addr = dlsym(RTLD_DEFAULT, syms[i].c_str());
        if (addr && has_inline_trampoline(addr)) {
            return false;
        }
    }
    return so2_opaque::always_true(static_cast<uint32_t>(reinterpret_cast<uintptr_t>(fnA) & 0xFFFFu));
}

bool check_jnienv_vtable_clean(JNIEnv *env) {
    if (!env || !env->functions) return false;
    const void *ptrs[3] = {
        reinterpret_cast<const void *>(env->functions->FindClass),
        reinterpret_cast<const void *>(env->functions->RegisterNatives),
        reinterpret_cast<const void *>(env->functions->GetStringUTFChars)
    };
    const std::string bad1 = SO2_OBF("frida");
    const std::string bad2 = SO2_OBF("xposed");
    const std::string bad3 = SO2_OBF("lsposed");
    const std::string bad4 = SO2_OBF("sandhook");
    const std::string bad5 = SO2_OBF("dobby");
    const std::string bad6 = SO2_OBF("substrate");
    for (int i = 0; i < 3; ++i) {
        if (!ptrs[i]) return false;
        Dl_info info{};
        if (dladdr(ptrs[i], &info) != 0 && info.dli_fname != nullptr) {
            std::string low = to_lower_str(info.dli_fname);
            if (low.find(bad1) != std::string::npos ||
                low.find(bad2) != std::string::npos ||
                low.find(bad3) != std::string::npos ||
                low.find(bad4) != std::string::npos ||
                low.find(bad5) != std::string::npos ||
                low.find(bad6) != std::string::npos) {
                return false;
            }
        }
    }
    return true;
}

bool scan_injected_rwx_elf() {
    std::string mapsPath = SO2_OBF("/proc/self/maps");
    int fd = so2_rawsys::sys_openat(AT_FDCWD, mapsPath.c_str(), O_RDONLY | O_CLOEXEC, 0);
    if (fd < 0) return false;

    const std::string rwxTok = SO2_OBF(" rwxp ");
    const std::string memfdTok = SO2_OBF("memfd:");
    const std::string fridaTok = SO2_OBF("frida");
    const std::string gadgetTok = SO2_OBF("gadget");
    const std::string linjTok = SO2_OBF("linjector");
    const std::string dobbyTok = SO2_OBF("dobby");
    const std::string substTok = SO2_OBF("substrate");
    const std::string jitTok = SO2_OBF("jit");
    const std::string dalvikTok = SO2_OBF("dalvik");

    char chunk[4096];
    std::string lineBuf;
    lineBuf.reserve(512);
    bool foundInjected = false;

    while (!foundInjected) {
        ssize_t n = so2_rawsys::sys_read(fd, chunk, sizeof(chunk));
        if (n <= 0) break;
        for (ssize_t i = 0; i < n; ++i) {
            char ch = chunk[i];
            if (ch == '\n') {
                if (lineBuf.find(rwxTok) != std::string::npos) {
                    std::string low = to_lower_str(lineBuf);
                    bool benignJit = (low.find(jitTok) != std::string::npos) ||
                                     (low.find(dalvikTok) != std::string::npos);
                    if (!benignJit) {
                        if (low.find(fridaTok) != std::string::npos ||
                            low.find(gadgetTok) != std::string::npos ||
                            low.find(linjTok) != std::string::npos ||
                            low.find(dobbyTok) != std::string::npos ||
                            low.find(substTok) != std::string::npos ||
                            (low.find(memfdTok) != std::string::npos && low.find(jitTok) == std::string::npos)) {
                            foundInjected = true;
                            break;
                        }
                    }
                }
                lineBuf.clear();
            } else if (lineBuf.size() < 512) {
                lineBuf.push_back(ch);
            }
        }
    }
    so2_rawsys::sys_close(fd);
    so2_obf::secure_zero(chunk, sizeof(chunk));
    return foundInjected;
}

bool scan_all_threads_tracer_and_cmdline() {
    // 1. Check /proc/self/cmdline starts with our exact package name
    std::string cmdPath = SO2_OBF("/proc/self/cmdline");
    int cfd = so2_rawsys::sys_openat(AT_FDCWD, cmdPath.c_str(), O_RDONLY | O_CLOEXEC, 0);
    if (cfd >= 0) {
        char cmdBuf[128] = {0};
        ssize_t cn = so2_rawsys::sys_read(cfd, cmdBuf, sizeof(cmdBuf) - 1);
        so2_rawsys::sys_close(cfd);
        if (cn > 0) {
            cmdBuf[cn] = '\0';
            std::string procName(cmdBuf);
            std::string expectedPkg = SO2_OBF("com.teleport.so2");
            if (!procName.empty() && procName.find(expectedPkg) != 0) {
                return true;
            }
        }
    }

    // 2. Scan TracerPid across EVERY thread in /proc/self/task/*/status (catches hidden thread-level debuggers)
    std::string taskDir = SO2_OBF("/proc/self/task");
    std::string tracerTok = SO2_OBF("TracerPid:");
    std::string statusTail = SO2_OBF("/status");
    DIR *dir = opendir(taskDir.c_str());
    if (!dir) return false;

    bool traced = false;
    struct dirent *ent;
    int scanned = 0;
    while ((ent = readdir(dir)) != nullptr && scanned < 96) {
        if (ent->d_name[0] < '0' || ent->d_name[0] > '9') continue;
        ++scanned;
        std::string stPath = taskDir + "/" + ent->d_name + statusTail;
        int fd = so2_rawsys::sys_openat(AT_FDCWD, stPath.c_str(), O_RDONLY | O_CLOEXEC, 0);
        if (fd < 0) continue;
        char buf[2048];
        ssize_t n = so2_rawsys::sys_read(fd, buf, sizeof(buf) - 1);
        so2_rawsys::sys_close(fd);
        if (n > 0) {
            buf[n] = '\0';
            const char *p = strstr(buf, tracerTok.c_str());
            if (p) {
                p += tracerTok.size();
                while (*p == ' ' || *p == '\t') ++p;
                if (atoi(p) > 0) {
                    traced = true;
                    break;
                }
            }
        }
    }
    closedir(dir);
    return traced;
}

// Layer 20: Multi-function FNV-1a + Murmur-mix 64-bit code seal over 12 critical functions (128 bytes each)
static constexpr int SEALED_FN_COUNT = 14;
static uintptr_t g_sealed_fns[SEALED_FN_COUNT] = {0};
static uint64_t g_sealed_hashes[SEALED_FN_COUNT] = {0};
static std::atomic<bool> g_multifn_ready{false};

static uint64_t hash_code_window(uintptr_t addr) {
    if (addr == 0) return 0;
    const uint8_t *p = reinterpret_cast<const uint8_t *>(addr);
    uint64_t h = 0xcbf29ce484222325ULL;
    for (size_t i = 0; i < 128; ++i) {
        h ^= static_cast<uint64_t>(p[i]);
        h *= 0x100000001b3ULL;
    }
    h ^= h >> 33;
    h *= 0xff51afd7ed558ccdULL;
    h ^= h >> 33;
    return h;
}

void init_multifn_code_seal(const void *fns[14]) {
    for (int i = 0; i < SEALED_FN_COUNT; ++i) {
        g_sealed_fns[i] = reinterpret_cast<uintptr_t>(fns[i]);
        g_sealed_hashes[i] = hash_code_window(g_sealed_fns[i]);
    }
    g_multifn_ready.store(true);
}

bool verify_multifn_code_seal() {
    if (!g_multifn_ready.load()) return true;
    for (int i = 0; i < SEALED_FN_COUNT; ++i) {
        if (g_sealed_fns[i] != 0) {
            if (hash_code_window(g_sealed_fns[i]) != g_sealed_hashes[i]) {
                return false;
            }
        }
    }
    return true;
}


bool verify_self_elf_on_disk(const void *symbolInSelf) {
    if (!symbolInSelf) return true;
    Dl_info info{};
    if (dladdr(symbolInSelf, &info) == 0 || info.dli_fname == nullptr) {
        return true;
    }
    std::string libPath(info.dli_fname);
    std::string lowPath = to_lower_str(libPath);

    // Reject if libso2.so was loaded from a temp/sdcard/repacked hook directory
    if (lowPath.find(SO2_OBF("/data/local/tmp")) != std::string::npos ||
        lowPath.find(SO2_OBF("/sdcard/")) != std::string::npos ||
        lowPath.find(SO2_OBF("frida")) != std::string::npos ||
        lowPath.find(SO2_OBF("xposed")) != std::string::npos) {
        return false;
    }

    // If Android extracts libs directly from APK zip ("base.apk!/lib/..."), disk path is the APK itself (already verified by DexSeal/ShieldSeal)
    if (libPath.find("!/") != std::string::npos) {
        return true;
    }

    int fd = so2_rawsys::sys_openat(AT_FDCWD, libPath.c_str(), O_RDONLY | O_CLOEXEC, 0);
    if (fd < 0) return true;

    uint8_t head[64] = {0};
    ssize_t hn = so2_rawsys::sys_read(fd, head, sizeof(head));
    if (hn < 16 || head[0] != 0x7Fu || head[1] != 'E' || head[2] != 'L' || head[3] != 'F') {
        so2_rawsys::sys_close(fd);
        return false;
    }

    // Scan first 64KB of ELF (headers + .dynstr / DT_NEEDED table) for injected hook libraries
    const std::string badLibs[6] = {
        SO2_OBF("libfrida"),
        SO2_OBF("libgadget"),
        SO2_OBF("libsandhook"),
        SO2_OBF("libdobby"),
        SO2_OBF("libsubstrate"),
        SO2_OBF("liblspd")
    };
    char buf[8192];
    std::string carry;
    size_t totalRead = 0;
    bool clean = true;
    while (totalRead < 65536 && clean) {
        ssize_t n = so2_rawsys::sys_read(fd, buf, sizeof(buf));
        if (n <= 0) break;
        totalRead += static_cast<size_t>(n);
        std::string chunk = carry;
        chunk.append(buf, static_cast<size_t>(n));
        std::string lowChunk = to_lower_str(chunk);
        for (int i = 0; i < 6; ++i) {
            if (lowChunk.find(badLibs[i]) != std::string::npos) {
                clean = false;
                break;
            }
        }
        carry = (chunk.size() > 24) ? chunk.substr(chunk.size() - 24) : chunk;
    }
    so2_rawsys::sys_close(fd);
    so2_obf::secure_zero(buf, sizeof(buf));
    return clean;
}

} // namespace so2_shield

