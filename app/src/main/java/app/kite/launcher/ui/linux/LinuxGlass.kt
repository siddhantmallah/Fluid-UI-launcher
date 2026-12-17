package app.kite.launcher.ui.linux

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kite.launcher.AppItem
import app.kite.launcher.glance.Agenda
import app.kite.launcher.glance.AgendaEvent
import app.kite.launcher.kite
import app.kite.launcher.system.SystemActions
import app.kite.launcher.system.SystemHistory
import app.kite.launcher.ui.components.AppIcon
import app.kite.launcher.ui.fluid.GlassBackdrop
import app.kite.launcher.ui.fluid.GlassLook
import app.kite.launcher.ui.fluid.WallpaperGlass
import app.kite.launcher.ui.fluid.frostWallpaper
import app.kite.launcher.ui.fluid.lensGlass
import app.kite.launcher.ui.fluid.lensSupported
import app.kite.launcher.ui.fluid.rimLight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.exp
import kotlin.math.roundToInt

/*
 * The Glass desktop, Linux mode's default look: a flowing wallpaper, a slim menu bar, frosted widgets, a dock that
 * swells under your finger, a full-screen app grid and a control centre. Everything is drawn here.
 */

/** Text that sits straight on the wallpaper is white with a soft shadow, in light and dark. */
private val OnWall = Color.White
private val WallShadow = Shadow(Color.Black.copy(alpha = 0.35f), Offset(0f, 1.5f), 6f)

/**
 * The desktop's wallpaper as glass sees it: [clear] softens it a little (the dock, the menu bar), [soft] a lot (widgets
 * and windows, so words on top stay readable). Each piece of glass is one shader pass over these ready-made pictures,
 * so it costs no more than a flat panel. [art] is the wallpaper itself.
 */
@Immutable
internal class DesktopGlass(val art: ImageBitmap, val clear: GlassBackdrop?, val soft: GlassBackdrop?, val light: Boolean)

internal val LocalDesktopGlass = staticCompositionLocalOf<DesktopGlass?> { null }

/** The last one made: coming back to the desktop shows it at once. */
private var kept: Pair<List<Any>, DesktopGlass>? = null

@Composable
internal fun rememberDesktopGlass(enabled: Boolean, light: Boolean): DesktopGlass? {
    val density = LocalDensity.current
    val window = LocalWindowInfo.current.containerSize
    val key = listOf(light, window, density.density)
    val glass by produceState(kept?.takeIf { enabled && it.first == key }?.second, enabled, key) {
        if (!enabled || window.width < 8 || window.height < 8) {
            value = null
            return@produceState
        }
        kept?.takeIf { it.first == key }?.let {
            value = it.second
            return@produceState
        }
        value = withContext(Dispatchers.Default) {
            runCatching {
                val art = silkArt(light, window.width, window.height)
                if (!lensSupported) return@runCatching DesktopGlass(art, null, null, light)
                val dp = density.density
                fun over(image: ImageBitmap) = GlassBackdrop(emptyList(), wallpaper = WallpaperGlass(image, image, window, { 0f }, { 1f }, { Offset.Zero }, { 0f }))
                DesktopGlass(art, frostWallpaper(art, window, 9f * dp)?.let(::over), frostWallpaper(art, window, 26f * dp)?.let(::over), light)
            }.getOrNull()
        }?.also { kept = key to it }
    }
    return glass
}

/**
 * Widgets and windows on the wallpaper: nearly the wallpaper itself, softened and a shade calmer, so white words read on
 * it. [strong] for windows full of text.
 */
@Composable
internal fun Modifier.glass(shape: Shape, strong: Boolean = false, lift: Dp = 10.dp): Modifier {
    val lens = LocalDesktopGlass.current
    val light = lens?.light ?: LocalLinux.current.light
    val tint = if (light || strong) Color(0xFF1C2333) else Color.White
    val amount = if (light) (if (strong) 0.46f else 0.20f) else (if (strong) 0.36f else 0.07f)
    if (lens?.soft != null && Build.VERSION.SDK_INT >= 33) {
        return this.outerShadow(shape, lift).lensGlass(
            // The lens takes 0.6 of the fill as its tint.
            shape, tint = tint, fill = amount / 0.6f, rim = if (light) 0.95f else 0.7f,
            look = GlassLook(true, 0.6f), backdrop = lens.soft, shadow = false, rich = 1.12f,
        ).clip(shape)
    }
    return this.outerShadow(shape, lift).clip(shape).background(tint.copy(alpha = (amount + 0.12f).coerceAtMost(1f))).glassRim(shape, 0.7f)
}

