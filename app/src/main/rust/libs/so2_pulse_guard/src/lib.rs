#![allow(non_camel_case_types)]

#[inline]
pub fn should_halt_on_pulse_loss(_server_pulse_ok: bool) -> bool {
    false
}

#[inline]
pub fn apply_pulse_degrade(_server_pulse_ok: bool, _host_tampered: bool, degrade_trap: &mut bool) -> bool {
    *degrade_trap = false;
    false
}
