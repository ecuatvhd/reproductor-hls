package com.example.reproductor

import android.content.pm.ActivityInfo
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val Fondo = Color(0xFF080808)

private enum class EstadoEvento { SIN_FECHA, PROXIMO, LIVE, FINALIZADO, ELIMINADO }

private fun inicioEvento(evento: Evento): Long? = try {
    if (evento.fecha.isBlank() || evento.hora.isBlank()) null
    else LocalDateTime.parse(
        "${evento.fecha} ${evento.hora}",
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US)
    ).atZone(ZoneId.of("America/Guayaquil")).toInstant().toEpochMilli()
} catch (_: Exception) { null }

private fun horaLocal(evento: Evento): String {
    val inicio = inicioEvento(evento) ?: return evento.hora
    return java.time.Instant.ofEpochMilli(inicio)
        .atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault()))
        .replace("AM", "a. m.").replace("PM", "p. m.")
}

private fun estadoEvento(evento: Evento, ahora: Long): EstadoEvento {
    val inicio = inicioEvento(evento) ?: return EstadoEvento.SIN_FECHA
    val transcurrido = ahora - inicio
    return when {
        transcurrido < 0L -> EstadoEvento.PROXIMO
        transcurrido < 7_200_000L -> EstadoEvento.LIVE
        transcurrido < 7_260_000L -> EstadoEvento.FINALIZADO
        else -> EstadoEvento.ELIMINADO
    }
}

private fun minutoPartido(evento: Evento, ahora: Long): String {
    val inicio = inicioEvento(evento) ?: return ""
    val minutos = ((ahora - inicio).coerceAtLeast(0L) / 60_000L).toInt()
    return when {
        minutos < 45 -> "${minutos + 1}\u0027"
        minutos < 60 -> "ET"
        minutos < 105 -> "${minutos - 14}\u0027"
        else -> ""
    }
}

@Composable
private fun EstadoEtiqueta(estado: EstadoEvento, minuto: String) {
    if (estado == EstadoEvento.SIN_FECHA || estado == EstadoEvento.PROXIMO) return
    if (estado == EstadoEvento.LIVE) {
        val transition = rememberInfiniteTransition(label = "liveBlink")
        val alpha by transition.animateFloat(
            initialValue = 1f, targetValue = 0.25f,
            animationSpec = infiniteRepeatable(tween(550), RepeatMode.Reverse),
            label = "liveAlpha"
        )
        Text("LIVE  $minuto", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 3.dp).background(Color.Red, RoundedCornerShape(4.dp))
                .alpha(alpha).padding(horizontal = 7.dp, vertical = 2.dp))
    } else {
        Text("FINALIZADO", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 3.dp).background(Color.DarkGray, RoundedCornerShape(4.dp))
                .padding(horizontal = 6.dp, vertical = 2.dp))
    }
}

private val Crema = Color(0xFFE8D9B5)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.BLACK
        window.navigationBarColor = android.graphics.Color.BLACK
        setContent { EcuatvApp() }
    }
}