/** Controls that float over the desktop: clear glass, the wallpaper bending at its edge. White text and icons go on it. */
@Composable
internal fun Modifier.clearGlass(shape: Shape, lift: Dp = 8.dp, dim: Float = 0f): Modifier {
    val lens = LocalDesktopGlass.current
    val light = lens?.light ?: LocalLinux.current.light
    if (lens?.clear != null && Build.VERSION.SDK_INT >= 33) {
        return this.outerShadow(shape, lift).lensGlass(
            shape,
            // A breath of white; [dim] darkens it instead where small white text needs it.
            tint = if (dim > 0f) Color(0xFF10141E) else Color.White, fill = (if (dim > 0f) dim else if (light) 0.13f else 0.09f) / 0.6f,
            rim = if (light) 1f else 0.75f, look = GlassLook(true, 0.8f), backdrop = lens.clear, shadow = false, rich = 1.08f,
        )
    }
    return this.outerShadow(shape, lift).clip(shape).background(Color.White.copy(alpha = 0.16f)).glassRim(shape, 0.8f)
}

/**
 * A control over the blurred, dimmed desktop. What's behind is already soft, so the glass is only a veil of light and an
 * edge: the real surroundings show through, instead of a picture of the wallpaper that doesn't match them.
 */
@Composable
internal fun Modifier.tileGlass(shape: Shape): Modifier =
    this.clip(shape).background(Color.White.copy(alpha = if (LocalLinux.current.light) 0.17f else 0.13f)).glassRim(shape, 0.85f)

/** A panel of text over the blurred desktop: thicker glass, in the palette's own light or dark. */
@Composable
internal fun Modifier.sheetGlass(shape: Shape): Modifier {
    val light = LocalLinux.current.light
    val body = if (light) listOf(Color(0xFFF3F6FB).copy(alpha = 0.70f), Color(0xFFF3F6FB).copy(alpha = 0.78f)) else listOf(Color(0xFF22252D).copy(alpha = 0.60f), Color(0xFF1B1D24).copy(alpha = 0.68f))
    return this.outerShadow(shape, 16.dp).clip(shape).background(Brush.verticalGradient(body)).glassRim(shape, if (light) 1f else 0.55f)
}

/** The hairline of light on a glass edge. Goes after the clip, which takes the outer half of the line. */
private fun Modifier.glassRim(shape: Shape, strength: Float) = drawWithCache {
    val line = shape.createOutline(size, layoutDirection, this)
    val light = rimLight(strength)
    val width = Stroke(1.3.dp.toPx())
    onDrawBehind { drawOutline(line, light, style = width) }
}

/** The same corner Fluid AI's iOS-style icons have, for tiles drawn here to sit among them. */
private val IconTile = GenericShape { size, _ -> addPath(app.kite.launcher.data.IconLooks.squircle(size.width).asComposePath()) }

/** A press in glass gives a little and settles without wobbling. */
@Composable
private fun settle(source: MutableInteractionSource): Float {
    val pressed by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.94f else 1f, spring(dampingRatio = 0.8f, stiffness = 900f), label = "settle")
    return s
}

/** A soft shadow drawn only outside the shape: a normal one would show through the glass as a darker frame. */
private fun Modifier.outerShadow(shape: Shape, lift: Dp) = drawWithCache {
    val path = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x24000814
        maskFilter = android.graphics.BlurMaskFilter(lift.toPx(), android.graphics.BlurMaskFilter.Blur.NORMAL)
    }
    val drop = lift.toPx() * 0.4f
    onDrawBehind {
        clipPath(path, ClipOp.Difference) {
            translate(top = drop) { drawIntoCanvas { it.nativeCanvas.drawPath(path.asAndroidPath(), paint) } }
        }
    }
}

// ---------------------------------------------------------------- wallpaper

/** Sheets of silk in soft light. A ready-made picture, so it costs nothing while the desktop moves. */
@Composable
internal fun GlassWallpaper() {
    val glass = LocalDesktopGlass.current
    val light = LocalLinux.current.light
    Box(
        Modifier.fillMaxSize().drawBehind {
            val art = glass?.art
            if (art == null) {
                drawRect(Brush.verticalGradient((if (light) LightSky else DarkSky).map { Color(0xFF000000L or it.toLong()) }))
            } else {
                // The picture is 1.3 screens wide, the way glass lines wallpapers up; the rest is never seen.
                drawImage(art, dstSize = androidx.compose.ui.unit.IntSize((size.width * 1.3f).roundToInt(), size.height.roundToInt()), filterQuality = androidx.compose.ui.graphics.FilterQuality.Low)
            }
        },
    )
}

private val LightSky = intArrayOf(0x35598C, 0x5E8CC4, 0x9DB7DB, 0xD9B9BC, 0xB77F92, 0x6C5A86)
private val DarkSky = intArrayOf(0x070B16, 0x10203F, 0x1E3A66, 0x3A3560, 0x43304E, 0x161427)

/** One sheet: where its upper edge runs ([y], [slope], [bend], [phase]), how far it fades, and its colours lit and in shade. */
private class Sheet(val y: Float, val slope: Float, val bend: Float, val phase: Float, val depth: Float, val soft: Float, val lit: Int, val shade: Int, val alpha: Float)

