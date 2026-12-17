package app.kite.launcher.data

import kotlinx.coroutines.flow.first
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** Names of the context homes, in the order Settings lists them. */
val CONTEXTS = listOf("Morning", "Work", "Evening", "Weekend")

/*
 * A damaged settings file (a crash mid-write, a full disk) used to throw on every read, so the launcher
 * crash-looped and the phone had no home screen. Start over from defaults instead: setup and the home
 * layout rebuild themselves, and Settings › Backup can bring the rest back.
 */
private val Context.kiteStore: DataStore<Preferences> by preferencesDataStore(
    name = "kite",
    corruptionHandler = androidx.datastore.core.handlers.ReplaceFileCorruptionHandler { e ->
        android.util.Log.w("Kite", "Settings file was damaged; starting from defaults", e)
        androidx.datastore.preferences.core.emptyPreferences()
    },
)

enum class ThemeMode(val label: String) { System("Auto"), Light("Light"), Dark("Dark") }

/** Looks for the home screen search bar. */
enum class SearchBarStyle(val label: String) { Glass("Glass"), Solid("Solid"), Outline("Outline"), Rainbow("Rainbow"), Compact("Compact") }

/** Home clock looks; the names are stored, so don't rename them. */
enum class ClockStyle(val label: String) { Modern("Modern"), Classic("Classic"), Bold("Bold"), Mono("Mono"), Minimal("Minimal") }

/** Clocks for Quiet mode; the names are stored, so don't rename them. */
enum class QuietClockStyle(val label: String) {
    Simple("Simple"), Modern("Modern"), Classic("Classic"), Bold("Bold"), Mono("Mono"), Stacked("Stacked"), Words("In words"), Analogue("Analogue"),
}

enum class IconSize(val label: String, val dp: Int) { Small("Small", 44), Medium("Medium", 52), Large("Large", 60) }

enum class DotStyle(val label: String) { Off("Off"), Dots("Dots"), Numbers("Numbers") }

enum class SwipeDownAction(val label: String) { Search("Search"), Notifications("Notifications") }

enum class WebEngine(val label: String, val urlPrefix: String?) {
    System("System default", null),
    Google("Google", "https://www.google.com/search?q="),
    DuckDuckGo("DuckDuckGo", "https://duckduckgo.com/?q="),
    Bing("Bing", "https://www.bing.com/search?q="),
    Brave("Brave Search", "https://search.brave.com/search?q="),
    Ecosia("Ecosia", "https://www.ecosia.org/search?q="),
    Startpage("Startpage", "https://www.startpage.com/do/search?q="),
}

