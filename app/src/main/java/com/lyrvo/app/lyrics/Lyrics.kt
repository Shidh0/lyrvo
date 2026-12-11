package com.lyrvo.app.lyrics

enum class LyricsFormat { LRC, TTML, PLAIN }

data class TrackQuery(
    val title: String,
    val artist: String,
    val album: String,
    val durationSec: Int,
)

data class Word(val startMs: Long, val endMs: Long, val text: String)

data class LyricLine(
    val timeMs: Long,
    val text: String,
    val endMs: Long = -1L,
    val words: List<Word> = emptyList(),
)

/** Who must be credited for a lyric. Unison requires linked credit for itself and the submitter. */
data class Attribution(
    val sourceName: String,
    val sourceUrl: String?,
    val submitterName: String? = null,
    val submitterUrl: String? = null,
)

data class Lyrics(
    val lines: List<LyricLine>,
    val format: LyricsFormat,
    val raw: String,
    val attribution: Attribution,
) {
    val synced: Boolean get() = format != LyricsFormat.PLAIN
    val source: String get() = attribution.sourceName
}

/** One class per lyrics source. Return null for "not found"; throw IOException on network errors. */
interface LyricsProvider {
    val id: String
    val name: String
    suspend fun fetch(query: TrackQuery): Lyrics?
}

sealed interface LyricsResult {
    data class Found(val lyrics: Lyrics) : LyricsResult
    data object NotFound : LyricsResult
    data object Error : LyricsResult
}
