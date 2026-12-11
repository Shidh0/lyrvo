package com.lyrvo.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.lyrvo.app.lyrics.Lyrics
import com.lyrvo.app.lyrics.ManualResult
import kotlinx.coroutines.launch

/**
 * Full-screen manual search: type a title and an artist, every turned-on source is asked with
 * exactly that text, and each source that has lyrics shows a preview card. Choosing one asks
 * whether to save it for this song.
 */
@Composable
fun ManualSearchScreen(
    initialTitle: String,
    initialArtist: String,
    onSearch: suspend (String, String) -> ManualResult,
    onUse: (lyrics: Lyrics, save: Boolean) -> Unit,
    onClose: () -> Unit,
) {
    BackHandler { onClose() }
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf(initialTitle) }
    var artist by remember { mutableStateOf(initialArtist) }
    var loading by remember { mutableStateOf(false) }
    var found by remember { mutableStateOf<ManualResult?>(null) }
    var pending by remember { mutableStateOf<Lyrics?>(null) }
    val canSearch = title.isNotBlank() && !loading

    fun go() {
        if (!canSearch) return
        focus.clearFocus()
        loading = true
        scope.launch {
            found = onSearch(title.trim(), artist.trim())
            loading = false
        }
    }

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.systemBarsPadding().imePadding()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Text("Search lyrics", style = MaterialTheme.typography.titleLarge)
            }

            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Song title") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (title.isNotEmpty()) {
                            IconButton(onClick = { title = "" }) {
                                Icon(Icons.Rounded.Clear, contentDescription = "Clear title")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(28.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) }),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = artist,
                    onValueChange = { artist = it },
                    label = { Text("Artist (optional)") },
                    leadingIcon = { Icon(Icons.Rounded.Person, contentDescription = null) },
                    trailingIcon = {
                        if (artist.isNotEmpty()) {
                            IconButton(onClick = { artist = "" }) {
                                Icon(Icons.Rounded.Clear, contentDescription = "Clear artist")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(28.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { go() }),
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = { go() },
                    enabled = canSearch,
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                ) {
                    if (loading) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Text("Search")
                    }
                }
            }

            val result = found
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            ) {
                if (result == null) {
                    item {
                        Text(
                            "Type the song the way it is usually written, for example just " +
                                "\"I'm Shooting Star\". With an artist, every turned-on source is " +
                                "asked with exactly this text. With the title alone, only sources " +
                                "that can search by title are asked (LRCLIB) and you pick from " +
                                "the tracks it finds. The song length is not checked, so the " +
                                "timing can be off if the lyrics are for a different version.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else if (result.candidates.isEmpty()) {
                    item {
                        Text("Nothing found", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Try the title without extra words, or add the artist's name.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                } else {
                    items(result.candidates) { lyrics ->
                        CandidateCard(lyrics) { pending = lyrics }
                    }
                }
                if (result != null) {
                    item {
                        Text(
                            "Sources",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
                        )
                    }
                    items(result.reports) { ReportRow(it) }
                }
            }
        }
    }

    pending?.let { lyrics ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text("Save for next time?") },
            text = {
                Text(
                    "Lyrvo can keep these lyrics on this phone and load them straight away " +
                        "the next time you play this song. Refresh lyrics in the info sheet " +
                        "replaces them.",
                )
            },
            confirmButton = {
                TextButton(onClick = { pending = null; onUse(lyrics, true) }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { pending = null; onUse(lyrics, false) }) { Text("Just this time") }
            },
        )
    }
}

@Composable
private fun CandidateCard(lyrics: Lyrics, onUse: () -> Unit) {
    val preview = lyrics.lines.map { it.text }.filter { it.isNotBlank() }.take(4).joinToString("\n")
    OutlinedCard(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Column(Modifier.padding(16.dp)) {
            if (lyrics.match != null) {
                Text(lyrics.match, style = MaterialTheme.typography.titleSmall)
                Text(
                    "${lyrics.source} · ${manualSyncText(lyrics)}",
                    style = MaterialTheme.typography.bodyMedium,
                )
            } else {
                Text(
                    "${lyrics.source} · ${manualSyncText(lyrics)}",
                    style = MaterialTheme.typography.titleSmall,
                )
            }
            Text(
                "${lyrics.lines.size} lines" +
                    (if (lyrics.lines.any { it.romanization != null }) " · romanization" else "") +
                    (if (lyrics.lines.any { it.translation != null }) " · translation" else ""),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                preview,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 8.dp),
            )
            Button(onClick = onUse, modifier = Modifier.padding(top = 12.dp)) {
                Text("Use these lyrics")
            }
        }
    }
}

private fun manualSyncText(l: Lyrics): String = when {
    l.hasWordTiming -> "word by word"
    l.synced -> "line by line"
    else -> "plain text (not synced)"
}
