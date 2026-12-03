package app.kite.launcher.system

import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder
import app.kite.launcher.data.WallpaperStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer

/**
 * The video wallpapers the user picked, kept in app storage (so the original can be deleted) with the sound
 * track removed. One video for both themes, or a light-mode and a dark-mode one; [VideoWallpaperService] plays
 * whichever matches the phone's theme and switches by itself — no WallpaperManager writes at all.
 */
object VideoWallpapers {
    private const val PREFS = "fluid_video_wallpaper"
    private const val K_LIGHT = "light"
    private const val K_DARK = "dark"
    private const val DIR = "video_wallpaper"

    /** Videos bigger than this aren't copied (storage, and a wallpaper doesn't need it). */
    const val MAX_BYTES = 400L * 1024 * 1024

    /** Which files are set; bumps on every change so playing engines switch at once. */
    data class Videos(val light: File?, val dark: File?) {
        val any: Boolean get() = light != null || dark != null
        val same: Boolean get() = light != null && light == dark
    }

    private val _state = MutableStateFlow(Videos(null, null))
    val state: StateFlow<Videos> = _state.asStateFlow()
    private val lock = Mutex()
    private var loaded = false

    enum class Failure { TooBig, Unreadable }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun dir(context: Context) = File(context.filesDir, DIR).apply { mkdirs() }

    fun component(context: Context) = ComponentName(context, VideoWallpaperService::class.java)

    /** True when our video wallpaper is the home screen wallpaper. */
    fun isActive(context: Context): Boolean = runCatching {
        WallpaperManager.getInstance(context).wallpaperInfo?.component == component(context)
    }.getOrDefault(false)

    /** Reads what's saved (cheap; once per process). */
    fun load(context: Context): Videos {
        if (!loaded) {
            val p = prefs(context)
            val d = dir(context)
            fun f(key: String) = p.getString(key, null)?.let { File(d, it) }?.takeIf { it.exists() }
            _state.value = Videos(f(K_LIGHT), f(K_DARK))
            loaded = true
        }
        return _state.value
    }

    /** The video for the given theme; falls back to the other one so the wallpaper is never blank. */
    fun fileFor(context: Context, night: Boolean): File? {
        val s = load(context)
        return if (night) s.dark ?: s.light else s.light ?: s.dark
    }

    /**
     * Copies a picked video into app storage for [useFor] — remuxed without its sound track when possible, a plain
     * copy otherwise. Returns null on success.
     */
    suspend fun save(context: Context, uri: Uri, useFor: WallpaperStore.UseFor): Failure? = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        lock.withLock {
            load(app)
            val d = dir(app)
            // Re-applying one we already keep: no copy needed.
            val existing = if (uri.scheme == "file") File(uri.path ?: "").takeIf { it.parentFile == d && it.exists() } else null
            val file = existing ?: run {
                val size = runCatching { app.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } }.getOrNull() ?: -1L
                if (size > MAX_BYTES) return@withLock Failure.TooBig
                val out = File(d, "v_${System.currentTimeMillis()}.mp4")
                val ok = runCatching { remuxWithoutAudio(app, uri, out) }
                    .onFailure { android.util.Log.i("Kite", "Video wallpaper: remux failed, copying as is", it) }
                    .getOrDefault(false)
                if (!ok) {
                    out.delete()
                    val copied = runCatching {
                        app.contentResolver.openInputStream(uri)?.use { input -> out.outputStream().use { input.copyTo(it) } } != null
                    }.getOrDefault(false)
                    val length = out.length()
                    if (!copied || length == 0L || length > MAX_BYTES) {
                        out.delete()
                        return@withLock if (length > MAX_BYTES) Failure.TooBig else Failure.Unreadable
                    }
                }
                if (!playable(out)) {
                    out.delete()
                    return@withLock Failure.Unreadable
                }
                out
            }
            val old = _state.value
            val next = when (useFor) {
                WallpaperStore.UseFor.Both -> Videos(file, file)
                WallpaperStore.UseFor.Light -> Videos(file, old.dark ?: old.light)
                WallpaperStore.UseFor.Dark -> Videos(old.light ?: old.dark, file)
            }
            prefs(app).edit().putString(K_LIGHT, next.light?.name).putString(K_DARK, next.dark?.name).apply()
            _state.value = next
            // Drop videos nothing points at any more.
            d.listFiles()?.filter { it != next.light && it != next.dark }?.forEach { it.delete() }
            null
        }
    }

    /** Asks Android to show its preview/confirm screen for our video wallpaper. False if the phone has none. */
    fun requestApply(context: Context): Boolean {
        val direct = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
            .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, component(context))
        if (SystemActions.start(context, direct)) return true
        return SystemActions.start(context, Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER))
    }

    /** A first frame at about [w]×[h], or null. Call off the main thread. */
    fun frame(context: Context, uri: Uri, w: Int, h: Int): Bitmap? = runCatching {
        val r = MediaMetadataRetriever()
        try {
            if (uri.scheme == "file") r.setDataSource(uri.path) else r.setDataSource(context, uri)
            if (Build.VERSION.SDK_INT >= 27) {
                r.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, w, h)
            } else {
                r.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)?.let { full ->
                    val s = maxOf(w / full.width.toFloat(), h / full.height.toFloat()).coerceAtMost(1f)
                    Bitmap.createScaledBitmap(full, (full.width * s).toInt().coerceAtLeast(1), (full.height * s).toInt().coerceAtLeast(1), true)
                }
            }
        } finally {
            runCatching { r.release() }
        }
    }.getOrNull()

    private fun playable(file: File): Boolean = runCatching {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(file.path)
            r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes"
        } finally {
            runCatching { r.release() }
        }
    }.getOrDefault(false)

    /** Copies only the video track into an MP4 (no re-encode). False if the format can't be muxed. */
    private fun remuxWithoutAudio(context: Context, uri: Uri, out: File): Boolean {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        try {
            extractor.setDataSource(context, uri, null)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
            } ?: return false
            val format = extractor.getTrackFormat(track)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return false
            val muxable = mime == MediaFormat.MIMETYPE_VIDEO_AVC || mime == MediaFormat.MIMETYPE_VIDEO_HEVC ||
                mime == MediaFormat.MIMETYPE_VIDEO_MPEG4 || mime == MediaFormat.MIMETYPE_VIDEO_H263 ||
                (Build.VERSION.SDK_INT >= 34 && mime == MediaFormat.MIMETYPE_VIDEO_AV1)
            if (!muxable) return false
            extractor.selectTrack(track)
            val m = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = m
            val rotation = runCatching {
                MediaMetadataRetriever().let { r ->
                    try {
                        r.setDataSource(context, uri)
                        r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull()
                    } finally {
                        runCatching { r.release() }
                    }
                }
            }.getOrNull() ?: 0
            m.setOrientationHint(rotation)
            val dst = m.addTrack(format)
            m.start()
            val size = if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) else 4 * 1024 * 1024
            val buffer = ByteBuffer.allocateDirect(size.coerceAtLeast(1024 * 1024))
            val info = MediaCodec.BufferInfo()
            var written = 0L
            while (true) {
                buffer.clear()
                val n = extractor.readSampleData(buffer, 0)
                if (n < 0) break
                info.offset = 0
                info.size = n
                info.presentationTimeUs = extractor.sampleTime
                @Suppress("WrongConstant")
                info.flags = if (extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                m.writeSampleData(dst, buffer, info)
                written += n
                if (written > MAX_BYTES) return false
                extractor.advance()
            }
            m.stop()
            return written > 0
        } finally {
            runCatching { muxer?.release() }
            extractor.release()
        }
    }
}

