package com.teleport.so2.p0

import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

object SafeShProfileManager {

    data class SettingEntry(
        val namespace: String,
        val key: String,
        val value: String
    )

    private val allowedPrefixes = listOf(
        "settings put system ",
        "settings put secure ",
        "settings put global ",
        "device_config put "
    )

    private val blockedTokens = listOf(
        "/sys/", "/proc/", "sysfs", "rm ", "dd ", "reboot", "mkfs", "format",
        "mount", "chmod", "chown", "pm uninstall", "pm disable",
        "wm size", "wm density", "su ", ";", "&&", "||", "|", "`", "$(", ">", "<"
    )

    private val customScripts = ConcurrentHashMap<String, List<String>>()
    private val savedOriginals = ConcurrentHashMap<String, String>()

    val defaultStickySettings: List<SettingEntry> = listOf(
        SettingEntry("system", "pointer_speed", "3"),
        SettingEntry("secure", "long_press_timeout", "250"),
        SettingEntry("secure", "multi_press_timeout", "250"),
        SettingEntry("system", "haptic_feedback_enabled", "0"),
        SettingEntry("system", "vibrate_on_touch", "0")
    )

    fun isCommandSafe(rawLine: String): Boolean {
        val line = rawLine.trim()
        if (line.isEmpty() || line.startsWith("#")) return false
        if (line.length > 220) return false
        val low = line.lowercase(Locale.US)
        if (blockedTokens.any { low.contains(it) }) return false
        if (!allowedPrefixes.any { low.startsWith(it) }) return false
        if (low.contains("pointer_speed")) {
            val v = line.substringAfterLast(' ').toIntOrNull() ?: return false
            if (v !in -7..7) return false
        }
        if (low.contains("long_press_timeout")) {
            val v = line.substringAfterLast(' ').toIntOrNull() ?: return false
            if (v !in 200..600) return false
        }
        return true
    }

    fun registerWhitelistedSh(profileName: String, rawShContent: String): List<String> {
        val clean = rawShContent.lines()
            .map { it.trim() }
            .filter { isCommandSafe(it) }
            .take(25)
        customScripts[profileName] = clean
        return clean
    }

    fun getActiveCommands(profileName: String? = null): List<String> {
        val custom = profileName?.let { customScripts[it] }.orEmpty()
        if (custom.isNotEmpty()) return custom
        return defaultStickySettings.map { "settings put ${it.namespace} ${it.key} ${it.value}" }
    }

    fun snapshotOriginalSettings(commands: List<String>) {
        if (!ShizukuManager.isPermissionGranted()) return
        for (cmd in commands) {
            val parts = cmd.split(Regex("\\s+"))
            if (parts.size >= 5 && parts[0] == "settings" && parts[1] == "put") {
                val ns = parts[2]
                val key = parts[3]
                val mapKey = "$ns:$key"
                if (!savedOriginals.containsKey(mapKey)) {
                    val prev = ShizukuManager.execCommandOutput("settings get $ns $key").orEmpty().trim()
                    savedOriginals[mapKey] = prev
                }
            }
        }
    }

    fun applyCommands(commands: List<String>): Boolean {
        if (!ShizukuManager.isPermissionGranted()) return false
        val safe = commands.filter { isCommandSafe(it) }
        if (safe.isEmpty()) return false
        snapshotOriginalSettings(safe)
        ShizukuManager.execCommand(safe.joinToString("\n"))
        return true
    }

    fun findDriftedCommands(commands: List<String>): List<String> {
        if (!ShizukuManager.isPermissionGranted()) return emptyList()
        val drifted = ArrayList<String>()
        for (cmd in commands) {
            val parts = cmd.split(Regex("\\s+"))
            if (parts.size >= 5 && parts[0] == "settings" && parts[1] == "put") {
                val ns = parts[2]
                val key = parts[3]
                val expected = parts[4]
                val actual = ShizukuManager.execCommandOutput("settings get $ns $key").orEmpty().trim()
                if (actual != expected) {
                    drifted.add(cmd)
                }
            }
        }
        return drifted
    }

    fun rollbackAll() {
        if (!ShizukuManager.isPermissionGranted() || savedOriginals.isEmpty()) return
        val cmds = ArrayList<String>()
        for ((k, prevVal) in savedOriginals) {
            val idx = k.indexOf(':')
            if (idx <= 0) continue
            val ns = k.substring(0, idx)
            val key = k.substring(idx + 1)
            if (prevVal.isEmpty() || prevVal == "null") {
                cmds.add("settings delete $ns $key")
            } else {
                cmds.add("settings put $ns $key $prevVal")
            }
        }
        if (cmds.isNotEmpty()) {
            ShizukuManager.execCommand(cmds.joinToString("\n"))
        }
        savedOriginals.clear()
    }
}
