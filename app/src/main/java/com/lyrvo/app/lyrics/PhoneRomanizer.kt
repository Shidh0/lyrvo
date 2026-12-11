package com.lyrvo.app.lyrics

import android.icu.text.Transliterator
import android.os.Build
import com.atilika.kuromoji.ipadic.Tokenizer

/** [Romanizer] wired to the offline Japanese dictionary and Android's ICU transliterator. */
object PhoneRomanizer {
    // Loading the dictionary takes a moment, so it only happens for the first Japanese song.
    private val tokenizer by lazy { Tokenizer() }

    private val icu: Transliterator? by lazy {
        if (Build.VERSION.SDK_INT >= 29) Transliterator.getInstance("Any-Latin; Latin-ASCII") else null
    }

    private val romanizer = Romanizer(
        japanese = ::tokens,
        other = { text -> if (Build.VERSION.SDK_INT >= 29) icu?.transliterate(text) else null },
    )

    /** Slow on first use: call off the main thread. */
    @Synchronized
    fun fill(lines: List<LyricLine>): List<LyricLine> = try {
        romanizer.fill(lines)
    } catch (e: Throwable) {
        lines // for example, not enough memory for the dictionary
    }

    private fun tokens(text: String): List<JaToken> = tokenizer.tokenize(text).map { t ->
        val pos = t.partOfSpeechLevel1
        val reading = t.reading
        JaToken(
            start = t.position,
            end = t.position + t.surface.length,
            kana = if (reading == null || reading == "*") t.surface else reading,
            attach = pos == "助動詞" || t.partOfSpeechLevel2 == "接続助詞",
            particle = pos == "助詞",
        )
    }
}
