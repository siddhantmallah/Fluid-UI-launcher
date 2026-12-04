package app.kite.launcher.ui.setup

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.selection.selectable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.animation.core.snap
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Spa
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kite.launcher.AppItem
import app.kite.launcher.data.IconLook
import app.kite.launcher.data.IconShape
import app.kite.launcher.data.ItemType
import app.kite.launcher.data.Settings
import app.kite.launcher.data.ThemeMode
import app.kite.launcher.data.WallpaperStore
import app.kite.launcher.system.SystemActions
import app.kite.launcher.ui.components.AppIcon
import app.kite.launcher.ui.components.LocalIconOverrides
import app.kite.launcher.ui.fluid.LiquidSwitch
import app.kite.launcher.ui.settings.rememberSampleApps
import kotlinx.coroutines.launch
import kotlin.math.abs

internal const val MAX_APPS = 12

internal data class WidgetOption(val type: ItemType, val title: String, val blurb: String, val icon: ImageVector)

internal val WidgetOptions = listOf(
    WidgetOption(ItemType.Today, "Today", "Your day in a line: weather, plans and what's unread", Icons.Rounded.AutoAwesome),
    WidgetOption(ItemType.Glance, "At a Glance", "Date, weather, next event and alarms", Icons.Rounded.WbSunny),
    WidgetOption(ItemType.Health, "System health", "Live CPU, memory, battery and temperature", Icons.Rounded.Speed),
    WidgetOption(ItemType.Pet, "Buddy", "Mika or Tetsu on your home", Icons.Rounded.Pets),
)

internal data class PermissionOption(
    val key: String,
    val icon: ImageVector,
    val title: String,
    val line: String,
    /** What turning it on gives you, as short chips. */
    val unlocks: List<String>,
    val granted: Boolean,
    val onAllow: () -> Unit,
)

internal data class SummaryRow(val icon: ImageVector, val label: String, val value: String)

/** Where a step's sheet sits and how it moves: from the wizard to each step. */
internal class SheetGeometry(val top: Dp, val offset: () -> Float, val pageWidthPx: Float, val bottomSpace: Dp)

@Composable
private fun Sheet(g: SheetGeometry, scrollable: Boolean = true, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) =
    StepSheet(g.top, g.offset, g.pageWidthPx, g.bottomSpace, scrollable, content)

// ---- 1. Welcome --------------------------------------------------------------------------------

@Composable
internal fun WelcomeStep(g: SheetGeometry) {
    val cs = MaterialTheme.colorScheme
    Sheet(g) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(4.dp))
            Text(
                "Pick your buddy",
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp),
                color = cs.onSurface,
                modifier = Modifier.rise(1),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "They'll hang from your camera in the app drawer and live on your home screen. Swap any time in Settings.",
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.rise(2),
            )
            Spacer(Modifier.height(16.dp))
            BuddyPicker(Modifier.fillMaxWidth().rise(3))
        }
    }
}

/**
 * Two buddy cards over a liquid highlight: picking the other one sends the highlight flowing across, stretching
 * into a gooey bridge and snapping into place (a metaball effect on Android 12+, a plain slide before that).
 */
