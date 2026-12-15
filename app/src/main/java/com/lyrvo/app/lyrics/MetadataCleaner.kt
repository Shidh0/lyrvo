package com.lyrvo.app.lyrics

/** One way of asking a source about a song. */
data class Variant(val label: String, val query: TrackQuery)

/**
 * Cleans messy tags (official video, HD, remaster, "- Topic", track numbers...) so lyric
 * databases can match them. The original tags are always tried first.
 */
object MetadataCleaner {
    /** The built-in title cleaning rules (regular expressions, case-insensitive). Editable in Settings. */
    val DEFAULT_RULES: List<String> = listOf(
        // (Official Video), [Lyric Video], (Audio), (Visualizer), (MV) ...
        """\s*[（(\[【][^）)\]】]*?(?:official\s+)?(?:video|audio|music\s+video|lyrics?\s+video|visualizer|mv)[^）)\]】]*[）)\]】]""",
        // (Remastered 2011)
        """\s*[（(\[【][^）)\]】]*?remaster(?:ed)?(?:\s+\d{4})?[^）)\]】]*[）)\]】]""",
        // [HD] (4K) (Mono) ...
        """\s*[（(\[【](?:mono|stereo|hq|hd|4k|8k)[）)\]】]""",
        // Chinese "theme song / ending / insert song" tags
        """[（(\[【][^）)\]】]*(?:主题曲|片尾曲|插曲|片头曲|广告曲|推广曲)[^）)\]】]*[）)\]】]""",
        // anything in brackets that contains a colon
        """[（(\[【][^）)\]】]*[\uff1a:][^）)\]】]*[）)\]】]""",
    )

    /** Lines that are not valid regular expressions are skipped. */
    fun compile(lines: List<String>): List<Regex> = lines.map { it.trim() }.filter { it.isNotEmpty() }
        .mapNotNull { try { Regex(it, RegexOption.IGNORE_CASE) } catch (e: Exception) { null } }

    /** The rules in use (from Settings). */
    @Volatile var noise: List<Regex> = compile(DEFAULT_RULES)

    private val ARTIST_NOISE = listOf(
        Regex("""\s*-\s*topic\z""", RegexOption.IGNORE_CASE),
        Regex("""\s*vevo\z""", RegexOption.IGNORE_CASE),
    )

    private val TRACK_NUMBER = Regex("""^\s*\d{1,3}\s*[-._)]\s+""")
    private val FEAT = Regex(
        """\s*[（(\[]?\s*\b(?:feat|ft|featuring)\b\.?\s+[^）)\]]*[）)\]]?""",
        RegexOption.IGNORE_CASE,
    )
    // "AC/DC" stays in one piece: "&", "/" and "x" only separate artists when spaces surround them.
    private val ARTIST_SPLIT = Regex(
        """\s*(?:[,;、×]|\s[&/x]\s|\bfeat\b\.?|\bft\b\.?|\bfeaturing\b)\s*""",
        RegexOption.IGNORE_CASE,
    )

    // "Song - Remastered 2011", "Song - Single Version": only used by the fallback tries.
    private val VERSION_SUFFIX = Regex(
        """\s+[-–—]\s+(?:(?:\d{4}\s+)?(?:digital\s+)?remaster(?:ed)?(?:\s+\d{4})?(?:\s+version)?|(?:single|album|radio|mono|stereo|original|extended)\s+(?:version|edit|mix)|mono|stereo|explicit|bonus\s+track)\s*\z""",
        RegexOption.IGNORE_CASE,
    )
    private val NAME_TOKEN = Regex("""[\p{L}\p{N}]+""")
    private val STOP_WORDS = setOf("the", "and", "feat", "ft", "of")
    private val WS = Regex("\\s+")

    fun cleanTitle(title: String, artist: String = ""): String {
        var t = title.trim()
        if (t.none { it.isWhitespace() } && t.contains('_')) t = t.replace('_', ' ')
        var changed = true
        var guard = 0
        while (changed && guard++ < 5) {
            changed = false
            for (re in noise) {
                val n = re.replace(t, "")
                if (n != t) {
                    t = n
                    changed = true
                }
            }
        }
        t = TRACK_NUMBER.replace(t, "")
        t = stripArtistPrefix(t, artist)
        return WS.replace(t, " ").trim()
    }

    fun cleanArtist(artist: String): String {
        var a = artist.trim()
        for (re in ARTIST_NOISE) a = re.replace(a, "")
        return WS.replace(a, " ").trim()
    }

    fun stripFeat(title: String): String = WS.replace(FEAT.replace(title, ""), " ").trim()

    fun splitArtists(artist: String): List<String> =
        ARTIST_SPLIT.split(artist).map { it.trim() }.filter { it.isNotBlank() }

