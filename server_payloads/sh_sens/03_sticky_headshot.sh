#!/system/bin/sh
# ПРОФИЛЬ: ЛИПКОСТЬ / ХЕДШОТ (стабильный микроаим, lsq2, ноль перелёта)
[ "$(getprop debug.so2.sens_profile)" = "sticky_headshot" ] && exit 0

sp() { [ "$(getprop "$1")" = "$2" ] || setprop "$1" "$2" 2>/dev/null; }
sp debug.so2.sens_profile sticky_headshot

# 1. Без ресэмплинга и предсказания (нет улёта после остановки пальца)
sp debug.inputconsumer.resample 0
sp debug.input.resampling.enabled 0
sp debug.input.resampling.latency_ns 0
sp debug.input.resampling.min_delay_ns 0
sp debug.input.resampling.max_predict_ns 0
sp debug.input.coalesce_motion_events 0
sp debug.input.unbuffered_dispatch 1
sp debug.input.motion_predictor.enabled 0
sp debug.input.motion_predictor.prediction_interval_ns 0
sp debug.input.log_resample_events 0

# 2. Квадратичный трекер lsq2 — стабильная фиксация без рваного срыва
sp debug.velocitytracker.strategy lsq2
sp debug.velocitytracker.alt.strategy lsq2
sp debug.velocitytracker.enable_prediction 0

# 3. Лёгкий анти-джиттер и стабилизация линии головы (без тяжелого мыла Kalman)
sp debug.input.disable_smoothing 0
sp debug.input.smoothing 0
sp debug.input.kalman_filter 0
sp debug.input.kalman.enabled 0
sp debug.touch.smoothing 0
sp debug.touch.kalman_filter 0
sp debug.pointer.smoothing 0
sp debug.pointer.kalman_filter 0
sp debug.motion_event.smoothing 0
sp debug.input.one_euro_filter.enabled 1
sp debug.input.filter.enabled 1
sp debug.input.filter.type one_euro
sp debug.touch.filter.level 1
sp debug.touch.noise.filter 1
sp debug.oplus.touch.jitter_filter 1
sp debug.oplus.touch.kalman_filter 0
sp debug.oplus.touch.smooth_level 1
sp debug.oplus.touch.smooth_filter 0
sp debug.oplus.touch.angle_snap 1
sp debug.oplus.touch.line_stabilizer 1
sp debug.oplus.touch.edge_filter 0
sp debug.oplus.touch.anti_mistouch_filter 0
sp debug.vendor.touch.kalman_filter 0

# 4. Минимальный порог старта + точная калибровка контакта
sp debug.input.slop 1
sp debug.touch.slop 1
sp debug.input.touch_slop 1
sp debug.vendor.qti.inputopts.enable 1
sp debug.vendor.qti.inputopts.movetouchslop 1
settings put secure tap_duration_threshold 0 2>/dev/null
settings put secure touch_blocking_period 0 2>/dev/null

sp debug.input.weight 1
sp debug.touch.weight 1
sp debug.pointer.weight 1
sp debug.touch.size.calibration box
sp debug.touch.pressure.calibration amplitude
sp debug.touch.orientation.calibration vector
sp debug.touch.distance.calibration none
sp debug.touch.dynamic_scaling 0
sp debug.oplus.touch.report_rate 1
sp debug.oplus.touch.game_mode 1
