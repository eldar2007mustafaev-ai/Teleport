cmake_minimum_required(VERSION 3.22.1)
project("so2")

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# Static Library 1: Native touch-DSP math library
add_library(
        so2_touch_dsp
        STATIC
        so2_touch_dsp.cpp
)

# Static Library 2: Native Fortress Omega anti-hook / anti-dump / ELF integrity core
add_library(
        so2_shield_core
        STATIC
        so2_shield_core.cpp
)

# Static Library 3: Native 10s Server Pulse & Invisible Kill-Switch Core
add_library(
        so2_pulse_core
        STATIC
        so2_pulse_core.cpp
)

# Static Library 4: Native Encrypted Honeypot Trap Accumulator Matrix
add_library(
        so2_honeypot_trap
        STATIC
        so2_honeypot_trap.cpp
)

# Static Library 5: Native OEM Firmware Compatibility Core (MIUI 12.5-HyperOS 4, XOS, HiOS, RealmeUI, OneUI, OriginOS, Android 10-16 & Tablets)
add_library(
        so2_oem_firmware
        STATIC
        so2_oem_firmware.cpp
)

set(SO2_HARDENED_FLAGS
        -O3
        -fno-math-errno
        -fvisibility=hidden
        -ffunction-sections
        -fdata-sections
        -fno-rtti
        -fomit-frame-pointer
        -fno-unwind-tables
        -fno-asynchronous-unwind-tables
)

target_compile_options(so2_touch_dsp PRIVATE ${SO2_HARDENED_FLAGS})
target_compile_options(so2_shield_core PRIVATE ${SO2_HARDENED_FLAGS})
target_compile_options(so2_pulse_core PRIVATE ${SO2_HARDENED_FLAGS})
target_compile_options(so2_honeypot_trap PRIVATE ${SO2_HARDENED_FLAGS})
target_compile_options(so2_oem_firmware PRIVATE ${SO2_HARDENED_FLAGS})

add_library(
        so2
        SHARED
        so2_native.cpp
)

target_compile_options(so2 PRIVATE ${SO2_HARDENED_FLAGS})

target_link_options(
        so2
        PRIVATE
        -Wl,--gc-sections
        -Wl,--strip-all
        -Wl,--build-id=none
)

find_library(log-lib log)
find_library(z-lib z)
find_library(android-lib android)

target_link_libraries(
        so2
        so2_touch_dsp
        so2_shield_core
        so2_pulse_core
        so2_honeypot_trap
        so2_oem_firmware
        ${log-lib}
        ${z-lib}
        ${android-lib}
        dl
        m
)

# Native Vulkan Frame/LOD Layer (hardened symbol visibility & strip-all)
add_library(
        VkLayer_tp_lod
        SHARED
        vk_layer_tp_lod.cpp
)
target_compile_options(VkLayer_tp_lod PRIVATE ${SO2_HARDENED_FLAGS})
target_link_options(VkLayer_tp_lod PRIVATE -Wl,--gc-sections -Wl,--strip-all -Wl,--build-id=none)
