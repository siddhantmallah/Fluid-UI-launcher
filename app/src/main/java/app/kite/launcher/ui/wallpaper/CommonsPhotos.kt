package app.kite.launcher.ui.wallpaper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.text.Html
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate
import kotlin.math.max

/** A free photo from Wikimedia Commons, with what its licence asks us to show. */
internal data class CommonsPhoto(
    val title: String,
    val artist: String,
    val license: String,
    val licenseUrl: String?,
    val pageUrl: String?,
    val thumbUrl: String,
    val originalUrl: String,
    val mime: String,
    val width: Int,
    val height: Int,
) {
    val key: String get() = "p" + Integer.toHexString(originalUrl.hashCode())
}

internal data class PhotoSection(val title: String, val photos: List<CommonsPhoto>)

/**
 * Featured pictures from Wikimedia Commons: the last two weeks' Pictures of the Day plus the newest
 * featured space and landscape pictures. Lists are cached for a few hours (and used stale when offline);
 * thumbnails are cached on disk; the full image downloads only when it's applied.
 */
internal object CommonsPhotos {
    private const val UA = "FluidAILauncher/1.3 (Android)"
    private const val API = "https://commons.wikimedia.org/w/api.php"
    private const val FRESH_MS = 6 * 60 * 60 * 1000L

    @Volatile
    var lastSections: List<PhotoSection>? = null
        private set

    private val downloadGate = Semaphore(4)

    private fun dir(context: Context) = File(context.cacheDir, "wallpaper_photos").apply { mkdirs() }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun query(generator: String): String =
        "$API?action=query&format=json&formatversion=2&prop=imageinfo" +
            "&iiprop=${enc("url|size|mime|extmetadata")}" +
            "&iiextmetadatafilter=${enc("Artist|LicenseShortName|LicenseUrl|ObjectName")}" +
            "&iiurlwidth=960&$generator"

    private fun potdQuery(): String {
        val today = LocalDate.now()
        val titles = (0 until 14).joinToString("|") { "Template:Potd/" + today.minusDays(it.toLong()) }
        return query("generator=images&gimlimit=50&titles=${enc(titles)}")
    }

    private fun categoryQuery(category: String, limit: Int) =
        query("generator=categorymembers&gcmtype=file&gcmsort=timestamp&gcmdir=desc&gcmlimit=$limit&gcmtitle=${enc("Category:$category")}")

    /** Size caps: Commons answers are small, but a bad or hijacked response could stream without end. */
    private const val MAX_JSON = 4L shl 20
    /** Thumbnails and previews are 960–1920 px JPEGs (well under 2 MB). */
    private const val MAX_PREVIEW = 8L shl 20
    /** A full wallpaper; a bigger original is skipped for the next smaller size Commons offers. */
    private const val MAX_FULL = 24L shl 20

