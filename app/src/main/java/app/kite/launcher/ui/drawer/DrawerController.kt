package app.kite.launcher.ui.drawer

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Drives the app drawer: 0 = closed, 1 = fully open. Follows your finger and settles with a spring. */
@Stable
class DrawerController(private val scope: CoroutineScope) {
    var progress by mutableFloatStateOf(0f)
        private set

    var heightPx = 1f
    var flingThreshold = 1000f

    private var job: Job? = null

    /** Positive [dy] = finger moving down (closing). */
    fun dragBy(dy: Float) {
        job?.cancel()
        progress = (progress - dy / heightPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
    }

    /** [velocityY] in px/s, positive = downwards. Without a fling, it opens when it's at least [openFrom] of the way up. */
    fun settle(velocityY: Float, openFrom: Float = 0.5f) {
        val target = when {
            velocityY < -flingThreshold -> 1f
            velocityY > flingThreshold -> 0f
            progress > openFrom -> 1f
            else -> 0f
        }
        animateTo(target, -velocityY / heightPx.coerceAtLeast(1f))
    }

    fun animateTo(target: Float, velocity: Float = 0f) {
        job?.cancel()
        if (progress == target) return
        job = scope.launch {
            animate(
                initialValue = progress,
                targetValue = target,
                initialVelocity = velocity,
                // The default threshold (0.01) ends the spring 1% early: on a tall phone that's a 30 px jump as it lands.
                animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 620f, visibilityThreshold = 0.0008f),
            ) { value, _ -> progress = value.coerceIn(0f, 1f) }
        }
    }

    fun snapTo(value: Float) {
        job?.cancel()
        progress = value.coerceIn(0f, 1f)
    }

    /** Lets the app grid hand over-scroll at the top to the drawer, so pulling down closes it. */
    val nestedScroll = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (source == NestedScrollSource.UserInput && progress < 1f && available.y < 0f) {
                dragBy(available.y)
                return Offset(0f, available.y)
            }
            return Offset.Zero
        }

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (source == NestedScrollSource.UserInput && available.y > 0f) {
                dragBy(available.y)
                return Offset(0f, available.y)
            }
            return Offset.Zero
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            if (progress < 1f) {
                settle(available.y)
                return available
            }
            return Velocity.Zero
        }

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
            if (progress < 1f && abs(available.y) > 0f) settle(available.y)
            return Velocity.Zero
        }
    }
}
