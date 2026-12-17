package com.lyrvo.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import android.widget.Toast
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import com.lyrvo.app.PlaylistStore
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.SideEffect
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.lyrvo.app.LibraryPrefs
import com.lyrvo.app.PlayerConnection
import com.lyrvo.app.Song
import com.lyrvo.app.SongRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem

private val AUDIO_PERMISSION =
    if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
    else Manifest.permission.READ_EXTERNAL_STORAGE

@Composable
fun LibraryScreen(
    player: PlayerConnection,
    refreshKey: Int,
    onOpenPlayer: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    FirstRunPrompts()
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, AUDIO_PERMISSION) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var songs by remember { mutableStateOf<List<Song>?>(null) }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted = it }

    LaunchedEffect(granted) {
        if (granted) {
            songs = withContext(Dispatchers.IO) { SongRepository.loadSongs(context) }
        }
    }

    var search by rememberSaveable { mutableStateOf("") }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var openAlbumKey by rememberSaveable { mutableStateOf<String?>(null) }
    var openPlaylistId by rememberSaveable { mutableStateOf<String?>(null) }
    var nameRequest by remember { mutableStateOf<NameRequest?>(null) }
    var deleteTarget by remember { mutableStateOf<PlaylistView?>(null) }
    var addTarget by remember { mutableStateOf<Song?>(null) }
    val focus = LocalFocusManager.current
    SideEffect { NowPlaying.playing = player.isPlaying }
    BackHandler(enabled = search.isNotEmpty()) {
        search = ""
        focus.clearFocus()
    }
    // Settings can hide folders or turn folder names on; refreshKey changes when it closes.
    val hidden = remember(refreshKey) { LibraryPrefs.hiddenFolders(context) }
    val showFolder = remember(refreshKey) { LibraryPrefs.showFolder(context) }
    val minSec = remember(refreshKey) { LibraryPrefs.minSeconds(context) }
    val visible = remember(songs, hidden, minSec) {
        songs?.filter { it.folder !in hidden && it.durationMs >= minSec * 1000L }
    }
    LaunchedEffect(visible, player.connected) {
        visible?.let { v ->
            player.restoreLast(v)
            // A folder hidden in Settings also leaves the queue that is playing (the song playing stays).
            if (player.connected) player.keepOnly(v.map { it.id.toString() }.toSet())
        }
    }
    val shown = remember(visible, search) { visible?.let { filterSongs(it, search) } }
    val albums = remember(visible) { visible?.let { buildAlbums(it) } }
    val shownAlbums = remember(albums, search) { albums?.let { filterAlbums(it, search) } }
    val openAlbum = albums?.firstOrNull { it.key == openAlbumKey }
    BackHandler(enabled = openAlbum != null) { openAlbumKey = null }

    // Favourites and playlists: saved ids, resolved to the songs that are in the library right now.
    val byId = remember(visible) { visible.orEmpty().associateBy { it.id } }
    val saved = PlaylistStore.data
    val favView = PlaylistView(FAVORITES_ID, "Favourites", saved.favorites.mapNotNull { byId[it] }, true)
    val listViews = saved.lists.map { pl ->
        PlaylistView(pl.id, pl.name, pl.songIds.mapNotNull { byId[it] }, false)
    }
    val openList = when (openPlaylistId) {
        null -> null
        FAVORITES_ID -> favView
        else -> listViews.firstOrNull { it.id == openPlaylistId }
    }
    BackHandler(enabled = openList != null) { openPlaylistId = null }
    val playNext: (Song) -> Unit = {
        player.playNext(it)
        Toast.makeText(context, "Plays next", Toast.LENGTH_SHORT).show()
    }
    val addToQueue: (Song) -> Unit = {
        player.addToQueue(it)
        Toast.makeText(context, "Added to the queue", Toast.LENGTH_SHORT).show()
    }
    val songActions = SongActions(onAddToPlaylist = { addTarget = it }, onPlayNext = playNext, onAddToQueue = addToQueue)
    val listActions = SongActions(
        onAddToPlaylist = { addTarget = it },
        onPlayNext = playNext,
        onAddToQueue = addToQueue,
        removeLabel = "Remove from playlist",
        onRemove = { song -> openList?.let { PlaylistStore.removeSong(it.id, song.id) } },
    )

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.systemBarsPadding().imePadding()) {
            val list = visible
            Header(count = list?.size, onSettings = onOpenSettings)
            if (!list.isNullOrEmpty() && openAlbum == null && openList == null && tab != 2) {
                SearchBar(search, onChange = { search = it })
            }
            Box(Modifier.weight(1f)) {
                when {
                    !granted -> PermissionPrompt { launcher.launch(AUDIO_PERMISSION) }
                    list == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                    list.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            if (songs.isNullOrEmpty()) "No songs found on this device"
                            else "All folders are turned off. Turn some on in Settings.",
                        )
                    }
                    openAlbum != null -> AlbumDetail(
                        openAlbum, player.currentMediaId, showFolder, songActions,
                        onBack = { openAlbumKey = null },
                    ) { index ->
                        player.playQueue(openAlbum.songs, index)
                    }
                    openList != null -> PlaylistDetail(
                        openList, player.currentMediaId, showFolder,
                        if (openList.isFavorites) songActions else listActions,
                        onBack = { openPlaylistId = null },
                        onShuffle = { player.playShuffled(openList.songs) },
                        onMove = if (openList.isFavorites) null else ({ song: Song, delta: Int ->
                            val at = openList.songs.indexOfFirst { it.id == song.id }
                            val other = openList.songs.getOrNull(at + delta)
                            if (at >= 0 && other != null) PlaylistStore.swapSongs(openList.id, song.id, other.id)
                        }),
                    ) { index ->
                        player.playQueue(openList.songs, index)
                    }
                    tab == 2 -> PlaylistsTab(
                        favorites = favView,
                        lists = listViews,
                        onOpen = { openPlaylistId = it.id },
                        onNew = {
                            nameRequest = NameRequest("New playlist", "") { name -> PlaylistStore.create(name) }
                        },
                        onRename = { pv ->
                            nameRequest = NameRequest("Rename playlist", pv.name) { name -> PlaylistStore.rename(pv.id, name) }
                        },
                        onDelete = { deleteTarget = it },
                    )
                    tab == 1 -> {
                        val found = shownAlbums.orEmpty()
                        if (found.isEmpty()) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("No albums match your search")
                            }
                        } else {
                            AlbumGrid(found) { openAlbumKey = it.key }
                        }
                    }
                    else -> {
                        val found = shown.orEmpty()
                        if (found.isEmpty()) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("No songs match your search")
                            }
                        } else {
                            SongList(found, player.currentMediaId, showFolder, songActions) { index ->
                                focus.clearFocus()
                                // The queue stays the whole library, starting at the tapped song.
                                player.playQueue(list, list.indexOf(found[index]))
                            }
                        }
                    }
                }
            }
            AnimatedVisibility(
                visible = player.currentMediaId != null,
                enter = slideInVertically(tween(280)) { it } + fadeIn(tween(280)),
                exit = slideOutVertically(tween(220)) { it } + fadeOut(tween(220)),
            ) {
                MiniPlayer(player, onOpenPlayer)
            }
            if (!list.isNullOrEmpty()) {
                // The three parts of the library, as tabs along the bottom.
                NavigationBar(windowInsets = WindowInsets(0, 0, 0, 0)) {
                    NavigationBarItem(
                        selected = tab == 0,
                        onClick = { tab = 0; openAlbumKey = null; openPlaylistId = null },
                        icon = { Icon(Icons.Rounded.MusicNote, contentDescription = null) },
                        label = { Text("Songs") },
                    )
                    NavigationBarItem(
                        selected = tab == 1,
                        onClick = { tab = 1; openAlbumKey = null; openPlaylistId = null },
                        icon = { Icon(Icons.Rounded.Album, contentDescription = null) },
                        label = { Text("Albums") },
                    )
                    NavigationBarItem(
                        selected = tab == 2,
                        onClick = { tab = 2; openAlbumKey = null; openPlaylistId = null },
                        icon = { Icon(Icons.Rounded.QueueMusic, contentDescription = null) },
                        label = { Text("Playlists") },
                    )
                }
            }
        }
    }

    nameRequest?.let { r ->
        NameDialog(r.title, r.initial, onDone = { r.onDone(it); nameRequest = null }, onDismiss = { nameRequest = null })
    }
    deleteTarget?.let { d ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete \"${d.name}\"?") },
            text = { Text("The songs stay in your library.") },
            confirmButton = {
                TextButton(onClick = {
                    PlaylistStore.delete(d.id)
                    if (openPlaylistId == d.id) openPlaylistId = null
                    deleteTarget = null
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } },
        )
    }
    addTarget?.let { song ->
        AddToPlaylistDialog(
            lists = listViews,
            onPick = { pv ->
                PlaylistStore.addSong(pv.id, song.id)
                Toast.makeText(context, "Added to ${pv.name}", Toast.LENGTH_SHORT).show()
                addTarget = null
            },
            onNew = {
                addTarget = null
                nameRequest = NameRequest("New playlist", "") { name ->
                    val id = PlaylistStore.create(name)
                    PlaylistStore.addSong(id, song.id)
                }
            },
            onDismiss = { addTarget = null },
        )
    }
}

