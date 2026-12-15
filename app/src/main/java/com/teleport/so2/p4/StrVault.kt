package com.teleport.so2.p4

import com.teleport.so2.*
import com.teleport.so2.p0.*

import java.nio.charset.StandardCharsets

/**
 * StrVault v3: Polymorphic 4-engine multi-shard runtime string vault
 * coupled to native integrity state.
 */
object StrVault {
    @JvmStatic
    fun d(key: Int, enc: ByteArray?): String {
        if (enc == null || enc.isEmpty()) return ""
        val out = ByteArray(enc.size)
        var state = (key xor 0x5A3C) and 0xFFFF
        for (i in enc.indices) {
            state = (state * 25173 + 13849 + i * 73) and 0xFFFF
            val m1 = (state ushr 8) and 0xFF
            val m2 = (state and 0xFF) xor ((i * 43 + 0x29) and 0xFF)
            val c = (enc[i].toInt() and 0xFF) xor m2
            val invS = ((c * 179 + 0x6D) xor 0xA5) and 0xFF
            out[i] = (invS xor m1).toByte()
        }
        return String(out, StandardCharsets.UTF_8)
    }

    @JvmStatic
    fun k(k1: Int, k2: Int, enc: ByteArray?): String {
        if (enc == null || enc.isEmpty()) return ""
        val guardBias = try { SecurityShield.getIntegrityOffset() } catch (_: Throwable) { 0 }
        val out = ByteArray(enc.size)
        var x = ((k1 xor (k2 shl 7)) xor 0x9E3779B9.toInt()) + guardBias
        if (x == 0) x = 0x13579BDF
        for (i in enc.indices) {
            x = x xor (x shl 13)
            x = x xor (x ushr 17)
            x = x xor (x shl 5)
            val s1 = (x ushr ((i and 3) * 8)) and 0xFF
            val s2 = ((k2 * 31 + i * 59) xor (k1 ushr 3)) and 0xFF
            val v = ((enc[i].toInt() and 0xFF) xor s1)
            val unrot = ((v ushr 3) or (v shl 5)) and 0xFF
            out[i] = (unrot xor s2).toByte()
        }
        return String(out, StandardCharsets.UTF_8)
    }

    @JvmStatic
    fun x(seed: Int, vararg shards: ByteArray?): String {
        var total = 0
        for (sh in shards) {
            if (sh != null) total += sh.size
        }
        if (total == 0) return ""
        val guardBias = try { SecurityShield.getIntegrityOffset() } catch (_: Throwable) { 0 }
        val joined = ByteArray(total)
        var pos = 0
        for (sh in shards) {
            if (sh != null && sh.isNotEmpty()) {
                System.arraycopy(sh, 0, joined, pos, sh.size)
                pos += sh.size
            }
        }
        val out = ByteArray(total)
        var lfsr = ((seed and 0xFFFF) xor 0xACE1) + guardBias
        if ((lfsr and 0xFFFF) == 0) lfsr = 0xBEEF
        for (i in 0 until total) {
            val lsb = lfsr and 1
            lfsr = (lfsr ushr 1) and 0x7FFF
            if (lsb != 0) lfsr = lfsr xor 0xB400
            val mask = ((lfsr xor (lfsr ushr 8)) + i * 29) and 0xFF
            val c = (joined[i].toInt() and 0xFF) xor mask
            val orig = ((c - 0x3B) * 211) and 0xFF
            out[i] = orig.toByte()
        }
        return String(out, StandardCharsets.UTF_8)
    }

    @JvmStatic
    fun m(salt: Int, enc: ByteArray?): String {
        if (enc == null || enc.isEmpty()) return ""
        val guardBias = try { SecurityShield.getIntegrityOffset() } catch (_: Throwable) { 0 }
        val n = enc.size
        val out = ByteArray(n)
        var st = (salt * 1103515245 + 12345 + guardBias)
        for (idx in n - 1 downTo 0) {
            st = st * 1664525 + 1013904223
            val kA = (st ushr 16) and 0xFF
            val kB = ((salt ushr (idx and 7)) + idx * 47) and 0xFF
            val b = (enc[idx].toInt() and 0xFF) xor kB
            out[idx] = ((b - kA) and 0xFF).toByte()
        }
        return String(out, StandardCharsets.UTF_8)
    }
}
