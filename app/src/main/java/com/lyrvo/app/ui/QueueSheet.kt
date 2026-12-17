package com.lyrvo.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lyrvo.app.PlayerConnection

/** The songs queued to play: tap to jump to one, arrows to move it, ✕ to remove it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueSheet(player: PlayerConnection, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // Reading queueTick makes this list redraw whenever the queue changes.
    val tick = player.queueTick
    val items = remember(tick) { player.queue() }
    val current = remember(tick, player.currentMediaId) { player.queueIndex() }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = current.coerceAtLeast(0))

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.padding(bottom = 16.dp)) {
            Text(
                "Queue (${items.size})",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            if (items.isEmpty()) {
                Text(
                    "Nothing is queued. Use \"Play next\" or \"Add to queue\" in the ⋮ menu of a song.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
                )
            }
            LazyColumn(state = listState, modifier = Modifier.heightIn(max = 520.dp)) {
                itemsIndexed(items) { index, entry ->
                    val isCurrent = index == current
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { player.playQueueIndex(index) }
                            .padding(start = 24.dp, end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(0.dp),
                    ) {
                        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                            Text(
                                entry.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = if (isCurrent) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                entry.artist,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(
                            onClick = { player.moveInQueue(index, index - 1) },
                            enabled = index > 0,
                            modifier = Modifier.size(40.dp),
                        ) { Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Move up") }
                        IconButton(
                            onClick = { player.moveInQueue(index, index + 1) },
                            enabled = index < items.lastIndex,
                            modifier = Modifier.size(40.dp),
                        ) { Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Move down") }
                        IconButton(
                            onClick = { player.removeFromQueue(index) },
                            enabled = !isCurrent,
                            modifier = Modifier.size(40.dp),
                        ) { Icon(Icons.Rounded.Close, contentDescription = "Remove from queue") }
                    }
                }
            }
        }
    }
}
