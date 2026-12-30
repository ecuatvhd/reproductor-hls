package com.example.reproductor

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL

data class Evento(
    val clase: String,
    val titulo: String,
    val hora: String,
    val fecha: String,
    val canales: List<Canal>
)

data class Canal(
    val nombre: String,
    val calidad: String,
    val url: String
)

object EventRepository {
    private const val EVENTOS_URL =
        "https://raw.githubusercontent.com/ecuatvhd/ecuatv/main/eventos.js"
    private const val FECHAS_URL =
        "https://raw.githubusercontent.com/ecuatvhd/reproductor-hls/feature/ecuatvhd-app/fechas_eventos.json"
    private const val WEB_BASE = "https://ecuatvhd.github.io/"

    suspend fun cargar(): List<Evento> = withContext(Dispatchers.IO) {
        fun descargar(url: String): String =
            URL(url).openConnection().apply {
                connectTimeout = 15000
                readTimeout = 15000
                setRequestProperty("Cache-Control", "no-cache")
                setRequestProperty("User-Agent", "ECUATVHD-Android")
            }.getInputStream().bufferedReader(Charsets.UTF_8).use { it.readText() }

        val source = descargar(EVENTOS_URL)
        val start = source.indexOf('[')
        val end = source.lastIndexOf(']')
        require(start >= 0 && end > start) { "Formato de eventos.js no válido" }
        val array = JSONArray(source.substring(start, end + 1))

        val fechasPorTitulo = try {
            val fechasJson = JSONObject(descargar(FECHAS_URL)).optJSONArray("eventos") ?: JSONArray()
            buildMap {
                for (i in 0 until fechasJson.length()) {
                    val item = fechasJson.getJSONObject(i)
                    val titulo = item.optString("titulo", "").trim()
                    val fecha = item.optString("fecha", "").trim()
                    if (titulo.isNotBlank() && fecha.isNotBlank()) put(titulo, fecha)
                }
            }
        } catch (_: Exception) {
            emptyMap()
        }

        buildList {
            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)
                val titulo = item.optString("titulo", "Evento")
                val channelsJson = item.optJSONArray("canales") ?: JSONArray()
                val channels = buildList {
                    for (j in 0 until channelsJson.length()) {
                        val channel = channelsJson.getJSONObject(j)
                        add(
                            Canal(
                                nombre = channel.optString("nombre", "Canal"),
                                calidad = channel.optString("calidad", ""),
                                url = channel.optString("url", "")
                            )
                        )
                    }
                }.filter { it.url.isNotBlank() }
                add(
                    Evento(
                        clase = item.optString("clase", ""),
                        titulo = titulo,
                        hora = item.optString("hora", ""),
                        fecha = fechasPorTitulo[titulo] ?: "",
                        canales = channels
                    )
                )
            }
        }.filter { it.canales.isNotEmpty() }
    }

    fun resolverUrl(path: String): String =
        if (path.startsWith("https://") || path.startsWith("http://")) path
        else java.net.URL(java.net.URL(WEB_BASE), path).toString()
}
