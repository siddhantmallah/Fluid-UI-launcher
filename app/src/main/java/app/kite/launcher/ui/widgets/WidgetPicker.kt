package app.kite.launcher.ui.widgets

import app.kite.launcher.ui.components.peakRefreshRate
import android.appwidget.AppWidgetProviderInfo
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Face
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import app.kite.launcher.ui.adaptive.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import app.kite.launcher.data.ItemType
import app.kite.launcher.kite
import app.kite.launcher.search.Matcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One of Fluid AI's own widgets, as the pickers show it. */
data class BuiltinWidget(val type: ItemType, val icon: ImageVector, val label: String, val description: String)

val builtinWidgets = listOf(
    BuiltinWidget(ItemType.Today, Icons.Outlined.AutoAwesome, "Today", "A fluid card that writes itself from your day"),
    BuiltinWidget(ItemType.Glance, Icons.Outlined.WbSunny, "At a Glance", "Date, weather, next event, alarms"),
    BuiltinWidget(ItemType.Clock, Icons.Outlined.Schedule, "Clock", "Big clock — resize it to any shape"),
    BuiltinWidget(ItemType.Health, Icons.Outlined.Speed, "System health", "Live CPU, GPU, memory, battery and heat"),
    // The pet is your buddy now (its ItemType stays Pet so saved layouts keep working).
    BuiltinWidget(ItemType.Pet, Icons.Outlined.Face, "Buddy", "Mika or Tetsu, living on your home screen"),
)

fun builtinLabel(type: ItemType): String = builtinWidgets.firstOrNull { it.type == type }?.label ?: "Widget"

private data class WidgetGroup(val key: String, val packageName: String, val label: String, val widgets: List<AppWidgetProviderInfo>)

/** Pixel-style widget list: Kite's own widgets first, then every app's, grouped and expandable. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WidgetPicker(
    spanOf: (AppWidgetProviderInfo) -> Pair<Int, Int>,
    onPickBuiltin: (ItemType) -> Unit,
    onPick: (AppWidgetProviderInfo, Int, Int) -> Unit,
    onDismiss: () -> Unit,
    /** Only this app's widgets (Pixel's "Widgets" in the app's long-press menu). */
    onlyApp: Pair<String, android.os.UserHandle>? = null,
    title: String = "Widgets",
) {
    val context = LocalContext.current
    val kite = context.kite
    val pm = context.packageManager
    var query by remember { mutableStateOf("") }
    var expanded by remember { mutableStateOf<String?>(null) }

    val groups by produceState<List<WidgetGroup>?>(null) {
        value = withContext(Dispatchers.IO) {
            val appLabels = kite.apps.apps.value.associate { it.packageName to it.label }
            kite.widgets.providers()
                .filter { onlyApp == null || (it.provider.packageName == onlyApp.first && it.profile == onlyApp.second) }
                .groupBy { "${it.provider.packageName}#${it.profile.hashCode()}" }
                .map { (key, list) ->
                    val pkg = list.first().provider.packageName
                    val label = appLabels[pkg] ?: runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
                    WidgetGroup(key, pkg, label, list.sortedBy { it.loadLabel(pm) })
                }
                .sortedBy { it.label.lowercase() }
        }
    }
    val shown = remember(groups, query) {
        val all = groups.orEmpty()
        if (query.isBlank()) all
        else Matcher.rank(all, query, label = { g -> g.label + " " + g.widgets.joinToString(" ") { it.loadLabel(pm) } })
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), modifier = Modifier.peakRefreshRate()) {
        Column(Modifier.fillMaxHeight(0.92f)) {
            Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(horizontal = 24.dp))
            if (onlyApp == null) SearchField(query, { query = it }, Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
            else Spacer(Modifier.height(12.dp))
            LazyColumn(Modifier.weight(1f)) {
                if (query.isBlank() && onlyApp == null) {
                    item("kite") {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Fluid AI", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 8.dp, bottom = 4.dp))
                            builtinWidgets.forEach { b -> BuiltinCard(b.icon, b.label, b.description) { onPickBuiltin(b.type) } }
                        }
                    }
                }
                if (groups == null) {
                    item("loading") {
                        Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    }
                }
                items(shown, key = { it.key }) { group ->
                    val open = expanded == group.key || query.isNotBlank() || onlyApp != null
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                        GroupHeader(group, open) { expanded = if (expanded == group.key) null else group.key }
                        if (open) {
                            group.widgets.forEach { info ->
                                val (w, h) = spanOf(info)
                                WidgetCard(info, w, h) { onPick(info, w, h) }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        }
    }
}

@Composable
private fun SearchField(query: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Surface(shape = CircleShape, color = cs.surfaceContainerHighest, modifier = modifier.fillMaxWidth().height(48.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp)) {
            Icon(Icons.Rounded.Search, contentDescription = null, tint = cs.onSurfaceVariant)
            Box(Modifier.weight(1f).padding(start = 12.dp)) {
                if (query.isEmpty()) Text("Search widgets", style = MaterialTheme.typography.bodyLarge, color = cs.onSurfaceVariant)
                BasicTextField(
                    value = query,
                    onValueChange = onChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = cs.onSurface),
                    cursorBrush = SolidColor(cs.primary),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
internal fun BuiltinCard(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(onClick = onClick, shape = RoundedCornerShape(24.dp), color = cs.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(16.dp)) {
            Box(Modifier.size(44.dp).clip(CircleShape).background(cs.primaryContainer), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = cs.onPrimaryContainer)
            }
            Column(Modifier.padding(start = 16.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun GroupHeader(group: WidgetGroup, open: Boolean, onClick: () -> Unit) {
    val context = LocalContext.current
    val px = with(LocalDensity.current) { 36.dp.roundToPx() }
    val icon by produceState<ImageBitmap?>(null, group.packageName) {
        value = withContext(Dispatchers.IO) {
            runCatching { context.packageManager.getApplicationIcon(group.packageName).toBitmap(px, px).asImageBitmap() }.getOrNull()
        }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
    ) {
        Box(Modifier.size(36.dp)) { icon?.let { Image(it, contentDescription = null) } }
        Column(Modifier.weight(1f).padding(start = 16.dp)) {
            Text(group.label, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (group.widgets.size == 1) "1 widget" else "${group.widgets.size} widgets",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, contentDescription = if (open) "Collapse" else "Expand")
    }
}

@Composable
private fun WidgetCard(info: AppWidgetProviderInfo, w: Int, h: Int, onClick: () -> Unit) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val density = context.resources.displayMetrics.densityDpi
    val preview by produceState<ImageBitmap?>(null, info.provider) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val drawable = info.loadPreviewImage(context, density) ?: info.loadIcon(context, density)
                val iw = drawable.intrinsicWidth.coerceAtLeast(1)
                val ih = drawable.intrinsicHeight.coerceAtLeast(1)
                val scale = minOf(1f, 720f / maxOf(iw, ih))
                drawable.toBitmap((iw * scale).toInt().coerceAtLeast(1), (ih * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888).asImageBitmap()
            }.getOrNull()
        }
    }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        color = cs.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(16.dp)) {
            Box(Modifier.fillMaxWidth().heightIn(min = 80.dp, max = 180.dp), contentAlignment = Alignment.Center) {
                preview?.let { Image(it, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.heightIn(max = 180.dp)) }
            }
            Text(
                info.loadLabel(context.packageManager),
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 10.dp),
            )
            Text("$w × $h", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        }
    }
}
