package com.lyrvo.app.ui

import android.app.Activity
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.runtime.withFrameNanos
import kotlin.math.exp
import kotlin.math.sign
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.core.view.WindowCompat
import kotlin.math.abs
import com.lyrvo.app.lyrics.BulkFetch
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.media3.common.Player
import com.lyrvo.app.AppPrefs
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.withStarted
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.lyrvo.app.lyrics.LrcExport
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lyrvo.app.PlayerConnection
import com.lyrvo.app.PlaylistStore
import com.lyrvo.app.lyrics.ProviderRegistry
import com.lyrvo.app.lyrics.LyricLine
import com.lyrvo.app.lyrics.Lyrics
import com.lyrvo.app.lyrics.LyricsRepository
import com.lyrvo.app.lyrics.LyricsResult
import com.lyrvo.app.lyrics.MetadataCleaner
import com.lyrvo.app.lyrics.OffsetStore
import com.lyrvo.app.lyrics.shifted
import com.lyrvo.app.lyrics.TrackQuery
import kotlinx.coroutines.delay
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import com.lyrvo.app.SleepTimer
import androidx.compose.ui.zIndex
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove

@Composable
fun PlayerScreen(
    player: PlayerConnection,
    onClose: () -> Unit,
    preview: Pair<String, Lyrics>? = null,
    onPreviewUsed: () -> Unit = {},
) {
    val context = LocalContext.current
    val repo = remember {
        LyricsRepository(context.applicationContext, ProviderRegistry.get(context))
    }
    val mediaId = player.currentMediaId
    var retry by remember { mutableIntStateOf(0) }
    var showInfo by remember { mutableStateOf(false) }
    // The song manual search was opened for. Kept so a track change can't redirect the save.
    // Hand-picked lyrics waiting for the user to check the timing and choose to keep them.
    var pendingSave by remember { mutableStateOf<Pair<String, Lyrics>?>(null) }
    var manual by remember { mutableStateOf<ManualTarget?>(null) }
    // Lyrics the user picked by hand, with the id of the song they belong to.
    var picked by remember { mutableStateOf<Pair<String, Lyrics>?>(null) }
    val openManual: () -> Unit = {
        val id = player.currentMediaId
        if (id != null) {
            val artist = MetadataCleaner.cleanArtist(
                player.artist.takeIf { it != "Unknown artist" }.orEmpty(),
            )
            manual = ManualTarget(id, MetadataCleaner.cleanTitle(player.title, artist), artist)
        }
    }
    var result by remember { mutableStateOf<LyricsResult?>(null) }
    var showTiming by remember(mediaId) { mutableStateOf(false) }
    var sleepOpen by remember { mutableStateOf(false) }
    // Per-song lyrics timing; positive shows the lyrics earlier.
    val globalOffset = remember { AppPrefs.globalOffset(context) }
    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = AppPrefs.keepScreenOn(context)
        onDispose { view.keepScreenOn = false }
    }
    var pendingExport by remember { mutableStateOf<String?>(null) }
    val saver = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        val text = pendingExport
        pendingExport = null
        if (uri != null && text != null) {
            val ok = try {
                context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) } != null
            } catch (e: Exception) {
                false
            }
            Toast.makeText(context, if (ok) "Lyrics exported" else "Export failed", Toast.LENGTH_SHORT).show()
        }
    }
    var offsetMs by remember(mediaId) { mutableIntStateOf(OffsetStore.get(context, mediaId)) }
    val changeOffset: (Int) -> Unit = { wanted ->
        val id = player.currentMediaId
        if (id != null) {
            val value = wanted.coerceIn(-OffsetStore.LIMIT_MS, OffsetStore.LIMIT_MS)
            OffsetStore.set(context, id, value)
            offsetMs = value
        }
    }

    LaunchedEffect(mediaId, player.durationMs, retry) {
        result = null
        val id = mediaId ?: return@LaunchedEffect
        val pv = preview
        if (pv != null && pv.first == id) {
            picked = pv
            pendingSave = pv
            onPreviewUsed()
        } else if (pendingSave?.first != id) {
            pendingSave = null
        }
        picked?.takeIf { it.first == id }?.let {
            result = LyricsResult.Found(it.second)
            return@LaunchedEffect
        }
        picked = null
        if (player.durationMs <= 0) return@LaunchedEffect
        val query = TrackQuery(
            title = player.title,
            artist = player.artist.takeIf { it != "Unknown artist" }.orEmpty(),
            album = player.album,
            durationSec = (player.durationMs / 1000).toInt(),
        )
        // Wait while the app is in the background (for example when the song changes on its own).
        (context as? LifecycleOwner)?.lifecycle?.withStarted { }
        val loaded = repo.load(id, query)
        // A hand pick made while this was loading wins.
        result = picked?.takeIf { it.first == id }?.let { LyricsResult.Found(it.second) } ?: loaded
    }

    LightStatusBarOff()
    val backdropOn = remember { AppPrefs.artBackdrop(context) }
    Surface(Modifier.fillMaxSize(), color = Color.Black, contentColor = Color.White) {
        if (backdropOn) ArtBackground(mediaId, Modifier.fillMaxSize())
        // Everything on the player draws in light colours over the dark art backdrop.
        MaterialTheme(colorScheme = playerColors(MaterialTheme.colorScheme)) {
        Column(Modifier.systemBarsPadding()) {
            val canTime = (result as? LyricsResult.Found)?.lyrics?.synced == true
            val favId = mediaId?.toLongOrNull()
            pendingSave?.takeIf { it.first == mediaId }?.let { p ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Check the timing, then keep these lyrics?", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = { pendingSave = null; picked = null; retry++ }) { Text("Discard") }
                    Button(onClick = {
                        repo.save(p.first, p.second)
                        BulkFetch.markFoundId(context, p.first)
                        pendingSave = null
                    }) { Text("Save") }
                }
            }
            PlayerTopBar(
                player,
                onClose,
                onInfo = { showInfo = true },
                onSleep = { sleepOpen = true },
                sleepOn = SleepTimer.active,
                favorite = favId != null && favId in PlaylistStore.data.favorites,
                onFavorite = if (favId != null) ({ PlaylistStore.toggleFavorite(favId) }) else null,
            )
            if (SleepTimer.active) SleepChip { sleepOpen = true }
            if (canTime && showTiming) TimingBar(offsetMs, changeOffset)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (val r = result) {
                    null -> LoadingArt(mediaId)
                    is LyricsResult.Found -> {
                        val d = LocalDensity.current
                        CompositionLocalProvider(
                            LocalDensity provides Density(d.density, d.fontScale * AppPrefs.textScale(context) * LYRIC_BASE_SCALE),
                        ) {
                            LyricsView(
                                r.lyrics, player, offsetMs + globalOffset,
                                songOffsetMs = offsetMs,
                                onOffsetChange = changeOffset,
                                onTimingToggle = { showTiming = !showTiming },
                            )
                        }
                    }
                    is LyricsResult.NotFound -> NoLyricsView(r.query, r.reports, error = false, onRetry = { picked = null; retry++ }, onSearch = openManual)
                    is LyricsResult.Error -> NoLyricsView(r.query, r.reports, error = true, onRetry = { picked = null; retry++ }, onSearch = openManual)
                }
            }
            Controls(player)
        }
        }
        if (sleepOpen) SleepDialog { sleepOpen = false }
        if (showInfo) LyricsInfoSheet(
            result = result,
            onRefresh = { mediaId?.let { repo.clear(it) }; picked = null; retry++ },
            onSearch = openManual,
            onExport = { word ->
                (result as? LyricsResult.Found)?.let { found ->
                    pendingExport = LrcExport.build(
                        player.title, player.artist.takeIf { it != "Unknown artist" }.orEmpty(),
                        found.lyrics.lines.shifted(-(offsetMs + globalOffset).toLong()), word, found.lyrics.source,
                    )
                    saver.launch("${player.title} - ${player.artist}".replace(Regex("[\\\\/:*?\"<>|]"), "_") + ".lrc")
                }
            },
            onDismiss = { showInfo = false },
        )
        manual?.let { target ->
            ManualSearchScreen(
                initialTitle = target.title,
                initialArtist = target.artist,
                onSearch = { t, a -> repo.searchManual(t, a) },
                onUse = { lyrics ->
                    picked = target.id to lyrics
                    pendingSave = target.id to lyrics
                    if (target.id == player.currentMediaId) result = LyricsResult.Found(lyrics)
                    manual = null
                },
                onClose = { manual = null },
                trackLength = formatLength(player.durationMs),
            )
        }
    }
}

