package com.dawidggs.onedroidkeychain.util.csv

import android.content.Context
import android.net.Uri
import com.dawidggs.onedroidkeychain.util.authenticator.TotpEntry
import java.io.OutputStreamWriter

/** Column order for TOTP CSV export/import. */
val TOTP_CSV_HEADERS = listOf("type", "issuer", "account_name", "secret", "algorithm", "digits", "period")

/**
 * Exports a list of [TotpEntry] objects to a CSV file at [uri].
 *
 * The `type` column is always `"totp"` so that a mixed-format importer can
 * distinguish TOTP rows from password rows.  The file is fully re-importable
 * by [TotpCsvImporter].  A UTF-8 BOM is prepended for Excel compatibility.
 */
object TotpCsvExporter {

    fun export(context: Context, uri: Uri, entries: List<TotpEntry>) {
        context.contentResolver.openOutputStream(uri)?.use { output ->
            OutputStreamWriter(output, Charsets.UTF_8).use { writer ->
                writer.write("\uFEFF")                                    // BOM
                writer.write(TOTP_CSV_HEADERS.joinToString(",") { CsvHelpers.escape(it) })
                writer.write("\n")
                entries.forEach { entry ->
                    val row = listOf(
                        "totp",
                        entry.issuer,
                        entry.accountName,
                        entry.secret,
                        entry.algorithm,
                        entry.digits.toString(),
                        entry.period.toString()
                    )
                    writer.write(row.joinToString(",") { CsvHelpers.escape(it) })
                    writer.write("\n")
                }
            }
        }
    }
}
