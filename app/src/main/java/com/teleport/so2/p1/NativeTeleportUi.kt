package com.teleport.so2.p1

import com.teleport.so2.*
import com.teleport.so2.p0.*
import com.teleport.so2.p2.*
import com.teleport.so2.p3.*
import com.teleport.so2.p4.*

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.os.SystemClock
import android.view.Choreographer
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
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.HorizontalScrollView
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import org.json.JSONArray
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
    ) { override fun toString(): String = "" }

    private data class SliderBinding(
        val id: String,
        val minVal: Int,
        val maxVal: Int,
        val step: Int,
        val seekBar: SeekBar,
        val pill: TextView,
        val formatter: (Int) -> String
    ) { override fun toString(): String = "" }

    private val injectProfileIds = setOf(
        StrVault.x(53257, byteArrayOf(-4,-123,122,-33,69,114), byteArrayOf(2,-99,98,-12,30,-41,80)), StrVault.m(586150685, byteArrayOf(96,-105,31,25,103,119,37,-125,45,63,-52,-61)), StrVault.k(242460150, 1222947023, byteArrayOf(-21,-96,-50,70,60,35,20,-39,9,-83)), StrVault.x(1412, byteArrayOf(-109,-10,2,-89), byteArrayOf(-105,-126,98,-120,7)), StrVault.m(664849056, byteArrayOf(-96,102,-111,-87,-111,-79,-60,-107,87,-77,-19)), "derganniy", "spray_ctrl", "raw_ios"
    )

    private data class ImportedProfileMeta(
        val id: String,
        val name: String,
        val baseId: String = StrVault.k(1415973968, 864731239, byteArrayOf(-13,-38,-33,-34,84,80,60,64,55,17,-59))
    ) { override fun toString(): String = "" }

    private fun isValidProfileId(id: String): Boolean =
        id in injectProfileIds || id.startsWith(StrVault.d(25884, byteArrayOf(78,22,-104,70)))

    private val allAccordionPrefKeys = listOf(
        "accSensPresets", "accSensSliders", "accSensShelf", "accCrosshair",
        "accScreenStretch", "accScreenBlurryGfx",
        "accBoostHardware", "accBoostTouchNet", "accBoostThermal",
        "accGyroTuner"
    )

    private data class ProfileTuning(
        val gain: Int,          // 50..190  -> 0.50..1.90
        val gainX: Int,         // 70..150  -> 0.70..1.50
        val gainY: Int,         // 70..150  -> 0.70..1.50
        val chunk: Int,         // 0..20    -> px
        val predict: Int,       // 0..5     -> frames
        val inertia: Int,       // 0..60    -> %
        val phaseLead: Int,     // 0..200   -> 0.00..2.00
        val microBoost: Int,    // 0..36    -> 0.00..0.36
        val settleMs: Int,      // 0..30    -> ms
        val touchFilter: Int,   // 0..90    -> jitter damping % (per profile)
        val dz: Int,            // 0..200   -> 0.00..2.00 px
        val nz: Int,            // 0..5     -> px (start only)
        val snap: Int,          // 0..15    -> deg
        val straighten: Int,    // 0..55    -> 0.00..0.55
        val anchor: Boolean,
        val antiTremorRecoil: Boolean
    ) { override fun toString(): String = "" }

    private var hasPendingConfigChanges: Boolean = false
    private var configEditorApplyBtn: TextView? = null
    private var configEditorDirtyHint: TextView? = null
    private var customConfigNameInput: EditText? = null

    private fun defaultTuningForProfile(id: String): ProfileTuning {
        return when (id) {
            "hyper_direct" -> ProfileTuning(gain = 100, gainX = 100, gainY = 100, chunk = 55, predict = 6, inertia = 0, phaseLead = 250, microBoost = 0, settleMs = 0, touchFilter = 0, dz = 0, nz = 5, snap = 0, straighten = 0, anchor = true, antiTremorRecoil = true)
            "derganniy" -> ProfileTuning(gain = 100, gainX = 100, gainY = 100, chunk = 40, predict = 0, inertia = 0, phaseLead = 200, microBoost = 0, settleMs = 2, touchFilter = 5, dz = 0, nz = 5, snap = 0, straighten = 0, anchor = true, antiTremorRecoil = true)
            "spray_ctrl" -> ProfileTuning(gain = 100, gainX = 100, gainY = 100, chunk = 20, predict = 0, inertia = 0, phaseLead = 0, microBoost = 0, settleMs = 7, touchFilter = 25, dz = 0, nz = 4, snap = 0, straighten = 0, anchor = true, antiTremorRecoil = true)
            "ios_smooth" -> ProfileTuning(gain = 100, gainX = 100, gainY = 100, chunk = 10, predict = 1, inertia = 0, phaseLead = 0, microBoost = 0, settleMs = 11, touchFilter = 45, dz = 0, nz = 3, snap = 0, straighten = 0, anchor = true, antiTremorRecoil = true)
            "raw_ios" -> ProfileTuning(gain = 100, gainX = 100, gainY = 100, chunk = 0, predict = 0, inertia = 0, phaseLead = 0, microBoost = 0, settleMs = 9, touchFilter = 40, dz = 0, nz = 2, snap = 0, straighten = 0, anchor = true, antiTremorRecoil = true)
            else -> ProfileTuning(gain = 100, gainX = 100, gainY = 100, chunk = 35, predict = 0, inertia = 0, phaseLead = 150, microBoost = 0, settleMs = 3, touchFilter = 15, dz = 0, nz = 4, snap = 0, straighten = 0, anchor = true, antiTremorRecoil = true)
        }
    }

    private fun pushTuningToBridgeSync(t: ProfileTuning, pushNow: Boolean = true) {
        // Live pushes need Shizuku; without it nothing is applied, so ask for
        // the permission instead of silently dropping the settings.
        if (pushNow && !ensureShizukuOrRequest("применения сенсы")) return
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
        if (id == StrVault.k(618501014, 343567378, byteArrayOf(122,10,111,12,59,111,34,73,-45,40,94,-29,-107)) && !prefs.getBoolean(StrVault.d(30319, byteArrayOf(34,-63,112,-93,-38,33,22,-117,77,-41,-46,-50,113,49,-13,34,-49,-113)), false)) {
            val sp = readPersistedInt(StrVault.k(637110415, 2005438784, byteArrayOf(-93,-119,64,98,-90,-119,-106,74,-32,-98,-65,-30,39,120,8,111,111,80,-93,-108,103,-117,-26)), 100).coerceIn(0, 200)
            val t = sp / 200.0f
            val over = ((sp - 100) / 100.0f).coerceAtLeast(0f)
            val baseGain = (100 + kotlin.math.round((sp / 100.0f).coerceIn(0f, 1f) * 4.0f).toInt())
            val gainVal = (baseGain + kotlin.math.round(over * 22.0f).toInt()).coerceIn(100, 126)
            val tf = if (sp >= 100) 0 else kotlin.math.round(24.0 * Math.pow((1.0 - sp / 100.0).coerceIn(0.0, 1.0), 1.65)).toInt().coerceIn(0, 28)
            val synced = d.copy(
                gain = gainVal, gainX = 100, gainY = 100, inertia = 0,
                phaseLead = (52 + kotlin.math.round(t * 148f).toInt()).coerceIn(48, 200),
                predict = kotlin.math.round(1.0f + t * 3.0f).toInt().coerceIn(0, 4),
                microBoost = (14 + kotlin.math.round(t * 20.0f).toInt()).coerceIn(12, 34),
                touchFilter = tf,
                snap = kotlin.math.round(4.0f - t * 1.5f).toInt().coerceIn(2, 4),
                straighten = kotlin.math.round(31f - t * 9f).toInt().coerceIn(20, 36)
            )
            saveTuningObjectForProfile(id, synced)
            prefs.edit().putBoolean(StrVault.d(30319, byteArrayOf(34,-63,112,-93,-38,33,22,-117,77,-41,-46,-50,113,49,-13,34,-49,-113)), true).apply()
            return synced
        }
        val p = (StrVault.d(1261, byteArrayOf(-12,57,115,-56,-89,103,17,-55,-7,-10)) + ((id).toString()) + "_")
        return ProfileTuning(
            gain = prefs.getInt(p + StrVault.m(2050071678, byteArrayOf(-102,7,-17,107)), d.gain).coerceIn(50, 250),
            gainX = prefs.getInt(p + StrVault.k(1096948481, 1360531141, byteArrayOf(52,46,67,-71,-4)), d.gainX).coerceIn(70, 150),
            gainY = prefs.getInt(p + StrVault.x(64221, byteArrayOf(-19,1), byteArrayOf(61,-118,-38)), d.gainY).coerceIn(70, 150),
            chunk = prefs.getInt(p + StrVault.m(1366454439, byteArrayOf(-117,46,28,108,86)), d.chunk).coerceIn(0, 60),
            predict = prefs.getInt(p + StrVault.k(238726649, 324916753, byteArrayOf(-103,-12,-7,-26,-32,-87,-8)), d.predict).coerceIn(0, 5),
            inertia = prefs.getInt(p + StrVault.x(55588, byteArrayOf(-30,6,75), byteArrayOf(47,72,-8,-62)), d.inertia).coerceIn(0, 60),
            phaseLead = prefs.getInt(p + StrVault.m(781656442, byteArrayOf(0,-84,-15,102,-59,-67,99,-81,-121)), d.phaseLead).coerceIn(0, 400),
            microBoost = prefs.getInt(p + StrVault.k(1957728081, 677883505, byteArrayOf(-89,53,-76,-41,-59,-11,-104,84,15,-120)), d.microBoost).coerceIn(0, 60),
            settleMs = prefs.getInt(p + StrVault.x(59087, byteArrayOf(46,104,-85,-53), byteArrayOf(-71,-36,-98,58)), d.settleMs).coerceIn(0, 30),
            touchFilter = prefs.getInt(p + StrVault.m(5053132, byteArrayOf(43,99,21,-2,42,-96,-31,97,51,-21,125)), d.touchFilter).coerceIn(0, 90),
            dz = prefs.getInt(p + StrVault.k(922097238, 1062171334, byteArrayOf(-97,102)), d.dz).coerceIn(0, 200),
            nz = prefs.getInt(p + StrVault.m(1011357796, byteArrayOf(59,0)), d.nz).coerceIn(0, 5),
            snap = prefs.getInt(p + StrVault.m(999676715, byteArrayOf(0,87,-125,-32)), d.snap).coerceIn(0, 15),
            straighten = prefs.getInt(p + StrVault.k(144223243, 1382762116, byteArrayOf(-33,-105,-59,-99,-116,124,-30,55,22,-56)), d.straighten).coerceIn(0, 55),
            anchor = prefs.getBoolean(p + StrVault.x(13278, byteArrayOf(-46,118,29), byteArrayOf(53,-25,-105)), d.anchor),
            antiTremorRecoil = prefs.getBoolean(p + StrVault.m(132537561, byteArrayOf(96,114,88,-104,102,-20,-66,2,-85,-98)), d.antiTremorRecoil)
        )
    }

    private fun saveTuningObjectForProfile(id: String, t: ProfileTuning) {
        val p = (StrVault.d(39508, byteArrayOf(120,84,-89,98,-25,-104,88,8,1,69)) + ((id).toString()) + "_")
        prefs.edit()
            .putInt(p + StrVault.k(25572551, 13577490, byteArrayOf(-28,50,84,80)), t.gain.coerceIn(50, 250))
            .putInt(p + StrVault.x(38436, byteArrayOf(19,-76), byteArrayOf(-114,-17,-58)), t.gainX.coerceIn(70, 150))
            .putInt(p + StrVault.m(1316319173, byteArrayOf(-19,71,-71,115,8)), t.gainY.coerceIn(70, 150))
            .putInt(p + StrVault.k(727615970, 1021307229, byteArrayOf(-104,-3,39,120,-76)), t.chunk.coerceIn(0, 60))
            .putInt(p + StrVault.x(20750, byteArrayOf(54,6,-71), byteArrayOf(28,56,-54,27)), t.predict.coerceIn(0, 5))
            .putInt(p + StrVault.m(413185590, byteArrayOf(67,-16,-31,18,36,0,-55)), t.inertia.coerceIn(0, 60))
            .putInt(p + StrVault.k(976092242, 429006138, byteArrayOf(-24,64,41,-34,-73,114,-125,77,-1)), t.phaseLead.coerceIn(0, 400))
            .putInt(p + StrVault.x(33176, byteArrayOf(-28,-94,-83,-113,-13), byteArrayOf(117,59,9,55,-47)), t.microBoost.coerceIn(0, 60))
            .putInt(p + StrVault.m(1364438467, byteArrayOf(64,116,-125,38,-86,-126,-14,-65)), t.settleMs.coerceIn(0, 30))
            .putInt(p + StrVault.k(713538451, 142634882, byteArrayOf(-2,94,62,35,55,-95,59,69,-44,53,36)), t.touchFilter.coerceIn(0, 90))
            .putInt(p + StrVault.m(1933873503, byteArrayOf(117,-112)), t.dz.coerceIn(0, 200))
            .putInt(p + StrVault.m(354368866, byteArrayOf(91,36)), t.nz.coerceIn(0, 5))
            .putInt(p + StrVault.k(1146112445, 762213289, byteArrayOf(-102,48,-113,-49)), t.snap.coerceIn(0, 15))
            .putInt(p + StrVault.x(19708, byteArrayOf(-42,-11,1,120,-115), byteArrayOf(-128,-94,-53,-62,-44)), t.straighten.coerceIn(0, 55))
            .putBoolean(p + StrVault.m(2001936610, byteArrayOf(16,39,6,88,-60,34)), t.anchor)
            .putBoolean(p + StrVault.k(1940763120, 387550792, byteArrayOf(124,-42,-20,-93,3,-126,26,-78,28,-69)), t.antiTremorRecoil)
            .apply()
    }

    private fun saveCurrentEditorTuningForProfile(id: String): ProfileTuning {
        val d = defaultTuningForProfile(id)
        val t = ProfileTuning(
            gain = (sliderValues[StrVault.x(11984, byteArrayOf(-15,-116,-75,105,66), byteArrayOf(-46,-106,-83,-98,112))] ?: d.gain).coerceIn(50, 250),
            gainX = (sliderValues[StrVault.m(776368376, byteArrayOf(-100,-1,33,121,81,95,14,-74,11,34,-53,45))] ?: d.gainX).coerceIn(70, 150),
            gainY = (sliderValues[StrVault.k(1617009565, 1548764436, byteArrayOf(127,87,-126,-38,40,70,120,73,105,55,29,-36))] ?: d.gainY).coerceIn(70, 150),
            chunk = (sliderValues[StrVault.x(36598, byteArrayOf(-78,31,-65,100,-43), byteArrayOf(59,111,70,-17,-10,53))] ?: d.chunk).coerceIn(0, 60),
            predict = (sliderValues[StrVault.m(2097561170, byteArrayOf(-31,-117,-48,8,-80,-26,116,110,18,-78,-8,-21,121))] ?: d.predict).coerceIn(0, 5),
            inertia = (sliderValues[StrVault.k(1942101780, 1012779321, byteArrayOf(84,-88,-93,-36,-72,-23,110,-57,-119,-64,69,2,55))] ?: d.inertia).coerceIn(0, 60),
            phaseLead = (sliderValues[StrVault.x(16964, byteArrayOf(-115,122,-118,2,-108,-49,-58,-75), byteArrayOf(115,-61,89,-21,45,-70,-109,-67))] ?: d.phaseLead).coerceIn(0, 400),
            microBoost = (sliderValues[StrVault.m(1918816894, byteArrayOf(-57,-99,-27,-14,-35,76,79,-92,-5,-71,104,-52,44,-26,-2,-46,-69))] ?: d.microBoost).coerceIn(0, 60),
            settleMs = (sliderValues[StrVault.k(2129733381, 1203552074, byteArrayOf(0,51,39,-48,-32,80,-70,-103,-6,27,-16,47,-119,105,-85))] ?: d.settleMs).coerceIn(0, 30),
            touchFilter = (sliderValues[StrVault.x(36768, byteArrayOf(25,0,123,-118,-40,-71,-71,107,-10), byteArrayOf(67,4,-3,-58,-90,-26,-45,-66,-2))] ?: d.touchFilter).coerceIn(0, 90),
            dz = (sliderValues[StrVault.m(1580557824, byteArrayOf(-79,7,-22,-56,80,28,115,9))] ?: d.dz).coerceIn(0, 200),
            nz = (sliderValues[StrVault.k(1258069293, 1058115190, byteArrayOf(-17,116,-39,102,125,100,-97,-37))] ?: d.nz).coerceIn(0, 5),
            snap = (sliderValues[StrVault.x(10162, byteArrayOf(68,-86,70,32,-73), byteArrayOf(44,-69,-110,-124,29))] ?: d.snap).coerceIn(0, 15),
            straighten = (sliderValues[StrVault.m(1734768394, byteArrayOf(96,82,70,-122,-28,-128,70,33,127,86,-100,-14,18,-33,79,68))] ?: d.straighten).coerceIn(0, 55),
            anchor = readPersistedBool(StrVault.k(53365602, 812820909, byteArrayOf(103,38,-51,47,3,-51,-69,38,-97,-100)), d.anchor),
            antiTremorRecoil = readPersistedBool(StrVault.x(37746, byteArrayOf(21,-6,-95,-124,94,-114,-92,-1,88,77), byteArrayOf(59,-64,-23,-74,116,80,-41,82,-118,-17)), d.antiTremorRecoil)
        )
        saveTuningObjectForProfile(id, t)
        if (id == StrVault.m(1156415342, byteArrayOf(-93,-34,77,125,-91,-55,-17,74,-62,52,-125,-29,-109))) {
            prefs.edit().putInt(StrVault.k(1370131284, 1828052592, byteArrayOf(102,125,70,18,44,-87,-75,73,20,-21,38,-66,-20,-123,-18,114,-9,119,17,-29)), t.inertia).apply()
        }
        return t
    }

    private fun refreshConfigEditorApplyVisuals() {
        val th = theme()
        if (hasPendingConfigChanges) {
            configEditorDirtyHint?.apply {
                text = "Есть неприменённые изменения"
                setTextColor(Color.parseColor("#30D158"))
            }
            configEditorApplyBtn?.apply {
                text = "Применить"
                applyGlass(this, GlassKind.ACTIVE, 999, 1f)
            }
        } else {
            configEditorDirtyHint?.apply {
                text = "Параметры применены: " + shortProfileLabel(currentPresetId)
                setTextColor(th.accentBright)
            }
            configEditorApplyBtn?.apply {
                text = "Применено"
                applyGlass(this, GlassKind.ACTIVE, 999, 1f)
            }
        }
    }



    private val autoApplyEditorRunnable = Runnable {
        if (destroyed) return@Runnable
        val t = saveCurrentEditorTuningForProfile(currentPresetId)
        hasPendingConfigChanges = false
        refreshConfigEditorApplyVisuals()
        persistMasterConfigSilent()
        val pushLive = hasUserSelectedPreset && isMainTeleportOn
        runBg { pushTuningToBridgeSync(t, pushNow = pushLive) }
    }

    private fun markConfigEditorDirty() {
        hasPendingConfigChanges = true
        refreshConfigEditorApplyVisuals()
        mainHandler.removeCallbacks(autoApplyEditorRunnable)
        mainHandler.postDelayed(autoApplyEditorRunnable, 160L)
    }

    private fun applyCurrentEditorConfigNow() {
        mainHandler.removeCallbacks(autoApplyEditorRunnable)
        val t = saveCurrentEditorTuningForProfile(currentPresetId)
        SafeDiagLogger.logAction(StrVault.x(17475, byteArrayOf(50,-79,120), byteArrayOf(46,-67,-105)), (StrVault.x(14618, byteArrayOf(85,-39,31,47,-126,43,113), byteArrayOf(96,31,-38,67,-10,19,32,27)) + ((currentPresetId).toString()) + StrVault.x(42634, byteArrayOf(31,75,-61), byteArrayOf(-114,29,5)) + ((t.gain).toString()) + StrVault.m(1124869808, byteArrayOf(-83,62,-53,-106)) + ((t.gainX).toString()) + StrVault.x(52730, byteArrayOf(-110,21), byteArrayOf(-84,-123)) + ((t.gainY).toString()) + StrVault.k(176332440, 2055284358, byteArrayOf(62,27,125,-6,-112,-120,-115)) + ((t.chunk).toString()) + StrVault.d(49881, byteArrayOf(119,125,-118,103,-13,110)) + ((t.predict).toString()) + StrVault.k(530237465, 1109816166, byteArrayOf(11,93,108,-11,-1,-15)) + ((t.snap).toString()) + StrVault.m(1469251472, byteArrayOf(-122,-85,-68,-116,-25)) + ((t.straighten).toString()) + StrVault.d(24176, byteArrayOf(23,126,-81,-115,70,91)) + ((t.touchFilter).toString())))
        hasPendingConfigChanges = false
        refreshConfigEditorApplyVisuals()
        persistMasterConfigSilent()
        if (!ensureShizukuOrRequest("применения сенсы")) return
        runBg { pushTuningToBridgeSync(t, pushNow = true) }
        val gainStr = String.format(Locale.US, StrVault.x(32976, byteArrayOf(-40,-17), byteArrayOf(-23,-45)), t.gain / 100.0)
        val msg = if (isMainTeleportOn) {
            ("Применено (" + ((shortProfileLabel(currentPresetId)).toString()) + StrVault.d(21938, byteArrayOf(-89,54,-64)) + ((gainStr).toString()) + StrVault.k(618978339, 2061806405, byteArrayOf(-41,52,-68,-127,-127,-91,-89,7,35,-80,93,-17,-8,-49,-12,119)) + ((t.chunk).toString()) + StrVault.x(37208, byteArrayOf(-19,-55,108,-128,38,10), byteArrayOf(-38,-16,4,-91,-26,73,-51)) + ((t.predict).toString()) + StrVault.d(47203, byteArrayOf(4,-91,88,69,34,42,-11,56,-92,81,-112,-103,86,94,-80,-66,-82,54,-52,-91)) + ((t.inertia).toString()) + "%")
        } else {
            ("Сохранено для " + ((shortProfileLabel(currentPresetId)).toString()) + StrVault.x(61417, byteArrayOf(62,-100)) + ((gainStr).toString()) + StrVault.d(12328, byteArrayOf(-42,89,-112)) + ((t.chunk).toString()) + StrVault.k(667417437, 1911575876, byteArrayOf(92,-93,12)) + ((t.predict).toString()) + StrVault.m(1040115560, byteArrayOf(-89,48,-99,57,-64,63,104,60,-118,74,90,42,111,-25,119,28,-59,26,22,39,-32,97,-103,-55,-110,75,71,-101,-109,-2,-123,3,-43,-101,46)))
        }
        showToast(msg)
    }

    private fun setSyncedToggleProgrammatic(prefKey: String, value: Boolean) {
        savePersistedBool(prefKey, value)
        syncedSwitchRenderers[prefKey]?.forEach { r -> r(value, false) }
    }

    private fun getCustomProfileDisplayName(): String =
        customProfileName.trim().ifBlank { "Мой профиль" }.take(24)

    private fun shortProfileLabel(id: String): String = when (id) {
        "hyper_direct" -> "Телепорт · Переброс"
        "derganniy" -> "Дёрганный · Резкий"
        "spray_ctrl" -> "Спрей · Контроль"
        "ios_smooth" -> "Плавный · iOS"
        "raw_ios" -> "Raw 1:1 · Чистый"
        "custom_user" -> getCustomProfileDisplayName()
        else -> findImportedProfileMeta(id)?.name ?: "Телепорт · Переброс"
    }

    private fun saveAsCustomUserConfigNow() {
        val entered = customConfigNameInput?.text?.toString()?.trim().orEmpty()
        if (entered.isNotBlank()) {
            customProfileName = entered.take(24)
            savePersistedStr(StrVault.x(5346, byteArrayOf(-123,15,-122,-16,60,103,-76,-59,-88), byteArrayOf(117,-1,-31,-21,-89,-100,-29,51,33,-93)), customProfileName)
        }
        val t = saveCurrentEditorTuningForProfile(StrVault.m(558725567, byteArrayOf(-95,-54,-106,43,19,-72,-33,-61,-54,-11,-33)))
        savePersistedBool(StrVault.k(823171166, 1474757349, byteArrayOf(-36,72,-121,32,101,-33,1,86,31,-51,-38,7,6,38,-70,-74,-16,117,-31,-106,-5,-36)), true)
        currentPresetId = StrVault.x(53078, byteArrayOf(50,-22,-17,68,126), byteArrayOf(80,58,-17,-23,-107,-70))
        savePersistedStr(StrVault.m(1538992975, byteArrayOf(9,-53,95,106,-87,-21,-49,68,24,63,8,-7,108)), StrVault.k(674262731, 523703849, byteArrayOf(1,-4,2,37,64,74,-103,-70,79,15,77)))
        hasPendingConfigChanges = false
        profileCardsContainer?.let { c -> populateProfileCards(c, loadMergedProfiles()) }
        loadProfileTuningIntoEditor(StrVault.x(12632, byteArrayOf(74,-30,-33,48,112), byteArrayOf(89,-73,-87,72,25,-112)), pushToEngine = true)
        refreshPresetBadgesAndHighlights()
        persistMasterConfigSilent()
        if (isMainTeleportOn) pushStartAndParamsToBridge()
        val gainStr = String.format(Locale.US, StrVault.m(1447808217, byteArrayOf(-82,12,-43,-110)), t.gain / 100.0)
        showToast(("Свой конфиг «" + ((getCustomProfileDisplayName()).toString()) + StrVault.d(49445, byteArrayOf(78,-128,62,-20,-84,-126,124,101,-116,-103,-110,35,-32,-61,40,73,-72,-114,110,35,72)) + ((gainStr).toString()) + StrVault.x(33373, byteArrayOf(-46,80,27,-113,-80,-85,61,-79), byteArrayOf(4,-25,-109,53,18,91,-58,1)) + ((t.chunk).toString()) + StrVault.m(1148995796, byteArrayOf(-117,0,-70,7,108,42,-12,-107,49,-38,84,-76,-78)) + ((t.predict).toString()) + ")"))
    }

    private fun syncEditorSlidersFromProfile(id: String) {
        val t = readProfileTuning(id)
        sliderValues[StrVault.k(1859361075, 1195018719, byteArrayOf(-56,-53,71,-114,67,25,10,59,-6,-87))] = t.gain
        sliderValues[StrVault.x(32831, byteArrayOf(101,58,-86,30,-70,-86), byteArrayOf(-66,-123,-110,74,91,4))] = t.gainX
        sliderValues[StrVault.m(1312764456, byteArrayOf(-122,85,22,-42,-109,58,33,66,61,-102,-82,-52))] = t.gainY
        sliderValues[StrVault.k(1982532207, 293417489, byteArrayOf(8,15,-113,-21,-36,-92,-12,44,117,-52,-30))] = t.chunk
        sliderValues[StrVault.x(38071, byteArrayOf(43,83,29,53,92,-9), byteArrayOf(-66,-113,-117,34,28,39,21))] = t.predict
        sliderValues[StrVault.m(2043555858, byteArrayOf(8,82,101,-100,-64,-8,122,-16,-14,-8,-39,29,-64))] = t.inertia
        sliderValues[StrVault.k(2071594582, 1642011255, byteArrayOf(-17,35,-27,40,85,-63,79,-52,-26,-84,-7,-41,62,-54,-51,-31))] = t.phaseLead
        sliderValues[StrVault.x(57788, byteArrayOf(32,-92,117,125,72,1,64,95), byteArrayOf(115,97,-85,59,-53,8,-15,-108,-39))] = t.microBoost
        sliderValues[StrVault.m(820237924, byteArrayOf(39,-116,30,115,-50,115,78,-53,-77,0,87,81,43,95,75))] = t.settleMs
        sliderValues[StrVault.k(1011545247, 322803053, byteArrayOf(57,36,123,-55,16,-51,-125,-124,-114,22,108,-90,68,3,35,9,-99,63))] = t.touchFilter
        sliderValues[StrVault.x(38867, byteArrayOf(-104,12,117,-119), byteArrayOf(114,-38,-107,-124))] = t.dz
        sliderValues[StrVault.m(1897433732, byteArrayOf(-55,-89,80,-65,76,66,9,35))] = t.nz
        sliderValues[StrVault.k(1141263871, 1361396821, byteArrayOf(63,-21,109,64,96,41,-78,48,112,-3))] = t.snap
        sliderValues[StrVault.x(63990, byteArrayOf(9,68,-91,113,126,8,117,-33), byteArrayOf(3,-60,42,108,37,-95,18,121))] = t.straighten
        savePersistedBool(StrVault.m(1843801842, byteArrayOf(-112,-77,-23,56,-22,-91,100,45,98,-121)), t.anchor)
        savePersistedBool(StrVault.k(1013847358, 326382871, byteArrayOf(70,-103,123,14,-100,11,-31,118,-119,73,-119,8,121,94,-22,-11,-127,94,-83,87)), t.antiTremorRecoil)
    }

    private fun loadProfileTuningIntoEditor(id: String, pushToEngine: Boolean) {
        val t = readProfileTuning(id)
        setSliderValueProgrammatic(StrVault.x(2585, byteArrayOf(51,43,5,85,76), byteArrayOf(-21,31,53,-54,74)), t.gain)
        setSliderValueProgrammatic(StrVault.m(879426675, byteArrayOf(87,62,55,98,62,29,66,120,59,-49,-123,108)), t.gainX)
        setSliderValueProgrammatic(StrVault.k(760947169, 1920736349, byteArrayOf(-28,53,43,126,121,-18,12,38,-109,-62,40,50)), t.gainY)
        setSliderValueProgrammatic(StrVault.x(11163, byteArrayOf(-30,-9,-33,64,-89), byteArrayOf(40,-63,-7,97,-125,-70)), t.chunk)
        setSliderValueProgrammatic(StrVault.m(445706772, byteArrayOf(43,99,-19,-23,49,1,78,1,15,-10,123,-68,-107)), t.predict)
        setSliderValueProgrammatic(StrVault.k(775065610, 638064440, byteArrayOf(-38,-13,-50,-125,-27,59,-2,65,-82,-48,115,96,54)), t.inertia)
        setSliderValueProgrammatic(StrVault.x(41434, byteArrayOf(51,95,11,78,-46,-86,49,34), byteArrayOf(73,-116,49,55,59,-85,100,22)), t.phaseLead)
        setSliderValueProgrammatic(StrVault.m(1226763030, byteArrayOf(-43,-85,-3,77,11,66,-57,-53,7,-6,-26,-37,84,75,-97,-95,-50)), t.microBoost)
        setSliderValueProgrammatic(StrVault.k(229438361, 1155015055, byteArrayOf(-43,108,33,73,31,79,18,31,16,-65,-70,-99,46,-58,-49)), t.settleMs)
        setSliderValueProgrammatic(StrVault.x(37135, byteArrayOf(-11,66,-114,8,-97,68,-20,61,-17), byteArrayOf(-61,-80,-61,-29,20,-71,-116,-62,-24)), t.touchFilter)
        setSliderValueProgrammatic(StrVault.m(562285258, byteArrayOf(-82,-29,-52,-125,7,117,76,93)), t.dz)
        setSliderValueProgrammatic(StrVault.k(2130715418, 1324473908, byteArrayOf(7,-97,115,-1,-5,-37,114,-46)), t.nz)
        setSliderValueProgrammatic(StrVault.x(48028, byteArrayOf(29,2,-82,24,-69), byteArrayOf(62,-116,105,-62,124)), t.snap)
        setSliderValueProgrammatic(StrVault.m(1133126620, byteArrayOf(-48,-122,-71,1,-48,70,90,-110,-38,-78,-63,-65,-84,20,-10,-71)), t.straighten)
        setSyncedToggleProgrammatic(StrVault.k(1349888907, 1080766515, byteArrayOf(37,69,114,14,-97,33,1,-39,86,106)), t.anchor)
        setSyncedToggleProgrammatic(StrVault.x(15753, byteArrayOf(-117,67,100,30,31,58,126,-10,-35,-73), byteArrayOf(-8,97,-58,71,41,2,-22,-8,45,108)), t.antiTremorRecoil)
        setSyncedToggleProgrammatic("tp_chunk_daemon_ui", hasUserSelectedPreset && isMainTeleportOn && chunkDaemonEnabled && isDemonPresetId(id))
        activeConfigEditorBadge?.text = shortProfileLabel(id)
        activeConfigEditorHeader?.text = "Активный профиль: " + shortProfileLabel(id)
        mainHandler.removeCallbacks(autoApplyEditorRunnable)
        hasPendingConfigChanges = false
        refreshConfigEditorApplyVisuals()
        if (pushToEngine) {
            runBg { pushTuningToBridgeSync(t, pushNow = true) }
        }
    }

    private fun resetActiveProfileToDefaults() {
        val id = currentPresetId
        val p = (StrVault.x(42190, byteArrayOf(-84,-59,-79,83,95), byteArrayOf(127,40,58,94,33)) + ((id).toString()) + "_")
        prefs.edit()
            .remove(p + StrVault.m(1085300460, byteArrayOf(-104,11,21,-86))).remove(p + StrVault.k(1689919692, 1424608553, byteArrayOf(-77,-33,88,-62,70))).remove(p + StrVault.x(51063, byteArrayOf(38,-34), byteArrayOf(69,74,-6)))
            .remove(p + StrVault.m(813934679, byteArrayOf(8,94,6,35,-1))).remove(p + StrVault.k(2097290099, 396327234, byteArrayOf(-11,-89,-56,35,-74,10,14))).remove(p + StrVault.x(2764, byteArrayOf(127,64,-96), byteArrayOf(-90,11,79,112)))
            .remove(p + StrVault.m(276188309, byteArrayOf(77,10,-54,-2,-35,-14,-33,127,-114))).remove(p + StrVault.k(1357553255, 543137503, byteArrayOf(23,-69,49,17,-72,127,-117,86,-53,127))).remove(p + StrVault.x(18813, byteArrayOf(-96,89,34,103), byteArrayOf(-61,39,18,-24))).remove(p + StrVault.m(1874120830, byteArrayOf(64,-110,-51,-23,-109,-31,66,23,-89,-11,-13)))
            .remove(p + StrVault.k(42508220, 1423372616, byteArrayOf(95,-55))).remove(p + StrVault.m(2119324115, byteArrayOf(-103,10))).remove(p + StrVault.m(499087088, byteArrayOf(84,-9,-56,-29))).remove(p + StrVault.k(969181393, 1036115208, byteArrayOf(60,-45,-3,50,-54,71,-127,-53,4,40)))
            .remove(p + StrVault.x(35662, byteArrayOf(-58,124,0), byteArrayOf(-73,-70,-47))).remove(p + StrVault.m(837128569, byteArrayOf(-40,96,31,-52,110,-47,110,73,51,21)))
            .apply()
        if (id == StrVault.k(1620184930, 339115214, byteArrayOf(-112,-47,102,-127,118,99,-8,14,-36,108,87,17,32))) {
            savePersistedInt(StrVault.x(17562, byteArrayOf(75,32,41,-42,-100,-82,-116,-26,-28,-97,82), byteArrayOf(104,-106,125,-63,-36,125,-87,110,0,-31,104,79)), 100)
        }
        loadProfileTuningIntoEditor(id, pushToEngine = true)
        persistMasterConfigSilent()
        showToast((StrVault.d(51330, byteArrayOf(77,-14,4,-10,62,73,109,-66,-79,100,-1,-29,-113,114,84,20,-45,88,34,106,22,20,87,61,13,-107,97,82,18,39,-127,-59,65,15,-49,83,38,95,-78,85,55,68,94,73,96,-108,-67,95,-76,-15,56,93,41,-115,57,83,-116,-48,-126,3,11,-114,-49,92,-10,106,96,116,-18,41)) + ((shortProfileLabel(id)).toString())))
    }

    private val defaultProfiles = listOf(
        AimProfile("hyper_direct", "Телепорт · Переброс", "SH · КУСКОВОЙ СРЫВ · 480 ГЦ · БЕЗ DPI", "Жёсткий кусковой отклик и рывки: обнуление AOSP/OEM фильтров, осей касания и touch_slop, impulse-трекер и Auto-Latch SF."),
        AimProfile("derganniy", "Дёрганный · Резкий", "SH · IMPULSE · 480 ГЦ · БЕЗ DPI", "Резкий старт и мгновенный стоп под AWM и Deagle: impulse/int1, без предикта и ресэмплинга, нулевой touch_slop."),
        AimProfile("spray_ctrl", "Спрей · Контроль", "SH · INT1 · 360 ГЦ · БЕЗ DPI", "Ровный зажим и стабильная доводка по движущимся целям через int1/legacy, без сглаживания и без рывков."),
        AimProfile("ios_smooth", "Плавный · iOS", "SH · ONE-EURO · 240 ГЦ · БЕЗ DPI", "Мягкое плавное ведение прицела в стиле iOS: лёгкий one-euro фильтр, короткий предикт (1.1 мс) и мягкие таймауты."),
        AimProfile("raw_ios", "Raw 1:1 · Чистый", "SH · RAW 1:1 · 240 ГЦ · БЕЗ DPI", "Сырой ввод 1:1 без подмены трекера и без предикта — только срез системного сглаживания и задержек тапа."),
        AimProfile("custom_user", "Свой профиль", "TOUCHINPUTMAPPER · РУЧНОЙ .SH", "Настрой TouchInputMapper ниже в «Дополнительных параметрах» — генерирует чистый .sh скрипт без изменения DPI и анимаций.")
    )

    private val prefs: SharedPreferences =
        activity.getSharedPreferences(StrVault.x(55526, byteArrayOf(-111,-65,-122,-3,-110,-116,-11,-69), byteArrayOf(48,-67,-101,21,46,-113,-8,-102,57)), Context.MODE_PRIVATE)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioExecutor = Executors.newFixedThreadPool(3)

    private val loadedFonts: Map<String, Typeface> = mapOf(
        StrVault.m(1459030754, byteArrayOf(125,-54,32,106)) to loadAssetFont(StrVault.k(780791742, 614481813, byteArrayOf(43,-17,-23,-116,-116,-78,124,84,-120,88,123,-86,40,66,43,22,4,26)), Typeface.SANS_SERIF),
        StrVault.x(21105, byteArrayOf(-51,8), byteArrayOf(82,-115)) to loadAssetFont(StrVault.m(814263308, byteArrayOf(-125,-56,-98,119,-50,-36,-108,91,36,12,-110,-80,50,81,-79,-54,72,-7)), Typeface.MONOSPACE),
        StrVault.k(1676049657, 1345806514, byteArrayOf(-97,25,-101,-73,48,-116,-118)) to loadAssetFont(StrVault.x(45462, byteArrayOf(124,97,-3,-7,63,-124,111,29,44,-89), byteArrayOf(64,127,-87,46,115,100,-75,67,-67,12,19)), Typeface.DEFAULT_BOLD)
    )

    private val avatarFile: File = File(activity.filesDir, StrVault.m(243963561, byteArrayOf(-13,-5,10,-91,-54,-109,-54,-89,-93,29,-29,-88,103,59,47,12,50,-30,4)))

    // Exact persisted visual & engine states matching index.html
    private var themeIndex: Int = readInitialThemeIdx()
    private var iosWallpaperIdx: Int = readPersistedInt("ios_wallpaper_v1", 0).coerceIn(0, LiquidGlassCatalog.IOS_WALLPAPERS.lastIndex)
    private var hdBgIndex: Int = readInitialOptionIdx(StrVault.k(1750597133, 510194633, byteArrayOf(-100,18,117,-38,-76)), LiquidGlassCatalog.HD_BGS.map { it.id }).coerceIn(0, LiquidGlassCatalog.HD_BGS.lastIndex)
    private var defaultBgIndex: Int = readInitialOptionIdx(StrVault.m(670444601, byteArrayOf(93,-50,-33,33,38,22,85,-78,-127,-38,-86,-8,40,-38,81)), LiquidGlassCatalog.DEFAULT_BGS.map { it.id }).coerceIn(0, LiquidGlassCatalog.DEFAULT_BGS.lastIndex)
    // v283: Shader is always locked to Chrome (liquid_chrome); top bar switches iOS <-> Material 3 style!
    private var shaderIndex: Int = 0
    private var uiStyleMode: UiStyleMode = if (readPersistedStr(StrVault.k(942386282, 359467895, byteArrayOf(54,-115,-23,79,-79,-92,87,104,-70,84,-52,60,-90,-120,58,-94,-119,17)), StrVault.m(858922829, byteArrayOf(110,-97,98))) == StrVault.m(100044690, byteArrayOf(59,117))) UiStyleMode.MATERIAL3 else UiStyleMode.IOS
    private var fontIndex: Int = readInitialOptionIdx(StrVault.m(1914159042, byteArrayOf(-39,41,53,72,17,-32,36,-42,-16,-3)), LiquidGlassCatalog.FONTS.map { it.id })
    // v309: winter decoration permanently disabled (snow, pine, Santa, icicles removed).
    private val winterThemeEnabled: Boolean = false

    private var currentTab: Int = readInitialTabIdx()
    private var currentFloatTab: Float = currentTab.toFloat()
    private var customProfileName: String = readPersistedStr(StrVault.x(59510, byteArrayOf(-79,37,-113,116,102,56,70,72,-27), byteArrayOf(-109,32,102,-93,-53,-94,-80,95,-125,94)), "Мой профиль").ifBlank { "Мой профиль" }
    private var currentPresetId: String = readPersistedStr(StrVault.x(47711, byteArrayOf(-30,87,2,-114,121,-9), byteArrayOf(-48,-5,-69,-96,-80,-90,-119)), StrVault.m(1073649621, byteArrayOf(-92,-54,17,-116,-35,5,127,-71,27,50,45,31))).let {
        if (isValidProfileId(it)) it else StrVault.k(13389867, 1498098334, byteArrayOf(-74,113,16,-10,-114,-52,-10,-114,-56,45,126,29))
    }
    private var hasUserSelectedPreset: Boolean = readPersistedBool("tp_user_selected_preset_v339", false)
    private val uiActionTimestamps = HashMap<String, Long>(32)
    private fun allowUiAction(key: String, cooldownMs: Long = 350L): Boolean {
        val now = android.os.SystemClock.uptimeMillis()
        val last = uiActionTimestamps[key] ?: 0L
        if (now - last < cooldownMs) return false
        uiActionTimestamps[key] = now
        return true
    }
    private var isMainTeleportOn: Boolean = false
    private var chunkDaemonEnabled: Boolean = readPersistedBool("tp_chunk_daemon_pref", false)
    private var chunkPowerPct: Int = readPersistedInt("tp_chunk_power_pref", 50).coerceIn(10, 100)
    private var selectConfigPromptModal: FrameLayout? = null
    private var shizukuLoadingOverlay: FrameLayout? = null
    private var shizukuLoadingLabel: TextView? = null
    private val hideShizukuLoadingFallback = Runnable { hideShizukuLoading() }

    private fun showShizukuLoading(label: String = "Подключение Shizuku...") {
        if (destroyed || !isUiAlive()) return
        val ov = shizukuLoadingOverlay ?: run {
            val bg = FrameLayout(activity).apply {
                setBackgroundColor(Color.argb(115, 8, 10, 14))
                visibility = View.GONE
                isClickable = true
                isFocusable = true
            }
            val pill = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(20), dp(14), dp(22), dp(14))
                applyGlass(this, GlassKind.SURFACE, 24, 1.15f)
                elevation = dpf(12f)
            }
            val pb = android.widget.ProgressBar(activity).apply {
                isIndeterminate = true
                indeterminateTintList = ColorStateList.valueOf(Color.WHITE)
            }
            pill.addView(pb, LinearLayout.LayoutParams(dp(22), dp(22)).apply { marginEnd = dp(12) })
            val tv = TextView(activity).apply {
                setTextColor(Color.WHITE)
                textSize = 13.5f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
            }
            shizukuLoadingLabel = tv
            pill.addView(tv)
            bg.addView(pill, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
            attachLazyOverlay(bg).also { shizukuLoadingOverlay = it }
        }
        shizukuLoadingLabel?.text = label
        mainHandler.removeCallbacks(hideShizukuLoadingFallback)
        mainHandler.postDelayed(hideShizukuLoadingFallback, 3200L)
        if (ov.visibility != View.VISIBLE) {
            ov.visibility = View.VISIBLE
            ov.alpha = 1f
        }
    }

    private fun hideShizukuLoading() {
        mainHandler.removeCallbacks(hideShizukuLoadingFallback)
        shizukuLoadingOverlay?.visibility = View.GONE
    }
    private var selectConfigPromptTitle: TextView? = null
    private var selectConfigPromptBody: TextView? = null

    private fun showSelectConfigFirstModal(isIos: Boolean) {
        if (selectConfigPromptModal?.visibility == View.VISIBLE) return
        if (!allowUiAction("cfg_prompt_modal", 650L)) return
        val ov = selectConfigPromptModal ?: run {
            val backdrop = FrameLayout(activity).apply {
                setBackgroundColor(Color.argb(150, 8, 10, 14))
                visibility = View.GONE
                isClickable = true
                isFocusable = true
                setOnClickListener { animateModalHide(this) }
            }
            val box = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86)
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(20), dp(22), dp(20), dp(18))
                applyGlass(this, GlassKind.SURFACE, 28, 1.2f)
                elevation = dpf(14f)
                isClickable = true
            }
            val badge = TextView(activity).apply {
                text = "✦"
                setTextColor(Color.WHITE)
                textSize = 20f
                gravity = Gravity.CENTER
                applyGlass(this, GlassKind.ACTIVE, 999, 1.1f)
            }
            box.addView(badge, LinearLayout.LayoutParams(dp(46), dp(46)).apply { bottomMargin = dp(10) })
            val tTv = TextView(activity).apply {
                setTextColor(Color.WHITE)
                textSize = 17f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
                gravity = Gravity.CENTER
            }
            selectConfigPromptTitle = tTv
            box.addView(tTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
            val bTv = TextView(activity).apply {
                setTextColor(Color.argb(215, 232, 238, 248))
                textSize = 13f
                gravity = Gravity.CENTER
                setLineSpacing(dpf(2.5f), 1f)
            }
            selectConfigPromptBody = bTv
            box.addView(bTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(16) })
            box.addView(createPrimaryButton("Понятно") { animateModalHide(backdrop) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            backdrop.addView(box, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER).apply {
                leftMargin = dp(24); rightMargin = dp(24)
            })
            attachLazyOverlay(backdrop).also { selectConfigPromptModal = it }
        }
        when {
            !hasUserSelectedPreset -> {
                selectConfigPromptTitle?.text = "Сначала выберите профиль"
                selectConfigPromptBody?.text = "Выберите любой профиль — все профили работают в 1:1 с нулевым ускорением."
            }
            isDemonPresetId(currentPresetId) -> {
                selectConfigPromptTitle?.text = "Телепорт ещё не активен"
                selectConfigPromptBody?.text = "Включите движок — параметры применятся через Shizuku автоматически."
            }
            else -> {
                selectConfigPromptTitle?.text = "Телепорт доступен только в профиле «Телепорт»"
                selectConfigPromptBody?.text = "Выберите профиль «Телепорт · Макс 1:1» для максимального отклика без ускорения."
            }
        }
        animateModalShow(ov)
    }
    private val chunkPowerPushRunnable = Runnable {
        val pwr = chunkPowerPct.coerceIn(10, 100)
        val shouldRun = chunkDaemonEnabled && hasUserSelectedPreset && isMainTeleportOn && isDemonPresetId(currentPresetId)
        runBg {
            if (shouldRun && !com.teleport.so2.p0.TeleportEngine.isChunkDaemonEnabled()) {
                com.teleport.so2.p0.TeleportEngine.setChunkDaemonEnabled(true)
            }
            com.teleport.so2.p0.TeleportEngine.setChunkPowerPct(pwr)
        }
    }
    private fun isDemonPresetId(id: String): Boolean = false
    private var userExplicitlyTurnedOff = false
    private var isPadModeEnabled: Boolean = false
    private var currentStretchRatio: String = readPersistedStr(StrVault.x(28583, byteArrayOf(-34,5,25,-124,108,8), byteArrayOf(-72,-71,-22,44,-101,42,82)), StrVault.m(1426210145, byteArrayOf(78,-116,-73))).let { if (it == "1:1" || it == "5:4") "4:3" else it }
    private var ratioTabIsShrink: Boolean = readPersistedBool(StrVault.k(1815426637, 1062754597, byteArrayOf(50,17,82,-112,59,43,9,94,127,20,-116,61,107,-3,25,-122)), currentStretchRatio.startsWith(StrVault.x(53068, byteArrayOf(-17,21,123), byteArrayOf(-75,99,82,122))))
    private var blurryGfxEnabled: Boolean = readPersistedStr(StrVault.m(1404870457, byteArrayOf(76,-56,17,-28,125,19,-46,-26,-44,-112,30,-88,118,22,-37,-119,83,25)), "")
        .let { if (it == StrVault.k(1726562797, 1525729534, byteArrayOf(-118))) true else if (it == StrVault.m(1341877566, byteArrayOf(103))) false else try { bridge.isBlurryGraphicsEnabled() } catch (_: Throwable) { false } }
    private var blurryGfxLevel: Int = readPersistedStr(StrVault.m(1867755425, byteArrayOf(-71,0,21,28,54,114,-26,-46,88,-5,64,-90,38,-99,-81,13)), "")
        .toIntOrNull()?.coerceIn(1, 4)
        ?: try { bridge.getBlurryGraphicsLodLevel().coerceIn(1, 4) } catch (_: Throwable) { 4 }
    private var blurryGfxRenderScale: Int = readPersistedStr(StrVault.k(1747060625, 1336597646, byteArrayOf(-14,70,-54,25,68,-75,95,-19,-22,-101,-48,-96,-46,8,-51,90)), "")
        .toIntOrNull()?.coerceIn(40, 100)
        ?: try { bridge.getBlurryGraphicsRenderScale().coerceIn(40, 100) } catch (_: Throwable) { 100 }
    private var blackSkyEnabled: Boolean = false
    private var plasticineMode: Boolean = readPersistedStr(StrVault.x(40126, byteArrayOf(-110,-115,-38,107,-48,97,1,-84,-63,-116), byteArrayOf(87,-26,44,-82,-115,11,46,57,-80,20,115)), "")
        .let { if (it == StrVault.m(626230282, byteArrayOf(-43))) true else if (it == StrVault.k(531114743, 109709611, byteArrayOf(-43))) false else try { bridge.isPlasticineMode() } catch (_: Throwable) { true } }
    private var universalGfxDownscale: Boolean = readPersistedStr(StrVault.x(48677, byteArrayOf(122,77,-6,15,-18,80,-120,-4,-23,-124,83,5), byteArrayOf(-127,15,-73,-23,-126,38,68,-100,-113,-52,102,73)), "")
        .let { if (it == StrVault.m(1177620415, byteArrayOf(21))) true else if (it == StrVault.k(1279514584, 1194000603, byteArrayOf(-9))) false else try { bridge.isUniversalGfxDownscaleEnabled() } catch (_: Throwable) { false } }
    private var blurryTargetPkg: String = readPersistedStr(StrVault.x(46838, byteArrayOf(-93,21,110,89,-55,-27,-45,-123,76,118,106,20,-40), byteArrayOf(67,-62,11,124,-118,-45,-54,47,58,123,-14,-102,-68)), "")
        .ifBlank { try { bridge.getBlurryTargetPackage() } catch (_: Throwable) { "" } }
    private var blurryTargetLabel: String = readPersistedStr(StrVault.d(35182, byteArrayOf(104,-110,9,84,-50,69,10,44,90,-56,-70,68,-112,23,-69,7,-113,-6,59,-5,61,-88,-12,3,-33,19,33,-113)), "")
        .ifBlank { try { bridge.getBlurryTargetLabel() } catch (_: Throwable) { "Выбрать игру" } }
    private var fpsLockEnabled: Boolean = readInitialFpsLockEnabled()
    private var fpsLockTarget: Int = readInitialFpsLockTarget()
    private var oneClickActive: Boolean = readPersistedStr(StrVault.x(13706, byteArrayOf(-3,-6,-95,-25,-48,62,100,-123), byteArrayOf(103,-94,-121,46,45,-48,28,8)), StrVault.m(35177654, byteArrayOf(-117))) == StrVault.k(1007307605, 53349860, byteArrayOf(-95))

    // 19 Sens sliders + Crosshair + Overclock + Gyro slider values map
    private val sliderValues = HashMap<String, Int>()
    private val sliderBindings = HashMap<String, SliderBinding>()

    // Crosshair state (dual-persisted via SharedPreferences + bridge native UI memory)
    private var chEnabled: Boolean = readPersistedBool(StrVault.x(29831, byteArrayOf(51,-117,51,113,-89), byteArrayOf(42,78,60,118,-4)), false)
    private var chType: String = readPersistedStr(StrVault.m(600130606, byteArrayOf(-111,-17,17,39,3,-54,112)), StrVault.k(1094540772, 729478418, byteArrayOf(63,-39,100,-65,83))).ifBlank { StrVault.x(32736, byteArrayOf(49,10), byteArrayOf(33,30,85)) }
    private var chColorHex: String = readPersistedStr(StrVault.m(1439566408, byteArrayOf(-119,67,-53,-29,-63,12,74,11)), StrVault.k(146476146, 1204204470, byteArrayOf(80,125,-99,124,-85,105,-105))).ifBlank { StrVault.x(56518, byteArrayOf(51,68,72), byteArrayOf(92,64,-116,23)) }
    private var chOutline: Boolean = readPersistedBool(StrVault.m(271045831, byteArrayOf(-4,75,-127,-108,-125,86,1,11,-105,100)), true)
    private var previewDayMode: Boolean = readPersistedBool(StrVault.k(1591058707, 385378363, byteArrayOf(80,-32,106,-108,97,65,-1,-121,-47,-16,-116)), false)
    private var previewZoomFactor: Float = readPersistedFloat(StrVault.x(22373, byteArrayOf(-45,-49,21), byteArrayOf(-35,-38,-68,-111)), 1f).coerceIn(1f, 3f)

    // Gyro state + live sensor visualizer
    private var gyroEnabled: Boolean = readPersistedBool(StrVault.m(873366621, byteArrayOf(-38,114,-39,-4,-119,83,81,4,-53)), false)
    private var gyroOffsetPitch: Float = readPersistedFloat(StrVault.k(369902835, 1974005528, byteArrayOf(-16,59,-72,-76,69,-44,-61,-22,52,-126)), 0f)
    private var gyroOffsetRoll: Float = readPersistedFloat(StrVault.x(35836, byteArrayOf(-15,-113,121,-46,37), byteArrayOf(-39,103,124,23,105)), 0f)
    private var rawPitchDeg: Float = 0f
    private var rawRollDeg: Float = 0f
    private var filteredPitchDeg: Float = 0f
    private var filteredRollDeg: Float = 0f

    private val sensorManager: SensorManager? =
        activity.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private var gyroSensorRegistered = false
    private val registeredGyroSensors = ArrayList<Sensor>()
    private var hasRotationVectorSensor = false
    private var hasPhysicalGyroscope = false
    private var lastGyroEventNs = 0L
    private val gyroListener = object : SensorEventListener {
        // v373: scratch-массивы переиспользуются (до 200 событий/с),
        // раньше 2 аллокации на каждое событие -> GC-churn
        private val rotMatrixScratch = FloatArray(9)
        private val orientationScratch = FloatArray(3)
        private fun publishOrientation() {
            if (currentTab == 3 && gyroEnabled) {
                val sensitivity = ((sliderValues[StrVault.m(899824489, byteArrayOf(-79,100,-77,-15,-15,-105,54,46,-87,-30,-5,-77))] ?: 100).coerceIn(50, 400) / 100f)
                val smooth = (sliderValues[StrVault.k(911549747, 1387313426, byteArrayOf(-78,-56,-26,63,82,7,119,-39,60,-12,-44,90,-36,46))] ?: 35).coerceIn(0, 100)
                val deadzone = (sliderValues[StrVault.x(32598, byteArrayOf(26,-53,-23,-10,109,-83,43,-115), byteArrayOf(-6,-127,-57,21,-68,-19,-119,-12))] ?: 2).coerceIn(0, 30).toFloat()
                val alpha = (1f - smooth / 100f).coerceIn(0.05f, 1f)
                val targetPitch = (rawPitchDeg - gyroOffsetPitch) * sensitivity
                val targetRoll = (rawRollDeg - gyroOffsetRoll) * sensitivity
                filteredPitchDeg += (targetPitch - filteredPitchDeg) * alpha
                filteredRollDeg += (targetRoll - filteredRollDeg) * alpha
                val p = if (kotlin.math.abs(filteredPitchDeg) < deadzone) 0f else filteredPitchDeg
                val r = if (kotlin.math.abs(filteredRollDeg) < deadzone) 0f else filteredRollDeg
                gyroRadarView?.updateOrientation(p, r)
                gyroPitchVal?.text = String.format(Locale.US, StrVault.m(1615377576, byteArrayOf(-75,-28,81,47,35,-54)), p)
                gyroRollVal?.text = String.format(Locale.US, StrVault.k(994249047, 1253547241, byteArrayOf(20,72,-118,-5,108,16)), r)
            }
        }

        override fun onSensorChanged(event: SensorEvent) {
            when (event.sensor.type) {
                Sensor.TYPE_ROTATION_VECTOR -> {
                    if (event.values.size >= 3) {
                        SensorManager.getRotationMatrixFromVector(rotMatrixScratch, event.values)
                        SensorManager.getOrientation(rotMatrixScratch, orientationScratch)
                        rawPitchDeg = Math.toDegrees(orientationScratch[1].toDouble()).toFloat()
                        rawRollDeg = Math.toDegrees(orientationScratch[2].toDouble()).toFloat()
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
    private val rootLayout: FrameLayout = object : FrameLayout(activity) {
        override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
            val activeDrag = activeCardDragSession
            if (activeDrag != null) {
                when (ev.actionMasked) {
                    MotionEvent.ACTION_MOVE -> {
                        cancelUiEditIdlePrompt()
                        onActiveFloatingCardMove(ev)
                        return true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        finishActiveFloatingCardDrag(commitSave = true)
                        return true
                    }
                    MotionEvent.ACTION_DOWN -> {
                        finishActiveFloatingCardDrag(commitSave = true)
                    }
                }
            }
            if (uiEditMode && uiEditSaveModal?.visibility != View.VISIBLE) {
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> cancelUiEditIdlePrompt()
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> scheduleUiEditIdlePrompt(3800L)
                }
            }
            return super.dispatchTouchEvent(ev)
        }
    }
    private var animatedBgView: AnimatedBgView? = null
    private var hdBgView: HdBgView? = null
    private var shaderFxView: ShaderFxView? = null
    private var snowBgView: NewYearSnowBgView? = null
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
    private var profileSetupHintTv: TextView? = null
    private var demonPowerRowView: View? = null
    private var editorScopeNoteTv: TextView? = null
    private val profileCardViews = HashMap<String, View>()
    private var activeConfigEditorBadge: TextView? = null
    private var activeConfigEditorHeader: TextView? = null
    private var openCustomAccordionAction: (() -> Unit)? = null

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
    private var replayProfileTile: LinearLayout? = null
    private var replayProfileSubTv: TextView? = null
    private var replayProfileSwitchRender: ((Boolean, Boolean) -> Unit)? = null
    private var stretchPreviewBox: StretchPreviewBoxView? = null
    private val ratioPillViews = HashMap<String, View>()
    private var stretchBtnLabel: TextView? = null

    private var blurryGfxBadge: TextView? = null
    private var blurryGfxPreview: BlurryGfxPreviewView? = null
    private var blurryGfxStatusTv: TextView? = null
    private var blurryGfxToggleRender: ((Boolean, Boolean) -> Unit)? = null
    private var blackSkyStatusTv: TextView? = null
    private var blackSkyToggleRender: ((Boolean, Boolean) -> Unit)? = null
    private val blurryLodPillViews = HashMap<Int, View>()
    private val blurryLodTitleTvs = HashMap<Int, TextView>()
    private val blurryLodSubTvs = HashMap<Int, TextView>()
    private var stylePlasticinePill: View? = null
    private var stylePotatoPill: View? = null
    private var gfxSupportDiagTv: TextView? = null
    private var univDownscaleToggleRender: ((Boolean, Boolean) -> Unit)? = null
    private var blurryToggleRowView: View? = null
    private var blurryOptionsContainer: View? = null
    private var blackSkyRowView: View? = null
    private var univDownscaleRowView: View? = null
    private var univDownscaleSubTv: TextView? = null
    private var blurryApplyBtnView: TextView? = null
    private data class InstalledAppEntry(
        val pkg: String,
        val label: String,
        val iconBmp: Bitmap?,
        val isGame: Boolean
    ) { override fun toString(): String = "" }
    private var diagLogCrashTabOnly: Boolean = false
    private var diagLogTabAllBtn: TextView? = null
    private var diagLogTabCrashBtn: TextView? = null
    private var cachedInstalledApps: List<InstalledAppEntry>? = null
    @Volatile private var loadingInstalledApps: Boolean = false
    private var blurryAppDropdownOpen: Boolean = false
    private var blurryAppPickerBtnView: View? = null
    private var blurryAppPickerIconIv: ImageView? = null
    private var blurryAppPickerLabelTv: TextView? = null
    private var blurryAppPickerChevronTv: TextView? = null
    private var blurryAppDropdownOuterRow: LinearLayout? = null
    private var blurryAppDropdownCard: LinearLayout? = null
    private var blurryAppListCol: LinearLayout? = null
    private var stretchStatusTv: TextView? = null
    private var wideHitboxRowView: View? = null
    private var wideHitboxSubTv: TextView? = null
    private var wideHitboxToggleRender: ((Boolean, Boolean) -> Unit)? = null
    private var masterOptCardView: View? = null
    private var masterOptIconView: TextView? = null
    private var masterOptTelTv: TextView? = null
    private var masterOptStatusTv: TextView? = null
    private var masterOptSwitchRender: ((Boolean, Boolean) -> Unit)? = null
    private val masterOptChipViews = ArrayList<TextView>()
    private var fpsLockToggleRowView: View? = null

    private data class DeviceCapsUi(
        val probed: Boolean = false,
        val shizukuReady: Boolean = false,
        val stretchAvailable: Boolean = false,
        val univDownscaleAvailable: Boolean = false,
        val angleAvailable: Boolean = false,
        val gameModeAvailable: Boolean = false,
        val vulkanLayerAvailable: Boolean = false,
        val blackSkyAvailable: Boolean = false,
        val masterOptAvailable: Boolean = false,
        val refreshLockAvailable: Boolean = false,
        val wmReason: String = StrVault.k(1533821115, 342077272, byteArrayOf(-17,76,84,62,76,-113,36,-110,59,51,-57,33,99,15,-71,103,1,-2,-83,28,-18,44,93,-32,76,68,79,0,25,94,2,53,20,-115,73,76,-37,91,-23,-53,55,-56)),
        val blackSkyReason: String = StrVault.x(3795, byteArrayOf(99,-19,-60,-32,-127,5,110,23,-26,89,3,75,99,-30,-128,-70,-96,-119,-45,-85,53), byteArrayOf(69,-107,-101,92,-27,-87,-73,62,-67,-110,43,-17,-124,102,-60,-56,60,98,109,-37,-99)),
        val boostReason: String = StrVault.m(960930989, byteArrayOf(-1,-93,-73,104,15,-22,-32,-98,-103,-63,23,-5,75,52,-117,112,3,42,89,31,89,35,19,11,-12,80,124,74,48,-77,-20,67,-123,-60,82,32,-31,-79,9,35,57,35)),
        val refreshReason: String = StrVault.k(311960253, 824983803, byteArrayOf(-36,-127,41,-101,4,-39,-41,-1,-97,109,-25,49,116,-73,-22,-6,-72,-108,-21,90,105,21,-78,83,-72,6,101,47,-95,50,121,-66,-96,-62,24,46,-121,71,66,79,57,4)),
        val summary: String = StrVault.x(58545, byteArrayOf(39,-29,-69,99,67,-50,-100,-50,1,-76,52,0,-79,-63,122,87,95), byteArrayOf(76,36,-4,29,-90,55,-115,-124,-122,19,16,-121,127,106,-48,-108,-44))
    ) {
        override fun toString(): String = ""
        fun canBlurry(@Suppress("UNUSED_PARAMETER") scalePct: Int, @Suppress("UNUSED_PARAMETER") univFallback: Boolean): Boolean {
            if (!shizukuReady) return false
            return vulkanLayerAvailable || angleAvailable || gameModeAvailable || univDownscaleAvailable
        }
        fun blurryReason(scalePct: Int, univFallback: Boolean): String {
            if (!shizukuReady) return StrVault.m(1499694216, byteArrayOf(-80,-27,-104,-82,-26,-34,78,22,-2,-34,78,61,-22,6,-70,108,13,-22,-11,85,65,-1,3,78,-91,94,-63,125))
            if (scalePct >= 100 && !vulkanLayerAvailable) {
                return if (gameModeAvailable || univDownscaleAvailable) {
                    StrVault.k(1690055458, 2083921639, byteArrayOf(34,45,20,86,67,90,97,-52,-105,-9,61,69,39,-29,-103,85,-100,35,-127,-95,56,13,-71,-7,-60,75,-74,111,48,-87,112,16,125,-20,-94,60,-110,-66,11,8,-115,-120,72,115,-55,50,65,22,-90,-88,-31,-1,-57,111,-95,-120,-78,-3,-68,-74,-53,7,-2,107,39,-116,46,-22,79,89,116,23,-51,-122,-8,110,3,78,-105,-47,-53,-8,84,-55,-126,-68,-16,15,108,-60,0,37,-16,-12,95,-101,-82,28,18,-55,8,-9,-95,102,73,-54,-110,-104,62,56,97,-49,65,-111,93,3,14,-54,69,-4,15,-97,17,21,-16,16,63,77,65,96,-82,27,113,-101,-103,-108,-101,15,84,-117,-35,-75,-48,-49,42,-93,-21,127,-99,-12,23,75,38,-99,120,76,-3,30,-72,-9,16,29,87,95,54,-3,71,-11,124,-29,16,-90,10,102,-50,-47,33,-64,-58,9,-80,-95,62,-114,11,-89,-60,-10,-69,124,17))
                } else {
                    StrVault.x(46336, byteArrayOf(99,-127,-54,-37,-45,-62,59,-19,-2,88,-74,125,109,-29,1,54,110,-72,123,-17,-90,-97,-30,68,123,33,47,-38,5,64,60,-33,-54,-97), byteArrayOf(-123,-97,87,122,-106,16,-2,80,-4,103,39,-20,45,47,-115,-46,15,83,-21,-102,-121,102,7,-117,-47,20,-113,118,106,-97,94,63,36,-118,27))
                }
            }
            if (scalePct < 100 && !gameModeAvailable && univDownscaleAvailable && !univFallback) {
                return (StrVault.d(55096, byteArrayOf(-20,-59,56,-78,64,21,-1,55,41,54,101,-87,-14,77,-15,122,-80,-1,107,82,-64,45,43,64,109,68,-97,80,-6,99,-87,33,114,-21,16,25,71,86,-36,81,-119,-113,-38,51,15,74,-80,77,-9,115,25,116,67,-40,99,-12,98,112,77,-12,-113,-71,-4,-93,49,98,51,-58,-3,-60,23,-91,-63,-54,93,74,-92,-82,-39,-123,-76,-26,-106,-118,66,-73,34,-45,106,21,39,101,85,19,117,4,111,-7,-64,30,30,17,-70,-52,-11,-72,-101,58,-4,-10,46,-19,47,-76,-121,78,-9,123,40,-76,-33,30,35,21)) + ((scalePct).toString()) + "%")
            }
            return wmReason.ifBlank { StrVault.m(1057430509, byteArrayOf(46,-37,-6,-22,-5,9,116,67,-73,127,-41,74,-55,-115,-63,103,38,-1,127,77,37,72,6,0,-89,-100,-97,-58,-53,53,-23,-47,-127,-92,-61,-40,18,127,97,-1,-73,59,-22,-128,73,37,76,90,17,9,94,125,10,79,90,-89,-128,42,121,-107,-77,-13,-6,-125,-25,51,-115,-15,-50,5,-45,-124,-72,31,29,33,-41,-58,-70,-20,118,27,-114,94,121,97,-57,-82)) }
        }
    }

    @Volatile private var deviceCaps = DeviceCapsUi()
    private val blurryScalePillViews = HashMap<Int, View>()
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
    private var scanTierBadgeBtn: TextView? = null
    private var lastScanTier: String = StrVault.k(1170200751, 578410965, byteArrayOf(97,68,120,-69,-90))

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
    // v309: sequential post-activation permission onboarding
    private var onboardingOverlay: FrameLayout? = null
    private val onboardingQueue = ArrayList<Int>()
    private var onboardingStepPos: Int = 0
    private var onboardingActiveStep: Int = -1
    private var onboardingAwaitingSystem: Boolean = false
    private val PERM_STEP_NOTIFICATIONS = 1
    private val PERM_STEP_MICROPHONE = 2
    private val PERM_STEP_STORAGE = 3
    private val PERM_STEP_OVERLAY = 4
    private val PERM_STEP_SHIZUKU = 5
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
    private var diagLogModal: FrameLayout? = null
    private var diagLogPreviewTv: TextView? = null
    private var diagLogStatusTv: TextView? = null
    private var diagLogSavedPathTv: TextView? = null
    private var diagLogToggleRender: ((Boolean, Boolean) -> Unit)? = null
    // v276 Encrypted Config Share + Interactive UI Layout Editor state
    private var configExportModal: FrameLayout? = null
    private var configExportCodeTv: TextView? = null
    private var configExportSelectedId: String = StrVault.m(1953727213, byteArrayOf(-78,-14,6,105,124,-8,-7,-78,-11,-23,96,-49,-120))
    private var configExportPillsRow: LinearLayout? = null
    private var configImportModal: FrameLayout? = null
    private var configImportCodeEt: EditText? = null
    private var configImportNameEt: EditText? = null
    private var uiEditMode: Boolean = false
    private var uiEditBannerView: LinearLayout? = null
    private var uiEditEdgeHintView: TextView? = null
    private var uiEditSaveModal: FrameLayout? = null
    private var configHoldPromptModal: FrameLayout? = null
    private var configHoldTargetId: String = ""
    private var configHoldDeleteBtn: TextView? = null
    private val movableCardWrappers = LinkedHashMap<String, FrameLayout>()
    private val defaultTabCardIds: Array<List<String>> = arrayOf(
        listOf("card_engine_hub", "card_save_all_bar", "acc_sens_presets", "acc_sens_sliders", "acc_sens_shelf", "acc_crosshair"),
        listOf("acc_stretch", "acc_gfx_potato"),
        listOf("card_master_opt", "acc_boost_hardware", "acc_boost_touch_net", "acc_boost_thermal"),
        listOf("card_gyro_calib", "acc_gyro_tuner")
    )
    private var uiLayoutTabs: Array<MutableList<String>> = Array(4) { i -> defaultTabCardIds[i].toMutableList() }
    private var uiProfileOrder: MutableList<String> = mutableListOf()
    private val uiEditIdleRunnable = Runnable {
        if (!destroyed && !isUiPaused && uiEditMode && uiEditSaveModal?.visibility != View.VISIBLE) {
            openUiEditSaveModal()
        }
    }

    // =========================================================================
    // v279 IMMUNE 120-144 FPS CHOREOGRAPHER MOTION ENGINE
    // Runs on Choreographer + uptimeMillis -> NEVER killed by gaming animator_duration_scale=0.0!
    // =========================================================================
    private data class ActiveTween(
        val startMs: Long,
        val durationMs: Long,
        val interpolator: TimeInterpolator,
        val onUpdate: (Float) -> Unit,
        val onEnd: (() -> Unit)?
    ) { override fun toString(): String = "" }

    private val activeTweens = LinkedHashMap<Any, ActiveTween>()
    private var tweenLoopPosted: Boolean = false
    private var uiEditWigglePosted: Boolean = false
    private var uiEditWiggleStartMs: Long = 0L
    private var activeDraggedCardId: String? = null
    private var hasPlayedInitialEntrance: Boolean = false
    private var lastEditBlurRefreshMs: Long = 0L
    private val tmpScreenLoc = IntArray(2)
    private val tmpScrollLoc = IntArray(2)
    // v280 Frame-rate-independent auto-scroll while dragging cards/configs near bottom/top edge
    private var dragAutoScrollPosted: Boolean = false
    private var dragAutoScrollLastNs: Long = 0L
    private var dragAutoScrollTick: ((Float) -> Unit)? = null
    // v281 Top-level Floating Drag Overlay so cards stay glued under finger across tab switches!
    private data class FloatingCardDragSession(
        val cardId: String,
        val cardView: FrameLayout,
        val placeholder: View,
        val origLeft: Float,
        val origTop: Float,
        val grabRawX: Float,
        val grabRawY: Float,
        var lastRawX: Float,
        var lastRawY: Float,
        var pendingEdgeDir: Int = 0,
        var lastTabSwitchMs: Long = 0L
    ) { override fun toString(): String = "" }
    private var dragOverlayLayer: FrameLayout? = null
    private var activeCardDragSession: FloatingCardDragSession? = null
    private val locFloatingCard = IntArray(2)
    private val locFloatingOther = IntArray(2)

    private val tweenFrameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            tweenLoopPosted = false
            if (destroyed || activeTweens.isEmpty()) {
                activeTweens.clear()
                return
            }
            val now = SystemClock.uptimeMillis()
            val snapshot = ArrayList<Pair<Any, ActiveTween>>(activeTweens.size)
            activeTweens.forEach { (k, v) -> snapshot.add(k to v) }
            val finished = ArrayList<Pair<Any, (() -> Unit)?>>()
            for ((k, tw) in snapshot) {
                if (activeTweens[k] !== tw) continue
                val rawT = if (tw.durationMs <= 0L) 1f else ((now - tw.startMs).toFloat() / tw.durationMs.toFloat()).coerceIn(0f, 1f)
                val eased = tw.interpolator.getInterpolation(rawT)
                try { tw.onUpdate(eased) } catch (_: Throwable) {}
                if (rawT >= 1f) {
                    if (activeTweens[k] === tw) {
                        activeTweens.remove(k)
                        finished.add(k to tw.onEnd)
                    }
                }
            }
            for ((_, endCb) in finished) {
                try { endCb?.invoke() } catch (_: Throwable) {}
            }
            if (!destroyed && activeTweens.isNotEmpty() && !tweenLoopPosted) {
                tweenLoopPosted = true
                Choreographer.getInstance().postFrameCallback(this)
            }
        }
    }

    private fun runImmuneTween(
        key: Any,
        durationMs: Long,
        interpolator: TimeInterpolator = IosSpringPhysics.iosSheetCurve(),
        onUpdate: (Float) -> Unit,
        onEnd: (() -> Unit)? = null
    ) {
        if (destroyed) return
        activeTweens[key] = ActiveTween(
            startMs = SystemClock.uptimeMillis(),
            durationMs = durationMs.coerceAtLeast(1L),
            interpolator = interpolator,
            onUpdate = onUpdate,
            onEnd = onEnd
        )
        if (!tweenLoopPosted) {
            tweenLoopPosted = true
            Choreographer.getInstance().postFrameCallback(tweenFrameCallback)
        }
    }

    private fun cancelImmuneTween(key: Any) {
        activeTweens.remove(key)
    }

    private fun cancelAllImmuneTweens() {
        activeTweens.clear()
        tweenLoopPosted = false
        try { Choreographer.getInstance().removeFrameCallback(tweenFrameCallback) } catch (_: Throwable) {}
        stopDragAutoScroll()
        stopUiEditWiggle()
    }

    private val dragAutoScrollCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            dragAutoScrollPosted = false
            val tick = dragAutoScrollTick
            if (destroyed || isUiPaused || !uiEditMode || tick == null) {
                dragAutoScrollLastNs = 0L
                return
            }
            val dtSec = if (dragAutoScrollLastNs > 0L) {
                ((frameTimeNanos - dragAutoScrollLastNs) * 1e-9f).coerceIn(0.002f, 0.032f)
            } else {
                0.008f
            }
            dragAutoScrollLastNs = frameTimeNanos
            try { tick(dtSec) } catch (_: Throwable) {}
            if (!destroyed && !isUiPaused && uiEditMode && dragAutoScrollTick != null && !dragAutoScrollPosted) {
                dragAutoScrollPosted = true
                Choreographer.getInstance().postFrameCallback(this)
            }
        }
    }

    private fun startDragAutoScroll(tick: (Float) -> Unit) {
        dragAutoScrollTick = tick
        dragAutoScrollLastNs = 0L
        if (!dragAutoScrollPosted && !destroyed) {
            dragAutoScrollPosted = true
            Choreographer.getInstance().postFrameCallback(dragAutoScrollCallback)
        }
    }

    private fun stopDragAutoScroll() {
        dragAutoScrollTick = null
        dragAutoScrollPosted = false
        dragAutoScrollLastNs = 0L
        try { Choreographer.getInstance().removeFrameCallback(dragAutoScrollCallback) } catch (_: Throwable) {}
    }

    private fun computeDragAutoScrollDeltaPx(fingerRawY: Float, dtSec: Float): Int {
        val sv = mainScrollView ?: return 0
        val content = sv.getChildAt(0) ?: return 0
        val maxScrollY = (content.height - sv.height).coerceAtLeast(0)
        if (maxScrollY <= 0) return 0
        sv.getLocationOnScreen(tmpScrollLoc)
        val svTop = tmpScrollLoc[1].toFloat()
        val svBottom = svTop + sv.height.toFloat()
        val bottomEdgeStart = svBottom - (dpf(158f) + insetBottomPx.toFloat())
        val topEdgeEnd = svTop + (if (insetTopPx > 0) insetTopPx.toFloat() else dpf(32f)) + dpf(104f)
        return when {
            fingerRawY > bottomEdgeStart && sv.scrollY < maxScrollY -> {
                val depth = ((fingerRawY - bottomEdgeStart) / dpf(118f)).coerceIn(0.08f, 1f)
                val spd = dpf(240f) + dpf(720f) * (depth * depth)
                (spd * dtSec).roundToInt().coerceAtLeast(1)
            }
            fingerRawY < topEdgeEnd && sv.scrollY > 0 -> {
                val depth = ((topEdgeEnd - fingerRawY) / dpf(96f)).coerceIn(0.08f, 1f)
                val spd = dpf(240f) + dpf(720f) * (depth * depth)
                -(spd * dtSec).roundToInt().coerceAtLeast(1)
            }
            else -> 0
        }
    }

    private fun setCardHardwareLayerSafe(v: View, enable: Boolean) {
        if (enable) {
            val maxTex = 4096
            if (v.width in 1..maxTex && v.height in 1..maxTex) {
                if (v.layerType != View.LAYER_TYPE_HARDWARE) {
                    v.setLayerType(View.LAYER_TYPE_HARDWARE, null)
                }
            } else if (v.layerType != View.LAYER_TYPE_NONE) {
                v.setLayerType(View.LAYER_TYPE_NONE, null)
            }
        } else if (v.layerType != View.LAYER_TYPE_NONE) {
            v.setLayerType(View.LAYER_TYPE_NONE, null)
        }
    }

    private fun syncEditModeHardwareLayers(enable: Boolean) {
        if (!enable) {
            movableCardWrappers.values.forEach { setCardHardwareLayerSafe(it, false) }
            return
        }
        val activeIds = uiLayoutTabs.getOrNull(currentTab)
        movableCardWrappers.forEach { (cid, w) ->
            val onActiveTab = (activeIds != null && cid in activeIds)
            setCardHardwareLayerSafe(w, onActiveTab)
        }
    }

    private fun requestNavBlurThrottled() {
        if (uiStyleMode != UiStyleMode.IOS) return
        val now = SystemClock.uptimeMillis()
        if (now - lastEditBlurRefreshMs >= 16L) {
            lastEditBlurRefreshMs = now
            (bottomNavBar as? FrostedNavBarLayout)?.requestBlurRefresh()
            (navLiquidLens as? LiquidDropletNavLensView)?.requestLightBlurRefresh()
            LiveCardBackdropBlurEngine.invalidateVisibleHosts()
        }
    }

    private val uiEditWiggleCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            uiEditWigglePosted = false
            if (destroyed || isUiPaused || !uiEditMode) {
                movableCardWrappers.values.forEach {
                    it.rotation = 0f
                    setCardHardwareLayerSafe(it, false)
                }
                return
            }
            val activeIds = uiLayoutTabs.getOrNull(currentTab)
            if (activeIds != null && activeIds.isNotEmpty()) {
                val sv = mainScrollView
                val svScrollY = sv?.scrollY ?: 0
                val svH = sv?.height ?: 0
                val vpTop = tabViewport?.top ?: 0
                val visTop = svScrollY - dp(80)
                val visBottom = svScrollY + svH + dp(80)
                val elapsedSec = (SystemClock.uptimeMillis() - uiEditWiggleStartMs) * 0.001
                for (idx in activeIds.indices) {
                    val cid = activeIds[idx]
                    val w = movableCardWrappers[cid] ?: continue
                    if (cid == activeDraggedCardId) {
                        if (w.rotation != 0f) w.rotation = 0f
                        continue
                    }
                    // Viewport culling: only animate cards actually visible on screen (zero hidden-tab waste!)
                    if (svH > 0) {
                        val cardTop = vpTop + w.top
                        val cardBot = vpTop + w.bottom
                        if (cardBot < visTop || cardTop > visBottom) {
                            if (w.rotation != 0f) w.rotation = 0f
                            continue
                        }
                    }
                    // Keep visible wiggling cards GPU-cached as hardware textures (0.05ms quad rotation!)
                    setCardHardwareLayerSafe(w, true)
                    val phase = idx * 1.15
                    w.rotation = (kotlin.math.sin(elapsedSec * 9.5 + phase) * 0.48).toFloat()
                }
            }
            if (!destroyed && uiEditMode && !isUiPaused) {
                uiEditWigglePosted = true
                Choreographer.getInstance().postFrameCallback(this)
            }
        }
    }

    private fun startUiEditWiggle() {
        if (uiEditWigglePosted || !uiEditMode || destroyed) return
        uiEditWiggleStartMs = SystemClock.uptimeMillis()
        syncEditModeHardwareLayers(true)
        uiEditWigglePosted = true
        Choreographer.getInstance().postFrameCallback(uiEditWiggleCallback)
    }

    private fun stopUiEditWiggle() {
        uiEditWigglePosted = false
        try { Choreographer.getInstance().removeFrameCallback(uiEditWiggleCallback) } catch (_: Throwable) {}
        movableCardWrappers.values.forEach {
            it.rotation = 0f
            setCardHardwareLayerSafe(it, false)
        }
    }
    private var nickEditInput: EditText? = null
    private val chatManager: TeleportChatManager by lazy {
        TeleportChatManager(activity.applicationContext).apply {
            onStatusChanged = { status, online ->
                if (!destroyed) {
                    chatStatusTv?.text = status
                    chatStatusDot?.background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(Color.parseColor(if (online) StrVault.x(8105, byteArrayOf(81,71,-14), byteArrayOf(-123,-97,97,-48)) else StrVault.m(1903468221, byteArrayOf(-62,-105,-89,116,-1,72,8))))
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
    @Volatile private var isUiPaused = false
    private var isAuthScreenShown = true
    private var cachedShizukuReady = false
    private var initialCrosshairSynced = false
    private val typefaceCache = HashMap<Pair<Typeface, Int>, Typeface>()
    @Volatile private var fpsLockOperationInProgress = false
    private var lastToggleAt = 0L

    private val persistConfigRunnable = Runnable {
        if (destroyed) return@Runnable
        try {
            val js = buildMasterConfigJson()
            prefs.edit().putString(StrVault.x(59521, byteArrayOf(-24,-112,-94,-18,-73,-12,20), byteArrayOf(-110,-4,9,116,69,86,-67)), js).apply()
            runBg { try { bridge.saveFullConfigJson(js) } catch (_: Throwable) {} }
        } catch (_: Throwable) {}
    }
    private val crosshairIpcRunnable = Runnable {
        pushCrosshairIpcNow()
    }

    private val statusRefreshRunnable = object : Runnable {
        override fun run() {
            if (destroyed || isUiPaused) return
            runBg {
                var hardOk = try { bridge.isSessionHardVerified() } catch (_: Throwable) { false }
                var natOk = try { NativeGuard.isIntegrityOk() && NativeGuard.isSessionActive() } catch (_: Throwable) { false }
                if ((!hardOk || !natOk) && !bridge.getSavedKey().isNullOrBlank()) {
                    try { bridge.tryRestoreNativeSessionAfterRecovery() } catch (_: Throwable) {}
                    hardOk = try { bridge.isSessionHardVerified() } catch (_: Throwable) { false }
                    natOk = try { NativeGuard.isIntegrityOk() && NativeGuard.isSessionActive() } catch (_: Throwable) { false }
                }
                val shReady = try { bridge.isShizukuReady() } catch (_: Throwable) { false }
                mainHandler.post {
                    if (destroyed || isUiPaused) return@post
                    if (!hardOk || !natOk) {
                        enforceAuthGateSentinel(hardOk, natOk)
                    }
                    if (shReady != cachedShizukuReady || (!shReady && isMainTeleportOn)) {
                        refreshShizukuIndicator(shReady)
                    }
                }
            }
            mainHandler.postDelayed(this, 15000L)
        }
    }

    private fun enforceAuthGateSentinel(hardOk: Boolean, natOk: Boolean) {
        if (destroyed || isUiPaused) return
        if (prefs.getBoolean("tp_hard_key_activated_v332", false) && !bridge.getSavedKey().isNullOrBlank()) {
            val ok = try {
                bridge.tryRestoreNativeSessionAfterRecovery() && bridge.isSessionHardVerified() && NativeGuard.isSessionActive()
            } catch (_: Throwable) { false }
            if (ok) return
        }
        if (!hardOk || !natOk) {
            if (!isAuthScreenShown || authOverlay?.visibility != View.VISIBLE) {
                try { chatManager.disconnect() } catch (_: Throwable) {}
                chatOverlay?.visibility = View.GONE
                if (isMainTeleportOn) {
                    isMainTeleportOn = false
                    savePersistedStr(StrVault.k(45909070, 303362262, byteArrayOf(-79,-114,97,123,-52,127,-32,5,-104,73,66,-98,63,-106,37,-106,-1)), StrVault.m(659724280, byteArrayOf(105,21,43)))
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
            if (destroyed || isUiPaused) return
            pollLicenseExpiration()
            mainHandler.postDelayed(this, 45000L)
        }
    }

    init {
        tabGapPx = dp(16)
        initDefaultSliderValues()
        loadSavedMasterConfig(silent = true)
        if (!prefs.getBoolean("v342_clean_init_v1", false)) {
            prefs.edit()
                .putBoolean("v342_clean_init_v1", true)
                .putBoolean("tp_user_selected_preset_v339", false)
                .putBoolean("tp_main_engine_on_v339", false)
                .putBoolean("tp_chunk_daemon_pref", false)
                .putBoolean("tp_chunk_daemon_ui", false)
                .commit()
            hasUserSelectedPreset = false
            isMainTeleportOn = false
            chunkDaemonEnabled = false
            userExplicitlyTurnedOff = true
            savePersistedStr("main_engine_power", "off")
        } else {
            hasUserSelectedPreset = readPersistedBool("tp_user_selected_preset_v339", false)
            isMainTeleportOn = hasUserSelectedPreset && readPersistedBool("tp_main_engine_on_v339", false)
            userExplicitlyTurnedOff = !isMainTeleportOn
            chunkDaemonEnabled = hasUserSelectedPreset && isMainTeleportOn && isDemonPresetId(currentPresetId)
        }
        sliderValues["tp_chunk_power"] = chunkPowerPct
        com.teleport.so2.p0.TeleportEngine.setChunkPowerPct(chunkPowerPct)
        com.teleport.so2.p0.TeleportEngine.setChunkDaemonEnabled(hasUserSelectedPreset && isMainTeleportOn && chunkDaemonEnabled && isDemonPresetId(currentPresetId))
        if (!prefs.getBoolean(StrVault.m(1284733160, byteArrayOf(-112,67,-75,114,-115,-93,-3,-118,-90,66,114,49,-10,45,-47,-117,-123,-68,-124,89,82,-86,40,27,70,4)), false)) {
            val savedSharp = readPersistedInt(StrVault.k(508417869, 1841173875, byteArrayOf(-16,-114,-20,58,-13,-21,-22,93,15,-109,-87,-30,96,12,-114,41,-69,41,56,-16,82,-51,-114)), 100).coerceIn(0, 200)
            val tN = savedSharp / 200.0f
            val healedAd = ProfileTuning(
                gain = 100, gainX = 100, gainY = 100,
                chunk = 10, predict = 0, inertia = 0, phaseLead = 0, microBoost = 0,
                settleMs = 0, touchFilter = 0, dz = 0, nz = 0, snap = 3, straighten = 22,
                anchor = false, antiTremorRecoil = false
            )
            saveTuningObjectForProfile(StrVault.x(54131, byteArrayOf(64,-85,87,33,38,-15), byteArrayOf(8,120,-37,100,38,-21,-70)), healedAd)
            saveTuningObjectForProfile(StrVault.m(1863874773, byteArrayOf(99,41,17,-35,-104,-91,-77,-57,53,7,112,28)), defaultTuningForProfile(StrVault.k(185137958, 2047330841, byteArrayOf(-85,-2,95,80,120,118,120,-41,-66,96,53,-1))))
            prefs.edit()
                .putBoolean(StrVault.x(51452, byteArrayOf(62,-90,-26,-99,104,-24,-75,98,-94,79,-67), byteArrayOf(-71,59,-29,109,-67,-100,-26,-111,-106,-113,38)), true)
                .putBoolean(StrVault.m(1758283975, byteArrayOf(95,-88,-1,-42,-36,-20,-50,-76,-24,-68,-44,-14,-55,121,45,84,-25,83,76,61,95,74,18,114,4,118)), true)
                .apply()
        }
        if (!prefs.getBoolean(StrVault.k(15793056, 1934837632, byteArrayOf(-34,58,126,65,56,23,12,69,-8,-84,67,-82,-61,40,-114,67,57,-113,-55,77,74)), false)) {
            blurryGfxLevel = 4
            savePersistedStr(StrVault.x(36554, byteArrayOf(-95,22,-94,71,-54,-82,-83,18), byteArrayOf(-102,51,7,-102,-111,9,85,-24)), StrVault.m(1703139823, byteArrayOf(-26)))
            blurryGfxRenderScale = when (blurryGfxRenderScale) {
                in 40..45 -> 40
                in 46..55 -> 50
                in 56..65 -> 60
                in 66..95 -> 70
                else -> 100
            }
            savePersistedStr(StrVault.k(2024331729, 51533308, byteArrayOf(50,39,-88,-33,102,-22,4,87,98,57,61,-67,89,121,56,83)), blurryGfxRenderScale.toString())
            prefs.edit().putBoolean(StrVault.x(12394, byteArrayOf(-110,9,-104,121,-37,-100,-6,64,84,-63), byteArrayOf(-25,53,39,-80,-4,-7,-58,62,116,-51,83)), true).apply()
        }
        if (!prefs.getBoolean("tp_teleport_v331_migrated", false)) {
            for (pid in injectProfileIds) {
                saveTuningObjectForProfile(pid, defaultTuningForProfile(pid))
            }
            savePersistedInt(StrVault.k(508417869, 1841173875, byteArrayOf(-16,-114,-20,58,-13,-21,-22,93,15,-109,-87,-30,96,12,-114,41,-69,41,56,-16,82,-51,-114)), 100)
            themeIndex = 0; uiStyleMode = UiStyleMode.IOS; LiquidGlassCatalog.uiStyleMode = UiStyleMode.IOS; savePersistedStr(StrVault.m(941537769, byteArrayOf(-119,57,-12,5,61,-50,-41,-64,40)), "0"); prefs.edit().putBoolean("tp_teleport_v331_migrated", true).apply()
        }
        if (!prefs.getBoolean("v366_godmode_sens_v1", false)) {
            val customId = StrVault.k(2069737809, 2041434989, byteArrayOf(124,-63,61,99,29,39,-28,-72,-11,-69,-94))
            for (pid in injectProfileIds) {
                if (pid != customId) saveTuningObjectForProfile(pid, defaultTuningForProfile(pid))
            }
            prefs.edit()
                .putBoolean("v366_godmode_sens_v1", true)
                .putBoolean(StrVault.d(30319, byteArrayOf(34,-63,112,-93,-38,33,22,-117,77,-41,-46,-50,113,49,-13,34,-49,-113)), true)
                .apply()
        }
        if (!prefs.getBoolean("tp_liquid_grey_v330", false)) {
            themeIndex = 0
            uiStyleMode = UiStyleMode.IOS
            savePersistedStr(StrVault.x(35203, byteArrayOf(-44,49,14,42), byteArrayOf(18,-5,33,-116,-65)), "0")
            savePersistedStr(StrVault.k(942386282, 359467895, byteArrayOf(54,-115,-23,79,-79,-92,87,104,-70,84,-52,60,-90,-120,58,-94,-119,17)), StrVault.m(858922829, byteArrayOf(110,-97,98)))
            prefs.edit().putBoolean("tp_liquid_grey_v330", true).apply()
        }
        LiquidGlassCatalog.winterThemeEnabled = winterThemeEnabled
        LiquidGlassCatalog.uiStyleMode = uiStyleMode
        if (!prefs.getBoolean("v359_stock_sens_1x", false)) {
            val ed = prefs.edit().putBoolean("v359_stock_sens_1x", true)
            for (pid in listOf("adaptive_auto", "hyper_direct", "rog_phone", "custom_user")) {
                val p = "prof_v129_${pid}_"
                ed.putInt(p + "gain", 100)
                ed.putInt(p + "gainx", 100)
                ed.putInt(p + "gainy", 100)
                ed.putInt(p + "touchfilter", 0)
            }
            ed.apply()
        }
        if (!prefs.getBoolean("v367_profiles_demon_v2", false)) {
            // New generation of sens profiles: one DEMON profile (daemon-only),
            // one raw sharp profile without daemon/acceleration, and smooth profiles.
            for (pid in injectProfileIds) {
                saveTuningObjectForProfile(pid, defaultTuningForProfile(pid))
            }
            val demonActiveNow = hasUserSelectedPreset && isDemonPresetId(currentPresetId)
            chunkDaemonEnabled = demonActiveNow && isMainTeleportOn
            chunkPowerPct = 50
            sliderValues["tp_chunk_power"] = 50
            com.teleport.so2.p0.TeleportEngine.setChunkPowerPct(50)
            prefs.edit()
                .putBoolean("v367_profiles_demon_v2", true)
                .putBoolean("prof_v303_sharp_v1", true)
                .putBoolean("v352_chunk_def50", true)
                .putInt("tp_chunk_power_pref", 50)
                .putInt("adaptive_sharpness_v198", 100)
                .putBoolean("tp_chunk_daemon_pref", chunkDaemonEnabled)
                .putBoolean("tp_chunk_daemon_ui", false)
                .apply()
        }
        if (!prefs.getBoolean("v368_demon_chunks_video", false)) {
            // Video-1 calibration ("сенса кусками"): default Demon power 50% gives
            // ~11% screen-span teleport chunks (measured from the reference clip),
            // and built-in profiles are reset to the refreshed raw shell defaults.
            val customId = StrVault.k(2069737809, 2041434989, byteArrayOf(124,-63,61,99,29,39,-28,-72,-11,-69,-94))
            for (pid in injectProfileIds) {
                if (pid != customId) saveTuningObjectForProfile(pid, defaultTuningForProfile(pid))
            }
            chunkPowerPct = 50
            sliderValues["tp_chunk_power"] = 50
            com.teleport.so2.p0.TeleportEngine.setChunkPowerPct(50)
            prefs.edit()
                .putBoolean("v368_demon_chunks_video", true)
                .putBoolean("v352_chunk_def50", true)
                .putInt("tp_chunk_power_pref", 50)
                .apply()
        }
        if (!prefs.getBoolean("v372_ultra_sens_audit", false)) {
            val customId = StrVault.k(2069737809, 2041434989, byteArrayOf(124,-63,61,99,29,39,-28,-72,-11,-69,-94))
            for (pid in injectProfileIds) {
                if (pid != customId) saveTuningObjectForProfile(pid, defaultTuningForProfile(pid))
            }
            chunkPowerPct = 65
            sliderValues["tp_chunk_power"] = 65
            com.teleport.so2.p0.TeleportEngine.setChunkPowerPct(65)
            prefs.edit()
                .putBoolean("v372_ultra_sens_audit", true)
                .putInt("tp_chunk_power_pref", 65)
                .apply()
        }
        if (!prefs.getBoolean("v375_zero_daemon_max", false)) {
            chunkDaemonEnabled = false
            prefs.edit()
                .putBoolean("v375_zero_daemon_max", true)
                .putBoolean("tp_chunk_daemon_pref", false)
                .putBoolean("tp_chunk_daemon_ui", false)
                .apply()
        }
        if (!prefs.getBoolean("v381_zero_accel_teleport", false)) {
            val customId = StrVault.k(2069737809, 2041434989, byteArrayOf(124,-63,61,99,29,39,-28,-72,-11,-69,-94))
            for (pid in injectProfileIds) {
                if (pid != customId) saveTuningObjectForProfile(pid, defaultTuningForProfile(pid))
            }
            prefs.edit().putBoolean("v381_zero_accel_teleport", true).apply()
        }
        if (!prefs.getBoolean("v404_perebros_gyro_v1", false)) {
            for (pid in listOf("hyper_direct", "derganniy", "spray_ctrl", "ios_smooth", "raw_ios", "custom_user")) {
                saveTuningObjectForProfile(pid, defaultTuningForProfile(pid))
            }
            if (currentPresetId !in setOf("hyper_direct", "derganniy", "spray_ctrl", "ios_smooth", "raw_ios", "custom_user") && !currentPresetId.startsWith("imp_")) {
                currentPresetId = "hyper_direct"
                savePersistedStr("active_preset", "hyper_direct")
            }
            prefs.edit().putBoolean("v404_perebros_gyro_v1", true).apply()
        }
        syncEditorSlidersFromProfile(currentPresetId)
        buildFullInterface()
        ShizukuManager.setUiStateListener { binderAlive, granted, explicitDeny ->
            if (destroyed) return@setUiStateListener
            val wasReady = cachedShizukuReady
            val readyNow = refreshShizukuIndicator()
            if (onboardingAwaitingSystem && onboardingActiveStep == PERM_STEP_SHIZUKU) {
                if (readyNow || granted || explicitDeny || !binderAlive) {
                    advancePermissionOnboarding(PERM_STEP_SHIZUKU)
                    return@setUiStateListener
                }
            }
            if (readyNow || granted) {
                shizukuModal?.visibility = View.GONE
                if (!wasReady) {
                    showToast("Shizuku подключён, доступ выдан")
                }
            } else if (explicitDeny) {
                ensureShizukuModal().visibility = View.VISIBLE
                showToast("Доступ Shizuku отклонён")
            } else if (!binderAlive && !isAuthScreenShown) {
                cachedShizukuReady = false
            }
        }
        if (!prefs.getBoolean("tp_hard_key_activated_v332", false)) {
            isMainTeleportOn = false
            showAuthScreen("")
        } else {
            checkInitialAuth()
        }
        registerGyroSensorIfNeeded()
        if (gyroEnabled) applyGyroToBridge(true, showMsg = false)
        mainHandler.postDelayed(statusRefreshRunnable, 1500L)
        mainHandler.postDelayed(licensePollRunnable, 15000L)
    }

    fun getRootView(): View = rootLayout

    private fun initDefaultSliderValues() {
        val _detectedHz = bridge.getDeviceMaxRefreshRate().coerceIn(60, 240)
        if (_detectedHz < 0) return
        val defaults = mapOf(
            StrVault.x(41798, byteArrayOf(124,-66,112,110), byteArrayOf(50,53,-26,88)) to 1000, StrVault.m(243068940, byteArrayOf(106,42,-115,-14,54)) to 1000, StrVault.k(830982931, 1661909877, byteArrayOf(-49,-44,-72,-117,-115)) to 1000,
            StrVault.x(63930, byteArrayOf(47,85,16), byteArrayOf(110,-50,-48,71)) to 10, StrVault.m(1683918881, byteArrayOf(-56,110,-54,100,-111,-80,-108,101)) to 0, StrVault.k(2091787207, 603565804, byteArrayOf(-94,-10,-87,33,-44,-14,-5)) to 100,
            StrVault.x(42786, byteArrayOf(76,-90,72,66), byteArrayOf(-128,-36,-18,109)) to 0, StrVault.m(320057989, byteArrayOf(65,-37,68,-56,52,-76,-89,-3,-62,57,101,69,106,-76)) to 60, StrVault.k(1848650597, 1581768051, byteArrayOf(42,92,124,-31,-78,63,117,-79,-30,-55,17,-114,-55,1)) to 50,
            StrVault.x(5732, byteArrayOf(-73,109,24,-86), byteArrayOf(24,-66,-50,-55,85)) to 1000, StrVault.m(1652017990, byteArrayOf(123,53,-113,-87,-117,-90,-102,101,39,3,110,105,-14,-20,-44)) to 20, StrVault.k(1911165290, 1078518223, byteArrayOf(10,41,-8,17,37,-96,88,-66,-76,-11,-46,24)) to 100,
            StrVault.x(21761, byteArrayOf(-112,-4,93,-124,15,51), byteArrayOf(-97,65,108,47,112,39)) to 1000, StrVault.m(1025965902, byteArrayOf(68,38,-104,-118,-35,-104,-38,69,-96,42,94,-108,15)) to 0, StrVault.k(1470516310, 798235471, byteArrayOf(36,-49,-17,42,-122,-92,-112,23)) to 1000,
            StrVault.x(55252, byteArrayOf(15,57,42,-19,-69,25), byteArrayOf(-28,-41,-37,16,14,-26,-34)) to 100, StrVault.m(1861609138, byteArrayOf(-2,124,-9,-90,-105,-77,-23,-89,98,7,114)) to 0, StrVault.k(47286380, 1714888292, byteArrayOf(-49,-96,3,68,100,-8,-15,77,-54)) to 100,
            StrVault.x(22361, byteArrayOf(-67,114,-94,-113,105), byteArrayOf(49,-50,-118,-65,112,9)) to 50,
            StrVault.m(969518029, byteArrayOf(65,32,-90,-44,-32,-126,26,46,76)) to 8, StrVault.k(600328127, 714846240, byteArrayOf(118,-110,-31,105,-116,-98,116,-60,22,101,101)) to 3, StrVault.x(12199, byteArrayOf(-2,-3,-48,-50), byteArrayOf(42,99,-45,-49,64)) to 3,
            StrVault.m(2081745720, byteArrayOf(-125,101,71,114,-22,107,-83,-65,-104)) to 3, StrVault.k(1844557490, 1466021180, byteArrayOf(58,-95,-107,-25,7,15,-124,-46)) to 100,
            StrVault.x(24889, byteArrayOf(-106,-3,-36,100,-60,21), byteArrayOf(-13,-55,47,-120,93,-102)) to 180, StrVault.m(1759431302, byteArrayOf(54,20,-21,96,104,122,125,63,-38,40)) to 400, StrVault.k(2116335708, 55151660, byteArrayOf(-80,42,-57,118,109,123,112,-49,1,-7,102,92,16,64)) to 0,
            StrVault.x(39212, byteArrayOf(84,-34,96,-90,57,-101,-50,39), byteArrayOf(-59,48,98,107,71,94,5,62)) to 2,
            StrVault.m(1820214405, byteArrayOf(-77,-116,-33,-88,117,24,-126,31,83,-53)) to 100,
            StrVault.k(1665063732, 1183264664, byteArrayOf(-127,-63,48,-40,70,-22,-14,104,44,26,80)) to 10,
            StrVault.x(40131, byteArrayOf(21,82,-110,-2,-106,-48), byteArrayOf(70,91,-19,63,-107,87,-83)) to 3,
            StrVault.m(1653406634, byteArrayOf(62,-56,32,-114,-45,-108,-22,-6)) to 0,
            StrVault.k(1386305939, 1554615901, byteArrayOf(120,-68,-2,-7,68,-45,18,77,-58,-84,124,124,-97,12,18,54,-75,21)) to 48,
            StrVault.x(28116, byteArrayOf(82,-37,-31,87,77), byteArrayOf(107,7,-44,-31,-73)) to 11,
            StrVault.m(527648982, byteArrayOf(-116,102,74,-3,17,12,-79,107,92,54,36,-64,52,-43,-110,-114)) to 46
        )
        defaults.forEach { (k, def) ->
            sliderValues[k] = readPersistedInt(k, def)
        }
        syncEditorSlidersFromProfile(currentPresetId)
    }

    private fun readPersistedStr(key: String, fallback: String): String {
        if (prefs.contains(key)) { try { prefs.getString(key, null)?.takeIf { it.isNotBlank() }?.let { return it } } catch (_: Throwable) {} }
        val v = try { bridge.loadUiStateNative(key, "") } catch (_: Throwable) { "" }
        if (v.isNotBlank()) return v
        return try {
            prefs.getString(key, fallback) ?: fallback
        } catch (_: ClassCastException) {
            when (val raw = prefs.all[key]) {
                is Boolean -> if (raw) StrVault.k(821400082, 698814488, byteArrayOf(40)) else StrVault.m(2005163701, byteArrayOf(-77))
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
        runBg { try { bridge.saveUiStateNative(key, value) } catch (_: Throwable) {} }
    }

    private fun readPersistedBool(key: String, fallback: Boolean): Boolean {
        if (prefs.contains(key)) { try { return prefs.getBoolean(key, fallback) } catch (_: Throwable) {} }
        val nv = try { bridge.loadUiStateNative((StrVault.m(240375966, byteArrayOf(119,93)) + ((key).toString())), "") } catch (_: Throwable) { "" }
        if (nv == StrVault.m(1640468771, byteArrayOf(67))) return true
        if (nv == StrVault.k(1765784638, 115504745, byteArrayOf(-50))) return false
        return try {
            prefs.getBoolean(key, fallback)
        } catch (_: ClassCastException) {
            when (val raw = prefs.all[key]) {
                is Boolean -> raw
                is String -> raw == StrVault.m(750434648, byteArrayOf(-76)) || raw.equals(StrVault.m(386618723, byteArrayOf(53,-37,10,-17)), ignoreCase = true)
                is Number -> raw.toInt() != 0
                else -> fallback
            }
        } catch (_: Throwable) {
            fallback
        }
    }

    private fun savePersistedBool(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
        try { bridge.saveUiStateNative((StrVault.m(1459081317, byteArrayOf(-51,-33)) + ((key).toString())), if (value) StrVault.k(106542339, 1826278022, byteArrayOf(25)) else StrVault.m(337769470, byteArrayOf(69))) } catch (_: Throwable) {}
    }

    private fun readPersistedInt(key: String, fallback: Int): Int {
        if (prefs.contains(key)) { try { return prefs.getInt(key, fallback) } catch (_: Throwable) {} }
        val nv = try { bridge.loadUiStateNative((StrVault.d(18086, byteArrayOf(58,46)) + ((key).toString())), "") } catch (_: Throwable) { "" }
        nv.toIntOrNull()?.let { return it }
        return try {
            prefs.getInt(key, fallback)
        } catch (_: ClassCastException) {
            val parsed = when (val raw = prefs.all[key]) {
                is Number -> raw.toInt()
                is String -> raw.trim().toIntOrNull() ?: fallback
                else -> fallback
            }
            try { prefs.edit().putInt(key, parsed).apply() } catch (_: Throwable) {}
            parsed
        } catch (_: Throwable) {
            fallback
        }
    }

    private fun savePersistedInt(key: String, value: Int) {
        prefs.edit().putInt(key, value).apply()
        try { bridge.saveUiStateNative((StrVault.x(41145, byteArrayOf(-92,50)) + ((key).toString())), value.toString()) } catch (_: Throwable) {}
    }

    private fun readPersistedFloat(key: String, fallback: Float): Float {
        if (prefs.contains(key)) { try { return prefs.getFloat(key, fallback) } catch (_: Throwable) {} }
        val nv = try { bridge.loadUiStateNative((StrVault.k(437371781, 993648530, byteArrayOf(-50,-96)) + ((key).toString())), "") } catch (_: Throwable) { "" }
        nv.toFloatOrNull()?.let { return it }
        return try {
            prefs.getFloat(key, fallback)
        } catch (_: ClassCastException) {
            val parsed = when (val raw = prefs.all[key]) {
                is Number -> raw.toFloat()
                is String -> raw.trim().toFloatOrNull() ?: fallback
                else -> fallback
            }
            try { prefs.edit().putFloat(key, parsed).apply() } catch (_: Throwable) {}
            parsed
        } catch (_: Throwable) {
            fallback
        }
    }

    private fun savePersistedFloat(key: String, value: Float) {
        prefs.edit().putFloat(key, value).apply()
        try { bridge.saveUiStateNative((StrVault.k(1129417135, 1310338928, byteArrayOf(81,42)) + ((key).toString())), value.toString()) } catch (_: Throwable) {}
    }

    private fun readInitialThemeIdx(): Int {
        val raw = readPersistedStr(StrVault.m(941537769, byteArrayOf(-119,57,-12,5,61,-50,-41,-64,40)), StrVault.k(2057980280, 143362483, byteArrayOf(-52)))
        return (raw.toIntOrNull() ?: 0).coerceIn(0, LiquidGlassCatalog.THEMES.lastIndex)
    }

    private fun readInitialFpsLockEnabled(): Boolean {
        return false
    }


    private fun getDeviceFpsTiers(): List<Int> {
        val csv = try { bridge.getAvailableFpsTiersCsv() } catch (_: Throwable) { "" }
        val parsed = csv.split(StrVault.m(848201123, byteArrayOf(-65))).mapNotNull { it.trim().toIntOrNull() }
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
        val raw = readPersistedStr(StrVault.k(244655471, 1193464432, byteArrayOf(100,-119,109,-51,27,94,118,-21,-33,-95,-99,47,-10,-47,45)), "").toIntOrNull()
        if (raw != null && raw in tiers) return raw
        val engVal = try {
            activity.getSharedPreferences(StrVault.x(54351, byteArrayOf(119,46,47,-91,-20,51,-127), byteArrayOf(-60,-85,-92,-35,5,-10,-72)), Context.MODE_PRIVATE)
                .getInt(StrVault.m(829710286, byteArrayOf(-23,107,115,65,-82,127,-11,-47,-101,-77,97,-41,82,69)), tiers.last())
        } catch (_: Throwable) { tiers.last() }
        return snapToDeviceFpsTier(if (engVal >= 60) engVal else tiers.last())
    }


    private fun readInitialOptionIdx(key: String, ids: List<String>): Int {
        val raw = readPersistedStr(key, ids.first())
        val idx = ids.indexOf(raw)
        return if (idx >= 0) idx else 0
    }

    private fun readInitialTabIdx(): Int = 0


    private fun theme(): LiquidTheme = LiquidGlassCatalog.THEMES[themeIndex.coerceIn(0, LiquidGlassCatalog.THEMES.lastIndex)]

    private fun activeFont(): Typeface {
        val id = LiquidGlassCatalog.FONTS[fontIndex.coerceIn(0, LiquidGlassCatalog.FONTS.lastIndex)].id
        return loadedFonts[id] ?: Typeface.SANS_SERIF
    }

    private fun monoFont(): Typeface = loadedFonts[StrVault.x(5425, byteArrayOf(78,-57), byteArrayOf(50,93))] ?: Typeface.MONOSPACE

    
    
    private var sensTopTrustPillRef: TextView? = null
    private var sensBottomTrustPillRef: TextView? = null

    private fun syncAllSensTrustPills(modeOrId: String, daemonOn: Boolean) {
        sensTopTrustPillRef?.let { updateTrustPill(it, modeOrId, daemonOn) }
        sensBottomTrustPillRef?.let { updateTrustPill(it, modeOrId, daemonOn) }
    }

    private fun activateDaemonImbaMode(on: Boolean) {
        val curMode = if (on) com.teleport.so2.p0.SensShProfiles.MODE_YELLOW_DEBUG else (prefs.getString("sens_sh_mode", com.teleport.so2.p0.SensShProfiles.MODE_GREEN_SHARP) ?: com.teleport.so2.p0.SensShProfiles.MODE_GREEN_SHARP)
        prefs.edit().putBoolean("tgDaemonMode", on).apply()
        syncAllSensTrustPills(curMode, on)
        runBg {
            try {
                if (on) {
                    val shCmd = com.teleport.so2.p0.SensShProfiles.buildCommand(activity, com.teleport.so2.p0.SensShProfiles.MODE_YELLOW_DEBUG, 45, 64)
                    TeleportEngine.execShizukuCommand(shCmd)
                    
                    com.teleport.so2.p0.TouchRelayController.isUserRelayEnabled()
                    
                } else {
                    com.teleport.so2.p0.TouchRelayController.markExplicitStopRequested()
                }
            } catch (_: Throwable) {}
        }
    }

    private fun runWardenFullClean() {
        if (!ensureShizukuOrRequest("очистки триггеров Warden")) return
        prefs.edit()
            .putBoolean("tgDaemonMode", false)
            .putString("sens_sh_mode", com.teleport.so2.p0.SensShProfiles.MODE_GREEN_STOCK)
            .apply()
        activity.getSharedPreferences("tp_ui", android.content.Context.MODE_PRIVATE).edit()
            .putString("sens_sh_mode", com.teleport.so2.p0.SensShProfiles.MODE_GREEN_STOCK)
            .apply()
        syncAllSensTrustPills("clean", false)
        runBg {
            try {
                com.teleport.so2.p0.TouchRelayController.markExplicitStopRequested()
                val cleanCmd = com.teleport.so2.p0.SensShProfiles.buildWardenCleanCommand()
                TeleportEngine.execShizukuCommand(cleanCmd)
                val risks = com.teleport.so2.p0.TrustGuardLib.auditRisks(activity)
                activity.runOnUiThread {
                    if (risks.isEmpty()) {
                        showToast("Чисто! Все триггеры Warden очищены · Траст Зелёный")
                    } else {
                        showToast("Триггеры очищены. Осталось: " + risks.first())
                    }
                }
            } catch (_: Throwable) {
                activity.runOnUiThread { showToast("Очистка триггеров Warden выполнена") }
            }
        }
    }

    private fun makeTrustPill(configId: String, daemonOn: Boolean): TextView {
        val b = com.teleport.so2.p0.TrustGuardLib.badgeForConfig(configId, daemonOn)
        return TextView(activity).apply {
            text = b.label
            setTextColor(b.textColor)
            textSize = 9.5f
            maxLines = 1
            gravity = Gravity.CENTER
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            setPadding(dp(7), dp(2), dp(7), dp(2))
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dpf(10f)
                setColor(b.bgColor)
            }
        }
    }

    private fun updateTrustPill(tv: TextView, configId: String, daemonOn: Boolean) {
        val b = com.teleport.so2.p0.TrustGuardLib.badgeForConfig(configId, daemonOn)
        tv.text = b.label
        tv.setTextColor(b.textColor)
        tv.background = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = dpf(10f)
            setColor(b.bgColor)
        }
    }

    private fun dp(v: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), activity.resources.displayMetrics
    ).toInt()

    private fun dpf(v: Float): Float = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, v, activity.resources.displayMetrics
    )

    private fun loadAssetFont(path: String, fallback: Typeface): Typeface {
        return try {
            // iOS-like weighted family: Inter Regular + Bold so Typeface.BOLD picks a real weight.
            if (android.os.Build.VERSION.SDK_INT >= 29 && (path == "fonts/so2_sans.ttf" || path == "fonts/so2_display.ttf")) {
                try {
                    val boldPath = path.replace(".ttf", "_bold.ttf")
                    val fb = android.graphics.fonts.FontFamily.Builder(
                        android.graphics.fonts.Font.Builder(activity.assets, path).setWeight(400).build()
                    )
                    fb.addFont(android.graphics.fonts.Font.Builder(activity.assets, boldPath).setWeight(700).build())
                    val fam = fb.build()
                    return Typeface.CustomFallbackBuilder(fam).build()
                } catch (_: Throwable) {}
            }
            Typeface.createFromAsset(activity.assets, path)
        } catch (_: Throwable) {
            fallback
        }
    }

    private fun glass(kind: GlassKind, radiusDp: Int, strokeDp: Float = 1f): LiquidGlassDrawable {
        return LiquidGlassDrawable(theme(), kind, dpf(radiusDp.toFloat()), dpf(strokeDp).coerceAtLeast(1.5f))
    }

    private fun applyGlass(view: View, kind: GlassKind, radiusDp: Int, strokeDp: Float = 1f, extraTopGreenery: Boolean = false) {
        val curTheme = theme()
        val effRadiusDp = if (uiStyleMode == UiStyleMode.MATERIAL3) M3DesignSystem.mapRadiusDp(kind, radiusDp) else radiusDp
        val rPx = dpf(effRadiusDp.toFloat())
        val sPx = if (uiStyleMode == UiStyleMode.MATERIAL3) {
            dpf(0.35f).coerceIn(0.65f, 1.0f)
        } else {
            dpf(strokeDp).coerceAtLeast(1.5f)
        }
        val existing = view.background as? LiquidGlassDrawable
        val d = if (existing == null || !existing.matches(curTheme, kind, rPx, sPx, extraTopGreenery)) {
            LiquidGlassDrawable(curTheme, kind, rPx, sPx, extraTopGreenery).also { view.background = it }
        } else {
            existing
        }
        d.attachHostView(view)
        LiquidGlassCatalog.clipRounded(view, rPx)
        if (android.os.Build.VERSION.SDK_INT >= 23) {
            if (uiStyleMode == UiStyleMode.IOS && (kind == GlassKind.ACTIVE || kind == GlassKind.DANGER)) {
                val strong = (kind == GlassKind.ACTIVE)
                val rimAccent = if (kind == GlassKind.DANGER) Color.parseColor("#FFD5D0") else curTheme.accentBright
                val curFg = view.foreground as? LiquidGlassRimDrawable
                if (curFg == null || !curFg.matches(rPx, rimAccent, strong)) {
                    view.foreground = LiquidGlassRimDrawable(rPx, rimAccent, strong)
                }
            } else if (view.foreground is LiquidGlassRimDrawable) {
                view.foreground = null
            }
        }
    }

    private fun attachSpringPress(view: View, scaleDown: Float = 0.96f) {
        val sx = SpringAnimation(view, DynamicAnimation.SCALE_X, 1f).apply {
            spring.stiffness = IosSpringPhysics.stiffnessForResponse(0.24f)
            spring.dampingRatio = 0.68f
        }
        val sy = SpringAnimation(view, DynamicAnimation.SCALE_Y, 1f).apply {
            spring.stiffness = IosSpringPhysics.stiffnessForResponse(0.24f)
            spring.dampingRatio = 0.68f
        }
        var pressedInside = false
        view.setOnTouchListener { v, ev ->
            val reduced = IosSpringPhysics.isReducedMotion(activity)
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    pressedInside = true
                    if (reduced) {
                        v.animate().cancel()
                        v.alpha = 0.80f
                    } else {
                        sx.animateToFinalPosition(scaleDown)
                        sy.animateToFinalPosition(scaleDown)
                    }
                }
                MotionEvent.ACTION_MOVE -> {
                    val inside = ev.x >= -dpf(12f) && ev.x <= v.width + dpf(12f) &&
                            ev.y >= -dpf(12f) && ev.y <= v.height + dpf(12f)
                    if (inside != pressedInside) {
                        pressedInside = inside
                        if (reduced) {
                            v.alpha = if (inside) 0.80f else 1f
                        } else {
                            sx.animateToFinalPosition(if (inside) scaleDown else 1f)
                            sy.animateToFinalPosition(if (inside) scaleDown else 1f)
                        }
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    pressedInside = false
                    if (reduced) {
                        v.animate().alpha(1f).setDuration(120L).start()
                    } else {
                        sx.animateToFinalPosition(1f)
                        sy.animateToFinalPosition(1f)
                    }
                }
            }
            false
        }
    }

    // =========================================================================
    // FULL 1:1 INTERFACE CONSTRUCTION
    // =========================================================================
    private fun buildFullInterface() {
        finishActiveFloatingCardDrag(commitSave = false)
        savedMainScrollY = mainScrollView?.scrollY ?: savedMainScrollY
        syncedSwitchRenderers.clear()
        sliderBindings.clear()
        cancelAllImmuneTweens()
        activeAccordionAnimators.values.forEach { it.cancel() }
        activeAccordionAnimators.clear()
        animatedBgView?.release()
        hdBgView?.release()
        shaderFxView?.release()
        snowBgView?.release()
        LiveCardBackdropBlurEngine.clearHosts()
        gyroRadarView?.release()
        viewportWidthPx = 0
        navSyncSpring?.cancel()

        val wasAuthVisible = isAuthScreenShown
        val prevErr = authErrorText?.text?.toString().orEmpty()

        rootLayout.removeAllViews()
        val curTheme = theme()

        // Background Layer 1: #animatedBgLayer
        val animBg = AnimatedBgView(activity, curTheme).apply { setWallpaperIndex(iosWallpaperIdx) }
        animatedBgView = animBg
        rootLayout.addView(animBg, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))

        // Background Layer 2: v283 Non-winter pattern overlay (Титан / Сетка / Гексы / Карбон; colored strictly in Material 3!)
        val hdBg = HdBgView(activity, curTheme)
        hdBgView = hdBg
        rootLayout.addView(hdBg, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        if (!winterThemeEnabled) {
            val defOpt = LiquidGlassCatalog.DEFAULT_BGS[defaultBgIndex.coerceIn(0, LiquidGlassCatalog.DEFAULT_BGS.lastIndex)]
            hdBg.setBgAsset(defOpt.assetFile)
        } else {
            hdBg.setBgAsset("")
            hdBg.visibility = View.GONE
        }
        // iOS 26: clean liquid-gradient wallpaper only (no cyber grid / chrome ribbons).
        if (uiStyleMode == UiStyleMode.IOS) hdBg.visibility = View.GONE

        // Background Layer 3: #shaderFxLayer (v283: always locked to Chrome shader!)
        shaderIndex = 0
        val shFx = ShaderFxView(activity, curTheme)
        shFx.setShaderMode(LiquidGlassCatalog.SHADERS[0].id)
        shaderFxView = shFx
        rootLayout.addView(shFx, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        if (uiStyleMode == UiStyleMode.IOS) shFx.visibility = View.GONE

        // Background Layer 4 (v309): winter snow/pretzels layer removed. Only the
        // transparent cyber HUD backdrop (glows, blueprint grid, scanlines) is drawn.
        snowBgView = null
        // Clean iOS Liquid Glass backdrop without diagonal streak/grid

        // Foreground Responsive Container (.app-container max-width 500dp / 760dp tablet)
        contentLayer.removeAllViews()
        val screenW = activity.resources.displayMetrics.widthPixels
        val isWide = activity.resources.configuration.smallestScreenWidthDp >= 600
        val containerW = screenW.coerceAtMost(dp(if (isWide) 760 else 500))

        val centeredShell = FrameLayout(activity).apply {
            clipChildren = false
            clipToPadding = false
        }

        val outerScroll = SpringOverscrollScrollView(activity).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            clipToPadding = false
            onOverscrollChanged = {
                requestNavBlurThrottled()
                Unit
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                setOnScrollChangeListener { _, _, _, _, _ ->
                    GleamSyncEngine.notifyUserScrolling()
                    requestNavBlurThrottled()
                    Unit
                }
            }
        }
        mainScrollView = outerScroll

        val scrollCol = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86)
            val topPad = if (insetTopPx > 0) insetTopPx + dp(12) else dp(18)
            setPadding(dp(16), topPad, dp(16), dp(120) + insetBottomPx)
        }
        mainScrollColumn = scrollCol

        // Exact .top-brand-header (inside scroll flow — never blocks scrolling content!)
        scrollCol.addView(buildTopBrandHeader(), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(8) })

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
        movableCardWrappers.clear()
        blurryAppDropdownOpen = false
        blurryAppDropdownOuterRow = null
        blurryAppDropdownCard = null
        blurryAppListCol = null
        loadSavedUiLayoutAndProfileOrder()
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
        applySavedUiLayoutToTabs()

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

        // Exact Floating Bottom Nav Bar with 60-120 FPS GPU live frosted blur + expanding liquid droplet lens!
        val nav = buildFloatingBottomNavBar()
        LiveCardBackdropBlurEngine.bindSources(animBg, hdBg, shFx, null)
        (nav as? FrostedNavBarLayout)?.bindBlurSources(animBg, hdBg, shFx, null, outerScroll)
        bottomNavBar = nav
        centeredShell.addView(nav, FrameLayout.LayoutParams(
            (containerW - dp(40)).coerceAtMost(dp(380)),
            dp(64),
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        ).apply { bottomMargin = dp(12) + insetBottomPx })

        contentLayer.addView(centeredShell, FrameLayout.LayoutParams(
            containerW, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER_HORIZONTAL
        ))
        rootLayout.addView(contentLayer, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))

        val dragOverlay = FrameLayout(activity).apply {
            clipChildren = false
            clipToPadding = false
            elevation = dpf(24f)
        }
        dragOverlayLayer = dragOverlay
        rootLayout.addView(dragOverlay, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))


        // Lazy-mounted modals: reset references on theme/font rebuild and inflate on first open (zero startup lag!)
        avatarPickerModal = null
        screenCalibOverlay = null
        touchTestOverlay = null
        touchTestCoords = null
        touchTestCanvas = null
        adaptiveOverlay = null
        adaptiveResetUiAction = null
        customColorModal = null
        chatOverlay = null
        chatOverlayInner = null
        chatStatusTv = null
        chatStatusDot = null
        chatMessagesCol = null
        chatScrollView = null
        chatInputEt = null
        chatRoomGlobalBtn = null
        chatRoomTeamBtn = null
        chatRoomDmBtn = null
        chatAdminModal = null
        nickEditModal = null
        diagLogModal = null
        diagLogPreviewTv = null
        diagLogStatusTv = null
        diagLogSavedPathTv = null
        diagLogToggleRender = null
        diagLogTabAllBtn = null
        diagLogTabCrashBtn = null
        configExportModal = null
        configExportCodeTv = null
        configExportPillsRow = null
        configImportModal = null
        configImportCodeEt = null
        configImportNameEt = null
        uiEditSaveModal = null
        uiEditBannerView = null
        uiEditEdgeHintView = null
        configHoldPromptModal = null
        configHoldDeleteBtn = null
        nickEditInput = null
        shizukuModal = null

        val auth = buildAuthOverlay()
        val hardAct = prefs.getBoolean("tp_hard_key_activated_v332", false)
        val sessionVerifiedNow = hardAct && try { bridge.isSessionHardVerified() && NativeGuard.isSessionActive() && O0Il.m16() && ((O0Il.m23() and 0x1FF) == 0x1FF) } catch (_: Throwable) { false }
        if (wasAuthVisible || !sessionVerifiedNow) {
            isAuthScreenShown = true
            contentLayer.visibility = View.INVISIBLE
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

        // v276 Compact UI Edit Mode floating banner (visible only while editing layout)
        val editBanner = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(8), dp(10), dp(8))
            applyGlass(this, GlassKind.ACTIVE, 999, 1.1f)
            visibility = if (uiEditMode) View.VISIBLE else View.GONE
            elevation = dpf(20f)
        }
        editBanner.addView(TextView(activity).apply {
            text = "Правка · перетаскивайте карточки · край экрана 0.5с"
            setTextColor(Color.WHITE)
            textSize = 11.5f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.MARQUEE
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) })
        val editDonePill = TextView(activity).apply {
            text = "Готово"
            setTextColor(Color.WHITE)
            textSize = 11f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            setPadding(dp(10), dp(5), dp(10), dp(5))
            applyGlass(this, GlassKind.BTN_DARK, 999, 1f)
            setOnClickListener {
                cancelUiEditIdlePrompt()
                openUiEditSaveModal()
            }
        }
        attachSpringPress(editDonePill, 0.94f)
        editBanner.addView(editDonePill)
        uiEditBannerView = editBanner
        rootLayout.addView(editBanner, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.CENTER_HORIZONTAL
        ).apply {
            leftMargin = dp(14)
            rightMargin = dp(14)
            topMargin = (if (insetTopPx > 0) insetTopPx else dp(32)) + dp(6)
        })

        // v277 Edge transfer indicator pill (appears on left/right edge during 0.5s dwell before switching tab)
        val edgeHint = TextView(activity).apply {
            setTextColor(Color.WHITE)
            textSize = 12f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(10), dp(14), dp(10))
            applyGlass(this, GlassKind.ACTIVE, 999, 1.2f)
            visibility = View.GONE
            elevation = dpf(28f)
        }
        uiEditEdgeHintView = edgeHint
        rootLayout.addView(edgeHint, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER_VERTICAL or Gravity.END
        ).apply { leftMargin = dp(10); rightMargin = dp(10) })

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
            ellipsize = TextUtils.TruncateAt.MARQUEE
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
        if (!hasPlayedInitialEntrance) {
            hasPlayedInitialEntrance = true
            tabPages.getOrNull(currentTab)?.let { page ->
                page.post { if (!destroyed) animateStaggeredEntrance(page) }
            }
        }
    }

    // =========================================================================
    // EXACT .top-brand-header (Avatar, Title, Shizuku, 3 M3 Chips, Core + 7 Theme Dots)
    // =========================================================================
    private fun buildTopBrandHeader(): View {
        val header = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86)
            setPadding(dp(2), dp(2), dp(2), dp(10))
            clipChildren = false
            clipToPadding = false
        }

        // iOS large-title row: title on the left, glass chat button + avatar on the right.
        val topRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            clipChildren = false
            clipToPadding = false
        }
        val titleSpan = SpannableString("Teleport")
        topRow.addView(TextView(activity).apply {
            text = titleSpan
            setTextColor(Color.WHITE)
            textSize = 28f
            letterSpacing = -0.02f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.MARQUEE
            gravity = Gravity.CENTER_VERTICAL
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) })

        val chatWrap = FrameLayout(activity).apply {
            applyGlass(this, GlassKind.SPHERE, 999, 1f)
            setOnClickListener { openChatOverlay() }
            attachSpringPress(this, 0.92f)
        }
        chatWrap.addView(VectorNavIconView(activity, 8).apply {
            iconColor = Color.argb(240, 255, 255, 255)
        }, FrameLayout.LayoutParams(dp(19), dp(19), Gravity.CENTER))
        headerLiveCoreBadge = null
        topRow.addView(chatWrap, LinearLayout.LayoutParams(dp(40), dp(40)).apply { marginEnd = dp(8) })

        val avatarBox = FrameLayout(activity).apply {
            clipChildren = false
            clipToPadding = false
        }
        val avatar = CircularAvatarView(activity, theme()).apply {
            setOnClickListener { openAvatarPickerModal() }
        }
        attachSpringPress(avatar, 0.93f)
        topAvatarView = avatar
        avatarBox.addView(avatar, FrameLayout.LayoutParams(dp(42), dp(42)))
        topRow.addView(avatarBox, LinearLayout.LayoutParams(dp(42), dp(42)))
        header.addView(topRow)

        // Subtitle row: nick + status, Shizuku glass status pill on the right.
        val metaRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val nick = bridge.getSavedNickname().ifEmpty { StrVault.k(1786799009, 240425002, byteArrayOf(100,-99,-127,123,-110)) }
        val nickTv = TextView(activity).apply {
            text = "$nick · "
            setTextColor(Color.argb(170, 232, 242, 255))
            textSize = 12.5f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.MARQUEE
        }
        topPlayerNick = nickTv
        val subTv = TextView(activity).apply {
            text = "Активен"
            setTextColor(Color.parseColor("#30D158"))
            textSize = 12.5f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            isSingleLine = true
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.MARQUEE
        }
        topSubMini = subTv
        metaRow.addView(nickTv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        metaRow.addView(subTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(8) })

        val shizukuPill = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(32)
            setPadding(dp(10), dp(4), dp(11), dp(4))
            applyGlass(this, GlassKind.CHIP, 999, 1f)
            setOnClickListener { requestAndRecheckShizuku() }
        }
        val dot = View(activity).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor(StrVault.k(996503560, 1849691402, byteArrayOf(112,70,-127,-30,-68,23,-91))))
            }
        }
        shizukuDot = dot
        val stTxt = TextView(activity).apply {
            text = StrVault.d(25977, byteArrayOf(-42,33,-106,8,-58,-37,1,39,72,-128,41,-61,-68,-125,126,-104))
            setTextColor(Color.parseColor(StrVault.x(54593, byteArrayOf(64,-114,104), byteArrayOf(67,80,-72,1))))
            textSize = 11.5f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            maxLines = 1
        }
        shizukuStateText = stTxt
        shizukuPill.addView(dot, LinearLayout.LayoutParams(dp(8), dp(8)).apply { marginEnd = dp(6) })
        shizukuPill.addView(stTxt)
        attachSpringPress(shizukuPill, 0.94f)
        metaRow.addView(shizukuPill)
        header.addView(metaRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(3) })

        return header
    }

    private fun activeBgOption(): HdBgOption {
        return if (winterThemeEnabled) {
            LiquidGlassCatalog.HD_BGS[hdBgIndex.coerceIn(0, LiquidGlassCatalog.HD_BGS.lastIndex)]
        } else {
            LiquidGlassCatalog.DEFAULT_BGS[defaultBgIndex.coerceIn(0, LiquidGlassCatalog.DEFAULT_BGS.lastIndex)]
        }
    }

    private fun activeBgLabel(): String {
        return if (uiStyleMode == UiStyleMode.IOS && !winterThemeEnabled) {
            LiquidGlassCatalog.IOS_WALLPAPERS[iosWallpaperIdx.coerceIn(0, LiquidGlassCatalog.IOS_WALLPAPERS.lastIndex)]
        } else {
            activeBgOption().label
        }
    }

    private fun applyActiveBackgroundViews() {
        val opt = activeBgOption()
        if (winterThemeEnabled) {
            hdBgView?.setBgAsset("")
            snowBgView?.setBackgroundMode(opt.id)
        } else {
            snowBgView?.setBackgroundMode(StrVault.k(1265257133, 390344819, byteArrayOf(-63,120,21)))
            hdBgView?.setTheme(theme())
            hdBgView?.setBgAsset(opt.assetFile)
        }
        animatedBgView?.setWallpaperIndex(iosWallpaperIdx)
        m3BgLabel?.text = activeBgLabel()
        animatedBgView?.invalidate()
        shaderFxView?.invalidate()
        (bottomNavBar as? FrostedNavBarLayout)?.requestBlurRefresh()
        LiveCardBackdropBlurEngine.markBackdropDirty(forceImmediate = true)
    }

    private fun cycleHdBackground() {
        if (!winterThemeEnabled && uiStyleMode == UiStyleMode.IOS) {
            iosWallpaperIdx = (iosWallpaperIdx + 1) % LiquidGlassCatalog.IOS_WALLPAPERS.size
            savePersistedInt("ios_wallpaper_v1", iosWallpaperIdx)
            animatedBgView?.setWallpaperIndex(iosWallpaperIdx)
            m3BgLabel?.text = activeBgLabel()
            persistMasterConfigSilent()
            showToast("Фон: " + activeBgLabel())
            return
        }
        if (winterThemeEnabled) {
            hdBgIndex = (hdBgIndex + 1) % LiquidGlassCatalog.HD_BGS.size
            val opt = LiquidGlassCatalog.HD_BGS[hdBgIndex]
            savePersistedStr(StrVault.k(1663466704, 647889180, byteArrayOf(-125,-98,75,-35,-76)), opt.id)
            applyActiveBackgroundViews()
            persistMasterConfigSilent()
            showToast((StrVault.x(50466, byteArrayOf(74,38,87,-67), byteArrayOf(47,-77,103,-100)) + ((opt.label).toString())))
        } else {
            defaultBgIndex = (defaultBgIndex + 1) % LiquidGlassCatalog.DEFAULT_BGS.size
            val opt = LiquidGlassCatalog.DEFAULT_BGS[defaultBgIndex]
            savePersistedStr(StrVault.x(44211, byteArrayOf(-18,-97,-9,-55,70,62,-99), byteArrayOf(-23,-26,84,-27,13,33,-8,-57)), opt.id)
            applyActiveBackgroundViews()
            persistMasterConfigSilent()
            showToast((StrVault.x(24008, byteArrayOf(115,-50,123,83), byteArrayOf(56,-26,114,82)) + ((opt.label).toString())))
        }
    }


    private fun cycleUiStyleMode() {
        uiStyleMode = if (uiStyleMode == UiStyleMode.IOS) UiStyleMode.MATERIAL3 else UiStyleMode.IOS
        LiquidGlassCatalog.uiStyleMode = uiStyleMode
        savePersistedStr(StrVault.d(58465, byteArrayOf(-82,96,-53,-72,58,88,-9,110,-57,49,-28,36,67,8,80,88,40,40)), uiStyleMode.id)
        persistMasterConfigSilent()
        buildFullInterface()
        showToast(if (uiStyleMode == UiStyleMode.MATERIAL3) "Стиль: Material 3" else "Стиль: iOS 26")
    }

    private fun cycleLocalFont() {
        fontIndex = (fontIndex + 1) % LiquidGlassCatalog.FONTS.size
        val opt = LiquidGlassCatalog.FONTS[fontIndex]
        savePersistedStr(StrVault.k(195677149, 1528305802, byteArrayOf(-74,123,-42,-86,8,-86,99,34,-47,-62)), opt.id)
        persistMasterConfigSilent()
        m3FontLabel?.text = opt.label
        applyFontRecursive(rootLayout, activeFont())
        showToast("Шрифт: " + opt.label)
    }

    private fun selectTheme(idx: Int) {
        if (idx == themeIndex || idx !in LiquidGlassCatalog.THEMES.indices) return
        themeIndex = idx
        savePersistedStr(StrVault.x(35203, byteArrayOf(-44,49,14,42), byteArrayOf(18,-5,33,-116,-65)), idx.toString())
        persistMasterConfigSilent()
        buildFullInterface()
        showToast("Тема: " + theme().name)
    }

    private fun attachLazyOverlay(overlay: FrameLayout): FrameLayout {
        val lp = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        )
        val authIdx = authOverlay?.let { rootLayout.indexOfChild(it) } ?: -1
        val toastIdx = toastView?.let { rootLayout.indexOfChild(it) } ?: -1
        val insertIdx = when {
            authIdx >= 0 -> authIdx
            toastIdx >= 0 -> toastIdx
            else -> rootLayout.childCount
        }
        rootLayout.addView(overlay, insertIdx, lp)
        applyFontRecursive(overlay, activeFont())
        return overlay
    }

    private fun ensureAvatarPickerModal(): FrameLayout =
        avatarPickerModal ?: buildAvatarPickerModal().also { avatarPickerModal = attachLazyOverlay(it) }

    private fun ensureScreenCalibOverlay(): FrameLayout =
        screenCalibOverlay ?: buildScreenCalibOverlay().also { screenCalibOverlay = attachLazyOverlay(it) }

    private fun ensureTouchTestOverlay(): FrameLayout =
        touchTestOverlay ?: buildTouchTestOverlay().also { touchTestOverlay = attachLazyOverlay(it) }

    private fun ensureAdaptiveOverlay(): FrameLayout =
        adaptiveOverlay ?: buildAdaptiveOverlay().also { adaptiveOverlay = attachLazyOverlay(it) }

    private fun ensureCustomColorModal(): FrameLayout =
        customColorModal ?: buildCustomColorModal().also { customColorModal = attachLazyOverlay(it) }

    private fun ensureChatOverlay(): FrameLayout =
        chatOverlay ?: buildChatOverlay().also { chatOverlay = attachLazyOverlay(it) }

    private fun ensureNickEditModal(): FrameLayout =
        nickEditModal ?: buildNickEditModal().also { nickEditModal = attachLazyOverlay(it) }

    private fun ensureDiagLogModal(): FrameLayout =
        diagLogModal ?: buildDiagLogModal().also { diagLogModal = attachLazyOverlay(it) }

    private fun ensureConfigExportModal(): FrameLayout =
        configExportModal ?: buildConfigExportModal().also { configExportModal = attachLazyOverlay(it) }

    private fun ensureConfigImportModal(): FrameLayout =
        configImportModal ?: buildConfigImportModal().also { configImportModal = attachLazyOverlay(it) }

    private fun ensureUiEditSaveModal(): FrameLayout =
        uiEditSaveModal ?: buildUiEditSaveModal().also { uiEditSaveModal = attachLazyOverlay(it) }

    private fun ensureConfigHoldPromptModal(): FrameLayout =
        configHoldPromptModal ?: buildConfigHoldPromptModal().also { configHoldPromptModal = attachLazyOverlay(it) }

    private fun ensureShizukuModal(): FrameLayout =
        shizukuModal ?: buildShizukuRequiredModal().also { shizukuModal = attachLazyOverlay(it) }

    private fun cachedTypeface(base: Typeface, style: Int): Typeface {
        return typefaceCache.getOrPut(base to style) { Typeface.create(base, style) }
    }

    private fun applyFontRecursive(v: View?, tf: Typeface) {
        if (v == null) return
        if (v is TextView && v.tag != StrVault.m(1387081641, byteArrayOf(-110,-3,60,60,12,-105,44,6,104))) {
            val style = v.typeface?.style ?: Typeface.NORMAL
            val target = cachedTypeface(tf, style)
            if (v.typeface !== target) {
                v.typeface = target
            }
        }
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) {
                val child = v.getChildAt(i) ?: continue
                applyFontRecursive(child, tf)
            }
        }
    }

    // =========================================================================
    // EXACT #bottomNavBar + DRAGGABLE #navLiquidLens SYNCED 1:1 WITH 5 PAGES
    // =========================================================================
    private fun buildFloatingBottomNavBar(): FrameLayout {
        val bar = FrostedNavBarLayout(activity, theme()).apply {
            setPadding(dp(5), dp(5), dp(5), dp(5))
            clipChildren = false
            clipToPadding = false
            elevation = dpf(16f)
        }

        val lens = LiquidDropletNavLensView(activity, theme()).apply {
            attachParentBar(bar)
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

        val titles = listOf(StrVault.d(26051, byteArrayOf(78,-21,57,76,102,49,60,69,19,4,-58,22,78,-61)), "Экран", StrVault.d(26125, byteArrayOf(-21,-16,63,116,-4,20,54,28,87,-62,103,-111)), StrVault.d(26162, byteArrayOf(-40,-13,34,-48,116,75,91,-104,106,125,54,31,31,-72,-55,-85)), StrVault.d(26199, byteArrayOf(-110,-97,16,89,7,67,63,-102,-51,6,-88,-98,-28,58)))
        titles.forEachIndexed { idx, title ->
            val item = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86)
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
                ellipsize = TextUtils.TruncateAt.MARQUEE
                setTextColor(Color.argb(210, 255, 255, 255))
            }
            item.addView(icon, LinearLayout.LayoutParams(dp(21), dp(21)).apply { bottomMargin = dp(2) })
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

        val dragSlopPx = dpf(8f)
        var pointerDown = false
        var isDragging = false
        var startX = 0f
        var grabOffsetTabs = 0f
        val histTab = FloatArray(5)
        val histMs = LongArray(5)
        var histCount = 0

        fun recordSample(tabPos: Float, tMs: Long) {
            if (histCount < 5) {
                histTab[histCount] = tabPos; histMs[histCount] = tMs; histCount++
            } else {
                for (i in 0 until 4) { histTab[i] = histTab[i + 1]; histMs[i] = histMs[i + 1] }
                histTab[4] = tabPos; histMs[4] = tMs
            }
        }

        fun computeVelocityTabsPerSec(): Float {
            if (histCount < 2) return 0f
            val dtMs = (histMs[histCount - 1] - histMs[0]).coerceAtLeast(1L)
            if (dtMs > 180L) return 0f
            return ((histTab[histCount - 1] - histTab[0]) / (dtMs / 1000f)).coerceIn(-18f, 18f)
        }

        fun rawFloatIdxFromTouchX(localX: Float): Float {
            val innerW = (bar.width - bar.paddingLeft - bar.paddingRight).coerceAtLeast(1)
            val itemW = innerW / 5f
            val rel = localX - bar.paddingLeft - (itemW * 0.5f)
            return rel / itemW
        }

        fun rubberBandedTabIdx(rawIdx: Float): Float {
            return when {
                rawIdx < 0f -> IosSpringPhysics.rubberBand(rawIdx, 1.0f).coerceIn(-0.26f, 0f)
                rawIdx > 4f -> 4f + IosSpringPhysics.rubberBand(rawIdx - 4f, 1.0f).coerceIn(0f, 0.26f)
                else -> rawIdx
            }
        }

        bar.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                    pointerDown = true
                    isDragging = false
                    startX = ev.x
                    histCount = 0
                    navSyncSpring?.cancel()
                    preparePagesForTransition()
                    val touchRaw = rawFloatIdxFromTouchX(ev.x)
                    grabOffsetTabs = if (abs(touchRaw - currentFloatTab) <= 0.65f) (currentFloatTab - touchRaw) else 0f
                    recordSample(currentFloatTab, ev.eventTime)
                    // Expand liquid droplet LARGER than the nav bar when held!
                    (navLiquidLens as? LiquidDropletNavLensView)?.setHeldState(true)
                    morphLensScale(1.16f, 1.34f, bouncy = true)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!pointerDown) return@setOnTouchListener false
                    if (!isDragging && abs(ev.x - startX) > dragSlopPx) {
                        isDragging = true
                    }
                    if (isDragging) {
                        val fIdx = rubberBandedTabIdx(rawFloatIdxFromTouchX(ev.x) + grabOffsetTabs)
                        recordSample(fIdx, ev.eventTime)
                        val liveVel = computeVelocityTabsPerSec()
                        val absV = abs(liveVel).coerceIn(0f, 10f)
                        // Velocity-coupled liquid jelly stretch (stretches horizontally & bulges vertically like a droplet!)
                        val stretchX = (1.18f + absV * 0.018f).coerceAtMost(1.32f)
                        val stretchY = (1.36f - absV * 0.012f).coerceAtLeast(1.24f)
                        morphLensScale(stretchX, stretchY, bouncy = true)
                        (navLiquidLens as? LiquidDropletNavLensView)?.feedDragVelocity(liveVel)
                        applySynchronizedPosition(fIdx, isDragging = true)
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (!pointerDown) return@setOnTouchListener false
                    pointerDown = false
                    v.parent?.requestDisallowInterceptTouchEvent(false)
                    val velTabs = if (isDragging) computeVelocityTabsPerSec() else 0f
                    val targetIdx = if (isDragging) {
                        val projected = currentFloatTab + IosSpringPhysics.projectInertia(velTabs * 100f, 0.99f) / 100f
                        projected.roundToInt().coerceIn(0, 4)
                    } else {
                        rawFloatIdxFromTouchX(ev.x).roundToInt().coerceIn(0, 4)
                    }
                    val hadImpulse = isDragging && abs(velTabs) > 0.6f
                    isDragging = false
                    grabOffsetTabs = 0f
                    (navLiquidLens as? LiquidDropletNavLensView)?.setHeldState(false)
                    morphLensScale(1f, 1f, bouncy = true)
                    snapToTab(targetIdx, animate = true, startVelocityTabsPerSec = velTabs, hasImpulse = hadImpulse)
                    true
                }
                else -> false
            }
        }
        return bar
    }

    private fun preparePagesForTransition() {
        val vp = tabViewport ?: return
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
        tabViewport?.requestLayout()
    }

    private fun morphLensScale(sx: Float, sy: Float, bouncy: Boolean = false) {
        val lens = navLiquidLens ?: return
        lensScaleXSpring?.cancel()
        lensScaleYSpring?.cancel()
        val k = if (bouncy) 310f else 360f
        val d = if (bouncy) 0.58f else 0.78f
        lensScaleXSpring = SpringAnimation(lens, DynamicAnimation.SCALE_X, sx).apply {
            spring.stiffness = k
            spring.dampingRatio = d
            start()
        }
        lensScaleYSpring = SpringAnimation(lens, DynamicAnimation.SCALE_Y, sy).apply {
            spring.stiffness = k
            spring.dampingRatio = d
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

    private var lastTabBlurRefreshMs: Long = 0L

    private fun resetMainScrollToTopNow() {
        if (activeCardDragSession != null) return
        savedMainScrollY = 0
        mainScrollView?.let { sv ->
            sv.fling(0)
            sv.scrollTo(0, 0)
            sv.post { if (!destroyed && activeCardDragSession == null) sv.scrollTo(0, 0) }
        }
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
            val dist = kotlin.math.abs(idx - floatIdx)
            if (dist <= 1.05f) {
                if (page.visibility != View.VISIBLE) page.visibility = View.VISIBLE
                page.translationX = (idx - floatIdx) * stride
            } else if (page.visibility != View.GONE) {
                page.visibility = View.GONE
            }
        }
    }

    private fun applySynchronizedPosition(floatIdx: Float, isDragging: Boolean) {
        if (isDragging) GleamSyncEngine.notifyUserScrolling()
        currentFloatTab = floatIdx.coerceIn(-0.28f, 4.28f)
        syncLensGeometry(currentFloatTab)
        layoutPagesAtPosition(currentFloatTab, isDragging = isDragging)
        updateNavVisualState(currentFloatTab.coerceIn(0f, 4f), isDragging = isDragging)
        val nowMs = android.os.SystemClock.uptimeMillis()
        if (!isDragging || (nowMs - lastTabBlurRefreshMs) >= 64L) {
            lastTabBlurRefreshMs = nowMs
            (bottomNavBar as? FrostedNavBarLayout)?.requestBlurRefresh()
            (navLiquidLens as? LiquidDropletNavLensView)?.requestLightBlurRefresh()
            if (!isDragging) Unit
        }
    }

    private fun snapToTab(
        targetIdx: Int,
        animate: Boolean,
        startVelocityTabsPerSec: Float = 0f,
        hasImpulse: Boolean = false
    ) {
        val prevTab = currentTab
        val idx = targetIdx.coerceIn(0, 4)
        currentTab = idx
        if (prevTab != idx && activeCardDragSession == null) {
            resetMainScrollToTopNow()
        }
        val tabNames = listOf(StrVault.k(712755865, 1515633283, byteArrayOf(-107,-70,86,-30,-89,-89,-16)), StrVault.x(28710, byteArrayOf(-50,-77,107,-53), byteArrayOf(-24,88,-4,-43,-85)), StrVault.m(1075499631, byteArrayOf(-17,-117,-58,-80,94,-38,-26,-20)), StrVault.k(732556, 179438987, byteArrayOf(-111,12,-2,125,-114,97,45)), StrVault.x(28503, byteArrayOf(-51,48,-85,60,73), byteArrayOf(127,-80,8,78,-25)))
        prefs.edit().putInt(StrVault.m(1486388141, byteArrayOf(127,-61,109,-93,-108,127,33,109)), idx).apply()
        savePersistedStr(StrVault.k(299071600, 23992669, byteArrayOf(-32,-21,60,26,102,71,-48,126,-18,-2,-17,3,-33,-68,-1)), tabNames[idx])

        navSyncSpring?.cancel()
        val reduced = IosSpringPhysics.isReducedMotion(activity)
        if (animate && !reduced && abs(currentFloatTab - idx) > 0.005f) {
            preparePagesForTransition()
            val holder = FloatValueHolder(currentFloatTab * 1000f)
            navSyncSpring = SpringAnimation(holder).apply {
                spring = SpringForce(idx * 1000f).apply {
                    stiffness = IosSpringPhysics.stiffnessForResponse(if (hasImpulse) 0.34f else 0.36f)
                    dampingRatio = if (hasImpulse) 0.82f else SpringForce.DAMPING_RATIO_NO_BOUNCY
                }
                if (startVelocityTabsPerSec != 0f) {
                    setStartVelocity(startVelocityTabsPerSec * 1000f)
                }
                addUpdateListener { _, value, _ ->
                    applySynchronizedPosition(value / 1000f, isDragging = true)
                }
                addEndListener { _, canceled, _, _ ->
                    if (!canceled) {
                        applySynchronizedPosition(idx.toFloat(), isDragging = false)
                        if (uiEditMode) syncEditModeHardwareLayers(true)
                        if (prevTab != idx) {
                            val activeDrag = activeCardDragSession
                            if (activeDrag == null) {
                                resetMainScrollToTopNow()
                            } else {
                                tabPages.getOrNull(idx)?.post {
                                    activeCardDragSession?.let { checkFloatingCardVerticalSwap(it) }
                                }
                            }
                        }
                    }
                }
                start()
            }
        } else {
            applySynchronizedPosition(idx.toFloat(), isDragging = false)
            if (uiEditMode) syncEditModeHardwareLayers(true)
            if (prevTab != idx) {
                if (activeCardDragSession == null) {
                    savedMainScrollY = 0
                    mainScrollView?.scrollTo(0, 0)
                    mainScrollView?.post { if (!destroyed && activeCardDragSession == null) mainScrollView?.scrollTo(0, 0) }
                } else {
                    tabPages.getOrNull(idx)?.post {
                        activeCardDragSession?.let { checkFloatingCardVerticalSwap(it) }
                    }
                }
            }
        }
    }

    private fun updateNavVisualState(floatIdx: Float, isDragging: Boolean) {
        val th = theme()
        val nearest = floatIdx.roundToInt().coerceIn(0, 4)
        val m3 = if (uiStyleMode == UiStyleMode.MATERIAL3) M3DesignSystem.schemeFor(th) else null
        for (i in 0 until navIcons.size) {
            val dist = abs(i - floatIdx).coerceAtMost(1.5f)
            val closeness = (1f - dist).coerceIn(0f, 1f)
            val active = (i == nearest)
            val col = if (m3 != null) {
                if (active) m3.onSecondaryContainer else m3.onSurfaceVariant
            } else {
                val ar = Color.red(th.accent); val ag = Color.green(th.accent); val ab = Color.blue(th.accent)
                val sat = maxOf(ar, ag, ab) - minOf(ar, ag, ab)
                val activeTint = if (sat > 70) th.accent else Color.parseColor("#0A1326")
                if (active) activeTint else Color.argb((165 + closeness * 48).toInt(), 242, 247, 255)
            }
            navIcons[i].iconColor = col
            navLabels[i].apply {
                setTextColor(col)
                typeface = Typeface.create(activeFont(), if (active) Typeface.BOLD else Typeface.NORMAL)
            }
            val sc = 1f + closeness * (if (isDragging) 0.12f else 0.10f)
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
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86)
            applyGlass(this, GlassKind.SURFACE, 28, 1f)
            clipChildren = true
            clipToPadding = true
        }

        var isOpen = readPersistedBool((StrVault.d(62548, byteArrayOf(71,123,-95,109)) + ((prefKey).toString())), defaultOpen)

        val header = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(15), dp(14), dp(15), dp(14))
        }
        attachSpringPress(header, 0.98f)

        val iconView = TextView(activity).apply {
            text = iconGlyph
            gravity = Gravity.CENTER
            textSize = 16f
            setTextColor(theme().accentBright)
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            applyGlass(this, GlassKind.CHIP, 13, 1f)
        }
        header.addView(iconView, LinearLayout.LayoutParams(dp(38), dp(38)).apply { marginEnd = dp(12) })

        val textCol = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86) }
        textCol.addView(TextView(activity).apply {
            text = title
            setTextColor(Color.WHITE)
            textSize = 16f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.MARQUEE
        })

        if (!badgeText.isNullOrEmpty()) {
            val badge = TextView(activity).apply {
                text = badgeText
                setTextColor(Color.argb(235, 244, 249, 255))
                textSize = 10.5f
                tag = StrVault.x(39212, byteArrayOf(-78,-15,53,-50), byteArrayOf(7,30,92,5,9))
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
            setTextColor(Color.argb(165, 226, 236, 250))
            textSize = 12.5f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.MARQUEE
            setLineSpacing(dpf(1.5f), 1f)
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(3) })

        header.addView(textCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val chevron = TextView(activity).apply {
            text = StrVault.m(964099443, byteArrayOf(-91,-6,90))
            gravity = Gravity.CENTER
            setTextColor(Color.argb(220, 240, 247, 255))
            textSize = 13f
            applyGlass(this, GlassKind.CHIP, 999, 1f)
            rotation = if (isOpen) 180f else 0f
        }
        header.addView(chevron, LinearLayout.LayoutParams(dp(28), dp(28)).apply { marginStart = dp(10) })

        val bodyWrap = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86)
            setPadding(dp(15), dp(4), dp(15), dp(15))
            visibility = if (isOpen) View.VISIBLE else View.GONE
            pivotY = 0f
        }
        bodyWrap.addView(View(activity).apply { setBackgroundColor(Color.argb(34, 255, 255, 255)) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply { bottomMargin = dp(12) })
        buildBody(bodyWrap)

        header.setOnClickListener {
            isOpen = !isOpen
            savePersistedBool((StrVault.k(1373368136, 1365274429, byteArrayOf(36,58,65,-31)) + ((prefKey).toString())), isOpen)
            persistMasterConfigSilent()
            applyGlass(chevron, GlassKind.CHIP, 999, 1f)
            animateAccordionSpring(bodyWrap, chevron, isOpen)
        }
        onExpandControllerReady?.invoke {
            if (!isOpen) {
                isOpen = true
                savePersistedBool((StrVault.k(219991161, 2085040241, byteArrayOf(103,-45,42,-1)) + ((prefKey).toString())), true)
                applyGlass(chevron, GlassKind.CHIP, 999, 1f)
                animateAccordionSpring(bodyWrap, chevron, true)
            }
        }

        card.addView(header)
        card.addView(bodyWrap)
        return card
    }

    private fun animateAccordionSpring(body: LinearLayout, chevron: View, expand: Boolean) {
        activeAccordionAnimators.remove(body)?.cancel()
        cancelImmuneTween(body)
        body.animate().cancel()
        chevron.animate().cancel()

        // Always rotate chevron smoothly using SpringAnimation (immune to animator_duration_scale=0!)
        SpringAnimation(chevron, DynamicAnimation.ROTATION, if (expand) 180f else 0f).apply {
            spring.stiffness = IosSpringPhysics.stiffnessForResponse(0.30f)
            spring.dampingRatio = 0.78f
            start()
        }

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

            runImmuneTween(
                key = body,
                durationMs = if (uiStyleMode == UiStyleMode.MATERIAL3) 300L else 310L,
                interpolator = if (uiStyleMode == UiStyleMode.MATERIAL3) M3DesignSystem.emphasizedDecelerate() else IosSpringPhysics.iosSheetCurve(),
                onUpdate = { p ->
                    val hNow = (startH + (targetH - startH) * p).roundToInt().coerceAtLeast(1)
                    body.layoutParams.height = hNow
                    body.alpha = (p * 1.35f).coerceIn(0f, 1f)
                    body.translationY = -dpf(14f) * (1f - p)
                    body.scaleY = 0.94f + 0.06f * p
                    body.requestLayout()
                },
                onEnd = {
                    body.layoutParams.height = ViewGroup.LayoutParams.WRAP_CONTENT
                    body.alpha = 1f
                    body.translationY = 0f
                    body.scaleY = 1f
                    body.requestLayout()
                }
            )
        } else {
            val startH = body.height.coerceAtLeast(1)
            runImmuneTween(
                key = body,
                durationMs = if (uiStyleMode == UiStyleMode.MATERIAL3) 200L else 240L,
                interpolator = if (uiStyleMode == UiStyleMode.MATERIAL3) M3DesignSystem.standardEasing() else IosSpringPhysics.iosSheetCurve(),
                onUpdate = { p ->
                    val hNow = (startH * (1f - p)).roundToInt().coerceAtLeast(0)
                    body.layoutParams.height = hNow
                    body.alpha = (1f - p * 1.35f).coerceIn(0f, 1f)
                    body.translationY = -dpf(12f) * p
                    body.scaleY = 1f - 0.05f * p
                    body.requestLayout()
                },
                onEnd = {
                    body.visibility = View.GONE
                    body.layoutParams.height = ViewGroup.LayoutParams.WRAP_CONTENT
                    body.alpha = 1f
                    body.translationY = 0f
                    body.scaleY = 1f
                }
            )
        }
    }

    private fun createPrimaryButton(text: String, onClick: () -> Unit): TextView {
        return TextView(activity).apply {
            this.text = text
            setTextColor(Color.WHITE)
            textSize = 15f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            gravity = Gravity.CENTER
            minimumHeight = dp(50)
            setPadding(dp(18), dp(13), dp(18), dp(13))
            applyGlass(this, GlassKind.ACTIVE, 999, 1f)
            setOnClickListener { if (allowUiAction("pbtn_${text.hashCode()}", 120L)) onClick() }
            attachSpringPress(this, 0.96f)
        }
    }

    private fun createSecondaryButton(text: String, onClick: () -> Unit): TextView {
        return TextView(activity).apply {
            this.text = text
            setTextColor(Color.WHITE)
            textSize = 14f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            gravity = Gravity.CENTER
            minimumHeight = dp(48)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            applyGlass(this, GlassKind.BTN_DARK, 999, 1f)
            setOnClickListener { if (allowUiAction("sbtn_${text.hashCode()}", 120L)) onClick() }
            attachSpringPress(this, 0.96f)
        }
    }

    private fun createDangerButton(text: String, onClick: () -> Unit): TextView {
        return TextView(activity).apply {
            this.text = text
            setTextColor(Color.WHITE)
            textSize = 14f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            gravity = Gravity.CENTER
            minimumHeight = dp(48)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            applyGlass(this, GlassKind.DANGER, 999, 1f)
            setOnClickListener { if (allowUiAction("dbtn_${text.hashCode()}", 120L)) onClick() }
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
            setTextColor(Color.argb(172, 230, 240, 255))
            textSize = 11.5f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            letterSpacing = 0.02f
            setPadding(dp(2), dp(12), dp(2), dp(6))
        }
    }


    private fun createGlassSwitchPill(
        initialState: Boolean,
        widthDp: Int = 48,
        heightDp: Int = 28
    ): Pair<FrameLayout, (Boolean, Boolean) -> Unit> {
        val track = FrameLayout(activity)
        val isIosCap = (uiStyleMode == UiStyleMode.IOS)
        val thumbWDp = if (isIosCap) (widthDp * 0.56f).roundToInt().coerceAtLeast(heightDp - 6) else (heightDp - 8)
        val thumbHDp = if (isIosCap) (heightDp - 6) else (heightDp - 8)
        val thumb = View(activity).apply {
            background = GradientDrawable().apply {
                shape = if (isIosCap) GradientDrawable.RECTANGLE else GradientDrawable.OVAL
                if (isIosCap) cornerRadius = dpf(999f)
                setColor(Color.WHITE)
            }
        }
        track.addView(thumb, FrameLayout.LayoutParams(
            dp(thumbWDp), dp(thumbHDp), Gravity.START or Gravity.CENTER_VERTICAL
        ).apply { marginStart = dp(3) })

        val travelPx = dpf((widthDp - thumbWDp - 6).coerceAtLeast(6).toFloat())
        val render: (Boolean, Boolean) -> Unit = { on, animate ->
            val isM3 = (uiStyleMode == UiStyleMode.MATERIAL3)
            val m3 = if (isM3) M3DesignSystem.schemeFor(theme()) else null
            if (isM3 && m3 != null) {
                // Exact MDUI 2 Switch: unchecked = surfaceContainerHighest + 2dp outline + small 16dp thumb;
                // checked = solid primary fill + 0dp border + full 24dp onPrimary thumb!
                track.background = GradientDrawable().apply {
                    cornerRadius = dpf(999f)
                    setColor(if (on) m3.primary else m3.surfaceContainerHighest)
                    if (!on) setStroke(dp(1), Color.argb(90, 255, 255, 255))
                }
                thumb.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(if (on) m3.onPrimary else m3.onSurfaceVariant)
                }
            } else {
                track.background = GradientDrawable().apply {
                    cornerRadius = dpf(999f)
                    setColor(if (on) Color.parseColor("#30D158") else Color.argb(92, 120, 120, 128))
                    setStroke(dp(1), if (on) Color.argb(148, 255, 255, 255) else Color.argb(54, 255, 255, 255))
                }
                thumb.background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dpf(999f)
                    setColor(Color.argb(242, 255, 255, 255))
                    setStroke(dp(1), Color.argb(210, 255, 255, 255))
                }
            }
            val tx = if (on) travelPx else 0f
            val restThumbScale = if (isM3) (if (on) 1.06f else 0.72f) else 1f
            if (animate) {
                val sx = SpringAnimation(thumb, DynamicAnimation.SCALE_X, restThumbScale).apply {
                    spring.stiffness = 380f; spring.dampingRatio = 0.78f
                }
                val sy = SpringAnimation(thumb, DynamicAnimation.SCALE_Y, restThumbScale).apply {
                    spring.stiffness = 380f; spring.dampingRatio = 0.78f
                }
                if (!isM3) {
                    sx.animateToFinalPosition(1.14f)
                    sy.animateToFinalPosition(0.92f)
                } else {
                    sx.animateToFinalPosition(restThumbScale)
                    sy.animateToFinalPosition(restThumbScale)
                }
                SpringAnimation(thumb, DynamicAnimation.TRANSLATION_X, tx).apply {
                    spring.stiffness = 340f
                    spring.dampingRatio = 0.82f
                    addEndListener { _, _, _, _ ->
                        sx.animateToFinalPosition(restThumbScale)
                        sy.animateToFinalPosition(restThumbScale)
                    }
                    start()
                }
            } else {
                thumb.scaleX = restThumbScale
                thumb.scaleY = restThumbScale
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
        beforeToggle: ((Boolean) -> Boolean)? = null,
        onToggle: (Boolean) -> Unit
    ): LinearLayout {
        val currentVal = readPersistedBool(prefKey, defaultVal)
        prefs.edit().putBoolean(prefKey, currentVal).apply()
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(13), dp(16), dp(13))
            applyGlass(this, GlassKind.CARD, 22, 1f)
        }

        val col = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86) }
        col.addView(TextView(activity).apply {
            text = title
            setTextColor(Color.WHITE)
            textSize = 14.5f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
        })
        col.addView(TextView(activity).apply {
            text = subtitle
            setTextColor(Color.argb(172, 226, 236, 250))
            textSize = 12f
            setLineSpacing(dpf(1.5f), 1f)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(2)
        })
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val (track, render) = createGlassSwitchPill(currentVal, 56, 28)
        syncedSwitchRenderers.getOrPut(prefKey) { ArrayList() }.add(render)
        row.addView(track, LinearLayout.LayoutParams(dp(56), dp(28)).apply { marginStart = dp(12) })
        attachSpringPress(row, 0.98f)

        row.setOnClickListener {
            if (!allowUiAction("tg_$prefKey", 140L)) return@setOnClickListener
            val next = !readPersistedBool(prefKey, defaultVal)
            if (beforeToggle != null && !beforeToggle(next)) {
                return@setOnClickListener
            }
            savePersistedBool(prefKey, next)
            syncedSwitchRenderers[prefKey]?.forEach { r -> r(next, true) }
            onToggle(next)
            persistMasterConfigSilent()
        }
        return row
    }

    // Read-only status card: used for always-on protections where a toggle would be misleading.
    private fun createStatusInfoRow(title: String, subtitle: String, badge: String = "Активно"): LinearLayout {
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(13), dp(16), dp(13))
            applyGlass(this, GlassKind.CARD, 22, 1f)
        }
        val col = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86) }
        col.addView(TextView(activity).apply {
            text = title
            setTextColor(Color.WHITE)
            textSize = 14.5f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
        })
        col.addView(TextView(activity).apply {
            text = subtitle
            setTextColor(Color.argb(172, 226, 236, 250))
            textSize = 12f
            setLineSpacing(dpf(1.5f), 1f)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(2)
        })
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val pill = TextView(activity).apply {
            text = badge
            setTextColor(Color.parseColor("#30D158"))
            textSize = 11.5f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            setPadding(dp(10), dp(5), dp(10), dp(5))
            applyGlass(this, GlassKind.CHIP, 999, 1f)
        }
        row.addView(pill, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(10)
        })
        return row
    }

    private fun buildProtectionSummary(): String {
        return try {
            val j = JSONObject(bridge.getInjectProtectionStatusJson())
            val score = j.optInt("score", 100).coerceIn(0, 100)
            val adbWarn = j.optBoolean("adbWarning", false)
            if (adbWarn || score < 100) {
                "Защита активна на $score% · отключите USB-отладку после запуска Shizuku"
            } else {
                "6 из 6 уровней защиты активны · запись экрана и скриншоты разрешены"
            }
        } catch (_: Throwable) {
            "6 из 6 уровней защиты активны"
        }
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
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86)
            setPadding(dp(15), dp(13), dp(15), dp(11))
            applyGlass(this, GlassKind.CARD, 22, 1f)
        }
        val head = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(TextView(activity).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 14.5f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) })

        val pill = TextView(activity).apply {
            text = formatter(initVal)
            setTextColor(Color.WHITE)
            textSize = 12f
            tag = StrVault.k(1265091467, 1592957824, byteArrayOf(-101,-23,14,-6,-26,102,-96,-34,40))
            typeface = Typeface.create(monoFont(), Typeface.BOLD)
            gravity = Gravity.CENTER
            minWidth = dp(50)
            setPadding(dp(11), dp(4), dp(11), dp(4))
            applyGlass(this, GlassKind.CHIP, 999, 1f)
        }
        head.addView(pill)
        box.addView(head, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(8)
        })

        val stepsCount = ((maxVal - minVal) / step.coerceAtLeast(1)).coerceAtLeast(1)
        val sb = SeekBar(activity).apply {
            max = stepsCount
            progress = ((initVal - minVal) / step.coerceAtLeast(1)).coerceIn(0, stepsCount)
            val m3 = if (uiStyleMode == UiStyleMode.MATERIAL3) M3DesignSystem.schemeFor(theme()) else null
            progressTintList = ColorStateList.valueOf(m3?.primary ?: theme().accent)
            thumbTintList = ColorStateList.valueOf(if (m3 != null) theme().accentBright else Color.WHITE)
            progressBackgroundTintList = ColorStateList.valueOf(m3?.surfaceContainerHighest ?: Color.argb(60, 255, 255, 255))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val v = (minVal + progress * step).coerceIn(minVal, maxVal)
                    sliderValues[id] = v
                    pill.text = formatter(v)
                    if (fromUser) {
                        savePersistedInt(id, v)
                        pill.animate().cancel()
                        pill.scaleX = 1.12f
                        pill.scaleY = 1.12f
                        pill.animate().scaleX(1f).scaleY(1f).setDuration(150L).setInterpolator(DecelerateInterpolator(2f)).start()
                        onUserChange(v)
                    }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    if (id == "tp_chunk_power" && hasUserSelectedPreset && isMainTeleportOn && isDemonPresetId(currentPresetId)) {
                        val pwr = (sliderValues["tp_chunk_power"] ?: chunkPowerPct).coerceIn(10, 100)
                        chunkPowerPct = pwr
                        savePersistedInt("tp_chunk_power_pref", pwr)
                        mainHandler.removeCallbacks(chunkPowerPushRunnable)
                        chunkPowerPushRunnable.run()
                    }
                    if (hasPendingConfigChanges) {
                        mainHandler.removeCallbacks(autoApplyEditorRunnable)
                        autoApplyEditorRunnable.run()
                    }
                    persistMasterConfigSilent()
                }
            })
        }
        sliderBindings[id] = SliderBinding(id, minVal, maxVal, step, sb, pill, formatter)
        box.addView(sb, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        if (!hint.isNullOrBlank()) {
            box.addView(TextView(activity).apply {
                text = hint
                setTextColor(Color.argb(165, 226, 236, 250))
                textSize = 11.5f
                setLineSpacing(dpf(1.5f), 1f)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(4)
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


    // =========================================================================
    // TAB 0: #tabSens (ГЛАВНОЕ — ALL 5 ACCORDIONS 1:1 FROM index.html!)
    // =========================================================================
    private fun launchStandoff2Game() {
        val pkg = blurryTargetPkg.trim()
        if (pkg.isEmpty()) {
            showToast("Сначала выберите игру в разделе «Экран»")
            return
        }
        try {
            val launchIntent = activity.packageManager.getLaunchIntentForPackage(pkg)
            if (launchIntent != null) {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                activity.startActivity(launchIntent)
                showToast("▶ Запуск: " + blurryTargetLabel)
                return
            }
        } catch (_: Throwable) {}
        showToast("Выбранная игра не найдена на устройстве")
    }

    private fun buildSensTab(): LinearLayout {
        val col = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86) }

        // iOS 26 hero card: one clear status, one active profile, two actions.
        val hub = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86)
            setPadding(dp(20), dp(18), dp(20), dp(20))
            applyGlass(this, GlassKind.SURFACE, 30, 1f)
        }

        val statusRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        statusRow.addView(TextView(activity).apply {
            text = "Игровой режим"
            setTextColor(Color.argb(175, 235, 245, 255))
            textSize = 11f
            letterSpacing = 0.08f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val stWord = TextView(activity).apply {
            text = if (isMainTeleportOn) "Включён" else "Выключен"
            setTextColor(if (isMainTeleportOn) Color.parseColor("#30D158") else Color.argb(205, 235, 245, 255))
            textSize = 11.5f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            setPadding(dp(10), dp(5), dp(10), dp(5))
            applyGlass(this, GlassKind.CHIP, 999, 1f)
        }
        heroStateWord = stWord
        statusRow.addView(stWord)
        hub.addView(statusRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(16) })

        hub.addView(TextView(activity).apply {
            text = "Активный профиль"
            setTextColor(Color.argb(165, 235, 245, 255))
            textSize = 11.5f
        })
        val chip = TextView(activity).apply {
            text = "Профиль не выбран"
            setTextColor(Color.WHITE)
            textSize = 15f
            tag = "mono_keep"
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.MARQUEE
            setPadding(dp(13), dp(7), dp(13), dp(7))
            applyGlass(this, GlassKind.CHIP, 999, 1f)
        }
        liveScaleChip = chip
        hub.addView(chip, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(7) })

        val presetTv = TextView(activity).apply {
            text = "Выберите профиль наводки ниже — и можно играть"
            setTextColor(Color.argb(190, 232, 242, 255))
            textSize = 12.5f
            setLineSpacing(dpf(2f), 1f)
            maxLines = 3
            ellipsize = TextUtils.TruncateAt.MARQUEE
        }
        heroPresetTitle = presetTv
        hub.addView(presetTv, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(7) })

        val pBtn = createPrimaryButton("Включить движок") { toggleMainEnginePowerBtn() }
        heroPowerBtn = pBtn
        hub.addView(pBtn, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(54)
        ).apply { topMargin = dp(16) })

        val launchGameBtn = createSecondaryButton("Запустить игру") { launchStandoff2Game() }
        hub.addView(launchGameBtn, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(50)
        ).apply { topMargin = dp(10) })

        val helperTv = TextView(activity).apply {
            text = "Универсальный безопасный бустер для всех игр"
            setTextColor(Color.argb(125, 235, 245, 255))
            textSize = 11f
            gravity = Gravity.CENTER
        }
        hub.addView(helperTv, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(10) })
        heroMasterSwitchRender = null

        col.addView(registerMovableCard("card_engine_hub", "Игровой режим", hub), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) })

        // v350: global auto-apply active — manual save-all bar removed

        // Accordion 1: #accSensPresets (open by default) + Export/Import Native Cipher buttons
        col.addView(registerMovableCard("acc_sens_presets", "Профиль наводки", createSpringAccordion(
            prefKey = "accSensPresets",
            iconGlyph = "✦",
            title = "Профиль наводки",
            subtitle = "Безопасные системные профили для всех игр",
            badgeText = null,
            defaultOpen = true
        ) { body ->
            // === ВЕРХНИЙ ТРАСТ-ИНДИКАТОР + ОЧИСТКА ТРИГГЕРОВ WARDEN + ДЕМОН (КРАСНЫЙ ТРАСТ) ===
            val topSensTrustPill = makeTrustPill(
                prefs.getString("sens_sh_mode", com.teleport.so2.p0.SensShProfiles.MODE_GREEN_SHARP) ?: com.teleport.so2.p0.SensShProfiles.MODE_GREEN_SHARP,
                readPersistedBool("tgDaemonMode", false)
            )
            sensTopTrustPillRef = topSensTrustPill
            body.addView(topSensTrustPill, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            val wardenCleanTopBtn = TextView(activity).apply {
                text = "Очистить все триггеры для Warden (Зелёный траст)"
                setTextColor(Color.rgb(120, 250, 175))
                textSize = 11.5f
                gravity = Gravity.CENTER
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
                setPadding(dp(12), dp(10), dp(12), dp(10))
                background = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = dpf(14f)
                    setColor(Color.argb(46, 48, 209, 120))
                    setStroke(dp(1), Color.argb(140, 110, 245, 168))
                }
                setOnClickListener { runWardenFullClean() }
            }
            body.addView(wardenCleanTopBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

            val daemonTopCard = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(12), dp(14), dp(12))
                background = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = dpf(18f)
                    setColor(Color.argb(66, 255, 62, 56))
                    setStroke(dp(1), Color.argb(165, 255, 105, 100))
                }
                addView(TextView(activity).apply {
                    text = "Демон · Имба Переброс (TouchRelay)"
                    setTextColor(Color.WHITE)
                    textSize = 14.5f
                    typeface = Typeface.create(activeFont(), Typeface.BOLD)
                })
                addView(makeTrustPill("daemon", true), LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(5); bottomMargin = dp(5) })
                addView(TextView(activity).apply {
                    text = "Макс. резкий переброс 1:1 через Rust TouchRelay + Godmode SH на все шутеры и приватки. Нажми чтобы вкл/выкл."
                    setTextColor(Color.argb(225, 255, 228, 226))
                    textSize = 11.2f
                })
                setOnClickListener {
                    val nextOn = !readPersistedBool("tgDaemonMode", false)
                    if (nextOn && !ensureShizukuOrRequest("запуска демона TouchRelay")) return@setOnClickListener
                    activateDaemonImbaMode(nextOn)
                    showToast(if (nextOn) "Демон TouchRelay ВКЛ · Макс. резкость (Красный траст)" else "Демон ВЫКЛ · Переход на чистый SH")
                }
            }
            body.addView(daemonTopCard, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12) })

            body.addView(createSectionEyebrow("Стиль наводки"))

            val container = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86)
                clipChildren = false
                clipToPadding = false
            }
            profileCardsContainer = container
            populateProfileCards(container, loadMergedProfiles())
            body.addView(container, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) })

            val setupHint = TextView(activity).apply {
                text = profileSetupHintText()
                setTextColor(Color.argb(225, 224, 240, 255))
                textSize = 11.5f
                setLineSpacing(dpf(2.5f), 1f)
                setPadding(dp(13), dp(10), dp(13), dp(10))
                background = GradientDrawable().apply {
                    cornerRadius = dpf(16f)
                    setColor(Color.argb(28, 100, 210, 255))
                    setStroke(dp(1), Color.argb(70, 100, 210, 255))
                }
            }
            profileSetupHintTv = setupHint
            body.addView(setupHint, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) })

            val demonHiddenWrap = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86); visibility = View.GONE }
            body.addView(demonHiddenWrap)
            demonHiddenWrap.addView(View(activity).apply { setBackgroundColor(Color.argb(38, 255, 255, 255)) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply { bottomMargin = dp(6) })

            demonHiddenWrap.addView(createSectionEyebrow("Телепорт"))

            demonHiddenWrap.addView(createSyncedToggleRow(
                "Телепорт",
                "Телепорт-флики через /dev/uinput",
                "tp_chunk_daemon_ui",
                hasUserSelectedPreset && isMainTeleportOn && isDemonPresetId(currentPresetId) && chunkDaemonEnabled,
                beforeToggle = { next ->
                    if (!isDemonPresetId(currentPresetId)) {
                        setSyncedToggleProgrammatic("tp_chunk_daemon_ui", false)
                        showSelectConfigFirstModal(false)
                        false
                    } else if (!hasUserSelectedPreset) {
                        setSyncedToggleProgrammatic("tp_chunk_daemon_ui", false)
                        showToast("Сначала выберите профиль «Телепорт»")
                        false
                    } else if (!isMainTeleportOn) {
                        setSyncedToggleProgrammatic("tp_chunk_daemon_ui", false)
                        showToast("Сначала включите движок.")
                        false
                    } else if (!next) {
                        setSyncedToggleProgrammatic("tp_chunk_daemon_ui", true)
                        showToast("Чтобы сменить режим, выберите другой профиль.")
                        false
                    } else if (!bridge.isShizukuReady()) {
                        setSyncedToggleProgrammatic("tp_chunk_daemon_ui", true)
                        showToast("Подключите Shizuku для применения сенсы")
                        animateModalShow(ensureShizukuModal())
                        false
                    } else {
                        true
                    }
                }
            ) { on ->
                chunkDaemonEnabled = on
                prefs.edit().putBoolean("tp_chunk_daemon_pref", on).commit()
                val pwrNow = chunkPowerPct
                runBg {
                    com.teleport.so2.p0.TeleportEngine.setChunkPowerPct(pwrNow)
                    com.teleport.so2.p0.TeleportEngine.setChunkDaemonEnabled(on && isDemonPresetId(currentPresetId))
                }
                showToast("Профиль активен во всех горизонтальных шутерах")
            }, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) })

            val daemonGuide = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86)
                setPadding(dp(14), dp(12), dp(14), dp(12))
                applyGlass(this, GlassKind.CARD, 18, 1f)
            }
            daemonGuide.addView(TextView(activity).apply {
                text = "Как работает профиль"
                setTextColor(theme().accentBright)
                textSize = 12.5f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(5) })
            daemonGuide.addView(TextView(activity).apply {
                text = "• Резкий телепорт-перенос прицела кусками (0 ускорения, 0 сглаживания) через Rust-демон во всех шутерах.\n• Сила отклика: 10–40% мягче · 50% стандарт · 100% максимум."
                setTextColor(Color.argb(200, 228, 238, 255))
                textSize = 11.5f
                setLineSpacing(dpf(2.5f), 1f)
            })
            demonHiddenWrap.addView(daemonGuide, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) })

            if (!prefs.getBoolean("v352_chunk_def50", false)) {
                chunkPowerPct = 50
                prefs.edit().putBoolean("v352_chunk_def50", true).putInt("tp_chunk_power_pref", 50).apply()
                com.teleport.so2.p0.TeleportEngine.setChunkPowerPct(50)
            }
            sliderValues["tp_chunk_power"] = chunkPowerPct
            val demonPowerAllowed = { isDemonPresetId(currentPresetId) && hasUserSelectedPreset && isMainTeleportOn }
            val powerRow = createProSliderRow(
                "tp_chunk_power",
                "Сила отклика",
                10, 100, 5,
                "10–40% мягче · 50% стандарт · 100% максимум",
                { "$it%" }
            ) {
                if (!demonPowerAllowed()) {
                    sliderBindings["tp_chunk_power"]?.let { b ->
                        b.seekBar.progress = ((chunkPowerPct - b.minVal) / b.step.coerceAtLeast(1)).coerceIn(0, b.seekBar.max)
                        b.pill.text = "$chunkPowerPct%"
                    }
                    return@createProSliderRow
                }
                val pwr = (sliderValues["tp_chunk_power"] ?: chunkPowerPct).coerceIn(10, 100)
                chunkPowerPct = pwr
                savePersistedInt("tp_chunk_power_pref", pwr)
                mainHandler.removeCallbacks(chunkPowerPushRunnable)
                mainHandler.postDelayed(chunkPowerPushRunnable, 120L)
            }
            demonPowerRowView = powerRow
            powerRow.alpha = if (demonPowerAllowed()) 1f else 0.50f
            powerRow.setOnClickListener {
                if (!demonPowerAllowed()) showSelectConfigFirstModal(false)
            }
            sliderBindings["tp_chunk_power"]?.seekBar?.setOnTouchListener { _, ev ->
                if (!demonPowerAllowed()) {
                    if (ev.actionMasked == MotionEvent.ACTION_DOWN) showSelectConfigFirstModal(false)
                    true
                } else {
                    false
                }
            }
            demonHiddenWrap.addView(powerRow, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) })

        // Accordion 2: #accSensSliders — Full 14-Slider Manual Config Creator & Editor
        col.addView(registerMovableCard("acc_sens_sliders", "Тонкая настройка", createSpringAccordion(
            prefKey = "accSensSliders",
            iconGlyph = "⚙",
            title = "Дополнительные параметры",
            subtitle = "Настройка фликов, точности и контроля отдачи",
            badgeText = shortProfileLabel(currentPresetId),
            defaultOpen = false,
            onBadgeCreated = { activeConfigEditorBadge = it },
            onExpandControllerReady = { opener -> openCustomAccordionAction = opener }
        ) { body ->
            val fmtDec2: (Int) -> String = { String.format(Locale.US, StrVault.m(946548270, byteArrayOf(78,83,115,77)), it / 100.0) }
            val fmtInt: (Int) -> String = { ((it).toString()) }
            val fmtPct: (Int) -> String = { (((it).toString()) + "%") }
            val fmtMs: (Int) -> String = { (((it).toString()) + StrVault.k(851876209, 1769370809, byteArrayOf(104,112))) }
            val fmtDeg: (Int) -> String = { (((it).toString()) + StrVault.d(33699, byteArrayOf(106,113))) }

            val activeHeader = TextView(activity).apply {
                text = "Активный профиль: " + shortProfileLabel(currentPresetId)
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
            val tuningScopeNote = TextView(activity).apply {
                text = editorScopeNoteText()
                setTextColor(Color.argb(160, 226, 236, 250))
                textSize = 11.5f
                setLineSpacing(dpf(1.5f), 1f)
                setPadding(dp(4), 0, dp(4), dp(8))
            }
            editorScopeNoteTv = tuningScopeNote
            body.addView(tuningScopeNote, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(2) })

            val nameBar = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(6), dp(12), dp(6))
                applyGlass(this, GlassKind.CARD, 18, 1f)
            }
            nameBar.addView(TextView(activity).apply {
                text = StrVault.k(1576159944, 1480422414, byteArrayOf(112,97,-109,-109,47,-77,-37))
                setTextColor(theme().accentBright)
                textSize = 11.5f
                tag = StrVault.x(19349, byteArrayOf(51,-79,-43,-54), byteArrayOf(25,51,-41,76,-58))
                typeface = Typeface.create(monoFont(), Typeface.BOLD)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(8) })
            val nameEt = EditText(activity).apply {
                setText(getCustomProfileDisplayName())
                hint = StrVault.m(2035151294, byteArrayOf(-114,-15,-121,6,27,-8,-64,80,-39,-45,25,22,-54,-40,28,-1,-45,-24,90,-90,-76,19,93,-5,-50,5,42,47,120,-14,-34,-108,-107,-128,20,-85,58,-50,-11,71,-15,79,125,70))
                setHintTextColor(Color.argb(130, 205, 222, 250))
                setTextColor(Color.WHITE)
                textSize = 13.5f
                background = null
                isSingleLine = true
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            }
            customConfigNameInput = nameEt
            nameBar.addView(nameEt, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            body.addView(nameBar, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) })

            val dirtyHint = TextView(activity).apply {
                textSize = 11.5f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
                setPadding(dp(4), dp(2), dp(4), dp(4))
            }
            configEditorDirtyHint = dirtyHint
            body.addView(dirtyHint, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) })

            body.addView(createSectionEyebrow("TouchInputMapper (Java + SH)"))
            val fmtTracker: (Int) -> String = { v -> when { v >= 45 -> "$v · Телепорт"; v >= 35 -> "$v · Impulse"; v >= 15 -> "$v · Int1"; else -> "$v · Raw / Плавный" } }
            val fmtPred: (Int) -> String = { v -> if (v == 0) "0.0 мс (Сухо)" else String.format(Locale.US, "%.1f мс (Переброс)", v * 0.5) }
            val fmtSf: (Int) -> String = { v -> when { v >= 150 -> "Макс (Auto-Latch)"; v >= 50 -> "Быстрый SF"; else -> "Стабильный (Сток)" } }
            val fmtOemHz: (Int) -> String = { v -> when { v >= 5 -> "480 Гц"; v >= 3 -> "360 Гц"; v >= 1 -> "240 Гц"; else -> "Сток" } }
            val fmtSlop: (Int) -> String = { v -> if (v == 0) "0 px (Срыв)" else "Сток" }
            val fmtLongPress: (Int) -> String = { "${70 + it * 10} мс" }
            val fmtMultiTap: (Int) -> String = { "${20 + it} мс" }

            // === ТРАСТ-ФАКТОР СЕНСЫ + SH-ПРОФИЛИ + ДЕМОН ===
            val savedShMode = prefs.getString("sens_sh_mode", com.teleport.so2.p0.SensShProfiles.MODE_GREEN_SHARP) ?: com.teleport.so2.p0.SensShProfiles.MODE_GREEN_SHARP
            val sensTrustIndicator = makeTrustPill(savedShMode, readPersistedBool("tgDaemonMode", false))
            sensBottomTrustPillRef = sensTrustIndicator
            body.addView(sensTrustIndicator, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            val shRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val shModes = listOf(
                Triple(com.teleport.so2.p0.SensShProfiles.MODE_GREEN_SHARP, "Резкость SH", "Зелёный"),
                Triple(com.teleport.so2.p0.SensShProfiles.MODE_GREEN_PREDICT, "Флик+Предикт", "Зелёный"),
                Triple(com.teleport.so2.p0.SensShProfiles.MODE_YELLOW_DEBUG, "Godmode SH", "Жёлтый")
            )
            shModes.forEachIndexed { idx, (modeKey, titleTxt, subTxt) ->
                val btn = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(dp(6), dp(8), dp(6), dp(8))
                    background = android.graphics.drawable.GradientDrawable().apply {
                        cornerRadius = dpf(12f)
                        setColor(Color.argb(56, 255, 255, 255))
                        setStroke(dp(1), Color.argb(90, 255, 255, 255))
                    }
                    addView(TextView(activity).apply {
                        text = titleTxt
                        setTextColor(Color.WHITE)
                        textSize = 10.5f
                        gravity = Gravity.CENTER
                        typeface = Typeface.create(activeFont(), Typeface.BOLD)
                    })
                    addView(TextView(activity).apply {
                        text = subTxt
                        setTextColor(if (modeKey.contains("yellow")) Color.rgb(255, 214, 102) else Color.rgb(110, 245, 168))
                        textSize = 9f
                        gravity = Gravity.CENTER
                    })
                    setOnClickListener {
                        if (!ensureShizukuOrRequest("применения SH-сенсы")) return@setOnClickListener
                        prefs.edit().putString("sens_sh_mode", modeKey).apply()
                        activity.getSharedPreferences("tp_ui", android.content.Context.MODE_PRIVATE).edit().putString("sens_sh_mode", modeKey).apply()
                        syncAllSensTrustPills(modeKey, readPersistedBool("tgDaemonMode", false))
                        runBg {
                            try {
                                val cmd = com.teleport.so2.p0.SensShProfiles.buildCommand(activity, modeKey)
                                TeleportEngine.execShizukuCommand(cmd)
                            } catch (_: Throwable) {}
                        }
                        showToast("Применён профиль: $titleTxt ($subTxt траст)")
                    }
                }
                shRow.addView(btn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx < shModes.lastIndex) marginEnd = dp(6)
                })
            }
            body.addView(shRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

            body.addView(createSyncedToggleRow(
                "Режим Демона (TouchRelay · Красный траст)",
                "Нативный перехват для всех шутеров и приваток. Для рейтинга SO2 выключай — останется Зелёный SH!",
                "tgDaemonMode", false,
                beforeToggle = { if (it) ensureShizukuOrRequest("запуска демона TouchRelay") else true }
            ) { on ->
                val curMode = prefs.getString("sens_sh_mode", com.teleport.so2.p0.SensShProfiles.MODE_GREEN_SHARP) ?: com.teleport.so2.p0.SensShProfiles.MODE_GREEN_SHARP
                syncAllSensTrustPills(curMode, on)
                prefs.edit().putBoolean("tgDaemonMode", on).apply()
                runBg {
                    try {
                        if (on) {
                            com.teleport.so2.p0.TouchRelayController.isUserRelayEnabled()
                            
                        } else {
                            com.teleport.so2.p0.TouchRelayController.markExplicitStopRequested()
                        }
                    } catch (_: Throwable) {}
                }
                showToast(if (on) "Демон TouchRelay включён · Красный траст" else "Демон выключен · Работает SH-сенса")
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })
            body.addView(createProSliderRow("sl_fs_chunk", "Характер ввода (Трекер / Срыв)", 0, 60, 5, "0–14: Raw/Плавный · 15–34: Int1 · 35–44: Impulse · 45+: Кусковой Телепорт.", fmtTracker) { markConfigEditorDirty() }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
            body.addView(createProSliderRow("sl_fs_predict", "Сила рывка / Переброс (InputReader)", 0, 9, 1, "0.0 мс — сухой стоп; 2.5–4.5 мс — мощный резкий переброс при переводках.", fmtPred) { markConfigEditorDirty() }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
            body.addView(createProSliderRow("sl_fs_phase_lead", "Пайплайн кадра (SurfaceFlinger)", 0, 300, 50, "Ускоряет вывод кадра без отключения тройного буфера (90/120 FPS сохраняются).", fmtSf) { markConfigEditorDirty() }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
            body.addView(createProSliderRow("sl_fs_nz", "Профиль OEM-дигитайзера", 0, 5, 1, "Игровой профиль тача под Samsung / Xiaomi / Oplus / Vivo / AOSP (240–480 Гц).", fmtOemHz) { markConfigEditorDirty() }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
            body.addView(createProSliderRow("sl_fs_dz", "Порог старта (touch_slop)", 0, 100, 50, "0 px — мгновенный срыв с первого пикселя движения пальца.", fmtSlop) { markConfigEditorDirty() }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
            body.addView(createProSliderRow("sl_fs_settle_ms", "Порог удержания (long_press)", 0, 30, 1, "Системный long_press_timeout (70–370 мс).", fmtLongPress) { markConfigEditorDirty() }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
            body.addView(createProSliderRow("sl_fs_touch_filter", "Интервал мульти-тапа", 0, 90, 5, "Системный multi_press_timeout (20–110 мс).", fmtMultiTap) { markConfigEditorDirty() }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })
            body.addView(createSyncedToggleRow("Срез фильтров касаний (AOSP + OEM)", "Применяет профиль фильтров TouchInputMapper (kalman/jumpy/coalescing/deep_press)", "tgFsAnchor", true) { markConfigEditorDirty() }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
            body.addView(createSyncedToggleRow("Игровой профиль OEM и GameMode", "Включает OEM-параметры тача и режим performance для всех установленных шутеров", "tgFsAntiTremorRecoil", true) { markConfigEditorDirty() }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12) })

            

            

            fun makeCompactEditorBtn(lbl: String, kind: GlassKind, onTap: () -> Unit): TextView = TextView(activity).apply {
                text = lbl
                setTextColor(Color.WHITE)
                textSize = 12.5f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.MARQUEE
                minimumHeight = dp(44)
                setPadding(dp(12), dp(10), dp(12), dp(10))
                applyGlass(this, kind, 999, 1f)
                setOnClickListener { onTap() }
                attachSpringPress(this, 0.95f)
            }

            // Row 1 (compact): Apply + Save as Custom
            val edRow1 = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            val applyCfgBtn = makeCompactEditorBtn("Применить", GlassKind.ACTIVE) {
                applyCurrentEditorConfigNow()
            }
            configEditorApplyBtn = applyCfgBtn
            applyCfgBtn.visibility = View.GONE
            edRow1.addView(applyCfgBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0f))
            edRow1.addView(makeCompactEditorBtn("Сохранить свой", GlassKind.ACTIVE) {
                saveAsCustomUserConfigNow()
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            body.addView(edRow1, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) })
            refreshConfigEditorApplyVisuals()

            // Row 2 (compact): Export (ONLY here!) + Reset
            val edRow2 = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            edRow2.addView(makeCompactEditorBtn("Экспорт", GlassKind.BTN_DARK) {
                if (hasPendingConfigChanges) {
                    saveCurrentEditorTuningForProfile(currentPresetId)
                    hasPendingConfigChanges = false
                    refreshConfigEditorApplyVisuals()
                }
                openConfigExportModal(currentPresetId)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) })
            edRow2.addView(makeCompactEditorBtn("Сбросить", GlassKind.BTN_DARK) {
                resetActiveProfileToDefaults()
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            body.addView(edRow2, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) })

            // Row 3 (compact): Screen Calibration + Touch Test
            val toolsRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            toolsRow.addView(makeCompactEditorBtn("Калибровка", GlassKind.BTN_DARK) { openScreenCalibOverlay() },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) })
            toolsRow.addView(makeCompactEditorBtn("Тест тача", GlassKind.BTN_DARK) { openTouchTestOverlay() },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            body.addView(toolsRow)
        }), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) })

        // Accordion 3: #accSensShelf (Другие конфиги и Полка сборок)
        col.addView(registerMovableCard("acc_sens_shelf", "Мои сборки", createSpringAccordion(
            prefKey = "accSensShelf",
            iconGlyph = "▣",
            title = "Мои сборки и коды",
            subtitle = "Сохранённые профили и обмен кодами",
            badgeText = null,
            defaultOpen = false
        ) { body ->
            // .saved-variant-row
            val savedRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(15), dp(12), dp(15), dp(12))
                applyGlass(this, GlassKind.CARD, 22, 1f)
            }
            val slotIc = TextView(activity).apply {
                text = "▣"
                gravity = Gravity.CENTER
                textSize = 15f
                setTextColor(theme().accentBright)
                applyGlass(this, GlassKind.CHIP, 12, 1f)
            }
            savedRow.addView(slotIc, LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginEnd = dp(11) })
            val slotTxt = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86) }
            slotTxt.addView(TextView(activity).apply {
                text = "Мой сохранённый конфиг"
                setTextColor(Color.WHITE)
                textSize = 14.5f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
            })
            slotTxt.addView(TextView(activity).apply {
                text = "Локальное сохранение"
                setTextColor(Color.argb(165, 226, 236, 250))
                textSize = 11.5f
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(2) })
            savedRow.addView(slotTxt, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            savedRow.addView(createCircleIconBtn("↓") { loadSavedMasterConfig(silent = false) },
                LinearLayout.LayoutParams(dp(38), dp(38)).apply { marginEnd = dp(8) })
            savedRow.addView(createCircleIconBtn("↑") { saveAllAppSettingsMaster() },
                LinearLayout.LayoutParams(dp(38), dp(38)))
            body.addView(savedRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            // .code-input-bar
            val codeBar = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(15), dp(6), dp(8), dp(6))
                applyGlass(this, GlassKind.CARD, 999, 1f)
            }
            codeBar.addView(TextView(activity).apply {
                text = "Код"
                setTextColor(theme().accentBright)
                textSize = 13f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(10) })

            val codeInp = EditText(activity).apply {
                hint = StrVault.k(1708678292, 731067689, byteArrayOf(-92,-28,-58,3,-48,-44,-52))
                setHintTextColor(Color.argb(130, 205, 222, 250))
                setTextColor(Color.WHITE)
                textSize = 14f
                background = null
                isSingleLine = true
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            }
            cloudCodeInput = codeInp
            codeBar.addView(codeInp, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            codeBar.addView(createCircleIconBtn("↓") { downloadCloudPresetNow() }, LinearLayout.LayoutParams(dp(38), dp(38)))
            body.addView(codeBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

            // Save local + Create cloud code
            val cloudBtns = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            cloudBtns.addView(createSecondaryButton(StrVault.d(29048, byteArrayOf(127,106,-21,-56,-34,47,112,123,-65,-128,80,-127,-78,-98,77,95,17,-7,51,-8,29,-107,-49,107,-94,72,-89,-80,-34,118,-81,-1,52,-38,100))) { saveAllAppSettingsMaster() },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply { marginEnd = dp(8) })
            cloudBtns.addView(createPrimaryButton("Создать код") { uploadCloudPresetNow() },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
            body.addView(cloudBtns, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

            // 2x2 .shelf-cards-grid
            shelfCardViews.clear()
            val shelfItems = listOf(
                Triple("hyper_direct", "Телепорт · Переброс", "Жёсткий срыв · 480 Гц"),
                Triple("derganniy", "Дёрганный · Резкий", "Impulse · Флики"),
                Triple("spray_ctrl", "Спрей · Контроль", "Int1 · Ровный зажим"),
                Triple("ios_smooth", "Плавный · iOS", "One-Euro · Мягкий")
            )
            for (r in 0 until 2) {
                val gRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
                for (c in 0 until 2) {
                    val (pid, title, sub) = shelfItems[r * 2 + c]
                    val scard = LinearLayout(activity).apply {
                        orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86)
                        minimumHeight = dp(88)
                        setPadding(dp(13), dp(13), dp(13), dp(13))
                        applyGlass(this, if (currentPresetId == pid) GlassKind.ACTIVE else GlassKind.CARD, 22, 1f)
                        setOnClickListener { selectTeleportPreset(pid, silent = false) }
                    }
                    scard.addView(TextView(activity).apply {
                        text = title
                        setTextColor(Color.WHITE)
                        textSize = 13.5f
                        typeface = Typeface.create(activeFont(), Typeface.BOLD)
                    })
                    scard.addView(TextView(activity).apply {
                        text = sub
                        setTextColor(Color.argb(170, 226, 236, 250))
                        textSize = 11.5f
                    }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = dp(3) })
                    scard.addView(TextView(activity).apply {
                        text = "Выбрать"
                        setTextColor(Color.WHITE)
                        textSize = 12f
                        typeface = Typeface.create(activeFont(), Typeface.BOLD)
                    }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
                    attachSpringPress(scard, 0.96f)
                    shelfCardViews[(((pid).toString()) + "_" + ((r).toString()) + ((c).toString()))] = scard
                    gRow.addView(scard, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                        if (c == 0) marginEnd = dp(9)
                    })
                }
                body.addView(gRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    if (r == 0) bottomMargin = dp(9)
                })
            }
        }), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) })

        // Accordion 5: #accCrosshair (EXACT 1:1 preview stage + day/night + zoom + 9 colors + 4 shapes + 2 subtoggles + 5 sliders)
        col.addView(registerMovableCard("acc_crosshair", "Прицел", createSpringAccordion(
            prefKey = "accCrosshair",
            iconGlyph = "⌖",
            title = "Прицел",
            subtitle = "Форма, цвет и точная подгонка лучей",
            badgeText = if (chEnabled) "Вкл" else "Выкл",
            defaultOpen = false,
            onBadgeCreated = { crosshairStateChip = it }
        ) { body ->
            body.addView(createSyncedToggleRow(
                "Прицел поверх игры",
                "Отображается поверх игре без потери FPS",
                "ch_enabled", chEnabled
            ) { on ->
                chEnabled = on
                crosshairStateChip?.text = if (on) "Вкл" else "Выкл"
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

            val moonBtn = createCircleIconBtn(StrVault.m(649025232, byteArrayOf(-47,-15,66,69)), 32) {
                previewDayMode = !previewDayMode
                savePersistedBool(StrVault.k(1133947086, 2100628668, byteArrayOf(-122,-78,123,-59,41,73,97,-55,48,-43,-45)), previewDayMode)
                persistMasterConfigSilent()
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
                text = (StrVault.m(2035823629, byteArrayOf(12,81)) + ((sliderValues[StrVault.k(90746854, 1525103258, byteArrayOf(-94,-34,69,89,112,-74,-9,77,-124))] ?: 8).toString()) + StrVault.d(43505, byteArrayOf(-32,-52,-26,68)) + ((sliderValues[StrVault.k(1746127399, 2538624, byteArrayOf(-25,5,31,114,-35,16,93,-101,-22,-107,-126))] ?: 3).toString()) + StrVault.m(110393887, byteArrayOf(71,-14,-30)))
                setTextColor(Color.argb(200, 232, 242, 255))
                textSize = 11f
                tag = StrVault.m(1762541206, byteArrayOf(90,-11,126,-98,-116,109,-128,8,22))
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
            listOf(StrVault.k(1678726628, 1490495274, byteArrayOf(-10,31,-76)) to 1f, StrVault.m(2010409686, byteArrayOf(-113,-53,-125)) to 2f, StrVault.m(649404043, byteArrayOf(10,78,119)) to 3.5f).forEachIndexed { idx, (lbl, z) ->
                val zb = TextView(activity).apply {
                    text = lbl
                    setTextColor(Color.WHITE)
                    textSize = 10.5f
                    typeface = Typeface.create(activeFont(), Typeface.BOLD)
                    setPadding(dp(8), dp(4), dp(8), dp(4))
                    applyGlass(this, GlassKind.CHIP, 999, 1f)
                    setOnClickListener {
                        previewZoomFactor = z
                        savePersistedFloat(StrVault.k(735294368, 2062341060, byteArrayOf(-61,71,-83,38,21,80,-29)), z)
                        persistMasterConfigSilent()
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
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86)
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
                tag = StrVault.x(39667, byteArrayOf(-24,-22,-115,22), byteArrayOf(7,30,-80,31,42))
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
            val paletteHexes = listOf(StrVault.m(1937989711, byteArrayOf(53,-77,95,-117,82,10,-79)), StrVault.k(62268934, 1711036050, byteArrayOf(75,-121,-104,7,-33,5,77)), StrVault.x(42739, byteArrayOf(-96,82,78), byteArrayOf(84,-12,-106,28)), StrVault.m(1755171534, byteArrayOf(90,-69,16,57,-80,60,68)), StrVault.k(82286882, 1961201038, byteArrayOf(96,118,-11,6,115,-30,-31)), StrVault.x(49336, byteArrayOf(2,105,-8), byteArrayOf(70,37,-72,-27)), StrVault.m(1917691661, byteArrayOf(-79,-126,-106,88,-119,101,-71)), StrVault.k(40857335, 582760956, byteArrayOf(51,-17,71,89,-70,-33,-76)))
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
                text = StrVault.x(35207, byteArrayOf(42,-63), byteArrayOf(127,-23))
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
                Triple(StrVault.m(881300680, byteArrayOf(-11,-83,-124,39,120)), "✚", "Крест"),
                Triple(StrVault.m(1828291014, byteArrayOf(-54,82,126)), "•", "Точка"),
                Triple(StrVault.k(2112106297, 248173952, byteArrayOf(-84,-35,60,-107,118,-108)), StrVault.m(1707510682, byteArrayOf(-77,106,31)), "Т-образ"),
                Triple(StrVault.m(370660631, byteArrayOf(-98,-28,-58,99,35,59,-125)), StrVault.k(474495901, 1862516717, byteArrayOf(-17,32,57,3,-82,48)), "Уголки")
            )
            shapes.forEachIndexed { idx, (key, glyph, lbl) ->
                val tile = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
               gravity = Gravity.CENTER
                     gravity = Gravity.CENTER
                minimumHeight = dp(86)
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
                tile.addView(ic, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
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

            // Restored extra/custom shapes (overlay engine supports them; UI had lost them)
            val shapeRow2 = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            val extraShapes = listOf(
                Triple(StrVault.d(7777, byteArrayOf(-98,-6,-88,-98,-92,122)), "○", "Круг"),
                Triple(StrVault.d(7777, byteArrayOf(-98,-6,-88,-98,-92,122,53,58,10)), "◉", "Круг·точка"),
                Triple(StrVault.d(7777, byteArrayOf(27,-16,118)), "□", "Квадрат"),
                Triple(StrVault.d(7777, byteArrayOf(-98,127,-25,-1,110,-100,-61)), "⌄", "Шеврон"),
                Triple(StrVault.d(7777, byteArrayOf(-107)), "✕", "X"),
                Triple(StrVault.d(7777, byteArrayOf(-98,1,-119,78,-13,-9,70,-111)), "⊕", "Кастом"),
                Triple(StrVault.d(7777, byteArrayOf(-98,-66,45,-31,55,-110,108)), "♂", "Фигура")
            )
            extraShapes.forEachIndexed { idx, (key, glyph, lbl) ->
                val tile = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
               gravity = Gravity.CENTER
                     gravity = Gravity.CENTER
                minimumHeight = dp(86)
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
                tile.addView(ic, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                tile.addView(TextView(activity).apply {
                    text = lbl
                    setTextColor(Color.WHITE)
                    textSize = 10.5f
                    typeface = Typeface.create(activeFont(), Typeface.BOLD)
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4) })
                attachSpringPress(tile, 0.94f)
                chShapeTiles[key] = tile
                shapeRow2.addView(tile, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx < extraShapes.lastIndex) marginEnd = dp(8)
                })
            }
            body.addView(shapeRow2, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

            // .ch-subtoggle-grid-2
            val subRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            fun makeSubBox(title: String, chipLbl: String, modeKey: String): LinearLayout {
                val box = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86)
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
            val sb1 = makeSubBox("Только лучи", "Без точки", StrVault.x(11815, byteArrayOf(78,-125), byteArrayOf(80,-74,1)))
            val sb2 = makeSubBox("Лучи и точка", "Комбо", StrVault.m(590725460, byteArrayOf(-109,-79,117,-94,-33,40,-62,-66)))
            subBoxCrossLines = sb1
            subBoxCenterDot = sb2
            subRow.addView(sb1, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) })
            subRow.addView(sb2, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            body.addView(subRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

            // 5 Crosshair sliders
            val onChChange: (Int) -> Unit = { syncCrosshairConfig(silent = false) }
            body.addView(createProSliderRow(StrVault.k(996035469, 986864738, byteArrayOf(66,32,-14,112,-69,-66,-5,-97,107)), StrVault.d(30121, byteArrayOf(127,90,-23,11,-103,-62,-79,-47,15,-97,-100,-113,80,-56,94,74,52,6,20,-12,58,93,-114)), 2, 22, 1, onUserChange = onChChange),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
            body.addView(createProSliderRow(StrVault.x(23219, byteArrayOf(78,-91,-56,-14,56), byteArrayOf(92,8,-128,-46,127,17)), StrVault.d(30158, byteArrayOf(107,96,-48,-117,55,-104,2,94,-7,68,89,82,36,-108,10,-97,115,114,-9,-123,119,-97,-70,73,-10)), 1, 10, 1, onUserChange = onChChange),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
            body.addView(createProSliderRow(StrVault.m(1213388509, byteArrayOf(-100,-81,30,100,73,-81,64,-83,41)), StrVault.d(30195, byteArrayOf(30,-114,85,-115,-81,98,-29,-121,40,-103,-45,71,-85,-64,-128,-29,-52,-108,4,114,-54,-74,-61,77,-93,102)), 0, 14, 1, onUserChange = onChChange),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
            body.addView(createProSliderRow(StrVault.k(643530391, 1383831604, byteArrayOf(-61,-3,-26,-21,-30,36,-91,-89,-97)), StrVault.d(30232, byteArrayOf(38,-119,-37,85,-100,-3,-16,-96,-22,42,-60,-94,87,-45,89,-42,123,-73,90,86,-44,-20,-112,28,-82,-58,-69,42,46,-5,-101,28,41,-12,91,54,31,25,-22,-30,-107,86,-105,-102,34,-46)), 1, 10, 1, onUserChange = onChChange),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
            body.addView(createProSliderRow(StrVault.x(39804, byteArrayOf(125,82,-90,53), byteArrayOf(-102,43,75,86)), StrVault.d(30269, byteArrayOf(-101,-85,13,117,90,-110,-77,56,-19,-123,-17,79,-110,-31,88,-127,39,-101,-12,-7,-29,-104,76,-74,62,-23,106,-126,27,-80,-117,35,-72,-86,8,-59,93,-56,-104,109,111,84,-25)), 20, 100, 1, formatter = { (((it).toString()) + "%") }, onUserChange = onChChange),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            body.addView(createSyncedToggleRow(
                StrVault.d(30306, byteArrayOf(-49,57,41,126,43,27,34,-123,76,104,-21,37,-114,63,-124,8,111,117,-61,116,32,-113,-33,-46,-110,40,-127,-74,-125,-99,15,-83,-13,52,-96,-26,107,42,-111,53,-115,-5,-71,45,92,100)),
                StrVault.d(30343, byteArrayOf(27,-83,-22,-14,101,-22,-18,-47,88,63,-8,127,53,-35,-54,10,0,-10,-54,-38,60,79,-54,-74,-117,-44,-76,-1,-117,116,88,51,-59,-19,-44,64,63,75,-47,-85,125,-66,122,16,105,-40,19,16,100,8,11,-107,37,84,19,-11,72,-90,111,114,2,-101,-86,65,59,16,50,22,52,-79,-116,56,-113,58,12,95,-70,-2,22,37,10,-7,22,-68,-118,-122,11,19,-78,-30)),
                StrVault.m(721034928, byteArrayOf(56,-47,52,122,-106,19,125,11,-59,-47)), chOutline
            ) {
                chOutline = it
                syncCrosshairConfig(silent = false)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12) })

            body.addView(createPrimaryButton("Сохранить настройки прицела") {
                saveAllAppSettingsMaster()
            })

            refreshCrosshairUiState()
        }), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) })

        return col
    }

    // =========================================================================
    // TAB 1: #tabScreen (ЭКРАН «T» — EXACT 9 RATIOS + PREVIEW + 6 PIXEL TILES)
    // =========================================================================
    private fun buildScreenTab(): LinearLayout {
        val col = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86) }

        col.addView(registerMovableCard("acc_stretch", "Растяг экрана", createSpringAccordion(
            prefKey = "accScreenStretch",
            iconGlyph = "◫",
            title = "Растяг экрана",
            subtitle = "Безопасные форматы 4:3–21:9 · автосброс при блокировке",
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
                applyGlass(this, GlassKind.CARD, 999, 1f)
            }
            val ratioChoices = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86) }
            fun addRatioRow(items: List<Triple<String, String, String>>, bottomMb: Int) {
                val rRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
                items.forEachIndexed { idx, (key, title, sub) ->
                    val pill = LinearLayout(activity).apply {
                        orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86)
                        gravity = Gravity.CENTER
                        setPadding(dp(2), dp(12), dp(2), dp(12))
                        setOnClickListener { selectRatioPill(key, silent = false) }
                    }
                    pill.addView(TextView(activity).apply {
                        text = title
                        setTextColor(Color.WHITE)
                        textSize = 12f
                        tag = StrVault.m(2068958302, byteArrayOf(17,57,44,-78,33,31,-98,-113,64))
                        typeface = Typeface.create(monoFont(), Typeface.BOLD)
                    })
                    pill.addView(TextView(activity).apply {
                        text = sub
                        setTextColor(Color.argb(165, 226, 236, 250))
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
                Triple(StrVault.k(34109284, 1585757726, byteArrayOf(35,14,-113)), StrVault.m(31246278, byteArrayOf(-98,97,-120)), StrVault.m(317817242, byteArrayOf(21,-92,-100,-60,116,105,5,66,-102,-52,-65,-38,112,89,45,120,-18,-123,-13,75,-27,23,-97,104))),
                Triple(StrVault.k(1415346208, 649426669, byteArrayOf(63,-35,118,-2,97,-3,-38,57)), StrVault.m(1877859380, byteArrayOf(6,110,107)), StrVault.m(2133198913, byteArrayOf(34,25,-60,113,102,-4,86,64,37,13,-35,120,-108,-124,67,-81,26,92,121,-96))),
                Triple(StrVault.k(1362240496, 874195959, byteArrayOf(40,60,56)), StrVault.m(430291340, byteArrayOf(25,8,126)), StrVault.m(1105982361, byteArrayOf(42,-49,32,68,-58,62,-19,74,75,-98,17,-19,-61,-78,-94,-79,17,119,-85,-41))),
                Triple(StrVault.k(1972698683, 1233626761, byteArrayOf(65,24,-81,74,117)), StrVault.x(47057, byteArrayOf(51,-118), byteArrayOf(70,-81,-86)), StrVault.m(1781277686, byteArrayOf(18,52,97,80,-29,29,-62,6,-86,99,98,-112,-74,55))),
                Triple(StrVault.k(2016146176, 360004997, byteArrayOf(-55,-26,123)), StrVault.m(1493190947, byteArrayOf(47,-90,-108)), StrVault.m(438611735, byteArrayOf(-83,-120,-97,-86,47,-62,16,116,-65,17,92,60,-88,-100))),
                Triple(StrVault.k(1467147047, 287837260, byteArrayOf(45,54,-15)), StrVault.m(102447432, byteArrayOf(59,34,27)), StrVault.m(1107183075, byteArrayOf(-28,112,-33,76,-53,-82,77,-86,-37,-90,1,-40,-106,61,102,47,-4,-92,-49,5,76,-55,92,40,-122,-111,58,-9,16,17,-103,-19))),
                Triple(StrVault.k(1832997208, 330839006, byteArrayOf(-17,82,-122,74)), StrVault.x(39935, byteArrayOf(50,-10), byteArrayOf(-100,118)), StrVault.m(349764566, byteArrayOf(5,-39,47,-55,9,-43,48,56,45,-3,-117,58,-30,-49,-71,-52,-39,-79,98,-44,-61,6,-42,69,-19,30,94,-109,-120,-50))),
                Triple(StrVault.k(2067158313, 1428189225, byteArrayOf(-82,-99,80,-38)), StrVault.x(43316, byteArrayOf(93,-19), byteArrayOf(-124,-106)), StrVault.m(1030724668, byteArrayOf(98,-77,1,-6,-53,48,89,-95,-61,-40,-54,-68,60,44,-116,-16,-34,73,-61,27,-117,-87,-109,-77,-107,-36)))
            )
            val shrinkChoices = listOf(
                Triple(StrVault.k(1040628756, 601749009, byteArrayOf(44,-49,40,111,-28,-52,123,96,51)), StrVault.m(2017598922, byteArrayOf(63,48,-61)), StrVault.m(907483554, byteArrayOf(32,68,-65,-65,66,17,85,-86,74,79,23,71))),
                Triple(StrVault.k(1922283006, 818562982, byteArrayOf(-57,21,-4,29,106,78,-24,-103,40)), StrVault.m(800225336, byteArrayOf(62,-93,-109)), StrVault.m(1265606921, byteArrayOf(34,-17,-73,-61,73,61,84,109,67,66,-13,71))),
                Triple(StrVault.k(2121456980, 706398055, byteArrayOf(-116,42,14,56,79,91,31,-38,-92)), StrVault.m(1343907251, byteArrayOf(-20,77,-4)), StrVault.m(1061538441, byteArrayOf(-79,-52,22,-53,-32,-45,43,-76,116,44,0,50,46,-76))),
                Triple(StrVault.k(1090468009, 77061783, byteArrayOf(-110,-65,-38,93,125,44,61,-84,20)), StrVault.m(1021598770, byteArrayOf(80,-17,5)), StrVault.m(1358623235, byteArrayOf(15,10,-78,16,-113,-85,-11,-125,-101,121,-56,41,-114,-111))),
                Triple(StrVault.k(1393157400, 1767774356, byteArrayOf(114,-113,-25,117,-22,-13,22,-62,68)), StrVault.m(870477591, byteArrayOf(114,-1,22)), StrVault.m(218493672, byteArrayOf(127,-74,45,57,-2,-105,14,84))),
                Triple(StrVault.k(795322220, 1165834650, byteArrayOf(14,40,90,-17,107,12,-107,-75,-98)), StrVault.m(371093726, byteArrayOf(-75,111,-46)), "Максимум")
            )
            fun renderRatioChoices(shrink: Boolean) {
                ratioChoices.removeAllViews()
                ratioPillViews.clear()
                val choices = if (shrink) shrinkChoices else stretchChoices
                choices.chunked(3).forEachIndexed { idx, row -> addRatioRow(row, if (idx == choices.chunked(3).lastIndex) 0 else 8) }
                val preferred = if (shrink) StrVault.k(446177355, 1176158237, byteArrayOf(108,-56,14,-87,-43,-4,61,106,-80)) else StrVault.m(2133895775, byteArrayOf(-72,34,87))
                val target = if (choices.any { it.first == currentStretchRatio }) currentStretchRatio else preferred
                selectRatioPill(target, silent = true)
            }
            fun styleRatioTab(view: TextView, active: Boolean) {
                view.setTextColor(if (active) Color.WHITE else Color.argb(190, 220, 232, 248))
                view.textSize = 13f
                view.gravity = Gravity.CENTER
                view.setPadding(dp(8), dp(11), dp(8), dp(11))
                applyGlass(view, if (active) GlassKind.ACTIVE else GlassKind.CARD, 999, 1f)
            }
            val stretchTab = TextView(activity).apply { text = "Растяги" }
            val shrinkTab = TextView(activity).apply { text = "Стяги" }
            fun showRatioTab(shrink: Boolean, userTap: Boolean = false) {
                ratioTabIsShrink = shrink
                styleRatioTab(stretchTab, !shrink)
                styleRatioTab(shrinkTab, shrink)
                renderRatioChoices(shrink)
                if (userTap) {
                    savePersistedBool(StrVault.x(13225, byteArrayOf(42,-92,67,46,-88,-29,-68,-17), byteArrayOf(74,-110,8,-65,47,76,115,107)), shrink)
                    savePersistedStr(StrVault.m(765189247, byteArrayOf(26,-76,64,-60,1,-88,-71,87,118,-115,70,-25,112)), currentStretchRatio)
                    persistMasterConfigSilent()
                }
            }
            stretchTab.setOnClickListener { showRatioTab(false, userTap = true) }
            shrinkTab.setOnClickListener { showRatioTab(true, userTap = true) }
            ratioTabs.addView(stretchTab, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) })
            ratioTabs.addView(shrinkTab, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            body.addView(ratioTabs, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })
            body.addView(ratioChoices, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
            body.addView(TextView(activity).apply {
                text = "Выберите формат и нажмите кнопку T в игре, чтобы применить его. Повторное нажатие вернёт исходный режим."
                setTextColor(Color.argb(170, 226, 236, 250))
                textSize = 11.5f
                setLineSpacing(dp(2).toFloat(), 1f)
                setPadding(dp(14), dp(11), dp(14), dp(11))
                applyGlass(this, GlassKind.CARD, 16, 1f)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12) })
            showRatioTab(ratioTabIsShrink || currentStretchRatio.startsWith(StrVault.x(45635, byteArrayOf(-30,-21,-90), byteArrayOf(51,34,-14,74))), userTap = false)

            val stStatusTv = TextView(activity).apply {
                text = "Проверка доступности…"
                setTextColor(Color.argb(205, 200, 226, 255))
                textSize = 11.5f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
                setPadding(dp(15), dp(11), dp(15), dp(11))
                applyGlass(this, GlassKind.CARD, 16, 1f)
                setOnClickListener {
                    showToast(StrVault.k(1527006989, 119228869, byteArrayOf(107,50,-49,27,73,-74,-62,-18,94,85,-5,-114,-94,84,90,104,8,40,-113,-52,68,16,111,-55,44,-106,-26,-45,-124,-27,27,-30,55,37,60,-35,-44,42,-113,114,-82,39,73,51,-107,20)))
                    refreshAllCapabilities(forceRefresh = true, notifyUser = true)
                }
            }
            stretchStatusTv = stStatusTv
            body.addView(stStatusTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            val launchBtn = createPrimaryButton("Запустить кнопку T · $currentStretchRatio") {
                runBg {
                    val caps = fetchDeviceCapsSync(forceRefresh = !deviceCaps.probed || !deviceCaps.stretchAvailable)
                    mainHandler.post {
                        if (destroyed) return@post
                        applyCapabilitiesToUi(caps)
                        if (!caps.stretchAvailable) {
                            showToast(("Недоступно: " + ((caps.wmReason.ifBlank { StrVault.d(57082, byteArrayOf(-52,59,-5,123,-117,21,93,90,-96,-27,63,102,89,17,8,-54,-100,127,-88,24,104,99,-60,40,-31,24,119,94,-71,-64,89,16,38,47,-37,17,119,-102,83,15,-86,83,-89,79,-34,-123,36,-58,93,38,122,-24,-54,-84,39,-1,-35,-97,-60,50,108,-102,-63,-114,74,17,-18,98,5,72,-99,108,-48,-68,-64,62,-68,-77,-120,-107,-98)) }).toString())))
                            return@post
                        }
                        val res = bridge.activateStretchFloatingButton(currentStretchRatio)
                        when {
                            res.startsWith(StrVault.k(277995063, 750591087, byteArrayOf(77,94,-41,25,-111,-9,-61,-67,73,41,50,76))) -> showToast(("Недоступно: " + ((res.substringAfter(StrVault.x(58617, byteArrayOf(90,-60,18,69,118,-55), byteArrayOf(-26,54,3,85,22,-29)), StrVault.x(38961, byteArrayOf(-12,-19,-3,110,1,12,24,102,-120,8,-12,-63,44,57,8,46), byteArrayOf(107,-86,99,19,-59,57,-113,-46,-27,-87,-45,-102,93,-38,84,-104,-90)))).toString())))
                            res == StrVault.m(392420466, byteArrayOf(-90,68,37,126,-6,34,-37,-38,77,-75,78,-120,-113,-62,-19)) -> showToast(StrVault.d(62766, byteArrayOf(33,94,-46,73,115,-37,116,55,123,127,-27,-114,-108,-43,67,39,9,108,-73,-82,-3,78,12,104,-39,33,-69,-89,-23,74,11,-14,-101,-30,112,-45,-32,120,10,-96,71,-14,-87,57,-100,-70,113,-117,-1,109,-69,-2,51,-28,35,43,53,-29,57,48,-122,-109,-59,-23,-106,-89,-17,3,17,121,-33,2,-20,-18)))
                            res == StrVault.k(704029680, 65910745, byteArrayOf(-109,-122,95,-21,-74,82,76,45,-65)) -> showToast(StrVault.d(5104, byteArrayOf(-122,91,127,-121,102,56,-25,82,37,45,65,-68,-8,-74,74,26,73,-89,-49,-117,36,89,-105,-114,-94,-69,15,28,-127,-75,120,-34,37,-49,-120,95,17,33,96,54,88,-77,38,82,-94,62)))
                            res == StrVault.x(10506, byteArrayOf(-10,-126,20,-98,-43), byteArrayOf(-28,113,-32,-94,126,6)) -> { /* NetGate already showed toast */ }
                            else -> showToast((StrVault.d(11982, byteArrayOf(-128,107,103,-109,112,-80,50,-49,-10,-99,28,4,-95,73,54,8,-45,10,-118,-50)) + ((currentStretchRatio).toString()) + StrVault.m(366360025, byteArrayOf(-115,118,-73,62,-60,50,105,-2,34,76,95,94,-38,103,-18,-47,-26,44))))
                        }
                    }
                }
            }
            stretchBtnLabel = launchBtn
            body.addView(launchBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            body.addView(createSecondaryButton("Вернуть родное разрешение") {
                if (!refreshShizukuIndicator()) { requestAndRecheckShizuku(); return@createSecondaryButton }
                bridge.resetResolution()
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

            val whRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(13), dp(16), dp(13))
                applyGlass(this, GlassKind.CARD, 22, 1f)
            }
            val whCol = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86) }
            whCol.addView(TextView(activity).apply {
                text = "Синхронизация под растяг"
                setTextColor(Color.WHITE)
                textSize = 14.5f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
            })
            val whSub = TextView(activity).apply {
                text = "Подстраивает движение прицела под формат экрана"
                setTextColor(Color.argb(165, 226, 236, 250))
                textSize = 12f
            }
            wideHitboxSubTv = whSub
            whCol.addView(whSub, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(2) })
            whRow.addView(whCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val whInit = readPersistedBool(StrVault.m(965666855, byteArrayOf(-104,60,40,-100,115,17,15,-62,54,87,83,-44)), false)
            val (whTrack, whRender) = createGlassSwitchPill(whInit, 48, 28)
            wideHitboxToggleRender = whRender
            syncedSwitchRenderers.getOrPut(StrVault.k(38600490, 216142590, byteArrayOf(73,-17,21,-75,-6,-80,47,13,-50,-96,-17,-6))) { ArrayList() }.add(whRender)
            whRow.addView(whTrack, LinearLayout.LayoutParams(dp(48), dp(28)).apply { marginStart = dp(12) })
            wideHitboxRowView = whRow
            attachSpringPress(whRow, 0.98f)
            whRow.setOnClickListener {
                val next = !readPersistedBool(StrVault.x(64168, byteArrayOf(-52,34,0,20,-46,67), byteArrayOf(-39,119,-120,-43,-67,-29)), false)
                if (!next) {
                    savePersistedBool(StrVault.m(1699303038, byteArrayOf(-127,77,12,43,106,-101,41,107,-19,-101,-83,-27)), false)
                    whRender(false, true)
                    bridge.setWideHitboxMode(false, currentStretchRatio)
                    persistMasterConfigSilent()
                    showToast("Синхронизация под растяг выключена")
                    return@setOnClickListener
                }
                runBg {
                    val caps = fetchDeviceCapsSync(forceRefresh = !deviceCaps.probed || !deviceCaps.stretchAvailable)
                    mainHandler.post {
                        if (destroyed) return@post
                        applyCapabilitiesToUi(caps)
                        if (!caps.stretchAvailable) {
                            savePersistedBool(StrVault.k(187302891, 147345176, byteArrayOf(-27,18,56,48,-108,19,-83,-24,-65,33,-40,50)), false)
                            whRender(false, false)
                            showToast(("Недоступно: " + ((caps.wmReason.ifBlank { StrVault.x(17303, byteArrayOf(74,-44,124,46,97,8,38,53,-10,101,5,-83,18,36,-117,115,48,-47,-113,-128,-25,20,-99), byteArrayOf(-12,-13,-50,47,-34,76,127,8,-128,-54,-14,15,-119,-5,80,100,121,122,-82,89,-113,-33,-93)) }).toString())))
                            return@post
                        }
                        val res = bridge.setWideHitboxMode(true, currentStretchRatio)
                        if (res.startsWith(StrVault.m(2122857924, byteArrayOf(-60,57,-82,29,58,105,3,51,-18,-2,-115,-10))) || res == StrVault.k(1372552317, 2082396205, byteArrayOf(-17,36,16,21,-110,52,-46,-27,-22)) || res == StrVault.x(2612, byteArrayOf(120,-77,-111,44,-96), byteArrayOf(-106,56,-68,4,119,-103))) {
                            savePersistedBool(StrVault.m(1058795975, byteArrayOf(75,49,123,-74,124,72,127,62,36,84,-47,55)), false)
                            whRender(false, false)
                            if (res.startsWith(StrVault.d(60997, byteArrayOf(98,-89,109,119,-109,-46,18,-29,102,86,9,116)))) showToast(("Недоступно: " + ((res.substringAfter(StrVault.d(48177, byteArrayOf(-12,37,-45,20,2,125,-18,-76,110,-116,2,117)))).toString())))
                            return@post
                        }
                        savePersistedBool(StrVault.m(1569771461, byteArrayOf(84,-84,78,121,-87,77,4,-114,-30,45,77,75)), true)
                        whRender(true, true)
                        persistMasterConfigSilent()
                        showToast("Синхронизация под растяг включена")
                    }
                }
            }
            whRow.visibility = View.GONE
            body.addView(whRow)
            selectRatioPill(currentStretchRatio, silent = true)
        }), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) })


        // === v197: МЫЛЬНАЯ ГРАФИКА PRO (ANGLE + Vulkan LOD-Bias + Game Mode Downscale) ===
        col.addView(registerMovableCard("acc_gfx_potato", "Графика и текстуры", createSpringAccordion(
            prefKey = "accScreenBlurryGfx",
            iconGlyph = "◈",
            title = "Графика и текстуры",
            subtitle = "Детализация текстур и масштаб рендера",
            badgeText = formatBlurryGfxBadge(),
            defaultOpen = true,
            onBadgeCreated = { blurryGfxBadge = it }
        ) { body ->
            val pvWrap = FrameLayout(activity).apply {
                applyGlass(this, GlassKind.PREVIEW_BOX, 22, 1f)
            }
            val bPrev = BlurryGfxPreviewView(activity, theme()).apply {
                updatePreview(blurryGfxEnabled, blurryGfxLevel, blurryGfxRenderScale, blackSkyEnabled, plasticineMode)
            }
            blurryGfxPreview = bPrev
            pvWrap.addView(bPrev, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            ))
            body.addView(pvWrap, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(136)
            ).apply { bottomMargin = dp(10) })
            val diagBox = TextView(activity).apply {
                text = "Проверка графических модулей…"
                setTextColor(Color.argb(205, 200, 226, 255))
                textSize = 11f
                // non-mono for readable diagnostic status
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
                setPadding(dp(15), dp(11), dp(15), dp(11))
                applyGlass(this, GlassKind.CARD, 16, 1f)
                setOnClickListener { showToast(StrVault.k(2050578844, 917449389, byteArrayOf(-62,-18,-13,45,-113,-77,105,-43,-117,78,8,-119,-9,28,-9,86,-88,94,19,33,105,82,-61,58,48,-47,25,54,-101,-81,-63,-6,9,15,116,13,-43,83,-38,-6,15,-61,43,96,1,-94))); refreshGraphicsSupportDiagnostics(notifyUser = true) }
            }
            gfxSupportDiagTv = diagBox
            attachSpringPress(diagBox, 0.98f)
            body.addView(diagBox, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) })
            refreshGraphicsSupportDiagnostics()


            val toggleRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(13), dp(16), dp(13))
                applyGlass(this, GlassKind.CARD, 22, 1f)
            }
            val tgCol = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86) }
            tgCol.addView(TextView(activity).apply {
                text = "Упрощённая графика"
                setTextColor(Color.WHITE)
                textSize = 14.5f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.MARQUEE
            })
            val stTv = TextView(activity).apply {
                text = formatBlurryGfxStatusLine()
                setTextColor(Color.argb(170, 226, 236, 250))
                textSize = 11.5f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.MARQUEE
            }
            blurryGfxStatusTv = stTv
            tgCol.addView(stTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(2) })
            toggleRow.addView(tgCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val (bTrack, bRender) = createGlassSwitchPill(blurryGfxEnabled, 52, 30)
            blurryGfxToggleRender = bRender
            toggleRow.addView(bTrack, LinearLayout.LayoutParams(dp(52), dp(30)).apply { marginStart = dp(12) })
            blurryToggleRowView = toggleRow
            toggleRow.setOnClickListener { applyBlurryGraphicsFromUi(!blurryGfxEnabled) }
            attachSpringPress(toggleRow, 0.98f)
            body.addView(toggleRow, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) })
            // v293 Full-Width Any-App Potato Selector (Black Sky removed) + Full-Width 2-Column Blurred Dropdown!
            blackSkyRowView = null
            blackSkyStatusTv = null
            blackSkyToggleRender = null

            val appPickerBtn = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(58)
                setPadding(dp(15), dp(11), dp(13), dp(11))
                applyGlass(this, GlassKind.CARD, 22, 1f)
            }
            val appIconIv = ImageView(activity).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                LiquidGlassCatalog.clipRounded(this, dpf(8f))
            }
            blurryAppPickerIconIv = appIconIv
            appPickerBtn.addView(appIconIv, LinearLayout.LayoutParams(dp(32), dp(32)).apply { marginEnd = dp(10) })

            val appTxtCol = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86) }
            appTxtCol.addView(TextView(activity).apply {
                text = "Приложение"
                setTextColor(Color.argb(165, 226, 236, 250))
                textSize = 11f
                maxLines = 1
            })
            val appNameTv = TextView(activity).apply {
                text = blurryTargetLabel
                setTextColor(Color.WHITE)
                textSize = 14.5f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.MARQUEE
            }
            blurryAppPickerLabelTv = appNameTv
            appTxtCol.addView(appNameTv)
            appPickerBtn.addView(appTxtCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) })

            val appChevTv = TextView(activity).apply {
                text = StrVault.x(31882, byteArrayOf(120,80,95))
                setTextColor(Color.argb(235, 255, 255, 255))
                textSize = 14f
                gravity = Gravity.CENTER
                applyGlass(this, GlassKind.BTN_DARK, 999, 1f)
                rotation = if (blurryAppDropdownOpen) 180f else 0f
            }
            blurryAppPickerChevronTv = appChevTv
            appPickerBtn.addView(appChevTv, LinearLayout.LayoutParams(dp(28), dp(28)))
            blurryAppPickerBtnView = appPickerBtn
            appPickerBtn.setOnClickListener { toggleBlurryAppDropdown() }
            attachSpringPress(appPickerBtn, 0.98f)
            refreshBlurryTargetIconAsync()

            body.addView(appPickerBtn, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) })

            // v293 Full-Width Blurred Scrollable 2-Column App Dropdown directly under the full-width button!
            val ddOuterRow = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86)
                visibility = View.GONE
                clipChildren = true
                clipToPadding = true
                pivotY = 0f
            }
            val ddCard = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86)
                setPadding(dp(7), dp(7), dp(7), dp(7))
                elevation = dpf(8f)
                // v294: Nested glass card inside acc_gfx_potato (avoids nested GPU RenderNode crash on Android 12!)
                applyGlass(this, GlassKind.CARD, 18, 1f)
            }
            val ddScroll = object : ScrollView(activity) {
                override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
                    when (ev.actionMasked) {
                        MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                            parent?.requestDisallowInterceptTouchEvent(true)
                            mainScrollView?.requestDisallowInterceptTouchEvent(true)
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            parent?.requestDisallowInterceptTouchEvent(false)
                            mainScrollView?.requestDisallowInterceptTouchEvent(false)
                        }
                    }
                    return super.dispatchTouchEvent(ev)
                }
            }.apply {
                isVerticalScrollBarEnabled = true
                overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
                isNestedScrollingEnabled = true
            }
            val ddListCol = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86)
            }
            blurryAppListCol = ddListCol
            ddScroll.addView(ddListCol, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
            ddCard.addView(ddScroll, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(212)
            ))
            blurryAppDropdownCard = ddCard
            blurryAppDropdownOuterRow = ddOuterRow

            ddOuterRow.addView(ddCard, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
            body.addView(ddOuterRow, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) })

            val gfxOptsWrap = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86) }
            blurryOptionsContainer = gfxOptsWrap
            gfxOptsWrap.addView(createSectionEyebrow("Стиль текстур"), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

            val styleRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            val plastPill = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86)
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(12), dp(8), dp(12))
                setOnClickListener { selectTextureStyleMode(true) }
            }
            plastPill.addView(TextView(activity).apply {
                text = "Пластилин"
                setTextColor(Color.WHITE)
                textSize = 13f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
                maxLines = 1
            })
            plastPill.addView(TextView(activity).apply {
                text = "Гладкие текстуры"
                setTextColor(Color.argb(200, 224, 238, 255))
                textSize = 9.5f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.MARQUEE
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(2)
            })
            attachSpringPress(plastPill, 0.95f)
            stylePlasticinePill = plastPill

            val potPill = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86)
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(12), dp(8), dp(12))
                setOnClickListener { selectTextureStyleMode(false) }
            }
            potPill.addView(TextView(activity).apply {
                text = "Кубики"
                setTextColor(Color.WHITE)
                textSize = 13f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
                maxLines = 1
            })
            potPill.addView(TextView(activity).apply {
                text = "Пиксельные текстуры"
                setTextColor(Color.argb(200, 224, 238, 255))
                textSize = 9.5f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.MARQUEE
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(2)
            })
            attachSpringPress(potPill, 0.95f)
            stylePotatoPill = potPill

            styleRow.addView(plastPill, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) })
            styleRow.addView(potPill, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            gfxOptsWrap.addView(styleRow, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) })

            gfxOptsWrap.addView(createSectionEyebrow("Уровень упрощения"), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

            blurryLodPillViews.clear()
            blurryLodTitleTvs.clear()
            blurryLodSubTvs.clear()
            val lodRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            // v243: Strongest MAX (+120 Plasticine / +116 Potato) FIRST on the left; weakest presets removed!
            val lodPresets = listOf(
                Triple(4, "Макс", "LOD +120"),
                Triple(3, "Сильно", "LOD +20"),
                Triple(2, "Средне", "LOD +15"),
                Triple(1, "Легко", "LOD +10")
            )
            lodPresets.forEachIndexed { idx, (lvl, title, sub) ->
                val pill = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86)
                    gravity = Gravity.CENTER
                    setPadding(dp(3), dp(9), dp(3), dp(9))
                    setOnClickListener { selectBlurryLodPreset(lvl, applyIfEnabled = true) }
                }
                val tTv = TextView(activity).apply {
                    text = title
                    setTextColor(Color.WHITE)
                    textSize = 12f
                    tag = StrVault.m(1725461355, byteArrayOf(-34,-64,1,84,-39,73,-74,-112,68))
                    typeface = Typeface.create(monoFont(), Typeface.BOLD)
                    maxLines = 1
                }
                blurryLodTitleTvs[lvl] = tTv
                pill.addView(tTv)
                val sTv = TextView(activity).apply {
                    text = sub
                    setTextColor(Color.argb(165, 226, 236, 250))
                    textSize = 10f
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.MARQUEE
                }
                blurryLodSubTvs[lvl] = sTv
                pill.addView(sTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(2)
                })
                attachSpringPress(pill, 0.94f)
                blurryLodPillViews[lvl] = pill
                lodRow.addView(pill, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx < lodPresets.lastIndex) marginEnd = dp(6)
                })
            }
            gfxOptsWrap.addView(lodRow, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) })

            gfxOptsWrap.addView(createSectionEyebrow("Масштаб рендера"), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

            blurryScalePillViews.clear()
            val scRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            // v243: Strongest render downscale (40% MAX) FIRST on the left; weak 85%/75% removed!
            val scales = listOf(40, 50, 60, 70, 100)
            scales.forEachIndexed { idx, sc ->
                val pill = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86)
                    gravity = Gravity.CENTER
                    setPadding(dp(2), dp(9), dp(2), dp(9))
                    setOnClickListener {
                        if (!allowUiAction("gfx_scale_$sc", 350L)) return@setOnClickListener
                        if (!blurryGfxEnabled && sc < 100) blurryGfxEnabled = true
                        selectBlurryScalePreset(sc, applyIfEnabled = true)
                    }
                }
                pill.addView(TextView(activity).apply {
                    text = (((sc).toString()) + "%")
                    setTextColor(Color.WHITE)
                    textSize = 12f
                    tag = StrVault.x(39894, byteArrayOf(-50,-5,8,88), byteArrayOf(112,-97,-15,127,110))
                    typeface = Typeface.create(monoFont(), Typeface.BOLD)
                    maxLines = 1
                })
                pill.addView(TextView(activity).apply {
                    text = when (sc) {
                        40 -> "Макс"
                        50 -> "Сильно"
                        60 -> "Средне"
                        70 -> "Легко"
                        else -> StrVault.k(452662691, 1435780415, byteArrayOf(122,-35,43,67,47,126,101,25,61,47))
                    }
                    setTextColor(Color.argb(195, 232, 242, 255))
                    textSize = 9.5f
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.MARQUEE
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(2)
                })
                attachSpringPress(pill, 0.94f)
                blurryScalePillViews[sc] = pill
                scRow.addView(pill, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx < scales.lastIndex) marginEnd = dp(5)
                })
            }
            gfxOptsWrap.addView(scRow, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) })
            val univRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(15), dp(12), dp(15), dp(12))
                applyGlass(this, GlassKind.CARD, 20, 1f)
            }
            val uCol = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86) }
            uCol.addView(TextView(activity).apply {
                text = "Универсальный даунскейл"
                setTextColor(Color.WHITE)
                textSize = 14f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.MARQUEE
            })
            val uSubTv = TextView(activity).apply {
                text = "Снижает разрешение рендера, если игровой режим недоступен."
                setTextColor(Color.argb(165, 226, 236, 250))
                textSize = 11f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.MARQUEE
            }
            univDownscaleSubTv = uSubTv
            uCol.addView(uSubTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(2) })
            univRow.addView(uCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val (uTrack, uRender) = createGlassSwitchPill(universalGfxDownscale, 48, 28)
            univDownscaleToggleRender = uRender
            univDownscaleRowView = univRow
            univRow.addView(uTrack, LinearLayout.LayoutParams(dp(48), dp(28)).apply { marginStart = dp(10) })
            univRow.setOnClickListener {
                val next = !universalGfxDownscale
                if (!next) {
                    universalGfxDownscale = false
                    savePersistedStr(StrVault.m(1332505830, byteArrayOf(-54,-77,107,-3,-110,99,99,97,-58,-32,-128,39,-91,15,81,-99,57,-44,66,-52,9,-82,53,74)), StrVault.k(1022168922, 826429245, byteArrayOf(-66)))
                    univDownscaleToggleRender?.invoke(false, true)
                    runBg { try { bridge.setUniversalGfxDownscaleEnabled(false) } catch (_: Throwable) {} }
                    persistMasterConfigSilent()
                    refreshBlurryGraphicsVisuals(animate = false)
                    if (blurryGfxEnabled) applyBlurryGraphicsFromUi(true)
                    return@setOnClickListener
                }
                runBg {
                    val caps = fetchDeviceCapsSync(forceRefresh = !deviceCaps.probed || !deviceCaps.univDownscaleAvailable)
                    mainHandler.post {
                        if (destroyed) return@post
                        applyCapabilitiesToUi(caps)
                        if (!caps.univDownscaleAvailable) {
                            universalGfxDownscale = false
                            savePersistedStr(StrVault.x(59530, byteArrayOf(-78,-99,-2,101,-37,-58,53,86,-76,22,110,-125), byteArrayOf(-52,-83,-58,81,54,-64,101,-20,71,-36,110,-103)), StrVault.m(1500792638, byteArrayOf(81)))
                            univDownscaleToggleRender?.invoke(false, false)
                            showToast(("Недоступно: " + ((caps.wmReason.ifBlank { StrVault.k(975494146, 991112719, byteArrayOf(-98,26,16,81,-98,-60,99,68,127,45,-66,58,54,-13,107,-106,119,-61,-63,-74,5,-9,-81,59,-84,-39,-127,-57,-57,-126,103,-59,18,86,85,-89,-48,-123,108,-73,64,-86,-33,87,-15,21,-90,70,-8,69,-53,-7,-84,99,-98,9,-73,20,-1,-30,79,110,-90,62,-42,105)) }).toString())))
                            return@post
                        }
                        universalGfxDownscale = true
                        savePersistedStr(StrVault.x(5483, byteArrayOf(-120,-118,100,-96,-72,45,-17,-121,27,-89,-63,-24), byteArrayOf(12,-51,-42,101,64,21,-26,65,34,-18,21,32)), StrVault.m(20463629, byteArrayOf(74)))
                        univDownscaleToggleRender?.invoke(true, true)
                        runBg { try { bridge.setUniversalGfxDownscaleEnabled(true) } catch (_: Throwable) {} }
                        persistMasterConfigSilent()
                        refreshBlurryGraphicsVisuals(animate = false)
                        if (blurryGfxEnabled) applyBlurryGraphicsFromUi(true)
                    }
                }
            }
            attachSpringPress(univRow, 0.98f)
            gfxOptsWrap.addView(univRow, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) })
            body.addView(gfxOptsWrap, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))


            val btnRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            val applyGfxBtn = createPrimaryButton("Применить") {
                applyBlurryGraphicsFromUi(true)
            }
            blurryApplyBtnView = applyGfxBtn
            applyGfxBtn.visibility = View.GONE
            btnRow.addView(applyGfxBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0f))
            btnRow.addView(createSecondaryButton("Вернуть стандартную графику") {
                resetAllGraphicsToStockFromUi()
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            body.addView(btnRow, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) })

            body.addView(TextView(activity).apply {
                text = "Работает через Shizuku. После применения игре перезапустится автоматически."
                setTextColor(Color.argb(150, 226, 236, 250))
                textSize = 11.5f
                setLineSpacing(dp(2).toFloat(), 1f)
            })

            refreshBlurryGraphicsVisuals(animate = false)
        }), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) })

        return col
    }

    // =========================================================================
    // TAB 2: #tabBoost (БУСТЕР — 1-CLICK + 6 TAGS + 5 MODULES + 5 OVERCLOCK SLIDERS)
    // =========================================================================
    private fun buildBoostTab(): LinearLayout {
        val col = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86) }

        fun ensureBoostReady(turningOn: Boolean): Boolean {
            if (!turningOn) return true
            if (!ensureShizukuOrRequest("работы бустера")) return false
            if (!bridge.isNativeSessionVerifiedJs() && !bridge.tryRestoreNativeSessionAfterRecovery()) {
                showToast("Требуется активная лицензия")
                return false
            }
            return true
        }

        // 1. Master card: full device optimization
        run {
            var isMasterOptOn = readPersistedBool("tgMasterDeviceOpt", false)
            prefs.edit().putBoolean("tgMasterDeviceOpt", isMasterOptOn).apply()
            val telSummary = "Память · Температура · Дисплей · Процессор"
            runBg {
                val t = try { JSONObject(bridge.getDeviceOptimizationTelemetryJson()).optString("summary", telSummary) } catch (_: Throwable) { telSummary }
                mainHandler.post { if (!destroyed) masterOptTelTv?.text = t }
            }

            val mCard = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86)
                setPadding(dp(18), dp(18), dp(18), dp(18))
                applyGlass(this, if (isMasterOptOn) GlassKind.ACTIVE else GlassKind.SURFACE, 26, 1f)
            }
            val topRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val ic = TextView(activity).apply {
                text = "✦"
                gravity = Gravity.CENTER
                textSize = 18f
                setTextColor(Color.WHITE)
                applyGlass(this, if (isMasterOptOn) GlassKind.SPHERE else GlassKind.BTN_DARK, 999, 1f)
            }
            topRow.addView(ic, LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginEnd = dp(12) })
            val tCol = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86) }
            tCol.addView(TextView(activity).apply {
                text = "Полная оптимизация"
                setTextColor(Color.WHITE)
                textSize = 17f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
            })
            val telTv = TextView(activity).apply {
                text = telSummary
                setTextColor(if (isMasterOptOn) Color.argb(230, 255, 255, 255) else theme().accentBright)
                textSize = 11.5f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.MARQUEE
            }
            tCol.addView(telTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(2) })
            topRow.addView(tCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val (swTrack, swRender) = createGlassSwitchPill(isMasterOptOn, 52, 30)
            topRow.addView(swTrack, LinearLayout.LayoutParams(dp(52), dp(30)).apply { marginStart = dp(10) })
            mCard.addView(topRow)

            mCard.addView(TextView(activity).apply {
                text = "Стабилизирует кадры, охлаждает фон и освобождает память. Без разгона и закрытия приложений."
                setTextColor(Color.argb(195, 232, 242, 255))
                textSize = 12.5f
                setLineSpacing(dpf(1.5f), 1f)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })

            val optAvailTv = TextView(activity).apply {
                text = "Проверка доступности…"
                setTextColor(Color.argb(205, 175, 224, 255))
                textSize = 11.5f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
            }
            masterOptStatusTv = optAvailTv
            mCard.addView(optAvailTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })

            masterOptChipViews.clear()
            val chipGrid = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86) }
            val chipRows = listOf(
                listOf("Плавный экран", "Термоконтроль"),
                listOf("Без разгона", "Приложения в памяти")
            )
            chipRows.forEachIndexed { rIdx, pair ->
                val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                pair.forEachIndexed { cIdx, chipLbl ->
                    val chip = TextView(activity).apply {
                        text = chipLbl
                        setTextColor(if (isMasterOptOn) Color.WHITE else Color.argb(205, 230, 240, 255))
                        textSize = 11.5f
                        typeface = Typeface.create(activeFont(), Typeface.BOLD)
                        gravity = Gravity.CENTER
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.MARQUEE
                        setPadding(dp(8), dp(8), dp(8), dp(8))
                        if (isMasterOptOn) applyGlass(this, GlassKind.CHIP, 999, 1f) else applyGlass(this, GlassKind.CARD, 999, 1f)
                    }
                    masterOptChipViews.add(chip)
                    row.addView(chip, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { if (cIdx == 0) marginEnd = dp(8) })
                }
                chipGrid.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { if (rIdx == 0) bottomMargin = dp(7) })
            }
            mCard.addView(chipGrid, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12) })

            masterOptCardView = mCard
            masterOptIconView = ic
            masterOptTelTv = telTv
            masterOptSwitchRender = swRender
            attachSpringPress(mCard, 0.98f)

            mCard.setOnClickListener {
                if (!allowUiAction("master_opt_card", 180L)) return@setOnClickListener
                isMasterOptOn = readPersistedBool("tgMasterDeviceOpt", isMasterOptOn)
                val next = !isMasterOptOn
                if (!next) {
                    runBg { bridge.setFullDeviceOptimization(false) }
                    isMasterOptOn = false
                    savePersistedBool("tgMasterDeviceOpt", false)
                    setSyncedToggleProgrammatic("tgBoostOptGpu", false)
                    setSyncedToggleProgrammatic("tgBoostOptCpu", false)
                    setSyncedToggleProgrammatic("tgBoostOptRam", false)
                    masterOptChipViews.forEach { ch -> ch.setTextColor(Color.argb(205, 230, 240, 255)); applyGlass(ch, GlassKind.CARD, 999, 1f) }
                    applyGlass(mCard, GlassKind.SURFACE, 26, 1f)
                    applyGlass(ic, GlassKind.BTN_DARK, 999, 1f)
                    telTv.setTextColor(theme().accentBright)
                    swRender(false, true)
                    persistMasterConfigSilent()
                    showToast("Полная оптимизация выключена")
                    return@setOnClickListener
                }
                if (!ensureBoostReady(true)) return@setOnClickListener
                runBg {
                    val caps = fetchDeviceCapsSync(forceRefresh = !deviceCaps.probed || !deviceCaps.masterOptAvailable)
                    if (!caps.masterOptAvailable) {
                        mainHandler.post {
                            if (destroyed) return@post
                            applyCapabilitiesToUi(caps)
                            isMasterOptOn = false
                            savePersistedBool("tgMasterDeviceOpt", false)
                            swRender(false, false)
                            showToast("Недоступно: " + caps.boostReason.ifBlank { "проверьте доступ Shizuku" })
                        }
                        return@runBg
                    }
                    val ok = try { bridge.setFullDeviceOptimization(true) } catch (_: Throwable) { false }
                    val freshTel = try { JSONObject(bridge.getDeviceOptimizationTelemetryJson()).optString("summary", telSummary) } catch (_: Throwable) { telSummary }
                    mainHandler.post {
                        if (destroyed) return@post
                        applyCapabilitiesToUi(caps)
                        if (ok) {
                            isMasterOptOn = true
                            savePersistedBool("tgMasterDeviceOpt", true)
                            setSyncedToggleProgrammatic("tgBoostOptGpu", true)
                            setSyncedToggleProgrammatic("tgBoostOptCpu", true)
                            setSyncedToggleProgrammatic("tgBoostOptRam", true)
                            masterOptChipViews.forEach { ch -> ch.setTextColor(Color.WHITE); applyGlass(ch, GlassKind.CHIP, 999, 1f) }
                            applyGlass(mCard, GlassKind.ACTIVE, 26, 1f)
                            applyGlass(ic, GlassKind.SPHERE, 999, 1f)
                            telTv.setTextColor(Color.argb(230, 255, 255, 255))
                            swRender(true, true)
                            telTv.text = freshTel
                            persistMasterConfigSilent()
                            showToast("Полная оптимизация включена")
                        } else {
                            isMasterOptOn = false
                            savePersistedBool("tgMasterDeviceOpt", false)
                            swRender(false, false)
                            showToast("Не удалось применить — проверьте Shizuku")
                        }
                    }
                }
            }
            col.addView(registerMovableCard("card_master_opt", "Полная оптимизация", mCard), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12) })
        }

        // 2. Hardware acceleration (GPU / CPU / RAM)
        var ramBadgeRef: TextView? = null
        col.addView(registerMovableCard("acc_boost_hardware", "Ускорение устройства", createSpringAccordion(
            prefKey = "accBoostHardware",
            iconGlyph = "◈",
            title = "Ускорение устройства",
            subtitle = "Графика, процессор и память без закрытия приложений",
            badgeText = "3 модуля",
            defaultOpen = true,
            onBadgeCreated = { ramBadgeRef = it }
        ) { body ->
            body.addView(createSyncedToggleRow(
                "Плавность графики (GPU)",
                "Убирает размытие окон и микрозависания интерфейса",
                "tgBoostOptGpu", false,
                beforeToggle = { ensureBoostReady(it) }
            ) { on ->
                runBg {
                    val ok = try { bridge.setBoostGpuOptimization(on) } catch (_: Throwable) { false }
                    mainHandler.post {
                        if (destroyed) return@post
                        if (on && !ok) { setSyncedToggleProgrammatic("tgBoostOptGpu", false); showToast("Не удалось включить модуль графики") }
                        else showToast(if (on) "Плавность графики включена" else "Плавность графики выключена")
                    }
                }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            body.addView(createSyncedToggleRow(
                "Игровой приоритет процессора",
                "Держит частоты под игре и отключает энергосбережение",
                "tgBoostOptCpu", false,
                beforeToggle = { ensureBoostReady(it) }
            ) { on ->
                runBg {
                    val ok = try { bridge.setBoostCpuOptimization(on) } catch (_: Throwable) { false }
                    mainHandler.post {
                        if (destroyed) return@post
                        if (on && !ok) { setSyncedToggleProgrammatic("tgBoostOptCpu", false); showToast("Не удалось включить модуль процессора") }
                        else showToast(if (on) "Приоритет процессора включён" else "Приоритет процессора выключен")
                    }
                }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            body.addView(createSyncedToggleRow(
                "Память без закрытия приложений",
                "Сжимает фон, чтобы Telegram и Shizuku оставались в памяти",
                "tgBoostOptRam", false,
                beforeToggle = { ensureBoostReady(it) }
            ) { on ->
                runBg {
                    val ok = try { bridge.setBoostRamOptimization(on) } catch (_: Throwable) { false }
                    mainHandler.post {
                        if (destroyed) return@post
                        if (on && !ok) { setSyncedToggleProgrammatic("tgBoostOptRam", false); showToast("Не удалось включить модуль памяти") }
                        else showToast(if (on) "Экономия памяти включена" else "Экономия памяти выключена")
                    }
                }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

            body.addView(createPrimaryButton("Очистить кеш и ускорить память") {
                if (!ensureBoostReady(true)) return@createPrimaryButton
                runBg {
                    val res = try { bridge.performRamBoost() } catch (_: Throwable) { "" }
                    val freshTel = try { JSONObject(bridge.getDeviceOptimizationTelemetryJson()).optString("summary", "") } catch (_: Throwable) { "" }
                    mainHandler.post {
                        if (destroyed) return@post
                        if (freshTel.isNotEmpty()) masterOptTelTv?.text = freshTel
                        val parts = res.split("|")
                        if (parts.size >= 3) {
                            ramBadgeRef?.text = "${parts[1]} МБ свободно"
                            showToast("Кеш очищен · свободно ${parts[1]} / ${parts[2]} МБ")
                        } else showToast("Оптимизация памяти выполнена")
                    }
                }
            })
        }), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12) })

        // 3. Touch sampling and network
        var touchNetBadgeRef: TextView? = null
        var selectedTouchHz = readPersistedInt("boost_touch_hz", 240).let { if (it in setOf(240, 360, 480)) it else 240 }
        col.addView(registerMovableCard("acc_boost_fps_lock", "Фиксация FPS", createSpringAccordion(
            prefKey = "accBoostFpsLock",
            iconGlyph = "⚡",
            title = "Фиксация FPS",
            subtitle = "60–240 FPS и кастомные значения (напр. 83) с проверкой экрана",
            badgeText = "Авто",
            defaultOpen = true,
            onBadgeCreated = { fpsLockBadge = it }
        ) { fBody ->
            val tiers = getDeviceFpsTiers()
            val tiersLabel = tiers.joinToString(", ") + " Гц"
            val statusTv = TextView(activity).apply {
                text = "Экран поддерживает: $tiersLabel · Выбери пресет или введи свой FPS (30–240)"
                setTextColor(Color.argb(215, 224, 238, 255))
                textSize = 11.5f
            }
            fpsLockStatusTxt = statusTv
            val customInput = android.widget.EditText(activity).apply {
                hint = "Свой FPS (напр. 83)"
                inputType = android.text.InputType.TYPE_CLASS_NUMBER
                setTextColor(Color.WHITE)
                setHintTextColor(Color.argb(140, 210, 225, 245))
                textSize = 13f
                setPadding(dp(12), dp(10), dp(12), dp(10))
                applyGlass(this, GlassKind.CARD, 14, 1f)
            }
            val presetPills = LinkedHashMap<Int, TextView>()
            fun applyFpsNow(target: Int) {
                customInput.setText(target.toString())
                presetPills.forEach { (v, tv) -> applyGlass(tv, if (v == target) GlassKind.ACTIVE else GlassKind.CARD, 14, 1f) }
                runBg {
                    val ok = try { bridge.applyGameFpsLock(target) } catch (_: Throwable) { false }
                    val err = try { bridge.getLastFpsLockError() } catch (_: Throwable) { "" }
                    mainHandler.post {
                        if (ok) {
                            fpsLockEnabled = true; fpsLockTarget = target
                            fpsLockBadge?.text = "$target FPS"
                            statusTv.text = "Зафиксировано: $target FPS (перезапусти игру, если уже открыта)"
                            statusTv.setTextColor(theme().accentBright)
                            showToast("FPS зафиксирован: $target")
                        } else {
                            val msg = err.ifBlank { "Невозможно зафиксировать $target FPS на этом девайсе" }
                            fpsLockBadge?.text = "Ошибка"
                            statusTv.text = msg
                            statusTv.setTextColor(Color.parseColor("#FF6B6B"))
                            showToast(msg)
                        }
                    }
                }
            }
            val presets = listOf(listOf(60, 90, 120), listOf(144, 165, 240))
            presets.forEach { rowVals ->
                val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
                rowVals.forEachIndexed { i, v ->
                    val pill = TextView(activity).apply {
                        text = "$v FPS"
                        gravity = Gravity.CENTER
                        setTextColor(Color.WHITE)
                        textSize = 12.5f
                        typeface = Typeface.create(activeFont(), Typeface.BOLD)
                        setPadding(dp(6), dp(10), dp(6), dp(10))
                        applyGlass(this, GlassKind.CARD, 14, 1f)
                        setOnClickListener { applyFpsNow(v) }
                    }
                    presetPills[v] = pill
                    row.addView(pill, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (i < rowVals.lastIndex) marginEnd = dp(8)
                    })
                }
                fBody.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
            }
            val inputRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            inputRow.addView(customInput, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) })
            inputRow.addView(createPrimaryButton("Зафиксировать") {
                val v = customInput.text?.toString()?.trim()?.toIntOrNull()
                if (v == null || v !in 30..240) showToast("Введи число от 30 до 240")
                else applyFpsNow(v)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            fBody.addView(inputRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
            fBody.addView(statusTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
            fBody.addView(createPrimaryButton("Сброс (Авто)") {
                runBg {
                    try { bridge.resetGameFpsLock() } catch (_: Throwable) {}
                    mainHandler.post {
                        fpsLockEnabled = false
                        fpsLockBadge?.text = "Авто"
                        statusTv.text = "Сброшено на авто · Экран поддерживает: $tiersLabel"
                        statusTv.setTextColor(Color.argb(215, 224, 238, 255))
                        presetPills.values.forEach { applyGlass(it, GlassKind.CARD, 14, 1f) }
                        showToast("Фиксация FPS сброшена")
                    }
                }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12) })
        col.addView(registerMovableCard("acc_boost_pinglock", "PingLock · Анти-пинг", createSpringAccordion(
            prefKey = "accBoostPingLock",
            iconGlyph = "🌐",
            title = "PingLock · Анти-пинг",
            subtitle = "Обрубает интернет фону без Root и Shizuku · игры 0 мс в обход",
            badgeText = if (com.teleport.so2.I0lI.isRunning()) "Активен" else "Выкл",
            defaultOpen = true,
            onBadgeCreated = { bdg ->
                com.teleport.so2.I0lI.stateListener = Runnable {
                    mainHandler.post {
                        val on = com.teleport.so2.I0lI.isRunning()
                        bdg.text = if (on) "Активен" else "Выкл"
                        bdg.setTextColor(if (on) theme().accentBright else Color.argb(210, 232, 242, 255))
                    }
                }
            }
        ) { pBody ->
            val statusTv = TextView(activity).apply {
                textSize = 11.5f
                setTextColor(Color.argb(215, 224, 238, 255))
            }
            val pingTv = TextView(activity).apply {
                text = "Пинг: нажми «Замер пинга»"
                textSize = 11.5f
                setTextColor(theme().accentBright)
            }
            var mainBtnRef: TextView? = null
            fun refreshPlUi() {
                val on = com.teleport.so2.I0lI.isRunning()
                val pkts = com.teleport.so2.I0lI.getBlockedPackets()
                val kb = com.teleport.so2.I0lI.getBlockedKb()
                val gm = com.teleport.so2.I0lI.getBypassedGamesCount()
                statusTv.text = if (on) {
                    "Фон заблокирован · Игр в обходе (0 мс): $gm · Срезано: $pkts пак. ($kb КБ)"
                } else {
                    "Выключен · При старте все шутеры идут напрямую в сеть, а фон блокируется локально"
                }
                mainBtnRef?.text = if (on) "Остановить PingLock" else "Включить PingLock"
            }
            val exRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            fun makeBypassPill(lbl: String, isOn: () -> Boolean, setOn: (Boolean) -> Unit): TextView {
                val tv = TextView(activity).apply {
                    gravity = Gravity.CENTER; textSize = 12f
                    typeface = Typeface.create(activeFont(), Typeface.BOLD)
                    setTextColor(Color.WHITE); setPadding(dp(8), dp(9), dp(8), dp(9))
                }
                fun sync() {
                    val v = isOn()
                    tv.text = (if (v) "✓ " else "✕ ") + lbl
                    applyGlass(tv, if (v) GlassKind.ACTIVE else GlassKind.CARD, 14, 1f)
                }
                sync()
                tv.setOnClickListener {
                    val next = !isOn()
                    setOn(next); sync()
                    com.teleport.so2.I0lI.refreshIfRunning(activity)
                    showToast(lbl + if (next) ": разрешён в обход" else ": блокируется в катке")
                }
                return tv
            }
            exRow.addView(makeBypassPill("Discord",
                { com.teleport.so2.I0lI.isAllowDiscord(activity) },
                { com.teleport.so2.I0lI.setAllowDiscord(activity, it) }
            ), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) })
            exRow.addView(makeBypassPill("Telegram",
                { com.teleport.so2.I0lI.isAllowTelegram(activity) },
                { com.teleport.so2.I0lI.setAllowTelegram(activity, it) }
            ), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

            pBody.addView(statusTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(6) })
            pBody.addView(pingTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
            pBody.addView(exRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            val btnRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            val toggleBtn = createPrimaryButton("Включить PingLock") {
                if (com.teleport.so2.I0lI.isRunning()) {
                    com.teleport.so2.I0lI.stop(activity)
                    showToast("PingLock остановлен")
                } else {
                    com.teleport.so2.lO0I.startOrRequest(activity)
                    showToast("PingLock запускается...")
                }
                mainHandler.postDelayed({ refreshPlUi() }, 350L)
            }
            mainBtnRef = toggleBtn
            val pingBtn = createPrimaryButton("Замер пинга") {
                pingTv.text = "Замер..."
                runBg {
                    val res = com.teleport.so2.I0lI.measurePingAndJitter()
                    mainHandler.post { pingTv.text = "Пинг: $res"; refreshPlUi() }
                }
            }
            btnRow.addView(toggleBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f).apply { marginEnd = dp(8) })
            btnRow.addView(pingBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            pBody.addView(btnRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            refreshPlUi()
            val prevListener = com.teleport.so2.I0lI.stateListener
            com.teleport.so2.I0lI.stateListener = Runnable {
                prevListener?.run()
                mainHandler.post { refreshPlUi() }
            }
        }), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12) })
        col.addView(registerMovableCard("acc_boost_touch_net", "Отклик и сеть", createSpringAccordion(
            prefKey = "accBoostTouchNet", iconGlyph = "◉", title = "Отклик и сеть",
            subtitle = "OEM-профиль тача, прямой ввод и отключение фонового скана",
            badgeText = "$selectedTouchHz Гц", defaultOpen = true, onBadgeCreated = { touchNetBadgeRef = it }
        ) { body ->
            body.addView(createSectionEyebrow("Профиль OEM-тача"))
            val hzPills = LinkedHashMap<Int, LinearLayout>()
            val hzRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            val hzOptions = listOf(Triple(240, "240 Гц", "Баланс"), Triple(360, "360 Гц", "Плавнее"), Triple(480, "480 Гц", "Максимум"))
            fun refreshHzPills() {
                hzPills.forEach { (hz, view) -> applyGlass(view, if (hz == selectedTouchHz) GlassKind.ACTIVE else GlassKind.CARD, 18, 1f) }
                touchNetBadgeRef?.text = "$selectedTouchHz Гц"
            }
            hzOptions.forEachIndexed { idx, (hz, title, sub) ->
                val pill = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86); gravity = Gravity.CENTER; setPadding(dp(6), dp(11), dp(6), dp(11))
                    setOnClickListener {
                        if (!ensureBoostReady(true)) return@setOnClickListener
                        selectedTouchHz = hz; savePersistedInt("boost_touch_hz", hz); refreshHzPills()
                        bridge.setTouchSamplingBoost(true, hz); persistMasterConfigSilent()
                        showToast("Профиль тача: $hz Гц")
                    }
                }
                pill.addView(TextView(activity).apply { text = title; setTextColor(Color.WHITE); textSize = 13f; tag = "mono_keep"; typeface = Typeface.create(monoFont(), Typeface.BOLD) })
                pill.addView(TextView(activity).apply { text = sub; setTextColor(Color.argb(175, 230, 240, 255)); textSize = 10.5f; maxLines = 1 }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(2) })
                attachSpringPress(pill, 0.94f); hzPills[hz] = pill
                hzRow.addView(pill, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { if (idx < hzOptions.lastIndex) marginEnd = dp(8) })
            }
            refreshHzPills()
            body.addView(hzRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })
            body.addView(createSyncedToggleRow("Прямой отклик касаний", "Запускает TouchInputMapper Raw 1:1 (без сглаживания и задержек тапа)", "tgRawInput", true, beforeToggle = { ensureBoostReady(it) }) { on -> bridge.setRawInputNoSmoothing(on); showToast(if (on) "Прямой отклик включён" else "Прямой отклик выключен") }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
            body.addView(createSyncedToggleRow("Отключить фоновый скан Wi-Fi и BLE", "Убирает периодические микролаги сети; для полной блокировки фона используй PingLock выше", "tgNetPing", true, beforeToggle = { ensureBoostReady(it) }) { on -> bridge.setNetPingStabilizer(on); showToast(if (on) "Фоновый скан Wi-Fi/BLE отключён" else "Фоновый скан Wi-Fi/BLE включён") })
        }), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12) })

        // 4. Cooling and diagnostics
        val initTempC = try { bridge.getBatteryTempCelsius() } catch (_: Throwable) { 0f }
        val initTempBadge = if (initTempC > 5f) String.format(Locale.US, "%.1f°C", initTempC) else "—"
        var thermBadgeRef: TextView? = null
        col.addView(registerMovableCard("acc_boost_thermal", "Охлаждение и диагностика", createSpringAccordion(
            prefKey = "accBoostThermal",
            iconGlyph = "❄",
            title = "Охлаждение и диагностика",
            subtitle = "Температура, защита и боевой пресет",
            badgeText = initTempBadge,
            defaultOpen = false,
            onBadgeCreated = { thermBadgeRef = it }
        ) { body ->
            val metricsRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            fun makeDiagPill(lbl: String, initialVal: String): Pair<LinearLayout, TextView> {
                val box = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86); gravity = Gravity.CENTER; setPadding(dp(6), dp(10), dp(6), dp(10)); applyGlass(this, GlassKind.CARD, 18, 1f) }
                box.addView(TextView(activity).apply { text = lbl; setTextColor(Color.argb(170, 230, 240, 255)); textSize = 10.5f; typeface = Typeface.create(activeFont(), Typeface.BOLD); maxLines = 1 })
                val vTv = TextView(activity).apply { text = initialVal; setTextColor(theme().accentBright); textSize = 13.5f; tag = "mono_keep"; typeface = Typeface.create(monoFont(), Typeface.BOLD); maxLines = 1 }
                box.addView(vTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(2) })
                return box to vTv
            }

            val scanParts = try { bridge.runSmartDeviceScan().split("|") } catch (_: Throwable) { emptyList() }
            val tierStr = scanParts.getOrNull(1)?.ifBlank { "ULTRA" } ?: "ULTRA"
            lastScanTier = tierStr
            val pacerObj = try { JSONObject(FramePacerMonitor.getTelemetryJson()) } catch (_: Throwable) { JSONObject() }
            val uiHz = pacerObj.optInt("max_hz", bridge.getDeviceMaxRefreshRate().coerceIn(60, 240))

            val (pTemp, tvTemp) = makeDiagPill("Батарея", initTempBadge)
            val (pTier, tvTier) = makeDiagPill("Класс", tierStr)
            val (pHz, tvHz) = makeDiagPill("Экран", "$uiHz Гц")
            scanTierBadgeBtn = tvTier

            fun refreshLiveDiag() {
                val tC = try { bridge.getBatteryTempCelsius() } catch (_: Throwable) { 0f }
                val tLbl = if (tC > 5f) String.format(Locale.US, "%.1f°C", tC) else "—"
                tvTemp.text = tLbl
                thermBadgeRef?.text = if (tC > 5f) tLbl else "—"
                val sc = try { bridge.runSmartDeviceScan().split("|") } catch (_: Throwable) { emptyList() }
                sc.getOrNull(1)?.takeIf { it.isNotBlank() }?.let { tvTier.text = it }
                val fp = try { JSONObject(FramePacerMonitor.getTelemetryJson()) } catch (_: Throwable) { JSONObject() }
                val liveFps = fp.optDouble("fps", 0.0)
                val maxH = fp.optInt("max_hz", uiHz)
                tvHz.text = if (liveFps > 15.0) "${liveFps.roundToInt()} FPS" else "$maxH Гц"
            }
            metricsRow.setOnClickListener { refreshLiveDiag(); showToast("Показатели обновлены") }
            metricsRow.addView(pTemp, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) })
            metricsRow.addView(pTier, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) })
            metricsRow.addView(pHz, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            body.addView(metricsRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

            body.addView(createSyncedToggleRow(
                "Антинагрев",
                "Охлаждает процессор, замораживает фон и убирает троттлинг",
                "tgThermal", true,
                beforeToggle = { ensureBoostReady(it) }
            ) { on -> bridge.setHzThermalGuard(on); refreshLiveDiag(); showToast(if (on) "Антинагрев включён" else "Антинагрев выключен") },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            body.addView(createStatusInfoRow(
                "Скрытная защита",
                buildProtectionSummary()
            ), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12) })

            val actRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            actRow.addView(createPrimaryButton("Пресет «Стрелок»") {
                if (!ensureBoostReady(true)) return@createPrimaryButton
                oneClickActive = true; savePersistedStr("one_click_active", "1")
                runBg {
                    bridge.applyShooterOptimizer(0, 1, 1, 1, 1, 60, 1)
                    bridge.setRawInputNoSmoothing(true); bridge.setVulkanGpuTurbo(true); bridge.setHzThermalGuard(true)
                    mainHandler.post {
                        if (destroyed) return@post
                        listOf("tgRawInput", "tgVulkan", "tgNetPing", "tgThermal").forEach { setSyncedToggleProgrammatic(it, true) }
                        refreshLiveDiag(); persistMasterConfigSilent()
                        showToast("Пресет «Стрелок» применён")
                    }
                }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.15f).apply { marginEnd = dp(8) })

            actRow.addView(createDangerButton("Сбросить бустер") {
                runBg {
                    bridge.setFullDeviceOptimization(false); bridge.setBoostGpuOptimization(false)
                    bridge.setBoostCpuOptimization(false); bridge.setBoostRamOptimization(false)
                    bridge.setHzThermalGuard(false); bridge.setNetPingStabilizer(false)
                    bridge.setRawInputNoSmoothing(false); bridge.setVulkanGpuTurbo(false)
                    mainHandler.post {
                        if (destroyed) return@post
                        oneClickActive = false; savePersistedStr("one_click_active", "0"); savePersistedBool("tgMasterDeviceOpt", false)
                        masterOptSwitchRender?.invoke(false, true)
                        masterOptCardView?.let { applyGlass(it, GlassKind.SURFACE, 26, 1f) }
                        masterOptIconView?.let { applyGlass(it, GlassKind.BTN_DARK, 999, 1f) }
                        masterOptChipViews.forEach { ch -> ch.setTextColor(Color.argb(205, 230, 240, 255)); applyGlass(ch, GlassKind.CARD, 999, 1f) }
                        listOf("tgBoostOptGpu", "tgBoostOptCpu", "tgBoostOptRam", "tgRawInput", "tgVulkan", "tgNetPing", "tgThermal").forEach { setSyncedToggleProgrammatic(it, false) }
                        refreshLiveDiag(); persistMasterConfigSilent()
                        showToast("Все модули бустера сброшены")
                    }
                }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            body.addView(actRow)
        }), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12) })

        return col
    }

    // =========================================================================
    // TAB 3: #tabGyro (ГИРОСКОП — LIVE ROTATING SVG-REPLICA RADAR + TUNER)
    // =========================================================================
    private fun buildGyroTab(): LinearLayout {
        val col = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86) }

        // Calibration hero card
        val calibCard = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86)
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            applyGlass(this, GlassKind.SURFACE, 28, 1f)
        }

        val headRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        headRow.addView(TextView(activity).apply {
            text = "Гироскоп"
            setTextColor(Color.WHITE)
            textSize = 18f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val calBadge = TextView(activity).apply {
            text = "0.0° · готов"
            setTextColor(Color.argb(235, 244, 249, 255))
            textSize = 10.5f
            tag = "mono_keep"
            typeface = Typeface.create(monoFont(), Typeface.BOLD)
            setPadding(dp(10), dp(4), dp(10), dp(4))
            applyGlass(this, GlassKind.CHIP, 999, 1f)
        }
        gyroCalibBadge = calBadge
        headRow.addView(calBadge)
        calibCard.addView(headRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val subTv = TextView(activity).apply {
            text = "Живой горизонт и устранение дрейфа осей"
            setTextColor(Color.argb(165, 226, 236, 250))
            textSize = 12.5f
        }
        calibCard.addView(subTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(3); bottomMargin = dp(12) })

        val radar = GyroRadarView(activity, theme())
        gyroRadarView = radar
        calibCard.addView(radar, LinearLayout.LayoutParams(dp(204), dp(204)).apply { bottomMargin = dp(14) })

        val metricsRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        fun makeMetric(lbl: String, initVal: String): Pair<LinearLayout, TextView> {
            val box = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86)
                gravity = Gravity.CENTER
                setPadding(dp(6), dp(10), dp(6), dp(10))
                applyGlass(this, GlassKind.CARD, 18, 1f)
            }
            box.addView(TextView(activity).apply {
                text = lbl
                setTextColor(Color.argb(165, 226, 236, 250))
                textSize = 10.5f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
                maxLines = 1
            })
            val v = TextView(activity).apply {
                text = initVal
                setTextColor(theme().accentBright)
                textSize = 14f
                tag = "mono_keep"
                typeface = Typeface.create(monoFont(), Typeface.BOLD)
                maxLines = 1
            }
            box.addView(v, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(2) })
            return box to v
        }
        val (m1, pVal) = makeMetric("Наклон X", "0.0°")
        val (m2, rVal) = makeMetric("Крен Y", "0.0°")
        val gyroSource = if (hasRotationVectorSensor) "FUSED" else if (hasPhysicalGyroscope) "GYRO" else "ACCEL"
        val (m3, hzVal) = makeMetric("Датчик", gyroSource)
        gyroPitchVal = pVal
        gyroRollVal = rVal
        gyroLiveHzVal = hzVal
        metricsRow.addView(m1, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) })
        metricsRow.addView(m2, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) })
        metricsRow.addView(m3, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        calibCard.addView(metricsRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(14) })

        calibCard.addView(createPrimaryButton("Калибровать как 0.0°") {
            gyroOffsetPitch = rawPitchDeg
            gyroOffsetRoll = rawRollDeg
            filteredPitchDeg = 0f
            filteredRollDeg = 0f
            savePersistedFloat("gyro_off_p", gyroOffsetPitch)
            savePersistedFloat("gyro_off_r", gyroOffsetRoll)
            persistMasterConfigSilent()
            gyroCalibBadge?.text = "Калибровка…"
            gyroPitchVal?.text = "0.0°"
            gyroRollVal?.text = "0.0°"
            com.teleport.so2.p0.IosGyroEngine.resetBias()
            gyroRadarView?.triggerCalibrationBurst()
            mainHandler.postDelayed({
                if (!destroyed) {
                    gyroCalibBadge?.text = "0.0° · готов"
                    showToast("Гироскоп откалиброван")
                }
            }, 650L)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        col.addView(registerMovableCard("card_gyro_calib", "Гироскоп", calibCard), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) })

        // Sensor tuner (iOS-style Gyro SH Engine + 3 configs)
        col.addView(registerMovableCard("acc_gyro_tuner", "Гироскоп · iOS Engine", createSpringAccordion(
            prefKey = "accGyroTuner",
            iconGlyph = "◎",
            title = "Гироскоп · iOS Engine",
            subtitle = "3 конфига SH + анти-троттлинг Гц и минимальный лаг",
            badgeText = if (gyroEnabled) "Активно" else "Выкл",
            defaultOpen = true,
            onBadgeCreated = { gyroStateChip = it }
        ) { body ->
            var selectedGyroProf = prefs.getString("gyro_profile_id", com.teleport.so2.p0.GyroCoreLib.PROFILE_IOS_RAW) ?: com.teleport.so2.p0.GyroCoreLib.PROFILE_IOS_RAW
            val gyroCards = LinkedHashMap<String, LinearLayout>()
            
            fun applyGyroBundle(enable: Boolean, notify: Boolean) {
                gyroEnabled = enable
                prefs.edit().putBoolean("tgGyroFix", enable).putString("gyro_profile_id", selectedGyroProf).apply()
                syncedSwitchRenderers["tgGyroFix"]?.forEach { it(enable, true) }
                updateGyroChipStyle(enable)
                applyGyroToBridge(enable, showMsg = false)
                val lockRot = readPersistedBool("tgGyroLockRot", true)
                val sfLat = readPersistedBool("tgGyroSfLat", true)
                val coolBg = readPersistedBool("tgGyroCool", true)
                val devHz = bridge.getDeviceMaxRefreshRate().coerceIn(60, 240)
                runBg {
                    if (enable) com.teleport.so2.p0.GyroCoreLib.applyProfile(activity, selectedGyroProf, lockRot, sfLat, coolBg, devHz)
                    else com.teleport.so2.p0.GyroCoreLib.resetProfile(activity)
                }
                persistMasterConfigSilent()
                if (notify) showToast(if (enable) "Гироскоп применён ($selectedGyroProf)" else "Движок гироскопа выключен")
            }

            fun refreshGyroCards() {
                gyroCards.forEach { (id, v) ->
                    applyGlass(v, if (id == selectedGyroProf) GlassKind.ACTIVE else GlassKind.CARD, 18, 1f)
                }
            }

            body.addView(createSectionEyebrow("Конфиг гироскопа (Java + SH)"))
            val profRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            val profs = listOf(
                Triple(com.teleport.so2.p0.GyroCoreLib.PROFILE_IOS_RAW, "iOS Raw", "0 лага SF"),
                Triple(com.teleport.so2.p0.GyroCoreLib.PROFILE_SNIPER, "Снайпер", "Анти-дрифт"),
                Triple(com.teleport.so2.p0.GyroCoreLib.PROFILE_TOURNEY, "Турнир", "Холод + Гц")
            )
            profs.forEachIndexed { idx, (id, title, sub) ->
                val pill = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(dp(4), dp(11), dp(4), dp(11))
                    setOnClickListener {
                        if (!ensureShizukuOrRequest("настройки гироскопа")) return@setOnClickListener
                        selectedGyroProf = id
                        refreshGyroCards()
                        applyGyroBundle(true, notify = true)
                    }
                }
                pill.addView(TextView(activity).apply {
                    text = title; setTextColor(Color.WHITE); textSize = 12.5f; maxLines = 1
                    typeface = Typeface.create(activeFont(), Typeface.BOLD)
                })
                pill.addView(TextView(activity).apply {
                    text = sub; setTextColor(Color.argb(185, 226, 238, 255)); textSize = 10f; maxLines = 1
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(2) })
                attachSpringPress(pill, 0.94f)
                gyroCards[id] = pill
                profRow.addView(pill, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx < profs.lastIndex) marginEnd = dp(8)
                })
            }
            refreshGyroCards()
            body.addView(profRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

            body.addView(createSyncedToggleRow(
                "Движок гироскопа (SH + анти-троттлинг Гц)",
                "Запускает выбранный конфиг и не даёт Android резать частоту датчика",
                "tgGyroFix", gyroEnabled,
                beforeToggle = { if (it) ensureShizukuOrRequest("движка гироскопа") else true }
            ) { on -> applyGyroBundle(on, notify = true) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            body.addView(createSyncedToggleRow(
                "Блокировка автоповорота экрана",
                "Фиксирует ориентацию (accelerometer_rotation = 0) при резких наклонах",
                "tgGyroLockRot", true,
                beforeToggle = { if (it) ensureShizukuOrRequest("блокировки поворота") else true }
            ) { on ->
                if (gyroEnabled) applyGyroBundle(true, notify = false)
                else TeleportEngine.execShizukuCommand(if (on) "settings put system accelerometer_rotation 0 >/dev/null 2>&1" else "settings put system accelerometer_rotation 1 >/dev/null 2>&1")
                showToast(if (on) "Автоповорот заблокирован" else "Автоповорот разблокирован")
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            body.addView(createSyncedToggleRow(
                "SF Low-Latency (Gyro-to-Photon)",
                "Убирает 1–2 кадра задержки между наклоном телефона и движением прицела",
                "tgGyroSfLat", true,
                beforeToggle = { if (it) ensureShizukuOrRequest("SF Low-Latency") else true }
            ) { on ->
                if (gyroEnabled) applyGyroBundle(true, notify = false)
                showToast(if (on) "Gyro-to-Photon Low-Latency включён" else "SF Low-Latency выключен")
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            body.addView(createSyncedToggleRow(
                "Анти-нагрев датчика (без дрифта)",
                "Режет фоновые сканы Wi-Fi/BLE и блюр, чтобы гироскоп не плыл от нагрева",
                "tgGyroCool", true,
                beforeToggle = { if (it) ensureShizukuOrRequest("анти-нагрева датчика") else true }
            ) { on ->
                if (gyroEnabled) applyGyroBundle(true, notify = false)
                showToast(if (on) "Анти-нагрев датчика включён" else "Анти-нагрев датчика выключен")
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

            body.addView(TextView(activity).apply {
                text = "Для эффекта iOS в самой игре поставь: Сглаживание гироскопа 0.00 · Мёртвая зона 0.00 · Частота опроса Макс."
                setTextColor(Color.argb(195, 224, 238, 255))
                textSize = 11.5f
                setLineSpacing(dpf(2f), 1f)
                setPadding(dp(13), dp(10), dp(13), dp(10))
                applyGlass(this, GlassKind.CARD, 16, 1f)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

            body.addView(createSecondaryButton("Сбросить гироскоп и калибровку") {
                setSyncedToggleProgrammatic("tgGyroLockRot", false)
                setSyncedToggleProgrammatic("tgGyroSfLat", false)
                setSyncedToggleProgrammatic("tgGyroCool", false)
                gyroOffsetPitch = 0f; gyroOffsetRoll = 0f
                filteredPitchDeg = 0f; filteredRollDeg = 0f
                gyroRadarView?.updateOrientation(0f, 0f)
                applyGyroBundle(false, notify = false)
                showToast("Гироскоп полностью сброшен")
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            updateGyroChipStyle(gyroEnabled)
        }), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) })

        return col
    }

    // =========================================================================
    // TAB 4: #tabProfile (ПРОФИЛЬ — EXACT 1:1 FROM index.html)
    // =========================================================================
    private fun buildProfileTab(): LinearLayout {
        val col = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86) }

        // ---------- Profile summary card ----------
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86)
            setPadding(dp(18), dp(18), dp(18), dp(16))
            applyGlass(this, GlassKind.SURFACE, 28, 1f)
        }

        val nick = bridge.getSavedNickname().ifEmpty { "Игрок" }
        val head = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val av = CircularAvatarView(activity, theme()).apply {
            setOnClickListener { openAvatarPickerModal() }
        }
        attachSpringPress(av, 0.93f)
        profAvatarView = av
        head.addView(av, LinearLayout.LayoutParams(dp(72), dp(72)).apply { marginEnd = dp(14) })

        val headRight = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86) }
        val pNick = TextView(activity).apply {
            text = nick
            setTextColor(Color.WHITE)
            textSize = 20f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.MARQUEE
        }
        profNickText = pNick
        headRight.addView(pNick)

        val statusRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val statusDot = View(activity).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#30D158"))
            }
        }
        statusRow.addView(statusDot, LinearLayout.LayoutParams(dp(8), dp(8)).apply { marginEnd = dp(6) })
        val pSub = TextView(activity).apply {
            text = "Активен"
            setTextColor(Color.parseColor("#30D158"))
            textSize = 12.5f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
        }
        profSubVal = pSub
        statusRow.addView(pSub)
        headRight.addView(statusRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(3) })
        headRight.addView(TextView(activity).apply {
            text = "Профиль игрока"
            setTextColor(Color.argb(155, 226, 236, 250))
            textSize = 12f
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(3) })

        head.addView(headRight, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(head)

        val quickRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        quickRow.addView(createSecondaryButton("Изменить фото") { openAvatarPickerModal() },
            LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginEnd = dp(8) })
        quickRow.addView(createSecondaryButton("Сменить ник") { openNickEditModal() },
            LinearLayout.LayoutParams(0, dp(44), 1f))
        card.addView(quickRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(14) })

        card.addView(View(activity).apply { setBackgroundColor(Color.argb(34, 255, 255, 255)) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply { topMargin = dp(16); bottomMargin = dp(4) })

        fun addInfoRow(label: String, value: String, valueColor: Int, mono: Boolean = false, divider: Boolean = true, onClick: (() -> Unit)? = null): TextView {
            val r = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(11), 0, dp(11))
                if (onClick != null) setOnClickListener { onClick() }
            }
            r.addView(TextView(activity).apply {
                text = label
                setTextColor(Color.argb(175, 228, 238, 252))
                textSize = 14f
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(10) })
            val vTv = TextView(activity).apply {
                text = value
                setTextColor(valueColor)
                textSize = 13.5f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.MARQUEE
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
                card.addView(View(activity).apply { setBackgroundColor(Color.argb(28, 255, 255, 255)) },
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
            }
            return vTv
        }

        val savedKey = bridge.getSavedKey()
        val maskedKey = if (savedKey.length >= 6) ("••••-" + savedKey.takeLast(4)) else "••••-••••"
        profKeyMasked = addInfoRow("Лицензия", maskedKey, theme().accentBright, mono = true)

        val hwidVal = bridge.getDisplayHwid()
        val hwidShort = if (hwidVal.length > 14) (hwidVal.take(12) + "…") else hwidVal
        profHwidText = addInfoRow("Устройство", hwidShort, Color.WHITE, mono = true) {
            val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("HWID", hwidVal))
            showToast("HWID скопирован")
        }
        addInfoRow("Защита данных", "AES-GCM · TEE", Color.parseColor("#30D158"))
        addInfoRow("Графика интерфейса", AutoGraphicsProfile.label(), theme().accentBright, mono = true)
        profDeviceModeText = addInfoRow("Активный профиль", "—", theme().accentBright, divider = false)

        col.addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12) })

        // ---------- Replay card ----------
        val rActiveNow = ReplayBufferEngine.isRunning()
        val replayTile = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(17), dp(15), dp(15), dp(15))
            applyGlass(this, if (rActiveNow) GlassKind.ACTIVE else GlassKind.SURFACE, 26, 1f)
            setOnClickListener {
                if (ReplayBufferEngine.isRunning()) {
                    O0lI.requestStop(activity)
                    showToast("Откат 60 секунд выключен")
                } else {
                    (activity as? Il0O)?.requestInstantReplayCapture()
                }
            }
        }
        attachSpringPress(replayTile, 0.98f)
        replayProfileTile = replayTile
        val rTxtCol = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86) }
        rTxtCol.addView(TextView(activity).apply {
            text = "Откат 60 секунд"
            setTextColor(Color.WHITE)
            textSize = 16f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.MARQUEE
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
        })
        val rSubTv = TextView(activity).apply {
            text = if (rActiveNow) "Запись активна" else "Повтор геймплея · 1080p60"
            setTextColor(Color.argb(170, 226, 236, 250))
            textSize = 12f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.MARQUEE
        }
        replayProfileSubTv = rSubTv
        rTxtCol.addView(rSubTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(2) })
        replayTile.addView(rTxtCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(10) })
        val (rTrack, rRender) = createGlassSwitchPill(rActiveNow, 48, 28)
        replayProfileSwitchRender = rRender
        replayTile.addView(rTrack, LinearLayout.LayoutParams(dp(48), dp(28)))
        col.addView(replayTile, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12) })
        bindReplayUiListener()

        // ---------- Appearance card ----------
        val appearanceCard = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86)
            setPadding(dp(18), dp(16), dp(18), dp(16))
            applyGlass(this, GlassKind.SURFACE, 28, 1f)
        }
        appearanceCard.addView(TextView(activity).apply {
            text = "Оформление"
            setTextColor(Color.WHITE)
            textSize = 17f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
        })
        appearanceCard.addView(TextView(activity).apply {
            text = "Тема, фон, шрифт и стиль интерфейса"
            setTextColor(Color.argb(160, 226, 236, 250))
            textSize = 12f
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(2) })

        val themeRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        LiquidGlassCatalog.THEMES.forEachIndexed { idx, th ->
            val isActive = (idx == themeIndex)
            val cell = FrameLayout(activity)
            val dotSize = if (isActive) dp(30) else dp(26)
            val dotV = View(activity).apply {
                background = GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(th.dotStart, th.dotEnd)
                ).apply {
                    shape = GradientDrawable.OVAL
                    setStroke(
                        dp(if (isActive) 2 else 1),
                        if (isActive) Color.WHITE else Color.argb(120, 255, 255, 255)
                    )
                }
            }
            cell.addView(dotV, FrameLayout.LayoutParams(dotSize, dotSize, Gravity.CENTER))
            cell.setOnClickListener { selectTheme(idx) }
            attachSpringPress(cell, 0.88f)
            themeRow.addView(cell, LinearLayout.LayoutParams(dp(40), dp(38)))
        }
        themeRow.addView(TextView(activity).apply {
            text = theme().name
            setTextColor(Color.argb(225, 236, 246, 255))
            textSize = 13f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.MARQUEE
            gravity = Gravity.END
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        appearanceCard.addView(themeRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12); bottomMargin = dp(10) })

        fun makeAppearanceTile(caption: String, initialValue: String, onClick: () -> Unit): Pair<LinearLayout, TextView> {
            val tile = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86)
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(11), dp(8), dp(11))
                applyGlass(this, GlassKind.CARD, 18, 1f)
                setOnClickListener { onClick() }
            }
            tile.addView(TextView(activity).apply {
                text = caption
                setTextColor(Color.argb(160, 226, 236, 250))
                textSize = 11f
                gravity = Gravity.CENTER
            })
            val valueTv = TextView(activity).apply {
                text = initialValue
                setTextColor(Color.WHITE)
                textSize = 13.5f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.MARQUEE
            }
            tile.addView(valueTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(3) })
            attachSpringPress(tile, 0.96f)
            return tile to valueTv
        }

        val styleValue = if (uiStyleMode == UiStyleMode.MATERIAL3) "Material 3" else "iOS 26"
        val fontLabel = LiquidGlassCatalog.FONTS[fontIndex.coerceIn(0, LiquidGlassCatalog.FONTS.lastIndex)].label
        val (bgTile, bgLbl) = makeAppearanceTile("Фон", activeBgLabel()) { cycleHdBackground() }
        val (styleTile, shLbl) = makeAppearanceTile("Стиль", styleValue) { cycleUiStyleMode() }
        val (fontTile, fnLbl) = makeAppearanceTile("Шрифт", fontLabel) { cycleLocalFont() }
        m3BgLabel = bgLbl
        m3ShaderLabel = shLbl
        m3FontLabel = fnLbl
        val appearanceRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        appearanceRow.addView(bgTile, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(7) })
        appearanceRow.addView(styleTile, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(7) })
        appearanceRow.addView(fontTile, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        appearanceCard.addView(appearanceRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        col.addView(appearanceCard, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12) })

        // ---------- Actions card ----------
        val actionsCard = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86)
            setPadding(dp(18), dp(16), dp(18), dp(16))
            applyGlass(this, GlassKind.SURFACE, 28, 1f)
        }
        actionsCard.addView(createPrimaryButton("Сохранить настройки") {
            saveAllAppSettingsMaster()
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

        actionsCard.addView(createSecondaryButton("Журнал диагностики") {
            openDiagLogModal()
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

        val actRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        actRow.addView(createSecondaryButton("Поддержка") { bridge.openSupportTelegram() },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply { marginEnd = dp(8) })
        actRow.addView(createDangerButton("Сменить ключ") { bridge.logoutLicenseKey() },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        actionsCard.addView(actRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        col.addView(actionsCard)

        return col
    }

    // =========================================================================
    // ALL 6 MODALS & OVERLAYS (Exact 1:1 from index.html)
    // =========================================================================
    private fun buildAvatarPickerModal(): FrameLayout {
        val backdrop = FrameLayout(activity).apply {
            setBackgroundColor(Color.argb(168, 4, 7, 14))
            visibility = View.GONE
            isClickable = true
            isFocusable = true
            setOnClickListener { animateModalHide(this) }
        }
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86)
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

        val emojis = listOf(StrVault.k(795842195, 1424895184, byteArrayOf(15,30,115,28)), StrVault.m(260127896, byteArrayOf(-65,107,105)), StrVault.m(779363160, byteArrayOf(-115,-120,-115,-8)), StrVault.k(937760287, 1696615870, byteArrayOf(31,116,36,-49)), StrVault.x(50927, byteArrayOf(-71,-118), byteArrayOf(105,-52)), StrVault.m(1360250186, byteArrayOf(60,-33,98,104)), StrVault.k(218457789, 1398535443, byteArrayOf(-37,-94,88,-83)), StrVault.x(47202, byteArrayOf(116,40), byteArrayOf(62,-4)))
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
                        prefs.edit().putString(StrVault.m(592489566, byteArrayOf(55,-25,42,64,75,-47,55,-5,22,86,-46,68)), em).apply()
                        refreshAvatarDisplays()
                        chatManager.updateProfile(bridge.getSavedNickname().ifEmpty { StrVault.k(1277847427, 806921481, byteArrayOf(75,-124,124,-121,23,-13)) }, avatarFile)
                        animateModalHide(backdrop)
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
            animateModalHide(backdrop)
            try {
                val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = StrVault.x(56641, byteArrayOf(102,107,-62), byteArrayOf(-84,32,-12,78))
                }
                activity.startActivityForResult(Intent.createChooser(intent, StrVault.d(33599, byteArrayOf(-73,32,103,-37,-78,58,-71,-127,84,105,86,3,-46,52,85,-84,-37,-91,-80,51,85,33,55,-57,22,114,-35,-6,83,42,-74,81,22))), 3005)
            } catch (_: Throwable) {
                showToast(StrVault.d(33636, byteArrayOf(80,9,-70,91,53,29,117,-83,45,74,26,-49,-10,105,-3,-90,106,38,-121,119,-118,-10,-6,-115,25,-79,-25,66,-102,-83,5,-111,-43,-102,-25,41,-62,63,102,66,9,91,-53,86,102,-41,-82,124,-97)))
            }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

        box.addView(createSecondaryButton(StrVault.d(33673, byteArrayOf(-18,56,9,114,-118,-88,90,98,-62,105,61,32,119,61,-121,-125,-122,-92,-82,-70,76,-92,-36,87,-50,58,-58,82,119,-92,-3,-1))) {
            cycleHdBackground()
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

        box.addView(createSecondaryButton("Закрыть") { animateModalHide(backdrop) })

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
                animateModalHide(this)
                runBg { bridge.healTouch() }
                showToast(StrVault.d(33747, byteArrayOf(117,-14,53,13,-111,22,53,-65,-80,-22,-22,-71,102,11,-13,79,1,-25,-126,94,66,39,-16,95,-123,-40,103,-118,-5,116,71,-31,123,127,14,119,92,68,105,-109,103,-52,-73,-10,53,54,-100,126,53,2,47,-113,-26,-127,-107,11,-47)))
            }
        }
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86)
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(24), dp(24), dp(24))
        }
        box.addView(TextView(activity).apply {
            text = StrVault.m(736344752, byteArrayOf(62,34,116,-77))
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
            text = "Калибровка частоты экрана и шага прицела. Коснитесь экрана для завершения."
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
                minimumHeight = dp(86)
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
            tag = StrVault.k(87311769, 37711259, byteArrayOf(56,-78,-52,-18,-29,-90,-41,-65,-91))
            typeface = Typeface.create(monoFont(), Typeface.BOLD)
        }
        touchTestCoords = coords
        col.addView(coords, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

        val canvas = TouchTestCanvasView(activity, theme().accentBright) { x, y ->
            touchTestCoords?.text = (StrVault.k(503010454, 1747266370, byteArrayOf(-124,42,-7,53,-28,32,-116,21,-94,-106,72,-71,-45,-66,126,-65,68,-55,56,-59,-12,-53,-25,-49,-119,101,-26,97,97,109,46,54,-1,-33,29,13,5,25,-108)) + ((x).toString()) + StrVault.d(9564, byteArrayOf(-104,-64,-103,-114,-97,-37,71,58,84,37)) + ((y).toString()) + StrVault.x(36726, byteArrayOf(-11,43,12,-86,-66,118), byteArrayOf(-111,76,56,20,10,67)))
        }.apply {
            applyGlass(this, GlassKind.PREVIEW_BOX, 24, 1.2f)
        }
        touchTestCanvas = canvas
        col.addView(canvas, LinearLayout.LayoutParams(dp(320), dp(320)).apply { bottomMargin = dp(12) })

        col.addView(createPrimaryButton(StrVault.d(33932, byteArrayOf(-62,-73,-32,0,25,-75,36,107,-128,-62,-89,56,82,91,-47,-45,49,93,78,78,24,-24,-90,56,79,-103,69))) {
            animateModalHide(ov)
        }, LinearLayout.LayoutParams(dp(320), ViewGroup.LayoutParams.WRAP_CONTENT))

        ov.addView(col, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        return ov
    }

    private fun buildCustomColorModal(): FrameLayout {
        val backdrop = FrameLayout(activity).apply {
            setBackgroundColor(Color.argb(150, 8, 10, 14))
            visibility = View.GONE
            isClickable = true
            isFocusable = true
            setOnClickListener { animateModalHide(this) }
        }
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86)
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
            val row = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86) }
            val lbl = TextView(activity).apply {
                text = (((name).toString()) + StrVault.x(34532, byteArrayOf(122,117)) + ((initV).toString()))
                setTextColor(Color.WHITE)
                textSize = 12f
            }
            val sb = SeekBar(activity).apply {
                max = 255
                progress = initV
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                        lbl.text = (((name).toString()) + StrVault.x(51237, byteArrayOf(-119,-34)) + ((progress).toString()))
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

        box.addView(makeRgbRow(StrVault.d(34006, byteArrayOf(-99,-43,-12,94,50,-126,-37,95,107,15,69,-114,-57,-98,90,-32,-89,-105)), rVal) { rVal = it; setCrosshairColor(String.format(Locale.US, "#%02X%02X%02X", rVal, gVal, bVal)) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
        box.addView(makeRgbRow(StrVault.d(34043, byteArrayOf(-18,-22,-23,-33,65,-111,102,81,-125,78,33,101,74,-24,-84,28,7,-40)), gVal) { gVal = it; setCrosshairColor(String.format(Locale.US, "#%02X%02X%02X", rVal, gVal, bVal)) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
        box.addView(makeRgbRow(StrVault.d(34080, byteArrayOf(-28,4,104,111,105,-17,-104,-4,-22,12,-68,-11,124,23)), bVal) { bVal = it; setCrosshairColor(String.format(Locale.US, "#%02X%02X%02X", rVal, gVal, bVal)) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(14) })

        box.addView(createPrimaryButton(StrVault.d(34117, byteArrayOf(-12,-101,-62,-26,43,118,-47,51,93,4,-121,16,62,62,61,62,44,48,-124,125,-8,32,64,117,-28,70,-42))) {
            val hex = String.format(Locale.US, StrVault.x(23520, byteArrayOf(-29,-90,70,65,-21,105), byteArrayOf(-96,104,-32,-20,89,-118,-19)), rVal, gVal, bVal)
            setCrosshairColor(hex)
            animateModalHide(backdrop)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
        box.addView(createSecondaryButton(StrVault.d(34154, byteArrayOf(-5,115,-15,-121,-117,-33,114,5,117,99,69,-39))) { animateModalHide(backdrop) })

        backdrop.addView(box, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER
        ).apply { marginStart = dp(20); marginEnd = dp(20) })
        return backdrop
    }

    private fun buildShizukuRequiredModal(): FrameLayout {
        val backdrop = FrameLayout(activity).apply {
            setBackgroundColor(Color.argb(150, 8, 10, 14))
            visibility = View.GONE
            isClickable = true
            isFocusable = true
            setOnClickListener { animateModalHide(this) }
        }
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86)
            setPadding(dp(18), dp(20), dp(18), dp(20))
            applyGlass(this, GlassKind.SURFACE, 28, 1.1f)
            isClickable = true
        }
        box.addView(TextView(activity).apply {
            text = "Shizuku не запущен"
            setTextColor(Color.WHITE)
            textSize = 17.5f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(6) })

        box.addView(TextView(activity).apply {
            text = "Shizuku нужен, чтобы применять настройки прицела, экрана и бустера. Запустите его один раз — дальше всё работает автоматически."
            setTextColor(Color.argb(199, 232, 242, 255))
            textSize = 12.5f
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

        val guide = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86)
            setPadding(dp(13), dp(11), dp(13), dp(11))
            background = GradientDrawable().apply {
                cornerRadius = dpf(18f)
                setColor(Color.argb(95, 0, 0, 0))
                setStroke(dp(1), Color.argb(56, 255, 255, 255))
            }
        }
        guide.addView(TextView(activity).apply {
            text = "Как запустить Shizuku"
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

        box.addView(createPrimaryButton("Проверить доступ") {
            requestAndRecheckShizuku()
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

        val supRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        supRow.addView(createSecondaryButton("Поддержка в Telegram") { bridge.openSupportTelegram() },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply { marginEnd = dp(8) })
        supRow.addView(createSecondaryButton("Discord") {
            val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText(StrVault.k(285525760, 1803057405, byteArrayOf(37,-8,-99,9,124,-4,-83)), StrVault.x(44132, byteArrayOf(49,46), byteArrayOf(2,57))))
            showToast(StrVault.d(34524, byteArrayOf(84,11,1,63,-123,-92,41,-66,125,-108,-5,-109,88,55,-116,-99,-72,108,-38,-14,90,127,-85,-68,-14,-76,-27,64,2,58,-20,-1,-96,-36,-117,-96,-128,-16,-45,-17,-128,-109,-54,-5,-101,29,91,100,-113,-96,-73,22,-58,-87,-123,3,-2,-41,58,64,78,-65)))
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        box.addView(supRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

        box.addView(createSecondaryButton("Закрыть") { animateModalHide(backdrop) })

        backdrop.addView(box, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER
        ).apply { marginStart = dp(18); marginEnd = dp(18) })
        return backdrop
    }

    private fun buildAuthOverlay(): FrameLayout {
        val curT = theme()
        val overlay = FrameLayout(activity).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(curT.bgBase, curT.bgDeep1, curT.bgDeep2, curT.bgBase)
            )
            visibility = View.GONE; isClickable = true; isFocusable = true
        }

        val wrap = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86); gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(26), dp(20), dp(24))
        }
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86); setPadding(dp(22), dp(26), dp(22), dp(22))
            applyGlass(this, GlassKind.SURFACE, 30, 1f); elevation = 0f; outlineProvider = null
        }
        card.addView(TextView(activity).apply {
            text = "Teleport"; setTextColor(Color.WHITE); textSize = 26f
            typeface = Typeface.create(activeFont(), Typeface.BOLD); gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(4) })
        card.addView(TextView(activity).apply {
            text = "Активируйте ключ, чтобы начать"; setTextColor(Color.argb(170, 226, 236, 250)); textSize = 13f
            letterSpacing = 0.01f; typeface = Typeface.create(activeFont(), Typeface.NORMAL); gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(22) })

        val errView = TextView(activity).apply {
            setTextColor(Color.parseColor("#FCA5A5")); textSize = 12f; gravity = Gravity.CENTER
            setPadding(dp(12), dp(9), dp(12), dp(9)); applyGlass(this, GlassKind.DANGER, 16, 1f); visibility = View.GONE
        }
        authErrorText = errView
        card.addView(errView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12) })

        fun makeAuthInputWrap(hintTxt: String, isLock: Boolean, mono: Boolean): Pair<LinearLayout, EditText> {
            val w = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(10), dp(16), dp(10)); minimumHeight = dp(50)
                background = UiverseInsetFieldDrawable(dpf(1f), curT.accentBright)
            }
            w.addView(UiverseFieldIconView(activity, isLock), LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginEnd = dp(10) })
            val inp = EditText(activity).apply {
                hint = hintTxt; setHintTextColor(Color.argb(145, 220, 224, 232)); setTextColor(Color.WHITE)
                textSize = 14.5f; background = null; isSingleLine = true; isCursorVisible = true
                highlightColor = Color.argb(100, Color.red(curT.accentBright), Color.green(curT.accentBright), Color.blue(curT.accentBright))
                setPadding(dp(2), dp(4), dp(2), dp(4))
                if (android.os.Build.VERSION.SDK_INT >= 29) {
                    textCursorDrawable = GradientDrawable().apply { setColor(curT.accentBright); setSize(dp(2), dp(18)) }
                }
                if (mono) {
                    tag = StrVault.x(11603, byteArrayOf(99,-91,-29,37), byteArrayOf(-97,118,92,5,9))
                    typeface = monoFont(); inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                }
            }
            w.addView(inp, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            w.setOnClickListener {
                inp.requestFocus(); inp.setSelection(inp.text?.length ?: 0)
                try { (activity.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)?.showSoftInput(inp, InputMethodManager.SHOW_IMPLICIT) } catch (_: Throwable) {}
            }
            return w to inp
        }
        val (nickWrap, nickInput) = makeAuthInputWrap("Никнейм", false, false)
        nickInput.setText(bridge.getSavedNickname())
        val (keyWrap, keyInput) = makeAuthInputWrap("Ключ доступа", true, true)
        card.addView(nickWrap, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })
        card.addView(keyWrap, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(20) })

        var authSubmitInFlight = false
        val submitBtn = createPrimaryButton("Войти") {
            if (authSubmitInFlight) return@createPrimaryButton
            val nick = nickInput.text?.toString()?.trim().orEmpty().ifEmpty { StrVault.k(671017879, 1840782205, byteArrayOf(-81,-75,80,-35,53)) }
            val key = sanitizeLicenseKeyInput(keyInput.text?.toString().orEmpty())
            if (key.length < 5) {
                errView.text = StrVault.d(34783, byteArrayOf(33,-75,25,-4,33,-119,-98,98,34,67,-87,-23,-61,69,126,-15,-80,11,66,-12,104,44,-53,-8,33,-60,32,-128,-121,-52,-16,-42,66,-99,-38,117,39,-14,-104,-39))
                errView.visibility = View.VISIBLE
                return@createPrimaryButton
            }
            authSubmitInFlight = true
            errView.visibility = View.GONE
            authSubmitBtn?.text = StrVault.d(34820, byteArrayOf(102,125,50,93,-103,70,24,88,44,44,62,106,-62,71,-26,-61,38,-42,78,-2,80,93,-109,49,-125,-27,-77,95,100,-52))
            authSubmitBtn?.isEnabled = false

            runBg {
                bridge.savePlayerNickname(nick)
                val res = bridge.activateLicenseKey(key)
                mainHandler.post {
                    authSubmitInFlight = false
                    if (destroyed) return@post
                    authSubmitBtn?.text = "Войти"
                    authSubmitBtn?.isEnabled = true
                    if (res.startsWith(StrVault.m(258019814, byteArrayOf(92,-59,-44))) && bridge.isSessionHardVerified() && NativeGuard.isSessionActive()) {
                        val subLabel = res.substringAfter(StrVault.m(1920854282, byteArrayOf(-35,125,-25)), StrVault.d(34894, byteArrayOf(127,83,-73,-11,-116,-14,-54,-110,-6,-88,-68,-53,117,-111)))
                        nickInput.setText("")
                        keyInput.setText("")
                        hideAuthScreen(immediate = true)
                        if (bridge.isSessionHardVerified() && NativeGuard.isSessionActive()) {
                            authOverlay?.visibility = View.GONE
                        } else {
                            showAuthScreen("Не удалось подтвердить лицензию. Попробуйте ещё раз.")
                        }
                        if (!isAuthScreenShown) {
                            prefs.edit().putBoolean("tp_hard_key_activated_v332", true).commit()
                        }
                        val updatedNick = bridge.getSavedNickname().ifEmpty { StrVault.k(747121239, 1018986334, byteArrayOf(66,-49,56,-54,-96)) }
                        topPlayerNick?.text = "$updatedNick · "
                        profNickText?.text = updatedNick
                        val activeSavedKey = bridge.getSavedKey().orEmpty()
                        profKeyMasked?.text = if (activeSavedKey.length >= 6) (StrVault.k(739083556, 1449728234, byteArrayOf(63,-43,42,-45,121,-102,-128,-65,-99,-20,-6,-92,-76)) + ((activeSavedKey.takeLast(4)).toString())) else StrVault.x(43195, byteArrayOf(-66,123,-38,-94,117,111,-63,-89,65,-56,-5,-97), byteArrayOf(53,-61,57,-8,78,-49,-48,-77,-6,-6,94,-8,-55))
                        profSubVal?.text = subLabel
                        topSubMini?.text = subLabel
                        refreshAvatarDisplays()
                        refreshPowerStateUi(animate = false)
                        if (chEnabled && !initialCrosshairSynced) {
                            initialCrosshairSynced = true
                            syncCrosshairConfig(silent = true)
                        }
                        showToast(StrVault.d(34931, byteArrayOf(-115,-57,-27,66,51,-51,-37,-81,44,78,-16,-74,89,-126,3,53,-56,104,49,48,117,10,13,91,66,82,-122,-128,84,-59,-6,60,115,77,-21,97,-114,-37,-78,103,-125)))
                        mainHandler.postDelayed({
                            if (!destroyed) startPostActivationPermissionOnboarding()
                        }, 280L)
                    } else {
                        errView.text = res.substringAfter(StrVault.m(577303195, byteArrayOf(-55)), StrVault.d(34968, byteArrayOf(-66,-72,-105,91,57,-118,14,112,-78,-24,89,113,-122,-116,10,56,122,-15,-89,16,-41,-69,-53,91,59,113,-44,-23,58,20,-67,50,92,22,-22,-113,-1,125,6,-2,45,-48,123,52,114,47,-12,25,-34,87,56,76,-23,-70,-40,127,5,-104,-123,-62,23,29,113,51,53,-75,-20,2,-20,43,63,-76,-86,72,-90,-116,-10,-72,43,101,-125,22,-8,-50,-3,-79,-10,8,-85)))
                        errView.visibility = View.VISIBLE
                    }
                }
            }
        }
        authSubmitBtn = submitBtn
        submitBtn.text = "Войти"
        submitBtn.maxLines = 1; submitBtn.ellipsize = TextUtils.TruncateAt.MARQUEE; submitBtn.gravity = Gravity.CENTER

        val buyBtn = createSecondaryButton("Купить ключ") { bridge.openTelegramBot() }
        val btnRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        btnRow.addView(submitBtn, LinearLayout.LayoutParams(0, dp(50), 1f).apply { marginEnd = dp(8) })
        btnRow.addView(buyBtn, LinearLayout.LayoutParams(0, dp(50), 1f))
        card.addView(btnRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

        val supportBtn = createSecondaryButton("Поддержка") { bridge.openSupportTelegram() }
        card.addView(supportBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)))
        wrap.addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(14) })

        val hwidVal = bridge.getDisplayHwid()
        val hwidPill = TextView(activity).apply {
            text = "HWID: $hwidVal"; setTextColor(Color.argb(215, 228, 228, 231)); textSize = 11.5f
            typeface = Typeface.create(monoFont(), Typeface.BOLD); gravity = Gravity.CENTER
            setPadding(dp(14), dp(11), dp(14), dp(11)); background = UiverseAuthStyles.subtleLiquidPill(dpf(1f), curT.accent)
            setOnClickListener {
                (activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)?.setPrimaryClip(ClipData.newPlainText("HWID", hwidVal))
                showToast("HWID скопирован")
            }
            attachSpringPress(this, 0.96f)
        }
        wrap.addView(hwidPill, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val sv = SpringOverscrollScrollView(activity).apply {
            isVerticalScrollBarEnabled = false
            isFillViewport = true
            clipToPadding = false
        }
        val authContainer = FrameLayout(activity)
        val wrapLp = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
        authContainer.addView(wrap, wrapLp)
        sv.addView(authContainer, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        overlay.addView(AnimatedBgView(activity, curT).apply { setWallpaperIndex(iosWallpaperIdx) },
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        overlay.addView(sv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        val liftAuthAboveIme = { imeH: Int ->
            val open = imeH > dp(80)
            val targetPad = if (open) imeH + dp(20) else 0
            val targetGrav = if (open) Gravity.TOP else Gravity.CENTER
            if (wrapLp.gravity != targetGrav) {
                wrapLp.gravity = targetGrav
                wrap.layoutParams = wrapLp
            }
            if (sv.paddingBottom != targetPad) {
                sv.setPadding(0, 0, 0, targetPad)
            }
            sv.post {
                if (open) {
                    val visH = (sv.height - targetPad).coerceAtLeast(dp(140))
                    val targetY = (wrap.top + card.bottom - visH + dp(20)).coerceAtLeast(0)
                    sv.smoothScrollTo(0, targetY)
                } else {
                    sv.smoothScrollTo(0, 0)
                }
            }
        }
        overlay.setOnApplyWindowInsetsListener { v, insets ->
            val imeH = if (android.os.Build.VERSION.SDK_INT >= 30) {
                insets.getInsets(android.view.WindowInsets.Type.ime()).bottom
            } else {
                val r = android.graphics.Rect()
                v.getWindowVisibleDisplayFrame(r)
                (v.rootView.height - r.bottom).coerceAtLeast(0)
            }
            liftAuthAboveIme(imeH)
            insets
        }
        val authFocusLift = View.OnFocusChangeListener { v, hasFocus ->
            ((v.parent as? View)?.background as? UiverseInsetFieldDrawable)?.setFocusedState(hasFocus)
            if (hasFocus) {
                sv.postDelayed({
                    val r = android.graphics.Rect()
                    overlay.getWindowVisibleDisplayFrame(r)
                    val imeH = (overlay.rootView.height - r.bottom).coerceAtLeast(0)
                    liftAuthAboveIme(if (imeH > dp(80)) imeH else (overlay.rootView.height * 0.36f).toInt())
                }, 140L)
            }
        }
        nickInput.onFocusChangeListener = authFocusLift
        keyInput.onFocusChangeListener = authFocusLift
        return overlay
    }

    // =========================================================================
    // ENGINE, PROFILES, CROSSHAIR, SCREEN, GYRO, CONFIG & CLOUD LOGIC
    // =========================================================================
    private fun isUiAlive(): Boolean =
        !destroyed && !activity.isFinishing && !activity.isDestroyed

    private fun runBg(onRejected: (() -> Unit)? = null, task: () -> Unit) {
        if (!isUiAlive()) {
            onRejected?.invoke()
            return
        }
        try {
            ioExecutor.execute {
                if (isUiAlive()) {
                    try {
                        task()
                    } catch (t: Throwable) {
                        SafeDiagLogger.recordError(StrVault.x(28704, byteArrayOf(11,2)), StrVault.x(52698, byteArrayOf(-88,99,-6,53,117,-8,-78,39,92,82), byteArrayOf(-15,56,46,-117,-31,-95,-27,125,48,94,-38)), t)
                    }
                } else {
                    onRejected?.invoke()
                }
            }
        } catch (_: Throwable) {
            onRejected?.invoke()
        }
    }

    private fun animateModalShow(overlay: FrameLayout?) {
        val ov = overlay ?: return
        if (!isUiAlive()) return
        cancelImmuneTween(ov)
        ov.animate().cancel()
        ov.visibility = View.VISIBLE
        ov.alpha = 0f
        val child = if (ov.childCount > 0) ov.getChildAt(0) else null
        child?.animate()?.cancel()
        if (child != null) {
            child.alpha = 0f
            child.scaleX = 0.88f
            child.scaleY = 0.88f
            child.translationY = dpf(28f)
        }
        runImmuneTween(
            key = ov,
            durationMs = if (uiStyleMode == UiStyleMode.MATERIAL3) 250L else 240L,
            interpolator = if (uiStyleMode == UiStyleMode.MATERIAL3) M3DesignSystem.emphasizedDecelerate() else IosSpringPhysics.iosEaseOutFast(),
            onUpdate = { p ->
                ov.alpha = p
                child?.alpha = (p * 1.25f).coerceIn(0f, 1f)
            }
        )
        child?.let { c ->
            val k = IosSpringPhysics.stiffnessForResponse(0.30f)
            SpringAnimation(c, DynamicAnimation.SCALE_X, 1f).apply {
                spring.stiffness = k; spring.dampingRatio = 0.78f; start()
            }
            SpringAnimation(c, DynamicAnimation.SCALE_Y, 1f).apply {
                spring.stiffness = k; spring.dampingRatio = 0.78f; start()
            }
            SpringAnimation(c, DynamicAnimation.TRANSLATION_Y, 0f).apply {
                spring.stiffness = k; spring.dampingRatio = 0.82f; start()
            }
        }
    }

    private fun animateModalHide(overlay: FrameLayout?, onDone: (() -> Unit)? = null) {
        val ov = overlay ?: return
        if (ov.visibility != View.VISIBLE) {
            onDone?.invoke()
            return
        }
        cancelImmuneTween(ov)
        ov.animate().cancel()
        val child = if (ov.childCount > 0) ov.getChildAt(0) else null
        child?.animate()?.cancel()
        val startOvAlpha = ov.alpha
        val startScaleX = child?.scaleX ?: 1f
        val startScaleY = child?.scaleY ?: 1f
        val startTransY = child?.translationY ?: 0f
        val startChildAlpha = child?.alpha ?: 1f
        runImmuneTween(
            key = ov,
            durationMs = if (uiStyleMode == UiStyleMode.MATERIAL3) 200L else 210L,
            interpolator = if (uiStyleMode == UiStyleMode.MATERIAL3) M3DesignSystem.emphasizedAccelerate() else IosSpringPhysics.iosSheetCurve(),
            onUpdate = { p ->
                val inv = 1f - p
                ov.alpha = startOvAlpha * inv
                child?.let { c ->
                    c.alpha = startChildAlpha * inv
                    c.scaleX = startScaleX + (0.90f - startScaleX) * p
                    c.scaleY = startScaleY + (0.90f - startScaleY) * p
                    c.translationY = startTransY + dpf(24f) * p
                }
            },
            onEnd = {
                ov.visibility = View.GONE
                ov.alpha = 1f
                child?.apply { alpha = 1f; scaleX = 1f; scaleY = 1f; translationY = 0f }
                onDone?.invoke()
            }
        )
    }

    private fun animateStaggeredEntrance(container: ViewGroup) {
        if (!isUiAlive()) return
        val n = container.childCount.coerceAtMost(8)
        for (i in 0 until n) {
            val v = container.getChildAt(i) ?: continue
            cancelImmuneTween(v)
            v.animate().cancel()
            v.alpha = 0f
            v.translationY = dpf(22f)
            v.scaleX = 0.96f
            v.scaleY = 0.96f
            val delayMs = (i * 34L).coerceAtMost(180L)
            v.postDelayed({
                if (destroyed || !v.isAttachedToWindow) {
                    v.alpha = 1f; v.translationY = 0f; v.scaleX = 1f; v.scaleY = 1f
                    return@postDelayed
                }
                val targetScale = if (uiEditMode && v in movableCardWrappers.values) 0.975f else 1f
                runImmuneTween(
                    key = v,
                    durationMs = 240L,
                    interpolator = IosSpringPhysics.iosEaseOutFast(),
                    onUpdate = { p -> v.alpha = p }
                )
                val k = IosSpringPhysics.stiffnessForResponse(0.32f)
                SpringAnimation(v, DynamicAnimation.TRANSLATION_Y, 0f).apply {
                    spring.stiffness = k; spring.dampingRatio = 0.80f; start()
                }
                SpringAnimation(v, DynamicAnimation.SCALE_X, targetScale).apply {
                    spring.stiffness = k; spring.dampingRatio = 0.82f; start()
                }
                SpringAnimation(v, DynamicAnimation.SCALE_Y, targetScale).apply {
                    spring.stiffness = k; spring.dampingRatio = 0.82f; start()
                }
            }, delayMs)
        }
    }

    private fun sanitizeLicenseKeyInput(raw: String): String {
        val map = mapOf(
            'А' to 'A', 'В' to 'B', 'Е' to 'E', 'Ё' to 'E', 'І' to 'I', 'Ї' to 'I',
            'К' to 'K', 'М' to 'M', 'Н' to 'H', 'О' to 'O', 'Р' to 'P', 'С' to 'C',
            'Т' to 'T', 'У' to 'Y', 'Х' to 'X'
        )
        val cleaned = raw
            .replace(Regex("[\u200B-\u200F\uFEFF\u00AD\u00A0]"), "")
            .replace(Regex("[\u2010-\u2015\u2212]"), "-")
        val sb = StringBuilder()
        for (ch in cleaned.uppercase(Locale.US).trim()) {
            val mapped = map[ch] ?: ch
            if (mapped in 'A'..'Z' || mapped in '0'..'9' || mapped == '-' || mapped == '_') sb.append(mapped)
        }
        return sb.toString()
    }

    private fun loadMergedProfiles(): List<AimProfile> {
        return try {
            val raw = bridge.getConfigJson()
            if (raw.isNullOrBlank()) return defaultProfiles
            val root = JSONObject(raw)
            val payload = root.optJSONObject(StrVault.x(52517, byteArrayOf(-39,48,-124), byteArrayOf(8,36,23,45))) ?: root
            val arr = payload.optJSONArray(StrVault.m(1596075590, byteArrayOf(107,-3,-1,-14,-58,-14,84,-112))) ?: return defaultProfiles
            val list = ArrayList<AimProfile>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                if (!o.optBoolean(StrVault.k(1888371275, 1464393727, byteArrayOf(-16,-113,20,50,-51,-71,53)), true)) continue
                val id = o.optString(StrVault.m(1812889915, byteArrayOf(68,-33)), "")
                if (id !in injectProfileIds) continue
                list.add(AimProfile(
                    id = id,
                    label = o.optString(StrVault.m(1592976029, byteArrayOf(-13,-14,106,122,-107)), id),
                    badge = o.optString(StrVault.k(938808610, 904761968, byteArrayOf(5,95,106,-91,67)), StrVault.m(56967762, byteArrayOf(84,-98,74))),
                    desc = o.optString(StrVault.m(1512164955, byteArrayOf(-86,-85,104,44,-15,126,119,64,22,77,-65)), ""),
                    confirm = o.optBoolean(StrVault.k(223695024, 1237066177, byteArrayOf(-7,-123,-67,-124,113,-127,72)), false)
                ))
            }
            val byId = list.associateBy { it.id }
            val merged = ArrayList<AimProfile>()
            val cleanMeta = mapOf(
                "adaptive_auto" to Triple(
                    "Телепорт · Макс 1:1",
                    "INPUTREADER int1/legacy · 480 ГЦ · ВСЕ ШУТЕРЫ",
                    "Максимально сухой отклик 1:1 (InputReader int2/int1 + TouchInputMapper, 360 Гц, Fixed-Performance, Max Hz). В игре: ускорение 0.00 · сглаживание 0.00."
                ),
                "hyper_direct" to Triple(
                    "Срыв · Резкий 1:1",
                    "TOUCHINPUTMAPPER · 360 ГЦ · 0 УСКОРЕНИЯ",
                    "Мгновенный линейный срыв 1:1 без ступенек и без предиктора (0 склейки, 0 ресэмплинга, 360 Гц). В игре: ускорение 0.00 · сглаживание 0.00."
                ),
                "rog_phone" to Triple(
                    "Баланс · Сухой 1:1",
                    "ЛИНЕЙНЫЙ 1:1 · 240 ГЦ · БЕЗ НАГРЕВА",
                    "Ровный сухой 1:1 на 240 Гц без принудительного лока CPU/герцовки — стабильно для длинных каток. В игре: ускорение 0.00 · сглаживание 0.00."
                ),
                "ios_smooth" to Triple(
                    "Чистый 1:1 · Сток",
                    "ЧИСТЫЙ СТОК · БЕЗ ФЛАГОВ · 0 УСКОРЕНИЯ",
                    "Полностью очищает device_config, debug-свойства и OEM-бусты. Максимально чистая линейная 1:1 сенса."
                ),
                "custom_user" to Triple(
                    getCustomProfileDisplayName().ifBlank { "Свой профиль" },
                    "РУЧНОЙ 1:1 · 0 УСКОРЕНИЯ",
                    "Личный сухой профиль 1:1 без ускорения и предиктора: ползунок «Куски» от 15 включает ступенчатый InputReader (int2/int1)."
                )
            )
            defaultProfiles.forEach { def ->
                val base = byId[def.id] ?: def
                val cm = cleanMeta[def.id]
                merged.add(if (cm != null) base.copy(label = cm.first, badge = cm.second, desc = cm.third) else base)
            }
            loadImportedProfiles().forEach { imp ->
                val t = readProfileTuning(imp.id)
                val gStr = String.format(Locale.US, StrVault.x(7793, byteArrayOf(115,48), byteArrayOf(127,4)), t.gain / 100.0)
                merged.add(AimProfile(
                    id = imp.id,
                    label = imp.name,
                    badge = StrVault.d(40897, byteArrayOf(58,-28,99,-67,115,-42,-103,-93,51,12,58,24,107,-88,-25,86,-100,-54,-80,-80,117,-29,33,22,87)),
                    desc = ("Импорт • Резк. " + ((gStr).toString()) + StrVault.d(14000, byteArrayOf(-20,-12,-13,115,100,88,-11,52,43,100,92,105,104,-39,26,65)) + ((t.chunk).toString()) + StrVault.d(60052, byteArrayOf(-111,65,-119,-22,-75,48,21,78,90,45,-109,81,96)) + ((t.predict).toString()) + StrVault.x(40286, byteArrayOf(-24,59,-105,117,-99,37,-21), byteArrayOf(29,-94,-18,-54,104,-107,53)) + ((t.phaseLead).toString()) + "%")
                ))
            }
            applyProfileOrder(merged)
        } catch (_: Throwable) {
            val merged = ArrayList<AimProfile>(defaultProfiles)
            loadImportedProfiles().forEach { imp ->
                val t = readProfileTuning(imp.id)
                val gStr = String.format(Locale.US, StrVault.k(688912305, 22609703, byteArrayOf(-64,38,-105,-115)), t.gain / 100.0)
                merged.add(AimProfile(
                    id = imp.id,
                    label = imp.name,
                    badge = StrVault.m(1457489185, byteArrayOf(57,50,-58,-44,119,107,79,-29,24,-80,121,3,90,124,-74,-47,127,49,-3,46,33,84,24,121,64)),
                    desc = ("Импорт • Резк. " + ((gStr).toString()) + StrVault.d(40123, byteArrayOf(111,-30,-43,-51,107,78,119,33,-31,53,-12,-95,50,-78,111,116)) + ((t.chunk).toString()) + StrVault.m(1911523786, byteArrayOf(120,65,-46,-19,-33,39,-51,-60,60,-97,117,-2,-7)) + ((t.predict).toString()) + StrVault.d(3493, byteArrayOf(38,-51,73,118,46,-105,60,-93,110,12,-81,-113,114,-109)) + ((t.phaseLead).toString()) + "%")
                ))
            }
            applyProfileOrder(merged)
        }
    }

    private fun populateProfileCards(container: LinearLayout, profiles: List<AimProfile>, animate: Boolean = true) {
        container.removeAllViews()
        profileCardViews.clear()

        profiles.forEach { prof ->
            val isAdaptive = prof.id == StrVault.x(49348, byteArrayOf(38,-94,-4,84,15,73), byteArrayOf(-28,122,-82,-34,117,118,13))
            val isCustom = prof.id == StrVault.m(1277253451, byteArrayOf(119,123,94,95,-86,-99,116,127,-24,75,-54))
            val isImported = prof.id.startsWith(StrVault.k(237918014, 338441353, byteArrayOf(-82,65,-29,-40)))
            val isCalibrated = prefs.getBoolean(StrVault.k(461448044, 1480703728, byteArrayOf(44,104,114,27,14,-83,8,-96,39,111,-24,-107,-29,-128,24,81,41,47,25)), false)
            val displayTitle = if (isCustom) {
                "Свой: " + getCustomProfileDisplayName().ifBlank { "профиль" }
            } else {
                prof.label
            }
            val displayDesc = if (isAdaptive && isCalibrated) {
                val sharpPct = readPersistedInt(StrVault.m(1533845711, byteArrayOf(-127,91,-97,-80,18,-111,84,-33,117,38,6,-119,-13,-99,-77,9,5,-75,54,112,3,63,-1)), 100).coerceIn(0, 200)
                "Настроен под твоё устройство · резкость " + sharpPct + "%"
            } else {
                prof.desc
            }

            val card = GleamConfigCardLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(14), dp(14), dp(14))
                setOnClickListener {
                    if (!allowUiAction("preset_card", 480L)) return@setOnClickListener
                    selectTeleportPreset(prof.id, silent = false)
                }
            }
            val leftCol = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86) }
            val titleTv = TextView(activity).apply {
                text = displayTitle
                setTextColor(Color.WHITE)
                textSize = 15.5f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
            }
            leftCol.addView(titleTv)

            if (prof.badge.isNotEmpty()) {
                val badgeTv = TextView(activity).apply {
                    text = prof.badge
                    setTextColor(Color.WHITE)
                    textSize = 10f
                    tag = StrVault.k(275415669, 1562261067, byteArrayOf(-38,-74,37,-13,-16,-11,-50,77,17))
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
                    setTextColor(Color.argb(190, 232, 242, 255))
                    textSize = 12f
                    maxLines = 3
                    ellipsize = TextUtils.TruncateAt.MARQUEE
                    setLineSpacing(dpf(1.5f), 1f)
                }
                leftCol.addView(descTv, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(5) })
            }
            card.addView(leftCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(10) })

            if (!uiEditMode && isAdaptive) {
                val recalibBtn = TextView(activity).apply {
                    text = "✦"
                    setTextColor(theme().accentBright)
                    textSize = 14f
                    gravity = Gravity.CENTER
                    applyGlass(this, GlassKind.SPHERE, 999, 1f)
                    setOnClickListener { openAdaptiveOverlay() }
                }
                attachSpringPress(recalibBtn, 0.92f)
                card.addView(recalibBtn, LinearLayout.LayoutParams(dp(30), dp(30)).apply { marginEnd = dp(6) })
            }
            val arrow = TextView(activity).apply {
                text = "→"
                setTextColor(Color.WHITE)
                textSize = 14f
                gravity = Gravity.CENTER
                applyGlass(this, GlassKind.SPHERE, 999, 1f)
            }
            card.addView(arrow, LinearLayout.LayoutParams(dp(30), dp(30)))

            if (uiEditMode) {
                card.setOnClickListener(null)
                attachProfileCardHoldDrag(card, container, prof.id)
            } else {
                attachSpringPress(card, 0.97f)
                card.isLongClickable = true
                card.setOnLongClickListener {
                    openConfigHoldPromptModal(prof.id)
                    true
                }
            }
            profileCardViews[prof.id] = card
            container.addView(card, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(5) })
        }
        refreshPresetBadgesAndHighlights()
        if (animate) animateStaggeredEntrance(container)
    }

    private fun editorScopeNoteText(): String = when {
        currentPresetId == "custom_user" -> "Ползунки «Своего профиля» настраивают системный 1:1 режим без ускорения: порог старта и ступенчатый InputReader."
        currentPresetId.startsWith("imp_") -> "Импортированный профиль работает в системном режиме 1:1 без ускорения."
        else -> "Текущий профиль работает на готовом системном режиме 1:1 с полным сбросом предыдущего при переключении."
    }

    private fun updateDemonControlsState() {
        val demonReady = isDemonPresetId(currentPresetId) && hasUserSelectedPreset && isMainTeleportOn
        demonPowerRowView?.alpha = if (demonReady) 1f else 0.50f
        editorScopeNoteTv?.text = editorScopeNoteText()
    }

    private fun profileSetupHintText(): String {
        if (!hasUserSelectedPreset) return "Выберите профиль — все профили работают в чистом 1:1 с нулевым ускорением и автоматически сбрасывают предыдущий при переключении."
        return when {
            currentPresetId == "adaptive_auto" -> "«Телепорт · Макс 1:1»: InputReader (int2/int1) + TouchInputMapper + 360 Гц + Max Hz. В игре: ускорение 0.00 · сглаживание 0.00."
            currentPresetId == "hyper_direct" -> "«Срыв · Резкий 1:1»: линейный TouchInputMapper + 360 Гц без ступенек. В игре: ускорение 0.00 · сглаживание 0.00."
            currentPresetId == "rog_phone" -> "«Баланс · Сухой 1:1»: 240 Гц без нагрева и без ускорения. В игре: ускорение 0.00 · сглаживание 0.00."
            currentPresetId == "ios_smooth" -> "«Чистый 1:1 · Сток»: все флаги device_config и OEM-бусты очищены. В игре: ускорение 0.00 · сглаживание 0.00."
            currentPresetId == "custom_user" -> "«Свой профиль»: 0 ускорения, ползунок «Куски» от 15 включает InputReader (int2/int1)."
            currentPresetId.startsWith("imp_") -> "Импортированный профиль · чистый 1:1 без ускорения."
            else -> "Выберите профиль наводки."
        }
    }

    private fun refreshPresetBadgesAndHighlights() {
        profileCardViews.forEach { (id, view) ->
            applyGlass(view, if (hasUserSelectedPreset && id == currentPresetId) GlassKind.ACTIVE else GlassKind.CARD, 24, 1f)
        }
        shelfCardViews.forEach { (k, view) ->
            val pid = k.substringBeforeLast(StrVault.m(579665412, byteArrayOf(23)))
            applyGlass(view, if (hasUserSelectedPreset && pid == currentPresetId) GlassKind.ACTIVE else GlassKind.CARD, 22, 1f)
        }
        profileSetupHintTv?.text = profileSetupHintText()
        updateDemonControlsState()

        if (!hasUserSelectedPreset) {
            liveScaleChip?.text = "Профиль не выбран"
            heroPresetTitle?.text = "Выберите профиль наводки ниже — и можно играть"
            activeConfigEditorBadge?.text = "Не выбран"
            activeConfigEditorHeader?.text = "Профиль не выбран — выберите стиль выше"
            return
        }

        val chipTxt: String
        val subTxt: String
        val profTxt: String
        when {
            currentPresetId == "adaptive_auto" -> {
                chipTxt = "Телепорт · Макс 1:1"
                subTxt = "Макс резкость 1:1 без демона для всех шутеров (480 Гц · 0 ускорения). В игре: ускорение 0.00 · сглаживание 0.00."
                profTxt = "Телепорт · Макс 1:1 · все шутеры"
            }
            currentPresetId == "hyper_direct" -> {
                chipTxt = "Резкий · 0 ускорения"
                subTxt = "Мгновенный импульсный срыв 1:1 без ускорения (360 Гц · все шутеры). В игре: ускорение 0.00 · сглаживание 0.00."
                profTxt = "Срыв · Резкий 1:1 · все шутеры"
            }
            currentPresetId == "ios_smooth" -> {
                chipTxt = "Плавный 1:1"
                subTxt = "Плавное ведение прицела без рывков. Работает 0 ускорения."
                profTxt = "Плавный 1:1 · 0 ускорения"
            }
            currentPresetId == "rog_phone" -> {
                chipTxt = "Мягкий · плавный контроль"
                subTxt = "Мягкое ведение и анти-тремор для точной стрельбы. Работает 0 ускорения."
                profTxt = "Мягкий · плавный контроль"
            }
            currentPresetId == "custom_user" -> {
                val cname = getCustomProfileDisplayName().ifBlank { "Свой профиль" }
                chipTxt = cname
                subTxt = "Ручная настройка прицела. Работает 0 ускорения."
                profTxt = cname
            }
            currentPresetId.startsWith("imp_") -> {
                val iname = findImportedProfileMeta(currentPresetId)?.name ?: "Импорт"
                chipTxt = iname
                subTxt = "Импортированный профиль наводки."
                profTxt = iname
            }
            else -> {
                chipTxt = "Профиль"
                subTxt = "Выбранный профиль наводки."
                profTxt = "Профиль"
            }
        }
        liveScaleChip?.text = chipTxt
        heroPresetTitle?.text = subTxt
        profDeviceModeText?.text = profTxt
    }

    private fun selectTeleportPreset(presetId: String, silent: Boolean) {
        // First (adaptive) profile must run the finger-swipe calibration first:
        // open it instead of silently enabling the profile. After calibration
        // completes it calls selectTeleportPreset again with the calibrated flag set.
        val adaptiveId = StrVault.x(49348, byteArrayOf(38,-94,-4,84,15,73), byteArrayOf(-28,122,-82,-34,117,118,13))
        val adaptiveCalibrated = prefs.getBoolean(StrVault.k(461448044, 1480703728, byteArrayOf(44,104,114,27,14,-83,8,-96,39,111,-24,-107,-29,-128,24,81,41,47,25)), false)
        if (!silent && presetId == adaptiveId && !adaptiveCalibrated) {
            openAdaptiveOverlay()
            return
        }
        // A selected profile always counts as an explicit user choice (e.g. the quick "Резкий" action),
        // otherwise setMainEnginePower(true, silent = true) would silently refuse to start the engine.
        hasUserSelectedPreset = true
        prefs.edit().putBoolean("tp_user_selected_preset_v339", true).commit()
        val resolved = if (isValidProfileId(presetId)) presetId else StrVault.m(1807116914, byteArrayOf(88,20,67,-128,-41,-18,88,50,-21,-61,58,-45))
        currentPresetId = resolved
        isPadModeEnabled = false
        if (isDemonPresetId(resolved)) {
            // DEMON profile is daemon-only: daemon auto-enables with it.
            chunkDaemonEnabled = true
            prefs.edit().putBoolean("tp_chunk_daemon_pref", true).commit()
            setSyncedToggleProgrammatic("tp_chunk_daemon_ui", true)
        } else {
            chunkDaemonEnabled = false
            prefs.edit().putBoolean("tp_chunk_daemon_pref", false).commit()
            setSyncedToggleProgrammatic("tp_chunk_daemon_ui", false)
        }
        savePersistedStr(StrVault.k(16145368, 1471182067, byteArrayOf(-39,6,103,-8,-35,65,-123,-108,82,-115,49,-100,-67)), resolved)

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
            showToast("Выбран профиль: " + (profDeviceModeText?.text ?: ""))
        }
    }


    private fun toggleMainEnginePowerBtn() {
        val now = System.currentTimeMillis()
        if (now - lastToggleAt < 200L) return
        lastToggleAt = now
        setMainEnginePower(!isMainTeleportOn, silent = false)
    }

    private fun setMainEnginePower(turnOn: Boolean, silent: Boolean) {
        if (turnOn && !hasUserSelectedPreset) {
            isMainTeleportOn = false
            refreshPowerStateUi(animate = false)
            if (!silent) showSelectConfigFirstModal(false)
            return
        }
        if (turnOn && !bridge.isShizukuReady()) {
            isMainTeleportOn = false
            chunkDaemonEnabled = false
            prefs.edit().putBoolean("tp_main_engine_on_v339", false).putBoolean("tp_chunk_daemon_pref", false).commit()
            refreshPowerStateUi(animate = false)
            // Always request the permission (system dialog when binder is alive,
            // guide modal when Shizuku itself is off) — even for silent callers
            // like profile picking, otherwise the tap looks like it worked.
            ensureShizukuOrRequest("запуска Teleport")
            return
        }
        if (turnOn) userExplicitlyTurnedOff = false else if (!silent) userExplicitlyTurnedOff = true
        if (turnOn && !bridge.isNativeSessionVerifiedJs()) {
            if (!bridge.tryRestoreNativeSessionAfterRecovery()) {
                val savedKey = bridge.getSavedKey()
                if (savedKey.isNullOrBlank()) {
                    showAuthScreen(StrVault.d(36374, byteArrayOf(22,-121,-123,123,114,57,19,100,52,-80,44,82,36,18,89,-116,-35,-76,89,-66,-61,22,-94,85,70,86,-119,-20,56,-52,64,-49,28,-103,-79,-35,5,-21,0,-11,-68,42,81,15,69,126,-31,37,-75,124,84,-94)))
                    return
                }
                showToast(StrVault.m(1940724164, byteArrayOf(-39,-82,-19,-17,-8,-118,58,-37,113,-125,65,-75,30,44,-99,36,16,-36,-68,57,57,3,93,81,-96,-31,98,-83,17,69,77,-66,2,39,-56,-50)))
                runBg {
                    val res = bridge.verifyLicenseKey(savedKey)
                    mainHandler.post {
                        if (destroyed) return@post
                        if (res.startsWith(StrVault.k(1302493675, 1056726538, byteArrayOf(-72,0,59))) && bridge.isNativeSessionVerifiedJs()) {
                            setMainEnginePower(true, silent)
                        } else if (res.startsWith(StrVault.x(37321, byteArrayOf(59,52,41), byteArrayOf(73,-28,-103,43))) || res.startsWith(StrVault.m(666412298, byteArrayOf(15,-13,44,20,-20,77,90,65)))) {
                            showAuthScreen(res.substringAfter(StrVault.k(451359228, 1219393535, byteArrayOf(-39)), StrVault.x(15845, byteArrayOf(-31,66,-21,95,62,86,61,-33,61,-65,43,18,25,-127,110,65,52,-9,110,122,56,36,99,50,101,-85,-98,-46,-39,-10,123,15), byteArrayOf(3,-94,-37,-126,-108,-91,-93,-121,84,-60,24,-80,124,31,91,16,33,-20,-118,112,-115,-108,29,84,-65,-83,-49,50,-54,-68,3,-1,-45))))
                        } else {
                            showToast(res.substringAfter(StrVault.m(1278944350, byteArrayOf(-60)), StrVault.k(1026387358, 708053615, byteArrayOf(-62,98,-25,100,79,36,45,49,-33,-43,-108,112,-33,-76,69,-118,-74,-67,121,28,-58,67,-89,28,-51,-104,-49,126,110,-48,0,71,-12,17,-94,37,-90,-82,-111,-33,88,-21,-9,-82,56,-86,-45,18,49,55,58,3,24,75,15,-72,-92,48,82,-6,-85,-9,40,-65,-106,-30,-98))))
                        }
                    }
                }
                return
            }
        }
        isMainTeleportOn = turnOn
        if (!turnOn) {
            chunkDaemonEnabled = false
            prefs.edit().putBoolean("tp_chunk_daemon_pref", false).apply()
        } else {
            chunkDaemonEnabled = isDemonPresetId(currentPresetId)
        }
        prefs.edit().putBoolean("tp_main_engine_on_v339", turnOn).commit()
        savePersistedStr(StrVault.x(34048, byteArrayOf(-86,-13,-64,52,121,101,72,-106), byteArrayOf(83,-86,-67,-3,-80,-104,-15,-122,9)), if (turnOn) StrVault.m(2017150044, byteArrayOf(-94,-115)) else StrVault.k(479145812, 153757644, byteArrayOf(127,16,-59)))
        refreshPowerStateUi()
        if (turnOn) {
            pushStartAndParamsToBridge()
            TeleportNotifControl.showActive(activity, currentPresetId)
        } else {
            runBg {
                com.teleport.so2.p0.TeleportEngine.setChunkDaemonEnabled(false)
                bridge.stopTeleport()
            }
            TeleportNotifControl.dismiss(activity)
        }
        if (!silent) {
            persistMasterConfigSilent()
            showToast(if (turnOn) StrVault.d(36411, byteArrayOf(63,103,57,11,64,-93,-127,-68,109,107,98,-89,8,98,-42,51,95,58,-122,-68,-78,-78,125,-44,73,-16,42,28,79,-67)) else StrVault.d(36448, byteArrayOf(-112,1,-128,-47,-45,-48,-103,-58,-107,4,50,-111,-2,72,76,-123,-50,3,-62,103,75,-6,-71,-124,104,93,-75,-82,56,76,123,-119,-122,90,-117,-123,-51,-80,-113,77,-64,5,95,-31,-52,39,-69,-111,108,126,-102,35,-23,-69,-30,52,-120,14,61,-19,60,-13,46,-20,65,-117,102,16,43,60,40,71)))
        }
    }

    private fun refreshPowerStateUi(animate: Boolean = true) {
        heroStateWord?.apply {
            text = if (isMainTeleportOn) "Включён" else "Выключен"
            setTextColor(if (isMainTeleportOn) Color.parseColor("#30D158") else Color.argb(205, 235, 245, 255))
        }
        heroMasterSwitchRender?.invoke(isMainTeleportOn, animate)
        setSyncedToggleProgrammatic("tp_chunk_daemon_ui", hasUserSelectedPreset && isMainTeleportOn && chunkDaemonEnabled && isDemonPresetId(currentPresetId))
        heroPowerBtn?.apply {
            text = if (isMainTeleportOn) "Остановить движок" else "Включить движок"
            applyGlass(this, if (isMainTeleportOn) GlassKind.DANGER else GlassKind.ACTIVE, 999, 1f)
        }
        updateDemonControlsState()
    }

    private fun pushStartAndParamsToBridge() {
        val preset = currentPresetId
        val wantDaemon = hasUserSelectedPreset && isMainTeleportOn && chunkDaemonEnabled && isDemonPresetId(preset)
        setSyncedToggleProgrammatic("tp_chunk_daemon_ui", wantDaemon)
        com.teleport.so2.p0.TeleportEngine.setChunkPowerPct(chunkPowerPct)
        val t = readProfileTuning(preset)
        runBg {
            // Seed live tuning before start so the first commit of a custom/non-daemon
            // profile already builds its system touch profile with these values.
            pushTuningToBridgeSync(t, pushNow = false)
            // Order matters: activate the profile first so the engine knows that only
            // DEMON may own the relay daemon, then enable/disable the daemon.
            bridge.startTeleport(preset)
            com.teleport.so2.p0.TeleportEngine.setChunkDaemonEnabled(wantDaemon)
            // startTeleport establishes the engine's active profile first; only then
            // hydrate/push this profile's tuning so ownership cannot point at the
            // previously selected preset.
            pushTuningToBridgeSync(t, pushNow = true)
        }
    }


    private fun crosshairTypeLabel(t: String): String = when (t) {
        StrVault.x(21832, byteArrayOf(112,-22,-15,18), byteArrayOf(83,-83,42,122)) -> StrVault.d(36633, byteArrayOf(90,-83,-116,-34,-18,52,-54,20,-80,71,85,26,-121,-90,-126,57,-92,-20,-122,-32,9,-71,-8))
        StrVault.m(2132398177, byteArrayOf(13,36,93)) -> "Точка"
        StrVault.k(1736255449, 374448875, byteArrayOf(36,-101,68,-14,-86,-26)) -> "Т-образ"
        StrVault.x(11527, byteArrayOf(-33,-70,61), byteArrayOf(-19,6,60,-84)) -> "Уголки"
        StrVault.d(7777, byteArrayOf(-98,-6,-88,-98,-92,122)) -> "Круг"
        StrVault.d(7777, byteArrayOf(-98,-6,-88,-98,-92,122,53,58,10)) -> "Круг·точка"
        StrVault.d(7777, byteArrayOf(27,-16,118)) -> "Квадрат"
        StrVault.d(7777, byteArrayOf(-98,127,-25,-1,110,-100,-61)) -> "Шеврон"
        StrVault.d(7777, byteArrayOf(-107)) -> "X"
        StrVault.d(7777, byteArrayOf(-98,1,-119,78,-13,-9,70,-111)) -> "Кастом"
        StrVault.d(7777, byteArrayOf(-98,-66,45,-31,55,-110,108)) -> "Фигура"
        else -> "Крест"
    }

    private fun setCrosshairColor(hex: String) {
        chColorHex = hex.uppercase(Locale.US)
        savePersistedStr(StrVault.m(76479442, byteArrayOf(-71,-35,85,-44,11,38,122,5)), chColorHex)
        persistMasterConfigSilent()
        refreshCrosshairUiState()
        syncCrosshairConfig(silent = false)
    }

    private fun setCrosshairMode(mode: String) {
        chType = mode
        savePersistedStr(StrVault.k(98727047, 568945155, byteArrayOf(16,26,-83,119,-65,38,24)), chType)
        persistMasterConfigSilent()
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
            val active = (key == chType) || (chType == StrVault.x(61528, byteArrayOf(-86,65,91,95), byteArrayOf(-86,97,-120,75)) && key == StrVault.m(191863103, byteArrayOf(9,-60,-40,101,-122)))
            applyGlass(tile, if (active) GlassKind.ACTIVE else GlassKind.CARD, 18, 1f)
        }
        subBoxCrossLines?.let { applyGlass(it, if (chType == StrVault.k(1240230370, 849364349, byteArrayOf(105,-72,-33,58,42))) GlassKind.ACTIVE else GlassKind.CARD, 18, 1f) }
        subBoxCenterDot?.let { applyGlass(it, if (chType == StrVault.x(56139, byteArrayOf(-126,-95,107,39), byteArrayOf(-6,89,-124,53))) GlassKind.ACTIVE else GlassKind.CARD, 18, 1f) }
        chModeRightLabel?.text = crosshairTypeLabel(chType)
        crosshairStateChip?.text = if (chEnabled) StrVault.d(36818, byteArrayOf(0,-9,-91,-110,-62,-79)) else StrVault.d(36855, byteArrayOf(-71,-16,3,-122,-32,111,-31,-61))
        chPreviewCanvas?.invalidate()
    }

    private fun pushCrosshairIpcNow() {
        if (destroyed) return
        val len = sliderValues[StrVault.m(1827980882, byteArrayOf(11,29,70,76,51,-70,-92,-93,2))] ?: 8
        val thick = sliderValues[StrVault.k(1791959983, 692853492, byteArrayOf(-103,79,-111,85,6,118,9,19,-45,0,81))] ?: 3
        val gap = sliderValues[StrVault.x(49055, byteArrayOf(-86,19,-67,32), byteArrayOf(113,-28,-109,47,48))] ?: 3
        val dot = sliderValues[StrVault.m(2002128204, byteArrayOf(-121,78,-76,-102,120,-23,100,-87,-14))] ?: 3
        val op = sliderValues[StrVault.k(1829674951, 253246167, byteArrayOf(-57,78,109,-24,-110,39,10,-44))] ?: 100
        if (!chEnabled) {
            bridge.updateCrosshair(StrVault.m(1383415431, byteArrayOf(16,54,67)))
        } else {
            bridge.updateCrosshairAdvanced(chType, chColorHex, op, len, thick, gap, dot, chOutline)
        }
    }

    private fun syncCrosshairConfig(silent: Boolean) {
        val len = sliderValues[StrVault.m(1018434856, byteArrayOf(-31,-55,-115,126,111,-28,-30,23,-125))] ?: 8
        val thick = sliderValues[StrVault.k(1586625613, 1955909490, byteArrayOf(-102,-128,62,-100,102,-34,124,70,-115,-48,40))] ?: 3
        chSizeReadout?.text = (StrVault.d(52586, byteArrayOf(-8,57)) + ((len).toString()) + StrVault.k(2019398827, 1785401275, byteArrayOf(77,64,-8,-92)) + ((thick).toString()) + StrVault.k(426470464, 847990958, byteArrayOf(-7,118,11)))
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
        val stAvail = !deviceCaps.probed || deviceCaps.stretchAvailable
        curRatioBadge?.text = if (stAvail) ratio else "Недоступно"
        stretchBtnLabel?.text = if (stAvail) ("Запустить кнопку T · " + ratio) else "Недоступно на устройстве"
        stretchPreviewBox?.setRatio(ratio, animate = !silent)
        ratioTabIsShrink = ratio.startsWith(StrVault.k(254969737, 1061907502, byteArrayOf(59,-21,-121,-110,92,54,-113)))
        if (!silent) {
            savePersistedBool(StrVault.x(14920, byteArrayOf(106,68,83,22,-92,-11,-105,78), byteArrayOf(111,-124,-79,3,-23,69,-22,23)), ratioTabIsShrink)
            savePersistedStr(StrVault.m(68394699, byteArrayOf(-25,-90,19,108,-53,86,123,122,-37,44,42,-25,123)), ratio)
            bridge.startTeleport("SET_RATIO:" + ratio)
            persistMasterConfigSilent()
            showToast((StrVault.k(1256163623, 817497891, byteArrayOf(-12,-99,-41,-115,43,-30,94,74,65,35,69,23,108,-48,-59,-12,119,-13,0,27,24,99,78,1,37,-13,-52,61,72,4,-73,-27,10,-117,-12,16,127,-25,24)) + ((ratio).toString())))
        }
    }


    private fun formatBlurryGfxBadge(): String {
        val caps = deviceCaps
        val anyAvail = !caps.probed || caps.canBlurry(blurryGfxRenderScale, universalGfxDownscale)
        if (!anyAvail && !blurryGfxEnabled) return "Недоступно"
        if (!blurryGfxEnabled) return "Выкл"
        val modeName = if (plasticineMode) "Пластилин" else "Кубики"
        return if (blurryGfxRenderScale < 100) "$modeName · ${blurryGfxRenderScale}%" else modeName
    }

    private fun formatBlackSkyCompactLine(): String {
        val caps = deviceCaps
        if (caps.probed && !caps.blackSkyAvailable) return StrVault.k(1635385721, 250857366, byteArrayOf(101,-17,-46,-125,-90,126,-116,126,125,-92,-65,-45,114,-40,75,-28,63,-51,-102,82))
        return if (blackSkyEnabled) StrVault.m(1392791818, byteArrayOf(126,32,-87,-25,2,14,105,-80,-19,-107,92,87,-100,-12)) else StrVault.d(32638, byteArrayOf(111,101,-44,-18,-14,15,-95,44,-58,34,-87,18,101,-31,-26,105,-101,17))
    }

    private fun rasterizeAppIconSafe(dr: Drawable?, sizePx: Int): Bitmap? {
        if (dr == null || sizePx <= 0) return null
        return try {
            val s = sizePx.coerceIn(32, 80)
            val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            dr.setBounds(0, 0, s, s)
            dr.draw(c)
            bmp
        } catch (_: Throwable) {
            null
        }
    }

    private fun refreshBlurryTargetIconAsync() {
        val pkg = blurryTargetPkg
        val iv = blurryAppPickerIconIv ?: return
        val cached = cachedInstalledApps?.firstOrNull { it.pkg == pkg }?.iconBmp
        if (cached != null && !cached.isRecycled) {
            iv.setImageBitmap(cached)
            return
        }
        val iconPx = dp(32).coerceIn(48, 80)
        runBg {
            val bmp = try {
                val dr = try {
                    activity.packageManager.getApplicationIcon(pkg)
                } catch (_: Throwable) {
                    try { activity.packageManager.defaultActivityIcon } catch (_: Throwable) { null }
                }
                rasterizeAppIconSafe(dr, iconPx)
            } catch (t: Throwable) {
                SafeDiagLogger.recordError(StrVault.k(1258886501, 621251299, byteArrayOf(-16,-69,115,-77,-118,22,-34,-35)), (StrVault.m(162420890, byteArrayOf(-128,-110,27,94,-128,-102,91,19,-112,-45,-17,-48,-34,122,-98,-118,-118,109)) + ((pkg).toString()) + ")"), t)
                null
            }
            mainHandler.post {
                if (!destroyed && blurryTargetPkg == pkg && bmp != null && !bmp.isRecycled) {
                    blurryAppPickerIconIv?.setImageBitmap(bmp)
                }
            }
        }
    }

    private fun toggleBlurryAppDropdown() {
        try {
            setBlurryAppDropdownOpen(!blurryAppDropdownOpen)
        } catch (t: Throwable) {
            SafeDiagLogger.recordError(StrVault.d(32028, byteArrayOf(-66,7,-96,62,-9,-32,87,-39,49,24)), StrVault.k(872620829, 22574551, byteArrayOf(-31,42,-97,125,-32,-109,13,24,10,9,-99,35,-59,116,-19,-66,-110,-83,-45,-100,-60,-16,32,-33,-96,-109,96,68,-56,39)), t)
            showToast(StrVault.d(46986, byteArrayOf(81,47,68,17,-101,-127,69,26,47,-60,55,37,120,101,46,-26,55,-62,28,-63,-111,-70,94,-90,97,8,-93,-50,17,-72,-67,26,-42,41,-55,-35,-115,-26,-32,-105,-15,98,-30,122,-81,-5,87,-93,-102,-52,76,-123,-71,99,-117,-42,78,-94,96,66,75,-28,9,120,-62,-9,-33,53,85,90,92,-19,34,-30,80)))
        }
    }

    private fun setBlurryAppDropdownOpen(open: Boolean) {
        val row = blurryAppDropdownOuterRow ?: return
        val chev = blurryAppPickerChevronTv
        blurryAppDropdownOpen = open
        cancelImmuneTween(row)
        chev?.let { c ->
            SpringAnimation(c, DynamicAnimation.ROTATION, if (open) 180f else 0f).apply {
                spring.stiffness = IosSpringPhysics.stiffnessForResponse(0.28f)
                spring.dampingRatio = 0.80f
                start()
            }
        }
        val cachedCount = cachedInstalledApps?.size ?: 8
        val approxRows = ((cachedCount + 1) / 2).coerceAtLeast(1)
        val targetH = (approxRows * dp(50) + dp(14)).coerceIn(dp(70), dp(226))
        if (open) {
            populateBlurryAppDropdownAsync()
            val startH = if (row.visibility == View.VISIBLE && row.height > 1) row.height else 1
            row.visibility = View.VISIBLE
            row.alpha = 0f
            row.translationY = -dpf(8f)
            row.layoutParams.height = startH
            row.requestLayout()
            runImmuneTween(
                key = row,
                durationMs = if (uiStyleMode == UiStyleMode.MATERIAL3) 240L else 260L,
                interpolator = if (uiStyleMode == UiStyleMode.MATERIAL3) M3DesignSystem.emphasizedDecelerate() else IosSpringPhysics.iosSheetCurve(),
                onUpdate = { p ->
                    row.layoutParams.height = (startH + (targetH - startH) * p).roundToInt().coerceAtLeast(1)
                    row.alpha = (p * 1.35f).coerceIn(0f, 1f)
                    row.translationY = -dpf(8f) * (1f - p)
                    row.requestLayout()
                },
                onEnd = {
                    row.layoutParams.height = ViewGroup.LayoutParams.WRAP_CONTENT
                    row.alpha = 1f
                    row.translationY = 0f
                    row.requestLayout()
                    Unit
                }
            )
        } else if (row.visibility == View.VISIBLE) {
            val startH = row.height.coerceAtLeast(1)
            runImmuneTween(
                key = row,
                durationMs = if (uiStyleMode == UiStyleMode.MATERIAL3) 180L else 210L,
                interpolator = if (uiStyleMode == UiStyleMode.MATERIAL3) M3DesignSystem.standardEasing() else IosSpringPhysics.iosSheetCurve(),
                onUpdate = { p ->
                    row.layoutParams.height = (startH * (1f - p)).roundToInt().coerceAtLeast(0)
                    row.alpha = (1f - p * 1.35f).coerceIn(0f, 1f)
                    row.translationY = -dpf(8f) * p
                    row.requestLayout()
                },
                onEnd = {
                    row.visibility = View.GONE
                    row.layoutParams.height = ViewGroup.LayoutParams.WRAP_CONTENT
                    row.alpha = 1f
                    row.translationY = 0f
                }
            )
        }
    }

    private fun populateBlurryAppDropdownAsync() {
        val listCol = blurryAppListCol ?: return
        val cached = cachedInstalledApps
        if (cached != null) {
            renderBlurryAppDropdownItems(listCol, cached)
            return
        }
        listCol.removeAllViews()
        listCol.addView(TextView(activity).apply {
            text = StrVault.k(1843284971, 1872468913, byteArrayOf(-37,117,-94,60,-73,82,100,68,99,84,-93,-39,-75,18,-3,-90,-109,-84,23,-30,77,1,90,56,23,-92,45,-11,-98,70,-2,-118,53,-43,-35,64,111,-46,-11,-25))
            setTextColor(Color.argb(190, 215, 230, 248))
            textSize = 11f
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(14), dp(8), dp(14))
        })
        if (loadingInstalledApps) return
        loadingInstalledApps = true
        val iconPx = dp(26).coerceIn(40, 64)
        runBg(onRejected = { loadingInstalledApps = false }) {
            val loaded = try {
                queryInstalledLauncherApps(iconPx)
            } catch (t: Throwable) {
                SafeDiagLogger.recordError(StrVault.d(11593, byteArrayOf(123,-49,48,-18,118,105,14,114,-21,73)), StrVault.d(34095, byteArrayOf(37,-22,42,41,-111,17,-89,87,72,105,-23,-40,11,28,23,-34,42,20,38,106,40,76,106,-94,95,85,-88,70,-54,28,-82,-1,122)), t)
                listOf(InstalledAppEntry(StrVault.x(27179, byteArrayOf(106,-28,47,-59,-58,-20,38,94,-47,-19,-91), byteArrayOf(60,27,-114,57,-71,-65,-31,2,6,31,113)), StrVault.m(432776590, byteArrayOf(83,-37,-5,122,-93,-76,-2,13,58,-81)), null, true))
            } finally {
                loadingInstalledApps = false
            }
            cachedInstalledApps = loaded
            SafeDiagLogger.logAction(StrVault.d(34055, byteArrayOf(-62,72,60,-20,-31,81,-48,-70,-35,42)), (StrVault.k(721461718, 2067461887, byteArrayOf(-21,-81,97,103,59,-9,73)) + ((loaded.size).toString()) + StrVault.d(24829, byteArrayOf(-127,-62,-107,-27,38))))
            mainHandler.post {
                if (destroyed) return@post
                try {
                    blurryAppListCol?.let { col -> renderBlurryAppDropdownItems(col, loaded) }
                    refreshBlurryTargetIconAsync()
                } catch (t: Throwable) {
                    SafeDiagLogger.recordError(StrVault.x(32378, byteArrayOf(-58,50,-45,-126,-66), byteArrayOf(79,26,47,42,88)), StrVault.m(114888582, byteArrayOf(115,33,-5,40,-21,-55,-117,50,-73,70,-36,41,-61,115,-16,47,18,-92,9,6,-110,-15,72,14,68,-64,79)), t)
                }
            }
        }
    }

    private fun queryInstalledLauncherApps(iconPx: Int): List<InstalledAppEntry> {
        val pm = activity.packageManager
        val selfPkg = activity.packageName
        val intent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolved = try {
            if (Build.VERSION.SDK_INT >= 33) {
                pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, 0)
            }
        } catch (t: Throwable) {
            SafeDiagLogger.recordError(StrVault.m(1908172473, byteArrayOf(62,2,-9,-61,78,102,-19,87,-62,70)), StrVault.k(967368090, 599683152, byteArrayOf(97,-36,116,-8,74,58,103,102,26,125,-66,119,-93,118,-81,126,122,-75,-13,88,53,-112,61,35,-58,94,63,-82)), t)
            emptyList()
        }
        val seen = HashSet<String>()
        val items = ArrayList<InstalledAppEntry>(resolved.size.coerceAtMost(180))
        for (ri in resolved) {
            try {
                val ai = ri.activityInfo?.applicationInfo ?: continue
                val pkg = ai.packageName ?: continue
                if (pkg == selfPkg || pkg == StrVault.x(47965, byteArrayOf(47,-73,89,126,-18,-81,-67,88,-27,-36,-51,-88,-84), byteArrayOf(-53,28,28,85,-19,-18,-92,-64,119,-80,-40,-98,33)) || pkg == StrVault.m(1904492850, byteArrayOf(-77,-123,-123,-95,-64,31,-50,81,-18,118,-17,86,102,-36,38,-19,123,110,-29,-99)) || pkg == StrVault.k(809858643, 66956610, byteArrayOf(76,-124,106,-94,-25,78,60,117,82,16,91,96,-95,68,29,58,-9,-73))) continue
                if (!seen.add(pkg)) continue
                val lbl = try { ri.loadLabel(pm)?.toString()?.trim().orEmpty() } catch (_: Throwable) { "" }
                    .ifBlank { pkg.substringAfterLast('.') }
                val isGame = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    ai.category == ApplicationInfo.CATEGORY_GAME || ((ai.flags and ApplicationInfo.FLAG_IS_GAME) != 0)
                } else {
                    @Suppress("DEPRECATION")
                    (ai.flags and ApplicationInfo.FLAG_IS_GAME) != 0
                }
                // Rasterize icon into a tiny immutable 40..64px Bitmap (prevents MIUI AdaptiveIconDrawable OOM & shared-callback crashes!)
                val icoBmp = try {
                    rasterizeAppIconSafe(ri.loadIcon(pm), iconPx)
                } catch (_: Throwable) {
                    null
                }
                items.add(InstalledAppEntry(pkg, lbl, icoBmp, isGame))
            } catch (_: Throwable) {}
        }
        if (seen.add(StrVault.x(1380, byteArrayOf(78,-98,12,32,21,-53,-26,-66,-43,-61,-58), byteArrayOf(-83,-68,87,-124,-41,114,95,111,120,-30,15)))) {
            val stBmp = try {
                rasterizeAppIconSafe(pm.getApplicationIcon(StrVault.k(1870322726, 894835250, byteArrayOf(-7,93,118,96,-119,-92,-112,65,-11,60,99,-75,0,-93,115,-25,-61,-115,119,87,114,113))), iconPx)
            } catch (_: Throwable) { null }
            items.add(InstalledAppEntry(StrVault.m(1399901366, byteArrayOf(-125,-57,-39,-80,91,-26,-87,-61,-16,-105,-83,120,-16,41,4,-94,-39,-67,-66,71,-102,-29)), StrVault.m(987031285, byteArrayOf(-62,4,-26,46,93,-106,-93,-75,87,-94)), stBmp, true))
        }
        items.sortWith(compareBy<InstalledAppEntry>(
            { if (it.pkg == blurryTargetPkg) 0 else if (it.pkg == StrVault.k(1529653547, 244618683, byteArrayOf(20,25,6,-90,66,-76,120,71,-91,-75,-35,24,12,-76,29,-91,39,-70,-56,-8,4,-127))) 1 else if (it.isGame) 2 else 3 },
            { it.label.lowercase(Locale.ROOT) }
        ))
        return items
    }

    private fun renderBlurryAppDropdownItems(listCol: LinearLayout, apps: List<InstalledAppEntry>) {
        try {
            listCol.removeAllViews()
            if (apps.isEmpty()) {
                listCol.addView(TextView(activity).apply {
                    text = StrVault.d(37875, byteArrayOf(92,44,-70,119,57,83,97,16,-5,-127,5,-101,-33,119,-101,-42,58,-33,67,-6,-87,-82,-75,35,120,113,-35,-68,-49,-76,-105,12,43,-120,58,-112,-76,99,-4,4))
                    setTextColor(Color.argb(185, 215, 230, 248))
                    textSize = 11f
                    gravity = Gravity.CENTER
                    setPadding(dp(8), dp(14), dp(8), dp(14))
                })
                return
            }
            val rows = apps.chunked(2)
            rows.forEachIndexed { rowIdx, pair ->
                val gridRow = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                pair.forEachIndexed { colIdx, app ->
                    val selected = (app.pkg == blurryTargetPkg)
                    val item = LinearLayout(activity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        minimumHeight = dp(42)
                        setPadding(dp(8), dp(7), dp(8), dp(7))
                        applyGlass(this, if (selected) GlassKind.ACTIVE else GlassKind.CARD, 14, 1f)
                    }
                    val iv = ImageView(activity).apply {
                        scaleType = ImageView.ScaleType.CENTER_CROP
                        LiquidGlassCatalog.clipRounded(this, dpf(7f))
                        val bmp = app.iconBmp
                        if (bmp != null && !bmp.isRecycled) {
                            setImageBitmap(bmp)
                        } else {
                            setBackgroundColor(Color.argb(45, 255, 255, 255))
                        }
                    }
                    item.addView(iv, LinearLayout.LayoutParams(dp(26), dp(26)).apply { marginEnd = dp(7) })
                    item.addView(TextView(activity).apply {
                        text = app.label
                        setTextColor(Color.WHITE)
                        textSize = 11.5f
                        typeface = Typeface.create(activeFont(), if (selected) Typeface.BOLD else Typeface.NORMAL)
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.MARQUEE
                    }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    if (selected) {
                        item.addView(TextView(activity).apply {
                            text = StrVault.x(15177, byteArrayOf(14,67,93))
                            setTextColor(theme().accentBright)
                            textSize = 11.5f
                            typeface = Typeface.create(activeFont(), Typeface.BOLD)
                        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(4) })
                    }
                    item.setOnClickListener {
                        selectBlurryTargetApp(app)
                    }
                    gridRow.addView(item, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                        if (colIdx == 0) marginEnd = dp(6)
                    })
                }
                if (pair.size == 1) {
                    gridRow.addView(View(activity).apply { visibility = View.INVISIBLE }, LinearLayout.LayoutParams(0, dp(1), 1f))
                }
                listCol.addView(gridRow, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { if (rowIdx < rows.lastIndex) bottomMargin = dp(6) })
            }
            val desiredScrollH = (rows.size * dp(50)).coerceIn(dp(56), dp(212))
            (blurryAppDropdownCard?.getChildAt(0) as? ScrollView)?.let { sv ->
                if (sv.layoutParams.height != desiredScrollH) {
                    sv.layoutParams.height = desiredScrollH
                    sv.requestLayout()
                }
            }
        } catch (t: Throwable) {
            SafeDiagLogger.recordError(StrVault.d(54513, byteArrayOf(-88,-42,-124,-118,-53,-34,83,-126,-79,72)), StrVault.d(26521, byteArrayOf(106,97,-108,-86,86,24,51,-59,51,-56,70,49,13,-57,-70,80,-26,-9,-108,95,-46,18,113,-116,17,-56,-5,40,17,39,-44,55,98,-29,38)), t)
        }
    }

    private fun selectBlurryTargetApp(app: InstalledAppEntry) {
        try {
            val changed = (app.pkg != blurryTargetPkg)
            blurryTargetPkg = app.pkg
            blurryTargetLabel = app.label
            savePersistedStr(StrVault.m(1661143250, byteArrayOf(18,110,51,102,-39,8,-44,40,76,85,62,11,100,117,-85,1,69,56,75,101,-38,106,24,-32,-80,114)), app.pkg)
            savePersistedStr(StrVault.m(130922312, byteArrayOf(35,13,-86,60,89,-37,64,48,25,-23,96,-69,98,-87,125,59,-121,-123,85,-52,-120,22,-87,-25,-119,-43,-8,2)), app.label)
            blurryAppPickerLabelTv?.text = app.label
            val bmp = app.iconBmp
            if (bmp != null && !bmp.isRecycled) {
                blurryAppPickerIconIv?.setImageBitmap(bmp)
            }
            setBlurryAppDropdownOpen(false)
            persistMasterConfigSilent()
            SafeDiagLogger.logAction(StrVault.k(1348731991, 460295216, byteArrayOf(-30,-128,61,68,-25,31,-118,-23,56,-48)), (StrVault.x(39337, byteArrayOf(2,94,118,24,9,-2,-44,40), byteArrayOf(-107,111,105,-36,111,48,-7,-59)) + ((app.label).toString()) + StrVault.x(35511, byteArrayOf(-93,54)) + ((app.pkg).toString()) + ")"))
            runBg {
                try {
                    bridge.setBlurryTargetPackage(app.pkg, app.label)
                } catch (t: Throwable) {
                    SafeDiagLogger.recordError(StrVault.k(764010173, 1628990776, byteArrayOf(-126,-40,0,95,94,-106,-11,11,-11,-12)), StrVault.d(33707, byteArrayOf(45,-58,127,87,100,-83,-65,18,82,85,-108,-29,-84,19,-22,17,-90,18,-21,-40,97,-116,-10,73,127,39,-42,51,-99)), t)
                }
                mainHandler.post {
                    if (destroyed) return@post
                    refreshBlurryGraphicsVisuals(animate = false)
                    if (changed && blurryGfxEnabled) {
                        applyBlurryGraphicsFromUi(true)
                    } else {
                        showToast(("Приложение выбрано: " + ((app.label).toString())))
                    }
                }
            }
        } catch (t: Throwable) {
            SafeDiagLogger.recordError(StrVault.k(2065566129, 544474911, byteArrayOf(-16,106,53,-24,63,118,7,83,-33,-125)), StrVault.x(1856, byteArrayOf(45,-105,25,95,-21,57,61,-71,83,60,95,67,108,-66), byteArrayOf(72,88,-108,23,-107,8,-71,-1,-126,-19,-126,96,49,116)), t)
            showToast(StrVault.m(778455591, byteArrayOf(-53,127,117,-66,-113,89,-120,-39,103,-63,-17,45,-30,-126,-115,-126,32,78,104,104,37,69,99,125,-107,70,-49,64,88,92,44,-4,95,30,6,-2,85,-70,67,108,-94,-63,48,-116,3,59,122,20,-64,125,43,72,-19,-12,-21,62,-39,-90,-13,-36,-76,33,8,23,-24,-63,-85,0,-34,29,4,44,-125,56,-71,-53,74,71,121)))
        }
    }

    private fun formatBlurryGfxStatusLine(): String {
        val caps = deviceCaps
        val canRun = !caps.probed || caps.canBlurry(blurryGfxRenderScale, universalGfxDownscale)
        if (!canRun && !blurryGfxEnabled) {
            return "Недоступно · " + caps.blurryReason(blurryGfxRenderScale, universalGfxDownscale)
        }
        val modeName = if (plasticineMode) "Пластилин" else "Кубики"
        val info = "Стиль: $modeName · ${blurryGfxRenderScale}%"
        return if (blurryGfxEnabled) "Включено · $blurryTargetLabel · $info" else "Выключено · $blurryTargetLabel · $info"
    }

    private fun refreshBlurryGraphicsVisuals(animate: Boolean = false) {
        val caps = deviceCaps
        val canBlurryNow = !caps.probed || caps.canBlurry(blurryGfxRenderScale, universalGfxDownscale)
        val canBlackSkyNow = !caps.probed || caps.blackSkyAvailable
        val canUnivNow = !caps.probed || caps.univDownscaleAvailable

        // Only auto-reset saved switches when Shizuku IS connected and proved the hardware lacks the feature.
        // Never erase the user's button memory just because Shizuku hasn't started yet!
        if (caps.probed && caps.shizukuReady && !canBlackSkyNow && blackSkyEnabled) {
            blackSkyEnabled = false
            savePersistedStr(StrVault.m(113410112, byteArrayOf(20,-42,110,-84,62,53,29,114,24,32,59,97,72,16,-97,67,-3)), StrVault.k(1235096636, 1466792085, byteArrayOf(-6)))
        }
        if (caps.probed && caps.shizukuReady && !canUnivNow && universalGfxDownscale) {
            universalGfxDownscale = false
            savePersistedStr(StrVault.x(34245, byteArrayOf(-105,-1,29,-32,24,41,-15,-76,-79,-108,91,53), byteArrayOf(-27,45,-122,113,82,42,126,-115,40,-19,-105,29)), StrVault.m(1987181860, byteArrayOf(-15)))
        }
        if (caps.probed && caps.shizukuReady && !canBlurryNow && blurryGfxEnabled) {
            blurryGfxEnabled = false
            savePersistedStr(StrVault.k(1700735101, 150776912, byteArrayOf(-55,16,78,-62,110,-65,-125,-18,37,79,55,17,103,58,-102,-38,55,-19)), StrVault.m(180297058, byteArrayOf(-117)))
        }

        stylePlasticinePill?.let { applyGlass(it, if (plasticineMode) GlassKind.ACTIVE else GlassKind.CARD, 18, 1f) }
        stylePotatoPill?.let { applyGlass(it, if (!plasticineMode) GlassKind.ACTIVE else GlassKind.CARD, 18, 1f) }
        blurryLodPillViews.forEach { (lvl, v) ->
            applyGlass(v, if (lvl == blurryGfxLevel) GlassKind.ACTIVE else GlassKind.CARD, 16, 1f)
            val lodVal = if (plasticineMode) {
                when (lvl) { 4 -> 120; 3 -> 20; 2 -> 15; else -> 10 }
            } else {
                when (lvl) { 4 -> 116; 3 -> 16; 2 -> 12; else -> 9 }
            }
            blurryLodTitleTvs[lvl]?.text = when (lvl) { 4 -> "Макс"; 3 -> "Сильно"; 2 -> "Средне"; else -> "Легко" }
            blurryLodSubTvs[lvl]?.text = "LOD +" + lodVal
        }
        blurryScalePillViews.forEach { (sc, v) ->
            applyGlass(v, if (sc == blurryGfxRenderScale) GlassKind.ACTIVE else GlassKind.CARD, 16, 1f)
        }

        blurryToggleRowView?.alpha = if (canBlurryNow || blurryGfxEnabled) 1f else 0.56f
        blurryOptionsContainer?.alpha = if (blurryGfxEnabled) 1f else 0.62f
        blackSkyRowView?.alpha = if (canBlackSkyNow) 1f else 0.56f
        univDownscaleRowView?.alpha = if (canUnivNow) 1f else 0.56f
        blurryApplyBtnView?.alpha = if (canBlurryNow) 1f else 0.55f

        blurryGfxBadge?.text = formatBlurryGfxBadge()
        blurryGfxStatusTv?.apply {
            text = formatBlurryGfxStatusLine()
            setTextColor(if (!canBlurryNow && !blurryGfxEnabled) Color.parseColor(StrVault.k(969961389, 1258754223, byteArrayOf(-59,24,-122,105,23,68,72))) else Color.argb(195, 220, 232, 248))
        }
        blurryGfxToggleRender?.invoke(blurryGfxEnabled && canBlurryNow, animate)
        blackSkyStatusTv?.apply {
            text = formatBlackSkyCompactLine()
            setTextColor(if (!canBlackSkyNow) Color.parseColor(StrVault.x(55847, byteArrayOf(-12,40,111), byteArrayOf(-69,-44,80,46))) else Color.argb(195, 220, 232, 248))
        }
        blurryAppPickerLabelTv?.text = blurryTargetLabel
        blackSkyToggleRender?.invoke(blackSkyEnabled && canBlackSkyNow, animate)
        univDownscaleSubTv?.apply {
            text = if (canUnivNow) {
                "Снижает разрешение рендера, если игровой режим недоступен."
            } else {
                "Недоступно · " + caps.wmReason.ifBlank { "прошивка блокирует изменение размера" }
            }
            setTextColor(if (!canUnivNow) Color.parseColor("#FF7A70") else Color.argb(165, 226, 236, 250))
        }
        univDownscaleToggleRender?.invoke(universalGfxDownscale && canUnivNow, animate)
        blurryGfxPreview?.setTheme(theme())
        blurryGfxPreview?.updatePreview(blurryGfxEnabled && canBlurryNow, blurryGfxLevel, blurryGfxRenderScale, blackSkyEnabled && canBlackSkyNow, plasticineMode)
    }

    private fun selectTextureStyleMode(isPlasticine: Boolean) {
        plasticineMode = isPlasticine
        savePersistedStr(StrVault.m(348085551, byteArrayOf(73,31,-113,69,22,109,-36,67,6,94,89,68,18,-7,124,-55,122,13,-21,-75,23)), if (isPlasticine) StrVault.k(1911217215, 1558306369, byteArrayOf(100)) else StrVault.m(1436066211, byteArrayOf(-90)))
        refreshBlurryGraphicsVisuals(animate = false)
        persistMasterConfigSilent()
        if (blurryGfxEnabled) {
            applyBlurryGraphicsFromUi(true)
        }
    }




    private fun fetchDeviceCapsSync(forceRefresh: Boolean): DeviceCapsUi {
        return try {
            val js = JSONObject(bridge.getDeviceCapabilitiesJson(forceRefresh))
            DeviceCapsUi(
                probed = js.optBoolean(StrVault.m(210354460, byteArrayOf(-87,-25,94,-116,79,-126)), true),
                shizukuReady = js.optBoolean(StrVault.k(1147707693, 591561467, byteArrayOf(19,-81,74,33,23,86,50,28,116,-9,95,-110)), false),
                stretchAvailable = js.optBoolean(StrVault.x(40679, byteArrayOf(6,33,35,-119,-23,-54,11,70), byteArrayOf(-89,-36,90,7,-66,-34,42,96)), false),
                univDownscaleAvailable = js.optBoolean(StrVault.m(708922628, byteArrayOf(23,-8,-90,-76,-36,40,-45,60,-11,94,-25,-19,19,80,-31,76,22,-96,-110,-30,27,-67)), false),
                angleAvailable = js.optBoolean(StrVault.k(697542235, 970993318, byteArrayOf(-48,96,-36,26,75,60,16,-59,-54,-89,29,-111,-64,-25)), false),
                gameModeAvailable = js.optBoolean(StrVault.x(14749, byteArrayOf(44,33,-71,37,122,35,36,71), byteArrayOf(55,-20,58,-6,-107,106,10,54,61)), false),
                vulkanLayerAvailable = js.optBoolean(StrVault.m(2015850696, byteArrayOf(98,-24,-27,75,120,116,-123,-31,26,125,116,66,85,-108,65,63,-29,-104,-109,-67)), false),
                blackSkyAvailable = js.optBoolean(StrVault.k(2054677139, 1589896613, byteArrayOf(-105,79,74,25,124,-127,63,22,126,20,6,-9,-95,-8,70,-28,-98)), false),
                masterOptAvailable = js.optBoolean(StrVault.x(54066, byteArrayOf(-104,-108,-96,-17,42,26,-17,-116,37), byteArrayOf(80,-5,47,7,-112,-93,99,36,-116)), false),
                refreshLockAvailable = js.optBoolean(StrVault.m(1175192709, byteArrayOf(-118,97,32,12,20,98,-29,-4,96,15,89,115,-106,58,88,81,-70,-63,117,-72)), false),
                wmReason = js.optString(StrVault.k(469059857, 809851768, byteArrayOf(-101,54,13,-34,83,-40,97,-20)), ""),
                blackSkyReason = js.optString(StrVault.x(36651, byteArrayOf(-27,-12,-41,-110,3,-58,42), byteArrayOf(33,103,98,9,17,31,67)), ""),
                boostReason = js.optString(StrVault.m(39753768, byteArrayOf(-101,54,75,-97,49,96,-113,-34,-84,75,-2)), ""),
                refreshReason = js.optString(StrVault.k(1806380198, 873879272, byteArrayOf(2,80,-76,-6,101,-79,49,124,117,95,95,19,-85)), ""),
                summary = js.optString(StrVault.x(15466, byteArrayOf(-91,-41,84), byteArrayOf(-97,-51,-43,81)), StrVault.m(806034067, byteArrayOf(-34,-53,115,91,92,26,-85,124,110,29,109,-65,-12,-86,76,58,-103,50,115,-33)))
            ).also { deviceCaps = it }
        } catch (_: Throwable) {
            DeviceCapsUi(probed = true, shizukuReady = false, wmReason = StrVault.k(1603723697, 1415444520, byteArrayOf(87,-93,-63,-80,73,-57,-24,-120,-26,-70,29,-12,-32,33,-104,52,87,-27,9,-56,66,-3,-65,5,78,103,-58,-70,-127,-51,-49,-47,-113,123,-27,15,-63)), blackSkyReason = StrVault.x(42853, byteArrayOf(-20,101,121,-86,-50,-22,33,-61,10,-12,93,-106,-16,7,79,13,-109,50), byteArrayOf(-27,77,98,27,-61,2,-61,30,123,16,-19,-11,68,51,-48,-123,91,-98,11)), boostReason = StrVault.m(1348516159, byteArrayOf(-72,33,35,42,70,44,-61,-43,75,114,93,50,73,-128,-32,80,13,38,-79,-30,-62,-59,-76,108,15,-114,39,39,63,27,82,31,-25,121,71,57,-39)), refreshReason = StrVault.k(450661079, 58721797, byteArrayOf(-116,107,-91,-112,28,-126,18,57,-76,-29,95,17,122,81,-2,-120,-73,8,115,87,54,85,108,56,-105,-97,-124,31,-22,-61,-81,-44,-89,71,54,-38,-35)), summary = StrVault.x(51911, byteArrayOf(11,75,75,-8,-42,-74,13,-62,-128,86), byteArrayOf(77,98,60,100,6,94,-98,-39,70,105))).also { deviceCaps = it }
        }
    }

    private fun applyCapabilitiesToUi(caps: DeviceCapsUi) {
        if (destroyed) return
        deviceCaps = caps
        gfxSupportDiagTv?.text = caps.summary.trim()
        refreshBlurryGraphicsVisuals(animate = false)

        stretchStatusTv?.apply {
            text = if (caps.stretchAvailable) {
                "Доступно на этом устройстве"
            } else {
                "Недоступно · " + caps.wmReason.ifBlank { "растяг не поддерживается прошивкой" }
            }
            setTextColor(if (caps.stretchAvailable) Color.parseColor("#30D158") else Color.parseColor("#FF7A70"))
        }
        curRatioBadge?.text = if (caps.stretchAvailable) currentStretchRatio else "Недоступно"
        stretchBtnLabel?.apply {
            text = if (caps.stretchAvailable) "Запустить кнопку T · $currentStretchRatio" else "Недоступно на устройстве"
            alpha = if (caps.stretchAvailable) 1f else 0.55f
        }
        wideHitboxRowView?.alpha = if (caps.stretchAvailable) 1f else 0.56f
        wideHitboxSubTv?.apply {
            text = if (caps.stretchAvailable) {
                "Подстраивает движение прицела под формат экрана"
            } else {
                "Недоступно · " + caps.wmReason.ifBlank { "растяг не поддерживается" }
            }
            setTextColor(if (caps.stretchAvailable) Color.argb(165, 226, 236, 250) else Color.parseColor("#FF7A70"))
        }
        if (caps.shizukuReady && !caps.stretchAvailable && readPersistedBool(StrVault.m(2128224395, byteArrayOf(-81,-88,90,-20,122,-27,-57,-87,88,-88,-89,65)), false)) {
            savePersistedBool(StrVault.k(224504894, 109887871, byteArrayOf(40,-109,-60,9,-7,-44,-116,49,6,31,-50,-6)), false)
            wideHitboxToggleRender?.invoke(false, false)
        } else if (caps.stretchAvailable) {
            wideHitboxToggleRender?.invoke(readPersistedBool(StrVault.x(33810, byteArrayOf(-82,45,-114,3,100,22), byteArrayOf(64,31,60,-89,74,72)), false), false)
        }

        masterOptStatusTv?.apply {
            text = if (caps.masterOptAvailable) {
                "Доступно на этом устройстве"
            } else {
                "Недоступно · " + caps.boostReason.ifBlank { "подключите Shizuku" }
            }
            setTextColor(if (caps.masterOptAvailable) Color.parseColor("#30D158") else Color.parseColor("#FF7A70"))
        }
        masterOptCardView?.alpha = if (caps.masterOptAvailable) 1f else 0.65f
        if (caps.shizukuReady && !caps.masterOptAvailable && readPersistedBool(StrVault.k(2009953773, 256334121, byteArrayOf(-61,22,38,71,59,60,-29,94,-75,51,66,-102,-100,-92,-43,-31,-75)), false)) {
            savePersistedBool(StrVault.x(62625, byteArrayOf(123,-5,-89,110,40,-122,-112,12), byteArrayOf(-114,-89,79,-35,-10,-70,1,-101,-55)), false)
            masterOptSwitchRender?.invoke(false, false)
            masterOptCardView?.let { applyGlass(it, GlassKind.SURFACE, 26, 1f) }
            masterOptIconView?.let { applyGlass(it, GlassKind.BTN_DARK, 999, 1f) }
            masterOptChipViews.forEach { ch ->
                ch.setTextColor(Color.argb(200, 224, 238, 255))
                applyGlass(ch, GlassKind.CHIP, 999, 1f)
            }
        } else if (caps.masterOptAvailable) {
            val savedOpt = readPersistedBool(StrVault.m(1651816055, byteArrayOf(111,116,91,-32,-111,-2,-36,47,21,-8,31,40,56,83,30,-104,52)), false)
            masterOptSwitchRender?.invoke(savedOpt, false)
        }

        if (caps.shizukuReady && !caps.refreshLockAvailable && fpsLockEnabled) {
            fpsLockEnabled = false
            savePersistedStr(StrVault.k(932485214, 463732693, byteArrayOf(42,11,67,-62,-6,-43,90,-32,31,-117,22,36,89,-43,26,-93)), StrVault.m(276934113, byteArrayOf(-73)))
        }
        refreshFpsLockVisuals()
    }

    private fun refreshAllCapabilities(forceRefresh: Boolean = false, notifyUser: Boolean = false) {
        runBg {
            val caps = fetchDeviceCapsSync(forceRefresh)
            mainHandler.post {
                hideShizukuLoading()
                applyCapabilitiesToUi(caps)
                if (notifyUser && !destroyed) {
                    showToast(if (caps.shizukuReady) (StrVault.k(1495328418, 1579709316, byteArrayOf(-85,-116,-110,110)) + ((caps.summary).toString())) else caps.summary)
                }
            }
        }
    }

    private fun refreshGraphicsSupportDiagnostics(notifyUser: Boolean = false) {
        refreshAllCapabilities(forceRefresh = true, notifyUser = notifyUser)
    }

    private fun resetAllGraphicsToStockFromUi() {
        if (!ensureShizukuOrRequest("сброса графики")) return
        showToast(StrVault.d(9101, byteArrayOf(56,-68,-63,-37,-14,-8,-29,-127,-122,-22,-79,-82,-112,-63,2,-29,114,-95,-108,118,21,-118,55,-57,102,30,80,-43,117,60,114,32,20,75,28,-61,-62,41,30,-123,-18,94,49,-18,-107,-35,106,118,-67,-126,-100,82,77,72,-57,111,-98,16,123,-32,78,-124,-108,105,17,54,114,69,74,80,21,-38,98,30,118,112,31,11,-55,-80,109,12,35,-31,63,82,90,44)))
        runBg {
            if (!bridge.isShizukuReady()) {
                val reqState = try { bridge.requestShizukuPermissionSmart() } catch (_: Throwable) { ShizukuManager.REQ_BINDER_DEAD }
                mainHandler.post {
                    if (destroyed) return@post
                    refreshBlurryGraphicsVisuals(animate = true)
                    if (reqState != ShizukuManager.REQ_DIALOG_LAUNCHED) {
                        ensureShizukuModal().visibility = View.VISIBLE
                    }
                    showToast(StrVault.d(12732, byteArrayOf(119,-58,-97,86,-91,-14,9,76,72,10,21,-18,44,-64,88,51,-95,-59,2,-102,-11,7,92,27,79,62,113,4,-111,-21,18,125,16,62,31,-65,18,31,-34,26,76,14,-52,37,-117,17,123,85,-77,-52,-55,-33,7,-91,74,-13,90,58,60,-117,-47,-77,0,-74,94,-55,-123,-60,72,43,15,-59,-37,45,-79,-57,39,124,-58,-77,12,49,41,84,-19,101,-71,123,-41,112)))
                }
                return@runBg
            }
            val ok = try { bridge.resetAllGraphicsToStock() } catch (_: Throwable) { false }
            mainHandler.post {
                if (destroyed) return@post
                if (ok) {
                    blurryGfxEnabled = false
                    blackSkyEnabled = false
                    blurryGfxRenderScale = 100
                    savePersistedStr(StrVault.m(441116992, byteArrayOf(19,-80,-104,-112,56,77,-117,-128,-13,-111,118,9,123,-55,87,-110,-41,96)), StrVault.k(1604892418, 1735220933, byteArrayOf(56)))
                    savePersistedStr(StrVault.x(59517, byteArrayOf(125,-52,-33,-106,29,-125,59,23), byteArrayOf(18,39,101,-124,19,24,65,-11,37)), StrVault.m(1796368054, byteArrayOf(-16)))
                    savePersistedStr(StrVault.k(1490558308, 1649505669, byteArrayOf(-4,-96,-15,49,-80,-123,-124,77,-23,-61,91,84,88,-115,115,-49)), StrVault.m(1496993515, byteArrayOf(-117,113,-43)))
                    refreshBlurryGraphicsVisuals(animate = true)
                    persistMasterConfigSilent()
                    showToast("Стандартная графика восстановлена. Перезапустите игре.")
                } else {
                    refreshBlurryGraphicsVisuals(animate = true)
                    showToast(StrVault.d(19994, byteArrayOf(96,67,-8,89,-33,-53,113,-73,-68,-123,-17,43,-7,51,101,55,-87,102,32,-76,116,50,-122,-67,-39,76,-49,18,108,71,71,-127,-8,93,85,-104,-28,-97,81,12,122,53,-30,-18,-32,-124,66,13,-75,-25,45,50,106,99,120,-24,64,50,-47,31,121,115,24,8,-114,-30,-55,4,-44,-119,92,-122,-117,85,53,81,-17,-24,-54,-40,-127,29,-46,41,-29,-90,-116,76,115,90,-92,20,108,35,-103)))
                }
            }
        }
    }


    private fun selectBlurryLodPreset(level: Int, applyIfEnabled: Boolean) {
        blurryGfxLevel = level.coerceIn(1, 4)
        savePersistedStr(StrVault.m(215430872, byteArrayOf(26,70,-121,76,-46,-27,111,68,-69,90,-81,126,-91,103,-41,-50)), blurryGfxLevel.toString())
        refreshBlurryGraphicsVisuals(animate = false)
        persistMasterConfigSilent()
        if (applyIfEnabled && blurryGfxEnabled) {
            applyBlurryGraphicsFromUi(true)
        }
    }

    private fun selectBlurryScalePreset(scalePct: Int, applyIfEnabled: Boolean) {
        blurryGfxRenderScale = scalePct.coerceIn(40, 100)
        savePersistedStr(StrVault.k(560277520, 305747204, byteArrayOf(111,123,27,-91,49,-57,110,-63,-10,-99,86,122,77,114,-23,46)), blurryGfxRenderScale.toString())
        refreshBlurryGraphicsVisuals(animate = false)
        persistMasterConfigSilent()
        if (applyIfEnabled && blurryGfxEnabled) {
            applyBlurryGraphicsFromUi(true)
        }
    }

    @Volatile private var blurryGfxApplyBusy: Boolean = false

    private fun applyBlurryGraphicsFromUi(enable: Boolean) {
        if (blurryGfxApplyBusy) return
        if (enable && !ensureShizukuOrRequest("применения графики")) return
        if (enable && (!bridge.isSessionHardVerified() || !NativeGuard.isSessionActive())) {
            showAuthScreen(StrVault.d(58933, byteArrayOf(-120,78,-96,19,-44,-8,-7,116,-54,-16,34,122,59,81,-5,82,100,-125,-59,-119,63,23,76,-77,101,-11,43,-69,-118,121,-31,63,-114,68,-82,118,5,-59,-88,-3,-46,-34,-96,13,-27,-97,22,87,-90,123,103,106,-9,-11,-8,97,-70,-20,16)))
            return
        }
        val targetLevel = blurryGfxLevel
        val targetScale = blurryGfxRenderScale
        val targetUniv = universalGfxDownscale
        blurryGfxApplyBusy = true
        runBg {
            try {
            if (enable) {
                val caps = fetchDeviceCapsSync(forceRefresh = !deviceCaps.probed || !deviceCaps.canBlurry(targetScale, targetUniv))
                if (!caps.canBlurry(targetScale, targetUniv)) {
                    mainHandler.post {
                        if (destroyed) return@post
                        blurryGfxEnabled = false
                        savePersistedStr(StrVault.x(36524, byteArrayOf(-110,65,-36,116,98,22,-83,18,-102), byteArrayOf(51,7,39,-22,72,73,-105,76,-5)), StrVault.m(430261685, byteArrayOf(-43)))
                        applyCapabilitiesToUi(caps)
                        showToast(("Недоступно: " + ((caps.blurryReason(targetScale, targetUniv)).toString())))
                    }
                    return@runBg
                }
            }
            mainHandler.post {
                if (!destroyed) showToast(if (enable) StrVault.d(62526, byteArrayOf(114,-21,110,-106,37,-54,-45,99,-109,-88,-2,-41,25,-52,56,-28,-61,-84,-102,95,-16,95,-2,-12,-33,74,86,20,-72,-97,-46,25,-37,43,-112,-41,-11,21,-4,32,-86,114,-22,25,-7,-8,4,44,-84,-111,-122,54,43,71,-95,-125,123,-98,47,42,69,-107,-119,47,97,91,-85,2,20,2,65,51,-96,-65,-125,-83,89,58,60,-19,-58,55)) else StrVault.d(4682, byteArrayOf(-29,-81,37,94,77,126,77,35,-108,110,-101,-16,39,-58,-124,-73,-122,-60,40,111,43,-110,44,114,-67,124,31,-109,-72,90,102,-43,10,29,-52,96,127,-125,-27,27,-53,57,-122,-27,-127,-47,55,-3,29,14,-32,93,-44,28,-95)))
            }
            if (!bridge.isShizukuReady()) {
                val reqState = try { bridge.requestShizukuPermissionSmart() } catch (_: Throwable) { ShizukuManager.REQ_BINDER_DEAD }
                mainHandler.post {
                    if (destroyed) return@post
                    refreshBlurryGraphicsVisuals(animate = true)
                    if (reqState != ShizukuManager.REQ_DIALOG_LAUNCHED) {
                        ensureShizukuModal().visibility = View.VISIBLE
                    }
                    showToast(StrVault.d(8275, byteArrayOf(-21,-72,3,34,62,-64,71,-108,-18,-123,-57,-103,69,-40,-114,-70,12,-91,106,55,-90,31,-6,-126,-102,-96,38,-29,96,13,126,4,49,-115,-111,127,77,-1,98,-66,13,56,106,-56,42,81,115,-52,43,39,-44,14,87,125,-91,-98,-111,-115,-88,-41,-25,76,62,-104,38,-67,75,109,78,-128,126,35,-69,101,-21,30,-67,65,114,37,81,77,-19,41,-19,99)))
                }
                return@runBg
            }
            val targetPlasticine = plasticineMode
            val ok = try { bridge.applyBlurryGraphicsEx(enable, targetLevel, targetScale, targetPlasticine) } catch (_: Throwable) { false }
            mainHandler.post {
                if (destroyed) return@post
                if (ok) {
                    blurryGfxEnabled = enable
                    savePersistedStr(StrVault.k(997195277, 66632032, byteArrayOf(-11,75,116,-116,-90,-110,38,-78,-105,-82,-112,53,127,-65,59,-29,-62,33)), if (enable) StrVault.m(1270795022, byteArrayOf(79)) else StrVault.m(496271583, byteArrayOf(-40)))
                    savePersistedStr(StrVault.k(2052245023, 1076842270, byteArrayOf(-11,-93,-85,40,65,24,25,-77,-107,-30,120,-84,-88,-12,-85,117)), targetLevel.toString())
                    savePersistedStr(StrVault.x(57628, byteArrayOf(125,-52,-69,59,-104,105,5,-78), byteArrayOf(-98,-31,-20,-72,98,100,-79,-35)), blurryGfxRenderScale.toString())
                    savePersistedStr(StrVault.m(263313765, byteArrayOf(-20,29,125,46,80,-108,26,-101,-18,126,1,-109,-45,-57,78,37,68,85,87,-98,65)), if (targetPlasticine) StrVault.k(5384952, 1855243245, byteArrayOf(-111)) else StrVault.m(511535541, byteArrayOf(122)))
                    refreshBlurryGraphicsVisuals(animate = true)
                    persistMasterConfigSilent()
                    val lodVal = if (targetPlasticine) {
                        when (targetLevel) { 1 -> 10; 2 -> 15; 3 -> 20; else -> 120 }
                    } else {
                        when (targetLevel) { 1 -> 9; 2 -> 12; 3 -> 16; else -> 116 }
                    }
                    val styleLbl = if (targetPlasticine) StrVault.m(429169414, byteArrayOf(101,-91,12,-60,-9,-66,-68,-65,-122,-59,-104,-50,88,-63,102,104,35,116)) else StrVault.k(144272065, 448945986, byteArrayOf(-52,38,32,-126,60,74,-62,-91,2,-51,108,-80,-64,-74,5,29))
                    val methodLbl = try { bridge.getLastBlurryApplyMethod() } catch (_: Throwable) { "" }
                    showToast(if (enable) {
                        if (methodLbl.isNotBlank()) (StrVault.m(1362084151, byteArrayOf(93,-49,83,-78)) + ((styleLbl).toString()) + StrVault.d(48447, byteArrayOf(9,36,102,-82,94,105,32,-102,-104)) + ((methodLbl).toString()) + StrVault.d(28661, byteArrayOf(-59,-92,-87,45,-85,116,-128,28,-34,31,49,-99,-84,-100,-120,4,29,-111,0,91,18,90,-68,-106,87,32,94)) + ((blurryTargetLabel).toString()))
                        else (StrVault.d(58360, byteArrayOf(-50,48,1,105)) + ((styleLbl).toString()) + StrVault.d(3381, byteArrayOf(-43,27,30,-20,23,-120,15,14,-72,-50,86,56,83,-75)) + ((lodVal).toString()) + StrVault.k(584078165, 86736088, byteArrayOf(-3,-81,-56,-5,-21)) + ((targetScale).toString()) + StrVault.x(16340, byteArrayOf(5,30,-68,-36,120,-13,-20,-124,102,55,102,27,8,89), byteArrayOf(81,-20,-87,-101,-122,58,114,48,25,-55,99,41,26,21)) + ((blurryTargetLabel).toString()))
                    } else {
                        "Стандартная графика восстановлена"
                    })
                } else {
                    if (enable) {
                        blurryGfxEnabled = false
                        savePersistedStr(StrVault.m(186227363, byteArrayOf(-44,44,3,-1,-33,41,85,-119,-60,67,-69,-26,-57,87,-31,8,22,47)), StrVault.k(2094490506, 1275314294, byteArrayOf(-8)))
                    }
                    val exactErr = try { bridge.getLastBlurryApplyError() } catch (_: Throwable) { "" }
                    runBg {
                        val freshCaps = fetchDeviceCapsSync(forceRefresh = false)
                        mainHandler.post { if (!destroyed) applyCapabilitiesToUi(freshCaps) }
                    }
                    refreshBlurryGraphicsVisuals(animate = false)
                    showToast(if (exactErr.isNotBlank()) (StrVault.x(53064, byteArrayOf(-64,-111), byteArrayOf(89,-18)) + ((exactErr).toString())) else "Недоступно на этой прошивке — попробуйте «Унив. даунскейл»")
                }
            }
            } finally {
                blurryGfxApplyBusy = false
            }
        }
    }



    private fun refreshFpsLockVisuals() {
        val curTheme = theme()
        val tiers = getDeviceFpsTiers()
        fpsLockTarget = snapToDeviceFpsTier(fpsLockTarget)
        val maxPanelHz = tiers.last()
        val strat = try { bridge.getDetectedOemRefreshStrategy(fpsLockTarget) } catch (_: Throwable) { (StrVault.m(1898380313, byteArrayOf(-3,-37,-113,-12,-116,10,-27,-116,102,-4,-43,20,5,-31)) + ((fpsLockTarget).toString()) + StrVault.k(1395898342, 1194231409, byteArrayOf(42,-100,23,95,88))) }

        fpsLockSeekBar?.let { sb ->
            val idx = tiers.indexOf(fpsLockTarget).coerceAtLeast(0)
            if (sb.progress != idx) sb.progress = idx
            sb.progressTintList = android.content.res.ColorStateList.valueOf(curTheme.accent)
        }
        fpsLockBigValTxt?.text = (((fpsLockTarget).toString()) + StrVault.d(35843, byteArrayOf(-54,-20,-128,20,-119)))
        fpsLockOemStrategyTxt?.apply {
            text = (StrVault.m(1614304558, byteArrayOf(79,-25,23,86,-102,32,-38,-39,-63,34,-128,-13,-87,102,-101,11,119,55,-18,40,-55,7,17,120,-69,-123,47,42,-44)) + ((strat).toString()))
            setTextColor(curTheme.accentBright)
        }
        fpsLockPillViews.forEach { (k, v) ->
            val selected = (k == fpsLockTarget)
            applyGlass(v, if (selected) GlassKind.ACTIVE else GlassKind.CARD, 18, if (selected) 1.25f else 1f)
            fpsLockPillSubTexts[k]?.setTextColor(
                if (selected) curTheme.accentBright else Color.argb(190, 232, 242, 255)
            )
        }
        val caps = deviceCaps
        val lockAvail = tiers.size > 1 && (!caps.probed || caps.refreshLockAvailable)
        val effOn = fpsLockEnabled && lockAvail
        fpsLockToggleRowView?.alpha = if (lockAvail) 1f else 0.56f
        fpsLockApplyBtn?.apply {
            alpha = if (lockAvail) 1f else 0.55f
            text = if (lockAvail) ("Запросить режим " + ((fpsLockTarget).toString()) + StrVault.k(1192924209, 71080602, byteArrayOf(48,-18,126,-122,-92))) else "Фиксация частоты недоступна"
        }
        fpsLockToggleRender?.invoke(effOn, true)
        fpsLockToggleLabel?.apply {
            text = when {
                !lockAvail -> ("Недоступно · " + ((caps.refreshReason.ifBlank { if (tiers.size <= 1) StrVault.d(31822, byteArrayOf(78,70,67,113,-59,40,6,-2,54,43,64,-84,-23,13,-31,-38,-91,-95)) else StrVault.k(391633456, 1938616101, byteArrayOf(-67,15,-95,13,-85,63,-93,87,57,-64,-119,8,68,-5,-91,125,-24,-72,106,20,112,30,-62,-112,94,113,-106,-89)) }).toString()))
                effOn -> (StrVault.m(648317162, byteArrayOf(-59,-25,86,-127,69,-54,105,98,-8,-113,23,-80,21,4,-78,35,111,13,38,-16)) + ((fpsLockTarget).toString()) + StrVault.m(2037781066, byteArrayOf(-21,35,46,114,107)))
                else -> StrVault.x(22846, byteArrayOf(10,-32,38,-6,0,53,-84,23,-58,-124,-62,92,-59,100,127,120,64,127,71,-75,-106,65,45,124,92,-20,-81,-84,-63,113,48,-23,-117,-64,100,-51,1,114), byteArrayOf(107,42,-88,-119,-39,-69,-55,-46,-111,55,-99,49,-45,-104,-107,122,-106,32,38,-92,-60,124,74,-107,-65,-122,79,114,106,107,123,-115,62,95,36,-101,4,106))
            }
            setTextColor(if (!lockAvail) Color.parseColor(StrVault.m(130553806, byteArrayOf(58,-42,-1,26,-62,-46,76))) else Color.argb(190, 220, 232, 248))
        }
        fpsLockBadge?.apply {
            text = when {
                !lockAvail -> StrVault.k(1283903581, 887718925, byteArrayOf(-119,65,-96,71,-41,92,-23,103,78,108,-90,21,-73,79,66,-68,10,-2,-92,-58))
                effOn -> (StrVault.d(61798, byteArrayOf(-26,88,67,35)) + ((fpsLockTarget).toString()) + StrVault.x(55842, byteArrayOf(117,75), byteArrayOf(-89,-95,1)))
                else -> (StrVault.d(30811, byteArrayOf(-84,72,48,-46)) + ((maxPanelHz).toString()) + StrVault.d(44515, byteArrayOf(-96,-83,-45,15,73)))
            }
            setTextColor(when {
                !lockAvail -> Color.parseColor(StrVault.x(28685, byteArrayOf(-76,52,113), byteArrayOf(76,92,-40,114)))
                effOn -> curTheme.accentBright
                else -> Color.argb(215, 232, 242, 255)
            })
            applyGlass(this, if (effOn) GlassKind.ACTIVE else GlassKind.CHIP, 999, if (effOn) 1.15f else 1f)
        }
        fpsLockStatusTxt?.apply {
            text = when {
                !lockAvail -> ("Недоступно на этом устройстве: " + ((caps.refreshReason.ifBlank { if (tiers.size <= 1) StrVault.m(772504020, byteArrayOf(-92,54,114,26,-5,98,6,-30,-123,-46,30,-5,-35,-88,-28,124,-93,-41,-70,36)) else StrVault.x(21234, byteArrayOf(-23,82,98,23,57,37,126,31,-6,87,-16,-46,-9), byteArrayOf(-4,-127,78,105,-76,41,-57,93,12,-69,63,-111,-79)) }).toString()))
                effOn -> (StrVault.x(30315, byteArrayOf(-71,-43,90,8,-71,72,30,9,-56,-18,-128,62), byteArrayOf(84,-49,20,-94,-16,-32,43,28,-64,-115,-88,15)) + ((fpsLockTarget).toString()) + StrVault.x(46352, byteArrayOf(-37,22,54,-39,121,40,75,-37,-107,115,89,56,113,-65,-5,29,-69,12,89,65,12,76,127,-121,101,-98,74,-118,74,84,-106,-2,29,1,34,-8,1,95,-89,16,59,-114,67,-12,95,-97,124,-86,36,-54,-8,45,-16,57,97,122,91,-126,82,84,-73,84,82,104,55,104,86,67), byteArrayOf(-91,-99,34,11,-128,-51,-83,-62,62,-94,97,33,-111,95,14,-111,109,85,119,30,-98,114,-90,45,19,-20,-28,-64,-62,114,122,64,102,-115,116,34,-34,-19,76,96,-7,-20,-64,-118,-101,110,-123,-89,-3,117,-35,-73,118,-22,122,-51,-62,13,-18,50,10,-111,-122,-86,-44,-66,-69,-11)))
                else -> (StrVault.k(1374169359, 767268370, byteArrayOf(-88,58,-109,-85,-72,33,-11,75,1,28,-33,-36,126,-24,-117,-68,53,-4,91,-29,55,-25,-97,-97,-104,-72,120,-18,18,-18,39,-81,67,88,56,-106,-106,-74,3,-45,75,-111,96,-53,-58,68,-75,71,5,-73,83,-9)) + ((maxPanelHz).toString()) + StrVault.k(457608129, 1992788761, byteArrayOf(23,-52,121,85,127,-31,-2,86,-22,108,-127,39,32,88,-78,-8,-65,112,11,90,92,100,-88,60,-65,-47,-44,40,56,-109,-66,-48,-3,-49,-78,6,17,-59,115,-71,65,-43,-93,102,125,55,-120,-110,-82,-112,0,77,-76,23,-43,-51,5,8,124,87,66,-19,95,58,125,-117,118,40,-125,-88,-114,116,-61,87,-20,31,-115,7,61,-93)))
            }
            setTextColor(if (fpsLockEnabled) curTheme.accentBright else Color.argb(175, 232, 242, 255))
        }
        fpsLockApplyBtn?.apply {
            text = if (fpsLockEnabled) ("Режим " + ((fpsLockTarget).toString()) + StrVault.d(4579, byteArrayOf(108,-127,-81,-77,-35,-125,-71,-4,-118,42,56,-47,38,120,-115,-77,110,-127,-1,-42,-101,-90))) else ("Запросить режим " + ((fpsLockTarget).toString()) + StrVault.x(59600, byteArrayOf(21,79), byteArrayOf(-95,-82,-115)))
            applyGlass(this, GlassKind.ACTIVE, 999, if (fpsLockEnabled) 1.35f else 1f)
        }
        fpsLockResetBtn?.apply {
            applyGlass(this, if (fpsLockEnabled) GlassKind.DANGER else GlassKind.BTN_DARK, 999, 1f)
        }
    }


    private fun updateGyroChipStyle(on: Boolean) {
        gyroStateChip?.apply {
            text = if (on) "Активно" else "Выкл"
            setTextColor(if (on) Color.parseColor("#30D158") else Color.argb(235, 244, 249, 255))
        }
    }

    private fun applyGyroToBridge(enabled: Boolean, showMsg: Boolean) {
        val sensPct = (sliderValues[StrVault.m(899824489, byteArrayOf(-79,100,-77,-15,-15,-105,54,46,-87,-30,-5,-77))] ?: 100).coerceIn(50, 400)
        val smoothPct = (sliderValues[StrVault.k(911549747, 1387313426, byteArrayOf(-78,-56,-26,63,82,7,119,-39,60,-12,-44,90,-36,46))] ?: 35).coerceIn(0, 100)
        val deadzone = (sliderValues[StrVault.x(32598, byteArrayOf(26,-53,-23,-10,109,-83,43,-115), byteArrayOf(-6,-127,-57,21,-68,-19,-119,-12))] ?: 2).coerceIn(0, 30)
        try {
            com.teleport.so2.p0.IosGyroEngine.configure(activity.applicationContext, enabled, sensPct, smoothPct, deadzone)
            runBg { try { com.teleport.so2.p0.TeleportEngine.ensureGyroRelayState(enabled) } catch (_: Throwable) {} }
        } catch (_: Throwable) {}
        if (!enabled) {
            filteredPitchDeg = 0f
            filteredRollDeg = 0f
            gyroRadarView?.updateOrientation(0f, 0f)
        }
        persistMasterConfigSilent()
        if (showMsg) {
            showToast(if (enabled) "Гироскоп активен (отключите гироскоп в игре)" else "Гироскоп выключен")
        }
    }

    private fun buildMasterConfigJson(): String {
        val slidersJson = JSONObject()
        sliderValues.forEach { (k, v) -> slidersJson.put(k, v) }
        val togglesJson = JSONObject().apply {
            put(StrVault.m(665266671, byteArrayOf(-81,103,73,8,-50,109,69,16,81,97)), readPersistedBool(StrVault.k(262186863, 2003509366, byteArrayOf(22,49,-123,6,87,63,-13,-109,-16,-123)), true))
            put(StrVault.x(23945, byteArrayOf(-69,91,-96,-42), byteArrayOf(-43,-76,-1,-51)), readPersistedBool(StrVault.m(964707777, byteArrayOf(95,50,-46,-83,110,-114,-53,-118)), true))
            put(StrVault.k(704930095, 501496391, byteArrayOf(-10,-79,119,-60,-83,104,96,10,14)), readPersistedBool(StrVault.x(21961, byteArrayOf(-97,73,-127,-94), byteArrayOf(127,-92,99,63,59)), true))
            put(StrVault.m(726934197, byteArrayOf(40,75,36,7,-32,-121,25,-15,-8)), readPersistedBool(StrVault.k(475309077, 340115840, byteArrayOf(100,-36,48,86,-101,74,2,-33,-108)), true))
            put(StrVault.x(15134, byteArrayOf(119,-119,-44,13), byteArrayOf(59,-63,106,21,-44)), readPersistedBool(StrVault.m(1360696336, byteArrayOf(-5,-107,-53,-93,-124,54,-92,-14,124)), true))
            put(StrVault.k(1895245279, 853009314, byteArrayOf(-94,100,-104,-116,44,118,61,36,85,5,98,-8)), readPersistedBool(StrVault.x(20385, byteArrayOf(-90,-35,-122,31,86,61), byteArrayOf(-14,10,-89,84,-14,-84)), false))
            put(StrVault.m(561379605, byteArrayOf(127,117,-66,113,-116,-35,9,-126,-90)), gyroEnabled)
            put(StrVault.k(1870049715, 702493482, byteArrayOf(-44,11,-8,-38,-120,-105,46,2,-44,-58,-28,-43,8)), readPersistedBool(StrVault.x(31947, byteArrayOf(10,127,-50,93,15,62), byteArrayOf(1,127,17,105,-42,-114,-83)), false))
            put(StrVault.m(2039176931, byteArrayOf(-94,45,29,-126,113,-75,46,3,114,-82,-84,-48,114)), readPersistedBool(StrVault.k(903328888, 1761397398, byteArrayOf(1,111,-21,86,-107,-123,-82,-61,117,64,-109,31,-102)), false))
            put(StrVault.x(47677, byteArrayOf(18,23,22,105,89,87), byteArrayOf(96,27,35,110,1,-24,-19)), readPersistedBool(StrVault.m(1923332414, byteArrayOf(-43,-93,43,25,42,104,-69,-93,-54,-22,-116,-3,21)), false))
            put(StrVault.k(1301262229, 284325155, byteArrayOf(-86,37,-10,95,-104,-70,-51,-69,45,-73,-76,-52,121,88,77,56,-120)), readPersistedBool(StrVault.x(28354, byteArrayOf(-77,-85,-1,90,34,-107,116,-34), byteArrayOf(117,4,-97,53,10,-120,18,2,-116)), false))
            put(StrVault.m(1902604405, byteArrayOf(31,125,-90,121,-9,105,-64,79,-43,117)), readPersistedBool(StrVault.k(1763457666, 654019222, byteArrayOf(95,-109,121,-6,105,35,-111,-74,91,118)), true))
            put(StrVault.x(27839, byteArrayOf(56,104,42,61,-109,108,121,117,23,-48), byteArrayOf(10,-72,-95,-90,-72,118,-52,-27,-80,-34)), readPersistedBool(StrVault.m(1892867885, byteArrayOf(59,40,84,101,-63,-31,78,-79,-66,73,-28,-21,8,94,-107,70,107,-12,-89,36)), true))
        }
        val profilesJson = JSONObject()
        injectProfileIds.forEach { pid ->
            val pt = readProfileTuning(pid)
            profilesJson.put(pid, JSONObject().apply {
                put(StrVault.k(801883716, 1960812361, byteArrayOf(112,-55,-69,-3)), pt.gain)
                put(StrVault.x(20259, byteArrayOf(72,47), byteArrayOf(-10,35,-128)), pt.gainX)
                put(StrVault.m(585198450, byteArrayOf(55,-98,51,-105,-95)), pt.gainY)
                put(StrVault.k(1452625878, 1190154216, byteArrayOf(103,-16,-112,123,61)), pt.chunk)
                put(StrVault.x(4192, byteArrayOf(-95,-77,-58), byteArrayOf(107,-112,-118,47)), pt.predict)
                put(StrVault.m(684565704, byteArrayOf(-52,-124,-1,126,126,5,-64)), pt.inertia)
                put(StrVault.k(1173066570, 1259078122, byteArrayOf(-40,-18,-14,30,77,-48,-116,103,-113)), pt.phaseLead)
                put(StrVault.x(11848, byteArrayOf(91,99,-50,-106,-60), byteArrayOf(116,120,-76,-104,8)), pt.microBoost)
                put(StrVault.m(1312700499, byteArrayOf(55,-53,-43,28,-12,-58,16,109)), pt.settleMs)
                put(StrVault.k(1301582802, 1346372294, byteArrayOf(11,-73,-2,-80,82,-78,8,-111,-65,7,13)), pt.touchFilter)
                put(StrVault.m(1432709616, byteArrayOf(-103,43)), pt.dz)
                put(StrVault.m(318249251, byteArrayOf(-73,-87)), pt.nz)
                put(StrVault.k(1229502619, 1413368269, byteArrayOf(-56,88,-103,91)), pt.snap)
                put(StrVault.x(12629, byteArrayOf(-120,16,-118,105,106), byteArrayOf(69,-121,117,-75,-119)), pt.straighten)
                put(StrVault.m(76578003, byteArrayOf(57,-82,118,-86,-52,35)), pt.anchor)
                put(StrVault.k(616284790, 1211858460, byteArrayOf(16,-75,46,-43,-90,122,88,-105,59,-24,-39,97,-5,124,15,82)), pt.antiTremorRecoil)
            })
        }
        val accJson = JSONObject()
        allAccordionPrefKeys.forEach { ak ->
            val defOpen = (ak == StrVault.x(56503, byteArrayOf(-91,-74,72,112,32,-115,89), byteArrayOf(61,12,-43,-121,-39,-51,-76)) || ak == StrVault.m(339780796, byteArrayOf(-69,19,93,56,-49,109,-32,-18,111,-120,-31,-61,-98,-11)) || ak == StrVault.k(1737935760, 472700082, byteArrayOf(82,-97,63,-61,89,14,99,95,36,-107,109,-128,-106,-53,-96,32)) || ak == StrVault.x(57230, byteArrayOf(-116,42,-74,7,-54,127,114,62,-47), byteArrayOf(-50,-64,59,112,-42,-37,34,-34,41)) || ak == StrVault.m(1207190105, byteArrayOf(-85,52,101,-31,44,-91,73,38,44,-59,-71,54,-54,8,-95,13,81)))
            accJson.put(ak, readPersistedBool((StrVault.k(680755371, 1293940270, byteArrayOf(-21,115,13,-11)) + ((ak).toString())), defOpen))
        }
        return JSONObject().apply {
            put(StrVault.k(1823010241, 1580778522, byteArrayOf(-34,-62,85,119,119,30,11,-15,-106)), 31)
            put(StrVault.x(13142, byteArrayOf(-106,-122,-42,97,70,-11,14,123,87), byteArrayOf(36,-117,54,9,22,115,61,-19,43)), prefs.getBoolean(StrVault.m(991368231, byteArrayOf(67,-65,31,84,-9,-101,9,33,-84,103,-67,-122,71,-59,65,-50,-40,114,-29)), false))
            put(StrVault.k(1187102652, 1384790256, byteArrayOf(36,47,-102,37,102,125,-103,37,99,111,-31,26,85,-59,-19,-56,-74,47)), prefs.getInt(StrVault.x(57801, byteArrayOf(4,-79,80,-78,-46,-77,41,-44,-119,91), byteArrayOf(43,123,-88,-120,87,-30,-96,66,72,23)), 0))
            put(StrVault.m(684947201, byteArrayOf(70,67,126,71,-123,103,45,-113,67,-85,23,-75,-46,18,27,-30,49,58,-10,-64)), readPersistedInt(StrVault.k(386972690, 1816715299, byteArrayOf(116,116,-119,4,-32,126,-32,40,-64,116,113,-53,-47,103,-37,-94,87,14,-69,21,65,-91,-123)), 100))
            put(StrVault.x(22128, byteArrayOf(-19,15,-122,-16,16,93,18,-67), byteArrayOf(112,32,-64,-54,-71,-19,-45,96,-75)), getCustomProfileDisplayName())
            put(StrVault.m(675831785, byteArrayOf(67,22,107,-93,126,103,4,-121,87,96,-16,-79,110,37,68,73,67,30,-41,-17)), readPersistedBool(StrVault.k(1803920107, 133121755, byteArrayOf(-118,-119,27,108,-49,-96,-47,-56,75,-39,126,16,-72,-122,-67,90,109,-75,39,65,29,-73)), false))
            put(StrVault.x(29391, byteArrayOf(-25,-109,118,-12,-36,-68), byteArrayOf(58,20,-30,-18,-18,-88,90)), readPersistedStr(StrVault.m(1300399430, byteArrayOf(2,95,74,42,-41,-8,-28,-12,103,33,-89,23,55,16,-59)), StrVault.k(1976619096, 2124472832, byteArrayOf(-49,0,100,13,85,-55,-26))))
            put(StrVault.x(41329, byteArrayOf(22,-70,44,-128), byteArrayOf(28,-128,-103,81)), gyroOffsetPitch.toDouble())
            put(StrVault.m(252691763, byteArrayOf(-10,5,-125,-124,-20,29,1,12)), gyroOffsetRoll.toDouble())
            put(StrVault.k(195869102, 1288817076, byteArrayOf(-19,18,-81,112,41,66,-51,-77,5,-53)), accJson)
            put(StrVault.x(57759, byteArrayOf(-110,-44,-96), byteArrayOf(123,-110,-52)), currentPresetId)
            put(StrVault.m(1611344430, byteArrayOf(66,-71,64,-123,78,29)), isMainTeleportOn)
            put(StrVault.k(75463042, 1870618171, byteArrayOf(-56,-35,43,33,-41)), currentStretchRatio)
            put(StrVault.x(14731, byteArrayOf(62,94,104,-109,103,1,18), byteArrayOf(87,-51,-6,-71,-28,-92,7)), ratioTabIsShrink)
            put(StrVault.m(2007778166, byteArrayOf(-24,-53,65,8,-86,-30,47,74,104,-76,31,-101,-45,-65,63,-101)), blurryGfxEnabled)
            put(StrVault.k(1764993818, 872376110, byteArrayOf(126,32,110,85,20,19,5,-85,-1,-111,6,11,-34,124)), blurryGfxLevel)
            put(StrVault.x(3626, byteArrayOf(-111,14,-90,65,-55,-27,-57,-6,-91,65), byteArrayOf(-115,100,110,61,60,-38,-59,115,-3,113)), blurryGfxRenderScale)
            put(StrVault.m(698376696, byteArrayOf(-19,-17,2,115,18,-64,-107,-127,-21,-19,38,5,121,-85,-23)), blackSkyEnabled)
            put(StrVault.k(2013751960, 2140585133, byteArrayOf(74,27,44,-111,-85,-50,-53,-102,56,-48,19,52,34,108)), plasticineMode)
            put(StrVault.x(42239, byteArrayOf(-39,-101,-88,-76,-85,-38,-17,-37,-90,-43), byteArrayOf(11,-66,-16,-110,-30,68,-29,-4,109,-100,-68)), universalGfxDownscale)
            put(StrVault.m(1700917372, byteArrayOf(105,-97,6,-95,7,121,-127,-67,-87,-20,13,-32,103,-24,30,-46,109,-116)), winterThemeEnabled)
            put(StrVault.k(225905561, 1391205734, byteArrayOf(79,-100,-69,123,-75,-6,78,-103,56,90,-42,-9,-115,25)), fpsLockEnabled)
            put(StrVault.x(14189, byteArrayOf(-10,-23,12,-119,-109,4), byteArrayOf(-35,-101,10,-94,-119,-64,54)), fpsLockTarget)
            put(StrVault.m(1253904026, byteArrayOf(-40,-35,-66,-73,-96,-116,71,-42,-67,35)), themeIndex)
            put(StrVault.k(2038091381, 135257709, byteArrayOf(-123,-62,-108,88,17,-52,-59,-39,-96)), hdBgIndex)
            put(StrVault.x(25596, byteArrayOf(65,-8,43,27,72), byteArrayOf(-51,69,-4,-124,-68,-7)), shaderIndex)
            put(StrVault.m(1350763069, byteArrayOf(-92,11,36,-48,-41,-91,-69,3,-29)), fontIndex)
            put(StrVault.k(547831426, 1187523483, byteArrayOf(-95,123,-76,112,-122,66,-67,-28,-126)), chEnabled)
            put(StrVault.x(13470, byteArrayOf(-85,-57,14), byteArrayOf(12,70,75)), chType)
            put(StrVault.m(2082212584, byteArrayOf(-86,62,10,121,90,4,83)), chColorHex)
            put(StrVault.k(890621434, 982162584, byteArrayOf(116,96,-57,-71,28,127,6,117,-56)), chOutline)
            put(StrVault.x(64282, byteArrayOf(14,17,-37,122), byteArrayOf(60,-98,-117,122,23)), previewDayMode)
            put(StrVault.m(955107439, byteArrayOf(4,-43,-45,38,-66,-21)), previewZoomFactor.toDouble())
            put(StrVault.k(1833724334, 1690935152, byteArrayOf(-102,-89,49,-119,-40,-123,110,10,46,57,-122,66,-68,59)), oneClickActive)
            put(StrVault.x(17683, byteArrayOf(-6,-65,107), byteArrayOf(-53,65,-80,126)), togglesJson)
            put(StrVault.m(1951415024, byteArrayOf(78,-100,-34,-27,98,48,109)), slidersJson)
            put(StrVault.k(565531107, 901340811, byteArrayOf(125,87,-11,21,13,30,83,-66)), profilesJson)
            put(StrVault.d(35315, byteArrayOf(83,40,-19,100,110,-10,-82,-107,77,-8,-7,-120,123,26,38,47)), serializeUiLayoutTabsJson())
            put(StrVault.d(39183, byteArrayOf(-12,-86,16,-105,-64,83,29,64,52,120,40,102,115,79,16,84,-126,-128)), uiProfileOrder.joinToString(","))
            put(StrVault.m(1941081511, byteArrayOf(-39,3,65,70,-51,1,-12,-12,44,20,17,-104,-78,37,109,35,-54,34,-120,-95)), prefs.getString(StrVault.d(32981, byteArrayOf(-123,-23,74,-71,84,74,101,-86,-116,47,89,-16,17,16,-66,33,-126,-85,-107,50,90,91)), "") ?: "")
            put(StrVault.d(52010, byteArrayOf(69,-128,-110,126,-71,103,114,35,89,-14,50,-128,23,118,-35)), uiStyleMode.id)
            put(StrVault.k(672606720, 1100753711, byteArrayOf(-52,127,16,61,123,22,59,98,28,-4,-74,25,-79,-66,101,76,99,-22)), defaultBgIndex)
            put(StrVault.d(35849, byteArrayOf(114,-4,-74,20,90,0,-51,7,-50,103,-78,22,55,23,46,-118,-22,-100,81)), blurryTargetPkg)
            put(StrVault.k(1899929945, 1736824822, byteArrayOf(-45,123,-83,47,86,61,-95,105,46,79,-36,-102,3,92,125,83,-47,29,106,-62,46)), blurryTargetLabel)
            put(StrVault.k(81377539, 1046231789, byteArrayOf(-97,-93,-112,-4,108,117,2,114,-91,-57,66,-3,74,87,80,2)), SafeDiagLogger.isDetailedEnabled())
            put(StrVault.d(8652, byteArrayOf(-17,9,14,60,100,76,116,95,106,-30,126,-119,7,26,89)), currentTab)
        }.toString()
    }

    private fun persistMasterConfigSilent() {
        mainHandler.removeCallbacks(persistConfigRunnable)
        mainHandler.postDelayed(persistConfigRunnable, 350L)
    }

    private fun persistMasterConfigNowSync() {
        try {
            val js = buildMasterConfigJson()
            prefs.edit().putString(StrVault.m(1112080979, byteArrayOf(1,3,-66,-108,-58,-35,-41,-27,89,114,-79,-54,21,79)), js).apply()
            runBg {
                try { bridge.saveFullConfigJsonSync(js) } catch (_: Throwable) {}
            }
        } catch (_: Throwable) {}
    }

    private fun saveAllAppSettingsMaster() {
        saveUiLayoutAndProfileOrder()
        persistMasterConfigSilent()
        if (isMainTeleportOn) pushStartAndParamsToBridge()
        syncCrosshairConfig(silent = true)
        showToast(StrVault.d(37003, byteArrayOf(107,-50,122,82,99,-53,28,77,70,37,-81,-88,78,93,-81,90,-93,73,15,-109,-7,-1,17,-89,-62,-101,45,11,-45,-56,20,-72,119,44,72,56,-103)))
    }

    private fun loadSavedMasterConfig(silent: Boolean) {
        val raw = try {
            bridge.loadFullConfigJson().takeIf { !it.isNullOrBlank() }
        } catch (_: Throwable) { null } ?: prefs.getString(StrVault.k(2119925877, 2075570623, byteArrayOf(-32,127,-119,-36,60,-73,96,113,-109,45,-54,-75,-66,11)), "") ?: ""

        isMainTeleportOn = false
        if (raw.isBlank()) return
        try {
            val cfg = JSONObject(raw)
            cfg.optString(StrVault.x(63427, byteArrayOf(50,125,100,65,0,84,-43,-88,-27,-51), byteArrayOf(21,73,-40,105,118,2,-100,-32,-112,35)), "").takeIf { it.isNotBlank() }?.let { impRaw ->
                if ((prefs.getString(StrVault.k(441860841, 1594481174, byteArrayOf(-121,-99,12,-111,-77,27,-118,-115,85,98,-112,-23,-18,31,80,-125,-84,-64,-23,-117,71,-9)), "") ?: "").isBlank()) {
                    prefs.edit().putString(StrVault.d(22618, byteArrayOf(-126,-121,10,-128,-4,-95,56,-115,-64,81,60,-46,43,94,66,-99,-80,-88,-47,16,-109,-59)), impRaw).commit()
                }
            }
            cfg.optString(StrVault.d(21624, byteArrayOf(75,-103,-124,32,-29,-96,87,110,86,-52,11,-96,-97,-23,-54,42)), "").takeIf { it.isNotBlank() }?.let { layRaw ->
                if ((prefs.getString(StrVault.k(1560316725, 2027690747, byteArrayOf(-14,15,-122,-103,-85,-54,123,2,102,-77,77,122,14,107,84,-86,-66,89,-57)), "") ?: "").isBlank()) {
                    prefs.edit().putString(StrVault.d(63415, byteArrayOf(-77,29,59,22,-8,102,117,68,-107,77,-33,-41,93,7,-46,-116,38,58,-94)), layRaw).commit()
                }
            }
            cfg.optString(StrVault.m(321683711, byteArrayOf(93,-98,69,116,-50,57,127,73,-105,-23,89,26,-79,48,113,123,101,-84)), "").takeIf { it.isNotBlank() }?.let { ordRaw ->
                if ((prefs.getString(StrVault.k(918060923, 1463449829, byteArrayOf(54,-101,-90,-58,50,-72,-107,-56,100,3,-33,39,95,-26,-78,-59,83,-73,105,-38,57)), "") ?: "").isBlank()) {
                    prefs.edit().putString(StrVault.k(1834873645, 1157093196, byteArrayOf(-100,-4,49,104,76,28,-113,-32,-15,-94,112,-66,-80,-110,-12,-20,-112,-67,51,93,-121)), ordRaw).commit()
                }
            }
            cfg.optString(StrVault.x(14640, byteArrayOf(29,-23,-99), byteArrayOf(5,-21,76)), "").takeIf { isValidProfileId(it) }?.let { currentPresetId = it }
            if (cfg.has(StrVault.m(1325945393, byteArrayOf(78,-121,-63,-65,-48,-9,-22,21,41,1,105,-114,-8,57,-111,-125,-55,-22)))) prefs.edit().putBoolean(StrVault.k(700082962, 338085124, byteArrayOf(-19,72,-128,-29,126,-88,-98,-54,32,-88,-66,53,-89,113,84,-69,-65,53,-2)), cfg.optBoolean(StrVault.x(41236, byteArrayOf(-2,-122,-42,97,70,-11,-62,125,106), byteArrayOf(-14,82,-102,87,47,-110,-115,69,127)), false)).apply()
            if (cfg.has(StrVault.m(216707613, byteArrayOf(-42,23,-48,-42,-7,127,103,-86,65,-44,65,59,127,16,-38,-40,20,31)))) prefs.edit().putInt(StrVault.k(1806911842, 1713442662, byteArrayOf(63,-45,32,21,-42,-69,19,-86,-126,55,-25,-92,-86,29,100,-56,-127,-93,-75,77)), cfg.optInt(StrVault.x(27925, byteArrayOf(44,-83,122,-85,115,-125,-107,-34,-70), byteArrayOf(14,111,21,81,68,-124,-122,97,-4)), 22).coerceIn(0, 60)).apply()
            cfg.optJSONObject(StrVault.m(336200060, byteArrayOf(20,90,13,-122,92,15,-59,-127)))?.let { profsObj ->
                val ed = prefs.edit()
                injectProfileIds.forEach { pid ->
                    profsObj.optJSONObject(pid)?.let { po ->
                        val d = defaultTuningForProfile(pid)
                        val pp = (StrVault.k(421146674, 1405281456, byteArrayOf(13,-82,89,-24,-46,-25,74,-122,40,113)) + ((pid).toString()) + "_")
                        ed.putInt(pp + StrVault.k(966359630, 1684494515, byteArrayOf(-19,120,48,-128)), po.optInt(StrVault.x(59210, byteArrayOf(-100,-123), byteArrayOf(-53,93)), d.gain).coerceIn(50, 250))
                        ed.putInt(pp + StrVault.m(381353034, byteArrayOf(32,-79,53,105,-40)), po.optInt(StrVault.k(1849312817, 295148014, byteArrayOf(123,72,-118,114,-62)), d.gainX).coerceIn(70, 150))
                        ed.putInt(pp + StrVault.x(34300, byteArrayOf(-10,-126), byteArrayOf(119,23,11)), po.optInt(StrVault.m(1253628520, byteArrayOf(36,36,89,117,97)), d.gainY).coerceIn(70, 150))
                        ed.putInt(pp + StrVault.k(1433436099, 1974550661, byteArrayOf(-126,76,70,-53,-28)), po.optInt(StrVault.x(12424, byteArrayOf(-94,-73), byteArrayOf(63,17,46)), d.chunk).coerceIn(0, 60))
                        ed.putInt(pp + StrVault.m(1559769882, byteArrayOf(-114,96,10,-98,45,32,-108)), po.optInt(StrVault.k(2111813634, 816908542, byteArrayOf(-77,-120,39,5,55,-20,73)), d.predict).coerceIn(0, 5))
                        ed.putInt(pp + StrVault.x(33490, byteArrayOf(52,-45,-52), byteArrayOf(112,-6,-57,-68)), po.optInt(StrVault.m(835944748, byteArrayOf(-81,80,94,31,-28,30,19)), d.inertia).coerceIn(0, 60))
                        ed.putInt(pp + StrVault.k(1062200761, 441777775, byteArrayOf(110,-124,-85,87,-109,-47,-103,-68,-22)), po.optInt(StrVault.x(53334, byteArrayOf(-38,-54,34,-104), byteArrayOf(52,-55,66,-114,89)), d.phaseLead).coerceIn(0, 400))
                        ed.putInt(pp + StrVault.m(708572293, byteArrayOf(18,98,-7,3,2,103,13,84,12,50)), po.optInt(StrVault.k(1408101509, 1235193259, byteArrayOf(-37,-115,-2,63,-112,-63,-108,-58,-69,67)), d.microBoost).coerceIn(0, 60))
                        ed.putInt(pp + StrVault.x(8727, byteArrayOf(32,101,44,-112), byteArrayOf(111,-71,37,107)), po.optInt(StrVault.m(97455896, byteArrayOf(109,122,-19,40,-86,-106,62,-37)), d.settleMs).coerceIn(0, 30))
                        ed.putInt(pp + StrVault.k(686514903, 1744434202, byteArrayOf(59,-112,100,-56,-109,-2,-87,-79,-32,-96,69)), po.optInt(StrVault.x(10027, byteArrayOf(-41,49,-66,-24,57), byteArrayOf(-63,-79,88,69,52,107)), d.touchFilter).coerceIn(0, 90))
                        ed.putInt(pp + StrVault.m(859957720, byteArrayOf(-127,105)), po.optInt(StrVault.k(1667945645, 937977486, byteArrayOf(92,46)), d.dz).coerceIn(0, 200))
                        ed.putInt(pp + StrVault.m(1572245998, byteArrayOf(11,-45)), po.optInt(StrVault.m(458074607, byteArrayOf(-25,-122)), d.nz).coerceIn(0, 5))
                        ed.putInt(pp + StrVault.k(473734335, 1393927206, byteArrayOf(-71,93,-77,-105)), po.optInt(StrVault.x(53427, byteArrayOf(11,-119), byteArrayOf(-81,77)), d.snap).coerceIn(0, 15))
                        ed.putInt(pp + StrVault.m(1929286627, byteArrayOf(14,-16,-83,8,7,110,-33,113,22,54)), po.optInt(StrVault.k(1823690599, 1750642806, byteArrayOf(99,27,-77,-24,-26,-43,66,105,26,-33)), d.straighten).coerceIn(0, 55))
                        ed.putBoolean(pp + StrVault.x(16389, byteArrayOf(-78,74,3), byteArrayOf(-62,113,-30)), po.optBoolean(StrVault.m(1051281420, byteArrayOf(21,-81,-126,97,-4,124)), d.anchor))
                        ed.putBoolean(pp + StrVault.k(405064788, 1718828340, byteArrayOf(72,-68,9,88,39,-116,-12,-46,116,87)), po.optBoolean(StrVault.x(25720, byteArrayOf(42,62,22,112,76,69,-123,105), byteArrayOf(-4,-10,90,-23,-50,32,-37,13)), d.antiTremorRecoil))
                    }
                }
                ed.apply()
            }
            if (cfg.has(StrVault.m(734332080, byteArrayOf(-5,107,-46,-93,58,-115,94,87,76,-58,-65,54,-70,-1,-100,57,0,-7,-20,59)))) {
                val asp = cfg.optInt(StrVault.k(1460422529, 1220175896, byteArrayOf(87,40,92,-90,-91,118,9,-113,-9,-42,-119,17,99,-20,72,-10,121,-2,-70,9)), 100).coerceIn(0, 200)
                savePersistedInt(StrVault.x(62695, byteArrayOf(-103,7,-87,66,-102,-61,33,-40,127,-52,52), byteArrayOf(-77,126,-11,13,54,72,127,25,-125,-95,60,97)), asp)
            }
            cfg.optString(StrVault.m(1541753872, byteArrayOf(126,-126,66,-59,78,-18,71,-101,-31,-94,67,-76,-52,103,-124,-17,-26)), "").trim().takeIf { it.isNotBlank() }?.let {
                customProfileName = it.take(24)
                savePersistedStr(StrVault.k(1297495896, 1696201775, byteArrayOf(-15,-112,11,114,-118,-2,73,-38,-19,89,118,76,-15,-104,-21,-4,-79,-84,47)), customProfileName)
            }
            if (cfg.has(StrVault.x(58432, byteArrayOf(-84,-81,118,24,48,57,108,66,-12,78), byteArrayOf(-73,85,3,67,-64,74,28,45,-30,81)))) {
                savePersistedBool(StrVault.m(1728004438, byteArrayOf(-54,7,-124,-81,-97,-109,-36,73,38,4,40,126,-36,-21,94,-118,75,-59,84,39,-51,66)), cfg.optBoolean(StrVault.k(706834171, 782651386, byteArrayOf(105,-5,-116,52,-30,-80,-20,-7,77,37,98,-10,15,-112,-107,70,-75,-57,-79,63)), false))
            }
            cfg.optString(StrVault.x(51789, byteArrayOf(-6,121,-69,-82,-29,73), byteArrayOf(-113,82,93,87,57,-13,78)), "").takeIf { it.isNotBlank() }?.let {
                savePersistedStr(StrVault.m(2032160679, byteArrayOf(52,30,103,115,89,10,16,121,-29,-109,-85,-126,-67,-11,-37)), it)
            }
            if (cfg.has(StrVault.k(10383835, 896603741, byteArrayOf(-59,-83,96,-16,-128,-13,92,-28)))) {
                gyroOffsetPitch = cfg.optDouble(StrVault.x(40525, byteArrayOf(-105,-6,-32,-82), byteArrayOf(7,43,-19,-69)), gyroOffsetPitch.toDouble()).toFloat()
                savePersistedFloat(StrVault.m(1950101044, byteArrayOf(-93,-31,-103,83,-75,96,71,86,-34,8)), gyroOffsetPitch)
            }
            if (cfg.has(StrVault.k(1307653903, 80929718, byteArrayOf(18,-37,-22,57,-102,66,-124,-118)))) {
                gyroOffsetRoll = cfg.optDouble(StrVault.x(36961, byteArrayOf(-122,114,16,-110), byteArrayOf(9,-2,90,50)), gyroOffsetRoll.toDouble()).toFloat()
                savePersistedFloat(StrVault.m(1552891679, byteArrayOf(-97,-74,-98,1,-35,30,81,-43,-72,55)), gyroOffsetRoll)
            }
            cfg.optJSONObject(StrVault.k(599916308, 607859370, byteArrayOf(8,-56,-55,90,127,-75,-104,-36,-43,-34)))?.let { accObj ->
                allAccordionPrefKeys.forEach { ak ->
                    if (accObj.has(ak)) savePersistedBool((StrVault.k(839752929, 722202581, byteArrayOf(18,84,21,43)) + ((ak).toString())), accObj.optBoolean(ak, false))
                }
            }
            cfg.optString(StrVault.x(47014, byteArrayOf(-37,-32), byteArrayOf(-107,37,46)), "").takeIf { it.isNotBlank() }?.let {
                currentStretchRatio = it
                savePersistedStr(StrVault.m(1664228016, byteArrayOf(72,61,81,-68,-120,106,-106,-58,-5,-28,48,-29,85)), it)
            }
            if (cfg.has(StrVault.k(1842754732, 2088388760, byteArrayOf(-38,-20,37,36,100,-36,-64,65,97,85,-65,120,-123,25)))) {
                ratioTabIsShrink = cfg.optBoolean(StrVault.x(60052, byteArrayOf(108,69,-18,-120,-25,65,50), byteArrayOf(39,33,-64,-92,90,115,-102)), ratioTabIsShrink)
                savePersistedBool(StrVault.m(623998325, byteArrayOf(-88,-42,66,-5,72,56,0,94,42,-65,65,4,-91,24,36,29)), ratioTabIsShrink)
            }
            if (cfg.has(StrVault.k(827293396, 952058480, byteArrayOf(86,-45,122,-25,-94,-127,76,26,-100,78,-93,-52,-41,-106,47,5)))) {
                blurryGfxEnabled = cfg.optBoolean(StrVault.x(9146, byteArrayOf(79,-89,21,-120,0,9,109,3), byteArrayOf(54,5,34,95,-84,98,46,5)), false)
                savePersistedStr(StrVault.m(2000032434, byteArrayOf(-5,12,60,26,-57,-46,-3,91,-94,-21,70,18,70,-20,-50,-77,120,60)), if (blurryGfxEnabled) StrVault.k(691222336, 974741847, byteArrayOf(-10)) else StrVault.m(560799461, byteArrayOf(109)))
            }
            cfg.optInt(StrVault.m(1984754645, byteArrayOf(-69,-125,-18,-67,-39,-69,45,58,99,84,-128,48,-13,-126)), -1).takeIf { it in 1..4 }?.let {
                blurryGfxLevel = it
                savePersistedStr(StrVault.k(364202648, 1427779376, byteArrayOf(-10,-90,95,-96,-38,3,13,72,-66,83,-115,-100,71,119,14,-51)), it.toString())
            }
            cfg.optInt(StrVault.x(10958, byteArrayOf(-15,-2,-126,87,-46,-78,-45,-76,-124,-15), byteArrayOf(49,94,105,-128,-9,-85,110,-80,9,79)), -1).takeIf { it in 40..100 }?.let {
                blurryGfxRenderScale = it
                savePersistedStr(StrVault.m(1488501665, byteArrayOf(28,81,-125,-61,-24,-102,70,-89,-85,-18,-106,-1,6,-106,-122,29)), it.toString())
            }
            // v293: Black Sky removed from UI; keep disabled on restore
            blackSkyEnabled = false
            if (cfg.has(StrVault.m(737687857, byteArrayOf(-93,83,-122,-88,-19,-88,-118,-20,-61,123,-35,28,49,-45)))) {
                plasticineMode = cfg.optBoolean(StrVault.k(616496716, 1050579884, byteArrayOf(33,91,-59,16,41,21,1,75,-6,-99,-11,-77,-41,-75)), true)
                savePersistedStr(StrVault.x(1758, byteArrayOf(-17,-9,25,-110,127,-100,54,-41,119,-55), byteArrayOf(-76,-125,115,67,-68,-49,-36,14,22,59,-59)), if (plasticineMode) StrVault.m(810719583, byteArrayOf(-113)) else StrVault.k(1904222390, 988029505, byteArrayOf(-117)))
            }
            if (cfg.has(StrVault.x(13273, byteArrayOf(1,83,-96,-120,-91,-113,-112,-116,-12,-126), byteArrayOf(-115,113,-98,-9,97,9,-72,59,-119,74,-71)))) {
                universalGfxDownscale = cfg.optBoolean(StrVault.m(82782544, byteArrayOf(-122,-108,23,-85,-17,121,16,15,7,-83,101,-107,19,-92,-68,41,-10,38,-25,-56,44)), false)
                savePersistedStr(StrVault.k(1026445464, 942199900, byteArrayOf(0,46,88,41,-59,47,-61,-112,-3,32,-89,90,94,50,45,-108,-35,-34,-78,11,116,-31,-55,-26)), if (universalGfxDownscale) StrVault.m(1238739565, byteArrayOf(10)) else StrVault.m(827889744, byteArrayOf(123)))
            }
            if (cfg.has(StrVault.k(311185094, 1887090772, byteArrayOf(-81,-123,-57,2,-112,-78,112,87,121,120,-114,60,-102,-50)))) {
                fpsLockEnabled = cfg.optBoolean(StrVault.x(35630, byteArrayOf(61,58,100,-67,-71,55,-69), byteArrayOf(-91,55,-72,-61,52,124,105)), fpsLockEnabled)
                savePersistedStr(StrVault.m(125568687, byteArrayOf(55,28,79,54,-35,76,67,-64,117,16,54,-92,2,55,2,42)), if (fpsLockEnabled) StrVault.k(1148741097, 1047932183, byteArrayOf(11)) else StrVault.m(632008339, byteArrayOf(-74)))
            }
            val fl = cfg.optInt(StrVault.m(1935029099, byteArrayOf(96,93,28,-22,-55,-4,-45,119,-10,112,-91,-86,-35)), fpsLockTarget)
            if (fl >= 60) {
                fpsLockTarget = snapToDeviceFpsTier(fl)
                savePersistedStr(StrVault.k(754259169, 987414991, byteArrayOf(123,25,48,85,-76,-67,-5,-25,-71,104,65,-25,10,114,-96)), fpsLockTarget.toString())
            }
            // v309: ignore any persisted winter flag from older versions.
            LiquidGlassCatalog.winterThemeEnabled = false
            if (cfg.has(StrVault.x(17517, byteArrayOf(69,5,-48,69,-118), byteArrayOf(-123,-18,-70,99,82)))) {
                val ti = cfg.optInt(StrVault.m(492998668, byteArrayOf(120,-97,37,8,-99,-14,50,-59,84,-96)), themeIndex)
                if (ti in LiquidGlassCatalog.THEMES.indices) {
                    themeIndex = ti
                    savePersistedStr(StrVault.k(469430171, 667321530, byteArrayOf(63,59,56,-89,-20,-74,11,-35,-47)), ti.toString())
                }
            }
            // v283: Keep shader permanently locked to Chrome (0); restore iOS / Material 3 UI style & defaultBgIndex!
            shaderIndex = 0
            if (cfg.has(StrVault.x(10646, byteArrayOf(-97,33,11,98,-31,-115,-128), byteArrayOf(-33,65,78,-70,-125,14,113,-34)))) {
                val sm = cfg.optString(StrVault.d(1954, byteArrayOf(8,54,-40,-112,-91,-85,24,-85,121,57,-33,58,62,-76,-11)), StrVault.x(62943, byteArrayOf(61,-70,-32)))
                uiStyleMode = if (sm == StrVault.m(1395873241, byteArrayOf(-46,-70))) UiStyleMode.MATERIAL3 else UiStyleMode.IOS
                LiquidGlassCatalog.uiStyleMode = uiStyleMode
                savePersistedStr(StrVault.d(26952, byteArrayOf(-122,49,117,-20,-96,74,-36,-29,26,53,74,39,-92,-118,67,92,79,-11)), uiStyleMode.id)
            }
            if (cfg.has(StrVault.x(2443, byteArrayOf(32,-58,96,-86,-124,73,51,-89,-95), byteArrayOf(-29,39,-96,94,126,101,-67,119,63)))) {
                val dbi = cfg.optInt(StrVault.m(758063669, byteArrayOf(-115,-121,26,102,-29,122,68,-15,65,121,57,-40,15,63,45,-65,81,-94)), defaultBgIndex)
                if (dbi in LiquidGlassCatalog.DEFAULT_BGS.indices) {
                    defaultBgIndex = dbi
                    savePersistedStr(StrVault.d(6702, byteArrayOf(-58,-110,36,-118,-79,110,-9,39,26,-62,20,111,99,-53,89)), LiquidGlassCatalog.DEFAULT_BGS[dbi].id)
                }
            }
            cfg.optString(StrVault.m(1630330499, byteArrayOf(7,18,-51,90,60,72,57,-111,95,-71,-62,116,15,-54,44,23,-9,-49,127)), "").trim().takeIf { it.contains(".") }?.let { tPkg ->
                val tLbl = cfg.optString(StrVault.m(1772021223, byteArrayOf(-91,-27,-85,6,-27,99,66,-111,47,71,99,-114,-74,9,66,-47,-99,-50,2,-68,-67)), blurryTargetLabel).trim().ifBlank { tPkg }
                blurryTargetPkg = tPkg
                blurryTargetLabel = tLbl
                savePersistedStr(StrVault.d(31216, byteArrayOf(-78,36,-28,-14,6,107,107,-104,-23,-113,0,-39,-33,-110,107,61,-45,78,-57,-73,-117,56,91,102,-65,117)), tPkg)
                savePersistedStr(StrVault.k(1080232947, 1107173316, byteArrayOf(-122,97,-61,-77,-56,-41,60,10,120,-92,-85,104,115,-3,-20,88,50,38,-30,-74,58,-29,-118,-41,-7,4,30,126)), tLbl)
                try { bridge.setBlurryTargetPackage(tPkg, tLbl) } catch (_: Throwable) {}
            }
            if (cfg.has(StrVault.k(24992303, 1946610512, byteArrayOf(-68,52,83,126,28,-43,25,100,75,-4,62,69,-62,-104,73,-87)))) {
                SafeDiagLogger.setDetailedEnabled(activity, cfg.optBoolean(StrVault.x(29574, byteArrayOf(-81,-109,-40,-87,-26,97,108,55), byteArrayOf(-39,23,53,-2,20,54,127,127)), true))
            }
            if (cfg.has(StrVault.d(33558, byteArrayOf(-128,-83,-67,-123,35,55,19,104,99,-122,51,46,60,122,95)))) {
                val st = cfg.optInt(StrVault.k(1668442260, 1999923033, byteArrayOf(121,103,-50,-123,-18,71,-109,46,86,59,-95,46,-103,17,-125)), currentTab).coerceIn(0, 4)
                currentTab = st
                currentFloatTab = st.toFloat()
            }
            if (cfg.has(StrVault.x(31112, byteArrayOf(89,-107,101,8), byteArrayOf(30,-82,104,105,-65)))) {
                val bi = cfg.optInt(StrVault.m(1819048435, byteArrayOf(5,-44,-49,-24,82,58,13,51,46)), hdBgIndex)
                if (bi in LiquidGlassCatalog.HD_BGS.indices) {
                    hdBgIndex = bi
                    savePersistedStr(StrVault.k(378748837, 2057654263, byteArrayOf(111,-65,-34,-53,-96)), LiquidGlassCatalog.HD_BGS[bi].id)
                }
            }
            if (cfg.has(StrVault.x(59673, byteArrayOf(-93,60,-92,49), byteArrayOf(25,51,75,4,98)))) {
                val fi = cfg.optInt(StrVault.m(949006687, byteArrayOf(-5,87,-60,61,-39,11,20,-114,-2)), fontIndex)
                if (fi in LiquidGlassCatalog.FONTS.indices) {
                    fontIndex = fi
                    savePersistedStr(StrVault.k(1570455698, 1744483694, byteArrayOf(-109,83,77,-61,-121,-45,39,116,59,-101)), LiquidGlassCatalog.FONTS[fi].id)
                }
            }
            chEnabled = cfg.optBoolean(StrVault.x(7031, byteArrayOf(-4,-86,-122,9), byteArrayOf(-100,-3,-60,-113,-22)), chEnabled)
            savePersistedBool(StrVault.m(1121564135, byteArrayOf(-98,22,-127,65,18,-17,-59,16,-108,47)), chEnabled)
            chType = cfg.optString(StrVault.k(1709972072, 1900473970, byteArrayOf(109,-76,113,-69,-8,30)), chType)
            savePersistedStr(StrVault.x(17328, byteArrayOf(7,-31,20), byteArrayOf(-77,-56,-39,96)), chType)
            chColorHex = cfg.optString(StrVault.m(564352313, byteArrayOf(36,-30,113,-49,-120,50,-96)), chColorHex)
            savePersistedStr(StrVault.k(666438069, 1806187575, byteArrayOf(-101,-17,41,-94,-10,28,-55,-69)), chColorHex)
            chOutline = cfg.optBoolean(StrVault.x(10152, byteArrayOf(57,-12,-33,39), byteArrayOf(-76,-89,27,-21,-105)), chOutline)
            savePersistedBool(StrVault.m(1758529009, byteArrayOf(-43,66,66,-29,-34,119,-8,-15,84,31)), chOutline)
            if (cfg.has(StrVault.k(1037240016, 685494049, byteArrayOf(-28,2,79,-36,9,-100,-126,1,103)))) {
                previewDayMode = cfg.optBoolean(StrVault.x(37790, byteArrayOf(120,104,2,78), byteArrayOf(102,77,117,-111,-5)), previewDayMode)
                savePersistedBool(StrVault.m(702151471, byteArrayOf(41,-62,-113,-88,73,115,-100,-96,109,-5,-44)), previewDayMode)
            }
            if (cfg.has(StrVault.k(2130855724, 1875068294, byteArrayOf(2,127,97,2,-60,31)))) {
                previewZoomFactor = cfg.optDouble(StrVault.x(5892, byteArrayOf(119,-103,21), byteArrayOf(96,-128,1)), previewZoomFactor.toDouble()).toFloat().coerceIn(1f, 3f)
                savePersistedFloat(StrVault.m(355860167, byteArrayOf(56,-62,-76,14,-114,32,80)), previewZoomFactor)
            }
            oneClickActive = cfg.optBoolean(StrVault.k(29368292, 1470222786, byteArrayOf(40,-124,-67,-119,-117,119,72,-88,5,19,63,25,-7,-12)), oneClickActive)
            savePersistedStr(StrVault.x(60279, byteArrayOf(88,8,108,97,-55,-74,116,-79), byteArrayOf(97,-81,-12,103,-22,-51,-45,123)), if (oneClickActive) StrVault.m(604067302, byteArrayOf(-122)) else StrVault.k(1128185619, 153330201, byteArrayOf(-54)))

            val sl = cfg.optJSONObject(StrVault.x(23405, byteArrayOf(-95,100,27), byteArrayOf(55,98,54,-3)))
            if (sl != null) {
                val keys = sl.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = sl.optInt(k, sliderValues[k] ?: 0)
                    sliderValues[k] = v
                    prefs.edit().putInt(k, v).apply()
                }
            }
            val tg = cfg.optJSONObject(StrVault.m(706187595, byteArrayOf(-118,84,-90,-87,-6,50,-83)))
            if (tg != null) {
                val keys = tg.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val defV = k !in setOf(StrVault.k(1386176551, 655091135, byteArrayOf(24,97,-70,43,-25,-92,81,-102,-119,0,10,-107)), StrVault.x(17135, byteArrayOf(7,-15,20,-70), byteArrayOf(-53,108,78,19,-78)), StrVault.m(36190542, byteArrayOf(16,-1,49,57,119,92,4,11,-59,117,-128,19,97)), StrVault.k(2063108621, 1045372408, byteArrayOf(-26,-45,67,4,-41,-15,-37,121,59,114,50,46,32)), StrVault.x(36607, byteArrayOf(105,-128,82,-121,8,-81), byteArrayOf(-56,3,39,108,76,114,-88)), StrVault.m(1079481632, byteArrayOf(-48,62,-10,-35,86,76,105,1,124,16,89,-5,-82,65,117,10,102)))
                    val v = tg.optBoolean(k, defV)
                    savePersistedBool(k, v)
                    if (k == StrVault.k(1700183210, 731094427, byteArrayOf(-52,18,-30,-20,21,127,79,16,-23))) gyroEnabled = v
                }
            }
            syncEditorSlidersFromProfile(currentPresetId)
            if (silent) {
                val loadedT = readProfileTuning(currentPresetId)
                runBg { try { pushTuningToBridgeSync(loadedT, pushNow = false) } catch (_: Throwable) {} }
            }
            if (!silent) {
                buildFullInterface()
                showToast(StrVault.d(37040, byteArrayOf(6,77,125,13,15,19,-99,74,-3,66,-81,98,9,126,56,-10,-100,77,114,-12,-90,-126,-42,67,109,-64,-67,19,-72,112,7,-61,-112,-61,78,60,-39,35,93,109,120,97,-23,-42,62,43,-98,91,-44,-27,-100,27,74,83,126,-23,49,-112,96,25)))
            }
        } catch (_: Throwable) {}
    }

    private fun uploadCloudPresetNow() {
        val nick = bridge.getSavedNickname().ifEmpty { StrVault.x(54951, byteArrayOf(-75,-57,85), byteArrayOf(21,-4,7)) }
        val js = buildMasterConfigJson()
        runBg {
            val raw = bridge.uploadCloudConfig((((nick).toString()) + StrVault.d(24048, byteArrayOf(-64,26,54,-32,-64,-109,124,-78,-33,28,-43,-123,126,16,118,111))), js)
            mainHandler.post {
                if (destroyed) return@post
                try {
                    val res = JSONObject(raw)
                    val code = res.optString(StrVault.m(1303380814, byteArrayOf(53,-97,-27,122,0,-55,-127,71,-106,80)), "")
                    if (code.isNotBlank()) {
                        cloudCodeInput?.setText(code)
                        showToast((StrVault.m(1837943840, byteArrayOf(65,-72,25,28,-21,-47,54,49,-35,-23,45,-75,4,33,69,92,-33,65,-43,64,2,62,65,-103,-111,40,-124,-60,-7,66,62,105,95,52)) + ((code).toString())))
                    } else {
                        showToast(res.optString(StrVault.k(1255093563, 636287867, byteArrayOf(41,38,0,95,-5,-49,43)), StrVault.d(37077, byteArrayOf(120,-87,90,7,-22,99,-65,-58,79,-97,63,87,72,69,-88,-115,92,41,-69,12,104,-76,-91,-75,-81,-66,-84,-90,-111,103,2,121,16,-120,112,89,48,-123,25,71,-22))))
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
                    val presetStr = res.optString(StrVault.x(64320, byteArrayOf(68,5,47), byteArrayOf(92,74,-88)), "")
                    if (presetStr.startsWith(StrVault.m(1850148107, byteArrayOf(82)))) {
                        prefs.edit().putString(StrVault.k(1070005913, 1993836649, byteArrayOf(-56,-54,56,-17,-103,-58,-22,42,-101,105,-100,66,-59,-58)), presetStr).apply()
                        bridge.saveFullConfigJson(presetStr)
                        loadSavedMasterConfig(silent = false)
                        showToast((StrVault.k(2024765143, 1772275750, byteArrayOf(18,-122,57,-36,-68,44,118,-36,-57,68,66,-112,-56)) + ((code).toString()) + StrVault.m(1878438840, byteArrayOf(-29,102,87,-100,-65,52,-105,-7,-97,116,-34,78,10,-27,77,-2,42))))
                    } else {
                        showToast(res.optString(StrVault.x(26785, byteArrayOf(-72,28,-42), byteArrayOf(-125,46,123,-55)), (StrVault.d(18773, byteArrayOf(-102,-17,-116,-53,-61,-90,-126,-78,16,-92,-86,89,-39)) + ((code).toString()) + StrVault.d(16114, byteArrayOf(-128,49,-51,73,73,113,69,38,-33,81,-64,55,-18,11,99,37,10,21)))))
                    }
                } catch (_: Throwable) {
                    showToast((StrVault.k(1911479626, 852843418, byteArrayOf(-24,102,108,-113,49,124,-40,-102,-46,44,-38,-6,116,-67,-27,-8,-39,22,-91,-126,70,72,-55,-86,49,-7,-48,110,2,100,51,15,112,-93,-14,-50,9,-116,71,-23,24,45,46,25,-60)) + ((code).toString())))
                }
            }
        }
    }

    // =========================================================================
    // MODALS, AVATAR PHOTO PICKER, AUTH, LIFECYCLE
    // =========================================================================
    private fun openChatOverlay() {
        if (!bridge.isSessionHardVerified() || !NativeGuard.isSessionActive() || !O0Il.m16() || ((O0Il.m23() and 0x1FF) != 0x1FF)) {
            showToast(StrVault.d(18421, byteArrayOf(-44,99,15,21,114,-54,56,-21,-86,71,51,87,68,-54,-77,-4,118,-49,-1,-93,43,79,-16,96,-14,-9,86,95,31,-121,74,-24,60,86,54,31,-64,46,-54,64,-34,96,88,-22,-43,-71,17,89,95,-36,57,-24,124,74,10,-74,76,88,-68,-110,-68,-37,10,78,100,16,-79,-52,-121,-7,42,-58,-125,73,42)))
            showAuthScreen(StrVault.d(21458, byteArrayOf(-68,5,25,54,-5,-48,4,-72,106,47,-54,77,13,69,-58,21,25,-115,9,-93,-14,23,127,127,-73,53,-53,-128,-85,-81,-73,23,-120,57,-11,43,-34,123,0,102,-84,80,-25,-117,99,111,-77,-120,-105,-82,-83,31,-51,-66,124,101,-28,-97,-54,40,-99,120,-77,-43,118)))
            return
        }
        animatedBgView?.pause()
        hdBgView?.pause()
        shaderFxView?.pause()
        snowBgView?.pause()
        animateModalShow(ensureChatOverlay())
        val key = bridge.getSavedKey().orEmpty()
        val hwid = bridge.getActiveChatHwid().orEmpty()
        val nick = bridge.getSavedNickname().ifEmpty { StrVault.d(24495, byteArrayOf(64,-10,98,-75,-94,68)) }
        val avFile = if (avatarFile.exists() && avatarFile.length() > 64) avatarFile else null
        chatManager.connect(key, hwid, nick, avFile)
        updateChatRoomTabsUi()
        renderChatMessages()
    }

    private fun openNickEditModal() {
        val modal = ensureNickEditModal()
        nickEditInput?.setText(bridge.getSavedNickname().ifEmpty { "" })
        nickEditInput?.setSelection(nickEditInput?.text?.length ?: 0)
        animateModalShow(modal)
    }

    private fun buildNickEditModal(): FrameLayout {
        val backdrop = FrameLayout(activity).apply {
            setBackgroundColor(Color.argb(150, 8, 10, 14))
            visibility = View.GONE
            isClickable = true
            isFocusable = true
            setOnClickListener { animateModalHide(this) }
        }
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86)
            setPadding(dp(18), dp(20), dp(18), dp(20))
            applyGlass(this, GlassKind.SURFACE, 28, 1.1f)
            isClickable = true
        }
        box.addView(TextView(activity).apply {
            text = StrVault.m(901671400, byteArrayOf(-108,85,36,9,-120,-83,-30,-120,-72,-107,-112,-52,48,-72,-50,-1,-115,-4,40,67,34,48,-65,66,-75,-16,111))
            setTextColor(Color.WHITE)
            textSize = 17f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            gravity = Gravity.CENTER
        })
        box.addView(TextView(activity).apply {
            text = StrVault.k(246398878, 958813431, byteArrayOf(114,-100,-23,115,16,-89,56,-111,119,-77,22,-2,-48,118,51,-124,60,19,33,108,4,8,5,30,66,27,79,51,108,87,32,11,-100,-45,10,91,-13,47,86,42,107,-48,-10,-46,84,-98,-108,-68,-47,72,-88,68,-97,3,-23,-14,25,33,-24,-89,-7,-70,-4,-34,-104,67,-39,-48,112,71,-86,11,-67,-121))
            setTextColor(Color.argb(190, 220, 234, 255))
            textSize = 12f
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(4); bottomMargin = dp(14)
        })

        val et = EditText(activity).apply {
            hint = StrVault.x(25309, byteArrayOf(82,-8,-113,-39,3,109,-50,81,-98,116,-7,-88,-126,-103,68,104,38), byteArrayOf(0,-16,-105,-113,64,-108,-33,-82,-70,47,38,-3,61,47,-117,-46,5,34))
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
        btnRow.addView(createSecondaryButton(StrVault.m(1433058045, byteArrayOf(65,-59,22,61,11,-104,-46,43,-122,-43,-4,-78))) {
            animateModalHide(backdrop)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) })
        btnRow.addView(createPrimaryButton(StrVault.k(1990003552, 413659077, byteArrayOf(-119,-100,-24,-110,-121,38,-88,6,88,-69,-11,43,-77,-86,33,-60,-33,119))) {
            val newNick = et.text?.toString()?.trim() ?: ""
            if (newNick.length < 2) {
                showToast(StrVault.x(42678, byteArrayOf(-79,-100,-23,56,-95,-59,-60,-120,99,44,-26,-108,100,-104,94,70,-65,-84,61,34,-22,57,91,-18,9,-79,97,-10,-18,-14), byteArrayOf(-95,-72,127,-52,-111,-80,-39,79,-24,-27,28,-98,-15,102,54,45,-74,-58,-47,93,29,2,-48,65,-42,-17,100,-16,82,105)))
                return@createPrimaryButton
            }
            val clean = newNick.take(24)
            bridge.savePlayerNickname(clean)
            profNickText?.text = clean
            topPlayerNick?.text = "$clean · "
            refreshAvatarDisplays()
            val avFile = if (avatarFile.exists() && avatarFile.length() > 64) avatarFile else null
            chatManager.updateProfile(clean, avFile)
            animateModalHide(backdrop)
            showToast((StrVault.m(493052402, byteArrayOf(66,65,-80,19,-94,-80,-88,-102,12,-86,70,21,-47,-37,-65,-87,89,117,40,-97,23,21,-71,84,26)) + ((clean).toString())))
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
        chatRoomGlobalBtn?.let { applyGlass(it, if (isGlobal) GlassKind.ACTIVE else GlassKind.BTN_DARK, 999, 1f) }
        chatRoomTeamBtn?.let { applyGlass(it, if (isTeam) GlassKind.ACTIVE else GlassKind.BTN_DARK, 999, 1f) }
        chatRoomDmBtn?.let { applyGlass(it, if (isDm) GlassKind.ACTIVE else GlassKind.BTN_DARK, 999, 1f) }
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
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86)
            setPadding(dp(12), insetTopPx + dp(10), dp(12), insetBottomPx + dp(10))
        }
        chatOverlayInner = inner

        // Top bar of messenger
        val topBar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            applyGlass(this, GlassKind.SURFACE, 26, 1f)
        }
        val backBtn = TextView(activity).apply {
            text = StrVault.m(1152221908, byteArrayOf(6,35,22))
            setTextColor(Color.WHITE)
            textSize = 18f
            gravity = Gravity.CENTER
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            applyGlass(this, GlassKind.BTN_DARK, 999, 1f)
            setOnClickListener {
                val imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                imm?.hideSoftInputFromWindow(chatInputEt?.windowToken, 0)
                chatAdminModal?.visibility = View.GONE
                animateModalHide(backdrop) {
                    animatedBgView?.resume()
                    hdBgView?.resume()
                    shaderFxView?.resume()
                    snowBgView?.resume()
                }
            }
            attachSpringPress(this, 0.92f)
        }
        topBar.addView(backBtn, LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginEnd = dp(10) })

        val titleCol = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86) }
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
                setColor(Color.parseColor(StrVault.k(1484827100, 733420586, byteArrayOf(63,78,-124,10,-76,42,79))))
            }
        }
        chatStatusDot = stDot
        val stTv = TextView(activity).apply {
            text = StrVault.d(33606, byteArrayOf(61,60,-23,-2,-87,-6,13,-42,94,81,-34,-57,112,-113,-40,99,-104,-27,66,-66,-78,116,-72,2,-116))
            setTextColor(Color.argb(200, 210, 225, 255))
            textSize = 11f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.MARQUEE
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
            ellipsize = TextUtils.TruncateAt.MARQUEE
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
        btnGlobal.ellipsize = TextUtils.TruncateAt.MARQUEE
        btnTeam.maxLines = 1
        btnTeam.ellipsize = TextUtils.TruncateAt.MARQUEE
        roomRow.addView(btnGlobal, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) })
        roomRow.addView(btnTeam, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) })
        roomRow.addView(btnDm, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        inner.addView(roomRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(8) })

        // Messages scroll list
        val msgCol = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86)
            setPadding(dp(2), dp(6), dp(2), dp(10))
        }
        chatMessagesCol = msgCol

        val sv = SpringOverscrollScrollView(activity).apply {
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
            text = StrVault.m(422756759, byteArrayOf(99,-58,68))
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
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86)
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
            append(StrVault.d(54865, byteArrayOf(-53,54,37,-38,-38,-34,63,-103,74,-23,76,-27))); append(m.nickname); append(StrVault.m(896796116, byteArrayOf(-94)))
            append(StrVault.d(57902, byteArrayOf(-62,-4,11,-77,-34,-62))); append(m.fromHwid)
            if (!m.senderIp.isNullOrBlank()) {
                append(StrVault.k(1513357951, 698942404, byteArrayOf(-76))); append(StrVault.d(60939, byteArrayOf(-90,96,-121,33))); append(m.senderIp)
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
                    val fb = dispNick.firstOrNull()?.uppercaseChar()?.toString() ?: StrVault.m(1998063190, byteArrayOf(-9))
                    setAvatarBitmap(avBmp, fb)
                }
                capsuleRow.addView(av, LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginEnd = dp(12) })

                val txtCol = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86) }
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
                    ellipsize = TextUtils.TruncateAt.MARQUEE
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
                    ellipsize = TextUtils.TruncateAt.MARQUEE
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
                ellipsize = TextUtils.TruncateAt.MARQUEE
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
                    val fb = baseNick.firstOrNull()?.uppercaseChar()?.toString() ?: StrVault.m(2050732647, byteArrayOf(-58))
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
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86)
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
                    setTextColor(if (m.isAdminSender) Color.parseColor(StrVault.k(1698976939, 714637820, byteArrayOf(107,-118,-57,37,-122,5,97))) else theme().accentBright)
                    textSize = 11.5f
                    typeface = Typeface.create(activeFont(), Typeface.BOLD)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.MARQUEE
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
                        val snippet = m.text.replace(StrVault.m(1595062231, byteArrayOf(-97)), StrVault.m(2128665178, byteArrayOf(-30))).take(42)
                        val quotePrefix = StrVault.k(1301850691, 67510871, byteArrayOf(-5,48,-83,79,47)) + baseNick + StrVault.m(1736525379, byteArrayOf(96,-21)) + snippet + StrVault.m(1054631986, byteArrayOf(-51))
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
                m.timestamp + StrVault.k(1961993713, 487347433, byteArrayOf(63,-21,27,-13,27)) + m.senderIp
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

    private fun openAvatarPickerModal() { animateModalShow(ensureAvatarPickerModal()) }
    private fun openAdaptiveOverlay() {
        val ov = ensureAdaptiveOverlay()
        adaptiveResetUiAction?.invoke()
        animateModalShow(ov)
    }

    private data class TrailPt(val x: Float, val y: Float, val tMs: Long, val strokeId: Int) { override fun toString(): String = "" }

    private fun buildAdaptiveOverlay(): FrameLayout {
        val overlay = FrameLayout(activity).apply {
            setBackgroundColor(Color.argb(232, 5, 8, 18))
            visibility = View.GONE
            isClickable = true
            isFocusable = true
        }

        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86)
            setPadding(dp(18), dp(18), dp(18), dp(18))
            applyGlass(this, GlassKind.SURFACE, 28, 1f)
        }

        // Top header
        val titleTv = TextView(activity).apply {
            text = "Автонастройка прицела"
            setTextColor(Color.WHITE)
            textSize = 18f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
        }
        val subTv = TextView(activity).apply {
            text = "Проведите пальцем по полю — подберём настройку под ваш стиль движения."
            setTextColor(Color.argb(195, 224, 236, 255))
            textSize = 12f
        }
        card.addView(titleTv)
        card.addView(subTv, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(4); bottomMargin = dp(8) })

        // v127 Hardware + Hz + ROM Libraries Telemetry Box (shows exact phone, Hz lib & ROM lib!)
        val hwJson = try { JSONObject(bridge.getAdaptiveHardwareSummaryJson()) } catch (_: Throwable) { JSONObject() }
        val hwPhoneName = hwJson.optString(StrVault.k(758994587, 1351324236, byteArrayOf(77,-127,-47,60,-94,-23,68,115,-96)), android.os.Build.MODEL ?: StrVault.x(53414, byteArrayOf(-1,-88,-71), byteArrayOf(-72,53,-105,-39)))
        val hwHzTier = hwJson.optInt(StrVault.m(1074106985, byteArrayOf(-89,61,50,-51,-39,-25)), 120)
        val hwTouchHz = hwJson.optInt(StrVault.k(977183973, 79895276, byteArrayOf(-88,98,86,-128,-75,-98,-31)), 240)
        val hwHzLib = hwJson.optString(StrVault.x(25281, byteArrayOf(68,65), byteArrayOf(40,-53,-6)), (StrVault.m(303256068, byteArrayOf(-13,-76)) + ((hwHzTier).toString()) + StrVault.k(926911257, 253863222, byteArrayOf(114,15,12,-35,-94,57,2,5,88,-81,-63))))
        val hwRomName = hwJson.optString(StrVault.m(1528032850, byteArrayOf(69,-119,-116,-48,-60,-86,7)), StrVault.k(1919617638, 407264142, byteArrayOf(-109,-70,-57,-87,72,-110,-88)))
        val hwEstLagMs = hwJson.optInt(StrVault.x(51645, byteArrayOf(-66,119,58,43), byteArrayOf(-24,-34,-90,14)), 18)
        val hwRecChunk = hwJson.optInt(StrVault.m(102214934, byteArrayOf(-76,-78,73,-25,17,-48,42,-46)), 8).coerceIn(4, 14)
        val hwRecPred = hwJson.optInt(StrVault.k(1532659407, 285042631, byteArrayOf(-125,-71,-67,99,-25,-51,-29,82,-119,4)), 2).coerceIn(0, 5)
        val hwHzHint = hwJson.optString(StrVault.x(25829, byteArrayOf(85,-55,52), byteArrayOf(-93,-118,49)), "")
        val hwRomHint = hwJson.optString(StrVault.m(668660699, byteArrayOf(77,20,64,-93,-84,-98,-71)), "")
        val hwWeaknesses = hwJson.optString(StrVault.k(1055311237, 105358147, byteArrayOf(-47,102,71,-18,61,-58,-15,78,57,111)), "")
        val hwWeakFixes = hwJson.optString(StrVault.x(22547, byteArrayOf(-117,-16,-94,-128,-93,36), byteArrayOf(32,34,-68,111,-97,78,-18)), "")
        val hwSharpPolish = hwJson.optInt(StrVault.m(1023283934, byteArrayOf(60,76,-12,-120,0,-10,75,88,-61,64,-47,62,24,2,91,-114,100,56)), 0).coerceIn(-6, 6)
        val hwIsTablet = hwJson.optBoolean(
            StrVault.d(26299, byteArrayOf(116,33,-25,84,-49,108,67,71)), false
        ) || activity.resources.configuration.smallestScreenWidthDp >= 600
        val hwFormFactor = hwJson.optString(StrVault.d(29882, byteArrayOf(-80,32,-49,-32,89,85,66,-43,-31,96,-28,126,-60,56,70)), if (hwIsTablet) StrVault.d(33465, byteArrayOf(-121,83,-29,-34,-87,-89,28,-37,124,93,-47,94,-93,-1,-94,-98,11,89,13,-1)) else StrVault.d(37048, byteArrayOf(31,-128,-19,33,15,-31,74,51,-14,-83,-121,-49,59,-85,-86,-8)))
        val hwDiagInches = hwJson.optDouble(StrVault.d(40631, byteArrayOf(-97,-90,-122,-48,93,-20,-72,30,39,-49,-79,-121,-15,-104)), if (hwIsTablet) 10.5 else 6.6)
        val hwSocName = hwJson.optString(StrVault.d(44214, byteArrayOf(-32,-119,82,-10,59,99,-101)), "")
        val hwGpuName = hwJson.optString(StrVault.k(1486461920, 1589347864, byteArrayOf(-43,61,80,93,-7,58,-76)), "")
        val hwPanelType = hwJson.optString(StrVault.x(23558, byteArrayOf(-76,-66,-82,21), byteArrayOf(123,-118,-34,-13,92)), "")
        val hwThermCeil = hwJson.optDouble(StrVault.m(403467082, byteArrayOf(84,-58,74,-26,-102,68,76,44,-126,-108,78,-120,-115,91,1)), 42.0)

        val hwInfoBox = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86)
            setPadding(dp(12), dp(9), dp(12), dp(9))
            applyGlass(this, GlassKind.CARD, 18, 1f)
        }
        hwInfoBox.addView(TextView(activity).apply {
            text = (((if (hwIsTablet) StrVault.k(1135766605, 276801931, byteArrayOf(94,55,-75,-31)) else StrVault.k(924177655, 149197722, byteArrayOf(89,46,72,-1))).toString()) + " " + ((hwPhoneName).toString()) + StrVault.d(60966, byteArrayOf(112,11,39,74,-50)) + ((hwFormFactor).toString()) + StrVault.x(29440, byteArrayOf(-80,-63)) + ((String.format(Locale.US, StrVault.x(42783, byteArrayOf(-104,-13), byteArrayOf(108,-82)), hwDiagInches)).toString()) + StrVault.d(61191, byteArrayOf(-1,102,113,20,-33,72,-43,-67,22)) + ((hwHzTier).toString()) + StrVault.x(33395, byteArrayOf(-59,19,-69), byteArrayOf(-101,22,-89,-16)) + ((hwTouchHz).toString()) + StrVault.d(25953, byteArrayOf(6,-42,94,59,-73,-118,1,-52,-61,-19,53,20,60)))
            setTextColor(Color.WHITE)
            textSize = 12f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
        })
        if (hwSocName.isNotEmpty()) {
            hwInfoBox.addView(TextView(activity).apply {
                text = (StrVault.k(1850383946, 1215100804, byteArrayOf(97,-51,127,-115,-69)) + ((hwSocName).toString()) + StrVault.x(53764, byteArrayOf(98,-120), byteArrayOf(63,-83,-99)) + ((hwGpuName).toString()) + StrVault.x(21964, byteArrayOf(-59,-35), byteArrayOf(102,-19,-3)) + ((hwPanelType).toString()) + StrVault.m(210997512, byteArrayOf(-128,46,114,91,-68,7,-2,-40,27,-9,-5,-65,115,-75,-42,-99)) + ((String.format(Locale.US, StrVault.x(60936, byteArrayOf(-125,-104), byteArrayOf(-7,34)), hwThermCeil)).toString()) + StrVault.k(1295633133, 1668974170, byteArrayOf(-68,-104,-29)))
                setTextColor(Color.argb(225, 224, 240, 255))
                textSize = 10.5f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(2) })
        }
        hwInfoBox.addView(TextView(activity).apply {
            text = (StrVault.m(1759402893, byteArrayOf(79,77,67,-100)) + ((hwRomName).toString()) + StrVault.x(1983, byteArrayOf(97,-9), byteArrayOf(113,2,-27)) + ((hwHzLib).toString()) + StrVault.d(38040, byteArrayOf(34,-92,-101,-118,-112,-116,-54,118,-56,52,-43,-83,45,-24,-92)) + ((hwEstLagMs).toString()) + StrVault.m(1989447040, byteArrayOf(89,67,-53,3,19,-118,51,-50,37,-12,95,-71,-118,65,84,-30,56,20,-37,-15,74,120,-121,68,-8,27,99,-37,-99,39,-58,-48,-4,-63,-111,-95,-70,57,54,-121,-122,-58,-93,-31,60,-21,-2,-63,-70,82)))
            setTextColor(theme().accentBright)
            textSize = 11f
            typeface = Typeface.create(monoFont(), Typeface.BOLD)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(3) })
        if (hwHzHint.isNotEmpty() || hwRomHint.isNotEmpty()) {
            hwInfoBox.addView(TextView(activity).apply {
                text = listOf(hwHzHint, hwRomHint).filter { it.isNotEmpty() }.joinToString(StrVault.m(1548718751, byteArrayOf(68)))
                setTextColor(Color.argb(195, 224, 236, 255))
                textSize = 10.5f
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(3) })
        }
        if (hwWeaknesses.isNotEmpty()) {
            hwInfoBox.addView(TextView(activity).apply {
                text = (StrVault.k(886356927, 1972895924, byteArrayOf(76,-35,-117,111,-66,-17,109,-55,-118,74,-108,96,18,94,59,-76,-121,-49,-98,-9,10,30,101,-39,84,-43,26,68,-5,43,13,-114,-35,-9,95,-125,-76,-125,51,16,-87,13,51,95,-66)) + ((hwWeaknesses).toString()))
                setTextColor(Color.parseColor(StrVault.k(1767544382, 1179098779, byteArrayOf(-65,47,-69,60,86,125,-108))))
                textSize = 10.5f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4) })
        }
        if (hwWeakFixes.isNotEmpty()) {
            hwInfoBox.addView(TextView(activity).apply {
                text = (StrVault.x(13879, byteArrayOf(13,104,103,18,-41,14,-38,-14,-103,60,-31,90,23,-114,-104), byteArrayOf(66,55,124,-50,93,-71,81,-107,-36,82,-45,5,-54,-102,16,61)) + ((hwWeakFixes).toString()))
                setTextColor(Color.parseColor(StrVault.x(12555, byteArrayOf(23,-79,120), byteArrayOf(-62,89,27,-34))))
                textSize = 10.5f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(2) })
        }
        card.addView(hwInfoBox, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(10) })

        // State for virtual-space calibration & testing
        val selectedPred = hwRecPred.coerceIn(0, 5)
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

        var calibJitterFactor = prefs.getFloat(StrVault.k(1752461468, 1015330091, byteArrayOf(57,-3,43,88,-102,-28,22,-73,-87,-44,123,0,-87,51,51,104,-81,-69,-102,54,-45,-50,-43,31,68)), 0.30f).coerceIn(0f, 1f)
        var calibSpeedFactor = prefs.getFloat(StrVault.k(138138455, 129804067, byteArrayOf(-90,-122,-56,111,57,-96,-45,-111,90,-65,-124,-9,-62,-58,70,-113,23,-27,-28,17,110,-106,-120,82)), 0.30f).coerceIn(0f, 1f)

        fun scaleAdaptiveBySharpness(base: ProfileTuning, sharpPct: Int): ProfileTuning {
            val sp = sharpPct.coerceIn(0, 200)
            val t = sp / 200.0f
            val sharpChunk = (24 + kotlin.math.round(t * 36.0f).toInt()).coerceIn(24, 60)
            val sharpPhase = (180 + kotlin.math.round(t * 220.0f).toInt()).coerceIn(180, 400)
            return base.copy(
                gain = 100, gainX = 100, gainY = 100, chunk = sharpChunk,
                predict = 0, inertia = 0, phaseLead = sharpPhase, microBoost = 0,
                settleMs = 0, touchFilter = 0, dz = 0, nz = 0, snap = 0, straighten = 0,
                anchor = false, antiTremorRecoil = false
            )
        }

        var solvedTuning = defaultTuningForProfile(StrVault.k(1120001404, 1160302692, byteArrayOf(-80,-104,-70,30,97,125,-77,-32,22,-3,-118,32,-54)))
        var autoSharpnessPct = readPersistedInt(StrVault.m(808713248, byteArrayOf(-127,-93,-101,112,-20,103,34,-38,53,-29,-27,-32,104,67,6,37,-45,37,-41,-63,-34,51,-106)), 100).coerceIn(0, 200)
        sliderValues[StrVault.x(18333, byteArrayOf(125,-59,-74,-91,100,2,90,-115,46,0,-98), byteArrayOf(-122,-107,-2,-127,-4,109,-51,80,103,79,77,-60))] = autoSharpnessPct
        var adaptSliderLivePushRunnable: Runnable? = null
        var testRunnable: Runnable? = null

        val statusTv = TextView(activity).apply {
            text = StrVault.m(82484890, byteArrayOf(77,-33,123,37,-95,96,-128,9,-31,-115,-82,-46,-127,87,-69,76,49,-32,91,0,53,-115,-60,50,-13,119,-124,42,-120,26,75,74,-79,27,-79,-36,-51,-39,-38,-11,-31,-52,-109,-53,59,118,-68,-102,53,119,48,114,126,-26,108,16,-33,-52,-59,-47,95,-98,-126,116,-125,-127,-34,103,41,42,-123,-49,72,78))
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
            text = StrVault.k(1710062129, 1706705171, byteArrayOf(-85,-91,-71,-13,120,88,123,37,96,23,-11,57,102,-24,59,-48,55,-16,-21,126,-12,-68,34,-56,77,46,43,-126,28,28))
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
                    capsuleLabel.text = if (pct == 0) StrVault.m(426272645, byteArrayOf(-111,-125,91,-31,-46,94,24,-65,126,54,-31,-128,-113,-7,-96,-52,101,-36,-68,106,1,22,-41,-5,23,31,86,-39,87,-115)) else (StrVault.d(6684, byteArrayOf(8,-28,-73,66,96,-125,47,-49,113,-56,-127,-98,-80,104,82,25,-94,109,50,-15,6,-90,-72,11)) + ((pct).toString()) + "%")
                }
                1 -> {
                    capsuleLabel.text = "Тестирование…"
                }
                2 -> {
                    capsuleLabel.text = StrVault.x(22760, byteArrayOf(-31,-2,-57,1,-84,-99), byteArrayOf(112,100,120,59,59,71))
                }
            }
        }

        fun runHiddenVirtualSpaceSolveAndTest() {
            testRunnable?.let { mainHandler.removeCallbacks(it) }
            phase = 1
            statusTv.text = "Подбираем настройки…"
            updateCapsuleAppearance()

            // Hidden virtual-space mathematical analysis:
            // Computes speed, tremor/angle jitter, and lowers gain (0.50..1.00) + adds 1:1 inertia compensation
            val avgSpeed = if (speedList.isNotEmpty()) speedList.average().toFloat() else 14f
            val avgJitter = if (jitterList.isNotEmpty()) jitterList.average().toFloat() else 0.25f

            // Higher jitter or overly aggressive flick speed -> reduce gain down to 0.50..0.95 & boost inertia for 1:1!
            val jitterFactor = (avgJitter / 0.85f).coerceIn(0f, 1f)
            val speedFactor = ((avgSpeed - 10f) / 38f).coerceIn(0f, 1f)
            calibJitterFactor = jitterFactor
            calibSpeedFactor = speedFactor
            prefs.edit()
                .putFloat(StrVault.k(1070690803, 1198668199, byteArrayOf(88,24,13,34,-4,115,92,111,36,-120,15,41,39,58,82,31,54,110,-91,-97,32,-116,-56,-25,54)), jitterFactor)
                .putFloat(StrVault.k(95338534, 2098268572, byteArrayOf(100,39,-24,-116,-11,-120,77,-72,-107,4,-102,83,-28,10,-79,117,54,88,50,73,-110,-97,100,117)), speedFactor)
                .apply()

            // v240: Device-Adapted Strict 1:1 Base Calibration (only essential sharpness & latency params!).
            // 0% slider = clean 1:1 device baseline; raising 0% -> 200% scales EVERY sharpness & response knob upward!
            val sharpBonus = hwSharpPolish.coerceIn(0, 8)
            val lagComp = ((hwEstLagMs - 10).coerceIn(0, 26) * 0.65f).toInt()
            val hzPredBonus = if (hwHzTier <= 65) 1 else 0
            val optChunk = (hwRecChunk.coerceIn(6, 8) + (if (hwIsTablet) 1 else 0)).coerceIn(6, 8)
            val basePhaseLead = (64 + lagComp + sharpBonus + (speedFactor * 7f).toInt() - (jitterFactor * 4f).toInt()).coerceIn(62, 88)
            val baseMicroBoost = (10 + (lagComp / 6) + ((1.0f - jitterFactor) * 3f).toInt()).coerceIn(10, 15)
            val basePred = (selectedPred.coerceIn(1, 2) + hzPredBonus).coerceIn(1, 2)
            val baseSnap = if (jitterFactor > 0.50f) 2 else 1
            val baseStraighten = (22 + (jitterFactor * 8f).toInt()).coerceIn(22, 30)

            solvedTuning = ProfileTuning(
                gain = 100,
                gainX = 100,
                gainY = 100,
                chunk = optChunk,
                predict = basePred,
                inertia = 0,
                phaseLead = basePhaseLead,
                microBoost = baseMicroBoost,
                settleMs = 0,
                touchFilter = (8 + (jitterFactor * 6f).toInt()).coerceIn(8, 14),
                dz = 0,
                nz = 0,
                snap = baseSnap,
                straighten = baseStraighten,
                anchor = false,
                antiTremorRecoil = true
            )

            val finishTask = Runnable {
                if (!isUiAlive()) return@Runnable
                phase = 2
                val prev = scaleAdaptiveBySharpness(solvedTuning, autoSharpnessPct)
                statusTv.text = (StrVault.m(56335039, byteArrayOf(-34,-89,53,-123)) + ((autoSharpnessPct).toString()) + StrVault.x(27761, byteArrayOf(74,-86,117,20,-79,-57,119), byteArrayOf(43,79,-106,-35,70,-57,-111,28)) + ((prev.gain).toString()) + StrVault.x(24980, byteArrayOf(10,-54,89,38,-88,87,-24), byteArrayOf(-128,-25,12,15,-6,110,-122)) + ((prev.phaseLead).toString()) + StrVault.k(2021346154, 1446648311, byteArrayOf(-85,-37,-102,3,110,-72,-13,-44,-98,64,92,19,40,-72,-82)) + ((prev.straighten).toString()))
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
            private val cachedGridPath = android.graphics.Path()
            private var cachedGridW = 0
            private var cachedGridH = 0

            override fun onDraw(canvas: Canvas) {
                super.onDraw(canvas)
                val w = width.toFloat()
                val h = height.toFloat()
                if (width != cachedGridW || height != cachedGridH) {
                    cachedGridW = width
                    cachedGridH = height
                    cachedGridPath.reset()
                    val step = dpf(32f)
                    var gx = step
                    while (gx < w) {
                        cachedGridPath.moveTo(gx, 0f)
                        cachedGridPath.lineTo(gx, h)
                        gx += step
                    }
                    var gy = step
                    while (gy < h) {
                        cachedGridPath.moveTo(0f, gy)
                        cachedGridPath.lineTo(w, gy)
                        gy += step
                    }
                }
                canvas.drawPath(cachedGridPath, gridPaint)

                val now = System.currentTimeMillis()
                val lifeMs = 380L
                val it = trailPoints.iterator()
                while (it.hasNext()) {
                    if (now - it.next().tMs > lifeMs) it.remove()
                }

                if (trailPoints.isEmpty()) {
                    val hint = when (phase) {
                        1 -> "Идёт тестирование…"
                        2 -> StrVault.x(11722, byteArrayOf(74,-35,87,-87,120,115,77,-30,41,-109,-125,115,29,-9,72,54,60,85,-60,0,-116,120,125,54,75,38,-100,-101,-35,-122,-109,-35,94,-69,98,107,-60,-97,111,35,110,-76), byteArrayOf(26,-63,119,-106,15,3,-53,-6,111,-13,-40,110,-105,-31,-36,26,-92,102,60,99,-57,-95,81,89,-51,-116,-107,-37,126,86,29,-58,115,47,-52,118,-7,-47,18,-59,-17,-26,36))
                        else -> StrVault.m(67163611, byteArrayOf(-88,22,-94,-23,36,-118,-26,-123,-45,-16,-92,-125,55,52,91,7,104,-52,43,10,-48,70,-58,68,80,33,99,-80,58,92,95,-58,58,-43,-82,-46,-37,6,126,69,-29,-106,-96,112,-77,-80,79,114,74,101,73,24,-89,106,72,-51,-32,102,-7,44,105,33,52,-38,7,-106,28,-57,-20,-73,74,12,103,34,-4,-59,-80,-78,-11,-47))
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
                                statusTv.text = (StrVault.x(43067, byteArrayOf(68,-53,-48,65,-7,11,122,4,-15,-35,-127,-53,-23,-81,66,94,-18,17,73,-6,110,58,-128,-74,78,-88,-73,53,12,-109,-83,-12,59,-31,-61,-68,14,-121,-57,-19), byteArrayOf(112,-108,48,80,-62,-92,69,-30,21,63,100,-67,-72,69,-45,-76,118,86,-27,8,93,102,79,-119,-84,37,49,44,-9,-101,-108,11,-29,-98,-24,-82,-33,67,-41,-108)) + ((pct).toString()) + "%")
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

        card.addView(createProSliderRow(
            id = StrVault.x(3996, byteArrayOf(-19,13,-86,-105,125,-98,20,-78,-66,120,-30), byteArrayOf(-108,-116,78,-87,-104,79,-2,-40,-93,109,90,124)),
            label = StrVault.x(21140, byteArrayOf(-38,-45,-87,-80,-79,12,126,85,-6,-81,-16,127,-92,-122,-61,16,-95,-2,-113,-65,-3,43,9,107,-64,-4), byteArrayOf(-107,-25,-60,115,-125,-96,95,114,-36,-85,70,42,-83,64,26,-14,-72,-124,-103,-64,13,72,-61,7,49,84,-73)),
            minVal = 0,
            maxVal = 200,
            step = 5,
            hint = StrVault.m(655187373, byteArrayOf(-74,-97,-113,115,127,-79,106,-120,101,-77,-94,4,67,39,-25,92,99,-25,-79,-72,-85,122,-13,-33,-70,31,94,-54,9,-65,-34,28,-103,79,-40,3,82,71,-42,47,55,-109,-60,47,-50,88,103,-103,-20,-35,-58,12,-36,93,-68,9,27,-113,-38,-121,-91,43,-64,87,23,122,85,121,16,3,-27,123,-8,82,-116,-43,-94,-36,7,22,-47,13,-96,-122,-49,43,-76,-41,-47,79,-14,-74,65,-49,6,29,-117,34,-106,125,108,99,30,86,7,-114,18,-116,-62,49,-72,-56,-75,-39,112,-12,-31,-69,-73,-127,88,-16,-40,114,63,-79,-46,-114,-88,-110,20,-105,88,-31,121,-48,28,-34,44,79,-90,-50,51,87,-95,-112,-78,88,-83,29,-82,126,-58,49,111,92,-18,-20,-44,9,-23,49,65,-97,-43,90,78,2,31,-4,-12,-76,4,-110,29,22,34,-19,-10,98,-116,83,111,108)),
            formatter = { v ->
                when {
                    v == 0 -> StrVault.x(23293, byteArrayOf(62,-75,56,-26,-96,80,-32), byteArrayOf(-86,-87,90,10,-118,12,7))
                    v < 50 -> (((v).toString()) + StrVault.d(60982, byteArrayOf(-50,-111,-25,-46,10,105,77,-120,-99,114,-63,41,54,121,125,36,117,62,86)))
                    v < 90 -> (((v).toString()) + StrVault.k(346103797, 218821833, byteArrayOf(-78,10,99,-32,-21,-20,53,13,-56,-29,-126,29,87,-47,125,92,92)))
                    v <= 115 -> (((v).toString()) + StrVault.d(49500, byteArrayOf(-75,-36,-93,-123,125,39,48,-26,77,16,-82,13,-32,52,-90,-58,-61)))
                    v < 175 -> (((v).toString()) + StrVault.d(54737, byteArrayOf(-25,70,-111,-83,-70,9,21,79,-104,103,12,-127,-50,-71,74,20,21)))
                    else -> (((v).toString()) + StrVault.m(2044323281, byteArrayOf(-96,5,79,90,63,64,13,-28,-61,13,-114,96,31)))
                }
            }
        ) { value ->
            autoSharpnessPct = value.coerceIn(0, 200)
            savePersistedInt(StrVault.d(9933, byteArrayOf(-122,16,98,30,70,-111,51,96,-24,1,48,85,102,-54,-16,33,-115,-54,-75,-7,79,-72,104)), autoSharpnessPct)
            val prev = scaleAdaptiveBySharpness(solvedTuning, autoSharpnessPct)
            saveTuningObjectForProfile(StrVault.m(1319217995, byteArrayOf(38,32,-2,-20,-33,-105,126,87,26,102,54,-107,104)), prev)
            if (currentPresetId == StrVault.k(204126422, 1948690093, byteArrayOf(-78,-77,-88,124,-81,-109,-1,34,90,-45,123,102,-100))) {
                loadProfileTuningIntoEditor(StrVault.m(1447477913, byteArrayOf(-67,-42,76,24,45,120,-54,-76,-67,-66,25,82,0)), pushToEngine = true)
            }
            statusTv.text = (StrVault.m(1222891297, byteArrayOf(-34,87,116,72)) + ((autoSharpnessPct).toString()) + StrVault.d(59129, byteArrayOf(-117,-6,61,2,-64,-6,-96,43,113,60,100,95,30,-11,105)) + ((prev.gain).toString()) + StrVault.k(770425838, 732629140, byteArrayOf(27,-30,17,70,-73,27,-116,77,-121,-85,36,-48,55,7)) + ((prev.phaseLead).toString()) + StrVault.d(27203, byteArrayOf(22,100,74,-56,-89,117,-67,-77,-38,22,11,41,-80,36,11)) + ((prev.straighten).toString()))
            adaptSliderLivePushRunnable?.let { mainHandler.removeCallbacks(it) }
            val r = Runnable {
                if (destroyed) return@Runnable
                runBg {
                    pushTuningToBridgeSync(prev, pushNow = (currentPresetId == StrVault.d(27837, byteArrayOf(-102,-83,35,106,74,-3,-127,-64,-21,-60,-55,85,-23))))
                }
                profileCardsContainer?.let { c -> populateProfileCards(c, loadMergedProfiles()) }
                refreshPowerStateUi(animate = false)
            }
            adaptSliderLivePushRunnable = r
            mainHandler.postDelayed(r, 45L)
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) })

        // Prediction & 1:1 conservation note.
        card.addView(TextView(activity).apply {
            text = StrVault.x(55330, byteArrayOf(-60,2,48,-126,-57,-6,67,-57,88,102,-7,80,-50,14,-74,38,79,101,69,6,-7,-24,-54,115,-19,21,-11,-108,102,49,-25,115,-42,57,-58,43,-60,-3,94,-11,-118,26,55,-72,20,45,-34,20,96,-93,-87,60,125,29,-124,-75,99,102,53,99,-61,-89,69,-44,-16,93,-91,-10,104,-123,68,40,80,126,91,-74,99,73,-30,-41,-25,-51,88,-16,87,-125,44,81,61,58,-92), byteArrayOf(-47,95,46,-125,112,75,-46,3,-65,32,-121,80,51,-111,9,100,-101,-54,-49,-94,116,-74,112,-127,-82,58,-53,-24,-7,116,-105,-68,25,92,-64,17,116,-116,-59,-90,82,-61,-31,64,-97,59,-29,-123,-10,-55,-78,8,42,37,-33,-55,-119,-44,-18,-127,-76,-43,-100,37,82,-79,-75,-22,108,41,65,12,-126,119,-16,-99,12,122,2,100,14,10,111,-81,-52,63,21,-30,-72,65,1))
            setTextColor(Color.argb(185, 224, 236, 255))
            textSize = 11f
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(4), dp(8), dp(10))
        })

        // Capsule click: only saves & applies when phase == 2 ("Готово" without tint)
        capsule.setOnClickListener {
            if (phase == 0 && !prefs.getBoolean(StrVault.m(168806100, byteArrayOf(119,-39,-48,4,49,-67,46,-94,36,-56,27,35,-89,-68,-96,-3,-28,33,80)), false)) {
                showToast(StrVault.m(1057865367, byteArrayOf(-38,100,-93,-95,-38,-87,-43,112,-28,83,-15,-113,119,-69,-118,96,102,49,-39,-15,-33,68,-68,125,86,20,4,-43,99,112,112,-123,-71,55,65,-37,-78,-68,66,-39,24,-68,-87,-94,80,-64,-30,-24,86,54,-44,-96,-68,-52,47,88,-32,12,88,-3,-5,114,-45,62,-40)))
                return@setOnClickListener
            }
            if (phase == 1) {
                showToast("Дождитесь окончания тестирования…")
                return@setOnClickListener
            }
            try {
                val safeAutoSharp = autoSharpnessPct.coerceIn(0, 200)
                val sharpnessAdjustedTuning = scaleAdaptiveBySharpness(solvedTuning, safeAutoSharp)
                saveTuningObjectForProfile(StrVault.x(18112, byteArrayOf(103,-62,24,-102,-26,-59), byteArrayOf(38,91,63,18,35,81,-1)), sharpnessAdjustedTuning)
                pushTuningToBridgeSync(sharpnessAdjustedTuning, pushNow = true)
                savePersistedInt(StrVault.m(791153483, byteArrayOf(84,-95,-52,-59,94,-107,-66,-119,84,-30,39,108,51,-19,-95,-10,71,-70,41,82,42,-116,-91)), safeAutoSharp)
                prefs.edit()
                    .putInt(StrVault.k(124141168, 482404306, byteArrayOf(58,33,-98,-26,21,63,57,-61,-122,51,16,-102,-98,-116,90,27,34,105,-83,51)), 0)
                    .putBoolean(StrVault.x(55986, byteArrayOf(16,67,91,59,59,115,-99,-18,104), byteArrayOf(21,-122,-19,123,84,41,106,7,115,-41)), true)
                    .apply()
                persistMasterConfigSilent()

                animateModalHide(overlay)
                profileCardsContainer?.let { c -> populateProfileCards(c, loadMergedProfiles()) }
                selectTeleportPreset(StrVault.m(722538153, byteArrayOf(-113,46,-114,-37,-16,14,69,-41,71,-48,-45,-102,44)), silent = false)
                val lbl = when {
                    safeAutoSharp == 0 -> StrVault.k(1145770917, 2031488780, byteArrayOf(-26,80,35,-7,-61,76,-103,112,18,-38,41,-98,112,39,-114,-2,-109,-108,-90,85))
                    safeAutoSharp >= 180 -> StrVault.x(20808, byteArrayOf(53,90,-22,-49,68,-56,20,-86,121,18,-107,-116), byteArrayOf(-113,15,-105,-110,92,-115,-42,49,-115,108,39,-87))
                    safeAutoSharp >= 100 -> StrVault.m(677326202, byteArrayOf(39,36,-76,-8,-41,95,-18,-75,98,-33,-52,93,-73,-14))
                    else -> StrVault.k(115901769, 1211605350, byteArrayOf(-111,77,74,-73,-10,-49,-9,86,-97,67,58,-66,41,48,94,-7,101,-83,-128,-34,52,-88,82,33,-56,-97,49,21,53,-54,-93))
                }
                showToast(("Настройка сохранена: " + ((lbl).toString()) + StrVault.m(311770366, byteArrayOf(68,-8)) + ((safeAutoSharp).toString()) + StrVault.d(12227, byteArrayOf(113,-53))))
            } catch (t: Throwable) {
                animateModalHide(overlay)
                showToast(("Ошибка сохранения настроек: " + ((t.javaClass.simpleName).toString())))
            }
        }
        attachSpringPress(capsule, 0.97f)

        adaptiveResetUiAction = {
            testRunnable?.let { mainHandler.removeCallbacks(it) }
            adaptSliderLivePushRunnable?.let { mainHandler.removeCallbacks(it) }
            collectedSamples = 0
            speedList.clear()
            jitterList.clear()
            dtList.clear()
            sumAbsDx = 0f
            sumAbsDy = 0f
            trailPoints.clear()
            autoSharpnessPct = readPersistedInt(StrVault.x(25802, byteArrayOf(115,52,19,-45,67,107,-11,-62,114,86,-9), byteArrayOf(38,57,-8,-122,115,87,-74,-12,-79,88,-76,17)), 100).coerceIn(0, 200)
            sliderValues[StrVault.x(5680, byteArrayOf(55,26,44,-116,-41,41,-64,84,-67,-1,-94), byteArrayOf(64,-118,123,48,-72,-117,-52,-5,-34,12,22,34))] = autoSharpnessPct
            setSliderValueProgrammatic(StrVault.x(46501, byteArrayOf(24,-77,111,45,44,10,86,-109,47,-76,-64), byteArrayOf(-83,119,-103,119,7,-63,-125,119,-16,21,-102,80)), autoSharpnessPct)
            val alreadyCalib = prefs.getBoolean(StrVault.m(201884591, byteArrayOf(92,36,-95,62,-90,76,-127,115,-41,-46,-68,87,58,-18,119,-55,26,57,97)), false)
            phase = if (alreadyCalib) 2 else 0
            if (alreadyCalib) {
                val prev = scaleAdaptiveBySharpness(solvedTuning, autoSharpnessPct)
                statusTv.text = (StrVault.k(397817507, 160041300, byteArrayOf(-7,58,44,122)) + ((autoSharpnessPct).toString()) + StrVault.d(12088, byteArrayOf(109,51,30,-85,24,-18,89,-24,65,-63,-107,-7,-28,105,-23)) + ((prev.gain).toString()) + StrVault.k(1376841456, 1119406391, byteArrayOf(54,-12,105,-25,20,119,-75,-47,-111,100,127,-97,111,-109)) + ((prev.phaseLead).toString()) + StrVault.d(49667, byteArrayOf(17,-114,-85,-36,93,119,26,-125,25,-96,-62,-91,-83,90,44)) + ((prev.straighten).toString()))
            } else {
                statusTv.text = StrVault.d(5107, byteArrayOf(-36,55,-89,-42,-71,88,-31,11,123,126,-11,-103,-75,102,70,-38,25,-110,-55,109,56,-93,39,-93,-8,-15,-40,89,79,-41,23,9,-85,-22,-70,-39,100,-86,-15,111,50,-119,-54,5,33,-64,4,-56,4,30,32,55,-85,19,-70,10,-55,117,84,64,-32,31,-110,-25,-63,89,31,-128,-101,-46,37,95,-12,38))
            }
            updateCapsuleAppearance()
            trailCanvas.invalidate()
        }
        updateCapsuleAppearance()

        val topSafePad = if (insetTopPx > 0) insetTopPx + dp(12) else dp(16)
        val botSafePad = dp(96) + insetBottomPx
        val adScroll = SpringOverscrollScrollView(activity).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            clipToPadding = false
            setPadding(dp(16), topSafePad, dp(16), botSafePad)
            addView(card, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
        // v297 Fix: Full-bleed scroll behind floating "Готово" capsule (NO hard-clipped 94dp black box at bottom!)
        overlay.addView(adScroll, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        // Soft transparent edge vignette behind the floating button (keeps scrolling card visible underneath!)
        val bottomFadeScrim = View(activity).apply {
            isClickable = false
            isFocusable = false
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.TRANSPARENT, Color.argb(120, 5, 8, 18))
            )
        }
        overlay.addView(bottomFadeScrim, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(88) + insetBottomPx, Gravity.BOTTOM
        ))
        // Fixed floating bottom action stays visible on first open & blends cleanly over the scrolling card.
        overlay.addView(capsule, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM
        ).apply { leftMargin = dp(16); rightMargin = dp(16); bottomMargin = dp(18) + insetBottomPx })
        return overlay
    }


    private fun refreshDiagLogModalUi() {
        val en = SafeDiagLogger.isDetailedEnabled()
        val cnt = SafeDiagLogger.getEntryCount()
        val crashCnt = SafeDiagLogger.getCrashCount()
        diagLogToggleRender?.invoke(en, false)
        diagLogStatusTv?.text = if (en) {
            (StrVault.x(34424, byteArrayOf(124,-5,-91,123,79,-31,-63,62,-42,-29,-86,77,-75,114,13,126,-84,-117,40,-44,-59,-1,-57,-100,101), byteArrayOf(35,30,-50,-31,-49,-108,-28,47,-128,-60,107,117,-13,-28,99,80,110,-13,47,60,-98,19,-69,-28,55,-63)) + ((cnt).toString()) + StrVault.d(18349, byteArrayOf(114,-127,115,-24,59,-49,-90,-128,50,18,109,-111,-59,-54,16,109,111,13)) + ((crashCnt).toString()))
        } else {
            (StrVault.m(1265536529, byteArrayOf(-1,111,-49,-99,104,-89,28,39,98,-74,111,-117,0,52,110,-100,-80,89,-125,-34,-62,-128,-27,-97,64,-39,-76,109,56,-118,81,64,-38,-102,-18,11,46,-55,44)) + ((cnt).toString()) + StrVault.k(1802950579, 823597202, byteArrayOf(95,-85,119,88,97,-23,75,20,-41,42,21,48,-31,-24,12,47,94,65)) + ((crashCnt).toString()))
        }
        diagLogStatusTv?.setTextColor(
            if (crashCnt > 0) Color.parseColor(StrVault.k(158320245, 570848658, byteArrayOf(-85,-77,-96,70,-5,-69,63)))
            else if (en) Color.parseColor(StrVault.k(1866737633, 2040610898, byteArrayOf(-51,-108,0,46,97,-97,-30)))
            else Color.argb(190, 210, 224, 244)
        )
        diagLogTabAllBtn?.let { b ->
            b.text = (StrVault.m(359075334, byteArrayOf(-100,68,107,-14,53,9,-13,76,-104,64,118,21,24)) + ((cnt).toString()) + ")")
            applyGlass(b, if (!diagLogCrashTabOnly) GlassKind.ACTIVE else GlassKind.CARD, 12, 1f)
        }
        diagLogTabCrashBtn?.let { b ->
            b.text = if (crashCnt > 0) (StrVault.d(40261, byteArrayOf(-36,-61,73,39,83,-58,63,74,-27,-35,-33,-52,-114,-18,96,-80,1)) + ((crashCnt).toString()) + ")") else StrVault.k(701440031, 1684522179, byteArrayOf(-6,96,23,114,8,23,87,-87,91,-48,-4,-15,-66,66,-111,60,-86,1,-68))
            applyGlass(b, if (diagLogCrashTabOnly) GlassKind.DANGER else GlassKind.CARD, 12, 1f)
        }
        diagLogPreviewTv?.text = if (diagLogCrashTabOnly) {
            SafeDiagLogger.getCrashLogText().ifBlank { StrVault.d(39264, byteArrayOf(-25,-93,-96,-81,-102,-68,41,101,-100,-89,25,0,-78,55,77,-64,-77,22,93,-45,2,81,-34,91,-117,33,-34,-100,-120,122,112,94,117,81,44,-20,34,-120,-118,-80,59,112,-61,-93,-125,63,6,-20,33,-37,41,-90,-100,32,109,83,127)) }
        } else {
            SafeDiagLogger.getPreviewText(80)
        }
    }

    private fun openDiagLogModal() {
        if (!SafeDiagLogger.isDetailedEnabled()) {
            SafeDiagLogger.setDetailedEnabled(activity, true)
        }
        SafeDiagLogger.logAction(StrVault.k(178532873, 2066720685, byteArrayOf(28,52)), (StrVault.m(864166075, byteArrayOf(79,-85,93,-52,90,-35,77,90,19,66,37,115,-13,34,-21,-35,115,-83,-7,-91,57,5,-55,14,-41,-65,-12,-30,-48,23,-73,-7,12,-10,53,-68)) + ((currentPresetId).toString()) + StrVault.m(343056800, byteArrayOf(-116,-33,70,94,19,-115,74,-15,-63)) + ((isMainTeleportOn).toString()) + ")"))
        if (SafeDiagLogger.needsLegacyStoragePermission(activity) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                activity.requestPermissions(arrayOf(android.Manifest.permission.WRITE_EXTERNAL_STORAGE), 2003)
            } catch (_: Throwable) {}
        }
        val ov = ensureDiagLogModal()
        refreshDiagLogModalUi()
        animateModalShow(ov)
        runBg {
            SafeDiagLogger.captureSafeRelaySnapshot()
            mainHandler.post { if (!destroyed) refreshDiagLogModalUi() }
        }
    }


    // =========================================================================
    // v276 NATIVE-ENCRYPTED PURE-DIGIT CONFIG EXPORT / IMPORT + DYNAMIC CONFIGS
    // =========================================================================
    private fun loadImportedProfiles(): MutableList<ImportedProfileMeta> {
        val out = ArrayList<ImportedProfileMeta>()
        try {
            val raw = prefs.getString(StrVault.k(697881182, 862818543, byteArrayOf(-52,-62,-51,54,100,-79,-102,-39,5,-108,100,-110,-40,-120,58,32,-35,-39,89,63,-108,27)), "") ?: ""
            if (raw.isBlank()) return out
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString(StrVault.k(1225786213, 52065040, byteArrayOf(-111,-75)), "").trim()
                val name = o.optString(StrVault.m(736068240, byteArrayOf(-75,-110,120,-9)), "").trim()
                val baseId = o.optString(StrVault.x(13787, byteArrayOf(-64,79), byteArrayOf(-76,120)), StrVault.x(59357, byteArrayOf(-41,40,8,-57,-68), byteArrayOf(-13,-22,59,63,-116,55))).trim()
                if (id.startsWith(StrVault.x(55190, byteArrayOf(-68,-80), byteArrayOf(-41,-88))) && name.isNotEmpty()) {
                    out.add(ImportedProfileMeta(id, name.take(24), baseId))
                }
            }
        } catch (_: Throwable) {}
        return out
    }

    private fun saveImportedProfiles(list: List<ImportedProfileMeta>) {
        try {
            val arr = JSONArray()
            list.forEach { m ->
                arr.put(JSONObject().apply {
                    put(StrVault.x(7825, byteArrayOf(-17,10)), m.id)
                    put(StrVault.d(1279, byteArrayOf(-43,11,-48,83)), m.name)
                    put(StrVault.m(1438152059, byteArrayOf(20,-25,-100,-118)), m.baseId)
                })
            }
            prefs.edit().putString(StrVault.m(1875273977, byteArrayOf(76,97,-126,22,-46,38,-8,-60,-75,8,62,117,40,50,45,4,-22,-31,-30,7,-93,-45)), arr.toString()).apply()
        } catch (_: Throwable) {}
    }

    private fun findImportedProfileMeta(id: String): ImportedProfileMeta? =
        loadImportedProfiles().firstOrNull { it.id == id }

    private fun deleteImportedProfile(id: String) {
        if (!id.startsWith(StrVault.d(56547, byteArrayOf(-36,-55,47,-8)))) return
        val cur = loadImportedProfiles()
        val removed = cur.firstOrNull { it.id == id }
        val next = cur.filter { it.id != id }
        saveImportedProfiles(next)
        val p = (StrVault.d(51427, byteArrayOf(109,58,-12,-15,-5,-84,13,-74,-10,-78)) + ((id).toString()) + "_")
        prefs.edit().apply {
            prefs.all.keys.filter { it.startsWith(p) }.forEach { remove(it) }
        }.apply()
        uiProfileOrder.remove(id)
        saveUiLayoutAndProfileOrder()
        if (currentPresetId == id) {
            selectTeleportPreset(StrVault.d(11930, byteArrayOf(-102,-62,96,-107,98,116,94,-55,72,36,-39,127,-54)), silent = false)
        }
        profileCardsContainer?.let { c -> populateProfileCards(c, loadMergedProfiles()) }
        showToast(("Конфиг «" + ((removed?.name ?: id).toString()) + StrVault.k(1101019230, 483254659, byteArrayOf(50,-5,113,-96,16,56,-48,-123,114,105,-54,-70,114,61,47))))
    }

    private fun encodeConfigForNativeExport(profileId: String): String {
        val t = readProfileTuning(profileId)
        val rawName = shortProfileLabel(profileId)
            .replace("|", "")
            .replace("\n", " ")
            .replace("\r", " ")
            .trim()
            .ifBlank { StrVault.x(46096, byteArrayOf(-21,-124,65,-86,-121,-45), byteArrayOf(72,-56,-47,-83,-115,93)) }
            .take(22)
        val baseId = if (profileId.startsWith(StrVault.x(5375, byteArrayOf(-35,64), byteArrayOf(63,-96)))) {
            findImportedProfileMeta(profileId)?.baseId ?: StrVault.x(17481, byteArrayOf(76,-1,94,-16,60), byteArrayOf(51,-54,-41,25,-79,-88))
        } else profileId
        val sharpPct = if (profileId == StrVault.d(12542, byteArrayOf(115,66,-36,-58,105,-95,-93,13,-11,19,-83,-89,86))) {
            readPersistedInt(StrVault.d(33796, byteArrayOf(-41,58,62,57,-79,5,46,11,-73,-94,111,27,64,53,8,-98,97,49,75,-112,98,-79,-43)), 100).coerceIn(0, 200)
        } else 100
        val nums = listOf(
            t.gain, t.gainX, t.gainY, t.chunk, t.predict, t.inertia,
            t.phaseLead, t.microBoost, t.settleMs, t.touchFilter,
            t.dz, t.nz, t.snap, t.straighten,
            if (t.anchor) 1 else 0,
            if (t.antiTremorRecoil) 1 else 0
        ).joinToString(",")
        val plain = (StrVault.k(546606929, 1401153435, byteArrayOf(124,-118,116)) + ((rawName).toString()) + "|" + ((baseId).toString()) + "|" + ((nums).toString()) + "|" + ((sharpPct).toString()))
        return try {
            bridge.exportEncryptedConfigCode(plain) ?: ""
        } catch (_: Throwable) {
            ""
        }
    }

    private fun importNativeEncryptedConfig(rawCode: String, nameOverride: String): ImportedProfileMeta? {
        val decrypted = try {
            bridge.importEncryptedConfigCode(rawCode.trim()) ?: ""
        } catch (_: Throwable) {
            ""
        }
        if (!decrypted.startsWith(StrVault.x(22127, byteArrayOf(23,-32,-107)))) return null
        val parts = decrypted.split("|")
        if (parts.size < 5) return null
        val parsedName = parts[1].trim().ifBlank { StrVault.d(31007, byteArrayOf(-77,59,-30,36,-21,69,-58,24,28,34,-105,-7)) }.take(22)
        val finalName = nameOverride.trim().replace("|", "").ifBlank { parsedName }.take(24)
        val baseId = parts[2].trim().ifBlank { StrVault.d(37846, byteArrayOf(-91,79,18,41,-124,-91,31,-49,-3,-110,115)) }
        val nums = parts[3].split(",").mapNotNull { it.trim().toIntOrNull() }
        if (nums.size < 16) return null

        val tuning = ProfileTuning(
            gain = nums[0].coerceIn(50, 250),
            gainX = nums[1].coerceIn(70, 150),
            gainY = nums[2].coerceIn(70, 150),
            chunk = nums[3].coerceIn(0, 60),
            predict = nums[4].coerceIn(0, 5),
            inertia = nums[5].coerceIn(0, 25),
            phaseLead = nums[6].coerceIn(0, 400),
            microBoost = nums[7].coerceIn(0, 60),
            settleMs = nums[8].coerceIn(0, 30),
            touchFilter = nums[9].coerceIn(0, 90),
            dz = nums[10].coerceIn(0, 200),
            nz = nums[11].coerceIn(0, 5),
            snap = nums[12].coerceIn(0, 15),
            straighten = nums[13].coerceIn(0, 55),
            anchor = nums[14] != 0,
            antiTremorRecoil = nums[15] != 0
        )

        val newId = StrVault.d(22060, byteArrayOf(90,8,-106,-112)) + java.lang.Long.toString(System.currentTimeMillis(), 36)
        saveTuningObjectForProfile(newId, tuning)
        val meta = ImportedProfileMeta(newId, finalName, baseId)
        val list = loadImportedProfiles()
        list.add(meta)
        saveImportedProfiles(list)
        if (!uiProfileOrder.contains(newId)) {
            uiProfileOrder.add(newId)
            saveUiLayoutAndProfileOrder()
        }
        profileCardsContainer?.let { c -> populateProfileCards(c, loadMergedProfiles()) }
        selectTeleportPreset(newId, silent = false)
        return meta
    }

    private fun refreshConfigExportModalCode() {
        val code = encodeConfigForNativeExport(configExportSelectedId)
        configExportCodeTv?.text = if (code.isNotBlank()) code else StrVault.m(1892483349, byteArrayOf(-39,68,-6,111,29,58,65,-74,13,-127,106,-109,56,122,-15,60,-104,-12,-87,-118,-72,92,79,-51,-87,17,34,-14,6,71,85,-93,-94,101,121,-27,-121,92,-121,-122,-70,-35,113,-76,25,-34,-31,61,-49,121,-12,-24,-72,53,-21,-111,-114,17,33,-74,66,-112,-20,26,58,127,83,-76,-85,122,14,32,93,-78,67,-5,109,33,116,-61,123,-73,-48,-70,-93,11,-122,11,39,-1,97,-90,-2,8,-57,-125,53,11,93,119,45,-104,77,-88))
        val row = configExportPillsRow ?: return
        row.removeAllViews()
        val allProfs = loadMergedProfiles()
        allProfs.forEach { prof ->
            val selected = (prof.id == configExportSelectedId)
            val pill = TextView(activity).apply {
                text = shortProfileLabel(prof.id)
                setTextColor(Color.WHITE)
                textSize = 11.5f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
                setPadding(dp(12), dp(7), dp(12), dp(7))
                applyGlass(this, if (selected) GlassKind.ACTIVE else GlassKind.BTN_DARK, 999, 1f)
                setOnClickListener {
                    configExportSelectedId = prof.id
                    refreshConfigExportModalCode()
                }
            }
            attachSpringPress(pill, 0.94f)
            row.addView(pill, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(6) })
        }
    }

    private fun openConfigExportModal(targetProfileId: String) {
        configExportSelectedId = if (isValidProfileId(targetProfileId)) targetProfileId else currentPresetId
        val ov = ensureConfigExportModal()
        refreshConfigExportModalCode()
        animateModalShow(ov)
    }

    private fun buildConfigExportModal(): FrameLayout {
        val backdrop = FrameLayout(activity).apply {
            setBackgroundColor(Color.argb(155, 8, 10, 14))
            visibility = View.GONE
            isClickable = true
            isFocusable = true
            setOnClickListener { animateModalHide(this) }
        }
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86)
            setPadding(dp(18), dp(18), dp(18), dp(18))
            applyGlass(this, GlassKind.SURFACE, 28, 1.1f)
            isClickable = true
        }
        box.addView(TextView(activity).apply {
            text = "Экспорт зашифрованного конфига"
            setTextColor(Color.WHITE)
            textSize = 16f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(6) })

        box.addView(TextView(activity).apply {
            text = StrVault.x(1537, byteArrayOf(14,86,-88,62,-19,-103,-13,-78,15,88,-6,104,20,-34,62,-16,105,-32,-21,88,66,-34,91,4,-69,85,-59,51,122,36,63,81,-79,-91,65,-14,121,58,-10,-9,64,-108,63,15,-72,65,113,-26,95,58,-108,-3,52,-15,-49,-5,28,24,111,27,-43,22,-31,117,23,-86,-13,71,-52,48,-94,73,103,-96,-22,103,-11,122,-23,46,-77,-32,-13,-120,-13,85,62,-123,11,-50,-102,121,-37,-90,104,104,110,-91,-121,-87,111,50,7,-11,65), byteArrayOf(-102,-93,-44,82,16,112,2,32,115,61,111,-28,127,125,41,98,87,23,-52,42,-82,31,-73,-26,-87,116,-126,-88,-118,115,-97,-65,68,73,-18,112,115,115,24,-81,-54,43,21,-15,-23,70,-57,-61,4,-125,63,-59,48,-32,116,70,4,37,-78,-106,-54,121,-127,-20,70,65,45,-1,-3,-91,3,58,-38,66,59,109,-10,9,73,72,59,-33,30,104,2,-66,-115,-34,-18,41,-28,-5,100,-79,-126,-45,94,-18,-56,58,126,19,25,66,123))
            setTextColor(Color.argb(195, 224, 236, 255))
            textSize = 11.5f
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

        val hScroll = HorizontalScrollView(activity).apply {
            isHorizontalScrollBarEnabled = false
        }
        val pillsRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        configExportPillsRow = pillsRow
        hScroll.addView(pillsRow)
        box.addView(hScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) })

        val codeBox = ScrollView(activity).apply {
            applyGlass(this, GlassKind.PREVIEW_BOX, 18, 1f)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        val codeTv = TextView(activity).apply {
            setTextColor(theme().accentBright)
            textSize = 11.5f
            typeface = Typeface.create(monoFont(), Typeface.BOLD)
            setTextIsSelectable(true)
            setLineSpacing(dp(3).toFloat(), 1f)
        }
        configExportCodeTv = codeTv
        codeBox.addView(codeTv, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        box.addView(codeBox, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(136)
        ).apply { bottomMargin = dp(12) })

        val btnRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        btnRow.addView(createPrimaryButton("Скопировать код") {
            val txt = configExportCodeTv?.text?.toString().orEmpty()
            if (txt.count { it.isDigit() } >= 30) {
                val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText(StrVault.k(1182485242, 2051550138, byteArrayOf(-122,2,-124,-101,43,-35,57,-27,-20,-54,-113,-90)), txt))
                showToast("Зашифрованный код конфига скопирован")
            } else {
                showToast(StrVault.k(982632594, 457179856, byteArrayOf(61,-27,72,-45,79,23,33,-57,13,84,-107,22,-124,69,12,117,-84,96,-56,-58,22,104,66,29,41,-110,-126,-123,-79,-87,-91,-33,9,2,-23,85,88,-114,-115,47,43,-13,-27,46,-31,56,-12,-75,-86,-87,10,-102,-59,-77,54,-94)))
            }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f).apply { marginEnd = dp(8) })
        btnRow.addView(createSecondaryButton("Новый шифр") {
            refreshConfigExportModalCode()
            showToast("Сгенерирован новый случайный шифр")
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        box.addView(btnRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(8) })

        box.addView(createSecondaryButton(StrVault.x(62102, byteArrayOf(-117,105,107,-111,2,38,119), byteArrayOf(-41,62,-59,-70,61,100,67))) { animateModalHide(backdrop) })
        backdrop.addView(box, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER
        ).apply { leftMargin = dp(18); rightMargin = dp(18) })
        return backdrop
    }

    private fun openConfigImportModal() {
        val ov = ensureConfigImportModal()
        configImportCodeEt?.setText("")
        configImportNameEt?.setText("")
        animateModalShow(ov)
    }

    private fun buildConfigImportModal(): FrameLayout {
        val backdrop = FrameLayout(activity).apply {
            setBackgroundColor(Color.argb(155, 8, 10, 14))
            visibility = View.GONE
            isClickable = true
            isFocusable = true
            setOnClickListener { animateModalHide(this) }
        }
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86)
            setPadding(dp(18), dp(18), dp(18), dp(18))
            applyGlass(this, GlassKind.SURFACE, 28, 1.1f)
            isClickable = true
        }
        box.addView(TextView(activity).apply {
            text = "Импорт конфига"
            setTextColor(Color.WHITE)
            textSize = 16f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(6) })

        box.addView(TextView(activity).apply {
            text = StrVault.d(22067, byteArrayOf(28,-90,-83,37,-61,17,-126,-79,48,-43,62,-117,-127,36,-127,-60,31,9,-67,62,-90,-113,-114,-92,-2,41,60,-34,117,16,111,87,21,73,32,-119,-19,-111,58,97,-25,-123,-43,29,-12,-57,27,77,77,63,113,-97,116,4,-56,67,32,-46,97,-34,-72,-73,12,-88,-91,-8,111,-90,-124,-24,78,116,29,99,-55,-91,108,-53,-74,127,34,-42,-41,-40,35,-23,-15,-58,117,-113,5,-118,97,-91,13,-67,-44,95,103,-19,12,-70,-34,109,108,69,4,16,68,-23,-116,114,38,105,-14,20,11,30,-73,104,-28,11,36,97,-4,-117,-78,-100,36,104,94,-124,119,1,-41,-124,66,127,-100,-30,100,72,56,33,95,-67,-48,-87,127,-15,68,18,-16,54,-99,-58,25,31,97,-27,-109,-11,97,-66,82,-15,-110,40,86,40,-123,47,83,-5,13,-92,-119,37,-1,-74,82,102,-51,64,115,119,-21,-123,-75,121,60,9,91,36,-59,57,67,-64,-106,-33,-63,-77,-116,-4,-54,-10,-14,112,-17,-81,-104,-4,66,-46,-5))
            setTextColor(Color.argb(195, 224, 236, 255))
            textSize = 11.5f
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

        val codeEt = EditText(activity).apply {
            hint = StrVault.x(19046, byteArrayOf(-81,-78,-49,-56,-79,3,-75,-36,37,-83,79,-39,-91,33,94,28,38,41,-74,-4,63,11,-77,32,-46,-122,-101,58,-84,-30,99,-120,78,98,-45,107,-102,-18,-32), byteArrayOf(30,124,51,-92,-37,114,12,-90,-46,-71,-49,90,9,-126,-40,-94,98,-64,3,-22,8,-104,126,-80,-63,16,76,-31,27,80,91,-74,78,-15,-76,103,110,79,22))
            setHintTextColor(Color.argb(135, 210, 224, 244))
            setTextColor(Color.WHITE)
            textSize = 12f
            typeface = Typeface.create(monoFont(), Typeface.BOLD)
            minLines = 3
            maxLines = 5
            gravity = Gravity.TOP or Gravity.START
            setPadding(dp(12), dp(10), dp(12), dp(10))
            applyGlass(this, GlassKind.PREVIEW_BOX, 16, 1f)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
        configImportCodeEt = codeEt
        box.addView(codeEt, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(8) })

        val nameEt = EditText(activity).apply {
            hint = StrVault.k(1139622492, 155677556, byteArrayOf(54,-38,-33,-54,47,-16,103,-53,-124,-69,112,101,3,127,-98,-81,93,-125,81,74,-74,120,22,118,-108,-63,-103,2,-84,99,-21,-96,-90,-122,126,-102,-18,-124,8,45,124,-104,12,30,-60,57,105,-5,72,67,-50,-109,0,-25))
            setHintTextColor(Color.argb(135, 210, 224, 244))
            setTextColor(Color.WHITE)
            textSize = 13f
            maxLines = 1
            filters = arrayOf(InputFilter.LengthFilter(24))
            setPadding(dp(12), dp(10), dp(12), dp(10))
            applyGlass(this, GlassKind.BTN_DARK, 14, 1f)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
        configImportNameEt = nameEt
        box.addView(nameEt, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(10) })

        val pasteRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        pasteRow.addView(createSecondaryButton("Вставить из буфера") {
            try {
                val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(activity)?.toString().orEmpty()
                if (clip.isNotBlank()) {
                    codeEt.setText(clip.trim())
                    showToast(StrVault.d(27524, byteArrayOf(72,5,69,82,18,41,79,25,67,-44,4,-28,13,-123,-8,99,9,-38,-35,-107,13,89,-83,12,-123,74,70,-122,-59,55,-128,121,52,-55,126,55,50,-103,24,-45,-10)))
                } else {
                    showToast(StrVault.d(59618, byteArrayOf(-89,-54,18,-75,-74,60,-7,-30,-7,105,2,29,-87,92,76,39,-47,126,-121,-25,-126,-4,-53,9,10,-111,-15,-38,54,-52,-38,-10)))
                }
            } catch (_: Throwable) {}
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        box.addView(pasteRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(10) })

        box.addView(createPrimaryButton("Расшифровать и добавить") {
            val raw = codeEt.text?.toString().orEmpty().trim()
            if (raw.count { it.isDigit() } < 30) {
                showToast(StrVault.m(1091611951, byteArrayOf(125,-28,-14,40,9,-126,5,-120,-48,-108,29,42,-8,-31,112,82,10,63,-11,12,-75,86,36,124,-7,39,-29,68,-8,0,65,32,-53,20,-70,86,4,-105,-111,48,123,-61,108,120,-87,-16,37,-118,-84,127,-16,124,-87,-54,112,68,-43,120,80,73,-48,-96,23,54,-1,87,114,-6)))
                return@createPrimaryButton
            }
            val added = importNativeEncryptedConfig(raw, nameEt.text?.toString().orEmpty())
            if (added != null) {
                animateModalHide(backdrop)
                showToast(("Конфиг «" + ((added.name).toString()) + StrVault.m(1652107643, byteArrayOf(-99,-30,108,49,28,123,34,-100,81,95,35,-125,-99,-127,-85,-5,-66,79,16,5,-2,-16,30,-43,-123,-116,91,119,-77,45,-51,52,-95,-74,-121,-11,-125,-32,85,26,79,10,43,-31,-31,-24))))
            } else {
                showToast("Неверный или повреждённый шифр конфига")
            }
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(8) })

        box.addView(createSecondaryButton(StrVault.d(34228, byteArrayOf(-126,42,-19,-25,-57,2,78,-20,-39,-67,73,-72))) { animateModalHide(backdrop) })
        backdrop.addView(box, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER
        ).apply { leftMargin = dp(18); rightMargin = dp(18) })
        return backdrop
    }

    // =========================================================================
    // v277 HOLD-ON-CONFIG IMPORT PROMPT MODAL
    // =========================================================================
    private fun openConfigHoldPromptModal(profileId: String) {
        configHoldTargetId = profileId
        val ov = ensureConfigHoldPromptModal()
        val isImp = profileId.startsWith(StrVault.d(53876, byteArrayOf(-121,40,-114,-23)))
        configHoldDeleteBtn?.visibility = if (isImp) View.VISIBLE else View.GONE
        animateModalShow(ov)
    }

    private fun buildConfigHoldPromptModal(): FrameLayout {
        val backdrop = FrameLayout(activity).apply {
            setBackgroundColor(Color.argb(155, 8, 10, 14))
            visibility = View.GONE
            isClickable = true
            isFocusable = true
            setOnClickListener { animateModalHide(this) }
        }
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86)
            setPadding(dp(18), dp(18), dp(18), dp(18))
            applyGlass(this, GlassKind.SURFACE, 28, 1.1f)
            isClickable = true
        }
        box.addView(TextView(activity).apply {
            text = "Импорт конфига?"
            setTextColor(Color.WHITE)
            textSize = 16.5f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(6) })

        box.addView(TextView(activity).apply {
            text = StrVault.m(414514686, byteArrayOf(15,107,-102,45,78,-72,98,-113,72,10,-35,-122,-29,11,-95,-17,66,-107,-23,51,93,-114,-87,44,122,-10,77,113,-70,-121,84,-90,-41,-64,-84,71,-70,37,-16,52,102,-104,84,2,-50,11,77,16,-110,-84,-53,-120,-65,88,114,-76,91,104,-52,96,31,108,-89,-3,86,20,120,-95,-128,-59,58,-27,-73,43,-122,107,35,63,-104,32,39,71,105,101,-27,-71,70,70,58,72,-17,68,-3,-111,100,41,-114,-25,-20,-32,22,-36,-68,47,111,-93,-125,69,-70,108,32,15,-123,-112,13,78,-4,49,14,-13,70,66,-35,-59,16,106,94,-7,34,-96,71,28,115,-49))
            setTextColor(Color.argb(195, 224, 236, 255))
            textSize = 12f
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(14) })

        box.addView(createPrimaryButton("Импортировать конфиг") {
            animateModalHide(backdrop)
            openConfigImportModal()
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

        val delBtn = createDangerButton("Удалить этот конфиг") {
            val target = configHoldTargetId
            animateModalHide(backdrop)
            if (target.startsWith(StrVault.d(54374, byteArrayOf(-82,68,117,69)))) deleteImportedProfile(target)
        }.apply { visibility = View.GONE }
        configHoldDeleteBtn = delBtn
        box.addView(delBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

        box.addView(createSecondaryButton(StrVault.d(8053, byteArrayOf(-86,-27,48,11,-58,-108,-27,45,-47,90,-38,18))) { animateModalHide(backdrop) })
        backdrop.addView(box, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER
        ).apply { leftMargin = dp(24); rightMargin = dp(24) })
        return backdrop
    }

    // =========================================================================
    // v277 PURE HOLD-TO-DRAG UI LAYOUT EDITOR (ZERO ARROW BARS!
    // HOLD & DRAG UP/DOWN + HOLD NEAR LEFT/RIGHT EDGE AT CARD CENTER 0.5s TO MOVE TAB
    // + DUAL-STORE SYNCHRONOUS PERSISTENCE + IDLE AUTO-SAVE PROMPT)
    // =========================================================================
    private fun serializeUiLayoutTabsJson(): String {
        val arr = JSONArray()
        for (t in 0 until 4) {
            val sub = JSONArray()
            uiLayoutTabs[t].forEach { sub.put(it) }
            arr.put(sub)
        }
        return arr.toString()
    }

    private fun loadSavedUiLayoutAndProfileOrder() {
        val knownAll = defaultTabCardIds.flatMap { it }.toSet()
        val parsed = Array(4) { mutableListOf<String>() }
        val seen = HashSet<String>()
        try {
            var raw = prefs.getString(StrVault.x(30734, byteArrayOf(123,115,126,-14,-55,124,42,-33,126), byteArrayOf(-107,-23,-1,112,-25,-41,106,27,54,-85)), "") ?: ""
            if (raw.isBlank()) {
                raw = try { bridge.loadUiStateNative(StrVault.k(18274693, 768724406, byteArrayOf(-106,58,-47,68,-76,-124,-66,29,38,110,-107,5,-41,95,5,81,118,50,-4)), "") } catch (_: Throwable) { "" }
            }
            if (raw.isNotBlank()) {
                val arr = JSONArray(raw)
                for (t in 0 until minOf(4, arr.length())) {
                    val sub = arr.optJSONArray(t) ?: continue
                    for (j in 0 until sub.length()) {
                        val cid = sub.optString(j, "")
                        if (cid in knownAll && seen.add(cid)) {
                            parsed[t].add(cid)
                        }
                    }
                }
            }
        } catch (_: Throwable) {}
        for (t in 0 until 4) {
            for (cid in defaultTabCardIds[t]) {
                if (seen.add(cid)) parsed[t].add(cid)
            }
        }
        uiLayoutTabs = parsed

        val ord = mutableListOf<String>()
        try {
            var rawOrd = prefs.getString(StrVault.d(49576, byteArrayOf(-25,12,-106,-70,31,22,110,-77,-12,-28,23,110,88,47,24,60,-7,-79,123,28,-87)), "") ?: ""
            if (rawOrd.isBlank()) {
                rawOrd = try { bridge.loadUiStateNative(StrVault.k(573371979, 1009249431, byteArrayOf(12,-58,63,-109,-73,5,-20,56,123,-90,20,-94,-120,32,118,-103,-85,89,113,-124,-127)), "") } catch (_: Throwable) { "" }
            }
            if (rawOrd.isNotBlank()) {
                rawOrd.split(",").map { it.trim() }.filter { it.isNotEmpty() }.forEach { id ->
                    if (!ord.contains(id)) ord.add(id)
                }
            }
        } catch (_: Throwable) {}
        uiProfileOrder = ord
    }

    private fun saveUiLayoutAndProfileOrder(syncCommit: Boolean = false) {
        try {
            val layoutJson = serializeUiLayoutTabsJson()
            val ordStr = uiProfileOrder.joinToString(",")
            val ed = prefs.edit()
                .putString(StrVault.d(42828, byteArrayOf(101,-118,-113,87,94,-73,-70,-33,-98,35,-117,121,47,109,65,-85,-33,-41,-115)), layoutJson)
                .putString(StrVault.x(50324, byteArrayOf(104,-12,-44,-81,-57,-66,69,-98,21,116), byteArrayOf(-54,35,71,93,4,58,-32,-40,59,-9,61)), ordStr)
            ed.apply()
            if (syncCommit) {
                try {
                    bridge.saveUiStateNative(StrVault.k(692082108, 1790108375, byteArrayOf(96,54,8,83,66,-82,-55,-77,4,-95,-87,62,-10,26,123,-69,-6,88,-56)), layoutJson)
                    bridge.saveUiStateNative(StrVault.x(28618, byteArrayOf(-110,-65,68,-125,-51,-71,-105,103,-68,-116), byteArrayOf(-10,45,-74,-11,80,-32,-45,67,-1,-67,58)), ordStr)
                } catch (_: Throwable) {}
            } else {
                runBg {
                    try {
                        bridge.saveUiStateNative(StrVault.m(1944623170, byteArrayOf(126,-6,-70,-98,-11,-71,123,113,91,-4,-68,79,78,-29,54,-127,95,3,-103)), layoutJson)
                        bridge.saveUiStateNative(StrVault.d(58750, byteArrayOf(96,124,92,55,-114,20,-43,8,81,-113,-71,-48,-123,-18,69,24,-54,3,76,-8,85)), ordStr)
                    } catch (_: Throwable) {}
                }
            }
        } catch (_: Throwable) {}
    }

    private fun applyProfileOrder(profiles: List<AimProfile>): List<AimProfile> {
        if (uiProfileOrder.isEmpty()) return profiles
        val byId = profiles.associateBy { it.id }
        val out = ArrayList<AimProfile>(profiles.size)
        val used = HashSet<String>()
        uiProfileOrder.forEach { id ->
            val p = byId[id]
            if (p != null && used.add(id)) out.add(p)
        }
        profiles.forEach { p ->
            if (used.add(p.id)) out.add(p)
        }
        return out
    }

    private fun showEdgeTransferHint(dir: Int, text: String, blocked: Boolean = false) {
        val tv = uiEditEdgeHintView ?: return
        val lp = tv.layoutParams as? FrameLayout.LayoutParams
        if (lp != null) {
            lp.gravity = Gravity.CENTER_VERTICAL or (if (dir > 0) Gravity.END else Gravity.START)
            tv.layoutParams = lp
        }
        tv.text = text
        applyGlass(tv, if (blocked) GlassKind.DANGER else GlassKind.ACTIVE, 999, 1.2f)
        if (tv.visibility != View.VISIBLE) {
            tv.alpha = 0f
            tv.scaleX = 0.88f
            tv.scaleY = 0.88f
            tv.visibility = View.VISIBLE
            runImmuneTween(
                key = tv,
                durationMs = 170L,
                interpolator = IosSpringPhysics.iosEaseOutFast(),
                onUpdate = { p ->
                    tv.alpha = p
                    tv.scaleX = 0.88f + 0.12f * p
                    tv.scaleY = 0.88f + 0.12f * p
                }
            )
        }
    }

    private fun hideEdgeTransferHint() {
        val tv = uiEditEdgeHintView ?: return
        if (tv.visibility == View.VISIBLE) {
            cancelImmuneTween(tv)
            val startA = tv.alpha
            runImmuneTween(
                key = tv,
                durationMs = 140L,
                interpolator = IosSpringPhysics.iosSheetCurve(),
                onUpdate = { p ->
                    tv.alpha = startA * (1f - p)
                    tv.scaleX = 1f - 0.10f * p
                    tv.scaleY = 1f - 0.10f * p
                },
                onEnd = {
                    tv.visibility = View.GONE
                    tv.alpha = 1f
                    tv.scaleX = 1f
                    tv.scaleY = 1f
                }
            )
        }
    }

    private fun isPointInsideViewOnScreen(v: View?, rawX: Float, rawY: Float): Boolean {
        if (v == null || v.visibility != View.VISIBLE || v.width <= 0 || v.height <= 0) return false
        v.getLocationOnScreen(tmpScreenLoc)
        return rawX >= tmpScreenLoc[0] && rawX <= tmpScreenLoc[0] + v.width && rawY >= tmpScreenLoc[1] && rawY <= tmpScreenLoc[1] + v.height
    }

    private fun isTouchInsideInteractiveControl(root: View, rawX: Float, rawY: Float): Boolean {
        if (root.visibility != View.VISIBLE) return false
        if ((root is SeekBar || root is EditText || root is ScrollView) && isPointInsideViewOnScreen(root, rawX, rawY)) {
            return true
        }
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                val child = root.getChildAt(i) ?: continue
                if (isTouchInsideInteractiveControl(child, rawX, rawY)) return true
            }
        }
        return false
    }

    private fun animateSiblingGlide(view: View, fromOffsetY: Float) {
        view.translationY = fromOffsetY
        SpringAnimation(view, DynamicAnimation.TRANSLATION_Y, 0f).apply {
            spring.stiffness = IosSpringPhysics.stiffnessForResponse(0.24f)
            spring.dampingRatio = 0.84f
            start()
        }
    }

    private val floatingEdgeTransferRunnable = Runnable {
        val s = activeCardDragSession ?: return@Runnable
        if (!uiEditMode || destroyed || s.pendingEdgeDir == 0) return@Runnable
        val dir = s.pendingEdgeDir
        s.pendingEdgeDir = 0
        hideEdgeTransferHint()
        transferFloatingCardToAdjacentTab(s, dir)
    }

    private val floatingEdgeRearmRunnable = Runnable {
        val s = activeCardDragSession ?: return@Runnable
        if (!uiEditMode || destroyed) return@Runnable
        checkFloatingCardEdgeDwell(s)
    }

    private fun cancelFloatingEdgeDwell(s: FloatingCardDragSession?) {
        mainHandler.removeCallbacks(floatingEdgeTransferRunnable)
        mainHandler.removeCallbacks(floatingEdgeRearmRunnable)
        if (s != null && s.pendingEdgeDir != 0) {
            s.pendingEdgeDir = 0
            hideEdgeTransferHint()
        } else {
            hideEdgeTransferHint()
        }
    }

    private fun startFloatingCardDrag(cardId: String, cardView: FrameLayout, grabRawX: Float, grabRawY: Float) {
        if (destroyed || isAuthScreenShown) return
        if (activeCardDragSession != null) {
            finishActiveFloatingCardDrag(commitSave = true)
        }
        val overlay = dragOverlayLayer ?: return
        if (!uiEditMode) {
            enterUiEditMode(fromHeldCardId = cardId)
        }
        val loc = findCardTabIndex(cardId) ?: return
        val page = tabPages.getOrNull(loc.first) ?: return
        val childIdx = page.indexOfChild(cardView)
        if (childIdx < 0) return

        val cardW = cardView.width.coerceAtLeast(dp(120))
        val cardH = cardView.height.coerceAtLeast(dp(52))
        cardView.getLocationOnScreen(locFloatingCard)
        overlay.getLocationOnScreen(locFloatingOther)
        val origLeft = (locFloatingCard[0] - locFloatingOther[0]).toFloat()
        val origTop = (locFloatingCard[1] - locFloatingOther[1]).toFloat()

        // Create subtle glass slot placeholder in tabPages so neighbors hold space & smoothly swap!
        val placeholder = View(activity).apply {
            applyGlass(this, GlassKind.CARD, 28, 1f)
            alpha = 0.28f
        }

        // Replace cardView with placeholder inside page, then float cardView on top-level dragOverlayLayer!
        page.removeView(cardView)
        page.addView(placeholder, childIdx.coerceIn(0, page.childCount), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, cardH
        ).apply { bottomMargin = dp(6) })

        (cardView.parent as? ViewGroup)?.removeView(cardView)
        overlay.addView(cardView, FrameLayout.LayoutParams(
            cardW, cardH, Gravity.TOP or Gravity.START
        ).apply {
            leftMargin = origLeft.roundToInt()
            topMargin = origTop.roundToInt()
        })

        cardView.translationX = 0f
        cardView.translationY = 0f
        cardView.rotation = 0f
        cardView.alpha = 0.94f
        cardView.elevation = dpf(24f)
        cardView.translationZ = dpf(24f)
        setCardHardwareLayerSafe(cardView, true)

        val k = IosSpringPhysics.stiffnessForResponse(0.22f)
        SpringAnimation(cardView, DynamicAnimation.SCALE_X, 1.035f).apply {
            spring.stiffness = k; spring.dampingRatio = 0.72f; start()
        }
        SpringAnimation(cardView, DynamicAnimation.SCALE_Y, 1.035f).apply {
            spring.stiffness = k; spring.dampingRatio = 0.72f; start()
        }

        val session = FloatingCardDragSession(
            cardId = cardId,
            cardView = cardView,
            placeholder = placeholder,
            origLeft = origLeft,
            origTop = origTop,
            grabRawX = grabRawX,
            grabRawY = grabRawY,
            lastRawX = grabRawX,
            lastRawY = grabRawY
        )
        activeDraggedCardId = cardId
        activeCardDragSession = session
        cancelUiEditIdlePrompt()
        mainScrollView?.requestDisallowInterceptTouchEvent(true)

        // Smooth edge auto-scroll DOWN & UP while floating card stays rock-solid under finger!
        startDragAutoScroll { dtSec ->
            val cur = activeCardDragSession ?: return@startDragAutoScroll
            if (cur.pendingEdgeDir != 0) return@startDragAutoScroll
            val sv = mainScrollView ?: return@startDragAutoScroll
            val dy = computeDragAutoScrollDeltaPx(cur.lastRawY, dtSec)
            if (dy == 0) return@startDragAutoScroll
            val oldY = sv.scrollY
            val content = sv.getChildAt(0) ?: return@startDragAutoScroll
            val maxY = (content.height - sv.height).coerceAtLeast(0)
            val newY = (oldY + dy).coerceIn(0, maxY)
            if (newY != oldY) {
                sv.scrollTo(sv.scrollX, newY)
                checkFloatingCardVerticalSwap(cur)
            }
        }
    }

    private fun onActiveFloatingCardMove(ev: MotionEvent) {
        val s = activeCardDragSession ?: return
        s.lastRawX = ev.rawX
        s.lastRawY = ev.rawY
        // 1:1 glued directly under the user's finger across ALL tabs & auto-scroll!
        s.cardView.translationX = ev.rawX - s.grabRawX
        s.cardView.translationY = ev.rawY - s.grabRawY
        if (uiStyleMode == UiStyleMode.IOS) s.cardView.invalidate()

        checkFloatingCardEdgeDwell(s)
        if (s.pendingEdgeDir == 0) {
            checkFloatingCardVerticalSwap(s)
        }
    }

    private fun checkFloatingCardEdgeDwell(s: FloatingCardDragSession): Boolean {
        val loc = findCardTabIndex(s.cardId) ?: return false
        val curTabIdx = loc.first
        val screenW = rootLayout.width.toFloat().coerceAtLeast(1f)
        val liveCenterX = s.origLeft + s.cardView.width * 0.5f + s.cardView.translationX
        val hitRight = (liveCenterX >= screenW * 0.76f) || (s.cardView.translationX >= screenW * 0.26f && s.lastRawX >= screenW * 0.88f)
        val hitLeft = (liveCenterX <= screenW * 0.24f) || (s.cardView.translationX <= -screenW * 0.26f && s.lastRawX <= screenW * 0.12f)
        val edgeDir = when {
            hitRight -> +1
            hitLeft -> -1
            else -> 0
        }
        if (edgeDir == 0) {
            if (s.pendingEdgeDir != 0 || uiEditEdgeHintView?.visibility == View.VISIBLE) {
                cancelFloatingEdgeDwell(s)
            }
            return false
        }
        // Brief 650ms breather right after switching tabs so multi-tab carry never accidentally skips a tab
        val now = SystemClock.uptimeMillis()
        if (s.lastTabSwitchMs > 0L && (now - s.lastTabSwitchMs) < 650L) {
            return true
        }
        val targetTab = curTabIdx + edgeDir
        if (targetTab in 0..3) {
            if (s.pendingEdgeDir != edgeDir) {
                s.pendingEdgeDir = edgeDir
                mainHandler.removeCallbacks(floatingEdgeTransferRunnable)
                val tabNames = arrayOf(StrVault.d(62262, byteArrayOf(4,115,28,-115,127,120,93,55,51,-8,116,40,-115,17)), StrVault.d(56678, byteArrayOf(-92,-39,-36,-71,-53,-75,-18,-66,126,-46,10,95,-40,19,-92,66,-12)), StrVault.m(968433339, byteArrayOf(-81,126,11,14,-100,-101,-77,-67,49,102,-15,-53)), StrVault.d(42186, byteArrayOf(-37,25,-39,122,24,-90,-116,-118,44,-86,-94,-72,10,88,-72,-18)))
                val arrowLbl = if (edgeDir > 0) (StrVault.d(49254, byteArrayOf(-23,43,47,-26)) + ((tabNames[targetTab]).toString()) + StrVault.m(264897627, byteArrayOf(-8,-2,-60,-95,91,42,86,-24))) else (StrVault.k(791502645, 201542795, byteArrayOf(-84,20,64,55)) + ((tabNames[targetTab]).toString()) + StrVault.k(1546805446, 1004836748, byteArrayOf(41,102,23,64,5,100,37,97)))
                showEdgeTransferHint(edgeDir, arrowLbl, blocked = false)
                mainHandler.postDelayed(floatingEdgeTransferRunnable, 500L)
            }
        } else {
            if (s.pendingEdgeDir != 0) {
                mainHandler.removeCallbacks(floatingEdgeTransferRunnable)
                s.pendingEdgeDir = 0
            }
            if (targetTab >= 4) {
                showEdgeTransferHint(+1, "Профиль защищён", blocked = true)
            } else {
                hideEdgeTransferHint()
            }
        }
        return true
    }

    private fun computeTargetInsertIndexForTab(targetTab: Int, targetPage: LinearLayout, excludeCardId: String, dragCenterY: Float): Int {
        val ids = uiLayoutTabs[targetTab].filter { it != excludeCardId }
        if (ids.isEmpty()) return 0

        // Find top Y of targetPage in screen coordinates (fallback to tabViewport if page was View.GONE)
        val baseTopY = if (targetPage.visibility == View.VISIBLE && targetPage.height > 0) {
            targetPage.getLocationOnScreen(locFloatingOther)
            locFloatingOther[1].toFloat()
        } else {
            val vp = tabViewport
            if (vp != null && vp.isAttachedToWindow) {
                vp.getLocationOnScreen(locFloatingOther)
                locFloatingOther[1].toFloat()
            } else {
                0f
            }
        }

        val measureW = (tabViewport?.width?.takeIf { it > 0 }
            ?: targetPage.width.takeIf { it > 0 }
            ?: (rootLayout.width - dp(28)).coerceAtLeast(dp(200)))
        val gapPx = dp(6).toFloat()

        var cursorY = baseTopY
        for (i in ids.indices) {
            val w = movableCardWrappers[ids[i]]
            val itemH = when {
                w != null && w.height > 0 -> w.height.toFloat()
                w != null -> {
                    w.measure(
                        View.MeasureSpec.makeMeasureSpec(measureW, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
                    )
                    w.measuredHeight.coerceAtLeast(dp(64)).toFloat()
                }
                else -> dp(96).toFloat()
            }
            val midY = cursorY + itemH * 0.5f
            if (dragCenterY < midY) {
                return i
            }
            cursorY += itemH + gapPx
        }
        return ids.size
    }

    private fun checkFloatingCardVerticalSwap(s: FloatingCardDragSession) {
        val loc = findCardTabIndex(s.cardId) ?: return
        val curTabIdx = loc.first
        val pos = loc.second
        val page = tabPages.getOrNull(curTabIdx) ?: return
        val list = uiLayoutTabs[curTabIdx]
        if (page.isLayoutRequested) return
        val phIdx = page.indexOfChild(s.placeholder)
        if (phIdx < 0) return

        s.cardView.getLocationOnScreen(locFloatingCard)
        val myCenterY = locFloatingCard[1] + s.cardView.height * 0.5f
        val myShift = (s.placeholder.height + dp(6)).toFloat()

        // Compute exact target index across all siblings on this page (handles both 1-step & multi-slot moves!)
        var targetPos = 0
        for (i in list.indices) {
            val cid = list[i]
            if (cid == s.cardId) continue
            val sib = movableCardWrappers[cid] ?: continue
            if (sib.parent !== page) continue
            sib.getLocationOnScreen(locFloatingOther)
            val sibCenterY = locFloatingOther[1] + sib.height * 0.5f
            if (myCenterY > sibCenterY) {
                targetPos++
            }
        }
        targetPos = targetPos.coerceIn(0, (list.size - 1).coerceAtLeast(0))
        if (targetPos == pos) return

        // Move placeholder directly to targetPos and smoothly glide displaced siblings!
        val movingUp = targetPos < pos
        val displaced = ArrayList<View>()
        val range = if (movingUp) (targetPos until pos) else ((pos + 1)..targetPos)
        for (idx in range) {
            movableCardWrappers[list[idx]]?.let { if (it.parent === page) displaced.add(it) }
        }

        list.removeAt(pos)
        list.add(targetPos, s.cardId)

        page.removeView(s.placeholder)
        page.addView(s.placeholder, targetPos.coerceIn(0, page.childCount))
        val glideFrom = if (movingUp) -myShift else myShift
        displaced.forEach { animateSiblingGlide(it, glideFrom) }
    }

    private fun transferFloatingCardToAdjacentTab(s: FloatingCardDragSession, deltaTab: Int): Boolean {
        val loc = findCardTabIndex(s.cardId) ?: return false
        val (curTabIdx, pos) = loc
        val targetTab = curTabIdx + deltaTab
        if (targetTab !in 0..3) {
            if (targetTab >= 4) {
                showToast(StrVault.x(59310, byteArrayOf(29,-116,91,-121,77,-49,-80,40,-43,-25,-22,-70,-87,-99,17,6,-111,-74,-67,-81,-85,62,79,84,-119,42,23,-63,115,-92,36,-111,-92,1,-29,55,-120,-17,-99,-122,99,34,14,85,82,-67,71,55,2,-42,113,-16,45,11,104,41,-42,77,52,42,44,-20,82,-112,25,56,-90,69,16,90,-106,-104,48), byteArrayOf(-41,-78,-54,97,-77,7,-91,82,112,-32,56,103,73,65,77,8,30,-41,127,-39,77,108,-7,99,56,101,-61,-66,108,46,-128,-92,-27,103,-75,24,-29,98,22,-81,-74,49,-11,-64,-98,96,-3,86,-96,-53,-80,63,68,62,-43,-18,24,6,24,-111,-53,75,-95,16,-89,22,32,64,-75,36,62,-97,-65)))
            }
            return false
        }

        val oldPage = tabPages.getOrNull(curTabIdx) ?: return false
        val newPage = tabPages.getOrNull(targetTab) ?: return false

        // v282 Bugfix: Calculate exact insertion slot matching where the user holds the card vertically!
        // (Previously hardcoded to index 0, which made every transferred card jump to the 1st slot!)
        s.cardView.getLocationOnScreen(locFloatingCard)
        val dragCenterY = locFloatingCard[1] + s.cardView.height * 0.5f
        val wasNewEmpty = uiLayoutTabs[targetTab].isEmpty()
        val targetIdx = if (wasNewEmpty) {
            0
        } else {
            computeTargetInsertIndexForTab(targetTab, newPage, s.cardId, dragCenterY)
        }

        uiLayoutTabs[curTabIdx].removeAt(pos)
        val safeListIdx = targetIdx.coerceIn(0, uiLayoutTabs[targetTab].size)
        uiLayoutTabs[targetTab].add(safeListIdx, s.cardId)

        // Move placeholder cleanly from oldPage -> newPage at exact targetIdx while s.cardView stays under finger!
        (s.placeholder.parent as? ViewGroup)?.removeView(s.placeholder)
        if (uiLayoutTabs[curTabIdx].isEmpty()) {
            oldPage.removeAllViews()
            oldPage.addView(createEmptyTabHintView(), LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) })
        }
        if (wasNewEmpty) {
            newPage.removeAllViews()
        }
        val safeViewIdx = safeListIdx.coerceIn(0, newPage.childCount)
        newPage.addView(s.placeholder, safeViewIdx, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, s.cardView.height.coerceAtLeast(dp(52))
        ).apply { bottomMargin = dp(6) })

        s.lastTabSwitchMs = SystemClock.uptimeMillis()
        saveUiLayoutAndProfileOrder()
        persistMasterConfigSilent()
        snapToTab(targetTab, animate = true)

        // Fine-tune placeholder slot once newPage completes its first visible layout pass
        newPage.post {
            val cur = activeCardDragSession
            if (cur === s && !destroyed) {
                checkFloatingCardVerticalSwap(cur)
            }
        }

        // Subtle tactile confirmation pulse on the held card (stays right under the finger!)
        val k = IosSpringPhysics.stiffnessForResponse(0.22f)
        s.cardView.scaleX = 1.07f
        s.cardView.scaleY = 1.07f
        SpringAnimation(s.cardView, DynamicAnimation.SCALE_X, 1.035f).apply {
            spring.stiffness = k; spring.dampingRatio = 0.70f; start()
        }
        SpringAnimation(s.cardView, DynamicAnimation.SCALE_Y, 1.035f).apply {
            spring.stiffness = k; spring.dampingRatio = 0.70f; start()
        }

        val tabNames = arrayOf(StrVault.d(40944, byteArrayOf(-86,-87,67,-55,-54,124,38,-9,-111,-128,-67,-31,20,19)), StrVault.x(23261, byteArrayOf(78,117,-116,-128,111,-92,-34,-91), byteArrayOf(-110,-117,-25,93,-6,-31,-17,34,96)), StrVault.x(39489, byteArrayOf(96,4,-118,12,-82,-23), byteArrayOf(99,11,-108,118,123,-105)), StrVault.x(10597, byteArrayOf(-85,33,101,-62,-1,-88,-60,-102), byteArrayOf(-32,82,-26,77,109,127,29,35)))
        showToast((StrVault.m(593264152, byteArrayOf(-38,-106,99,-16)) + ((tabNames[targetTab]).toString()) + StrVault.x(57656, byteArrayOf(-27,109,-111,-55,22,-80,114,-109,-116,-60,123,-32,-44,-34,-81,-63,-27,-101,41,124,-96,106,-46,-85), byteArrayOf(-1,-73,-70,-76,121,-2,13,58,-31,-76,65,-74,121,83,120,66,8,27,33,45,116,-90,-100,5,-49))))

        // If user keeps holding at the edge, re-check after 680ms so they can carry across multiple tabs smoothly!
        mainHandler.removeCallbacks(floatingEdgeRearmRunnable)
        mainHandler.postDelayed(floatingEdgeRearmRunnable, 680L)
        return true
    }

    private fun finishActiveFloatingCardDrag(commitSave: Boolean) {
        val s = activeCardDragSession ?: return
        if (commitSave && !destroyed) {
            checkFloatingCardVerticalSwap(s)
        }
        activeCardDragSession = null
        if (activeDraggedCardId == s.cardId) activeDraggedCardId = null
        cancelFloatingEdgeDwell(s)
        stopDragAutoScroll()
        mainScrollView?.requestDisallowInterceptTouchEvent(false)

        s.cardView.getLocationOnScreen(locFloatingCard)
        s.placeholder.getLocationOnScreen(locFloatingOther)
        val curScreenX = locFloatingCard[0].toFloat()
        val curScreenY = locFloatingCard[1].toFloat()
        val destScreenX = locFloatingOther[0].toFloat()
        val destScreenY = locFloatingOther[1].toFloat()
        val hadPlaceholderPos = s.placeholder.isAttachedToWindow && s.placeholder.width > 0

        (s.cardView.parent as? ViewGroup)?.removeView(s.cardView)

        val loc = findCardTabIndex(s.cardId)
        val page = loc?.let { tabPages.getOrNull(it.first) }
        val phIdx = page?.indexOfChild(s.placeholder) ?: -1
        (s.placeholder.parent as? ViewGroup)?.removeView(s.placeholder)

        if (page != null) {
            val insertIdx = if (phIdx >= 0) phIdx.coerceIn(0, page.childCount) else (loc.second).coerceIn(0, page.childCount)
            page.addView(s.cardView, insertIdx, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) })
        }

        val restScale = if (uiEditMode) 0.975f else 1f
        s.cardView.alpha = 1f
        s.cardView.elevation = 0f
        s.cardView.translationZ = 0f

        if (hadPlaceholderPos && !destroyed) {
            val startDx = (curScreenX - destScreenX).coerceIn(-dpf(360f), dpf(360f))
            val startDy = (curScreenY - destScreenY).coerceIn(-dpf(420f), dpf(420f))
            s.cardView.translationX = startDx
            s.cardView.translationY = startDy
            val k = IosSpringPhysics.stiffnessForResponse(0.26f)
            SpringAnimation(s.cardView, DynamicAnimation.TRANSLATION_X, 0f).apply {
                spring.stiffness = k; spring.dampingRatio = 0.80f; start()
            }
            SpringAnimation(s.cardView, DynamicAnimation.TRANSLATION_Y, 0f).apply {
                spring.stiffness = k; spring.dampingRatio = 0.80f; start()
            }
            SpringAnimation(s.cardView, DynamicAnimation.SCALE_X, restScale).apply {
                spring.stiffness = k; spring.dampingRatio = 0.80f; start()
            }
            SpringAnimation(s.cardView, DynamicAnimation.SCALE_Y, restScale).apply {
                spring.stiffness = k; spring.dampingRatio = 0.80f; start()
            }
        } else {
            s.cardView.translationX = 0f
            s.cardView.translationY = 0f
            s.cardView.scaleX = restScale
            s.cardView.scaleY = restScale
        }

        if (commitSave) {
            saveUiLayoutAndProfileOrder()
            persistMasterConfigSilent()
        }
        if (uiEditMode) {
            syncEditModeHardwareLayers(true)
            scheduleUiEditIdlePrompt(3500L)
        } else {
            setCardHardwareLayerSafe(s.cardView, false)
        }
    }

    private fun createEmptyTabHintView(): TextView = TextView(activity).apply {
        text = if (uiEditMode) StrVault.m(1214953958, byteArrayOf(96,-51,37,-84,115,-28,75,127,-47,-112,96,116,-4,77,-99,-86,-114,-111,-51,81,-69,60,89,-92,-74,66,104,-114,-41,-71,119,-34,-17,-41,62,62,-66,-82,-74,55,122,110,-43,-74,-122,103,57,-30,-80,-92,76,-37,-15,21,8,39,58,-44,105,-100,66,-95,-85,-2,-74,22,24,118,-28,70,-10,-8,60,-97,-105,62,79,100,126,-127,20,13,-21,-93,72,-114,34,7,-101,83,-76,114,47,-28,126,-82,-70,59,43,19,-41,-32,-66,36,-23,-81,120,-120,16,125,-53,58,74,-52,-106,68,43,-71,-48,-82,32,-121,41,7,88,7,25,68,-122,13,-64,-88,66,-107,72,12,40,-106,-76,19,72)) else StrVault.k(1482448222, 1825254687, byteArrayOf(26,-124,-33,44,116,106,11,-115,29,88,32,-123,41,-114,127,-116,-123,66,45,73,35,-57,-70,-59,16,-63,-73,68,-115,75,-36,-17,94,67,127,96,-122,-2,-10,125,-63,53,-24,28,-63,-93,-6,-41,99,-92,93,-70,-76,96,8,103,-120,6,-119,65,-83,-22,16,101,-52,-124,60,104,-65,112,-16,97,-89,-68,-112))
        setTextColor(Color.argb(175, 215, 228, 248))
        textSize = 12.5f
        gravity = Gravity.CENTER
        setPadding(dp(18), dp(28), dp(18), dp(28))
        applyGlass(this, GlassKind.CARD, 22, 1f)
    }

    private fun registerMovableCard(cardId: String, @Suppress("UNUSED_PARAMETER") label: String, innerView: View): FrameLayout {
        val wrapper = object : FrameLayout(activity) {
            private var downRawX = 0f
            private var downRawY = 0f
            private var lastRawX = 0f
            private var lastRawY = 0f
            private var pendingLongPress = false
            private val slopPx = dpf(14f)

            private val longPressRunnable = Runnable {
                if (!pendingLongPress || destroyed || isAuthScreenShown) return@Runnable
                pendingLongPress = false
                // Cancel pressed state on any child button/header before lifting card into dragOverlayLayer!
                val nowUptime = SystemClock.uptimeMillis()
                val cancelEv = MotionEvent.obtain(nowUptime, nowUptime, MotionEvent.ACTION_CANCEL, 0f, 0f, 0)
                try { super.dispatchTouchEvent(cancelEv) } finally { cancelEv.recycle() }
                startFloatingCardDrag(cardId, this, lastRawX, lastRawY)
            }

            override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
                // If another floating drag is active, rootLayout owns all touches
                if (activeCardDragSession != null) return false
                // Inside acc_sens_presets, touches on config cards handle Import (normal) or Config Drag (edit)!
                if (cardId == StrVault.m(1960177418, byteArrayOf(78,120,12,-64,-6,71,-38,-4,49,-91,124,-17,-7,-22,-104,79)) && isPointInsideViewOnScreen(profileCardsContainer, ev.rawX, ev.rawY)) {
                    return super.dispatchTouchEvent(ev)
                }
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downRawX = ev.rawX
                        downRawY = ev.rawY
                        lastRawX = ev.rawX
                        lastRawY = ev.rawY
                        val skipHold = !uiEditMode && isTouchInsideInteractiveControl(this, ev.rawX, ev.rawY)
                        if (!skipHold) {
                            pendingLongPress = true
                            mainHandler.removeCallbacks(longPressRunnable)
                            mainHandler.postDelayed(longPressRunnable, if (uiEditMode) 200L else 380L)
                        } else {
                            pendingLongPress = false
                        }
                        val handled = super.dispatchTouchEvent(ev)
                        return handled || pendingLongPress
                    }
                    MotionEvent.ACTION_MOVE -> {
                        lastRawX = ev.rawX
                        lastRawY = ev.rawY
                        if (pendingLongPress && (abs(ev.rawX - downRawX) > slopPx || abs(ev.rawY - downRawY) > slopPx)) {
                            pendingLongPress = false
                            mainHandler.removeCallbacks(longPressRunnable)
                        }
                        return super.dispatchTouchEvent(ev)
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        pendingLongPress = false
                        mainHandler.removeCallbacks(longPressRunnable)
                        return super.dispatchTouchEvent(ev)
                    }
                }
                return super.dispatchTouchEvent(ev)
            }
        }.apply {
            clipChildren = false
            clipToPadding = false
            scaleX = if (uiEditMode) 0.975f else 1f
            scaleY = if (uiEditMode) 0.975f else 1f
        }

        wrapper.addView(innerView, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        movableCardWrappers[cardId] = wrapper
        return wrapper
    }

    private fun attachProfileCardHoldDrag(card: View, container: LinearLayout, profId: String) {
        var downRawX = 0f
        var downRawY = 0f
        var lastRawY = 0f
        var grabRawY = 0f
        var isDragging = false
        var pendingHold = false
        var dragOrder: MutableList<String> = mutableListOf()
        val locMe = IntArray(2)
        val locOther = IntArray(2)
        val slopPx = dpf(14f)

        fun checkVerticalProfileSwap() {
            if (container.isLayoutRequested) return
            card.getLocationOnScreen(locMe)
            val myCenterY = locMe[1] + card.height * 0.5f
            val myIdx = container.indexOfChild(card)
            val pos = dragOrder.indexOf(profId)
            if (myIdx > 0 && pos > 0) {
                val prevView = container.getChildAt(myIdx - 1)
                if (prevView != null) {
                    prevView.getLocationOnScreen(locOther)
                    val prevCenterY = locOther[1] + prevView.height * 0.5f
                    if (myCenterY < prevCenterY) {
                        dragOrder.removeAt(pos)
                        dragOrder.add(pos - 1, profId)
                        uiProfileOrder = dragOrder.toMutableList()
                        val shift = (prevView.height + dp(5)).toFloat()
                        val myShift = (card.height + dp(5)).toFloat()
                        container.removeView(prevView)
                        container.addView(prevView, myIdx)
                        animateSiblingGlide(prevView, -myShift)
                        grabRawY -= shift
                        card.translationY += shift
                        return
                    }
                }
            }
            if (myIdx >= 0 && myIdx + 1 < container.childCount && pos >= 0 && pos + 1 < dragOrder.size) {
                val nextView = container.getChildAt(myIdx + 1)
                if (nextView != null) {
                    nextView.getLocationOnScreen(locOther)
                    val nextCenterY = locOther[1] + nextView.height * 0.5f
                    if (myCenterY > nextCenterY) {
                        dragOrder.removeAt(pos)
                        dragOrder.add(pos + 1, profId)
                        uiProfileOrder = dragOrder.toMutableList()
                        val shift = (nextView.height + dp(5)).toFloat()
                        val myShift = (card.height + dp(5)).toFloat()
                        container.removeView(nextView)
                        container.addView(nextView, myIdx)
                        animateSiblingGlide(nextView, myShift)
                        grabRawY += shift
                        card.translationY -= shift
                        return
                    }
                }
            }
        }

        val holdRunnable = Runnable {
            if (!pendingHold || !uiEditMode || destroyed) return@Runnable
            pendingHold = false
            isDragging = true
            cancelUiEditIdlePrompt()
            grabRawY = lastRawY
            dragOrder = loadMergedProfiles().map { it.id }.toMutableList()
            card.parent?.requestDisallowInterceptTouchEvent(true)
            mainScrollView?.requestDisallowInterceptTouchEvent(true)
            card.elevation = dpf(18f)
            card.translationZ = dpf(24f)
            card.alpha = 0.93f
            val k = IosSpringPhysics.stiffnessForResponse(0.22f)
            SpringAnimation(card, DynamicAnimation.SCALE_X, 1.035f).apply {
                spring.stiffness = k; spring.dampingRatio = 0.74f; start()
            }
            SpringAnimation(card, DynamicAnimation.SCALE_Y, 1.035f).apply {
                spring.stiffness = k; spring.dampingRatio = 0.74f; start()
            }
            startDragAutoScroll { dtSec ->
                if (!isDragging) return@startDragAutoScroll
                val sv = mainScrollView ?: return@startDragAutoScroll
                val dy = computeDragAutoScrollDeltaPx(lastRawY, dtSec)
                if (dy == 0) return@startDragAutoScroll
                val oldY = sv.scrollY
                val content = sv.getChildAt(0) ?: return@startDragAutoScroll
                val maxY = (content.height - sv.height).coerceAtLeast(0)
                val newY = (oldY + dy).coerceIn(0, maxY)
                val actualDy = newY - oldY
                if (actualDy != 0) {
                    sv.scrollTo(sv.scrollX, newY)
                    grabRawY -= actualDy.toFloat()
                    card.translationY = lastRawY - grabRawY
                    checkVerticalProfileSwap()
                }
            }
        }

        card.setOnTouchListener { _, ev ->
            if (!uiEditMode) return@setOnTouchListener false
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = ev.rawX
                    downRawY = ev.rawY
                    lastRawY = ev.rawY
                    pendingHold = true
                    isDragging = false
                    mainHandler.removeCallbacks(holdRunnable)
                    mainHandler.postDelayed(holdRunnable, 200L)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    lastRawY = ev.rawY
                    if (!isDragging) {
                        if (pendingHold && (abs(ev.rawX - downRawX) > slopPx || abs(ev.rawY - downRawY) > slopPx)) {
                            pendingHold = false
                            mainHandler.removeCallbacks(holdRunnable)
                            return@setOnTouchListener false
                        }
                        return@setOnTouchListener pendingHold
                    }
                    card.translationY = ev.rawY - grabRawY
                    checkVerticalProfileSwap()
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    pendingHold = false
                    mainHandler.removeCallbacks(holdRunnable)
                    if (isDragging) {
                        stopDragAutoScroll()
                        isDragging = false
                        val k = IosSpringPhysics.stiffnessForResponse(0.26f)
                        SpringAnimation(card, DynamicAnimation.TRANSLATION_Y, 0f).apply {
                            spring.stiffness = k; spring.dampingRatio = 0.80f; start()
                        }
                        SpringAnimation(card, DynamicAnimation.SCALE_X, 1f).apply {
                            spring.stiffness = k; spring.dampingRatio = 0.80f; start()
                        }
                        SpringAnimation(card, DynamicAnimation.SCALE_Y, 1f).apply {
                            spring.stiffness = k; spring.dampingRatio = 0.80f; start()
                        }
                        card.alpha = 1f
                        card.elevation = 0f
                        card.translationZ = 0f
                        mainScrollView?.requestDisallowInterceptTouchEvent(false)
                        saveUiLayoutAndProfileOrder()
                        persistMasterConfigSilent()
                        scheduleUiEditIdlePrompt(3500L)
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun findCardTabIndex(cardId: String): Pair<Int, Int>? {
        for (t in 0 until 4) {
            val idx = uiLayoutTabs[t].indexOf(cardId)
            if (idx >= 0) return t to idx
        }
        return null
    }


    private fun applySavedUiLayoutToTabs() {
        if (tabPages.size < 4) return
        for (t in 0 until 4) {
            val page = tabPages[t]
            page.clipChildren = false
            page.clipToPadding = false
            page.removeAllViews()
            val ids = uiLayoutTabs[t]
            if (ids.isEmpty()) {
                page.addView(createEmptyTabHintView(), LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(6) })
            } else {
                ids.forEach { cid ->
                    val activeDrag = activeCardDragSession
                    if (activeDrag != null && activeDrag.cardId == cid) {
                        (activeDrag.placeholder.parent as? ViewGroup)?.removeView(activeDrag.placeholder)
                        page.addView(activeDrag.placeholder, LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, activeDrag.cardView.height.coerceAtLeast(dp(52))
                        ).apply { bottomMargin = dp(6) })
                        return@forEach
                    }
                    val w = movableCardWrappers[cid] ?: return@forEach
                    (w.parent as? ViewGroup)?.removeView(w)
                    w.translationX = 0f
                    w.translationY = 0f
                    val restScale = if (uiEditMode) 0.975f else 1f
                    w.scaleX = restScale
                    w.scaleY = restScale
                    w.alpha = 1f
                    w.elevation = 0f
                    w.translationZ = 0f
                    if (!uiEditMode) w.rotation = 0f
                    page.addView(w, LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(6) })
                }
            }
        }
    }

    private fun animateUiEditBanner(show: Boolean) {
        val b = uiEditBannerView ?: return
        cancelImmuneTween(b)
        if (show) {
            b.visibility = View.VISIBLE
            b.alpha = 0f
            b.translationY = -dpf(26f)
            runImmuneTween(
                key = b,
                durationMs = 240L,
                interpolator = IosSpringPhysics.iosEaseOutFast(),
                onUpdate = { p ->
                    b.alpha = p
                    b.translationY = -dpf(26f) * (1f - p)
                }
            )
        } else if (b.visibility == View.VISIBLE) {
            runImmuneTween(
                key = b,
                durationMs = 190L,
                interpolator = IosSpringPhysics.iosSheetCurve(),
                onUpdate = { p ->
                    b.alpha = 1f - p
                    b.translationY = -dpf(24f) * p
                },
                onEnd = {
                    b.visibility = View.GONE
                    b.alpha = 1f
                    b.translationY = 0f
                }
            )
        }
    }

    private fun animateEditModeCardScales(inEdit: Boolean, skipCardId: String? = null) {
        val target = if (inEdit) 0.975f else 1f
        val k = IosSpringPhysics.stiffnessForResponse(0.28f)
        movableCardWrappers.forEach { (cid, w) ->
            if (cid == skipCardId) return@forEach
            SpringAnimation(w, DynamicAnimation.SCALE_X, target).apply {
                spring.stiffness = k; spring.dampingRatio = 0.78f; start()
            }
            SpringAnimation(w, DynamicAnimation.SCALE_Y, target).apply {
                spring.stiffness = k; spring.dampingRatio = 0.78f; start()
            }
            if (!inEdit) {
                SpringAnimation(w, DynamicAnimation.ROTATION, 0f).apply {
                    spring.stiffness = k; spring.dampingRatio = 0.85f; start()
                }
            }
        }
    }

    private fun refreshUiEditVisuals(skipLayoutReset: Boolean = false, grabbedCardId: String? = null) {
        animateUiEditBanner(uiEditMode)
        if (!uiEditMode) {
            hideEdgeTransferHint()
            stopUiEditWiggle()
        } else {
            startUiEditWiggle()
        }
        if (skipLayoutReset) {
            animateEditModeCardScales(uiEditMode, skipCardId = grabbedCardId)
        } else {
            applySavedUiLayoutToTabs()
            animateEditModeCardScales(uiEditMode, skipCardId = grabbedCardId)
        }
        profileCardsContainer?.let { c -> populateProfileCards(c, loadMergedProfiles(), animate = false) }
    }

    private fun cancelUiEditIdlePrompt() {
        mainHandler.removeCallbacks(uiEditIdleRunnable)
    }

    private fun scheduleUiEditIdlePrompt(delayMs: Long = 3600L) {
        mainHandler.removeCallbacks(uiEditIdleRunnable)
        if (uiEditMode && !destroyed && !isUiPaused) {
            mainHandler.postDelayed(uiEditIdleRunnable, delayMs)
        }
    }

    private fun enterUiEditMode(fromHeldCardId: String? = null) {
        if (uiEditMode) return
        if (blurryAppDropdownOpen) setBlurryAppDropdownOpen(false)
        uiEditMode = true
        // When activated by holding a card, NEVER detach/re-add views (preserves active touch gesture!)
        refreshUiEditVisuals(skipLayoutReset = (fromHeldCardId != null), grabbedCardId = fromHeldCardId)
        if (fromHeldCardId == null) {
            if (currentTab == 4) snapToTab(0, animate = true)
            scheduleUiEditIdlePrompt(6500L)
        }
        showToast("Режим редактирования ВКЛ — перетаскивайте карточки")
    }

    private fun exitUiEditMode(saveChanges: Boolean) {
        finishActiveFloatingCardDrag(commitSave = saveChanges)
        cancelUiEditIdlePrompt()
        stopDragAutoScroll()
        hideEdgeTransferHint()
        activeDraggedCardId = null
        if (saveChanges) {
            saveUiLayoutAndProfileOrder(syncCommit = true)
            persistMasterConfigSilent()
        } else {
            loadSavedUiLayoutAndProfileOrder()
        }
        uiEditMode = false
        uiEditSaveModal?.let { if (it.visibility == View.VISIBLE) animateModalHide(it) }
        refreshUiEditVisuals(skipLayoutReset = saveChanges)
    }

    private fun openUiEditSaveModal() {
        if (!uiEditMode || destroyed) return
        val ov = ensureUiEditSaveModal()
        animateModalShow(ov)
    }

    private fun buildUiEditSaveModal(): FrameLayout {
        val backdrop = FrameLayout(activity).apply {
            setBackgroundColor(Color.argb(155, 8, 10, 14))
            visibility = View.GONE
            isClickable = true
            isFocusable = true
            setOnClickListener {
                animateModalHide(this)
                scheduleUiEditIdlePrompt(4500L)
            }
        }
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86)
            setPadding(dp(18), dp(18), dp(18), dp(18))
            applyGlass(this, GlassKind.SURFACE, 28, 1.1f)
            isClickable = true
        }
        box.addView(TextView(activity).apply {
            text = "Сохранить интерфейс?"
            setTextColor(Color.WHITE)
            textSize = 17f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(6) })

        box.addView(TextView(activity).apply {
            text = StrVault.x(27737, byteArrayOf(23,77,98,-49,-25,-47,-119,-12,1,-19,-103,-19,-85,40,25,70,-108,-15,53,82,7,-34,13,-121,-63,50,-47,11,38,34,24,16,-21,6,100,-19,97,64,-50,-81,120,62,-97,-99,-81,100,105,-53,88,40,-77,-99,-76,120,69,-80,-47,-90,85,51,-72,2,-94,34,118,-112,110,46,37,-83,-123,-43,-30,-118,51,-119,97,-96,-6,-11,63,-31,99,-48,-7), byteArrayOf(-103,-125,52,87,-69,-56,98,-55,93,114,-10,62,78,123,-15,-54,-65,44,-10,39,-122,-120,-116,15,10,-71,32,-100,-62,45,96,-87,26,115,-118,-5,10,-81,101,107,15,20,101,38,16,-76,-5,-109,-94,102,32,-41,-31,112,-47,-42,-9,-6,-62,-62,-57,71,86,-33,26,-120,2,-122,41,-9,43,107,-66,-122,-85,-7,93,45,-21,-104,-123,71,-107,-126,7,-19))
            setTextColor(Color.argb(200, 224, 236, 255))
            textSize = 12.5f
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(14) })

        box.addView(createPrimaryButton("Сохранить и выйти в обычный режим") {
            exitUiEditMode(saveChanges = true)
            showToast("Раскладка интерфейса сохранена")
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(8) })

        box.addView(createSecondaryButton(StrVault.x(55799, byteArrayOf(-102,-55,-6,-61,51,38,-4,104,77,-127,-26,-96,109,3,123,-65,-42,92,-84,-76,-15,-14,-128,-82), byteArrayOf(-65,-92,120,-126,110,46,-99,52,70,-105,122,112,100,41,-13,-12,23,-121,-78,-27,-103,63,92,28,36))) {
            animateModalHide(backdrop)
            scheduleUiEditIdlePrompt(4500L)
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(8) })

        box.addView(createDangerButton(StrVault.k(373692257, 1571211775, byteArrayOf(88,-68,-40,-75,-32,-11,-39,-3,-61,-37,80,76,6,95,96,-38,118,39,32,70,-119,-15,127,57,-100,-71,51,63,-56,-13,-21,42,63,47,70,17,-106,-118,58,-108,-56,112,59,6,-69,34,-93,-125,8,-67,-58,119,52,-98,-34,24,-21,-98,84,-42,-46,109,17))) {
            uiLayoutTabs = Array(4) { i -> defaultTabCardIds[i].toMutableList() }
            uiProfileOrder.clear()
            exitUiEditMode(saveChanges = true)
            showToast(StrVault.k(1992392314, 1318639514, byteArrayOf(93,18,63,8,111,126,-47,-114,-91,68,-121,-31,117,-90,-117,-7,-37,61,-43,-57,-115,54,118,88,82,123,1,-6,-101,-55,-24,82,-97,-71,85,67,-115,105,6,76,70,7,111,58,73,-73,70,64,-115,87,25,3,12,82,105,22,-20,116,-91,-45,89,-56,-49,-49,-17,12,12,70,-27,-103,11,71)))
        })

        backdrop.addView(box, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER
        ).apply { leftMargin = dp(20); rightMargin = dp(20) })
        return backdrop
    }

    private fun buildDiagLogModal(): FrameLayout {
        val backdrop = FrameLayout(activity).apply {
            setBackgroundColor(Color.argb(155, 8, 10, 14))
            visibility = View.GONE
            isClickable = true
            isFocusable = true
            setOnClickListener { animateModalHide(this) }
        }
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86)
            setPadding(dp(18), dp(18), dp(18), dp(18))
            applyGlass(this, GlassKind.SURFACE, 28, 1.1f)
            isClickable = true
        }
        box.addView(TextView(activity).apply {
            text = "Диагностический лог"
            setTextColor(Color.WHITE)
            textSize = 16.5f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            gravity = Gravity.CENTER
        })
        val stTv = TextView(activity).apply {
            text = StrVault.d(10440, byteArrayOf(-17,63,26,79,-126,12,114,-41,7,-116,5,54,123,59,-125,-40,33,-106,-127,-95,-119,-63,14,60,63,-60,-16,63,-11,-126,-90,-38,95,125,12,8,-24,-96,-79,10,0,21,6,16,30,-37,-91,92,-67,124))
            setTextColor(Color.parseColor(StrVault.m(789160795, byteArrayOf(-44,-106,72,-92,-28,-58,-84))))
            textSize = 11.5f
            gravity = Gravity.CENTER
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
        }
        diagLogStatusTv = stTv
        box.addView(stTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(4); bottomMargin = dp(10)
        })

        val tgRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            applyGlass(this, GlassKind.CARD, 18, 1f)
        }
        val tgCol = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86) }
        tgCol.addView(TextView(activity).apply {
            text = StrVault.m(2066088625, byteArrayOf(-2,-17,-105,-30,92,-117,-3,24,20,19,-51,-100,-58,65,-14,48,90,-109,-56,98,117,5,-9,-5,63,-122,125,37,109,114,112,-38,71,-40,-69,102,62,72,-115,-53,127))
            setTextColor(Color.WHITE)
            textSize = 13f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
        })
        tgCol.addView(TextView(activity).apply {
            text = StrVault.d(16531, byteArrayOf(53,82,58,52,120,-128,34,-38,-88,-68,68,65,95,120,-19,82,-56,16,43,36,-75,-62,-74,-9,122,55,97,115,71,94,-25,68,-97,38,-62,107,-81,-26,-118,-18,47,94,111,48,0,62,117,-59,-117,84,-49,102,99,-63,78,-4,67,27,-101,-40,-119,106,0,-104,41,-94,-79,-58,-117,-93,59,-26,75,-47,-60,-49,103,-1,94,49,109,35,13,46,-52,12,27,-57,-116,-121,-47,105,-45,40,-81,-21,56,-89,-100,117))
            setTextColor(Color.argb(185, 215, 230, 248))
            textSize = 10.5f
        })
        tgRow.addView(tgCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val (dTrack, dRender) = createGlassSwitchPill(SafeDiagLogger.isDetailedEnabled(), 50, 28)
        diagLogToggleRender = dRender
        tgRow.addView(dTrack, LinearLayout.LayoutParams(dp(50), dp(28)).apply { marginStart = dp(10) })
        tgRow.setOnClickListener {
            val next = !SafeDiagLogger.isDetailedEnabled()
            SafeDiagLogger.setDetailedEnabled(activity, next)
            persistMasterConfigSilent()
            refreshDiagLogModalUi()
            showToast(if (next) StrVault.d(14416, byteArrayOf(-23,-80,52,69,-83,-56,-36,60,3,-107,89,-75,38,-8,-72,-35,54,-99,37,125,-50,-107,-39,39,97,-110,-118,-88,2,-38,-105,-106,-54,67,40,-89,8,20,-101,-31,-116,104,-39)) else StrVault.x(38577, byteArrayOf(-92,95,35,102,-16,16,-80,4,72,82,-51,54,-3,-113,88,72,22,34,82,97,18), byteArrayOf(49,-20,-100,33,96,55,71,-80,-121,32,-30,48,102,-75,-110,-97,43,-126,80,117,-126)))
        }
        attachSpringPress(tgRow, 0.98f)
        box.addView(tgRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(10)
        })

        val logTabsRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val tabAll = TextView(activity).apply {
            text = StrVault.k(741908842, 362068698, byteArrayOf(-102,69,102,43,-31,-37,-46,-75,36,117,-92))
            setTextColor(Color.WHITE)
            textSize = 11.5f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setOnClickListener {
                diagLogCrashTabOnly = false
                refreshDiagLogModalUi()
            }
        }
        val tabCrash = TextView(activity).apply {
            text = StrVault.k(941536068, 40864677, byteArrayOf(-105,-71,-65,-58,-24,113,-101,50,103,-98,-6,61,40,-122,-77))
            setTextColor(Color.WHITE)
            textSize = 11.5f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setOnClickListener {
                diagLogCrashTabOnly = true
                refreshDiagLogModalUi()
            }
        }
        diagLogTabAllBtn = tabAll
        diagLogTabCrashBtn = tabCrash
        attachSpringPress(tabAll, 0.96f)
        attachSpringPress(tabCrash, 0.96f)
        logTabsRow.addView(tabAll, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) })
        logTabsRow.addView(tabCrash, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        box.addView(logTabsRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(8)
        })

        val previewScroll = ScrollView(activity).apply {
            setPadding(dp(10), dp(10), dp(10), dp(10))
            applyGlass(this, GlassKind.PREVIEW_BOX, 16, 1f)
            isVerticalScrollBarEnabled = true
        }
        val pvTv = TextView(activity).apply {
            text = SafeDiagLogger.getPreviewText(80)
            setTextColor(Color.argb(230, 210, 232, 255))
            textSize = 10f
            tag = StrVault.m(1650678366, byteArrayOf(12,-115,-38,8,69,-95,53,20,-17))
            typeface = Typeface.create(monoFont(), Typeface.NORMAL)
        }
        diagLogPreviewTv = pvTv
        previewScroll.addView(pvTv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        box.addView(previewScroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(176)).apply {
            bottomMargin = dp(8)
        })

        val pathTv = TextView(activity).apply {
            text = ""
            setTextColor(Color.parseColor(StrVault.d(40216, byteArrayOf(62,53,-120,-104,90,-54,-59))))
            textSize = 11f
            gravity = Gravity.CENTER
            visibility = View.GONE
            tag = StrVault.x(4430, byteArrayOf(-57,119,-50,107), byteArrayOf(-74,-30,26,30,127))
            typeface = Typeface.create(monoFont(), Typeface.BOLD)
        }
        diagLogSavedPathTv = pathTv
        box.addView(pathTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(8)
        })

        val mainRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        mainRow.addView(createPrimaryButton("Поделиться логом") {
            if (SafeDiagLogger.needsLegacyStoragePermission(activity) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                activity.requestPermissions(arrayOf(android.Manifest.permission.WRITE_EXTERNAL_STORAGE), 2003)
                showToast(StrVault.x(55449, byteArrayOf(45,59,-112,-128,-23,-20,-19,18,124,46,-105,-91,0,-17,-7,2,27,99,-105,119,-23,-123,-43,98,74,-67,84,58,-62,-111,62,68,-111,-81,-19,110,27,-17,-128), byteArrayOf(66,-36,-80,-82,-37,74,-17,-88,-86,-32,-103,27,25,-13,-16,-68,-52,87,81,71,33,-58,103,63,24,-18,28,-92,-77,127,-99,-43,87,4,82,-110,125,76,81,-30)))
                return@createPrimaryButton
            }
            runBg {
                val res = SafeDiagLogger.exportToDownloadsAndClear(activity)
                mainHandler.post {
                    if (destroyed) return@post
                    refreshDiagLogModalUi()
                    if (res.ok) {
                        val msg = ("Загружено: " + ((res.displayPath).toString()))
                        diagLogSavedPathTv?.text = msg
                        diagLogSavedPathTv?.visibility = View.VISIBLE
                        showToast(msg)
                        SafeDiagLogger.launchShareSheet(activity, res)
                    } else {
                        showToast((StrVault.m(159735883, byteArrayOf(53,29,48,-45,-100,-43,71,-112,57,-69,93,-85,-17,64,13,-45,-110,-30,73,-44,99,102,-52,-38,41,88,117,8,73,35,-54,19,-91,43,-93,92,53,6,-33,68,23,3,-38,-92)) + ((res.error).toString())))
                    }
                }
            }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) })

        mainRow.addView(createSecondaryButton("Скопировать лог") {
            if (SafeDiagLogger.needsLegacyStoragePermission(activity) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                activity.requestPermissions(arrayOf(android.Manifest.permission.WRITE_EXTERNAL_STORAGE), 2003)
                showToast(StrVault.m(1067065171, byteArrayOf(13,-122,-82,55,-59,27,97,-104,3,-32,-52,107,-27,126,88,44,57,-118,-58,79,88,-29,20,11,107,-123,-127,67,87,98,28,96,-74,-93,-22,-120,-18,6,0,-27,-89,60,82,9,51,-66,125,-95,-91,-4,85,-9,104,-58,13,-41,67,-126,-43,-89,75,-95,-44,70,-69,-103,-46,-37,-61,84,42,54,-57,-33,-51,50,94,-60,-54)))
                return@createSecondaryButton
            }
            runBg {
                val res = SafeDiagLogger.exportToDownloadsAndClear(activity)
                mainHandler.post {
                    if (destroyed) return@post
                    refreshDiagLogModalUi()
                    if (res.ok) {
                        try {
                            val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText(StrVault.k(560899969, 1568619056, byteArrayOf(-70,-57,1,-9,-111,-128,98,-44,125,111,106)), res.exportedText))
                        } catch (_: Throwable) {}
                        val msg = ("Загружено: " + ((res.displayPath).toString()))
                        diagLogSavedPathTv?.text = msg
                        diagLogSavedPathTv?.visibility = View.VISIBLE
                        showToast(msg)
                    } else {
                        showToast((StrVault.m(1208373449, byteArrayOf(-104,41,-52,-10,-127,85,-117,86,21,-32,79,-6,-120,-65,126,71,1,-109,76,7,-80,1,-35,-62,118,82,10,-121,-73,121,-40,52,72,-121,-50,75,-115,29,-27,-49,16,-112,23,-4)) + ((res.error).toString())))
                    }
                }
            }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        box.addView(mainRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(8)
        })

        val subRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        subRow.addView(createSecondaryButton(StrVault.x(14135, byteArrayOf(-115,-31,71,34,98,-40,105,73), byteArrayOf(-32,97,-116,-106,81,115,0,-44))) {
            SafeDiagLogger.clearBuffer()
            diagLogSavedPathTv?.visibility = View.GONE
            refreshDiagLogModalUi()
            showToast(StrVault.x(56564, byteArrayOf(-83,-90,73,-19,67,30,41,103,123,52,-4,-2,111,47,-98,-66), byteArrayOf(-99,82,-101,-47,-62,-10,93,13,46,-40,-61,86,43,53,-86,122)))
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) })
        subRow.addView(createSecondaryButton(StrVault.m(1831828214, byteArrayOf(-48,53,56,112,51,30,30,35,-25,-58,-25,-76,60,58))) {
            animateModalHide(backdrop)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        box.addView(subRow)

        backdrop.addView(box, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER
        ).apply { leftMargin = dp(18); rightMargin = dp(18) })
        return backdrop
    }

    private fun openScreenCalibOverlay() { animateModalShow(ensureScreenCalibOverlay()) }
    private fun openCustomColorModal() { animateModalShow(ensureCustomColorModal()) }
    private fun openTouchTestOverlay() {
        val ov = ensureTouchTestOverlay()
        touchTestCanvas?.clearTrail()
        touchTestCoords?.text = StrVault.d(37188, byteArrayOf(-124,32,50,-46,71,-57,-68,45,50,84,-106,-33,24,117,55,-37,68,-9,-96,7,-98,-71,109,-47,41,-125,15,-93,80,-49,43,1,72,37,44,38,-85,-18,113,-32,-59,-30,67,-49,-30,-69,-63,-90,68,107,-51,-88,-73,118,24,-76,-115,-92,49,66,117,42,-70,22,-62))
        animateModalShow(ov)
    }

    fun onAvatarUriSelected(uri: Uri?) {
        if (uri == null) return
        runBg {
            try {
                // Decode bounds first to avoid OOM on high-resolution gallery photos.
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                try {
                    activity.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                } catch (_: Throwable) {}
                var sample = 1
                val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
                while (maxSide / sample > 512) sample *= 2
                val decOpts = BitmapFactory.Options().apply {
                    inSampleSize = sample.coerceAtLeast(1)
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val bmp = activity.contentResolver.openInputStream(uri)?.use { input ->
                    BitmapFactory.decodeStream(input, null, decOpts)
                }
                if (bmp != null) {
                    val size = 256
                    val w = bmp.width.coerceAtLeast(1)
                    val h = bmp.height.coerceAtLeast(1)
                    val side = minOf(w, h)
                    val cropX = (w - side) / 2
                    val cropY = (h - side) / 2
                    val cropped = if (w == h) bmp else Bitmap.createBitmap(bmp, cropX, cropY, side, side)
                    val scaled = if (cropped.width == size && cropped.height == size) cropped else Bitmap.createScaledBitmap(cropped, size, size, true)
                    FileOutputStream(avatarFile).use { fos ->
                        scaled.compress(Bitmap.CompressFormat.PNG, 92, fos)
                    }
                    if (scaled != cropped) scaled.recycle()
                    if (cropped != bmp) cropped.recycle()
                    bmp.recycle()
                }
                mainHandler.post {
                    if (!destroyed) {
                        refreshAvatarDisplays()
                        showToast("Фото профиля сохранено")
                    }
                }
            } catch (_: Throwable) {
                mainHandler.post { if (!destroyed) showToast("Не удалось загрузить фото") }
            }
        }
    }

    private fun refreshAvatarDisplays() {
        val nick = bridge.getSavedNickname().ifEmpty { StrVault.m(229868663, byteArrayOf(12,107,83,-84,100)) }
        val emoji = prefs.getString(StrVault.k(2120115144, 1653393101, byteArrayOf(5,60,-66,-58,64,-121,-60,34,-9,-18,81,-58)), "") ?: ""
        val fallback = emoji.ifEmpty { nick.firstOrNull()?.uppercaseChar()?.toString() ?: StrVault.m(849096082, byteArrayOf(-120)) }
        val img = if (avatarFile.exists() && avatarFile.length() > 64) avatarFile else null
        topAvatarView?.setAvatar(img, fallback)
        profAvatarView?.setAvatar(img, fallback)
    }

    private fun refreshShizukuIndicator(ready: Boolean = try { bridge.isShizukuReady() } catch (_: Throwable) { false }): Boolean {
        cachedShizukuReady = ready
        val col = Color.parseColor(if (ready) StrVault.m(1698233976, byteArrayOf(89,-80,73,5,32,-43,-77)) else StrVault.k(823056712, 1909751558, byteArrayOf(104,-28,-59,108,6,91,-112)))
        shizukuDot?.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(col)
        }
        shizukuStateText?.apply {
            text = if (ready) "Shizuku" else "Shizuku"
            setTextColor(col)
        }
        if (ready && shizukuModal?.visibility == View.VISIBLE) {
            shizukuModal?.visibility = View.GONE
        } else if (!ready && isMainTeleportOn) {
            setMainEnginePower(false, silent = true)
            showToast("Shizuku отключён — Teleport остановлен")
        }
        if (ready != deviceCaps.shizukuReady || !deviceCaps.probed) {
            if (ready) showShizukuLoading("Синхронизация Shizuku...")
            bridge.invalidateCapabilitiesCache()
            refreshAllCapabilities(forceRefresh = true)
            if (ready) {
                OemUninstallCleanupGuardLib.healOrphanedGraphicsOnStartupAsync(activity)
            }
        }
        return ready
    }

    private fun requestAndRecheckShizuku() {
        showShizukuLoading("Подключение Shizuku...")
        runBg {
            val state = try { bridge.requestShizukuPermissionSmart() } catch (_: Throwable) { ShizukuManager.REQ_BINDER_DEAD }
            val readyNow = (state == ShizukuManager.REQ_ALREADY_GRANTED) || try { bridge.isShizukuReady() } catch (_: Throwable) { false }
            mainHandler.post {
                if (destroyed) return@post
                hideShizukuLoading()
                when (state) {
                    ShizukuManager.REQ_ALREADY_GRANTED -> {
                        refreshShizukuIndicator(true)
                        shizukuModal?.visibility = View.GONE
                        showToast("Служба Shizuku активна")
                    }
                    ShizukuManager.REQ_DIALOG_LAUNCHED -> {
                        shizukuModal?.visibility = View.GONE
                    }
                    else -> {
                        refreshShizukuIndicator(readyNow)
                        animateModalShow(ensureShizukuModal())
                    }
                }
            }
        }
    }

    private fun checkInitialAuth() {
        if (!prefs.getBoolean("tp_hard_key_activated_v332", false)) {
            showAuthScreen("")
            return
        }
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
                    if (res.startsWith(StrVault.m(1772972284, byteArrayOf(-99,63,36))) && bridge.isSessionHardVerified() && NativeGuard.isSessionActive()) {
                        val lbl = res.substringAfter(StrVault.m(1721264132, byteArrayOf(-72,63,-103)), StrVault.d(34346, byteArrayOf(-81,-50,34,95,-53,-106,-128,-3,105,-7,-20,-112,36,47)))
                        hideAuthScreen(immediate = true)
                        profSubVal?.text = lbl
                        topSubMini?.text = lbl
                        if (chEnabled && !initialCrosshairSynced) {
                            initialCrosshairSynced = true
                            syncCrosshairConfig(silent = true)
                        }
                    } else if (res.startsWith(StrVault.k(1068498038, 1854913364, byteArrayOf(54,-35,54,-61,89,52,99))) || res.startsWith(StrVault.x(27974, byteArrayOf(-59,87,-126,96), byteArrayOf(14,-104,-11,94))) || res.startsWith(StrVault.m(1004422676, byteArrayOf(-107,86,-119,-11,35,-11,-64,75)))) {
                        showAuthScreen(res.substringAfter(StrVault.k(190096234, 1957002305, byteArrayOf(110)), StrVault.d(37383, byteArrayOf(62,83,-75,53,-19,91,-99,123,75,113,-25,-128,54,-107,125,35,114,54,40,-90,-10,-84,127,124,-42,105,103,-61,32,-109,19,-80,-109,-56,-93,103,-128,-29,-82,78,-37,54,-16,80,-84,-13,7,-7,19,-101,44,-46,41,-71,31,20,112,-57,-125,-91,-12,112,73,-4,127,39,8,87,-101))))
                    } else {
                        showAuthScreen(res.substringAfter(StrVault.m(71569562, byteArrayOf(119)), StrVault.d(40420, byteArrayOf(-32,27,-122,120,-24,-9,-15,13,-1,-100,-97,92,-75,-78,116,1,80,93,66,-76,23,-24,-37,-90,67,28,38,105,114,44,18,7,-16,23,81,35,-99,-96,28,-123,123,88,-119,-57,-5,122,86,103,93,44,-78,-110,29,27,5,-59,72,46,-68,-125,-80,-91,-75,-38,-2,-119,-118,50,-40,-74,14,110,-75,-11,-78,125,96,100,50,-91,66,102,4,-36,-9,123,-7,34,-91))))
                        mainHandler.postDelayed({ if (!destroyed && isAuthScreenShown) pollLicenseExpiration() }, 4000L)
                    }
                }
            }
        }
        mainHandler.postDelayed({
            if (!destroyed && !isAuthScreenShown && bridge.isSessionHardVerified() && !refreshShizukuIndicator()) {
                if (!bridge.isShizukuBinderAlive()) {
                    ensureShizukuModal().visibility = View.VISIBLE
                }
            }
        }, 1300L)
    }

    private fun pollLicenseExpiration() {
        if (destroyed || isUiPaused) return
        runBg {
            val savedKey = bridge.getSavedKey()
            if (savedKey.isNullOrBlank()) {
                if (!isAuthScreenShown) {
                    mainHandler.post { if (!destroyed && !isAuthScreenShown) showAuthScreen("") }
                }
                return@runBg
            }
            val res = bridge.verifyLicenseKey(savedKey)
            mainHandler.post {
                if (destroyed) return@post
                if (res.startsWith(StrVault.m(1658440662, byteArrayOf(26,102,-46))) && bridge.isSessionHardVerified() && NativeGuard.isSessionActive()) {
                    val lbl = res.substringAfter(StrVault.k(246221617, 189845262, byteArrayOf(-78,-14,122)), StrVault.d(37410, byteArrayOf(-86,96,11,45,-31,91,-15,88,122,36,-115,-109,-55,73)))
                    if (isAuthScreenShown) hideAuthScreen(immediate = true)
                    profSubVal?.text = lbl
                    topSubMini?.text = lbl
                    if (chEnabled && !initialCrosshairSynced) {
                        initialCrosshairSynced = true
                        syncCrosshairConfig(silent = true)
                    }
                } else if (res.startsWith(StrVault.x(6085, byteArrayOf(126,82,-12), byteArrayOf(-49,-89,58,91))) || res.startsWith(StrVault.m(1641782562, byteArrayOf(68,4,94,11,-110,-1,-12,-40))) || res.startsWith(StrVault.k(326730266, 99303652, byteArrayOf(58,-118,-113,81,-125,4,27,-19))) || res.startsWith(StrVault.x(47889, byteArrayOf(6,-44,-12,-78), byteArrayOf(127,20,-24,26,46)))) {
                    // License/session is no longer valid: stop active PRO work before showing auth.
                    try { chatManager.disconnect() } catch (_: Throwable) {}
                    chatOverlay?.visibility = View.GONE
                    if (isMainTeleportOn) {
                        isMainTeleportOn = false
                        savePersistedStr(StrVault.m(1781684167, byteArrayOf(-55,46,67,-40,15,61,-63,21,-89,115,28,27,10,-94,17,113,97)), StrVault.k(188916832, 718924999, byteArrayOf(10,-4,74)))
                        refreshPowerStateUi(animate = false)
                    }
                    try { bridge.stopTeleport() } catch (_: Throwable) {}
                    try { O0lI.requestStop(activity) } catch (_: Throwable) {}
                    try { TeleportNotifControl.dismissAll(activity) } catch (_: Throwable) {}
                    showAuthScreen(res.substringAfter(StrVault.m(1573331001, byteArrayOf(123)), StrVault.d(37447, byteArrayOf(13,21,1,-30,-65,37,23,10,77,23,121,-12,-93,-21,121,-18,87,36,-54,31,24,-16,36,42,-99,47,-66,-76,-115,-119,-36,114,-33,-28,-58,-106,108,-71,-83,-85,-97,109,-14,110,-74,-95,49))))
                } else if (!NativeGuard.isSessionActive()) {
                    if (prefs.getBoolean("tp_hard_key_activated_v332", false) && !savedKey.isNullOrBlank()) {
                        runBg { try { bridge.tryRestoreNativeSessionAfterRecovery() } catch (_: Throwable) {} }
                        return@post
                    }
                    try { chatManager.disconnect() } catch (_: Throwable) {}
                    chatOverlay?.visibility = View.GONE
                    showAuthScreen(res.substringAfter(StrVault.m(1102076990, byteArrayOf(65)), StrVault.d(46494, byteArrayOf(-84,37,78,-56,83,-103,-83,36,-39,-12,124,125,-27,-37,-95,91,-32,46,-9,14,44,-76,-111,3,-23,53,-124,109,35,-72,-8,-86,-26,-36,-67,7,69,-111,54,28,45,1,-122,104,96,-93,120,-27,-61,-57,45,81,97,18,-119,81,46,-100,33,-82,121,-76,54,-86,95,21,54,4,3,40,99,-55,-51,-121,-125,5,-87,-30,-86,84,62,76,-123,-61,95,36))))
                }
            }
        }
    }

    private fun bindReplayUiListener() {
        ReplayBufferEngine.setUiListener(object : ReplayBufferEngine.UiListener {
            override fun onReplayStateChanged(
                running: Boolean,
                saving: Boolean,
                bufferedSec: Int,
                hasInternalAudio: Boolean,
                width: Int,
                height: Int,
                fps: Int,
                bufferedMb: Int,
                statusNote: String
            ) {
                if (destroyed) return
                replayProfileSwitchRender?.invoke(running, true)
                replayProfileTile?.let { tile ->
                    applyGlass(tile, if (running) GlassKind.ACTIVE else GlassKind.SURFACE, 26, 1f)
                }
                replayProfileSubTv?.text = when {
                    saving -> "Сохранение клипа…"
                    running -> "Запись активна · ${bufferedSec}с · ${bufferedMb} МБ"
                    statusNote.isNotEmpty() -> statusNote
                    else -> "Повтор геймплея · 1080p60"
                }
            }
        })
    }

    fun onReplayPermissionResult(granted: Boolean) {
        if (destroyed) return
        if (!granted) {
            showToast(StrVault.d(14572, byteArrayOf(-111,78,6,-50,55,-65,41,-26,35,18,4,110,20,108,-9,42,-116,31,93,1,97,32,-119,-64,-71,-28,15,-113,-51,-65,96,17,-112,-25,-121,80,-97,-108,-26,96)))
        } else {
            showToast("Откат 60 секунд включён. Кнопка сохранения — в шторке уведомлений.")
        }
        bindReplayUiListener()
    }

    fun onNotifEngineStateChanged(running: Boolean, @Suppress("UNUSED_PARAMETER") paused: Boolean, presetId: String) {
        if (destroyed) return
        if (isValidProfileId(presetId) && presetId != currentPresetId) {
            currentPresetId = presetId
            savePersistedStr(StrVault.k(1623727665, 1808522144, byteArrayOf(103,-94,40,-24,46,-17,-81,35,-12,111,-46,73,-7)), presetId)
            loadProfileTuningIntoEditor(presetId, pushToEngine = false)
            refreshPresetBadgesAndHighlights()
        }
        isMainTeleportOn = running
        savePersistedStr(StrVault.x(29472, byteArrayOf(-63,12,-122,-21,39,72,-45,-5), byteArrayOf(-114,104,104,83,-111,20,-93,-109,-38)), if (running) StrVault.m(267344560, byteArrayOf(-84,-105)) else StrVault.k(1261127816, 1278979630, byteArrayOf(-80,-83,-14)))
        chunkDaemonEnabled = running && isDemonPresetId(currentPresetId)
        prefs.edit().putBoolean("tp_chunk_daemon_pref", chunkDaemonEnabled).apply()
        refreshPowerStateUi(animate = true)
    }

    fun onServerPulseStateChanged(reachable: Boolean, reason: String) {
        if (destroyed) return
        if (!reachable) {
            if (isMainTeleportOn) {
                isMainTeleportOn = false
                chunkDaemonEnabled = false
                savePersistedStr(StrVault.x(52126, byteArrayOf(-62,-13,-44,46,-102,-102,0,70), byteArrayOf(75,-118,89,-41,-33,49,18,-53,42)), StrVault.m(1202246517, byteArrayOf(-22,28,26)))
                refreshPowerStateUi()
            }
            if (bridge.getSavedKey().isNullOrBlank()) {
                showAuthScreen(reason.ifBlank { StrVault.k(1007886627, 800272834, byteArrayOf(41,61,-5,56,-11,-79,101,-2,103,125,90,38,-45,-107,-1,95,23,61,116,77,-117,-88,71,-54,44,120,118,-19,-114,-30,-108,-125,-81,-28,-70,21,-45,-54,-120,-87,-89,51,-23,-2,-6,-69,51,65,66,28,55,42,-36,-30,8,81,-99,-122,-11,61,39,87,-36,-52,70,95,-50,-18,118,-91,43,116,127,44,-34,123,105,-51,103,124,0,-29)) })
            } else {
                showToast("Нет связи с сервером — движок на паузе до восстановления сети")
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
                            if (res.startsWith(StrVault.m(1367720403, byteArrayOf(40,-55,89))) && bridge.isNativeSessionVerifiedJs()) {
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

    // =========================================================================
    // v309 SEQUENTIAL POST-ACTIVATION PERMISSION ONBOARDING
    // Every runtime permission is explained in its own cyber-styled window and
    // requested strictly after the user entered the license key and the session
    // was verified. System dialogs are launched one at a time.
    // =========================================================================
    private fun startPostActivationPermissionOnboarding() {
        if (destroyed || isAuthScreenShown) return
        val verified = try {
            bridge.isSessionHardVerified() && NativeGuard.isSessionActive()
        } catch (_: Throwable) { false }
        if (!verified) return
        onboardingQueue.clear()
        onboardingStepPos = 0
        onboardingAwaitingSystem = false
        onboardingActiveStep = -1
        removePermissionOnboardingOverlay()

        if (Build.VERSION.SDK_INT >= 33 && !hasRuntimePermission("android.permission.POST_NOTIFICATIONS")) {
            onboardingQueue.add(PERM_STEP_NOTIFICATIONS)
        }
        if (Build.VERSION.SDK_INT < 29 && !hasRuntimePermission("android.permission.WRITE_EXTERNAL_STORAGE")) {
            onboardingQueue.add(PERM_STEP_STORAGE)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !canDrawOverlayPermission()) {
            onboardingQueue.add(PERM_STEP_OVERLAY)
        }
        if (!isShizukuPermissionGranted() && isShizukuBinderAlive()) {
            onboardingQueue.add(PERM_STEP_SHIZUKU)
        }
        if (onboardingQueue.isEmpty()) {
            showToast("Все разрешения уже выданы. Teleport готов к работе.")
            return
        }
        showNextPermissionOnboarding()
    }

    private fun hasRuntimePermission(permission: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
        return try {
            activity.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
        } catch (_: Throwable) { false }
    }

    private fun canDrawOverlayPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
        return try { android.provider.Settings.canDrawOverlays(activity) } catch (_: Throwable) { false }
    }

    private fun isShizukuPermissionGranted(): Boolean {
        return try { ShizukuManager.isPermissionGranted() } catch (_: Throwable) { false }
    }

    private fun isShizukuBinderAlive(): Boolean {
        return try { ShizukuManager.isBinderAlive() } catch (_: Throwable) { false }
    }

    /**
     * Gate for every Shizuku-backed action. Returns true only when Shizuku is
     * actually granted. Otherwise triggers the system Shizuku permission dialog
     * (binder alive) or shows the "Shizuku не запущен" guide modal (binder dead),
     * so a tap never silently pretends to apply settings.
     */
    private fun ensureShizukuOrRequest(feature: String): Boolean {
        if (destroyed) return false
        val ready = try { bridge.isShizukuReady() } catch (_: Throwable) { false }
        if (ready) return true
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { if (!destroyed) ensureShizukuOrRequest(feature) }
            return false
        }
        val state = try { bridge.requestShizukuPermissionSmart() } catch (_: Throwable) { ShizukuManager.REQ_BINDER_DEAD }
        return when (state) {
            ShizukuManager.REQ_ALREADY_GRANTED ->
                try { bridge.isShizukuReady() } catch (_: Throwable) { false }
            ShizukuManager.REQ_DIALOG_LAUNCHED -> {
                showToast("Разрешите доступ Shizuku: " + feature)
                false
            }
            else -> {
                animateModalShow(ensureShizukuModal())
                showToast("Shizuku выключен — включите его для: " + feature)
                false
            }
        }
    }

    private fun showNextPermissionOnboarding() {
        if (destroyed || !isUiAlive()) return
        removePermissionOnboardingOverlay()
        onboardingActiveStep = -1
        if (onboardingStepPos >= onboardingQueue.size) {
            onboardingAwaitingSystem = false
            onboardingQueue.clear()
            refreshShizukuIndicator()
            showToast("Настройка завершена. Teleport готов к работе.")
            return
        }
        val step = onboardingQueue[onboardingStepPos]
        val overlay = buildPermissionStepOverlay(
            step = step,
            position = onboardingStepPos,
            total = onboardingQueue.size,
            onAllow = {
                if (!onboardingAwaitingSystem) {
                    launchPermissionStep(step)
                }
            },
            onSkip = {
                if (!onboardingAwaitingSystem) {
                    onboardingStepPos++
                    showNextPermissionOnboarding()
                }
            }
        )
        onboardingActiveStep = step
        onboardingOverlay = overlay
        rootLayout.addView(overlay, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        overlay.bringToFront()
        animateModalShow(overlay)
    }

    private fun buildPermissionStepOverlay(
        step: Int,
        position: Int,
        total: Int,
        onAllow: () -> Unit,
        onSkip: () -> Unit
    ): FrameLayout {
        val isLast = position + 1 >= total
        val title: String
        val subtitle: String
        val body: String
        val actionLabel: String
        val chipLabel: String
        when (step) {
            PERM_STEP_NOTIFICATIONS -> {
                title = "Уведомления"
                subtitle = "Статус защиты и лицензии"
                body = "Разрешите Teleport показывать сервисные уведомления: статус активного движка, срок действия ключа и важные события защиты. Рекламных рассылок нет."
                actionLabel = "Разрешить уведомления"
                chipLabel = "Служебные уведомления"
            }
            PERM_STEP_MICROPHONE -> {
                title = "Микрофон"
                subtitle = "Звук для мгновенного повтора"
                body = "Доступ к микрофону нужен для записи игрового звука вместе с мгновенным повтором (60 секунд) и голосового чата. Запись начинается только после вашего действия."
                actionLabel = "Разрешить микрофон"
                chipLabel = "Только во время записи"
            }
            PERM_STEP_STORAGE -> {
                title = "Хранилище"
                subtitle = "Сохранение повторов и отчётов"
                body = "Разрешите сохранение файлов, чтобы мгновенные повторы и экспортированные диагностические отчёты попадали в папку Загрузки устройства."
                actionLabel = "Разрешить хранилище"
                chipLabel = "Папка Загрузки"
            }
            PERM_STEP_OVERLAY -> {
                title = "Поверх других приложений"
                subtitle = "Прицел, HUD и плавающая кнопка"
                body = "Чтобы показывать прицел, HUD и плавающую кнопку Teleport поверх игры, откройте настройки Android и включите пункт «Поверх других приложений». После возвращения приложение продолжит настройку."
                actionLabel = "Открыть настройки"
                chipLabel = "Системное разрешение"
            }
            PERM_STEP_SHIZUKU -> {
                title = "Shizuku"
                subtitle = "Расширенные настройки без Root"
                body = "Shizuku даёт движку доступ к системным параметрам графики и разрешения без root. Подтвердите запрос Shizuku, чтобы включить максимум возможностей. Этот шаг можно пропустить и подключить позже."
                actionLabel = "Подключить Shizuku"
                chipLabel = "Дополнительные возможности"
            }
            else -> {
                title = "Разрешение"
                subtitle = "Настройка доступа"
                body = "Выдайте разрешение, чтобы Teleport работал со всеми функциями."
                actionLabel = "Разрешить"
                chipLabel = "TELEPORT PRO"
            }
        }

        val curT = theme()
        val overlay = FrameLayout(activity).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(curT.bgBase, curT.bgDeep1, curT.bgDeep2, curT.bgBase)
            )
            isClickable = true
            isFocusable = true
            visibility = View.GONE
        }

        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86)
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(22), dp(24), dp(22), dp(22))
            applyGlass(this, GlassKind.SURFACE, 30, 1f)
            elevation = 0f
            outlineProvider = null
            isClickable = true
        }

        val emblemBadge = TextView(activity).apply {
            text = when (step) {
                PERM_STEP_NOTIFICATIONS -> "◉"
                PERM_STEP_MICROPHONE -> "●"
                PERM_STEP_STORAGE -> "▣"
                PERM_STEP_OVERLAY -> "✦"
                PERM_STEP_SHIZUKU -> "◆"
                else -> "TP"
            }
            setTextColor(Color.WHITE)
            textSize = 25f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            gravity = Gravity.CENTER
            applyGlass(this, GlassKind.ACTIVE, 999, 1f)
        }
        box.addView(emblemBadge, LinearLayout.LayoutParams(dp(66), dp(66)))

        box.addView(TextView(activity).apply {
            text = "Шаг ${position + 1} из $total"
            setTextColor(Color.argb(165, 226, 236, 250))
            textSize = 12f
            letterSpacing = 0.02f
            typeface = Typeface.create(activeFont(), Typeface.NORMAL)
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(14)
            bottomMargin = dp(4)
        })

        box.addView(TextView(activity).apply {
            text = title
            setTextColor(Color.WHITE)
            textSize = 22f
            letterSpacing = 0f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        box.addView(TextView(activity).apply {
            text = subtitle
            setTextColor(Color.argb(170, 226, 236, 250))
            textSize = 13f
            letterSpacing = 0.01f
            typeface = Typeface.create(activeFont(), Typeface.NORMAL)
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(4)
            bottomMargin = dp(14)
        })

        val infoCard = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                minimumHeight = dp(86)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            applyGlass(this, GlassKind.CARD, 22, 1f)
        }
        infoCard.addView(TextView(activity).apply {
            text = chipLabel
            setTextColor(curT.accentBright)
            textSize = 11.5f
            gravity = Gravity.CENTER
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
        infoCard.addView(TextView(activity).apply {
            text = body
            setTextColor(Color.argb(215, 236, 242, 252))
            textSize = 13.5f
            gravity = Gravity.CENTER
            setLineSpacing(dpf(3f), 1f)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        box.addView(infoCard, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(12)
        })

        box.addView(TextView(activity).apply {
            text = "Разрешение можно изменить в любой момент в настройках Android."
            setTextColor(Color.argb(145, 226, 236, 250))
            textSize = 11.5f
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(14)
        })

        val allowBtn = createPrimaryButton(actionLabel, onAllow)
        box.addView(allowBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(9)
        })

        val skipBtn = createSecondaryButton(if (isLast) "Пропустить и закрыть" else "Пропустить", onSkip)
        box.addView(skipBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val sv = SpringOverscrollScrollView(activity).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            setPadding(dp(18), dp(18), dp(18), dp(18))
            clipToPadding = false
        }
        sv.addView(box, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER
        ))
        overlay.addView(AnimatedBgView(activity, curT).apply { setWallpaperIndex(iosWallpaperIdx) },
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        overlay.addView(sv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        return overlay
    }

    private fun launchPermissionStep(step: Int) {
        if (destroyed) return
        removePermissionOnboardingOverlay()
        onboardingAwaitingSystem = true
        try {
            when (step) {
                PERM_STEP_NOTIFICATIONS -> activity.requestPermissions(
                    arrayOf("android.permission.POST_NOTIFICATIONS"), 3101
                )
                PERM_STEP_MICROPHONE -> activity.requestPermissions(
                    arrayOf("android.permission.RECORD_AUDIO"), 3102
                )
                PERM_STEP_STORAGE -> activity.requestPermissions(
                    arrayOf("android.permission.WRITE_EXTERNAL_STORAGE"), 3103
                )
                PERM_STEP_OVERLAY -> {
                    val intent = Intent(
                        android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + activity.packageName)
                    )
                    activity.startActivityForResult(intent, 3104)
                }
                PERM_STEP_SHIZUKU -> {
                    showShizukuLoading("Запрос доступа Shizuku...")
                    runBg {
                        val state = try {
                            bridge.requestShizukuPermissionSmart()
                        } catch (_: Throwable) {
                            ShizukuManager.REQ_BINDER_DEAD
                        }
                        mainHandler.post {
                            if (destroyed) return@post
                            hideShizukuLoading()
                            if (state != ShizukuManager.REQ_DIALOG_LAUNCHED) {
                                advancePermissionOnboarding(PERM_STEP_SHIZUKU)
                            }
                        }
                    }
                }
                else -> advancePermissionOnboarding(step)
            }
        } catch (_: Throwable) {
            advancePermissionOnboarding(step)
        }
    }

    private fun advancePermissionOnboarding(step: Int) {
        if (!onboardingAwaitingSystem || onboardingActiveStep != step) return
        onboardingAwaitingSystem = false
        onboardingStepPos++
        showNextPermissionOnboarding()
    }

    fun onRuntimePermissionResult(requestCode: Int, permissions: Array<out String>?, grantResults: IntArray?) {
        if (!onboardingAwaitingSystem) return
        val step = when (requestCode) {
            3101 -> PERM_STEP_NOTIFICATIONS
            3102 -> PERM_STEP_MICROPHONE
            3103 -> PERM_STEP_STORAGE
            else -> return
        }
        advancePermissionOnboarding(step)
    }

    fun onOverlayPermissionResult() {
        if (!onboardingAwaitingSystem || onboardingActiveStep != PERM_STEP_OVERLAY) return
        advancePermissionOnboarding(PERM_STEP_OVERLAY)
    }

    private fun removePermissionOnboardingOverlay() {
        val ov = onboardingOverlay
        onboardingOverlay = null
        if (ov != null) {
            try { (ov.parent as? ViewGroup)?.removeView(ov) } catch (_: Throwable) {}
        }
    }

    private fun dismissPermissionOnboarding() {
        onboardingAwaitingSystem = false
        onboardingQueue.clear()
        onboardingActiveStep = -1
        removePermissionOnboardingOverlay()
    }

    fun showAuthScreen(reason: String) {
        if (destroyed || isUiPaused) return
        val wasVisible = isAuthScreenShown && authOverlay?.visibility == View.VISIBLE && (authOverlay?.alpha ?: 0f) >= 0.9f
        isAuthScreenShown = true
        val ov = authOverlay ?: return
        val cleanReason = reason.trim()
        val isInitialHint = cleanReason.isEmpty()
            || cleanReason.contains("Активируйте ключ", ignoreCase = true)
            || cleanReason.contains("первого входа", ignoreCase = true)
        if (!isInitialHint) {
            authErrorText?.text = cleanReason
            authErrorText?.visibility = View.VISIBLE
        } else {
            authErrorText?.text = ""
            authErrorText?.visibility = View.GONE
        }
        contentLayer.visibility = View.INVISIBLE
        animatedBgView?.pause(); hdBgView?.pause(); shaderFxView?.pause(); snowBgView?.pause()
        if (wasVisible) {
            ov.alpha = 1f
            ov.setLayerType(View.LAYER_TYPE_NONE, null)
            return
        }
        ov.animate().cancel()
        ov.visibility = View.VISIBLE
        ov.alpha = 0f
        ov.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        runImmuneTween(
            key = ov,
            durationMs = 260L,
            interpolator = IosSpringPhysics.iosEaseOutFast(),
            onUpdate = { p -> ov.alpha = p },
            onEnd = { ov.alpha = 1f; ov.setLayerType(View.LAYER_TYPE_NONE, null) }
        )
    }

    private fun hideAuthScreen(immediate: Boolean = false) {
        val verified = try { bridge.isSessionHardVerified() && NativeGuard.isSessionActive() } catch (_: Throwable) { false }
        if (!verified) {
            showAuthScreen(StrVault.d(49531, byteArrayOf(-5,-5,83,-127,81,-68,80,14,-48,-48,62,-21,-87,-107,26,75,23,-35,-102,102,126,103,-8,-18,-65,-122,-120,-46,-25,89,103,6,-43,-28,10,17,-23,-87,72,-75,72,108,-104,22,66,71,-70,-34,-56,9,-121,62,43,40,0,-66,74,72,-6,-35,90,-29,-102,2,98,-81,-118,0,87,-122,-31,95,-41,41,106,-12,-55,120,87,-2,-17,54,-113,97,8,-39)))
            return
        }
        isAuthScreenShown = false
        contentLayer.visibility = View.VISIBLE
        animatedBgView?.resume(); hdBgView?.resume(); shaderFxView?.resume(); snowBgView?.resume()
        try { bridge.setStealthOverlayMode(false) } catch (_: Throwable) {}
        if (bridge.isShizukuReady() && (!deviceCaps.probed || !deviceCaps.shizukuReady)) {
            refreshAllCapabilities(forceRefresh = true)
        }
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
        val child = if (ov.childCount > 0) ov.getChildAt(0) else null
        runImmuneTween(
            key = ov,
            durationMs = 240L,
            interpolator = IosSpringPhysics.iosSheetCurve(),
            onUpdate = { p ->
                ov.alpha = 1f - p
                child?.let { c ->
                    c.scaleX = 1f - 0.06f * p
                    c.scaleY = 1f - 0.06f * p
                }
            },
            onEnd = {
                if (!isAuthScreenShown) {
                    ov.visibility = View.GONE
                    ov.alpha = 1f
                    child?.apply { scaleX = 1f; scaleY = 1f }
                    tabPages.getOrNull(currentTab)?.let { animateStaggeredEntrance(it) }
                }
            }
        )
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


    fun applySystemBarInsets(topPx: Int, bottomPx: Int) {
        if (topPx == insetTopPx && bottomPx == insetBottomPx) return
        insetTopPx = topPx.coerceAtLeast(0)
        insetBottomPx = bottomPx.coerceAtLeast(0)
        mainScrollColumn?.setPadding(dp(16), insetTopPx + dp(12), dp(16), dp(120) + insetBottomPx)
        val navLp = bottomNavBar?.layoutParams as? FrameLayout.LayoutParams
        if (navLp != null) {
            navLp.bottomMargin = dp(12) + insetBottomPx
            bottomNavBar?.layoutParams = navLp
        }
        val toastLp = toastView?.layoutParams as? FrameLayout.LayoutParams
        if (toastLp != null) {
            toastLp.topMargin = insetTopPx + dp(12)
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
        onboardingOverlay?.let { ov ->
            if (ov.visibility == View.VISIBLE) {
                dismissPermissionOnboarding()
                return true
            }
        }
        val modals = listOf(uiEditSaveModal, configHoldPromptModal, configImportModal, configExportModal, diagLogModal, nickEditModal, chatOverlay, adaptiveOverlay, avatarPickerModal, screenCalibOverlay, touchTestOverlay, customColorModal, shizukuModal)
        for (m in modals) {
            if (m != null && m.visibility == View.VISIBLE) {
                animateModalHide(m) {
                    if (m === chatOverlay) {
                        animatedBgView?.resume()
                        hdBgView?.resume()
                        shaderFxView?.resume()
                        snowBgView?.resume()
                    }
                }
                return true
            }
        }
        if (uiEditMode) {
            cancelUiEditIdlePrompt()
            openUiEditSaveModal()
            return true
        }
        if (currentTab != 0) {
            snapToTab(0, animate = true)
            return true
        }

        return false
    }

    fun onPause() {
        isUiPaused = true
        ReplayBufferEngine.setUiVisible(false)
        mainHandler.removeCallbacks(statusRefreshRunnable)
        mainHandler.removeCallbacks(licensePollRunnable)
        mainHandler.removeCallbacks(uiEditIdleRunnable)
        stopUiEditWiggle()
        unregisterGyroSensor()
        animatedBgView?.pause()
        hdBgView?.pause()
        shaderFxView?.pause()
        snowBgView?.pause()
        gyroRadarView?.pause()
        finishActiveFloatingCardDrag(commitSave = true)
        stopDragAutoScroll()
        prefs.edit()
            .putBoolean("tp_user_selected_preset_v339", hasUserSelectedPreset)
            .putBoolean("tp_main_engine_on_v339", isMainTeleportOn)
            .putBoolean("tp_chunk_daemon_pref", chunkDaemonEnabled)
            .commit()
        saveUiLayoutAndProfileOrder(syncCommit = false)
        runBg { try { persistMasterConfigNowSync() } catch (_: Throwable) {} }
    }

    fun onResume() {
        isUiPaused = false
        ReplayBufferEngine.setUiVisible(true)
        mainHandler.removeCallbacks(statusRefreshRunnable)
        mainHandler.removeCallbacks(licensePollRunnable)
        mainHandler.postDelayed(statusRefreshRunnable, 15000L)
        mainHandler.postDelayed(licensePollRunnable, 45000L)
        if (!prefs.getBoolean("tp_hard_key_activated_v332", false)) {
            isMainTeleportOn = false
            refreshPowerStateUi(animate = false)
            if (!isAuthScreenShown) showAuthScreen("")
            return
        }
        runBg {
            var hardOk = try { bridge.isSessionHardVerified() } catch (_: Throwable) { false }
            var natOk = try { NativeGuard.isIntegrityOk() && NativeGuard.isSessionActive() } catch (_: Throwable) { false }
            if ((!hardOk || !natOk) && !bridge.getSavedKey().isNullOrBlank()) {
                try { bridge.tryRestoreNativeSessionAfterRecovery() } catch (_: Throwable) {}
                hardOk = try { bridge.isSessionHardVerified() } catch (_: Throwable) { false }
                natOk = try { NativeGuard.isIntegrityOk() && NativeGuard.isSessionActive() } catch (_: Throwable) { false }
            }
            if (!hardOk || !natOk) {
                mainHandler.post { if (!destroyed && !isUiPaused) enforceAuthGateSentinel(hardOk, natOk) }
            }
        }
        registerGyroSensorIfNeeded()
        if (!isAuthScreenShown) {
            animatedBgView?.resume()
            hdBgView?.resume()
            shaderFxView?.resume()
            snowBgView?.resume()
        }
        gyroRadarView?.resume()
        if (uiEditMode) startUiEditWiggle()
        runBg {
            var ready = try { bridge.isShizukuReady() } catch (_: Throwable) { false }
            if (!ready) {
                try { ShizukuManager.tryRequestBinder(activity) } catch (_: Throwable) {}
                try { Thread.sleep(240L) } catch (_: Throwable) {}
                ready = try { bridge.isShizukuReady() } catch (_: Throwable) { false }
            }
            mainHandler.post {
                if (!destroyed) refreshShizukuIndicator(ready)
            }
        }
        refreshPowerStateUi(animate = false)
        runBg {
            val wantOn = isMainTeleportOn || readPersistedBool("tp_main_engine_on_v339", false)
            val wantDaemonNow = wantOn && chunkDaemonEnabled && isDemonPresetId(currentPresetId)
            val shReadyNow = try { bridge.isShizukuReady() } catch (_: Throwable) { false }
            val engineAlive = try { com.teleport.so2.p0.TeleportEngine.isEngineRunning() } catch (_: Throwable) { false }
            val daemonLive = try { bridge.isTouchRelayDaemonAlive() } catch (_: Throwable) { false }
            if (wantOn && !userExplicitlyTurnedOff && !isAuthScreenShown && shReadyNow) {
                if (!engineAlive || (wantDaemonNow && !daemonLive)) {
                    com.teleport.so2.p0.TeleportEngine.setChunkPowerPct(chunkPowerPct)
                    val t = readProfileTuning(currentPresetId)
                    pushTuningToBridgeSync(t, pushNow = false)
                    bridge.startTeleport(currentPresetId)
                    com.teleport.so2.p0.TeleportEngine.setChunkDaemonEnabled(wantDaemonNow)
                }
            }
            mainHandler.post {
                if (destroyed) return@post
                val finalOn = wantOn && !userExplicitlyTurnedOff && shReadyNow && !isAuthScreenShown
                if (finalOn != isMainTeleportOn) {
                    isMainTeleportOn = finalOn
                    refreshPowerStateUi(animate = false)
                }
                setSyncedToggleProgrammatic("tp_chunk_daemon_ui", finalOn && chunkDaemonEnabled && isDemonPresetId(currentPresetId))
                if (finalOn) {
                    TeleportNotifControl.showActive(activity, currentPresetId)
                }
            }
        }
    }

    fun onDestroy() {
        destroyed = true
        onboardingAwaitingSystem = false
        onboardingQueue.clear()
        removePermissionOnboardingOverlay()
        ShizukuManager.setUiStateListener(null)
        ReplayBufferEngine.setUiListener(null)
        unregisterGyroSensor()
        animatedBgView?.release()
        hdBgView?.release()
        shaderFxView?.release()
        snowBgView?.release()
        LiveCardBackdropBlurEngine.releaseAll()
        cachedInstalledApps?.forEach { entry ->
            entry.iconBmp?.let { if (!it.isRecycled) try { it.recycle() } catch (_: Throwable) {} }
        }
        cachedInstalledApps = null
        gyroRadarView?.release()
        mainHandler.removeCallbacksAndMessages(null)
        navSyncSpring?.cancel()
        cancelAllImmuneTweens()
        activeAccordionAnimators.values.forEach { it.cancel() }
        activeAccordionAnimators.clear()
        try { chatManager.disconnect() } catch (_: Throwable) {}
        ioExecutor.shutdownNow()
    }

    private fun showToast(msg: String) {
        val tv = toastView ?: return
        cancelImmuneTween(tv)
        tv.animate().cancel()
        tv.text = msg
        tv.visibility = View.VISIBLE
        tv.alpha = 0f
        tv.translationY = -dpf(22f)
        tv.scaleX = 0.92f
        tv.scaleY = 0.92f
        runImmuneTween(
            key = tv,
            durationMs = 260L,
            interpolator = IosSpringPhysics.iosEaseOutFast(),
            onUpdate = { p ->
                tv.alpha = p
                tv.translationY = -dpf(22f) * (1f - p)
                tv.scaleX = 0.92f + 0.08f * p
                tv.scaleY = 0.92f + 0.08f * p
            }
        )
        tv.removeCallbacks(hideToastRunnable)
        tv.postDelayed(hideToastRunnable, 2200L)
    }

    private val hideToastRunnable = Runnable {
        val tv = toastView ?: return@Runnable
        cancelImmuneTween(tv)
        runImmuneTween(
            key = tv,
            durationMs = 190L,
            interpolator = IosSpringPhysics.iosSheetCurve(),
            onUpdate = { p ->
                tv.alpha = 1f - p
                tv.translationY = -dpf(18f) * p
                tv.scaleX = 1f - 0.06f * p
                tv.scaleY = 1f - 0.06f * p
            },
            onEnd = {
                tv.visibility = View.GONE
                tv.alpha = 1f
                tv.translationY = 0f
                tv.scaleX = 1f
                tv.scaleY = 1f
            }
        )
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
            val len = (sliderValues[StrVault.k(478841760, 970206018, byteArrayOf(51,-73,123,-95,114,-98,-49,55,-3))] ?: 8) * 1.4f * z * d
            val thick = ((sliderValues[StrVault.x(55885, byteArrayOf(113,76,-87,-74,6), byteArrayOf(101,111,-1,-26,21,116))] ?: 3) * 0.9f * z * d).coerceAtLeast(1.5f)
            val gap = (sliderValues[StrVault.m(632366786, byteArrayOf(-70,2,9,-37,76,0,11,18,-14))] ?: 3) * 1.2f * z * d
            val dotR = ((sliderValues[StrVault.k(345031928, 861872905, byteArrayOf(-39,7,-85,23,-27,-102,79,50,-25))] ?: 3) * 0.8f * z * d).coerceAtLeast(2f)
            val alpha = (((sliderValues[StrVault.x(42983, byteArrayOf(-102,11,-55,114), byteArrayOf(100,-126,22,76))] ?: 100) / 100f) * 255f).toInt().coerceIn(25, 255)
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
                StrVault.d(7777, byteArrayOf(-98,1,-119,78,-13,-9,70,-111)) -> {
                    line(cx - gap - len, cy, cx - gap, cy)
                    line(cx + gap, cy, cx + gap + len, cy)
                    line(cx, cy + gap, cx, cy + gap + len)
                    line(cx, cy - gap - len, cx, cy - gap)
                    dot(dotR)
                }
                StrVault.d(7777, byteArrayOf(-98,-6,-88,-98,-92,122)), StrVault.d(7777, byteArrayOf(-98,-6,-88,-98,-92,122,53,58,10)) -> {
                    val rad = maxOf(3.5f * z * d, len * 0.65f)
                    if (chOutline) { outlinePaint.style = Paint.Style.STROKE; canvas.drawCircle(cx, cy, rad, outlinePaint) }
                    paint.style = Paint.Style.STROKE; canvas.drawCircle(cx, cy, rad, paint)
                    if (chType == StrVault.d(7777, byteArrayOf(-98,-6,-88,-98,-92,122,53,58,10))) dot(dotR)
                }
                StrVault.d(7777, byteArrayOf(27,-16,118)) -> {
                    val half = maxOf(2.0f * z * d, len * 0.30f)
                    if (chOutline) { outlinePaint.style = Paint.Style.STROKE; canvas.drawRect(cx - half, cy - half, cx + half, cy + half, outlinePaint) }
                    paint.style = Paint.Style.STROKE; canvas.drawRect(cx - half, cy - half, cx + half, cy + half, paint)
                }
                StrVault.d(7777, byteArrayOf(-98,127,-25,-1,110,-100,-61)) -> {
                    val arm = maxOf(3.5f * z * d, len * 0.55f)
                    line(cx, cy, cx - arm, cy + arm)
                    line(cx, cy, cx + arm, cy + arm)
                }
                StrVault.d(7777, byteArrayOf(-107)) -> {
                    val dd1 = gap * 0.72f
                    val dd2 = (gap + len) * 0.72f
                    line(cx - dd2, cy - dd2, cx - dd1, cy - dd1)
                    line(cx + dd1, cy - dd1, cx + dd2, cy - dd2)
                    line(cx - dd2, cy + dd2, cx - dd1, cy + dd1)
                    line(cx + dd1, cy + dd1, cx + dd2, cy + dd2)
                    dot(dotR)
                }
                StrVault.d(7777, byteArrayOf(-98,-66,45,-31,55,-110,108)) -> {
                    val s9 = maxOf(len, 10f * z * d)
                    val headRx = s9 * 0.26f
                    val headRy = s9 * 0.28f
                    val topY = cy - headRy
                    val midY = cy + headRy
                    val botY = cy + s9 * 1.02f
                    val ballR = s9 * 0.20f
                    // Головка строго в центре прицела (cx, cy), стержень и круги ниже вне центра
                    if (chOutline) {
                        outlinePaint.style = Paint.Style.STROKE
                        canvas.drawOval(cx - headRx, topY, cx + headRx, midY, outlinePaint)
                        canvas.drawCircle(cx - s9 * 0.24f, botY, ballR, outlinePaint)
                        canvas.drawCircle(cx + s9 * 0.24f, botY, ballR, outlinePaint)
                    }
                    paint.style = Paint.Style.STROKE
                    canvas.drawOval(cx - headRx, topY, cx + headRx, midY, paint)
                    canvas.drawCircle(cx - s9 * 0.24f, botY, ballR, paint)
                    canvas.drawCircle(cx + s9 * 0.24f, botY, ballR, paint)
                    line(cx - s9 * 0.15f, midY, cx - s9 * 0.15f, botY)
                    line(cx + s9 * 0.15f, midY, cx + s9 * 0.15f, botY)
                }
                StrVault.m(998687089, byteArrayOf(121,74,13)) -> dot(dotR)
                StrVault.k(1355252918, 412088054, byteArrayOf(83,-26,-17,-100,110,90,116)) -> {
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
                    if (chType != StrVault.x(6477, byteArrayOf(-5,127,98), byteArrayOf(-96,88,78))) line(cx, cy - gap - len, cx, cy - gap)
                    if (chType == StrVault.m(1534689309, byteArrayOf(-2,123,75,28,-24,16,-92,85))) dot(dotR)
                }
            }
        }
    }
}
