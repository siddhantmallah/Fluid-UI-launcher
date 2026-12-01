package app.kite.launcher.data

import kotlinx.coroutines.flow.first
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private val Context.kiteStore: DataStore<Preferences> by preferencesDataStore(name = "kite")

enum class ThemeMode(val label: String) { System("Auto"), Light("Light"), Dark("Dark") }

/** Looks for the home screen search bar. */
enum class SearchBarStyle(val label: String) { Glass("Glass"), Solid("Solid"), Outline("Outline"), Rainbow("Rainbow"), Compact("Compact") }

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
    val motionSensors: Boolean = true,
    val dockSuggestions: Boolean = true,
    val weather: Boolean = false,
    val calendarEvents: Boolean = false,
    val nowPlaying: Boolean = true,
    val travelTimes: Boolean = false,
    val homeAddress: String = "",
    val workAddress: String = "",
    val trafficKey: String = "",
    val dotStyle: DotStyle = DotStyle.Dots,
    val autoAddApps: Boolean = true,
    val drawerSuggestions: Boolean = true,
    val allowRotation: Boolean = false,
    val fluidDesign: Boolean = true,
    val autoGroups: Boolean = true,
    val aiEnabled: Boolean = true,
    val swipeDown: SwipeDownAction = SwipeDownAction.Search,
    val doubleTapLock: Boolean = false,
    val searchContacts: Boolean = false,
    val showSuggestions: Boolean = true,
    val webEngine: WebEngine = WebEngine.System,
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
    val blockedSuggestions: Set<String> = emptySet(),
    val renamed: Map<String, String> = emptyMap(),
    val stats: Map<String, LaunchStat> = emptyMap(),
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
    val motionSensors = booleanPreferencesKey("motion_sensors")
    val dockSuggestions = booleanPreferencesKey("dock_suggestions")
    val weather = booleanPreferencesKey("glance_weather")
    val calendarEvents = booleanPreferencesKey("glance_calendar")
    val nowPlaying = booleanPreferencesKey("glance_now_playing")
    val travelTimes = booleanPreferencesKey("glance_travel")
    val homeAddress = stringPreferencesKey("home_address")
    val workAddress = stringPreferencesKey("work_address")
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

    val workspace = stringPreferencesKey("workspace")
    val dock = stringPreferencesKey("dock")
    val homeSeeded = booleanPreferencesKey("home_seeded")
    val legacyFavorites = stringPreferencesKey("favorites")
    val hidden = stringSetPreferencesKey("hidden")
    val blockedSuggestions = stringSetPreferencesKey("blocked_suggestions")
    val renamed = stringSetPreferencesKey("renamed")
    val stats = stringSetPreferencesKey("stats")
}

private inline fun <reified T : Enum<T>> String?.toEnum(default: T): T =
    this?.let { name -> enumValues<T>().firstOrNull { it.name == name } } ?: default

/** Everything Kite remembers, in one small DataStore file. App keys never contain tabs or newlines. */
class Prefs(context: Context) {
    private val store = context.kiteStore

    val settings: Flow<Settings> = store.data.map { p ->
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
            motionSensors = p[Keys.motionSensors] ?: true,
            dockSuggestions = p[Keys.dockSuggestions] ?: true,
            weather = p[Keys.weather] ?: false,
            calendarEvents = p[Keys.calendarEvents] ?: false,
            nowPlaying = p[Keys.nowPlaying] ?: true,
            travelTimes = p[Keys.travelTimes] ?: false,
            homeAddress = p[Keys.homeAddress].orEmpty(),
            workAddress = p[Keys.workAddress].orEmpty(),
            trafficKey = p[Keys.trafficKey].orEmpty(),
            dotStyle = p[Keys.dotStyle].toEnum(DotStyle.Dots),
            autoAddApps = p[Keys.autoAddApps] ?: true,
            drawerSuggestions = p[Keys.drawerSuggestions] ?: true,
            allowRotation = p[Keys.allowRotation] ?: false,
            fluidDesign = p[Keys.fluidDesign] ?: true,
            autoGroups = p[Keys.autoGroups] ?: true,
            aiEnabled = p[Keys.aiEnabled] ?: true,
            swipeDown = p[Keys.swipeDown].toEnum(SwipeDownAction.Search),
            doubleTapLock = p[Keys.doubleTapLock] ?: false,
            searchContacts = p[Keys.searchContacts] ?: false,
            showSuggestions = p[Keys.showSuggestions] ?: true,
            webEngine = p[Keys.webEngine].toEnum(WebEngine.System),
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
            blockedSuggestions = p[Keys.blockedSuggestions].orEmpty(),
            renamed = p[Keys.renamed].orEmpty().mapNotNull { entry ->
                val parts = entry.split('\t', limit = 2)
                if (parts.size == 2) parts[0] to parts[1] else null
            }.toMap(),
            stats = p[Keys.stats].orEmpty().mapNotNull { entry ->
                val parts = entry.split('\t')
                if (parts.size == 3) parts[0] to LaunchStat(parts[1].toIntOrNull() ?: 0, parts[2].toLongOrNull() ?: 0L) else null
            }.toMap(),
        )
    }.distinctUntilChanged()

    suspend fun homeLayout(): HomeLayout = userData.first().layout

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
                .joinToString("\n") { g -> (listOf(g.id, g.name.replace(REF_SEP, ' ').replace('\n', ' ')) + g.keys).joinToString(REF_SEP.toString()) }
        }
    }

    suspend fun setHidden(key: String, hidden: Boolean) {
        store.edit {
            val current = it[Keys.hidden].orEmpty()
            it[Keys.hidden] = if (hidden) current + key else current - key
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
