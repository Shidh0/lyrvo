package com.lyrvo.app.lyrics

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/**
 * Tries the active providers in order and keeps the best result:
 * word-synced > line-synced > plain. It stops early only at word-synced lyrics.
 * Every provider's answer is recorded so the UI can explain "not found".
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

            var best: Lyrics? = null
            val reports = ArrayList<ProviderReport>()
            for (p in registry.active()) {
                val start = System.currentTimeMillis()
                try {
                    val l = p.fetch(query)
                    val ms = System.currentTimeMillis() - start
                    if (l == null) {
                        reports += ProviderReport(p.name, Outcome.NOT_FOUND, "", ms)
                    } else {
                        reports += ProviderReport(p.name, outcomeOf(l), "", ms)
                        val current = best
                        if (current == null || rank(l) > rank(current)) best = l
                        if (rank(l) == 2) break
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

    /**
     * Cache entries written before this version, or while a provider failed, are only trusted
     * when they already are word-synced; otherwise we look again for something better.
     */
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
