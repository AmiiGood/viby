package com.sweetcode.viby.escritorio

import com.sweetcode.viby.data.AudioGuardado
import com.sweetcode.viby.data.EtiquetasVoz
import com.sweetcode.viby.data.FonotecaSeleccion
import com.sweetcode.viby.data.Franja
import com.sweetcode.viby.data.IndiceFonoteca
import com.sweetcode.viby.data.TipoAudio
import com.sweetcode.viby.playback.GuionJinx
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/** Un fallo de ElevenLabs con un mensaje para enseñar y cuánto descansar. */
class ErrorEleven(mensaje: String, val pausaMs: Long, val porModelo: Boolean = false) : Exception(mensaje)

/** La voz de Jinx con ElevenLabs: del modelo más expresivo al más compatible. */
class ElevenLabs(private val ajustes: Ajustes) {

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()
    private val dir = File(System.getProperty("java.io.tmpdir"), "jinx-voz").apply { mkdirs() }

    @Volatile private var modeloActual = 0
    @Volatile private var pausa: Pair<String, Long>? = null

    private val _modelo = MutableStateFlow<String?>(null)
    /** Con qué modelo habló la última vez (para enseñarlo en Ajustes). */
    val modelo: StateFlow<String?> = _modelo.asStateFlow()

    val configurada: Boolean get() = ajustes.claveEleven.valor.isNotBlank() && ajustes.vozEleven.valor.isNotBlank()

    private fun firma() = ajustes.claveEleven.valor + "|" + ajustes.vozEleven.valor
    fun enPausa(): Boolean = pausa?.let { it.first == firma() && System.currentTimeMillis() < it.second } ?: false
    fun reintentar() {
        pausa = null
        modeloActual = 0
    }

    /** El audio de [texto]; lanza [ErrorEleven] con un mensaje claro si falla. */
    suspend fun sintetizar(texto: String): File = withContext(Dispatchers.IO) {
        try {
            var archivo: File? = null
            while (archivo == null) {
                val (modelo, idioma) = GuionJinx.MODELOS[modeloActual.coerceAtMost(GuionJinx.MODELOS.lastIndex)]
                try {
                    archivo = pedir(GuionJinx.paraModelo(texto, modelo), modelo, idioma)
                    _modelo.value = modelo
                } catch (e: ErrorEleven) {
                    if (!e.porModelo || modeloActual >= GuionJinx.MODELOS.lastIndex) throw e
                    modeloActual++
                }
            }
            archivo
        } catch (e: ErrorEleven) {
            if (e.pausaMs > 0) pausa = firma() to System.currentTimeMillis() + e.pausaMs
            throw e
        } catch (e: java.io.IOException) {
            pausa = firma() to System.currentTimeMillis() + PAUSA_CORTA
            throw ErrorEleven("No se pudo hablar con ElevenLabs. Revisa tu conexión.", PAUSA_CORTA)
        }
    }

