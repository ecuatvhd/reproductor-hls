package com.example.reproductor

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.URL

data class Evento(val clase: String, val titulo: String, val hora: String, val canales: List<Canal>)
data class Canal(val nombre: String, val calidad: String, val url: String)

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

        buildList {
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

        // Ordena por hora de reloj, respetando el cambio de día de la agenda:
        // si la lista comienza por la tarde/noche (por ejemplo 19:00),
        // las horas 01:00 y 02:00 se colocan después de medianoche.
        fun minutos(hora: String): Int? {
            val partes = hora.trim().split(":")
            if (partes.size != 2) return null
            val h = partes[0].toIntOrNull() ?: return null
            val m = partes[1].toIntOrNull() ?: return null
            if (h !in 0..23 || m !in 0..59) return null
            return h * 60 + m
        }

        val primeraHora = firstNotNullOfOrNull { minutos(it.hora) } ?: 0
        sortedBy { evento ->
            val hora = minutos(evento.hora) ?: Int.MAX_VALUE
            if (hora < primeraHora) hora + 24 * 60 else hora
        }
    }

    fun resolverUrl(path: String): String =
        if (path.startsWith("https://") || path.startsWith("http://")) path
        else URL(URL(WEB_BASE), path).toString()
}
