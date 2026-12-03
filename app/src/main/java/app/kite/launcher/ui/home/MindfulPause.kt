package app.kite.launcher.ui.home

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import app.kite.launcher.AppItem
import app.kite.launcher.ui.BarOverride
import app.kite.launcher.ui.components.AppIcon
import app.kite.launcher.ui.theme.rememberGoogleFont
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** An app tap that's waiting behind a mindful pause. */
data class PauseRequest(val app: AppItem, val bounds: Rect?, val opensToday: Int)

/** Breathing is slow at the turns and quick through the middle, like real lungs. */
private val PauseLungs = CubicBezierEasing(0.45f, 0f, 0.4f, 1f)

/** Where the orb settles once the breath is done, so "Still want it?" sits comfortably inside it. */
private const val PauseRest = 0.62f

/**
 * Pause before distracting apps: one slow breath (in for 2.5 s, out for 2.5 s). A glassy liquid orb swells and
 * settles over a living aurora, motes drift in and out with the air, a ripple goes out at each turn, a ring of light
 * fills over the five seconds, and the phone swells softly in your hand on the inhale. "Not now" is the easy button;
 * "Open anyway" wakes up when the breath ends. With animations off (reduced motion) it's a still version of the same.
 */
@Composable
fun MindfulPause(request: PauseRequest, onOpen: () -> Unit, onCancel: () -> Unit) {
    BackHandler(onBack = onCancel)
    PauseLightBars()
    val view = LocalView.current
    val context = LocalContext.current
    val still = remember {
        runCatching { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
            .getOrDefault(false)
    }
    val scene = remember { BreathScene() }
    val haptics = remember(view) { BreathHaptics(context, view) }
    DisposableEffect(haptics) { onDispose { haptics.stop() } }

    val appear = remember { Animatable(0f) }
    val breath = remember { Animatable(0f) } // 0..1 in, 1..2 out
    val rest = remember { Animatable(0f) }
    val progress = remember { Animatable(0f) }
    var secondsLeft by remember { mutableIntStateOf(5) }
    var ready by remember { mutableStateOf(false) }

    LaunchedEffect(request) {
        ready = false
        breath.snapTo(0f)
        rest.snapTo(0f)
        progress.snapTo(0f)
        launch { appear.animateTo(1f, tween(if (still) 0 else 560, easing = FastOutSlowInEasing)) }
        if (!still) {
            // One clock for the whole scene, read only while drawing: frames redraw, nothing recomposes.
            launch {
                val start = withFrameNanos { it }
                while (isActive) withFrameNanos { scene.clock.floatValue = (it - start) / 1_000_000_000f }
            }
            launch {
                haptics.inhale(2500)
                breath.animateTo(1f, tween(2500, easing = PauseLungs))
                scene.release(1f)
                haptics.turn()
                breath.animateTo(2f, tween(2500, easing = PauseLungs))
            }
            launch { progress.animateTo(1f, tween(5000, easing = LinearEasing)) }
        } else {
            haptics.tick()
        }
        for (s in 5 downTo 1) {
            secondsLeft = s
            if (still) progress.snapTo((5 - s) / 5f)
            delay(1000)
        }
        secondsLeft = 0
        ready = true
        progress.snapTo(1f)
        haptics.ready()
        if (!still) {
            scene.release(0f)
            // Settle at a calm rest, where the orb keeps breathing gently.
            rest.animateTo(PauseRest, tween(1600, easing = FastOutSlowInEasing))
        }
    }

    val font = rememberGoogleFont("Outfit", "sans-serif-light", FontWeight.ExtraLight, FontWeight.Light, FontWeight.Normal, FontWeight.Medium)
    val word by remember {
        derivedStateOf {
            when {
                ready -> "Still want it?"
                still -> "Breathe slowly"
                breath.value < 1f -> "Breathe in"
                else -> "Breathe out"
            }
        }
    }
    // Read only inside draw/layer blocks, so the breath never recomposes the screen.
    val expandNow = remember(still) {
        { pauseExpand(still, breath.value, rest.value, scene.clock.floatValue) }
    }

    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = appear.value }
            .background(PauseNight)
            // Swallow taps so nothing underneath opens.
            .clickable(remember { MutableInteractionSource() }, null) {},
    ) {
        // The whole scene in one draw pass.
        Spacer(
            Modifier.fillMaxSize().drawBehind {
                with(scene) { drawScene(breath.value, expandNow(), progress.value, appear.value, ready, still) }
            },
        )

        PauseHeader(request, font, Modifier.align(Alignment.TopCenter))

        // The word, breathing with the orb, and a quiet countdown beneath it.
        Box(Modifier.align(Alignment.Center), contentAlignment = Alignment.Center) {
            PauseWord(word, font) { 0.97f + 0.06f * expandNow() }
            AnimatedContent(
                targetState = secondsLeft,
                transitionSpec = {
                    (fadeIn(tween(500, 150)) + slideInVertically(tween(600, 150)) { it / 3 }) togetherWith
                        (fadeOut(tween(350)) + slideOutVertically(tween(450)) { -it / 3 }) using SizeTransform(clip = false)
                },
                modifier = Modifier.offset(y = 46.dp),
                label = "pauseCountdown",
            ) { s ->
                Text(
                    if (s > 0) "$s" else " ",
                    style = TextStyle(
                        fontFamily = font, fontWeight = FontWeight.Light, fontSize = 15.sp, letterSpacing = 1.sp,
                        fontFeatureSettings = "tnum", color = Color.White.copy(alpha = 0.5f),
                    ),
                )
            }
        }

        // Bottom: the easy choice is the big one.
        val openAlpha by animateFloatAsState(if (ready) 0.9f else 0.26f, tween(if (still) 0 else 900), label = "pauseOpen")
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(horizontal = 28.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .clickable(onClick = onCancel),
                contentAlignment = Alignment.Center,
            ) {
                Text("Not now", style = TextStyle(fontFamily = font, fontWeight = FontWeight.Medium, fontSize = 17.sp, letterSpacing = 0.2.sp, color = PauseInk))
            }
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .graphicsLayer { alpha = openAlpha }
                    .clip(CircleShape)
                    .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                    .clickable(enabled = ready, onClick = onOpen),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "Open ${request.app.label} anyway",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 20.dp),
                    style = TextStyle(fontFamily = font, fontSize = 16.sp, letterSpacing = 0.2.sp, color = Color.White),
                )
            }
        }
    }
}

