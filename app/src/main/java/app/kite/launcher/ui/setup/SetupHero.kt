package app.kite.launcher.ui.setup

import androidx.compose.runtime.getValue
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.MarkEmailUnread
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kite.launcher.data.AppEntry
import app.kite.launcher.data.ItemType
import app.kite.launcher.data.WallpaperStore
import app.kite.launcher.ui.components.AppIcon
import app.kite.launcher.ui.mascot.anime.Act
import app.kite.launcher.ui.mascot.anime.BuddyFigure
import app.kite.launcher.ui.mascot.anime.rememberBuddy
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

/** Everything the live mini home shows; it re-renders as soon as any of it changes. */
internal data class MiniHomeState(
    val showClock: Boolean,
    val clockStyle: String,
    val widgets: Set<ItemType>,
    val apps: List<AppEntry>,
    val dock: List<AppEntry>,
    val themed: Boolean,
    val isDefault: Boolean,
)

private val MockWidth = 360.dp
private val MockHeight = 760.dp

/**
 * The hero area above the sheet. [heroPx] is its height (it grows and shrinks between steps), [position] the
 * fractional step. Welcome and Done get your buddy; Home through Wallpaper share one persistent mini home screen that
 * stays put while the sheets slide (and updates as you choose); Permissions gets your buddy with the four permissions.
 * All movement is read in layout/draw, so swiping never recomposes the heroes.
 */
@Composable
internal fun HeroLayer(
    position: () -> Float,
    heroPx: () -> Int,
    pageWidthPx: Float,
    settledStep: Step,
    home: MiniHomeState,
    permissions: List<PermissionOption>,
    leave: () -> Float,
    modifier: Modifier = Modifier,
) {
    val reduced = LocalReducedMotion.current
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    val showWelcome by remember { derivedStateOf { position() < 0.999f } }
    val showMock by remember { derivedStateOf { position() > 0.001f && position() < Step.Permissions.ordinal - 0.001f } }
    val showPerms by remember { derivedStateOf { position() > Step.Wallpaper.ordinal + 0.001f && position() < Step.Done.ordinal - 0.001f } }
    val showDone by remember { derivedStateOf { position() > Step.Permissions.ordinal + 0.001f } }
    val focus by remember { derivedStateOf { Step.entries[(position() + 0.5f).toInt().coerceIn(0, Step.entries.lastIndex)] } }

    Box(
        modifier
            .fillMaxWidth()
            .layout { measurable, constraints ->
                val h = heroPx().coerceAtLeast(0)
                val placeable = measurable.measure(Constraints(constraints.maxWidth, constraints.maxWidth, h, h))
                layout(constraints.maxWidth, h) { placeable.place(0, 0) }
            },
        contentAlignment = Alignment.Center,
    ) {
        // Fits a hero of natural height [natural] into the current hero height (never larger than its natural size).
        fun fit(natural: androidx.compose.ui.unit.Dp): Float = (heroPx() * 0.9f / (natural.value * density)).coerceIn(0f, 1f)

        if (showWelcome) {
            HeroSlot(position, pageWidthPx, Step.Welcome.ordinal.toFloat(), Step.Welcome.ordinal.toFloat()) {
                ScaledBox(260.dp, 260.dp, { fit(260.dp) }) { WelcomeHero(reduced) }
            }
        }
        if (showMock) {
            HeroSlot(position, pageWidthPx, Step.Home.ordinal.toFloat(), Step.Wallpaper.ordinal.toFloat()) {
                ScaledBox(MockWidth, MockHeight, { fit(MockHeight) }) { MiniHome(home, focus) }
            }
        }
        if (showPerms) {
            HeroSlot(position, pageWidthPx, Step.Permissions.ordinal.toFloat(), Step.Permissions.ordinal.toFloat()) {
                ScaledBox(300.dp, 230.dp, { fit(230.dp) }) { PermissionsHero(permissions, reduced) }
            }
        }
        if (showDone) {
            HeroSlot(position, pageWidthPx, Step.Done.ordinal.toFloat(), Step.Done.ordinal.toFloat(), leave) {
                ScaledBox(280.dp, 260.dp, { fit(260.dp) }) { DoneHero(settledStep == Step.Done, reduced) }
            }
        }
    }
}