@Composable
private fun BuddyPicker(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val reduced = LocalReducedMotion.current
    val chosen = app.kite.launcher.ui.mascot.anime.rememberBuddy()
    val target = chosen.ordinal.toFloat()
    // Two springs chase the choice: a quick head and a lazy tail, so the blob stretches as it travels.
    val head by animateFloatAsState(target, if (reduced) snap() else spring(dampingRatio = 0.62f, stiffness = 420f), label = "goo head")
    val tail by animateFloatAsState(target, if (reduced) snap() else spring(dampingRatio = 0.8f, stiffness = 110f), label = "goo tail")
    var hops by remember { mutableIntStateOf(0) }
    val blob = cs.primaryContainer
    Box(modifier.height(196.dp)) {
        Canvas(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    if (android.os.Build.VERSION.SDK_INT >= 31) renderEffect = app.kite.launcher.ui.fluid.gooEffect(14.dp.toPx())
                },
        ) {
            val gap = 12.dp.toPx()
            val cw = (size.width - gap) / 2f
            val r = 26.dp.toPx()
            fun card(at: Float, inset: Float) {
                val x = at * (cw + gap)
                drawRoundRect(blob, Offset(x + inset, inset), Size(cw - inset * 2, size.height - inset * 2), androidx.compose.ui.geometry.CornerRadius(r))
            }
            card(head, 0f)
            // The trailing drop: smaller, so it necks down between the two and pinches off on arrival.
            if (abs(head - tail) > 0.01f) {
                val x = tail * (cw + gap) + cw / 2f
                drawCircle(blob, size.height * 0.26f, Offset(x, size.height / 2f))
                val mx = ((head + tail) / 2f) * (cw + gap) + cw / 2f
                drawCircle(blob, size.height * 0.16f, Offset(mx, size.height / 2f))
            }
        }
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for (b in app.kite.launcher.ui.mascot.anime.Buddy.entries) {
                val selected = b == chosen
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(26.dp))
                        .border(if (selected) 0.dp else 1.dp, cs.outlineVariant.copy(alpha = if (selected) 0f else 0.6f), RoundedCornerShape(26.dp))
                        .selectable(selected = selected, role = androidx.compose.ui.semantics.Role.RadioButton) {
                            if (!selected) {
                                app.kite.launcher.ui.mascot.anime.BuddySettings.setBuddy(context, b)
                                hops++
                            }
                        }
                        .padding(top = 6.dp, bottom = 10.dp),
                ) {
                    app.kite.launcher.ui.mascot.anime.BuddyFigure(
                        b,
                        Modifier.weight(1f).fillMaxWidth(),
                        act = if (selected) (if (b == app.kite.launcher.ui.mascot.anime.Buddy.Mika) app.kite.launcher.ui.mascot.anime.Act.Peace else app.kite.launcher.ui.mascot.anime.Act.Flex) else app.kite.launcher.ui.mascot.anime.Act.Idle,
                        animate = !reduced,
                        hopKey = if (selected) hops else null,
                    )
                    Text(b.label, style = MaterialTheme.typography.titleMedium, color = if (selected) cs.onPrimaryContainer else cs.onSurface)
                    Text(
                        b.tagline,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (selected) cs.onPrimaryContainer.copy(alpha = 0.8f) else cs.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun FeatureTile(icon: ImageVector, title: String, line: String, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(cs.surfaceContainer.copy(alpha = 0.7f))
            .padding(horizontal = 8.dp, vertical = 12.dp)
            .semantics(mergeDescendants = true) { },
    ) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(cs.primaryContainer), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = cs.onPrimaryContainer, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(title, style = MaterialTheme.typography.titleSmall, color = cs.onSurface, maxLines = 1)
        Text(line, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, textAlign = TextAlign.Center, maxLines = 2, minLines = 2)
    }
}

// ---- 2. Default home ---------------------------------------------------------------------------

