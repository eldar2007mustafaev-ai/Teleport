package com.teleport.so2

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.InputFilter
import android.text.InputType
import android.text.SpannableString
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.inputmethod.InputMethodManager
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToInt
import kotlin.math.sqrt

class NativeTeleportUi(
    private val activity: Activity,
    private val bridge: AndroidBridge
) {

    private data class AimProfile(
        val id: String,
        val label: String,
        val badge: String,
        val desc: String,
        val confirm: Boolean = false
    )

    private data class SliderBinding(
        val id: String,
        val minVal: Int,
        val maxVal: Int,
        val step: Int,
        val seekBar: SeekBar,
        val pill: TextView,
        val formatter: (Int) -> String
    )

    private val injectProfileIds = setOf(
        "adaptive_auto", "hyper_direct", "budget_zero_lag", "ios_smooth", "rog_phone"
    )

    private data class ProfileTuning(
        val gain: Int,          // 50..190  -> 0.50..1.90
        val gainX: Int,         // 80..130  -> 0.80..1.30
        val gainY: Int,         // 80..130  -> 0.80..1.30
        val chunk: Int,         // 0..20    -> px
        val predict: Int,       // 0..5     -> frames
        val inertia: Int,       // 0..60    -> %
        val phaseLead: Int,     // 0..150   -> 0.00..1.50
        val microBoost: Int,    // 0..45    -> 0.00..0.45
        val settleMs: Int,      // 0..30    -> ms
        val touchFilter: Int,   // 0..90    -> jitter damping % (per profile)
        val dz: Int,            // 0..200   -> 0.00..2.00 px
        val nz: Int,            // 0..5     -> px (start only)
        val snap: Int,          // 0..15    -> deg
        val straighten: Int,    // 0..55    -> 0.00..0.55
        val anchor: Boolean,
        val antiTremorRecoil: Boolean
    )

    private var hasPendingConfigChanges: Boolean = false
    private var configEditorApplyBtn: TextView? = null
    private var configEditorDirtyHint: TextView? = null

    private fun defaultTuningForProfile(id: String): ProfileTuning = when (id) {
        "adaptive_auto" -> ProfileTuning(
            // Slightly firmer baseline: preserves direct touch travel while keeping device calibration.
            gain = 108, gainX = 106, gainY = 106, chunk = 9, predict = 2, inertia = 8,
            phaseLead = 126, microBoost = 30, settleMs = 11, touchFilter = 48, dz = 0, nz = 0, snap = 6, straighten = 26,
            anchor = true, antiTremorRecoil = true
        )
        "hyper_direct" -> ProfileTuning(
            gain = 100, gainX = 100, gainY = 100, chunk = 10, predict = 3, inertia = 0,
            phaseLead = 118, microBoost = 28, settleMs = 14, touchFilter = 35, dz = 0, nz = 0, snap = 6, straighten = 28,
            anchor = true, antiTremorRecoil = true
        )
        "budget_zero_lag" -> ProfileTuning(
            gain = 100, gainX = 100, gainY = 100, chunk = 6, predict = 2, inertia = 0,
            phaseLead = 110, microBoost = 26, settleMs = 10, touchFilter = 28, dz = 0, nz = 0, snap = 4, straighten = 18,
            anchor = true, antiTremorRecoil = true
        )
        "ios_smooth" -> ProfileTuning(
            gain = 100, gainX = 100, gainY = 100, chunk = 4, predict = 1, inertia = 8,
            phaseLead = 95, microBoost = 18, settleMs = 12, touchFilter = 62, dz = 0, nz = 0, snap = 5, straighten = 30,
            anchor = true, antiTremorRecoil = true
        )
        "rog_phone" -> ProfileTuning(
            gain = 100, gainX = 100, gainY = 100, chunk = 8, predict = 2, inertia = 0,
            phaseLead = 115, microBoost = 24, settleMs = 12, touchFilter = 62, dz = 0, nz = 0, snap = 5, straighten = 24,
            anchor = true, antiTremorRecoil = true
        )
        else -> defaultTuningForProfile("hyper_direct")
    }

    private fun pushTuningToBridgeSync(t: ProfileTuning, pushNow: Boolean = true) {
        bridge.setExtendedDspParams(t.inertia, t.phaseLead, t.microBoost)
        if (pushNow) {
            bridge.updateFixsensProfileConfig(
                t.gain, t.gainX, t.gainY, t.predict * 10, t.chunk,
                t.dz, t.nz * 100, t.snap * 10, t.straighten, t.settleMs, t.touchFilter,
                t.anchor, true, t.antiTremorRecoil, t.antiTremorRecoil
            )
        } else {
            bridge.setFixsensProfileTuningSilent(
                t.gain, t.gainX, t.gainY, t.predict * 10, t.chunk,
                t.dz, t.nz * 100, t.snap * 10, t.straighten, t.settleMs, t.touchFilter,
                t.anchor, true, t.antiTremorRecoil, t.antiTremorRecoil
            )
        }
    }

    private fun readProfileTuning(id: String): ProfileTuning {
        val d = defaultTuningForProfile(id)
        val p = "prof_v129_${id}_"
        return ProfileTuning(
            gain = prefs.getInt(p + "gain", d.gain).coerceIn(50, 190),
            gainX = prefs.getInt(p + "gainx", d.gainX).coerceIn(80, 130),
            gainY = prefs.getInt(p + "gainy", d.gainY).coerceIn(80, 130),
            chunk = prefs.getInt(p + "chunk", d.chunk).coerceIn(0, 20),
            predict = prefs.getInt(p + "predict", d.predict).coerceIn(0, 5),
            inertia = prefs.getInt(p + "inertia", d.inertia).coerceIn(0, 60),
            phaseLead = prefs.getInt(p + "phaselead", d.phaseLead).coerceIn(0, 150),
            microBoost = prefs.getInt(p + "microboost", d.microBoost).coerceIn(0, 45),
            settleMs = prefs.getInt(p + "settlems", d.settleMs).coerceIn(0, 30),
            touchFilter = prefs.getInt(p + "touchfilter", d.touchFilter).coerceIn(0, 90),
            dz = prefs.getInt(p + "dz", d.dz).coerceIn(0, 200),
            nz = prefs.getInt(p + "nz", d.nz).coerceIn(0, 5),
            snap = prefs.getInt(p + "snap", d.snap).coerceIn(0, 15),
            straighten = prefs.getInt(p + "straighten", d.straighten).coerceIn(0, 55),
            anchor = prefs.getBoolean(p + "anchor", d.anchor),
            antiTremorRecoil = prefs.getBoolean(p + "antitremor", d.antiTremorRecoil)
        )
    }

    private fun saveTuningObjectForProfile(id: String, t: ProfileTuning) {
        val p = "prof_v129_${id}_"
        prefs.edit()
            .putInt(p + "gain", t.gain.coerceIn(50, 190))
            .putInt(p + "gainx", t.gainX.coerceIn(80, 130))
            .putInt(p + "gainy", t.gainY.coerceIn(80, 130))
            .putInt(p + "chunk", t.chunk.coerceIn(0, 20))
            .putInt(p + "predict", t.predict.coerceIn(0, 5))
            .putInt(p + "inertia", t.inertia.coerceIn(0, 60))
            .putInt(p + "phaselead", t.phaseLead.coerceIn(0, 150))
            .putInt(p + "microboost", t.microBoost.coerceIn(0, 45))
            .putInt(p + "settlems", t.settleMs.coerceIn(0, 30))
            .putInt(p + "touchfilter", t.touchFilter.coerceIn(0, 90))
            .putInt(p + "dz", t.dz.coerceIn(0, 200))
            .putInt(p + "nz", t.nz.coerceIn(0, 5))
            .putInt(p + "snap", t.snap.coerceIn(0, 15))
            .putInt(p + "straighten", t.straighten.coerceIn(0, 55))
            .putBoolean(p + "anchor", t.anchor)
            .putBoolean(p + "antitremor", t.antiTremorRecoil)
            .apply()
    }

    private fun saveCurrentEditorTuningForProfile(id: String): ProfileTuning {
        val d = defaultTuningForProfile(id)
        val t = ProfileTuning(
            gain = (sliderValues["sl_fs_gain"] ?: d.gain).coerceIn(50, 190),
            gainX = (sliderValues["sl_fs_gain_x"] ?: d.gainX).coerceIn(80, 130),
            gainY = (sliderValues["sl_fs_gain_y"] ?: d.gainY).coerceIn(80, 130),
            chunk = (sliderValues["sl_fs_chunk"] ?: d.chunk).coerceIn(0, 20),
            predict = (sliderValues["sl_fs_predict"] ?: d.predict).coerceIn(0, 5),
            inertia = (sliderValues["sl_fs_inertia"] ?: d.inertia).coerceIn(0, 60),
            phaseLead = (sliderValues["sl_fs_phase_lead"] ?: d.phaseLead).coerceIn(0, 150),
            microBoost = (sliderValues["sl_fs_micro_boost"] ?: d.microBoost).coerceIn(0, 45),
            settleMs = (sliderValues["sl_fs_settle_ms"] ?: d.settleMs).coerceIn(0, 30),
            touchFilter = (sliderValues["sl_fs_touch_filter"] ?: d.touchFilter).coerceIn(0, 90),
            dz = (sliderValues["sl_fs_dz"] ?: d.dz).coerceIn(0, 200),
            nz = (sliderValues["sl_fs_nz"] ?: d.nz).coerceIn(0, 5),
            snap = (sliderValues["sl_fs_snap"] ?: d.snap).coerceIn(0, 15),
            straighten = (sliderValues["sl_fs_straighten"] ?: d.straighten).coerceIn(0, 55),
            anchor = prefs.getBoolean("tgFsAnchor", d.anchor),
            antiTremorRecoil = prefs.getBoolean("tgFsAntiTremorRecoil", d.antiTremorRecoil)
        )
        saveTuningObjectForProfile(id, t)
        if (id == "adaptive_auto") {
            prefs.edit().putInt("adaptive_inertia_pct", t.inertia).apply()
        }
        return t
    }

    private fun refreshConfigEditorApplyVisuals() {
        val th = theme()
        if (hasPendingConfigChanges) {
            configEditorDirtyHint?.apply {
                text = "● Есть неприменённые изменения — нажмите кнопку ниже"
                setTextColor(Color.parseColor("#FFD60A"))
            }
            configEditorApplyBtn?.apply {
                text = "⚡ Применить настройки (${shortProfileLabel(currentPresetId)})"
                applyGlass(this, GlassKind.ACTIVE, 999, 1.35f)
            }
        } else {
            configEditorDirtyHint?.apply {
                text = "✓ Все 13 параметров применены к ${shortProfileLabel(currentPresetId)}"
                setTextColor(th.accentBright)
            }
            configEditorApplyBtn?.apply {
                text = "✓ Применить настройки конфига"
                applyGlass(this, GlassKind.ACTIVE, 999, 1f)
            }
        }
    }

    private fun markConfigEditorDirty() {
        hasPendingConfigChanges = true
        refreshConfigEditorApplyVisuals()
    }

    private fun applyCurrentEditorConfigNow() {
        val t = saveCurrentEditorTuningForProfile(currentPresetId)
        hasPendingConfigChanges = false
        refreshConfigEditorApplyVisuals()
        persistMasterConfigSilent()
        runBg { pushTuningToBridgeSync(t, pushNow = true) }
        val gainStr = String.format(Locale.US, "%.2f", t.gain / 100.0)
        val msg = if (isMainTeleportOn) {
            "✓ Применено (${shortProfileLabel(currentPresetId)}): $gainStr • Чанки ${t.chunk} • Упр. ${t.predict} • Инерция ${t.inertia}%"
        } else {
            "✓ Сохранено для ${shortProfileLabel(currentPresetId)} ($gainStr / ${t.chunk} / ${t.predict}) — включите движок"
        }
        showToast(msg)
    }

    private fun setSyncedToggleProgrammatic(prefKey: String, value: Boolean) {
        prefs.edit().putBoolean(prefKey, value).apply()
        syncedSwitchRenderers[prefKey]?.forEach { r -> r(value, false) }
    }

    private fun shortProfileLabel(id: String): String = when (id) {
        "adaptive_auto" -> "АДАПТАЦИЯ"
        "hyper_direct" -> "МАКСИМАЛЬНО РЕЗКАЯ"
        "budget_zero_lag" -> "ДЛЯ БЮДЖЕТОК"
        "ios_smooth" -> "iOS ПЛАВНЫЙ"
        "rog_phone" -> "ROG PHONE"
        else -> "МАКСИМАЛЬНО РЕЗКАЯ"
    }

    private fun loadProfileTuningIntoEditor(id: String, pushToEngine: Boolean) {
        val t = readProfileTuning(id)
        setSliderValueProgrammatic("sl_fs_gain", t.gain)
        setSliderValueProgrammatic("sl_fs_gain_x", t.gainX)
        setSliderValueProgrammatic("sl_fs_gain_y", t.gainY)
        setSliderValueProgrammatic("sl_fs_chunk", t.chunk)
        setSliderValueProgrammatic("sl_fs_predict", t.predict)
        setSliderValueProgrammatic("sl_fs_inertia", t.inertia)
        setSliderValueProgrammatic("sl_fs_phase_lead", t.phaseLead)
        setSliderValueProgrammatic("sl_fs_micro_boost", t.microBoost)
        setSliderValueProgrammatic("sl_fs_settle_ms", t.settleMs)
        setSliderValueProgrammatic("sl_fs_touch_filter", t.touchFilter)
        setSliderValueProgrammatic("sl_fs_dz", t.dz)
        setSliderValueProgrammatic("sl_fs_nz", t.nz)
        setSliderValueProgrammatic("sl_fs_snap", t.snap)
        setSliderValueProgrammatic("sl_fs_straighten", t.straighten)
        setSyncedToggleProgrammatic("tgFsAnchor", t.anchor)
        setSyncedToggleProgrammatic("tgFsAntiTremorRecoil", t.antiTremorRecoil)
        activeConfigEditorBadge?.text = shortProfileLabel(id)
        activeConfigEditorHeader?.text = "Активный конфиг: ${shortProfileLabel(id)} • 13 ползунков • память устройства"
        hasPendingConfigChanges = false
        refreshConfigEditorApplyVisuals()
        if (pushToEngine) {
            runBg { pushTuningToBridgeSync(t, pushNow = true) }
        }
    }

    private fun resetActiveProfileToDefaults() {
        val id = currentPresetId
        val p = "prof_v129_${id}_"
        prefs.edit()
            .remove(p + "gain").remove(p + "gainx").remove(p + "gainy")
            .remove(p + "chunk").remove(p + "predict").remove(p + "inertia")
            .remove(p + "phaselead").remove(p + "microboost").remove(p + "settlems")
            .remove(p + "dz").remove(p + "nz").remove(p + "snap").remove(p + "straighten")
            .remove(p + "anchor").remove(p + "antitremor")
            .apply()
        loadProfileTuningIntoEditor(id, pushToEngine = true)
        persistMasterConfigSilent()
        showToast("Стандартные настройки восстановлены: ${shortProfileLabel(id)}")
    }

    private val defaultProfiles = listOf(
        AimProfile(
            "adaptive_auto",
            "1 · АДАПТАЦИЯ (АВТО-ПОДБОР)",
            "ВИРТ. ПОДБОР • 1:1 ИНЕРЦИЯ • ПРЕДИКЦИЯ 0–5",
            "Води пальцем — скрытое виртуальное пространство подберёт сенсу (0.50–1.00 + инерция 1:1), чанки и предикцию 0–5."
        ),
        AimProfile(
            "hyper_direct",
            "2 · МАКСИМАЛЬНО РЕЗКАЯ (МАКСИМУМ)",
            "1.00x • ЧАНКИ 10 • УПРЕЖД. 3 • 144 ГЦ",
            "Чистая Максимально резкая: Резкость 1.00, Чанки 10, Упреждение 3 кадра — ноль лагов и ноль увода прицела."
        ),
        AimProfile(
            "budget_zero_lag",
            "3 · ДЛЯ БЮДЖЕТОК (0ms ЛАГ)",
            "БЕЗ ЗАДЕРЖКИ • 1.00x • УПРЕЖД. 2 • 60–90 ГЦ",
            "Для бюджетных устройств (Realme, Redmi, Infinix, Unisoc/MTK): убирает задержку тача, упреждение 3 кадра и 0 лишних фильтров."
        ),
        AimProfile(
            "ios_smooth",
            "4 · ПЛАВНАЯ",
            "ШЁЛК • 1.00x • ЧАНКИ 4 • 144 ГЦ",
            "Очень плавное и мягкое ведение прицела без рывков и дребезга с ровной доводкой как на iPhone."
        ),
        AimProfile(
            "rog_phone",
            "5 · РЕЗКАЯ ПЛАВНАЯ",
            "ГЕЙМИНГ • 1.00x • ЧАНКИ 8 • УПРЕЖД. 2",
            "Чёткий игровой отклик, чуть ниже Бритвы PRO — идеальный баланс скорости фликов и контроля."
        )
    )

    private val prefs: SharedPreferences =
        activity.getSharedPreferences("so2_native_ui_v71", Context.MODE_PRIVATE)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioExecutor = Executors.newSingleThreadExecutor()

    private val loadedFonts: Map<String, Typeface> = mapOf(
        "sans" to loadAssetFont("fonts/so2_sans.ttf", Typeface.SANS_SERIF),
        "mono" to loadAssetFont("fonts/so2_mono.ttf", Typeface.MONOSPACE),
        "display" to loadAssetFont("fonts/so2_display.ttf", Typeface.DEFAULT_BOLD)
    )

    private val avatarFile: File = File(activity.filesDir, "so2_user_avatar.png")

    // Exact persisted visual & engine states matching index.html
    private var themeIndex: Int = readInitialThemeIdx()
    private var hdBgIndex: Int = readInitialOptionIdx("hd_bg", LiquidGlassCatalog.HD_BGS.map { it.id })
    private var shaderIndex: Int = readInitialOptionIdx("hd_shader", LiquidGlassCatalog.SHADERS.map { it.id }).coerceIn(0, LiquidGlassCatalog.SHADERS.lastIndex)
    private var fontIndex: Int = readInitialOptionIdx("local_font", LiquidGlassCatalog.FONTS.map { it.id })

    private var currentTab: Int = readInitialTabIdx()
    private var currentFloatTab: Float = currentTab.toFloat()
    private var currentPresetId: String = readPersistedStr("active_preset", "hyper_direct").let {
        if (it in injectProfileIds) it else "hyper_direct"
    }
    private var isMainTeleportOn: Boolean = false
    private var isPadModeEnabled: Boolean = false
    private var currentStretchRatio: String = readPersistedStr("stretch_ratio", "4:3")
    private var currentPixelScale: Int = readPersistedStr("pixel_scale", "100").toIntOrNull()?.coerceIn(50, 100) ?: 100
    private var anglePotatoEnabled: Boolean = readInitialAnglePotatoEnabled()
    private var anglePotatoPct: Int = readInitialAnglePotatoPct()
    private var fpsLockEnabled: Boolean = readInitialFpsLockEnabled()
    private var fpsLockTarget: Int = readInitialFpsLockTarget()
    private var oneClickActive: Boolean = readPersistedStr("one_click_tweaks", "0") == "1"

    // 19 Sens sliders + Crosshair + Overclock + Gyro slider values map
    private val sliderValues = HashMap<String, Int>()
    private val sliderBindings = HashMap<String, SliderBinding>()

    // Crosshair state
    private var chEnabled: Boolean = prefs.getBoolean("ch_enabled", false)
    private var chType: String = prefs.getString("ch_type", "cross") ?: "cross"
    private var chColorHex: String = prefs.getString("ch_color", "#30D158") ?: "#30D158"
    private var chOutline: Boolean = prefs.getBoolean("ch_outline", true)
    private var previewDayMode: Boolean = prefs.getBoolean("ch_day_mode", false)
    private var previewZoomFactor: Float = prefs.getFloat("ch_zoom", 1f)

    // Gyro state + live sensor visualizer
    private var gyroEnabled: Boolean = prefs.getBoolean("tgGyroFix", false)
    private var gyroOffsetPitch: Float = prefs.getFloat("gyro_off_p", 0f)
    private var gyroOffsetRoll: Float = prefs.getFloat("gyro_off_r", 0f)
    private var rawPitchDeg: Float = 0f
    private var rawRollDeg: Float = 0f

    private val sensorManager: SensorManager? =
        activity.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private var gyroSensorRegistered = false
    private val registeredGyroSensors = ArrayList<Sensor>()
    private var hasRotationVectorSensor = false
    private var hasPhysicalGyroscope = false
    private var lastGyroEventNs = 0L
    private val gyroListener = object : SensorEventListener {
        private fun publishOrientation() {
            if (currentTab == 3) {
                val p = rawPitchDeg - gyroOffsetPitch
                val r = rawRollDeg - gyroOffsetRoll
                gyroRadarView?.updateOrientation(p, r)
                gyroPitchVal?.text = String.format(Locale.US, "%.1f°", p)
                gyroRollVal?.text = String.format(Locale.US, "%.1f°", r)
            }
        }

        override fun onSensorChanged(event: SensorEvent) {
            when (event.sensor.type) {
                Sensor.TYPE_ROTATION_VECTOR -> {
                    if (event.values.size >= 3) {
                        val rotationMatrix = FloatArray(9)
                        val orientation = FloatArray(3)
                        SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                        SensorManager.getOrientation(rotationMatrix, orientation)
                        rawPitchDeg = Math.toDegrees(orientation[1].toDouble()).toFloat()
                        rawRollDeg = Math.toDegrees(orientation[2].toDouble()).toFloat()
                        publishOrientation()
                    }
                }
                Sensor.TYPE_GYROSCOPE -> {
                    // Integrate real angular velocity only when no fused rotation-vector sensor exists.
                    if (!hasRotationVectorSensor && event.values.size >= 3) {
                        val previous = lastGyroEventNs
                        lastGyroEventNs = event.timestamp
                        if (previous > 0L && event.timestamp > previous) {
                            val dt = ((event.timestamp - previous) / 1_000_000_000.0).toFloat()
                                .coerceIn(0f, 0.05f)
                            rawPitchDeg += Math.toDegrees((event.values[1] * dt).toDouble()).toFloat()
                            rawRollDeg += Math.toDegrees((event.values[0] * dt).toDouble()).toFloat()
                            publishOrientation()
                        }
                    }
                }
                Sensor.TYPE_ACCELEROMETER -> {
                    // Orientation fallback for devices without rotation-vector or gyro sensors.
                    if (!hasRotationVectorSensor && !hasPhysicalGyroscope && event.values.size >= 3) {
                        val ax = event.values[0]
                        val ay = event.values[1]
                        val az = event.values[2]
                        rawPitchDeg = Math.toDegrees(atan2(ay.toDouble(), sqrt((ax * ax + az * az).toDouble()))).toFloat()
                        rawRollDeg = Math.toDegrees(atan2((-ax).toDouble(), az.toDouble())).toFloat()
                        publishOrientation()
                    }
                }
            }
        }
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    }

    // Root layers
    private val rootLayout = FrameLayout(activity)
    private var animatedBgView: AnimatedBgView? = null
    private var hdBgView: HdBgView? = null
    private var shaderFxView: ShaderFxView? = null
    private val contentLayer = FrameLayout(activity)
    private var mainScrollView: ScrollView? = null
    private var mainScrollColumn: LinearLayout? = null
    private var tabViewport: FrameLayout? = null
    private val tabPages = ArrayList<LinearLayout>(5)
    private var savedMainScrollY: Int = 0
    private var tabGapPx: Int = 0
    private var viewportWidthPx: Int = 0

    // Bottom nav dock + 1:1 synchronized drag spring
    private var bottomNavBar: FrameLayout? = null
    private var navLiquidLens: View? = null
    private val navIcons = ArrayList<VectorNavIconView>(5)
    private val navLabels = ArrayList<TextView>(5)
    private var navSyncSpring: SpringAnimation? = null
    private var lensScaleXSpring: SpringAnimation? = null
    private var lensScaleYSpring: SpringAnimation? = null

    private val syncedSwitchRenderers = HashMap<String, MutableList<(Boolean, Boolean) -> Unit>>()
    private val activeAccordionAnimators = HashMap<View, ValueAnimator>()

    // Header & profile views
    private var topAvatarView: CircularAvatarView? = null
    private var profAvatarView: CircularAvatarView? = null
    private var topPlayerNick: TextView? = null
    private var topSubMini: TextView? = null
    private var shizukuDot: View? = null
    private var shizukuStateText: TextView? = null
    private var m3BgLabel: TextView? = null
    private var m3ShaderLabel: TextView? = null
    private var m3FontLabel: TextView? = null
    private var headerLiveCoreBadge: TextView? = null

    // Hub & dynamic views
    private var heroStateWord: TextView? = null
    private var liveScaleChip: TextView? = null
    private var heroPresetTitle: TextView? = null
    private var heroPowerBtn: TextView? = null
    private var heroMasterSwitchRender: ((Boolean, Boolean) -> Unit)? = null
    private var profileCardsContainer: LinearLayout? = null
    private val profileCardViews = HashMap<String, View>()
    private var activeConfigEditorBadge: TextView? = null
    private var activeConfigEditorHeader: TextView? = null
    private var openCustomAccordionAction: (() -> Unit)? = null

    private fun getCustomConfigName(): String =
        prefs.getString("custom_cfg_name", "")?.trim().takeUnless { it.isNullOrEmpty() } ?: StrVault.d(25866, byteArrayOf(97,-71,-90,-43,-66,-54,-111,-51,-38,57,5,15,-75,-13,81,-103,56,1,14,-122,-49))

    private fun getCustomConfigDesc(): String =
        prefs.getString("custom_cfg_desc", "")?.trim().takeUnless { it.isNullOrEmpty() }
            ?: StrVault.d(25903, byteArrayOf(104,117,-77,-55,-84,-82,117,-55,-76,-12,6,-124,-62,-3,36,67,-14,115,78,-78,-108,74,90,40,-65,78,-80,44,41,-16,89,10,127,-86,-76,31,-112,-63,-27,74,44,-116,-75,-78,-39,1,46,80,-16,-108,29,-108,72,86,-41,-2,35,-112,-16,-86,-39,38,74,-98,116,18,-18,78,126,4,32,4,79,-99,-86,111,-69,20,121,57,39,-104,108,15,-25,-35,-109,-87,92,102,97,-69,32,110,116,92,78,40,2,39,102,-92,-9,12,46,88,-87,-61,91,32,105,86,98,56))
    private val shelfCardViews = HashMap<String, View>()
    private var cloudCodeInput: EditText? = null

    // Crosshair views
    private var crosshairStateChip: TextView? = null
    private var chPreviewStageBox: FrameLayout? = null
    private var chPreviewCanvas: CrosshairPreviewCanvas? = null
    private var chModeRightLabel: TextView? = null
    private var chColorLiveDot: View? = null
    private var chSizeReadout: TextView? = null
    private var chColorHexBadge: TextView? = null
    private val chColorSwatches = HashMap<String, View>()
    private val chShapeTiles = HashMap<String, View>()
    private val chShapeIcons = ArrayList<TextView>()
    private var subBoxCrossLines: View? = null
    private var subBoxCenterDot: View? = null

    // Screen tab views
    private var curRatioBadge: TextView? = null
    private var stretchPreviewBox: StretchPreviewBoxView? = null
    private val ratioPillViews = HashMap<String, View>()
    private var stretchBtnLabel: TextView? = null
    private var pixelScaleBadge: TextView? = null
    private var pixelBigNumText: TextView? = null
    private var pixelProgressFill: View? = null
    private var pixelProgressSpacer: View? = null
    private val pixelTileViews = HashMap<Int, View>()
    private var anglePotatoBadge: TextView? = null
    private var anglePotatoStatusTxt: TextView? = null
    private var anglePotatoApplyBtn: TextView? = null
    private var anglePotatoResetBtn: TextView? = null
    private val anglePotatoPillViews = HashMap<Int, View>()
    private val anglePotatoPillSubTexts = HashMap<Int, TextView>()
    private var fpsLockBadge: TextView? = null
    private var fpsLockStatusTxt: TextView? = null
    private var fpsLockApplyBtn: TextView? = null
    private var fpsLockResetBtn: TextView? = null
    private var fpsLockSeekBar: SeekBar? = null
    private var fpsLockBigValTxt: TextView? = null
    private var fpsLockOemStrategyTxt: TextView? = null
    private var fpsLockToggleRender: ((Boolean, Boolean) -> Unit)? = null
    private var fpsLockToggleLabel: TextView? = null
    private val fpsLockPillViews = HashMap<Int, View>()
    private val fpsLockPillSubTexts = HashMap<Int, TextView>()

    // Boost tab views
    private var oneClickTweakStatusBadge: TextView? = null
    private var scanTierBadgeBtn: TextView? = null
    private var lastScanTier: String = "ULTRA"

    // Gyro tab views
    private var gyroRadarView: GyroRadarView? = null
    private var gyroCalibBadge: TextView? = null
    private var gyroPitchVal: TextView? = null
    private var gyroRollVal: TextView? = null
    private var gyroLiveHzVal: TextView? = null
    private var gyroStateChip: TextView? = null

    // Profile tab views
    private var profNickText: TextView? = null
    private var profSubVal: TextView? = null
    private var profKeyMasked: TextView? = null
    private var profHwidText: TextView? = null
    private var profDeviceModeText: TextView? = null

    // Modals & Toast
    private var toastView: TextView? = null
    private var authOverlay: FrameLayout? = null
    private var authErrorText: TextView? = null
    private var authSubmitBtn: TextView? = null
    private var shizukuModal: FrameLayout? = null
    private var avatarPickerModal: FrameLayout? = null
    private var screenCalibOverlay: FrameLayout? = null
    private var touchTestOverlay: FrameLayout? = null
    private var adaptiveOverlay: FrameLayout? = null
    private var adaptiveResetUiAction: (() -> Unit)? = null
    private var touchTestCoords: TextView? = null
    private var touchTestCanvas: TouchTestCanvasView? = null
    private var customColorModal: FrameLayout? = null
    private var chatOverlay: FrameLayout? = null
    private var chatOverlayInner: LinearLayout? = null
    private var chatStatusTv: TextView? = null
    private var chatStatusDot: View? = null
    private var chatMessagesCol: LinearLayout? = null
    private var chatScrollView: ScrollView? = null
    private var chatInputEt: EditText? = null
    private var chatRoomGlobalBtn: TextView? = null
    private var chatRoomTeamBtn: TextView? = null
    private var chatRoomDmBtn: TextView? = null
    private var chatAdminModal: FrameLayout? = null
    private var nickEditModal: FrameLayout? = null
    private var nickEditInput: EditText? = null
    private val chatManager: TeleportChatManager by lazy {
        TeleportChatManager(activity.applicationContext).apply {
            onStatusChanged = { status, online ->
                if (!destroyed) {
                    chatStatusTv?.text = status
                    chatStatusDot?.background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(Color.parseColor(if (online) "#30D158" else "#FF9F0A"))
                    }
                }
            }
            onMessagesUpdated = {
                if (!destroyed) renderChatMessages()
            }
            onSystemNotice = { notice ->
                if (!destroyed) showToast(notice)
            }
            onBannedOrKicked = { reason ->
                if (!destroyed) {
                    chatOverlay?.visibility = View.GONE
                    showToast(reason)
                    if (!bridge.isSessionHardVerified()) {
                        showAuthScreen(reason)
                    }
                }
            }
        }
    }

    private var insetTopPx: Int = 0
    private var insetBottomPx: Int = 0
    private var destroyed = false
    private var isAuthScreenShown = true
    private var cachedShizukuReady = false
    @Volatile private var fpsLockOperationInProgress = false
    private var lastToggleAt = 0L

    private val sliderPushRunnable = Runnable {
        persistMasterConfigSilent()
        pushCurrentSlidersToBridge()
    }
    private val crosshairIpcRunnable = Runnable {
        pushCrosshairIpcNow()
    }

    private val statusRefreshRunnable = object : Runnable {
        override fun run() {
            if (destroyed) return
            runBg {
                val hardOk = try { bridge.isSessionHardVerified() } catch (_: Throwable) { false }
                val natOk = try { NativeGuard.isIntegrityOk() && NativeGuard.isSessionActive() } catch (_: Throwable) { false }
                val shReady = try { bridge.isShizukuReady() } catch (_: Throwable) { false }
                mainHandler.post {
                    if (destroyed) return@post
                    if (!hardOk || !natOk) {
                        enforceAuthGateSentinel(hardOk, natOk)
                    }
                    if (shReady != cachedShizukuReady) {
                        refreshShizukuIndicator(shReady)
                    }
                }
            }
            mainHandler.postDelayed(this, 10000L)
        }
    }

    private fun enforceAuthGateSentinel(hardOk: Boolean, natOk: Boolean) {
        if (!hardOk || !natOk) {
            if (!isAuthScreenShown || authOverlay?.visibility != View.VISIBLE) {
                try { chatManager.disconnect() } catch (_: Throwable) {}
                chatOverlay?.visibility = View.GONE
                if (isMainTeleportOn) {
                    isMainTeleportOn = false
                    savePersistedStr("main_engine_power", "off")
                    refreshPowerStateUi(animate = false)
                }
                try { bridge.stopTeleport() } catch (_: Throwable) {}
                showAuthScreen(StrVault.d(12347, byteArrayOf(69,-86,-34,8,38,71,33,-1,98,19,78,15,110,52,-60,-24,124,-11,-60,40,103,51,-27,8,55,120,118,27,11,-10,122,-128,-115,33,104,-13,-83,21,12,58,51,-82,7,-1,96,6,-34,-108,87,-89,0,-34,-67,57,-31,48,-92,-36,-122,85,-91,-37,46,-112,81,-78,4,37,-121,28,-113,11,-66,-80,95)))
            }
        } else if (isAuthScreenShown && authOverlay?.visibility != View.VISIBLE) {
            authOverlay?.visibility = View.VISIBLE
        }
    }

    private val licensePollRunnable = object : Runnable {
        override fun run() {
            if (destroyed) return
            pollLicenseExpiration()
            mainHandler.postDelayed(this, 30000L)
        }
    }

    init {
        tabGapPx = dp(16)
        initDefaultSliderValues()
        loadSavedMasterConfig(silent = true)
        buildFullInterface()
        ShizukuManager.setUiStateListener { binderAlive, granted, explicitDeny ->
            if (destroyed) return@setUiStateListener
            val wasReady = cachedShizukuReady
            val readyNow = refreshShizukuIndicator()
            if (readyNow || granted) {
                shizukuModal?.visibility = View.GONE
                if (!wasReady) {
                    showToast("✓ Shizuku подключён и доступ выдан")
                }
            } else if (explicitDeny) {
                shizukuModal?.visibility = View.VISIBLE
                showToast("Доступ Shizuku отклонён — разрешите Teleport PRO")
            } else if (!binderAlive && !isAuthScreenShown) {
                cachedShizukuReady = false
            }
        }
        checkInitialAuth()
        registerGyroSensorIfNeeded()
        mainHandler.postDelayed(statusRefreshRunnable, 600L)
        mainHandler.postDelayed(licensePollRunnable, 30000L)
    }

    fun getRootView(): View = rootLayout

    private fun initDefaultSliderValues() {
        val _detectedHz = bridge.getDeviceMaxRefreshRate().coerceIn(60, 240)
        if (_detectedHz < 0) return
        val defaults = mapOf(
            "sl_sharp" to 1000, "sl_sx" to 1000, "sl_sy" to 1000,
            "sl_grid" to 10, "sl_pause" to 0, "sl_lead" to 100,
            "sl_stick" to 0, "sl_stick_delay" to 60, "sl_stick_force" to 50,
            "sl_chunks" to 1000, "sl_chunk_bypass" to 20, "sl_chunk_cap" to 100,
            "sl_chunkfast" to 1000, "sl_shot_pause" to 0, "sl_accel" to 1000,
            "sl_edge_reach" to 100, "sl_straight" to 0, "sl_recoil" to 100,
            "sl_grip_cap" to 50,
            "sl_ch_len" to 8, "sl_ch_thick" to 3, "sl_ch_gap" to 3,
            "sl_ch_dot" to 3, "sl_ch_op" to 100,
            "sl_gyro_sens" to 180, "sl_gyro_hz" to 400, "sl_gyro_smooth" to 0,
            "sl_gyro_deadzone" to 2,
            "sl_fs_gain" to 100,
            "sl_fs_chunk" to 10,
            "sl_fs_predict" to 3,
            "sl_fs_nz" to 0,
            "sl_fs_touch_filter" to 48,
            "sl_fs_snap" to 11,
            "sl_fs_straighten" to 46
        )
        defaults.forEach { (k, def) ->
            sliderValues[k] = prefs.getInt(k, def)
        }
        val initProf = readProfileTuning(currentPresetId)
        sliderValues["sl_fs_gain"] = initProf.gain
        sliderValues["sl_fs_chunk"] = initProf.chunk
        sliderValues["sl_fs_predict"] = initProf.predict
        sliderValues["sl_fs_nz"] = initProf.nz
        sliderValues["sl_fs_snap"] = initProf.snap
        sliderValues["sl_fs_straighten"] = initProf.straighten
        prefs.edit()
            .putBoolean("tgFsAnchor", initProf.anchor)
            .putBoolean("tgFsAntiTremorRecoil", initProf.antiTremorRecoil)
            .apply()
    }

    private fun readPersistedStr(key: String, fallback: String): String {
        val v = try { bridge.loadUiStateNative(key, "") } catch (_: Throwable) { "" }
        if (v.isNotBlank()) return v
        return try {
            prefs.getString(key, fallback) ?: fallback
        } catch (_: ClassCastException) {
            when (val raw = prefs.all[key]) {
                is Boolean -> if (raw) "1" else "0"
                is Number -> raw.toString()
                is String -> raw
                else -> fallback
            }
        } catch (_: Throwable) {
            fallback
        }
    }

    private fun savePersistedStr(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
        try { bridge.saveUiStateNative(key, value) } catch (_: Throwable) {}
    }

    private fun readPersistedBool(key: String, fallback: Boolean): Boolean {
        val nv = try { bridge.loadUiStateNative("b_$key", "") } catch (_: Throwable) { "" }
        if (nv == "1") return true
        if (nv == "0") return false
        return try {
            prefs.getBoolean(key, fallback)
        } catch (_: ClassCastException) {
            when (val raw = prefs.all[key]) {
                is Boolean -> raw
                is String -> raw == "1" || raw.equals("true", ignoreCase = true)
                is Number -> raw.toInt() != 0
                else -> fallback
            }
        } catch (_: Throwable) {
            fallback
        }
    }

    private fun savePersistedBool(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
        try { bridge.saveUiStateNative("b_$key", if (value) "1" else "0") } catch (_: Throwable) {}
    }

    private fun readInitialThemeIdx(): Int {
        val raw = readPersistedStr("theme_idx", "0")
        return (raw.toIntOrNull() ?: 0).coerceIn(0, LiquidGlassCatalog.THEMES.lastIndex)
    }

    private fun readInitialAnglePotatoEnabled(): Boolean {
        val raw = readPersistedStr("angle_potato_enabled", "")
        if (raw == "1") return true
        if (raw == "0") return false
        return try {
            activity.getSharedPreferences("so2_tp_cfg_v10", Context.MODE_PRIVATE)
                .getBoolean("angle_potato_active", false)
        } catch (_: Throwable) { false }
    }

    private fun normalizeSmoothPotatoPct(v: Int): Int = when {
        v >= 101 -> OemPotatoGraphicsLib.PCT_PLASTICINE_FULLRES
        v <= 72 -> 65
        v <= 84 -> 80
        v <= 94 -> 90
        else -> 100
    }

    private fun readInitialAnglePotatoPct(): Int {
        val raw = readPersistedStr("angle_potato_pct", "").toIntOrNull()
        if (raw != null) return normalizeSmoothPotatoPct(raw)
        val engPct = try {
            activity.getSharedPreferences("so2_tp_cfg_v10", Context.MODE_PRIVATE)
                .getInt("angle_potato_pct", 70)
        } catch (_: Throwable) { 70 }
        return normalizeSmoothPotatoPct(engPct)
    }

    private fun readInitialFpsLockEnabled(): Boolean {
        val raw = readPersistedStr("fps_lock_enabled", "")
        if (raw == "1") return true
        if (raw == "0") return false
        return try {
            activity.getSharedPreferences("so2_tp_cfg_v10", Context.MODE_PRIVATE)
                .getBoolean("fps_lock_active", false)
        } catch (_: Throwable) { false }
    }

    private fun isXiaomiPocoDevice(): Boolean {
        val maker = (android.os.Build.MANUFACTURER ?: "").lowercase(java.util.Locale.US)
        val brand = (android.os.Build.BRAND ?: "").lowercase(java.util.Locale.US)
        return maker.contains("xiaomi") || maker.contains("redmi") || brand.contains("poco") || brand.contains("xiaomi") || brand.contains("redmi")
    }

    private fun getDeviceFpsTiers(): List<Int> {
        val csv = try { bridge.getAvailableFpsTiersCsv() } catch (_: Throwable) { "" }
        val parsed = csv.split(",").mapNotNull { it.trim().toIntOrNull() }
            .filter { it in 60..240 }.distinct().sorted()
        if (parsed.isNotEmpty()) return parsed
        // If Android cannot provide a mode list, trust only the exact reported
        // maximum. Never invent intermediate fixed modes from a numeric ceiling.
        val maxHz = try { bridge.getDeviceMaxRefreshRateJs().coerceIn(60, 240) } catch (_: Throwable) { 60 }
        val knownFixedModes = setOf(60, 72, 83, 90, 120, 144, 165, 180, 240)
        return if (maxHz in knownFixedModes) listOf(60, maxHz).distinct().sorted() else listOf(60)
    }

    private fun snapToDeviceFpsTier(raw: Int): Int {
        val tiers = getDeviceFpsTiers()
        return tiers.minByOrNull { kotlin.math.abs(it - raw) } ?: tiers.last()
    }

    private fun readInitialFpsLockTarget(): Int {
        val tiers = getDeviceFpsTiers()
        val raw = readPersistedStr("fps_lock_target", "").toIntOrNull()
        if (raw != null && raw in tiers) return raw
        val engVal = try {
            activity.getSharedPreferences("so2_tp_cfg_v10", Context.MODE_PRIVATE)
                .getInt("fps_lock_value", tiers.last())
        } catch (_: Throwable) { tiers.last() }
        return snapToDeviceFpsTier(if (engVal >= 60) engVal else tiers.last())
    }

    private fun readAngleBoolPref(prefKey: String, vaultKey: String, defaultVal: Boolean): Boolean {
        val v = readPersistedStr(vaultKey, "")
        if (v == "1") {
            if (!prefs.contains(prefKey)) prefs.edit().putBoolean(prefKey, true).apply()
            return true
        }
        if (v == "0") {
            if (!prefs.contains(prefKey)) prefs.edit().putBoolean(prefKey, false).apply()
            return false
        }
        return prefs.getBoolean(prefKey, defaultVal)
    }

    private fun readInitialOptionIdx(key: String, ids: List<String>): Int {
        val raw = readPersistedStr(key, ids.first())
        val idx = ids.indexOf(raw)
        return if (idx >= 0) idx else 0
    }

    private fun readInitialTabIdx(): Int {
        val tabNames = listOf("tabSens", "tabScreen", "tabBoost", "tabGyro", "tabProfile")
        val raw = readPersistedStr("last_active_tab", "tabSens")
        val idx = tabNames.indexOf(raw)
        return if (idx >= 0) idx else prefs.getInt("last_tab", 0).coerceIn(0, 4)
    }

    private fun theme(): LiquidTheme =
        LiquidGlassCatalog.THEMES[themeIndex.coerceIn(0, LiquidGlassCatalog.THEMES.lastIndex)]

    private fun activeFont(): Typeface {
        val id = LiquidGlassCatalog.FONTS[fontIndex.coerceIn(0, LiquidGlassCatalog.FONTS.lastIndex)].id
        return loadedFonts[id] ?: Typeface.SANS_SERIF
    }

    private fun monoFont(): Typeface = loadedFonts["mono"] ?: Typeface.MONOSPACE

    private fun dp(v: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), activity.resources.displayMetrics
    ).toInt()

    private fun dpf(v: Float): Float = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, v, activity.resources.displayMetrics
    )

    private fun loadAssetFont(path: String, fallback: Typeface): Typeface {
        return try {
            Typeface.createFromAsset(activity.assets, path)
        } catch (_: Throwable) {
            fallback
        }
    }

    private fun glass(kind: GlassKind, radiusDp: Int, strokeDp: Float = 1f): LiquidGlassDrawable {
        return LiquidGlassDrawable(theme(), kind, dpf(radiusDp.toFloat()), dpf(strokeDp).coerceAtLeast(1.5f))
    }

    private fun applyGlass(view: View, kind: GlassKind, radiusDp: Int, strokeDp: Float = 1f) {
        view.background = glass(kind, radiusDp, strokeDp)
        LiquidGlassCatalog.clipRounded(view, dpf(radiusDp.toFloat()))
    }

    private fun attachSpringPress(view: View, scaleDown: Float = 0.96f) {
        val sx = SpringAnimation(view, DynamicAnimation.SCALE_X, 1f).apply {
            spring.stiffness = SpringForce.STIFFNESS_MEDIUM
            spring.dampingRatio = SpringForce.DAMPING_RATIO_MEDIUM_BOUNCY
        }
        val sy = SpringAnimation(view, DynamicAnimation.SCALE_Y, 1f).apply {
            spring.stiffness = SpringForce.STIFFNESS_MEDIUM
            spring.dampingRatio = SpringForce.DAMPING_RATIO_MEDIUM_BOUNCY
        }
        view.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    sx.animateToFinalPosition(scaleDown)
                    sy.animateToFinalPosition(scaleDown)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    sx.animateToFinalPosition(1f)
                    sy.animateToFinalPosition(1f)
                }
            }
            false
        }
    }

    // =========================================================================
    // FULL 1:1 INTERFACE CONSTRUCTION
    // =========================================================================
    private fun buildFullInterface() {
        savedMainScrollY = mainScrollView?.scrollY ?: savedMainScrollY
        syncedSwitchRenderers.clear()
        sliderBindings.clear()
        activeAccordionAnimators.values.forEach { it.cancel() }
        activeAccordionAnimators.clear()
        animatedBgView?.release()
        hdBgView?.release()
        shaderFxView?.release()
        GleamSyncEngine.clearCards()
        gyroRadarView?.release()
        viewportWidthPx = 0
        navSyncSpring?.cancel()

        val wasAuthVisible = isAuthScreenShown
        val prevErr = authErrorText?.text?.toString().orEmpty()

        rootLayout.removeAllViews()
        val curTheme = theme()

        // Background Layer 1: #animatedBgLayer
        val animBg = AnimatedBgView(activity, curTheme)
        animatedBgView = animBg
        rootLayout.addView(animBg, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))

        // Background Layer 2: #hdBgLayer + #hdTintLayer
        val hdBg = HdBgView(activity, curTheme)
        hdBg.setBgAsset(LiquidGlassCatalog.HD_BGS[hdBgIndex].assetFile)
        hdBgView = hdBg
        rootLayout.addView(hdBg, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))

        // Background Layer 3: #shaderFxLayer
        val shFx = ShaderFxView(activity, curTheme)
        shFx.setShaderMode(LiquidGlassCatalog.SHADERS[shaderIndex].id)
        shaderFxView = shFx
        rootLayout.addView(shFx, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))

        // Foreground Responsive Container (.app-container max-width 500dp / 760dp tablet)
        contentLayer.removeAllViews()
        val screenW = activity.resources.displayMetrics.widthPixels
        val isWide = activity.resources.configuration.smallestScreenWidthDp >= 600
        val containerW = screenW.coerceAtMost(dp(if (isWide) 760 else 500))

        val centeredShell = FrameLayout(activity)

        val outerScroll = ScrollView(activity).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            clipToPadding = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                setOnScrollChangeListener { _, _, _, _, _ ->
                    GleamSyncEngine.notifyUserScrolling()
                }
            }
        }
        mainScrollView = outerScroll

        val scrollCol = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            val topPad = if (insetTopPx > 0) insetTopPx + dp(12) else dp(16)
            setPadding(dp(14), topPad, dp(14), dp(108) + insetBottomPx)
        }
        mainScrollColumn = scrollCol

        // Exact .top-brand-header (inside scroll flow — never blocks scrolling content!)
        scrollCol.addView(buildTopBrandHeader(), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) })

        // Exact .tab-viewport holding all 5 pages synced 1:1 with bottom nav drag!
        val vp = FrameLayout(activity).apply {
            clipChildren = true
            clipToPadding = true
        }
        tabViewport = vp
        tabPages.clear()

        val pageBuilders = listOf(
            ::buildSensTab,
            ::buildScreenTab,
            ::buildBoostTab,
            ::buildGyroTab,
            ::buildProfileTab
        )
        pageBuilders.forEachIndexed { idx, builder ->
            val page = builder()
            page.visibility = if (idx == currentTab) View.VISIBLE else View.GONE
            tabPages.add(page)
            vp.addView(page, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP
            ))
        }

        vp.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            if (v.width > 0 && v.width != viewportWidthPx) {
                viewportWidthPx = v.width
                layoutPagesAtPosition(currentFloatTab, isDragging = false)
                if (savedMainScrollY > 0) {
                    val sy = savedMainScrollY
                    outerScroll.post { outerScroll.scrollTo(0, sy) }
                }
            }
        }

        scrollCol.addView(vp, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        outerScroll.addView(scrollCol, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        centeredShell.addView(outerScroll, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))

        // Exact Floating Bottom Nav Bar (#bottomNavBar: 68dp height, 999dp pill, max-width 480dp)
        val nav = buildFloatingBottomNavBar()
        bottomNavBar = nav
        centeredShell.addView(nav, FrameLayout.LayoutParams(
            (containerW - dp(44)).coerceAtMost(dp(372)),
            dp(62),
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        ).apply { bottomMargin = dp(11) + insetBottomPx })

        contentLayer.addView(centeredShell, FrameLayout.LayoutParams(
            containerW, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER_HORIZONTAL
        ))
        rootLayout.addView(contentLayer, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))

        // Exact Modals & Overlays from index.html
        val avModal = buildAvatarPickerModal()
        avatarPickerModal = avModal
        rootLayout.addView(avModal, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))

        val calOverlay = buildScreenCalibOverlay()
        screenCalibOverlay = calOverlay
        rootLayout.addView(calOverlay, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))

        val ttOverlay = buildTouchTestOverlay()
        touchTestOverlay = ttOverlay
        rootLayout.addView(ttOverlay, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))

        val adOverlay = buildAdaptiveOverlay()
        adaptiveOverlay = adOverlay
        rootLayout.addView(adOverlay, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))

        val ccModal = buildCustomColorModal()
        customColorModal = ccModal
        rootLayout.addView(ccModal, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))

        val chOverlay = buildChatOverlay()
        chatOverlay = chOverlay
        rootLayout.addView(chOverlay, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))

        val nkModal = buildNickEditModal()
        nickEditModal = nkModal
        rootLayout.addView(nkModal, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))

        val shModal = buildShizukuRequiredModal()
        shizukuModal = shModal
        rootLayout.addView(shModal, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))

        val auth = buildAuthOverlay()
        val sessionVerifiedNow = try { bridge.isSessionHardVerified() && NativeGuard.isSessionActive() && GlMetricsBridge.m16() && ((GlMetricsBridge.m23() and 0x1FF) == 0x1FF) } catch (_: Throwable) { false }
        if (wasAuthVisible || !sessionVerifiedNow) {
            isAuthScreenShown = true
            auth.visibility = View.VISIBLE
            if (prevErr.isNotBlank()) {
                authErrorText?.text = prevErr
                authErrorText?.visibility = View.VISIBLE
            }
        }
        authOverlay = auth
        rootLayout.addView(auth, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))

        // Exact #cyberToast
        val toast = TextView(activity).apply {
            setTextColor(Color.WHITE)
            textSize = 12.5f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(20), dp(10), dp(20), dp(10))
            applyGlass(this, GlassKind.ACTIVE, 999, 1.1f)
            visibility = View.GONE
            elevation = dpf(24f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        toastView = toast
        rootLayout.addView(toast, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.CENTER_HORIZONTAL
        ).apply { topMargin = (if (insetTopPx > 0) insetTopPx else dp(32)) + dp(10) })

        applyFontRecursive(rootLayout, activeFont())
        refreshPresetBadgesAndHighlights()
        refreshPowerStateUi()
        refreshShizukuIndicator()
        refreshAvatarDisplays()
        updateNavVisualState(currentFloatTab, isDragging = false)
    }

    // =========================================================================
    // EXACT .top-brand-header (Avatar, Title, Shizuku, 3 M3 Chips, Core + 7 Theme Dots)
    // =========================================================================
    private fun buildTopBrandHeader(): View {
        val header = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            applyGlass(this, GlassKind.SURFACE, 28, 1f)
        }

        // Row 1: .top-brand-row
        val topRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val nick = bridge.getSavedNickname().ifEmpty { "login" }
        val avatar = CircularAvatarView(activity, theme()).apply {
            setOnClickListener { openAvatarPickerModal() }
        }
        attachSpringPress(avatar, 0.93f)
        topAvatarView = avatar
        topRow.addView(avatar, LinearLayout.LayoutParams(dp(46), dp(46)).apply { marginEnd = dp(12) })

        val titleCol = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val titleSpan = SpannableString("Teleport PRO").apply {
            setSpan(ForegroundColorSpan(theme().accentBright), 9, 12, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        titleCol.addView(TextView(activity).apply {
            text = titleSpan
            setTextColor(Color.WHITE)
            textSize = 17f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })

        val metaRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val nickTv = TextView(activity).apply {
            text = "Игрок: $nick • "
            setTextColor(Color.argb(199, 232, 242, 255))
            textSize = 12f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        topPlayerNick = nickTv
        val subTv = TextView(activity).apply {
            text = StrVault.d(25940, byteArrayOf(43,-105,49,-63,15,25,74,65,63,121,-13,-101,50,-62))
            setTextColor(Color.parseColor("#30D158"))
            textSize = 12f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            maxLines = 1
        }
        topSubMini = subTv
        metaRow.addView(nickTv)
        metaRow.addView(subTv)
        titleCol.addView(metaRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(2) })

        topRow.addView(titleCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dp(8)
        })

        // .shizuku-status-pill
        val shizukuPill = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(38)
            setPadding(dp(14), dp(6), dp(14), dp(6))
            applyGlass(this, GlassKind.BTN_DARK, 999, 1f)
            setOnClickListener { requestAndRecheckShizuku() }
        }
        val dot = View(activity).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#FF453A"))
            }
        }
        shizukuDot = dot
        val stTxt = TextView(activity).apply {
            text = StrVault.d(25977, byteArrayOf(-42,33,-106,8,-58,-37,1,39,72,-128,41,-61,-68,-125,126,-104))
            setTextColor(Color.parseColor("#FF453A"))
            textSize = 12f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            maxLines = 1
        }
        shizukuStateText = stTxt
        shizukuPill.addView(dot, LinearLayout.LayoutParams(dp(9), dp(9)).apply { marginEnd = dp(7) })
        shizukuPill.addView(stTxt)
        attachSpringPress(shizukuPill, 0.94f)
        topRow.addView(shizukuPill)
        header.addView(topRow)

        // Row 2: .m3-visual-bar (Фон / Шейдер / Шрифт with exact vector icons!)
        val visualBar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        fun makeM3Chip(iconIdx: Int, initialLabel: String, onClick: () -> Unit): Pair<LinearLayout, TextView> {
            val chip = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(dp(8), 0, dp(8), 0)
                applyGlass(this, GlassKind.M3_CHIP, 10, 1f)
                setOnClickListener { onClick() }
            }
            val iv = VectorNavIconView(activity, iconIdx).apply {
                iconColor = Color.argb(235, 255, 255, 255)
            }
            val tv = TextView(activity).apply {
                text = initialLabel
                setTextColor(Color.WHITE)
                textSize = 11f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            chip.addView(iv, LinearLayout.LayoutParams(dp(14), dp(14)).apply { marginEnd = dp(5) })
            chip.addView(tv)
            attachSpringPress(chip, 0.95f)
            return chip to tv
        }

        val (bgChip, bgLbl) = makeM3Chip(5, "Фон: ${LiquidGlassCatalog.HD_BGS[hdBgIndex].label}") { cycleHdBackground() }
        val (shChip, shLbl) = makeM3Chip(6, "Шейдер: ${LiquidGlassCatalog.SHADERS[shaderIndex].label}") { cycleHdShader() }
        val (fnChip, fnLbl) = makeM3Chip(7, "Шрифт: ${LiquidGlassCatalog.FONTS[fontIndex].label}") { cycleLocalFont() }
        m3BgLabel = bgLbl
        m3ShaderLabel = shLbl
        m3FontLabel = fnLbl

        visualBar.addView(bgChip, LinearLayout.LayoutParams(0, dp(32), 1f).apply { marginEnd = dp(6) })
        visualBar.addView(shChip, LinearLayout.LayoutParams(0, dp(32), 1f).apply { marginEnd = dp(6) })
        visualBar.addView(fnChip, LinearLayout.LayoutParams(0, dp(32), 1f))

        header.addView(visualBar, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) })

        // Row 3: .top-header-bottom-bar (ЯДРО + 7 gradient .theme-dot)
        header.addView(View(activity).apply { setBackgroundColor(Color.argb(42, 255, 255, 255)) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply {
                topMargin = dp(10); bottomMargin = dp(10)
            })

        val bottomBar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val coreTv = TextView(activity).apply {
            text = "💬 ЧАТ"
            setTextColor(Color.WHITE)
            textSize = 11.5f
            gravity = Gravity.CENTER
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            maxLines = 1
            setPadding(dp(14), dp(6), dp(14), dp(6))
            applyGlass(this, GlassKind.ACTIVE, 999, 1f)
            setOnClickListener { openChatOverlay() }
            attachSpringPress(this, 0.94f)
        }
        headerLiveCoreBadge = coreTv
        val chatBtnWrap = FrameLayout(activity).apply {
            addView(coreTv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(30), Gravity.START or Gravity.CENTER_VERTICAL))
        }
        bottomBar.addView(chatBtnWrap, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dp(8)
        })

        val dotsRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        LiquidGlassCatalog.THEMES.forEachIndexed { idx, th ->
            val isActive = (idx == themeIndex)
            val cell = FrameLayout(activity)
            val dotV = View(activity).apply {
                background = GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(th.dotStart, th.dotEnd)
                ).apply {
                    shape = GradientDrawable.OVAL
                    setStroke(
                        dp(if (isActive) 2 else 1),
                        if (isActive) Color.WHITE else Color.argb(165, 255, 255, 255)
                    )
                }
            }
            val dotSize = if (isActive) dp(26) else dp(23)
            cell.addView(dotV, FrameLayout.LayoutParams(dotSize, dotSize, Gravity.CENTER))
            cell.setOnClickListener { selectTheme(idx) }
            attachSpringPress(cell, 0.88f)
            dotsRow.addView(cell, LinearLayout.LayoutParams(dp(28), dp(28)).apply {
                if (idx < LiquidGlassCatalog.THEMES.lastIndex) marginEnd = dp(3)
            })
        }
        bottomBar.addView(dotsRow)

        header.addView(bottomBar, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        return header
    }

    private fun cycleHdBackground() {
        hdBgIndex = (hdBgIndex + 1) % LiquidGlassCatalog.HD_BGS.size
        val opt = LiquidGlassCatalog.HD_BGS[hdBgIndex]
        savePersistedStr("hd_bg", opt.id)
        hdBgView?.setBgAsset(opt.assetFile)
        m3BgLabel?.text = "Фон: ${opt.label}"
        showToast("HD Фон: ${opt.label}")
    }

    private fun cycleHdShader() {
        shaderIndex = (shaderIndex + 1) % LiquidGlassCatalog.SHADERS.size
        val opt = LiquidGlassCatalog.SHADERS[shaderIndex]
        savePersistedStr("hd_shader", opt.id)
        shaderFxView?.setShaderMode(opt.id)
        m3ShaderLabel?.text = "Шейдер: ${opt.label}"
        persistMasterConfigSilent()
        showToast("✦ Шейдер: ${opt.label}")
    }

    private fun cycleLocalFont() {
        fontIndex = (fontIndex + 1) % LiquidGlassCatalog.FONTS.size
        val opt = LiquidGlassCatalog.FONTS[fontIndex]
        savePersistedStr("local_font", opt.id)
        m3FontLabel?.text = "Шрифт: ${opt.label}"
        applyFontRecursive(rootLayout, activeFont())
        showToast("Шрифт: ${opt.label}")
    }

    private fun selectTheme(idx: Int) {
        if (idx == themeIndex || idx !in LiquidGlassCatalog.THEMES.indices) return
        themeIndex = idx
        savePersistedStr("theme_idx", idx.toString())
        persistMasterConfigSilent()
        buildFullInterface()
        showToast("Тема: ${theme().name}")
    }

    private fun applyFontRecursive(v: View, tf: Typeface) {
        if (v is TextView && v.tag != "mono_keep") {
            val style = v.typeface?.style ?: Typeface.NORMAL
            v.typeface = Typeface.create(tf, style)
        }
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) applyFontRecursive(v.getChildAt(i), tf)
        }
    }

    // =========================================================================
    // EXACT #bottomNavBar + DRAGGABLE #navLiquidLens SYNCED 1:1 WITH 5 PAGES
    // =========================================================================
    private fun buildFloatingBottomNavBar(): FrameLayout {
        val bar = FrameLayout(activity).apply {
            setPadding(dp(5), dp(5), dp(5), dp(5))
            applyGlass(this, GlassKind.NAV_BAR, 999, 1f)
            elevation = dpf(16f)
        }

        val lens = View(activity).apply {
            applyGlass(this, GlassKind.NAV_LENS, 999, 1.1f)
        }
        navLiquidLens = lens
        bar.addView(lens, FrameLayout.LayoutParams(
            dp(60), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.START or Gravity.CENTER_VERTICAL
        ))

        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        navIcons.clear()
        navLabels.clear()

        val titles = listOf(StrVault.d(26051, byteArrayOf(78,-21,57,76,102,49,60,69,19,4,-58,22,78,-61)), StrVault.d(26088, byteArrayOf(-21,66,17,116,103,-77,125,50,93,11,-59,23,-20,-31,120,61)), StrVault.d(26125, byteArrayOf(-21,-16,63,116,-4,20,54,28,87,-62,103,-111)), StrVault.d(26162, byteArrayOf(-40,-13,34,-48,116,75,91,-104,106,125,54,31,31,-72,-55,-85)), StrVault.d(26199, byteArrayOf(-110,-97,16,89,7,67,63,-102,-51,6,-88,-98,-28,58)))
        titles.forEachIndexed { idx, title ->
            val item = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                isClickable = false
                isFocusable = false
            }
            val icon = VectorNavIconView(activity, idx)
            val lbl = TextView(activity).apply {
                text = title
                textSize = 10.5f
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(Color.argb(210, 255, 255, 255))
            }
            item.addView(icon, LinearLayout.LayoutParams(dp(20), dp(20)).apply { bottomMargin = dp(2) })
            item.addView(lbl)
            navIcons.add(icon)
            navLabels.add(lbl)
            row.addView(item, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        }

        bar.addView(row, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))

        bar.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            syncLensGeometry(currentFloatTab)
        }

        val dragSlopPx = dpf(6f)
        var pointerDown = false
        var isDragging = false
        var startX = 0f

        fun floatIdxFromTouchX(localX: Float): Float {
            val innerW = (bar.width - bar.paddingLeft - bar.paddingRight).coerceAtLeast(1)
            val itemW = innerW / 5f
            val rel = localX - bar.paddingLeft - (itemW * 0.5f)
            return (rel / itemW).coerceIn(0f, 4f)
        }

        bar.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                    pointerDown = true
                    isDragging = false
                    startX = ev.x
                    navSyncSpring?.cancel()
                    preparePagesForTransition()
                    morphLensScale(1.04f, 0.96f)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!pointerDown) return@setOnTouchListener false
                    if (!isDragging && abs(ev.x - startX) > dragSlopPx) {
                        isDragging = true
                        morphLensScale(1.06f, 0.94f)
                    }
                    if (isDragging) {
                        val fIdx = floatIdxFromTouchX(ev.x)
                        applySynchronizedPosition(fIdx, isDragging = true)
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (!pointerDown) return@setOnTouchListener false
                    pointerDown = false
                    v.parent?.requestDisallowInterceptTouchEvent(false)
                    val targetIdx = if (isDragging) {
                        currentFloatTab.roundToInt().coerceIn(0, 4)
                    } else {
                        floatIdxFromTouchX(ev.x).roundToInt().coerceIn(0, 4)
                    }
                    isDragging = false
                    morphLensScale(1f, 1f)
                    snapToTab(targetIdx, animate = true)
                    true
                }
                else -> false
            }
        }
        return bar
    }

    private fun preparePagesForTransition() {
        val vp = tabViewport ?: return
        if (vp.height > 0) vp.minimumHeight = vp.height
        val vpW = vp.width.takeIf { it > 0 } ?: viewportWidthPx
        val stride = (vpW + tabGapPx).toFloat()
        tabPages.forEachIndexed { idx, page ->
            if (page.visibility != View.VISIBLE) page.visibility = View.VISIBLE
            if (vpW > 0) page.translationX = (idx - currentFloatTab) * stride
        }
    }

    private fun finalizePagesAfterTransition(activeIdx: Int) {
        tabViewport?.minimumHeight = 0
        tabPages.forEachIndexed { idx, page ->
            if (idx == activeIdx) {
                page.visibility = View.VISIBLE
                page.translationX = 0f
            } else {
                page.visibility = View.GONE
            }
        }
    }

    private fun morphLensScale(sx: Float, sy: Float) {
        val lens = navLiquidLens ?: return
        lensScaleXSpring?.cancel()
        lensScaleYSpring?.cancel()
        lensScaleXSpring = SpringAnimation(lens, DynamicAnimation.SCALE_X, sx).apply {
            spring.stiffness = SpringForce.STIFFNESS_MEDIUM
            spring.dampingRatio = SpringForce.DAMPING_RATIO_LOW_BOUNCY
            start()
        }
        lensScaleYSpring = SpringAnimation(lens, DynamicAnimation.SCALE_Y, sy).apply {
            spring.stiffness = SpringForce.STIFFNESS_MEDIUM
            spring.dampingRatio = SpringForce.DAMPING_RATIO_LOW_BOUNCY
            start()
        }
    }

    private fun syncLensGeometry(floatIdx: Float) {
        val bar = bottomNavBar ?: return
        val lens = navLiquidLens ?: return
        val innerW = (bar.width - bar.paddingLeft - bar.paddingRight)
        if (innerW <= 0) return
        val itemW = innerW / 5f
        val targetW = itemW.roundToInt()
        if (lens.layoutParams.width != targetW) {
            lens.layoutParams.width = targetW
            lens.requestLayout()
        }
        lens.translationX = floatIdx * itemW
    }

    private fun layoutPagesAtPosition(floatIdx: Float, isDragging: Boolean) {
        val vpW = (tabViewport?.width ?: viewportWidthPx)
        if (vpW <= 0) return
        if (!isDragging) {
            finalizePagesAfterTransition(floatIdx.roundToInt().coerceIn(0, 4))
            return
        }
        val stride = (vpW + tabGapPx).toFloat()
        tabPages.forEachIndexed { idx, page ->
            page.translationX = (idx - floatIdx) * stride
        }
    }

    private fun applySynchronizedPosition(floatIdx: Float, isDragging: Boolean) {
        currentFloatTab = floatIdx.coerceIn(0f, 4f)
        syncLensGeometry(currentFloatTab)
        layoutPagesAtPosition(currentFloatTab, isDragging = isDragging)
        updateNavVisualState(currentFloatTab, isDragging = isDragging)
    }

    private fun snapToTab(targetIdx: Int, animate: Boolean) {
        val prevTab = currentTab
        val idx = targetIdx.coerceIn(0, 4)
        currentTab = idx
        val tabNames = listOf("tabSens", "tabScreen", "tabBoost", "tabGyro", "tabProfile")
        prefs.edit().putInt("last_tab", idx).apply()
        savePersistedStr("last_active_tab", tabNames[idx])

        navSyncSpring?.cancel()
        if (animate && abs(currentFloatTab - idx) > 0.005f) {
            preparePagesForTransition()
            val holder = FloatValueHolder(currentFloatTab * 1000f)
            navSyncSpring = SpringAnimation(holder).apply {
                spring = SpringForce(idx * 1000f).apply {
                    stiffness = 380f
                    dampingRatio = SpringForce.DAMPING_RATIO_NO_BOUNCY
                }
                addUpdateListener { _, value, _ ->
                    applySynchronizedPosition(value / 1000f, isDragging = true)
                }
                addEndListener { _, canceled, _, _ ->
                    if (!canceled) {
                        applySynchronizedPosition(idx.toFloat(), isDragging = false)
                        if (prevTab != idx) mainScrollView?.smoothScrollTo(0, 0)
                    }
                }
                start()
            }
        } else {
            applySynchronizedPosition(idx.toFloat(), isDragging = false)
            if (prevTab != idx) mainScrollView?.scrollTo(0, 0)
        }
    }

    private fun updateNavVisualState(floatIdx: Float, isDragging: Boolean) {
        val th = theme()
        val nearest = floatIdx.roundToInt().coerceIn(0, 4)
        for (i in 0 until navIcons.size) {
            val dist = abs(i - floatIdx).coerceAtMost(1.5f)
            val closeness = (1f - dist).coerceIn(0f, 1f)
            val active = (i == nearest)
            val col = if (active) th.accentBright else Color.argb((180 + closeness * 55).toInt(), 255, 255, 255)
            navIcons[i].iconColor = col
            navLabels[i].setTextColor(col)
            val sc = 1f + closeness * (if (isDragging) 0.14f else 0.12f)
            navIcons[i].scaleX = sc
            navIcons[i].scaleY = sc
        }
    }

    // =========================================================================
    // REUSABLE UI PRIMITIVES (Exact CSS geometry from index.html)
    // =========================================================================
    private fun createSpringAccordion(
        prefKey: String,
        iconGlyph: String,
        title: String,
        subtitle: String,
        badgeText: String?,
        defaultOpen: Boolean,
        onBadgeCreated: ((TextView) -> Unit)? = null,
        onExpandControllerReady: ((() -> Unit) -> Unit)? = null,
        buildBody: (LinearLayout) -> Unit
    ): LinearLayout {
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            applyGlass(this, GlassKind.SURFACE, 28, 1f)
            clipChildren = true
            clipToPadding = true
        }

        var isOpen = readPersistedBool("acc_$prefKey", defaultOpen)

        val header = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(15), dp(16), dp(15))
        }
        attachSpringPress(header, 0.98f)

        val iconView = TextView(activity).apply {
            text = iconGlyph
            gravity = Gravity.CENTER
            textSize = 16.5f
            setTextColor(Color.WHITE)
            applyGlass(this, GlassKind.SPHERE, 999, 1f)
        }
        header.addView(iconView, LinearLayout.LayoutParams(dp(42), dp(42)).apply { marginEnd = dp(12) })

        val textCol = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        textCol.addView(TextView(activity).apply {
            text = title
            setTextColor(Color.WHITE)
            textSize = 15f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        })

        if (!badgeText.isNullOrEmpty()) {
            val badge = TextView(activity).apply {
                text = badgeText
                setTextColor(Color.WHITE)
                textSize = 10.5f
                tag = "mono_keep"
                typeface = Typeface.create(monoFont(), Typeface.BOLD)
                setPadding(dp(10), dp(3), dp(10), dp(3))
                applyGlass(this, GlassKind.CHIP, 999, 1f)
            }
            onBadgeCreated?.invoke(badge)
            textCol.addView(badge, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(5) })
        }

        textCol.addView(TextView(activity).apply {
            text = subtitle
            setTextColor(Color.argb(199, 232, 242, 255))
            textSize = 12f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(3) })

        header.addView(textCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val chevron = TextView(activity).apply {
            text = "⌄"
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            textSize = 14f
            applyGlass(this, if (isOpen) GlassKind.SPHERE else GlassKind.BTN_DARK, 999, 1f)
            rotation = if (isOpen) 180f else 0f
        }
        header.addView(chevron, LinearLayout.LayoutParams(dp(30), dp(30)).apply { marginStart = dp(10) })

        val bodyWrap = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(16))
            visibility = if (isOpen) View.VISIBLE else View.GONE
            pivotY = 0f
        }
        bodyWrap.addView(View(activity).apply { setBackgroundColor(Color.argb(42, 255, 255, 255)) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply { bottomMargin = dp(10) })
        buildBody(bodyWrap)

        header.setOnClickListener {
            isOpen = !isOpen
            savePersistedBool("acc_$prefKey", isOpen)
            applyGlass(chevron, if (isOpen) GlassKind.SPHERE else GlassKind.BTN_DARK, 999, 1f)
            animateAccordionSpring(bodyWrap, chevron, isOpen)
        }
        onExpandControllerReady?.invoke {
            if (!isOpen) {
                isOpen = true
                savePersistedBool("acc_$prefKey", true)
                applyGlass(chevron, GlassKind.SPHERE, 999, 1f)
                animateAccordionSpring(bodyWrap, chevron, true)
            }
        }

        card.addView(header)
        card.addView(bodyWrap)
        return card
    }

    private fun animateAccordionSpring(body: LinearLayout, chevron: View, expand: Boolean) {
        activeAccordionAnimators.remove(body)?.cancel()
        body.animate().cancel()
        chevron.animate().cancel()

        chevron.animate()
            .rotation(if (expand) 180f else 0f)
            .setDuration(240L)
            .setInterpolator(OvershootInterpolator(1.25f))
            .start()

        if (expand) {
            val startH = if (body.visibility == View.VISIBLE && body.height > 1) body.height else 1
            body.visibility = View.VISIBLE
            body.alpha = 0f
            body.translationY = -dpf(14f)
            body.scaleY = 0.94f

            val parentW = (body.parent as? View)?.width?.takeIf { it > 0 }
                ?: activity.resources.displayMetrics.widthPixels
            body.measure(
                View.MeasureSpec.makeMeasureSpec(parentW, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            )
            val targetH = body.measuredHeight.coerceAtLeast(dp(44))
            body.layoutParams.height = startH
            body.requestLayout()

            var wasCanceled = false
            val anim = ValueAnimator.ofInt(startH, targetH).apply {
                duration = 280L
                interpolator = DecelerateInterpolator(2.3f)
                addUpdateListener { a ->
                    body.layoutParams.height = a.animatedValue as Int
                    body.requestLayout()
                }
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationCancel(animation: Animator) { wasCanceled = true }
                    override fun onAnimationEnd(animation: Animator) {
                        activeAccordionAnimators.remove(body)
                        if (!wasCanceled) {
                            body.layoutParams.height = ViewGroup.LayoutParams.WRAP_CONTENT
                            body.requestLayout()
                        }
                    }
                })
                start()
            }
            activeAccordionAnimators[body] = anim

            body.animate().alpha(1f).setDuration(190L).start()
            SpringAnimation(body, DynamicAnimation.TRANSLATION_Y, 0f).apply {
                spring.stiffness = SpringForce.STIFFNESS_MEDIUM
                spring.dampingRatio = SpringForce.DAMPING_RATIO_LOW_BOUNCY
                start()
            }
            SpringAnimation(body, DynamicAnimation.SCALE_Y, 1f).apply {
                spring.stiffness = SpringForce.STIFFNESS_MEDIUM
                spring.dampingRatio = SpringForce.DAMPING_RATIO_LOW_BOUNCY
                start()
            }
        } else {
            val startH = body.height.coerceAtLeast(1)
            body.animate().alpha(0f).translationY(-dpf(10f)).scaleY(0.95f).setDuration(175L).start()
            var wasCanceled = false
            val anim = ValueAnimator.ofInt(startH, 0).apply {
                duration = 210L
                interpolator = DecelerateInterpolator(2.0f)
                addUpdateListener { a ->
                    body.layoutParams.height = a.animatedValue as Int
                    body.requestLayout()
                }
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationCancel(animation: Animator) { wasCanceled = true }
                    override fun onAnimationEnd(animation: Animator) {
                        activeAccordionAnimators.remove(body)
                        if (!wasCanceled) {
                            body.visibility = View.GONE
                            body.layoutParams.height = ViewGroup.LayoutParams.WRAP_CONTENT
                            body.alpha = 1f
                            body.translationY = 0f
                            body.scaleY = 1f
                        }
                    }
                })
                start()
            }
            activeAccordionAnimators[body] = anim
        }
    }

    private fun createPrimaryButton(text: String, onClick: () -> Unit): TextView {
        return TextView(activity).apply {
            this.text = text
            setTextColor(Color.WHITE)
            textSize = 13.5f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            gravity = Gravity.CENTER
            minimumHeight = dp(48)
            setPadding(dp(18), dp(13), dp(18), dp(13))
            applyGlass(this, GlassKind.ACTIVE, 999, 1f)
            setOnClickListener { onClick() }
            attachSpringPress(this, 0.96f)
        }
    }

    private fun createSecondaryButton(text: String, onClick: () -> Unit): TextView {
        return TextView(activity).apply {
            this.text = text
            setTextColor(Color.WHITE)
            textSize = 12.5f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            gravity = Gravity.CENTER
            minimumHeight = dp(46)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            applyGlass(this, GlassKind.BTN_DARK, 999, 1f)
            setOnClickListener { onClick() }
            attachSpringPress(this, 0.96f)
        }
    }

    private fun createDangerButton(text: String, onClick: () -> Unit): TextView {
        return TextView(activity).apply {
            this.text = text
            setTextColor(Color.WHITE)
            textSize = 12.5f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            gravity = Gravity.CENTER
            minimumHeight = dp(46)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            applyGlass(this, GlassKind.DANGER, 999, 1f)
            setOnClickListener { onClick() }
            attachSpringPress(this, 0.96f)
        }
    }

    private fun createCircleIconBtn(glyph: String, @Suppress("UNUSED_PARAMETER") sizeDp: Int = 40, onClick: () -> Unit): TextView {
        return TextView(activity).apply {
            text = glyph
            setTextColor(Color.WHITE)
            textSize = 14f
            gravity = Gravity.CENTER
            applyGlass(this, GlassKind.SPHERE, 999, 1f)
            setOnClickListener { onClick() }
            attachSpringPress(this, 0.92f)
        }
    }

    private fun createSectionEyebrow(text: String): TextView {
        return TextView(activity).apply {
            this.text = text
            setTextColor(theme().accentBright)
            textSize = 11f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            letterSpacing = 0.05f
            setPadding(0, dp(12), 0, dp(4))
        }
    }

    private fun createGlassEditText(hintTxt: String): EditText {
        return EditText(activity).apply {
            hint = hintTxt
            setHintTextColor(Color.argb(135, 205, 222, 250))
            setTextColor(Color.WHITE)
            textSize = 13.5f
            typeface = Typeface.create(activeFont(), Typeface.NORMAL)
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setPadding(dp(14), dp(11), dp(14), dp(11))
            applyGlass(this, GlassKind.CARD, 18, 1f)
        }
    }

    private fun createGlassSwitchPill(
        initialState: Boolean,
        widthDp: Int = 48,
        heightDp: Int = 28
    ): Pair<FrameLayout, (Boolean, Boolean) -> Unit> {
        val track = FrameLayout(activity)
        val thumbSize = dp(heightDp - 8)
        val thumb = View(activity).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.WHITE)
            }
        }
        track.addView(thumb, FrameLayout.LayoutParams(
            thumbSize, thumbSize, Gravity.START or Gravity.CENTER_VERTICAL
        ).apply { marginStart = dp(3) })

        val travelPx = dpf((widthDp - heightDp + 2).toFloat())
        val render: (Boolean, Boolean) -> Unit = { on, animate ->
            track.background = GradientDrawable().apply {
                cornerRadius = dpf(999f)
                setColor(if (on) LiquidGlassCatalog.withAlpha(theme().accent, 0.45f) else Color.argb(132, 10, 14, 26))
                setStroke(dp(1), if (on) Color.argb(215, 255, 255, 255) else Color.argb(90, 255, 255, 255))
            }
            val tx = if (on) travelPx else 0f
            if (animate) {
                SpringAnimation(thumb, DynamicAnimation.TRANSLATION_X, tx).apply {
                    spring.stiffness = SpringForce.STIFFNESS_MEDIUM
                    spring.dampingRatio = SpringForce.DAMPING_RATIO_LOW_BOUNCY
                    start()
                }
            } else {
                thumb.translationX = tx
            }
        }
        render(initialState, false)
        return track to render
    }

    private fun createSyncedToggleRow(
        title: String,
        subtitle: String,
        prefKey: String,
        defaultVal: Boolean,
        onToggle: (Boolean) -> Unit
    ): LinearLayout {
        val currentVal = prefs.getBoolean(prefKey, defaultVal)
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            applyGlass(this, GlassKind.CARD, 22, 1f)
        }

        val col = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(activity).apply {
            text = title
            setTextColor(Color.WHITE)
            textSize = 13f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
        })
        col.addView(TextView(activity).apply {
            text = subtitle
            setTextColor(Color.argb(195, 232, 242, 255))
            textSize = 11.5f
        })
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val (track, render) = createGlassSwitchPill(currentVal, 48, 28)
        syncedSwitchRenderers.getOrPut(prefKey) { ArrayList() }.add(render)
        row.addView(track, LinearLayout.LayoutParams(dp(48), dp(28)).apply { marginStart = dp(12) })
        attachSpringPress(row, 0.98f)

        row.setOnClickListener {
            val next = !prefs.getBoolean(prefKey, defaultVal)
            prefs.edit().putBoolean(prefKey, next).apply()
            syncedSwitchRenderers[prefKey]?.forEach { r -> r(next, true) }
            onToggle(next)
        }
        return row
    }

    private fun createProSliderRow(
        id: String,
        label: String,
        minVal: Int,
        maxVal: Int,
        step: Int = 1,
        hint: String? = null,
        formatter: (Int) -> String = { it.toString() },
        onUserChange: (Int) -> Unit
    ): LinearLayout {
        val initVal = (sliderValues[id] ?: minVal).coerceIn(minVal, maxVal)
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            applyGlass(this, GlassKind.CARD, 22, 1f)
        }
        val head = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(TextView(activity).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 13f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) })

        val pill = TextView(activity).apply {
            text = formatter(initVal)
            setTextColor(Color.WHITE)
            textSize = 12f
            tag = "mono_keep"
            typeface = Typeface.create(monoFont(), Typeface.BOLD)
            gravity = Gravity.CENTER
            minWidth = dp(46)
            setPadding(dp(10), dp(2), dp(10), dp(2))
            applyGlass(this, GlassKind.SPHERE, 999, 1f)
        }
        head.addView(pill)
        box.addView(head, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(8)
        })

        val stepsCount = ((maxVal - minVal) / step.coerceAtLeast(1)).coerceAtLeast(1)
        val sb = SeekBar(activity).apply {
            max = stepsCount
            progress = ((initVal - minVal) / step.coerceAtLeast(1)).coerceIn(0, stepsCount)
            progressTintList = ColorStateList.valueOf(theme().accent)
            thumbTintList = ColorStateList.valueOf(Color.WHITE)
            progressBackgroundTintList = ColorStateList.valueOf(Color.argb(60, 255, 255, 255))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val v = (minVal + progress * step).coerceIn(minVal, maxVal)
                    sliderValues[id] = v
                    pill.text = formatter(v)
                    if (fromUser) {
                        prefs.edit().putInt(id, v).apply()
                        pill.animate().cancel()
                        pill.scaleX = 1.12f
                        pill.scaleY = 1.12f
                        pill.animate().scaleX(1f).scaleY(1f).setDuration(150L).setInterpolator(DecelerateInterpolator(2f)).start()
                        onUserChange(v)
                    }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        sliderBindings[id] = SliderBinding(id, minVal, maxVal, step, sb, pill, formatter)
        box.addView(sb, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        if (!hint.isNullOrBlank()) {
            box.addView(TextView(activity).apply {
                text = hint
                setTextColor(Color.argb(185, 232, 242, 255))
                textSize = 11f
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(6)
            })
        }
        return box
    }

    private fun setSliderValueProgrammatic(id: String, value: Int) {
        sliderValues[id] = value
        prefs.edit().putInt(id, value).apply()
        val b = sliderBindings[id] ?: return
        val clamped = value.coerceIn(b.minVal, b.maxVal)
        sliderValues[id] = clamped
        b.seekBar.progress = ((clamped - b.minVal) / b.step.coerceAtLeast(1)).coerceIn(0, b.seekBar.max)
        b.pill.text = b.formatter(clamped)
    }

    private fun addShizukuModulesBody(body: LinearLayout) {
        body.addView(createSyncedToggleRow(
            StrVault.d(26236, byteArrayOf(-89,-4,-16,-16,68,-108,16,43,127,84,-122,69,-3,4,-76,94,66,-112,123,-33,74,-127,-70,27,39,113,-67,95,-11,65,-36,77,-109,37,-66,115,114,-66,-89,32,-12,-50,8,-104,42,-26,108,42,30,35,69,124,-13,55,2,22,-36,45,38,-95,51,17,-97,-44,59,36,101,2,48,-14,-93,103)),
            StrVault.d(26273, byteArrayOf(27,77,98,-33,-74,28,-95,95,-100,-30,-68,-121,2,-51,64,-14,-68,75,-115,113,-46,-61,-26,-33,-37,-128,57,38,24,124,109,43,-96,-14,103,-2,49,-99,27,-56,-78,59,-65,88,-40,-84,-14,121,74,-20,-84,63,-87,58,-104,-20,63,-58,112,67,-67,31,-32,87,-116,33)),
            "tgRawInput", true
        ) {
            bridge.setRawInputNoSmoothing(it)
            persistMasterConfigSilent()
            showToast(if (it) StrVault.d(26310, byteArrayOf(-25,-25,-97,81,-22,-25,18,-24,48,-116,-36,-83,75,-112,73,-122,43,81,-98,40,69,112,75,38,102,86,7)) else StrVault.d(26347, byteArrayOf(-126,40,29,48,56,105,-106,118,70,-107,62,-78,11,27,-70,87,4,14,-15,118,-59,-41,-14,-22,81,66,100,47,-48)))
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

        body.addView(createSyncedToggleRow(
            StrVault.d(26384, byteArrayOf(69,53,-54,37,-5,-64,100,-62,-7,-95,-11,24,4,-11,120,-88,116,81,-116,60,7,-102,66,-82,-26,-70,90,-14,-26,106,-64,-80,47,57,70,-100,-59,-68,65,-123,-18,44,-45,94,-69,91,-18,66,94,-108,119,-20,107,-83,-105,-88,-120,106,-82)),
            StrVault.d(26421, byteArrayOf(27,-10,63,99,-101,-104,82,-74,27,92,-98,-7,21,-19,-30,-100,-16,73,64,57,-96,-127,-29,-59,-62,115,-51,-106,1,54,-41,41,-70,-20,-13,17,-84,22,-7,-75,102,13,-25,-59,60,-10,115,124,-33,-13,83,-86,-59,24,-44,37,-92,-95,1,49,-80,-77,-121,18,-48,-105,-22,5,61,-117,-116,126,-15,-5,-70,37,52,-53,44,-66,-112,-116,-48,-121,-13,75,-95,-29,-30,27,31,-67)),
            "tgVulkan", true
        ) {
            bridge.setVulkanGpuTurbo(it)
            persistMasterConfigSilent()
            showToast(if (it) StrVault.d(26458, byteArrayOf(-46,-109,-73,-60,89,118,-77,-109,122,-7,-94,-56,60,-104,-75,-33,16,-112,-17,-8,17,89,-3,96,-2,-44,-10)) else StrVault.d(26495, byteArrayOf(50,-28,101,93,-91,5,-27,-121,84,-40,12,31,-11,-116,-74,81,-96,71,102,-2,-47,-47,36,115,-60,28,37,127,59)))
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

        body.addView(createSyncedToggleRow(
            StrVault.d(26532, byteArrayOf(-3,-65,10,-12,70,2,95,36,111,-60,71,-124,30,-90,-52,64,-48,53,-99,93,-13,14,-98,-128,10,12,-38,71,52,77,-102,51,-43,-81,-20,-59,-95,41,127,44,-118,63,-93,60,-101,44,-50,-91,22,-26,-29,28,108,-120,46,-3,66,-32,78,-128,101)),
            StrVault.d(26569, byteArrayOf(-59,67,68,63,54,102,30,-40,81,21,104,-30,100,-76,-90,13,-48,-94,-16,-36,-85,-29,47,-77,-65,-80,102,78,6,51,44,114,72,41,-35,-89,-120,-105,79,-18,-37,-28,-52,95,-26,109,-33,35,-46,-40,-64,-91,-51,-14,35,25,-88,17,122,52,3,-56,12,-77,-50,-50,-45,-2,73,17,-11,79,28)),
            "tgNetPing", true
        ) {
            bridge.setNetPingStabilizer(it)
            persistMasterConfigSilent()
            showToast(if (it) StrVault.d(26606, byteArrayOf(-126,-1,-97,-106,76,-78,8,74,57,-103,21,-37,122,-105,97,12,57,-41,108,56,18,7,111,-126,-45,-9,-30)) else StrVault.d(26643, byteArrayOf(-60,101,116,-106,-85,-86,-123,17,103,-37,27,-45,-123,-31,-100,-105,-84,-115,13,34,-128,112,69,-6,42,30,11,-2,60)))
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

        body.addView(createSyncedToggleRow(
            "❄ Антинагрев PRO (как в Бигмате)",
            "Охлаждает SoC, замораживает фон, убирает радио-сканы и троттлинг — сенса и FPS не плывут в катке",
            "tgThermal", true
        ) {
            bridge.setHzThermalGuard(it)
            persistMasterConfigSilent()
            val tempC = try { bridge.getBatteryTempCelsius() } catch (_: Throwable) { 0f }
            val tempTag = if (tempC > 5f) String.format(Locale.US, " (%.1f°C)", tempC) else ""
            showToast(if (it) "❄ Антинагрев PRO ВКЛ$tempTag — фон заморожен, троттлинг снят" else "Антинагрев PRO выключен — сток восстановлен")
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

        val protStatusTxt = try {
            JSONObject(bridge.getInjectProtectionStatusJson()).optString("summary", "🛡 6/6 слоёв активны: HW-клон + Органика + 0600-файлы + FLAG_SECURE")
        } catch (_: Throwable) { "🛡 6/6 слоёв активны: HW-клон + Органика + 0600-файлы + FLAG_SECURE" }
        body.addView(createSyncedToggleRow(
            "🛡 Защита инжекта PRO (6 слоёв + Stealth)",
            protStatusTxt,
            "tgStealth", true
        ) {
            bridge.setStealthOverlayMode(it)
            persistMasterConfigSilent()
            showToast(if (it) "🛡 Защита инжекта и Stealth-оверлеи ВКЛ (FLAG_SECURE)" else "Stealth-защита оверлеев отключена")
        })
    }

    // =========================================================================
    // TAB 0: #tabSens (ГЛАВНОЕ — ALL 5 ACCORDIONS 1:1 FROM index.html!)
    // =========================================================================
    private fun buildSensTab(): LinearLayout {
        val col = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }

        // .cyber-hub-card
        val hub = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            applyGlass(this, GlassKind.SURFACE, 28, 1f)
        }

        val topBar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val textCol = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val titleRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        titleRow.addView(TextView(activity).apply {
            text = "TELEPORT ENGINE: "
            setTextColor(Color.WHITE)
            textSize = 15f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
        })
        val stWord = TextView(activity).apply {
            text = StrVault.d(26976, byteArrayOf(-41,27,-107,-52,-86,34,60,78,-84,100,105,-14,82,-66,26,89))
            setTextColor(Color.parseColor("#FF453A"))
            textSize = 15f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
        }
        heroStateWord = stWord
        titleRow.addView(stWord)
        textCol.addView(titleRow)

        val chip = TextView(activity).apply {
            text = StrVault.d(27013, byteArrayOf(115,119,-113,6,-30,-60,88,-83,80,-126,10,-31,85,60,69,59,-28,-46))
            setTextColor(Color.WHITE)
            textSize = 10.5f
            tag = "mono_keep"
            typeface = Typeface.create(monoFont(), Typeface.BOLD)
            setPadding(dp(10), dp(3), dp(10), dp(3))
            applyGlass(this, GlassKind.CHIP, 999, 1f)
        }
        liveScaleChip = chip
        textCol.addView(chip, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(6) })

        val presetTv = TextView(activity).apply {
            text = StrVault.d(27050, byteArrayOf(61,10,127,102,104,-111,11,-115,-94,-53,-58,-47,-53,68,-64,-123,-72,119,1,68,-61,-118,37,81,-2,126,-86,-97,93,107,-83,60,44,107,-42,-123,31,-45,78,-105,81,-42,109,-88,-73,-9,76,25,-3,115,-58,-86,78,-82,-24,74,127,-65,-91,-18,26,-18,-78,32,-18,115,63,-17,15,-54,-115,-85,-102,-126,4,15,22,86,-102,-36,-61,65,82,-71,-77,-34,-98,110,78))
            setTextColor(Color.argb(199, 232, 242, 255))
            textSize = 12f
        }
        heroPresetTitle = presetTv
        textCol.addView(presetTv, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(5) })

        topBar.addView(textCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dp(10)
        })

        val (masterTrack, masterRender) = createGlassSwitchPill(isMainTeleportOn, 54, 32)
        heroMasterSwitchRender = masterRender
        masterTrack.setOnClickListener { toggleMainEnginePowerBtn() }
        topBar.addView(masterTrack, LinearLayout.LayoutParams(dp(54), dp(32)))
        hub.addView(topBar, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(14) })

        val btnRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        val pBtn = createPrimaryButton(StrVault.d(27087, byteArrayOf(-108,-33,-105,-120,43,74,-118,-79,-94,77,13,-1,11,-93,4,90,-128,-86,105,51,-108,-34,-107,49,1,112,-68,-125,-89))) { toggleMainEnginePowerBtn() }
        heroPowerBtn = pBtn
        btnRow.addView(pBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply { marginEnd = dp(10) })
        btnRow.addView(createSecondaryButton(StrVault.d(27124, byteArrayOf(-103,39,-64,-79,-19,-2,39,-121,55,-75,67,-54,-46,-8,-117,73,-85,39,111,122,102,-128,117,-43,-82,74,-81,41,-44,40,1,-125,-52))) { activateMaxRazorTeleport() },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        hub.addView(btnRow)

        col.addView(hub, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) })

        // Exact .save-all-bar-btn
        col.addView(createPrimaryButton(StrVault.d(27161, byteArrayOf(-47,-36,30,87,-37,-109,-104,-114,77,48,56,-74,92,20,39,111,-101,-1,25,-41,9,92,75,38,49,27,55,97,29,-110,-68,-19,119,44,-1,-35,117,-68,-26,-7,-30,-19,-17,-2,17,-113,-28,48,-104,50,38,-107,95,-125,-26,-100,-54,56,-89,103,38,63,105))) {
            saveAllAppSettingsMaster()
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) })

        // Accordion 1: #accSensPresets (open by default)
        col.addView(createSpringAccordion(
            prefKey = "accSensPresets",
            iconGlyph = "✦",
            title = StrVault.d(27198, byteArrayOf(-20,-124,85,88,-21,113,-55,-116,72,-105,-91,-123,-57,56,22,97,-88,-62,49,118,54,-103,72,-119,14,73,90,-96,-126,-64,113,-121,60,-124,-57,-79,-7,69,11,102,-28,64,58,111,31,-46,-30,-87,-122,-41,-24,-50,52,37,4,-47,-116,26,-58,36)),
            subtitle = StrVault.d(27235, byteArrayOf(16,-15,-90,84,56,-68,-9,41,-70,-45,-73,3,105,-74,-127,-127,-96,-41,-2,-125,66,-1,91,56,-103,-72,118,33,-88,17,-108,-113,71,18,107,33,71,-121,55,69,-125,-11,23,94,-74,-106,-92,-102,-14,34,-60,80,-96,-31,89,-40,-69,107,77,-111,68,-8,-121,68,-11,52,32,-98,-53,102,-26,72,-124,-74,-120,-65,14,122,-26,-30,112,-115,108,26,43,87,19,-53,113,45,-119,-80,88,37,-114,73,9,109,-106,1,-18,-10,73,-9,-24,-63,61)),
            badgeText = "5 КОНФИГОВ",
            defaultOpen = true
        ) { body ->
            val container = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
            profileCardsContainer = container
            populateProfileCards(container, loadMergedProfiles())
            body.addView(container)
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) })

        // Accordion 2: #accSensSliders — Release v129 Full 13-Slider Precision Editor (All 13 Auto-Calibrated!)
        col.addView(createSpringAccordion(
            prefKey = "accSensSliders",
            iconGlyph = "🎛",
            title = "Настройка активного конфига",
            subtitle = "13 ползунков (оси X/Y, чанки, предикция 0–5, инерция, фаза, микро-доводка) — по кнопке",
            badgeText = shortProfileLabel(currentPresetId),
            defaultOpen = false,
            onBadgeCreated = { activeConfigEditorBadge = it },
            onExpandControllerReady = { opener -> openCustomAccordionAction = opener }
        ) { body ->
            val fmtDec2: (Int) -> String = { String.format(Locale.US, "%.2f", it / 100.0) }
            val fmtInt: (Int) -> String = { "$it" }
            val fmtPct: (Int) -> String = { "$it%" }
            val fmtMs: (Int) -> String = { "${it}ms" }
            val fmtDeg: (Int) -> String = { "${it}°" }

            val activeHeader = TextView(activity).apply {
                text = "Активный конфиг: ${shortProfileLabel(currentPresetId)} • 13 ползунков • память устройства"
                setTextColor(theme().accentBright)
                textSize = 12f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
                setPadding(dp(12), dp(9), dp(12), dp(9))
                applyGlass(this, GlassKind.ACTIVE, 16, 1f)
            }
            activeConfigEditorHeader = activeHeader
            body.addView(activeHeader, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) })

            val dirtyHint = TextView(activity).apply {
                textSize = 11.5f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
                setPadding(dp(4), dp(2), dp(4), dp(4))
            }
            configEditorDirtyHint = dirtyHint
            body.addView(dirtyHint, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) })

            body.addView(createSectionEyebrow("ОСНОВНЫЕ ПАРАМЕТРЫ И ОСИ"))

            body.addView(createProSliderRow(
                "sl_fs_gain", "Резкость общая", 50, 190, 1,
                "Общая чувствительность (в Адаптации 0.50–1.00 + инерция 1:1; в Бритве 1.00)",
                fmtDec2
            ) { markConfigEditorDirty() },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            body.addView(createProSliderRow(
                "sl_fs_gain_x", "Резкость X (горизонталь)", 80, 130, 1,
                "Отдельная скорость поворота камеры влево/вправо (1.00 — стандарт)",
                fmtDec2
            ) { markConfigEditorDirty() },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            body.addView(createProSliderRow(
                "sl_fs_gain_y", "Резкость Y (вертикаль)", 80, 130, 1,
                "Отдельная скорость наводки вверх/вниз и контроля отдачи (1.00 — стандарт)",
                fmtDec2
            ) { markConfigEditorDirty() },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            body.addView(createProSliderRow(
                "sl_fs_chunk", "Чанки", 0, 20, 1,
                "Размер окна чанка 0–20 (4–12 оптимально для 144 Гц без рывков)",
                fmtInt
            ) { markConfigEditorDirty() },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            body.addView(createProSliderRow(
                "sl_fs_predict", "Упреждение (Предикция)", 0, 5, 1,
                "Симметричная EMA-предикция вперёд в кадрах (0–5, ноль увода вверх)",
                fmtInt
            ) { markConfigEditorDirty() },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

            body.addView(createSectionEyebrow("ДИНАМИКА, ИНЕРЦИЯ И РЫВОК"))

            body.addView(createProSliderRow(
                "sl_fs_inertia", "Инерция 1:1", 0, 60, 1,
                "Компенсирует пониженную резкость (0.50–0.95) до ощущения 1 к 1 без дрожи",
                fmtPct
            ) { markConfigEditorDirty() },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            body.addView(createProSliderRow(
                "sl_fs_phase_lead", "Стартовый рывок (Фаза)", 0, 150, 1,
                "Импульс срыва прицела в начале флика (0.00 — выключен, 1.15 — чёткий старт)",
                fmtDec2
            ) { markConfigEditorDirty() },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            body.addView(createProSliderRow(
                "sl_fs_micro_boost", "Микро-доводка в голову", 0, 45, 1,
                "Лёгкое усиление точных коротких движений при доводке на цель",
                fmtDec2
            ) { markConfigEditorDirty() },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            body.addView(createProSliderRow(
                "sl_fs_settle_ms", "Мягкий стоп после флика", 0, 30, 1,
                "Время гашения микро-отскока пальца при резкой остановке (10–14ms)",
                fmtMs
            ) { markConfigEditorDirty() },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

            body.addView(createProSliderRow(
                "sl_fs_touch_filter", "Фильтрация касаний", 0, 90, 1,
                "Подавляет мелкую дрожь касания; низкие значения сохраняют более сырой и быстрый отклик. Настройка хранится отдельно в каждом конфиге.",
                fmtPct
            ) { markConfigEditorDirty() },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

            body.addView(createSectionEyebrow("ТОЧНОСТЬ И СТАБИЛИЗАЦИЯ"))

            body.addView(createProSliderRow(
                "sl_fs_dz", "Мёртвая зона (DZ)", 0, 200, 5,
                "Отсекает микро-шум экрана ниже порога в пикселях (0.00 — чистый отклик)",
                fmtDec2
            ) { markConfigEditorDirty() },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            body.addView(createProSliderRow(
                "sl_fs_nz", "Отсечка шума старта (NZ)", 0, 5, 1,
                "Фильтр касания только на старте (0 — максимум 144–240 Гц плавности)",
                fmtInt
            ) { markConfigEditorDirty() },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            body.addView(createProSliderRow(
                "sl_fs_snap", "Прилипание к осям", 0, 15, 1,
                "Мягкое удержание горизонтали на уровне головы (0° — выключено)",
                fmtDeg
            ) { markConfigEditorDirty() },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            body.addView(createProSliderRow(
                "sl_fs_straighten", "Выпрямление траектории", 0, 55, 1,
                "Сглаживает виляние руки вдоль линии флика без потери дистанции",
                fmtDec2
            ) { markConfigEditorDirty() },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

            body.addView(createSyncedToggleRow(
                "Фиксация стартовой точки",
                "Закрепляет точку первого касания на старте свайпа без микро-сдвига",
                "tgFsAnchor", prefs.getBoolean("tgFsAnchor", true)
            ) { markConfigEditorDirty() },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            body.addView(createSyncedToggleRow(
                "Анти-тремор и анти-отдача",
                "Гасит дрожь пальца, усиливает микро-доводку и удержание спрея",
                "tgFsAntiTremorRecoil", prefs.getBoolean("tgFsAntiTremorRecoil", true)
            ) { markConfigEditorDirty() },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12) })

            val applyCfgBtn = createPrimaryButton("✓ Применить настройки конфига") {
                applyCurrentEditorConfigNow()
            }
            configEditorApplyBtn = applyCfgBtn
            body.addView(applyCfgBtn, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) })
            refreshConfigEditorApplyVisuals()

            body.addView(createSecondaryButton(StrVault.d(45397, byteArrayOf(-84,-5,74,33,11,34,-1,51,85,52,-110,-56,124,-109,96,-48,-101,14,-76,80,-18,58,25,79,73,-77,-122,-81,-111,-58,114,26,-72,5,34,-127,122,86,54,7,-16,-41,37,-117,-120,24,113,76,-99,-78,-74,-74,-32,118,-87,-114,-65,41,-104,23,-87,-48,-51,-78,51,53,-103,76,20,-128,9,80,57,78,120,113))) {
                resetActiveProfileToDefaults()
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            val toolsRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            toolsRow.addView(createSecondaryButton(StrVault.d(28789, byteArrayOf(-63,22,-85,2,25,23,66,-9,-116,75,-65,-55,-90,-15,17,-123,-66,82,-61,-15,20,60,-18,42,117,78,-92,4,-72,121,-57,10,10,21,-12,60,84))) { openScreenCalibOverlay() },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply { marginEnd = dp(8) })
            toolsRow.addView(createSecondaryButton(StrVault.d(28826, byteArrayOf(-107,-17,110,-37,-56,77,-90,-44,109,26,-37,-55,-65,-72,6,10,-60,61,-128,-57,116,-124,34,-105,-34))) { openTouchTestOverlay() },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
            body.addView(toolsRow)
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) })

        // Accordion 3: #accSensShelf (Другие конфиги и Полка сборок)
        col.addView(createSpringAccordion(
            prefKey = "accSensShelf",
            iconGlyph = "🔖",
            title = StrVault.d(28863, byteArrayOf(-44,83,-85,-62,119,26,112,56,-106,-126,2,12,111,-53,66,-45,9,-122,85,-112,40,-125,123,24,-90,-104,-76,-94,-60,-52,-109,42,-75,-122,-35,63,3,90,52,-127,47,74,125,92,-41,-93,-93,90,122,-97,-1,34,-45,-92)),
            subtitle = StrVault.d(28900, byteArrayOf(119,38,-2,115,125,63,111,-47,-60,-43,59,75,109,-110,20,-52,-1,10,44,104,83,-106,-47,-3,8,-26,-3,53,-71,68,-15,36,119,33,-120,48,-31,-55,63,-86,82,41,-46,-36,75,52,-101,108,61,16,-38,37,104,59,-66,-19,-105,5,57,51,-118,49,-82,-8,-101,-74,65,101,-92,78,-69,16,-66,-127,87,-68,70,-20,87,20,103,22,-98,-77,-14,4,-110,55,-56,-101,-25,-54,-118)),
            badgeText = null,
            defaultOpen = false
        ) { body ->
            // .saved-variant-row
            val savedRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(12), dp(14), dp(12))
                applyGlass(this, GlassKind.CARD, 22, 1f)
            }
            val slotIc = TextView(activity).apply {
                text = "💾"
                gravity = Gravity.CENTER
                textSize = 13f
                applyGlass(this, GlassKind.SPHERE, 999, 1f)
            }
            savedRow.addView(slotIc, LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(11) })
            val slotTxt = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
            slotTxt.addView(TextView(activity).apply {
                text = StrVault.d(28937, byteArrayOf(91,117,56,107,-105,51,62,24,-46,-7,-98,-124,-109,-104,-114,91,-13,102,59,-14,36,81,49,25,27,1,9,-68,-22,47,-12,62,14,57,-127,70,-85,94,-49,44,-15,83))
                setTextColor(Color.WHITE)
                textSize = 13f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
            })
            slotTxt.addView(TextView(activity).apply {
                text = StrVault.d(28974, byteArrayOf(125,83,11,23,-54,107,61,-18,-113,116,52,29,112,120,-113,-11,96,100,-37,27,-13,52,80,17,-28,-3,-126,35,127,46,-20,83,-63))
                setTextColor(Color.argb(190, 232, 242, 255))
                textSize = 11f
            })
            savedRow.addView(slotTxt, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            savedRow.addView(createCircleIconBtn("▼") { loadSavedMasterConfig(silent = false) },
                LinearLayout.LayoutParams(dp(40), dp(40)).apply { marginEnd = dp(8) })
            savedRow.addView(createCircleIconBtn("💾") { saveAllAppSettingsMaster() },
                LinearLayout.LayoutParams(dp(40), dp(40)))
            body.addView(savedRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            // .code-input-bar
            val codeBar = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(6), dp(8), dp(6))
                applyGlass(this, GlassKind.CARD, 999, 1f)
            }
            codeBar.addView(TextView(activity).apply {
                text = StrVault.d(29011, byteArrayOf(82,58,-12,-51,-7,-19))
                setTextColor(theme().accentBright)
                textSize = 12f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(10) })

            val codeInp = EditText(activity).apply {
                hint = "TP-7744"
                setHintTextColor(Color.argb(130, 205, 222, 250))
                setTextColor(Color.WHITE)
                textSize = 14f
                background = null
                isSingleLine = true
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            }
            cloudCodeInput = codeInp
            codeBar.addView(codeInp, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            codeBar.addView(createCircleIconBtn("📥") { downloadCloudPresetNow() }, LinearLayout.LayoutParams(dp(40), dp(40)))
            body.addView(codeBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

            // Save local + Create cloud code
            val cloudBtns = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            cloudBtns.addView(createSecondaryButton(StrVault.d(29048, byteArrayOf(127,106,-21,-56,-34,47,112,123,-65,-128,80,-127,-78,-98,77,95,17,-7,51,-8,29,-107,-49,107,-94,72,-89,-80,-34,118,-81,-1,52,-38,100))) { saveAllAppSettingsMaster() },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply { marginEnd = dp(8) })
            cloudBtns.addView(createPrimaryButton(StrVault.d(29085, byteArrayOf(-37,32,24,52,12,69,79,-80,89,-103,-66,120,-64,14,18,105,40,-65,-26,15,78,95,98,-6,32,89,-57,-47,-30,-31,-76,30,24,83,23,112,-95,-47))) { uploadCloudPresetNow() },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
            body.addView(cloudBtns, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

            // 2x2 .shelf-cards-grid
            shelfCardViews.clear()
            val shelfItems = listOf(
                Triple("hyper_direct", "МАКСИМАЛЬНО РЕЗКАЯ", "Чистый 1.00 • Чанки 10 • Упрежд. 3"),
                Triple("budget_zero_lag", "ДЛЯ БЮДЖЕТОК", "Ноль задержки • 60-90 Гц • Упрежд. 3"),
                Triple("ios_smooth", "iOS ПЛАВНЫЙ", "Шёлковое ведение без рывков как на iPhone"),
                Triple("rog_phone", "ROG PHONE", "Чёткий игровой отклик чуть ниже Бритвы")
            )
            for (r in 0 until 2) {
                val gRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
                for (c in 0 until 2) {
                    val (pid, title, sub) = shelfItems[r * 2 + c]
                    val scard = LinearLayout(activity).apply {
                        orientation = LinearLayout.VERTICAL
                        minimumHeight = dp(88)
                        setPadding(dp(13), dp(13), dp(13), dp(13))
                        applyGlass(this, if (currentPresetId == pid) GlassKind.ACTIVE else GlassKind.CARD, 22, 1f)
                        setOnClickListener { selectTeleportPreset(pid, silent = false) }
                    }
                    scard.addView(TextView(activity).apply {
                        text = title
                        setTextColor(Color.WHITE)
                        textSize = 12f
                        typeface = Typeface.create(activeFont(), Typeface.BOLD)
                    })
                    scard.addView(TextView(activity).apply {
                        text = sub
                        setTextColor(Color.argb(190, 232, 242, 255))
                        textSize = 11f
                    }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = dp(3) })
                    scard.addView(TextView(activity).apply {
                        text = StrVault.d(29381, byteArrayOf(-127,-16,-77,111,-56,-84,21,-80,8,-24,-50,79,94,98,-30,-42,58,61,110,19,32,6,84,34,-102,37,107,-21,110,109,3,47,-116))
                        setTextColor(theme().accentBright)
                        textSize = 11f
                        typeface = Typeface.create(activeFont(), Typeface.BOLD)
                    }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
                    attachSpringPress(scard, 0.96f)
                    shelfCardViews["${pid}_$r$c"] = scard
                    gRow.addView(scard, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                        if (c == 0) marginEnd = dp(9)
                    })
                }
                body.addView(gRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    if (r == 0) bottomMargin = dp(9)
                })
            }
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) })

        // Accordion 5: #accCrosshair (EXACT 1:1 preview stage + day/night + zoom + 9 colors + 4 shapes + 2 subtoggles + 5 sliders)
        col.addView(createSpringAccordion(
            prefKey = "accCrosshair",
            iconGlyph = "⌖",
            title = StrVault.d(29492, byteArrayOf(57,-24,-84,71,-110,96,90,113,49,-56,74,82,-50,94,-69,-47,21,64,41,76,82,-120,-8,-95,109,-10,-68,113,-107,109,-36)),
            subtitle = StrVault.d(29529, byteArrayOf(1,116,-18,-99,-72,-98,9,15,18,31,-3,97,21,-31,-79,-32,45,114,-72,14,-91,-37,-81,48,12,102,81,35,126,-94,-44,-82,-4,-20,-97,19,-110,-36,-22,-92,-92,92,10,16,75,-3,-119,-25,-70,66,83,-81,-61,20,-6,-60,119,64,-86,-89,-94,14,39,85,-38,90,15,121,47,28,-13,35,-44,85,101,42,29,100,69,-107,-54,54,9,12,34,-97,-4,-72,34,57,126,29)),
            badgeText = if (chEnabled) StrVault.d(29566, byteArrayOf(-61,-15,-43,-57,-98,-10)) else StrVault.d(29603, byteArrayOf(28,111,-90,59,-34,57,123,-50)),
            defaultOpen = false,
            onBadgeCreated = { crosshairStateChip = it }
        ) { body ->
            body.addView(createSyncedToggleRow(
                StrVault.d(29640, byteArrayOf(112,-41,83,-116,25,42,11,-27,-37,117,65,-3,106,-108,32,32,13,54,119,48,-37,-53,-64,-22,91,97,-47,-105,59,111,-66,50,-26,-83,-15,-120,-73,-41,-66,1,20,61,-62,-57,-16,-5,-38,16,-76,-31,48,-102,19,43,47)),
                StrVault.d(29677, byteArrayOf(-95,-122,67,4,-59,75,-1,36,108,-32,47,89,-111,-81,55,-30,81,48,125,53,50,112,-4,-5,69,-44,63,-106,36,-103,-31,-92,23,94,-24,31,-102,15,90,-32,-48,46,10,-36,-24,-123,-59,10,105,-15,7,24,-48,-83,-125,86,-109,51,-65)),
                "ch_enabled", chEnabled
            ) { on ->
                chEnabled = on
                crosshairStateChip?.text = if (on) StrVault.d(29714, byteArrayOf(113,-11,-6,-90,-81,55)) else StrVault.d(29751, byteArrayOf(8,-1,-110,114,55,-111,-47,51))
                syncCrosshairConfig(silent = false)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

            // .preview-stage-box
            val stage = FrameLayout(activity).apply {
                applyGlass(this, GlassKind.PREVIEW_BOX, 22, 1f)
                if (previewDayMode) setBackgroundColor(Color.argb(115, 220, 235, 255))
            }
            chPreviewStageBox = stage

            val canvas = CrosshairPreviewCanvas(activity)
            chPreviewCanvas = canvas
            stage.addView(canvas, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            ))

            val modeLbl = TextView(activity).apply {
                text = crosshairTypeLabel(chType)
                setTextColor(Color.WHITE)
                textSize = 10.5f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
                setPadding(dp(10), dp(3), dp(10), dp(3))
                applyGlass(this, GlassKind.CHIP, 999, 1f)
            }
            chModeRightLabel = modeLbl
            stage.addView(modeLbl, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START
            ).apply { marginStart = dp(10); topMargin = dp(9) })

            val moonBtn = createCircleIconBtn("🌙", 32) {
                previewDayMode = !previewDayMode
                prefs.edit().putBoolean("ch_day_mode", previewDayMode).apply()
                if (previewDayMode) {
                    stage.background = GradientDrawable().apply {
                        cornerRadius = dpf(22f)
                        setColor(Color.argb(115, 220, 235, 255))
                        setStroke(dp(1), Color.argb(95, 255, 255, 255))
                    }
                } else {
                    applyGlass(stage, GlassKind.PREVIEW_BOX, 22, 1f)
                }
                chPreviewCanvas?.invalidate()
            }
            stage.addView(moonBtn, FrameLayout.LayoutParams(dp(32), dp(32), Gravity.TOP or Gravity.END).apply {
                marginEnd = dp(10); topMargin = dp(9)
            })

            // Bottom-left color dot + size readout
            val blRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val cDot = View(activity).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(try { Color.parseColor(chColorHex) } catch (_: Throwable) { Color.GREEN })
                }
            }
            chColorLiveDot = cDot
            val szReadout = TextView(activity).apply {
                text = "+ ${sliderValues["sl_ch_len"] ?: 8} × ${sliderValues["sl_ch_thick"] ?: 3} px"
                setTextColor(Color.argb(200, 232, 242, 255))
                textSize = 11f
                tag = "mono_keep"
                typeface = monoFont()
            }
            chSizeReadout = szReadout
            blRow.addView(cDot, LinearLayout.LayoutParams(dp(9), dp(9)).apply { marginEnd = dp(6) })
            blRow.addView(szReadout)
            stage.addView(blRow, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.START
            ).apply { marginStart = dp(12); bottomMargin = dp(9) })

            // Bottom-right ×1 / ×4 / ×8 zoom chips
            val zoomRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            listOf("×1" to 1f, "×4" to 2f, "×8" to 3.5f).forEachIndexed { idx, (lbl, z) ->
                val zb = TextView(activity).apply {
                    text = lbl
                    setTextColor(Color.WHITE)
                    textSize = 10.5f
                    typeface = Typeface.create(activeFont(), Typeface.BOLD)
                    setPadding(dp(8), dp(4), dp(8), dp(4))
                    applyGlass(this, GlassKind.CHIP, 999, 1f)
                    setOnClickListener {
                        previewZoomFactor = z
                        prefs.edit().putFloat("ch_zoom", z).apply()
                        chPreviewCanvas?.invalidate()
                    }
                }
                attachSpringPress(zb, 0.92f)
                zoomRow.addView(zb, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { if (idx < 2) marginEnd = dp(5) })
            }
            stage.addView(zoomRow, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.END
            ).apply { marginEnd = dp(10); bottomMargin = dp(8) })

            body.addView(stage, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(148)).apply { bottomMargin = dp(10) })

            // .ch-color-palette-bar (8 exact swatches + 🌈 custom picker)
            val palBar = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(12), dp(14), dp(12))
                applyGlass(this, GlassKind.CARD, 20, 1f)
            }
            val palHead = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            palHead.addView(TextView(activity).apply {
                text = StrVault.d(29788, byteArrayOf(107,-105,-38,83,72,-7,-77,-53,96,73,37,-23,99,-83,0,-81,71,-81,-36,-1,-104,110,69))
                setTextColor(Color.WHITE)
                textSize = 13f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val hexBadge = TextView(activity).apply {
                text = chColorHex.uppercase(Locale.US)
                setTextColor(Color.WHITE)
                textSize = 11f
                tag = "mono_keep"
                typeface = monoFont()
                setPadding(dp(10), dp(3), dp(10), dp(3))
                applyGlass(this, GlassKind.CHIP, 999, 1f)
            }
            chColorHexBadge = hexBadge
            palHead.addView(hexBadge)
            palBar.addView(palHead, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            val swRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            chColorSwatches.clear()
            val paletteHexes = listOf("#30D158", "#7CC4FF", "#FF453A", "#FBBF24", "#C084FC", "#FF9F0A", "#FFFFFF", "#38BDF8")
            paletteHexes.forEach { hex ->
                val cell = FrameLayout(activity)
                val sw = View(activity)
                chColorSwatches[hex.lowercase(Locale.US)] = sw
                cell.addView(sw, FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER))
                cell.setOnClickListener { setCrosshairColor(hex) }
                attachSpringPress(cell, 0.88f)
                swRow.addView(cell, LinearLayout.LayoutParams(0, dp(32), 1f))
            }
            val customCell = FrameLayout(activity)
            val customBtn = TextView(activity).apply {
                text = "🌈"
                gravity = Gravity.CENTER
                textSize = 13f
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.argb(36, 255, 255, 255))
                    setStroke(dp(1), Color.argb(190, 255, 255, 255), dpf(4f), dpf(3f))
                }
            }
            customCell.addView(customBtn, FrameLayout.LayoutParams(dp(28), dp(28), Gravity.CENTER))
            customCell.setOnClickListener { openCustomColorModal() }
            attachSpringPress(customCell, 0.88f)
            swRow.addView(customCell, LinearLayout.LayoutParams(0, dp(32), 1f))
            palBar.addView(swRow)
            body.addView(palBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

            // .ch-shape-grid-4
            val shapeRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            chShapeTiles.clear()
            chShapeIcons.clear()
            val shapes = listOf(
                Triple("cross", "✚", StrVault.d(29825, byteArrayOf(-49,68,73,-12,-28,-111,98,-2,28,-37))),
                Triple("dot", "•", StrVault.d(29862, byteArrayOf(97,-23,106,-31,58,127,-20,-117,-34,50))),
                Triple("tshape", "⊤", StrVault.d(29899, byteArrayOf(97,-9,28,-30,-61,16,-19,-49,-42,76,50,-94,-125))),
                Triple("corners", "⌜⌟", StrVault.d(29936, byteArrayOf(-117,-54,-6,-116,75,-67,-119,29,110,-62,-28,-12)))
            )
            shapes.forEachIndexed { idx, (key, glyph, lbl) ->
                val tile = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(dp(4), dp(11), dp(4), dp(11))
                    setOnClickListener { setCrosshairMode(key) }
                }
                val ic = TextView(activity).apply {
                    text = glyph
                    textSize = 19f
                    setTextColor(try { Color.parseColor(chColorHex) } catch (_: Throwable) { theme().accentBright })
                }
                chShapeIcons.add(ic)
                tile.addView(ic)
                tile.addView(TextView(activity).apply {
                    text = lbl
                    setTextColor(Color.WHITE)
                    textSize = 10.5f
                    typeface = Typeface.create(activeFont(), Typeface.BOLD)
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4) })
                attachSpringPress(tile, 0.94f)
                chShapeTiles[key] = tile
                shapeRow.addView(tile, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx < 3) marginEnd = dp(8)
                })
            }
            body.addView(shapeRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

            // .ch-subtoggle-grid-2
            val subRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            fun makeSubBox(title: String, chipLbl: String, modeKey: String): LinearLayout {
                val box = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(dp(10), dp(10), dp(10), dp(10))
                    setOnClickListener { setCrosshairMode(modeKey) }
                }
                box.addView(TextView(activity).apply {
                    text = title
                    setTextColor(Color.WHITE)
                    textSize = 11f
                    typeface = Typeface.create(activeFont(), Typeface.BOLD)
                })
                box.addView(TextView(activity).apply {
                    text = chipLbl
                    setTextColor(Color.WHITE)
                    textSize = 10f
                    typeface = Typeface.create(activeFont(), Typeface.BOLD)
                    setPadding(dp(9), dp(2), dp(9), dp(2))
                    applyGlass(this, GlassKind.CHIP, 999, 1f)
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(5) })
                attachSpringPress(box, 0.95f)
                return box
            }
            val sb1 = makeSubBox(StrVault.d(29973, byteArrayOf(55,16,57,91,57,114,-56,38,-115,35,-46,40,2,83,106,-76,79,-6,-75,-100,71)), StrVault.d(30010, byteArrayOf(-79,99,90,-80,41,83,11,-118,94,85,28,83,127,-67,98,101,-128)), "cross")
            val sb2 = makeSubBox(StrVault.d(30047, byteArrayOf(-90,70,-35,-20,-102,-106,-70,-50,55,63,85,10,101,15,-24,-94,34,-44,13,-98,-93)), StrVault.d(30084, byteArrayOf(-14,79,127,32,88,-101,-43,-110,47,13)), "crossdot")
            subBoxCrossLines = sb1
            subBoxCenterDot = sb2
            subRow.addView(sb1, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) })
            subRow.addView(sb2, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            body.addView(subRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

            // 5 Crosshair sliders
            val onChChange: (Int) -> Unit = { syncCrosshairConfig(silent = false) }
            body.addView(createProSliderRow("sl_ch_len", StrVault.d(30121, byteArrayOf(127,90,-23,11,-103,-62,-79,-47,15,-97,-100,-113,80,-56,94,74,52,6,20,-12,58,93,-114)), 2, 22, 1, onUserChange = onChChange),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
            body.addView(createProSliderRow("sl_ch_thick", StrVault.d(30158, byteArrayOf(107,96,-48,-117,55,-104,2,94,-7,68,89,82,36,-108,10,-97,115,114,-9,-123,119,-97,-70,73,-10)), 1, 10, 1, onUserChange = onChChange),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
            body.addView(createProSliderRow("sl_ch_gap", StrVault.d(30195, byteArrayOf(30,-114,85,-115,-81,98,-29,-121,40,-103,-45,71,-85,-64,-128,-29,-52,-108,4,114,-54,-74,-61,77,-93,102)), 0, 14, 1, onUserChange = onChChange),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
            body.addView(createProSliderRow("sl_ch_dot", StrVault.d(30232, byteArrayOf(38,-119,-37,85,-100,-3,-16,-96,-22,42,-60,-94,87,-45,89,-42,123,-73,90,86,-44,-20,-112,28,-82,-58,-69,42,46,-5,-101,28,41,-12,91,54,31,25,-22,-30,-107,86,-105,-102,34,-46)), 1, 10, 1, onUserChange = onChChange),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
            body.addView(createProSliderRow("sl_ch_op", StrVault.d(30269, byteArrayOf(-101,-85,13,117,90,-110,-77,56,-19,-123,-17,79,-110,-31,88,-127,39,-101,-12,-7,-29,-104,76,-74,62,-23,106,-126,27,-80,-117,35,-72,-86,8,-59,93,-56,-104,109,111,84,-25)), 20, 100, 1, formatter = { "$it%" }, onUserChange = onChChange),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            body.addView(createSyncedToggleRow(
                StrVault.d(30306, byteArrayOf(-49,57,41,126,43,27,34,-123,76,104,-21,37,-114,63,-124,8,111,117,-61,116,32,-113,-33,-46,-110,40,-127,-74,-125,-99,15,-83,-13,52,-96,-26,107,42,-111,53,-115,-5,-71,45,92,100)),
                StrVault.d(30343, byteArrayOf(27,-83,-22,-14,101,-22,-18,-47,88,63,-8,127,53,-35,-54,10,0,-10,-54,-38,60,79,-54,-74,-117,-44,-76,-1,-117,116,88,51,-59,-19,-44,64,63,75,-47,-85,125,-66,122,16,105,-40,19,16,100,8,11,-107,37,84,19,-11,72,-90,111,114,2,-101,-86,65,59,16,50,22,52,-79,-116,56,-113,58,12,95,-70,-2,22,37,10,-7,22,-68,-118,-122,11,19,-78,-30)),
                "ch_outline", chOutline
            ) {
                chOutline = it
                syncCrosshairConfig(silent = false)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12) })

            body.addView(createPrimaryButton(StrVault.d(30380, byteArrayOf(99,-45,-2,-88,55,3,-61,111,77,-73,107,74,-116,70,-97,69,-117,-122,-41,109,-45,36,113,69,-113,-59,-63,82,-59,-76,-81,-57,1,-94,-18,3,-78,113,-127,-5,-31,118,74,94,67,-32,75,14,45,-109,-66,-42,-8,-22,-88,61))) {
                saveAllAppSettingsMaster()
            })

            refreshCrosshairUiState()
        })

        return col
    }

    // =========================================================================
    // TAB 1: #tabScreen (ЭКРАН «T» — EXACT 9 RATIOS + PREVIEW + 6 PIXEL TILES)
    // =========================================================================
    private fun buildScreenTab(): LinearLayout {
        val col = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }

        col.addView(createSpringAccordion(
            prefKey = "accScreenStretch",
            iconGlyph = "📐",
            title = StrVault.d(30417, byteArrayOf(85,-17,-24,9,-24,87,79,-56,1,-45,-20,-61,-77,-97,-42,-81,-39,-76,7,96,-56,100,-25,-31,-35,1,-53,34,2,-51,124)),
            subtitle = StrVault.d(30454, byteArrayOf(23,98,36,-114,0,-126,124,-33,-50,13,116,-59,36,107,110,73,98,44,-9,44,-74,85,43,1,110,6,-27,70,99,-62,51,8,29,-48,106,-75,-32,82,-106,-110,24,-80,124,0,16,48,-23,-57,14,5,-62,120,-4,-60,37,-23,-38,54,-100,83,23,-40,-26,-55,-108,46,57,111,116,-90,-4,17,72,-30,118,118,112,-38,111,111,-89,-14,1,125,-103,-99,-64,-62,-121,21,-65,-100,18,108,96)),
            badgeText = currentStretchRatio,
            defaultOpen = true,
            onBadgeCreated = { curRatioBadge = it }
        ) { body ->
            val pvWrap = FrameLayout(activity).apply {
                applyGlass(this, GlassKind.PREVIEW_BOX, 22, 1f)
            }
            val spBox = StretchPreviewBoxView(activity, theme()).apply {
                setRatio(currentStretchRatio, animate = false)
            }
            stretchPreviewBox = spBox
            pvWrap.addView(spBox, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            ))
            body.addView(pvWrap, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(148)).apply { bottomMargin = dp(12) })

            ratioPillViews.clear()
            val ratioTabs = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(dp(4), dp(4), dp(4), dp(4))
                applyGlass(this, GlassKind.CARD, 18, 1f)
            }
            val ratioChoices = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
            fun addRatioRow(items: List<Triple<String, String, String>>, bottomMb: Int) {
                val rRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
                items.forEachIndexed { idx, (key, title, sub) ->
                    val pill = LinearLayout(activity).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER
                        setPadding(dp(2), dp(10), dp(2), dp(10))
                        setOnClickListener { selectRatioPill(key, silent = false) }
                    }
                    pill.addView(TextView(activity).apply {
                        text = title
                        setTextColor(Color.WHITE)
                        textSize = 12f
                        tag = "mono_keep"
                        typeface = Typeface.create(monoFont(), Typeface.BOLD)
                    })
                    pill.addView(TextView(activity).apply {
                        text = sub
                        setTextColor(Color.argb(195, 232, 242, 255))
                        textSize = 10f
                        maxLines = 1
                    }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(2) })
                    attachSpringPress(pill, 0.94f)
                    ratioPillViews[key] = pill
                    rRow.addView(pill, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (idx < items.lastIndex) marginEnd = dp(8)
                    })
                }
                ratioChoices.addView(rRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(bottomMb)
                })
            }
            val stretchChoices = listOf(
                Triple("4:3", "4:3", "Классический"),
                Triple("PAD-WIDE", "PAD", "Широкий планшет"),
                Triple("5:4", "5:4", "Компактный"),
                Triple("16:10", "16:10", "Широкий"),
                Triple("1:1", "1:1", "Квадрат"),
                Triple("3:2", "3:2", "Сбалансированный"),
                Triple("16:9", "16:9", "Широкоформатный"),
                Triple("21:9", "21:9", "Ультраширокий")
            )
            val shrinkChoices = listOf(
                Triple("SHRINK-96", "96%", "Лёгкий"),
                Triple("SHRINK-92", "92%", "Мягкий"),
                Triple("SHRINK-88", "88%", "Средний"),
                Triple("SHRINK-84", "84%", "Сильный"),
                Triple("SHRINK-80", "80%", "Максимальный")
            )
            fun renderRatioChoices(shrink: Boolean) {
                ratioChoices.removeAllViews()
                ratioPillViews.clear()
                val choices = if (shrink) shrinkChoices else stretchChoices
                choices.chunked(3).forEachIndexed { idx, row -> addRatioRow(row, if (idx == choices.chunked(3).lastIndex) 0 else 8) }
                val preferred = if (shrink) "SHRINK-84" else "4:3"
                val target = if (choices.any { it.first == currentStretchRatio }) currentStretchRatio else preferred
                selectRatioPill(target, silent = true)
            }
            fun styleRatioTab(view: TextView, active: Boolean) {
                view.setTextColor(if (active) Color.WHITE else Color.argb(190, 220, 232, 248))
                view.textSize = 13f
                view.gravity = Gravity.CENTER
                view.setPadding(dp(8), dp(12), dp(8), dp(12))
                applyGlass(view, if (active) GlassKind.ACTIVE else GlassKind.CARD, 14, 1f)
            }
            val stretchTab = TextView(activity).apply { text = "📐  Растяги" }
            val shrinkTab = TextView(activity).apply { text = "↔  Стяги" }
            fun showRatioTab(shrink: Boolean) {
                styleRatioTab(stretchTab, !shrink)
                styleRatioTab(shrinkTab, shrink)
                renderRatioChoices(shrink)
            }
            stretchTab.setOnClickListener { showRatioTab(false) }
            shrinkTab.setOnClickListener { showRatioTab(true) }
            ratioTabs.addView(stretchTab, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) })
            ratioTabs.addView(shrinkTab, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            body.addView(ratioTabs, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })
            body.addView(ratioChoices, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
            body.addView(TextView(activity).apply {
                text = "Коротко: выбери режим → запусти кнопку T → нажми её в игре для применения или повторного нажатия для возврата. Перетащи T в корзину, чтобы убрать кнопку. Подробный гайд — в закрепе нашего Telegram-канала."
                setTextColor(Color.argb(205, 220, 232, 248))
                textSize = 11f
                setLineSpacing(dp(2).toFloat(), 1f)
                setPadding(dp(12), dp(10), dp(12), dp(10))
                applyGlass(this, GlassKind.CARD, 14, 1f)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12) })
            showRatioTab(currentStretchRatio.startsWith("SHRINK-"))

            val launchBtn = createPrimaryButton("⚡ Запустить плавающую кнопку «T» ($currentStretchRatio)") {
                val res = bridge.activateStretchFloatingButton(currentStretchRatio)
                if (res == "NEED_PERMISSION") showToast(StrVault.d(30824, byteArrayOf(-57,10,-84,-29,-18,105,-8,-87,-78,29,21,126,-48,-106,117,-91,32,94,29,-54,18,53,12,-96,123,105,32,-76,-90,59,-60,122,125,-84,37,53,55,49,39,-65,-128,20,-58,39,43,-86,122,85,-87,113,-74,117,49,62,93,68,-24,84,87,4,20,-80,-3,116,63,85,91,84,27,97,77,-118,57,30)))
                else if (res == "NEED_AUTH") showToast(StrVault.d(30861, byteArrayOf(3,9,14,93,-39,48,-103,16,34,2,22,13,-25,-79,56,-122,-10,65,35,76,40,76,-13,-110,95,-2,-14,-35,84,76,27,115,50,-63,51,0,80,78,87,-58,-26,32,-21,67,-14,50)))
                else if (res == "NO_INTERNET") { /* NetGate already showed toast */ }
                else showToast("Кнопка «T» ($currentStretchRatio) запущена")
            }
            stretchBtnLabel = launchBtn
            body.addView(launchBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            val stepRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            stepRow.addView(createSecondaryButton(StrVault.d(30898, byteArrayOf(61,-119,-75,38,105,30,-38,-116,-54,9,98,-70,-81,-15,109,38,26,98,-51,20,77,-99,-100,-13,40,-32,-8,23,-124,-112,-93))) {
                if (!refreshShizukuIndicator()) { requestAndRecheckShizuku(); return@createSecondaryButton }
                if (!bridge.isNativeSessionVerifiedJs() && !bridge.tryRestoreNativeSessionAfterRecovery()) {
                    showToast("Обновите сессию и попробуйте снова")
                    return@createSecondaryButton
                }
                bridge.applyDirectStretchRatio(currentStretchRatio)
                showToast("Применение растяга $currentStretchRatio…")
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply { marginEnd = dp(8) })
            stepRow.addView(createSecondaryButton(StrVault.d(30935, byteArrayOf(-91,-1,54,-38,26,76,86,-115,86,96,17,118,84,-103,112,-48,-122,-46,-81,100,-31,-11,70,-100,-84,-22,43,-55,19,-87,3,94,-95,111,59,43,-84,121,5))) {
                if (!refreshShizukuIndicator()) { requestAndRecheckShizuku(); return@createSecondaryButton }
                bridge.releaseStretchKeepButton()
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
            body.addView(stepRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            body.addView(createSecondaryButton(StrVault.d(31009, byteArrayOf(-13,126,70,52,-37,25,56,-69,-71,-28,21,-85,114,-97,-68,43,-31,104,-62,-79,-80,-12,-40,124,-31,-82,-59,32,3,-26,105,-15,19,-122,33,-93,-91,-20,31,-11,-102,-79,-98,107,-34,-36,-98,-74,-28,-22,-16,0,-106,69,-68,-126,97,13,-103,26,-127,54,-78,-116,20,-128,63,-47,-89,53,99))) {
                if (!refreshShizukuIndicator()) { requestAndRecheckShizuku(); return@createSecondaryButton }
                bridge.resetResolution()
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            body.addView(createSyncedToggleRow(
                StrVault.d(31083, byteArrayOf(-6,-50,-34,-112,-49,-59,-118,75,123,-67,-57,-95,-114,-29,73,-25,106,10,-37,-109,120,-9,121,49,19,-114,-67,-83,2,-20,108,22,56,-72,27,-114,-87,83,-123,-113,-39,100,-8,23,73,-78,-10,99,72,52,-4,65,-82,43,117,-30,32,-122,-112)),
                StrVault.d(31120, byteArrayOf(94,-16,-90,-26,-101,60,-17,84,-36,40,-103,106,-76,97,-2,-113,44,5,40,-108,52,-80,-27,20,-112,-84,-47,65,-89,-26,45,-62,-89,-110,87,78,96,-101,54,-66,-20,-59,-7,8,-127,-111,-47,110,-15,-86,66,-84,-123,-81,-74,49,-56,49,-38,60,-43,-22,56,-29,-51,-101,73,12,26,112,16,82,38,11,-39,-17,46,37,-45,-47,-73,-3,22,-64,-8,34,-126,-66,-55,-43)),
                "tgWideHitbox", false
            ) { on ->
                bridge.setWideHitboxMode(on, currentStretchRatio)
                persistMasterConfigSilent()
                showToast(if (on) StrVault.d(31157, byteArrayOf(-93,-79,46,-53,-5,-127,115,-56,88,-89,7,-62,64,42,-80,32,-40,-88,-45,89,84,-55,-97,54,-1,-10,65,-88,96,-43,126,-73,-39,8,55,115,-43,-97,115,-117,-99,-105,-101,-43,-65,-54,-28,-83,119,81,71,-70,85,18,110,55,-69,56,85,32,-96,4,-69,-94,93,59,-42,-32,-6,-70,-24,93,-103,120,126,-75)) else StrVault.d(31194, byteArrayOf(-73,-40,107,100,42,-75,32,-82,66,104,-114,72,-7,-120,-73,-54,-125,-98,95,24,57,119,-18,64,-10,-75,46,-7,51,40,114,-76,-119,-12,93,-107,-84,-74,-58,-127,28,107,-43,37,-2,-76,-83,27,69,99,-44,-13,-90,102,-113,1,-89,58,-9,-13)))
            })
            selectRatioPill(currentStretchRatio, silent = true)
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) })

        col.addView(createSpringAccordion(
            prefKey = "accScreenPixels",
            iconGlyph = "🚀",
            title = StrVault.d(31231, byteArrayOf(106,101,38,74,-59,94,65,97,-113,105,-38,12,-107,37,-27,22,-100,12,-12,68,-52,-83,47,-117,-39,83,89,-48,-97,-86,109,53,66,38,36,-10,36,-115,-5)),
            subtitle = StrVault.d(31268, byteArrayOf(-126,-110,119,12,66,31,-62,2,123,83,-94,39,-65,-96,-12,-128,73,-13,-47,94,92,27,64,-53,3,71,-116,-3,118,21,-102,2,105,-35,36,-63,6,86,-25,58,108,103,-22,81,-107,118,34,52,32,-34,-58,-12,23,29,-128,-51,-14,76,48,-12,-79,-104,-19,66,-110,82,-33,-10,56,-79,-7,51,-123)),
            badgeText = "$currentPixelScale%",
            defaultOpen = false,
            onBadgeCreated = { pixelScaleBadge = it }
        ) { body ->
            val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            pixelTileViews.clear()
            val pcts = listOf(100, 90, 80, 70, 60, 50)
            pcts.forEachIndexed { idx, p ->
                val tile = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(dp(2), dp(10), dp(2), dp(10))
                    setOnClickListener { selectPixelTile(p, silent = false) }
                }
                tile.addView(TextView(activity).apply {
                    text = "$p"
                    setTextColor(Color.WHITE)
                    textSize = 13f
                    tag = "mono_keep"
                    typeface = Typeface.create(monoFont(), Typeface.BOLD)
                })
                tile.addView(TextView(activity).apply {
                    text = "%"
                    setTextColor(Color.argb(190, 232, 242, 255))
                    textSize = 10f
                })
                attachSpringPress(tile, 0.94f)
                pixelTileViews[p] = tile
                row.addView(tile, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx < pcts.lastIndex) marginEnd = dp(6)
                })
            }
            body.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(4); bottomMargin = dp(12)
            })

            val readoutRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.BOTTOM
            }
            val bigTxt = TextView(activity).apply {
                text = "$currentPixelScale %"
                setTextColor(Color.WHITE)
                textSize = 22f
                tag = "mono_keep"
                typeface = Typeface.create(monoFont(), Typeface.BOLD)
            }
            pixelBigNumText = bigTxt
            readoutRow.addView(bigTxt, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            readoutRow.addView(TextView(activity).apply {
                text = StrVault.d(31305, byteArrayOf(121,56,-55,27,-83,-58,118,-36,-40,72,72,76,29,102,46,51,-127,122,-2,8,47,92,21,88,-106,31,-78,119,8,-6,42,11,-62,-81,-99))
                setTextColor(Color.argb(195, 232, 242, 255))
                textSize = 12f
            })
            body.addView(readoutRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(6) })

            val progTrack = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                background = GradientDrawable().apply {
                    cornerRadius = dpf(999f)
                    setColor(Color.argb(90, 0, 0, 0))
                }
            }
            val progFill = View(activity).apply {
                background = GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT,
                    intArrayOf(theme().sec, theme().accent)
                ).apply { cornerRadius = dpf(999f) }
            }
            val progSpacer = View(activity)
            pixelProgressFill = progFill
            pixelProgressSpacer = progSpacer
            progTrack.addView(progFill, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, currentPixelScale.toFloat()))
            progTrack.addView(progSpacer, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, (100 - currentPixelScale).toFloat()))
            body.addView(progTrack, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(6)))
            selectPixelTile(currentPixelScale, silent = true)
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) })

        // === SMOOTH POTATO GRAPHICS + ANGLE VULKAN CARD (Zero Stair-Stepping, Rootless via Shizuku) ===
        val initAngleDrv = readPersistedBool("tgAngleDriver", true)
        val initAngleSmooth = readPersistedBool("tgAngleSmoothEdges", true)
        val initAngleGm = readPersistedBool("tgAngleGameMode", true)
        prefs.edit()
            .putBoolean("tgAngleDriver", initAngleDrv)
            .putBoolean("tgAngleSmoothEdges", initAngleSmooth)
            .putBoolean("tgAngleGameMode", initAngleGm)
            .apply()

        fun buildAngleBadgeText(): String {
            if (!anglePotatoEnabled) return "ВЫКЛ"
            if (anglePotatoPct == OemPotatoGraphicsLib.PCT_PLASTICINE_FULLRES) return "✓ ПЛАСТИЛИН 100%"
            val drvOn = prefs.getBoolean("tgAngleDriver", true)
            return if (drvOn) "✓ ANGLE $anglePotatoPct%" else "✓ POTATO $anglePotatoPct%"
        }

        col.addView(createSpringAccordion(
            prefKey = "accAnglePotato",
            iconGlyph = "🥔",
            title = "Картофельная графика PRO (ANGLE)",
            subtitle = "Упрощённые текстуры без ступенек и квадратиков + ANGLE Vulkan",
            badgeText = buildAngleBadgeText(),
            defaultOpen = false,
            onBadgeCreated = { anglePotatoBadge = it }
        ) { body ->
            val statusTv = TextView(activity).apply {
                textSize = 11.5f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
            }
            anglePotatoStatusTxt = statusTv
            body.addView(statusTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(6)
            })

            body.addView(TextView(activity).apply {
                text = "Режим «Полное разрешение + LOD» мылит текстуры через максимальный Mipmap LOD (+12..+15) и Vulkan-слой VK_LAYER_TP_LOD БЕЗ снижения разрешения экрана — края, оружие и прицел остаются идеально чёткими."
                setTextColor(Color.argb(195, 232, 242, 255))
                textSize = 11.5f
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(10)
            })

            anglePotatoPillViews.clear()
            anglePotatoPillSubTexts.clear()
            val presetRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            val potatoPresets = listOf(
                Triple(OemPotatoGraphicsLib.PCT_PLASTICINE_FULLRES, "100%", "Полное разрешение + LOD"),
                Triple(65, "65%", "Ультра"),
                Triple(80, "80%", "Мягкая"),
                Triple(90, "90%", "Чёткая"),
                Triple(100, "100%", "ANGLE")
            )
            potatoPresets.forEachIndexed { idx, (pctVal, mainLbl, subLbl) ->
                val pill = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    isClickable = true
                    isFocusable = true
                    minimumHeight = dp(52)
                    setPadding(dp(2), dp(10), dp(2), dp(10))
                    setOnClickListener {
                        selectAnglePotatoPreset(pctVal, silent = false)
                    }
                }
                pill.addView(TextView(activity).apply {
                    text = mainLbl
                    setTextColor(Color.WHITE)
                    textSize = 13f
                    tag = "mono_keep"
                    typeface = Typeface.create(monoFont(), Typeface.BOLD)
                })
                val subTv = TextView(activity).apply {
                    text = subLbl
                    setTextColor(Color.argb(195, 232, 242, 255))
                    textSize = 10f
                    maxLines = 1
                }
                pill.addView(subTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(2)
                })
                attachSpringPress(pill, 0.94f)
                anglePotatoPillViews[pctVal] = pill
                anglePotatoPillSubTexts[pctVal] = subTv
                presetRow.addView(pill, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx < potatoPresets.lastIndex) marginEnd = dp(5)
                })
            }
            body.addView(presetRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(12)
            })

            body.addView(createSyncedToggleRow(
                "Сглаживание краёв (Без ступенек)",
                "Убирает рваные лесенки и квадратики на стенах и скинах при упрощённых текстурах",
                "tgAngleSmoothEdges", initAngleSmooth
            ) { on ->
                savePersistedBool("tgAngleSmoothEdges", on)
                refreshAnglePotatoVisuals()
                persistMasterConfigSilent()
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(8)
            })

            body.addView(createSyncedToggleRow(
                "Драйвер ANGLE (OpenGL → Vulkan)",
                "Переводит рендер Standoff 2 и приватных клиентов на системный ANGLE Vulkan",
                "tgAngleDriver", initAngleDrv
            ) { on ->
                savePersistedBool("tgAngleDriver", on)
                refreshAnglePotatoVisuals()
                persistMasterConfigSilent()
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(8)
            })

            body.addView(createSyncedToggleRow(
                "GameMode + Loading Boost",
                "Режим Performance и ускоренная загрузка карт в связке с вашим FPS",
                "tgAngleGameMode", initAngleGm
            ) { on ->
                savePersistedBool("tgAngleGameMode", on)
                refreshAnglePotatoVisuals()
                persistMasterConfigSilent()
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(12)
            })

            val applyPotatoBtn = createPrimaryButton("🥔 Применить Картошку PRO ($anglePotatoPct%)") {
                if (!refreshShizukuIndicator()) {
                    requestAndRecheckShizuku()
                    return@createPrimaryButton
                }
                val drvOn = prefs.getBoolean("tgAngleDriver", true)
                val smoothOn = prefs.getBoolean("tgAngleSmoothEdges", true)
                val gmOn = prefs.getBoolean("tgAngleGameMode", true)
                if (!bridge.isNativeSessionVerifiedJs() && !bridge.tryRestoreNativeSessionAfterRecovery()) {
                    showToast("Обновите сессию и попробуйте снова")
                    return@createPrimaryButton
                }
                val ok = bridge.applyAnglePotatoGraphicsSmooth(anglePotatoPct, drvOn, gmOn, smoothOn)
                if (ok) {
                    anglePotatoEnabled = true
                    savePersistedStr("angle_potato_enabled", "1")
                    savePersistedStr("angle_potato_pct", anglePotatoPct.toString())
                    savePersistedBool("tgAngleDriver", drvOn)
                    savePersistedBool("tgAngleSmoothEdges", smoothOn)
                    savePersistedBool("tgAngleGameMode", gmOn)
                    refreshAnglePotatoVisuals()
                    persistMasterConfigSilent()
                    val smoothTag = if (smoothOn) " (без ступенек)" else ""
                    val modeTag = when {
                        anglePotatoPct == OemPotatoGraphicsLib.PCT_PLASTICINE_FULLRES -> "Полное разрешение + LOD (LOD +12, без снижения разрешения)$smoothTag"
                        anglePotatoPct >= 100 && drvOn -> "Чистый ANGLE 100%$smoothTag"
                        drvOn -> "ANGLE + Снижение нагрузки GPU $anglePotatoPct%$smoothTag"
                        else -> "Снижение нагрузки GPU $anglePotatoPct%$smoothTag"
                    }
                    showToast("$modeTag применены — перезапустите Standoff 2")
                } else {
                    showToast("Проверьте доступ Shizuku и интернет")
                }
            }
            anglePotatoApplyBtn = applyPotatoBtn
            body.addView(applyPotatoBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(8)
            })

            val resetPotatoBtn = createSecondaryButton("↺ Сбросить ANGLE и графику Standoff 2") {
                bridge.resetAnglePotatoGraphics()
                anglePotatoEnabled = false
                savePersistedStr("angle_potato_enabled", "0")
                refreshAnglePotatoVisuals()
                persistMasterConfigSilent()
                showToast("Графика и драйвер Standoff 2 сброшены — перезапустите игру")
            }
            anglePotatoResetBtn = resetPotatoBtn
            body.addView(resetPotatoBtn)

            refreshAnglePotatoVisuals()
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) })
        return col
    }

    // =========================================================================
    // TAB 2: #tabBoost (БУСТЕР — 1-CLICK + 6 TAGS + 5 MODULES + 5 OVERCLOCK SLIDERS)
    // =========================================================================
    private fun buildBoostTab(): LinearLayout {
        val col = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }

        // === RELEASE v154 MASTER ONE-CLICK FULL DEVICE OPTIMIZER (GPU + CPU + ZERO-KILL RAM + COOLING) ===
        run {
            var isMasterOptOn = readPersistedBool("tgMasterDeviceOpt", false)
            prefs.edit().putBoolean("tgMasterDeviceOpt", isMasterOptOn).apply()
            val optTel = try { JSONObject(bridge.getDeviceOptimizationTelemetryJson()) } catch (_: Throwable) { JSONObject() }
            val telSummary = optTel.optString("summary", "Оптимизация GPU • CPU • ОЗУ • Охлаждение • 144 Гц")

            val mCard = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(16), dp(16), dp(16))
                applyGlass(this, if (isMasterOptOn) GlassKind.ACTIVE else GlassKind.SURFACE, 26, if (isMasterOptOn) 1.35f else 1f)
            }
            val topRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val ic = TextView(activity).apply {
                text = "⚡"
                gravity = Gravity.CENTER
                textSize = 19f
                setTextColor(Color.WHITE)
                applyGlass(this, if (isMasterOptOn) GlassKind.SPHERE else GlassKind.BTN_DARK, 999, 1f)
            }
            topRow.addView(ic, LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginEnd = dp(12) })
            val tCol = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
            tCol.addView(TextView(activity).apply {
                text = "Полная оптимизация устройства"
                setTextColor(Color.WHITE)
                textSize = 15f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
            })
            val telTv = TextView(activity).apply {
                text = telSummary
                setTextColor(theme().accentBright)
                textSize = 11f
                tag = "mono_keep"
                typeface = Typeface.create(monoFont(), Typeface.BOLD)
            }
            tCol.addView(telTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(2) })
            topRow.addView(tCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val (swTrack, swRender) = createGlassSwitchPill(isMasterOptOn, 52, 30)
            topRow.addView(swTrack, LinearLayout.LayoutParams(dp(52), dp(30)).apply { marginStart = dp(10) })
            mCard.addView(topRow)

            val subDesc = TextView(activity).apply {
                text = "Единый пакет: ускорение GPU (SkiaGL/Vulkan), стабильные частоты CPU, сжатие Zero-Kill ОЗУ (Telegram/музыка/Shizuku живут), охлаждение SoC и пинг."
                setTextColor(Color.argb(195, 232, 242, 255))
                textSize = 11.5f
            }
            mCard.addView(subDesc, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })

            val embeddedRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val embeddedChips = ArrayList<TextView>()
            listOf("🎮 GPU", "⚡ CPU", "🧠 ОЗУ", "❄ Охлажд.").forEachIndexed { idxChip, chipLbl ->
                val chip = TextView(activity).apply {
                    text = chipLbl
                    setTextColor(if (isMasterOptOn) Color.WHITE else Color.argb(200, 224, 238, 255))
                    textSize = 10.5f
                    typeface = Typeface.create(activeFont(), Typeface.BOLD)
                    gravity = Gravity.CENTER
                    setPadding(dp(6), dp(5), dp(6), dp(5))
                    applyGlass(this, if (isMasterOptOn) GlassKind.ACTIVE else GlassKind.CHIP, 999, 1f)
                }
                embeddedChips.add(chip)
                embeddedRow.addView(chip, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idxChip < 3) marginEnd = dp(6)
                })
            }
            mCard.addView(embeddedRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })
            attachSpringPress(mCard, 0.97f)

            mCard.setOnClickListener {
                val next = !isMasterOptOn
                if (next && !refreshShizukuIndicator()) {
                    requestAndRecheckShizuku()
                    return@setOnClickListener
                }
                if (next && !bridge.isNativeSessionVerifiedJs() && !bridge.tryRestoreNativeSessionAfterRecovery()) {
                    showToast("Обновите сессию и попробуйте снова")
                    return@setOnClickListener
                }
                val ok = bridge.setFullDeviceOptimization(next)
                if (!next || ok) {
                    isMasterOptOn = next
                    savePersistedBool("tgMasterDeviceOpt", isMasterOptOn)
                    savePersistedBool("tgBoostOptGpu", isMasterOptOn)
                    savePersistedBool("tgBoostOptCpu", isMasterOptOn)
                    savePersistedBool("tgBoostOptRam", isMasterOptOn)
                    embeddedChips.forEach { ch ->
                        ch.setTextColor(if (isMasterOptOn) Color.WHITE else Color.argb(200, 224, 238, 255))
                        applyGlass(ch, if (isMasterOptOn) GlassKind.ACTIVE else GlassKind.CHIP, 999, 1f)
                    }
                    applyGlass(mCard, if (isMasterOptOn) GlassKind.ACTIVE else GlassKind.SURFACE, 26, if (isMasterOptOn) 1.35f else 1f)
                    applyGlass(ic, if (isMasterOptOn) GlassKind.SPHERE else GlassKind.BTN_DARK, 999, 1f)
                    swRender(isMasterOptOn, true)
                    val freshTel = try { JSONObject(bridge.getDeviceOptimizationTelemetryJson()).optString("summary", telSummary) } catch (_: Throwable) { telSummary }
                    telTv.text = freshTel
                    persistMasterConfigSilent()
                    showToast(if (isMasterOptOn) "⚡ Полная оптимизация (GPU + CPU + ОЗУ) включена!" else "Полная оптимизация (GPU + CPU + ОЗУ) сброшена на сток")
                } else {
                    showToast("Проверьте доступ Shizuku и интернет")
                }
            }
            col.addView(mCard, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) })
        }

        // === DISPLAY REFRESH-RATE REQUEST (only Android-reported modes are selectable) ===
        val fpsTiers = getDeviceFpsTiers()
        fpsLockTarget = snapToDeviceFpsTier(fpsLockTarget)
        val nativePanelHz = try { bridge.getDeviceMaxRefreshRateJs().coerceIn(60, 240) } catch (_: Throwable) { 60 }
        val deviceMaxTier = fpsTiers.last()

        // Do not expose a lock control on 60 Hz-only devices. The feature is
        // useful only when Android reports at least one higher fixed mode.
        if (fpsTiers.size > 1) {
        col.addView(createSpringAccordion(
            prefKey = "accBoostFpsUnlock",
            iconGlyph = "🚀",
            title = "Режим дисплея для игр",
            subtitle = if (isXiaomiPocoDevice()) "Цели обновления экрана, обнаруженные в поддерживаемых режимах дисплея" else "Доступные режимы обновления экрана на этом устройстве",
            badgeText = if (fpsLockEnabled) "✓ $fpsLockTarget Гц" else "ЭКРАН $nativePanelHz Гц",
            defaultOpen = true,
            onBadgeCreated = { fpsLockBadge = it }
        ) { body ->
            val oemTv = TextView(activity).apply {
                textSize = 11.5f
                typeface = Typeface.create(monoFont(), Typeface.BOLD)
                tag = "mono_keep"
            }
            fpsLockOemStrategyTxt = oemTv
            body.addView(oemTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(4)
            })

            body.addView(TextView(activity).apply {
                text = "Важно: здесь выбирается частота обновления экрана (Гц), а не принудительный FPS игры. Игра может иметь собственный лимит; процессор Snapdragon не является обязательным условием."
                textSize = 11f
                setTextColor(Color.argb(190, 220, 232, 248))
                setLineSpacing(dp(2).toFloat(), 1f)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(8)
            })

            val stTv = TextView(activity).apply {
                textSize = 11.5f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
            }
            fpsLockStatusTxt = stTv
            body.addView(stTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(10)
            })

            // Optional FPS/refresh lock. Disabled by default on a fresh install;
            // users explicitly opt in, and can restore the OEM system policy at any time.
            val lockToggleRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(11), dp(14), dp(11))
                applyGlass(this, GlassKind.CARD, 20, 1f)
            }
            val lockToggleText = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
            lockToggleText.addView(TextView(activity).apply {
                text = "Фиксация частоты"
                setTextColor(Color.WHITE)
                textSize = 13f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
            })
            val lockToggleSub = TextView(activity).apply {
                text = if (fpsLockEnabled) "Включено · $fpsLockTarget Гц" else "Выключено · используется системный режим"
                setTextColor(Color.argb(190, 220, 232, 248))
                textSize = 11f
            }
            fpsLockToggleLabel = lockToggleSub
            lockToggleText.addView(lockToggleSub)
            lockToggleRow.addView(lockToggleText, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val (lockTrack, lockRender) = createGlassSwitchPill(fpsLockEnabled, 52, 30)
            fpsLockToggleRender = lockRender
            lockToggleRow.addView(lockTrack, LinearLayout.LayoutParams(dp(52), dp(30)).apply { marginStart = dp(12) })
            lockToggleRow.setOnClickListener { setFpsLockEnabledFromUi(!fpsLockEnabled) }
            attachSpringPress(lockToggleRow, 0.98f)
            body.addView(lockToggleRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(12)
            })

            // Discrete choices are the actual integer refresh modes reported by Android.
            val headReadout = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val bigVal = TextView(activity).apply {
                text = "$fpsLockTarget Гц"
                setTextColor(Color.WHITE)
                textSize = 22f
                tag = "mono_keep"
                typeface = Typeface.create(monoFont(), Typeface.BOLD)
            }
            fpsLockBigValTxt = bigVal
            headReadout.addView(bigVal, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            headReadout.addView(TextView(activity).apply {
                text = "Максимум панели: $deviceMaxTier Гц"
                setTextColor(Color.argb(195, 232, 242, 255))
                textSize = 11.5f
            })
            body.addView(headReadout, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(6)
            })

            if (fpsTiers.size > 1) {
                val sb = SeekBar(activity).apply {
                    max = fpsTiers.lastIndex
                    progress = fpsTiers.indexOf(fpsLockTarget).coerceAtLeast(0)
                    progressTintList = android.content.res.ColorStateList.valueOf(theme().accent)
                    thumbTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
                    setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                        override fun onProgressChanged(seekBar: SeekBar?, p: Int, fromUser: Boolean) {
                            if (fromUser) {
                                val chosen = fpsTiers[p.coerceIn(0, fpsTiers.lastIndex)]
                                selectFpsLockPreset(chosen, silent = false)
                            }
                        }
                        override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                        override fun onStopTrackingTouch(seekBar: SeekBar?) {}
                    })
                }
                fpsLockSeekBar = sb
                body.addView(sb, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(10)
                })
            } else {
                fpsLockSeekBar = null
            }

            fpsLockPillViews.clear()
            fpsLockPillSubTexts.clear()
            fun addFpsPillRow(rowTiers: List<Int>, mbDp: Int) {
                val fpsRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
                rowTiers.forEachIndexed { idx, fpsVal ->
                    val subLbl = when (fpsVal) {
                        60 -> "Стандарт"
                        90 -> "Плавный"
                        120 -> "Турбо"
                        144 -> "Ультра"
                        165 -> "Кибер"
                        185 -> "Про+"
                        240 -> "Макс"
                        else -> "Систем."
                    }
                    val pill = LinearLayout(activity).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER
                        setPadding(dp(4), dp(10), dp(4), dp(10))
                        setOnClickListener {
                            selectFpsLockPreset(fpsVal, silent = false)
                        }
                    }
                    pill.addView(TextView(activity).apply {
                        text = "$fpsVal"
                        setTextColor(Color.WHITE)
                        textSize = 13.5f
                        tag = "mono_keep"
                        typeface = Typeface.create(monoFont(), Typeface.BOLD)
                    })
                    val subTv = TextView(activity).apply {
                        text = subLbl
                        setTextColor(Color.argb(195, 232, 242, 255))
                        textSize = 10f
                        maxLines = 1
                    }
                    pill.addView(subTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        topMargin = dp(2)
                    })
                    attachSpringPress(pill, 0.94f)
                    fpsLockPillViews[fpsVal] = pill
                    fpsLockPillSubTexts[fpsVal] = subTv
                    fpsRow.addView(pill, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (idx < rowTiers.lastIndex) marginEnd = dp(8)
                    })
                }
                body.addView(fpsRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(mbDp)
                })
            }
            // Four choices per row keeps the controls legible on narrow phones.
            val fpsRows = fpsTiers.chunked(4)
            fpsRows.forEachIndexed { index, row ->
                addFpsPillRow(row, if (index == fpsRows.lastIndex) 12 else 6)
            }

            val applyFpsBtn = createPrimaryButton("⚡ Запросить режим $fpsLockTarget Гц") {
                setFpsLockEnabledFromUi(true, force = true)
            }
            fpsLockApplyBtn = applyFpsBtn
            body.addView(applyFpsBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(8)
            })

            val resetFpsBtn = createSecondaryButton("↺ Вернуть системный режим дисплея") {
                setFpsLockEnabledFromUi(false)
            }
            fpsLockResetBtn = resetFpsBtn
            body.addView(resetFpsBtn)

            refreshFpsLockVisuals()
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) })
        }

        return col
    }

    // =========================================================================
    // TAB 3: #tabGyro (ГИРОСКОП — LIVE ROTATING SVG-REPLICA RADAR + TUNER)
    // =========================================================================
    private fun buildGyroTab(): LinearLayout {
        val col = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }

        // .gyro-calib-card
        val calibCard = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            applyGlass(this, GlassKind.SURFACE, 28, 1f)
        }

        val headCol = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val headRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        headRow.addView(TextView(activity).apply {
            text = StrVault.d(32045, byteArrayOf(-33,-89,-17,-34,43,-60,-33,63,-22,14,-42,36,50,-125,127,84,-54,41,-118,110,-64,-32,13,-94,-103,-62,50,-42,-72,17,-54,-1,-46,9,-101,-38,-100,93,58))
            setTextColor(Color.WHITE)
            textSize = 15f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val calBadge = TextView(activity).apply {
            text = StrVault.d(32082, byteArrayOf(3,-71,26,7,-87,-67,-103,34,54,93,-86,-64,-5,37,-109,1))
            setTextColor(Color.WHITE)
            textSize = 10.5f
            tag = "mono_keep"
            typeface = Typeface.create(monoFont(), Typeface.BOLD)
            setPadding(dp(10), dp(3), dp(10), dp(3))
            applyGlass(this, GlassKind.CHIP, 999, 1f)
        }
        gyroCalibBadge = calBadge
        headRow.addView(calBadge)
        headCol.addView(headRow)
        headCol.addView(TextView(activity).apply {
            text = StrVault.d(32119, byteArrayOf(73,70,23,-104,120,-35,45,9,8,59,118,80,-11,-76,-106,-39,63,41,-53,65,7,-97,-57,-78,-120,32,-80,-110,64,-34,-3,4,67,-90,-87,44,-22,-54,102,-19,-91,122,-24,-66,2,-23,-1,37,4,91,-25,2,-3,42,-63,47,-124,43,-10,28,-62,88,-117,-79,17,30,-29,-39,-17,-78,-112,-117,-90,19,-21,14,122,-115,-22,-1,-29,87,-88,103,115,-114,88,51,-2))
            setTextColor(Color.argb(195, 232, 242, 255))
            textSize = 12f
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(2) })
        calibCard.addView(headCol, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12) })

        // Exact 196dp x 196dp GyroRadarView
        val radar = GyroRadarView(activity, theme())
        gyroRadarView = radar
        calibCard.addView(radar, LinearLayout.LayoutParams(dp(196), dp(196)).apply { bottomMargin = dp(12) })

        // 3 .gyro-metric-pill
        val metricsRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        fun makeMetric(lbl: String, initVal: String): Pair<LinearLayout, TextView> {
            val box = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(6), dp(8), dp(6), dp(8))
                applyGlass(this, GlassKind.CARD, 16, 1f)
            }
            box.addView(TextView(activity).apply {
                text = lbl
                setTextColor(Color.argb(190, 232, 242, 255))
                textSize = 9.5f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
                maxLines = 1
            })
            val v = TextView(activity).apply {
                text = initVal
                setTextColor(theme().accentBright)
                textSize = 14f
                tag = "mono_keep"
                typeface = Typeface.create(monoFont(), Typeface.BOLD)
            }
            box.addView(v, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(2) })
            return box to v
        }
        val (m1, pVal) = makeMetric(StrVault.d(32156, byteArrayOf(-102,84,90,71,102,72,2,-126,38,-71,122,35,-86,77,68,-30)), "0.0°")
        val (m2, rVal) = makeMetric(StrVault.d(32193, byteArrayOf(-60,16,-55,30,89,-8,-109,-48,-59,96,110,-37,29,70,-68)), "0.0°")
        val (m3, hzVal) = makeMetric(StrVault.d(32230, byteArrayOf(-125,-91,-22,-85,25,-39,0,-124,48,-118)), "${sliderValues["sl_gyro_hz"] ?: 400} Hz")
        gyroPitchVal = pVal
        gyroRollVal = rVal
        gyroLiveHzVal = hzVal
        metricsRow.addView(m1, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) })
        metricsRow.addView(m2, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) })
        metricsRow.addView(m3, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        calibCard.addView(metricsRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12) })

        calibCard.addView(createSecondaryButton(StrVault.d(32267, byteArrayOf(-13,87,59,-58,-13,63,63,76,85,43,-43,-76,-66,97,-91,74,32,106,67,-104,-7,81,-24,104,5,95,116,-37,-110,4,32,118,-61,118,29,63,87,-97,113,44,-117,-100,15,40,12,-20,-17,-55,-103,22,52,-17,-102,68,-20,-93))) {
            gyroOffsetPitch = rawPitchDeg
            gyroOffsetRoll = rawRollDeg
            prefs.edit().putFloat("gyro_off_p", gyroOffsetPitch).putFloat("gyro_off_r", gyroOffsetRoll).apply()
            gyroCalibBadge?.text = StrVault.d(32304, byteArrayOf(-98,112,-2,40,77,-65,-76,103,-107,64,104,-55,7,119,116,98,-92,44,-120,-40,-108,87,32))
            gyroPitchVal?.text = "0.0°"
            gyroRollVal?.text = "0.0°"
            gyroRadarView?.triggerCalibrationBurst()
            mainHandler.postDelayed({
                if (!destroyed) {
                    gyroCalibBadge?.text = StrVault.d(32341, byteArrayOf(85,88,-115,50,-102,-108,-128,-50,51,19,59,-13,16,-47,25,-31))
                    showToast(StrVault.d(32378, byteArrayOf(55,-36,70,-21,85,-108,102,105,-58,-125,-15,115,-117,-52,60,13,-21,64,-104,87,100,14,25,76,-89,80,98,95,-107,-87,-94,100,-68,-120,68,18,87,110,38,-18,-71,-50,68,11,-19,107,96,-43,99,122)))
                }
            }, 650L)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        col.addView(calibCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) })

        // #accGyroTuner
        col.addView(createSpringAccordion(
            prefKey = "accGyroTuner",
            iconGlyph = "🧭",
            title = StrVault.d(32415, byteArrayOf(-77,66,84,-48,-76,-91,-14,124,-20,59,33,-127,59,-70,26,-84,47,72,109,40,-32,86,-66,122,-118,-127,-17,85,-23)),
            subtitle = StrVault.d(32452, byteArrayOf(-4,-6,43,-8,103,105,72,96,25,-76,-112,-20,59,100,98,18,98,100,-100,117,-10,-93,76,-85,113,-79,63,127,-83,-31,38,-117,-20,33,101,55,-117,-24,-83,40,-54,7,23,96,-19,-46,70,2,33,-5,114,-99,58,82,-103,-17,-120,62,-43,46,85,-3,-69,-18,-99,104,-39,45,67,-47,-38,-21,-78,72,125,-32,38,45,-31,-61,102,-56,6,-69,-119,124,-78,1)),
            badgeText = if (gyroEnabled) StrVault.d(32489, byteArrayOf(-83,-80,-43,-96,31,-13)) else StrVault.d(32526, byteArrayOf(89,9,59,-51,-35,42,31,30)),
            defaultOpen = true,
            onBadgeCreated = { gyroStateChip = it }
        ) { body ->
            body.addView(createSyncedToggleRow(
                StrVault.d(32563, byteArrayOf(51,-55,-7,119,33,126,-82,41,-49,88,-57,-6,103,-94,-106,-96,-44,4,101,-59,63,-113,-39,28,50,-18,111,37,-54,19,3,76,120,111,-99,51,32,-71,-98,37)),
                StrVault.d(32600, byteArrayOf(116,45,38,-126,-62,-125,-21,22,82,30,-78,-4,19,103,-108,-91,58,-75,52,112,33,114,90,-71,-47,27,96,-124,88,66,-61,68,-103,96,-114,15,119,-72,-106,120,67,-30,-62,-67,28,-85,-99,109,114,-28,-52,22,86,-51,-75,103,117,98,-52,-11,24,-37,-55,-70,46,80,117,-100,-46,57,-1,72,63,76,107,35,-79,-90,58,-124,84,-22,20,6,-127,-15,34,-94,-64,61,17,93,9,-84,113,-105,25,-56,48,-31,-68,-98,-38,81,-95,42,-116,85,117)),
                "tgGyroFix", gyroEnabled
            ) { on ->
                gyroEnabled = on
                updateGyroChipStyle(on)
                applyGyroToBridge(on, showMsg = true)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            val onGyroSlider: (Int) -> Unit = {
                gyroLiveHzVal?.text = "${sliderValues["sl_gyro_hz"] ?: 400} Hz"
                if (gyroEnabled) applyGyroToBridge(true, showMsg = false)
                persistMasterConfigSilent()
            }
            body.addView(createProSliderRow("sl_gyro_sens", StrVault.d(32637, byteArrayOf(-107,9,112,-66,36,-87,-54,-12,58,-21,-48,14,81,104,113,117,-84,-125,127,31,-91,-60,-3,-90,-17,119,50,-107,43,12,-94,64,61,74,-64)), 50, 400, 5, formatter = { "$it%" }, onUserChange = onGyroSlider),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
            body.addView(createProSliderRow("sl_gyro_hz", StrVault.d(32674, byteArrayOf(121,124,-69,-76,85,106,-84,-92,-26,103,35,54,120,68,118,21,-35,101,-27,127,-27,-93,2,13,33,-27,88,-25,-80,52,23,-17,-126,26,-3,-95,-58,63,0,-32,-28,12)), 100, 500, 20, formatter = { "$it Hz" }, onUserChange = onGyroSlider),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
            body.addView(createProSliderRow("sl_gyro_smooth", StrVault.d(32711, byteArrayOf(73,120,124,-61,3,-66,-33,14,-34,-5,77,-110,3,-126,12,82,-106,55,92,-115,10,12,-117,-106,-17,113,-39,29,3,-97,-37,7,75,8,64,65,-40,-1,-38)), 0, 100, 5, formatter = { "$it%" }, onUserChange = onGyroSlider),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
            body.addView(createProSliderRow("sl_gyro_deadzone", StrVault.d(32748, byteArrayOf(-52,-6,14,28,48,-65,-89,-15,70,53,-34,11,74,-123,-93,-95,-122,-5,48,-16,93,-119,-91,-57,4,-99,-124,100,-6,71,-61,12,63,38,28,100,-72,66,3,9,-17,70,23,95,-79)), 0, 30, 1, onUserChange = onGyroSlider),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

            val btnRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            btnRow.addView(createPrimaryButton(StrVault.d(32785, byteArrayOf(64,-48,-15,-4,-85,-110,31,41,82,31,-19,7,-100,107,87,-121,8,-27,-103,77,123,-93,86,111,72,-8,105,-79,-100,-82,77,127,68,28,-46,9,19,66,-56))) {
                gyroEnabled = true
                prefs.edit().putBoolean("tgGyroFix", true).apply()
                syncedSwitchRenderers["tgGyroFix"]?.forEach { it(true, true) }
                updateGyroChipStyle(true)
                applyGyroToBridge(true, showMsg = true)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.4f).apply { marginEnd = dp(8) })

            btnRow.addView(createSecondaryButton(StrVault.d(32822, byteArrayOf(93,6,-89,62,41,-81,-116,-96,-103,-79))) {
                gyroEnabled = false
                prefs.edit().putBoolean("tgGyroFix", false).apply()
                syncedSwitchRenderers["tgGyroFix"]?.forEach { it(false, true) }
                setSliderValueProgrammatic("sl_gyro_sens", 100)
                setSliderValueProgrammatic("sl_gyro_hz", 200)
                setSliderValueProgrammatic("sl_gyro_smooth", 0)
                setSliderValueProgrammatic("sl_gyro_deadzone", 0)
                gyroOffsetPitch = 0f; gyroOffsetRoll = 0f
                gyroLiveHzVal?.text = "200 Hz"
                updateGyroChipStyle(false)
                bridge.applyGyroTuner(false, 100, 200, 0, 0)
                persistMasterConfigSilent()
                showToast(StrVault.d(32859, byteArrayOf(53,0,-112,103,45,-107,80,67,45,-25,47,-77,-57,-8,-49,64,-47,-93,-77,-111,-39,14,15,-84,-98,-22,-24,116,85,81,26,80,-3,-103,31,-112,-122,109,100,51,123,61,-120,3,-49,-32,-27,24,-49,42,-69,58,95,-4,-70,71,93,52,31,50,107,34,-51,-44)))
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.65f))
            body.addView(btnRow)
            updateGyroChipStyle(gyroEnabled)
        })

        return col
    }

    // =========================================================================
    // TAB 4: #tabProfile (ПРОФИЛЬ — EXACT 1:1 FROM index.html)
    // =========================================================================
    private fun buildProfileTab(): LinearLayout {
        val col = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }

        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            applyGlass(this, GlassKind.SURFACE, 28, 1f)
        }

        val nick = bridge.getSavedNickname().ifEmpty { "login" }
        val head = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val av = CircularAvatarView(activity, theme()).apply {
            setOnClickListener { openAvatarPickerModal() }
        }
        attachSpringPress(av, 0.93f)
        profAvatarView = av
        head.addView(av, LinearLayout.LayoutParams(dp(64), dp(64)).apply { marginEnd = dp(14) })

        val headRight = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val pNick = TextView(activity).apply {
            text = nick
            setTextColor(Color.WHITE)
            textSize = 18f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
        }
        profNickText = pNick
        val pSub = TextView(activity).apply {
            text = StrVault.d(32896, byteArrayOf(-42,-95,-15,30,11,24,103,124,107,16,113,-2,-105,125))
            setTextColor(Color.parseColor("#30D158"))
            textSize = 12f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
        }
        profSubVal = pSub
        headRight.addView(pNick)
        headRight.addView(pSub, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(2) })

        fun makeProfileActionPill(lbl: String, onClick: () -> Unit): TextView {
            return TextView(activity).apply {
                text = lbl
                setTextColor(Color.WHITE)
                textSize = 11f
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                minimumHeight = dp(36)
                setPadding(dp(8), dp(6), dp(8), dp(6))
                applyGlass(this, GlassKind.BTN_DARK, 14, 1f)
                setOnClickListener { onClick() }
                attachSpringPress(this, 0.95f)
            }
        }

        val miniGridCol = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val miniRow1 = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        miniRow1.addView(makeProfileActionPill(StrVault.d(32933, byteArrayOf(-101,-94,-108,23,11,94,102,118,43,-97,42,-8,-121,-52,27,68))) { openAvatarPickerModal() },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) })
        miniRow1.addView(makeProfileActionPill(StrVault.d(54428, byteArrayOf(125,22,35,61,-35,-128,123,-44,-79,74,78,3,-24,79,101,-78,27,-112,6,-60,-21))) { openNickEditModal() },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        miniGridCol.addView(miniRow1, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(6) })

        val miniRow2 = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        miniRow2.addView(makeProfileActionPill(StrVault.d(32970, byteArrayOf(47,-86,-123,36,105,-77))) { cycleHdBackground() },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) })
        miniRow2.addView(makeProfileActionPill(StrVault.d(33007, byteArrayOf(13,-20,-112,10,-72,121,41,-126,-28,63,2,25,31,-122,101,-105,4,-124,74))) {
            hdBgIndex = 0
            savePersistedStr("hd_bg", "off")
            hdBgView?.setBgAsset("")
            m3BgLabel?.text = StrVault.d(33044, byteArrayOf(-82,41,-127,93,86,43,-125,125,-79,-117,43,57,12,94,-83,111))
            showToast(StrVault.d(33081, byteArrayOf(43,14,49,-13,8,-59,52,-23,-51,-101,-17,-111,77,120,15,-4,15,-22,87,22,51,43,-17,116,-20,-58,57,106,-88,114,113,93,15,40,-100,-108,-73,-74,-67,-14,49,-5,74,-24,-52,-87,-75,-47,71,14,-111,86,-61,72,-123,-106,-84,-3,-88,97,102,9,113,97,52,-127,-19,-63,-99,115,-105,18,-64,78,100,64,-32,-21,-49,-84,-84,98,-94,-6,-1,-37,-35,-34,113,-75,19,89,12,44,85,-12)))
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        miniGridCol.addView(miniRow2, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        headRight.addView(miniGridCol, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
        head.addView(headRight, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(head)

        card.addView(View(activity).apply { setBackgroundColor(Color.argb(42, 255, 255, 255)) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply { topMargin = dp(14); bottomMargin = dp(10) })

        fun addInfoRow(label: String, value: String, valueColor: Int, mono: Boolean = false, divider: Boolean = true, onClick: (() -> Unit)? = null): TextView {
            val r = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(8), 0, dp(8))
                if (onClick != null) setOnClickListener { onClick() }
            }
            r.addView(TextView(activity).apply {
                text = label
                setTextColor(Color.argb(195, 232, 242, 255))
                textSize = 13f
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val vTv = TextView(activity).apply {
                text = value
                setTextColor(valueColor)
                textSize = 13f
                if (mono) {
                    tag = "mono_keep"
                    typeface = Typeface.create(monoFont(), Typeface.BOLD)
                } else {
                    typeface = Typeface.create(activeFont(), Typeface.BOLD)
                }
            }
            r.addView(vTv)
            card.addView(r)
            if (divider) {
                card.addView(View(activity).apply { setBackgroundColor(Color.argb(32, 255, 255, 255)) },
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
            }
            return vTv
        }

        val savedKey = bridge.getSavedKey()
        val maskedKey = if (savedKey.length >= 6) "••••-${savedKey.takeLast(4)}" else "••••-••••"
        profKeyMasked = addInfoRow(StrVault.d(33118, byteArrayOf(-89,-31,93,73,-71,116,-89,92,-1,71,4,-3,-76,5,-104,40,88,115,-127,-104,30,-115,35,79,-107,-20,-27,96,-128,2,-111,107,81)), maskedKey, theme().accentBright, mono = true)

        val hwidVal = bridge.getDisplayHwid()
        val hwidShort = if (hwidVal.length > 14) "${hwidVal.take(12)}…" else hwidVal
        profHwidText = addInfoRow(StrVault.d(33155, byteArrayOf(75,-42,-98,-9,111,-107,69,-113,-99,43,51,-108,2,65,54,8,32,5,97,-17,-117,6,-2,125,102)), hwidShort, Color.WHITE, mono = true) {
            val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("HWID", hwidVal))
            showToast(StrVault.d(33192, byteArrayOf(94,38,-124,-42,-39,-36,-127,14,-122,-83,-6,73,17,-61,9,-49,126,51,-1,99,125,-124,72,77,-84)))
        }
        addInfoRow(StrVault.d(33229, byteArrayOf(88,-12,-50,-85,30,-46,96,-22,105,31,3,53,-47,-128,24,-24,23,52,-99,96,-94,-40,-113,33,-123,-107,-102,42,116,72,84)), "AES-GCM + TEE", Color.parseColor("#30D158"))
        profDeviceModeText = addInfoRow(StrVault.d(33266, byteArrayOf(31,-26,117,34,70,12,6,66,14,0,-55,-52,12,-29,-44,70,-31,-87,-58,73,-51,1,125,1,-60,10,-1,117,-35)), StrVault.d(33303, byteArrayOf(-73,-37,-14,73,100,-73,-114,28,122,-14,-3,-51,-10,-20,-115,-118,109,-51,-58,-25,-117,11,67,119,43,99,74,38,-88,-28,-62,-77,89,89,4,83,80)), theme().accentBright, divider = false)

        card.addView(createPrimaryButton(StrVault.d(33340, byteArrayOf(-28,111,-16,64,32,-60,35,9,127,37,44,-24,28,-17,-127,-98,-21,-106,-83,-71,30,-77,78,-113,-107,47,32,124,97,91,118,-29,5,-122,-20,-61,-67,-20,-119,-124,-101,20,-51,-41,108,97,-123,91,80,77,-113,84,-14,67,81,77))) {
            saveAllAppSettingsMaster()
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(16); bottomMargin = dp(10)
        })

        val actRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        actRow.addView(createSecondaryButton(StrVault.d(33377, byteArrayOf(-47,2,82,17,-52,-112,77,113,103,27,17,38,77,23,17,-52,34,25,40,-124,123,10,-35,-47,127,19,-95,-57,39,-105,-72,23,-1,83,39,-88,-9,87))) { bridge.openSupportTelegram() },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply { marginEnd = dp(8) })
        actRow.addView(createDangerButton(StrVault.d(33414, byteArrayOf(61,96,79,-105,29,92,110,102,3,65,-63,82,68,3,14,-7,78,-77,-29,-24,-76,-126,-65))) { bridge.logoutLicenseKey() },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        card.addView(actRow)

        col.addView(card)
        return col
    }

    // =========================================================================
    // ALL 6 MODALS & OVERLAYS (Exact 1:1 from index.html)
    // =========================================================================
    private fun buildAvatarPickerModal(): FrameLayout {
        val backdrop = FrameLayout(activity).apply {
            setBackgroundColor(Color.argb(185, 4, 7, 15))
            visibility = View.GONE
            isClickable = true
            isFocusable = true
            setOnClickListener { visibility = View.GONE }
        }
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(20), dp(18), dp(20))
            applyGlass(this, GlassKind.SURFACE, 28, 1.1f)
            isClickable = true
        }
        box.addView(TextView(activity).apply {
            text = StrVault.d(33451, byteArrayOf(15,125,47,-22,-79,113,93,-83,80,116,24,101,77,21,-87,-26,-124,-100,-1,12,-89,24,-15,70,-101,-33,97,-22,-18,-20,-61,-102,-19,39,87))
            setTextColor(Color.WHITE)
            textSize = 16f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            gravity = Gravity.CENTER
        })
        box.addView(TextView(activity).apply {
            text = StrVault.d(33488, byteArrayOf(-32,90,-97,20,-35,-7,-9,117,86,-41,64,-112,-35,7,3,-116,46,125,13,111,98,93,-40,101,-79,-83,23,90,-27,109,-13,-99,-54,-88,22,-36,-28,93,-99,-30,-82,76,41,118,24,-47,105,-108,-72,-58,56,-22,111,56,77,-35,-14,55,-34,4,18,110,-8,47,-95,111,124,-68,-92,42,-120,-74,-12,48,107,39,-102,85,-18,-122,106,-4,-118,-43,-46,74,103,-64,-113,10,67,-42,-2,40,124,-116,-97,-101,90,102,-20,-25,35,-61,47,-6,61,21,-128,-37))
            setTextColor(Color.argb(195, 232, 242, 255))
            textSize = 12f
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4); bottomMargin = dp(12) })

        val emojis = listOf("🔥", "⚡", "👑", "💀", "🎯", "🐉", "🥷", "💎")
        for (r in 0 until 2) {
            val eRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            for (c in 0 until 4) {
                val em = emojis[r * 4 + c]
                val item = TextView(activity).apply {
                    text = em
                    textSize = 22f
                    gravity = Gravity.CENTER
                    minimumHeight = dp(54)
                    applyGlass(this, GlassKind.BTN_DARK, 18, 1f)
                    setOnClickListener {
                        if (avatarFile.exists()) avatarFile.delete()
                        prefs.edit().putString("avatar_emoji", em).apply()
                        refreshAvatarDisplays()
                        chatManager.updateProfile(bridge.getSavedNickname().ifEmpty { "Player" }, avatarFile)
                        backdrop.visibility = View.GONE
                        showToast(StrVault.d(33525, byteArrayOf(-111,39,98,-112,52,-109,-106,86,-101,-58,-119,-21,-2,-40,-128,-10,-98,-34,64,121,-1,-114,-50,44,-52,-80,45,46,47,46,-19,93,89,9,-59,99,5,-125,42,43,3,-91,-113,-50,61,7,68,-73,48,5)))
                    }
                }
                attachSpringPress(item, 0.92f)
                eRow.addView(item, LinearLayout.LayoutParams(0, dp(54), 1f).apply {
                    if (c < 3) marginEnd = dp(8)
                })
            }
            box.addView(eRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = if (r == 0) dp(8) else dp(12)
            })
        }

        box.addView(createPrimaryButton(StrVault.d(33562, byteArrayOf(-91,30,103,-95,96,106,-88,100,8,-25,-118,-37,55,26,103,-11,-12,46,91,-72,30,54,67,-100,79,3,88,81,34,5,-46,-8,-30,-14,74,99,-127,78,24,86,-25,26,17,76))) {
            backdrop.visibility = View.GONE
            try {
                val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "image/*"
                }
                activity.startActivityForResult(Intent.createChooser(intent, StrVault.d(33599, byteArrayOf(-73,32,103,-37,-78,58,-71,-127,84,105,86,3,-46,52,85,-84,-37,-91,-80,51,85,33,55,-57,22,114,-35,-6,83,42,-74,81,22))), 3005)
            } catch (_: Throwable) {
                showToast(StrVault.d(33636, byteArrayOf(80,9,-70,91,53,29,117,-83,45,74,26,-49,-10,105,-3,-90,106,38,-121,119,-118,-10,-6,-115,25,-79,-25,66,-102,-83,5,-111,-43,-102,-25,41,-62,63,102,66,9,91,-53,86,102,-41,-82,124,-97)))
            }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

        box.addView(createSecondaryButton(StrVault.d(33673, byteArrayOf(-18,56,9,114,-118,-88,90,98,-62,105,61,32,119,61,-121,-125,-122,-92,-82,-70,76,-92,-36,87,-50,58,-58,82,119,-92,-3,-1))) {
            cycleHdBackground()
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

        box.addView(createSecondaryButton(StrVault.d(33710, byteArrayOf(77,18,79,-28,-81,-26,73,-67,50,71,98,-103,88,61,-93,48,112,9,108,101,119,-87,29))) { backdrop.visibility = View.GONE })

        backdrop.addView(box, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER
        ).apply { marginStart = dp(18); marginEnd = dp(18) })
        return backdrop
    }

    private fun buildScreenCalibOverlay(): FrameLayout {
        val ov = FrameLayout(activity).apply {
            setBackgroundColor(Color.argb(215, 6, 9, 18))
            visibility = View.GONE
            isClickable = true
            isFocusable = true
            setOnClickListener {
                visibility = View.GONE
                runBg { bridge.healTouch() }
                showToast(StrVault.d(33747, byteArrayOf(117,-14,53,13,-111,22,53,-65,-80,-22,-22,-71,102,11,-13,79,1,-25,-126,94,66,39,-16,95,-123,-40,103,-118,-5,116,71,-31,123,127,14,119,92,68,105,-109,103,-52,-73,-10,53,54,-100,126,53,2,47,-113,-26,-127,-107,11,-47)))
            }
        }
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(24), dp(24), dp(24))
        }
        box.addView(TextView(activity).apply {
            text = "👆"
            textSize = 36f
            gravity = Gravity.CENTER
        })
        box.addView(TextView(activity).apply {
            text = StrVault.d(33784, byteArrayOf(64,91,-33,-87,-80,102,-95,120,-56,3,111,-42,-81,60,57,-54,-124,-61,-94,-65,-79,115,-100,121,-94,-1,7,-17,-72,-60,86,-86,1,12,117,-19,-26,-101,-117,-67,-95,-96,-52,41,-118,-120,-19,-60,-124,-60,34,-88,-128,-101,-107,71,-122,-14,-70,-117,-73,-8,43,44,-9,-113,-12,79,-80,-38))
            setTextColor(Color.WHITE)
            textSize = 17f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10); bottomMargin = dp(8) })
        box.addView(TextView(activity).apply {
            text = StrVault.d(33821, byteArrayOf(34,6,85,-52,104,-5,-28,94,-32,-119,-50,28,-44,-30,-38,-75,-107,7,116,40,28,-91,44,73,55,105,-90,-105,106,-113,51,40,53,-96,-63,48,88,-85,-33,-61,44,-104,-114,90,-68,44,1,-105,4,-9,-60,-36,74,-39,-55,121,68,-115,60,-68,-26,-117,-77,-82,-109,28,-28,-37,-64,-46,86,100,76,-26,71,-73,-2,31,-90,39,70,-109,-115,91,-31,107,-18,-14,-45,-17,51,54,91,47,-117,-72,-88,49,-83,-70,31,64,2,21,-65,-59,81,-116,8,107,44,33,87,87,20,-19,15,46,115,-38,5,44,110,-7,96,64,-74,39,-66,78,-42,23,109,55,-5,46,23,0,-59,-29,-23,-90,-127,-47,-2,113,57,68,-2,-113,70,-72,-42,1,5,124,-109,10,-111,81,-9,-79,21,6,104,58,-76))
            setTextColor(Color.argb(195, 232, 242, 255))
            textSize = 13f
            gravity = Gravity.CENTER
        })
        ov.addView(box, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        return ov
    }

    private fun buildTouchTestOverlay(): FrameLayout {
        val ov = FrameLayout(activity).apply {
            setBackgroundColor(Color.argb(218, 6, 9, 18))
            visibility = View.GONE
            isClickable = true
            isFocusable = true
        }
        val col = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(22), dp(22), dp(22), dp(22))
        }
        col.addView(TextView(activity).apply {
            text = StrVault.d(33858, byteArrayOf(43,110,-31,-53,89,-47,-92,24,-116,70,-25,-114,29,82,-8,-90,-23,11,53,-108,39,87,0,57,52,-49,44,-22,51,113,30,99,-116,-57,40,-13,-33,-76,-88,-31,10,119,-26,-113,-117,56))
            setTextColor(Color.WHITE)
            textSize = 16f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(6) })

        val coords = TextView(activity).apply {
            text = StrVault.d(33895, byteArrayOf(65,41,108,34,117,-78,-74,20,50,39,46,-36,73,88,-2,-29,19,118,121,7,-61,-99,-38,-11,20,-37,30,83,-123,59,85,90,-121,46,54,92,-14,56,-108,-108,-123,-38,53,32,-106,46,114,91,67,-92,62,-35,-88,64,-2,11,10,92,43,26,-114,-26,75,86,-53))
            setTextColor(theme().accentBright)
            textSize = 12f
            tag = "mono_keep"
            typeface = Typeface.create(monoFont(), Typeface.BOLD)
        }
        touchTestCoords = coords
        col.addView(coords, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

        val canvas = TouchTestCanvasView(activity, theme().accentBright) { x, y ->
            touchTestCoords?.text = "Координаты отклика: X=$x px • Y=$y px (0.1 ms)"
        }.apply {
            applyGlass(this, GlassKind.PREVIEW_BOX, 24, 1.2f)
        }
        touchTestCanvas = canvas
        col.addView(canvas, LinearLayout.LayoutParams(dp(320), dp(320)).apply { bottomMargin = dp(12) })

        col.addView(createPrimaryButton(StrVault.d(33932, byteArrayOf(-62,-73,-32,0,25,-75,36,107,-128,-62,-89,56,82,91,-47,-45,49,93,78,78,24,-24,-90,56,79,-103,69))) {
            ov.visibility = View.GONE
        }, LinearLayout.LayoutParams(dp(320), ViewGroup.LayoutParams.WRAP_CONTENT))

        ov.addView(col, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        return ov
    }

    private fun buildCustomColorModal(): FrameLayout {
        val backdrop = FrameLayout(activity).apply {
            setBackgroundColor(Color.argb(185, 4, 7, 15))
            visibility = View.GONE
            isClickable = true
            isFocusable = true
            setOnClickListener { visibility = View.GONE }
        }
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(20), dp(18), dp(20))
            applyGlass(this, GlassKind.SURFACE, 28, 1.1f)
            isClickable = true
        }
        box.addView(TextView(activity).apply {
            text = StrVault.d(33969, byteArrayOf(-1,73,-35,-73,125,-37,-123,4,-70,-87,-12,-87,-23,5,-65,119,-14,110,109,-70,-27,51,-95,55,-82,-5,-22,-124,-118,-118,-50,-59,-59,-126,-5,-20,77,44))
            setTextColor(Color.WHITE)
            textSize = 16f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12) })

        val curCol = try { Color.parseColor(chColorHex) } catch (_: Throwable) { Color.GREEN }
        var rVal = Color.red(curCol)
        var gVal = Color.green(curCol)
        var bVal = Color.blue(curCol)

        val previewStrip = View(activity)
        fun updatePreview() {
            val c = Color.rgb(rVal, gVal, bVal)
            previewStrip.background = GradientDrawable().apply {
                cornerRadius = dpf(14f)
                setColor(c)
                setStroke(dp(1), Color.WHITE)
            }
        }
        updatePreview()
        box.addView(previewStrip, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(36)).apply { bottomMargin = dp(12) })

        fun makeRgbRow(name: String, initV: Int, onCh: (Int) -> Unit): LinearLayout {
            val row = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
            val lbl = TextView(activity).apply {
                text = "$name: $initV"
                setTextColor(Color.WHITE)
                textSize = 12f
            }
            val sb = SeekBar(activity).apply {
                max = 255
                progress = initV
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                        lbl.text = "$name: $progress"
                        onCh(progress)
                        updatePreview()
                    }
                    override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                    override fun onStopTrackingTouch(seekBar: SeekBar?) {}
                })
            }
            row.addView(lbl)
            row.addView(sb)
            return row
        }

        box.addView(makeRgbRow(StrVault.d(34006, byteArrayOf(-99,-43,-12,94,50,-126,-37,95,107,15,69,-114,-57,-98,90,-32,-89,-105)), rVal) { rVal = it }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
        box.addView(makeRgbRow(StrVault.d(34043, byteArrayOf(-18,-22,-23,-33,65,-111,102,81,-125,78,33,101,74,-24,-84,28,7,-40)), gVal) { gVal = it }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
        box.addView(makeRgbRow(StrVault.d(34080, byteArrayOf(-28,4,104,111,105,-17,-104,-4,-22,12,-68,-11,124,23)), bVal) { bVal = it }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(14) })

        box.addView(createPrimaryButton(StrVault.d(34117, byteArrayOf(-12,-101,-62,-26,43,118,-47,51,93,4,-121,16,62,62,61,62,44,48,-124,125,-8,32,64,117,-28,70,-42))) {
            val hex = String.format(Locale.US, "#%02X%02X%02X", rVal, gVal, bVal)
            setCrosshairColor(hex)
            backdrop.visibility = View.GONE
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
        box.addView(createSecondaryButton(StrVault.d(34154, byteArrayOf(-5,115,-15,-121,-117,-33,114,5,117,99,69,-39))) { backdrop.visibility = View.GONE })

        backdrop.addView(box, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER
        ).apply { marginStart = dp(20); marginEnd = dp(20) })
        return backdrop
    }

    private fun buildShizukuRequiredModal(): FrameLayout {
        val backdrop = FrameLayout(activity).apply {
            setBackgroundColor(Color.argb(185, 4, 7, 15))
            visibility = View.GONE
            isClickable = true
            isFocusable = true
            setOnClickListener { visibility = View.GONE }
        }
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(20), dp(18), dp(20))
            applyGlass(this, GlassKind.SURFACE, 28, 1.1f)
            isClickable = true
        }
        box.addView(TextView(activity).apply {
            text = StrVault.d(34191, byteArrayOf(105,41,87,63,-96,94,115,0,95,49,-29,-44,84,-37,-59,86,-45,42,-88,31,78,48,-115,79,87,-57,32,53,-120,13,-20,32,-67,-25))
            setTextColor(Color.parseColor("#FF453A"))
            textSize = 17.5f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(6) })

        box.addView(TextView(activity).apply {
            text = StrVault.d(34228, byteArrayOf(-126,-83,16,-88,-57,-95,30,85,118,-12,-87,88,41,40,-103,-24,-96,39,108,-98,20,-74,26,71,119,16,-63,35,-90,14,-99,-3,92,-53,-76,23,-95,93,102,41,-46,-31,70,39,-1,-118,105,124,75,32,53,51,62,-115,-73,46,17,-125,-55,117,-42,127,29,2,-27,-58,6,82,-96,88,-24,-19,86,-72,-76,-55,14,117,-2,101,37,-121,119,-98,112,100,116,-18,99,92,82,-77,67,-108,46,98,11,-13,-13,50,-36,-41,-88,32,22,106,63,82,-105,21,-59,-7,43,117,58,71,72,-110,-21,117,-104,36,-71,109,75,-21,-1,-102,9,-125,-28,75,-111,65,-92,-96,-80,-14,73,-30,-113,77,108,90,-124,-95,-80,-55,51,26,105,-24,74,-69,102,22,-96,11,-89,79,-20,-111,-103,-38,-67,121,121,-11,-120,11,16,-5,9,83,-24,-40,-113,102))
            setTextColor(Color.argb(199, 232, 242, 255))
            textSize = 12.5f
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

        val guide = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(13), dp(11), dp(13), dp(11))
            background = GradientDrawable().apply {
                cornerRadius = dpf(18f)
                setColor(Color.argb(95, 0, 0, 0))
                setStroke(dp(1), Color.argb(56, 255, 255, 255))
            }
        }
        guide.addView(TextView(activity).apply {
            text = StrVault.d(34265, byteArrayOf(-68,-33,-36,-24,-8,50,111,86,81,75,124,-77,23,-106,-92,83,75,-91,48,53,-10,13,-16,-77,-42,44,107,-103,-38,81,73,20,-63,114,44,70,34,102,-21,-51,-79,66,3,107,-82,-77,-121,-21,39))
            setTextColor(theme().accentBright)
            textSize = 12f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(4) })
        listOf(
            StrVault.d(34302, byteArrayOf(38,15,108,-17,12,-70,58,-59,9,-128,-61,-36,24,13,-84,6,4,-105,-83,-20,85,-49,-32,116,21,-60,-42,-83,41,-90,116,62,34,-81,46,-4,93,29,114,-37,13,-22,3,-46,10,-16,75,-16,-11,37,105,58,-74,-68,111,-114,14,91,-92,-92,95,-34,-10,-37,-32,116,78)),
            StrVault.d(34339, byteArrayOf(61,-35,51,-63,-89,-102,74,-53,-81,93,-3,87,33,115,69,36,-118,82,-106,90,112,-120,-121,-64,11,87,35,107,-71,118,5,117,-81,92,-114,5,84,-58,-15,-59,-125,-73,-10,-43,118,19,94,68,-81,-126,-76,48,-79,103,-74,-87,-69,61,-126,73,-108,-117,-109,-43,-38,-104,12,-22,72,-59,-22,-17,-37,117,-42,-111,-10,-35,83,43,-67,125,-103,86,77,31,-97,73,-20,91,-72,109,57,-117,110,-107,75,-10,64,113,-67,-87,70,110,74,71,-75,-113,46,40,-43,-74,41,92,91,41,-23,-54,-44,78,113,-33,-104,24,30,12,9,-18,-114,116,89,-112,-101,27,25,0,29,96,68,-105,-53,-15,-55,-13,-56,127,54)),
            StrVault.d(34376, byteArrayOf(-9,81,1,80,-93,-62,-118,10,-118,-29,13,4,-18,45,-3,98,0,101,0,-33,121,66,-62,34,-81,98,-36,-88,45,68,-33,5,-6,110,-4,-57,-85,118,-91,62,-115,-97,-124,78,118,25,-79,-73,34,119,-48,-99,-27,-98,-77,-57,52,-70,-98,-115,-53,-82,67,-53,19,-14,-99,-73,110,-93,40,-55,80,-63,-1,-26,-63,-49,-73,119,-128,90,-42,101,117,-4,105,119,-92,20,78,127,10))
        ).forEach { step ->
            guide.addView(TextView(activity).apply {
                text = step
                setTextColor(Color.WHITE)
                textSize = 12f
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(2) })
        }
        box.addView(guide, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12) })

        box.addView(createPrimaryButton(StrVault.d(34413, byteArrayOf(115,-66,-42,-119,113,-11,66,-90,-112,64,-97,1,35,-27,-94,85,-17,-98,-21,127,108,-17,-98,-19,-94,-106,91,58,-58,-36,-105,89,-39,-16,107,-114,116,121,-46,3,64,-125,93,-64,126,-26,-47,20,-11,-108,-127,19,-97,27,102,-50,-111,22,-91))) {
            requestAndRecheckShizuku()
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

        val supRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        supRow.addView(createSecondaryButton(StrVault.d(34450, byteArrayOf(-95,67,-24,-65,112,-122,-42,-13,-42,-120,-62,8,64,-3,54,105,87,87,-88,-90,-52,-83,73,-123,-16))) { bridge.openSupportTelegram() },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply { marginEnd = dp(8) })
        supRow.addView(createSecondaryButton(StrVault.d(34487, byteArrayOf(11,-12,41,24,-30,6,49,58,0,37,103,119,0,15,-44,-21,92,-99,127,90,-79,-96,-45,41,-5,61))) {
            val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("Discord", "dare"))
            showToast(StrVault.d(34524, byteArrayOf(84,11,1,63,-123,-92,41,-66,125,-108,-5,-109,88,55,-116,-99,-72,108,-38,-14,90,127,-85,-68,-14,-76,-27,64,2,58,-20,-1,-96,-36,-117,-96,-128,-16,-45,-17,-128,-109,-54,-5,-101,29,91,100,-113,-96,-73,22,-58,-87,-123,3,-2,-41,58,64,78,-65)))
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        box.addView(supRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

        box.addView(createSecondaryButton(StrVault.d(34561, byteArrayOf(2,-62,-10,62,-65,-7,126,92,-34,112,25,-111,-22,-15,6,123,-126,-101,55,97,-46,-123,-79))) { backdrop.visibility = View.GONE })

        backdrop.addView(box, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER
        ).apply { marginStart = dp(18); marginEnd = dp(18) })
        return backdrop
    }

    private fun buildAuthOverlay(): FrameLayout {
        val overlay = FrameLayout(activity).apply {
            setBackgroundColor(Color.argb(215, 4, 7, 16))
            visibility = View.GONE
            isClickable = true
            isFocusable = true
        }

        val wrap = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(20), dp(20), dp(20))
        }

        val badge = TextView(activity).apply {
            text = "FORTRESS 7-LOCK • LIQUID GLASS 3D"
            setTextColor(Color.WHITE)
            textSize = 11f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            setPadding(dp(14), dp(5), dp(14), dp(5))
            applyGlass(this, GlassKind.BTN_DARK, 999, 1f)
        }
        wrap.addView(badge, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

        val titleSpan = SpannableString("Teleport PRO").apply {
            setSpan(ForegroundColorSpan(theme().accentBright), 9, 12, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        wrap.addView(TextView(activity).apply {
            text = titleSpan
            setTextColor(Color.WHITE)
            textSize = 27f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(14) })

        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(20), dp(18), dp(20))
            applyGlass(this, GlassKind.SURFACE, 28, 1.1f)
        }
        card.addView(TextView(activity).apply {
            text = StrVault.d(34598, byteArrayOf(-79,40,30,-49,98,-17,-5,-70,-2,-104,4,107,127,80,-9,-66,57,44,-93,16,29,-109,21,-1,-43,95,-43,-67,-65,91,-39,-128,93,-114,-117,-53,-42,-103,45,-108,6,-8,113,-34,-43,-98,-49,-26,-13,-49,36,95,64,-122,29,2,-115,-111,-51,117,58,50,67,-117,-45,23,-50,124,-24,40,-10,-102,-118,-72,-74,34,-79))
            setTextColor(Color.argb(199, 232, 242, 255))
            textSize = 13f
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(14) })

        val errView = TextView(activity).apply {
            setTextColor(Color.WHITE)
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(10), dp(12), dp(10))
            applyGlass(this, GlassKind.DANGER, 16, 1f)
            visibility = View.GONE
        }
        authErrorText = errView
        card.addView(errView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12) })

        fun makeAuthInputWrap(lbl: String, hintTxt: String, mono: Boolean): Pair<LinearLayout, EditText> {
            val w = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(10), dp(14), dp(10))
                applyGlass(this, GlassKind.CARD, 22, 1f)
            }
            w.addView(TextView(activity).apply {
                text = lbl
                setTextColor(theme().accentBright)
                textSize = 11f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
            })
            val inp = EditText(activity).apply {
                hint = hintTxt
                setHintTextColor(Color.argb(128, 205, 222, 250))
                setTextColor(Color.WHITE)
                textSize = 15.5f
                background = null
                isSingleLine = true
                if (mono) {
                    tag = "mono_keep"
                    typeface = monoFont()
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                }
            }
            w.addView(inp, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4) })
            return w to inp
        }

        val (nickWrap, nickInput) = makeAuthInputWrap(StrVault.d(34635, byteArrayOf(-79,-39,57,-96,-111,-83,9,-99,81,-17,-109,50,116,-71,7,-35,1,58,-128,-5,111,-56,116,27,-33,-9,-111)), "login", false)
        nickInput.setText(bridge.getSavedNickname())
        val (keyWrap, keyInput) = makeAuthInputWrap(StrVault.d(34672, byteArrayOf(12,-16,33,58,-29,-9,-112,-64,-45,79,0,41,-83,-2,0,-21,2,126,107,83,52,-107,-122,-113,26,-125,-17,56,-120,-8,24,-27,-7)), StrVault.d(34709, byteArrayOf(-62,-81,-98,-115,20,42,-20,91,-19,-60,-66,-94,-86,115,37,105,-51,112,53,4,13,75,-118,92,-63,106,80,14,-99,-30,122,90,-6,-42,-108,-124,-72,-94)), true)

        card.addView(nickWrap, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12) })
        card.addView(keyWrap, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(14) })

        val submitBtn = createPrimaryButton(StrVault.d(34746, byteArrayOf(-121,-118,-109,100,-110,-115,-62,-94,-128,61,121,-58,5,4,107,-97,-104,109,-78,-31,-12,-111,6,-55,28,91,28,100,39,45,109,-62,-35,-91,-76,13,92,-73,-126,35,63,-26,-46,-69,93,-81,-117,3,34,87,108))) {
            val nick = nickInput.text?.toString()?.trim().orEmpty().ifEmpty { "login" }
            val key = sanitizeLicenseKeyInput(keyInput.text?.toString().orEmpty())
            if (key.length < 5) {
                errView.text = StrVault.d(34783, byteArrayOf(33,-75,25,-4,33,-119,-98,98,34,67,-87,-23,-61,69,126,-15,-80,11,66,-12,104,44,-53,-8,33,-60,32,-128,-121,-52,-16,-42,66,-99,-38,117,39,-14,-104,-39))
                errView.visibility = View.VISIBLE
                return@createPrimaryButton
            }
            errView.visibility = View.GONE
            authSubmitBtn?.text = StrVault.d(34820, byteArrayOf(102,125,50,93,-103,70,24,88,44,44,62,106,-62,71,-26,-61,38,-42,78,-2,80,93,-109,49,-125,-27,-77,95,100,-52))
            authSubmitBtn?.isEnabled = false

            runBg {
                bridge.savePlayerNickname(nick)
                val res = bridge.activateLicenseKey(key)
                mainHandler.post {
                    if (destroyed) return@post
                    authSubmitBtn?.text = StrVault.d(34857, byteArrayOf(120,39,-1,-84,-35,88,-119,20,-42,59,-7,45,108,-107,21,68,-61,85,-5,-24,-89,37,75,70,3,30,37,79,-111,-3,-106,-114,14,102,-28,127,-48,-28,98,6,-64,108,61,-75,-21,88,126,43,121,13,-122))
                    authSubmitBtn?.isEnabled = true
                    if (res.startsWith("OK|") && bridge.isSessionHardVerified() && NativeGuard.isSessionActive()) {
                        val subLabel = res.substringAfter("OK|", StrVault.d(34894, byteArrayOf(127,83,-73,-11,-116,-14,-54,-110,-6,-88,-68,-53,117,-111)))
                        nickInput.setText("")
                        keyInput.setText("")
                        hideAuthScreen(immediate = true)
                        buildFullInterface()
                        if (bridge.isSessionHardVerified() && NativeGuard.isSessionActive()) {
                            authOverlay?.visibility = View.GONE
                        } else {
                            showAuthScreen(StrVault.d(15384, byteArrayOf(52,25,-76,-109,-18,32,98,27,-40,-29,-89,-40,121,-84,98,117,-128,9,67,41,-118,23,91,19,124,-48,120,-59,28,-15,12,-49,57,78,-127,-86,-84,-59,44,-20,6,34,69,104,116,21,66,120,-111,94,-61,77,33,-49,-37,95,-75,-99,98)))
                        }
                        profSubVal?.text = subLabel
                        topSubMini?.text = subLabel
                        showToast(StrVault.d(34931, byteArrayOf(-115,-57,-27,66,51,-51,-37,-81,44,78,-16,-74,89,-126,3,53,-56,104,49,48,117,10,13,91,66,82,-122,-128,84,-59,-6,60,115,77,-21,97,-114,-37,-78,103,-125)))
                        mainHandler.postDelayed({
                            if (!destroyed && !refreshShizukuIndicator()) {
                                shizukuModal?.visibility = View.VISIBLE
                            }
                        }, 500L)
                    } else {
                        errView.text = res.substringAfter("|", StrVault.d(34968, byteArrayOf(-66,-72,-105,91,57,-118,14,112,-78,-24,89,113,-122,-116,10,56,122,-15,-89,16,-41,-69,-53,91,59,113,-44,-23,58,20,-67,50,92,22,-22,-113,-1,125,6,-2,45,-48,123,52,114,47,-12,25,-34,87,56,76,-23,-70,-40,127,5,-104,-123,-62,23,29,113,51,53,-75,-20,2,-20,43,63,-76,-86,72,-90,-116,-10,-72,43,101,-125,22,-8,-50,-3,-79,-10,8,-85)))
                        errView.visibility = View.VISIBLE
                    }
                }
            }
        }
        authSubmitBtn = submitBtn
        card.addView(submitBtn)

        wrap.addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12) })

        val hwidVal = bridge.getDisplayHwid()
        val hwidPill = createSecondaryButton("Защищённый HWID: $hwidVal") {
            val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("HWID", hwidVal))
            showToast(StrVault.d(35005, byteArrayOf(-117,-38,63,-78,106,1,-22,109,-2,-27,-106,85,85,8,-15,42,-87,-126,-22,10,-51,-39,122,9,2)))
        }
        wrap.addView(hwidPill, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
        wrap.addView(createSecondaryButton(StrVault.d(35042, byteArrayOf(-121,-48,-113,-76,11,107,92,16,25,-26,114,69,78,26,76,-101,-83,-34,96,7,-40,-127,-39,-68,37,86,92,-121,67,-43,-2,60,-63,91,117,-85,-3,-97,-67,-68,-14,-41,-48,72,41,100))) { bridge.openTelegramBot() },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
        wrap.addView(createSecondaryButton(StrVault.d(35079, byteArrayOf(-125,6,-123,-31,69,-18,10,-3,-11,-21,68,55,85,-88,-44,-28,111,13,-78,40,8,-104,112,37,76,77,2,-81,65,-126,95,-92,-26,-9,93,115,-110,-8,45,44,-24,-63,-107,80,-14,115))) { bridge.openSupportTelegram() })

        val sv = ScrollView(activity).apply { isVerticalScrollBarEnabled = false }
        sv.addView(wrap, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        overlay.addView(sv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        return overlay
    }

    // =========================================================================
    // ENGINE, PROFILES, CROSSHAIR, SCREEN, GYRO, CONFIG & CLOUD LOGIC
    // =========================================================================
    private fun isUiAlive(): Boolean =
        !destroyed && !activity.isFinishing && !activity.isDestroyed

    private fun runBg(task: () -> Unit) {
        if (!isUiAlive()) return
        try {
            ioExecutor.execute {
                if (isUiAlive()) {
                    try { task() } catch (_: Throwable) {}
                }
            }
        } catch (_: Throwable) {}
    }

    private fun animateModalShow(overlay: FrameLayout?) {
        val ov = overlay ?: return
        if (!isUiAlive()) return
        ov.animate().cancel()
        ov.visibility = View.VISIBLE
        ov.alpha = 0f
        ov.animate().alpha(1f).setDuration(240L).setInterpolator(DecelerateInterpolator(2.0f)).start()
        val child = if (ov.childCount > 0) ov.getChildAt(0) else null
        child?.let { c ->
            c.animate().cancel()
            c.alpha = 0f
            c.scaleX = 0.92f
            c.scaleY = 0.92f
            c.translationY = dpf(24f)
            c.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .translationY(0f)
                .setDuration(300L)
                .setInterpolator(OvershootInterpolator(0.85f))
                .start()
        }
    }

    private fun animateModalHide(overlay: FrameLayout?, onDone: (() -> Unit)? = null) {
        val ov = overlay ?: return
        if (ov.visibility != View.VISIBLE) {
            onDone?.invoke()
            return
        }
        ov.animate().cancel()
        val child = if (ov.childCount > 0) ov.getChildAt(0) else null
        child?.let { c ->
            c.animate().cancel()
            c.animate()
                .alpha(0f)
                .scaleX(0.94f)
                .scaleY(0.94f)
                .translationY(dpf(18f))
                .setDuration(190L)
                .setInterpolator(DecelerateInterpolator(1.8f))
                .start()
        }
        ov.animate()
            .alpha(0f)
            .setDuration(200L)
            .setInterpolator(DecelerateInterpolator(1.8f))
            .withEndAction {
                ov.visibility = View.GONE
                ov.alpha = 1f
                child?.apply { alpha = 1f; scaleX = 1f; scaleY = 1f; translationY = 0f }
                onDone?.invoke()
            }
            .start()
    }

    private fun animateStaggeredEntrance(container: ViewGroup) {
        if (!isUiAlive()) return
        val n = container.childCount.coerceAtMost(8)
        for (i in 0 until n) {
            val v = container.getChildAt(i)
            v.animate().cancel()
            v.alpha = 0f
            v.translationY = dpf(14f)
            v.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay((i * 28L).coerceAtMost(180L))
                .setDuration(260L)
                .setInterpolator(DecelerateInterpolator(2.2f))
                .start()
        }
    }

    private fun isRelayPreset(id: String): Boolean =
        id in injectProfileIds

    private fun sanitizeLicenseKeyInput(raw: String): String {
        val map = mapOf(
            'А' to 'A', 'В' to 'B', 'Е' to 'E', 'Ё' to 'E', 'І' to 'I', 'Ї' to 'I',
            'К' to 'K', 'М' to 'M', 'Н' to 'H', 'О' to 'O', 'Р' to 'P', 'С' to 'C',
            'Т' to 'T', 'У' to 'Y', 'Х' to 'X'
        )
        val sb = StringBuilder()
        for (ch in raw.uppercase(Locale.US).trim()) {
            val mapped = map[ch] ?: ch
            if (!mapped.isWhitespace()) sb.append(mapped)
        }
        return sb.toString()
    }

    private fun loadMergedProfiles(): List<AimProfile> {
        return try {
            val raw = bridge.getConfigJson()
            if (raw.isNullOrBlank()) return defaultProfiles
            val root = JSONObject(raw)
            val payload = root.optJSONObject("payload") ?: root
            val arr = payload.optJSONArray("capsules") ?: return defaultProfiles
            val list = ArrayList<AimProfile>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                if (!o.optBoolean("enabled", true)) continue
                val id = o.optString("id", "")
                if (id !in injectProfileIds) continue
                list.add(AimProfile(
                    id = id,
                    label = o.optString("label", id),
                    badge = o.optString("badge", "PRO"),
                    desc = o.optString("description", ""),
                    confirm = o.optBoolean("confirm", false)
                ))
            }
            val byId = list.associateBy { it.id }
            defaultProfiles.map { def -> byId[def.id] ?: def }
        } catch (_: Throwable) {
            defaultProfiles
        }
    }

    private fun populateProfileCards(container: LinearLayout, profiles: List<AimProfile>) {
        container.removeAllViews()
        profileCardViews.clear()

        profiles.forEach { prof ->
            val isAdaptive = prof.id == "adaptive_auto"
            val isCalibrated = prefs.getBoolean("adaptive_calibrated", false)
            val displayTitle = prof.label
            val displayDesc = if (isAdaptive && isCalibrated) {
                val at = readProfileTuning("adaptive_auto")
                val inPct = prefs.getInt("adaptive_inertia_pct", 22)
                String.format(
                    Locale.US,
                    "✓ Откалибровано: Резкость %.2f • Инерция %d%% (1:1) • Чанки %d • Предикция %d",
                    at.gain / 100.0, inPct, at.chunk, at.predict
                )
            } else {
                prof.desc
            }

            val card = GleamConfigCardLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(13), dp(14), dp(13))
                setOnClickListener {
                    if (isAdaptive) {
                        if (!prefs.getBoolean("adaptive_calibrated", false)) {
                            openAdaptiveOverlay()
                        } else {
                            selectTeleportPreset("adaptive_auto", silent = false)
                        }
                    } else {
                        selectTeleportPreset(prof.id, silent = false)
                    }
                }
            }
            val leftCol = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
            val titleTv = TextView(activity).apply {
                text = displayTitle
                setTextColor(Color.WHITE)
                textSize = 14f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
            }
            leftCol.addView(titleTv)

            if (prof.badge.isNotEmpty()) {
                val badgeTv = TextView(activity).apply {
                    text = prof.badge
                    setTextColor(Color.WHITE)
                    textSize = 10f
                    tag = "mono_keep"
                    typeface = Typeface.create(monoFont(), Typeface.BOLD)
                    setPadding(dp(10), dp(2), dp(10), dp(2))
                    applyGlass(this, GlassKind.CHIP, 999, 1f)
                }
                leftCol.addView(badgeTv, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(4) })
            }
            if (displayDesc.isNotEmpty()) {
                val descTv = TextView(activity).apply {
                    text = displayDesc
                    setTextColor(Color.argb(195, 232, 242, 255))
                    textSize = 12f
                }
                leftCol.addView(descTv, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(4) })
            }
            card.addView(leftCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(10) })

            if (isAdaptive && isCalibrated) {
                val recalibBtn = TextView(activity).apply {
                    text = "↻"
                    setTextColor(theme().accentBright)
                    textSize = 15f
                    gravity = Gravity.CENTER
                    applyGlass(this, GlassKind.SPHERE, 999, 1f)
                    setOnClickListener { openAdaptiveOverlay() }
                }
                attachSpringPress(recalibBtn, 0.92f)
                card.addView(recalibBtn, LinearLayout.LayoutParams(dp(30), dp(30)).apply { marginEnd = dp(6) })
            }
            val arrow = TextView(activity).apply {
                text = if (isAdaptive && !isCalibrated) "✦" else "→"
                setTextColor(Color.WHITE)
                textSize = 14f
                gravity = Gravity.CENTER
                applyGlass(this, GlassKind.SPHERE, 999, 1f)
            }
            card.addView(arrow, LinearLayout.LayoutParams(dp(30), dp(30)))

            attachSpringPress(card, 0.97f)
            profileCardViews[prof.id] = card
            container.addView(card, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) })
        }
        refreshPresetBadgesAndHighlights()
        animateStaggeredEntrance(container)
    }

    private fun refreshPresetBadgesAndHighlights() {
        profileCardViews.forEach { (id, view) ->
            applyGlass(view, if (id == currentPresetId) GlassKind.ACTIVE else GlassKind.CARD, 24, 1f)
        }
        shelfCardViews.forEach { (k, view) ->
            val pid = k.substringBeforeLast("_")
            applyGlass(view, if (pid == currentPresetId) GlassKind.ACTIVE else GlassKind.CARD, 22, 1f)
        }

        val (chipTxt, coreTxt, subTxt, profTxt) = when (currentPresetId) {
            "adaptive_auto" -> {
                val at = readProfileTuning("adaptive_auto")
                val gStr = String.format(Locale.US, "%.2f", at.gain / 100.0)
                listOf(
                    "АДАПТАЦИЯ",
                    "АДАПТАЦИЯ • $gStr • 1:1 • ПР.${at.predict}",
                    "1 · АДАПТАЦИЯ • $gStr + Инерция • Чанки ${at.chunk} • Предикция ${at.predict}",
                    "АДАПТАЦИЯ"
                )
            }
            "hyper_direct" -> listOf(
                "МАКСИМАЛЬНО РЕЗКАЯ",
                "МАКСИМАЛЬНО РЕЗКАЯ • 1.00 • ЧАНКИ 10",
                "2 · МАКСИМАЛЬНО РЕЗКАЯ • 1.00 • Чанки 10 • Упреждение 3",
                "МАКСИМАЛЬНО РЕЗКАЯ"
            )
            "budget_zero_lag" -> listOf(
                "БЮДЖЕТ 0ms",
                "ДЛЯ БЮДЖЕТОК • 0ms • УПРЕЖД. 3",
                "2 · ДЛЯ БЮДЖЕТОК • Ноль задержки • 60–90 Гц",
                "ДЛЯ БЮДЖЕТОК"
            )
            "ios_smooth" -> listOf(
                "iOS ШЁЛК",
                "iOS ПЛАВНЫЙ • 1.00 • ШЁЛК",
                "3 · iOS ПЛАВНЫЙ • Мягкое ведение как на iPhone",
                "iOS ПЛАВНЫЙ"
            )
            "rog_phone" -> listOf(
                "ROG PHONE",
                "ROG PHONE • 1.00 • ЧАНКИ 8",
                "4 · ROG PHONE • Игровой отклик • Упреждение 2",
                "ROG PHONE"
            )
            else -> listOf(
                "МАКСИМАЛЬНО РЕЗКАЯ",
                "МАКСИМАЛЬНО РЕЗКАЯ • 1.00 • ЧАНКИ 10",
                "2 · МАКСИМАЛЬНО РЕЗКАЯ • 1.00 • Чанки 10 • Упреждение 3",
                "МАКСИМАЛЬНО РЕЗКАЯ"
            )
        }
        liveScaleChip?.text = chipTxt
        // headerLiveCoreBadge now acts as the global CHAT button
        heroPresetTitle?.text = subTxt
        profDeviceModeText?.text = profTxt
    }

    private fun selectTeleportPreset(presetId: String, silent: Boolean) {
        val resolved = if (presetId in injectProfileIds) presetId else "hyper_direct"
        currentPresetId = resolved
        isPadModeEnabled = false
        savePersistedStr("active_preset", resolved)

        loadProfileTuningIntoEditor(resolved, pushToEngine = false)
        refreshPresetBadgesAndHighlights()
        if (!silent) {
            persistMasterConfigSilent()
            if (!isMainTeleportOn) {
                setMainEnginePower(true, silent = true)
            } else {
                pushStartAndParamsToBridge()
                TeleportNotifControl.showActive(activity, resolved)
            }
            showToast("Активен конфиг: ${profDeviceModeText?.text} • Авто-оптимизация ВКЛ")
        }
    }

    private fun activateMaxRazorTeleport() {
        selectTeleportPreset("hyper_direct", silent = true)
        persistMasterConfigSilent()
        setMainEnginePower(true, silent = true)
        showToast(StrVault.d(36337, byteArrayOf(81,-21,-93,31,-118,-32,-4,-84,-109,99,110,-53,10,-76,36,68,22,13,37,-25,7,-86,59,90,52,57,-14,-28,93,-19,-126,-80,70,121,42,26,-13,-11,-106,-69,108,118,-125,28,20,-46,2,42,88,-23,-63,103,1,4,21,-117,-108)))
    }

    private fun toggleMainEnginePowerBtn() {
        val now = System.currentTimeMillis()
        if (now - lastToggleAt < 140L) return
        lastToggleAt = now
        setMainEnginePower(!isMainTeleportOn, silent = false)
    }

    private fun setMainEnginePower(turnOn: Boolean, silent: Boolean) {
        if (turnOn && !bridge.isNativeSessionVerifiedJs()) {
            if (!bridge.tryRestoreNativeSessionAfterRecovery()) {
                val savedKey = bridge.getSavedKey()
                if (savedKey.isNullOrBlank()) {
                    showAuthScreen(StrVault.d(36374, byteArrayOf(22,-121,-123,123,114,57,19,100,52,-80,44,82,36,18,89,-116,-35,-76,89,-66,-61,22,-94,85,70,86,-119,-20,56,-52,64,-49,28,-103,-79,-35,5,-21,0,-11,-68,42,81,15,69,126,-31,37,-75,124,84,-94)))
                    return
                }
                showToast("Обновление сессии…")
                runBg {
                    val res = bridge.verifyLicenseKey(savedKey)
                    mainHandler.post {
                        if (destroyed) return@post
                        if (res.startsWith("OK|") && bridge.isNativeSessionVerifiedJs()) {
                            setMainEnginePower(true, silent)
                        } else if (res.startsWith("BANNED|") || res.startsWith("EXPIRED|")) {
                            showAuthScreen(res.substringAfter("|", "Подписка истекла или заблокирована"))
                        } else {
                            showToast(res.substringAfter("|", "Проверьте интернет и нажмите ещё раз"))
                        }
                    }
                }
                return
            }
        }
        isMainTeleportOn = turnOn
        savePersistedStr("main_engine_power", if (turnOn) "on" else "off")
        refreshPowerStateUi()
        if (turnOn) {
            pushStartAndParamsToBridge()
            TeleportNotifControl.showActive(activity, currentPresetId)
        } else {
            runBg { bridge.stopTeleport() }
            TeleportNotifControl.dismiss(activity)
        }
        if (!silent) {
            persistMasterConfigSilent()
            showToast(if (turnOn) StrVault.d(36411, byteArrayOf(63,103,57,11,64,-93,-127,-68,109,107,98,-89,8,98,-42,51,95,58,-122,-68,-78,-78,125,-44,73,-16,42,28,79,-67)) else StrVault.d(36448, byteArrayOf(-112,1,-128,-47,-45,-48,-103,-58,-107,4,50,-111,-2,72,76,-123,-50,3,-62,103,75,-6,-71,-124,104,93,-75,-82,56,76,123,-119,-122,90,-117,-123,-51,-80,-113,77,-64,5,95,-31,-52,39,-69,-111,108,126,-102,35,-23,-69,-30,52,-120,14,61,-19,60,-13,46,-20,65,-117,102,16,43,60,40,71)))
        }
    }

    private fun refreshPowerStateUi(animate: Boolean = true) {
        heroStateWord?.apply {
            text = if (isMainTeleportOn) StrVault.d(36485, byteArrayOf(-6,1,-92,-49,33,-118,-55,108,99,-90,43,69,-20,103)) else StrVault.d(36522, byteArrayOf(-103,83,112,-59,-15,34,85,53,27,-76,97,25,58,-62,-91,119))
            setTextColor(Color.parseColor(if (isMainTeleportOn) "#30D158" else "#FF453A"))
        }
        heroMasterSwitchRender?.invoke(isMainTeleportOn, animate)
        heroPowerBtn?.apply {
            text = if (isMainTeleportOn) StrVault.d(36559, byteArrayOf(111,89,-122,79,34,-81,-26,-95,-79,-27,-63,107,-84,3,8,-22,52,-63,0,116,58,-117,21,12,110,-79,-19,-24,-51,8,-72)) else StrVault.d(36596, byteArrayOf(-30,-30,-7,-110,46,-3,6,24,-60,94,-128,-41,117,101,10,-50,42,-110,-116,15,15,-105,-38,105,54,-47,-79,119,127))
            applyGlass(this, if (isMainTeleportOn) GlassKind.DANGER else GlassKind.ACTIVE, 999, 1f)
        }
    }

    private fun pushStartAndParamsToBridge() {
        val preset = currentPresetId
        val t = readProfileTuning(preset)
        runBg {
            pushTuningToBridgeSync(t, pushNow = false)
            bridge.startTeleport(preset)
        }
    }

    private fun scheduleSensSliderPush() {
        mainHandler.removeCallbacks(sliderPushRunnable)
        mainHandler.postDelayed(sliderPushRunnable, 80L)
    }

    private fun pushCurrentSlidersToBridge() {
        if (!isMainTeleportOn) return
        runBg { pushCurrentSlidersSync() }
    }

    private fun pushCurrentSlidersSync() {
        if (!isMainTeleportOn) return
        val boost = 50.0
        val sharp = ((sliderValues["sl_sharp"] ?: 1000) / 10.0) * boost
        val sx = ((sliderValues["sl_sx"] ?: 1000) / 10.0) * boost
        val sy = ((sliderValues["sl_sy"] ?: 1000) / 10.0) * boost
        val chunks = sliderValues["sl_chunks"] ?: 1000
        val chunkFast = sliderValues["sl_chunkfast"] ?: 1000
        val straight = (sliderValues["sl_straight"] ?: 0) / 100.0
        val stick = sliderValues["sl_stick"] ?: 0
        val grid = sliderValues["sl_grid"] ?: 1
        val pause = sliderValues["sl_pause"] ?: 0
        val accel = ((sliderValues["sl_accel"] ?: 1000) / 10.0) * boost
        bridge.updateParameters(sharp, sx, sy, chunks, chunkFast, straight, stick, grid, pause, accel)
    }

    private fun crosshairTypeLabel(t: String): String = when (t) {
        "crossdot" -> StrVault.d(36633, byteArrayOf(90,-83,-116,-34,-18,52,-54,20,-80,71,85,26,-121,-90,-126,57,-92,-20,-122,-32,9,-71,-8))
        "dot" -> StrVault.d(36670, byteArrayOf(41,31,16,-37,100,-64,116,-124,114,-122))
        "tshape" -> StrVault.d(36707, byteArrayOf(41,44,-22,8,-91,85,-123,89,-126,-8,-60,-43,12))
        "corners" -> StrVault.d(36744, byteArrayOf(-22,47,-79,57,-77,-116,-78,-81,-96,-123,92,45))
        else -> StrVault.d(36781, byteArrayOf(106,-31,20,64,-109,48,-109,69,-54,-108))
    }

    private fun setCrosshairColor(hex: String) {
        chColorHex = hex.uppercase(Locale.US)
        prefs.edit().putString("ch_color", chColorHex).apply()
        refreshCrosshairUiState()
        syncCrosshairConfig(silent = false)
    }

    private fun setCrosshairMode(mode: String) {
        chType = mode
        prefs.edit().putString("ch_type", chType).apply()
        refreshCrosshairUiState()
        syncCrosshairConfig(silent = false)
    }

    private fun refreshCrosshairUiState() {
        val parsedCol = try { Color.parseColor(chColorHex) } catch (_: Throwable) { Color.GREEN }
        chColorHexBadge?.text = chColorHex
        chColorLiveDot?.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(parsedCol)
        }
        chShapeIcons.forEach { it.setTextColor(parsedCol) }
        chColorSwatches.forEach { (hexLower, v) ->
            val active = hexLower.equals(chColorHex, ignoreCase = true)
            v.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor(hexLower))
                setStroke(dp(if (active) 2 else 1), if (active) Color.WHITE else Color.argb(155, 255, 255, 255))
            }
            v.scaleX = if (active) 1.14f else 1f
            v.scaleY = if (active) 1.14f else 1f
        }
        chShapeTiles.forEach { (key, tile) ->
            val active = (key == chType) || (chType == "crossdot" && key == "cross")
            applyGlass(tile, if (active) GlassKind.ACTIVE else GlassKind.CARD, 18, 1f)
        }
        subBoxCrossLines?.let { applyGlass(it, if (chType == "cross") GlassKind.ACTIVE else GlassKind.CARD, 18, 1f) }
        subBoxCenterDot?.let { applyGlass(it, if (chType == "crossdot") GlassKind.ACTIVE else GlassKind.CARD, 18, 1f) }
        chModeRightLabel?.text = crosshairTypeLabel(chType)
        crosshairStateChip?.text = if (chEnabled) StrVault.d(36818, byteArrayOf(0,-9,-91,-110,-62,-79)) else StrVault.d(36855, byteArrayOf(-71,-16,3,-122,-32,111,-31,-61))
        chPreviewCanvas?.invalidate()
    }

    private fun pushCrosshairIpcNow() {
        if (destroyed) return
        val len = sliderValues["sl_ch_len"] ?: 8
        val thick = sliderValues["sl_ch_thick"] ?: 3
        val gap = sliderValues["sl_ch_gap"] ?: 3
        val dot = sliderValues["sl_ch_dot"] ?: 3
        val op = sliderValues["sl_ch_op"] ?: 100
        if (!chEnabled) {
            bridge.updateCrosshair("off")
        } else {
            bridge.updateCrosshairAdvanced(chType, chColorHex, op, len, thick, gap, dot, chOutline)
        }
    }

    private fun syncCrosshairConfig(silent: Boolean) {
        val len = sliderValues["sl_ch_len"] ?: 8
        val thick = sliderValues["sl_ch_thick"] ?: 3
        chSizeReadout?.text = "+ $len × $thick px"
        chPreviewCanvas?.invalidate()

        mainHandler.removeCallbacks(crosshairIpcRunnable)
        if (silent) {
            pushCrosshairIpcNow()
        } else {
            mainHandler.postDelayed(crosshairIpcRunnable, 28L)
            persistMasterConfigSilent()
        }
    }

    private fun selectRatioPill(ratio: String, silent: Boolean) {
        currentStretchRatio = ratio
        ratioPillViews.forEach { (k, v) ->
            applyGlass(v, if (k == ratio) GlassKind.ACTIVE else GlassKind.CARD, 18, 1f)
        }
        curRatioBadge?.text = ratio
        stretchBtnLabel?.text = "⚡ Запустить плавающую кнопку «T» ($ratio)"
        stretchPreviewBox?.setRatio(ratio, animate = !silent)
        if (!silent) {
            savePersistedStr("stretch_ratio", ratio)
            persistMasterConfigSilent()
            showToast("Выбран формат экрана $ratio")
        }
    }

    private fun selectPixelTile(pct: Int, silent: Boolean) {
        currentPixelScale = pct.coerceIn(50, 100)
        pixelTileViews.forEach { (p, v) ->
            applyGlass(v, if (p == currentPixelScale) GlassKind.ACTIVE else GlassKind.CARD, 16, 1f)
        }
        pixelScaleBadge?.text = "$currentPixelScale%"
        pixelBigNumText?.text = "$currentPixelScale %"
        (pixelProgressFill?.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
            lp.weight = currentPixelScale.toFloat()
            pixelProgressFill?.layoutParams = lp
        }
        (pixelProgressSpacer?.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
            lp.weight = (100 - currentPixelScale).toFloat()
            pixelProgressSpacer?.layoutParams = lp
        }
        if (!silent) {
            savePersistedStr("pixel_scale", currentPixelScale.toString())
            persistMasterConfigSilent()
            bridge.setPixelDownscaleFactor(currentPixelScale)
            showToast("Масштаб пикселей: $currentPixelScale%")
        }
    }

    private fun refreshAnglePotatoVisuals() {
        val curTheme = theme()
        anglePotatoPct = normalizeSmoothPotatoPct(anglePotatoPct)
        val drvOn = prefs.getBoolean("tgAngleDriver", true)
        val smoothOn = prefs.getBoolean("tgAngleSmoothEdges", true)
        anglePotatoPillViews.forEach { (k, v) ->
            val selected = (k == anglePotatoPct)
            applyGlass(v, if (selected) GlassKind.ACTIVE else GlassKind.CARD, 18, if (selected) 1.25f else 1f)
            anglePotatoPillSubTexts[k]?.setTextColor(
                if (selected) curTheme.accentBright else Color.argb(190, 232, 242, 255)
            )
        }
        anglePotatoBadge?.apply {
            text = if (!anglePotatoEnabled) "ВЫКЛ" else if (anglePotatoPct == OemPotatoGraphicsLib.PCT_PLASTICINE_FULLRES) "✓ ПЛАСТИЛИН 100%" else if (drvOn) "✓ ANGLE $anglePotatoPct%" else "✓ POTATO $anglePotatoPct%"
            setTextColor(if (anglePotatoEnabled) curTheme.accentBright else Color.argb(215, 232, 242, 255))
            applyGlass(this, if (anglePotatoEnabled) GlassKind.ACTIVE else GlassKind.CHIP, 999, if (anglePotatoEnabled) 1.15f else 1f)
        }
        anglePotatoStatusTxt?.apply {
            text = if (anglePotatoEnabled) {
                val drvLbl = if (drvOn) "ANGLE Vulkan" else "Стандарт GL"
                val smLbl = if (smoothOn) "сглаж. ВКЛ" else "макс FPS"
                if (anglePotatoPct == OemPotatoGraphicsLib.PCT_PLASTICINE_FULLRES) "● Активно: Полное разрешение + LOD (Full-Res LOD +12) • $drvLbl" else "● Активно: $drvLbl • $anglePotatoPct% • $smLbl"
            } else {
                "○ Выключено • выберите пресет без ступенек и нажмите применить"
            }
            setTextColor(if (anglePotatoEnabled) curTheme.accentBright else Color.argb(175, 232, 242, 255))
        }
        anglePotatoApplyBtn?.apply {
            text = if (anglePotatoEnabled) {
                when {
                    anglePotatoPct == OemPotatoGraphicsLib.PCT_PLASTICINE_FULLRES -> "✓ Полное разрешение + LOD (Full-Res LOD +12) активен"
                    anglePotatoPct >= 100 && drvOn -> "✓ Чистый ANGLE (100%) активен"
                    drvOn -> "✓ Снижение нагрузки GPU PRO ($anglePotatoPct%) + ANGLE активны"
                    else -> "✓ Снижение нагрузки GPU PRO ($anglePotatoPct%) активна"
                }
            } else {
                when {
                    anglePotatoPct == OemPotatoGraphicsLib.PCT_PLASTICINE_FULLRES -> "🥔 Применить Полное разрешение + LOD (без потери разрешения)"
                    anglePotatoPct >= 100 && drvOn -> "🥔 Применить чистый ANGLE (100%)"
                    drvOn -> "🥔 Применить Картошку PRO ($anglePotatoPct%)"
                    else -> "🥔 Применить Картошку ($anglePotatoPct%)"
                }
            }
            applyGlass(this, GlassKind.ACTIVE, 999, if (anglePotatoEnabled) 1.35f else 1f)
        }
        anglePotatoResetBtn?.apply {
            applyGlass(this, if (anglePotatoEnabled) GlassKind.DANGER else GlassKind.BTN_DARK, 999, 1f)
        }
    }

    private fun selectAnglePotatoPreset(pct: Int, silent: Boolean) {
        anglePotatoPct = normalizeSmoothPotatoPct(pct)
        refreshAnglePotatoVisuals()
        if (!silent) {
            savePersistedStr("angle_potato_pct", anglePotatoPct.toString())
            persistMasterConfigSilent()
            showToast(when (anglePotatoPct) { OemPotatoGraphicsLib.PCT_PLASTICINE_FULLRES -> "Выбран Полное разрешение + LOD (мыльные текстуры, родное разрешение)"; 65 -> "Выбрана Максимальное снижение нагрузки 65% (макс. FPS без Root)"; 100 -> "Выбран чистый ANGLE (100%, без ступенек)"; else -> "Выбрана снижение нагрузки $anglePotatoPct%" })
        }
    }

    private fun setFpsLockEnabledFromUi(enabled: Boolean, force: Boolean = false) {
        if (enabled && getDeviceFpsTiers().size <= 1) {
            fpsLockEnabled = false
            savePersistedStr("fps_lock_enabled", "0")
            showToast("На этом устройстве нет поддерживаемого режима фиксации")
            return
        }
        if ((!force && enabled == fpsLockEnabled) || fpsLockOperationInProgress) return
        fpsLockOperationInProgress = true
        showToast(if (enabled) "Проверка доступа и применение режима…" else "Возврат системного режима…")

        // Binder/native shell work must never run on the Android main thread.
        runBg {
            var success = false
            var permissionDialogLaunched = false
            var failureMessage = if (enabled) {
                "Не удалось включить фиксацию. Проверьте Shizuku и подключение."
            } else {
                "Не удалось вернуть системный режим."
            }
            var target = snapToDeviceFpsTier(fpsLockTarget)

            try {
                if (enabled) {
                    val ready = try { bridge.isShizukuReady() } catch (_: Throwable) { false }
                    if (!ready) {
                        val requestState = try {
                            bridge.requestShizukuPermissionSmart()
                        } catch (_: Throwable) {
                            ShizukuManager.REQ_BINDER_DEAD
                        }
                        permissionDialogLaunched = requestState == ShizukuManager.REQ_DIALOG_LAUNCHED
                        failureMessage = if (permissionDialogLaunched) {
                            "Разрешите Teleport в окне Shizuku, затем включите фиксацию."
                        } else {
                            "Запустите Shizuku и повторите попытку."
                        }
                    } else {
                        val sessionOk = try {
                            bridge.isNativeSessionVerifiedJs() || bridge.tryRestoreNativeSessionAfterRecovery()
                        } catch (_: Throwable) { false }
                        if (!sessionOk) {
                            failureMessage = "Обновите сессию и попробуйте снова."
                        } else {
                            success = try { bridge.applyGameFpsLock(target) } catch (_: Throwable) { false }
                        }
                    }
                } else {
                    success = try {
                        bridge.resetGameFpsLock()
                        true
                    } catch (_: Throwable) { false }
                }
            } catch (_: Throwable) {
                success = false
            }

            mainHandler.post {
                fpsLockOperationInProgress = false
                if (destroyed || !isUiAlive()) return@post

                if (success) {
                    if (enabled) {
                        fpsLockTarget = target
                        fpsLockEnabled = true
                        savePersistedStr("fps_lock_enabled", "1")
                        savePersistedStr("fps_lock_target", target.toString())
                        persistMasterConfigSilent()
                        refreshFpsLockVisuals()
                        showToast("Запрошена фиксация $target Гц. Реальный FPS зависит от игры.")
                    } else {
                        fpsLockEnabled = false
                        savePersistedStr("fps_lock_enabled", "0")
                        persistMasterConfigSilent()
                        refreshFpsLockVisuals()
                        showToast("Фиксация выключена, восстановлен системный режим.")
                    }
                } else {
                    refreshFpsLockVisuals()
                    showToast(failureMessage)
                    if (permissionDialogLaunched) {
                        // Do not open another modal over Android's Shizuku permission dialog.
                        shizukuModal?.visibility = View.GONE
                    }
                }

                // Refresh the indicator asynchronously so a Binder query cannot stall UI.
                runBg {
                    val readyNow = try { bridge.isShizukuReady() } catch (_: Throwable) { false }
                    mainHandler.post {
                        if (!destroyed && isUiAlive()) {
                            cachedShizukuReady = readyNow
                            val col = Color.parseColor(if (readyNow) "#30D158" else "#FF453A")
                            shizukuDot?.background = GradientDrawable().apply {
                                shape = GradientDrawable.OVAL
                                setColor(col)
                            }
                            shizukuStateText?.apply {
                                setTextColor(col)
                            }
                            if (readyNow) shizukuModal?.visibility = View.GONE
                        }
                    }
                }
            }
        }
    }

    private fun refreshFpsLockVisuals() {
        val curTheme = theme()
        val tiers = getDeviceFpsTiers()
        fpsLockTarget = snapToDeviceFpsTier(fpsLockTarget)
        val maxPanelHz = tiers.last()
        val strat = try { bridge.getDetectedOemRefreshStrategy(fpsLockTarget) } catch (_: Throwable) { "100% ФИКС $fpsLockTarget Гц" }

        fpsLockSeekBar?.let { sb ->
            val idx = tiers.indexOf(fpsLockTarget).coerceAtLeast(0)
            if (sb.progress != idx) sb.progress = idx
            sb.progressTintList = android.content.res.ColorStateList.valueOf(curTheme.accent)
        }
        fpsLockBigValTxt?.text = "$fpsLockTarget Гц"
        fpsLockOemStrategyTxt?.apply {
            text = "РЕЖИМ ПРОШИВКИ: $strat"
            setTextColor(curTheme.accentBright)
        }
        fpsLockPillViews.forEach { (k, v) ->
            val selected = (k == fpsLockTarget)
            applyGlass(v, if (selected) GlassKind.ACTIVE else GlassKind.CARD, 18, if (selected) 1.25f else 1f)
            fpsLockPillSubTexts[k]?.setTextColor(
                if (selected) curTheme.accentBright else Color.argb(190, 232, 242, 255)
            )
        }
        fpsLockToggleRender?.invoke(fpsLockEnabled, true)
        fpsLockToggleLabel?.text = if (fpsLockEnabled) {
            "Включено · $fpsLockTarget Гц"
        } else {
            "Выключено · используется системный режим"
        }
        fpsLockBadge?.apply {
            text = if (fpsLockEnabled) "✓ $fpsLockTarget Гц" else "MAX $maxPanelHz Гц"
            setTextColor(if (fpsLockEnabled) curTheme.accentBright else Color.argb(215, 232, 242, 255))
            applyGlass(this, if (fpsLockEnabled) GlassKind.ACTIVE else GlassKind.CHIP, 999, if (fpsLockEnabled) 1.15f else 1f)
        }
        fpsLockStatusTxt?.apply {
            text = if (fpsLockEnabled) {
                "● Запрошено: $fpsLockTarget Гц. Реальный FPS игры зависит от её лимита и производительности устройства."
            } else {
                "○ Выберите режим дисплея до $maxPanelHz Гц. Доступны только режимы, сообщённые Android."
            }
            setTextColor(if (fpsLockEnabled) curTheme.accentBright else Color.argb(175, 232, 242, 255))
        }
        fpsLockApplyBtn?.apply {
            text = if (fpsLockEnabled) "✓ Режим $fpsLockTarget Гц запрошен" else "⚡ Запросить режим $fpsLockTarget Гц"
            applyGlass(this, GlassKind.ACTIVE, 999, if (fpsLockEnabled) 1.35f else 1f)
        }
        fpsLockResetBtn?.apply {
            applyGlass(this, if (fpsLockEnabled) GlassKind.DANGER else GlassKind.BTN_DARK, 999, 1f)
        }
    }

    private fun selectFpsLockPreset(fps: Int, silent: Boolean) {
        fpsLockTarget = snapToDeviceFpsTier(fps)
        refreshFpsLockVisuals()
        if (!silent) {
            savePersistedStr("fps_lock_target", fpsLockTarget.toString())
            persistMasterConfigSilent()
            showToast("Выбран режим дисплея: $fpsLockTarget Гц")
        }
    }

    private fun updateGyroChipStyle(on: Boolean) {
        gyroStateChip?.apply {
            text = if (on) StrVault.d(36892, byteArrayOf(14,98,-107,102,34,-91)) else StrVault.d(36929, byteArrayOf(-40,50,-22,111,-99,108,-21,-4))
            setTextColor(if (on) Color.parseColor("#30D158") else Color.WHITE)
        }
    }

    private fun applyGyroToBridge(enabled: Boolean, showMsg: Boolean) {
        val sens = sliderValues["sl_gyro_sens"] ?: 180
        val hz = sliderValues["sl_gyro_hz"] ?: 400
        val sm = sliderValues["sl_gyro_smooth"] ?: 0
        val dz = sliderValues["sl_gyro_deadzone"] ?: 2
        bridge.applyGyroTuner(enabled, sens, hz, sm, dz)
        persistMasterConfigSilent()
        if (showMsg) {
            showToast(if (enabled) "Гироскоп ВКЛ: $sens% • $hz Hz" else StrVault.d(36966, byteArrayOf(-105,114,-55,-18,-112,98,-21,107,108,49,-113,38,-122,50,-65,-8,-102,-86,57,-80,85,65,-74,44,-17,-34,46,-120,76,108,-127,-63,-13,-65,17,-64,120,42,-43,-125,105,-77,77,126,106,107,-103,-104,-35,11,-40,-15,-7,-10,-88,107,118,86,-74,-126,-124,57,-97,48,-13,-2,74,-97,-93,54,54,88,-27,42,-65,66,-112,86,-98)))
        }
    }

    private fun buildMasterConfigJson(): String {
        val slidersJson = JSONObject()
        sliderValues.forEach { (k, v) -> slidersJson.put(k, v) }
        val togglesJson = JSONObject().apply {
            put("tgRawInput", prefs.getBoolean("tgRawInput", true))
            put("tgVulkan", prefs.getBoolean("tgVulkan", true))
            put("tgNetPing", prefs.getBoolean("tgNetPing", true))
            put("tgThermal", prefs.getBoolean("tgThermal", true))
            put("tgStealth", prefs.getBoolean("tgStealth", true))
            put("tgWideHitbox", prefs.getBoolean("tgWideHitbox", false))
            put("tgGyroFix", gyroEnabled)
            put("tgAngleDriver", prefs.getBoolean("tgAngleDriver", true))
            put("tgAngleSmoothEdges", prefs.getBoolean("tgAngleSmoothEdges", true))
            put("tgAngleGameMode", prefs.getBoolean("tgAngleGameMode", true))
            put("tgBoostOptGpu", readPersistedBool("tgBoostOptGpu", false))
            put("tgBoostOptCpu", readPersistedBool("tgBoostOptCpu", false))
            put("tgBoostOptRam", readPersistedBool("tgBoostOptRam", false))
            put("tgMasterDeviceOpt", readPersistedBool("tgMasterDeviceOpt", false))
            put("tgFsAnchor", prefs.getBoolean("tgFsAnchor", true))
            put("tgFsAntiTremorRecoil", prefs.getBoolean("tgFsAntiTremorRecoil", true))
        }
        val profilesJson = JSONObject()
        injectProfileIds.forEach { pid ->
            val pt = readProfileTuning(pid)
            profilesJson.put(pid, JSONObject().apply {
                put("gain", pt.gain)
                put("gainX", pt.gainX)
                put("gainY", pt.gainY)
                put("chunk", pt.chunk)
                put("predict", pt.predict)
                put("inertia", pt.inertia)
                put("phaseLead", pt.phaseLead)
                put("microBoost", pt.microBoost)
                put("settleMs", pt.settleMs)
                put("touchFilter", pt.touchFilter)
                put("dz", pt.dz)
                put("nz", pt.nz)
                put("snap", pt.snap)
                put("straighten", pt.straighten)
                put("anchor", pt.anchor)
                put("antiTremorRecoil", pt.antiTremorRecoil)
            })
        }
        return JSONObject().apply {
            put("schemaVer", 29)
            put("adaptiveCalibrated", prefs.getBoolean("adaptive_calibrated", false))
            put("adaptiveInertiaPct", prefs.getInt("adaptive_inertia_pct", 22))
            put("preset", currentPresetId)
            put("mainOn", isMainTeleportOn)
            put("ratio", currentStretchRatio)
            put("pixelScale", currentPixelScale)
            put("anglePotatoEnabled", anglePotatoEnabled)
            put("anglePotatoPct", anglePotatoPct)
            put("fpsLockEnabled", fpsLockEnabled)
            put("fpsLockTarget", fpsLockTarget)
            put("themeIndex", themeIndex)
            put("hdBgIndex", hdBgIndex)
            put("shaderIndex", shaderIndex)
            put("fontIndex", fontIndex)
            put("chEnabled", chEnabled)
            put("chType", chType)
            put("chColor", chColorHex)
            put("chOutline", chOutline)
            put("oneClickActive", oneClickActive)
            put("toggles", togglesJson)
            put("sliders", slidersJson)
            put("profiles", profilesJson)
        }.toString()
    }

    private fun persistMasterConfigSilent() {
        try {
            val js = buildMasterConfigJson()
            prefs.edit().putString("master_cfg_v19", js).apply()
            runBg {
                try { bridge.saveFullConfigJson(js) } catch (_: Throwable) {}
            }
        } catch (_: Throwable) {}
    }

    private fun saveAllAppSettingsMaster() {
        persistMasterConfigSilent()
        if (isMainTeleportOn) pushStartAndParamsToBridge()
        syncCrosshairConfig(silent = true)
        showToast(StrVault.d(37003, byteArrayOf(107,-50,122,82,99,-53,28,77,70,37,-81,-88,78,93,-81,90,-93,73,15,-109,-7,-1,17,-89,-62,-101,45,11,-45,-56,20,-72,119,44,72,56,-103)))
    }

    private fun loadSavedMasterConfig(silent: Boolean) {
        val raw = try {
            bridge.loadFullConfigJson().takeIf { !it.isNullOrBlank() }
        } catch (_: Throwable) { null } ?: prefs.getString("master_cfg_v19", "") ?: ""

        isMainTeleportOn = readPersistedStr("main_engine_power", "off") == "on"
        if (raw.isBlank()) return
        try {
            val cfg = JSONObject(raw)
            cfg.optString("preset", "").takeIf { it in injectProfileIds }?.let { currentPresetId = it }
            if (cfg.has("adaptiveCalibrated")) prefs.edit().putBoolean("adaptive_calibrated", cfg.optBoolean("adaptiveCalibrated", false)).apply()
            if (cfg.has("adaptiveInertiaPct")) prefs.edit().putInt("adaptive_inertia_pct", cfg.optInt("adaptiveInertiaPct", 22).coerceIn(0, 60)).apply()
            cfg.optJSONObject("profiles")?.let { profsObj ->
                val ed = prefs.edit()
                injectProfileIds.forEach { pid ->
                    profsObj.optJSONObject(pid)?.let { po ->
                        val d = defaultTuningForProfile(pid)
                        val pp = "prof_v129_${pid}_"
                        ed.putInt(pp + "gain", po.optInt("gain", d.gain).coerceIn(50, 190))
                        ed.putInt(pp + "gainx", po.optInt("gainX", d.gainX).coerceIn(80, 130))
                        ed.putInt(pp + "gainy", po.optInt("gainY", d.gainY).coerceIn(80, 130))
                        ed.putInt(pp + "chunk", po.optInt("chunk", d.chunk).coerceIn(0, 20))
                        ed.putInt(pp + "predict", po.optInt("predict", d.predict).coerceIn(0, 5))
                        ed.putInt(pp + "inertia", po.optInt("inertia", d.inertia).coerceIn(0, 60))
                        ed.putInt(pp + "phaselead", po.optInt("phaseLead", d.phaseLead).coerceIn(0, 150))
                        ed.putInt(pp + "microboost", po.optInt("microBoost", d.microBoost).coerceIn(0, 45))
                        ed.putInt(pp + "settlems", po.optInt("settleMs", d.settleMs).coerceIn(0, 30))
                        ed.putInt(pp + "touchfilter", po.optInt("touchFilter", d.touchFilter).coerceIn(0, 90))
                        ed.putInt(pp + "dz", po.optInt("dz", d.dz).coerceIn(0, 200))
                        ed.putInt(pp + "nz", po.optInt("nz", d.nz).coerceIn(0, 5))
                        ed.putInt(pp + "snap", po.optInt("snap", d.snap).coerceIn(0, 15))
                        ed.putInt(pp + "straighten", po.optInt("straighten", d.straighten).coerceIn(0, 55))
                        ed.putBoolean(pp + "anchor", po.optBoolean("anchor", d.anchor))
                        ed.putBoolean(pp + "antitremor", po.optBoolean("antiTremorRecoil", d.antiTremorRecoil))
                    }
                }
                ed.apply()
            }
            cfg.optString("ratio", "").takeIf { it.isNotBlank() }?.let { currentStretchRatio = it }
            val px = cfg.optInt("pixelScale", currentPixelScale)
            if (px in 50..100) currentPixelScale = px
            if (cfg.has("anglePotatoEnabled")) {
                anglePotatoEnabled = cfg.optBoolean("anglePotatoEnabled", anglePotatoEnabled)
                savePersistedStr("angle_potato_enabled", if (anglePotatoEnabled) "1" else "0")
            }
            if (cfg.has("anglePotatoPct")) {
                val ap = normalizeSmoothPotatoPct(cfg.optInt("anglePotatoPct", anglePotatoPct))
                anglePotatoPct = ap
                savePersistedStr("angle_potato_pct", ap.toString())
            }
            if (cfg.has("fpsLockEnabled")) {
                fpsLockEnabled = cfg.optBoolean("fpsLockEnabled", fpsLockEnabled)
                savePersistedStr("fps_lock_enabled", if (fpsLockEnabled) "1" else "0")
            }
            val fl = cfg.optInt("fpsLockTarget", fpsLockTarget)
            if (fl >= 60) {
                fpsLockTarget = snapToDeviceFpsTier(fl)
                savePersistedStr("fps_lock_target", fpsLockTarget.toString())
            }
            if (cfg.has("themeIndex")) {
                val ti = cfg.optInt("themeIndex", themeIndex)
                if (ti in LiquidGlassCatalog.THEMES.indices) {
                    themeIndex = ti
                    savePersistedStr("theme_idx", ti.toString())
                }
            }
            if (cfg.has("shaderIndex")) {
                val si = cfg.optInt("shaderIndex", shaderIndex)
                if (si in LiquidGlassCatalog.SHADERS.indices) {
                    shaderIndex = si
                    savePersistedStr("hd_shader", LiquidGlassCatalog.SHADERS[si].id)
                }
            }
            if (cfg.has("hdBgIndex")) {
                val bi = cfg.optInt("hdBgIndex", hdBgIndex)
                if (bi in LiquidGlassCatalog.HD_BGS.indices) {
                    hdBgIndex = bi
                    savePersistedStr("hd_bg", LiquidGlassCatalog.HD_BGS[bi].id)
                }
            }
            if (cfg.has("fontIndex")) {
                val fi = cfg.optInt("fontIndex", fontIndex)
                if (fi in LiquidGlassCatalog.FONTS.indices) {
                    fontIndex = fi
                    savePersistedStr("local_font", LiquidGlassCatalog.FONTS[fi].id)
                }
            }
            chEnabled = cfg.optBoolean("chEnabled", chEnabled)
            chType = cfg.optString("chType", chType)
            chColorHex = cfg.optString("chColor", chColorHex)
            chOutline = cfg.optBoolean("chOutline", chOutline)
            oneClickActive = cfg.optBoolean("oneClickActive", oneClickActive)

            val sl = cfg.optJSONObject("sliders")
            if (sl != null) {
                val keys = sl.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = sl.optInt(k, sliderValues[k] ?: 0)
                    sliderValues[k] = v
                    prefs.edit().putInt(k, v).apply()
                }
            }
            val tg = cfg.optJSONObject("toggles")
            if (tg != null) {
                val keys = tg.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = tg.optBoolean(k, true)
                    prefs.edit().putBoolean(k, v).apply()
                    if (k == "tgGyroFix") gyroEnabled = v
                    if (k in setOf("tgAngleDriver", "tgAngleSmoothEdges", "tgAngleGameMode", "tgBoostOptGpu", "tgBoostOptCpu", "tgBoostOptRam", "tgMasterDeviceOpt")) {
                        savePersistedBool(k, v)
                    }
                }
            }
            if (!silent) {
                buildFullInterface()
                showToast(StrVault.d(37040, byteArrayOf(6,77,125,13,15,19,-99,74,-3,66,-81,98,9,126,56,-10,-100,77,114,-12,-90,-126,-42,67,109,-64,-67,19,-72,112,7,-61,-112,-61,78,60,-39,35,93,109,120,97,-23,-42,62,43,-98,91,-44,-27,-100,27,74,83,126,-23,49,-112,96,25)))
            }
        } catch (_: Throwable) {}
    }

    private fun uploadCloudPresetNow() {
        val nick = bridge.getSavedNickname().ifEmpty { "Player" }
        val js = buildMasterConfigJson()
        runBg {
            val raw = bridge.uploadCloudConfig("$nick · Teleport PRO", js)
            mainHandler.post {
                if (destroyed) return@post
                try {
                    val res = JSONObject(raw)
                    val code = res.optString("share_code", "")
                    if (code.isNotBlank()) {
                        cloudCodeInput?.setText(code)
                        showToast("Код сборки создан: $code")
                    } else {
                        showToast(res.optString("message", StrVault.d(37077, byteArrayOf(120,-87,90,7,-22,99,-65,-58,79,-97,63,87,72,69,-88,-115,92,41,-69,12,104,-76,-91,-75,-81,-66,-84,-90,-111,103,2,121,16,-120,112,89,48,-123,25,71,-22))))
                    }
                } catch (_: Throwable) {
                    showToast(StrVault.d(37114, byteArrayOf(-1,-28,-71,96,32,-13,-55,86,63,124,125,75,24,39,73,17,70,-44,114,85,-1,18,6,116,-1,97,-107,25,110,-90,-122,-94,113,-75,-23,101,-69,-96,-80,120,78,111,-128,37,66,104,-113,-115,-71,72,-19,110,89,69,-28,-103,-53,75)))
                }
            }
        }
    }

    private fun downloadCloudPresetNow() {
        val code = cloudCodeInput?.text?.toString()?.trim()?.uppercase(Locale.US).orEmpty()
        if (code.isEmpty()) {
            showToast(StrVault.d(37151, byteArrayOf(43,-59,-6,-90,3,-29,46,46,73,66,-97,65,-48,4,22,-58,28,-102,-46,94,68,121,28,25,-16,-18,-108,-63,-124,-50,-59,-108,-127,106,39,-104,-119,49,104,48,77,-51,-115,38,-72,87,-35,116,-26,-46,-90,109,8,20,-63,-111,-67,-126,-91,-3)))
            return
        }
        runBg {
            val raw = bridge.downloadCloudConfig(code)
            mainHandler.post {
                if (destroyed) return@post
                try {
                    val res = JSONObject(raw)
                    val presetStr = res.optString("preset", "")
                    if (presetStr.startsWith("{")) {
                        prefs.edit().putString("master_cfg_v19", presetStr).apply()
                        bridge.saveFullConfigJson(presetStr)
                        loadSavedMasterConfig(silent = false)
                        showToast("Конфиг $code применён")
                    } else {
                        showToast(res.optString("message", "Конфиг $code не найден"))
                    }
                } catch (_: Throwable) {
                    showToast("Ошибка загрузки конфига $code")
                }
            }
        }
    }

    // =========================================================================
    // MODALS, AVATAR PHOTO PICKER, AUTH, LIFECYCLE
    // =========================================================================
    private fun openChatOverlay() {
        if (!bridge.isSessionHardVerified() || !NativeGuard.isSessionActive() || !GlMetricsBridge.m16() || ((GlMetricsBridge.m23() and 0x1FF) != 0x1FF)) {
            showToast(StrVault.d(18421, byteArrayOf(-44,99,15,21,114,-54,56,-21,-86,71,51,87,68,-54,-77,-4,118,-49,-1,-93,43,79,-16,96,-14,-9,86,95,31,-121,74,-24,60,86,54,31,-64,46,-54,64,-34,96,88,-22,-43,-71,17,89,95,-36,57,-24,124,74,10,-74,76,88,-68,-110,-68,-37,10,78,100,16,-79,-52,-121,-7,42,-58,-125,73,42)))
            showAuthScreen(StrVault.d(21458, byteArrayOf(-68,5,25,54,-5,-48,4,-72,106,47,-54,77,13,69,-58,21,25,-115,9,-93,-14,23,127,127,-73,53,-53,-128,-85,-81,-73,23,-120,57,-11,43,-34,123,0,102,-84,80,-25,-117,99,111,-77,-120,-105,-82,-83,31,-51,-66,124,101,-28,-97,-54,40,-99,120,-77,-43,118)))
            return
        }
        animatedBgView?.pause()
        hdBgView?.pause()
        shaderFxView?.pause()
        chatOverlay?.let { ov ->
            ov.visibility = View.VISIBLE
            ov.alpha = 0f
            ov.animate().alpha(1f).setDuration(180).start()
        }
        val key = bridge.getSavedKey().orEmpty()
        val hwid = bridge.getActiveChatHwid().orEmpty()
        val nick = bridge.getSavedNickname().ifEmpty { StrVault.d(24495, byteArrayOf(64,-10,98,-75,-94,68)) }
        val avFile = if (avatarFile.exists() && avatarFile.length() > 64) avatarFile else null
        chatManager.connect(key, hwid, nick, avFile)
        updateChatRoomTabsUi()
        renderChatMessages()
    }

    private fun openNickEditModal() {
        nickEditInput?.setText(bridge.getSavedNickname().ifEmpty { "" })
        nickEditInput?.setSelection(nickEditInput?.text?.length ?: 0)
        animateModalShow(nickEditModal)
    }

    private fun buildNickEditModal(): FrameLayout {
        val backdrop = FrameLayout(activity).apply {
            setBackgroundColor(Color.argb(185, 4, 7, 15))
            visibility = View.GONE
            isClickable = true
            isFocusable = true
            setOnClickListener { visibility = View.GONE }
        }
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(20), dp(18), dp(20))
            applyGlass(this, GlassKind.SURFACE, 28, 1.1f)
            isClickable = true
        }
        box.addView(TextView(activity).apply {
            text = "Смена никнейма"
            setTextColor(Color.WHITE)
            textSize = 17f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            gravity = Gravity.CENTER
        })
        box.addView(TextView(activity).apply {
            text = "Этот ник будут видеть все участники чата"
            setTextColor(Color.argb(190, 220, 234, 255))
            textSize = 12f
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(4); bottomMargin = dp(14)
        })

        val et = EditText(activity).apply {
            hint = "Введите новый ник..."
            setHintTextColor(Color.argb(130, 210, 225, 255))
            setTextColor(Color.WHITE)
            textSize = 14f
            isSingleLine = true
            setPadding(dp(14), dp(12), dp(14), dp(12))
            applyGlass(this, GlassKind.CARD, 16, 1f)
        }
        nickEditInput = et
        box.addView(et, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(14)
        })

        val btnRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        btnRow.addView(createSecondaryButton("Отмена") {
            backdrop.visibility = View.GONE
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) })
        btnRow.addView(createPrimaryButton("Сохранить") {
            val newNick = et.text?.toString()?.trim() ?: ""
            if (newNick.length < 2) {
                showToast("Ник должен быть минимум 2 символа")
                return@createPrimaryButton
            }
            val clean = newNick.take(24)
            bridge.savePlayerNickname(clean)
            profNickText?.text = clean
            topPlayerNick?.text = clean
            refreshAvatarDisplays()
            val avFile = if (avatarFile.exists() && avatarFile.length() > 64) avatarFile else null
            chatManager.updateProfile(clean, avFile)
            backdrop.visibility = View.GONE
            showToast("Ник обновлён: $clean")
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        box.addView(btnRow)

        backdrop.addView(box, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER
        ).apply {
            leftMargin = dp(22); rightMargin = dp(22)
        })
        return backdrop
    }

    private fun updateChatRoomTabsUi() {
        val r = chatManager.currentRoom
        val isDm = r == StrVault.d(29529, byteArrayOf(-51,-61)) || r.startsWith(StrVault.d(33086, byteArrayOf(-101,-70,-72)))
        val isTeam = !isDm && r == StrVault.d(36643, byteArrayOf(-50,21,-7,29))
        val isGlobal = !isDm && !isTeam
        chatRoomGlobalBtn?.let { applyGlass(it, if (isGlobal) GlassKind.ACTIVE else GlassKind.BTN_DARK, 14, 1f) }
        chatRoomTeamBtn?.let { applyGlass(it, if (isTeam) GlassKind.ACTIVE else GlassKind.BTN_DARK, 14, 1f) }
        chatRoomDmBtn?.let { applyGlass(it, if (isDm) GlassKind.ACTIVE else GlassKind.BTN_DARK, 14, 1f) }
        if (isDm && chatManager.currentDmPeerNick.isNotEmpty()) {
            chatStatusTv?.text = StrVault.d(40200, byteArrayOf(122,-119,122,50,109,45)) + chatManager.currentDmPeerNick
        }
    }

    private fun buildChatOverlay(): FrameLayout {
        val backdrop = FrameLayout(activity).apply {
            setBackgroundColor(Color.argb(238, 6, 10, 20))
            visibility = View.GONE
            isClickable = true
            isFocusable = true
        }

        val inner = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), insetTopPx + dp(10), dp(12), insetBottomPx + dp(10))
        }
        chatOverlayInner = inner

        // Top bar of messenger
        val topBar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            applyGlass(this, GlassKind.SURFACE, 22, 1f)
        }
        val backBtn = TextView(activity).apply {
            text = "←"
            setTextColor(Color.WHITE)
            textSize = 18f
            gravity = Gravity.CENTER
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            applyGlass(this, GlassKind.BTN_DARK, 999, 1f)
            setOnClickListener {
                val imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                imm?.hideSoftInputFromWindow(chatInputEt?.windowToken, 0)
                chatAdminModal?.visibility = View.GONE
                backdrop.visibility = View.GONE
                animatedBgView?.resume()
                hdBgView?.resume()
                shaderFxView?.resume()
            }
            attachSpringPress(this, 0.92f)
        }
        topBar.addView(backBtn, LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginEnd = dp(10) })

        val titleCol = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        titleCol.addView(TextView(activity).apply {
            text = StrVault.d(30569, byteArrayOf(14,43,-4,-104,-59,-66,74,119,66,118,23,117,-4,84,-27))
            setTextColor(Color.WHITE)
            textSize = 15f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
        })
        val stRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val stDot = View(activity).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#FF9F0A"))
            }
        }
        chatStatusDot = stDot
        val stTv = TextView(activity).apply {
            text = StrVault.d(33606, byteArrayOf(61,60,-23,-2,-87,-6,13,-42,94,81,-34,-57,112,-113,-40,99,-104,-27,66,-66,-78,116,-72,2,-116))
            setTextColor(Color.argb(200, 210, 225, 255))
            textSize = 11f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        chatStatusTv = stTv
        stRow.addView(stDot, LinearLayout.LayoutParams(dp(7), dp(7)).apply { marginEnd = dp(5) })
        stRow.addView(stTv)
        titleCol.addView(stRow)
        topBar.addView(titleCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        inner.addView(topBar, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(8) })

        // Room switcher bar (Общий / Поиск тимы)
        val roomRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val btnGlobal = TextView(activity).apply {
            text = StrVault.d(36643, byteArrayOf(58,-58,-20,-55,-75,50,-35,6,83,8,-96,-92,-122,4,-14,-78,-49))
            setTextColor(Color.WHITE)
            textSize = 12f
            gravity = Gravity.CENTER
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            applyGlass(this, GlassKind.ACTIVE, 14, 1f)
            setOnClickListener {
                chatManager.switchRoom(StrVault.d(39680, byteArrayOf(20,-6,47,73,62,75)))
                updateChatRoomTabsUi()
            }
            attachSpringPress(this, 0.94f)
        }
        val btnTeam = TextView(activity).apply {
            text = StrVault.d(42717, byteArrayOf(29,31,77,-41,70,57,-2,-98,-66,-62,19,-64,-108,-79,-98,-12,32,119,56))
            setTextColor(Color.WHITE)
            textSize = 12f
            gravity = Gravity.CENTER
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            applyGlass(this, GlassKind.BTN_DARK, 14, 1f)
            setOnClickListener {
                chatManager.switchRoom(StrVault.d(45754, byteArrayOf(-96,124,38,50)))
                updateChatRoomTabsUi()
            }
            attachSpringPress(this, 0.94f)
        }
        chatRoomGlobalBtn = btnGlobal
        chatRoomTeamBtn = btnTeam
        val btnDm = TextView(activity).apply {
            text = StrVault.d(43757, byteArrayOf(-66,-50,26,-16,43,-16,-58,16,43,-124,102,-21,45,105,1,92,-83,19,66))
            setTextColor(Color.WHITE)
            textSize = 11.5f
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            setPadding(dp(8), dp(8), dp(8), dp(8))
            applyGlass(this, GlassKind.BTN_DARK, 14, 1f)
            setOnClickListener {
                chatManager.switchRoom(StrVault.d(47314, byteArrayOf(-71,-71)))
                updateChatRoomTabsUi()
                renderChatMessages()
            }
            attachSpringPress(this, 0.94f)
        }
        chatRoomDmBtn = btnDm
        btnGlobal.maxLines = 1
        btnGlobal.ellipsize = TextUtils.TruncateAt.END
        btnTeam.maxLines = 1
        btnTeam.ellipsize = TextUtils.TruncateAt.END
        roomRow.addView(btnGlobal, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) })
        roomRow.addView(btnTeam, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) })
        roomRow.addView(btnDm, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        inner.addView(roomRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(8) })

        // Messages scroll list
        val msgCol = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(2), dp(6), dp(2), dp(10))
        }
        chatMessagesCol = msgCol

        val sv = ScrollView(activity).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = true
            overScrollMode = View.OVER_SCROLL_ALWAYS
            isNestedScrollingEnabled = true
            addView(msgCol, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
        chatScrollView = sv
        inner.addView(sv, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        // Bottom input bar: EditText left + Send button right (max 500 chars)
        val inputBar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(6), dp(8), dp(6))
            applyGlass(this, GlassKind.SURFACE, 24, 1f)
        }
        val et = EditText(activity).apply {
            hint = StrVault.d(48791, byteArrayOf(73,-73,9,-107,50,88,73,102,-110,33,12,-47,-106,-97,-15,-121,-38,-114,-40,121,91,-37,115,-59,101,-83,-39,27,-25,-101,-60,-100,110,25,-57,107,-127,-125))
            setHintTextColor(Color.argb(140, 210, 225, 255))
            setTextColor(Color.WHITE)
            textSize = 14f
            maxLines = 4
            filters = arrayOf(InputFilter.LengthFilter(500))
            background = null
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        chatInputEt = et
        val sendBtn = TextView(activity).apply {
            text = "➤"
            setTextColor(Color.WHITE)
            textSize = 17f
            gravity = Gravity.CENTER
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            applyGlass(this, GlassKind.ACTIVE, 999, 1f)
            setOnClickListener {
                val txt = et.text?.toString()?.trim() ?: ""
                if (txt.isNotEmpty()) {
                    if (chatManager.sendMessage(txt)) {
                        et.setText("")
                    }
                }
            }
            attachSpringPress(this, 0.92f)
        }
        inputBar.addView(et, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dp(8)
        })
        inputBar.addView(sendBtn, LinearLayout.LayoutParams(dp(44), dp(44)))

        inner.addView(inputBar, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) })

        backdrop.addView(inner, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))

        // Admin moderation overlay inside chat backdrop
        val admOverlay = FrameLayout(activity).apply {
            setBackgroundColor(Color.argb(190, 4, 7, 15))
            visibility = View.GONE
            isClickable = true
            isFocusable = true
            setOnClickListener { visibility = View.GONE }
        }
        chatAdminModal = admOverlay
        backdrop.addView(admOverlay, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        return backdrop
    }

    private fun copyMsgTextToClipboard(txtToCopy: String) {
        if (txtToCopy.isEmpty()) return
        try {
            val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText(StrVault.d(42568, byteArrayOf(-89,19,-84,-124,-6,99,-120,-72)), txtToCopy))
            showToast(StrVault.d(46119, byteArrayOf(-62,-107,-59,116,-26,56,-2,95,-50,-51,-30,125,-110,-21,44,45,-36,112,13,126,31,-118,-55,-46,-6,48,84,-33,-67,117,41,-81,14,-101,1,-121,-80,28,-75,12,-46)))
        } catch (_: Throwable) {}
    }

    private fun openAdminModerationDialog(m: ChatMsg) {
        if (!chatManager.isAdmin) return
        val modal = chatAdminModal ?: return
        modal.removeAllViews()

        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            applyGlass(this, GlassKind.SURFACE, 26, 1.1f)
            isClickable = true
        }
        box.addView(TextView(activity).apply {
            text = StrVault.d(51828, byteArrayOf(18,78,-125,-117,-5,-8,77,-102,-109,5,64,-119,3,39,-88,101,29,49,-119,-121,-111,-99,78,28,88,-57,112,-46,56,42,12,7,-76,39,91,108,-89,123,-95,103,71,-18))
            setTextColor(Color.WHITE)
            textSize = 16f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            gravity = Gravity.CENTER
        })

        val metaText = buildString {
            append(StrVault.d(54865, byteArrayOf(-53,54,37,-38,-38,-34,63,-103,74,-23,76,-27))); append(m.nickname); append("\n")
            append(StrVault.d(57902, byteArrayOf(-62,-4,11,-77,-34,-62))); append(m.fromHwid)
            if (!m.senderIp.isNullOrBlank()) {
                append("\n"); append(StrVault.d(60939, byteArrayOf(-90,96,-121,33))); append(m.senderIp)
            }
        }
        box.addView(TextView(activity).apply {
            text = metaText
            setTextColor(Color.argb(215, 215, 232, 255))
            textSize = 12f
            typeface = monoFont()
            setPadding(dp(10), dp(10), dp(10), dp(10))
            applyGlass(this, GlassKind.CARD, 14, 1f)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(10); bottomMargin = dp(12)
        })

        box.addView(createSecondaryButton(StrVault.d(49387, byteArrayOf(-4,63,59,62,-122,-59,-51,-40,8,-68,-92,-60,-127,-25,-30,26,-116,92,-120,-126,41,64,50,-68,45,29,45,-3,-91,-91,109,37,41,-57,-42,43,-104,39,-63,-57,26))) {
            copyMsgTextToClipboard(m.text)
            modal.visibility = View.GONE
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(8)
        })

        box.addView(createSecondaryButton(StrVault.d(3976, byteArrayOf(106,-81,49,-42,51,-74,50,79,32,-77,89,59,-52,-80,-69,81,90,54,-9,-52,72,105,107,-10,72,23,101,73,81,5,83,-114,-55))) {
            chatManager.adminDeleteMessage(m.id)
            modal.visibility = View.GONE
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(8)
        })

        if (!m.isMine && m.fromHwid.isNotEmpty()) {
            box.addView(createPrimaryButton(StrVault.d(7013, byteArrayOf(-39,-32,116,82,-98,-41,47,54,-47,-95,103,33,-120,-91,127,22,26,119,7,97,-6,113,-100,12,-97,2))) {
                chatManager.adminBanHwid(m.fromHwid, StrVault.d(10050, byteArrayOf(-46,83,-75,-74,-112,-91,-27,-59,-85,-52,-73,89,-104,1,97,-75,81,48,12,9,-67,-99,-119,-71,-58,-76,-75,-8,-14,-38,-115,-109,-125,86,-21,-50,113,2,44,-5,-39,-53,82,100,50,22)))
                modal.visibility = View.GONE
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(8)
            })
        }

        box.addView(createSecondaryButton(StrVault.d(13087, byteArrayOf(-3,-41,-96,-4,-7,75,-128,-20,-66,120,-24,39,-66,-63,32,-120,105,-114,-21,32,-74,-93,-44,51,-98,-127,-78,-7,71,-27,31))) {
            val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText(StrVault.d(16124, byteArrayOf(76,-69,99,-48)), metaText))
            showToast(StrVault.d(19161, byteArrayOf(-1,32,60,-104,-25,-99,-93,-127,85,-85,59,113,24,-30,-91,99,11,78,-118,-7,-91,-87)))
            modal.visibility = View.GONE
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(8)
        })

        box.addView(createSecondaryButton(StrVault.d(22198, byteArrayOf(-127,103,103,34,80,-2,-55,-123,8,85,-14,71,-77,-28))) {
            modal.visibility = View.GONE
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        modal.addView(box, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER
        ).apply {
            leftMargin = dp(22); rightMargin = dp(22)
        })
        modal.visibility = View.VISIBLE
    }

    private fun renderChatMessages() {
        val col = chatMessagesCol ?: return
        col.removeAllViews()

        val isDmTab = chatManager.currentRoom == StrVault.d(41226, byteArrayOf(-63,-23))
        val isDmThread = chatManager.currentRoom.startsWith(StrVault.d(44799, byteArrayOf(77,-51,-79)))

        if (isDmTab && !isDmThread) {
            val dialogs = chatManager.getDmConversations()
            if (dialogs.isEmpty()) {
                col.addView(TextView(activity).apply {
                    text = StrVault.d(48372, byteArrayOf(106,101,122,-24,45,126,24,-39,-121,20,86,66,-126,93,91,-64,-59,-93,-95,-127,67,-23,-77,39,125,-76,44,93,85,-73,-40,-51,34,-108,-98,-97,109,85,27,98,52,91,-121,-121,-64,39,-29,-58,83,-41,114,-10,-108,-10,-91,64,52,-21,90,-55,105,45,-86,-11,-115,-19,40,-96,-60,-109,4,61,-93,75,98,31,125,-106,90,86,61,-52,-54,-26,76,-113,-37,-95,1,-84,-73,-86,-83,85,111,-63,-99,16,-8,21,8,8,26,86,68,112,31,-125,24,49,-49,-60,78,-108,-55,50,-52,37,17,85,20,-120,-1,50,-14,-77,-55,27,60,-77,-18,68,57,-115,38,-82,103,-24,-101,6,-58,-21,110,-112,70,2,-25,77,6,115,99,-40,-113,-95,-15))
                    setTextColor(Color.argb(165, 210, 225, 255))
                    textSize = 13f
                    gravity = Gravity.CENTER
                    setLineSpacing(dpf(3f), 1.0f)
                    setPadding(dp(18), dp(42), dp(18), dp(24))
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                return
            }

            for (dlg in dialogs) {
                val prof = chatManager.profiles[dlg.peerHwid]
                val dispNick = prof?.nickname?.ifEmpty { dlg.nickname } ?: dlg.nickname
                val avBmp = prof?.avatarBitmap

                val capsuleRow = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(12), dp(10), dp(12), dp(10))
                    applyGlass(this, GlassKind.CARD, 22, 1f)
                    setOnClickListener {
                        chatManager.openDirectMessage(dlg.peerHwid, dispNick)
                        updateChatRoomTabsUi()
                        renderChatMessages()
                    }
                    attachSpringPress(this, 0.97f)
                }

                val av = CircularAvatarView(activity, theme()).apply {
                    val fb = dispNick.firstOrNull()?.uppercaseChar()?.toString() ?: "P"
                    setAvatarBitmap(avBmp, fb)
                }
                capsuleRow.addView(av, LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginEnd = dp(12) })

                val txtCol = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
                val topLine = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                topLine.addView(TextView(activity).apply {
                    text = dispNick
                    setTextColor(Color.WHITE)
                    textSize = 14f
                    typeface = Typeface.create(activeFont(), Typeface.BOLD)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

                if (dlg.lastTime.isNotEmpty()) {
                    topLine.addView(TextView(activity).apply {
                        text = dlg.lastTime
                        setTextColor(Color.argb(175, 210, 225, 255))
                        textSize = 10.5f
                        maxLines = 1
                    }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        marginStart = dp(6)
                    })
                }
                txtCol.addView(topLine)

                txtCol.addView(TextView(activity).apply {
                    text = dlg.lastText
                    setTextColor(Color.argb(195, 224, 236, 255))
                    textSize = 12.5f
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(2)
                })

                capsuleRow.addView(txtCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

                col.addView(capsuleRow, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8) })
            }
            return
        }

        if (isDmThread) {
            val dmHeader = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), dp(6), dp(12), dp(6))
                applyGlass(this, GlassKind.CARD, 16, 1f)
            }
            val backToListBtn = TextView(activity).apply {
                text = StrVault.d(51945, byteArrayOf(-73,104,49,-102,-125,66,32,-19,-71,-76,-23,86,113,116,116))
                setTextColor(Color.WHITE)
                textSize = 11.5f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
                setPadding(dp(10), dp(5), dp(10), dp(5))
                applyGlass(this, GlassKind.BTN_DARK, 12, 1f)
                setOnClickListener {
                    chatManager.backToDmList()
                    updateChatRoomTabsUi()
                }
            }
            dmHeader.addView(backToListBtn, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(10) })
            dmHeader.addView(TextView(activity).apply {
                text = chatManager.currentDmPeerNick.ifEmpty { StrVault.d(55518, byteArrayOf(-43,-27,-65,60,-125,61,-6,-111,-80,100,22,-120,-99,100,41,-70,41,-85,-67)) }
                setTextColor(theme().accentBright)
                textSize = 13f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            col.addView(dmHeader, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) })
        }

        val snapshot = synchronized(chatManager.messages) { chatManager.messages.toList() }
        if (snapshot.isEmpty()) {
            col.addView(TextView(activity).apply {
                text = StrVault.d(25235, byteArrayOf(-1,92,-80,-104,86,127,12,-76,-33,-49,-74,-104,92,37,-95,28,-121,-38,-28,-70,-45,-122,-92,-124,-16,112,-70,93,0,-116,-101,-50,-85,1,-16,-6,-26,4,4,-40,-112,25,-105,38,-16,96,72,90,-76,82,25,-124,-104,-87,-6,10,56,-23,-23,125,-76,-97,42,-109,14))
                setTextColor(Color.argb(150, 210, 225, 255))
                textSize = 13f
                gravity = Gravity.CENTER
                setPadding(dp(16), dp(40), dp(16), dp(20))
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            return
        }

        val maxBubbleW = (activity.resources.displayMetrics.widthPixels * 0.76f).toInt()
        for (m in snapshot) {
            val isMine = m.isMine
            val prof = chatManager.profiles[m.fromHwid]
            val baseNick = if (isMine) {
                bridge.getSavedNickname().ifEmpty { prof?.nickname ?: m.nickname }
            } else {
                prof?.nickname ?: m.nickname
            }
            val senderNick = if (m.isAdminSender) StrVault.d(28272, byteArrayOf(-41,-21,-41,-68,18)) + baseNick else baseNick

            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = if (isMine) Gravity.END or Gravity.BOTTOM else Gravity.START or Gravity.BOTTOM
            }

            if (!isMine) {
                val av = CircularAvatarView(activity, theme()).apply {
                    val fb = baseNick.firstOrNull()?.uppercaseChar()?.toString() ?: "P"
                    setAvatarBitmap(prof?.avatarBitmap, fb)
                    if (m.fromHwid.isNotEmpty()) {
                        setOnClickListener {
                            chatManager.openDirectMessage(m.fromHwid, baseNick)
                            updateChatRoomTabsUi()
                            renderChatMessages()
                            showToast(StrVault.d(59091, byteArrayOf(66,-33,-51,20,-31,53,18,-24,-80,-126,-121,86,-29,2,-67,0,-16,-4,104,-33,72,-13,-60,40,-50,79,-73,-108,-53,104,-1,52,-2,107,-42,-36)) + baseNick)
                        }
                    }
                }
                row.addView(av, LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(8) })
            }

            val bubbleMaxW = (maxBubbleW - dp(24)).coerceAtLeast(dp(180))

            val bubble = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                minimumWidth = dp(96)
                setPadding(dp(12), dp(8), dp(12), dp(8))
                applyGlass(this, if (isMine) GlassKind.ACTIVE else GlassKind.CARD, 18, 1f)
                setOnLongClickListener {
                    if (chatManager.isAdmin) {
                        openAdminModerationDialog(m)
                    } else {
                        copyMsgTextToClipboard(m.text)
                    }
                    true
                }
            }

            if (!isMine) {
                bubble.addView(TextView(activity).apply {
                    text = senderNick
                    setTextColor(if (m.isAdminSender) Color.parseColor("#FFD60A") else theme().accentBright)
                    textSize = 11.5f
                    typeface = Typeface.create(activeFont(), Typeface.BOLD)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(2)
                })
            }

            bubble.addView(TextView(activity).apply {
                text = m.text
                setTextColor(Color.WHITE)
                textSize = 14f
                isSingleLine = false
                setHorizontallyScrolling(false)
                maxLines = 50
                ellipsize = null
                maxWidth = bubbleMaxW
                setLineSpacing(dpf(2f), 1.0f)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))

            val metaFooter = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL or Gravity.END
            }

            val copyChip = TextView(activity).apply {
                text = StrVault.d(4664, byteArrayOf(-61,-50,93,37,123,-64,47,-68,-114,30,-118,-54,26,106,-46,122,58,-112,-128,65))
                setTextColor(Color.argb(225, 232, 244, 255))
                textSize = 10f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
                setPadding(dp(7), dp(2), dp(7), dp(2))
                background = GradientDrawable().apply {
                    cornerRadius = dpf(999f)
                    setColor(Color.argb(46, 255, 255, 255))
                }
                setOnClickListener { copyMsgTextToClipboard(m.text) }
            }
            if (!isMine) {
                val replyChip = TextView(activity).apply {
                    text = StrVault.d(47797, byteArrayOf(-34,-105,22,76,-114,63,27,73,117,-6,88,31,62,-46,24,63))
                    setTextColor(Color.argb(235, 224, 242, 255))
                    textSize = 10f
                    typeface = Typeface.create(activeFont(), Typeface.BOLD)
                    setPadding(dp(8), dp(3), dp(8), dp(3))
                    background = GradientDrawable().apply {
                        cornerRadius = dpf(999f)
                        setColor(Color.argb(56, 255, 255, 255))
                    }
                    setOnClickListener {
                        val snippet = m.text.replace("\n", " ").take(42)
                        val quotePrefix = "↪ @" + baseNick + ": " + snippet + "\n"
                        chatInputEt?.let { input ->
                            input.setText(quotePrefix)
                            input.setSelection(quotePrefix.length)
                            input.requestFocus()
                        }
                    }
                }
                metaFooter.addView(replyChip, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(5) })
            }
            metaFooter.addView(copyChip, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(6) })

            val timeLabel = if (chatManager.isAdmin && !m.senderIp.isNullOrBlank()) {
                m.timestamp + " • " + m.senderIp
            } else {
                m.timestamp
            }
            metaFooter.addView(TextView(activity).apply {
                text = timeLabel
                setTextColor(Color.argb(175, 225, 236, 255))
                textSize = 9.5f
                maxLines = 1
            })

            bubble.addView(metaFooter, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.END
                topMargin = dp(4)
            })

            row.addView(bubble, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))

            col.addView(row, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(8)
                leftMargin = if (isMine) dp(28) else 0
                rightMargin = if (isMine) 0 else dp(18)
            })
        }

        if (!isDmTab) {
            chatScrollView?.post {
                chatScrollView?.fullScroll(View.FOCUS_DOWN)
            }
        }
    }

    private fun openAvatarPickerModal() { animateModalShow(avatarPickerModal) }
    private fun openAdaptiveOverlay() {
        adaptiveResetUiAction?.invoke()
        animateModalShow(adaptiveOverlay)
    }

    private data class TrailPt(val x: Float, val y: Float, val tMs: Long, val strokeId: Int)

    private fun buildAdaptiveOverlay(): FrameLayout {
        val overlay = FrameLayout(activity).apply {
            setBackgroundColor(Color.argb(232, 5, 8, 18))
            visibility = View.GONE
            isClickable = true
            isFocusable = true
        }

        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            applyGlass(this, GlassKind.SURFACE, 28, 1f)
        }

        // Top header
        val titleTv = TextView(activity).apply {
            text = "✦ Адаптация сенсы"
            setTextColor(Color.WHITE)
            textSize = 18f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
        }
        val subTv = TextView(activity).apply {
            text = "Води пальцем по полю ниже — скрытое виртуальное пространство проанализирует твой стиль и соберёт конфиг 1 к 1"
            setTextColor(Color.argb(195, 224, 236, 255))
            textSize = 12f
        }
        card.addView(titleTv)
        card.addView(subTv, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(4); bottomMargin = dp(8) })

        // v127 Hardware + Hz + ROM Libraries Telemetry Box (shows exact phone, Hz lib & ROM lib!)
        val hwJson = try { JSONObject(bridge.getAdaptiveHardwareSummaryJson()) } catch (_: Throwable) { JSONObject() }
        val hwPhoneName = hwJson.optString("phoneName", android.os.Build.MODEL ?: "Android")
        val hwHzTier = hwJson.optInt("hzTier", 120)
        val hwTouchHz = hwJson.optInt("touchHz", 240)
        val hwHzLib = hwJson.optString("hzLib", "Hz${hwHzTier}AdaptiveLib")
        val hwRomName = hwJson.optString("romName", "Android")
        val hwEstLagMs = hwJson.optInt("estLagMs", 18)
        val hwRecChunk = hwJson.optInt("recChunk", 8).coerceIn(4, 14)
        val hwRecPred = hwJson.optInt("recPredict", 2).coerceIn(0, 5)
        val hwGainBias = hwJson.optDouble("gainBias", 1.0).toFloat().coerceIn(0.92f, 1.06f)
        val hwInertiaBias = hwJson.optInt("inertiaBias", 10).coerceIn(0, 30)
        val hwHzHint = hwJson.optString("hzHint", "")
        val hwRomHint = hwJson.optString("romHint", "")
        val hwWeaknesses = hwJson.optString("weaknesses", "")
        val hwWeakFixes = hwJson.optString("weaknessFixes", "")
        val hwSharpPolish = hwJson.optInt("sharpnessPolishPct", 0).coerceIn(-6, 6)
        val hwCatalogCount = hwJson.optInt(StrVault.d(22716, byteArrayOf(21,15,-76,54,-96,-28,65,6,-60,83,67,-41)), 10000)
        val hwIsTablet = hwJson.optBoolean(
            StrVault.d(26299, byteArrayOf(116,33,-25,84,-49,108,67,71)), false
        ) || activity.resources.configuration.smallestScreenWidthDp >= 600
        val hwFormFactor = hwJson.optString(StrVault.d(29882, byteArrayOf(-80,32,-49,-32,89,85,66,-43,-31,96,-28,126,-60,56,70)), if (hwIsTablet) StrVault.d(33465, byteArrayOf(-121,83,-29,-34,-87,-89,28,-37,124,93,-47,94,-93,-1,-94,-98,11,89,13,-1)) else StrVault.d(37048, byteArrayOf(31,-128,-19,33,15,-31,74,51,-14,-83,-121,-49,59,-85,-86,-8)))
        val hwDiagInches = hwJson.optDouble(StrVault.d(40631, byteArrayOf(-97,-90,-122,-48,93,-20,-72,30,39,-49,-79,-121,-15,-104)), if (hwIsTablet) 10.5 else 6.6)
        val hwSocName = hwJson.optString(StrVault.d(44214, byteArrayOf(-32,-119,82,-10,59,99,-101)), "")
        val hwGpuName = hwJson.optString("gpuName", "")
        val hwPanelType = hwJson.optString("panelType", "")
        val hwThermCeil = hwJson.optDouble("thermalCeilingC", 42.0)

        val hwInfoBox = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(9), dp(12), dp(9))
            applyGlass(this, GlassKind.CARD, 18, 1f)
        }
        hwInfoBox.addView(TextView(activity).apply {
            text = "${if (hwIsTablet) "📲" else "📱"} $hwPhoneName • $hwFormFactor (${String.format(Locale.US, "%.1f", hwDiagInches)}″) • ${hwHzTier} Гц (${hwTouchHz} Гц тач)"
            setTextColor(Color.WHITE)
            textSize = 12f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
        })
        if (hwSocName.isNotEmpty()) {
            hwInfoBox.addView(TextView(activity).apply {
                text = "🧬 $hwSocName • $hwGpuName • $hwPanelType • Лимит ${String.format(Locale.US, "%.0f", hwThermCeil)}°C"
                setTextColor(Color.argb(225, 224, 240, 255))
                textSize = 10.5f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(2) })
        }
        hwInfoBox.addView(TextView(activity).apply {
            text = "⚙ $hwRomName • $hwHzLib • Стек ~${hwEstLagMs}мс • Рек.: чанки $hwRecChunk, предикция $hwRecPred"
            setTextColor(theme().accentBright)
            textSize = 11f
            typeface = Typeface.create(monoFont(), Typeface.BOLD)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(3) })
        if (hwHzHint.isNotEmpty() || hwRomHint.isNotEmpty()) {
            hwInfoBox.addView(TextView(activity).apply {
                text = listOf(hwHzHint, hwRomHint).filter { it.isNotEmpty() }.joinToString(" ")
                setTextColor(Color.argb(195, 224, 236, 255))
                textSize = 10.5f
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(3) })
        }
        if (hwWeaknesses.isNotEmpty()) {
            hwInfoBox.addView(TextView(activity).apply {
                text = "🔍 Слабости (база 200k: 100k 📱 + 100k 📲): $hwWeaknesses"
                setTextColor(Color.parseColor("#FFD60A"))
                textSize = 10.5f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4) })
        }
        if (hwWeakFixes.isNotEmpty()) {
            hwInfoBox.addView(TextView(activity).apply {
                text = "🛡 Закрыто (120 мин стабильно): $hwWeakFixes"
                setTextColor(Color.parseColor("#4ADE80"))
                textSize = 10.5f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(2) })
        }
        card.addView(hwInfoBox, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(10) })

        // State for virtual-space calibration & testing
        var selectedPred = prefs.getInt("prof_v129_adaptive_auto_predict", hwRecPred).coerceIn(0, 5)
        var phase = 0 // 0 = collecting swipes, 1 = hidden testing/loading, 2 = ready!
        var collectedSamples = 0
        val targetSamples = 42
        var strokeCounter = 0
        val speedList = ArrayList<Float>()
        val jitterList = ArrayList<Float>()
        val dtList = ArrayList<Float>()
        var sumAbsDx = 0f
        var sumAbsDy = 0f
        var lastX = 0f
        var lastY = 0f
        var lastT = 0L
        var lastAngle = Float.NaN

        var solvedTuning = defaultTuningForProfile("adaptive_auto")
        var solvedInertiaPct = 22
        var testRunnable: Runnable? = null

        val statusTv = TextView(activity).apply {
            text = "Делай обычные флики и доводку пальцем (0%)"
            setTextColor(theme().accentBright)
            textSize = 12f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            gravity = Gravity.CENTER
        }

        // Capsule button container (with theme color + tint overlay + "✕" on the right!)
        val capsule = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(12), dp(10), dp(12))
            minimumHeight = dp(52)
        }
        val capsuleLabel = TextView(activity).apply {
            text = "Водите пальцем…"
            setTextColor(Color.WHITE)
            textSize = 14.5f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            gravity = Gravity.CENTER
        }
        val capsuleClose = TextView(activity).apply {
            text = "✕"
            setTextColor(Color.WHITE)
            textSize = 14f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(64, 0, 0, 0))
                setStroke(dp(1), Color.argb(95, 255, 255, 255))
            }
            setOnClickListener {
                testRunnable?.let { mainHandler.removeCallbacks(it) }
                animateModalHide(overlay)
            }
        }
        attachSpringPress(capsuleClose, 0.90f)
        capsule.addView(capsuleLabel, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(24) })
        capsule.addView(capsuleClose, LinearLayout.LayoutParams(dp(30), dp(30)))

        fun blendThemeTint(baseColor: Int, tinted: Boolean): Int {
            val r = Color.red(baseColor)
            val g = Color.green(baseColor)
            val b = Color.blue(baseColor)
            return if (tinted) {
                // Dark translucent tint ("под тонировкой") preserving theme hue!
                Color.argb(145, (r * 0.42f).toInt(), (g * 0.42f).toInt(), (b * 0.42f).toInt())
            } else {
                Color.argb(245, r, g, b)
            }
        }

        fun updateCapsuleAppearance() {
            val accent = theme().accent
            val bright = theme().accentBright
            val isReady = (phase == 2)
            capsule.background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(blendThemeTint(accent, !isReady), blendThemeTint(bright, !isReady))
            ).apply {
                cornerRadius = dpf(999f)
                setStroke(dp(1), if (isReady) Color.argb(215, 255, 255, 255) else Color.argb(85, 255, 255, 255))
            }
            capsuleLabel.alpha = if (isReady) 1.0f else 0.78f
            when (phase) {
                0 -> {
                    val pct = ((collectedSamples * 100) / targetSamples).coerceIn(0, 99)
                    capsuleLabel.text = if (pct == 0) "Водите пальцем…" else "Калибровка… $pct%"
                }
                1 -> {
                    capsuleLabel.text = "Тестирование сенсы…"
                }
                2 -> {
                    capsuleLabel.text = "Готово"
                }
            }
        }

        fun runHiddenVirtualSpaceSolveAndTest() {
            testRunnable?.let { mainHandler.removeCallbacks(it) }
            phase = 1
            statusTv.text = "Скрытый прогон и тест сенсы в виртуальном пространстве…"
            updateCapsuleAppearance()

            // Hidden virtual-space mathematical analysis:
            // Computes speed, tremor/angle jitter, and lowers gain (0.50..1.00) + adds 1:1 inertia compensation
            val avgSpeed = if (speedList.isNotEmpty()) speedList.average().toFloat() else 14f
            val avgJitter = if (jitterList.isNotEmpty()) jitterList.average().toFloat() else 0.25f
            val avgDt = if (dtList.isNotEmpty()) dtList.average().toFloat().coerceIn(4f, 18f) else 8.3f

            // Higher jitter or overly aggressive flick speed -> reduce gain down to 0.50..0.95 & boost inertia for 1:1!
            val jitterFactor = (avgJitter / 0.85f).coerceIn(0f, 1f)
            val speedFactor = ((avgSpeed - 10f) / 38f).coerceIn(0f, 1f)
            val predFactor = selectedPred / 5.0f

            // v178: softer adaptive gain to avoid overshooting on fast touch panels.
            // Keep a noticeable but moderate lift, with jitter reducing the gain.
            val sharpBonus = hwSharpPolish.coerceIn(0, 16)
            val tabletBoost = if (hwIsTablet) 0.012f else 0f
            val rawGain = (
                1.10f +
                ((hwGainBias - 1.0f).coerceIn(-0.015f, 0.025f)) +
                (sharpBonus * 0.0015f) +
                (speedFactor * 0.025f) +
                tabletBoost -
                (jitterFactor * 0.022f)
            ).coerceIn(1.07f, 1.18f)
            val gainInt = (rawGain * 100f).toInt().coerceIn(107, 118)
            val compInertia = (((1.00f - (gainInt / 100f)) * 55f) + (hwInertiaBias * 0.28f) + (predFactor * 3f)).toInt().coerceIn(4, 24)
            val optChunk = (hwRecChunk + (if (hwIsTablet) 1 else 0) + ((speedFactor - 0.5f) * 4f).toInt()).coerceIn(5, 15)
            val xyRatio = if (sumAbsDx > 10f && sumAbsDy > 10f) (sumAbsDy / sumAbsDx).coerceIn(0.4f, 1.8f) else 1.0f
            val padXBoost = if (hwIsTablet) 5 else 0
            val padYBoost = if (hwIsTablet) 3 else 0
            val optGainX = (106 + (if (hwIsTablet) 2 else 0) + (speedFactor * 3f).toInt()).coerceIn(104, 114)
            val optGainY = (105 + (if (hwIsTablet) 1 else 0) + ((1.0f - xyRatio) * 5f).toInt()).coerceIn(103, 112)
            val optPhaseLead = ((if (hwIsTablet) 124 else 118) + (sharpBonus * 1.1f).toInt() + (speedFactor * 16f).toInt() - (jitterFactor * 10f).toInt()).coerceIn(106, 146)
            val optMicroBoost = ((if (hwIsTablet) 28 else 25) + (sharpBonus / 2) + ((1.0f - jitterFactor) * 10f).toInt()).coerceIn(22, 42)
            val optSettleMs = (8 + (speedFactor * 5f).toInt()).coerceIn(7, 15)
            val optDz = if (avgJitter > 0.62f) 10 else 0
            val optNz = 0
            val optSnap = (5 + (sharpBonus / 4) + (jitterFactor * 4f).toInt()).coerceIn(4, 12)
            val optStraighten = (22 + (jitterFactor * 20f).toInt()).coerceIn(20, 44)
            val _hzEst = (1000f / avgDt).toInt().coerceIn(60, 240)

            solvedTuning = ProfileTuning(
                gain = gainInt,
                gainX = optGainX,
                gainY = optGainY,
                chunk = optChunk,
                predict = selectedPred,
                inertia = compInertia,
                phaseLead = optPhaseLead,
                microBoost = optMicroBoost,
                settleMs = optSettleMs,
                touchFilter = (28 + (jitterFactor * 42f).toInt()).coerceIn(20, 75),
                dz = optDz,
                nz = optNz,
                snap = optSnap,
                straighten = optStraighten,
                anchor = true,
                antiTremorRecoil = true
            )
            solvedInertiaPct = compInertia

            val finishTask = Runnable {
                if (!isUiAlive()) return@Runnable
                phase = 2
                statusTv.text = String.format(
                    Locale.US,
                    "✓ 13 параметров (%d Гц): %.2fx + Инерция %d%% • X:%.2f Y:%.2f • Чанки %d • Пр.%d",
                    _hzEst, solvedTuning.gain / 100.0, solvedInertiaPct,
                    solvedTuning.gainX / 100.0, solvedTuning.gainY / 100.0,
                    solvedTuning.chunk, solvedTuning.predict
                )
                updateCapsuleAppearance()
                // Smooth ready bounce on the "Готово" capsule when tint clears!
                capsule.animate().cancel()
                capsule.scaleX = 0.95f
                capsule.scaleY = 0.95f
                capsule.animate().scaleX(1f).scaleY(1f).setDuration(280L).setInterpolator(OvershootInterpolator(1.2f)).start()
            }
            testRunnable = finishTask
            mainHandler.postDelayed(finishTask, 1150L)
        }

        // Interactive Canvas with fading glowing ribbon trail behind finger!
        val trailPoints = ArrayList<TrailPt>()
        val trailCanvas = object : View(activity) {
            private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(26, 255, 255, 255)
                strokeWidth = dpf(1f)
            }
            private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(120, 225, 238, 255)
                textSize = dpf(13f)
                textAlign = Paint.Align.CENTER
            }

            override fun onDraw(canvas: Canvas) {
                super.onDraw(canvas)
                val w = width.toFloat()
                val h = height.toFloat()
                val step = dpf(32f)
                var gx = step
                while (gx < w) {
                    canvas.drawLine(gx, 0f, gx, h, gridPaint)
                    gx += step
                }
                var gy = step
                while (gy < h) {
                    canvas.drawLine(0f, gy, w, gy, gridPaint)
                    gy += step
                }

                val now = System.currentTimeMillis()
                val lifeMs = 380L
                val it = trailPoints.iterator()
                while (it.hasNext()) {
                    if (now - it.next().tMs > lifeMs) it.remove()
                }

                if (trailPoints.isEmpty()) {
                    val hint = when (phase) {
                        1 -> "Идёт скрытое тестирование сенсы…"
                        2 -> "Готово! Можно ещё поводить или нажать «Готово»"
                        else -> "Води пальцем здесь (флики и плавная доводка)"
                    }
                    canvas.drawText(hint, w * 0.5f, h * 0.5f, hintPaint)
                } else {
                    val accent = theme().accentBright
                    val r = Color.red(accent)
                    val g = Color.green(accent)
                    val b = Color.blue(accent)
                    for (i in 1 until trailPoints.size) {
                        val p0 = trailPoints[i - 1]
                        val p1 = trailPoints[i]
                        if (p0.strokeId != p1.strokeId) continue
                        val age = (now - p1.tMs).coerceIn(0L, lifeMs)
                        val frac = 1f - (age.toFloat() / lifeMs.toFloat())
                        if (frac <= 0.01f) continue
                        glowPaint.color = Color.argb((frac * 95f).toInt(), r, g, b)
                        glowPaint.strokeWidth = dpf(11f * frac + 2f)
                        canvas.drawLine(p0.x, p0.y, p1.x, p1.y, glowPaint)

                        corePaint.color = Color.argb((frac * 245f).toInt(), 255, 255, 255)
                        corePaint.strokeWidth = dpf(3.4f * frac + 0.8f)
                        canvas.drawLine(p0.x, p0.y, p1.x, p1.y, corePaint)
                    }
                    postInvalidateOnAnimation()
                }
            }

            override fun onTouchEvent(event: MotionEvent): Boolean {
                val now = System.currentTimeMillis()
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        parent?.requestDisallowInterceptTouchEvent(true)
                        strokeCounter++
                        lastX = event.x
                        lastY = event.y
                        lastT = now
                        lastAngle = Float.NaN
                        trailPoints.add(TrailPt(event.x, event.y, now, strokeCounter))
                        invalidate()
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = event.x - lastX
                        val dy = event.y - lastY
                        val dist = kotlin.math.hypot(dx.toDouble(), dy.toDouble()).toFloat()
                        val dt = (now - lastT).coerceAtLeast(1L).toFloat()
                        if (dist >= 1.5f) {
                            trailPoints.add(TrailPt(event.x, event.y, now, strokeCounter))
                            if (phase == 0) {
                                speedList.add(dist / (dt / 8.3f).coerceAtLeast(0.4f))
                                dtList.add(dt)
                                sumAbsDx += kotlin.math.abs(dx)
                                sumAbsDy += kotlin.math.abs(dy)
                                val ang = kotlin.math.atan2(dy.toDouble(), dx.toDouble()).toFloat()
                                if (!lastAngle.isNaN()) {
                                    var diff = kotlin.math.abs(ang - lastAngle)
                                    if (diff > Math.PI.toFloat()) diff = (2.0 * Math.PI).toFloat() - diff
                                    jitterList.add(diff)
                                }
                                lastAngle = ang
                                collectedSamples++
                                val pct = ((collectedSamples * 100) / targetSamples).coerceIn(0, 100)
                                statusTv.text = "Анализ касаний в виртуальном пространстве: $pct%"
                                updateCapsuleAppearance()
                                if (collectedSamples >= targetSamples) {
                                    runHiddenVirtualSpaceSolveAndTest()
                                }
                            }
                            lastX = event.x
                            lastY = event.y
                            lastT = now
                        }
                        invalidate()
                        return true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        lastAngle = Float.NaN
                        invalidate()
                        return true
                    }
                }
                return super.onTouchEvent(event)
            }
        }.apply {
            background = GradientDrawable().apply {
                cornerRadius = dpf(22f)
                setColor(Color.argb(135, 10, 16, 30))
                setStroke(dp(1), Color.argb(72, 255, 255, 255))
            }
            clipToOutline = true
        }
        card.addView(trailCanvas, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(230)
        ).apply { bottomMargin = dp(10) })

        card.addView(statusTv, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) })

        // Adaptive Prediction selector (0..5)
        card.addView(TextView(activity).apply {
            text = "Адаптивная предикция (0–5 кадров)"
            setTextColor(Color.argb(215, 232, 242, 255))
            textSize = 12f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(8) })

        val predPills = ArrayList<TextView>()
        val predRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        fun refreshPredPills() {
            predPills.forEachIndexed { idx, tv ->
                val active = (idx == selectedPred)
                applyGlass(tv, if (active) GlassKind.ACTIVE else GlassKind.CARD, 999, if (active) 1.25f else 1f)
                tv.setTextColor(if (active) Color.WHITE else Color.argb(190, 224, 236, 255))
            }
        }
        for (pVal in 0..5) {
            val pill = TextView(activity).apply {
                text = "$pVal"
                textSize = 13.5f
                gravity = Gravity.CENTER
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
                setPadding(0, dp(9), 0, dp(9))
                setOnClickListener {
                    selectedPred = pVal
                    refreshPredPills()
                    if (collectedSamples >= targetSamples) {
                        runHiddenVirtualSpaceSolveAndTest()
                    }
                }
            }
            attachSpringPress(pill, 0.94f)
            predPills.add(pill)
            predRow.addView(pill, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (pVal < 5) marginEnd = dp(6)
            })
        }
        refreshPredPills()
        card.addView(predRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(14) })

        // Capsule click: only saves & applies when phase == 2 ("Готово" without tint)
        capsule.setOnClickListener {
            if (phase == 0) {
                showToast("Сначала поводи пальцем по полю выше")
                return@setOnClickListener
            }
            if (phase == 1) {
                showToast("Дождись окончания тестирования сенсы…")
                return@setOnClickListener
            }
            saveTuningObjectForProfile("adaptive_auto", solvedTuning)
            prefs.edit()
                .putInt("adaptive_inertia_pct", solvedInertiaPct)
                .putBoolean("adaptive_calibrated", true)
                .apply()

            animateModalHide(overlay)
            profileCardsContainer?.let { c -> populateProfileCards(c, loadMergedProfiles()) }
            selectTeleportPreset("adaptive_auto", silent = false)
            showToast(String.format(
                Locale.US,
                "✓ Адаптация сохранена: %.2fx + Инерция %d%% • Предикция %d",
                solvedTuning.gain / 100.0, solvedInertiaPct, solvedTuning.predict
            ))
        }
        attachSpringPress(capsule, 0.97f)
        card.addView(capsule, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        adaptiveResetUiAction = {
            testRunnable?.let { mainHandler.removeCallbacks(it) }
            phase = 0
            collectedSamples = 0
            speedList.clear()
            jitterList.clear()
            dtList.clear()
            sumAbsDx = 0f
            sumAbsDy = 0f
            trailPoints.clear()
            selectedPred = prefs.getInt("prof_v129_adaptive_auto_predict", hwRecPred).coerceIn(0, 5)
            statusTv.text = "Делай обычные флики и доводку пальцем (0%)"
            refreshPredPills()
            updateCapsuleAppearance()
            trailCanvas.invalidate()
        }
        updateCapsuleAppearance()

        val adScroll = ScrollView(activity).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(card, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
        overlay.addView(adScroll, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER
        ).apply { leftMargin = dp(16); rightMargin = dp(16); topMargin = dp(16); bottomMargin = dp(16) })
        return overlay
    }

    private fun openScreenCalibOverlay() { animateModalShow(screenCalibOverlay) }
    private fun openCustomColorModal() { animateModalShow(customColorModal) }
    private fun openTouchTestOverlay() {
        touchTestCanvas?.clearTrail()
        touchTestCoords?.text = StrVault.d(37188, byteArrayOf(-124,32,50,-46,71,-57,-68,45,50,84,-106,-33,24,117,55,-37,68,-9,-96,7,-98,-71,109,-47,41,-125,15,-93,80,-49,43,1,72,37,44,38,-85,-18,113,-32,-59,-30,67,-49,-30,-69,-63,-90,68,107,-51,-88,-73,118,24,-76,-115,-92,49,66,117,42,-70,22,-62))
        animateModalShow(touchTestOverlay)
    }

    fun onAvatarUriSelected(uri: Uri?) {
        if (uri == null) return
        runBg {
            try {
                activity.contentResolver.openInputStream(uri)?.use { input ->
                    val bmp = BitmapFactory.decodeStream(input)
                    if (bmp != null) {
                        val size = 256
                        val scaled = Bitmap.createScaledBitmap(bmp, size, size, true)
                        FileOutputStream(avatarFile).use { fos ->
                            scaled.compress(Bitmap.CompressFormat.PNG, 92, fos)
                        }
                        if (scaled != bmp) scaled.recycle()
                        bmp.recycle()
                    }
                }
                mainHandler.post {
                    if (!destroyed) {
                        refreshAvatarDisplays()
                        showToast(StrVault.d(37225, byteArrayOf(-24,-112,-118,-111,-70,-119,-126,-53,40,56,-14,-105,-128,50,-23,38,102,-43,-28,-87,-124,79,58,21,-88,7,109,-25,-85,-10,105,41,-118,-106,94,105,-95,114,-90,-47,-102,-30,115,86)))
                    }
                }
            } catch (_: Throwable) {
                mainHandler.post { if (!destroyed) showToast(StrVault.d(37262, byteArrayOf(110,-39,-73,93,-66,-96,85,-97,-16,-13,-12,-5,-52,-114,83,-29,-50,-87,62,85,-79,13,65,125,-39,27,58,-78,94,-113,-8,-52,0,-113,84,-28,-8,61,52,74,-124,20,-113,-113,-111,-3,31))) }
            }
        }
    }

    private fun refreshAvatarDisplays() {
        val nick = bridge.getSavedNickname().ifEmpty { "login" }
        val emoji = prefs.getString("avatar_emoji", "") ?: ""
        val fallback = emoji.ifEmpty { nick.firstOrNull()?.uppercaseChar()?.toString() ?: "P" }
        val img = if (avatarFile.exists() && avatarFile.length() > 64) avatarFile else null
        topAvatarView?.setAvatar(img, fallback)
        profAvatarView?.setAvatar(img, fallback)
    }

    private fun refreshShizukuIndicator(ready: Boolean = try { bridge.isShizukuReady() } catch (_: Throwable) { false }): Boolean {
        cachedShizukuReady = ready
        val col = Color.parseColor(if (ready) "#30D158" else "#FF453A")
        shizukuDot?.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(col)
        }
        shizukuStateText?.apply {
            text = if (ready) StrVault.d(37299, byteArrayOf(-120,23,15,99,93,64,-127,49,-118,-76,-40,-47,-62,13)) else StrVault.d(37336, byteArrayOf(39,115,-6,119,-109,50,-74,12,-56,91,112,5,13,59,54,-27))
            setTextColor(col)
        }
        if (ready && shizukuModal?.visibility == View.VISIBLE) {
            shizukuModal?.visibility = View.GONE
        }
        return ready
    }

    private fun requestAndRecheckShizuku() {
        val state = try { bridge.requestShizukuPermissionSmart() } catch (_: Throwable) { ShizukuManager.REQ_BINDER_DEAD }
        when (state) {
            ShizukuManager.REQ_ALREADY_GRANTED -> {
                refreshShizukuIndicator()
                shizukuModal?.visibility = View.GONE
                showToast(StrVault.d(37373, byteArrayOf(-88,-59,90,51,-63,72,-21,-30,-78,-19,52,-28,-36,68,93,-44,-83,-21,-90,64,64,80,-90,27,86,-59,-107,-46,40,-90,-113,-66,-64,-8,-36)))
            }
            ShizukuManager.REQ_DIALOG_LAUNCHED -> {
                // System Shizuku permission dialog is open — do NOT cover it with shizukuModal!
                // Wait for ShizukuManager.StateListener / onResume() once user taps "Allow".
                shizukuModal?.visibility = View.GONE
            }
            else -> {
                // Shizuku service itself is not running / binder dead
                refreshShizukuIndicator()
                shizukuModal?.visibility = View.VISIBLE
            }
        }
    }

    private fun checkInitialAuth() {
        val savedKey = bridge.getSavedKey()
        if (savedKey.isNullOrBlank()) {
            showAuthScreen("")
            return
        }
        val restored = try {
            bridge.tryRestoreNativeSessionAfterRecovery() && NativeGuard.isSessionActive()
        } catch (_: Throwable) { false }
        if (restored) {
            hideAuthScreen(immediate = true)
            pollLicenseExpiration()
        } else {
            // Hardened v143 Auth Gate: NEVER expose main UI before native 7-lock + server verification succeeds!
            showAuthScreen(StrVault.d(31309, byteArrayOf(-114,28,100,-41,-64,69,119,3,-39,80,36,20,123,-45,-61,-119,-123,17,119,-1,117,85,-28,-43,5,-106,-55,-50,-124,64,-37,-79,-105,-61,-117,-9,-35,-110,18,-90,-96,123,112,-102,38,-127,117,-35,77,-110,92,81,-14,-97,97,-86)))
            runBg {
                val res = bridge.verifyLicenseKey(savedKey)
                mainHandler.post {
                    if (destroyed) return@post
                    if (res.startsWith("OK|") && bridge.isSessionHardVerified() && NativeGuard.isSessionActive()) {
                        val lbl = res.substringAfter("OK|", StrVault.d(34346, byteArrayOf(-81,-50,34,95,-53,-106,-128,-3,105,-7,-20,-112,36,47)))
                        hideAuthScreen(immediate = true)
                        profSubVal?.text = lbl
                        topSubMini?.text = lbl
                        if (chEnabled) syncCrosshairConfig(silent = true)
                    } else if (res.startsWith("BANNED|") || res.startsWith("EXPIRED|") || res.startsWith("INVALID|")) {
                        showAuthScreen(res.substringAfter("|", StrVault.d(37383, byteArrayOf(62,83,-75,53,-19,91,-99,123,75,113,-25,-128,54,-107,125,35,114,54,40,-90,-10,-84,127,124,-42,105,103,-61,32,-109,19,-80,-109,-56,-93,103,-128,-29,-82,78,-37,54,-16,80,-84,-13,7,-7,19,-101,44,-46,41,-71,31,20,112,-57,-125,-91,-12,112,73,-4,127,39,8,87,-101))))
                    } else {
                        showAuthScreen(res.substringAfter("|", StrVault.d(40420, byteArrayOf(-32,27,-122,120,-24,-9,-15,13,-1,-100,-97,92,-75,-78,116,1,80,93,66,-76,23,-24,-37,-90,67,28,38,105,114,44,18,7,-16,23,81,35,-99,-96,28,-123,123,88,-119,-57,-5,122,86,103,93,44,-78,-110,29,27,5,-59,72,46,-68,-125,-80,-91,-75,-38,-2,-119,-118,50,-40,-74,14,110,-75,-11,-78,125,96,100,50,-91,66,102,4,-36,-9,123,-7,34,-91))))
                        mainHandler.postDelayed({ if (!destroyed && isAuthScreenShown) pollLicenseExpiration() }, 4000L)
                    }
                }
            }
        }
        mainHandler.postDelayed({
            if (!destroyed && !isAuthScreenShown && bridge.isSessionHardVerified() && !refreshShizukuIndicator()) {
                if (!bridge.isShizukuBinderAlive()) {
                    shizukuModal?.visibility = View.VISIBLE
                }
            }
        }, 1300L)
    }

    private fun pollLicenseExpiration() {
        runBg {
            val savedKey = bridge.getSavedKey()
            if (savedKey.isNullOrBlank()) {
                mainHandler.post {
                    if (!destroyed) showAuthScreen(StrVault.d(43457, byteArrayOf(-112,-34,21,17,40,22,-57,41,-39,-22,52,-128,-112,22,-64,-1,-42,-127,-124,84,33,-72,-65,-124,-111,125,-97,40,59,-93,89,-124,-85,-32,6,-93,117,-99,-87,119,-22,-16,74,70,107,124)))
                }
                return@runBg
            }
            val res = bridge.verifyLicenseKey(savedKey)
            mainHandler.post {
                if (destroyed) return@post
                if (res.startsWith("OK|") && bridge.isSessionHardVerified() && NativeGuard.isSessionActive()) {
                    val lbl = res.substringAfter("OK|", StrVault.d(37410, byteArrayOf(-86,96,11,45,-31,91,-15,88,122,36,-115,-109,-55,73)))
                    if (isAuthScreenShown) hideAuthScreen(immediate = true)
                    profSubVal?.text = lbl
                    topSubMini?.text = lbl
                    if (chEnabled) syncCrosshairConfig(silent = true)
                } else if (res.startsWith("BANNED|") || res.startsWith("EXPIRED|") || res.startsWith("INVALID|") || res.startsWith("NEED_AUTH")) {
                    // License/session is no longer valid: stop active PRO work before showing auth.
                    try { chatManager.disconnect() } catch (_: Throwable) {}
                    chatOverlay?.visibility = View.GONE
                    if (isMainTeleportOn) {
                        isMainTeleportOn = false
                        savePersistedStr("main_engine_power", "off")
                        refreshPowerStateUi(animate = false)
                    }
                    try { bridge.stopTeleport() } catch (_: Throwable) {}
                    try { TeleportNotifControl.dismiss(activity) } catch (_: Throwable) {}
                    showAuthScreen(res.substringAfter("|", StrVault.d(37447, byteArrayOf(13,21,1,-30,-65,37,23,10,77,23,121,-12,-93,-21,121,-18,87,36,-54,31,24,-16,36,42,-99,47,-66,-76,-115,-119,-36,114,-33,-28,-58,-106,108,-71,-83,-85,-97,109,-14,110,-74,-95,49))))
                } else if (!NativeGuard.isSessionActive()) {
                    try { chatManager.disconnect() } catch (_: Throwable) {}
                    chatOverlay?.visibility = View.GONE
                    showAuthScreen(res.substringAfter("|", StrVault.d(46494, byteArrayOf(-84,37,78,-56,83,-103,-83,36,-39,-12,124,125,-27,-37,-95,91,-32,46,-9,14,44,-76,-111,3,-23,53,-124,109,35,-72,-8,-86,-26,-36,-67,7,69,-111,54,28,45,1,-122,104,96,-93,120,-27,-61,-57,45,81,97,18,-119,81,46,-100,33,-82,121,-76,54,-86,95,21,54,4,3,40,99,-55,-51,-121,-125,5,-87,-30,-86,84,62,76,-123,-61,95,36))))
                }
            }
        }
    }

    fun onNotifEngineStateChanged(running: Boolean, @Suppress("UNUSED_PARAMETER") paused: Boolean, presetId: String) {
        if (destroyed) return
        if (presetId in injectProfileIds && presetId != currentPresetId) {
            currentPresetId = presetId
            savePersistedStr("active_preset", presetId)
            loadProfileTuningIntoEditor(presetId, pushToEngine = false)
            refreshPresetBadgesAndHighlights()
        }
        isMainTeleportOn = running
        savePersistedStr("main_engine_power", if (running) "on" else "off")
        refreshPowerStateUi(animate = true)
    }

    fun onServerPulseStateChanged(reachable: Boolean, reason: String) {
        if (destroyed) return
        if (!reachable) {
            if (isMainTeleportOn) {
                isMainTeleportOn = false
                savePersistedStr("main_engine_power", "off")
                refreshPowerStateUi()
            }
            if (bridge.getSavedKey().isNullOrBlank()) {
                showAuthScreen(reason.ifBlank { "Нет связи с сервером — все функции отключены" })
            } else {
                showToast("⚠ Нет связи с сервером — движок на паузе до восстановления сети")
            }
        } else {
            val savedKey = bridge.getSavedKey()
            if (!savedKey.isNullOrBlank()) {
                if (bridge.tryRestoreNativeSessionAfterRecovery()) {
                    hideAuthScreen(immediate = true)
                } else if (isAuthScreenShown) {
                    runBg {
                        val res = bridge.verifyLicenseKey(savedKey)
                        mainHandler.post {
                            if (destroyed) return@post
                            if (res.startsWith("OK|") && bridge.isNativeSessionVerifiedJs()) {
                                hideAuthScreen(immediate = true)
                            } else {
                                authErrorText?.visibility = View.GONE
                            }
                        }
                    }
                }
            } else if (isAuthScreenShown) {
                authErrorText?.visibility = View.GONE
            }
        }
    }

    fun showAuthScreen(reason: String) {
        isAuthScreenShown = true
        val ov = authOverlay ?: return
        ov.animate().cancel()
        if (reason.isNotBlank()) {
            authErrorText?.text = reason
            authErrorText?.visibility = View.VISIBLE
        } else {
            authErrorText?.visibility = View.GONE
        }
        ov.visibility = View.VISIBLE
        ov.alpha = 0f
        ov.animate().alpha(1f).setDuration(220L).start()
    }

    private fun hideAuthScreen(immediate: Boolean = false) {
        val verified = try { bridge.isSessionHardVerified() && NativeGuard.isSessionActive() } catch (_: Throwable) { false }
        if (!verified) {
            showAuthScreen(StrVault.d(49531, byteArrayOf(-5,-5,83,-127,81,-68,80,14,-48,-48,62,-21,-87,-107,26,75,23,-35,-102,102,126,103,-8,-18,-65,-122,-120,-46,-25,89,103,6,-43,-28,10,17,-23,-87,72,-75,72,108,-104,22,66,71,-70,-34,-56,9,-121,62,43,40,0,-66,74,72,-6,-35,90,-29,-102,2,98,-81,-118,0,87,-122,-31,95,-41,41,106,-12,-55,120,87,-2,-17,54,-113,97,8,-39)))
            return
        }
        isAuthScreenShown = false
        try {
            val imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.hideSoftInputFromWindow(rootLayout.windowToken, 0)
        } catch (_: Throwable) {}
        val ov = authOverlay ?: return
        ov.animate().cancel()
        if (immediate || ov.visibility != View.VISIBLE) {
            ov.visibility = View.GONE
            ov.alpha = 1f
            return
        }
        ov.animate().alpha(0f).setDuration(200L).withEndAction {
            if (!isAuthScreenShown) {
                ov.visibility = View.GONE
                ov.alpha = 1f
            }
        }.start()
    }

    private fun registerGyroSensorIfNeeded() {
        if (gyroSensorRegistered) return
        val sm = sensorManager ?: return
        val rotation = try { sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) } catch (_: Throwable) { null }
        val gyro = try { sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE) } catch (_: Throwable) { null }
        val accel = try { sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) } catch (_: Throwable) { null }
        hasRotationVectorSensor = rotation != null
        hasPhysicalGyroscope = gyro != null
        lastGyroEventNs = 0L
        var registered = false
        try {
            if (rotation != null && sm.registerListener(gyroListener, rotation, SensorManager.SENSOR_DELAY_GAME)) {
                registeredGyroSensors.add(rotation)
                registered = true
            }
            if (gyro != null && sm.registerListener(gyroListener, gyro, SensorManager.SENSOR_DELAY_GAME)) {
                registeredGyroSensors.add(gyro)
                registered = true
            }
            if (rotation == null && gyro == null && accel != null
                && sm.registerListener(gyroListener, accel, SensorManager.SENSOR_DELAY_UI)) {
                registeredGyroSensors.add(accel)
                registered = true
            }
        } catch (_: Throwable) {}
        gyroSensorRegistered = registered
        if (!registered) {
            hasRotationVectorSensor = false
            hasPhysicalGyroscope = false
        }
    }

    private fun unregisterGyroSensor() {
        if (!gyroSensorRegistered) return
        try {
            sensorManager?.unregisterListener(gyroListener)
        } catch (_: Throwable) {}
        registeredGyroSensors.clear()
        gyroSensorRegistered = false
        lastGyroEventNs = 0L
    }

    fun onRemoteConfigUpdated() {
        profileCardsContainer?.let { c -> populateProfileCards(c, loadMergedProfiles()) }
    }

    fun onCapsuleResult(resultJson: String) {
        try {
            val o = JSONObject(resultJson)
            if (!o.optBoolean("ok", true)) {
                val err = o.optString("error", "")
                if (err.isNotBlank()) showToast("Капсула: $err")
            }
        } catch (_: Throwable) {}
    }

    fun applySystemBarInsets(topPx: Int, bottomPx: Int) {
        if (topPx == insetTopPx && bottomPx == insetBottomPx) return
        insetTopPx = topPx.coerceAtLeast(0)
        insetBottomPx = bottomPx.coerceAtLeast(0)
        mainScrollColumn?.setPadding(dp(14), insetTopPx + dp(12), dp(14), dp(102) + insetBottomPx)
        val navLp = bottomNavBar?.layoutParams as? FrameLayout.LayoutParams
        if (navLp != null) {
            navLp.bottomMargin = dp(11) + insetBottomPx
            bottomNavBar?.layoutParams = navLp
        }
        val toastLp = toastView?.layoutParams as? FrameLayout.LayoutParams
        if (toastLp != null) {
            toastLp.topMargin = insetTopPx + dp(10)
            toastView?.layoutParams = toastLp
        }
        chatOverlayInner?.setPadding(dp(12), insetTopPx + dp(10), dp(12), insetBottomPx + dp(10))
    }

    fun onViewportResized() {
        viewportWidthPx = 0
        bottomNavBar?.post {
            syncLensGeometry(currentFloatTab)
            layoutPagesAtPosition(currentFloatTab, isDragging = false)
        }
    }

    fun handleBackPress(): Boolean {
        if (isAuthScreenShown) {
            return true
        }
        val modals = listOf(nickEditModal, chatOverlay, adaptiveOverlay, avatarPickerModal, screenCalibOverlay, touchTestOverlay, customColorModal, shizukuModal)
        for (m in modals) {
            if (m != null && m.visibility == View.VISIBLE) {
                m.visibility = View.GONE
                if (m === chatOverlay) {
                    animatedBgView?.resume()
                    hdBgView?.resume()
                    shaderFxView?.resume()
                }
                return true
            }
        }
        if (currentTab != 0) {
            snapToTab(0, animate = true)
            return true
        }
        return false
    }

    fun onPause() {
        unregisterGyroSensor()
        animatedBgView?.pause()
        hdBgView?.pause()
        shaderFxView?.pause()
        gyroRadarView?.pause()
        persistMasterConfigSilent()
    }

    fun onResume() {
        runBg {
            val hardOk = try { bridge.isSessionHardVerified() } catch (_: Throwable) { false }
            val natOk = try { NativeGuard.isIntegrityOk() && NativeGuard.isSessionActive() } catch (_: Throwable) { false }
            if (!hardOk || !natOk) {
                mainHandler.post { if (!destroyed) enforceAuthGateSentinel(hardOk, natOk) }
            }
        }
        registerGyroSensorIfNeeded()
        animatedBgView?.resume()
        hdBgView?.resume()
        shaderFxView?.resume()
        gyroRadarView?.resume()
        if (!refreshShizukuIndicator()) {
            ShizukuManager.tryRequestBinder(activity)
            mainHandler.postDelayed({
                if (!destroyed) refreshShizukuIndicator()
            }, 400L)
        }
        isMainTeleportOn = readPersistedStr("main_engine_power", "off") == "on"
        refreshPowerStateUi(animate = false)
        runBg {
            val wantOn = readPersistedStr("main_engine_power", "off") == "on"
            val explicitStop = try { bridge.isExplicitStopRequested() } catch (_: Throwable) { false }
            val daemonLive = try { bridge.isTouchRelayDaemonAlive() } catch (_: Throwable) { wantOn }
            if (wantOn && !explicitStop && !daemonLive && bridge.isShizukuReady() && !isAuthScreenShown && bridge.isSessionHardVerified()) {
                // User had engine ON and did NOT press OFF -> auto-heal relay if OS/OOM disturbed it!
                val t = readProfileTuning(currentPresetId)
                pushTuningToBridgeSync(t, pushNow = false)
                bridge.startTeleport(currentPresetId)
                mainHandler.post {
                    if (destroyed) return@post
                    isMainTeleportOn = true
                    refreshPowerStateUi(animate = false)
                    TeleportNotifControl.showActive(activity, currentPresetId)
                }
                return@runBg
            }
            mainHandler.post {
                if (destroyed) return@post
                val finalOn = if (explicitStop) false else (daemonLive || (wantOn && !bridge.isShizukuReady()))
                if (finalOn != isMainTeleportOn) {
                    isMainTeleportOn = finalOn
                    savePersistedStr("main_engine_power", if (finalOn) "on" else "off")
                    refreshPowerStateUi(animate = false)
                }
                if (finalOn) {
                    TeleportNotifControl.showActive(activity, currentPresetId)
                } else if (!TeleportNotifControl.isPaused()) {
                    TeleportNotifControl.dismiss(activity)
                }
            }
        }
    }

    fun onDestroy() {
        destroyed = true
        ShizukuManager.setUiStateListener(null)
        unregisterGyroSensor()
        animatedBgView?.release()
        hdBgView?.release()
        shaderFxView?.release()
        GleamSyncEngine.clearCards()
        gyroRadarView?.release()
        mainHandler.removeCallbacksAndMessages(null)
        navSyncSpring?.cancel()
        activeAccordionAnimators.values.forEach { it.cancel() }
        activeAccordionAnimators.clear()
        try { chatManager.disconnect() } catch (_: Throwable) {}
        ioExecutor.shutdownNow()
    }

    private fun showToast(msg: String) {
        val tv = toastView ?: return
        tv.text = msg
        tv.visibility = View.VISIBLE
        tv.alpha = 0f
        tv.translationY = -dpf(20f)
        tv.animate().alpha(1f).translationY(0f).setDuration(200L).start()
        tv.removeCallbacks(hideToastRunnable)
        tv.postDelayed(hideToastRunnable, 2200L)
    }

    private val hideToastRunnable = Runnable {
        val tv = toastView ?: return@Runnable
        tv.animate().alpha(0f).translationY(-dpf(18f)).setDuration(180L).withEndAction {
            tv.visibility = View.GONE
        }.start()
    }

    // Exact 1-to-1 Crosshair Preview Canvas matching drawCrosshairPreview() in index.html
    private inner class CrosshairPreviewCanvas(ctx: Context) : View(ctx) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
        private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }

        init {
            setLayerType(LAYER_TYPE_HARDWARE, null)
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width * 0.5f
            val cy = height * 0.5f
            val z = previewZoomFactor.coerceAtLeast(1f)
            val d = resources.displayMetrics.density * 0.85f
            val len = (sliderValues["sl_ch_len"] ?: 8) * 1.4f * z * d
            val thick = ((sliderValues["sl_ch_thick"] ?: 3) * 0.9f * z * d).coerceAtLeast(1.5f)
            val gap = (sliderValues["sl_ch_gap"] ?: 3) * 1.2f * z * d
            val dotR = ((sliderValues["sl_ch_dot"] ?: 3) * 0.8f * z * d).coerceAtLeast(2f)
            val alpha = (((sliderValues["sl_ch_op"] ?: 100) / 100f) * 255f).toInt().coerceIn(25, 255)
            val col = try { Color.parseColor(chColorHex) } catch (_: Throwable) { Color.GREEN }

            outlinePaint.color = Color.argb(alpha, 0, 0, 0)
            outlinePaint.strokeWidth = thick + 2.2f * z * d
            outlinePaint.style = Paint.Style.STROKE

            paint.color = Color.argb(alpha, Color.red(col), Color.green(col), Color.blue(col))
            paint.strokeWidth = thick
            paint.style = Paint.Style.STROKE

            fun line(x1: Float, y1: Float, x2: Float, y2: Float) {
                if (chOutline) canvas.drawLine(x1, y1, x2, y2, outlinePaint)
                canvas.drawLine(x1, y1, x2, y2, paint)
            }

            fun dot(r: Float) {
                if (chOutline) {
                    outlinePaint.style = Paint.Style.FILL
                    canvas.drawCircle(cx, cy, r + 1.2f * z * d, outlinePaint)
                    outlinePaint.style = Paint.Style.STROKE
                }
                paint.style = Paint.Style.FILL
                canvas.drawCircle(cx, cy, r, paint)
                paint.style = Paint.Style.STROKE
            }

            when (chType) {
                "dot" -> dot(dotR)
                "corners" -> {
                    val dist = ((gap + len) * 0.55f).coerceAtLeast(5f * z * d)
                    val leg = (len * 0.45f).coerceAtLeast(3f * z * d)
                    line(cx - dist, cy - dist, cx - dist + leg, cy - dist)
                    line(cx - dist, cy - dist, cx - dist, cy - dist + leg)
                    line(cx + dist, cy - dist, cx + dist - leg, cy - dist)
                    line(cx + dist, cy - dist, cx + dist, cy - dist + leg)
                    line(cx - dist, cy + dist, cx - dist + leg, cy + dist)
                    line(cx - dist, cy + dist, cx - dist, cy + dist - leg)
                    line(cx + dist, cy + dist, cx + dist - leg, cy + dist)
                    line(cx + dist, cy + dist, cx + dist, cy + dist - leg)
                    dot(dotR * 0.8f)
                }
                else -> {
                    line(cx - gap - len, cy, cx - gap, cy)
                    line(cx + gap, cy, cx + gap + len, cy)
                    line(cx, cy + gap, cx, cy + gap + len)
                    if (chType != "tshape") line(cx, cy - gap - len, cx, cy - gap)
                    if (chType == "crossdot") dot(dotR)
                }
            }
        }
    }
}
