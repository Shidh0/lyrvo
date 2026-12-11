package com.lyrvo.app.lyrics

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/** Tries the active providers in order, prefers synced lyrics, caches successes on disk. */
class LyricsRepository(
    context: Context,
    private val registry: ProviderRegistry,
) {
    private val dir = File(context.filesDir, "lyrics").apply { mkdirs() }

    suspend fun load(cacheKey: String, query: TrackQuery): LyricsResult =
        withContext(Dispatchers.IO) {
            readCache(cacheKey)?.let { return@withContext LyricsResult.Found(it) }

            var best: Lyrics? = null
            var sawError = false
            for (p in registry.active()) {
                try {
                    val l = p.fetch(query) ?: continue
                    if (l.synced) {
                        best = l
                        break
                    }
                    if (best == null) best = l
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    sawError = true
                }
            }
            when {
                best != null -> {
                    writeCache(cacheKey, best)
                    LyricsResult.Found(best)
                }
                sawError -> LyricsResult.Error
                else -> LyricsResult.NotFound
            }
        }

    fun clear(cacheKey: String) {
        file(cacheKey).delete()
    }

    private fun file(key: String) = File(dir, "$key.json")

    private fun readCache(key: String): Lyrics? = try {
        val f = file(key)
        if (!f.exists()) null else {
            val o = JSONObject(f.readText())
            val source = o.getString("source")
            // Older cache files (step 5) have "synced" instead of "format".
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
            buildLyrics(o.getString("raw"), format, attribution)
        }
    } catch (e: Exception) {
        null
    }

    private fun writeCache(key: String, l: Lyrics) {
        try {
            val a = l.attribution
            val o = JSONObject()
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
