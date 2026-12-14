package com.lyrvo.app.lyrics

import android.content.Context

/**
 * Per-song lyrics timing. A positive offset shows the lyrics earlier, a negative one later.
 * Saved by the song's MediaStore id.
 */
object OffsetStore {
    /** Only a safety net (one hour); the offset is no longer limited to a few seconds. */
    const val LIMIT_MS = 3_600_000

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("lyrvo_offsets", Context.MODE_PRIVATE)

    fun get(context: Context, mediaId: String?): Int =
        if (mediaId == null) 0 else prefs(context).getInt(mediaId, 0)

    fun set(context: Context, mediaId: String, ms: Int) {
        val value = ms.coerceIn(-LIMIT_MS, LIMIT_MS)
        val editor = prefs(context).edit()
        if (value == 0) editor.remove(mediaId) else editor.putInt(mediaId, value)
        editor.apply()
    }
}
