package com.sweetcode.viby.ia

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Las claves que pone el usuario en Ajustes: la de la API de Claude (playlists con IA
 * y las frases de Jinx) y la de ElevenLabs con su voz (la voz de Jinx).
 *
 * Se guardan solo en el teléfono, en las preferencias privadas de la app. Objeto de
 * proceso, como [com.sweetcode.viby.data.CrossfadeAjuste], porque también las lee el
 * servicio de audio.
 */
object ClavesIA {

    private const val PREFS = "viby_ia"
    private const val K_ANTHROPIC = "anthropic_key"
    private const val K_ELEVEN = "elevenlabs_key"
    private const val K_VOZ = "elevenlabs_voz"

    private var prefs: SharedPreferences? = null

    private val _anthropic = MutableStateFlow("")
    val anthropic: StateFlow<String> = _anthropic.asStateFlow()

    private val _eleven = MutableStateFlow("")
    val eleven: StateFlow<String> = _eleven.asStateFlow()

    private val _vozEleven = MutableStateFlow("")
    /** voice_id de ElevenLabs (la voz que hiciste para Jinx). */
    val vozEleven: StateFlow<String> = _vozEleven.asStateFlow()

    fun init(ctx: Context) {
        if (prefs != null) return
        val p = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = p
        _anthropic.value = p.getString(K_ANTHROPIC, "").orEmpty()
        ClaudeIA.claveDe = { _anthropic.value }
        _eleven.value = p.getString(K_ELEVEN, "").orEmpty()
        _vozEleven.value = p.getString(K_VOZ, "").orEmpty()
    }

    fun setAnthropic(v: String) = guardar(K_ANTHROPIC, v.trim(), _anthropic)
    fun setEleven(v: String) = guardar(K_ELEVEN, v.trim(), _eleven)
    fun setVozEleven(v: String) = guardar(K_VOZ, v.trim(), _vozEleven)

    val hayClaude: Boolean get() = _anthropic.value.isNotBlank()
    val hayEleven: Boolean get() = _eleven.value.isNotBlank() && _vozEleven.value.isNotBlank()

    private fun guardar(clave: String, valor: String, flow: MutableStateFlow<String>) {
        flow.value = valor
        prefs?.edit()?.putString(clave, valor)?.apply()
    }
}
