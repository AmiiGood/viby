package com.sweetcode.viby.playback

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.sweetcode.viby.data.EtiquetasVoz
import com.sweetcode.viby.data.FonotecaJinx
import com.sweetcode.viby.data.FonotecaSeleccion
import com.sweetcode.viby.data.Historial
import com.sweetcode.viby.playback.GuionJinx.Companion.ACTUAN
import com.sweetcode.viby.playback.GuionJinx.Companion.DESCANSO_CANCION_MS
import com.sweetcode.viby.playback.GuionJinx.Companion.DESCANSO_GENERICO_MS
import com.sweetcode.viby.playback.GuionJinx.Companion.FRASES_SUELTAS
import com.sweetcode.viby.playback.GuionJinx.Companion.LIMITE_CHARLA
import com.sweetcode.viby.playback.GuionJinx.Companion.LIMITE_CORTA
import com.sweetcode.viby.playback.GuionJinx.Companion.MENCIONA_MOMENTO
import com.sweetcode.viby.playback.GuionJinx.Companion.MODELOS
import com.sweetcode.viby.playback.GuionJinx.Companion.MODELO_V3
import com.sweetcode.viby.playback.GuionJinx.Companion.MODELO_V4
import com.sweetcode.viby.playback.GuionJinx.Companion.SISTEMA
import com.sweetcode.viby.playback.GuionJinx.Companion.SISTEMA_SUELTAS
import com.sweetcode.viby.data.Franja
import com.sweetcode.viby.data.Jinx
import com.sweetcode.viby.data.TipoAudio
import com.sweetcode.viby.ia.ClaudeIA
import com.sweetcode.viby.ia.ClavesIA
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.time.LocalTime
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/** Una canción, tal como la conoce el servicio de audio: título y artista. */

/** El modelo de ElevenLabs con el que habló Jinx la última vez (null: aún no habla con ElevenLabs). */
object ModeloVoz {
    private val _usado = MutableStateFlow<String?>(null)
    val usado: StateFlow<String?> = _usado.asStateFlow()
    internal fun anotar(modelo: String) { _usado.value = modelo }
}

/**
 * Lo que dice Jinx y con qué voz.
 *
 * - **Qué dice**: con API key de Claude, una frase nueva cada vez sobre la canción
 *   que terminó y la que sigue. Sin ella (o si falla), frases propias que mezclan
 *   los mismos datos, para que el modo funcione sin configurar nada.
 * - **Con qué voz**: con ElevenLabs configurado, la voz que hiciste allí. Si no hay
 *   clave, se acabaron los créditos o falla la red, la voz del teléfono.
 */
class VozJinx(context: Context) {

    private val appContext = context.applicationContext
    private val dir = File(appContext.cacheDir, "jinx_voz").apply { mkdirs() }
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    private var tts: TextToSpeech? = null
    private var ttsListo: CompletableDeferred<Boolean>? = null

    /** Quién es Jinx y qué le pide a Claude (compartido con la app de escritorio). */
    private val libreto = GuionJinx { chismeDe(it) }

    // ------------------------------------------------------------------ guion

    // ------------------------------------------------------------ locuciones

    /** Lo que Jinx va a decir: el texto limpio (subtítulos) y su audio. */
    class Locucion(val texto: String, val archivo: File)

    /**
     * Jinx entre [anterior] y [siguiente], ya con voz. Usa la fonoteca cuando conviene:
     * con «ahorrar créditos», sin ElevenLabs o si ElevenLabs falla. Lo nuevo que sale de
     * ElevenLabs se guarda para la próxima vez.
     */
    suspend fun transicion(anterior: PistaJinx?, siguiente: PistaJinx, radio: Boolean): Locucion? =
        locucion(
            TipoAudio.PRESENTA, FonotecaSeleccion.clave(siguiente.titulo, siguiente.artista), radio,
            reusable = { FonotecaSeleccion.reusable(it, anterior?.titulo, anterior?.artista, siguiente.artista) },
        ) { frase(anterior, siguiente, radio) }

