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

    override fun onCreate() {
        super.onCreate()
        app.kite.launcher.system.AppLock.start(this, prefs)
        // The accessibility helper reads the volume panel style from here.
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate).launch {
            prefs.settings.map { it.volumeStyle }.distinctUntilChanged().collect { app.kite.launcher.system.VolumePanel.style = it }
        }
    }
}

val Context.kite: KiteApp get() = applicationContext as KiteApp
