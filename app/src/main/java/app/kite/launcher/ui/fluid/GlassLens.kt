package app.kite.launcher.ui.fluid

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * What real glass sits on: recordings of the screen's back layers (the wallpaper, and over the home screen
 * also its icons and widgets), all filling the window from its top-left corner. Glass surfaces draw these
 * again under themselves — blurred, bent at the edges like a lens, saturated and lit along the rim — which
 * is what makes Apple's Liquid Glass look like a thick piece of glass instead of a frosted sticker.
 */
@Immutable
class GlassBackdrop(private val base: List<GraphicsLayer>, private val extra: List<GraphicsLayer> = emptyList(), private val showExtra: () -> Boolean = { true }) {
    /** Read at draw time, so the home screen sliding under the drawer never recomposes anything. */
    val layers: List<GraphicsLayer> get() = if (extra.isNotEmpty() && showExtra()) base + extra else base
}

/** The backdrop glass surfaces here refract, or null where they can't see what's behind them. */
val LocalGlassBackdrop = staticCompositionLocalOf<GlassBackdrop?> { null }

/** Lens glass needs AGSL runtime shaders (Android 13+). */
val lensSupported: Boolean get() = Build.VERSION.SDK_INT >= 33

/** Draws this content as usual and also records it into [layer], so glass above can refract it. */
fun Modifier.glassSource(layer: GraphicsLayer?): Modifier =
    if (layer == null) this
    else drawWithContent {
        layer.record { this@drawWithContent.drawContent() }
        drawLayer(layer)
    }

/**
 * The system wallpaper, recorded for glass to refract but never drawn (the system already shows it).
 * Records nothing when Android won't share the wallpaper with this app.
 */
@Composable
fun SystemWallpaperSource(layer: GraphicsLayer, image: ImageBitmap) {
    Spacer(
        Modifier.fillMaxSize().drawBehind {
            layer.record {
                // Phones show the wallpaper centre-cropped to the screen.
                val scale = max(size.width / image.width, size.height / image.height)
                val w = image.width * scale
                val h = image.height * scale
                drawImage(
                    image,
                    dstOffset = IntOffset(((size.width - w) / 2f).roundToInt(), ((size.height - h) / 2f).roundToInt()),
                    dstSize = IntSize(w.roundToInt(), h.roundToInt()),
                    filterQuality = FilterQuality.Low,
                )
            }
        },
    )
}

/** Reads the system wallpaper when Android lets this app see it, and checks it's really the one on screen. */
object SystemWallpaper {
    private val _image = MutableStateFlow<ImageBitmap?>(null)
    val image: StateFlow<ImageBitmap?> = _image

    suspend fun load(context: Context) = withContext(Dispatchers.Default) {
        _image.value = runCatching { read(context.applicationContext) }
            .onFailure { android.util.Log.i("KiteGlass", "system wallpaper not readable: ${it.javaClass.simpleName}") }
            .getOrNull()
    }