    /** Jinx a petición sobre lo que suena. */
    suspend fun ahora(actual: PistaJinx): Locucion? =
        locucion(TipoAudio.AHORA, FonotecaSeleccion.clave(actual.titulo, actual.artista), radio = false) {
            fraseAhora(actual)
        }

    /** La bienvenida de Radio Jinx encima de su primera canción. */
    suspend fun bienvenidaRadio(primera: PistaJinx): Locucion? =
        locucion(TipoAudio.INTRO, FonotecaSeleccion.clave(primera.titulo, primera.artista), radio = true) {
            introRadio(primera)
        }

    private suspend fun locucion(
        tipo: TipoAudio,
        clave: String,
        radio: Boolean,
        reusable: (String) -> Boolean = { true },
        guion: suspend () -> String,
    ): Locucion? {
        val franja = franjaAhora()
        val elevenListo = ClavesIA.hayEleven && !elevenEnPausa()
        val primeroGuardado = Jinx.ahorro.value || !elevenListo
        suspend fun guardado(): Locucion? {
            val (a, f) = FonotecaJinx.elegir(tipo, clave, franja, radio, DESCANSO_CANCION_MS)
                ?: FonotecaJinx.elegir(tipo.respaldo, null, franja, radio, DESCANSO_GENERICO_MS)
                ?: return null
            val limpio = EtiquetasVoz.quitar(a.guion)
            recordar(limpio)
            return Locucion(limpio, f)
        }
        if (primeroGuardado) guardado()?.let { return it }
        val texto = guion()
        if (elevenListo) {
            val archivo = elevenONull(texto)
            if (archivo != null) {
                if (reusable(texto)) {
                    // Si habla del momento del día, solo se reusa a esa hora.
                    val conMomento = MENCIONA_MOMENTO.containsMatchIn(texto)
                    FonotecaJinx.guardar(
                        archivo, texto, tipo, clave,
                        franja = if (conMomento) franja else null,
                        radio = radio && "radio jinx" in texto.lowercase(),
                    )
                }
                return Locucion(EtiquetasVoz.quitar(texto), archivo)
            }
            // ElevenLabs falló: mejor su voz guardada que la del teléfono.
            if (!primeroGuardado) guardado()?.let { return it }
        }
        val limpio = EtiquetasVoz.quitar(texto)
        return sistema(limpio)?.let { Locucion(limpio, it) }
    }

    /**
     * Graba frases sueltas (sin nombrar canciones) para la fonoteca: sirven entre
     * cualquier par de canciones, para Jinx a petición y para abrir Radio Jinx.
     * Devuelve cuántas se guardaron; [progreso] recibe (hechas, total).
     */
    suspend fun grabarFrasesSueltas(progreso: (Int, Int) -> Unit): Result<Int> = runCatching {
        if (!ClavesIA.hayEleven) error("Primero pon tu clave y tu voz de ElevenLabs.")
        reintentarEleven()
        val frases = (if (ClavesIA.hayClaude) runCatching { frasesSueltasDeClaude() }.getOrNull() else null)
            ?.takeIf { it.size >= 8 } ?: FRASES_SUELTAS
        frases.forEachIndexed { i, (tipo, guion) ->
            progreso(i, frases.size)
            val archivo = elevenOConError(guion)
            FonotecaJinx.guardar(archivo, guion, tipo, null, null, radio = tipo == TipoAudio.GEN_INTRO)
        }
        progreso(frases.size, frases.size)
        frases.size
    }

    private suspend fun frasesSueltasDeClaude(): List<Pair<TipoAudio, String>> =
        GuionJinx.leerFrasesSueltas(ClaudeIA.texto(SISTEMA_SUELTAS, GuionJinx.USUARIO_SUELTAS))


