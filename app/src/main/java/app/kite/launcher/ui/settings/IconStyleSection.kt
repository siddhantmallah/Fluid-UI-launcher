package app.kite.launcher.ui.settings

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kite.launcher.data.AppEntry
import app.kite.launcher.data.IconLook
import app.kite.launcher.kite
import app.kite.launcher.ui.components.AppIcon
import app.kite.launcher.ui.components.LocalIconOverrides

/** A few of your own apps (phone, messages, browser, camera when set) to preview icon styles with. */
@Composable
fun rememberSampleApps(count: Int = 3): List<AppEntry> {
    val context = LocalContext.current
    val repo = context.kite.apps
    val apps by repo.apps.collectAsStateWithLifecycle()
    return remember(apps) {
        val favorites = runCatching { repo.defaultFavoritePackages() }.getOrDefault(emptyList())
        val picked = favorites.mapNotNull { pkg -> apps.firstOrNull { it.packageName == pkg } }
        (picked + apps.filter { it !in picked }).distinctBy { it.packageName }.take(count)
    }
}

/** Icon style cards: each shows your own apps drawn in that style. */
@Composable
fun IconStylePicker(selected: IconLook, onSelect: (IconLook) -> Unit, modifier: Modifier = Modifier) {
    val samples = rememberSampleApps()
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            // The row scrolls: fade its far edge so the last card reads as "more this way", not cut off.
            .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val fade = 28.dp.toPx()
                drawRect(
                    androidx.compose.ui.graphics.Brush.horizontalGradient(
                        0f to androidx.compose.ui.graphics.Color.Black,
                        1f to androidx.compose.ui.graphics.Color.Transparent,
                        startX = size.width - fade,
                        endX = size.width,
                    ),
                    blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
                )
            }
            .horizontalScroll(rememberScrollState()),
    ) {
        IconLook.entries.forEach { look ->
            val on = look == selected
            val shape = RoundedCornerShape(20.dp)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clip(shape)
                    .border(if (on) 2.dp else 1.dp, if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, shape)
                    .clickable { onSelect(look) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                CompositionLocalProvider(LocalIconOverrides provides samples.associate { it.key to "look:${look.name}" }) {
                    Row(horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
                        samples.forEach { AppIcon(it, 34.dp, themed = false) }
                    }
                }
                Text(
                    look.label,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (on) MaterialTheme.colorScheme.primary else Color.Unspecified,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}