private val LightSheets = listOf(
    Sheet(0.30f, -0.34f, 0.07f, 0.4f, 0.20f, 0.012f, 0xA9CDF0, 0x5B8FCB, 0.62f),
    Sheet(0.52f, 0.26f, 0.06f, 2.1f, 0.20f, 0.016f, 0xF0D2CB, 0xB58FAE, 0.60f),
    Sheet(0.72f, -0.30f, 0.07f, 3.6f, 0.22f, 0.012f, 0xF2B9AE, 0xA4708F, 0.62f),
    Sheet(0.95f, 0.20f, 0.05f, 1.0f, 0.24f, 0.016f, 0x8FA6D8, 0x4E5C97, 0.70f),
)
private val DarkSheets = listOf(
    Sheet(0.30f, -0.34f, 0.07f, 0.4f, 0.20f, 0.012f, 0x3D6EA6, 0x17365F, 0.62f),
    Sheet(0.52f, 0.26f, 0.06f, 2.1f, 0.20f, 0.016f, 0x6C6BA8, 0x2C2B58, 0.60f),
    Sheet(0.72f, -0.30f, 0.07f, 3.6f, 0.22f, 0.012f, 0xA0627A, 0x45274A, 0.62f),
    Sheet(0.95f, 0.20f, 0.05f, 1.0f, 0.24f, 0.016f, 0x3D56A0, 0x151D44, 0.70f),
)

/** Draws the silk at a fraction of the screen's size: it is all soft, so nothing is lost. Call off the main thread. */
private fun silkArt(light: Boolean, screenW: Int, screenH: Int): ImageBitmap {
    fun ease(a: Float, b: Float, x: Float): Float { val t = ((x - a) / (b - a)).coerceIn(0f, 1f); return t * t * (3f - 2f * t) }
    fun part(c: Int, i: Int) = ((c shr (16 - 8 * i)) and 0xFF) / 255f
    val shrink = maxOf(1f, maxOf(screenW, screenH) / 900f)
    val w = (screenW * 1.3f / shrink).roundToInt()
    val h = (screenH / shrink).roundToInt()
    val sky = if (light) LightSky else DarkSky
    val sheets = if (light) LightSheets else DarkSheets
    // A sheet's edge depends on x alone.
    val crests = sheets.map { s ->
        FloatArray(w) { x ->
            val u = x * 1.3f / w
            s.y + s.slope * (u - 0.5f) + s.bend * kotlin.math.sin(3f * u + s.phase) + 0.02f * kotlin.math.sin(7f * u + s.phase * 2f)
        }
    }
    val edge = if (light) 0.16f else 0.22f
    // What a sheet's shadow leaves of red, green and blue: a little blue stays, or it looks dirty.
    val shadow = floatArrayOf(0.36f, 0.31f, 0.20f)
    val noise = java.util.Random(1)
    val px = IntArray(w * h)
    val rgb = FloatArray(3)
    for (y in 0 until h) {
        val v = y / h.toFloat()
        val vignette = 1f - edge * (1f - ease(0f, 0.16f, v) + ease(0.82f, 1f, v))
        for (x in 0 until w) {
            val u = x * 1.3f / w
            val warp = 0.05f * kotlin.math.sin(5.1f * u + 2.2f * v + 0.6f) + 0.035f * kotlin.math.sin(3.3f * v - 4f * u + 1.9f)
            val t = (v * 0.92f + 0.1f * (u - 0.5f) + warp).coerceIn(0f, 1f) * (sky.size - 1)
            val i = t.toInt().coerceAtMost(sky.size - 2)
            val mix = ease(0f, 1f, t - i)
            for (c in 0..2) rgb[c] = part(sky[i], c) * (1f - mix) + part(sky[i + 1], c) * mix
            sheets.forEachIndexed { n, s ->
                val d = v - crests[n][x]
                val inside = ease(0f, s.soft, d)
                if (inside < 1f) {
                    val cast = exp(-maxOf(-d, 0f) / (s.depth * 0.55f)) * (1f - inside) * s.alpha
                    for (c in 0..2) rgb[c] *= 1f - cast * shadow[c]
                }
                if (inside > 0f) {
                    val body = inside * exp(-d / s.depth) * s.alpha
                    val glow = inside * exp(-d / (s.depth * 0.28f)) * s.alpha * 0.8f
                    for (c in 0..2) {
                        val under = rgb[c] * (1f - body) + part(s.shade, c) * body
                        rgb[c] = under * (1f - glow) + part(s.lit, c) * glow
                    }
                }
            }
            // A grain too fine to see keeps the slow gradients from showing steps.
            val grain = (noise.nextFloat() - 0.5f) / 170f
            fun out(c: Int) = ((rgb[c] * vignette + grain) * 255f).roundToInt().coerceIn(0, 255)
            px[y * w + x] = (0xFF shl 24) or (out(0) shl 16) or (out(1) shl 8) or out(2)
        }
    }
    val art = android.graphics.Bitmap.createBitmap(px, w, h, android.graphics.Bitmap.Config.ARGB_8888)
    return (art.copy(android.graphics.Bitmap.Config.HARDWARE, false) ?: art).asImageBitmap()
}

// ---------------------------------------------------------------- menu bar

