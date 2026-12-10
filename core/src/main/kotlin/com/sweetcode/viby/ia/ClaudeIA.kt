package com.sweetcode.viby.ia

import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.core.JsonValue
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.errors.OverloadedException
import com.anthropic.errors.PaymentRequiredException
import com.anthropic.errors.PermissionDeniedException
import com.anthropic.errors.RateLimitException
import com.anthropic.errors.UnauthorizedException
import com.anthropic.models.beta.AnthropicBeta
import com.anthropic.models.beta.messages.BetaJsonOutputFormat
import com.anthropic.models.beta.messages.BetaMessage
import com.anthropic.models.beta.messages.BetaOutputConfig
import com.anthropic.models.beta.messages.BetaStopReason
import com.anthropic.models.beta.messages.BetaWebSearchTool20250305
import com.anthropic.models.beta.messages.MessageCreateParams
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.Duration

/**
 * Llamadas a Claude con la API key del usuario.
 *
 * Va por el endpoint beta solo para pedir los "fallbacks" del servidor: si Claude
 * declina una petición por sus filtros de seguridad, el propio servidor la reintenta
 * con otro modelo en vez de devolver una respuesta vacía.
 */
object ClaudeIA {

    /** Modelo para todo: playlists y frases de Jinx. */
    const val MODELO = "claude-opus-5-5"

    /** De dónde sale la API key: cada app (teléfono o PC) la pone al arrancar. */
    @Volatile
    var claveDe: () -> String = { "" }

    private var cliente: AnthropicClient? = null
    private var claveDelCliente: String? = null

    /** El cliente se reutiliza mientras no cambie la clave (guarda su pool de conexiones). */
    @Synchronized
    private fun cliente(): AnthropicClient {
        val clave = claveDe()
        if (clave.isBlank()) throw ErrorIA("Pon tu API key de Claude en Ajustes.")
        cliente?.takeIf { claveDelCliente == clave }?.let { return it }
        cliente?.close()
        return AnthropicOkHttpClient.builder()
            .apiKey(clave)
            .timeout(Duration.ofMinutes(3))
            .build()
            .also {
                cliente = it
                claveDelCliente = clave
            }
    }

    /** Respuesta en texto libre (las frases de Jinx). */
    suspend fun texto(
        sistema: String,
        usuario: String,
        esfuerzo: BetaOutputConfig.Effort = BetaOutputConfig.Effort.LOW,
        maxTokens: Long = 4_000,
    ): String = withContext(Dispatchers.IO) {
        val params = base(sistema, usuario, maxTokens)
            .outputConfig(BetaOutputConfig.builder().effort(esfuerzo).build())
            .build()
        textoDe(pedir(params)).trim()
    }

    /**
     * Respuesta en JSON que cumple [esquema] (salida estructurada: el servidor
     * garantiza que el JSON es válido y sigue el esquema).
     */
    suspend fun json(
        sistema: String,
        usuario: String,
        esquema: Map<String, Any>,
        esfuerzo: BetaOutputConfig.Effort = BetaOutputConfig.Effort.MEDIUM,
        maxTokens: Long = 16_000,
    ): JSONObject = withContext(Dispatchers.IO) {
        val schema = try {
            BetaJsonOutputFormat.Schema.builder().apply {
                esquema.forEach { (k, v) -> putAdditionalProperty(k, JsonValue.from(v)) }
            }.build()
        } catch (e: Throwable) {
            throw ErrorIA("No se pudo preparar la petición a Claude.", e)
        }
        val params = base(sistema, usuario, maxTokens)
            .outputConfig(
                BetaOutputConfig.builder()
                    .effort(esfuerzo)
                    .format(BetaJsonOutputFormat.builder().schema(schema).build())
                    .build()
            )
            .build()
        val texto = textoDe(pedir(params))
        runCatching { JSONObject(texto) }.getOrElse { throw ErrorIA("Claude devolvió algo que no se pudo leer.") }
    }

