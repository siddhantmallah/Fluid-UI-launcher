package app.kite.launcher.ui.update

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import app.kite.launcher.BuildConfig
import app.kite.launcher.update.WhatsNew

/** Shown once after Google Play updates the app: what changed since the version you had. */
@Composable
fun WhatsNewSheet(entries: List<WhatsNew.ChangelogEntry>, onDismiss: () -> Unit, title: String = "What's new in Fluid AI Launcher ${BuildConfig.VERSION_NAME}") {
    GlassDialog(onDismiss) {
        Header(Icons.Outlined.AutoAwesome, title)
        Column(Modifier.padding(top = 4.dp).heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
            entries.forEach { entry ->
                Text(
                    "Version ${entry.version}" + (if (entry.date.isNotBlank()) " · ${entry.date}" else ""),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                )
                entry.items.forEach { NoteLine("- $it") }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.End) {
            Button(onClick = onDismiss) { Text("Got it") }
        }
    }
}

@Composable
private fun GlassDialog(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Dialog(onDismissRequest = onDismiss) {
        app.kite.launcher.ui.adaptive.KeepOffFold()
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(32.dp))
                .background(Brush.verticalGradient(listOf(cs.surfaceContainerHigh, cs.surfaceContainer)))
                .padding(24.dp),
        ) { content() }
    }
}

@Composable
private fun Header(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String) {
    val cs = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(40.dp).clip(CircleShape).background(Brush.linearGradient(listOf(cs.primary, cs.tertiary))),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, contentDescription = null, tint = cs.onPrimary, modifier = Modifier.size(22.dp)) }
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 14.dp))
    }
    Box(Modifier.padding(top = 10.dp))
}

/** One line of release notes; Markdown bullets and headings are shown simply. */
@Composable
private fun NoteLine(raw: String) {
    val line = raw.trim()
    when {
        line.startsWith("#") -> Text(
            line.trimStart('#').trim(),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
        )
        else -> Row(Modifier.padding(vertical = 3.dp)) {
            val bullet = line.startsWith("- ") || line.startsWith("* ")
            if (bullet) Text("•", color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(end = 8.dp))
            Text(
                (if (bullet) line.drop(2) else line).replace("**", ""),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
