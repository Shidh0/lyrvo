package com.lyrvo.app.lyrics

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import kotlin.math.abs

/**
 * AMLL TTML DB (https://github.com/amll-dev/amll-ttml-db): a community collection of word-by-word TTML lyrics,
 * released under CC0 (public domain). Local files carry no platform ids, so the song is matched on the phone
 * against the database's index (about 1.7 MB, kept on the phone and refreshed at most once a day). Nothing
 * about your songs is sent: only the index and then the one lyric file that matches are downloaded.
 */
class AmllProvider(context: Context) : LyricsProvider {
    override val id = "amll"
    override val name = "AMLL TTML DB"
    override val description = "Public-domain word-by-word lyrics made by a community. Your song is matched on " +
        "your phone, so nothing about it is sent. Mostly Japanese, Chinese and game music, plus some pop."

    // Matching is local and already cleans the title, so one try is enough.
    override val maxTries: Int get() = 1

    private val dir = context.filesDir
    private val prefs = context.getSharedPreferences("lyrvo_amll", Context.MODE_PRIVATE)
    private val indexFile = File(dir, "amll-index.jsonl")
    private val mutex = Mutex()
    private var index: Index? = null
    private var loadedAt = 0L

    private class Entry(val file: String, val artists: List<String>, val author: String?, val order: Int)

    private class Index(val byTitle: Map<String, List<Entry>>) {
        /** Newest version first. A file without an artist tag only matches when its length can be checked. */
        fun candidates(q: TrackQuery): List<Entry> {
            val hits = byTitle[MetadataCleaner.titleKey(q.title)].orEmpty()
            val fitting = if (q.artist.isBlank()) {
                if (q.durationSec <= 0 || hits.map { it.artists.sorted() }.distinct().size > 1) emptyList() else hits
            } else {
                hits.filter { e -> e.artists.any { MetadataCleaner.sameArtist(q.artist, it) } }
            }
            return fitting.sortedByDescending { it.order }.distinctBy { it.file }.take(3)
        }
    }

    override suspend fun fetch(query: TrackQuery): Lyrics? = withContext(Dispatchers.IO) {
        if (query.title.isBlank()) return@withContext null
        for (e in loadIndex().candidates(query)) {
            val raw = download(e.file) ?: continue
            if (!lengthFits(raw, query.durationSec)) continue
            val attribution = Attribution(
                sourceName = "AMLL TTML DB",
                sourceUrl = HOME,
                submitterName = e.author,
                submitterUrl = e.author?.let { "https://github.com/" + URLEncoder.encode(it, "UTF-8") },
            )
            val lyrics = buildLyrics(AmllSpacing.repair(raw), LyricsFormat.TTML, attribution)
            if (lyrics != null) return@withContext lyrics
        }
        null
    }

    private suspend fun loadIndex(): Index = mutex.withLock {
        val now = System.currentTimeMillis()
        val cached = index
        if (cached != null && now - loadedAt < DAY_MS) return@withLock cached
        refreshFile(now)
        val fresh = try {
            parse(indexFile.readText())
        } catch (e: Exception) {
            indexFile.delete()
            throw IOException("the AMLL index could not be read")
        }
        index = fresh
        loadedAt = now
        fresh
    }

    /** Downloads the index when there is none or the copy is over a day old; an old copy is kept if offline. */
    private suspend fun refreshFile(now: Long) {
        val have = indexFile.exists()
        if (have && now - prefs.getLong("checked", 0L) < DAY_MS) return
        val etag = if (have) prefs.getString("etag", null) else null
        try {
            val reply = Http.getReply(INDEX_URL, if (etag != null) mapOf("If-None-Match" to etag) else emptyMap())
            when {
                reply.code == 304 -> prefs.edit().putLong("checked", now).apply()
                reply.code in 200..299 && reply.body.isNotBlank() -> {
                    val tmp = File(dir, "amll-index.tmp")
                    tmp.writeText(reply.body)
                    if (!tmp.renameTo(indexFile)) {
                        indexFile.delete()
                        if (!tmp.renameTo(indexFile)) throw IOException("could not save the AMLL index")
                    }
                    prefs.edit().putLong("checked", now).putString("etag", reply.etag).apply()
                }
                !have -> throw IOException("AMLL index: HTTP ${reply.code}")
            }
        } catch (e: IOException) {
            if (!have) throw e
        }
    }

