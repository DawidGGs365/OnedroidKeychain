package com.dawidggs.onedroidkeychain.util.csv

import android.content.Context
import android.net.Uri
import com.dawidggs.onedroidkeychain.util.authenticator.TotpEntry
import java.io.BufferedReader
import java.io.InputStreamReader

/**
 * Parses a TOTP CSV file at [uri] into a list of [TotpEntry] objects.
 *
 * Accepts files exported by [TotpCsvExporter].  Rows where the optional
 * `type` column is present but is not `"totp"` are silently skipped, allowing
 * mixed-format files without errors.
 *
 * Required columns : `account_name`, `secret`
 * Optional columns : `type`, `issuer`, `algorithm`, `digits`, `period`
 *                    (defaults: SHA1 / 6 / 30 when absent)
 *
 * Returns a [Result] wrapping the list on success or an exception on failure.
 */
object TotpCsvImporter {

    fun import(context: Context, uri: Uri): Result<List<TotpEntry>> = runCatching {
        val entries = mutableListOf<TotpEntry>()

        context.contentResolver.openInputStream(uri)?.use { input ->
            val reader = BufferedReader(InputStreamReader(input, Charsets.UTF_8))
            var headerLine = reader.readLine() ?: return@use

            if (headerLine.startsWith("\uFEFF")) headerLine = headerLine.substring(1) // strip BOM

            val headers    = CsvHelpers.parseLine(headerLine).map { it.lowercase().trim() }
            val typeIdx    = headers.indexOf("type")
            val issuerIdx  = headers.indexOf("issuer")
            val accountIdx = headers.indexOf("account_name")
            val secretIdx  = headers.indexOf("secret")
            val algoIdx    = headers.indexOf("algorithm")
            val digitsIdx  = headers.indexOf("digits")
            val periodIdx  = headers.indexOf("period")

            if (accountIdx < 0 || secretIdx < 0) {
                error("TOTP CSV must contain at least 'account_name' and 'secret' columns")
            }

            var line = reader.readLine()
            while (line != null) {
                if (line.isBlank()) { line = reader.readLine(); continue }

                val cols = CsvHelpers.parseLine(line)
                fun col(idx: Int) = if (idx >= 0 && idx < cols.size) cols[idx].trim() else ""

                // Skip rows explicitly marked as a different type
                val type = col(typeIdx)
                if (type.isNotBlank() && type.lowercase() != "totp") {
                    line = reader.readLine(); continue
                }

                val secret = col(secretIdx).uppercase().replace(" ", "")
                if (secret.isBlank()) { line = reader.readLine(); continue }

                entries.add(
                    TotpEntry(
                        issuer      = col(issuerIdx),
                        accountName = col(accountIdx),
                        secret      = secret,
                        algorithm   = col(algoIdx).ifBlank { "SHA1" }.uppercase(),
                        digits      = col(digitsIdx).toIntOrNull() ?: 6,
                        period      = col(periodIdx).toIntOrNull() ?: 30
                    )
                )
                line = reader.readLine()
            }
        }
        entries
    }
}
