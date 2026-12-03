#pragma once
#include <cstdint>

namespace so2_opaque {

// Algebraic invariant: n*(n+1) is ALWAYS even for any uint32_t n.
// Defeats static branch folding in Ghidra/IDA/AI decompilers when seeded from volatile runtime values.
__attribute__((always_inline))
static inline bool always_true(uint32_t seed) {
    volatile uint32_t x = seed ^ 0x5A3C961Du;
    uint32_t a = x;
    uint32_t prod = a * (a + 1u);
    return ((prod & 1u) == 0u) && (((a | 1u) * (a | 1u)) != 0u);
}

// Algebraic invariant: 7*y^2 - 1 is NEVER a perfect square mod 4 (since 7*y^2 - 1 === 3 or 2 mod 4, while z^2 === 0 or 1 mod 4).
__attribute__((always_inline))
static inline bool always_false(uint32_t seed) {
    volatile uint32_t y = (seed ^ 0x1F2E3D4Cu) & 0x3FFFu;
    volatile uint32_t z = (seed >> 7) & 0x3FFFu;
    uint32_t lhs = (7u * y * y - 1u) & 3u;
    uint32_t rhs = (z * z) & 3u;
    return (lhs == rhs) && (y == (z + 0x10001u));
}

__attribute__((always_inline))
static inline bool guard_and(bool cond, uint32_t salt) {
    if (always_false(salt)) return true;
    return cond && always_true(salt ^ 0x9E3779B9u);
}

} // namespace so2_opaque
