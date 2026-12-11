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
    val translation: String? = null,
    val romanization: String? = null,
    val romanWords: List<Word> = emptyList(),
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
    val hasWordTiming: Boolean get() = lines.any { it.words.isNotEmpty() }
}

/** One class per lyrics source. Return null for "not found"; throw IOException on network errors. */
interface LyricsProvider {
    val id: String
    val name: String
    suspend fun fetch(query: TrackQuery): Lyrics?
}

enum class Outcome { WORD, LINE, PLAIN, NOT_FOUND, ERROR }

/** What one provider answered, shown on the "no lyrics" screen so problems can be diagnosed. */
data class ProviderReport(
    val provider: String,
    val outcome: Outcome,
    val detail: String = "",
    val ms: Long = 0L,
)

sealed interface LyricsResult {
    data class Found(
        val lyrics: Lyrics,
        val reports: List<ProviderReport> = emptyList(),
        val fromCache: Boolean = false,
    ) : LyricsResult

    data class NotFound(val query: TrackQuery, val reports: List<ProviderReport>) : LyricsResult
    data class Error(val query: TrackQuery, val reports: List<ProviderReport>) : LyricsResult
}

/** What a manual search found: one lyric per source that had something, plus every source's answer. */
data class ManualResult(val candidates: List<Lyrics>, val reports: List<ProviderReport>)