data class Settings(
    val themeMode: ThemeMode = ThemeMode.System,
    val dynamicColor: Boolean = true,
    val themedIcons: Boolean = false,
    val iconSize: IconSize = IconSize.Medium,
    val homeColumns: Int = 4,
    val homeRows: Int = 5,
    val drawerColumns: Int = 4,
    val homeLabels: Boolean = true,
    val showSearchBar: Boolean = true,
    val searchBarStyle: SearchBarStyle = SearchBarStyle.Glass,
    val iconPack: String = "",
    val iconShape: IconShape = IconShape.System,
    val iconLook: IconLook = IconLook.Original,
    /** Liquid Glass: see-through glass panels everywhere; [glassAmount] 0..1 is how clear the glass is. */
    val liquidGlass: Boolean = false,
    /** App drawer shows apps in category sections (Social, Games, Money…) instead of one A–Z list. */
    val drawerCategories: Boolean = false,
    /** Quiet mode: a calm, minimal home (clock + a few app names) and grey icons everywhere. */
    val quietMode: Boolean = false,
    /** Volume panel style (needs the accessibility helper); System leaves Android's panel alone. */
    val volumeStyle: app.kite.launcher.system.VolumeStyle = app.kite.launcher.system.VolumeStyle.System,
    /** Work hours schedule; minutes after midnight, days as java.util.Calendar day numbers. */
    val workHours: Boolean = false,
    val workStart: Int = 9 * 60,
    val workEnd: Int = 18 * 60,
    val workDays: Set<Int> = setOf(2, 3, 4, 5, 6),
    /** Pause work profile apps outside work hours and resume them when work starts. */
    val workAutoPause: Boolean = true,
    /** During work hours, hide games, video, shopping and social feeds from the drawer. */
    val workFocus: Boolean = false,
    val glassAmount: Float = 0.6f,
    val iconTone: IconTone = IconTone.Light,
    val themeAllIcons: Boolean = false,
    val motionSensors: Boolean = false,
    val dockSuggestions: Boolean = false,
    val weather: Boolean = false,
    val calendarEvents: Boolean = false,
    val nowPlaying: Boolean = true,
    val travelTimes: Boolean = false,
    val homeAddress: String = "",
    val workAddress: String = "",
    /** "lat,lng" of the place picked on the map for [homeAddress] / [workAddress]; blank = not verified yet. */
    val homePlace: String = "",
    val workPlace: String = "",
    val trafficKey: String = "",
    val dotStyle: DotStyle = DotStyle.Dots,
    val autoAddApps: Boolean = true,
    val drawerSuggestions: Boolean = true,
    val allowRotation: Boolean = false,
    val fluidDesign: Boolean = true,
    val autoGroups: Boolean = false,
    val aiEnabled: Boolean = true,
    val swipeDown: SwipeDownAction = SwipeDownAction.Notifications,
    val doubleTapLock: Boolean = false,
    val searchContacts: Boolean = false,
    val showSuggestions: Boolean = true,
    val webEngine: WebEngine = WebEngine.System,
    /** Linux mode: the whole home becomes a desktop shell with a terminal and a live system monitor. */
    val linuxMode: Boolean = false,
    /** Red-to-green charging animation with time to full, on the home screen. */
    val chargingGlow: Boolean = true,
    /** Separate home layouts for morning, work, evening and weekend, switched automatically. */
    val contextHomes: Boolean = false,
    /** Fingerprint of the home Wi-Fi (gateway + subnet + DNS, no location needed); empty = not set. */
    val homeNetwork: String = "",
    /** Icon labels and icons get a backing where the wallpaper behind them is busy or low-contrast. */
    val contrastIcons: Boolean = true,
    /** Three-line digest of unread notifications in the Today card (locked, hidden and secret ones left out). */
    val todayDigest: Boolean = true,
    val clockStyle: ClockStyle = ClockStyle.Modern,
    val quietClock: QuietClockStyle = QuietClockStyle.Simple,
    /** At a Glance: routes, timers, deliveries and missed calls from notifications. */
    val glanceLive: Boolean = true,
    /** At a Glance: strong sun, bad air, sunset and tomorrow's weather. */
    val glanceOutdoors: Boolean = true,
    /** First-run setup finished (true by default so the wizard never flashes up while settings load). */
    val setupDone: Boolean = true,
)

data class LaunchStat(val count: Int, val lastLaunch: Long)

/** A user-made group of apps in the app drawer. */
data class DrawerGroupData(val id: String, val name: String, val keys: List<String>)

data class UserData(
    val drawerGroups: List<DrawerGroupData> = emptyList(),
    val layout: HomeLayout = HomeLayout(),
    val homeSeeded: Boolean = false,
    val legacyFavorites: List<String> = emptyList(),
    val hidden: Set<String> = emptySet(),
    /** App lock: "package#userSerial" of apps that need your fingerprint, face or PIN to open. */
    val locked: Set<String> = emptySet(),
    /** Per-app icon choices: app key -> "look:Pixel", "photo:<file>" or "make:<argb>:<text>". */
    val iconOverrides: Map<String, String> = emptyMap(),
    val blockedSuggestions: Set<String> = emptySet(),
    val renamed: Map<String, String> = emptyMap(),
    val stats: Map<String, LaunchStat> = emptyMap(),
    /** Apps that show a 5-second breathing pause before opening. */
    val mindful: Set<String> = emptySet(),
    /** Which context home is showing ("Morning", "Work", "Evening", "Weekend"), or null. */
    val contextName: String? = null,
)

