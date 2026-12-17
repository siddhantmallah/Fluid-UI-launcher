package app.kite.launcher.ui.linux

import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kite.launcher.AppItem
import app.kite.launcher.data.IconLook
import app.kite.launcher.system.SystemHistory
import app.kite.launcher.system.SystemStats
import app.kite.launcher.ui.components.AppIcon
import app.kite.launcher.ui.components.LocalIconLook
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter
import java.util.Locale

private val workspaceNames = listOf("desktop", "terminal", "monitor")

/**
 * Linux mode: a GNOME/KDE-style desktop shell that replaces the home screen — top panel, three swipeable
 * workspaces (desktop · terminal · system monitor), a dock, an Activities overview and quick-settings menu.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LinuxHome(
    apps: List<AppItem>,
    /** Your own dock and home screen apps, so the desktop shows what you really use. */
    dockApps: List<AppItem>,
    homeApps: List<AppItem>,
    /** Fires when Home is pressed: back to the desktop, with everything closed. */
    homeEvents: kotlinx.coroutines.flow.Flow<Boolean>,
    onLaunch: (AppItem, Rect?) -> Unit,
    onExit: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenNotifications: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val stats = remember(context) { SystemStats.history(context) }.collectAsStateWithLifecycle()
    // Desktop style + palette live in Linux mode's own prefs file ("linux_mode") so they survive restarts.
    var styleId by rememberSaveable { mutableStateOf(LinuxPrefs.style(context).id) }
    var themeId by rememberSaveable { mutableStateOf(LinuxPrefs.palette(context, DesktopStyle.byId(styleId))) }
    val style = DesktopStyle.byId(styleId)
    val palette = LinuxPalettes.byId(themeId)
    // Light palettes (elementary) need dark status-bar icons; the launcher's own choice follows the wallpaper.
    val lightBars = style != DesktopStyle.Glass && palette.bg.luminance() > 0.5f
    androidx.compose.runtime.DisposableEffect(lightBars) {
        app.kite.launcher.ui.BarOverride.light.value = lightBars
        onDispose { app.kite.launcher.ui.BarOverride.light.value = null }
    }
    val pager = rememberPagerState(pageCount = { 3 })
    val scope = rememberCoroutineScope()
    var activities by rememberSaveable { mutableStateOf(false) }
    var menu by rememberSaveable { mutableStateOf(false) }
    var calendar by rememberSaveable { mutableStateOf(false) }
    var matrix by remember { mutableStateOf(false) }
    var focusTerminal by remember { mutableStateOf(false) }
    val terminal = remember { TerminalState().also { it.style = style; Shell.motd(it) } }
    val dock = remember(apps, dockApps) { (dockApps + pickDockApps(apps, 5)).distinctBy { it.key }.take(5) }
    val desktopApps = remember(apps, dock, homeApps) {
        (homeApps + dockApps + apps).distinctBy { it.key }.filterNot { a -> dock.any { it.key == a.key } }.take(12)
    }
    val imeVisible = WindowInsets.isImeVisible
    SideEffect { terminal.style = style }

    fun closePopovers() {
        menu = false
        calendar = false
    }
    fun goTo(page: Int) {
        scope.launch { pager.animateScrollToPage(page) }
    }
    /** A new desktop style brings its own palette (elementary light, Yaru, Kali midnight, otter teal). */
    fun applyStyle(st: DesktopStyle) {
        styleId = st.id
        themeId = LinuxPrefs.defaultPalette(context, st)
        terminal.style = st
        LinuxPrefs.save(context, st, themeId)
    }
    fun applyPalette(pal: LinuxPalette) {
        themeId = pal.id
        LinuxPrefs.save(context, DesktopStyle.byId(styleId), pal.id)
    }
    val launch: (AppItem, Rect?) -> Unit = { app, bounds ->
        closePopovers()
        activities = false
        onLaunch(app, bounds)
    }
    fun makeEnv(cols: Int, onAct: () -> Unit = {}) = ShellEnv(
        context = context,
        apps = apps,
        stats = { stats.value },
        cols = cols,
        palette = palette,
        launch = { onAct(); onLaunch(it, null) },
        exit = { onAct(); onExit() },
        openSettings = { onAct(); onOpenSettings() },
        openNotifications = { onAct(); onOpenNotifications() },
        showWorkspace = { onAct(); goTo(it) },
        setTheme = { onAct(); applyPalette(it) },
        matrix = { onAct(); matrix = true },
        activities = { onAct(); activities = true },
        style = style,
        setStyle = { onAct(); applyStyle(it) },
        scope = scope,
    )
    /** Runs a command typed or tapped outside the terminal; shows the terminal unless the command went elsewhere. */
    fun runInTerminal(cmd: String) {
        var acted = false
        Shell.execute(cmd, terminal, makeEnv(terminal.cols) { acted = true })
        if (!acted) goTo(1)
    }

    BackHandler(enabled = true) {
        when {
            matrix -> matrix = false
            activities -> activities = false
            menu || calendar -> closePopovers()
            pager.currentPage != 0 -> goTo(0)
            else -> Unit // the home screen: nothing to go back to
        }
    }

    LaunchedEffect(homeEvents) {
        homeEvents.collect {
            matrix = false
            activities = false
            closePopovers()
            if (pager.currentPage != 0) goTo(0)
        }
    }

    val openOverview = { closePopovers(); activities = true }
    val toggleCalendar = { menu = false; calendar = !calendar }
    val toggleMenu = { calendar = false; menu = !menu }
    val openTerminal = { closePopovers(); goTo(1); focusTerminal = true }

    val onGlass = style == DesktopStyle.Glass
    val desktopGlass = rememberDesktopGlass(onGlass, palette.light)
    CompositionLocalProvider(
        LocalLinux provides palette,
        LocalDesktopStyle provides style,
        LocalDesktopGlass provides desktopGlass,
        // The glass desktop is designed around glass icons, whatever the launcher's own icon style is.
        LocalIconLook provides if (onGlass) IconLook.IOS else LocalIconLook.current,
    ) {
        Box(modifier.fillMaxSize().background(palette.bg)) {
            // Glass: the desktop blurs while something floats over it.
            val glass = style == DesktopStyle.Glass
            val haze = animateFloatAsState(if (glass && (menu || calendar || activities)) 1f else 0f, spring(stiffness = 500f), label = "haze")
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    val r = haze.value * 26.dp.toPx()
                    renderEffect = if (r > 1f && android.os.Build.VERSION.SDK_INT >= 31) desktopHaze(r) else null
                },
            ) {
            when (style) {
                DesktopStyle.Glass -> GlassWallpaper()
                DesktopStyle.Fluid -> Backdrop(pager)
                else -> DistroBackdrop(style)
            }
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
                when (style) {
                    DesktopStyle.Glass -> GlassMenuBar(pager.currentPage, onWorkspace = { closePopovers(); goTo(it) }, onSearch = openOverview, onControls = toggleMenu)
                    DesktopStyle.Fluid -> TopPanel(stats = stats, pager = pager, onActivities = openOverview, onClock = toggleCalendar, onTray = toggleMenu)
                    DesktopStyle.Elementary -> ElementaryPanel(stats, onApplications = openOverview, onClock = toggleCalendar, onTray = toggleMenu)
                    DesktopStyle.Ubuntu -> UbuntuTopBar(stats, pager.currentPage, onActivities = openOverview, onClock = toggleCalendar, onTray = toggleMenu)
                    DesktopStyle.Kali -> KaliPanel(
                        stats = stats,
                        page = pager.currentPage,
                        onMenu = openOverview,
                        onWorkspace = { closePopovers(); goTo(it) },
                        onTerminal = openTerminal,
                        onClock = toggleCalendar,
                        onTray = toggleMenu,
                    )
                }
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    if (style == DesktopStyle.Ubuntu) {
                        UbuntuDock(
                            apps = dock,
                            page = pager.currentPage,
                            onWorkspace = { closePopovers(); goTo(it) },
                            onTerminal = openTerminal,
                            onShowApps = openOverview,
                            onLaunch = launch,
                        )
                    }
                    HorizontalPager(
                        state = pager,
                        modifier = Modifier.weight(1f).fillMaxHeight().padding(top = if (style == DesktopStyle.Fluid) 0.dp else 6.dp),
                        key = { it },
                    ) { page ->
                        CompositionLocalProvider(LocalLinux provides if (glass) remember(palette) { LinuxPalettes.onGlass(palette) } else palette) {
                        when (page) {
                            0 -> if (glass) GlassDesktop(
                                stats = stats,
                                desktopApps = desktopApps,
                                onLaunch = launch,
                                onCalendar = toggleCalendar,
                                onMonitor = { goTo(2) },
                            ) else LinuxDesktop(
                                stats = stats,
                                apps = apps,
                                desktopApps = desktopApps,
                                onLaunch = launch,
                                onActivities = { activities = true },
                                onRun = ::runInTerminal,
                            )
                            1 -> LinuxTerminal(
                                state = terminal,
                                apps = apps,
                                env = { cols -> makeEnv(cols) },
                                focusRequest = focusTerminal,
                                onFocusHandled = { focusTerminal = false },
                                active = pager.currentPage == 1,
                                onDesktop = { goTo(0) },
                            )
                            else -> LinuxMonitor(stats)
                        }
                        }
                    }
                }
                // Bottom docks (Fluid, elementary). Ubuntu's dock is on the left; Kali style keeps launchers in its panel.
                AnimatedVisibility(
                    !imeVisible && (glass || style == DesktopStyle.Fluid || style == DesktopStyle.Elementary),
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (glass) {
                            GlassDock(dock, pager.currentPage, onApps = openOverview, onTerminal = openTerminal, onLaunch = launch)
                        } else if (style == DesktopStyle.Elementary) {
                            PageDots(pager.currentPage, ::goTo)
                            PlankDock(
                                apps = dock,
                                page = pager.currentPage,
                                onWorkspace = ::goTo,
                                onTerminal = openTerminal,
                                onLaunch = launch,
                            )
                        } else {
                            WorkspaceSwitcher(pager.currentPage, ::goTo)
                            Dock(
                                apps = dock,
                                page = pager.currentPage,
                                onActivities = openOverview,
                                onTerminal = { goTo(1); focusTerminal = true },
                                onMonitor = { goTo(2) },
                                onLaunch = launch,
                            )
                        }
                    }
                }
            }
            }
            Scrim(menu || calendar, alpha = if (glass) 0.34f else if (palette.light) 0.18f else 0.3f) { closePopovers() }
            Popover(menu, Alignment.TopEnd, TransformOrigin(1f, 0f), top = popoverTop(style), bare = glass) {
                if (glass) GlassControls(
                    onStyle = { applyStyle(it) },
                    onTheme = { applyPalette(it) },
                    onSettings = { closePopovers(); onOpenSettings() },
                    onNotifications = { closePopovers(); onOpenNotifications() },
                    onMonitor = { closePopovers(); goTo(2) },
                    onExit = { closePopovers(); onExit() },
                    onLeave = { closePopovers() },
                ) else SystemMenu(
                    stats = stats,
                    onStyle = { applyStyle(it) },
                    onTheme = { applyPalette(it) },
                    onSettings = { closePopovers(); onOpenSettings() },
                    onNotifications = { closePopovers(); onOpenNotifications() },
                    onTerminal = { closePopovers(); goTo(1); focusTerminal = true },
                    onMonitor = { closePopovers(); goTo(2) },
                    onExit = { closePopovers(); onExit() },
                )
            }
            Popover(calendar, Alignment.TopCenter, TransformOrigin(0.5f, 0f), top = popoverTop(style)) {
                CalendarMenu(onNotifications = { closePopovers(); onOpenNotifications() })
            }
            if (glass) GlassApps(activities, apps, launch, onClose = { activities = false })
            else ActivitiesOverlay(activities, apps, launch, onClose = { activities = false })
            if (matrix) MatrixRain(onDone = { matrix = false })
        }
    }
}

