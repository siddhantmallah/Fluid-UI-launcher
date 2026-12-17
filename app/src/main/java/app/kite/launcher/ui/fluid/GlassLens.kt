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
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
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
class GlassBackdrop(
    private val base: List<GraphicsLayer>,
    private val extra: List<GraphicsLayer> = emptyList(),
    /** Set when only Fluid AI's own wallpaper is behind the glass: see [WallpaperGlass]. */
    internal val wallpaper: WallpaperGlass? = null,
    private val showExtra: () -> Boolean = { true },
) {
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
 *  • Then the colours get richer (saturation), a whisper of tint, and light: one hairline on the rim, bright where it
 *    faces the light (top and bottom) and nearly gone along the sides. Nothing glows inside the edge: a wide glow is
 *    what makes glass look like a plastic button.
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
uniform float hair;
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
    float facing = abs(dot(n, normalize(float2(-0.32, -1.0))));
    float lit = 0.15 + 0.85 * facing * facing;
    float line = 1.0 - smoothstep(hair * 0.45, hair * 1.25, -d);
    rgb = mix(rgb, float3(1.0), clamp(rim * line * lit * 0.72, 0.0, 1.0));
    rgb = clamp(rgb, 0.0, 1.0);
    float a = masked > 0.5 ? clamp(0.5 - d, 0.0, 1.0) : 1.0;
    return half4(half3(rgb * a), half(a));
}
"""

@RequiresApi(33)
private class Lens(val shader: RuntimeShader) {
    var key: List<Any>? = null
    var effect: androidx.compose.ui.graphics.RenderEffect? = null

    fun setUniforms(size: Size, pad: Int, radius: Float?, edge: Float, bend: Float, tint: Color, fill: Float, rim: Float, clarity: Float, rich: Float, hair: Float) {
        shader.setFloatUniform("hair", hair)
        shader.setFloatUniform("size", size.width, size.height)
        shader.setFloatUniform("pad", pad.toFloat())
        shader.setFloatUniform("radius", radius ?: 0f)
        shader.setFloatUniform("edge", edge)
        shader.setFloatUniform("bend", bend)
        shader.setFloatUniform("disperse", 0.05f + 0.07f * clarity)
        shader.setFloatUniform("tint", tint.red, tint.green, tint.blue, tintAmount(fill))
        shader.setFloatUniform("sat", rich)
        shader.setFloatUniform("bright", brightness(clarity))
        shader.setFloatUniform("rim", (0.35f + 0.65f * rim).coerceAtMost(1f))
        shader.setFloatUniform("masked", if (radius != null) 1f else 0f)
    }
}

/** How far in the glass curves: a narrow band, so the middle stays flat and calm. */
private fun Density.bevel(size: Size): Float = (size.minDimension * 0.2f).coerceIn(4.dp.toPx(), 13.dp.toPx())

private val GlassLook.clarity: Float get() = if (on) amount else 0.35f

/** Frosted 10 dp … crystal clear 1.5 dp: clear glass keeps what's behind readable and only bends it at the rim. */
internal fun GlassLook.blurPx(density: Density): Float = with(density) { (10f - 8.5f * clarity).dp.toPx() }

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
    /** How much richer colours get in the glass; 1 leaves them as they are. */
    rich: Float = 1.2f,
): Modifier = composed {
    val wallpaper = backdrop.wallpaper
    if (wallpaper != null) return@composed wallpaperGlass(shape, tint, fill, rim, look, wallpaper, shadow, rich)
    val layer = rememberGraphicsLayer()
    val lens = remember { Lens(RuntimeShader(LENS_AGSL)) }
    val origin = remember { mutableStateOf(Offset.Unspecified) }
    val density = LocalDensity.current
    val clarity = look.clarity
    val blurPx = look.blurPx(density)
    this
        .then(
            if (shadow) {
                Modifier.dropShadow(shape, Shadow(radius = 18.dp, color = Color.Black.copy(alpha = 0.12f), offset = DpOffset(0.dp, 5.dp)))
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
            val edge = bevel(size)
            val bend = edge * (0.8f + 0.8f * clarity)
            val key = listOf(w, h, radius ?: -1f, edge, bend, tint, fill, rim, clarity, blurPx, rich)
            if (lens.key != key) {
                lens.key = key
                lens.setUniforms(size, pad, radius, edge, bend, tint, fill, rim, clarity, rich, 0.7f.dp.toPx())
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

// ---- Glass over Fluid AI's own wallpaper ------------------------------------------------------------------------

/**
 * Glass that only has our own wallpaper behind it (folders, the dock and the search bar on the home screen, the
 * drawer's search pill). The wallpaper is a picture that slides and zooms but never changes, so it is blurred once,
 * in the background ([frostWallpaper]), and each piece of glass bends that copy in one shader pass.
 *
 * The general path above blurs what's behind each piece of glass again on every frame it moves: about six render
 * passes and as many offscreen buffers per piece, so a page with four folders took ~40 passes per frame of a swipe.
 */
@Immutable
class WallpaperGlass(
    internal val frost: ImageBitmap,
    internal val soft: ImageBitmap,
    internal val screen: IntSize,
    internal val pan: () -> Float,
    internal val zoom: () -> Float,
    internal val tilt: () -> Offset,
    internal val blur: () -> Float,
)

/** [LENS_AGSL] reading the wallpaper copies directly, with the softer one fading in as the wallpaper itself blurs. */
private val WALLPAPER_LENS_AGSL = LENS_AGSL
    .replace("content.eval(", "wall(")
    .replace(
        "uniform shader content;",
        """
