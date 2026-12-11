package com.lyrvo.app.lyrics

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/**
 * For each active provider, tries your tags first, then cleaned versions of them.
 * Keeps the best result: word-synced > line-synced > plain, and stops early only at
 * word-synced. Every provider's answer is recorded so the UI can explain "not found".
 */
class LyricsRepository(
    context: Context,
    private val registry: ProviderRegistry,
) {
    private val dir = File(context.filesDir, "lyrics").apply { mkdirs() }

    suspend fun load(cacheKey: String, query: TrackQuery): LyricsResult =
        withContext(Dispatchers.IO) {
            readCache(cacheKey)?.let {
                return@withContext LyricsResult.Found(it, fromCache = true)
            }

            val variants = MetadataCleaner.variants(query)
            var best: Lyrics? = null
            val reports = ArrayList<ProviderReport>()

            for (p in registry.active()) {
                val start = System.currentTimeMillis()
                try {
                    var found: Lyrics? = null
                    var matched = ""
                    var tried = 0
                    for (v in variants) {
                        tried++
                        val l = p.fetch(v.query)
                        if (l != null) {
                            found = l
                            matched = v.label
                            break
                        }
                    }
                    val ms = System.currentTimeMillis() - start
                    val hit = found
                    if (hit == null) {
                        val plural = if (tried == 1) "query" else "queries"
                        reports += ProviderReport(p.name, Outcome.NOT_FOUND, "tried $tried $plural", ms)
                    } else {
                        val note = if (matched == variants.first().label) "" else "matched with: $matched"
                        reports += ProviderReport(p.name, outcomeOf(hit), note, ms)
                        val current = best
                        if (current == null || rank(hit) > rank(current)) best = hit
                        if (rank(hit) == 2) break
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val ms = System.currentTimeMillis() - start
                    reports += ProviderReport(
                        p.name, Outcome.ERROR, e.message ?: e.javaClass.simpleName, ms,
                    )
                }
            }

            val found = best
            val sawError = reports.any { it.outcome == Outcome.ERROR }
            when {
                found != null -> {
                    writeCache(cacheKey, found, complete = !sawError)
                    LyricsResult.Found(found, reports)
                }
                sawError -> LyricsResult.Error(query, reports)
                else -> LyricsResult.NotFound(query, reports)
            }
        }

    fun clear(cacheKey: String) {
        file(cacheKey).delete()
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

    private fun writeCache(key: String, l: Lyrics, complete: Boolean) {
        try {
            val a = l.attribution
            val o = JSONObject()
                .put("v", if (complete) 2 else 1)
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
}
