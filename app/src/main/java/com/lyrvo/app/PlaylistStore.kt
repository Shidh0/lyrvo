package com.lyrvo.app

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class Playlist(val id: String, val name: String, val songIds: List<Long>)

/** Favourites (newest first) and the user's playlists. Songs are kept by their MediaStore id. */
class PlaylistData(val favorites: List<Long>, val lists: List<Playlist>)

/**
 * Favourites and playlists, saved on the phone as JSON. Compose reads [data], so screens update
 * when anything changes. Call [init] once before the screen is shown.
 */
object PlaylistStore {
    var data by mutableStateOf(PlaylistData(emptyList(), emptyList()))
        private set

    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences("playlists", Context.MODE_PRIVATE)
        prefs = p
        data = parse(p.getString("data", null))
    }

    fun toggleFavorite(songId: Long) {
        val f = data.favorites
        commit(PlaylistData(if (songId in f) f - songId else listOf(songId) + f, data.lists))
    }

    /** Makes a playlist and returns its id. */
    fun create(name: String): String {
        val id = UUID.randomUUID().toString().take(8)
        commit(PlaylistData(data.favorites, data.lists + Playlist(id, name.trim(), emptyList())))
        return id
    }

    fun rename(id: String, name: String) {
        commit(PlaylistData(data.favorites, data.lists.map { if (it.id == id) Playlist(it.id, name.trim(), it.songIds) else it }))
    }

    fun delete(id: String) {
        commit(PlaylistData(data.favorites, data.lists.filter { it.id != id }))
    }

    /** Adds the song at the end; a song is only listed once. */
    fun addSong(playlistId: String, songId: Long) {
        commit(
            PlaylistData(
                data.favorites,
                data.lists.map {
                    if (it.id == playlistId && songId !in it.songIds) Playlist(it.id, it.name, it.songIds + songId) else it
                },
            ),
        )
    }

    fun removeSong(playlistId: String, songId: Long) {
        commit(
            PlaylistData(
                data.favorites,
                data.lists.map { if (it.id == playlistId) Playlist(it.id, it.name, it.songIds - songId) else it },
            ),
        )
    }

    /** Swaps two songs of a playlist (used by the reorder arrows). */
    fun swapSongs(playlistId: String, a: Long, b: Long) {
        commit(
            PlaylistData(
                data.favorites,
                data.lists.map { pl ->
                    if (pl.id != playlistId) pl else {
                        val ids = pl.songIds.toMutableList()
                        val i = ids.indexOf(a)
                        val j = ids.indexOf(b)
                        if (i >= 0 && j >= 0) { ids[i] = b; ids[j] = a }
                        Playlist(pl.id, pl.name, ids)
                    }
                },
            ),
        )
    }

    private fun commit(d: PlaylistData) {
        data = d
        prefs?.edit()?.putString("data", toJson(d))?.apply()
    }

    private fun toJson(d: PlaylistData): String {
        val root = JSONObject()
        root.put("fav", JSONArray(d.favorites))
        val lists = JSONArray()
        for (p in d.lists) {
            lists.put(
                JSONObject()
                    .put("id", p.id)
                    .put("name", p.name)
                    .put("songs", JSONArray(p.songIds)),
            )
        }
        root.put("lists", lists)
        return root.toString()
    }

    private fun parse(text: String?): PlaylistData {
        if (text.isNullOrBlank()) return PlaylistData(emptyList(), emptyList())
        return try {
            val root = JSONObject(text)
            val fav = longs(root.optJSONArray("fav"))
            val arr = root.optJSONArray("lists") ?: JSONArray()
            val lists = (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                Playlist(o.getString("id"), o.optString("name", "Playlist"), longs(o.optJSONArray("songs")))
            }
            PlaylistData(fav, lists)
        } catch (e: Exception) {
            PlaylistData(emptyList(), emptyList())
        }
    }

    private fun longs(a: JSONArray?): List<Long> =
        if (a == null) emptyList() else (0 until a.length()).map { a.getLong(it) }
}
