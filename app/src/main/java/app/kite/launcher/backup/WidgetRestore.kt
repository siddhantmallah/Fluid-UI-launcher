package app.kite.launcher.backup

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.UserManager
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.Lifecycle
import app.kite.launcher.data.ItemType
import app.kite.launcher.kite
import java.io.File
import java.lang.ref.WeakReference
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Widgets from other apps after a restore. Their ids belonged to the old install, so each one gets a new id and
 * is bound to the same provider: silently when Android allows it, otherwise through Android's own
 * "Allow Fluid AI to create widgets?" prompt. Until then the home layout holds a negative placeholder id
 * (shown as "Widget unavailable"; see [labelFor] / [request] for a "Tap to restore" placeholder).
 *
 * The waiting list lives in files/backup_state/pending_widgets.json (part of backups, so it survives too).
 */
object WidgetRestore {
    internal const val FILE_NAME = "pending_widgets.json"
    private const val TAG = "FluidBackup"
    private const val REQUEST_CONFIGURE = 0x4B2F

    private val _pending = MutableStateFlow<List<WidgetEntry>>(emptyList())
    /** Widgets waiting to come back (placeholder id, provider, label). */
    val pending: StateFlow<List<WidgetEntry>> = _pending.asStateFlow()
    /** New widget ids whose own setup screen should open once you're back on the home screen. */
    @Volatile
    private var configure: List<Int> = emptyList()
    @Volatile
    private var loaded = false

    internal fun file(ctx: Context) = File(ctx.filesDir, "backup_state/$FILE_NAME")

    internal fun encode(entries: List<WidgetEntry>, configure: List<Int>): String =
        JSONObject()
            .put("widgets", JSONArray(entries.map { it.toJson() }))
            .put("configure", JSONArray(configure))
            .toString(1)

    internal fun readPending(ctx: Context): Pair<List<WidgetEntry>, List<Int>> = runCatching {
        val o = JSONObject(file(ctx).readText())
        val w = o.optJSONArray("widgets") ?: JSONArray()
        val c = o.optJSONArray("configure") ?: JSONArray()
        (0 until w.length()).mapNotNull { w.optJSONObject(it)?.let(WidgetEntry::fromJson) } to (0 until c.length()).map { c.getInt(it) }
    }.getOrDefault(emptyList<WidgetEntry>() to emptyList())

    @Synchronized
    fun load(ctx: Context) {
        val (entries, cfg) = readPending(ctx)
        _pending.value = entries
        configure = cfg
        loaded = true
    }

    private fun ensureLoaded(ctx: Context) {
        if (!loaded) load(ctx)
    }

    @Synchronized
    private fun save(ctx: Context, entries: List<WidgetEntry>, cfg: List<Int>) {
        _pending.value = entries
        configure = cfg
        val f = file(ctx)
        if (entries.isEmpty() && cfg.isEmpty()) {
            f.delete()
            return
        }
        f.parentFile?.mkdirs()
        val tmp = File(f.path + ".tmp")
        tmp.writeText(encode(entries, cfg))
        if (!tmp.renameTo(f)) {
            f.delete()
            tmp.renameTo(f)
        }
    }

    /** "Clock", "Calendar"…: the name of the widget waiting behind placeholder [id], or null if none is. */
    fun labelFor(id: Int): String? = _pending.value.firstOrNull { it.id == id }?.label

    // ---- binding --------------------------------------------------------------------------------------------------

    sealed interface Result {
        data class Bound(val id: Int, val info: AppWidgetProviderInfo) : Result
        /** You said no to Android's prompt. */
        data object Declined : Result
        /** Its app isn't installed (yet) in that profile. */
        data object Missing : Result
    }