@Composable
private fun Header(count: Int?, onSettings: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Lyrvo", style = MaterialTheme.typography.headlineMedium)
            if (count != null) {
                Text(
                    "$count songs",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        IconButton(onClick = onSettings) {
            Icon(Icons.Rounded.Settings, contentDescription = "Settings")
        }
    }
}

@Composable
private fun SearchBar(value: String, onChange: (String) -> Unit) {
    val focus = LocalFocusManager.current
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        placeholder = { Text("Search songs, artists, albums") },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        trailingIcon = {
            if (value.isNotEmpty()) {
                IconButton(onClick = { onChange("") }) {
                    Icon(Icons.Rounded.Clear, contentDescription = "Clear search")
                }
            }
        },
        singleLine = true,
        shape = RoundedCornerShape(28.dp),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp),
    )
}

/** Every typed word must appear somewhere in the title, artist or album. */
private fun filterSongs(songs: List<Song>, search: String): List<Song> {
    val words = search.trim().split(' ').filter { it.isNotEmpty() }
    if (words.isEmpty()) return songs
    return songs.filter { song ->
        val text = "${song.title} ${song.artist} ${song.album}"
        words.all { text.contains(it, ignoreCase = true) }
    }
}

@Composable
private fun PermissionPrompt(onRequest: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "Lyrvo needs access to your music to show your library.",
            style = MaterialTheme.typography.bodyLarge,
        )
        Button(onClick = onRequest, modifier = Modifier.padding(top = 16.dp)) {
            Text("Grant access")
        }
    }
}