    /**
     * Respuesta en texto con permiso para buscar en internet (lo decide Claude: el
     * sistema le dice cuándo vale la pena). Sirve para lo que pasó después de lo que
     * Claude sabe de memoria, como un juego o un disco recién salido.
     *
     * Sin salida estructurada a propósito: las búsquedas traen citas, y las citas no
     * se pueden combinar con ella. Quien llama interpreta el texto.
     */
    suspend fun textoConBusqueda(
        sistema: String,
        usuario: String,
        maxBusquedas: Long = 5,
        esfuerzo: BetaOutputConfig.Effort = BetaOutputConfig.Effort.MEDIUM,
        maxTokens: Long = 16_000,
    ): String = withContext(Dispatchers.IO) {
        var params = base(sistema, usuario, maxTokens)
            .outputConfig(BetaOutputConfig.builder().effort(esfuerzo).build())
            .addTool(BetaWebSearchTool20250305.builder().maxUses(maxBusquedas).build())
            .build()
        var r = pedir(params)
        // Si el servidor corta su ciclo de búsquedas ("pause_turn"), se le devuelve su
        // propia respuesta tal cual y continúa donde iba. Con un tope, por si acaso.
        var vueltas = 0
        while (r.stopReason().orElse(null) == BetaStopReason.PAUSE_TURN && vueltas < 3) {
            params = params.toBuilder().addMessage(r).build()
            r = pedir(params)
            vueltas++
        }
        textoDe(r).trim()
    }

    private fun base(sistema: String, usuario: String, maxTokens: Long): MessageCreateParams.Builder =
        MessageCreateParams.builder()
            .model(MODELO)
            .maxTokens(maxTokens)
            .system(sistema)
            .addUserMessage(usuario)
            .fallbacksDefault()
            .addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01)

    private fun pedir(params: MessageCreateParams): BetaMessage {
        val r = try {
            cliente().beta().messages().create(params)
        } catch (e: UnauthorizedException) {
            throw ErrorIA("La API key de Claude no es válida. Revísala en Ajustes.", e)
        } catch (e: PermissionDeniedException) {
            throw ErrorIA("Tu API key de Claude no tiene permiso para esto.", e)
        } catch (e: PaymentRequiredException) {
            throw ErrorIA("Tu cuenta de Claude no tiene saldo. Recárgala en la consola de Anthropic.", e)
        } catch (e: OverloadedException) {
            throw ErrorIA("Claude está saturado ahora mismo. Intenta en un rato.", e)
        } catch (e: RateLimitException) {
            throw ErrorIA("Claude está saturado o llegaste a tu límite. Intenta en un rato.", e)
        } catch (e: AnthropicServiceException) {
            throw ErrorIA("Claude respondió con un error (${e.statusCode()}).", e)
        } catch (e: ErrorIA) {
            throw e
        } catch (e: com.anthropic.errors.AnthropicIoException) {
            throw ErrorIA("No se pudo hablar con Claude. Revisa tu conexión.", e)
        } catch (e: java.io.IOException) {
            throw ErrorIA("No se pudo hablar con Claude. Revisa tu conexión.", e)
        } catch (e: Throwable) {
            // Incluye errores de clase/librería en algún Android raro: mejor un mensaje
            // que tumbar la app.
            throw ErrorIA("No se pudo hablar con Claude (${e.javaClass.simpleName}).", e)
        }
        when (r.stopReason().orElse(null)) {
            BetaStopReason.REFUSAL -> throw ErrorIA("Claude no quiso responder a esto. Prueba a pedirlo de otra forma.")
            BetaStopReason.MAX_TOKENS -> throw ErrorIA("La respuesta salió demasiado larga. Pide menos canciones.")
            else -> Unit
        }
        return r
    }

    private fun textoDe(r: BetaMessage): String =
        r.content().mapNotNull { it.text().orElse(null)?.text() }.joinToString("")
}

/** Un fallo con un mensaje que ya se le puede enseñar al usuario tal cual. */
class ErrorIA(mensaje: String, causa: Throwable? = null) : Exception(mensaje, causa)
