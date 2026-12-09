package com.sweetcode.viby.playback

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.sweetcode.viby.data.EtiquetasVoz
import com.sweetcode.viby.data.FonotecaJinx
import com.sweetcode.viby.data.FonotecaSeleccion
import com.sweetcode.viby.data.Franja
import com.sweetcode.viby.data.Jinx
import com.sweetcode.viby.data.TipoAudio
import com.sweetcode.viby.ia.ClaudeIA
import com.sweetcode.viby.ia.ClavesIA
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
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
data class PistaJinx(val titulo: String, val artista: String)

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

    /** Últimas frases dichas, para pedirle a Claude que no se repita. */
    private val recientes = ArrayDeque<String>()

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

    private suspend fun frasesSueltasDeClaude(): List<Pair<TipoAudio, String>> {
        val usuario = buildString {
            append("Vas a grabar frases sueltas para tu archivo de audio: se reproducen muchas veces y en cualquier ")
            append("momento, así que NO menciones ninguna canción, artista, hora ni día. Que suenen a ti: traviesa, ")
            append("caótica y cariñosa con el oyente. Cada una de una o dos oraciones, menos de 160 caracteres.\n")
            append("Escribe exactamente 20 líneas, cada una empezando con su tipo y dos puntos:\n")
            append("- 10 con ENTRE: para decir entre dos canciones, encima del inicio de la que sigue (retos, chistes, súbele).\n")
            append("- 5 con AHORA: cuando el oyente te llama a mitad de una canción.\n")
            append("- 5 con INTRO: abres Radio Jinx, la estación que armas con su música (di el nombre de la estación).\n")
            append(ACTUACION).append('\n')
            append("Solo las 20 líneas, sin numerarlas.")
        }
        val respuesta = ClaudeIA.texto(SISTEMA_SUELTAS, usuario)
        return respuesta.lineSequence().mapNotNull { linea ->
            val l = linea.trim().trimStart('-', '•', ' ')
            val tipo = when {
                l.startsWith("ENTRE:", true) -> TipoAudio.GEN_ENTRE
                l.startsWith("AHORA:", true) -> TipoAudio.GEN_AHORA
                l.startsWith("INTRO:", true) -> TipoAudio.GEN_INTRO
                else -> return@mapNotNull null
            }
            val texto = l.substringAfter(':').trim().trim('"', '«', '»').take(200)
            if (texto.isBlank()) null else tipo to texto
        }.toList()
    }


    /** La frase para el paso de [anterior] a [siguiente]. */
    suspend fun frase(anterior: PistaJinx?, siguiente: PistaJinx, radio: Boolean = false): String {
        val texto = if (ClavesIA.hayClaude) {
            runCatching { fraseDeClaude(anterior, siguiente, radio) }
                .onFailure { Jinx.avisar(it.message) }
                .getOrNull()
        } else null
        val final = texto?.takeIf { it.isNotBlank() }
            ?: (if (radio && Random.nextInt(3) == 0) fraseEnlatadaRadio(siguiente) else null)
            ?: fraseEnlatada(anterior, siguiente)
        recordar(final)
        return final
    }

    /** La bienvenida de Radio Jinx, encima de la primera canción. */
    suspend fun introRadio(primera: PistaJinx): String {
        val texto = if (ClavesIA.hayClaude) {
            runCatching { pedirAClaude(usuarioIntroRadio(primera)) }
                .onFailure { Jinx.avisar(it.message) }
                .getOrNull()
        } else null
        val final = texto?.takeIf { it.isNotBlank() } ?: introEnlatada(primera)
        recordar(final)
        return final
    }

    private fun usuarioIntroRadio(primera: PistaJinx): String = buildString {
        append("Arranca Radio Jinx, la estación que tú conduces con la música del propio oyente: ")
        append("tú eliges qué suena según lo que más escucha, la hora y lo que se salta. ")
        append("Da la bienvenida al aire como locutora que abre su programa, con energía, y presenta la primera canción.\n")
        append("Primera canción: «${primera.titulo}» de ${primera.artista}.\n")
        agregarMomentoYActuacion()
        agregarRecientes()
    }

    private fun introEnlatada(primera: PistaJinx): String {
        val s = "«${primera.titulo}» de ${primera.artista}"
        val saludo = when (LocalTime.now().hour) {
            in 5..11 -> "Buenos días"
            in 12..18 -> "Buenas tardes"
            else -> "Buenas noches"
        }
        return listOf(
            "$saludo y bienvenidos a Radio Jinx, la única estación que sabe lo que te gusta. Arrancamos con $s.",
            "¡Estás escuchando Radio Jinx! Yo elijo, tú disfrutas, y nadie se queja. Para empezar: $s.",
            "Radio Jinx, al aire. Tu música, mis reglas. Abrimos con $s.",
        ).random()
    }

    private fun fraseEnlatadaRadio(siguiente: PistaJinx): String {
        val s = "«${siguiente.titulo}» de ${siguiente.artista}"
        return listOf(
            "Sigues en Radio Jinx, donde la música es tuya y el micrófono es mío. Ahora: $s.",
            "Radio Jinx no descansa. Ahí te va $s.",
            "Esto es Radio Jinx y esto que viene es $s. De nada.",
        ).random()
    }

    /** Jinx a petición: el oyente la llamó mientras suena [actual]. */
    suspend fun fraseAhora(actual: PistaJinx): String {
        val texto = if (ClavesIA.hayClaude) {
            runCatching { pedirAClaude(usuarioAhora(actual)) }
                .onFailure { Jinx.avisar(it.message) }
                .getOrNull()
        } else null
        val final = texto?.takeIf { it.isNotBlank() } ?: fraseEnlatadaAhora(actual)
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
        append("como locutora que lo conoce y lo molesta con cariño. Puedes usar hasta tres oraciones cortas ")
        append("(menos de 280 caracteres). Elige uno o dos datos jugosos, no los recites todos.\n")
        append("Minutos escuchados: ${r.minutos}. Canciones escuchadas: ${r.escuchas} (${r.cancionesDistintas} distintas).\n")
        r.topArtistas.firstOrNull()?.let { append("Artista número uno: ${it.nombre} (${it.ms / 60_000} min).\n") }
        if (r.topArtistas.size > 1) append("Le siguen: ${r.topArtistas.drop(1).joinToString { it.nombre }}.\n")
        r.topCanciones.firstOrNull()?.let { append("Canción más repetida: «${it.titulo}» de ${it.artista}, ${it.veces} veces.\n") }
        r.obsesion?.let { append("Obsesión: «${it.titulo}» sonó ${it.veces} veces en un solo día.\n") }
        r.momento?.let { append("Escucha más $it (sobre todo a las ${r.horaPico}:00).\n") }
        if (r.racha >= 2) append("Racha: ${r.racha} días seguidos con música.\n")
        agregarRecientes()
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
        append("Da tu veredicto del año como locutora que lo conoce y lo molesta con cariño: ")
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

    private fun recordar(frase: String) {
        recientes.addLast(frase)
        while (recientes.size > 6) recientes.removeFirst()
    }

    private fun usuarioAhora(actual: PistaJinx): String = buildString {
        append("El oyente tocó dos veces tu botón: quiere que hables YA, a mitad de canción.\n")
        append("Está sonando: «${actual.titulo}» de ${actual.artista}.\n")
        append("Comenta esta canción o al artista (no presentes otra), como si te metieras al aire de sorpresa.\n")
        agregarMomentoYActuacion()
        agregarRecientes()
    }

    private fun StringBuilder.agregarRecientes() {
        if (recientes.isNotEmpty()) {
            append("Lo que ya dijiste hace poco (no lo repitas ni empieces igual):\n")
            recientes.forEach { append("- ").append(it).append('\n') }
        }
    }

    private fun franjaAhora() = Franja.de(LocalTime.now().hour)

    /**
     * El momento del día (no la hora exacta: la frase se guarda y se reusa otro día) y
     * cómo actuarla con las etiquetas de ElevenLabs v3.
     */
    private fun StringBuilder.agregarMomentoYActuacion() {
        val momento = when (franjaAhora()) {
            Franja.MADRUGADA -> "de madrugada"
            Franja.MANANA -> "de mañana"
            Franja.TARDE -> "de tarde"
            Franja.NOCHE -> "de noche"
        }
        append("Es $momento para el oyente (no digas la hora exacta).\n")
        append(ACTUACION).append('\n')
    }

    private fun fraseEnlatadaAhora(actual: PistaJinx): String {
        val s = "«${actual.titulo}»"
        return listOf(
            "¿Me llamabas? Aquí Jinx, colándome en $s de ${actual.artista}. Sigue, sigue.",
            "Interrumpo $s solo para decirte que tienes buen gusto. A veces.",
            "${actual.artista} sonando y tú pidiendo micrófono. Me caes bien.",
            "¡Sorpresa! Jinx al aire. Ya, ya me voy, disfruta $s.",
        ).random()
    }

    private suspend fun pedirAClaude(usuario: String, limite: Int = 320): String =
        ClaudeIA.texto(SISTEMA, usuario)
            .lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" ")
            .trim('"', '«', '»', ' ')
            .take(limite)

    private suspend fun fraseDeClaude(anterior: PistaJinx?, siguiente: PistaJinx, radio: Boolean): String {
        val usuario = buildString {
            if (radio) {
                append("Estás al aire en Radio Jinx, la estación que armas con la música del oyente. ")
                append("De vez en cuando (no siempre) di el nombre de la estación, como locutora de radio.\n")
            }
            anterior?.let { append("Acaba de sonar: «${it.titulo}» de ${it.artista}.\n") }
            append("Lo que sigue: «${siguiente.titulo}» de ${siguiente.artista}.\n")
            if (anterior != null) {
                append("Esta frase se guarda para volver a decirla cuando regrese «${siguiente.titulo}», ")
                append("después de otra canción: puedes reaccionar a lo que acaba de sonar, pero sin decir su nombre ni el de su artista.\n")
            }
            agregarMomentoYActuacion()
            agregarRecientes()
        }
        return pedirAClaude(usuario)
    }

    private fun fraseEnlatada(anterior: PistaJinx?, siguiente: PistaJinx): String {
        val s = "«${siguiente.titulo}» de ${siguiente.artista}"
        val conAnterior = anterior?.let { a ->
            listOf(
                "¡Eso fue «${a.titulo}»! Ni respires, que ahora va $s.",
                "«${a.titulo}» de ${a.artista}, qué joyita. Y para no aburrirnos: $s.",
                "Ya estuvo de ${a.artista}. ¿Listo? Sube el volumen, que viene $s.",
            )
        } ?: emptyList()
        val solas = listOf(
            "[mischievously] Aquí Jinx, secuestrando tus audífonos otra vez. Ahí te va $s.",
            "[whispers] Si alguien pregunta, tú no me viste. [laughs] Suena $s.",
            "Tres, dos, uno… [shouts] ¡kabum! $s.",
            "[excited] Esto se va a poner bueno: $s. [sarcastic] No me lo agradezcas.",
        )
        return (conAnterior + solas).random()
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
            val guion = if (modelo == MODELO_V3) texto else EtiquetasVoz.quitar(texto)
            try {
                archivo = elevenCon(guion, modelo, idioma)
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
            .put(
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
            )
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
                    (r.code == 400 || r.code == 422 || r.code == 403) && "api_key" !in detalle &&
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
    fun reintentarEleven() { pausa = null }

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
        const val MODELO_V3 = "eleven_v3"
        /**
         * v3 es el que actúa (risas, susurros, cambios de energía). Si la cuenta no lo
         * acepta, Flash v2.5 con el español fijado y, al final, el multilingüe.
         */
        val MODELOS = listOf(
            MODELO_V3 to "es",
            MODELO_V3 to null,
            "eleven_flash_v2_5" to "es",
            "eleven_multilingual_v2" to null,
        )

        /** Una presentación de la misma canción no se repite antes de esto. */
        const val DESCANSO_CANCION_MS = 3 * 24 * 60 * 60_000L
        /** Una frase suelta no se repite antes de esto. */
        const val DESCANSO_GENERICO_MS = 3 * 60 * 60_000L

        /** Palabras que atan una frase a un momento del día. */
        val MENCIONA_MOMENTO = Regex("(?i)(mañana|tarde|noche|madrugada|desayun|almuerz|cena|dormir|despiert|desvel)")

        /** Cómo actuar: etiquetas que ElevenLabs v3 interpreta (no se pronuncian). */
        const val ACTUACION = "Tu voz la hace un motor que actúa con etiquetas en inglés entre corchetes, " +
            "por ejemplo [laughs], [giggles], [whispers], [excited], [sarcastic], [mischievously], [sighs], " +
            "[gasps] o [shouts]. Pon una o dos justo donde van (nunca más), y usa signos (¡!, ¿?, …) para dar " +
            "ritmo. El resto, en español."

        val SISTEMA_SUELTAS = """
            Eres Jinx, la locutora de una app de música que también se llama Jinx.
            Personalidad: traviesa, caótica, juguetona y un poco descarada, con humor
            ácido pero cariñoso con quien escucha. Hablas español mexicano casual.
            Sin emojis, hashtags ni acotaciones entre paréntesis.
        """.trimIndent()

        /** Frases sueltas cuando no hay clave de Claude para escribirlas. */
        val FRASES_SUELTAS = listOf(
            TipoAudio.GEN_ENTRE to "[mischievously] Aquí Jinx, secuestrando tus audífonos otra vez. ¡Súbele!",
            TipoAudio.GEN_ENTRE to "[whispers] Si alguien pregunta, tú no me viste. [laughs] Ahí va la que sigue.",
            TipoAudio.GEN_ENTRE to "Tres, dos, uno… [shouts] ¡kabum! Que empiece el desastre.",
            TipoAudio.GEN_ENTRE to "[excited] Esto se va a poner bueno. [sarcastic] No me lo agradezcas, ya sé que soy increíble.",
            TipoAudio.GEN_ENTRE to "[giggles] ¿Sigues ahí? Claro que sí, nadie se va cuando pongo yo la música.",
            TipoAudio.GEN_ENTRE to "Te reto a no mover la cabeza con esta. [laughs] Perdiste.",
            TipoAudio.GEN_ENTRE to "[sighs] Ay, qué buen gusto tienes… a veces. Esta sí te la apruebo.",
            TipoAudio.GEN_ENTRE to "[mischievously] Prometo no hablar encima de la canción. [whispers] Mentira.",
            TipoAudio.GEN_AHORA to "[gasps] ¿Me llamabas? Aquí estoy, como siempre, metiéndome donde no me llaman.",
            TipoAudio.GEN_AHORA to "[laughs] Interrumpo nada más para decirte que esta está buenísima. Ya, ya me voy.",
            TipoAudio.GEN_AHORA to "[whispers] Shhh… disfrútala. [excited] ¡Bueno, ya, sí hablo!",
            TipoAudio.GEN_INTRO to "[excited] ¡Bienvenidos a Radio Jinx! Tu música, mis reglas, y nadie se queja.",
            TipoAudio.GEN_INTRO to "[mischievously] Estás escuchando Radio Jinx, la única estación que sabe lo que te gusta. [laughs] Arrancamos.",
            TipoAudio.GEN_INTRO to "Radio Jinx, al aire. [shouts] ¡Súbele, que esto empieza ya!",
        )
        const val PAUSA_CORTA_MS = 5 * 60_000L
        const val PAUSA_LARGA_MS = 6 * 60 * 60_000L

        val SISTEMA = """
            Eres Jinx, la locutora de una app de música que también se llama Jinx.
            Personalidad: traviesa, caótica, juguetona y un poco descarada, con humor
            ácido pero cariñoso con quien escucha. Hablas español mexicano casual.
            Siempre respondes en español, aunque la canción o el artista sean en inglés:
            los títulos se dicen tal cual, pero todo lo demás va en español.

            Entre canción y canción dices UNA intervención corta, como locutora de radio:
            comentas la canción que acaba de sonar y/o presentas la que sigue. Varía:
            a veces un chiste, a veces un reto al oyente, a veces un dato curioso de la
            canción o del artista (solo si estás segura de que es cierto), a veces una
            ocurrencia sobre la hora del día.

            Reglas:
            - Máximo dos oraciones y menos de 220 caracteres: se va a decir en voz alta.
            - Menciona el nombre de la canción (la que sigue, o la que suena si te llamaron) o de su artista.
            - Sin emojis, hashtags, acotaciones entre paréntesis ni comillas alrededor.
            - Responde solo con lo que vas a decir.
        """.trimIndent()
    }
}