    /** La frase para el paso de [anterior] a [siguiente]. */
    suspend fun frase(anterior: PistaJinx?, siguiente: PistaJinx, radio: Boolean = false): String {
        val texto = if (ClavesIA.hayClaude) {
            runCatching { fraseDeClaude(anterior, siguiente, radio) }
                .onFailure { Jinx.avisar(it.message) }
                .getOrNull()
        } else null
        val final = texto?.takeIf { it.isNotBlank() }
            ?: (if (radio && Random.nextInt(3) == 0) libreto.fraseEnlatadaRadio(siguiente) else null)
            ?: libreto.fraseEnlatada(anterior, siguiente)
        recordar(final)
        return final
    }

    /** La bienvenida de Radio Jinx, encima de la primera canción. */
    suspend fun introRadio(primera: PistaJinx): String {
        val texto = if (ClavesIA.hayClaude) {
            runCatching { pedirAClaude(usuarioIntroRadio(primera), LIMITE_CHARLA) }
                .onFailure { Jinx.avisar(it.message) }
                .getOrNull()
        } else null
        val final = texto?.takeIf { it.isNotBlank() } ?: libreto.introEnlatada(primera)
        recordar(final)
        return final
    }

    private suspend fun usuarioIntroRadio(primera: PistaJinx): String =
        libreto.usuarioIntroRadio(primera, franjaAhora())



    /** Jinx a petición: el oyente la llamó mientras suena [actual]. */
    suspend fun fraseAhora(actual: PistaJinx): String {
        val texto = if (ClavesIA.hayClaude) {
            val charla = false
            runCatching { pedirAClaude(usuarioAhora(actual, charla), if (charla) LIMITE_CHARLA else LIMITE_CORTA) }
                .onFailure { Jinx.avisar(it.message) }
                .getOrNull()
        } else null
        val final = texto?.takeIf { it.isNotBlank() } ?: libreto.fraseEnlatadaAhora(actual)
        recordar(final)
        return final
    }

    /**
     * Jinx comenta tu resumen de escucha («Tu semana con Jinx»). Con Claude, algo
     * nuevo sobre tus datos; sin él, una frase armada con los mismos datos.
     */
    suspend fun comentarioResumen(r: com.sweetcode.viby.data.ResumenEscucha): String {
        val texto = if (ClavesIA.hayClaude) {
            runCatching { pedirAClaude(usuarioResumen(r)) }
                .onFailure { Jinx.avisar(it.message) }
                .getOrNull()
        } else null
        return texto?.takeIf { it.isNotBlank() } ?: comentarioEnlatado(r)
    }

    private fun usuarioResumen(r: com.sweetcode.viby.data.ResumenEscucha): String = buildString {
        val cuando = when (r.periodo) {
            com.sweetcode.viby.data.PeriodoResumen.SEMANA -> "los últimos 7 días"
            com.sweetcode.viby.data.PeriodoResumen.MES -> "los últimos 30 días"
            com.sweetcode.viby.data.PeriodoResumen.SIEMPRE -> "desde que lo usa"
        }
        append("Esta vez no presentas una canción: comentas el resumen de lo que escuchó el oyente en $cuando, ")
        append("como la amiga que lo conoce y lo molesta con cariño. Puedes usar hasta tres oraciones cortas ")
        append("(menos de 280 caracteres). Elige uno o dos datos jugosos, no los recites todos.\n")
        append("Minutos escuchados: ${r.minutos}. Canciones escuchadas: ${r.escuchas} (${r.cancionesDistintas} distintas).\n")
        r.topArtistas.firstOrNull()?.let { append("Artista número uno: ${it.nombre} (${it.ms / 60_000} min).\n") }
        if (r.topArtistas.size > 1) append("Le siguen: ${r.topArtistas.drop(1).joinToString { it.nombre }}.\n")
        r.topCanciones.firstOrNull()?.let { append("Canción más repetida: «${it.titulo}» de ${it.artista}, ${it.veces} veces.\n") }
        r.obsesion?.let { append("Obsesión: «${it.titulo}» sonó ${it.veces} veces en un solo día.\n") }
        r.momento?.let { append("Escucha más $it (sobre todo a las ${r.horaPico}:00).\n") }
        if (r.racha >= 2) append("Racha: ${r.racha} días seguidos con música.\n")
        append(libreto.recientesTexto())
    }