// ---------------------------------------------------------------- backdrop

/** Gradient, two soft glows that drift with the pager (parallax) and a faint dot grid. */
@Composable
private fun Backdrop(pager: PagerState) {
    val p = LocalLinux.current
    Canvas(Modifier.fillMaxSize()) {
        drawRect(Brush.verticalGradient(listOf(p.bg, p.bg2)))
        val step = 22.dp.toPx()
        val dot = p.fg.copy(alpha = 0.05f)
        var y = step / 2f
        while (y < size.height) {
            var x = step / 2f
            while (x < size.width) {
                drawCircle(dot, radius = 1.dp.toPx(), center = Offset(x, y))
                x += step
            }
            y += step
        }
        if (p.id == "amber") {
            // CRT scanlines.
            var s = 0f
            while (s < size.height) {
                drawRect(Color.Black.copy(alpha = 0.12f), Offset(0f, s), Size(size.width, 1.dp.toPx()))
                s += 3.dp.toPx()
            }
        }
    }
    Canvas(Modifier.fillMaxSize()) {
        val pos = pager.currentPage + pager.currentPageOffsetFraction
        val shift = pos * size.width * 0.22f
        val r = size.width * 0.95f
        val a = Offset(size.width * 0.2f - shift, size.height * 0.18f)
        val b = Offset(size.width * 1.05f - shift * 0.6f, size.height * 0.72f)
        drawCircle(Brush.radialGradient(listOf(p.accent.copy(alpha = 0.16f), Color.Transparent), center = a, radius = r), radius = r, center = a)
        drawCircle(Brush.radialGradient(listOf(p.accent2.copy(alpha = 0.11f), Color.Transparent), center = b, radius = r), radius = r, center = b)
    }
}

