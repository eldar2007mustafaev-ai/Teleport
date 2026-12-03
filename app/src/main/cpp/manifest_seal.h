#pragma once
#include <cstddef>
#include <cstdint>

// Pass 1 placeholder (overwritten in CI build.yml with pinned AndroidManifest.xml + assets/tp_shield.bin + resources.arsc SHA-256)
static const size_t MANIFEST_SEAL_ACTIVE = 0;
static const uint8_t MANIFEST_SEAL_SEED[16] = {
    0x7C, 0x29, 0xD4, 0x81, 0x5E, 0xB3, 0x16, 0xEA,
    0x4F, 0x92, 0x05, 0xC8, 0x3A, 0x67, 0xFD, 0x11
};
static const uint8_t MANIFEST_SHA_ENC[64] = {0};
static const uint8_t SHIELD_ASSET_SHA_ENC[64] = {0};
static const uint8_t RES_ARSC_SHA_ENC[64] = {0};
