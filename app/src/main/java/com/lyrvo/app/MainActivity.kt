package com.lyrvo.app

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
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.lyrvo.app.ui.LibraryScreen
import com.lyrvo.app.ui.LyrvoTheme
import com.lyrvo.app.ui.PlayerScreen
import com.lyrvo.app.ui.SettingsScreen

class MainActivity : ComponentActivity() {

    private lateinit var player: PlayerConnection

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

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
                var showPlayer by remember { mutableStateOf(false) }
                var showSettings by remember { mutableStateOf(false) }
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
                    PlayerScreen(player, onClose = { showPlayer = false })
                }
                if (showSettings) {
                    BackHandler { showSettings = false; libraryVersion++ }
                    SettingsScreen(onClose = { showSettings = false; libraryVersion++ })
                }
            }
        }
    }

    override fun onDestroy() {
        player.release()
        super.onDestroy()
    }
}
