package com.example.reproductor

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URL

object ChannelRepository {
    private const val DEPORTES_URL = "https://ecuatvhd.github.io/ecuatv/deportes.json"
    private const val TV_URL = "https://ecuatvhd.github.io/ecuatv/tv.json"

    suspend fun cargarDeportes(): List<Canal> = cargar(DEPORTES_URL, "php")
    suspend fun cargarTv(): List<Canal> = cargar(TV_URL, "web")

    private suspend fun cargar(url: String, tipoPorDefecto: String): List<Canal> =
        withContext(Dispatchers.IO) {
            val body = URL(url).openConnection().apply {
                connectTimeout = 15000
                readTimeout = 20000
                setRequestProperty("Cache-Control", "no-cache")
                setRequestProperty("Pragma", "no-cache")
                setRequestProperty("User-Agent", "ECUATVHD-Android")
            }.getInputStream().bufferedReader(Charsets.UTF_8).use { it.readText() }
            val array = JSONObject(body).optJSONArray("canales") ?: return@withContext emptyList()
            buildList {
                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    val nombre = item.optString("nombre", "Canal").trim()
                    val urlCanal = item.optString("url", "").trim()
                    if (nombre.isNotBlank() && (urlCanal.startsWith("https://", ignoreCase = true) || urlCanal.startsWith("http://", ignoreCase = true))) {
                        add(Canal(nombre, item.optString("calidad", ""), urlCanal,
                            item.optString("tipo", tipoPorDefecto)))
                    }
                }
            }
        }
}
