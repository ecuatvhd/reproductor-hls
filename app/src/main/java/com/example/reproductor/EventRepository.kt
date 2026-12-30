package com.example.reproductor

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL

data class Evento(val clase: String, val titulo: String, val hora: String, val fecha: String, val canales: List<Canal>)
data class Canal(val nombre: String, val calidad: String, val url: String)

object EventRepository {
    private const val EVENTOS_URL = "https://raw.githubusercontent.com/ecuatvhd/ecuatv/main/eventos.js"
    // Este archivo contiene los eventos nuevos COMPLETOS, incluida su fecha y hora.
    private const val EVENTOS_FECHADOS_URL = "https://ecuatvhd.github.io/ecuatv/fechaseventos.json"
    private const val WEB_BASE = "https://ecuatvhd.github.io/"

    suspend fun cargar(): List<Evento> = withContext(Dispatchers.IO) {
        fun descargar(url: String): String = URL(url).openConnection().apply {
            connectTimeout = 15000
            readTimeout = 15000
            setRequestProperty("Cache-Control", "no-cache")
            setRequestProperty("User-Agent", "ECUATVHD-Android")
        }.getInputStream().bufferedReader(Charsets.UTF_8).use { it.readText() }

        // Admite tanto const EVENTOS_DATA = [...] como un array JSON directo.
        fun leerArray(source: String): JSONArray {
            val start = source.indexOf('[')
            val end = source.lastIndexOf(']')
            require(start >= 0 && end > start) { "Formato de eventos no válido" }
            return JSONArray(source.substring(start, end + 1))
        }

        fun convertir(array: JSONArray): List<Evento> = buildList {
            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)
                val canalesJson = item.optJSONArray("canales") ?: JSONArray()
                val canales = buildList {
                    for (j in 0 until canalesJson.length()) {
                        val canal = canalesJson.getJSONObject(j)
                        val url = canal.optString("url", "")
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
                        hora = item.optString("hora", ""),
                        fecha = item.optString("fecha", ""),
                        canales = canales
                    ))
                }
            }
        }

        // Los eventos originales se conservan y se cargan desde eventos.js.
        val originales = convertir(leerArray(descargar(EVENTOS_URL)))

        // Los eventos nuevos y sus fechas vienen juntos desde fechaseventos.json.
        // Si este archivo no está disponible, la agenda original sigue funcionando.
        val nuevos = try {
            convertir(leerArray(descargar(EVENTOS_FECHADOS_URL)))
        } catch (_: Exception) {
            emptyList()
        }

        originales + nuevos
    }

    fun resolverUrl(path: String): String =
        if (path.startsWith("https://") || path.startsWith("http://")) path
        else java.net.URL(java.net.URL(WEB_BASE), path).toString()
}
