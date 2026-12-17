package com.lyrvo.app.lyrics

object LrcParser {
    /** Word tags of enhanced LRC (<mm:ss.xx>) are not shown in a line-synced view. */
    private val WORD_TAG = Regex("""<\d{1,3}:\d{2}(?:[.:]\d{1,3})?>""")
    private val TIME = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")

    /** Parses "[mm:ss.xx] text" lines. A line may carry several timestamps. */
    fun parse(raw: String): List<LyricLine> {
        val out = ArrayList<LyricLine>()
        for (line in raw.lineSequence()) {
            val stamps = TIME.findAll(line).toList()
            if (stamps.isEmpty()) continue
            val text = line.substring(stamps.last().range.last + 1).replace(WORD_TAG, "").trim()
            for (m in stamps) {
                val min = m.groupValues[1].toLong()
                val sec = m.groupValues[2].toLong()
                val frac = m.groupValues[3]
                val ms = if (frac.isEmpty()) 0L else frac.padEnd(3, '0').take(3).toLong()
                out += LyricLine(min * 60_000 + sec * 1_000 + ms, text)
            }
        }
        out.sortBy { it.timeMs }
        return out
    }

    fun plain(raw: String): List<LyricLine> =
        raw.lines()
            .map { it.trim() }
            .dropWhile { it.isEmpty() }
            .dropLastWhile { it.isEmpty() }
            .map { LyricLine(0L, it) }
}

fun buildLyrics(raw: String, format: LyricsFormat, attribution: Attribution): Lyrics? {
    val lines = when (format) {
        LyricsFormat.LRC -> LrcParser.parse(raw)
        LyricsFormat.TTML -> TtmlParser.parse(raw)
        LyricsFormat.PLAIN -> LrcParser.plain(raw)
        LyricsFormat.LYRICSFILE -> LyricsfileParser.parse(raw)
        LyricsFormat.ENHANCED_LRC -> EnhancedLrcParser.parse(raw)
        LyricsFormat.QRC -> QrcParser.parse(raw)
    }
    val credited = if (attribution.sourceName.startsWith("Better Lyrics")) LyricsCredits.drop(lines) else lines
    val cleaned = LyricsFilter.clean(credited)
    if (cleaned.isEmpty()) return null
    return Lyrics(cleaned, format, raw, attribution)
}
