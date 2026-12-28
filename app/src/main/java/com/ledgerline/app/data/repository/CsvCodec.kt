package com.ledgerline.app.data.repository

/**
 * Minimal, dependency-free CSV reader/writer (RFC 4180 flavour).
 *
 * - Fields containing commas, quotes, or newlines are quoted on write and
 *   double-quotes inside quoted fields are escaped as `""`.
 * - The parser handles quoted fields, embedded commas/newlines, CRLF or LF
 *   line endings, and a trailing newline-less final row.
 * - Pure Kotlin/JVM so it is unit-testable without Android.
 */
object CsvCodec {

    /** Serializes rows (first row should be the header) to CSV text with LF endings. */
    fun format(rows: List<List<String>>): String {
        val builder = StringBuilder()
        rows.forEachIndexed { index, row ->
            if (index > 0) builder.append('\n')
            row.forEachIndexed { column, field ->
                if (column > 0) builder.append(',')
                builder.append(escape(field))
            }
        }
        if (rows.isNotEmpty()) builder.append('\n')
        return builder.toString()
    }

    private fun escape(field: String): String {
        val needsQuoting = field.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        return if (needsQuoting) {
            "\"" + field.replace("\"", "\"\"") + "\""
        } else {
            field
        }
    }

    /** Parses CSV text into rows of fields. Empty input yields an empty list. */
    fun parse(text: String): List<List<String>> {
        if (text.isEmpty()) return emptyList()

        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        var field = StringBuilder()
        var inQuotes = false
        var fieldWasQuoted = false
        var index = 0

        fun endField() {
            row.add(field.toString())
            field = StringBuilder()
            fieldWasQuoted = false
        }

        fun endRow() {
            endField()
            rows.add(row)
            row = mutableListOf()
        }

        while (index < text.length) {
            val ch = text[index]
            if (inQuotes) {
                when {
                    ch == '"' && index + 1 < text.length && text[index + 1] == '"' -> {
                        field.append('"')
                        index++
                    }
                    ch == '"' -> inQuotes = false
                    else -> field.append(ch)
                }
            } else {
                when {
                    ch == '"' && field.isEmpty() && !fieldWasQuoted -> {
                        inQuotes = true
                        fieldWasQuoted = true
                    }
                    ch == ',' -> endField()
                    ch == '\r' -> {
                        // Swallow CR of CRLF; LF (if present) ends the row next.
                        if (index + 1 >= text.length || text[index + 1] != '\n') endRow()
                    }
                    ch == '\n' -> endRow()
                    else -> field.append(ch)
                }
            }
            index++
        }
        // Flush a final row that has no trailing newline.
        if (field.isNotEmpty() || row.isNotEmpty() || fieldWasQuoted) {
            endRow()
        }
        return rows.filterNot { r -> r.size == 1 && r[0].isEmpty() }
    }

    /** Maps a parsed document onto header -> value maps, skipping blank lines. */
    fun parseWithHeader(text: String): List<Map<String, String>> {
        val rows = parse(text)
        if (rows.isEmpty()) return emptyList()
        val header = rows.first()
        return rows.drop(1).map { row ->
            header.mapIndexed { index, name ->
                name.trim() to row.getOrElse(index) { "" }
            }.toMap()
        }
    }
}
