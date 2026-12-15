package com.lyrvo.app.lyrics

import android.content.Context

/** All known providers plus the user's order / enabled choices (stored in SharedPreferences). */
class ProviderRegistry private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("lyrvo_providers", Context.MODE_PRIVATE)

    /** Add new providers here. */
    val all: List<LyricsProvider> = listOf(
        LrclibProvider(), UnisonProvider(), AmllProvider(context.applicationContext),
        BetterLyricsProvider(), BetterLyricsKugouProvider(), BetterLyricsQqProvider(),
    )
    private val byId = all.associateBy { it.id }

    fun ordered(): List<LyricsProvider> {
        val saved = (prefs.getString("order", "") ?: "").split(",").filter { it.isNotBlank() }
        val byId = all.associateBy { it.id }
        val first = saved.mapNotNull { byId[it] }
        return first + all.filter { it !in first }
    }

    fun isEnabled(id: String): Boolean = prefs.getBoolean("enabled_$id", byId[id]?.defaultEnabled ?: true)

    fun setEnabled(id: String, enabled: Boolean) {
        prefs.edit().putBoolean("enabled_$id", enabled).apply()
    }

    fun setOrder(ids: List<String>) {
        prefs.edit().putString("order", ids.joinToString(",")).apply()
    }

    fun active(): List<LyricsProvider> = ordered().filter { isEnabled(it.id) }

    companion object {
        @Volatile private var instance: ProviderRegistry? = null

        fun get(context: Context): ProviderRegistry =
            instance ?: synchronized(this) {
                instance ?: ProviderRegistry(context.applicationContext).also { instance = it }
            }
    }
}