    private fun read(context: Context): ImageBitmap? {
        if (Build.VERSION.SDK_INT < 27) return null
        val wm = WallpaperManager.getInstance(context)
        if (wm.wallpaperInfo != null) return null // a live wallpaper: nothing still to refract
        val drawable = wm.drawable ?: return null
        val full = (drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap ?: return null
        // Without wallpaper access Android hands back its built-in default instead of the real one. Compare the
        // colours Android extracted from the real wallpaper with the colours of what we got.
        val real = wm.getWallpaperColors(WallpaperManager.FLAG_SYSTEM) ?: return null
        val thumb = Bitmap.createScaledBitmap(full.softCopy(), 96, max(1, 96 * full.height / max(1, full.width)), true)
        val ours = WallpaperColors.fromBitmap(thumb)
        if (!similar(real.primaryColor.toArgb(), ours.primaryColor.toArgb())) {
            android.util.Log.i("KiteGlass", "system wallpaper withheld (got the default instead)")
            return null
        }
        // Keep it screen-sized: plenty for glass that blurs it anyway, and light on memory.
        val dm = context.resources.displayMetrics
        val scale = min(1f, max(dm.widthPixels.toFloat() / full.width, dm.heightPixels.toFloat() / full.height))
        val sized = if (scale < 1f) Bitmap.createScaledBitmap(full.softCopy(), (full.width * scale).roundToInt(), (full.height * scale).roundToInt(), true) else full
        val gpu = sized.copy(Bitmap.Config.HARDWARE, false) ?: sized
        return gpu.asImageBitmap()
    }

    private fun Bitmap.softCopy(): Bitmap = if (config == Bitmap.Config.HARDWARE) copy(Bitmap.Config.ARGB_8888, false) else this

    private fun similar(a: Int, b: Int): Boolean {
        val dr = ((a shr 16) and 0xFF) - ((b shr 16) and 0xFF)
        val dg = ((a shr 8) and 0xFF) - ((b shr 8) and 0xFF)
        val db = (a and 0xFF) - (b and 0xFF)
        return dr * dr + dg * dg + db * db < 48 * 48
    }
}

/**
 * The lens. Works in the padded layer's pixels: the glass shape is [size] big and starts at [pad].
 *  • Bevel: within [edge] of the rim the surface curves down like a rounded slab of glass, so what's
 *    behind is pulled outward toward the rim (magnified and bent), steeply at the very edge.
 *  • Dispersion splits red and blue a touch along that bend.
 *  • Then the colours get richer (saturation), a whisper of tint, and light: a crisp rim that's brightest
 *    where it faces the light (top-left) and again on the opposite edge, plus a soft glow inside the bevel.
 */
private const val LENS_AGSL = """
uniform shader content;
uniform float2 size;
uniform float pad;
uniform float radius;
uniform float edge;
uniform float bend;
uniform float disperse;
uniform float4 tint;
uniform float sat;
uniform float bright;
uniform float rim;
uniform float masked;

float sdRR(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + float2(r);
    return min(max(q.x, q.y), 0.0) + length(max(q, float2(0.0))) - r;
}

half4 main(float2 coord) {
    float2 c = size * 0.5;
    float2 p = coord - float2(pad) - c;
    float r = min(radius, min(c.x, c.y));
    float d = sdRR(p, c, r);
    if (masked > 0.5 && d > 1.0) return half4(0.0);
    float2 e = float2(0.75, 0.0);
    float2 g = float2(sdRR(p + e.xy, c, r) - sdRR(p - e.xy, c, r), sdRR(p + e.yx, c, r) - sdRR(p - e.yx, c, r));
    float gl = length(g);
    float2 n = gl > 0.0001 ? g / gl : float2(0.0);
    float k = 1.0 - clamp(-d / edge, 0.0, 1.0);
    float lens = 1.0 - sqrt(max(0.0, 1.0 - k * k));
    float2 shift = -n * bend * lens;
    float4 col = float4(content.eval(coord + shift));
    if (disperse > 0.0) {
        col.r = float(content.eval(coord + shift * (1.0 + disperse)).r);
        col.b = float(content.eval(coord + shift * (1.0 - disperse)).b);
    }
    float3 rgb = col.a > 0.0 ? col.rgb / col.a : float3(0.0);
    float l = dot(rgb, float3(0.2126, 0.7152, 0.0722));
    rgb = mix(float3(l), rgb, sat) * bright;
    rgb = mix(rgb, tint.rgb, tint.a);
    float2 light = normalize(float2(-1.0, -1.35));
    float facing = dot(n, light);
    float lit = max(facing, 0.0) + 0.6 * max(-facing, 0.0);
    float rimLine = 1.0 - smoothstep(0.0, 1.8, -d);
    float glow = k * k * k;
    rgb += rim * (rimLine * (0.22 + 0.78 * lit) + glow * (0.05 + 0.2 * lit));
    rgb = clamp(rgb, 0.0, 1.0);
    float a = masked > 0.5 ? clamp(0.5 - d, 0.0, 1.0) : 1.0;
    return half4(half3(rgb * a), half(a));
}
"""

@RequiresApi(33)
private class Lens {
    val shader = RuntimeShader(LENS_AGSL)
    var key: List<Any>? = null
    var effect: androidx.compose.ui.graphics.RenderEffect? = null
}

/** Corner radius of [shape] at [size], or null for shapes that aren't plain rounded rectangles. */
private fun cornerOf(shape: Shape, size: Size, density: Density): Float? =
    (shape as? CornerBasedShape)?.topStart?.toPx(size, density)

/**
 * Real liquid glass over [backdrop]: refracted, blurred and lit. [tint]/[fill] is a whisper of colour,
 * [rim] how bright the edge light is, and [look] the user's clarity (frosted … crystal clear).
 */
@RequiresApi(33)
internal fun Modifier.lensGlass(
    shape: Shape,
    tint: Color,
    fill: Float,
    rim: Float,
    look: GlassLook,
    backdrop: GlassBackdrop,
    shadow: Boolean,
): Modifier = composed {
    val layer = rememberGraphicsLayer()
    val lens = remember { Lens() }
    val origin = remember { mutableStateOf(Offset.Unspecified) }
    val density = LocalDensity.current
    val clarity = if (look.on) look.amount else 0.35f
    // Frosted 10 dp … crystal clear 1.5 dp: clear glass keeps what's behind readable and only bends it at the rim.
    val blurPx = with(density) { (10f - 8.5f * clarity).dp.toPx() }
    this
        .then(
            if (shadow) {
                Modifier.dropShadow(shape, Shadow(radius = 18.dp, color = Color.Black.copy(alpha = 0.16f), offset = DpOffset(0.dp, 6.dp)))
            } else {
                Modifier
            },
        )
        .onGloballyPositioned { origin.value = it.positionInRoot() }
        .drawBehind {
            val o = origin.value
            if (!o.isValid() || size.minDimension < 1f) return@drawBehind
            val radius = cornerOf(shape, size, this)
            val pad = ceil(blurPx * 2f + 4f).toInt()
            val w = size.width.roundToInt() + pad * 2
            val h = size.height.roundToInt() + pad * 2
            layer.clip = true
            layer.record(IntSize(w, h)) {
                translate(pad - o.x, pad - o.y) { backdrop.layers.forEach { drawLayer(it) } }
            }
            val edge = (size.minDimension * 0.3f).coerceIn(6.dp.toPx(), 26.dp.toPx())
            val bend = edge * (0.55f + 0.55f * clarity)
            val key = listOf(w, h, radius ?: -1f, edge, bend, tint, fill, rim, clarity, blurPx)
            if (lens.key != key) {
                lens.key = key
                lens.shader.setFloatUniform("size", size.width, size.height)
                lens.shader.setFloatUniform("pad", pad.toFloat())
                lens.shader.setFloatUniform("radius", radius ?: 0f)
                lens.shader.setFloatUniform("edge", edge)
                lens.shader.setFloatUniform("bend", bend)
                lens.shader.setFloatUniform("disperse", 0.1f + 0.12f * clarity)
                lens.shader.setFloatUniform("tint", tint.red, tint.green, tint.blue, (fill * 0.6f).coerceIn(0f, 0.6f))
                lens.shader.setFloatUniform("sat", 1.5f)
                lens.shader.setFloatUniform("bright", 1.03f + 0.04f * clarity)
                lens.shader.setFloatUniform("rim", (0.35f + 0.65f * rim).coerceAtMost(1f))
                lens.shader.setFloatUniform("masked", if (radius != null) 1f else 0f)
                val blur = android.graphics.RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP)
                val refract = android.graphics.RenderEffect.createRuntimeShaderEffect(lens.shader, "content")
                lens.effect = android.graphics.RenderEffect.createChainEffect(refract, blur).asComposeRenderEffect()
            }
            layer.renderEffect = lens.effect
            if (radius != null) {
                translate(-pad.toFloat(), -pad.toFloat()) { drawLayer(layer) }
            } else {
                // Odd shapes: let the shape cut the glass out.
                val path = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawBehind)) }
                clipPath(path) { translate(-pad.toFloat(), -pad.toFloat()) { drawLayer(layer) } }
            }
        }
}
