package app.kite.launcher.ui.linux

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kite.launcher.AppItem
import app.kite.launcher.system.SystemHistory
import app.kite.launcher.system.SystemStats
import app.kite.launcher.ui.components.AppIcon
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

private val noRipple = MutableInteractionSource()

/** Full-screen dimmer that closes a popover when tapped. */
@Composable
fun Scrim(visible: Boolean, alpha: Float = 0.45f, onDismiss: () -> Unit) {
    AnimatedVisibility(visible, enter = fadeIn(), exit = fadeOut()) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = alpha)).clickable(remember { MutableInteractionSource() }, indication = null, onClick = onDismiss))
    }
}

// ---------------------------------------------------------------- Activities (app overview)

@Composable
fun ActivitiesOverlay(
    visible: Boolean,
    apps: List<AppItem>,
    onLaunch: (AppItem, Rect?) -> Unit,
    onClose: () -> Unit,
) {
    val p = LocalLinux.current
    AnimatedVisibility(
        visible,
        enter = fadeIn() + scaleIn(initialScale = 0.94f),
        exit = fadeOut() + scaleOut(targetScale = 0.96f),
    ) {
        var query by rememberSaveable { mutableStateOf("") }
        var list by rememberSaveable { mutableStateOf(false) }
        val shown = remember(query, apps) {
            if (query.isBlank()) apps else apps.map { it to appScore(query, it) }.filter { it.second >= 20 }.sortedByDescending { it.second }.map { it.first }
        }
        Box(
            Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(p.bg.copy(alpha = 0.97f), p.bg2.copy(alpha = 0.97f))))
                .clickable(noRipple, indication = null) {},
        ) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().padding(horizontal = 14.dp)) {
                Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(LocalDesktopStyle.current.overviewTitle, style = uiStyle(p.fg, 20.sp, bold = true))
                        Text("/usr/bin · ${shown.size} of ${apps.size} executables", style = monoStyle(p.dim, 11.sp))
                    }
                    RoundIcon(if (list) Icons.Rounded.GridView else Icons.AutoMirrored.Rounded.ViewList, p.fg) { list = !list }
                    Spacer(Modifier.width(8.dp))
                    RoundIcon(Icons.Rounded.Close, p.fg, onClose)
                }
                // `find`-style search box.
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(p.surface.copy(alpha = 0.9f))
                        .border(1.dp, p.accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Search, null, tint = p.accent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("find -iname ", style = monoStyle(p.dim, 13.sp))
                    Box(Modifier.weight(1f)) {
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = monoStyle(p.accent, 13.sp, bold = true),
                            cursorBrush = SolidColor(p.accent),
                            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Go),
                            keyboardActions = KeyboardActions(onGo = { shown.firstOrNull()?.let { onLaunch(it, null) } }),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (query.isEmpty()) Text("'*'", style = monoStyle(p.dim.copy(alpha = 0.6f), 13.sp))
                    }
                }
                Spacer(Modifier.height(10.dp))
                LazyVerticalGrid(
                    columns = if (list) GridCells.Fixed(1) else GridCells.Adaptive(78.dp),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(if (list) 2.dp else 10.dp),
                ) {
                    if (shown.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                        Text("find: no matches for '$query'", style = monoStyle(p.red, 12.sp), modifier = Modifier.padding(16.dp))
                    }
                    items(shown, key = { it.key }) { app ->
                        if (list) AppRow(app, onLaunch) else AppTile(app, onLaunch)
                    }
                }
            }
        }
    }
}