// ---------------------------------------------------------------- top panel

@Composable
private fun TopPanel(
    stats: State<SystemHistory>,
    pager: PagerState,
    onActivities: () -> Unit,
    onClock: () -> Unit,
    onTray: () -> Unit,
) {
    val p = LocalLinux.current
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)) {
        val compact = maxWidth < 392.dp
        Box(
            Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(14.dp))
                .background(p.bg.copy(alpha = 0.78f))
                .border(1.dp, p.border.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
                .padding(horizontal = 5.dp),
        ) {
            Row(
                Modifier.align(Alignment.CenterStart).clip(RoundedCornerShape(10.dp)).clickable(onClick = onActivities)
                    .background(p.surfaceHi.copy(alpha = 0.55f)).padding(horizontal = 8.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!compact) {
                    Text("Activities", style = monoStyle(p.fg, 10.5.sp, bold = true))
                    Spacer(Modifier.width(6.dp))
                }
                WorkspaceDots(pager.currentPage)
            }
            Clock(compact, Modifier.align(Alignment.Center), onClock)
            Tray(stats, Modifier.align(Alignment.CenterEnd), onTray)
        }
    }
}

@Composable
private fun WorkspaceDots(page: Int) {
    val p = LocalLinux.current
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(3) { i ->
            val w by animateDpAsState(if (i == page) 16.dp else 6.dp, spring(stiffness = 500f), label = "wsDot")
            val c by animateColorAsState(if (i == page) p.accent else p.dim.copy(alpha = 0.6f), label = "wsDotC")
            Box(Modifier.size(width = w, height = 6.dp).clip(CircleShape).background(c))
        }
    }
}