    private fun comentarioEnlatado(r: com.sweetcode.viby.data.ResumenEscucha): String {
        val artista = r.topArtistas.firstOrNull()?.nombre
        val cancion = r.topCanciones.firstOrNull()
        val opciones = buildList {
            if (artista != null) add("${r.minutos} minutos conmigo y ${artista} se llevó la corona. No me pongo celosa… bueno, tantito.")
            if (cancion != null && cancion.veces >= 3) add("«${cancion.titulo}» ${cancion.veces} veces. ¿Estás bien? ¿Quieres hablar de eso?")
            r.momento?.let { add("Eres de los que le suben al volumen $it. Anotado: ahí es cuando más me escuchas.") }
            if (r.racha >= 3) add("${r.racha} días seguidos sin soltarme. Esto ya es una relación, eh.")
            add("${r.escuchas} canciones y ni una sola queja mía. Bueno, casi ninguna.")
        }
        return opciones.random()
    }

    /** El veredicto de Jinx sobre tu año (Claude o, sin clave, una frase propia). */
    suspend fun veredictoWrapped(w: com.sweetcode.viby.data.WrappedAnual): String {
        val texto = if (ClavesIA.hayClaude) {
            runCatching { pedirAClaude(usuarioWrapped(w), limite = 480) }
                .onFailure { Jinx.avisar(it.message) }
                .getOrNull()
        } else null
        return texto?.takeIf { it.isNotBlank() } ?: veredictoEnlatado(w)
    }

    private fun usuarioWrapped(w: com.sweetcode.viby.data.WrappedAnual): String = buildString {
        append("Esta vez no presentas una canción: cierras el Wrapped del oyente, el resumen de su ${w.anio} contigo. ")
        append("Da tu veredicto del año como la amiga que lo conoce y lo molesta con cariño: ")
        append("hasta cuatro oraciones cortas (menos de 400 caracteres), con un remate que dé ganas de compartirlo. ")
        append("Usa dos o tres datos jugosos, no los recites todos. No sabes su género: háblale sin marcarlo.\n")
        w.desde?.let {
            if (it.monthValue > 1) append("Empezaste a apuntar lo que escucha el ${it.dayOfMonth}/${it.monthValue}, así que el año contigo es corto.\n")
        }
        append("Minutos: ${w.minutos}. Canciones: ${w.escuchas} (${w.cancionesDistintas} distintas, ${w.artistasDistintos} artistas).\n")
        w.topArtistas.firstOrNull()?.let { append("Artista del año: ${it.nombre} (${it.ms / 60_000} min).\n") }
        if (w.topArtistas.size > 1) append("Le siguen: ${w.topArtistas.drop(1).take(4).joinToString { it.nombre }}.\n")
        w.topCanciones.firstOrNull()?.let { append("Canción del año: «${it.titulo}» de ${it.artista}, ${it.veces} veces.\n") }
        w.obsesion?.let { append("Obsesión: «${it.titulo}» sonó ${it.veces} veces en un solo día.\n") }
        if (w.rachaMax >= 2) append("Racha más larga: ${w.rachaMax} días seguidos.\n")
        append("Personalidad de oyente: ${w.personalidad.titulo} (${w.personalidad.descripcion}).\n")
    }

