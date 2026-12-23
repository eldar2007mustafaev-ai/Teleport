#![allow(non_camel_case_types)]

use so2_fortress_rt::decode_rt_str;
use std::fs;

/// Layer 29 Rust Trap Matrix: inspects runtime environment using encrypted markers.
#[inline]
pub fn evaluate_trap_matrix(degrade_in: bool) -> bool {
    if degrade_in {
        return true;
    }
    let maps_path = decode_rt_str(&[0x95, 0x11, 0x36, 0x44, 0x6d, 0xda, 0xab, 0xda, 0x0e, 0x2f, 0x03, 0x7e, 0x97, 0xad, 0xf3], 0xe1);
    if let Ok(maps) = fs::read_to_string(&maps_path) {
        let low = maps.to_ascii_lowercase();
        if low.contains(&decode_rt_str(&[0xdf, 0x10, 0x2e, 0x4c, 0x6c], 0xe2))
            || low.contains(&decode_rt_str(&[0xdf, 0x02, 0x22, 0x4e, 0x69, 0x83], 0xe3))
            || low.contains(&decode_rt_str(&[0xc7, 0x14, 0x2e, 0x5d, 0x6e, 0x94], 0xe4))
            || low.contains(&decode_rt_str(&[0xcd, 0x04, 0x2e, 0x4b, 0x62, 0x9e, 0xb3, 0xd0], 0xe5))
        {
            return true;
        }
    }
    false
}
