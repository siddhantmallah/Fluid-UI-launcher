package app.kite.launcher.ui.settings

import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.foundation.gestures.animateScrollBy
import app.kite.launcher.ui.adaptive.readableWidth
import androidx.compose.ui.draw.clip
import app.kite.launcher.system.AppLock
import app.kite.launcher.data.ProfileKind
import app.kite.launcher.data.IconShape
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.material.icons.outlined.DoNotDisturbOn
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Summarize
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.outlined.Layers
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
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Swipe
import androidx.compose.material.icons.outlined.ViewModule
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.AutoAwesomeMosaic
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material.icons.outlined.EmojiPeople
import androidx.compose.material.icons.outlined.Face
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.BlurOn
import androidx.compose.material.icons.automirrored.outlined.AddToHomeScreen
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.ScreenRotation
import app.kite.launcher.data.DotStyle
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Traffic
import androidx.compose.material.icons.outlined.WbTwilight
import androidx.compose.material.icons.outlined.Work
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.SettingsBackupRestore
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
import kotlinx.coroutines.flow.first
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.SettingsBackupRestore
import app.kite.launcher.backup.Backup
import app.kite.launcher.backup.BackupException
import app.kite.launcher.backup.BackupFile
import app.kite.launcher.backup.WidgetRestore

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
    // Home (true) or work (false) address being picked on the map.
    var pickingPlace by remember { mutableStateOf<Boolean?>(null) }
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
                if (!ok) SystemActions.toast(context, "Couldn't read that picture")
            }
        }
    }
    var showWallpapers by remember { mutableStateOf(false) }
    if (showWallpapers) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { showWallpapers = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        ) {
            app.kite.launcher.ui.wallpaper.WallpaperPicker(
                onDismiss = { showWallpapers = false },
                onPickPhoto = {
                    showWallpapers = false
                    wallpaperPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
            )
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
    var showMindful by remember { mutableStateOf(false) }
    var showA11y by remember { mutableStateOf(false) }
    var showAiReport by remember { mutableStateOf(false) }
    var showReset by remember { mutableStateOf(false) }

    if (showReset) {
        AlertDialog(
            onDismissRequest = { showReset = false },
            title = { Text("Reset settings?") },
            text = {
                Text(
                    "Look, gestures and features go back to how a new install starts. Your home screen, folders, " +
                        "widgets, hidden and locked apps, and saved places stay as they are.",
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    showReset = false
                    scope.launch {
                        prefs.resetSettings(listOf(app.kite.launcher.ui.mascot.anime.BuddyKeys.drawerBuddyOff, app.kite.launcher.ui.mascot.anime.BuddyKeys.feedback))
                        app.kite.launcher.ui.mascot.anime.BuddySettings.load(context)
                    }
                }) { Text("Reset") }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { showReset = false }) { Text("Cancel") } },
        )
    }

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
                    // Play Store app, or the Google Play website on phones without it.
                    SystemActions.searchPlayStore(context, "icon pack")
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
    var open by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    val density = androidx.compose.ui.platform.LocalDensity.current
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
                    // Scrolled under the title, the rows used to show straight through the see-through page colour
                    // and collide with it: the collapsed bar is solid.
                    TopAppBarDefaults.largeTopAppBarColors(
                        containerColor = androidx.compose.ui.graphics.Color.Transparent,
                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    )
                } else {
                    TopAppBarDefaults.largeTopAppBarColors()
                },
            )
        },
    ) { padding ->
        androidx.compose.runtime.CompositionLocalProvider(
            LocalSettingsQuery provides query,
            // The rows of a section that has just opened pour in, like the page did.
            app.kite.launcher.ui.fluid.LocalPourIn provides remember(open) { app.kite.launcher.ui.fluid.PourIn() },
        ) {
        // Tablets and unfolded foldables: a centred, readable column (one side of a bent fold) instead of rows stretched edge to edge.
        val list = androidx.compose.foundation.lazy.rememberLazyListState()
        // One section open at a time, so the page stays short; its heading moves up to the top.
        LaunchedEffect(open) {
            val key = "section-" + (open ?: return@LaunchedEffect)
            androidx.compose.runtime.withFrameNanos {}
            val heading = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key } ?: return@LaunchedEffect
// The big title folds away with it: scrolling from code doesn't move the bar by itself.
            launch {
                val bar = scroll.state
                androidx.compose.animation.core.animate(bar.heightOffset, bar.heightOffsetLimit, animationSpec = androidx.compose.animation.core.spring(stiffness = 300f)) { v, _ -> bar.heightOffset = v }
            }
            list.animateScrollBy(heading.offset - with(density) { 8.dp.toPx() }, androidx.compose.animation.core.spring(stiffness = 300f))
        }
        val unseenNews = remember(showChangelog) { WhatsNew.pending(context) != null }
        fun androidx.compose.foundation.lazy.LazyListScope.updateRow() {
            item {
                val subtitle = when (val u = playUpdate) {
                    is PlayUpdates.State.Available -> "Update available · tap to download"
                    is PlayUpdates.State.Downloading -> "Downloading update · ${u.percent}%"
                    PlayUpdates.State.Ready -> "Update downloaded · tap to restart"
                    PlayUpdates.State.None -> "Fluid AI Launcher ${BuildConfig.VERSION_NAME}" +
                        (if (app.kite.launcher.system.Gms.playStore(context)) " · updated by Google Play" else "")
                }
                ClickRow("Updates", subtitle, Icons.Outlined.SystemUpdate) {
                    when (playUpdate) {
                        is PlayUpdates.State.Available -> if (!PlayUpdates.start(updateFlow)) SystemActions.openStoreListing(context)
                        PlayUpdates.State.Ready -> PlayUpdates.restart()
                        else -> SystemActions.openStoreListing(context)
                    }
                }
            }
        }
        LazyColumn(
            state = list,
            modifier = Modifier.readableWidth(),
            contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 24.dp),
        ) {
            item { SettingsSearchField(query) { query = it } }
            if (!isDefault && query.isBlank()) {
                item {
                    DefaultLauncherCard { roleRequest.launch(SystemActions.homeRoleIntent(context)) }
                }
            }

            // Something waiting to be installed shouldn't hide inside a section.
            if (playUpdate != PlayUpdates.State.None && query.isBlank()) updateRow()

            section("look", "Look & glass", "Theme, wallpaper, Liquid Glass, motion", Icons.Outlined.Palette, open, query, onOpen = { open = it }) {
                item {
                    ChoiceRow("Theme", Icons.Outlined.Brightness6, ThemeMode.entries, settings.themeMode, { it.label }) {
                        put(Keys.themeMode, it.name)
                    }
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
                if (settings.liquidGlass && app.kite.launcher.ui.fluid.lensSupported && ownWallpaper == null) {
                    item {
                        ClickRow(
                            "Let the glass bend your wallpaper",
                            "Android blurs your wallpaper behind the glass, but Fluid AI can't see it. Pick the same photo here and the glass also bends it at the edges.",
                            Icons.Outlined.Wallpaper,
                        ) { showWallpapers = true }
                    }
                }
                item {
                    ClickRow(
                        when {
                            applyingWallpaper -> "Applying wallpaper…"
                            ownWallpaper != null -> "Moving wallpaper: on"
                            else -> "Wallpapers"
                        },
                        if (ownWallpaper != null) "Glides with your pages, zooms and blurs with the drawer · tap to change"
                        else "Original art, free photos or your own picture — it glides across pages (works on Samsung too)",
                        Icons.Outlined.Wallpaper,
                    ) {
                        showWallpapers = true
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
                    ClickRow("Phone's wallpaper settings", "Android's own wallpaper and style page", Icons.Outlined.Wallpaper) { SystemActions.openWallpaperPicker(context) }
                }
                if (Build.VERSION.SDK_INT >= 31) {
                    item {
                        SwitchRow("Wallpaper colours", "Material You palette from your wallpaper", Icons.Outlined.Palette, settings.dynamicColor) {
                            put(Keys.dynamicColor, it)
                        }
                    }
                }
                item {
                    SwitchRow(
                        "Fluid design",
                        if (app.kite.launcher.ui.components.rememberReducedMotion()) "Paused while the phone's animations are off"
                        else "Liquid glass, wallpaper blur, gooey menus and a search that drips from the camera",
                        Icons.Outlined.WaterDrop,
                        settings.fluidDesign,
                    ) { put(Keys.fluidDesign, it) }
                }
                item {
                    SwitchRow(
                        "Motion effects",
                        "Tilt to move the wallpaper and glass, shake to undo, solid panels in sunlight",
                        Icons.Outlined.ScreenRotation,
                        settings.motionSensors,
                    ) { put(Keys.motionSensors, it) }
                }
                item {
                    SwitchRow("Charging animation", "A small capsule drips from the camera with the level and time to full when you plug in", Icons.Outlined.BatteryChargingFull, settings.chargingGlow) {
                        put(Keys.chargingGlow, it)
                    }
                }
            }
            section("icons", "Icons", "Style, size, shape, packs and dots", Icons.Outlined.Apps, open, query, onOpen = { open = it }) {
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
                    IconShapeRow(settings.iconShape) { put(Keys.iconShape, it.name) }
                }
                item {
                    val packs = remember { IconPacks.installed(context) }
                    val currentPack = packs.firstOrNull { it.packageName == settings.iconPack }?.label ?: "App icons (no pack)"
                    ClickRow("Icon pack", if (packs.isEmpty()) "No icon packs installed — tap to find some" else currentPack, Icons.Outlined.Palette) { showIconPacks = true }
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
                    SwitchRow("Contrast-aware icons", "Icon names switch tone and get a soft backing wherever the wallpaper behind them is busy", Icons.Outlined.Contrast, settings.contrastIcons) {
                        put(Keys.contrastIcons, it)
                    }
                }
            }
            section("home", "Home screen & dock", "Grid, names, clock and search bar", Icons.Outlined.Home, open, query, onOpen = { open = it }) {
                item {
                    // Tablets have room for a bigger grid.
                    val big = androidx.compose.ui.platform.LocalConfiguration.current.smallestScreenWidthDp >= 600
                    ChoiceRow("Grid columns", Icons.Outlined.ViewModule, if (big) (3..8).toList() else listOf(3, 4, 5, 6), settings.homeColumns, { it.toString() }) {
                        put(Keys.homeColumns, it)
                    }
                }
                item {
                    val big = androidx.compose.ui.platform.LocalConfiguration.current.smallestScreenWidthDp >= 600
                    ChoiceRow("Grid rows", Icons.Outlined.TableRows, if (big) (4..8).toList() else listOf(4, 5, 6, 7), settings.homeRows, { it.toString() }) {
                        put(Keys.homeRows, it)
                    }
                }
                item {
                    SwitchRow("App names on home screen", null, Icons.AutoMirrored.Outlined.Label, settings.homeLabels) { put(Keys.homeLabels, it) }
                }
                item {
                    ChoiceRow("Clock style", Icons.Outlined.Schedule, app.kite.launcher.data.ClockStyle.entries, settings.clockStyle, { it.label }) {
                        put(Keys.clockStyle, it.name)
                    }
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
                    SwitchRow("Suggested apps in dock", "Empty dock spots fill with apps you're likely to open", Icons.Outlined.AutoAwesome, settings.dockSuggestions) {
                        put(Keys.dockSuggestions, it)
                    }
                }
                item {
                    SwitchRow("Add new apps to home screen", "Newly installed apps get an icon in the first free spot", Icons.AutoMirrored.Outlined.AddToHomeScreen, settings.autoAddApps) {
                        put(Keys.autoAddApps, it)
                    }
                }
                item {
                    SwitchRow("Allow home screen rotation", "Rotate Fluid AI with your phone (big screens always rotate)", Icons.Outlined.ScreenRotation, settings.allowRotation) {
                        put(Keys.allowRotation, it)
                    }
                }
                item {
                    ClickRow("Add widgets", "Long-press an empty spot on the home screen → Widgets", Icons.Outlined.Widgets) {}
                }
            }
            section("drawer", "App drawer", "Columns, groups and your buddy", Icons.Outlined.GridView, open, query, onOpen = { open = it }) {
                item {
                    ChoiceRow("App drawer columns", Icons.Outlined.GridView, listOf(4, 5, 6), settings.drawerColumns, { it.toString() }) {
                        put(Keys.drawerColumns, it)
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
                    SwitchRow(
                        "Generated app groups",
                        "Fluid AI groups your apps (Social, Games, Money, Photos…) at the top of the app drawer",
                        Icons.Outlined.AutoAwesomeMosaic,
                        settings.autoGroups,
                    ) { put(Keys.autoGroups, it) }
                }
                item {
                    val buddyOn = app.kite.launcher.ui.mascot.anime.rememberDrawerBuddy()
                    SwitchRow(
                        "Buddy in the app drawer",
                        "Your buddy hangs from the camera while the drawer is open · tap, hold or grab and swing them",
                        Icons.Outlined.Face,
                        buddyOn,
                    ) { app.kite.launcher.ui.mascot.anime.BuddySettings.setDrawerBuddy(context, it) }
                }
                item {
                    val buddy = app.kite.launcher.ui.mascot.anime.rememberBuddy()
                    ChoiceRow(
                        "Your buddy",
                        Icons.Outlined.EmojiPeople,
                        app.kite.launcher.ui.mascot.anime.Buddy.entries,
                        buddy,
                        label = { it.label },
                    ) { app.kite.launcher.ui.mascot.anime.BuddySettings.setBuddy(context, it) }
                }
                if (app.kite.launcher.ui.mascot.anime.BuddySettings.drawerBuddy) item {
                    ChoiceRow(
                        "Your buddy's sound and vibration",
                        Icons.AutoMirrored.Outlined.VolumeUp,
                        app.kite.launcher.ui.mascot.anime.BuddyFeedback.entries,
                        app.kite.launcher.ui.mascot.anime.BuddySettings.feedback,
                        label = { it.label },
                    ) { app.kite.launcher.ui.mascot.anime.BuddySettings.setFeedback(context, it) }
                }
            }
            section("glance", "At a Glance & Today", "Weather, events, music, travel times", Icons.Outlined.WbSunny, open, query, onOpen = { open = it }) {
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
                        "Live updates",
                        if (settings.glanceLive && !mediaOn) "Needs notification access — tap to allow"
                        else "Directions, timers, deliveries, downloads and missed calls. Locked apps are left out.",
                        Icons.Outlined.Timer,
                        settings.glanceLive && mediaOn,
                    ) { checked ->
                        put(Keys.glanceLive, checked)
                        if (checked && !mediaOn) kite.media.openAccessSettings(context)
                    }
                }
                if (settings.weather && locationOn) item {
                    SwitchRow("Sun, air and tomorrow", "Strong sun, bad air, sunset and tomorrow's weather, when they matter", Icons.Outlined.WbTwilight, settings.glanceOutdoors) {
                        put(Keys.glanceOutdoors, it)
                    }
                }
                item {
                    SwitchRow(
                        "Travel times",
                        if (settings.trafficKey.isBlank()) "Estimated drive time to your next event and your commute (uses approximate location)"
                        else "Drive time to your next event and your commute (uses approximate location)",
                        Icons.Outlined.DirectionsCar,
                        settings.travelTimes && locationOn,
                    ) { checked ->
                        if (checked && !locationOn) travelPermission.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                        else put(Keys.travelTimes, checked)
                    }
                }
                if (settings.travelTimes) {
                    item {
                        ClickRow(
                            "Home address",
                            when {
                                settings.homeAddress.isBlank() -> "Not set — shown on weekday evenings"
                                settings.homePlace.isBlank() -> "Not verified — tap to pick the exact place · ${settings.homeAddress}"
                                else -> "✓ ${settings.homeAddress}"
                            },
                            Icons.Outlined.Home,
                        ) { pickingPlace = true }
                    }
                    item {
                        ClickRow(
                            "Work address",
                            when {
                                settings.workAddress.isBlank() -> "Not set — shown on weekday mornings"
                                settings.workPlace.isBlank() -> "Not verified — tap to pick the exact place · ${settings.workAddress}"
                                else -> "✓ ${settings.workAddress}"
                            },
                            Icons.Outlined.Work,
                        ) { pickingPlace = false }
                    }
                    item {
                        ClickRow(
                            "Live traffic",
                            if (settings.trafficKey.isBlank()) "Off, so drive times are an estimated range for the time of day. Add a free TomTom key for the real time."
                            else "On (TomTom)",
                            Icons.Outlined.Traffic,
                        ) { editing = Triple("TomTom API key", settings.trafficKey, Keys.trafficKey) }
                    }
                }
                item {
                    SwitchRow("Notification digest in Today", "Three lines about everything unread. Locked, hidden and Private Space apps are left out.", Icons.Outlined.Summarize, settings.todayDigest) {
                        put(Keys.todayDigest, it)
                    }
                }
            }
            section("focus", "Quiet mode & focus", "A calm home, pauses and work hours", Icons.Outlined.SelfImprovement, open, query, onOpen = { open = it }) {
                item {
                    SwitchRow("Quiet mode", "A calm home: what's next, a to-do list, a focus timer and your apps as words. Grey icons, no badges", Icons.Outlined.SelfImprovement, settings.quietMode) {
                        put(Keys.quietMode, it)
                    }
                }
                item {
                    ChoiceRow("Quiet mode clock", Icons.Outlined.Schedule, app.kite.launcher.data.QuietClockStyle.entries, settings.quietClock, { it.label }) {
                        put(Keys.quietClock, it.name)
                    }
                }
                item {
                    val userData by prefs.userData.collectAsStateWithLifecycle(UserData())
                    val installed by context.kite.apps.apps.collectAsStateWithLifecycle()
                    // Only apps still on the phone: an uninstalled app keeps its mark but there's nothing to pause.
                    val count = remember(userData.mindful, installed) { installed.map { it.key }.toSet().count { it in userData.mindful } }
                    ClickRow(
                        "Pause before opening",
                        when (count) {
                            0 -> "Take one slow breath before an app opens. Choose the apps"
                            1 -> "One breath first · 1 app"
                            else -> "One breath first · $count apps"
                        },
                        Icons.Outlined.SelfImprovement,
                    ) { showMindful = true }
                }
                item { WorkHoursSection(settings) }
                item {
                    SwitchRow(
                        "Context homes",
                        "Separate layouts for morning, work, evening and weekend, switched by time, work hours or home Wi-Fi. Each learns from how you arrange it.",
                        Icons.Outlined.Layers,
                        settings.contextHomes,
                    ) { put(Keys.contextHomes, it) }
                }
                if (settings.contextHomes) {
                    item {
                        val userData by prefs.userData.collectAsStateWithLifecycle(UserData())
                        val wifiSet = settings.homeNetwork.isNotBlank()
                        ClickRow(
                            if (wifiSet) "Home Wi-Fi is set" else "Use this Wi-Fi as home",
                            (userData.contextName?.let { "Showing your $it home now · " } ?: "") +
                                if (wifiSet) "Tap to replace it with the Wi-Fi you're on" else "On home Wi-Fi you never get the Work home",
                            Icons.Outlined.Wifi,
                        ) {
                            val print = app.kite.launcher.system.ContextHomes.wifiFingerprint(context)
                            if (print == null) app.kite.launcher.system.SystemActions.toast(context, "Connect to your home Wi-Fi first")
                            else {
                                put(Keys.homeNetwork, print)
                                app.kite.launcher.system.SystemActions.toast(context, "This Wi-Fi is now home")
                            }
                        }
                    }
                    item {
                        ClickRow("Relearn context homes", "Forget the saved layouts; each context starts again from your current home", Icons.Outlined.Restore) {
                            scope.launch { prefs.resetContexts() }
                            app.kite.launcher.system.SystemActions.toast(context, "Context homes will learn again from now")
                        }
                    }
                }
            }
            section("search", "Search & suggestions", "Contacts, web, suggested apps", Icons.Outlined.Search, open, query, onOpen = { open = it }) {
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
            }
            section("gestures", "Gestures & volume", "Swipe down, double-tap, volume panel", Icons.Outlined.Swipe, open, query, onOpen = { open = it }) {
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
            }
            section("privacy", "Privacy & app lock", "Hidden and locked apps, policy", Icons.Outlined.Lock, open, query, onOpen = { open = it }) {
                item {
                    val userData by prefs.userData.collectAsStateWithLifecycle(UserData())
                    val count = userData.locked.size
                    // Re-checked on every return to Settings: the screen lock may have been set or removed meanwhile.
                    var secure by remember { mutableStateOf(AppLock.canLock(context)) }
                    LifecycleResumeEffect(Unit) {
                        secure = AppLock.canLock(context)
                        onPauseOrDispose {}
                    }
                    val subtitle = when {
                        count == 0 -> "Ask for your fingerprint, face or PIN before an app opens"
                        !secure -> "Paused until you set a screen lock · ${if (count == 1) "1 app" else "$count apps"} on the list"
                        count == 1 -> "1 app locked"
                        else -> "$count apps locked"
                    }
                    ClickRow("App lock", subtitle, Icons.Outlined.Lock) {
                        showLocked = true
                    }
                }
                item {
                    val userData by prefs.userData.collectAsStateWithLifecycle(UserData())
                    ClickRow("Hidden apps", if (userData.hidden.isEmpty()) "None" else "${userData.hidden.size} hidden", Icons.Outlined.VisibilityOff) {
                        showHidden = true
                    }
                }
                item {
                    ClickRow("Privacy policy", "What stays on your phone, and what doesn't", Icons.Outlined.Lock) {
                        SystemActions.start(context, android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(SystemActions.PRIVACY_URL)))
                    }
                }
            }
            section("smart", "Smart features", "On-device AI and Linux mode", Icons.Outlined.AutoAwesome, open, query, onOpen = { open = it }) {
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
                item {
                    val nm = context.getSystemService(android.app.NotificationManager::class.java)
                    if (nm != null && !nm.isNotificationPolicyAccessGranted) {
                        ClickRow("Allow silence commands", "Lets \"silence my phone until my meeting ends\" turn on Do Not Disturb", Icons.Outlined.DoNotDisturbOn) {
                            app.kite.launcher.system.SystemActions.start(context, android.content.Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                        }
                    }
                }
                item {
                    ClickRow("Report an AI response", "Flag something Fluid AI wrote that was wrong or offensive", Icons.Outlined.Flag) {
                        showAiReport = true
                    }
                }
                item {
                    SwitchRow("Linux mode", "Turn the home screen into a desktop with a terminal and a live system monitor. Type exit to leave.", Icons.Outlined.Terminal, settings.linuxMode) {
                        put(Keys.linuxMode, it)
                    }
                }
            }
            section("backup", "Backup & reset", "Save, restore or start again", Icons.Outlined.Backup, open, query, onOpen = { open = it }) {
                item { BackupSection() }
                item {
                    ClickRow("Run setup again", "Home app, look, clock, widgets and apps", Icons.Outlined.Restore) {
                        scope.launch { prefs.put(app.kite.launcher.ui.setup.SetupKeys.setupDone, false); onBack() }
                    }
                }
                item {
                    ClickRow("Reset settings", "Back to the defaults; your home screen stays", Icons.Outlined.SettingsBackupRestore) { showReset = true }
                }
            }
            section("about", "About & updates", "Version, what's new", Icons.Outlined.Info, open, query, dot = unseenNews, onOpen = { open = it }) {
                updateRow()
                item {
                    // After an update the row carries a dot until you open it; nothing pops up over the home screen.
                    var unseen by remember { mutableStateOf(WhatsNew.pending(context) != null) }
                    ClickRow(
                        "What's new",
                        if (unseen) "New in ${BuildConfig.VERSION_NAME}" else "Changes in each version",
                        Icons.Outlined.NewReleases,
                        dot = unseen,
                    ) {
                        if (unseen) { WhatsNew.markSeen(context); unseen = false }
                        showChangelog = true
                    }
                }
                item {
                    ClickRow("Fluid AI Launcher ${BuildConfig.VERSION_NAME}", "Swipe up: apps · Swipe down: search · Long-press & drag: arrange", Icons.Outlined.Info) {}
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
    if (showMindful) MindfulAppsDialog(onDismiss = { showMindful = false })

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

    pickingPlace?.let { home ->
        AddressPicker(
            title = if (home) "Home address" else "Work address",
            currentLabel = if (home) settings.homeAddress else settings.workAddress,
            currentPlace = if (home) settings.homePlace else settings.workPlace,
            onSave = { label, lat, lng ->
                put(if (home) Keys.homeAddress else Keys.workAddress, label)
                put(if (home) Keys.homePlace else Keys.workPlace, String.format(java.util.Locale.US, "%.6f,%.6f", lat, lng))
            },
            onClear = {
                put(if (home) Keys.homeAddress else Keys.workAddress, "")
                put(if (home) Keys.homePlace else Keys.workPlace, "")
            },
            onDismiss = { pickingPlace = null },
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
                    } else if (userData.locked.isNotEmpty()) {
                        "App lock is paused: this phone has no screen lock (PIN, pattern or password), so there is nothing to check it's you against and locked apps open without asking. Set a screen lock and your ${userData.locked.size} locked ${if (userData.locked.size == 1) "app is" else "apps are"} guarded again straight away."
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

/** Pause before opening: every app with a switch, paused ones first, with a filter to find one quickly. */
@Composable
private fun MindfulAppsDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val kite = context.kite
    val scope = rememberCoroutineScope()
    val apps by kite.apps.apps.collectAsStateWithLifecycle()
    val userData by kite.prefs.userData.collectAsStateWithLifecycle(UserData())
    var filter by remember { mutableStateOf("") }
    // The apps paused when the list opened go first. Read once, so a row doesn't jump away as you switch it.
    // No rows until then: a list that re-sorts after it's shown keeps its scroll on the old first row, which
    // left the paused apps just above the top, out of sight.
    var pausedAtOpen by remember { mutableStateOf<Set<String>?>(null) }
    LaunchedEffect(Unit) { pausedAtOpen = kite.prefs.userData.first().mindful }
    val order = remember(apps, pausedAtOpen) {
        val paused = pausedAtOpen ?: return@remember emptyList()
        apps.filter { it.packageName != context.packageName }
            .distinctBy { it.key }
            .sortedWith(compareBy({ it.key !in paused }, { (userData.renamed[it.key] ?: it.label).lowercase() }))
    }
    val rows = remember(order, filter) {
        val q = filter.trim()
        if (q.isEmpty()) order else order.filter { (userData.renamed[it.key] ?: it.label).contains(q, ignoreCase = true) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pause before opening") },
        text = {
            Column {
                Text(
                    "These apps open after one slow breath, with how many times you've opened them today. You can still open them, just not on autopilot. Long-press any app and choose Pause first or No pause to change it there too.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = filter,
                    onValueChange = { filter = it },
                    singleLine = true,
                    placeholder = { Text("Find an app") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(4.dp))
                LazyColumn(Modifier.heightIn(max = 400.dp)) {
                    items(rows, key = { it.key }) { app ->
                        val on = app.key in userData.mindful
                        val name = userData.renamed[app.key] ?: app.label
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { scope.launch { kite.prefs.setMindful(app.key, !on) } }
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
                            LiquidSwitch(on, onCheckedChange = { scope.launch { kite.prefs.setMindful(app.key, it) } })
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

/** A group of settings behind one heading; tap it to open or close. A search looks inside every group, open or not. */
private fun androidx.compose.foundation.lazy.LazyListScope.section(
    id: String,
    title: String,
    blurb: String,
    icon: ImageVector,
    open: String?,
    query: String,
    dot: Boolean = false,
    onOpen: (String?) -> Unit,
    rows: androidx.compose.foundation.lazy.LazyListScope.() -> Unit,
) {
    val searching = query.isNotBlank()
    if (!searching) {
        item(key = "section-$id") {
            SectionCard(title, blurb, icon, id == open, dot, Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null)) { onOpen(if (id == open) null else id) }
        }
    }
    if (searching || id == open) rows()
    if (!searching && id == open) item { androidx.compose.foundation.layout.Spacer(Modifier.size(10.dp)) }
}

@Composable
private fun SectionCard(title: String, blurb: String, icon: ImageVector, open: Boolean, dot: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val turn by androidx.compose.animation.core.animateFloatAsState(if (open) 180f else 0f, androidx.compose.animation.core.spring(dampingRatio = 0.8f, stiffness = 400f), label = "chevron")
    ListItem(
        headlineContent = { Text(title, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, color = if (open) cs.primary else cs.onSurface) },
        supportingContent = { Text(blurb) },
        leadingContent = { IconBadge(icon, title) },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (dot) {
                    androidx.compose.foundation.layout.Box(Modifier.size(8.dp).background(cs.primary, androidx.compose.foundation.shape.CircleShape))
                    androidx.compose.foundation.layout.Spacer(Modifier.size(8.dp))
                }
                Icon(androidx.compose.material.icons.Icons.Rounded.KeyboardArrowDown, contentDescription = null, tint = cs.onSurfaceVariant, modifier = Modifier.graphicsLayer { rotationZ = turn })
            }
        },
        colors = androidx.compose.material3.ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
        modifier = modifier
            .settingsTile()
            .clickable(onClickLabel = if (open) "Close" else "Open", onClick = onClick)
            .semantics {
                heading()
                stateDescription = if (open) "Open" else "Closed"
            },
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
private fun ClickRow(title: String, subtitle: String?, icon: ImageVector, dot: Boolean = false, onClick: () -> Unit) {
    if (!settingsMatch(title, subtitle)) return
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = subtitle?.let { { Text(it) } },
        leadingContent = { IconBadge(icon, title) },
        trailingContent = {
            // A quiet "something new here" mark, instead of a pop-up over the home screen.
            if (dot) androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.foundation.layout.Box(
                    Modifier.size(8.dp).background(MaterialTheme.colorScheme.primary, androidx.compose.foundation.shape.CircleShape),
                )
                androidx.compose.foundation.layout.Spacer(Modifier.size(8.dp))
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
            } else Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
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
        // One joined bar while every word fits in its share of it; otherwise chips that wrap, so nothing is cut off.
        if (options.size <= 4 && options.maxOf { label(it).length } <= 22 / options.size) SingleChoiceSegmentedButtonRow(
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
        } else androidx.compose.foundation.layout.FlowRow(
            Modifier.fillMaxWidth().padding(start = 56.dp, top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            options.forEach { option ->
                androidx.compose.material3.FilterChip(selected = option == selected, onClick = { onSelect(option) }, label = { Text(label(option), maxLines = 1) })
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

private tailrec fun android.content.Context.findActivity(): android.app.Activity? = when (this) {
    is android.app.Activity -> this
    is android.content.ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** Backup & restore: a file you keep, a daily copy in a folder of your choice, and widgets waiting to come back. */
@Composable
private fun BackupSection() {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var candidate by remember { mutableStateOf<BackupFile?>(null) }
    var folder by remember { mutableStateOf<Backup.Folder?>(null) }
    LaunchedEffect(Unit) {
        folder = withContext(Dispatchers.IO) {
            WidgetRestore.load(context)
            Backup.folder(context)
        }
    }
    val waiting by WidgetRestore.pending.collectAsStateWithLifecycle()

    // Android's own "Allow Fluid AI to create widgets?" prompt, one widget at a time.
    val bindWait = remember { arrayOfNulls<CompletableDeferred<Boolean>>(1) }
    val bindPrompt = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        bindWait[0]?.complete(r.resultCode == android.app.Activity.RESULT_OK)
        bindWait[0] = null
    }
    val ask: suspend (android.content.Intent) -> Boolean = { intent ->
        val wait = CompletableDeferred<Boolean>()
        bindWait[0] = wait
        try {
            bindPrompt.launch(intent)
            wait.await()
        } catch (e: android.content.ActivityNotFoundException) {
            bindWait[0] = null
            false
        }
    }

    val createFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(Backup.MIME)) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = "Backing up…"
            val ok = Backup.backupTo(context, uri)
            busy = null
            SystemActions.toast(context, if (ok) "Backup saved" else "Couldn't save the backup")
        }
    }
    val openFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = "Reading backup…"
            try {
                candidate = Backup.open(context, uri)
            } catch (e: BackupException) {
                problem = e.message
            } catch (e: Exception) {
                problem = "Couldn't read that file."
            }
            busy = null
        }
    }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = "Saving a copy…"
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    Backup.setFolder(context, tree)
                    Backup.copyToFolder(context)
                }.getOrDefault(false)
            }
            folder = withContext(Dispatchers.IO) { Backup.folder(context) }
            busy = null
            SystemActions.toast(context, if (ok) "A copy is now kept in ${folder?.name ?: "that folder"}" else "Couldn't save to that folder")
        }
    }

    Column {
        ClickRow("Back up now", "Save your home screen, settings, icons and wallpaper to a file", Icons.Outlined.Backup) {
            if (busy == null) createFile.launch(Backup.suggestedName())
        }
        ClickRow("Restore from file", "Bring back a saved setup", Icons.Outlined.SettingsBackupRestore) {
            if (busy == null) openFile.launch(arrayOf("*/*"))
        }
        val f = folder
        SwitchRow(
            "Keep a copy in a folder",
            when {
                f == null -> "Refresh a backup in a folder you pick, once a day"
                f.last > 0 -> "In ${f.name} · updated ${android.text.format.DateUtils.getRelativeTimeSpanString(f.last)}"
                else -> "In ${f.name}"
            },
            Icons.Outlined.FolderCopy,
            f != null,
        ) { on ->
            if (busy != null) return@SwitchRow
            if (on) {
                runCatching { pickFolder.launch(null) }
            } else {
                folder = null
                scope.launch(Dispatchers.IO) { Backup.setFolder(context, null) }
            }
        }
        if (waiting.isNotEmpty()) {
            val n = waiting.size
            ClickRow("Restore widgets", if (n == 1) "1 widget is waiting to come back" else "$n widgets are waiting to come back", Icons.Outlined.Widgets) {
                if (busy != null) return@ClickRow
                scope.launch {
                    busy = "Restoring widgets…"
                    val back = runCatching { WidgetRestore.restorePending(context, ask) }.getOrDefault(0)
                    busy = null
                    SystemActions.toast(
                        context,
                        when (back) {
                            0 -> "Install the widgets' apps first, then try again"
                            1 -> "1 widget is back"
                            else -> "$back widgets are back"
                        },
                    )
                }
            }
        }
        if (LocalSettingsQuery.current.isBlank()) {
            Text(
                "Android also saves your setup to your Google account, so reinstalling Fluid AI brings it back. API keys are never included.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 30.dp, end = 24.dp, top = 8.dp, bottom = 4.dp),
            )
        }
    }

    busy?.let { message ->
        AlertDialog(
            onDismissRequest = {},
            confirmButton = {},
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.CircularProgressIndicator(Modifier.size(24.dp))
                    Text(message, modifier = Modifier.padding(start = 16.dp))
                }
            },
        )
    }
    problem?.let { message ->
        AlertDialog(
            onDismissRequest = { problem = null },
            title = { Text("Can't restore") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { problem = null }) { Text("OK") } },
        )
    }
    candidate?.let { backup ->
        val s = backup.summary
        val saved = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date(s.created))
        val details = buildString {
            append("Saved $saved on ${s.device}")
            if (s.appVersion.isNotBlank()) append(" (Fluid AI ${s.appVersion})")
            append(".\n\n• ${s.settings} settings")
            append("\n• ${s.pages} home ${if (s.pages == 1) "page" else "pages"}, ${s.homeItems} items")
            if (s.widgets > 0) append(", ${s.widgets} ${if (s.widgets == 1) "widget" else "widgets"}")
            if (s.customIcons > 0) append("\n• ${s.customIcons} custom ${if (s.customIcons == 1) "icon" else "icons"}")
            if (s.wallpaper) append("\n• Wallpaper")
            if (s.hiddenApps > 0) append("\n• ${s.hiddenApps} hidden ${if (s.hiddenApps == 1) "app" else "apps"}")
            append("\n\nThis replaces your current home screen and settings. Fluid AI restarts to finish.")
            if (backup.widgets.isNotEmpty()) append(" Widgets from other apps may ask to be allowed back.")
            if (s.otherVersion && s.appVersion.isNotBlank()) append("\n\nMade with a different version; your settings are carried over.")
        }
        AlertDialog(
            onDismissRequest = { candidate = null },
            icon = { Icon(Icons.Outlined.SettingsBackupRestore, contentDescription = null) },
            title = { Text("Restore this backup?") },
            text = { Text(details) },
            confirmButton = {
                TextButton(onClick = {
                    candidate = null
                    val act = activity ?: return@TextButton
                    fun run() = scope.launch {
                        busy = "Restoring…"
                        try {
                            val bound = WidgetRestore.bindForRestore(context, backup.widgets, ask)
                            Backup.restore(act, backup, bound.ids, bound.configure)
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            busy = null
                            problem = (e as? BackupException)?.message ?: "Couldn't restore. Nothing was changed."
                        }
                    }
                    // A restore replaces the locked-apps list too, so it could quietly unlock everything. While any
                    // app is locked, it takes the same fingerprint, face or PIN as removing a lock; no unlock, no restore.
                    if (AppLock.locked.value.isEmpty()) {
                        run()
                    } else {
                        AppLock.authenticate(act, "Restore a backup") { ok ->
                            if (ok) {
                                run()
                            } else {
                                SystemActions.toast(context, "Not restored — app lock wasn't unlocked")
                            }
                        }
                    }
                }) { Text("Restore") }
            },
            dismissButton = { TextButton(onClick = { candidate = null }) { Text("Cancel") } },
        )
    }
}
