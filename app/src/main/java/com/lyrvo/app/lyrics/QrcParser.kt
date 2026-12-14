package com.lyrvo.app.lyrics

/**
 * QRC lyrics as served by the Better Lyrics API's QQ route: an XML envelope whose LyricContent attribute holds
 * lines like "[lineStart,lineLength]Let (292333,136)it (292469,97)come (292566,202)". All times are in
 * milliseconds. The text comes BEFORE its timing token, and the space after a word belongs to that word.
 * Format: https://docs.betterlyrics.org/docs/qrc-format
 */
object QrcParser {
    private val BODY = Regex("""LyricContent="([\s\S]*?)"\s*(?:/?>|[A-Za-z]+=)""")
    private val LINE = Regex("""^\[(\d+),(\d+)](.*)$""")
    private val WORD = Regex("""\((\d+),(\d+)\)""")
    private val TAG = Regex("""^\[([A-Za-z]+):(.*)]$""")
    private val NUMERIC = Regex("""&#(x[0-9A-Fa-f]+|\d+);""")

    fun parse(raw: String): List<LyricLine> {
        val body = decode(BODY.find(raw)?.groupValues?.get(1) ?: raw)
        var title = ""
        var artist = ""
        val out = ArrayList<LyricLine>()
        for (rawLine in body.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            val tag = TAG.find(line)
            if (tag != null) {
                when (tag.groupValues[1].lowercase()) {
                    "ti" -> title = tag.groupValues[2].trim()
                    "ar" -> artist = tag.groupValues[2].trim()
                }
                continue
            }
            val head = LINE.find(line) ?: continue
            val start = head.groupValues[1].toLongOrNull() ?: continue
            val length = head.groupValues[2].toLongOrNull() ?: 0L
            val built = buildLine(start, length, head.groupValues[3])
            if (built.text.isNotBlank()) out += built
        }
        return dropTitleLine(out, title, artist).sortedBy { it.timeMs }
    }

    private fun buildLine(start: Long, length: Long, rest: String): LyricLine {
        val tokens = WORD.findAll(rest).toList()
        if (tokens.isEmpty()) return LyricLine(start, rest.trim(), start + length)

        val words = ArrayList<Word>()
        var textStart = 0
        for (t in tokens) {
            val text = rest.substring(textStart, t.range.first)
            val wordStart = t.groupValues[1].toLongOrNull()
            val wordLength = t.groupValues[2].toLongOrNull()
            if (wordStart != null && wordLength != null && text.isNotEmpty()) {
                if (text.isBlank()) {
                    // title and credit lines give every space its own timing token: keep it with the word before
                    if (words.isNotEmpty()) words[words.lastIndex] = words.last().copy(text = words.last().text + text)
                } else {
                    // length 0 happens; the word then ends where it starts and the screen uses the next word's start
                    words.add(Word(wordStart, if (wordLength > 0) wordStart + wordLength else wordStart, text))
                }
            }
            textStart = t.range.last + 1
        }
        if (words.isEmpty()) return LyricLine(start, WORD.replace(rest, "").trim(), start + length)

        words[0] = words[0].copy(text = words[0].text.trimStart())
        words[words.lastIndex] = words[words.lastIndex].copy(text = words[words.lastIndex].text.trimEnd())
        val tidy = words.filter { it.text.isNotEmpty() }
        val text = tidy.joinToString("") { it.text }.trim()
        return LyricLine(start, text, start + length, tidy)
    }

    /** Many files repeat "Title - Artist" as the first timed line; it is not sung. */
    private fun dropTitleLine(lines: List<LyricLine>, title: String, artist: String): List<LyricLine> {
        if (title.isBlank() || artist.isBlank()) return lines
        val t = key(title)
        val a = key(artist)
        return lines.filterIndexed { i, l ->
            if (i > 2) return@filterIndexed true
            val k = key(l.text)
            !(k.contains(t) && k.contains(a) && k.length <= t.length + a.length + 6)
        }
    }

    private fun key(s: String): String = s.lowercase().filter { it.isLetterOrDigit() }

    /** The body is an XML attribute value, so quotes and ampersands arrive escaped. */
    private fun decode(s: String): String {
        val numeric = NUMERIC.replace(s) { m ->
            val v = m.groupValues[1]
            val code = if (v.startsWith("x")) v.substring(1).toIntOrNull(16) else v.toIntOrNull()
            if (code != null && code in 0..0x10FFFF) String(Character.toChars(code)) else m.value
        }
        return numeric
            .replace("&quot;", "\"").replace("&apos;", "'")
            .replace("&lt;", "<").replace("&gt;", ">")
            .replace("&amp;", "&")
    }
}

/**
 * Credit lines ("Lyrics by: ...", "作词 : ...", "The Weeknd：") that some sources time like sung lines.
 * Only the first few lines are checked, and only for the Better Lyrics sources.
 */
object LyricsCredits {
    private val LABELS = listOf(
        "lyrics by", "lyrics", "lyricist", "words by", "written by", "composed by", "composer", "music by",
        "arranged by", "arranger", "produced by", "producer", "mixed by", "mixing", "mastered by", "mastering",
        "recorded by", "recording", "engineer", "vocals", "guitar", "bass", "drums", "keyboards", "piano",
        "strings", "backing vocals", "publisher", "isrc", "op", "sp", "original publisher",
        "作词", "作曲", "编曲", "制作人", "词曲", "词", "曲", "监制", "录音", "混音", "母带", "和声", "吉他",
        "贝斯", "鼓", "弦乐", "出品", "发行", "演唱", "歌手", "原唱", "制作", "企划", "统筹",
    )
    private val LABEL = Regex(
        "^\\s*(?:" + LABELS.joinToString("|") { Regex.escape(it) } + ")\\s*[:：]",
        RegexOption.IGNORE_CASE,
    )

    // "The Weeknd：" alone on a line names the singer of the lines that follow; it is not sung
    private val SINGER_ONLY = Regex("""^[^:：\s]+(?:\s[^:：\s]+){0,2}\s*[:：]\s*$""")
    private const val HEAD = 12

    fun drop(lines: List<LyricLine>): List<LyricLine> =
        lines.filterIndexed { i, l -> i >= HEAD || !(LABEL.containsMatchIn(l.text) || SINGER_ONLY.matches(l.text)) }
}
