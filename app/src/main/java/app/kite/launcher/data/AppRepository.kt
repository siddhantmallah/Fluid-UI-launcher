package app.kite.launcher.data

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.graphics.Bitmap
import android.graphics.Rect
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import app.kite.launcher.system.AppLock
import android.os.UserManager
import android.provider.MediaStore
import android.util.LruCache
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import app.kite.launcher.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.Collator

enum class ProfileKind(private val baseTitle: String) {
    Personal("Personal"), Work("Work"), Private("Private"), Clone("Clone");

    /** Samsung builds Secure Folder on Android's Private Space, so call it what the phone calls it. */
    val title: String
        get() = if (this == Private && Build.MANUFACTURER.equals("samsung", ignoreCase = true)) "Secure Folder" else baseTitle
}

/** One launchable activity, in one user profile. */
data class AppEntry(
    val key: String,
    val component: ComponentName,
    val user: UserHandle,
    val label: String,
    val profile: ProfileKind,
    val canUninstall: Boolean,
    internal val info: LauncherActivityInfo,
) {
    val packageName: String get() = component.packageName
}

data class Profile(val user: UserHandle, val kind: ProfileKind, val quiet: Boolean)

/** Colours for Material You themed icons (Android 13+). */
data class IconStyle(
    val themed: Boolean,
    val background: Int,
    val foreground: Int,
    val pack: String = "",
    val shape: IconShape = IconShape.System,
    /** Android 16: make themed icons for apps that don't ship one. */
    val themeAll: Boolean = false,
    val look: IconLook = IconLook.Original,
    /** Light, dark, clear or tinted tiles (Icon tone in Settings). */
    val finish: IconFinish = IconFinish.Light,
    /** The colour for tinted tiles; 0 otherwise. */
    val tint: Int = 0,
)

/**
 * Talks to [LauncherApps] — the platform API every launcher uses — so work profiles,
 * Private Space, app shortcuts and package changes all come for free.
 */
class AppRepository(private val context: Context) {
    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val userManager = context.getSystemService(UserManager::class.java)
    private val pm: PackageManager = context.packageManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val reloads = Channel<Unit>(Channel.CONFLATED)

    private val _apps = MutableStateFlow<List<AppEntry>>(emptyList())
    val apps: StateFlow<List<AppEntry>> = _apps.asStateFlow()

    private val _profiles = MutableStateFlow<List<Profile>>(emptyList())
    val profiles: StateFlow<List<Profile>> = _profiles.asStateFlow()

    @Volatile private var shortcutCache: List<ShortcutInfo>? = null

    /** Last-known labels and icons on disk: a head start for cold starts, always replaced by fresh ones. */
    private val disk = DiskCache(context)

    /** The labels as last saved to [disk] (null: not read yet, i.e. the first load of this process). */
    private var savedLabels: Map<String, DiskCache.Label>? = null

    /** Icons shown from [disk] while their fresh render runs, so an unchanged render isn't written again. */
    private val diskShown = java.util.concurrent.ConcurrentHashMap<String, Bitmap>()

