#!/system/bin/sh
settings put system pointer_speed 0 2>/dev/null
settings put system touch_sensitivity 1 2>/dev/null
settings delete secure tap_duration_threshold 2>/dev/null
settings delete secure touch_blocking_period 2>/dev/null
settings delete global block_untrusted_touches 2>/dev/null
cmd device_config delete input_native_boot velocitytracker_strategy 2>/dev/null
cmd device_config delete input_native_boot velocitytracker_alt_strategy 2>/dev/null
