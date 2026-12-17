package app.kite.launcher

import android.app.Application
import android.content.Context
import app.kite.launcher.data.AppRepository
import app.kite.launcher.data.Prefs
import app.kite.launcher.system.MediaWatcher
import app.kite.launcher.system.NotificationCenter
import app.kite.launcher.system.Torch
import app.kite.launcher.widgets.Widgets
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class KiteApp : Application() {
    val prefs by lazy { Prefs(this) }
    val apps by lazy { AppRepository(this) }
    val torch by lazy { Torch(this) }
    val widgets by lazy { Widgets(this) }
    val media by lazy { MediaWatcher(this) }
    val notifications by lazy { NotificationCenter() }
    /** Routes, timers and deliveries for At a Glance. */
    val live by lazy { app.kite.launcher.system.LiveNow() }

    override fun onCreate() {
        super.onCreate()
        // First: swaps in a pending restore before anything opens DataStore or SharedPreferences.
        app.kite.launcher.backup.Backup.onAppStart(this)
        app.kite.launcher.system.AppLock.start(this, prefs)
        // Phones without Google Play services: on-device AI stays off (rule-based) without ever calling AICore.
        app.kite.launcher.ai.KiteAI.attach(this)
        // The accessibility helper reads the volume panel style from here.
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate).launch {
            prefs.settings.map { it.volumeStyle }.distinctUntilChanged().collect { app.kite.launcher.system.VolumePanel.style = it }
        }
        // Day & night wallpapers, and stepping aside for a live (video) wallpaper: check each time the home
        // screen comes back. Cheap when nothing changed.
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: android.app.Activity) {
                if (activity is MainActivity) app.kite.launcher.data.WallpaperStore.refresh(this@KiteApp)
            }
            override fun onActivityCreated(activity: android.app.Activity, savedInstanceState: android.os.Bundle?) = Unit
            override fun onActivityStarted(activity: android.app.Activity) = Unit
            override fun onActivityPaused(activity: android.app.Activity) = Unit
            override fun onActivityStopped(activity: android.app.Activity) = Unit
            override fun onActivitySaveInstanceState(activity: android.app.Activity, outState: android.os.Bundle) = Unit
            override fun onActivityDestroyed(activity: android.app.Activity) = Unit
        })
    }

    /** Dark mode switched on or off (MainActivity handles uiMode itself, so this is where we hear about it). */
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        app.kite.launcher.data.WallpaperStore.refresh(this, newConfig)
    }
}

val Context.kite: KiteApp get() = applicationContext as KiteApp
