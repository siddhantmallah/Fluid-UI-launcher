package app.kite.launcher.ui.components

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.preferredFrameRate

/**
 * Asks for the screen's peak refresh rate (e.g. 120 Hz) for everything drawn inside this modifier.
 *
 * Android 15+ phones with adaptive refresh (ARR) only give apps 60 Hz ("normal") or 90 Hz ("high") unless they
 * request an explicit rate. The request only applies on frames that actually redraw, so the screen can still
 * drop to a low rate while the home screen sits still — smooth when moving, frugal when idle.
 */
@Composable
fun Modifier.peakRefreshRate(): Modifier {
    if (Build.VERSION.SDK_INT < 35) return this // older Android already boosts to peak on touch
    val view = LocalView.current
    val peak = remember(view) {
        runCatching { view.display?.supportedModes?.maxOfOrNull { it.refreshRate } }.getOrNull() ?: 0f
    }
    return if (peak > 60f) this.preferredFrameRate(peak) else this
}