uniform shader content;
uniform shader soft;
uniform float softMix;
half4 wall(float2 c) {
    if (softMix <= 0.0) return content.eval(c);
    return mix(content.eval(c), soft.eval(c), half(softMix));
}
""",
    )

@RequiresApi(33)
private fun Modifier.wallpaperGlass(
    shape: Shape,
    tint: Color,
    fill: Float,
    rim: Float,
    look: GlassLook,
    wall: WallpaperGlass,
    shadow: Boolean,
    rich: Float,
): Modifier = composed {
    val lens = remember { Lens(RuntimeShader(WALLPAPER_LENS_AGSL)) }
    val frost = remember(wall.frost) { wallShader(wall.frost) }
    val soft = remember(wall.soft) { wallShader(wall.soft) }
    val paint = remember { android.graphics.Paint() }
    val middle = remember { android.graphics.Paint() }
    val matrix = remember { android.graphics.Matrix() }
    val origin = remember { mutableStateOf(Offset.Unspecified) }
    val clarity = look.clarity
    this
        .then(
            if (shadow) {
                Modifier.dropShadow(shape, Shadow(radius = 18.dp, color = Color.Black.copy(alpha = 0.12f), offset = DpOffset(0.dp, 5.dp)))
            } else {
                Modifier
            },
        )
        .onGloballyPositioned { origin.value = it.positionInRoot() }
        .drawBehind {
            val o = origin.value
            if (!o.isValid() || size.minDimension < 1f) return@drawBehind
            val radius = cornerOf(shape, size, this)
            val edge = bevel(size)
            val bend = edge * (0.8f + 0.8f * clarity)
            val key = listOf(size, radius ?: -1f, edge, bend, tint, fill, rim, clarity, rich)
            if (lens.key != key) {
                lens.key = key
                lens.setUniforms(size, 0, radius, edge, bend, tint, fill, rim, clarity, rich, 0.7f.dp.toPx())
                middle.colorFilter = flatGlass(tint, fill, clarity, rich)
            }
            // Line the copies up with the wallpaper on screen, seen from this piece of glass.
            val place = wallpaperPlace(wall.screen.width.toFloat(), wall.screen.height.toFloat(), wall.frost.width, wall.frost.height, wall.pan(), wall.zoom(), wall.tilt())
            fun line(bitmap: ImageBitmap, shader: android.graphics.BitmapShader) {
                matrix.setScale(place.drawW / bitmap.width, place.drawH / bitmap.height)
                matrix.postScale(place.zoom, place.zoom, place.pivotX, place.drawH / 2f)
                matrix.postTranslate(place.x - o.x, place.y - o.y)
                shader.setLocalMatrix(matrix)
            }
            line(wall.frost, frost)
            line(wall.soft, soft)
            lens.shader.setInputShader("content", frost)
            lens.shader.setInputShader("soft", soft)
            lens.shader.setFloatUniform("softMix", wall.blur().coerceIn(0f, 1f))
            paint.shader = lens.shader
            fun paintGlass() = drawIntoCanvas { it.nativeCanvas.drawRect(0f, 0f, size.width, size.height, paint) }
            // Inside the bevel the glass is flat: the blurred picture with its colours shifted, nothing bent. That is most
            // of a big piece, so it is drawn as just that and the lens only runs around the edge. (Paints without
            // anti-aliasing: the parts meet exactly, whatever fraction of a pixel they sit at.)
            val inset = if (radius == null) Float.MAX_VALUE else ceil(max(edge, 0.293f * min(radius, size.minDimension / 2f) + 0.708f * edge)) + 1f
            if (wall.blur() <= 0f && inset * 2.5f < size.minDimension) {
                middle.shader = frost
                drawIntoCanvas {
                    val c = it.nativeCanvas
                    val right = size.width - inset
                    val bottom = size.height - inset
                    c.drawRect(inset, inset, right, bottom, middle)
                    c.drawRect(0f, 0f, size.width, inset, paint)
                    c.drawRect(0f, bottom, size.width, size.height, paint)
                    c.drawRect(0f, inset, inset, bottom, paint)
                    c.drawRect(right, inset, size.width, bottom, paint)
                }
            } else if (radius != null) paintGlass()
            else clipPath(Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawBehind)) }) { paintGlass() }
        }
}

/** What [LENS_AGSL] does to colours away from the edge: richer, a little brighter, then towards the tint. */
private fun flatGlass(tint: Color, fill: Float, clarity: Float, rich: Float): android.graphics.ColorFilter {
    val t = tintAmount(fill)
    val k = brightness(clarity) * (1f - t)
    val r = 0.2126f * (1f - rich) * k
    val g = 0.7152f * (1f - rich) * k
    val b = 0.0722f * (1f - rich) * k
    val own = rich * k
    return android.graphics.ColorMatrixColorFilter(
        floatArrayOf(
            r + own, g, b, 0f, tint.red * t * 255f,
            r, g + own, b, 0f, tint.green * t * 255f,
            r, g, b + own, 0f, tint.blue * t * 255f,
            0f, 0f, 0f, 1f, 0f,
        ),
    )
}

private fun tintAmount(fill: Float) = (fill * 0.6f).coerceIn(0f, 0.6f)

private fun brightness(clarity: Float) = 1f + 0.03f * clarity

@RequiresApi(33)
private fun wallShader(image: ImageBitmap) =
    android.graphics.BitmapShader(image.asAndroidBitmap(), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        .apply { filterMode = android.graphics.BitmapShader.FILTER_MODE_LINEAR }

/**
 * The wallpaper blurred as much as glass blurs it ([blurPx] on screen), at a quarter or half of its size on screen:
 * once blurred, the missing detail can't be seen. Runs once per wallpaper and glass setting, off the main thread.
 */
suspend fun frostWallpaper(sharp: ImageBitmap, screen: IntSize, blurPx: Float): ImageBitmap? = withContext(Dispatchers.Default) {
    runCatching {
        val place = wallpaperPlace(screen.width.toFloat(), screen.height.toFloat(), sharp.width, sharp.height, 0f, 1f, Offset.Zero)
        val sigma = 0.57735f * blurPx + 0.5f // how RenderEffect reads a blur radius
        val shrink = if (sigma > 7f) 4f else 2f
        val bitmap = sharp.asAndroidBitmap()
        val source = if (bitmap.config == Bitmap.Config.HARDWARE) bitmap.copy(Bitmap.Config.ARGB_8888, false) else bitmap
        val w = (place.drawW / shrink).roundToInt().coerceAtLeast(2)
        val h = (place.drawH / shrink).roundToInt().coerceAtLeast(2)
        val small = Bitmap.createScaledBitmap(source, w, h, true)
        val px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        // Three box blurs are a Gaussian, near enough.
        val s = sigma / shrink
        val r = ((kotlin.math.sqrt(4f * s * s + 1f) - 1f) / 2f).roundToInt().coerceAtLeast(1)
        val tmp = IntArray(px.size)
        repeat(3) {
            boxBlur(px, tmp, w, h, r) // across, turning the picture on its side
            boxBlur(tmp, px, h, w, r) // and back
        }
        val out = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
        (out.copy(Bitmap.Config.HARDWARE, false) ?: out).asImageBitmap()
    }.getOrNull()
}

/** Averages each row of the opaque picture [src] over 2[r]+1 pixels, writing it to [dst] with rows and columns swapped. */
private fun boxBlur(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
    val n = 2 * r + 1
    for (y in 0 until h) {
        val row = y * w
        var red = 0
        var green = 0
        var blue = 0
        for (i in -r..r) {
            val c = src[row + i.coerceIn(0, w - 1)]
            red += (c shr 16) and 0xFF
            green += (c shr 8) and 0xFF
            blue += c and 0xFF
        }
        for (x in 0 until w) {
            dst[x * h + y] = (0xFF shl 24) or ((red / n) shl 16) or ((green / n) shl 8) or (blue / n)
            val inn = src[row + min(x + r + 1, w - 1)]
            val old = src[row + max(x - r, 0)]
            red += ((inn shr 16) and 0xFF) - ((old shr 16) and 0xFF)
            green += ((inn shr 8) and 0xFF) - ((old shr 8) and 0xFF)
            blue += (inn and 0xFF) - (old and 0xFF)
        }
    }
}