@Composable
private fun Clock(compact: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val p = LocalLinux.current
    val context = LocalContext.current
    val now = rememberMinuteClock()
    val is24 = remember { android.text.format.DateFormat.is24HourFormat(context) }
    val time = now.format(DateTimeFormatter.ofPattern(if (is24) "HH:mm" else "h:mm", Locale.getDefault()))
    val date = now.format(DateTimeFormatter.ofPattern("MMM d", Locale.getDefault()))
    Row(
        modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!compact) {
            Text(date, style = monoStyle(p.dim, 11.sp, bold = true))
            Spacer(Modifier.width(6.dp))
        }
        Text(time, style = monoStyle(p.fg, 13.sp, bold = true))
    }
}

@Composable
private fun Tray(stats: State<SystemHistory>, modifier: Modifier, onClick: () -> Unit) {
    val p = LocalLinux.current
    val s = stats.value.now
    Row(
        modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        TrayMeter(s.cpu, p.heat(s.cpu), pct(s.cpu))
        TrayMeter(s.ram, p.blue, pct(s.ram))
        BatteryGlyph(s.battery.percent, s.battery.charging)
        Text("${s.battery.percent}", style = monoStyle(p.fg, 11.sp, bold = true))
    }
}

@Composable
internal fun TrayMeter(value: Float, color: Color, text: String) {
    val p = LocalLinux.current
    val anim by animateFloatAsState(value.coerceIn(0f, 1f), label = "tray")
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(width = 5.dp, height = 14.dp)) {
            val r = CornerRadius(2.dp.toPx())
            drawRoundRect(p.border, cornerRadius = r)
            val h = size.height * anim
            drawRoundRect(color, Offset(0f, size.height - h), Size(size.width, h), r)
        }
        Spacer(Modifier.width(3.dp))
        Text(text, style = monoStyle(p.fg, 11.sp, bold = true))
    }
}