/** Fades, drifts (at half the page speed: parallax) and settles a hero that belongs to steps [from]..[to]. */
@Composable
private fun HeroSlot(position: () -> Float, pageWidthPx: Float, from: Float, to: Float, leave: () -> Float = { 0f }, content: @Composable () -> Unit) {
    Box(
        Modifier.graphicsLayer {
            val d = distanceTo(position(), from, to)
            val w = weightFor(d * 1.15f)
            val l = leave()
            alpha = w * (1f - l)
            translationX = -d * pageWidthPx * 0.5f
            val s = (0.88f + 0.12f * w) * (1f + 0.18f * l)
            scaleX = s
            scaleY = s
            translationY = -l * 40.dp.toPx()
        },
        contentAlignment = Alignment.Center,
    ) { content() }
}

// ---- Welcome ------------------------------------------------------------------------------------

@Composable
private fun WelcomeHero(reduced: Boolean) {
    val cs = MaterialTheme.colorScheme
    val buddy = rememberBuddy()
    val entrance = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) { entrance.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 110f)) }
    val bob = if (reduced) null else rememberInfiniteTransition(label = "bob")
        .animateFloat(-1f, 1f, infiniteRepeatable(tween(3000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "bob")
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Ripples(cs.primary, 70.dp, Modifier.fillMaxSize().graphicsLayer { alpha = entrance.value.coerceIn(0f, 1f) })
        Box(
            Modifier
                .size(150.dp)
                .clip(CircleShape)
                .background(Brush.radialGradient(listOf(cs.primary.copy(alpha = 0.22f), Color.Transparent))),
        )
        Box(
            Modifier
                .graphicsLayer {
                    val e = entrance.value
                    scaleX = 0.6f + 0.4f * e
                    scaleY = 0.6f + 0.4f * e
                    alpha = e.coerceIn(0f, 1f)
                    translationY = (bob?.value ?: 0f) * 5.dp.toPx() + (1f - e) * 30.dp.toPx()
                }
                .clearAndSetSemantics { contentDescription = "${buddy.label}, your Fluid AI buddy, waving hello" },
        ) {
            // Swapping buddies pops the new one in with a springy squash (keyed, so it replays per swap).
            androidx.compose.runtime.key(buddy) {
                val pop = remember { Animatable(if (reduced) 1f else 0.4f) }
                LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = 0.42f, stiffness = 380f)) }
                BuddyFigure(
                    buddy,
                    Modifier
                        .size(width = 170.dp, height = 220.dp)
                        .graphicsLayer {
                            scaleX = 2f - pop.value
                            scaleY = pop.value
                            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)
                        },
                    act = Act.Wave,
                    animate = !reduced,
                )
            }
        }
    }
}

// ---- Permissions --------------------------------------------------------------------------------

@Composable
private fun PermissionsHero(options: List<PermissionOption>, reduced: Boolean) {
    val cs = MaterialTheme.colorScheme
    // Badges around the buddy: top-left, top-right, bottom-left, bottom-right (in dp from the centre).
    val spots = listOf(Offset(-104f, -58f), Offset(104f, -58f), Offset(-104f, 58f), Offset(104f, 58f))
    val nextIndex = options.indexOfFirst { !it.granted }
    // The buddy looks at the next permission waiting for you, or straight ahead once everything's allowed.
    val look = if (nextIndex in spots.indices) Offset(spots[nextIndex].x / 104f, spots[nextIndex].y / 104f) else Offset.Zero
    val allDone = nextIndex < 0
    val float = if (reduced) null else rememberInfiniteTransition(label = "orbit")
        .animateFloat(0f, (2 * Math.PI).toFloat(), infiniteRepeatable(tween(6000, easing = androidx.compose.animation.core.LinearEasing)), label = "orbit")
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        BuddyFigure(
            rememberBuddy(),
            Modifier.size(width = 120.dp, height = 160.dp).clearAndSetSemantics { },
            act = if (allDone) Act.Cheer else Act.Think,
            look = if (allDone) null else look,
            animate = !reduced,
        )
        options.take(4).forEachIndexed { i, option ->
            val spot = spots[i]
            val fill by animateColorAsState(if (option.granted) cs.primary else cs.surfaceContainerHighest, label = "perm badge")
            val ink by animateColorAsState(if (option.granted) cs.onPrimary else cs.onSurfaceVariant, label = "perm ink")
            val pop by animateFloatAsState(if (option.granted) 1.08f else 1f, spring(dampingRatio = 0.4f, stiffness = 500f), label = "perm pop")
            Box(
                Modifier
                    .offset(spot.x.dp, spot.y.dp)
                    .graphicsLayer {
                        val t = float?.value ?: 0f
                        translationY = kotlin.math.sin(t + i * 1.4f) * 4.dp.toPx()
                        scaleX = pop
                        scaleY = pop
                    }
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(fill)
                    .border(2.dp, cs.surface.copy(alpha = 0.7f), CircleShape)
                    .clearAndSetSemantics { },
                contentAlignment = Alignment.Center,
            ) {
                Icon(if (option.granted) Icons.Rounded.Check else option.icon, contentDescription = null, tint = ink, modifier = Modifier.size(24.dp))
            }
        }
    }
}