    fun providerFor(ctx: Context, e: WidgetEntry): AppWidgetProviderInfo? {
        val cn = e.component ?: return null
        val user = runCatching { ctx.getSystemService(UserManager::class.java).getUserForSerialNumber(e.serial) }.getOrNull() ?: return null
        return runCatching { AppWidgetManager.getInstance(ctx).getInstalledProvidersForProfile(user) }.getOrNull()?.firstOrNull { it.provider == cn }
    }

    /** Gives [e] a new widget id bound to its provider; [ask] shows Android's prompt (null = only bind if allowed). */
    suspend fun bind(ctx: Context, e: WidgetEntry, ask: (suspend (Intent) -> Boolean)?): Result {
        val info = providerFor(ctx, e) ?: return Result.Missing
        val widgets = ctx.kite.widgets
        val id = widgets.allocate()
        val options = e.options()
        var ok = runCatching { widgets.manager.bindAppWidgetIdIfAllowed(id, info.profile, info.provider, options) }.getOrDefault(false)
        if (!ok && ask != null) {
            val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile)
            if (options != null) intent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_OPTIONS, options)
            ok = ask(intent)
        }
        if (!ok) {
            widgets.delete(id)
            return Result.Declined
        }
        if (options != null) runCatching { widgets.manager.updateAppWidgetOptions(id, options) }
        return Result.Bound(id, info)
    }

    class Bound(val ids: Map<Int, Int>, val configure: List<Int>)

    /**
     * Before a restore is applied: binds each widget in the backup to a new id. If you decline a prompt, the rest
     * aren't asked about now; they wait as placeholders you can bring back later.
     */
    suspend fun bindForRestore(ctx: Context, entries: List<WidgetEntry>, ask: suspend (Intent) -> Boolean): Bound {
        val ids = mutableMapOf<Int, Int>()
        val cfg = mutableListOf<Int>()
        var asking = true
        for (e in entries) {
            when (val r = bind(ctx, e, if (asking) ask else null)) {
                is Result.Bound -> {
                    ids[e.id] = r.id
                    if (ctx.kite.widgets.needsConfiguration(r.info)) cfg += r.id
                }
                Result.Declined -> asking = false
                Result.Missing -> Unit
            }
        }
        return Bound(ids, cfg)
    }

    /** Puts [newId] wherever placeholder [placeholder] sits: the home screen and any saved context home. */
    private suspend fun resolve(ctx: Context, placeholder: Int, newId: Int) {
        val prefs = ctx.kite.prefs
        prefs.updateHome { layout ->
            layout.copy(items = layout.items.map {
                when {
                    it.type == ItemType.Widget && it.widgetId == placeholder -> it.copy(ref = newId.toString())
                    it.type == ItemType.Stack && placeholder in it.widgetIds ->
                        it.copy(ref = Backup.remapLayout("0\tStack\t${it.ref}", { id -> if (id == placeholder) newId else null }).split('\t')[2])
                    else -> it
                }
            })
        }
        val stored = withContext(Dispatchers.IO) { Backup.readStore(ctx, Backup.MAIN_STORE) }
        stored?.asMap()?.forEach { (k, v) ->
            if (!k.name.startsWith("ctx_items_") || v !is String) return@forEach
            val next = Backup.remapLayout(v, { if (it == placeholder) newId else null })
            if (next != v) prefs.put(stringPreferencesKey(k.name), next)
        }
        withContext(Dispatchers.IO) {
            ensureLoaded(ctx)
            save(ctx, _pending.value.filterNot { it.id == placeholder }, configure)
        }
    }

    /**
     * From Settings: brings back the waiting widgets whose apps are installed. Setup screens, where a widget has one,
     * open next time the home screen shows. Returns how many came back.
     */
    suspend fun restorePending(ctx: Context, ask: suspend (Intent) -> Boolean): Int {
        withContext(Dispatchers.IO) { ensureLoaded(ctx) }
        var restored = 0
        var asking = true
        for (e in _pending.value.toList()) {
            when (val r = bind(ctx, e, if (asking) ask else null)) {
                is Result.Bound -> {
                    resolve(ctx, e.id, r.id)
                    if (ctx.kite.widgets.needsConfiguration(r.info)) {
                        withContext(Dispatchers.IO) { save(ctx, _pending.value, configure + r.id) }
                    }
                    restored++
                }
                Result.Declined -> asking = false
                Result.Missing -> Unit
            }
        }
        return restored
    }

    // ---- on the home screen ---------------------------------------------------------------------------------------

    private val main = MainScope()
    private var home: WeakReference<ComponentActivity>? = null
    private var homeLauncher: ActivityResultLauncher<Intent>? = null
    private var homeWaiter: CompletableDeferred<Boolean>? = null
    private var running = false
    /** You said no once since the launcher started: don't ask again until you tap a placeholder or use Settings. */
    private var declined = false

    internal fun onHomeCreated(activity: ComponentActivity) {
        homeLauncher?.unregister()
        homeLauncher = activity.activityResultRegistry.register("fluid_widget_restore", ActivityResultContracts.StartActivityForResult()) { r ->
            homeWaiter?.complete(r.resultCode == Activity.RESULT_OK)
            homeWaiter = null
        }
        home = WeakReference(activity)
    }

    internal fun onHomeDestroyed(activity: ComponentActivity) {
        if (home?.get() !== activity) return
        homeLauncher?.unregister()
        homeLauncher = null
        homeWaiter?.complete(false)
        homeWaiter = null
        home = null
    }

    internal fun onHomeResumed(activity: ComponentActivity) {
        home = WeakReference(activity)
        if (declined || (loaded && _pending.value.isEmpty() && configure.isEmpty())) return
        run(activity, only = null)
    }

    /** "Tap to restore <widget>" on a placeholder: asks for that one widget now. */
    fun request(placeholder: Int) {
        val activity = home?.get() ?: return
        declined = false
        run(activity, only = placeholder)
    }

    private suspend fun askOnHome(intent: Intent): Boolean {
        val launcher = homeLauncher ?: return false
        val wait = CompletableDeferred<Boolean>()
        homeWaiter = wait
        try {
            launcher.launch(intent)
        } catch (e: ActivityNotFoundException) {
            homeWaiter = null
            return false
        }
        return wait.await()
    }

    private fun run(activity: ComponentActivity, only: Int?) {
        if (running) return
        running = true
        main.launch {
            try {
                if (only == null) delay(1500)
                val ctx = activity.applicationContext
                withContext(Dispatchers.IO) { ensureLoaded(ctx) }
                if (_pending.value.isEmpty() && configure.isEmpty()) return@launch
                if (!activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@launch
                // Not over the first-run wizard.
                if (only == null && !ctx.kite.prefs.settings.first().setupDone) return@launch

                // A widget bound during a restore whose setup screen hasn't been shown yet: one per visit home.
                configure.firstOrNull()?.let { id ->
                    withContext(Dispatchers.IO) { save(ctx, _pending.value, configure.drop(1)) }
                    openSetup(activity, id)
                    return@launch
                }
                for (e in _pending.value.toList()) {
                    if (only != null && e.id != only) continue
                    when (val r = bind(ctx, e, ::askOnHome)) {
                        is Result.Bound -> {
                            resolve(ctx, e.id, r.id)
                            if (ctx.kite.widgets.needsConfiguration(r.info)) {
                                openSetup(activity, r.id)
                                return@launch // the rest continue when you're back home
                            }
                        }
                        Result.Declined -> {
                            declined = true
                            return@launch
                        }
                        Result.Missing -> Unit
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "widget restore failed", e)
            } finally {
                running = false
            }
        }
    }

    private fun openSetup(activity: ComponentActivity, id: Int) {
        runCatching { activity.kite.widgets.host.startAppWidgetConfigureActivityForResult(activity, id, 0, REQUEST_CONFIGURE, null) }
            .onFailure { Log.w(TAG, "no setup screen for widget $id", it) }
    }
}