private class ManualTarget(val id: String, val title: String, val artist: String)

@Composable
fun rememberPlaybackPosition(player: PlayerConnection): State<Long> {
    val state = remember { mutableStateOf(player.positionMs()) }
    LaunchedEffect(player.isPlaying, player.currentMediaId, player.seekTick) {
        state.value = player.positionMs()
        while (player.isPlaying) {
            delay(100)
            state.value = player.positionMs()
        }
    }
    return state
}

@Composable
private fun TopBar(player: PlayerConnection, onClose: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onClose) {
            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Close player")
        }
        Column(Modifier.weight(1f)) {
            Text(
                player.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                player.artist,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun Message(text: String, action: String? = null, onAction: () -> Unit = {}) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        if (action != null) {
            Button(onClick = onAction, modifier = Modifier.padding(top = 16.dp)) { Text(action) }
        }
    }
}

@Composable
private fun LyricsView(
    lyrics: Lyrics,
    player: PlayerConnection,
    offsetMs: Int,
    songOffsetMs: Int,
    onOffsetChange: (Int) -> Unit,
    onTimingToggle: () -> Unit,
) {
    if (!lyrics.synced) {
        PlainLyrics(lyrics)
        return
    }
    val position by rememberPlaybackPosition(player)
    val fxContext = LocalContext.current
    val blurOn = remember { AppPrefs.lyricBlur(fxContext) }
    val motionOn = remember { AppPrefs.lyricMotion(fxContext) }
    val extras = rememberLyricExtras(lyrics)
    // The timing offset moves every line (and word) in time; positive = earlier.
    val lines = remember(extras.lines, offsetMs) { extras.lines.shifted(-offsetMs.toLong()) }
    // Position is only read inside derivedStateOf, so the screen recomposes
    // when the current line changes, not on every position tick.
    // Silent parts longer than the chosen number of seconds become a row of three dots.
    val gapSeconds = remember { AppPrefs.gapSeconds(fxContext) }
    val rows = remember(lines, gapSeconds) { buildRows(lines, gapSeconds) }
    val currentIndex by remember(rows) { derivedStateOf { rowIndexFor(rows, position) } }

    val listState = rememberLazyListState()
    val dragged by listState.interactionSource.collectIsDraggedAsState()
    // While the user browses the lyrics by hand the blur is off, so everything can be read; the next
    // line change takes the list back to the current line and the blur returns.
    var browsing by remember(rows) { mutableStateOf(false) }
    var resumeTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(dragged) { if (dragged) browsing = true }
    // After the user lets go, the list stays where they put it for a while; the Resume button (or
    // eight quiet seconds) takes it back to the current line.
    LaunchedEffect(browsing, dragged) {
        if (browsing && !dragged) {
            delay(8000)
            browsing = false
            resumeTick++
        }
    }
    // Keeps the current row at its place by following it every frame. A scroll to a fixed target
    // overshoots, because the lines above it shrink while the list is still moving.
    LaunchedEffect(currentIndex, rows, resumeTick) {
        if (browsing) return@LaunchedEffect // the user is reading somewhere else
        if (currentIndex < 0) return@LaunchedEffect
        if (listState.layoutInfo.visibleItemsInfo.none { it.index == currentIndex }) {
            listState.scrollToItem(currentIndex) // far away (a seek): jump, then settle
        }
        var last = withFrameNanos { it }
        var calm = 0
        var frames = 0
        while (calm < 12 && frames < 150) {
            val now = withFrameNanos { it }
            frames++
            val dtMs = (now - last) / 1_000_000f
            last = now
            if (dragged) return@LaunchedEffect // the user took over
            val item = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == currentIndex }
            if (item == null) {
                listState.scrollToItem(currentIndex)
                continue
            }
            val info = listState.layoutInfo
            val error = (item.offset - (info.viewportStartOffset + info.beforeContentPadding)).toFloat()
            if (abs(error) < 1f) {
                calm++
                continue
            }
            calm = 0
            var step = error * (1f - exp(-dtMs / 140f))
            if (abs(step) < 1f) step = sign(error)
            listState.scrollBy(step)
        }
    }

    Column(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(
                    start = 24.dp,
                    end = 24.dp,
                    top = maxHeight * 0.18f,
                    bottom = maxHeight * 0.6f,
                ),
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(rows) { index, row ->
                    val line = row.line
                    if (line != null) {
                        LyricItem(
                            line,
                            active = index == currentIndex,
                            distance = if (currentIndex < 0) index + 1 else abs(index - currentIndex),
                            blurEnabled = blurOn && !browsing,
                            motionEnabled = motionOn,
                            player = player,
                            showRoman = extras.showRoman,
                            showTranslation = extras.showTranslation,
                        ) { player.seekTo(line.timeMs) }
                    } else {
                        GapItem(
                            startMs = row.startMs,
                            endMs = row.endMs,
                            active = index == currentIndex,
                            motionEnabled = motionOn,
                            player = player,
                        )
                    }
                }
                item {
                    Text(
                        creditText(lyrics),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 24.dp),
                    )
                }
            }
            // Along the bottom right: a small offset control, then romanization and translation as icons.
            Row(
                Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OffsetTools(songOffsetMs, onOffsetChange, onTimingToggle)
                extras.bar()
            }
            if (browsing) {
                ResumeButton(
                    onClick = {
                        browsing = false
                        resumeTick++
                    },
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 64.dp),
                )
            }
        }
    }
}

