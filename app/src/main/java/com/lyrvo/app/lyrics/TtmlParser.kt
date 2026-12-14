package com.lyrvo.app.lyrics

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader

/**
 * Tolerant TTML reader: every <p> becomes a line; timed <span>s inside it become words.
 * Whitespace text between spans marks a word boundary (stored as a trailing space).
 * Translations and romanizations are kept apart from the sung text. They are read from inline
 * x-translation / x-roman spans, or from <translations> / <transliterations> blocks in the head
 * that point at a line with for="L1". One language each (English preferred for translations).
 */
object TtmlParser {
    private val WHITESPACE = Regex("\\s+")

    fun parse(raw: String): List<LyricLine> {
        val lines = ArrayList<LyricLine>()
        try {
            val parser = Xml.newPullParser()
            parser.setInput(StringReader(raw))

            var inP = false
            var pBegin = -1L
            var pEnd = -1L
            val pText = StringBuilder()
            val words = ArrayList<Word>()
            var spanDepth = 0
            var skipDepth = 0
            var timedDepth = -1 // depth of the open span that carries the current word's timing
            var bgDepth = -1 // depth of the open background-vocal (x-bg) span, or -1
            var spanBegin = -1L
            var spanEnd = -1L
            val spanText = StringBuilder()

            // Inline side text of the current line.
            var skipRole = ""
            val inlineTranslation = StringBuilder()
            val inlineRoman = StringBuilder()
            var haveTranslation = false
            var haveRoman = false
            var pKey: String? = null
            var pAgent: String? = null
            val agentOrder = ArrayList<String>()

            // Side text from the head, by line key.
            val headTranslations = HashMap<String, String>()
            val headRomans = HashMap<String, String>()
            var translationLang: String? = null
            var romanLang: String? = null
            var block = "" // "translation" or "transliteration" while inside one
            var takeBlock = false
            var textKey: String? = null
            val sideText = StringBuilder()

            // Timed syllables of romanization, inline or from the head.
            val inlineWords = TimedText()
            val sideWords = TimedText()
            val headRomanWords = HashMap<String, List<Word>>()

            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG) {
                    val tag = localName(parser.name)
                    if (tag == "translation" || tag == "transliteration") {
                        block = tag
                        val lang = attr(parser, "lang").orEmpty()
                        takeBlock = if (tag == "translation") {
                            val take = translationLang == null ||
                                (lang.startsWith("en") && translationLang?.startsWith("en") != true)
                            if (take) {
                                translationLang = lang
                                headTranslations.clear()
                            }
                            take
                        } else {
                            val take = romanLang == null
                            if (take) romanLang = lang
                            take
                        }
                    } else if (tag == "text" && block.isNotEmpty()) {
                        textKey = attr(parser, "for")
                        sideText.setLength(0)
                        sideWords.reset()
                    } else if (tag == "span" && textKey != null) {
                        sideWords.open(parseTime(attr(parser, "begin")), parseTime(attr(parser, "end")))
                    } else if (tag == "p") {
                        inP = true
                        pKey = attr(parser, "key")
                        pAgent = attr(parser, "agent")
                        inlineTranslation.setLength(0)
                        inlineRoman.setLength(0)
                        haveTranslation = false
                        haveRoman = false
                        inlineWords.reset()
                        pBegin = parseTime(parser.getAttributeValue(null, "begin"))
                        pEnd = parseTime(parser.getAttributeValue(null, "end"))
                        pText.setLength(0)
                        words.clear()
                        spanDepth = 0
                        skipDepth = 0
                        timedDepth = -1
                        bgDepth = -1
                    } else if (tag == "span" && inP) {
                        val role = attr(parser, "role")
                        if (skipDepth > 0) {
                            skipDepth++
                            if (skipRole == "x-roman") {
                                inlineWords.open(parseTime(attr(parser, "begin")), parseTime(attr(parser, "end")))
                            }
                        } else if (role == "x-translation" || role == "x-roman") {
                            skipDepth = 1
                            // Only the line's own side text, once; not the background vocal's.
                            skipRole = when {
                                spanDepth > 0 -> ""
                                role == "x-translation" && !haveTranslation -> role
                                role == "x-roman" && !haveRoman -> role
                                else -> ""
                            }
                        } else {
                            // A span with its own begin time is one word. A wrapper without one (the x-bg
                            // background-vocal span) only holds timed spans, and those become the words.
                            if (role == "x-bg" && bgDepth < 0) bgDepth = spanDepth + 1
                            if (timedDepth < 0) {
                                val begin = parseTime(parser.getAttributeValue(null, "begin"))
                                if (begin >= 0) {
                                    spanBegin = begin
                                    spanEnd = parseTime(parser.getAttributeValue(null, "end"))
                                    spanText.setLength(0)
                                    timedDepth = spanDepth + 1
                                }
                            }
                            spanDepth++
                        }
                    } else if (tag == "br" && inP && skipDepth == 0) {
                        pText.append(' ')
                    }
                } else if (event == XmlPullParser.TEXT) {
                    if (textKey != null) {
                        sideText.append(parser.text)
                        sideWords.text(parser.text)
                    } else if (inP && skipDepth > 0) {
                        if (skipRole == "x-translation") inlineTranslation.append(parser.text)
                        if (skipRole == "x-roman") {
                            inlineRoman.append(parser.text)
                            inlineWords.text(parser.text)
                        }
                    } else if (inP) {
                        val t = parser.text
                        pText.append(t)
                        if (timedDepth >= 0) {
                            spanText.append(t)
                        } else if (words.isNotEmpty() && !t.contains('\n') && t.contains(' ')) {
                            // a space between two timed spans = word boundary
                            val last = words[words.size - 1]
                            if (!last.text.endsWith(" ")) {
                                words[words.size - 1] = last.copy(text = last.text + " ")
                            }
                        }
                    }
                } else if (event == XmlPullParser.END_TAG) {
                    val tag = localName(parser.name)
                    if (tag == "span" && textKey != null) {
                        sideWords.close()
                    } else if (tag == "text" && textKey != null) {
                        val value = WHITESPACE.replace(sideText.toString(), " ").trim()
                        val key = textKey
                        if (takeBlock && key != null && value.isNotEmpty()) {
                            if (block == "translation") headTranslations[key] = value
                            else {
                                headRomans[key] = value
                                headRomanWords[key] = sideWords.words()
                            }
                        }
                        textKey = null
                    } else if (tag == "translation" || tag == "transliteration") {
                        block = ""
                    } else if (tag == "span" && inP) {
                        if (skipDepth > 0) {
                            skipDepth--
                            if (skipDepth > 0 && skipRole == "x-roman") inlineWords.close()
                            if (skipDepth == 0) {
                                if (skipRole == "x-translation") haveTranslation = true
                                if (skipRole == "x-roman") haveRoman = true
                                skipRole = ""
                            }
                        } else if (spanDepth > 0) {
                            if (spanDepth == timedDepth) {
                                val t = WHITESPACE.replace(spanText.toString(), " ")
                                if (t.isNotBlank()) words.add(Word(spanBegin, spanEnd, t, bg = bgDepth >= 0))
                                timedDepth = -1
                            }
                            if (spanDepth == bgDepth) bgDepth = -1
                            spanDepth--
                        }
                    } else if (tag == "p" && inP) {
                        inP = false
                        val text = WHITESPACE.replace(pText.toString(), " ").trim()
                        val begin = if (pBegin >= 0) pBegin else (words.firstOrNull()?.startMs ?: -1L)
                        val translation = sideValue(inlineTranslation, headTranslations[pKey ?: ""], text)
                        val roman = sideValue(inlineRoman, headRomans[pKey ?: ""], text)
                        val romanWords = when {
                            roman == null -> emptyList()
                            inlineRoman.isNotBlank() -> inlineWords.words()
                            else -> headRomanWords[pKey ?: ""].orEmpty()
                        }
                        // The second singer seen in the file goes on the right; everyone else on the left.
                        val agent = pAgent?.let { a ->
                            var i = agentOrder.indexOf(a)
                            if (i < 0) {
                                agentOrder.add(a)
                                i = agentOrder.lastIndex
                            }
                            if (i == 1) 1 else 0
                        } ?: 0
                        if (begin >= 0) {
                            lines.add(
                                LyricLine(begin, text, pEnd, tidyWords(words), translation, roman, romanWords, agent),
                            )
                        }
                    }
                }
                event = parser.next()
            }
        } catch (e: Exception) {
            // malformed TTML: keep whatever was parsed
        }
        return lines.sortedBy { it.timeMs }
    }

    /** Collects the timed spans of a side text; a space between spans ends a word. */
    private class TimedText {
        private val out = ArrayList<Word>()
        private val open = ArrayList<Pair<Long, Long>>()
        private val buffer = StringBuilder()

        fun reset() {
            out.clear()
            open.clear()
            buffer.setLength(0)
        }

        fun open(begin: Long, end: Long) {
            if (begin >= 0) buffer.setLength(0)
            open.add(begin to end)
        }

        fun text(t: String) {
            if (open.any { it.first >= 0 }) {
                buffer.append(t)
            } else if (out.isNotEmpty() && !t.contains('\n') && t.contains(' ')) {
                val last = out.last()
                if (!last.text.endsWith(" ")) out[out.lastIndex] = last.copy(text = last.text + " ")
            }
        }

        fun close() {
            val (begin, end) = (if (open.isEmpty()) null else open.removeAt(open.lastIndex)) ?: return
            if (begin >= 0 && buffer.isNotBlank()) {
                out.add(Word(begin, end, WHITESPACE.replace(buffer, " ")))
                buffer.setLength(0)
            }
        }

        fun words(): List<Word> = out.toList()
    }

    private fun tidyWords(words: List<Word>): List<Word> {
        if (words.isEmpty()) return emptyList()
        val out = words.toMutableList()
        out[0] = out[0].copy(text = out[0].text.trimStart())
        out[out.lastIndex] = out[out.lastIndex].copy(text = out[out.lastIndex].text.trimEnd())
        return out.filter { it.text.isNotEmpty() }
    }

    private fun localName(n: String): String = n.substringAfter(':')

    /** Attribute by local name, whether or not it carries a namespace prefix. */
    private fun attr(p: XmlPullParser, name: String): String? {
        for (i in 0 until p.attributeCount) {
            if (localName(p.getAttributeName(i)) == name) return p.getAttributeValue(i)
        }
        return null
    }

    /** Inline text wins over head text. Dropped when empty or identical to the sung line. */
    private fun sideValue(inline: StringBuilder, head: String?, line: String): String? {
        val own = WHITESPACE.replace(inline.toString(), " ").trim()
        val value = own.ifEmpty { head.orEmpty() }
        return value.takeIf { it.isNotEmpty() && !it.equals(line, ignoreCase = true) }
    }

    /** Handles "00:12.345", "12.345", "12.345s" and "1234ms". Returns -1 if unreadable. */
    private fun parseTime(s: String?): Long {
        val t = s?.trim().orEmpty()
        if (t.isEmpty()) return -1L
        return try {
            when {
                t.endsWith("ms") -> t.removeSuffix("ms").toDouble().toLong()
                t.endsWith("s") -> (t.removeSuffix("s").toDouble() * 1000).toLong()
                else -> {
                    var total = 0.0
                    for (part in t.split(":")) total = total * 60 + part.toDouble()
                    (total * 1000).toLong()
                }
            }
        } catch (e: NumberFormatException) {
            -1L
        }
    }
}
