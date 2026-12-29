use hmac::{Hmac, Mac};
use sha2::{Digest, Sha256};
use so2_fortress_rt::{ct_eq_bytes, decode_rt_str};
use std::ffi::CString;
use std::fs;
use std::mem::zeroed;
use std::time::SystemTime;

type HmacSha256 = Hmac<Sha256>;

pub fn pid_path() -> String { decode_rt_str(&[0xe5, 0x75, 0x55, 0x2f, 0x1f, 0xaa, 0xc4, 0xa0, 0x71, 0x58, 0x30, 0x4c, 0xf2, 0xc0, 0x80, 0x38, 0x14, 0x29, 0x13, 0xd4, 0xca, 0x9c, 0x6b, 0x4f, 0x1d, 0x0a, 0xed, 0xbf, 0xd8, 0x6d], 0x91) }
pub fn stat_path() -> String { decode_rt_str(&[0xe7, 0x77, 0x57, 0x2d, 0x1d, 0xa8, 0xc6, 0xa2, 0x73, 0x5a, 0x32, 0x4e, 0xf0, 0xc2, 0x82, 0x3a, 0x16, 0x2b, 0x11, 0xd6, 0xc8, 0x9e, 0x69, 0x4d, 0x1f, 0x08, 0xef, 0xbd, 0xda, 0x6c], 0x93) }
pub fn cfg_path() -> String { decode_rt_str(&[0xe1, 0x71, 0x51, 0x2b, 0x1b, 0xae, 0xc0, 0xa4, 0x75, 0x5c, 0x34, 0x48, 0xf6, 0xc4, 0x84, 0x3c, 0x10, 0x2d, 0x17, 0xd0, 0xce, 0x98, 0x6f, 0x4b, 0x19, 0x0e, 0xe9, 0xbb, 0xdc, 0x7a], 0x95) }
pub const CLONE_NAME: &str = "hwc_ts";
pub const ENGINE_VER: u32 = 141;

#[inline]
pub fn realtime_sec() -> i64 {
    let mut ts: libc::timespec = unsafe { zeroed() };
    if unsafe { libc::clock_gettime(libc::CLOCK_REALTIME, &mut ts) } == 0 {
        ts.tv_sec as i64
    } else {
        0
    }
}

/// Audited RustCrypto HMAC-SHA256 (replaces hand-rolled SHA-256/HMAC).
fn hmac_sha256(key: &[u8], msg: &[u8]) -> [u8; 32] {
    let mut out = [0u8; 32];
    if let Ok(mut mac) = <HmacSha256 as Mac>::new_from_slice(key) {
        mac.update(msg);
        let bytes = mac.finalize().into_bytes();
        out.copy_from_slice(&bytes);
    }
    out
}

fn to_hex_lower(bytes: &[u8]) -> String {
    const HEX: &[u8; 16] = b"0123456789abcdef";
    let mut out = String::with_capacity(bytes.len() * 2);
    for &b in bytes {
        out.push(HEX[(b >> 4) as usize] as char);
        out.push(HEX[(b & 0x0F) as usize] as char);
    }
    out
}

fn from_hex(hex: &str) -> Option<Vec<u8>> {
    let bytes = hex.as_bytes();
    if bytes.len() % 2 != 0 {
        return None;
    }
    let mut out = Vec::with_capacity(bytes.len() / 2);
    let hex_val = |c: u8| -> Option<u8> {
        match c {
            b'0'..=b'9' => Some(c - b'0'),
            b'a'..=b'f' => Some(c - b'a' + 10),
            b'A'..=b'F' => Some(c - b'A' + 10),
            _ => None,
        }
    };
    let mut i = 0;
    while i < bytes.len() {
        let hi = hex_val(bytes[i])?;
        let lo = hex_val(bytes[i + 1])?;
        out.push((hi << 4) | lo);
        i += 2;
    }
    Some(out)
}

fn ct_eq(a: &[u8], b: &[u8]) -> bool {
    if a.len() != b.len() {
        return false;
    }
    let mut diff: u8 = 0;
    for i in 0..a.len() {
        diff |= a[i] ^ b[i];
    }
    diff == 0
}

