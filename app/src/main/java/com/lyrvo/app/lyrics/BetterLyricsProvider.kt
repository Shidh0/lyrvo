package com.lyrvo.app.lyrics

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException

/**
 * Request code shared by the three Better Lyrics API routes (docs: https://docs.betterlyrics.org).
 * The API is free; limits are per IP address and answered with 429, so after a 429 every route
 * rests for a minute instead of hammering the server.
 */
internal object BetterLyricsApi {
    const val BASE = "https://api.betterlyrics.org"
    const val HOME = "https://better-lyrics.boidu.dev"
    private const val PAUSE_MS = 60_000L

    @Volatile
    private var pausedUntil = 0L

    fun url(path: String, q: TrackQuery): String {
        val params = buildList {
            add("s" to q.title)
            add("a" to q.artist)
            if (q.album.isNotBlank()) add("al" to q.album)
            if (q.durationSec > 0) add("d" to q.durationSec.toString())
        }
        return "$BASE$path?${Http.query(params)}"
    }

    /**
     * Returns the body, or null when the API has nothing for this song. 401 means "not cached and the server
     * wants a key" (keys are not issued to new users), 503 means "cache-only mode" and 404 means nothing found.
     * Any other error status is read for its message: the KuGou and QQ routes answer a song they cannot find with
     * a JSON body like {"error":"kugou: no songs found for: ..."}, whatever the status code is.
     */
    suspend fun get(url: String): String? {
        val now = System.currentTimeMillis()
        if (now < pausedUntil) {
            throw IOException("resting for ${(pausedUntil - now) / 1000} s after HTTP 429 (too many requests)")
        }
        val reply = Http.getReply(url)
        val code = reply.code
        return when {
            code in 200..299 -> reply.body
            code == 401 || code == 404 || code == 503 -> null
            code == 429 -> {
                pausedUntil = System.currentTimeMillis() + PAUSE_MS
                throw IOException("HTTP 429: too many requests, try again later")
            }
            nothingFound(errorMessage(reply.body)) -> null
            else -> {
                val message = errorMessage(reply.body)
                throw IOException("HTTP $code" + if (message.isBlank()) "" else ": " + message.take(120))
            }
        }
    }

    private fun errorMessage(body: String): String =
        try {
            JSONObject(body).optString("error", "")
        } catch (e: JSONException) {
            ""
        }

    private fun nothingFound(message: String): Boolean {
        val m = message.lowercase()
        return "no songs found" in m || "not found" in m || "no lyrics" in m
    }

    fun json(body: String): JSONObject =
        try {
            JSONObject(body)
        } catch (e: JSONException) {
            throw IOException("unexpected reply (not JSON)")
        }
}

internal abstract class BetterLyricsRoute(
    override val id: String,
    override val name: String,
    override val description: String,
    override val defaultEnabled: Boolean,
    private val path: String,
    private val field: String,
    private val format: LyricsFormat,
    private val credit: String,
) : LyricsProvider {
    override val maxTries: Int get() = 2

    override suspend fun fetch(query: TrackQuery): Lyrics? = withContext(Dispatchers.IO) {
        if (query.title.isBlank() || query.artist.isBlank()) return@withContext null
        val body = BetterLyricsApi.get(BetterLyricsApi.url(path, query)) ?: return@withContext null
        val text = BetterLyricsApi.json(body).strOrNull(field)?.takeIf { it.isNotBlank() }
            ?: return@withContext null
        buildLyrics(text, format, Attribution(credit, BetterLyricsApi.HOME))
    }
}

/** Syllable-timed lyrics (TTML). Only songs that someone already played with Better Lyrics are available. */
internal class BetterLyricsProvider : BetterLyricsRoute(
    id = "betterlyrics",
    name = "Better Lyrics",
    description = "Word-by-word lyrics for songs other people already played with Better Lyrics. " +
        "Matches on album and song length too, so it finds fewer songs than the others.",
    defaultEnabled = true,
    path = "/getLyrics",
    field = "ttml",
    format = LyricsFormat.TTML,
    credit = "Better Lyrics",
) {
    override val usesAlbum: Boolean get() = true
}

/** Line-timed lyrics from KuGou Music, relayed by the Better Lyrics API. */
internal class BetterLyricsKugouProvider : BetterLyricsRoute(
    id = "betterlyrics-kugou",
    name = "Better Lyrics · KuGou",
    description = "Line-by-line lyrics from KuGou Music through the Better Lyrics API (not an official KuGou " +
        "service). Wide coverage, good for Asian songs. Off until you turn it on.",
    defaultEnabled = false,
    path = "/kugou/getLyrics",
    field = "lyrics",
    format = LyricsFormat.LRC,
    credit = "Better Lyrics (KuGou)",
)

/** Word-timed lyrics from QQ Music, relayed by the Better Lyrics API. */
internal class BetterLyricsQqProvider : BetterLyricsRoute(
    id = "betterlyrics-qq",
    name = "Better Lyrics · QQ Music",
    description = "Word-by-word lyrics from QQ Music through the Better Lyrics API (not an official QQ Music " +
        "service). Good for Asian songs. Off until you turn it on.",
    defaultEnabled = false,
    path = "/qq/getLyrics",
    field = "lyrics",
    format = LyricsFormat.QRC,
    credit = "Better Lyrics (QQ Music)",
)
