package com.example.reproductor

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.URL

data class Evento(val clase: String, val titulo: String, val hora: String, val fecha: String, val canales: List<Canal>)
data class Canal(val nombre: String, val calidad: String, val url: String)

object EventRepository {
    // La agenda fechada es la única fuente de eventos de la APK.
    // No se mezclan eventos.js para evitar eventos antiguos sin fecha.
    private const val EVENTOS_FECHADOS_URL = "https://ecuatvhd.github.io/ecuatv/fechaseventos.json"
    private const val WEB_BASE = "https://ecuatvhd.github.io/"

    suspend fun cargar(): List<Evento> = withContext(Dispatchers.IO) {
        val source = URL(EVENTOS_FECHADOS_URL).openConnection().apply {
            connectTimeout = 15000
            readTimeout = 15000
            setRequestProperty("Cache-Control", "no-cache")
            setRequestProperty("User-Agent", "ECUATVHD-Android")
        }.getInputStream().bufferedReader(Charsets.UTF_8).use { it.readText() }

        // Admite un arreglo JSON directo o el formato const EVENTOS_DATA = [...];
        val start = source.indexOf('[')
        val end = source.lastIndexOf(']')
        require(start >= 0 && end > start) { "El archivo de eventos no contiene un arreglo válido" }
        val array = JSONArray(source.substring(start, end + 1))

        buildList {
            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)
                val fecha = item.optString("fecha", "")
                val hora = item.optString("hora", "")
                val canalesJson = item.optJSONArray("canales") ?: JSONArray()

                // Solo se aceptan eventos con fecha, hora y al menos un canal válido.
                if (!fecha.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) ||
                    !hora.matches(Regex("\\d{2}:\\d{2}"))) continue

                val canales = buildList {
                    for (j in 0 until canalesJson.length()) {
                        val canal = canalesJson.getJSONObject(j)
                        val url = canal.optString("url", "").trim()
                        if (url.isNotBlank()) {
                            add(Canal(
                                canal.optString("nombre", "Canal"),
                                canal.optString("calidad", ""),
                                url
                            ))
                        }
                    }
                }

                if (canales.isNotEmpty()) {
                    add(Evento(
                        clase = item.optString("clase", ""),
                        titulo = item.optString("titulo", "Evento"),
                        hora = hora,
                        fecha = fecha,
                        canales = canales
                    ))
                }
            }
        }.sortedWith(compareBy<Evento> { it.fecha }.thenBy { it.hora })
    }

    fun resolverUrl(path: String): String =
        if (path.startsWith("https://") || path.startsWith("http://")) path
        else java.net.URL(java.net.URL(WEB_BASE), path).toString()
}
