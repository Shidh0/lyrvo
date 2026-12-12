package com.lyrvo.app.lyrics

/** Builds .lrc text from lyrics that already have the timing offset applied. */
object LrcExport {
    fun build(title: String, artist: String, lines: List<LyricLine>, wordLevel: Boolean, source: String): String {
        val out = StringBuilder()
        out.append("[ti:").append(title).append("]\n")
        if (artist.isNotBlank()) out.append("[ar:").append(artist).append("]\n")
        out.append("[by:Lyrics from ").append(source).append(", exported with Lyrvo]\n")
        for (line in lines) {
            out.append('[').append(stamp(line.timeMs)).append(']')
            if (wordLevel && line.words.isNotEmpty()) {
                out.append(line.words.joinToString(" ") { "<${stamp(it.startMs)}>${it.text.trim()}" })
            } else {
                out.append(line.text)
            }
            out.append('\n')
        }
        return out.toString()
    }

    private fun stamp(ms: Long): String {
        val t = ms.coerceAtLeast(0L)
        return "%02d:%02d.%02d".format(t / 60_000, t / 1000 % 60, t % 1000 / 10)
    }
}
