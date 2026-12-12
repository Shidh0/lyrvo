package com.lyrvo.app.lyrics

/**
 * The queries sent to every source, in priority order (at most 4).
 * The album is never sent: when a file has no album tag Android fills in the folder name.
 */
object QueryVariants {
    private const val QUOTES = "\"'`“”„‘’‚「」『』«»"
    private const val MAX = 4
    private const val MAX_EXTRA = 4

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

        add("without feat.", stripQuotes(MetadataCleaner.stripFeat(cleaned)), artist)

        val list = out.values.toList().take(MAX)
        return if (list.isEmpty()) listOf(Variant("your tags", q)) else list
    }

    /**
     * Extra tries, used only when every normal try found nothing (artists listed together,
     * "- Remastered" suffixes, curly quotes and fullwidth letters). Never repeats a try already made.
     */
    fun extra(q: TrackQuery, tried: List<Variant>): List<Variant> {
        val seen = tried.map { key(it.query.title, it.query.artist) }.toMutableSet()
        val out = ArrayList<Variant>()
        fun add(label: String, title: String, artist: String) {
            val t = title.trim()
            val a = artist.trim()
            if (t.isEmpty() || a.isEmpty()) return
            if (seen.add(key(t, a))) out += Variant(label, TrackQuery(t, a, "", q.durationSec))
        }

        val artist = MetadataCleaner.cleanArtist(q.artist)
        val bare = stripQuotes(MetadataCleaner.stripFeat(MetadataCleaner.cleanTitle(q.title, artist)))
        val plain = MetadataCleaner.stripVersionSuffix(bare)
        val first = MetadataCleaner.primaryArtist(artist)
        val several = MetadataCleaner.hasSeveralArtists(artist)

        // Most likely first: all fixes together, then each fix alone. Only the first MAX_EXTRA are used.
        val lead = if (several) first else artist
        if (several) add("first artist only", bare, first)
        add("normalized spelling", MetadataCleaner.normalize(plain), MetadataCleaner.normalize(lead))
        add("without version suffix", plain, artist)
        if (several) add("first artist, no suffix", plain, first)
        return out.take(MAX_EXTRA)
    }

    /** The title used for a title-only lookup (no artist). */
    fun titleOnly(q: TrackQuery): String {
        val artist = MetadataCleaner.cleanArtist(q.artist)
        val bare = stripQuotes(MetadataCleaner.stripFeat(MetadataCleaner.cleanTitle(q.title, artist)))
        return MetadataCleaner.stripVersionSuffix(bare)
    }

    private fun key(title: String, artist: String) = title.lowercase() + "\u0000" + artist.lowercase()

    private fun stripQuotes(s: String): String {
        var t = s.trim()
        while (t.length >= 2 && t.first() in QUOTES && t.last() in QUOTES) {
            t = t.substring(1, t.length - 1).trim()
        }
        return t
    }
}
