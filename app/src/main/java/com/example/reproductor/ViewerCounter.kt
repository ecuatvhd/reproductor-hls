package com.example.reproductor

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Envía presencia al contador sin credenciales privadas.
 * Los errores y límites del servicio nunca se propagan al reproductor.
 */
object ViewerCounter {
    private const val ENDPOINT = "https://ecuatvhd-contador.hermixervdj94.workers.dev/watch"

    fun send(sessionId: String, channelId: String, action: String) {
        runCatching {
            val connection = (URL(ENDPOINT).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 3000
                readTimeout = 3000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Cache-Control", "no-store")
            }
            try {
                val payload = JSONObject()
                    .put("sessionId", sessionId)
                    .put("channelId", channelId)
                    .put("action", action)
                    .toString()
                    .toByteArray(Charsets.UTF_8)
                connection.outputStream.use { it.write(payload) }
                // Leer el código fuerza el envío; la respuesta no interviene en la reproducción.
                connection.responseCode
            } finally {
                connection.disconnect()
            }
        }
    }
}
