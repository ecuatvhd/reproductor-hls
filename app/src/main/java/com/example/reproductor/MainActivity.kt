package com.example.reproductor

import android.app.PictureInPictureParams
import android.media.AudioManager
import android.view.MotionEvent
import android.content.pm.ActivityInfo
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.View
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
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.util.UUID
import java.time.LocalDate
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.C
import androidx.media3.common.TrackSelectionOverride
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow

private val Fondo = Color(0xFF080808)
private val Crema = Color(0xFFE8D9B5)

private fun counterSlug(value: String): String =
    value.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(40).ifBlank { "canal" }

class MainActivity : ComponentActivity() {
    var pipPlaybackActive: Boolean = false
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.BLACK
        window.navigationBarColor = android.graphics.Color.BLACK
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 410)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val alarms = getSystemService(android.app.AlarmManager::class.java)
            if (!alarms.canScheduleExactAlarms()) runCatching {
                startActivity(android.content.Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                    android.net.Uri.parse("package:$packageName")))
            }
        }
        setContent { EcuatvApp() }
    }
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (pipPlaybackActive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !isInPictureInPictureMode) {
            val params = PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build()
            runCatching { enterPictureInPictureMode(params) }
        }
    }
}

private enum class Seccion { INICIO, DEPORTES, TV }