@Composable
internal fun HomeStep(g: SheetGeometry, isDefault: Boolean, onSetDefault: () -> Unit, onChange: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Sheet(g) {
        SheetHeader(
            "Home screen",
            "Make Fluid AI your home",
            "So the Home button and the home gesture always bring you here. You can switch back any time.",
        )
        Spacer(Modifier.height(20.dp))
        AnimatedContent(
            isDefault,
            transitionSpec = { (fadeIn(tween(260)) + scaleIn(spring(dampingRatio = 0.6f, stiffness = 380f), initialScale = 0.9f)) togetherWith fadeOut(tween(120)) },
            label = "home role",
            modifier = Modifier.rise(3),
        ) { done ->
            if (done) {
              Column(Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(26.dp))
                        .background(cs.primaryContainer.copy(alpha = 0.6f))
                        .padding(18.dp)
                        .semantics(mergeDescendants = true) { },
                ) {
                    Box(Modifier.size(48.dp).clip(CircleShape).background(cs.primary), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Check, contentDescription = null, tint = cs.onPrimary, modifier = Modifier.size(28.dp))
                    }
                    Column(Modifier.padding(start = 16.dp)) {
                        Text("Fluid AI is your home screen", style = MaterialTheme.typography.titleMedium, color = cs.onPrimaryContainer)
                        Text("Press Home any time to come back here.", style = MaterialTheme.typography.bodyMedium, color = cs.onPrimaryContainer.copy(alpha = 0.8f))
                    }
                }
                androidx.compose.material3.TextButton(onClick = onChange, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Text("Use a different home app")
                }
              }
            } else {
                Column(Modifier.fillMaxWidth()) {
                    PillButton("Set as default home", onSetDefault, Modifier.fillMaxWidth(), icon = Icons.Rounded.Home, tonal = true)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Your phone will ask which home app to use. Choose Fluid AI.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

// ---- 3. Look -----------------------------------------------------------------------------------

@Composable
internal fun LookStep(
    g: SheetGeometry,
    settings: Settings,
    onTheme: (ThemeMode) -> Unit,
    onLook: (IconLook) -> Unit,
    onShape: (IconShape) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val samples = rememberSampleApps(3)
    Sheet(g) {
        SheetHeader("Look", "Make it look right", "The preview above changes as you tap. Fine-tune it later in Settings.")
        Column(Modifier.rise(3)) {
            SectionLabel("Theme")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ThemeMode.entries.forEach { mode ->
                    ChoiceCard(settings.themeMode == mode, { onTheme(mode) }, Modifier.weight(1f)) {
                        ThemeSwatch(mode, Modifier.fillMaxWidth().height(52.dp))
                        Text(mode.label, style = MaterialTheme.typography.labelLarge, color = cs.onSurface, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            }
            SectionLabel("Icon style")
        }
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(end = 8.dp),
            modifier = Modifier.rise(4),
        ) {
            items(IconLook.entries) { look ->
                ChoiceCard(settings.iconLook == look, { onLook(look) }, Modifier.width(132.dp)) {
                    CompositionLocalProvider(LocalIconOverrides provides samples.associate { it.key to "look:${look.name}" }) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            samples.forEach { entry -> AppIcon(entry, 32.dp, themed = false) }
                        }
                    }
                    Text(look.label, style = MaterialTheme.typography.titleSmall, color = cs.onSurface, modifier = Modifier.padding(top = 10.dp))
                    Text(look.blurb, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Column(Modifier.rise(5)) {
            SectionLabel("Icon shape · ${settings.iconShape.label}")
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(cs.surfaceContainer.copy(alpha = 0.7f))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                IconShape.entries.forEach { shape -> ShapeSwatch(shape, settings.iconShape == shape) { onShape(shape) } }
            }
        }
    }
}

// ---- 4. Clock ----------------------------------------------------------------------------------

@Composable
internal fun ClockStep(g: SheetGeometry, style: String, showClock: Boolean, onStyle: (String) -> Unit, onShowClock: (Boolean) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val reduced = LocalReducedMotion.current
    val pager = rememberPagerState(initialPage = ClockStyles.indexOf(style).coerceAtLeast(0)) { ClockStyles.size }
    val currentStyle by rememberUpdatedState(style)
    val pick by rememberUpdatedState(onStyle)
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.collect { i -> ClockStyles.getOrNull(i)?.let { if (it != currentStyle) pick(it) } }
    }
    fun select(i: Int) {
        scope.launch { if (reduced) pager.scrollToPage(i) else pager.animateScrollToPage(i, animationSpec = spring(dampingRatio = 0.85f, stiffness = 300f)) }
    }
    val dim by animateFloatAsState(if (showClock) 1f else 0.45f, label = "clock shown")
    Sheet(g) {
        SheetHeader("Clock", "Choose a clock", "Swipe through the styles. It sits at the top of your home screen.")
        Spacer(Modifier.height(16.dp))
        HorizontalPager(
            state = pager,
            contentPadding = PaddingValues(horizontal = 30.dp),
            pageSpacing = 12.dp,
            modifier = Modifier
                .fillMaxWidth()
                .height(196.dp)
                .rise(3)
                .graphicsLayer {
                    // Bleed out to the sheet's edges so neighbours peek in.
                    alpha = dim
                },
        ) { i ->
            val name = ClockStyles[i]
            val shape = RoundedCornerShape(30.dp)
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val d = abs((pager.currentPage - i) + pager.currentPageOffsetFraction).coerceIn(0f, 1f)
                        scaleX = 1f - 0.1f * d
                        scaleY = 1f - 0.1f * d
                        alpha = 1f - 0.45f * d
                    }
                    .clip(shape)
                    .background(Brush.linearGradient(listOf(cs.primaryContainer, cs.tertiaryContainer.copy(alpha = 0.85f))))
                    .clickable(role = Role.RadioButton) { select(i) }
                    .semantics {
                        contentDescription = "$name clock"
                        selected = name == style
                    },
            ) {
                ClockFace(name, cs.onPrimaryContainer, 150.dp, Modifier.align(Alignment.Center).padding(horizontal = 12.dp))
                Text(
                    name,
                    style = MaterialTheme.typography.labelLarge,
                    color = cs.onPrimaryContainer.copy(alpha = 0.8f),
                    modifier = Modifier.align(Alignment.BottomStart).padding(start = 18.dp, bottom = 12.dp),
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).rise(4),
        ) {
            ClockStyles.forEachIndexed { i, name ->
                val on = name == style
                val bg by animateColorAsState(if (on) cs.primary else cs.surfaceContainerHigh, label = "clock chip")
                val fg by animateColorAsState(if (on) cs.onPrimary else cs.onSurfaceVariant, label = "clock chip ink")
                Box(
                    Modifier
                        .heightIn(min = 48.dp)
                        .clip(CircleShape)
                        .background(bg)
                        .clickable(role = Role.RadioButton) { select(i) }
                        .semantics { selected = on }
                        .padding(horizontal = 18.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(name, style = MaterialTheme.typography.labelLarge, color = fg) }
            }
        }
        Spacer(Modifier.height(14.dp))
        ToggleRow(
            title = "Show the clock",
            line = if (showClock) "On your home screen" else "Hidden. The status bar still shows the time.",
            checked = showClock,
            onChange = onShowClock,
            modifier = Modifier.rise(5),
        )
    }
}

/** A full-width row with a liquid switch; the whole row is the touch target. */
@Composable
internal fun ToggleRow(title: String, line: String, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    val cs = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(cs.surfaceContainer.copy(alpha = 0.8f))
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 64.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = cs.primary, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
            AnimatedContent(line, transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(100)) }, label = "toggle line") {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
            }
        }
        LiquidSwitch(checked, onChange, Modifier.clearAndSetSemantics { })
    }
}

