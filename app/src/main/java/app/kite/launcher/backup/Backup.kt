package app.kite.launcher.backup

import android.app.Activity
import android.app.Application
import android.app.WallpaperManager
import android.app.backup.BackupManager
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.os.UserHandle
import android.os.UserManager
import android.provider.DocumentsContract
import android.util.Base64
import android.util.Log
import android.util.Xml
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferencesFileSerializer
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.byteArrayPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import app.kite.launcher.BuildConfig
import app.kite.launcher.MainActivity
import app.kite.launcher.kite
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser

/**
 * Backup & restore of everything that makes the launcher yours: settings, home pages, folders, dock, widgets,
 * hidden / locked / renamed apps, custom icons and Fluid AI's own wallpaper.
 *
 * A backup is a zip (".fluidbackup"):
 *  - manifest.json             format, schema, app version, time, phone model, profiles
 *  - datastore/<name>.json     every Preferences DataStore, as typed JSON (secret-like keys left out)
 *  - shared_prefs/<name>.xml   the launcher's own SharedPreferences (caches and one-off state left out)
 *  - widgets.json              provider + size of each widget from another app (ids don't survive a reinstall)
 *  - files/...                 kite_wallpaper.jpg, other wallpaper images, icons/, wallpapers/
 *
 * Restoring never edits live files: everything is written to a staging folder first, then swapped in by renames
 * before anything has opened them (at the next process start, see [onAppStart]), with a rollback if any rename fails.
 *
 * Android Auto Backup / device transfer carry a small snapshot of the same format (backup_state/auto.fluidbackup,
 * refreshed when the home screen goes to the background) plus the image files; the first start after a
 * reinstall applies it.
 */
object Backup {
    const val SCHEMA = 1
    const val MIME = "application/octet-stream"
    const val EXTENSION = "fluidbackup"
    private const val FORMAT = "fluidai-backup"
    private const val TAG = "FluidBackup"
    internal const val MAIN_STORE = "kite"
    private const val FOLDER_FILE = "FluidAI-backup.$EXTENSION"
    private const val WALLPAPER_FILE = "kite_wallpaper.jpg"

    private val NAME = Regex("[a-z0-9_]{1,64}")
    private val SAFE_FILE = Regex("[A-Za-z0-9_][A-Za-z0-9._-]{0,127}")
    /** Keys never written to a backup: API keys and anything that looks like a secret. */
    private val SECRET_KEY = Regex("(^|_)(api_?key|key|token|secret|password|credential)s?$")
    /** Keys that only make sense on this phone right now (today's counters, last work-profile action). */
    private val DEVICE_KEYS = setOf("work_phase", "mindful_opens")
    /** SharedPreferences that are caches or one-off state: silence timer, place-name cache, "what's new" seen. */
    private val SKIP_SHARED = setOf("silence", "today_place", "updates")
    private val SECRETISH_FILE = Regex("secret|token|password|credential|cache|auth|key")
    private val IMAGE_EXT = setOf("jpg", "jpeg", "png", "webp")
    /** Folders under files/ that hold your pictures: custom icons, and wallpapers (e.g. day / night). */
    private val FILE_DIRS = listOf("icons", "wallpapers")
    /*
     * Size limits for a backup being restored. A real one is mostly pictures: a wallpaper or two (day / night) and
     * custom icons, each file at most MAX_ENTRY when written, plus well under 1 MB of settings; tens of MB at the very
     * most. MAX_FILE caps the zip as picked, MAX_TOTAL what it unpacks to (counted for every entry, pictures included,
     * so a small zip that inflates to gigabytes is refused before anything is staged).
     */
    private const val MAX_FILE = 200L shl 20
    private const val MAX_ENTRY = 32L shl 20
    private const val MAX_TOTAL = 200L shl 20
    private const val MAX_ENTRIES = 5000

    private const val NOT_BACKUP = "This file isn't a Fluid AI backup."
    private const val DAMAGED = "This backup is damaged and can't be restored."
    private const val NEWER = "This backup is from a newer version of Fluid AI. Update the app, then try again."
    private const val TOO_BIG = "This backup is too big to restore."

    /** True once [onAppStart] ran in this process (the app start hook is wired). */
    @Volatile
    var hookInstalled = false
        private set

    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()

    fun suggestedName(): String = "FluidAI-backup-${SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())}.$EXTENSION"

    // ---- start-up ---------------------------------------------------------------------------------------------

    /**
     * Call first thing in Application.onCreate, before anything opens DataStore or SharedPreferences:
     * finishes a pending restore, applies an Android backup after a reinstall, and starts the daily folder copy.
     */
    fun onAppStart(app: Application) {
        hookInstalled = true
        runCatching { applyStaged(app) }.onFailure { Log.w(TAG, "restore swap failed", it) }
        runCatching { applyAndroidBackupOnFirstRun(app) }.onFailure { Log.w(TAG, "auto-backup restore failed", it) }
        app.registerActivityLifecycleCallbacks(HomeWatcher)
        scope.launch {
            applyWallpaperIfMarked(app)
            WidgetRestore.load(app)
        }
    }

    /** The first start of a fresh install that Android restored a backup into: turn the snapshot back into settings. */
    private fun applyAndroidBackupOnFirstRun(ctx: Context) {
        val seen = File(ctx.noBackupFilesDir, "backup_seen")
        if (seen.exists()) return
        try {
            val snapshot = snapshotFile(ctx)
            if (snapshot.exists()) {
                val b = read(ctx, snapshot)
                runBlocking { stage(ctx, b, emptyMap(), emptyList()) }
                applyStaged(ctx)
                Log.i(TAG, "restored settings from Android backup")
            }
        } finally {
            ctx.noBackupFilesDir.mkdirs()
            runCatching { seen.writeText("1") }
        }
    }