    /** Copies at most [max] bytes, failing (instead of filling the disk) when there are more. */
    private fun java.io.InputStream.copyCapped(out: java.io.OutputStream, max: Long) {
        val buf = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = read(buf)
            if (n < 0) return
            total += n
            if (total > max) throw IOException("larger than ${max shr 20} MB")
            out.write(buf, 0, n)
        }
    }

    @Throws(IOException::class)
    private fun get(url: String): ByteArray {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 10_000
            conn.readTimeout = 20_000
            conn.setRequestProperty("User-Agent", UA)
            val code = conn.responseCode
            if (code !in 200..299) throw IOException("HTTP $code for $url")
            if (conn.contentLengthLong > MAX_JSON) throw IOException("answer too large")
            val out = java.io.ByteArrayOutputStream()
            conn.inputStream.use { it.copyCapped(out, MAX_JSON) }
            return out.toByteArray()
        } finally {
            conn.disconnect()
        }
    }

    @Throws(IOException::class)
    private fun download(url: String, into: File, max: Long = MAX_PREVIEW) {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 10_000
            conn.readTimeout = 30_000
            conn.setRequestProperty("User-Agent", UA)
            val code = conn.responseCode
            if (code !in 200..299) throw IOException("HTTP $code for $url")
            if (conn.contentLengthLong > max) throw IOException("image larger than ${max shr 20} MB")
            val tmp = File(into.path + ".part")
            try {
                conn.inputStream.use { input -> tmp.outputStream().use { input.copyCapped(it, max) } }
            } catch (e: IOException) {
                tmp.delete()
                throw e
            }
            if (!tmp.renameTo(into)) {
                into.delete()
                if (!tmp.renameTo(into)) throw IOException("can't move download")
            }
        } finally {
            conn.disconnect()
        }
    }

    /** A cached API response: fresh if young enough, otherwise refetched, falling back to the stale copy. */
    private fun cachedJson(context: Context, name: String, url: String, force: Boolean): String? {
        val file = File(dir(context), "$name.json")
        val fresh = file.exists() && System.currentTimeMillis() - file.lastModified() < FRESH_MS
        if (fresh && !force) return runCatching { file.readText() }.getOrNull()
        return runCatching {
            val text = String(get(url), Charsets.UTF_8)
            JSONObject(text) // Only cache what parses.
            file.writeText(text)
            text
        }.getOrElse {
            android.util.Log.i("Kite", "Commons photos: ${it.message}")
            if (file.exists()) runCatching { file.readText() }.getOrNull() else null
        }
    }

    private fun plain(html: String?): String {
        if (html.isNullOrBlank()) return ""
        return Html.fromHtml(html, Html.FROM_HTML_MODE_LEGACY).toString().replace(Regex("\\s+"), " ").trim()
    }

    private fun parse(json: String): List<CommonsPhoto> {
        val pages = JSONObject(json).optJSONObject("query")?.optJSONArray("pages") ?: return emptyList()
        val out = ArrayList<CommonsPhoto>()
        for (i in 0 until pages.length()) {
            val page = pages.optJSONObject(i) ?: continue
            val info = page.optJSONArray("imageinfo")?.optJSONObject(0) ?: continue
            val mime = info.optString("mime")
            if (mime !in setOf("image/jpeg", "image/png", "image/tiff", "image/webp")) continue
            val width = info.optInt("width")
            val height = info.optInt("height")
            if (width < 1200 || height < 900) continue
            val aspect = width / height.toFloat()
            if (aspect > 2.1f || aspect < 0.4f) continue
            val thumb = info.optString("thumburl").takeIf { it.isNotBlank() } ?: continue
            val original = info.optString("url").takeIf { it.isNotBlank() } ?: continue
            val meta = info.optJSONObject("extmetadata")
            fun meta(name: String) = meta?.optJSONObject(name)?.optString("value")
            val fallbackTitle = page.optString("title").removePrefix("File:").substringBeforeLast('.')
            out += CommonsPhoto(
                title = plain(meta("ObjectName")).ifBlank { fallbackTitle }.take(90),
                artist = plain(meta("Artist")).ifBlank { "Unknown author" }.let { if (it.length > 90) it.take(89).trimEnd() + "…" else it },
                license = plain(meta("LicenseShortName")).ifBlank { "See file page" },
                licenseUrl = meta("LicenseUrl")?.takeIf { it.startsWith("http") },
                pageUrl = info.optString("descriptionurl").takeIf { it.startsWith("http") },
                thumbUrl = thumb.substringBefore('?'),
                originalUrl = original.substringBefore('?'),
                mime = mime,
                width = width,
                height = height,
            )
        }
        return out
    }

    /** Loads the sections, or null when there's nothing to show (offline with no cache). */
    suspend fun sections(context: Context, force: Boolean = false): List<PhotoSection>? = withContext(Dispatchers.IO) {
        val sources = listOf(
            Triple("Picture of the day", "potd", potdQuery()),
            Triple("Space", "space", categoryQuery("Featured pictures of astronomy", 30)),
            Triple("Landscapes", "landscapes", categoryQuery("Featured pictures of landscapes", 30)),
            Triple("Mountains", "mountains", categoryQuery("Featured pictures of mountains", 20)),
        )
        val loaded = coroutineScope {
            sources.map { (title, name, url) ->
                async {
                    val json = cachedJson(context, name, url, force) ?: return@async null
                    runCatching { PhotoSection(title, parse(json)) }.getOrNull()?.takeIf { it.photos.isNotEmpty() }
                }
            }.awaitAll()
        }
        // A photo featured in two places shows once.
        val seen = HashSet<String>()
        val result = loaded.filterNotNull().map { s -> s.copy(photos = s.photos.filter { seen.add(it.originalUrl) }) }.filter { it.photos.isNotEmpty() }
        if (result.isEmpty()) null else result.also { lastSections = it }
    }

    /** The same Commons thumbnail at another standard width (Commons serves 960, 1280, 1920 and 3840). */
    private fun sized(thumbUrl: String, px: Int): String {
        val slash = thumbUrl.lastIndexOf('/')
        if (slash < 0) return thumbUrl
        val name = thumbUrl.substring(slash + 1)
        val m = Regex("(\\d+)px-").find(name) ?: return thumbUrl
        return thumbUrl.substring(0, slash + 1) + name.replaceRange(m.range, "${px}px-")
    }

    private fun decodeSampled(file: File, targetW: Int, targetH: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        // Cover the target: keep at least its size on both sides.
        while (bounds.outWidth / (sample * 2) >= targetW && bounds.outHeight / (sample * 2) >= targetH) sample *= 2
        return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.HARDWARE
        })
    }

    /** The grid thumbnail (Commons' 960px image, shrunk to the tile). */
    suspend fun thumbnail(context: Context, photo: CommonsPhoto): ImageBitmap? {
        val key = photo.key + "-t"
        Thumbs.peek(key)?.let { return it }
        return downloadGate.withPermit {
            Thumbs.peek(key) ?: withContext(Dispatchers.IO) {
                runCatching {
                    val file = File(dir(context), "${photo.key}-960.jpg")
                    if (!file.exists()) download(photo.thumbUrl, file)
                    val (tw, th) = WallpaperSizes.thumb(context)
                    decodeSampled(file, tw, th)?.asImageBitmap()?.also { Thumbs.put(key, it) }
                }.getOrNull()
            }
        }
    }

    /** A sharper picture for the full-screen preview (1920px), falling back to the 960px thumbnail. */
    suspend fun preview(context: Context, photo: CommonsPhoto): ImageBitmap? = withContext(Dispatchers.IO) {
        val (sw, sh) = WallpaperSizes.screen(context)
        val file = File(dir(context), "${photo.key}-preview.jpg")
        runCatching {
            if (!file.exists()) {
                if (photo.width > 1920) download(sized(photo.thumbUrl, 1920), file)
                else download(photo.thumbUrl, file)
            }
            decodeSampled(file, sw / 2, sh / 2)?.asImageBitmap()
        }.onFailure { file.delete() }.getOrNull()
    }

    /**
     * Downloads a copy big enough for the wallpaper (WallpaperStore wants 1.3× the screen wide and 1.12×
     * tall) and returns the file, or null when offline. Tries a standard Commons size first, then smaller.
     */
    suspend fun downloadFull(context: Context, photo: CommonsPhoto): File? = withContext(Dispatchers.IO) {
        val (fw, fh) = WallpaperSizes.full(context)
        val aspect = photo.width / photo.height.toFloat()
        val needW = max(fw.toFloat(), fh * aspect)
        val candidates = buildList {
            val buckets = listOf(1920, 3840).filter { it < photo.width }
            // A little upscaling is invisible on a wallpaper and saves megabytes of data.
            val best = buckets.firstOrNull { it >= needW * 0.7f }
            val originalIsSmallJpeg = photo.mime == "image/jpeg" && photo.width <= needW * 1.25f
            if (originalIsSmallJpeg && best == null) add(photo.originalUrl)
            if (best != null) add(sized(photo.thumbUrl, best))
            buckets.reversed().forEach { b -> sized(photo.thumbUrl, b).let { if (it !in this) add(it) } }
            if (photo.mime == "image/jpeg" && photo.originalUrl !in this) add(photo.originalUrl)
            add(sized(photo.thumbUrl, 1280))
            add(photo.thumbUrl)
        }.distinct()
        val file = File(context.cacheDir, "wallpaper_download.jpg")
        for (url in candidates) {
            val ok = runCatching {
                download(url, file, MAX_FULL)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.path, bounds)
                bounds.outWidth > 0 && bounds.outHeight > 0
            }.getOrElse {
                android.util.Log.i("Kite", "Commons download failed: ${it.message}")
                false
            }
            if (ok) return@withContext file
            file.delete()
        }
        null
    }
}
