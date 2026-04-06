package com.dawidggs.onedroidkeychain.util.authenticator

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "totp_entries")
data class TotpEntry(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,

    @ColumnInfo(name = "issuer")
    val issuer: String,

    @ColumnInfo(name = "account_name")
    val accountName: String,

    @ColumnInfo(name = "secret")
    val secret: String,       // Base32-encoded secret

    @ColumnInfo(name = "algorithm")
    val algorithm: String = "SHA1",

    @ColumnInfo(name = "digits")
    val digits: Int = 6,

    @ColumnInfo(name = "period")
    val period: Int = 30,

    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis()
) {
    /** Produces an otpauth URI for QR export. */
    fun toOtpAuthUri(): String {
        val label = if (issuer.isNotBlank()) "${issuer}:${accountName}" else accountName
        return "otpauth://totp/${label}" +
               "?secret=${secret}" +
               "&issuer=${issuer}" +
               "&algorithm=${algorithm}" +
               "&digits=${digits}" +
               "&period=${period}"
    }

    companion object {
        /** Parses an otpauth URI into a TotpEntry, returns null if malformed. */
        fun fromOtpAuthUri(uri: String): TotpEntry? {
            return runCatching {
                require(uri.startsWith("otpauth://totp/")) { "Not a TOTP URI" }
                val withoutScheme = uri.removePrefix("otpauth://totp/")
                val qIdx = withoutScheme.indexOf('?')
                val labelEncoded = if (qIdx >= 0) withoutScheme.substring(0, qIdx) else withoutScheme
                val label = java.net.URLDecoder.decode(labelEncoded, "UTF-8")
                val params = if (qIdx >= 0) {
                    withoutScheme.substring(qIdx + 1).split("&").associate { param ->
                        val eq = param.indexOf('=')
                        if (eq >= 0) param.substring(0, eq) to param.substring(eq + 1)
                        else param to ""
                    }
                } else emptyMap()

                val secret = params["secret"] ?: return null
                val issuer = params["issuer"] ?: if (':' in label) label.substringBefore(':') else ""
                val account = if (':' in label) label.substringAfter(':') else label

                TotpEntry(
                    issuer = issuer,
                    accountName = account,
                    secret = secret.uppercase().replace(" ", ""),
                    algorithm = params["algorithm"] ?: "SHA1",
                    digits = params["digits"]?.toIntOrNull() ?: 6,
                    period = params["period"]?.toIntOrNull() ?: 30
                )
            }.getOrNull()
        }
    }
}
