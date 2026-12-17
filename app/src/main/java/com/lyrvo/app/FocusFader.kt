package com.lyrvo.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer

/**
 * Audio focus with fades, like a normal music player. ExoPlayer's own focus handling pauses or ducks at once;
 * this takes over so that
 *  - when another app starts playing, the music fades out and pauses (it does not restart by itself);
 *  - when a call or another short interruption takes the audio, the music fades out, pauses, and fades back in
 *    when the interruption ends;
 *  - a short sound such as a navigation prompt only dips the volume and then comes back.
 * It lives in the playback service and runs on the main thread. The volume goes through [PlayerVolume].
 */
class FocusFader(context: Context, private val player: ExoPlayer) : AudioManager.OnAudioFocusChangeListener {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val handler = Handler(Looper.getMainLooper())

    // Asking for delayed focus tells Android not to duck us by itself, so the dip below is ours.
    private val request: AudioFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build(),
        )
        .setOnAudioFocusChangeListener(this, handler)
        .setAcceptsDelayedFocusGain(true)
        .build()

    private var hasFocus = false

    /** Paused by a short interruption: continue when it ends. */
    private var resumeOnGain = false

    /** The next play/pause event was caused by this class, not by the user. */
    private var ignoreNext = false
    private var fade: Runnable? = null

    private val listener = object : Player.Listener {
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (ignoreNext) {
                ignoreNext = false
                return
            }
            // The user (or the headset, the sleep timer, the end of the queue) changed play or pause.
            resumeOnGain = false
            if (playWhenReady) requestFocus() else abandon()
        }
    }

    fun start() {
        player.addListener(listener)
    }

    fun release() {
        player.removeListener(listener)
        cancelFade()
        abandon()
        PlayerVolume.focus(1f)
    }

    private fun requestFocus() {
        when (audio.requestAudioFocus(request)) {
            AudioManager.AUDIOFOCUS_REQUEST_GRANTED -> {
                hasFocus = true
                fadeTo(1f, FADE_IN_MS)
            }
            AudioManager.AUDIOFOCUS_REQUEST_DELAYED -> {
                // A call or similar holds the audio: wait, and start when it ends.
                resumeOnGain = true
                handler.post { pauseNow() }
            }
            else -> handler.post { pauseNow() }
        }
    }

    private fun abandon() {
        audio.abandonAudioFocusRequest(request)
        hasFocus = false
    }

    override fun onAudioFocusChange(change: Int) {
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasFocus = true
                if (resumeOnGain) {
                    resumeOnGain = false
                    if (!player.playWhenReady) {
                        PlayerVolume.focus(0f)
                        ignoreNext = true
                        player.play()
                    }
                }
                fadeTo(1f, FADE_IN_MS)
            }
            AudioManager.AUDIOFOCUS_LOSS -> {
                // Another app took the audio for good (for example another music player): do not resume.
                hasFocus = false
                resumeOnGain = false
                if (player.playWhenReady) {
                    fadeTo(0f, FADE_OUT_MS) {
                        pauseNow()
                        abandon()
                    }
                } else {
                    abandon()
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                resumeOnGain = player.playWhenReady
                if (player.playWhenReady) fadeTo(0f, FADE_OUT_MS) { pauseNow() }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> fadeTo(DUCK_LEVEL, DUCK_MS)
        }
    }

    private fun pauseNow() {
        if (player.playWhenReady) {
            ignoreNext = true
            player.pause()
        }
    }

    /** Moves the focus level to [target] over [ms], then runs [then]. A new fade replaces a running one. */
    private fun fadeTo(target: Float, ms: Long, then: (() -> Unit)? = null) {
        cancelFade()
        val from = PlayerVolume.focusNow()
        val begin = SystemClock.uptimeMillis()
        val step = object : Runnable {
            override fun run() {
                val t = ((SystemClock.uptimeMillis() - begin).toFloat() / ms).coerceIn(0f, 1f)
                PlayerVolume.focus(from + (target - from) * t)
                if (t < 1f) {
                    handler.postDelayed(this, STEP_MS)
                } else {
                    fade = null
                    then?.invoke()
                }
            }
        }
        fade = step
        step.run()
    }

    private fun cancelFade() {
        fade?.let { handler.removeCallbacks(it) }
        fade = null
    }

    private companion object {
        const val FADE_OUT_MS = 500L
        const val FADE_IN_MS = 700L
        const val DUCK_MS = 250L
        const val DUCK_LEVEL = 0.25f
        const val STEP_MS = 30L
    }
}
