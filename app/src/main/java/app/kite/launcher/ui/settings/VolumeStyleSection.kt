package app.kite.launcher.ui.settings

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.kite.launcher.data.Keys
import app.kite.launcher.kite
import app.kite.launcher.system.KiteAccessibilityService
import app.kite.launcher.system.VolumeStyle
import kotlinx.coroutines.launch

/** Volume panel style chips. Picking one shows that panel right away (when the helper is on). */
@Composable
fun VolumeStyleSection(selected: VolumeStyle, helperOn: Boolean, onNeedHelper: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    if (!settingsMatch("Volume panel", "iOS Pixel One UI ColorOS HarmonyOS HyperOS sound")) return
    Column(Modifier.settingsTile().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Icons.AutoMirrored.Outlined.VolumeUp, "Volume panel")
            Column(Modifier.padding(start = 16.dp)) {
                Text("Volume panel", style = MaterialTheme.typography.bodyLarge)
                Text(
                    when {
                        selected == VolumeStyle.System -> "Restyle the panel you see when you press the volume keys"
                        !helperOn -> "Needs \"Fluid AI gestures\" in Accessibility — tap a style to set up"
                        else -> "${selected.label} style · press a volume key to see it"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        // Wraps onto a second line instead of scrolling off the edge of the card.
        @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(start = 56.dp, top = 8.dp, end = 8.dp),
        ) {
            VolumeStyle.entries.forEach { style ->
                FilterChip(
                    selected = style == selected,
                    onClick = {
                        scope.launch {
                            context.kite.prefs.put(Keys.volumeStyle, style.name)
                            if (style != VolumeStyle.System) {
                                if (helperOn) KiteAccessibilityService.previewVolume(style) else onNeedHelper()
                            }
                        }
                    },
                    label = { Text(style.label) },
                )
            }
        }
    }
}
