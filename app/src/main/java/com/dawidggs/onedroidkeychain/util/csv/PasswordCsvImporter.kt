package com.dawidggs.onedroidkeychain.util.csv

import android.content.Context
import android.net.Uri
import com.dawidggs.onedroidkeychain.util.passwords.PasswordEntry
import java.io.BufferedReader
import java.io.InputStreamReader

/**
 * Parses a CSV file at [uri] into a list of [PasswordEntry] objects.
 *
 * Accepts both the app's native export format and Google Passwords CSV:
 * - Header `name`     is treated as `title`
 * - Header `note`     is treated as `notes`
 *
 * Multi-line quoted fields (e.g. notes containing newlines) are handled
 * by accumulating physical lines until the logical record is complete.
 *
 * Returns a [Result] wrapping the list on success or an exception on failure.
 */
object PasswordCsvImporter {

    fun import(context: Context, uri: Uri): Result<List<PasswordEntry>> = runCatching {
        val entries = mutableListOf<PasswordEntry>()

        context.contentResolver.openInputStream(uri)?.use { input ->
            val reader = BufferedReader(InputStreamReader(input, Charsets.UTF_8))
            var headerLine = reader.readLine() ?: return@use

            if (headerLine.startsWith("\uFEFF")) headerLine = headerLine.substring(1) // strip BOM

            val headers  = CsvHelpers.parseLine(headerLine).map { it.lowercase().trim() }
            val titleIdx = headers.indexOf("title").takeIf { it >= 0 } ?: headers.indexOf("name")
            val userIdx  = headers.indexOf("username")
            val passIdx  = headers.indexOf("password")
            val urlIdx   = headers.indexOf("url")
            val notesIdx = headers.indexOf("notes").takeIf { it >= 0 } ?: headers.indexOf("note")
            val catIdx   = headers.indexOf("category")

            if (titleIdx < 0 || passIdx < 0) {
                error("CSV must contain at least 'title' (or 'name') and 'password' columns")
            }

            var line = reader.readLine()
            while (line != null) {
                if (line.isBlank()) { line = reader.readLine(); continue }

                // Accumulate lines until the logical record is complete
                // (handles notes/fields that contain embedded newlines).
                var record = line
                while (!CsvHelpers.isRecordComplete(record)) {
                    val next = reader.readLine() ?: break
                    record += "\n$next"
                }

                val cols = CsvHelpers.parseLine(record)
                fun col(idx: Int) = if (idx >= 0 && idx < cols.size) cols[idx] else ""

                entries.add(
                    PasswordEntry(
                        title    = col(titleIdx),
                        username = col(userIdx),
                        password = col(passIdx),
                        url      = col(urlIdx),
                        notes    = col(notesIdx),
                        category = col(catIdx).ifBlank { "General" }
                    )
                )
                line = reader.readLine()
            }
        }
        entries
    }
}