@Composable
private fun SongList(
    songs: List<Song>,
    playingId: String?,
    showFolder: Boolean,
    actions: SongActions,
    onClick: (Int) -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize()) {
        itemsIndexed(songs, key = { _, s -> s.id }) { index, song ->
            SongRow(song, isCurrent = song.id.toString() == playingId, showFolder = showFolder, actions = actions) { onClick(index) }
        }
    }
}

@Composable
internal fun SongRow(
    song: Song,
    isCurrent: Boolean,
    showFolder: Boolean,
    actions: SongActions? = null,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ArtImage(song.id.toString(), Modifier.size(54.dp), px = 128, corner = 12.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                song.title,
                style = MaterialTheme.typography.titleMedium,
                color = if (isCurrent) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${song.artist} · ${formatDuration(song.durationMs)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (showFolder && song.folderName.isNotEmpty()) {
                Text(
                    song.folderName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (isCurrent) {
            EqualizerBars(NowPlaying.playing, MaterialTheme.colorScheme.primary, Modifier.padding(horizontal = 8.dp))
        }
        if (actions != null) SongMenu(song, actions)
    }
}

/** Songs grouped by album name and folder. */
private class Album(val key: String, val name: String, val artist: String, val songs: List<Song>)

private fun buildAlbums(songs: List<Song>): List<Album> =
    songs.groupBy { it.album.ifBlank { "Unknown album" } + "|" + it.folder }
        .map { (key, list) ->
            val artists = list.map { it.artist }.distinct()
            Album(
                key = key,
                name = list.first().album.ifBlank { "Unknown album" },
                artist = if (artists.size == 1) artists[0] else "Various artists",
                songs = list,
            )
        }
        .sortedBy { it.name.lowercase() }

private fun filterAlbums(albums: List<Album>, search: String): List<Album> {
    val words = search.trim().split(' ').filter { it.isNotEmpty() }
    if (words.isEmpty()) return albums
    return albums.filter { album ->
        val text = "${album.name} ${album.artist}"
        words.all { text.contains(it, ignoreCase = true) }
    }
}

@Composable
private fun AlbumGrid(albums: List<Album>, onClick: (Album) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(albums, key = { it.key }) { album ->
            Column(Modifier.clip(RoundedCornerShape(16.dp)).clickable { onClick(album) }) {
                ArtImage(
                    album.songs.first().id.toString(),
                    Modifier.fillMaxWidth().aspectRatio(1f),
                    px = 320,
                    corner = 16.dp,
                )
                Text(
                    album.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 8.dp),
                )
                Text(
                    "${album.artist} · ${album.songs.size} songs",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun AlbumDetail(
    album: Album,
    playingId: String?,
    showFolder: Boolean,
    actions: SongActions,
    onBack: () -> Unit,
    onPlay: (Int) -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(Modifier.fillMaxWidth()) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to albums")
                    }
                }
                ArtImage(
                    album.songs.first().id.toString(),
                    Modifier.fillMaxWidth(0.6f).aspectRatio(1f),
                    px = 480,
                    corner = 20.dp,
                )
                Text(
                    album.name,
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 12.dp),
                )
                Text(
                    "${album.artist} · ${album.songs.size} songs",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(onClick = { onPlay(0) }, modifier = Modifier.padding(vertical = 12.dp)) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Play album")
                }
            }
        }
        itemsIndexed(album.songs, key = { _, s -> s.id }) { index, song ->
            SongRow(song, isCurrent = song.id.toString() == playingId, showFolder = showFolder, actions = actions) { onPlay(index) }
        }
    }
}

