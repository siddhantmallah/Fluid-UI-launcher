package app.kite.launcher.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import app.kite.launcher.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Self-updates from GitHub Releases (github.com/siddhantmallah/Fluid-UI-launcher).
 *
 * Kite asks GitHub for the latest release now and then (or when you tap "Check for updates"), and when its
 * version is newer, downloads the attached APK and hands it to Android's package installer. Android always
 * asks you to confirm installs from outside a store — that one tap can't (and shouldn't) be skipped.
 * Nothing about you is sent: it's a plain anonymous request for the public release list.
 */
object Updater {
    const val REPO = "siddhantmallah/Fluid-UI-launcher"
    private const val CHECK_EVERY_MS = 12 * 3_600_000L

    data class Release(val version: String, val title: String, val notes: String, val apkUrl: String, val apkSize: Long, val page: String)

    sealed interface State {
        data object Idle : State
        data object Checking : State
        data class UpToDate(val checkedAt: Long) : State
        data class Available(val release: Release) : State
        data class Downloading(val release: Release, val progress: Float) : State
        data class Installing(val release: Release) : State
        data class Failed(val message: String, val release: Release? = null) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    /** Asks the home screen to show the update sheet (e.g. from the At a Glance chip). */
    val sheetRequested = MutableStateFlow(false)

    private fun prefs(context: Context) = context.getSharedPreferences("updates", Context.MODE_PRIVATE)

    fun autoCheckEnabled(context: Context) = prefs(context).getBoolean("auto", true)
    fun setAutoCheck(context: Context, on: Boolean) = prefs(context).edit().putBoolean("auto", on).apply()

    /** Checks at most every 12 hours, quietly, when automatic checks are on. */
    suspend fun maybeAutoCheck(context: Context) {
        if (!autoCheckEnabled(context)) return
        val last = prefs(context).getLong("lastCheck", 0)
        if (System.currentTimeMillis() - last >= CHECK_EVERY_MS) {
            check(context)
            return
        }
        // Checked recently: just restore what we found then, without touching the network.
        if (_state.value is State.Idle) {
            prefs(context).getString("available", null)?.let(::parseRelease)?.takeIf { isNewer(it.version) }?.let { _state.value = State.Available(it) }
        }
    }

    suspend fun check(context: Context): State {
        val busy = _state.value
        if (busy is State.Downloading || busy is State.Installing) return busy
        _state.value = State.Checking
        val (code, body) = withContext(Dispatchers.IO) { get("https://api.github.com/repos/$REPO/releases/latest") }
        val now = System.currentTimeMillis()
        val result = when {
            // 404 = no release published yet, so there's nothing newer.
            code == 404 -> State.UpToDate(now).also { prefs(context).edit().putLong("lastCheck", now).remove("available").apply() }
            body == null -> State.Failed("Couldn't reach GitHub — check your connection")
            else -> {
                val release = parseRelease(body)
                prefs(context).edit().putLong("lastCheck", now).putString("available", if (release != null && isNewer(release.version)) body else null).apply()
                when {
                    release == null -> State.UpToDate(now)
                    isNewer(release.version) -> State.Available(release)
                    else -> State.UpToDate(now)
                }
            }
        }
        _state.value = result
        return result
    }

    private fun parseRelease(json: String): Release? = runCatching {
        val o = JSONObject(json)
        if (o.optBoolean("draft") || o.optBoolean("prerelease")) return null
        val assets = o.optJSONArray("assets") ?: return null
        val apk = (0 until assets.length()).map { assets.getJSONObject(it) }.firstOrNull { it.optString("name").endsWith(".apk", ignoreCase = true) } ?: return null
        Release(
            version = o.optString("tag_name").trim().removePrefix("v").removePrefix("V"),
            title = o.optString("name").ifBlank { o.optString("tag_name") },
            notes = o.optString("body").trim(),
            apkUrl = apk.optString("browser_download_url"),
            apkSize = apk.optLong("size"),
            page = o.optString("html_url"),
        )
    }.getOrNull()

