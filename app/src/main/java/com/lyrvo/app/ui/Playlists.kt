package com.lyrvo.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lyrvo.app.PlaylistStore
import com.lyrvo.app.Song

const val FAVORITES_ID = "__favorites__"

/** One playlist (or Favourites) resolved to the songs that exist in the library right now. */
class PlaylistView(val id: String, val name: String, val songs: List<Song>, val isFavorites: Boolean)

/** A request to ask for a playlist name (new or rename). */
class NameRequest(val title: String, val initial: String, val onDone: (String) -> Unit)

/** What the ⋮ menu of a song can do besides favouriting. */
class SongActions(
    val onAddToPlaylist: (Song) -> Unit,
    val removeLabel: String? = null,
    val onRemove: ((Song) -> Unit)? = null,
    val onPlayNext: ((Song) -> Unit)? = null,
    val onAddToQueue: ((Song) -> Unit)? = null,
)

@Composable
fun SongMenu(song: Song, actions: SongActions) {
    var open by remember { mutableStateOf(false) }
    val fav = song.id in PlaylistStore.data.favorites
    val removeLabel = actions.removeLabel
    val remove = actions.onRemove
    val playNext = actions.onPlayNext
    val addToQueue = actions.onAddToQueue
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Rounded.MoreVert, contentDescription = "Song options")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(if (fav) "Remove from favourites" else "Add to favourites") },
                leadingIcon = {
                    Icon(if (fav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, contentDescription = null)
                },
                onClick = {
                    open = false
                    PlaylistStore.toggleFavorite(song.id)
                },
            )
            if (playNext != null) {
                DropdownMenuItem(
                    text = { Text("Play next") },
                    leadingIcon = { Icon(Icons.Rounded.PlayArrow, contentDescription = null) },
                    onClick = { open = false; playNext(song) },
                )
            }
            if (addToQueue != null) {
                DropdownMenuItem(
                    text = { Text("Add to queue") },
                    leadingIcon = { Icon(Icons.Rounded.QueueMusic, contentDescription = null) },
                    onClick = { open = false; addToQueue(song) },
                )
            }
            DropdownMenuItem(
                text = { Text("Add to playlist") },
                leadingIcon = { Icon(Icons.Rounded.QueueMusic, contentDescription = null) },
                onClick = {
                    open = false
                    actions.onAddToPlaylist(song)
                },
            )
            if (removeLabel != null && remove != null) {
                DropdownMenuItem(
                    text = { Text(removeLabel) },
                    onClick = {
                        open = false
                        remove(song)
                    },
                )
            }
        }
    }
}

@Composable
fun PlaylistsTab(
    favorites: PlaylistView,
    lists: List<PlaylistView>,
    onOpen: (PlaylistView) -> Unit,
    onNew: () -> Unit,
    onRename: (PlaylistView) -> Unit,
    onDelete: (PlaylistView) -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            OutlinedButton(onClick = onNew, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Icon(Icons.Rounded.Add, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("New playlist")
            }
        }
        item { PlaylistRow(favorites, onOpen, null, null) }
        items(lists, key = { it.id }) { PlaylistRow(it, onOpen, onRename, onDelete) }
        if (lists.isEmpty()) {
            item {
                Text(
                    "Make a playlist, then add songs from the ⋮ menu of any song.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
    }
}

@Composable
private fun PlaylistRow(
    p: PlaylistView,
    onOpen: (PlaylistView) -> Unit,
    onRename: ((PlaylistView) -> Unit)?,
    onDelete: ((PlaylistView) -> Unit)?,
) {
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onOpen(p) }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (p.isFavorites) {
            Box(
                Modifier
                    .size(54.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.Favorite,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        } else {
            ArtImage(p.songs.firstOrNull()?.id?.toString(), Modifier.size(54.dp), px = 128, corner = 12.dp)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                p.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${p.songs.size} songs",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (onRename != null && onDelete != null) {
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "Playlist options")
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; onRename(p) })
                    DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; onDelete(p) })
                }
            }
        }
    }
}

@Composable
fun PlaylistDetail(
    p: PlaylistView,
    playingId: String?,
    showFolder: Boolean,
    actions: SongActions,
    onBack: () -> Unit,
    onShuffle: () -> Unit = {},
    /** Moves a song up (-1) or down (+1); null hides the reorder button (Favourites). */
    onMove: ((Song, Int) -> Unit)? = null,
    onPlay: (Int) -> Unit,
) {
    var reordering by remember { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(Modifier.fillMaxWidth()) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to playlists")
                    }
                }
                Text(p.name, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                Text(
                    "${p.songs.size} songs",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (p.songs.isNotEmpty()) {
                    Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Button(onClick = { onPlay(0) }) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Play")
                        }
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(onClick = onShuffle) {
                            Icon(Icons.Rounded.Shuffle, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Shuffle")
                        }
                    }
                    if (onMove != null && p.songs.size > 1) {
                        TextButton(onClick = { reordering = !reordering }) {
                            Text(if (reordering) "Done" else "Reorder")
                        }
                    }
                } else {
                    Text(
                        if (p.isFavorites) "Tap ♡ in the player, or use the ⋮ menu of a song."
                        else "Add songs from the ⋮ menu of any song.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 16.dp),
                    )
                }
            }
        }
        itemsIndexed(p.songs, key = { _, s -> s.id }) { index, song ->
            if (reordering && onMove != null) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        SongRow(song, isCurrent = song.id.toString() == playingId, showFolder = showFolder, actions = null) { }
                    }
                    IconButton(onClick = { onMove(song, -1) }, enabled = index > 0) {
                        Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Move up")
                    }
                    IconButton(onClick = { onMove(song, 1) }, enabled = index < p.songs.lastIndex) {
                        Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Move down")
                    }
                }
            } else {
                SongRow(song, isCurrent = song.id.toString() == playingId, showFolder = showFolder, actions = actions) {
                    onPlay(index)
                }
            }
        }
    }
}

@Composable
fun NameDialog(title: String, initial: String, onDone: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                label = { Text("Name") },
            )
        },
        confirmButton = {
            TextButton(onClick = { onDone(text.trim()) }, enabled = text.isNotBlank()) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun AddToPlaylistDialog(
    lists: List<PlaylistView>,
    onPick: (PlaylistView) -> Unit,
    onNew: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add to playlist") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                TextButton(onClick = onNew) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("New playlist")
                }
                lists.forEach { p -> TextButton(onClick = { onPick(p) }) { Text(p.name) } }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
