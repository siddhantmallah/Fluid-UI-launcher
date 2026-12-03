package app.kite.launcher.ui.setup

import androidx.compose.runtime.getValue
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kite.launcher.data.IconShape
import app.kite.launcher.data.IconShapes
import app.kite.launcher.data.ThemeMode
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

// ---- Motion -------------------------------------------------------------------------------------

/** True when the phone's animator duration scale is 0 ("Remove animations"): no idle motion, no entrances. */
internal val LocalReducedMotion = staticCompositionLocalOf { false }

internal fun reducedMotion(context: android.content.Context): Boolean = runCatching {
    android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
}.getOrDefault(false)

/** Content eases up into place a beat after the item before it. Plays once each time a step opens. */
@Composable
internal fun Modifier.rise(order: Int): Modifier {
    if (LocalReducedMotion.current) return this
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(60L * order)
        progress.animateTo(1f, spring(dampingRatio = 0.86f, stiffness = 180f))
    }
    return graphicsLayer {
        val p = progress.value
        alpha = p.coerceIn(0f, 1f)
        translationY = (1f - p) * 22.dp.toPx()
    }
}

/** Gentle squash on press, springing back on release. */
@Composable
internal fun Modifier.springyPress(interaction: MutableInteractionSource, pressedScale: Float = 0.94f): Modifier {
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) pressedScale else 1f, spring(dampingRatio = 0.42f, stiffness = 520f), label = "press")
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Lays [content] out at a fixed virtual size ([width] × [height]) and draws it scaled by [scale]; the box
 * takes up only the scaled size. [scale] is read during layout, so animating it never recomposes.
 */
@Composable
internal fun ScaledBox(width: Dp, height: Dp, scale: () -> Float, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier.layout { measurable, _ ->
            val w = width.roundToPx()
            val h = height.roundToPx()
            val placeable = measurable.measure(Constraints.fixed(w, h))
            val s = scale().coerceAtLeast(0f)
            layout((w * s).roundToInt(), (h * s).roundToInt()) {
                placeable.placeWithLayer(0, 0) {
                    scaleX = s
                    scaleY = s
                    transformOrigin = TransformOrigin(0f, 0f)
                }
            }
        },
        content = content,
    )
}

// ---- Backdrop -----------------------------------------------------------------------------------

/** One hue per step, in [Step] order: the backdrop drifts from one to the next as you swipe. */
private val StepHues = floatArrayOf(174f, 198f, 252f, 222f, 286f, 332f, 24f, 156f, 174f)

/** Hue at a fractional step position, travelling the short way round the colour wheel. */
internal fun hueAt(position: Float): Float {
    val last = StepHues.lastIndex
    val p = position.coerceIn(0f, last.toFloat())
    val i = p.toInt().coerceIn(0, last)
    val j = (i + 1).coerceAtMost(last)
    val t = p - i
    val a = StepHues[i]
    val diff = ((StepHues[j] - a + 540f) % 360f) - 180f
    return (a + diff * t + 360f) % 360f
}

/** Soft liquid gradient behind every step: three slow glows whose colour follows the step. */
@Composable
internal fun LiquidBackdrop(position: () -> Float, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val dark = cs.surface.luminance() < 0.5f
    val base by animateColorAsState(cs.surface, tween(420), label = "backdrop base")
    val reduced = LocalReducedMotion.current
    val phase = if (reduced) null else rememberInfiniteTransition(label = "backdrop")
        .animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(26_000, easing = LinearEasing)), label = "backdrop phase")
    Canvas(modifier) {
        val t = phase?.value ?: 0.8f
        val hue = hueAt(position())
        drawRect(base)
        fun glow(h: Float, cx: Float, cy: Float, radius: Float, strength: Float) {
            val hh = (h + 360f) % 360f
            val c = if (dark) Color.hsv(hh, 0.72f, 0.72f) else Color.hsv(hh, 0.50f, 0.99f)
            val center = Offset(size.width * cx, size.height * cy)
            val r = size.maxDimension * radius
            drawCircle(Brush.radialGradient(listOf(c.copy(alpha = strength), c.copy(alpha = strength * 0.35f), Color.Transparent), center, r), r, center)
        }
        val s = if (dark) 0.42f else 0.55f
        glow(hue, 0.18f + 0.14f * cos(t), 0.14f + 0.07f * sin(t), 0.72f, s)
        glow(hue + 38f, 0.88f - 0.12f * sin(t * 2f), 0.38f + 0.09f * cos(t), 0.55f, s * 0.85f)
        glow(hue - 48f, 0.38f + 0.2f * sin(t), 0.92f - 0.05f * cos(t * 2f), 0.68f, s * 0.7f)
    }
}

