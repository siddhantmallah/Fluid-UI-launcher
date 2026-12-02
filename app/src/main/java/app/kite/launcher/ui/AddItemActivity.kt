package app.kite.launcher.ui

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.LauncherApps
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.lifecycleScope
import app.kite.launcher.data.HomeEditor
import app.kite.launcher.data.ItemType
import app.kite.launcher.data.Settings
import app.kite.launcher.kite
import app.kite.launcher.system.SystemActions
import app.kite.launcher.ui.theme.KiteTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

/**
 * Handles "Add to Home screen" requests from other apps — Chrome's website shortcuts, and apps that offer
 * to pin their widget. Only the default launcher receives these.
 */
class AddItemActivity : ComponentActivity() {
    private var request: LauncherApps.PinItemRequest? = null
    private var pendingWidgetId = -1
    private var pendingSpan = 1 to 1

    private val bindWidget = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) completeWidget() else cancelWidget()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val req = getSystemService(LauncherApps::class.java)?.getPinItemRequest(intent)
        if (req == null || !req.isValid) {
            finish()
            return
        }
        request = req
        val settings = runCatching { runBlocking { kite.prefs.settings.first() } }.getOrDefault(Settings())
        val shortcut = req.shortcutInfo
        val widget = req.getAppWidgetProviderInfo(this)

        setContent {
            KiteTheme(settings) {
                when {
                    shortcut != null -> AddDialog(
                        title = "Add to home screen?",
                        label = shortcut.shortLabel?.toString() ?: shortcut.longLabel?.toString().orEmpty(),
                        loadImage = {
                            getSystemService(LauncherApps::class.java)
                                ?.getShortcutIconDrawable(shortcut, resources.displayMetrics.densityDpi)
                                ?.toBitmap(192, 192)?.asImageBitmap()
                        },
                        onAdd = ::addShortcut,
                        onCancel = ::finish,
                    )
                    widget != null -> AddDialog(
                        title = "Add widget to home screen?",
                        label = widget.loadLabel(packageManager),
                        loadImage = {
                            (widget.loadPreviewImage(this, 0) ?: widget.loadIcon(this, 0))?.let { d ->
                                val w = d.intrinsicWidth.coerceIn(1, 720)
                                val h = d.intrinsicHeight.coerceIn(1, 720)
                                d.toBitmap(w, h).asImageBitmap()
                            }
                        },
                        onAdd = { addWidget(widget, settings) },
                        onCancel = ::finish,
                    )
                    else -> finish()
                }
            }
        }
    }

    private fun addShortcut() {
        val req = request ?: return finish()
        val shortcut = req.shortcutInfo ?: return finish()
        lifecycleScope.launch {
            // accept() pins it with the system for us.
            val accepted = runCatching { req.accept() }.getOrDefault(false)
            val placed = accepted && HomeEditor.addShortcut(kite, shortcut, alreadyPinned = true)
            if (!placed) SystemActions.toast(this@AddItemActivity, if (accepted) "No room on the home screen" else "Couldn't add the shortcut")
            finish()
        }
    }

    private fun addWidget(info: AppWidgetProviderInfo, settings: Settings) {
        val widgets = kite.widgets
        val metrics = resources.displayMetrics
        val cellW = metrics.widthPixels / settings.homeColumns.toFloat()
        val cellH = metrics.heightPixels * 0.72f / settings.homeRows
        pendingSpan = widgets.span(info, cellW, cellH, settings.homeColumns, settings.homeRows)
        pendingWidgetId = widgets.allocate()
        val bound = runCatching { widgets.manager.bindAppWidgetIdIfAllowed(pendingWidgetId, info.profile, info.provider, null) }.getOrDefault(false)
        if (bound) {
            completeWidget()
            return
        }
        val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingWidgetId)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile)
        try {
            bindWidget.launch(intent)
        } catch (e: ActivityNotFoundException) {
            cancelWidget()
        }
    }

    private fun completeWidget() {
        val req = request ?: return cancelWidget()
        val id = pendingWidgetId
        val accepted = runCatching { req.accept(Bundle().apply { putInt(AppWidgetManager.EXTRA_APPWIDGET_ID, id) }) }.getOrDefault(false)
        if (!accepted) return cancelWidget()
        lifecycleScope.launch {
            val placed = HomeEditor.add(kite, ItemType.Widget, id.toString(), pendingSpan.first, pendingSpan.second)
            if (!placed) {
                kite.widgets.delete(id)
                SystemActions.toast(this@AddItemActivity, "No room on the home screen")
            }
            finish()
        }
    }

    private fun cancelWidget() {
        if (pendingWidgetId != -1) kite.widgets.delete(pendingWidgetId)
        pendingWidgetId = -1
        finish()
    }
}

@Composable
private fun AddDialog(
    title: String,
    label: String,
    loadImage: () -> ImageBitmap?,
    onAdd: () -> Unit,
    onCancel: () -> Unit,
) {
    val image by produceState<ImageBitmap?>(null) { value = withContext(Dispatchers.IO) { runCatching(loadImage).getOrNull() } }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(title) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                image?.let {
                    Image(it, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.heightIn(max = 160.dp).size(if (it.width > it.height * 1.3f) 220.dp else 96.dp))
                }
                Text(label, style = MaterialTheme.typography.titleMedium)
                Text("Fluid AI will place it in the first free spot. Long-press it later to move it.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = onAdd) { Text("Add") } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancel") } },
    )
}
