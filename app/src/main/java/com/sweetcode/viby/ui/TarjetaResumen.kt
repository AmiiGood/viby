package com.sweetcode.viby.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import com.sweetcode.viby.data.ResumenEscucha
import kotlin.random.Random

/**
 * La tarjeta para compartir «Tu semana con Jinx»: 1080×1920 (formato de historia),
 * dibujada a mano con el mismo neón del README para que se vea igual en cualquier
 * teléfono.
 */
object TarjetaResumen {

    internal const val W = 1080
    internal const val H = 1920
    internal const val MAG = 0xFFFF2D95.toInt()
    internal const val MORADO = 0xFFB44CFF.toInt()
    internal const val CIAN = 0xFF00E5FF.toInt()
    internal const val AMARILLO = 0xFFFFE600.toInt()
    internal const val FONDO = 0xFF07030A.toInt()
    internal const val BLANCO = 0xFFFFFFFF.toInt()
    internal const val LADO_STICKER = 250f

    internal val negraItalica = Typeface.create(Typeface.create("sans-serif-black", Typeface.NORMAL), Typeface.ITALIC)
    internal val negra = Typeface.create("sans-serif-black", Typeface.NORMAL)
    internal val media = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    internal val mono = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)

    fun dibujar(context: Context, r: ResumenEscucha, comentario: String?): Bitmap {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        fondo(c)

        val x0 = 80f
        // Encabezado
        texto(c, "// " + r.periodo.titulo.uppercase(), x0, 150f, 30f, mono, CIAN, espaciado = 0.12f)
        val marca = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = negraItalica; textSize = 190f
            shader = LinearGradient(x0, 0f, x0 + 560f, 0f, intArrayOf(MAG, MORADO, CIAN), null, Shader.TileMode.CLAMP)
        }
        val brillo = Paint(marca).apply { maskFilter = BlurMaskFilter(28f, BlurMaskFilter.Blur.NORMAL); alpha = 170 }
        c.drawText("JINX", x0 - 6f, 330f, brillo)
        c.drawText("JINX", x0 - 6f, 330f, marca)
        rayo(c, x0 + marca.measureText("JINX") + 58f, 262f, 130f)

        // Carátula de la canción más escuchada, girada como sticker.
        val conSticker = r.topCanciones.firstOrNull()
            ?.let { top -> caratula(context, top.id) }
            ?.also { stickerCaratula(c, it) } != null

        // Minutos, en grande (se encoge si no cabe junto al sticker)
        var y = 520f
        val numero = "%,d".format(r.minutos)
        val pNum = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = negra; textSize = 210f; color = BLANCO }
        val disponible = (if (conSticker) W - 80f - LADO_STICKER - 50f else W - x0) - x0
        while (pNum.measureText(numero) > disponible && pNum.textSize > 110f) pNum.textSize -= 6f
        c.drawText(numero, x0 - 8f, y, pNum)
        texto(c, if (r.minutos == 1L) "minuto de música" else "minutos de música", x0, y + 62f, 42f, media, BLANCO, alpha = 200)

        // Artista número uno
        y += 172f
        texto(c, "TU ARTISTA", x0, y, 28f, mono, MAG, espaciado = 0.14f)
        r.topArtistas.firstOrNull()?.let {
            c.drawText(cortar(it.nombre, 64f, negra, W - 2 * x0), x0, y + 72f, TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = negra; textSize = 64f
                shader = LinearGradient(x0, 0f, W - x0, 0f, MAG, CIAN, Shader.TileMode.CLAMP)
            })
        }

        // Top 5
        y += 162f
        texto(c, "TU TOP 5", x0, y, 28f, mono, CIAN, espaciado = 0.14f)
        val filas = y + 20f
        val altoFila = 96f
        r.topCanciones.take(5).forEachIndexed { i, s ->
            val top = filas + i * altoFila
            texto(c, "${i + 1}", x0, top + 62f, 54f, negraItalica, if (i == 0) AMARILLO else BLANCO, alpha = if (i == 0) 255 else 150)
            val ancho = W - 2 * x0 - 220f
            texto(c, cortar(s.titulo, 38f, negra, ancho), x0 + 80f, top + 44f, 38f, negra, BLANCO)
            texto(c, cortar(s.artista, 28f, media, ancho), x0 + 80f, top + 82f, 28f, media, BLANCO, alpha = 150)
            val veces = "×${s.veces}"
            val pv = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = negra; textSize = 40f; color = MAG }
            c.drawText(veces, W - x0 - pv.measureText(veces), top + 62f, pv)
        }

        // Datos en fila
        y = filas + 5 * altoFila + 90f
        val datos = listOf(
            "${r.escuchas}" to "escuchas",
            "${r.cancionesDistintas}" to "canciones",
            "${r.racha}" to if (r.racha == 1) "día de racha" else "días de racha",
        )
        val col = (W - 2 * x0) / 3
        datos.forEachIndexed { i, (n, etiqueta) ->
            val cx = x0 + col * i
            texto(c, n, cx, y, 70f, negra, BLANCO)
            texto(c, etiqueta, cx, y + 42f, 28f, media, BLANCO, alpha = 150)
        }

        // Lo que dice Jinx (cabe en lo que queda antes del pie)
        if (!comentario.isNullOrBlank()) {
            burbuja(c, comentario, x0, y + 86f, W - 2 * x0, limite = H - 96f)
        }

        // Pie
        texto(c, "JINX · tu música, con locutora propia", x0, H - 44f, 28f, media, BLANCO, alpha = 130)
        return bmp
    }

    // ------------------------------------------------------------------ piezas

    internal fun fondo(c: Canvas) {
        c.drawColor(FONDO)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = RadialGradient(120f, 160f, 1100f, intArrayOf(0x66FF2D95, 0x00FF2D95), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), p)
        p.shader = RadialGradient(W - 80f, H - 200f, 1000f, intArrayOf(0x4400E5FF, 0x0000E5FF), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), p)
        // Grano
        val g = Paint().apply { color = BLANCO }
        val rnd = Random(7)
        repeat(9000) {
            g.alpha = 6 + rnd.nextInt(14)
            c.drawPoint(rnd.nextFloat() * W, rnd.nextFloat() * H, g)
        }
        // Ecualizador al pie
        val e = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, H.toFloat(), 0f, H - 260f, MAG, CIAN, Shader.TileMode.CLAMP)
            alpha = 60
        }
        val n = 40
        val bw = W / n.toFloat()
        for (i in 0 until n) {
            val h = 30f + rnd.nextFloat() * 170f
            c.drawRoundRect(i * bw + 4, H - h, (i + 1) * bw - 4, H.toFloat() + 10, 6f, 6f, e)
        }
    }

    internal fun rayo(c: Canvas, cx: Float, cy: Float, h: Float) {
        val s = h / 100f
        val pts = listOf(12 to -50, -30 to 6, -4 to 6, -14 to 50, 30 to -8, 4 to -8, 14 to -50)
        val path = Path()
        pts.forEachIndexed { i, (x, y) ->
            if (i == 0) path.moveTo(cx + x * s, cy + y * s) else path.lineTo(cx + x * s, cy + y * s)
        }
        path.close()
        c.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AMARILLO; maskFilter = BlurMaskFilter(22f, BlurMaskFilter.Blur.NORMAL)
        })
        c.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AMARILLO })
    }

    internal fun caratula(context: Context, id: String): Bitmap? = runCatching {
        val mmr = MediaMetadataRetriever()
        try {
            mmr.setDataSource(context, Uri.parse(id))
            mmr.embeddedPicture?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
        } finally {
            runCatching { mmr.release() }
        }
    }.getOrNull()

    internal fun stickerCaratula(
        c: Canvas, arte: Bitmap,
        lado: Float = LADO_STICKER, cx: Float = W - 80f - lado / 2, cy: Float = 520f, giro: Float = 6f,
    ) {
        c.save()
        c.rotate(giro, cx, cy)
        val rect = RectF(cx - lado / 2, cy - lado / 2, cx + lado / 2, cy + lado / 2)
        c.drawRoundRect(RectF(rect).apply { inset(-10f, -10f) }, 34f, 34f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(rect.left, rect.top, rect.right, rect.bottom, MAG, CIAN, Shader.TileMode.CLAMP)
        })
        val escala = maxOf(lado / arte.width, lado / arte.height)
        val m = Matrix().apply {
            setScale(escala, escala)
            postTranslate(rect.left - (arte.width * escala - lado) / 2, rect.top - (arte.height * escala - lado) / 2)
        }
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = BitmapShader(arte, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(m) }
        }
        c.drawRoundRect(rect, 26f, 26f, p)
        c.restore()
    }

    internal fun burbuja(c: Canvas, texto: String, x: Float, y: Float, ancho: Float, limite: Float) {
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = media; textSize = 36f; color = BLANCO }
        val dentro = (ancho - 72f).toInt()
        val altoLinea = tp.fontSpacing + 8f
        val lineas = ((limite - y - 110f) / altoLinea).toInt().coerceIn(1, 5)
        val layout = StaticLayout.Builder.obtain("«$texto»", 0, texto.length + 2, tp, dentro)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(8f, 1f)
            .setMaxLines(lineas)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()
        val alto = layout.height + 110f
        val rect = RectF(x, y, x + ancho, y + alto)
        c.drawRoundRect(rect, 36f, 36f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xB3000000.toInt() })
        c.drawRoundRect(rect, 36f, 36f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 4f
            shader = LinearGradient(rect.left, 0f, rect.right, 0f, MAG, CIAN, Shader.TileMode.CLAMP)
        })
        texto(c, "JINX DICE", x + 36f, y + 58f, 26f, negraItalica, MAG, espaciado = 0.1f)
        c.save()
        c.translate(x + 36f, y + 78f)
        layout.draw(c)
        c.restore()
    }

    internal fun texto(
        c: Canvas, s: String, x: Float, y: Float, tam: Float, tf: Typeface, color: Int,
        alpha: Int = 255, espaciado: Float = 0f,
    ) {
        val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = tf; textSize = tam; this.color = color; this.alpha = alpha; letterSpacing = espaciado
        }
        c.drawText(s, x, y, p)
    }

    internal fun cortar(s: String, tam: Float, tf: Typeface, ancho: Float): String {
        val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = tf; textSize = tam }
        return TextUtils.ellipsize(s, p, ancho, TextUtils.TruncateAt.END).toString()
    }
}
