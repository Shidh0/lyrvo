package com.lyrvo.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lyrvo.app.PlayerConnection
import com.lyrvo.app.lyrics.Lyrics
import com.lyrvo.app.lyrics.LyricsResult
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Switch

/** Player top bar: close button, song title and artist, and an info button. */
@Composable
fun PlayerTopBar(
    player: PlayerConnection,
    onClose: () -> Unit,
    onInfo: () -> Unit,
    onSleep: () -> Unit,
    sleepOn: Boolean = false,
    favorite: Boolean = false,
    onFavorite: (() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onClose) {
            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Close player")
        }
        ArtImage(player.currentMediaId, Modifier.size(46.dp), px = 128, corner = 10.dp)
        Spacer(Modifier.width(12.dp))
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
        if (onFavorite != null) {
            IconButton(onClick = onFavorite) {
                Icon(
                    if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = if (favorite) "Remove from favourites" else "Add to favourites",
                )
            }
        }
        IconButton(onClick = onSleep) {
            Icon(
                Icons.Rounded.Bedtime,
                contentDescription = "Sleep timer",
                tint = if (sleepOn) MaterialTheme.colorScheme.primary else LocalContentColor.current,
            )
        }
        IconButton(onClick = onInfo) {
            Icon(Icons.Rounded.Info, contentDescription = "Lyrics info and options")
        }
    }
}

/** Bottom sheet with where the lyrics came from, what each source answered, and actions. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LyricsInfoSheet(
    result: LyricsResult?,
    onRefresh: () -> Unit,
    onSearch: () -> Unit,
    onExport: (wordLevel: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp),
        ) {
            Text("Lyrics", style = MaterialTheme.typography.titleLarge)

            when (result) {
                is LyricsResult.Found -> {
                    val l = result.lyrics
                    InfoLine("Source") { Text(creditText(l)) }
                    InfoLine("Sync") { Text(syncLabel(l)) }
                    InfoLine("Lines") { Text("${l.lines.size}") }
                    InfoLine("Loaded") {
                        Text(
                            if (result.fromCache) "From the saved copy on this phone. Refresh to ask the sources again."
                            else "Just fetched from the sources below.",
                        )
                    }
                    InfoLine("Translation") {
                        if (l.lines.any { it.translation != null }) {
                            Text("Comes with the lyrics from the source.")
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("Machine translation (Google Translate)")
                                    Text(
                                        "Sends the lyric text to Google Translate and saves the result on this phone.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(checked = MachineTranslation.allowed, onCheckedChange = { MachineTranslation.allow(it) })
                            }
                            Text(
                                MachineTranslation.status
                                    ?: if (MachineTranslation.allowed) "On. Turn the Translation icon on to translate this song."
                                    else "Off. Nothing is sent to Google.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                    if (result.reports.isNotEmpty()) {
                        Text(
                            "Sources tried",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(top = 16.dp),
                        )
                        result.reports.forEach { ReportRow(it) }
                    }
                }
                is LyricsResult.NotFound -> {
                    Text(
                        "No lyrics loaded. Refresh asks every source again.",
                        modifier = Modifier.padding(top = 12.dp),
                    )
                    result.reports.forEach { ReportRow(it) }
                }
                is LyricsResult.Error -> {
                    Text(
                        "Some sources failed. Refresh tries again.",
                        modifier = Modifier.padding(top = 12.dp),
                    )
                    result.reports.forEach { ReportRow(it) }
                }
                null -> Text("Still loading...", modifier = Modifier.padding(top = 12.dp))
            }

            Row(
                Modifier.fillMaxWidth().padding(top = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Button(onClick = {
                    onRefresh()
                    onDismiss()
                }) { Text("Refresh lyrics") }

                if (result is LyricsResult.Found) {
                    OutlinedButton(onClick = {
                        clipboard.setText(
                            AnnotatedString(result.lyrics.lines.joinToString("\n") { it.text }),
                        )
                        copied = true
                    }) { Text(if (copied) "Copied" else "Copy lyrics") }
                }
            }
            OutlinedButton(
                onClick = {
                    onSearch()
                    onDismiss()
                },
                modifier = Modifier.padding(top = 8.dp),
            ) { Text("Search manually") }
            if (result is LyricsResult.Found && result.lyrics.synced) {
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = { onExport(false); onDismiss() }) { Text("Export .lrc") }
                    if (result.lyrics.hasWordTiming) {
                        OutlinedButton(onClick = { onExport(true); onDismiss() }) { Text("Export word-by-word") }
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoLine(label: String, content: @Composable () -> Unit) {
    Column(Modifier.padding(top = 12.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        content()
    }
}

private fun syncLabel(l: Lyrics): String = when {
    l.hasWordTiming -> "Word by word"
    l.synced -> "Line by line"
    else -> "Not synced (plain text)"
}
