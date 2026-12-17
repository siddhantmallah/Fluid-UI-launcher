package app.kite.launcher.ui

import app.kite.launcher.ui.fluid.blurPx
import app.kite.launcher.ui.fluid.glassSource
import app.kite.launcher.ui.fluid.FluidSensors
import app.kite.launcher.ui.fluid.FluidSensorEffect
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.activity.compose.rememberLauncherForActivityResult
import app.kite.launcher.ui.components.peakRefreshRate
import android.app.ActivityOptions
import android.app.WallpaperColors
import android.app.WallpaperManager
import android.appwidget.AppWidgetProviderInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kite.launcher.AppItem
import app.kite.launcher.LauncherViewModel
import app.kite.launcher.data.HomeItem
import app.kite.launcher.data.ProfileKind
import app.kite.launcher.data.SwipeDownAction
import app.kite.launcher.system.SystemActions
import app.kite.launcher.ui.components.AppIcon
import app.kite.launcher.ui.drawer.AppDrawer
import app.kite.launcher.ui.drawer.DrawerController
import app.kite.launcher.ui.home.DragPayload
import app.kite.launcher.ui.home.DragState
import app.kite.launcher.ui.home.DropTarget
import app.kite.launcher.ui.home.HomeActions
import app.kite.launcher.ui.home.HomeGeometry
import app.kite.launcher.ui.home.HomeScreen
import app.kite.launcher.ui.home.homeGestures
import app.kite.launcher.ui.home.isApp
import app.kite.launcher.ui.home.isFolder
import app.kite.launcher.ui.menu.AppMenuSheet
import app.kite.launcher.ui.menu.HomeMenuSheet
import app.kite.launcher.ui.menu.MenuSource
import app.kite.launcher.ui.menu.MenuTarget
import app.kite.launcher.ui.menu.RenameDialog
import app.kite.launcher.ui.search.SearchScreen
import app.kite.launcher.ui.theme.KiteTheme
import app.kite.launcher.ui.widgets.WidgetPicker
import android.content.pm.ActivityInfo
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import app.kite.launcher.data.AppEntry
import app.kite.launcher.data.ItemType
import app.kite.launcher.kite
import app.kite.launcher.ui.components.LocalBadges
import app.kite.launcher.ui.components.LocalDotStyle
import app.kite.launcher.ui.home.FolderPopup
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.withFrameNanos
import app.kite.launcher.data.WallpaperStore
import app.kite.launcher.ui.fluid.KiteWallpaper
import app.kite.launcher.ui.fluid.LocalUnfurl
import app.kite.launcher.ui.home.Hover
import app.kite.launcher.ui.home.Settle
import app.kite.launcher.ui.home.readHover
import app.kite.launcher.ui.home.toPlan
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.pager.rememberPagerState
import app.kite.launcher.PlacedItem
import app.kite.launcher.data.Settings
import app.kite.launcher.ui.fluid.gooEffect
import app.kite.launcher.ui.home.AppPickerDialog
import app.kite.launcher.ui.home.FolderIcon
import app.kite.launcher.ui.home.PauseRequest
import kotlinx.coroutines.launch
import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.material3.TextButton
import androidx.compose.runtime.key
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import androidx.compose.ui.graphics.Color
import app.kite.launcher.ui.fluid.AuroraBackdrop
import app.kite.launcher.ui.fluid.LiquidAppMenu
import app.kite.launcher.ui.fluid.LiquidDrop
import app.kite.launcher.ui.fluid.LocalFluid
import app.kite.launcher.ui.fluid.LongPressAnchor
import app.kite.launcher.ui.fluid.gooSupported
import app.kite.launcher.ui.fluid.rememberCameraDrop
import app.kite.launcher.ui.menu.GroupPickerDialog
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.CancellationException
import kotlin.math.roundToInt
import app.kite.launcher.ui.adaptive.unfoldReveal

/** The full-screen wallpaper picker, opened from the home menu or the setup wizard. */
object WallpaperPickerHost {
    val open = mutableStateOf(false)
}

/** Full-screen pages over the home (setup, wallpapers) set this so the home doesn't recolour the status bar under them. */
object BarOverride {
    val light = mutableStateOf<Boolean?>(null)
}