    private object HomeWatcher : Application.ActivityLifecycleCallbacks {
        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
            if (activity is MainActivity) WidgetRestore.onHomeCreated(activity)
        }
        override fun onActivityResumed(activity: Activity) {
            if (activity is MainActivity) WidgetRestore.onHomeResumed(activity)
        }
        override fun onActivityStopped(activity: Activity) {
            if (activity is MainActivity && !activity.isChangingConfigurations) onHomeBackground(activity.applicationContext)
        }
        override fun onActivityDestroyed(activity: Activity) {
            if (activity is MainActivity) WidgetRestore.onHomeDestroyed(activity)
        }
        override fun onActivityStarted(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    }

    @Volatile
    private var lastBackground = 0L

    /** Home went to the background: refresh the Android-backup snapshot if anything changed, and the daily folder copy. */
    private fun onHomeBackground(ctx: Context) {
        val now = SystemClock.elapsedRealtime()
        if (lastBackground != 0L && now - lastBackground < 30_000) return
        lastBackground = now
        scope.launch {
            mutex.withLock {
                runCatching { refreshSnapshot(ctx) }.onFailure { Log.w(TAG, "snapshot failed", it) }
                runCatching { folderCopyIfDue(ctx) }.onFailure { Log.w(TAG, "folder copy failed", it) }
            }
        }
    }

    // ---- paths ------------------------------------------------------------------------------------------------

    private fun root(ctx: Context): File = ctx.filesDir.parentFile ?: ctx.filesDir
    private fun storeFile(ctx: Context, name: String) = File(ctx.filesDir, "datastore/$name.preferences_pb")
    private fun stateDir(ctx: Context) = File(ctx.filesDir, "backup_state")
    private fun snapshotFile(ctx: Context) = File(stateDir(ctx), "auto.$EXTENSION")
    private fun stageDir(ctx: Context) = File(ctx.noBackupFilesDir, "restore_staged")
    private fun sharedDir(ctx: Context) = File(root(ctx), "shared_prefs")
    private const val WALLPAPER_MARK = "restore_wallpaper"

    // ---- what gets backed up ----------------------------------------------------------------------------------

    private fun storeNames(ctx: Context): List<String> =
        File(ctx.filesDir, "datastore").listFiles().orEmpty()
            .filter { it.isFile && it.name.endsWith(".preferences_pb") }
            .map { it.name.removeSuffix(".preferences_pb") }
            .filter { NAME.matches(it) && !SECRETISH_FILE.containsMatchIn(it) }

    private fun sharedName(name: String) = NAME.matches(name) && name !in SKIP_SHARED && !SECRETISH_FILE.containsMatchIn(name)

    private fun sharedPrefsNames(ctx: Context): List<String> =
        sharedDir(ctx).listFiles().orEmpty()
            .filter { it.isFile && it.name.endsWith(".xml") }
            .map { it.name.removeSuffix(".xml") }
            .filter(::sharedName)

    private fun skipKey(name: String) = name in DEVICE_KEYS || SECRET_KEY.containsMatchIn(name)

    private fun allowedFile(rel: String): Boolean {
        val parts = rel.split('/')
        return when (parts.size) {
            1 -> SAFE_FILE.matches(parts[0]) && parts[0].substringAfterLast('.', "").lowercase() in IMAGE_EXT
            2 -> parts[0] in FILE_DIRS && SAFE_FILE.matches(parts[1])
            else -> false
        }
    }

    /** Your pictures: the launcher's wallpaper image(s) and custom icons, as paths under files/. */
    private fun userFiles(ctx: Context): List<String> {
        val out = mutableListOf<String>()
        ctx.filesDir.listFiles().orEmpty().filter { it.isFile && allowedFile(it.name) }.forEach { out += it.name }
        FILE_DIRS.forEach { dir ->
            File(ctx.filesDir, dir).listFiles().orEmpty().filter { it.isFile && SAFE_FILE.matches(it.name) }.forEach { out += "$dir/${it.name}" }
        }
        return out
    }

    internal suspend fun readStore(ctx: Context, name: String): Preferences? {
        val f = storeFile(ctx, name)
        if (!f.exists()) return null
        return runCatching { f.inputStream().use { PreferencesFileSerializer.readFrom(it) } }.getOrNull()
    }

    private fun readSharedPrefs(ctx: Context, name: String): ByteArray? {
        val dir = sharedDir(ctx)
        // SharedPreferences keeps the last good copy as .bak while it writes; that one is complete.
        val bak = File(dir, "$name.xml.bak")
        val src = if (bak.exists()) bak else File(dir, "$name.xml")
        if (!src.exists() || src.length() > MAX_ENTRY) return null
        return runCatching { src.readBytes() }.getOrNull()?.takeIf(::validPrefsXml)
    }