    fun primaryArtist(artist: String): String = splitArtists(artist).firstOrNull() ?: artist.trim()

    /** True when the tag lists more than one artist. */
    fun hasSeveralArtists(artist: String): Boolean = splitArtists(artist).size > 1

    /** Spelling differences that should not matter: fullwidth letters, curly quotes, odd dashes, spacing. */
    fun normalize(s: String): String {
        val straight = s.replace('’', '\'').replace('‘', '\'').replace('`', '\'').replace('´', '\'')
            .replace('“', '"').replace('”', '"')
            .replace('–', '-').replace('—', '-').replace('―', '-')
        val nfkc = java.text.Normalizer.normalize(straight, java.text.Normalizer.Form.NFKC)
        return WS.replace(nfkc, " ").trim()
    }

    /** "Song - Remastered 2011" or "Song - Single Version" becomes "Song". */
    fun stripVersionSuffix(title: String): String = VERSION_SUFFIX.replace(title, "").trim()

    /** A loose key: two titles with the same key count as the same song title. */
    fun titleKey(title: String): String =
        normalize(stripVersionSuffix(stripFeat(cleanTitle(title)))).lowercase()

    private fun nameTokens(s: String): Set<String> =
        NAME_TOKEN.findAll(normalize(s).lowercase()).map { it.value }
            .filter { it.length > 1 && it !in STOP_WORDS }.toSet()

    /**
     * True when two artist names share at least one real word ("Hatsune Miku, Teto" and "Hatsune Miku"), or when one
     * name from each side is the same name written without separators. The second rule is for names made of single
     * letters or symbols ("S.H.E", "B'z", "H△G"), which have no real word to compare.
     */
    fun sameArtist(a: String, b: String): Boolean {
        if (nameTokens(a).intersect(nameTokens(b)).isNotEmpty()) return true
        val whole = splitArtists(b).map { compact(it) }.filter { it.isNotEmpty() }.toSet()
        return splitArtists(a).any { compact(it) in whole }
    }

    private fun compact(s: String): String = normalize(s).lowercase().filter { it.isLetterOrDigit() }

    /** "Artist - Song" in the title tag becomes "Song". */
    private fun stripArtistPrefix(title: String, artist: String): String {
        val idx = title.indexOf(" - ")
        if (idx <= 0 || artist.isBlank()) return title
        val left = title.substring(0, idx).trim()
        val names = splitArtists(artist) + artist
        return if (names.any { it.equals(left, ignoreCase = true) }) title.substring(idx + 3).trim() else title
    }

    /** The queries to try, in order, without duplicates. Never empty. */
    fun variants(q: TrackQuery): List<Variant> {
        val out = LinkedHashMap<String, Variant>()
        fun add(label: String, title: String, artist: String, album: String) {
            if (title.isBlank() || artist.isBlank()) return
            val key = title.lowercase() + "\u0000" + artist.lowercase()
            if (key !in out) out[key] = Variant(label, TrackQuery(title, artist, album, q.durationSec))
        }
        add("your tags", q.title, q.artist, q.album)
        val artist = cleanArtist(q.artist)
        val title = cleanTitle(q.title, artist)
        add("cleaned tags", title, artist, q.album)
        add("main artist, no album", stripFeat(title), primaryArtist(artist), "")
        if (out.isEmpty()) out["original"] = Variant("your tags", q)
        return out.values.toList()
    }
}

/** Removes credit and advertising lines that some sources mix into the lyrics. */
object LyricsFilter {
    private val NOISE = Regex(
        listOf(
            """未经.*?(?:不得|禁止)""",
            """本作品声明.*?著作权权利保留.*?不得""",
            """本字幕由TME AI技术生成""",
            """部分素材源自网络""",
            """酷我音乐.*?特别出品""",
            """酷狗.*?星曜计划""",
            """酷狗.*?国潮""",
            """酷狗音乐.*?就是歌多""",
            """听国潮.*?酷狗""",
            """未经许可.*?(?:翻唱|盗版)""",
            """本作品.*?授权""",
            """已获得.*?授权""",
            """星曜计划.*?企划""",
            """黑胶复刻""",
            """此歌曲为没有填词的纯音乐""",
            """纯音乐，请欣赏""",
            """此歌曲由Vemus未音APP\.制作 音乐创作如此简单！""",
            """酷狗音乐『万物皆可dj』企划""",
            """『听dj, 到中国酷狗』""",
            """本歌曲来自〖飓风计划〗""",
            """10亿现金激励，千亿流量扶持！""",
            """版权所有\s*未经\s*许可\s*请勿\s*使用""",
            """想听的歌在评\s*论区""",
        ).joinToString("|"),
    )

    fun clean(lines: List<LyricLine>): List<LyricLine> =
        lines.filterNot { NOISE.containsMatchIn(it.text) }
}