/** Desktop · Terminal · Monitor in one glass capsule (swipe works too), search and the control centre in another. */
@Composable
internal fun GlassMenuBar(page: Int, onWorkspace: (Int) -> Unit, onSearch: () -> Unit, onControls: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        val names = listOf("Desktop", "Terminal", "Monitor")
        // Where each name sits, so the bubble can glide from one to the next.
        val spots = remember { mutableStateMapOf<Int, Pair<Float, Float>>() }
        val left by animateFloatAsState(spots[page]?.first ?: 0f, spring(dampingRatio = 0.82f, stiffness = 480f), label = "bubbleLeft")
        val width by animateFloatAsState(spots[page]?.second ?: 0f, spring(dampingRatio = 0.82f, stiffness = 480f), label = "bubbleWidth")
        Row(
            Modifier.height(40.dp).clearGlass(CircleShape).padding(4.dp).drawBehind {
                if (width > 0f) {
                    val r = CornerRadius(size.height / 2f)
                    drawRoundRect(Color.White.copy(alpha = 0.20f), Offset(left, 0f), Size(width, size.height), r)
                }
            },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            names.forEachIndexed { i, name ->
                Box(
                    Modifier
                        .onGloballyPositioned { spots[i] = it.positionInParent().x to it.size.width.toFloat() }
                        .fillMaxHeight().clip(CircleShape)
                        .clickable(remember { MutableInteractionSource() }, indication = null) { onWorkspace(i) }
                        .padding(horizontal = 13.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(name, style = uiStyle(OnWall.copy(alpha = if (i == page) 1f else 0.86f), 14.sp, bold = true), maxLines = 1) }
            }
        }
        Spacer(Modifier.weight(1f))
        Row(Modifier.height(40.dp).clearGlass(CircleShape).padding(horizontal = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            MenuGlyph(Icons.Rounded.Search, "Search apps", onSearch)
            MenuGlyph(Icons.Rounded.Tune, "Control centre", onControls)
        }
    }
}

@Composable
private fun MenuGlyph(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(Modifier.size(width = 42.dp, height = 40.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = label, tint = OnWall, modifier = Modifier.size(21.dp))
    }
}

// ---------------------------------------------------------------- desktop

@Composable
internal fun GlassDesktop(
    stats: State<SystemHistory>,
    desktopApps: List<AppItem>,
    onLaunch: (AppItem, Rect?) -> Unit,
    onCalendar: () -> Unit,
    onMonitor: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    BoxWithConstraints(modifier.fillMaxSize()) {
        val wide = maxWidth > 560.dp
        val cols = (maxWidth.value / 92f).toInt().coerceIn(4, 8)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                CalendarCard(Modifier.weight(1f).height(164.dp), onCalendar)
                ClockCard(Modifier.weight(1f).height(164.dp)) { SystemActions.openClock(context) }
                if (wide) RingsCard(stats, Modifier.weight(2f).height(164.dp), onMonitor)
            }
            if (!wide) RingsCard(stats, Modifier.fillMaxWidth().height(120.dp), onMonitor)
            desktopApps.chunked(cols).forEach { row ->
                Row(Modifier.fillMaxWidth()) {
                    row.forEach { app -> WallApp(app, onLaunch, Modifier.weight(1f)) }
                    repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun GlassCard(modifier: Modifier, onClick: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val source = remember { MutableInteractionSource() }
    Column(
        modifier.scale(0.5f + 0.5f * settle(source)).glass(RoundedCornerShape(28.dp))
            .clickable(source, indication = null, onClick = onClick).padding(16.dp),
        content = content,
    )
}

/** Today's date and what's next on it. */
@Composable
private fun CalendarCard(modifier: Modifier, onClick: () -> Unit) {
    val p = LocalLinux.current
    val context = LocalContext.current
    val now = rememberMinuteClock()
    val events by produceState(emptyList<AgendaEvent>(), now.hour, now.minute / 5) {
        value = withContext(Dispatchers.IO) { Agenda.upcoming(context, limit = 2) }
    }
    val is24 = remember { android.text.format.DateFormat.is24HourFormat(context) }
    val hm = remember(is24) { DateTimeFormatter.ofPattern(if (is24) "HH:mm" else "h:mm a", Locale.getDefault()) }
    GlassCard(modifier, onClick) {
        Text(now.format(DateTimeFormatter.ofPattern("EEEE", Locale.getDefault())), style = uiStyle(p.fg.copy(alpha = 0.78f), 13.sp, bold = true), maxLines = 1)
        Text("${now.dayOfMonth}", style = uiStyle(p.fg, 42.sp).copy(fontWeight = FontWeight.Light))
        Spacer(Modifier.weight(1f))
        if (events.isEmpty()) {
            Text(
                if (Agenda.hasPermission(context)) "No more events today" else now.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault())),
                style = uiStyle(p.dim, 13.sp), maxLines = 2,
            )
        } else {
            events.forEachIndexed { i, e ->
                Row(Modifier.padding(top = if (i == 0) 0.dp else 4.dp).height(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(3.dp).fillMaxHeight().clip(CircleShape).background(if (i == 0) p.accent else p.magenta))
                    Text(
                        "${LocalDateTime.ofInstant(Instant.ofEpochMilli(e.begin), ZoneId.systemDefault()).format(hm)}  ${e.title}",
                        style = uiStyle(p.fg, 12.sp), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 6.dp),
                    )
                }
            }
        }
    }
}

/** An analogue clock. It moves once a minute, so it costs nothing in between. */
@Composable
private fun ClockCard(modifier: Modifier, onClick: () -> Unit) {
    val p = LocalLinux.current
    val now = rememberMinuteClock()
    GlassCard(modifier, onClick) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxHeight().aspectRatio(1f)) {
                val r = size.minDimension / 2f
                val c = center
                drawCircle(Color.White.copy(alpha = 0.13f), r)
                for (i in 0 until 60) {
                    val major = i % 5 == 0
                    rotate(i * 6f, c) {
                        drawLine(
                            p.fg.copy(alpha = if (major) 0.85f else 0.28f), Offset(c.x, c.y - r * 0.93f), Offset(c.x, c.y - r * if (major) 0.80f else 0.87f),
                            strokeWidth = (if (major) 2.2f else 1.1f).dp.toPx(), cap = StrokeCap.Round,
                        )
                    }
                }
                fun hand(angle: Float, length: Float, width: Float, color: Color) = rotate(angle, c) {
                    drawLine(color, c, Offset(c.x, c.y - r * length), strokeWidth = width.dp.toPx(), cap = StrokeCap.Round)
                }
                hand((now.hour % 12) * 30f + now.minute * 0.5f, 0.48f, 5f, p.fg)
                hand(now.minute * 6f, 0.74f, 3.5f, p.fg)
                drawCircle(Color(0xFFFF9F0A), 4.5.dp.toPx(), c)
            }
        }
    }
}

