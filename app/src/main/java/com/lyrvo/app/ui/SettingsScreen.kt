package com.lyrvo.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.lyrvo.app.lyrics.ProviderRegistry

/** Lyrics sources: turn each on or off and set their order. Saved in ProviderRegistry. */
@Composable
fun SettingsScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    val registry = remember { ProviderRegistry.get(context) }
    val names = remember { registry.all.associate { it.id to it.name } }
    val order = remember { mutableStateListOf<String>().apply { addAll(registry.ordered().map { it.id }) } }
    val enabled = remember {
        mutableStateMapOf<String, Boolean>().apply {
            registry.all.forEach { put(it.id, registry.isEnabled(it.id)) }
        }
    }

    fun move(index: Int, delta: Int) {
        val target = index + delta
        if (target !in order.indices) return
        val item = order[index]
        order[index] = order[target]
        order[target] = item
        registry.setOrder(order.toList())
    }

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.systemBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Text("Lyrics sources", style = MaterialTheme.typography.titleLarge)
            }
            LazyColumn(Modifier.fillMaxSize()) {
                item {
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
                itemsIndexed(order, key = { _, id -> id }) { index, id ->
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            names[id] ?: id,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                        )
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
                item {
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
        }
    }
}
