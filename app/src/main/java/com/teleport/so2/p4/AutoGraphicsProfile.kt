package com.teleport.so2.p4

import com.teleport.so2.*
import com.teleport.so2.p0.*

import android.app.ActivityManager
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import kotlin.math.roundToInt

/**
 * Automatic Device-Adaptive UI Graphics Profile (v259):
 * Detects hardware tier (RAM, CPU cores, refresh rate, Android API) at startup
 * and dynamically adapts Liquid Glass blur radius, snowfall density, shader tick rate,
 * and animation timing with ZERO manual user switches.
 * Automatically steps down under system memory pressure (onTrimMemory / onLowMemory).
 */
object AutoGraphicsProfile {

    enum class Tier(
        val label: String,
        val blurScale: Float,
        val snowFlakes: Int,
        val snowTreats: Int,
        val snowFrameDelayMs: Long,
        val chromeTickMs: Long,
        val modalDurationScale: Float,
        val useReducedMotion: Boolean
    ) {
        ECO(
            label = StrVault.x(45225, byteArrayOf(1,89,-17,-23,7,60,-29,-67,-11), byteArrayOf(121,-1,-90,-116,-92,87,-33,118,-42)),
            blurScale = 0.65f,
            snowFlakes = 18,
            snowTreats = 5,
            snowFrameDelayMs = 50L,
            chromeTickMs = 74L,
            modalDurationScale = 0.68f,
            useReducedMotion = false
        ),
        BALANCED(
            label = StrVault.d(42854, byteArrayOf(-94,74,98,35,80,45,112,-126,108,3,87,-121,-75,-12,-44,-18,45,-88,-48,-100,-99,103,-19,-94)),
            blurScale = 0.85f,
            snowFlakes = 36,
            snowTreats = 9,
            snowFrameDelayMs = 36L,
            chromeTickMs = 48L,
            modalDurationScale = 0.88f,
            useReducedMotion = false
        ),
        ULTRA(
            label = StrVault.x(41997, byteArrayOf(89,61,-55,-106,-113,108,-5,-107,-31,127,-114,62), byteArrayOf(-92,10,83,-84,77,103,-80,-14,-23,-69,54,-3)),
            blurScale = 1.00f,
            snowFlakes = 58,
            snowTreats = 14,
            snowFrameDelayMs = 24L,
            chromeTickMs = 33L,
            modalDurationScale = 1.00f,
            useReducedMotion = false
        )
    }

    @Volatile
    private var currentTier: Tier = Tier.BALANCED

    @Volatile
    private var lowRamMode: Boolean = false

    @Volatile
    private var initialized: Boolean = false

    @JvmStatic
    fun init(ctx: Context?) {
        if (ctx == null) return
        val app = ctx.applicationContext
        val cores = Runtime.getRuntime().availableProcessors()
        val sdk = Build.VERSION.SDK_INT
        // v373: дефолт при сбое ActivityManager — 2048 (ECO), а не 4096:
        // устройство с 2 ГБ при сбое детекта попадало в BALANCED
        var totalRamMb = 2048L
        var isLowRam = false
        runCatching {
            val am = app.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            if (am != null) {
                isLowRam = am.isLowRamDevice
                val mi = ActivityManager.MemoryInfo()
                am.getMemoryInfo(mi)
                if (mi.totalMem > 0L) {
                    totalRamMb = mi.totalMem / (1024L * 1024L)
                }
            }
        }
        val maxHz = detectMaxDisplayHz(app)
        lowRamMode = isLowRam || totalRamMb <= 3200L

        val detected = when {
            isLowRam || totalRamMb < 4200L || cores <= 4 || sdk < 29 -> Tier.ECO
            totalRamMb >= 7000L && cores >= 8 && sdk >= 31 && maxHz >= 115 -> Tier.ULTRA
            else -> Tier.BALANCED
        }
        currentTier = detected
        initialized = true
        SafeDiagLogger.logAction(
            StrVault.k(57202975, 727638487, byteArrayOf(24,-97,-106,98,-102,24)),
            (StrVault.m(1241355295, byteArrayOf(4,31,-48,-26,-126,3,55,31,-22,-56,12,61)) + ((detected.name).toString()) + StrVault.k(2016298343, 1127292555, byteArrayOf(74,10,-53,6,-114)) + ((totalRamMb).toString()) + StrVault.m(1469524843, byteArrayOf(70,34,-126,12,-67,-75,79,20,30)) + ((cores).toString()) + StrVault.x(34531, byteArrayOf(-113,104), byteArrayOf(-64,12)) + ((maxHz).toString()) + StrVault.k(1491005889, 1879663838, byteArrayOf(-10,127,-104,-114,-61,29,-75)) + ((sdk).toString()) + StrVault.x(21762, byteArrayOf(-94,90,62,9), byteArrayOf(-24,-7,-29,-90)) + ((lowRamMode).toString()))
        )
    }

    private fun detectMaxDisplayHz(app: Context): Int {
        var best = runCatching { TeleportEngine.getDeviceMaxRefreshRate() }.getOrDefault(60)
        runCatching {
            val dm = app.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
            val disp = dm?.getDisplay(Display.DEFAULT_DISPLAY)
            if (disp != null) {
                var fMax = disp.refreshRate
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    val modes = disp.supportedModes
                    if (modes != null) {
                        for (m in modes) {
                            if (m.refreshRate > fMax) fMax = m.refreshRate
                        }
                    }
                }
                val rounded = fMax.roundToInt()
                if (rounded > best) best = rounded
            }
        }
        return best.coerceAtLeast(60)
    }

    @JvmStatic
    fun onMemoryPressure() {
        val next = when (currentTier) {
            Tier.ULTRA -> Tier.BALANCED
            Tier.BALANCED -> Tier.ECO
            Tier.ECO -> Tier.ECO
        }
        if (next != currentTier) {
            currentTier = next
            SafeDiagLogger.logAction(StrVault.k(675037220, 630179143, byteArrayOf(14,113,96,30,-108,-82)), (StrVault.k(890544520, 1297642479, byteArrayOf(43,-101,-13,78,17,48,-8,-37,-109,-88,69,43,-67,-95,119,99,-49,-54,125,-106,-81,80,-37,-58,-20,45,8,-75)) + ((next.name).toString()) + StrVault.d(35537, byteArrayOf(-55,75,-27,28,96,-111,40,-89,-104,-64,118,-43,-92,117,-118,21,58,80))))
        }
    }

    @JvmStatic fun tier(): Tier = currentTier
    @JvmStatic fun label(): String = currentTier.label
    @JvmStatic fun blurScale(): Float = currentTier.blurScale
    @JvmStatic fun snowFlakeLimit(baseCount: Int): Int = currentTier.snowFlakes.coerceAtMost(baseCount)
    @JvmStatic fun snowTreatLimit(baseCount: Int): Int = currentTier.snowTreats.coerceAtMost(baseCount)
    @JvmStatic fun snowFrameDelayMs(): Long = currentTier.snowFrameDelayMs
    @JvmStatic fun chromeTickMs(): Long = currentTier.chromeTickMs
    @JvmStatic fun scaleDuration(baseMs: Long): Long = (baseMs * currentTier.modalDurationScale).toLong().coerceAtLeast(80L)
    @JvmStatic fun isLowMotionDevice(): Boolean = lowRamMode || currentTier.useReducedMotion
    @JvmStatic fun isInitialized(): Boolean = initialized
}
