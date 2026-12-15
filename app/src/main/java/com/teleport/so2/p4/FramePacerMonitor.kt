package com.teleport.so2.p4

import com.teleport.so2.*
import com.teleport.so2.p0.*

import android.app.Activity
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.FrameMetrics
import android.view.Window
import java.util.Locale

object FramePacerMonitor {

    @Volatile private var liveFps: Float = 0f
    @Volatile private var liveFrameMs: Float = 0f
    @Volatile private var jankFrames: Int = 0
    @Volatile private var totalFrames: Int = 0
    @Volatile private var windowWidth: Int = 0
    @Volatile private var windowHeight: Int = 0
    @Volatile private var trackingEnabled: Boolean = false
    private var attachedWindow: Window? = null
    private var frameListener: Window.OnFrameMetricsAvailableListener? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    @JvmStatic
    fun attach(activity: Activity?) {
        if (activity == null) return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val b = activity.windowManager.currentWindowMetrics.bounds
                windowWidth = b.width()
                windowHeight = b.height()
            } else {
                val dm = activity.resources.displayMetrics
                windowWidth = dm.widthPixels
                windowHeight = dm.heightPixels
            }
        }
        val w = activity.window ?: return
        if (attachedWindow === w && frameListener != null) {
            resume()
            return
        }
        detach()
        runCatching {
            val l = Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
                if (!trackingEnabled) return@OnFrameMetricsAvailableListener
                totalFrames++
                val durNs = metrics.getMetric(FrameMetrics.TOTAL_DURATION)
                val targetHz = TeleportEngine.getDeviceMaxRefreshRate().coerceIn(60, 240)
                val budgetNs = (1_000_000_000L / targetHz.toLong()) + 2_000_000L
                if (durNs > budgetNs) jankFrames++
                if (durNs in 500_001L..249_999_999L) {
                    val ms = durNs / 1_000_000.0f
                    liveFrameMs = if (liveFrameMs <= 0f) ms else (liveFrameMs * 0.85f + ms * 0.15f)
                    liveFps = (1000f / liveFrameMs.coerceAtLeast(4.0f)).coerceAtMost(240f)
                }
            }
            w.addOnFrameMetricsAvailableListener(l, mainHandler)
            attachedWindow = w
            frameListener = l
            trackingEnabled = true
        }
    }

    @JvmStatic
    fun resume() {
        trackingEnabled = true
    }

    @JvmStatic
    fun pause() {
        trackingEnabled = false
    }

    @JvmStatic
    fun detach() {
        trackingEnabled = false
        val w = attachedWindow
        val l = frameListener
        attachedWindow = null
        frameListener = null
        if (w != null && l != null) {
            runCatching { w.removeOnFrameMetricsAvailableListener(l) }
        }
    }

    @JvmStatic
    fun getTelemetryJson(): String {
        val maxHz = TeleportEngine.getDeviceMaxRefreshRate()
        val fpsVal = if (liveFps > 1f) liveFps else 0f
        val msVal = if (liveFrameMs > 0.5f) liveFrameMs else 0f
        val smoothPct = if (totalFrames > 0) {
            (100.0f * (1.0f - (jankFrames.toFloat() / totalFrames.toFloat()))).coerceIn(0f, 100f)
        } else 0f
        return String.format(Locale.US, StrVault.d(41923, byteArrayOf(7,68,-111,41,27,-103,4,-104,-29,26,-14,2,-66,50,89,-98,127,91,-92,66,-25,112,80,-28,-47,-48,54,121,-126,-128,-54,-15,-73,99,85,10,-15,111,86,-71,-90,-126,1,115,125,4,-8,-71,24,30,84,46,35,6,38,-54,-30,-34,-72,42,126,-26,15,-2,-105,14,-126,17,69,-65,-54,-4)), fpsVal, msVal, maxHz, smoothPct, windowWidth, windowHeight)
    }
}