// ---- Done ---------------------------------------------------------------------------------------

@Composable
private fun DoneHero(active: Boolean, reduced: Boolean) {
    val cs = MaterialTheme.colorScheme
    val burst = remember { Animatable(0f) }
    val hop = remember { Animatable(0f) }
    LaunchedEffect(active) {
        if (active && !reduced && burst.value == 0f) {
            kotlinx.coroutines.coroutineScope {
                launch { burst.animateTo(1f, tween(1300, easing = androidx.compose.animation.core.LinearEasing)) }
                launch {
                    hop.animateTo(1f, tween(220, easing = FastOutSlowInEasing))
                    hop.animateTo(0f, spring(dampingRatio = 0.35f, stiffness = 260f))
                }
            }
        }
    }
    val colors = listOf(cs.primary, cs.tertiary, Color(0xFF22B3A3), cs.secondary)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(170.dp)
                .clip(CircleShape)
                .background(Brush.radialGradient(listOf(cs.tertiary.copy(alpha = 0.22f), Color.Transparent))),
        )
        FluidBurst({ burst.value }, colors, Modifier.fillMaxSize())
        Box(
            Modifier
                .graphicsLayer { translationY = -hop.value * 26.dp.toPx() }
                .clearAndSetSemantics { contentDescription = "Your buddy, happy you're all set" },
        ) {
            BuddyFigure(rememberBuddy(), Modifier.size(width = 160.dp, height = 210.dp), act = Act.Cheer, animate = !reduced)
        }
    }
}

// ---- The live mini home -------------------------------------------------------------------------

