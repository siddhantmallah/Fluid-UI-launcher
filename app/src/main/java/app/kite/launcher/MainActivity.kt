package app.kite.launcher

import app.kite.launcher.ui.components.LocalIconPack
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.CompositionLocalProvider
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.lifecycle.Lifecycle
import app.kite.launcher.system.SystemActions
import app.kite.launcher.ui.LauncherRoot

/** The home screen. */
class MainActivity : ComponentActivity() {
    private val vm: LauncherViewModel by viewModels()
    private val widgets get() = kite.widgets

    /** A widget between "picked" and "placed" (waiting on permission or its setup screen). */
    private data class PendingWidget(val id: Int, val info: AppWidgetProviderInfo, val w: Int, val h: Int, val at: app.kite.launcher.data.Spot?)

    private var pending: PendingWidget? = null

    private val bindWidget = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val p = pending ?: return@registerForActivityResult
        if (result.resultCode == RESULT_OK) configureOrPlace(p) else cancelPending()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        // A home screen has nowhere to go back to. Panels register their own (higher-priority) handlers.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = Unit
        })
        setContent {
            val settings by vm.settings.collectAsStateWithLifecycle()
            val userData by vm.userData.collectAsStateWithLifecycle()
            CompositionLocalProvider(
                LocalIconPack provides settings.iconPack,
                app.kite.launcher.ui.components.LocalIconShape provides settings.iconShape,
                app.kite.launcher.ui.components.LocalThemeAllIcons provides settings.themeAllIcons,
                app.kite.launcher.ui.components.LocalIconLook provides settings.iconLook,
                app.kite.launcher.ui.components.LocalIconTone provides settings.iconTone,
                app.kite.launcher.ui.components.LocalIconOverrides provides userData.iconOverrides,
                app.kite.launcher.ui.components.LocalQuiet provides settings.quietMode,
                app.kite.launcher.ui.fluid.LocalGlass provides app.kite.launcher.ui.fluid.GlassLook(settings.liquidGlass, settings.glassAmount),
            ) {
                // Window size and fold posture, so home, drawer and sheets adapt to wide phones, foldables and tablets.
                app.kite.launcher.ui.adaptive.ProvideWindowLayout {
                    LauncherRoot(vm, onAddWidget = ::addWidget)
                }
            }
        }
    }

    // Fluid dialogs pour out of the spot you tapped.
    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        if (ev.actionMasked == android.view.MotionEvent.ACTION_DOWN) {
            app.kite.launcher.ui.fluid.FluidTouch.last = androidx.compose.ui.geometry.Offset(ev.rawX, ev.rawY)
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onStart() {
        super.onStart()
        widgets.startListening()
        vm.refreshUsage()
        kite.media.start()
        // Is a newer version waiting on Google Play? (At a Glance shows "Update available".)
        app.kite.launcher.update.PlayUpdates.check(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_HOME)) {
            // Home pressed: animate if we were already showing, snap if coming back from an app.
            vm.onHome(animate = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
        }
    }

    override fun onStop() {
        super.onStop()
        widgets.stopListening()
        // Come back to a clean home screen after opening an app.
        vm.onHome(animate = false)
    }

    override fun onDestroy() {
        super.onDestroy()
        widgets.releaseViews()
    }

    // ---- adding widgets: allocate id → ask permission to bind → run its setup screen → place ----------

    private fun addWidget(info: AppWidgetProviderInfo, w: Int, h: Int, at: app.kite.launcher.data.Spot?) {
        cancelPending()
        val id = widgets.allocate()
        val p = PendingWidget(id, info, w, h, at)
        pending = p
        val bound = runCatching { widgets.manager.bindAppWidgetIdIfAllowed(id, info.profile, info.provider, null) }.getOrDefault(false)
        if (bound) {
            configureOrPlace(p)
        } else {
            val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile)
            try {
                bindWidget.launch(intent)
            } catch (e: ActivityNotFoundException) {
                cancelPending()
                SystemActions.toast(this, "This phone doesn't allow adding that widget")
            }
        }
    }

    private fun configureOrPlace(p: PendingWidget) {
        if (widgets.needsConfiguration(p.info)) {
            try {
                widgets.host.startAppWidgetConfigureActivityForResult(this, p.id, 0, REQUEST_CONFIGURE, null)
                return
            } catch (e: Exception) {
                // Setup screen unavailable — place it anyway; most widgets cope.
            }
        }
        place(p)
    }

    private fun place(p: PendingWidget) {
        pending = null
        vm.addWidget(p.id, p.w, p.h, p.at)
    }

    private fun cancelPending() {
        pending?.let { widgets.delete(it.id) }
        pending = null
    }

    @Deprecated("Needed for AppWidgetHost.startAppWidgetConfigureActivityForResult")
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (app.kite.launcher.system.AppLock.onActivityResult(requestCode, resultCode)) return
        if (requestCode != REQUEST_CONFIGURE) return
        val p = pending ?: return
        if (resultCode == RESULT_OK) place(p) else cancelPending()
    }

    private companion object {
        const val REQUEST_CONFIGURE = 0x4B1
    }
}
