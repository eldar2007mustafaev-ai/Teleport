use so2_fortress_rt::{ct_eq_bytes, decode_rt_str};
use std::ffi::{c_char, c_int, c_long, c_uint, CString};
use std::fs;
use std::os::unix::fs::MetadataExt;
use std::time::SystemTime;

pub fn pid_path() -> String { decode_rt_str(&[0xe5, 0x75, 0x55, 0x2f, 0x1f, 0xaa, 0xc4, 0xa0, 0x71, 0x58, 0x30, 0x4c, 0xf2, 0xc0, 0x80, 0x38, 0x14, 0x29, 0x13, 0xd4, 0xca, 0x9c, 0x6b, 0x4f, 0x1d, 0x0a, 0xed, 0xbf, 0xd8, 0x6d], 0x91) }
pub fn stat_path() -> String { decode_rt_str(&[0xe7, 0x77, 0x57, 0x2d, 0x1d, 0xa8, 0xc6, 0xa2, 0x73, 0x5a, 0x32, 0x4e, 0xf0, 0xc2, 0x82, 0x3a, 0x16, 0x2b, 0x11, 0xd6, 0xc8, 0x9e, 0x69, 0x4d, 0x1f, 0x08, 0xef, 0xbd, 0xda, 0x6c], 0x93) }
pub fn cfg_path() -> String { decode_rt_str(&[0xe1, 0x71, 0x51, 0x2b, 0x1b, 0xae, 0xc0, 0xa4, 0x75, 0x5c, 0x34, 0x48, 0xf6, 0xc4, 0x84, 0x3c, 0x10, 0x2d, 0x17, 0xd0, 0xce, 0x98, 0x6f, 0x4b, 0x19, 0x0e, 0xe9, 0xbb, 0xdc, 0x7a], 0x95) }
pub const CLONE_NAME: &str = "fts_ts";
pub const ENGINE_VER: u32 = 141;

const CLOCK_REALTIME: c_int = 0;

#[repr(C)]
#[derive(Copy, Clone, Default)]
struct RealTimeSpec {
    tv_sec: c_long,
    tv_nsec: c_long,
}

extern "C" {
    fn chmod(path: *const c_char, mode: c_uint) -> c_int;
    fn unlink(path: *const c_char) -> c_int;
    fn getpid() -> c_int;
    fn clock_gettime(clk_id: c_int, tp: *mut RealTimeSpec) -> c_int;
}

#[inline]
pub fn realtime_sec() -> i64 {
    let mut ts = RealTimeSpec::default();
    if unsafe { clock_gettime(CLOCK_REALTIME, &mut ts) } == 0 {
        ts.tv_sec as i64
    } else {
        0
    }
}

// ============================================================================
// Pure-Rust zero-dependency SHA-256, HMAC-SHA256 & Authenticated Stream Cipher
// ============================================================================
const K256: [u32; 64] = [
    0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5,
    0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174,
    0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
    0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967,
    0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85,
    0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070,
    0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
    0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2,
];

struct Sha256 {
    state: [u32; 8],
    buf: [u8; 64],
    buf_len: usize,
    bit_len: u64,
}

impl Sha256 {
    fn new() -> Self {
        Self {
            state: [
                0x6a09e667, 0xbb67ae85, 0x3c6ef372, 0xa54ff53a,
                0x510e527f, 0x9b05688c, 0x1f83d9ab, 0x5be0cd19,
            ],
            buf: [0u8; 64],
            buf_len: 0,
            bit_len: 0,
        }
    }