@Composable
private fun EcuatvApp() {
    var eventos by remember { mutableStateOf<List<Evento>>(emptyList()) }
    var cargando by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var canalSeleccionado by remember { mutableStateOf<Canal?>(null) }
    val scope = rememberCoroutineScope()
    var reloj by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { reloj = System.currentTimeMillis(); kotlinx.coroutines.delay(1000) } }

    suspend fun cargarEventos() {
        cargando = true
        error = null
        try {
            eventos = EventRepository.cargar()
            if (eventos.isEmpty()) error = "Todavía no hay eventos disponibles."
        } catch (e: Exception) {
            error = "No se pudieron cargar los eventos. Comprueba tu conexión e inténtalo otra vez."
        } finally {
            cargando = false
        }
    }

    LaunchedEffect(Unit) { cargarEventos() }
    BackHandler(enabled = canalSeleccionado != null) { canalSeleccionado = null }

    MaterialTheme(
        colorScheme = darkColorScheme(
            background = Fondo,
            surface = Color(0xFF171717),
            primary = Crema,
            onBackground = Color.White,
            onSurface = Color.White
        )
    ) {
        if (canalSeleccionado != null) {
            val canal = canalSeleccionado!!
            val url = EventRepository.resolverUrl(canal.url)
            if (url.substringBefore("?").endsWith(".m3u8", ignoreCase = true)) {
                HlsScreen(titulo = canal.nombre, url = url, onBack = { canalSeleccionado = null })
            } else {
                WebPlayerScreen(titulo = canal.nombre, url = url, onBack = { canalSeleccionado = null })
            }
        } else {
            Column(
                Modifier.fillMaxSize().background(Fondo)
                    .statusBarsPadding().navigationBarsPadding()
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.Center) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("ECUA", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.ExtraBold)
                            Text("TV", color = Color(0xFFFFD600), fontSize = 25.sp, fontWeight = FontWeight.ExtraBold)
                            Text("HD", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        Text("Fútbol HD", color = Color.White, fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.CenterHorizontally))
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { scope.launch { cargarEventos() } }) {
                        Text("ACTUALIZAR", color = Crema)
                    }
                }
                when {
                    cargando -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Crema)
                    }
                    error != null -> Column(
                        Modifier.fillMaxWidth().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(error!!, color = Color.White)
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = { scope.launch { cargarEventos() } }) {
                            Text("Reintentar")
                        }
                    }
                    else -> LazyColumn(
                        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(eventos.filter { estadoEvento(it, reloj) != EstadoEvento.ELIMINADO }) { evento ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = Color(0xFF191919)),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(14.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(evento.titulo, color = Color.White, fontWeight = FontWeight.Bold,
                                            fontSize = 16.sp, modifier = Modifier.weight(1f))
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(horaLocal(evento), color = Crema, fontWeight = FontWeight.Bold)
                                            EstadoEtiqueta(estadoEvento(evento, reloj), minutoPartido(evento, reloj))
                                        }
                                    }
                                    Spacer(Modifier.height(10.dp))
                                    evento.canales.forEach { canal ->
                                        Row(
                                            Modifier.fillMaxWidth().padding(vertical = 4.dp)
                                                .background(Color(0xFF252525), RoundedCornerShape(8.dp))
                                                .clickable { canalSeleccionado = canal }
                                                .padding(horizontal = 12.dp, vertical = 11.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(canal.nombre, color = Crema, fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.weight(1f))
                                            Text(canal.calidad, color = Color.LightGray, fontSize = 12.sp)
                                            Spacer(Modifier.width(8.dp))
                                            Text("▶", color = Color.White)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun HlsScreen(titulo: String, url: String, onBack: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val activity = context as? ComponentActivity
    var fullscreen by remember { mutableStateOf(false) }
    val player = remember(url) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(url))
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    LaunchedEffect(fullscreen) {
        activity?.requestedOrientation = if (fullscreen) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        val controller = activity?.let { WindowInsetsControllerCompat(it.window, it.window.decorView) }
        if (fullscreen) controller?.hide(WindowInsetsCompat.Type.systemBars())
        else controller?.show(WindowInsetsCompat.Type.systemBars())
    }
    BackHandler(enabled = fullscreen) { fullscreen = false }
    Column(Modifier.fillMaxSize().background(Color.Black)) {
        if (!fullscreen) {
            TextButton(onClick = onBack) { Text("‹  VOLVER", color = Crema) }
            Text(titulo, color = Color.White, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        }
        AndroidView(
            modifier = if (fullscreen) Modifier.fillMaxSize() else Modifier.fillMaxWidth().aspectRatio(16f / 9f),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    this.player = player
                    resizeMode = if (fullscreen) AspectRatioFrameLayout.RESIZE_MODE_FILL
                        else AspectRatioFrameLayout.RESIZE_MODE_FIT
                    useController = true
                    setFullscreenButtonClickListener { fullscreen = it }
                }
            },
            update = { view ->
                view.player = player
                view.resizeMode = if (fullscreen) AspectRatioFrameLayout.RESIZE_MODE_FILL
                    else AspectRatioFrameLayout.RESIZE_MODE_FIT
                view.setFullscreenButtonClickListener { fullscreen = it }
            }
        )
    }
}

@Composable
private fun WebPlayerScreen(titulo: String, url: String, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().background(Color.Black)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("‹ VOLVER", color = Crema) }
            Text(titulo, color = Color.White, fontWeight = FontWeight.SemiBold)
        }
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                android.webkit.WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    settings.javaScriptCanOpenWindowsAutomatically = false
                    settings.setSupportMultipleWindows(false)
                    webViewClient = object : android.webkit.WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            view: android.webkit.WebView,
                            request: android.webkit.WebResourceRequest
                        ): Boolean {
                            val scheme = request.url.scheme?.lowercase()
                            return scheme != "http" && scheme != "https"
                        }
                    }
                    webChromeClient = android.webkit.WebChromeClient()
                    loadUrl(url)
                }
            }
        )
    }
}
