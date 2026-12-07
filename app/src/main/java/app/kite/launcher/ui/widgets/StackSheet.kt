package app.kite.launcher.ui.widgets

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import app.kite.launcher.ui.adaptive.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import app.kite.launcher.data.ItemType
import app.kite.launcher.data.StackChild
import app.kite.launcher.kite
import app.kite.launcher.system.SystemActions
import app.kite.launcher.ui.components.peakRefreshRate
import app.kite.launcher.ui.home.stackChildLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Binds an app widget picked for a stack: allocate an id → ask permission → its setup screen → [bind]'s
 * callback. Registered by the home screen, so the result still arrives after the sheet that asked closed.
 */
class WidgetBinder internal constructor(private val context: Context) {
    private class Pending(val id: Int, val info: AppWidgetProviderInfo, val onBound: (Int) -> Unit)

    private var pending: Pending? = null
    internal lateinit var bindLauncher: ActivityResultLauncher<Intent>
    internal lateinit var configureLauncher: ActivityResultLauncher<Intent>
    internal var activity: Activity? = null
    private val widgets get() = context.kite.widgets

    fun bind(info: AppWidgetProviderInfo, onBound: (Int) -> Unit) {
        cancel()
        val id = widgets.allocate()
        val p = Pending(id, info, onBound)
        pending = p
        val bound = runCatching { widgets.manager.bindAppWidgetIdIfAllowed(id, info.profile, info.provider, null) }.getOrDefault(false)
        if (bound) return configureOrFinish(p)
        val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile)
        try {
            bindLauncher.launch(intent)
        } catch (e: ActivityNotFoundException) {
            cancel()
            SystemActions.toast(context, "This phone doesn't allow adding that widget")
        }
    }

    internal fun onBindResult(ok: Boolean) {
        val p = pending ?: return
        if (ok) configureOrFinish(p) else cancel()
    }

    internal fun onConfigureResult(ok: Boolean) {
        val p = pending ?: return
        if (ok) finish(p) else cancel()
    }

    private fun configureOrFinish(p: Pending) {
        if (widgets.needsConfiguration(p.info)) {
            val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE).setComponent(p.info.configure).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, p.id)
            if (runCatching { configureLauncher.launch(intent) }.isSuccess) return
            // Not reachable directly (e.g. a work-profile widget): let the system open it, and add the widget
            // now — it fills itself in once its setup is done.
            runCatching { activity?.let { widgets.host.startAppWidgetConfigureActivityForResult(it, p.id, 0, REQUEST_CONFIGURE_ELSEWHERE, null) } }
        }
        finish(p)
    }

    private fun finish(p: Pending) {
        pending = null
        p.onBound(p.id)
    }

    private fun cancel() {
        pending?.let { widgets.delete(it.id) }
        pending = null
    }

    companion object {
        private const val REQUEST_CONFIGURE_ELSEWHERE = 0x4B2

        /** The home screen's binder (null while the home grid isn't showing). */
        var current: WidgetBinder? = null
            private set
    }

    @Composable
    internal fun Register() {
        bindLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { onBindResult(it.resultCode == Activity.RESULT_OK) }
        configureLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { onConfigureResult(it.resultCode == Activity.RESULT_OK) }
        activity = LocalContext.current as? Activity
        DisposableEffect(this) {
            current = this@WidgetBinder
            onDispose {
                if (current === this@WidgetBinder) current = null
                activity = null
            }
        }
    }
}

@Composable
fun rememberWidgetBinder(): WidgetBinder {
    val context = LocalContext.current
    val binder = remember { WidgetBinder(context.applicationContext) }
    binder.Register()
    return binder
}

/** A widget the stack sheet offers: one of Fluid AI's own, or an app's. */
private sealed interface StackOffer {
    data class Builtin(val widget: BuiltinWidget) : StackOffer
    data class Provider(val info: AppWidgetProviderInfo, val app: String, val exact: Boolean, val fits: Boolean) : StackOffer
}