object Keys {
    val themeMode = stringPreferencesKey("theme_mode")
    val dynamicColor = booleanPreferencesKey("dynamic_color")
    val themedIcons = booleanPreferencesKey("themed_icons")
    val iconSize = stringPreferencesKey("icon_size")
    val homeColumns = intPreferencesKey("home_columns")
    val homeRows = intPreferencesKey("home_rows")
    val drawerColumns = intPreferencesKey("drawer_columns")
    val homeLabels = booleanPreferencesKey("home_labels")
    val showSearchBar = booleanPreferencesKey("show_search_bar")
    val searchBarStyle = stringPreferencesKey("search_bar_style")
    val iconPack = stringPreferencesKey("icon_pack")
    val iconShape = stringPreferencesKey("icon_shape")
    val iconLook = stringPreferencesKey("icon_look")
    val liquidGlass = booleanPreferencesKey("liquid_glass")
    val drawerCategories = booleanPreferencesKey("drawer_categories")
    val quietMode = booleanPreferencesKey("quiet_mode")
    val volumeStyle = stringPreferencesKey("volume_style")
    val workHours = booleanPreferencesKey("work_hours")
    val workStart = intPreferencesKey("work_start")
    val workEnd = intPreferencesKey("work_end")
    val workDays = stringPreferencesKey("work_days")
    val workAutoPause = booleanPreferencesKey("work_auto_pause")
    val workFocus = booleanPreferencesKey("work_focus")
    /** Last work-hours phase applied to the work profile ("in"/"out"), so a manual pause/resume sticks. */
    val workPhase = stringPreferencesKey("work_phase")
    val glassAmount = floatPreferencesKey("glass_amount")
    val iconTone = stringPreferencesKey("icon_tone")
    val iconOverrides = stringSetPreferencesKey("icon_overrides")
    val themeAllIcons = booleanPreferencesKey("theme_all_icons")
    /**
     * Which set of defaults applies to settings you never changed. Pinned once per install: true for
     * installs from 1.4.1 on (the calm set: no tilt, no dock suggestions, no AI groups, swipe down for
     * notifications, no drawer buddy); false for people who updated, so their phone keeps behaving as before.
     */
    val calmDefaults = booleanPreferencesKey("calm_defaults")
    val motionSensors = booleanPreferencesKey("motion_sensors")
    val dockSuggestions = booleanPreferencesKey("dock_suggestions")
    val weather = booleanPreferencesKey("glance_weather")
    val calendarEvents = booleanPreferencesKey("glance_calendar")
    val nowPlaying = booleanPreferencesKey("glance_now_playing")
    val travelTimes = booleanPreferencesKey("glance_travel")
    val homeAddress = stringPreferencesKey("home_address")
    val workAddress = stringPreferencesKey("work_address")
    val homePlace = stringPreferencesKey("home_place")
    val workPlace = stringPreferencesKey("work_place")
    val trafficKey = stringPreferencesKey("traffic_key")
    val dotStyle = stringPreferencesKey("dot_style")
    val autoAddApps = booleanPreferencesKey("auto_add_apps")
    val drawerSuggestions = booleanPreferencesKey("drawer_suggestions")
    val allowRotation = booleanPreferencesKey("allow_rotation")
    val fluidDesign = booleanPreferencesKey("fluid_design")
    val autoGroups = booleanPreferencesKey("auto_groups")
    val aiEnabled = booleanPreferencesKey("ai_enabled")
    val drawerGroups = stringPreferencesKey("drawer_groups")
    val swipeDown = stringPreferencesKey("swipe_down")
    val doubleTapLock = booleanPreferencesKey("double_tap_lock")
    val searchContacts = booleanPreferencesKey("search_contacts")
    val showSuggestions = booleanPreferencesKey("show_suggestions")
    val webEngine = stringPreferencesKey("web_engine")
    val linuxMode = booleanPreferencesKey("linux_mode")
    val chargingGlow = booleanPreferencesKey("charging_glow")
    val contextHomes = booleanPreferencesKey("context_homes")
    val homeNetwork = stringPreferencesKey("home_network")
    val contrastIcons = booleanPreferencesKey("contrast_icons")
    val todayDigest = booleanPreferencesKey("today_digest")
    val clockStyle = stringPreferencesKey("clock_style")
    val quietClock = stringPreferencesKey("quiet_clock")
    val glanceLive = booleanPreferencesKey("glance_live")
    val glanceOutdoors = booleanPreferencesKey("glance_outdoors")
    val mindful = stringSetPreferencesKey("mindful")
    val mindfulOpens = stringPreferencesKey("mindful_opens")
    val contextName = stringPreferencesKey("context_name")
    fun contextItems(name: String) = stringPreferencesKey("ctx_items_$name")
    fun contextDock(name: String) = stringPreferencesKey("ctx_dock_$name")

