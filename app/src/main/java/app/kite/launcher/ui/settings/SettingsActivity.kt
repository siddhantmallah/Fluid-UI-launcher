package app.kite.launcher.ui.settings

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kite.launcher.data.Settings
import app.kite.launcher.kite
import app.kite.launcher.ui.theme.KiteTheme

class SettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val prefs = kite.prefs
        setContent {
            // Draw nothing until the settings are read (a few ms), so there's no flash of default values. Never block
            // the main thread for them: a write waiting on the main thread at start-up would deadlock and freeze Settings.
            val loaded by prefs.settings.collectAsStateWithLifecycle<Settings?>(null)
            val settings = loaded ?: return@setContent
            androidx.compose.runtime.LaunchedEffect(settings.liquidGlass, settings.glassAmount) {
                applyGlass(settings.liquidGlass, settings.glassAmount)
            }
            KiteTheme(settings) {
                androidx.compose.runtime.CompositionLocalProvider(
                    app.kite.launcher.ui.fluid.LocalFluid provides (settings.fluidDesign && !app.kite.launcher.ui.components.rememberReducedMotion()),
                    app.kite.launcher.ui.components.LocalIconPack provides settings.iconPack,
                    app.kite.launcher.ui.components.LocalIconShape provides settings.iconShape,
                    app.kite.launcher.ui.components.LocalIconLook provides settings.iconLook,
                    app.kite.launcher.ui.fluid.LocalGlass provides app.kite.launcher.ui.fluid.GlassLook(settings.liquidGlass, settings.glassAmount),
                    app.kite.launcher.ui.components.LocalIconTone provides settings.iconTone,
                    app.kite.launcher.ui.fluid.LocalPourIn provides androidx.compose.runtime.remember { app.kite.launcher.ui.fluid.PourIn() },
                ) { app.kite.launcher.ui.adaptive.ProvideWindowLayout { SettingsScreen(settings, onBack = ::finish) } }
            }
        }
    }

    private var originalBackground: android.graphics.drawable.Drawable? = null

    /** Liquid Glass: Settings becomes see-through, blurring the home screen behind it (Android 12+). */
    private fun applyGlass(on: Boolean, amount: Float) {
        if (android.os.Build.VERSION.SDK_INT < 31) return
        val blurOk = getSystemService(android.view.WindowManager::class.java)?.isCrossWindowBlurEnabled == true
        val glass = on && blurOk
        if (originalBackground == null) originalBackground = window.decorView.background
        setTranslucent(glass)
        window.setBackgroundDrawable(if (glass) android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT) else originalBackground)
        if (glass) {
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            window.attributes = window.attributes.apply { blurBehindRadius = (24 + 56 * amount).toInt() }
        } else {
            window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
        }
    }

    // Fluid dialogs pour out of the spot you tapped.
    @Deprecated("Only used for the app lock prompt on Android 8 – 9")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        app.kite.launcher.system.AppLock.onActivityResult(requestCode, resultCode)
    }

    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        if (ev.actionMasked == android.view.MotionEvent.ACTION_DOWN) {
            app.kite.launcher.ui.fluid.FluidTouch.last = androidx.compose.ui.geometry.Offset(ev.rawX, ev.rawY)
        }
        return super.dispatchTouchEvent(ev)
    }
}
