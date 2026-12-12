package com.lyrvo.app.lyrics

/** Reads LRC with optional word tags: `[01:02.30]<01:02.30>Hello <01:02.80>world`. */
object EnhancedLrcParser {
    private val LINE = Regex("""^\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")
    private val WORD = Regex("""<(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?>""")

    private fun ms(min: String, sec: String, frac: String): Long =
        min.toLong() * 60_000 + sec.toLong() * 1000 + (if (frac.isEmpty()) 0L else frac.padEnd(3, '0').take(3).toLong())

    fun hasWordTags(raw: String) = WORD.containsMatchIn(raw)

    fun parse(raw: String): List<LyricLine> {
        val rows = ArrayList<Triple<Long, String, List<Pair<Long, String>>>>()
        for (row in raw.lineSequence()) {
            val head = LINE.find(row.trim()) ?: continue
            val start = ms(head.groupValues[1], head.groupValues[2], head.groupValues[3])
            val rest = row.trim().substring(head.range.last + 1)
            val tags = WORD.findAll(rest).toList()
            val words = tags.mapIndexed { i, m ->
                val to = if (i + 1 < tags.size) tags[i + 1].range.first else rest.length
                ms(m.groupValues[1], m.groupValues[2], m.groupValues[3]) to rest.substring(m.range.last + 1, to).trim()
            }.filter { it.second.isNotEmpty() }
            rows += Triple(start, if (tags.isEmpty()) rest.trim() else words.joinToString(" ") { it.second }, words)
        }
        rows.sortBy { it.first }
        return rows.mapIndexed { i, (start, text, words) ->
            val next = rows.getOrNull(i + 1)?.first ?: (start + 3000)
            val timed = words.mapIndexed { j, (t, w) ->
                val end = words.getOrNull(j + 1)?.first ?: minOf(maxOf(next, t + 300), t + 2500)
                Word(t, end, if (j < words.lastIndex) "$w " else w)
            }
            LyricLine(start, text, next, timed)
        }
    }
}
