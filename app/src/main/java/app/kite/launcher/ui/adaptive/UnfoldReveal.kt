package app.kite.launcher.ui.adaptive

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

/**
 * Opening a foldable: the home screen comes into focus as the screen opens. Right after the big screen takes over,
 * everything starts soft, dim and drawn in toward the fold, then sharpens and spreads out to the edges, following
 * the hinge as you open it (or on its own, a moment later, when there's no hinge sensor). Folding shut plays a
 * quicker version on the cover screen. Phones and tablets never see it, and it stops drawing once settled.
 */
@Composable
fun Modifier.unfoldReveal(): Modifier {
    val context = LocalContext.current
    val foldable = remember { DeviceGrid.isFoldable(context) }
    if (!foldable) return this

    val sw = LocalConfiguration.current.smallestScreenWidthDp
    val reveal = remember { Animatable(1f) }
    val last = remember { intArrayOf(sw) }
    // Coming back to home after unfolding inside another app shouldn't replay it: only react while home is showing.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val startedAt = remember { longArrayOf(SystemClock.uptimeMillis()) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_START) startedAt[0] = SystemClock.uptimeMillis() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(sw) {
        val before = last[0]
        last[0] = sw
        // The cover screen and the big screen differ by far more than any rotation or window resize.
        if (abs(sw - before) < 120) return@LaunchedEffect
        val visible = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        if (!visible || SystemClock.uptimeMillis() - startedAt[0] < 500) return@LaunchedEffect
        val opening = sw > before
        reveal.snapTo(0f)
        if (reducedMotion(context)) {
            reveal.animateTo(1f, tween(160))
            return@LaunchedEffect
        }
        if (opening) {
            // Follow the hinge while it is still opening; give up after a moment if it's held part-way.
            withTimeoutOrNull(1400) {
                hingeAngles(context)
                    .map { angle -> ((angle - 70f) / 100f).coerceIn(0f, 1f) }
                    .transformWhile { emit(it); it < 1f } // stop once it's flat
                    .collectLatest { target ->
                        if (target > reveal.value) reveal.animateTo(target, spring(dampingRatio = 1f, stiffness = 380f))
                    }
            }
        }
        reveal.animateTo(1f, spring(dampingRatio = 0.9f, stiffness = if (opening) 140f else 260f))
    }

    val moving by remember { derivedStateOf { reveal.value < 0.999f } }
    if (!moving) return this

    val layout by rememberUpdatedState(LocalWindowLayout.current)
    return this
        .drawWithContent {
            val p = reveal.value
            // The wallpaper is drawn by the system, so it dims rather than blurs.
            drawRect(Color.Black, alpha = 0.55f * (1f - p))
            drawContent()
            // A soft light along the fold that fades as the screen flattens.
            val fold = layout.bookFold
            if (fold != null && p < 1f) {
                val cx = fold.centerX
                val half = 6.dp.toPx() + 90.dp.toPx() * (1f - p)
                drawRect(
                    Brush.horizontalGradient(
                        listOf(Color.Transparent, Color.White.copy(alpha = 0.22f * (1f - p)), Color.Transparent),
                        startX = cx - half,
                        endX = cx + half,
                    ),
                    topLeft = Offset(cx - half, 0f),
                    size = Size(half * 2f, size.height),
                )
            }
        }
        .graphicsLayer {
            val p = reveal.value
            val blur = 26.dp.toPx() * (1f - p)
            renderEffect = if (Build.VERSION.SDK_INT >= 31 && blur > 0.5f) BlurEffect(blur, blur, TileMode.Decal) else null
            val s = 0.88f + 0.12f * p
            scaleX = s
            scaleY = s
            alpha = 0.2f + 0.8f * p
            // Grow out from the fold, so both halves spread toward their edges.
            val fold = layout.bookFold
            val pivotX = if (fold != null && size.width > 0f) (fold.centerX / size.width).coerceIn(0f, 1f) else 0.5f
            transformOrigin = TransformOrigin(pivotX, 0.5f)
        }
}

private fun reducedMotion(context: Context): Boolean = runCatching {
    android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
}.getOrDefault(false)

/** Hinge angle in degrees (0 shut, 180 flat) while collected; empty on phones without a hinge sensor. */
private fun hingeAngles(context: Context): Flow<Float> {
    if (Build.VERSION.SDK_INT < 30) return emptyFlow()
    val sm = context.getSystemService(SensorManager::class.java) ?: return emptyFlow()
    val sensor = runCatching { sm.getDefaultSensor(Sensor.TYPE_HINGE_ANGLE) }.getOrNull() ?: return emptyFlow()
    return callbackFlow {
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                event.values.firstOrNull()?.let { trySend(it) }
            }
            override fun onAccuracyChanged(s: Sensor?, accuracy: Int) = Unit
        }
        if (!sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)) close()
        awaitClose { sm.unregisterListener(listener) }
    }
}
