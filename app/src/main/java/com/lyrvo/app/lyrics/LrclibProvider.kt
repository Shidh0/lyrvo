package com.lyrvo.app.lyrics

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

class LrclibProvider : LyricsProvider {
    override val id = "lrclib"
    override val name = "LRCLIB"
    private val base = "https://lrclib.net/api"
    private val attribution = Attribution("LRCLIB", "https://lrclib.net")

    override suspend fun fetch(query: TrackQuery): Lyrics? = withContext(Dispatchers.IO) {
        if (query.title.isBlank() || query.artist.isBlank()) return@withContext null
        var error: Exception? = null
        // A failed exact lookup must not stop the search, and a plain-only exact hit
        // should still give a synced record from the search a chance.
        val exact = try {
            getExact(query)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            error = e
            null
        }
        if (exact != null && exact.synced) return@withContext exact
        val searched = try {
            search(query)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (error == null) error = e
            null
        }
        val best = if (searched != null && (exact == null || searched.synced)) searched else exact
        val failure = error
        if (best == null && failure != null) throw failure
        best
    }

    private suspend fun getExact(q: TrackQuery): Lyrics? {
        val params = buildList {
            add("track_name" to q.title)
            add("artist_name" to q.artist)
            if (q.album.isNotBlank()) add("album_name" to q.album)
            if (q.durationSec > 0) add("duration" to q.durationSec.toString())
        }
        val body = Http.get("$base/get?${Http.query(params)}") ?: return null
        return toLyrics(JSONObject(body))
    }

    /** Fuzzy fallback. Only accepts results whose length is close to the local file's. */
    private suspend fun search(q: TrackQuery): Lyrics? {
        val params = listOf("track_name" to q.title, "artist_name" to q.artist)
        val body = Http.get("$base/search?${Http.query(params)}") ?: return null
        val arr = JSONArray(body)
        val candidates = (0 until arr.length())
            .map { arr.getJSONObject(it) }
            .filter { o ->
                q.durationSec <= 0 ||
                    abs(o.optDouble("duration", -100.0) - q.durationSec) <= 3.0
            }
            .sortedBy { o ->
                if (q.durationSec <= 0) 0.0 else abs(o.optDouble("duration", 1e9) - q.durationSec)
            }
        for (o in candidates) toLyrics(o, requireSynced = true)?.let { return it }
        for (o in candidates) toLyrics(o)?.let { return it }
        return null
    }

    private fun toLyrics(o: JSONObject, requireSynced: Boolean = false): Lyrics? {
        if (o.optBoolean("instrumental", false)) {
            if (requireSynced) return null
            val text = "♪ Instrumental ♪"
            return Lyrics(listOf(LyricLine(0L, text)), LyricsFormat.PLAIN, text, attribution)
        }
        val synced = o.strOrNull("syncedLyrics")
            ?.takeIf { it.isNotBlank() }
            ?.let { buildLyrics(it, LyricsFormat.LRC, attribution) }
        if (synced != null) return synced
        if (requireSynced) return null
        return o.strOrNull("plainLyrics")
            ?.takeIf { it.isNotBlank() }
            ?.let { buildLyrics(it, LyricsFormat.PLAIN, attribution) }
    }
}
