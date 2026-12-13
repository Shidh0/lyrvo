package com.lyrvo.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lyrvo.app.PlayerConnection
import com.lyrvo.app.lyrics.LyricLine
import com.lyrvo.app.lyrics.Word
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.animation.core.animateFloat

/** How small lines that are not being sung are drawn (the Better Lyrics theme uses 0.58). */
private const val INACTIVE_SCALE = 0.62f

/** A row of the lyric list: a line, or (when [line] is null) a silent part shown as three dots. */
class LyricRow(val startMs: Long, val endMs: Long, val line: LyricLine?)

/**
 * Turns lyric lines into list rows. With [gapSeconds] > 0, a silent part at least that long (before the
 * first line, after a line ends, or marked by an empty line) becomes a dots row.
 */
fun buildRows(lines: List<LyricLine>, gapSeconds: Int): List<LyricRow> {
    if (gapSeconds <= 0) {
        return lines.mapIndexed { i, l -> LyricRow(l.timeMs, lines.getOrNull(i + 1)?.timeMs ?: Long.MAX_VALUE, l) }
    }
    val gapMs = gapSeconds * 1000L
    val rows = ArrayList<LyricRow>()
    if (lines.isNotEmpty() && lines[0].timeMs >= gapMs) rows += LyricRow(0L, lines[0].timeMs, null)
    for (i in lines.indices) {
        val line = lines[i]
        val next = lines.getOrNull(i + 1)?.timeMs
        if (line.text.isBlank() && line.words.isEmpty()) {
            // An empty line marks a silent part that lasts until the next line.
            if (next != null && next - line.timeMs >= gapMs) rows += LyricRow(line.timeMs, next, null)
            continue
        }
        rows += LyricRow(line.timeMs, next ?: Long.MAX_VALUE, line)
        if (next != null) {
            val end = lineEnd(line, next)
            if (next - end >= gapMs) rows += LyricRow(end, next, null)
        }
    }
    return rows
}

/** When a line stops being sung: the last word's end, the line's own end, or a guess from its length. */
private fun lineEnd(line: LyricLine, next: Long): Long {
    val lastWord = line.words.lastOrNull()
    val end = when {
        lastWord != null -> if (lastWord.endMs > lastWord.startMs) lastWord.endMs else lastWord.startMs + 400L
        line.endMs > line.timeMs -> line.endMs
        else -> line.timeMs + 800L + line.text.length * 90L
    }
    return end.coerceIn(line.timeMs, next)
}

/** Index of the last row that has started at [pos], or -1 before the first row. */
fun rowIndexFor(rows: List<LyricRow>, pos: Long): Int {
    var lo = 0
    var hi = rows.lastIndex
    var ans = -1
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (rows[mid].startMs <= pos) {
            ans = mid
            lo = mid + 1
        } else {
            hi = mid - 1
        }
    }
    return ans
}

/**
 * Measures the content as if the row were [scale] times wider, then reports the scaled-down size, so a
 * small line takes only the room it needs (and wraps exactly as it does when it is big).
 */
private fun Modifier.scaledLayout(
    scaleOf: () -> Float,
    alphaOf: () -> Float,
    heightOf: () -> Float = { 1f },
): Modifier =
    layout { measurable, constraints ->
        val s = scaleOf().coerceIn(0.3f, 1f)
        val innerWidth = if (constraints.hasBoundedWidth) (constraints.maxWidth / s).roundToInt() else constraints.maxWidth
        val placeable = measurable.measure(
            constraints.copy(minWidth = innerWidth, maxWidth = innerWidth, minHeight = 0),
        )
        layout(constraints.maxWidth, (placeable.height * s * heightOf().coerceIn(0f, 1f)).roundToInt()) {
            placeable.placeWithLayer(0, 0) {
                scaleX = s
                scaleY = s
                transformOrigin = TransformOrigin(0f, 0f)
                this.alpha = alphaOf()
            }
        }
    }

/**
 * One lyric row. The line being sung is full size and bright (word by word when the lyrics have word
 * timing); the others are smaller, fade and (on Android 12+) blur the farther away they are.
 */
@Composable
fun LyricItem(
    line: LyricLine,
    active: Boolean,
    distance: Int = 0,
    blurEnabled: Boolean = true,
    motionEnabled: Boolean = true,
    player: PlayerConnection,
    showRoman: Boolean,
    showTranslation: Boolean,
    onClick: () -> Unit,
) {
    val spec = spring<Float>(dampingRatio = 0.9f, stiffness = Spring.StiffnessLow)
    val scale by animateFloatAsState(if (active || !motionEnabled) 1f else INACTIVE_SCALE, spec, label = "lineScale")
    val fade by animateFloatAsState(
        when {
            active -> 1f
            !motionEnabled -> 0.8f
            distance <= 1 -> 1f
            distance == 2 -> 0.85f
            else -> 0.7f
        },
        spec,
        label = "lineFade",
    )
    val blurRadius by animateDpAsState(
        if (active || !blurEnabled) 0.dp else (distance.coerceIn(1, 4) * 1.2f).dp,
        label = "lineBlur",
    )
    Column(
        Modifier
            .fillMaxWidth()
            .scaledLayout(scaleOf = { scale }, alphaOf = { fade })
            .then(if (blurRadius > 0.05.dp) Modifier.blur(blurRadius) else Modifier)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
    ) {
        // One frame clock per active line, shared by the lyrics and their romanization.
        val position = if (active && (line.words.isNotEmpty() || line.romanWords.isNotEmpty())) {
            rememberFramePosition(player)
        } else null
        val big = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold)
        if (position != null && line.words.isNotEmpty()) {
            WordLine(line.words, big, position)
        } else {
            LineText(line, active)
        }
        if (showRoman) {
            if (position != null && line.romanWords.isNotEmpty()) {
                WordLine(line.romanWords, MaterialTheme.typography.titleLarge, position)
            } else {
                line.romanization?.let { SubLine(it, active, boxed = true) }
            }
        }
        if (showTranslation) line.translation?.let { SubLine(it, active) }
    }
}