    private fun parse(text: String): Index {
        val map = HashMap<String, MutableList<Entry>>()
        var order = 0
        for (line in text.lineSequence()) {
            if (line.isBlank()) continue
            val o = try {
                JSONObject(line)
            } catch (e: JSONException) {
                continue
            }
            val file = o.optString("rawLyricFile", "")
            val meta = o.optJSONArray("metadata") ?: continue
            if (file.isEmpty()) continue
            val titles = ArrayList<String>()
            val artists = ArrayList<String>()
            var author: String? = null
            for (i in 0 until meta.length()) {
                val pair = meta.optJSONArray(i) ?: continue
                val values = pair.optJSONArray(1) ?: continue
                val list = (0 until values.length()).map { values.optString(it) }.filter { it.isNotBlank() }
                when (pair.optString(0)) {
                    "musicName" -> titles += list
                    "artists" -> artists += list
                    "ttmlAuthorGithubLogin" -> author = list.firstOrNull()
                }
            }
            if (titles.isEmpty()) continue
            val entry = Entry(file, artists, author, order++)
            for (key in titles.map { MetadataCleaner.titleKey(it) }.filter { it.isNotEmpty() }.toSet()) {
                map.getOrPut(key) { ArrayList() }.add(entry)
            }
        }
        return Index(map)
    }

    private suspend fun download(file: String): String? {
        val reply = Http.getReply(RAW + URLEncoder.encode(file, "UTF-8"))
        return when {
            reply.code in 200..299 -> reply.body
            reply.code == 404 -> null
            else -> throw IOException("AMLL file: HTTP ${reply.code}")
        }
    }

    /** The file says how long the song is (<body dur="03:14.127">); versions of a song differ, so check it. */
    private fun lengthFits(raw: String, durationSec: Int): Boolean {
        if (durationSec <= 0) return true
        val text = BODY_DUR.find(raw)?.groupValues?.get(1) ?: return true
        val seconds = clockSeconds(text) ?: return true
        return abs(seconds - durationSec) <= 3.0
    }

    private fun clockSeconds(s: String): Double? =
        try {
            var total = 0.0
            for (part in s.trim().split(":")) total = total * 60 + part.toDouble()
            total
        } catch (e: NumberFormatException) {
            null
        }

    private companion object {
        const val HOME = "https://github.com/amll-dev/amll-ttml-db"
        const val BASE = "https://raw.githubusercontent.com/amll-dev/amll-ttml-db/main/"
        const val INDEX_URL = BASE + "metadata/raw-lyrics-index.jsonl"
        const val RAW = BASE + "raw-lyrics/"
        const val DAY_MS = 24L * 60 * 60 * 1000
        val BODY_DUR = Regex("<body[^>]*\\bdur=\"([^\"]+)\"")
    }
}

/**
 * Some AMLL files put nothing between words at all (`Couldn` `'` `t` `beat` `her`). When a file has no space
 * marker anywhere, a space is added between two neighbouring spans when both sides are Latin letters or digits.
 * Files that already mark their spaces (a space between spans, or inside one) are left alone.
 */
internal object AmllSpacing {
    private val MARKER = Regex("</span>[ \\t]+<span|[ \\t]</span>")
    private val GLUED = Regex(
        "(?<=[A-Za-z0-9\\u00C0-\\u024F])</span>(?=<span\\b[^>]*>[A-Za-z0-9\\u00C0-\\u024F])",
    )

    fun repair(raw: String): String = if (MARKER.containsMatchIn(raw)) raw else GLUED.replace(raw, "</span> ")
}
