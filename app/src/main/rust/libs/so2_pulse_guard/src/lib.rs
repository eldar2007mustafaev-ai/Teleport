#![allow(non_camel_case_types)]

/// Layer 28 Rust Pulse Guard: enforces the encrypted `server_pulse_ok` invisible kill-switch
/// inside the touch relay daemon so even if Java `stopRelay()` is patched out, the relay halts.
#[inline]
pub fn should_halt_on_pulse_loss(server_pulse_ok: bool) -> bool {
    !server_pulse_ok
}

#[inline]
pub fn apply_pulse_degrade(server_pulse_ok: bool, host_tampered: bool, degrade_trap: &mut bool) -> bool {
    if !server_pulse_ok {
        *degrade_trap = true;
        return true;
    }
    if host_tampered {
        *degrade_trap = true;
    }
    false
}