/**
 * "Add to stack": widgets that fit a [w] × [h] footprint, with previews — Fluid AI's own first, then the ones
 * from your apps (those made for exactly this size at the top).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToStackSheet(
    w: Int,
    h: Int,
    have: List<StackChild>,
    cellWidthPx: Float,
    cellHeightPx: Float,
    cols: Int,
    rows: Int,
    onPickBuiltin: (ItemType) -> Unit,
    onPick: (AppWidgetProviderInfo) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val kite = context.kite
    val pm = context.packageManager
    val offers by produceState<List<StackOffer>?>(null, w, h) {
        value = withContext(Dispatchers.IO) {
            val labels = kite.apps.apps.value.associate { it.packageName to it.label }
            // Every widget can go in: one made for another size is shown at the stack's size, the way a stack on
            // iOS does it (only offering exact fits left most stacks with nothing to add).
            kite.widgets.providers()
                .map { info ->
                    val pkg = info.provider.packageName
                    val app = labels[pkg] ?: runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
                    StackOffer.Provider(
                        info, app,
                        exact = kite.widgets.span(info, cellWidthPx, cellHeightPx, cols, rows) == (w to h),
                        fits = kite.widgets.fitsFootprint(info, w, h, cellWidthPx, cellHeightPx, cols, rows),
                    )
                }
                .sortedWith(compareBy<StackOffer.Provider>({ !it.fits }, { !it.exact }, { it.app.lowercase() }, { it.info.loadLabel(pm) }))
        }
    }
    val builtins = builtinWidgets.filter { b -> have.none { it.type == b.type } }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), modifier = Modifier.peakRefreshRate()) {
        Column(Modifier.fillMaxHeight(0.88f)) {
            Text("Add to stack", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(horizontal = 24.dp))
            Text(
                "Pick any widget: it shows at $w × $h. Swipe up or down on the stack to flip between them.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 12.dp),
            )
            // Two columns of compact tiles: with one big card per widget, finding one meant scrolling for ages.
            val full: (LazyGridItemSpanScope.() -> GridItemSpan) = { GridItemSpan(maxLineSpan) }
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.weight(1f),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (builtins.isNotEmpty()) {
                    item("kiteTitle", span = full) { SectionTitle("Fluid AI") }
                    items(builtins, key = { "kite:${it.type}" }) { b -> BuiltinTile(b.icon, b.label) { onPickBuiltin(b.type) } }
                }
                val list = offers
                if (list == null) {
                    item("loading", span = full) { Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
                } else {
                    val providers = list.filterIsInstance<StackOffer.Provider>()
                    val fitting = providers.filter { it.fits }
                    val others = providers.filterNot { it.fits }
                    if (fitting.isNotEmpty()) {
                        item("apps", span = full) { SectionTitle("Made for this size") }
                        items(fitting, key = { "${it.info.provider.flattenToString()}#${it.info.profile.hashCode()}" }) { offer ->
                            ProviderCard(offer.info, offer.app) { onPick(offer.info) }
                        }
                    }
                    if (others.isNotEmpty()) {
                        item("more", span = full) { SectionTitle("More widgets", "Shown at $w × $h. Some may look cramped or roomy at this size.") }
                        items(others, key = { "${it.info.provider.flattenToString()}#${it.info.profile.hashCode()}" }) { offer ->
                            ProviderCard(offer.info, offer.app) { onPick(offer.info) }
                        }
                    }
                }
            }
            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        }
    }
}

@Composable
private fun ProviderCard(info: AppWidgetProviderInfo, app: String, onClick: () -> Unit) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val dpi = context.resources.displayMetrics.densityDpi
    val preview by produceState<ImageBitmap?>(null, info.provider) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val d = info.loadPreviewImage(context, dpi) ?: info.loadIcon(context, dpi)
                val iw = d.intrinsicWidth.coerceAtLeast(1)
                val ih = d.intrinsicHeight.coerceAtLeast(1)
                val scale = minOf(1f, 520f / maxOf(iw, ih))
                d.toBitmap((iw * scale).toInt().coerceAtLeast(1), (ih * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888).asImageBitmap()
            }.getOrNull()
        }
    }
    Surface(onClick = onClick, shape = RoundedCornerShape(20.dp), color = cs.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(12.dp)) {
            Box(Modifier.fillMaxWidth().height(96.dp), contentAlignment = Alignment.Center) {
                preview?.let { Image(it, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
            }
            Text(info.loadLabel(context.packageManager), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
            Text(app, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** One of Fluid AI's own widgets, as a tile the same height as an app widget's. */
