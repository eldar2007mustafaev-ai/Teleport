package com.teleport.so2.p0

import android.content.Context
import com.teleport.so2.p4.SafeDiagLogger
import java.io.BufferedReader
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

object SafeShProfileManager {

    const val DNS_OFF = "stock"
    const val DNS_CLOUDFLARE = "cloudflare"
    const val DNS_GOOGLE = "google"

    private const val PROFILE_PROP = "debug.so2.sens_profile"

    private val allowedPrefixes = listOf(
        "settings put system ",
        "settings put secure ",
        "settings put global ",
        "settings delete system ",
        "settings delete secure ",
        "settings delete global ",
        "cmd device_config put connectivity ",
        "cmd device_config delete connectivity ",
        "cmd device_config put input_native_boot ",
        "cmd device_config delete input_native_boot ",
        "setprop debug.inputconsumer.",
        "setprop debug.velocitytracker.",
        "setprop debug.input.",
        "setprop debug.touch.",
        "setprop debug.pointer.",
        "setprop debug.motion_event.",
        "setprop debug.oplus.touch.",
        "setprop debug.vendor.touch.",
        "setprop debug.vendor.qti.inputopts.",
        "setprop debug.so2."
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
    @Volatile private var activeShProfile: String = "off"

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

    private fun snapshotMissingBatch(cmds: List<String>) {
        val missingProps = LinkedHashSet<String>()
        val missingSettings = LinkedHashSet<Pair<String, String>>()
        for (c in cmds) {
            val parts = c.split(Regex("\\s+"))
            if (parts.size >= 4 && parts[0] == "settings" && (parts[1] == "put" || parts[1] == "delete")) {
                val mk = "${parts[2]}:${parts[3]}"
                if (!savedSettings.containsKey(mk)) {
                    missingSettings.add(parts[2] to parts[3])
                }
            } else if (parts.size >= 3 && parts[0] == "setprop") {
                val prop = parts[1]
                if (prop != PROFILE_PROP && prop != "debug.touch.lock" && !savedProps.containsKey(prop)) {
                    missingProps.add(prop)
                }
            }
        }
        if (missingProps.isEmpty() && missingSettings.isEmpty()) return

        val sb = StringBuilder()
        for (prop in missingProps) {
            sb.append("echo \"P|").append(prop).append("=$(getprop ").append(prop).append(" 2>/dev/null)\"\n")
        }
        for ((ns, key) in missingSettings) {
            sb.append("echo \"S|").append(ns).append(":").append(key)
                .append("=$(settings get ").append(ns).append(" ").append(key).append(" 2>/dev/null)\"\n")
        }
        val out = ShizukuManager.execCommandOutput(sb.toString()).orEmpty()
        for (ln in out.lines()) {
            if (ln.startsWith("P|")) {
                val rest = ln.substring(2)
                val eq = rest.indexOf('=')
                if (eq > 0) savedProps.putIfAbsent(rest.substring(0, eq), rest.substring(eq + 1).trim())
            } else if (ln.startsWith("S|")) {
                val rest = ln.substring(2)
                val eq = rest.indexOf('=')
                if (eq > 0) savedSettings.putIfAbsent(rest.substring(0, eq), rest.substring(eq + 1).trim())
            }
        }
        for (prop in missingProps) savedProps.putIfAbsent(prop, "")
        for ((ns, key) in missingSettings) savedSettings.putIfAbsent("$ns:$key", "null")
    }

    private fun runSafeBatch(cmds: List<String>): Boolean {
        if (!ShizukuManager.isPermissionGranted()) return false
        val safe = cmds.filter { isCommandSafe(it) }
        if (safe.isEmpty()) return false
        snapshotMissingBatch(safe)
        ShizukuManager.execCommand(safe.joinToString("\n"))
        return true
    }

    private fun resolveAssetForPreset(presetId: String?): Pair<String, String> {
        val low = (presetId ?: "").trim().lowercase(Locale.US)
        return when {
            low == "adaptive_auto" -> "02_godmode_impulse.sh" to "godmode_impulse"
            low == "ios_smooth" -> "03_sticky_headshot.sh" to "sticky_headshot"
            low == "rog_phone" -> "05_esports_linear.sh" to "esports_linear"
            low == "custom_user" || low.startsWith("imp_") -> "04_chunks_max_int1.sh" to "chunks_max_int1"
            else -> "01_discrete_chunks.sh" to "discrete_chunks"
        }
    }

    private fun parseScriptLines(lines: List<String>): List<String> {
        val out = ArrayList<String>()
        for (raw in lines) {
            var line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            if (line.startsWith("sp()") || line.startsWith("[ ")) continue
            line = line.replace("2>/dev/null", "").trim()
            if (line.startsWith("sp ")) {
                line = "setprop " + line.removePrefix("sp ").trim()
            }
            if (isCommandSafe(line)) out.add(line)
        }
        return out
    }

    private fun loadAssetScriptCommands(ctx: Context?, assetFile: String): List<String> {
        val ramLines = RemotePayloadVault.getScriptLines(assetFile)
        if (ramLines.isNotEmpty()) return parseScriptLines(ramLines)
        if (ctx == null) return emptyList()
        return try {
            ctx.assets.open("sh_sens/$assetFile").use { stream ->
                BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).use { br ->
                    parseScriptLines(br.readLines())
                }
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    @JvmStatic
    @JvmOverloads
    fun applyShSensProfile(ctx: Context?, presetId: String?, forceReapply: Boolean = false): Boolean {
        if (!ShizukuManager.isPermissionGranted()) return false
        val (assetFile, tag) = resolveAssetForPreset(presetId)
        if (!forceReapply && sensPackActive && activeShProfile == tag) {
            return true
        }
        val cmds = loadAssetScriptCommands(ctx, assetFile)
        val ok = if (cmds.isNotEmpty()) {
            runSafeBatch(cmds)
        } else {
            applyCleanBigMatSens(0)
        }
        if (ok) {
            sensPackActive = true
            activeShProfile = tag
            SafeDiagLogger.logAction("SH_SENS", "Applied $assetFile ($tag), cmds=${cmds.size}")
        }
        return ok
    }

    @JvmStatic
    fun isShProfileLiveOnDevice(): Boolean {
        if (!ShizukuManager.isPermissionGranted()) return false
        val cur = ShizukuManager.execCommandOutput("getprop $PROFILE_PROP").orEmpty().trim()
        if (cur.isNotEmpty()) {
            activeShProfile = cur
            sensPackActive = true
            return true
        }
        return false
    }

    @JvmStatic
    fun getActiveShProfileName(): String = activeShProfile

    @JvmStatic
    fun buildStatusJson(engineEnabled: Boolean, hwHz: Int): String {
        val live = engineEnabled && sensPackActive
        val status = if (live) "LIVE" else "STOPPED"
        val mode = if (live) activeShProfile else "off"
        return "{\"ok\":$live,\"relay_live\":$live,\"status\":\"$status\",\"engine\":\"sh_bigmat\",\"mode\":\"$mode\",\"hw_hz\":$hwHz,\"strict_1x\":true,\"degraded\":false,\"error\":\"\"}"
    }

    @JvmStatic
    @JvmOverloads
    fun applyCleanAospInputPipeline(): Boolean {
        val cmds = listOf(
            "setprop debug.inputconsumer.resample 0",
            "setprop debug.input.no_resampling 1",
            "setprop debug.velocitytracker.strategy impulse",
            "setprop debug.input.enable_motion_prediction 0",
            "setprop debug.input.enable_stylus_prediction 0",
            "setprop debug.input.log_events 0",
            "setprop debug.input.trace 0",
            "cmd device_config put input_native_boot resampling_enabled false",
            "cmd device_config put input_native_boot deep_press_enabled false",
            "cmd device_config put input_native_boot velocitytracker_strategy impulse",
            "cmd device_config put input_native_boot motion_predictor_enabled false",
            "settings put secure tap_duration_threshold 0.0",
            "settings put secure touch_blocking_period 0.0",
            "settings put secure multi_press_timeout 60",
            "settings put global block_untrusted_touches 0"
        )
        val ok = runSafeBatch(cmds)
        if (ok) sensPackActive = true
        return ok
    }

    @JvmStatic
    @JvmOverloads
    fun applyCleanBigMatSens(pointerSpeed: Int = 5): Boolean {
        val spd = pointerSpeed.coerceIn(-7, 7)
        val cmds = listOf(
            "setprop $PROFILE_PROP godmode_impulse",
            "setprop debug.input.disable_smoothing 1",
            "setprop debug.input.smoothing 0",
            "setprop debug.input.kalman_filter 0",
            "setprop debug.input.kalman.enabled 0",
            "setprop debug.touch.smoothing 0",
            "setprop debug.touch.kalman_filter 0",
            "setprop debug.pointer.smoothing 0",
            "setprop debug.pointer.kalman_filter 0",
            "setprop debug.motion_event.smoothing 0",
            "setprop debug.oplus.touch.smooth_level 0",
            "setprop debug.oplus.touch.kalman_filter 0",
            "setprop debug.oplus.touch.edge_filter 0",
            "setprop debug.oplus.touch.anti_mistouch_filter 0",
            "setprop debug.vendor.touch.kalman_filter 0",
            "setprop debug.inputconsumer.resample 0",
            "setprop debug.input.resampling.enabled 0",
            "setprop debug.input.resampling.latency_ns 0",
            "setprop debug.input.resampling.min_delay_ns 0",
            "setprop debug.input.resampling.max_predict_ns 0",
            "setprop debug.input.coalesce_motion_events 0",
            "setprop debug.velocitytracker.strategy impulse",
            "setprop debug.velocitytracker.alt.strategy impulse",
            "setprop debug.input.log_resample_events 0",
            "setprop debug.input.unbuffered_dispatch 1",
            "setprop debug.input.weight 1",
            "setprop debug.touch.weight 1",
            "setprop debug.pointer.weight 1",
            "setprop debug.touch.size.calibration box",
            "setprop debug.touch.pressure.calibration amplitude",
            "setprop debug.touch.orientation.calibration vector",
            "setprop debug.touch.distance.calibration none",
            "setprop debug.oplus.touch.game_mode 1",
            "settings put secure tap_duration_threshold 0",
            "settings put secure touch_blocking_period 0",
            "settings put system pointer_speed $spd"
        )
        val ok = runSafeBatch(cmds)
        if (ok) {
            sensPackActive = true
            activeShProfile = "godmode_impulse"
        }
        return ok
    }

    @JvmStatic
    @JvmOverloads
    fun rollbackSens(ctx: Context? = null): Boolean {
        if (!ShizukuManager.isPermissionGranted()) {
            sensPackActive = false
            activeShProfile = "off"
            return false
        }
        val cmds = ArrayList<String>()
        val handledProps = HashSet<String>()
        for ((prop, prev) in savedProps.entries.toList()) {
            savedProps.remove(prop)
            if (prop == PROFILE_PROP || prop == "debug.touch.lock") continue
            val cleanPrev = prev.replace("\"", "").trim()
            cmds.add("setprop $prop \"$cleanPrev\"")
            handledProps.add(prop)
        }
        for (mk in listOf("system:pointer_speed", "secure:tap_duration_threshold", "secure:touch_blocking_period")) {
            val prev = savedSettings.remove(mk) ?: continue
            val parts = mk.split(':')
            if (parts.size == 2) {
                if (prev.isEmpty() || prev == "null") cmds.add("settings delete ${parts[0]} ${parts[1]}")
                else cmds.add("settings put ${parts[0]} ${parts[1]} $prev")
            }
        }
        val resetLines = loadAssetScriptCommands(ctx, "00_reset_stock.sh")
        for (line in resetLines) {
            val parts = line.split(Regex("\\s+"))
            if (parts.size >= 3 && parts[0] == "setprop" && handledProps.contains(parts[1])) continue
            cmds.add(line)
        }
        cmds.add("setprop $PROFILE_PROP \"\"")
        cmds.add("setprop debug.touch.lock \"\"")
        if (cmds.isNotEmpty()) {
            ShizukuManager.execCommand(cmds.joinToString("\n"))
        }
        sensPackActive = false
        activeShProfile = "off"
        SafeDiagLogger.logAction("SH_SENS", "Rolled back to stock")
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
    @JvmStatic fun rollbackAll() { rollbackSens(null); rollbackDns() }
}