/** [onAddWidget] binds (and configures) a widget via the activity, then places it. */
@Composable
fun LauncherRoot(vm: LauncherViewModel, onAddWidget: (AppWidgetProviderInfo, Int, Int, app.kite.launcher.data.Spot?) -> Unit) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val notifications by context.kite.notifications.byApp.collectAsStateWithLifecycle()
    val badges = remember(notifications) {
        { entry: AppEntry -> notifications[context.kite.notifications.keyOf(entry.packageName, entry.user)]?.sumOf { it.count } ?: 0 }
    }
    // Fluid motion (goo, unfurl, liquid edges) stands down when the phone's animations are off.
    val reducedMotion = app.kite.launcher.ui.components.rememberReducedMotion()
    KiteTheme(settings) {
        CompositionLocalProvider(
            LocalBadges provides badges,
            LocalDotStyle provides settings.dotStyle,
            LocalFluid provides (settings.fluidDesign && !reducedMotion),
        ) {
            // Opening a foldable: the home screen comes into focus as the big screen opens.
            Box(Modifier.fillMaxSize().unfoldReveal()) {
                LauncherContent(vm, onAddWidget)
                // First-run setup over the home screen; "Run setup again" in Settings brings it back.
                var setupClosed by remember { mutableStateOf(false) }
                LaunchedEffect(settings.setupDone) { if (!settings.setupDone) setupClosed = false }
                val photoPicker = androidx.activity.compose.rememberLauncherForActivityResult(
                    androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia(),
                ) { uri ->
                    if (uri != null) app.kite.launcher.data.WallpaperStore.apply(context, uri) { ok ->
                        if (!ok) app.kite.launcher.system.SystemActions.toast(context, "Couldn't read that picture")
                    }
                }
                AnimatedVisibility(
                    visible = !settings.setupDone && !setupClosed,
                    enter = fadeIn(tween(300)),
                    exit = fadeOut(tween(450)) + androidx.compose.animation.scaleOut(targetScale = 1.04f),
                ) {
                    app.kite.launcher.ui.setup.SetupWizard(
                        vm,
                        onPickWallpaper = { WallpaperPickerHost.open.value = true },
                        onDone = { setupClosed = true },
                        initialClockStyle = settings.clockStyle.name,
                    )
                }
                AnimatedVisibility(
                    visible = WallpaperPickerHost.open.value,
                    enter = fadeIn(tween(260)) + androidx.compose.animation.scaleIn(initialScale = 0.96f),
                    exit = fadeOut(tween(220)),
                ) {
                    app.kite.launcher.ui.wallpaper.WallpaperPicker(
                        onDismiss = { WallpaperPickerHost.open.value = false },
                        onPickPhoto = {
                            WallpaperPickerHost.open.value = false
                            photoPicker.launch(
                                androidx.activity.result.PickVisualMediaRequest(
                                    androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly,
                                ),
                            )
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun LauncherContent(vm: LauncherViewModel, onAddWidget: (AppWidgetProviderInfo, Int, Int, app.kite.launcher.data.Spot?) -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val activity = LocalActivity.current
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    val settings by vm.settings.collectAsStateWithLifecycle()
    val workspace by vm.workspace.collectAsStateWithLifecycle()
    val dock by vm.dock.collectAsStateWithLifecycle()
    val apps by vm.visibleApps.collectAsStateWithLifecycle()
    val allApps by vm.apps.collectAsStateWithLifecycle()
    val profiles by vm.profiles.collectAsStateWithLifecycle()

    val drawer = remember { DrawerController(scope) }
    drawer.flingThreshold = with(density) { 400.dp.toPx() }
    val drag = remember { DragState() }
    val geometry = remember { HomeGeometry() }

    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf<MenuTarget?>(null) }
    var homeMenu by remember { mutableStateOf(false) }
    val minute by app.kite.launcher.ui.home.rememberMinuteTicker()
    // On your home Wi-Fi you're not at work, whatever the clock says (the same rule context homes use).
    val atHome by androidx.compose.runtime.produceState<Boolean?>(null, minute, settings.homeNetwork) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            app.kite.launcher.system.ContextHomes.isAtHome(context, settings)
        }
    }
    val workNow = remember(minute, settings, atHome) { app.kite.launcher.system.WorkHours.isNow(settings) && atHome != true }
    val focusAtWork = workNow && settings.workFocus
    var widgetPicker by remember { mutableStateOf(false) }
    /** Package whose widgets the picker is showing (from the app's long-press menu), or null for all. */
    var widgetPickerApp by remember { mutableStateOf<AppItem?>(null) }
    /** App whose icon is being changed ("Icon" in the long-press menu). */
    var iconFor by remember { mutableStateOf<AppItem?>(null) }
    var placing by remember { mutableStateOf<app.kite.launcher.ui.home.WidgetPlacementRequest?>(null) }
    // After "Add here", stay on that page while the new widget is saved (instead of the pager shrinking back).
    var placedPage by remember { mutableStateOf<Int?>(null) }
    var a11yPrompt by remember { mutableStateOf(false) }

    var renaming by remember { mutableStateOf<AppItem?>(null) }
    var resizingId by remember { mutableStateOf<Long?>(null) }
    var openFolderId by remember { mutableStateOf<Long?>(null) }
    var folderOrigin by remember { mutableStateOf<Rect?>(null) }
    var openDockFolder by remember { mutableStateOf<Int?>(null) }
    // How far the open folder (home, dock or drawer group) has grown out of its icon; the blur behind follows it.
    val folderReveal = remember { Animatable(0f) }
    val floating = remember { app.kite.launcher.ui.fluid.FloatingGlass() }
    // Dragging an app out of a folder or menu brings the home screen back, and it stays back.
    val undragged = animateFloatAsState(if (drag.active) 0f else 1f, tween(140), label = "undragged")
    // How much of what's behind an open folder or menu is gone.
    val covered = remember {
        { if (!floating.soft) 0f else maxOf(folderReveal.value, floating.menu.value).coerceIn(0f, 1f) * undragged.value }
    }
    var addAppsTo by remember { mutableStateOf<Pair<String, Any>?>(null) } // ("folder", HomeItem) or ("group", id)

    // ---- Home pages: count follows the layout, plus a spare page to drop onto while dragging ----
    val homePages = remember(workspace) { (workspace.maxOfOrNull { it.item.page } ?: 0) + 1 }
    // The spare page stays while a dropped icon is still flying into place: the drag has ended by then but the
    // saved layout (with the new page) hasn't arrived, and dropping the spare page early jumped back a page.
    val pager = rememberPagerState { homePages + if (drag.active || drag.settle != null || placing != null || placedPage != null) 1 else 0 }
    LaunchedEffect(placedPage, homePages) {
        val p = placedPage ?: return@LaunchedEffect
        if (p < homePages) {
            pager.scrollToPage(p)
            placedPage = null
        } else {
            kotlinx.coroutines.delay(8000) // the widget was never added (e.g. its setup was cancelled)
            placedPage = null
        }
    }
    LaunchedEffect(pager) { snapshotFlow { pager.currentPage }.collect { geometry.currentPage = it } }
    // Pages always come to rest on a whole page. A swipe cut short (say by a drawer or search gesture taking
    // over) could leave the pager a few dozen pixels off, and the next page then peeked in as a thin strip at
    // the screen edge. Tries once per stop, so a position the pager can't reach (two-pane layouts) never loops.
    LaunchedEffect(pager) {
        var snap: kotlinx.coroutines.Job? = null
        var gaveUp = false
        // Busy = scrolling, or an icon drag / drop in flight (they move the pages themselves).
        // Also watches the offset itself, so a page left off by a relayout (no swipe at all) is caught too.
        snapshotFlow {
            (pager.isScrollInProgress || drag.active || drag.settle != null) to
                (kotlin.math.abs(pager.currentPageOffsetFraction) >= 0.001f)
        }.collect { (scrolling, off) ->
            val snapping = snap?.isActive == true
            if (scrolling) {
                if (!snapping) gaveUp = false // a real swipe: worth trying again when it stops
                return@collect
            }
            if (snapping || gaveUp || !off) return@collect
            // Its own job: a finger taking over cancels the settle, not this watcher.
            snap = launch {
                pager.animateScrollToPage(pager.currentPage)
                if (kotlin.math.abs(pager.currentPageOffsetFraction) >= 0.001f) gaveUp = true
            }
        }
    }
    // Wallpaper glides with the pages, like Pixel.
    LaunchedEffect(pager, view) {
        val wm = WallpaperManager.getInstance(context)
        snapshotFlow { (pager.currentPage + pager.currentPageOffsetFraction) to pager.pageCount }.collect { (position, count) ->
            val token = view.windowToken ?: return@collect
            runCatching {
                if (count > 1) {
                    wm.setWallpaperOffsetSteps(1f / (count - 1), 1f)
                    wm.setWallpaperOffsets(token, (position / (count - 1)).coerceIn(0f, 1f), 0.5f)
                } else {
                    wm.setWallpaperOffsetSteps(0f, 1f)
                    wm.setWallpaperOffsets(token, 0.5f, 0.5f)
                }
            }
        }
    }
    // Read what the finger means (merge vs make room). Merging answers at once; making room waits a beat
    // so icons don't shuffle while you're just passing over them.
    val iconLift = with(density) { if (settings.homeLabels) 11.dp.toPx() else 0f }
    LaunchedEffect(drag.active) {
        if (!drag.active) return@LaunchedEffect
        snapshotFlow {
            // Read again when a page flip lands under a finger that's holding still.
            geometry.currentPage
            pager.isScrollInProgress
            drag.readHover(geometry, workspace.map { it.item }, iconLift)
        }
            .distinctUntilChanged { a, b ->
                a?.cell == b?.cell && a?.mergeWith?.id == b?.mergeWith?.id && a?.stackWith?.id == b?.stackWith?.id && a?.displaced == b?.displaced
            }
            .collectLatest { h ->
                if (h != null && h.displaced.isNotEmpty()) kotlinx.coroutines.delay(110)
                // Stacking too, so a widget carried across others doesn't flash "Stack" on each one.
                if (h?.stackWith != null) kotlinx.coroutines.delay(150)
                // Merging needs a brief hover too, so sweeping across icons doesn't flash folder previews.
                if (h?.mergeWith != null) kotlinx.coroutines.delay(130)
                if (h != null && (drag.hover?.displaced != h.displaced || drag.hover?.mergeWith != h.mergeWith)) {
                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                }
                drag.hover = h
            }
    }

    // While dragging, holding near the left/right edge flips to the neighbouring page.
    LaunchedEffect(drag.active) {
        if (!drag.active) return@LaunchedEffect
        val edge = with(density) { 22.dp.toPx() } // measured from the screen edge, so the last column never flips
        var heldSide = 0
        var since = 0L
        while (drag.active) {
            val pos = drag.position
            val ws = geometry.workspace
            val side = when {
                pos.y !in ws.top..ws.bottom -> 0
                pos.x < edge -> -1
                pos.x > view.width - edge -> 1
                else -> 0
            }
            val now = System.currentTimeMillis()
            if (side != heldSide) {
                heldSide = side
                since = now
            } else if (side != 0 && now - since > 500) {
                val target = pager.currentPage + side
                if (target in 0 until pager.pageCount) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    pager.animateScrollToPage(target, animationSpec = tween(240, easing = androidx.compose.animation.core.FastOutSlowInEasing))
                }
                // animateScrollToPage returns once the page has landed; the next flip needs another full dwell.
                since = System.currentTimeMillis() + 250
            }
            kotlinx.coroutines.delay(40)
        }
    }
    var openGroupId by remember { mutableStateOf<String?>(null) }
    var openGroupFrom by remember { mutableStateOf<Rect?>(null) }
    var groupPicker by remember { mutableStateOf<MenuTarget?>(null) }
    val suggestions by vm.suggestions.collectAsStateWithLifecycle()
    val drawerGroups by vm.drawerGroups.collectAsStateWithLifecycle()
    val fluid = LocalFluid.current


    // "What's new" no longer pops up over the home screen after an update: Settings › What's new carries a dot.

    // ---- Kite-drawn wallpaper (pans with pages on every phone, incl. Samsung) ----
    val ownWallpaper by WallpaperStore.image.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { WallpaperStore.load(context) }
    // Contrast-aware icons: read the system wallpaper's brightness (when allowed) now and whenever it changes.
    DisposableEffect(settings.contrastIcons, ownWallpaper == null) {
        val wm = WallpaperManager.getInstance(context)
        val listener = WallpaperManager.OnColorsChangedListener { _, which ->
            if (which and WallpaperManager.FLAG_SYSTEM != 0) scope.launch { app.kite.launcher.data.WallpaperLuma.loadSystem(context) }
        }
        val watch = settings.contrastIcons && ownWallpaper == null && Build.VERSION.SDK_INT >= 27
        if (watch) {
            scope.launch { app.kite.launcher.data.WallpaperLuma.loadSystem(context) }
            runCatching { wm.addOnColorsChangedListener(listener, Handler(Looper.getMainLooper())) }
        }
        onDispose { if (watch) runCatching { wm.removeOnColorsChangedListener(listener) } }
    }

    // ---- Unfurl: coming back from an app, the home screen springs back in from the middle ----
    val unfurl = remember { Animatable(1f) }
    val unfurlValue = remember { { unfurl.value } }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        var away = false
        var pending = false
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> away = true
                // Collapse as soon as we're coming back (hidden under the closing app)…
                androidx.lifecycle.Lifecycle.Event.ON_START -> if (away) {
                    away = false
                    pending = true
                    scope.launch { unfurl.snapTo(0f) }
                }
                // …and unfurl once the app window is mostly out of the way, so you actually see it.
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> if (pending) {
                    pending = false
                    scope.launch {
                        kotlinx.coroutines.delay(30)
                        unfurl.animateTo(1f, spring(dampingRatio = 0.86f, stiffness = 520f))
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // ---- Fluid: wallpaper blur behind the drawer, search and menus (Android 12+) ----
    val blurOk = rememberCrossWindowBlur()
    val searchReveal = remember { Animatable(0f) }
    LaunchedEffect(searchOpen) {
        if (searchOpen) searchReveal.animateTo(1f, spring(dampingRatio = 0.88f, stiffness = 420f))
        else searchReveal.animateTo(0f, tween(160))
    }
    // Quiet mode is all text, so the picture behind it goes soft and dim: thin words were lost on a busy wallpaper.
    val quietCalm = androidx.compose.animation.core.animateFloatAsState(
        if (settings.quietMode) 1f else 0f, androidx.compose.animation.core.tween(400), label = "quietCalm",
    )
    // Dark labels only in light mode: in dark mode the wallpaper is dimmed and labels stay white.
    val lightTheme = !app.kite.launcher.ui.theme.isDarkTheme(settings) && !androidx.compose.foundation.isSystemInDarkTheme()
    val darkText = rememberWallpaperPrefersDarkText() && lightTheme
    val quietInk = app.kite.launcher.ui.home.rememberQuietInk(settings.quietMode, darkText, lightTheme)
    val maxBlur = with(density) { 48.dp.toPx() }
    // The home screen's alpha is 0 here (see its graphicsLayer below), so its live widgets may rest.
    val homeHidden = remember { { drawer.progress >= 1f || searchReveal.value >= 1f } }
    val homeAtRest = remember { { drawer.progress == 0f && searchReveal.value == 0f && unfurl.value == 1f } }
    val drawsOwnWallpaper = ownWallpaper != null
    LaunchedEffect(fluid || settings.quietMode, blurOk, drawsOwnWallpaper) {
        val w = activity?.window ?: return@LaunchedEffect
        if (Build.VERSION.SDK_INT < 31) return@LaunchedEffect
        // Kite blurs its own wallpaper layer, so the (costlier) window blur is only for the system wallpaper.
        if (!(fluid || settings.quietMode) || !blurOk || drawsOwnWallpaper) {
            runCatching { w.setBackgroundBlurRadius(0) }
            return@LaunchedEffect
        }
        snapshotFlow {
            val overlay = 0.85f * maxOf(folderReveal.value, floating.menu.value).coerceIn(0f, 1f) * undragged.value
            val amount = maxOf(maxOf(drawer.progress, searchReveal.value.coerceIn(0f, 1f), overlay), 0.5f * quietCalm.value)
            ((amount * maxBlur) / 4f).roundToInt() * 4
        }.distinctUntilChanged().collect { radius -> runCatching { w.setBackgroundBlurRadius(radius) } }
    }
    // Panels are see-through glass when the wallpaper can be blurred, solid otherwise (e.g. battery saver).
    val glass = app.kite.launcher.ui.fluid.LocalGlass.current
    val panelAlpha = when {
        fluid && FluidSensors.bright -> 0.9f // direct sunlight: more solid glass, still readable
        fluid && (blurOk || (drawsOwnWallpaper && Build.VERSION.SDK_INT >= 31)) -> 0.62f * glass.panelScale
        glass.on -> 0.97f * (0.55f + 0.45f * glass.panelScale)
        else -> 0.97f
    }

    floating.soft = fluid && (blurOk || drawsOwnWallpaper) && Build.VERSION.SDK_INT >= 31
    // A menu that went away without its animation (a drag began, Home was pressed): the home screen eases back.
    LaunchedEffect(menu == null && !homeMenu) { if (menu == null && !homeMenu) floating.menu.animateTo(0f, tween(140)) }

    // Pixel keeps the home screen in portrait unless you allow rotation (big screens always rotate).
    val smallestWidth = LocalConfiguration.current.smallestScreenWidthDp
    LaunchedEffect(settings.allowRotation, smallestWidth) {
        activity?.requestedOrientation = if (settings.allowRotation || smallestWidth >= 600) {
            ActivityInfo.SCREEN_ORIENTATION_FULL_USER
        } else {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }
    val lensIntent = remember { SystemActions.lensIntent(context) }

    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    LaunchedEffect(vm) {
        vm.homeEvents.collect { animate ->
            keyboard?.hide()
            WallpaperPickerHost.open.value = false
            searchOpen = false
            menu = null
            homeMenu = false
            widgetPicker = false
            placing = null
            resizingId = null
            openFolderId = null
            openGroupId = null
            groupPicker = null
            addAppsTo = null
            openDockFolder = null
            if (animate) {
                drawer.animateTo(0f)
                if (drawer.progress == 0f && pager.currentPage != 0) scope.launch { pager.animateScrollToPage(0) }
            } else {
                drawer.snapTo(0f)
                scope.launch { pager.scrollToPage(0) }
            }
        }
    }

    val drawerVisible by remember { derivedStateOf { drawer.progress > 0f } }
    val drawerMostlyOpen by remember { derivedStateOf { drawer.progress > 0.5f } }

    // ---- Sensors: tilt parallax, sunlight-readable glass, shake to undo (paused under the drawer/search) ----
    FluidSensorEffect(
        enabled = fluid && settings.motionSensors,
        paused = drawerMostlyOpen || searchOpen,
        onShake = {
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            vm.undoLast()
        },
    )

    // System bar icons: match the wallpaper on home, the theme on panels.
    val panelIsLight = MaterialTheme.colorScheme.surface.luminance() > 0.5f
    val lightBars = BarOverride.light.value ?: if (searchOpen || drawerMostlyOpen) panelIsLight else if (settings.quietMode) !quietInk.light else darkText
    val window = activity?.window
    if (window != null) {
        SideEffect {
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = lightBars
                isAppearanceLightNavigationBars = lightBars
            }
        }
    }

    var pausing by remember { mutableStateOf<PauseRequest?>(null) }

    fun openApp(app: AppItem, bounds: Rect?, pause: Boolean) {
        // Pause before distracting apps: a breath and today's count first, then the app.
        if (pause && app.mindful) {
            scope.launch { pausing = PauseRequest(app, bounds, vm.countMindfulOpen(app)) }
            return
        }
        val profile = profiles.firstOrNull { it.user == app.entry.user }
        if (profile?.quiet == true) {
            if (!vm.repo.setQuietMode(profile.user, false)) {
                SystemActions.toast(context, "Set Fluid AI as your home app to turn on ${profile.kind.title.lowercase()} apps")
            }
            return
        }
        val rect = bounds?.let {
            android.graphics.Rect(it.left.roundToInt(), it.top.roundToInt(), it.right.roundToInt(), it.bottom.roundToInt())
        }
        val options = rect?.let { ActivityOptions.makeScaleUpAnimation(view, it.left, it.top, it.width(), it.height()).toBundle() }
        if (vm.repo.launch(app.entry, rect, options)) {
            vm.recordLaunch(app)
        } else {
            SystemActions.toast(context, "Can't open ${app.label}")
            vm.refreshApps()
        }
    }

    fun launchApp(app: AppItem, bounds: Rect?) = openApp(app, bounds, pause = true)

    // Google Lens: Google only lets its own apps open the live Lens camera, so Kite takes the photo with
    // your camera and hands it to Lens (the standalone Lens app, when installed, opens directly).
    val lensPhoto = remember { mutableStateOf<android.net.Uri?>(null) }
    val lensCapture = rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.TakePicture()) { taken ->
        val photo = lensPhoto.value
        if (taken && photo != null && !SystemActions.sendToLens(context, photo)) SystemActions.toast(context, "Google app not found")
    }

    /** Where the ghost should fly when you let go, and how big it ends up. */
    fun releaseAnimation(payload: DragPayload, target: DropTarget, hover: Hover?): Settle {
        val ws = geometry.workspace
        val from = drag.ghostCenter
        val start = drag.ghostScale
        return when (target) {
            is DropTarget.Cell -> {
                val w = payload.spanW.coerceIn(1, geometry.cols)
                val h = payload.spanH.coerceIn(1, geometry.rows)
                val stackOn = hover?.stackWith
                if (stackOn != null) {
                    // Slides into the stack underneath (which keeps its own size and place).
                    val c = Offset(geometry.pageLeft(target.page) + geometry.cellWidth * (stackOn.x + stackOn.w / 2f), ws.top + geometry.cellHeight * (stackOn.y + stackOn.h / 2f))
                    Settle(payload, from, c, start, 0.85f, null, target.page)
                } else if (hover?.mergeWith != null) {
                    // Swallowed by the folder.
                    val c = Offset(geometry.pageLeft(target.page) + geometry.cellWidth * (target.x + 0.5f), ws.top + geometry.cellHeight * (target.y + 0.5f) - iconLift)
                    Settle(payload, from, c, start, 0.3f, null, target.page)
                } else {
                    val c = if (payload.isApp) Offset(geometry.pageLeft(target.page) + geometry.cellWidth * (target.x + 0.5f), ws.top + geometry.cellHeight * (target.y + 0.5f))
                    else Offset(geometry.pageLeft(target.page) + geometry.cellWidth * (target.x + w / 2f), ws.top + geometry.cellHeight * (target.y + h / 2f))
                    Settle(payload, from, c, start, 1f, target, target.page, hover?.displaced ?: emptyMap())
                }
            }
            is DropTarget.Dock -> {
                Settle(payload, from, geometry.dockSlotCenter(target.slot), start, 1f, null)
            }
            DropTarget.Remove -> Settle(payload, from, geometry.removeZone.center, start, 0f, null)
            DropTarget.Uninstall -> Settle(payload, from, geometry.uninstallZone.center, start, 0f, null)
            DropTarget.None -> Settle(payload, from, drag.origin, start, 1f, null)
        }
    }

    val actions = remember {
        object : HomeActions {
            override fun launch(app: AppItem, bounds: Rect?) {
                resizingId = null
                launchApp(app, bounds)
            }
            override fun appMenu(app: AppItem, item: HomeItem) {
                resizingId = null
                menu = MenuTarget(app, MenuSource.Workspace(item), LongPressAnchor.last)
            }
            override fun setSearchBarStyle(style: app.kite.launcher.data.SearchBarStyle) {
                vm.putSetting(app.kite.launcher.data.Keys.searchBarStyle, style.name)
            }
            override fun hideSearchBar() {
                vm.putSetting(app.kite.launcher.data.Keys.showSearchBar, false)
                SystemActions.toast(context, "Search bar removed — bring it back in Settings")
            }
            override fun openDockFolder(slot: Int, bounds: Rect?) {
                folderOrigin = bounds
                resizingId = null
                openDockFolder = slot
            }
            override fun openFolder(item: HomeItem, bounds: Rect?) {
                folderOrigin = bounds
                resizingId = null
                openFolderId = item.id
            }
            override fun launchShortcut(item: HomeItem, bounds: Rect?) {
                resizingId = null
                val rect = bounds?.let {
                    android.graphics.Rect(it.left.roundToInt(), it.top.roundToInt(), it.right.roundToInt(), it.bottom.roundToInt())
                }
                if (!vm.repo.startShortcut(item, rect)) SystemActions.toast(context, "This shortcut is no longer available")
            }
            override fun dockMenu(slot: Int, app: AppItem, suggested: Boolean) {
                resizingId = null
                menu = MenuTarget(app, MenuSource.Dock(slot, suggested), LongPressAnchor.last)
            }
            override fun startResize(item: HomeItem) {
                resizingId = item.id
            }
            override fun finishResize() {
                resizingId = null
            }
            override fun resize(item: HomeItem, x: Int, y: Int, w: Int, h: Int) {
                vm.resizeItem(item, x, y, w, h)
            }
            override fun remove(item: HomeItem) {
                vm.removeItem(item)
            }
            override fun beginDrag(payload: DragPayload, root: Offset, grab: Offset, size: Size) {
                resizingId = null
                drag.start(payload, root, grab, size)
                if (payload is DragPayload.FromDrawer) drawer.animateTo(0f)
            }
            override fun dragTo(root: Offset) {
                val before = drag.target(geometry)
                drag.move(root)
                if (drag.target(geometry) != before) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            override fun endDrag() {
                val target = drag.target(geometry)
                val payload = drag.payload ?: return
                val hover = drag.hover?.takeIf { it.cell == target }
                drag.settle = releaseAnimation(payload, target, hover)
                if (target == DropTarget.Remove || target == DropTarget.Uninstall) haptics.performHapticFeedback(HapticFeedbackType.Reject)
                drag.end()
                vm.drop(payload, target, hover?.toPlan())
            }
            override fun openSearch() {
                searchOpen = true
            }
            override fun voiceSearch() = SystemActions.voiceSearch(context)
            override fun lens() {
                SystemActions.lensAppIntent(context)?.let { SystemActions.start(context, it); return }
                val photo = SystemActions.newLensPhotoUri(context) ?: return
                lensPhoto.value = photo
                runCatching { lensCapture.launch(photo) }.onFailure { SystemActions.toast(context, "No camera app found") }
            }
            // Hidden without the Lens app or the Google app + a camera (phones without Google). Cached for a minute.
            override val hasLens: Boolean get() = SystemActions.lensAvailable(context)
        }
    }

    // Predictive back: the drawer follows the back gesture and closes when it commits.
    PredictiveBackHandler(enabled = drawerVisible && !searchOpen && !drag.active) { events ->
        val start = drawer.progress
        try {
            events.collect { e -> drawer.snapTo(start - e.progress * 0.2f) }
            drawer.animateTo(0f)
        } catch (e: CancellationException) {
            drawer.animateTo(1f)
            throw e
        }
    }
    BackHandler(enabled = searchOpen) { searchOpen = false }
    BackHandler(enabled = resizingId != null) { resizingId = null }

    // ---- Liquid Glass: record the wallpaper (and the home screen) so glass can refract what's behind it ----
    val wallLayer = androidx.compose.ui.graphics.rememberGraphicsLayer()
    val homeLayer = androidx.compose.ui.graphics.rememberGraphicsLayer()
    val systemWall by app.kite.launcher.ui.fluid.SystemWallpaper.image.collectAsStateWithLifecycle()
    DisposableEffect(ownWallpaper == null) {
        val wm = WallpaperManager.getInstance(context)
        val listener = WallpaperManager.OnColorsChangedListener { _, which ->
            if (which and WallpaperManager.FLAG_SYSTEM != 0) scope.launch { app.kite.launcher.ui.fluid.SystemWallpaper.load(context) }
        }
        val watch = ownWallpaper == null && app.kite.launcher.ui.fluid.lensSupported
        if (watch) {
            scope.launch { app.kite.launcher.ui.fluid.SystemWallpaper.load(context) }
            runCatching { wm.addOnColorsChangedListener(listener, Handler(Looper.getMainLooper())) }
        }
        onDispose { if (watch) runCatching { wm.removeOnColorsChangedListener(listener) } }
    }
    val wallReady = app.kite.launcher.ui.fluid.lensSupported && !settings.linuxMode && (ownWallpaper != null || systemWall != null)
    // How our own wallpaper moves, read at draw time by the wallpaper and by the glass over it.
    val pagesNow by androidx.compose.runtime.rememberUpdatedState(homePages)
    val fluidNow by androidx.compose.runtime.rememberUpdatedState(fluid)
    val tiltNow by androidx.compose.runtime.rememberUpdatedState(fluid && settings.motionSensors)
    val wallPan = remember { { if (pagesNow <= 1) 0.5f else (pager.currentPage + pager.currentPageOffsetFraction) / (pagesNow - 1) } }
    val wallZoom = remember {
        {
            1f + 0.07f * maxOf(drawer.progress, searchReveal.value.coerceIn(0f, 1f)) +
                0.12f * (1f - unfurl.value).coerceAtLeast(0f)
        }
    }
    val wallTilt = remember { { if (tiltNow) FluidSensors.tilt else Offset.Zero } }
    val wallBlur = remember {
        {
            val overlay = 0.9f * maxOf(folderReveal.value, floating.menu.value).coerceIn(0f, 1f) * undragged.value
            val calm = 0.9f * quietCalm.value
            if (!fluidNow) calm else maxOf(maxOf(drawer.progress, calm), searchReveal.value.coerceIn(0f, 1f), overlay)
        }
    }
    // Glass over our own wallpaper bends a copy blurred once, here, instead of blurring it again every frame.
    var rootSize by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    val glassBlur = app.kite.launcher.ui.fluid.LocalGlass.current.blurPx(density)
    val wallGlass by androidx.compose.runtime.produceState<app.kite.launcher.ui.fluid.WallpaperGlass?>(null, ownWallpaper, rootSize, glassBlur, wallReady) {
        val own = ownWallpaper
        // Moving the clarity slider changes the blur many times a second: keep the last copy until it settles.
        if (value != null) kotlinx.coroutines.delay(150)
        value = if (own == null || !wallReady || rootSize.width == 0) null
        else app.kite.launcher.ui.fluid.frostWallpaper(own.sharp, rootSize, glassBlur)?.let {
            app.kite.launcher.ui.fluid.WallpaperGlass(it, own.soft, rootSize, wallPan, wallZoom, wallTilt, wallBlur)
        }
    }
    val wallBackdrop = remember(wallReady, wallGlass) {
        if (wallReady) app.kite.launcher.ui.fluid.GlassBackdrop(listOf(wallLayer), wallpaper = wallGlass) else null
    }
    val systemGlass = remember(blurOk, wallReady, drawsOwnWallpaper, fluid, settings.quietMode) {
        if (blurOk && fluid && !wallReady && !drawsOwnWallpaper && !settings.quietMode) app.kite.launcher.ui.fluid.SystemGlass(everyPiece = Build.VERSION.SDK_INT >= 37) else null
    }
    // Over the home screen, floating glass (menus, folders) also bends the icons and widgets under it.
    val overlayBackdrop = remember(wallReady) {
        if (!wallReady) null else app.kite.launcher.ui.fluid.GlassBackdrop(listOf(wallLayer), listOf(homeLayer)) { drawer.progress == 0f }
    }
    CompositionLocalProvider(app.kite.launcher.ui.fluid.LocalGlassBackdrop provides overlayBackdrop, app.kite.launcher.ui.fluid.LocalFloatingGlass provides floating) {
    Box(
        Modifier
            .fillMaxSize()
            .peakRefreshRate()
            .onSizeChanged {
                drawer.heightPx = it.height.toFloat()
                rootSize = it
            },
    ) {
        if (settings.linuxMode) {
            app.kite.launcher.ui.linux.LinuxHome(
                apps = apps.filterNot { it.hidden },
                dockApps = remember(dock) { dock.mapNotNull { s -> s.app?.takeIf { !s.suggested && !it.hidden } } },
                homeEvents = vm.homeEvents,
                homeApps = remember(workspace) {
                    workspace.filter { it.app?.hidden == false }.sortedWith(compareBy({ it.item.page }, { it.item.y }, { it.item.x })).mapNotNull { it.app }
                },
                onLaunch = { app, bounds -> launchApp(app, bounds) },
                onExit = { vm.putSetting(app.kite.launcher.data.Keys.linuxMode, false) },
                onOpenSettings = { SystemActions.start(context, android.content.Intent(context, app.kite.launcher.ui.settings.SettingsActivity::class.java)) },
                onOpenNotifications = { SystemActions.expandNotifications(context) },
            )
        } else {
        ownWallpaper?.let { image ->
            KiteWallpaper(
                image = image,
                pan = wallPan,
                zoom = wallZoom,
                tilt = wallTilt,
                blur = wallBlur,
                modifier = Modifier.glassSource(if (wallReady) wallLayer else null),
            )
        } ?: systemWall?.takeIf { wallReady }?.let { app.kite.launcher.ui.fluid.SystemWallpaperSource(wallLayer, it) }
        // A wallpaper Android keeps to itself (every live one): it blurs behind the glass for us.
        systemGlass?.let { glass ->
            app.kite.launcher.ui.fluid.SystemGlassHost(glass) {
                (1f - drawer.progress) * (1f - searchReveal.value.coerceIn(0f, 1f)) * (1f - covered()) * ((unfurl.value - 0.8f) / 0.2f).coerceIn(0f, 1f)
            }
        }
        // Fades with the home screen, but never shrinks or slides with it.
        app.kite.launcher.ui.home.HomeScrim(if (settings.quietMode) !quietInk.light else darkText, alpha = { (1f - drawer.progress) * (1f - searchReveal.value.coerceIn(0f, 1f)) })
        app.kite.launcher.ui.home.QuietScrim(
            quietInk, alpha = { quietCalm.value * (1f - drawer.progress) * (1f - searchReveal.value.coerceIn(0f, 1f)) },
        )
        CompositionLocalProvider(
            LocalUnfurl provides unfurlValue,
            app.kite.launcher.ui.home.LocalQuietInk provides quietInk,
            app.kite.launcher.ui.fluid.LocalHomeAtRest provides homeAtRest,
            app.kite.launcher.ui.fluid.LocalGlassBackdrop provides wallBackdrop,
            app.kite.launcher.ui.fluid.LocalSystemGlass provides systemGlass,
            app.kite.launcher.ui.fluid.LocalHomeHidden provides homeHidden,
        ) {
        HomeScreen(
            workspace = workspace,
            dock = dock,
            settings = settings,
            darkText = darkText,
            geometry = geometry,
            drag = drag,
            resizingId = resizingId,
            actions = actions,
            pager = pager,
            modifier = Modifier
                .graphicsLayer {
                    val p = drawer.progress
                    // Fade each draw rather than the whole screen through an offscreen buffer: allocating and
                    // filling a full-screen buffer as the drawer starts cost a dropped frame every time.
                    compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
                    // Fade the home screen away under the drawer and under the search glass.
                    val s = searchReveal.value.coerceIn(0f, 1f)
                    alpha = (1f - p) * (1f - s) * (1f - covered())
                    // It drifts the way the finger goes instead of shrinking: at a new size every frame, the clock and
                    // every label had to be re-rasterised every frame. Dock and search bar rise back in with the unfurl.
                    translationY = (1f - unfurl.value) * 36.dp.toPx() + (s * 0.02f - p * 0.035f) * size.height
                }
                .homeGestures(
                    drawer = drawer,
                    doubleTapEnabled = settings.doubleTapLock,
                    onSwipeDown = {
                        // While resizing, a downward swipe just ends resizing instead of opening search.
                        if (resizingId != null) resizingId = null
                        else when (settings.swipeDown) {
                            SwipeDownAction.Search -> searchOpen = true
                            SwipeDownAction.Notifications -> SystemActions.expandNotifications(context)
                        }
                    },
                    onTap = { resizingId = null },
                    onDoubleTap = {
                        if (!SystemActions.lockScreen()) a11yPrompt = true
                    },
                    onLongPress = {
                        resizingId = null
                        homeMenu = true
                    },
                )
                .glassSource(if (wallReady) homeLayer else null),
        )
        }
        if (settings.chargingGlow) {
            app.kite.launcher.ui.home.ChargingGlow(
                Modifier.graphicsLayer {
                    alpha = (1f - drawer.progress) * (1f - searchReveal.value.coerceIn(0f, 1f)) * (1f - covered())
                    compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
                },
            )
        }

        CompositionLocalProvider(app.kite.launcher.ui.fluid.LocalGlassBackdrop provides wallBackdrop) {
        AppDrawer(
            controller = drawer,
            apps = apps,
            profiles = profiles,
            settings = settings,
            onLaunch = ::launchApp,
            onAppLongPress = { menu = MenuTarget(it, MenuSource.Drawer, LongPressAnchor.last) },
            onToggleProfile = { p ->
                if (!vm.repo.setQuietMode(p.user, !p.quiet)) {
                    val what = if (p.kind == ProfileKind.Private) p.kind.title else "${p.kind.title.lowercase()} apps"
                    SystemActions.toast(context, "Set Fluid AI as your home app to manage $what")
                }
            },
            dragging = drag.active,
            suggestions = if (settings.drawerSuggestions && !settings.quietMode) {
                suggestions.filterNot { focusAtWork && app.kite.launcher.system.WorkHours.isDistracting(it) }.take(settings.drawerColumns)
            } else {
                emptyList()
            },
            groups = drawerGroups,
            defaultTab = if (workNow && profiles.any { it.kind == ProfileKind.Work }) ProfileKind.Work else ProfileKind.Personal,
            hideDistracting = focusAtWork,
            onOpenGroup = { group, from ->
                openGroupFrom = from
                openGroupId = group.id
            },
            panelAlpha = panelAlpha,
            covered = covered,
            onAppDragStart = { app, root, size ->
                // Quiet mode hides the home grid, so there's nowhere to drop an app.
                if (!settings.quietMode) actions.beginDrag(DragPayload.FromDrawer(app), root, Offset(size.width / 2, size.height / 2), size)
            },
            onAppDrag = actions::dragTo,
            onAppDragEnd = actions::endDrag,
            modifier = Modifier.graphicsLayer {
                val p = drawer.progress
                // Whole pixels, so the liquid edge and the panel under it (drawn separately) meet without a seam.
                translationY = kotlin.math.round((1f - p) * size.height)
                alpha = if (p == 0f) 0f else 1f
            },
        )
        }
        app.kite.launcher.ui.drawer.DrawerBuddy(drawer) // The buddy hangs from the camera while the drawer is open

        if (fluid && gooSupported) {
            // Search drips out of the camera hole and spreads into a glass panel.
            if (searchOpen || searchReveal.value > 0f) {
                val panelColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = panelAlpha)
                val drop = rememberCameraDrop()
                val full = searchReveal.value >= 0.995f
                // The page is built a frame after the drop sets off: it can't be seen until the drop is most of the way
                // there, and building it in the first frame made the drop start with a stall.
                val pageIn by androidx.compose.runtime.produceState(false) {
                    repeat(2) { androidx.compose.runtime.withFrameNanos { } }
                    value = true
                }
                // The colour wash is a full-screen rectangle: ease it in once the drop has filled the screen
                // instead of snapping it on (it showed up as a box at the top right).
                val wash by androidx.compose.animation.core.animateFloatAsState(if (full) 1f else 0f, tween(if (full) 420 else 0), label = "searchWash")
                if (!full) {
                    LiquidDrop(progress = { searchReveal.value }, color = panelColor, drop = drop)
                } else {
                    Box(Modifier.fillMaxSize().background(panelColor)) { AuroraBackdrop(Modifier.graphicsLayer { alpha = wash; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha }, strength = 0.2f) }
                }
                Box(
                    Modifier.graphicsLayer {
                        // Only once the drop is nearly full width: earlier, the search bar and icons showed outside
                        // the drop as a hard-edged block.
                        val p = ((searchReveal.value - 0.7f) / 0.27f).coerceIn(0f, 1f)
                        alpha = p * (1f - covered())
                        // A full-screen fade through an offscreen buffer cost a frame or two as search opened.
                        compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
                        translationY = (1f - p) * -24.dp.toPx()
                    },
                ) {
                    if (pageIn) SearchScreen(
                        vm = vm,
                        settings = settings,
                        onClose = { searchOpen = false },
                        onLaunch = ::launchApp,
                        onAppLongPress = { menu = MenuTarget(it, MenuSource.Drawer, LongPressAnchor.last) },
                        panel = Color.Transparent,
                    )
                }
            }
        } else {
            AnimatedVisibility(
                visible = searchOpen,
                enter = fadeIn(tween(160)) + slideInVertically(tween(220)) { -it / 12 },
                exit = fadeOut(tween(140)),
            ) {
                SearchScreen(
                    vm = vm,
                    settings = settings,
                    onClose = { searchOpen = false },
                    onLaunch = ::launchApp,
                    onAppLongPress = { menu = MenuTarget(it, MenuSource.Drawer, LongPressAnchor.last) },
                )
            }
        }

        // A folder that closed without its animation (an app launched from it, a drag out): drop the blur too.
        LaunchedEffect(openFolderId == null && openGroupId == null && openDockFolder == null) {
            if (openFolderId == null && openGroupId == null && openDockFolder == null) folderReveal.snapTo(0f)
        }

        openDockFolder?.let { slot ->
            val docked = dock.getOrNull(slot)
            val name = docked?.folderName
            if (docked != null && name != null) {
                FolderPopup(
                    title = name,
                    key = -1000L - slot,
                    apps = docked.folderApps,
                    settings = settings,
                    onLaunch = { app, bounds ->
                        openDockFolder = null
                        launchApp(app, bounds)
                    },
                    onAppLongPress = { app -> menu = MenuTarget(app, MenuSource.DockFolder(slot), LongPressAnchor.last) },
                    onRename = { vm.renameDockFolder(slot, it) },
                    onDismiss = { openDockFolder = null },
                    origin = folderOrigin,
                    onAddApps = { addAppsTo = "dock" to slot },
                    onAppDragStart = { app, root, size ->
                        actions.beginDrag(DragPayload.FromFolder(null, slot, app), root, Offset(size.width / 2, size.height / 2), size)
                    },
                    onAppDrag = actions::dragTo,
                    onAppDragEnd = actions::endDrag,
                    reveal = folderReveal,
                )
            }
        }

        openFolderId?.let { id ->
            val placed = workspace.firstOrNull { it.item.id == id && it.item.type == ItemType.Folder }
            if (placed != null) {
                FolderPopup(
                    title = placed.item.folderName,
                    key = placed.item.id,
                    apps = placed.folderApps,
                    settings = settings,
                    onLaunch = { app, bounds ->
                        openFolderId = null
                        launchApp(app, bounds)
                    },
                    onAppLongPress = { app -> menu = MenuTarget(app, MenuSource.Folder(placed.item), LongPressAnchor.last) },
                    onRename = { vm.renameFolder(placed.item, it) },
                    onDismiss = { openFolderId = null },
                    origin = folderOrigin,
                    onAddApps = { addAppsTo = "folder" to placed.item },
                    onAppDragStart = { app, root, size ->
                        actions.beginDrag(DragPayload.FromFolder(placed.item.id, null, app), root, Offset(size.width / 2, size.height / 2), size)
                    },
                    onAppDrag = actions::dragTo,
                    onAppDragEnd = actions::endDrag,
                    reveal = folderReveal,
                )
            }
        }

        openGroupId?.let { id ->
            val group = drawerGroups.firstOrNull { it.id == id }
            if (group != null) {
                FolderPopup(
                    title = group.name,
                    key = group.id,
                    apps = group.apps,
                    settings = settings,
                    subtitle = if (group.generated) "Generated by Fluid AI from app categories" else null,
                    origin = openGroupFrom,
                    onLaunch = { app, bounds ->
                        openGroupId = null
                        launchApp(app, bounds)
                    },
                    onAppLongPress = { app -> menu = MenuTarget(app, MenuSource.DrawerGroup(group.id, group.generated), LongPressAnchor.last) },
                    onRename = if (group.generated) null else { name -> vm.renameDrawerGroup(group.id, name) },
                    onDismiss = { openGroupId = null },
                    onAddApps = if (group.generated) null else ({ addAppsTo = "group" to group.id }),
                    onAppDragStart = { app, root, size ->
                        actions.beginDrag(DragPayload.FromDrawer(app), root, Offset(size.width / 2, size.height / 2), size)
                    },
                    onAppDrag = actions::dragTo,
                    onAppDragEnd = actions::endDrag,
                    reveal = folderReveal,
                    footer = {
                        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (group.generated) {
                                TextButton(onClick = {
                                    vm.keepGeneratedGroup(group)
                                    openGroupId = null
                                }) { Text("Keep as my group") }
                            } else {
                                TextButton(onClick = {
                                    vm.deleteDrawerGroup(group.id)
                                    openGroupId = null
                                }) { Text("Delete group") }
                            }
                        }
                    },
                )
            }
        }

        if (placing != null) LaunchedEffect(Unit) {
            snapshotFlow { drawer.progress > 0.05f || searchOpen }.first { it }
            placing = null
        }
        placing?.let { request ->
            app.kite.launcher.ui.home.WidgetPlacement(
                request = request,
                geometry = geometry,
                items = workspace.map { it.item },
                onPlace = { spot ->
                    placedPage = spot.page
                    placing = null
                    val info = request.info
                    if (info != null) onAddWidget(info, request.w, request.h, spot)
                    else request.builtin?.let { vm.addBuiltin(it, spot) }
                },
                onCancel = { placing = null },
                onShowPage = { p -> scope.launch { pager.animateScrollToPage(p.coerceIn(0, pager.pageCount - 1)) } },
            )
        }
        if (drag.active) DropBar(drag, geometry)
        if (drag.active || drag.settle != null) DragGhost(drag, settings, geometry, workspace)

        val liquid = menu?.takeIf { fluid && gooSupported && it.anchor != null }
        if (liquid != null && Build.VERSION.SDK_INT >= 31) {
            val app = allApps.firstOrNull { it.key == liquid.app.key } ?: liquid.app
            key(liquid) {
                LiquidAppMenu(
                    target = liquid.copy(app = app),
                    anchor = liquid.anchor!!,
                    vm = vm,
                    onRename = { renaming = it },
                    onGroup = { groupPicker = it },
                    onDismiss = { if (menu == liquid) menu = null },
                    onWidgets = { widgetPickerApp = it },
                    onIcon = { iconFor = it },
                )
            }
        }
        }
        pausing?.let { request ->
            app.kite.launcher.ui.home.MindfulPause(
                request = request,
                onOpen = {
                    pausing = null
                    openApp(request.app, request.bounds, pause = false)
                },
                onCancel = { pausing = null },
            )
        }
    }
    }

    menu?.takeIf { !(fluid && gooSupported && it.anchor != null) }?.let { target ->
        // Always show the freshest copy of the app (e.g. after hide/rename).
        val app = allApps.firstOrNull { it.key == target.app.key } ?: target.app
        AppMenuSheet(
            target = target.copy(app = app),
            vm = vm,
            themedIcons = settings.themedIcons,
            onRename = { renaming = it },
            onGroup = { groupPicker = it },
            onDismiss = { menu = null },
            onWidgets = { widgetPickerApp = it },
            onIcon = { iconFor = it },
        )
    }
    iconFor?.let { forApp ->
        app.kite.launcher.ui.menu.ChangeIconSheet(forApp, vm, onDismiss = { iconFor = null })
    }

    groupPicker?.let { target ->
        val source = target.source
        if (source is MenuSource.Workspace || source is MenuSource.Dock || source is MenuSource.Folder) {
            val folders = workspace.filter { it.item.type == ItemType.Folder }.map { it.item.id.toString() to it.item.folderName }
            GroupPickerDialog(
                title = "Add ${target.app.label} to folder",
                groups = folders,
                newLabel = "New folder name",
                onPick = { id -> vm.addToHomeFolder(target.app, id.toLong(), null, (source as? MenuSource.Workspace)?.item) },
                onCreate = { name -> vm.addToHomeFolder(target.app, null, name, (source as? MenuSource.Workspace)?.item) },
                onDismiss = { groupPicker = null },
            )
        } else {
            val mine = drawerGroups.filter { !it.generated }.map { it.id to it.name }
            GroupPickerDialog(
                title = "Add ${target.app.label} to group",
                groups = mine,
                newLabel = "New group name",
                onPick = { id -> vm.addToDrawerGroup(target.app, id, null) },
                onCreate = { name -> vm.addToDrawerGroup(target.app, null, name) },
                onDismiss = { groupPicker = null },
            )
        }
    }
    if (a11yPrompt) app.kite.launcher.ui.settings.AccessibilityDisclosure(onDismiss = { a11yPrompt = false })
    val canUndoTidy by vm.canUndoTidy.collectAsStateWithLifecycle()
    if (homeMenu) CompositionLocalProvider(app.kite.launcher.ui.fluid.LocalFloatingGlass provides floating) {
        HomeMenuSheet(
            onWallpapers = { WallpaperPickerHost.open.value = true },
            onLinux = {
                vm.putSetting(app.kite.launcher.data.Keys.linuxMode, true)
                SystemActions.toast(context, "Linux mode on · type exit in the terminal to leave")
            },
            quiet = settings.quietMode,
            onQuiet = {
                vm.putSetting(app.kite.launcher.data.Keys.quietMode, !settings.quietMode)
                SystemActions.toast(context, if (settings.quietMode) "Quiet mode off" else "Quiet mode on · long-press home to leave")
            },
            onQuietClock = { app.kite.launcher.ui.home.QuietClockPicker.open.value = true },
            onWidgets = { widgetPicker = true },
            onDismiss = { homeMenu = false },
            onTidy = { vm.tidyUp() },
            canUndoTidy = canUndoTidy,
            onUndoTidy = { vm.undoTidy() },
        )
    }
    if (widgetPicker || widgetPickerApp != null) {
        val forApp = widgetPickerApp
        WidgetPicker(
            onlyApp = forApp?.let { it.entry.packageName to it.entry.user },
            title = forApp?.let { "${it.label} widgets" } ?: "Widgets",
            spanOf = { info -> vm.widgets.span(info, geometry.cellWidth, geometry.cellHeight, settings.homeColumns, settings.homeRows) },
            onPickBuiltin = { type ->
                widgetPicker = false
                widgetPickerApp = null
                val (w, h) = vm.builtinSize(type)
                val label = when (type) {
                    ItemType.Today -> "Today"
                    ItemType.Clock -> "Clock"
                    ItemType.Health -> "System health"
                    ItemType.Pet -> "Buddy"
                    else -> "At a Glance"
                }
                placing = app.kite.launcher.ui.home.WidgetPlacementRequest(label, w, h, builtin = type)
            },
            onPick = { info, w, h ->
                widgetPicker = false
                widgetPickerApp = null
                placing = app.kite.launcher.ui.home.WidgetPlacementRequest(info.loadLabel(context.packageManager), w, h, info = info)
            },
            onDismiss = {
                widgetPicker = false
                widgetPickerApp = null
            },
        )
    }
    addAppsTo?.let { (kind, target) ->
        val existing = when (kind) {
            "folder" -> (workspace.firstOrNull { it.item.id == (target as HomeItem).id }?.item?.folderKeys ?: emptyList()).toSet()
            "dock" -> dock.getOrNull(target as Int)?.folderApps?.map { it.key }?.toSet() ?: emptySet()
            else -> drawerGroups.firstOrNull { it.id == target }?.apps?.map { it.key }?.toSet() ?: emptySet()
        }
        AppPickerDialog(
            title = "Add apps",
            apps = apps,
            exclude = existing,
            onAdd = { keys ->
                when (kind) {
                    "folder" -> vm.addAppsToFolder(target as HomeItem, keys)
                    "dock" -> vm.addAppsToDockFolder(target as Int, keys)
                    else -> vm.addAppsToDrawerGroup(target as String, keys)
                }
            },
            onDismiss = { addAppsTo = null },
        )
    }
    renaming?.let { app ->
        RenameDialog(app, onRename = { vm.rename(app, it) }, onDismiss = { renaming = null })
    }
}

/** "Remove" / "Uninstall" drop zones across the top while dragging. */
@Composable
private fun DropBar(drag: DragState, geometry: HomeGeometry) {
    val payload = drag.payload ?: return
    val target = drag.target(geometry)
    val canUninstall = payload.isApp && payload.app?.entry?.canUninstall == true
    DisposableEffect(Unit) {
        onDispose {
            geometry.removeZone = Rect.Zero
            geometry.uninstallZone = Rect.Zero
        }
    }
    if (!canUninstall) geometry.uninstallZone = Rect.Zero
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(top = 8.dp)
            .height(52.dp),
    ) {
        val removeLabel = if (payload is DragPayload.FromDrawer) "Cancel" else if (payload is DragPayload.FromDock && payload.suggested) "Don't suggest" else "Remove"
        DropZone(Icons.Outlined.Close, removeLabel, target == DropTarget.Remove) { geometry.removeZone = it }
        if (canUninstall) DropZone(Icons.Outlined.Delete, "Uninstall", target == DropTarget.Uninstall) { geometry.uninstallZone = it }
    }
}

@Composable
private fun DropZone(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, hovered: Boolean, onBounds: (Rect) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = CircleShape,
        color = if (hovered) cs.errorContainer else cs.surfaceContainerHigh,
        contentColor = if (hovered) cs.onErrorContainer else cs.onSurface,
        shadowElevation = 4.dp,
        modifier = Modifier.onGloballyPositioned { onBounds(it.boundsInRoot()) },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 8.dp))
        }
    }
}

