package app.kite.launcher.system

import android.app.ActivityOptions
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What's playing on this phone right now (from any music, podcast or video app). */
data class NowPlaying(
    val title: String,
    val artist: String?,
    val packageName: String,
    val art: ImageBitmap?,
    val playing: Boolean,
)

/** Watches active media sessions and exposes the one that's playing (or was, in the last 10 minutes). */
class MediaWatcher(private val context: Context) {
    private val sessions = context.getSystemService(MediaSessionManager::class.java)
    private val listener = ComponentName(context, KiteNotificationListener::class.java)
    private val handler = Handler(Looper.getMainLooper())

    private val _state = MutableStateFlow<NowPlaying?>(null)
    val state: StateFlow<NowPlaying?> = _state.asStateFlow()

    private var controllers: List<MediaController> = emptyList()
    private val callbacks = mutableListOf<Pair<MediaController, MediaController.Callback>>()
    private var active: MediaController? = null
    private var lastPlayingAt = 0L
    private var watching = false
    private var lastArtKey: Any? = null
    private var lastArt: ImageBitmap? = null

    private val sessionsChanged = MediaSessionManager.OnActiveSessionsChangedListener { list ->
        setControllers(list.orEmpty())
    }

    fun hasAccess(): Boolean = NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    /** Safe to call repeatedly (e.g. every time the home screen shows). */
    fun start() {
        if (!hasAccess()) return
        if (watching) {
            recompute()
            return
        }
        runCatching {
            sessions.addOnActiveSessionsChangedListener(sessionsChanged, listener, handler)
            setControllers(sessions.getActiveSessions(listener))
            watching = true
        }
    }

    private fun setControllers(list: List<MediaController>) {
        callbacks.forEach { (c, cb) -> runCatching { c.unregisterCallback(cb) } }
        callbacks.clear()
        controllers = list
        list.forEach { c ->
            val cb = object : MediaController.Callback() {
                override fun onPlaybackStateChanged(state: PlaybackState?) = recompute()
                override fun onMetadataChanged(metadata: MediaMetadata?) = recompute()
                override fun onSessionDestroyed() = recompute()
            }
            c.registerCallback(cb, handler)
            callbacks += c to cb
        }
        recompute()
    }

    private fun MediaController.isPlaying(): Boolean {
        val s = playbackState?.state
        return s == PlaybackState.STATE_PLAYING || s == PlaybackState.STATE_BUFFERING
    }

    private fun recompute() {
        val now = SystemClock.elapsedRealtime()
        val playing = controllers.firstOrNull { it.isPlaying() }
        if (playing != null) lastPlayingAt = now
        // Keep showing a just-paused track for a while, like Pixel does.
        val controller = playing ?: active?.takeIf { a -> controllers.any { it.sessionToken == a.sessionToken } && now - lastPlayingAt < 10 * 60_000L }
        active = controller
        val metadata = controller?.metadata
        val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)?.takeIf { it.isNotBlank() }
        if (controller == null || metadata == null || title == null) {
            _state.value = null
            return
        }
        val artist = listOf(
            MediaMetadata.METADATA_KEY_ARTIST,
            MediaMetadata.METADATA_KEY_ALBUM_ARTIST,
            MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE,
        ).firstNotNullOfOrNull { key -> metadata.getString(key)?.takeIf { it.isNotBlank() } }
        val bitmap = metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        _state.value = NowPlaying(title, artist, controller.packageName, art(bitmap), controller.isPlaying())
    }

    private fun art(bitmap: Bitmap?): ImageBitmap? {
        if (bitmap == null) return null
        if (bitmap === lastArtKey) return lastArt
        lastArtKey = bitmap
        lastArt = runCatching { Bitmap.createScaledBitmap(bitmap, 128, 128, true).asImageBitmap() }.getOrNull()
        return lastArt
    }

    fun playPause() {
        val c = active ?: return
        if (c.isPlaying()) c.transportControls.pause() else c.transportControls.play()
    }

    fun next() {
        active?.transportControls?.skipToNext()
    }

    fun previous() {
        active?.transportControls?.skipToPrevious()
    }

    /**
     * Opens the player app on its "now playing" screen. A locked player asks for the unlock first, exactly like
     * opening it from its icon (media sessions listed here are always this profile's own).
     */
    fun open(context: Context) {
        val c = active ?: return
        val pm = context.packageManager
        val label = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(c.packageName, 0)).toString() }.getOrDefault(c.packageName)
        AppLock.open(AppLock.keyFor(c.packageName, android.os.Process.myUserHandle()), label) { openPlayer(context, c) }
    }

    private fun openPlayer(context: Context, c: MediaController) {
        val pending = c.sessionActivity
        val opened = pending != null && runCatching {
            if (Build.VERSION.SDK_INT >= 34) {
                @Suppress("DEPRECATION")
                val options = ActivityOptions.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                    .toBundle()
                pending.send(context, 0, null, null, null, null, options)
            } else {
                pending.send()
            }
        }.isSuccess
        if (!opened) context.packageManager.getLaunchIntentForPackage(c.packageName)?.let { SystemActions.start(context, it) }
    }

    fun openAccessSettings(context: Context) {
        val detail = if (Build.VERSION.SDK_INT >= 30) {
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, listener.flattenToString())
        } else {
            null
        }
        if (detail == null || !SystemActions.start(context, detail)) {
            SystemActions.start(context, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
    }
}
