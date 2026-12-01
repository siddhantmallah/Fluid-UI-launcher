package app.kite.launcher.ui.update

import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kite.launcher.BuildConfig
import app.kite.launcher.update.Updater
import kotlinx.coroutines.launch

/** "Kite x.y is available" — release notes, then download + install with progress. */
@Composable
fun UpdateSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by Updater.state.collectAsStateWithLifecycle()
    val release = when (val s = state) {
        is Updater.State.Available -> s.release
        is Updater.State.Downloading -> s.release
        is Updater.State.Installing -> s.release
        is Updater.State.Failed -> s.release
        else -> null
    }
    GlassDialog(onDismiss) {
        Header(Icons.Outlined.SystemUpdate, if (release != null) "Kite ${release.version} is ready" else "Kite ${BuildConfig.VERSION_NAME}")
        when (val s = state) {
            Updater.State.Checking -> Body("Checking for updates…")
            is Updater.State.UpToDate -> Body("You're on the latest version.")
            Updater.State.Idle -> Body("Tap Check to look for a new version.")
            else -> Unit
        }
        if (release != null) {
            Text(
                "You have ${BuildConfig.VERSION_NAME}" + (if (release.apkSize > 0) " · download ${"%.1f".format(release.apkSize / 1_048_576f)} MB" else ""),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (release.notes.isNotBlank()) {
                Column(Modifier.padding(top = 12.dp).heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
                    release.notes.lines().filter { it.isNotBlank() }.forEach { line -> NoteLine(line) }
                }
            }
        }
        val s = state
        if (s is Updater.State.Downloading) {
            val p by animateFloatAsState(s.progress, label = "download")
            LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth().padding(top = 16.dp).clip(CircleShape))
            Body("Downloading… ${(s.progress * 100).toInt()}%")
        }
        if (s is Updater.State.Installing) Body("Opening the installer — confirm to update. Kite will restart.")
        if (s is Updater.State.Failed) Body(s.message, error = true)

        Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onDismiss) { Text(if (release != null) "Later" else "Close") }
            when {
                release != null && s !is Updater.State.Downloading && s !is Updater.State.Installing ->
                    Button(onClick = { scope.launch { Updater.downloadAndInstall(context, release) } }) { Text("Update") }
                release == null && s !is Updater.State.Checking ->
                    Button(onClick = { scope.launch { Updater.check(context) } }) { Text("Check") }
            }
        }
    }
}

/** Shown once after Kite updates: what changed since the version you had. */
@Composable
fun WhatsNewSheet(entries: List<Updater.ChangelogEntry>, onDismiss: () -> Unit, title: String = "What's new in Kite ${BuildConfig.VERSION_NAME}") {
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

@Composable
private fun Body(text: String, error: Boolean = false) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp),
    )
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
