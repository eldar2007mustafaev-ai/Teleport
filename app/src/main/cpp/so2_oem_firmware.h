#pragma once
#include <cstdint>
#include <string>

namespace so2_oem {

struct OemFirmwareProfile {
    int android_sdk = 30;
    int android_ver = 11;
    bool is_tablet = false;
    int touch_poll_ms = 1;
    int subpixel_hint = 1;
    bool needs_display_id_reset = false;
    bool supports_game_mode = false;
    bool supports_phantom_bypass = false;
    std::string rom_family;
    std::string rom_version;
    std::string brand;
    std::string model;
};

OemFirmwareProfile detect_firmware_profile();
std::string build_firmware_profile_json();

} // namespace so2_oem
