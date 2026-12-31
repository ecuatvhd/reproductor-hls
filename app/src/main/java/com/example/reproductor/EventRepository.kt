package com.example.reproductor

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.URL

data class Evento(val clase: String, val titulo: String, val hora: String, val canales: List<Canal>)
data class Canal(val nombre: String, val calidad: String, val url: String, val tipo: String = "", val contadorId: String = "")

object EventRepository {
    // La agenda vuelve a leerse directamente desde eventos.js, sin fechas_eventos.json.
    private const val EVENTOS_URL = "https://raw.githubusercontent.com/ecuatvhd/ecuatv/refs/heads/main/eventos.js"
    private const val WEB_BASE = "https://ecuatvhd.github.io/"

    suspend fun cargar(): List<Evento> = withContext(Dispatchers.IO) {
        val source = URL(EVENTOS_URL).openConnection().apply {
            connectTimeout = 15000
            readTimeout = 15000
            setRequestProperty("Cache-Control", "no-cache")
            setRequestProperty("Pragma", "no-cache")
            setRequestProperty("User-Agent", "ECUATVHD-Android")
        }.getInputStream().bufferedReader(Charsets.UTF_8).use { it.readText() }

        // eventos.js contiene: const EVENTOS_DATA = [ ... ];
        val start = source.indexOf('[')
        val end = source.lastIndexOf(']')
        require(start >= 0 && end > start) { "eventos.js no contiene un arreglo válido" }
        val array = JSONArray(source.substring(start, end + 1))

        val eventos = buildList {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val canalesJson = item.optJSONArray("canales") ?: JSONArray()
                val canales = buildList {
                    for (j in 0 until canalesJson.length()) {
                        val canal = canalesJson.optJSONObject(j) ?: continue
                        val url = canal.optString("url", "").trim()
                        if (url.isNotBlank()) add(
                            Canal(
                                nombre = canal.optString("nombre", "Canal").ifBlank { "Canal" },
                                calidad = canal.optString("calidad", ""),
                                url = url
                            )
                        )
                    }
                }
                if (canales.isNotEmpty()) add(
                    Evento(
                        clase = item.optString("clase", ""),
                        titulo = item.optString("titulo", "Evento"),
                        hora = item.optString("hora", ""),
                        canales = canales
                    )
                )
            }
        }

        // Mantiene exactamente el orden original definido en eventos.js.
        eventos
    }

    fun resolverUrl(path: String): String =
        if (path.startsWith("https://") || path.startsWith("http://")) path
        else URL(URL(WEB_BASE), path).toString()
}
