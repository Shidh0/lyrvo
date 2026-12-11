package com.lyrvo.app

import android.content.Context

/** Library choices from Settings: which folders are hidden and whether rows show the folder. */
object LibraryPrefs {
    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("lyrvo_library", Context.MODE_PRIVATE)

    fun hiddenFolders(context: Context): Set<String> =
        prefs(context).getStringSet("hidden_folders", null)?.toSet() ?: emptySet()

    fun setHidden(context: Context, folder: String, hidden: Boolean) {
        val set = hiddenFolders(context).toMutableSet()
        if (hidden) set.add(folder) else set.remove(folder)
        prefs(context).edit().putStringSet("hidden_folders", set).apply()
    }

    fun showFolder(context: Context): Boolean = prefs(context).getBoolean("show_folder", true)

    fun setShowFolder(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("show_folder", on).apply()
    }
}
