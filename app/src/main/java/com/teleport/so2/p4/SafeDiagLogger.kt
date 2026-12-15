package com.teleport.so2.p4

import com.teleport.so2.*
import com.teleport.so2.p0.*

import android.Manifest
import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.content.ContentValues
import java.util.concurrent.Executors
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Safe Diagnostic Session Logger (Kotlin + Coroutines + core-ktx + java.time, v257):
 * Records structured, sanitized app actions & relay telemetry using an O(1) ring buffer.
 * Strictly strips tokens, keys, URLs, IPs, internal file paths, and security internals.
 * Exports to Download/Teleport/teleport_log_*.txt and clears exported entries automatically.
 */
object SafeDiagLogger {

    class ExportResult(
        @JvmField val ok: Boolean,
        @JvmField val displayPath: String,
        @JvmField val contentUri: Uri?,
        @JvmField val exportedText: String,
        @JvmField val error: String
    )

    private const val MAX_ENTRIES = 600
    private val CRASH_FILE_NAME: String = StrVault.d(17037, byteArrayOf(-51,54,-121,117,117,-85,-103,-67,119,28,93,-37,-115,8,-120,41,110,119,-8,76))
    private const val MAX_CRASH_FILE_BYTES = 14 * 1024
    private val PREF_LAST_EXIT_TS: String = StrVault.d(5918, byteArrayOf(-28,107,51,96,102,-78,21,48,-100,-104,88,75,-95,-47,-10,-76,-70,73,120,-15,-119,31))
    private val crashLock = ReentrantLock()
    private val lock = ReentrantLock()
    private val buffer = ArrayDeque<String>(128)
    private val ioExec = Executors.newSingleThreadExecutor()

    private val timeFmt: DateTimeFormatter = DateTimeFormatter.ofPattern(StrVault.d(5613, byteArrayOf(47,8,11,108,102,28,-26,121,61,89,26,0)), Locale.US)
    private val stampFmt: DateTimeFormatter = DateTimeFormatter.ofPattern(StrVault.d(18604, byteArrayOf(50,-98,-80,-113,-108,73,-35,-113,117,12,-16,53,43,-29,62)), Locale.US)
    private val humanFmt: DateTimeFormatter = DateTimeFormatter.ofPattern(StrVault.d(30811, byteArrayOf(-64,-64,13,55,81,36,113,-72,116,70,87,35,-103,-45,109,57,-104,-56,-126)), Locale.US)

    private val patIpv4 = Regex(StrVault.d(10761, byteArrayOf(18,40,101,-65,84,59,-57,39,111,90,106,-39,-87,-84,22,89,125,-26,123,42,-73,-41,-111,-69,-72,-51,-24,-43,-116,-100,45,-88,16,47,102,-72)))
    private val patUrl = Regex(StrVault.d(7996, byteArrayOf(-9,103,109,-60,77,63,-104,4,123,-109,-124,-70,14,10,3,99,79,22,-113,-48,-125,-114,104,-114,-90,-31,127,61,-30)))
    private val patSysPath = Regex(StrVault.d(48698, byteArrayOf(-90,58,-33,-91,-50,114,74,118,-31,-125,-91,-62,-126,-89,-117,-83,121,-33,124,-6,-18,-33,-73,111,74,76,-57,-97,-30,19,80,-17,-6,121,-22,35,-25,69,-48,-28,-118,-125,-28,82,43)))
    private val patSensitive = Regex(StrVault.d(59919, byteArrayOf(16,15,64,-19,-62,-127,-5,127,-72,-81,-78,-79,13,30,-56,-101,-28,-57,-84,106,123,80,28,113,-109,-65,-126,-93,-16,98,-112,-27,8,-45,103,39,-12,50,-123,-99,2,-103,-91,34,-8,-47,-18,-45,59,81,-29,125,6,61,59,-68,80,87,-94,87,79,-97,76,31,-75,-45,-36,-36,104,1,-11,-17,-11,17,53,-3,121,-105,-15,-25,38,92,103,-92,126,-56,-74,44,-80,-118,-64,124,-74,-90,-90,46,106,100,114,82,-126,60,68,15,-85,85,10,-75,-7,-109,123,98,47,-26,83,-108,-114,-44,61,93,-61,64,-51,-89,-48,-33,-56,-3,-117,-16,-40,66,109,-70,-104,9,-32,9,120,44,95,-96,109,23,50,81,-91,12,17,33,-87,-104,-56,69,97,81,-111)))
    private val patLicenseKey = Regex(StrVault.d(36688, byteArrayOf(66,75,117,-23,100,50,57,18,80,-117,38,63,91,112,-13,-50,-28,-67,43,50,21,-103,-124,19,-31,-76,-85,66,85,-105,-1,28,-7,118,76,104,-77,115,39,-63,-51,40,-37,-76,-39,48,-82,-123,-10,-60,108,38,36,-86,71,-94,-36,88,-108,12,116,-40,-76,-33,-14,-64,-28,-46,-109,47,-93,9,99,78,-37,-3,123,-64,-25,-122,34)))

    @Volatile
    private var detailedEnabled: Boolean = false

    @Volatile
    private var appCtx: Context? = null
    private val initialized = java.util.concurrent.atomic.AtomicBoolean(false)

