package com.example.reproductor

import android.app.Activity
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONTokener
import kotlin.coroutines.resume

/**
 * Busca una URL HLS solicitada por la página PHP.
 * No interviene en enlaces .m3u8 directos ni altera los datos de eventos.
 */
object HlsScraper {
    fun decodePageUrl(input: String): String {
        val uri = runCatching { Uri.parse(input) }.getOrNull() ?: return input
        val encoded = uri.getQueryParameter("r") ?: return input
        val decoded = runCatching {
            val bytes = try {
                Base64.decode(encoded, Base64.URL_SAFE or Base64.NO_WRAP or Base64.DEFAULT)
            } catch (_: IllegalArgumentException) {
                Base64.decode(encoded, Base64.DEFAULT)
            }
            String(bytes, Charsets.UTF_8).trim()
        }.getOrNull() ?: return input

        return if (decoded.startsWith("https://", true) ||
            decoded.startsWith("http://", true)) decoded else input
    }

    private fun isHls(url: String): Boolean =
        runCatching {
            val path = Uri.parse(url).path.orEmpty()
            path.endsWith(".m3u8", ignoreCase = true)
        }.getOrDefault(false)

    suspend fun extract(context: android.content.Context, inputUrl: String): String? =
        withContext(Dispatchers.Main) {
            val targetUrl = decodePageUrl(inputUrl)
            if (isHls(targetUrl)) return@withContext targetUrl
            val activity = context as? Activity ?: return@withContext null

            suspendCancellableCoroutine { continuation ->
                val handler = Handler(Looper.getMainLooper())
                val webView = WebView(activity)
                var completed = false

                lateinit var timeout: Runnable
                lateinit var poll: Runnable

                fun finish(result: String?) {
                    if (completed) return
                    completed = true
                    handler.removeCallbacks(timeout)
                    handler.removeCallbacks(poll)
                    runCatching { webView.stopLoading() }
                    (webView.parent as? ViewGroup)?.removeView(webView)
                    runCatching { webView.destroy() }
                    if (continuation.isActive) continuation.resume(result)
                }

                fun inspectResources() {
                    if (completed) return
                    val script = """
                        (function() {
                          var entries = performance.getEntriesByType('resource');
                          for (var i = entries.length - 1; i >= 0; i--) {
                            var u = entries[i].name || '';
                            if (/\.m3u8(?:[?#]|$)/i.test(u)) return u;
                          }
                          var html = document.documentElement ? document.documentElement.innerHTML : '';
                          var m = html.match(/https?:\\?\\?/\\?\\?/[^"'\\s<>]+?\.m3u8[^"'\\s<>]*/i);
                          return m ? m[0].replace(/\\\\\//g, '/') : '';
                        })();
                    """.trimIndent()
                    webView.evaluateJavascript(script) { value ->
                        val found = runCatching { JSONTokener(value ?: "null").nextValue() as? String }
                            .getOrNull()
                        if (!found.isNullOrBlank() && isHls(found)) finish(found)
                        else if (!completed) handler.postDelayed(poll, 700)
                    }
                }

                poll = Runnable { inspectResources() }
                timeout = Runnable { finish(null) }

                webView.settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    loadsImagesAutomatically = false
                    javaScriptCanOpenWindowsAutomatically = false
                    setSupportMultipleWindows(false)
                    mediaPlaybackRequiresUserGesture = false
                }
                CookieManager.getInstance().setAcceptCookie(true)
                CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)

                webView.webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(
                        view: WebView,
                        request: WebResourceRequest
                    ): WebResourceResponse? {
                        val requested = request.url.toString()
                        if (isHls(requested)) handler.post { finish(requested) }
                        return null
                    }

                    @Suppress("DEPRECATION")
                    override fun shouldInterceptRequest(
                        view: WebView,
                        url: String
                    ): WebResourceResponse? {
                        if (isHls(url)) handler.post { finish(url) }
                        return null
                    }

                    override fun onPageFinished(view: WebView, url: String) {
                        inspectResources()
                    }
                }

                webView.webChromeClient = object : android.webkit.WebChromeClient() {
                    override fun onCreateWindow(
                        view: WebView,
                        isDialog: Boolean,
                        isUserGesture: Boolean,
                        resultMsg: android.os.Message
                    ): Boolean = false
                }

                webView.visibility = View.VISIBLE
                webView.alpha = 0f
                webView.translationX = -10000f
                activity.addContentView(
                    webView,
                    FrameLayout.LayoutParams(1, 1)
                )

                timeout = Runnable { finish(null) }
                handler.postDelayed(timeout, 22000)
                webView.loadUrl(targetUrl)

                continuation.invokeOnCancellation {
                    handler.post { finish(null) }
                }
            }
        }
}
