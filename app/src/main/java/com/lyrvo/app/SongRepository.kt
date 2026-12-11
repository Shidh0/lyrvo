package com.lyrvo.app

import android.content.ContentUris
import android.content.Context
import android.os.Build
import android.provider.MediaStore

object SongRepository {

    /** Reads all music files known to Android's MediaStore (skips clips under 30s). */
    fun loadSongs(context: Context): List<Song> {
        val songs = mutableListOf<Song>()
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        // Android 10+ has the folder in RELATIVE_PATH; older versions only have the full path.
        @Suppress("DEPRECATION")
        val folderColumn =
            if (Build.VERSION.SDK_INT >= 29) MediaStore.Audio.Media.RELATIVE_PATH
            else MediaStore.Audio.Media.DATA
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            folderColumn,
        )
        val selection =
            "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= 30000"
        val sort = "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"

        context.contentResolver.query(collection, projection, selection, null, sort)?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val durCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val folderCol = c.getColumnIndexOrThrow(folderColumn)
            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                songs += Song(
                    id = id,
                    title = c.getString(titleCol)?.takeIf { it.isNotBlank() } ?: "Unknown title",
                    artist = cleanArtist(c.getString(artistCol)),
                    album = c.getString(albumCol) ?: "",
                    durationMs = c.getLong(durCol),
                    uri = ContentUris.withAppendedId(collection, id),
                    folder = folderOf(c.getString(folderCol)),
                )
            }
        }
        return songs
    }

    private fun folderOf(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val path = if (Build.VERSION.SDK_INT >= 29) raw else raw.substringBeforeLast('/', "")
        return path.trim('/').removePrefix("storage/emulated/0/")
    }

    private fun cleanArtist(raw: String?): String =
        if (raw.isNullOrBlank() || raw == "<unknown>") "Unknown artist" else raw
}
