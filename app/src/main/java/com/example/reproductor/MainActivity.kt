package com.example.reproductor

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme { Surface(Modifier.fillMaxSize()) { ReproductorHls() } }
        }
    }
}

@Composable
fun ReproductorHls() {
    val ctx = LocalContext.current
    var entrada by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    val player = remember { ExoPlayer.Builder(ctx).build() }
    DisposableEffect(Unit) { onDispose { player.release() } }

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OutlinedTextField(
            value = entrada,
            onValueChange = { entrada = it },
            label = { Text("URL HLS (.m3u8)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = {
                val u = entrada.trim()
                if (!u.startsWith("https://")) {
                    error = "Usa una URL que empiece por https://"
                } else {
                    error = ""
                    player.setMediaItem(MediaItem.fromUri(u))
                    player.prepare()
                    player.playWhenReady = true
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Reproducir") }

        if (error.isNotEmpty()) {
            Text(error, color = MaterialTheme.colorScheme.error)
        }

        AndroidView(
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
            factory = { PlayerView(it).apply { this.player = player } }
        )
    }
}
