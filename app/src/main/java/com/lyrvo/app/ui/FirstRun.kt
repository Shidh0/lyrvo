package com.lyrvo.app.ui

import android.content.Context
import android.widget.Toast
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.lyrvo.app.lyrics.DictionaryPack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Asks once, on the first launch, whether to download the Japanese dictionary. */
@Composable
fun FirstRunPrompts() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("firstrun", Context.MODE_PRIVATE) }
    var ask by remember { mutableStateOf(!prefs.getBoolean("ja_asked", false) && !DictionaryPack.installed(context)) }
    val scope = rememberCoroutineScope()
    if (!ask) return
    fun done() {
        prefs.edit().putBoolean("ja_asked", true).apply()
        ask = false
    }
    AlertDialog(
        onDismissRequest = {},
        title = { Text("Japanese romanization?") },
        text = {
            Text(
                "Lyrvo can show Japanese lyrics in Latin letters. That needs a one-time download of " +
                    "about 15 MB. Skip it if you don't listen to Japanese songs; you can download it " +
                    "later in Settings.",
            )
        },
        confirmButton = {
            TextButton(onClick = {
                done()
                Toast.makeText(context, "Downloading the dictionary…", Toast.LENGTH_SHORT).show()
                scope.launch {
                    val message = try {
                        withContext(Dispatchers.IO) { DictionaryPack.download(context) }
                        "Japanese dictionary installed"
                    } catch (e: Exception) {
                        "Dictionary download failed: ${e.message}"
                    }
                    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                }
            }) { Text("Download") }
        },
        dismissButton = { TextButton(onClick = { done() }) { Text("Not now") } },
    )
}