/** Battery, processor, memory and storage as four rings. Tap for the full monitor. */
@Composable
private fun RingsCard(stats: State<SystemHistory>, modifier: Modifier, onClick: () -> Unit) {
    val p = LocalLinux.current
    GlassCard(modifier, onClick) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            // A fresh look every five seconds is plenty here; the rest of the time the desktop doesn't redraw at all.
            val s by produceState(stats.value.now) {
                while (true) {
                    value = stats.value.now
                    delay(if (value.time == 0L) 250 else 5_000)
                }
            }
            val low = s.battery.percent <= 20 && !s.battery.charging
            Ring(if (s.battery.charging) "Charging" else "Battery", s.battery.percent / 100f, if (low) p.red else p.green, Modifier.weight(1f))
            Ring("Processor", s.cpu, p.accent, Modifier.weight(1f))
            Ring("Memory", s.ram, p.magenta, Modifier.weight(1f))
            Ring("Storage", s.storage, p.yellow, Modifier.weight(1f))
        }
    }
}

@Composable
private fun Ring(name: String, value: Float, color: Color, modifier: Modifier) {
    val p = LocalLinux.current
    val shown = animateFloatAsState(value.coerceIn(0f, 1f), spring(stiffness = 200f), label = "ring")
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(54.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val s = 5.dp.toPx()
                val box = Size(size.width - s, size.height - s)
                drawArc(p.fg.copy(alpha = 0.20f), 0f, 360f, false, Offset(s / 2, s / 2), box, style = Stroke(s))
                drawArc(color, -90f, 360f * shown.value, false, Offset(s / 2, s / 2), box, style = Stroke(s, cap = StrokeCap.Round))
            }
            Text(pct(value), style = uiStyle(p.fg, 12.5.sp, bold = true))
        }
        Text(name, style = uiStyle(p.fg.copy(alpha = 0.75f), 12.sp), maxLines = 1, modifier = Modifier.padding(top = 6.dp))
    }
}

/** An app straight on the wallpaper. */
@Composable
private fun WallApp(app: AppItem, onLaunch: (AppItem, Rect?) -> Unit, modifier: Modifier = Modifier, size: Dp = 58.dp) {
    val source = remember { MutableInteractionSource() }
    var bounds by remember { mutableStateOf<Rect?>(null) }
    Column(
        modifier.clickable(source, indication = null) { onLaunch(app, bounds) }.padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val pressed by source.collectIsPressedAsState()
        AppIcon(entry = app.entry, size = size, themed = false, modifier = Modifier.scale(settle(source)).onGloballyPositioned { bounds = it.boundsInRoot() }, pressed = pressed)
        Text(
            app.label,
            style = uiStyle(OnWall, 12.sp).copy(shadow = WallShadow, textAlign = TextAlign.Center, fontWeight = FontWeight.Medium),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp, start = 4.dp, end = 4.dp),
        )
    }
}

// ---------------------------------------------------------------- dock

private class DockEntry(val name: String, val active: Boolean, val open: (Rect?) -> Unit, val icon: @Composable (Dp) -> Unit)

