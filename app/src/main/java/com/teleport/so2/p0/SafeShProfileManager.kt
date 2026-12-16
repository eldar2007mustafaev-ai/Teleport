package com.teleport.so2.p0

import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

object SafeShProfileManager {

    const val DNS_OFF = "stock"
    const val DNS_CLOUDFLARE = "cloudflare"
    const val DNS_GOOGLE = "google"

    private val allowedPrefixes = listOf(
        "settings put system ",
        "settings put secure ",
        "settings put global ",
        "settings delete system ",
        "settings delete secure ",
        "settings delete global ",
        "cmd device_config put connectivity ",
        "cmd device_config delete connectivity ",
        "setprop debug.inputconsumer.",
        "setprop debug.velocitytracker.",
        "setprop debug.input."
    )

    private val blockedTokens = listOf(
        "/sys/", "/proc/", "sysfs", "rm ", "dd ", "reboot", "mkfs", "format",
        "mount", "chmod", "chown", "pm uninstall", "pm disable",
        "wm size", "wm density", "su ", ";", "&&", "||", "|", "`", "$(", ">", "<",
        "animation_scale", "animator_duration", "accessibility_enabled",
        "back_gesture", "fast_dormancy", "no_power_collapse", "mobile_data_always_on",
        "haptic_feedback", "sound_effects", "dalvik.vm", "debug.sf.", "debug.hwui.", "debug.egl."
    )

    private val savedSettings = ConcurrentHashMap<String, String>()
    private val savedProps = ConcurrentHashMap<String, String>()
    @Volatile private var activeDnsMode: String = DNS_OFF
    @Volatile private var sensPackActive: Boolean = false

    @JvmStatic
    fun isCommandSafe(rawLine: String): Boolean {
        val line = rawLine.trim()
        if (line.isEmpty() || line.startsWith("#") || line.length > 220) return false
        val low = line.lowercase(Locale.US)
        if (blockedTokens.any { low.contains(it) }) return false
        if (!allowedPrefixes.any { low.startsWith(it) }) return false
        if (low.contains("pointer_speed")) {
            val v = line.substringAfterLast(' ').toIntOrNull() ?: return false
            if (v !in -7..7) return false
        }
        return true
    }

    private fun snapshotSetting(ns: String, key: String) {
        val mk = "$ns:$key"
        if (!savedSettings.containsKey(mk)) {
            val prev = ShizukuManager.execCommandOutput("settings get $ns $key").orEmpty().trim()
            savedSettings[mk] = prev
        }
    }

    private fun snapshotProp(prop: String) {
        if (!savedProps.containsKey(prop)) {
            val prev = ShizukuManager.execCommandOutput("getprop $prop").orEmpty().trim()
            savedProps[prop] = prev
        }
    }

    private fun runSafeBatch(cmds: List<String>): Boolean {
        if (!ShizukuManager.isPermissionGranted()) return false
        val safe = cmds.filter { isCommandSafe(it) }
        if (safe.isEmpty()) return false
        for (c in safe) {
            val parts = c.split(Regex("\\s+"))
            if (parts.size >= 4 && parts[0] == "settings" && (parts[1] == "put" || parts[1] == "delete")) {
                snapshotSetting(parts[2], parts[3])
            } else if (parts.size >= 3 && parts[0] == "setprop") {
                snapshotProp(parts[1])
            }
        }
        ShizukuManager.execCommand(safe.joinToString("\n"))
        return true
    }

    @JvmStatic
    fun applyCleanBigMatSens(pointerSpeed: Int = 5): Boolean {
        val spd = pointerSpeed.coerceIn(-7, 7)
        val cmds = listOf(
            "setprop debug.inputconsumer.resample 0",
            "setprop debug.input.no_resampling 1",
            "setprop debug.velocitytracker.strategy impulse",
            "setprop debug.input.enable_motion_prediction 0",
            "setprop debug.input.enable_stylus_prediction 0",
            "setprop debug.input.log_events 0",
            "setprop debug.input.trace 0",
            "settings put system pointer_speed $spd"
        )
        val ok = runSafeBatch(cmds)
        if (ok) sensPackActive = true
        return ok
    }

    @JvmStatic
    fun rollbackSens(): Boolean {
        if (!ShizukuManager.isPermissionGranted()) {
            sensPackActive = false
            return false
        }
        val cmds = ArrayList<String>()
        val props = listOf(
            "debug.inputconsumer.resample",
            "debug.input.no_resampling",
            "debug.velocitytracker.strategy",
            "debug.input.enable_motion_prediction",
            "debug.input.enable_stylus_prediction",
            "debug.input.log_events",
            "debug.input.trace"
        )
        for (prop in props) {
            val prev = savedProps.remove(prop) ?: continue
            cmds.add("setprop $prop \"$prev\"")
        }
        savedSettings.remove("system:pointer_speed")?.let { prev ->
            if (prev.isEmpty() || prev == "null") cmds.add("settings delete system pointer_speed")
            else cmds.add("settings put system pointer_speed $prev")
        }
        if (cmds.isNotEmpty()) ShizukuManager.execCommand(cmds.joinToString("\n"))
        sensPackActive = false
        return true
    }

    @JvmStatic
    fun applyGamingDns(mode: String): Boolean {
        if (!ShizukuManager.isPermissionGranted()) return false
        val m = mode.lowercase(Locale.US)
        if (m == DNS_OFF || m == "off") return rollbackDns()
        val host = if (m == DNS_GOOGLE) "dns.google" else "1dot1dot1dot1.cloudflare-dns.com"
        val cmds = listOf(
            "settings put global private_dns_mode hostname",
            "settings put global private_dns_specifier $host",
            "cmd device_config put connectivity parallel_lookup_enabled true",
            "cmd device_config put connectivity parallel_lookup_sleep_time_ms 0",
            "cmd device_config put connectivity tcp_keepalive_interval_sec 20",
            "cmd device_config put connectivity network_switch_notification_delay_ms 0",
            "cmd device_config put connectivity delay_destroy_linger_ms 0"
        )
        val ok = runSafeBatch(cmds)
        if (ok) activeDnsMode = if (m == DNS_GOOGLE) DNS_GOOGLE else DNS_CLOUDFLARE
        return ok
    }

    @JvmStatic
    fun rollbackDns(): Boolean {
        if (!ShizukuManager.isPermissionGranted()) {
            activeDnsMode = DNS_OFF
            return false
        }
        val cmds = ArrayList<String>()
        for (key in listOf("private_dns_mode", "private_dns_specifier")) {
            val prev = savedSettings.remove("global:$key")
            if (prev == null || prev.isEmpty() || prev == "null") {
                if (key == "private_dns_mode") cmds.add("settings put global private_dns_mode opportunistic")
                else cmds.add("settings delete global private_dns_specifier")
            } else {
                cmds.add("settings put global $key $prev")
            }
        }
        cmds.add("cmd device_config delete connectivity parallel_lookup_enabled")
        cmds.add("cmd device_config delete connectivity parallel_lookup_sleep_time_ms")
        cmds.add("cmd device_config delete connectivity tcp_keepalive_interval_sec")
        cmds.add("cmd device_config delete connectivity network_switch_notification_delay_ms")
        cmds.add("cmd device_config delete connectivity delay_destroy_linger_ms")
        ShizukuManager.execCommand(cmds.joinToString("\n"))
        activeDnsMode = DNS_OFF
        return true
    }

    @JvmStatic fun getActiveDnsMode(): String = activeDnsMode
    @JvmStatic fun isSensPackActive(): Boolean = sensPackActive
    @JvmStatic fun rollbackAll() { rollbackSens(); rollbackDns() }
}
