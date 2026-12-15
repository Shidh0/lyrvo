package com.lyrvo.app.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.lyrvo.app.lyrics.LyricLine
import com.lyrvo.app.lyrics.Lyrics
import com.lyrvo.app.lyrics.PhoneRomanizer
import com.lyrvo.app.lyrics.Translator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SortByAlpha
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Icon
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import android.content.SharedPreferences
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.Dp

/** The lines to draw, with romanization and translation filled in, and what is switched on. */
class LyricExtras(
    val lines: List<LyricLine>,
    val showRoman: Boolean,
    val showTranslation: Boolean,
    val bar: @Composable () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun rememberLyricExtras(lyrics: Lyrics): LyricExtras {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("display", Context.MODE_PRIVATE) }
    var showRoman by remember { mutableStateOf(prefs.getBoolean("roman", true)) }
    var showTranslation by remember { mutableStateOf(prefs.getBoolean("translation", true)) }
    val machineAllowed = MachineTranslation.allowed
    var asking by remember { mutableStateOf(false) }

    var romanized by remember(lyrics) { mutableStateOf(lyrics.lines) }
    LaunchedEffect(lyrics) {
        PhoneRomanizer.init(context.applicationContext)
        romanized = withContext(Dispatchers.Default) { PhoneRomanizer.fill(lyrics.lines) }
    }

    val hasSource = remember(lyrics) { lyrics.lines.any { it.translation != null } }
    val useMachine = !hasSource && machineAllowed && showTranslation
    var machine by remember(lyrics) { mutableStateOf<Map<Int, String>?>(null) }
    var attempt by remember(lyrics) { mutableStateOf(0) }
    val language = Locale.getDefault().language

    // What happens with Google Translate is shown in the lyrics info panel, not on the lyrics.
    LaunchedEffect(lyrics) { MachineTranslation.report(null) }
    LaunchedEffect(lyrics, useMachine, attempt) {
        if (!useMachine || machine != null) return@LaunchedEffect
        MachineTranslation.report("Translating…")
        try {
            val result = Translator(context.applicationContext).translate(lyrics.lines, language)
            machine = result
            MachineTranslation.report(if (result.isEmpty()) "Nothing to translate" else "Done: machine translation by Google")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            MachineTranslation.report("Translation failed: ${e.message}. Switch the Translation icon off and on to retry.")
        }
    }

    val lines = remember(romanized, machine, useMachine) {
        val m = machine
        if (!useMachine || m == null) romanized
        else romanized.mapIndexed { i, l -> l.copy(translation = m[i]) }
    }
    val hasRoman = romanized.any { it.romanization != null }
    val translationOn = showTranslation && (hasSource || machineAllowed)

    fun setTranslation(on: Boolean) {
        showTranslation = on
        prefs.edit().putBoolean("translation", on).apply()
    }

    return LyricExtras(lines, showRoman, translationOn) {
        Column(horizontalAlignment = Alignment.End) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (hasRoman) ToolIcon(
                    icon = Icons.Rounded.SortByAlpha,
                    description = "Romanization",
                    selected = showRoman,
                    onClick = {
                        showRoman = !showRoman
                        prefs.edit().putBoolean("roman", showRoman).apply()
                    },
                )
                ToolIcon(
                    icon = Icons.Rounded.Translate,
                    description = "Translation",
                    selected = translationOn,
                    onClick = {
                        if (!hasSource && !MachineTranslation.allowed) asking = true
                        else {
                            if (!translationOn && machine == null) attempt++
                            setTranslation(!translationOn)
                        }
                    },
                )
            }
        }
        if (asking) AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text("Use Google Translate?") },
            text = {
                Text(
                    "For songs whose source has no translation, Lyrvo will send the lyric text " +
                        "to Google Translate and save the result on this phone. It uses an " +
                        "unofficial service that may stop working. Needs internet.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    asking = false
                    MachineTranslation.allow(true)
                    setTranslation(true)
                }) { Text("Use it") }
            },
            dismissButton = { TextButton(onClick = { asking = false }) { Text("Cancel") } },
        )
    }
}

/**
 * Whether lyrics whose source has no translation may be sent to Google Translate, and how it is going for
 * the song on screen. The switch and the status are in the lyrics info panel. Saved in prefs "display".
 */
object MachineTranslation {
    var allowed by mutableStateOf(false)
        private set

    var status by mutableStateOf<String?>(null)
        private set

    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences("display", Context.MODE_PRIVATE)
        prefs = p
        allowed = p.getBoolean("machine", false)
    }

    fun allow(on: Boolean) {
        allowed = on
        prefs?.edit()?.putBoolean("machine", on)?.apply()
    }

    fun report(text: String?) {
        status = text
    }
}

/** A rounded square icon button for the tools along the bottom of the lyrics; tinted when it is switched on. */
@Composable
fun ToolIcon(
    icon: ImageVector,
    description: String,
    selected: Boolean,
    size: Dp = 44.dp,
    onClick: () -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) accent.copy(alpha = 0.3f) else Color.Black.copy(alpha = 0.4f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = description,
            tint = if (selected) accent else Color.White.copy(alpha = 0.85f),
            modifier = Modifier.size(22.dp),
        )
    }
}
