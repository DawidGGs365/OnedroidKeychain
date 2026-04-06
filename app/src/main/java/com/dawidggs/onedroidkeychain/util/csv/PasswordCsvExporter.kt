package com.dawidggs.onedroidkeychain.util.csv

import android.content.Context
import android.net.Uri
import com.dawidggs.onedroidkeychain.util.passwords.PasswordEntry
import java.io.OutputStreamWriter

/** Column order used for both export and import of password entries. */
val PASSWORD_CSV_HEADERS = listOf("title", "username", "password", "url", "notes", "category")

/**
 * Exports a list of [PasswordEntry] objects to a CSV file at [uri].
 *
 * The password column is written in plaintext — the caller is responsible for
 * warning the user before invoking this.  A UTF-8 BOM is prepended for
 * compatibility with Microsoft Excel.
 */
object PasswordCsvExporter {

    fun export(context: Context, uri: Uri, entries: List<PasswordEntry>) {
        context.contentResolver.openOutputStream(uri)?.use { output ->
            OutputStreamWriter(output, Charsets.UTF_8).use { writer ->
                writer.write("\uFEFF")                                    // BOM
                writer.write(PASSWORD_CSV_HEADERS.joinToString(",") { CsvHelpers.escape(it) })
                writer.write("\n")
                entries.forEach { entry ->
                    val row = listOf(
                        entry.title,
                        entry.username,
                        entry.password,
                        entry.url,
                        entry.notes,
                        entry.category
                    )
                    writer.write(row.joinToString(",") { CsvHelpers.escape(it) })
                    writer.write("\n")
                }
            }
        }
    }
}
