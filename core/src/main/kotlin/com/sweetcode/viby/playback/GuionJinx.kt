package com.sweetcode.viby.playback

import com.sweetcode.viby.data.EtiquetasVoz
import com.sweetcode.viby.data.Franja
import com.sweetcode.viby.data.TipoAudio
import kotlin.random.Random

/** Una canción tal como la ve Jinx. */
data class PistaJinx(val titulo: String, val artista: String)

/** Una escucha del historial: lo justo para el chisme. */
data class EscuchaJinx(val titulo: String, val artista: String, val inicio: Long)

/**
 * Quién es Jinx y qué le pide a Claude: lo mismo en el teléfono y en la PC.
 *
 * Guarda las últimas frases dichas (para no repetirse) y arma las peticiones.
 * [chismeDe] da lo que Jinx sabe de cómo escucha el oyente una canción.
 */
class GuionJinx(private val chismeDe: suspend (PistaJinx) -> String? = { null }) {

    /** Últimas frases dichas, para pedirle a Claude que no se repita. */
    private val recientes = ArrayDeque<String>()

    fun recordar(frase: String) {
        synchronized(recientes) {
            recientes.addLast(frase)
            while (recientes.size > 6) recientes.removeFirst()
        }
    }

    /** Lo que ya dijo hace poco, listo para pegar en una petición. */
    fun recientesTexto(): String = synchronized(recientes) {
        if (recientes.isEmpty()) "" else buildString {
            append("Lo que ya dijiste hace poco (no lo repitas ni empieces igual):\n")
            recientes.forEach { append("- ").append(it).append('\n') }
        }
    }

    /** Entre [anterior] y [siguiente]. */
    suspend fun usuarioEntre(
        anterior: PistaJinx?,
        siguiente: PistaJinx,
        radio: Boolean,
        charla: Boolean,
        franja: Franja,
    ): String = buildString {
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
        agregarMomentoYActuacion(franja)
        append(recientesTexto())
    }

    /** La bienvenida de Radio Jinx encima de [primera]. */
    suspend fun usuarioIntroRadio(primera: PistaJinx, franja: Franja): String = buildString {
        append("Arranca Radio Jinx, la estación que tú conduces con la música del propio oyente: ")
        append("tú eliges qué suena según lo que más escucha, la hora y lo que se salta. ")
        append("Abre la estación a tu manera, como si acabaras de agarrar el micrófono, y suelta la primera canción.\n")
        append("Primera canción: «${primera.titulo}» de ${primera.artista}.\n")
        append(FORMATO_CHARLA).append('\n')
        agregarChisme(primera)
        agregarMomentoYActuacion(franja)
        append(recientesTexto())
    }

    /** El oyente la llamó mientras suena [actual]. */
    suspend fun usuarioAhora(actual: PistaJinx, charla: Boolean, franja: Franja): String = buildString {
        append("El oyente tocó dos veces tu botón: quiere que hables YA, a mitad de canción.\n")
        append("Está sonando: «${actual.titulo}» de ${actual.artista}.\n")
        append("Comenta esta canción o al artista (no presentes otra), como si te metieras al aire de sorpresa.\n")
        append(if (charla) FORMATO_CHARLA.replace("y al final sueltas la canción", "y regresas a la canción") else FORMATO_CORTA).append('\n')
        agregarChisme(actual)
        agregarMomentoYActuacion(franja)
        append(recientesTexto())
    }

    /**
     * El momento del día (no la hora exacta: la frase se guarda y se reusa otro día) y
     * cómo actuarla con las etiquetas de ElevenLabs.
     */
    private fun StringBuilder.agregarMomentoYActuacion(franja: Franja) {
        val momento = when (franja) {
            Franja.MADRUGADA -> "de madrugada"
            Franja.MANANA -> "de mañana"
            Franja.TARDE -> "de tarde"
            Franja.NOCHE -> "de noche"
        }
        append("Es $momento para el oyente (no digas la hora exacta).\n")
        append(ACTUACION).append('\n')
    }

    private suspend fun StringBuilder.agregarChisme(p: PistaJinx) {
        val chisme = runCatching { chismeDe(p) }.getOrNull() ?: return
        append("Chisme del oyente (úsalo solo si te late, sin decir números exactos): $chisme\n")
    }

