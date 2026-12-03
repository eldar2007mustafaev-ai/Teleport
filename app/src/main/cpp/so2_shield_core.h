#pragma once
#include <cstddef>
#include <cstdint>
#include <jni.h>

namespace so2_shield {

// Layer 9: Detect Frida / Dobby / SandHook / Whale inline trampolines in libc & internal functions
bool check_inline_hooks_clean(const void *fnA, const void *fnB, const void *fnC);

// Layer 11: Verify JNIEnv vtable pointers reside in legitimate ART/Dalvik runtime libraries
bool check_jnienv_vtable_clean(JNIEnv *env);

// Layer 12: Scan /proc/self/maps for anonymous rwxp pages containing injected ELF headers
bool scan_injected_rwx_elf();

// Layer 15: Per-thread TracerPid scan across /proc/self/task/*/status + /proc/self/cmdline package check
bool scan_all_threads_tracer_and_cmdline();

// Layer 16: Multi-function .text code checksum baseline (5 critical functions)
void init_multifn_code_seal(const void *fns[14]);
bool verify_multifn_code_seal();

// Layer 23: Verify libso2.so on disk via raw syscalls (anti-DT_NEEDED injection & path redirect)
bool verify_self_elf_on_disk(const void *symbolInSelf);

} // namespace so2_shield
