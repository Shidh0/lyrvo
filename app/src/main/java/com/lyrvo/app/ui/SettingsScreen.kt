@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.lyrvo.app.ui

import com.lyrvo.app.Song
import com.lyrvo.app.lyrics.Lyrics
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import com.lyrvo.app.AppPrefs
import com.lyrvo.app.lyrics.MetadataCleaner
import com.lyrvo.app.lyrics.BulkFetch
import com.lyrvo.app.lyrics.DictionaryPack
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.rememberCoroutineScope
import com.lyrvo.app.lyrics.LyricsFolder
import kotlinx.coroutines.launch
import android.widget.Toast
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import com.lyrvo.app.lyrics.LyricsRepository
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.dp
import com.lyrvo.app.LibraryPrefs
import com.lyrvo.app.SongRepository
import com.lyrvo.app.lyrics.ProviderRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector

/** Settings: library folders, lyrics sources (on/off and order), and About. */
@Composable
fun SettingsScreen(onClose: () -> Unit, onPreview: (Song, Lyrics, List<Song>) -> Unit = { _, _, _ -> }) {
    val context = LocalContext.current
    val registry = remember { ProviderRegistry.get(context) }
    val names = remember { registry.all.associate { it.id to it.name } }
    val descriptions = remember { registry.all.associate { it.id to it.description } }
    val order = remember { mutableStateListOf<String>().apply { addAll(registry.ordered().map { it.id }) } }
    val enabled = remember {
        mutableStateMapOf<String, Boolean>().apply {
            registry.all.forEach { put(it.id, registry.isEnabled(it.id)) }
        }
    }

    var showFolder by remember { mutableStateOf(LibraryPrefs.showFolder(context)) }
    var hidden by remember { mutableStateOf(LibraryPrefs.hiddenFolders(context)) }
    // Folder path to number of songs, loaded once when Settings opens.
    var folders by remember { mutableStateOf<List<Pair<String, Int>>?>(null) }
    LaunchedEffect(Unit) {
        folders = withContext(Dispatchers.IO) {
            SongRepository.loadSongs(context)
                .groupingBy { it.folder }
                .eachCount()
                .toList()
                .sortedBy { it.first.lowercase() }
        }
    }

    val version = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty()
    }

    val lyricsRepo = remember { LyricsRepository(context.applicationContext, registry) }
    var counts by remember { mutableStateOf(lyricsRepo.counts()) }
    val (auto, manual) = counts
    val scope = rememberCoroutineScope()
    var lrcCopies by remember { mutableStateOf(LyricsFolder.lrcCopies(context)) }
    var importOn by remember { mutableStateOf(LyricsFolder.importOn(context)) }
    var jaInstalled by remember { mutableStateOf(DictionaryPack.installed(context)) }
    var jaBusy by remember { mutableStateOf(false) }
    var jaStatus by remember {
        mutableStateOf(if (jaInstalled) "Installed (${DictionaryPack.sizeMb(context)} MB)" else "Not downloaded")
    }
    var exporting by remember { mutableStateOf(false) }
    var exportProgress by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var folderLabel by remember {
        mutableStateOf(LyricsFolder.label(context))
    }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
            LyricsFolder.setTree(context, uri)
            folderLabel = LyricsFolder.label(context)
        }
    }
    val pickMusic = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
            LyricsFolder.setTree(context, uri)
            val ok = LyricsFolder.useSubfolder(context, "lyrics")
            folderLabel = LyricsFolder.label(context)
            if (!ok) Toast.makeText(context, "Could not create a lyrics folder here", Toast.LENGTH_LONG).show()
        }
    }
    var showMissing by remember { mutableStateOf(false) }
    var minSec by remember { mutableStateOf(LibraryPrefs.minSeconds(context)) }
    var textPct by remember { mutableStateOf((AppPrefs.textScale(context) * 100).toInt()) }
    var keepOn by remember { mutableStateOf(AppPrefs.keepScreenOn(context)) }
    var fxBlur by remember { mutableStateOf(AppPrefs.lyricBlur(context)) }
    var fxMotion by remember { mutableStateOf(AppPrefs.lyricMotion(context)) }
    var fxBackdrop by remember { mutableStateOf(AppPrefs.artBackdrop(context)) }
    var fxGlow by remember { mutableStateOf(AppPrefs.motionFx(context)) }
    var gapSec by remember { mutableStateOf(AppPrefs.gapSeconds(context)) }
    var page by rememberSaveable { mutableStateOf<String?>(null) }
    BackHandler(enabled = page != null) { page = null }
    val pageTitles = mapOf(
        "appearance" to "Appearance", "library" to "Library", "sources" to "Lyrics sources",
        "look" to "Player and lyrics", "saved" to "Saved lyrics and backup",
        "ja" to "Japanese romanization", "about" to "About",
    )
    var globalMs by remember { mutableStateOf(AppPrefs.globalOffset(context)) }
    var rules by remember { mutableStateOf(AppPrefs.rulesText(context)) }
    var manualSong by remember { mutableStateOf<com.lyrvo.app.Song?>(null) }
    manualSong?.let { song ->
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { manualSong = null },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
        ) {
            ManualSearchScreen(
                initialTitle = song.title,
                initialArtist = song.artist.takeIf { it != "Unknown artist" }.orEmpty(),
                onSearch = { t, a -> lyricsRepo.searchManual(t, a) },
                onUse = { lyrics ->
                    manualSong = null
                    scope.launch {
                        val songs = withContext(Dispatchers.IO) {
                            SongRepository.loadSongs(context).filter {
                                it.folder !in LibraryPrefs.hiddenFolders(context) &&
                                    it.durationMs >= LibraryPrefs.minSeconds(context) * 1000L
                            }
                        }
                        onPreview(song, lyrics, songs)
                    }
                },
                onClose = { manualSong = null; showMissing = true },
                trackLength = formatLength(song.durationMs),
            )
        }
    }
    if (showMissing) AlertDialog(
        onDismissRequest = { showMissing = false },
        title = { Text("Not found") },
        text = {
            Column {
                Text("No source had these. Tap a song to search for it by hand. You can check the timing before saving.", style = MaterialTheme.typography.bodySmall)
                androidx.compose.foundation.lazy.LazyColumn(Modifier.padding(top = 8.dp)) {
                    items(BulkFetch.progress?.notFound.orEmpty()) { song ->
                        TextButton(onClick = { showMissing = false; manualSong = song }) {
                            Text("${song.title} - ${song.artist} (${formatLength(song.durationMs)})")
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { showMissing = false }) { Text("Close") }},
    )
    var confirmClear by remember { mutableStateOf(false) }
    var keepManual by remember { mutableStateOf(true) }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Clear saved lyrics?") },
        text = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = keepManual, onCheckedChange = { keepManual = it })
                Text("Keep lyrics I picked with manual search")
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val n = lyricsRepo.clearAll(keepManual)
                counts = lyricsRepo.counts()
                confirmClear = false
                Toast.makeText(context, "Cleared $n saved lyrics", Toast.LENGTH_SHORT).show()
            }) { Text("Clear") }
        },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
    )

    fun move(index: Int, delta: Int) {
        val target = index + delta
        if (target !in order.indices) return
        val item = order[index]
        order[index] = order[target]
        order[target] = item
        registry.setOrder(order.toList())
    }

    Surface(Modifier.fillMaxSize()) {
        // A tinted header with the title, and the settings in a rounded sheet below it.
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.primaryContainer,
                        MaterialTheme.colorScheme.background,
                    ),
                ),
            ),
        ) {
        Column(Modifier.systemBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { if (page != null) page = null else onClose() }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Text(
                    page?.let { pageTitles[it] } ?: "Settings",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
            Surface(
                Modifier.fillMaxSize(),
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                tonalElevation = 3.dp,
            ) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 4.dp, bottom = 32.dp)) {
                if (page == null) {
                    card("cat-appearance") { CategoryRow(Icons.Rounded.Palette, "Appearance", "Background style and accent colour") { page = "appearance" } }
                    card("cat-library") { CategoryRow(Icons.Rounded.LibraryMusic, "Library", "Folders and what the list shows") { page = "library" } }
                    card("cat-sources") { CategoryRow(Icons.Rounded.CloudDownload, "Lyrics sources", "Where lyrics come from, and in what order") { page = "sources" } }
                    card("cat-look") { CategoryRow(Icons.Rounded.Tune, "Player and lyrics", "Text size, effects, timing, cleaning rules") { page = "look" } }
                    card("cat-saved") { CategoryRow(Icons.Rounded.Save, "Saved lyrics and backup", "Download for all songs, export and import") { page = "saved" } }
                    card("cat-ja") { CategoryRow(Icons.Rounded.Translate, "Japanese romanization", "The dictionary used to romanize") { page = "ja" } }
                    card("cat-about") { CategoryRow(Icons.Rounded.Info, "About", "Version, credits and privacy") { page = "about" } }
                }
                if (page == "appearance") {
                    card("theme") {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Background", style = MaterialTheme.typography.titleSmall)
                            Choices(ThemeStore.bases.mapIndexed { i, n -> n to i }, ThemeStore.base) { ThemeStore.chooseBase(it) }
                            Text("Black saves power on AMOLED screens. Dark and Midnight are softer.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("Accent colour", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                            Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                ThemeStore.accents.forEachIndexed { i, a -> AccentSwatch(a, ThemeStore.accent == i) { ThemeStore.chooseAccent(i) } }
                            }
                        }
                    }
                }
                if (page == "library") {
                card("show-folder") {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Show folder name in the song list",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = showFolder,
                            onCheckedChange = {
                                showFolder = it
                                LibraryPrefs.setShowFolder(context, it)
                            },
                        )
                    }
                }
                item(key = "folders-note") {
                    Text(
                        "Music folders. Turn a folder off to hide its songs from the library " +
                            "(for example voice notes or ringtones). The songs stay on your phone.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
                val list = folders
                if (list == null) {
                    item(key = "folders-loading") {
                        Text(
                            "Loading folders...",
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                    }
                } else if (list.isEmpty()) {
                    item(key = "folders-none") {
                        Text(
                            "No music folders found.",
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                    }
                } else {
                    cardsIndexed(list, key = { _, f -> "folder:" + f.first }) { _, entry ->
                        val folder = entry.first
                        val name = folder.substringAfterLast('/').ifEmpty { "Storage root" }
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(name, style = MaterialTheme.typography.titleMedium)
                                val songs = if (entry.second == 1) "1 song" else "${entry.second} songs"
                                val detail = if (folder.contains('/')) "$folder · $songs" else songs
                                Text(
                                    detail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = folder !in hidden,
                                onCheckedChange = { on ->
                                    hidden = if (on) hidden - folder else hidden + folder
                                    LibraryPrefs.setHidden(context, folder, hidden = !on)
                                },
                            )
                        }
                    }
                }

                }

                if (page == "sources") {
                item(key = "sources-note") {
                    Text(
                        "Lyrvo asks every turned-on source at the same time and keeps the best " +
                            "answer: word-by-word first, then line-by-line, then plain text. " +
                            "The order only matters when two sources give the same quality: " +
                            "the one higher in the list wins.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
                cardsIndexed(order, key = { _, id -> "source:$id" }) { index, id ->
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(names[id] ?: id, style = MaterialTheme.typography.titleMedium)
                            descriptions[id]?.takeIf { it.isNotBlank() }?.let {
                                Text(
                                    it,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        IconButton(onClick = { move(index, -1) }, enabled = index > 0) {
                            Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Move up")
                        }
                        IconButton(onClick = { move(index, 1) }, enabled = index < order.lastIndex) {
                            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Move down")
                        }
                        Switch(
                            checked = enabled[id] == true,
                            onCheckedChange = {
                                enabled[id] = it
                                registry.setEnabled(id, it)
                            },
                        )
                    }
                }
                item(key = "sources-footer") {
                    Text(
                        "Changes apply to the next song you open. For a song whose lyrics are " +
                            "already saved, open the info button in the player and tap " +
                            "Refresh lyrics. Every lyric is credited to its source.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
                    )
                }

                }

                if (page == "look") {
                card("more") {
                    Column(Modifier.padding(horizontal = 16.dp)) {
                        Text(
                            if (minSec == 0) "Hide short songs: off" else "Hide songs shorter than $minSec s",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        androidx.compose.material3.Slider(
                            value = minSec.toFloat(),
                            onValueChange = { minSec = it.toInt(); LibraryPrefs.setMinSeconds(context, minSec) },
                            valueRange = 0f..30f,
                            steps = 29,
                        )
                        Text("Lyrics text size", style = MaterialTheme.typography.bodyMedium)
                        Choices(listOf("Small" to 85, "Normal" to 100, "Large" to 120, "Huge" to 140), textPct) {
                            textPct = it; AppPrefs.setTextScale(context, it / 100f)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Keep the screen on while lyrics are open", Modifier.weight(1f))
                            Switch(checked = keepOn, onCheckedChange = { keepOn = it; AppPrefs.setKeepScreenOn(context, it) })
                        }
                        Text("Player look (turn these off if the phone feels slow)", style = MaterialTheme.typography.bodyMedium)
                        Text("Three dots for silent parts longer than", style = MaterialTheme.typography.bodyMedium)
                        Choices(listOf("Off" to 0, "3 s" to 3, "4 s" to 4, "6 s" to 6, "8 s" to 8), gapSec) {
                            gapSec = it; AppPrefs.setGapSeconds(context, it)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Album-art backdrop", Modifier.weight(1f))
                            Switch(checked = fxBackdrop, onCheckedChange = { fxBackdrop = it; AppPrefs.setArtBackdrop(context, it) })
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Moving glow and equalizer bars", Modifier.weight(1f))
                            Switch(checked = fxGlow, onCheckedChange = { fxGlow = it; AppPrefs.setMotionFx(context, it) })
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Shrink and fade nearby lines", Modifier.weight(1f))
                            Switch(checked = fxMotion, onCheckedChange = { fxMotion = it; AppPrefs.setLyricMotion(context, it) })
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Blur distant lines (Android 12 and newer)", Modifier.weight(1f))
                            Switch(checked = fxBlur, onCheckedChange = { fxBlur = it; AppPrefs.setLyricBlur(context, it) })
                        }
                        Text(
                            "Timing for all songs: %+.1f s (add to each song's own offset)".format(globalMs / 1000f),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { globalMs -= 100; AppPrefs.setGlobalOffset(context, globalMs) }) { Text("Later") }
                            OutlinedButton(onClick = { globalMs = 0; AppPrefs.setGlobalOffset(context, 0) }) { Text("Reset") }
                            OutlinedButton(onClick = { globalMs += 100; AppPrefs.setGlobalOffset(context, globalMs) }) { Text("Earlier") }
                        }
                        Text("Title cleaning rules: one regular expression per line, matches are removed from titles before searching. Bad lines are skipped.", style = MaterialTheme.typography.bodyMedium)
                        androidx.compose.material3.OutlinedTextField(
                            value = rules,
                            onValueChange = {
                                rules = it
                                AppPrefs.setRulesText(context, it)
                                MetadataCleaner.noise = AppPrefs.rules(context)
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedButton(onClick = {
                            rules = MetadataCleaner.DEFAULT_RULES.joinToString("\n")
                            AppPrefs.setRulesText(context, rules)
                            MetadataCleaner.noise = AppPrefs.rules(context)
                        }) { Text("Reset rules to defaults") }
                    }
                }
                }
                if (page == "saved") {
                item(key = "h-saved") { SectionTitle("Saved lyrics") }
                card("saved") {
                    Column(Modifier.padding(horizontal = 16.dp)) {
                        Text(
                            "On this phone: $auto found automatically, $manual picked by hand.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            "Lyrics you saved by hand in older versions count as automatic.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedButton(onClick = { confirmClear = true }) { Text("Clear saved lyrics") }
                        OutlinedButton(onClick = {
                            java.io.File(context.filesDir, "translations").deleteRecursively()
                            Toast.makeText(context, "Saved translations cleared", Toast.LENGTH_SHORT).show()
                        }) { Text("Clear saved translations") }
                        val bulk = BulkFetch.progress
                        OutlinedButton(
                            enabled = bulk?.running != true,
                            onClick = {
                                scope.launch {
                                    val songs = withContext(Dispatchers.IO) {
                                        SongRepository.loadSongs(context).filter {
                                            it.folder !in LibraryPrefs.hiddenFolders(context) &&
                                                it.durationMs >= LibraryPrefs.minSeconds(context) * 1000L
                                        }
                                    }
                                    BulkFetch.start(context, lyricsRepo, songs)
                                }
                            },
                        ) { Text("Download lyrics for all songs without any") }
                        if (bulk != null) {
                            if (bulk.running) {
                                LinearProgressIndicator(
                                    progress = { if (bulk.total > 0) bulk.done.toFloat() / bulk.total else 1f },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            Text(
                                (if (bulk.running) "Working… " else "Finished. ") +
                                    "${bulk.done} of ${bulk.total} checked, ${bulk.found} found, " +
                                    "${bulk.notFound.size} not found, ${bulk.failed} could not be checked.",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (bulk.running) OutlinedButton(onClick = { BulkFetch.cancel() }) { Text("Stop") }
                                if (!bulk.running) OutlinedButton(onClick = {
                                    scope.launch {
                                        val songs = withContext(Dispatchers.IO) {
                                            SongRepository.loadSongs(context).filter {
                                                it.folder !in LibraryPrefs.hiddenFolders(context) &&
                                                    it.durationMs >= LibraryPrefs.minSeconds(context) * 1000L
                                            }
                                        }
                                        BulkFetch.start(context, lyricsRepo, songs, retryMissed = true)
                                    }
                                }) { Text("Retry not found") }
                                if (bulk.notFound.isNotEmpty()) {
                                    OutlinedButton(onClick = { showMissing = true }) { Text("Show songs not found") }
                                }
                            }
                        }
                    }
                }
                }
                if (page == "ja") {
                card("ja") {
                    Column(Modifier.padding(horizontal = 16.dp)) {
                        Text(
                            "Needs a one-time dictionary download (about 15 MB, from Maven Central, checked with its SHA-1). " +
                                "Skip it if you don't listen to Japanese songs.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(jaStatus, style = MaterialTheme.typography.bodyMedium)
                        OutlinedButton(enabled = !jaBusy, onClick = {
                            if (jaInstalled) {
                                DictionaryPack.delete(context); jaInstalled = false; jaStatus = "Not downloaded"
                            } else {
                                jaBusy = true; jaStatus = "Downloading…"
                                scope.launch {
                                    try {
                                        withContext(Dispatchers.IO) { DictionaryPack.download(context) }
                                        jaInstalled = true; jaStatus = "Installed (${DictionaryPack.sizeMb(context)} MB)"
                                    } catch (e: Exception) {
                                        jaStatus = "Failed: ${e.message}"
                                    }
                                    jaBusy = false
                                }
                            }
                        }) { Text(if (jaInstalled) "Delete dictionary" else "Download dictionary") }
                    }
                }
                }
                if (page == "saved") {
                item(key = "h-folder") { SectionTitle("Lyrics folder (backup)") }
                card("folder") {
                    Column(Modifier.padding(horizontal = 16.dp)) {
                        Text(
                            "Export saves a lossless backup of every song with saved lyrics (original data, credits and your timing offset). " +
                                "A song without saved lyrics is filled from this folder before going online.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(folderLabel, style = MaterialTheme.typography.bodyMedium)
                        Text("Use Music/lyrics: pick your Music folder once and tap Use this folder. Lyrvo creates the lyrics folder inside it.", style = MaterialTheme.typography.bodySmall)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Check this folder for lyrics before going online", Modifier.weight(1f))
                            Switch(checked = importOn, onCheckedChange = { importOn = it; LyricsFolder.setImportOn(context, it) })
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Also write .lrc copies for other players", Modifier.weight(1f))
                            Switch(checked = lrcCopies, onCheckedChange = { lrcCopies = it; LyricsFolder.setLrcCopies(context, it) })
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { pickMusic.launch(LyricsFolder.DEFAULT_START) }) { Text("Use Music/lyrics") }
                            OutlinedButton(onClick = { pickFolder.launch(null) }) { Text("Other folder") }
                        }
                        // On its own line: three buttons do not fit side by side on a phone.
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(enabled = !exporting && LyricsFolder.tree(context) != null, onClick = {
                                exporting = true
                                exportProgress = 0 to 0
                                scope.launch {
                                    val n = withContext(Dispatchers.IO) {
                                        LyricsFolder.exportAll(context, lyricsRepo, SongRepository.loadSongs(context)) { done, total ->
                                            exportProgress = done to total
                                        }
                                    }
                                    exporting = false
                                    exportProgress = null
                                    Toast.makeText(context, "Exported $n songs", Toast.LENGTH_LONG).show()
                                }
                            }) { Text(if (exporting) "Exporting…" else "Export all") }
                        }
                        exportProgress?.let { (done, total) ->
                            LinearProgressIndicator(
                                progress = { if (total > 0) done.toFloat() / total else 0f },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Text(
                                if (total > 0) "Exporting $done of $total songs" else "Getting ready…",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
                }
                if (page == "about") {
                card("about") { AboutBlock(version) }
                }
            }
            }
        }
        }
    }
}

/** A line on the settings home: an icon, the category and a short hint; opens the category. */
@Composable
private fun CategoryRow(icon: ImageVector, title: String, summary: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A round colour sample for choosing the accent colour; the chosen one has a ring and a tick. */
@Composable
private fun AccentSwatch(accent: Accent, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(accent.preview)
            .then(if (selected) Modifier.border(3.dp, Color.White, CircleShape) else Modifier)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) Icon(Icons.Rounded.Check, contentDescription = accent.name + " (selected)", tint = Color.Black.copy(alpha = 0.7f))
    }
}

/** One settings group or row, drawn as a rounded card on the dark sheet. */
@Composable
private fun Modifier.settingsCard(): Modifier = this
    .fillMaxWidth()
    .padding(horizontal = 12.dp, vertical = 4.dp)
    .clip(RoundedCornerShape(20.dp))
    .background(MaterialTheme.colorScheme.surfaceContainer)
    .padding(vertical = 6.dp)

private fun LazyListScope.card(key: Any, content: @Composable () -> Unit) {
    item(key = key) { Box(Modifier.settingsCard()) { content() } }
}

private fun <T> LazyListScope.cardsIndexed(
    items: List<T>,
    key: (Int, T) -> Any,
    content: @Composable (Int, T) -> Unit,
) {
    itemsIndexed(items, key = key) { index, entry -> Box(Modifier.settingsCard()) { content(index, entry) } }
}

@Composable
private fun SectionTitle(text: String) {
    Row(
        Modifier.padding(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(width = 4.dp, height = 18.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(MaterialTheme.colorScheme.primary),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun AboutBlock(version: String) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(
            if (version.isEmpty()) "Lyrvo" else "Lyrvo $version",
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            "A music player for the songs on your phone, with synced lyrics.",
            style = MaterialTheme.typography.bodyMedium,
            color = muted,
            modifier = Modifier.padding(top = 4.dp),
        )
        Text(
            buildAnnotatedString {
                append("Source code: ")
                appendLink("github.com/Shidh0/lyrvo", "https://github.com/Shidh0/lyrvo")
            },
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 12.dp),
        )
        Text(
            buildAnnotatedString {
                append("Lyrics come from ")
                appendLink("LRCLIB", "https://lrclib.net")
                append(" and ")
                appendLink("Unison", "https://unison.betterlyrics.org")
                append(
                    ". Lyrvo does not include any lyrics: they are downloaded when you play a " +
                        "song and kept on this phone. Each lyric is credited to its source in " +
                        "the player.",
                )
            },
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 12.dp),
        )
        Text(
            "Optional translation sends the lyric text to Google Translate, only if you turn " +
                "it on. Japanese readings are made on the phone with Kuromoji (Apache License 2.0).",
            style = MaterialTheme.typography.bodyMedium,
            color = muted,
            modifier = Modifier.padding(top = 12.dp),
        )
        Text(
            "Built with Jetpack Compose and AndroidX Media3.",
            style = MaterialTheme.typography.bodySmall,
            color = muted,
            modifier = Modifier.padding(top = 12.dp, bottom = 24.dp),
        )
    }
}

/** A row of chips to pick one value; scrolls sideways if it does not fit. */
@Composable
private fun Choices(options: List<Pair<String, Int>>, selected: Int, onPick: (Int) -> Unit) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { (label, value) ->
            FilterChip(selected = selected == value, onClick = { onPick(value) }, label = { Text(label) })
        }
    }
}