@Composable
internal fun BatteryGlyph(percent: Int, charging: Boolean, normal: Color = LocalLinux.current.fg) {
    val p = LocalLinux.current
    val color = when {
        charging -> p.green
        percent <= 15 -> p.red
        percent <= 30 -> p.yellow
        else -> normal
    }
    Canvas(Modifier.size(width = 22.dp, height = 12.dp)) {
        val nub = 2.dp.toPx()
        val body = Size(size.width - nub, size.height)
        val stroke = 1.2.dp.toPx()
        drawRoundRect(color.copy(alpha = 0.8f), size = body, cornerRadius = CornerRadius(3.dp.toPx()), style = Stroke(stroke))
        drawRoundRect(color.copy(alpha = 0.8f), Offset(body.width, size.height * 0.3f), Size(nub, size.height * 0.4f), CornerRadius(1.dp.toPx()))
        val inset = 2.2.dp.toPx()
        val w = (body.width - inset * 2) * (percent / 100f)
        drawRoundRect(color, Offset(inset, inset), Size(w, body.height - inset * 2), CornerRadius(1.5.dp.toPx()))
        if (charging) {
            val cx = body.width / 2f
            val bolt = Path().apply {
                moveTo(cx + 1.5.dp.toPx(), 1.dp.toPx())
                lineTo(cx - 3.dp.toPx(), size.height * 0.56f)
                lineTo(cx, size.height * 0.56f)
                lineTo(cx - 1.5.dp.toPx(), size.height - 1.dp.toPx())
                lineTo(cx + 3.dp.toPx(), size.height * 0.44f)
                lineTo(cx, size.height * 0.44f)
                close()
            }
            drawPath(bolt, p.bg)
            drawPath(bolt, Color.White, style = Stroke(0.8.dp.toPx()))
        }
    }
}

// ---------------------------------------------------------------- workspace switcher + dock

