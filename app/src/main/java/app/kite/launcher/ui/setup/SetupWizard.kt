package app.kite.launcher.ui.setup

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.Manifest
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import app.kite.launcher.ui.adaptive.readableWidth
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.kite.launcher.AppItem
import app.kite.launcher.LauncherViewModel
import app.kite.launcher.data.HomeEditor
import app.kite.launcher.data.HomeLayout
import app.kite.launcher.data.IconShape
import app.kite.launcher.data.ItemType
import app.kite.launcher.data.Keys
import app.kite.launcher.data.LaunchStat
import app.kite.launcher.data.dockFolderKeys
import app.kite.launcher.data.isDockFolder
import app.kite.launcher.glance.Agenda
import app.kite.launcher.glance.WeatherRepository
import app.kite.launcher.kite
import app.kite.launcher.system.SystemActions
import app.kite.launcher.system.Usage
import app.kite.launcher.ui.settings.rememberSampleApps
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Preference keys owned by the setup flow. */
object SetupKeys {
    /** True once setup was finished or skipped. Missing = never run. */
    val setupDone = booleanPreferencesKey("setup_done")

    /** Home clock style: one of [ClockStyles]. */
    val clockStyle = stringPreferencesKey("clock_style")
}

/** Home clock styles, in the order setup shows them. */
val ClockStyles = listOf("Modern", "Classic", "Bold", "Mono", "Minimal")

object SetupGate {
    /** True on a brand-new install (never updated), so people upgrading from an older version don't get the wizard. */
    @Suppress("DEPRECATION")
    fun isFreshInstall(context: Context): Boolean = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        info.firstInstallTime == info.lastUpdateTime
    }.getOrDefault(false)
}

internal enum class Step(val title: String) {
    Welcome("Welcome"), Home("Home screen"), Look("Look"), Clock("Clock"), Widgets("Widgets"),
    Apps("Apps"), Wallpaper("Wallpaper"), Permissions("Permissions"), Done("All set"),
}

/** How much of the space under the top bar each step's hero takes; the sheet gets the rest. */
private val HeroFractions = floatArrayOf(0.44f, 0.40f, 0.40f, 0.34f, 0.32f, 0.26f, 0.48f, 0.30f, 0.36f)

/** Everything chosen so far; survives rotation and the activity being recreated (e.g. after the home-app dialog). */
internal class SetupChoices {
    var step by mutableIntStateOf(0)
    var furthest by mutableIntStateOf(0)
    var clockStyle by mutableStateOf("Modern")
    /** null = untouched (leave the clock as it is). */
    var showClock by mutableStateOf<Boolean?>(null)
    var widgets by mutableStateOf(emptySet<ItemType>())
    var widgetsTouched by mutableStateOf(false)
    /** Widgets already on the home screen that were unticked: removed when setup finishes. */
    var removedWidgets by mutableStateOf(emptySet<ItemType>())
    /** null until the suggestions are worked out. */
    var apps by mutableStateOf<List<String>?>(null)
    var suggested by mutableStateOf(emptyList<String>())
    var appsTouched by mutableStateOf(false)
    var skipped by mutableStateOf(emptySet<String>())
    /** "Add these to my home screen": off = place nothing on finish. */
    var placeApps by mutableStateOf(true)
    /** Where the last "Pick for me" came from (for the explanation line). */
    var pickSource by mutableStateOf(PickSource.None)