// XOR-obfuscated 32-byte shared launch secret (must match jni_m32_issue_relay_token in so2_native.cpp!)
const RELAY_SECRET_ENC: [u8; 32] = [
    0x61, 0x3b, 0xef, 0x05, 0x76, 0x26, 0x3d, 0x34,
    0x6e, 0x15, 0xf3, 0xe7, 0xa8, 0x5c, 0x75, 0x6b,
    0x78, 0xa6, 0x5b, 0x62, 0xe5, 0x45, 0x67, 0x89,
    0x51, 0x03, 0x35, 0x89, 0x52, 0xb1, 0xda, 0x84,
];

// XOR-obfuscated 32-byte config cipher secret (must match jni_m34_encrypt_relay_config in so2_native.cpp!)
const CFG_SECRET_ENC: [u8; 32] = [
    0x93, 0x4f, 0x28, 0xb1, 0x5c, 0xe4, 0x17, 0x8a,
    0x3d, 0xf0, 0x62, 0xc9, 0x05, 0x7e, 0xab, 0x44,
    0xd1, 0x26, 0x89, 0x53, 0xbe, 0x10, 0x74, 0xc8,
    0x3f, 0x9a, 0x65, 0xe2, 0x1b, 0x84, 0x4d, 0xf7,
];

fn decode_relay_secret() -> [u8; 32] {
    let mut out = [0u8; 32];
    for i in 0..32 {
        let mask = 0xA7u8 ^ ((i as u8).wrapping_mul(37).wrapping_add(0x1D));
        out[i] = RELAY_SECRET_ENC[i] ^ mask;
    }
    out
}

fn decode_cfg_secret() -> [u8; 32] {
    let mut out = [0u8; 32];
    for i in 0..32 {
        let mask = 0x5Cu8 ^ ((i as u8).wrapping_mul(43).wrapping_add(0x2B));
        out[i] = CFG_SECRET_ENC[i] ^ mask;
    }
    out
}

/// Verifies a time-bound HMAC-SHA256 launch token issued by libso2.so (m32) via stdin pipe.
/// Token format: "TP75:<epoch_sec>:<nonce_hex>:<hmac_hex>"
pub fn verify_launch_token(token_line: &str, mode_arg: &str) -> bool {
    let trimmed = token_line.trim();
    let mut parts = trimmed.split(':');
    let prefix = match parts.next() {
        Some(p) if p == so2_fortress_rt::decode_rt_str2(&[0x69, 0x0a, 0xf6, 0x06], 0x5f, 0x52) || p == so2_fortress_rt::decode_rt_str2(&[0xeb, 0x30, 0xa2, 0xf6], 0xf7, 0x3d) => p,
        _ => return false,
    };
    let ts_str = match parts.next() {
        Some(s) if !s.is_empty() => s,
        _ => return false,
    };
    let nonce_str = match parts.next() {
        Some(s) if s.len() >= 8 && s.len() <= 64 => s,
        _ => return false,
    };
    let sig_hex = match parts.next() {
        Some(s) if s.len() == 64 => s,
        _ => return false,
    };
    if parts.next().is_some() {
        return false;
    }

    let token_ts = match ts_str.parse::<i64>() {
        Ok(v) if v > 1_600_000_000 => v,
        _ => return false,
    };
    let now_ts = realtime_sec();
    // Fail-closed: если часы устройства стоят «в прошлом» (севшая RTC-батарея,
    // сброс после прошивки), окно анти-replay НЕ отключается — токен отклоняется.
    if now_ts <= 1_600_000_000 {
        return false;
    }
    let skew = (now_ts - token_ts).abs();
    if skew > 45 {
        return false;
    }

    let secret = decode_relay_secret();
    let material = format!("{}|{}|{}|{}", prefix, mode_arg, ts_str, nonce_str);
    let expected = hmac_sha256(&secret, material.as_bytes());
    let expected_hex = to_hex_lower(&expected);
    ct_eq_bytes(expected_hex.as_bytes(), sig_hex.to_ascii_lowercase().as_bytes())
}

