package com.lyrvo.app.lyrics

/**
 * The queries sent to every source, in priority order (at most 4).
 * The album is never sent: when a file has no album tag Android fills in the folder name.
 */
object QueryVariants {
    private val DASH = Regex("""\s+[-–—―|｜]\s+""")
    private const val QUOTES = "\"'`“”„‘’‚「」『』«»"
    private const val MAX = 4

    fun build(q: TrackQuery): List<Variant> {
        val out = LinkedHashMap<String, Variant>()
        fun add(label: String, title: String, artist: String) {
            val t = title.trim()
            val a = artist.trim()
            if (t.isEmpty() || a.isEmpty()) return
            val key = t.lowercase() + "\u0000" + a.lowercase()
            if (key !in out) out[key] = Variant(label, TrackQuery(t, a, "", q.durationSec))
        }

        val artist = MetadataCleaner.cleanArtist(q.artist)
        val cleaned = MetadataCleaner.cleanTitle(q.title, artist)

        add("your tags", q.title, q.artist)
        add("cleaned tags", cleaned, artist)

        // "Artist - Title" ripped from YouTube: try the part after the dash as the title
        val parts = DASH.split(cleaned, 2)
        if (parts.size == 2) {
            val left = stripQuotes(MetadataCleaner.stripFeat(parts[0]))
            val right = stripQuotes(MetadataCleaner.stripFeat(parts[1]))
            add("title after dash", right, artist)
            add("artist from title", right, MetadataCleaner.primaryArtist(left))
        }
        add("without feat.", stripQuotes(MetadataCleaner.stripFeat(cleaned)), artist)

        val list = out.values.toList().take(MAX)
        return if (list.isEmpty()) listOf(Variant("your tags", q)) else list
    }

    private fun stripQuotes(s: String): String {
        var t = s.trim()
        while (t.length >= 2 && t.first() in QUOTES && t.last() in QUOTES) {
            t = t.substring(1, t.length - 1).trim()
        }
        return t
    }
}
