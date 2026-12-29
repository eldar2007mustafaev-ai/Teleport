#pragma once
#include <cstdint>

namespace so2_pulse {

void init_pulse_core();
void report_pulse(bool reachable, bool foreground);
void mark_pulse_ok_from_auth();
bool is_pulse_alive();

} // namespace so2_pulse