// ---- 5. Widgets --------------------------------------------------------------------------------

@Composable
internal fun WidgetsStep(g: SheetGeometry, settings: Settings, selected: Set<ItemType>, placed: Set<ItemType>, removed: Set<ItemType>, onToggle: (ItemType) -> Unit) {
    Sheet(g) {
        SheetHeader("Widgets", "Add some widgets", "Tap the ones you like. They go on your home screen when you finish.")
        Spacer(Modifier.height(16.dp))
        WidgetOptions.chunked(2).forEachIndexed { r, pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 10.dp).rise(3 + r)) {
                pair.forEach { option ->
                    val already = option.type in placed
                    val on = if (already) option.type !in removed else option.type in selected
                    WidgetTile(option, settings, on = on, already = already, modifier = Modifier.weight(1f)) { onToggle(option.type) }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun WidgetTile(option: WidgetOption, settings: Settings, on: Boolean, already: Boolean, modifier: Modifier, onToggle: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val reduced = LocalReducedMotion.current
    val shape = RoundedCornerShape(24.dp)
    val interaction = remember { MutableInteractionSource() }
    val edge by animateColorAsState(if (on) cs.primary else cs.outlineVariant.copy(alpha = 0.5f), label = "tile edge")
    val fill by animateColorAsState(if (on) cs.primaryContainer.copy(alpha = 0.45f) else cs.surfaceContainer.copy(alpha = 0.75f), label = "tile fill")
    val ink = cs.onPrimaryContainer
    Box(modifier.springyPress(interaction, 0.95f)) {
        Column(Modifier.fillMaxWidth().clip(shape).background(fill).border(if (on) 2.dp else 1.dp, edge, shape)) {
            BoxWithConstraints(
                Modifier
                    .fillMaxWidth()
                    .height(112.dp)
                    .background(Brush.linearGradient(listOf(cs.primaryContainer, cs.tertiaryContainer.copy(alpha = 0.8f)))),
                contentAlignment = Alignment.Center,
            ) {
                when (option.type) {
                    ItemType.Today -> TodayMini(ink, Modifier.fillMaxSize().padding(10.dp), textSize = 14f)
                    ItemType.Health -> HealthMini(ink, Modifier.fillMaxSize().padding(10.dp))
                    ItemType.Pet -> app.kite.launcher.ui.mascot.anime.BuddyFigure(app.kite.launcher.ui.mascot.anime.rememberBuddy(), Modifier.size(84.dp), act = app.kite.launcher.ui.mascot.anime.Act.Wave, animate = !reduced)
                    else -> {
                        // The real At a Glance, scaled down to fit.
                        val w = maxWidth.value
                        ScaledBox(300.dp, 96.dp, { (w * 0.92f / 300f).coerceAtMost(1f) }) {
                            app.kite.launcher.ui.home.GlanceWidget(settings, ink, null, Modifier.fillMaxSize())
                        }
                    }
                }
                CheckDot(on, muted = false, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp))
            }
            Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                Text(option.title, style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
                Text(
                    when {
                        already && on -> "On your home screen · tap to remove"
                        already -> "Will be removed from your home screen"
                        else -> option.blurb
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 2,
                    minLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        // One touch target over the whole tile, so the live preview inside never steals the tap.
        Box(
            Modifier
                .matchParentSize()
                .clip(shape)
                .toggleable(value = on, role = Role.Checkbox, interactionSource = interaction, indication = ripple(), onValueChange = { onToggle() })
                .semantics { contentDescription = "${option.title}. ${if (already) "On your home screen" else option.blurb}" },
        )
    }
}

// ---- 6. Apps -----------------------------------------------------------------------------------

@Composable
internal fun AppsStep(
    g: SheetGeometry,
    apps: List<AppItem>,
    selected: List<String>,
    onHome: Set<String>,
    suggested: List<String>,
    themed: Boolean,
    place: Boolean,
    onPlace: (Boolean) -> Unit,
    source: PickSource,
    picking: Boolean,
    usageOn: Boolean,
    onPickForMe: () -> Unit,
    onClear: () -> Unit,
    onToggle: (String) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    var query by rememberSaveable { mutableStateOf("") }
    val picked = selected.count { it !in onHome }
    val full = picked >= MAX_APPS
    // Suggestions first (in a fixed order, so nothing jumps around as you tap), then everything A–Z.
    val ordered = remember(apps, suggested) {
        val first = suggested.mapNotNull { k -> apps.firstOrNull { it.key == k } }
        val firstKeys = first.map { it.key }.toSet()
        first + apps.filter { it.key !in firstKeys }
    }
    val shown = remember(ordered, query) {
        val q = query.trim()
        if (q.isEmpty()) ordered else ordered.filter { it.label.contains(q, ignoreCase = true) }
    }
    Sheet(g, scrollable = false) {
        SheetHeader(
            "Your apps",
            "Bring your home screen over",
            "Your old launcher keeps its layout private, so Fluid AI rebuilds it from the apps you use. Change anything below.",
        )
        Spacer(Modifier.height(12.dp))
        LazyVerticalGrid(
            columns = GridCells.Adaptive(80.dp),
            contentPadding = PaddingValues(bottom = g.bottomSpace),
            modifier = Modifier.fillMaxWidth().weight(1f),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "pick") {
                PickForMeCard(source, picking, usageOn, onPickForMe, Modifier.padding(bottom = 10.dp))
            }
            item(span = { GridItemSpan(maxLineSpan) }, key = "place") {
                ToggleRow(
                    title = "Add these to my home screen",
                    line = when {
                        !place -> "Nothing will be placed. Your picks stay here if you change your mind."
                        picked == 0 -> "Pick some apps below, or tap Pick for me."
                        picked == 1 -> "1 app goes on your home screen when you finish."
                        else -> "$picked apps go on your home screen when you finish."
                    },
                    checked = place,
                    onChange = onPlace,
                    icon = Icons.Rounded.Home,
                    modifier = Modifier.padding(bottom = 10.dp),
                )
            }
            item(span = { GridItemSpan(maxLineSpan) }, key = "search") {
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search apps") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, contentDescription = "Clear search") }
                        }
                    },
                    singleLine = true,
                    shape = CircleShape,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = cs.surfaceContainerHigh,
                        unfocusedContainerColor = cs.surfaceContainerHigh,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item(span = { GridItemSpan(maxLineSpan) }, key = "count") {
                CountRow(picked, full, place, onClear)
            }
            items(shown, key = { it.key }) { item ->
                val home = item.key in onHome
                val on = !home && item.key in selected
                AppCell(item, on, home, themed, enabled = !home && (on || !full)) { onToggle(item.key) }
            }
            if (shown.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        if (apps.isEmpty()) "Loading your apps…" else "No apps match \"${query.trim()}\"",
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(32.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun PickForMeCard(source: PickSource, picking: Boolean, usageOn: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val title = if (source == PickSource.Usage || usageOn) "Rebuild from my apps" else "Use the apps I use most"
    val line = when {
        picking -> "Looking at the apps on this phone…"
        source == PickSource.Usage -> "Rebuilt from what you used most in the last two weeks. Tap to do it again."
        !usageOn -> "Tap and allow Usage access: the apps you really use, in place of these common picks."
        source == PickSource.Defaults -> "Not much use recorded yet, so these are your essentials and popular apps."
        else -> "Up to $MAX_APPS apps you'll actually use, chosen and placed for you"
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .springyPress(interaction, 0.96f)
            .clip(RoundedCornerShape(26.dp))
            .background(Brush.linearGradient(listOf(cs.primaryContainer, cs.tertiaryContainer)))
            .clickable(interaction, ripple(), enabled = !picking, role = Role.Button, onClick = onClick)
            .heightIn(min = 76.dp)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .semantics(mergeDescendants = true) { if (picking) stateDescription = "Picking apps" },
    ) {
        Box(
            Modifier.size(48.dp).clip(CircleShape).background(Brush.linearGradient(listOf(cs.primary, cs.tertiary))),
            contentAlignment = Alignment.Center,
        ) {
            if (picking) {
                CircularProgressIndicator(color = cs.onPrimary, strokeWidth = 2.5.dp, modifier = Modifier.size(22.dp))
            } else {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = cs.onPrimary, modifier = Modifier.size(24.dp))
            }
        }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = cs.onPrimaryContainer,
            )
            AnimatedContent(line, transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(100)) }, label = "pick line") {
                Text(it, style = MaterialTheme.typography.bodySmall, color = cs.onPrimaryContainer.copy(alpha = 0.82f))
            }
        }
        if (source != PickSource.None && !picking) {
            Icon(Icons.Rounded.Refresh, contentDescription = null, tint = cs.onPrimaryContainer, modifier = Modifier.size(22.dp))
        }
    }
}

@Composable
private fun CountRow(picked: Int, full: Boolean, place: Boolean, onClear: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val fraction by animateFloatAsState(picked / MAX_APPS.toFloat(), spring(dampingRatio = 0.7f, stiffness = 300f), label = "count")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = 6.dp, top = 4.dp),
    ) {
        Text(
            when {
                full -> "$MAX_APPS of $MAX_APPS · tap one to swap it"
                else -> "$picked of $MAX_APPS"
            } + if (!place && picked > 0) " · not adding" else "",
            style = MaterialTheme.typography.labelLarge,
            color = if (full) cs.primary else cs.onSurfaceVariant,
            modifier = Modifier.semantics { contentDescription = "$picked of $MAX_APPS apps chosen" },
        )
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f).height(6.dp).clip(CircleShape).background(cs.onSurface.copy(alpha = 0.08f))) {
            Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(6.dp).clip(CircleShape).background(cs.primary))
        }
        if (picked > 0) {
            TextButton(onClick = onClear, modifier = Modifier.padding(start = 4.dp)) { Text("Clear") }
        } else {
            Spacer(Modifier.width(8.dp))
        }
    }
}