    @JvmStatic
    fun init(ctx: Context?) {
        val app = ctx?.applicationContext ?: return
        appCtx = app
        if (!initialized.compareAndSet(false, true)) return
        runCatching {
            detailedEnabled = app.getSharedPreferences(StrVault.k(1019896014, 148160139, byteArrayOf(-76,-25,-102,-52,75,81,-92,-91,123,0,118,51,76,-100)), Context.MODE_PRIVATE)
                .getBoolean(StrVault.k(1953132356, 1705465418, byteArrayOf(-54,-47,-114,66,-69,79,106,54,-56,37,-81,-53,121,-29,101,-52)), false)
        }
        importHistoricalExitCrashIfNeeded(app)
        seedBufferWithRecentCrashSummary(app)
    }

    @JvmStatic
    fun isDetailedEnabled(): Boolean = detailedEnabled

    @JvmStatic
    fun setDetailedEnabled(ctx: Context?, enabled: Boolean) {
        if (ctx != null) appCtx = ctx.applicationContext
        val prev = detailedEnabled
        detailedEnabled = enabled
        runCatching {
            appCtx?.getSharedPreferences(StrVault.k(1019896014, 148160139, byteArrayOf(-76,-25,-102,-52,75,81,-92,-91,123,0,118,51,76,-100)), Context.MODE_PRIVATE)
                ?.edit()?.putBoolean(StrVault.k(1953132356, 1705465418, byteArrayOf(-54,-47,-114,66,-69,79,106,54,-56,37,-81,-53,121,-29,101,-52)), enabled)?.apply()
        }
        if (enabled && !prev) {
            recordForced(StrVault.d(13132, byteArrayOf(12,76,27)), (StrVault.d(24941, byteArrayOf(-82,94,62,-117,-57,-63,87,-9,57,-35,105,35,123,122,92,57,76,126,5,-85,-76,-118,-4,-78,-61,5)) + ((buildDeviceTag()).toString()) + ")"))
        } else if (!enabled && prev) {
            recordForced(StrVault.d(33640, byteArrayOf(34,78,29)), StrVault.d(5088, byteArrayOf(-76,-50,-64,-108,-49,94,25,103,-103,116,-25,-73,77,-120,-44,73,122,39,-17,-100,44,86,-90)))
        }
    }

    @JvmStatic
    fun sanitize(raw: String?): String {
        if (raw.isNullOrEmpty()) return ""
        var s = raw.replace('\r', ' ').replace('\n', ' ').trim()
        s = patUrl.replace(s, StrVault.d(6714, byteArrayOf(65,31,-68,26,-61,64,14,86,-83,-47)))
        s = patIpv4.replace(s, StrVault.d(48910, byteArrayOf(-6,-23,58,-6,-32,15,83,-28,59,-108)))
        s = patSysPath.replace(s, StrVault.d(25820, byteArrayOf(-119,-47,-14,-39,-110,-26)))
        s = patLicenseKey.replace(s, StrVault.d(24064, byteArrayOf(-75,52,108,107,-71,126,66,-19,94,119,-55,-31,-106,-19)))
        s = patSensitive.replace(s, StrVault.d(33947, byteArrayOf(-45,-98,6,-38,-104,30,-57,60)))
        return if (s.length > 420) s.substring(0, 420) + StrVault.d(27063, byteArrayOf(-2,-92,8)) else s
    }

    private fun nowTime(): String = runCatching { LocalTime.now().format(timeFmt) }.getOrDefault(StrVault.d(53617, byteArrayOf(-85,94,-15,-87,13,69,39,120,-20,123,7,-108)))

    private fun buildDeviceTag(): String {
        val model = Build.MODEL?.trim().orEmpty().ifEmpty { StrVault.d(37784, byteArrayOf(28,-47,4,17,92,64,12)) }
        val hz = runCatching { TeleportEngine.getMaxSupportedFpsTier() }.getOrDefault(60)
        val ver = runCatching {
            val ctx = appCtx
            val vn = if (ctx != null) {
                @Suppress("DEPRECATION")
                ctx.packageManager.getPackageInfo(ctx.packageName, 0)?.versionName
            } else null
            vn?.substringBefore('-')?.trim().orEmpty()
        }.getOrDefault("").ifEmpty { StrVault.d(30661, byteArrayOf(-65,31,-18,-46,99)) }
        return ("v" + ((ver).toString()) + StrVault.d(44591, byteArrayOf(83,24,-128,123,-47,-127,-48,-116,-78,1,122)) + ((Build.VERSION.RELEASE).toString()) + StrVault.d(5990, byteArrayOf(2,50,33,-55,67,-85)) + ((Build.VERSION.SDK_INT).toString()) + StrVault.d(11580, byteArrayOf(40,-14,-22,71)) + ((sanitize(model)).toString()) + StrVault.d(13389, byteArrayOf(-44,89,-101)) + ((hz).toString()) + StrVault.d(27460, byteArrayOf(126,35)))
    }

    @JvmStatic
    fun log(tag: String?, message: String?) {
        if (!detailedEnabled) return
        recordForced(tag, message)
    }

    @JvmStatic
    fun logAction(tag: String?, message: String?) {
        recordForced(tag, message)
    }

    private fun recordForced(tag: String?, message: String?) {
        val cleanTag = if (tag.isNullOrEmpty()) StrVault.d(25586, byteArrayOf(-120,96,123)) else tag.uppercase(Locale.US)
        val cleanMsg = sanitize(message)
        if (cleanMsg.isEmpty()) return
        val line = ("[" + ((nowTime()).toString()) + StrVault.d(38313, byteArrayOf(-58,-70,66)) + ((cleanTag).toString()) + StrVault.d(40764, byteArrayOf(46,-16)) + ((cleanMsg).toString()))
        lock.withLock {
            if (buffer.size >= MAX_ENTRIES) {
                buffer.removeFirst()
            }
            buffer.addLast(line)
        }
    }