    private fun pedir(texto: String, modelo: String, idioma: String?): File {
        val cuerpo = JSONObject().put("text", texto).put("model_id", modelo)
        if (idioma != null) cuerpo.put("language_code", idioma)
        when (modelo) {
            GuionJinx.MODELO_V4 -> Unit // configuración de fábrica
            GuionJinx.MODELO_V3 -> cuerpo.put("voice_settings", JSONObject().put("stability", 0.0).put("similarity_boost", 0.8))
            else -> cuerpo.put(
                "voice_settings",
                JSONObject().put("stability", 0.3).put("similarity_boost", 0.8).put("style", 0.7).put("use_speaker_boost", true),
            )
        }
        val req = Request.Builder()
            .url("https://api.elevenlabs.io/v1/text-to-speech/${ajustes.vozEleven.valor}?output_format=mp3_44100_128")
            .header("xi-api-key", ajustes.claveEleven.valor)
            .header("Accept", "audio/mpeg")
            .post(cuerpo.toString().toRequestBody("application/json".toMediaType()))
            .build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) {
                val crudo = r.body?.string().orEmpty()
                val d = crudo.lowercase()
                throw when {
                    r.code in setOf(400, 403, 404, 422) && "api_key" !in d && "quota" !in d && "credits" !in d &&
                        ("language" in d || "model" in d || "stability" in d) ->
                        ErrorEleven("ElevenLabs no aceptó el modelo $modelo.", 0, porModelo = true)
                    "quota" in d || "credits" in d ->
                        ErrorEleven("Se acabaron tus créditos de ElevenLabs: Jinx usa su voz guardada.", PAUSA_LARGA)
                    r.code == 401 || "api_key" in d ->
                        ErrorEleven("La clave de ElevenLabs no es válida (empieza con sk_).", PAUSA_LARGA)
                    r.code == 404 || "voice" in d ->
                        ErrorEleven("ElevenLabs no encontró esa voz: revisa el Voice ID.", PAUSA_LARGA)
                    else -> ErrorEleven("ElevenLabs falló (${r.code}).", PAUSA_CORTA)
                }
            }
            val f = File(dir, "eleven_${System.currentTimeMillis()}_${Random.nextInt(1000)}.mp3")
            r.body!!.byteStream().use { entrada -> f.outputStream().use { entrada.copyTo(it) } }
            if (f.length() == 0L) throw ErrorEleven("ElevenLabs mandó un audio vacío.", PAUSA_CORTA)
            limpiarViejos()
            return f
        }
    }

    private fun limpiarViejos() {
        val limite = System.currentTimeMillis() - 60 * 60_000L
        dir.listFiles()?.filter { it.lastModified() < limite }?.forEach { it.delete() }
    }

    private companion object {
        const val PAUSA_CORTA = 5 * 60_000L
        const val PAUSA_LARGA = 6 * 60 * 60_000L
    }
}

/**
 * La voz de Windows, para cuando no hay ElevenLabs ni nada guardado. Escribe el
 * texto a un archivo y PowerShell lo lee de ahí (nunca se mete en el comando).
 */
object VozDeWindows {
    val disponible: Boolean = System.getProperty("os.name").lowercase().contains("win")

    suspend fun sintetizar(texto: String): File? = withContext(Dispatchers.IO) {
        if (!disponible) return@withContext null
        runCatching {
            val dir = File(System.getProperty("java.io.tmpdir"), "jinx-voz").apply { mkdirs() }
            val entrada = File(dir, "texto_${System.nanoTime()}.txt").apply { writeText(texto, Charsets.UTF_8) }
            val salida = File(dir, "windows_${System.nanoTime()}.wav")
            val script = "Add-Type -AssemblyName System.Speech;" +
                "\$s = New-Object System.Speech.Synthesis.SpeechSynthesizer;" +
                "\$v = \$s.GetInstalledVoices() | Where-Object { \$_.VoiceInfo.Culture.Name -like 'es*' } | Select-Object -First 1;" +
                "if (\$v) { \$s.SelectVoice(\$v.VoiceInfo.Name) };" +
                "\$s.SetOutputToWaveFile(\$env:JINX_SALIDA);" +
                "\$s.Speak([IO.File]::ReadAllText(\$env:JINX_TEXTO, [Text.Encoding]::UTF8));" +
                "\$s.Dispose()"
            val pb = ProcessBuilder("powershell", "-NoProfile", "-NonInteractive", "-Command", script)
            pb.environment()["JINX_TEXTO"] = entrada.path
            pb.environment()["JINX_SALIDA"] = salida.path
            val p = pb.redirectErrorStream(true).start()
            p.inputStream.readAllBytes()
            p.waitFor(30, TimeUnit.SECONDS)
            entrada.delete()
            salida.takeIf { it.exists() && it.length() > 0 }
        }.getOrNull()
    }
}

/**
 * La voz guardada de Jinx en la PC (%APPDATA%\Jinx\voz). Al arrancar trae lo que
 * grabó el teléfono en <tu música>\Jinx\voz, si sincronizas esa carpeta: así no
 * vuelves a pagar esos audios. La carpeta del teléfono solo se lee, nunca se toca.
 */