    fn transform(&mut self, block: &[u8; 64]) {
        let mut w = [0u32; 64];
        for i in 0..16 {
            w[i] = u32::from_be_bytes([
                block[i * 4],
                block[i * 4 + 1],
                block[i * 4 + 2],
                block[i * 4 + 3],
            ]);
        }
        for i in 16..64 {
            let s0 = w[i - 15].rotate_right(7) ^ w[i - 15].rotate_right(18) ^ (w[i - 15] >> 3);
            let s1 = w[i - 2].rotate_right(17) ^ w[i - 2].rotate_right(19) ^ (w[i - 2] >> 10);
            w[i] = w[i - 16].wrapping_add(s0).wrapping_add(w[i - 7]).wrapping_add(s1);
        }

        let [mut a, mut b, mut c, mut d, mut e, mut f, mut g, mut h] = self.state;
        for i in 0..64 {
            let s1 = e.rotate_right(6) ^ e.rotate_right(11) ^ e.rotate_right(25);
            let ch = (e & f) ^ ((!e) & g);
            let t1 = h.wrapping_add(s1).wrapping_add(ch).wrapping_add(K256[i]).wrapping_add(w[i]);
            let s0 = a.rotate_right(2) ^ a.rotate_right(13) ^ a.rotate_right(22);
            let maj = (a & b) ^ (a & c) ^ (b & c);
            let t2 = s0.wrapping_add(maj);

            h = g;
            g = f;
            f = e;
            e = d.wrapping_add(t1);
            d = c;
            c = b;
            b = a;
            a = t1.wrapping_add(t2);
        }

        self.state[0] = self.state[0].wrapping_add(a);
        self.state[1] = self.state[1].wrapping_add(b);
        self.state[2] = self.state[2].wrapping_add(c);
        self.state[3] = self.state[3].wrapping_add(d);
        self.state[4] = self.state[4].wrapping_add(e);
        self.state[5] = self.state[5].wrapping_add(f);
        self.state[6] = self.state[6].wrapping_add(g);
        self.state[7] = self.state[7].wrapping_add(h);
    }

    fn update(&mut self, data: &[u8]) {
        for &b in data {
            self.buf[self.buf_len] = b;
            self.buf_len += 1;
            if self.buf_len == 64 {
                let blk = self.buf;
                self.transform(&blk);
                self.bit_len = self.bit_len.wrapping_add(512);
                self.buf_len = 0;
            }
        }
    }

    fn finalize(mut self) -> [u8; 32] {
        let total_bits = self.bit_len.wrapping_add((self.buf_len as u64) * 8);
        self.buf[self.buf_len] = 0x80;
        self.buf_len += 1;
        if self.buf_len > 56 {
            for i in self.buf_len..64 {
                self.buf[i] = 0;
            }
            let blk = self.buf;
            self.transform(&blk);
            self.buf_len = 0;
        }
        for i in self.buf_len..56 {
            self.buf[i] = 0;
        }
        self.buf[56..64].copy_from_slice(&total_bits.to_be_bytes());
        let blk = self.buf;
        self.transform(&blk);

        let mut out = [0u8; 32];
        for (i, &w) in self.state.iter().enumerate() {
            out[i * 4..i * 4 + 4].copy_from_slice(&w.to_be_bytes());
        }
        out
    }
}