/** 0..1 size of the orb: the breath itself, then a calm rest with a slow idle swell. */
private fun pauseExpand(still: Boolean, phase: Float, rest: Float, t: Float): Float {
    if (still) return PauseRest
    val shape = if (phase <= 1f) phase else 2f - phase
    return max(shape, rest) + 0.035f * sin(t * 1.1f) * (rest / PauseRest)
}

/** Large, airy words that crossfade through a soft blur and swell a touch with the breath. */
@Composable
private fun PauseWord(word: String, font: FontFamily, scale: () -> Float) {
    AnimatedContent(
        targetState = word,
        transitionSpec = {
            (fadeIn(tween(800, 220)) + scaleIn(tween(1000, 220), initialScale = 0.92f)) togetherWith
                (fadeOut(tween(500)) + scaleOut(tween(600), targetScale = 1.06f)) using SizeTransform(clip = false)
        },
        label = "pauseWord",
    ) { w ->
        val blur by transition.animateFloat(
            transitionSpec = { tween(if (targetState == EnterExitState.Visible) 900 else 500) },
            label = "pauseWordBlur",
        ) { if (it == EnterExitState.Visible) 0f else 16f }
        Text(
            w,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .graphicsLayer {
                    val s = scale()
                    scaleX = s
                    scaleY = s
                    renderEffect = if (Build.VERSION.SDK_INT >= 31 && blur > 0.5f) BlurEffect(blur, blur, TileMode.Decal) else null
                }
                // Room for the blur to spread without being cut off.
                .padding(horizontal = 24.dp, vertical = 12.dp)
                .widthIn(max = 280.dp),
            style = TextStyle(
                fontFamily = font,
                fontWeight = FontWeight.ExtraLight,
                fontSize = 34.sp,
                lineHeight = 40.sp,
                letterSpacing = 0.4.sp,
                color = Color.White.copy(alpha = 0.95f),
                shadow = Shadow(Color(0xFF030814).copy(alpha = 0.7f), Offset(0f, 2f), 22f),
            ),
        )
    }
}

