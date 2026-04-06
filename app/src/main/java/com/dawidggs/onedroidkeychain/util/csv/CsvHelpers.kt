package com.dawidggs.onedroidkeychain.util.csv

/**
 * Internal CSV parsing and serialisation helpers shared across all importers
 * and exporters.  Not intended for use outside this package.
 */
internal object CsvHelpers {

    /**
     * Wraps [value] in double quotes if it contains a comma, double-quote,
     * newline or carriage return.  Embedded double-quotes are escaped as `""`.
     */
    fun escape(value: String): String {
        val needsQuoting = value.contains(',') || value.contains('"') ||
                value.contains('\n') || value.contains('\r')
        return if (needsQuoting) "\"${value.replace("\"", "\"\"")}\"" else value
    }

    /**
     * Parses a single logical CSV record into a list of field values.
     * Handles quoted fields, commas inside quotes, and `""` escaped quotes.
     * The record may contain embedded newlines (multi-line quoted fields).
     */
    fun parseLine(line: String): List<String> {
        val result  = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' && inQuotes && i + 1 < line.length && line[i + 1] == '"' -> {
                    current.append('"'); i++          // escaped quote
                }
                ch == '"'            -> inQuotes = !inQuotes
                ch == ',' && !inQuotes -> { result.add(current.toString()); current.clear() }
                else                 -> current.append(ch)
            }
            i++
        }
        result.add(current.toString())
        return result
    }

    /**
     * Returns `true` when [record] is a complete CSV record, i.e. every
     * opening double-quote has a matching closing quote (accounting for `""`
     * escaped pairs).  Used to detect records split across physical lines.
     */
    fun isRecordComplete(record: String): Boolean {
        var inQuotes = false
        var i = 0
        while (i < record.length) {
            val ch = record[i]
            if (ch == '"') {
                if (inQuotes && i + 1 < record.length && record[i + 1] == '"') {
                    i++                               // escaped quote — skip both
                } else {
                    inQuotes = !inQuotes
                }
            }
            i++
        }
        return !inQuotes
    }
}
