/// Universal OEM touchscreen profile normalization for Android 10-16:
/// - Xiaomi / Redmi / POCO (MIUI 12.5 -> HyperOS 4)
/// - Infinix (XOS), Tecno (HiOS), itel (Transsion MTK/Helio/Dimensity/Unisoc)
/// - Realme (Realme UI), OPPO (ColorOS), OnePlus (OxygenOS)
/// - Samsung (OneUI 2.5 -> 8), Vivo / iQOO (OriginOS / FuntouchOS)
/// - Honor / Huawei (MagicOS / EMUI), ASUS ROG / RedMagic, Tablets & AOSP.

#[derive(Copy, Clone, Debug, PartialEq, Eq)]
pub enum OemTouchFamily {
    GenericAosp,
    XiaomiHyperMiui,
    TranssionXosHios,
    SamsungOneUi,
    RealmeOplusColor,
    VivoOriginFuntouch,
    HonorHuaweiMagic,
    GamingHighHz,
    TabletWide,
}

#[derive(Copy, Clone, Debug)]
pub struct DeviceTouchProfile {
    pub family: OemTouchFamily,
    pub coord_scale: f32,
    pub subpixel_factor: f32,
    pub active_poll_ms: i32,
    pub idle_poll_ms: i32,
    pub min_pause_ms: f32,
    pub max_pause_ms: f32,
    pub safe_palm_bezel_pct: i32,
    pub safe_palm_center_pct: i32,
    pub clone_panel_name: &'static str,
}

#[inline]
fn clamp_f(v: f32, lo: f32, hi: f32) -> f32 {
    if v < lo { lo } else if v > hi { hi } else { v }
}