// ---- Progress -----------------------------------------------------------------------------------

/**
 * Liquid progress: a capsule filling with colour whose leading edge ripples, a bead of liquid riding the front.
 * [position] is the fractional step (so it flows while you swipe); read only while drawing.
 */
@Composable
internal fun LiquidProgress(position: () -> Float, count: Int, current: Int, label: String, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val reduced = LocalReducedMotion.current
    val wave = if (reduced) null else rememberInfiniteTransition(label = "progress")
        .animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(1800, easing = LinearEasing)), label = "progress wave")
    val start = cs.primary
    val end = lerp(cs.primary, cs.tertiary, 0.55f)
    val track = cs.onSurface.copy(alpha = 0.10f)
    val bead = cs.primary
    Canvas(
        modifier.semantics {
            contentDescription = "Step ${current + 1} of $count: $label"
            progressBarRangeInfo = ProgressBarRangeInfo(current.toFloat(), 0f..(count - 1).toFloat(), count)
        },
    ) {
        val p = (position() / (count - 1).coerceAtLeast(1)).coerceIn(0f, 1f)
        val th = 8.dp.toPx()
        val top = (size.height - th) / 2f
        val radius = CornerRadius(th / 2f)
        drawRoundRect(track, Offset(0f, top), Size(size.width, th), radius)
        val fillX = th + (size.width - th) * p
        val capsule = Path().apply { addRoundRect(RoundRect(0f, top, size.width, top + th, radius)) }
        val amp = 2.2.dp.toPx()
        val ph = wave?.value ?: 0f
        clipPath(capsule) {
            val fill = Path().apply {
                moveTo(0f, top)
                val steps = 8
                for (k in 0..steps) {
                    val y = top + th * k / steps
                    lineTo(fillX + amp * sin(ph + k * 0.8f), y)
                }
                lineTo(0f, top + th)
                close()
            }
            drawPath(fill, Brush.horizontalGradient(listOf(start, end), 0f, size.width.coerceAtLeast(1f)))
        }
        val r = th * 0.9f
        val cx = fillX.coerceIn(r, size.width - r)
        drawCircle(bead, r, Offset(cx, size.height / 2f))
        drawCircle(Color.White.copy(alpha = 0.45f), r * 0.32f, Offset(cx - r * 0.3f, size.height / 2f - r * 0.32f))
    }
}

// ---- Buttons ------------------------------------------------------------------------------------

/** The big primary pill: liquid gradient, springy press, label rolls when it changes. */
@Composable
internal fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    tonal: Boolean = false,
    enabled: Boolean = true,
) {
    val cs = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val brush = if (tonal) {
        Brush.horizontalGradient(listOf(cs.secondaryContainer, lerp(cs.secondaryContainer, cs.tertiaryContainer, 0.6f)))
    } else {
        Brush.horizontalGradient(listOf(cs.primary, lerp(cs.primary, cs.tertiary, 0.45f)))
    }
    val ink = if (tonal) cs.onSecondaryContainer else cs.onPrimary
    Box(
        modifier
            .heightIn(min = 60.dp)
            .springyPress(interaction)
            .clip(CircleShape)
            .background(brush)
            .clickable(interaction, ripple(color = ink), enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
            }
            AnimatedContent(
                text,
                transitionSpec = {
                    (fadeIn(tween(200)) + slideInVertically(spring(dampingRatio = 0.8f, stiffness = 500f)) { it / 2 }) togetherWith
                        (fadeOut(tween(120)) + slideOutVertically { -it / 2 })
                },
                label = "pill label",
            ) { label ->
                Text(label, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = ink, maxLines = 1)
            }
        }
    }
}

/** Round companion to [PillButton] (Back). */
@Composable
internal fun RoundIconButton(icon: ImageVector, description: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier
            .size(60.dp)
            .springyPress(interaction, 0.9f)
            .clip(CircleShape)
            .background(cs.surfaceContainerHighest.copy(alpha = 0.92f))
            .clickable(interaction, ripple(), role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = cs.onSurface, modifier = Modifier.size(24.dp))
    }
}

// ---- Sheet --------------------------------------------------------------------------------------

