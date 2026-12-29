package com.teleport.so2.p3

import com.teleport.so2.p0.*
import com.teleport.so2.p4.*

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Collections
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

data class DmDialogSummary(
    val peerHwid: String,
    val nickname: String,
    val lastText: String,
    val lastTime: String,
    val avatarUrl: String? = null
) { override fun toString(): String = "" }

data class ChatMsg(
    val id: Long,
    val room: String,
    val fromHwid: String,
    val nickname: String,
    val text: String,
    val timestamp: String,
    val isMine: Boolean,
    val isAdminSender: Boolean = false,
    val avatarUrl: String? = null,
    val senderIp: String? = null
) { override fun toString(): String = "" }

data class ChatUserProfile(
    val hwid: String,
    val nickname: String,
    val avatarUrl: String?,
    val avatarBitmap: Bitmap? = null
) { override fun toString(): String = "" }

class TeleportChatManager(private val context: Context) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val client: OkHttpClient by lazy { ApiManager.buildChatOkHttpClient() }
    private val avatarCache = object : LruCache<String, Bitmap>(48) {}
    private val inflightAvatars = Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())
    private val connecting = AtomicBoolean(false)

    @Volatile private var ws: WebSocket? = null
    @Volatile private var closed = false
    @Volatile private var authRejected = false
    @Volatile private var reconnectAttempts = 0
    // v373: бюджет реконнектов — раньше клиент постыл connect вечно (батарея,
    // трафик, лог-шум) при лежащем сервере. 15 попыток -> пауза до 10 минут.
    @Volatile private var reconnectFailStreak = 0
    @Volatile private var reconnectGiveUpUntilMs: Long = 0L
    // v373: сигнатура последнего загруженного аватара — раньше многомегабайтный
    // POST повторялся на КАЖДОМ auth_ok (каждом реконнекте)
    @Volatile private var lastUploadedAvatarSig: String = ""
    private var reconnectRunnable: Runnable? = null

    @Volatile var currentRoom: String = StrVault.d(55556, byteArrayOf(-64,21,-39,88,-33,11))
        private set
    @Volatile var isAdmin: Boolean = false
        private set
    @Volatile var onlineCount: Int = 0
        private set
    @Volatile var myHwid: String = ""
        private set
    @Volatile private var myAvatarUrl: String = ""
    @Volatile private var activeKey: String = ""
    @Volatile private var pendingNick: String = StrVault.d(59099, byteArrayOf(49,-92,-115,30,-14,-66))
    @Volatile private var pendingAvatarFile: File? = null
    @Volatile var currentDmPeerHwid: String = ""
        private set
    @Volatile var currentDmPeerNick: String = ""
        private set
    private val lastSendByRoomMs = ConcurrentHashMap<String, Long>()
    private val dmPeerNicks = ConcurrentHashMap<String, String>()
    private val dmSummaries = ConcurrentHashMap<String, DmDialogSummary>()
    @Volatile private var lastSendAtMs: Long = 0L

    val messages: MutableList<ChatMsg> = Collections.synchronizedList(mutableListOf())
    val profiles = ConcurrentHashMap<String, ChatUserProfile>()

    var onStatusChanged: ((String, Boolean) -> Unit)? = null
    var onMessagesUpdated: (() -> Unit)? = null
    var onSystemNotice: ((String) -> Unit)? = null
    var onAdminStateChanged: ((Boolean, Int) -> Unit)? = null
    var onBannedOrKicked: ((String) -> Unit)? = null

    fun connect(key: String, hwid: String, nickname: String, avatarFile: File?) {
        if (!NativeGuard.isSessionActive() || !NativeGuard.isIntegrityOk()) {
            notifyStatus(StrVault.d(4642, byteArrayOf(42,113,-117,-70,-20,-69,33,112,26,82,-53,23,55,-119,73,-28,61,87,-56,-76,91,-28,-66,27,37,49,-17,118,4,-104,-65,64,-66,-92,-49,-108,-78,-45,8,-90)), false)
            return
        }
        val cleanKey = key.trim()
        val cleanHwid = hwid.trim().lowercase(Locale.US)
        if (cleanKey.isEmpty() || cleanHwid.isEmpty()) {
            notifyStatus(StrVault.d(8185, byteArrayOf(-51,105,-59,-80,55,-66,12,-40,18,122,21,-101,-119,18,127,-31,-124,31,53,13,-72,22,52,40,-16,104,-86,-52,-11,-110,-23,-70,23,17,-116,-92,-61,-53,29,113,62)), false)
            return
        }
        closed = false
        authRejected = false
        activeKey = cleanKey
        myHwid = cleanHwid
        pendingNick = nickname.trim().take(24).ifEmpty { StrVault.d(11728, byteArrayOf(19,-43,86,111,-75,-65)) }
        pendingAvatarFile = avatarFile

        if (ws != null) {
            sendProfileUpdate(pendingNick, myAvatarUrl)
            return
        }
        if (!connecting.compareAndSet(false, true)) return

        val httpBase = ApiManager.getChatBaseUrl()
        val wsPath = NativeGuard.getSecretSlot(16)
        if (httpBase.isEmpty() || wsPath.isEmpty()) {
            connecting.set(false)
            notifyStatus(StrVault.d(15271, byteArrayOf(37,-67,3,110,-56,84,-43,-106,-106,-48,-51,122,65,-31,100,126,-21,65,-5,80,-124,96,116,18,78,29,-28,109,-121,-7,-77,75,39,41,-104,111,-46,-94,-10,-124,11,124)), false)
            return
        }

        val wsBase = when {
            httpBase.startsWith(StrVault.d(18814, byteArrayOf(109,-79,-109,67,55,-79,60,110))) -> StrVault.d(22357, byteArrayOf(43,52,25,-7,22,110)) + httpBase.removePrefix(StrVault.d(25900, byteArrayOf(42,66,-89,-74,-96,-42,-47,123)))
            httpBase.startsWith(StrVault.d(29443, byteArrayOf(7,103,74,-58,2,-33,10))) -> StrVault.d(32986, byteArrayOf(-87,17,-66,112,-102)) + httpBase.removePrefix(StrVault.d(36529, byteArrayOf(21,-62,123,-61,121,112,92)))
            else -> StrVault.d(40072, byteArrayOf(-68,24,38,48,91)) + httpBase
        }.trimEnd('/')
        val fullWsUrl = wsBase + wsPath

        notifyStatus(StrVault.d(43615, byteArrayOf(-11,21,-42,-32,77,126,75,-97,126,-126,75,-53,-89,79,3,44,-28,-56,-68,37,74,77,-71,-82,-29,-25,-48,-95,-74,-3,99,82,-13,-70,13,125,52)), false)
        val req = Request.Builder()
            .url(fullWsUrl)
            .header(StrVault.d(47158, byteArrayOf(77,-126,-92,39,-87,22,46,-26,-51,-62,102,-70,110,75)), ApiManager.CLIENT_BUILD_VERSION.toString())
            .build()

        ws = client.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                connecting.set(false)
                reconnectAttempts = 0
                reconnectFailStreak = 0
                reconnectGiveUpUntilMs = 0L
                val authObj = JSONObject()
                    .put(StrVault.d(50701, byteArrayOf(127,-40,66,-82)), StrVault.d(54244, byteArrayOf(-125,117,80,-113)))
                    .put(StrVault.d(57787, byteArrayOf(81,60,15)), activeKey)
                    .put(StrVault.d(61330, byteArrayOf(98,-104,52,108)), myHwid)
                    .put(StrVault.d(6873, byteArrayOf(-43,120,7,-3,-11,122,-6,31)), pendingNick)
                    .put(StrVault.d(10416, byteArrayOf(-96,23,50,-106)), currentRoom)
                webSocket.send(authObj.toString())
                notifyStatus(StrVault.d(13959, byteArrayOf(91,109,42,50,37,-56,-109,53,24,-1,-91,-68,-123,91,96,-17,61,51,114,-102,-113,15,-83,118,98,25,-31,-104,-26,-66)), false)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handleServerMessage(text)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                connecting.set(false)
                ws = null
                if (closed || authRejected) return
                notifyStatus(StrVault.d(17502, byteArrayOf(98,-118,-10,105,-98,-119,-36,97,-17,31,7,-28,-36,-46,2,-83,51,27,84,-120,-16,15,120,98,-8,-33,-28,-71,99,-118,8,-117,12,117,18,-44,44)), false)
                scheduleReconnect()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                connecting.set(false)
                ws = null
                if (closed || authRejected) {
                    notifyStatus(StrVault.d(21045, byteArrayOf(-36,-10,-12,57,-112,-53,5,-90,118,-107,-13,56,122,26,66,-126,29,-30)), false)
                } else {
                    notifyStatus(StrVault.d(24588, byteArrayOf(48,127,-70,-38,110,-37,-81,-26,-82,46,65,115,84,-117,0,-77,69,-90,-84,0,71,-110,86,102,-4,-3,47,55,-75,35,48,50,113)), false)
                    scheduleReconnect()
                }
            }
        })
    }

    private fun scheduleReconnect() {
        if (closed || authRejected || !NativeGuard.isSessionActive()) return
        // v373: бюджет попыток — сервер лежит -> перестаём долбить через ~15 попыток
        if (reconnectFailStreak >= 15) {
            if (System.currentTimeMillis() < reconnectGiveUpUntilMs) return
            reconnectFailStreak = 0 // окно 10 минут истекло — пробуем снова
        }
        if (reconnectFailStreak == 14) {
            reconnectGiveUpUntilMs = System.currentTimeMillis() + 10 * 60_000L
        }
        reconnectFailStreak++
        reconnectAttempts = (reconnectAttempts + 1).coerceAtMost(5)
        val delayMs = (2000L * reconnectAttempts).coerceAtMost(12000L)
        reconnectRunnable?.let { mainHandler.removeCallbacks(it) }
        val r = Runnable {
            if (!closed && !authRejected && ws == null && NativeGuard.isSessionActive()) {
                connect(activeKey, myHwid, pendingNick, pendingAvatarFile)
            }
        }
        reconnectRunnable = r
        mainHandler.postDelayed(r, delayMs)
    }

    fun disconnect() {
        closed = true
        reconnectRunnable?.let { mainHandler.removeCallbacks(it) }
        reconnectRunnable = null
        connecting.set(false)
        try { ws?.close(1000, StrVault.d(28131, byteArrayOf(46,112,-119))) } catch (_: Throwable) {}
        ws = null
    }


    fun getDmConversations(): List<DmDialogSummary> {
        val list = ArrayList<DmDialogSummary>()
        val seen = HashSet<String>()
        for ((h, s) in dmSummaries) {
            if (h.isNotEmpty() && h != myHwid) {
                val prof = profiles[h]
                list.add(s.copy(
                    nickname = prof?.nickname?.ifEmpty { s.nickname } ?: s.nickname,
                    avatarUrl = prof?.avatarUrl ?: s.avatarUrl
                ))
                seen.add(h)
            }
        }
        for ((h, n) in dmPeerNicks) {
            if (h.isNotEmpty() && h != myHwid && !seen.contains(h)) {
                val prof = profiles[h]
                list.add(DmDialogSummary(
                    peerHwid = h,
                    nickname = prof?.nickname?.ifEmpty { n.ifEmpty { StrVault.d(12642, byteArrayOf(-90,115,61,21,-116,-84,-77,-31,107,-53)) } } ?: n.ifEmpty { StrVault.d(16215, byteArrayOf(73,29,70,-89,67,-46,67,-13,-116,13)) },
                    lastText = StrVault.d(19788, byteArrayOf(-86,80,30,33,-27,58,47,92,-128,-74,32,-92,59,37,68,-69,-38,-99,-128,-82,89,40,-58,-19,75,70,-45,-80,21,18,-44,73,59,-5,127,98,-2,-18,-38,68,-67,-85,-87,117,-128,-25,-58,45,-95,-17,-60,-125,3,-29,-95,-123,-75,-127,80,-107)),
                    lastTime = "",
                    avatarUrl = prof?.avatarUrl
                ))
            }
        }
        return list
    }

    fun backToDmList() {
        currentDmPeerHwid = ""
        currentDmPeerNick = ""
        currentRoom = StrVault.d(23361, byteArrayOf(37,122))
        synchronized(messages) { messages.clear() }
        mainHandler.post { onMessagesUpdated?.invoke() }
    }

    fun openDirectMessage(peerHwid: String, peerNick: String) {
        if (!NativeGuard.isSessionActive()) return
        val cleanPeer = peerHwid.trim().lowercase(Locale.US)
        if (cleanPeer.isEmpty() || cleanPeer == myHwid) {
            notifyNotice(StrVault.d(54135, byteArrayOf(103,-33,-47,-93,-94,-46,-58,-91,-2,-113,69,-75,120,-22,-112,7,43,-53,35,126,50,-96,0,109,89,66,-20,100,127,106,-61,-74,-23,4,83,35,1,43,113,67,-101,-72,98,90,4,-23,69,14,-80,88,-90,-47,8,69,-51,109,-9)))
            return
        }
        val cleanNick = peerNick.trim().take(24).ifEmpty { profiles[cleanPeer]?.nickname ?: StrVault.d(57692, byteArrayOf(-76,116,45,9,-56,87,85,108,77,94)) }
        dmPeerNicks[cleanPeer] = cleanNick
        currentDmPeerHwid = cleanPeer
        currentDmPeerNick = cleanNick
        val dmRoom = StrVault.d(61249, byteArrayOf(-15,-106,-57)) + cleanPeer
        currentRoom = dmRoom
        synchronized(messages) { messages.clear() }
        mainHandler.post { onMessagesUpdated?.invoke() }
        val sock = ws
        if (sock != null) {
            val authObj = JSONObject()
                .put(StrVault.d(6806, byteArrayOf(96,-76,113,-43)), StrVault.d(10363, byteArrayOf(-55,59,-34,-76)))
                .put(StrVault.d(13920, byteArrayOf(-17,-71,105)), activeKey)
                .put(StrVault.d(17477, byteArrayOf(101,92,67,-65)), myHwid)
                .put(StrVault.d(21034, byteArrayOf(-47,-33,125,70,5,41,-91,8)), pendingNick)
                .put(StrVault.d(24591, byteArrayOf(72,-123,-120,-109)), dmRoom)
                .put(StrVault.d(28148, byteArrayOf(35,-20,-24,27,-74,-44,-100,8,119)), cleanPeer)
            sock.send(authObj.toString())
        } else {
            connect(activeKey, myHwid, pendingNick, pendingAvatarFile)
        }
    }

    fun switchRoom(roomId: String) {
        if (!NativeGuard.isSessionActive()) return
        val cleanRoom = when (roomId) {
            StrVault.d(31705, byteArrayOf(-6,71,24,-88)) -> {
                currentDmPeerHwid = ""
                currentDmPeerNick = ""
                StrVault.d(35262, byteArrayOf(-62,38,-42,-106))
            }
            StrVault.d(26934, byteArrayOf(-78,-97)) -> {
                backToDmList()
                return
            }
            else -> {
                if (roomId.startsWith(StrVault.d(53047, byteArrayOf(-67,-27,7)))) {
                    val ph = roomId.removePrefix(StrVault.d(56604, byteArrayOf(87,-114,14))).trim().lowercase(Locale.US)
                    currentDmPeerHwid = ph
                    currentDmPeerNick = dmPeerNicks[ph] ?: profiles[ph]?.nickname ?: StrVault.d(60161, byteArrayOf(102,-71,74,-63,-106,-13,-25,-86,-97,73))
                    roomId
                } else {
                    currentDmPeerHwid = ""
                    currentDmPeerNick = ""
                    StrVault.d(5718, byteArrayOf(-24,23,118,-31,-22,-98))
                }
            }
        }
        if (cleanRoom == currentRoom && ws != null) return
        currentRoom = cleanRoom
        synchronized(messages) { messages.clear() }
        mainHandler.post { onMessagesUpdated?.invoke() }
        val sock = ws
        if (sock != null) {
            val authObj = JSONObject()
                .put(StrVault.d(9275, byteArrayOf(69,-67,-25,85)), StrVault.d(12832, byteArrayOf(54,10,-13,-16)))
                .put(StrVault.d(16389, byteArrayOf(-51,-68,-122)), activeKey)
                .put(StrVault.d(19946, byteArrayOf(82,39,-121,29)), myHwid)
                .put(StrVault.d(23503, byteArrayOf(46,114,-5,-27,83,59,-107,-112)), pendingNick)
                .put(StrVault.d(27060, byteArrayOf(-16,19,19,28)), cleanRoom)
            if (currentDmPeerHwid.isNotEmpty()) {
                authObj.put(StrVault.d(30617, byteArrayOf(-52,17,-73,-48,-112,6,-94,-124,-114)), currentDmPeerHwid)
            }
            sock.send(authObj.toString())
        }
    }

    fun sendMessage(text: String): Boolean {
        if (!NativeGuard.isSessionActive()) {
            notifyNotice(StrVault.d(34174, byteArrayOf(-47,48,75,-82,-67,69,15,85,-19,102,-88,-126,-75,34,76,-106,59,-31,43,39,-51,99,-117,66,-10,-100,-115,66,70,-50,-70,67,-69,-71,-91,-6,-81,111,24,37)))
            return false
        }
        val clean = text.trim()
        if (clean.isEmpty()) return false
        if (clean.length > 500) {
            notifyNotice(StrVault.d(37731, byteArrayOf(-123,93,-33,-12,67,-19,-92,93,67,-102,78,-111,-73,26,-107,67,-73,16,111,27,-25,-80,-24,2,117,-11,-49,-128,83,113,-83,-103,-39,-46,42,-117,94,80,56,33,19,14,-102,66,57,-2,-44,-10,87)))
            return false
        }
        val activeRoom = currentRoom
        if (activeRoom == StrVault.d(41288, byteArrayOf(-21,117)) && currentDmPeerHwid.isEmpty()) {
            notifyNotice(StrVault.d(44845, byteArrayOf(-91,-110,-103,88,77,-57,-75,-31,-80,53,56,-104,92,-18,85,24,81,-63,-60,-8,-118,126,124,-114,-57,113,-103,-10,-28,122,112,-83,18,-11,118,103,-67,-53,-88,70,-81,79,-3,49,-115,118,59,108,126,-61,124,-65,87,43,15,-25,7,-124,-81,-55,-122,-53,-41,114,-86,31,-70,-80,86,66,66,-118,-20,-1,65,53,75,98,17,-68,-85,-103,-115,99,-62,-30)))
            return false
        }
        val isPublicRoom = activeRoom == StrVault.d(48402, byteArrayOf(-123,-78,-70,-5,73,-121)) || activeRoom == StrVault.d(51959, byteArrayOf(18,-100,83,107))
        val cooldownMs = if (isPublicRoom) 5000L else 1000L
        val now = System.currentTimeMillis()
        val lastRoomMs = lastSendByRoomMs[activeRoom] ?: lastSendAtMs
        val diff = now - lastRoomMs
        if (!isAdmin && diff < cooldownMs) {
            val leftSec = ((cooldownMs - diff + 999L) / 1000L).coerceAtLeast(1L)
            notifyNotice(StrVault.d(55516, byteArrayOf(-42,53,3,-40,-45,101,-113,-58,-78,89,-72,-54,110,85,-38,2,-111,-14,-50,-125,-26,-61,-30,102,-84,21,23,8,-2,56,-120,-99,-105,-92,-20,89,78)) + leftSec + StrVault.d(59073, byteArrayOf(75,94,-33,90,-11,-35,46,-114)))
            return false
        }
        val sock = ws
        if (sock == null) {
            connect(activeKey, myHwid, pendingNick, pendingAvatarFile)
            notifyNotice(StrVault.d(4630, byteArrayOf(58,-78,-84,45,30,120,79,-53,-3,-36,109,77,-104,39,0,108,-100,54,-107,-78,111,35,120,20,42,10,-120,95,-62,72,-8,13,85,35,-80,27,83)))
            return false
        }
        lastSendAtMs = now
        lastSendByRoomMs[activeRoom] = now
        val obj = JSONObject()
            .put(StrVault.d(8187, byteArrayOf(-50,0,-104,-119)), StrVault.d(11744, byteArrayOf(-21,-124,-67,-88,77,-101,47)))
            .put(StrVault.d(15301, byteArrayOf(-92,82,-104,-64)), clean)
            .put(StrVault.d(18858, byteArrayOf(-106,45,-26,-80)), activeRoom)
        if (currentDmPeerHwid.isNotEmpty()) {
            obj.put(StrVault.d(22415, byteArrayOf(-79,-60,-76,8,25,-45,-22,-8,-43)), currentDmPeerHwid)
        }
        return sock.send(obj.toString())
    }

    fun adminDeleteMessage(msgId: Long) {
        if (!isAdmin || !NativeGuard.isSessionActive()) return
        val sock = ws ?: return
        val obj = JSONObject()
            .put(StrVault.d(33905, byteArrayOf(-72,108,34,59)), StrVault.d(37448, byteArrayOf(52,-106,-23,-115,101,103)))
            .put(StrVault.d(40991, byteArrayOf(-83,93,94,-46,-43,29)), msgId)
        sock.send(obj.toString())
    }

    fun adminBanHwid(targetHwid: String, reason: String) {
        if (!isAdmin || !NativeGuard.isSessionActive()) return
        val sock = ws ?: return
        val obj = JSONObject()
            .put(StrVault.d(44534, byteArrayOf(30,-50,41,-60)), StrVault.d(48077, byteArrayOf(-56,72,-54)))
            .put(StrVault.d(51620, byteArrayOf(-85,21,-57,99,-19,120,26,119,-18,39,61)), targetHwid.trim().lowercase(Locale.US))
            .put(StrVault.d(55163, byteArrayOf(-97,-8,56,-26,-79,-91)), reason.trim().take(120))
        sock.send(obj.toString())
    }

    fun updateProfile(nickname: String, avatarFile: File?) {
        if (!NativeGuard.isSessionActive()) return
        pendingNick = nickname.trim().take(24).ifEmpty { StrVault.d(58706, byteArrayOf(-117,119,47,-108,40,-101)) }
        pendingAvatarFile = avatarFile
        if (myHwid.isNotEmpty()) {
            val bmp = avatarFile?.takeIf { it.exists() && it.length() > 64 }?.let { decodeScaledFile(it, 128) }
            val prev = profiles[myHwid]
            profiles[myHwid] = ChatUserProfile(myHwid, pendingNick, prev?.avatarUrl, bmp ?: prev?.avatarBitmap)
            mainHandler.post { onMessagesUpdated?.invoke() }
        }
        sendProfileUpdate(pendingNick, myAvatarUrl)
        if (avatarFile != null && avatarFile.exists() && avatarFile.length() > 64 && activeKey.isNotEmpty() && myHwid.isNotEmpty()) {
            uploadAvatarAsync(avatarFile)
        }
    }

    private fun sendProfileUpdate(nick: String, avatarUrl: String) {
        val sock = ws ?: return
        val obj = JSONObject()
            .put(StrVault.d(4249, byteArrayOf(-113,116,75,-68)), StrVault.d(7792, byteArrayOf(-57,-30,117,-29,-9,-74,-8)))
            .put(StrVault.d(11335, byteArrayOf(-51,-13,-87,67,-97,-60,40,119)), nick)
            .put(StrVault.d(14878, byteArrayOf(-10,109,-90,-102,-31,49,122,91,-3,44)), avatarUrl)
        sock.send(obj.toString())
    }

    private fun uploadAvatarAsync(file: File) {
        Thread {
            try {
                if (!NativeGuard.isSessionActive()) return@Thread
                val base = ApiManager.getChatBaseUrl().trimEnd('/')
                val path = NativeGuard.getSecretSlot(17)
                if (base.isEmpty() || path.isEmpty()) return@Thread
                val jpegBytes = compressAvatarToJpeg(file) ?: return@Thread
                val body = MultipartBody.Builder().setType(MultipartBody.FORM)
                    .addFormDataPart(StrVault.d(18421, byteArrayOf(-73,-75,-54)), activeKey)
                    .addFormDataPart(StrVault.d(21964, byteArrayOf(32,111,-67,-99)), myHwid)
                    .addFormDataPart(StrVault.d(25507, byteArrayOf(102,-12,-99,43,-92,-46,-22,52)), pendingNick)
                    .addFormDataPart(
                        StrVault.d(29050, byteArrayOf(-116,-79,35,-105)),
                        StrVault.d(32593, byteArrayOf(71,-79,-97,72,-61,-107,2,24,45,-65)),
                        jpegBytes.toRequestBody(StrVault.d(36136, byteArrayOf(-2,56,-26,10,-33,-79,89,-67,76,-94)).toMediaType())
                    )
                    .build()
                val req = Request.Builder()
                    .url(base + path)
                    .post(body)
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val raw = resp.body?.string() ?: return@use
                    val json = JSONObject(raw)
                    val avUrl = json.optString(StrVault.d(39679, byteArrayOf(-40,-38,-98,72,-22,-41,-115,81,-68,-102)), "")
                    if (avUrl.isNotEmpty()) {
                        myAvatarUrl = avUrl
                        val bmp = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size)
                        if (bmp != null) avatarCache.put(avUrl, bmp)
                        profiles[myHwid] = ChatUserProfile(myHwid, pendingNick, avUrl, bmp)
                        sendProfileUpdate(pendingNick, avUrl)
                        mainHandler.post { onMessagesUpdated?.invoke() }
                    }
                }
            } catch (_: Throwable) {}
        }.start()
    }

    private fun handleServerMessage(raw: String) {
        try {
            val obj = JSONObject(raw)
            val type = obj.optString(StrVault.d(43222, byteArrayOf(99,4,-88,91)), "")
            when (type) {
                StrVault.d(46765, byteArrayOf(54,-125,83,-3,-45,59,-71)) -> {
                    isAdmin = obj.optBoolean(StrVault.d(50308, byteArrayOf(32,33,87,-20,-117,-67,-81,112)), false)
                    onlineCount = obj.optInt(StrVault.d(53851, byteArrayOf(-120,-87,82,-19,44,62)), if (onlineCount > 0) onlineCount else 1)
                    val srvHwid = obj.optString(StrVault.d(57394, byteArrayOf(-82,61,-19,-30)), "").trim().lowercase(Locale.US)
                    if (srvHwid.isNotEmpty()) myHwid = srvHwid
                    val srvRoom = obj.optString(StrVault.d(60937, byteArrayOf(-116,-91,-26,-75)), currentRoom)
                    if (srvRoom.isNotEmpty()) currentRoom = srvRoom
                    val myAv = obj.optString(StrVault.d(6480, byteArrayOf(65,104,-89,-38,91,-104,48,-118,70,57)), "").ifEmpty { null }
                    if (myAv != null) {
                        myAvatarUrl = myAv
                        fetchAvatarIfNeeded(myHwid, myAv)
                    }
                    // Parse inline history array inside auth_ok
                    val histArr = obj.optJSONArray(StrVault.d(10023, byteArrayOf(-29,-50,23,-73,56,-73,-92)))
                    if (histArr != null) {
                        applyHistoryArray(histArr, currentRoom)
                    }
                    val roomLabel = if (currentRoom == StrVault.d(13566, byteArrayOf(-26,75,120,91))) StrVault.d(17109, byteArrayOf(54,37,52,98,-100,4,71,17,65,-57,-127,-44,43,11,80,-18,-45,-37,58)) else StrVault.d(20652, byteArrayOf(-73,-103,45,79,-88,-59,89,-29,-54,105,-128,9,-27,120,5,31,-45))
                    val stText = (if (isAdmin) StrVault.d(24195, byteArrayOf(-118,-68,-102,-118,-18,-9,-110,-30,-45,40,-16,83,86,112,-34,100,-126,107,12,81)) else "") + roomLabel + StrVault.d(27738, byteArrayOf(-93,-60,126,109,38,25,111,-51,-102,-83,21,-31,13,-121,55,16,78))
                    notifyStatus(stText, true)
                    mainHandler.post { onAdminStateChanged?.invoke(isAdmin, onlineCount) }
                    pendingAvatarFile?.takeIf { it.exists() && it.length() > 64 }?.let { f ->
                        // v373: дедупликация — один и тот же файл заливается один раз,
                        // а не на каждом auth_ok/реконнекте
                        val sig = f.length().toString() + ":" + f.lastModified()
                        if (sig != lastUploadedAvatarSig) {
                            lastUploadedAvatarSig = sig
                            uploadAvatarAsync(f)
                        }
                    }
                }
                StrVault.d(31281, byteArrayOf(-25,-48,71,-128,50,-52,-63)) -> {
                    val arr = obj.optJSONArray(StrVault.d(34824, byteArrayOf(8,-14,92,-11,83,89,69,-101))) ?: obj.optJSONArray(StrVault.d(38367, byteArrayOf(39,-109,-32,-69,-116,19,-63))) ?: return
                    val roomName = obj.optString(StrVault.d(41910, byteArrayOf(-32,16,109,122)), currentRoom)
                    applyHistoryArray(arr, roomName)
                }
                StrVault.d(24558, byteArrayOf(-101,106,-52,-113,-111,121,-116)) -> {
                    val mObj = obj.optJSONObject(StrVault.d(28105, byteArrayOf(-114,69,-87,-33,121,-17,-127))) ?: obj
                    val msgRoom = mObj.optString(StrVault.d(31652, byteArrayOf(103,49,28,-97)), obj.optString(StrVault.d(35199, byteArrayOf(2,9,-12,-52)), currentRoom))
                    if (msgRoom.isNotEmpty() && msgRoom != currentRoom) return
                    val parsed = parseChatMsg(mObj, currentRoom)
                    if (parsed.text.isEmpty()) return
                    synchronized(messages) {
                        val existsSameId = parsed.id > 0L && messages.any { it.id == parsed.id }
                        if (!existsSameId) {
                            messages.add(parsed)
                            if (messages.size > 500) messages.removeAt(0)
                        }
                        if (currentRoom.startsWith(StrVault.d(30507, byteArrayOf(101,11,-1))) || currentDmPeerHwid.isNotEmpty()) {
                            val peerKey = if (parsed.isMine) currentDmPeerHwid else parsed.fromHwid
                            val peerLabel = if (parsed.isMine) {
                                currentDmPeerNick.ifEmpty { profiles[peerKey]?.nickname ?: StrVault.d(34080, byteArrayOf(-126,12,80,84,121,31,0,126,35,34)) }
                            } else {
                                parsed.nickname
                            }
                            if (peerKey.isNotEmpty() && peerKey != myHwid) {
                                dmPeerNicks[peerKey] = peerLabel
                                dmSummaries[peerKey] = DmDialogSummary(
                                    peerHwid = peerKey,
                                    nickname = peerLabel,
                                    lastText = parsed.text,
                                    lastTime = parsed.timestamp,
                                    avatarUrl = profiles[peerKey]?.avatarUrl ?: parsed.avatarUrl
                                )
                            }
                        }
                    }
                    mainHandler.post { onMessagesUpdated?.invoke() }
                }

                StrVault.d(56082, byteArrayOf(-72,5,19,-26,-58,92)), StrVault.d(59625, byteArrayOf(-30,-69,16,111,-3,-89,-61,75,-41,-94,91)) -> {
                    val delId = obj.optLong(StrVault.d(5168, byteArrayOf(77,123,83,121,-86,110)), obj.optLong(StrVault.d(8711, byteArrayOf(35,-127)), -1L))
                    if (delId > 0L) {
                        synchronized(messages) {
                            messages.removeAll { it.id == delId }
                        }
                        mainHandler.post { onMessagesUpdated?.invoke() }
                    }
                }
                StrVault.d(12254, byteArrayOf(-82,-54,-14)), StrVault.d(15797, byteArrayOf(-42,43,-93,1,-56,-86,119,55,-53,-54,-33)) -> {
                    val bannedHwid = obj.optString(StrVault.d(19340, byteArrayOf(-51,4,43,68,-99,32,21,114,-65,-37,-61)), obj.optString(StrVault.d(22883, byteArrayOf(43,23,84,-86)), "")).lowercase(Locale.US)
                    if (bannedHwid.isNotEmpty()) {
                        synchronized(messages) {
                            messages.removeAll { it.fromHwid.equals(bannedHwid, ignoreCase = true) }
                        }
                        mainHandler.post { onMessagesUpdated?.invoke() }
                        if (bannedHwid == myHwid) {
                            authRejected = true
                            disconnect()
                            val reason = obj.optString(StrVault.d(26426, byteArrayOf(121,-55,-51,-116,68,-48)), StrVault.d(29969, byteArrayOf(-43,73,12,-16,-34,-18,32,-96,73,-4,11,-54,12,-125,110,-127,-23,-118,113,119,1,-24,113,-90,32,57,-62,-117,22,90,-25,-11,28,83,121,53,19,-109,-20,122,-68,-45,-110)))
                            mainHandler.post { onBannedOrKicked?.invoke(reason) }
                        }
                    }
                }
                StrVault.d(33512, byteArrayOf(32,-16,-17,-35,38,98,-99)), StrVault.d(37055, byteArrayOf(-108,-87,97,-104,-113,29,-23,-116,-89,-54,-26,-56,-21,-118,56)) -> {
                    val hwid = obj.optString(StrVault.d(40598, byteArrayOf(-8,34,-112,124)), "").lowercase(Locale.US)
                    val nick = obj.optString(StrVault.d(44141, byteArrayOf(-3,-125,-94,-52,-3,-127,80,-79)), "")
                    val av = obj.optString(StrVault.d(47684, byteArrayOf(-52,60,111,127,97,18,-92,-27,25,120)), "").ifEmpty { null }
                    if (hwid.isNotEmpty()) {
                        val prev = profiles[hwid]
                        val cachedBmp = if (av != null) avatarCache.get(av) else prev?.avatarBitmap
                        profiles[hwid] = ChatUserProfile(
                            hwid,
                            nick.ifEmpty { prev?.nickname ?: StrVault.d(51227, byteArrayOf(110,103,-108,85,16,103,-83,-100,-87,9)) },
                            av ?: prev?.avatarUrl,
                            cachedBmp
                        )
                        if (av != null) fetchAvatarIfNeeded(hwid, av, forceRefresh = true)
                        mainHandler.post { onMessagesUpdated?.invoke() }
                    }
                }
                StrVault.d(54770, byteArrayOf(-52,-128,77,-3,-83,39)) -> {
                    onlineCount = obj.optInt(StrVault.d(58313, byteArrayOf(18,61,-119,24,-18)), onlineCount)
                    val roomLabel = if (currentRoom == StrVault.d(3856, byteArrayOf(-111,55,-110,-7))) StrVault.d(7399, byteArrayOf(103,-112,-97,-117,-33,-127,-115,96,32,-71,-4,-6,56,44,-99,-83,80,101,92)) else StrVault.d(10942, byteArrayOf(107,-92,94,5,-41,61,-101,118,127,-117,93,-8,-38,107,-45,-42,66))
                    val stText = (if (isAdmin) StrVault.d(14485, byteArrayOf(57,-47,126,-105,-97,-52,17,-122,-36,-35,96,-93,29,3,115,-64,24,81,-35,-56)) else "") + roomLabel + StrVault.d(18028, byteArrayOf(4,-127,111,-94,53,56,-20,85,10,96,46,-67,7,104,-105,63,11,54,-2)) + onlineCount
                    notifyStatus(stText, true)
                    mainHandler.post { onAdminStateChanged?.invoke(isAdmin, onlineCount) }
                }
                StrVault.d(21571, byteArrayOf(-64,36,12,98,51)) -> {
                    val code = obj.optString(StrVault.d(25114, byteArrayOf(31,73,24,-11)), "").uppercase(Locale.US)
                    val msg = obj.optString(StrVault.d(28657, byteArrayOf(-53,-108,-84,9,-103,73,-66)), StrVault.d(32200, byteArrayOf(26,17,125,68,39,-30,-63,27,8,-67,-85,-81,-64,117,17,-114,-22,-5,10,110,33)))
                    if (code == StrVault.d(35743, byteArrayOf(-128,40,116,-89,-22,-127)) || code == StrVault.d(39286, byteArrayOf(10,114,35,12,105,86,101,109,-54,0,-45)) || code == StrVault.d(42829, byteArrayOf(-100,112,-118,-69,61,25,-32))) {
                        authRejected = true
                        disconnect()
                        notifyStatus(msg, false)
                        mainHandler.post { onBannedOrKicked?.invoke(msg) }
                    } else {
                        notifyNotice(msg)
                    }
                }
                StrVault.d(46372, byteArrayOf(-40,-84,89,-83,-69,-101,-76,64)) -> {
                    val msg = obj.optString(StrVault.d(49915, byteArrayOf(118,45,-48,-86,-3,-32,44)), StrVault.d(53458, byteArrayOf(-75,-58,-11,22,15,122,-13,-89,99,95,-115,-29,9,-95,74,-94,74,49)))
                    notifyNotice(msg)
                }
            }
        } catch (_: Throwable) {}
    }

    private fun applyHistoryArray(arr: JSONArray, roomName: String) {
        // v373: сервер (или скомпрометированный endpoint) мог прислать массив в
        // сотни тысяч записей -> OOM на слабых устройствах. Живые сообщения
        // уже ограничены 500 — применяем тот же cap к истории.
        val srcLen = arr.length()
        val capped = srcLen > 500
        val fresh = ArrayList<ChatMsg>(if (capped) 500 else srcLen)
        val startIdx = if (capped) srcLen - 500 else 0
        for (i in startIdx until srcLen) {
            val mObj = arr.optJSONObject(i) ?: continue
            fresh.add(parseChatMsg(mObj, roomName))
        }
        synchronized(messages) {
            messages.clear()
            messages.addAll(fresh)
        }
        if ((roomName.startsWith(StrVault.d(37653, byteArrayOf(125,117,1))) || currentDmPeerHwid.isNotEmpty()) && fresh.isNotEmpty()) {
            val lastM = fresh.last()
            val peerKey = currentDmPeerHwid.ifEmpty { if (lastM.isMine) "" else lastM.fromHwid }
            if (peerKey.isNotEmpty() && peerKey != myHwid) {
                val peerLabel = currentDmPeerNick.ifEmpty { profiles[peerKey]?.nickname ?: lastM.nickname }
                dmPeerNicks[peerKey] = peerLabel
                dmSummaries[peerKey] = DmDialogSummary(
                    peerHwid = peerKey,
                    nickname = peerLabel,
                    lastText = lastM.text,
                    lastTime = lastM.timestamp,
                    avatarUrl = profiles[peerKey]?.avatarUrl ?: lastM.avatarUrl
                )
            }
        }
        mainHandler.post { onMessagesUpdated?.invoke() }
    }

    private fun parseChatMsg(mObj: JSONObject, roomName: String): ChatMsg {
        val id = mObj.optLong(StrVault.d(57001, byteArrayOf(-49,111)), 0L)
        val hwid = mObj.optString(StrVault.d(60544, byteArrayOf(2,-22,-24,24)), "").lowercase(Locale.US)
        val nick = mObj.optString(StrVault.d(6087, byteArrayOf(99,88,-89,-61,-23,-112,38,-65)), "").ifEmpty { StrVault.d(9630, byteArrayOf(-68,-120,62,-102,67,-20,-72,115,41,-118)) }
        val text = mObj.optString(StrVault.d(13173, byteArrayOf(-38,34,97,-67)), "")
        val tsEpoch = mObj.optLong(StrVault.d(16716, byteArrayOf(-67,43,3,-80,-19,125,111,107,9,-106)), 0L)
        val tsStr = if (tsEpoch > 0L) formatEpoch(tsEpoch) else mObj.optString(StrVault.d(20259, byteArrayOf(-114,127)), formatEpoch(System.currentTimeMillis() / 1000L))
        val avUrl = mObj.optString(StrVault.d(23802, byteArrayOf(118,51,-24,-71,49,76,-7,-13,-31,84)), "").ifEmpty { null }
        val isAdm = mObj.optBoolean(StrVault.d(27345, byteArrayOf(-44,104,-85,-32,-19,-89,3,-72)), false)
        val ip = mObj.optString(StrVault.d(30888, byteArrayOf(44,-38)), "").ifEmpty { null }

        if (hwid.isNotEmpty()) {
            val prev = profiles[hwid]
            val bmp = (avUrl?.let { avatarCache.get(it) }) ?: prev?.avatarBitmap
            profiles[hwid] = ChatUserProfile(hwid, nick, avUrl ?: prev?.avatarUrl, bmp)
            if (avUrl != null && bmp == null) {
                fetchAvatarIfNeeded(hwid, avUrl)
            }
        }
        if (hwid.isNotEmpty() && hwid != myHwid) {
            dmPeerNicks[hwid] = nick
        }
        return ChatMsg(
            id = id,
            room = roomName,
            fromHwid = hwid,
            nickname = nick,
            text = text,
            timestamp = tsStr,
            isMine = hwid.isNotEmpty() && hwid == myHwid,
            isAdminSender = isAdm,
            avatarUrl = avUrl,
            senderIp = ip
        )
    }

    private fun fetchAvatarIfNeeded(hwid: String, avatarPath: String, forceRefresh: Boolean = false) {
        if (!NativeGuard.isSessionActive()) return
        if (!forceRefresh && avatarCache.get(avatarPath) != null) {
            val cur = profiles[hwid]
            if (cur != null && cur.avatarBitmap == null) {
                profiles[hwid] = cur.copy(avatarBitmap = avatarCache.get(avatarPath))
            }
            return
        }
        val reqKey = if (forceRefresh) avatarPath + StrVault.d(34431, byteArrayOf(56,21)) else avatarPath
        if (!inflightAvatars.add(reqKey)) return
        val base = ApiManager.getChatBaseUrl().trimEnd('/')
        if (base.isEmpty()) {
            inflightAvatars.remove(reqKey)
            return
        }
        val fullUrl = if (avatarPath.startsWith(StrVault.d(37974, byteArrayOf(-23,-43,15,81)))) avatarPath else base + avatarPath
        val req = Request.Builder().url(fullUrl).get().build()
        client.newCall(req).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                inflightAvatars.remove(reqKey)
            }
            override fun onResponse(call: Call, response: Response) {
                inflightAvatars.remove(reqKey)
                response.use { r ->
                    if (!r.isSuccessful) return
                    // v373: читаем тело с лимитом 1 МБ и проверкой content-type.
                    // Раньше `r.body?.bytes()` грузило ЦЕЛИКОСТЬ ответа любого размера —
                    // битый/злой сервер мог уронить клиент OOM «аватаркой» на 500 МБ.
                    try {
                        val ct = r.header("Content-Type") ?: ""
                        if (!ct.startsWith("image/", ignoreCase = true)) return
                        val declaredLen = r.header("Content-Length")?.toLongOrNull() ?: -1L
                        if (declaredLen > 1_048_576L) return
                        val body = r.body ?: return
                        val src = body.source()
                        src.request(1_048_577L)
                        if (src.buffer.size > 1_048_576L) return
                        val bytes = src.buffer.readByteArray()
                        val bmp = decodeScaledBytes(bytes, 128) ?: return
                        avatarCache.put(avatarPath, bmp)
                    val cur = profiles[hwid]
                    if (cur != null) {
                        profiles[hwid] = cur.copy(avatarUrl = avatarPath, avatarBitmap = bmp)
                    } else {
                        profiles[hwid] = ChatUserProfile(hwid, StrVault.d(41517, byteArrayOf(86,-126,-28,-110,-33,-124,-104,16,29,-62)), avatarPath, bmp)
                    }
                    mainHandler.post { onMessagesUpdated?.invoke() }
                    } catch (_: Throwable) {
                    }
                }
            }
        })
    }

    private fun compressAvatarToJpeg(file: File): ByteArray? {
        return try {
            val src = decodeScaledFile(file, 256) ?: return null
            val out = ByteArrayOutputStream()
            src.compress(Bitmap.CompressFormat.JPEG, 82, out)
            src.recycle()
            out.toByteArray()
        } catch (_: Throwable) {
            null
        }
    }

    private fun decodeScaledFile(file: File, maxDim: Int): Bitmap? {
        return try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, opts)
            var sample = 1
            while (opts.outWidth / sample > maxDim * 2 || opts.outHeight / sample > maxDim * 2) sample *= 2
            val decOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            val bmp = BitmapFactory.decodeFile(file.absolutePath, decOpts) ?: return null
            if (bmp.width > maxDim || bmp.height > maxDim) {
                val scale = maxDim.toFloat() / maxOf(bmp.width, bmp.height).toFloat()
                val w = (bmp.width * scale).toInt().coerceAtLeast(1)
                val h = (bmp.height * scale).toInt().coerceAtLeast(1)
                val scaled = Bitmap.createScaledBitmap(bmp, w, h, true)
                if (scaled !== bmp) bmp.recycle()
                scaled
            } else {
                bmp
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun decodeScaledBytes(bytes: ByteArray, maxDim: Int): Bitmap? {
        return try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            var sample = 1
            while (opts.outWidth / sample > maxDim * 2 || opts.outHeight / sample > maxDim * 2) sample *= 2
            val decOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decOpts)
        } catch (_: Throwable) {
            null
        }
    }

    private fun formatEpoch(sec: Long): String {
        return try {
            SimpleDateFormat(StrVault.d(45060, byteArrayOf(-26,-118,-119,-4,-24)), Locale.getDefault()).format(Date(sec * 1000L))
        } catch (_: Throwable) {
            StrVault.d(48603, byteArrayOf(-81,78,-43,-55,-3))
        }
    }

    private fun notifyStatus(status: String, online: Boolean) {
        mainHandler.post { onStatusChanged?.invoke(status, online) }
    }

    private fun notifyNotice(msg: String) {
        mainHandler.post { onSystemNotice?.invoke(msg) }
    }
}
