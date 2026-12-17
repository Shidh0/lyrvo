package com.lyrvo.app

import com.lyrvo.app.lyrics.Lyrics
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.lyrvo.app.ui.LibraryScreen
import com.lyrvo.app.ui.LyrvoTheme
import com.lyrvo.app.ui.ThemeStore
import com.lyrvo.app.ui.PlayerScreen
import com.lyrvo.app.ui.SettingsScreen
import androidx.activity.SystemBarStyle
import com.lyrvo.app.ui.MachineTranslation

class MainActivity : ComponentActivity() {

    private lateinit var player: PlayerConnection

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The app is always dark (AMOLED), so the system bars always get light icons.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )

        PlaylistStore.init(applicationContext)
        ThemeStore.init(applicationContext)
        MachineTranslation.init(applicationContext)
        player = PlayerConnection(applicationContext)
        player.connect()

        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        setContent {
            LyrvoTheme {
                var showPlayer by rememberSaveable { mutableStateOf(false) }
                var showSettings by rememberSaveable { mutableStateOf(false) }
                var preview by remember { mutableStateOf<Pair<String, Lyrics>?>(null) }
                // Changes when Settings closes, so the library re-reads its folder choices.
                var libraryVersion by remember { mutableIntStateOf(0) }
                LibraryScreen(
                    player,
                    refreshKey = libraryVersion,
                    onOpenPlayer = { showPlayer = true },
                    onOpenSettings = { showSettings = true },
                )
                if (showPlayer && player.currentMediaId != null) {
                    BackHandler { showPlayer = false }
                    PlayerScreen(
                        player,
                        onClose = { showPlayer = false },
                        preview = preview,
                        onPreviewUsed = { preview = null },
                    )
                }
                if (showSettings) {
                    BackHandler { showSettings = false; libraryVersion++ }
                    SettingsScreen(
                        onClose = { showSettings = false; libraryVersion++ },
                        onPreview = { song, lyrics, songs ->
                            player.playQueue(songs, songs.indexOf(song).coerceAtLeast(0))
                            preview = song.id.toString() to lyrics
                            showSettings = false
                            libraryVersion++
                            showPlayer = true
                        },
                    )
                }
            }
        }
    }

    override fun onDestroy() {
        player.release()
        super.onDestroy()
    }
}