/// Verifies HMAC-SHA256 and decrypts "TP76CFG:<nonce_hex>:<cipher_hex>:<hmac_hex>" live config.
pub fn decrypt_and_verify_config(raw: &str) -> Option<String> {
    let trimmed = raw.trim();
    if !trimmed.starts_with(&so2_fortress_rt::decode_rt_str2(&[0xdf, 0xc6, 0xb0, 0xc5, 0xf5, 0xdc, 0x57, 0xc1], 0x1b, 0x6f)) {
        return None;
    }
    let mut parts = trimmed.split(':');
    let _prefix = parts.next()?;
    let nonce_hex = parts.next()?;
    let cipher_hex = parts.next()?;
    let mac_hex = parts.next()?;
    if parts.next().is_some() || nonce_hex.len() != 32 || mac_hex.len() != 64 || cipher_hex.is_empty() {
        return None;
    }

    let secret = decode_cfg_secret();
    let mac_input = format!("{}{}|{}", decode_rt_str(&[0xce, 0x11, 0x53, 0x3d, 0x6d, 0x93, 0xbf, 0xe3], 0xc1), nonce_hex, cipher_hex);
    let expected_mac = to_hex_lower(&hmac_sha256(&secret, mac_input.as_bytes()));
    if !ct_eq(expected_mac.as_bytes(), mac_hex.to_ascii_lowercase().as_bytes()) {
        return None;
    }

    let nonce_bytes = from_hex(nonce_hex)?;
    let mut plain = from_hex(cipher_hex)?;
    let mut blk_idx: u32 = 0;
    let mut offset: usize = 0;
    while offset < plain.len() {
        let mut h = Sha256::new();
        h.update(&secret);
        h.update(&nonce_bytes);
        h.update(&blk_idx.to_be_bytes());
        let ks = h.finalize();
        let take = (plain.len() - offset).min(32);
        for j in 0..take {
            plain[offset + j] ^= ks[j];
        }
        offset += take;
        blk_idx = blk_idx.wrapping_add(1);
    }
    String::from_utf8(plain).ok()
}

// ============================================================================
// Live Hot-Reload Tuning Config
// ============================================================================
#[derive(Copy, Clone)]
pub struct RelayTuningConfig {
    pub deadzone_px: f32,
    pub strict_1x_distance: bool,
    pub recoil_grip: bool,
    pub chunk_divisor: i32,
    // v75 pro mechanics
    pub game_aware: bool,
    pub axis_scale_x: f32,
    pub axis_scale_y: f32,
    // v76 pro mechanics + Silent Degrade Trap
    pub spike_filter: bool,
    pub degrade_trap: bool,
    pub server_pulse_ok: bool,
    pub preset_id: u8,
    // v80 Razor playable crisp-chunk & step-quantization (ONLY enabled on hyper_direct!)
    pub crisp_chunk_mode: bool,
    // 0 = full screen, 1 = right half, 2 = landscape-only right half x 1/3 height (Razor PRO v82)
    // v115 Pro DSP: 2nd Noise Cutoff (nz) + 1-Frame Predict (1.00x) + Settle Damp + SnapDeg + Straighten + KDec
    pub noise_zone_px: f32,
    // v116 Pro DSP: Hand Anti-Tremor + Strict-1.00x MicroBoost (0 inertia)
    // v119 FixSens-style per-profile tunable parameters
    pub gain: f32,
    pub gain_x: f32,
    pub gain_y: f32,
    pub chunk_px: f32,
    // v240 crispness essentials: snap radius gate, lateral snap cap, high-speed flick chunking threshold
    pub dep_chain_ok: bool,
    /// v373 UDP Gyro auth: per-launch key (hex u64). 0 = legacy unauthenticated mode.
    pub gyro_key: u64,
}

impl Default for RelayTuningConfig {
    fn default() -> Self {
        Self {
            deadzone_px: 0.60,
            strict_1x_distance: true,
            recoil_grip: true,
            chunk_divisor: 56,
            game_aware: false,
            axis_scale_x: 1.0,
            axis_scale_y: 1.0,
            spike_filter: true,
            degrade_trap: false,
            server_pulse_ok: true,
            preset_id: 1,
            crisp_chunk_mode: false,
            noise_zone_px: 0.00,
            gain: 1.00,
            gain_x: 1.00,
            gain_y: 1.00,
            chunk_px: 60.0,
            dep_chain_ok: true,
            gyro_key: 0,
        }
    }
}

