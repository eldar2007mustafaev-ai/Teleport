#!/system/bin/sh
st() { settings put "$1" "$2" "$3" >/dev/null 2>&1; }
dl() { settings delete "$1" "$2" >/dev/null 2>&1; }

# 0. Авто-очистка старых "грязных" флагов, которые роняют траст-фактор
dl secure touch_slop
dl global touch_slop
dl system touch_slop
dl secure input_dispatch_timeout
dl global input_dispatch_timeout
dl system input_dispatch_timeout
dl global block_untrusted_touches
st system pointer_speed 0

# 1. Штатные настройки отзывчивости экрана и срез системных задержек тапа
if [ "$TP_RAW" = "1" ]; then
  st system increase_touch_sensitivity 1
  st system touch_sensitivity 1
  st secure tap_duration_enabled 0
  st secure touch_blocking_enabled 0
  st secure touch_exploration_enabled 0
fi

# 2. Адекватные пороги Android в пределах нормы (200..400 мс / 40..100 мс)
st secure long_press_timeout "$TP_LP_MS"
st secure multi_press_timeout "$TP_MP_MS"

# 3. Мульти-OEM игровой тач (только штатные OEM-настройки, без setprop debug.*)
if [ "$TP_OEM_BOOST" = "1" ]; then
  st global low_power 0
  st global disable_window_blurs 1
  st global wifi_scan_always_enabled 0
  st global ble_scan_always_enabled 0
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
      st system touch_response_level "$TP_OEM_LVL"
      st system touch_sensitivity_level "$TP_OEM_LVL"
      st system game_touch_response "$TP_OEM_LVL"
      st system game_touch_sensitivity "$TP_OEM_LVL"
      st system game_touch_resistant_area 0
      st secure miui_touch_sampling_rate "$TP_OEM_HZ"
      ;;
    oplus)
      st system oplus_customize_touch_response_speed 2
      st global oplus_customize_touch_response_speed 2
      st global oplus_customize_touch_report_rate "$TP_OEM_HZ"
      st system oplus_customize_touch_sampling_rate "$TP_OEM_HZ"
      st global high_touch_polling_rate 1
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
      st system touch_response_level "$TP_OEM_LVL"
      st system touch_sensitivity_level "$TP_OEM_LVL"
      ;;
  esac

  # 4. Безопасный анти-LTPO (только если экран >= 90 Гц, никогда не режет в 60)
  if [ "$TP_DEV_HZ" -ge 90 ] 2>/dev/null; then
    st system peak_refresh_rate "${TP_DEV_HZ}.0"
    st system min_refresh_rate "${TP_DEV_HZ}.0"
  fi

  # 5. Официальный Android 12+ GameManager для всех шутеров
  if [ -n "$TP_GAMES" ]; then
    (
      cmd power set-fixed-performance-mode-enabled true >/dev/null 2>&1
      for pkg in $TP_GAMES; do
        cmd game mode performance "$pkg" >/dev/null 2>&1
        am set-standby-bucket "$pkg" active >/dev/null 2>&1
        cmd deviceidle whitelist +"$pkg" >/dev/null 2>&1
      done
    ) </dev/null >/dev/null 2>&1 &
  fi
fi
