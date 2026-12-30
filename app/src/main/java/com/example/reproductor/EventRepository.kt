package com.example.reproductor

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL

data class Evento(val clase: String, val titulo: String, val hora: String, val fecha: String, val canales: List<Canal>)
data class Canal(val nombre: String, val calidad: String, val url: String)

object EventRepository {
    // La APK usa la agenda fechada y resuelve cada codigo contra el catalogo.
    // eventos.js permanece independiente y no se descarga ni se modifica.
    private const val EVENTOS_FECHADOS_URL = "https://ecuatvhd.github.io/ecuatv/fechaseventos.json"
    private const val CANALES_URL = "https://raw.githubusercontent.com/ecuatvhd/ecuatv/refs/heads/main/canales.json"
    private const val WEB_BASE = "https://ecuatvhd.github.io/"

    private fun descargar(url: String): String =
        URL(url).openConnection().apply {
            connectTimeout = 15000
            readTimeout = 15000
            setRequestProperty("Cache-Control", "no-cache")
            setRequestProperty("Pragma", "no-cache")
            setRequestProperty("User-Agent", "ECUATVHD-Android")
        }.getInputStream().bufferedReader(Charsets.UTF_8).use { it.readText() }

    suspend fun cargar(): List<Evento> = withContext(Dispatchers.IO) {
        // Ambos archivos se consultan de nuevo al actualizar la agenda.
        val source = descargar(EVENTOS_FECHADOS_URL)
        val catalogo = JSONObject(descargar(CANALES_URL))

        // Admite un arreglo JSON directo o el formato const EVENTOS_DATA = [...];
        val start = source.indexOf('[')
        val end = source.lastIndexOf(']')
        require(start >= 0 && end > start) { "El archivo de eventos no contiene un arreglo válido" }
        val array = JSONArray(source.substring(start, end + 1))

        buildList {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val fecha = item.optString("fecha", "")
                val hora = item.optString("hora", "")
                val canalesJson = item.optJSONArray("canales") ?: JSONArray()

                if (!fecha.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) ||
                    !hora.matches(Regex("\\d{2}:\\d{2}"))) continue

                val canales = buildList {
                    for (j in 0 until canalesJson.length()) {
                        val canal = canalesJson.optJSONObject(j) ?: continue
                        val codigo = canal.optString("codigo", "").trim()

                        // Nuevo formato: codigo identifica una clave de canales.json.
                        // Compatibilidad: se acepta url en eventos antiguos mientras se migra el generador.
                        val urlCatalogo = if (codigo.isNotBlank()) {
                            catalogo.optJSONObject(codigo)?.optString("src", "")?.trim().orEmpty()
                        } else ""
                        val urlAnterior = canal.optString("url", "").trim()
                        val url = urlCatalogo.ifBlank { urlAnterior }

                        if (url.isNotBlank()) {
                            add(Canal(
                                nombre = canal.optString("nombre", "Canal").ifBlank { "Canal" },
                                calidad = canal.optString("calidad", ""),
                                url = url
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