/** Colour of the bottom sheet that carries each step's content. */
@Composable
internal fun sheetColor(): Color {
    val cs = MaterialTheme.colorScheme
    val dark = cs.surface.luminance() < 0.5f
    val target = if (dark) cs.surfaceContainerLow.copy(alpha = 0.93f) else cs.surfaceContainerLowest.copy(alpha = 0.94f)
    val c by animateColorAsState(target, tween(380), label = "sheet")
    return c
}

/**
 * A step's bottom sheet: starts [top] below the hero, rounded on top with a glassy rim and a grabber, content
 * drifting a little behind the card while you swipe ([offset] = how far this page is from the centre, in pages).
 */
@Composable
internal fun StepSheet(
    top: Dp,
    offset: () -> Float,
    pageWidthPx: Float,
    bottomSpace: Dp,
    scrollable: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp)
    val fill = sheetColor()
    val rim = Brush.verticalGradient(listOf(Color.White.copy(alpha = if (cs.surface.luminance() < 0.5f) 0.16f else 0.7f), Color.Transparent), 0f, 120f)
    Box(Modifier.fillMaxSize().padding(top = top)) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp)
                .clip(shape)
                .background(fill)
                .border(1.dp, rim, shape),
        ) {
            Box(
                Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(cs.onSurfaceVariant.copy(alpha = 0.28f))
                    .align(Alignment.CenterHorizontally),
            )
            val parallax = Modifier.graphicsLayer { translationX = -offset() * pageWidthPx * 0.18f }
            if (scrollable) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .then(parallax)
                        .padding(horizontal = 22.dp),
                ) {
                    Spacer(Modifier.height(8.dp))
                    content()
                    Spacer(Modifier.height(bottomSpace))
                }
            } else {
                Column(Modifier.fillMaxSize().then(parallax).padding(horizontal = 22.dp)) {
                    Spacer(Modifier.height(8.dp))
                    content()
                }
            }
        }
    }
}

/** Eyebrow, headline and one line of explanation at the top of a sheet. */
@Composable
internal fun SheetHeader(eyebrow: String?, title: String, body: String?, centered: Boolean = false) {
    val cs = MaterialTheme.colorScheme
    val align = if (centered) Alignment.CenterHorizontally else Alignment.Start
    Column(Modifier.fillMaxWidth(), horizontalAlignment = align) {
        if (eyebrow != null) {
            Text(
                eyebrow.uppercase(),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 1.6.sp),
                color = cs.primary,
                modifier = Modifier.rise(0),
            )
            Spacer(Modifier.height(6.dp))
        }
        Text(
            title,
            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Medium, letterSpacing = (-0.4).sp),
            color = cs.onSurface,
            textAlign = if (centered) TextAlign.Center else TextAlign.Start,
            modifier = Modifier.rise(1),
        )
        if (body != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                body,
                style = MaterialTheme.typography.bodyLarge,
                color = cs.onSurfaceVariant,
                textAlign = if (centered) TextAlign.Center else TextAlign.Start,
                modifier = Modifier.rise(2),
            )
        }
    }
}

@Composable
internal fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(start = 4.dp, top = 14.dp, bottom = 10.dp),
    )
}

/** A soft tile that outlines itself in the accent colour when chosen. */
@Composable
internal fun ChoiceCard(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(22.dp)
    val interaction = remember { MutableInteractionSource() }
    val border by animateColorAsState(if (selected) cs.primary else cs.outlineVariant.copy(alpha = 0.5f), label = "card border")
    val fill by animateColorAsState(if (selected) cs.primaryContainer.copy(alpha = 0.5f) else cs.surfaceContainer.copy(alpha = 0.7f), label = "card fill")
    val width by animateDpAsState(if (selected) 2.dp else 1.dp, label = "card border width")
    Column(
        modifier
            .springyPress(interaction, 0.96f)
            .clip(shape)
            .background(fill)
            .border(width, border, shape)
            .clickable(interaction, ripple(), enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(12.dp),
        content = content,
    )
}

/** Round check that fills in when on; [muted] for things that are already set up. */
@Composable
internal fun CheckDot(on: Boolean, muted: Boolean = false, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val fill by animateColorAsState(
        when {
            !on -> cs.surface.copy(alpha = 0.6f)
            muted -> cs.onSurfaceVariant.copy(alpha = 0.55f)
            else -> cs.primary
        },
        label = "check fill",
    )
    val scale by animateFloatAsState(if (on) 1f else 0.4f, spring(dampingRatio = 0.45f, stiffness = 600f), label = "check pop")
    Box(
        modifier
            .size(26.dp)
            .clip(CircleShape)
            .background(fill)
            .border(if (on) 0.dp else 1.5.dp, if (on) Color.Transparent else cs.outline, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (on) {
            Icon(
                Icons.Rounded.Check,
                contentDescription = null,
                tint = cs.onPrimary,
                modifier = Modifier.size(17.dp).graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                },
            )
        }
    }
}

/** Small rounded status label ("Allowed", "Skipped", …) whose colours glide between states. */
@Composable
internal fun StatusChip(text: String, positive: Boolean, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val bg by animateColorAsState(if (positive) cs.primaryContainer else cs.surfaceContainerHighest, label = "chip bg")
    val fg by animateColorAsState(if (positive) cs.onPrimaryContainer else cs.onSurfaceVariant, label = "chip fg")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.clip(CircleShape).background(bg).padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        if (positive) {
            Icon(Icons.Rounded.Check, contentDescription = null, tint = fg, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(4.dp))
        }
        AnimatedContent(text, transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(100)) }, label = "chip") {
            Text(it, style = MaterialTheme.typography.labelMedium, color = fg, maxLines = 1)
        }
    }
}

