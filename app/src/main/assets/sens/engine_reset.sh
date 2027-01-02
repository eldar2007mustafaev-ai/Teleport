#!/system/bin/sh
sp() { setprop "$1" "$2" >/dev/null 2>&1; }
st() { settings put "$1" "$2" "$3" >/dev/null 2>&1; }
dl() { settings delete "$1" "$2" >/dev/null 2>&1; }
dcd() { cmd device_config delete "$1" "$2" >/dev/null 2>&1; }

for k in debug.input.disable_smoothing debug.input.smoothing debug.input.kalman_filter \
         debug.input.motion_predictor.enabled debug.input.resample debug.inputconsumer.resample \
         debug.input.resampling.enabled debug.velocitytracker.strategy debug.velocitytracker.alt.strategy \
         debug.input.unbuffered_dispatch debug.sf.auto_latch_unsignaled; do
  sp "$k" ""
done
sp debug.sf.latch_unsignaled 0
sp debug.sf.disable_backpressure 0
sp debug.sf.enable_gl_backpressure 1
sp debug.sf.predict_hwc_composition_strategy 1

dcd input_native_boot velocitytracker_strategy
dcd input_native_boot velocitytracker_alt_strategy
dcd input_native_boot resample_touch
dcd input_native_boot enable_motion_event_coalescing
dcd input_native_boot deep_press_enabled
dcd input_native_boot palm_rejection_enabled
dcd input_native_constants enable_outbound_event_resampling
dcd input com.android.input.flags.enable_motion_predictor
dcd input com.android.input.flags.enable_prediction_pruning_via_jerk_thresholding

dl secure long_press_timeout
dl secure multi_press_timeout
dl secure tap_duration_enabled
dl secure touch_blocking_enabled
dl secure tap_duration_threshold
dl secure touch_blocking_period
dl system touch_response_delay
dl system touch_minor_interval
dl system touch_prediction_enabled
dl system increase_touch_sensitivity
dl system min_refresh_rate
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
