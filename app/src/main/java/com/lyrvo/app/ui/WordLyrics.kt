package com.lyrvo.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.lyrvo.app.PlayerConnection
import com.lyrvo.app.lyrics.LyricLine
import com.lyrvo.app.lyrics.Word
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

/** How small lines that are not being sung are drawn (the Better Lyrics theme uses 0.58). */
private const val INACTIVE_SCALE = 0.62f

/** A line comes into focus this long before it is sung ("getting ready"), if the line before it has ended. */
private const val LEAD_MS = 450L

/** The last line before a silent part stays in focus this long after it ends, before the dots take over. */
private const val LINGER_MS = 1200L

/**
 * A row of the lyric list: a line, or (when [line] is null) a silent part shown as three dots.
 * [startMs] is when the row becomes the current one; for a line that is a little before it is sung.
 */
class LyricRow(val startMs: Long, val endMs: Long, val line: LyricLine?)

/**
 * Turns lyric lines into list rows. With [gapSeconds] > 0, a silent part at least that long (before the
 * first line, after a line ends, or marked by an empty line) becomes a dots row.
 */
fun buildRows(lines: List<LyricLine>, gapSeconds: Int): List<LyricRow> {
    val gapMs = gapSeconds * 1000L
    val showGaps = gapMs > 0
    val rows = ArrayList<LyricRow>()
    // The earliest moment the next row may take over, so a line is never cut off before it has been sung.
    var boundary = 0L
    fun gapRow(start: Long, nextTime: Long) = LyricRow(start, maxOf(start, nextTime - LEAD_MS), null)

    if (showGaps && lines.isNotEmpty() && lines[0].timeMs >= gapMs) {
        val g = gapRow(0L, lines[0].timeMs)
        rows += g
        boundary = g.endMs
    }
    for (i in lines.indices) {
        val line = lines[i]
        val next = lines.getOrNull(i + 1)?.timeMs
        if (showGaps && line.text.isBlank() && line.words.isEmpty()) {
            // An empty line marks a silent part that lasts until the next line.
            if (next != null && next - line.timeMs >= gapMs) {
                val g = gapRow(maxOf(boundary, line.timeMs) + LINGER_MS, next)
                rows += g
                boundary = g.endMs
            }
            continue
        }
        rows += LyricRow(maxOf(boundary, line.timeMs - LEAD_MS), next ?: Long.MAX_VALUE, line)
        val end = lineEnd(line, next ?: Long.MAX_VALUE)
        boundary = end
        if (showGaps && next != null && next - end >= gapMs) {
            val g = gapRow(end + LINGER_MS, next)
            rows += g
            boundary = g.endMs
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
 * Always measures the content at the full width, then draws it [scaleOf] times smaller and reports the
 * smaller height. The text therefore wraps the same whether it is big or small, so nothing re-wraps and
 * the list does not jump when a line becomes the current one. [alignEnd] scales towards the right edge.
 */
private fun Modifier.scaledLayout(
    scaleOf: () -> Float,
    alphaOf: () -> Float,
    heightOf: () -> Float = { 1f },
    alignEnd: Boolean = false,
): Modifier = layout { measurable, constraints ->
    val s = scaleOf().coerceIn(0.3f, 1f)
    val placeable = measurable.measure(constraints.copy(minHeight = 0))
    layout(constraints.maxWidth, (placeable.height * s * heightOf().coerceIn(0f, 1f)).roundToInt()) {
        placeable.placeWithLayer(0, 0) {
            scaleX = s
            scaleY = s
            transformOrigin = TransformOrigin(if (alignEnd) 1f else 0f, 0f)
            this.alpha = alphaOf()
        }
    }
}

/**
 * One lyric row. The line being sung is full size and bright (word by word when the lyrics have word
 * timing); the others are smaller, fade and (on Android 12+) blur the farther away they are.
 * The second singer of a duet is shown on the right.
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
    val alignEnd = line.agent == 1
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
        if (active || !blurEnabled) 0.dp else (distance.coerceIn(1, 4) * 1.5f).dp,
        label = "lineBlur",
    )
    Column(
        Modifier
            .fillMaxWidth()
            .scaledLayout(scaleOf = { scale }, alphaOf = { fade }, alignEnd = alignEnd)
            .then(if (blurRadius > 0.05.dp) Modifier.blur(blurRadius) else Modifier)
            // Tapping the line that is being sung does nothing, so a stray touch cannot restart it.
            .clickable(enabled = !active, onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start,
    ) {
        // One frame clock per active line, shared by the lyrics and their romanization.
        val position = if (active && (line.words.isNotEmpty() || line.romanWords.isNotEmpty())) {
            rememberFramePosition(player)
        } else null
        val big = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold)
        // Lines with word timing are laid out the same way whether they are current or not.
        if (line.words.isNotEmpty()) {
            val mainWords = remember(line) { line.words.filter { !it.bg } }
            val bgWords = remember(line) { line.words.filter { it.bg } }
            if (mainWords.isNotEmpty()) WordLine(mainWords, big, position, alignEnd, ripple = true)
            // A background vocal is a second voice: smaller, under the main line.
            if (bgWords.isNotEmpty()) {
                Box(Modifier.padding(top = 2.dp)) {
                    WordLine(
                        bgWords,
                        MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                        position,
                        alignEnd,
                        ripple = false,
                    )
                }
            }
        } else {
            LineText(line, active, alignEnd)
        }
        if (showRoman) {
            if (line.romanWords.isNotEmpty()) {
                WordLine(line.romanWords, MaterialTheme.typography.titleLarge, position, alignEnd, ripple = true)
            } else {
                line.romanization?.let { SubLine(it, active, alignEnd, boxed = true) }
            }
        }
        if (showTranslation) line.translation?.let { SubLine(it, active, alignEnd) }
    }
}

/**
 * A silent part between lines: three dots that fill one after another while it lasts and breathe
 * gently, with a small wave under them. It only exists while it is playing; before that it takes no
 * room, and when it ends it shrinks away.
 */
@Composable
fun GapItem(
    startMs: Long,
    endMs: Long,
    active: Boolean,
    motionEnabled: Boolean,
    player: PlayerConnection,
) {
    val spec = spring<Float>(dampingRatio = 0.9f, stiffness = Spring.StiffnessLow)
    val scale by animateFloatAsState(if (active || !motionEnabled) 1f else INACTIVE_SCALE, spec, label = "gapScale")
    val reveal by animateFloatAsState(
        if (active) 1f else 0f,
        tween(450, easing = FastOutSlowInEasing),
        label = "gapReveal",
    )
    val position = if (active) rememberFramePosition(player) else null
    val transition = if (active) rememberInfiniteTransition(label = "gapMotion") else null
    val breathe = transition?.animateFloat(
        initialValue = 1f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(tween(1500, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "gapBreath",
    )
    val wavePhase = transition?.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(1800, easing = LinearEasing)),
        label = "gapWave",
    )
    Box(Modifier.fillMaxWidth().scaledLayout(scaleOf = { scale }, alphaOf = { reveal }, heightOf = { reveal })) {
        Canvas(
            Modifier
                .padding(vertical = 10.dp)
                .size(width = 100.dp, height = 46.dp)
                .graphicsLayer {
                    val b = breathe?.value ?: 1f
                    scaleX = b
                    scaleY = b
                    transformOrigin = TransformOrigin(0f, 0.3f)
                },
        ) {
            val r = 11.dp.toPx()
            val spacing = 14.dp.toPx()
            val cy = r + 2.dp.toPx()
            val progress = if (position != null) {
                ((position.value - startMs).toFloat() / (endMs - startMs).coerceAtLeast(1L)).coerceIn(0f, 1f)
            } else 0f
            for (i in 0 until 3) {
                val cx = r + i * (2 * r + spacing)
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
            if (wavePhase != null) {
                // A soft wave under the dots that travels while the music plays.
                val width = 3 * 2 * r + 2 * spacing
                val baseY = cy + r + 14.dp.toPx()
                val amp = 4.dp.toPx()
                val steps = 48
                val path = Path()
                for (k in 0..steps) {
                    val x = width * k / steps
                    val ends = sin(PI.toFloat() * k / steps) // fades out towards both ends
                    val y = baseY + sin(x / width * 3f * PI.toFloat() + wavePhase.value) * amp * ends
                    if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path, Color.White.copy(alpha = 0.35f), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
            }
        }
    }
}

@Composable
private fun SubLine(text: String, active: Boolean, alignEnd: Boolean, boxed: Boolean = false) {
    val base = Modifier.padding(top = 4.dp)
    Text(
        text,
        style = MaterialTheme.typography.titleLarge,
        textAlign = if (alignEnd) TextAlign.End else TextAlign.Start,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (active) 0.85f else 0.4f),
        modifier = if (boxed) {
            base
                .background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(6.dp))
                .padding(horizontal = 8.dp, vertical = 2.dp)
        } else base,
    )
}

@Composable
private fun LineText(line: LyricLine, active: Boolean, alignEnd: Boolean) {
    val color by animateColorAsState(
        if (active) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
        label = "lyricColor",
    )
    Text(
        text = line.text.ifBlank { "♪" },
        style = MaterialTheme.typography.headlineLarge,
        fontWeight = FontWeight.Bold,
        textAlign = if (alignEnd) TextAlign.End else TextAlign.Start,
        color = color,
        modifier = Modifier.fillMaxWidth(),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WordLine(words: List<Word>, style: TextStyle, position: State<Long>?, alignEnd: Boolean, ripple: Boolean) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = if (alignEnd) Arrangement.End else Arrangement.Start,
    ) {
        words.forEachIndexed { i, word ->
            val next = words.getOrNull(i + 1)
            val own = if (word.endMs > word.startMs) word.endMs else word.startMs + 400L
            // The sweep runs on until the next word starts when that is soon, so it keeps moving across
            // the line instead of filling a word at once and then waiting. A last word, or one followed
            // by a long pause, keeps its own length (at least a third of a second).
            val end = if (next != null && next.startMs > word.startMs && next.startMs - word.startMs <= 2500L) {
                maxOf(own, next.startMs)
            } else {
                maxOf(own, word.startMs + 350L)
            }
            TimedWord(word, end, style, position, ripple)
        }
    }
}

/** A word: plain dim text when its line is not being sung, otherwise the sweeping, glowing [LitWord]. */
@Composable
private fun TimedWord(word: Word, endMs: Long, style: TextStyle, position: State<Long>?, ripple: Boolean) {
    val text = word.text.replace(' ', '\u00A0') // keep trailing spaces from collapsing
    if (position == null) {
        Text(text, style = style, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f))
    } else {
        LitWord(word, endMs, text, style, position, ripple)
    }
}

/**
 * Dim text with a bright, softly glowing copy on top. The bright copy is revealed from left to right
 * with a soft edge, so the glow fades in instead of being cut. A word that has started also lifts a little
 * like in Better Lyrics; a long word glows more and its letters ripple up and down while it is sung.
 */
@Composable
private fun LitWord(word: Word, endMs: Long, text: String, style: TextStyle, position: State<Long>, allowRipple: Boolean) {
    val lit = MaterialTheme.colorScheme.primary
    val dim = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
    val length = (endMs - word.startMs).coerceAtLeast(1L)
    val longWord = length >= 1000L
    val glowStyle = style.copy(
        shadow = Shadow(
            // Every sung word glows; long words glow a little more.
            color = lit.copy(alpha = if (longWord) 0.9f else 0.55f),
            blurRadius = if (longWord) 30f else 22f,
        ),
    )
    val started by remember(word, position) { derivedStateOf { position.value >= word.startMs } }
    val lift by animateFloatAsState(
        if (started) 1f else 0f,
        tween(450, easing = FastOutSlowInEasing),
        label = "wordLift",
    )
    val ripple = allowRipple && length >= 600L && text.length in 2..24

    Box(Modifier.graphicsLayer { translationY = -lift * size.height * 0.07f }) {
        WordText(text, style, dim, ripple, word.startMs, length, position, Modifier)
        WordText(
            text, glowStyle, lit, ripple, word.startMs, length, position,
            Modifier.drawWithContent {
                // Read in the draw phase: only this word redraws as the position moves.
                val progress = ((position.value - word.startMs).toFloat() / length).coerceIn(0f, 1f)
                if (progress <= 0f) return@drawWithContent
                if (progress >= 1f) {
                    drawContent()
                    return@drawWithContent
                }
                val pad = 48f // room for the glow around the word
                // Width of the soft edge; never more than part of the word, so even a short word is swept.
                val soft = minOf(size.height * 0.6f, size.width * 0.6f).coerceAtLeast(8f)
                // Moves from "nothing shown" to "the whole word shown" in step with the progress,
                // without spending time in the empty space around the word.
                val edge = progress * (size.width + soft + 16f)
                val mask = Brush.horizontalGradient(
                    listOf(Color.Black, Color.Transparent),
                    startX = edge - soft,
                    endX = edge,
                )
                drawIntoCanvas { canvas ->
                    canvas.saveLayer(Rect(-pad, -pad, size.width + pad, size.height + pad), Paint())
                    drawContent()
                    drawRect(
                        brush = mask,
                        topLeft = Offset(-pad, -pad),
                        size = Size(size.width + 2 * pad, size.height + 2 * pad),
                        blendMode = BlendMode.DstIn,
                    )
                    canvas.restore()
                }
            },
        )
    }
}

/** The text of a word; for a long word each letter is its own piece so a wave can run through it. */
@Composable
private fun WordText(
    text: String,
    style: TextStyle,
    color: Color,
    ripple: Boolean,
    startMs: Long,
    length: Long,
    position: State<Long>,
    modifier: Modifier,
) {
    if (!ripple) {
        Text(text, style = style, color = color, modifier = modifier)
    } else {
        val n = text.length
        // Where each letter's middle is inside the word, and how wide the word is (measured on screen).
        val centers = remember(text) { FloatArray(n) { -1f } }
        var rowWidth by remember(text) { mutableFloatStateOf(0f) }
        Row(modifier.onSizeChanged { rowWidth = it.width.toFloat() }) {
            text.forEachIndexed { i, ch ->
                Text(
                    ch.toString(),
                    style = style,
                    color = color,
                    modifier = Modifier
                        .onGloballyPositioned { centers[i] = it.positionInParent().x + it.size.width / 2f }
                        .graphicsLayer {
                            val w = rowWidth
                            if (w > 0f) {
                                // The bump rides on the front of the glow sweep (same maths as in LitWord),
                                // so the letter being sung is the one that is raised.
                                val p = ((position.value - startMs).toFloat() / length).coerceIn(0f, 1f)
                                val soft = minOf(size.height * 0.6f, w * 0.6f).coerceAtLeast(8f)
                                val front = p * (w + soft + 16f) - soft / 2f
                                val x = if (centers[i] >= 0f) centers[i] else (i + 0.5f) / n * w
                                // A gentle bump about four letters wide, centred on the front.
                                val t = 0.5f + (front - x) / (4f * w / n)
                                val bump = if (t > 0f && t < 1f) sin(PI.toFloat() * t) else 0f
                                translationY = -bump * size.height * 0.08f
                            }
                        },
                )
            }
        }
    }
}

/**
 * Playback position updated every frame. The clock runs on its own between the player's reports and
 * is pulled gently towards the reported position, so the word sweep never jumps or steps; only a
 * real seek (more than 0.4 s away) moves it at once.
 */
@Composable
private fun rememberFramePosition(player: PlayerConnection): State<Long> {
    val state = remember { mutableStateOf(player.positionMs()) }
    LaunchedEffect(player.isPlaying, player.currentMediaId, player.seekTick) {
        var smooth = player.positionMs().toDouble()
        var last = System.nanoTime()
        state.value = smooth.toLong()
        while (player.isPlaying) {
            withFrameNanos { }
            val now = System.nanoTime()
            smooth += (now - last) / 1_000_000.0
            last = now
            val error = player.positionMs() - smooth
            smooth += if (abs(error) > 400.0) error else error * 0.1
            state.value = smooth.toLong()
        }
    }
    return state
}
