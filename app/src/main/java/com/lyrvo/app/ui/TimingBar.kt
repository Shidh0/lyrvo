package com.lyrvo.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/** Nudges the lyrics of the current song earlier or later. The choice is saved per song. */
@Composable
fun TimingBar(offsetMs: Int, onChange: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                timingLabel(offsetMs),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { onChange(0) }, enabled = offsetMs != 0) { Text("Reset") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (step in listOf(-5000, -500, -100, 100, 500, 5000)) {
                OutlinedButton(
                    onClick = { onChange(offsetMs + step) },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 4.dp),
                ) { Text("%+.1f".format(step / 1000f)) }
            }
        }
        Text(
            "Minus shows the lyrics later, plus shows them earlier. Saved for this song.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

private fun timingLabel(ms: Int): String = when {
    ms == 0 -> "Lyrics timing: as downloaded"
    ms > 0 -> "Lyrics shown %.1f s earlier".format(abs(ms) / 1000f)
    else -> "Lyrics shown %.1f s later".format(abs(ms) / 1000f)
}
