#![allow(non_camel_case_types, dead_code)]

use std::fs;

/// Hardens the Rust touch relay process against /proc/<pid>/mem dumps and non-root ptrace.
#[inline]
pub fn harden_process_anti_dump() {
    unsafe {
        libc::prctl(
            libc::PR_SET_DUMPABLE,
            0 as libc::c_ulong,
            0 as libc::c_ulong,
            0 as libc::c_ulong,
            0 as libc::c_ulong,
        );
    }
}

/// Sets neutral OEM-aligned kernel worker thread/process name in /proc/<pid>/comm.
#[inline]
pub fn set_worker_comm_name(is_xiaomi_oem: bool) {
    let name: [u8; 16] = if is_xiaomi_oem {
        *b"miui.disp.cal\0\0\0"
    } else {
        *b"vendor.hwc.cal\0\0"
    };
    unsafe {
        libc::prctl(
            libc::PR_SET_NAME,
            name.as_ptr() as libc::c_ulong,
            0 as libc::c_ulong,
            0 as libc::c_ulong,
            0 as libc::c_ulong,
        );
    }
}

#[inline]
pub fn current_uid() -> u32 {
    unsafe { libc::getuid() as u32 }
}

/// Overwrites this process's argv memory with a neutral OEM-style name so
/// /proc/<pid>/cmdline never exposes the deployed binary path or daemon flags.
/// Call only after arguments have been parsed and before forking children.
pub fn scrub_process_cmdline(neutral: &str) {
    let stat = match fs::read_to_string("/proc/self/stat") {
        Ok(s) => s,
        Err(_) => return,
    };
    let rparen = match stat.rfind(')') {
        Some(i) => i,
        None => return,
    };
    let rest = match stat.get(rparen + 2..) {
        Some(r) => r,
        None => return,
    };
    let fields: Vec<&str> = rest.split_whitespace().collect();
    // fields[0] is state (field #3). arg_start is field #48 (index 45),
    // arg_end is field #49 (index 46) in /proc/<pid>/stat. Both are virtual
    // addresses in bytes (not pages) on Linux/Android kernels.
    if fields.len() <= 46 {
        return;
    }
    let start_addr = match fields[45].parse::<u64>() {
        Ok(v) => v,
        Err(_) => return,
    };
    let end_addr = match fields[46].parse::<u64>() {
        Ok(v) => v,
        Err(_) => return,
    };
    if end_addr <= start_addr || start_addr == 0 {
        return;
    }
    let len = (end_addr - start_addr) as usize;
    if len == 0 || len > 262144 {
        return;
    }
    let bytes = neutral.as_bytes();
    let start = start_addr as *mut u8;
    unsafe {
        let mut i = 0usize;
        while i < len {
            let b = if i < bytes.len() && i + 1 < len {
                bytes[i]
            } else {
                0
            };
            core::ptr::write_volatile(start.add(i), b);
            i += 1;
        }
    }
}

/// Decodes small XOR-obfuscated byte slices at runtime using volatile reads so LLVM LTO
/// cannot constant-fold literals back into `.rodata` and static `strings` reveals nothing.
#[inline(never)]
pub fn decode_rt_str(enc: &[u8], key: u8) -> String {
    let mut out = Vec::with_capacity(enc.len());
    let k_rt = unsafe { core::ptr::read_volatile(&key) };
    let ptr = enc.as_ptr();
    for i in 0..enc.len() {
        let b = unsafe { core::ptr::read_volatile(ptr.add(i)) };
        let m = k_rt ^ (((i as u8).wrapping_mul(37)).wrapping_add(0x5B));
        out.push(b ^ m);
    }
    String::from_utf8(out).unwrap_or_default()
}

/// Polymorphic 2-key LCG + affine S-box volatile string decoder (zero `.rodata` string footprint).
#[inline(never)]
pub fn decode_rt_str2(enc: &[u8], k1: u8, k2: u8) -> String {
    let mut out = Vec::with_capacity(enc.len());
    let a = unsafe { core::ptr::read_volatile(&k1) };
    let b = unsafe { core::ptr::read_volatile(&k2) };
    let ptr = enc.as_ptr();
    let mut st = (a as u16) ^ ((b as u16) << 8) ^ 0x5A3C;
    for i in 0..enc.len() {
        st = st.wrapping_mul(25173).wrapping_add(13849).wrapping_add((i as u16).wrapping_mul(73));
        let v = unsafe { core::ptr::read_volatile(ptr.add(i)) };
        let m1 = (st >> 8) as u8;
        let m2 = (st as u8) ^ ((i as u8).wrapping_mul(43).wrapping_add(0x29));
        let c = v ^ m2;
        let orig = c.wrapping_mul(179).wrapping_add(0x6D) ^ 0xA5 ^ m1;
        out.push(orig);
    }
    String::from_utf8(out).unwrap_or_default()
}

/// Constant-time byte comparison to prevent timing side-channels.
#[inline]
pub fn ct_eq_bytes(a: &[u8], b: &[u8]) -> bool {
    if a.len() != b.len() {
        return false;
    }
    let mut diff: u8 = 0;
    for i in 0..a.len() {
        diff |= a[i] ^ b[i];
    }
    diff == 0
}

/// Scans /proc/self/status for non-zero TracerPid (anti-gdb/frida-attach on the relay daemon).
pub fn is_relay_being_traced() -> bool {
    // "/proc/self/status" XOR-encoded with key 0xA3
    const STATUS_ENC: [u8; 17] = [
        0xd7, 0x53, 0x74, 0x06, 0x2f, 0x98, 0xe9, 0x98, 0x4c, 0x6d, 0x41, 0x22, 0xc0, 0xfe, 0xb6, 0x50, 0x7b,
    ];
    let path = decode_rt_str(&STATUS_ENC, 0xA3);
    if let Ok(content) = fs::read_to_string(&path) {
        for line in content.lines() {
            if let Some(rest) = line.strip_prefix("TracerPid:") {
                if let Ok(pid) = rest.trim().parse::<i32>() {
                    if pid > 0 {
                        return true;
                    }
                }
            }
        }
    }
    false
}
