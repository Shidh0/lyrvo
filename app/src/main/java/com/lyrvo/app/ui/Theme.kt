package com.lyrvo.app.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/** An accent colour, given by its hue; the shades are worked out from it. */
class Accent(val name: String, val hue: Float) {
    val preview: Color get() = Color.hsv(hue, 0.55f, 0.95f)
}

/** The chosen background style and accent colour, saved on the phone. Compose reads the values, so changes show at once. */
object ThemeStore {
    val bases = listOf("Black", "Dark", "Midnight")
    val accents = listOf(
        Accent("Violet", 255f),
        Accent("Blue", 215f),
        Accent("Teal", 175f),
        Accent("Green", 125f),
        Accent("Amber", 45f),
        Accent("Orange", 22f),
        Accent("Rose", 350f),
        Accent("Pink", 320f),
    )

    var base by mutableIntStateOf(0)
        private set
    var accent by mutableIntStateOf(0)
        private set

    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences("theme", Context.MODE_PRIVATE)
        prefs = p
        base = p.getInt("base", 0).coerceIn(0, bases.lastIndex)
        accent = p.getInt("accent", 0).coerceIn(0, accents.lastIndex)
    }

    fun chooseBase(i: Int) {
        base = i.coerceIn(0, bases.lastIndex)
        prefs?.edit()?.putInt("base", base)?.apply()
    }

    fun chooseAccent(i: Int) {
        accent = i.coerceIn(0, accents.lastIndex)
        prefs?.edit()?.putInt("accent", accent)?.apply()
    }
}

/** Surface colours of one background style, from the page itself up to the highest cards. */
private class Surfaces(
    val background: Color,
    val low: Color,
    val container: Color,
    val high: Color,
    val highest: Color,
    val variant: Color,
)

private val BlackSurfaces = Surfaces(
    Color.Black, Color(0xFF0A0A0D), Color(0xFF111116), Color(0xFF17171D), Color(0xFF1E1E25), Color(0xFF1D1B22),
)
private val DarkSurfaces = Surfaces(
    Color(0xFF121214), Color(0xFF18181B), Color(0xFF1E1E22), Color(0xFF26262B), Color(0xFF2E2E34), Color(0xFF2A2A30),
)
private val MidnightSurfaces = Surfaces(
    Color(0xFF0A0E1A), Color(0xFF0F1424), Color(0xFF151B2E), Color(0xFF1C233A), Color(0xFF242C46), Color(0xFF1B2136),
)

private fun schemeFor(base: Int, hue: Float): ColorScheme {
    val s = when (base) {
        1 -> DarkSurfaces
        2 -> MidnightSurfaces
        else -> BlackSurfaces
    }
    val primary = Color.hsv(hue, 0.38f, 1f)
    return darkColorScheme(
        primary = primary,
        onPrimary = Color.hsv(hue, 0.85f, 0.25f),
        primaryContainer = Color.hsv(hue, 0.55f, 0.42f),
        onPrimaryContainer = Color.hsv(hue, 0.12f, 1f),
        secondary = Color.hsv(hue, 0.15f, 0.85f),
        onSecondary = Color.hsv(hue, 0.4f, 0.2f),
        secondaryContainer = Color.hsv(hue, 0.3f, 0.3f),
        onSecondaryContainer = Color.hsv(hue, 0.1f, 0.95f),
        tertiary = Color(0xFFEFB8C8),
        onTertiary = Color(0xFF492532),
        background = s.background,
        onBackground = Color(0xFFE7E1E9),
        surface = s.background,
        onSurface = Color(0xFFE7E1E9),
        surfaceVariant = s.variant,
        onSurfaceVariant = Color(0xFFCAC4D3),
        surfaceTint = primary,
        outline = Color(0xFF948F9E),
        outlineVariant = Color(0xFF3A3742),
        surfaceContainerLowest = s.background,
        surfaceContainerLow = s.low,
        surfaceContainer = s.container,
        surfaceContainerHigh = s.high,
        surfaceContainerHighest = s.highest,
    )
}

/** The app is always dark: a background style (black by default, for AMOLED screens) and an accent colour of your choice. */
@Composable
fun LyrvoTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = schemeFor(ThemeStore.base, ThemeStore.accents[ThemeStore.accent].hue), content = content)
}
