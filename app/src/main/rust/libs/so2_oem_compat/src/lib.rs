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
    } else if low.contains("sec_ts") || low.contains("sec_touch") || low.contains("samsung") || low.contains("stm_ts") {
        OemTouchFamily::SamsungOneUi
    } else if low.contains("rog") || low.contains("nubia") || low.contains("redmagic") || low.contains("s3908") || low.contains("asus") {
        OemTouchFamily::GamingHighHz
    } else if low.contains("xiaomi") || low.contains("fts") || low.contains("redmi") || low.contains("poco")
        || low.contains("nt36") || low.contains("novatek") || low.contains("focaltech") || low.contains("ft3518")
        || subpixel_factor >= 8.0
    {
        OemTouchFamily::XiaomiHyperMiui
    } else if low.contains("oplus") || low.contains("realme") || low.contains("oppo") || low.contains("oneplus") || low.contains("touchpanel") {
        OemTouchFamily::RealmeOplusColor
    } else if low.contains("vivo") || low.contains("vts") || low.contains("goodix") || low.contains("gt9") || low.contains("gt98") {
        OemTouchFamily::VivoOriginFuntouch
    } else if low.contains("huawei") || low.contains("honor") || low.contains("ts_kit") || low.contains("thp") {
        OemTouchFamily::HonorHuaweiMagic
    } else if low.contains("mtk-tpd") || low.contains("transsion") || low.contains("infinix") || low.contains("tecno")
        || low.contains("hynitron") || low.contains("chipone") || low.contains("ilitek") || low.contains("himax")
        || low.contains("omnivision") || is_protocol_a
    {
        OemTouchFamily::TranssionXosHios
    } else {
        OemTouchFamily::GenericAosp
    };

    let (min_pause_ms, max_pause_ms, clone_panel_name) = match family {
        OemTouchFamily::GamingHighHz       => (1.8, 3.8, "fts_ts"),
        OemTouchFamily::XiaomiHyperMiui    => (1.8, 4.0, "fts_ts"),
        OemTouchFamily::SamsungOneUi       => (2.0, 4.4, "sec_touchscreen"),
        OemTouchFamily::RealmeOplusColor   => (2.0, 4.5, "goodix_ts"),
        OemTouchFamily::VivoOriginFuntouch => (2.5, 5.2, "goodix_ts"),
        OemTouchFamily::HonorHuaweiMagic   => (2.5, 5.2, "ts_kit"),
        OemTouchFamily::TranssionXosHios   => (2.2, 4.6, "mtk-tpd"),
        OemTouchFamily::TabletWide         => (2.5, 5.2, "fts_ts"),
        OemTouchFamily::GenericAosp        => (2.5, 5.2, "fts_ts"),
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