    val workspace = stringPreferencesKey("workspace")
    val dock = stringPreferencesKey("dock")
    val homeSeeded = booleanPreferencesKey("home_seeded")
    val legacyFavorites = stringPreferencesKey("favorites")
    val hidden = stringSetPreferencesKey("hidden")
    val locked = stringSetPreferencesKey("locked")
    val blockedSuggestions = stringSetPreferencesKey("blocked_suggestions")
    val renamed = stringSetPreferencesKey("renamed")
    val stats = stringSetPreferencesKey("stats")

    /**
     * What Settings › Reset settings clears. Not here on purpose: the grid size (shrinking it would squeeze
     * the home screen), addresses, places, the home Wi-Fi, work-hours times, custom icons, drawer groups and
     * context homes, which are things you typed or arranged rather than switches.
     */
    val resettable: List<Preferences.Key<*>> by lazy {
        listOf(
            themeMode, dynamicColor, themedIcons, iconSize, drawerColumns, homeLabels, showSearchBar, searchBarStyle,
            iconPack, iconShape, iconLook, liquidGlass, drawerCategories, quietMode, volumeStyle, glassAmount, iconTone,
            themeAllIcons, motionSensors, dockSuggestions, weather, calendarEvents, nowPlaying, travelTimes, dotStyle,
            autoAddApps, drawerSuggestions, allowRotation, fluidDesign, autoGroups, aiEnabled, swipeDown, doubleTapLock,
            searchContacts, showSuggestions, webEngine, linuxMode, chargingGlow, contrastIcons, todayDigest, clockStyle,
            quietClock, glanceLive, glanceOutdoors,
        )
    }
}

private inline fun <reified T : Enum<T>> String?.toEnum(default: T): T =
    this?.let { name -> enumValues<T>().firstOrNull { it.name == name } } ?: default

/** Everything Kite remembers, in one small DataStore file. App keys never contain tabs or newlines. */
class Prefs(context: Context) {
    private val store = context.kiteStore
    /** New installs get the setup wizard; people updating from an older version don't. */
    private val freshInstall by lazy { app.kite.launcher.ui.setup.SetupGate.isFreshInstall(context) }

