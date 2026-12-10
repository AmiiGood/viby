package com.sweetcode.viby.data

import java.text.Normalizer
import java.util.Locale
import kotlin.random.Random

/** Para qué sirve un audio guardado de Jinx. */
enum class TipoAudio(val generico: Boolean) {
    /** Presenta una canción concreta (la que sigue). */
    PRESENTA(false),
    /** Comenta una canción concreta a mitad (Jinx a petición). */
    AHORA(false),
    /** Abre Radio Jinx presentando una canción concreta. */
    INTRO(false),
    /** Entre canciones, sin nombrar ninguna: sirve para cualquiera. */
    GEN_ENTRE(true),
    /** Jinx a petición, sin nombrar la canción. */
    GEN_AHORA(true),
    /** Bienvenida a Radio Jinx sin nombrar la primera canción. */
    GEN_INTRO(true);

    /** El genérico que cubre a este tipo cuando no hay nada de esa canción. */
    val respaldo: TipoAudio
        get() = when (this) {
            PRESENTA, GEN_ENTRE -> GEN_ENTRE
            AHORA, GEN_AHORA -> GEN_AHORA
            INTRO, GEN_INTRO -> GEN_INTRO
        }
}

/** Momento del día: una frase que dice «esta noche» no sirve a mediodía. */
enum class Franja { MADRUGADA, MANANA, TARDE, NOCHE;
    companion object {
        fun de(hora: Int): Franja = when (hora) {
            in 0..5 -> MADRUGADA
            in 6..11 -> MANANA
            in 12..18 -> TARDE
            else -> NOCHE
        }
    }
}

/** Un audio de Jinx guardado en la fonoteca. */
data class AudioGuardado(
    val archivo: String,
    /** Lo que dice, tal cual se le pidió a la voz (puede llevar etiquetas como [laughs]). */
    val guion: String,
    val tipo: TipoAudio,
    /** Canción a la que se refiere ([FonotecaSeleccion.clave]), o null si es genérico. */
    val clave: String? = null,
    /** Si menciona el momento del día; null = sirve a cualquier hora. */
    val franja: Franja? = null,
    /** Dice «Radio Jinx»: solo vale mientras suena la radio. */
    val radio: Boolean = false,
    val creado: Long = 0L,
    val usos: Int = 0,
    val ultimo: Long = 0L,
)

/**
 * Qué audio guardado dice Jinx en cada momento. Sin nada de Android, para poder probarlo.
 */
object FonotecaSeleccion {

    /** Lo guardado más largo que esto no vuelve a sonar: Jinx habla corto. */
    const val LARGO_MAXIMO = 260

    /** La canción por su título y artista: sobrevive a que cambie la carpeta o el teléfono. */
    fun clave(titulo: String, artista: String): String = normalizar(titulo) + "|" + normalizar(artista)

    /**
     * El audio que toca: del [tipo] y la canción pedidos, de esta [franja] (o sin franja),
     * sin «Radio Jinx» fuera de la radio y que no se haya dicho en [descansoMs]. Entre los
     * que valen, el menos usado (y si empatan, al azar), para que no se repita siempre el mismo.
     */
    fun elegir(
        todos: List<AudioGuardado>,
        tipo: TipoAudio,
        clave: String?,
        franja: Franja,
        radio: Boolean,
        ahora: Long,
        descansoMs: Long,
        rnd: Random = Random.Default,
    ): AudioGuardado? {
        val validos = todos.filter {
            it.guion.length <= LARGO_MAXIMO && !it.guion.contains("[whisper", ignoreCase = true) &&
                it.tipo == tipo &&
                (tipo.generico || it.clave == clave) &&
                (it.franja == null || it.franja == franja) &&
                (radio || !it.radio) &&
                (it.ultimo == 0L || ahora - it.ultimo >= descansoMs)
        }
        if (validos.isEmpty()) return null
        val menosUsos = validos.minOf { it.usos }
        return validos.filter { it.usos == menosUsos }.random(rnd)
    }

    /**
     * ¿Se puede guardar esta frase para reusarla? No si nombra la canción o el artista que
     * acababa de sonar: la próxima vez sonará después de otra.
     */
    fun reusable(guion: String, anteriorTitulo: String?, anteriorArtista: String?, siguienteArtista: String?): Boolean {
        val texto = normalizar(guion)
        val t = anteriorTitulo?.let(::normalizar)?.takeIf { it.length >= 3 }
        if (t != null && t in texto) return false
        val a = anteriorArtista?.let(::normalizar)?.takeIf { it.length >= 3 }
        if (a != null && a != siguienteArtista?.let(::normalizar) && a in texto) return false
        return true
    }

    private fun normalizar(texto: String): String =
        Normalizer.normalize(texto, Normalizer.Form.NFD)
            .replace(Regex("""\p{Mn}+"""), "")
            .lowercase(Locale.ROOT)
            .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
            .trim()
}

/**
 * Las etiquetas de actuación de ElevenLabs v3 ([laughs], [whispers]…): la voz las
 * interpreta, pero no deben verse en los subtítulos ni leerlas la voz del teléfono.
 */
object EtiquetasVoz {
    private val ETIQUETA = Regex("""\[[^\[\]]{1,40}]""")

    fun quitar(texto: String): String =
        texto.replace(ETIQUETA, " ")
            .replace(Regex("""\s+([,.!?…;:])"""), "$1")
            .replace(Regex("""\s{2,}"""), " ")
            .trim()

    fun tiene(texto: String): Boolean = ETIQUETA.containsMatchIn(texto)
}