pub fn classify_touch_device(
    name: &str,
    min_x: i32,
    max_x: i32,
    min_y: i32,
    max_y: i32,
    is_protocol_a: bool,
) -> DeviceTouchProfile {
    let low = name.to_ascii_lowercase();
    let span_x = (max_x - min_x).max(200);
    let span_y = (max_y - min_y).max(200);
    let short_s = span_x.min(span_y) as f32;
    let long_s = span_x.max(span_y) as f32;
    let aspect = long_s / short_s.max(1.0);

    let subpixel_factor = if short_s >= 14000.0 {
        16.0
    } else if short_s >= 8000.0 {
        10.0
    } else if short_s >= 3200.0 {
        4.0
    } else {
        1.0
    };

    let coord_scale = clamp_f(short_s / 1080.0, 0.65, 24.0);

    let family = if span_x > span_y && aspect < 1.72 {
        OemTouchFamily::TabletWide
    } else if low.contains(&so2_fortress_rt::decode_rt_str2(&[0x01, 0x1c, 0x94, 0x4e, 0x05, 0x9b], 0xa0, 0x77)) || low.contains(&so2_fortress_rt::decode_rt_str2(&[0x8b, 0xca, 0x0b, 0x09, 0xe8, 0x26, 0xd1, 0x70, 0x70], 0xed, 0xe8)) || low.contains(&so2_fortress_rt::decode_rt_str2(&[0xfe, 0xcf, 0xcf, 0x61, 0x14, 0x08, 0xf4], 0x5f, 0xba)) || low.contains(&so2_fortress_rt::decode_rt_str2(&[0x6d, 0x6a, 0x21, 0xed, 0x54, 0x4b], 0x6e, 0x79)) {
        OemTouchFamily::SamsungOneUi
    } else if low.contains(&so2_fortress_rt::decode_rt_str2(&[0x5e, 0x11, 0xf0], 0xeb, 0x5c)) || low.contains(&so2_fortress_rt::decode_rt_str2(&[0xc6, 0x89, 0x72, 0xbc, 0x34], 0x08, 0x4f)) || low.contains(&so2_fortress_rt::decode_rt_str2(&[0x41, 0xfd, 0xae, 0xb6, 0xf1, 0x40, 0x1d, 0x11], 0x48, 0x51)) || low.contains(&so2_fortress_rt::decode_rt_str2(&[0x6b, 0x90, 0x65, 0xa5, 0xfe], 0x95, 0x19)) || low.contains(&so2_fortress_rt::decode_rt_str2(&[0xaf, 0x5b, 0x73, 0xf8], 0x7c, 0xdd)) {
        OemTouchFamily::GamingHighHz
    } else if low.contains(&so2_fortress_rt::decode_rt_str2(&[0x63, 0x18, 0xb4, 0x80, 0x48, 0xd5], 0x33, 0xa7)) || low.contains(&so2_fortress_rt::decode_rt_str2(&[0xb6, 0xc9, 0x2e], 0x6f, 0xb8)) || low.contains(&so2_fortress_rt::decode_rt_str2(&[0xf4, 0xf0, 0xd8, 0x40, 0x64], 0xcd, 0x7f)) || low.contains(&so2_fortress_rt::decode_rt_str2(&[0x27, 0xdc, 0xf5, 0xae], 0x8e, 0x26))
        || low.contains(&so2_fortress_rt::decode_rt_str2(&[0x7b, 0x43, 0x29, 0x2f], 0xfe, 0x47)) || low.contains(&so2_fortress_rt::decode_rt_str2(&[0xd0, 0x3e, 0xf2, 0x6a, 0x66, 0xb6, 0x2a], 0x67, 0xdf)) || low.contains(&so2_fortress_rt::decode_rt_str2(&[0x7b, 0x1a, 0x75, 0x7f, 0xf5, 0x93, 0x58, 0xa6, 0x74], 0xb0, 0x5b)) || low.contains(&so2_fortress_rt::decode_rt_str2(&[0x10, 0xda, 0x8f, 0xb4, 0x54, 0x5d], 0x0c, 0x62))
        || subpixel_factor >= 8.0
    {
        OemTouchFamily::XiaomiHyperMiui
    } else if low.contains(&so2_fortress_rt::decode_rt_str2(&[0xdb, 0x5a, 0x87, 0x1c, 0x27], 0xb0, 0x96)) || low.contains(&so2_fortress_rt::decode_rt_str2(&[0xb9, 0x9b, 0xcc, 0xb5, 0x31, 0xee], 0x6b, 0x34)) || low.contains(&so2_fortress_rt::decode_rt_str2(&[0xb8, 0x14, 0xd5, 0xec], 0xbb, 0x8c)) || low.contains(&so2_fortress_rt::decode_rt_str2(&[0xdf, 0xfb, 0x0e, 0x7f, 0xa4, 0x67, 0x70], 0x75, 0x71)) || low.contains(&so2_fortress_rt::decode_rt_str2(&[0x5c, 0x31, 0xd1, 0x19, 0x93, 0xe4, 0x55, 0x8a, 0x9d, 0x47], 0x7e, 0xac)) {
        OemTouchFamily::RealmeOplusColor
    } else if low.contains(&so2_fortress_rt::decode_rt_str2(&[0x83, 0x23, 0x69, 0x56], 0xc5, 0x72)) || low.contains(&so2_fortress_rt::decode_rt_str2(&[0x9e, 0x28, 0x7e], 0xd4, 0x7f)) || low.contains(&so2_fortress_rt::decode_rt_str2(&[0x49, 0x97, 0xd6, 0x53, 0x2b, 0x11], 0xc3, 0xbd)) || low.contains(&so2_fortress_rt::decode_rt_str2(&[0xa1, 0x4a, 0x45], 0x46, 0x80)) || low.contains(&so2_fortress_rt::decode_rt_str2(&[0x5d, 0x6a, 0xf6, 0xa1], 0x04, 0x04)) {
        OemTouchFamily::VivoOriginFuntouch
    } else if low.contains(&so2_fortress_rt::decode_rt_str2(&[0xd5, 0x5d, 0x48, 0xe7, 0x68, 0x48], 0x49, 0xde)) || low.contains(&so2_fortress_rt::decode_rt_str2(&[0xad, 0x32, 0x4f, 0x86, 0x48], 0x4e, 0xea)) || low.contains(&so2_fortress_rt::decode_rt_str2(&[0xb6, 0x13, 0xe6, 0xbd, 0x34, 0x41], 0xc4, 0x0c)) || low.contains(&so2_fortress_rt::decode_rt_str2(&[0x30, 0x62, 0x6a], 0x1e, 0xcb)) {
        OemTouchFamily::HonorHuaweiMagic
    } else if low.contains(&so2_fortress_rt::decode_rt_str2(&[0xaf, 0xb7, 0xf9, 0xff, 0x0c, 0xe9, 0xb5], 0x4f, 0xb3)) || low.contains(&so2_fortress_rt::decode_rt_str2(&[0x16, 0xcb, 0xdc, 0xbb, 0x98, 0x1a, 0x92, 0xce, 0x53], 0xf3, 0x81)) || low.contains(&so2_fortress_rt::decode_rt_str2(&[0x20, 0xc9, 0x5b, 0x54, 0x63, 0x0f, 0xa6], 0xfd, 0xd4)) || low.contains(&so2_fortress_rt::decode_rt_str2(&[0x2b, 0x56, 0xaa, 0x71, 0xc1], 0x1a, 0xb9))
        || low.contains(&so2_fortress_rt::decode_rt_str2(&[0xde, 0xd1, 0x4c, 0x44, 0xa0, 0x43, 0xa9, 0xd4], 0xac, 0xcb)) || low.contains(&so2_fortress_rt::decode_rt_str2(&[0xca, 0x19, 0xd3, 0x49, 0xdb, 0x34, 0x91], 0xc4, 0xc3)) || low.contains(&so2_fortress_rt::decode_rt_str2(&[0xec, 0x16, 0x76, 0xd1, 0xe3, 0x9b], 0x01, 0xb0)) || low.contains(&so2_fortress_rt::decode_rt_str2(&[0x56, 0x0f, 0x01, 0xd4, 0x35], 0x0c, 0xd6))
        || low.contains(&so2_fortress_rt::decode_rt_str2(&[0x91, 0x12, 0xa1, 0xdf, 0xde, 0x8d, 0xe9, 0x93, 0xa3, 0xcd], 0xd2, 0xa1)) || is_protocol_a
    {
        OemTouchFamily::TranssionXosHios
    } else {
        OemTouchFamily::GenericAosp
    };

    let (min_pause_ms, max_pause_ms, clone_panel_name) = match family {
        OemTouchFamily::GamingHighHz       => (1.8, 3.8, "hwc_ts"),
        OemTouchFamily::XiaomiHyperMiui    => (1.8, 4.0, "hwc_ts"),
        OemTouchFamily::SamsungOneUi       => (2.0, 4.4, "hwc_sec"),
        OemTouchFamily::RealmeOplusColor   => (2.0, 4.5, "hwc_gdx"),
        OemTouchFamily::VivoOriginFuntouch => (2.5, 5.2, "hwc_gdx"),
        OemTouchFamily::HonorHuaweiMagic   => (2.5, 5.2, "hwc_kit"),
        OemTouchFamily::TranssionXosHios   => (2.2, 4.6, "hwc_mtk"),
        OemTouchFamily::TabletWide         => (2.5, 5.2, "hwc_ts"),
        OemTouchFamily::GenericAosp        => (2.5, 5.2, "hwc_ts"),
    };

    DeviceTouchProfile {
        family,
        coord_scale,
        subpixel_factor,
        active_poll_ms: 1,
        idle_poll_ms: 8,
        min_pause_ms,
        max_pause_ms,
        safe_palm_bezel_pct: 88,
        safe_palm_center_pct: 96,
        clone_panel_name,
    }
}
