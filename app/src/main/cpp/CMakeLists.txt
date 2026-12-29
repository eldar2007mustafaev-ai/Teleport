cmake_minimum_required(VERSION 3.22.1)
project("so2")

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# v373: статик-библиотека so2_touch_dsp удалена — единственная функция
# compute_phase_lead_snap не вызывалась никем (живой DSP живёт в so2_dsp_engine.h,
# инстанцируется прямо в so2_native.cpp через InputDspEngine).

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

target_compile_options(so2_shield_core PRIVATE ${SO2_HARDENED_FLAGS})
target_compile_options(so2_pulse_core PRIVATE ${SO2_HARDENED_FLAGS})
target_compile_options(so2_honeypot_trap PRIVATE ${SO2_HARDENED_FLAGS})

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
        # v373: 16KB-страничные ядра (Android 15+). NDK r25 не выставляет
        # выравнивание сам — без этого флага ELF имеет p_align=4096 и не
        # загружается на 16KB-устройствах (бустер молча мёртв).
        -Wl,-z,max-page-size=16384
)

find_library(log-lib log)
find_library(z-lib z)
find_library(android-lib android)

target_link_libraries(
        so2
        so2_shield_core
        so2_pulse_core
        so2_honeypot_trap
        ${log-lib}
        ${z-lib}
        ${android-lib}
        dl
        m
)

# v373: цель VkLayer_tp_lod УДАЛЕНА — слой был неактивируем в принципе:
# отсутствовал обязательный VkLayer_tp_lod.json manifest (лоадер Vulkan его
# не видел), ни одна строка Kotlin не выставляла gpu_debug_* настройки, а
# CI не генерировал ни того, ни другого. ~700 КБ мёртвого .so в каждом APK.
# Источник сохранён в git-истории (git log -- vk_layer_tp_lod.cpp).
