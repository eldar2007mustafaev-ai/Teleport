package com.teleport.so2.p0

import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

data class VelocityProfile(
    val tag: String = "STICKY_026",
    val microZonePxPerSec: Float = 520f,
    val midZonePxPerSec: Float = 1600f,
    val flickZonePxPerSec: Float = 4600f,
    val weightMult: Float = 0.48f,
    val gripBrakeMult: Float = 0.43f,
    val flickSharpMult: Float = 1.40f,
    val headLevelLock: Float = 0.78f,
    val verticalRatio: Float = 0.74f
)

class VelocityTracker(
    @Volatile private var profile: VelocityProfile = VelocityProfile()
) {
    private var emaSpeed = 0f
    private var currentMult = 0.50f
    private var lastTimeNs = 0L

    fun setProfile(next: VelocityProfile) {
        profile = next
        reset()
    }

    fun getProfile(): VelocityProfile = profile

    fun reset() {
        emaSpeed = 0f
        currentMult = profile.weightMult
        lastTimeNs = 0L
    }

    fun evaluateMultiplier(dxPx: Float, dyPx: Float, nowNs: Long): Float {
        val p = profile
        val dtSec = if (lastTimeNs > 0L && nowNs > lastTimeNs) {
            ((nowNs - lastTimeNs) / 1_000_000_000f).coerceIn(0.002f, 0.025f)
        } else {
            0.008f
        }
        lastTimeNs = nowNs

        val rawSpeed = hypot(dxPx.toDouble(), dyPx.toDouble()).toFloat() / dtSec
        val isBraking = emaSpeed >= 680f && rawSpeed < emaSpeed * 0.76f
        emaSpeed = if (emaSpeed <= 1f || isBraking) rawSpeed else (emaSpeed * 0.70f + rawSpeed * 0.30f)
        val speed = rawSpeed * 0.55f + emaSpeed * 0.45f

        val target = when {
            isBraking -> p.gripBrakeMult
            speed <= p.microZonePxPerSec -> p.weightMult
            speed <= p.midZonePxPerSec -> {
                val u = ((speed - p.microZonePxPerSec) / max(1f, p.midZonePxPerSec - p.microZonePxPerSec)).coerceIn(0f, 1f)
                val s = u * u * (3f - 2f * u)
                p.weightMult + (1.0f - p.weightMult) * s
            }
            else -> {
                val u = ((speed - p.midZonePxPerSec) / max(1f, p.flickZonePxPerSec - p.midZonePxPerSec)).coerceIn(0f, 1f)
                val s = u * u * (3f - 2f * u)
                1.0f + (p.flickSharpMult - 1.0f) * s
            }
        }

        currentMult = if (target <= currentMult) target else (currentMult + (target - currentMult) * 0.45f)
        return min(1.46f, max(0.40f, currentMult))
    }

    fun toRelayTuningKv(baseGain: Float = 1.0f): String {
        val p = profile
        val sharpGain = (((p.flickSharpMult - 1.32f) / 0.12f).coerceIn(0f, 1f) * 2.0f)
        return buildString {
            append("gain=").append(String.format(java.util.Locale.US, "%.2f", baseGain.coerceIn(0.60f, 1.80f))).append('\n')
            append("gain_x=1.00\n")
            append("gain_y=1.00\n")
            append("deadzone_px=0.10\n")
            append("axis_lock_factor=").append(String.format(java.util.Locale.US, "%.2f", p.headLevelLock.coerceIn(0.40f, 0.90f))).append('\n')
            append("snap_deg=11.0\n")
            append("phase_lead_jerk=1\n")
            append("phase_lead_gain=").append(String.format(java.util.Locale.US, "%.2f", sharpGain)).append('\n')
            append("kalman_strength=0.35\n")
            append("tap_lock_ms=0\n")
            append("anchor_lock=0\n")
            append("hard_brake=0\n")
            append("settle_ms=0\n")
        }
    }
}
