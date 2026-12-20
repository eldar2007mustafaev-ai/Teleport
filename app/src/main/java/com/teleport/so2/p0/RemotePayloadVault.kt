package com.teleport.so2.p0

import android.content.Context
import android.util.Base64
import com.teleport.so2.p4.SafeDiagLogger
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipInputStream
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.math.abs

object RemotePayloadVault {

    private val exec = Executors.newSingleThreadExecutor { r ->
        Thread(r, "tp-pv").apply { isDaemon = true }
    }
    private val syncing = AtomicBoolean(false)
    private val scriptMap = ConcurrentHashMap<String, List<String>>()
    @Volatile private var loadedSha: String = ""

    @JvmStatic
    fun getScriptLines(fileName: String): List<String> = scriptMap[fileName] ?: emptyList()

    @JvmStatic
    fun isLoaded(): Boolean = scriptMap.isNotEmpty()

    @JvmStatic
    fun syncAsync(ctx: Context?, key: String?, hwidCsv: String?) {
        if (ctx == null || key.isNullOrBlank() || hwidCsv.isNullOrBlank()) return
        if (!NativeGuard.isIntegrityOk() || !NativeGuard.isSessionActive()) return
        if (!syncing.compareAndSet(false, true)) return
        exec.execute {
            try {
                syncNow(key, hwidCsv)
            } catch (_: Throwable) {
            } finally {
                syncing.set(false)
            }
        }
    }

    private fun sha256Hex(data: ByteArray): String {
        val dig = MessageDigest.getInstance("SHA-256").digest(data)
        val sb = StringBuilder(64)
        for (b in dig) sb.append(String.format(Locale.US, "%02x", b.toInt() and 0xFF))
        return sb.toString()
    }

    private fun syncNow(key: String, hwidCsv: String) {
        val base = ApiManager.getPrimaryApiBase()
        if (base.isEmpty()) return
        val client = ApiManager.getHardenedClient()
        val jsonType = "application/json; charset=utf-8".toMediaType()

        // 1. Запрашиваем подписанный Ed25519 мета-ответ с одноразовым AES-ключом
        val metaReqJson = ApiManager.buildSignedPayloadRequestJson(key, hwidCsv)
        val sentNonce = JSONObject(metaReqJson).optString("nonce", "")
        val metaReq = Request.Builder()
            .url("$base/payload/meta")
            .post(metaReqJson.toRequestBody(jsonType))
            .header("X-Client-Nonce", sentNonce)
            .build()

        var aesKeyB64 = ""
        var plainSha = ""
        var encSha = ""
        client.newCall(metaReq).execute().use { resp ->
            if (!resp.isSuccessful) return
            val bodyStr = resp.body?.string() ?: return
            val obj = JSONObject(bodyStr)
            if (!"Ed25519".equals(obj.optString("sig_alg"), ignoreCase = true)) return
            val payloadB64 = obj.optString("sig_payload_b64")
            val sigB64 = obj.optString("sig")
            val pubB64 = NativeGuard.getSecretSlot(21).trim()
            if (payloadB64.isEmpty() || sigB64.isEmpty() || pubB64.isEmpty()) return

            val payloadBytes = Base64.decode(payloadB64, Base64.DEFAULT)
            val sigBytes = Base64.decode(sigB64, Base64.DEFAULT)
            val pubRaw = Base64.decode(pubB64, Base64.DEFAULT)
            if (!Ed25519Verifier.verify(pubRaw, payloadBytes, sigBytes)) return

            val claims = JSONObject(String(payloadBytes, StandardCharsets.UTF_8))
            if (!claims.optBoolean("ok", false) || claims.optBoolean("blocked", false)) return
            if (claims.optString("nonce") != sentNonce) return
            val nowSec = System.currentTimeMillis() / 1000L
            if (abs(nowSec - claims.optLong("ts", 0L)) > 300L) return

            aesKeyB64 = claims.optString("bundle_key_b64")
            plainSha = claims.optString("bundle_plain_sha256").lowercase(Locale.US)
            encSha = claims.optString("bundle_enc_sha256").lowercase(Locale.US)
        }
        if (aesKeyB64.isEmpty() || plainSha.length != 64) return
        if (plainSha == loadedSha && scriptMap.isNotEmpty()) return

        // 2. Скачиваем зашифрованный bundle.enc с новым nonce
        val dlReqJson = ApiManager.buildSignedPayloadRequestJson(key, hwidCsv)
        val dlNonce = JSONObject(dlReqJson).optString("nonce", "")
        val dlReq = Request.Builder()
            .url("$base/payload/download")
            .post(dlReqJson.toRequestBody(jsonType))
            .header("X-Client-Nonce", dlNonce)
            .build()

        val encBytes = client.newCall(dlReq).execute().use { resp ->
            if (!resp.isSuccessful) return
            resp.body?.bytes() ?: return
        }
        if (encBytes.size <= 28) return
        if (encSha.length == 64 && sha256Hex(encBytes) != encSha) return

        // 3. Расшифровываем AES-256-GCM строго в оперативной памяти
        val aesKey = Base64.decode(aesKeyB64, Base64.DEFAULT)
        try {
            val iv = encBytes.copyOfRange(0, 12)
            val ct = encBytes.copyOfRange(12, encBytes.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(aesKey, "AES"), GCMParameterSpec(128, iv))
            val zipBytes = cipher.doFinal(ct)
            if (sha256Hex(zipBytes) != plainSha) return

            val fresh = HashMap<String, List<String>>()
            ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    if (!entry.isDirectory && entry.name.endsWith(".sh")) {
                        val baseName = entry.name.substringAfterLast('/')
                        val text = String(zis.readBytes(), StandardCharsets.UTF_8)
                        fresh[baseName] = text.lines()
                    }
                    zis.closeEntry()
                }
            }
            if (fresh.isNotEmpty()) {
                scriptMap.clear()
                scriptMap.putAll(fresh)
                loadedSha = plainSha
                SafeDiagLogger.logAction("PAYLOAD", "RAM bundle loaded: ${fresh.size} scripts")
            }
        } finally {
            aesKey.fill(0)
        }
    }
}
