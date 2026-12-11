package com.lyrvo.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lyrvo.app.PlayerConnection
import com.lyrvo.app.lyrics.LyricLine
import com.lyrvo.app.lyrics.Word
import kotlin.math.abs

/**
 * One lyric row. The active line with word timing is drawn word by word;
 * every other line is plain text.
 */
@Composable
fun LyricItem(
    line: LyricLine,
    active: Boolean,
    player: PlayerConnection,
    showRoman: Boolean,
    showTranslation: Boolean,
    onClick: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
    ) {
        // One frame clock per active line, shared by the lyrics and their romanization.
        val position = if (active && (line.words.isNotEmpty() || line.romanWords.isNotEmpty())) {
            rememberFramePosition(player)
        } else null
        val big = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold)
        if (position != null && line.words.isNotEmpty()) {
            WordLine(line.words, big, position)
        } else {
            LineText(line, active)
        }
        if (showRoman) {
            if (position != null && line.romanWords.isNotEmpty()) {
                WordLine(line.romanWords, MaterialTheme.typography.bodyLarge, position)
            } else {
                line.romanization?.let { SubLine(it, active) }
            }
        }
        if (showTranslation) line.translation?.let { SubLine(it, active) }
    }
}

@Composable
private fun SubLine(text: String, active: Boolean) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (active) 0.85f else 0.4f),
        modifier = Modifier.padding(top = 2.dp),
    )
}

@Composable
private fun LineText(line: LyricLine, active: Boolean) {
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
        modifier = Modifier.fillMaxWidth(),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WordLine(words: List<Word>, style: TextStyle, position: State<Long>) {
    FlowRow(Modifier.fillMaxWidth()) {
        words.forEachIndexed { i, word ->
            val end = when {
                word.endMs > word.startMs -> word.endMs
                else -> words.getOrNull(i + 1)?.startMs ?: (word.startMs + 400)
            }
            TimedWord(word, end, style, position)
        }
    }
}

/** Dim text with a bright copy on top, clipped to the part of the word already sung. */
@Composable
private fun TimedWord(word: Word, endMs: Long, style: TextStyle, position: State<Long>) {
    val text = word.text.replace(' ', '\u00A0') // keep trailing spaces from collapsing
    val lit = MaterialTheme.colorScheme.primary
    val dim = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
    val length = (endMs - word.startMs).coerceAtLeast(1L)

    Box {
        Text(text, style = style, color = dim)
        Text(
            text,
            style = style,
            color = lit,
            modifier = Modifier.drawWithContent {
                // Read in the draw phase: only this word redraws as the position moves.
                val progress = ((position.value - word.startMs).toFloat() / length).coerceIn(0f, 1f)
                clipRect(left = 0f, top = 0f, right = size.width * progress, bottom = size.height) {
                    this@drawWithContent.drawContent()
                }
            },
        )
    }
}

/**
 * Playback position updated every frame. The player's reported position is only used to
 * correct drift, so the sweep stays smooth between reports.
 */
@Composable
private fun rememberFramePosition(player: PlayerConnection): State<Long> {
    val state = remember { mutableStateOf(player.positionMs()) }
    LaunchedEffect(player.isPlaying, player.currentMediaId, player.seekTick) {
        var anchorPos = player.positionMs()
        var anchorTime = System.nanoTime()
        state.value = anchorPos
        while (player.isPlaying) {
            withFrameNanos { }
            val now = System.nanoTime()
            val reported = player.positionMs()
            val estimate = anchorPos + (now - anchorTime) / 1_000_000L
            if (abs(reported - estimate) > 80L) {
                anchorPos = reported
                anchorTime = now
                state.value = reported
            } else {
                state.value = estimate
            }
        }
    }
    return state
}
