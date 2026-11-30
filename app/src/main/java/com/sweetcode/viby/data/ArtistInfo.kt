package com.sweetcode.viby.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Lo que se enseña del artista: su biografía y una imagen de fondo (fanart).
 * Cualquiera de las dos puede faltar; TheAudioDB no tiene a todos completos.
 */
data class InfoArtista(val bio: String?, val fondo: File?)

/**
 * Datos de artista (bio + fanart) de TheAudioDB, guardados en disco para verlos sin
 * conexión.
 *
 * A diferencia de la foto de la lista (que vive en la carpeta de la música), esto es
 * material auxiliar: va al almacenamiento privado de la app, en `artist_info/`
 * (`clave.txt` la bio, `clave.jpg` el fondo). Una vez descargado se lee de ahí
 * aunque no haya red, que es el sentido del modo offline: lo que ya consultaste
 * sigue estando.
 *
 * Solo se pide por internet si quien llama dice que puede ([puedeRed]); así se
 * respeta el ajuste "solo con WiFi" sin que esta clase sepa nada de red.
 */
class ArtistInfo(private val context: Context) {

    private val http by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    private val dir: File by lazy { File(context.filesDir, "artist_info").apply { mkdirs() } }

    /** En memoria, para no leer los ficheros en cada recomposición de la pantalla. */
    private val enMemoria = HashMap<String, InfoArtista>()

    /** Un candado por artista: dos recomposiciones no piden lo mismo a la vez. */
    private val enCurso = HashMap<String, Mutex>()

    /**
     * Devuelve bio + fondo del artista. Cuando hay caché en disco la devuelve sin
     * tocar la red, haya o no conexión. Sin red y sin caché devuelve todo en null
     * pero no lo memoriza, para reintentar cuando vuelva la conexión.
     *
     * @param clave identificador normalizado del artista (el mismo de la foto),
     *   que sirve de nombre de fichero estable aunque la etiqueta tenga barras.
     * @param puedeRed si ahora mismo se permite salir a internet (WiFi / ajuste).
     */
    suspend fun info(
        nombre: String,
        otrosNombres: List<String>,
        clave: String,
        puedeRed: Boolean,
    ): InfoArtista {
        synchronized(enMemoria) { enMemoria[clave]?.let { return it } }

        val suyo = synchronized(enCurso) { enCurso.getOrPut(clave) { Mutex() } }
        return suyo.withLock {
            synchronized(enMemoria) { enMemoria[clave]?.let { return@withLock it } }
            val info = withContext(Dispatchers.IO) {
                runCatching { resolver(nombre, otrosNombres, clave, puedeRed) }
                    .getOrDefault(InfoArtista(null, null))
            }
            // Solo se memoriza un resultado definitivo (vino de disco, o había red
            // para darlo por bueno). Si no había red ni caché, no se memoriza: al
            // volver la conexión se reintenta sin reiniciar la app.
            val resueltoDeFiar = puedeRed || info.bio != null || info.fondo != null
            if (resueltoDeFiar) synchronized(enMemoria) { enMemoria[clave] = info }
            info
        }
    }

    private fun resolver(
        nombre: String,
        otrosNombres: List<String>,
        clave: String,
        puedeRed: Boolean,
    ): InfoArtista {
        val txt = File(dir, "$clave.txt")
        val img = File(dir, "$clave.jpg")
        if (txt.exists()) {
            // Un `.txt` (aunque vacío) marca "ya se buscó": no se repregunta por un
            // artista que TheAudioDB no tiene.
            val bio = txt.readText().ifBlank { null }
            return InfoArtista(bio, img.takeIf { it.exists() && it.length() > 0 })
        }
        if (!puedeRed) return InfoArtista(null, null)

        val hallazgo = descargar(nombre, otrosNombres)
        // La bio se escribe siempre (aunque vacía) para no volver a pedirla cada vez.
        runCatching { txt.writeText(hallazgo.bio ?: "") }
        val fondo = hallazgo.fanartUrl?.let { url ->
            pedirBytes(url)?.let { bytes ->
                runCatching { img.writeBytes(bytes) }.map { img }.getOrNull()
            }
        }
        return InfoArtista(hallazgo.bio, fondo)
    }

    private class Hallazgo(val bio: String?, val fanartUrl: String?)

    /**
     * Pide bio y fondo a TheAudioDB. La bio prefiere español y cae al inglés. El
     * fondo prefiere fanart (apaisado, ideal de cabecera) y cae al thumb. Prueba
     * también los nombres unidos, igual que la foto.
     */
    private fun descargar(nombre: String, otrosNombres: List<String>): Hallazgo {
        for (candidato in listOf(nombre) + otrosNombres) {
            val url = "$BASE/search.php?s=${cod(candidato)}"
            val artistas = json(url)?.optJSONArray("artists") ?: continue
            if (artistas.length() == 0) continue
            val a = artistas.getJSONObject(0)
            val bio = texto(a, "strBiographyES") ?: texto(a, "strBiographyEN")
            val fanart = texto(a, "strArtistFanart")
                ?: texto(a, "strArtistThumb")
                ?: texto(a, "strArtistWideThumb")
            if (bio != null || fanart != null) return Hallazgo(bio?.trim(), fanart)
        }
        return Hallazgo(null, null)
    }

    /** Un campo de texto de la API, tratando "" y el literal "null" como ausente. */
    private fun texto(o: JSONObject, campo: String): String? =
        o.optString(campo).takeIf { it.isNotBlank() && it != "null" }

    private fun cod(s: String): String = URLEncoder.encode(s, "UTF-8")

    private fun json(url: String): JSONObject? = pedirBytes(url)?.let { bytes ->
        runCatching { JSONObject(String(bytes, Charsets.UTF_8)) }.getOrNull()
    }

    private fun pedirBytes(url: String): ByteArray? {
        val req = Request.Builder().url(url)
            .header("User-Agent", "Viby/1.8 (Android music player)")
            .build()
        return runCatching {
            http.newCall(req).execute().use { r ->
                if (!r.isSuccessful) null else r.body?.bytes()
            }
        }.getOrNull()
    }

    private companion object {
        /**
         * Clave pública gratuita de TheAudioDB ("123"). La "2" que figura en docs
         * viejas ya da 404. Si algún día se limita, aquí se pone una de Patreon.
         */
        private const val API_KEY = "123"
        private const val BASE = "https://www.theaudiodb.com/api/v1/json/$API_KEY"
    }
}
