package com.lyrvo.app.lyrics

import com.lyrvo.app.AppPrefs
import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.File
import kotlin.math.abs

/**
 * Asks every active provider at the same time, each with several cleaned versions of the tags
 * (also in parallel), then keeps the best result: word-synced > line-synced > plain.
 * Ties go to the provider listed first. Every provider's answer is recorded in the reports.
 */
class LyricsRepository(
    context: Context,
    private val registry: ProviderRegistry,
) {
    private val app = context.applicationContext

    init {
        MetadataCleaner.noise = AppPrefs.rules(app)
    }
    private val dir = File(context.filesDir, "lyrics").apply { mkdirs() }
    private val missPrefs = app.getSharedPreferences("lyrics_misses", Context.MODE_PRIVATE)

    /** [ignoreMiss]: ask the sources again even if a "not found" answer was saved for this song. */
    suspend fun load(cacheKey: String, query: TrackQuery, ignoreMiss: Boolean = false): LyricsResult =
        withContext(Dispatchers.IO) {
            // Saved lyrics of another length belong to a different file that got the same id.
            val savedLength = savedDuration(cacheKey)
            if (savedLength > 0 && query.durationSec > 0 && abs(savedLength - query.durationSec) > 3) {
                file(cacheKey).delete()
                forgetMiss(cacheKey)
            }
            readCache(cacheKey)?.let {
                return@withContext LyricsResult.Found(it, fromCache = true)
            }
            // A lossless backup from the user's lyrics folder, then a plain .lrc, beat going online.
            LyricsFolder.findBackup(app, query.title, query.artist)?.let { (entry, offset) ->
                if (restore(cacheKey, entry)) {
                    OffsetStore.set(app, cacheKey, offset)
                    readCache(cacheKey)?.let { return@withContext LyricsResult.Found(it, fromCache = true) }
                }
            }
            LyricsFolder.find(app, query.title, query.artist)?.let {
                save(cacheKey, it)
                OffsetStore.set(app, cacheKey, 0) // exported files already include the offset
                return@withContext LyricsResult.Found(it)
            }

            if (!ignoreMiss && isRemembered(cacheKey, query)) {
                val note = "no source had it last time; Try again asks them again"
                return@withContext LyricsResult.NotFound(query, listOf(ProviderReport("Saved answer", Outcome.NOT_FOUND, note, 0L)))
            }

            val providers = registry.active()
            val variants = QueryVariants.build(query)
            var outcomes = runAll(providers, variants, query.album)
            var best = bestOf(outcomes)

            // Nothing found and nothing failed: try spelling variants and a title-only lookup together.
            var titleReports = emptyList<ProviderReport>()
            if (best == null && outcomes.none { it.report.outcome == Outcome.ERROR }) {
                val extra = QueryVariants.extra(query, variants)
                val (second, title) = coroutineScope {
                    val a = async { if (extra.isEmpty()) null else runAll(providers, extra, query.album, labelAlways = true) }
                    val b = async { titleLookup(providers, query) }
                    a.await() to b.await()
                }
                if (second != null) outcomes = outcomes.zip(second) { x, y -> merge(x, y) }
                best = bestOf(outcomes) ?: title.lyrics
                titleReports = title.reports
            }

            val reports = outcomes.map { it.report } + titleReports
            val found = best
            val sawError = reports.any { it.outcome == Outcome.ERROR }
            when {
                found != null -> {
                    writeCache(cacheKey, found, complete = !sawError, durationSec = query.durationSec)
                    forgetMiss(cacheKey)
                    LyricsResult.Found(found, reports)
                }
                sawError -> LyricsResult.Error(query, reports)
                else -> {
                    rememberMiss(cacheKey, query)
                    LyricsResult.NotFound(query, reports)
                }
            }
        }

    private suspend fun runAll(
        providers: List<LyricsProvider>,
        variants: List<Variant>,
        album: String,
        labelAlways: Boolean = false,
    ): List<ProviderOutcome> = coroutineScope {
        providers.map { p -> async { queryProvider(p, variantsFor(p, variants, album), labelAlways) } }.awaitAll()
    }

    /**
     * The tries one source gets. Most sources never see the album (a file without an album tag gets its folder
     * name, which only confuses them); a source that matches on the album gets the file's album on the first try.
     * [LyricsProvider.maxTries] keeps rate-limited sources to a couple of requests per song.
     */
    private fun variantsFor(p: LyricsProvider, variants: List<Variant>, album: String): List<Variant> {
        val list = if (p.usesAlbum && album.isNotBlank() && variants.isNotEmpty()) {
            val first = variants.first()
            listOf(Variant(first.label + " + album", first.query.copy(album = album))) + variants
        } else {
            variants
        }
        return list.take(p.maxTries)
    }

    /** The best result of all sources: word-synced > line-synced > plain; ties go to the source listed first. */
    private fun bestOf(outcomes: List<ProviderOutcome>): Lyrics? {
        var best: Lyrics? = null
        for (o in outcomes) {
            val l = o.lyrics ?: continue
            val current = best
            if (current == null || rank(l) > rank(current)) best = l
        }
        return best
    }

    /** Joins a source's first and second round into one report. */
    private fun merge(a: ProviderOutcome, b: ProviderOutcome): ProviderOutcome {
        if (b.lyrics != null || b.report.outcome == Outcome.ERROR) {
            return ProviderOutcome(b.lyrics, b.report.copy(ms = a.report.ms + b.report.ms))
        }
        val first = a.report.detail.removePrefix("tried: ")
        val second = b.report.detail.removePrefix("tried: ")
        val detail = "tried: " + listOf(first, second).filter { it.isNotBlank() }.joinToString(" | ")
        return ProviderOutcome(null, a.report.copy(detail = detail, ms = a.report.ms + b.report.ms))
    }

    private class TitleOnly(val lyrics: Lyrics?, val reports: List<ProviderReport>)

    /**
     * Last resort: ask by title alone (needs the song length). It is also the only way to find a song
     * with no artist tag. Sources only answer when the title, the length and (if tagged) the artist fit.
     */
    private suspend fun titleLookup(providers: List<LyricsProvider>, query: TrackQuery): TitleOnly {
        val title = QueryVariants.titleOnly(query)
        if (title.isBlank() || query.durationSec <= 0) return TitleOnly(null, emptyList())
        val results = coroutineScope {
            providers.filter { it.searchesByTitle }.map { p ->
                async {
                    val name = "${p.name} (title only)"
                    val start = System.currentTimeMillis()
                    try {
                        val l = withTimeoutOrNull(PROVIDER_TIMEOUT_MS) {
                            p.fetchByTitle(title, query.artist, query.durationSec)
                        }
                        val ms = System.currentTimeMillis() - start
                        if (l == null) null to ProviderReport(name, Outcome.NOT_FOUND, "", ms)
                        else l to ProviderReport(name, outcomeOf(l), l.match.orEmpty(), ms)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        val ms = System.currentTimeMillis() - start
                        null to ProviderReport(name, Outcome.ERROR, e.message ?: e.javaClass.simpleName, ms)
                    }
                }
            }.awaitAll()
        }
        return TitleOnly(results.mapNotNull { it.first }.maxByOrNull { rank(it) }, results.map { it.second })
    }

    private class Attempt(val variant: Variant, val lyrics: Lyrics?, val error: Exception?)
    private class ProviderOutcome(val lyrics: Lyrics?, val report: ProviderReport)

    private suspend fun queryProvider(
        p: LyricsProvider,
        variants: List<Variant>,
        labelAlways: Boolean = false,
    ): ProviderOutcome {
        val start = System.currentTimeMillis()
        val attempts = withTimeoutOrNull(PROVIDER_TIMEOUT_MS) {
            coroutineScope {
                variants.map { v ->
                    async {
                        try {
                            Attempt(v, p.fetch(v.query), null)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Attempt(v, null, e)
                        }
                    }
                }.awaitAll()
            }
        }
        val ms = System.currentTimeMillis() - start

        if (attempts == null) {
            val note = "timed out after ${PROVIDER_TIMEOUT_MS / 1000} s"
            return ProviderOutcome(null, ProviderReport(p.name, Outcome.ERROR, note, ms))
        }

        val hit = attempts.firstOrNull { it.lyrics != null }
        val failed = attempts.filter { it.error != null }
        if (hit != null) {
            val lyrics = hit.lyrics!!
            val notes = ArrayList<String>()
            if (labelAlways || hit.variant !== variants.first()) notes += "matched with: ${hit.variant.label}"
            if (failed.isNotEmpty()) notes += "${failed.size} of ${attempts.size} queries failed"
            return ProviderOutcome(
                lyrics,
                ProviderReport(p.name, outcomeOf(lyrics), notes.joinToString(" · "), ms),
            )
        }
        if (failed.isNotEmpty()) {
            val e = failed.first().error!!
            val note = e.message ?: e.javaClass.simpleName
            return ProviderOutcome(null, ProviderReport(p.name, Outcome.ERROR, note, ms))
        }
        val tried = attempts.joinToString(" | ") { "${it.variant.query.title} / ${it.variant.query.artist}" }
        return ProviderOutcome(null, ProviderReport(p.name, Outcome.NOT_FOUND, "tried: $tried", ms))
    }

    /** Asks every active source with exactly the typed title and artist (no length check). */
    suspend fun searchManual(title: String, artist: String): ManualResult =
        withContext(Dispatchers.IO) {
            if (artist.isBlank()) return@withContext searchTitleOnly(title.trim())
            val variants = listOf(Variant("typed by you", TrackQuery(title.trim(), artist.trim(), "", 0)))
            val outcomes = coroutineScope {
                registry.active().map { p -> async { queryProvider(p, variants) } }.awaitAll()
            }
            val found = outcomes.mapNotNull { it.lyrics }.sortedByDescending { rank(it) }
            ManualResult(found, outcomes.map { it.report })
        }

    /** No artist typed: only sources that can search by title alone are asked. */
    private suspend fun searchTitleOnly(title: String): ManualResult {
        val outcomes = coroutineScope {
            registry.active().map { p -> async { titleOnly(p, title) } }.awaitAll()
        }
        val found = outcomes.flatMap { it.first }
            .sortedByDescending { rank(it) } // stable: each source keeps its own order
            .take(MAX_TITLE_RESULTS)
        return ManualResult(found, outcomes.map { it.second })
    }

    private suspend fun titleOnly(
        p: LyricsProvider,
        title: String,
    ): Pair<List<Lyrics>, ProviderReport> {
        if (!p.searchesByTitle) {
            val note = "needs an artist name"
            return emptyList<Lyrics>() to ProviderReport(p.name, Outcome.NOT_FOUND, note, 0L)
        }
        val start = System.currentTimeMillis()
        return try {
            val list = withTimeoutOrNull(PROVIDER_TIMEOUT_MS) { p.searchTitle(title) }
            val ms = System.currentTimeMillis() - start
            when {
                list == null -> {
                    val note = "timed out after ${PROVIDER_TIMEOUT_MS / 1000} s"
                    emptyList<Lyrics>() to ProviderReport(p.name, Outcome.ERROR, note, ms)
                }
                list.isEmpty() ->
                    emptyList<Lyrics>() to ProviderReport(p.name, Outcome.NOT_FOUND, "nothing for \"$title\"", ms)
                else -> {
                    val best = list.maxBy { rank(it) }
                    list to ProviderReport(p.name, outcomeOf(best), "${list.size} tracks matched", ms)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val ms = System.currentTimeMillis() - start
            val note = e.message ?: e.javaClass.simpleName
            emptyList<Lyrics>() to ProviderReport(p.name, Outcome.ERROR, note, ms)
        }
    }

    /** Keeps lyrics the user picked, so the song loads them first next time. */
    fun save(cacheKey: String, lyrics: Lyrics) {
        writeCache(cacheKey, lyrics, complete = true, manual = true)
        forgetMiss(cacheKey)
    }

    // "Not found" answers. Kept for a week, and dropped when the sources, the cleaning rules or the song change.
    private fun missSignature(): String =
        registry.active().joinToString(",") { it.id } + "#" + AppPrefs.rulesText(app).hashCode()

    private fun isRemembered(key: String, query: TrackQuery): Boolean {
        val parts = missPrefs.getString(key, null)?.split("|", limit = 3) ?: return false
        if (parts.size < 3) return false
        val at = parts[0].toLongOrNull() ?: return false
        val length = parts[1].toIntOrNull() ?: 0
        val fresh = System.currentTimeMillis() - at in 0..MISS_LIFETIME_MS
        val sameSong = length <= 0 || query.durationSec <= 0 || abs(length - query.durationSec) <= 3
        return fresh && sameSong && parts[2] == missSignature()
    }

    private fun rememberMiss(key: String, query: TrackQuery) {
        missPrefs.edit().putString(key, "${System.currentTimeMillis()}|${query.durationSec}|${missSignature()}").apply()
    }

    /** Makes the next lookup of this song ask the sources again. */
    fun forgetMiss(cacheKey: String) {
        if (missPrefs.contains(cacheKey)) missPrefs.edit().remove(cacheKey).apply()
    }

    /** Saved copies: (found automatically, picked by hand). */
    fun counts(): Pair<Int, Int> {
        val manual = dir.listFiles().orEmpty().count { isManual(it) }
        return (dir.listFiles().orEmpty().size - manual) to manual
    }

    /** Deletes saved lyrics; hand-picked ones stay when [keepManual]. Returns how many went. */
    fun clearAll(keepManual: Boolean): Int {
        var n = 0
        for (f in dir.listFiles().orEmpty()) {
            if (keepManual && isManual(f)) continue
            if (f.delete()) n++
        }
        missPrefs.edit().clear().apply()
        return n
    }

    private fun isManual(f: File): Boolean = try {
        JSONObject(f.readText()).optBoolean("manual", false)
    } catch (e: Exception) {
        false
    }

    /** True if anything is saved for this song, even a partial result. */
    fun hasSaved(cacheKey: String): Boolean = file(cacheKey).exists()

    fun peek(cacheKey: String): Lyrics? = readCache(cacheKey)

    /** The saved entry exactly as stored, for lossless backup. */
    fun entryJson(cacheKey: String): String? = try {
        file(cacheKey).takeIf { it.exists() }?.readText()
    } catch (e: Exception) {
        null
    }

    /** Puts a backed-up entry back. Returns false (and writes nothing) if it cannot be read. */
    fun restore(cacheKey: String, entry: String): Boolean = try {
        val f = file(cacheKey)
        val old = if (f.exists()) f.readText() else null
        f.writeText(entry)
        val ok = readCache(cacheKey) != null
        if (!ok) { if (old != null) f.writeText(old) else f.delete() }
        ok
    } catch (e: Exception) {
        false
    }

    fun clear(cacheKey: String) {
        file(cacheKey).delete()
        forgetMiss(cacheKey)
    }

    /** The song length (seconds) stored with an automatic result; 0 when unknown (older or hand-picked entries). */
    private fun savedDuration(key: String): Int = try {
        val f = file(key)
        if (f.exists()) JSONObject(f.readText()).optInt("dur", 0) else 0
    } catch (e: Exception) {
        0
    }

    private fun rank(l: Lyrics): Int = when {
        l.hasWordTiming -> 2
        l.synced -> 1
        else -> 0
    }

    private fun outcomeOf(l: Lyrics): Outcome = when {
        l.hasWordTiming -> Outcome.WORD
        l.synced -> Outcome.LINE
        else -> Outcome.PLAIN
    }

    private fun file(key: String) = File(dir, "$key.json")

    /** Entries from failed or older lookups are only trusted when already word-synced. */
    private fun readCache(key: String): Lyrics? = try {
        val f = file(key)
        if (!f.exists()) null else {
            val o = JSONObject(f.readText())
            val source = o.getString("source")
            val format = when {
                o.has("format") -> LyricsFormat.valueOf(o.getString("format"))
                o.optBoolean("synced", false) -> LyricsFormat.LRC
                else -> LyricsFormat.PLAIN
            }
            val attribution = Attribution(
                sourceName = source,
                sourceUrl = o.strOrNull("sourceUrl")
                    ?: if (source == "LRCLIB") "https://lrclib.net" else null,
                submitterName = o.strOrNull("submitter"),
                submitterUrl = o.strOrNull("submitterUrl"),
            )
            val lyrics = buildLyrics(o.getString("raw"), format, attribution)
            if (lyrics != null && (o.optInt("v", 1) >= 2 || lyrics.hasWordTiming)) lyrics else null
        }
    } catch (e: Exception) {
        null
    }

    private fun writeCache(key: String, l: Lyrics, complete: Boolean, manual: Boolean = false, durationSec: Int = 0) {
        try {
            val a = l.attribution
            val o = JSONObject()
                .put("v", if (complete) 2 else 1)
                .put("manual", manual)
                .apply { if (durationSec > 0 && !manual) put("dur", durationSec) }
                .put("raw", l.raw)
                .put("format", l.format.name)
                .put("source", a.sourceName)
            a.sourceUrl?.let { o.put("sourceUrl", it) }
            a.submitterName?.let { o.put("submitter", it) }
            a.submitterUrl?.let { o.put("submitterUrl", it) }
            file(key).writeText(o.toString())
        } catch (e: Exception) {
            // cache is best-effort
        }
    }

    private companion object {
        const val PROVIDER_TIMEOUT_MS = 20_000L
        const val MAX_TITLE_RESULTS = 10
        const val MISS_LIFETIME_MS = 7L * 24 * 60 * 60 * 1000
    }
}
