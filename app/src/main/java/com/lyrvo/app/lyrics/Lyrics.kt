package com.lyrvo.app.lyrics

enum class LyricsFormat { LRC, TTML, PLAIN, LYRICSFILE, ENHANCED_LRC, QRC }

data class TrackQuery(
    val title: String,
    val artist: String,
    val album: String,
    val durationSec: Int,
)

/** One timed word or syllable. [bg] marks a background vocal (a second voice, shown smaller). */
data class Word(val startMs: Long, val endMs: Long, val text: String, val bg: Boolean = false)

data class LyricLine(
    val timeMs: Long,
    val text: String,
    val endMs: Long = -1L,
    val words: List<Word> = emptyList(),
    val translation: String? = null,
    val romanization: String? = null,
    val romanWords: List<Word> = emptyList(),
    /** 0 = main singer (left); 1 = the second singer of a duet (shown on the right). */
    val agent: Int = 0,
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
    /** Which track a title-only search matched, for example "Song – Artist · Album · 3:45". */
    val match: String? = null,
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

    /** One short line under the name in Settings: what the source is, and any warning. */
    val description: String get() = ""

    /** False for sources that relay other services: they stay off until the user turns them on. */
    val defaultEnabled: Boolean get() = true

    /** True when the source also matches on the album, so the file's own album tag is sent to it too. */
    val usesAlbum: Boolean get() = false

    /** How many query variants to send per song; keeps rate-limited sources from being hammered. */
    val maxTries: Int get() = Int.MAX_VALUE

    /** True when [searchTitle] works with a title alone (no artist). */
    val searchesByTitle: Boolean get() = false

    /** Manual search with only a title. Several tracks may match, so this returns a list. */
    suspend fun searchTitle(title: String): List<Lyrics> = emptyList()

    /**
     * Automatic title-only lookup for songs whose normal lookups found nothing, or that have no artist tag.
     * It must not guess: return null unless the title, the length and (when given) the artist all fit.
     */
    suspend fun fetchByTitle(title: String, artistHint: String, durationSec: Int): Lyrics? = null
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

/** Moves a lyric in time. Positive = later. Never goes below 0. */
fun Word.shifted(deltaMs: Long): Word =
    copy(startMs = (startMs + deltaMs).coerceAtLeast(0L), endMs = (endMs + deltaMs).coerceAtLeast(0L))

fun LyricLine.shifted(deltaMs: Long): LyricLine = copy(
    timeMs = (timeMs + deltaMs).coerceAtLeast(0L),
    endMs = if (endMs >= 0L) (endMs + deltaMs).coerceAtLeast(0L) else endMs,
    words = words.map { it.shifted(deltaMs) },
    romanWords = romanWords.map { it.shifted(deltaMs) },
)

fun List<LyricLine>.shifted(deltaMs: Long): List<LyricLine> =
    if (deltaMs == 0L) this else map { it.shifted(deltaMs) }
