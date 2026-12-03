package app.kite.launcher.ui.menu

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import app.kite.launcher.ui.adaptive.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.kite.launcher.AppItem
import app.kite.launcher.LauncherViewModel
import app.kite.launcher.data.IconLook
import app.kite.launcher.kite
import app.kite.launcher.ui.components.AppIcon
import app.kite.launcher.ui.components.LocalIconOverrides
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val MadeColors = listOf(
    0xFF1F2937, 0xFF3D5AFE, 0xFF00897B, 0xFF2E7D32, 0xFFF9A825, 0xFFEF6C00, 0xFFD81B60, 0xFF8E24AA, 0xFFF5F5F4,
).map { it.toInt() }

/**
 * "Change icon": pick a built-in style for just this app, use a photo, or make one from letters or an emoji.
 * Works for every app, including ones no icon pack covers.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChangeIconSheet(app: AppItem, vm: LauncherViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val current = LocalIconOverrides.current[app.key]
    var text by remember { mutableStateOf(app.label.take(1).uppercase()) }
    var color by remember { mutableIntStateOf(MadeColors[1]) }

    fun choose(spec: String?) {
        vm.setIconOverride(app, spec)
        onDismiss()
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val name = withContext(Dispatchers.IO) {
                runCatching {
                    val source = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } ?: return@runCatching null
                    val side = minOf(source.width, source.height)
                    val square = Bitmap.createBitmap(source, (source.width - side) / 2, (source.height - side) / 2, side, side)
                    val scaled = Bitmap.createScaledBitmap(square, 256, 256, true)
                    val file = File(context.kite.apps.customIconDir, "${app.key.hashCode().toUInt()}-${System.currentTimeMillis()}.png")
                    file.outputStream().use { scaled.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    file.name
                }.getOrNull()
            }
            if (name != null) choose("photo:$name")
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 24.dp)) {
            Text("Icon for ${app.label}", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Pick a style for just this app, or make your own.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 16.dp),
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState()),
            ) {
                IconLook.entries.forEach { look ->
                    val spec = "look:${look.name}"
                    StyleChoice(app, spec, look.label, selected = current == spec) { choose(spec) }
                }
            }

            Spacer(Modifier.height(20.dp))
            Text("Make one", style = MaterialTheme.typography.titleMedium)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 10.dp)) {
                val spec = "make:${color.toLong() and 0xFFFFFFFFL}:${text.trim()}"
                Box(Modifier.size(64.dp)) {
                    CompositionLocalProvider(LocalIconOverrides provides mapOf(app.key to spec)) {
                        AppIcon(app.entry, 64.dp, themed = false)
                    }
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { v -> text = v.take(3) },
                    label = { Text("Letters or emoji") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp),
                )
                FilledTonalButton(onClick = { choose(spec) }, enabled = text.isNotBlank()) { Text("Use") }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .padding(top = 12.dp)
                    .horizontalScroll(rememberScrollState()),
            ) {
                MadeColors.forEach { c ->
                    Box(
                        Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(Color(c))
                            .border(if (c == color) 3.dp else 1.dp, if (c == color) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape)
                            .clickable { color = c },
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 20.dp, bottom = 8.dp)) {
                OutlinedButton(onClick = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                    Icon(Icons.Outlined.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Use a photo")
                }
                if (current != null) {
                    OutlinedButton(onClick = { choose(null) }) {
                        Icon(Icons.Outlined.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Reset")
                    }
                }
            }
        }
        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
    }
}

@Composable
private fun StyleChoice(app: AppItem, spec: String, label: String, selected: Boolean, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .border(if (selected) 2.dp else 0.dp, if (selected) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(8.dp),
    ) {
        CompositionLocalProvider(LocalIconOverrides provides mapOf(app.key to spec)) {
            AppIcon(app.entry, 56.dp, themed = false)
        }
        Text(label, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
    }
}
