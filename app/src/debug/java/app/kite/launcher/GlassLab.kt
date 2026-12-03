package app.kite.launcher

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kite.launcher.ui.fluid.GlassBackdrop
import app.kite.launcher.ui.fluid.GlassLook
import app.kite.launcher.ui.fluid.LocalGlass
import app.kite.launcher.ui.fluid.LocalGlassBackdrop
import app.kite.launcher.ui.fluid.glassSource
import app.kite.launcher.ui.fluid.liquidGlass

/** Debug-only: glass surfaces over a busy, slowly moving scene ("lens" = refraction on, "flat" = fallback). */
@Composable
fun GlassLab(lens: Boolean, clarity: Float, dark: Boolean) {
    val layer = rememberGraphicsLayer()
    val move by rememberInfiniteTransition(label = "scene").animateFloat(
        0f, 1f, infiniteRepeatable(tween(9_000, easing = LinearEasing), RepeatMode.Reverse), label = "move",
    )
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Canvas(Modifier.fillMaxSize().glassSource(layer)) {
            drawRect(Brush.verticalGradient(listOf(Color(0xFF2C6BE0), Color(0xFF8FD3F4), Color(0xFFF6C27A), Color(0xFFE2557B))))
            translate(left = -size.width * 0.4f * move) {
                drawCircle(Color(0xFFFFE36E), size.width * 0.22f, Offset(size.width * 0.75f, size.height * 0.2f))
                rotate(-20f, Offset(size.width, size.height / 2)) {
                    val colors = listOf(Color(0xFFFF4F6D), Color(0xFF3DDC97), Color(0xFF5B5BFF), Color.White, Color(0xFF111111))
                    for (i in 0 until 26) {
                        drawRect(colors[i % colors.size], Offset(i * size.width * 0.12f - size.width * 0.5f, size.height * 0.42f), androidx.compose.ui.geometry.Size(size.width * 0.05f, size.height * 0.5f))
                    }
                }
                for (i in 0 until 30) for (j in 0 until 8) {
                    drawCircle(Color.White.copy(alpha = 0.85f), 7f, Offset(i * 60f, size.height * 0.08f + j * 60f))
                }
            }
        }
        Text(
            "Liquid Glass",
            color = Color.White,
            fontSize = 64.sp,
            fontWeight = FontWeight.Black,
            modifier = Modifier.align(Alignment.Center).padding(bottom = 40.dp),
        )
        CompositionLocalProvider(
            LocalGlassBackdrop provides if (lens) GlassBackdrop(listOf(layer)) else null,
            LocalGlass provides GlassLook(true, clarity),
        ) {
            val ink = if (dark) Color.White else Color(0xFF1B1B1F)
            val tint = if (dark) Color(0xFF1B1B1F) else Color.White
            Column(Modifier.fillMaxSize().statusBarsPadding().padding(16.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().height(58.dp).liquidGlass(CircleShape, tint = tint, fill = 0.22f, rim = 0.6f).padding(horizontal = 18.dp),
                ) {
                    Icon(Icons.Rounded.Search, null, tint = ink)
                    Text("  Search", color = ink, fontSize = 18.sp)
                }
                Spacer(Modifier.height(28.dp))
                Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
                    listOf(Icons.Rounded.Home, Icons.Rounded.Favorite, Icons.Rounded.MusicNote, Icons.Rounded.Search).forEach {
                        Box(Modifier.size(68.dp).liquidGlass(CircleShape, tint = tint, fill = 0.12f, rim = 0.5f), contentAlignment = Alignment.Center) {
                            Icon(it, null, tint = ink)
                        }
                    }
                }
                Spacer(Modifier.height(28.dp))
                Box(Modifier.fillMaxWidth().height(170.dp).liquidGlass(RoundedCornerShape(32.dp), tint = tint, fill = 0.2f, rim = 0.55f).padding(20.dp)) {
                    Column {
                        Text("Now playing", color = ink.copy(alpha = 0.7f), fontSize = 14.sp)
                        Text("All of the lights", color = ink, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(Modifier.weight(1f))
                Row(
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().height(96.dp).liquidGlass(RoundedCornerShape(34.dp), tint = tint, fill = 0.2f, rim = 0.6f),
                ) {
                    listOf(Color(0xFF34C759), Color(0xFF0A84FF), Color(0xFFFF9F0A), Color(0xFFFF375F)).forEach {
                        Box(Modifier.size(60.dp).background(it, RoundedCornerShape(16.dp)))
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}
