package com.lyrvo.app

import androidx.media3.exoplayer.ExoPlayer

/**
 * The player's volume is the product of independent levels, so two fades never fight each other:
 * the sleep timer's slow fade-out and the audio-focus fade. Everything here runs on the main thread.
 */
object PlayerVolume {
    private var player: ExoPlayer? = null
    private var sleepLevel = 1f
    private var focusLevel = 1f

    fun attach(p: ExoPlayer) {
        player = p
        apply()
    }

    fun detach() {
        player = null
        sleepLevel = 1f
        focusLevel = 1f
    }

    /** The sleep timer's level, 0 to 1. */
    fun sleep(level: Float) {
        sleepLevel = level
        apply()
    }

    /** The audio-focus fade's level, 0 to 1. */
    fun focus(level: Float) {
        focusLevel = level
        apply()
    }

    fun focusNow(): Float = focusLevel

    private fun apply() {
        player?.volume = (sleepLevel * focusLevel).coerceIn(0f, 1f)
    }
}