impl RelayTuningConfig {
    pub fn clamp_safe(&mut self) {
        self.deadzone_px = self.deadzone_px.clamp(0.0, 4.0);
        self.chunk_divisor = self.chunk_divisor.clamp(32, 120);
        self.strict_1x_distance = true;
        self.axis_scale_x = 1.0;
        self.axis_scale_y = 1.0;
        // Max-safety bounds for v115 DSP mechanics (organic, zero robotic rails, strict 1.00x!)
        self.noise_zone_px = self.noise_zone_px.clamp(0.0, 8.0);
        self.gain = self.gain.clamp(0.50, 3.60);
        self.gain_x = self.gain_x.clamp(0.70, 1.50);
        self.gain_y = self.gain_y.clamp(0.70, 1.50);
        self.chunk_px = self.chunk_px.clamp(0.0, 60.0);
    }

    pub fn parse_kv(text: &str) -> Self {
        let mut cfg = Self::default();
        for raw_line in text.lines() {
            let line = raw_line.trim();
            if line.is_empty() || line.starts_with('#') {
                continue;
            }
            if let Some((k, v)) = line.split_once('=') {
                let key = k.trim();
                let val = v.trim();
                let as_bool = val != so2_fortress_rt::decode_rt_str2(&[0x20], 0x3a, 0xec).as_str() && val != so2_fortress_rt::decode_rt_str2(&[0x67, 0xf5, 0x24, 0x96, 0x7d], 0x5a, 0x52).as_str();
                if key == so2_fortress_rt::decode_rt_str2(&[0xe1, 0xa5, 0xde, 0x43, 0x48, 0x13, 0x63, 0xfe, 0xba, 0xc8, 0x2a], 0x5e, 0xcb) {
                    if let Ok(n) = val.parse::<f32>() { cfg.deadzone_px = n; }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0x20, 0x00, 0xfa, 0xc8, 0xb9, 0x4a, 0x3e, 0x6f, 0x39], 0x44, 0x84) {
                    cfg.strict_1x_distance = as_bool
                } else if key == so2_fortress_rt::decode_rt_str2(&[0x26, 0x92, 0xf8, 0xa0, 0xb9, 0x38, 0x3a, 0x83, 0x9a, 0x69, 0x4d], 0x2f, 0xcd) {
                    cfg.recoil_grip = as_bool
                } else if key == so2_fortress_rt::decode_rt_str2(&[0x8a, 0x03, 0x2b, 0x36, 0x8e, 0x96, 0x41, 0x7d, 0xe5], 0xd9, 0x08) {
                    if let Ok(n) = val.parse::<i32>() { cfg.chunk_divisor = n; }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0x96, 0xbc, 0x9a, 0xa6, 0x0f, 0x5e, 0xa8, 0xf8, 0x8b, 0x97], 0x7e, 0x1d) {
                    cfg.game_aware = as_bool
                } else if key == so2_fortress_rt::decode_rt_str2(&[0xd9, 0x3e, 0x86, 0x4c, 0x22, 0x00, 0x5f, 0x0d, 0x6b, 0x9d, 0x89, 0xc3], 0x57, 0x78) {
                    if let Ok(n) = val.parse::<f32>() { cfg.axis_scale_x = n; }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0x7f, 0x45, 0x7a, 0x3a, 0x06, 0x5b, 0x08, 0xf2, 0xdf, 0xf7, 0xa4, 0xf2], 0xa0, 0x37) {
                    if let Ok(n) = val.parse::<f32>() { cfg.axis_scale_y = n; }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0xbb, 0x2a, 0xa5, 0xec, 0x64, 0xf1, 0xde, 0x24, 0x73, 0xce, 0x4d, 0x46], 0x72, 0x71) {
                    cfg.spike_filter = as_bool
                } else if key == so2_fortress_rt::decode_rt_str2(&[0x0b, 0xd4, 0x20, 0xda, 0x19, 0xb5, 0xf7, 0x5f, 0x57, 0x17, 0x04, 0x3a, 0x2e, 0xd3, 0x49], 0x19, 0x09) {
                    cfg.server_pulse_ok = as_bool
                } else if key == so2_fortress_rt::decode_rt_str2(&[0xd1, 0x4b, 0xea, 0x88, 0xac, 0x60, 0xab, 0x69, 0x1a, 0xcc, 0xf7, 0x2c], 0x67, 0x48) {
                    cfg.degrade_trap = as_bool
                } else if key == so2_fortress_rt::decode_rt_str2(&[0xf8, 0x37, 0x2d, 0x71, 0x66, 0xc8, 0x6c, 0xb8, 0xc4], 0x9a, 0x77) {
                    if let Ok(n) = val.parse::<u8>() { cfg.preset_id = n; }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0xa5, 0x0f, 0x1d, 0x33, 0x18, 0xa3, 0x6e, 0x31, 0x69, 0xe4, 0xe5, 0x75, 0x44, 0xa9, 0x77, 0xa4], 0xb9, 0x8b) {
                    cfg.crisp_chunk_mode = as_bool
                } else if key == so2_fortress_rt::decode_rt_str2(&[0x26, 0x2d, 0xfc, 0x2a, 0xda, 0xf9, 0x87, 0xa3, 0x6d, 0x26, 0x5f, 0xee, 0xa8], 0x5b, 0xf1) {
                    if let Ok(n) = val.parse::<f32>() { cfg.noise_zone_px = n; }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0xe7, 0x32, 0xa0, 0x9e], 0x48, 0x6a) {
                    if let Ok(n) = val.parse::<f32>() { cfg.gain = n; }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0x93, 0xba, 0xda, 0x31, 0xd7, 0xb0], 0x2f, 0x59) {
                    if let Ok(n) = val.parse::<f32>() { cfg.gain_x = n; }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0xd7, 0x28, 0x6c, 0x15, 0xa9, 0x23], 0xab, 0x75) {
                    if let Ok(n) = val.parse::<f32>() { cfg.gain_y = n; }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0xa5, 0x84, 0xa7, 0x9b, 0x47, 0xea, 0xde, 0x06], 0xac, 0x6b) {
                    if let Ok(n) = val.parse::<f32>() { cfg.chunk_px = n; }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0x74, 0xfa, 0xda, 0x29, 0xcd, 0x3d, 0x39, 0x1a, 0xb0], 0xbf, 0x94) {
                    if let Ok(got) = u32::from_str_radix(val, 16) {
                            let mut h: u32 = 0x811C9DC5u32;
                            let mix = |st: &mut u32, v: u32| {
                                *st ^= v;
                                *st = st.wrapping_mul(0x01000193u32);
                                *st ^= *st >> 13;
                            };
                            mix(&mut h, 0x54503132u32);
                            mix(&mut h, ENGINE_VER);
                            mix(&mut h, cfg.preset_id as u32);
                            mix(&mut h, if cfg.server_pulse_ok { 0xA5A5u32 } else { 0x5A5Au32 });
                            mix(&mut h, if cfg.degrade_trap { 0xDEADu32 } else { 0x1337u32 });
                            mix(&mut h, 0x7777u32);
                            cfg.dep_chain_ok = got == h;
                            if !cfg.dep_chain_ok {
                                cfg.degrade_trap = true;
                            }
                        } else {
                            cfg.dep_chain_ok = false;
                            cfg.degrade_trap = true;
                        }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0xa9, 0xa1, 0xd1, 0x11, 0x0c, 0x42, 0xc6, 0xdb], 0x7a, 0x11) {
                    // v373 gyro_key: per-launch hex-ключ аутентификации UDP-пакетов (0 = legacy)
                    if let Ok(n) = u64::from_str_radix(val, 16) {
                        cfg.gyro_key = n;
                    }
                }
            }
        }
        cfg.clamp_safe();
        cfg
    }
}

