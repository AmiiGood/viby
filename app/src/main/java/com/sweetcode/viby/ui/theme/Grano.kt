package com.sweetcode.viby.ui.theme

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import java.util.Random

/** Un cuadro de ruido (puntitos claros al azar) que luego se repite en mosaico. */
private fun generarRuido(tam: Int): ImageBitmap {
    val bmp = Bitmap.createBitmap(tam, tam, Bitmap.Config.ARGB_8888)
    val rnd = Random(7)
    val px = IntArray(tam * tam)
    for (i in px.indices) {
        // Blanco con alfa variable: sobre un fondo oscuro se lee como grano de película.
        val a = rnd.nextInt(256)
        px[i] = (a shl 24) or 0x00FFFFFF
    }
    bmp.setPixels(px, 0, tam, 0, 0, tam, tam)
    return bmp.asImageBitmap()
}

/**
 * Textura de grano "impreso" sobre el contenido. Muy sutil: da el toque Riso sin
 * ensuciar. El mosaico se genera una vez y se repite.
 */
@Composable
fun Modifier.grano(opacidad: Float = 0.035f): Modifier {
    val ruido = remember { generarRuido(160) }
    val brush = remember(ruido) { ShaderBrush(ImageShader(ruido, TileMode.Repeated, TileMode.Repeated)) }
    return this.drawWithContent {
        drawContent()
        drawRect(brush = brush, alpha = opacidad)
    }
}