/** The dock: tap an icon, or slide along it. Icons swell under your finger and the one you let go on opens. */
@Composable
internal fun GlassDock(apps: List<AppItem>, page: Int, onApps: () -> Unit, onTerminal: () -> Unit, onLaunch: (AppItem, Rect?) -> Unit) {
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 10.dp, top = 4.dp), contentAlignment = Alignment.Center) {
        val slots = ((maxWidth.value - 16f) / 52f).toInt().coerceAtLeast(3).coerceAtMost(apps.size + 2)
        val slot = ((maxWidth - 16.dp) / slots).coerceAtMost(64.dp)
        val iconSize = (slot * 0.84f).coerceAtMost(52.dp)
        val entries = listOf(DockEntry("Apps", false, { onApps() }) { DockGlyph(Icons.Rounded.Apps, listOf(Color(0xFF9AA6BC), Color(0xFF66728A)), it) }) +
            apps.take(slots - 2).map { a -> DockEntry(a.label, false, { onLaunch(a, it) }) { AppIcon(entry = a.entry, size = it, themed = false) } } +
            DockEntry("Terminal", page == 1, { onTerminal() }) { DockGlyph(Icons.Rounded.Terminal, listOf(Color(0xFF232324), Color(0xFF0C0C0D)), it) }
        val current by rememberUpdatedState(entries)
        val bounds = remember { HashMap<Int, Rect>() }

        var finger by remember { mutableFloatStateOf(0f) }
        var sliding by remember { mutableStateOf(false) }
        val swell = animateFloatAsState(if (sliding) 1f else 0f, spring(dampingRatio = 0.7f, stiffness = 500f), label = "swell")
        val slotPx = with(density) { slot.toPx() }
        val padPx = with(density) { 8.dp.toPx() }
        val last = entries.lastIndex
        fun at(x: Float) = ((x - padPx) / slotPx).toInt().coerceIn(0, last)
        val over by remember(slotPx, last) { derivedStateOf { if (sliding) at(finger) else -1 } }
        LaunchedEffect(over) { if (over >= 0) haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick) }

        Box {
            Box(Modifier.matchParentSize().clearGlass(RoundedCornerShape(30.dp), lift = 14.dp))
            Row(
                Modifier
                    .pointerInput(slotPx, last) {
                        detectHorizontalDragGestures(
                            onDragStart = { finger = it.x; sliding = true },
                            onDragEnd = { val i = at(finger); sliding = false; current.getOrNull(i)?.open?.invoke(bounds[i]) },
                            onDragCancel = { sliding = false },
                        ) { change, _ -> change.consume(); finger = change.position.x }
                    }
                    .padding(start = 8.dp, end = 8.dp, top = 9.dp, bottom = 4.dp),
            ) {
                entries.forEachIndexed { i, e ->
                    val source = remember { MutableInteractionSource() }
                    Column(
                        Modifier.width(slot).graphicsLayer {
                            val away = (finger - padPx - (i + 0.5f) * slotPx) / slotPx
                            val k = swell.value * exp(-away * away / 1.5f)
                            val s = 1f + 0.42f * k
                            scaleX = s
                            scaleY = s
                            // Neighbours lean away a little, so the swollen icons don't cover each other.
                            translationX = -swell.value * slotPx * 0.22f * away.coerceIn(-1.2f, 1.2f) * exp(-away * away / 5f)
                            transformOrigin = TransformOrigin(0.5f, 1f)
                        },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            Modifier.size(iconSize).scale(settle(source)).onGloballyPositioned { bounds[i] = it.boundsInRoot() }
                                .clickable(source, indication = null, onClickLabel = e.name) { e.open(bounds[i]) },
                            contentAlignment = Alignment.Center,
                        ) { e.icon(iconSize) }
                        val dot by animateFloatAsState(if (e.active) 1f else 0f, label = "dot")
                        Box(Modifier.padding(top = 3.dp).size(4.dp).clip(CircleShape).background(OnWall.copy(alpha = 0.9f * dot)))
                    }
                }
            }
            // The name of the icon under your finger.
            if (over in entries.indices) {
                val half = with(density) { 70.dp.roundToPx() }
                val up = with(density) { 62.dp.roundToPx() }
                Box(
                    Modifier.offset { IntOffset((padPx + (over + 0.5f) * slotPx).roundToInt() - half, -up) }.width(140.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        entries[over].name, style = uiStyle(OnWall, 13.sp, bold = true), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clearGlass(CircleShape, lift = 6.dp, dim = 0.3f).padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun DockGlyph(icon: ImageVector, colors: List<Color>, size: Dp) {
    // Same inset, corner and light as the app icons beside it.
    Box(
        Modifier.size(size).padding(size * 0.035f).outerShadow(IconTile, 2.dp).clip(IconTile).background(Brush.verticalGradient(colors)).border(
            (size * 0.008f).coerceAtLeast(0.5.dp),
            Brush.verticalGradient(0f to Color.White.copy(alpha = 0.6f), 0.25f to Color.White.copy(alpha = 0.10f), 0.75f to Color.White.copy(alpha = 0.06f), 1f to Color.White.copy(alpha = 0.45f)),
            IconTile,
        ),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(size * 0.56f)) }
}

// ---------------------------------------------------------------- app grid

/** Every app over the blurred desktop, with a search field. Tap empty space to close. */
@Composable
internal fun GlassApps(visible: Boolean, apps: List<AppItem>, onLaunch: (AppItem, Rect?) -> Unit, onClose: () -> Unit) {
    AnimatedVisibility(visible, enter = fadeIn() + scaleIn(initialScale = 1.08f), exit = fadeOut() + scaleOut(targetScale = 1.06f)) {
        var query by rememberSaveable { mutableStateOf("") }
        val shown = remember(query, apps) {
            if (query.isBlank()) apps else apps.map { it to appScore(query, it) }.filter { it.second >= 20 }.sortedByDescending { it.second }.map { it.first }
        }
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.34f)).pointerInput(Unit) { detectTapGestures { onClose() } }) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(
                    Modifier.padding(top = 14.dp, bottom = 16.dp).width(280.dp).height(46.dp).tileGlass(CircleShape).padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Search, null, tint = OnWall.copy(alpha = 0.85f), modifier = Modifier.size(19.dp))
                    Box(Modifier.weight(1f).padding(start = 8.dp), contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) Text("Search", style = uiStyle(OnWall.copy(alpha = 0.7f), 15.sp))
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = uiStyle(OnWall, 15.sp),
                            cursorBrush = SolidColor(OnWall),
                            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Go),
                            keyboardActions = KeyboardActions(onGo = { shown.firstOrNull()?.let { onLaunch(it, null) } }),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                if (shown.isEmpty()) Text("No apps match “$query”", style = uiStyle(OnWall.copy(alpha = 0.85f), 15.sp), modifier = Modifier.padding(top = 40.dp))
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(84.dp),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) { items(shown, key = { it.key }) { app -> WallApp(app, onLaunch) } }
            }
        }
    }
}

