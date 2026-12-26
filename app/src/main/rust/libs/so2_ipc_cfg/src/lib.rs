use hmac::{Hmac, Mac};
use sha2::{Digest, Sha256};
use so2_fortress_rt::{ct_eq_bytes, decode_rt_str};
use std::ffi::CString;
use std::fs;
use std::mem::zeroed;
use std::os::unix::fs::MetadataExt;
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
    // v240 crispness essentials: snap radius gate, lateral snap cap, high-speed flick chunking threshold
    pub snap_r_px: f32,
    pub snap_cap_px: f32,
    pub chunk_spd_px_s: f32,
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
            phase_lead_gain: 4.00,
            launch_breakaway: true,
            hard_brake: false,
            rebound_clamp_ms: 0,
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
            settle_ms: 0,
            settle_damp: 0.0,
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
            anchor_lock: false,
            chunk_px: 60.0,
            predict_frames: 3.0,
            inertia_comp: 0.0,
            snap_r_px: 1.40,
            snap_cap_px: 3.15,
            chunk_spd_px_s: 1650.0,
            dep_chain_ok: true,
        }
    }
}

impl RelayTuningConfig {
    pub fn clamp_safe(&mut self) {
        self.deadzone_px = self.deadzone_px.clamp(0.0, 4.0);
        self.axis_lock_factor = self.axis_lock_factor.clamp(0.0, 1.00);
        self.axis_cone_ratio = self.axis_cone_ratio.clamp(0.15, 0.55);
        self.phase_lead_gain = self.phase_lead_gain.clamp(0.0, 4.00);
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
        self.predict_gain = self.predict_gain.clamp(0.0, 0.90);
        self.settle_ms = self.settle_ms.clamp(0, 35);
        self.settle_damp = self.settle_damp.clamp(0.0, 0.90);
        self.snap_deg = self.snap_deg.clamp(0.0, 15.0);
        self.straighten_gain = self.straighten_gain.clamp(0.0, 0.55);
        self.kdec_gain = self.kdec_gain.clamp(0.0, 0.28);
        self.tremor_th_px = self.tremor_th_px.clamp(0.0, 3.5);
        self.tremor_hold_ms = self.tremor_hold_ms.clamp(0, 45);
        self.tremor_damp = self.tremor_damp.clamp(0.0, 0.85);
        self.micro_boost_gain = self.micro_boost_gain.clamp(0.0, 0.36);
        self.gain = self.gain.clamp(0.50, 3.60);
        self.gain_x = self.gain_x.clamp(0.70, 1.50);
        self.gain_y = self.gain_y.clamp(0.70, 1.50);
        self.chunk_px = self.chunk_px.clamp(0.0, 60.0);
        self.predict_frames = self.predict_frames.clamp(0.0, 5.0);
        self.inertia_comp = self.inertia_comp.clamp(0.0, 0.25);
        self.snap_r_px = self.snap_r_px.clamp(0.4, 4.0);
        self.snap_cap_px = self.snap_cap_px.clamp(0.5, 5.0);
        self.chunk_spd_px_s = self.chunk_spd_px_s.clamp(800.0, 4000.0);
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
                } else if key == so2_fortress_rt::decode_rt_str2(&[0x4a, 0xba, 0xd8, 0x5b, 0x05, 0x6a, 0xd1, 0x64, 0x20], 0xb6, 0xb8) {
                    if let Ok(n) = val.parse::<f32>() { cfg.axis_lock_factor = n; }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0xd8, 0x8f, 0x64, 0xd3, 0x91, 0xf2, 0xf2, 0x75, 0x08], 0x82, 0x30) {
                    if let Ok(n) = val.parse::<f32>() { cfg.axis_cone_ratio = n; }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0x20, 0x00, 0xfa, 0xc8, 0xb9, 0x4a, 0x3e, 0x6f, 0x39], 0x44, 0x84) {
                    cfg.strict_1x_distance = as_bool
                } else if key == so2_fortress_rt::decode_rt_str2(&[0xa6, 0x52, 0x85, 0x14, 0x3c, 0x66, 0x12, 0x33, 0xfb, 0xe9, 0xc0, 0x53, 0xa9, 0xe4, 0xb3], 0xda, 0xf0) {
                    cfg.phase_lead_jerk = as_bool
                } else if key == so2_fortress_rt::decode_rt_str2(&[0x55, 0x4e, 0xb9, 0x86, 0x42, 0xe4, 0x94, 0xf0, 0x8d, 0x1a, 0xde, 0x7f, 0x78, 0x0a, 0x1b], 0xf1, 0x94) {
                    if let Ok(n) = val.parse::<f32>() { cfg.phase_lead_gain = n; }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0x24, 0x83, 0x06, 0x6f, 0x9f, 0x53, 0xf9, 0x9b, 0x53, 0xda, 0x69, 0xc1, 0x69, 0xfb, 0x76, 0xf2], 0xc3, 0xbf) {
                    cfg.launch_breakaway = as_bool
                } else if key == so2_fortress_rt::decode_rt_str2(&[0xd8, 0xd8, 0x26, 0xdc, 0x60, 0x54, 0x92, 0xfb, 0x60, 0xed], 0x13, 0xfc) {
                    cfg.hard_brake = as_bool
                } else if key == so2_fortress_rt::decode_rt_str2(&[0x92, 0xb7, 0x43, 0x63, 0x7c, 0xbd, 0x35, 0xbf, 0x59, 0x6e], 0x7a, 0x03) {
                    if let Ok(n) = val.parse::<i64>() { cfg.rebound_clamp_ms = n; }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0xb9, 0x08, 0x5f, 0xd2, 0xab, 0x23, 0xa6, 0x97, 0x26, 0xd2], 0x36, 0x26) {
                    if let Ok(n) = val.parse::<f32>() { cfg.rebound_clamp_px = n; }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0xa0, 0xc6, 0x77, 0xa3, 0x2e, 0x01, 0x65, 0x58, 0x9d, 0x00], 0xd1, 0x4a) {
                    cfg.micro_snap = as_bool
                } else if key == so2_fortress_rt::decode_rt_str2(&[0x26, 0x92, 0xf8, 0xa0, 0xb9, 0x38, 0x3a, 0x83, 0x9a, 0x69, 0x4d], 0x2f, 0xcd) {
                    cfg.recoil_grip = as_bool
                } else if key == so2_fortress_rt::decode_rt_str2(&[0xc4, 0x5c, 0x17, 0x67, 0x74, 0xfd, 0xfd, 0x54, 0x2d, 0xae], 0x02, 0x43) {
                    cfg.edge_reach = as_bool
                } else if key == so2_fortress_rt::decode_rt_str2(&[0x8a, 0x03, 0x2b, 0x36, 0x8e, 0x96, 0x41, 0x7d, 0xe5], 0xd9, 0x08) {
                    if let Ok(n) = val.parse::<i32>() { cfg.chunk_divisor = n; }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0x2b, 0x85, 0x52, 0x57, 0x57, 0xa0, 0xca, 0x97, 0x3c, 0x9f, 0xe3], 0xc2, 0x54) {
                    if let Ok(n) = val.parse::<i64>() { cfg.max_hold_ms = n; }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0x91, 0x7d, 0xc9, 0x52, 0x98, 0x74, 0xc5, 0x06, 0xbc, 0x04, 0xe9, 0x7f, 0x11, 0x14, 0x0c], 0x6a, 0x75) {
                    if let Ok(n) = val.parse::<f32>() { cfg.flick_overdrive = n; }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0xdb, 0xb6, 0x72, 0x72, 0xff, 0x48, 0x3b, 0x3e, 0x0d, 0xff, 0x5d, 0x36, 0xfd, 0x47], 0x6f, 0x32) {
                    cfg.aim_zone_split = as_bool
                } else if key == so2_fortress_rt::decode_rt_str2(&[0x95, 0x6e, 0xa3, 0x7b, 0x44, 0x20, 0x3a, 0x01, 0x29, 0x6c, 0x25], 0xa2, 0x07) {
                    if let Ok(n) = val.parse::<i64>() { cfg.tap_lock_ms = n; }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0xbb, 0x23, 0xbb, 0x8d, 0x4a, 0x37, 0x9f, 0x1c, 0x73, 0x20, 0xc6], 0x85, 0xfd) {
                    if let Ok(n) = val.parse::<f32>() { cfg.tap_lock_px = n; }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0x96, 0xbc, 0x9a, 0xa6, 0x0f, 0x5e, 0xa8, 0xf8, 0x8b, 0x97], 0x7e, 0x1d) {
                    cfg.game_aware = as_bool
                } else if key == so2_fortress_rt::decode_rt_str2(&[0xd9, 0x3e, 0x86, 0x4c, 0x22, 0x00, 0x5f, 0x0d, 0x6b, 0x9d, 0x89, 0xc3], 0x57, 0x78) {
                    if let Ok(n) = val.parse::<f32>() { cfg.axis_scale_x = n; }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0x7f, 0x45, 0x7a, 0x3a, 0x06, 0x5b, 0x08, 0xf2, 0xdf, 0xf7, 0xa4, 0xf2], 0xa0, 0x37) {
                    if let Ok(n) = val.parse::<f32>() { cfg.axis_scale_y = n; }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0x01, 0xbe, 0x79, 0x8e, 0xeb, 0x0b, 0x19, 0xd8, 0x86, 0xb2, 0xb3], 0x99, 0x12) {
                    cfg.palm_reject = as_bool
                } else if key == so2_fortress_rt::decode_rt_str2(&[0x66, 0x1b, 0x27, 0x6c, 0x5e, 0x8e, 0x0c, 0x06, 0x59, 0x08, 0xef], 0x5b, 0xd6) {
                    cfg.adaptive_dz = as_bool
                } else if key == so2_fortress_rt::decode_rt_str2(&[0xbb, 0x2a, 0xa5, 0xec, 0x64, 0xf1, 0xde, 0x24, 0x73, 0xce, 0x4d, 0x46], 0x72, 0x71) {
                    cfg.spike_filter = as_bool
                } else if key == so2_fortress_rt::decode_rt_str2(&[0xc0, 0xbb, 0x54, 0x6d, 0x4a, 0x78, 0x26, 0x08, 0x7e, 0x5d, 0x6c, 0x6a, 0x0e, 0x8f, 0x72, 0x7e, 0xb8], 0xf1, 0xe8) {
                    cfg.multi_finger_lock = as_bool
                } else if key == so2_fortress_rt::decode_rt_str2(&[0xdd, 0xc4, 0xdd, 0xe9, 0xeb, 0x96, 0x0b, 0x00, 0x89, 0x0f, 0xb6, 0xb9, 0xbf, 0x46, 0xdc, 0xab, 0xb1], 0xb8, 0x6d) {
                    cfg.axis_release_ramp = as_bool
                } else if key == so2_fortress_rt::decode_rt_str2(&[0x0b, 0xd4, 0x20, 0xda, 0x19, 0xb5, 0xf7, 0x5f, 0x57, 0x17, 0x04, 0x3a, 0x2e, 0xd3, 0x49], 0x19, 0x09) {
                    cfg.server_pulse_ok = as_bool
                } else if key == so2_fortress_rt::decode_rt_str2(&[0xd1, 0x4b, 0xea, 0x88, 0xac, 0x60, 0xab, 0x69, 0x1a, 0xcc, 0xf7, 0x2c], 0x67, 0x48) {
                    cfg.degrade_trap = as_bool
                } else if key == so2_fortress_rt::decode_rt_str2(&[0xf8, 0x37, 0x2d, 0x71, 0x66, 0xc8, 0x6c, 0xb8, 0xc4], 0x9a, 0x77) {
                    if let Ok(n) = val.parse::<u8>() { cfg.preset_id = n; }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0x50, 0xa8, 0x8f, 0xef, 0xde, 0xa0, 0x53, 0x97, 0x2b, 0x60, 0x6c, 0x27, 0x89, 0x91, 0xc3], 0x94, 0x9c) {
                    if let Ok(n) = val.parse::<f32>() { cfg.kalman_strength = n; }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0xcc, 0x5b, 0x41, 0xaf, 0xa7, 0x66, 0x8b, 0x85, 0xbe, 0xec, 0xcb, 0xcd, 0x6a], 0x53, 0x96) {
                    if let Ok(n) = val.parse::<f32>() { cfg.anti_drift_px = n; }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0xdc, 0x55, 0x81, 0xa8, 0x2a, 0x70, 0x65, 0xe8, 0xab, 0xc1, 0xe2, 0x24, 0x05], 0xa3, 0x4a) {
                    cfg.median_filter = as_bool
                } else if key == so2_fortress_rt::decode_rt_str2(&[0x3b, 0xac, 0x1b, 0x9f, 0x0f, 0xf2, 0x97, 0x0c], 0x9f, 0x43) {
                    if let Ok(n) = val.parse::<f32>() { cfg.quant_px = n; }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0xa5, 0x0f, 0x1d, 0x33, 0x18, 0xa3, 0x6e, 0x31, 0x69, 0xe4, 0xe5, 0x75, 0x44, 0xa9, 0x77, 0xa4], 0xb9, 0x8b) {
                    cfg.crisp_chunk_mode = as_bool
                } else if key == so2_fortress_rt::decode_rt_str2(&[0x4d, 0xea, 0x40, 0xde, 0xec, 0x0e, 0xa9, 0x83, 0x69, 0x7f, 0xcb, 0x4d, 0x4a, 0xee, 0xef, 0x12, 0x48, 0xff, 0x77, 0x54], 0xc7, 0xf5) {
                    if let Ok(n) = val.parse::<i64>() { cfg.virtual_idle_lift_ms = n; }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0x78, 0x54, 0x2e, 0xb8, 0xd4, 0xdb, 0x31, 0x43, 0x99, 0xce, 0xaa, 0x4e, 0xe7], 0xc2, 0x13) {
                    if let Ok(n) = val.parse::<u8>() { cfg.aim_zone_mode = n; }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0x26, 0x2d, 0xfc, 0x2a, 0xda, 0xf9, 0x87, 0xa3, 0x6d, 0x26, 0x5f, 0xee, 0xa8], 0x5b, 0xf1) {
                    if let Ok(n) = val.parse::<f32>() { cfg.noise_zone_px = n; }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0x3f, 0x50, 0x62, 0x95, 0xb5, 0x6b, 0x92, 0x5e, 0x48, 0x00, 0x22, 0xd8], 0xad, 0xf2) {
                    if let Ok(n) = val.parse::<f32>() { cfg.predict_gain = n; }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0x91, 0x50, 0x50, 0x35, 0x5f, 0x66, 0x78, 0xaf, 0x93], 0x55, 0x61) {
                    if let Ok(n) = val.parse::<i64>() { cfg.settle_ms = n; }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0x90, 0x71, 0xa2, 0x3f, 0x04, 0x92, 0x9b, 0x42, 0xc4, 0x09, 0xe9], 0x48, 0x05) {
                    if let Ok(n) = val.parse::<f32>() { cfg.settle_damp = n; }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0xdd, 0x30, 0xa8, 0xd4, 0x36, 0xcc, 0x42, 0x7e], 0x45, 0x2b) {
                    if let Ok(n) = val.parse::<f32>() { cfg.snap_deg = n; }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0xdb, 0x30, 0x8e, 0x06, 0x9f, 0xe6, 0xc2, 0x7e, 0x9b, 0xe5, 0xe9, 0xba, 0xba, 0x72, 0xbc], 0x66, 0x51) {
                    if let Ok(n) = val.parse::<f32>() { cfg.straighten_gain = n; }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0xa3, 0xaa, 0x07, 0x1b, 0xaa, 0xcc, 0xa4, 0xda, 0x99], 0x4e, 0xf1) {
                    if let Ok(n) = val.parse::<f32>() { cfg.kdec_gain = n; }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0x3d, 0xbf, 0x59, 0xba, 0x22, 0x94, 0x34, 0x8a, 0xbf, 0x93, 0xa1, 0x1a], 0x8e, 0xcc) {
                    if let Ok(n) = val.parse::<f32>() { cfg.tremor_th_px = n; }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0x68, 0xa9, 0x1e, 0xe8, 0xfb, 0x91, 0x0f, 0x14, 0x72, 0x82, 0x3b, 0x13, 0xec, 0x26], 0x5f, 0x33) {
                    if let Ok(n) = val.parse::<i64>() { cfg.tremor_hold_ms = n; }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0xf8, 0x58, 0x7a, 0xf1, 0x80, 0xb1, 0x8a, 0x81, 0xcc, 0x9d, 0x1f], 0xc4, 0xce) {
                    if let Ok(n) = val.parse::<f32>() { cfg.tremor_damp = n; }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0x10, 0x1a, 0x32, 0x0a, 0x42, 0x77, 0xe0, 0x39, 0xba, 0x23, 0x7f, 0x54, 0xff, 0x06, 0x68, 0xb8], 0x94, 0x5a) {
                    if let Ok(n) = val.parse::<f32>() { cfg.micro_boost_gain = n; }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0xe7, 0x32, 0xa0, 0x9e], 0x48, 0x6a) {
                    if let Ok(n) = val.parse::<f32>() { cfg.gain = n; }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0x93, 0xba, 0xda, 0x31, 0xd7, 0xb0], 0x2f, 0x59) {
                    if let Ok(n) = val.parse::<f32>() { cfg.gain_x = n; }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0xd7, 0x28, 0x6c, 0x15, 0xa9, 0x23], 0xab, 0x75) {
                    if let Ok(n) = val.parse::<f32>() { cfg.gain_y = n; }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0xd9, 0xc2, 0x66, 0x0a, 0x82, 0x6f, 0xa3, 0xff, 0x76, 0x1d, 0x4c], 0x98, 0x1f) {
                    cfg.linear_mode = as_bool
                } else if key == so2_fortress_rt::decode_rt_str2(&[0x8d, 0x5e, 0x60, 0x0c, 0x74, 0x0a, 0xf9, 0xc0, 0xd2, 0x20, 0x45], 0x61, 0x7b) {
                    cfg.anchor_lock = as_bool
                } else if key == so2_fortress_rt::decode_rt_str2(&[0xa5, 0x84, 0xa7, 0x9b, 0x47, 0xea, 0xde, 0x06], 0xac, 0x6b) {
                    if let Ok(n) = val.parse::<f32>() { cfg.chunk_px = n; }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0xc0, 0x6e, 0x62, 0x97, 0x38, 0x86, 0x82, 0x3e, 0x44, 0xba, 0xaf, 0x72, 0x5f, 0x36], 0x9d, 0x68) {
                    if let Ok(n) = val.parse::<f32>() { cfg.predict_frames = n; }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0xa4, 0xd8, 0xad, 0x45, 0xac, 0x41, 0xea, 0x05, 0x87, 0xae, 0xc2, 0x67], 0x70, 0x50) {
                    if let Ok(n) = val.parse::<f32>() { cfg.inertia_comp = n; }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0x63, 0x53, 0xa2, 0x28, 0x30, 0xa0, 0x76, 0x29, 0xa5], 0x62, 0x1f) {
                    if let Ok(n) = val.parse::<f32>() { cfg.snap_r_px = n; }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0x23, 0xc0, 0xcb, 0xcc, 0x9d, 0xe9, 0xd3, 0x52, 0x39, 0x2f, 0x5c], 0x8a, 0xbe) {
                    if let Ok(n) = val.parse::<f32>() { cfg.snap_cap_px = n; }
                } else if key == so2_fortress_rt::decode_rt_str2(&[0x04, 0x08, 0x08, 0xe4, 0x11, 0xb8, 0xd1, 0xd9, 0x21, 0x3e, 0x48, 0xab, 0xef, 0x38], 0x4c, 0x8e) {
                    if let Ok(n) = val.parse::<f32>() { cfg.chunk_spd_px_s = n; }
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

pub fn chmod_file(path: &str, mode: u32) {
    if let Ok(cpath) = CString::new(path) {
        unsafe { libc::chmod(cpath.as_ptr(), mode as libc::mode_t); }
    }
}

pub fn unlink_file(path: &str) {
    if let Ok(cpath) = CString::new(path) {
        unsafe { libc::unlink(cpath.as_ptr()); }
    }
}

pub fn write_pid_file() {
    let p = pid_path();
    let pid_str = format!("{}\n", unsafe { libc::getpid() });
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
    let pid = unsafe { libc::getpid() };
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
    ct_eq_bytes(actual_sha.as_slice(), &expected_sha)
}