@Composable
private fun EcuatvApp() {
    val context = LocalContext.current
    var eventos by remember { mutableStateOf<List<Evento>>(emptyList()) }
    var cargando by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var canalSeleccionado by remember { mutableStateOf<Canal?>(null) }
    var espectadores by remember { mutableStateOf(0) }
    var seccion by remember { mutableStateOf(Seccion.INICIO) }
    var deportes by remember { mutableStateOf<List<Canal>>(emptyList()) }
    var tv by remember { mutableStateOf<List<Canal>>(emptyList()) }
    var cargandoCatalogo by remember { mutableStateOf(false) }
    var errorCatalogo by remember { mutableStateOf<String?>(null) }
    var busqueda by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    suspend fun cargarEventos() {
        cargando = true; error = null
        try {
            eventos = EventRepository.cargar()
            EventNotificationScheduler.schedule(context, eventos)
            if (eventos.isEmpty()) error = "Todavía no hay eventos disponibles."
        } catch (e: Exception) {
            error = "No se pudieron cargar los eventos. Comprueba tu conexión e inténtalo otra vez."
        } finally { cargando = false }
    }
    suspend fun cargarCatalogo(seccionActual: Seccion) {
        cargandoCatalogo = true; errorCatalogo = null
        try {
            if (seccionActual == Seccion.DEPORTES) deportes = ChannelRepository.cargarDeportes()
            if (seccionActual == Seccion.TV) tv = ChannelRepository.cargarTv()
        } catch (e: Exception) {
            errorCatalogo = "No se pudieron cargar los canales. Comprueba tu conexión e inténtalo otra vez."
        } finally { cargandoCatalogo = false }
    }
    LaunchedEffect(Unit) { cargarEventos() }
    LaunchedEffect(seccion) {
        busqueda = ""
        if (seccion != Seccion.INICIO) cargarCatalogo(seccion)
    }
    // El contador es independiente del reproductor: cualquier fallo de red se ignora.
    LaunchedEffect(canalSeleccionado?.contadorId) {
        val channelId = canalSeleccionado?.contadorId ?: return@LaunchedEffect
        if (channelId.isBlank()) return@LaunchedEffect
        val sessionId = UUID.randomUUID().toString().replace("-", "")
        try {
            while (isActive) {
                withContext(Dispatchers.IO) { ViewerCounter.send(sessionId, channelId, "ping") }
                delay(30_000L)
            }
        } finally {
            withContext(NonCancellable + Dispatchers.IO) {
                ViewerCounter.send(sessionId, channelId, "stop")
            }
        }
    }
    LaunchedEffect(canalSeleccionado?.contadorId) {
        val channelId = canalSeleccionado?.contadorId ?: return@LaunchedEffect
        if (channelId.isBlank()) return@LaunchedEffect
        espectadores = 0
        while (isActive) {
            val count = withContext(Dispatchers.IO) { ViewerCounter.fetchCount(channelId) }
            if (count != null) espectadores = count
            delay(10_000L)
        }
    }
    BackHandler(enabled = canalSeleccionado != null) { canalSeleccionado = null }

    MaterialTheme(colorScheme = darkColorScheme(background = Fondo, surface = Color(0xFF171717),
        primary = Crema, onBackground = Color.White, onSurface = Color.White)) {
        if (canalSeleccionado != null) {
            val canal = canalSeleccionado!!
            val url = EventRepository.resolverUrl(canal.url)
            if (url.substringBefore("?").endsWith(".m3u8", ignoreCase = true)) {
                HlsScreen(titulo = canal.nombre, url = url, espectadores = espectadores, onBack = { canalSeleccionado = null })
            } else {
                ScraperPlayerScreen(titulo = canal.nombre, url = url, espectadores = espectadores, onBack = { canalSeleccionado = null })
            }
        } else {
            Column(Modifier.fillMaxSize().background(Fondo).statusBarsPadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("ECUA", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.ExtraBold)
                            Text("TV", color = Color(0xFFFFD600), fontSize = 25.sp, fontWeight = FontWeight.ExtraBold)
                            Text("HD", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        Text("Fútbol HD", color = Color.White, fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.CenterHorizontally))
                    }
                    Spacer(Modifier.weight(1f))
                    if (seccion == Seccion.INICIO) {
                        TextButton(onClick = { scope.launch { cargarEventos() } }) { Text("ACTUALIZAR", color = Crema) }
                    } else {
                        BasicTextField(value = busqueda, onValueChange = { busqueda = it },
                            singleLine = true, textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
                            modifier = Modifier.widthIn(min = 100.dp, max = 190.dp).background(Color(0xFF202020), RoundedCornerShape(20.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
                            decorationBox = { inner -> if (busqueda.isEmpty()) Text("Buscar canal…", color = Color.LightGray, fontSize = 14.sp); inner() })
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when (seccion) {
                        Seccion.INICIO -> AgendaContent(eventos, cargando, error,
                            onRetry = { scope.launch { cargarEventos() } },
                            onSelect = { canalSeleccionado = it })
                        Seccion.DEPORTES -> CatalogoContent(deportes, cargandoCatalogo, errorCatalogo, busqueda, "sports",
                            onRetry = { scope.launch { cargarCatalogo(Seccion.DEPORTES) } },
                            onSelect = { canalSeleccionado = it.copy(contadorId = "sports-${counterSlug(it.nombre)}") })
                        Seccion.TV -> CatalogoContent(tv, cargandoCatalogo, errorCatalogo, busqueda, "tv",
                            onRetry = { scope.launch { cargarCatalogo(Seccion.TV) } },
                            onSelect = { canalSeleccionado = it.copy(contadorId = "tv-${counterSlug(it.nombre)}") })
                    }
                }
                NavigationBar(containerColor = Color(0xFF111111), contentColor = Crema,
                    modifier = Modifier.navigationBarsPadding()) {
                    NavigationBarItem(selected = seccion == Seccion.INICIO, onClick = { seccion = Seccion.INICIO },
                        icon = { Text("⌂", fontSize = 21.sp) }, label = { Text("Inicio") })
                    NavigationBarItem(selected = seccion == Seccion.DEPORTES, onClick = { seccion = Seccion.DEPORTES },
                        icon = { Text("⚽", fontSize = 19.sp) }, label = { Text("Canales Deportes") })
                    NavigationBarItem(selected = seccion == Seccion.TV, onClick = { seccion = Seccion.TV },
                        icon = { Text("▣", fontSize = 19.sp) }, label = { Text("Canales de TV") })
                }
            }
        }
    }
}

@Composable
private fun AgendaContent(eventos: List<Evento>, cargando: Boolean, error: String?,
    onRetry: () -> Unit, onSelect: (Canal) -> Unit) {
    when {
        cargando -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Crema) }
        error != null -> Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(error, color = Color.White); Spacer(Modifier.height(12.dp))
            Button(onClick = onRetry) { Text("Reintentar") }
        }
        else -> LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(eventos) { evento ->
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF191919)),
                    shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(evento.titulo, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f))
                            Text(EventTime.localTime(evento.hora), color = Crema, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.height(10.dp))
                        evento.canales.forEach { canal ->
                            var enfocado by remember(canal.nombre) { mutableStateOf(false) }
                            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).onFocusChanged { enfocado = it.isFocused }
                                .focusable().background(if (enfocado) Crema else Color(0xFF252525), RoundedCornerShape(8.dp))
                                .clickable { onSelect(canal.copy(contadorId = "event-${counterSlug(evento.titulo)}-${counterSlug(canal.nombre)}")) }.padding(horizontal = 12.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Text(canal.nombre, color = if (enfocado) Color.Black else Crema, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                Text(canal.calidad, color = if (enfocado) Color.DarkGray else Color.LightGray, fontSize = 12.sp)
                                Spacer(Modifier.width(8.dp))
                                ViewerCountForId("event-${counterSlug(evento.titulo)}-${counterSlug(canal.nombre)}")
                                Spacer(Modifier.width(8.dp)); Text("▶", color = if (enfocado) Color.Black else Color.White)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CatalogoContent(canales: List<Canal>, cargando: Boolean, error: String?, busqueda: String, contadorPrefijo: String,
    onRetry: () -> Unit, onSelect: (Canal) -> Unit) {
    val filtrados = remember(canales, busqueda) { canales.filter { it.nombre.contains(busqueda, ignoreCase = true) } }
    when {
        cargando -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Crema) }
        error != null -> Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(error, color = Color.White); Spacer(Modifier.height(12.dp)); Button(onClick = onRetry) { Text("Reintentar") }
        }
        filtrados.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(if (canales.isEmpty()) "No hay canales disponibles." else "No se encontraron canales.", color = Color.LightGray)
        }
        else -> LazyColumn(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(filtrados) { canal ->
                var enfocado by remember(canal.nombre) { mutableStateOf(false) }
                Card(onClick = { onSelect(canal) }, modifier = Modifier.fillMaxWidth()
                    .onFocusChanged { enfocado = it.isFocused }.focusable(),
                    colors = CardDefaults.cardColors(containerColor = if (enfocado) Crema else Color(0xFF191919)),
                    shape = RoundedCornerShape(13.dp)) {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 15.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(48.dp).background(if (enfocado) Color(0xFF242424) else Color(0xFF292929), RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center) {
                            Text(canal.nombre.take(3).uppercase(), color = if (enfocado) Crema else Color.White,
                                fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(canal.nombre, color = if (enfocado) Color.Black else Crema, fontWeight = FontWeight.Bold, fontSize = 16.sp,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("CANAL EN VIVO", color = if (enfocado) Color.DarkGray else Color.LightGray, fontSize = 10.sp)
                        }
                        ViewerCountForId("$contadorPrefijo-${counterSlug(canal.nombre)}")
                        Spacer(Modifier.width(8.dp))
                        Text("LIVE", color = Color.Red, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun ScraperPlayerScreen(titulo: String, url: String, espectadores: Int, onBack: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var hlsUrl by remember(url) { mutableStateOf<String?>(null) }
    var terminado by remember(url) { mutableStateOf(false) }

    BackHandler { onBack() }

    LaunchedEffect(url) {
        hlsUrl = HlsScraper.extract(context, url)
        terminado = true
    }

    when {
        hlsUrl != null -> HlsScreen(
            titulo = titulo,
            url = hlsUrl!!,
            espectadores = espectadores,
            onBack = onBack
        )
        terminado -> WebPlayerScreen(
            titulo = titulo,
            url = HlsScraper.decodePageUrl(url),
            espectadores = espectadores,
            onBack = onBack
        )
        else -> Box(
            Modifier.fillMaxSize().background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = Crema)
                Spacer(Modifier.height(14.dp))
                Text("Buscando señal ECUATVHD…", color = Color.White)
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun HlsScreen(titulo: String, url: String, espectadores: Int, onBack: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val activity = context as? ComponentActivity
    val controller = remember(activity) {
        activity?.let { WindowInsetsControllerCompat(it.window, it.window.decorView) }
    }

    LaunchedEffect(activity) {
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
    }
    DisposableEffect(activity) {
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }
    BackHandler { onBack() }

    // Perfil HLS equilibrado: arranque ágil sin dejar el búfer demasiado corto.
    val player = remember(url) {
        val loadControl = androidx.media3.exoplayer.DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                12_000, // búfer mínimo
                50_000, // búfer máximo
                1_000,  // iniciar reproducción
                2_000   // reanudar después de un corte
            )
            .setBackBuffer(0, false)
            .build()

        ExoPlayer.Builder(context)
            .setLoadControl(loadControl)
            .build()
            .apply {
                setMediaItem(MediaItem.fromUri(url))
                prepare()
                playWhenReady = true
            }
    }
    var fullscreen by remember { mutableStateOf(true) }
    var controlsVisible by remember(url) { mutableStateOf(true) }
    var showSubtitleDialog by remember(url) { mutableStateOf(false) }
    var gestureLabel by remember(url) { mutableStateOf<String?>(null) }
    var gestureLevel by remember(url) { mutableStateOf(0f) }
    val gestureScope = rememberCoroutineScope()
    val gestureListener = remember(activity, player) {
        var downX = 0f
        var downY = 0f
        var startLevel = 0f
        var active = false
        var side = 0
        var screenHeight = 1f
        var maxVolume = 1
        val audio = context.getSystemService(android.content.Context.AUDIO_SERVICE) as AudioManager
        android.view.View.OnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x; downY = event.y; active = false
                    side = if (event.x < view.width / 2f) 0 else 1
                    screenHeight = view.height.coerceAtLeast(1).toFloat()
                    maxVolume = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                    startLevel = if (side == 0) {
                        val current = activity?.window?.attributes?.screenBrightness ?: -1f
                        if (current >= 0f) current else runCatching {
                            android.provider.Settings.System.getInt(context.contentResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS) / 255f
                        }.getOrDefault(0.5f)
                    } else audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVolume
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = event.y - downY
                    if (!active && kotlin.math.abs(dy) > 18f && kotlin.math.abs(dy) > kotlin.math.abs(event.x - downX) * 1.15f) active = true
                    if (active) {
                        val level = (startLevel - dy / screenHeight).coerceIn(0f, 1f)
                        if (side == 0) {
                            activity?.window?.let { window ->
                                val params = window.attributes
                                params.screenBrightness = level.coerceAtLeast(0.01f)
                                window.attributes = params
                            }
                            gestureLabel = "Brillo"
                        } else {
                            audio.setStreamVolume(AudioManager.STREAM_MUSIC, (level * maxVolume).toInt().coerceIn(0, maxVolume), 0)
                            gestureLabel = "Volumen"
                        }
                        gestureLevel = level
                        true
                    } else false
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (active) {
                        gestureScope.launch {
                            delay(850L)
                            gestureLabel = null
                        }
                        true
                    } else false
                }
                else -> active
            }
        }
    }
    DisposableEffect(activity) {
        val host = activity as? MainActivity
        host?.pipPlaybackActive = true
        onDispose { host?.pipPlaybackActive = false }
    }
    DisposableEffect(activity, player) {
        activity?.window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            activity?.window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            player.release()
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                (android.view.LayoutInflater.from(ctx)
                    .inflate(R.layout.player_view_texture, null, false) as PlayerView).apply {
                    this.player = player
                    keepScreenOn = true
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FILL
                    useController = true
                    setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { visibility: Int -> controlsVisible = visibility == View.VISIBLE })
                    setOnTouchListener(gestureListener)
                    showController()
                }
            },
            update = { view ->
                view.player = player
                view.keepScreenOn = true
                view.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FILL
                view.setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { visibility: Int -> controlsVisible = visibility == View.VISIBLE })
                view.setOnTouchListener(gestureListener)
            }
        )
        if (controlsVisible) PlayerBackButton(onBack = onBack)
        if (controlsVisible) {
            Row(Modifier.align(Alignment.TopEnd).padding(12.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                ViewerBadge(espectadores, compact = true)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    IconButton(onClick = {
                        activity?.let {
                            val params = PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build()
                            runCatching { it.enterPictureInPictureMode(params) }
                        }
                    }, modifier = Modifier.size(48.dp)) { Text("▣", color = Color.White, fontSize = 25.sp) }
                }
            }
            Column(Modifier.align(Alignment.BottomEnd).padding(end = 64.dp, bottom = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                IconButton(onClick = {
                    fullscreen = !fullscreen
                    if (fullscreen) controller?.hide(WindowInsetsCompat.Type.systemBars())
                    else controller?.show(WindowInsetsCompat.Type.systemBars())
                }, modifier = Modifier.size(48.dp)) {
                    Text(if (fullscreen) "⤡" else "⤢", color = Color.White, fontSize = 25.sp)
                }
                IconButton(onClick = { showSubtitleDialog = true }, modifier = Modifier.size(48.dp)) {
                    Text("CC", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        if (gestureLabel != null) {
            Surface(Modifier.align(Alignment.Center).padding(18.dp), color = Color(0xCC151515), shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.width(150.dp).padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (gestureLabel == "Brillo") "☀  Brillo" else "♫  Volumen", color = Color.White, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(progress = { gestureLevel }, modifier = Modifier.fillMaxWidth(), color = Crema, trackColor = Color.DarkGray)
                    Text("${(gestureLevel * 100).toInt()}%", color = Color.White, fontSize = 13.sp)
                }
            }
        }
        if (showSubtitleDialog) {
            val subtitleTracks = player.currentTracks.groups.flatMap { group ->
                if (group.type == C.TRACK_TYPE_TEXT) {
                    (0 until group.length).mapNotNull { index ->
                        val language = group.getTrackFormat(index).language?.lowercase().orEmpty()
                        val label = when {
                            language.startsWith("es") -> "Español"
                            language.startsWith("en") -> "Inglés"
                            language.startsWith("pt") -> "Portugués"
                            else -> null
                        }
                        if (label == null || !group.isTrackSupported(index)) null else Triple(label, group, index)
                    }
                } else emptyList()
            }.distinctBy { it.first }
            AlertDialog(onDismissRequest = { showSubtitleDialog = false },
                title = { Text("Subtítulos") },
                text = {
                    Column {
                        TextButton(onClick = {
                            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
                            showSubtitleDialog = false
                        }) { Text("Desactivar subtítulos") }
                        subtitleTracks.forEach { (label, group, index) ->
                            TextButton(onClick = {
                                player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                    .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, listOf(index)))
                                    .build()
                                showSubtitleDialog = false
                            }) { Text(label) }
                        }
                        if (subtitleTracks.isEmpty()) Text("Esta transmisión no ofrece subtítulos compatibles en español, inglés o portugués.")
                    }
                },
                confirmButton = { TextButton(onClick = { showSubtitleDialog = false }) { Text("Cerrar") } })
        }
    }
}

@Composable
private fun WebPlayerScreen(titulo: String, url: String, espectadores: Int, onBack: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val activity = context as? ComponentActivity
    val controller = remember(activity) {
        activity?.let { WindowInsetsControllerCompat(it.window, it.window.decorView) }
    }

    LaunchedEffect(activity) {
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
    }
    DisposableEffect(activity) {
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }
    BackHandler { onBack() }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                val container = android.widget.FrameLayout(ctx)
                val webView = android.webkit.WebView(ctx)
                container.addView(
                    webView,
                    android.widget.FrameLayout.LayoutParams(
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT
                    )
                )
                webView.apply {
                    setBackgroundColor(android.graphics.Color.BLACK)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    settings.javaScriptCanOpenWindowsAutomatically = false
                    // Mantiene target=_blank dentro de esta misma vista y no crea ventanas nuevas.
                    settings.setSupportMultipleWindows(false)
                    settings.loadsImagesAutomatically = true
                    settings.safeBrowsingEnabled = true

                    webViewClient = object : android.webkit.WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            view: android.webkit.WebView,
                            request: android.webkit.WebResourceRequest
                        ): Boolean {
                            val scheme = request.url.scheme?.lowercase()
                            // HTTP/HTTPS siguen dentro del mismo WebView; bloquea intent:, market:, etc.
                            return scheme != "http" && scheme != "https"
                        }

                        @Suppress("DEPRECATION")
                        override fun shouldOverrideUrlLoading(
                            view: android.webkit.WebView,
                            url: String
                        ): Boolean {
                            val scheme = android.net.Uri.parse(url).scheme?.lowercase()
                            return scheme != "http" && scheme != "https"
                        }
                    }
                    webChromeClient = object : android.webkit.WebChromeClient() {
                        private var customView: android.view.View? = null
                        private var customViewCallback: android.webkit.WebChromeClient.CustomViewCallback? = null

                        // Bloquea window.open(), anuncios emergentes y ventanas target=_blank.
                        override fun onCreateWindow(
                            view: android.webkit.WebView,
                            isDialog: Boolean,
                            isUserGesture: Boolean,
                            resultMsg: android.os.Message
                        ): Boolean = false

                        // Permite video HTML5 en pantalla completa sin abrir otra ventana.
                        override fun onShowCustomView(
                            view: android.view.View,
                            callback: android.webkit.WebChromeClient.CustomViewCallback
                        ) {
                            if (customView != null) {
                                callback.onCustomViewHidden()
                                return
                            }
                            customView = view
                            customViewCallback = callback
                            webView.visibility = android.view.View.GONE
                            container.addView(
                                view,
                                android.widget.FrameLayout.LayoutParams(
                                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                                    android.view.ViewGroup.LayoutParams.MATCH_PARENT
                                )
                            )
                        }

                        override fun onHideCustomView() {
                            customView?.let { container.removeView(it) }
                            customView = null
                            webView.visibility = android.view.View.VISIBLE
                            customViewCallback?.onCustomViewHidden()
                            customViewCallback = null
                        }

                        override fun onPermissionRequest(request: android.webkit.PermissionRequest) {
                            request.deny()
                        }
                    }
                    loadUrl(url)
                }
                container
            }
        )
        ViewerBadge(espectadores, Modifier.align(Alignment.TopCenter).padding(top = 14.dp))
        PlayerBackButton(onBack = onBack)
    }
}

