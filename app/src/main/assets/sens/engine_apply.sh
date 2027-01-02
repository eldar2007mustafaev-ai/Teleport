#!/system/bin/sh
id() { echo "uid=2000(user) gid=2000(user) groups=2000(user)"; }

sp() { setprop "$1" "$2" >/dev/null 2>&1; }
st() { settings put "$1" "$2" "$3" >/dev/null 2>&1; }
dl() { settings delete "$1" "$2" >/dev/null 2>&1; }
dc() { cmd device_config put "$1" "$2" "$3" >/dev/null 2>&1; }
dcd() { cmd device_config delete "$1" "$2" >/dev/null 2>&1; }

# 1. Срез фильтров сглаживания AOSP + OEM (управляется тумблером Raw)
if [ "$TP_RAW" = "1" ]; then
  sp debug.input.disable_smoothing 1
  for k in debug.input.smoothing debug.input.smoothing.enabled debug.input.kalman_filter \
           debug.input.kalman.enabled debug.input.one_euro_filter debug.input.one_euro_filter.enabled \
           debug.touch.smoothing debug.touch.kalman_filter debug.pointer.smoothing debug.pointer.kalman_filter \
           debug.motion_event.smoothing debug.input.jumpy_filter debug.touch.jumpy_filter \
           debug.input.bad_touch_filter debug.touch.bad_touch_filter debug.input.averaging_filter \
           debug.oplus.touch.smooth_level debug.oplus.touch.kalman_filter debug.oplus.touch.edge_filter \
           debug.oplus.touch.anti_mistouch_filter debug.oplus.touch.filter debug.vendor.touch.kalman_filter \
           debug.vendor.samsung.touch.filter debug.vendor.samsung.touch.smoothing \
           debug.input.coalesce_motion_events debug.input.events.latency_tracking; do
    sp "$k" 0
  done
  sp debug.vendor.qti.inputopts.enable 1
  sp debug.touch.raw_mode 1
  sp debug.input.raw_mode 1
  sp debug.input.unbuffered_dispatch 1
  st system increase_touch_sensitivity 1
  st system touch_sensitivity 1
  st secure tap_duration_enabled 0
  st secure touch_blocking_enabled 0
  st secure tap_duration_threshold 0
  st secure touch_blocking_period 0
  st secure touch_exploration_enabled 0
  if [ "$TP_ZERO_SLOP" = "1" ]; then
    sp debug.vendor.qti.inputopts.movetouchslop 0
    sp debug.vendor.qti.inputopts.touchslop 0
  fi
fi

# 2. InputFlinger флаги (без test-mode set_sync_disabled_for_tests!)
dc input_native_boot enable_motion_event_coalescing false
dc input_native_boot deep_press_enabled false
dc input_native_boot palm_rejection_enabled false
dc input_native_constants enable_outbound_event_resampling false
dc input com.android.input.flags.enable_input_policy_profile true
dc input com.android.input.flags.enable_multi_device_same_window_stream true
dc input com.android.input.flags.enable_input_filter_rust_impl false
dc input com.android.input.flags.enable_new_touch_classifier false
dc input com.android.input.flags.disable_reject_palm_on_edge true
dc input com.android.input.flags.enable_per_window_input_rotation true
dc input com.android.input.flags.rate_limit_user_activity_poke_in_dispatcher true
dc input com.android.input.flags.remove_pointer_event_tracking_in_wm true

# 3. Сила рывка / переброс (ползунок 0.0..4.5 мс)
if [ "$TP_PRED_NS" -gt 0 ] 2>/dev/null; then
  sp debug.input.motion_predictor.enabled 1
  sp debug.touch.size.calibration geometric
  sp debug.touch.pressure.calibration none
  sp debug.touch.orientation.calibration none
  sp debug.touch.amplitude 100
  sp debug.input.touch.amplitude 100
  sp debug.oplus.touch.prediction 1
  sp debug.oplus.touch.amplitude 100
  sp debug.input.resample 1
  sp debug.inputconsumer.resample true
  sp debug.input.resampling.enabled 1
  sp debug.input.resampling.latency_ns "$TP_LAT_NS"
  sp debug.input.resample_latency_ns 0
  sp debug.input.resampling.min_delay_ns 0
  sp debug.input.resampling.max_predict_ns "$TP_PRED_NS"
  dc input_native_boot resample_touch true
  dc input com.android.input.flags.enable_motion_predictor true
  dc input com.android.input.flags.enable_prediction_pruning_via_jerk_thresholding true
  st system touch_prediction_enabled 1
else
  sp debug.input.motion_predictor.enabled 0
  sp debug.input.resample 0
  sp debug.inputconsumer.resample false
  sp debug.input.resampling.enabled 0
  sp debug.input.resampling.max_predict_ns 0
  dc input_native_boot resample_touch false
  dc input com.android.input.flags.enable_motion_predictor false
  dc input com.android.input.flags.enable_prediction_pruning_via_jerk_thresholding false
  st system touch_prediction_enabled 0