@Composable
private fun AppCell(item: AppItem, selected: Boolean, onHome: Boolean, themed: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val scale by animateFloatAsState(if (selected) 0.86f else 1f, spring(dampingRatio = 0.45f, stiffness = 520f), label = "app scale")
    val fill by animateColorAsState(if (selected) cs.primaryContainer.copy(alpha = 0.7f) else Color.Transparent, label = "app fill")
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .padding(3.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(fill)
            .clickable(enabled = enabled, role = Role.Checkbox, onClick = onClick)
            .semantics {
                this.selected = selected
                if (onHome) stateDescription = "Already on home"
            }
            .padding(start = 4.dp, end = 4.dp, top = 12.dp, bottom = 10.dp),
    ) {
        Box {
            AppIcon(
                item.entry,
                50.dp,
                themed,
                Modifier.graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    alpha = if (onHome) 0.45f else 1f
                },
            )
            if (selected || onHome) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 5.dp, y = (-5).dp)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(if (selected) cs.primary else cs.surfaceContainerHighest)
                        .border(2.dp, cs.surface, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (selected) Icons.Rounded.Check else Icons.Rounded.Home,
                        contentDescription = null,
                        tint = if (selected) cs.onPrimary else cs.onSurfaceVariant,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
        }
        Text(
            item.label,
            style = MaterialTheme.typography.labelMedium,
            color = if (onHome) cs.onSurfaceVariant else cs.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp),
        )
        if (onHome) {
            Text("On home", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant, maxLines = 1)
        }
    }
}

