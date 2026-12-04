package app.kite.launcher.data

import android.app.WallpaperManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max

/**
 * Kite's own copy of the wallpaper, so Kite can draw it itself: pan it across pages, zoom it and blur it
 * with the drawer. Needed on phones whose wallpaper engine ignores launcher scroll offsets (Samsung One UI).
 * The image comes from the photo picker — no storage permission — and is also applied as the system
 * wallpaper so Material You colours and the lock screen match.
 *
 * Day & night: the user can keep one wallpaper for light mode and one for dark mode. Each is stored ready-sized;
 * when the phone's theme changes (see [refresh]) the matching one is copied in as the drawn wallpaper and set as
 * the system wallpaper — once: the last applied version is remembered, so resumes and repeated config changes
 * never re-write WallpaperManager (slow, and it wakes the whole system UI up).
 *
 * Live wallpapers (e.g. Fluid AI's own video wallpaper): when one is in use, Kite stops drawing its own copy so
 * the live one shows through, and day & night for pictures turns off so it can't paint over the live one.
 */
object WallpaperStore {
    private const val FILE = "kite_wallpaper.jpg"
    private const val PREFS = "fluid_wallpaper"
    private const val K_DAY_NIGHT = "day_night"
    private const val K_APPLIED = "applied"

    /** One side of a day & night pair. */
    enum class Slot(internal val file: String, internal val lockKey: String) {
        Light("kite_wallpaper_light.jpg", "lock_light"),
        Dark("kite_wallpaper_dark.jpg", "lock_dark"),
    }

    /** What a wallpaper is for: always ([Both]), or only light or dark mode. */
    enum class UseFor { Both, Light, Dark }

    /** For the picker: whether day & night is on and which sides are set. [version] changes whenever a side does. */
    data class DayNight(val on: Boolean, val hasLight: Boolean, val hasDark: Boolean, val version: Long)

    /** [sharp] lives on the GPU (uploaded once); [soft] is a small pre-blurred copy faded in for the blur. */
    data class Image(val sharp: ImageBitmap, val soft: ImageBitmap)

    private val _image = MutableStateFlow<Image?>(null)
    val image: StateFlow<Image?> = _image.asStateFlow()

    private val _dayNight = MutableStateFlow(DayNight(false, false, false, 0))
    val dayNight: StateFlow<DayNight> = _dayNight.asStateFlow()

    /** Every read/write of the files and of WallpaperManager goes through here, one at a time. */
    private val lock = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private const val KEY_SET_ID = "system_wallpaper_id"

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun slotFile(context: Context, slot: Slot) = File(context.filesDir, slot.file)

