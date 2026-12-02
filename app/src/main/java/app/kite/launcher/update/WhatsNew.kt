package app.kite.launcher.update

import android.content.Context
import app.kite.launcher.BuildConfig

/**
 * "What's new" after an update. Google Play installs updates; this only reads the changelog shipped
 * inside the app (assets/CHANGELOG.md) and remembers which version you've seen.
 */
object WhatsNew {
    private fun prefs(context: Context) = context.getSharedPreferences("updates", Context.MODE_PRIVATE)

    data class ChangelogEntry(val version: String, val date: String, val items: List<String>)

    /** True when [remote] (e.g. "1.2.0") is newer than [local]. */
    fun isNewer(remote: String, local: String = BuildConfig.VERSION_NAME): Boolean {
        fun parts(v: String) = v.split('.', '-', '+').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        val a = parts(remote)
        val b = parts(local)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    /** The changelog shipped inside the app (assets/CHANGELOG.md), newest first. */
    fun changelog(context: Context): List<ChangelogEntry> = runCatching {
        val text = context.assets.open("CHANGELOG.md").bufferedReader().use { it.readText() }
        val entries = mutableListOf<ChangelogEntry>()
        var version: String? = null
        var date = ""
        var items = mutableListOf<String>()
        fun flush() { version?.let { entries += ChangelogEntry(it, date, items.toList()) } }
        text.lineSequence().forEach { raw ->
            val line = raw.trim()
            when {
                line.startsWith("## ") -> {
                    flush()
                    val head = line.removePrefix("## ").trim()
                    // "## 1.1.0 — 2026-12-01"
                    version = head.substringBefore(' ').removePrefix("v")
                    date = head.substringAfter(' ', "").trimStart('—', '–', '-', ' ').trim()
                    items = mutableListOf()
                }
                line.startsWith("- ") || line.startsWith("* ") -> items += line.drop(2).trim()
            }
        }
        flush()
        entries
    }.getOrDefault(emptyList())

    /**
     * After an update, the changelog entries you haven't seen yet (else null).
     * A fresh install shows nothing.
     */
    fun pending(context: Context): List<ChangelogEntry>? {
        val p = prefs(context)
        val seen = p.getString("seenVersion", null)
        val current = BuildConfig.VERSION_NAME
        if (seen == current) return null
        val info = runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull()
        val updated = seen != null || (info != null && info.lastUpdateTime - info.firstInstallTime > 60_000)
        val fresh = if (!updated) emptyList() else changelog(context).let { all -> if (seen != null) all.filter { isNewer(it.version, seen) } else all.take(1) }
        // Nothing to show (fresh install): remember this version now. Otherwise it's only marked as seen
        // when you close the sheet — Android often restarts the home screen right after an update, and
        // marking it early made that second start skip the sheet.
        if (fresh.isEmpty()) markSeen(context)
        return fresh.takeIf { it.isNotEmpty() }
    }

    fun markSeen(context: Context) = prefs(context).edit().putString("seenVersion", BuildConfig.VERSION_NAME).apply()
}