/** Shown while the user has scrolled the lyrics away: jumps back to the line that is being sung. */
@Composable
private fun ResumeButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.22f))
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.MyLocation, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text("Resume", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun LyricLineRow(line: LyricLine, active: Boolean, onClick: () -> Unit) {
    val color by animateColorAsState(
        if (active) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
        label = "lyricColor",
    )
    Text(
        text = line.text.ifBlank { "♪" },
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
        color = color,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
    )
}

@Composable
private fun PlainLyrics(lyrics: Lyrics) {
    val extras = rememberLyricExtras(lyrics)
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 72.dp),
        ) {
            item {
                Text(
                    "Unsynced lyrics",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 12.dp),
                )
            }
            itemsIndexed(extras.lines) { _, line ->
                Column(Modifier.padding(vertical = 2.dp)) {
                    Text(line.text, style = MaterialTheme.typography.bodyLarge)
                    val muted = MaterialTheme.colorScheme.onSurfaceVariant
                    if (extras.showRoman) line.romanization?.let { Text(it, color = muted) }
                    if (extras.showTranslation) line.translation?.let { Text(it, color = muted) }
                }
            }
            item {
                Text(
                    creditText(lyrics),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 24.dp),
                )
            }
        }
        Box(Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 8.dp)) { extras.bar() }
    }
}