/** Which app, with a soft glow, and how many times you've reached for it today, as pips and words. */
@Composable
private fun PauseHeader(request: PauseRequest, font: FontFamily, modifier: Modifier) {
    val count = request.opensToday.coerceAtLeast(1)
    Column(
        modifier.fillMaxWidth().statusBarsPadding().padding(top = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(84.dp).drawWithCache {
                val glow = Brush.radialGradient(
                    0f to PauseMint.copy(alpha = 0.32f), 0.45f to PauseSky.copy(alpha = 0.12f), 1f to Color.Transparent,
                    radius = size.minDimension / 2,
                )
                onDrawBehind { drawCircle(glow, blendMode = BlendMode.Plus) }
            },
            contentAlignment = Alignment.Center,
        ) {
            AppIcon(request.app.entry, 48.dp, themed = false)
        }
        Text(
            request.app.label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 32.dp),
            style = TextStyle(fontFamily = font, fontWeight = FontWeight.Medium, fontSize = 18.sp, letterSpacing = 0.2.sp, color = Color.White),
        )
        Spacer(Modifier.height(10.dp))
        val pips = min(count, 12)
        Canvas(Modifier.size(width = (pips * 10).dp, height = 8.dp)) {
            val step = size.width / pips
            for (i in 0 until pips) {
                val p = Offset(step * (i + 0.5f), size.height / 2)
                if (i == pips - 1) {
                    drawCircle(PauseMint, 4.dp.toPx(), p, 0.25f, blendMode = BlendMode.Plus)
                    drawCircle(PauseMint, 2.6.dp.toPx(), p)
                } else {
                    drawCircle(Color.White, 2.2.dp.toPx(), p, 0.32f)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            pauseTimesLine(count),
            style = TextStyle(fontFamily = font, fontSize = 14.sp, letterSpacing = 0.3.sp, color = Color.White.copy(alpha = 0.62f)),
        )
    }
}

private fun pauseTimesLine(n: Int): String = when {
    n <= 1 -> "First time today"
    n >= 10 -> "${pauseOrdinal(n)} time today. That's a lot."
    else -> "${pauseOrdinal(n)} time today"
}

private fun pauseOrdinal(n: Int): String {
    val suffix = if (n % 100 in 11..13) "th" else when (n % 10) {
        1 -> "st"
        2 -> "nd"
        3 -> "rd"
        else -> "th"
    }
    return "$n$suffix"
}

/** The pause is a dark screen: light status and navigation bar icons while it's up, put back after. */
@Composable
private fun PauseLightBars() {
    val view = LocalView.current
    val activity = LocalActivity.current
    DisposableEffect(activity, view) {
        val previous = BarOverride.light.value
        BarOverride.light.value = false
        activity?.window?.let {
            WindowCompat.getInsetsController(it, view).apply {
                isAppearanceLightStatusBars = false
                isAppearanceLightNavigationBars = false
            }
        }
        onDispose { BarOverride.light.value = previous }
    }
}

/**
 * Breath haptics: a soft swell that rises through the inhale and falls away at the turn, using rich primitives where
 * the phone has them (and the app may vibrate), otherwise the plain ticks from before.
 */
private class BreathHaptics(private val context: Context, private val view: View) {
    private val vibrator: Vibrator? =
        if (Build.VERSION.SDK_INT >= 31) runCatching { context.getSystemService(VibratorManager::class.java)?.defaultVibrator }.getOrNull() else null

    private val rich: Boolean = Build.VERSION.SDK_INT >= 31 && runCatching { richSupported() }.getOrDefault(false)

    @RequiresApi(31)
    private fun richSupported(): Boolean {
        val v = vibrator ?: return false
        return v.hasVibrator() &&
            context.checkSelfPermission(Manifest.permission.VIBRATE) == PackageManager.PERMISSION_GRANTED &&
            v.areAllPrimitivesSupported(
                VibrationEffect.Composition.PRIMITIVE_SLOW_RISE,
                VibrationEffect.Composition.PRIMITIVE_QUICK_FALL,
                VibrationEffect.Composition.PRIMITIVE_TICK,
            )
    }

    /** A swell spread across an inhale of [ms]. */
    fun inhale(ms: Int) {
        if (rich && Build.VERSION.SDK_INT >= 31) {
            if (play { swell(ms) }) return
        }
        tick()
    }

    /** The turn from in to out. */
    fun turn() {
        if (rich && Build.VERSION.SDK_INT >= 31) {
            if (play { VibrationEffect.startComposition().addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_FALL, 0.55f).compose() }) return
        }
        tick()
    }

    /** The gate opens. */
    fun ready() {
        if (rich && Build.VERSION.SDK_INT >= 31) {
            if (play { VibrationEffect.startComposition().addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.4f).compose() }) return
        }
        tick()
    }

    fun tick() {
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    fun stop() {
        if (rich) runCatching { vibrator?.cancel() }
    }

    @RequiresApi(31)
    private fun swell(ms: Int): VibrationEffect {
        val v = vibrator!!
        val rise = v.getPrimitiveDurations(VibrationEffect.Composition.PRIMITIVE_SLOW_RISE).firstOrNull()?.coerceAtLeast(1) ?: 400
        // Three rises, each a little stronger, spaced to fill most of the inhale.
        val gap = ((ms * 0.9f - rise * 3) / 2).toInt().coerceIn(0, 900)
        return VibrationEffect.startComposition()
            .addPrimitive(VibrationEffect.Composition.PRIMITIVE_SLOW_RISE, 0.22f)
            .addPrimitive(VibrationEffect.Composition.PRIMITIVE_SLOW_RISE, 0.42f, gap)
            .addPrimitive(VibrationEffect.Composition.PRIMITIVE_SLOW_RISE, 0.68f, gap)
            .compose()
    }

    @RequiresApi(31)
    private inline fun play(effect: () -> VibrationEffect): Boolean = runCatching {
        val v = vibrator ?: return false
        val e = effect()
        if (Build.VERSION.SDK_INT >= 33) {
            v.vibrate(e, android.os.VibrationAttributes.createForUsage(android.os.VibrationAttributes.USAGE_TOUCH))
        } else {
            @Suppress("DEPRECATION")
            v.vibrate(e)
        }
        true
    }.getOrDefault(false)
}
