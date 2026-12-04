package app.kite.launcher.ui.setup

import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.Telephony
import app.kite.launcher.AppItem
import app.kite.launcher.system.AppUsage
import app.kite.launcher.system.Usage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Where a "Pick for me" came from. */
internal enum class PickSource { None, Usage, Defaults }

/**
 * [keys] for the home screen; [dock] the apps that belong in the dock (phone, messages, browser, camera), whether
 * picked here or already on the home screen.
 */
internal data class AutoPicks(val keys: List<String>, val source: PickSource, val dock: List<String> = emptyList())

// Popular apps by kind, most popular first; used when Android has no default for the kind, and for social.
private val VideoPackages = listOf("com.google.android.youtube", "com.netflix.mediaclient", "com.amazon.avod.thirdpartyclient", "com.disney.disneyplus")
private val MusicPackages = listOf("com.spotify.music", "com.google.android.apps.youtube.music", "com.apple.android.music", "com.amazon.mp3")
private val PhotoPackages = listOf("com.google.android.apps.photos", "com.sec.android.gallery3d", "com.miui.gallery", "com.oneplus.gallery")
private val SocialPackages = listOf(
    "com.whatsapp", "com.instagram.android", "org.telegram.messenger", "com.facebook.katana", "com.facebook.orca",
    "com.snapchat.android", "com.twitter.android", "com.instagram.barcelona", "com.reddit.frontpage", "com.discord",
    "org.thoughtcrime.securesms", "com.zhiliaoapp.musically", "com.linkedin.android",
)

/**
 * Up to [limit] apps for the home screen. With Usage access: what you actually used most over the last two
 * weeks (today weighted in), plus phone, messages and camera if they're missing. Without it: phone, messages,
 * camera, browser, maps, music, video, mail, calendar, photos, then popular social apps you have installed.
 * Apps already on the home screen, other home apps and Settings are left out.
 */
internal suspend fun pickApps(context: Context, apps: List<AppItem>, onHome: Set<String>, limit: Int = MAX_APPS): AutoPicks =
    withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val me = android.os.Process.myUserHandle()
        val mine = apps.filter { it.entry.user == me && !it.hidden }
        // First launchable activity per package.
        val byPackage = LinkedHashMap<String, String>()
        mine.forEach { if (it.entry.packageName !in byPackage) byPackage[it.entry.packageName] = it.key }

        val homeApps = runCatching {
            queryPackages(pm, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
        }.getOrDefault(emptyList()).toSet()
        val settingsPkg = resolve(pm, Intent(android.provider.Settings.ACTION_SETTINGS))
        val excluded = homeApps + setOfNotNull(context.packageName, settingsPkg, "com.android.settings")

        val out = LinkedHashSet<String>()
        fun addPkg(pkg: String?): Boolean {
            if (pkg == null || pkg in excluded) return false
            val key = byPackage[pkg] ?: return false
            if (key in onHome) return false
            return out.add(key)
        }

        // Essentials, each resolved the way Android would open it.
        val phone = resolveIn(pm, byPackage, Intent(Intent.ACTION_DIAL))
        val messages = runCatching { Telephony.Sms.getDefaultSmsPackage(context) }.getOrNull()?.takeIf { it in byPackage }
            ?: resolveIn(pm, byPackage, Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MESSAGING))
        val camera = resolveIn(pm, byPackage, Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
            ?: resolveIn(pm, byPackage, Intent(MediaStore.ACTION_IMAGE_CAPTURE))
        val essentials = listOfNotNull(phone, messages, camera).distinct()
        val browser = resolveIn(pm, byPackage, Intent(Intent.ACTION_VIEW, Uri.parse("https://www.example.com")).addCategory(Intent.CATEGORY_BROWSABLE))

        val used = if (Usage.hasAccess(context)) mostUsed(context, excluded) else emptyList()
        val usable = used.filter { byPackage[it]?.let { k -> k !in onHome } == true }

        if (usable.isNotEmpty()) {
            val missingEssentials = essentials.count { pkg -> pkg !in usable && byPackage[pkg]?.let { it !in onHome } == true && pkg !in excluded }
            usable.take((limit - missingEssentials).coerceAtLeast(limit / 2)).forEach { addPkg(it) }
            essentials.forEach { if (out.size < limit) addPkg(it) }
        } else {
            essentials.forEach { addPkg(it) }
        }

        // Then the defaults by kind, until the home screen is full.
        if (out.size < limit) {
            val categories = categoryIndex(mine)
            val kinds: List<() -> String?> = listOf(
                { resolveIn(pm, byPackage, Intent(Intent.ACTION_VIEW, Uri.parse("https://www.example.com")).addCategory(Intent.CATEGORY_BROWSABLE)) },
                { resolveIn(pm, byPackage, Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MAPS)) ?: resolveIn(pm, byPackage, Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=cafe"))) },
                { MusicPackages.firstOrNull { it in byPackage } ?: resolveIn(pm, byPackage, Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC)) ?: categories[ApplicationInfo.CATEGORY_AUDIO]?.firstOrNull() },
                { VideoPackages.firstOrNull { it in byPackage } ?: categories[ApplicationInfo.CATEGORY_VIDEO]?.firstOrNull() },
                { resolveIn(pm, byPackage, Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_EMAIL)) },
                { resolveIn(pm, byPackage, Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR)) },
                { PhotoPackages.firstOrNull { it in byPackage } ?: resolveIn(pm, byPackage, Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY)) ?: categories[ApplicationInfo.CATEGORY_IMAGE]?.firstOrNull() },
            )
            for (kind in kinds) {
                if (out.size >= limit) break
                addPkg(runCatching { kind() }.getOrNull())
            }
            val social = SocialPackages.filter { it in byPackage } + (categories[ApplicationInfo.CATEGORY_SOCIAL] ?: emptyList())
            for (pkg in social) {
                if (out.size >= limit) break
                addPkg(pkg)
            }
        }
        val picked = out.take(limit)
        // The dock most phones ship with (Samsung's and Pixel's alike): phone, messages, browser, camera.
        val dock = listOfNotNull(phone, messages, browser, camera).distinct().mapNotNull { byPackage[it] }
        AutoPicks(picked, if (usable.isNotEmpty()) PickSource.Usage else PickSource.Defaults, dock)
    }