// ---------------------------------------------------------------- control centre

@Composable
internal fun GlassControls(
    onStyle: (DesktopStyle) -> Unit,
    onTheme: (LinuxPalette) -> Unit,
    onSettings: () -> Unit,
    onNotifications: () -> Unit,
    onMonitor: () -> Unit,
    onExit: () -> Unit,
    onLeave: () -> Unit,
) {
    val p = LocalLinux.current
    val context = LocalContext.current
    val torch = context.kite.torch
    val lit by torch.on.collectAsStateWithLifecycle()
    var looks by rememberSaveable { mutableStateOf(false) }
    fun go(intent: Intent) {
        onLeave()
        SystemActions.start(context, intent)
    }
    // Every control is its own piece of glass over the softened desktop; there is no panel behind them.
    Column(
        Modifier.width(320.dp).verticalScroll(rememberScrollState()).padding(start = 10.dp, end = 10.dp, top = 6.dp, bottom = 22.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(Modifier.weight(1f).aspectRatio(1f).tileGlass(ModuleShape).padding(14.dp), verticalArrangement = Arrangement.SpaceBetween) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Toggle(Icons.Rounded.Wifi, "Wi-Fi settings", false) {
                        go(Intent(if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS))
                    }
                    Toggle(Icons.Rounded.Bluetooth, "Bluetooth settings", false) { go(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Toggle(Icons.Rounded.FlashlightOn, "Torch", lit, Color(0xFFFF9F0A)) { if (!torch.toggle()) SystemActions.toast(context, "No torch on this phone") }
                    Toggle(Icons.Rounded.DarkMode, "Dark desktop", !p.light, Color(0xFF5E5CE6)) {
                        onTheme(if (p.light) LinuxPalettes.GlassDark else LinuxPalettes.GlassLight)
                    }
                }
            }
            MusicModule(Modifier.weight(1f).aspectRatio(1f))
        }
        VolumeBar()
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            RoundControl(Icons.Rounded.Notifications, "Alerts", onNotifications)
            RoundControl(Icons.Rounded.Speed, "Monitor", onMonitor)
            RoundControl(Icons.Rounded.Settings, "Settings", onSettings)
            RoundControl(Icons.Rounded.PowerSettingsNew, "Leave", onExit)
        }
        val turn by animateFloatAsState(if (looks) 180f else 0f, label = "looks")
        CompositionLocalProvider(LocalLinux provides remember(p) { LinuxPalettes.onGlass(p) }) { LookPicker(looks, turn, { looks = !looks }, onStyle, onTheme) }
    }
}

@Composable
private fun LookPicker(looks: Boolean, turn: Float, onToggle: () -> Unit, onStyle: (DesktopStyle) -> Unit, onTheme: (LinuxPalette) -> Unit) {
    val p = LocalLinux.current
        Column(Modifier.fillMaxWidth().tileGlass(RoundedCornerShape(26.dp))) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).clickable(onClick = onToggle).padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Palette, null, tint = p.fg, modifier = Modifier.size(20.dp))
                Text("Desktop look", style = uiStyle(p.fg, 14.sp, bold = true), modifier = Modifier.weight(1f).padding(start = 10.dp))
                Icon(Icons.Rounded.ExpandMore, null, tint = p.dim, modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = turn })
            }
            AnimatedVisibility(looks, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp)) { ThemePicker(onStyle, onTheme) }
            }
        }
}