/** A phone showing your home screen as it will look: wallpaper, theme, clock, widgets, icons and picks. */
@Composable
internal fun MiniHome(state: MiniHomeState, focus: Step, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val reduced = LocalReducedMotion.current
    val image by WallpaperStore.image.collectAsStateWithLifecycle()
    val frame = RoundedCornerShape(54.dp)
    val dark = cs.surface.luminance() < 0.5f
    val bezel = if (dark) Color(0xFF3A3B40) else Color(0xFF16171A)
    val ink = if (image != null) Color.White else cs.onPrimaryContainer
    val shadow = if (image != null) Shadow(Color.Black.copy(alpha = 0.35f), Offset(0f, 2f), 8f) else null
    Box(
        modifier
            .size(MockWidth, MockHeight)
            .clip(frame)
            .background(Brush.linearGradient(listOf(cs.primaryContainer, cs.tertiaryContainer, cs.secondaryContainer)))
            .border(9.dp, bezel, frame)
            .clearAndSetSemantics { contentDescription = "Preview of your home screen" },
    ) {
        Crossfade(image, animationSpec = tween(500), label = "mock wallpaper") { img ->
            if (img != null) Image(img.sharp, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
            Spacer(Modifier.height(30.dp))
            // Status bar: time on the left, a camera hole in the middle, battery dots on the right.
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().height(24.dp)) {
                Box(Modifier.size(42.dp, 10.dp).clip(CircleShape).background(ink.copy(alpha = 0.7f)))
                Spacer(Modifier.weight(1f))
                Box(Modifier.size(16.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.85f)))
                Spacer(Modifier.weight(1f))
                repeat(3) { Box(Modifier.padding(start = 5.dp).size(10.dp).clip(CircleShape).background(ink.copy(alpha = 0.7f))) }
            }
            Spacer(Modifier.height(10.dp))

            AnimatedVisibility(state.showClock, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                Highlight(focus == Step.Clock) {
                    Crossfade(state.clockStyle, animationSpec = tween(320), label = "mock clock") { style ->
                        ClockFace(style, ink, 150.dp, shadow = shadow)
                    }
                }
            }
            Highlight(focus == Step.Widgets) {
                Column {
                    AnimatedVisibility(ItemType.Glance in state.widgets, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                        GlanceStrip(ink, Modifier.padding(vertical = 6.dp))
                    }
                    val today = ItemType.Today in state.widgets
                    val health = ItemType.Health in state.widgets
                    AnimatedVisibility(today || health, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 6.dp).height(104.dp)) {
                            if (today) TodayMini(ink, Modifier.weight(1.4f).fillMaxSize())
                            if (health) HealthMini(ink, Modifier.weight(1f).fillMaxSize())
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Highlight(focus == Step.Apps || focus == Step.Look) {
                AppGridMini(state.apps, state.themed, ink, reduced)
            }
            Spacer(Modifier.weight(1f))
            // Dock: your phone, messages, browser and camera on a soft glass shelf.
            Row(
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(32.dp))
                    .background(ink.copy(alpha = 0.14f))
                    .padding(vertical = 12.dp),
            ) {
                if (state.dock.isEmpty()) {
                    repeat(4) { Box(Modifier.size(52.dp).clip(CircleShape).background(ink.copy(alpha = 0.18f))) }
                } else {
                    state.dock.take(4).forEach { AppIcon(it, 52.dp, state.themed) }
                }
            }
            Spacer(Modifier.height(16.dp))
            GestureHandle(ink, glow = focus == Step.Home && !state.isDefault, done = focus == Step.Home && state.isDefault, reduced = reduced)
            Spacer(Modifier.height(14.dp))
        }
        AnimatedVisibility(
            ItemType.Pet in state.widgets,
            enter = fadeIn() + androidx.compose.animation.scaleIn(spring(dampingRatio = 0.45f, stiffness = 300f), initialScale = 0.3f),
            exit = fadeOut() + androidx.compose.animation.scaleOut(targetScale = 0.3f),
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 22.dp, bottom = 132.dp),
        ) {
            BuddyFigure(rememberBuddy(), Modifier.size(78.dp), act = Act.Wave, animate = !reduced)
        }
    }
}

/** A soft accent glow behind the part of the mock the current step is about. */
@Composable
private fun Highlight(on: Boolean, content: @Composable () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val a by animateFloatAsState(if (on) 1f else 0f, tween(380), label = "highlight")
    Box(
        Modifier
            .fillMaxWidth()
            .drawBehind {
                if (a > 0f) {
                    val inset = 8.dp.toPx()
                    drawRoundRect(
                        cs.surface.copy(alpha = 0.32f * a),
                        topLeft = Offset(-inset, -inset / 2),
                        size = androidx.compose.ui.geometry.Size(size.width + inset * 2, size.height + inset),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(26.dp.toPx()),
                    )
                }
            },
    ) { content() }
}

