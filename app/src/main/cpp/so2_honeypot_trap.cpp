#include "so2_honeypot_trap.h"
#include "so2_opaque.h"

#include <atomic>

namespace so2_trap {

static constexpr uint64_t TRAP_XOR_KEY = 0x5A3C96E1F04782B5ULL;
static std::atomic<uint64_t> g_trap_mask_enc{TRAP_XOR_KEY};

void init_trap_matrix() {
    g_trap_mask_enc.store(TRAP_XOR_KEY);
}

void trip_trap_bit(uint32_t bit) {
    uint64_t cur = g_trap_mask_enc.load() ^ TRAP_XOR_KEY;
    cur |= (1ULL << (bit & 63U));
    g_trap_mask_enc.store(cur ^ TRAP_XOR_KEY);
}

uint64_t get_trap_mask() {
    return g_trap_mask_enc.load() ^ TRAP_XOR_KEY;
}

bool is_any_trap_tripped() {
    uint64_t m = get_trap_mask();
    return so2_opaque::guard_and(m != 0ULL, static_cast<uint32_t>((m ^ 0x91A3U) & 0xFFFFU));
}

} // namespace so2_trap
