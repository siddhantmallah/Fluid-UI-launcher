package app.kite.launcher.ui.wallpaper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.random.Random

internal enum class Category(val label: String, val blurb: String) {
    Material("Material", "Soft tonal shapes. The first three follow your Material You colours."),
    DayNight(
        "Auto day & night",
        "Each design has a day and a night version and switches with your phone's dark mode. You can also pair any two wallpapers: open one and choose Light mode or Dark mode.",
    ),
    Galaxy("Galaxy", "Nebulae, star fields and faraway planets."),
    Skies("Dreamy skies", "Painterly skies, rolling hills and quiet light."),
    Hacker("Hacker", "Glyph rain, terminals and circuit boards."),
    Hero("Hero colours", "Bold pop-art colour, halftone dots and speed lines."),
    Minimal("Minimal", "Gradients, grain and simple geometry."),
    Photos("Photos", "Featured photos from Wikimedia Commons, free to use with credit."),
    Video("Video", "A video from your gallery as a live wallpaper: muted, looping and paused whenever it's out of sight."),
}

/** One original design, painted on the phone. Same seed, same picture, at any size. */
internal class ArtDesign(
    val id: String,
    val name: String,
    val category: Category,
    val seed: Int,
    val usesYou: Boolean = false,
    val paint: Art.() -> Unit,
)

internal val allArt: List<ArtDesign> by lazy { materialArt + galaxyArt + skiesArt + hackerArt + heroArt + minimalArt }

internal fun artIn(category: Category): List<ArtDesign> = allArt.filter { it.category == category }

/** What the preview shows: an original design or a Commons photo. */
internal sealed interface WallpaperItem
internal data class ArtItem(val design: ArtDesign) : WallpaperItem
internal data class PhotoItem(val photo: CommonsPhoto) : WallpaperItem
/** An "Auto day & night" design: both versions are set together. */
internal data class PairItem(val pair: ArtPair) : WallpaperItem
/** A photo from the user's gallery. */
internal data class UserPhotoItem(val uri: android.net.Uri) : WallpaperItem
/** A video from the gallery, or one already saved ([saved]) for the video wallpaper. */
internal data class VideoItem(val uri: android.net.Uri, val saved: Boolean = false) : WallpaperItem

/** Sizes, matching what WallpaperStore keeps: 1.3× the screen wide (to pan) and 1.12× tall (to zoom). */
internal object WallpaperSizes {
    fun screen(context: Context): Pair<Int, Int> {
        val m = context.resources.displayMetrics
        return m.widthPixels.coerceAtLeast(1) to m.heightPixels.coerceAtLeast(1)
    }

    fun full(context: Context): Pair<Int, Int> {
        val (w, h) = screen(context)
        return (w * 1.3f).roundToInt() to (h * 1.12f).roundToInt()
    }

    /** Grid tiles are 3:5; thumbnails are rendered at about the tile's own pixel size. */
    fun thumb(context: Context): Pair<Int, Int> {
        val (w, _) = screen(context)
        val tw = (w * 0.44f).roundToInt().coerceIn(200, 460)
        return tw to (tw * 5f / 3f).roundToInt()
    }
}

internal object ArtRenderer {
    /**
     * Paints [design] as if it were [fullW]×[fullH], into an [outW]×[outH] bitmap showing the centre of it
     * (cover-scaled). A software bitmap, so blur and pixel tricks work.
     */
    fun render(design: ArtDesign, fullW: Int, fullH: Int, outW: Int, outH: Int, you: YouColors): Bitmap {
        val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val s = max(outW / fullW.toFloat(), outH / fullH.toFloat())
        canvas.translate((outW - fullW * s) / 2f, (outH - fullH * s) / 2f)
        canvas.scale(s, s)
        val art = Art(canvas, fullW.toFloat(), fullH.toFloat(), Random(design.seed), s, you)
        runCatching { art.(design.paint)() }
            .onFailure { android.util.Log.w("Kite", "Wallpaper art ${design.id} failed", it) }
        return bmp
    }
}

