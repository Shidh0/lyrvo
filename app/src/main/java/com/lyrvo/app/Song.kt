package com.lyrvo.app

import android.net.Uri

data class Song(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val uri: Uri,
    /** Folder inside the storage, for example "Music/Liked music". Empty at the storage root. */
    val folder: String = "",
) {
    /** Last part of the folder path, for showing in lists. */
    val folderName: String get() = folder.substringAfterLast('/')
}