@Composable
private fun BuiltinTile(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(onClick = onClick, shape = RoundedCornerShape(20.dp), color = cs.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(12.dp)) {
            Box(Modifier.fillMaxWidth().height(96.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.size(56.dp).clip(CircleShape).background(cs.primaryContainer), contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = cs.onPrimaryContainer, modifier = Modifier.size(28.dp))
                }
            }
            Text(label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
            Text("Fluid AI", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1)
        }
    }
}

@Composable
private fun SectionTitle(title: String, subtitle: String? = null) {
    Column(Modifier.padding(start = 8.dp, top = 8.dp, bottom = 2.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** "Edit stack": reorder the widgets (top of the list = first in the stack), or take one out. Changes apply at once. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditStackSheet(
    children: List<StackChild>,
    shown: Int,
    onChange: (List<StackChild>, Int) -> Unit,
    onAdd: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    // Local copy so the list reacts at once; the saved layout catches up a moment later.
    var list by remember { mutableStateOf(children) }
    var top by remember { mutableStateOf(children.getOrNull(shown)) }
    fun apply(next: List<StackChild>) {
        list = next
        val index = top?.let { next.indexOf(it) }?.takeIf { it >= 0 } ?: 0
        onChange(next, index)
        if (next.size < 2) onDismiss()
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), modifier = Modifier.peakRefreshRate()) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Text("Edit stack", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(horizontal = 8.dp))
            Text(
                "The first one is at the top. Removing a widget takes it off the home screen.",
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 12.dp),
            )
            list.forEachIndexed { i, child ->
                Surface(shape = RoundedCornerShape(20.dp), color = cs.surfaceContainerHigh, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)) {
                        if (child == top) Icon(Icons.Outlined.Visibility, contentDescription = "Showing now", tint = cs.primary, modifier = Modifier.size(18.dp).padding(end = 2.dp))
                        Text(
                            remember(child) { stackChildLabel(context, child) },
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(start = if (child == top) 8.dp else 0.dp),
                        )
                        IconButton(onClick = { apply(list.toMutableList().apply { add(i - 1, removeAt(i)) }) }, enabled = i > 0) {
                            Icon(Icons.Outlined.KeyboardArrowUp, contentDescription = "Move up")
                        }
                        IconButton(onClick = { apply(list.toMutableList().apply { add(i + 1, removeAt(i)) }) }, enabled = i < list.size - 1) {
                            Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = "Move down")
                        }
                        IconButton(onClick = {
                            if (child == top) top = list.getOrNull(if (i > 0) i - 1 else 1)
                            apply(list.toMutableList().apply { removeAt(i) })
                        }) {
                            Icon(Icons.Outlined.Close, contentDescription = "Remove from stack", tint = cs.error)
                        }
                    }
                }
            }
            Surface(onClick = onAdd, shape = RoundedCornerShape(20.dp), color = cs.primaryContainer, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text("Add a widget", style = MaterialTheme.typography.titleSmall, color = cs.onPrimaryContainer, modifier = Modifier.padding(16.dp))
            }
            Spacer(Modifier.height(16.dp))
            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        }
    }
}