    companion object {
        @Suppress("UNCHECKED_CAST")
        val Saver: Saver<SetupChoices, Any> = listSaver(
            save = { c ->
                listOf(
                    c.step,
                    c.furthest,
                    c.clockStyle,
                    when (c.showClock) { true -> 1; false -> 0; null -> -1 },
                    ArrayList(c.widgets.map { it.name }),
                    c.widgetsTouched,
                    c.apps?.let { ArrayList(it) },
                    ArrayList(c.suggested),
                    c.appsTouched,
                    ArrayList(c.skipped),
                    c.placeApps,
                    c.pickSource.name,
                    ArrayList(c.removedWidgets.map { it.name }),
                )
            },
            restore = { v ->
                SetupChoices().apply {
                    step = v[0] as Int
                    furthest = v[1] as Int
                    clockStyle = v[2] as String
                    showClock = when (v[3] as Int) { 1 -> true; 0 -> false; else -> null }
                    widgets = (v[4] as List<String>).mapNotNull { n -> ItemType.entries.firstOrNull { it.name == n } }.toSet()
                    widgetsTouched = v[5] as Boolean
                    apps = v[6] as List<String>?
                    suggested = v[7] as List<String>
                    appsTouched = v[8] as Boolean
                    skipped = (v[9] as List<String>).toSet()
                    placeApps = v.getOrNull(10) as? Boolean ?: true
                    pickSource = PickSource.entries.firstOrNull { it.name == v.getOrNull(11) } ?: PickSource.None
                    removedWidgets = (v.getOrNull(12) as? List<String>).orEmpty().mapNotNull { n -> ItemType.entries.firstOrNull { it.name == n } }.toSet()
                }
            },
        )
    }
}

/** Every app key already on the home screen: on a page, in a folder, or in the dock. */
internal fun homeKeys(layout: HomeLayout): Set<String> = buildSet {
    layout.items.forEach { item ->
        if (item.type == ItemType.App) add(item.ref)
        if (item.type == ItemType.Folder) addAll(item.folderKeys)
    }
    layout.dock.forEach { key ->
        if (!key.isNullOrEmpty()) {
            if (isDockFolder(key)) addAll(dockFolderKeys(key)) else add(key)
        }
    }
}

// Fallbacks for phone, messages, browser and camera when Android has no default resolved.
private val CorePackages = listOf(
    "com.google.android.dialer", "com.samsung.android.dialer",
    "com.google.android.apps.messaging", "com.samsung.android.messaging",
    "com.android.chrome", "com.sec.android.app.sbrowser",
    "com.google.android.GoogleCamera", "com.sec.android.app.camera",
)

// Apps most people keep on their home screen.
private val CommonPackages = listOf(
    "com.whatsapp", "com.google.android.gm", "com.google.android.apps.maps", "com.google.android.apps.photos",
    "com.google.android.youtube", "com.google.android.calendar", "com.spotify.music", "com.instagram.android",
    "org.telegram.messenger", "com.google.android.keep", "com.microsoft.office.outlook", "com.samsung.android.calendar",
)

/** The 4–8 apps you most likely want on home: phone, messages, browser, camera, then your most used and common apps. */
internal fun suggestApps(apps: List<AppItem>, favorites: List<String>, onHome: Set<String>, stats: Map<String, LaunchStat>): List<String> {
    val me = android.os.Process.myUserHandle()
    val mine = apps.filter { it.entry.user == me }
    val keys = mine.map { it.key }.toSet()
    fun byPackage(pkg: String): String? = mine.firstOrNull { it.entry.packageName == pkg }?.key
    val core = (favorites + CorePackages).mapNotNull { byPackage(it) }
    val used = stats.entries.sortedByDescending { it.value.count }.map { it.key }.filter { it in keys }
    val common = CommonPackages.mapNotNull { byPackage(it) }
    return (core.take(4) + used.take(4) + common).distinct().filter { it !in onHome }.take(8)
}