pub struct LiveConfigWatcher {
    last_mtime: Option<SystemTime>,
    last_raw: String,
    pub reload_count: u64,
}

impl LiveConfigWatcher {
    pub fn new() -> Self {
        Self {
            last_mtime: None,
            last_raw: String::new(),
            reload_count: 0,
        }
    }

    pub fn poll_reload(&mut self, force: bool, current: &mut RelayTuningConfig) -> bool {
        let cfg_p = cfg_path();
        let mtime = fs::metadata(&cfg_p).ok().and_then(|m| m.modified().ok());
        if let Ok(raw) = fs::read_to_string(&cfg_p) {
            if !force && raw == self.last_raw {
                return false;
            }
            self.last_mtime = mtime;
            // Fortress v76: STRICTLY require authenticated TP76CFG encrypted config!
            if let Some(plain) = decrypt_and_verify_config(&raw) {
                self.last_raw = raw;
                *current = RelayTuningConfig::parse_kv(&plain);
                self.reload_count += 1;
                return true;
            }
        }
        false
    }
}



pub fn unlink_file(path: &str) {
    if let Ok(cpath) = CString::new(path) {
        unsafe { libc::unlink(cpath.as_ptr()); }
    }
}

// --- Symlink-safe file writes ---
// Файлы состояния лежат в /data/local/tmp, куда может писать любой shell-uid
// (например, другая Shizuku-апка). fs::write следует по symlink'ам, что даёт
// атакующему примитив перезаписи произвольного файла от root. Поэтому все
// записи идут через open(..., O_NOFOLLOW) + write через fd + fchmod по fd.
// rename поверх symlink заменяет сам symlink, а не его цель.