    private fun veredictoEnlatado(w: com.sweetcode.viby.data.WrappedAnual): String {
        val artista = w.topArtistas.firstOrNull()?.nombre
        val cancion = w.topCanciones.firstOrNull()
        val opciones = buildList {
            if (artista != null) add("${w.minutos} minutos juntos y ${artista} se llevó tu ${w.anio}. Yo nomás puse la voz… y el corazón. El otro año te espero igual de ruidoso.")
            if (cancion != null && cancion.veces >= 5) add("«${cancion.titulo}» ${cancion.veces} veces este año. No te juzgo: yo también la tarareo ya. ${w.personalidad.titulo}, y a mucha honra.")
            if (w.rachaMax >= 5) add("${w.rachaMax} días seguidos sin soltarme. Eso ya no es costumbre, es compromiso. Feliz ${w.anio}, que el próximo suene más fuerte.")
            add("${w.personalidad.emoji} ${w.personalidad.titulo}: ${w.personalidad.descripcion.lowercase().removeSuffix(".")}. Y yo aquí, de testigo. ¡Qué año, eh!")
        }
        return opciones.random()
    }

    private fun recordar(frase: String) = libreto.recordar(frase)

    private suspend fun usuarioAhora(actual: PistaJinx, charla: Boolean): String =
        libreto.usuarioAhora(actual, charla, franjaAhora())


    private fun franjaAhora() = Franja.de(LocalTime.now().hour)

    /** Lo que Jinx sabe de cómo escuchas [p], sacado de tu historial. */
    private suspend fun chismeDe(p: PistaJinx): String? = withContext(Dispatchers.IO) {
        runCatching {
            val escuchas = Historial(appContext).leerTodo().map { EscuchaJinx(it.titulo, it.artista, it.inicio) }
            GuionJinx.chisme(p, escuchas, System.currentTimeMillis())
        }.getOrNull()
    }




    private suspend fun pedirAClaude(usuario: String, limite: Int = 320): String =
        GuionJinx.limpiar(ClaudeIA.texto(SISTEMA, usuario), limite)

    private suspend fun fraseDeClaude(anterior: PistaJinx?, siguiente: PistaJinx, radio: Boolean): String {
        val charla = GuionJinx.tocaCharla(radio)
        val usuario = libreto.usuarioEntre(anterior, siguiente, radio, charla, franjaAhora())
        return pedirAClaude(usuario, if (charla) LIMITE_CHARLA else LIMITE_CORTA)
    }


    // ------------------------------------------------------------------ voz

    /** Convierte [texto] en un archivo de audio. null si no hubo forma. */
    suspend fun sintetizar(texto: String): File? {
        if (ClavesIA.hayEleven && !elevenEnPausa()) elevenONull(texto)?.let { return it }
        return sistema(EtiquetasVoz.quitar(texto))
    }

    /** ElevenLabs, o null si falló (y entonces descansa un rato y avisa en Ajustes). */
    private suspend fun elevenONull(guion: String): File? {
        limpiarViejos()
        val r = runCatching { eleven(guion) }
        r.getOrNull()?.let {
            Jinx.avisar(null)
            return it
        }
        val e = r.exceptionOrNull()
        // Sin créditos o con la clave mal no tiene caso insistir en cada canción:
        // se descansa un rato (o hasta que cambies la clave/voz en Ajustes).
        pausarEleven(if (e is ErrorEleven) e.pausaMs else PAUSA_CORTA_MS)
        Jinx.avisar(e?.message ?: "ElevenLabs no respondió: Jinx usa su voz guardada o la del teléfono.")
        return null
    }

    /** ElevenLabs o una excepción con el motivo (para grabar frases sueltas). */
    private suspend fun elevenOConError(guion: String): File {
        limpiarViejos()
        return try {
            eleven(guion).also { Jinx.avisar(null) }
        } catch (e: Exception) {
            if (e is ErrorEleven) pausarEleven(e.pausaMs)
            throw IllegalStateException(e.message ?: "ElevenLabs no respondió.")
        }
    }

