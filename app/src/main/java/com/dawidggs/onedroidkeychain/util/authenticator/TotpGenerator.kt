package com.dawidggs.onedroidkeychain.util.authenticator

import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.math.pow

object TotpGenerator {

    /**
     * Generates a TOTP code for the given entry parameters.
     * Returns a zero-padded string of [digits] length.
     */
    fun generate(
        secret: String,
        algorithm: String = "SHA1",
        digits: Int = 6,
        period: Int = 30,
        timestamp: Long = System.currentTimeMillis()
    ): String {
        val counter = timestamp / 1000L / period
        val key = base32Decode(secret.uppercase().replace(" ", ""))
        val msg = ByteArray(8) { i -> ((counter shr ((7 - i) * 8)) and 0xff).toByte() }

        val macAlgo = when (algorithm.uppercase()) {
            "SHA256" -> "HmacSHA256"
            "SHA512" -> "HmacSHA512"
            else     -> "HmacSHA1"
        }
        val mac = Mac.getInstance(macAlgo)
        mac.init(SecretKeySpec(key, macAlgo))
        val hash = mac.doFinal(msg)

        val offset = hash[hash.size - 1].toInt() and 0x0f
        val binary = ((hash[offset].toInt() and 0x7f) shl 24) or
                     ((hash[offset + 1].toInt() and 0xff) shl 16) or
                     ((hash[offset + 2].toInt() and 0xff) shl 8) or
                      (hash[offset + 3].toInt() and 0xff)
        val otp = binary % 10.0.pow(digits).toInt()
        return otp.toString().padStart(digits, '0')
    }

    /**
     * Returns seconds remaining in the current period (0 until [period]).
     */
    fun secondsRemaining(period: Int = 30, timestamp: Long = System.currentTimeMillis()): Int {
        return (period - (timestamp / 1000L % period)).toInt()
    }

    /**
     * Returns the fraction of the period elapsed (0f = start, 1f = end).
     * Uses millisecond precision so the arc animates continuously rather than
     * jumping once per second.
     */
    fun periodProgress(period: Int = 30, timestamp: Long = System.currentTimeMillis()): Float {
        val periodMs = period * 1000L
        return (timestamp % periodMs).toFloat() / periodMs.toFloat()
    }

    // ── Minimal RFC 4648 Base32 decoder ──────────────────────────────────────

    private val BASE32_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    fun base32Decode(input: String): ByteArray {
        val clean = input.trimEnd('=').uppercase()
        val outputLen = clean.length * 5 / 8
        val output = ByteArray(outputLen)
        var buffer = 0
        var bitsLeft = 0
        var outIdx = 0
        for (ch in clean) {
            val value = BASE32_CHARS.indexOf(ch)
            require(value >= 0) { "Invalid Base32 character: $ch" }
            buffer = (buffer shl 5) or value
            bitsLeft += 5
            if (bitsLeft >= 8) {
                bitsLeft -= 8
                output[outIdx++] = (buffer shr bitsLeft).toByte()
                buffer = buffer and ((1 shl bitsLeft) - 1)
            }
        }
        return output
    }

    /**
     * Validates a Base32 secret string.
     * Returns true if it can be decoded successfully.
     */
    fun isValidSecret(secret: String): Boolean {
        return runCatching { base32Decode(secret.uppercase().replace(" ", "")) }
            .map { it.isNotEmpty() }
            .getOrDefault(false)
    }
}
