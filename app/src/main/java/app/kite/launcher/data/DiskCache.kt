package app.kite.launcher.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import app.kite.launcher.BuildConfig
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Last-known app labels and rendered app icons, kept on disk so a cold start can paint the home screen and the
 * drawer straight away instead of first loading every app's resources (labels) and rendering every icon.
 *
 * It is only ever a head start: [AppRepository] still loads labels and renders icons fresh every time and those
 * replace whatever came from here. Anything unreadable (a half-written file, a format from another version,
 * a wrong size) is treated as missing and deleted. Lives in the cache folder, so Android may clear it under
 * storage pressure and it never goes into backups. Apps in Private Space are never written here.
 *
 * All methods do file IO: call off the main thread.
 */
internal class DiskCache(context: Context) {
    private val dir = File(context.cacheDir, "kite-apps")
    private val iconDir = File(dir, "icons")
    private val labelsFile = File(dir, "labels.bin")
    private val pruned = AtomicBoolean(false)

    /** A label and the app build it came from ([stamp]: the APK path, which changes with every update). */
    data class Label(val stamp: String, val label: String)

    // ---- labels ----------------------------------------------------------------------------------------

    /** Labels saved for [locale] (empty when there are none, they were for another language, or unreadable). */
    fun readLabels(locale: String): Map<String, Label> = runCatching {
        if (!labelsFile.isFile) return emptyMap()
        DataInputStream(labelsFile.inputStream().buffered()).use { input ->
            if (input.readInt() != LABELS_MAGIC || input.readInt() != BuildConfig.VERSION_CODE) return emptyMap()
            if (input.readUTF() != locale) return emptyMap()
            val count = input.readInt()
            if (count !in 0..20_000) return emptyMap()
            HashMap<String, Label>(count * 2).apply {
                repeat(count) { put(input.readUTF(), Label(input.readUTF(), input.readUTF())) }
            }
        }
    }.getOrElse {
        labelsFile.delete()
        emptyMap()
    }

    fun writeLabels(locale: String, labels: Map<String, Label>) {
        runCatching {
            dir.mkdirs()
            atomicWrite(labelsFile) { file ->
                DataOutputStream(file.outputStream().buffered()).use { out ->
                    out.writeInt(LABELS_MAGIC)
                    out.writeInt(BuildConfig.VERSION_CODE)
                    out.writeUTF(locale)
                    out.writeInt(labels.size)
                    labels.forEach { (key, value) ->
                        out.writeUTF(key)
                        out.writeUTF(value.stamp)
                        out.writeUTF(value.label)
                    }
                }
            }
        }
    }

    // ---- icons -----------------------------------------------------------------------------------------

    /** The saved icon for [key] if it is there, decodes cleanly and is [sizePx] square; otherwise null. */
    fun readIcon(key: String, sizePx: Int): Bitmap? {
        val file = iconFile(key)
        if (!file.isFile) return null
        val bitmap = runCatching {
            BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 })
        }.getOrNull()
        if (bitmap == null || bitmap.width != sizePx || bitmap.height != sizePx || bitmap.config != Bitmap.Config.ARGB_8888) {
            file.delete()
            return null
        }
        return bitmap
    }

    fun writeIcon(key: String, bitmap: Bitmap) {
        runCatching {
            iconDir.mkdirs()
            atomicWrite(iconFile(key)) { file -> file.outputStream().buffered().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        }
        if (pruned.compareAndSet(false, true)) prune()
    }

    /**
     * Old icons pile up when the icon style, size or wallpaper colours change; once a run, drop the oldest
     * when there are clearly more than any home screen and drawer need.
     */
    private fun prune() {
        runCatching {
            val files = iconDir.listFiles() ?: return
            if (files.size <= MAX_ICONS) return
            files.sortedBy { it.lastModified() }.take(files.size - MAX_ICONS * 2 / 3).forEach { it.delete() }
        }
    }

    private fun iconFile(key: String) = File(iconDir, sha1("${BuildConfig.VERSION_CODE}|$key") + ".png")

    /** Writes to a temporary file first and renames it into place, so a reader never sees half a file. */
    private inline fun atomicWrite(target: File, write: (File) -> Unit) {
        val tmp = File.createTempFile("w", ".tmp", target.parentFile)
        try {
            write(tmp)
            if (!tmp.renameTo(target)) {
                target.delete()
                if (!tmp.renameTo(target)) tmp.delete()
            }
        } catch (e: Exception) {
            tmp.delete()
            throw e
        }
    }

    private fun sha1(text: String): String =
        MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    companion object {
        private const val LABELS_MAGIC = 0x4B4C4231 // "KLB1"
        private const val MAX_ICONS = 1500

        /**
         * True when [fresh] looks the same as [saved], a PNG round trip of an earlier render. Alpha survives
         * exactly; colours of half-transparent edge pixels may come back a premultiplied step off (a bigger step
         * the fainter the pixel), which is still "same".
         */
        fun sameIcon(fresh: Bitmap, saved: Bitmap): Boolean {
            if (fresh.width != saved.width || fresh.height != saved.height) return false
            val n = fresh.width * fresh.height
            val a = IntArray(n)
            val b = IntArray(n)
            fresh.getPixels(a, 0, fresh.width, 0, 0, fresh.width, fresh.height)
            saved.getPixels(b, 0, saved.width, 0, 0, saved.width, saved.height)
            for (i in 0 until n) {
                val x = a[i]
                val y = b[i]
                if (x == y) continue
                val alpha = x ushr 24
                if (alpha != y ushr 24) return false
                val tolerance = 1 + 255 / alpha.coerceAtLeast(1)
                if (kotlin.math.abs((x shr 16 and 0xFF) - (y shr 16 and 0xFF)) > tolerance) return false
                if (kotlin.math.abs((x shr 8 and 0xFF) - (y shr 8 and 0xFF)) > tolerance) return false
                if (kotlin.math.abs((x and 0xFF) - (y and 0xFF)) > tolerance) return false
            }
            return true
        }
    }
}
