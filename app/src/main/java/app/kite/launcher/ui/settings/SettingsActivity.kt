package app.kite.launcher.ui.settings

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kite.launcher.data.Settings
import app.kite.launcher.kite
import app.kite.launcher.ui.theme.KiteTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

class SettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val prefs = kite.prefs
        // Tiny local file: reading it once up front avoids a flash of default values.
        val initial = runCatching { runBlocking { prefs.settings.first() } }.getOrDefault(Settings())
        setContent {
            val settings by prefs.settings.collectAsStateWithLifecycle(initial)
            KiteTheme(settings) {
                androidx.compose.runtime.CompositionLocalProvider(
                    app.kite.launcher.ui.fluid.LocalFluid provides settings.fluidDesign,
                    app.kite.launcher.ui.fluid.LocalPourIn provides androidx.compose.runtime.remember { app.kite.launcher.ui.fluid.PourIn() },
                ) { SettingsScreen(settings, onBack = ::finish) }
            }
        }
    }

    // Fluid dialogs pour out of the spot you tapped.
    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        if (ev.actionMasked == android.view.MotionEvent.ACTION_DOWN) {
            app.kite.launcher.ui.fluid.FluidTouch.last = androidx.compose.ui.geometry.Offset(ev.rawX, ev.rawY)
        }
        return super.dispatchTouchEvent(ev)
    }
}
