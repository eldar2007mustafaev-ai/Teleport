#pragma once
#include <cstdint>

namespace so2_trap {

void init_trap_matrix();
void trip_trap_bit(uint32_t bit);
bool is_any_trap_tripped();
uint64_t get_trap_mask();

} // namespace so2_trap
