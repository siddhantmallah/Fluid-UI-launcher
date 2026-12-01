package app.kite.launcher

import android.app.Application
import android.content.Context
import app.kite.launcher.data.AppRepository
import app.kite.launcher.data.Prefs
import app.kite.launcher.system.MediaWatcher
import app.kite.launcher.system.NotificationCenter
import app.kite.launcher.system.Torch
import app.kite.launcher.widgets.Widgets

class KiteApp : Application() {
    val prefs by lazy { Prefs(this) }
    val apps by lazy { AppRepository(this) }
    val torch by lazy { Torch(this) }
    val widgets by lazy { Widgets(this) }
    val media by lazy { MediaWatcher(this) }
    val notifications by lazy { NotificationCenter() }
}

val Context.kite: KiteApp get() = applicationContext as KiteApp
