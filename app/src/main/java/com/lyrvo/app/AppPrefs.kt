package com.lyrvo.app

import com.lyrvo.app.lyrics.MetadataCleaner

import android.content.Context

/** Display and behaviour choices from Settings. */
object AppPrefs {
    private fun p(c: Context) = c.applicationContext.getSharedPreferences("lyrvo_app", Context.MODE_PRIVATE)

    fun keepScreenOn(c: Context) = p(c).getBoolean("keep_screen_on", false)
    fun setKeepScreenOn(c: Context, v: Boolean) = p(c).edit().putBoolean("keep_screen_on", v).apply()

    /** Lyrics effects: blur on distant lines, shrink and fade of nearby lines, art backdrop in the player. */
    fun lyricBlur(c: Context) = p(c).getBoolean("lyric_blur", true)
    fun setLyricBlur(c: Context, v: Boolean) = p(c).edit().putBoolean("lyric_blur", v).apply()
    fun lyricMotion(c: Context) = p(c).getBoolean("lyric_motion", true)
    fun setLyricMotion(c: Context, v: Boolean) = p(c).edit().putBoolean("lyric_motion", v).apply()
    /** Moving glow on the player backdrop and dancing equalizer bars. */
    fun motionFx(c: Context) = p(c).getBoolean("motion_fx", true)
    fun setMotionFx(c: Context, v: Boolean) = p(c).edit().putBoolean("motion_fx", v).apply()
    fun artBackdrop(c: Context) = p(c).getBoolean("art_backdrop", true)
    fun setArtBackdrop(c: Context, v: Boolean) = p(c).edit().putBoolean("art_backdrop", v).apply()

    /** Silent parts at least this many seconds long show three dots; 0 turns the dots off. */
    fun gapSeconds(c: Context) = p(c).getInt("gap_seconds", 4)
    fun setGapSeconds(c: Context, v: Int) = p(c).edit().putInt("gap_seconds", v).apply()

    fun textScale(c: Context) = p(c).getFloat("text_scale", 1f)
    fun setTextScale(c: Context, v: Float) = p(c).edit().putFloat("text_scale", v).apply()

    /** Added to every song's own timing offset (for example for Bluetooth delay), in ms. */
    fun globalOffset(c: Context) = p(c).getInt("global_offset", 0)
    fun setGlobalOffset(c: Context, v: Int) = p(c).edit().putInt("global_offset", v).apply()

    /** Extra title-cleaning rules: one regular expression per line, matches are removed from titles. */
    fun rulesText(c: Context): String =
        p(c).getString("clean_rules", null) ?: MetadataCleaner.DEFAULT_RULES.joinToString("\n")
    fun setRulesText(c: Context, v: String) = p(c).edit().putString("clean_rules", v).apply()
    fun rules(c: Context): List<Regex> = MetadataCleaner.compile(rulesText(c).lines())
}
