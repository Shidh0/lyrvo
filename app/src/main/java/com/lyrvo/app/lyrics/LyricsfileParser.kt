package com.lyrvo.app.lyrics

/**
 * Reads LRCLIB's "lyricsfile" (YAML with word timing). Handles only the layout LRCLIB sends:
 * `lines:` holding `- text:` items with `start_ms`, `end_ms` and an optional `words:` list.
 */
object LyricsfileParser {
    fun parse(raw: String): List<LyricLine> {
        val lines = ArrayList<LyricLine>()
        var text = ""
        var start = -1L
        var end = -1L
        var words = ArrayList<Word>()
        var wText: String? = null
        var wStart = 0L
        var wEnd = 0L
        var inLines = false
        var inWords = false
        var lineIndent = -1

        fun closeWord() {
            wText?.let { words.add(Word(wStart, wEnd, it)) }
            wText = null
        }

        fun closeLine() {
            closeWord()
            if (start >= 0) {
                val fixed = words.toMutableList()
                if (fixed.isNotEmpty()) fixed[fixed.lastIndex] = fixed.last().copy(text = fixed.last().text.trimEnd())
                lines.add(LyricLine(start, text.trim(), end, fixed))
            }
            start = -1L
            end = -1L
            words = ArrayList()
            inWords = false
        }

        for (row in raw.lineSequence()) {
            if (row.isBlank()) continue
            val indent = row.length - row.trimStart().length
            val s = row.trim()
            if (indent == 0 && !s.startsWith("-")) {
                if (inLines) closeLine()
                inLines = s.startsWith("lines:") && !s.contains("[]")
                continue
            }
            if (!inLines) continue
            if (s.startsWith("- text:")) {
                if (lineIndent < 0) lineIndent = indent
                if (indent <= lineIndent) {
                    closeLine()
                    text = scalar(s.removePrefix("- text:"))
                } else {
                    closeWord()
                    wText = scalar(s.removePrefix("- text:"))
                    wStart = 0L
                    wEnd = 0L
                }
            } else if (s.startsWith("words:")) {
                inWords = true
            } else if (s.startsWith("start_ms:") || s.startsWith("end_ms:")) {
                val value = s.substringAfter(':').trim().toDoubleOrNull()?.toLong() ?: continue
                val isStart = s.startsWith("start_ms")
                if (inWords) {
                    if (isStart) wStart = value else wEnd = value
                } else if (isStart) start = value else end = value
            }
        }
        closeLine()
        return lines.sortedBy { it.timeMs }
    }

    /** A YAML value: double-quoted, single-quoted or plain. */
    private fun scalar(raw: String): String {
        val v = raw.trim()
        if (v.length >= 2 && v.first() == '"' && v.last() == '"') {
            val body = v.substring(1, v.length - 1)
            val out = StringBuilder()
            var i = 0
            while (i < body.length) {
                val c = body[i]
                if (c == '\\' && i + 1 < body.length) {
                    when (val n = body[i + 1]) {
                        'n' -> out.append('\n')
                        't' -> out.append('\t')
                        'u' -> {
                            val hex = body.substring(i + 2, minOf(i + 6, body.length))
                            out.append(hex.toIntOrNull(16)?.toChar() ?: '?')
                            i += 4
                        }
                        else -> out.append(n)
                    }
                    i += 2
                } else {
                    out.append(c)
                    i++
                }
            }
            return out.toString()
        }
        if (v.length >= 2 && v.first() == '\'' && v.last() == '\'') {
            return v.substring(1, v.length - 1).replace("''", "'")
        }
        return v
    }
}