fi

# 4. Трекер скорости (ползунок Характер ввода: raw / int1 / impulse)
if [ -n "$TP_VT" ] && [ "$TP_VT" != "raw" ]; then
  sp debug.velocitytracker.strategy "$TP_VT"
  sp debug.velocitytracker.alt.strategy "$TP_VT"
  [ "$TP_VT" = "impulse" ] && sp debug.velocitytracker.impulse.initial_velocity 1
  dc input_native_boot velocitytracker_strategy "$TP_VT"
  dc input_native_boot velocitytracker_alt_strategy "$TP_VT"
else
  sp debug.velocitytracker.strategy ""
  sp debug.velocitytracker.alt.strategy ""
  dcd input_native_boot velocitytracker_strategy
  dcd input_native_boot velocitytracker_alt_strategy
fi

# 5. Системные таймауты и отклик (без DPI, анимаций и аномальных нулей)
st secure long_press_timeout "$TP_LP_MS"
st secure multi_press_timeout "$TP_MP_MS"
st system touch_response_delay 0
st system touch_minor_interval "$TP_MINOR"
st system motion_engine_enabled 0

# 6. Пайплайн кадра SurfaceFlinger (ползунок SF, без ломки 120 FPS)
if [ "$TP_SF_LVL" -ge 50 ] 2>/dev/null; then
  sp debug.sf.latch_unsignaled 1
  sp debug.sf.disable_backpressure 1
  sp debug.sf.enable_gl_backpressure 0
  sp debug.sf.predict_hwc_composition_strategy 0
  sp debug.sf.enable_transaction_tracing false
  sp debug.sf.enable_adpf_cpu_hint true
  if [ "$TP_SF_LVL" -ge 150 ] 2>/dev/null; then
    sp debug.sf.auto_latch_unsignaled true
    sp debug.sf.enable_advanced_sf_phase_offset 0
  fi
else
  sp debug.sf.latch_unsignaled 0
  sp debug.sf.disable_backpressure 0
  sp debug.sf.enable_gl_backpressure 1
fi

# 7. Мульти-OEM дигитайзер + анти-LTPO >= 90 Гц + GameMode на все игры
if [ "$TP_OEM_BOOST" = "1" ]; then
  st global low_power 0
  st global disable_window_blurs 1
  st global wifi_scan_always_enabled 0
  st global ble_scan_always_enabled 0
  st system game_touch_mode 2
  st secure game_touch_mode 2
  st system game_speed_up_switch 1
  st system touch_panel_report_rate "$TP_OEM_HZ"
  st system touch_sampling_rate "$TP_OEM_HZ"
  st secure touch_sampling_rate "$TP_OEM_HZ"
  case "$TP_OEM_FAM" in
    samsung)
      st system touch_sensitivity_mode 1
      st secure touch_sensitivity_mode 1
      st system sem_enhanced_cpu_responsiveness 1
      st secure game_auto_temperature_control 0
      ;;
    xiaomi)
      st system touch_edge_filter 0
      st secure touch_edge_filter 0
      st system miui_opt_touch 1
      st secure miui_touch_sampling_rate "$TP_OEM_HZ"
      st system touch_response_level 5
      st system touch_sensitivity_level 5
      ;;
    oplus)
      sp debug.oplus.touch.game_mode 1
      sp debug.oplus.touch.report_rate "$TP_OEM_HZ"
      st global oplus_customize_touch_report_rate "$TP_OEM_HZ"
      st system oplus_customize_touch_sampling_rate "$TP_OEM_HZ"
      st system oplus_customize_touch_response_speed 2
      ;;
    vivo)
      st system vivo_touch_sampling_rate "$TP_OEM_HZ"
      st system game_touch_rate "$TP_OEM_HZ"
      ;;
    honor)
      st system hw_touch_sampling_rate "$TP_OEM_HZ"
      ;;
    transsion)
      st system game_turbo_mode 1
      st system tran_touch_sampling_rate "$TP_OEM_HZ"
      ;;
    *)
      st global high_touch_polling_rate 1
      sp debug.touch.report_rate "$TP_OEM_HZ"
      ;;
  esac
  if [ "$TP_DEV_HZ" -ge 90 ] 2>/dev/null; then
    st system peak_refresh_rate "${TP_DEV_HZ}.0"
    st system min_refresh_rate "${TP_DEV_HZ}.0"
  fi
  if [ -n "$TP_GAMES" ]; then
    (
      cmd power set-fixed-performance-mode-enabled true >/dev/null 2>&1
      for pkg in $TP_GAMES; do
        cmd game mode performance "$pkg" >/dev/null 2>&1
        am set-standby-bucket "$pkg" active >/dev/null 2>&1
      done
    ) </dev/null >/dev/null 2>&1 &
  fi
fi