    private fun crashHistoryFile(ctx: Context?): File? {
        val app = ctx?.applicationContext ?: appCtx ?: return null
        return File(app.filesDir, CRASH_FILE_NAME)
    }

    private fun appendCrashBlockToDisk(ctx: Context?, block: String) {
        val f = crashHistoryFile(ctx) ?: return
        crashLock.withLock {
            runCatching {
                val existing = if (f.exists() && f.length() > 0L) {
                    f.readText(StandardCharsets.UTF_8)
                } else {
                    ""
                }
                var combined = if (existing.isBlank()) block else (((existing).toString()) + "\n" + ((block).toString()))
                if (combined.length > MAX_CRASH_FILE_BYTES) {
                    combined = combined.substring(combined.length - MAX_CRASH_FILE_BYTES)
                    val firstHeader = combined.indexOf(StrVault.d(6771, byteArrayOf(62,-117,-6,88,-113,-121,-8,35,-2,13)))
                    if (firstHeader > 0) {
                        combined = combined.substring(firstHeader)
                    }
                }
                FileOutputStream(f, false).use { fos ->
                    fos.write(combined.toByteArray(StandardCharsets.UTF_8))
                    fos.flush()
                }
            }
        }
    }

    private fun formatSanitizedStack(t: Throwable?, maxFrames: Int): String {
        if (t == null) return ""
        return buildString {
            var cur: Throwable? = t
            var depth = 0
            while (cur != null && depth < 3) {
                if (depth > 0) {
                    val cType = cur.javaClass.simpleName.ifEmpty { StrVault.d(32291, byteArrayOf(-1,63,85,-114,-10,39,106,87,-115)) }
                    val cMsg = sanitize(cur.message)
                    append(StrVault.d(27952, byteArrayOf(94,2,98,-24,-23,9,121,-88,77,68,-99))).append(cType)
                    if (cMsg.isNotEmpty()) append(StrVault.d(14005, byteArrayOf(4,113))).append(cMsg)
                    append('\n')
                }
                val frames = cur.stackTrace
                val limit = frames.size.coerceAtMost(maxFrames)
                for (i in 0 until limit) {
                    append(StrVault.d(13325, byteArrayOf(-99,43,53,81,-41))).append(sanitize(frames[i].toString())).append('\n')
                }
                if (frames.size > limit) {
                    append(StrVault.d(50281, byteArrayOf(-107,71,-37,-2,-90,-42,-74))).append(frames.size - limit).append(StrVault.d(40650, byteArrayOf(-71,30,41,-51,110,-83,117,-124)))
                }
                cur = if (cur.cause === cur) null else cur.cause
                depth++
            }
        }
    }

    /**
     * Records a fatal uncaught crash synchronously to persistent storage (`tp_crash_history.log`)
     * BEFORE the process terminates, so it stays visible in Profile -> Diagnostic Log after restart.
     */
    @JvmStatic
    fun recordCrash(ctx: Context?, threadName: String?, throwable: Throwable?): String {
        if (ctx != null) appCtx = ctx.applicationContext
        val nowStr = runCatching { LocalDateTime.now().format(humanFmt) }.getOrDefault(StrVault.d(1703, byteArrayOf(-93,5,61,78,-55,95,53)))
        val excType = throwable?.javaClass?.simpleName?.ifEmpty { StrVault.d(7573, byteArrayOf(-99,25,-70,94,36)) } ?: StrVault.d(6054, byteArrayOf(25,22,-24,100,42,90,-65,-63,-13,113,30,13))
        val excMsg = sanitize(throwable?.message)
        val cleanThread = sanitize(threadName ?: StrVault.d(8779, byteArrayOf(95,18,81,3))).ifEmpty { StrVault.d(43480, byteArrayOf(-43,94,34,11)) }
        val stack = formatSanitizedStack(throwable, 14)
        val recent = lock.withLock {
            if (buffer.isEmpty()) "" else {
                val start = (buffer.size - 10).coerceAtLeast(0)
                buildString {
                    for (i in start until buffer.size) {
                        append(StrVault.d(4465, byteArrayOf(-101,78))).append(buffer[i]).append('\n')
                    }
                }
            }
        }

        recordForced(StrVault.d(36106, byteArrayOf(-126,-118,-85,-8,94)), (((excType).toString()) + ((if (excMsg.isNotEmpty()) (StrVault.d(45616, byteArrayOf(-12,-54)) + ((excMsg).toString())) else "").toString()) + StrVault.d(42078, byteArrayOf(18,-96,74,-40,-51,86,97,-8,91)) + ((cleanThread).toString()) + "]"))

        val block = buildString(1024) {
            append(StrVault.d(29759, byteArrayOf(123,6,62,-69,-38,-6,31,-52,84,2,-8))).append(nowStr).append(StrVault.d(21749, byteArrayOf(-26,81,-91,57,7,-81)))
            append(StrVault.d(37944, byteArrayOf(-119,-41,85,-124,18,48,3,-110))).append(buildDeviceTag()).append('\n')
            append(StrVault.d(16034, byteArrayOf(44,-16,-114,22,110,20,68,-95))).append(cleanThread).append('\n')
            append(StrVault.d(39744, byteArrayOf(9,-124,42,-78,40,113,-90,96,31,27,-119))).append(excType)
            if (excMsg.isNotEmpty()) append(StrVault.d(28722, byteArrayOf(56,-14))).append(excMsg)
            append('\n')
            if (stack.isNotEmpty()) {
                append(stack)
            }
            if (recent.isNotEmpty()) {
                append(StrVault.d(61603, byteArrayOf(109,103,52,38,83,-20,-48,-39,62,-18,42,75,118,55,63)))
                append(recent)
            }
        }
        appendCrashBlockToDisk(ctx, block)
        return block
    }