    val settings: Flow<Settings> = store.data.map { p ->
        val calm = p[Keys.calmDefaults] ?: freshInstall
        Settings(
            themeMode = p[Keys.themeMode].toEnum(ThemeMode.System),
            dynamicColor = p[Keys.dynamicColor] ?: true,
            themedIcons = p[Keys.themedIcons] ?: false,
            iconSize = p[Keys.iconSize].toEnum(IconSize.Medium),
            homeColumns = p[Keys.homeColumns] ?: 4,
            homeRows = p[Keys.homeRows] ?: 5,
            drawerColumns = p[Keys.drawerColumns] ?: 4,
            homeLabels = p[Keys.homeLabels] ?: true,
            showSearchBar = p[Keys.showSearchBar] ?: true,
            searchBarStyle = runCatching { SearchBarStyle.valueOf(p[Keys.searchBarStyle] ?: "") }.getOrDefault(SearchBarStyle.Glass),
            iconPack = p[Keys.iconPack] ?: "",
            iconShape = p[Keys.iconShape].toEnum(IconShape.System),
            iconLook = p[Keys.iconLook].toEnum(IconLook.Original),
            liquidGlass = p[Keys.liquidGlass] ?: false,
            drawerCategories = p[Keys.drawerCategories] ?: false,
            quietMode = p[Keys.quietMode] ?: false,
            volumeStyle = p[Keys.volumeStyle].toEnum(app.kite.launcher.system.VolumeStyle.System),
            workHours = p[Keys.workHours] ?: false,
            workStart = (p[Keys.workStart] ?: 9 * 60).coerceIn(0, 24 * 60 - 1),
            workEnd = (p[Keys.workEnd] ?: 18 * 60).coerceIn(0, 24 * 60 - 1),
            workDays = p[Keys.workDays]?.mapNotNull { it.digitToIntOrNull() }?.toSet() ?: setOf(2, 3, 4, 5, 6),
            workAutoPause = p[Keys.workAutoPause] ?: true,
            workFocus = p[Keys.workFocus] ?: false,
            glassAmount = (p[Keys.glassAmount] ?: 0.6f).coerceIn(0f, 1f),
            iconTone = p[Keys.iconTone].toEnum(IconTone.Light),
            themeAllIcons = p[Keys.themeAllIcons] ?: false,
            motionSensors = p[Keys.motionSensors] ?: !calm,
            dockSuggestions = p[Keys.dockSuggestions] ?: !calm,
            weather = p[Keys.weather] ?: false,
            calendarEvents = p[Keys.calendarEvents] ?: false,
            nowPlaying = p[Keys.nowPlaying] ?: true,
            travelTimes = p[Keys.travelTimes] ?: false,
            homeAddress = p[Keys.homeAddress].orEmpty(),
            workAddress = p[Keys.workAddress].orEmpty(),
            homePlace = p[Keys.homePlace].orEmpty(),
            workPlace = p[Keys.workPlace].orEmpty(),
            trafficKey = p[Keys.trafficKey].orEmpty(),
            dotStyle = p[Keys.dotStyle].toEnum(DotStyle.Dots),
            autoAddApps = p[Keys.autoAddApps] ?: true,
            drawerSuggestions = p[Keys.drawerSuggestions] ?: true,
            allowRotation = p[Keys.allowRotation] ?: false,
            fluidDesign = p[Keys.fluidDesign] ?: true,
            autoGroups = p[Keys.autoGroups] ?: !calm,
            aiEnabled = p[Keys.aiEnabled] ?: true,
            swipeDown = p[Keys.swipeDown].toEnum(if (calm) SwipeDownAction.Notifications else SwipeDownAction.Search),
            doubleTapLock = p[Keys.doubleTapLock] ?: false,
            searchContacts = p[Keys.searchContacts] ?: false,
            showSuggestions = p[Keys.showSuggestions] ?: true,
            webEngine = p[Keys.webEngine].toEnum(WebEngine.System),
            linuxMode = p[Keys.linuxMode] ?: false,
            chargingGlow = p[Keys.chargingGlow] ?: true,
            contextHomes = p[Keys.contextHomes] ?: false,
            homeNetwork = p[Keys.homeNetwork].orEmpty(),
            contrastIcons = p[Keys.contrastIcons] ?: true,
            todayDigest = p[Keys.todayDigest] ?: true,
            clockStyle = p[Keys.clockStyle].toEnum(ClockStyle.Modern),
            quietClock = p[Keys.quietClock].toEnum(QuietClockStyle.Simple),
            glanceLive = p[Keys.glanceLive] ?: true,
            glanceOutdoors = p[Keys.glanceOutdoors] ?: true,
            setupDone = p[app.kite.launcher.ui.setup.SetupKeys.setupDone] ?: !freshInstall,
        )
    }.distinctUntilChanged()

    val userData: Flow<UserData> = store.data.map { p ->
        UserData(
            drawerGroups = p[Keys.drawerGroups].orEmpty().split('\n').mapNotNull { line ->
                val parts = line.split(REF_SEP)
                if (parts.size < 2) null else DrawerGroupData(parts[0], parts[1], parts.drop(2).filter { it.isNotEmpty() })
            },
            layout = HomeLayout.decode(p[Keys.workspace], p[Keys.dock]),
            homeSeeded = p[Keys.homeSeeded] ?: false,
            legacyFavorites = p[Keys.legacyFavorites]?.split('\n')?.filter { it.isNotBlank() }.orEmpty(),
            hidden = p[Keys.hidden].orEmpty(),
            locked = p[Keys.locked].orEmpty(),
            iconOverrides = p[Keys.iconOverrides].orEmpty().mapNotNull { entry ->
                val parts = entry.split('\t', limit = 2)
                if (parts.size == 2) parts[0] to parts[1] else null
            }.toMap(),
            blockedSuggestions = p[Keys.blockedSuggestions].orEmpty(),
            renamed = p[Keys.renamed].orEmpty().mapNotNull { entry ->
                val parts = entry.split('\t', limit = 2)
                if (parts.size == 2) parts[0] to parts[1] else null
            }.toMap(),
            stats = p[Keys.stats].orEmpty().mapNotNull { entry ->
                val parts = entry.split('\t')
                if (parts.size == 3) parts[0] to LaunchStat(parts[1].toIntOrNull() ?: 0, parts[2].toLongOrNull() ?: 0L) else null
            }.toMap(),
            mindful = p[Keys.mindful].orEmpty(),
            contextName = p[Keys.contextName],
        )
    }.distinctUntilChanged()

