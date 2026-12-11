package com.lyrvo.app.lyrics

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/** Tries providers in order, prefers synced lyrics, and caches successes on disk. */
class LyricsRepository(
    context: Context,
    private val providers: List<LyricsProvider>,
) {
    private val dir = File(context.filesDir, "lyrics").apply { mkdirs() }

    suspend fun load(cacheKey: String, query: TrackQuery): LyricsResult =
        withContext(Dispatchers.IO) {
            readCache(cacheKey)?.let { return@withContext LyricsResult.Found(it) }

            var best: Lyrics? = null
            var sawError = false
            for (p in providers) {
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

    private fun file(key: String) = File(dir, "$key.json")

    private fun readCache(key: String): Lyrics? = try {
        val f = file(key)
        if (!f.exists()) null else {
            val o = JSONObject(f.readText())
            buildLyrics(o.getString("raw"), o.getBoolean("synced"), o.getString("source"))
        }
    } catch (e: Exception) {
        null
    }

    private fun writeCache(key: String, l: Lyrics) {
        try {
            val o = JSONObject()
                .put("raw", l.raw)
                .put("synced", l.synced)
                .put("source", l.source)
            file(key).writeText(o.toString())
        } catch (e: Exception) {
            // cache is best-effort
        }
    }
}