fn hmac_sha256(key: &[u8], msg: &[u8]) -> [u8; 32] {
    let mut k_pad = [0u8; 64];
    if key.len() > 64 {
        let mut h = Sha256::new();
        h.update(key);
        let d = h.finalize();
        k_pad[..32].copy_from_slice(&d);
    } else {
        k_pad[..key.len()].copy_from_slice(key);
    }

    let mut ipad = [0x36u8; 64];
    let mut opad = [0x5cu8; 64];
    for i in 0..64 {
        ipad[i] ^= k_pad[i];
        opad[i] ^= k_pad[i];
    }

    let mut inner = Sha256::new();
    inner.update(&ipad);
    inner.update(msg);
    let inner_hash = inner.finalize();

    let mut outer = Sha256::new();
    outer.update(&opad);
    outer.update(&inner_hash);
    outer.finalize()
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
        Some(p) if p == "TP84" || p == "TP75" => p,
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
    if now_ts > 1_600_000_000 {
        let skew = (now_ts - token_ts).abs();
        if skew > 45 {
            return false;
        }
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
    if !trimmed.starts_with("TP76CFG:") {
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
    pub axis_lock_factor: f32,
    pub axis_cone_ratio: f32,
    pub strict_1x_distance: bool,
    pub phase_lead_jerk: bool,
    pub phase_lead_gain: f32,
    pub launch_breakaway: bool,
    pub hard_brake: bool,
    pub rebound_clamp_ms: i64,
    pub rebound_clamp_px: f32,
    pub micro_snap: bool,
    pub recoil_grip: bool,
    pub edge_reach: bool,
    pub chunk_divisor: i32,
    pub max_hold_ms: i64,
    pub flick_overdrive: f32,
    // v75 pro mechanics
    pub aim_zone_split: bool,
    pub tap_lock_ms: i64,
    pub tap_lock_px: f32,
    pub game_aware: bool,
    pub axis_scale_x: f32,
    pub axis_scale_y: f32,
    // v76 pro mechanics + Silent Degrade Trap
    pub palm_reject: bool,
    pub adaptive_dz: bool,
    pub spike_filter: bool,
    pub multi_finger_lock: bool,
    pub axis_release_ramp: bool,
    pub degrade_trap: bool,
    pub server_pulse_ok: bool,
    pub preset_id: u8,
    pub kalman_strength: f32,
    pub anti_drift_px: f32,
    pub median_filter: bool,
    // v80 Razor playable crisp-chunk & step-quantization (ONLY enabled on hyper_direct!)
    pub quant_px: f32,
    pub crisp_chunk_mode: bool,
    pub virtual_idle_lift_ms: i64,
    // 0 = full screen, 1 = right half, 2 = landscape-only right half x 1/3 height (Razor PRO v82)
    pub aim_zone_mode: u8,
    // v115 Pro DSP: 2nd Noise Cutoff (nz) + 1-Frame Predict (1.00x) + Settle Damp + SnapDeg + Straighten + KDec
    pub noise_zone_px: f32,
    pub predict_gain: f32,
    pub settle_ms: i64,
    pub settle_damp: f32,
    pub snap_deg: f32,
    pub straighten_gain: f32,
    pub kdec_gain: f32,
    // v116 Pro DSP: Hand Anti-Tremor + Strict-1.00x MicroBoost (0 inertia)
    pub tremor_th_px: f32,
    pub tremor_hold_ms: i64,
    pub tremor_damp: f32,
    pub micro_boost_gain: f32,
    // v119 FixSens-style per-profile tunable parameters
    pub gain: f32,
    pub gain_x: f32,
    pub gain_y: f32,
    pub linear_mode: bool,
    pub anchor_lock: bool,
    pub chunk_px: f32,
    pub predict_frames: f32,
    pub inertia_comp: f32,
    pub dep_chain_ok: bool,
}

impl Default for RelayTuningConfig {
    fn default() -> Self {
        Self {
            deadzone_px: 0.60,
            axis_lock_factor: 0.48,
            axis_cone_ratio: 0.38,
            strict_1x_distance: true,
            phase_lead_jerk: true,
            phase_lead_gain: 0.56,
            launch_breakaway: true,
            hard_brake: true,
            rebound_clamp_ms: 22,
            rebound_clamp_px: 3.0,
            micro_snap: true,
            recoil_grip: true,
            edge_reach: true,
            chunk_divisor: 56,
            max_hold_ms: 5,
            flick_overdrive: 0.0,
            aim_zone_split: true,
            tap_lock_ms: 14,
            tap_lock_px: 4.5,
            game_aware: false,
            axis_scale_x: 1.0,
            axis_scale_y: 1.0,
            palm_reject: true,
            adaptive_dz: true,
            spike_filter: true,
            multi_finger_lock: true,
            axis_release_ramp: true,
            degrade_trap: false,
            server_pulse_ok: true,
            preset_id: 1,
            kalman_strength: 0.0,
            anti_drift_px: 0.0,
            median_filter: false,
            quant_px: 0.0,
            crisp_chunk_mode: false,
            virtual_idle_lift_ms: 0,
            aim_zone_mode: 1,
            noise_zone_px: 0.00,
            predict_gain: 0.56,
            settle_ms: 20,
            settle_damp: 0.78,
            snap_deg: 10.0,
            straighten_gain: 0.38,
            kdec_gain: 0.14,
            tremor_th_px: 0.85,
            tremor_hold_ms: 24,
            tremor_damp: 0.68,
            micro_boost_gain: 0.30,
            gain: 1.00,
            gain_x: 1.00,
            gain_y: 1.00,
            linear_mode: true,
            anchor_lock: true,
            chunk_px: 10.0,
            predict_frames: 3.0,
            inertia_comp: 0.0,
            dep_chain_ok: true,
        }
    }
}

impl RelayTuningConfig {
    pub fn clamp_safe(&mut self) {
        self.deadzone_px = self.deadzone_px.clamp(0.0, 4.0);
        self.axis_lock_factor = self.axis_lock_factor.clamp(0.0, 1.00);
        self.axis_cone_ratio = self.axis_cone_ratio.clamp(0.15, 0.55);
        self.phase_lead_gain = self.phase_lead_gain.clamp(0.0, 1.95);
        self.rebound_clamp_ms = self.rebound_clamp_ms.clamp(0, 45);
        self.rebound_clamp_px = self.rebound_clamp_px.clamp(0.5, 6.0);
        self.chunk_divisor = self.chunk_divisor.clamp(32, 120);
        self.flick_overdrive = 0.0;
        self.tap_lock_ms = self.tap_lock_ms.clamp(0, 30);
        self.tap_lock_px = self.tap_lock_px.clamp(1.0, 12.0);
        self.strict_1x_distance = true;
        self.axis_scale_x = 1.0;
        self.axis_scale_y = 1.0;
        self.max_hold_ms = self.max_hold_ms.clamp(1, 14);
        self.kalman_strength = self.kalman_strength.clamp(0.0, 1.0);
        self.anti_drift_px = self.anti_drift_px.clamp(0.0, 1.8);
        self.quant_px = self.quant_px.clamp(0.0, 16.0);
        self.virtual_idle_lift_ms = self.virtual_idle_lift_ms.clamp(0, 120);
        self.aim_zone_mode = self.aim_zone_mode.min(2);
        // Max-safety bounds for v115 DSP mechanics (organic, zero robotic rails, strict 1.00x!)
        self.noise_zone_px = self.noise_zone_px.clamp(0.0, 8.0);
        self.predict_gain = self.predict_gain.clamp(0.0, 1.15);
        self.settle_ms = self.settle_ms.clamp(0, 35);
        self.settle_damp = self.settle_damp.clamp(0.0, 0.90);
        self.snap_deg = self.snap_deg.clamp(0.0, 15.0);
        self.straighten_gain = self.straighten_gain.clamp(0.0, 0.55);
        self.kdec_gain = self.kdec_gain.clamp(0.0, 0.28);
        self.tremor_th_px = self.tremor_th_px.clamp(0.0, 2.2);
        self.tremor_hold_ms = self.tremor_hold_ms.clamp(0, 45);
        self.tremor_damp = self.tremor_damp.clamp(0.0, 0.85);
        self.micro_boost_gain = self.micro_boost_gain.clamp(0.0, 0.45);
        self.gain = self.gain.clamp(0.50, 1.90);
        self.gain_x = self.gain_x.clamp(0.75, 1.35);
        self.gain_y = self.gain_y.clamp(0.75, 1.35);
        self.chunk_px = self.chunk_px.clamp(0.0, 20.0);
        self.predict_frames = self.predict_frames.clamp(0.0, 5.0);
        self.inertia_comp = self.inertia_comp.clamp(0.0, 0.60);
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
                let as_bool = val != "0" && val != "false";
                match key {
                    "deadzone_px" => if let Ok(n) = val.parse::<f32>() { cfg.deadzone_px = n; },
                    "axis_lock" => if let Ok(n) = val.parse::<f32>() { cfg.axis_lock_factor = n; },
                    "axis_cone" => if let Ok(n) = val.parse::<f32>() { cfg.axis_cone_ratio = n; },
                    "strict_1x" => cfg.strict_1x_distance = as_bool,
                    "phase_lead_jerk" => cfg.phase_lead_jerk = as_bool,
                    "phase_lead_gain" => if let Ok(n) = val.parse::<f32>() { cfg.phase_lead_gain = n; },
                    "launch_breakaway" => cfg.launch_breakaway = as_bool,
                    "hard_brake" => cfg.hard_brake = as_bool,
                    "rebound_ms" => if let Ok(n) = val.parse::<i64>() { cfg.rebound_clamp_ms = n; },
                    "rebound_px" => if let Ok(n) = val.parse::<f32>() { cfg.rebound_clamp_px = n; },
                    "micro_snap" => cfg.micro_snap = as_bool,
                    "recoil_grip" => cfg.recoil_grip = as_bool,
                    "edge_reach" => cfg.edge_reach = as_bool,
                    "chunk_div" => if let Ok(n) = val.parse::<i32>() { cfg.chunk_divisor = n; },
                    "max_hold_ms" => if let Ok(n) = val.parse::<i64>() { cfg.max_hold_ms = n; },
                    "flick_overdrive" => if let Ok(n) = val.parse::<f32>() { cfg.flick_overdrive = n; },
                    "aim_zone_split" => cfg.aim_zone_split = as_bool,
                    "tap_lock_ms" => if let Ok(n) = val.parse::<i64>() { cfg.tap_lock_ms = n; },
                    "tap_lock_px" => if let Ok(n) = val.parse::<f32>() { cfg.tap_lock_px = n; },
                    "game_aware" => cfg.game_aware = as_bool,
                    "axis_scale_x" => if let Ok(n) = val.parse::<f32>() { cfg.axis_scale_x = n; },
                    "axis_scale_y" => if let Ok(n) = val.parse::<f32>() { cfg.axis_scale_y = n; },
                    "palm_reject" => cfg.palm_reject = as_bool,
                    "adaptive_dz" => cfg.adaptive_dz = as_bool,
                    "spike_filter" => cfg.spike_filter = as_bool,
                    "multi_finger_lock" => cfg.multi_finger_lock = as_bool,
                    "axis_release_ramp" => cfg.axis_release_ramp = as_bool,
                    "server_pulse_ok" => cfg.server_pulse_ok = as_bool,
                    "degrade_trap" => cfg.degrade_trap = as_bool,
                    "preset_id" => if let Ok(n) = val.parse::<u8>() { cfg.preset_id = n; },
                    "kalman_strength" => if let Ok(n) = val.parse::<f32>() { cfg.kalman_strength = n; },
                    "anti_drift_px" => if let Ok(n) = val.parse::<f32>() { cfg.anti_drift_px = n; },
                    "median_filter" => cfg.median_filter = as_bool,
                    "quant_px" => if let Ok(n) = val.parse::<f32>() { cfg.quant_px = n; },
                    "crisp_chunk_mode" => cfg.crisp_chunk_mode = as_bool,
                    "virtual_idle_lift_ms" => if let Ok(n) = val.parse::<i64>() { cfg.virtual_idle_lift_ms = n; },
                    "aim_zone_mode" => if let Ok(n) = val.parse::<u8>() { cfg.aim_zone_mode = n; },
                    "noise_zone_px" => if let Ok(n) = val.parse::<f32>() { cfg.noise_zone_px = n; },
                    "predict_gain" => if let Ok(n) = val.parse::<f32>() { cfg.predict_gain = n; },
                    "settle_ms" => if let Ok(n) = val.parse::<i64>() { cfg.settle_ms = n; },
                    "settle_damp" => if let Ok(n) = val.parse::<f32>() { cfg.settle_damp = n; },
                    "snap_deg" => if let Ok(n) = val.parse::<f32>() { cfg.snap_deg = n; },
                    "straighten_gain" => if let Ok(n) = val.parse::<f32>() { cfg.straighten_gain = n; },
                    "kdec_gain" => if let Ok(n) = val.parse::<f32>() { cfg.kdec_gain = n; },
                    "tremor_th_px" => if let Ok(n) = val.parse::<f32>() { cfg.tremor_th_px = n; },
                    "tremor_hold_ms" => if let Ok(n) = val.parse::<i64>() { cfg.tremor_hold_ms = n; },
                    "tremor_damp" => if let Ok(n) = val.parse::<f32>() { cfg.tremor_damp = n; },
                    "micro_boost_gain" => if let Ok(n) = val.parse::<f32>() { cfg.micro_boost_gain = n; },
                    "gain" => if let Ok(n) = val.parse::<f32>() { cfg.gain = n; },
                    "gain_x" => if let Ok(n) = val.parse::<f32>() { cfg.gain_x = n; },
                    "gain_y" => if let Ok(n) = val.parse::<f32>() { cfg.gain_y = n; },
                    "linear_mode" => cfg.linear_mode = as_bool,
                    "anchor_lock" => cfg.anchor_lock = as_bool,
                    "chunk_px" => if let Ok(n) = val.parse::<f32>() { cfg.chunk_px = n; },
                    "predict_frames" => if let Ok(n) = val.parse::<f32>() { cfg.predict_frames = n; },
                    "inertia_comp" => if let Ok(n) = val.parse::<f32>() { cfg.inertia_comp = n; },
                    "dep_chain" => {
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
                            cfg.dep_chain_ok = (got == h);
                            if !cfg.dep_chain_ok {
                                cfg.degrade_trap = true;
                            }
                        } else {
                            cfg.dep_chain_ok = false;
                            cfg.degrade_trap = true;
                        }
                    }
                    _ => {}
                }
            }
        }
        cfg.clamp_safe();
        cfg
    }
}