@Composable
fun AppTile(app: AppItem, onLaunch: (AppItem, Rect?) -> Unit, modifier: Modifier = Modifier, iconSize: Int = 44) {
    val p = LocalLinux.current
    var bounds by remember { mutableStateOf<Rect?>(null) }
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).clickable { onLaunch(app, bounds) }.padding(vertical = 8.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AppIcon(entry = app.entry, size = iconSize.dp, themed = false, modifier = Modifier.onGloballyPositioned { bounds = it.boundsInRoot() })
        Spacer(Modifier.height(6.dp))
        Text(
            execName(app.label),
            style = monoStyle(p.fg, 10.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun AppRow(app: AppItem, onLaunch: (AppItem, Rect?) -> Unit) {
    val p = LocalLinux.current
    var bounds by remember { mutableStateOf<Rect?>(null) }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onLaunch(app, bounds) }.padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(entry = app.entry, size = 30.dp, themed = false, modifier = Modifier.onGloballyPositioned { bounds = it.boundsInRoot() })
        Spacer(Modifier.width(10.dp))
        Text("-rwxr-xr-x ", style = monoStyle(p.dim, 11.sp))
        Column(Modifier.weight(1f)) {
            Text(execName(app.label), style = monoStyle(p.green, 12.sp, bold = true), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(app.entry.packageName, style = monoStyle(p.dim, 9.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun RoundIcon(icon: ImageVector, tint: Color, onClick: () -> Unit) {
    val p = LocalLinux.current
    Box(
        Modifier.size(38.dp).clip(CircleShape).background(p.surfaceHi.copy(alpha = 0.8f)).border(1.dp, p.border, CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = tint, modifier = Modifier.size(19.dp)) }
}

// ---------------------------------------------------------------- popovers

@Composable
fun BoxScope.Popover(
    visible: Boolean,
    alignment: Alignment,
    origin: TransformOrigin,
    top: Dp = 54.dp,
    start: Dp = 10.dp,
    /** The content brings its own glass: no panel around it. */
    bare: Boolean = false,
    content: @Composable () -> Unit,
) {
    val shape = panelShape()
    val lightShadow = LocalDesktopStyle.current == DesktopStyle.Elementary
    AnimatedVisibility(
        visible,
        modifier = Modifier.align(alignment).statusBarsPadding().padding(top = top, start = if (bare) 0.dp else start, end = if (bare) 0.dp else 10.dp),
        enter = fadeIn() + scaleIn(initialScale = 0.9f, transformOrigin = origin) + slideInVertically { -it / 12 },
        exit = fadeOut() + scaleOut(targetScale = 0.94f, transformOrigin = origin) + slideOutVertically { -it / 16 },
    ) {
        if (bare) {
            content()
        } else if (LocalDesktopStyle.current == DesktopStyle.Glass) {
            Box(Modifier.widthIn(max = 340.dp).sheetGlass(shape).clickable(noRipple, indication = null) {}.padding(14.dp)) { content() }
        } else Box(
            Modifier.widthIn(max = 340.dp)
                .then(if (lightShadow) Modifier.shadow(10.dp, shape, ambientColor = Color.Black.copy(alpha = 0.3f), spotColor = Color.Black.copy(alpha = 0.35f)) else Modifier)
                .clip(shape)
                .background(Brush.verticalGradient(listOf(p().surfaceHi.copy(alpha = 0.97f), p().surface.copy(alpha = 0.98f))))
                .border(1.dp, p().border, shape)
                .clickable(noRipple, indication = null) {}
                .padding(14.dp),
        ) { content() }
    }
}

@Composable
private fun p(): LinuxPalette = LocalLinux.current

/** A tiny drawn preview of a desktop style: wallpaper tint, its panel and its dock placement. */
@Composable
private fun StylePreview(style: DesktopStyle, modifier: Modifier = Modifier) {
    val pal = LinuxPalettes.byId(style.defaultPalette)
    Canvas(modifier.size(width = 44.dp, height = 30.dp).clip(RoundedCornerShape(5.dp))) {
        drawRect(Brush.verticalGradient(listOf(pal.bg, pal.bg2)))
        val bar = size.height * 0.14f
        when (style) {
            DesktopStyle.Elementary -> {
                drawRect(pal.surface.copy(alpha = 0.85f), size = androidx.compose.ui.geometry.Size(size.width, bar))
                val w = size.width * 0.5f
                drawRoundRect(
                    pal.surfaceHi.copy(alpha = 0.9f), Offset((size.width - w) / 2f, size.height * 0.74f),
                    androidx.compose.ui.geometry.Size(w, size.height * 0.18f), androidx.compose.ui.geometry.CornerRadius(4f),
                )
                drawCircle(pal.accent, radius = size.height * 0.05f, center = Offset(size.width / 2f, size.height * 0.83f))
            }
            DesktopStyle.Ubuntu -> {
                drawRect(Color.Black, size = androidx.compose.ui.geometry.Size(size.width, bar))
                drawRect(Color(0xFF1D1D1D), Offset(0f, bar), androidx.compose.ui.geometry.Size(size.width * 0.16f, size.height - bar))
                drawCircle(pal.accent, radius = size.height * 0.04f, center = Offset(size.width * 0.03f, size.height * 0.35f))
            }
            DesktopStyle.Kali -> {
                drawRect(pal.surface, size = androidx.compose.ui.geometry.Size(size.width, bar))
                for (i in 0 until 3) drawRect(
                    if (i == 0) pal.accent else pal.border,
                    Offset(size.width * (0.3f + i * 0.1f), bar * 0.2f), androidx.compose.ui.geometry.Size(size.width * 0.07f, bar * 0.6f),
                )
            }
            DesktopStyle.Glass -> {
                drawRect(Brush.linearGradient(listOf(Color(0xFF35598C), Color(0xFF8FA9D2), Color(0xFFB77F92))))
                val white = Color.White.copy(alpha = 0.38f)
                val card = androidx.compose.ui.geometry.Size(size.width * 0.36f, size.height * 0.34f)
                val round = androidx.compose.ui.geometry.CornerRadius(5f)
                drawRoundRect(white, Offset(size.width * 0.1f, size.height * 0.16f), card, round)
                drawRoundRect(white, Offset(size.width * 0.54f, size.height * 0.16f), card, round)
                drawRoundRect(white, Offset(size.width * 0.2f, size.height * 0.74f), androidx.compose.ui.geometry.Size(size.width * 0.6f, size.height * 0.18f), round)
            }
            DesktopStyle.Fluid -> {
                drawRoundRect(pal.surfaceHi, Offset(size.width * 0.05f, size.height * 0.05f), androidx.compose.ui.geometry.Size(size.width * 0.9f, bar), androidx.compose.ui.geometry.CornerRadius(3f))
                drawRoundRect(pal.surfaceHi, Offset(size.width * 0.15f, size.height * 0.76f), androidx.compose.ui.geometry.Size(size.width * 0.7f, size.height * 0.17f), androidx.compose.ui.geometry.CornerRadius(4f))
                drawCircle(pal.accent, radius = size.height * 0.05f, center = Offset(size.width * 0.3f, size.height * 0.845f))
            }
        }
    }
}

/** Desktop style picker (2 × 2) followed by palette swatches; used in the system menu. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ThemePicker(onStyle: (DesktopStyle) -> Unit, onTheme: (LinuxPalette) -> Unit) {
    val p = LocalLinux.current
    val current = LocalDesktopStyle.current
    Text("Desktop style", style = uiStyle(p.dim, 10.sp, bold = true))
    Spacer(Modifier.height(6.dp))
    DesktopStyle.entries.chunked(2).forEach { pair ->
        Row(Modifier.padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            pair.forEach { st ->
                val selected = st == current
                Row(
                    Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                        .background(if (selected) p.accent.copy(alpha = 0.16f) else p.bg.copy(alpha = 0.4f))
                        .border(if (selected) 1.5.dp else 1.dp, if (selected) p.accent else p.border, RoundedCornerShape(10.dp))
                        .clickable { onStyle(st) }.padding(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StylePreview(st)
                    Spacer(Modifier.width(6.dp))
                    Text(st.title, style = uiStyle(if (selected) p.accent else p.fg, 10.5.sp, bold = selected), maxLines = 2)
                }
            }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
    }
    Spacer(Modifier.height(4.dp))
    Text("Colours", style = uiStyle(p.dim, 10.sp, bold = true))
    Spacer(Modifier.height(6.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        LinuxPalettes.all.forEach { pal ->
            val selected = pal.id == p.id
            Box(
                Modifier.size(28.dp).clip(CircleShape)
                    .border(if (selected) 2.dp else 1.dp, if (selected) p.fg else p.border, CircleShape)
                    .clickable { onTheme(pal) }.padding(3.dp).clip(CircleShape)
                    .background(Brush.sweepGradient(listOf(pal.bg, pal.accent, pal.accent2, pal.bg))),
            )
        }
    }
}

/** The quick-settings menu behind the tray. */
@Composable
fun SystemMenu(
    stats: State<SystemHistory>,
    onStyle: (DesktopStyle) -> Unit,
    onTheme: (LinuxPalette) -> Unit,
    onSettings: () -> Unit,
    onNotifications: () -> Unit,
    onTerminal: () -> Unit,
    onMonitor: () -> Unit,
    onExit: () -> Unit,
) {
    val p = LocalLinux.current
    val s = stats.value.now
    Column(Modifier.width(312.dp).verticalScroll(rememberScrollState())) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(Brush.linearGradient(listOf(p.accent, p.accent2))), contentAlignment = Alignment.Center) {
                Text("o", style = monoStyle(p.bg, 18.sp, bold = true))
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("${Shell.USER}@${Shell.HOST}", style = monoStyle(p.fg, 13.sp, bold = true))
                Text("up ${SystemStats.formatDuration(s.uptimeMs)} · ${deviceName()}", style = monoStyle(p.dim, 10.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            RoundIcon(Icons.Rounded.PowerSettingsNew, p.red, onExit)
        }
        Spacer(Modifier.height(14.dp))
        MenuMeter("cpu", s.cpu, pct(s.cpu), p.heat(s.cpu))
        MenuMeter("mem", s.ram, "${SystemStats.formatBytes(s.ramUsed)} · ${pct(s.ram)}", p.blue)
        MenuMeter("bat", s.battery.percent / 100f, "${s.battery.percent}%" + if (s.battery.charging) " ⚡" else "", if (s.battery.charging) p.green else p.accent)
        MenuMeter("dsk", s.storage, pct(s.storage), p.yellow)
        Spacer(Modifier.height(12.dp))
        ThemePicker(onStyle, onTheme)
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MenuButton(Icons.Rounded.Terminal, "Terminal", Modifier.weight(1f), onTerminal)
            MenuButton(Icons.Rounded.Speed, "Monitor", Modifier.weight(1f), onMonitor)
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MenuButton(Icons.Rounded.Settings, "Settings", Modifier.weight(1f), onSettings)
            MenuButton(Icons.Rounded.Notifications, "Alerts", Modifier.weight(1f), onNotifications)
        }
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.red.copy(alpha = 0.14f))
                .border(1.dp, p.red.copy(alpha = 0.4f), RoundedCornerShape(12.dp)).clickable(onClick = onExit).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(Icons.Rounded.PowerSettingsNew, null, tint = p.red, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Exit Linux mode", style = monoStyle(p.red, 12.sp, bold = true))
        }
    }
}

@Composable
private fun MenuMeter(label: String, value: Float, text: String, color: Color) {
    val p = LocalLinux.current
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = monoStyle(p.dim, 11.sp, bold = true), modifier = Modifier.width(34.dp))
        Box(Modifier.weight(1f)) { GlowBar(value, color, height = 8.dp) }
        Text(text, style = monoStyle(p.fg, 10.sp), modifier = Modifier.width(96.dp), textAlign = TextAlign.End, maxLines = 1)
    }
}

@Composable
private fun MenuButton(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    val p = LocalLinux.current
    Row(
        modifier.clip(RoundedCornerShape(12.dp)).background(p.bg.copy(alpha = 0.55f)).border(1.dp, p.border, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = p.accent, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, style = uiStyle(p.fg, 12.sp, bold = true), maxLines = 1)
    }
}

/** The clock's drop-down: month calendar plus a shortcut to the real notification shade. */
@Composable
fun CalendarMenu(onNotifications: () -> Unit) {
    val p = LocalLinux.current
    val today = remember { LocalDate.now() }
    val first = today.withDayOfMonth(1)
    val offset = first.dayOfWeek.value % 7
    val days = first.lengthOfMonth()
    Column(Modifier.width(300.dp)) {
        Text(today.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault()), style = uiStyle(p.dim, 11.sp, bold = true))
        Text(
            "${today.dayOfMonth} ${today.month.getDisplayName(TextStyle.FULL, Locale.getDefault())} ${today.year}",
            style = uiStyle(p.fg, 18.sp, bold = true),
        )
        Spacer(Modifier.height(10.dp))
        val headers = listOf("Su", "Mo", "Tu", "We", "Th", "Fr", "Sa")
        Row { headers.forEach { Text(it, style = uiStyle(p.dim, 11.sp, bold = true), modifier = Modifier.weight(1f), textAlign = TextAlign.Center) } }
        var day = 1 - offset
        while (day <= days) {
            Row(Modifier.padding(vertical = 2.dp)) {
                for (c in 0 until 7) {
                    val d = day + c
                    val isToday = d == today.dayOfMonth
                    Box(Modifier.weight(1f).height(30.dp), contentAlignment = Alignment.Center) {
                        if (d in 1..days) {
                            if (isToday) Box(Modifier.size(28.dp).clip(CircleShape).background(p.accent))
                            Text("$d", style = uiStyle(if (isToday) p.bg else if (c == 0 || c == 6) p.dim else p.fg, 12.sp, bold = isToday))
                        }
                    }
                }
            }
            day += 7
        }
        Spacer(Modifier.height(10.dp))
        MenuButton(Icons.Rounded.Notifications, "Open notifications", Modifier.fillMaxWidth(), onNotifications)
    }
}

// ---------------------------------------------------------------- matrix easter egg

private const val MATRIX_MS = 6500L
private const val GLYPHS = "01ｱｲｳｴｵｶｷｸｹｺｻｼｽｾｿﾀﾁﾂﾃﾄﾅﾆﾇﾈﾉﾊﾋﾌﾍﾎﾏﾐﾑﾒﾓﾔﾕﾖﾗﾘﾙﾚﾛﾜ<>{}=+*#\$%&~"

/** Falling glyph rain in the theme colour; tap or wait ~6 s to dismiss. */
@Composable
fun MatrixRain(onDone: () -> Unit) {
    val p = LocalLinux.current
    val measurer = rememberTextMeasurer()
    val style = monoStyle(Color.White, 15.sp, bold = true)
    val layouts = remember(measurer) { GLYPHS.map { measurer.measure(it.toString(), style) } }
    val message = remember(measurer) { measurer.measure("wake up, otter…", monoStyle(Color.White, 20.sp, bold = true)) }
    var time by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        while (time < MATRIX_MS) withFrameNanos { time = (it - start) / 1_000_000L }
        onDone()
    }
    Canvas(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, indication = null, onClick = onDone)) {
        val t = time
        val fade = (minOf(t / 400f, (MATRIX_MS - t) / 600f)).coerceIn(0f, 1f)
        drawRect(Color.Black.copy(alpha = 0.88f * fade))
        val cell = 18.dp.toPx()
        val colsN = (size.width / cell).toInt() + 1
        val rows = (size.height / cell).toInt() + 1
        val trail = 16
        for (c in 0 until colsN) {
            val seed = c * 7919 + 13
            val speed = 9f + (seed % 11)
            val offset = (seed * 31) % (rows + trail)
            val head = ((t / 1000f * speed + offset) % (rows + trail)).toInt()
            for (k in 0 until trail) {
                val r = head - k
                if (r < 0 || r >= rows) continue
                val idx = ((c * 131 + r * 17 + (t / 140) * (if (k == 0) 7 else 1)) % layouts.size).toInt()
                val a = (1f - k / trail.toFloat()) * fade
                drawText(layouts[idx], color = if (k == 0) Color.White else p.accent, topLeft = Offset(c * cell, r * cell), alpha = a)
            }
        }
        val typed = (t / 1200f).coerceIn(0f, 1f)
        drawText(
            message,
            color = p.accent2,
            topLeft = Offset((size.width - message.size.width) / 2f, size.height * 0.42f),
            alpha = fade * typed,
        )
    }
}
