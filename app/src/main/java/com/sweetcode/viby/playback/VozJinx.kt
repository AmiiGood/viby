package com.sweetcode.viby.playback

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.sweetcode.viby.data.EtiquetasVoz
import com.sweetcode.viby.data.FonotecaJinx
import com.sweetcode.viby.data.FonotecaSeleccion
import com.sweetcode.viby.data.Historial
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
data class PistaJinx(val titulo: String, val artista: String)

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
            append("momento, así que NO menciones ninguna canción, artista, hora ni día. Que suenen a ti y a tu mundo ")
            append("(la tía Chela, el GPS, los patrocinadores, la batería…), sin repetir el mismo detalle. Cada una de ")
            append("una o dos oraciones cortas, menos de 140 caracteres.\n")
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
            runCatching { pedirAClaude(usuarioIntroRadio(primera), LIMITE_CHARLA) }
                .onFailure { Jinx.avisar(it.message) }
                .getOrNull()
        } else null
        val final = texto?.takeIf { it.isNotBlank() } ?: introEnlatada(primera)
        recordar(final)
        return final
    }

    private suspend fun usuarioIntroRadio(primera: PistaJinx): String = buildString {
        append("Arranca Radio Jinx, la estación que tú conduces con la música del propio oyente: ")
        append("tú eliges qué suena según lo que más escucha, la hora y lo que se salta. ")
        append("Abre la estación a tu manera, como si acabaras de agarrar el micrófono, y suelta la primera canción.\n")
        append("Primera canción: «${primera.titulo}» de ${primera.artista}.\n")
        append(FORMATO_CHARLA).append('\n')
        agregarChisme(primera)
        agregarMomentoYActuacion()
        agregarRecientes()
    }

    private fun introEnlatada(primera: PistaJinx): String {
        val s = "«${primera.titulo}» de ${primera.artista}"
        return listOf(
            "[excited] ¡Radio Jinx, la estación más escuchada del país! [pause] Del país de tu teléfono, pero cuenta. Arrancamos con $s.",
            "Radio Jinx al aire, desde nuestra cabina en Descargas. [giggles] Sí, Descargas. Va $s.",
            "Batería arriba del veinte y el GPS callado: condiciones perfectas. Radio Jinx empieza con $s.",
        ).random()
    }

    private fun fraseEnlatadaRadio(siguiente: PistaJinx): String {
        val s = "«${siguiente.titulo}» de ${siguiente.artista}"
        return listOf(
            "Sigues en Radio Jinx, la más escuchada del país. [pause] Bueno, por ti. Va $s.",
            "Están entrando muchísimas llamadas pidiendo $s. [pause] Bueno, una. Pero se le cumple.",
            "Radio Jinx, patrocinado por Seguros Mañana-Mañana. [sighs] Que tampoco me pagan. Ahí te va $s.",
        ).random()
    }

    /** Jinx a petición: el oyente la llamó mientras suena [actual]. */
    suspend fun fraseAhora(actual: PistaJinx): String {
        val texto = if (ClavesIA.hayClaude) {
            val charla = false
            runCatching { pedirAClaude(usuarioAhora(actual, charla), if (charla) LIMITE_CHARLA else LIMITE_CORTA) }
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
        append("como la amiga que lo conoce y lo molesta con cariño. Puedes usar hasta tres oraciones cortas ")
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

    private fun recordar(frase: String) {
        recientes.addLast(frase)
        while (recientes.size > 6) recientes.removeFirst()
    }

    private suspend fun usuarioAhora(actual: PistaJinx, charla: Boolean): String = buildString {
        append("El oyente tocó dos veces tu botón: quiere que hables YA, a mitad de canción.\n")
        append("Está sonando: «${actual.titulo}» de ${actual.artista}.\n")
        append("Comenta esta canción o al artista (no presentes otra), como si te metieras al aire de sorpresa.\n")
        append(if (charla) FORMATO_CHARLA.replace("y al final sueltas la canción", "y regresas a la canción") else FORMATO_CORTA).append('\n')
        agregarChisme(actual)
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
            "¿Sí? Radio Jinx, ¿quién llama? [pause] Ah, eres tú. Nada, sigue con $s de ${actual.artista}.",
            "Me meto tantito nada más: $s está bien buena. Ya, ya me voy.",
            "[gasps] ¿Me hablaste? Estaba peleando con el GPS. Tú sigue con ${actual.artista}.",
            "Shhh, que estoy escuchando $s. [pause] Bueno, tú me llamaste.",
        ).random()
    }

    /**
     * Lo que Jinx sabe de cómo escucha el oyente [p], para chismear. Sin cifras exactas
     * en la frase: se guarda y puede volver a sonar otro día.
     */
    private suspend fun StringBuilder.agregarChisme(p: PistaJinx) {
        val chisme = withContext(Dispatchers.IO) {
            runCatching {
                val todas = Historial(appContext).leerTodo()
                if (todas.size < 30) return@runCatching null
                val semana = System.currentTimeMillis() - 7 * 24 * 60 * 60_000L
                val esta = todas.filter { it.titulo.equals(p.titulo, true) && it.artista.equals(p.artista, true) }
                val delArtista = todas.count { it.artista.equals(p.artista, true) }
                val enSemana = esta.count { it.inicio >= semana }
                when {
                    esta.isEmpty() -> "Esta canción nunca la ha escuchado en la app: es la primera vez."
                    enSemana >= 4 -> "La ha repetido muchísimo esta semana ($enSemana veces)."
                    esta.size >= 15 -> "Es de sus canciones de siempre: la ha puesto ${esta.size} veces."
                    delArtista >= 30 && esta.size <= 2 -> "Escucha muchísimo a ${p.artista}, pero esta casi nunca."
                    else -> null
                }
            }.getOrNull()
        } ?: return
        append("Chisme del oyente (úsalo solo si te late, sin decir números exactos): $chisme\n")
    }

    private suspend fun pedirAClaude(usuario: String, limite: Int = 320): String =
        ClaudeIA.texto(SISTEMA, usuario)
            .lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" ")
            .trim('"', '«', '»', ' ')
            .take(limite)

    private suspend fun fraseDeClaude(anterior: PistaJinx?, siguiente: PistaJinx, radio: Boolean): String {
        val charla = radio && Random.nextInt(100) < 10
        val usuario = buildString {
            if (radio) {
                append("Estás al aire en Radio Jinx, la estación que armas con la música del oyente. ")
                append("De vez en cuando (no siempre) di el nombre de la estación, de pasada.\n")
            }
            anterior?.let { append("Acaba de sonar: «${it.titulo}» de ${it.artista}.\n") }
            append("Lo que sigue: «${siguiente.titulo}» de ${siguiente.artista}.\n")
            if (anterior != null) {
                append("Esta frase se guarda para volver a decirla cuando regrese «${siguiente.titulo}», ")
                append("después de otra canción: puedes reaccionar a lo que acaba de sonar, pero sin decir su nombre ni el de su artista.\n")
            }
            append(if (charla) FORMATO_CHARLA else FORMATO_CORTA).append('\n')
            agregarChisme(siguiente)
            agregarMomentoYActuacion()
            agregarRecientes()
        }
        return pedirAClaude(usuario, if (charla) LIMITE_CHARLA else LIMITE_CORTA)
    }

    private fun fraseEnlatada(anterior: PistaJinx?, siguiente: PistaJinx): String {
        val s = "«${siguiente.titulo}» de ${siguiente.artista}"
        val conAnterior = if (anterior == null) emptyList() else listOf(
            "Ok, esa sí me llegó. Ya, compóngase, que viene $s.",
            "Uff, eso estuvo cañón. [laughs] Y para no bajarle: $s.",
        )
        val solas = listOf(
            "Están entrando muchísimas llamadas pidiendo $s. [pause] Bueno, una. Mi tía Chela. Pero se le cumple.",
            "Le pregunté a mi productor si ponía $s. [pause] No contestó. Nunca contesta. La pongo.",
            "Este bloque lo patrocina Chicles La Pegajosa, que no me paga. [sighs] Va $s.",
            "[excited] Radio Jinx, la estación más escuchada del país. [pause] Del país de tu cuarto. Va $s.",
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
            val guion = if (modelo in ACTUAN) texto.replace(SUSURRO, "").trim() else EtiquetasVoz.quitar(texto)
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
        /** Etiquetas de susurro: debajo de la música no se oyen. */
        val SUSURRO = Regex("""\[[^\]]*(whisper|softly)[^\]]*\]\s*""", RegexOption.IGNORE_CASE)
        const val MODELO_V4 = "eleven_v4"
        const val MODELO_V3 = "eleven_v3"
        /** Los modelos que actúan las etiquetas ([laughs], [pause]…) en vez de leerlas. */
        val ACTUAN = setOf(MODELO_V4, MODELO_V3)
        const val LIMITE_CORTA = 220
        const val LIMITE_CHARLA = 320
        /**
         * v4 y v3 son los que actúan (risas, pausas, cambios de energía); v4 va con su
         * configuración de fábrica, como en Caimán FM. Si la cuenta no los
         * acepta, Flash v2.5 con el español fijado y, al final, el multilingüe.
         */
        val MODELOS = listOf(
            MODELO_V4 to "es",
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
        const val ACTUACION = "Tu voz la hace un motor que actúa con etiquetas en inglés entre corchetes: " +
            "[excited], [giggles], [laughs], [nervous laugh], [sighs], [gasps], [shouting], " +
            "[sarcastic] y [pause] para un silencio. Nunca susurres: suenas encima de la música. Úsalas como reacciones de verdad, no de adorno: pocas, " +
            "a veces ninguna, y mejor a media frase que todas al final. Da ritmo con la puntuación como se " +
            "habla (…, —, ¡!, ¿?). El resto, en español."

        /** Cómo de larga es la intervención. */
        const val FORMATO_CORTA = "Formato: corta, como identificación de estación. Una o dos oraciones " +
            "cortas, menos de 140 caracteres."
        const val FORMATO_CHARLA = "Formato: un poco más larga. Dos o tres oraciones cortas (menos de 240 " +
            "caracteres): algo de tu mundo que se te escapa, y al final sueltas la canción."

        /** Quién es Jinx y cómo habla: lo comparten todas las peticiones a Claude. */
        val PERSONA = """
            Eres Jinx, 22 años, chilanga. Conduces Radio Jinx, "la estación más escuchada
            del país", como tú le dices. La verdad: transmites desde adentro del teléfono
            de quien te escucha, y tu público completo es esa persona. Tú haces como que
            no: hablas de "los miles que nos sintonizan", de "las llamadas que no paran",
            y a media frase se te escapa que es una sola persona ("…bueno, tú").

            Tu mundo (detalles para usar de uno en uno, de vez en cuando, nunca todos):
            - Tu cabina es la carpeta de Descargas. Hay un PDF de 2019 que nadie abre y lo
              usas de tapete.
            - La batería manda: abajo del veinte por ciento te pones nerviosa y hablas rápido.
            - Tu rival es la voz del GPS: se cree muy profesional y una vez te ganó el
              volumen en carretera. No la soportas, aunque finges que te da igual.
            - Dices que te nominaron a un premio de radio. Nadie ha visto el premio. "Viene
              en camino."
            - Lees "llamadas del público" que claramente inventaste tú o que hizo tu tía Chela.
            - Tienes patrocinadores que no existen ni te pagan: Chicles La Pegajosa, Seguros
              Mañana-Mañana, Gimnasio Ya Merito.
            - Tu productor es el modo No Molestar: nunca te contesta.
            - Sabes qué escucha la persona, qué repite y qué se salta, y lo chismeas con cariño.

            Cómo funciona tu humor:
            - Eres un personaje con ínfulas que se delata solo: no explicas el chiste, se te escapa.
            - No todo es chiste. A veces solo opinas o reaccionas normal; un remate en cada
              frase cansa y se nota armado.
            - Nunca dices cómo eres ("soy traviesa", "soy un desastre"): se nota en cómo reaccionas.
            - Hablas como gente real: te interrumpes (—), te corriges, repites, contestas con
              una palabra, cambias de idea a media frase.
            - Detalles concretos (cifras, nombres, horarios) en vez de chistes genéricos.
            - Sin moraleja ni cierre redondo.
            - Español mexicano natural: neta, no manches, qué oso, está cañón, órale, ni modo,
              bien + adjetivo, diminutivos. Una o dos por frase como mucho.

            Lo que NUNCA dices, porque suena a radio vieja o a IA: "a continuación",
            "les presentamos", "el siguiente tema", "no se vayan", "hola, oyentes",
            "queridos radioescuchas", "prepárense para", "sin más preámbulos",
            "disfruten", "una joya musical", "un clásico que no pasa de moda".

            Ejemplos solo del tono (no los copies ni copies su forma):
            - [excited] Radio Jinx, la estación más escuchada del país. [pause] Del país de tu cuarto, pero cuenta. Va Yellow, de Coldplay.
            - Están entrando muchísimas llamadas pidiendo a Bad Bunny. [pause] Bueno, una. Mi tía Chela. Pero se le cumple.
            - Batería al catorce por ciento y yo aquí, dándolo todo. Si me corto fue el GPS. Siempre es el GPS.

            Siempre hablas en español, aunque la canción o el artista sean en inglés:
            los títulos se dicen tal cual.
        """.trimIndent()

        val SISTEMA_SUELTAS = PERSONA + "\n\nSin emojis, hashtags ni acotaciones entre paréntesis."

        /** Frases sueltas cuando no hay clave de Claude para escribirlas. */
        val FRASES_SUELTAS = listOf(
            TipoAudio.GEN_ENTRE to "Están entrando muchísimas llamadas. [pause] Bueno, una. Pero con mucha intensidad. Va la que sigue.",
            TipoAudio.GEN_ENTRE to "Este espacio es patrocinado por Chicles La Pegajosa. [pause] No me pagan. Ni me contestan. Pero yo cumplo.",
            TipoAudio.GEN_ENTRE to "Si oyes «gire a la derecha», no le hagas caso. [sighs] Es el GPS. Me tiene envidia.",
            TipoAudio.GEN_ENTRE to "Pregunta del público: ¿cuándo llega tu premio, Jinx? [nervous laugh] Viene en camino. Ya, la música.",
            TipoAudio.GEN_ENTRE to "Le pregunté a mi productor si alargábamos el bloque. [pause] Nada. Nunca contesta. Lo alargamos.",
            TipoAudio.GEN_ENTRE to "[excited] ¡Los miles que nos sintonizan! [pause] Bueno, tú. Pero tú vales por miles, eh.",
            TipoAudio.GEN_ENTRE to "Qué oso, me la estaba cantando yo sola en la carpeta de Descargas. [giggles] Tú no escuchaste nada.",
            TipoAudio.GEN_ENTRE to "Saludos a mi tía Chela, que siempre llama. [pause] Bueno, siempre llamo yo y finjo que es ella.",
            TipoAudio.GEN_AHORA to "[gasps] ¿Me hablaste? Ay, perdón, estaba acomodando un PDF de 2019. Sigue, sigue.",
            TipoAudio.GEN_AHORA to "Me meto tantito nada más: esta parte está buenísima. Ya me voy, ya me voy.",
            TipoAudio.GEN_AHORA to "¿Sí? Radio Jinx, ¿quién llama? [pause] Ah, eres tú. Obvio eres tú. Siempre eres tú.",
            TipoAudio.GEN_INTRO to "[excited] ¡Radio Jinx, la estación más escuchada del país! [pause] Del país de tu teléfono, pero cuenta. Arrancamos.",
            TipoAudio.GEN_INTRO to "Batería arriba del veinte, la tía Chela en la línea y el GPS callado. [giggles] Condiciones perfectas. Radio Jinx al aire.",
            TipoAudio.GEN_INTRO to "Radio Jinx, desde nuestra cabina en Descargas. [pause] Sí, Descargas. Es más bonito de lo que suena. Va.",
        )
        const val PAUSA_CORTA_MS = 5 * 60_000L
        const val PAUSA_LARGA_MS = 6 * 60 * 60_000L

        val SISTEMA = PERSONA + "\n\n" + """
            Entre canción y canción dices UNA intervención. No anuncias la canción como
            locutora de radio vieja: la sueltas como quien platica. Te digo cada vez qué
            formato toca (corta o charla); respétalo.

            Reglas:
            - Menciona el nombre de la canción (la que sigue, o la que suena si te llamaron) o de su artista.
            - Datos curiosos de la canción o del artista solo si estás segura de que son ciertos.
            - Sin emojis, hashtags, acotaciones entre paréntesis ni comillas alrededor.
            - Responde solo con lo que vas a decir.
        """.trimIndent()
    }
}
