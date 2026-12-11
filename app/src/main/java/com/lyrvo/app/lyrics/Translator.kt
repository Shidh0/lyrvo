package com.lyrvo.app.lyrics

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * Machine translation through Google Translate's unofficial web endpoint (no key). It sends the
 * lyric text to Google and can stop working or rate-limit at any time. Only used after the
 * listener agrees. Results are saved on the phone.
 */
class Translator(context: Context) {
    private val dir = File(context.filesDir, "translations").apply { mkdirs() }

    /** Translations by line index. Lines that come back unchanged are left out. */
    suspend fun translate(lines: List<LyricLine>, target: String): Map<Int, String> =
        withContext(Dispatchers.IO) {
            val wanted = lines.withIndex().filter { (_, l) -> l.text.any { it.isLetter() } }
            if (wanted.isEmpty()) return@withContext emptyMap()
            val file = File(dir, hash(target + wanted.joinToString("\n") { it.value.text }) + ".json")
            readCache(file)?.let { return@withContext it }

            val result = HashMap<Int, String>()
            var chunk = ArrayList<IndexedValue<LyricLine>>()
            var size = 0
            suspend fun flush() {
                if (chunk.isEmpty()) return
                val texts = chunk.map { it.value.text.replace('\n', ' ') }
                var out = request(texts.joinToString("\n"), target).trimEnd('\n').split('\n')
                // If lines got merged or split, ask one at a time so they stay matched.
                if (out.size != texts.size) out = texts.map { request(it, target) }
                chunk.forEachIndexed { i, line ->
                    val value = out[i].trim()
                    if (value.isNotEmpty() && !same(value, line.value.text)) result[line.index] = value
                }
                chunk = ArrayList()
                size = 0
            }
            for (line in wanted) {
                if (size + line.value.text.length > CHUNK) flush()
                chunk.add(line)
                size += line.value.text.length + 1
            }
            flush()
            writeCache(file, result)
            result
        }

    private suspend fun request(text: String, target: String): String {
        val params = listOf("client" to "gtx", "sl" to "auto", "tl" to target, "dt" to "t", "q" to text)
        val body = Http.get("https://translate.googleapis.com/translate_a/single?${Http.query(params)}")
            ?: throw IOException("Translation service not found")
        try {
            val parts: JSONArray = JSONArray(body).getJSONArray(0)
            return (0 until parts.length()).joinToString("") { parts.getJSONArray(it).getString(0) }
        } catch (e: Exception) {
            throw IOException("Unexpected answer from the translation service")
        }
    }

    private fun same(a: String, b: String) =
        a.filter { it.isLetterOrDigit() }.equals(b.filter { it.isLetterOrDigit() }, ignoreCase = true)

    private fun readCache(file: File): Map<Int, String>? = try {
        if (!file.exists()) null else {
            val o = JSONObject(file.readText())
            o.keys().asSequence().associate { it.toInt() to o.getString(it) }
        }
    } catch (e: Exception) {
        null
    }

    private fun writeCache(file: File, map: Map<Int, String>) {
        try {
            val o = JSONObject()
            map.forEach { (k, v) -> o.put(k.toString(), v) }
            file.writeText(o.toString())
        } catch (e: Exception) {
            // cache is best-effort
        }
    }

    private fun hash(s: String) = MessageDigest.getInstance("SHA-1")
        .digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    private companion object {
        const val CHUNK = 500
    }
}