class FonotecaEscritorio(private val ajustes: Ajustes) {

    private val dir = File(Rutas.datos, "voz").apply { mkdirs() }
    private val indice = File(dir, "indice.json")
    private var audios: MutableList<AudioGuardado> = IndiceFonoteca.leer(indice.takeIf { it.exists() }?.readText()).toMutableList()

    private val _cuantos = MutableStateFlow(audios.size)
    val cuantos: StateFlow<Int> = _cuantos.asStateFlow()

    /** Trae lo nuevo que grabó el teléfono. Devuelve cuántos audios trajo. */
    @Synchronized
    fun traerDelTelefono(): Int {
        val carpeta = ajustes.carpeta.valor.takeIf { it.isNotBlank() } ?: return 0
        val voz = File(File(carpeta, Biblioteca.CARPETA_JINX), "voz")
        val idx = File(voz, "indice.json").takeIf { it.exists() } ?: return 0
        val delTelefono = IndiceFonoteca.leer(runCatching { idx.readText() }.getOrNull())
        val hay = audios.mapTo(HashSet()) { it.archivo }
        var traidos = 0
        for (a in delTelefono) {
            if (a.archivo in hay) continue
            val origen = File(voz, a.archivo).takeIf { it.exists() && it.length() > 0 } ?: continue
            runCatching { origen.copyTo(File(dir, a.archivo), overwrite = true) }.getOrNull() ?: continue
            audios += a.copy(usos = 0, ultimo = 0)
            traidos++
        }
        if (traidos > 0) guardarIndice()
        return traidos
    }

    @Synchronized
    fun elegir(tipo: TipoAudio, clave: String?, franja: Franja, radio: Boolean, descansoMs: Long): Pair<AudioGuardado, File>? {
        val ahora = System.currentTimeMillis()
        while (true) {
            val a = FonotecaSeleccion.elegir(audios, tipo, clave, franja, radio, ahora, descansoMs) ?: return null
            val f = File(dir, a.archivo)
            if (!f.exists() || f.length() == 0L) {
                audios.remove(a)
                continue
            }
            val usado = a.copy(usos = a.usos + 1, ultimo = ahora)
            audios[audios.indexOf(a)] = usado
            guardarIndice()
            return usado to f
        }
    }

    @Synchronized
    fun guardar(origen: File, guion: String, tipo: TipoAudio, clave: String?, franja: Franja?, radio: Boolean) {
        if (audios.any { it.guion == guion && it.clave == clave }) return
        val nombre = "jinx-pc-${System.currentTimeMillis()}-${Random.nextInt(1000, 9999)}.mp3"
        runCatching { origen.copyTo(File(dir, nombre), overwrite = true) }.getOrNull() ?: return
        audios += AudioGuardado(nombre, guion, tipo, clave, franja, radio, creado = System.currentTimeMillis())
        guardarIndice()
    }

    @Synchronized
    fun borrarTodo() {
        audios.clear()
        dir.listFiles()?.forEach { it.delete() }
        guardarIndice()
    }

    private fun guardarIndice() {
        runCatching { Rutas.escribir(indice, IndiceFonoteca.escribir(audios)) }
        _cuantos.value = audios.size
    }
}

/** Lo que Jinx va a decir: el texto limpio (subtítulos) y su audio. */
class Locucion(val texto: String, val archivo: File)

/** Avisos para enseñar en la app (ElevenLabs sin créditos, Claude sin clave, etc.). */
object Avisos {
    private val _ultimo = MutableStateFlow<String?>(null)
    val ultimo: StateFlow<String?> = _ultimo.asStateFlow()
    fun poner(m: String?) { if (!m.isNullOrBlank()) _ultimo.value = m }
    fun quitar() { _ultimo.value = null }
}

/** Saca las etiquetas de actuación para los subtítulos. */
fun limpio(texto: String) = EtiquetasVoz.quitar(texto)
