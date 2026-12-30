package com.example.reproductor

import android.app.PictureInPictureParams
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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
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
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView

private val Fondo = Color(0xFF080808)

private val Crema = Color(0xFFE8D9B5)
private const val ADSTERRA_SMARTLINK = "https://budgetezy.org/4/cac9ae4158ca85c82b78d26418695883"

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
            if (!alarms.canScheduleExactAlarms()) {
                runCatching {
                    startActivity(android.content.Intent(
                        android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                        android.net.Uri.parse("package:$packageName")
                    ))
                }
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

@Composable
private fun EcuatvApp() {
    val context = LocalContext.current
    var eventos by remember { mutableStateOf<List<Evento>>(emptyList()) }
    var cargando by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var canalSeleccionado by remember { mutableStateOf<Canal?>(null) }
    var mostrarPublicidad by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    suspend fun cargarEventos() {
        cargando = true
        error = null
        try {
            eventos = EventRepository.cargar()
            EventNotificationScheduler.schedule(context, eventos)
            if (eventos.isEmpty()) error = "Todavía no hay eventos disponibles."
        } catch (e: Exception) {
            error = "No se pudieron cargar los eventos. Comprueba tu conexión e inténtalo otra vez."
        } finally {
            cargando = false
        }
    }

    LaunchedEffect(Unit) {
        val prefs = context.getSharedPreferences("ecu_atvhd_ads", android.content.Context.MODE_PRIVATE)
        val today = LocalDate.now().toString()
        val savedDay = prefs.getString("day", null)
        val shown = if (savedDay == today) prefs.getInt("shown", 0) else 0
        if (savedDay != today) {
            prefs.edit().putString("day", today).putInt("shown", 0).apply()
        }
        if (shown < 2) {
            prefs.edit().putString("day", today).putInt("shown", shown + 1).apply()
            mostrarPublicidad = true
        } else {
            cargarEventos()
        }
    }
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
        if (mostrarPublicidad) {
            StartupAdScreen(
                onFinished = {
                    mostrarPublicidad = false
                    scope.launch { cargarEventos() }
                }
            )
        } else if (canalSeleccionado != null) {
            val canal = canalSeleccionado!!
            val url = EventRepository.resolverUrl(canal.url)
            if (url.substringBefore("?").endsWith(".m3u8", ignoreCase = true)) {
                // Los HLS directos continúan usando exactamente el flujo actual de ExoPlayer.
                HlsScreen(titulo = canal.nombre, url = url, onBack = { canalSeleccionado = null })
            } else {
                ScraperPlayerScreen(
                    titulo = canal.nombre,
                    url = url,
                    onBack = { canalSeleccionado = null }
                )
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
                        items(eventos) { evento ->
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
                                            Text(EventTime.localTime(evento.hora), color = Crema, fontWeight = FontWeight.Bold)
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


@Composable
private fun StartupAdScreen(onFinished: () -> Unit) {
    var started by remember { mutableStateOf(false) }
    var secondsLeft by remember { mutableIntStateOf(15) }
    var adWebView by remember { mutableStateOf<android.webkit.WebView?>(null) }

    LaunchedEffect(started) {
        if (started) {
            for (remaining in 15 downTo 1) {
                secondsLeft = remaining
                delay(1_000)
            }
            onFinished()
        }
    }

    DisposableEffect(adWebView) {
        onDispose {
            adWebView?.stopLoading()
            adWebView?.destroy()
        }
    }

    MaterialTheme(colorScheme = darkColorScheme(
        background = Color.Black,
        surface = Color(0xFF171717),
        primary = Crema,
        onBackground = Color.White,
        onSurface = Color.White
    )) {
        if (started) {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        android.webkit.WebView(ctx).also { web ->
                            adWebView = web
                            web.setBackgroundColor(android.graphics.Color.BLACK)
                            web.settings.javaScriptEnabled = true
                            web.settings.domStorageEnabled = true
                            web.settings.javaScriptCanOpenWindowsAutomatically = false
                            web.settings.setSupportMultipleWindows(false)
                            web.settings.safeBrowsingEnabled = true
                            web.webViewClient = object : android.webkit.WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: android.webkit.WebView,
                                    request: android.webkit.WebResourceRequest
                                ): Boolean {
                                    val scheme = request.url.scheme?.lowercase()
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
                            web.webChromeClient = object : android.webkit.WebChromeClient() {
                                override fun onCreateWindow(
                                    view: android.webkit.WebView,
                                    isDialog: Boolean,
                                    isUserGesture: Boolean,
                                    resultMsg: android.os.Message
                                ): Boolean = false
                            }
                            web.loadUrl(ADSTERRA_SMARTLINK)
                        }
                    }
                )
                Surface(
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 16.dp),
                    color = Color(0xDD111111),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Text(
                        "Publicidad · continúa en ${secondsLeft}s",
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize().background(Color.Black).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("ECUA", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
                    Text("TV", color = Color(0xFFFFD600), fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
                    Text("HD", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
                }
                Spacer(Modifier.height(20.dp))
                Text("Publicidad", color = Crema, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                Text(
                    "Toca para abrir el anuncio. Después de 15 segundos entrarás a la agenda.",
                    color = Color.White,
                    fontSize = 14.sp
                )
                Spacer(Modifier.height(22.dp))
                Button(onClick = { started = true }) {
                    Text("Ver publicidad y continuar")
                }
                TextButton(onClick = onFinished) {
                    Text("Continuar sin publicidad", color = Color.LightGray)
                }
            }
        }
    }
}


@Composable
private fun ScraperPlayerScreen(titulo: String, url: String, onBack: () -> Unit) {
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
            onBack = onBack
        )
        terminado -> WebPlayerScreen(
            titulo = titulo,
            url = HlsScraper.decodePageUrl(url),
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
private fun HlsScreen(titulo: String, url: String, onBack: () -> Unit) {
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
                    showController()
                }
            },
            update = { view ->
                view.player = player
                view.keepScreenOn = true
                view.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FILL
                view.setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { visibility: Int -> controlsVisible = visibility == View.VISIBLE })
            }
        )
        if (controlsVisible) PlayerBackButton(onBack = onBack)
        if (controlsVisible && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            IconButton(
                onClick = {
                    activity?.let {
                        val params = PictureInPictureParams.Builder()
                            .setAspectRatio(Rational(16, 9))
                            .build()
                        runCatching { it.enterPictureInPictureMode(params) }
                    }
                },
                modifier = Modifier.align(Alignment.TopEnd).padding(12.dp).size(48.dp)
            ) {
                Text("▣", color = Color.White, fontSize = 25.sp)
            }
        }
        if (controlsVisible) IconButton(
            onClick = {
                fullscreen = !fullscreen
                if (fullscreen) controller?.hide(WindowInsetsCompat.Type.systemBars())
                else controller?.show(WindowInsetsCompat.Type.systemBars())
            },
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp).size(48.dp)
        ) {
            Text(
                text = if (fullscreen) "⤡" else "⤢",
                color = Color.White,
                fontSize = 25.sp
            )
        }
    }
}

@Composable
private fun WebPlayerScreen(titulo: String, url: String, onBack: () -> Unit) {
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
        PlayerBackButton(onBack = onBack)
    }
}

@Composable
private fun PlayerBackButton(onBack: () -> Unit) {
    Surface(
        modifier = Modifier.padding(12.dp).size(44.dp).clickable { onBack() },
        shape = RoundedCornerShape(50),
        color = Color(0xCC111111),
        contentColor = Color.White
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text("‹", fontSize = 36.sp, lineHeight = 36.sp, fontWeight = FontWeight.Medium)
        }
    }
}
