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
import android.os.Handler
import android.os.Looper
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
        "hyper_direct", "direct_1to1",
        "vacuum_flick", "magnet_head",
        "stable_kalman", "stable_antidrift"
    )

    private data class ProfileTuning(
        val jerk: Int,
        val axis: Int,
        val dz: Int,
        val chunk: Int,
        val brake: Int,
        val hold: Int,
        val kalman: Int,
        val antiDrift: Int,
        val tapLock: Int,
        val median: Boolean,
        val recoilGrip: Boolean,
        val adaptiveDz: Boolean,
        val gameAware: Boolean
    )

    private fun defaultTuningForProfile(id: String): ProfileTuning = when (id) {
        "hyper_direct" -> ProfileTuning(
            jerk = 100, axis = 72, dz = 11, chunk = 58, brake = 18, hold = 4,
            kalman = 0, antiDrift = 0, tapLock = 0,
            median = false, recoilGrip = true, adaptiveDz = false, gameAware = false
        )
        "direct_1to1" -> ProfileTuning(
            jerk = 0, axis = 0, dz = 0, chunk = 60, brake = 0, hold = 3,
            kalman = 0, antiDrift = 0, tapLock = 0,
            median = false, recoilGrip = false, adaptiveDz = false, gameAware = false
        )
        "vacuum_flick" -> ProfileTuning(
            jerk = 92, axis = 0, dz = 18, chunk = 74, brake = 12, hold = 3,
            kalman = 0, antiDrift = 0, tapLock = 0,
            median = false, recoilGrip = false, adaptiveDz = false, gameAware = false
        )
        "magnet_head" -> ProfileTuning(
            jerk = 62, axis = 64, dz = 22, chunk = 62, brake = 18, hold = 4,
            kalman = 0, antiDrift = 0, tapLock = 6,
            median = false, recoilGrip = true, adaptiveDz = true, gameAware = false
        )
        "stable_kalman" -> ProfileTuning(
            jerk = 46, axis = 38, dz = 20, chunk = 62, brake = 16, hold = 4,
            kalman = 46, antiDrift = 22, tapLock = 5,
            median = true, recoilGrip = true, adaptiveDz = true, gameAware = false
        )
        "stable_antidrift" -> ProfileTuning(
            jerk = 42, axis = 56, dz = 24, chunk = 60, brake = 18, hold = 4,
            kalman = 30, antiDrift = 32, tapLock = 6,
            median = true, recoilGrip = true, adaptiveDz = true, gameAware = false
        )
        else -> defaultTuningForProfile("hyper_direct")
    }

    private fun readProfileTuning(id: String): ProfileTuning {
        val d = defaultTuningForProfile(id)
        val p = "prof_v88_${id}_"
        return ProfileTuning(
            jerk = prefs.getInt(p + "jerk", d.jerk).coerceIn(0, 100),
            axis = prefs.getInt(p + "axis", d.axis).coerceIn(0, 80),
            dz = prefs.getInt(p + "dz", d.dz).coerceIn(0, 200),
            chunk = prefs.getInt(p + "chunk", d.chunk).coerceIn(36, 80),
            brake = prefs.getInt(p + "brake", d.brake).coerceIn(0, 40),
            hold = prefs.getInt(p + "hold", d.hold).coerceIn(3, 12),
            kalman = prefs.getInt(p + "kalman", d.kalman).coerceIn(0, 100),
            antiDrift = prefs.getInt(p + "antidrift", d.antiDrift).coerceIn(0, 100),
            tapLock = prefs.getInt(p + "taplock", d.tapLock).coerceIn(0, 25),
            median = prefs.getBoolean(p + "median", d.median),
            recoilGrip = prefs.getBoolean(p + "recoil", d.recoilGrip),
            adaptiveDz = prefs.getBoolean(p + "adaptivedz", d.adaptiveDz),
            gameAware = prefs.getBoolean(p + "gameaware", d.gameAware)
        )
    }

    private fun saveCurrentEditorTuningForProfile(id: String): ProfileTuning {
        val t = ProfileTuning(
            jerk = (sliderValues["sl_custom_jerk"] ?: 100).coerceIn(0, 100),
            axis = (sliderValues["sl_custom_axis"] ?: 72).coerceIn(0, 80),
            dz = (sliderValues["sl_custom_dz"] ?: 11).coerceIn(0, 200),
            chunk = (sliderValues["sl_custom_chunk"] ?: 58).coerceIn(36, 80),
            brake = (sliderValues["sl_custom_brake"] ?: 18).coerceIn(0, 40),
            hold = (sliderValues["sl_custom_hold"] ?: 4).coerceIn(3, 12),
            kalman = (sliderValues["sl_custom_kalman"] ?: 0).coerceIn(0, 100),
            antiDrift = (sliderValues["sl_custom_antidrift"] ?: 0).coerceIn(0, 100),
            tapLock = (sliderValues["sl_custom_taplock"] ?: 0).coerceIn(0, 25),
            median = prefs.getBoolean("tgCustomMedian", false),
            recoilGrip = prefs.getBoolean("tgCustomRecoilGrip", true),
            adaptiveDz = prefs.getBoolean("tgCustomAdaptiveDz", false),
            gameAware = prefs.getBoolean("tgCustomGameAware", false)
        )
        val p = "prof_v88_${id}_"
        prefs.edit()
            .putInt(p + "jerk", t.jerk)
            .putInt(p + "axis", t.axis)
            .putInt(p + "dz", t.dz)
            .putInt(p + "chunk", t.chunk)
            .putInt(p + "brake", t.brake)
            .putInt(p + "hold", t.hold)
            .putInt(p + "kalman", t.kalman)
            .putInt(p + "antidrift", t.antiDrift)
            .putInt(p + "taplock", t.tapLock)
            .putBoolean(p + "median", t.median)
            .putBoolean(p + "recoil", t.recoilGrip)
            .putBoolean(p + "adaptivedz", t.adaptiveDz)
            .putBoolean(p + "gameaware", t.gameAware)
            .commit()
        return t
    }

    private fun setSyncedToggleProgrammatic(prefKey: String, value: Boolean) {
        prefs.edit().putBoolean(prefKey, value).commit()
        syncedSwitchRenderers[prefKey]?.forEach { r -> r(value, false) }
    }

    private fun shortProfileLabel(id: String): String = when (id) {
        "hyper_direct" -> "БРИТВА PRO"
        "direct_1to1" -> "ТОЧНЫЙ 1:1"
        "vacuum_flick" -> "ВАКУУМ-ФЛИК"
        "magnet_head" -> "МАГНИТ-ХЭД"
        "stable_kalman" -> "ЛЁГКИЙ СПРЕЙ"
        "stable_antidrift" -> "СТАЛЬНОЙ ЗАЖИМ"
        else -> "БРИТВА PRO"
    }

    private fun loadProfileTuningIntoEditor(id: String, pushToEngine: Boolean) {
        val t = readProfileTuning(id)
        setSliderValueProgrammatic("sl_custom_jerk", t.jerk)
        setSliderValueProgrammatic("sl_custom_axis", t.axis)
        setSliderValueProgrammatic("sl_custom_dz", t.dz)
        setSliderValueProgrammatic("sl_custom_chunk", t.chunk)
        setSliderValueProgrammatic("sl_custom_brake", t.brake)
        setSliderValueProgrammatic("sl_custom_hold", t.hold)
        setSliderValueProgrammatic("sl_custom_kalman", t.kalman)
        setSliderValueProgrammatic("sl_custom_antidrift", t.antiDrift)
        setSliderValueProgrammatic("sl_custom_taplock", t.tapLock)
        setSyncedToggleProgrammatic("tgCustomMedian", t.median)
        setSyncedToggleProgrammatic("tgCustomRecoilGrip", t.recoilGrip)
        setSyncedToggleProgrammatic("tgCustomAdaptiveDz", t.adaptiveDz)
        setSyncedToggleProgrammatic("tgCustomGameAware", t.gameAware)
        activeConfigEditorBadge?.text = shortProfileLabel(id)
        activeConfigEditorHeader?.text = "Активный конфиг: ${shortProfileLabel(id)} • настройки сохраняются отдельно"
        if (pushToEngine) {
            runBg {
                bridge.updateCustomInjectConfig(
                    t.jerk, t.axis, t.dz, t.chunk, t.brake, t.kalman, t.antiDrift, t.tapLock, t.hold,
                    t.gameAware, t.recoilGrip, t.adaptiveDz, t.median
                )
            }
        }
    }

    private fun resetActiveProfileToDefaults() {
        val id = currentPresetId
        val p = "prof_v88_${id}_"
        prefs.edit()
            .remove(p + "jerk").remove(p + "axis").remove(p + "dz")
            .remove(p + "chunk").remove(p + "brake").remove(p + "hold")
            .remove(p + "kalman").remove(p + "antidrift").remove(p + "taplock")
            .remove(p + "median").remove(p + "recoil").remove(p + "adaptivedz").remove(p + "gameaware")
            .commit()
        loadProfileTuningIntoEditor(id, pushToEngine = true)
        persistMasterConfigSilent()
        showToast("Стандартные настройки восстановлены: ${shortProfileLabel(id)}")
    }

    private val defaultProfiles = listOf(
        AimProfile(
            "hyper_direct",
            StrVault.d(25089, byteArrayOf(42,60,107,24,36,102,-21,5,-108,-94,115,-112,-126,92,23,56,61,-38,100,-28,47,-108,-50,-17,126,-29,20,-19,61,116,120,-73,-82,-102,-31,-92,108,-58,87,-35)),
            StrVault.d(25126, byteArrayOf(-12,4,-45,-104,74,-115,24,87,-26,24,33,73,-30,-15,100,127,63,-127,-20,34,61,-107,2,14,-71,-10,-66,-87,-56,107,105,122,82,-85,-27,-118,21,-128,114,65,33,-18,-106,13,-59,-81,48,-102,86,107,-118,54,-83,-73,108,-83,-94,91,38,95,-49,-83,19,63,-106,-64,-125,-46,16,-51)),
            StrVault.d(25163, byteArrayOf(102,66,-4,16,42,21,-36,-73,-2,-102,-66,44,28,-55,-30,-49,-2,17,83,-17,-80,115,56,-95,-82,86,-28,104,-92,124,65,-118,54,76,64,9,90,-39,96,-72,75,83,-30,6,-30,62,-114,-83,-120,-112,87,-8,-48,-7,-87,-102,63,110,18,93,34,78,-78,-57,114,-32,99,100,-72,60,109,-50,-112,-99,47,25,21,78,-124,-15,-99,31,-111,58,119,102,60,-76,43,-46,-31,-63,35,-9,96,59,13,40,-114,-19,-50,-123,-62,-109,59,46,64,-115,-18,81,96,100,60,10,-78,63,24,-124,70,-22,-112,-78,-1,113,-101,-96,-51,110,-20,-34,-41,-4,48,108,-28,49,21,-25,-83,3,122,-118,-83,-72,30,119,39,122,-36,35,53,1,-3,13,28,92,88,-41,-106,-53,86,-83,126,-26,-126,-36,126,-14,-40,99,33,122,-93,-101,122,-72,10,47,72,-39,-46,49,114,-95,-29,101,16,-60,-68,-14,-58,120,-1,-44,124,-35,-87,107,72,59,-17,48,-102,-26,9,-125,29,-95,-113,79,-57,14,40,-71,-47,-103,-53,-83,-50,-89,-68,7,-71,-65,-91,-113,-8,-104,93,-10,91,59,-48,-75,-80,88,-75,24,30,-88,30,54,32,-115,-23,22,43,-81,119,-6,24,-89,-45,-31,98,-93,-99,-1,113,-98,-31,75,-88,-73,-84,66,112,-61,-22,-58,-39,74,65,-50,-123,-63,-46,-7,-10,-37))
        ),
        AimProfile(
            "direct_1to1",
            StrVault.d(25200, byteArrayOf(-27,88,-128,106,-114,6,-5,0,-4,71,50,-31,73,-105,-18,88,52,20,-3,-21,-46,103,-117,-113,-52,-41,-53)),
            StrVault.d(25237, byteArrayOf(63,125,-19,100,41,113,15,16,102,102,-34,-2,55,52,-72,-72,28,-67,-67,12,25,2,-96,-40,32,25,103,37,69,-104,26,19,112,-108,82,79,93,61,53,-35)),
            StrVault.d(25274, byteArrayOf(-100,-126,67,-85,-76,-33,-14,-95,45,127,106,-24,96,-58,29,-13,-21,-29,-65,98,-87,-20,110,48,73,112,23,-121,-76,-53,35,-111,32,-119,125,119,-3,60,-91,-14,-45,-121,-31,-113,114,-99,-77,-58,-9,40,64,16,-110,-24,57,-40,41,12,-31,-18,-12,25,-77,23,-120,58,-73,114,123,-87,-61,124,-66,37,69,-101,-112,69,-20,-39,117,-95,71,87,-15,-10,-34,10,-112,2,-76,-19,-69,17,116,59,-118,32,-114,32,59,48,-114,120,-39,-85,3,-45,26,-90,16,125,-28,61,112,109,68,-53,53,57,-125,-118,-110,-5,80,-105,-70,25,-102,39,-64,54,123,40,-111,-5,-116,87,98,32,45,71,107,-25,-105,-13,-10,-14,-120,-37,58,-107,-17,-92,-75,-77,-21,-114,75,111,-88,-58,108,106,39,83,-91,-49,48,-55,-43,24,-110,8,85,49,-31,-20,-110,-125,101))
        ),
        AimProfile(
            "vacuum_flick",
            StrVault.d(25311, byteArrayOf(69,91,50,125,58,-58,-93,-52,-100,18,42,-71,0,-63,-2,-51,57,51,-49,-79,36,107,44,30,75,-91,-61,-11,-120,48,16,-68,6,-46,-49,95,24,-119)),
            StrVault.d(25348, byteArrayOf(9,-52,-72,-79,72,-103,97,111,39,39,20,49,121,67,-17,46,9,-48,121,-95,-70,-124,-18,-4,87,-29,-44,90,19,21,39,26,83,-59,37,-97,28,-122,-30,104,-89,106,-123,37,-54,-122,-89,100,42,102)),
            StrVault.d(25385, byteArrayOf(-25,-55,85,39,22,41,96,10,80,26,80,38,-99,-25,81,-54,-121,-55,-94,4,10,-98,-68,115,47,111,-97,96,50,24,63,51,-87,54,-13,-73,97,71,-79,107,26,107,-70,18,66,38,50,-38,60,-89,9,-42,55,124,109,-31,-77,52,85,11,-3,92,-112,31,77,52,59,-15,35,25,-15,-96,63,51,2,-106,-122,-108,-36,-7,35,-87,-84,86,100,75,17,126,46,-29,-22,-6,-127,99,51,34,-91,3,-98,119,-26,-112,105,1,-115,-33,9,-8,47,77,51,20,118,45,34,23,121,-61,-36,-85,108,-82,-109,8,-94,-61,-2,113,108,26,-6,4,-37,-112,-15,111,-126,121,79,-38,-93,76,1,-103,-117,-48,64,125,-109,21,110,56,110,118,40,-17,-17,-73,-71,43,-43,-66,-121,71,-75,121,-99,-70,124,26,-126,36,-69,-10,-65,84,50,-32,-118,-65,-3,-39,-55,58,-34,21,-122,-45,-48,-48))
        ),
        AimProfile(
            "magnet_head",
            StrVault.d(25422, byteArrayOf(106,-64,26,-111,-105,-79,-121,113,-79,43,6,117,61,34,-10,-24,101,-123,-20,11,78,111,-45,-93,118,-56,28,-42,-72,-3,29,-32,-59,-35,-72,-43,-89)),
            StrVault.d(25459, byteArrayOf(38,124,-4,102,-97,90,-78,-35,77,-45,-113,-78,-82,108,105,87,25,-32,-88,1,104,-125,-78,-101,123,-88,103,67,-67,-103,-123,84,-64,-104,28,-110,95,48,122,-22,20,-52,21,-49,29,-14,-30,18,-100,-16,52)),
            StrVault.d(25496, byteArrayOf(89,96,40,27,43,20,-59,122,-27,103,81,84,-122,-104,3,44,37,35,-40,32,21,-124,0,77,83,101,101,-84,-111,-31,79,6,-65,65,-45,-20,-87,-88,-65,63,1,8,-73,-26,-112,-115,45,-100,124,-31,-111,35,14,25,-111,-2,-89,117,113,36,29,83,-73,28,-84,-105,-124,44,11,1,-80,-87,110,-57,41,-127,125,-121,48,-71,41,-55,3,6,2,57,113,59,75,90,105,70,124,-96,-13,-47,-78,-50,-43,65,-48,101,-13,-107,-120,-108,-3,-51,-116,-95,106,-67,-44,66,-17,-31,-54,65,42,33,40,-126,82,-123,-73,-5,89,-36,-86,93,125,-13,67,-87,27,115,80,-3,97,59,13,-60,23,-81,-96,-24,-44,30,87,40,-34,-82,-15,11,-11,-110,-78,115,49,6,84,-34,-62,-77,-34,44,77,-39,66,61,103,85,-75,5,-17,105,78,117,-43,-97,111,14,-41,92,-47,-13,-39,-66,-110,86,78,-127,97,-108,-127,111,62,-38,-83,33,11))
        ),
        AimProfile(
            "stable_kalman",
            StrVault.d(25533, byteArrayOf(33,56,-85,-76,59,-49,69,-42,-52,48,-108,-54,61,123,-56,-48,-61,-47,-61,-126,20,-125,9,-46,-24,-47,90,-43)),
            StrVault.d(25570, byteArrayOf(118,-127,-84,87,58,125,-118,-77,-85,62,-37,99,-118,93,2,-29,60,80,-1,-57,-118,7,-28,34,-31,-106,-9,12,-14,-110,-80,57,7,39,48,81,47,115,28,-12,7,-78,-61,33,-69,-66,12,121,79,111,5,86,-83,-64)),
            StrVault.d(25607, byteArrayOf(56,87,110,-125,78,104,42,48,125,-65,-44,-37,13,111,-85,93,64,124,-125,107,-127,-123,-69,-105,-1,36,-67,-47,36,-112,21,74,80,-106,-28,109,-105,-6,-99,8,-99,35,-61,52,-14,-124,-70,40,45,-15,-49,-72,-7,35,127,-34,-51,-72,-68,32,-113,-22,13,-100,43,70,102,-11,-43,87,-78,11,-20,-109,-119,33,20,-80,-116,83,97,71,106,-38,-19,95,-46,-102,119,14,20,2,41,-89,-54,81,21,53,53,-1,58,120,10,-16,-75,-6,67,124,-7,-117,-11,-63,55,-31,106,-107,83,13,-125,58,42,77,-102,-67,-29,99,45,-96,21,-116,27,7,43,-11,-68,11,13,-117,54,-19,60,56,-49,-42,-112,-51,84,17,-53,112,46,-36,33,107,-102,123,-92,-31,115,14,56,-62,-88,-10,92,82,11,-27,-40,80,-83,-20,-65,-120,102,-73,104,-100,112,22,121,77,-48,-29,33,-56,-99,-83,120,117,-45,-1,-27,107,41,-23,-51,8,71,75,-62,-39,59,-69,-17,-88,-123,100,-52,-33,-80,77,9,-71,-62,-17,-90,-118,11,-102,-38,50,98,66,-33,-63,-119,-107,-17,-102,-47,80,-118,-60,-1,-12,-46,-7,60,-72))
        ),
        AimProfile(
            "stable_antidrift",
            StrVault.d(25644, byteArrayOf(-9,-45,34,106,10,93,-94,31,-95,4,-121,-33,-1,40,112,-103,119,20,89,116,-13,-78,118,-56,53,83,-99,-70,-128,96,126,112)),
            StrVault.d(25681, byteArrayOf(-91,-15,-13,-95,69,120,81,88,108,69,-40,80,-21,28,102,-29,111,-48,-5,-34,37,-69,-107,125,62,27,-66,44,-82,12,3,19,28,1,-76,-39,79,-96,70,96,-80,88,-67,47,21,105,64,-10,8,63,-9,54,-101,4,-85,56,56,-5,35)),
            StrVault.d(25718, byteArrayOf(34,-61,-96,-48,53,87,-64,-99,25,91,56,85,35,-100,23,-86,10,70,62,-10,-37,54,86,114,111,-43,-91,80,68,85,15,-107,-12,-25,-5,-64,60,58,66,-57,113,-82,-80,-67,-65,-92,-55,40,118,8,-110,-106,83,12,38,75,-38,-67,0,-64,-119,-106,120,-55,-37,1,110,99,50,-47,0,-34,21,77,-38,20,-19,-125,-114,31,-126,15,-124,-75,111,-69,45,2,-127,108,110,-13,61,114,81,-78,-78,4,57,0,26,-71,-94,-23,-105,-14,-90,-57,-81,33,-56,30,-121,114,118,-20,30,61,-70,-103,57,-118,-91,-2,49,-33,-65,87,-72,43,54,59,-94,-78,-114,-6,-44,64,123,-58,62,-15,-17,92,40,-112,42,113,67,-109,-67,112,80,83,50,-38,-114,12,15,-94,58,89,-5,48,-40,-31,-43,38,9,69,-127,33,-48,126,-90,42,-92,-44,95,94,-8,-53,44,83,-56,22,-116,85,24,-64,60,47,-42,-29,48,33,-56,-119,-118,-107,120,-42,-56,-99,53,98,-126,102,99,-55,-50,96,-30,43,-53,64,18,-47,98))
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
    private var shaderIndex: Int = readInitialOptionIdx("hd_shader", LiquidGlassCatalog.SHADERS.map { it.id })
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
    private val gyroListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            if (event.sensor.type == Sensor.TYPE_ACCELEROMETER && event.values.size >= 3) {
                val ax = event.values[0]
                val ay = event.values[1]
                val az = event.values[2]
                rawPitchDeg = Math.toDegrees(atan2(ay.toDouble(), sqrt((ax * ax + az * az).toDouble()))).toFloat()
                rawRollDeg = Math.toDegrees(atan2((-ax).toDouble(), az.toDouble())).toFloat()
                if (currentTab == 3) {
                    val p = rawPitchDeg - gyroOffsetPitch
                    val r = rawRollDeg - gyroOffsetRoll
                    gyroRadarView?.updateOrientation(p, r)
                    gyroPitchVal?.text = String.format(Locale.US, "%.1f°", p)
                    gyroRollVal?.text = String.format(Locale.US, "%.1f°", r)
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
    private var touchTestCoords: TextView? = null
    private var touchTestCanvas: TouchTestCanvasView? = null
    private var customColorModal: FrameLayout? = null

    private var insetTopPx: Int = 0
    private var insetBottomPx: Int = 0
    private var destroyed = false
    private var isAuthScreenShown = false
    private var cachedShizukuReady = false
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
            refreshShizukuIndicator()
            mainHandler.postDelayed(this, 6000L)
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
        checkInitialAuth()
        registerGyroSensorIfNeeded()
        mainHandler.postDelayed(statusRefreshRunnable, 600L)
        mainHandler.postDelayed(licensePollRunnable, 30000L)
    }

    fun getRootView(): View = rootLayout

    private fun initDefaultSliderValues() {
        val detectedHz = bridge.getDeviceMaxRefreshRate().coerceIn(60, 144)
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
            "sl_opt_fps" to detectedHz, "sl_opt_gpu" to 100, "sl_opt_edge" to 100,
            "sl_opt_mt" to 160, "sl_opt_ts" to 480,
            "sl_gyro_sens" to 180, "sl_gyro_hz" to 400, "sl_gyro_smooth" to 0,
            "sl_gyro_deadzone" to 2,
            "sl_custom_jerk" to 65,
            "sl_custom_axis" to 48,
            "sl_custom_dz" to 55,
            "sl_custom_chunk" to 60,
            "sl_custom_brake" to 20,
            "sl_custom_kalman" to 20,
            "sl_custom_antidrift" to 20,
            "sl_custom_taplock" to 12,
            "sl_custom_hold" to 5
        )
        defaults.forEach { (k, def) ->
            sliderValues[k] = prefs.getInt(k, def)
        }
        val initProf = readProfileTuning(currentPresetId)
        sliderValues["sl_custom_jerk"] = initProf.jerk
        sliderValues["sl_custom_axis"] = initProf.axis
        sliderValues["sl_custom_dz"] = initProf.dz
        sliderValues["sl_custom_chunk"] = initProf.chunk
        sliderValues["sl_custom_brake"] = initProf.brake
        sliderValues["sl_custom_hold"] = initProf.hold
        sliderValues["sl_custom_kalman"] = initProf.kalman
        sliderValues["sl_custom_antidrift"] = initProf.antiDrift
        sliderValues["sl_custom_taplock"] = initProf.tapLock
        prefs.edit()
            .putBoolean("tgCustomMedian", initProf.median)
            .putBoolean("tgCustomRecoilGrip", initProf.recoilGrip)
            .putBoolean("tgCustomAdaptiveDz", initProf.adaptiveDz)
            .putBoolean("tgCustomGameAware", initProf.gameAware)
            .apply()
    }

    private fun readPersistedStr(key: String, fallback: String): String {
        val v = try { bridge.loadUiStateNative(key, "") } catch (_: Throwable) { "" }
        if (v.isNotBlank()) return v
        return prefs.getString(key, fallback) ?: fallback
    }

    private fun savePersistedStr(key: String, value: String) {
        prefs.edit().putString(key, value).commit()
        try { bridge.saveUiStateNative(key, value) } catch (_: Throwable) {}
    }

    private fun readInitialThemeIdx(): Int {
        val raw = readPersistedStr("theme_idx", "0")
        return (raw.toIntOrNull() ?: 0).coerceIn(0, LiquidGlassCatalog.THEMES.lastIndex)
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
        shaderFxView?.release()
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

        val ccModal = buildCustomColorModal()
        customColorModal = ccModal
        rootLayout.addView(ccModal, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))

        val shModal = buildShizukuRequiredModal()
        shizukuModal = shModal
        rootLayout.addView(shModal, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))

        val auth = buildAuthOverlay()
        if (wasAuthVisible) {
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
            text = StrVault.d(26014, byteArrayOf(-4,71,-2,-43,6,-52,120,-109,103,92,108,8,101,11,113,-66,3,-77,-25,-50,101,-42,-25,14,-54,13,-28,25,-75,33))
            setTextColor(theme().accentBright)
            textSize = 11f
            tag = "mono_keep"
            typeface = Typeface.create(monoFont(), Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        headerLiveCoreBadge = coreTv
        bottomBar.addView(coreTv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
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
        showToast("Шейдер: ${opt.label}")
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

        var isOpen = prefs.getBoolean("acc_$prefKey", defaultOpen)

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
            prefs.edit().putBoolean("acc_$prefKey", isOpen).commit()
            applyGlass(chevron, if (isOpen) GlassKind.SPHERE else GlassKind.BTN_DARK, 999, 1f)
            animateAccordionSpring(bodyWrap, chevron, isOpen)
        }
        onExpandControllerReady?.invoke {
            if (!isOpen) {
                isOpen = true
                prefs.edit().putBoolean("acc_$prefKey", true).commit()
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

    private fun createCircleIconBtn(glyph: String, sizeDp: Int = 40, onClick: () -> Unit): TextView {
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
            prefs.edit().putBoolean(prefKey, next).commit()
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
            StrVault.d(26680, byteArrayOf(-127,25,107,-7,-75,-76,-108,46,-79,42,-120,118,28,-21,-100,-116,-91,-47,3,-5,108,124,121,-103,112,-78,-103,-85,-1,98,-100,-62,55,9,-83,99,127,42,125,82,106,-98,51,-112,-1,90,46,53,-20,2,25,32,-72,-59,118,49,-65,-10,-48,-117,-28,73,58,-76,50,16,-43,-33,85,-21,-69,13,90)),
            StrVault.d(26717, byteArrayOf(121,66,24,-92,111,61,-18,-81,-33,26,-101,-60,-122,-35,1,30,125,33,35,85,124,-13,118,-72,-56,-89,40,-19,117,55,115,-74,-115,62,55,-31,-25,-60,-106,-82,-5,33,46,52,-50,73,81,-46,-77,52,67,-94,-20,103,-61,5,-62,-79,45,19,104,51,47,-23,90,-22,-43,-21,-93,-105,-80,100,-50,100,-103,-79,-93,-102,109,-5,-99,-6,-96,123,-47,9,122,-21,-84)),
            "tgThermal", true
        ) {
            bridge.setHzThermalGuard(it)
            persistMasterConfigSilent()
            showToast(if (it) StrVault.d(26754, byteArrayOf(-19,-21,33,26,94,69,-128,-84,17,-125,26,-41,82,-94,-57,42,-123,-23,-52,4,-84,-32,120,-96,-31,-75,0)) else StrVault.d(26791, byteArrayOf(124,-87,44,-64,-20,-10,60,61,-43,-122,100,44,104,-86,-128,108,-33,-114,74,18,-108,114,-121,36,37,-59,24,-2,95)))
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

        body.addView(createSyncedToggleRow(
            StrVault.d(26828, byteArrayOf(15,12,45,94,-54,-67,-61,-113,107,61,-81,118,-32,-83,118,2,-65,-81,42,-61,31,-118,20,116,-81,-83,99,-21,53,28,14,-83,3,122,102,27,-73,64,85,-11,-57,-85,-76,46,-19,115,-17,116,42,14,126,-103,56,-18,-14,95,118,-40,92,40,59,-116)),
            StrVault.d(26865, byteArrayOf(57,67,-104,-88,87,-81,-2,96,10,2,63,-108,124,-26,-123,-3,-21,-116,50,88,-49,81,49,94,72,120,-79,59,-111,77,21,-21,-32,-97,32,-83,-57,55,73,30,41,54,88,-90,-33,-119,55,51,36,127,-21,72,-53,107,-70,-62,-58,76,-48,-9,-72,-105,-24,121,-73,66,-31,-78,-36,-80,-86,55,4,116,80,-120,4,-87,93,-18,-115,-33,53,-84,85,-69,-46,93)),
            "tgStealth", true
        ) {
            bridge.setStealthOverlayMode(it)
            persistMasterConfigSilent()
            showToast(if (it) StrVault.d(26902, byteArrayOf(-123,34,17,92,-91,97,49,-33,-24,-45,-32,-6,32,-119,19,92,33,-72,125,-36,-80,-50,50,66,106,91,-113)) else StrVault.d(26939, byteArrayOf(-60,109,4,-75,121,119,-37,-50,-50,-50,82,73,106,-113,-12,109,-82,-73,-101,79,120,1,-114,62,-123,103,-20,-82,-67)))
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
            badgeText = StrVault.d(27272, byteArrayOf(46,-107,94,117,30,-98,-17,-31,15,81,57,122,-44,43,84,-63,-94,-63)),
            defaultOpen = true
        ) { body ->
            val container = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
            profileCardsContainer = container
            populateProfileCards(container, loadMergedProfiles())
            body.addView(container)
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) })

        // Accordion 2: #accSensSliders — Dynamic Per-Profile Config Editor (switches automatically to active profile!)
        col.addView(createSpringAccordion(
            prefKey = "accSensSliders",
            iconGlyph = "🎛",
            title = StrVault.d(45313, byteArrayOf(56,-98,-88,-16,-44,72,36,-52,20,-123,-122,-29,-119,46,-36,-65,126,61,3,83,35,-53,123,-92,-18,-41,15,-10,96,-109,35,28,83)),
            subtitle = StrVault.d(45346, byteArrayOf(53,30,-108,-69,-79,106,126,-78,77,5,38,-110,-7,36,-101,0,-74,-112,122,-46,49,83,-107,55,37,124,64,-11,101,35,52,72,-119,-50,40,4,124,30,77,65,59,-7,-39,-69,103,-12,13,7,-15,-82,26,-40,-73,5,72,91,111,-115,109,-88,6,15,-107,5,-104,82,14,-106,-90,45,37,100,-51,54,-55,-32,113,30,118,-39,112,-59,-16,-77,120,73,80,-98,24,123,65,-57,84,-127,43,-57,45,-38,58,-7,-93,56,-95,-121,-109,97,-123,-50,-38,121,-96,0,75)),
            badgeText = shortProfileLabel(currentPresetId),
            defaultOpen = false,
            onBadgeCreated = { activeConfigEditorBadge = it },
            onExpandControllerReady = { opener -> openCustomAccordionAction = opener }
        ) { body ->
            val fmtPct: (Int) -> String = { "$it%" }
            val fmtDz: (Int) -> String = { String.format(Locale.US, "%.2f px", it / 100.0) }
            val fmtMs: (Int) -> String = { "${it} ms" }

            val pushCustomLive: (Boolean) -> Unit = { _ ->
                val t = saveCurrentEditorTuningForProfile(currentPresetId)
                persistMasterConfigSilent()
                runBg {
                    bridge.updateCustomInjectConfig(
                        t.jerk, t.axis, t.dz, t.chunk, t.brake, t.kalman, t.antiDrift, t.tapLock, t.hold,
                        t.gameAware, t.recoilGrip, t.adaptiveDz, t.median
                    )
                }
            }

            val activeHeader = TextView(activity).apply {
                text = "Активный конфиг: ${shortProfileLabel(currentPresetId)} • настройки сохраняются отдельно"
                setTextColor(theme().accentBright)
                textSize = 12f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
                setPadding(dp(12), dp(9), dp(12), dp(9))
                applyGlass(this, GlassKind.ACTIVE, 16, 1f)
            }
            activeConfigEditorHeader = activeHeader
            body.addView(activeHeader, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) })

            val alwaysOnNote = TextView(activity).apply {
                text = StrVault.d(27642, byteArrayOf(46,-91,-22,-62,27,51,-91,-48,119,1,-61,70,-87,24,-56,107,18,-58,-33,54,77,-2,111,102,-45,-87,95,-89,121,26,-84,-94,83,-68,-106,-88,-10,-75,59,56,44,-80,-76,35,12,60,-7,39,-92,104,-60,-41,29,-68,93,36,-70,39,-13,-113,-68,121,-43,8,-24,-101,-65,85,-101,-74,28,-3,106,-8,89,105,-123,10,-55,55,19,-61,-102,-111,28,100,18,-54,-46,118,65,-94,-36,41,122,-11,-127,12,50,1,-81,67,90,-46,-70,51,95,-8,17,-74,-4,-99,-45,-43,-4,-3,-101,45,-107,-117,39,-127,58,123,-60,60,37,7,-111,98,111,91,-112,83,-15,14,20,-25,-48,69,-33,45,-90,74,73,42,-126,125,-62,-88,80,31,-128,-127,-48,-50,87,62,125,100,47,-41,-23,87,49,-90,-63,-107,-124,-117,-51,-104,84,-19,85,-123,102,99,-95,48,-40,-120,-17,-58,-92,-24,-94,108,93,-77,-63,-71,-78,-89,-28,-128,2,123,48,-53,56,-19,-4,0,-89,39,-16,-31,70,35,-73,-57,64,-75,117,102,-128,111,-24,100,30,88,-86,-25,-53,-92,-124,-57,10,114))
                setTextColor(Color.argb(215, 190, 235, 255))
                textSize = 11.5f
                setPadding(dp(12), dp(10), dp(12), dp(10))
                applyGlass(this, GlassKind.CARD, 16, 1f)
            }
            body.addView(alwaysOnNote, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) })

            body.addView(createSectionEyebrow(StrVault.d(27679, byteArrayOf(22,28,72,89,60,-27,-99,-40,110,95,77,94,-83,-62,113,-97,111,115,-77,50,-75,-48,76,-91,-107,-30,87,79,-78,-15,120,79,14,-80,126,49,-94,-103,31,-105,-110,49,-29,7,75,7,-53,77,91,-58,93,-46,13,110,-122,-103,95,36,-87))))
            body.addView(createProSliderRow(
                "sl_custom_jerk",
                StrVault.d(27716, byteArrayOf(110,78,-36,61,-113,70,73,66,-14,-62,43,-46,118,-106,55,-99,-29,120,13,64,60,120,126,-117,121,-99,120,28,-123,125,-84,56,-51,-118,103,88,46,13,106,-65,-78,-34,0,-105,21,-48,-85,103,-88,-118)),
                0, 100, 1,
                StrVault.d(27753, byteArrayOf(29,-108,-44,33,-44,-58,-51,-83,101,107,81,-10,27,-87,116,-31,32,26,-117,93,89,110,-21,-102,106,83,68,-45,-101,126,-29,-124,45,-39,120,63,11,4,-111,-31,34,18,67,19,72,-109,90,50,3,92,125,-15,110,-101,-51,-26,-103,55,82,-72,3,-75,-65,-86,3,-33,88,87,-76,79,-62,-87,93,-39,-19,90,25,-100,40,88,63,29,25,76,-4,-69,-36,-103,37,53,-60,-11,-126,47,44,-114,30,-58,34,-113,99,-67,-65,-102,-46,-48,-51,12,86,-128,34,114,20,56,-4,125,-9,-124,-15,-78,32,-44,-104,126,108,-37,-26,-17,91,47,-62,47,25,-6,-44,89,5,-122,22,-51,-52,-14,30,-115,-44,-76)),
                fmtPct
            ) { pushCustomLive(true) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            body.addView(createProSliderRow(
                "sl_custom_axis",
                StrVault.d(27790, byteArrayOf(39,59,-128,51,-127,34,-13,86,-92,84,-24,-14,-70,106,-112,25,-10,-73,-118,-119,108,106,-50,-111,-124,-15,120,102,-122,8,53,-110,27,-18,63,-102,-128,105,100,-106,-122,2,102,69,-102,17,26,-46,42,-68,92,-9,33,-123,-1)),
                0, 80, 1,
                StrVault.d(27827, byteArrayOf(-80,79,-123,-116,25,-82,111,23,18,-95,-51,108,-83,-15,76,6,36,122,40,112,120,-108,-55,79,-92,-92,64,-30,-41,20,77,64,97,51,-24,58,68,45,-9,-16,6,-117,-117,74,-122,-111,-4,57,107,-49,55,13,-69,16,8,-35,-78,8,-54,104,-40,77,-26,36,-62,-4,-115,-65,-96,-40,73,-58,25,-51,92,-44,0,-121,-85,96,-61,-117,-65,41,-105,100,-112,-113,64,120,-22,11,-110,26,24,123,-10,-112,127,50,67,25,25,119,43,-80,-78,50,-46,30,-32,-56,-96,33,-47,-19,-32,-57,120,-101,-72,-72,74,-55,-80,-54)),
                fmtPct
            ) { pushCustomLive(true) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            body.addView(createProSliderRow(
                "sl_custom_dz",
                StrVault.d(27864, byteArrayOf(-104,82,36,72,89,-1,-27,-74,23,-33,3,89,94,-58,-37,80,103,-66,20,-87,16,99,72,63,4,-30,-52,42,76,-73,-41,39,31,-112,77,-20,70)),
                0, 200, 1,
                StrVault.d(27901, byteArrayOf(5,65,10,120,31,-38,-3,41,29,-79,-5,29,105,-2,120,112,-4,113,-80,-54,31,-89,110,117,-29,-69,78,-85,-127,125,-4,71,-79,118,-25,53,48,-59,-37,41,35,21,-8,24,-63,-59,-64,-14,-121,-77,-96,-105,57,34,80,55,51,34,-68,84,-45,61,-5,37,63,-27,-86,-55,80,-97,-88,-82,51,-57,58,7,-32,-52,4,-9,34,-116,-103,-43,-75,-56,-81,123,-34,52,121,-79,-38,48,-41,-25,68,14,116,76,-110,-22,31,-55,83,-33,-124,-104,-91,33,-19)),
                fmtDz
            ) { pushCustomLive(true) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            body.addView(createProSliderRow(
                "sl_custom_chunk",
                StrVault.d(27938, byteArrayOf(93,63,-48,14,-33,78,-87,47,3,-22,-12,85,41,-78,-88,54,71,9,8,66,20,33,-127,-47,76,-1,68,8,120,-71,-40,-50,-35,100,116,14,109,3,-36,16,18,-115,-67,56,126,81,-20,75,-40,-60,-84,69,35,-28,-122,-62,63,81,42,60,-95,-45)),
                36, 80, 1,
                StrVault.d(27975, byteArrayOf(14,77,-18,68,-55,-46,-58,64,-18,76,76,-3,-117,115,-96,80,3,-7,-42,-24,-2,-57,39,-116,67,-94,127,-70,-9,4,-42,96,-85,54,-124,-21,-116,-76,4,-3,35,-91,43,60,-72,-19,115,119,115,99,111,0,-98,122,-85,69,30,-40,-95,-56,-32,45,-97,44,-7,-35,18,-103,6,-71,-108,-87,74,96,33,-72,-23,-69,125,-122,69,122,51,-3,-117,-58,-9,5,125,-73,78,53,66,93,-6,-115,35,97,-85,117,123,123,-34,-13,-112,-73,-39,-40,-121,42,44,-23,44,-57,-25,-63,90,45,82,53,53,24,15,111,61,124,83,-111,105,-47)),
                { "$it" }
            ) { pushCustomLive(true) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            body.addView(createProSliderRow(
                "sl_custom_brake",
                StrVault.d(28012, byteArrayOf(114,38,-100,31,-14,44,70,97,51,124,44,52,-28,-23,-89,-26,-36,113,-82,-88,-23,69,-118,110,-4,67,-43,93,110,-12,-94,121,54,-120,-45,45,-35,53,-41,-33,-49,-124,19,-15,119,-51,91,-1,-34,-29)),
                0, 40, 1,
                StrVault.d(28049, byteArrayOf(-121,-110,-50,-10,-25,102,-38,100,75,-49,96,-72,-90,-81,-2,44,48,-125,91,-78,-3,105,-71,126,-26,117,108,91,71,123,-126,-2,-34,-112,105,47,37,-71,-102,15,92,-17,-103,-34,-60,24,-7,47,-95,-54,-61,-59,94,123,72,118,-1,105,80,51,-57,-103,83,-43,101,-28,18,-37,-47,-107,-19,54,-58,22,62,-13,-46,-102,4,-23,-16,-6,100,-79,35,6,51,-31,120,0,-2,-88,-17,33,110,-73,-125,-28,-107,96,-98,-107,30,101,-75,6,-69,-33,65,-128,-11,28,115,31,-30,-71,110,37,-121,52,110,24,125,-78,-96,58,-65,-39,107,108,-108,68,25,-41,-39,-26,85,-90,-57)),
                fmtMs
            ) { pushCustomLive(true) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            body.addView(createProSliderRow(
                "sl_custom_hold",
                StrVault.d(28086, byteArrayOf(86,-13,-48,97,75,25,9,108,-66,-102,109,-126,-43,-71,17,112,83,-21,29,31,-19,-51,122,-32,53,50,19,-63,23,-63,-53,-8,63,-124,-26,-70,-101,-87,6,80,59,52,-95,-58,-82,-119,-15,77,117,-49,1,-18,69,111)),
                3, 12, 1,
                StrVault.d(28123, byteArrayOf(13,-119,-61,-53,69,-13,-31,-37,-116,-111,111,38,-82,75,-89,31,-46,-123,-35,72,107,52,9,-98,80,-28,-25,-78,-53,26,-44,111,78,105,72,27,32,25,-4,24,-9,-7,-37,114,-47,-97,24,-76,16,114,-14,-19,-108,-54,-122,-55,-119,-108,-70,13,96,63,-96,-25,-112,41,-2,93,63,-31,-114,22,53,39,35,-9,126,-37,-64,121,-110,70,36,9,35,-109,-63,-5,-50,61,-31,-116,-20,-5,3,-68,-43,75,25,-28,-7,-127,84,-4,-60,-75,26,51,-96,28,-46,-51,-57,78,-59,93,-114,3,-25,77,-62,-24,-23,-75,-100,-70)),
                fmtMs
            ) { pushCustomLive(true) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            body.addView(createSectionEyebrow(StrVault.d(28160, byteArrayOf(46,-64,22,-109,-2,16,-34,-39,-3,-84,45,-56,-57,36,-67,120,115,-8,-77,66,84,45,37,-125,-73,110,15,-90,120,50,14,75,34,-17,5,127,2,-15,-63,-23,-24,-15,-85,27,-16,-128,-83,-116,50,1,72,-15,109,-68,-59,64,107))))
            body.addView(createProSliderRow(
                "sl_custom_kalman",
                StrVault.d(28197, byteArrayOf(76,-122,71,4,-76,-57,-73,-65,87,52,-105,-85,-103,-67,-22,-45,60,53,100,30,79,-115,-124,92,28,-105,60,-13,14,25,32,-126,12,12,38,55,100,40,27,-20,115,64,-117,16,-42,86,-64,11,-45,29,-128,-4,113,-57,-106,-29,-42,-90,-94,-89,-61,-90,84,-12,-91,5,7,-58)),
                0, 100, 1,
                StrVault.d(28234, byteArrayOf(103,94,1,-64,4,96,57,-111,48,100,-1,1,-48,-47,-56,19,80,80,-17,91,57,-37,-102,-74,-11,71,-66,-22,28,-101,28,1,-93,-39,-13,92,-62,-9,50,-44,11,109,51,121,49,41,-79,-95,12,-36,-4,-43,-54,-24,79,-104,-71,-21,56,117,84,16,109,98,107,-63,-90,54,123,-83,16,10,-83,-31,-50,-64,43,3,19,84,-116,47,-15,-122,116,74,-71,27,-36,48,53,-9,-91,127,-43,-36,-56,115,-58,51,114,18,86,-4,60,-100,-5,95,26,-58,119,96,-45,-31,101,-76,-10,-85,127,90,-1,108,26,86,53,-14,11,91,-66,-104,74,95,101,48,-70,121,-125,99,46,84,94,9,-17,-110,-31,49,34,-98)),
                fmtPct
            ) { pushCustomLive(true) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            body.addView(createProSliderRow(
                "sl_custom_antidrift",
                StrVault.d(28271, byteArrayOf(66,85,127,89,-107,-125,-44,-90,-48,-104,57,-73,4,107,-66,29,117,-85,-55,41,-61,109,-25,-39,84,21,117,51,56,57,-121,-56,-62,91,-35,-118,19,-7,95,84,104,124,-47,-117,112,-60,3,-128,-3,-122)),
                0, 100, 1,
                StrVault.d(28308, byteArrayOf(-107,-24,-3,45,41,28,-89,-110,-39,-12,127,14,-71,-7,-63,11,90,3,45,-31,-12,97,-4,-95,-29,-88,-69,-93,75,-112,86,118,124,-39,-86,-128,-32,-5,-54,-36,95,82,-17,-14,109,126,-127,60,-62,-106,-89,-9,-117,17,113,127,-53,-31,-60,-58,-19,44,-1,27,17,22,35,-49,85,70,-29,70,-61,-115,123,26,-62,49,-8,-2,-20,7,5,27,-39,-25,-128,-69,-82,-51,50,54,-36,100,21,-120,41,-44,16,117,118,48,62,34,-127,4,-22,-70,-37,77,-96,113,91,65,54,-20,-60,15,-22,-6,49,-68,107,58,55,72,-54)),
                fmtPct
            ) { pushCustomLive(true) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            body.addView(createProSliderRow(
                "sl_custom_taplock",
                StrVault.d(28345, byteArrayOf(14,-110,79,97,109,-21,-47,-53,123,105,61,42,63,104,99,-78,122,35,109,-120,-98,55,25,107,-103,40,39,106,-98,-3,-112,23,78,125,-76,54,-57,-92,45,116,95,28,-93,-65,84,-23,89)),
                0, 25, 1,
                StrVault.d(28382, byteArrayOf(127,120,-111,-50,28,-6,21,11,7,37,109,-121,-122,-96,-52,89,46,98,53,-37,108,28,-81,72,24,59,21,2,18,125,-84,36,-103,-27,-68,4,-89,104,-21,99,63,-18,-40,-66,82,-77,59,-47,-47,-14,17,47,-52,-73,-106,94,-122,34,-106,107,-74,122,84,3,68,79,-54,39,42,90,75,-120,62,70,7,-48,-8,81,112,-54,-6,53,-120,119,34,-34,-98,-126,-35,21,-13,107,-85,29,-60,-52,-5,-40,12,20,-111,-116,93,-44,-70,-56,124,35,38,-127,13,75,-116,-70,22,47)),
                fmtMs
            ) { pushCustomLive(true) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

            body.addView(createSectionEyebrow(StrVault.d(28419, byteArrayOf(-29,11,18,-88,88,-125,65,-121,-75,26,10,-30,48,-15,-71,17,58,54,117,-113,-44,-21,-48,95,-105,-112,38,87,-44,-125,-61,-11,-112,104,71,1,127,-41,-68,-114,-124,54,127,42,26,-101,18,-66,-36,-119,82,15,45,-119,-72,-72,70,71,-63,118,116,-71,-56,-45,116,-27,-68))))
            body.addView(createSyncedToggleRow(
                StrVault.d(28456, byteArrayOf(-19,99,-107,102,76,116,85,59,87,-101,60,3,-39,19,-77,124,70,63,-95,20,111,-61,100,-70,-5,18,72,70,54,51,117,33,-64,-42,-123,-98,-102,87,10,-112,-42,-93,-22,122,113,-34,118,-51,-19,118,15,90,59,-102,-76,66,-58,-110,43,-70,-33)),
                StrVault.d(28493, byteArrayOf(101,11,-126,-117,123,120,-23,76,-76,-42,58,-86,19,56,32,-80,-70,54,-99,-106,-128,1,106,-84,-95,-94,34,-51,7,-60,-117,8,19,104,-116,-7,-8,-85,-89,-28,-75,-32,-70,60,72,-105,101,84,-35,84,-71,-123,-95,-106,126,19,65,-86,-18,-88,15,23,-40,121,-113,-116,127,-11,-23,-107,-73,-37,127,101,-83,-62,120,29,-100,-64,125,15,-64,-15,-48,120,17,-84,38,125,-16,83,5,-108,-117,125,110,-43,65,-86,4,-48,17,106,-52,74,-107,57)),
                "tgCustomMedian", false
            ) { pushCustomLive(true) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            body.addView(createSyncedToggleRow(
                StrVault.d(28530, byteArrayOf(122,93,-97,-65,-69,56,-6,98,105,-88,-114,89,-71,-34,-91,70,76,-85,-39,-51,-49,42,-104,-54,-112,-79,-37,106,13,7,85,110,-117,37,26,97,-116,-26,6,-88,15,-27,105,-13,-97,-80,-113,100,17,-121,-7,55,3,4,122,73,-99,-93,17,-104)),
                StrVault.d(28567, byteArrayOf(-80,-88,7,-91,85,-32,86,122,-50,8,93,-11,34,-21,56,-99,9,-91,70,52,-100,84,38,56,-100,-123,76,126,1,-95,-84,-49,-107,112,39,-19,-105,106,81,13,-5,45,23,-35,-77,112,100,-12,-12,81,-67,110,-45,94,-94,77,-46,-37,-20,5,114,29,-37,62,-45,-110,61,9,95,79,-50,-103,18,-43,-97,-89,114,58,45,-87,-99,-50,-41,58,85,79,-13,60,36,-112,-34,18,-17,-83,108,96,-64,95,34,30,-121,-31,117,-85,-39,-7,27)),
                "tgCustomRecoilGrip", true
            ) { pushCustomLive(true) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            body.addView(createSyncedToggleRow(
                StrVault.d(28604, byteArrayOf(85,107,-3,102,-89,44,11,27,-45,5,-18,42,107,-61,26,-92,103,-74,-96,-44,-41,118,24,-8,-81,57,114,70,82,33,72,23,65,20,78,5,-124,-73,-60,-126,3,43,-114,-7,83,71,-76,79,-107,36,14,5,-109,38,-100,-104,58,72,-54,-29,-94,87,-90,-62,-116,26,27,-7,40,56,-91)),
                StrVault.d(28641, byteArrayOf(109,105,103,-56,-40,67,5,-88,70,18,116,62,-12,115,-96,107,-66,122,-66,35,114,-86,-85,127,39,69,-29,-115,59,60,64,100,-52,-5,-41,70,14,9,75,127,116,-34,58,-43,-83,-28,-90,15,9,-113,108,63,56,80,28,-122,3,13,-100,100,-51,83,-62,78,25,-47,95,-58,11,-54,98,-106,102,-50,-101,-12,31,-34,79,-5,-57,-117,-115,42,-102,-49,-71,108,-1,-14,-124)),
                "tgCustomAdaptiveDz", true
            ) { pushCustomLive(true) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            body.addView(createSyncedToggleRow(
                StrVault.d(28678, byteArrayOf(109,124,11,-98,-43,-123,7,-57,119,-58,-43,78,56,29,37,23,-96,74,53,47,-66,89,52,-102,1,115,122,35,-6,17,8,116,104,-73,-110,42,-100,-76,-127,-64,-1,-124,-13,110,-80,-78,94,-64,113,-31,-91,98,-110)),
                StrVault.d(28715, byteArrayOf(108,69,94,119,-23,35,102,46,-3,101,-113,0,-43,39,-80,103,-100,-123,41,61,29,-105,56,-90,-24,-74,112,26,36,-69,-115,-75,2,-35,6,40,24,54,-33,70,-109,-29,-34,-74,-13,25,-30,-94,42,-28,-78,-83,-19,119,-46,71,-36,-98,-117,-4,64,-99,126,-124,-21,-28,45,-94,-48,22,-102,-91,-60,74,89,-104,-95,-121,78,67,20,119,126,-81,5,89,-104,14,16,34,-110,-40,38,59,1,100,51,78,73,-128,22,-3,94,107,-35,-75,-92,23,-30,41)),
                "tgCustomGameAware", false
            ) { pushCustomLive(true) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12) })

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
                Triple("hyper_direct", StrVault.d(29122, byteArrayOf(15,98,33,-63,56,38,-23,-90,-8,35,87,36,92,-42,-125,23)), StrVault.d(29159, byteArrayOf(2,-107,44,48,-54,-91,-104,112,-5,65,12,-123,-107,32,-74,18,-49,-113,-108,40,15,-26,-30,76,99,-19,-110,87,-124,124,-33,113,124,-5,-96,-63,-79,119,13,-61,50,28,-78,-26,3,89,66,93,-38,-26,-123,-39,65,-104,6,78,46,14))),
                Triple("vacuum_flick", StrVault.d(29196, byteArrayOf(58,8,44,117,73,-109,-27,-114,104,68,107,-49,59,105,-22,11,-100,-85,-37,-68,62)), StrVault.d(29233, byteArrayOf(-73,70,-28,85,-51,-62,-60,85,-110,95,-92,111,82,6,37,36,121,75,89,95,117,5,-67,-54,100,78,-83,-18,26,81,82,64,63,43,17,-44,118,-110,81,27,-72,83,2,-26,96,40,38,89))),
                Triple("stable_kalman", StrVault.d(29270, byteArrayOf(3,-100,-59,-2,-117,21,-105,51,-10,33,116,-122,-58,-71,-96,-91,85,-63,122,-50,-12,-60,88)), StrVault.d(29307, byteArrayOf(-106,-67,5,-76,51,102,22,18,32,-44,91,100,121,-26,-114,-93,-89,61,33,-57,109,-43,36,-12,-4,-44,-9,-91,77,94,120,12,62,11,87,96,42,-18,-112,-28,-27,-54,-91,100,-39,-13,58,-122,29,100,31,-80,-10,117))),
                Triple("magnet_head", StrVault.d(45448, byteArrayOf(76,118,115,-108,-15,99,80,11,66,-55,-18,105,-58,78,-32,-94,-32,-4,27)), StrVault.d(45482, byteArrayOf(120,-40,-84,-36,-128,33,38,7,-50,58,54,79,85,26,-106,-24,-125,-1,93,28,63,23,115,121,93,-10,18,103,109,-109,-3,-44,-92,-61,1,-66,57,67,-66,-58,-84,51,-59,78,-81,1,-41,1,-107,46,40,2,84,38,98,119,-11,87,-3,86,34,22,51,-20,-42,-5,-43)))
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

        // Accordion 4: #accBoostModules
        col.addView(createSpringAccordion(
            prefKey = "accBoostModules",
            iconGlyph = "⚡",
            title = StrVault.d(29418, byteArrayOf(-61,-26,-67,-98,-10,84,-77,-60,-72,-115,-70,50,43,-104,-20,17,-18,121,-59,38,93,103,52,-122,65,111,85,116,57,-36,117,38,48,92,-32,28,17,-40,-89)),
            subtitle = StrVault.d(29455, byteArrayOf(49,56,17,79,32,17,34,39,3,-103,-52,91,3,70,1,115,91,56,-31,-32,0,-89,86,-8,-70,2,-12,64,28,96,86,-94,37,68,-82,79,54,44,-35,12,96,13,78,-37,64,-99,-26,-20)),
            badgeText = null,
            defaultOpen = false
        ) { body ->
            addShizukuModulesBody(body)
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
                body.addView(rRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(bottomMb)
                })
            }

            addRatioRow(listOf(
                Triple("4:3", "4:3", StrVault.d(30491, byteArrayOf(75,120,-121,92,-18,-90,-99,-6,-45,-13,-61,-44,-97,-88,-69,-127))),
                Triple("PAD-WIDE", "PAD", StrVault.d(30528, byteArrayOf(28,65,-123,95,-36,-119,-32,-5,9,-111,17,52,-109))),
                Triple("5:4", "5:4", StrVault.d(30565, byteArrayOf(-3,-35,-120,-90,-86,-125,43,-69,-128,-36))),
                Triple("16:10", "16:10", StrVault.d(30602, byteArrayOf(-111,121,-124,-82,-37,-70,5,-95,-17,-110,119,-128))),
                Triple("1:1", "1:1", StrVault.d(30639, byteArrayOf(-40,-98,47,16,115,20,4,-93)))
            ), 8)
            addRatioRow(listOf(
                Triple("3:2", "3:2", StrVault.d(30676, byteArrayOf(36,60,125,122,-14,125,-42,-18,95,-54,87,-20,90,61))),
                Triple("16:9", "16:9", StrVault.d(30713, byteArrayOf(117,2,109,-26,79,85,-60,-13,-116))),
                Triple("SHRINK-84", "84%", StrVault.d(30750, byteArrayOf(-11,-32,-104,-34,-121,-106,-109,-45))),
                Triple("21:9", "21:9", StrVault.d(30787, byteArrayOf(-99,-35,-34,-126,84,119,-44,74,-6,16,-90,6)))
            ), 14)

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
                showToast("Шаг 1 ($currentStretchRatio) выполнен. Зайдите в игру и нажмите Шаг 2.")
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply { marginEnd = dp(8) })
            stepRow.addView(createSecondaryButton(StrVault.d(30935, byteArrayOf(-91,-1,54,-38,26,76,86,-115,86,96,17,118,84,-103,112,-48,-122,-46,-81,100,-31,-11,70,-100,-84,-22,43,-55,19,-87,3,94,-95,111,59,43,-84,121,5))) {
                bridge.startTeleport("STRETCH_FULL_RELEASE")
                showToast(StrVault.d(30972, byteArrayOf(-33,104,-79,-73,-58,111,-21,99,8,47,-12,98,-18,26,37,118,115,-111,-81,26,0,82,111,-34,59,-128,68,-63,124,121,78,88,-53,-86,98,-98,-1,55,-99,-21,121,24,-61,122,15,-118,40,39,-90,-28,-122,120,118,93)))
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
            body.addView(stepRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            body.addView(createSecondaryButton(StrVault.d(31009, byteArrayOf(-13,126,70,52,-37,25,56,-69,-71,-28,21,-85,114,-97,-68,43,-31,104,-62,-79,-80,-12,-40,124,-31,-82,-59,32,3,-26,105,-15,19,-122,33,-93,-91,-20,31,-11,-102,-79,-98,107,-34,-36,-98,-74,-28,-22,-16,0,-106,69,-68,-126,97,13,-103,26,-127,54,-78,-116,20,-128,63,-47,-89,53,99))) {
                bridge.resetResolution()
                showToast(StrVault.d(31046, byteArrayOf(127,17,11,-76,7,-76,-5,-105,-40,66,-115,-66,-5,-97,94,64,90,122,-45,101,112,103,57,-77,112,87,75,-52,-24,30,103,-118,35,-57,-36,122,102,-114,53,114,72,-6,46,91,95,-35,-5,-43,49,75,46,121,-116,25,110,37,-69,31,65,57,26,-5,-8,-10,-6,6,-120,121,68,116,31,23,6)))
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
        })

        return col
    }

    // =========================================================================
    // TAB 2: #tabBoost (БУСТЕР — 1-CLICK + 6 TAGS + 5 MODULES + 5 OVERCLOCK SLIDERS)
    // =========================================================================
    private fun buildBoostTab(): LinearLayout {
        val col = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }

        col.addView(createSpringAccordion(
            prefKey = "accBoostOneClick",
            iconGlyph = "🔥",
            title = StrVault.d(31342, byteArrayOf(123,-91,-113,-97,-67,118,16,88,-20,71,118,57,-64,-120,-73,71,70,-124,-54,-9,60,-32,-121,-91,-86,4,125,125,23,-2,-44,-97,33)),
            subtitle = StrVault.d(31379, byteArrayOf(-89,-16,117,-25,-125,-113,-95,-4,7,-57,-25,81,29,-127,79,-19,-6,127,44,73,11,-12,-37,12,-11,109,0,89,5,85,-77,78,-97,12,18,-124,96,88,-58,16,66,-63,-17,15,127,8,120,-100,57,-53,-62,-11,82,-55,-78,22,-100,-18,-127,-101,-95,100,98,50,-58,11,-105,-117,-7,-70,64,-47,-31,-119,-104,81,-72,-62,44,23,-51,4,-31,20,-104,6,-62,44,46,33,-83,39,-36,-50,116,1,113,-94,9,66,-4,62,-127)),
            badgeText = if (oneClickActive) StrVault.d(31416, byteArrayOf(113,51,-97,105,61,-51,-43,49,81,-1,116,108,41,-6,8,-23,-106,-68,119,-104,6,58,-51,102,110,106)) else "SKIAGL 72MB",
            defaultOpen = true,
            onBadgeCreated = { oneClickTweakStatusBadge = it }
        ) { body ->
            body.addView(TextView(activity).apply {
                text = StrVault.d(31453, byteArrayOf(-23,-93,-100,65,106,109,23,-125,-14,-95,7,-88,-61,-118,50,-87,-83,-8,-89,-78,-52,66,-22,-10,107,24,-37,-110,-79,-44,76,84,-66,28,46,-120,-113,6,26,105,-98,85,42,109,-85,-14,47,29,78,124,-31,79,1,18,98,24,-104,93,-121,120,-110,-94,-86,-81,-112,86,-23,-35,-117,98,-2,81,-39,-65,-106,-101,13,-60,126,116,-13,94,-11,32,-24,27,77,9,-8,-27,-100,-95,112,63,33,84,57,88,-51,-100,-115,-128,-87,-110,4,-119,-106,-100,-88,112,-67,-10,-47,-7,-106,35,102,15,-109,-108,-18,-46,50,20,-25,-43,-21,123,-64,32,-102,46,-17,36,-101,-42,-70,62,-55,-46,-119,-59,122,-65,78,-87,-67,65,53,-57,22,-54,24,-36,68,-18,41,90,-56,10,-43,57,8,93,-76,-10,62,41,-17,-13,-126,46,-87,-97,38,-28,0,105,-94,-46,111,-63,-14,2,30,12,-72,18,12,70,-82,-88,-102,111,-38,-75,93,-57,-3,-115,101,99,15,-100,30,105,-111,65,-100,-95,61,-93,113,53,-52,42,40,87,-93,51,-98,48,-76,-54,-58,7,18,120,-64,17,77,-8,-103,85,75,-16,116,78,56,-90,-83,-4,-108,-8,120,63,96,16,-3,29,113,16,-20,-119,94,-22,-93,32,-123,-6,20,75,-81,95,113,-85,-98,34,-113,-123,-77,-63,47,58,-61,105,43,103,-37,114,22,-117,-58,-88,-63,69,-55,72,96,-26,106,120,41,-28,-78,10,-67,114,-106,-22,-96,-107,-16,8,-123,-44,-58,119,-125,-74,58,11,92,-91,-3,-47,-14,-12))
                setTextColor(Color.argb(199, 232, 242, 255))
                textSize = 12f
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

            val tags = listOf(
                "SkiaGL + Multithread", "HWUI Cache 72MB",
                "Apps Freezer (Max 16)", "TCP Fast Window 60",
                "GPU Debug OFF", "Trim Caches 256M"
            )
            for (r in 0 until 3) {
                val tRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
                for (c in 0 until 2) {
                    val tagTv = TextView(activity).apply {
                        text = tags[r * 2 + c]
                        setTextColor(Color.WHITE)
                        textSize = 11f
                        gravity = Gravity.CENTER
                        setPadding(dp(10), dp(5), dp(10), dp(5))
                        applyGlass(this, GlassKind.CHIP, 999, 1f)
                    }
                    tRow.addView(tagTv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (c == 0) marginEnd = dp(6)
                    })
                }
                body.addView(tRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = if (r < 2) dp(6) else dp(12)
                })
            }

            body.addView(createPrimaryButton(StrVault.d(31490, byteArrayOf(115,-106,-115,-66,91,28,-63,-55,30,-10,-93,53,10,-38,-27,104,35,-17,46,-15,14,-90,-85,29,-111,102,-3,-120,74,105,-40,2,-113,56,56,-122,-115,-60,83,40,-43,13,23,100,-75,-26,-121,-100,-42,-117,17,41,2,-118,104,-92,-47,-76,6,-128,3,1,-58,-70,19,19,44,73))) {
                bridge.startTeleport("ULTIMATE_TWEAKS_1CLICK")
                oneClickActive = true
                savePersistedStr("one_click_tweaks", "1")
                oneClickTweakStatusBadge?.text = StrVault.d(31527, byteArrayOf(31,-49,-40,-79,35,-45,69,107,-16,-47,-11,12,-9,-92,-125,64,89,-74,-48,-19,33,13,-38,-7,-115,-36))
                persistMasterConfigSilent()
                showToast(StrVault.d(31564, byteArrayOf(-88,86,44,7,34,-45,-124,-44,78,73,-109,4,85,-77,-57,94,125,117,-61,-5,77,56,6,66,-28,119,119,38,-47,45,-17,72,-74,-43,-14,-55,-49,-15,30,-13,122,-127,-89,-16,82,18,-24,-102,55,-22,-102,113,53,113,-119,-17,3,-47,-85,44,-12,13,16,28,50,94,-117,96,-102,21,-59)))
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            val row2 = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            row2.addView(createSecondaryButton(StrVault.d(31601, byteArrayOf(-87,114,100,76,-49,49,-88,27,-23,35,-7,118,52,124,-53,-73,107,-81,126,18,88,19,42,-20,29,70,54,119,-54,3,-81,39,120))) {
                val info = bridge.performRamBoost()
                val parts = info.split("|")
                val msg = if (parts.size >= 3) "ОЗУ очищена: свободно ${parts[1]} МБ из ${parts[2]} МБ" else StrVault.d(31638, byteArrayOf(53,62,-64,-2,-66,-95,91,-122,-128,1,-100,34,-83,-25,-12,54,-92,51,-62,55,94,-83,113,-126,104,113,-48,48,34,22,92,-28,-90,-46,118,57,68,93,-67,50,61,-74,-31,-106,68,-48,-36,-1))
                showToast(msg)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply { marginEnd = dp(8) })

            val scanBtn = createSecondaryButton("Проверить устройство ($lastScanTier)") {
                val res = bridge.runSmartDeviceScan()
                val tier = res.split("|").getOrNull(1) ?: "ULTRA"
                lastScanTier = tier
                scanTierBadgeBtn?.text = "Проверить устройство ($tier)"
                showToast("Проверка завершена: профиль $tier")
            }
            scanTierBadgeBtn = scanBtn
            row2.addView(scanBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
            body.addView(row2)
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) })

        col.addView(createSpringAccordion(
            prefKey = "accBoostModulesBooster",
            iconGlyph = "⚡",
            title = StrVault.d(31675, byteArrayOf(-76,118,-120,64,-31,-20,122,-92,46,-75,-96,-78,-95,60,103,-66,-128,-64,-63,40,-70,-89,-30,-123,-82,-55,-122,11,32,-47,36,-43,-84,-96,89,-83,-111,-30,66)),
            subtitle = StrVault.d(31712, byteArrayOf(86,-38,-53,25,-25,-8,-64,114,-67,-20,120,-37,57,96,-53,97,-122,31,22,84,97,-15,-27,20,52,92,-95,-90,99,-37,98,-93,-23,22,-103,-58,76,-101,23,22,-117,-102,-125,-107,-47,6,-66,-32)),
            badgeText = null,
            defaultOpen = false
        ) { body ->
            addShizukuModulesBody(body)
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) })

        col.addView(createSpringAccordion(
            prefKey = "accBoostOverclock",
            iconGlyph = "⚙️",
            title = StrVault.d(31749, byteArrayOf(-118,-25,-113,-59,-55,99,48,-93,-125,-26,26,-33,9,-70,-108,-43,-25,12,-101,94,91,-71,55,70,-110,28,127,125,102,-38,53,107,119,-11,125,67,23,74,47,-15,-90,39,-53,31,-40,127,-3,83,-110,-2,-19,0,58,106)),
            subtitle = StrVault.d(31786, byteArrayOf(-23,-101,-76,-61,52,79,83,-99,59,-113,-61,-43,-126,9,121,41,-96,81,-65,78,-17,32,-122,0,-14,-13,74,13,104,-44,-126,-46,-18,88,20,111,-92,105,121,-43,-16,21,-29,-112,-75,15,-46,-49,-68,-109,106,126,-95,91,13,16,103,-103,-21,-48,-22,-45,-122,-63,90,93,-30,122,86,34,-120,42,-50,-60,57,-114,82,-69,94,-114,118,-74,97,-82,-18,38,-45)),
            badgeText = null,
            defaultOpen = false
        ) { body ->
            val onOptChange: (Int) -> Unit = { persistMasterConfigSilent() }
            val maxHzAllowed = bridge.getDeviceMaxRefreshRate().coerceAtLeast(144)
            body.addView(createProSliderRow("sl_opt_fps", StrVault.d(31823, byteArrayOf(-71,-40,-121,-87,103,48,-25,-64,-47,17,-96,-64,-7,-109,108,84,-47,26,-26,-116,-48,121,-116,-125,-6,126,121,-30,60,-6,3,-90,-30,122,48,-44,-27,92,-92,-125,-118,48,-5,62)), 60, maxHzAllowed, 1, formatter = { "$it Hz" }, onUserChange = onOptChange),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
            body.addView(createProSliderRow("sl_opt_gpu", StrVault.d(31860, byteArrayOf(-36,72,-83,40,121,-22,-65,98,54,-109,-50,75,77,122,-26,-30,26,-52,93,102,39,-117,120,9,-105,97)), 20, 100, 1, formatter = { "$it%" }, onUserChange = onOptChange),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
            body.addView(createProSliderRow("sl_opt_edge", StrVault.d(31897, byteArrayOf(23,95,-30,-57,86,109,-2,-105,21,-85,65,25,-65,4,-51,-98,-45,-43,-51,91,-103,66,-46,-84,113,-69,99,-88,93,-6,42,89,-111,54,-29,122)), 10, 100, 1, formatter = { "$it%" }, onUserChange = onOptChange),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
            body.addView(createProSliderRow("sl_opt_mt", StrVault.d(31934, byteArrayOf(121,109,60,104,-116,108,72,-32,-51,82,126,62,98,-89,-32,73,50,32,-12,83,72,-34,87,-89,-118,-37,-64,22,-65,94,38,-15,67,-105,65,-92,-117,98,78,-93,71,118,67,-57,87,-108,89,-70,-50,0,39,91,40,9,121,-112,-11,-83,55,103)), 50, 160, 1, onUserChange = onOptChange),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
            body.addView(createProSliderRow("sl_opt_ts", StrVault.d(31971, byteArrayOf(-7,-97,-81,-17,-83,103,9,98,15,51,38,-39,-52,99,40,82,90,88,37,-47,76,-26,101,53,116,104,-81,-81,-118,-56,64,33,-19,112,23,20,23,-124,-23,-80,9,-117)), 240, 480, 60, formatter = { "$it Hz" }, onUserChange = onOptChange),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12) })

            body.addView(createPrimaryButton(StrVault.d(32008, byteArrayOf(92,-108,79,111,-117,106,110,-79,-64,-54,13,-6,-12,50,24,-24,122,-124,-77,95,-56,44,23,77,2,110,56,82,-77,-121,-65,115,-12,-86,-92,-11,-89,-25,61,-112,8,32,78,96,-97,127,-126,49,-42,-67,-49,-102,-94,-22,107,-90))) {
                val fps = sliderValues["sl_opt_fps"] ?: 120
                val gpu = sliderValues["sl_opt_gpu"] ?: 100
                val edge = sliderValues["sl_opt_edge"] ?: 100
                val mt = sliderValues["sl_opt_mt"] ?: 160
                val ts = sliderValues["sl_opt_ts"] ?: 480
                bridge.setTouchSamplingBoost(true, ts)
                bridge.applyShooterOptimizer(fps, gpu, 1, edge, mt, 60, 1)
                showToast("Разгон $fps Гц и сенсор $ts Гц применены")
            })
        })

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
            prefs.edit().putFloat("gyro_off_p", gyroOffsetPitch).putFloat("gyro_off_r", gyroOffsetRoll).commit()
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
                prefs.edit().putBoolean("tgGyroFix", true).commit()
                syncedSwitchRenderers["tgGyroFix"]?.forEach { it(true, true) }
                updateGyroChipStyle(true)
                applyGyroToBridge(true, showMsg = true)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.4f).apply { marginEnd = dp(8) })

            btnRow.addView(createSecondaryButton(StrVault.d(32822, byteArrayOf(93,6,-89,62,41,-81,-116,-96,-103,-79))) {
                gyroEnabled = false
                prefs.edit().putBoolean("tgGyroFix", false).commit()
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

        val miniRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        fun makeMiniBtn(lbl: String, onClick: () -> Unit): TextView {
            return TextView(activity).apply {
                text = lbl
                setTextColor(Color.WHITE)
                textSize = 10.5f
                gravity = Gravity.CENTER
                minimumHeight = dp(34)
                setPadding(dp(10), dp(6), dp(10), dp(6))
                applyGlass(this, GlassKind.BTN_DARK, 999, 1f)
                setOnClickListener { onClick() }
                attachSpringPress(this, 0.94f)
            }
        }
        miniRow.addView(makeMiniBtn(StrVault.d(32933, byteArrayOf(-101,-94,-108,23,11,94,102,118,43,-97,42,-8,-121,-52,27,68))) { openAvatarPickerModal() },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(6) })
        miniRow.addView(makeMiniBtn(StrVault.d(32970, byteArrayOf(47,-86,-123,36,105,-77))) { cycleHdBackground() },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(6) })
        miniRow.addView(makeMiniBtn(StrVault.d(33007, byteArrayOf(13,-20,-112,10,-72,121,41,-126,-28,63,2,25,31,-122,101,-105,4,-124,74))) {
            hdBgIndex = 0
            savePersistedStr("hd_bg", "off")
            hdBgView?.setBgAsset("")
            m3BgLabel?.text = StrVault.d(33044, byteArrayOf(-82,41,-127,93,86,43,-125,125,-79,-117,43,57,12,94,-83,111))
            showToast(StrVault.d(33081, byteArrayOf(43,14,49,-13,8,-59,52,-23,-51,-101,-17,-111,77,120,15,-4,15,-22,87,22,51,43,-17,116,-20,-58,57,106,-88,114,113,93,15,40,-100,-108,-73,-74,-67,-14,49,-5,74,-24,-52,-87,-75,-47,71,14,-111,86,-61,72,-123,-106,-84,-3,-88,97,102,9,113,97,52,-127,-19,-63,-99,115,-105,18,-64,78,100,64,-32,-21,-49,-84,-84,98,-94,-6,-1,-37,-35,-34,113,-75,19,89,12,44,85,-12)))
        })
        headRight.addView(miniRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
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
                        prefs.edit().putString("avatar_emoji", em).commit()
                        refreshAvatarDisplays()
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
                    if (res.startsWith("OK|")) {
                        val subLabel = res.substringAfter("OK|", StrVault.d(34894, byteArrayOf(127,83,-73,-11,-116,-14,-54,-110,-6,-88,-68,-53,117,-111)))
                        nickInput.setText("")
                        keyInput.setText("")
                        hideAuthScreen(immediate = true)
                        buildFullInterface()
                        authOverlay?.visibility = View.GONE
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
    private fun runBg(task: () -> Unit) {
        if (destroyed) return
        try {
            ioExecutor.execute {
                if (!destroyed) {
                    try { task() } catch (_: Throwable) {}
                }
            }
        } catch (_: Throwable) {}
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

        var lastTier = ""
        profiles.forEachIndexed { idx, prof ->
            val tierHeader = when (prof.id) {
                "hyper_direct", "direct_1to1" -> StrVault.d(35116, byteArrayOf(-90,21,115,-85,-57,76,7,-48,-128,47,-79,60,69,63,122,10,48,79,83,-51,-69,-119,81,56,62,18,-50,17,-24,127,69,-115,46,36,64,29,-28,2,95,-31,-24,16,70,44,-95,-39,-6,37,117,41,-3,-121,61,-93,-125,57,117,-100,10,-23,12,107,126,111,30,-23,72,-126,-56,-127,19,123))
                "vacuum_flick", "magnet_head" -> StrVault.d(35153, byteArrayOf(-50,-117,-15,102,-56,-30,38,93,75,42,-59,-20,-74,104,-21,-27,122,45,-12,-78,-88,125,-102,-34,21,22,89,56,81,-40,-16,116,35,-5,-71,-110,107,21,-77,115,-70,-103,-76,-90,81,114,55,-85,42,20,50,32,116,75,-127,-61,-35,-109,-11,97,-91,59,-125,-52,43,12,-107,-74,-99,-65))
                "stable_kalman", "stable_antidrift" -> StrVault.d(35190, byteArrayOf(-81,-84,-60,-63,94,-4,53,64,48,105,71,72,-119,-68,-62,84,-75,29,21,95,110,50,26,43,63,-60,96,41,54,4,-80,18,20,22,-84,-34,106,28,31,-12,-50,-13,-128,20,-128,-17,-14,-48,67,52,1,91,20,124,41,-39,111,7,111,-124,16,33,-67,81,65,94,8,60,113,-102,-77,44,-38,-111))
                else -> StrVault.d(35227, byteArrayOf(67,-73,-118,83,-98,-116,33,84,-81,77,85,-14,26,100,-16,29,-73,68,-79,33,80,-10,-86,-89,-67,118,-23,-105,9,-29,106,51,43,90,-1,-118,-7,4,-40,51,-76,-101,41,20,-75,69,-92,90,-5,-115,47,-83,79,127,33,5,-32,-83,68,91,-1,104,-47,-67,29,-90,119,-90,57))
            }
            if (tierHeader != lastTier) {
                lastTier = tierHeader
                container.addView(createSectionEyebrow(tierHeader), LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = if (idx == 0) 0 else dp(8); bottomMargin = dp(4) })
            }

            val displayTitle = prof.label
            val displayDesc = prof.desc

            val card = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(13), dp(14), dp(13))
                setOnClickListener { selectTeleportPreset(prof.id, silent = false) }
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

            val arrow = TextView(activity).apply {
                text = "→"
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
            "hyper_direct" -> listOf(StrVault.d(35264, byteArrayOf(-60,-105,-52,-15,-23,7,-58,-9,-79,-104,73,68,45,-122,70,-113)), StrVault.d(35301, byteArrayOf(0,-33,-108,16,101,-66,52,43,-123,6,-41,84,97,-37,119,-19,5,7,-83,-23,96,77,-127,100,-95,37,-99,-24,107,73,96,-102,-68,-115,-33,-29,4,-25,-2,-92,-98,40,61,73,-82,-127,-19,-117,-48,-98,9,-122,-18,122,-67,-20)), StrVault.d(35338, byteArrayOf(-1,-121,-97,111,-73,-89,-67,-123,-13,-68,122,-68,-102,110,81,-102,-115,60,-15,-115,-86,48,-82,98,-18,-22,38,63,-89,100,99,114,18,-7,57,-8,57,-31,85,50,37,14,76,79,115,-50,74,88,-7,-101,109,97,116,20,-123,-17,18,59,-14,-114,-1,16,4,-86,-43,112,35,15,18,35,39,69,59,122,-8,-17,73,-50,73,-119,-57,-59,-39,-6,-95,23,96,-61,-81,-96,45,-70,69,35,62,8,39,124,6,-81,58,50)), StrVault.d(35375, byteArrayOf(-33,13,12,-54,127,121,114,65,51,31,-82,83,101,101,126,-23)))
            "direct_1to1" -> listOf(StrVault.d(35412, byteArrayOf(40,-12,48,122,80,-43,-19,-113,92,41,-78,18,27,72,-125,63)), StrVault.d(35449, byteArrayOf(12,55,56,57,-114,102,121,102,-21,2,-2,80,-13,-49,-17,-128,96,124,78,-88,9,-98,103,103,-104,-94,8,-54,-52,-93,97,37,-109,116,8,-124,24,58,-63,85)), StrVault.d(35486, byteArrayOf(-45,59,39,105,-49,3,33,106,-64,-121,23,-17,19,94,51,59,-13,-10,-27,-51,95,-21,-104,124,-67,16,-1,85,66,-49,6,-22,49,-45,30,47,-110,-78,-3,114,30,80,-15,-117,-67,32,0,53,69,-69,57,-26,-79,-88,73,-98,-48,36,8,35,51,-36,55,-57,118,-56,41,-93,29,-66,-62,108,89,-81,-66,36,-74,43,-110,-101,-16,2,-70,-9,44,-53,31,-28,96)), StrVault.d(35523, byteArrayOf(77,115,-62,-104,97,21,13,-57,-38,121,-41,-106,-15,18,24,61)))
            "vacuum_flick" -> listOf(StrVault.d(35560, byteArrayOf(8,24,96,-89,83,-96,12,92,-46,34,100,-74,-79,-32,13,3,83,0,-76,81,28)), StrVault.d(35597, byteArrayOf(94,-63,79,127,100,26,40,-53,-62,1,-9,24,111,-67,81,-108,-107,-53,-127,-22,81,34,15,51,116,33,-58,100,-33,-59,36,-127,-99,-54,121,114,65,3,91,-16,-106,57,19,62,-70,101,9,45,-36,126)), StrVault.d(35634, byteArrayOf(-106,111,-97,-18,-78,42,72,59,-108,15,-93,-110,19,61,-121,-91,115,124,11,98,-26,-63,60,110,94,-107,35,-52,-116,-76,-114,121,52,-9,107,-79,127,-123,-104,-15,-100,14,-122,-125,-21,-86,89,120,-26,56,64,117,-6,26,7,82,-5,-84,20,86,64,-19,38,-79,-29,-88,-3,-61,-53,-6,-31,-43,68)), StrVault.d(35671, byteArrayOf(-43,63,114,-96,-126,96,31,102,-64,76,-59,-48,101,-81,-122,2,117,-10,99,-7,-49)))
            "magnet_head" -> listOf(StrVault.d(35708, byteArrayOf(-72,62,64,-87,-2,-87,-121,-103,88,105,-23,-89,-13,-5,60,-12,40,-21,76)), StrVault.d(35745, byteArrayOf(-122,-91,87,-86,-127,6,-42,-6,-5,12,-55,77,53,24,-59,26,116,-126,-82,103,77,-35,-26,13,81,-105,122,59,108,-5,-79,111,51,-52,39,69,-124,-11,75,117,121,88,117,-119,-58,-82,31,37,123,-109,-88)), StrVault.d(35782, byteArrayOf(16,82,-12,99,-33,-78,62,48,69,-122,-73,114,-43,43,-118,15,-116,25,0,31,24,45,-57,-20,56,-45,45,-119,17,-33,-9,-55,122,125,-85,-114,7,89,-76,124,-21,83,-103,75,96,-30,18,17,-1,4,104,18,18,94,-100,18,-112,-104,-125,15,65,-112,39,-11,114,-97,81,100,6,-78,85,-22,-76,1,94,-71,8,88,6,-126,96,108,-4,-102,-39,17,125,-40,41,52,81,104,14)), StrVault.d(35819, byteArrayOf(-99,113,82,29,23,33,-28,69,105,47,-80,103,-49,-96,60,73,-100,47,64)))
            "stable_kalman" -> listOf(StrVault.d(35856, byteArrayOf(-38,-2,-26,-112,12,-78,23,-85,85,124,-52,32,2,126,-90,-98,-14,-87,-104,-75,97,26,80)), StrVault.d(35893, byteArrayOf(-102,-93,-21,-33,-86,-109,-85,126,25,41,0,-22,-44,-59,88,-56,59,1,51,50,-115,31,-124,-82,37,-66,-53,-95,74,-101,-62,-14,-73,12,-95,28,43,-59,-40,64,79,-46,-94,56,8,65,33,9,126,13,104,-57,-25,46)), StrVault.d(35930, byteArrayOf(98,58,64,4,-122,121,38,-19,-106,77,-19,-127,67,-25,-78,112,58,-61,-1,103,-112,-68,-111,-74,-116,38,-114,-98,40,48,42,105,-88,35,-82,-1,-78,19,110,-112,-124,-104,-98,54,-118,72,0,-14,-122,-97,-79,-20,0,-89,0,-21,-117,61,47,-41,-38,21,-17,81,-102,-13,-110,98,-59,92,-84,-97,51,-117,-44,-78,-70,-100,47,-125,-1,77,39,34,-95,-86,82,-94,-85,63,-57,5,-79,35,-51,-118,38)), StrVault.d(35967, byteArrayOf(-87,62,-26,71,36,-119,25,97,27,8,106,-109,36,-47,-64,87,-102,-60,-7,-123,76,81,-6)))
            "stable_antidrift" -> listOf(StrVault.d(36004, byteArrayOf(-70,68,62,-79,-105,61,-74,-3,116,-49,-66,25,-33,43,63,89,17,120,56,120,-52,97,-48,124,115,124,26)), StrVault.d(36041, byteArrayOf(-108,62,-3,127,125,-21,7,-124,-64,-114,49,29,-64,35,-33,46,12,-92,39,90,58,61,-119,-96,96,32,29,97,125,-15,101,63,35,-13,34,-113,16,-124,88,-107,72,-127,46,-98,-79,12,96,-25,-51,15,-1,-106,-115,38,99,27,21,114,-103)), StrVault.d(36078, byteArrayOf(-47,118,-128,38,-35,125,-39,2,-4,-43,43,36,-24,114,-94,17,33,66,-20,-78,84,-87,79,7,-121,-86,-102,9,-30,24,53,30,-94,38,104,-127,-43,105,-70,7,74,126,10,102,125,-15,-98,3,-85,26,43,114,-81,-76,-66,-70,-35,120,32,-108,-83,59,-20,97,-19,-102,-66,33,-36,120,127,22,4,115,-126,-13,111,-56,-82,-95,-95,83,-70,-49,-109,-68,-112,-43,-32,36,-73,25,17,-65,-31)), StrVault.d(36115, byteArrayOf(-97,71,-79,57,94,39,-43,-118,-62,-35,-69,103,-64,36,27,-28,37,-122,23,101,-26,-78,2,-10,88,44,111)))
            else -> listOf(StrVault.d(36189, byteArrayOf(92,-14,-43,-29,-38,52,-112,19,-70,61,59,-109,-34,87,80,73)), StrVault.d(36226, byteArrayOf(-70,-101,-28,73,-21,-53,-48,-40,102,-90,-70,-57,-41,-24,52,13,-72,46,-14,-111,-9,101,-57,62,109,92,60,46,-24,19,-86,-39,63,-123,-8,-108,9,-114,-73,-126,-33,27,-61,8,-13,81,-35,-13,-82,-58,-40,90,-94,54,-116,28)), StrVault.d(36263, byteArrayOf(-86,30,47,-30,3,-5,-121,53,-120,-82,-34,-29,113,107,-55,-56,-108,-97,-103,51,-27,-92,80,8,67,65,-38,36,-27,-69,8,90,33,75,86,86,-32,5,-27,-38,77,-93,-35,53,-5,-33,94,124,-127,113,-18,-76,68,99,49,29,-66,-113,86,1,68,126,81,60,81,56,34,34,-114,55,122,-82,-23,27,-117,32,-85,66,-19,47,-120,-68,48,74,96,-68,66,20,-70,-100,-114,89,112,27,-96,7,-101,-13,34,-57,-58,27)), StrVault.d(36300, byteArrayOf(-112,-43,96,-119,68,-28,-83,-69,3,-4,-54,-89,5,-53,19,28)))
        }
        liveScaleChip?.text = chipTxt
        headerLiveCoreBadge?.text = "ЯДРО: $coreTxt"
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
            showToast("Активен 1.00x инжект: ${profDeviceModeText?.text}")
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
            bridge.updateCustomInjectConfig(
                t.jerk, t.axis, t.dz, t.chunk, t.brake, t.kalman, t.antiDrift, t.tapLock, t.hold,
                t.gameAware, t.recoilGrip, t.adaptiveDz, t.median
            )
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
        prefs.edit().putString("ch_color", chColorHex).commit()
        refreshCrosshairUiState()
        syncCrosshairConfig(silent = false)
    }

    private fun setCrosshairMode(mode: String) {
        chType = mode
        prefs.edit().putString("ch_type", chType).commit()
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
        }
        return JSONObject().apply {
            put("schemaVer", 19)
            put("preset", currentPresetId)
            put("mainOn", isMainTeleportOn)
            put("ratio", currentStretchRatio)
            put("pixelScale", currentPixelScale)
            put("chEnabled", chEnabled)
            put("chType", chType)
            put("chColor", chColorHex)
            put("chOutline", chOutline)
            put("oneClickActive", oneClickActive)
            put("toggles", togglesJson)
            put("sliders", slidersJson)
        }.toString()
    }

    private fun persistMasterConfigSilent() {
        try {
            val js = buildMasterConfigJson()
            prefs.edit().putString("master_cfg_v19", js).apply()
            bridge.saveFullConfigJson(js)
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
            cfg.optString("ratio", "").takeIf { it.isNotBlank() }?.let { currentStretchRatio = it }
            val px = cfg.optInt("pixelScale", currentPixelScale)
            if (px in 50..100) currentPixelScale = px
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
                        prefs.edit().putString("master_cfg_v19", presetStr).commit()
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
    private fun openAvatarPickerModal() { avatarPickerModal?.visibility = View.VISIBLE }
    private fun openScreenCalibOverlay() { screenCalibOverlay?.visibility = View.VISIBLE }
    private fun openCustomColorModal() { customColorModal?.visibility = View.VISIBLE }
    private fun openTouchTestOverlay() {
        touchTestCanvas?.clearTrail()
        touchTestCoords?.text = StrVault.d(37188, byteArrayOf(-124,32,50,-46,71,-57,-68,45,50,84,-106,-33,24,117,55,-37,68,-9,-96,7,-98,-71,109,-47,41,-125,15,-93,80,-49,43,1,72,37,44,38,-85,-18,113,-32,-59,-30,67,-49,-30,-69,-63,-90,68,107,-51,-88,-73,118,24,-76,-115,-92,49,66,117,42,-70,22,-62))
        touchTestOverlay?.visibility = View.VISIBLE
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

    private fun refreshShizukuIndicator(): Boolean {
        val ready = try { bridge.isShizukuReady() } catch (_: Throwable) { false }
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
        return ready
    }

    private fun requestAndRecheckShizuku() {
        runBg { bridge.requestShizukuPermission() }
        mainHandler.postDelayed({
            if (destroyed) return@postDelayed
            if (refreshShizukuIndicator()) {
                shizukuModal?.visibility = View.GONE
                showToast(StrVault.d(37373, byteArrayOf(-88,-59,90,51,-63,72,-21,-30,-78,-19,52,-28,-36,68,93,-44,-83,-21,-90,64,64,80,-90,27,86,-59,-107,-46,40,-90,-113,-66,-64,-8,-36)))
            } else {
                shizukuModal?.visibility = View.VISIBLE
            }
        }, 350L)
    }

    private fun checkInitialAuth() {
        val savedKey = bridge.getSavedKey()
        if (savedKey.isNullOrBlank()) {
            showAuthScreen("")
            return
        }
        if (bridge.isNativeSessionVerifiedJs()) {
            hideAuthScreen()
            pollLicenseExpiration()
            mainHandler.postDelayed({
                if (!destroyed && !refreshShizukuIndicator()) {
                    shizukuModal?.visibility = View.VISIBLE
                }
            }, 650L)
            return
        }
        // Saved key exists, but 6-hour native ticket needs silent refresh (e.g. after app update or >6h):
        runBg {
            val res = bridge.verifyLicenseKey(savedKey)
            mainHandler.post {
                if (destroyed) return@post
                if (res.startsWith("OK|") && bridge.isNativeSessionVerifiedJs()) {
                    val lbl = res.substringAfter("OK|", "АКТИВНА")
                    hideAuthScreen(immediate = true)
                    profSubVal?.text = lbl
                    topSubMini?.text = lbl
                    if (chEnabled) syncCrosshairConfig(silent = true)
                    mainHandler.postDelayed({
                        if (!destroyed && !refreshShizukuIndicator()) {
                            shizukuModal?.visibility = View.VISIBLE
                        }
                    }, 450L)
                } else {
                    showAuthScreen("")
                }
            }
        }
    }

    private fun pollLicenseExpiration() {
        val savedKey = bridge.getSavedKey()
        if (savedKey.isNullOrBlank()) return
        runBg {
            val res = bridge.verifyLicenseKey(savedKey)
            mainHandler.post {
                if (destroyed) return@post
                if (res.startsWith("OK|")) {
                    val lbl = res.substringAfter("OK|", StrVault.d(37410, byteArrayOf(-86,96,11,45,-31,91,-15,88,122,36,-115,-109,-55,73)))
                    profSubVal?.text = lbl
                    topSubMini?.text = lbl
                    if (chEnabled) syncCrosshairConfig(silent = true)
                } else if (res.startsWith("BANNED|") || res.startsWith("EXPIRED|")) {
                    showAuthScreen(res.substringAfter("|", StrVault.d(37447, byteArrayOf(13,21,1,-30,-65,37,23,10,77,23,121,-12,-93,-21,121,-18,87,36,-54,31,24,-16,36,42,-99,47,-66,-76,-115,-119,-36,114,-33,-28,-58,-106,108,-71,-83,-85,-97,109,-14,110,-74,-95,49))))
                }
            }
        }
    }

    fun onNotifEngineStateChanged(running: Boolean, paused: Boolean, presetId: String) {
        if (destroyed) return
        if (presetId in injectProfileIds && presetId != currentPresetId) {
            currentPresetId = presetId
            savePersistedStr("active_preset", presetId)
            loadProfileTuningIntoEditor(presetId, pushToEngine = false)
            refreshPresetBadgesAndHighlights()
        }
        isMainTeleportOn = running
        savePersistedStr("main_engine_power", if (running) "on" else "off")
        refreshPowerStateUi(animate = false)
    }

    fun onServerPulseStateChanged(reachable: Boolean, reason: String) {
        if (destroyed) return
        if (!reachable) {
            if (isMainTeleportOn) {
                isMainTeleportOn = false
                savePersistedStr("main_engine_power", "off")
                refreshPowerStateUi()
            }
            showAuthScreen(reason.ifBlank { "Нет связи с сервером — все функции отключены" })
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
        val acc = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        try {
            sm.registerListener(gyroListener, acc, SensorManager.SENSOR_DELAY_UI)
            gyroSensorRegistered = true
        } catch (_: Throwable) {}
    }

    private fun unregisterGyroSensor() {
        if (!gyroSensorRegistered) return
        try { sensorManager?.unregisterListener(gyroListener) } catch (_: Throwable) {}
        gyroSensorRegistered = false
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
        val modals = listOf(avatarPickerModal, screenCalibOverlay, touchTestOverlay, customColorModal, shizukuModal)
        for (m in modals) {
            if (m != null && m.visibility == View.VISIBLE) {
                m.visibility = View.GONE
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
        shaderFxView?.pause()
        gyroRadarView?.pause()
        persistMasterConfigSilent()
    }

    fun onResume() {
        registerGyroSensorIfNeeded()
        shaderFxView?.resume()
        gyroRadarView?.resume()
        refreshShizukuIndicator()
        isMainTeleportOn = readPersistedStr("main_engine_power", "off") == "on"
        refreshPowerStateUi(animate = false)
    }

    fun onDestroy() {
        destroyed = true
        unregisterGyroSensor()
        shaderFxView?.release()
        gyroRadarView?.release()
        mainHandler.removeCallbacksAndMessages(null)
        navSyncSpring?.cancel()
        activeAccordionAnimators.values.forEach { it.cancel() }
        activeAccordionAnimators.clear()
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