/** Packages by foreground time over the last 14 days, today counted twice so new habits show up. */
private suspend fun mostUsed(context: Context, excluded: Set<String>): List<String> {
    val minutes = HashMap<String, Double>()
    runCatching {
        val usm = context.getSystemService(UsageStatsManager::class.java)
        val now = System.currentTimeMillis()
        usm?.queryAndAggregateUsageStats(now - 14 * 86_400_000L, now)?.values?.forEach { s ->
            if (s.totalTimeInForeground > 0) minutes[s.packageName] = (minutes[s.packageName] ?: 0.0) + s.totalTimeInForeground / 60_000.0
        }
    }
    runCatching {
        AppUsage.today(context, 20).apps.forEach { t ->
            minutes[t.packageName] = (minutes[t.packageName] ?: 0.0) + t.foregroundMs / 60_000.0
        }
    }
    return minutes.entries
        .filter { it.value >= 2.0 && it.key !in excluded }
        .sortedByDescending { it.value }
        .map { it.key }
}

/** Installed (own-profile) packages grouped by their Play category. */
private fun categoryIndex(apps: List<AppItem>): Map<Int, List<String>> {
    if (Build.VERSION.SDK_INT < 26) return emptyMap()
    return apps
        .mapNotNull { item -> runCatching { item.entry.info.applicationInfo.category to item.entry.packageName }.getOrNull() }
        .filter { it.first != ApplicationInfo.CATEGORY_UNDEFINED }
        .groupBy({ it.first }, { it.second })
        .mapValues { (_, v) -> v.distinct() }
}

/** The app that would open [intent], if it's one of ours; otherwise the first installed app that can. */
private fun resolveIn(pm: PackageManager, installed: Map<String, String>, intent: Intent): String? {
    resolve(pm, intent)?.takeIf { it in installed }?.let { return it }
    return runCatching { queryPackages(pm, intent) }.getOrDefault(emptyList()).firstOrNull { it in installed }
}

@Suppress("DEPRECATION")
private fun resolve(pm: PackageManager, intent: Intent): String? = runCatching {
    val info = if (Build.VERSION.SDK_INT >= 33) {
        pm.resolveActivity(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
    } else {
        pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
    }
    // "android" is the chooser: no default picked yet.
    info?.activityInfo?.packageName?.takeIf { it != "android" }
}.getOrNull()

@Suppress("DEPRECATION")
private fun queryPackages(pm: PackageManager, intent: Intent): List<String> {
    val list = if (Build.VERSION.SDK_INT >= 33) {
        pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
    } else {
        pm.queryIntentActivities(intent, 0)
    }
    return list.mapNotNull { it.activityInfo?.packageName }.distinct()
}