// ---- 7. Wallpaper ------------------------------------------------------------------------------

@Composable
internal fun WallpaperStep(g: SheetGeometry, onPick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    val image by WallpaperStore.image.collectAsStateWithLifecycle()
    Sheet(g) {
        SheetHeader(
            "Wallpaper",
            "Pick a wallpaper",
            "Skies, galaxies, Material art, free photos or your own. It glides as you swipe between pages.",
        )
        Spacer(Modifier.height(16.dp))
        Column(Modifier.rise(3)) {
            if (image != null) {
                StatusChip("Moving wallpaper on", positive = true, modifier = Modifier.padding(bottom = 12.dp))
            }
            PillButton(if (image != null) "Change wallpaper" else "Browse wallpapers", onPick, Modifier.fillMaxWidth(), icon = Icons.Rounded.Image, tonal = true)
            Spacer(Modifier.height(6.dp))
            TextButton(
                onClick = { SystemActions.openWallpaperPicker(context) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) { Text("Use the phone's wallpapers instead") }
        }
    }
}

// ---- 8. Permissions ----------------------------------------------------------------------------

@Composable
internal fun PermissionsStep(g: SheetGeometry, options: List<PermissionOption>, skipped: Set<String>, onSkip: (String) -> Unit) {
    val granted = options.count { it.granted }
    Sheet(g) {
        SheetHeader(
            "Permissions",
            "A few permissions",
            "All optional. Each turns on one thing, and you can change your mind in Settings. $granted of ${options.size} allowed.",
        )
        Spacer(Modifier.height(16.dp))
        options.forEachIndexed { i, option ->
            PermissionCard(option, option.key in skipped, Modifier.rise(3 + i)) { onSkip(option.key) }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PermissionCard(option: PermissionOption, skipped: Boolean, modifier: Modifier, onSkip: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val dim by animateFloatAsState(if (skipped && !option.granted) 0.62f else 1f, label = "skipped")
    val bubble by animateColorAsState(if (option.granted) cs.primary else cs.secondaryContainer, label = "perm bubble")
    val bubbleInk by animateColorAsState(if (option.granted) cs.onPrimary else cs.onSecondaryContainer, label = "perm bubble ink")
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(cs.surfaceContainer.copy(alpha = 0.8f))
            .animateContentSize()
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.Top, modifier = Modifier.graphicsLayer { alpha = dim }.semantics(mergeDescendants = true) { }) {
            Box(Modifier.size(48.dp).clip(CircleShape).background(bubble), contentAlignment = Alignment.Center) {
                Icon(option.icon, contentDescription = null, tint = bubbleInk, modifier = Modifier.size(24.dp))
            }
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(option.title, style = MaterialTheme.typography.titleMedium, color = cs.onSurface, modifier = Modifier.weight(1f, fill = false))
                    Spacer(Modifier.width(8.dp))
                    StatusChip(
                        when {
                            option.granted -> "Allowed"
                            skipped -> "Skipped"
                            else -> "Not yet"
                        },
                        positive = option.granted,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(option.line, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    option.unlocks.forEach { thing ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (option.granted) cs.primaryContainer.copy(alpha = 0.7f) else cs.surfaceContainerHighest)
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        ) {
                            Icon(
                                if (option.granted) Icons.Rounded.CheckCircle else Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = if (option.granted) cs.primary else cs.onSurfaceVariant,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(thing, style = MaterialTheme.typography.labelMedium, color = cs.onSurface)
                        }
                    }
                }
            }
        }
        if (!option.granted) {
            Row(
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            ) {
                if (!skipped) {
                    TextButton(onClick = onSkip, modifier = Modifier.heightIn(min = 48.dp)) { Text("Not now") }
                    Spacer(Modifier.width(6.dp))
                }
                FilledTonalButton(
                    onClick = option.onAllow,
                    contentPadding = PaddingValues(horizontal = 24.dp),
                    modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Allow ${option.title}" },
                ) { Text("Allow") }
            }
        }
    }
}

// ---- 9. All set --------------------------------------------------------------------------------

@Composable
internal fun DoneStep(g: SheetGeometry, rows: List<SummaryRow>) {
    val cs = MaterialTheme.colorScheme
    Sheet(g) {
        SheetHeader(null, "You're all set", "Here's your new home. You can change any of it in Settings.", centered = true)
        Spacer(Modifier.height(18.dp))
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(cs.surfaceContainer.copy(alpha = 0.8f))
                .padding(vertical = 4.dp),
        ) {
            rows.forEachIndexed { i, row ->
                if (i > 0) HorizontalDivider(Modifier.padding(start = 56.dp, end = 18.dp), color = cs.outlineVariant.copy(alpha = 0.45f))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .rise(3 + i)
                        .heightIn(min = 52.dp)
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .semantics(mergeDescendants = true) { },
                ) {
                    Icon(row.icon, contentDescription = null, tint = cs.primary, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(18.dp))
                    Text(row.label, style = MaterialTheme.typography.bodyLarge, color = cs.onSurfaceVariant)
                    Spacer(Modifier.width(16.dp))
                    Text(
                        row.value,
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                        color = cs.onSurface,
                        textAlign = TextAlign.End,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}
