package app.kite.launcher.ui.settings

import androidx.compose.ui.draw.clip
import app.kite.launcher.system.AppLock
import app.kite.launcher.data.ProfileKind
import app.kite.launcher.data.IconShape
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.SelfImprovement
import androidx.compose.material.icons.outlined.DarkMode
import app.kite.launcher.data.IconPacks
import app.kite.launcher.data.SearchBarStyle
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material.icons.outlined.SystemUpdate
import app.kite.launcher.ui.update.WhatsNewSheet
import app.kite.launcher.update.WhatsNew
import app.kite.launcher.ui.components.peakRefreshRate
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Brightness6
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PhotoSizeSelectSmall
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Swipe
import androidx.compose.material.icons.outlined.ViewModule
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.AutoAwesomeMosaic
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.BlurOn
import androidx.compose.material.icons.automirrored.outlined.AddToHomeScreen
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.ScreenRotation
import app.kite.launcher.data.DotStyle
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Traffic
import androidx.compose.material.icons.outlined.Work
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.TableRows
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material.icons.outlined.Widgets
import app.kite.launcher.glance.Agenda
import app.kite.launcher.glance.WeatherRepository
import app.kite.launcher.system.Usage
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.Wallpaper
import app.kite.launcher.ui.fluid.FluidAlertDialog as AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import app.kite.launcher.ai.KiteAI
import app.kite.launcher.data.WallpaperStore
import androidx.activity.result.PickVisualMediaRequest
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kite.launcher.BuildConfig
import app.kite.launcher.data.IconSize
import app.kite.launcher.ui.components.AppIcon
import app.kite.launcher.update.PlayUpdates
import app.kite.launcher.ui.fluid.LiquidSwitch
import app.kite.launcher.ui.fluid.pourIn
import app.kite.launcher.data.Keys
import app.kite.launcher.data.Settings
import app.kite.launcher.data.SwipeDownAction
import app.kite.launcher.data.ThemeMode
import app.kite.launcher.data.UserData
import app.kite.launcher.data.WebEngine
import app.kite.launcher.kite
import app.kite.launcher.search.ContactsSearch
import app.kite.launcher.system.KiteAccessibilityService
import app.kite.launcher.system.SystemActions
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(settings: Settings, onBack: () -> Unit) {
    val context = LocalContext.current
    val kite = context.kite
    val prefs = kite.prefs
    val scope = rememberCoroutineScope()
    fun <T> put(key: Preferences.Key<T>, value: T) {
        scope.launch { prefs.put(key, value) }
    }

    var isDefault by remember { mutableStateOf(SystemActions.isDefaultLauncher(context)) }
    var a11yOn by remember { mutableStateOf(KiteAccessibilityService.isEnabled(context)) }
    LifecycleResumeEffect(Unit) {
        isDefault = SystemActions.isDefaultLauncher(context)
        a11yOn = KiteAccessibilityService.isEnabled(context)
        onPauseOrDispose { }
    }

    val roleRequest = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        isDefault = SystemActions.isDefaultLauncher(context)
        if (!isDefault) SystemActions.start(context, android.content.Intent(android.provider.Settings.ACTION_HOME_SETTINGS))
    }
    val contactsPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        put(Keys.searchContacts, granted)
    }
    var usageOn by remember { mutableStateOf(Usage.hasAccess(context)) }
    var locationOn by remember { mutableStateOf(WeatherRepository.hasPermission(context)) }
    var calendarOn by remember { mutableStateOf(Agenda.hasPermission(context)) }
    LifecycleResumeEffect(Unit) {
        usageOn = Usage.hasAccess(context)
        locationOn = WeatherRepository.hasPermission(context)
        calendarOn = Agenda.hasPermission(context)
        onPauseOrDispose { }
    }
    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        locationOn = granted
        put(Keys.weather, granted)
    }
    var mediaOn by remember { mutableStateOf(kite.media.hasAccess()) }
    LifecycleResumeEffect(Unit) {
        mediaOn = kite.media.hasAccess()
        if (mediaOn) kite.media.start()
        onPauseOrDispose { }
    }
    val travelPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        locationOn = granted
        put(Keys.travelTimes, granted)
    }
    var editing by remember { mutableStateOf<Triple<String, String, Preferences.Key<String>>?>(null) }
    val calendarPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        calendarOn = granted
        put(Keys.calendarEvents, granted)
    }

    val aiStatus by KiteAI.status.collectAsState()
    LifecycleResumeEffect(Unit) {
        KiteAI.refresh()
        onPauseOrDispose { }
    }

    // Moving wallpaper: Kite draws a picked photo itself so it can glide, zoom and blur on any phone.
    val ownWallpaper by WallpaperStore.image.collectAsState()
    var applyingWallpaper by remember { mutableStateOf(false) }
    val wallpaperPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            applyingWallpaper = true
            WallpaperStore.apply(context, uri) { ok ->
                applyingWallpaper = false
                SystemActions.toast(context, if (ok) "Moving wallpaper on — swipe between pages to see it glide" else "Couldn't read that picture")
            }
        }
    }

    // Updates: Google Play's In-App Updates says when a newer version is waiting.
    val playUpdate by PlayUpdates.state.collectAsState()
    val updateFlow = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { }
    LaunchedEffect(Unit) { PlayUpdates.check(context, force = true) }
    var showChangelog by remember { mutableStateOf(false) }

    var showEngines by remember { mutableStateOf(false) }
    var showIconPacks by remember { mutableStateOf(false) }
    var showBarStyle by remember { mutableStateOf(false) }
    var showHidden by remember { mutableStateOf(false) }
    var showLocked by remember { mutableStateOf(false) }
    var showA11y by remember { mutableStateOf(false) }
    var showAiReport by remember { mutableStateOf(false) }

    if (showBarStyle) {
        AlertDialog(
            onDismissRequest = { showBarStyle = false },
            title = { Text("Search bar style") },
            text = {
                Column {
                    SearchBarStyle.entries.forEach { st ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    put(Keys.searchBarStyle, st.name)
                                    showBarStyle = false
                                }
                                .padding(vertical = 12.dp, horizontal = 8.dp),
                        ) {
                            androidx.compose.material3.RadioButton(selected = settings.searchBarStyle == st, onClick = null)
                            Text(st.label, modifier = Modifier.padding(start = 12.dp))
                        }
                    }
                }
            },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { showBarStyle = false }) { Text("Close") } },
        )
    }
    if (showIconPacks) {
        val packs = remember { IconPacks.installed(context) }
        AlertDialog(
            onDismissRequest = { showIconPacks = false },
            title = { Text("Icon pack") },
            text = {
                Column {
                    (listOf(IconPacks.Pack("", "App icons (no pack)")) + packs).forEach { pack ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    IconPacks.clear()
                                    put(Keys.iconPack, pack.packageName)
                                    showIconPacks = false
                                }
                                .padding(vertical = 12.dp, horizontal = 8.dp),
                        ) {
                            androidx.compose.material3.RadioButton(selected = settings.iconPack == pack.packageName, onClick = null)
                            Text(pack.label, modifier = Modifier.padding(start = 12.dp))
                        }
                    }
                    if (packs.isEmpty()) {
                        Text(
                            "Fluid AI works with icon packs made for Nova, Lawnchair and most other launchers.",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    showIconPacks = false
                    SystemActions.start(context, android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("market://search?q=icon%20pack&c=apps")))
                }) { Text("Get icon packs") }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { showIconPacks = false }) { Text("Close") } },
        )
    }
    if (showChangelog) {
        val all = remember { WhatsNew.changelog(context) }
        WhatsNewSheet(all, onDismiss = { showChangelog = false }, title = "What's new")
    }

    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var query by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    val glass = app.kite.launcher.ui.fluid.LocalGlass.current
    val pageColor = MaterialTheme.colorScheme.surface.let { if (glass.on) it.copy(alpha = (0.92f - 0.55f * glass.amount).coerceIn(0.25f, 1f)) else it }
    Scaffold(
        modifier = Modifier.peakRefreshRate().nestedScroll(scroll.nestedScrollConnection),
        containerColor = pageColor,
        topBar = {
            LargeTopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
                },
                scrollBehavior = scroll,
                colors = if (glass.on) {
                    TopAppBarDefaults.largeTopAppBarColors(containerColor = androidx.compose.ui.graphics.Color.Transparent, scrolledContainerColor = pageColor)
                } else {
                    TopAppBarDefaults.largeTopAppBarColors()
                },
            )
        },
    ) { padding ->
        androidx.compose.runtime.CompositionLocalProvider(LocalSettingsQuery provides query) {
        LazyColumn(contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 24.dp)) {
            item { SettingsSearchField(query) { query = it } }
            if (!isDefault && query.isBlank()) {
                item {
                    DefaultLauncherCard { roleRequest.launch(SystemActions.homeRoleIntent(context)) }
                }
            }

            item { SectionHeader("Updates") }
            item {
                val subtitle = when (val u = playUpdate) {
                    is PlayUpdates.State.Available -> "Update available · tap to download"
                    is PlayUpdates.State.Downloading -> "Downloading update · ${u.percent}%"
                    PlayUpdates.State.Ready -> "Update downloaded · tap to restart"
                    PlayUpdates.State.None -> "Fluid AI Launcher ${BuildConfig.VERSION_NAME} · updated by Google Play"
                }
                ClickRow("Updates", subtitle, Icons.Outlined.SystemUpdate) {
                    when (playUpdate) {
                        is PlayUpdates.State.Available -> if (!PlayUpdates.start(updateFlow)) SystemActions.openStoreListing(context)
                        PlayUpdates.State.Ready -> PlayUpdates.restart()
                        else -> SystemActions.openStoreListing(context)
                    }
                }
            }
            item {
                ClickRow("What's new", "Changes in each version", Icons.Outlined.NewReleases) { showChangelog = true }
            }

            item { SectionHeader("Fluid AI") }
            item {
                SwitchRow(
                    "On-device intelligence",
                    "Gemini Nano writes your Today briefing, names folders, understands requests in search and answers questions — nothing leaves your phone",
                    Icons.Outlined.AutoAwesome,
                    settings.aiEnabled,
                ) { put(Keys.aiEnabled, it) }
            }
            if (settings.aiEnabled) {
                item {
                    val hint = when (aiStatus) {
                        KiteAI.Status.Ready -> "Ready — running on this phone"
                        KiteAI.Status.Downloadable -> "Tap to download Gemini Nano (Wi-Fi recommended)"
                        KiteAI.Status.Downloading -> "Downloading the model…"
                        KiteAI.Status.Unavailable -> "This phone doesn't support Gemini Nano yet — Fluid AI uses its built-in smarts instead"
                        else -> aiStatus.label
                    }
                    ClickRow("Model: ${aiStatus.label}", hint, Icons.Outlined.Info) {
                        if (aiStatus == KiteAI.Status.Downloadable) KiteAI.download() else KiteAI.refresh()
                    }
                }
            }

            item { SectionHeader("Look & feel") }
            item {
                SwitchRow(
                    "Motion effects",
                    "Tilt to move the wallpaper and glass, shake to undo, solid panels in sunlight",
                    Icons.Outlined.ScreenRotation,
                    settings.motionSensors,
                ) { put(Keys.motionSensors, it) }
            }
            item {
                SwitchRow(
                    "Fluid design",
                    "Liquid glass, wallpaper blur, gooey menus and a search that drips from the camera",
                    Icons.Outlined.WaterDrop,
                    settings.fluidDesign,
                ) { put(Keys.fluidDesign, it) }
            }
            item {
                SwitchRow(
                    "Liquid Glass",
                    "See-through glass for the dock, drawer, menus and settings",
                    Icons.Outlined.BlurOn,
                    settings.liquidGlass,
                ) { put(Keys.liquidGlass, it) }
            }
            if (settings.liquidGlass) {
                item {
                    if (settingsMatch("Liquid Glass", "Glass clarity")) {
                        var amount by remember(settings.glassAmount) { mutableStateOf(settings.glassAmount) }
                        Column(Modifier.pourIn().settingsTile().padding(start = 72.dp, end = 20.dp, top = 6.dp, bottom = 8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Glass clarity", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                                Text(
                                    when {
                                        amount < 0.3f -> "Frosted"
                                        amount < 0.7f -> "Balanced"
                                        else -> "Crystal clear"
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            androidx.compose.material3.Slider(
                                value = amount,
                                onValueChange = { amount = it },
                                onValueChangeFinished = { put(Keys.glassAmount, amount) },
                            )
                        }
                    }
                }
            }
            item {
                ClickRow(
                    when {
                        applyingWallpaper -> "Applying wallpaper…"
                        ownWallpaper != null -> "Moving wallpaper: on"
                        else -> "Moving wallpaper"
                    },
                    if (ownWallpaper != null) "Glides with your pages, zooms and blurs with the drawer · tap to change"
                    else "Pick a photo — Fluid AI draws it so it glides across pages and zooms with the drawer (works on Samsung too)",
                    Icons.Outlined.Wallpaper,
                ) {
                    wallpaperPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
            }
            if (ownWallpaper != null) {
                item {
                    ClickRow("Use the phone's wallpaper engine instead", "Stops Fluid AI drawing the wallpaper (it won't scroll on Samsung)", Icons.Outlined.Restore) {
                        WallpaperStore.clear(context)
                    }
                }
            }
            item {
                ChoiceRow("Theme", Icons.Outlined.Brightness6, ThemeMode.entries, settings.themeMode, { it.label }) {
                    put(Keys.themeMode, it.name)
                }
            }
            if (Build.VERSION.SDK_INT >= 31) {
                item {
                    SwitchRow("Wallpaper colours", "Material You palette from your wallpaper", Icons.Outlined.Palette, settings.dynamicColor) {
                        put(Keys.dynamicColor, it)
                    }
                }
            }
            if (Build.VERSION.SDK_INT >= 33) {
                item {
                    SwitchRow("Themed icons", "Tint supported app icons to match your theme", Icons.Outlined.AutoAwesome, settings.themedIcons) {
                        put(Keys.themedIcons, it)
                    }
                }
                if (settings.themedIcons) {
                    item {
                        SwitchRow("Theme every app", "Make themed icons for apps that don't have one", Icons.Outlined.AutoAwesome, settings.themeAllIcons) {
                            put(Keys.themeAllIcons, it)
                        }
                    }
                }
            }
            item {
                IconShapeRow(settings.iconShape) { put(Keys.iconShape, it.name) }
            }
            item {
                if (settingsMatch("Icon style", "iOS 3D Pixel ASCII", settings.iconLook.blurb)) {
                    Column(Modifier.pourIn().settingsTile().padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconBadge(Icons.Outlined.Brush, "Icon style")
                            Column(Modifier.padding(start = 16.dp)) {
                                Text("Icon style", style = MaterialTheme.typography.bodyLarge)
                                Text(settings.iconLook.blurb, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        IconStylePicker(settings.iconLook, { put(Keys.iconLook, it.name) }, Modifier.padding(start = 56.dp, top = 12.dp))
                    }
                }
            }
            item {
                ChoiceRow("Icon tone", Icons.Outlined.DarkMode, app.kite.launcher.data.IconTone.entries, settings.iconTone, { it.label }) {
                    put(Keys.iconTone, it.name)
                }
            }
            item {
                ChoiceRow("Icon size", Icons.Outlined.PhotoSizeSelectSmall, IconSize.entries, settings.iconSize, { it.label }) {
                    put(Keys.iconSize, it.name)
                }
            }
            item {
                ChoiceRow("App drawer columns", Icons.Outlined.GridView, listOf(4, 5, 6), settings.drawerColumns, { it.toString() }) {
                    put(Keys.drawerColumns, it)
                }
            }

            item { SectionHeader("Home screen") }
            item {
                ChoiceRow("Grid columns", Icons.Outlined.ViewModule, listOf(3, 4, 5, 6), settings.homeColumns, { it.toString() }) {
                    put(Keys.homeColumns, it)
                }
            }
            item {
                ChoiceRow("Grid rows", Icons.Outlined.TableRows, listOf(4, 5, 6, 7), settings.homeRows, { it.toString() }) {
                    put(Keys.homeRows, it)
                }
            }
            item {
                SwitchRow("App names on home screen", null, Icons.AutoMirrored.Outlined.Label, settings.homeLabels) { put(Keys.homeLabels, it) }
            }
            item {
                SwitchRow("Search bar", "Pixel-style bar with voice and Lens · long-press it on home to restyle", Icons.Outlined.Search, settings.showSearchBar) { put(Keys.showSearchBar, it) }
            }
            if (settings.showSearchBar) {
                item {
                    ClickRow("Search bar style", settings.searchBarStyle.label, Icons.Outlined.Search) { showBarStyle = true }
                }
            }
            item {
                val packs = remember { IconPacks.installed(context) }
                val currentPack = packs.firstOrNull { it.packageName == settings.iconPack }?.label ?: "App icons (no pack)"
                ClickRow("Icon pack", if (packs.isEmpty()) "No icon packs installed — tap to find some" else currentPack, Icons.Outlined.Palette) { showIconPacks = true }
            }
            item {
                ChoiceRow("Notification dots", Icons.Outlined.NotificationsActive, DotStyle.entries, settings.dotStyle, { it.label }) {
                    put(Keys.dotStyle, it.name)
                    if (it != DotStyle.Off && !mediaOn) kite.media.openAccessSettings(context)
                }
            }
            if (settings.dotStyle != DotStyle.Off && !mediaOn) {
                item {
                    ClickRow("Allow notification access", "Needed to show dots — Fluid AI never stores or sends notifications", Icons.Outlined.Info) {
                        kite.media.openAccessSettings(context)
                    }
                }
            }
            item {
                SwitchRow("Add new apps to home screen", "Newly installed apps get an icon in the first free spot", Icons.AutoMirrored.Outlined.AddToHomeScreen, settings.autoAddApps) {
                    put(Keys.autoAddApps, it)
                }
            }
            item {
                SwitchRow("Suggestions in app drawer", "A row of apps you're likely to open, above the A–Z list", Icons.Outlined.Apps, settings.drawerSuggestions) {
                    put(Keys.drawerSuggestions, it)
                }
            }
            item {
                SwitchRow("Categories in app drawer", "Sort apps into Social, Games, Money and more instead of A–Z", Icons.Outlined.Category, settings.drawerCategories) {
                    put(Keys.drawerCategories, it)
                }
            }
            item {
                SwitchRow("Quiet mode", "A calm home: big clock, a few app names, grey icons, no badges", Icons.Outlined.SelfImprovement, settings.quietMode) {
                    put(Keys.quietMode, it)
                }
            }
            item { WorkHoursSection(settings) }
            item {
                SwitchRow("Allow home screen rotation", "Rotate Fluid AI with your phone (big screens always rotate)", Icons.Outlined.ScreenRotation, settings.allowRotation) {
                    put(Keys.allowRotation, it)
                }
            }
            item {
                SwitchRow("Suggested apps in dock", "Empty dock spots fill with apps you're likely to open", Icons.Outlined.AutoAwesome, settings.dockSuggestions) {
                    put(Keys.dockSuggestions, it)
                }
            }
            item {
                SwitchRow(
                    "Smarter suggestions",
                    if (usageOn) "Using Android app usage" else "Learn from all app use, not just launches from Fluid AI (Usage access)",
                    Icons.Outlined.Insights,
                    usageOn,
                ) { Usage.openSettings(context) }
            }
            item {
                val userData by prefs.userData.collectAsStateWithLifecycle(UserData())
                if (userData.blockedSuggestions.isNotEmpty()) {
                    ClickRow("Reset suggestions", "${userData.blockedSuggestions.size} app(s) set to \"Don't suggest\"", Icons.Outlined.Restore) {
                        scope.launch { prefs.clearBlockedSuggestions() }
                    }
                }
            }

            item { SectionHeader("At a Glance") }
            item {
                SwitchRow("Weather", "Approximate location, from Open-Meteo", Icons.Outlined.WbSunny, settings.weather && locationOn) { checked ->
                    if (checked && !locationOn) locationPermission.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                    else put(Keys.weather, checked)
                }
            }
            item {
                SwitchRow("Upcoming events", "Your next meeting from Calendar", Icons.Outlined.Event, settings.calendarEvents && calendarOn) { checked ->
                    if (checked && !calendarOn) calendarPermission.launch(Manifest.permission.READ_CALENDAR)
                    else put(Keys.calendarEvents, checked)
                }
            }
            item {
                SwitchRow(
                    "Now Playing",
                    if (settings.nowPlaying && !mediaOn) "Needs notification access — tap to allow" else "Music playing on this phone, with play/pause and skip",
                    Icons.Outlined.MusicNote,
                    settings.nowPlaying && mediaOn,
                ) { checked ->
                    put(Keys.nowPlaying, checked)
                    if (checked && !mediaOn) kite.media.openAccessSettings(context)
                }
            }
            item {
                SwitchRow(
                    "Travel times",
                    "Drive time to your next event and your commute (uses approximate location)",
                    Icons.Outlined.DirectionsCar,
                    settings.travelTimes && locationOn,
                ) { checked ->
                    if (checked && !locationOn) travelPermission.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                    else put(Keys.travelTimes, checked)
                }
            }
            if (settings.travelTimes) {
                item {
                    ClickRow("Home address", settings.homeAddress.ifBlank { "Not set — shown on weekday evenings" }, Icons.Outlined.Home) {
                        editing = Triple("Home address", settings.homeAddress, Keys.homeAddress)
                    }
                }
                item {
                    ClickRow("Work address", settings.workAddress.ifBlank { "Not set — shown on weekday mornings" }, Icons.Outlined.Work) {
                        editing = Triple("Work address", settings.workAddress, Keys.workAddress)
                    }
                }
                item {
                    ClickRow(
                        "Live traffic",
                        if (settings.trafficKey.isBlank()) "Off — drive times without live traffic. Add a free TomTom key for real-time delays."
                        else "On (TomTom)",
                        Icons.Outlined.Traffic,
                    ) { editing = Triple("TomTom API key", settings.trafficKey, Keys.trafficKey) }
                }
            }
            item {
                ClickRow("Add widgets", "Long-press an empty spot on the home screen → Widgets", Icons.Outlined.Widgets) {}
            }

            item { SectionHeader("Gestures") }
            item {
                ChoiceRow("Swipe down on home screen", Icons.Outlined.Swipe, SwipeDownAction.entries, settings.swipeDown, { it.label }) {
                    put(Keys.swipeDown, it.name)
                    if (it == SwipeDownAction.Notifications && !a11yOn) showA11y = true
                }
            }
            if (Build.VERSION.SDK_INT >= 28) {
                item {
                    SwitchRow(
                        "Double-tap to lock",
                        if (settings.doubleTapLock && !a11yOn) "Needs \"Fluid AI gestures\" in Accessibility — tap to set up"
                        else "Turns the screen off when you double-tap an empty spot",
                        Icons.Outlined.Lock,
                        settings.doubleTapLock,
                        onRowClick = if (settings.doubleTapLock && !a11yOn) ({ showA11y = true }) else null,
                    ) { checked ->
                        put(Keys.doubleTapLock, checked)
                        if (checked && !a11yOn) showA11y = true
                    }
                }
            }
            item {
                VolumeStyleSection(settings.volumeStyle, a11yOn) { showA11y = true }
            }

            item { SectionHeader("Search") }
            item {
                SwitchRow("Search contacts", "Show matching contacts in search results", Icons.Outlined.Contacts, settings.searchContacts && ContactsSearch.hasPermission(context)) { checked ->
                    if (checked && !ContactsSearch.hasPermission(context)) contactsPermission.launch(Manifest.permission.READ_CONTACTS)
                    else put(Keys.searchContacts, checked)
                }
            }
            item {
                SwitchRow("Frequently used apps", "Suggestions when search opens", Icons.Outlined.History, settings.showSuggestions) {
                    put(Keys.showSuggestions, it)
                }
            }
            item {
                ClickRow("Web search engine", settings.webEngine.label, Icons.Outlined.Public) { showEngines = true }
            }

            item { SectionHeader("Apps") }
            item {
                SwitchRow(
                    "Generated app groups",
                    "Fluid AI groups your apps (Social, Games, Money, Photos…) at the top of the app drawer",
                    Icons.Outlined.AutoAwesomeMosaic,
                    settings.autoGroups,
                ) { put(Keys.autoGroups, it) }
            }
            item {
                val userData by prefs.userData.collectAsStateWithLifecycle(UserData())
                ClickRow("Hidden apps", if (userData.hidden.isEmpty()) "None" else "${userData.hidden.size} hidden", Icons.Outlined.VisibilityOff) {
                    showHidden = true
                }
            }
            item {
                val userData by prefs.userData.collectAsStateWithLifecycle(UserData())
                val count = userData.locked.size
                ClickRow("App lock", if (count == 0) "Ask for your fingerprint, face or PIN before an app opens" else if (count == 1) "1 app locked" else "$count apps locked", Icons.Outlined.Lock) {
                    showLocked = true
                }
            }
            item {
                ClickRow("Wallpaper & style", null, Icons.Outlined.Wallpaper) { SystemActions.openWallpaperPicker(context) }
            }

            item { SectionHeader("About") }
            item {
                ClickRow("Fluid AI Launcher ${BuildConfig.VERSION_NAME}", "Swipe up: apps · Swipe down: search · Long-press & drag: arrange", Icons.Outlined.Info) {}
            }
            item {
                ClickRow("Privacy policy", "What stays on your phone, and what doesn't", Icons.Outlined.Lock) {
                    SystemActions.start(context, android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(SystemActions.PRIVACY_URL)))
                }
            }
            item {
                ClickRow("Report an AI response", "Flag something Fluid AI wrote that was wrong or offensive", Icons.Outlined.Flag) {
                    showAiReport = true
                }
            }
        }
        }
    }

    if (showEngines) {
        AlertDialog(
            onDismissRequest = { showEngines = false },
            title = { Text("Web search engine") },
            text = {
                Column {
                    WebEngine.entries.forEach { engine ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .selectable(selected = engine == settings.webEngine, role = Role.RadioButton) {
                                    put(Keys.webEngine, engine.name)
                                    showEngines = false
                                },
                        ) {
                            RadioButton(selected = engine == settings.webEngine, onClick = null)
                            Text(engine.label, modifier = Modifier.padding(start = 12.dp))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showEngines = false }) { Text("Close") } },
        )
    }

    if (showHidden) HiddenAppsDialog(onDismiss = { showHidden = false })
    if (showLocked) LockedAppsDialog(onDismiss = { showLocked = false })

    editing?.let { (title, initial, key) ->
        TextSettingDialog(
            title = title,
            initial = initial,
            hint = if (key == Keys.trafficKey) {
                "Get a free key at developer.tomtom.com (Routing API). Fluid AI only uses it to ask TomTom for drive times with live traffic."
            } else {
                "Street address or place name. It stays on this phone; only its map coordinates are used to estimate drive time."
            },
            onSave = { put(key, it.trim()) },
            onDismiss = { editing = null },
        )
    }

    if (showA11y) AccessibilityDisclosure(onDismiss = { showA11y = false })
    if (showAiReport) app.kite.launcher.ui.components.AiReportDialog(question = null, answer = null, onDismiss = { showAiReport = false })
}

/**
 * Prominent disclosure shown before sending you to Android's accessibility settings (Google Play requires it):
 * what the service does, what it never does, and how to turn it on.
 */
@Composable
fun AccessibilityDisclosure(onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
        title = { Text("Turn on Fluid AI gestures") },
        text = {
            Text(
                "Fluid AI Launcher uses Android's Accessibility API for three things only: locking the screen when you " +
                    "double-tap the home screen, opening the notification shade when you swipe down, and, if you pick a " +
                    "volume panel style, showing that panel when you press the volume keys (it handles only the volume keys).\n\n" +
                    "It never reads, collects or shares what's on your screen, what you type, or any other personal data.\n\n" +
                    "In the next screen, open \"Fluid AI gestures\" and turn it on. If it is greyed out (Android 13+), " +
                    "open Fluid AI Launcher's App info, tap ⋮ and choose \"Allow restricted settings\" first.",
            )
        },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                SystemActions.openAccessibilitySettings(context)
            }) { Text("Agree & continue") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Not now") } },
    )
}

