package com.teleport.so2.p0

import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

data class VelocityProfile(
    val tag: String = "RAZOR_STICKY_026",
    val microZonePxPerSec: Float = 180f,
    val shortFlickPxPerSec: Float = 950f,
    val longFlickPxPerSec: Float = 2200f,
    val microBaseMult: Float = 1.05f,
    val gripBrakeMult: Float = 0.90f,
    val shortFlickMult: Float = 1.56f,
    val longFlickMult: Float = 1.82f,
    val headLevelLock: Float = 0.48f,
    val verticalRatio: Float = 0.93f
)

class VelocityTracker(
    @Volatile private var profile: VelocityProfile = VelocityProfile()
) {
    private var emaSpeed = 0f
    private var currentMult = 1.05f
    private var lastTimeNs = 0L

    fun setProfile(next: VelocityProfile) {
        profile = next
        reset()
    }

    fun getProfile(): VelocityProfile = profile

    fun reset() {
        emaSpeed = 0f
        currentMult = profile.microBaseMult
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
        val isBraking = emaSpeed >= 280f && rawSpeed < emaSpeed * 0.78f
        emaSpeed = if (emaSpeed <= 1f || isBraking) rawSpeed else (emaSpeed * 0.70f + rawSpeed * 0.30f)
        val speed = rawSpeed * 0.70f + emaSpeed * 0.30f

        val target = when {
            isBraking -> p.gripBrakeMult
            speed <= p.microZonePxPerSec -> p.microBaseMult
            speed <= p.shortFlickPxPerSec -> {
                val u = ((speed - p.microZonePxPerSec) / max(1f, p.shortFlickPxPerSec - p.microZonePxPerSec)).coerceIn(0f, 1f)
                val s = u * u * (3f - 2f * u)
                p.microBaseMult + (p.shortFlickMult - p.microBaseMult) * s
            }
            else -> {
                val u = ((speed - p.shortFlickPxPerSec) / max(1f, p.longFlickPxPerSec - p.shortFlickPxPerSec)).coerceIn(0f, 1f)
                val s = u * u * (3f - 2f * u)
                p.shortFlickMult + (p.longFlickMult - p.shortFlickMult) * s
            }
        }

        currentMult = if (target <= currentMult) target else (currentMult + (target - currentMult) * 0.65f)
        return min(2.08f, max(0.88f, currentMult))
    }

    fun toRelayTuningKv(baseGain: Float = 1.20f): String {
        val p = profile
        val sharpGain = (((p.shortFlickMult - 1.32f) / 0.34f).coerceIn(0.35f, 1f) * 2.0f)
        return buildString {
            append("gain=").append(String.format(java.util.Locale.US, "%.2f", baseGain.coerceIn(1.00f, 1.95f))).append('\n')
            append("gain_x=1.00\n")
            append("gain_y=1.00\n")
            append("deadzone_px=0.00\n")
            append("axis_lock_factor=").append(String.format(java.util.Locale.US, "%.2f", p.headLevelLock.coerceIn(0.35f, 0.55f))).append('\n')
            append("snap_deg=8.5\n")
            append("phase_lead_jerk=1\n")
            append("phase_lead_gain=").append(String.format(java.util.Locale.US, "%.2f", sharpGain)).append('\n')
            append("kalman_strength=0.00\n")
            append("tap_lock_ms=0\n")
            append("anchor_lock=0\n")
            append("hard_brake=0\n")
            append("settle_ms=0\n")
            append("virtual_idle_lift_ms=0\n")
        }
    }
}
