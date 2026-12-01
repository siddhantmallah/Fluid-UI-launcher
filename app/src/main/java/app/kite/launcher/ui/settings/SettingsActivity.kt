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
            KiteTheme(settings) { SettingsScreen(settings, onBack = ::finish) }
        }
    }
}