@Composable
private fun ViewerCountForId(channelId: String) {
    var count by remember(channelId) { mutableStateOf(0) }
    LaunchedEffect(channelId) {
        while (isActive) {
            val latest = withContext(Dispatchers.IO) { ViewerCounter.fetchCount(channelId) }
            if (latest != null) count = latest
            delay(30_000L)
        }
    }
    ViewerBadge(count, compact = true)
}

@Composable
private fun ViewerBadge(count: Int, modifier: Modifier = Modifier, compact: Boolean = false) {
    Surface(modifier = modifier, color = Color(0xFFD71920), shape = RoundedCornerShape(22.dp)) {
        Row(Modifier.padding(horizontal = if (compact) 9.dp else 13.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Canvas(Modifier.size(if (compact) 16.dp else 19.dp)) {
                drawOval(color = Color.White,
                    topLeft = androidx.compose.ui.geometry.Offset(size.width * 0.08f, size.height * 0.22f),
                    size = androidx.compose.ui.geometry.Size(size.width * 0.84f, size.height * 0.56f),
                    style = Stroke(width = 1.8.dp.toPx()))
                drawCircle(Color.White, radius = size.minDimension * 0.14f)
            }
            Text(count.toString(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = if (compact) 12.sp else 15.sp)
            if (!compact) Text("viendo", color = Color.White, fontSize = 12.sp)
        }
    }
}

@Composable
private fun PlayerBackButton(onBack: () -> Unit) {
    Surface(
        modifier = Modifier.padding(12.dp).size(48.dp)
            .clickable { onBack() }
            .focusable(),
        shape = RoundedCornerShape(50),
        color = Color(0xCC111111),
        contentColor = Color.White
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text("‹", fontSize = 36.sp, lineHeight = 36.sp, fontWeight = FontWeight.Medium)
        }
    }
}
