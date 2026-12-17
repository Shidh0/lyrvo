package com.lyrvo.app

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer

/**
 * Pauses playback after a chosen time, or when the current song ends. It lives in the playback service
 * (the service gives it the player), so it keeps working with the screen off. The volume fades out over the
 * last ten seconds of a timed sleep. Everything here runs on the main thread.
 */
object SleepTimer {
    private const val FADE_MS = 10_000L

    /** Time left of a timed sleep, for the screen; 0 when there is none. */
    var remainingMs by mutableLongStateOf(0L)
        private set

    /** True while playback is set to stop when the current song ends. */
    var untilSongEnds by mutableStateOf(false)
        private set

    val active: Boolean get() = remainingMs > 0L || untilSongEnds

    private var player: ExoPlayer? = null
    private var endsAt = 0L
    private val handler = Handler(Looper.getMainLooper())

    private val listener = object : Player.Listener {
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (untilSongEnds && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
                untilSongEnds = false
                player?.setPauseAtEndOfMediaItems(false)
            }
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            val left = endsAt - SystemClock.elapsedRealtime()
            if (left <= 0L) {
                player?.pause()
                PlayerVolume.sleep(1f)
                endsAt = 0L
                remainingMs = 0L
                return
            }
            remainingMs = left
            if (left <= FADE_MS) PlayerVolume.sleep((left.toFloat() / FADE_MS).coerceIn(0f, 1f))
            handler.postDelayed(this, if (left <= FADE_MS) 200L else 1000L)
        }
    }

    /** Called by the service when it has a player. */
    fun attach(p: ExoPlayer) {
        player = p
        p.addListener(listener)
    }

    /** Called by the service when it goes away. */
    fun detach() {
        cancel()
        player?.removeListener(listener)
        player = null
    }

    fun startMinutes(minutes: Int) {
        cancel()
        endsAt = SystemClock.elapsedRealtime() + minutes * 60_000L
        remainingMs = minutes * 60_000L
        handler.postDelayed(tick, 1000L)
    }

    fun startEndOfSong() {
        cancel()
        untilSongEnds = true
        player?.setPauseAtEndOfMediaItems(true)
    }

    fun cancel() {
        handler.removeCallbacks(tick)
        endsAt = 0L
        remainingMs = 0L
        if (untilSongEnds) {
            untilSongEnds = false
            player?.setPauseAtEndOfMediaItems(false)
        }
        PlayerVolume.sleep(1f)
    }
}
