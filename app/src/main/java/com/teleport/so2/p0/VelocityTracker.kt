package com.teleport.so2.p0

import kotlin.math.hypot

data class VelocityProfile(
    val tag: String = "TELEPORT_1X_GAME_ONLY",
    val microPassThroughPxPerSec: Float = 220f,
    val minTeleportChunkPx: Float = 14f,
    val maxTeleportChunkPx: Float = 42f,
    val maxCoalesceHoldMs: Long = 14L,
    val headLevelLock: Float = 0.44f
)

class VelocityTracker(
    @Volatile private var profile: VelocityProfile = VelocityProfile()
) {
    private var emaSpeed = 0f
    private var lastTimeNs = 0L

    fun setProfile(next: VelocityProfile) {
        profile = next
        reset()
    }

    fun getProfile(): VelocityProfile = profile

    fun reset() {
        emaSpeed = 0f
        lastTimeNs = 0L
    }

    fun trackSpeedPxPerSec(dxPx: Float, dyPx: Float, nowNs: Long): Float {
        val dtSec = if (lastTimeNs > 0L && nowNs > lastTimeNs) {
            ((nowNs - lastTimeNs) / 1_000_000_000f).coerceIn(0.002f, 0.025f)
        } else {
            0.008f
        }
        lastTimeNs = nowNs
        val rawSpeed = hypot(dxPx.toDouble(), dyPx.toDouble()).toFloat() / dtSec
        emaSpeed = if (emaSpeed <= 1f) rawSpeed else (emaSpeed * 0.65f + rawSpeed * 0.35f)
        return rawSpeed * 0.65f + emaSpeed * 0.35f
    }

    fun toRelayTuningKv(sharpnessPercent: Float = 150f): String {
        val p = profile
        val sharpGain = ((sharpnessPercent.coerceIn(50f, 200f) / 100f)).coerceIn(0.5f, 2.0f)
        return buildString {
            append("strict_1x=1\n")
            append("game_aware=1\n")
            append("aim_zone_split=1\n")
            append("aim_zone_mode=1\n")
            append("gain=1.00\n")
            append("gain_x=1.00\n")
            append("gain_y=1.00\n")
            append("deadzone_px=0.00\n")
            append("axis_lock_factor=").append(String.format(java.util.Locale.US, "%.2f", p.headLevelLock.coerceIn(0.28f, 0.48f))).append('\n')
            append("snap_deg=7.5\n")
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
