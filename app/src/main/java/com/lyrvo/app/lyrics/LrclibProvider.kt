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
    override val description = "Open community database of synced lyrics (lrclib.net)."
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

    override val searchesByTitle = true

    /** Title-only search: /api/search with just track_name (the artist is optional there). */
    override suspend fun searchTitle(title: String): List<Lyrics> = withContext(Dispatchers.IO) {
        if (title.isBlank()) return@withContext emptyList()
        val body = Http.get("$base/search?${Http.query(listOf("track_name" to title))}")
            ?: return@withContext emptyList()
        val arr = JSONArray(body)
        val out = ArrayList<Lyrics>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (o.optBoolean("instrumental", false)) continue
            val lyrics = toLyrics(o) ?: continue
            out += lyrics.copy(match = matchLabel(o))
        }
        out
    }

    private fun matchLabel(o: JSONObject): String {
        val names = listOfNotNull(o.strOrNull("trackName"), o.strOrNull("artistName"))
            .joinToString(" – ")
        val parts = ArrayList<String>()
        if (names.isNotEmpty()) parts += names
        o.strOrNull("albumName")?.takeIf { it.isNotBlank() }?.let { parts += it }
        val seconds = o.optDouble("duration", -1.0)
        if (seconds > 0) parts += "%d:%02d".format((seconds / 60).toInt(), (seconds % 60).toInt())
        return parts.joinToString(" · ")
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
        return pickFromSearch(params, q.durationSec) { true }?.first
    }

    /**
     * Title-only lookup. Accepts a result only when its title is the same (loosely compared), its length fits,
     * and, if the file has an artist tag, its artist shares a word with it. Needs the song length.
     */
    override suspend fun fetchByTitle(title: String, artistHint: String, durationSec: Int): Lyrics? =
        withContext(Dispatchers.IO) {
            if (title.isBlank() || durationSec <= 0) return@withContext null
            val key = MetadataCleaner.titleKey(title)
            val hit = pickFromSearch(listOf("track_name" to title), durationSec) { o ->
                MetadataCleaner.titleKey(o.strOrNull("trackName").orEmpty()) == key &&
                    (artistHint.isBlank() ||
                        MetadataCleaner.sameArtist(artistHint, o.strOrNull("artistName").orEmpty()))
            } ?: return@withContext null
            hit.first.copy(match = matchLabel(hit.second))
        }

    /** Runs /api/search and picks the closest-length result that [accept] allows, synced ones first. */
    private suspend fun pickFromSearch(
        params: List<Pair<String, String>>,
        durationSec: Int,
        accept: (JSONObject) -> Boolean,
    ): Pair<Lyrics, JSONObject>? {
        val body = Http.get("$base/search?${Http.query(params)}") ?: return null
        val arr = JSONArray(body)
        val candidates = (0 until arr.length())
            .map { arr.getJSONObject(it) }
            .filter { o ->
                (durationSec <= 0 || abs(o.optDouble("duration", -100.0) - durationSec) <= 3.0) && accept(o)
            }
            .sortedBy { o ->
                if (durationSec <= 0) 0.0 else abs(o.optDouble("duration", 1e9) - durationSec)
            }
        for (o in candidates) toLyrics(o, requireSynced = true)?.let { return it to o }
        for (o in candidates) toLyrics(o)?.let { return it to o }
        return null
    }

    private fun toLyrics(o: JSONObject, requireSynced: Boolean = false): Lyrics? {
        if (o.optBoolean("instrumental", false)) {
            if (requireSynced) return null
            val text = "♪ Instrumental ♪"
            return Lyrics(listOf(LyricLine(0L, text)), LyricsFormat.PLAIN, text, attribution)
        }
        // Word timing: LRCLIB's lyricsfile is richer than its line-synced copy.
        if (o.optBoolean("hasWordSync", false)) {
            o.strOrNull("lyricsfile")
                ?.let { buildLyrics(it, LyricsFormat.LYRICSFILE, attribution) }
                ?.takeIf { it.hasWordTiming }
                ?.let { return it }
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
