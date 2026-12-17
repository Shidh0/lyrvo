package com.lyrvo.app.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.lyrvo.app.AppPrefs

/** Whether music is playing right now; set by the library screen, read by song rows. */
object NowPlaying {
    var playing by mutableStateOf(false)
}

/** Two soft patches of the song's colour that drift slowly across the player backdrop. */
@Composable
fun DriftingGlow(tint: Color, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val on = remember { AppPrefs.motionFx(context) }
    if (on) {
        val t = rememberInfiniteTransition(label = "glow")
        val a by t.animateFloat(
            0f, 1f, infiniteRepeatable(tween(16000, easing = LinearEasing), RepeatMode.Reverse), label = "glowA",
        )
        val b by t.animateFloat(
            1f, 0f, infiniteRepeatable(tween(23000, easing = LinearEasing), RepeatMode.Reverse), label = "glowB",
        )
        Box(
            modifier.fillMaxSize().drawBehind {
                val r = size.maxDimension * 0.75f
                val c1 = Offset(size.width * (0.1f + 0.8f * a), size.height * (0.15f + 0.3f * b))
                val c2 = Offset(size.width * (0.9f - 0.8f * b), size.height * (0.85f - 0.3f * a))
                drawCircle(
                    Brush.radialGradient(listOf(tint.copy(alpha = 0.4f), Color.Transparent), center = c1, radius = r),
                    radius = r, center = c1,
                )
                drawCircle(
                    Brush.radialGradient(listOf(tint.copy(alpha = 0.3f), Color.Transparent), center = c2, radius = r),
                    radius = r, center = c2,
                )
            },
        )
    }
}

/** Three bars that dance while music plays and rest when it is paused. */
@Composable
fun EqualizerBars(active: Boolean, color: Color, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val on = remember { AppPrefs.motionFx(context) }
    val t = rememberInfiniteTransition(label = "eq")
    val h1 by t.animateFloat(0.25f, 1f, infiniteRepeatable(tween(520, easing = LinearEasing), RepeatMode.Reverse), label = "eq1")
    val h2 by t.animateFloat(0.9f, 0.3f, infiniteRepeatable(tween(430, easing = LinearEasing), RepeatMode.Reverse), label = "eq2")
    val h3 by t.animateFloat(0.35f, 0.85f, infiniteRepeatable(tween(610, easing = LinearEasing), RepeatMode.Reverse), label = "eq3")
    Row(
        modifier.height(16.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        for (h in listOf(h1, h2, h3)) {
            Box(
                Modifier
                    .width(3.dp)
                    .fillMaxHeight(if (active && on) h else 0.3f)
                    .clip(RoundedCornerShape(1.dp))
                    .background(color),
            )
        }
    }
}
