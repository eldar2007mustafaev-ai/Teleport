package com.teleport.so2.p0

import android.content.Context
import java.util.concurrent.atomic.AtomicBoolean

object AimService {

    private val active = AtomicBoolean(false)
    private val velocityTracker = VelocityTracker()
    @Volatile private var activeProfileName: String = "STICKY_026"

    fun isActive(): Boolean = active.get()

    fun getVelocityTracker(): VelocityTracker = velocityTracker

    fun loadCustomShProfile(profileName: String, rawShText: String): Int {
        return SafeShProfileManager.registerWhitelistedSh(profileName, rawShText).size
    }

    @JvmStatic
    @JvmOverloads
    fun startStickyProfile(
        ctx: Context,
        profile: VelocityProfile = VelocityProfile(),
        baseGain: Float = 1.0f,
        customShName: String? = null
    ): Boolean {
        if (!NativeGuard.isIntegrityOk() || !NativeGuard.isSessionActive()) return false
        if (!ShizukuManager.isPermissionGranted()) return false

        velocityTracker.setProfile(profile)
        activeProfileName = customShName ?: profile.tag

        val shCommands = SafeShProfileManager.getActiveCommands(customShName)
        SafeShProfileManager.applyCommands(shCommands)

        val kvConfig = velocityTracker.toRelayTuningKv(baseGain)
        TouchRelayController.pushLiveConfig(kvConfig)

        active.set(true)
        SensWatchdog.start(shCommands, 90L) {
            if (active.get() && !TouchRelayController.isExplicitStopRequested()) {
                TouchRelayController.startRelayWithConfig(ctx.applicationContext, "razor", kvConfig)
            }
        }
        return true
    }

    @JvmStatic
    fun stopAndRollback() {
        active.set(false)
        SensWatchdog.stop()
        SafeShProfileManager.rollbackAll()
        velocityTracker.reset()
    }
}
