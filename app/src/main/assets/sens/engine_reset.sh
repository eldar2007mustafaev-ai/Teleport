#!/system/bin/sh
st() { settings put "$1" "$2" "$3" >/dev/null 2>&1; }
dl() { settings delete "$1" "$2" >/dev/null 2>&1; }

cmd device_config set_sync_disabled_for_tests none >/dev/null 2>&1
for k in touch_slop input_dispatch_timeout long_press_timeout multi_press_timeout \
         tap_duration_enabled touch_blocking_enabled tap_duration_threshold touch_blocking_period; do
  dl secure "$k"
done
for k in touch_slop input_dispatch_timeout block_untrusted_touches; do
  dl global "$k"
done
for k in touch_slop input_dispatch_timeout increase_touch_sensitivity min_refresh_rate; do
  dl system "$k"
done
st system pointer_speed 0
st system touch_sensitivity 0
st system sem_enhanced_cpu_responsiveness 0
st global disable_window_blurs 0
st global wifi_scan_always_enabled 1
st global ble_scan_always_enabled 1
cmd power set-fixed-performance-mode-enabled false >/dev/null 2>&1

if [ -n "$TP_GAMES" ]; then
  (
    for pkg in $TP_GAMES; do
      cmd game mode standard "$pkg" >/dev/null 2>&1
    done
  ) </dev/null >/dev/null 2>&1 &
fi