    private fun validPrefsXml(bytes: ByteArray): Boolean = runCatching {
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(bytes), "UTF-8")
        var root: String? = null
        while (true) {
            val ev = parser.next()
            if (ev == XmlPullParser.START_TAG && root == null) root = parser.name
            if (ev == XmlPullParser.END_DOCUMENT) break
        }
        root == "map"
    }.getOrDefault(false)

    // ---- profiles (work profile apps are keyed by a serial number that differs between phones) ---------------

    private fun profiles(ctx: Context): List<Pair<Long, String>> = runCatching {
        val la = ctx.getSystemService(LauncherApps::class.java)
        val um = ctx.getSystemService(UserManager::class.java)
        la.profiles.map { um.getSerialNumberForUser(it) to kindOf(la, it) }
    }.getOrDefault(emptyList())

    private fun kindOf(la: LauncherApps, user: UserHandle): String {
        if (user == Process.myUserHandle()) return "Personal"
        if (Build.VERSION.SDK_INT >= 35) {
            return when (runCatching { la.getLauncherUserInfo(user)?.userType }.getOrNull()) {
                "android.os.usertype.profile.PRIVATE" -> "Private"
                "android.os.usertype.profile.CLONE" -> "Clone"
                else -> "Work"
            }
        }
        return "Work"
    }

    /** Backup's profile serials → this phone's, matched by kind (personal, work, private space, clone). */
    private fun serialMap(ctx: Context, manifest: JSONObject): Map<Long, Long> {
        val theirs = manifest.optJSONArray("profiles") ?: return emptyMap()
        val mine = profiles(ctx)
        val map = mutableMapOf<Long, Long>()
        for (i in 0 until theirs.length()) {
            val o = theirs.optJSONObject(i) ?: continue
            val serial = o.optLong("serial", -1L).takeIf { it >= 0 } ?: continue
            val target = mine.firstOrNull { it.second == o.optString("kind") }?.first ?: continue
            if (target != serial) map[serial] = target
        }
        return map
    }

    private val APP_KEY_SERIAL = Regex("([A-Za-z0-9_$/]*\\.[A-Za-z0-9_.$/]*)#(\\d+)(?=$|[\\t\\n\\u001F])")

    /** Rewrites "package/.Activity#serial" and "package#serial" keys for this phone's profiles. */
    internal fun remapSerials(s: String, map: Map<Long, Long>): String {
        if (map.isEmpty() || '#' !in s) return s
        return APP_KEY_SERIAL.replace(s) { m ->
            val to = m.groupValues[2].toLongOrNull()?.let(map::get) ?: return@replace m.value
            "${m.groupValues[1]}#$to"
        }
    }

    // ---- home layout strings ("id\tType\tref\tx\ty\tw\th\tpage" per line) --------------------------------------

    private fun isLayoutKey(name: String) = name == "workspace" || name.startsWith("ctx_items_")

    internal fun layoutWidgetIds(s: String): List<Int> = s.split('\n').flatMap { line ->
        val p = line.split('\t')
        when {
            p.size < 3 -> emptyList()
            p[1] == "Widget" -> listOfNotNull(p[2].toIntOrNull())
            // Stack ref: shown index, then children; app widgets are "W<id>".
            p[1] == "Stack" -> p[2].split('\u001F').drop(1).mapNotNull { if (it.startsWith("W")) it.drop(1).toIntOrNull() else null }
            else -> emptyList()
        }
    }

    internal fun widgetIdsIn(p: Preferences): Set<Int> =
        p.asMap().filterKeys { isLayoutKey(it.name) }.values.filterIsInstance<String>().flatMap(::layoutWidgetIds).toSet()

    /** Swaps widget ids (and shortcut profile serials) inside a layout string; other lines pass through untouched. */
    internal fun remapLayout(s: String, widget: (Int) -> Int?, serials: Map<Long, Long> = emptyMap()): String =
        s.split('\n').joinToString("\n") { line ->
            val p = line.split('\t').toMutableList()
            if (p.size < 3) return@joinToString line
            when (p[1]) {
                "Widget" -> p[2].toIntOrNull()?.let(widget)?.let { p[2] = it.toString() }
                "Stack" -> p[2] = p[2].split('\u001F').mapIndexed { i, c ->
                    if (i > 0 && c.startsWith("W")) c.drop(1).toIntOrNull()?.let(widget)?.let { "W$it" } ?: c else c
                }.joinToString("\u001F")
                "Shortcut" -> {
                    val ref = p[2].split('\u001F').toMutableList()
                    val to = ref.getOrNull(2)?.toLongOrNull()?.let(serials::get)
                    if (to != null) {
                        ref[2] = to.toString()
                        p[2] = ref.joinToString("\u001F")
                    }
                }
            }
            p.joinToString("\t")
        }

    // ---- typed JSON for DataStore -------------------------------------------------------------------------------

    internal fun prefsToJson(p: Preferences): JSONObject {
        val arr = JSONArray()
        p.asMap().forEach { (k, v) ->
            if (skipKey(k.name)) return@forEach
            val e = JSONObject().put("k", k.name)
            when (v) {
                is Boolean -> e.put("t", "b").put("v", v)
                is Int -> e.put("t", "i").put("v", v)
                is Long -> e.put("t", "l").put("v", v)
                is Float -> e.put("t", "f").put("v", v.toString())
                is Double -> e.put("t", "d").put("v", v.toString())
                is String -> e.put("t", "s").put("v", v)
                is Set<*> -> e.put("t", "ss").put("v", JSONArray(v.filterIsInstance<String>()))
                is ByteArray -> e.put("t", "ba").put("v", Base64.encodeToString(v, Base64.NO_WRAP))
                else -> return@forEach
            }
            arr.put(e)
        }
        return JSONObject().put("entries", arr)
    }

    /** Throws on anything malformed; unknown value types (from a newer version) are skipped. */
    internal fun prefsFromJson(o: JSONObject): Preferences {
        val m = mutablePreferencesOf()
        val arr = o.getJSONArray("entries")
        for (i in 0 until arr.length()) {
            val e = arr.getJSONObject(i)
            val k = e.getString("k")
            require(k.isNotEmpty() && k.length <= 256)
            when (e.getString("t")) {
                "b" -> m[booleanPreferencesKey(k)] = e.getBoolean("v")
                "i" -> m[intPreferencesKey(k)] = e.getInt("v")
                "l" -> m[longPreferencesKey(k)] = e.getLong("v")
                "f" -> m[floatPreferencesKey(k)] = e.getString("v").toFloat()
                "d" -> m[doublePreferencesKey(k)] = e.getString("v").toDouble()
                "s" -> m[stringPreferencesKey(k)] = e.getString("v")
                "ss" -> {
                    val a = e.getJSONArray("v")
                    m[stringSetPreferencesKey(k)] = (0 until a.length()).map { a.getString(it) }.toSet()
                }
                "ba" -> m[byteArrayPreferencesKey(k)] = Base64.decode(e.getString("v"), Base64.NO_WRAP)
                else -> Unit
            }
        }
        return m.toPreferences()
    }

    @Suppress("UNCHECKED_CAST")
    private fun MutablePreferences.putAny(key: Preferences.Key<*>, value: Any) {
        this[key as Preferences.Key<Any>] = value
    }

    // ---- widgets ------------------------------------------------------------------------------------------------

    private fun widgetEntries(ctx: Context, ids: Set<Int>): List<WidgetEntry> {
        val am = AppWidgetManager.getInstance(ctx)
        val um = ctx.getSystemService(UserManager::class.java)
        val waiting = WidgetRestore.readPending(ctx).first.associateBy { it.id }
        return ids.sorted().mapNotNull { id ->
            if (id < 0) return@mapNotNull waiting[id]
            val info = runCatching { am.getAppWidgetInfo(id) }.getOrNull() ?: return@mapNotNull null
            val o = runCatching { am.getAppWidgetOptions(id) }.getOrNull()
            WidgetEntry(
                id = id,
                provider = info.provider.flattenToString(),
                serial = runCatching { um.getSerialNumberForUser(info.profile) }.getOrDefault(0L),
                label = runCatching { info.loadLabel(ctx.packageManager) }.getOrNull() ?: info.provider.packageName,
                minW = o?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH) ?: 0,
                minH = o?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT) ?: 0,
                maxW = o?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH) ?: 0,
                maxH = o?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT) ?: 0,
            )
        }
    }

    // ---- writing a backup -------------------------------------------------------------------------------------

    private fun deviceName(): String {
        val maker = Build.MANUFACTURER.orEmpty().replaceFirstChar { it.titlecase(Locale.getDefault()) }
        val model = Build.MODEL.orEmpty()
        return if (model.startsWith(maker, ignoreCase = true)) model else "$maker $model".trim()
    }

    /** Writes a complete backup zip to [out] (closes it). [includeFiles] adds the wallpaper and custom icons. */
    internal suspend fun write(ctx: Context, out: OutputStream, includeFiles: Boolean) {
        val stores = storeNames(ctx).mapNotNull { name -> readStore(ctx, name)?.let { name to it } }.toMap().toMutableMap()
        val main = stores[MAIN_STORE] ?: mutablePreferencesOf().toPreferences().also { stores[MAIN_STORE] = it }
        val shared = sharedPrefsNames(ctx).mapNotNull { name -> readSharedPrefs(ctx, name)?.let { name to it } }
        val widgets = widgetEntries(ctx, stores.values.flatMap(::widgetIdsIn).toSet())
        val files = if (includeFiles) userFiles(ctx) else emptyList()

        val manifest = JSONObject()
            .put("format", FORMAT)
            .put("schema", SCHEMA)
            .put("appVersion", BuildConfig.VERSION_NAME)
            .put("appVersionCode", BuildConfig.VERSION_CODE)
            .put("created", System.currentTimeMillis())
            .put("device", deviceName())
            .put("sdk", Build.VERSION.SDK_INT)
            .put("files", includeFiles)
            .put("profiles", JSONArray(profiles(ctx).map { (serial, kind) -> JSONObject().put("serial", serial).put("kind", kind) }))
            .put("counts", JSONObject().put("settings", main.asMap().keys.count { !skipKey(it.name) }).put("widgets", widgets.size).put("files", files.size))

        ZipOutputStream(out.buffered()).use { zip ->
            fun put(name: String, bytes: ByteArray) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
            put("manifest.json", manifest.toString(1).toByteArray())
            stores.forEach { (name, p) -> put("datastore/$name.json", prefsToJson(p).toString().toByteArray()) }
            shared.forEach { (name, bytes) -> put("shared_prefs/$name.xml", bytes) }
            put("widgets.json", JSONObject().put("widgets", JSONArray(widgets.map { it.toJson() })).toString(1).toByteArray())
            files.forEach { rel ->
                val f = File(ctx.filesDir, rel)
                if (!f.isFile || f.length() > MAX_ENTRY) return@forEach
                zip.putNextEntry(ZipEntry("files/$rel"))
                f.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    /** "Back up now": writes a full backup to a file you picked. */
    suspend fun backupTo(ctx: Context, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            val ok = runCatching {
                ctx.contentResolver.openOutputStream(uri, "w")?.let { write(ctx, it, includeFiles = true); true } ?: false
            }.onFailure { Log.w(TAG, "backup failed", it) }.getOrDefault(false)
            if (!ok) runCatching { DocumentsContract.deleteDocument(ctx.contentResolver, uri) }
            ok
        }
    }

    // ---- reading + checking a backup --------------------------------------------------------------------------

    /** Copies the picked file in and checks every part of it. Throws [BackupException] with a readable reason. */
    suspend fun open(ctx: Context, uri: Uri): BackupFile = withContext(Dispatchers.IO) {
        val tmp = File(ctx.cacheDir, "restore_in.$EXTENSION")
        val copied = runCatching {
            ctx.contentResolver.openInputStream(uri)?.use { input -> tmp.outputStream().use { copyLimited(input, it, MAX_FILE) } }
        }.getOrNull()
        if (copied == null) throw BackupException("Couldn't open that file.")
        read(ctx, tmp)
    }

    private fun copyLimited(input: InputStream, out: OutputStream, limit: Long): Long {
        val buf = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > limit) throw BackupException("This file is too big to be a Fluid AI backup.")
            out.write(buf, 0, n)
        }
        return total
    }

    private fun safeEntryName(n: String): Boolean =
        n.length in 1..256 && !n.startsWith("/") && '\\' !in n && ".." !in n && "//" !in n && n.all { it.code in 0x20..0x7E }

    internal fun read(ctx: Context, file: File): BackupFile {
        val zip = try {
            ZipFile(file)
        } catch (e: Exception) {
            throw BackupException(NOT_BACKUP)
        }
        zip.use { z ->
            val entries = z.entries().toList()
            if (entries.size > MAX_ENTRIES) throw BackupException(DAMAGED)
            var total = 0L
            fun count(n: Long) {
                total += n
                if (total > MAX_TOTAL) throw BackupException(TOO_BIG)
            }
            fun bytes(e: ZipEntry): ByteArray {
                val out = java.io.ByteArrayOutputStream()
                z.getInputStream(e).use { copyLimited(it, out, MAX_ENTRY) }
                count(out.size().toLong())
                return out.toByteArray()
            }
            /** Unpacks [e] only to measure it: the declared size in a zip can't be trusted. */
            fun measure(e: ZipEntry) {
                val sink = object : OutputStream() {
                    override fun write(b: Int) = Unit
                    override fun write(b: ByteArray, off: Int, len: Int) = Unit
                }
                count(z.getInputStream(e).use { copyLimited(it, sink, MAX_ENTRY) })
            }
            val manifestEntry = z.getEntry("manifest.json") ?: throw BackupException(NOT_BACKUP)
            val manifest = runCatching { JSONObject(String(bytes(manifestEntry))) }.getOrNull() ?: throw BackupException(NOT_BACKUP)
            if (manifest.optString("format") != FORMAT) throw BackupException(NOT_BACKUP)
            val schema = manifest.optInt("schema", -1)
            if (schema < 1) throw BackupException(NOT_BACKUP)
            if (schema > SCHEMA) throw BackupException(NEWER)

            val stores = mutableMapOf<String, Preferences>()
            val shared = mutableMapOf<String, ByteArray>()
            val files = mutableListOf<String>()
            var widgets = emptyList<WidgetEntry>()
            for (e in entries) {
                if (e.isDirectory) continue
                val n = e.name
                if (!safeEntryName(n)) throw BackupException(DAMAGED)
                when {
                    n == "manifest.json" -> Unit
                    n == "widgets.json" -> {
                        val arr = runCatching { JSONObject(String(bytes(e))).getJSONArray("widgets") }.getOrNull() ?: throw BackupException(DAMAGED)
                        widgets = (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(WidgetEntry::fromJson) }
                    }
                    n.startsWith("datastore/") && n.endsWith(".json") -> {
                        val name = n.removePrefix("datastore/").removeSuffix(".json")
                        if (!NAME.matches(name) || SECRETISH_FILE.containsMatchIn(name)) continue
                        stores[name] = runCatching { prefsFromJson(JSONObject(String(bytes(e)))) }.getOrNull() ?: throw BackupException(DAMAGED)
                    }
                    n.startsWith("shared_prefs/") && n.endsWith(".xml") -> {
                        val name = n.removePrefix("shared_prefs/").removeSuffix(".xml")
                        if (!sharedName(name)) continue
                        val b = bytes(e)
                        if (!validPrefsXml(b)) throw BackupException(DAMAGED)
                        shared[name] = b
                    }
                    n.startsWith("files/") -> {
                        val rel = n.removePrefix("files/")
                        if (!allowedFile(rel)) continue
                        if (e.size > MAX_ENTRY) throw BackupException(DAMAGED)
                        measure(e)
                        if (rel.substringAfterLast('.', "").lowercase() in IMAGE_EXT) {
                            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                            z.getInputStream(e).use { BitmapFactory.decodeStream(it, null, bounds) }
                            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw BackupException(DAMAGED)
                        }
                        files += rel
                    }
                    else -> Unit // something a newer version added within the same schema: left alone
                }
            }
            val main = stores[MAIN_STORE] ?: throw BackupException(DAMAGED)

            val serials = serialMap(ctx, manifest)
            val mapped = widgets.map { w -> serials[w.serial]?.let { w.copy(serial = it) } ?: w }
            val layout = main.asMap().entries.firstOrNull { it.key.name == "workspace" }?.value as? String
            val lines = layout.orEmpty().split('\n').map { it.split('\t') }.filter { it.size >= 7 }
            val summary = BackupSummary(
                created = manifest.optLong("created"),
                device = manifest.optString("device").ifBlank { "another phone" }.take(80),
                appVersion = manifest.optString("appVersion").take(32),
                settings = main.asMap().size,
                pages = (lines.mapNotNull { it.getOrNull(7)?.toIntOrNull() }.maxOrNull() ?: 0) + 1,
                homeItems = lines.size,
                widgets = lines.count { it[1] == "Widget" },
                customIcons = files.count { it.startsWith("icons/") },
                wallpaper = files.any { !it.startsWith("icons/") },
                hiddenApps = (main.asMap().entries.firstOrNull { it.key.name == "hidden" }?.value as? Set<*>)?.size ?: 0,
                otherVersion = manifest.optLong("appVersionCode") != BuildConfig.VERSION_CODE.toLong(),
            )
            return BackupFile(file, summary, stores, shared, mapped, files, serials, manifest.optBoolean("files", files.isNotEmpty()))
        }
    }

    // ---- restoring ----------------------------------------------------------------------------------------------

    /** Brings a backup's settings up to this phone and this version. */
    private suspend fun migrate(ctx: Context, name: String, prefs: Preferences, b: BackupFile, widgetIds: Map<Int, Int>): Preferences {
        val m = prefs.toMutablePreferences()
        // Secrets and per-phone state are never restored: keep this phone's own values.
        m.asMap().keys.toList().filter { skipKey(it.name) }.forEach { m.remove(it) }
        readStore(ctx, name)?.asMap()?.forEach { (k, v) -> if (skipKey(k.name)) m.putAny(k, v) }
        m.asMap().toList().forEach { (k, v) ->
            when (v) {
                is String -> {
                    var s = v
                    if (name == MAIN_STORE && isLayoutKey(k.name)) s = remapLayout(s, widgetIds::get, b.serialMap)
                    s = remapSerials(s, b.serialMap)
                    if (s != v) m.putAny(k, s)
                }
                is Set<*> -> if (b.serialMap.isNotEmpty()) {
                    val next = v.filterIsInstance<String>().map { remapSerials(it, b.serialMap) }.toSet()
                    if (next != v) m.putAny(k, next)
                }
            }
        }
        if (name == MAIN_STORE) {
            // You'd set the launcher up already: don't show the first-run wizard again.
            m[booleanPreferencesKey("setup_done")] = true
            if (m.asMap().keys.any { it.name == "workspace" }) m[booleanPreferencesKey("home_seeded")] = true
            // A custom icon whose picture isn't there would show blank: fall back to the app's own icon.
            val key = stringSetPreferencesKey("icon_overrides")
            m[key]?.let { overrides ->
                val pictures = if (b.includesFiles) {
                    b.files.filter { it.startsWith("icons/") }.map { it.removePrefix("icons/") }.toSet()
                } else {
                    File(ctx.filesDir, "icons").list().orEmpty().toSet()
                }
                m[key] = overrides.filter { e ->
                    val spec = e.substringAfter('\t', "")
                    !spec.startsWith("photo:") || spec.removePrefix("photo:") in pictures
                }.toSet()
            }
        }
        return m.toPreferences()
    }

    /**
     * Writes everything the backup will change into a staging folder. Nothing live is touched here.
     * [bound] maps a backup widget id to the new id it was bound to; [configure] lists new ids whose setup screen
     * should open from the home screen.
     */
    internal suspend fun stage(ctx: Context, b: BackupFile, bound: Map<Int, Int>, configure: List<Int>) = withContext(Dispatchers.IO) {
        val dir = stageDir(ctx)
        dir.deleteRecursively()
        check(dir.mkdirs()) { "can't create staging folder" }
        val ops = JSONArray()
        var n = 0
        fun op(target: String, staged: String?) {
            ops.put(JSONObject().put("target", target).apply { if (staged != null) put("staged", staged) })
        }
        fun stagedFile(): Pair<String, File> = "s${n++}".let { it to File(dir, it) }

        // Widgets that came back get their new id; the others a placeholder ("Tap to restore") until they can.
        val layoutIds = b.stores.values.flatMap(::widgetIdsIn).toSet()
        val known = b.widgets.associateBy { it.id }
        var placeholder = minOf(0, layoutIds.minOrNull() ?: 0, known.keys.minOrNull() ?: 0) - 1
        val idMap = mutableMapOf<Int, Int>()
        val pending = mutableListOf<WidgetEntry>()
        for (id in layoutIds.sorted()) {
            val newId = bound[id]
            if (newId != null) {
                idMap[id] = newId
                continue
            }
            val ph = if (id < 0) id else placeholder--
            idMap[id] = ph
            known[id]?.let { pending += it.copy(id = ph) }
        }
        for (name in (storeNames(ctx) + b.stores.keys).toSortedSet()) {
            val target = "files/datastore/$name.preferences_pb"
            val prefs = b.stores[name]
            if (prefs == null) {
                op(target, null)
                continue
            }
            val migrated = migrate(ctx, name, prefs, b, idMap)
            val (id, f) = stagedFile()
            FileOutputStream(f).use {
                PreferencesFileSerializer.writeTo(migrated, it)
                it.fd.sync()
            }
            op(target, id)
        }
        for (name in (sharedPrefsNames(ctx) + b.sharedPrefs.keys).toSortedSet()) {
            val target = "shared_prefs/$name.xml"
            op("$target.bak", null)
            val bytes = b.sharedPrefs[name]
            if (bytes == null) {
                op(target, null)
            } else {
                val (id, f) = stagedFile()
                f.writeBytes(bytes)
                op(target, id)
            }
        }
        if (b.includesFiles) {
            ZipFile(b.zipFile).use { zip ->
                fun extract(rel: String, to: File) {
                    val e = zip.getEntry("files/$rel") ?: throw BackupException(DAMAGED)
                    to.parentFile?.mkdirs()
                    zip.getInputStream(e).use { input -> to.outputStream().use { copyLimited(input, it, MAX_ENTRY) } }
                }
                val top = b.files.filter { '/' !in it }
                for (rel in (userFiles(ctx).filter { '/' !in it } + top).toSortedSet()) {
                    if (rel in top) {
                        val (id, f) = stagedFile()
                        extract(rel, f)
                        op("files/$rel", id)
                    } else {
                        op("files/$rel", null)
                    }
                }
                for (folder in FILE_DIRS) {
                    val inside = b.files.filter { it.startsWith("$folder/") }
                    if (inside.isEmpty()) {
                        op("files/$folder", null)
                        continue
                    }
                    val (id, d) = stagedFile()
                    d.mkdirs()
                    inside.forEach { rel -> extract(rel, File(d, rel.substringAfter('/'))) }
                    op("files/$folder", id)
                }
            }
        }
        val pendingTarget = "files/backup_state/${WidgetRestore.FILE_NAME}"
        if (pending.isEmpty() && configure.isEmpty()) {
            op(pendingTarget, null)
        } else {
            val (id, f) = stagedFile()
            f.writeText(WidgetRestore.encode(pending, configure))
            op(pendingTarget, id)
        }
        val wallpaper = b.includesFiles && WALLPAPER_FILE in b.files
        File(dir, "plan.json").writeText(JSONObject().put("ops", ops).put("wallpaper", wallpaper).toString())
        FileOutputStream(File(dir, "READY")).use {
            it.write('1'.code)
            it.fd.sync()
        }
    }

    private class Op(val target: File, val staged: File?)

    private fun aside(f: File) = File(f.path + ".restore-old")

    /**
     * Swaps a staged restore in by renames, all or nothing. Runs before anything has the files open (process start).
     * A crash part-way is rolled back on the next start; a crash while tidying up finishes the tidy-up.
     */
    @Synchronized
    fun applyStaged(ctx: Context): Boolean {
        val dir = stageDir(ctx)
        if (!dir.exists()) return false
        val plan = runCatching { JSONObject(File(dir, "plan.json").readText()) }.getOrNull()
        if (plan == null || !File(dir, "READY").exists()) {
            dir.deleteRecursively()
            return false
        }
        val root = root(ctx)
        val ops = plan.getJSONArray("ops").let { arr ->
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                Op(File(root, o.getString("target")), o.optString("staged").takeIf { it.isNotEmpty() }?.let { File(dir, it) })
            }
        }
        val journal = File(dir, "JOURNAL")
        val committed = File(dir, "COMMITTED")
        when {
            committed.exists() -> {
                ops.forEach { aside(it.target).deleteRecursively() }
                dir.deleteRecursively()
                return true
            }
            journal.exists() -> {
                rollback(ops)
                dir.deleteRecursively()
                return false
            }
        }
        journal.writeText("1")
        val done = mutableListOf<Op>()
        try {
            for (op in ops) {
                val old = aside(op.target)
                if (old.exists()) old.deleteRecursively()
                if (op.target.exists() && !op.target.renameTo(old)) error("can't move ${op.target.name} aside")
                done += op
                if (op.staged != null) {
                    op.target.parentFile?.mkdirs()
                    if (!op.staged.renameTo(op.target)) error("can't move ${op.target.name} in")
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "restore rolled back", e)
            rollback(done)
            dir.deleteRecursively()
            return false
        }
        committed.writeText("1")
        ops.forEach { aside(it.target).deleteRecursively() }
        if (plan.optBoolean("wallpaper")) runCatching { File(ctx.noBackupFilesDir, WALLPAPER_MARK).writeText("1") }
        dir.deleteRecursively()
        return true
    }

    private fun rollback(ops: List<Op>) {
        for (op in ops.reversed()) {
            val old = aside(op.target)
            // Our copy already went in (it's no longer in staging): take it out again.
            if (op.staged != null && !op.staged.exists() && op.target.exists()) op.target.deleteRecursively()
            if (old.exists()) {
                op.target.deleteRecursively()
                old.renameTo(op.target)
            }
        }
    }

    /** The restored wallpaper also becomes the phone's wallpaper, so colours and the lock screen match again. */
    private fun applyWallpaperIfMarked(ctx: Context) {
        val mark = File(ctx.noBackupFilesDir, WALLPAPER_MARK)
        if (!mark.exists()) return
        mark.delete()
        val f = File(ctx.filesDir, WALLPAPER_FILE)
        if (!f.exists()) return
        runCatching {
            f.inputStream().use { WallpaperManager.getInstance(ctx).setStream(it, null, true, WallpaperManager.FLAG_SYSTEM) }
        }.onFailure { Log.w(TAG, "wallpaper not applied", it) }
    }

    /**
     * Restores [b]: stages everything, then restarts the launcher so it all loads fresh.
     * [bound] / [configure] come from [WidgetRestore.bindForRestore].
     */
    suspend fun restore(activity: Activity, b: BackupFile, bound: Map<Int, Int>, configure: List<Int>) {
        val ctx = activity.applicationContext
        mutex.withLock { stage(ctx, b, bound, configure) }
        withContext(Dispatchers.IO) {
            // Without the start-up hook, swap now; the restart follows within a moment.
            if (!hookInstalled) {
                applyStaged(ctx)
                applyWallpaperIfMarked(ctx)
            }
            b.zipFile.delete()
        }
        // Restart outside the caller's coroutine: finishing the activity cancels it.
        val home = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_HOME)
            .setPackage(ctx.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        val handler = Handler(Looper.getMainLooper())
        handler.post {
            runCatching { activity.startActivity(home) }
            activity.finishAffinity()
            handler.postDelayed({ Process.killProcess(Process.myPid()) }, 400)
        }
    }

    // ---- Android Auto Backup snapshot --------------------------------------------------------------------------

    @Volatile
    private var lastPrint: String? = null

    private fun fingerprint(ctx: Context): String = buildString {
        storeNames(ctx).forEach { val f = storeFile(ctx, it); append(it).append(f.lastModified()).append(f.length()).append(';') }
        sharedPrefsNames(ctx).forEach { val f = File(sharedDir(ctx), "$it.xml"); append(it).append(f.lastModified()).append(f.length()).append(';') }
        WidgetRestore.file(ctx).let { append(it.lastModified()).append(';') }
        runCatching { ctx.kite.widgets.host.appWidgetIds.sorted() }.getOrNull()?.let { append(it) }
    }

    /** Keeps backup_state/auto.fluidbackup (settings, layout, widgets; pictures go to Android backup as files) current. */
    private suspend fun refreshSnapshot(ctx: Context) {
        val print = fingerprint(ctx)
        val mark = File(ctx.noBackupFilesDir, "snapshot_print")
        if (lastPrint == null) lastPrint = runCatching { mark.readText() }.getOrNull()
        val snapshot = snapshotFile(ctx)
        if (print == lastPrint && snapshot.exists()) return
        val dir = stateDir(ctx).apply { mkdirs() }
        val tmp = File(dir, "auto.tmp")
        FileOutputStream(tmp).use { write(ctx, it, includeFiles = false) }
        if (!tmp.renameTo(snapshot)) {
            tmp.delete()
            return
        }
        lastPrint = print
        runCatching { mark.writeText(print) }
        runCatching { BackupManager(ctx).dataChanged() }
    }

    // ---- "Keep a copy in a folder" --------------------------------------------------------------------------------

    data class Folder(val uri: Uri, val name: String, val last: Long)

    private fun folderFile(ctx: Context) = File(ctx.noBackupFilesDir, "backup_folder.json")

    fun folder(ctx: Context): Folder? = runCatching {
        val o = JSONObject(folderFile(ctx).readText())
        Folder(Uri.parse(o.getString("uri")), o.optString("name"), o.optLong("last"))
    }.getOrNull()

    private fun saveFolder(ctx: Context, f: Folder) {
        ctx.noBackupFilesDir.mkdirs()
        folderFile(ctx).writeText(JSONObject().put("uri", f.uri.toString()).put("name", f.name).put("last", f.last).toString())
    }

    /** Remembers the folder you picked (keeping access to it across restarts), or forgets it when [tree] is null. */
    fun setFolder(ctx: Context, tree: Uri?) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        if (tree == null) {
            folder(ctx)?.let { runCatching { ctx.contentResolver.releasePersistableUriPermission(it.uri, flags) } }
            folderFile(ctx).delete()
            return
        }
        ctx.contentResolver.takePersistableUriPermission(tree, flags)
        val name = runCatching {
            val doc = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            ctx.contentResolver.query(doc, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: "your folder"
        saveFolder(ctx, Folder(tree, name, 0L))
    }

    private suspend fun folderCopyIfDue(ctx: Context) {
        val f = folder(ctx) ?: return
        if (System.currentTimeMillis() - f.last < 20 * 60 * 60 * 1000L) return
        copyToFolder(ctx)
    }

    /** Refreshes the one backup file in your folder now. Called at most once a day from the background. */
    suspend fun copyToFolder(ctx: Context): Boolean = withContext(Dispatchers.IO) {
        val f = folder(ctx) ?: return@withContext false
        val cr = ctx.contentResolver
        if (cr.persistedUriPermissions.none { it.uri == f.uri && it.isWritePermission }) {
            // Access was taken away (folder deleted, app data moved): stop trying.
            folderFile(ctx).delete()
            return@withContext false
        }
        val tmp = File(ctx.cacheDir, "folder_copy.tmp")
        try {
            FileOutputStream(tmp).use { write(ctx, it, includeFiles = true) }
            val doc = findOrCreate(ctx, f.uri, FOLDER_FILE) ?: return@withContext false
            val out = runCatching { cr.openOutputStream(doc, "wt") }.getOrNull() ?: cr.openOutputStream(doc, "w") ?: return@withContext false
            out.use { o -> tmp.inputStream().use { it.copyTo(o) } }
            saveFolder(ctx, f.copy(last = System.currentTimeMillis()))
            true
        } catch (e: Exception) {
            Log.w(TAG, "folder copy failed", e)
            false
        } finally {
            tmp.delete()
        }
    }

    private fun findOrCreate(ctx: Context, tree: Uri, name: String): Uri? {
        val cr = ctx.contentResolver
        val treeId = DocumentsContract.getTreeDocumentId(tree)
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, treeId)
        cr.query(children, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
            while (c.moveToNext()) {
                if (c.getString(1) == name) return DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0))
            }
        }
        return DocumentsContract.createDocument(cr, DocumentsContract.buildDocumentUriUsingTree(tree, treeId), MIME, name)
    }
}
