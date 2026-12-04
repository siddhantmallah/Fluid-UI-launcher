package app.kite.launcher.ui.components

import android.content.Context
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect

/** The system's "Remove animations" switch (animator duration scale 0). */
fun reducedMotion(context: Context): Boolean = runCatching {
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
}.getOrDefault(false)

/**
 * [reducedMotion], read again every time the screen comes back, so turning animations off in the phone's
 * accessibility settings takes effect as soon as you return home.
 */
@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    var reduced by remember(context) { mutableStateOf(reducedMotion(context)) }
    LifecycleResumeEffect(context) {
        reduced = reducedMotion(context)
        onPauseOrDispose { }
    }
    return reduced
}