/**
 * First-run welcome and setup: home role, look, clock, widgets, apps, wallpaper and permissions.
 * Skippable at every step. Writes [SetupKeys.setupDone] and calls [onDone] when finished or skipped.
 * [initialClockStyle] is the saved clock style, if the caller has it (defaults to Modern).
 *
 * Layout: a liquid gradient backdrop whose hue follows the step; a hero area (your buddy, or a live mini home that
 * stays put across the middle steps and updates as you choose); each step's content in a bottom sheet that you
 * swipe between; a liquid progress capsule on top and a big springy Next pill at the bottom.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SetupWizard(
    vm: LauncherViewModel,
    onPickWallpaper: () -> Unit,
    onDone: () -> Unit,
    initialClockStyle: String = "Modern",
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val kiteApp = context.kite
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val userData by vm.userData.collectAsStateWithLifecycle()
    val apps by vm.visibleApps.collectAsStateWithLifecycle()
    val choices = rememberSaveable(saver = SetupChoices.Saver) {
        SetupChoices().apply { clockStyle = initialClockStyle.takeIf { it in ClockStyles } ?: "Modern" }
    }
    var finished by remember { mutableStateOf(false) }
    // The anime title card in front of the very first page (not when coming back mid-setup).
    var showCover by rememberSaveable { mutableStateOf(choices.furthest == 0 && choices.step == 0) }
    val leave = remember { Animatable(0f) }

    val layout = userData.layout
    val onHome = remember(layout) { homeKeys(layout) }
    val placedTypes = remember(layout) { layout.items.map { it.type }.toSet() }
    val hasClock = ItemType.Clock in placedTypes

    // ---- System state: default home, the optional permissions and reduced motion, re-read whenever we come back ----
    var isDefault by remember { mutableStateOf(SystemActions.isDefaultLauncher(context)) }
    var notificationsOn by remember { mutableStateOf(kiteApp.media.hasAccess()) }
    var usageOn by remember { mutableStateOf(Usage.hasAccess(context)) }
    var locationOn by remember { mutableStateOf(WeatherRepository.hasPermission(context)) }
    var calendarOn by remember { mutableStateOf(Agenda.hasPermission(context)) }
    var reduced by remember { mutableStateOf(reducedMotion(context)) }
    LifecycleResumeEffect(Unit) {
        isDefault = SystemActions.isDefaultLauncher(context)
        notificationsOn = kiteApp.media.hasAccess()
        if (notificationsOn) kiteApp.media.start()
        usageOn = Usage.hasAccess(context)
        locationOn = WeatherRepository.hasPermission(context)
        calendarOn = Agenda.hasPermission(context)
        reduced = reducedMotion(context)
        onPauseOrDispose { }
    }
    // Same request as Settings: the system "choose your home app" dialog, falling back to Home settings.
    val roleRequest = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        isDefault = SystemActions.isDefaultLauncher(context)
        if (!isDefault) SystemActions.start(context, Intent(android.provider.Settings.ACTION_HOME_SETTINGS))
    }
    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        locationOn = granted
        if (granted) vm.putSetting(Keys.weather, true)
    }
    val calendarPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        calendarOn = granted
        if (granted) vm.putSetting(Keys.calendarEvents, true)
    }

    // ---- App suggestions, worked out once the app list is in ----
    val favorites = remember { runCatching { kiteApp.apps.defaultFavoritePackages() }.getOrDefault(emptyList()) }
    LaunchedEffect(apps.isNotEmpty()) {
        if (choices.apps == null && apps.isNotEmpty()) {
            val picks = suggestApps(apps, favorites, onHome, userData.stats)
            choices.suggested = picks
            choices.apps = picks
        }
    }
    var picking by remember { mutableStateOf(false) }
    fun pickForMe() {
        if (picking || apps.isEmpty()) return
        picking = true
        scope.launch {
            val result = runCatching { pickApps(context, apps, onHome) }.getOrNull()
            if (result != null && result.keys.isNotEmpty()) {
                choices.apps = result.keys
                // Show the picks first in the grid, ahead of the original suggestions.
                choices.suggested = (result.keys + choices.suggested).distinct()
                choices.pickSource = result.source
                choices.appsTouched = true
            }
            picking = false
        }
    }

    // ---- Status bar icons readable on the wizard's own background (restored when it closes) ----
    val activity = LocalActivity.current
    val view = LocalView.current
    val darkUi = cs.surface.luminance() < 0.5f
    DisposableEffect(activity, darkUi) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val oldStatus = controller?.isAppearanceLightStatusBars
        val oldNav = controller?.isAppearanceLightNavigationBars
        controller?.isAppearanceLightStatusBars = !darkUi
        controller?.isAppearanceLightNavigationBars = !darkUi
        app.kite.launcher.ui.BarOverride.light.value = !darkUi
        onDispose {
            app.kite.launcher.ui.BarOverride.light.value = null
            if (controller != null) {
                controller.isAppearanceLightStatusBars = oldStatus ?: false
                controller.isAppearanceLightNavigationBars = oldNav ?: false
            }
        }
    }

    // ---- Paging: one page per step; settling on a page counts as reaching it ----
    val pager = rememberPagerState(initialPage = choices.step.coerceIn(0, Step.entries.lastIndex)) { Step.entries.size }
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.collect { p ->
            choices.step = p
            choices.furthest = maxOf(choices.furthest, p)
        }
    }
    val position: () -> Float = { pager.currentPage + pager.currentPageOffsetFraction }
    val step = Step.entries[pager.currentPage.coerceIn(0, Step.entries.lastIndex)]
    val settledStep by remember { derivedStateOf { Step.entries[pager.settledPage.coerceIn(0, Step.entries.lastIndex)] } }

    fun goTo(page: Int) {
        val target = page.coerceIn(0, Step.entries.lastIndex)
        scope.launch {
            if (reduced) pager.scrollToPage(target)
            else pager.animateScrollToPage(target, animationSpec = spring(dampingRatio = 0.86f, stiffness = 230f))
        }
    }

    fun next() = goTo(pager.targetPage + 1)
    fun back() { if (pager.targetPage > 0) goTo(pager.targetPage - 1) }

    /** Applies what was chosen (all of it on Start; on Skip, only steps already passed or touched) and closes. */
    fun finish(completed: Boolean) {
        if (finished) return
        finished = true
        val applyWidgets = completed || choices.widgetsTouched || choices.furthest > Step.Widgets.ordinal
        val applyApps = completed || choices.appsTouched || choices.furthest > Step.Apps.ordinal
        val widgetsToAdd = if (applyWidgets) WidgetOptions.map { it.type }.filter { it in choices.widgets && it !in placedTypes } else emptyList()
        val widgetsToRemove = if (applyWidgets) layout.items.filter { it.type in choices.removedWidgets && WidgetOptions.any { o -> o.type == it.type } } else emptyList()
        val appsToAdd = if (applyApps && choices.placeApps) choices.apps.orEmpty().filter { it !in onHome }.take(MAX_APPS) else emptyList()
        val clocks = layout.items.filter { it.type == ItemType.Clock }
        val showClock = choices.showClock
        vm.viewModelScope.launch {
            kiteApp.prefs.put(SetupKeys.setupDone, true)
            if (showClock == false) clocks.forEach { vm.removeItem(it).join() }
            if (showClock == true && clocks.isEmpty()) vm.addBuiltin(ItemType.Clock).join()
            widgetsToRemove.forEach { vm.removeItem(it).join() }
            widgetsToAdd.forEach { vm.addBuiltin(it).join() }
            // Quietly (no toast per app), skipping anything that's already there.
            appsToAdd.forEach { HomeEditor.addApp(kiteApp, it) }
        }
        // The sheet sinks away and the buddy lifts off while the home screen fades in underneath.
        if (!reduced) scope.launch { leave.animateTo(1f, tween(420, easing = FastOutSlowInEasing)) }
        onDone()
    }

    BackHandler { back() }

    // ---- What the mini home, the summary and the permission step show ----
    val newWidgets = WidgetOptions.filter { it.type in choices.widgets && it.type !in placedTypes }
    val newApps = choices.apps.orEmpty().count { it !in onHome }
    val byKey = remember(apps) { apps.associateBy { it.key } }
    val dockSamples = rememberSampleApps(4)
    val wallpaper by app.kite.launcher.data.WallpaperStore.image.collectAsStateWithLifecycle()
    val mini = MiniHomeState(
        showClock = choices.showClock ?: hasClock,
        clockStyle = choices.clockStyle,
        widgets = placedTypes.intersect(WidgetOptions.map { it.type }.toSet()) - choices.removedWidgets + choices.widgets,
        apps = if (choices.placeApps) choices.apps.orEmpty().filter { it !in onHome }.take(MAX_APPS).mapNotNull { byKey[it]?.entry } else emptyList(),
        dock = dockSamples,
        themed = settings.themedIcons,
        isDefault = isDefault,
    )
    val permissions = listOf(
        PermissionOption(
            "notifications", Icons.Rounded.Notifications, "Notification access",
            "Read on your phone only, never sent anywhere.", listOf("Notification dots", "Unread digest in Today"), notificationsOn,
        ) { kiteApp.media.openAccessSettings(context) },
        PermissionOption(
            "usage", Icons.Rounded.Insights, "Usage access",
            "Learns which apps you use most.", listOf("Smarter app picks", "Most used today"), usageOn,
        ) { Usage.openSettings(context) },
        PermissionOption(
            "location", Icons.Rounded.LocationOn, "Approximate location",
            "Never your exact position.", listOf("Local weather", "Commute times"), locationOn,
        ) { locationPermission.launch(Manifest.permission.ACCESS_COARSE_LOCATION) },
        PermissionOption(
            "calendar", Icons.Rounded.Event, "Calendar",
            "Stays on your phone.", listOf("Next event on home", "Plans in Today"), calendarOn,
        ) { calendarPermission.launch(Manifest.permission.READ_CALENDAR) },
    )

    CompositionLocalProvider(LocalReducedMotion provides reduced) {
        Box(
            Modifier
                .fillMaxSize()
                // Keep touches on the wizard: nothing reaches the home screen underneath.
                .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } },
        ) {
            LiquidBackdrop(position, Modifier.fillMaxSize().graphicsLayer { alpha = 1f - leave.value })
            Column(
                Modifier
                    .fillMaxSize()
                    .imePadding()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
            ) {
                Spacer(Modifier.windowInsetsTopHeight(WindowInsets.statusBars.union(WindowInsets.displayCutout)))
                // ---- Top bar: liquid progress and Skip ----
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .padding(start = 24.dp, end = 8.dp)
                        .graphicsLayer { alpha = 1f - leave.value },
                ) {
                    LiquidProgress(position, Step.entries.size, step.ordinal, step.title, Modifier.weight(1f).height(24.dp))
                    Spacer(Modifier.width(12.dp))
                    val skipAlpha by animateFloatAsState(if (step == Step.Done) 0f else 1f, label = "skip")
                    TextButton(
                        onClick = { finish(false) },
                        enabled = step != Step.Done && !finished,
                        modifier = Modifier.heightIn(min = 48.dp).graphicsLayer { alpha = skipAlpha }.semantics { contentDescription = "Skip setup" },
                    ) { Text("Skip") }
                }

                var areaOrigin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
                BoxWithConstraints(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .onGloballyPositioned { areaOrigin = it.positionInWindow() },
                ) {
                    val availPx = constraints.maxHeight.toFloat()
                    val fullWidthPx = constraints.maxWidth.toFloat()
                    val landscape = maxWidth > maxHeight * 1.2f
                    // Big and sideways screens (tablets, phones on their side, unfolded foldables): the hero sits beside
                    // the sheet instead of above it. Folded like a book, the fold is the line between them; half-folded
                    // like a laptop, the hero takes the upper half and the sheet the lower half.
                    val window = app.kite.launcher.ui.adaptive.LocalWindowLayout.current
                    val fold = window.bookFold?.takeIf { it.left > areaOrigin.x && it.right < areaOrigin.x + fullWidthPx }
                    val table = window.tabletop?.takeIf { it.top > areaOrigin.y && it.bottom < areaOrigin.y + availPx }
                    val sideBySide = fold != null || (table == null && window.wide && maxWidth > maxHeight * 1.1f)
                    val gapPx = with(density) { 12.dp.toPx() }
                    val heroWidthPx = when {
                        fold != null -> fold.left - areaOrigin.x
                        sideBySide -> fullWidthPx * 0.45f
                        else -> fullWidthPx
                    }
                    val sheetStartPx = when {
                        fold != null -> fold.right - areaOrigin.x + gapPx
                        sideBySide -> heroWidthPx
                        else -> 0f
                    }
                    val pageWidthPx = fullWidthPx - sheetStartPx
                    val imeOpen = WindowInsets.isImeVisible
                    val imeCollapse by animateFloatAsState(if (imeOpen) 1f else 0f, tween(220), label = "ime")
                    fun frac(page: Int): Float {
                        var f = HeroFractions[page.coerceIn(0, HeroFractions.lastIndex)] * (if (landscape) 0.55f else 1f)
                        if (page == Step.Apps.ordinal) f *= 1f - imeCollapse
                        return f
                    }
                    val heroPx: () -> Int = if (sideBySide) {
                        { (availPx * 0.9f).roundToInt() }
                    } else if (table != null) {
                        { (table.top - areaOrigin.y - gapPx).roundToInt().coerceAtLeast(0) }
                    } else {
                        {
                        val pos = position().coerceIn(0f, Step.entries.lastIndex.toFloat())
                        val i = pos.toInt()
                        val j = (i + 1).coerceAtMost(Step.entries.lastIndex)
                        val t = pos - i
                        ((frac(i) + (frac(j) - frac(i)) * t) * availPx).roundToInt()
                        }
                    }
                    val navBottom = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }
                    val bottomSpace = if (imeOpen) 16.dp else 100.dp + navBottom

                    HeroLayer(
                        position = position,
                        heroPx = heroPx,
                        pageWidthPx = heroWidthPx,
                        settledStep = settledStep,
                        home = mini,
                        permissions = permissions,
                        leave = { leave.value },
                        modifier = if (sideBySide) {
                            Modifier
                                .width(with(density) { heroWidthPx.toDp() })
                                .offset(y = with(density) { (availPx * 0.05f).toDp() })
                        } else {
                            Modifier
                        },
                    )

                    HorizontalPager(
                        state = pager,
                        key = { it },
                        userScrollEnabled = !finished,
                        flingBehavior = PagerDefaults.flingBehavior(pager, snapAnimationSpec = spring(dampingRatio = 0.86f, stiffness = 260f)),
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = with(density) { sheetStartPx.toDp() })
                            .graphicsLayer {
                                val l = leave.value
                                translationY = l * 160.dp.toPx()
                                alpha = 1f - l
                            },
                    ) { page ->
                      // A tall tablet keeps the sheet to a readable width instead of stretching it edge to edge.
                      Box(Modifier.fillMaxSize().then(if (sideBySide || fold != null) Modifier else Modifier.readableWidth())) {
                        val g = SheetGeometry(
                            top = when {
                                sideBySide -> 8.dp
                                table != null -> with(density) { (table.bottom - areaOrigin.y + gapPx).toDp() }
                                else -> with(density) { (frac(page) * availPx).toDp() }
                            },
                            offset = { page - position() },
                            pageWidthPx = pageWidthPx,
                            bottomSpace = bottomSpace,
                        )
                        when (Step.entries[page]) {
                            Step.Welcome -> WelcomeStep(g)
                            Step.Home -> HomeStep(
                                g,
                                isDefault,
                                onSetDefault = { roleRequest.launch(SystemActions.homeRoleIntent(context)) },
                                // Android doesn't let an app un-set itself: open the phone's "Default home app" screen.
                                onChange = { SystemActions.start(context, Intent(android.provider.Settings.ACTION_HOME_SETTINGS)) },
                            )
                            Step.Look -> LookStep(
                                g,
                                settings,
                                onTheme = { vm.putSetting(Keys.themeMode, it.name) },
                                onLook = { vm.putSetting(Keys.iconLook, it.name) },
                                onShape = { vm.putSetting(Keys.iconShape, it.name) },
                            )
                            Step.Clock -> ClockStep(
                                g,
                                choices.clockStyle,
                                choices.showClock ?: hasClock,
                                onStyle = { style ->
                                    choices.clockStyle = style
                                    vm.putSetting(SetupKeys.clockStyle, style)
                                },
                                onShowClock = { choices.showClock = it },
                            )
                            Step.Widgets -> WidgetsStep(g, settings, choices.widgets, placedTypes, choices.removedWidgets) { type ->
                                choices.widgetsTouched = true
                                if (type in placedTypes) {
                                    choices.removedWidgets = if (type in choices.removedWidgets) choices.removedWidgets - type else choices.removedWidgets + type
                                } else {
                                    choices.widgets = if (type in choices.widgets) choices.widgets - type else choices.widgets + type
                                }
                            }
                            Step.Apps -> AppsStep(
                                g,
                                apps,
                                choices.apps.orEmpty(),
                                onHome,
                                choices.suggested,
                                settings.themedIcons,
                                place = choices.placeApps,
                                onPlace = {
                                    choices.placeApps = it
                                    choices.appsTouched = true
                                },
                                source = choices.pickSource,
                                picking = picking,
                                onPickForMe = { pickForMe() },
                                onClear = {
                                    choices.apps = choices.apps.orEmpty().filter { it in onHome }
                                    choices.appsTouched = true
                                },
                            ) { key ->
                                val current = choices.apps.orEmpty()
                                choices.appsTouched = true
                                choices.apps = when {
                                    key in current -> current - key
                                    current.count { it !in onHome } < MAX_APPS -> current + key
                                    else -> current
                                }
                            }
                            Step.Wallpaper -> WallpaperStep(g, onPickWallpaper)
                            Step.Permissions -> PermissionsStep(g, permissions, choices.skipped) { key -> choices.skipped = choices.skipped + key }
                            Step.Done -> DoneStep(
                                g,
                                listOf(
                                    SummaryRow(Icons.Rounded.Home, "Home screen", if (isDefault) "Fluid AI" else "Not set yet"),
                                    SummaryRow(Icons.Rounded.Palette, "Theme", settings.themeMode.label),
                                    SummaryRow(
                                        Icons.Rounded.Apps,
                                        "Icons",
                                        settings.iconLook.label + if (settings.iconShape != IconShape.System) " · ${settings.iconShape.label}" else "",
                                    ),
                                    SummaryRow(Icons.Rounded.Schedule, "Clock", if (choices.showClock ?: hasClock) choices.clockStyle else "Hidden"),
                                    SummaryRow(
                                        Icons.Rounded.Widgets,
                                        "Widgets",
                                        listOfNotNull(
                                            newWidgets.joinToString { it.title }.ifEmpty { null },
                                            WidgetOptions.filter { it.type in choices.removedWidgets && it.type in placedTypes }
                                                .joinToString { it.title }.ifEmpty { null }?.let { "removing $it" },
                                        ).joinToString(" · ").ifEmpty { "No changes" },
                                    ),
                                    SummaryRow(
                                        Icons.Rounded.Apps,
                                        "Apps",
                                        when {
                                            !choices.placeApps -> "Not adding apps"
                                            newApps == 0 -> "No new apps"
                                            newApps == 1 -> "1 new on home"
                                            else -> "$newApps new on home"
                                        },
                                    ),
                                    SummaryRow(Icons.Rounded.Wallpaper, "Wallpaper", if (wallpaper != null) "Moving wallpaper" else "Phone's own"),
                                    SummaryRow(Icons.Rounded.VerifiedUser, "Permissions", "${permissions.count { it.granted }} of ${permissions.size} allowed"),
                                ),
                            )
                        }
                      }
                    }

                    // ---- Bottom bar: Back (round) and a big Next pill, over a soft fade of the sheet ----
                    androidx.compose.animation.AnimatedVisibility(
                        visible = !imeOpen,
                        enter = fadeIn() + slideInVertically { it / 2 },
                        exit = fadeOut() + slideOutVertically { it / 2 },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(start = with(density) { sheetStartPx.toDp() }),
                    ) {
                        val fade = sheetColor()
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .then(if (sideBySide || fold != null) Modifier else Modifier.readableWidth())
                                .background(Brush.verticalGradient(listOf(Color.Transparent, fade, fade), startY = 0f))
                                .graphicsLayer { alpha = 1f - leave.value },
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .navigationBarsPadding()
                                    .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 16.dp),
                            ) {
                                AnimatedVisibility(
                                    visible = step != Step.Welcome,
                                    enter = fadeIn() + expandHorizontally(),
                                    exit = fadeOut() + shrinkHorizontally(),
                                ) {
                                    Row {
                                        RoundIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", { back() })
                                        Spacer(Modifier.width(12.dp))
                                    }
                                }
                                val label = when (step) {
                                    Step.Welcome -> "Get started"
                                    Step.Home -> if (isDefault) "Next" else "Not now"
                                    Step.Done -> "Start"
                                    else -> "Next"
                                }
                                PillButton(
                                    label,
                                    onClick = { if (step == Step.Done) finish(true) else next() },
                                    enabled = !finished,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
            if (showCover) AnimeCover(onStart = { showCover = false }, reduced = reduced)
        }
    }
}