@Composable
private fun WorkspaceSwitcher(page: Int, onSelect: (Int) -> Unit) {
    val p = LocalLinux.current
    Row(
        Modifier.padding(top = 6.dp, bottom = 6.dp).clip(RoundedCornerShape(50)).background(p.bg.copy(alpha = 0.6f))
            .border(1.dp, p.border.copy(alpha = 0.6f), RoundedCornerShape(50)).padding(horizontal = 4.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        workspaceNames.forEachIndexed { i, name ->
            val selected = i == page
            val bg by animateColorAsState(if (selected) p.accent.copy(alpha = 0.2f) else Color.Transparent, label = "wsBg")
            val fg by animateColorAsState(if (selected) p.accent else p.dim, label = "wsFg")
            Text(
                "${i + 1}:$name",
                style = monoStyle(fg, 10.sp, bold = selected),
                modifier = Modifier.clip(RoundedCornerShape(50)).background(bg).clickable { onSelect(i) }
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun Dock(
    apps: List<AppItem>,
    page: Int,
    onActivities: () -> Unit,
    onTerminal: () -> Unit,
    onMonitor: () -> Unit,
    onLaunch: (AppItem, Rect?) -> Unit,
) {
    val p = LocalLinux.current
    BoxWithConstraints(Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, bottom = 8.dp), contentAlignment = Alignment.Center) {
        val appSlots = ((maxWidth.value - 3 * 50 - 30) / 50).toInt().coerceIn(0, apps.size)
        Row(
            Modifier.clip(RoundedCornerShape(22.dp))
                .background(Brush.verticalGradient(listOf(p.surfaceHi.copy(alpha = 0.75f), p.surface.copy(alpha = 0.85f))))
                .border(1.dp, p.border, RoundedCornerShape(22.dp))
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            DockGlyph(Icons.Rounded.Apps, active = false, onActivities)
            DockGlyph(Icons.Rounded.Terminal, active = page == 1, onTerminal)
            DockGlyph(Icons.Rounded.Speed, active = page == 2, onMonitor)
            if (appSlots > 0) {
                Box(Modifier.padding(horizontal = 4.dp).size(width = 1.dp, height = 30.dp).background(p.border))
                apps.take(appSlots).forEach { DockApp(it, onLaunch) }
            }
        }
    }
}

@Composable
internal fun pressScale(source: MutableInteractionSource): Float {
    val pressed by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.86f else 1f, spring(dampingRatio = 0.45f, stiffness = 600f), label = "press")
    return s
}

@Composable
private fun DockGlyph(icon: ImageVector, active: Boolean, onClick: () -> Unit) {
    val p = LocalLinux.current
    val source = remember { MutableInteractionSource() }
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(48.dp)) {
        Box(
            Modifier.size(42.dp).scale(pressScale(source)).clip(RoundedCornerShape(12.dp))
                .background(Brush.linearGradient(listOf(p.accent.copy(alpha = 0.28f), p.accent2.copy(alpha = 0.12f))))
                .border(1.dp, p.accent.copy(alpha = if (active) 0.8f else 0.3f), RoundedCornerShape(12.dp))
                .clickable(source, indication = null, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = p.accent, modifier = Modifier.size(22.dp)) }
        Spacer(Modifier.height(3.dp))
        val dotAlpha by animateFloatAsState(if (active) 1f else 0f, label = "dockDot")
        Box(Modifier.size(width = 12.dp, height = 3.dp).clip(CircleShape).background(p.accent.copy(alpha = dotAlpha)))
    }
}

@Composable
private fun DockApp(app: AppItem, onLaunch: (AppItem, Rect?) -> Unit) {
    val source = remember { MutableInteractionSource() }
    var bounds by remember { mutableStateOf<Rect?>(null) }
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(48.dp)) {
        Box(
            Modifier.size(42.dp).scale(pressScale(source)).clickable(source, indication = null) { onLaunch(app, bounds) },
            contentAlignment = Alignment.Center,
        ) {
            AppIcon(entry = app.entry, size = 40.dp, themed = false, modifier = Modifier.onGloballyPositioned { bounds = it.boundsInRoot() })
        }
        Spacer(Modifier.height(6.dp))
    }
}

/** The desktop out of focus behind a floating panel, its colours a little richer, as they are through thick glass. */
@androidx.annotation.RequiresApi(31)
private fun desktopHaze(radius: Float): androidx.compose.ui.graphics.RenderEffect =
    androidx.compose.ui.graphics.BlurEffect(richer, radius, radius, androidx.compose.ui.graphics.TileMode.Clamp)

@get:androidx.annotation.RequiresApi(31)
private val richer by lazy {
    android.graphics.RenderEffect.createColorFilterEffect(
        android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix().apply { setSaturation(1.35f) }),
    ).asComposeRenderEffect()
}