    /**
     * Records a caught non-fatal exception into both the live buffer and persistent crash log.
     */
    @JvmStatic
    fun recordError(tag: String?, message: String?, throwable: Throwable?) {
        val cleanTag = if (tag.isNullOrEmpty()) StrVault.d(16721, byteArrayOf(-23,75,10)) else tag.uppercase(Locale.US)
        val excType = throwable?.javaClass?.simpleName?.ifEmpty { StrVault.d(63370, byteArrayOf(-123,-67,-33,14,20,52,107,11,-82)) } ?: ""
        val excMsg = sanitize(throwable?.message)
        val topFrame = throwable?.stackTrace?.firstOrNull()?.toString()?.let { sanitize(it) }.orEmpty()
        val summary = buildString {
            val m = sanitize(message)
            if (m.isNotEmpty()) append(m)
            if (excType.isNotEmpty()) {
                if (isNotEmpty()) append(StrVault.d(44370, byteArrayOf(3,-49,58)))
                append(excType)
                if (excMsg.isNotEmpty()) append(StrVault.d(28776, byteArrayOf(9,76))).append(excMsg)
            }
            if (topFrame.isNotEmpty()) append(StrVault.d(25938, byteArrayOf(-101,99,114))).append(topFrame)
        }
        recordForced((StrVault.d(22402, byteArrayOf(-85,54,63,-76,-51,-47)) + ((cleanTag).toString())), summary)
        if (throwable != null) {
            val nowStr = runCatching { LocalDateTime.now().format(humanFmt) }.getOrDefault(StrVault.d(34954, byteArrayOf(-41,-10,-89,120,107,-57,-110)))
            val block = buildString(512) {
                append(StrVault.d(57498, byteArrayOf(60,89,106,-117,-93,-39,-125,-127,117,3,61))).append(nowStr).append(StrVault.d(46812, byteArrayOf(-3,-97,-119,28,37,40,-74,80,17,78))).append(cleanTag).append(StrVault.d(2039, byteArrayOf(60,-82,-6,-84,49,-41)))
                append(StrVault.d(47280, byteArrayOf(-97,-88,-50,62,-54,86,125,-123,7,-60,119))).append(excType)
                if (excMsg.isNotEmpty()) append(StrVault.d(49938, byteArrayOf(90,12))).append(excMsg)
                append('\n')
                append(formatSanitizedStack(throwable, 8))
            }
            appendCrashBlockToDisk(appCtx, block)
        }
    }

    private fun importHistoricalExitCrashIfNeeded(app: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        runCatching {
            val am = app.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return
            val reasons = am.getHistoricalProcessExitReasons(app.packageName, 0, 5)
            if (reasons.isNullOrEmpty()) return
            val prefs = app.getSharedPreferences(StrVault.k(1019896014, 148160139, byteArrayOf(-76,-25,-102,-52,75,81,-92,-91,123,0,118,51,76,-100)), Context.MODE_PRIVATE)
            val lastRecordedTs = prefs.getLong(PREF_LAST_EXIT_TS, 0L)
            var newestTs = lastRecordedTs
            for (info in reasons.reversed()) {
                val ts = info.timestamp
                if (ts <= lastRecordedTs) continue
                val reason = info.reason
                val isFatal = reason == ApplicationExitInfo.REASON_CRASH ||
                    reason == ApplicationExitInfo.REASON_CRASH_NATIVE ||
                    reason == ApplicationExitInfo.REASON_ANR ||
                    reason == ApplicationExitInfo.REASON_LOW_MEMORY ||
                    (reason == ApplicationExitInfo.REASON_SIGNALED && info.status != 9)
                if (ts > newestTs) newestTs = ts
                if (!isFatal) continue
                val rName = when (reason) {
                    ApplicationExitInfo.REASON_CRASH -> StrVault.d(47675, byteArrayOf(-111,87,115,-101,19,75,-91,121,50,86))
                    ApplicationExitInfo.REASON_CRASH_NATIVE -> StrVault.d(11397, byteArrayOf(6,-80,-10,66,13,-30,-60,-101,-5,26,34,82))
                    ApplicationExitInfo.REASON_ANR -> StrVault.d(19674, byteArrayOf(-41,-92,-94))
                    ApplicationExitInfo.REASON_LOW_MEMORY -> StrVault.d(61313, byteArrayOf(-88,6,63,-10,100,-102,-48,99,99,117,60,77,26,-113))
                    ApplicationExitInfo.REASON_SIGNALED -> (StrVault.d(45771, byteArrayOf(44,-26,72,-50,-42,-102,-81,-111,12)) + ((info.status).toString()) + ")")
                    else -> (StrVault.d(54507, byteArrayOf(-103,-90,-46,-40,-102)) + ((reason).toString()) + ")")
                }
                val desc = sanitize(info.description)
                val procName = sanitize(info.processName)
                val tsHuman = runCatching {
                    java.time.Instant.ofEpochMilli(ts)
                        .atZone(java.time.ZoneId.systemDefault())
                        .toLocalDateTime()
                        .format(humanFmt)
                }.getOrDefault(ts.toString())
                val block = buildString {
                    append(StrVault.d(59802, byteArrayOf(95,2,67,-48,58,-76,24,-4,46,126,-70))).append(tsHuman).append(StrVault.d(50348, byteArrayOf(-46,-97,-7,57,90,-12))).append(rName).append(StrVault.d(36170, byteArrayOf(-81,-90,-117,110,93,108)))
                    append(StrVault.d(63138, byteArrayOf(-24,-106,-49,-100,-38,-13,-47,-33,-51))).append(procName).append(StrVault.d(41950, byteArrayOf(4,-49,124,12,125,-126,-33,-42,-17,26,127))).append(info.status)
                        .append(StrVault.d(38893, byteArrayOf(-67,-10,95,-121,18,-45,109,88))).append(info.pss / 1024L).append(StrVault.d(31543, byteArrayOf(12,86,35)))
                    if (desc.isNotEmpty()) append(StrVault.d(32385, byteArrayOf(-127,5,-97,-45,99,-22,-34,-71))).append(desc).append('\n')
                }
                appendCrashBlockToDisk(app, block)
            }
            if (newestTs > lastRecordedTs) {
                prefs.edit().putLong(PREF_LAST_EXIT_TS, newestTs).apply()
            }
        }
    }