@Composable
private fun AppGridMini(apps: List<AppEntry>, themed: Boolean, ink: Color, reduced: Boolean) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (apps.isEmpty()) {
            Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
                repeat(4) { Box(Modifier.size(54.dp).clip(RoundedCornerShape(18.dp)).border(2.dp, ink.copy(alpha = 0.22f), RoundedCornerShape(18.dp))) }
            }
        }
        apps.take(MAX_APPS).chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { entry ->
                    key(entry.key) {
                        val pop = remember { Animatable(if (reduced) 1f else 0f) }
                        LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 380f)) }
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.weight(1f).graphicsLayer {
                                scaleX = pop.value
                                scaleY = pop.value
                                alpha = pop.value.coerceIn(0f, 1f)
                            },
                        ) {
                            AppIcon(entry, 54.dp, themed)
                            Spacer(Modifier.height(6.dp))
                            Box(Modifier.size(34.dp, 7.dp).clip(CircleShape).background(ink.copy(alpha = 0.5f)))
                        }
                    }
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun GestureHandle(ink: Color, glow: Boolean, done: Boolean, reduced: Boolean) {
    val cs = MaterialTheme.colorScheme
    val pulse = if (glow && !reduced) {
        rememberInfiniteTransition(label = "handle").animateFloat(0f, 1f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "pulse").value
    } else if (glow) 1f else 0f
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(width = 132.dp, height = 7.dp)
                .drawBehind {
                    if (pulse > 0f) {
                        drawRoundRect(
                            cs.primary.copy(alpha = 0.25f + 0.35f * pulse),
                            topLeft = Offset(-14.dp.toPx(), -10.dp.toPx()),
                            size = androidx.compose.ui.geometry.Size(size.width + 28.dp.toPx(), size.height + 20.dp.toPx()),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(20.dp.toPx()),
                        )
                    }
                }
                .clip(CircleShape)
                .background(if (done) cs.primary else ink.copy(alpha = 0.75f)),
        )
    }
}

/** At a Glance, drawn small: today's date and a sun. */
@Composable
internal fun GlanceStrip(ink: Color, modifier: Modifier = Modifier) {
    val date = remember { SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEMMMd"), Locale.getDefault()).format(Date()) }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.fillMaxWidth()) {
        Text(date, style = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Medium, color = ink))
        Spacer(Modifier.width(12.dp))
        Icon(Icons.Rounded.WbSunny, contentDescription = null, tint = ink, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(6.dp))
        Box(Modifier.size(40.dp, 10.dp).clip(CircleShape).background(ink.copy(alpha = 0.55f)))
    }
}

/** The Today card, drawn small: a greeting and three pills. */
@Composable
internal fun TodayMini(ink: Color, modifier: Modifier = Modifier, textSize: Float = 17f) {
    val greeting = remember {
        when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            in 17..21 -> "Good evening"
            else -> "Winding down"
        }
    }
    Column(
        modifier.clip(RoundedCornerShape(24.dp)).background(ink.copy(alpha = 0.14f)).padding(12.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(greeting, style = TextStyle(fontSize = textSize.sp, fontWeight = FontWeight.SemiBold, color = ink), maxLines = 1)
        Box(Modifier.fillMaxWidth(0.8f).height(8.dp).clip(CircleShape).background(ink.copy(alpha = 0.4f)))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(Icons.Rounded.WbSunny, Icons.Rounded.Event, Icons.Rounded.MarkEmailUnread).forEach { icon ->
                Box(
                    Modifier.clip(CircleShape).background(ink.copy(alpha = 0.16f)).padding(horizontal = 8.dp, vertical = 4.dp),
                ) { Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(14.dp)) }
            }
        }
    }
}

/** System health, drawn small: three live-looking meters. */
@Composable
internal fun HealthMini(ink: Color, modifier: Modifier = Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val battery = remember {
        runCatching {
            context.getSystemService(android.os.BatteryManager::class.java)
                ?.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 }
        }.getOrNull() ?: 72
    }
    val levels = listOf("CPU" to 0.34f, "RAM" to 0.58f, "BAT" to battery / 100f)
    Row(
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.Bottom,
        modifier = modifier.clip(RoundedCornerShape(24.dp)).background(ink.copy(alpha = 0.14f)).padding(10.dp),
    ) {
        levels.forEach { (label, level) ->
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxSize().weight(1f)) {
                Box(
                    Modifier.weight(1f).width(12.dp).clip(CircleShape).background(ink.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Box(Modifier.fillMaxWidth().fillMaxHeight(level).clip(CircleShape).background(ink.copy(alpha = 0.8f)))
                }
                Spacer(Modifier.height(4.dp))
                Text(label, style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Medium, color = ink), maxLines = 1)
            }
        }
    }
}
