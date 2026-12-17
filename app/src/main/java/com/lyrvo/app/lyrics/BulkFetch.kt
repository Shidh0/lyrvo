package com.lyrvo.app.lyrics

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lyrvo.app.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/** Looks up lyrics for every song that has none saved yet. Keeps going while the app is open. */
object BulkFetch {
    data class Progress(
        val done: Int,
        val total: Int,
        val found: Int,
        /** Songs that could not be checked (no network, source error). */
        val failed: Int,
        /** Songs no source had. Remembered between runs so they are not asked again by default. */
        val notFound: List<Song>,
        val running: Boolean,
    )

    var progress by mutableStateOf<Progress?>(null)
        private set

    private var job: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("bulk_fetch", Context.MODE_PRIVATE)
    private fun missedIds(c: Context): MutableSet<String> =
        prefs(c).getStringSet("missed", null)?.toMutableSet() ?: mutableSetOf()
    private fun saveMissed(c: Context, ids: Set<String>) = prefs(c).edit().putStringSet("missed", ids).apply()

    /** After the user keeps lyrics found by hand. */
    fun markFoundId(c: Context, id: String) {
        val ids = missedIds(c)
        ids.remove(id)
        saveMissed(c, ids)
        progress = progress?.copy(notFound = progress?.notFound.orEmpty().filter { it.id.toString() != id })
    }

    /** Only songs without saved lyrics are asked; earlier misses are skipped unless [retryMissed]. */
    fun start(c: Context, repo: LyricsRepository, songs: List<Song>, retryMissed: Boolean = false) {
        if (job?.isActive == true) return
        job = scope.launch {
            val missed = missedIds(c)
            val todo = songs.filter {
                !repo.hasSaved(it.id.toString()) && (retryMissed || it.id.toString() !in missed)
            }
            fun known() = songs.filter { it.id.toString() in missed && !repo.hasSaved(it.id.toString()) }
            var found = 0
            var failed = 0
            progress = Progress(0, todo.size, 0, 0, known(), true)
            for ((i, song) in todo.withIndex()) {
                ensureActive()
                val query = TrackQuery(
                    title = song.title,
                    artist = song.artist.takeIf { it != "Unknown artist" }.orEmpty(),
                    album = song.album,
                    durationSec = (song.durationMs / 1000).toInt(),
                )
                when (repo.load(song.id.toString(), query, ignoreMiss = retryMissed)) {
                    is LyricsResult.Found -> { found++; missed.remove(song.id.toString()) }
                    is LyricsResult.NotFound -> missed.add(song.id.toString())
                    else -> failed++
                }
                progress = Progress(i + 1, todo.size, found, failed, known(), true)
            }
            saveMissed(c, missed)
            progress = progress?.copy(notFound = known(), running = false)
        }
    }

    fun cancel() {
        job?.cancel()
        progress = progress?.copy(running = false)
    }
}