    private fun seedBufferWithRecentCrashSummary(app: Context) {
        val txt = getCrashLogText()
        if (txt.isBlank()) return
        val lastHeader = txt.lines().lastOrNull { it.startsWith(StrVault.d(13811, byteArrayOf(103,-88,44,-99,20,19,-10,46,-35,57))) } ?: return
        val lastExc = txt.lines().lastOrNull { it.startsWith(StrVault.d(59403, byteArrayOf(-92,-122,-28,94,105,37,-38,-44,119,87,33))) || it.startsWith(StrVault.d(39849, byteArrayOf(-91,-15,83,100,50,11,-83,-41))) }
        recordForced(StrVault.d(37006, byteArrayOf(-58,-117,33,-100,121,-111,63,100,50,-86)), (((lastHeader).toString()) + " " + ((lastExc ?: "").toString())).trim())
    }

    @JvmStatic
    fun getCrashCount(): Int {
        val txt = getCrashLogText()
        if (txt.isBlank()) return 0
        return txt.lines().count { it.startsWith(StrVault.d(33890, byteArrayOf(48,-35,31,-91,103,11,37,81,30,-90))) }
    }

    @JvmStatic
    fun getCrashLogText(): String {
        val f = crashHistoryFile(appCtx) ?: return ""
        return crashLock.withLock {
            runCatching {
                if (f.exists() && f.length() > 0L) f.readText(StandardCharsets.UTF_8).trim() else ""
            }.getOrDefault("")
        }
    }

    @JvmStatic
    fun clearCrashHistory() {
        val f = crashHistoryFile(appCtx) ?: return
        crashLock.withLock {
            runCatching { if (f.exists()) f.delete() }
        }
    }

    @JvmStatic
    fun getEntryCount(): Int = lock.withLock { buffer.size }

    @JvmStatic
    fun getPreviewText(maxLines: Int): String {
        val crashTxt = getCrashLogText()
        val live = lock.withLock {
            if (buffer.isEmpty()) "" else {
                val take = maxLines.coerceAtLeast(10)
                val start = (buffer.size - take).coerceAtLeast(0)
                buildString {
                    for (i in start until buffer.size) {
                        append(buffer[i])
                        if (i + 1 < buffer.size) append('\n')
                    }
                }
            }
        }
        if (live.isEmpty() && crashTxt.isEmpty()) {
            return StrVault.d(39951, byteArrayOf(-118,69,-69,-76,56,11,-65,101,29,27,90,14,82,69,87,121,18,49,-52,29,-106,-58,-35,-37,-81,40,7,-5,-2,-55,120,91,-98,-83,-120,-50,-43,41,65,42,27,123,121,-73,34,-127,-68,19,38,-110,24,96,32,-62,-20,-121,-60,-83,-108,-79,42,74,77,-3,98,50,22,85,87,-58,95,-108,-128,-73,86,-126,67,27,55,-22,-7,106,-36,102,70,-87,-13,58,-124,69,91,62,-24,-13,125,-123,-24,87,28,0,-106,-56,73,-120,-23,26,25,-82,-52,-24,-14,-28,-107,96,-124,23,59,101,-40,-125,-29,17,-121,-6,-33,46,114,-9,90,63,-76,-87,-53,18,11,10,-90,41))
        }
        return buildString {
            if (crashTxt.isNotEmpty()) {
                append(StrVault.d(6557, byteArrayOf(-38,-12,-87,-2,100,60,-105,-36,-47,65,-117,-26,-83,-78,122,-119))).append(getCrashCount()).append(StrVault.d(24339, byteArrayOf(92,80,-34,-124,-99,79)))
                append(crashTxt).append(StrVault.d(50821, byteArrayOf(68,1)))
            }
            if (live.isNotEmpty()) {
                if (crashTxt.isNotEmpty()) append(StrVault.d(40670, byteArrayOf(-106,85,-16,-26,12,-111,-32,108,23,48,112,108,27,53,92,48,-125,-125,-123,-85,-2,-55,-98,120,125,-18,106,82,75,-51,-113,20,-64,34,53,-110)))
                append(live)
            }
        }
    }

