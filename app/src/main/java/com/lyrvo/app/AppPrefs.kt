package com.lyrvo.app

import android.content.Context

/** Display and behaviour choices from Settings. */
object AppPrefs {
    private fun p(c: Context) = c.applicationContext.getSharedPreferences("lyrvo_app", Context.MODE_PRIVATE)

    fun keepScreenOn(c: Context) = p(c).getBoolean("keep_screen_on", false)
    fun setKeepScreenOn(c: Context, v: Boolean) = p(c).edit().putBoolean("keep_screen_on", v).apply()

    fun textScale(c: Context) = p(c).getFloat("text_scale", 1f)
    fun setTextScale(c: Context, v: Float) = p(c).edit().putFloat("text_scale", v).apply()

    /** Added to every song's own timing offset (for example for Bluetooth delay), in ms. */
    fun globalOffset(c: Context) = p(c).getInt("global_offset", 0)
    fun setGlobalOffset(c: Context, v: Int) = p(c).edit().putInt("global_offset", v).apply()

    /** Extra title-cleaning rules: one regular expression per line, matches are removed from titles. */
    fun rulesText(c: Context) = p(c).getString("clean_rules", "").orEmpty()
    fun setRulesText(c: Context, v: String) = p(c).edit().putString("clean_rules", v).apply()
    fun rules(c: Context): List<Regex> = rulesText(c).lines().map { it.trim() }.filter { it.isNotEmpty() }
        .mapNotNull { try { Regex(it, RegexOption.IGNORE_CASE) } catch (e: Exception) { null } }
}