/**
 * The thing under your finger. It has weight: it trails the finger on a spring and tilts with your speed.
 * Over the middle of an app or folder both turn liquid and morph into the folder-to-be; let go and it
 * flies into its slot (or is swallowed by the folder / the Remove pill) instead of vanishing.
 */
@Composable
private fun DragGhost(drag: DragState, settings: Settings, geometry: HomeGeometry, workspace: List<PlacedItem>) {
    val settle = drag.settle
    val payload = drag.payload ?: settle?.payload ?: return
    val dragging = drag.payload != null
    val density = LocalDensity.current
    val width = with(density) { drag.ghostSize.width.toDp() }
    val height = with(density) { drag.ghostSize.height.toDp() }
    val fluid = LocalFluid.current
    val iconPx = drag.ghostSize.width
    val screenW = LocalView.current.width.toFloat()

    // Weight: trail the finger, but only just (about 18 ms): any more feels like lag.
    val follow by animateOffsetAsState(drag.position, spring(dampingRatio = 0.85f, stiffness = 8000f), label = "follow")
    // Speed → tilt, measured every frame so it eases back when the finger stops.
    var tilt by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(dragging) {
        if (!dragging) {
            tilt = 0f
            return@LaunchedEffect
        }
        var last = drag.position
        var lastT = 0L
        var vx = 0f
        val dp = with(density) { 1.dp.toPx() }
        while (true) {
            withFrameNanos { t ->
                if (lastT != 0L) {
                    val dt = ((t - lastT) / 1e9f).coerceAtLeast(0.001f)
                    vx += ((drag.position.x - last.x) / dt - vx) * 0.2f
                    tilt = (vx / dp * 0.011f).coerceIn(-13f, 13f)
                }
                last = drag.position
                lastT = t
            }
        }
    }
    val tiltAnim by animateFloatAsState(tilt, spring(dampingRatio = 0.55f, stiffness = 260f), label = "tilt")

    // Merge morph (decided by the shared hover reading).
    val hover = drag.hover
    val merge = if (dragging && payload.isApp) hover?.mergeWith?.let { m -> workspace.firstOrNull { it.item.id == m.id } } else null
    val labelShift = with(density) { if (settings.homeLabels) 11.dp.toPx() else 0f }
    val mergeCenter = if (merge != null && hover != null) {
        Offset(
            geometry.pageLeft(hover.cell.page) + geometry.cellWidth * (hover.cell.x + 0.5f),
            geometry.workspace.top + geometry.cellHeight * (hover.cell.y + 0.5f) - labelShift,
        )
    } else {
        null
    }
    val pull by animateFloatAsState(if (mergeCenter != null) 1f else 0f, spring(dampingRatio = 0.55f, stiffness = 320f), label = "pull")
    val lastCenter = remember { mutableStateOf(Offset.Zero) }
    if (mergeCenter != null) lastCenter.value = mergeCenter
    val anchor = lastCenter.value
    val free = Offset(follow.x.coerceIn(iconPx / 2, screenW - iconPx / 2), follow.y)
    val slot = iconPx * 0.2f
    val intoFolder = merge?.item?.type == ItemType.Folder
    val ghostRest = if (intoFolder) Offset(anchor.x, anchor.y + slot * 0.4f) else Offset(anchor.x + slot, anchor.y + slot)
    var center = Offset(free.x + (ghostRest.x - free.x) * 0.85f * pull, free.y + (ghostRest.y - free.y) * 0.85f * pull)
    var scale = 1.08f - (if (intoFolder) 0.6f else 0.56f) * pull

    // Release: fly from where it was to where it lands, with a little overshoot.
    val release = remember(settle?.id) { Animatable(0f) }
    val burst = remember(settle?.id) { Animatable(0f) }
    if (!dragging && settle != null && settle.endScale == 0f) {
        val uninstall = settle.to == geometry.uninstallZone.center
        app.kite.launcher.ui.home.DropletBurst(
            settle.to,
            if (uninstall) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            { burst.value },
            Modifier.fillMaxSize(),
        )
    }
    LaunchedEffect(settle?.id) {
        val s = settle ?: return@LaunchedEffect
        // Removed / uninstalled: the icon bursts into droplets as it shrinks away.
        kotlinx.coroutines.coroutineScope {
            if (s.endScale == 0f) {
                launch {
                    kotlinx.coroutines.delay(120)
                    burst.animateTo(1f, androidx.compose.animation.core.tween(800, easing = androidx.compose.animation.core.LinearEasing))
                }
            }
            release.animateTo(1f, spring(dampingRatio = 0.78f, stiffness = 650f))
        }
        if (drag.settle?.id == s.id) drag.settle = null
    }
    if (!dragging && settle != null) {
        val r = release.value
        center = Offset(settle.from.x + (settle.to.x - settle.from.x) * r, settle.from.y + (settle.to.y - settle.from.y) * r)
        scale = (settle.startScale + (settle.endScale - settle.startScale) * r).coerceAtLeast(0f)
    } else {
        drag.ghostCenter = if (payload.isApp) center else drag.position - drag.grab + Offset(drag.ghostSize.width / 2, drag.ghostSize.height / 2)
        drag.ghostScale = if (payload.isApp) scale else 1.04f
    }

    if (dragging && payload.isApp && pull > 0.01f && merge != null) {
        val blobColor = MaterialTheme.colorScheme.surfaceContainerHighest
        val r = iconPx * 0.6f * (1f + 0.16f * pull)
        if (fluid && gooSupported && Build.VERSION.SDK_INT >= 31) {
            val blur = with(density) { 12.dp.toPx() }
            // Around the folder only: the blur covers its whole canvas, and full screen it ran past the frame budget.
            val near = Rect(anchor, iconPx * 2.2f)
            app.kite.launcher.ui.fluid.BoundedCanvas(near, layer = { renderEffect = gooEffect(blur); alpha = pull.coerceIn(0f, 1f) }) {
                drawCircle(blobColor, radius = r, center = anchor)
                drawCircle(blobColor, radius = iconPx * 0.46f * scale, center = center)
            }
        } else {
            Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = pull.coerceIn(0f, 1f) }) { drawCircle(blobColor, radius = r, center = anchor) }
        }
        val targetApp = merge.app
        val tScale = if (intoFolder) 1f + 0.1f * pull else 1f - 0.52f * pull
        val tShift = if (intoFolder) 0f else -slot * pull
        Box(
            Modifier
                .offset { IntOffset((anchor.x - iconPx / 2 + tShift).roundToInt(), (anchor.y - iconPx / 2 + tShift).roundToInt()) }
                .size(width)
                .graphicsLayer { scaleX = tScale; scaleY = tScale },
        ) {
            if (intoFolder) FolderIcon(merge.folderApps, width, settings.themedIcons)
            else if (targetApp != null) AppIcon(targetApp.entry, width, settings.themedIcons)
        }
    }

    val finalCenter = center
    val finalScale = scale
    Box(
        Modifier
            .offset {
                val c = if (payload.isApp || !dragging) finalCenter else drag.position - drag.grab + Offset(drag.ghostSize.width / 2, drag.ghostSize.height / 2)
                if (payload.isApp) IntOffset((c.x - iconPx / 2).roundToInt(), (c.y - iconPx / 2).roundToInt())
                else IntOffset((c.x - drag.ghostSize.width / 2).roundToInt(), (c.y - drag.ghostSize.height / 2).roundToInt())
            }
            .size(width, if (payload.isApp) width else height)
            .graphicsLayer {
                val sc = if (payload.isApp) finalScale else if (dragging) 1.04f else 1.04f + (1f - 1.04f) * release.value
                scaleX = sc
                scaleY = sc
                rotationZ = tiltAnim * (1f - pull)
                shadowElevation = if (dragging) 18.dp.toPx() * (1f - pull) else 0f
                shape = RoundedCornerShape(width * 0.3f)
                clip = false
                alpha = 0.98f
            },
    ) {
        val app = payload.app
        val folder = if (payload.isFolder) workspace.firstOrNull { it.item.id == (payload as DragPayload.FromWorkspace).item.id } else null
        if (payload.isApp && app != null) {
            AppIcon(app.entry, width, settings.themedIcons)
        } else if (folder != null && folder.item.w <= 1 && folder.item.h <= 1) {
            // A folder carries its own icon, not a blank tile.
            FolderIcon(folder.folderApps, width, settings.themedIcons)
        } else {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(4.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f), RoundedCornerShape(20.dp)),
            )
        }
    }
}

