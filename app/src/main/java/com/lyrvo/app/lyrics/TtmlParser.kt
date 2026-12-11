package com.lyrvo.app.lyrics

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader

/**
 * Tolerant TTML reader: every <p> becomes a line; timed <span>s inside it become words.
 * Whitespace text between spans marks a word boundary (stored as a trailing space).
 * Translation / romanization spans are skipped.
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
            var spanBegin = -1L
            var spanEnd = -1L
            val spanText = StringBuilder()

            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG) {
                    val tag = localName(parser.name)
                    if (tag == "p") {
                        inP = true
                        pBegin = parseTime(parser.getAttributeValue(null, "begin"))
                        pEnd = parseTime(parser.getAttributeValue(null, "end"))
                        pText.setLength(0)
                        words.clear()
                        spanDepth = 0
                        skipDepth = 0
                    } else if (tag == "span" && inP) {
                        if (skipDepth > 0 || isSkippedRole(parser)) {
                            skipDepth++
                        } else {
                            if (spanDepth == 0) {
                                spanBegin = parseTime(parser.getAttributeValue(null, "begin"))
                                spanEnd = parseTime(parser.getAttributeValue(null, "end"))
                                spanText.setLength(0)
                            }
                            spanDepth++
                        }
                    } else if (tag == "br" && inP && skipDepth == 0) {
                        pText.append(' ')
                    }
                } else if (event == XmlPullParser.TEXT) {
                    if (inP && skipDepth == 0) {
                        val t = parser.text
                        pText.append(t)
                        if (spanDepth > 0) {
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
                    if (tag == "span" && inP) {
                        if (skipDepth > 0) {
                            skipDepth--
                        } else if (spanDepth > 0) {
                            spanDepth--
                            if (spanDepth == 0 && spanBegin >= 0) {
                                val t = WHITESPACE.replace(spanText.toString(), " ")
                                if (t.isNotBlank()) words.add(Word(spanBegin, spanEnd, t))
                            }
                        }
                    } else if (tag == "p" && inP) {
                        inP = false
                        val text = WHITESPACE.replace(pText.toString(), " ").trim()
                        val begin = if (pBegin >= 0) pBegin else (words.firstOrNull()?.startMs ?: -1L)
                        if (begin >= 0) lines.add(LyricLine(begin, text, pEnd, tidyWords(words)))
                    }
                }
                event = parser.next()
            }
        } catch (e: Exception) {
            // malformed TTML: keep whatever was parsed
        }
        return lines.sortedBy { it.timeMs }
    }

    private fun tidyWords(words: List<Word>): List<Word> {
        if (words.isEmpty()) return emptyList()
        val out = words.toMutableList()
        out[0] = out[0].copy(text = out[0].text.trimStart())
        out[out.lastIndex] = out[out.lastIndex].copy(text = out[out.lastIndex].text.trimEnd())
        return out.filter { it.text.isNotEmpty() }
    }

    private fun localName(n: String): String = n.substringAfter(':')

    private fun isSkippedRole(p: XmlPullParser): Boolean {
        for (i in 0 until p.attributeCount) {
            if (localName(p.getAttributeName(i)) == "role") {
                val v = p.getAttributeValue(i)
                if (v == "x-translation" || v == "x-roman") return true
            }
        }
        return false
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