/**
 * Fluid AI's video wallpaper: plays the saved video muted and looping, centre-cropped onto the wallpaper surface
 * with the hardware decoder. Pauses whenever the wallpaper isn't visible, releases everything when the surface
 * goes, and swaps between the light- and dark-mode videos when the phone's theme changes.
 */
class VideoWallpaperService : WallpaperService() {
    private val engines = mutableSetOf<VideoEngine>()

    override fun onCreateEngine(): Engine = VideoEngine()

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        engines.forEach { it.reload() }
    }

    inner class VideoEngine : Engine() {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private var player: MediaPlayer? = null
        private var playing: File? = null
        private var prepared = false
        private var hasSurface = false

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            setTouchEventsEnabled(false)
            setOffsetNotificationsEnabled(false)
            engines += this
            VideoWallpapers.load(this@VideoWallpaperService)
            // A new video picked while we're running: switch to it.
            scope.launch { VideoWallpapers.state.drop(1).collect { reload() } }
        }

        override fun onSurfaceCreated(holder: SurfaceHolder) {
            super.onSurfaceCreated(holder)
            hasSurface = true
            reload()
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            hasSurface = false
            release()
            super.onSurfaceDestroyed(holder)
        }

        override fun onVisibilityChanged(visible: Boolean) {
            super.onVisibilityChanged(visible)
            if (visible) {
                // The theme may have flipped while we were hidden.
                if (wanted() != playing) reload() else if (prepared) runCatching { player?.start() }
            } else if (prepared) {
                runCatching { player?.pause() }
            }
        }

        override fun onDestroy() {
            engines -= this
            scope.cancel()
            release()
            super.onDestroy()
        }

        private fun night() = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

        private fun wanted(): File? = VideoWallpapers.fileFor(this@VideoWallpaperService, night())

        fun reload() {
            if (!hasSurface) return
            val file = wanted()
            if (file == playing && player != null) return
            release()
            if (file == null) {
                blank()
                return
            }
            playing = file
            val mp = MediaPlayer()
            player = mp
            try {
                mp.setSurface(surfaceHolder.surface)
                mp.setDataSource(file.path)
                mp.setVolume(0f, 0f)
                mp.isLooping = true
                mp.setOnPreparedListener {
                    if (player !== it) return@setOnPreparedListener
                    prepared = true
                    runCatching { it.setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING) }
                    if (isVisible) it.start()
                }
                mp.setOnErrorListener { _, what, extra ->
                    android.util.Log.w("Kite", "Video wallpaper error $what/$extra")
                    release()
                    blank()
                    true
                }
                mp.prepareAsync()
            } catch (e: Exception) {
                android.util.Log.w("Kite", "Video wallpaper: can't play $file", e)
                release()
                blank()
            }
        }

        private fun release() {
            prepared = false
            playing = null
            player?.let { runCatching { it.reset() }; runCatching { it.release() } }
            player = null
        }

        /** Nothing to play: a plain black frame rather than garbage. */
        private fun blank() {
            if (!hasSurface) return
            runCatching {
                val canvas = surfaceHolder.lockCanvas() ?: return
                canvas.drawColor(Color.BLACK)
                surfaceHolder.unlockCanvasAndPost(canvas)
            }
        }
    }
}
