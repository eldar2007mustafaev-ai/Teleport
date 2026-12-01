#pragma once

#include <cstddef>
#include <cstdint>
#include <fcntl.h>
#include <sys/syscall.h>
#include <unistd.h>

#ifndef AT_FDCWD
#define AT_FDCWD (-100)
#endif

namespace so2_rawsys {

#if defined(__aarch64__)

static inline long raw_syscall6(long nr, long a0, long a1, long a2, long a3, long a4, long a5) {
    register long x8 __asm__("x8") = nr;
    register long x0 __asm__("x0") = a0;
    register long x1 __asm__("x1") = a1;
    register long x2 __asm__("x2") = a2;
    register long x3 __asm__("x3") = a3;
    register long x4 __asm__("x4") = a4;
    register long x5 __asm__("x5") = a5;
    __asm__ volatile(
        "svc #0"
        : "+r"(x0)
        : "r"(x1), "r"(x2), "r"(x3), "r"(x4), "r"(x5), "r"(x8)
        : "memory", "cc"
    );
    return x0;
}

#elif defined(__x86_64__)

static inline long raw_syscall6(long nr, long a0, long a1, long a2, long a3, long a4, long a5) {
    long ret;
    register long r10 __asm__("r10") = a3;
    register long r8  __asm__("r8")  = a4;
    register long r9  __asm__("r9")  = a5;
    __asm__ volatile(
        "syscall"
        : "=a"(ret)
        : "a"(nr), "D"(a0), "S"(a1), "d"(a2), "r"(r10), "r"(r8), "r"(r9)
        : "rcx", "r11", "memory"
    );
    return ret;
}

#else

static inline long raw_syscall6(long nr, long a0, long a1, long a2, long a3, long a4, long a5) {
    return syscall(nr, a0, a1, a2, a3, a4, a5);
}

#endif

static inline int sys_openat(int dirfd, const char *path, int flags, int mode) {
    long r = raw_syscall6(__NR_openat, static_cast<long>(dirfd),
                          reinterpret_cast<long>(path),
                          static_cast<long>(flags),
                          static_cast<long>(mode), 0, 0);
    return r < 0 ? -1 : static_cast<int>(r);
}

static inline ssize_t sys_read(int fd, void *buf, size_t count) {
    long r = raw_syscall6(__NR_read, static_cast<long>(fd),
                          reinterpret_cast<long>(buf),
                          static_cast<long>(count), 0, 0, 0);
    return r < 0 ? -1 : static_cast<ssize_t>(r);
}

static inline ssize_t sys_pread(int fd, void *buf, size_t count, off_t offset) {
#if defined(__aarch64__) || defined(__x86_64__)
    long r = raw_syscall6(__NR_pread64, static_cast<long>(fd),
                          reinterpret_cast<long>(buf),
                          static_cast<long>(count),
                          static_cast<long>(offset), 0, 0);
    return r < 0 ? -1 : static_cast<ssize_t>(r);
#else
    return pread(fd, buf, count, offset);
#endif
}

static inline int sys_faccessat(int dirfd, const char *path, int mode) {
    long r = raw_syscall6(__NR_faccessat, static_cast<long>(dirfd),
                          reinterpret_cast<long>(path),
                          static_cast<long>(mode), 0, 0, 0);
    return r < 0 ? -1 : 0;
}

static inline int sys_close(int fd) {
    long r = raw_syscall6(__NR_close, static_cast<long>(fd), 0, 0, 0, 0, 0);
    return r < 0 ? -1 : static_cast<int>(r);
}

static inline ssize_t sys_readlinkat(int dirfd, const char *path, char *buf, size_t bufsiz) {
    long r = raw_syscall6(__NR_readlinkat, static_cast<long>(dirfd),
                          reinterpret_cast<long>(path),
                          reinterpret_cast<long>(buf),
                          static_cast<long>(bufsiz), 0, 0);
    return r < 0 ? -1 : static_cast<ssize_t>(r);
}

static inline int sys_getpid() {
    long r = raw_syscall6(__NR_getpid, 0, 0, 0, 0, 0, 0);
    return static_cast<int>(r);
}

static inline int sys_kill(int pid, int sig) {
    long r = raw_syscall6(__NR_kill, static_cast<long>(pid), static_cast<long>(sig), 0, 0, 0, 0);
    return r < 0 ? -1 : static_cast<int>(r);
}

} // namespace so2_rawsys