    /**
     * Pide la voz forzando español: con el modelo multilingüe ElevenLabs adivina el
     * idioma por el texto y, con títulos de canciones en inglés, a veces se iba al
     * inglés. Flash v2.5 deja fijar el idioma (y gasta la mitad de créditos). Si
     * ElevenLabs no acepta ese modelo o el idioma, se vuelve al multilingüe.
     */
    private suspend fun eleven(texto: String): File = withContext(Dispatchers.IO) {
        // Del más expresivo al más compatible: se queda con el primero que acepte la cuenta.
        var archivo: File? = null
        while (archivo == null) {
            val (modelo, idioma) = MODELOS[modeloActual.coerceAtMost(MODELOS.lastIndex)]
            val guion = GuionJinx.paraModelo(texto, modelo)
            try {
                archivo = elevenCon(guion, modelo, idioma)
                ModeloVoz.anotar(modelo)
            } catch (e: ErrorEleven) {
                if (!e.porModelo || modeloActual >= MODELOS.lastIndex) throw e
                modeloActual++
            }
        }
        archivo
    }

    private fun elevenCon(texto: String, modelo: String, idioma: String?): File {
        val voz = ClavesIA.vozEleven.value
        val cuerpo = JSONObject()
            .put("text", texto)
            .put("model_id", modelo)
            .apply { if (idioma != null) put("language_code", idioma) }
            .apply { if (modelo != MODELO_V4) put(
                "voice_settings",
                if (modelo == MODELO_V3) {
                    // v3 solo acepta tres estabilidades: 0 (creativa) es la que más actúa.
                    JSONObject()
                        .put("stability", 0.0)
                        .put("similarity_boost", 0.8)
                } else {
                    JSONObject()
                        .put("stability", 0.3)
                        .put("similarity_boost", 0.8)
                        .put("style", 0.7)
                        .put("use_speaker_boost", true)
                },
            ) }
        val req = Request.Builder()
            .url("https://api.elevenlabs.io/v1/text-to-speech/$voz?output_format=mp3_44100_128")
            .header("xi-api-key", ClavesIA.eleven.value)
            .header("Accept", "audio/mpeg")
            .post(cuerpo.toString().toRequestBody("application/json".toMediaType()))
            .build()
        return http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) {
                val crudo = r.body?.string().orEmpty()
                val detalle = crudo.lowercase()
                // ElevenLabs explica el motivo en detail.message (o detail como texto).
                val motivo = runCatching {
                    val d = JSONObject(crudo).opt("detail")
                    when (d) {
                        is JSONObject -> d.optString("message").ifBlank { d.optString("status") }
                        is String -> d
                        else -> ""
                    }
                }.getOrDefault("").take(160)
                throw when {
                    (r.code == 400 || r.code == 422 || r.code == 403 || r.code == 404) && "api_key" !in detalle &&
                        "quota" !in detalle && "credits" !in detalle &&
                        ("language" in detalle || "model" in detalle || "stability" in detalle) ->
                        ErrorEleven("ElevenLabs no aceptó el modelo $modelo.", 0, porModelo = true)
                    "quota" in detalle || "credits" in detalle -> ErrorEleven(
                        "Se acabaron tus créditos de ElevenLabs: Jinx usa la voz del teléfono hasta que se renueven.",
                        PAUSA_LARGA_MS,
                    )
                    r.code == 401 || "api_key" in detalle -> ErrorEleven(
                        "La clave de ElevenLabs no es válida (debe empezar con sk_): Jinx usa la voz del teléfono.",
                        PAUSA_LARGA_MS,
                    )
                    r.code == 404 || r.code == 400 && "voice" in detalle -> ErrorEleven(
                        "ElevenLabs no encontró esa voz (revisa el voice ID): Jinx usa la voz del teléfono.",
                        PAUSA_LARGA_MS,
                    )
                    else -> ErrorEleven(
                        "ElevenLabs falló (${r.code})" +
                            (if (motivo.isNotBlank()) ": $motivo" else "") +
                            ". Mientras, Jinx usa la voz del teléfono.",
                        PAUSA_CORTA_MS,
                    )
                }
            }
            val archivo = File(dir, "eleven_${System.currentTimeMillis()}.mp3")
            r.body?.byteStream()?.use { entrada -> archivo.outputStream().use { entrada.copyTo(it) } }
                ?: throw IllegalStateException("ElevenLabs no mandó audio.")
            archivo
        }
    }

    /** Voz del sistema (TextToSpeech) escrita a un archivo, para sonar igual que la otra. */
    private suspend fun sistema(texto: String): File? {
        val motor = motorTts() ?: return null
        val archivo = File(dir, "tts_${System.currentTimeMillis()}.wav")
        val id = "jinx_${Random.nextLong()}"
        val listo = CompletableDeferred<Boolean>()
        motor.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) { if (utteranceId == id) listo.complete(true) }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) { if (utteranceId == id) listo.complete(false) }
            override fun onError(utteranceId: String?, errorCode: Int) { if (utteranceId == id) listo.complete(false) }
        })
        val ok = withContext(Dispatchers.Main) {
            motor.synthesizeToFile(texto, Bundle(), archivo, id) == TextToSpeech.SUCCESS
        }
        if (!ok) return null
        val terminado = withTimeoutOrNull(20_000) { listo.await() } ?: false
        return archivo.takeIf { terminado && it.exists() && it.length() > 0 }
    }

    private suspend fun motorTts(): TextToSpeech? {
        tts?.let { motor -> return if (ttsListo?.await() == true) motor else null }
        val listo = CompletableDeferred<Boolean>()
        ttsListo = listo
        val motor = withContext(Dispatchers.Main) {
            TextToSpeech(appContext) { estado -> listo.complete(estado == TextToSpeech.SUCCESS) }
        }
        tts = motor
        if (withTimeoutOrNull(10_000) { listo.await() } != true) return null
        withContext(Dispatchers.Main) {
            val mx = Locale("es", "MX")
            if (motor.setLanguage(mx) < TextToSpeech.LANG_AVAILABLE) motor.setLanguage(Locale("es"))
            // Un poco más aguda y rápida: suena más a travesura que a navegador del coche.
            motor.setPitch(1.25f)
            motor.setSpeechRate(1.08f)
        }
        return motor
    }

    private fun limpiarViejos() {
        val archivos = dir.listFiles()?.sortedByDescending { it.lastModified() } ?: return
        archivos.drop(20).forEach { it.delete() }
    }

    /** Vuelve a intentar con ElevenLabs aunque haya fallado hace poco (botón Probar). */
    /** Quita la pausa tras un fallo y vuelve a probar desde el mejor modelo (p. ej. si mejoraste tu plan). */
    fun reintentarEleven() {
        pausa = null
        modeloActual = 0
    }

    fun liberar() {
        runCatching { tts?.shutdown() }
        tts = null
    }

    private class ErrorEleven(
        mensaje: String,
        val pausaMs: Long,
        val porModelo: Boolean = false,
    ) : Exception(mensaje)

    private fun firmaEleven() = ClavesIA.eleven.value + "|" + ClavesIA.vozEleven.value

    private fun elevenEnPausa(): Boolean {
        val p = pausa ?: return false
        return p.first == firmaEleven() && System.currentTimeMillis() < p.second
    }

    private fun pausarEleven(ms: Long) {
        pausa = firmaEleven() to System.currentTimeMillis() + ms
    }

    private companion object {
        /** Pausa de ElevenLabs tras un fallo: clave+voz → hasta cuándo. Del proceso. */
        @Volatile
        var pausa: Pair<String, Long>? = null

        /** El modelo de [MODELOS] que aceptó la cuenta (del proceso). */
        @Volatile
        var modeloActual = 0
        const val PAUSA_CORTA_MS = 5 * 60_000L
        const val PAUSA_LARGA_MS = 6 * 60 * 60_000L
    }
}
