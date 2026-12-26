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
        StrVault.x(53257, byteArrayOf(-4,-123,122,-33,69,114), byteArrayOf(2,-99,98,-12,30,-41,80)), StrVault.m(586150685, byteArrayOf(96,-105,31,25,103,119,37,-125,45,63,-52,-61)), StrVault.k(242460150, 1222947023, byteArrayOf(-21,-96,-50,70,60,35,20,-39,9,-83)), StrVault.x(1412, byteArrayOf(-109,-10,2,-89), byteArrayOf(-105,-126,98,-120,7)), StrVault.m(664849056, byteArrayOf(-96,102,-111,-87,-111,-79,-60,-107,87,-77,-19))
    )

    private data class ImportedProfileMeta(
        val id: String,
        val name: String,
        val baseId: String = StrVault.k(1415973968, 864731239, byteArrayOf(-13,-38,-33,-34,84,80,60,64,55,17,-59))
    ) { override fun toString(): String = "" }

    private fun isValidProfileId(id: String): Boolean =
        id in injectProfileIds || id.startsWith(StrVault.d(25884, byteArrayOf(78,22,-104,70)))

    private val allAccordionPrefKeys = listOf(
        StrVault.k(1625598220, 1238595558, byteArrayOf(-82,74,-25,119,17,-6,-10,-108,-51,105,-117,122,74,-94)), StrVault.x(9034, byteArrayOf(-112,40,-95,-24,80,-119,79), byteArrayOf(13,-80,18,-26,28,-26,86)), StrVault.m(1018782544, byteArrayOf(111,-50,11,-70,109,125,13,90,-57,-84,56,30)), StrVault.k(1426875768, 287476564, byteArrayOf(-59,-57,-125,-98,-35,14,-19,15,-56,52,-9,54)),
        StrVault.x(11398, byteArrayOf(113,-104,117,-6,7,-95,-93,-106), byteArrayOf(-119,-61,40,40,-97,94,-126,-8)), StrVault.m(1554405010, byteArrayOf(-8,-121,0,14,-68,-10,88,117,43,-42,42,-56,-85,114,-58,-109,-80,-21)), StrVault.k(766668479, 1903850955, byteArrayOf(-56,99,3,-46,109,-73,-25,-77,111,-127,-107,-114,20,60,-18,-27,18)), StrVault.x(30105, byteArrayOf(102,-23,2,-3,-87,-9), byteArrayOf(36,41,-89,-98,-89,5))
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

    private fun defaultTuningForProfile(id: String): ProfileTuning = when (id) {
        StrVault.m(1143040254, byteArrayOf(-104,-27,13,101,86,31,28,-28,-42,-75,-56,-123,110)) -> ProfileTuning(
            gain = 100, gainX = 100, gainY = 100, chunk = 56, predict = 3, inertia = 24,
            phaseLead = 360, microBoost = 16, settleMs = 0, touchFilter = 0, dz = 0, nz = 0, snap = 6, straighten = 34,
            anchor = true, antiTremorRecoil = true
        )
        StrVault.k(1310801631, 348688434, byteArrayOf(-94,121,39,19,9,-67,-79,-128,46,-18,100,-119)) -> ProfileTuning(
            gain = 100, gainX = 100, gainY = 100, chunk = 38, predict = 2, inertia = 16,
            phaseLead = 280, microBoost = 14, settleMs = 10, touchFilter = 0, dz = 0, nz = 0, snap = 8, straighten = 42,
            anchor = true, antiTremorRecoil = true
        )
        StrVault.x(28270, byteArrayOf(28,42,-40,-56,48), byteArrayOf(23,108,94,14,50)) -> ProfileTuning(
            gain = 100, gainX = 100, gainY = 100, chunk = 0, predict = 0, inertia = 0,
            phaseLead = 0, microBoost = 0, settleMs = 0, touchFilter = 42, dz = 0, nz = 0, snap = 0, straighten = 0,
            anchor = false, antiTremorRecoil = true
        )
        StrVault.m(1613873244, byteArrayOf(-105,-15,-111,-51,114,-54,-33,87,95)) -> ProfileTuning(
            gain = 100, gainX = 100, gainY = 100, chunk = 18, predict = 2, inertia = 18,
            phaseLead = 200, microBoost = 28, settleMs = 0, touchFilter = 0, dz = 0, nz = 0, snap = 4, straighten = 22,
            anchor = false, antiTremorRecoil = true
        )
        StrVault.k(2069737809, 2041434989, byteArrayOf(124,-63,61,99,29,39,-28,-72,-11,-69,-94)) -> ProfileTuning(
            gain = 100, gainX = 100, gainY = 100, chunk = 30, predict = 2, inertia = 10,
            phaseLead = 200, microBoost = 10, settleMs = 0, touchFilter = 0, dz = 0, nz = 0, snap = 4, straighten = 20,
            anchor = false, antiTremorRecoil = true
        )
        else -> defaultTuningForProfile(StrVault.x(14715, byteArrayOf(-76,42,62,2,-123,-7), byteArrayOf(37,119,-54,-76,114,-54)))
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
                text = StrVault.x(35244, byteArrayOf(-111,-11,126,30,-96,46,25,-43,-74,88,-50,-103,116,93,-2,-43,-13,-98,122,-59,-59,85,-101,47,99,104,103,-17,112,70,-25,71,10,58,-110,-128,63,-33,-79,-50,-42,-112,30,-48,-49,86,125,-27,-87), byteArrayOf(-4,113,-95,49,90,-98,-103,-47,100,10,-21,10,120,-58,-27,75,10,27,-23,-72,-118,69,14,-106,77,-88,17,-21,8,4,-46,119,85,-84,-44,-50,113,1,72,-107,2,-127,-24,16,-105,-16,-78,-90,-103,102))
                setTextColor(Color.parseColor(StrVault.m(1011402008, byteArrayOf(-11,35,17,79,-76,15,124))))
            }
            configEditorApplyBtn?.apply {
                text = StrVault.d(22584, byteArrayOf(-1,92,22,-123,-27,74,100,94,97,96,88,50,76,-125,76,-75,21,80,30,13,117,-88))
                applyGlass(this, GlassKind.ACTIVE, 14, 1.25f)
            }
        } else {
            configEditorDirtyHint?.apply {
                text = (StrVault.x(39658, byteArrayOf(59,-47,-106,88,-127,108,16,90,-51,49,51,69,40,67,88,31,-69,-46,-29,123,-70,13), byteArrayOf(57,-122,-31,3,-15,16,-31,-93,10,121,21,-101,-71,-40,0,23,-107,-47,110,33,-85,19,42)) + ((shortProfileLabel(currentPresetId)).toString()))
                setTextColor(th.accentBright)
            }
            configEditorApplyBtn?.apply {
                text = StrVault.d(11394, byteArrayOf(47,-25,102,124,-14,-14,116,-13,-75,28,-37,107,78,119,-59,-49,79,44,83,12,90,-53))
                applyGlass(this, GlassKind.ACTIVE, 14, 1f)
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
        runBg { pushTuningToBridgeSync(t, pushNow = true) }
        val gainStr = String.format(Locale.US, StrVault.x(32976, byteArrayOf(-40,-17), byteArrayOf(-23,-45)), t.gain / 100.0)
        val msg = if (isMainTeleportOn) {
            (StrVault.x(3276, byteArrayOf(99,57,-66,92,-121,121,68,110,-58,36,72,-36), byteArrayOf(-115,24,53,-99,-39,-128,-73,26,-61,2,30,109)) + ((shortProfileLabel(currentPresetId)).toString()) + StrVault.d(21938, byteArrayOf(-89,54,-64)) + ((gainStr).toString()) + StrVault.k(618978339, 2061806405, byteArrayOf(-41,52,-68,-127,-127,-91,-89,7,35,-80,93,-17,-8,-49,-12,119)) + ((t.chunk).toString()) + StrVault.x(37208, byteArrayOf(-19,-55,108,-128,38,10), byteArrayOf(-38,-16,4,-91,-26,73,-51)) + ((t.predict).toString()) + StrVault.d(47203, byteArrayOf(4,-91,88,69,34,42,-11,56,-92,81,-112,-103,86,94,-80,-66,-82,54,-52,-91)) + ((t.inertia).toString()) + "%")
        } else {
            (StrVault.x(5121, byteArrayOf(-67,-100,57,71,29,-112,103,-125,35,97,23,121,122,-116,-42), byteArrayOf(80,-20,46,-38,112,22,-104,103,-15,96,-113,113,106,22,57)) + ((shortProfileLabel(currentPresetId)).toString()) + StrVault.x(61417, byteArrayOf(62,-100)) + ((gainStr).toString()) + StrVault.d(12328, byteArrayOf(-42,89,-112)) + ((t.chunk).toString()) + StrVault.k(667417437, 1911575876, byteArrayOf(92,-93,12)) + ((t.predict).toString()) + StrVault.m(1040115560, byteArrayOf(-89,48,-99,57,-64,63,104,60,-118,74,90,42,111,-25,119,28,-59,26,22,39,-32,97,-103,-55,-110,75,71,-101,-109,-2,-123,3,-43,-101,46)))
        }
        showToast(msg)
    }

    private fun setSyncedToggleProgrammatic(prefKey: String, value: Boolean) {
        savePersistedBool(prefKey, value)
        syncedSwitchRenderers[prefKey]?.forEach { r -> r(value, false) }
    }

    private fun getCustomProfileDisplayName(): String =
        customProfileName.trim().ifBlank { StrVault.m(1042759134, byteArrayOf(44,19,-64,-128,40,-106,-74,9,-89,-114,56,56,-66,-40,-101,-92,112,-101,108,-64,9)) }.take(24)

    private fun shortProfileLabel(id: String): String = when (id) {
        StrVault.k(1488994342, 1933806261, byteArrayOf(35,26,-120,111,19,92,75,89,-121,-111,-127,-32,107)) -> StrVault.x(4755, byteArrayOf(77,79,-106,-49,99,-124,-30,-104,-123), byteArrayOf(-115,-22,81,114,126,-52,12,97,-122))
        StrVault.m(73530592, byteArrayOf(-68,76,100,100,94,-11,-11,87,-48,-9,123,-76)) -> StrVault.k(1515599147, 1505476311, byteArrayOf(-33,-125,73,-47,101,126,91,21,36,-53,-47,-114,-20,62,39,-59))
        StrVault.x(58010, byteArrayOf(32,48,-9,67,-86), byteArrayOf(92,-36,-102,-32,-37)) -> StrVault.m(2110957880, byteArrayOf(2,-70,8,80,114,-21,23,-89,-25,36,89,-20,-4,-70,-97,-10,94,125))
        StrVault.k(1536200847, 1241081813, byteArrayOf(-94,81,-85,109,-114,63,34,111,47)) -> StrVault.x(34096, byteArrayOf(41,17,52,-5), byteArrayOf(-113,58,-106,-10,-46))
        StrVault.m(879196597, byteArrayOf(-31,37,124,-115,72,69,-29,39,-29,109,-89)) -> getCustomProfileDisplayName()
        else -> findImportedProfileMeta(id)?.name ?: StrVault.k(869598751, 952429375, byteArrayOf(-102,102,85,67,98,85,80,-42,-57,-98,-69,-49,-33,12,17,-119))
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
        showToast((StrVault.d(41345, byteArrayOf(68,7,120,-21,55,116,87,-68,99,64,-115,49,15,92,-92,-84,-126,-110,-105,123,2,-121,-9,4,87,43,-29,74)) + ((getCustomProfileDisplayName()).toString()) + StrVault.d(49445, byteArrayOf(78,-128,62,-20,-84,-126,124,101,-116,-103,-110,35,-32,-61,40,73,-72,-114,110,35,72)) + ((gainStr).toString()) + StrVault.x(33373, byteArrayOf(-46,80,27,-113,-80,-85,61,-79), byteArrayOf(4,-25,-109,53,18,91,-58,1)) + ((t.chunk).toString()) + StrVault.m(1148995796, byteArrayOf(-117,0,-70,7,108,42,-12,-107,49,-38,84,-76,-78)) + ((t.predict).toString()) + ")"))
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
        setSyncedToggleProgrammatic("tp_chunk_daemon_ui", hasUserSelectedPreset && isMainTeleportOn && chunkDaemonEnabled && !isIosPresetId(id))
        activeConfigEditorBadge?.text = shortProfileLabel(id)
        activeConfigEditorHeader?.text = (StrVault.m(82061257, byteArrayOf(-80,-94,97,54,16,101,-23,55,16,-17,84,74,-35,90,94,88,50,47,-121,29,52,52,49,102,-125,-69,-54,-84,-53,37,-56)) + ((shortProfileLabel(id)).toString()) + StrVault.k(348545797, 1295490206, byteArrayOf(107,78,-36,-28,-27,-84,10,32,-94,-101,-6,-71,36,86,2,-55,-112,73,-74,111,-57,-106,108,-74,-13,-64,-15,-50,-128,106,112,-18,77,126,-64,64,28,-28,21,-120,38,-95,-17,15,86,37,-115,2,-25,86,-94,64,-10,-37,-70,105,-61,-97,-101,23,-48,-39,-55,-120)))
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
        AimProfile(
            StrVault.m(1263486142, byteArrayOf(-38,-38,109,-118,-109,90,56,91,77,-94,99,-8,-90)),
            StrVault.k(1235934930, 1276748935, byteArrayOf(-41,-13,127,71,125,-41,27,-89,-126,-118,-68,48,-107,-2,-62,-120,-60,-119,97,100,69,-127,-25,21,-59,81,-10,-94,-84,53,114,-123,-29,34,43,45,-6,112,-65,-34,-110,12,-80,-86,93,-119,-72)),
            StrVault.x(28436, byteArrayOf(4,-107,18,21,20,121,-95,-12,-108,38,85,-103,66,-102,-14,-97,-27,-86,-30,119,18,52,126,-33,42,16,-81,-106,9,61), byteArrayOf(20,-78,-65,18,-118,-71,-6,60,-13,15,-104,-50,47,54,66,-111,112,-124,79,-101,16,54,96,53,-72,125,-70,-79,31,114)),
            StrVault.m(1441754535, byteArrayOf(-126,-39,-91,-120,-41,71,84,105,30,50,-115,6,-47,-119,117,-52,-32,63,-33,-84,-2,-103,-108,70,-53,-114,-17,72,-93,-36,11,-68,79,115,40,11,72,13,-76,16,-114,40,84,-92,-32,54,83,23,-70,102,75,-92,58,83,-69,-101,66,109,-25,47,68,-1,-126,-46,-103,15,-58,-9,-64,-51,-41,-95,-113,-81,-17,23,-120,-44,119,-103,-113,-116,-42,71,36,-45,-64,101,24,-97,-118,1,-109,-88,38,5,-125,57,-44,104,-9,-82,106,101,109,95,-82,51,123,-107,70,120,71,99,-5,103,-64,0,-3,-99,-120,78,102,39,126,17,-3,24,123,89,-120,26,62,20,85,-64,55,58,-1,22,-59,-105,44,-115,-118,-31,92,67,92,56,107,-6,-57,-5,14,18,94,-31,-8,12,-58,-27,-71,34,-127,-127,-10,48,95,7,4,18,58,-60,101,-24,13,-81,-79,119,-102,-48,6,-2,17,-93,77,90,-94))
        ),
        AimProfile(
            StrVault.k(251402580, 1382361061, byteArrayOf(72,6,114,67,12,118,-55,108,-29,-84,-13,-55)),
            StrVault.x(35510, byteArrayOf(-115,20,118,-107,112,103,81,-108,121,37), byteArrayOf(-111,-128,-113,-123,17,7,-25,-52,-108,-76,-9)),
            StrVault.m(1002264723, byteArrayOf(-34,-89,49,51,-56,17,-96,-67,74,-59,-3,-96,79,-117,-18,-28,-86,-2,68,84,62,40,110,-82,81,61,-48,49,-47,94,-69,39,21,-72,92,-98,43,-7,-99,23,-85,22,94,42,-90,-14,94,-49,-126,-26,-121,2,-42,-52,45,-103,73,-88,68,-109,122,10,10,92,-8,-98,-100,43,-66)),
            StrVault.k(1470422831, 152312470, byteArrayOf(120,-102,-85,-106,21,91,-124,-94,-17,86,60,-97,78,-101,93,119,-62,72,41,26,-92,-124,-23,72,-28,112,-51,-11,38,113,71,36,-67,86,111,82,-126,-16,91,-82,-108,23,-85,-33,105,119,-56,-61,-41,-77,81,-81,57,60,-32,-6,43,-6,7,83,41,88,-98,-6,-17,29,117,-124,2,-98,-71,58,-98,-78,-106,62,3,77,-80,-59,94,-20,48,-13,-31,-127,-16,-24,78,-57,87,111,4,-76,72,38,95,29,124,-119,110,37,-69,-48,-35,41,108,-31,103,-91,-72,-76,-117,75,58,-94,33,87,20,43,10,127,113,44,64,-125,-82,-85,95,64,-42,-114,-99,94,3,110,-49,36,-53,-93,-49,32,16,-16,-89,0,-62,-3,22,-45,-69,-15,-107,73,-127,-11,68,101,-88,-81,-119,49,-108,96,-52,17,-65,-58,27,-108,109,21,-53,11,56,-114,121,-106,114,5,-101,71,-94,74,-83,-29,-1,25,-7,-43,-4,50,24,1,-94,-61,-7,85,-120,71,-104,-77,107,-29,62))
        ),
        AimProfile(
            StrVault.x(47204, byteArrayOf(114,43,89,-36,42), byteArrayOf(8,-18,-121,105,19)),
            StrVault.m(1788323693, byteArrayOf(-2,124,-71,15,-3,-96,-33,28,-99,-48,22,25,-102,91,-84,-70,-58,-85,103,-90,41,-21,-61)),
            StrVault.k(55136602, 1846489467, byteArrayOf(118,-39,-95,15,63,-126,-11,-31,89,-49,54,-14,-2,59,91,-3,-86,21,127,88,-112,-70,-43,17,-17,16,75,103,21,-64,-32,-35,99,115,55,-9,-100,-26,-39,-52,-15,-45,87,-2,102,-24,83,111,-69,-42,51,119,-7)),
            StrVault.x(48290, byteArrayOf(-74,114,49,45,-8,-46,-70,-42,102,126,-5,65,-47,92,-95,21,10,-50,7,26,31,-46,15,-22,89,9,-5,-55,94,106,-19,71,-81,103,17,-17,-93,-113,-62,108,100,51,104,30,123,-47,124,-64,-23,56,79,90,79,-30,25,-41,-58,0,-51,-50,35,100,-82,32,-36,22,120,-28,104,-50,-25,-83,-30,15,-1,42,111,69,111,-88,22,125), byteArrayOf(21,49,-36,-90,89,-37,115,-85,102,-90,-124,-67,63,37,-78,101,-38,-15,-85,72,33,24,-86,54,98,20,-112,-66,95,57,-27,-80,89,-39,-21,72,-86,40,93,-32,-73,-117,33,-86,-116,30,-70,110,51,-61,-68,119,11,93,37,-17,96,-54,109,-21,-17,104,78,4,-122,110,-40,-93,-120,99,13,-14,44,-110,-118,-63,-10,-115,-71,-88,-104,-18))
        ),
        AimProfile(
            StrVault.m(272459240, byteArrayOf(-23,-72,-71,-93,12,-108,-72,-56,85)),
            StrVault.k(608280190, 771061608, byteArrayOf(38,22,17,86,-24,-80,77,-87,125,-57,-71,127,-12,-70)),
            StrVault.x(63810, byteArrayOf(100,-52,40,9,-51,0,31,-19,92,-113,-46,20,96,64,-16,0,-124,-95,80,-95,29,-56,-60,-64,103,102,-84,100,8,-41), byteArrayOf(-89,112,103,-40,3,-91,-22,-41,92,-56,-33,68,122,-60,-99,-38,97,-67,-92,-36,-74,-37,-53,77,118,107,6,-124,-108,-87,-64)),
            StrVault.m(772449883, byteArrayOf(-49,48,-112,-120,41,-9,96,87,88,94,34,32,-15,80,-77,101,64,14,3,61,-20,56,-59,-58,74,-115,-98,-64,103,109,-117,-128,-94,51,3,87,-6,61,33,-11,-122,18,121,-38,57,104,-4,76,-78,-122,-18,71,4,112,64,49,84,-78,-16,67,57,-27,80,101,8,42,-93,-118,90,51,44,116,-56,95,-23,68,-53,114,-19,-108,-29,-48,82,-18,98,127,-84,30,99,-105,117,-40,-79,40,-63,61,-97,-13,13,-17,-28,54,67,-7,-10,125,-59,30,-72,2,-30,-39,106,42,33,-103,77,-3,29,87,-43,-7,96,-57,-109,-93,43,-30,41,-53,-66,108,-37,-4,-51,-120,-127,-76,5,-110,-107,43,44,39,-13,-116,-32,62,18,-70,-10,-104,-80,-80,36,90,-88,6,-4,-117,93,88,-120,80,70))
        ),
        AimProfile(
            StrVault.k(1918969412, 1568085079, byteArrayOf(69,-26,-73,-59,-68,111,-17,32,124,-91,30)),
            StrVault.x(45494, byteArrayOf(3,66,-107,-60,-71,-61,59,-79,-102,-59,-121,-76,18), byteArrayOf(10,-119,28,-62,-64,77,95,112,107,104,50,8,-10)),
            StrVault.m(565415208, byteArrayOf(6,-126,58,-98,53,-34,-54,42,-97,-98,59,-61,-86,-50,75,-9,-10,-44,49,-23,-100,69,110,75,-105,-23,86,-33,34,8,125,-122,34,-120,-82,-68,2,-98,12,100,92,13,-108,-16,14,-108,26,60,10,-13,-42,79,-112,97,79)),
            StrVault.k(828457514, 1876814227, byteArrayOf(65,49,49,-82,43,-14,-59,101,98,126,52,-26,-82,-13,-121,50,50,109,10,50,20,-124,79,-21,-9,122,21,-99,127,-14,-13,-78,-123,-74,53,32,52,-55,89,118,86,-127,70,95,73,114,-57,25,12,-50,-30,35,79,127,49,-14,-31,107,72,-103,13,-79,-98,0,-122,-96,126,122,-76,90,-9,-58,-61,18,-57,22,30,82,-80,68,-22,-93,-72,119,11,12,-80,22,100,19,74,25,57,-43,-103,69,35,0,-91,-10,-104,31,-29,54,-59,99,26,18,70,73,-78,97,-90,-1,27,91,79,-119,113,19,-65,-113,-19,-44,20,-9,-11,102,-52,49,-49,-59,-83,-50,-14,-108,19,-11,-106,-117,-19,61,75,-87,-2,34,-104,-126,-35,-24,-102,95,-46,-121,107,104,59,29,-44,-93))
        )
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


    private val CYBER_THEME = LiquidTheme(
        name = "Cyber PRO",
        bgBase = Color.parseColor("#030711"),
        bgDeep1 = Color.parseColor("#061326"),
        bgDeep2 = Color.parseColor("#071B33"),
        accent = Color.parseColor("#22D3EE"),
        accentBright = Color.parseColor("#67E8F9"),
        sec = Color.parseColor("#3B82F6"),
        dotStart = Color.parseColor("#22D3EE"),
        dotEnd = Color.parseColor("#3B82F6")
    )

    // Exact persisted visual & engine states matching index.html
    private var themeIndex: Int = readInitialThemeIdx()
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
    private var customProfileName: String = readPersistedStr(StrVault.x(59510, byteArrayOf(-79,37,-113,116,102,56,70,72,-27), byteArrayOf(-109,32,102,-93,-53,-94,-80,95,-125,94)), StrVault.m(1885903217, byteArrayOf(103,13,68,-65,27,-36,-76,20,-86,73,79,65,-84,115,8,-2,-124,125,126,33,8))).ifBlank { StrVault.k(1637040331, 215283955, byteArrayOf(20,-120,-119,85,-117,72,36,-33,79,46,-29,-54,37,104,60,13,9,-113,89,1,4)) }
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
        selectConfigPromptTitle?.text = if (isIos) "На конфиге iOS куски отключены" else "Сначала выберите конфиг"
        selectConfigPromptBody?.text = if (isIos) {
            "На конфиге iOS демон не используется. Выберите ниже другой конфиг (Адаптация, Резкая, ROG Phone или Свой), чтобы управлять кусками."
        } else {
            "Выберите и включите один из конфигов ниже, чтобы включить куски и настроить их мощность."
        }
        animateModalShow(ov)
    }
    private val chunkPowerPushRunnable = Runnable {
        val pwr = chunkPowerPct.coerceIn(10, 100)
        val shouldRun = chunkDaemonEnabled && hasUserSelectedPreset && isMainTeleportOn && !isIosPresetId(currentPresetId)
        runBg {
            if (shouldRun && !com.teleport.so2.p0.TeleportEngine.isChunkDaemonEnabled()) {
                com.teleport.so2.p0.TeleportEngine.setChunkDaemonEnabled(true)
            }
            com.teleport.so2.p0.TeleportEngine.setChunkPowerPct(pwr)
        }
    }
    private fun isIosPresetId(id: String): Boolean = (id == StrVault.x(28270, byteArrayOf(28,42,-40,-56,48), byteArrayOf(23,108,94,14,50)))
    private var userExplicitlyTurnedOff = false
    private var isPadModeEnabled: Boolean = false
    private var currentStretchRatio: String = readPersistedStr(StrVault.x(28583, byteArrayOf(-34,5,25,-124,108,8), byteArrayOf(-72,-71,-22,44,-101,42,82)), StrVault.m(1426210145, byteArrayOf(78,-116,-73)))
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
        .ifBlank { try { bridge.getBlurryTargetPackage() } catch (_: Throwable) { StrVault.k(1650521827, 1341664537, byteArrayOf(-30,16,-42,-17,0,84,-98,60,-96,-110,-125,5,65,-110,57,-114,-78,127,-60,-98,78,82)) } }
    private var blurryTargetLabel: String = readPersistedStr(StrVault.d(35182, byteArrayOf(104,-110,9,84,-50,69,10,44,90,-56,-70,68,-112,23,-69,7,-113,-6,59,-5,61,-88,-12,3,-33,19,33,-113)), "")
        .ifBlank { try { bridge.getBlurryTargetLabel() } catch (_: Throwable) { StrVault.k(1252365397, 1254195720, byteArrayOf(50,97,62,47,20,4,57,124,-47,58)) } }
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
    private val profileCardViews = HashMap<String, View>()
    private var activeConfigEditorBadge: TextView? = null
    private var activeConfigEditorHeader: TextView? = null
    private var openCustomAccordionAction: (() -> Unit)? = null

    private fun getCustomConfigName(): String =
        prefs.getString(StrVault.x(4608, byteArrayOf(-9,56,60,-67,-99,-125,-18), byteArrayOf(-77,-113,-18,-50,-64,-51,-14,-85)), "")?.trim().takeUnless { it.isNullOrEmpty() } ?: StrVault.d(25866, byteArrayOf(97,-71,-90,-43,-66,-54,-111,-51,-38,57,5,15,-75,-13,81,-103,56,1,14,-122,-49))

    private fun getCustomConfigDesc(): String =
        prefs.getString(StrVault.m(1867246321, byteArrayOf(49,58,26,-16,-120,-28,-123,-5,-55,0,-74,-7,96,-50,18)), "")?.trim().takeUnless { it.isNullOrEmpty() }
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
    private var oneClickTweakStatusBadge: TextView? = null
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
        listOf(StrVault.m(558268919, byteArrayOf(-11,-13,58,107,-108,43,47,-54,-67,-23,-126,75,-102,103,103)), StrVault.m(404784104, byteArrayOf(-72,126,113,98,9,-73,6,-34,-113,-64,50,-62,-41,-28,-17,-95,-61)), StrVault.x(62085, byteArrayOf(-85,-57,-63,16,76,-55,-110,75), byteArrayOf(46,23,32,8,1,111,-125,-46)), StrVault.k(979071931, 1976708255, byteArrayOf(61,87,98,63,-105,-127,-119,-62,-45,-28,-54,115,-75,-104,-66,43)), StrVault.d(29637, byteArrayOf(77,104,51,115,-52,101,43,90,107,-125,-105,75,-10,11)), StrVault.d(50183, byteArrayOf(-43,-112,-128,-13,-83,-59,-67,53,70,-81,-63,75,99))),
        listOf(StrVault.k(1127625765, 463920126, byteArrayOf(-38,39,38,-73,-55,-64,-33,-16,-96,-112,11)), StrVault.k(1530291306, 170104167, byteArrayOf(31,-98,38,-95,-43,-85,-116,79,-50,120,-65,-27,-10,-70))),
        listOf(StrVault.d(30737, byteArrayOf(-11,-69,106,56,-12,-28,-9,-94,-122,-2,-29,28,-45,-22,35)), StrVault.m(1815477376, byteArrayOf(79,-81,63,-82,12,99,-26,9,68,121,-47,-101,-35))),
        listOf(StrVault.k(456996402, 414609990, byteArrayOf(-28,3,-114,-81,-121,4,-34,12,23,-105,98,26,-73,76,-71)), StrVault.d(56666, byteArrayOf(57,-26,-102,-33,-32,-71,58,105,-5,92,-56,-60,67,-124)))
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
        val nav = bottomNavBar as? FrostedNavBarLayout
        val lens = navLiquidLens as? LiquidDropletNavLensView
        if (!uiEditMode) {
            nav?.requestBlurRefresh()
            lens?.requestLightBlurRefresh()
            return
        }
        val now = SystemClock.uptimeMillis()
        val minInterval = if (activeDraggedCardId != null) 140L else 110L
        if (now - lastEditBlurRefreshMs >= minInterval) {
            lastEditBlurRefreshMs = now
            nav?.requestBlurRefresh()
            if (activeDraggedCardId == null) {
                lens?.requestLightBlurRefresh()
            }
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
    private val sliderPushRunnable = Runnable {
        persistMasterConfigSilent()
        pushCurrentSlidersToBridge()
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
                    if (shReady != cachedShizukuReady) {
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
            chunkDaemonEnabled = hasUserSelectedPreset && isMainTeleportOn && readPersistedBool("tp_chunk_daemon_pref", false) && !isIosPresetId(currentPresetId)
        }
        sliderValues["tp_chunk_power"] = chunkPowerPct
        com.teleport.so2.p0.TeleportEngine.setChunkPowerPct(chunkPowerPct)
        com.teleport.so2.p0.TeleportEngine.setChunkDaemonEnabled(hasUserSelectedPreset && isMainTeleportOn && chunkDaemonEnabled && !isIosPresetId(currentPresetId))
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
                    showToast(StrVault.m(1423246520, byteArrayOf(-51,33,-40,-33,-14,-102,124,-29,-87,109,32,124,82,1,-71,-104,-78,-83,70,69,73,119,121,90,-117,105,67,114,-66,88,-116,93,-21,110,-74,-51,15,-5,50,112,41,-21,-32,91,-121,5,-68,116,-86,69,96,48,-25,75,121,-7,-75)))
                }
            } else if (explicitDeny) {
                ensureShizukuModal().visibility = View.VISIBLE
                showToast(StrVault.k(220263371, 1880301860, byteArrayOf(-39,-70,-78,85,50,-79,57,-88,-121,109,67,92,-38,-4,-67,84,-125,-64,-126,-128,96,94,-116,-51,-69,15,-85,-123,77,-9,54,-87,-121,-15,50,-128,25,119,-107,102,58,81,-98,46,-65,-82,13,-119,38,-80,-91,6,-111,-39,-33,90,89,94,-19,35,-1,96,-97,70,-21,28,107,82,-74,91,-87,-105,-77)))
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
        val raw = readPersistedStr(StrVault.x(64572, byteArrayOf(-113,-99,-34,-57,31,39,-119,62), byteArrayOf(-65,-46,66,-69,-66,-67,84,-28)), "")
        if (raw == StrVault.m(711079013, byteArrayOf(-26))) return true
        if (raw == StrVault.k(1980432006, 1045929685, byteArrayOf(100))) return false
        return try {
            activity.getSharedPreferences(StrVault.x(44109, byteArrayOf(74,-8,-38,59,-111,-107,52), byteArrayOf(46,-34,58,16,-101,-79,41)), Context.MODE_PRIVATE)
                .getBoolean(StrVault.m(1906935496, byteArrayOf(-66,-102,-1,112,81,113,-82,91,114,-80,-119,-94,-56,-53,98)), false)
        } catch (_: Throwable) { false }
    }

    private fun isXiaomiPocoDevice(): Boolean {
        val maker = (android.os.Build.MANUFACTURER ?: "").lowercase(java.util.Locale.US)
        val brand = (android.os.Build.BRAND ?: "").lowercase(java.util.Locale.US)
        return maker.contains(StrVault.k(634673654, 868601013, byteArrayOf(-84,-70,105,-80,-11,2))) || maker.contains(StrVault.x(5039, byteArrayOf(57,71), byteArrayOf(-115,105,28))) || brand.contains(StrVault.m(245422898, byteArrayOf(-69,-82,-31,67))) || brand.contains(StrVault.k(292173375, 375321350, byteArrayOf(-12,-104,-79,19,-49,-79))) || brand.contains(StrVault.x(19757, byteArrayOf(87,74), byteArrayOf(12,-87,124)))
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

    private fun readAngleBoolPref(prefKey: String, vaultKey: String, defaultVal: Boolean): Boolean {
        val v = readPersistedStr(vaultKey, "")
        if (v == StrVault.k(1938434, 1138394139, byteArrayOf(-85))) {
            if (!prefs.contains(prefKey)) prefs.edit().putBoolean(prefKey, true).apply()
            return true
        }
        if (v == StrVault.m(2126539035, byteArrayOf(116))) {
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

    private fun readInitialTabIdx(): Int = 0


    private fun theme(): LiquidTheme = LiquidGlassCatalog.THEMES[themeIndex.coerceIn(0, LiquidGlassCatalog.THEMES.lastIndex)]

    private fun activeFont(): Typeface {
        val id = LiquidGlassCatalog.FONTS[fontIndex.coerceIn(0, LiquidGlassCatalog.FONTS.lastIndex)].id
        return loadedFonts[id] ?: Typeface.SANS_SERIF
    }

    private fun monoFont(): Typeface = loadedFonts[StrVault.x(5425, byteArrayOf(78,-57), byteArrayOf(50,93))] ?: Typeface.MONOSPACE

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
            if (uiStyleMode == UiStyleMode.IOS && kind != GlassKind.CHIP && kind != GlassKind.M3_CHIP) {
                val strong = (kind == GlassKind.ACTIVE || kind == GlassKind.NAV_BAR)
                val curFg = view.foreground as? LiquidGlassRimDrawable
                if (curFg == null || !curFg.matches(rPx, curTheme.accentBright, strong)) {
                    view.foreground = LiquidGlassRimDrawable(rPx, curTheme.accentBright, strong)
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
        GleamSyncEngine.clearCards()
        LiveCardBackdropBlurEngine.clearHosts()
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

        // Background Layer 3: #shaderFxLayer (v283: always locked to Chrome shader!)
        shaderIndex = 0
        val shFx = ShaderFxView(activity, curTheme)
        shFx.setShaderMode(LiquidGlassCatalog.SHADERS[0].id)
        shaderFxView = shFx
        rootLayout.addView(shFx, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))

        // Background Layer 4 (v309): winter snow/pretzels layer removed. Only the
        // transparent cyber HUD backdrop (glows, blueprint grid, scanlines) is drawn.
        snowBgView = null
        rootLayout.addView(CyberBackdropView(activity), FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))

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
                LiveCardBackdropBlurEngine.invalidateVisibleHosts()
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                setOnScrollChangeListener { _, _, _, _, _ ->
                    GleamSyncEngine.notifyUserScrolling()
                    requestNavBlurThrottled()
                    LiveCardBackdropBlurEngine.invalidateVisibleHosts()
                }
            }
        }
        mainScrollView = outerScroll

        val scrollCol = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            val topPad = if (insetTopPx > 0) insetTopPx + dp(10) else dp(14)
            setPadding(dp(11), topPad, dp(11), dp(104) + insetBottomPx)
        }
        mainScrollColumn = scrollCol

        // Exact .top-brand-header (inside scroll flow — never blocks scrolling content!)
        scrollCol.addView(buildTopBrandHeader(), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(6) })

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
            text = StrVault.k(1808445958, 529954508, byteArrayOf(-57,64,-71,-5,-32,51,20,2,121,-99,59,-77,18,6,-48,-85,16,-115,27,46,-115,51,-23,-17,-3,99,-119,-36,-96,63,-128,63,25,105,-112,-79,27,-55,47,-6,46,-24,-28,110,-15,91,60,-107,-100,103,18,37,-1,104,-68,87,-124,-99,55,124,83,-44,-33,92,74,99,-106,-74,-108,93,-47,-110,-68,110,-118,85,-99,18,57))
            setTextColor(Color.WHITE)
            textSize = 11.5f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) })
        val editDonePill = TextView(activity).apply {
            text = StrVault.m(1010801374, byteArrayOf(-51,-13,10,-83,49,93,19,-88,-92,48,-77,120,97,86,43,44))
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
            setPadding(dp(16), dp(14), dp(16), dp(14))
            clipChildren = false
            applyGlass(this, GlassKind.SURFACE, 28, 1f, extraTopGreenery = winterThemeEnabled)
        }
        header.addView(View(activity).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(CyberBrand.CYAN, Color.parseColor("#3B82F6"), Color.argb(0, 59, 130, 246))
            ).apply { cornerRadius = dpf(999f) }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(2)).apply { bottomMargin = dp(11) })

        // Row 1: .top-brand-row
        val topRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            clipChildren = false
            clipToPadding = false
        }

        val nick = bridge.getSavedNickname().ifEmpty { StrVault.k(1786799009, 240425002, byteArrayOf(100,-99,-127,123,-110)) }
        val avatarBox = FrameLayout(activity).apply {
            clipChildren = false
            clipToPadding = false
        }
        val avatar = CircularAvatarView(activity, theme()).apply {
            setOnClickListener { openAvatarPickerModal() }
        }
        attachSpringPress(avatar, 0.93f)
        topAvatarView = avatar
        avatarBox.addView(avatar, FrameLayout.LayoutParams(dp(46), dp(46)))
        if (winterThemeEnabled) {
            val santaHat = SantaHatAvatarOverlayView(activity)
            avatarBox.addView(santaHat, FrameLayout.LayoutParams(dp(34), dp(34), Gravity.TOP or Gravity.END).apply {
                topMargin = -dp(9)
                marginEnd = -dp(6)
            })
        }
        topRow.addView(avatarBox, LinearLayout.LayoutParams(dp(46), dp(46)).apply { marginEnd = dp(12) })

        val titleCol = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val titleSpan = SpannableString(StrVault.x(41326, byteArrayOf(98,-119,50,-58,49,68), byteArrayOf(-98,-64,-79,-115,-89,-63))).apply {
            setSpan(ForegroundColorSpan(theme().accentBright), 9, 12, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        titleCol.addView(TextView(activity).apply {
            text = titleSpan
            setTextColor(Color.WHITE)
            textSize = 17f
            letterSpacing = 0.05f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })

        val metaRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val nickTv = TextView(activity).apply {
            text = (StrVault.d(31436, byteArrayOf(-111,31,7,113,16,63,-76,-48,40,31,-81,-48)) + ((nick).toString()) + StrVault.m(430140276, byteArrayOf(127,-128,-33,-41,43)))
            setTextColor(Color.argb(199, 232, 242, 255))
            textSize = 12f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        topPlayerNick = nickTv
        val subTv = TextView(activity).apply {
            text = "CYBER ENGINE  •  TELEPORT PRO"
            setTextColor(CyberBrand.CYAN_SOFT)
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
                setColor(Color.parseColor(StrVault.k(996503560, 1849691402, byteArrayOf(112,70,-127,-30,-68,23,-91))))
            }
        }
        shizukuDot = dot
        val stTxt = TextView(activity).apply {
            text = StrVault.d(25977, byteArrayOf(-42,33,-106,8,-58,-37,1,39,72,-128,41,-61,-68,-125,126,-104))
            setTextColor(Color.parseColor(StrVault.x(54593, byteArrayOf(64,-114,104), byteArrayOf(67,80,-72,1))))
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

        val (bgChip, bgLbl) = makeM3Chip(5, "Фон") { cycleHdBackground() }
        val (shChip, shLbl) = makeM3Chip(6, "Стиль") { cycleUiStyleMode() }
        val (fnChip, fnLbl) = makeM3Chip(7, "Шрифт") { cycleLocalFont() }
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
            text = "ЧАТ"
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

    private fun activeBgOption(): HdBgOption {
        return if (winterThemeEnabled) {
            LiquidGlassCatalog.HD_BGS[hdBgIndex.coerceIn(0, LiquidGlassCatalog.HD_BGS.lastIndex)]
        } else {
            LiquidGlassCatalog.DEFAULT_BGS[defaultBgIndex.coerceIn(0, LiquidGlassCatalog.DEFAULT_BGS.lastIndex)]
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
        m3BgLabel?.text = (StrVault.d(21545, byteArrayOf(-110,-103,54,-46,65,21,-101,-106)) + ((opt.label).toString()))
        animatedBgView?.invalidate()
        shaderFxView?.invalidate()
        (bottomNavBar as? FrostedNavBarLayout)?.requestBlurRefresh()
        LiveCardBackdropBlurEngine.markBackdropDirty(forceImmediate = true)
    }

    private fun cycleHdBackground() {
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
        showToast(if (uiStyleMode == UiStyleMode.MATERIAL3) StrVault.x(18977, byteArrayOf(-126,9,-61,34,-114,95,-96,-94,-57,-104,122,98,-95,-75,-85,-106,103,57,24,-113,122,-110,-19,-22,-66,-41,-6,-75,-99,52,-67,-85,-109,-16,102,-18,92,48,-44,-87), byteArrayOf(101,102,76,-104,-97,99,-77,-65,-36,-102,98,45,-81,-48,109,-55,-6,-10,-80,53,15,-34,-102,114,112,25,-95,39,72,5,29,69,28,26,-109,-117,25,32,56,99)) else StrVault.x(4089, byteArrayOf(76,-92,-116,125,76,-4,44,56,-40,21,-47,31,20,87,-32,31,34), byteArrayOf(11,-79,51,119,-118,38,-38,-102,-109,-59,-48,46,-11,64,-29,-74,12)))
    }

    private fun cycleLocalFont() {
        fontIndex = (fontIndex + 1) % LiquidGlassCatalog.FONTS.size
        val opt = LiquidGlassCatalog.FONTS[fontIndex]
        savePersistedStr(StrVault.k(195677149, 1528305802, byteArrayOf(-74,123,-42,-86,8,-86,99,34,-47,-62)), opt.id)
        persistMasterConfigSilent()
        m3FontLabel?.text = (StrVault.x(30364, byteArrayOf(-52,-29,-127,-110,-6,-120), byteArrayOf(-95,-96,-64,81,118,-98)) + ((opt.label).toString()))
        applyFontRecursive(rootLayout, activeFont())
        showToast((StrVault.d(12973, byteArrayOf(31,86,-66,-63,-32,16,107,85,58,123,-31,122)) + ((opt.label).toString())))
    }

    private fun selectTheme(idx: Int) {
        if (idx == themeIndex || idx !in LiquidGlassCatalog.THEMES.indices) return
        themeIndex = idx
        savePersistedStr(StrVault.x(35203, byteArrayOf(-44,49,14,42), byteArrayOf(18,-5,33,-116,-65)), idx.toString())
        persistMasterConfigSilent()
        buildFullInterface()
        showToast((StrVault.k(2045762365, 83994720, byteArrayOf(-46,126,-76,-22,70,18,-121,-115,-65,114)) + ((theme().name).toString())))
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
            if (!isDragging) LiveCardBackdropBlurEngine.invalidateVisibleHosts()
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
                if (active) th.accentBright else Color.argb((180 + closeness * 55).toInt(), 255, 255, 255)
            }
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

        var isOpen = readPersistedBool((StrVault.d(62548, byteArrayOf(71,123,-95,109)) + ((prefKey).toString())), defaultOpen)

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
            setTextColor(Color.argb(199, 232, 242, 255))
            textSize = 12f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(3) })

        header.addView(textCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val chevron = TextView(activity).apply {
            text = StrVault.m(964099443, byteArrayOf(-91,-6,90))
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
            savePersistedBool((StrVault.k(1373368136, 1365274429, byteArrayOf(36,58,65,-31)) + ((prefKey).toString())), isOpen)
            persistMasterConfigSilent()
            applyGlass(chevron, if (isOpen) GlassKind.SPHERE else GlassKind.BTN_DARK, 999, 1f)
            animateAccordionSpring(bodyWrap, chevron, isOpen)
        }
        onExpandControllerReady?.invoke {
            if (!isOpen) {
                isOpen = true
                savePersistedBool((StrVault.k(219991161, 2085040241, byteArrayOf(103,-45,42,-1)) + ((prefKey).toString())), true)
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
            textSize = 13.5f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            gravity = Gravity.CENTER
            minimumHeight = dp(48)
            setPadding(dp(18), dp(13), dp(18), dp(13))
            applyGlass(this, GlassKind.ACTIVE, 999, 1f)
            setOnClickListener { if (allowUiAction("pbtn_${text.hashCode()}", 320L)) onClick() }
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
            setOnClickListener { if (allowUiAction("sbtn_${text.hashCode()}", 320L)) onClick() }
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
            setOnClickListener { if (allowUiAction("dbtn_${text.hashCode()}", 320L)) onClick() }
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
            isCursorVisible = true
            val acc = theme().accentBright
            highlightColor = Color.argb(95, Color.red(acc), Color.green(acc), Color.blue(acc))
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                textCursorDrawable = GradientDrawable().apply { setColor(acc); setSize(dp(2), dp(18)) }
            }
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setPadding(dp(16), dp(12), dp(16), dp(12))
            val fieldBg = UiverseInsetFieldDrawable(dpf(1f), acc)
            background = fieldBg
            setOnFocusChangeListener { _, hasFocus -> fieldBg.setFocusedState(hasFocus) }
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
                    setColor(if (on) LiquidGlassCatalog.withAlpha(theme().accent, 0.45f) else Color.argb(132, 10, 14, 26))
                    setStroke(dp(1), if (on) Color.argb(215, 255, 255, 255) else Color.argb(90, 255, 255, 255))
                }
                thumb.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.WHITE)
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
            if (!allowUiAction("tg_$prefKey", 450L)) return@setOnClickListener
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
            tag = StrVault.k(1265091467, 1592957824, byteArrayOf(-101,-23,14,-6,-26,102,-96,-34,40))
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
                    if (id == "tp_chunk_power" && hasUserSelectedPreset && isMainTeleportOn && !isIosPresetId(currentPresetId)) {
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
            StrVault.x(30449, byteArrayOf(18,23,-14,-75,94), byteArrayOf(-20,19,28,-36,91)), true
        ) {
            bridge.setRawInputNoSmoothing(it)
            persistMasterConfigSilent()
            showToast(if (it) StrVault.d(26310, byteArrayOf(-25,-25,-97,81,-22,-25,18,-24,48,-116,-36,-83,75,-112,73,-122,43,81,-98,40,69,112,75,38,102,86,7)) else StrVault.d(26347, byteArrayOf(-126,40,29,48,56,105,-106,118,70,-107,62,-78,11,27,-70,87,4,14,-15,118,-59,-41,-14,-22,81,66,100,47,-48)))
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

        body.addView(createSyncedToggleRow(
            StrVault.d(26384, byteArrayOf(69,53,-54,37,-5,-64,100,-62,-7,-95,-11,24,4,-11,120,-88,116,81,-116,60,7,-102,66,-82,-26,-70,90,-14,-26,106,-64,-80,47,57,70,-100,-59,-68,65,-123,-18,44,-45,94,-69,91,-18,66,94,-108,119,-20,107,-83,-105,-88,-120,106,-82)),
            StrVault.d(26421, byteArrayOf(27,-10,63,99,-101,-104,82,-74,27,92,-98,-7,21,-19,-30,-100,-16,73,64,57,-96,-127,-29,-59,-62,115,-51,-106,1,54,-41,41,-70,-20,-13,17,-84,22,-7,-75,102,13,-25,-59,60,-10,115,124,-33,-13,83,-86,-59,24,-44,37,-92,-95,1,49,-80,-77,-121,18,-48,-105,-22,5,61,-117,-116,126,-15,-5,-70,37,52,-53,44,-66,-112,-116,-48,-121,-13,75,-95,-29,-30,27,31,-67)),
            StrVault.m(331058180, byteArrayOf(59,56,28,-7,94,-100,-32,43)), true
        ) {
            bridge.setVulkanGpuTurbo(it)
            persistMasterConfigSilent()
            showToast(if (it) StrVault.d(26458, byteArrayOf(-46,-109,-73,-60,89,118,-77,-109,122,-7,-94,-56,60,-104,-75,-33,16,-112,-17,-8,17,89,-3,96,-2,-44,-10)) else StrVault.d(26495, byteArrayOf(50,-28,101,93,-91,5,-27,-121,84,-40,12,31,-11,-116,-74,81,-96,71,102,-2,-47,-47,36,115,-60,28,37,127,59)))
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

        body.addView(createSyncedToggleRow(
            StrVault.d(26532, byteArrayOf(-3,-65,10,-12,70,2,95,36,111,-60,71,-124,30,-90,-52,64,-48,53,-99,93,-13,14,-98,-128,10,12,-38,71,52,77,-102,51,-43,-81,-20,-59,-95,41,127,44,-118,63,-93,60,-101,44,-50,-91,22,-26,-29,28,108,-120,46,-3,66,-32,78,-128,101)),
            StrVault.d(26569, byteArrayOf(-59,67,68,63,54,102,30,-40,81,21,104,-30,100,-76,-90,13,-48,-94,-16,-36,-85,-29,47,-77,-65,-80,102,78,6,51,44,114,72,41,-35,-89,-120,-105,79,-18,-37,-28,-52,95,-26,109,-33,35,-46,-40,-64,-91,-51,-14,35,25,-88,17,122,52,3,-56,12,-77,-50,-50,-45,-2,73,17,-11,79,28)),
            StrVault.k(459981264, 291684143, byteArrayOf(41,82,-12,71,19,9,47,83,35)), true
        ) {
            bridge.setNetPingStabilizer(it)
            persistMasterConfigSilent()
            showToast(if (it) StrVault.d(26606, byteArrayOf(-126,-1,-97,-106,76,-78,8,74,57,-103,21,-37,122,-105,97,12,57,-41,108,56,18,7,111,-126,-45,-9,-30)) else StrVault.d(26643, byteArrayOf(-60,101,116,-106,-85,-86,-123,17,103,-37,27,-45,-123,-31,-100,-105,-84,-115,13,34,-128,112,69,-6,42,30,11,-2,60)))
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

        body.addView(createSyncedToggleRow(
            StrVault.x(59543, byteArrayOf(-120,-33,-123,16,-119,-33,120,-9,-41,-56,-69,-43,32,54,-84,-76,29,40,71,-71,26,-59,-26,-61,16,25,-127), byteArrayOf(2,90,52,-102,77,-73,-16,-50,-15,119,-74,-47,-9,35,35,-3,74,6,109,-123,-128,-79,105,-18,87,84,104,40)),
            StrVault.m(686621726, byteArrayOf(-114,-88,2,79,-54,59,-94,7,41,-25,113,-48,51,-15,-83,-40,-28,30,-33,25,-94,-107,113,-23,59,4,-37,93,-44,42,-104,-69,-98,-50,-27,-50,107,85,-109,-11,-97,-57,-75,-41,-73,-16,101,106,-39,-96,-68,-117,-76,-79,-28,-14,79,33,-68,-111,-40,86,68,35,-67,-104,23,-77,37,74,63,35,8,25,-81,-31,86,0,79,66,-5,88,37,-18,15,-111,62,19,44,60,65,-48,-47,14,-4,-10,-52,74,0,66,101,28,-91,-79,83,0,-49,66,-34,63,102,53,-10,8,5,-60,-127,-2,63,-48,77,-58,28,-91,59,-102,-74,17,-37,-63,46,-81,14,-56,-44,-4,16,78,17,-19,-122,65,-98,120,-98,49,-112,-39,21,-6,91,90,-59,-39,-46,-37,1,-99,102,120,-29,29,70,-10,27,-59,118,80,-65)),
            StrVault.k(457914999, 51013125, byteArrayOf(-48,-41,47,28,13,-53,49,100,-53)), true
        ) {
            bridge.setHzThermalGuard(it)
            persistMasterConfigSilent()
            val tempC = try { bridge.getBatteryTempCelsius() } catch (_: Throwable) { 0f }
            val tempTag = if (tempC > 5f) String.format(Locale.US, StrVault.x(8530, byteArrayOf(-80,-51,104,42,-46), byteArrayOf(-72,-7,-49,-100,-105)), tempC) else ""
            showToast(if (it) (StrVault.m(2076365291, byteArrayOf(-22,-83,-44,-127,-43,80,27,53,-88,84,-58,95,112,-120,-83,69,80,-107,-126,-61,58,-113,1,24,100,-120,107,-14,-61,-97,-16,-122,-12,105,-71)) + ((tempTag).toString()) + StrVault.k(163336774, 723661457, byteArrayOf(30,5,88,92,74,69,-77,117,-48,-91,-99,-49,68,40,-70,122,-83,-37,65,-116,-42,-19,-14,-42,-76,-8,94,-16,-27,-64,60,99,-77,95,-16,-12,-38,47,-120,-118,-35,-39,-78,117,119,-9,97,-19,-22,-75,-102,-40,-18,63,-82,-55,52,84,-46))) else StrVault.m(1602740666, byteArrayOf(96,-26,89,-105,-100,-105,16,-123,-40,-43,29,-78,101,44,-60,-79,-122,92,-114,106,26,36,-29,35,-27,-103,109,127,-97,22,54,-111,-69,118,25,83,26,0,-1,32,-59,113,-90,-66,48,-101,-9,102,44,-48,-124,21,-89,58,14,105,115,-15,17,-32,71,15,53,-17,111,26,100,-43,-60,121,61,-27,32,-58,108,34,5,-57,39)))
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

        val protStatusTxt = try {
            JSONObject(bridge.getInjectProtectionStatusJson()).optString(StrVault.k(909599322, 1625130006, byteArrayOf(-104,98,-69,-66,104,81,47)), StrVault.x(63126, byteArrayOf(41,66,-108,-20,-110,-30,9,29,33,-28,-58,-67,-77,101,-79,-120,-81,-50,-45,-48,65,67,58,-63,48,37,86,119,41,41,42,58,-12,-126,87,-2,-104,-56,31,97,46,-73,37,-103,32,38,-18,-31,-109), byteArrayOf(-17,-74,-91,42,-22,17,-107,116,51,-84,23,24,-45,-42,71,22,-20,68,-51,-106,54,41,97,-88,24,-42,-27,22,86,99,-2,-67,16,95,-2,-54,3,-86,117,-43,52,-96,-94,-87,-85,26,-119,-99,-11)))
        } catch (_: Throwable) { StrVault.m(926338280, byteArrayOf(75,-121,-53,85,-83,26,65,98,-89,25,-113,120,-51,-128,-98,120,-72,21,-102,-69,-4,25,28,0,61,-96,73,1,15,-78,-1,-75,27,64,-2,79,35,-21,74,-73,-14,-117,39,-84,-38,124,49,-41,-99,-91,-117,96,-83,-77,16,-101,103,122,110,86,-6,-58,-33,-25,-35,-88,-11,76,-116,86,117,-34,-85,120,-10,-17,-6,-79,-71,40,-100,29,-23,5,100,-80,108,-30,28,-96,-95,-89,110,-26,65,-3,-18,-113)) }
        body.addView(createSyncedToggleRow(
            StrVault.d(42111, byteArrayOf(-31,-62,109,-17,76,-78,-114,-73,-109,45,-57,-26,-28,36,19,-49,-107,44,-15,69,13,-128,63,-69,-14,-89,-119,124,104,100,96,-10,-33,60,-110,16,81,120,97,13,25,-83,-19,114,121,-7,45,52,52,-69,113)),
            protStatusTxt,
            StrVault.x(34576, byteArrayOf(46,17,44,-11), byteArrayOf(55,-61,107,-107,-108)), false
        ) {
            bridge.setStealthOverlayMode(false)
            persistMasterConfigSilent()
            showToast(if (it) StrVault.m(1113391163, byteArrayOf(41,-75,-62,-16,-61,120,39,-125,-4,-96,73,-53,-37,105,125,126,-124,17,116,-123,127,116,44,-110,91,-75,-30,53,23,-94,-115,-44,-24,105,71,2,59,-2,-41,-57,91,-128,-75,-84,121,43,126,19,125,-70,55,9,117,114,-83,-33,56,-11,-11,36,120,-79,48,116,98,-42,93,44,-104,63,-56,-77,-97,95,86,-113,-36,-66,74,120,-54,-7,-32,-85,-30,-99,-98,-112,41,54,117,107,-88,43,115,112,-95,-113,-68,37,-48,63,-78,-3,1,64,14,47,45,-96,-89,-18,-92,-97,105,-41,-102,51,-6,40)) else StrVault.k(1038261741, 1013233673, byteArrayOf(110,101,-1,-91,-72,-2,-1,127,3,-60,-16,94,-100,88,61,35,-117,-111,85,-23,-60,-49,65,-7,11,-83,-27,-39,57,-44,101,-91,-25,-111,-36,-10,-94,-80,102,36,-110,-71,-84,89,-83,-103,19,96,94,-47,-33,-117,87,-112,-126,-29,89,-22,-70,21,70,-74,-117,-101,40,-33)))
        })
    }

    // =========================================================================
    // TAB 0: #tabSens (ГЛАВНОЕ — ALL 5 ACCORDIONS 1:1 FROM index.html!)
    // =========================================================================
    private fun buildSensTab(): LinearLayout {
        val col = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }

        // Uiverse 3D Emerald Glass Hub Card
        val hub = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            applyGlass(this, GlassKind.SURFACE, 26, 1.05f)
        }
        hub.addView(TextView(activity).apply {
            text = "TELEPORT PRO"
            setTextColor(Color.WHITE)
            textSize = 18f
            letterSpacing = 0.04f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        hub.addView(TextView(activity).apply {
            text = "СЕНСА И ДВИЖОК"
            setTextColor(theme().accentBright)
            textSize = 10f
            letterSpacing = 0.14f
            typeface = Typeface.create(monoFont(), Typeface.BOLD)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(2)
            bottomMargin = dp(12)
        })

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
            text = StrVault.x(41002, byteArrayOf(-64,62,22,-40,-2,-47,-101,-54), byteArrayOf(106,75,109,2,43,-84,24,16,64))
            setTextColor(Color.WHITE)
            textSize = 15f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
        })
        val stWord = TextView(activity).apply {
            text = StrVault.d(26976, byteArrayOf(-41,27,-107,-52,-86,34,60,78,-84,100,105,-14,82,-66,26,89))
            setTextColor(Color.parseColor(StrVault.m(1322212667, byteArrayOf(36,-63,-33,-99,-106,44,-20))))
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
            tag = StrVault.k(601246913, 841040502, byteArrayOf(34,-27,46,36,-10,-15,52,17,38))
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

        col.addView(registerMovableCard(StrVault.k(1195736105, 1160244838, byteArrayOf(62,-59,1,94,60,45,-116,-66,102,123,104,77,-109,64,27)), StrVault.m(2051985885, byteArrayOf(-15,-126,49,-82,1,22,-6,-28,85,16,94,63,20,-85,30,3,48,68,49,102,-124)), hub), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(6) })

        // v350: global auto-apply active — manual save-all bar removed

        // Accordion 1: #accSensPresets (open by default) + Export/Import Native Cipher buttons
        col.addView(registerMovableCard(StrVault.k(484684060, 1574814087, byteArrayOf(-11,86,-14,-9,65,-112,107,119,102,-47,-128,-117,-28,-33,-5,-128)), StrVault.d(10594, byteArrayOf(62,84,120,-26,-23,110,94,-17,115,53,31,22,41,24,-93,7,-3,-86,-21,124,-33,-17,-81,90,-3,61,55,-7,10)), createSpringAccordion(
            prefKey = StrVault.x(34204, byteArrayOf(-88,64,-127,-8,20,-77,80), byteArrayOf(-79,-70,-20,26,-109,-30,61)),
            iconGlyph = StrVault.m(1247879839, byteArrayOf(-29,8,-46)),
            title = StrVault.d(27198, byteArrayOf(-20,-124,85,88,-21,113,-55,-116,72,-105,-91,-123,-57,56,22,97,-88,-62,49,118,54,-103,72,-119,14,73,90,-96,-126,-64,113,-121,60,-124,-57,-79,-7,69,11,102,-28,64,58,111,31,-46,-30,-87,-122,-41,-24,-50,52,37,4,-47,-116,26,-58,36)),
            subtitle = StrVault.d(27235, byteArrayOf(16,-15,-90,84,56,-68,-9,41,-70,-45,-73,3,105,-74,-127,-127,-96,-41,-2,-125,66,-1,91,56,-103,-72,118,33,-88,17,-108,-113,71,18,107,33,71,-121,55,69,-125,-11,23,94,-74,-106,-92,-102,-14,34,-60,80,-96,-31,89,-40,-69,107,77,-111,68,-8,-121,68,-11,52,32,-98,-53,102,-26,72,-124,-74,-120,-65,14,122,-26,-30,112,-115,108,26,43,87,19,-53,113,45,-119,-80,88,37,-114,73,9,109,-106,1,-18,-10,73,-9,-24,-63,61)),
            badgeText = StrVault.k(2116261188, 1765938282, byteArrayOf(31,75,-73,97,-109,-127,125,39,33,19,23,-95)),
            defaultOpen = true
        ) { body ->
            body.addView(createSyncedToggleRow(
                "Демон · Куски",
                "Куски 1:1 (телепорт на флике без ускорения) · выкл на iOS",
                "tp_chunk_daemon_ui",
                hasUserSelectedPreset && isMainTeleportOn && chunkDaemonEnabled && !isIosPresetId(currentPresetId),
                beforeToggle = { next ->
                    if (!hasUserSelectedPreset || !isMainTeleportOn) {
                        setSyncedToggleProgrammatic("tp_chunk_daemon_ui", false)
                        showSelectConfigFirstModal(false)
                        false
                    } else if (next && isIosPresetId(currentPresetId)) {
                        setSyncedToggleProgrammatic("tp_chunk_daemon_ui", false)
                        showSelectConfigFirstModal(true)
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
                    com.teleport.so2.p0.TeleportEngine.setChunkDaemonEnabled(on)
                }
                showToast(if (on) "Демон кусков включён (работает только в Standoff 2)" else "Демон кусков выключен")
            }, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) })

            if (!prefs.getBoolean("v352_chunk_def50", false)) {
                chunkPowerPct = 50
                prefs.edit().putBoolean("v352_chunk_def50", true).putInt("tp_chunk_power_pref", 50).apply()
                com.teleport.so2.p0.TeleportEngine.setChunkPowerPct(50)
            }
            sliderValues["tp_chunk_power"] = chunkPowerPct
            val powerRow = createProSliderRow(
                "tp_chunk_power",
                "Мощность кусков",
                10, 100, 5,
                "Размер куска 1:1 на флике · без ускорения сенсы",
                { "$it%" }
            ) {
                if (!hasUserSelectedPreset || !isMainTeleportOn || isIosPresetId(currentPresetId)) {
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
            powerRow.setOnClickListener {
                if (!hasUserSelectedPreset || !isMainTeleportOn) showSelectConfigFirstModal(false)
                else if (isIosPresetId(currentPresetId)) showSelectConfigFirstModal(true)
            }
            sliderBindings["tp_chunk_power"]?.seekBar?.setOnTouchListener { _, ev ->
                if (!hasUserSelectedPreset || !isMainTeleportOn || isIosPresetId(currentPresetId)) {
                    if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
                        showSelectConfigFirstModal(hasUserSelectedPreset && isMainTeleportOn && isIosPresetId(currentPresetId))
                    }
                    true
                } else {
                    false
                }
            }
            body.addView(powerRow, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) })

            val container = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                clipChildren = false
                clipToPadding = false
            }
            profileCardsContainer = container
            populateProfileCards(container, loadMergedProfiles())
            body.addView(container)
        }), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) })

        // Accordion 2: #accSensSliders — Full 14-Slider Manual Config Creator & Editor
        col.addView(registerMovableCard(StrVault.d(57399, byteArrayOf(-79,70,-107,-118,104,-62,111,-9,44,-60,-31,-40,40,104,-102,25)), StrVault.k(1340999174, 222865285, byteArrayOf(81,-20,-73,55,111,55,-31,42,-116,-62,-41,82,57,-14,13,-77,-35,-117,113,-10,31,125,-108,-49,-36,3,-50)), createSpringAccordion(
            prefKey = StrVault.x(61903, byteArrayOf(15,105,22,-41,92,-105,90), byteArrayOf(-85,101,-128,21,-119,83,-76)),
            iconGlyph = StrVault.m(762694592, byteArrayOf(-122,-117,24,-22)),
            title = StrVault.k(1821388209, 253845044, byteArrayOf(61,-124,-39,-74,62,103,60,-105,36,-127,2,-36,-5,-68,-102,5,-1,-124,81,17,6,83,-95,98,1,-64,-50,123,-95,90,-48,1,70,-64,-62,-59,27,-33,-117,-48,32,18,45,-56,-95,-52,-75,83,22,16,95,64,111,-115,123,119)),
            subtitle = StrVault.x(49362, byteArrayOf(61,-95,-83,-2,95,105,67,28,-86,11,-109,-99,122,-115,82,47,33,106,-15,99,105,40,54,-108,-31,-113,23,28,2,-126,-50,70,-70,-126,9,-48,17,-90,122,-78,122,-64,88,65,40,-50,118,-21,1,-81,1,-2,53,116,94), byteArrayOf(-125,39,64,-30,-126,56,-1,88,-38,39,-47,-21,101,16,-24,-106,55,-60,31,12,56,-117,-54,-76,-63,-101,-82,-120,92,75,-104,115,13,-27,106,110,113,52,84,-33,27,-107,-80,-6,-41,-85,44,47,127,80,63,92,-45,67,-123)),
            badgeText = shortProfileLabel(currentPresetId),
            defaultOpen = true,
            onBadgeCreated = { activeConfigEditorBadge = it },
            onExpandControllerReady = { opener -> openCustomAccordionAction = opener }
        ) { body ->
            val fmtDec2: (Int) -> String = { String.format(Locale.US, StrVault.m(946548270, byteArrayOf(78,83,115,77)), it / 100.0) }
            val fmtInt: (Int) -> String = { ((it).toString()) }
            val fmtPct: (Int) -> String = { (((it).toString()) + "%") }
            val fmtMs: (Int) -> String = { (((it).toString()) + StrVault.k(851876209, 1769370809, byteArrayOf(104,112))) }
            val fmtDeg: (Int) -> String = { (((it).toString()) + StrVault.d(33699, byteArrayOf(106,113))) }

            val activeHeader = TextView(activity).apply {
                text = (StrVault.d(30440, byteArrayOf(76,-110,52,69,-118,-4,40,27,30,-21,48,31,9,-73,37,-126,84,-76,-90,-11,-20,5,-35,119,-113,65,59,-1,-8,35,120)) + ((shortProfileLabel(currentPresetId)).toString()) + StrVault.x(15869, byteArrayOf(93,17,4,-100,88,-98,54,47,-125,69,121,-110,-65,21,-99,-97,100,58,-91,3,114,70,-62,-39,83,-76,109,-128,-38,50,68,20), byteArrayOf(42,-39,67,101,-68,-86,7,-67,-107,85,38,-15,71,55,33,29,94,-80,66,-69,-89,-92,101,-103,-4,-112,-100,110,47,-112,49,-86)))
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

            body.addView(createSectionEyebrow(StrVault.k(1206239073, 1469749571, byteArrayOf(43,28,33,73,110,-115,-120,104,-110,96,101,-10,-27,-84,47,118,-79,7,-61,13,-62,10,-77,-89,-34,-114,-113,-112,124,-94,-52,5,-60,-77,-92,53,114,-61,-58,119,82,-85,-118,-116,-19))))

            body.addView(createProSliderRow(
                StrVault.x(28788, byteArrayOf(-116,-6,74,34,-72), byteArrayOf(-87,98,75,-113,-60)), StrVault.m(1669227648, byteArrayOf(116,16,-122,84,127,-106,-28,-42,-46,-66,-105,118,-24,-76,118,-19,-7,-105,83,20,-43,90,-83,-26,-34,119,66)), 50, 250, 1,
                StrVault.k(91509286, 70639612, byteArrayOf(-112,-105,-22,1,103,-81,-88,0,-61,42,47,-4,4,1,-17,-26,31,19,-3,66,6,75,-105,87,102,5,-83,-62,-23,-108,43,124,-61,-61,74,83,46,-12,-22,-22,-12,-47,-85,54,24,17,-107,3,61,107,-73,-121,-10,-127,4,46,127,24,-73,94,-47,-26,-50,122,-110,127,6,-38,80,23,-117,-33,29,29,70,-62,93,-55,-81,-88,122,-31,-51,86,-81,-8,-8,23,83,-127,115,-111,45,9,100,120,81,91,-58,-63,58,28,-18,-85,-109,-101,6,55,5,63,29,-45,72,-105,-74,-31,-52,-4,99,15,-4,79)),
                fmtDec2
            ) { markConfigEditorDirty() },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            body.addView(createProSliderRow(
                StrVault.x(43881, byteArrayOf(-37,-97,43,94,-58,-60), byteArrayOf(-97,117,-66,64,94,-66)), StrVault.m(563854575, byteArrayOf(-71,36,59,-122,95,56,-118,40,-79,43,66,-118,76,-13,-101,92,92,-103,-27,12,-60,22,-120,14,-119,122,99,-52,10,95,-13,-89,41,-12,-9,74,90,-114,-27,-74,-64,63,19)), 70, 150, 1,
                StrVault.k(1129348556, 1148877091, byteArrayOf(-59,15,-67,6,54,5,-54,-70,-9,-128,-20,96,106,30,-117,-52,69,-41,32,-60,115,-49,-33,-79,-31,-71,80,100,-44,-68,80,20,121,103,-15,16,-47,-74,-103,4,-87,61,82,115,-110,-110,-50,-45,-5,-91,80,-101,30,62,58,-51,73,-88,118,69,-95,30,-52,5,112,-60,10,-125,-75,-57,115,-109,127,118,86,-8,-37,19,-96,-18,-104,-126,-38,-63,72,126,-95,31,101,1,55,-20,69,-18,-35,89,97,-51,93,-64,6,-14,1,47,97,27,114,72,-107,-26,96,-109,-79,-64,-73,-117,-119)),
                fmtDec2
            ) { markConfigEditorDirty() },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            body.addView(createProSliderRow(
                StrVault.x(42865, byteArrayOf(-47,-100,-83,109,64,5), byteArrayOf(48,66,6,60,84,82)), StrVault.m(470077837, byteArrayOf(-107,84,-111,-63,-30,-78,52,-113,-110,80,80,23,11,-76,-102,-100,67,-35,-78,-2,-76,40,-93,-12,52,110,38,67,58,67,99,49,-103,69,95,-38,-41,-115,39)), 70, 150, 1,
                StrVault.k(1996834684, 1141177294, byteArrayOf(80,-59,-115,69,-114,-75,-20,116,-128,77,-66,-26,25,-53,-13,55,-15,-70,-88,5,-37,-124,102,118,-37,0,70,-71,-108,-122,-36,-97,105,110,-91,90,123,46,-85,25,13,1,-103,-111,-34,70,74,-91,-32,-92,-49,-54,-65,105,2,1,-126,23,58,-57,-13,81,-126,-124,-98,-72,-91,65,31,90,95,15,101,-85,108,58,38,-44,101,32,-59,-91,-121,85,14,16,106,35,-20,-120,18,-107,114,-90,-91,-16,-113,26,3,14,-9,42,-11,-20,79,-28,-61,-28,-70,54,21,-6,-73,33,35,76,10,-119,125,68,-61,-50,-109,-77,-25,-26,-13,21,-22,-111,-80)),
                fmtDec2
            ) { markConfigEditorDirty() },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            body.addView(createProSliderRow(
                StrVault.x(63552, byteArrayOf(-46,27,-19,77,124), byteArrayOf(-45,-93,92,-24,123,-122)), StrVault.m(1500452166, byteArrayOf(74,8,105,-40,-65,-98,94,19,-68,43)), 0, 60, 1,
                StrVault.k(1683902793, 199660731, byteArrayOf(-108,69,-11,-14,42,-59,86,108,-24,60,-55,103,126,91,-61,62,77,-48,-107,-36,30,114,-99,122,-94,-103,-126,-61,26,-90,8,-67,10,10,116,-63,-120,106,-9,36,-19,-12,-1,26,48,-53,54,-29,-1,84,30,-73,120,-101,119,-24,-65,-104,-112,94,-12,-40,69,125,46,47,-45,-8,-73,73,-54,-67,-105,30,-31,-27,103,88,126,86,18,-14,-20,5,21,113,-128,-116,-112,108,-112,96,123,23,-54,40,-128,-25,-16,-77,6,6,50,-21,-58)),
                fmtInt
            ) { markConfigEditorDirty() },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            body.addView(createProSliderRow(
                StrVault.x(54784, byteArrayOf(-27,-122,-72,-21,15,-116), byteArrayOf(124,90,114,-62,-84,83,-25)), StrVault.m(609270803, byteArrayOf(-4,-67,11,102,18,1,-43,56,-55,-80,-87,-71,40,77,30,-14,15,-113,-25,-52,-120,15,-49,-34,105,35,-27,40,-20,-13,126,-28,-90,-35,-60,6,-17,120,15,76,-105)), 0, 5, 1,
                StrVault.k(1412205562, 352494638, byteArrayOf(58,-59,-94,-6,95,23,125,-90,60,-112,-103,97,-124,6,120,-104,36,45,125,-107,29,-73,98,108,-45,-20,111,2,71,112,29,-125,62,-66,-69,36,-107,88,102,24,-118,74,103,56,-46,-22,0,118,65,-69,-25,76,75,56,14,46,-123,-77,-38,-46,-3,-85,29,23,-3,-78,33,28,51,-24,-115,4,-40,-84,-71,-32,112,-89,99,-87,3,21,-82,53,105,118,114,25,25,-120,97,109,-106,-84,14,3,107,-52,94,23,-122,93,126,104,116,-72,45,-120,-36,-30,78,49,-15,9,-59,78)),
                fmtInt
            ) { markConfigEditorDirty() },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

            body.addView(createSectionEyebrow(StrVault.x(29535, byteArrayOf(-101,94,23,-49,9,-2,116,-36,1,-75,-53,-23,58,-98,-14,63,107,-88,6,-113,1,-34,32), byteArrayOf(-65,26,70,29,12,22,-110,-127,-43,42,110,93,-126,14,-10,-121,-98,52,-123,-22,-69,-48,-31))))

            body.addView(createProSliderRow(
                StrVault.m(585161233, byteArrayOf(125,-45,6,107,-94,-126,46,-11,-83,95,79,87,96)), StrVault.k(605844561, 882797879, byteArrayOf(31,-21,88,17,-96,6,-64,21,7,-91,9,82,-109,-28,122,-17,75,-77)), 0, 60, 1,
                StrVault.x(17417, byteArrayOf(43,-28,17,78,-91,-59,125,11,51,-113,5,27,-13,39,-39,110,91,-56,-53,112,37,84,-74,121,-11,111,-119,-63,-64,30,-62,-77,-3,3,-74,-64,28,17,-108,-4,-44,82,-107,44,84,68,31,99,25,112,99,10,70,-100,-85,-87,-126,-63,69,42,-92), byteArrayOf(-9,14,-103,104,-73,78,67,-3,-126,-110,116,-61,34,51,-112,-20,-71,-103,96,-19,-94,123,91,-103,-128,34,-18,9,14,60,-121,-24,66,-118,47,66,83,-86,100,-34,66,83,114,85,29,-51,67,116,108,99,-76,-85,38,61,-83,-115,97,-53,-8,41,-32,126)),
                fmtPct
            ) { markConfigEditorDirty() },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            body.addView(createProSliderRow(
                StrVault.m(39255151, byteArrayOf(123,54,72,-5,123,-108,2,-76,-12,89,-117,-100,90,72,18,-28)), StrVault.k(1739472784, 520350606, byteArrayOf(45,9,-110,66,33,-1,69,-104,-42,50,-60,30,-128,-55,-59,60,-47,-69,92,-96,-32,50,-18,-95,-3,120,100,66,-6,-35,70,-121,28,50,-125,-96,31,-119,123,-122)), 0, 400, 5,
                StrVault.x(56666, byteArrayOf(122,-6,-93,101,26,91,-91,-107,112,10,120,102,15,25,122,-34,-96,-78,26,-96,-25,7,-30,74,-48,-63,-97,80,54,48,80,-82,99,-126,20,59,70,105,-101,-69,-111,49,-47,-55,-98,107,93,-84,40,-128,20,14,4,18,47,16,116,-14,122,-65,38,107,18,47), byteArrayOf(105,-2,125,90,-70,-60,-52,-117,93,39,-116,-45,71,-88,-12,34,-18,-3,71,33,107,75,95,-35,56,64,-100,-125,-26,83,-51,94,-77,2,-63,-37,6,-112,-79,98,98,23,96,-52,23,-91,-74,4,115,33,43,125,73,-91,-82,-10,-104,-119,76,114,-9,96,25,126,24)),
                fmtDec2
            ) { markConfigEditorDirty() },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            body.addView(createProSliderRow(
                StrVault.m(93931289, byteArrayOf(29,29,65,-2,-23,-55,121,7,116,-115,101,-109,98,-38,-11,-16,-22)), StrVault.k(1507258175, 1584397227, byteArrayOf(44,-61,-103,74,117,78,80,-10,102,126,26,40,-61,113,-118,67,-5,-23,-17,-31,24,-13,25,-6,-126,126,19,78,-124,-103,64,-109,-28,-106,6,35,118,-113,-64,-65,85)), 0, 60, 1,
                StrVault.x(29487, byteArrayOf(-93,-39,-64,79,-90,-63,11,-127,-79,-73,-113,38,-115,100,-38,-95,28,61,61,-114,-5,57,-60,-40,-114,-36,-76,-98,1,103,-43,52,42,-124,-42,10,-106,123,56,7,34,49,110,83,-111,84,-84,106,-121,-40,116,-8,-94,-45,64,47), byteArrayOf(-117,91,16,52,-25,42,31,-69,-32,-127,123,-17,66,45,26,-58,39,40,-82,-18,3,28,-63,34,83,-82,-43,18,-66,30,5,-42,11,-76,105,78,-95,-13,100,-50,21,-118,60,2,-89,-46,25,90,-127,77,-56,-99,-97,33,18,49)),
                fmtDec2
            ) { markConfigEditorDirty() },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            body.addView(createProSliderRow(
                StrVault.m(428928491, byteArrayOf(70,-43,-87,-22,14,19,-28,122,72,-104,30,-8,81,117,-21)), StrVault.k(224821553, 1740428611, byteArrayOf(-6,-21,-105,-108,31,58,60,106,123,124,-121,93,-67,-99,7,-49,-5,-79,119,-16,8,-94,-78,-14,-114,93,47,101,-87,-118,111,21,-69,-59,-89,-70,22,21,-70,48,-56,-43,-118)), 0, 30, 1,
                StrVault.x(33601, byteArrayOf(-20,33,-83,-12,-37,9,-104,-114,-47,-104,-116,38,31,43,-110,18,7,100,-87,-108,-6,-84,6,-60,-101,37,-51,82,120,127,72,-40,109,-11,-3,-124,3,-4,100,-114,-13,-92,-106,97,-24,-40,102,34,-110,17,71,-105,81,-96,-10,-19,102), byteArrayOf(-9,127,-55,9,99,-49,89,88,53,122,-127,123,-4,82,23,110,34,-85,28,100,-38,-23,108,14,46,-98,-30,-59,-47,-109,-43,22,-97,25,85,-60,69,-14,59,-73,109,43,-104,-53,-69,-37,15,-49,-7,116,88,42,127,109,-118,-21,97,-116)),
                fmtMs
            ) { markConfigEditorDirty() },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

            body.addView(createProSliderRow(
                StrVault.m(977888627, byteArrayOf(-63,-30,-106,-60,112,90,16,-93,109,20,72,-61,55,21,27,-85,83,-56)), StrVault.k(515097557, 1889559629, byteArrayOf(-106,99,-16,-31,-116,-93,-121,-109,-17,-67,93,-102,96,29,-71,26,106,91,90,-114,49,3,12,105,-20,-12,64,56,30,14,-40,4,-106,-61,-46)), 0, 90, 1,
                StrVault.x(6496, byteArrayOf(5,-12,-18,-39,125,53,77,-8,-61,-124,125,-39,-7,26,-71,111,103,4,-31,24,121,-91,-122,49,-9,-19,-25,-25,-123,-123,122,-104,-53,-22,108,-120,21,-125,39,39,-79,-125,54,-117,-119,-88,-96,107,-1,62,-47,-44,106,36,-122,116,87,88,-6,-67,-43,-55,-95,-118,55,35,22,94,-84,65,116,28,77,44,54,54,93,-19,10,118,-106,-111,-98,-126,111,-94,68,-51,-74,69,-97,-47,-120,-1,112,111,-68,-69,40,44,-42,-9,-46,67,-76,11,19,-44,127,-73,-75,98,-59,88,-114,118,57,22,104,-61,-1,-37,-126), byteArrayOf(-117,-4,-7,-33,-22,101,-51,-67,-110,-106,-74,-122,-34,-66,88,44,-79,-107,-81,-7,-45,-59,-34,48,38,40,73,89,-82,-79,3,-33,-80,17,-77,-94,-115,-99,-26,69,-65,-104,-117,71,-82,92,-13,90,99,19,-58,-64,-109,22,-58,88,28,123,13,33,-9,-120,-119,35,-79,-89,118,-93,102,47,-34,-107,93,-122,25,45,18,60,115,-85,77,-14,-123,-102,-108,-12,13,75,12,-92,-41,-111,-122,32,-82,41,-78,-47,-37,-126,-43,113,-51,115,-25,-94,-60,-4,-4,-13,-67,-21,42,-85,9,66,-67,-122,108,59,58,-121,-20)),
                fmtPct
            ) { markConfigEditorDirty() },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

            body.addView(createSectionEyebrow(StrVault.m(1754953809, byteArrayOf(64,-124,55,4,25,52,123,-10,123,97,-120,-89,-24,105,-101,118,110,54,-65,-60,-40,-57,-111,16,53,62,-48,-70,-10,-84,126,-20,-109,92,-111,-88,-121,121,-105,29,-44,91,-33,46))))

            body.addView(createProSliderRow(
                StrVault.k(1170008132, 871818811, byteArrayOf(-12,120,-72,-82,-109,-27,-108,108)), StrVault.x(20628, byteArrayOf(-37,58,-60,-99,44,123,-41,-19,-5,-8,27,-115,-107,120), byteArrayOf(22,-87,-21,-3,15,-84,30,82,125,44,-75,111,-78,21)), 0, 200, 5,
                StrVault.m(1108211106, byteArrayOf(84,36,20,31,38,-42,22,-120,31,-32,26,22,-126,34,-95,-78,81,-9,-7,106,106,21,2,-113,5,-58,108,91,-121,92,-9,-33,-51,46,118,-74,91,85,64,-89,-90,2,-120,85,-22,-57,-56,-118,48,121,17,78,-35,48,32,-71,-7,109,-73,-89,-32,40,102,20,80,101,125,91,-102,71,101,-33,-42,-6,-64,-63,-4,-120,56,31,105,66,-128,40,114,-82,20,-117,104,91,114,106,116,76,-32,114,-36,70,51,-2,109,119,125,8,85,54,54,68,-15,51,-37,-83,99,-46,-77,-119,-66,36,23,1,42,74,110,-125,110,-26)),
                fmtDec2
            ) { markConfigEditorDirty() },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            body.addView(createProSliderRow(
                StrVault.k(2009251108, 1746310203, byteArrayOf(36,27,-6,-47,-95,-37,-57,22)), StrVault.x(25017, byteArrayOf(-31,-25,106,-75,112,-60,105,-121,127,-75,-71,18,73,-73,-116,-11,-73,-115,-119,-5), byteArrayOf(23,-32,-76,-44,-96,-50,33,-104,-82,62,78,15,-54,110,32,104,-19,69,-15,-1,-5)), 0, 5, 1,
                StrVault.m(1724223680, byteArrayOf(-104,72,-29,-76,0,-63,-69,111,-80,86,18,-100,-89,50,-10,-37,84,121,-117,84,110,123,-87,20,-56,9,-17,-39,-72,52,-90,-58,127,-125,-117,-19,-85,20,-120,91,68,87,-10,-73,-75,2,46,94,-75,-96,-47,45,100,-16,-97,-96,-88,-12,116,-60,58,58,-121,-59,-110,-81,-121,-124,-95,-112,-94,-50,40,-25,-50,45,-77,-113,-82,73,104,-94,-101,-57,3,-42,14,-80,93,27,-72,-80,26,60,8,-110,82,8,24,46,-7,-120,102,-83,126,80,124,-45,10,50,-58,72,-25,4,-80,121,-93)),
                fmtInt
            ) { markConfigEditorDirty() },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            body.addView(createProSliderRow(
                StrVault.k(1853872581, 1123008845, byteArrayOf(103,-18,-125,34,17,-36,17,16,111,-126)), StrVault.x(2501, byteArrayOf(-21,-67,-72,-30,94,-26,35,76,-95,-11,-107,-83,-88,-57,116,-3), byteArrayOf(105,-123,-115,-25,-16,35,60,-7,-80,3,56,99,-39,-14,25,-26)), 0, 15, 1,
                StrVault.m(599500680, byteArrayOf(-36,26,-87,-66,-115,-2,-92,22,96,21,-3,114,-93,-107,-106,22,38,69,29,-32,81,-126,75,-5,41,-92,43,75,-62,-35,-24,-91,-46,98,-104,30,-44,7,118,73,123,8,2,101,-33,36,-98,-91,89,-95,30,-29,44,61,-84,-127,-111,10,-96,-113,-117,5,-5,-27,55,105,97,76,73,-46,-96,99,3,97,-62,43,71,-105,-86,-34,-86,-44,27,-127,-36,-36,-48,122,-54,-119,101,-13,-85,15,35,111,-41,92,-73,79,71,127,-90,-38,-128,-65,49,41,21,-48,107,-20,-48,-74)),
                fmtDeg
            ) { markConfigEditorDirty() },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            body.addView(createProSliderRow(
                StrVault.k(1302199535, 226633043, byteArrayOf(-72,-25,-119,62,23,1,-76,-68,-70,-78,4,-69,-118,-56,63,33)), StrVault.x(22633, byteArrayOf(21,29,79,-18,70,-83,-86,109,-21,-41,92,-26,-106,73,-13,90,-91,50,-96,-72,-71), byteArrayOf(26,-118,30,-57,-90,44,-54,66,-36,91,31,-43,121,-98,-98,-70,52,-7,-110,12,103,10)), 0, 55, 1,
                StrVault.m(824871951, byteArrayOf(-105,-112,19,-67,33,-103,-38,72,-12,-117,-61,-6,35,28,69,35,87,-24,5,-117,107,15,-77,4,76,-15,-4,120,-9,121,4,-75,-96,-104,-119,26,-57,-91,18,70,78,27,-117,-52,12,85,-76,-48,73,77,-64,-3,-47,103,53,-26,39,-5,-3,59,122,-75,15,-127,108,56,9,-32,-96,-23,-77,74,-115,77,-58,37,-44,89,-107,27,41,-86,-43,103,-107,-48,16,-47,94,48,-50,-99,-37,81,-42,-29,-93,-78,106,107,-126,127,4,52,80,-33,-125,-21,-126,60,-86,9,-76,-101,95,12)),
                fmtDec2
            ) { markConfigEditorDirty() },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

            body.addView(createSyncedToggleRow(
                StrVault.k(2082867443, 242905338, byteArrayOf(30,-72,-78,10,-102,20,88,-112,-35,72,87,-20,-73,68,39,28,67,111,-91,109,-38,-15,-67,66,68,105,-6,-93,-125,-128,-14,-51,-26,-73,-89,123,-45,-10,69,53,-34,-86,-124,75,73,19)),
                StrVault.x(57041, byteArrayOf(10,69,-87,-80,-79,-31,-57,47,-25,-39,110,-16,115,119,33,127,17,124,12,-22,-27,12,111,-64,17,-119,35,-124,37,-29,-72,17,124,-116,-74,74,-126,-58,95,-1,58,-84,15,56,-103,77,118,5,16,78,-35,79,-13,-98,71,21,-77,30,81,53,-34), byteArrayOf(113,-111,-5,104,-39,-49,118,118,-95,104,-121,-57,49,-44,-73,120,68,-93,59,96,-114,-32,-90,-13,116,-26,112,-50,43,-122,19,-57,-2,-22,-3,-5,-58,-38,-24,89,-93,0,-38,48,-41,80,50,90,-62,-29,-98,-80,55,74,-5,-119,-104,-56,42,7,97,87)),
                StrVault.m(1642228174, byteArrayOf(-60,32,47,29,-64,-46,98,-95,83,-95)), prefs.getBoolean(StrVault.k(719482785, 1763243663, byteArrayOf(-104,108,-21,87,24,17,97,97,-42,24)), true)
            ) { markConfigEditorDirty() },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            body.addView(createSyncedToggleRow(
                StrVault.x(10209, byteArrayOf(-18,-108,-128,101,86,-50,-18,-11,-29,87,-7,-64,100,17,-28,-36,-3,-43,87,17,-21,8,-128), byteArrayOf(-98,-110,86,-103,56,8,-2,120,127,43,-57,-59,-16,-71,-93,53,-16,-119,21,-20,7,43,-48)),
                StrVault.m(2096543825, byteArrayOf(-13,104,17,29,-10,-28,-10,104,99,-37,-59,-79,91,74,105,6,-5,-100,45,-39,-124,83,113,-60,10,-113,6,90,-103,-61,-24,-94,-105,118,38,26,-82,-51,53,47,-66,-23,75,-93,126,127,-21,44,54,-105,60,60,127,-10,62,80,80,111,95,0,-84,125,33,-35,35,-98,-39,65,-49,-49,25,1,-62,26,21,78,-4,50,73,-49,-28,-65,-12,-23,-42,56,-86,-109,-112,50,-20,71,48,8,106,34,67,19,71,29,-52,-57,-24,44,70,58,117,101,25,-35,-102,113,-34)),
                StrVault.k(537505275, 728866595, byteArrayOf(-111,-30,126,-77,-43,2,33,115,-54,-59,-27,-116,-78,-17,-44,-59,-68,-126,-19,-13)), prefs.getBoolean(StrVault.x(38170, byteArrayOf(34,99,-108,-10,39,14,-120,-23,117,-125), byteArrayOf(-30,116,-77,-115,18,-125,127,62,96,6)), true)
            ) { markConfigEditorDirty() },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12) })

            fun makeCompactEditorBtn(lbl: String, kind: GlassKind, onTap: () -> Unit): TextView = TextView(activity).apply {
                text = lbl
                setTextColor(Color.WHITE)
                textSize = 11.5f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                minimumHeight = dp(36)
                setPadding(dp(10), dp(8), dp(10), dp(8))
                applyGlass(this, kind, 14, 1f)
                setOnClickListener { onTap() }
                attachSpringPress(this, 0.95f)
            }

            // Row 1 (compact): Apply + Save as Custom
            val edRow1 = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            val applyCfgBtn = makeCompactEditorBtn(StrVault.m(1516688506, byteArrayOf(-65,-62,95,-67,60,39,110,22,113,-12,22,-121,115,-116,43,42,108,118,21,64,46,80)), GlassKind.ACTIVE) {
                applyCurrentEditorConfigNow()
            }
            configEditorApplyBtn = applyCfgBtn
            applyCfgBtn.visibility = View.GONE
            edRow1.addView(applyCfgBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0f))
            edRow1.addView(makeCompactEditorBtn(StrVault.k(1205765176, 1697690456, byteArrayOf(15,-121,74,93,-122,-103,-78,1,-104,30,115,-121,0,36,84,-89,115,-40,-10,-26,63,65,-38,-74,80,63,-118,-17,-59,54,107)), GlassKind.ACTIVE) {
                saveAsCustomUserConfigNow()
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            body.addView(edRow1, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) })
            refreshConfigEditorApplyVisuals()

            // Row 2 (compact): Export (ONLY here!) + Reset
            val edRow2 = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            edRow2.addView(makeCompactEditorBtn(StrVault.x(13543, byteArrayOf(-60,112,75,-46,104,123,55,-111,-122), byteArrayOf(-122,9,34,-31,-44,-56,-60,120,60,-83)), GlassKind.BTN_DARK) {
                if (hasPendingConfigChanges) {
                    saveCurrentEditorTuningForProfile(currentPresetId)
                    hasPendingConfigChanges = false
                    refreshConfigEditorApplyVisuals()
                }
                openConfigExportModal(currentPresetId)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) })
            edRow2.addView(makeCompactEditorBtn(StrVault.m(1688592887, byteArrayOf(81,-60,59,48,52,54,40,0,-100,-9,-20,87,27,-5,75,-127,-60,-122,-45,40)), GlassKind.BTN_DARK) {
                resetActiveProfileToDefaults()
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            body.addView(edRow2, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) })

            // Row 3 (compact): Screen Calibration + Touch Test
            val toolsRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            toolsRow.addView(makeCompactEditorBtn(StrVault.m(1765819701, byteArrayOf(-48,-108,20,57,-13,-19,76,10,-105,38,76,-76,-6,-102,25,-108,104,-41,115,46,110,110,121,-90,3)), GlassKind.BTN_DARK) { openScreenCalibOverlay() },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) })
            toolsRow.addView(makeCompactEditorBtn(StrVault.d(23011, byteArrayOf(-12,-114,-58,73,63,27,-17,-37,67,63,21,-29,109,48,-128,47,43,-127,-38,-32,83,-49)), GlassKind.BTN_DARK) { openTouchTestOverlay() },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            body.addView(toolsRow)
        }), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) })

        // Accordion 3: #accSensShelf (Другие конфиги и Полка сборок)
        col.addView(registerMovableCard(StrVault.k(1171403343, 796381816, byteArrayOf(106,-50,-72,-12,22,-45,-85,54,77,-92,-107,7,79,-50)), StrVault.d(61512, byteArrayOf(102,-18,-5,8,75,-65,41,67,-100,-15,126,43,113,2,123,-91,-124,38,31,-124,16,-46,126)), createSpringAccordion(
            prefKey = StrVault.x(7694, byteArrayOf(44,-6,-82,123,-114,-20), byteArrayOf(-46,83,-55,96,95,-57)),
            iconGlyph = StrVault.m(605745274, byteArrayOf(66,65,39,-117)),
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
                text = StrVault.k(1345815022, 531671374, byteArrayOf(117,-105,25,-1))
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
            savedRow.addView(createCircleIconBtn(StrVault.m(1374117228, byteArrayOf(118,-108,102))) { loadSavedMasterConfig(silent = false) },
                LinearLayout.LayoutParams(dp(40), dp(40)).apply { marginEnd = dp(8) })
            savedRow.addView(createCircleIconBtn(StrVault.m(234897312, byteArrayOf(29,-49,-74,112))) { saveAllAppSettingsMaster() },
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
            codeBar.addView(createCircleIconBtn(StrVault.x(30847, byteArrayOf(-82,3), byteArrayOf(-35,60))) { downloadCloudPresetNow() }, LinearLayout.LayoutParams(dp(40), dp(40)))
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
                Triple(StrVault.m(919687507, byteArrayOf(23,92,-110,-17,117,-5,-54,83,-10,-54,-46,77,-128)), StrVault.k(200183989, 581404946, byteArrayOf(5,-29,113,-16,17,85,1,-12,73,88,-96,110,44,38,118,94,14,-34)), StrVault.x(50771, byteArrayOf(71,116,16,86,110,-18,-98,71,-24,-2,37,68,90,0,-34,68,-104,27,80,-62,-6,73,28,-108,24), byteArrayOf(55,97,-98,-37,-84,-98,57,1,-99,-22,108,105,64,-82,-93,-13,-71,126,-9,-122,56,-35,-66,-118,87))),
                Triple(StrVault.m(799362169, byteArrayOf(123,-120,36,-113,82,46,105,29,-100,-102,-53,82)), StrVault.k(1053834679, 1017119633, byteArrayOf(-38,65,8,96,-89,107,-4,-81,-72,-128,-123,-15,118,127,-5,-22)), StrVault.x(20028, byteArrayOf(-128,-124,51,17,38,-23,-122,23,93,18,93,-125,-5,121,82,-58,107,-108,59,-29,82,-106,94,21,14,-102,-85), byteArrayOf(109,-109,11,-114,-59,-33,97,81,80,42,-70,112,-8,124,107,23,-18,-120,-105,109,4,-121,-17,-6,49,15,-42))),
                Triple(StrVault.m(108283031, byteArrayOf(-30,-93,-51,100,-112,19,100,115,23,-25)), StrVault.k(1852849050, 1915488889, byteArrayOf(-123,-102,109,-42,48,-58,19,-111,-88,60,-88,82,-117,-43,-18,18,88,25)), StrVault.x(10432, byteArrayOf(-51,99,117,-11,-55,32,4,-46,99,-16,101,-32,70,-16,43,38,-53,6,-97,78,-15,-37,70,67,24,21,24,-88,-59,89,104,86,-18,105,8), byteArrayOf(21,119,9,17,15,44,-34,63,-32,-13,3,-80,7,-103,40,56,-31,-106,-128,-95,-10,-90,86,-112,64,92,53,107,7,70,102,-75,121,-76,69))),
                Triple(StrVault.m(1177433592, byteArrayOf(-100,-52,63,119,-13,110,-30,-122,-69)), StrVault.k(1490880185, 360509578, byteArrayOf(80,-119,-38,94,-89,-91,112,95,122)), StrVault.x(21843, byteArrayOf(-114,-101,43,-42,-38,-96,-27,-74,37,-69,-128,-47,79,-86,57,-62,35,2,-78,13,-122,7,-30,74,-54,95,63,121,34,-14,47,85,-81,118,-52,-55), byteArrayOf(124,101,103,-17,-74,-15,39,-1,-123,57,-8,118,-107,77,17,0,-114,55,26,24,-102,-13,-106,-42,13,17,104,5,-1,-72,54,-42,-19,58,-125,-49,-9)))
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
        col.addView(registerMovableCard(StrVault.k(529078577, 235513924, byteArrayOf(110,-26,-85,124,84,77,-44,-99,-105,73,-31,-115,102)), StrVault.d(8748, byteArrayOf(3,-93,98,-13,-15,-66,-68,-73,-83,20,69,1,-90,23,107,88,-124,-77,73,50,-113,-75,0,-79,-69,0,-55,30,115,126,-125)), createSpringAccordion(
            prefKey = StrVault.m(1014790818, byteArrayOf(103,-83,58,-106,30,-40,-34,85,-36,-33,103,24)),
            iconGlyph = StrVault.k(1259946662, 572359383, byteArrayOf(-68,91,-51)),
            title = StrVault.d(29492, byteArrayOf(57,-24,-84,71,-110,96,90,113,49,-56,74,82,-50,94,-69,-47,21,64,41,76,82,-120,-8,-95,109,-10,-68,113,-107,109,-36)),
            subtitle = StrVault.d(29529, byteArrayOf(1,116,-18,-99,-72,-98,9,15,18,31,-3,97,21,-31,-79,-32,45,114,-72,14,-91,-37,-81,48,12,102,81,35,126,-94,-44,-82,-4,-20,-97,19,-110,-36,-22,-92,-92,92,10,16,75,-3,-119,-25,-70,66,83,-81,-61,20,-6,-60,119,64,-86,-89,-94,14,39,85,-38,90,15,121,47,28,-13,35,-44,85,101,42,29,100,69,-107,-54,54,9,12,34,-97,-4,-72,34,57,126,29)),
            badgeText = if (chEnabled) StrVault.d(29566, byteArrayOf(-61,-15,-43,-57,-98,-10)) else StrVault.d(29603, byteArrayOf(28,111,-90,59,-34,57,123,-50)),
            defaultOpen = false,
            onBadgeCreated = { crosshairStateChip = it }
        ) { body ->
            body.addView(createSyncedToggleRow(
                StrVault.d(29640, byteArrayOf(112,-41,83,-116,25,42,11,-27,-37,117,65,-3,106,-108,32,32,13,54,119,48,-37,-53,-64,-22,91,97,-47,-105,59,111,-66,50,-26,-83,-15,-120,-73,-41,-66,1,20,61,-62,-57,-16,-5,-38,16,-76,-31,48,-102,19,43,47)),
                StrVault.d(29677, byteArrayOf(-95,-122,67,4,-59,75,-1,36,108,-32,47,89,-111,-81,55,-30,81,48,125,53,50,112,-4,-5,69,-44,63,-106,36,-103,-31,-92,23,94,-24,31,-102,15,90,-32,-48,46,10,-36,-24,-123,-59,10,105,-15,7,24,-48,-83,-125,86,-109,51,-65)),
                StrVault.x(46077, byteArrayOf(-19,-18,-114,87,-6), byteArrayOf(-104,109,-83,77,59)), chEnabled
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
                Triple(StrVault.m(881300680, byteArrayOf(-11,-83,-124,39,120)), StrVault.k(1257941359, 9481080, byteArrayOf(-115,61,-100)), StrVault.d(29825, byteArrayOf(-49,68,73,-12,-28,-111,98,-2,28,-37))),
                Triple(StrVault.m(1828291014, byteArrayOf(-54,82,126)), StrVault.m(785660798, byteArrayOf(85,21,-44)), StrVault.d(29862, byteArrayOf(97,-23,106,-31,58,127,-20,-117,-34,50))),
                Triple(StrVault.k(2112106297, 248173952, byteArrayOf(-84,-35,60,-107,118,-108)), StrVault.m(1707510682, byteArrayOf(-77,106,31)), StrVault.d(29899, byteArrayOf(97,-9,28,-30,-61,16,-19,-49,-42,76,50,-94,-125))),
                Triple(StrVault.m(370660631, byteArrayOf(-98,-28,-58,99,35,59,-125)), StrVault.k(474495901, 1862516717, byteArrayOf(-17,32,57,3,-82,48)), StrVault.d(29936, byteArrayOf(-117,-54,-6,-116,75,-67,-119,29,110,-62,-28,-12)))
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
            val sb1 = makeSubBox(StrVault.d(29973, byteArrayOf(55,16,57,91,57,114,-56,38,-115,35,-46,40,2,83,106,-76,79,-6,-75,-100,71)), StrVault.d(30010, byteArrayOf(-79,99,90,-80,41,83,11,-118,94,85,28,83,127,-67,98,101,-128)), StrVault.x(11815, byteArrayOf(78,-125), byteArrayOf(80,-74,1)))
            val sb2 = makeSubBox(StrVault.d(30047, byteArrayOf(-90,70,-35,-20,-102,-106,-70,-50,55,63,85,10,101,15,-24,-94,34,-44,13,-98,-93)), StrVault.d(30084, byteArrayOf(-14,79,127,32,88,-101,-43,-110,47,13)), StrVault.m(590725460, byteArrayOf(-109,-79,117,-94,-33,40,-62,-66)))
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

            body.addView(createPrimaryButton(StrVault.d(30380, byteArrayOf(99,-45,-2,-88,55,3,-61,111,77,-73,107,74,-116,70,-97,69,-117,-122,-41,109,-45,36,113,69,-113,-59,-63,82,-59,-76,-81,-57,1,-94,-18,3,-78,113,-127,-5,-31,118,74,94,67,-32,75,14,45,-109,-66,-42,-8,-22,-88,61))) {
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
        val col = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }

        col.addView(registerMovableCard(StrVault.m(637526055, byteArrayOf(-22,-39,-84,-76,-14,12,-37,-40,58,-81,37)), StrVault.k(266767576, 787478135, byteArrayOf(75,122,-41,103,36,38,5,-8,-78,41,57,-40,-92,-86,-86,12,-125,-91,100,-45,-110,-13,-105,62,78)), createSpringAccordion(
            prefKey = StrVault.k(1945416305, 762996877, byteArrayOf(-26,-61,3,-11,-43,53,118,96,76,14,-83,2,76,82,-22,28)),
            iconGlyph = StrVault.x(43967, byteArrayOf(39,-65), byteArrayOf(67,102)),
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
                        tag = StrVault.m(2068958302, byteArrayOf(17,57,44,-78,33,31,-98,-113,64))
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
                Triple(StrVault.k(795322220, 1165834650, byteArrayOf(14,40,90,-17,107,12,-107,-75,-98)), StrVault.m(371093726, byteArrayOf(-75,111,-46)), StrVault.m(570819809, byteArrayOf(100,43,-31,-8,71,-87,4,-66,-107,60,88,-7)))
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
                view.setPadding(dp(8), dp(12), dp(8), dp(12))
                applyGlass(view, if (active) GlassKind.ACTIVE else GlassKind.CARD, 14, 1f)
            }
            val stretchTab = TextView(activity).apply { text = StrVault.m(1675943912, byteArrayOf(-57,91,-110,7,-128,-60,-120,-78,88,-39,-93,6,-28,-78,-103,-17,47,67,40,73)) }
            val shrinkTab = TextView(activity).apply { text = StrVault.k(1096111496, 1025339196, byteArrayOf(64,-41,94,-77,-67,103,-104,-41,-124,-7,62,-72,-96,-32,104)) }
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
                text = StrVault.k(1047604705, 1877214686, byteArrayOf(91,47,-62,37,-12,-90,-21,1,81,28,-42,73,57,56,-45,50,74,113,32,-83,31,122,-78,6,-45,9,63,20,96,-114,76,58,12,-45,-16,-115,121,-51,-23,-93,11,-115,-70,-19,-2,-57,126,-25,116,-23,61,-81,-117,-81,-76,109,-106,20,110,80,18,-124,8,59,-121,-96,37,-65,-125,-74,62,79,102,-19,9,22,31,36,-87,-80,-103,-15,51,-22,-15,-63,27,-64,93,-124,-10,-118,-93,-110,40,-116,119,-119,56,-36,30,-114,-2,19,-69,-44,-10,-93,-3,-67,-110,122,127,-17,-114,-87,-122,117,-114,-67,35,10,115,61,-82,-67,90,7,60,24,61,26,60,-6,60,-53,-82,-29,-9,-69,-60,-62,-34,28,125,61,-70,47,-110,16,114,19,93,88,-54,-62,-23,93,-118,-59,-111,18,127,2,118,0,-20,-73,24,76,-2,9,10,42,-7,106,50,7,-92,-26,25,-127,-84,82,-48,108,-9,-90,-83))
                setTextColor(Color.argb(205, 220, 232, 248))
                textSize = 11f
                setLineSpacing(dp(2).toFloat(), 1f)
                setPadding(dp(12), dp(10), dp(12), dp(10))
                applyGlass(this, GlassKind.CARD, 14, 1f)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12) })
            showRatioTab(ratioTabIsShrink || currentStretchRatio.startsWith(StrVault.x(45635, byteArrayOf(-30,-21,-90), byteArrayOf(51,34,-14,74))), userTap = false)

            val stStatusTv = TextView(activity).apply {
                text = StrVault.m(500590692, byteArrayOf(-86,-77,102,113,80,22,98,70,-3,58,112,8,-115,-101,53,-14,11,-92,23,-2,26,-52,115,20,73,80,74,-120,97,-111,-97,-11,85,61,93,-53,-18,-53,-30,-60,70,-47,57,-45,78,-8,0,16,-9,102,-57,64,-115,108,58,83,115,-122,114,-79,40,123))
                setTextColor(Color.argb(215, 175, 224, 255))
                textSize = 11f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
                setPadding(dp(12), dp(8), dp(12), dp(8))
                applyGlass(this, GlassKind.CARD, 14, 1f)
                setOnClickListener {
                    showToast(StrVault.k(1527006989, 119228869, byteArrayOf(107,50,-49,27,73,-74,-62,-18,94,85,-5,-114,-94,84,90,104,8,40,-113,-52,68,16,111,-55,44,-106,-26,-45,-124,-27,27,-30,55,37,60,-35,-44,42,-113,114,-82,39,73,51,-107,20)))
                    refreshAllCapabilities(forceRefresh = true, notifyUser = true)
                }
            }
            stretchStatusTv = stStatusTv
            body.addView(stStatusTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            val launchBtn = createPrimaryButton((StrVault.m(1167371595, byteArrayOf(125,33,-70,94,98,-128,-84,-31,-102,76,34,-59,22,63,90,-44,84,-35,-55,86,-104,-35,-108,-25,99,-124,27,30,-33,-96,40,-120,21,99,32,-85,-51,50,-56,11,-91,-94,105,112,-14,103,35,-88,46,51,100,115,44,123,-121,103,-40,-56,120,-120,-63,-118)) + ((currentStretchRatio).toString()) + ")")) {
                runBg {
                    val caps = fetchDeviceCapsSync(forceRefresh = !deviceCaps.probed || !deviceCaps.stretchAvailable)
                    mainHandler.post {
                        if (destroyed) return@post
                        applyCapabilitiesToUi(caps)
                        if (!caps.stretchAvailable) {
                            showToast((StrVault.d(14538, byteArrayOf(-47,-59,113,86,-63,-53,112,-59,85,-73,78,-104,-61,-13,-39,-77,-102,88,-98,-103,-1,97,21,-81,-37,9)) + ((caps.wmReason.ifBlank { StrVault.d(57082, byteArrayOf(-52,59,-5,123,-117,21,93,90,-96,-27,63,102,89,17,8,-54,-100,127,-88,24,104,99,-60,40,-31,24,119,94,-71,-64,89,16,38,47,-37,17,119,-102,83,15,-86,83,-89,79,-34,-123,36,-58,93,38,122,-24,-54,-84,39,-1,-35,-97,-60,50,108,-102,-63,-114,74,17,-18,98,5,72,-99,108,-48,-68,-64,62,-68,-77,-120,-107,-98)) }).toString())))
                            return@post
                        }
                        val res = bridge.activateStretchFloatingButton(currentStretchRatio)
                        when {
                            res.startsWith(StrVault.k(277995063, 750591087, byteArrayOf(77,94,-41,25,-111,-9,-61,-67,73,41,50,76))) -> showToast((StrVault.x(23708, byteArrayOf(99,-62,21,92,-85,-55,-16,-13,24,-99,-33,89,112), byteArrayOf(-28,-104,82,-114,-39,1,107,125,-12,55,-45,-84,36)) + ((res.substringAfter(StrVault.x(58617, byteArrayOf(90,-60,18,69,118,-55), byteArrayOf(-26,54,3,85,22,-29)), StrVault.x(38961, byteArrayOf(-12,-19,-3,110,1,12,24,102,-120,8,-12,-63,44,57,8,46), byteArrayOf(107,-86,99,19,-59,57,-113,-46,-27,-87,-45,-102,93,-38,84,-104,-90)))).toString())))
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

            body.addView(createSecondaryButton(StrVault.d(8747, byteArrayOf(38,47,68,37,-30,119,112,-21,-25,62,85,-122,-85,-63,-49,113,-106,69,33,-77,-69,2,-1,124,-110,65,123,24,-2,-16,121,-57,-49,118,25,22,10,82,-20,94,117,-82,-23,127,-52,-95,52,-37,-103,10,-6,2,-21,104,76,-34,-125,-83,33,-50,80,47,62,-79,117,119,-114,-48,55,-123,113))) {
                if (!refreshShizukuIndicator()) { requestAndRecheckShizuku(); return@createSecondaryButton }
                bridge.resetResolution()
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            val whRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(12), dp(14), dp(12))
                applyGlass(this, GlassKind.CARD, 22, 1f)
            }
            val whCol = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
            whCol.addView(TextView(activity).apply {
                text = StrVault.d(12390, byteArrayOf(55,-44,41,-50,77,19,-74,-72,-116,84,-17,-14,102,65,95,55,42,-91,-17,-51,-117,-37,-32,-60,33,-36,-100,45,37,-63,-5,36,-57,-81,9,48,94,58,67,77,-116,-79,-112,-7,-6,-65,127,53,-1,-21,-89,-108,-70,-42,-106,-58,-95,51,112))
                setTextColor(Color.WHITE)
                textSize = 13f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
            })
            val whSub = TextView(activity).apply {
                text = StrVault.d(16033, byteArrayOf(51,113,-70,72,126,-67,-87,34,-55,-118,36,14,-41,-28,61,0,65,-23,-112,122,-22,-98,1,-57,50,69,-46,-2,28,41,20,122,114,-34,-81,11,20,-111,-106,16,-115,-69,-128,66,124,109,-22,12,63,-41,-124,66,-125,98,-112,68,34,-41,-24,-60,-40,92,-24,54,49,-28,34,20,17,43,-121,67,56,42,43,-110,67,55,30,61,51,-22,99,91,-29,-128,99,-72,-115,47))
                setTextColor(Color.argb(195, 232, 242, 255))
                textSize = 11.5f
            }
            wideHitboxSubTv = whSub
            whCol.addView(whSub)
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
                    showToast(StrVault.d(19676, byteArrayOf(106,92,-25,101,50,-50,38,-21,-18,-16,-44,-37,90,72,-34,-46,115,89,82,104,31,-57,-50,126,21,-28,-125,99,-6,112,-36,-92,43,51,-42,73,5,106,51,107,127,-59,-128,67,-102,-123,-78,-126,109,97,-52,27,81,-95,49,40,55,-52,13,-108)))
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
                            showToast((StrVault.d(43763, byteArrayOf(-53,-43,26,0,-122,39,72,65,60,-14,-20,-96,113,8,-9,-14,86,-71,-91,81,118,-124,-105,-22,-116,-92)) + ((caps.wmReason.ifBlank { StrVault.x(17303, byteArrayOf(74,-44,124,46,97,8,38,53,-10,101,5,-83,18,36,-117,115,48,-47,-113,-128,-25,20,-99), byteArrayOf(-12,-13,-50,47,-34,76,127,8,-128,-54,-14,15,-119,-5,80,100,121,122,-82,89,-113,-33,-93)) }).toString())))
                            return@post
                        }
                        val res = bridge.setWideHitboxMode(true, currentStretchRatio)
                        if (res.startsWith(StrVault.m(2122857924, byteArrayOf(-60,57,-82,29,58,105,3,51,-18,-2,-115,-10))) || res == StrVault.k(1372552317, 2082396205, byteArrayOf(-17,36,16,21,-110,52,-46,-27,-22)) || res == StrVault.x(2612, byteArrayOf(120,-77,-111,44,-96), byteArrayOf(-106,56,-68,4,119,-103))) {
                            savePersistedBool(StrVault.m(1058795975, byteArrayOf(75,49,123,-74,124,72,127,62,36,84,-47,55)), false)
                            whRender(false, false)
                            if (res.startsWith(StrVault.d(60997, byteArrayOf(98,-89,109,119,-109,-46,18,-29,102,86,9,116)))) showToast((StrVault.d(13487, byteArrayOf(25,60,20,71,-54,-26,-122,-40,46,52,-126,-34,88,-71,-119,21,-65,-7,-89,29,87,12,-83,-72,15,5)) + ((res.substringAfter(StrVault.d(48177, byteArrayOf(-12,37,-45,20,2,125,-18,-76,110,-116,2,117)))).toString())))
                            return@post
                        }
                        savePersistedBool(StrVault.m(1569771461, byteArrayOf(84,-84,78,121,-87,77,4,-114,-30,45,77,75)), true)
                        whRender(true, true)
                        persistMasterConfigSilent()
                        showToast(StrVault.d(23319, byteArrayOf(118,-82,-117,-12,-113,-71,-126,-60,12,73,-114,-126,41,-104,-102,58,-68,-17,-97,117,-73,-10,-32,105,15,-121,-29,-62,-123,121,-80,37,-107,118,51,-99,-10,1,-93,-81,-42,18,-3,34,-59,-52,-75,-107,-121,93,67,73,-53,-10,2,84,50,-42,4,-4,42,38,120,113,102,-106,115,-121,23,96,-113,-76,79,100,83,-85)))
                    }
                }
            }
            body.addView(whRow)
            selectRatioPill(currentStretchRatio, silent = true)
        }), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) })


        // === v197: МЫЛЬНАЯ ГРАФИКА PRO (ANGLE + Vulkan LOD-Bias + Game Mode Downscale) ===
        col.addView(registerMovableCard(StrVault.m(930187438, byteArrayOf(-99,94,-83,-52,-46,-13,9,-4,110,-6,-34,-91,-102,5)), StrVault.x(50985, byteArrayOf(-6,-86,40,-63,80,-96,37,102,16,-56,-37,89,-125,73), byteArrayOf(-99,-64,36,-121,-13,121,46,-73,-63,-28,69,-57,-24,-47,-22)), createSpringAccordion(
            prefKey = StrVault.k(2080752640, 2044985629, byteArrayOf(96,40,-56,92,-19,-25,92,71,-105,90,102,36,-90,-91,-91,-104,-25,-84)),
            iconGlyph = StrVault.x(34663, byteArrayOf(93,-68), byteArrayOf(96,-41)),
            title = StrVault.d(55696, byteArrayOf(-66,-4,-53,-95,59,119,-46,-9,-63,127,-7,18,84,-10,-93,44,103,105,-67,-46,-92,-112,-111,-12,24,-116,-100,-111,-30,35,77,-51,-48)),
            subtitle = StrVault.d(59289, byteArrayOf(105,42,17,18,118,-66,62,17,88,-25,68,23,-19,37,-54,-24,111,-76,-67,117,88,-32,-48,-119,118,-7,53,78,-64,-44,-103,-61,113,-18,59,55,-52,-14,62,-23,-44,48,-63,-75,-59,125,109,123,-27,-27,50,15,-35,-43,11,-121,-39,67,-97,62,-103,-39,-108)),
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
                text = StrVault.d(63239, byteArrayOf(-111,89,118,-40,23,-98,10,46,-18,74,-47,51,-68,114,-69,111,-50,23,92,-14,14,126,-102,111,-93,-28,-52,-15,-115,-110,-9,-119,-77,107,63,-40,-12,120,-120,72,78,-34,61,-2,-1,24,-115,112,-32,-116,-26,-51,17,-66,47,-101,-127,112,90,-117,63,97,-76,54,106,-8,36,-114,-95,-95,37,16,-118,33,88,-118,-79,-1,21,69,107,-99,-101,87,39,26,-114,39,-103,66,-127,33,-122,-33,46,27,-68,-54,120))
                setTextColor(Color.argb(220, 175, 224, 255))
                textSize = 10.5f
                tag = StrVault.m(1587681930, byteArrayOf(67,16,52,-55,-41,9,21,94,-27))
                typeface = Typeface.create(monoFont(), Typeface.BOLD)
                setPadding(dp(12), dp(8), dp(12), dp(8))
                applyGlass(this, GlassKind.CARD, 14, 1f)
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
                setPadding(dp(14), dp(11), dp(14), dp(11))
                applyGlass(this, GlassKind.CARD, 20, 1f)
            }
            val tgCol = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
            tgCol.addView(TextView(activity).apply {
                text = StrVault.d(62882, byteArrayOf(-5,31,13,120,-10,-22,18,2,93,-44,40,-94,67,64,-119,127,81,-125,56,-87,-40,-59,-99,-125,50,-37,115,-52,-16,46,-89,-68,-116,2,-97,54,-44,-9,-106,122,22,-86,-13,120,36,68))
                setTextColor(Color.WHITE)
                textSize = 13.5f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
            val stTv = TextView(activity).apply {
                text = formatBlurryGfxStatusLine()
                setTextColor(Color.argb(195, 220, 232, 248))
                textSize = 11f
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            }
            blurryGfxStatusTv = stTv
            tgCol.addView(stTv)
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
                minimumHeight = dp(56)
                setPadding(dp(14), dp(10), dp(14), dp(10))
                applyGlass(this, GlassKind.CARD, 20, 1f)
            }
            val appIconIv = ImageView(activity).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                LiquidGlassCatalog.clipRounded(this, dpf(8f))
            }
            blurryAppPickerIconIv = appIconIv
            appPickerBtn.addView(appIconIv, LinearLayout.LayoutParams(dp(32), dp(32)).apply { marginEnd = dp(10) })

            val appTxtCol = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
            appTxtCol.addView(TextView(activity).apply {
                text = StrVault.m(1739888068, byteArrayOf(32,-35,35,-33,-14,-94,-128,-8,-62,-22,-38,39,110,47,41,81,-88,-76,-3,-114,65,118,-88,-31,-61,53,-52,21,-109,41,49,108,-28,25,-67,-62,-2,-34,124,-76,-127,51))
                setTextColor(Color.argb(185, 210, 226, 248))
                textSize = 10.5f
                maxLines = 1
            })
            val appNameTv = TextView(activity).apply {
                text = blurryTargetLabel
                setTextColor(Color.WHITE)
                textSize = 13.5f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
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
                visibility = View.GONE
                clipChildren = true
                clipToPadding = true
                pivotY = 0f
            }
            val ddCard = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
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

            val gfxOptsWrap = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
            blurryOptionsContainer = gfxOptsWrap
            gfxOptsWrap.addView(TextView(activity).apply {
                text = StrVault.d(49563, byteArrayOf(123,-83,24,70,54,28,124,-105,1,41,-17,26,-119,12,1,-93,-71,102,28,16,46,18,65,-9,69,-43,25,7,-74,-104,121,-77,-93,77,-38,19,7,-84,-120,76,-73,-29,-48,-36,-68,45,51,-7,117,-123,57,117,70,-9,-63,-35,126,-91,66,67,65,-118))
                setTextColor(Color.argb(190, 210, 228, 250))
                textSize = 10.5f
                tag = StrVault.x(18249, byteArrayOf(91,93,-9,-25), byteArrayOf(116,-127,-22,38,-101))
                typeface = Typeface.create(monoFont(), Typeface.BOLD)
            }, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) })

            val styleRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            val plastPill = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(10), dp(8), dp(10))
                setOnClickListener { selectTextureStyleMode(true) }
            }
            plastPill.addView(TextView(activity).apply {
                text = StrVault.d(53186, byteArrayOf(-55,-62,-128,-76,14,112,104,-50,121,-101,-31,-85,7,109,37,-66,-57,-124,-22,-108,-50,-61,48))
                setTextColor(Color.WHITE)
                textSize = 13f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
                maxLines = 1
            })
            plastPill.addView(TextView(activity).apply {
                text = StrVault.d(56809, byteArrayOf(-66,-110,88,-68,-100,127,-92,73,-10,-10,96,-29,-109,122,-112,-94,-10,2,-6,0,-90,63,-122,-42,117,-1,-90,-18,22,-15,-66,52,22,3,-101,-54,118,-12,96,113,-3))
                setTextColor(Color.argb(200, 224, 238, 255))
                textSize = 9.5f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(2)
            })
            attachSpringPress(plastPill, 0.95f)
            stylePlasticinePill = plastPill

            val potPill = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(10), dp(8), dp(10))
                setOnClickListener { selectTextureStyleMode(false) }
            }
            potPill.addView(TextView(activity).apply {
                text = StrVault.d(60432, byteArrayOf(90,50,-39,-64,-68,25,-47,-67,21,33,-100,104,20,-34,-95,-77,-83,9,62,21,88))
                setTextColor(Color.WHITE)
                textSize = 13f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
                maxLines = 1
            })
            potPill.addView(TextView(activity).apply {
                text = StrVault.d(64055, byteArrayOf(86,109,97,-80,113,104,127,6,77,-77,-109,59,-94,-79,15,-79,-79,-47,54,-92))
                setTextColor(Color.argb(200, 224, 238, 255))
                textSize = 9.5f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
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

            gfxOptsWrap.addView(TextView(activity).apply {
                text = StrVault.d(5038, byteArrayOf(93,102,-65,100,-33,90,84,19,-65,45,127,78,-19,-51,19,64,-82,89,-63,53,37,25,-81,-21,1,79,-18,-121,-28,1,-35,85,-68,106,-15,-103,10,-116,45,101,-50,-105,-34,10,-44,-76,-68,82,-87,-128,10,-77,-26,117,-61,53,69,-108,23))
                setTextColor(Color.argb(190, 210, 228, 250))
                textSize = 10.5f
                tag = StrVault.m(637285805, byteArrayOf(-7,59,-86,-24,-97,-14,116,12,-58))
                typeface = Typeface.create(monoFont(), Typeface.BOLD)
            }, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) })

            blurryLodPillViews.clear()
            blurryLodTitleTvs.clear()
            blurryLodSubTvs.clear()
            val lodRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            // v243: Strongest MAX (+120 Plasticine / +116 Potato) FIRST on the left; weakest presets removed!
            val lodPresets = listOf(
                Triple(4, StrVault.k(2102283192, 1546457229, byteArrayOf(88,110,-85,5,-49,89,-41,-116)), StrVault.x(13875, byteArrayOf(15,111,102,84,-30,-10,48,-118,-122,-122,21), byteArrayOf(-78,-30,44,-43,107,34,111,22,35,94,-122,91))),
                Triple(3, StrVault.m(1689798696, byteArrayOf(-55,46,-74,47,21,21,42)), StrVault.k(1525339208, 674181142, byteArrayOf(35,50,-29,-124,28,-38,11,125,-121,-111,21,83,2,74,0,-112,-47,-109,88,-117,57))),
                Triple(2, StrVault.x(54745, byteArrayOf(-97,61,5), byteArrayOf(-20,28,17,-45)), StrVault.m(1118532861, byteArrayOf(11,-53,-12,22,-39,-77,20,-7,-87,105))),
                Triple(1, StrVault.k(1663862194, 1584578406, byteArrayOf(-4,-28,81,-25,-49,-120,85)), StrVault.x(61623, byteArrayOf(46,-81,-126,-70,72), byteArrayOf(43,86,-40,-16,53)))
            )
            lodPresets.forEachIndexed { idx, (lvl, title, sub) ->
                val pill = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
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
                    setTextColor(Color.argb(195, 232, 242, 255))
                    textSize = 9.5f
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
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

            gfxOptsWrap.addView(TextView(activity).apply {
                text = StrVault.d(23003, byteArrayOf(122,83,-9,21,88,126,124,-80,-40,10,123,-66,-85,111,-21,75,-98,-31,-75,-92,-49,-112,-113,-94,-100,24,61,75,-109,86,-119,72,-30,-16,99,4,-60,-102,15,-31,74,40,-121,6,-73,-41,-11,-86,-104,47,73,27,99,-27,22,1,100,109))
                setTextColor(Color.argb(190, 210, 228, 250))
                textSize = 10.5f
                tag = StrVault.k(1699668438, 905142315, byteArrayOf(-26,-118,-45,-64,-19,91,-23,83,-66))
                typeface = Typeface.create(monoFont(), Typeface.BOLD)
            }, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) })

            blurryScalePillViews.clear()
            val scRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            // v243: Strongest render downscale (40% MAX) FIRST on the left; weak 85%/75% removed!
            val scales = listOf(40, 50, 60, 70, 100)
            scales.forEachIndexed { idx, sc ->
                val pill = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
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
                        40 -> StrVault.m(347625211, byteArrayOf(108,-59,-72,47,-101,19,-33,-87))
                        50 -> StrVault.k(1230228033, 1116792340, byteArrayOf(-53,73,0,37,65,-27,-21,30,52,44,-120,116))
                        60 -> StrVault.x(34040, byteArrayOf(-121,-36,-29,92), byteArrayOf(115,-73,-52,-94))
                        70 -> StrVault.m(2092674907, byteArrayOf(22,-117,103,-116,18,-75,-57,45))
                        else -> StrVault.k(452662691, 1435780415, byteArrayOf(122,-35,43,67,47,126,101,25,61,47))
                    }
                    setTextColor(Color.argb(195, 232, 242, 255))
                    textSize = 9.5f
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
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
                setPadding(dp(14), dp(10), dp(14), dp(10))
                applyGlass(this, GlassKind.CARD, 18, 1f)
            }
            val uCol = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
            uCol.addView(TextView(activity).apply {
                text = StrVault.x(18379, byteArrayOf(107,-95,32,90,-99,37,64,1,-23,-43,-67,-94,-20,-96,-101,-61,93,17,87,34,2,-115,126,96,95,-74,15,62,-67), byteArrayOf(-31,-40,-56,100,114,-125,-112,-8,103,117,-44,124,126,-50,64,13,-111,-97,-93,121,23,107,-72,37,-6,89,106,-73,10,83))
                setTextColor(Color.WHITE)
                textSize = 12.5f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
            val uSubTv = TextView(activity).apply {
                text = StrVault.d(26962, byteArrayOf(-25,78,67,32,37,-38,-91,-99,-14,-100,67,3,46,-101,-50,-28,-59,43,-40,71,-99,-60,51,120,-39,-92,-65,2,62,88,-97,72,104,25,2,-107,121,111,-86,-36,72,55,24,-37,-10,95,67,-74,60,-62,-61,36,-3,-116,125,-126,-4,-41,73,-33,64,-122,-15,24,120,-76,82,-28,77,97,2,-50,124,34,-55,56,123,85,-20,-121,-128,31,40,74,-72,121,118,48,-72,-122,-98,-35,-83,102,34,7,-116,-43,7,-127,-78,-105,40,68,-34,-45,71,-113,-42,74,59,67,-15,-124,-117,-3,51,0,-75,-70,-37,-87,78,-110,-9,97,-75,109,110,105,-68,77,-5,-95,-37,-13,112,116,-47,14,-22,95,31,-112,80,-22,69,123,107,-20,-15,-36,-54,-16,72,31,65,-47,-77,-119,78,91))
                setTextColor(Color.argb(185, 215, 230, 248))
                textSize = 10f
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            }
            univDownscaleSubTv = uSubTv
            uCol.addView(uSubTv)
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
                            showToast((StrVault.x(57601, byteArrayOf(71,-36,56,-86,-54,25,8,-53,112,-119,33,-70,-6), byteArrayOf(-97,84,-96,-115,90,-11,-91,88,-110,86,95,90,33)) + ((caps.wmReason.ifBlank { StrVault.k(975494146, 991112719, byteArrayOf(-98,26,16,81,-98,-60,99,68,127,45,-66,58,54,-13,107,-106,119,-61,-63,-74,5,-9,-81,59,-84,-39,-127,-57,-57,-126,103,-59,18,86,85,-89,-48,-123,108,-73,64,-86,-33,87,-15,21,-90,70,-8,69,-53,-7,-84,99,-98,9,-73,20,-1,-30,79,110,-90,62,-42,105)) }).toString())))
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
            val applyGfxBtn = createPrimaryButton(StrVault.d(44561, byteArrayOf(-18,66,-105,-46,-119,40,121,51,-116,69,-21,101,66,-123,121,81,74,-125,95,63,-103,101,-112,17,30,-117,-1,-14,66,29,85,-36,43,-118,-20,10,100))) {
                applyBlurryGraphicsFromUi(true)
            }
            blurryApplyBtnView = applyGfxBtn
            applyGfxBtn.visibility = View.GONE
            btnRow.addView(applyGfxBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0f))
            btnRow.addView(createSecondaryButton(StrVault.d(48154, byteArrayOf(-6,-43,79,76,-27,50,48,-21))) {
                resetAllGraphicsToStockFromUi()
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.65f))
            body.addView(btnRow, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) })

            body.addView(TextView(activity).apply {
                text = StrVault.d(51747, byteArrayOf(87,67,31,-75,109,-13,0,5,-123,-78,99,-2,34,-50,-68,-18,-90,107,63,-57,-40,81,-4,-61,60,100,-48,-111,-115,113,38,-125,50,-55,74,-40,-12,105,15,-93,-60,59,93,-38,21,-20,64,86,-101,-53,-26,-37,-73,-81,65,-119,-72,83,-49,5,-69,-121,-47,44,114,76,-66,-98,-108,-23,108,59,-113,-111,-88,88,-15,-100,-35,-1,-119,-20,-75,113,-119,-110,-37,-8,-128,33,-4,-8,23,-47,114,-124,-57,48,-32,97,-56,-83,70,-42,-100,-90,49,-72,-20,86,75,47,-13,-92,18,99,15,-43,-123,127,96,10,56,99,-62,-120,-30,110,61,-77,-17,-81,-96,64,75,-65,123,12,124,-68,-113,116,47,69,88,-17,-4,-7,76,73,-56,-77,51,111,40,2,38,79,-97,-25,-124,-27,-51,67,-111,19,-23,43,86,-118,-6,78,89,-121,-107,36,-10,60,-75,79,-43,18,-47,-119,-14,90,1,-20,-72,71,-87,93,0,13,100,94,29,-78,-47,112,65,-104,126,-89,39,50,-110,-113,-7,-102,-114,-22,-80,-120,-101,-88,-6,57,-45,94,82,-113,-90,-62,-118,-85,49,81,-2,87,105,-28,108,-29,43,-21,44,7,127,-106,-79,89,-127,-119,82,-24,103,-86,-76,-109,-51,62,67,22,74,115,49,-88,86,79,-80,-70,-23,-76,27,57,-13,31,24,11,41,-116,-12,-15,-10,87,-67,56,-106,3,-120,-77,54,-17,76,-83,-20,60,-103,-23,78,-46,-37,38,18,-81,-33,38,-14,51,122,114,-31,-43,-42,-9,-53,13,105,-9,-56,-78,-60,44,-124,71,-8,-42,91,-95,8,22,56,-27,71,-27,9,24,49,-45))
                setTextColor(Color.argb(175, 210, 226, 246))
                textSize = 10.5f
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
        val col = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }

        // === RELEASE v154 MASTER ONE-CLICK FULL DEVICE OPTIMIZER (GPU + CPU + ZERO-KILL RAM + COOLING) ===
        run {
            var isMasterOptOn = readPersistedBool(StrVault.k(729186378, 1184912133, byteArrayOf(71,-24,-71,99,67,28,66,-105,-90,-81,79,19,-71,113,26,-123,-27)), false)
            prefs.edit().putBoolean(StrVault.x(61963, byteArrayOf(45,-18,92,127,-79,78,44,14), byteArrayOf(-115,24,-3,44,97,115,-66,-64,-85)), isMasterOptOn).apply()
            val optTel = try { JSONObject(bridge.getDeviceOptimizationTelemetryJson()) } catch (_: Throwable) { JSONObject() }
            val telSummary = optTel.optString(StrVault.m(695233057, byteArrayOf(119,53,70,-43,1,33,-38)), StrVault.k(1967016195, 428475741, byteArrayOf(-63,-55,82,69,-109,19,-54,-38,-111,6,87,74,-120,-81,43,-112,61,33,-89,29,-62,-76,118,41,13,23,98,-59,-108,98,-119,-99,126,-102,-100,-118,-14,62,126,78,73,-9,-109,1,80,22,-89,29,-91,72,-68,-83,102,127,-69,73,48,-4,-39,-9,39,85,-85,67,126,-74,7,-72,-85,-61,48,-32,86,-19,-104,-58,101,81,-16,-122,-14,63,-98)))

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
                text = StrVault.m(641339650, byteArrayOf(10,-5,77))
                gravity = Gravity.CENTER
                textSize = 19f
                setTextColor(Color.WHITE)
                applyGlass(this, if (isMasterOptOn) GlassKind.SPHERE else GlassKind.BTN_DARK, 999, 1f)
            }
            topRow.addView(ic, LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginEnd = dp(12) })
            val tCol = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
            tCol.addView(TextView(activity).apply {
                text = StrVault.m(1002441969, byteArrayOf(-118,-36,112,11,2,-16,51,119,-59,-60,-25,70,-42,48,-55,104,-101,84,8,87,-25,18,-92,55,16,40,21,8,-102,-120,24,-14,-34,95,110,48,-115,34,53,58,69,-53,106,-87,71,-23,-91,2,48,124,-119,-30,75,-29,-22,-90))
                setTextColor(Color.WHITE)
                textSize = 15f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
            })
            val telTv = TextView(activity).apply {
                text = telSummary
                setTextColor(theme().accentBright)
                textSize = 11f
                tag = StrVault.k(1055386052, 1315543102, byteArrayOf(-70,93,68,-106,26,32,-73,-68,-118))
                typeface = Typeface.create(monoFont(), Typeface.BOLD)
            }
            tCol.addView(telTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(2) })
            topRow.addView(tCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val (swTrack, swRender) = createGlassSwitchPill(isMasterOptOn, 52, 30)
            topRow.addView(swTrack, LinearLayout.LayoutParams(dp(52), dp(30)).apply { marginStart = dp(10) })
            mCard.addView(topRow)

            val subDesc = TextView(activity).apply {
                text = StrVault.x(49854, byteArrayOf(-121,-71,20,-97,-56,0,-74,7,-56,-18,-39,108,-38,-69,-101,-122,-2,-27,31,-62,-103,-25,19,15,-108,-69,10,123,-124,-13,-6,87,40,-127,20,40,-12,58,-50,51,-43,-51,-75,-122,24,-34,4,-124,55,87,98,-34,-32,3,42,32,-68,93,53,-22,95,-4,86,125,2,-48,-33,107,79,-81,118,49,89,56,111,-62,20,76,-115,-2,-7,87,-124,79,71,-69,-49,-104,-15,-111,82,-74,-114,-90,-26,-81,65,-75,119,-18,-46,64,-50,66,1,-65,-77,-43,-46,25,-29,-2,101,90,-62,17,-41,38,19,30,54,35,-14,-111,-124,46,101,-6,73,-46,45,124,62,95,-78,-31,-61,23,-93,-94,-127,-119,-104,-24,-26,13,115,-78,-75,-15,-127,-29,-27), byteArrayOf(-121,-51,-125,-106,79,16,72,-108,125,-115,121,62,123,5,125,-91,-58,64,108,59,-116,-11,-95,3,47,-32,111,8,74,83,-90,-45,-13,-9,-90,115,-67,26,24,26,-123,-28,78,-90,-2,-38,-117,-12,-65,-70,39,103,126,-22,-83,123,-71,72,92,-125,-103,85,-80,-73,53,105,28,-96,26,-98,12,52,38,-124,-74,72,-127,51,64,20,68,76,-89,19,70,-29,-94,-99,45,85,-79,94,10,-55,34,117,-109,-127,-44,-5,-9,-6,95,-13,44,-44,52,26,21,-107,82,51,-6,111,-10,-124,-111,-46,10,-113,110,-25,116,10,-80,98,16,-119,119,-120,19,82,92,90,40,-28,-87,83,-47,-74,-107,-79,-72,-18,-94,60,-17,96,-86,54,-71,-63,104,10))
                setTextColor(Color.argb(195, 232, 242, 255))
                textSize = 11.5f
            }
            mCard.addView(subDesc, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })

            val optAvailTv = TextView(activity).apply {
                text = StrVault.m(952680695, byteArrayOf(-18,-128,-57,-96,74,79,10,-47,-12,108,101,98,26,-83,-3,92,97,-36,117,121,-45,125,-68,-104,-52,-4,-108,-16,-27,29,-79,-42,90,-121,-94,-19,-113,-72,95,-54,12,87,109,-92,124,65,70,-47,113,3,-89,40,-15,47,101,-92,21,30,-72,-75,12,-53,-23,67,-23,68,-94,-124,-80,84,30,-33))
                setTextColor(Color.argb(215, 175, 224, 255))
                textSize = 11f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
            }
            masterOptStatusTv = optAvailTv
            mCard.addView(optAvailTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })

            val embeddedRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            masterOptChipViews.clear()
            listOf(StrVault.k(1151891443, 254082412, byteArrayOf(-82,-125,-54,-67,-92,27,21,99,78,56,-17,49,-4,-104,-75)), StrVault.x(20776, byteArrayOf(-65,-86,113,-45,71,-53,-109,110,-65,19,-38,72), byteArrayOf(-12,89,-107,40,-80,42,-108,121,28,116,-105,13,-74)), StrVault.m(821287652, byteArrayOf(60,19,-92,-83,-55,68,-127,-7,-127,15,-66,99,94,-63,58,-38,-43,24,-59,-95,9,-94,40,85,-71,52,55)), StrVault.k(430906037, 880148826, byteArrayOf(50,26,83,7,-54,25,-68,-73,60,-2,-52,16,37,-94,61,119,-80,45,-68,-88,32,-98,30,-103,-78))).forEachIndexed { idxChip, chipLbl ->
                val chip = TextView(activity).apply {
                    text = chipLbl
                    setTextColor(if (isMasterOptOn) Color.WHITE else Color.argb(200, 224, 238, 255))
                    textSize = 10.5f
                    typeface = Typeface.create(activeFont(), Typeface.BOLD)
                    gravity = Gravity.CENTER
                    setPadding(dp(6), dp(5), dp(6), dp(5))
                    applyGlass(this, if (isMasterOptOn) GlassKind.ACTIVE else GlassKind.CHIP, 999, 1f)
                }
                masterOptChipViews.add(chip)
                embeddedRow.addView(chip, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idxChip < 3) marginEnd = dp(6)
                })
            }
            mCard.addView(embeddedRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })
            masterOptCardView = mCard
            masterOptIconView = ic
            masterOptTelTv = telTv
            masterOptSwitchRender = swRender
            attachSpringPress(mCard, 0.97f)

            mCard.setOnClickListener {
                isMasterOptOn = readPersistedBool(StrVault.x(54880, byteArrayOf(-66,-39,54,38,12,-88,-9,-77), byteArrayOf(-36,-64,61,56,-121,98,41,-81,-21)), isMasterOptOn)
                val next = !isMasterOptOn
                if (!next) {
                    runBg { bridge.setFullDeviceOptimization(false) }
                    isMasterOptOn = false
                    savePersistedBool(StrVault.m(1488639627, byteArrayOf(113,-122,62,127,89,-123,-28,41,34,-4,-120,106,-92,-31,119,-86,65)), false)
                    savePersistedBool(StrVault.k(1058248618, 1698323913, byteArrayOf(105,-52,27,4,71,75,102,18,-91,-104,35,-105,91)), false)
                    savePersistedBool(StrVault.x(55757, byteArrayOf(-37,-85,-24,-94,-31,119), byteArrayOf(108,-47,92,-53,29,61,-7)), false)
                    savePersistedBool(StrVault.m(248571022, byteArrayOf(-127,23,-124,-56,-127,123,109,31,-92,27,86,71,-34)), false)
                    masterOptChipViews.forEach { ch ->
                        ch.setTextColor(Color.argb(200, 224, 238, 255))
                        applyGlass(ch, GlassKind.CHIP, 999, 1f)
                    }
                    applyGlass(mCard, GlassKind.SURFACE, 26, 1f)
                    applyGlass(ic, GlassKind.BTN_DARK, 999, 1f)
                    swRender(false, true)
                    persistMasterConfigSilent()
                    showToast(StrVault.k(2105178001, 842080282, byteArrayOf(84,108,3,-39,-91,-34,-76,-56,-59,44,-110,-32,17,97,105,-119,-118,109,-96,77,-56,-114,-36,82,-25,-14,17,-69,-80,-10,-17,125,116,37,99,81,81,-81,-58,123,37,34,-39,-32,-67,96,-28,88,122,22,104,-56,-55,-64,18,72,89,-6)))
                    return@setOnClickListener
                }
                if (!bridge.isNativeSessionVerifiedJs() && !bridge.tryRestoreNativeSessionAfterRecovery()) {
                    showToast(StrVault.x(33181, byteArrayOf(-125,20,115,-76,54,27,-39,40,38,22,-76,106,39,106,-48,-9,-90,-23,105,-54,51,125,-31,-91,62,38,-71,-87,-119,-54,-67,56), byteArrayOf(67,-14,52,11,109,80,127,117,67,-10,47,-44,6,-83,-65,-42,47,-69,103,-30,-117,0,17,-31,-23,28,109,-40,-28,31,-33,-83)))
                    return@setOnClickListener
                }
                runBg {
                    val caps = fetchDeviceCapsSync(forceRefresh = !deviceCaps.probed || !deviceCaps.masterOptAvailable)
                    if (!caps.masterOptAvailable) {
                        mainHandler.post {
                            if (destroyed) return@post
                            applyCapabilitiesToUi(caps)
                            isMasterOptOn = false
                            savePersistedBool(StrVault.m(1505421264, byteArrayOf(79,81,-59,67,86,15,-113,26,-68,33,-118,-83,-91,-121,57,87,103)), false)
                            swRender(false, false)
                            showToast((StrVault.x(6814, byteArrayOf(65,45,-125,11,55,-5,-103,95,-62,-114,-69,-121,91), byteArrayOf(123,98,-85,-27,122,-15,-93,117,4,27,49,-119,-42)) + ((caps.boostReason.ifBlank { StrVault.x(28343, byteArrayOf(97,-21,-35,-107,9,111,-117,-25,-113,96,124,122,-2,73,-15,30,115,78,118,103,-72,-50,-89,-47,57,-119,74,-87,-46,14,5,54,32,-70,20,58,38,-69,-55), byteArrayOf(19,48,41,-69,-39,-122,111,-121,-87,108,2,35,28,-80,-60,80,-31,68,-11,8,-31,-115,-126,93,124,51,80,-58,-107,-69,-63,119,-42,-124,-61,-49,117,1,-110)) }).toString())))
                        }
                        return@runBg
                    }
                    val ok = try { bridge.setFullDeviceOptimization(true) } catch (_: Throwable) { false }
                    val freshTel = try { JSONObject(bridge.getDeviceOptimizationTelemetryJson()).optString(StrVault.x(48999, byteArrayOf(-42,-68,44), byteArrayOf(95,45,-27,73)), telSummary) } catch (_: Throwable) { telSummary }
                    mainHandler.post {
                        if (destroyed) return@post
                        applyCapabilitiesToUi(caps)
                        if (ok) {
                            isMasterOptOn = true
                            savePersistedBool(StrVault.m(251950261, byteArrayOf(-43,-70,-113,-56,-11,64,-5,-86,10,-83,126,-85,-65,27,22,-44,126)), true)
                            savePersistedBool(StrVault.k(1008283374, 1618968586, byteArrayOf(-39,57,64,116,69,75,116,-1,-32,-98,-80,-26,-116)), true)
                            savePersistedBool(StrVault.x(42662, byteArrayOf(-27,66,117,44,-90,-2), byteArrayOf(61,73,4,-37,-7,35,-50)), true)
                            savePersistedBool(StrVault.m(189620099, byteArrayOf(-31,-6,12,9,121,-123,-2,-85,-128,36,-46,-111,48)), true)
                            masterOptChipViews.forEach { ch ->
                                ch.setTextColor(Color.WHITE)
                                applyGlass(ch, GlassKind.ACTIVE, 999, 1f)
                            }
                            applyGlass(mCard, GlassKind.ACTIVE, 26, 1.35f)
                            applyGlass(ic, GlassKind.SPHERE, 999, 1f)
                            swRender(true, true)
                            telTv.text = freshTel
                            persistMasterConfigSilent()
                            showToast(StrVault.k(1811105511, 1643886899, byteArrayOf(86,-52,11,-16,63,20,17,25,-10,-108,-95,76,96,63,-82,46,62,83,78,55,37,92,-78,-117,117,38,97,-86,94,75,94,-11,8,37,13,86,87,57,53,46,19,29,-104,-73,-83,92,-90,21,-113,-124,-54,-103,-7,-61,26,25,30,126,-40,43,-59,-35,-26)))
                        } else {
                            isMasterOptOn = false
                            savePersistedBool(StrVault.x(2094, byteArrayOf(-10,-55,18,-36,-31,34,38,43), byteArrayOf(16,-18,-44,-112,91,112,62,0,-97)), false)
                            swRender(false, false)
                            showToast(StrVault.m(1142691499, byteArrayOf(-15,8,122,47,109,109,-42,-22,18,-2,-98,-105,-111,1,-10,110,-117,-94,105,-66,-65,-58,-70,10,125,120,67,-30,38,-78,-86,-120,-18,-72,-85,-7,-116,69,105,70,67,45,-12,-39,-22,-29,-72,-120,2,-18,113,-48,-7,20,-123,20,-12,34,124,89,57,-101,-69,-48,102,43,-73,-53,-72,-54,59,68,94,34,103,84,-53,76)))
                        }
                    }
                }
            }
            col.addView(registerMovableCard(StrVault.k(113892572, 1484987460, byteArrayOf(-19,17,46,127,35,-15,13,30,82,-55,-19,-65,-67,-27,-113)), StrVault.k(1382156536, 784554360, byteArrayOf(115,24,-40,48,-115,-65,100,78,21,125,-97,-115,-23,56,-15,71,38,-37,118,0,-17,-121,-86,9,3,11,-66,0,-94,102,118,-64,43,-2,107,-53,-107,123,-81,124,96,45,-114)), mCard), LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) })
        }

        // === DISPLAY REFRESH-RATE REQUEST (only Android-reported modes are selectable) ===
        val fpsTiers = getDeviceFpsTiers()
        fpsLockTarget = snapToDeviceFpsTier(fpsLockTarget)
        val nativePanelHz = try { bridge.getDeviceMaxRefreshRateJs().coerceIn(60, 240) } catch (_: Throwable) { 60 }
        val deviceMaxTier = fpsTiers.last()

        // Always show display mode card so unsupported (60 Hz-only or ROM-blocked) devices clearly show "НЕДОСТУПНО".
        run {
        col.addView(registerMovableCard(StrVault.m(1344099905, byteArrayOf(-123,101,112,15,117,127,62,7,15,117,-76,43,-82)), StrVault.d(6400, byteArrayOf(-15,3,-82,-36,80,-99,45,118,-70,-61,-10,-119,17,7,34,59,3,37,92,-31,-32,-62,121)), createSpringAccordion(
            prefKey = StrVault.k(704923878, 1858762014, byteArrayOf(0,-102,-3,38,-68,50,12,-80,23,50,-18,-83,-58,-59,20,25,31)),
            iconGlyph = StrVault.x(20173, byteArrayOf(-20,16), byteArrayOf(-34,-94)),
            title = StrVault.m(241856673, byteArrayOf(-53,-52,107,67,-44,44,5,-122,50,40,-33,-114,-96,-93,8,120,55,-2,-112,28,63,-91,-55,94,86,-56,106,44,-57,-48,64,63,89,-48,15,4,74,-78,43)),
            subtitle = if (isXiaomiPocoDevice()) StrVault.k(705430668, 938521333, byteArrayOf(72,-87,55,-60,85,28,-53,83,-40,-13,-124,38,127,-125,-57,-119,-48,23,18,55,11,39,23,-50,-120,54,5,-106,-108,49,71,70,15,113,61,17,-35,-124,77,-84,119,112,55,-83,-66,-106,59,125,-11,-106,19,112,90,85,-126,74,35,-118,37,-82,83,101,49,-68,-27,-78,113,-5,39,81,1,-56,-67,-3,54,60,-20,-59,43,-127,-119,65,-10,111,-35,111,-94,34,74,49,-43,-11,33,-122,-79,11,-120,-112,-45,-28,63,-32,30,92,30,42,-37,61,69,86,-73,-63,19,-48,-105,-83,4,-20,40,62,-109,-127,-30,-92,40,-107,120,-45,-35,58)) else StrVault.x(16938, byteArrayOf(-115,83,-58,-127,-20,26,-79,-54,-26,-63,121,119,-65,-1,34,30,120,112,67,8,112,15,-51,-96,-23,-48,-90,-77,-1,25,33,-91,-94,116,127,38,-17,-9,123,-87,35,-104,-41,-68,-69,5,106,-78,77,127), byteArrayOf(-41,-66,48,94,-89,61,28,-79,92,114,-22,-72,49,-26,106,-106,-51,-13,-98,78,-45,-94,-70,43,19,-104,115,-19,83,-15,77,-38,-116,-83,40,-57,-6,-3,82,16,-71,-83,-24,-100,-96,70,49,-89,-123,39)),
            badgeText = if (fpsLockEnabled) (StrVault.k(450813529, 1182611996, byteArrayOf(-82,-12,-51,52)) + ((fpsLockTarget).toString()) + StrVault.d(45479, byteArrayOf(107,74,14,68,53))) else (StrVault.m(905469778, byteArrayOf(127,28,18,41,54,-18,105,-47,107,120,-126)) + ((nativePanelHz).toString()) + StrVault.d(55285, byteArrayOf(20,-4,68,-88,-19))),
            defaultOpen = true,
            onBadgeCreated = { fpsLockBadge = it }
        ) { body ->
            val oemTv = TextView(activity).apply {
                textSize = 11.5f
                typeface = Typeface.create(monoFont(), Typeface.BOLD)
                tag = StrVault.m(661572889, byteArrayOf(-104,-128,-123,-96,-78,-42,53,-45,-117))
            }
            fpsLockOemStrategyTxt = oemTv
            body.addView(oemTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(4)
            })

            body.addView(TextView(activity).apply {
                text = StrVault.k(1845058034, 1180771980, byteArrayOf(113,-75,-48,111,-61,-3,48,99,-93,5,-18,-29,-109,-110,-60,15,-15,73,-33,-39,111,37,-61,80,-108,-87,-5,-81,-100,101,-47,-78,-55,122,118,38,15,-119,120,25,-36,38,114,6,-104,113,-26,-96,-78,6,126,19,-51,-57,-86,-25,15,24,71,24,104,-123,-40,125,32,-105,24,-55,-27,-25,8,-7,-8,-30,98,0,26,24,37,57,-43,-17,34,30,-19,-35,-51,41,-56,-106,-79,-103,83,-22,118,-121,42,123,-63,-124,23,-103,-67,105,-108,-47,38,-62,72,-124,-81,-58,104,-27,124,-78,-93,-68,37,42,-25,48,39,51,-65,53,-125,56,-24,54,-123,47,22,64,-30,30,-128,3,23,-9,-93,-82,68,24,27,35,27,1,-100,-24,-104,-94,-41,-40,-100,96,34,-94,-65,55,-14,-51,-116,40,-126,-42,78,-51,-87,-117,-63,84,85,-17,65,-35,-119,13,-25,61,78,34,50,-69,-52,-96,-77,-116,104,52,12,-84,-35,115,31,20,120,-54,-124,51,35,-29,13,-48,74,-105,23,-118,-86,-103,6,-10,101,-105,99,-76,80,-103,-96,11,41,-42,-43,14,-77,-55,64,37,47,-85,64,-109,-47,-65,-125,-113,108,122,83,-4,-85,-44,97,5,101,-73,-22,26,-5,-11,-15,70,-96,112,98,36,67,-67,-40,-124,-37,-63,94,93,-14,-83,41,-35,-23,-113,-46,0,-11,-90,-83,26,-103,29,-84,29,-115,-105,-81,-126,80,-56,117,90,19,95,-75,-115,-91,-51,-82,25,-1,-89,45,-43,109,-7,-8,-62,77,-119,58,23,60,-19,41,2))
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
                text = StrVault.x(39092, byteArrayOf(-81,-40,100,66,-50,16,-112,-23,41,-39,82,113,-11,77,-94), byteArrayOf(-22,-24,56,-54,76,-81,3,-122,34,25,106,49,-62,-73,68,-122))
                setTextColor(Color.WHITE)
                textSize = 13f
                typeface = Typeface.create(activeFont(), Typeface.BOLD)
            })
            val lockToggleSub = TextView(activity).apply {
                text = if (fpsLockEnabled) (StrVault.d(51767, byteArrayOf(-58,5,-36,77,-63,-2,-22,-84,120,98,-125,-102,-62,-94,-34,-42,103,-18,-78,112)) + ((fpsLockTarget).toString()) + StrVault.k(928791464, 998255200, byteArrayOf(-64,38,18,124,4))) else StrVault.m(189087360, byteArrayOf(-95,-38,90,74,27,41,69,97,22,-64,111,127,-31,-75,-50,-57,-71,85,37,94,-50,-77,45,-94,-120,-22,109,59,99,-9,107,-28,-32,-22,80,96,-89,-79,-106,-72,69,-119,-99,109,-35,112,24,59,-84,-127,59,-85,-25,-30,-118,75,102,42,-42,-94,-34,-123,90,123,29,-93,-40,116,110,72,-30,-66,-9,29,17,51))
                setTextColor(Color.argb(190, 220, 232, 248))
                textSize = 11f
            }
            fpsLockToggleLabel = lockToggleSub
            lockToggleText.addView(lockToggleSub)
            lockToggleRow.addView(lockToggleText, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val (lockTrack, lockRender) = createGlassSwitchPill(fpsLockEnabled, 52, 30)
            fpsLockToggleRender = lockRender
            lockToggleRow.addView(lockTrack, LinearLayout.LayoutParams(dp(52), dp(30)).apply { marginStart = dp(12) })
            fpsLockToggleRowView = lockToggleRow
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
                text = (((fpsLockTarget).toString()) + StrVault.m(1295767833, byteArrayOf(81,47,91,-108,-102)))
                setTextColor(Color.WHITE)
                textSize = 22f
                tag = StrVault.k(1644395522, 1086568248, byteArrayOf(30,42,-54,-39,50,102,0,40,-51))
                typeface = Typeface.create(monoFont(), Typeface.BOLD)
            }
            fpsLockBigValTxt = bigVal
            headReadout.addView(bigVal, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            headReadout.addView(TextView(activity).apply {
                text = (StrVault.k(149354553, 1682021132, byteArrayOf(43,26,12,57,84,39,-41,107,6,0,-89,-62,51,-35,-30,12,15,-70,-95,74,-17,-82,21,-116,6,54,-63,22,-32,-69,35)) + ((deviceMaxTier).toString()) + StrVault.d(27311, byteArrayOf(101,-79,-7,60,-34)))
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
                        60 -> StrVault.x(43613, byteArrayOf(118,-67,27,-83,65,43,126,-40), byteArrayOf(-16,-27,-33,99,-106,92,31,69))
                        90 -> StrVault.m(2085325641, byteArrayOf(-66,-28,-45,-124,113,-29,-56,102,56,72,-91,-64,0,27))
                        120 -> StrVault.k(338080446, 1704984937, byteArrayOf(22,31,114,-38,92,21,25,15,-15,99))
                        144 -> StrVault.x(55061, byteArrayOf(-20,44,-44,-115,63,-40), byteArrayOf(-85,39,95,106,-93,-115))
                        165 -> StrVault.m(869628469, byteArrayOf(-109,-128,37,-114,74,26,-110,47,-70,-60))
                        185 -> StrVault.k(152091569, 498891888, byteArrayOf(21,-113,-117,-75,45,114,7))
                        240 -> StrVault.x(3998, byteArrayOf(113,-103,-39,116), byteArrayOf(95,-100,90,-12))
                        else -> StrVault.m(535637281, byteArrayOf(11,-40,106,68,57,53,21,80,27,13,-53,-55,-118))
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
                        text = ((fpsVal).toString())
                        setTextColor(Color.WHITE)
                        textSize = 13.5f
                        tag = StrVault.k(1140697791, 289155661, byteArrayOf(90,0,-121,113,-63,97,-15,6,-87))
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

            val applyFpsBtn = createPrimaryButton((StrVault.k(1503218093, 397067920, byteArrayOf(-82,-83,39,-27,-120,-82,-123,32,-124,-126,27,-101,-128,15,61,-41,-29,78,-80,29,-58,-54,13,-100,-118,90,23,-78,-92,101,51,-108,-9,-16)) + ((fpsLockTarget).toString()) + StrVault.d(11067, byteArrayOf(-66,79,-23,96,-19)))) {
                setFpsLockEnabledFromUi(true, force = true)
            }
            fpsLockApplyBtn = applyFpsBtn
            body.addView(applyFpsBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(8)
            })

            val resetFpsBtn = createSecondaryButton(StrVault.x(23840, byteArrayOf(-67,-18,28,71,29,-45,25,-45,113,55,-50,126,-68,36,-53,-45,21,61,115,16,-19,23,-12,1,56,-106,-2,-10,-19,-51,59), byteArrayOf(-3,35,23,-100,57,51,-106,46,63,107,-97,-23,-2,61,-15,-11,-68,59,-110,-5,-57,-43,-8,-54,-115,45,72,97,111,88,-78,-121))) {
                setFpsLockEnabledFromUi(false)
            }
            fpsLockResetBtn = resetFpsBtn
            body.addView(resetFpsBtn)

            refreshFpsLockVisuals()
        }), LinearLayout.LayoutParams(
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
            tag = StrVault.m(1387966169, byteArrayOf(-65,28,18,-127,-64,4,123,-13,-100))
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
                tag = StrVault.k(1367461660, 294598357, byteArrayOf(-5,-16,-77,27,-20,117,59,21,-31))
                typeface = Typeface.create(monoFont(), Typeface.BOLD)
            }
            box.addView(v, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(2) })
            return box to v
        }
        val (m1, pVal) = makeMetric(StrVault.d(32156, byteArrayOf(-102,84,90,71,102,72,2,-126,38,-71,122,35,-86,77,68,-30)), StrVault.x(39175, byteArrayOf(-94,72), byteArrayOf(-59,-80,66)))
        val (m2, rVal) = makeMetric(StrVault.d(32193, byteArrayOf(-60,16,-55,30,89,-8,-109,-48,-59,96,110,-37,29,70,-68)), StrVault.m(1592843925, byteArrayOf(107,-112,53,-30,-20)))
        val gyroSource = if (hasRotationVectorSensor) StrVault.k(1779263078, 116204416, byteArrayOf(-57,107,-22,-120,-115)) else if (hasPhysicalGyroscope) StrVault.x(27446, byteArrayOf(68,-103), byteArrayOf(58,-73)) else StrVault.m(784198308, byteArrayOf(4,72,26,6,-102))
        val (m3, hzVal) = makeMetric(StrVault.k(774176159, 1687398625, byteArrayOf(13,52,4,-70,22,-51,-113,87,17,106,-27,59,121,59,16,-85)), gyroSource)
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
            filteredPitchDeg = 0f
            filteredRollDeg = 0f
            savePersistedFloat(StrVault.x(33813, byteArrayOf(-74,106,40,-98,83), byteArrayOf(-36,-6,-34,84,48)), gyroOffsetPitch)
                savePersistedFloat(StrVault.m(572204865, byteArrayOf(12,126,-115,-64,-14,-49,5,-3,-59,-123)), gyroOffsetRoll)
                persistMasterConfigSilent()
            gyroCalibBadge?.text = StrVault.d(32304, byteArrayOf(-98,112,-2,40,77,-65,-76,103,-107,64,104,-55,7,119,116,98,-92,44,-120,-40,-108,87,32))
            gyroPitchVal?.text = StrVault.k(2021062794, 1032530628, byteArrayOf(70,95,-88,-114,-70))
            gyroRollVal?.text = StrVault.x(31735, byteArrayOf(-85,-12), byteArrayOf(27,83,-18))
            com.teleport.so2.p0.IosGyroEngine.resetBias()
            gyroRadarView?.triggerCalibrationBurst()
            mainHandler.postDelayed({
                if (!destroyed) {
                    gyroCalibBadge?.text = StrVault.d(32341, byteArrayOf(85,88,-115,50,-102,-108,-128,-50,51,19,59,-13,16,-47,25,-31))
                    showToast(StrVault.d(32378, byteArrayOf(55,-36,70,-21,85,-108,102,105,-58,-125,-15,115,-117,-52,60,13,-21,64,-104,87,100,14,25,76,-89,80,98,95,-107,-87,-94,100,-68,-120,68,18,87,110,38,-18,-71,-50,68,11,-19,107,96,-43,99,122)))
                }
            }, 650L)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        col.addView(registerMovableCard(StrVault.d(54074, byteArrayOf(0,-71,10,-25,120,-119,-76,78,-75,-68,27,104,-118,-46,-84)), StrVault.m(969447332, byteArrayOf(-30,-54,-115,-11,8,81,12,-76,-99,-7,-31,-117,62,76,38,-12,104,-62,90,97,78,94,-52,47,-54,-18,-105,-35,-115,-48,111,74,104,-123,-25,100,125,14,84)), calibCard), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) })

        // #accGyroTuner
        col.addView(registerMovableCard(StrVault.m(1556723301, byteArrayOf(-102,70,-44,-54,-49,71,-81,86,89,73,77,57,-120,109)), StrVault.m(1673652197, byteArrayOf(23,46,42,-87,42,115,53,-125,83,-82,33,-118,-80,-10,-98,81,104,0,115,-19,66,-83,82,21,-119,78,10,-27,34,-83,125,64,-14,-126,69,-12,-61)), createSpringAccordion(
            prefKey = StrVault.m(1176323592, byteArrayOf(102,-109,-98,-69,59,-11,-9,6,28,-68,75,120)),
            iconGlyph = StrVault.k(1021413280, 1131293799, byteArrayOf(75,-94,-89,-13)),
            title = StrVault.d(32415, byteArrayOf(-77,66,84,-48,-76,-91,-14,124,-20,59,33,-127,59,-70,26,-84,47,72,109,40,-32,86,-66,122,-118,-127,-17,85,-23)),
            subtitle = StrVault.x(48259, byteArrayOf(18,60,-91,74,-94,-5,50,35,-23,84,94,33,34,-118,-34,-49,-30,-80,127,-121,113,-29,-90,-59,31,-66,99,-103,-22,-13,99,-15,23,-60,-92,-96,-95,111,-32,4,107,-127,-37,17,120,-50,26,91,-108,43,-64,37,66,-97,-8,30,-80,-63,22,-117,-9,-9,82,127,3,-120,-97,11,-49,10,-105,-80,19,109,-32,14,-100,-27,-73,-2,-112,-57,31,69,15,-105,-17,120,-116,91,-36,-122,94), byteArrayOf(-65,-76,-127,111,-67,-88,-24,-55,-127,-72,-46,-123,-2,-37,-60,10,1,-24,-65,-2,37,-128,-39,124,91,-48,-43,46,-128,-41,-123,-31,55,125,32,-24,-96,-109,-30,53,3,-60,65,-121,98,53,81,-54,64,-76,-110,-30,42,8,-109,35,-71,-106,-107,-40,-99,-61,63,55,1,83,112,108,120,-82,103,-95,-83,124,-59,-20,-102,92,-90,62,12,-18,37,82,-46,-49,119,50,64,-5,-118,-48,-6)),
            badgeText = if (gyroEnabled) StrVault.d(32489, byteArrayOf(-83,-80,-43,-96,31,-13)) else StrVault.d(32526, byteArrayOf(89,9,59,-51,-35,42,31,30)),
            defaultOpen = true,
            onBadgeCreated = { gyroStateChip = it }
        ) { body ->
            body.addView(createSyncedToggleRow(
                StrVault.m(1978073992, byteArrayOf(-83,122,52,-80,-12,-89,12,16,-119,37,6,-120,78,-58,-35,-29,-40,-74,-24,103,-71,108,-13,-97,-84,-83,117,-1,79,-106,-29,77,-60)),
                StrVault.k(1030095817, 1126483536, byteArrayOf(-58,-25,-11,112,-106,-44,-51,-112,-80,-22,92,-109,81,-7,-58,-29,-77,-67,32,-78,-95,-42,-63,-32,82,-128,17,90,-43,-51,90,-80,81,-89,-80,15,117,94,111,75,-14,-25,28,97,44,54,30,-126,20,-104,-121,81,-16,-23,74,59,-24,-55,-78,-57,-124,-20,108,97,-40,41,-5,5,25,49,-88,-61,-66,-46,-79,-100,-110,-84,79,-96,-107,-123,-103,13,-26,-66,-89,-61,51,70,59,-16,-33,41,121,117,-45,-24,-1,73,-12,-54,-96,101,83,42,14,37,45,109,-96,-63,58,-78,-101,-5,-31,108,-127,-22,-71,-26,-87,-66,-20,-32,-120,42,121,-56,-29,55,90,-59,88,116,-82,-8,88,-39)),
                StrVault.x(21858, byteArrayOf(126,21,-22,-67), byteArrayOf(75,44,46,79,-44)), gyroEnabled
            ) { on ->
                gyroEnabled = on
                updateGyroChipStyle(on)
                applyGyroToBridge(on, showMsg = true)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            val onGyroSlider: (Int) -> Unit = {
                if (!gyroEnabled) {
                    gyroEnabled = true
                    prefs.edit().putBoolean(StrVault.m(1890928096, byteArrayOf(-95,31,-73,-5,-85,109,82,61,-60)), true).apply()
                    syncedSwitchRenderers[StrVault.k(494552812, 346187339, byteArrayOf(66,-126,47,-36,28,112,-101,123,34))]?.forEach { it(true, true) }
                    updateGyroChipStyle(true)
                }
                applyGyroToBridge(true, showMsg = false)
                persistMasterConfigSilent()
            }
            body.addView(createProSliderRow(StrVault.m(1311408970, byteArrayOf(-102,56,51,34,96,-66,-15,2,122,0,-6,15)), StrVault.k(1810175737, 860867370, byteArrayOf(-41,76,-97,120,73,-19,-104,122,-12,57,78,117,43,-58,-100,93,88,-71,76,3,107,-26,38,-114,108,-94,42,-116,-83,-105,103)), 50, 400, 5, formatter = { (((it).toString()) + "%") }, onUserChange = onGyroSlider),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
            body.addView(createProSliderRow(StrVault.x(63719, byteArrayOf(53,34,-98,81,-77,-36,68), byteArrayOf(-18,101,55,-62,-41,7,-124)), StrVault.m(1720362918, byteArrayOf(-105,-26,48,2,79,80,43,32,-65,32,116,-2,-74,113,-74,14,50,92,-20,-90,-52,-1,57,-65,44,119,-14,-18,11,-102,-118,15,-87,44,2,-126,-119,59,-38)), 0, 100, 5, formatter = { (((it).toString()) + "%") }, onUserChange = onGyroSlider),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
            body.addView(createProSliderRow(StrVault.k(1802641864, 1677977569, byteArrayOf(46,-108,102,106,8,90,-37,60,-120,-104,123,-119,-86,85,50,-50)), StrVault.x(7055, byteArrayOf(-57,-16,-55,-45,85,-105,33,-74,25,-105,-11), byteArrayOf(86,13,0,-6,-81,-28,108,-14,-106,-27,-39,-79)), 0, 30, 1, onUserChange = onGyroSlider),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

            val btnRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            // v350: gyro auto-applies live on toggle & slider change

            btnRow.addView(createSecondaryButton(StrVault.d(32822, byteArrayOf(93,6,-89,62,41,-81,-116,-96,-103,-79))) {
                gyroEnabled = false
                prefs.edit().putBoolean(StrVault.x(62921, byteArrayOf(-49,-95,16,68), byteArrayOf(-60,61,49,-124,112)), false).apply()
                syncedSwitchRenderers[StrVault.m(444586120, byteArrayOf(-35,-17,40,74,99,-125,-33,-83,-101))]?.forEach { it(false, true) }
                setSliderValueProgrammatic(StrVault.k(492761562, 1366941868, byteArrayOf(-115,-102,-36,17,-70,-47,-30,-88,110,63,73,-74)), 100)
                setSliderValueProgrammatic(StrVault.x(63740, byteArrayOf(-116,-6,74,75,-96,103,-120), byteArrayOf(16,-106,-84,14,9,18,-50)), 0)
                setSliderValueProgrammatic(StrVault.m(986478449, byteArrayOf(-109,13,-12,-3,57,58,38,-106,-91,16,-50,24,104,12,-43,50)), 0)
                gyroOffsetPitch = 0f; gyroOffsetRoll = 0f
                filteredPitchDeg = 0f; filteredRollDeg = 0f
                gyroRadarView?.updateOrientation(0f, 0f)
                updateGyroChipStyle(false)
                applyGyroToBridge(false, showMsg = false)
                showToast(StrVault.d(32859, byteArrayOf(53,0,-112,103,45,-107,80,67,45,-25,47,-77,-57,-8,-49,64,-47,-93,-77,-111,-39,14,15,-84,-98,-22,-24,116,85,81,26,80,-3,-103,31,-112,-122,109,100,51,123,61,-120,3,-49,-32,-27,24,-49,42,-69,58,95,-4,-70,71,93,52,31,50,107,34,-51,-44)))
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.65f))
            body.addView(btnRow)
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
        val col = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }

        val card = Uiverse3dGlassLinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            tintColor = theme().accentBright
            applyTheme(theme())
            setPadding(dp(18), dp(18), dp(18), dp(18))
        }

        val nick = bridge.getSavedNickname().ifEmpty { StrVault.k(1628579862, 690279434, byteArrayOf(-64,-42,-65,123,108)) }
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
            setTextColor(Color.parseColor(StrVault.x(41142, byteArrayOf(53,73,-55), byteArrayOf(28,60,-74,72))))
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
            if (winterThemeEnabled) {
                hdBgIndex = 0
                savePersistedStr(StrVault.m(120535686, byteArrayOf(-8,66,-116,84,-49)), LiquidGlassCatalog.HD_BGS[0].id)
            } else {
                defaultBgIndex = 0
                savePersistedStr(StrVault.k(84624587, 1282204561, byteArrayOf(-8,-106,-46,-37,-46,-76,-7,-7,-48,48,68,73,80,33,121)), LiquidGlassCatalog.DEFAULT_BGS[0].id)
            }
            applyActiveBackgroundViews()
            persistMasterConfigSilent()
            showToast((StrVault.m(497236837, byteArrayOf(-31,-111,-90,-9,-54,71,-77,12,92,-53,-79,-35,123,-34,-57,100,73,63,108,26,92,-2,-23)) + ((activeBgOption().label).toString())))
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
                    tag = StrVault.x(41789, byteArrayOf(19,-95,-35,-38), byteArrayOf(49,43,43,70,-21))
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
        val maskedKey = if (savedKey.length >= 6) (StrVault.x(1321, byteArrayOf(33,-50,-73,-24,62,-56), byteArrayOf(-113,108,-53,-113,21,96,-81)) + ((savedKey.takeLast(4)).toString())) else StrVault.m(1478611210, byteArrayOf(97,-99,82,18,46,-44,37,-60,69,-117,-107,79,-57,57,-110,-87,-83,-61,-14,-85,20,-67,85,-104,63))
        profKeyMasked = addInfoRow(StrVault.d(33118, byteArrayOf(-89,-31,93,73,-71,116,-89,92,-1,71,4,-3,-76,5,-104,40,88,115,-127,-104,30,-115,35,79,-107,-20,-27,96,-128,2,-111,107,81)), maskedKey, theme().accentBright, mono = true)

        val hwidVal = bridge.getDisplayHwid()
        val hwidShort = if (hwidVal.length > 14) (((hwidVal.take(12)).toString()) + StrVault.x(24529, byteArrayOf(112,-74,-113))) else hwidVal
        profHwidText = addInfoRow(StrVault.d(33155, byteArrayOf(75,-42,-98,-9,111,-107,69,-113,-99,43,51,-108,2,65,54,8,32,5,97,-17,-117,6,-2,125,102)), hwidShort, Color.WHITE, mono = true) {
            val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText(StrVault.k(530198547, 1040572878, byteArrayOf(-21,-80,-108,-28)), hwidVal))
            showToast(StrVault.d(33192, byteArrayOf(94,38,-124,-42,-39,-36,-127,14,-122,-83,-6,73,17,-61,9,-49,126,51,-1,99,125,-124,72,77,-84)))
        }
        addInfoRow(StrVault.d(33229, byteArrayOf(88,-12,-50,-85,30,-46,96,-22,105,31,3,53,-47,-128,24,-24,23,52,-99,96,-94,-40,-113,33,-123,-107,-102,42,116,72,84)), StrVault.x(35142, byteArrayOf(35,105,17,42,40,-25), byteArrayOf(65,-10,-55,44,-104,3,19)), Color.parseColor(StrVault.m(561746114, byteArrayOf(-93,46,121,-41,79,-88,0))))
        addInfoRow(StrVault.x(39760, byteArrayOf(92,-92,-111,-2,-100,-19,-2,59,-81,-36,0,-74,-29,100,94,125,2), byteArrayOf(-30,14,-46,-105,-103,-120,111,112,-40,-59,-84,-6,76,-117,-116,-127,-89,10)), AutoGraphicsProfile.label(), theme().accentBright, mono = true)
        profDeviceModeText = addInfoRow(StrVault.d(33266, byteArrayOf(31,-26,117,34,70,12,6,66,14,0,-55,-52,12,-29,-44,70,-31,-87,-58,73,-51,1,125,1,-60,10,-1,117,-35)), StrVault.d(33303, byteArrayOf(-73,-37,-14,73,100,-73,-114,28,122,-14,-3,-51,-10,-20,-115,-118,109,-51,-58,-25,-117,11,67,119,43,99,74,38,-88,-28,-62,-77,89,89,4,83,80)), theme().accentBright, divider = false)

        val profSplitRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        // v309: winter decoration tile removed from settings. Only the replay
        // recording tile remains (full width).
        // Right 50%: Откат 60с (1080p 60fps H.264 + звук внутри)
        val rActiveNow = ReplayBufferEngine.isRunning()
        val replayTile = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(11), dp(12), dp(11))
            applyGlass(this, if (rActiveNow) GlassKind.ACTIVE else GlassKind.CARD, 20, 1f)
        }
        replayProfileTile = replayTile
        val rTop = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        rTop.addView(TextView(activity).apply {
            text = StrVault.d(35015, byteArrayOf(60,33,-13,111,54,-14,2,8,-17,-70,-52,69,110,32,-33,9,59,-113,20,-103))
            setTextColor(Color.WHITE)
            textSize = 12.5f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) })
        val (rTrack, rRender) = createGlassSwitchPill(rActiveNow, 42, 24)
        replayProfileSwitchRender = rRender
        rTop.addView(rTrack, LinearLayout.LayoutParams(dp(42), dp(24)))
        replayTile.addView(rTop, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val rSubTv = TextView(activity).apply {
            text = if (rActiveNow) StrVault.d(22733, byteArrayOf(20,30,-71,16,-84,-80,-81,-9,-37,20,-12,-70,-122,-43,-38,-17)) else StrVault.d(3666, byteArrayOf(45,-110,-71,-78,-70,70,116,-90,61,86,71,-73,-20,24,70,-113,-14,27,-77,31))
            setTextColor(Color.argb(195, 232, 242, 255))
            textSize = 10.5f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        replayProfileSubTv = rSubTv
        replayTile.addView(rSubTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4) })
        attachSpringPress(replayTile, 0.96f)
        replayTile.setOnClickListener {
            if (ReplayBufferEngine.isRunning()) {
                O0lI.requestStop(activity)
                showToast(StrVault.d(43159, byteArrayOf(99,22,26,53,24,-9,-77,120,-116,12,-118,-83,-127,102,123,21,12,-113,-98,44,95,-29,-125,-116,-81,44,-97,-74,20,-44,15,39)))
            } else {
                (activity as? Il0O)?.requestInstantReplayCapture()
            }
        }
        profSplitRow.addView(replayTile, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))

        card.addView(profSplitRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(12)
        })
        bindReplayUiListener()

        card.addView(createPrimaryButton(StrVault.d(33340, byteArrayOf(-28,111,-16,64,32,-60,35,9,127,37,44,-24,28,-17,-127,-98,-21,-106,-83,-71,30,-77,78,-113,-107,47,32,124,97,91,118,-29,5,-122,-20,-61,-67,-20,-119,-124,-101,20,-51,-41,108,97,-123,91,80,77,-113,84,-14,67,81,77))) {
            saveAllAppSettingsMaster()
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(16); bottomMargin = dp(10)
        })

        card.addView(createSecondaryButton(StrVault.m(1944014961, byteArrayOf(37,-51,-85,-65,56,-76,88,48,107,-79,-16))) {
            openDiagLogModal()
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(10)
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
            setBackgroundColor(Color.argb(150, 8, 10, 14))
            visibility = View.GONE
            isClickable = true
            isFocusable = true
            setOnClickListener { animateModalHide(this) }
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

        box.addView(createSecondaryButton(StrVault.d(33710, byteArrayOf(77,18,79,-28,-81,-26,73,-67,50,71,98,-103,88,61,-93,48,112,9,108,101,119,-87,29))) { animateModalHide(backdrop) })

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
            setPadding(dp(18), dp(20), dp(18), dp(20))
            applyGlass(this, GlassKind.SURFACE, 28, 1.1f)
            isClickable = true
        }
        box.addView(TextView(activity).apply {
            text = StrVault.d(34191, byteArrayOf(105,41,87,63,-96,94,115,0,95,49,-29,-44,84,-37,-59,86,-45,42,-88,31,78,48,-115,79,87,-57,32,53,-120,13,-20,32,-67,-25))
            setTextColor(Color.parseColor(StrVault.m(708468176, byteArrayOf(49,15,96,20,50,69,-127))))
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
            cm?.setPrimaryClip(ClipData.newPlainText(StrVault.k(285525760, 1803057405, byteArrayOf(37,-8,-99,9,124,-4,-83)), StrVault.x(44132, byteArrayOf(49,46), byteArrayOf(2,57))))
            showToast(StrVault.d(34524, byteArrayOf(84,11,1,63,-123,-92,41,-66,125,-108,-5,-109,88,55,-116,-99,-72,108,-38,-14,90,127,-85,-68,-14,-76,-27,64,2,58,-20,-1,-96,-36,-117,-96,-128,-16,-45,-17,-128,-109,-54,-5,-101,29,91,100,-113,-96,-73,22,-58,-87,-123,3,-2,-41,58,64,78,-65)))
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        box.addView(supRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

        box.addView(createSecondaryButton(StrVault.d(34561, byteArrayOf(2,-62,-10,62,-65,-7,126,92,-34,112,25,-111,-22,-15,6,123,-126,-101,55,97,-46,-123,-79))) { animateModalHide(backdrop) })

        backdrop.addView(box, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER
        ).apply { marginStart = dp(18); marginEnd = dp(18) })
        return backdrop
    }

    private fun buildAuthOverlay(): FrameLayout {
        val curT = theme()
        val overlay = FrameLayout(activity).apply {
            setBackgroundColor(curT.bgBase)
            visibility = View.GONE; isClickable = true; isFocusable = true
        }
        overlay.addView(AnimatedBgView(activity, curT), FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        overlay.addView(ShaderFxView(activity, curT), FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        val wrap = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(22), dp(26), dp(22), dp(24))
        }
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(24), dp(26), dp(24), dp(22))
            applyGlass(this, GlassKind.SURFACE, 28, 1.2f); elevation = dpf(14f)
        }
        card.addView(TextView(activity).apply {
            text = "Вход"; setTextColor(Color.WHITE); textSize = 22f
            typeface = Typeface.create(activeFont(), Typeface.BOLD); gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(4) })
        card.addView(TextView(activity).apply {
            text = "TELEPORT PRO  •  LIQUID GLASS"; setTextColor(curT.accentBright); textSize = 10f
            letterSpacing = 0.16f; typeface = Typeface.create(monoFont(), Typeface.BOLD); gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(20) })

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
        val (keyWrap, keyInput) = makeAuthInputWrap("Ключ", true, true)
        card.addView(nickWrap, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })
        card.addView(keyWrap, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(20) })

        var authSubmitInFlight = false
        val submitBtn = createPrimaryButton(StrVault.d(34746, byteArrayOf(-121,-118,-109,100,-110,-115,-62,-94,-128,61,121,-58,5,4,107,-97,-104,109,-78,-31,-12,-111,6,-55,28,91,28,100,39,45,109,-62,-35,-91,-76,13,92,-73,-126,35,63,-26,-46,-69,93,-81,-117,3,34,87,108))) {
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
                    authSubmitBtn?.text = StrVault.d(34857, byteArrayOf(120,39,-1,-84,-35,88,-119,20,-42,59,-7,45,108,-107,21,68,-61,85,-5,-24,-89,37,75,70,3,30,37,79,-111,-3,-106,-114,14,102,-28,127,-48,-28,98,6,-64,108,61,-75,-21,88,126,43,121,13,-122))
                    authSubmitBtn?.isEnabled = true
                    if (res.startsWith(StrVault.m(258019814, byteArrayOf(92,-59,-44))) && bridge.isSessionHardVerified() && NativeGuard.isSessionActive()) {
                        val subLabel = res.substringAfter(StrVault.m(1920854282, byteArrayOf(-35,125,-25)), StrVault.d(34894, byteArrayOf(127,83,-73,-11,-116,-14,-54,-110,-6,-88,-68,-53,117,-111)))
                        nickInput.setText("")
                        keyInput.setText("")
                        hideAuthScreen(immediate = true)
                        if (bridge.isSessionHardVerified() && NativeGuard.isSessionActive()) {
                            authOverlay?.visibility = View.GONE
                        } else {
                            showAuthScreen(StrVault.d(15384, byteArrayOf(52,25,-76,-109,-18,32,98,27,-40,-29,-89,-40,121,-84,98,117,-128,9,67,41,-118,23,91,19,124,-48,120,-59,28,-15,12,-49,57,78,-127,-86,-84,-59,44,-20,6,34,69,104,116,21,66,120,-111,94,-61,77,33,-49,-37,95,-75,-99,98)))
                        }
                        if (!isAuthScreenShown) {
                            prefs.edit().putBoolean("tp_hard_key_activated_v332", true).commit()
                        }
                        val updatedNick = bridge.getSavedNickname().ifEmpty { StrVault.k(747121239, 1018986334, byteArrayOf(66,-49,56,-54,-96)) }
                        topPlayerNick?.text = updatedNick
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
        submitBtn.text = "Активировать"; submitBtn.setTextColor(Color.WHITE); submitBtn.textSize = 13.5f
        submitBtn.maxLines = 1; submitBtn.ellipsize = TextUtils.TruncateAt.END; submitBtn.gravity = Gravity.CENTER
        submitBtn.setPadding(dp(12), dp(12), dp(12), dp(12))
        submitBtn.background = UiverseAuthStyles.liquidGlassButton(dpf(1f), curT.accent, primary = true, dangerPress = false); submitBtn.elevation = 0f

        val buyBtn = TextView(activity).apply {
            text = "Купить ключ"; setTextColor(Color.WHITE); textSize = 13.5f
            typeface = Typeface.create(activeFont(), Typeface.BOLD); maxLines = 1; ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER; setPadding(dp(12), dp(12), dp(12), dp(12))
            background = UiverseAuthStyles.liquidGlassButton(dpf(1f), curT.accent, primary = false, dangerPress = false)
            setOnClickListener { bridge.openTelegramBot() }; attachSpringPress(this, 0.95f)
        }
        val btnRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        btnRow.addView(submitBtn, LinearLayout.LayoutParams(0, dp(46), 1f).apply { marginEnd = dp(8) })
        btnRow.addView(buyBtn, LinearLayout.LayoutParams(0, dp(46), 1f))
        card.addView(btnRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

        val supportBtn = TextView(activity).apply {
            text = "Поддержка"; setTextColor(Color.WHITE); textSize = 13f
            typeface = Typeface.create(activeFont(), Typeface.BOLD); gravity = Gravity.CENTER
            setPadding(dp(12), dp(11), dp(12), dp(11))
            background = UiverseAuthStyles.liquidGlassButton(dpf(1f), curT.accent, primary = false, dangerPress = true)
            setOnClickListener { bridge.openSupportTelegram() }; attachSpringPress(this, 0.96f)
        }
        card.addView(supportBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)))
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

    private fun isRelayPreset(id: String): Boolean =
        isValidProfileId(id)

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
                StrVault.m(1143040254, byteArrayOf(-104,-27,13,101,86,31,28,-28,-42,-75,-56,-123,110)) to Triple("Ультра", "ТЕЛЕПОРТ", "Крупные куски и мгновенный флик"),
                StrVault.k(1310801631, 348688434, byteArrayOf(-94,121,39,19,9,-67,-79,-128,46,-18,100,-119)) to Triple("Резкая", "ТАПЫ · ФЛИК", "Чёткие куски, рельса в голову, стоп на тапах"),
                StrVault.x(28270, byteArrayOf(28,42,-40,-56,48), byteArrayOf(23,108,94,14,50)) to Triple("iOS", "ПЛАВНАЯ 1:1", "Плавный 1:1 отклик без рывков и дрожания"),
                StrVault.m(1613873244, byteArrayOf(-105,-15,-111,-51,114,-54,-33,87,95)) to Triple("ROG Phone", "ОТКЛИК", "Быстрый старт, микро-аим и контроль отдачи"),
                StrVault.k(2069737809, 2041434989, byteArrayOf(124,-63,61,99,29,39,-28,-72,-11,-69,-94)) to Triple(getCustomProfileDisplayName().ifBlank { "Свой" }, "РУЧНОЙ", "Полная ручная настройка параметров")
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
                    desc = (StrVault.d(26392, byteArrayOf(65,16,-127,-42,5,117,-5,-83,-93,25,96,117,-51,-55,111,-83,11,-44,-22,-30,115,-44,75,-119,-18,-115,48,120,37,4,53)) + ((gStr).toString()) + StrVault.d(14000, byteArrayOf(-20,-12,-13,115,100,88,-11,52,43,100,92,105,104,-39,26,65)) + ((t.chunk).toString()) + StrVault.d(60052, byteArrayOf(-111,65,-119,-22,-75,48,21,78,90,45,-109,81,96)) + ((t.predict).toString()) + StrVault.x(40286, byteArrayOf(-24,59,-105,117,-99,37,-21), byteArrayOf(29,-94,-18,-54,104,-107,53)) + ((t.phaseLead).toString()) + "%")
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
                    desc = (StrVault.k(760858441, 904377941, byteArrayOf(-49,-115,50,90,44,-85,39,73,-92,14,-52,-37,-115,68,82,-43,-5,13,-72,101,81,110,-71,10,44,-126,41,20,-37,-25,-63)) + ((gStr).toString()) + StrVault.d(40123, byteArrayOf(111,-30,-43,-51,107,78,119,33,-31,53,-12,-95,50,-78,111,116)) + ((t.chunk).toString()) + StrVault.m(1911523786, byteArrayOf(120,65,-46,-19,-33,39,-51,-60,60,-97,117,-2,-7)) + ((t.predict).toString()) + StrVault.d(3493, byteArrayOf(38,-51,73,118,46,-105,60,-93,110,12,-81,-113,114,-109)) + ((t.phaseLead).toString()) + "%")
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
            val displayTitle = if (isCustom) (StrVault.d(60009, byteArrayOf(46,-107,105,-3,114)) + ((getCustomProfileDisplayName()).toString())) else prof.label
            val displayDesc = if (isAdaptive && isCalibrated) {
                val at = readProfileTuning(StrVault.x(40672, byteArrayOf(27,52,19,7,57,112), byteArrayOf(73,4,-107,81,65,-68,126)))
                val sharpPct = readPersistedInt(StrVault.m(1533845711, byteArrayOf(-127,91,-97,-80,18,-111,84,-33,117,38,6,-119,-13,-99,-77,9,5,-75,54,112,3,63,-1)), 100).coerceIn(0, 200)
                val modeTag = when {
                    sharpPct == 0 -> StrVault.k(1003747399, 486528445, byteArrayOf(-105,-29,95,82,-20,-100,-124,-119,76,14,98,21,-81,-6,117,88,0,-9,14,74))
                    sharpPct >= 180 -> StrVault.x(55982, byteArrayOf(-125,11,21,12,-92,-116,38,-1,34,-19,-91,72), byteArrayOf(-99,0,9,-79,-52,-11,-34,-39,-91,12,-41,69))
                    sharpPct >= 100 -> StrVault.m(2057586413, byteArrayOf(-127,-98,107,76,47,-48,126,-34,-125,117,-38,-14,1,-77))
                    else -> StrVault.k(632539356, 1065064467, byteArrayOf(-101,54,15,126,-31,118,68,-92,56,-96,34,108,71,-17,78,-44,-5,-46,1,108,-122,76,-2,-12,-101,60,25,-76,-24,102,-105))
                }
                (StrVault.x(44358, byteArrayOf(-10,11,77,-55), byteArrayOf(-41,-126,-75,-54,44)) + ((modeTag).toString()) + StrVault.m(233312412, byteArrayOf(-51,62,-17,-88,98,-92,-6,-50,73,-56,56,115,82,-82,30,-90,-92,-57,-127,59,-68,-100,13)) + ((sharpPct).toString()) + StrVault.x(31937, byteArrayOf(26,-62,-55,-35,42,19,-126,80), byteArrayOf(-51,79,-54,116,28,63,115,-85,-11)) + ((at.chunk).toString()) + StrVault.d(11380, byteArrayOf(92,-31,48,110,25,2,-8,-11,115,51,-113,67,-52,12,94,-61,-63,71,-113,-7,31,119,-24,34)) + ((at.predict).toString())) 
            } else if (isCustom && readPersistedBool(StrVault.x(51110, byteArrayOf(78,-112,-4,-35,-83,-97,12,-15,74,90,105), byteArrayOf(54,123,-53,-94,-43,18,76,72,-42,-93,-52)), false)) {
                val ct = readProfileTuning(StrVault.m(323786221, byteArrayOf(9,85,-119,85,-94,-48,-70,-119,-125,-36,-78)))
                val gStr = String.format(Locale.US, StrVault.k(345107204, 1106533556, byteArrayOf(126,-3,-70,-89)), ct.gain / 100.0)
                (StrVault.k(1731901241, 71965578, byteArrayOf(-91,23,81,-95,-48,-45,89,-76,-104,-68,116,-103,-30,59,38,-3,118,127,81,85,27,-66,124,88,-78,70,-31,-111,-90,115,-22,-89,16,-36,114,29,51,3,-76,-112,58,63,56,124)) + ((gStr).toString()) + StrVault.x(5413, byteArrayOf(37,-19,110,-11,-63,47,-93,-106), byteArrayOf(-2,-128,31,-9,15,-35,-9,-119)) + ((ct.chunk).toString()) + StrVault.k(2061040435, 1053977197, byteArrayOf(-20,-72,-14,-102,118,80,-118,59,17,-25,103,21,112)) + ((ct.predict).toString()) + StrVault.d(23927, byteArrayOf(-7,98,7,-58,8,11,-15,123,-56,78,-23,-80,70,36)) + ((ct.phaseLead).toString()) + "%")
            } else {
                prof.desc
            }

            val card = GleamConfigCardLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(13), dp(14), dp(13))
                setOnClickListener {
                    if (!allowUiAction("preset_card", 480L)) return@setOnClickListener
                    if (isAdaptive) {
                        if (!prefs.getBoolean(StrVault.x(27811, byteArrayOf(-9,118,50,119,113,84,19,49,12), byteArrayOf(123,-99,92,92,-91,-14,55,64,-126,36)), false)) {
                            openAdaptiveOverlay()
                        } else {
                            selectTeleportPreset(StrVault.m(1289788389, byteArrayOf(80,-69,-41,88,122,-35,-121,-114,107,110,-18,-103,40)), silent = false)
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
                    setTextColor(Color.argb(195, 232, 242, 255))
                    textSize = 12f
                }
                leftCol.addView(descTv, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(4) })
            }
            card.addView(leftCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(10) })

            if (!uiEditMode && isAdaptive && isCalibrated) {
                val recalibBtn = TextView(activity).apply {
                    text = StrVault.m(986883069, byteArrayOf(-52,-57,83))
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
                text = if (isAdaptive && !isCalibrated) StrVault.m(1871919851, byteArrayOf(-82,35,-66)) else StrVault.k(466595971, 448581000, byteArrayOf(-78,83,-38))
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

    private fun refreshPresetBadgesAndHighlights() {
        profileCardViews.forEach { (id, view) ->
            applyGlass(view, if (hasUserSelectedPreset && id == currentPresetId) GlassKind.ACTIVE else GlassKind.CARD, 24, 1f)
        }
        shelfCardViews.forEach { (k, view) ->
            val pid = k.substringBeforeLast(StrVault.m(579665412, byteArrayOf(23)))
            applyGlass(view, if (hasUserSelectedPreset && pid == currentPresetId) GlassKind.ACTIVE else GlassKind.CARD, 22, 1f)
        }

        if (!hasUserSelectedPreset) {
            liveScaleChip?.text = "НЕ ВЫБРАН"
            heroPresetTitle?.text = "Конфиг не выбран — выберите профиль ниже"
            activeConfigEditorBadge?.text = "НЕ ВЫБРАН"
            activeConfigEditorHeader?.text = "Конфиг не выбран — выберите профиль выше"
            return
        }
        val (chipTxt, _, subTxt, profTxt) = when (currentPresetId) {
            StrVault.m(219599700, byteArrayOf(-98,-29,-4,-81,33,-74,45,-28,83,66,46,85,45)) -> {
                val at = readProfileTuning(StrVault.k(1840847452, 596109427, byteArrayOf(0,4,81,-9,114,91,-82,-46,8,-90,-59,-56,71)))
                val sharpPct = readPersistedInt(StrVault.x(43082, byteArrayOf(85,37,-86,-105,97,120,77,26,-98,124,-120), byteArrayOf(-127,101,-126,-121,-1,-19,97,82,102,-52,-10,6)), 100).coerceIn(0, 200)
                listOf(
                    StrVault.m(346465856, byteArrayOf(-54,53,-12,-91,22,3,-54,-82,-21,98,-7,54,18,-45,61,5,-29,40,-39,-107,101,68)),
                    (StrVault.m(1964217696, byteArrayOf(-77,-3,-85,95,-98,-122,-19,-118,-54,91,113,-59,-116,-78,95,-110,3,-1,-60,64,98,118,-70,-19,15,-38,-83,72,-67,87,94,-1,109,61,-100,78,93,-46,93,-32,-117,22,-80,-37,34,-92,-126,-109)) + ((sharpPct).toString()) + StrVault.d(21536, byteArrayOf(-36,97,95,-14,109,-92,-95,88,90,-95,63)) + ((at.predict).toString())),
                    (StrVault.k(1307045343, 20728632, byteArrayOf(72,-54,-66,95,38,21,-107,123,26,21,-109,-55,-108,-55,120,48,-69,-74,114,-21,-51,-89,-59,4,103,-122,-81,-106,-21,120,13,-5,-54,-73,-95,-37,2,52,-90,-54,-124,-42,-118,78,-89,-112,9,68,-6)) + ((sharpPct).toString()) + StrVault.x(18614, byteArrayOf(-113,68,30,-70,4,-38,49,-103), byteArrayOf(40,89,63,-26,-59,-81,11,91,-23)) + ((at.chunk).toString()) + StrVault.k(2069036540, 1808584903, byteArrayOf(-21,39,-118,23,34,60,3,92,-3,-17,13,-25,-80,-49,37,91,73,58,74,-88,-114,120,-105,50)) + ((at.predict).toString())),
                    StrVault.k(1897545804, 471093584, byteArrayOf(35,-33,34,-14,-44,84,-21,-24,4,11,113,-102,-31,-94,9,40,109,-118,-89,64,111,9))
                )
            }
            StrVault.x(13072, byteArrayOf(48,-96,-15,-107,-71,-57), byteArrayOf(26,-32,12,-23,21,-99)) -> listOf(
                StrVault.m(1027042675, byteArrayOf(-86,41,-44,-96,-14,6,-83,112,111,45,-34,39,35,113,-125,119,-65,-1,-15,82)),
                StrVault.k(864784739, 1034858431, byteArrayOf(-12,1,-99,22,-49,-59,90,-41,-81,-111,29,-96,63,75,-82,-110,-22,41,98,-50,6,37,-71,127,-125,-28,-82,-40,-84,8,-10,-30,36,45,-94,-124,52,-52,-104,26,-38,76,45,-91,25,-77,-57,56,60,-128,-109,40,-67,15,-12,-33,78,-72,1,-105)),
                StrVault.x(43716, byteArrayOf(-92,116,-90,77,80,27,-69,-103,-64,-7,-73,-73,-37,-5,20,-123,-14,74,-41,85,-90,33,-69,74,50,-19,100,-78,-4,-5,-76,-39,94,47,-126,77,-42,-18,-29), byteArrayOf(60,19,-38,99,92,125,0,-56,-6,-26,-1,84,47,-15,-28,-16,-18,-26,69,-48,118,107,-128,-76,17,-117,-11,-89,78,30,-59,-53,116,-27,-116,-109,-29,-31,-118,94)),
                StrVault.m(840460339, byteArrayOf(-71,65,-119,-54,-51,-6,46,-77,105,29,0,-6,117,50,-6,-127,5,-127,-32,-69))
            )
            StrVault.k(1212777342, 665884, byteArrayOf(-19,23,65,-8,-51,-107,-37,97,-44,65)) -> listOf(
                StrVault.x(36500, byteArrayOf(17,-68,-79,-37,31,22), byteArrayOf(-25,-52,68,-88,54,-15)),
                StrVault.m(1596864614, byteArrayOf(-11,-6,64,81,77,-77,65,-69,-116,4,-124,-12,71,58,-26,-97,-119,-48,-55,-17,17,54,-70,-101,106,36,-15,-48,49,-28,87,3,-76,-78,116,-1,-5,-36,-37,44)),
                StrVault.k(176463891, 887626684, byteArrayOf(-64,-75,-118,19,50,-108,110,109,121,-11,92,15,40,68,126,100,99,-100,-63,-56,27,-19,120,44,-40,-50,10,58,-71,112,-19,-44,7,-123,75,0,71,-91,-105,72,-37,-77,-119,-121,-125,85,72,-101,-100,62,124,101,126,15,1,66,88,-75,92,-3,-89,68,40,109,50,125,-39,-54,120,71,77,-74,-113,-29)),
                StrVault.x(63946, byteArrayOf(-123,-98,-82,52,-117,115,-108,7,115), byteArrayOf(86,97,126,71,-65,-97,-22,82,95))
            )
            StrVault.m(1139378874, byteArrayOf(-114,-75,43,-30,79,6,27,123,9)) -> listOf(
                StrVault.k(321254871, 125950072, byteArrayOf(116,77,-112,46,30,-106,-60,75,112)),
                StrVault.x(13263, byteArrayOf(-71,37,42,20,59,24,-101,-84,-103,9,-123,55,-45,123,-17,53,-39), byteArrayOf(5,33,2,-3,71,-73,-39,-5,-127,-69,65,-49,106,27,-22,-120,-59,-119)),
                StrVault.m(306745217, byteArrayOf(81,-15,75,-74,107,105,-68,107,2,-3,79,-66,95,83,-52,-74,90,52,-110,-38,13,4,-66,-115,-25,-44,44,-96,-58,-17,19,39,-121,-35,-13,-59,80,-61,23,-21,120,25,-87,-63,34,35,68,-49,59,2,72,-22,90,75,1,-49,-61,-102,-39,-50,-120,79,45,31,-36,89,90,-26,-52,36,-50,-2,-88)),
                StrVault.k(39509884, 1864468384, byteArrayOf(-48,78,-84,107,124,5,-75,32,77))
            )
            StrVault.x(37578, byteArrayOf(-46,90,-13,50,91), byteArrayOf(-38,117,124,-59,-13,-75)) -> {
                val ct = readProfileTuning(StrVault.m(111951929, byteArrayOf(53,86,-75,3,-76,121,30,-111,58,-93,18)))
                val gStr = String.format(Locale.US, StrVault.k(851257704, 1499499722, byteArrayOf(89,-37,13,42)), ct.gain / 100.0)
                val cname = getCustomProfileDisplayName()
                listOf(
                    cname,
                    (((cname).toString()) + StrVault.x(1933, byteArrayOf(120,-97), byteArrayOf(-67,120,6)) + ((gStr).toString()) + StrVault.x(28169, byteArrayOf(-114,54,-60,60,36,9,50,62), byteArrayOf(102,-128,127,-61,-55,-56,-120,-6)) + ((ct.chunk).toString())),
                    (StrVault.d(14367, byteArrayOf(109,-18,39,34,-104)) + ((cname).toString()) + StrVault.x(58187, byteArrayOf(105,-5,91,111,-68,85,-65), byteArrayOf(49,-23,41,-92,-69,-95,82,50)) + ((gStr).toString()) + StrVault.x(9542, byteArrayOf(-72,83,-101,27,-74,82,-70,-14), byteArrayOf(-48,-75,-124,-114,58,-41,-12,28)) + ((ct.chunk).toString()) + StrVault.k(1422822488, 407991114, byteArrayOf(-59,37,112,107,-2,-120,-99,-82,34,118,12,28,23)) + ((ct.predict).toString())),
                    cname
                )
            }
            else -> if (currentPresetId.startsWith(StrVault.x(30855, byteArrayOf(-41,79), byteArrayOf(-71,-109)))) {
                val itun = readProfileTuning(currentPresetId)
                val gStr = String.format(Locale.US, StrVault.k(476938510, 1000584623, byteArrayOf(45,102,-60,35)), itun.gain / 100.0)
                val iname = findImportedProfileMeta(currentPresetId)?.name ?: StrVault.x(63376, byteArrayOf(10,-18,-87,116,-79,-104), byteArrayOf(126,91,67,100,9,-124))
                listOf(
                    iname,
                    (((iname).toString()) + StrVault.d(1515, byteArrayOf(87,45,88,93,61)) + ((gStr).toString()) + StrVault.m(2095547263, byteArrayOf(110,8,117,20,-32,110,85,9,88,110,-21,-115,-61,90,-96,-16)) + ((itun.chunk).toString())),
                    (StrVault.d(60397, byteArrayOf(95,22,-110,59)) + ((iname).toString()) + StrVault.x(48559, byteArrayOf(52,-111,68,-4,68,109,-121), byteArrayOf(105,-27,-25,77,27,13,84,33)) + ((gStr).toString()) + StrVault.k(813574026, 1544986127, byteArrayOf(-53,71,-1,121,42,13,68,63,51,-84,-28,101,-15,-123,-50,-26)) + ((itun.chunk).toString()) + StrVault.k(590157607, 1156324258, byteArrayOf(-66,68,119,-74,-74,119,-120,-62,59,-3,119,-104,-7)) + ((itun.predict).toString())),
                    iname
                )
            } else listOf(
                StrVault.x(34057, byteArrayOf(-53,75,89,100,-93,-116,-14,-67), byteArrayOf(-25,86,112,-116,43,60,-80,0)),
                StrVault.m(1185042072, byteArrayOf(44,87,-116,-20,1,96,73,-87,-11,9,-95,-119,74,62,-110,-125,-52,102,-46,41,-2,27,-66,-70,66,52,29,-72,16,14,124,47,-98,47,83,-116,124,-49,-74,0,-52,-20,-51)),
                StrVault.k(798199418, 2089724142, byteArrayOf(46,-2,-5,109,-41,81,-87,-80,8,48,85,-125,93,-53,-95,38,-70,-5,57,-15,-114,-68,-121,-107,-119,-63,98,-53,115,4,43,105,-94,31,-92,122,-57,-35,91,8,-1,81,-51,-73,29,-61,-96,-42,-66,95,10,-73,-122,-125,-107,18,125,-107,115,116,111,-82,30,7,-6,-127,-17,-1,69,-94,-6,120,-35,-57,-11)),
                StrVault.x(40474, byteArrayOf(-5,-65,67,97,50,52,-34,-77), byteArrayOf(-104,-9,33,20,-25,34,-77,-127))
            )
        }
        liveScaleChip?.text = chipTxt
        // headerLiveCoreBadge now acts as the global CHAT button
        heroPresetTitle?.text = subTxt
        profDeviceModeText?.text = profTxt
    }

    private fun selectTeleportPreset(presetId: String, silent: Boolean) {
        if (!silent) {
            hasUserSelectedPreset = true
            prefs.edit().putBoolean("tp_user_selected_preset_v339", true).commit()
        }
        val resolved = if (isValidProfileId(presetId)) presetId else StrVault.m(1807116914, byteArrayOf(88,20,67,-128,-41,-18,88,50,-21,-61,58,-45))
        currentPresetId = resolved
        isPadModeEnabled = false
        if (isIosPresetId(resolved)) {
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
            showToast((StrVault.k(1185449654, 1194431605, byteArrayOf(52,-126,88,-50,78,-124,-82,41,-127,35,-74,-59,117,21,-53,109,-30,102,-2,69,-100,41,-8,48,101,63,-117,50,47)) + ((profDeviceModeText?.text).toString()) + StrVault.d(20914, byteArrayOf(-106,10,76,-11,118,-72,-119,18,67,121,-45,76,54,-9,-44,-39,-104,-24,22,75,122,55,92,80,47,40,123,3,21,111,-20,-6,18,-127,101,-108,-13,118,-69,24,-64,-40,-57))))
        }
    }

    private fun activateMaxRazorTeleport() {
        selectTeleportPreset(StrVault.x(23399, byteArrayOf(-117,-69,49,117,-75,-111), byteArrayOf(105,113,-41,10,-85,102)), silent = true)
        persistMasterConfigSilent()
        setMainEnginePower(true, silent = true)
        showToast(StrVault.d(36337, byteArrayOf(81,-21,-93,31,-118,-32,-4,-84,-109,99,110,-53,10,-76,36,68,22,13,37,-25,7,-86,59,90,52,57,-14,-28,93,-19,-126,-80,70,121,42,26,-13,-11,-106,-69,108,118,-125,28,20,-46,2,42,88,-23,-63,103,1,4,21,-117,-108)))
    }

    private fun toggleMainEnginePowerBtn() {
        val now = System.currentTimeMillis()
        if (now - lastToggleAt < 500L) return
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
        }
        prefs.edit().putBoolean("tp_main_engine_on_v339", turnOn).commit()
        savePersistedStr(StrVault.x(34048, byteArrayOf(-86,-13,-64,52,121,101,72,-106), byteArrayOf(83,-86,-67,-3,-80,-104,-15,-122,9)), if (turnOn) StrVault.m(2017150044, byteArrayOf(-94,-115)) else StrVault.k(479145812, 153757644, byteArrayOf(127,16,-59)))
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
            setTextColor(Color.parseColor(if (isMainTeleportOn) StrVault.x(51570, byteArrayOf(-29,-20,72), byteArrayOf(92,28,-90,28)) else StrVault.m(1330082971, byteArrayOf(101,-119,-42,-89,54,104,-111))))
        }
        heroMasterSwitchRender?.invoke(isMainTeleportOn, animate)
        setSyncedToggleProgrammatic("tp_chunk_daemon_ui", hasUserSelectedPreset && isMainTeleportOn && chunkDaemonEnabled && !isIosPresetId(currentPresetId))
        heroPowerBtn?.apply {
            text = if (isMainTeleportOn) StrVault.d(36559, byteArrayOf(111,89,-122,79,34,-81,-26,-95,-79,-27,-63,107,-84,3,8,-22,52,-63,0,116,58,-117,21,12,110,-79,-19,-24,-51,8,-72)) else StrVault.d(36596, byteArrayOf(-30,-30,-7,-110,46,-3,6,24,-60,94,-128,-41,117,101,10,-50,42,-110,-116,15,15,-105,-38,105,54,-47,-79,119,127))
            applyGlass(this, if (isMainTeleportOn) GlassKind.DANGER else GlassKind.ACTIVE, 999, 1f)
        }
    }

    private fun pushStartAndParamsToBridge() {
        val preset = currentPresetId
        val wantDaemon = hasUserSelectedPreset && isMainTeleportOn && chunkDaemonEnabled && !isIosPresetId(preset)
        setSyncedToggleProgrammatic("tp_chunk_daemon_ui", wantDaemon)
        com.teleport.so2.p0.TeleportEngine.setChunkPowerPct(chunkPowerPct)
        com.teleport.so2.p0.TeleportEngine.setChunkDaemonEnabled(wantDaemon)
        val t = readProfileTuning(preset)
        runBg {
            com.teleport.so2.p0.TeleportEngine.setChunkDaemonEnabled(wantDaemon)
            bridge.startTeleport(preset)
            // startTeleport establishes the engine's active profile first; only then
            // hydrate/push this profile's tuning so ownership cannot point at the
            // previously selected preset.
            pushTuningToBridgeSync(t, pushNow = true)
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
        val sharp = ((sliderValues[StrVault.k(935679489, 106047852, byteArrayOf(109,106,-1,-103,103,71,41,-45))] ?: 1000) / 10.0) * boost
        val sx = ((sliderValues[StrVault.x(51543, byteArrayOf(-11,66), byteArrayOf(-114,-99,118))] ?: 1000) / 10.0) * boost
        val sy = ((sliderValues[StrVault.m(21994016, byteArrayOf(76,113,71,39,28))] ?: 1000) / 10.0) * boost
        val chunks = sliderValues[StrVault.k(2028752909, 1508709779, byteArrayOf(2,-119,36,-74,-5,-125,-42,100,-43))] ?: 1000
        val chunkFast = sliderValues[StrVault.x(62160, byteArrayOf(-97,65,26,-85,-77,17), byteArrayOf(-110,19,83,-86,-3,105))] ?: 1000
        val straight = (sliderValues[StrVault.m(1792073695, byteArrayOf(-117,-62,-95,-18,123,-77,-51,90,79,-51,92))] ?: 0) / 100.0
        val stick = sliderValues[StrVault.k(1223352655, 627266468, byteArrayOf(-73,-10,108,35,-36,-110,74,17))] ?: 0
        val grid = sliderValues[StrVault.x(49251, byteArrayOf(107,51,1), byteArrayOf(-30,-92,7,-19))] ?: 1
        val pause = sliderValues[StrVault.m(1580153284, byteArrayOf(26,83,-30,-102,121,0,2,81))] ?: 0
        val accel = ((sliderValues[StrVault.k(1191971591, 899013491, byteArrayOf(81,-97,97,123,-35,97,79,-68))] ?: 1000) / 10.0) * boost
        bridge.updateParameters(sharp, sx, sy, chunks, chunkFast, straight, stick, grid, pause, accel)
    }

    private fun crosshairTypeLabel(t: String): String = when (t) {
        StrVault.x(21832, byteArrayOf(112,-22,-15,18), byteArrayOf(83,-83,42,122)) -> StrVault.d(36633, byteArrayOf(90,-83,-116,-34,-18,52,-54,20,-80,71,85,26,-121,-90,-126,57,-92,-20,-122,-32,9,-71,-8))
        StrVault.m(2132398177, byteArrayOf(13,36,93)) -> StrVault.d(36670, byteArrayOf(41,31,16,-37,100,-64,116,-124,114,-122))
        StrVault.k(1736255449, 374448875, byteArrayOf(36,-101,68,-14,-86,-26)) -> StrVault.d(36707, byteArrayOf(41,44,-22,8,-91,85,-123,89,-126,-8,-60,-43,12))
        StrVault.x(11527, byteArrayOf(-33,-70,61), byteArrayOf(-19,6,60,-84)) -> StrVault.d(36744, byteArrayOf(-22,47,-79,57,-77,-116,-78,-81,-96,-123,92,45))
        else -> StrVault.d(36781, byteArrayOf(106,-31,20,64,-109,48,-109,69,-54,-108))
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
        curRatioBadge?.text = if (stAvail) ratio else StrVault.x(50872, byteArrayOf(-122,-7,-114,-22,67,-36,-100,42,1,108), byteArrayOf(-121,85,-43,-26,25,-19,38,-99,64,-78))
        stretchBtnLabel?.text = if (stAvail) (StrVault.m(1453631868, byteArrayOf(127,13,61,15,76,103,-35,-119,92,59,-74,66,-112,-68,-8,-125,72,103,-93,99,49,-82,-5,90,80,83,-126,28,-52,-78,-14,-35,19,-92,3,-50,-55,33,127,112,28,-14,58,-105,2,-18,126,12,77,73,-52,18,108,115,-35,-71,100,-21,3,32,91,85)) + ((ratio).toString()) + ")") else StrVault.m(1055115934, byteArrayOf(-55,-78,89,68,41,26,-31,35,105,6,-91,-51,-118,-8,-73,-12,-81,-17,14,104,124,-15,25,0,31,-61,101,-74,22,18,-17,112,-70,69,82,-126,-19,-80,-11,91,-12,58,-111))
        stretchPreviewBox?.setRatio(ratio, animate = !silent)
        ratioTabIsShrink = ratio.startsWith(StrVault.k(254969737, 1061907502, byteArrayOf(59,-21,-121,-110,92,54,-113)))
        if (!silent) {
            savePersistedBool(StrVault.x(14920, byteArrayOf(106,68,83,22,-92,-11,-105,78), byteArrayOf(111,-124,-79,3,-23,69,-22,23)), ratioTabIsShrink)
            savePersistedStr(StrVault.m(68394699, byteArrayOf(-25,-90,19,108,-53,86,123,122,-37,44,42,-25,123)), ratio)
            persistMasterConfigSilent()
            showToast((StrVault.k(1256163623, 817497891, byteArrayOf(-12,-99,-41,-115,43,-30,94,74,65,35,69,23,108,-48,-59,-12,119,-13,0,27,24,99,78,1,37,-13,-52,61,72,4,-73,-27,10,-117,-12,16,127,-25,24)) + ((ratio).toString())))
        }
    }


    private fun formatBlurryGfxBadge(): String {
        val caps = deviceCaps
        val anyAvail = !caps.probed || caps.canBlurry(blurryGfxRenderScale, universalGfxDownscale)
        if (!anyAvail && !blurryGfxEnabled) return StrVault.k(216444355, 337251444, byteArrayOf(-107,64,-13,15,-97,84,-2,55,-12,-22,56,-31,-128,-52,-116,-33,68,-9,-120,-113))
        if (!blurryGfxEnabled) return StrVault.d(55340, byteArrayOf(-79,-7,0,66,-2,15,-13,120))
        val lodVal = if (plasticineMode) {
            when (blurryGfxLevel) { 1 -> 10; 2 -> 15; 3 -> 20; else -> 120 }
        } else {
            when (blurryGfxLevel) { 1 -> 9; 2 -> 12; 3 -> 16; else -> 116 }
        }
        val tag = if (plasticineMode) (StrVault.k(1666625035, 1043464350, byteArrayOf(-80,-110,-68,112,-44,-23,27,23,4,-96,36,-63,62,-44,-27,5,112,21,-80,-19)) + ((lodVal).toString())) else (StrVault.m(634954491, byteArrayOf(50,78,-110,103,25,47,-61,-23,89,-58,31,-39,4,-19,77,122,-123,-62)) + ((lodVal).toString()))
        return if (blurryGfxRenderScale < 100) (((tag).toString()) + StrVault.k(1246756155, 293007882, byteArrayOf(-41,-77,-34,-75,-9)) + ((blurryGfxRenderScale).toString()) + "%") else tag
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
                    LiveCardBackdropBlurEngine.invalidateVisibleHosts()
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
                        ellipsize = TextUtils.TruncateAt.END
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
                        showToast((StrVault.x(37140, byteArrayOf(-63,-22,38,-4,-101,66,-28,-92,-56,-125,73,100,-112,-47,9,60,49,75,-73,111,85,-115), byteArrayOf(74,43,-11,-98,90,38,57,35,-27,111,18,6,120,56,-23,-1,-52,93,-15,5,-113,-78)) + ((app.label).toString())))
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
            return (StrVault.m(1870892815, byteArrayOf(-21,110,114,-98,-53,70,38,37,-19,21,-83,105,-73,-106,94,125,-34,-1,-40,22,-30,-113,-77,-40,27,88,-83,85,-61)) + ((caps.blurryReason(blurryGfxRenderScale, universalGfxDownscale)).toString()))
        }
        val lodVal = if (plasticineMode) {
            when (blurryGfxLevel) { 1 -> 10; 2 -> 15; 3 -> 20; else -> 120 }
        } else {
            when (blurryGfxLevel) { 1 -> 9; 2 -> 12; 3 -> 16; else -> 116 }
        }
        val modeName = if (plasticineMode) StrVault.k(887308515, 475738675, byteArrayOf(94,-52,-66,23,-104,-35,-71,-22,104,-33,40,-66,-74,-26,-41,64,-116,-8,-29,25,28,95,-57,-128,-128,25,32,-47,-110,-81,-89,-74,-105,-108,-69,100,-106,69,32,38,61,-42,-92,73,-78,-69)) else StrVault.x(6948, byteArrayOf(38,90,-102,-39,-41,-60,119,17,-51,-107,53,-88,-115,-45,121,-38,100,-29,-16), byteArrayOf(86,2,-71,-93,-122,17,-75,-83,-44,28,89,-91,26,96,-24,59,-87,-98,47,-53))
        return if (blurryGfxEnabled) {
            if (blurryGfxRenderScale < 100) {
                (StrVault.d(26118, byteArrayOf(103,106,-3,44,91,19,-51,67,120,-25,-65,25,-17,-99,93,109)) + ((blurryTargetLabel).toString()) + StrVault.k(371729582, 139921076, byteArrayOf(43,106,-107,-96,-68,-115)) + ((modeName).toString()) + StrVault.m(1859861438, byteArrayOf(-101,-16,-52,74,-100,74,-6,30,-68,74)) + ((lodVal).toString()) + StrVault.d(32825, byteArrayOf(104,-77,-57,-43,17)) + ((blurryGfxRenderScale).toString()) + "%")
            } else {
                (StrVault.x(55061, byteArrayOf(-20,107,-44,96,63,86,6,-11), byteArrayOf(-14,80,-93,44,56,-111,-12,-20)) + ((blurryTargetLabel).toString()) + StrVault.x(18267, byteArrayOf(102,-26,-5), byteArrayOf(56,71,45)) + ((modeName).toString()) + StrVault.d(60775, byteArrayOf(-32,-123,-14,-1,-124,113,-120,-103,-55,96)) + ((lodVal).toString()) + StrVault.x(28080, byteArrayOf(-25,-54,-30,55), byteArrayOf(-4,44,61,100,-116)))
            }
        } else {
            (StrVault.x(46224, byteArrayOf(-85,124,-36,-61,-101,-30,-28,-17,-74,-100), byteArrayOf(-78,112,39,119,-77,-126,65,-1,43,9)) + ((blurryTargetLabel).toString()) + StrVault.d(47044, byteArrayOf(-80,-43,124,45,110,-70)) + ((modeName).toString()) + StrVault.x(49738, byteArrayOf(77,-19,82,-21,-2), byteArrayOf(98,68,-75,-16,126)) + ((lodVal).toString()) + StrVault.k(2017026563, 1551171170, byteArrayOf(-4,20,-1,9,40)) + ((blurryGfxRenderScale).toString()) + "%")
        }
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
            blurryLodTitleTvs[lvl]?.text = if (plasticineMode) {
                when (lvl) { 4 -> StrVault.m(225006513, byteArrayOf(50,-108,50,-113,-85,71,-99,-64)); 3 -> StrVault.k(395298692, 1277550579, byteArrayOf(67,28,81,25,-17,15,104)); 2 -> StrVault.x(55771, byteArrayOf(-104,84,74), byteArrayOf(-65,-62,72,78)); else -> StrVault.m(1978934943, byteArrayOf(67,89,-13,109,96,-99,6)) }
            } else {
                when (lvl) { 4 -> StrVault.k(1057688043, 135770998, byteArrayOf(-28,114,-95,68,114,6,-30,93)); 3 -> StrVault.x(25892, byteArrayOf(13,102,-107), byteArrayOf(40,38,14,0)); 2 -> StrVault.m(1815557781, byteArrayOf(85,-28,-42,-123,-125,-55,124)); else -> StrVault.k(1331756076, 1987777981, byteArrayOf(-37,-123,93,-46,-74,-120)) }
            }
            blurryLodSubTvs[lvl]?.text = if (plasticineMode) {
                when (lvl) { 4 -> StrVault.x(36406, byteArrayOf(-27,92,-4,-111,65,-59,8,126,-116,-111,-97), byteArrayOf(119,125,-63,-110,48,-80,48,-114,-25,124,-107,-45)); 3 -> StrVault.m(752616330, byteArrayOf(71,-81,-120,93,-72,-52,41,40,66,124,74,-90,16,78,-50,-97,-21,-10,-123,-66,32)); 2 -> StrVault.k(1274847963, 142401223, byteArrayOf(-19,-87,58,-35,-96,29,60,116,-49,108)); else -> StrVault.x(55157, byteArrayOf(-36,100,40,-113,-111), byteArrayOf(23,20,-83,25,-35)) }
            } else {
                when (lvl) { 4 -> StrVault.m(495967985, byteArrayOf(83,-111,-42,-110,-85,-53,-35,21,-63,-96,61,-76,43,44,-118,21,-65,125,9,-42,109)); 3 -> StrVault.k(845036916, 2136544905, byteArrayOf(119,-106,-100,-65,81,82,118,-32,68,-114,123,-20,0,-107,60,35)); 2 -> StrVault.x(19372, byteArrayOf(74,52,32,-107,94,55), byteArrayOf(9,-90,58,-4,-83,-26)); else -> StrVault.m(1140586182, byteArrayOf(-107,-23,24,49,-81,-37,-21,-26,30,67)) }
            }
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
                StrVault.m(181224913, byteArrayOf(-11,-66,96,-44,-15,28,30,5,121,87,111,97,90,22,-77,42,-84,-64,7,25,77,71,49,-86,-61,5,76,-61,-21,-33,84,-48,41,-121,-105,-110,-104,-50,-87,-79,58,-80,-118,26,13,-34,7,-47,-101,-65,-117,-30,-96,125,-90,-34,-57,120,-69,58,94,39,49,-110,98,-14,-65,4,-16,8,-66,-95,-26,49,-44,-122,41,-22,58,56,93,-99,-101,88,28,48,56,-47,55,-12,-85,21,-4,-117,-80,9,49,-22,-71,-124,64,-87,-10,55,55,106,42,125,106,97,56,93,89,125,62,-33,-21,125,44,-25,123,115,104,-70,-79,-10,26,-32,110,-25,-1,-85,-53,71,-80,97,31,-58,-75,-17,118,110,-100))
            } else {
                (StrVault.m(22058522, byteArrayOf(35,52,-42,-71,-20,0,17,46,103,81,23,87,-68,-97,-94,109,23,-115,-68,-109,-3,105,-44,-93,73,27,99,20,-125)) + ((caps.wmReason.ifBlank { StrVault.x(45063, byteArrayOf(86,-121,45,-76,-5,110,97,-32,23,-116,104,98,-123,-49,123,-37,-27,111,-113,-35,-97), byteArrayOf(3,-92,-89,-35,16,-122,58,-75,60,62,-34,75,-33,89,-123,47,0,-87,-83,37,-45,-74)) }).toString()))
            }
            setTextColor(if (!canUnivNow) Color.parseColor(StrVault.x(29401, byteArrayOf(-33,-53,11), byteArrayOf(121,-37,-127,65))) else Color.argb(185, 215, 230, 248))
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
        gfxSupportDiagTv?.text = (StrVault.m(1789072661, byteArrayOf(-61,-63,-46,92)) + ((caps.summary).toString()))
        refreshBlurryGraphicsVisuals(animate = false)

        stretchStatusTv?.apply {
            text = if (caps.stretchAvailable) {
                StrVault.m(206595120, byteArrayOf(107,-7,-2,83,14,-89,47,-10,-102,-92,-86,71,97,36,8,-116,-87,-11,6,-39,79,-99,-75,-3,-78,101,-102,-58,-49,94,-31,27,84,-85,113,-76,-81,80,-75,-12,101,35,-21,-5,-36,125,89,-67,-111,55,-37,-71,-68,79,1,110,49,-45,-7,-37,-72,-14,80,-37,111,-105,-15,119,122,-19,66,10,110,-111,-18,-72,-63,119,-120,98,46,-31,102,-125,14,-15,113))
            } else {
                (StrVault.m(1183243385, byteArrayOf(48,9,-58,78,117,-9,38,-96,-14,16,-32,-29,-102,-125,-120,60,-102,-75,-95,-4,-11,-17,-24,1,-77,23,-16,105,-45)) + ((caps.wmReason.ifBlank { StrVault.x(54266, byteArrayOf(-128,-17,-2,-101,-70,-29,102,-107,38,125,9,-29,-57,82,-4,-104,66,-70,19,30,-28,-29,75,59,91,10,-39,-99,-26,-52,-94,-7), byteArrayOf(-73,-92,-64,-2,-81,-10,-85,10,-104,85,-53,-58,78,123,-56,38,-7,-117,81,-52,49,-69,-37,123,-75,-1,-64,-83,-18,-127,31,-90,-117)) }).toString()))
            }
            setTextColor(if (caps.stretchAvailable) Color.parseColor(StrVault.x(28940, byteArrayOf(-128,-124,47), byteArrayOf(101,-117,76,66))) else Color.parseColor(StrVault.m(605993298, byteArrayOf(-66,24,83,-35,103,-124,87))))
        }
        curRatioBadge?.text = if (caps.stretchAvailable) currentStretchRatio else StrVault.k(1517347662, 317417655, byteArrayOf(61,105,73,-18,-79,111,90,81,-96,74,70,-87,-62,-99,-7,56,45,-25,-15,35))
        stretchBtnLabel?.apply {
            text = if (caps.stretchAvailable) (StrVault.d(45193, byteArrayOf(79,-66,59,22,-58,-94,-69,30,-3,-17,63,21,44,89,-2,-99,-23,-47,-67,-127,-3,105,29,26,74,-49,123,-95,78,-5,-56,-59,52,-78,-8,82,-123,91,-81,-92,-19,19,3,-19,-82,103,-119,76,-114,-42,114,-19,-19,-24,-48,-7,34,-48,121,36,-71,18)) + ((currentStretchRatio).toString()) + ")") else StrVault.x(10345, byteArrayOf(-105,116,108,-48,-59,-43,103,-115,35,-11,-5,-99,-76,-12,60,123,-123,49,-61,6,-76), byteArrayOf(-75,85,-24,-78,-46,-106,51,-21,-98,89,24,79,35,63,-73,-3,-64,-117,50,77,123,-3))
            alpha = if (caps.stretchAvailable) 1f else 0.55f
        }
        wideHitboxRowView?.alpha = if (caps.stretchAvailable) 1f else 0.56f
        wideHitboxSubTv?.apply {
            text = if (caps.stretchAvailable) {
                StrVault.m(1341040981, byteArrayOf(-61,96,-126,35,-114,-113,41,-122,-49,46,95,112,-49,18,-39,86,-124,107,-120,119,44,105,-47,-29,62,9,122,3,-12,-97,63,44,-77,-8,0,-117,-70,-42,67,40,96,-101,-19,39,-94,-57,22,118,23,-101,-72,80,98,-126,-123,-43,1,-103,-82,8,-53,-48,107,118,-120,-123,-97,41,-100,52,44,99,121,-48,-61,-34,-16,-61,-86,-93,-95,-21,-67,85,61,15,-107,-10,-16,-62))
            } else {
                (StrVault.d(56770, byteArrayOf(13,-64,-15,45,116,-5,69,37,-60,-83,75,-126,-35,95,36,2,-92,81,-101,-79,-52,100,-33,101,66,79,29,58,109)) + ((caps.wmReason.ifBlank { StrVault.k(689281526, 1734378442, byteArrayOf(38,-25,81,107,75,123,-42,-69,94,97,70,29,28,-105,16,-55,-119,-80,-86,-3,17,79,123,-84,-22,-120,57,82,27,19,43,-86,-64,-38,22,-92,8,-128,60,124,123,-122,-12,64,79,-72)) }).toString()))
            }
            setTextColor(if (caps.stretchAvailable) Color.argb(195, 232, 242, 255) else Color.parseColor(StrVault.x(62327, byteArrayOf(72,126,76), byteArrayOf(42,51,65,97))))
        }
        if (caps.shizukuReady && !caps.stretchAvailable && readPersistedBool(StrVault.m(2128224395, byteArrayOf(-81,-88,90,-20,122,-27,-57,-87,88,-88,-89,65)), false)) {
            savePersistedBool(StrVault.k(224504894, 109887871, byteArrayOf(40,-109,-60,9,-7,-44,-116,49,6,31,-50,-6)), false)
            wideHitboxToggleRender?.invoke(false, false)
        } else if (caps.stretchAvailable) {
            wideHitboxToggleRender?.invoke(readPersistedBool(StrVault.x(33810, byteArrayOf(-82,45,-114,3,100,22), byteArrayOf(64,31,60,-89,74,72)), false), false)
        }

        masterOptStatusTv?.apply {
            text = if (caps.masterOptAvailable) {
                StrVault.m(138178494, byteArrayOf(-75,6,-13,-28,15,80,39,107,-57,-78,24,65,-79,-57,86,-61,-44,28,-19,3,-5,-53,72,-64,-20,-11,-87,-73,78,84,19,-123,123,-123,-81,0,-22,-48,47,-61,-128,39,74,-81,85,-24,121,-14,-24,95,73,58,-89,13,6))
            } else {
                (StrVault.k(763648670, 885147125, byteArrayOf(5,127,-93,-33,-85,-112,37,111,-9,18,32,7,19,-92,-28,54,-76,19,127,58,126,102,118,59,84,7,62,-26,25)) + ((caps.boostReason.ifBlank { StrVault.d(15073, byteArrayOf(-74,88,65,38,21,-124,40,-33,-77,33,-95,-93,92,-67,55,79,-15,104,77,-74,97,-54,-96,-90,23,-70,-57,-73)) }).toString()))
            }
            setTextColor(if (caps.masterOptAvailable) Color.parseColor(StrVault.x(16389, byteArrayOf(-88,-88,57), byteArrayOf(-106,3,0,96))) else Color.parseColor(StrVault.m(1745955218, byteArrayOf(80,0,-110,71,-42,-43,49))))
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
                    showToast(StrVault.d(16363, byteArrayOf(-105,-51,85,81,99,-117,-115,94,93,35,-108,-12,-22,40,17,13,-12,99,5,59,49,102,-47,-126,-104,107,-22,-78,-125,33,-49,-95,73,91,-74,72,-86,70,-110,120,-96,54,-8,-99,88,-65,14,79,-57,-109,-87,-68,55,-8,14,35,59,-96,-107,124,24,-74,68,118,7,-57,18,-81,55,52,-92,-20,103,61,8,-48,70,93,-102,15,-127,29,72,18,-89,79,-31,72,3,113,15,-59,12,32,-19,120,-24,-76,-103,-6,-40,18,-59,-31,63,56,33,-62,0,-44,-16,-57,-89,119,-88,-38,3,-100,-12,-97,-106,-72,75)))
                } else {
                    refreshBlurryGraphicsVisuals(animate = true)
                    showToast(StrVault.d(19994, byteArrayOf(96,67,-8,89,-33,-53,113,-73,-68,-123,-17,43,-7,51,101,55,-87,102,32,-76,116,50,-122,-67,-39,76,-49,18,108,71,71,-127,-8,93,85,-104,-28,-97,81,12,122,53,-30,-18,-32,-124,66,13,-75,-25,45,50,106,99,120,-24,64,50,-47,31,121,115,24,8,-114,-30,-55,4,-44,-119,92,-122,-117,85,53,81,-17,-24,-54,-40,-127,29,-46,41,-29,-90,-116,76,115,90,-92,20,108,35,-103)))
                }
            }
        }
    }

    private fun applyBlackSkyFromUi(enable: Boolean) {
        if (enable && (!bridge.isSessionHardVerified() || !NativeGuard.isSessionActive())) {
            showAuthScreen(StrVault.d(12379, byteArrayOf(5,-61,-67,-54,-72,36,-64,20,29,-127,15,82,-4,51,-31,-99,-85,52,-31,-31,-46,-34,-112,-15,49,90,105,-44,85,17,-41,61,-114,98,-102,-24,-5,11,-12,74,11,90,-3,58,79,-38,105,-81,-3,31,79,-9,-87,97,-20,-126,-89,-6,79)))
            return
        }
        runBg {
            if (enable) {
                val caps = fetchDeviceCapsSync(forceRefresh = !deviceCaps.probed || !deviceCaps.blackSkyAvailable)
                if (!caps.blackSkyAvailable) {
                    mainHandler.post {
                        if (destroyed) return@post
                        blackSkyEnabled = false
                        savePersistedStr(StrVault.m(497256249, byteArrayOf(-28,76,-33,-63,-88,115,8,24,98,-105,127,-34,117,34,21,17,117)), StrVault.k(1062960951, 428003445, byteArrayOf(-93)))
                        applyCapabilitiesToUi(caps)
                        showToast((StrVault.m(1969829083, byteArrayOf(100,-71,-66,106,62,11,-128,69,-25,72,25,-102,37,-8,-32,34,102,39,-65,51,21,49,-91,-30,-95,26,119,53,84,-2,80,-76,-84,98,8,-35,60,-72,-25,-22,4,11,-109,-114,30,-11,125,-52)) + ((caps.blackSkyReason.ifBlank { StrVault.m(2015947604, byteArrayOf(9,88,-64,-54,40,-72,27,-78,-91,24,72,33,-48,124,-4,-124,-89,-12,87,104,46,-30,40,-30,106,-108,-48,-76,95,127,123,-83,41,-59,-57,-93,70,65,72,73,8,112,-83,52,-64,-62,-34,73,2,17,48,-3,44,103,-24,-9)) }).toString())))
                    }
                    return@runBg
                }
            }
            mainHandler.post {
                if (!destroyed) showToast(if (enable) StrVault.d(63447, byteArrayOf(-126,48,-39,-75,31,-115,-80,-18,72,-104,36,-82,113,-7,80,78,-56,122,125,-107,-123,66,-5,-75,-74,-93,-56,-54,110,-97,66,39,-42,-103,-26,25,1,25,3,83,-30,-125,94,39,-121,-105,119,-100,61,-46,-52,24,-50,-121,-101,87,125,-56,-40,81,-128,-15)) else StrVault.d(1528, byteArrayOf(-94,36,60,-79,6,-7,47,-102,95,-48,-119,124,24,-8,42,-110,-12,-104,-71,-36,-113,40,5,7,98,8,71,-52,3,94,-33,-16,-57,-109,-9,-35,-44,38,-71,-5,34,-60,-107)))
            }
            if (!bridge.isShizukuReady()) {
                val reqState = try { bridge.requestShizukuPermissionSmart() } catch (_: Throwable) { ShizukuManager.REQ_BINDER_DEAD }
                mainHandler.post {
                    if (destroyed) return@post
                    refreshBlurryGraphicsVisuals(animate = true)
                    if (reqState != ShizukuManager.REQ_DIALOG_LAUNCHED) {
                        ensureShizukuModal().visibility = View.VISIBLE
                    }
                    showToast(StrVault.d(5145, byteArrayOf(21,3,-91,51,21,-114,67,-70,-101,81,127,102,51,-108,125,92,84,103,14,34,-82,-107,-39,1,41,-44,-41,47,7,62,59,-78,51,-125,70,127,-81,-27,76,-39,109,102,105,-2,30,18,43,111,78,80,125,-6,54,-77,28,103,-119,-41,-39,116,18,-67,-50,70,9,-39,-14,65,-41,11,33,-42,-109,-31,17,-72,-12,110)))
                }
                return@runBg
            }
            val ok = try { bridge.applyBlackSky(enable) } catch (_: Throwable) { false }
            mainHandler.post {
                if (destroyed) return@post
                if (ok) {
                    blackSkyEnabled = enable
                    savePersistedStr(StrVault.m(846934198, byteArrayOf(-109,-75,103,-41,-76,111,36,-78,-59,32,125,45,81,84,120,32,-50)), if (enable) StrVault.k(1109896508, 716695193, byteArrayOf(124)) else StrVault.m(1138974196, byteArrayOf(-29)))
                    refreshBlurryGraphicsVisuals(animate = true)
                    persistMasterConfigSilent()
                    showToast(if (enable) StrVault.d(15996, byteArrayOf(121,-17,-50,-40,-127,-60,109,18,42,-26,-66,-15,53,38,-98,-126,-60,-24,-100,119,-128,-39,-65,99,43,-23,5,60,-115,-98,-44,89,43,110,-61,111,-79,-58,-45,-72,12,-10,-115,29,33,-45,127,-94,56,-5,-12,116,-106,-17,-61,-18,85,3,124,-29,-7,114,-58,73,20,127,-128,-16)) else StrVault.d(19613, byteArrayOf(-78,-128,-100,-97,1,-21,42,64,95,75,3,96,-70,-120,13,52,-121,79,-90,24,67,14,76,-12,37,-120,-73,53,118,54,12,85,16,121,71,6,-53,-62,69,102,77,-48,69,-40,-11,-74,48,108,38,-83,102,19,-16,-108)))
                } else {
                    refreshBlurryGraphicsVisuals(animate = true)
                    showToast(StrVault.d(8762, byteArrayOf(106,-48,93,-105,-122,-34,89,-17,-91,48,-95,-8,-86,-96,49,-45,-4,7,78,-38,13,-57,-61,32,-118,95,121,110,-60,34,-125,-12,18,90,-48,-20,85,113,-51,-44,-76,-75,105,8,68,29,-24,-87,-22,-23,-107,-88,-72,-91,-41,-39,-7,29,30,83,20,88,55,30,99,2,70,119,-43,-21,-45,0,71,79,22,3,-14,-97,4,-119,-83,-121,43,-99,-24,-52,36,-126,-72,-7,-126)))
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
                        showToast((StrVault.k(600912920, 683448345, byteArrayOf(21,45,-40,-114,-103,-75,-120,13,-122,-108,-62,59,-43,-42,-94,-55,-70,-36,71,65,-5,-40,28,6,-108,-107)) + ((caps.blurryReason(targetScale, targetUniv)).toString())))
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
                        StrVault.x(11414, byteArrayOf(94,95,107,-34,-100,80,42,59,-116,47,58,104,26,84,32,-90,-65,-42,-8,16,74,113,-16,-2,-73,-127,-57,111,26,16,-73,-3,-10,49), byteArrayOf(4,-80,-39,79,-94,106,56,-63,-101,-93,-70,38,29,-49,53,52,-14,105,-89,-86,101,57,79,-66,-30,-33,-124,26,-61,6,-45,-45,-65,111))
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
                    showToast(if (exactErr.isNotBlank()) (StrVault.x(53064, byteArrayOf(-64,-111), byteArrayOf(89,-18)) + ((exactErr).toString())) else StrVault.x(52075, byteArrayOf(103,56,54,-91,76,-128,-127,-121,-46,-10,-89,-79,-116,-54,-99,-40,-103,88,-38,58,22,67,-55,8,126,92,41,-128,109,29,-126,-120,-75,-9,-107,-84,10,73,94,13,69,-7,-96,-96,-101,-104,127,-23,80,101,-1,14,-90,-111,104,14), byteArrayOf(20,-84,52,-48,109,6,-101,65,-37,-107,32,22,-40,-75,-106,-8,-125,-1,-14,-60,3,8,1,-113,-66,-38,-83,41,125,-84,111,85,106,-42,39,28,14,2,61,-30,-36,42,61,9,127,-41,-60,-22,94,-81,111,-61,-34,-76,57,99,47)))
                }
            }
            } finally {
                blurryGfxApplyBusy = false
            }
        }
    }


    private fun setFpsLockEnabledFromUi(enabled: Boolean, force: Boolean = false) {
        if (enabled && getDeviceFpsTiers().size <= 1) {
            fpsLockEnabled = false
            savePersistedStr(StrVault.m(1865681325, byteArrayOf(99,69,-25,-94,109,-17,-119,-23,17,87,57,-74,95,-53,2,120)), StrVault.k(3161450, 571975519, byteArrayOf(108)))
            refreshFpsLockVisuals()
            showToast(StrVault.x(34850, byteArrayOf(86,-96,-14,-41,69,4,19,-82,-117,86,23,-67,-126,-37,70,-91,-14,-13,12,-63,-118,101,-2,-1,94,39,63,-88,54,76,74,13,102,84,96,-23,29,65,-54,-110,106), byteArrayOf(19,-68,-24,117,23,73,-93,98,38,-13,-2,-76,-79,107,-90,74,34,-126,60,12,78,-50,73,-31,11,45,-67,107,-110,67,77,-13,116,3,-61,120,35,-118,-72,126,-80)))
            return
        }
        if ((!force && enabled == fpsLockEnabled) || fpsLockOperationInProgress) return
        fpsLockOperationInProgress = true

        // Binder/native shell work must never run on the Android main thread.
        runBg {
            var success = false
            var permissionDialogLaunched = false
            var failureMessage = if (enabled) {
                StrVault.m(1510498163, byteArrayOf(-77,-76,-122,-77,-113,-119,26,-99,-73,105,-113,-65,31,-37,11,110,42,74,-53,35,27,-21,96,108,-13,-18,-68,-12,-64,-103,-96,-26,-112,-37,-40,-69,103,97,15,-32,-53,111,-7,7,-101,-37,29,-50,98,-81,32,110,-21,98,-96,59,88,101,15,90,24,52,105,1,-47,-94,-73,-62,-79,-110,-92,41,-96,41,52,-48,123,-17,-30,27,-21,-122,-23,-20,-25,20,-46,106,19,5,-119,100,51,61,-123,30,-107,-73,122,67,-127,-54,97,111,104,95,-14,25))
            } else {
                StrVault.k(751697010, 85077840, byteArrayOf(-74,-2,45,40,125,1,18,6,-17,-107,19,15,22,-69,34,-3,-55,104,-30,87,104,121,81,-112,16,38,-114,-42,-71,-97,-92,-93,-13,-24,95,2,-47,40,-91,127,108,7,-97,88,-103,34,43,-96,-119,-127,122,-19,-31,36,-3,-124,73,98,-25,116,113,54,-95,-37,0))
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
                            StrVault.x(29063, byteArrayOf(-10,-20,-72,-56,-31,-8,-17,19,-23,-32,34,39,61,65,-52,80,44,26,76,-18,-125,100,-43,40,76,42,70,53,12,-57,-85,-61,-105,1,5,71,-92,-79,-112,94,29,110,-112,96,-25,-123,68), byteArrayOf(92,7,-120,-3,83,27,-15,92,-23,-35,91,-128,54,96,41,-38,-67,11,21,22,99,-43,-12,-64,-86,-11,-89,117,91,54,-57,97,-44,-31,109,-113,95,-121,120,-32,-37,-80,-28,56,73,85,86))
                        } else {
                            StrVault.m(827103433, byteArrayOf(-70,67,5,-102,-14,-26,-6,-8,5,104,-71,41,-99,54,116,-55,60,29,-108,-42,-115,-63,76,28,-40,0,-25,-122,-109,-22,99,-2,-64,71,22,-75,69,-37,68,-17,-12,19,-40,53,-8,-30,-89,6,8,-4,55,-103,16,-38,88,-46,67,77,-41,101,62,99,-105,-9))
                        }
                    } else {
                        val sessionOk = try {
                            bridge.isNativeSessionVerifiedJs() || bridge.tryRestoreNativeSessionAfterRecovery()
                        } catch (_: Throwable) { false }
                        if (!sessionOk) {
                            failureMessage = StrVault.k(1021857126, 78279450, byteArrayOf(67,37,35,-61,-95,11,86,-1,-61,42,112,-104,112,110,72,-2,-37,84,-125,-33,-67,-38,-47,23,-65,4,27,55,-27,23,126,89,42,-119,-54,-5,96,-62,-100,-8,-100,82,-33,32,-124,15,-114,-26,-55,17,-70,-116,-68,64,-52,15,-11,31,-111,-97,-4,20,96,-88,72))
                        } else {
                            val caps = fetchDeviceCapsSync(forceRefresh = !deviceCaps.probed || !deviceCaps.refreshLockAvailable)
                            if (!caps.refreshLockAvailable) {
                                mainHandler.post { applyCapabilitiesToUi(caps) }
                                failureMessage = (StrVault.k(842936869, 8941490, byteArrayOf(-85,-86,-42,123,-70,103,55,-62,-79,-108,-43,36,2,-125,-4,75,105,-63,-113,-105,-23,19,-75,12,53,-11)) + ((caps.refreshReason.ifBlank { StrVault.x(8507, byteArrayOf(45,-39,1,0,-83,-61,-40,33,-63,-51,80,112,116,89,-48,23,117,122,-87,53,-40,-78,77,-13,96,-86), byteArrayOf(-111,-58,-75,19,40,13,118,-51,48,5,83,84,76,50,72,-34,-31,-76,-59,112,44,15,-11,-82,110,95)) }).toString()))
                                success = false
                            } else {
                                success = try { bridge.applyGameFpsLock(target) } catch (_: Throwable) { false }
                            }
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
                        savePersistedStr(StrVault.m(765272919, byteArrayOf(-61,44,-65,94,-21,-16,90,64,-91,74,53,112,-103,-43,-58,-54)), StrVault.k(1446721763, 1334911589, byteArrayOf(57)))
                        savePersistedStr(StrVault.x(28542, byteArrayOf(103,93,-2,-73,-25,35,-61), byteArrayOf(59,86,127,21,-14,114,-126,94)), target.toString())
                        persistMasterConfigSilent()
                        refreshFpsLockVisuals()
                        showToast((StrVault.x(3342, byteArrayOf(56,50,15,83,63,-43,50,-71,-68,25,-117,-109,27,69,-102,6,-121,-116), byteArrayOf(-72,53,-83,83,-98,81,-54,40,-36,76,-109,-19,-86,20,93,106,97,109)) + ((target).toString()) + StrVault.k(1043495580, 1714284475, byteArrayOf(2,88,-62,89,45,70,34,101,80,70,116,-27,-43,35,92,-29,-74,116,-46,72,-31,84,-89,-120,-15,5,25,-72,86,83,-55,108,-105,-88,-16,104,19,-51,50,-9,110,-69,37,91,8,96,56,7,-102,-82,-88,-128,75,73,91,105,127))))
                    } else {
                        fpsLockEnabled = false
                        savePersistedStr(StrVault.m(1531075572, byteArrayOf(104,16,-26,-26,126,56,73,52,28,28,4,47,48,-66,117,55)), StrVault.k(1680440496, 317710858, byteArrayOf(-70)))
                        persistMasterConfigSilent()
                        refreshFpsLockVisuals()
                        showToast(StrVault.x(63668, byteArrayOf(-97,-16,120,64,-51,-109,-48,9,57,-47,102,119,-10,-102,112,-13,115,-46,-111,-40,123,113,35,50,67,-14,116,100,49,28,59,15,26,50,63,-37,1,-125,92,117,-112,-15,9,11,73,24), byteArrayOf(-119,-97,-21,-50,-88,-44,-55,62,-35,113,-89,121,-2,35,14,-82,-98,58,-17,112,51,86,14,74,-60,25,-73,92,66,104,23,23,52,125,23,-79,-12,54,77,17,91,124,-95,109,-59,14)))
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
                            val col = Color.parseColor(if (readyNow) StrVault.m(148277476, byteArrayOf(-80,-26,98,-75,-1,83,64)) else StrVault.k(68500343, 465615320, byteArrayOf(-106,26,33,-65,-66,-24,-1)))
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
            text = if (lockAvail) (StrVault.k(737926085, 270923840, byteArrayOf(113,-35,-128,121,50,-21,83,110,-124,73,36,31,-37,6,96,-80,-42,-35,45,54,41,98,-16,-1,100,32,-127,-46,89,113,25,80,48,66)) + ((fpsLockTarget).toString()) + StrVault.k(1192924209, 71080602, byteArrayOf(48,-18,126,-122,-92))) else StrVault.x(54665, byteArrayOf(25,53,-117,-25,45,-119,19,-77,85,9,65,51,-120,-37,-25,69,-23,-59,20,123,-63,-22,23,-84,49,112,-108,-47), byteArrayOf(77,122,-81,3,-92,-47,-9,40,85,12,-61,42,49,21,103,-107,14,73,-53,-81,-77,-81,62,104,-113,11,9,-70))
        }
        fpsLockToggleRender?.invoke(effOn, true)
        fpsLockToggleLabel?.apply {
            text = when {
                !lockAvail -> (StrVault.m(365051579, byteArrayOf(2,-13,121,-55,-105,56,64,-63,-62,-113,-82,5,-83,-10,104,-123,-114,-52,-87,-72,-90,81,-24,61,-20,-94,67,117)) + ((caps.refreshReason.ifBlank { if (tiers.size <= 1) StrVault.d(31822, byteArrayOf(78,70,67,113,-59,40,6,-2,54,43,64,-84,-23,13,-31,-38,-91,-95)) else StrVault.k(391633456, 1938616101, byteArrayOf(-67,15,-95,13,-85,63,-93,87,57,-64,-119,8,68,-5,-91,125,-24,-72,106,20,112,30,-62,-112,94,113,-106,-89)) }).toString()))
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
                !lockAvail -> (StrVault.k(1024449283, 276055112, byteArrayOf(13,-96,-57,16,-30,-31,-91,-48,29,-122,60,-75,126,70,-31,-68,107,0,-122,-25,123,-29,121,-33,120,-101,-31,-31,91,-62,-10,126,87,86,116,-73,-49,-95,-107,-10,48,21,12,45,-26,74,102,-125,66,1,-100,-70,-54,-107,38,-56,26,-76,26,-11,-62)) + ((caps.refreshReason.ifBlank { if (tiers.size <= 1) StrVault.m(772504020, byteArrayOf(-92,54,114,26,-5,98,6,-30,-123,-46,30,-5,-35,-88,-28,124,-93,-41,-70,36)) else StrVault.x(21234, byteArrayOf(-23,82,98,23,57,37,126,31,-6,87,-16,-46,-9), byteArrayOf(-4,-127,78,105,-76,41,-57,93,12,-69,63,-111,-79)) }).toString()))
                effOn -> (StrVault.x(30315, byteArrayOf(-71,-43,90,8,-71,72,30,9,-56,-18,-128,62), byteArrayOf(84,-49,20,-94,-16,-32,43,28,-64,-115,-88,15)) + ((fpsLockTarget).toString()) + StrVault.x(46352, byteArrayOf(-37,22,54,-39,121,40,75,-37,-107,115,89,56,113,-65,-5,29,-69,12,89,65,12,76,127,-121,101,-98,74,-118,74,84,-106,-2,29,1,34,-8,1,95,-89,16,59,-114,67,-12,95,-97,124,-86,36,-54,-8,45,-16,57,97,122,91,-126,82,84,-73,84,82,104,55,104,86,67), byteArrayOf(-91,-99,34,11,-128,-51,-83,-62,62,-94,97,33,-111,95,14,-111,109,85,119,30,-98,114,-90,45,19,-20,-28,-64,-62,114,122,64,102,-115,116,34,-34,-19,76,96,-7,-20,-64,-118,-101,110,-123,-89,-3,117,-35,-73,118,-22,122,-51,-62,13,-18,50,10,-111,-122,-86,-44,-66,-69,-11)))
                else -> (StrVault.k(1374169359, 767268370, byteArrayOf(-88,58,-109,-85,-72,33,-11,75,1,28,-33,-36,126,-24,-117,-68,53,-4,91,-29,55,-25,-97,-97,-104,-72,120,-18,18,-18,39,-81,67,88,56,-106,-106,-74,3,-45,75,-111,96,-53,-58,68,-75,71,5,-73,83,-9)) + ((maxPanelHz).toString()) + StrVault.k(457608129, 1992788761, byteArrayOf(23,-52,121,85,127,-31,-2,86,-22,108,-127,39,32,88,-78,-8,-65,112,11,90,92,100,-88,60,-65,-47,-44,40,56,-109,-66,-48,-3,-49,-78,6,17,-59,115,-71,65,-43,-93,102,125,55,-120,-110,-82,-112,0,77,-76,23,-43,-51,5,8,124,87,66,-19,95,58,125,-117,118,40,-125,-88,-114,116,-61,87,-20,31,-115,7,61,-93)))
            }
            setTextColor(if (fpsLockEnabled) curTheme.accentBright else Color.argb(175, 232, 242, 255))
        }
        fpsLockApplyBtn?.apply {
            text = if (fpsLockEnabled) (StrVault.x(49046, byteArrayOf(-105,-5,-107,-75,120,119,-84), byteArrayOf(37,1,-9,-121,19,63,-38,95)) + ((fpsLockTarget).toString()) + StrVault.d(4579, byteArrayOf(108,-127,-81,-77,-35,-125,-71,-4,-118,42,56,-47,38,120,-115,-77,110,-127,-1,-42,-101,-90))) else (StrVault.d(21772, byteArrayOf(3,-115,88,24,-72,-27,74,-120,19,63,-111,-34,25,-52,98,115,-50,52,-39,-123,-54,-120,53,-3,-63,-81,115,-116,-64,97,-47,-95,64,-27)) + ((fpsLockTarget).toString()) + StrVault.x(59600, byteArrayOf(21,79), byteArrayOf(-95,-82,-115)))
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
            savePersistedStr(StrVault.x(19204, byteArrayOf(72,-68,-81,19,77,28,11), byteArrayOf(-9,40,110,-42,-85,41,85,98)), fpsLockTarget.toString())
            persistMasterConfigSilent()
            showToast((StrVault.k(1792247387, 1583228343, byteArrayOf(-82,52,86,-51,-116,-4,-69,124,77,88,-105,-127,-35,-70,-16,16,78,103,43,-97,-31,20,-103,31,1,-108,8,57,58,-34,-113,-91,-55,-72,-101,42,-110,-3,-110,33)) + ((fpsLockTarget).toString()) + StrVault.k(790604741, 1708291774, byteArrayOf(48,-72,-47,-126,-10))))
        }
    }

    private fun updateGyroChipStyle(on: Boolean) {
        gyroStateChip?.apply {
            text = if (on) StrVault.d(36892, byteArrayOf(14,98,-107,102,34,-91)) else StrVault.d(36929, byteArrayOf(-40,50,-22,111,-99,108,-21,-4))
            setTextColor(if (on) Color.parseColor(StrVault.m(1101181331, byteArrayOf(-124,-107,-85,-3,44,87,121))) else Color.WHITE)
        }
    }

    private fun applyGyroToBridge(enabled: Boolean, showMsg: Boolean) {
        val sensPct = (sliderValues[StrVault.m(899824489, byteArrayOf(-79,100,-77,-15,-15,-105,54,46,-87,-30,-5,-77))] ?: 100).coerceIn(50, 400)
        val smoothPct = (sliderValues[StrVault.k(911549747, 1387313426, byteArrayOf(-78,-56,-26,63,82,7,119,-39,60,-12,-44,90,-36,46))] ?: 35).coerceIn(0, 100)
        val deadzone = (sliderValues[StrVault.x(32598, byteArrayOf(26,-53,-23,-10,109,-83,43,-115), byteArrayOf(-6,-127,-57,21,-68,-19,-119,-12))] ?: 2).coerceIn(0, 30)
        try {
            com.teleport.so2.p0.IosGyroEngine.configure(activity.applicationContext, enabled, sensPct, smoothPct, deadzone)
        } catch (_: Throwable) {}
        if (!enabled) {
            filteredPitchDeg = 0f
            filteredRollDeg = 0f
            gyroRadarView?.updateOrientation(0f, 0f)
        }
        persistMasterConfigSilent()
        if (showMsg) {
            showToast(if (enabled) "iOS Гироскоп активен (отключи гироскоп в Standoff 2)" else "iOS Гироскоп выключен")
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
            topPlayerNick?.text = clean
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
                setColor(Color.parseColor(StrVault.k(1484827100, 733420586, byteArrayOf(63,78,-124,10,-76,42,79))))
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
            setPadding(dp(18), dp(18), dp(18), dp(18))
            applyGlass(this, GlassKind.SURFACE, 28, 1f)
        }

        // Top header
        val titleTv = TextView(activity).apply {
            text = StrVault.x(16762, byteArrayOf(-98,127,46,-76,-25,-42,-17,61,-72,17,43,-114,89,75,93,60), byteArrayOf(116,-49,-73,-45,110,-41,30,-44,-123,-123,88,80,68,-8,2,92,-101))
            setTextColor(Color.WHITE)
            textSize = 18f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
        }
        val subTv = TextView(activity).apply {
            text = StrVault.m(1633199873, byteArrayOf(5,127,-69,-25,-106,33,-17,78,-93,2,32,38,-29,49,-15,-34,125,-3,2,-109,119,-32,-34,60,-80,25,102,96,-107,-44,62,92,-80,-80,-92,41,120,-85,12,53,-41,25,3,-127,61,-27,69,-44,121,-54,-66,23,-33,-19,13,-6,-52,-100,-5,-71,-115,35,56,110,1,-106,-97,24,74,17,-100,-50,-47,120,-47,73,74,27,51,-17,2,79,108,77,4,-111,-123,112,116,108,7,119,-91,-12,-41,-108,27,45,-86,46,40,-38,54,108,-1,-84,96,59,-110,-42,-105,89,104,-36,14,-87,-26,-55,-127,-73,-17,-125,119,74,-52,102))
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
            text = StrVault.m(1408513898, byteArrayOf(49,-8,46))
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
                    capsuleLabel.text = StrVault.k(1137151273, 31074938, byteArrayOf(-122,124,113,55,58,-37,25,-35,26,-21,43,-84,110,38,107,57,104,104,-17,104,89,-3,-100,20,34,123,-30,75,-98,-96,105,-93,31,-111,52,104,59,8))
                }
                2 -> {
                    capsuleLabel.text = StrVault.x(22760, byteArrayOf(-31,-2,-57,1,-84,-99), byteArrayOf(112,100,120,59,59,71))
                }
            }
        }

        fun runHiddenVirtualSpaceSolveAndTest() {
            testRunnable?.let { mainHandler.removeCallbacks(it) }
            phase = 1
            statusTv.text = StrVault.m(1486066816, byteArrayOf(77,46,68,125,24,27,108,-48,-84,-61,43,43,6,6,-70,82,-125,-123,18,47,90,86,94,78,-78,33,-91,-105,55,-27,18,24))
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
                        1 -> StrVault.k(999142647, 671475015, byteArrayOf(-8,61,-52,32,77,70,23,127,56,98,-32,-113,-111,105,96,49,-16,-108,-121,-57,-126,-98,-22,45,-72,83,114,-114,-101,-72,35,-115,105,1,38,17,77,-80,31,-61,106,113,85,-35,-79,-109,126,67,14,76,43,-94,54,-43,-57,81,112,76,-125,100,-106,-100))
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
                showToast(StrVault.k(1837391607, 1019862223, byteArrayOf(20,27,53,7,-35,61,-71,-34,-53,17,-97,75,49,14,97,-95,21,-57,-47,-46,23,53,-66,124,119,80,-4,-6,62,41,-109,-123,-79,38,-83,15,24,75,-13,-44,-2,4,92,55,90,1,-52,6,100,22,-91,-114,60,109,-86,-11,112,92,-67,-68,-97,-26,-2,-33,98,-14,46,-83,25,95,-41,-27)))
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
                showToast((StrVault.k(1881653337, 576548954, byteArrayOf(-62,81,-80,-90,-124,26,98,-65,28,-73,116,-8,-112,-104,-3,-7,89,114,-84,-81,111,-35,33,-126,-85,116,105,93,102,114,-120,-92,50,104,-91,90,88,-118,6,104,-43,-11,-89)) + ((lbl).toString()) + StrVault.m(311770366, byteArrayOf(68,-8)) + ((safeAutoSharp).toString()) + StrVault.d(12227, byteArrayOf(113,-53))))
            } catch (t: Throwable) {
                animateModalHide(overlay)
                showToast((StrVault.m(1692498459, byteArrayOf(56,-116,-48,-99,-97,-64,-38,-105,-6,44,-36,51,99,60,0,59,2,78,-98,-98,23,-42,66,-40,79,-89,42,-119,-119,26,-105,114,43,110,45,-97,-10,95,-12,-105,76,-81,-65,46,-112,-96,124,93,65,113,46,9,-82,-127)) + ((t.javaClass.simpleName).toString())))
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
        showToast((StrVault.d(2543, byteArrayOf(12,41,-10,87,-92,122,-48,-13,122,-97,-14,-42,-26,11,-60,-38,79,-31,-43,50)) + ((removed?.name ?: id).toString()) + StrVault.k(1101019230, 483254659, byteArrayOf(50,-5,113,-96,16,56,-48,-123,114,105,-54,-70,114,61,47))))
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
            setPadding(dp(18), dp(18), dp(18), dp(18))
            applyGlass(this, GlassKind.SURFACE, 28, 1.1f)
            isClickable = true
        }
        box.addView(TextView(activity).apply {
            text = StrVault.m(569638048, byteArrayOf(82,69,78,-17,92,9,11,36,97,85,26,-113,98,96,42,-97,58,-59,15,-125,73,-13,-31,106,-85,-89,-87,-128,121,72,-11,127,-123,-88,106,90,-37,-28,81,-32,-31,-16,26,-35,47,127,-34,25,101,-93,-113,-106,67,-32,61,68,-13,-15,-126,-41,-88,71,-116))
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
        btnRow.addView(createPrimaryButton(StrVault.k(1022289087, 72941693, byteArrayOf(-16,-68,60,47,-41,38,77,39,-29,7,-37,-33,123,-35,-93,-74,119,-8,81,-41,89,117,-14,65,22,-57,-62,29,52,-81,-99,15,64,8))) {
            val txt = configExportCodeTv?.text?.toString().orEmpty()
            if (txt.count { it.isDigit() } >= 30) {
                val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText(StrVault.k(1182485242, 2051550138, byteArrayOf(-122,2,-124,-101,43,-35,57,-27,-20,-54,-113,-90)), txt))
                showToast(StrVault.d(30273, byteArrayOf(116,-26,91,-14,83,43,45,25,118,93,-61,64,78,54,-115,60,56,31,20,-12,-89,-22,-123,-54,36,107,94,118,26,2,-68,-53,99,-120,82,-92,45,113,-118,-78,-119,18,124,77,-63,4,42,-126,21,-78,-118,93,-21,28,-7,-64,-14,-33,-88,95,-90,-86,-120,-42,64,122,67,-14,70,109,27,-73,82)))
            } else {
                showToast(StrVault.k(982632594, 457179856, byteArrayOf(61,-27,72,-45,79,23,33,-57,13,84,-107,22,-124,69,12,117,-84,96,-56,-58,22,104,66,29,41,-110,-126,-123,-79,-87,-91,-33,9,2,-23,85,88,-114,-115,47,43,-13,-27,46,-31,56,-12,-75,-86,-87,10,-102,-59,-77,54,-94)))
            }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f).apply { marginEnd = dp(8) })
        btnRow.addView(createSecondaryButton(StrVault.m(527228055, byteArrayOf(111,-50,-18,-118,19,-6,114,-32,39,-100,7,-63,-72,-25,-15,108,107,-122,124,-3,-73,38,10,125))) {
            refreshConfigExportModalCode()
            showToast(StrVault.x(53424, byteArrayOf(41,-82,53,-116,9,-117,23,-113,8,80,-93,-19,57,95,1,-5,-102,-66,-55,-83,-3,-67,-23,-39,-42,-5,112,-12,-2,-46,77,-23,-117,120), byteArrayOf(-15,118,-110,-63,67,-122,-107,110,117,-124,-48,-97,-6,-43,-100,-116,40,68,-58,52,71,68,-21,91,-91,8,-72,101,-89,57,125,97,-24,94)))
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
            setPadding(dp(18), dp(18), dp(18), dp(18))
            applyGlass(this, GlassKind.SURFACE, 28, 1.1f)
            isClickable = true
        }
        box.addView(TextView(activity).apply {
            text = StrVault.d(41019, byteArrayOf(53,75,24,-87,-122,-18,-7,-86,123,-32,-119,70,-119,-49,-23,-56,-17,-110,36,62,-128,-103,15,-95,62,17,-24,67,45,-75,-37,61))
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
        pasteRow.addView(createSecondaryButton(StrVault.d(28488, byteArrayOf(-51,-111,11,78,-10,85,108,-87,118,19,85,-63,87,83,69,60,101,-123,-86,-102,-111,-93,-59,51,36,94,83,37,-61,106,5,-84,79,13,98,91,108,45,124))) {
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

        box.addView(createPrimaryButton(StrVault.k(1102903159, 575350525, byteArrayOf(107,-78,-53,36,-45,11,-13,106,-128,-8,87,58,107,-6,16,20,-87,100,112,104,-71,-124,9,89,-128,-103,4,104,-83,-40,-39,90,75,-47,-94,-75,-3,4,12,40,-58,-62,8,-16,126,125,-29,2,82))) {
            val raw = codeEt.text?.toString().orEmpty().trim()
            if (raw.count { it.isDigit() } < 30) {
                showToast(StrVault.m(1091611951, byteArrayOf(125,-28,-14,40,9,-126,5,-120,-48,-108,29,42,-8,-31,112,82,10,63,-11,12,-75,86,36,124,-7,39,-29,68,-8,0,65,32,-53,20,-70,86,4,-105,-111,48,123,-61,108,120,-87,-16,37,-118,-84,127,-16,124,-87,-54,112,68,-43,120,80,73,-48,-96,23,54,-1,87,114,-6)))
                return@createPrimaryButton
            }
            val added = importNativeEncryptedConfig(raw, nameEt.text?.toString().orEmpty())
            if (added != null) {
                animateModalHide(backdrop)
                showToast((StrVault.k(1278892834, 458886037, byteArrayOf(-78,-82,67,53,106,-37,45,95,-58,14,-18,103,20,31,-84,-102,38,39,-51)) + ((added.name).toString()) + StrVault.m(1652107643, byteArrayOf(-99,-30,108,49,28,123,34,-100,81,95,35,-125,-99,-127,-85,-5,-66,79,16,5,-2,-16,30,-43,-123,-116,91,119,-77,45,-51,52,-95,-74,-121,-11,-125,-32,85,26,79,10,43,-31,-31,-24))))
            } else {
                showToast(StrVault.x(21963, byteArrayOf(120,-119,77,-64,93,-52,99,-118,81,-49,-19,55,9,-99,83,78,14,-19,15,-98,123,-124,6,5,1,-8,-98,59,3,-25,-114,-21,94,26,-77,31,-63,14), byteArrayOf(40,-88,-54,102,-94,34,-103,30,-28,33,62,57,-51,15,98,13,-16,-10,30,125,46,-72,40,91,-38,-67,63,2,80,125,-82,44,60,60,89,-74,35,45)))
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
            setPadding(dp(18), dp(18), dp(18), dp(18))
            applyGlass(this, GlassKind.SURFACE, 28, 1.1f)
            isClickable = true
        }
        box.addView(TextView(activity).apply {
            text = StrVault.k(682675735, 1042625181, byteArrayOf(90,100,101,99,1,-40,-21,-50,14,-52,17,59,44,80,64,-17,-43,10,-92,74,-50,-22,-123,-87,94,89,85,-54,101,40,121,-70,5))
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

        box.addView(createPrimaryButton(StrVault.m(615960112, byteArrayOf(63,-59,-60,-82,125,-75,-22,-32,-22,-20,-37,104,50,-88,-19,16,30,106,-42,-86,-1,88,-71,4,-83,104,-96,108,-61,17,-19,-109,-124,1,101,-4,-119,1,99,64,80,29,88,-39))) {
            animateModalHide(backdrop)
            openConfigImportModal()
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

        val delBtn = createDangerButton(StrVault.x(40736, byteArrayOf(-58,3,101,-58,-45,-48,-125,84,97,35,104,24,30,-117,-98,0,-36,65,-100,72), byteArrayOf(32,-56,-112,98,-33,54,-85,-55,-105,-110,43,-98,124,98,38,-74,-105,84,-62,3,-70))) {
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
                showEdgeTransferHint(+1, StrVault.k(1444065988, 2014355391, byteArrayOf(-69,-31,33,-91,-45,-128,58,-18,-86,17,-122,-33,25,-117,-35,74,-98,70,93,-15,-23,32,-92,-73,114,48,79,-118,1,-60,19,-43,-78)), blocked = true)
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
        showToast(StrVault.x(36986, byteArrayOf(108,36,-88,-17,-47,-41,120,-110,-51,-21,-26,24,117,-99,79,-109,-4,-11,-111,1,81,75,32,-86,36,45,107,-87,59,24,-11,-114,38,-74,30,37,-35,105,-15,-37,-76,-57,39,-86,114,36,-112,59,-93,41), byteArrayOf(108,-107,-22,-69,-54,-99,22,71,32,-7,-84,-93,-126,102,-102,-58,-116,-14,-125,111,105,112,28,91,16,-22,57,3,118,20,-115,91,63,42,-73,42,-101,-10,-26,69,50,104,22,121,-77,-83,-40,-42,67,28,-9)))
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
            setPadding(dp(18), dp(18), dp(18), dp(18))
            applyGlass(this, GlassKind.SURFACE, 28, 1.1f)
            isClickable = true
        }
        box.addView(TextView(activity).apply {
            text = StrVault.d(27766, byteArrayOf(-54,43,-66,-95,-3,5,24,75,-45,-41,65,10,-85,101,-1,-1,112,-114,98,107,-52,-18,98,-22,-123,-27,-99,97,-96,-13,79,100,-16,-65,35,1,-76,28,-81,82,92,18,66))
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

        box.addView(createPrimaryButton(StrVault.d(22622, byteArrayOf(-40,-45,17,-100,-73,-34,-40,-110,-53,-62,48,61,-49,-50,17,112,127,79,-85,-54,-105,111,52,9,-4,9,-104,45,39,51,92,96,-128,-65,-20,26,-102,95,120,88,82,-5,74,-46,58,14,-65,73,-24,46,-57,-41,88,-36,-13,-99,37,-112,106,92,-6,33,-106,53,-108))) {
            exitUiEditMode(saveChanges = true)
            showToast(StrVault.k(762226747, 1693563619, byteArrayOf(4,76,113,70,66,-73,35,-102,-2,-97,-52,54,68,-34,7,112,-58,96,9,-38,-62,-101,58,-104,-50,26,6,-87,99,-47,1,-38,42,18,-53,-99,109,-80,-58,-66,89,38,14,-41,9,-104,71,-61,78,-93,127,-66,94,-127,12,-76,-53,17,-5,-93,32,-127)))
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
            setPadding(dp(18), dp(18), dp(18), dp(18))
            applyGlass(this, GlassKind.SURFACE, 28, 1.1f)
            isClickable = true
        }
        box.addView(TextView(activity).apply {
            text = StrVault.k(1170931782, 462965174, byteArrayOf(43,-111,121,51,105,-16,-48,120,43,-112,72,115,-51,-2,98,-60,-70,-55,33,102,-39,126,33,37,63,12,-95,-96,-56,4,-35,-102,-28,74,34,16,104,-70,-101,52,101,-84))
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
        val tgCol = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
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
        mainRow.addView(createPrimaryButton(StrVault.d(14418, byteArrayOf(-50,-101,12,60,12,74,9,72,-101,-40,27,21,71,20,11,110,-112,-110,-25,-121,73,-52,1,-86,100,-15,-35,-98,-33,-121,-46,-76,-41,51,-13,-28))) {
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
                        val msg = (StrVault.m(1132924878, byteArrayOf(62,-5,-9,-112,82,91,-121,36,116,-115,8,113,-38,16,-118,-13,-78,-45,14,105,-85,-46,-16,72)) + ((res.displayPath).toString()))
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

        mainRow.addView(createSecondaryButton(StrVault.d(25850, byteArrayOf(27,-90,46,102,116,26,-13,34,49,104,115,-57,112,75,-89,5,63,117,32,41,-24,67,122,63,5,95,-11,-71,74,-31,87,50,-48,54))) {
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
                        val msg = (StrVault.k(849776976, 1649261802, byteArrayOf(-28,-51,-109,-54,-54,64,-89,57,106,-106,-105,-99,-77,-124,111,-117,-117,-22,-56,118,81,-50,-33,-69)) + ((res.displayPath).toString()))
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
            text = if (ready) StrVault.d(37299, byteArrayOf(-120,23,15,99,93,64,-127,49,-118,-76,-40,-47,-62,13)) else StrVault.d(37336, byteArrayOf(39,115,-6,119,-109,50,-74,12,-56,91,112,5,13,59,54,-27))
            setTextColor(col)
        }
        if (ready && shizukuModal?.visibility == View.VISIBLE) {
            shizukuModal?.visibility = View.GONE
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
                    applyGlass(tile, if (running) GlassKind.ACTIVE else GlassKind.CARD, 20, 1f)
                }
                replayProfileSubTv?.text = when {
                    saving -> StrVault.d(62706, byteArrayOf(66,-62,14,73,-69,106,110,-107,81,-41,114,93,12,-88,-95,-21,68,-110,-43,73,-70,-58,103,63,0,83,-16,4,-22,126,-117,26,59,-59))
                    running -> StrVault.d(33757, byteArrayOf(-2,78,1,44)) + bufferedSec + StrVault.d(47308, byteArrayOf(122,-4,109,-10,111,19,46)) + bufferedMb + StrVault.d(44350, byteArrayOf(-93,127,-98,27,-105))
                    statusNote.isNotEmpty() -> statusNote
                    else -> StrVault.d(49798, byteArrayOf(-104,85,-121,19,61,-121,14,-121,-51,-7,2,-28,25,89,-66,-14,72,109,-16,-42))
                }
            }
        })
    }

    fun onReplayPermissionResult(granted: Boolean) {
        if (destroyed) return
        if (!granted) {
            showToast(StrVault.d(14572, byteArrayOf(-111,78,6,-50,55,-65,41,-26,35,18,4,110,20,108,-9,42,-116,31,93,1,97,32,-119,-64,-71,-28,15,-113,-51,-65,96,17,-112,-25,-121,80,-97,-108,-26,96)))
        } else {
            showToast(StrVault.d(62543, byteArrayOf(-47,11,-51,-67,-113,-18,120,40,-41,-119,-77,-70,-31,126,79,-5,-29,95,-100,-23,-56,-92,79,14,-22,-90,72,58,88,66,7,-93,-70,-37,1,26,-98,116,66,-21,-94,-9,-93,-33,82,31,-29,-81,32,46,-20,-45,119,-115,-52,-89,-103,-83,-79,77,20,40,88,73,24,102,51,91,24,85,-30,-80,104,77,-70,72,46,17,-70,-5,-66,-51,2,103,-50,7,-69,23,-57)))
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
        refreshPowerStateUi(animate = true)
    }

    fun onServerPulseStateChanged(reachable: Boolean, reason: String) {
        if (destroyed) return
        if (!reachable) {
            if (isMainTeleportOn) {
                isMainTeleportOn = false
                savePersistedStr(StrVault.x(52126, byteArrayOf(-62,-13,-44,46,-102,-102,0,70), byteArrayOf(75,-118,89,-41,-33,49,18,-53,42)), StrVault.m(1202246517, byteArrayOf(-22,28,26)))
                refreshPowerStateUi()
            }
            if (bridge.getSavedKey().isNullOrBlank()) {
                showAuthScreen(reason.ifBlank { StrVault.k(1007886627, 800272834, byteArrayOf(41,61,-5,56,-11,-79,101,-2,103,125,90,38,-45,-107,-1,95,23,61,116,77,-117,-88,71,-54,44,120,118,-19,-114,-30,-108,-125,-81,-28,-70,21,-45,-54,-120,-87,-89,51,-23,-2,-6,-69,51,65,66,28,55,42,-36,-30,8,81,-99,-122,-11,61,39,87,-36,-52,70,95,-50,-18,118,-91,43,116,127,44,-34,123,105,-51,103,124,0,-29)) })
            } else {
                showToast(StrVault.x(10911, byteArrayOf(-19,-34,112,-104,-3,-100,79,-76,19,-106,-4,103,-41,-44,88,-46,-92,116,95,-14,18,-116,95,34,31,-67,-17,-71,-77,-111,118,29,12,-104,-69,12,102,62,5,83,1,-121,-64,29,4,99,14,33,110,-22,50,-23,-114,12,73,-104,66,-92), byteArrayOf(77,-6,-101,-92,-90,77,50,21,-51,6,101,-92,-58,-98,-46,-65,77,-110,-14,114,-29,-128,15,-22,66,51,-15,-116,60,79,-79,-79,44,-26,-16,102,-80,120,118,58,-82,88,5,76,111,112,84,119,67,-28,-127,78,-17,-93,-20,-78,-20,-53,-77)))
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
        if (destroyed || isUiPaused) return
        if (isAuthScreenShown) return
        val verified = try { bridge.isSessionHardVerified() && NativeGuard.isSessionActive() } catch (_: Throwable) { false }
        if (!verified) return
        onboardingQueue.clear()
        onboardingStepPos = 0
        onboardingAwaitingSystem = false
        onboardingActiveStep = -1
        removePermissionOnboardingOverlay()

        onboardingShizukuAutoGrantTried = false
        if (!isShizukuPermissionGranted() && isShizukuBinderAlive()) {
            onboardingQueue.add(PERM_STEP_SHIZUKU)
        }
        if (Build.VERSION.SDK_INT >= 33 && !hasRuntimePermission("android.permission.POST_NOTIFICATIONS")) {
            onboardingQueue.add(PERM_STEP_NOTIFICATIONS)
        }
        if (Build.VERSION.SDK_INT < 29 && !hasRuntimePermission("android.permission.WRITE_EXTERNAL_STORAGE")) {
            onboardingQueue.add(PERM_STEP_STORAGE)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !canDrawOverlayPermission()) {
            onboardingQueue.add(PERM_STEP_OVERLAY)
        }
        if (onboardingQueue.isEmpty()) {
            showToast("Все разрешения уже выданы. Teleport PRO готов к работе.")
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

    private var onboardingShizukuAutoGrantTried: Boolean = false

    private fun handlePermissionAllowClick(step: Int) {
        if (destroyed || onboardingAwaitingSystem) return
        if (step != PERM_STEP_SHIZUKU && isShizukuPermissionGranted()) {
            onboardingAwaitingSystem = true
            val pkg = activity.packageName
            val cmd = when (step) {
                PERM_STEP_NOTIFICATIONS ->
                    "cmd appops set " + pkg + " POST_NOTIFICATION allow; pm grant " + pkg + " android.permission.POST_NOTIFICATIONS"
                PERM_STEP_OVERLAY ->
                    "cmd appops set " + pkg + " SYSTEM_ALERT_WINDOW allow"
                PERM_STEP_STORAGE ->
                    "pm grant " + pkg + " android.permission.WRITE_EXTERNAL_STORAGE"
                else -> ""
            }
            if (cmd.isNotEmpty()) {
                runBg {
                    try {
                        com.teleport.so2.p0.TeleportEngine.execShizukuCommand(cmd)
                        Thread.sleep(180L)
                    } catch (_: Throwable) {}
                    mainHandler.post {
                        if (destroyed) return@post
                        val grantedNow = when (step) {
                            PERM_STEP_NOTIFICATIONS -> Build.VERSION.SDK_INT < 33 || hasRuntimePermission("android.permission.POST_NOTIFICATIONS")
                            PERM_STEP_OVERLAY -> Build.VERSION.SDK_INT < Build.VERSION_CODES.M || canDrawOverlayPermission()
                            PERM_STEP_STORAGE -> Build.VERSION.SDK_INT >= 29 || hasRuntimePermission("android.permission.WRITE_EXTERNAL_STORAGE")
                            else -> true
                        }
                        if (grantedNow) {
                            onboardingAwaitingSystem = false
                            onboardingStepPos++
                            showNextPermissionOnboarding()
                        } else {
                            onboardingAwaitingSystem = false
                            launchPermissionStep(step)
                        }
                    }
                }
                return
            }
            onboardingAwaitingSystem = false
        }
        launchPermissionStep(step)
    }

    private fun showNextPermissionOnboarding() {
        if (destroyed || !isUiAlive()) return
        removePermissionOnboardingOverlay()
        onboardingActiveStep = -1
        while (onboardingStepPos < onboardingQueue.size) {
            val cand = onboardingQueue[onboardingStepPos]
            val alreadyOk = when (cand) {
                PERM_STEP_SHIZUKU -> isShizukuPermissionGranted() || !isShizukuBinderAlive()
                PERM_STEP_NOTIFICATIONS -> Build.VERSION.SDK_INT < 33 || hasRuntimePermission("android.permission.POST_NOTIFICATIONS")
                PERM_STEP_STORAGE -> Build.VERSION.SDK_INT >= 29 || hasRuntimePermission("android.permission.WRITE_EXTERNAL_STORAGE")
                PERM_STEP_OVERLAY -> Build.VERSION.SDK_INT < Build.VERSION_CODES.M || canDrawOverlayPermission()
                else -> true
            }
            if (alreadyOk) onboardingStepPos++ else break
        }
        if (onboardingStepPos >= onboardingQueue.size) {
            onboardingAwaitingSystem = false
            onboardingQueue.clear()
            refreshShizukuIndicator()
            showToast("Настройка завершена. Teleport PRO готов к работе.")
            return
        }
        val step = onboardingQueue[onboardingStepPos]
        val overlay = buildPermissionStepOverlay(
            step = step,
            position = onboardingStepPos,
            total = onboardingQueue.size,
            onAllow = { handlePermissionAllowClick(step) },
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
                subtitle = "СТАТУС ЗАЩИТЫ И ЛИЦЕНЗИИ"
                body = "Разрешите Teleport PRO показывать сервисные уведомления: статус активного движка, срок действия ключа и важные события защиты. Рекламных рассылок нет."
                actionLabel = "Разрешить уведомления"
                chipLabel = "СЛУЖЕБНЫЕ ОПОВЕЩЕНИЯ"
            }
            PERM_STEP_MICROPHONE -> {
                title = "Микрофон"
                subtitle = "ЗВУК ДЛЯ МГНОВЕННОГО ПОВТОРА"
                body = "Доступ к микрофону нужен для записи игрового звука вместе с мгновенным повтором (60 секунд) и голосового чата. Запись начинается только после вашего действия."
                actionLabel = "Разрешить микрофон"
                chipLabel = "ТОЛЬКО ВО ВРЕМЯ ЗАПИСИ"
            }
            PERM_STEP_STORAGE -> {
                title = "Хранилище"
                subtitle = "СОХРАНЕНИЕ ПОВТОРОВ И ЛОГОВ"
                body = "Разрешите сохранение файлов, чтобы мгновенные повторы и экспортированные диагностические отчёты попадали в папку Загрузки устройства."
                actionLabel = "Разрешить хранилище"
                chipLabel = "ЗАГРУЗКИ УСТРОЙСТВА"
            }
            PERM_STEP_OVERLAY -> {
                title = "Поверх других приложений"
                subtitle = "ПРИЦЕЛ, HUD И ПЛАВАЮЩАЯ КНОПКА"
                body = "Чтобы показывать прицел, HUD и плавающую кнопку Teleport PRO поверх игры, откройте настройки Android и включите пункт «Поверх других приложений». После возвращения приложение продолжит настройку."
                actionLabel = "Открыть настройки"
                chipLabel = "СИСТЕМНОЕ РАЗРЕШЕНИЕ"
            }
            PERM_STEP_SHIZUKU -> {
                title = "Shizuku"
                subtitle = "РАСШИРЕННЫЕ НАСТРОЙКИ БЕЗ ROOT"
                body = "Shizuku даёт движку доступ к системным параметрам графики и разрешения без root. Подтвердите запрос Shizuku, чтобы включить максимум возможностей. Этот шаг можно пропустить и подключить позже."
                actionLabel = "Подключить Shizuku"
                chipLabel = "ДОПОЛНИТЕЛЬНЫЕ ВОЗМОЖНОСТИ"
            }
            else -> {
                title = "Разрешение"
                subtitle = "НАСТРОЙКА ДОСТУПА"
                body = "Выдайте разрешение, чтобы Teleport PRO работал со всеми функциями."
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
            setPadding(dp(22), dp(22), dp(22), dp(20))
            applyGlass(this, GlassKind.SURFACE, 28, 1.2f)
            elevation = dpf(14f)
            isClickable = true
        }

        box.addView(View(activity).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.TRANSPARENT, Color.argb(185, 255, 255, 255), Color.TRANSPARENT)
            ).apply { cornerRadius = dpf(999f) }
        }, LinearLayout.LayoutParams(dp(96), dp(2)).apply { bottomMargin = dp(14) })

        val emblemBadge = TextView(activity).apply {
            text = when (step) {
                PERM_STEP_NOTIFICATIONS -> "🔔"
                PERM_STEP_MICROPHONE -> "🎙"
                PERM_STEP_STORAGE -> "📁"
                PERM_STEP_OVERLAY -> "✦"
                PERM_STEP_SHIZUKU -> "⚡"
                else -> "TP"
            }
            setTextColor(Color.WHITE)
            textSize = 26f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            gravity = Gravity.CENTER
            applyGlass(this, GlassKind.ACTIVE, 999, 1.2f)
        }
        box.addView(emblemBadge, LinearLayout.LayoutParams(dp(74), dp(74)))

        box.addView(TextView(activity).apply {
            text = "РАЗРЕШЕНИЕ  ${position + 1} / $total"
            setTextColor(curT.accentBright)
            textSize = 10.5f
            letterSpacing = 0.14f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(12)
            bottomMargin = dp(8)
        })

        box.addView(TextView(activity).apply {
            text = title
            setTextColor(Color.WHITE)
            textSize = 21f
            letterSpacing = 0.02f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        box.addView(TextView(activity).apply {
            text = subtitle
            setTextColor(Color.argb(190, 224, 232, 245))
            textSize = 10.5f
            letterSpacing = 0.10f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(5)
            bottomMargin = dp(14)
        })

        val infoCard = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(15), dp(13), dp(15), dp(13))
            applyGlass(this, GlassKind.CARD, 20, 1f)
        }
        infoCard.addView(TextView(activity).apply {
            text = chipLabel
            setTextColor(curT.accentBright)
            textSize = 9.5f
            letterSpacing = 0.12f
            typeface = Typeface.create(activeFont(), Typeface.BOLD)
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
        infoCard.addView(TextView(activity).apply {
            text = body
            setTextColor(Color.argb(220, 236, 240, 248))
            textSize = 13f
            gravity = Gravity.CENTER
            setLineSpacing(dpf(3f), 1f)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        box.addView(infoCard, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(12)
        })

        box.addView(TextView(activity).apply {
            text = "Разрешение можно изменить в любой момент в настройках Android."
            setTextColor(Color.argb(150, 210, 218, 232))
            textSize = 10.5f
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

    fun onCapsuleResult(resultJson: String) {
        try {
            val o = JSONObject(resultJson)
            if (!o.optBoolean(StrVault.m(1956025500, byteArrayOf(114,104)), true)) {
                val err = o.optString(StrVault.m(194405889, byteArrayOf(10,-85,-94,-33,-24)), "")
                if (err.isNotBlank()) showToast((StrVault.d(9008, byteArrayOf(-45,47,-15,-15,-70,44,102,117,-45,71,-85,53,-84,12,61,-3)) + ((err).toString())))
            }
        } catch (_: Throwable) {}
    }

    fun applySystemBarInsets(topPx: Int, bottomPx: Int) {
        if (topPx == insetTopPx && bottomPx == insetBottomPx) return
        insetTopPx = topPx.coerceAtLeast(0)
        insetBottomPx = bottomPx.coerceAtLeast(0)
        mainScrollColumn?.setPadding(dp(11), insetTopPx + dp(10), dp(11), dp(100) + insetBottomPx)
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
        animatedBgView?.resume()
        hdBgView?.resume()
        shaderFxView?.resume()
        snowBgView?.resume()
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
            val wantDaemonNow = wantOn && chunkDaemonEnabled && !isIosPresetId(currentPresetId)
            val engineAlive = try { com.teleport.so2.p0.TeleportEngine.isEngineRunning() } catch (_: Throwable) { false }
            val daemonLive = try { bridge.isTouchRelayDaemonAlive() } catch (_: Throwable) { false }
            if (wantOn && !userExplicitlyTurnedOff && !isAuthScreenShown && bridge.isShizukuReady()) {
                if (!engineAlive || (wantDaemonNow && !daemonLive)) {
                    com.teleport.so2.p0.TeleportEngine.setChunkDaemonEnabled(wantDaemonNow)
                    val t = readProfileTuning(currentPresetId)
                    pushTuningToBridgeSync(t, pushNow = false)
                    bridge.startTeleport(currentPresetId)
                }
            }
            mainHandler.post {
                if (destroyed) return@post
                val finalOn = wantOn && !userExplicitlyTurnedOff
                if (finalOn != isMainTeleportOn) {
                    isMainTeleportOn = finalOn
                    refreshPowerStateUi(animate = false)
                }
                setSyncedToggleProgrammatic("tp_chunk_daemon_ui", finalOn && chunkDaemonEnabled && !isIosPresetId(currentPresetId))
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
        GleamSyncEngine.clearCards()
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
