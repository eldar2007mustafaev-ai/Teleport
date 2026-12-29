package com.teleport.so2.p4

import com.teleport.so2.*
import com.teleport.so2.p0.*

import android.Manifest
import android.annotation.TargetApi
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaScannerConnection
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.Process
import android.provider.MediaStore
import android.util.DisplayMetrics
import android.view.Surface
import android.view.WindowManager
import android.widget.Toast
import java.io.File
import java.lang.ref.WeakReference
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object ReplayBufferEngine {

    private const val WINDOW_US: Long = 60_000_000L
    private const val RING_KEEP_US: Long = 62_500_000L
    // v373: было жёстко 115 МБ — на 2–3 ГБ low-RAM устройствах это прямой путь
    // к OOM в разгар игры (кольцо живёт в куче процесса поверх самой игры).
    // Теперь кольцо масштабируется по totalMem (≤10% RAM, 40–115 МБ).
    private const val MAX_RING_BYTES_CAP: Long = 115L * 1024L * 1024L
    private const val MAX_RING_BYTES_FLOOR: Long = 40L * 1024L * 1024L
    private const val TARGET_BITRATE: Int = 12_000_000
    private const val TARGET_BITRATE_LOW_RAM: Int = 8_000_000
    private const val FALLBACK_BITRATE: Int = 8_000_000
    private const val AUDIO_SAMPLE_RATE: Int = 48_000
    private const val AUDIO_BITRATE: Int = 128_000

    @Volatile private var cachedMaxRingBytes: Long = 0L
    @Volatile private var cachedLowRam: Boolean = false

    /** RAM-адаптивный лимит кольца; кэшируется, вызывается из горячего пути. */
    private fun maxRingBytes(ctx: android.content.Context?): Long {
        val cached = cachedMaxRingBytes
        if (cached > 0L) return cached
        val limit = try {
            val am = ctx?.getSystemService(android.content.Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
            val mi = android.app.ActivityManager.MemoryInfo()
            var totalMb = 0L
            var lowRam = false
            if (am != null) {
                am.getMemoryInfo(mi)
                totalMb = mi.totalMem / (1024L * 1024L)
                lowRam = am.isLowRamDevice
            }
            cachedLowRam = lowRam
            // ~10% RAM, но в коридоре 40..115 МБ (на low-RAM — меньше)
            val pctLimit = if (lowRam) totalMb / 20L else totalMb / 10L
            (pctLimit * 1024L * 1024L).coerceIn(MAX_RING_BYTES_FLOOR, MAX_RING_BYTES_CAP)
        } catch (_: Throwable) {
            MAX_RING_BYTES_FLOOR
        }
        cachedMaxRingBytes = limit
        return limit
    }

    /** Битрейт энкодера для слабых устройств (меньше кольцо = меньше битрейт). */
    private fun targetBitrate(): Int = if (cachedLowRam) TARGET_BITRATE_LOW_RAM else TARGET_BITRATE

    interface UiListener {
        fun onReplayStateChanged(
            running: Boolean,
            saving: Boolean,
            bufferedSec: Int,
            hasInternalAudio: Boolean,
            width: Int,
            height: Int,
            fps: Int,
            bufferedMb: Int,
            statusNote: String
        )
    }

    private class EncodedPacket(
        val data: ByteArray,
        val ptsUs: Long,
        val monoUs: Long,
        val flags: Int
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private val saveExec = Executors.newSingleThreadExecutor { r ->
        Thread(r).apply { isDaemon = true }
    }
    private val ringLock = ReentrantLock()
    private val lifecycleLock = Any()

    private val videoRing = ArrayDeque<EncodedPacket>(2048)
    private val audioRing = ArrayDeque<EncodedPacket>(3072)
    private var videoRingBytes: Long = 0L
    private var audioRingBytes: Long = 0L

    @Volatile private var videoFormat: MediaFormat? = null
    @Volatile private var audioFormat: MediaFormat? = null

    @Volatile private var running: Boolean = false
    @Volatile private var uiVisible: Boolean = true
    private val saving = AtomicBoolean(false)
    private val reconfiguring = AtomicBoolean(false)
    @Volatile private var internalAudioActive: Boolean = false
    @Volatile private var currentW: Int = 1920
    @Volatile private var currentH: Int = 1080
    @Volatile private var currentFps: Int = 60
    @Volatile private var currentDpi: Int = 320
    @Volatile private var lastStatusNote: String = ""

    @Volatile private var appCtxRef: Context? = null
    private var uiListenerRef: WeakReference<UiListener> = WeakReference(null)

    private var mediaProjection: MediaProjection? = null
    private var projectionCb: MediaProjection.Callback? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var videoCodec: MediaCodec? = null
    private var inputSurface: Surface? = null
    private var videoDrainThread: Thread? = null

    private var audioRecord: AudioRecord? = null
    private var audioCodec: MediaCodec? = null
    private var audioFeedThread: Thread? = null
    private var audioDrainThread: Thread? = null
    @Volatile private var videoLoopActive: Boolean = false
    @Volatile private var audioLoopActive: Boolean = false

    private val orientationDebounce = Runnable {
        val c = appCtxRef ?: return@Runnable
        if (!running || saving.get()) return@Runnable
        val (sw, sh, dpi) = readScreenMetrics(c)
        val wantLand = sw > sh
        val curLand = currentW > currentH
        if (wantLand != curLand) {
            saveExec.execute { reconfigureVideoForOrientation(c, sw, sh, dpi) }
        }
    }

    private val uiTicker = object : Runnable {
        override fun run() {
            if (!running || !uiVisible) return
            emitState()
            mainHandler.postDelayed(this, 1000L)
        }
    }

    @JvmStatic
    fun isRunning(): Boolean = running

    @JvmStatic
    fun hasInternalAudio(): Boolean = internalAudioActive

    @JvmStatic
    fun getBufferedSeconds(): Int {
        return ringLock.withLock {
            if (videoRing.size < 2) 0
            else (((videoRing.last.monoUs - videoRing.first.monoUs) / 1_000_000L).toInt()).coerceIn(0, 60)
        }
    }

    @JvmStatic
    fun getBufferedMb(): Int {
        return ringLock.withLock {
            ((videoRingBytes + audioRingBytes) / (1024L * 1024L)).toInt().coerceAtLeast(0)
        }
    }

    @JvmStatic
    fun setUiVisible(visible: Boolean) {
        uiVisible = visible
        mainHandler.removeCallbacks(uiTicker)
        if (visible && running) {
            emitState()
            mainHandler.postDelayed(uiTicker, 1000L)
        }
    }

    @JvmStatic
    fun setUiListener(listener: UiListener?) {
        uiListenerRef = WeakReference(listener)
        emitState()
    }

    @JvmStatic
    fun start(ctx: Context, resultCode: Int, resultData: Intent): Boolean {
        val app = ctx.applicationContext
        appCtxRef = app
        maxRingBytes(app) // v373: прогрев RAM-адаптивного лимита до первого пакета
        synchronized(lifecycleLock) {
            if (running) {
                // Cleanly stop any prior session before attaching a fresh MediaProjection token
                running = false
                internalAudioActive = false
                releaseAllLocked()
                clearRings()
            }
            val mpm = app.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
            val proj = runCatching { mpm?.getMediaProjection(resultCode, resultData) }.getOrNull()
            if (proj == null) {
                lastStatusNote = StrVault.d(22293, byteArrayOf(-67,41,67,-38,-106,-127,126,96,-105,-73,94,113,-47,-108,-63,-49,-63,60,99,78,49,-94,55,127,120,25,-63,12,106,-106,37,9,80,36,42,30,-127,-52,46,-47,-98,-116,-40,-3,22,25,-21,10,25,-65,56,23))
                emitState()
                return false
            }
            mediaProjection = proj

            val cb = object : MediaProjection.Callback() {
                override fun onStop() {
                    if (running) {
                        stop(app)
                        runCatching {
                            val stopI = Intent(app, O0lI::class.java).apply { action = O0lI.ACTION_STOP }
                            app.startService(stopI)
                        }
                    }
                }
            }
            projectionCb = cb
            runCatching { proj.registerCallback(cb, mainHandler) }

            val (sw, sh, dpi) = readScreenMetrics(app)
            currentDpi = dpi
            val startedVideo = setupVideoPipelineLocked(proj, sw, sh, dpi, reuseDisplay = false)
            if (!startedVideo) {
                releaseAllLocked()
                lastStatusNote = StrVault.d(37477, byteArrayOf(-122,-52,-105,-67,-33,-15,-90,98,83,103,-34,22,-36,-56,59,-85,-37,-118,-46,-114,-120,124,-113,-20,89,56,-106,47,-34,74,-68,53,28,78,28,95,-14))
                emitState()
                return false
            }

            internalAudioActive = startInternalAudioLocked(app, proj)
            running = true
            lastStatusNote = if (internalAudioActive) StrVault.d(25696, byteArrayOf(-97,34,106,-90,93,23,89,-12,67,125,-72,-42,57,56,121,63,42,39,48,117,-123,-116,14,10,78,-41,27,79,-52,27,76,-17,79,-45,87,82,-65,-42,112)) else StrVault.d(39820, byteArrayOf(76,33,61,-69,4,-58,-14,-118,-8,4,33,-85,118,-96,12,-35,60,-86,-4,-116,88,52,-99,-76,16,41,-54,-84,-90,-63,17,-48,91,70,-10,90,112,31,-9,120,-34))
        }

        SafeDiagLogger.logAction(
            StrVault.d(50868, byteArrayOf(-47,106,-21,74,-55,-88)),
            StrVault.d(9741, byteArrayOf(-96,-127,47,-31,13,57)) + currentW + "x" + currentH + "@" + currentFps + StrVault.d(6086, byteArrayOf(-104,-21,71,92,-50,-119,63)) + internalAudioActive
        )
        TeleportNotifControl.refreshIfNeeded(app)
        mainHandler.removeCallbacks(uiTicker)
        if (uiVisible) {
            mainHandler.postDelayed(uiTicker, 1000L)
        }
        emitState()
        return true
    }

    @JvmStatic
    fun handleOrientationChange(ctx: Context) {
        if (!running) return
        appCtxRef = ctx.applicationContext
        mainHandler.removeCallbacks(orientationDebounce)
        mainHandler.postDelayed(orientationDebounce, 450L)
    }

    private fun reconfigureVideoForOrientation(ctx: Context, sw: Int, sh: Int, dpi: Int) {
        if (!running || !reconfiguring.compareAndSet(false, true)) return
        try {
            synchronized(lifecycleLock) {
                if (!running) return
                val proj = mediaProjection ?: return
                stopVideoEncoderOnlyLocked()
                clearRings()
                val ok = setupVideoPipelineLocked(proj, sw, sh, dpi, reuseDisplay = (virtualDisplay != null))
                if (!ok) {
                    stop(ctx)
                    return
                }
            }
            SafeDiagLogger.logAction(
                StrVault.d(54528, byteArrayOf(3,77,82,45,-60,100)),
                StrVault.d(7131, byteArrayOf(-126,-16,102,45,-20,11,123,-15,-30)) + currentW + "x" + currentH + "@" + currentFps
            )
            emitState()
        } finally {
            reconfiguring.set(false)
        }
    }

    private fun setupVideoPipelineLocked(
        proj: MediaProjection,
        screenW: Int,
        screenH: Int,
        dpi: Int,
        reuseDisplay: Boolean
    ): Boolean {
        val mime = MediaFormat.MIMETYPE_VIDEO_AVC
        val candidates = buildVideoCandidates(screenW, screenH)
        for (cand in candidates) {
            val (w, h, fps, bps) = cand
            var codec: MediaCodec? = null
            var surf: Surface? = null
            try {
                val fmt = MediaFormat.createVideoFormat(mime, w, h).apply {
                    setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                    setInteger(MediaFormat.KEY_BIT_RATE, bps)
                    setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                    setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
                    setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 500_000L)
                    setInteger(MediaFormat.KEY_PRIORITY, 1)
                    runCatching {
                        setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)
                    }
                }
                codec = MediaCodec.createEncoderByType(mime)
                codec.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                surf = codec.createInputSurface()
                codec.start()

                if (reuseDisplay && virtualDisplay != null) {
                    virtualDisplay?.resize(w, h, dpi)
                    virtualDisplay?.surface = surf
                } else {
                    virtualDisplay = proj.createVirtualDisplay(
                        StrVault.d(9210, byteArrayOf(2,42,57,-76,-4,112,-124,55,94,-103)),
                        w,
                        h,
                        dpi,
                        DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                        surf,
                        null,
                        null
                    )
                }

                videoCodec = codec
                inputSurface = surf
                currentW = w
                currentH = h
                currentFps = fps
                videoFormat = null
                videoLoopActive = true
                val activeCodec = codec
                videoDrainThread = Thread({ drainVideoLoop(activeCodec) }, StrVault.d(1691, byteArrayOf(54,-75,-104,21,29))).apply {
                    isDaemon = true
                    start()
                }
                return true
            } catch (_: Throwable) {
                runCatching { codec?.stop() }
                runCatching { codec?.release() }
                runCatching { surf?.release() }
            }
        }
        return false
    }

    private data class VideoCand(val w: Int, val h: Int, val fps: Int, val bps: Int) { override fun toString(): String = "" }

    private fun buildVideoCandidates(screenW: Int, screenH: Int): List<VideoCand> {
        val isLand = screenW >= screenH
        val longNative = max(screenW, screenH).coerceAtLeast(640)
        val shortNative = min(screenW, screenH).coerceAtLeast(360)
        val aspect = longNative.toDouble() / shortNative.toDouble()

        val align = findAvcAlignment()
        val alignW = align.first
        val alignH = align.second
        fun alignUp(v: Int, a: Int): Int {
            val step = max(2, a)
            return ((v + step / 2) / step) * step
        }

        val list = ArrayList<VideoCand>(4)

        run {
            val s = 1080
            val l = (s * aspect).roundToInt()
            val w = alignUp(if (isLand) l else s, alignW)
            val h = alignUp(if (isLand) s else l, alignH)
            if (isAvcSupported(w, h, 60.0)) {
                list.add(VideoCand(w, h, 60, targetBitrate()))
            }
        }

        run {
            val scale = min(1920.0 / longNative.toDouble(), 1080.0 / shortNative.toDouble()).coerceAtMost(1.0)
            val w = alignUp((screenW * scale).roundToInt(), alignW)
            val h = alignUp((screenH * scale).roundToInt(), alignH)
            if (list.none { it.w == w && it.h == h && it.fps == 60 }) {
                list.add(VideoCand(w, h, 60, targetBitrate()))
            }
            list.add(VideoCand(w, h, 30, FALLBACK_BITRATE))
        }

        run {
            val scale = min(1280.0 / longNative.toDouble(), 720.0 / shortNative.toDouble()).coerceAtMost(1.0)
            val w = alignUp((screenW * scale).roundToInt(), alignW)
            val h = alignUp((screenH * scale).roundToInt(), alignH)
            list.add(VideoCand(w, h, 60, FALLBACK_BITRATE))
        }
        return list
    }

    private fun findAvcAlignment(): Pair<Int, Int> {
        return runCatching {
            val mcl = MediaCodecList(MediaCodecList.REGULAR_CODECS)
            for (info in mcl.codecInfos) {
                if (!info.isEncoder) continue
                if (!info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, ignoreCase = true) }) continue
                val vc = info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC).videoCapabilities
                return@runCatching Pair(vc.widthAlignment.coerceAtLeast(2), vc.heightAlignment.coerceAtLeast(2))
            }
            Pair(16, 16)
        }.getOrDefault(Pair(16, 16))
    }

    private fun isAvcSupported(w: Int, h: Int, fps: Double): Boolean {
        return runCatching {
            val mcl = MediaCodecList(MediaCodecList.REGULAR_CODECS)
            for (info in mcl.codecInfos) {
                if (!info.isEncoder) continue
                if (!info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, ignoreCase = true) }) continue
                val vc = info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC).videoCapabilities
                if (vc.areSizeAndRateSupported(w, h, fps)) return@runCatching true
            }
            false
        }.getOrDefault(false)
    }

    private fun drainVideoLoop(codec: MediaCodec) {
        runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND) }
        val info = MediaCodec.BufferInfo()
        // v373: тихая смерть drain-цикла — если OEM-кодек кинул исключение,
        // пользователь раньше узнавал об этом только по «нет данных» при сохранении
        var diedByException = false
        while (videoLoopActive) {
            val outIdx = try {
                codec.dequeueOutputBuffer(info, 25_000L)
            } catch (_: Throwable) {
                diedByException = true
                break
            }
            if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                continue
            } else if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                runCatching { videoFormat = codec.outputFormat }
                continue
            } else if (outIdx >= 0) {
                val isEos = (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                try {
                    val buf = codec.getOutputBuffer(outIdx)
                    if (buf != null && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        buf.position(info.offset)
                        buf.limit(info.offset + info.size)
                        val bytes = ByteArray(info.size)
                        buf.get(bytes)
                        val monoUs = System.nanoTime() / 1000L
                        val cleanFlags = info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME
                        val pkt = EncodedPacket(bytes, info.presentationTimeUs, monoUs, cleanFlags)
                        appendVideoPacket(pkt)
                    }
                } catch (_: Throwable) {
                } finally {
                    runCatching { codec.releaseOutputBuffer(outIdx, false) }
                }
                if (isEos) break
            }
        }
        if (diedByException) {
            // v373: тихая смерть drain-цикла — раньше пользователь узнавал о ней
            // только по «нет данных» при сохранении реплея
            videoLoopActive = false
            runCatching { emitState() }
        }
    }

    @TargetApi(Build.VERSION_CODES.Q)
    private fun startInternalAudioLocked(app: Context, proj: MediaProjection): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        if (app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return false
        }
        var rec: AudioRecord? = null
        var aCodec: MediaCodec? = null
        return try {
            val capCfg = AudioPlaybackCaptureConfiguration.Builder(proj)
                .addMatchingUsage(AudioAttributes.USAGE_GAME)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                .build()

            val aFmt = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(AUDIO_SAMPLE_RATE)
                .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
                .build()

            val minBuf = AudioRecord.getMinBufferSize(
                AUDIO_SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_STEREO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4096)
            val recBufSize = max(minBuf * 2, 16384)

            rec = AudioRecord.Builder()
                .setAudioFormat(aFmt)
                .setBufferSizeInBytes(recBufSize)
                .setAudioPlaybackCaptureConfig(capCfg)
                .build()

            if (rec.state != AudioRecord.STATE_INITIALIZED) {
                runCatching { rec.release() }
                return false
            }

            val mime = MediaFormat.MIMETYPE_AUDIO_AAC
            val encFmt = MediaFormat.createAudioFormat(mime, AUDIO_SAMPLE_RATE, 2).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, AUDIO_BITRATE)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
            }
            aCodec = MediaCodec.createEncoderByType(mime)
            aCodec.configure(encFmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            aCodec.start()
            rec.startRecording()

            audioRecord = rec
            audioCodec = aCodec
            audioFormat = null
            audioLoopActive = true

            val activeRec = rec
            val activeCodec = aCodec
            audioFeedThread = Thread({ feedAudioLoop(activeRec, activeCodec) }, StrVault.d(18446, byteArrayOf(2,46,-49,-14,-76))).apply {
                isDaemon = true
                start()
            }
            audioDrainThread = Thread({ drainAudioLoop(activeCodec) }, StrVault.d(39473, byteArrayOf(43,45,37,33,-63))).apply {
                isDaemon = true
                start()
            }
            true
        } catch (_: Throwable) {
            runCatching { rec?.stop() }
            runCatching { rec?.release() }
            runCatching { aCodec?.stop() }
            runCatching { aCodec?.release() }
            false
        }
    }

    private fun feedAudioLoop(rec: AudioRecord, codec: MediaCodec) {
        runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND) }
        val pcm = ByteArray(4096)
        var anchorMonoUs = 0L
        var totalFrames = 0L
        while (audioLoopActive) {
            val n = try { rec.read(pcm, 0, pcm.size) } catch (_: Throwable) { -1 }
            if (n <= 0) {
                if (n < 0) break
                continue
            }
            if (anchorMonoUs == 0L) {
                val bufDurUs = ((n / 4).toLong() * 1_000_000L) / AUDIO_SAMPLE_RATE.toLong()
                anchorMonoUs = (System.nanoTime() / 1000L) - bufDurUs
            }
            val ptsUs = anchorMonoUs + (totalFrames * 1_000_000L) / AUDIO_SAMPLE_RATE.toLong()
            totalFrames += (n / 4).toLong()
            var offset = 0
            while (offset < n && audioLoopActive) {
                val inIdx = try { codec.dequeueInputBuffer(15_000L) } catch (_: Throwable) { -1 }
                if (inIdx < 0) break
                val inBuf = codec.getInputBuffer(inIdx) ?: break
                inBuf.clear()
                val chunk = min(n - offset, inBuf.remaining())
                inBuf.put(pcm, offset, chunk)
                val chunkPts = ptsUs + ((offset / 4).toLong() * 1_000_000L) / AUDIO_SAMPLE_RATE.toLong()
                try {
                    codec.queueInputBuffer(inIdx, 0, chunk, chunkPts, 0)
                } catch (_: Throwable) {
                    break
                }
                offset += chunk
            }
        }
    }

    private fun drainAudioLoop(codec: MediaCodec) {
        runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND) }
        val info = MediaCodec.BufferInfo()
        while (audioLoopActive) {
            val outIdx = try { codec.dequeueOutputBuffer(info, 25_000L) } catch (_: Throwable) { break }
            if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                continue
            } else if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                runCatching { audioFormat = codec.outputFormat }
                continue
            } else if (outIdx >= 0) {
                val isEos = (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                try {
                    val buf = codec.getOutputBuffer(outIdx)
                    if (buf != null && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        buf.position(info.offset)
                        buf.limit(info.offset + info.size)
                        val bytes = ByteArray(info.size)
                        buf.get(bytes)
                        val pkt = EncodedPacket(bytes, info.presentationTimeUs, info.presentationTimeUs, 0)
                        appendAudioPacket(pkt)
                    }
                } catch (_: Throwable) {
                } finally {
                    runCatching { codec.releaseOutputBuffer(outIdx, false) }
                }
                if (isEos) break
            }
        }
    }

    private fun appendVideoPacket(pkt: EncodedPacket) {
        ringLock.withLock {
            videoRing.addLast(pkt)
            videoRingBytes += pkt.data.size.toLong()
            val newestMono = pkt.monoUs
            while (videoRing.size > 2) {
                val head = videoRing.first
                val tooOld = (newestMono - head.monoUs) > RING_KEEP_US
                val tooBig = videoRingBytes > maxRingBytes(appCtxRef)
                if (!tooOld && !tooBig) break
                val removed = videoRing.removeFirst()
                videoRingBytes -= removed.data.size.toLong()
            }
            val minAudioMono = (videoRing.firstOrNull()?.monoUs ?: newestMono) - 500_000L
            while (audioRing.isNotEmpty() && audioRing.first.monoUs < minAudioMono) {
                val removed = audioRing.removeFirst()
                audioRingBytes -= removed.data.size.toLong()
            }
        }
    }

    private fun appendAudioPacket(pkt: EncodedPacket) {
        ringLock.withLock {
            audioRing.addLast(pkt)
            audioRingBytes += pkt.data.size.toLong()
            val newestMono = pkt.monoUs
            while (audioRing.size > 4 && (newestMono - audioRing.first.monoUs) > (RING_KEEP_US + 2_000_000L)) {
                val removed = audioRing.removeFirst()
                audioRingBytes -= removed.data.size.toLong()
            }
        }
    }

    private fun clearRings() {
        ringLock.withLock {
            videoRing.clear()
            audioRing.clear()
            videoRingBytes = 0L
            audioRingBytes = 0L
        }
    }

    @JvmStatic
    fun saveLast60SecondsAsync(ctx: Context) {
        val app = ctx.applicationContext
        if (!NativeGuard.isIntegrityOk() || !NativeGuard.isSessionActive() || !O0Il.m16()) {
            O0lI.requestStop(app)
            return
        }
        if (!running) {
            toast(app, StrVault.d(20164, byteArrayOf(76,51,-37,-127,-9,103,120,26,89,68,127,63,43,84,14,-62,-51,-47,-70,-91,127,118,24,118,38,-15,-73,-124,-35,51,22,-11,28,-3,-8,82,-90,-112,-51,-32,26,69,-110,64,-63,36,70,56,102,-7,127,-67,-56,101,16,-118,-64,71,38,62,-124)))
            return
        }
        if (!saving.compareAndSet(false, true)) {
            toast(app, StrVault.d(8368, byteArrayOf(86,-58,13,-28,-78,114,-48,-51,125,-113,-100,-101,-106,43,113,-113,105,-71,71,-99,19,98,-45,-61,-28,112,-19,-17,-40,10,17,127,-51,77,9,-103,-47,-44,17,-73,98)))
            return
        }
        emitState()
        saveExec.execute {
            runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND) }
            try {
                val snap = snapshotLast60s()
                if (snap.video.isEmpty() || snap.vFmt == null) {
                    toast(app, StrVault.d(29965, byteArrayOf(4,-127,44,-21,11,-116,-50,-30,-59,-38,-39,26,72,83,-86,-1,-34,-6,11,-73,-82,74,-32,-101,103,16,-24,-78,-87,109,-94,114,82,44,-111,68,119,67,-101,-100,54,-85,-64,112,12,61,-127,72,58,83,-17,-70,-116,-60,-78,28,64,-101)))
                    return@execute
                }
                val durSec = (((snap.video.last().monoUs - snap.video.first().monoUs) / 1_000_000L).toInt()).coerceAtLeast(1)
                val savedPath = writeMp4ToMovies(app, snap.video, snap.audio, snap.vFmt, snap.aFmt)
                if (savedPath != null) {
                    SafeDiagLogger.logAction(
                        StrVault.d(7794, byteArrayOf(-17,4,67,8,-25,8)),
                        StrVault.d(38305, byteArrayOf(39,-75,27,-108,23,-68,47,-98,-92,-9,115)) + durSec + StrVault.d(52307, byteArrayOf(-84,-53,85,21)) + snap.video.size + StrVault.d(29570, byteArrayOf(-84,-87,119)) + snap.audio.size
                    )
                    toast(app, StrVault.d(45062, byteArrayOf(77,-21,-111,12,40,-61,-31,5,101,3,77,-114,-122,-83,90,-54,120,72,-68,102,-5,-2,-12,120,65,14,87,-82,66,-80,-117,-119)) + durSec + StrVault.d(47101, byteArrayOf(-73,67,-59,62,28,55,-77,-78,-99,57,88,-97,-21,106,40,71,-36,76,-118,-65,73,-124,-100)))
                } else {
                    toast(app, StrVault.d(56193, byteArrayOf(-128,-60,76,92,121,-46,-114,-24,61,-28,95,-58,10,-62,90,15,-61,57,-52,-64,-19,-16,61,64,-9,-116,-54,99,-104,10,-95,-109,-34,51,44,-7,58,-120,82,-113,41,-29,11,-97,66,-101,-3)))
                }
            } catch (t: Throwable) {
                SafeDiagLogger.logAction(StrVault.d(60868, byteArrayOf(-3,-50,-64,23,-9,-59)), StrVault.d(31617, byteArrayOf(-21,72,-18,-20,-39,54,123,62,63,20)) + t.javaClass.simpleName)
                toast(app, StrVault.d(12781, byteArrayOf(-69,70,-84,-87,51,22,121,83,-125,-24,117,55,-110,78,124,-43,-20,-124,10,-109,-56,50,-80,109,76,-86,125,-103,-53,-101,76,-53,23,-52,-61,107,-64,-41,-44,107,26,-64,32,-86)))
            } finally {
                saving.set(false)
                emitState()
            }
        }
    }

    private data class RingSnapshot(
        val video: List<EncodedPacket>,
        val audio: List<EncodedPacket>,
        val vFmt: MediaFormat?,
        val aFmt: MediaFormat?
    ) { override fun toString(): String = "" }

    private fun snapshotLast60s(): RingSnapshot {
        return ringLock.withLock {
            val vf = videoFormat
            val af = audioFormat
            if (videoRing.isEmpty() || vf == null) {
                return@withLock RingSnapshot(emptyList(), emptyList(), vf, af)
            }
            val allV = ArrayList(videoRing)
            val cutoffMono = allV.last().monoUs - WINDOW_US

            var startIdx = -1
            for (i in allV.indices) {
                if ((allV[i].flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0) {
                    if (allV[i].monoUs <= cutoffMono) {
                        startIdx = i
                    } else {
                        if (startIdx < 0) startIdx = i
                        break
                    }
                }
            }
            if (startIdx < 0) {
                return@withLock RingSnapshot(emptyList(), emptyList(), vf, af)
            }
            val vSlice = allV.subList(startIdx, allV.size)
            val clipStartMono = vSlice.first().monoUs
            val clipEndMono = vSlice.last().monoUs + 250_000L

            val aSlice = if (af != null && audioRing.isNotEmpty()) {
                val outA = ArrayList<EncodedPacket>(audioRing.size)
                for (ap in audioRing) {
                    if (ap.monoUs in clipStartMono..clipEndMono) {
                        outA.add(ap)
                    }
                }
                outA
            } else {
                emptyList()
            }
            RingSnapshot(vSlice, aSlice, vf, if (aSlice.isNotEmpty()) af else null)
        }
    }

    private fun writeMp4ToMovies(
        app: Context,
        vList: List<EncodedPacket>,
        aList: List<EncodedPacket>,
        vFmt: MediaFormat,
        aFmt: MediaFormat?
    ): String? {
        val stamp = SimpleDateFormat(StrVault.d(22531, byteArrayOf(59,101,-62,-56,-82,4,-122,120,15,-14,-33,3,102,117,-15)), Locale.US).format(Date())
        val fileName = StrVault.d(62531, byteArrayOf(117,-5,126,-20,-115,-16,-61,60,100,-9,-34,-57,-42,-49)) + stamp + StrVault.d(30601, byteArrayOf(-8,106,-83,123))

        var uri: Uri? = null
        var pfd: ParcelFileDescriptor? = null
        var legacyFile: File? = null
        var muxer: MediaMuxer? = null

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val cr = app.contentResolver
                val cv = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Video.Media.MIME_TYPE, StrVault.d(39204, byteArrayOf(-109,97,96,-75,114,71,14,111,114)))
                    put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + StrVault.d(12934, byteArrayOf(26,81,-26,87,84,21,-23,17,79)))
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                uri = cr.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, cv) ?: return null
                pfd = cr.openFileDescriptor(uri, StrVault.d(13358, byteArrayOf(-42,-126))) ?: return null
                muxer = MediaMuxer(pfd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            } else {
                @Suppress("DEPRECATION")
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), StrVault.d(18931, byteArrayOf(46,-100,-51,48,-117,-74,-31,85)))
                if (!dir.exists()) dir.mkdirs()
                legacyFile = File(dir, fileName)
                muxer = MediaMuxer(legacyFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            }

            val vTrack = muxer.addTrack(vFmt)
            val aTrack = if (aFmt != null && aList.isNotEmpty()) muxer.addTrack(aFmt) else -1
            muxer.start()

            val baseVideoPts = vList.first().ptsUs
            val clipStartMono = vList.first().monoUs
            val baseAudioPts = if (aTrack >= 0) aList.first().ptsUs else 0L
            val audioStartOffsetUs = if (aTrack >= 0) max(0L, aList.first().monoUs - clipStartMono) else 0L
            val info = MediaCodec.BufferInfo()

            var vi = 0
            var ai = 0
            var lastVPts = -1L
            var lastAPts = -1L

            while (vi < vList.size || (aTrack >= 0 && ai < aList.size)) {
                val nextVPts = if (vi < vList.size) max(0L, vList[vi].ptsUs - baseVideoPts) else Long.MAX_VALUE
                val nextAPts = if (aTrack >= 0 && ai < aList.size) {
                    audioStartOffsetUs + max(0L, aList[ai].ptsUs - baseAudioPts)
                } else {
                    Long.MAX_VALUE
                }

                if (nextVPts <= nextAPts && vi < vList.size) {
                    val pkt = vList[vi++]
                    val pts = if (nextVPts <= lastVPts) lastVPts + 1L else nextVPts
                    lastVPts = pts
                    val safeFlags = pkt.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME
                    info.set(0, pkt.data.size, pts, safeFlags)
                    muxer.writeSampleData(vTrack, ByteBuffer.wrap(pkt.data), info)
                } else if (aTrack >= 0 && ai < aList.size) {
                    val pkt = aList[ai++]
                    val pts = if (nextAPts <= lastAPts) lastAPts + 1L else nextAPts
                    lastAPts = pts
                    info.set(0, pkt.data.size, pts, 0)
                    muxer.writeSampleData(aTrack, ByteBuffer.wrap(pkt.data), info)
                } else {
                    break
                }
            }

            muxer.stop()
            muxer.release()
            muxer = null
            runCatching { pfd?.close() }
            pfd = null

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && uri != null) {
                app.contentResolver.update(
                    uri,
                    ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) },
                    null,
                    null
                )
                return uri.toString()
            } else if (legacyFile != null) {
                runCatching {
                    MediaScannerConnection.scanFile(app, arrayOf(legacyFile.absolutePath), arrayOf(StrVault.d(19514, byteArrayOf(34,62,87,109,-1,-122,77,97,59))), null)
                }
                return legacyFile.absolutePath
            }
            return null
        } catch (t: Throwable) {
            runCatching { muxer?.release() }
            runCatching { pfd?.close() }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && uri != null) {
                runCatching { app.contentResolver.delete(uri, null, null) }
            }
            throw t
        }
    }

    @JvmStatic
    fun stop(ctx: Context?) {
        val app = ctx?.applicationContext ?: appCtxRef
        mainHandler.removeCallbacks(orientationDebounce)
        mainHandler.removeCallbacks(uiTicker)
        synchronized(lifecycleLock) {
            if (!running && mediaProjection == null && videoCodec == null) return
            running = false
            internalAudioActive = false
            releaseAllLocked()
            clearRings()
            lastStatusNote = ""
        }
        SafeDiagLogger.logAction(StrVault.d(40089, byteArrayOf(57,-52,71,-59,59,-106)), StrVault.d(53464, byteArrayOf(-28,-40,-41,116,1,-89,-88)))
        if (app != null) {
            TeleportNotifControl.refreshAfterReplayStopped(app)
        }
        emitState()
    }

    private fun stopVideoEncoderOnlyLocked() {
        videoLoopActive = false
        val t = videoDrainThread
        videoDrainThread = null
        val c = videoCodec
        videoCodec = null
        val s = inputSurface
        inputSurface = null
        runCatching { virtualDisplay?.surface = null }
        runCatching { c?.signalEndOfInputStream() }
        runCatching { t?.join(400L) }
        runCatching { c?.stop() }
        runCatching { c?.release() }
        runCatching { s?.release() }
        videoFormat = null
    }

    private fun releaseAllLocked() {
        stopVideoEncoderOnlyLocked()
        audioLoopActive = false
        val af = audioFeedThread; audioFeedThread = null
        val ad = audioDrainThread; audioDrainThread = null
        val ar = audioRecord; audioRecord = null
        val ac = audioCodec; audioCodec = null
        runCatching { ar?.stop() }
        runCatching { af?.join(350L) }
        runCatching { ad?.join(350L) }
        runCatching { ar?.release() }
        runCatching { ac?.stop() }
        runCatching { ac?.release() }
        audioFormat = null

        runCatching { virtualDisplay?.release() }
        virtualDisplay = null

        val proj = mediaProjection
        val cb = projectionCb
        mediaProjection = null
        projectionCb = null
        if (proj != null) {
            if (cb != null) runCatching { proj.unregisterCallback(cb) }
            runCatching { proj.stop() }
        }
    }

    private fun readScreenMetrics(ctx: Context): Triple<Int, Int, Int> {
        val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        val dpi = ctx.resources.displayMetrics.densityDpi.coerceIn(160, 640)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wm != null) {
            val b = wm.currentWindowMetrics.bounds
            if (b.width() > 0 && b.height() > 0) {
                return Triple(b.width(), b.height(), dpi)
            }
        }
        val dm = DisplayMetrics()
        @Suppress("DEPRECATION")
        runCatching { wm?.defaultDisplay?.getRealMetrics(dm) }
        val w = if (dm.widthPixels > 0) dm.widthPixels else ctx.resources.displayMetrics.widthPixels
        val h = if (dm.heightPixels > 0) dm.heightPixels else ctx.resources.displayMetrics.heightPixels
        return Triple(w.coerceAtLeast(720), h.coerceAtLeast(720), dpi)
    }

    private fun toast(app: Context, msg: String) {
        mainHandler.post {
            runCatching { Toast.makeText(app, msg, Toast.LENGTH_SHORT).show() }
        }
    }

    private fun emitState() {
        val l = uiListenerRef.get() ?: return
        val isRun = running
        val isSav = saving.get()
        val sec = if (isRun) getBufferedSeconds() else 0
        val mb = if (isRun) getBufferedMb() else 0
        val aud = internalAudioActive
        val w = currentW
        val h = currentH
        val fps = currentFps
        val note = lastStatusNote
        mainHandler.post {
            runCatching { l.onReplayStateChanged(isRun, isSav, sec, aud, w, h, fps, mb, note) }
        }
    }
}
