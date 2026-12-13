package com.lyrvo.app.lyrics

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URLEncoder

/**
 * Unison community lyrics (https://unison.betterlyrics.org).
 * Terms: the app must show "Lyrics from Unison" linked to the song page, plus the submitter
 * linked to their curator page. See ui/Credit.kt. Rate limit: 600 requests/min/IP.
 */
class UnisonProvider : LyricsProvider {
    override val id = "unison"
    override val name = "Unison"
    override val description = "Community-made lyrics, often with word timing (from Better Lyrics)."
    private val base = "https://unison.betterlyrics.org"

    override suspend fun fetch(query: TrackQuery): Lyrics? = withContext(Dispatchers.IO) {
        if (query.title.isBlank() || query.artist.isBlank()) return@withContext null
        val params = buildList {
            add("song" to query.title)
            add("artist" to query.artist)
            if (query.album.isNotBlank()) add("album" to query.album)
            if (query.durationSec > 0) add("duration" to query.durationSec.toString())
        }
        val body = Http.get("$base/lyrics?${Http.query(params)}") ?: return@withContext null
        val root = JSONObject(body)
        if (!root.optBoolean("success", false)) return@withContext null
        val data = root.optJSONObject("data") ?: return@withContext null

        val raw = data.strOrNull("lyrics")?.takeIf { it.isNotBlank() } ?: return@withContext null
        val format = when (data.strOrNull("format")?.lowercase()) {
            "ttml" -> LyricsFormat.TTML
            "lrc" -> LyricsFormat.LRC
            "plain" -> LyricsFormat.PLAIN
            else -> return@withContext null
        }

        val videoId = data.strOrNull("videoId")
        val submitter = data.optJSONObject("submitter")
        val attribution = Attribution(
            sourceName = "Unison",
            sourceUrl = if (videoId != null) "$base/song/${enc(videoId)}" else base,
            submitterName = submitter?.strOrNull("displayName"),
            submitterUrl = submitter?.strOrNull("keyId")?.let { "$base/curator/${enc(it)}" },
        )
        buildLyrics(raw, format, attribution)
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
}