fn write_all_fd(fd: libc::c_int, mut data: &[u8]) -> bool {
    while !data.is_empty() {
        let n = unsafe { libc::write(fd, data.as_ptr() as *const libc::c_void, data.len()) };
        if n < 0 {
            if std::io::Error::last_os_error().raw_os_error() == Some(libc::EINTR) {
                continue;
            }
            return false;
        }
        if n == 0 {
            return false;
        }
        data = &data[n as usize..];
    }
    true
}

fn open_nofollow_trunc(path: &str) -> libc::c_int {
    let Ok(cpath) = CString::new(path) else {
        return -1;
    };
    let flags = libc::O_WRONLY | libc::O_CREAT | libc::O_TRUNC | libc::O_NOFOLLOW;
    unsafe { libc::open(cpath.as_ptr(), flags, 0o600 as libc::c_uint) }
}

pub fn write_pid_file() {
    let p = pid_path();
    let pid_str = format!("{}\n", unsafe { libc::getpid() });
    let fd = open_nofollow_trunc(&p);
    if fd >= 0 {
        let _ = write_all_fd(fd, pid_str.as_bytes());
        unsafe {
            libc::fchmod(fd, 0o600);
            libc::close(fd);
        }
    }
}

pub fn write_status_json(json: &str) {
    let sp = stat_path();
    let tmp_path = format!("{}.t", sp);
    let fd = open_nofollow_trunc(&tmp_path);
    if fd >= 0 {
        let ok = write_all_fd(fd, json.as_bytes());
        unsafe {
            libc::fchmod(fd, 0o600);
            libc::close(fd);
        }
        if ok {
            let _ = fs::rename(&tmp_path, &sp);
        }
    }
}

pub struct TelemetrySnapshot<'a> {
    pub ok: bool,
    pub status: &'a str,
    pub mode_name: &'a str,
    pub preset_id: u8,
    pub node: &'a str,
    pub events: u64,
    pub chunks_sent: u64,
    pub jerks_fired: u64,
    pub spikes_blocked: u64,
    pub reconnects: u64,
    pub hw_hz: u32,
    pub surface_rot: u8,
    pub game_active: bool,
    pub strict_1x: bool,
    pub degraded: bool,
    pub cfg_reloads: u64,
    pub err_msg: &'a str,
}

pub fn build_stat_json(s: &TelemetrySnapshot<'_>) -> String {
    let pid = unsafe { libc::getpid() };
    format!(
        "{{\"ok\":{},\"pid\":{},\"status\":\"{}\",\"relay_live\":{},\"engine\":\"hw_cal\",\"ver\":{},\"node\":\"{}\",\"clone\":\"{}\",\"mode\":\"{}\",\"preset_id\":{},\"events\":{},\"chunks_sent\":{},\"jerks\":{},\"spikes_blocked\":{},\"reconnects\":{},\"hw_hz\":{},\"rot\":{},\"game_active\":{},\"strict_1x\":{},\"degraded\":{},\"cfg_reloads\":{},\"error\":\"{}\"}}",
        if s.ok { "true" } else { "false" },
        pid,
        s.status,
        if s.ok { "true" } else { "false" },
        ENGINE_VER,
        s.node,
        CLONE_NAME,
        s.mode_name,
        s.preset_id,
        s.events,
        s.chunks_sent,
        s.jerks_fired,
        s.spikes_blocked,
        s.reconnects,
        s.hw_hz,
        s.surface_rot,
        if s.game_active { "true" } else { "false" },
        if s.strict_1x { "true" } else { "false" },
        if s.degraded { "true" } else { "false" },
        s.cfg_reloads,
        s.err_msg
    )
}



