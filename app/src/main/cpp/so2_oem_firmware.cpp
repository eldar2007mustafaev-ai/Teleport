#include "so2_oem_firmware.h"
#include "obf_vault.h"

#include <algorithm>
#include <cctype>
#include <cstdlib>
#include <cstring>
#include <sys/system_properties.h>

namespace so2_oem {

static std::string read_prop(const std::string &name) {
    char buf[PROP_VALUE_MAX] = {0};
    if (__system_property_get(name.c_str(), buf) > 0) {
        return std::string(buf);
    }
    return "";
}

static std::string to_lower_str(std::string s) {
    for (char &c : s) {
        c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
    }
    return s;
}

static std::string json_escape(const std::string &in) {
    std::string out;
    out.reserve(in.size() + 8);
    for (char c : in) {
        if (c == '"' || c == '\\') {
            out.push_back('\\');
            out.push_back(c);
        } else if (static_cast<unsigned char>(c) >= 0x20) {
            out.push_back(c);
        }
    }
    return out;
}

static int sdk_to_android_version(int sdk) {
    if (sdk >= 36) return 16;
    if (sdk == 35) return 15;
    if (sdk == 34) return 14;
    if (sdk == 33) return 13;
    if (sdk == 32 || sdk == 31) return 12;
    if (sdk == 30) return 11;
    if (sdk == 29) return 10;
    return 9;
}

OemFirmwareProfile detect_firmware_profile() {
    OemFirmwareProfile p;

    std::string sdkStr = read_prop(SO2_OBF("ro.build.version.sdk"));
    int sdk = std::atoi(sdkStr.c_str());
    p.android_sdk = (sdk >= 26 && sdk <= 45) ? sdk : 30;
    p.android_ver = sdk_to_android_version(p.android_sdk);
    p.supports_phantom_bypass = (p.android_sdk >= 31);
    p.supports_game_mode = (p.android_sdk >= 33);

    p.brand = read_prop(SO2_OBF("ro.product.manufacturer"));
    if (p.brand.empty()) p.brand = read_prop(SO2_OBF("ro.product.brand"));
    p.model = read_prop(SO2_OBF("ro.product.model"));

    std::string brandLow = to_lower_str(p.brand);
    std::string modelLow = to_lower_str(p.model);
    std::string charsLow = to_lower_str(read_prop(SO2_OBF("ro.build.characteristics")));

    if (charsLow.find(SO2_OBF("tablet")) != std::string::npos ||
        modelLow.find(SO2_OBF("pad")) != std::string::npos ||
        modelLow.find(SO2_OBF("tab")) != std::string::npos) {
        p.is_tablet = true;
    }

    // 1. Xiaomi / Redmi / POCO: MIUI 12.5 -> MIUI 14 -> HyperOS 1/2/3/4
    std::string hyperVer = read_prop(SO2_OBF("ro.mi.os.version.name"));
    std::string miuiVer = read_prop(SO2_OBF("ro.miui.ui.version.name"));
    std::string miuiInc = read_prop(SO2_OBF("ro.build.version.incremental"));
    if (!hyperVer.empty() || miuiInc.rfind("OS", 0) == 0) {
        p.rom_family = "HYPEROS";
        p.rom_version = !hyperVer.empty() ? hyperVer : miuiInc;
        p.subpixel_hint = 10;
        p.needs_display_id_reset = true;
        return p;
    }
    if (!miuiVer.empty() || brandLow.find("xiaomi") != std::string::npos ||
        brandLow.find("redmi") != std::string::npos || brandLow.find("poco") != std::string::npos) {
        p.rom_family = "MIUI";
        p.rom_version = !miuiVer.empty() ? miuiVer : "12.5+";
        p.subpixel_hint = 10;
        p.needs_display_id_reset = true;
        return p;
    }

    // 2. Transsion: Infinix (XOS), Tecno (HiOS), itel (itelOS)
    std::string transsionOs = read_prop(SO2_OBF("ro.os.version.name"));
    std::string transsionType = to_lower_str(read_prop(SO2_OBF("ro.transsion.os.type")));
    if (brandLow.find("infinix") != std::string::npos || transsionType.find("xos") != std::string::npos) {
        p.rom_family = "INFINIX_XOS";
        p.rom_version = !transsionOs.empty() ? transsionOs : "XOS";
        p.subpixel_hint = 1;
        p.needs_display_id_reset = true;
        return p;
    }
    if (brandLow.find("tecno") != std::string::npos || transsionType.find("hios") != std::string::npos) {
        p.rom_family = "TECNO_HIOS";
        p.rom_version = !transsionOs.empty() ? transsionOs : "HiOS";
        p.subpixel_hint = 1;
        p.needs_display_id_reset = true;
        return p;
    }
    if (brandLow.find("itel") != std::string::npos || !transsionType.empty()) {
        p.rom_family = "TRANSSION_OS";
        p.rom_version = !transsionOs.empty() ? transsionOs : "OS";
        p.subpixel_hint = 1;
        p.needs_display_id_reset = true;
        return p;
    }

    // 3. Realme UI / OPPO ColorOS / OnePlus OxygenOS
    std::string realmeVer = read_prop(SO2_OBF("ro.build.version.realmeui"));
    std::string oplusVer = read_prop(SO2_OBF("ro.build.version.oplusrom"));
    if (oplusVer.empty()) oplusVer = read_prop(SO2_OBF("ro.build.version.opporom"));
    if (!realmeVer.empty() || brandLow.find("realme") != std::string::npos) {
        p.rom_family = "REALME_UI";
        p.rom_version = !realmeVer.empty() ? realmeVer : (!oplusVer.empty() ? oplusVer : "RealmeUI");
        p.subpixel_hint = 4;
        p.needs_display_id_reset = true;
        return p;
    }
    if (brandLow.find("oneplus") != std::string::npos) {
        p.rom_family = "OXYGENOS";
        p.rom_version = !oplusVer.empty() ? oplusVer : "OxygenOS";
        p.subpixel_hint = 4;
        p.needs_display_id_reset = true;
        return p;
    }
    if (!oplusVer.empty() || brandLow.find("oppo") != std::string::npos) {
        p.rom_family = "COLOROS";
        p.rom_version = !oplusVer.empty() ? oplusVer : "ColorOS";
        p.subpixel_hint = 4;
        p.needs_display_id_reset = true;
        return p;
    }

    // 4. Samsung OneUI (2.5 -> 8)
    std::string oneUiVer = read_prop(SO2_OBF("ro.build.version.oneui"));
    if (!oneUiVer.empty() || brandLow.find("samsung") != std::string::npos) {
        p.rom_family = "ONEUI";
        p.rom_version = !oneUiVer.empty() ? oneUiVer : "OneUI";
        p.subpixel_hint = 4;
        p.needs_display_id_reset = true;
        return p;
    }

    // 5. Vivo / iQOO OriginOS & FuntouchOS
    std::string vivoVer = read_prop(SO2_OBF("ro.vivo.os.version"));
    if (!vivoVer.empty() || brandLow.find("vivo") != std::string::npos || brandLow.find("iqoo") != std::string::npos) {
        p.rom_family = "VIVO_ORIGIN";
        p.rom_version = !vivoVer.empty() ? vivoVer : "OriginOS";
        p.subpixel_hint = 4;
        p.needs_display_id_reset = false;
        return p;
    }

    // 6. Honor MagicOS / Huawei EMUI
    std::string magicVer = read_prop(SO2_OBF("ro.build.version.magic"));
    std::string emuiVer = read_prop(SO2_OBF("ro.build.version.emui"));
    if (!magicVer.empty() || brandLow.find("honor") != std::string::npos) {
        p.rom_family = "MAGIC_OS";
        p.rom_version = !magicVer.empty() ? magicVer : "MagicOS";
        p.subpixel_hint = 4;
        p.needs_display_id_reset = true;
        return p;
    }
    if (!emuiVer.empty() || brandLow.find("huawei") != std::string::npos) {
        p.rom_family = "EMUI";
        p.rom_version = !emuiVer.empty() ? emuiVer : "EMUI";
        p.subpixel_hint = 4;
        p.needs_display_id_reset = true;
        return p;
    }

    // 7. Gaming phones (ASUS ROG / Nubia RedMagic / BlackShark)
    if (brandLow.find("asus") != std::string::npos || brandLow.find("nubia") != std::string::npos ||
        modelLow.find("rog") != std::string::npos || modelLow.find("redmagic") != std::string::npos) {
        p.rom_family = "GAMING_OS";
        p.rom_version = "GamingHighHz";
        p.subpixel_hint = 10;
        return p;
    }

    // 8. Pixel / Motorola / Nothing / Lenovo / Generic AOSP
    p.rom_family = "AOSP";
    p.rom_version = "Android " + std::to_string(p.android_ver);
    return p;
}

std::string build_firmware_profile_json() {
    OemFirmwareProfile p = detect_firmware_profile();
    std::string js = "{";
    js += "\"rom\":\"" + json_escape(p.rom_family) + "\",";
    js += "\"ver\":\"" + json_escape(p.rom_version) + "\",";
    js += "\"brand\":\"" + json_escape(p.brand) + "\",";
    js += "\"model\":\"" + json_escape(p.model) + "\",";
    js += "\"sdk\":" + std::to_string(p.android_sdk) + ",";
    js += "\"android\":" + std::to_string(p.android_ver) + ",";
    js += "\"tablet\":" + std::string(p.is_tablet ? "true" : "false") + ",";
    js += "\"subpixel\":" + std::to_string(p.subpixel_hint) + ",";
    js += "\"game_mode\":" + std::string(p.supports_game_mode ? "true" : "false") + ",";
    js += "\"phantom_fix\":" + std::string(p.supports_phantom_bypass ? "true" : "false");
    js += "}";
    return js;
}

} // namespace so2_oem
