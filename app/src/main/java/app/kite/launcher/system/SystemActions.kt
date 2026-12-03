package app.kite.launcher.system

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.app.SearchManager
import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.Settings
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import app.kite.launcher.data.WebEngine

/** Small helpers that hand work off to the system or other apps. */
object SystemActions {
    private const val GOOGLE_APP = "com.google.android.googlequicksearchbox"

    fun start(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
    } catch (e: RuntimeException) {
        // Some ROMs throw other runtime errors for missing or disabled handlers; never take the launcher down.
        false
    }

    fun toast(context: Context, message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    fun openClock(context: Context) {
        start(context, Intent(AlarmClock.ACTION_SHOW_ALARMS))
    }

    fun openMusic(context: Context) {
        start(context, Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC))
    }

    fun openBatterySaver(context: Context) {
        start(context, Intent(android.provider.Settings.ACTION_BATTERY_SAVER_SETTINGS)) ||
            start(context, Intent(Intent.ACTION_POWER_USAGE_SUMMARY))
    }

    fun openCalendar(context: Context) {
        val today = CalendarContract.CONTENT_URI.buildUpon()
            .appendPath("time").appendPath(System.currentTimeMillis().toString()).build()
        start(context, Intent(Intent.ACTION_VIEW, today)) ||
            start(context, Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR))
    }

    /** Some app (the Google app, or another assistant) takes voice searches. */
    fun hasVoiceSearch(context: Context): Boolean =
        Gms.canHandle(context, Intent(RecognizerIntent.ACTION_WEB_SEARCH)) || Gms.canHandle(context, Intent(Intent.ACTION_VOICE_COMMAND))

    /** Voice search; with no voice app (phones without Google), the search engine's page in the browser instead. */
    fun voiceSearch(context: Context, engine: WebEngine = WebEngine.Google) {
        val ok = start(context, Intent(RecognizerIntent.ACTION_WEB_SEARCH)) ||
            start(context, Intent(Intent.ACTION_VOICE_COMMAND))
        if (ok) return
        val home = Uri.parse(engine.urlPrefix ?: "https://www.google.com/").let { "${it.scheme}://${it.host}/" }
        if (start(context, Intent(Intent.ACTION_VIEW, Uri.parse(home)))) toast(context, "No voice search on this phone — opened web search")
        else toast(context, "No voice assistant found")
    }

    fun webSearch(context: Context, query: String, engine: WebEngine) {
        val prefix = engine.urlPrefix
        val ok = if (prefix != null) {
            start(context, Intent(Intent.ACTION_VIEW, Uri.parse(prefix + Uri.encode(query))))
        } else {
            start(context, Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, query)) ||
                start(context, Intent(Intent.ACTION_VIEW, Uri.parse(WebEngine.Google.urlPrefix + Uri.encode(query))))
        }
        if (!ok) toast(context, "No browser found")
    }

    /** Play Store search; the Google Play website when the Play Store app is missing or turned off. */
    fun searchPlayStore(context: Context, query: String) {
        val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=${Uri.encode(query)}&c=apps")).setPackage(Gms.PLAY_STORE)
        val ok = (Gms.playStore(context) && start(context, market)) ||
            start(context, Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/search?q=${Uri.encode(query)}&c=apps")))
        if (!ok) toast(context, "No browser found")
    }

    fun openUrl(context: Context, text: String) {
        val url = if (text.startsWith("http://") || text.startsWith("https://")) text else "https://$text"
        if (!start(context, Intent(Intent.ACTION_VIEW, Uri.parse(url)))) toast(context, "No browser found")
    }

    fun dial(context: Context, number: String) {
        start(context, Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)))
    }

    fun setTimer(context: Context, seconds: Int) {
        val intent = Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        if (!start(context, intent)) toast(context, "No clock app found")
    }

    fun setAlarm(context: Context, hour: Int, minute: Int) {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, hour)
            .putExtra(AlarmClock.EXTRA_MINUTES, minute)
        if (!start(context, intent)) toast(context, "No clock app found")
    }

    /** Icon of the app that handles web searches (on most phones, the Google app). */
    fun searchAppIcon(context: Context, sizePx: Int): androidx.compose.ui.graphics.ImageBitmap? = runCatching {
        val pm = context.packageManager
        val search = Intent(Intent.ACTION_WEB_SEARCH)
        // Samsung and others often have no *default* search app, so fall back to the Google app, then any handler.
        @Suppress("DEPRECATION")
        val pkg = pm.resolveActivity(search, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName?.takeIf { it != "android" }
            ?: GOOGLE_APP.takeIf { runCatching { pm.getApplicationInfo(it, 0).enabled }.getOrDefault(false) }
            ?: @Suppress("DEPRECATION") pm.queryIntentActivities(search, 0).firstOrNull()?.activityInfo?.packageName
            ?: return null
        pm.getApplicationIcon(pkg).toBitmap(sizePx, sizePx).asImageBitmap()
    }.getOrNull()

    /** Google Lens, if installed (inside the Google app, or the standalone Lens app). */
    fun lensIntent(context: Context): Intent? {
        val pm = context.packageManager
        val gsa = "com.google.android.googlequicksearchbox"
        // Lens only stays open when told who's asking (as Google's own search widget does).
        val params = android.os.Bundle().apply {
            putString("caller_package", gsa)
            putLong("start_activity_time_nanos", android.os.SystemClock.elapsedRealtimeNanos())
        }
        val candidates = listOfNotNull(
            Intent(Intent.ACTION_VIEW, Uri.parse("google://lens"))
                .setPackage(gsa)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                .putExtra("lens_activity_params", params),
            pm.getLaunchIntentForPackage("com.google.ar.lens"),
        )
        @Suppress("DEPRECATION")
        return candidates.firstOrNull { pm.resolveActivity(it, 0) != null }
    }

    /** The standalone Google Lens app, if installed — the only Lens a third-party launcher may open directly. */
    fun lensAppIntent(context: Context): Intent? = runCatching { context.packageManager.getLaunchIntentForPackage("com.google.ar.lens") }.getOrNull()

    /**
     * Whether to offer Lens at all: the standalone Lens app, or the Google app's "Search with Lens" plus a camera
     * to take the photo. False on phones without Google (Huawei, Fire, AOSP), so the button stays hidden there.
     */
    fun lensAvailable(context: Context): Boolean {
        val now = android.os.SystemClock.elapsedRealtime()
        lensCheck?.let { (ok, at) -> if (now - at < 60_000L) return ok }
        val ok = lensAppIntent(context) != null || Gms.googleApp(context) && (
            Gms.canHandle(context, Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE)) ||
                Gms.canHandle(context, Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
            )
        lensCheck = ok to now
        return ok
    }

    @Volatile private var lensCheck: Pair<Boolean, Long>? = null

    /** A fresh, empty file (in Kite's cache) for the camera to save the Lens photo into. */
    fun newLensPhotoUri(context: Context): Uri? = runCatching {
        val dir = java.io.File(context.cacheDir, "lens").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = java.io.File(dir, "lens_${System.currentTimeMillis()}.jpg")
        androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    }.getOrNull()

    /** Hands a photo to Google Lens (the same door every gallery's "Search with Lens" uses). */
    fun sendToLens(context: Context, photo: Uri): Boolean {
        val send = Intent(Intent.ACTION_SEND)
            .setType("image/jpeg")
            .putExtra(Intent.EXTRA_STREAM, photo)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            .apply { clipData = ClipData.newRawUri("photo", photo) }
        val lens = Intent(send).setComponent(
            android.content.ComponentName("com.google.android.googlequicksearchbox", "com.google.android.apps.search.lens.LensShareEntryPointActivity"),
        )
        return start(context, lens) || start(context, Intent.createChooser(send, "Search with").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** "What's this song?" — hands off to Google's song search or Shazam. Kite never listens itself. */
    fun identifySong(context: Context) {
        val ok = start(context, Intent("com.google.android.googlequicksearchbox.MUSIC_SEARCH")) ||
            context.packageManager.getLaunchIntentForPackage("com.shazam.android")?.let { start(context, it) } == true
        if (!ok) toast(context, if (Gms.available(context)) "Install the Google app or Shazam to identify songs" else "Install Shazam to identify songs")
    }

    fun openWallpaperPicker(context: Context) {
        start(context, Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), "Wallpaper"))
    }

    fun copy(context: Context, text: String) {
        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Result", text))
        // Android 13+ shows its own clipboard confirmation.
        if (Build.VERSION.SDK_INT < 33) toast(context, "Copied $text")
    }

    /** Lock the screen via the gesture helper. Returns false if the helper is off. */
    fun lockScreen(): Boolean =
        Build.VERSION.SDK_INT >= 28 && KiteAccessibilityService.perform(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)

    @SuppressLint("WrongConstant")
    fun expandNotifications(context: Context) {
        if (KiteAccessibilityService.perform(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)) return
        // Fallback used by launchers for years; may be blocked on some devices.
        val ok = runCatching {
            val statusBar = context.getSystemService("statusbar")
            statusBar.javaClass.getMethod("expandNotificationsPanel").invoke(statusBar)
        }.isSuccess
        if (!ok) toast(context, "Turn on Fluid AI gestures in Settings to open notifications")
    }

    /**
     * Report an AI response (Google Play's AI-generated content policy). Copies the question and answer so you
     * can paste them, and opens a new report on the project's issue tracker — nothing is sent automatically.
     */
    fun reportAiContent(context: Context, question: String, answer: String) {
        val clip = context.getSystemService(android.content.ClipboardManager::class.java)
        clip?.setPrimaryClip(android.content.ClipData.newPlainText("AI response", "Question: $question\n\nAnswer: $answer"))
        toast(context, "Copied the response — paste it into your report")
        start(context, Intent(Intent.ACTION_VIEW, android.net.Uri.parse(REPORT_URL)))
    }

    const val REPORT_URL = "https://github.com/siddhantmallah/Fluid-UI-launcher/issues/new?labels=ai-report&title=AI%20response%20report"
    /** This app's Google Play page (the Play Store app, or the website when it's missing). */
    fun openStoreListing(context: Context) {
        val id = context.packageName
        val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$id")).setPackage(Gms.PLAY_STORE)
        val ok = (Gms.playStore(context) && start(context, market)) ||
            start(context, Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$id")))
        if (!ok) toast(context, "No browser found")
    }

    /** Directions to a typed place: Google Maps, any maps app (geo:), then Google Maps on the web. */
    fun directions(context: Context, place: String) {
        val q = Uri.encode(place)
        val ok = start(context, Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$q"))) ||
            start(context, Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$q"))) ||
            start(context, Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/dir/?api=1&destination=$q")))
        if (!ok) toast(context, "No maps app found")
    }

    const val PRIVACY_URL = "https://github.com/siddhantmallah/Fluid-UI-launcher/blob/main/PRIVACY.md"

    fun openAccessibilitySettings(context: Context) {
        start(context, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    fun isDefaultLauncher(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 29) {
            val roles = context.getSystemService(RoleManager::class.java)
            if (roles != null && roles.isRoleAvailable(RoleManager.ROLE_HOME)) return roles.isRoleHeld(RoleManager.ROLE_HOME)
        }
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        @Suppress("DEPRECATION")
        val resolved = context.packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)
        return resolved?.activityInfo?.packageName == context.packageName
    }

    /** The system "choose your home app" dialog on Android 10+, or the Home settings page. */
    fun homeRoleIntent(context: Context): Intent {
        if (Build.VERSION.SDK_INT >= 29) {
            val roles = context.getSystemService(RoleManager::class.java)
            if (roles != null && roles.isRoleAvailable(RoleManager.ROLE_HOME) && !roles.isRoleHeld(RoleManager.ROLE_HOME)) {
                return roles.createRequestRoleIntent(RoleManager.ROLE_HOME)
            }
        }
        return Intent(Settings.ACTION_HOME_SETTINGS)
    }
}
