package com.lyrvo.app.lyrics

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.lyrvo.app.Song
import org.json.JSONObject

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

    fun backupName(title: String, artist: String) = fileName(title, artist).removeSuffix(".lrc") + ".lyrvo.json"

    fun importOn(c: Context) = prefs(c).getBoolean("import_on", true)
    fun setImportOn(c: Context, on: Boolean) = prefs(c).edit().putBoolean("import_on", on).apply()

    /** Where the folder picker opens first: Music/lyrics. */
    val DEFAULT_START: Uri = DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Music/lyrics")

    fun lrcCopies(c: Context) = prefs(c).getBoolean("lrc_copies", true)
    fun setLrcCopies(c: Context, on: Boolean) = prefs(c).edit().putBoolean("lrc_copies", on).apply()

    private fun readFile(c: Context, name: String): String? {
        val tree = tree(c) ?: return null
        val uri = list(c, tree)[name.lowercase()] ?: return null
        return c.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
    }

    /** The exact saved entry and offset from a Lyrvo backup file, or null. Never throws. */
    fun findBackup(c: Context, title: String, artist: String): Pair<String, Int>? {
        if (!importOn(c)) return null
        return try {
        val o = JSONObject(readFile(c, backupName(title, artist.takeIf { it != "Unknown artist" }.orEmpty())) ?: return null)
        o.getJSONObject("entry").toString() to o.optInt("offsetMs", 0)
    } catch (e: Exception) {
        null
    }
    }

    /** Lyrics from an exported .lrc file for this song, or null. Never throws. */
    fun find(c: Context, title: String, artist: String): Lyrics? {
        if (!importOn(c)) return null
        return try {
        val raw = readFile(c, fileName(title, artist.takeIf { it != "Unknown artist" }.orEmpty())) ?: return null
        val source = Regex("""\[by:Lyrics from (.+?), exported with Lyrvo]""").find(raw)?.groupValues?.get(1)
        val format = if (EnhancedLrcParser.hasWordTags(raw)) LyricsFormat.ENHANCED_LRC else LyricsFormat.LRC
        buildLyrics(raw, format, Attribution(source ?: "Imported file", null))
    } catch (e: Exception) {
        null
    }
    }

    /**
     * Writes a lossless backup (.lyrvo.json: the saved entry exactly as stored, plus the offset) for every
     * song with saved lyrics, and optionally an .lrc copy for other players. Returns the number of songs.
     */
    fun exportAll(c: Context, repo: LyricsRepository, songs: List<Song>): Int {
        val tree = tree(c) ?: return 0
        val existing = list(c, tree)
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        fun write(name: String, text: String) {
            val target = existing[name.lowercase()]
                ?: DocumentsContract.createDocument(c.contentResolver, parent, "application/octet-stream", name)
                ?: return
            c.contentResolver.openOutputStream(target, "wt")?.use { it.write(text.toByteArray()) }
        }
        var n = 0
        for (song in songs) {
            val key = song.id.toString()
            val entry = repo.entryJson(key) ?: continue
            val artist = song.artist.takeIf { it != "Unknown artist" }.orEmpty()
            val offset = OffsetStore.get(c, key)
            try {
                val backup = JSONObject().put("lyrvo", 1).put("title", song.title).put("artist", artist)
                    .put("offsetMs", offset).put("entry", JSONObject(entry))
                write(backupName(song.title, artist), backup.toString())
                val lyrics = repo.peek(key)
                if (lrcCopies(c) && lyrics != null && lyrics.synced) {
                    val lines = lyrics.lines.shifted(-offset.toLong())
                    write(fileName(song.title, artist), LrcExport.build(song.title, artist, lines, lyrics.hasWordTiming, lyrics.source))
                }
                n++
            } catch (e: Exception) {
                // skip this song
            }
        }
        return n
    }
}