@Composable
private fun Controls(player: PlayerConnection) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        SeekBar(player)
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DotUnder(player.shuffle) {
                IconButton(onClick = { player.toggleShuffle() }) {
                    Icon(
                        Icons.Rounded.Shuffle, contentDescription = "Shuffle",
                        tint = if (player.shuffle) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                    )
                }
            }
            IconButton(onClick = { player.previous() }, modifier = Modifier.size(56.dp)) {
                Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", modifier = Modifier.size(32.dp))
            }
            FilledIconButton(onClick = { player.toggle() }, modifier = Modifier.size(72.dp)) {
                Icon(
                    if (player.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (player.isPlaying) "Pause" else "Play",
                    modifier = Modifier.size(36.dp),
                )
            }
            IconButton(onClick = { player.next() }, modifier = Modifier.size(56.dp)) {
                Icon(Icons.Rounded.SkipNext, contentDescription = "Next", modifier = Modifier.size(32.dp))
            }
            DotUnder(player.repeatMode != Player.REPEAT_MODE_OFF) {
                IconButton(onClick = { player.cycleRepeat() }) {
                    Icon(
                        if (player.repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                        contentDescription = "Repeat",
                        tint = if (player.repeatMode != Player.REPEAT_MODE_OFF) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                    )
                }
            }
        }
    }
}

@Composable
private fun SeekBar(player: PlayerConnection) {
    val position by rememberPlaybackPosition(player)
    var dragging by remember { mutableStateOf<Float?>(null) }
    val duration = player.durationMs.coerceAtLeast(1L)
    val fraction = (dragging ?: (position.toFloat() / duration)).coerceIn(0f, 1f)
    val thumb by animateDpAsState(if (dragging != null) 16.dp else 10.dp, label = "seekThumb")
    val track by animateDpAsState(if (dragging != null) 6.dp else 4.dp, label = "seekTrack")
    val accent = MaterialTheme.colorScheme.primary

    // A thin track with a small round thumb; tap anywhere or drag to seek.
    Box(
        Modifier
            .fillMaxWidth()
            .height(32.dp)
            .padding(horizontal = 8.dp)
            .pointerInput(duration) {
                detectTapGestures { o ->
                    player.seekTo(((o.x / size.width).coerceIn(0f, 1f) * duration).toLong())
                }
            }
            .pointerInput(duration) {
                detectHorizontalDragGestures(
                    onDragStart = { o -> dragging = (o.x / size.width).coerceIn(0f, 1f) },
                    onDragEnd = {
                        dragging?.let { player.seekTo((it * duration).toLong()) }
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
                .height(track)
                .clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.22f)),
        )
        Box(
            Modifier
                .fillMaxWidth(fraction)
                .height(track)
                .clip(RoundedCornerShape(50))
                .background(accent),
        )
        Box(Modifier.fillMaxWidth(fraction), contentAlignment = Alignment.CenterEnd) {
            Box(
                Modifier
                    .offset(x = thumb / 2)
                    .size(thumb)
                    .clip(CircleShape)
                    .background(accent),
            )
        }
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(formatTime((dragging?.times(duration))?.toLong() ?: position), style = MaterialTheme.typography.bodySmall)
        Text(formatTime(player.durationMs), style = MaterialTheme.typography.bodySmall)
    }
}