@Composable
private fun MiniPlayer(player: PlayerConnection, onOpen: () -> Unit) {
    var position by remember { mutableLongStateOf(0L) }
    LaunchedEffect(player.isPlaying, player.currentMediaId) {
        while (true) {
            position = player.positionMs()
            if (!player.isPlaying) break
            delay(250)
        }
    }
    val fraction =
        if (player.durationMs > 0) (position.toFloat() / player.durationMs).coerceIn(0f, 1f) else 0f

    Surface(
        tonalElevation = 6.dp,
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onOpen),
    ) {
        Column {
            Row(
                Modifier.padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ArtImage(player.currentMediaId, Modifier.size(46.dp), px = 128, corner = 12.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        player.title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        player.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = { player.previous() }) {
                    Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous")
                }
                IconButton(onClick = { player.toggle() }) {
                    Icon(
                        if (player.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (player.isPlaying) "Pause" else "Play",
                    )
                }
                IconButton(onClick = { player.next() }) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = "Next")
                }
            }
            SeekStrip(
                fraction = fraction,
                onSeek = { f ->
                    if (player.durationMs > 0) {
                        val ms = (f * player.durationMs).toLong()
                        player.seekTo(ms)
                        position = ms
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp).padding(bottom = 4.dp),
            )
        }
    }
}

/** A thin progress bar you can tap or drag to seek. */
@Composable
private fun SeekStrip(fraction: Float, onSeek: (Float) -> Unit, modifier: Modifier = Modifier) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    val seek by rememberUpdatedState(onSeek)
    val shown = (dragging ?: fraction).coerceIn(0f, 1f)
    Box(
        modifier
            .height(22.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset -> seek((offset.x / size.width).coerceIn(0f, 1f)) }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset -> dragging = (offset.x / size.width).coerceIn(0f, 1f) },
                    onDragEnd = {
                        dragging?.let { seek(it) }
                        dragging = null
                    },
                    onDragCancel = { dragging = null },
                    onHorizontalDrag = { change, _ -> dragging = (change.position.x / size.width).coerceIn(0f, 1f) },
                )
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        )
        Box(
            Modifier
                .fillMaxWidth(shown)
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(MaterialTheme.colorScheme.primary),
        )
    }
}

private fun formatDuration(ms: Long): String {
    val total = ms / 1000
    return "%d:%02d".format(total / 60, total % 60)
}