private val ModuleShape = RoundedCornerShape(34.dp)

/** A round switch: clear when off, filled with [color] when on. */
@Composable
private fun Toggle(icon: ImageVector, label: String, on: Boolean, color: Color = Color(0xFF0A84FF), onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val lit by animateFloatAsState(if (on) 1f else 0f, label = "toggle")
    Box(
        Modifier.size(52.dp).scale(settle(source)).clip(CircleShape).background(lerp(Color.White.copy(alpha = 0.20f), color, lit))
            .clickable(source, indication = null, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = Color.White, modifier = Modifier.size(25.dp)) }
}

@Composable
private fun RoundControl(icon: ImageVector, label: String, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.scale(settle(source)).size(62.dp).tileGlass(CircleShape).clickable(source, indication = null, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(26.dp)) }
        Text(label, style = uiStyle(OnWall, 12.sp).copy(shadow = WallShadow, fontWeight = FontWeight.Medium), modifier = Modifier.padding(top = 6.dp))
    }
}

/** What's playing, with its controls. Needs the notification access At a Glance uses for music. */
@Composable
private fun MusicModule(modifier: Modifier) {
    val context = LocalContext.current
    val watcher = context.kite.media
    LaunchedEffect(Unit) { watcher.start() }
    val media by watcher.state.collectAsStateWithLifecycle()
    Column(modifier.tileGlass(ModuleShape).padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val now = media
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                if (now?.art != null) Image(now.art, null, Modifier.fillMaxSize()) else Icon(Icons.Rounded.MusicNote, null, tint = Color.White, modifier = Modifier.size(22.dp))
            }
            Column(Modifier.padding(start = 10.dp)) {
                Text(now?.title ?: "Not playing", style = uiStyle(OnWall, 13.sp, bold = true), maxLines = if (now?.artist == null) 2 else 1, overflow = TextOverflow.Ellipsis)
                now?.artist?.let { Text(it, style = uiStyle(OnWall.copy(alpha = 0.75f), 12.sp), maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            val dim = if (now == null) 0.45f else 1f
            fun Modifier.press(label: String, act: () -> Unit) = clip(CircleShape).clickable(enabled = now != null, onClickLabel = label, onClick = act)
            Icon(Icons.Rounded.FastRewind, "Previous", tint = Color.White.copy(alpha = dim), modifier = Modifier.size(36.dp).press("Previous") { watcher.previous() }.padding(5.dp))
            Icon(
                if (now?.playing == true) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (now?.playing == true) "Pause" else "Play",
                tint = Color.White.copy(alpha = dim), modifier = Modifier.size(44.dp).press("Play or pause") { watcher.playPause() }.padding(4.dp),
            )
            Icon(Icons.Rounded.FastForward, "Next", tint = Color.White.copy(alpha = dim), modifier = Modifier.size(36.dp).press("Next") { watcher.next() }.padding(5.dp))
        }
    }
}

/** Media volume as one thick bar: press or drag anywhere on it. */
@Composable
private fun VolumeBar() {
    val context = LocalContext.current
    val audio = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val max = remember { audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var level by remember { mutableFloatStateOf(audio.getStreamVolume(AudioManager.STREAM_MUSIC) / max.toFloat()) }
    fun set(f: Float) {
        level = f.coerceIn(0f, 1f)
        runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, (level * max).roundToInt(), 0) }
    }
    Box(
        Modifier.fillMaxWidth().height(58.dp).tileGlass(CircleShape)
            .pointerInput(Unit) { detectTapGestures { set(it.x / size.width) } }
            .pointerInput(Unit) { detectHorizontalDragGestures { change, _ -> change.consume(); set(change.position.x / size.width) } }
            .drawBehind { drawRect(Color.White.copy(alpha = 0.92f), size = Size(size.width * level, size.height)) },
        contentAlignment = Alignment.CenterStart,
    ) {
        Icon(
            Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = "Volume ${(level * 100).roundToInt()} percent",
            tint = if (level > 0.14f) Color(0xFF3A3F4B) else Color.White, modifier = Modifier.padding(start = 18.dp).size(24.dp),
        )
    }
}

/** The window's three round buttons. They all go back to the desktop. */
@Composable
internal fun WindowLights(onClose: () -> Unit) {
    Row(
        Modifier.clip(CircleShape).clickable(onClickLabel = "Back to the desktop", onClick = onClose).padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf(Color(0xFFFF5F57), Color(0xFFFEBC2E), Color(0xFF28C840)).forEach {
            Box(Modifier.size(13.dp).clip(CircleShape).background(it).border(0.5.dp, Color.Black.copy(alpha = 0.12f), CircleShape))
        }
    }
}
