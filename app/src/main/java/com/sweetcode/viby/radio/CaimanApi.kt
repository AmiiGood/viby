package com.sweetcode.viby.radio

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/** Una radio real de terceros dentro de una estación. La primera es la principal. */
data class RadioCaiman(
    val id: String,
    val nombre: String,
    val stream: String,
    val hls: Boolean,
    val codec: String,
    val bitrate: Int,
    /** 0–1: iguala el volumen de esta radio con el de la locución. */
    val ganancia: Float,
    val sitio: String?,
    val pais: String,
)

/** Una de las estaciones de Caimán FM, con su locutor y sus radios suplentes. */
data class EstacionCaiman(
    val slug: String,
    val nombre: String,
    val lema: String,
    val descripcion: String,
    val locutor: String,
    val portada: String?,
    /** [cerca del horizonte, cielo medio], en "#RRGGBB". */
    val colores: List<String>,
    val radios: List<RadioCaiman>,
)

/** Un audio de locución: anuncio, noticia, charla, jingle… */
data class ClipCaiman(
    val id: String,
    val url: String,
    val titulo: String,
    val tipo: String,
    /** ANUNCIO, NOTICIAS, ESPECIAL o AL AIRE. */
    val etiqueta: String,
)

/** Lo que ya se escuchó, para que el servidor no repita. Se manda tal cual volvió. */
data class MemoriaCaiman(
    val oidos: Map<String, Long> = emptyMap(),
    val ultimoTipo: String? = null,
)

data class RespuestaClips(
    val clips: List<ClipCaiman>,
    val memoria: MemoriaCaiman,
    /** Segundos de música hasta el siguiente corte; null en un `cambio`. */
    val proximoCorteSegundos: Int?,
)

/**
 * Cliente de la API v1 de Caimán FM (sin llave ni registro).
 *
 * El catálogo de estaciones solo cambia con cada deploy, así que se guarda en disco:
 * la pantalla abre al instante y la radio sigue sabiendo qué suena aunque el proceso
 * muera. La memoria de lo escuchado también se guarda, para no repetir anuncios.
 */
class CaimanApi(context: Context) {

    private val appContext = context.applicationContext
    private val cache = File(appContext.filesDir, "caiman_estaciones.json")
    private val prefs = appContext.getSharedPreferences("viby_caiman", Context.MODE_PRIVATE)

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    /** Estaciones guardadas en disco, sin salir a la red (vacío si nunca se bajaron). */
    fun estacionesGuardadas(): List<EstacionCaiman> =
        runCatching { parseEstaciones(cache.readText()) }.getOrDefault(emptyList())

    /** ¿El catálogo en disco es de hace poco? Si sí, no hace falta pedirlo otra vez. */
    fun cacheFresca(): Boolean =
        cache.exists() && System.currentTimeMillis() - cache.lastModified() < CACHE_MS

