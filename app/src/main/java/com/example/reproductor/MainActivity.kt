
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
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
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

@OptIn(UnstableApi::class)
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

    // Orientación y pantalla completa
    LaunchedEffect(pantallaCompleta) {

        val controller = WindowInsetsControllerCompat(
            activity.window,
            activity.window.decorView
        )

        if (pantallaCompleta) {

            activity.requestedOrientation =
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE

            controller.hide(
                WindowInsetsCompat.Type.systemBars()
            )

            controller.systemBarsBehavior =
                WindowInsetsControllerCompat
                    .BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE

        } else {

            activity.requestedOrientation =
                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED

            controller.show(
                WindowInsetsCompat.Type.systemBars()
            )
        }
    }

    // Regresar con botón atrás
    BackHandler(enabled = pantallaCompleta) {
        pantallaCompleta = false
    }

    if (pantallaCompleta) {

        // REPRODUCTOR HORIZONTAL
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {

            AndroidView(
                modifier = Modifier.fillMaxSize(),

                factory = { context ->

                    PlayerView(context).apply {

                        player = player

                        resizeMode =
                            AspectRatioFrameLayout.RESIZE_MODE_ZOOM

                        useController = true

                        // Botón nativo de pantalla completa
                        setFullscreenButtonClickListener {
                            isFullscreen ->
                            pantallaCompleta = isFullscreen
                        }

                        setFullscreenButtonState(true)
                    }
                },

                update = { view ->

                    view.player = player

                    view.resizeMode =
                        AspectRatioFrameLayout.RESIZE_MODE_ZOOM

                    view.setFullscreenButtonClickListener {
                        isFullscreen ->
                        pantallaCompleta = isFullscreen
                    }

                    view.setFullscreenButtonState(true)
                }
            )
        }

    } else {

        // REPRODUCTOR NORMAL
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

            // REPRODUCTOR 16:9
            AndroidView(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f),

                factory = { context ->

                    PlayerView(context).apply {

                        player = player

                        resizeMode =
                            AspectRatioFrameLayout.RESIZE_MODE_ZOOM

                        useController = true

                        // Botón dentro de los controles inferiores
                        setFullscreenButtonClickListener {
                            isFullscreen ->
                            pantallaCompleta = isFullscreen
                        }

                        setFullscreenButtonState(false)
                    }
                },

                update = { view ->

                    view.player = player

                    view.resizeMode =
                        AspectRatioFrameLayout.RESIZE_MODE_ZOOM

                    view.setFullscreenButtonClickListener {
                        isFullscreen ->
                        pantallaCompleta = isFullscreen
                    }

                    view.setFullscreenButtonState(false)
                }
            )
        }
    }
}