    suspend fun homeLayout(): HomeLayout = userData.first().layout

    suspend fun flag(key: Preferences.Key<Boolean>): Boolean = store.data.first()[key] ?: false

    /** Calm defaults for this install? See [Keys.calmDefaults]. */
    suspend fun calmDefaults(): Boolean = store.data.first()[Keys.calmDefaults] ?: freshInstall

    /** Pins [Keys.calmDefaults] the first time this version runs, before "fresh install" stops being knowable. */
    suspend fun pinDefaultsProfile() {
        if (store.data.first()[Keys.calmDefaults] != null) return
        val calm = freshInstall
        store.edit { if (it[Keys.calmDefaults] == null) it[Keys.calmDefaults] = calm }
    }

    /**
     * Settings › Reset settings: every look-and-feel and behaviour switch goes back to the calm defaults.
     * Home layout, folders, widgets, hidden / locked / renamed apps, addresses and usage history are kept.
     */
    suspend fun resetSettings(extra: Collection<Preferences.Key<*>> = emptyList()) {
        store.edit { p ->
            (Keys.resettable + extra).forEach { p.remove(it) }
            p[Keys.calmDefaults] = true
        }
    }

    suspend fun <T> value(key: Preferences.Key<T>): T? = store.data.first()[key]

    suspend fun <T> put(key: Preferences.Key<T>, value: T) {
        store.edit { it[key] = value }
    }

    suspend fun setHome(layout: HomeLayout) {
        store.edit {
            it[Keys.workspace] = layout.encodeItems()
            it[Keys.dock] = layout.encodeDock()
            it[Keys.homeSeeded] = true
        }
    }

    /** Atomically transform the home layout. */
    suspend fun updateHome(transform: (HomeLayout) -> HomeLayout) {
        store.edit {
            val current = HomeLayout.decode(it[Keys.workspace], it[Keys.dock])
            val next = transform(current).compactPages()
            if (next != current) {
                it[Keys.workspace] = next.encodeItems()
                it[Keys.dock] = next.encodeDock()
            }
        }
    }

    suspend fun updateDrawerGroups(transform: (List<DrawerGroupData>) -> List<DrawerGroupData>) {
        store.edit { p ->
            val current = p[Keys.drawerGroups].orEmpty().split('\n').mapNotNull { line ->
                val parts = line.split(REF_SEP)
                if (parts.size < 2) null else DrawerGroupData(parts[0], parts[1], parts.drop(2).filter { it.isNotEmpty() })
            }
            p[Keys.drawerGroups] = transform(current)
                .filter { it.keys.isNotEmpty() }
                .joinToString("\n") { g -> (listOf(g.id, storableName(g.name)) + g.keys).joinToString(REF_SEP.toString()) }
        }
    }

    suspend fun setHidden(key: String, hidden: Boolean) {
        store.edit {
            val current = it[Keys.hidden].orEmpty()
            it[Keys.hidden] = if (hidden) current + key else current - key
        }
    }

    suspend fun workPhase(): String? = store.data.first()[Keys.workPhase]

    suspend fun setIconOverride(key: String, spec: String?) {
        store.edit {
            val rest = it[Keys.iconOverrides].orEmpty().filterNot { e -> e.startsWith("$key\t") }.toSet()
            it[Keys.iconOverrides] = if (spec == null) rest else rest + "$key\t$spec"
        }
    }

    suspend fun setLocked(lockKey: String, locked: Boolean) {
        store.edit {
            val current = it[Keys.locked].orEmpty()
            it[Keys.locked] = if (locked) current + lockKey else current - lockKey
        }
    }

