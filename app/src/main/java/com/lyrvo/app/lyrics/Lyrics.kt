package com.lyrvo.app.lyrics

data class TrackQuery(
    val title: String,
    val artist: String,
    val album: String,
    val durationSec: Int,
)

data class LyricLine(val timeMs: Long, val text: String)

data class Lyrics(
    val lines: List<LyricLine>,
    val synced: Boolean,
    val source: String,
    val raw: String,
)

/** One class per lyrics source. Return null for "not found"; throw IOException on network errors. */
interface LyricsProvider {
    val name: String
    suspend fun fetch(query: TrackQuery): Lyrics?
}

sealed interface LyricsResult {
    data class Found(val lyrics: Lyrics) : LyricsResult
    data object NotFound : LyricsResult
    data object Error : LyricsResult
}
