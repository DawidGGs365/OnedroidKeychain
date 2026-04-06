package com.dawidggs.onedroidkeychain.util.authenticator

import android.net.Uri
import android.util.Base64
import com.dawidggs.onedroidkeychain.util.authenticator.TotpEntry

/**
 * Parses Google Authenticator "Export accounts" QR codes.
 *
 * Those QR codes use the scheme `otpauth-migration://offline?data=<payload>`
 * where <payload> is a URL-encoded, Base64-encoded protobuf binary.
 *
 * Protobuf layout (field : wire-type):
 *   MigrationPayload
 *     1:LEN  repeated OtpParameters otp_parameters
 *     2:VARINT version
 *     3:VARINT batch_size
 *     4:VARINT batch_index
 *     5:VARINT batch_id
 *
 *   OtpParameters
 *     1:LEN  bytes  secret        (raw secret bytes, NOT Base32)
 *     2:LEN  string name          (may be "issuer:account" or just "account")
 *     3:LEN  string issuer
 *     4:VARINT Algorithm          (1=SHA1, 2=SHA256, 3=SHA512, 4=MD5)
 *     5:VARINT DigitCount         (1=SIX, 2=EIGHT)
 *     6:VARINT OtpType            (1=HOTP, 2=TOTP)
 *     7:VARINT counter            (HOTP only)
 *
 * No protobuf library is needed — the format is simple enough to decode with a
 * hand-rolled varint/length-delimited reader.
 */
object GoogleAuthMigrationParser {

    private const val SCHEME = "otpauth-migration://"

    /** Returns a list of TotpEntry parsed from a migration URI, or null if the URI
     *  is not a migration URI. Throws on malformed data. */
    fun parse(uri: String): List<TotpEntry>? {
        if (!uri.startsWith(SCHEME)) return null
        return runCatching {
            // Extract the raw `data` query parameter
            val queryStart = uri.indexOf('?')
            val query = if (queryStart >= 0) uri.substring(queryStart + 1) else return null
            val dataEncoded = query.split("&")
                .firstOrNull { it.startsWith("data=") }
                ?.removePrefix("data=")
                ?: return null

            // Uri.decode() handles percent-encoding (%XX) without converting + to space.
            // URLDecoder.decode() uses HTML form encoding where + means space, which would
            // corrupt base64 payloads containing the + character.
            val base64 = Uri.decode(dataEncoded)
            val bytes  = Base64.decode(base64, Base64.DEFAULT)
            parseMigrationPayload(bytes)
        }.getOrElse { emptyList() }
    }

    // ── Payload ───────────────────────────────────────────────────────────────

    private fun parseMigrationPayload(bytes: ByteArray): List<TotpEntry> {
        val entries = mutableListOf<TotpEntry>()
        val r = ProtoReader(bytes)
        while (r.hasMore()) {
            val (fieldNum, wireType) = r.readTag()
            when {
                fieldNum == 1 && wireType == 2 -> {
                    parseOtpParameters(r.readLenBytes())?.let { entries.add(it) }
                }
                wireType == 0 -> r.readVarint()   // skip unknown varint
                wireType == 2 -> r.readLenBytes() // skip unknown LEN
                wireType == 1 -> r.skip(8)        // skip 64-bit
                wireType == 5 -> r.skip(4)        // skip 32-bit
                else          -> break            // unknown — stop
            }
        }
        return entries
    }

    // ── OtpParameters ─────────────────────────────────────────────────────────

    private fun parseOtpParameters(bytes: ByteArray): TotpEntry? {
        var rawSecret: ByteArray? = null
        var name      = ""
        var issuer    = ""
        var algorithm = 1  // default SHA1
        var digits    = 1  // default 6
        var otpType   = 2  // default TOTP

        val r = ProtoReader(bytes)
        while (r.hasMore()) {
            val (fieldNum, wireType) = r.readTag()
            when {
                fieldNum == 1 && wireType == 2 -> rawSecret  = r.readLenBytes()
                fieldNum == 2 && wireType == 2 -> name       = r.readLenBytes().toString(Charsets.UTF_8)
                fieldNum == 3 && wireType == 2 -> issuer     = r.readLenBytes().toString(Charsets.UTF_8)
                fieldNum == 4 && wireType == 0 -> algorithm  = r.readVarint().toInt()
                fieldNum == 5 && wireType == 0 -> digits     = r.readVarint().toInt()
                fieldNum == 6 && wireType == 0 -> otpType    = r.readVarint().toInt()
                wireType == 0 -> r.readVarint()
                wireType == 2 -> r.readLenBytes()
                wireType == 1 -> r.skip(8)
                wireType == 5 -> r.skip(4)
                else          -> break
            }
        }

        // Only handle TOTP (type == 2); skip HOTP or unrecified
        if (otpType != 2) return null
        val secretBytes = rawSecret ?: return null

        // Encode raw secret bytes as Base32 (the format TotpGenerator expects)
        val secret = base32Encode(secretBytes)

        val algoStr = when (algorithm) {
            2    -> "SHA256"
            3    -> "SHA512"
            4    -> "MD5"
            else -> "SHA1"
        }
        val digitCount = if (digits == 2) 8 else 6

        // `name` field may be "Issuer:account@example.com" or just "account"
        val resolvedIssuer = issuer.ifBlank {
            if (':' in name) name.substringBefore(':').trim() else ""
        }
        val resolvedAccount = if (':' in name) name.substringAfter(':').trim() else name.trim()

        return TotpEntry(
            issuer      = resolvedIssuer,
            accountName = resolvedAccount,
            secret      = secret,
            algorithm   = algoStr,
            digits      = digitCount,
            period      = 30
        )
    }

    // ── Base32 encoder ────────────────────────────────────────────────────────

    private val BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    private fun base32Encode(input: ByteArray): String {
        if (input.isEmpty()) return ""
        val sb = StringBuilder()
        var buffer    = 0
        var bitsLeft  = 0
        for (b in input) {
            buffer   = (buffer shl 8) or (b.toInt() and 0xFF)
            bitsLeft += 8
            while (bitsLeft >= 5) {
                bitsLeft -= 5
                sb.append(BASE32_ALPHABET[(buffer ushr bitsLeft) and 0x1F])
            }
        }
        if (bitsLeft > 0) {
            sb.append(BASE32_ALPHABET[(buffer shl (5 - bitsLeft)) and 0x1F])
        }
        return sb.toString()
    }

    // ── Minimal protobuf reader ───────────────────────────────────────────────

    private class ProtoReader(private val data: ByteArray) {
        private var pos = 0

        fun hasMore() = pos < data.size

        fun skip(n: Int) { pos = (pos + n).coerceAtMost(data.size) }

        /** Returns (fieldNumber, wireType). */
        fun readTag(): Pair<Int, Int> {
            val raw = readVarint().toInt()
            return (raw ushr 3) to (raw and 0x7)
        }

        fun readVarint(): Long {
            var result = 0L
            var shift  = 0
            while (pos < data.size) {
                val b = data[pos++].toInt() and 0xFF
                result = result or ((b and 0x7F).toLong() shl shift)
                if (b and 0x80 == 0) break
                shift += 7
                if (shift > 63) break  // guard against malformed input
            }
            return result
        }

        /** Read a length-delimited field (wire type 2). */
        fun readLenBytes(): ByteArray {
            val len = readVarint().toInt()
            if (len <= 0 || pos + len > data.size) return ByteArray(0)
            val result = data.copyOfRange(pos, pos + len)
            pos += len
            return result
        }
    }
}