    private val iconCache = object : LruCache<String, ImageBitmap>(
        (Runtime.getRuntime().maxMemory() / 8).coerceAtMost(48L * 1024 * 1024).toInt(),
    ) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }

    private val callback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) = changed(packageName)
        override fun onPackageAdded(packageName: String, user: UserHandle) = changed(packageName)
        override fun onPackageChanged(packageName: String, user: UserHandle) = changed(packageName)
        override fun onPackagesAvailable(packageNames: Array<String>, user: UserHandle, replacing: Boolean) =
            packageNames.forEach(::changed)
        override fun onPackagesUnavailable(packageNames: Array<String>, user: UserHandle, replacing: Boolean) =
            packageNames.forEach(::changed)
        override fun onShortcutsChanged(packageName: String, shortcuts: List<ShortcutInfo>, user: UserHandle) {
            shortcutCache = null
            evict("sc:$packageName/")
        }
    }

    private val profileReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = refresh()
    }

    init {
        launcherApps.registerCallback(callback, Handler(Looper.getMainLooper()))
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_MANAGED_PROFILE_ADDED)
            addAction(Intent.ACTION_MANAGED_PROFILE_REMOVED)
            addAction(Intent.ACTION_MANAGED_PROFILE_AVAILABLE)
            addAction(Intent.ACTION_MANAGED_PROFILE_UNAVAILABLE)
            addAction(Intent.ACTION_MANAGED_PROFILE_UNLOCKED)
            // Android 15+ (Private Space and other profile types).
            addAction("android.intent.action.PROFILE_ADDED")
            addAction("android.intent.action.PROFILE_REMOVED")
            addAction("android.intent.action.PROFILE_AVAILABLE")
            addAction("android.intent.action.PROFILE_UNAVAILABLE")
        }
        ContextCompat.registerReceiver(context, profileReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        scope.launch {
            for (request in reloads) runCatching { load() }
        }
        refresh()
    }

    fun refresh() {
        reloads.trySend(Unit)
    }

    private fun changed(packageName: String) {
        evict("$packageName/")
        evict("sc:$packageName/")
        shortcutCache = null
        refresh()
    }

    private fun evict(prefix: String) {
        iconCache.snapshot().keys.filter { it.startsWith(prefix) }.forEach { iconCache.remove(it) }
    }

    private fun load() {
        val me = Process.myUserHandle()
        val users = launcherApps.profiles
        val profiles = users.map { user ->
            Profile(user, kindOf(user), user != me && runCatching { userManager.isQuietModeEnabled(user) }.getOrDefault(false))
        }
        val kinds = profiles.associate { it.user to it.kind }
        val selfHome = ComponentName(context, MainActivity::class.java)
        val found = users.flatMap { user ->
            launcherApps.getActivityList(null, user).mapNotNull { info ->
                val cn = info.componentName
                if (cn == selfHome) null else Triple(keyOf(cn, user), user, info)
            }
        }
        fun entry(key: String, user: UserHandle, info: LauncherActivityInfo, label: String) = AppEntry(
            key = key,
            component = info.componentName,
            user = user,
            label = label,
            profile = kinds[user] ?: ProfileKind.Work,
            canUninstall = info.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM == 0,
            info = info,
        )
        val collator = Collator.getInstance()
        _profiles.value = profiles.sortedBy { it.kind.ordinal }

        val locale = context.resources.configuration.locales.toLanguageTags()
        val fresh = HashMap<String, String>(found.size * 2)
        // Loading a label opens the app's resources, the slow part of a cold start. On the first load of a run,
        // show the labels saved last time straight away (same app build and language only); the fresh ones below
        // then replace them, so a stale one is only ever on screen for a moment.
        if (savedLabels == null) {
            val saved = disk.readLabels(locale).also { savedLabels = it }
            if (saved.isNotEmpty()) {
                var hits = 0
                val quick = found.map { (key, user, info) ->
                    val label = saved[key]?.takeIf { it.stamp == stampOf(info) }?.label?.also { hits++ }
                        ?: labelOf(info).also { fresh[key] = it }
                    entry(key, user, info, label)
                }
                if (hits > 0) _apps.value = quick.sortedWith(compareBy(collator) { it.label })
            }
        }
        val list = found.map { (key, user, info) -> entry(key, user, info, fresh[key] ?: labelOf(info)) }
        _apps.value = list.sortedWith(compareBy(collator) { it.label })

        // Save for next time when anything changed. Private Space apps never leave memory.
        val next = list.filter { it.profile != ProfileKind.Private }.associate { it.key to DiskCache.Label(stampOf(it.info), it.label) }
        if (next.isNotEmpty() && next != savedLabels) {
            disk.writeLabels(locale, next)
            savedLabels = next
        }
    }

    private fun labelOf(info: LauncherActivityInfo): String =
        info.label?.toString()?.trim().orEmpty().ifEmpty { info.componentName.packageName }

    /** Changes whenever the app is updated (its APK moves to a new folder), so saved labels and icons expire. */
    private fun stampOf(info: LauncherActivityInfo): String = info.applicationInfo.sourceDir.orEmpty()

    /**
     * True when the app behind a home-screen [key] is gone for good: uninstalled, or its launcher activity removed
     * or disabled, in a profile that's unlocked right now. Apps in a paused work profile, a locked Private Space,
     * a profile still locked after a restart, or a profile Android doesn't show us are never "gone": they come
     * back when it opens, and their icons must still be there. Call off the main thread.
     */
    fun isGone(key: String): Boolean {
        val cn = ComponentName.unflattenFromString(key.substringBeforeLast('#')) ?: return false
        val serial = key.substringAfterLast('#', "").toLongOrNull() ?: return false
        val user = runCatching { userManager.getUserForSerialNumber(serial) }.getOrNull() ?: return false
        if (user != Process.myUserHandle() && runCatching { userManager.isQuietModeEnabled(user) }.getOrDefault(true)) return false
        if (!runCatching { userManager.isUserUnlocked(user) }.getOrDefault(false)) return false
        return runCatching { !launcherApps.isActivityEnabled(cn, user) }.getOrDefault(false)
    }

    private fun keyOf(cn: ComponentName, user: UserHandle) =
        "${cn.flattenToShortString()}#${userManager.getSerialNumberForUser(user)}"

    private fun kindOf(user: UserHandle): ProfileKind {
        if (user == Process.myUserHandle()) return ProfileKind.Personal
        if (Build.VERSION.SDK_INT >= 35) {
            val type = runCatching { launcherApps.getLauncherUserInfo(user)?.userType }.getOrNull()
            return when (type) {
                "android.os.usertype.profile.PRIVATE" -> ProfileKind.Private
                "android.os.usertype.profile.CLONE" -> ProfileKind.Clone
                else -> ProfileKind.Work
            }
        }
        return ProfileKind.Work
    }

    /** Pause/resume a work profile, or lock/unlock Private Space. Only the default launcher may do this. */
    fun setQuietMode(user: UserHandle, quiet: Boolean): Boolean {
        if (Build.VERSION.SDK_INT < 28) return false
        return try {
            userManager.requestQuietModeEnabled(quiet, user)
            true
        } catch (e: SecurityException) {
            false
        } finally {
            refresh()
        }
    }

    // ---- launching ---------------------------------------------------------------------------

    /** Opens the app — after the app lock prompt when it's locked. */
    fun launch(app: AppEntry, bounds: Rect?, options: Bundle?): Boolean {
        val key = AppLock.keyFor(app)
        if (!AppLock.isLocked(key)) return startApp(app, bounds, options)
        AppLock.open(key, app.label) { startApp(app, bounds, options) }
        return true
    }

    private fun startApp(app: AppEntry, bounds: Rect?, options: Bundle?): Boolean = try {
        launcherApps.startMainActivity(app.component, app.user, bounds, options)
        true
    } catch (e: Exception) {
        false
    }

    fun openAppInfo(app: AppEntry, bounds: Rect? = null) {
        runCatching { launcherApps.startAppDetailsActivity(app.component, app.user, bounds, null) }
    }

    fun uninstall(app: AppEntry) {
        val intent = Intent(Intent.ACTION_DELETE, Uri.fromParts("package", app.packageName, null))
            .putExtra("android.intent.extra.USER", app.user)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    // ---- app shortcuts (long-press actions like "New message") ---------------------------------

    fun hasShortcutAccess(): Boolean = runCatching { launcherApps.hasShortcutHostPermission() }.getOrDefault(false)

    suspend fun shortcutsFor(app: AppEntry): List<ShortcutInfo> = withContext(Dispatchers.IO) {
        if (!hasShortcutAccess()) return@withContext emptyList()
        val query = LauncherApps.ShortcutQuery()
            .setPackage(app.packageName)
            .setActivity(app.component)
            .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST)
        runCatching { launcherApps.getShortcuts(query, app.user).orEmpty() }.getOrDefault(emptyList())
            .filter { it.isEnabled }
            .sortedWith(compareBy({ if (it.isDeclaredInManifest) 0 else 1 }, { it.rank }))
            .take(5)
    }

    suspend fun allShortcuts(): List<ShortcutInfo> = withContext(Dispatchers.IO) {
        shortcutCache?.let { return@withContext it }
        if (!hasShortcutAccess()) return@withContext emptyList()
        val query = LauncherApps.ShortcutQuery()
            .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST)
        val list = launcherApps.profiles.flatMap { user ->
            runCatching { launcherApps.getShortcuts(query, user).orEmpty() }.getOrDefault(emptyList())
        }.filter { it.isEnabled }
        shortcutCache = list
        list
    }

    fun startShortcut(shortcut: ShortcutInfo, bounds: Rect?): Boolean {
        val start = { runCatching { launcherApps.startShortcut(shortcut, bounds, null) }.isSuccess }
        val key = AppLock.keyFor(shortcut.`package`, shortcut.userHandle)
        if (!AppLock.isLocked(key)) return start()
        AppLock.open(key, shortcut.shortLabel?.toString() ?: labelOf(shortcut.`package`, shortcut.userHandle)) { start() }
        return true
    }

    private fun labelOf(packageName: String, user: UserHandle): String =
        _apps.value.firstOrNull { it.packageName == packageName && it.user == user }?.label ?: packageName

    fun serialOf(user: UserHandle): Long = userManager.getSerialNumberForUser(user)

    private fun userOf(serial: Long): UserHandle? = runCatching { userManager.getUserForSerialNumber(serial) }.getOrNull()

    /** The live ShortcutInfo behind a shortcut placed on the home screen (null if the app removed it). */
    suspend fun shortcutFor(item: HomeItem): ShortcutInfo? = withContext(Dispatchers.IO) {
        val user = userOf(item.shortcutUserSerial) ?: return@withContext null
        if (!hasShortcutAccess()) return@withContext null
        val query = LauncherApps.ShortcutQuery()
            .setPackage(item.shortcutPackage)
            .setShortcutIds(listOf(item.shortcutId))
            .setQueryFlags(
                LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED or LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                    LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST,
            )
        runCatching { launcherApps.getShortcuts(query, user)?.firstOrNull() }.getOrNull()
    }

    fun startShortcut(item: HomeItem, bounds: Rect?): Boolean {
        val user = userOf(item.shortcutUserSerial) ?: return false
        val start = { runCatching { launcherApps.startShortcut(item.shortcutPackage, item.shortcutId, bounds, null, user) }.isSuccess }
        val key = AppLock.keyFor(item.shortcutPackage, item.shortcutUserSerial)
        if (!AppLock.isLocked(key)) return start()
        AppLock.open(key, labelOf(item.shortcutPackage, user)) { start() }
        return true
    }

    private fun pinnedIds(packageName: String, user: UserHandle): List<String> {
        val query = LauncherApps.ShortcutQuery().setPackage(packageName).setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED)
        return runCatching { launcherApps.getShortcuts(query, user).orEmpty().map { it.id } }.getOrDefault(emptyList())
    }

    suspend fun pinShortcut(shortcut: ShortcutInfo) = withContext(Dispatchers.IO) {
        if (!hasShortcutAccess()) return@withContext
        val ids = (pinnedIds(shortcut.`package`, shortcut.userHandle) + shortcut.id).distinct()
        runCatching { launcherApps.pinShortcuts(shortcut.`package`, ids, shortcut.userHandle) }
    }

    suspend fun unpinShortcut(item: HomeItem) = withContext(Dispatchers.IO) {
        val user = userOf(item.shortcutUserSerial) ?: return@withContext
        if (!hasShortcutAccess()) return@withContext
        val ids = pinnedIds(item.shortcutPackage, user) - item.shortcutId
        runCatching { launcherApps.pinShortcuts(item.shortcutPackage, ids, user) }
    }

    suspend fun shortcutIcon(shortcut: ShortcutInfo, sizePx: Int): ImageBitmap? = withContext(Dispatchers.IO) {
        val key = "sc:${shortcut.`package`}/${shortcut.id}#${shortcut.userHandle.hashCode()}|$sizePx"
        iconCache.get(key)?.let { return@withContext it }
        val drawable = runCatching {
            launcherApps.getShortcutIconDrawable(shortcut, context.resources.displayMetrics.densityDpi)
        }.getOrNull() ?: return@withContext null
        drawable.toBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).asImageBitmap().also { iconCache.put(key, it) }
    }

    // ---- icons -----------------------------------------------------------------------------------

    fun cachedIcon(app: AppEntry, sizePx: Int, style: IconStyle, override: String? = null): ImageBitmap? =
        iconCache.get(iconKey(app, sizePx, style, override))

    suspend fun icon(app: AppEntry, sizePx: Int, style: IconStyle, override: String? = null): ImageBitmap = withContext(Dispatchers.IO) {
        val key = iconKey(app, sizePx, style, override)
        iconCache.get(key)?.let { return@withContext it }
        renderIcon(app, sizePx, style, override).also {
            iconCache.put(key, it)
            if (diskable(app, style)) saveIcon(app, key, it)
        }
    }

    /**
     * The icon as rendered on an earlier run, for a cold start to show while [icon] renders it fresh (which
     * then replaces it). Null when it was never saved, is unreadable, or the app was updated since.
     */
    suspend fun savedIcon(app: AppEntry, sizePx: Int, style: IconStyle, override: String? = null): ImageBitmap? = withContext(Dispatchers.IO) {
        if (!diskable(app, style)) return@withContext null
        val key = iconKey(app, sizePx, style, override)
        iconCache.get(key)?.let { return@withContext it }
        val bitmap = disk.readIcon(diskKey(app, key), sizePx) ?: return@withContext null
        if (diskShown.size > 1000) diskShown.clear()
        diskShown[key] = bitmap
        bitmap.asImageBitmap()
    }

    /** Saves a fresh render unless the copy on disk (shown a moment ago) already looks the same. */
    private fun saveIcon(app: AppEntry, key: String, icon: ImageBitmap) {
        val bitmap = icon.asAndroidBitmap()
        val shown = diskShown.remove(key)
        if (shown != null && DiskCache.sameIcon(bitmap, shown)) return
        disk.writeIcon(diskKey(app, key), bitmap)
    }

    /**
     * Icon-pack icons skip the disk (a pack update wouldn't expire them), and so does Private Space, whose
     * apps must not be readable from Kite's files while it's locked.
     */
    private fun diskable(app: AppEntry, style: IconStyle) = style.pack.isEmpty() && app.profile != ProfileKind.Private

    private fun diskKey(app: AppEntry, key: String) =
        "$key|${stampOf(app.info)}|${context.resources.displayMetrics.densityDpi}"

    private fun iconKey(app: AppEntry, sizePx: Int, style: IconStyle, override: String?) =
        "${app.key}|$sizePx|${if (style.themed) "${style.background}:${style.foreground}:${style.themeAll}" else "n"}|${style.pack}|${style.shape}|${style.look}|${style.finish}:${style.tint}|${IconLooks.VERSION}|$override"

    /** Folder that holds photos people picked as app icons. */
    val customIconDir: java.io.File get() = java.io.File(context.filesDir, "icons").apply { mkdirs() }

    private fun renderIcon(app: AppEntry, sizePx: Int, style: IconStyle, override: String?): ImageBitmap {
        // "Change icon": your own photo or a made icon replaces the app's icon entirely.
        val custom: Drawable? = when {
            override == null -> null
            override.startsWith("photo:") -> runCatching {
                android.graphics.BitmapFactory.decodeFile(java.io.File(customIconDir, override.removePrefix("photo:")).path)
            }.getOrNull()?.let { IconLooks.photo(it, style.shape, sizePx) }
            override.startsWith("make:") -> {
                val parts = override.removePrefix("make:").split(':', limit = 2)
                val color = parts.getOrNull(0)?.toLongOrNull()?.toInt() ?: 0xFF3D5AFE.toInt()
                IconLooks.made(parts.getOrNull(1).orEmpty().ifBlank { app.label.take(1) }, color, style.shape, sizePx)
            }
            else -> null
        }
        if (custom != null) {
            val badged = if (app.user != Process.myUserHandle()) pm.getUserBadgedIcon(custom, app.user) else custom
            return badged.toBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).asImageBitmap()
        }
        val look = override?.takeIf { it.startsWith("look:") }?.removePrefix("look:")
            ?.let { runCatching { IconLook.valueOf(it) }.getOrNull() } ?: style.look
        val density = context.resources.displayMetrics.densityDpi
        // An icon pack's version wins; apps it doesn't cover keep their own (themed) icon.
        val packed = if (style.pack.isNotEmpty()) IconPacks.drawableFor(context, style.pack, app.component, density) else null
        var drawable: Drawable = packed ?: runCatching { app.info.getIcon(density) }.getOrNull() ?: pm.defaultActivityIcon
        if (packed == null && style.themed && Build.VERSION.SDK_INT >= 33) {
            drawable = themed(drawable, style)
                ?: (if (style.themeAll) IconShapes.autoThemed(drawable, style.background, style.foreground, context.resources) else null)
                ?: drawable
        }
        // Icon pack icons keep their own art unless you picked a built-in style.
        if (packed == null || look != IconLook.Original) drawable = IconLooks.render(drawable, look, style.shape, style.finish, style.tint, sizePx)
        if (app.user != Process.myUserHandle()) drawable = pm.getUserBadgedIcon(drawable, app.user)
        return drawable.toBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).asImageBitmap()
    }

    /** Material You themed icon: the app's monochrome layer tinted with the wallpaper palette. */
    @RequiresApi(33)
    private fun themed(drawable: Drawable, style: IconStyle): Drawable? {
        val mono = (drawable as? AdaptiveIconDrawable)?.monochrome ?: return null
        val tinted = mono.constantState?.newDrawable()?.mutate() ?: mono.mutate()
        tinted.setTint(style.foreground)
        return AdaptiveIconDrawable(ColorDrawable(style.background), tinted)
    }

    // ---- first-run defaults -----------------------------------------------------------------------

    /** Phone, messages, browser and camera — whatever the user has set as default. */
    fun defaultFavoritePackages(): List<String> {
        val intents = listOf(
            Intent(Intent.ACTION_DIAL),
            Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MESSAGING),
            Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER),
            Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
        )
        return intents.mapNotNull(::resolvePackage).distinct()
    }

    @Suppress("DEPRECATION")
    private fun resolvePackage(intent: Intent): String? = runCatching {
        val resolved = if (Build.VERSION.SDK_INT >= 33) {
            pm.resolveActivity(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
        } else {
            pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        }?.activityInfo?.packageName
        // "android" means the system chooser: no default picked, so take the first candidate.
        if (resolved != null && resolved != "android") {
            resolved
        } else if (Build.VERSION.SDK_INT >= 33) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0)).firstOrNull()?.activityInfo?.packageName
        } else {
            pm.queryIntentActivities(intent, 0).firstOrNull()?.activityInfo?.packageName
        }
    }.getOrNull()
}