/**
 * A silent part between lines: three dots that fill one after another while it lasts and breathe
 * gently, then shrink away when the next line starts.
 */
@Composable
fun GapItem(
    startMs: Long,
    endMs: Long,
    active: Boolean,
    done: Boolean,
    motionEnabled: Boolean,
    player: PlayerConnection,
) {
    val spec = spring<Float>(dampingRatio = 0.9f, stiffness = Spring.StiffnessLow)
    val scale by animateFloatAsState(if (active || !motionEnabled) 1f else INACTIVE_SCALE, spec, label = "gapScale")
    val fade by animateFloatAsState(if (active) 1f else 0.6f, spec, label = "gapFade")
    // A silent part that has not started yet takes no room and is invisible; it grows in when it begins.
    val reveal by animateFloatAsState(
        if (active || done) 1f else 0f,
        tween(450, easing = FastOutSlowInEasing),
        label = "gapReveal",
    )
    val position = if (active) rememberFramePosition(player) else null
    val breathe = if (active) {
        rememberInfiniteTransition(label = "gapBreath").animateFloat(
            initialValue = 1f,
            targetValue = 0.9f,
            animationSpec = infiniteRepeatable(tween(1500, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "gapBreathScale",
        )
    } else null
    Box(Modifier.fillMaxWidth().scaledLayout(scaleOf = { scale }, alphaOf = { fade * reveal }, heightOf = { reveal })) {
        Canvas(
            Modifier
                .padding(vertical = 14.dp)
                .size(width = 100.dp, height = 30.dp)
                .graphicsLayer {
                    val b = breathe?.value ?: 1f
                    scaleX = b
                    scaleY = b
                    transformOrigin = TransformOrigin(0f, 0.5f)
                },
        ) {
            val r = 11.dp.toPx()
            val spacing = 14.dp.toPx()
            val progress = when {
                position != null ->
                    ((position.value - startMs).toFloat() / (endMs - startMs).coerceAtLeast(1L)).coerceIn(0f, 1f)
                done -> 1f
                else -> 0f
            }
            for (i in 0 until 3) {
                val cx = r + i * (2 * r + spacing)
                val cy = size.height / 2
                drawCircle(Color.White.copy(alpha = 0.28f), r, Offset(cx, cy))
                val fill = (progress * 3f - i).coerceIn(0f, 1f)
                if (fill > 0f) {
                    drawCircle(Color.White.copy(alpha = 0.16f * fill), r * 1.8f, Offset(cx, cy))
                    // Each dot fills from the bottom up, like a rising moon.
                    clipRect(left = cx - r, top = cy + r - 2 * r * fill, right = cx + r, bottom = cy + r) {
                        drawCircle(Color.White, r, Offset(cx, cy))
                    }
                }
            }
        }
    }
}

@Composable
private fun SubLine(text: String, active: Boolean, boxed: Boolean = false) {
    val base = Modifier.padding(top = 4.dp)
    Text(
        text,
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (active) 0.85f else 0.4f),
        modifier = if (boxed) {
            base
                .background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(6.dp))
                .padding(horizontal = 8.dp, vertical = 2.dp)
        } else base,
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
        style = MaterialTheme.typography.headlineLarge,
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

/**
 * Dim text with a bright, softly glowing copy on top, clipped to the part of the word already sung.
 * A word that has started also lifts a little, like in Better Lyrics; long words glow more.
 */
@Composable
private fun TimedWord(word: Word, endMs: Long, style: TextStyle, position: State<Long>) {
    val text = word.text.replace(' ', '\u00A0') // keep trailing spaces from collapsing
    val lit = MaterialTheme.colorScheme.primary
    val dim = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
    val length = (endMs - word.startMs).coerceAtLeast(1L)
    val longWord = length >= 1000L
    val glowStyle = style.copy(
        shadow = Shadow(
            color = lit.copy(alpha = if (longWord) 0.85f else 0.3f),
            blurRadius = if (longWord) 30f else 16f,
        ),
    )
    val started by remember(word, position) { derivedStateOf { position.value >= word.startMs } }
    val lift by animateFloatAsState(
        if (started) 1f else 0f,
        tween(450, easing = FastOutSlowInEasing),
        label = "wordLift",
    )

    Box(Modifier.graphicsLayer { translationY = -lift * size.height * 0.07f }) {
        Text(text, style = style, color = dim)
        Text(
            text,
            style = glowStyle,
            color = lit,
            modifier = Modifier.drawWithContent {
                // Read in the draw phase: only this word redraws as the position moves.
                val progress = ((position.value - word.startMs).toFloat() / length).coerceIn(0f, 1f)
                if (progress <= 0f) return@drawWithContent
                val pad = 48f // room for the glow around the word
                val right = if (progress >= 1f) size.width + pad else size.width * progress
                clipRect(left = -pad, top = -pad, right = right, bottom = size.height + pad) {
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