    /** True when [remote] (e.g. "1.2.0") is newer than the installed version. */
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

    /** Downloads the release's APK and opens Android's installer (asks for "install unknown apps" first if needed). */
    suspend fun downloadAndInstall(context: Context, release: Release) {
        val app = context.applicationContext
        if (Build.VERSION.SDK_INT >= 26 && !app.packageManager.canRequestPackageInstalls()) {
            _state.value = State.Failed("Allow Kite to install updates, then tap Update again", release)
            app.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            return
        }
        _state.value = State.Downloading(release, 0f)
        val file = withContext(Dispatchers.IO) { download(app, release) }
        if (file == null) {
            _state.value = State.Failed("Download failed — try again", release)
            return
        }
        _state.value = State.Installing(release)
        val ok = withContext(Dispatchers.IO) { runCatching { install(app, file) }.isSuccess }
        if (!ok) _state.value = State.Failed("Couldn't start the installer", release)
    }

    private fun download(context: Context, release: Release): File? = runCatching {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val out = File(dir, "kite-${release.version}.apk")
        var url = URL(release.apkUrl)
        var conn: HttpURLConnection
        var hops = 0
        while (true) {
            conn = url.openConnection() as HttpURLConnection
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            conn.setRequestProperty("User-Agent", "KiteLauncher")
            val code = conn.responseCode
            if (code in 300..399 && hops < 5) {
                url = URL(url, conn.getHeaderField("Location"))
                conn.disconnect()
                hops++
                continue
            }
            if (code !in 200..299) error("HTTP $code")
            break
        }
        val total = conn.contentLengthLong.takeIf { it > 0 } ?: release.apkSize
        conn.inputStream.use { input ->
            out.outputStream().use { output ->
                val buf = ByteArray(64 * 1024)
                var done = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    output.write(buf, 0, n)
                    done += n
                    if (total > 0) _state.value = State.Downloading(release, (done.toFloat() / total).coerceIn(0f, 1f))
                }
            }
        }
        conn.disconnect()
        out.takeIf { it.length() > 0 }
    }.getOrNull()

    private fun install(context: Context, apk: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("kite.apk", 0, apk.length()).use { out -> apk.inputStream().use { it.copyTo(out) }; session.fsync(out) }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            val callback = PendingIntent.getBroadcast(context, id, Intent(context, UpdateInstallReceiver::class.java), flags)
            session.commit(callback.intentSender)
        }
    }

    internal fun installFailed(message: String) {
        val release = (_state.value as? State.Installing)?.release
        _state.value = State.Failed(message, release)
    }

    // ---- What's new ---------------------------------------------------------------------------------

    data class ChangelogEntry(val version: String, val date: String, val items: List<String>)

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
     * After an update, the changelog entries you haven't seen yet (else null). Marks them as seen.
     * A fresh install shows nothing.
     */
    fun pendingWhatsNew(context: Context): List<ChangelogEntry>? {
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
        if (fresh.isEmpty()) markWhatsNewSeen(context)
        return fresh.takeIf { it.isNotEmpty() }
    }

    fun markWhatsNewSeen(context: Context) = prefs(context).edit().putString("seenVersion", BuildConfig.VERSION_NAME).apply()

    /** (HTTP status, body when successful); status 0 when the request itself failed. */
    private fun get(url: String): Pair<Int, String?> = runCatching {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 10_000
        conn.setRequestProperty("User-Agent", "KiteLauncher")
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        try {
            val code = conn.responseCode
            code to (if (code in 200..299) conn.inputStream.bufferedReader().use { it.readText() } else null)
        } finally {
            conn.disconnect()
        }
    }.getOrDefault(0 to null)
}

/** Receives the installer's answer: asks you to confirm when Android needs it, reports failures. */
class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                else intent.getParcelableExtra(Intent.EXTRA_INTENT)
                confirm?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)?.let { runCatching { context.startActivity(it) } }
            }
            PackageInstaller.STATUS_SUCCESS -> Unit // Kite restarts on the new version and shows What's new.
            else -> Updater.installFailed(intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "Update was not installed")
        }
    }
}
