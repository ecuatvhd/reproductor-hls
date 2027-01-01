package com.example.reproductor

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Envía presencia y consulta el total de espectadores.
 * Los errores y límites del servicio nunca se propagan al reproductor.
 */
object ViewerCounter {
    private const val BASE_URL = "https://ecuatvhd-contador.hermixervdj94.workers.dev"

    fun send(sessionId: String, channelId: String, action: String) {
        runCatching {
            val connection = (URL("$BASE_URL/watch").openConnection() as HttpURLConnection).apply {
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
                connection.responseCode
            } finally {
                connection.disconnect()
            }
        }
    }

    fun fetchCount(channelId: String): Int? = runCatching {
        val encodedId = URLEncoder.encode(channelId, "UTF-8")
        val connection = (URL("$BASE_URL/count?channelId=$encodedId").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 3000
            readTimeout = 3000
            setRequestProperty("Cache-Control", "no-store")
        }
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) return@runCatching null
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            JSONObject(body).optInt("viewers", -1).takeIf { it >= 0 }
        } finally {
            connection.disconnect()
        }
    }.getOrNull()
}