    fun isNight(context: Context, config: Configuration = context.applicationContext.resources.configuration) =
        (config.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    /**
     * True when a live wallpaper took over the home screen: our video one, or one the user picked after we
     * last set a picture. Some phones (Samsung) report a live "effect" service even for plain pictures, so a
     * live wallpaper that was already there when we set ours doesn't count.
     */
    fun liveWallpaperActive(context: Context): Boolean = runCatching {
        val wm = WallpaperManager.getInstance(context)
        val info = wm.wallpaperInfo ?: return@runCatching false
        if (info.component == app.kite.launcher.system.VideoWallpapers.component(context)) return@runCatching true
        val ours = prefs(context).getInt(KEY_SET_ID, -1)
        ours != -1 && wm.getWallpaperId(WallpaperManager.FLAG_SYSTEM) != ours
    }.getOrDefault(false)

    private fun prepare(bitmap: Bitmap): Image {
        // Contrast-aware icons read brightness from this software copy (the GPU copy can't be read back).
        WallpaperLuma.update(bitmap)
        // A soft copy: shrink hard, then scale back up with filtering — a smooth blur for almost nothing.
        val tiny = Bitmap.createScaledBitmap(bitmap, (bitmap.width / 18).coerceAtLeast(2), (bitmap.height / 18).coerceAtLeast(2), true)
        val soft = Bitmap.createScaledBitmap(tiny, (bitmap.width / 4).coerceAtLeast(2), (bitmap.height / 4).coerceAtLeast(2), true)
        fun gpu(b: Bitmap) = if (Build.VERSION.SDK_INT >= 26) b.copy(Bitmap.Config.HARDWARE, false) ?: b else b
        return Image(gpu(bitmap).asImageBitmap(), gpu(soft).asImageBitmap())
    }

    fun hasOwn(context: Context) = File(context.filesDir, FILE).exists()

    private fun publishDayNight(context: Context) {
        val p = prefs(context)
        val light = slotFile(context, Slot.Light)
        val dark = slotFile(context, Slot.Dark)
        _dayNight.value = DayNight(
            on = p.getBoolean(K_DAY_NIGHT, false),
            hasLight = light.exists(),
            hasDark = dark.exists(),
            version = (if (light.exists()) light.lastModified() else 0L) * 31 + (if (dark.exists()) dark.lastModified() else 0L),
        )
    }

    /** Loads the saved copy (call once at start). Also catches up with a theme change or a live wallpaper. */
    suspend fun load(context: Context) = withContext(Dispatchers.IO) {
        lock.withLock {
            publishDayNight(context)
            if (liveWallpaperActive(context)) {
                stopDrawingLocked(context)
                return@withLock
            }
            syncLocked(context)
            if (_image.value == null) {
                val file = File(context.filesDir, FILE)
                _image.value = if (file.exists()) runCatching { BitmapFactory.decodeFile(file.path)?.let(::prepare) }.getOrNull() else null
            }
        }
    }

    /**
     * Call when the launcher comes back to the front and when the configuration changes (dark mode on/off).
     * Cheap when nothing changed: a remembered key, no decoding and no WallpaperManager writes.
     */
    fun refresh(context: Context, config: Configuration? = null) {
        val app = context.applicationContext
        scope.launch(Dispatchers.IO) {
            lock.withLock {
                publishDayNight(app)
                if (liveWallpaperActive(app)) {
                    if (_image.value != null || hasOwn(app) || prefs(app).getBoolean(K_DAY_NIGHT, false)) stopDrawingLocked(app)
                    return@withLock
                }
                syncLocked(app, config)
            }
        }
    }

    /**
     * Copies a picked photo, sized for parallax (a bit taller and wider than the screen), applies it as the
     * system home wallpaper too, and starts drawing it. Turns day & night off: this one is for both.
     * Returns false if the image can't be read.
     */
    suspend fun use(context: Context, uri: Uri, alsoLockScreen: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        val sized = decodeSized(context, uri) ?: return@withContext false
        lock.withLock {
            File(context.filesDir, FILE).outputStream().use { sized.compress(Bitmap.CompressFormat.JPEG, 92, it) }
            _image.value = prepare(sized)
            setSystem(context, sized, alsoLockScreen)
            prefs(context).edit().putBoolean(K_DAY_NIGHT, false).remove(K_APPLIED).apply()
            Slot.entries.forEach { slotFile(context, it).delete() }
            publishDayNight(context)
        }
        true
    }

    /**
     * Sets a wallpaper for [useFor]: [UseFor.Both] is [use]; [UseFor.Light] / [UseFor.Dark] fills that side of the
     * day & night pair and turns day & night on. If the other side is empty, the wallpaper Fluid AI draws now
     * becomes it, so switching themes never leaves a gap. Shows at once only if it matches the current theme.
     */
    suspend fun useFor(context: Context, uri: Uri, useFor: UseFor, alsoLockScreen: Boolean = false): Boolean {
        if (useFor == UseFor.Both) return use(context, uri, alsoLockScreen)
        val slot = if (useFor == UseFor.Light) Slot.Light else Slot.Dark
        return withContext(Dispatchers.IO) {
            val sized = decodeSized(context, uri) ?: return@withContext false
            lock.withLock {
                val p = prefs(context)
                val other = if (slot == Slot.Light) Slot.Dark else Slot.Light
                val otherFile = slotFile(context, other)
                val current = File(context.filesDir, FILE)
                if (!otherFile.exists() && current.exists() && runCatching { current.copyTo(otherFile, overwrite = true) }.isSuccess) {
                    // That picture is already the system wallpaper: remember it as applied so nothing is re-set.
                    val edit = p.edit().putBoolean(other.lockKey, false)
                    if (other == slotFor(context, null)) edit.putString(K_APPLIED, appliedKey(other, otherFile, false))
                    edit.apply()
                }
                writeAtomically(slotFile(context, slot), sized)
                p.edit().putBoolean(slot.lockKey, alsoLockScreen).putBoolean(K_DAY_NIGHT, true).apply()
                publishDayNight(context)
                syncLocked(context)
            }
            true
        }
    }

    /** Sets both sides at once (the "Auto day & night" designs) and turns day & night on. */
    suspend fun usePair(context: Context, light: Uri, dark: Uri, alsoLockScreen: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        val day = decodeSized(context, light) ?: return@withContext false
        val night = decodeSized(context, dark) ?: return@withContext false
        lock.withLock {
            writeAtomically(slotFile(context, Slot.Light), day)
            writeAtomically(slotFile(context, Slot.Dark), night)
            day.recycle()
            night.recycle()
            prefs(context).edit()
                .putBoolean(Slot.Light.lockKey, alsoLockScreen)
                .putBoolean(Slot.Dark.lockKey, alsoLockScreen)
                .putBoolean(K_DAY_NIGHT, true)
                .apply()
            publishDayNight(context)
            syncLocked(context)
        }
        true
    }

    /** Turns day & night off; the wallpaper showing now stays. */
    suspend fun dayNightOff(context: Context) = withContext(Dispatchers.IO) {
        lock.withLock {
            prefs(context).edit().putBoolean(K_DAY_NIGHT, false).remove(K_APPLIED).apply()
            Slot.entries.forEach { slotFile(context, it).delete() }
            publishDayNight(context)
        }
    }

    private fun writeAtomically(file: File, bitmap: Bitmap) {
        val tmp = File(file.path + ".tmp")
        tmp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        if (!tmp.renameTo(file)) {
            tmp.copyTo(file, overwrite = true)
            tmp.delete()
        }
    }

    /**
     * Shows the side of the pair that matches the theme. Skips all work when that exact file (by name, time and
     * size, plus the lock-screen choice) was the last one applied. If the side for this theme is empty, nothing
     * changes. Must hold [lock]; runs on a background thread.
     */
    private fun syncLocked(context: Context, config: Configuration? = null) {
        val p = prefs(context)
        if (!p.getBoolean(K_DAY_NIGHT, false)) return
        val slot = slotFor(context, config)
        val file = slotFile(context, slot)
        if (!file.exists()) return
        val alsoLock = p.getBoolean(slot.lockKey, false)
        val key = appliedKey(slot, file, alsoLock)
        val main = File(context.filesDir, FILE)
        if (key == p.getString(K_APPLIED, null) && main.exists()) {
            // Already the system wallpaper; just make sure Kite draws it (first load after start).
            if (_image.value == null) _image.value = runCatching { BitmapFactory.decodeFile(main.path)?.let(::prepare) }.getOrNull()
            return
        }
        val bitmap = runCatching { BitmapFactory.decodeFile(file.path) }.getOrNull() ?: return
        runCatching { file.copyTo(main, overwrite = true) }
        _image.value = prepare(bitmap)
        setSystem(context, bitmap, alsoLock)
        p.edit().putString(K_APPLIED, key).apply()
    }

    private fun slotFor(context: Context, config: Configuration?): Slot {
        val night = if (config != null) isNight(context, config) else isNight(context)
        return if (night) Slot.Dark else Slot.Light
    }

    private fun appliedKey(slot: Slot, file: File, alsoLock: Boolean) = "${slot.name}:${file.lastModified()}:${file.length()}:$alsoLock"

    private fun setSystem(context: Context, bitmap: Bitmap, alsoLockScreen: Boolean) {
        runCatching {
            val wm = WallpaperManager.getInstance(context)
            if (Build.VERSION.SDK_INT >= 24) {
                val which = WallpaperManager.FLAG_SYSTEM or (if (alsoLockScreen) WallpaperManager.FLAG_LOCK else 0)
                wm.setBitmap(bitmap, null, true, which)
            } else {
                wm.setBitmap(bitmap)
            }
            // Remember which wallpaper is ours, so a later live wallpaper can be told apart (see liveWallpaperActive).
            prefs(context).edit().putInt(KEY_SET_ID, wm.getWallpaperId(WallpaperManager.FLAG_SYSTEM)).apply()
        }.onFailure { android.util.Log.w("Kite", "Couldn't set the system wallpaper", it) }
    }

    /** A live wallpaper took over: stop drawing ours and stop swapping pictures over it. Must hold [lock]. */
    private fun stopDrawingLocked(context: Context) {
        File(context.filesDir, FILE).delete()
        _image.value = null
        WallpaperLuma.update(null)
        prefs(context).edit().putBoolean(K_DAY_NIGHT, false).remove(K_APPLIED).apply()
        publishDayNight(context)
    }

    /** Decodes [uri] already sized for parallax (see [use]), or null if it can't be read. */
    private fun decodeSized(context: Context, uri: Uri): Bitmap? {
        val metrics = context.resources.displayMetrics
        val screenW = metrics.widthPixels.coerceAtLeast(1)
        val screenH = metrics.heightPixels.coerceAtLeast(1)
        // Enough pixels to cover the screen 1.3× wide (room to pan) and 1.12× tall (room to zoom).
        fun coverScale(w: Int, h: Int) = max(screenW * 1.3f / w, screenH * 1.12f / h)
        val decoded = runCatching { decode(context, uri, ::coverScale) }
            .onFailure { android.util.Log.w("Kite", "Moving wallpaper: can't decode the picked image", it) }
            .getOrNull() ?: return null
        var scale = coverScale(decoded.width, decoded.height)
        // Keep within what the GPU and WallpaperManager handle comfortably, without distorting the picture.
        scale = minOf(scale, 4096f / decoded.width, 4096f / decoded.height)
        val w = (decoded.width * scale).toInt().coerceAtLeast(1)
        val h = (decoded.height * scale).toInt().coerceAtLeast(1)
        return if (w != decoded.width || h != decoded.height) Bitmap.createScaledBitmap(decoded, w, h, true) else decoded
    }

    /**
     * Reads a picked image already shrunk close to the size Kite needs. Android 9+ uses ImageDecoder, which also
     * honours the photo's rotation (camera shots) and reads HEIC/AVIF; older phones fall back to BitmapFactory.
     */
    private fun decode(context: Context, uri: Uri, coverScale: (Int, Int) -> Float): Bitmap {
        if (Build.VERSION.SDK_INT >= 28) {
            val source = if (uri.scheme == "file") ImageDecoder.createSource(File(uri.path!!)) else ImageDecoder.createSource(context.contentResolver, uri)
            return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val s = coverScale(info.size.width, info.size.height).coerceAtMost(1f)
                decoder.setTargetSize((info.size.width * s).toInt().coerceAtLeast(1), (info.size.height * s).toInt().coerceAtLeast(1))
                // Software pixels: the bitmap is re-encoded to a file and handed to WallpaperManager.
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        // (With inJustDecodeBounds the decoder returns null by design — only the sizes are filled in.)
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "not an image" }
        var sample = 1
        val need = coverScale(bounds.outWidth, bounds.outHeight)
        while (need * sample * 2 <= 1f) sample *= 2
        return context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: error("decode failed")
    }

    /** Applies a picked photo even if the screen that asked goes away meanwhile. */
    fun apply(context: Context, uri: Uri, onDone: (Boolean) -> Unit) {
        val app = context.applicationContext
        scope.launch { onDone(use(app, uri)) }
    }

    /** Back to the phone's own wallpaper (Kite stops drawing one, and day & night turns off). */
    fun clear(context: Context) {
        File(context.filesDir, FILE).delete()
        _image.value = null
        WallpaperLuma.update(null)
        val app = context.applicationContext
        scope.launch { dayNightOff(app) }
    }
}