    // ------------------------------------------------- frases hechas (sin Claude)

    fun introEnlatada(primera: PistaJinx): String {
        val s = "«${primera.titulo}» de ${primera.artista}"
        return listOf(
            "[excited] ¡Radio Jinx, la estación más escuchada del país! [pause] Del país de tu teléfono, pero cuenta. Arrancamos con $s.",
            "Radio Jinx al aire, desde nuestra cabina en Descargas. [giggles] Sí, Descargas. Va $s.",
            "Batería arriba del veinte y el GPS callado: condiciones perfectas. Radio Jinx empieza con $s.",
        ).random()
    }

    fun fraseEnlatadaRadio(siguiente: PistaJinx): String {
        val s = "«${siguiente.titulo}» de ${siguiente.artista}"
        return listOf(
            "Sigues en Radio Jinx, la más escuchada del país. [pause] Bueno, por ti. Va $s.",
            "Están entrando muchísimas llamadas pidiendo $s. [pause] Bueno, una. Pero se le cumple.",
            "Radio Jinx, patrocinado por Seguros Mañana-Mañana. [sighs] Que tampoco me pagan. Ahí te va $s.",
        ).random()
    }

    fun fraseEnlatadaAhora(actual: PistaJinx): String {
        val s = "«${actual.titulo}»"
        return listOf(
            "¿Sí? Radio Jinx, ¿quién llama? [pause] Ah, eres tú. Nada, sigue con $s de ${actual.artista}.",
            "Me meto tantito nada más: $s está bien buena. Ya, ya me voy.",
            "[gasps] ¿Me hablaste? Estaba peleando con el GPS. Tú sigue con ${actual.artista}.",
            "Shhh, que estoy escuchando $s. [pause] Bueno, tú me llamaste.",
        ).random()
    }

    fun fraseEnlatada(anterior: PistaJinx?, siguiente: PistaJinx): String {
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

    companion object {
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


        /** Lo que se le pide a Claude para grabar frases sueltas. */
        val USUARIO_SUELTAS = buildString {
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

        /** Las frases sueltas de la respuesta de Claude, con su tipo. */
        fun leerFrasesSueltas(respuesta: String): List<Pair<TipoAudio, String>> =
            respuesta.lineSequence().mapNotNull { linea ->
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

        /** La respuesta de Claude en una línea, sin comillas y sin pasarse de [limite]. */
        fun limpiar(respuesta: String, limite: Int): String =
            respuesta.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" ")
                .trim('"', '«', '»', ' ')
                .take(limite)

        /** Entre canciones casi siempre habla corto; en la radio, de vez en cuando un poco más. */
        fun tocaCharla(radio: Boolean, rnd: Random = Random.Default): Boolean = radio && rnd.nextInt(100) < 10

        /** El texto tal como se le manda a ElevenLabs con [modelo]. */
        fun paraModelo(texto: String, modelo: String): String =
            if (modelo in ACTUAN) texto.replace(SUSURRO, "").trim() else EtiquetasVoz.quitar(texto)

        /**
         * Lo que Jinx sabe de cómo escucha el oyente [p], para chismear. Sin cifras exactas
         * en la frase: se guarda y puede volver a sonar otro día.
         */
        fun chisme(p: PistaJinx, escuchas: List<EscuchaJinx>, ahora: Long): String? {
            if (escuchas.size < 30) return null
            val semana = ahora - 7 * 24 * 60 * 60_000L
            val esta = escuchas.filter { it.titulo.equals(p.titulo, true) && it.artista.equals(p.artista, true) }
            val delArtista = escuchas.count { it.artista.equals(p.artista, true) }
            val enSemana = esta.count { it.inicio >= semana }
            return when {
                esta.isEmpty() -> "Esta canción nunca la ha escuchado en la app: es la primera vez."
                enSemana >= 4 -> "La ha repetido muchísimo esta semana ($enSemana veces)."
                esta.size >= 15 -> "Es de sus canciones de siempre: la ha puesto ${esta.size} veces."
                delArtista >= 30 && esta.size <= 2 -> "Escucha muchísimo a ${p.artista}, pero esta casi nunca."
                else -> null
            }
        }
    }
}
