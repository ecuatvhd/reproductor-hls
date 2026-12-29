
package com.example.reproductor

import android.content.pm.ActivityInfo
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    ReproductorHls()
                }
            }
        }
    }
}

@Composable
fun ReproductorHls() {

    val ctx = LocalContext.current
    val activity = ctx as ComponentActivity

    var entrada by rememberSaveable {
        mutableStateOf("")
    }

    var error by remember {
        mutableStateOf("")
    }

    var pantallaCompleta by rememberSaveable {
        mutableStateOf(false)
    }

    val player = remember {
        ExoPlayer.Builder(ctx).build()
    }

    DisposableEffect(Unit) {
        onDispose {
            player.release()
        }
    }

    // Control de orientación y barras del sistema
    LaunchedEffect(pantallaCompleta) {

        val controller = WindowInsetsControllerCompat(
            activity.window,
            activity.window.decorView
        )

        if (pantallaCompleta) {

            activity.requestedOrientation =
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE

            controller.hide(WindowInsetsCompat.Type.systemBars())

            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE

        } else {

            activity.requestedOrientation =
                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED

            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    // Botón atrás para salir de pantalla completa
    BackHandler(enabled = pantallaCompleta) {
        pantallaCompleta = false
    }

    if (pantallaCompleta) {

        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {

            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = {
                    PlayerView(it).apply {
                        this.player = player

                        resizeMode =
                            AspectRatioFrameLayout.RESIZE_MODE_ZOOM

                        useController = true
                    }
                },
                update = {
                    it.player = player
                    it.resizeMode =
                        AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                }
            )

            Button(
                onClick = {
                    pantallaCompleta = false
                },
                modifier = Modifier
                    .align(androidx.compose.ui.Alignment.TopEnd)
                    .padding(12.dp)
            ) {
                Text("Salir")
            }
        }

    } else {

        Column(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {

            OutlinedTextField(
                value = entrada,
                onValueChange = {
                    entrada = it
                },
                label = {
                    Text("URL HLS (.m3u8)")
                },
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

                        player.setMediaItem(
                            MediaItem.fromUri(u)
                        )

                        player.prepare()
                        player.playWhenReady = true
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Reproducir")
            }

            if (error.isNotEmpty()) {
                Text(
                    error,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Box {

                AndroidView(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f),
                    factory = {
                        PlayerView(it).apply {
                            this.player = player

                            resizeMode =
                                AspectRatioFrameLayout.RESIZE_MODE_ZOOM

                            useController = true
                        }
                    },
                    update = {
                        it.player = player
                        it.resizeMode =
                            AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    }
                )

                Button(
                    onClick = {
                        pantallaCompleta = true
                    },
                    modifier = Modifier
                        .align(androidx.compose.ui.Alignment.TopEnd)
                        .padding(8.dp)
                ) {
                    Text("⛶")
                }
            }
        }
    }
}