// ---- Small previews -----------------------------------------------------------------------------

/** The home clock itself, filling a box of the given height. */
@Composable
internal fun ClockFace(style: String, color: Color, height: Dp, modifier: Modifier = Modifier, shadow: androidx.compose.ui.graphics.Shadow? = null) {
    val clock = remember(style) { app.kite.launcher.data.ClockStyle.entries.firstOrNull { it.name == style } ?: app.kite.launcher.data.ClockStyle.Modern }
    Box(modifier.fillMaxWidth().height(height)) {
        app.kite.launcher.ui.home.ClockWidget(color, shadow, clock, interactive = false)
    }
}

/** A tiny phone screen in light, dark, or half-and-half for Auto. */
@Composable
internal fun ThemeSwatch(mode: ThemeMode, modifier: Modifier = Modifier) {
    val lightBg = Color(0xFFF3F1F6)
    val darkBg = Color(0xFF1B1C21)
    val lightInk = Color(0xFF1B1C21).copy(alpha = 0.16f)
    val darkInk = Color.White.copy(alpha = 0.22f)
    Canvas(modifier.clip(RoundedCornerShape(14.dp))) {
        val w = size.width
        val h = size.height
        fun isDark(x: Float) = mode == ThemeMode.Dark || (mode == ThemeMode.System && x >= w / 2)
        when (mode) {
            ThemeMode.Light -> drawRect(lightBg)
            ThemeMode.Dark -> drawRect(darkBg)
            ThemeMode.System -> {
                drawRect(lightBg, size = Size(w / 2, h))
                drawRect(darkBg, topLeft = Offset(w / 2, 0f), size = Size(w / 2, h))
            }
        }
        val barH = h * 0.12f
        listOf(0.14f to 0.30f, 0.30f to 0.62f).forEach { (from, to) ->
            val x0 = w * from
            val x1 = w * to
            drawRoundRect(if (isDark((x0 + x1) / 2)) darkInk else lightInk, Offset(x0, h * 0.2f), Size(x1 - x0, barH), CornerRadius(barH / 2))
        }
        val r = h * 0.075f
        listOf(0.2f, 0.4f, 0.6f, 0.8f).forEach { fx ->
            drawCircle(if (isDark(w * fx)) darkInk else lightInk, radius = r, center = Offset(w * fx, h * 0.76f))
        }
    }
}

/** One icon shape drawn as a tile; tap to choose it. 48dp touch target. */
@Composable
internal fun ShapeSwatch(shape: IconShape, selected: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val color by animateColorAsState(if (selected) cs.primary else cs.onSurfaceVariant.copy(alpha = 0.28f), label = "shape")
    Canvas(
        Modifier
            .size(48.dp)
            .springyPress(interaction, 0.85f)
            .clickable(interactionSource = interaction, indication = null, role = Role.RadioButton, onClick = onClick)
            .semantics {
                contentDescription = shape.label
                this.selected = selected
            }
            .padding(3.dp),
    ) {
        val side = size.minDimension
        val path = if (shape == IconShape.System) {
            android.graphics.drawable.AdaptiveIconDrawable(android.graphics.drawable.ColorDrawable(), android.graphics.drawable.ColorDrawable())
                .apply { setBounds(0, 0, side.toInt(), side.toInt()) }.iconMask
        } else {
            IconShapes.path(shape, side)
        }
        drawPath(path.asComposePath(), color)
        if (selected) drawCircle(cs.onPrimary, radius = side * 0.09f)
    }
}

