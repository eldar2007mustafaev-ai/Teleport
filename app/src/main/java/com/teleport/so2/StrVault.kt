package com.teleport.so2

import java.nio.charset.StandardCharsets

/**
 * StrVault v2: Two-stage bijective affine-XOR S-box + LCG avalanche stream vault.
 */
object StrVault {
    @JvmStatic
    fun d(key: Int, enc: ByteArray): String {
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
}
