package com.lyrvo.app

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture

/** Talks to PlaybackService and exposes its state to Compose. */
class PlayerConnection(private val context: Context) {

    private var controller: MediaController? = null
    private var future: ListenableFuture<MediaController>? = null

    var isPlaying by mutableStateOf(false)
        private set
    var currentMediaId by mutableStateOf<String?>(null)
        private set
    var title by mutableStateOf("")
        private set
    var artist by mutableStateOf("")
        private set
    var durationMs by mutableStateOf(0L)
        private set

    /** True once the playback service has answered. */
    var connected by mutableStateOf(false)
        private set

    private val last = context.getSharedPreferences("last_played", Context.MODE_PRIVATE)

    var shuffle by mutableStateOf(false)
        private set
    var repeatMode by mutableStateOf(Player.REPEAT_MODE_OFF)
        private set

    var album by mutableStateOf("")
    var seekTick by mutableStateOf(0)

    /** Goes up whenever the queue changes, so the queue view redraws. */
    var queueTick by mutableStateOf(0)
        private set

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) = sync()
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = sync()
        override fun onPlaybackStateChanged(playbackState: Int) = sync()
        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) = sync()
        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = sync()
        override fun onRepeatModeChanged(repeatMode: Int) = sync()
        override fun onTimelineChanged(timeline: Timeline, reason: Int) { queueTick++ }
    }

    fun connect() {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val f = MediaController.Builder(context, token).buildAsync()
        future = f
        f.addListener({
            try {
                controller = f.get().also { it.addListener(listener) }
                connected = true
                sync()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }, ContextCompat.getMainExecutor(context))
    }

    fun release() {
        saveLast(force = true)
        future?.let { MediaController.releaseFuture(it) }
        controller = null
        future = null
    }

    private fun sync() {
        val c = controller ?: return
        val item = c.currentMediaItem
        currentMediaId = item?.mediaId
        title = item?.mediaMetadata?.title?.toString().orEmpty()
        artist = item?.mediaMetadata?.artist?.toString().orEmpty()
        album = item?.mediaMetadata?.albumTitle?.toString().orEmpty()
        durationMs = c.duration.takeIf { it != C.TIME_UNSET } ?: 0L
        isPlaying = c.isPlaying
        shuffle = c.shuffleModeEnabled
        repeatMode = c.repeatMode
        saveLast(force = false)
    }

    /** Remembers the song and position, whenever playback is paused or the song changes. */
    private fun saveLast(force: Boolean) {
        val c = controller ?: return
        val id = c.currentMediaItem?.mediaId ?: return
        if (!force && c.isPlaying) return
        last.edit().putString("id", id).putLong("pos", c.currentPosition).apply()
    }

    /** After a fresh start with nothing queued, puts the last song back, paused. */
    fun restoreLast(songs: List<Song>) {
        val c = controller ?: return
        if (c.mediaItemCount > 0) return
        val id = last.getString("id", null) ?: return
        val index = songs.indexOfFirst { it.id.toString() == id }
        if (index < 0) return
        c.setMediaItems(songs.map { it.toMediaItem() }, index, last.getLong("pos", 0L))
        c.prepare()
        c.pause()
    }

    fun playQueue(songs: List<Song>, startIndex: Int) {
        val c = controller ?: return
        c.setMediaItems(songs.map { it.toMediaItem() }, startIndex, 0L)
        c.prepare()
        c.play()
    }

    /** Plays the songs in random order (turns shuffle on, starts at a random song). */
    fun playShuffled(songs: List<Song>) {
        val c = controller ?: return
        if (songs.isEmpty()) return
        c.shuffleModeEnabled = true
        c.setMediaItems(songs.map { it.toMediaItem() }, songs.indices.random(), 0L)
        c.prepare()
        c.play()
    }

    /** Puts the song right after the one playing (starts it when nothing is queued). */
    fun playNext(song: Song) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) playQueue(listOf(song), 0)
        else c.addMediaItem(c.currentMediaItemIndex + 1, song.toMediaItem())
    }

    /** Puts the song at the end of the queue (starts it when nothing is queued). */
    fun addToQueue(song: Song) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) playQueue(listOf(song), 0)
        else c.addMediaItem(song.toMediaItem())
    }

    class QueueEntry(val mediaId: String, val title: String, val artist: String)

    /** The queue in playing order (with shuffle on, the next song is not always the next row). */
    fun queue(): List<QueueEntry> {
        val c = controller ?: return emptyList()
        return (0 until c.mediaItemCount).map { i ->
            val item = c.getMediaItemAt(i)
            QueueEntry(
                item.mediaId,
                item.mediaMetadata.title?.toString().orEmpty(),
                item.mediaMetadata.artist?.toString().orEmpty(),
            )
        }
    }

    fun queueIndex(): Int = controller?.currentMediaItemIndex ?: 0
    fun playQueueIndex(i: Int) { controller?.let { it.seekTo(i, 0L); it.play() } }
    fun removeFromQueue(i: Int) { controller?.removeMediaItem(i) }
    fun moveInQueue(from: Int, to: Int) { controller?.moveMediaItem(from, to) }

    /** Drops queued songs that are no longer in the library list (for example a folder was hidden). The playing song stays. */
    fun keepOnly(allowedIds: Set<String>) {
        val c = controller ?: return
        val playing = c.currentMediaItemIndex
        for (i in c.mediaItemCount - 1 downTo 0) {
            if (i != playing && c.getMediaItemAt(i).mediaId !in allowedIds) c.removeMediaItem(i)
        }
    }

    fun toggle() {
        val c = controller ?: return
        if (c.isPlaying) c.pause() else c.play()
    }

    fun toggleShuffle() { controller?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled } }
    fun cycleRepeat() {
        controller?.let {
            it.repeatMode = when (it.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        }
    }
    fun next() { controller?.seekToNext() }
    fun previous() { controller?.seekToPrevious() }
    fun seekTo(ms: Long) { controller?.seekTo(ms); seekTick++ }
    fun positionMs(): Long = controller?.currentPosition ?: 0L
}

private fun Song.toMediaItem(): MediaItem =
    MediaItem.Builder()
        .setMediaId(id.toString())
        .setUri(uri)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album)
                // Lets the notification and lock screen load the song's own picture from MediaStore.
                .setArtworkUri(Uri.parse("content://media/external/audio/media/$id/albumart"))
                .build()
        )
        .build()
