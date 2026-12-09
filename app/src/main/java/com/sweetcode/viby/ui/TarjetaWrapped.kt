package com.sweetcode.viby.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.text.TextPaint
import com.sweetcode.viby.data.WrappedAnual
import com.sweetcode.viby.ui.TarjetaResumen.AMARILLO
import com.sweetcode.viby.ui.TarjetaResumen.BLANCO
import com.sweetcode.viby.ui.TarjetaResumen.CIAN
import com.sweetcode.viby.ui.TarjetaResumen.H
import com.sweetcode.viby.ui.TarjetaResumen.MAG
import com.sweetcode.viby.ui.TarjetaResumen.MORADO
import com.sweetcode.viby.ui.TarjetaResumen.W
import com.sweetcode.viby.ui.TarjetaResumen.cortar
import com.sweetcode.viby.ui.TarjetaResumen.media
import com.sweetcode.viby.ui.TarjetaResumen.mono
import com.sweetcode.viby.ui.TarjetaResumen.negra
import com.sweetcode.viby.ui.TarjetaResumen.negraItalica
import com.sweetcode.viby.ui.TarjetaResumen.texto

/**
 * La tarjeta final del Wrapped: tu año en una imagen de historia (1080×1920),
 * con el mismo neón que «Tu semana con Jinx».
 */
object TarjetaWrapped {

    fun dibujar(context: Context, w: WrappedAnual, veredicto: String?): Bitmap {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        TarjetaResumen.fondo(c)
        val x0 = 80f

        // Encabezado y el año, enorme.
        texto(c, "// JINX WRAPPED", x0, 150f, 30f, mono, CIAN, espaciado = 0.14f)
        val anio = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = negraItalica; textSize = 260f
            shader = LinearGradient(x0, 0f, x0 + 640f, 0f, intArrayOf(MAG, MORADO, CIAN), null, Shader.TileMode.CLAMP)
        }
        val brillo = Paint(anio).apply { maskFilter = BlurMaskFilter(30f, BlurMaskFilter.Blur.NORMAL); alpha = 170 }
        c.drawText("${w.anio}", x0 - 10f, 410f, brillo)
        c.drawText("${w.anio}", x0 - 10f, 410f, anio)
        TarjetaResumen.rayo(c, W - 120f, 150f, 80f)

        // La portada de la canción del año, como sticker junto al número.
        w.topCanciones.firstOrNull()?.let { top ->
            TarjetaResumen.caratula(context, top.id)?.let {
                TarjetaResumen.stickerCaratula(c, it, lado = 210f, cx = W - 80f - 105f, cy = 330f, giro = 8f)
            }
        }

        // Minutos
        texto(c, "TU AÑO EN MINUTOS", x0, 520f, 28f, mono, MAG, espaciado = 0.14f)
        texto(c, "%,d".format(w.minutos), x0 - 4f, 650f, 130f, negra, BLANCO)

        // Personalidad, en una píldora con borde neón.
        val p = w.personalidad
        val pp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = negra; textSize = 40f; color = BLANCO }
        val etiqueta = cortar("${p.emoji}  ${p.titulo}", 40f, negra, W - 2 * x0 - 64f)
        val ancho = pp.measureText(etiqueta) + 64f
        val pildora = RectF(x0, 700f, x0 + ancho, 784f)
        c.drawRoundRect(pildora, 42f, 42f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x99000000.toInt() })
        c.drawRoundRect(pildora, 42f, 42f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 4f
            shader = LinearGradient(pildora.left, 0f, pildora.right, 0f, MAG, CIAN, Shader.TileMode.CLAMP)
        })
        c.drawText(etiqueta, x0 + 32f, 756f, pp)

        // Dos columnas: artistas y canciones.
        val yCol = 880f
        val colDer = W / 2f + 20f
        val anchoCol = W / 2f - x0 - 40f
        texto(c, "TOP ARTISTAS", x0, yCol, 28f, mono, CIAN, espaciado = 0.14f)
        texto(c, "TOP CANCIONES", colDer, yCol, 28f, mono, CIAN, espaciado = 0.14f)
        val alto = 84f
        w.topArtistas.take(5).forEachIndexed { i, a ->
            val y = yCol + 30f + i * alto
            numero(c, i, x0, y + 50f)
            texto(c, cortar(a.nombre, 38f, negra, anchoCol - 56f), x0 + 56f, y + 50f, 38f, negra, BLANCO)
        }
        w.topCanciones.take(5).forEachIndexed { i, s ->
            val y = yCol + 30f + i * alto
            numero(c, i, colDer, y + 50f)
            texto(c, cortar(s.titulo, 32f, negra, anchoCol - 56f), colDer + 56f, y + 40f, 32f, negra, BLANCO)
            texto(c, cortar(s.artista, 24f, media, anchoCol - 56f), colDer + 56f, y + 74f, 24f, media, BLANCO, alpha = 150)
        }

        // Datos en fila
        val yDatos = yCol + 30f + 5 * alto + 80f
        val datos = listOf(
            "${w.escuchas}" to "canciones",
            "${w.artistasDistintos}" to "artistas",
            "${w.rachaMax}" to if (w.rachaMax == 1) "día de racha" else "días de racha",
        )
        val col = (W - 2 * x0) / 3
        datos.forEachIndexed { i, (n, e) ->
            texto(c, n, x0 + col * i, yDatos, 70f, negra, BLANCO)
            texto(c, e, x0 + col * i, yDatos + 42f, 28f, media, BLANCO, alpha = 150)
        }

        if (!veredicto.isNullOrBlank()) {
            TarjetaResumen.burbuja(c, oracionesQueCaben(veredicto, 150), x0, yDatos + 86f, W - 2 * x0, limite = H - 96f)
        }
        texto(c, "JINX · tu música, con locutora propia", x0, H - 44f, 28f, media, BLANCO, alpha = 130)
        return bmp
    }

    /** En la tarjeta caben unas tres líneas: las oraciones completas que entren. */
    private fun oracionesQueCaben(texto: String, max: Int): String {
        val oraciones = Regex("""[^.!?…]+[.!?…]+["»”]?\s*""").findAll(texto).map { it.value.trim() }.toList()
        if (oraciones.isEmpty()) return texto
        val elegidas = mutableListOf<String>()
        for (o in oraciones) {
            if (elegidas.isNotEmpty() && (elegidas + o).joinToString(" ").length > max) break
            elegidas += o
        }
        return elegidas.joinToString(" ")
    }

    private fun numero(c: Canvas, i: Int, x: Float, y: Float) =
        texto(c, "${i + 1}", x, y, 44f, negraItalica, if (i == 0) AMARILLO else BLANCO, alpha = if (i == 0) 255 else 150)
}