    suspend fun blockSuggestion(key: String) {
        store.edit { it[Keys.blockedSuggestions] = it[Keys.blockedSuggestions].orEmpty() + key }
    }

    suspend fun clearBlockedSuggestions() {
        store.edit { it[Keys.blockedSuggestions] = emptySet() }
    }

    suspend fun rename(key: String, label: String?) {
        store.edit {
            val others = it[Keys.renamed].orEmpty().filterNot { e -> e.startsWith("$key\t") }.toSet()
            val clean = label?.replace('\t', ' ')?.replace('\n', ' ')?.trim()
            it[Keys.renamed] = if (clean.isNullOrEmpty()) others else others + "$key\t$clean"
        }
    }

    suspend fun setMindful(key: String, on: Boolean) {
        store.edit {
            val current = it[Keys.mindful].orEmpty()
            it[Keys.mindful] = if (on) current + key else current - key
        }
    }

    /** Counts one more open of [key] today and returns today's total (resets at midnight). */
    suspend fun countMindfulOpen(key: String): Int {
        var total = 0
        val today = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date())
        store.edit {
            val lines = it[Keys.mindfulOpens].orEmpty().split('\n')
            val counts = if (lines.firstOrNull() == today) {
                lines.drop(1).mapNotNull { l -> l.split('\t').takeIf { p -> p.size == 2 }?.let { p -> p[0] to (p[1].toIntOrNull() ?: 0) } }.toMap().toMutableMap()
            } else mutableMapOf()
            total = (counts[key] ?: 0) + 1
            counts[key] = total
            it[Keys.mindfulOpens] = (listOf(today) + counts.map { (k, v) -> "$k\t$v" }).joinToString("\n")
        }
        return total
    }

    /**
     * Context homes: keeps the layout you were using as [from]'s, and brings up [to]'s (or keeps the current one the
     * first time, so each context starts as a copy and learns from how you rearrange it). Returns true if it changed.
     */
    suspend fun switchContext(from: String?, to: String): Boolean {
        var changed = false
        store.edit {
            if (from != null) {
                it[Keys.contextItems(from)] = it[Keys.workspace].orEmpty()
                it[Keys.contextDock(from)] = it[Keys.dock].orEmpty()
            }
            val items = it[Keys.contextItems(to)]
            val dock = it[Keys.contextDock(to)]
            if (items != null && dock != null && (items != it[Keys.workspace] || dock != it[Keys.dock])) {
                it[Keys.workspace] = items
                it[Keys.dock] = dock
                changed = true
            }
            it[Keys.contextName] = to
        }
        return changed
    }

    /** Widget ids placed in any context's saved layout (so cleaning up never deletes another context's widgets). */
    suspend fun contextWidgetIds(): Set<Int> {
        val p = store.data.first()
        return CONTEXTS.flatMap { name ->
            HomeLayout.decode(p[Keys.contextItems(name)], null).items.flatMap { it.widgetIds }
        }.toSet()
    }

    /** Forget every learned context layout (the current home stays as it is). */
    suspend fun resetContexts() {
        store.edit { p ->
            CONTEXTS.forEach { name ->
                p.remove(Keys.contextItems(name))
                p.remove(Keys.contextDock(name))
            }
            p.remove(Keys.contextName)
        }
    }

    suspend fun recordLaunch(key: String) {
        store.edit {
            val current = it[Keys.stats].orEmpty()
            val old = current.firstOrNull { e -> e.startsWith("$key\t") }
            val count = old?.split('\t')?.getOrNull(1)?.toIntOrNull() ?: 0
            var next = current - setOfNotNull(old) + "$key\t${count + 1}\t${System.currentTimeMillis()}"
            // Keep the usage table small: drop the stalest entries.
            if (next.size > 400) {
                next = next.sortedByDescending { e -> e.split('\t').getOrNull(2)?.toLongOrNull() ?: 0L }.take(300).toSet()
            }
            it[Keys.stats] = next
        }
    }
}

/** Where drive times go: the exact place picked on the map ("geo:lat,lng"), else the typed address (older setups). */
val Settings.homeDest: String get() = if (homePlace.isNotBlank()) "geo:$homePlace" else homeAddress
val Settings.workDest: String get() = if (workPlace.isNotBlank()) "geo:$workPlace" else workAddress
