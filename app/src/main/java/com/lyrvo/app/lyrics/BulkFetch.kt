package com.lyrvo.app.lyrics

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
        /** "Title - Artist" of songs no source had. */
        val notFound: List<String>,
        val running: Boolean,
    )

    var progress by mutableStateOf<Progress?>(null)
        private set

    private var job: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun start(repo: LyricsRepository, songs: List<Song>) {
        if (job?.isActive == true) return
        job = scope.launch {
            val todo = songs.filter { repo.peek(it.id.toString()) == null }
            var found = 0
            var failed = 0
            val missing = ArrayList<String>()
            progress = Progress(0, todo.size, 0, 0, emptyList(), true)
            for ((i, song) in todo.withIndex()) {
                ensureActive()
                val query = TrackQuery(
                    title = song.title,
                    artist = song.artist.takeIf { it != "Unknown artist" }.orEmpty(),
                    album = song.album,
                    durationSec = (song.durationMs / 1000).toInt(),
                )
                when (repo.load(song.id.toString(), query)) {
                    is LyricsResult.Found -> found++
                    is LyricsResult.NotFound -> missing += "${song.title} - ${song.artist}"
                    else -> failed++
                }
                progress = Progress(i + 1, todo.size, found, failed, missing.toList(), true)
            }
            progress = progress?.copy(running = false)
        }
    }

    fun cancel() {
        job?.cancel()
        progress = progress?.copy(running = false)
    }
}
