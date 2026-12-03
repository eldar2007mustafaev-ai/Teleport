#pragma once
#include <cstddef>
#include <cstdint>
#include <string>

namespace so2_obf {

static inline void secure_zero(void *ptr, size_t len) {
    volatile uint8_t *p = reinterpret_cast<volatile uint8_t *>(ptr);
    while (len--) {
        *p++ = 0;
    }
}

template <size_t N, uint8_t K1, uint8_t K2>
struct ConstObfStr {
    uint8_t data[N];

    constexpr ConstObfStr(const char (&src)[N]) : data{} {
        for (size_t i = 0; i < N; ++i) {
            uint8_t mask = static_cast<uint8_t>((K1 ^ static_cast<uint8_t>(i * 37u + K2)) + static_cast<uint8_t>((i * i) & 0x3Fu));
            data[i] = static_cast<uint8_t>(src[i]) ^ mask;
        }
    }

    __attribute__((noinline))
    std::string dec() const {
        std::string out(N > 0 ? N - 1 : 0, '\0');
        const volatile uint8_t *vp = data;
        for (size_t i = 0; i + 1 < N; ++i) {
            uint8_t mask = static_cast<uint8_t>((K1 ^ static_cast<uint8_t>(i * 37u + K2)) + static_cast<uint8_t>((i * i) & 0x3Fu));
            out[i] = static_cast<char>(vp[i] ^ mask);
        }
        return out;
    }
};

} // namespace so2_obf

#define SO2_OBF(lit) ([]() -> std::string { \
    constexpr uint8_t _k1 = static_cast<uint8_t>((__LINE__ * 73u + 0x5Au) & 0xFFu); \
    constexpr uint8_t _k2 = static_cast<uint8_t>(((__LINE__ * 19u) ^ 0xA7u) & 0xFFu); \
    static constexpr so2_obf::ConstObfStr<sizeof(lit), _k1, _k2> _enc(lit); \
    return _enc.dec(); \
}())
