package com.lyrvo.app.lyrics

import android.content.Context
import android.icu.text.Transliterator
import android.os.Build
import com.atilika.kuromoji.dict.CharacterDefinitions
import com.atilika.kuromoji.dict.ConnectionCosts
import com.atilika.kuromoji.dict.InsertedDictionary
import com.atilika.kuromoji.dict.TokenInfoDictionary
import com.atilika.kuromoji.dict.UnknownDictionary
import com.atilika.kuromoji.fst.FST
import com.atilika.kuromoji.ipadic.Tokenizer
import com.atilika.kuromoji.ipadic.compile.DictionaryEntry
import com.atilika.kuromoji.util.ResourceResolver
import java.io.File
import java.io.FileNotFoundException

/** [Romanizer] wired to the downloaded Japanese dictionary and Android's ICU transliterator. */
object PhoneRomanizer {
    @Volatile private var dictDir: File? = null
    private var tokenizer: Tokenizer? = null

    /** Call once with a context so the dictionary folder is known. */
    fun init(context: Context) {
        if (dictDir == null && DictionaryPack.installed(context)) dictDir = DictionaryPack.dir(context)
    }

    @Synchronized
    fun reset() {
        tokenizer = null
        dictDir = null
    }

    /** Reads the downloaded .bin files instead of files inside the app. */
    private class FolderBuilder(private val dir: File) : Tokenizer.Builder() {
        override fun loadDictionaries() {
            penalties = listOf(2, 3000, 7, 1700)
            resolver = ResourceResolver { name ->
                val f = File(dir, name)
                if (!f.exists()) throw FileNotFoundException(name)
                f.inputStream()
            }
            try {
                fst = FST.newInstance(resolver)
                connectionCosts = ConnectionCosts.newInstance(resolver)
                tokenInfoDictionary = TokenInfoDictionary.newInstance(resolver)
                characterDefinitions = CharacterDefinitions.newInstance(resolver)
                unknownDictionary = UnknownDictionary.newInstance(resolver, characterDefinitions, totalFeatures)
                insertedDictionary = InsertedDictionary(totalFeatures)
            } catch (e: Exception) {
                throw RuntimeException("Could not load dictionaries.", e)
            }
        }
    }

    private val icu: Transliterator? by lazy {
        if (Build.VERSION.SDK_INT >= 29) Transliterator.getInstance("Any-Latin; Latin-ASCII") else null
    }

    private val romanizer = Romanizer(
        japanese = ::tokens,
        other = { text -> if (Build.VERSION.SDK_INT >= 29) icu?.transliterate(text) else null },
    )

    /** Slow on first use: call off the main thread. Japanese lines stay as they are without the dictionary. */
    @Synchronized
    fun fill(lines: List<LyricLine>): List<LyricLine> = try {
        romanizer.fill(lines)
    } catch (e: Throwable) {
        lines // for example, not enough memory for the dictionary
    }

    private fun tokens(text: String): List<JaToken> {
        val dir = dictDir ?: return emptyList()
        val t = tokenizer ?: FolderBuilder(dir).build().also { tokenizer = it }
        return t.tokenize(text).map { token ->
            val pos = token.partOfSpeechLevel1
            val reading = token.reading
            JaToken(
                start = token.position,
                end = token.position + token.surface.length,
                kana = if (reading == null || reading == "*") token.surface else reading,
                attach = pos == "助動詞" || token.partOfSpeechLevel2 == "接続助詞",
                particle = pos == "助詞",
            )
        }
    }
}
