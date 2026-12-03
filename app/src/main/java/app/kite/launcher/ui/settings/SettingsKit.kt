package app.kite.launcher.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.kite.launcher.ui.fluid.LocalGlass

/** What's typed in the Settings search box; rows that don't match hide themselves. */
val LocalSettingsQuery = compositionLocalOf { "" }

@Composable
fun settingsMatch(vararg texts: String?): Boolean {
    val q = LocalSettingsQuery.current.trim()
    if (q.isEmpty()) return true
    // Spaces don't count inside a word match, so "backup" finds "Back up now" and "wall paper" finds "Wallpaper".
    val squashed = texts.map { it?.replace(" ", "") }
    return q.split(' ').filter { it.isNotBlank() }.all { word ->
        texts.any { it?.contains(word, ignoreCase = true) == true } || squashed.any { it?.contains(word, ignoreCase = true) == true }
    }
}

/** Each setting sits on its own soft rounded tile, like current Pixel and One UI settings. */
fun Modifier.settingsTile(): Modifier = composed {
    val glass = LocalGlass.current
    val base = MaterialTheme.colorScheme.surfaceContainer
    val shape = RoundedCornerShape(22.dp)
    this
        .padding(horizontal = 14.dp, vertical = 2.dp)
        .clip(shape)
        .background(if (glass.on) base.copy(alpha = (0.85f - 0.5f * glass.amount).coerceIn(0.3f, 1f)) else base)
        .then(
            if (glass.on) {
                // Glass tiles: a hairline rim that catches the light along the top edge, like iOS grouped glass.
                Modifier.border(
                    0.8.dp,
                    Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.45f), Color.White.copy(alpha = 0.06f), Color.White.copy(alpha = 0.16f)),
                    ),
                    shape,
                )
            } else {
                Modifier
            },
        )
}

/** Tonal colours for icon badges, picked per setting so the list reads at a glance. */
private val BadgeHues = listOf(
    Color(0xFF4C8DF6), Color(0xFF12A37F), Color(0xFFF29D38), Color(0xFFE5577E),
    Color(0xFF8E6CEF), Color(0xFF1DA1C8), Color(0xFF6BA539), Color(0xFFE0663D),
)

/** A round coloured badge holding a setting's icon. */
@Composable
fun IconBadge(icon: ImageVector, key: String) {
    val hue = BadgeHues[Math.floorMod(key.hashCode(), BadgeHues.size)]
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(if (dark) hue.copy(alpha = 0.26f) else hue.copy(alpha = 0.16f)),
    ) {
        Icon(icon, contentDescription = null, tint = if (dark) lighten(hue) else darken(hue), modifier = Modifier.size(22.dp))
    }
}

private fun lighten(c: Color) = Color(c.red + (1 - c.red) * 0.35f, c.green + (1 - c.green) * 0.35f, c.blue + (1 - c.blue) * 0.35f)
private fun darken(c: Color) = Color(c.red * 0.72f, c.green * 0.72f, c.blue * 0.72f)

/** Search box at the top of Settings. */
@Composable
fun SettingsSearchField(query: String, onQuery: (String) -> Unit) {
    TextField(
        value = query,
        onValueChange = onQuery,
        placeholder = { Text("Search settings") },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQuery("") }) { Icon(Icons.Rounded.Close, contentDescription = "Clear search") }
            }
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        shape = CircleShape,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
    )
}

/** Empty-result note for search. */
@Composable
fun SettingsNoResults() {
    Row(Modifier.padding(24.dp)) {
        Text("No settings match", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
