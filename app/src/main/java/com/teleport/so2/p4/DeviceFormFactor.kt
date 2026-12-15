package com.teleport.so2.p4

import com.teleport.so2.*
import com.teleport.so2.p0.*

import android.content.Context
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Conservative shared phone/tablet classification (Kotlin, v257).
 * Orientation alone is never treated as evidence of a tablet.
 */
object DeviceFormFactor {

    @JvmStatic
    fun isTablet(context: Context?): Boolean {
        if (context == null) return false
        return runCatching {
            val dm = context.resources.displayMetrics ?: return false
            isTablet(context, dm.widthPixels, dm.heightPixels, dm.xdpi, dm.ydpi)
        }.getOrDefault(false)
    }

    @JvmStatic
    fun isTablet(context: Context?, widthPx: Int, heightPx: Int, xdpi: Float, ydpi: Float): Boolean {
        if (context != null) {
            val swDp = runCatching { context.resources.configuration?.smallestScreenWidthDp ?: 0 }.getOrDefault(0)
            if (swDp >= 600) return true
        }
        val shortSide = min(widthPx, heightPx)
        val longSide = max(widthPx, heightPx)
        if (shortSide < 1000 || longSide <= 0) return false
        val aspect = longSide.toDouble() / shortSide.toDouble()
        if (aspect > 1.95 || !isPlausibleDpi(xdpi) || !isPlausibleDpi(ydpi)) return false
        val meanDpi = (xdpi.toDouble() + ydpi.toDouble()) * 0.5
        val diagonalInches = hypot(longSide.toDouble(), shortSide.toDouble()) / meanDpi
        return diagonalInches in 7.2..18.0
    }

    private fun isPlausibleDpi(dpi: Float): Boolean = !dpi.isNaN() && !dpi.isInfinite() && dpi in 80f..1000f
}