@Composable
private fun HiddenAppsDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val kite = context.kite
    val scope = rememberCoroutineScope()
    val apps by kite.apps.apps.collectAsStateWithLifecycle()
    val userData by kite.prefs.userData.collectAsStateWithLifecycle(UserData())
    val hidden = apps.filter { it.key in userData.hidden }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Hidden apps") },
        text = {
            if (hidden.isEmpty()) {
                Text("No hidden apps. Long-press any app and choose Hide to tuck it away from the drawer and search.")
            } else {
                LazyColumn {
                    items(hidden, key = { it.key }) { app ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                        ) {
                            AppIcon(app, 36.dp, themed = false)
                            Text(
                                userData.renamed[app.key] ?: app.label,
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 12.dp),
                            )
                            TextButton(onClick = { scope.launch { kite.prefs.setHidden(app.key, false) } }) { Text("Unhide") }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}

/** App lock: every app with a switch, locked ones first. Turning a lock off asks for your fingerprint, face or PIN. */
@Composable
private fun LockedAppsDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val kite = context.kite
    val scope = rememberCoroutineScope()
    val apps by kite.apps.apps.collectAsStateWithLifecycle()
    val userData by kite.prefs.userData.collectAsStateWithLifecycle(UserData())
    val secure = remember { AppLock.canLock(context) }
    val rows = remember(apps, userData.locked) {
        apps.filter { it.packageName != context.packageName }
            .distinctBy { AppLock.keyFor(it) }
            .sortedBy { AppLock.keyFor(it) !in userData.locked }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("App lock") },
        text = {
            Column {
                Text(
                    if (secure) {
                        "Locked apps ask for your fingerprint, face or PIN when you open them from Fluid AI, and stay open to you until the screen turns off. Notifications and Recents can still open them."
                    } else {
                        "Set a screen lock (PIN, pattern or password) on your phone first — app lock uses it to check it's you."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!secure) {
                    TextButton(onClick = {
                        runCatching {
                            context.startActivity(android.content.Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    }) { Text("Open security settings") }
                } else {
                    Spacer(Modifier.height(8.dp))
                    LazyColumn(Modifier.heightIn(max = 420.dp)) {
                        items(rows, key = { AppLock.keyFor(it) }) { app ->
                            val key = AppLock.keyFor(app)
                            val locked = key in userData.locked
                            val name = userData.renamed[app.key] ?: app.label
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                            ) {
                                AppIcon(app, 36.dp, themed = false)
                                Text(
                                    if (app.profile == ProfileKind.Personal) name else "$name (${app.profile.title})",
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(horizontal = 12.dp),
                                )
                                LiquidSwitch(locked, onCheckedChange = { lock ->
                                    if (lock) {
                                        scope.launch { kite.prefs.setLocked(key, true) }
                                    } else {
                                        AppLock.confirm("Remove lock from $name") { ok -> if (ok) scope.launch { kite.prefs.setLocked(key, false) } }
                                    }
                                })
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}

@Composable
private fun DefaultLauncherCard(onClick: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        shape = RoundedCornerShape(28.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Home, contentDescription = null)
                Text("Make Fluid AI your home screen", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 12.dp))
            }
            Text(
                "Needed for app shortcuts, work profile and Private Space controls.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(4.dp))
            Button(onClick = onClick) { Text("Set as default") }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    if (LocalSettingsQuery.current.isNotBlank()) return
    Text(
        title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.pourIn().padding(start = 30.dp, end = 24.dp, top = 26.dp, bottom = 8.dp),
    )
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String?,
    icon: ImageVector,
    checked: Boolean,
    onRowClick: (() -> Unit)? = null,
    onCheckedChange: (Boolean) -> Unit,
) {
    if (!settingsMatch(title, subtitle)) return
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = subtitle?.let { { Text(it) } },
        leadingContent = { IconBadge(icon, title) },
        trailingContent = { LiquidSwitch(checked = checked, onCheckedChange = onCheckedChange) },
        colors = androidx.compose.material3.ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
        modifier = Modifier.pourIn().settingsTile().clickable { onRowClick?.invoke() ?: onCheckedChange(!checked) },
    )
}

@Composable
private fun ClickRow(title: String, subtitle: String?, icon: ImageVector, onClick: () -> Unit) {
    if (!settingsMatch(title, subtitle)) return
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = subtitle?.let { { Text(it) } },
        leadingContent = { IconBadge(icon, title) },
        trailingContent = {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
        },
        colors = androidx.compose.material3.ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
        modifier = Modifier.pourIn().settingsTile().clickable(onClick = onClick),
    )
}

@Composable
private fun <T> ChoiceRow(
    title: String,
    icon: ImageVector,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
) {
    if (!settingsMatch(title, *options.map(label).toTypedArray())) return
    Column(Modifier.pourIn().settingsTile().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon, title)
            Column(Modifier.padding(start = 16.dp)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                Text(label(selected), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        SingleChoiceSegmentedButtonRow(
            Modifier
                .fillMaxWidth()
                .padding(start = 56.dp, top = 10.dp),
        ) {
            options.forEachIndexed { index, option ->
                SegmentedButton(
                    selected = option == selected,
                    onClick = { onSelect(option) },
                    shape = SegmentedButtonDefaults.itemShape(index, options.size),
                ) { Text(label(option), maxLines = 1) }
            }
        }
    }
}

/** Pixel-style shape picker: each icon shape drawn as a tile; tap one to use it. */
@Composable
private fun IconShapeRow(selected: IconShape, onSelect: (IconShape) -> Unit) {
    val cs = MaterialTheme.colorScheme
    if (!settingsMatch("Icon shape", "circle square cookie arch", selected.label)) return
    Column(Modifier.pourIn().settingsTile().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Icons.Outlined.Category, "Icon shape")
            Column(Modifier.padding(start = 16.dp)) {
                Text("Icon shape", style = MaterialTheme.typography.bodyLarge)
                Text(selected.label, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
            }
        }
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 56.dp, top = 12.dp),
        ) {
            IconShape.entries.forEach { shape ->
                val on = shape == selected
                androidx.compose.foundation.Canvas(
                    Modifier
                        .size(44.dp)
                        .clickable(
                            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                            indication = null,
                            role = androidx.compose.ui.semantics.Role.RadioButton,
                        ) { onSelect(shape) }
                        .shapeSemantics(shape.label, on),
                ) {
                    val side = size.minDimension
                    val path = if (shape == IconShape.System) {
                        android.graphics.drawable.AdaptiveIconDrawable(android.graphics.drawable.ColorDrawable(), android.graphics.drawable.ColorDrawable())
                            .apply { setBounds(0, 0, side.toInt(), side.toInt()) }.iconMask
                    } else {
                        app.kite.launcher.data.IconShapes.path(shape, side)
                    }
                    drawPath(path.asComposePath(), if (on) cs.primary else cs.onSurfaceVariant.copy(alpha = 0.28f))
                    if (on) {
                        drawCircle(cs.onPrimary, radius = side * 0.09f)
                    }
                }
            }
        }
    }
}

private fun Modifier.shapeSemantics(label: String, selected: Boolean): Modifier =
    semantics {
        contentDescription = label
        this.selected = selected
    }

@Composable
private fun TextSettingDialog(title: String, initial: String, hint: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(hint, style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(text)
                onDismiss()
            }) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (initial.isNotBlank()) {
                    TextButton(onClick = {
                        onSave("")
                        onDismiss()
                    }) { Text("Clear") }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}