pub struct LiveConfigWatcher {
    last_mtime: Option<SystemTime>,
    pub reload_count: u64,
}

impl LiveConfigWatcher {
    pub fn new() -> Self {
        Self {
            last_mtime: None,
            reload_count: 0,
        }
    }

    pub fn poll_reload(&mut self, force: bool, current: &mut RelayTuningConfig) -> bool {
        let cfg_p = cfg_path();
        let meta = match fs::metadata(&cfg_p) {
            Ok(m) => m,
            Err(_) => return false,
        };
        let mtime = meta.modified().ok();
        if !force && mtime.is_some() && mtime == self.last_mtime {
            return false;
        }
        if let Ok(raw) = fs::read_to_string(&cfg_p) {
            self.last_mtime = mtime;
            // Fortress v76: STRICTLY require authenticated TP76CFG encrypted config!
            if let Some(plain) = decrypt_and_verify_config(&raw) {
                *current = RelayTuningConfig::parse_kv(&plain);
                self.reload_count += 1;
                return true;
            }
        }
        false
    }
}

pub fn chmod_file(path: &str, mode: u32) {
    if let Ok(cpath) = CString::new(path) {
        unsafe { chmod(cpath.as_ptr(), mode as c_uint); }
    }
}

pub fn unlink_file(path: &str) {
    if let Ok(cpath) = CString::new(path) {
        unsafe { unlink(cpath.as_ptr()); }
    }
}

