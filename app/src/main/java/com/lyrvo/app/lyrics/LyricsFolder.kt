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
    fun setTree(c: Context, uri: Uri) = prefs(c).edit().putString("tree", uri.toString()).remove("root").apply()

    /** The document the files live in: the chosen folder, or a subfolder made inside it. */
    private fun rootId(c: Context, tree: Uri): String =
        prefs(c).getString("root", null) ?: DocumentsContract.getTreeDocumentId(tree)

    /** A readable name of the folder in use, such as Music/lyrics. */
    fun label(c: Context): String =
        tree(c)?.let { rootId(c, it).removePrefix("primary:") } ?: "No folder chosen"

    /** Uses (and creates if missing) a folder called [name] inside the chosen folder. */
    fun useSubfolder(c: Context, name: String): Boolean {
        val tree = tree(c) ?: return false
        return try {
            val parentId = DocumentsContract.getTreeDocumentId(tree)
            if (parentId.substringAfterLast('/').equals(name, ignoreCase = true)) return true
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId)
            val columns = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
            )
            var found: String? = null
            c.contentResolver.query(children, columns, null, null, null)?.use {
                while (it.moveToNext()) {
                    if (it.getString(1).equals(name, ignoreCase = true) &&
                        it.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR
                    ) found = it.getString(0)
                }
            }
            if (found == null) {
                val parent = DocumentsContract.buildDocumentUriUsingTree(tree, parentId)
                val made = DocumentsContract.createDocument(
                    c.contentResolver, parent, DocumentsContract.Document.MIME_TYPE_DIR, name,
                ) ?: return false
                found = DocumentsContract.getDocumentId(made)
            }
            prefs(c).edit().putString("root", found).apply()
            true
        } catch (e: Exception) {
            false
        }
    }

    fun fileName(title: String, artist: String): String =
        "$title - $artist".replace(Regex("[\\\\/:*?\"<>|]"), "_") + ".lrc"

    private fun list(c: Context, tree: Uri): Map<String, Uri> {
        val out = HashMap<String, Uri>()
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, rootId(c, tree))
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
    val DEFAULT_START: Uri = DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Music")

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
    fun exportAll(
        c: Context,
        repo: LyricsRepository,
        songs: List<Song>,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): Int {
        val tree = tree(c) ?: return 0
        val existing = list(c, tree)
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, rootId(c, tree))
        fun write(name: String, text: String) {
            val target = existing[name.lowercase()]
                ?: DocumentsContract.createDocument(c.contentResolver, parent, "application/octet-stream", name)
                ?: return
            c.contentResolver.openOutputStream(target, "wt")?.use { it.write(text.toByteArray()) }
        }
        var n = 0
        val todo = songs.filter { repo.hasSaved(it.id.toString()) }
        for ((i, song) in todo.withIndex()) {
            onProgress(i, todo.size)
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
        onProgress(todo.size, todo.size)
        return n
    }
}
