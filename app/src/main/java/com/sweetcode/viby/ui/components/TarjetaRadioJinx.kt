package com.sweetcode.viby.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sweetcode.viby.R

private val Tinta = Color(0xFF07030A)
private val Neon = Brush.linearGradient(listOf(Color(0xFFFF2D95), Color(0xFFB44CFF), Color(0xFF00E5FF)))

/**
 * La entrada a Radio Jinx: una estación sin fin con tu biblioteca, presentada por Jinx.
 * Con la radio al aire enseña «AL AIRE» parpadeando y tocarla solo la reanuda.
 */
@Composable
fun TarjetaRadioJinx(alAire: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Neon)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painterResource(R.drawable.ic_jinx_rayo),
                contentDescription = null,
                tint = Tinta,
                modifier = Modifier.size(34.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "RADIO JINX",
                        color = Tinta, fontSize = 12.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp,
                    )
                    if (alAire) {
                        Spacer(Modifier.width(8.dp))
                        AlAire()
                    }
                }
                Text(
                    if (alAire) "Estás escuchando Radio Jinx" else "Tu música, sin fin",
                    color = Tinta, fontSize = 20.sp, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic,
                )
                Text(
                    "Jinx elige según tu hora, lo que más escuchas y lo que te saltas, y la presenta como en la radio",
                    color = Tinta.copy(alpha = 0.75f), fontSize = 12.sp, lineHeight = 15.sp,
                )
            }
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Rounded.PlayArrow, contentDescription = "Poner Radio Jinx", tint = Tinta, modifier = Modifier.size(36.dp))
        }
    }
}

@Composable
private fun AlAire() {
    val parpadeo by rememberInfiniteTransition(label = "alAire").animateFloat(
        initialValue = 1f,
        targetValue = 0.3f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "parpadeo",
    )
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(Tinta).padding(horizontal = 7.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(6.dp).alpha(parpadeo).clip(CircleShape).background(Color(0xFFFF2D95)))
        Spacer(Modifier.width(4.dp))
        Text("AL AIRE", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
    }
}