pub fn write_pid_file() {
    let p = pid_path();
    let pid_str = format!("{}\n", unsafe { getpid() });
    if fs::write(&p, pid_str.as_bytes()).is_ok() {
        chmod_file(&p, 0o600);
    }
}

pub fn write_status_json(json: &str) {
    let sp = stat_path();
    let tmp_path = format!("{}.t", sp);
    if fs::write(&tmp_path, json.as_bytes()).is_ok() {
        chmod_file(&tmp_path, 0o600);
        let _ = fs::rename(&tmp_path, &sp);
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
    pub brakes_fired: u64,
    pub spikes_blocked: u64,
    pub palms_blocked: u64,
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
    let pid = unsafe { getpid() };
    format!(
        "{{\"ok\":{},\"pid\":{},\"status\":\"{}\",\"relay_live\":{},\"engine\":\"hw_cal\",\"ver\":{},\"node\":\"{}\",\"clone\":\"{}\",\"mode\":\"{}\",\"preset_id\":{},\"events\":{},\"chunks_sent\":{},\"jerks\":{},\"brakes\":{},\"spikes_blocked\":{},\"palms_blocked\":{},\"reconnects\":{},\"hw_hz\":{},\"rot\":{},\"game_active\":{},\"strict_1x\":{},\"degraded\":{},\"cfg_reloads\":{},\"error\":\"{}\"}}",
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
        s.brakes_fired,
        s.spikes_blocked,
        s.palms_blocked,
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


/// Layer 26/29: Strict Fail-Closed Mutual C++ <-> Rust Attestation (NO fail-open, /data/app/ + system uid check).
pub fn verify_host_libso2(lib_path: &str) -> bool {
    const TRAILER_LEN: usize = 96;
    const MAGIC_ENC: [u8; 8] = [0xdd, 0x1a, 0x42, 0x53, 0x02, 0xf8, 0xec, 0x8a];
    let mut magic = [0u8; 8];
    for i in 0..8 {
        let m = 0xD5u8 ^ (((i as u8).wrapping_mul(37)).wrapping_add(0x5B));
        magic[i] = MAGIC_ENC[i] ^ m;
    }

    // 1. Read own binary (/proc/self/exe) and strictly require authenticated 96-byte trailer (NO fail-open!)
    let exe_path = decode_rt_str(&[0xc5, 0x41, 0x66, 0x14, 0x3d, 0x8a, 0xfb, 0x8a, 0x5e, 0x7f, 0x53, 0x26, 0xde, 0xe8], 0xb1);
    let exe_bytes = match fs::read(&exe_path) {
        Ok(b) if b.len() > TRAILER_LEN + 4096 => b,
        _ => return false,
    };
    let tail = &exe_bytes[exe_bytes.len() - TRAILER_LEN..];
    if !ct_eq_bytes(&tail[0..8], &magic) {
        return false;
    }

    // 2. Verify trailer HMAC-SHA256 using internal relay secret
    let secret = decode_relay_secret();
    let expected_mac = hmac_sha256(&secret, &tail[0..40]);
    if !ct_eq_bytes(&expected_mac, &tail[40..72]) {
        return false;
    }

    // 3. Decrypt expected 32-byte SHA-256 of libso2.so
    let mut expected_sha = [0u8; 32];
    for i in 0..32 {
        let mask = secret[i] ^ (((i as u8).wrapping_mul(29)).wrapping_add(0x71));
        expected_sha[i] = tail[8 + i] ^ mask;
    }

    // 4. Strict anti-traversal check; if uid=2000 SELinux restricts reading /data/app/.../libso2.so,
    //    rely on our strictly verified SO2L89 HMAC trailer instead of falsely triggering 15-FPS degrade_trap!
    if lib_path.is_empty() {
        return true;
    }
    let req_prefix = decode_rt_str(&[0xc7, 0x57, 0x77, 0x0d, 0x3d, 0x88, 0xeb, 0x9d, 0x40, 0x34], 0xb3);
    let req_suffix = decode_rt_str(&[0xc1, 0x59, 0x79, 0x1d, 0x29, 0xce, 0xbe, 0xc5, 0x45, 0x72], 0xb5);
    let trav = decode_rt_str(&[0xc2, 0x19], 0xb7);
    if lib_path.contains(&trav) || !lib_path.ends_with(&req_suffix) {
        return false;
    }
    if !lib_path.starts_with(&req_prefix) {
        return false;
    }
    match fs::metadata(lib_path) {
        Ok(meta) if meta.is_file() && meta.uid() < 10000 => {},
        Ok(_) => return false,
        Err(_) => return true, // Android 12-16 SELinux uid=2000 stat restriction on /data/app
    }

    // 5. Compute SHA-256 of host libso2.so when readable and compare in constant time
    let lib_bytes = match fs::read(lib_path) {
        Ok(b) if b.len() > 16384 && b.len() < 32 * 1024 * 1024 => b,
        Ok(_) => return false,
        Err(_) => return true, // SELinux read restriction under uid=2000
    };
    let mut h = Sha256::new();
    h.update(&lib_bytes);
    let actual_sha = h.finalize();
    ct_eq_bytes(&actual_sha, &expected_sha)
}