/** An icon button with a small dot under it while the feature is on (shuffle, repeat). */
@Composable
private fun DotUnder(on: Boolean, content: @Composable () -> Unit) {
    Box(contentAlignment = Alignment.BottomCenter) {
        content()
        if (on) {
            Box(
                Modifier
                    .padding(bottom = 5.dp)
                    .size(4.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
            )
        }
    }
}

private fun formatTime(ms: Long): String {
    val total = ms / 1000
    return "%d:%02d".format(total / 60, total % 60)
}

/** The lyrics are drawn at this fraction of the size the text setting gives (Normal used to be too large). */
private const val LYRIC_BASE_SCALE = 0.85f

/** Light-on-dark colours for the player, so text and buttons read well over any album art. */
private fun playerColors(base: ColorScheme): ColorScheme = base.copy(
    primary = Color.White,
    onPrimary = Color(0xFF111111),
    primaryContainer = Color.White.copy(alpha = 0.2f),
    onPrimaryContainer = Color.White,
    secondaryContainer = Color.White.copy(alpha = 0.22f),
    onSecondaryContainer = Color.White,
    surfaceVariant = Color.White.copy(alpha = 0.16f),
    onSurface = Color.White,
    onSurfaceVariant = Color.White.copy(alpha = 0.72f),
    outline = Color.White.copy(alpha = 0.45f),
    outlineVariant = Color.White.copy(alpha = 0.2f),
)

/** The player is always dark, so the status and navigation bar icons must be light while it is open. */
@Composable
private fun LightStatusBarOff() {
    val view = LocalView.current
    DisposableEffect(view) {
        val window = view.context.findActivity()?.window
        if (window == null) {
            onDispose { }
        } else {
            val controller = WindowCompat.getInsetsController(window, view)
            val oldStatus = controller.isAppearanceLightStatusBars
            val oldNav = controller.isAppearanceLightNavigationBars
            controller.isAppearanceLightStatusBars = false
            controller.isAppearanceLightNavigationBars = false
            onDispose {
                controller.isAppearanceLightStatusBars = oldStatus
                controller.isAppearanceLightNavigationBars = oldNav
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** Shown while the lyrics load: the album art, with a small spinner under it. */
@Composable
private fun LoadingArt(mediaId: String?) {
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ArtImage(mediaId, Modifier.fillMaxWidth(0.62f).aspectRatio(1f), px = 640, corner = 24.dp)
        Spacer(Modifier.size(24.dp))
        CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
    }
}

/** The sleep timer choices. */
@Composable
private fun SleepDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sleep timer") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (SleepTimer.active) {
                    TextButton(onClick = { SleepTimer.cancel(); onDismiss() }) { Text("Turn off") }
                }
                for (minutes in listOf(5, 10, 15, 30, 45, 60)) {
                    TextButton(onClick = { SleepTimer.startMinutes(minutes); onDismiss() }) {
                        Text("$minutes minutes")
                    }
                }
                TextButton(onClick = { SleepTimer.startEndOfSong(); onDismiss() }) {
                    Text("When this song ends")
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

/** A small pill under the top bar while a sleep timer runs; tap it to change or turn it off. */
@Composable
private fun SleepChip(onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), horizontalArrangement = Arrangement.Center) {
        Row(
            Modifier
                .clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.14f))
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Bedtime, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                if (SleepTimer.untilSongEnds) "Stops when the song ends" else "Stops in ${formatTime(SleepTimer.remainingMs)}",
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

/**
 * Small minus and plus buttons that move this song's lyrics 0.1 s later or earlier; the number between them
 * opens the full timing bar (bigger steps and reset).
 */
@Composable
private fun OffsetTools(offsetMs: Int, onChange: (Int) -> Unit, onOpen: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        ToolIcon(Icons.Rounded.Remove, "Show the lyrics later", false, 36.dp) { onChange(offsetMs - 100) }
        Text(
            if (offsetMs == 0) "0.0s" else "%+.1fs".format(offsetMs / 1000f),
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onOpen)
                .padding(horizontal = 6.dp, vertical = 8.dp),
        )
        ToolIcon(Icons.Rounded.Add, "Show the lyrics earlier", false, 36.dp) { onChange(offsetMs + 100) }
    }
}