    @JvmStatic
    fun captureSafeRelaySnapshotAsync(onDone: (() -> Unit)? = null) {
        ioExec.execute {
            runCatching { captureSafeRelaySnapshot() }
            runCatching { onDone?.invoke() }
        }
    }

    @JvmStatic
    fun captureSafeRelaySnapshot() {
        runCatching {
            val shReady = ShizukuManager.isPermissionGranted()
            val engOn = TeleportEngine.isEngineRunning()
            if (!shReady) {
                recordForced(StrVault.d(45429, byteArrayOf(78,-120,-45,-46,101)), (StrVault.d(17710, byteArrayOf(-16,50,-24,-49,97,62,85)) + ((if (engOn) StrVault.d(33190, byteArrayOf(-71,52)) else StrVault.d(61485, byteArrayOf(-33,26,104))).toString()) + StrVault.d(61834, byteArrayOf(111,-60,127,90,59,54,20,-72,-92,91,-25,-31))))
                return
            }
            val raw = ShizukuManager.execCommandOutput(StrVault.k(589844050, 1479678032, byteArrayOf(84,55,-104,-38,-68,91,78,-116,-117,95,14,38,41,-99,-6,11,13,-127,-82,-84,-85,-127,-90,120,-105,45,-116,-24,-90,-108,-22,-24,-104,-101,95,-126,5,-65,-90,96,121,-47,-127,-21,-67,116)))?.trim().orEmpty()
            if (raw.startsWith("{")) {
                val o = JSONObject(raw)
                val st = sanitize(o.optString(StrVault.d(40952, byteArrayOf(111,-12,115,97,101,-45)), StrVault.d(3150, byteArrayOf(106,-35,48,37,-1,-41,-68))))
                val live = o.optBoolean(StrVault.d(3875, byteArrayOf(108,-107,8,-39,109,88,-71,-85,-119,-20)), false)
                val rot = o.optInt(StrVault.d(5723, byteArrayOf(-99,16,14)), -1)
                val hz = o.optInt(StrVault.d(47214, byteArrayOf(29,-76,-74,-19,45)), 0)
                val ev = o.optLong(StrVault.d(47971, byteArrayOf(-44,116,126,86,-1,18)), 0L)
                val ch = o.optLong(StrVault.d(58838, byteArrayOf(-81,32,-50,-7,-114,41,-51,51,-91,15,103)), 0L)
                val spk = o.optLong(StrVault.d(15863, byteArrayOf(-76,80,112,-68,-125,76,-56,8,114,109,47,20,89,-63)), 0L)
                val rel = o.optLong(StrVault.d(22051, byteArrayOf(24,-43,-52,-42,55,11,-56,12,113,-116,44)), 0L)
                val pidNum = o.optInt(StrVault.d(10112, byteArrayOf(37,16,-9,-104,103,67,39,-114,-118)), 0)
                val orient = if (rot == 1 || rot == 3) (StrVault.d(55768, byteArrayOf(24,-82,45,85,-127,-30,-62,-76,-103,29)) + ((rot).toString()) + ")") else (StrVault.d(41196, byteArrayOf(25,-98,-120,-118,44,-37,-108,-84,3)) + ((rot).toString()) + ")")
                recordForced(
                    StrVault.d(59924, byteArrayOf(-107,-19,-96,-15,-74)),
                    (StrVault.d(7268, byteArrayOf(86,23,32,79,-37,-76,-76)) + ((st).toString()) + StrVault.d(48072, byteArrayOf(72,-87,3,-128,-104,-55)) + ((live).toString()) + StrVault.d(22842, byteArrayOf(-67,-115,-96,-56,12,74,51,-17)) + ((orient).toString()) + StrVault.d(22803, byteArrayOf(-93,62,43,-38,-15,34,-11,-84)) + ((pidNum).toString()) + StrVault.d(50405, byteArrayOf(-99,-11,-20,41,-12,61)) + ((hz).toString()) + StrVault.d(27335, byteArrayOf(54,-107,-43,-64)) + ((ev).toString()) + StrVault.d(26479, byteArrayOf(81,11,-111,-72,-91)) + ((ch).toString()) + StrVault.d(38914, byteArrayOf(-34,16,123,-24,57)) + ((spk).toString()) + StrVault.d(38503, byteArrayOf(75,95,-3,63,42)) + ((rel).toString()))
                )
            } else {
                recordForced(StrVault.d(29521, byteArrayOf(32,-34,-6,-11,-9)), (StrVault.d(1374, byteArrayOf(98,4,118,104,-30,123,66)) + ((if (engOn) StrVault.d(2762, byteArrayOf(58,122)) else StrVault.d(56989, byteArrayOf(77,-28,-5))).toString()) + StrVault.d(5513, byteArrayOf(124,-46,-125,-88,-89,-1,-45,80,-47,-18,21,109,-89,33,37,62,125,7,32,-126,71,119))))
            }
            val ctx = appCtx
            if (ctx != null && OemBlurryGraphicsLib.isAnyVulkanGfxModActive(ctx)) {
                OemGraphicsDriverLib.diagnosePotatoStatus(ctx, StrVault.d(54559, byteArrayOf(-69,114,28,109,80,53,-16,-5,37,-107,-74,-108,72)))
            }
        }.onFailure {
            recordForced(StrVault.d(47936, byteArrayOf(-42,29,125,14,13)), StrVault.d(16898, byteArrayOf(95,-1,-68,73,-55,-4,-54,-112,-108,26,-94,-95,-89,-15,19,0,95,-102,4,11)))
        }
    }

