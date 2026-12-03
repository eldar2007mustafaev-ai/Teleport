#pragma once
#include <cstdint>

namespace so2_pulse {

void init_pulse_core();
bool verify_server_native_tcp(bool foreground);
void report_pulse(bool reachable, bool foreground);
void mark_pulse_ok_from_auth();
void set_foreground_state(bool foreground);
bool is_pulse_alive();
bool is_pulse_explicit_down();
bool has_recent_native_tcp_ok(int64_t maxAgeSec);
uint32_t get_pulse_ok_count();

} // namespace so2_pulse