/** Android 12+: dark home-screen text on light wallpapers, like the system launcher does. */
@Composable
private fun rememberWallpaperPrefersDarkText(): Boolean {
    if (Build.VERSION.SDK_INT < 31) return false
    val context = LocalContext.current
    val manager = remember { WallpaperManager.getInstance(context) }
    var dark by remember { mutableStateOf(supportsDarkText(manager.getWallpaperColors(WallpaperManager.FLAG_SYSTEM))) }
    DisposableEffect(manager) {
        val listener = WallpaperManager.OnColorsChangedListener { colors, which ->
            if (which and WallpaperManager.FLAG_SYSTEM != 0) dark = supportsDarkText(colors)
        }
        manager.addOnColorsChangedListener(listener, Handler(Looper.getMainLooper()))
        onDispose { manager.removeOnColorsChangedListener(listener) }
    }
    return dark
}

private fun supportsDarkText(colors: WallpaperColors?): Boolean =
    colors != null && Build.VERSION.SDK_INT >= 31 && (colors.colorHints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT) != 0

/** Whether Android will blur the wallpaper behind Kite right now (off in battery saver, on some devices). */
@Composable
private fun rememberCrossWindowBlur(): Boolean {
    if (Build.VERSION.SDK_INT < 31) return false
    val context = LocalContext.current
    val wm = remember { context.getSystemService(WindowManager::class.java) }
    var enabled by remember { mutableStateOf(runCatching { wm.isCrossWindowBlurEnabled }.getOrDefault(false)) }
    DisposableEffect(wm) {
        val listener = java.util.function.Consumer<Boolean> { enabled = it }
        runCatching { wm.addCrossWindowBlurEnabledListener(listener) }
        onDispose { runCatching { wm.removeCrossWindowBlurEnabledListener(listener) } }
    }
    return enabled
}