    /** Pide el catálogo al servidor y lo guarda. Lanza si no hay red. */
    suspend fun estaciones(): List<EstacionCaiman> = withContext(Dispatchers.IO) {
        val req = Request.Builder().url("$BASE/estaciones").build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) error("HTTP ${r.code}")
            val cuerpo = r.body?.string().orEmpty()
            val lista = parseEstaciones(cuerpo)
            if (lista.isNotEmpty()) runCatching { cache.writeText(cuerpo) }
            lista
        }
    }

    /**
     * Qué audios suenan ahora. [momento] es `entrada`, `corte` o `cambio`.
     * La memoria se lee y se guarda aquí mismo: quien llama no tiene que llevarla.
     */
    suspend fun clips(slug: String, momento: String, cambios: Int): RespuestaClips =
        withContext(Dispatchers.IO) {
            val memoria = memoria()
            val cuerpo = JSONObject()
                .put("momento", momento)
                .put("cambios", cambios)
                .put("oidos", JSONObject().apply { memoria.oidos.forEach { (k, v) -> put(k, v) } })
                .put("ultimoTipo", memoria.ultimoTipo ?: JSONObject.NULL)
            val req = Request.Builder()
                .url("$BASE/estaciones/$slug/clips")
                .post(cuerpo.toString().toRequestBody(JSON))
                .build()
            http.newCall(req).execute().use { r ->
                val texto = r.body?.string().orEmpty()
                if (!r.isSuccessful) error("HTTP ${r.code}: $texto")
                val o = JSONObject(texto)
                val clips = o.optJSONArray("clips").objetos().map {
                    ClipCaiman(
                        id = it.optString("id"),
                        url = it.optString("url"),
                        titulo = it.optString("titulo"),
                        tipo = it.optString("tipo"),
                        etiqueta = it.optString("etiqueta"),
                    )
                }.filter { it.url.isNotBlank() }
                val oidos = o.optJSONObject("oidos")?.let { j ->
                    j.keys().asSequence().associateWith { j.optLong(it) }
                } ?: emptyMap()
                val nueva = MemoriaCaiman(
                    oidos = oidos,
                    ultimoTipo = o.optString("ultimoTipo").takeIf { !o.isNull("ultimoTipo") && it.isNotBlank() },
                )
                guardarMemoria(nueva)
                RespuestaClips(
                    clips = clips,
                    memoria = nueva,
                    proximoCorteSegundos = if (o.isNull("proximoCorteSegundos")) null
                    else o.optInt("proximoCorteSegundos").takeIf { it > 0 },
                )
            }
        }

    private fun memoria(): MemoriaCaiman {
        val raw = prefs.getString(KEY_MEMORIA, null) ?: return MemoriaCaiman()
        return runCatching {
            val o = JSONObject(raw)
            val oidos = o.optJSONObject("oidos")?.let { j ->
                j.keys().asSequence().associateWith { j.optLong(it) }
            } ?: emptyMap()
            MemoriaCaiman(oidos, o.optString("ultimoTipo").takeIf { !o.isNull("ultimoTipo") && it.isNotBlank() })
        }.getOrDefault(MemoriaCaiman())
    }

    private fun guardarMemoria(m: MemoriaCaiman) {
        val o = JSONObject()
            .put("oidos", JSONObject().apply { m.oidos.forEach { (k, v) -> put(k, v) } })
            .put("ultimoTipo", m.ultimoTipo ?: JSONObject.NULL)
        prefs.edit().putString(KEY_MEMORIA, o.toString()).apply()
    }

    private fun parseEstaciones(texto: String): List<EstacionCaiman> {
        val raiz = JSONObject(texto)
        return raiz.optJSONArray("estaciones").objetos().mapNotNull { e ->
            val radios = e.optJSONArray("radios").objetos().mapNotNull { r ->
                val stream = r.optString("stream")
                if (stream.isBlank()) return@mapNotNull null
                RadioCaiman(
                    id = r.optString("id").ifBlank { stream },
                    nombre = r.optString("nombre"),
                    stream = stream,
                    hls = r.optBoolean("hls"),
                    codec = r.optString("codec"),
                    bitrate = r.optInt("bitrate"),
                    ganancia = r.optDouble("ganancia", 1.0).toFloat().coerceIn(0f, 1f),
                    sitio = r.optString("sitio").takeIf { it.isNotBlank() && !r.isNull("sitio") },
                    pais = r.optString("pais"),
                )
            }
            val slug = e.optString("slug")
            if (slug.isBlank() || radios.isEmpty()) return@mapNotNull null
            EstacionCaiman(
                slug = slug,
                nombre = e.optString("nombre"),
                lema = e.optString("lema"),
                descripcion = e.optString("descripcion"),
                locutor = e.optString("locutor"),
                portada = e.optString("portada").takeIf { it.isNotBlank() && !e.isNull("portada") },
                colores = e.optJSONArray("colores")?.let { a -> (0 until a.length()).map { a.optString(it) } }
                    ?: emptyList(),
                radios = radios,
            )
        }
    }

    private fun JSONArray?.objetos(): List<JSONObject> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

    companion object {
        private const val BASE = "https://caiman-fm.sweetcode.app/api/v1"
        private const val KEY_MEMORIA = "memoria"
        private const val CACHE_MS = 6L * 60 * 60 * 1000 // unas horas: solo cambia con deploy
        private val JSON = "application/json".toMediaType()

        /** mediaId de una radio de Caimán: `caiman:<slug>:<radioId>`. */
        fun mediaId(slug: String, radioId: String) = "$PREFIJO$slug:$radioId"

        /** (slug, radioId) de un mediaId de Caimán, o null si no lo es. */
        fun parseMediaId(mediaId: String?): Pair<String, String>? {
            if (mediaId == null || !mediaId.startsWith(PREFIJO)) return null
            val resto = mediaId.removePrefix(PREFIJO)
            val i = resto.indexOf(':')
            if (i <= 0) return null
            return resto.substring(0, i) to resto.substring(i + 1)
        }

        const val PREFIJO = "caiman:"
    }
}
