package app.kite.launcher.data

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max

/**
 * Kite's own copy of the wallpaper, so Kite can draw it itself: pan it across pages, zoom it and blur it
 * with the drawer. Needed on phones whose wallpaper engine ignores launcher scroll offsets (Samsung One UI).
 * The image comes from the photo picker — no storage permission — and is also applied as the system
 * wallpaper so Material You colours and the lock screen match.
 */
object WallpaperStore {
    private const val FILE = "kite_wallpaper.jpg"

    /** [sharp] lives on the GPU (uploaded once); [soft] is a small pre-blurred copy faded in for the blur. */
    data class Image(val sharp: ImageBitmap, val soft: ImageBitmap)

    private val _image = MutableStateFlow<Image?>(null)
    val image: StateFlow<Image?> = _image.asStateFlow()

    private fun prepare(bitmap: Bitmap): Image {
        // A soft copy: shrink hard, then scale back up with filtering — a smooth blur for almost nothing.
        val tiny = Bitmap.createScaledBitmap(bitmap, (bitmap.width / 18).coerceAtLeast(2), (bitmap.height / 18).coerceAtLeast(2), true)
        val soft = Bitmap.createScaledBitmap(tiny, (bitmap.width / 4).coerceAtLeast(2), (bitmap.height / 4).coerceAtLeast(2), true)
        fun gpu(b: Bitmap) = if (Build.VERSION.SDK_INT >= 26) b.copy(Bitmap.Config.HARDWARE, false) ?: b else b
        return Image(gpu(bitmap).asImageBitmap(), gpu(soft).asImageBitmap())
    }

    fun hasOwn(context: Context) = File(context.filesDir, FILE).exists()

    /** Loads the saved copy (call once at start). */
    suspend fun load(context: Context) = withContext(Dispatchers.IO) {
        val file = File(context.filesDir, FILE)
        _image.value = if (file.exists()) runCatching { BitmapFactory.decodeFile(file.path)?.let(::prepare) }.getOrNull() else null
    }

    /**
     * Copies a picked photo, sized for parallax (a bit taller and wider than the screen), applies it as the
     * system home wallpaper too, and starts drawing it. Returns false if the image can't be read.
     */
    suspend fun use(context: Context, uri: Uri, alsoLockScreen: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        val metrics = context.resources.displayMetrics
        val screenW = metrics.widthPixels.coerceAtLeast(1)
        val screenH = metrics.heightPixels.coerceAtLeast(1)
        // Enough pixels to cover the screen 1.3× wide (room to pan) and 1.12× tall (room to zoom).
        fun coverScale(w: Int, h: Int) = max(screenW * 1.3f / w, screenH * 1.12f / h)
        val decoded = runCatching { decode(context, uri, ::coverScale) }
            .onFailure { android.util.Log.w("Kite", "Moving wallpaper: can't decode $uri", it) }
            .getOrNull() ?: return@withContext false
        var scale = coverScale(decoded.width, decoded.height)
        // Keep within what the GPU and WallpaperManager handle comfortably, without distorting the picture.
        scale = minOf(scale, 4096f / decoded.width, 4096f / decoded.height)
        val w = (decoded.width * scale).toInt().coerceAtLeast(1)
        val h = (decoded.height * scale).toInt().coerceAtLeast(1)
        val sized = if (w != decoded.width || h != decoded.height) Bitmap.createScaledBitmap(decoded, w, h, true) else decoded
        File(context.filesDir, FILE).outputStream().use { sized.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        _image.value = prepare(sized)
        runCatching {
            val wm = WallpaperManager.getInstance(context)
            if (Build.VERSION.SDK_INT >= 24) {
                val which = WallpaperManager.FLAG_SYSTEM or (if (alsoLockScreen) WallpaperManager.FLAG_LOCK else 0)
                wm.setBitmap(sized, null, true, which)
            } else {
                wm.setBitmap(sized)
            }
        }
        true
    }

    /**
     * Reads a picked image already shrunk close to the size Kite needs. Android 9+ uses ImageDecoder, which also
     * honours the photo's rotation (camera shots) and reads HEIC/AVIF; older phones fall back to BitmapFactory.
     */
    private fun decode(context: Context, uri: Uri, coverScale: (Int, Int) -> Float): Bitmap {
        if (Build.VERSION.SDK_INT >= 28) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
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

    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.Main.immediate)

    /** Applies a picked photo even if the screen that asked goes away meanwhile. */
    fun apply(context: Context, uri: Uri, onDone: (Boolean) -> Unit) {
        val app = context.applicationContext
        scope.launch { onDone(use(app, uri)) }
    }

    /** Back to the phone's own wallpaper (Kite stops drawing one). */
    fun clear(context: Context) {
        File(context.filesDir, FILE).delete()
        _image.value = null
    }
}
