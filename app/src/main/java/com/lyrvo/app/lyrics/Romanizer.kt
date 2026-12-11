package com.lyrvo.app.lyrics

/** One dictionary token of a Japanese line. [attach] joins it to the token before (verb endings). */
data class JaToken(
    val start: Int,
    val end: Int,
    val kana: String,
    val attach: Boolean,
    val particle: Boolean,
)

/**
 * Adds romanization to lines whose source did not send any. Japanese uses dictionary readings,
 * Korean and Cyrillic use tables, everything else goes to [other] (ICU on the phone).
 * Generated text keeps the timing of the sung words, so it can be highlighted in step.
 */
class Romanizer(
    private val japanese: (String) -> List<JaToken>,
    private val other: (String) -> String?,
) {
    fun fill(lines: List<LyricLine>): List<LyricLine> {
        val isJapanese = lines.any { line -> line.text.any(::isKana) }
        return lines.map { line ->
            try {
                when {
                    line.romanWords.isNotEmpty() -> line
                    line.romanization != null ->
                        line.copy(romanWords = spread(line.romanization, line.words))
                    line.text.none(::needsRoman) -> line
                    else -> generate(line, isJapanese)
                }
            } catch (e: Exception) {
                line
            }
        }
    }

    private fun generate(line: LyricLine, isJapanese: Boolean): LyricLine {
        val timed = line.words.isNotEmpty()
        val words = if (timed) line.words else listOf(Word(0L, 0L, line.text))
        val ja = isJapanese && line.text.any { isKana(it) || isHan(it) }
        val out = if (ja) japaneseWords(words) else plainWords(words)
        val text = out.joinToString("") { it.text }.replace(Regex("\\s+"), " ").trim()
        if (text.isEmpty() || text.equals(line.text.trim(), ignoreCase = true)) return line
        return line.copy(romanization = text, romanWords = if (timed) out else emptyList())
    }

    private fun plainWords(words: List<Word>): List<Word> = words.map { w ->
        val source = w.text.trim()
        val roman = when {
            source.none(::needsRoman) -> source
            else -> source.split(' ').joinToString(" ") { romanizeOne(it) }
        }
        val space = w.text.endsWith(" ") || source.any(::isHan)
        w.copy(text = if (space) "$roman " else roman)
    }

    private fun romanizeOne(s: String): String = when {
        s.none(::needsRoman) -> s
        s.any { it in '\uAC00'..'\uD7A3' } -> hangul(s)
        s.any { it in '\u0400'..'\u04FF' } -> cyrillic(s)
        else -> other(s) ?: s
    }

    private fun japaneseWords(words: List<Word>): List<Word> {
        val full = words.joinToString("") { it.text }
        val offsets = IntArray(words.size)
        for (i in 1 until words.size) offsets[i] = offsets[i - 1] + words[i - 1].text.length

        // Time of a character edge; a timed span holding several characters is divided evenly.
        fun time(char: Int, isEnd: Boolean): Long {
            val probe = if (isEnd) char - 1 else char
            var i = offsets.indexOfLast { it <= probe }
            if (i < 0) i = 0
            val w = words[i]
            val length = w.text.trimEnd().length.coerceAtLeast(1)
            val end = if (w.endMs > w.startMs) w.endMs
            else words.getOrNull(i + 1)?.startMs ?: (w.startMs + 400)
            val at = (char - offsets[i]).coerceIn(0, length)
            return w.startMs + (end - w.startMs) * at / length
        }

        val groups = ArrayList<MutableList<JaToken>>()
        for (t in japanese(full)) {
            if (full.substring(t.start, t.end).isBlank()) continue
            val last = groups.lastOrNull()
            val joins = last != null && last.last().end == t.start &&
                (t.attach || last.last().kana.endsWith('ッ') || last.last().kana.endsWith('っ'))
            if (joins) last!!.add(t) else groups.add(mutableListOf(t))
        }

        return groups.map { g ->
            val first = g.first()
            val kana = g.joinToString("") { it.kana }
            val roman = when {
                g.size == 1 && first.particle && kana == "ハ" -> "wa"
                g.size == 1 && first.particle && kana == "ヘ" -> "e"
                g.size == 1 && first.particle && kana == "ヲ" -> "o"
                else -> kanaToRomaji(kana).split(' ').joinToString(" ") { romanizeOne(it) }
            }
            Word(time(first.start, false), time(g.last().end, true), "$roman ")
        }
    }

    /** Untimed romanization from a source: share out the line's timing by length (approximate). */
    private fun spread(roman: String, words: List<Word>): List<Word> {
        if (words.isEmpty()) return emptyList()
        val parts = roman.split(' ').filter { it.isNotEmpty() }
        val total = parts.sumOf { it.length }
        val sung = words.sumOf { it.text.length }
        if (total == 0 || sung == 0) return emptyList()

        fun time(fraction: Double): Long {
            var left = fraction * sung
            for ((i, w) in words.withIndex()) {
                val end = if (w.endMs > w.startMs) w.endMs
                else words.getOrNull(i + 1)?.startMs ?: (w.startMs + 400)
                if (left <= w.text.length) {
                    return w.startMs + ((end - w.startMs) * left / w.text.length).toLong()
                }
                left -= w.text.length
            }
            return words.last().let { maxOf(it.endMs, it.startMs) }
        }

        var done = 0
        return parts.map { p ->
            val start = time(done.toDouble() / total)
            done += p.length
            Word(start, time(done.toDouble() / total), "$p ")
        }
    }

    companion object {
        fun isKana(c: Char) = c in '\u3041'..'\u3096' || c in '\u30A1'..'\u30FA'
        fun isHan(c: Char) = c in '\u4E00'..'\u9FFF' || c in '\u3400'..'\u4DBF'

        /** A letter outside the Latin script (accented Latin letters stay as they are). */
        fun needsRoman(c: Char) = c.isLetter() && c.code >= 0x370 && c.code !in 0x1E00..0x1EFF &&
            c.code !in 0xFF21..0xFF5A

        private val KANA: Map<String, String> = buildMap {
            fun row(kana: String, roman: String) {
                val r = roman.split(' ')
                kana.forEachIndexed { i, c -> put(c.toString(), r[i]) }
            }
            row("アイウエオ", "a i u e o")
            row("カキクケコ", "ka ki ku ke ko")
            row("サシスセソ", "sa shi su se so")
            row("タチツテト", "ta chi tsu te to")
            row("ナニヌネノ", "na ni nu ne no")
            row("ハヒフヘホ", "ha hi fu he ho")
            row("マミムメモ", "ma mi mu me mo")
            row("ヤユヨ", "ya yu yo")
            row("ラリルレロ", "ra ri ru re ro")
            row("ワヰヱヲン", "wa i e o n")
            row("ガギグゲゴ", "ga gi gu ge go")
            row("ザジズゼゾ", "za ji zu ze zo")
            row("ダヂヅデド", "da ji zu de do")
            row("バビブベボ", "ba bi bu be bo")
            row("パピプペポ", "pa pi pu pe po")
            row("ァィゥェォャュョヮヴ", "a i u e o ya yu yo wa vu")
        }

        fun kanaToRomaji(input: String): String {
            val s = input.map { if (it in '\u3041'..'\u3096') it + 0x60 else it }.joinToString("")
            val out = StringBuilder()
            var double = false
            var i = 0
            while (i < s.length) {
                val c = s[i]
                if (c == 'ッ') {
                    double = true
                    i++
                    continue
                }
                if (c == 'ー') {
                    out.lastOrNull()?.takeIf { it in "aiueo" }?.let { out.append(it) }
                    i++
                    continue
                }
                var r = KANA[c.toString()]
                if (r == null) {
                    out.append(c)
                    double = false
                    i++
                    continue
                }
                val small = s.getOrNull(i + 1)
                if (small != null && small in "ャュョ" && r.length > 1 && r.endsWith("i")) {
                    val vowel = KANA.getValue(small.toString()).substring(1)
                    r = if (r == "shi" || r == "chi" || r == "ji") r.dropLast(1) + vowel
                    else r.dropLast(1) + "y" + vowel
                    i++
                } else if (small != null && small in "ァィゥェォ" && c !in "ァィゥェォ") {
                    val vowel = KANA.getValue(small.toString())
                    r = if (c == 'ウ') "w$vowel" else r.dropLast(1) + vowel
                    i++
                }
                if (double) {
                    out.append(if (r.startsWith("ch")) "t" else r.take(1))
                    double = false
                }
                out.append(r)
                i++
            }
            return out.toString()
        }

        private val LEAD = "g,kk,n,d,tt,r,m,b,pp,s,ss,,j,jj,ch,k,t,p,h".split(',')
        private val VOWEL = ("a,ae,ya,yae,eo,e,yeo,ye,o,wa,wae,oe,yo,u,wo,we,wi,yu,eu,ui,i").split(',')
        private val TAIL = ",k,k,k,n,n,n,t,l,k,m,l,l,l,p,l,m,p,p,t,t,ng,t,t,k,t,p,t".split(',')

        /** Revised Romanization, syllable by syllable (sound changes between syllables ignored). */
        fun hangul(s: String): String = buildString {
            for (c in s) {
                if (c in '\uAC00'..'\uD7A3') {
                    val n = c.code - 0xAC00
                    append(LEAD[n / 588]).append(VOWEL[n % 588 / 28]).append(TAIL[n % 28])
                } else append(c)
            }
        }

        private val CYRILLIC: Map<Char, String> = run {
            val letters = "абвгдежзийклмнопрстуфхцчшщъыьэюяёєіїґў"
            val roman = ("a,b,v,g,d,e,zh,z,i,y,k,l,m,n,o,p,r,s,t,u,f,kh,ts,ch,sh,shch,,y,,e,yu,ya," +
                "yo,ye,i,yi,g,u").split(',')
            letters.indices.associate { letters[it] to roman[it] }
        }

        fun cyrillic(s: String): String = buildString {
            for (c in s) {
                val r = CYRILLIC[c.lowercaseChar()]
                if (r == null) append(c)
                else if (c.isUpperCase()) append(r.replaceFirstChar { it.uppercase() })
                else append(r)
            }
        }
    }
}