// ---- Celebration --------------------------------------------------------------------------------

/** Water ripples spreading out from the middle (static single ring with reduced motion). */
@Composable
internal fun Ripples(color: Color, baseRadius: Dp, modifier: Modifier = Modifier) {
    val reduced = LocalReducedMotion.current
    val wave = if (reduced) null else rememberInfiniteTransition(label = "ripples")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(4200, easing = LinearEasing)), label = "ripple")
    Canvas(modifier) {
        val base = baseRadius.toPx()
        val reach = size.minDimension / 2 - base
        if (wave == null) {
            drawCircle(color.copy(alpha = 0.18f), radius = base + reach * 0.5f, style = Stroke(1.25.dp.toPx()))
            return@Canvas
        }
        for (i in 0 until 3) {
            val p = (wave.value + i / 3f) % 1f
            drawCircle(color.copy(alpha = (1f - p) * (1f - p) * 0.34f), radius = base + p * reach, style = Stroke(1.25.dp.toPx()))
        }
    }
}

/** A one-shot splash: droplets fly out and fall, a ring spreads. [progress] 0..1. */
@Composable
internal fun FluidBurst(progress: () -> Float, colors: List<Color>, modifier: Modifier = Modifier) {
    val drops = remember {
        val rnd = java.util.Random(7)
        List(20) { i ->
            val angle = (i / 20f) * 2f * PI.toFloat() + (rnd.nextFloat() - 0.5f) * 0.3f
            Triple(angle, 0.65f + rnd.nextFloat() * 0.45f, 0.6f + rnd.nextFloat() * 0.6f)
        }
    }
    Canvas(modifier) {
        val p = progress()
        if (p <= 0f || p >= 1f) return@Canvas
        val ease = 1f - (1f - p) * (1f - p) * (1f - p)
        val c = Offset(size.width / 2f, size.height / 2f)
        val reach = size.minDimension * 0.5f
        drawCircle(colors.first().copy(alpha = (1f - p) * 0.45f), radius = reach * (0.35f + 0.65f * ease), center = c, style = Stroke(3.dp.toPx() * (1f - p) + 0.5f))
        drops.forEachIndexed { i, (angle, speed, scale) ->
            val d = reach * speed * ease
            val gravity = reach * 0.35f * p * p
            val pos = Offset(c.x + cos(angle) * d, c.y + sin(angle) * d + gravity)
            val r = 5.dp.toPx() * scale * (1f - p * 0.7f)
            val color = colors[i % colors.size]
            // Teardrop: a circle with a short tail pointing back the way it came.
            drawCircle(color.copy(alpha = 1f - p), r, pos)
            drawCircle(color.copy(alpha = (1f - p) * 0.5f), r * 0.6f, Offset(pos.x - cos(angle) * r * 1.4f, pos.y - sin(angle) * r * 1.4f))
        }
    }
}

/** A circle that fills in and a check that draws itself. One shot. */
@Composable
internal fun DoneMark(modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val fill = cs.primary
    val mark = cs.onPrimary
    val reduced = LocalReducedMotion.current
    val progress = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(950, easing = FastOutSlowInEasing)) }
    Canvas(modifier) {
        val t = progress.value
        val circleT = (t / 0.55f).coerceIn(0f, 1f)
        val checkT = ((t - 0.45f) / 0.55f).coerceIn(0f, 1f)
        val r = size.minDimension / 2
        drawCircle(fill, radius = r * (0.6f + 0.4f * circleT), alpha = circleT)
        if (checkT > 0f) {
            val path = Path().apply {
                moveTo(size.width * 0.30f, size.height * 0.52f)
                lineTo(size.width * 0.44f, size.height * 0.66f)
                lineTo(size.width * 0.71f, size.height * 0.38f)
            }
            val measure = PathMeasure()
            measure.setPath(path, false)
            val segment = Path()
            measure.getSegment(0f, measure.length * checkT, segment, true)
            drawPath(segment, mark, style = Stroke(width = size.minDimension * 0.075f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** Distance of [position] from the closed range [from]..[to] (0 inside it). */
internal fun distanceTo(position: Float, from: Float, to: Float): Float = when {
    position < from -> position - from
    position > to -> position - to
    else -> 0f
}

internal fun weightFor(distance: Float): Float = (1f - abs(distance)).coerceIn(0f, 1f)