/** Moves a software bitmap to the GPU for drawing (frees the Java-heap copy). */
internal fun Bitmap.toDisplay(): Bitmap {
    val hw = copy(Bitmap.Config.HARDWARE, false) ?: return this
    recycle()
    return hw
}

/** Thumbnails: rendered or downloaded once, kept in memory (LRU) and in cacheDir. */
internal object Thumbs {
    private val maxKb = (Runtime.getRuntime().maxMemory() / 1024 / 10).toInt().coerceIn(8 * 1024, 32 * 1024)
    private val memory = object : LruCache<String, ImageBitmap>(maxKb) {
        override fun sizeOf(key: String, value: ImageBitmap) = (value.width * value.height * 4 / 1024).coerceAtLeast(1)
    }

    /** At most two renders at once, so scrolling stays smooth. */
    private val renderGate = Semaphore(2)
    private const val VERSION = 1

    fun dir(context: Context) = File(context.cacheDir, "wallpaper_thumbs").apply { mkdirs() }

    fun artKey(context: Context, d: ArtDesign, you: YouColors): String {
        val (tw, th) = WallpaperSizes.thumb(context)
        val (fw, fh) = WallpaperSizes.full(context)
        val tint = if (d.usesYou) "-" + you.key else ""
        return "${d.id}-v$VERSION-${tw}x$th-${fw}x$fh$tint"
    }

    fun peek(key: String): ImageBitmap? = memory.get(key)

    fun put(key: String, image: ImageBitmap) {
        memory.put(key, image)
    }

    suspend fun art(context: Context, d: ArtDesign, you: YouColors): ImageBitmap? {
        val key = artKey(context, d, you)
        memory.get(key)?.let { return it }
        return renderGate.withPermit {
            memory.get(key) ?: withContext(Dispatchers.Default) {
                runCatching {
                    val file = File(dir(context), "$key.jpg")
                    val cached = if (file.exists()) {
                        BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.HARDWARE })
                    } else null
                    val bmp = cached ?: run {
                        val (fw, fh) = WallpaperSizes.full(context)
                        val (tw, th) = WallpaperSizes.thumb(context)
                        val soft = ArtRenderer.render(d, fw, fh, tw, th, you)
                        runCatching {
                            val tmp = File(file.path + ".tmp")
                            tmp.outputStream().use { soft.compress(Bitmap.CompressFormat.JPEG, 90, it) }
                            tmp.renameTo(file)
                        }
                        soft.toDisplay()
                    }
                    bmp.asImageBitmap().also { memory.put(key, it) }
                }.getOrNull()
            }
        }
    }
}

/** The full-size picture of a design, written to cacheDir so WallpaperStore can read it like any picked photo. */
internal object ArtFull {
    class Ready(val file: File, val image: ImageBitmap)

    suspend fun prepare(context: Context, d: ArtDesign, you: YouColors): Ready = withContext(Dispatchers.Default) {
        val (fw, fh) = WallpaperSizes.full(context)
        val dir = File(context.cacheDir, "wallpaper_art").apply { mkdirs() }
        val tint = if (d.usesYou) "-" + you.key else ""
        val file = File(dir, "${d.id}-v1-${fw}x$fh$tint.jpg")
        val cached = if (file.exists()) {
            BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.HARDWARE })
        } else null
        val display = cached ?: run {
            val bmp = ArtRenderer.render(d, fw, fh, fw, fh, you)
            val tmp = File(file.path + ".tmp")
            tmp.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            tmp.renameTo(file)
            bmp.toDisplay()
        }
        file.setLastModified(System.currentTimeMillis())
        // Keep only the last few full-size renders.
        dir.listFiles()?.filter { it != file }?.sortedByDescending { it.lastModified() }?.drop(2)?.forEach { it.delete() }
        Ready(file, display.asImageBitmap())
    }
}
