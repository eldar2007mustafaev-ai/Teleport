#!/system/bin/sh
# ПРОФИЛЬ: СБРОС В СТОК
sp() { setprop "$1" "$2" 2>/dev/null; }
sp debug.so2.sens_profile ""
sp debug.touch.lock ""
sp debug.inputconsumer.resample 1
sp debug.input.resampling.enabled 1
sp debug.input.coalesce_motion_events 1
sp debug.input.unbuffered_dispatch 0
sp debug.input.disable_smoothing 0
sp debug.input.smoothing 1
sp debug.velocitytracker.strategy ""
sp debug.velocitytracker.alt.strategy ""
sp debug.velocitytracker.enable_prediction 1
sp debug.input.motion_predictor.enabled 1
sp debug.oplus.touch.game_mode 0
settings delete secure tap_duration_threshold 2>/dev/null
settings delete secure touch_blocking_period 2>/dev/null
