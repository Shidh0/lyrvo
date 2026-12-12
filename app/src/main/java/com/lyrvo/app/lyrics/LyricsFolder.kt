package com.lyrvo.app.lyrics

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.lyrvo.app.Song

/** A folder the user picked for bulk export. Songs without saved lyrics are filled from it. */
object LyricsFolder {
    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("lyrvo_folder", Context.MODE_PRIVATE)

    fun tree(c: Context): Uri? = prefs(c).getString("tree", null)?.let(Uri::parse)
    fun setTree(c: Context, uri: Uri) = prefs(c).edit().putString("tree", uri.toString()).apply()

    fun fileName(title: String, artist: String): String =
        "$title - $artist".replace(Regex("[\\\\/:*?\"<>|]"), "_") + ".lrc"

    private fun list(c: Context, tree: Uri): Map<String, Uri> {
        val out = HashMap<String, Uri>()
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val columns = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        c.contentResolver.query(children, columns, null, null, null)?.use {
            while (it.moveToNext()) {
                out[it.getString(1).lowercase()] = DocumentsContract.buildDocumentUriUsingTree(tree, it.getString(0))
            }
        }
        return out
    }

    /** Lyrics from an exported file for this song, or null. Never throws. */
    fun find(c: Context, title: String, artist: String): Lyrics? = try {
        val tree = tree(c) ?: return null
        val uri = list(c, tree)[fileName(title, artist.takeIf { it != "Unknown artist" }.orEmpty()).lowercase()]
            ?: return null
        val raw = c.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: return null
        val source = Regex("""\[by:Lyrics from (.+?), exported with Lyrvo]""").find(raw)?.groupValues?.get(1)
        val format = if (EnhancedLrcParser.hasWordTags(raw)) LyricsFormat.ENHANCED_LRC else LyricsFormat.LRC
        buildLyrics(raw, format, Attribution(source ?: "Imported file", null))
    } catch (e: Exception) {
        null
    }

    /** Writes one .lrc per song that has synced saved lyrics. Returns how many were written. */
    fun exportAll(c: Context, repo: LyricsRepository, songs: List<Song>): Int {
        val tree = tree(c) ?: return 0
        val existing = list(c, tree)
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        var n = 0
        for (song in songs) {
            val key = song.id.toString()
            val lyrics = repo.peek(key)?.takeIf { it.synced } ?: continue
            val artist = song.artist.takeIf { it != "Unknown artist" }.orEmpty()
            val lines = lyrics.lines.shifted(-OffsetStore.get(c, key).toLong())
            val text = LrcExport.build(song.title, artist, lines, lyrics.hasWordTiming, lyrics.source)
            val name = fileName(song.title, artist)
            try {
                val target = existing[name.lowercase()]
                    ?: DocumentsContract.createDocument(c.contentResolver, parent, "application/octet-stream", name)
                    ?: continue
                c.contentResolver.openOutputStream(target, "wt")?.use { it.write(text.toByteArray()) }
                n++
            } catch (e: Exception) {
                // skip this song
            }
        }
        return n
    }
}