    @JvmStatic
    fun clearBuffer() {
        lock.withLock { buffer.clear() }
        clearCrashHistory()
    }

    @JvmStatic
    fun needsLegacyStoragePermission(ctx: Context?): Boolean {
        if (ctx == null || Build.VERSION.SDK_INT >= 29 || Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            return false
        }
        return ctx.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
    }

    @JvmStatic
    fun exportToDownloadsAndClear(ctx: Context?): ExportResult {
        val targetCtx = ctx ?: appCtx ?: return ExportResult(false, "", null, "", StrVault.d(5974, byteArrayOf(-53,-47,-30,40,45,-71,-106,-54,122,66,22,54,62,69,100,-1,-111,68,-80)))
        captureSafeRelaySnapshot()

        val snapshot = lock.withLock { buffer.toList() }
        val now = LocalDateTime.now()
        val fileName = (StrVault.d(63686, byteArrayOf(65,-44,-103,0,-100,-2,-89,73,81,5,48,8,-78)) + ((now.format(stampFmt)).toString()) + StrVault.d(63603, byteArrayOf(127,32,109,-90)))
        var relDisplayPath = (StrVault.d(27186, byteArrayOf(-120,67,105,-90,25,-48,66,50,68,120,51,-47,-30,86,50,118,26,-75)) + ((fileName).toString()))

        val finalText = buildString(2048) {
            append(StrVault.d(51396, byteArrayOf(-41,69,-92,-126,-55,-88,-73,-70,-29,13,7,98,81,98,-87,109,42,-123,97,76,-50,-40,-85,105,95,-96,102,-10,-14,122,64,-121)))
            append(StrVault.d(5254, byteArrayOf(-57,66,-28,0,73,59))).append(now.format(humanFmt)).append("\n")
            append(StrVault.d(40845, byteArrayOf(-56,110,71,-80,5,78,121,36))).append(buildDeviceTag()).append("\n")
            append(StrVault.d(43995, byteArrayOf(93,75,-103,-36,67,16,21,-24,18))).append(snapshot.size).append("\n")
            append(StrVault.d(7133, byteArrayOf(81,-128,119,29,-120,-117,-87,-125,-124,-116,85,-3,92,35,26,-10,-94,90,29,-92,123,54,42,-12,109,12,-126,-77,-113,-56,-101,98)))
            val crashTxt = getCrashLogText()
            if (crashTxt.isNotEmpty()) {
                append(StrVault.d(24547, byteArrayOf(-44,-54,-49,-71,65,-118,105,-44,-101,-108,-118,112,-16,-115,119,-40,-33,-42,41,-55))).append(getCrashCount()).append(StrVault.d(63304, byteArrayOf(48,126,-7,76,63,-29)))
                append(crashTxt).append(StrVault.d(61389, byteArrayOf(44,-104,-51,-128,25,-8,-64,104,-50,124,71,102,-52,-17,-13,-97,-28,73,111,41,-81,-1,-87,42,25,-22,78,-5)))
            }
            if (snapshot.isEmpty()) {
                append("[").append(nowTime()).append(StrVault.d(45821, byteArrayOf(-82,-79,76,2,29,-114,-105,-38,17,-69,-106,123,61,-71,109,-64,79,-79,119,82,-33,-62,-109,-55,58,83,103,-104,115,91,35,-110,88,-47,-112,51,-81,112,77,-112,39,104)))
            } else {
                snapshot.forEach { append(it).append('\n') }
            }
        }
        val bytes = finalText.toByteArray(StandardCharsets.UTF_8)

        var savedUri: Uri? = null
        var saved = false
        var err = ""

        if (Build.VERSION.SDK_INT >= 29) {
            runCatching {
                val cr = targetCtx.contentResolver
                val cv = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, StrVault.d(40984, byteArrayOf(-12,22,125,51,-3,-124,-126,103,41,-61)))
                    put(MediaStore.MediaColumns.RELATIVE_PATH, (((Environment.DIRECTORY_DOWNLOADS).toString()) + StrVault.d(16779, byteArrayOf(-59,16,-118,-11,16,19,25,-88,110))))
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv)
                if (uri != null) {
                    cr.openOutputStream(uri)?.use { os ->
                        os.write(bytes)
                        os.flush()
                        saved = true
                        savedUri = uri
                    }
                    cr.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
                }
            }.onFailure { err = it.javaClass.simpleName }
        }

        if (!saved) {
            runCatching {
                val dl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                val dir = File(dl, StrVault.d(19275, byteArrayOf(-119,-35,105,85,-99,-56,-61,-12))).apply { if (!exists()) mkdirs() }
                FileOutputStream(File(dir, fileName), false).use { fos ->
                    fos.write(bytes)
                    fos.flush()
                }
                saved = true
                relDisplayPath = (StrVault.d(54063, byteArrayOf(74,26,122,43,74,-27,-42,118,69,-22,30,106,-27,54,62,-41,13,95)) + ((fileName).toString()))
            }.onFailure { err = it.javaClass.simpleName }
        }

        return if (saved) {
            lock.withLock {
                val toRemove = snapshot.size.coerceAtMost(buffer.size)
                repeat(toRemove) { buffer.removeFirst() }
            }
            ExportResult(true, relDisplayPath, savedUri, finalText, "")
        } else {
            ExportResult(false, "", null, finalText, err.ifEmpty { StrVault.d(7716, byteArrayOf(-10,66,27,-80,123,-91,-18,124,-109,-66,-12,103,-98,25,-90,104,-18,-121,-45,-62,32,111,7,-44,-1,110,-100,57,117,-95,-49,14,-109,65,-15,-124,-114,-115,12,51,-92,13,123,97)) })
        }
    }

    @JvmStatic
    fun exportRawTextToDownloads(ctx: Context?, rawReport: String?, filePrefix: String = StrVault.d(2724, byteArrayOf(-4,34,-72,76,25,60,-26,-12,-123,54,90,-45,82,-33,22))): ExportResult {
        val targetCtx = ctx ?: appCtx ?: return ExportResult(false, "", null, "", StrVault.d(4363, byteArrayOf(-81,68,10,-122,-47,2,-8,38,93,92,7,-77,18,57,-3,114,-57,81,4)))
        val now = LocalDateTime.now()
        val fileName = (((filePrefix).toString()) + ((now.format(stampFmt)).toString()) + StrVault.d(44115, byteArrayOf(61,-57,-49,80)))
        var relDisplayPath = (StrVault.d(33978, byteArrayOf(54,80,-18,-61,-25,-25,-4,-107,113,-6,-31,-113,43,-119,61,6,-30,-81)) + ((fileName).toString()))

        val safeBody = buildString(2048) {
            append(StrVault.d(21500, byteArrayOf(127,92,59,90,105,-112,-76,73,-93,79,-35,102,28,60,-35,76,-29,58,-3,71,25,-17,-104,-105,89,-29,-20,74,-67,-80)))
            append(StrVault.d(52834, byteArrayOf(107,3,21,34,64,51))).append(now.format(humanFmt)).append("\n")
            append(StrVault.d(2545, byteArrayOf(-76,-82,-85,113,-123,69,123,-112))).append(buildDeviceTag()).append("\n")
            append(StrVault.d(18801, byteArrayOf(-94,-73,22,24,-124,66,14,113,-81,50,70,-75,-34,-115,57,-36,-12,36,75,-23,12,-124,2,47,118,-19,93,92,-77,-58)))
            val lines = rawReport.orEmpty().lines()
            for (ln in lines) {
                val clean = sanitize(ln)
                if (clean.isNotEmpty()) append(clean).append('\n')
            }
        }
        val bytes = safeBody.toByteArray(StandardCharsets.UTF_8)
        var savedUri: Uri? = null
        var saved = false
        var err = ""

        if (Build.VERSION.SDK_INT >= 29) {
            runCatching {
                val cr = targetCtx.contentResolver
                val cv = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, StrVault.d(26066, byteArrayOf(102,38,-81,-62,-73,76,74,-73,-123,-15)))
                    put(MediaStore.MediaColumns.RELATIVE_PATH, (((Environment.DIRECTORY_DOWNLOADS).toString()) + StrVault.d(1534, byteArrayOf(-68,41,-35,123,-49,-89,91,-101,-101))))
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv)
                if (uri != null) {
                    cr.openOutputStream(uri)?.use { os ->
                        os.write(bytes)
                        os.flush()
                        saved = true
                        savedUri = uri
                    }
                    cr.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
                }
            }.onFailure { err = it.javaClass.simpleName }
        }

        if (!saved) {
            runCatching {
                val dl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                val dir = File(dl, StrVault.d(13753, byteArrayOf(24,-54,-82,91,50,-99,45,11))).apply { if (!exists()) mkdirs() }
                FileOutputStream(File(dir, fileName), false).use { fos ->
                    fos.write(bytes)
                    fos.flush()
                }
                saved = true
                relDisplayPath = (StrVault.d(27494, byteArrayOf(82,97,-111,107,-32,88,-15,-96,-17,101,5,-65,32,117,-33,76,85,-88)) + ((fileName).toString()))
            }.onFailure { err = it.javaClass.simpleName }
        }

        return if (saved) {
            ExportResult(true, relDisplayPath, savedUri, safeBody, "")
        } else {
            ExportResult(false, "", null, safeBody, err.ifEmpty { StrVault.d(14155, byteArrayOf(-95,-119,-55,-39,124,-123,9,76,85,118,-39,42,17,-80,-95,112,-110,106,52,43,47,40,-10,53,-127,71,-74,-44,105,29,-89,121,23,13,-4,78,-124,97,122,-34,96,67,34,37)) })
        }
    }

    @JvmStatic
    fun launchShareSheet(ctx: Context?, res: ExportResult?) {
        if (ctx == null || res == null) return
        runCatching {
            val share = Intent(Intent.ACTION_SEND).apply {
                type = StrVault.d(48038, byteArrayOf(64,9,63,86,78,121,117,-79,84,-103))
                putExtra(Intent.EXTRA_SUBJECT, StrVault.d(33096, byteArrayOf(91,-51,6,94,84,120,6,-34,5,120,-80,6,-102,63,-82,-39,-85,107,-123,-15,7,122,-4)))
                if (res.contentUri != null) {
                    putExtra(Intent.EXTRA_STREAM, res.contentUri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } else {
                    putExtra(Intent.EXTRA_TEXT, res.exportedText)
                }
            }
            val chooser = Intent.createChooser(share, StrVault.d(44137, byteArrayOf(93,-72,41,22,-108,-70,-115,-97,37,-96,-111,120,-34,-57,9,-52,-32,41,-74,-118,97,46,36,-38,-81,-106,-44,19,-22,51,-77))).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(chooser)
        }
    }
}
