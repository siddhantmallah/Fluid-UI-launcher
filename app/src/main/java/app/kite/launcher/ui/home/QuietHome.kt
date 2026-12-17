package app.kite.launcher.ui.home

import android.content.Intent
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.HourglassBottom
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kite.launcher.AppItem
import app.kite.launcher.DockSlot
import app.kite.launcher.PlacedItem
import app.kite.launcher.data.Keys
import app.kite.launcher.data.QuietClockStyle
import app.kite.launcher.data.QuietTask
import app.kite.launcher.data.QuietTasks
import app.kite.launcher.data.Settings
import app.kite.launcher.glance.Agenda
import app.kite.launcher.glance.AgendaEvent
import app.kite.launcher.kite
import app.kite.launcher.system.Focus
import app.kite.launcher.system.SystemActions
import app.kite.launcher.ui.home.today.formatDuration
import app.kite.launcher.ui.home.today.rememberResumeCount
import app.kite.launcher.ui.home.today.rememberScreenTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.Locale

/** What's being typed: nothing, a new task, or an existing one (its id, from 1). */
private const val NOT_TYPING = -1L
private const val NEW_TASK = 0L

/**
 * Quiet mode home: what your day needs and nothing that pulls at you. The time, what's next, a focus timer, a short
 * to-do list, your apps as plain words and search. No icons, widgets, badges or suggestions.
 */
@Composable
fun QuietHome(workspace: List<PlacedItem>, dock: List<DockSlot>, settings: Settings, actions: HomeActions) {
    val ink = LocalQuietInk.current
    // Not a drop shadow: just a little of the veil's own colour behind each letter.
    val shadow = remember(ink) { Shadow(ink.veil.copy(alpha = 0.45f), blurRadius = 10f) }
    CompositionLocalProvider(LocalContentColor provides ink.text) { QuietContent(workspace, dock, settings, actions, shadow) }
}

@Composable
private fun QuietContent(workspace: List<PlacedItem>, dock: List<DockSlot>, settings: Settings, actions: HomeActions, shadow: Shadow?) {
    val context = LocalContext.current
    val now by rememberMinuteTicker()
    val midnight = remember(now / 60_000) { LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() }
    LaunchedEffect(midnight) { QuietTasks.load(context, midnight) }
    val resumes = rememberResumeCount()
    LaunchedEffect(now, resumes) { Focus.refresh(context) }
    val session by Focus.session.collectAsStateWithLifecycle()

    // Your dock apps first, then the apps on your first home page, then the ones in its folders.
    val picks: List<Pair<AppItem, () -> Unit>> = remember(workspace, dock) {
        val fromDock = dock.mapIndexedNotNull { i, slot ->
            val app = slot.app?.takeIf { !slot.suggested } ?: return@mapIndexedNotNull null
            app to { actions.dockMenu(i, app, false) }
        }
        val page = workspace.filter { it.item.page == 0 }.sortedWith(compareBy({ it.item.y }, { it.item.x }))
        val fromHome = page.filter { it.app != null }.map { placed -> placed.app!! to { actions.appMenu(placed.app, placed.item) } }
        val fromFolders = page.flatMap { placed -> placed.folderApps.map { app -> app to { actions.openFolder(placed.item, null) } } } +
            dock.flatMapIndexed { i, slot -> slot.folderApps.map { app -> app to { actions.openDockFolder(i, null) } } }
        (fromDock + fromHome + fromFolders).distinctBy { it.first.key }
    }

    var typing by rememberSaveable { mutableStateOf(NOT_TYPING) }
    var allTasks by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = typing != NOT_TYPING || allTasks) { if (typing != NOT_TYPING) typing = NOT_TYPING else allTasks = false }

    BoxWithConstraints(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 28.dp)) {
        // Larger text needs more room, so it counts as a shorter screen.
        val tallClock = settings.quietClock == QuietClockStyle.Stacked || settings.quietClock == QuietClockStyle.Analogue
        val room = maxHeight / LocalDensity.current.fontScale.coerceAtLeast(1f) - if (tallClock) 90.dp else 0.dp
        val sideways = app.kite.launcher.ui.adaptive.LocalWindowLayout.current.compactHeight
        val taskRoom = when {
            sideways || room < 620.dp -> 2
            room < 740.dp -> 3
            else -> 4
        }
        val appRoom = if (sideways || room < 680.dp) 6 else 8
        // While you type, the rest steps aside so nothing hides behind the keyboard.
        val busy = typing != NOT_TYPING
        val top: @Composable ColumnScope.() -> Unit = {
            QuietClock(settings.quietClock, now, small = sideways || room < 680.dp, shadow)
            UpNext(now, settings.calendarEvents, shadow)
            AnimatedVisibility(!busy || sideways, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                FocusRow(session, now, shadow)
            }
        }
        val rest: @Composable ColumnScope.() -> Unit = {
            Tasks(
                limit = if (allTasks) Int.MAX_VALUE else taskRoom,
                typing = typing,
                onTyping = { typing = it },
                onMore = { allTasks = true },
                onLess = if (allTasks) ({ allTasks = false }) else null,
                shadow = shadow,
            )
            Spacer(Modifier.weight(1f))
            AnimatedVisibility(!busy && !allTasks, enter = fadeIn(), exit = fadeOut()) {
                Column {
                    // Focusing: the apps step back, but stay in reach.
                    val calm = animateFloatAsState(if (session != null) 0.45f else 1f, label = "calm")
                    Column(Modifier.graphicsLayer { alpha = calm.value }) { AppNames(picks.take(appRoom), actions, shadow) }
                    QuietSearch(actions::openSearch, shadow)
                }
            }
        }
        if (sideways) {
            Row(Modifier.fillMaxSize().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                Column(Modifier.weight(1f), content = top)
                Column(Modifier.weight(1f), content = rest)
            }
        } else {
            Column(Modifier.widthIn(max = 560.dp).fillMaxSize()) {
                Spacer(Modifier.height(if (room < 680.dp) 20.dp else 44.dp))
                top()
                rest()
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QuietClock(style: QuietClockStyle, now: Long, small: Boolean, shadow: Shadow?) {
    val context = LocalContext.current
    val ink = LocalQuietInk.current
    val scope = rememberCoroutineScope()
    val date = remember(now) { SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(Date(now)) }
    var picking by QuietClockPicker.open
    QuietClockFace(
        style, now, if (small) 0.76f else 1f, ink.text, ink.accent, shadow,
        Modifier.combinedClickable(
            remember { MutableInteractionSource() }, indication = null, onLongClickLabel = "Change clock", onLongClick = { picking = true },
        ) { SystemActions.openClock(context) },
    )
    Text(
        date,
        style = MaterialTheme.typography.titleMedium.copy(shadow = shadow, fontWeight = FontWeight.Medium), color = ink.accent,
        modifier = Modifier.plainClick { SystemActions.openCalendar(context) }.padding(top = 4.dp, bottom = 14.dp),
    )
    if (picking) QuietClockSheet(style, now, onPick = { scope.launch { context.kite.prefs.put(Keys.quietClock, it.name) } }, onDismiss = { picking = false })
}

/** Tappable text on the wallpaper: no box and no ripple. */
@Composable
private fun Modifier.plainClick(label: String? = null, onClick: () -> Unit) =
    clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = label, onClick = onClick)

/** The next thing on your calendar, then the next alarm and today's screen time. Only what there is. */
@Composable
private fun UpNext(now: Long, calendar: Boolean, shadow: Shadow?) {
    val context = LocalContext.current
    val event by produceState<AgendaEvent?>(null, calendar, now / 60_000) {
        value = if (calendar) withContext(Dispatchers.IO) { Agenda.next(context, now) } else null
    }
    val alarm by rememberNextAlarm()
    val screen by rememberScreenTime(now)
    val clock = remember(context) { DateFormat.getTimeFormat(context) }
    event?.let { e ->
        val minutes = ((e.begin - now + 59_999L) / 60_000L).toInt()
        val whenText = when {
            e.begin <= now -> "Until ${clock.format(Date(e.end))}"
            minutes < 60 -> "In $minutes min"
            else -> clock.format(Date(e.begin))
        }
        val join = e.joinUrl != null && minutes <= 10
        Line(if (join) Icons.Outlined.Videocam else Icons.Outlined.Event, if (join) "Tap to join" else whenText, e.title, shadow) {
            if (join) e.join(context) else e.open(context)
        }
    }
    val soonAlarm = alarm?.takeIf { it - now in 0..24 * 3_600_000L }
    val used = screen?.takeIf { it >= 60_000L }
    if (soonAlarm != null || used != null) {
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            soonAlarm?.let { Line(Icons.Outlined.Alarm, clock.format(Date(it)), null, shadow) { SystemActions.openClock(context) } }
            used?.let { Line(Icons.Outlined.HourglassBottom, formatDuration(it), "on screen today", shadow) }
        }
    }
}

/** [lead] always shows in full; [text] after it is what gets shortened. */
@Composable
private fun Line(icon: ImageVector, lead: String, text: String?, shadow: Shadow?, onClick: (() -> Unit)? = null) {
    val fg = LocalContentColor.current
    val style = MaterialTheme.typography.bodyLarge.copy(shadow = shadow)
    Row(
        Modifier.then(if (onClick != null) Modifier.plainClick(onClick = onClick) else Modifier).heightIn(min = 34.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = LocalQuietInk.current.accent, modifier = Modifier.size(18.dp))
        Text(lead, style = style.copy(fontWeight = FontWeight.Medium), color = fg, maxLines = 1, modifier = Modifier.padding(start = 10.dp))
        if (text != null) {
            Text(
                text, style = style, color = fg.copy(alpha = 0.85f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 6.dp).weight(1f, fill = false),
            )
        }
    }
}

/** Pick a length to start; while it runs, the time left with a thin bar and End. */
@Composable
private fun FocusRow(session: Focus.Session?, now: Long, shadow: Shadow?) {
    val context = LocalContext.current
    val fg = LocalContentColor.current
    val today by Focus.today.collectAsStateWithLifecycle()
    Column(Modifier.padding(top = 6.dp).animateContentSize(spring(stiffness = 500f))) {
        Row(Modifier.heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.Timer, contentDescription = null, tint = LocalQuietInk.current.accent, modifier = Modifier.size(18.dp))
            if (session == null) {
                Text(
                    if (today > 0) "Focus · ${formatDuration(today * 60_000L)}" else "Focus",
                    style = MaterialTheme.typography.bodyLarge.copy(shadow = shadow), color = fg.copy(alpha = 0.9f), maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 2.dp),
                )
                listOf(15, 25, 50).forEach { m -> Pill("${m}m", "Focus for $m minutes") { Focus.start(context, m) } }
            } else {
                // The clock here moves on whole minutes, so right after the start it can be a little behind.
                val left = ((session.end - maxOf(now, session.start) + 59_999L) / 60_000L).toInt().coerceIn(1, session.minutes)
                Text(
                    "Focusing · $left min left", style = MaterialTheme.typography.bodyLarge.copy(shadow = shadow, fontWeight = FontWeight.Medium), color = fg,
                    maxLines = 1, modifier = Modifier.weight(1f).padding(start = 2.dp),
                )
                Pill("End", "End focus") { Focus.stop(context) }
            }
        }
        if (session != null) {
            val bar = LocalQuietInk.current.accent
            val done = animateFloatAsState(((now - session.start).toFloat() / (session.end - session.start)).coerceIn(0f, 1f), label = "focus")
            Box(
                Modifier.padding(vertical = 4.dp).fillMaxWidth().height(4.dp).clip(CircleShape).background(fg.copy(alpha = 0.2f))
                    .drawBehind { drawRect(bar, size = Size(size.width * done.value, size.height)) },
            )
            if (!Focus.canSilence(context)) {
                Text(
                    "Also silence notifications while I focus",
                    style = MaterialTheme.typography.bodyMedium.copy(shadow = shadow, textDecoration = TextDecoration.Underline), color = fg.copy(alpha = 0.85f),
                    modifier = Modifier
                        .plainClick { SystemActions.start(context, Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }
                        .padding(vertical = 8.dp),
                )
            } else {
                // Allowed just now, from the link above: start silencing straight away.
                LaunchedEffect(session.start) { Focus.silence(context) }
            }
        }
    }
}

@Composable
private fun Pill(text: String, label: String, onClick: () -> Unit) {
    val accent = LocalQuietInk.current.accent
    Text(
        text, style = MaterialTheme.typography.labelLarge, color = accent, maxLines = 1,
        modifier = Modifier.clip(CircleShape).background(accent.copy(alpha = 0.17f)).clickable(onClickLabel = label, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 9.dp),
    )
}

// ---------------------------------------------------------------- to-do list

@Composable
private fun Tasks(limit: Int, typing: Long, onTyping: (Long) -> Unit, onMore: () -> Unit, onLess: (() -> Unit)?, shadow: Shadow?) {
    val context = LocalContext.current
    val fg = LocalContentColor.current
    val all by QuietTasks.tasks.collectAsStateWithLifecycle()
    // A task you tick stays put for a moment, so you see it happen (and can undo it), then moves below the open ones.
    var order by remember { mutableStateOf(QuietTasks.ordered(all).map { it.id }) }
    LaunchedEffect(all) {
        val next = QuietTasks.ordered(all).map { it.id }
        if (next != order && next.toSet() == order.toSet()) delay(1_200)
        order = next
    }
    val ordered = order.mapNotNull { id -> all.find { it.id == id } } + all.filter { it.id !in order }
    // While typing a new task, the last few you wrote stay in view above it.
    val shown = if (typing == NEW_TASK) ordered.filter { !it.done }.takeLast(minOf(limit, 4)) else ordered.take(limit)
    Column(
        Modifier.padding(top = 10.dp).then(if (onLess != null) Modifier.verticalScroll(rememberScrollState()) else Modifier)
            .animateContentSize(spring(stiffness = 600f)),
    ) {
        shown.forEach { task ->
            key(task.id) {
                if (typing == task.id) {
                    TaskField(task.text, shadow, onDone = { QuietTasks.edit(context, task.id, it); onTyping(NOT_TYPING) })
                } else {
                    TaskRow(task, shadow, onToggle = { QuietTasks.toggle(context, task.id) }, onEdit = { onTyping(task.id) })
                }
            }
        }
        if (typing == NEW_TASK) {
            TaskField("", shadow, onDone = { text -> if (text.isBlank()) onTyping(NOT_TYPING) else QuietTasks.add(context, text) }, onLeave = { text ->
                QuietTasks.add(context, text)
                onTyping(NOT_TYPING)
            })
        } else if (typing == NOT_TYPING) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.plainClick { onTyping(NEW_TASK) }.heightIn(min = 44.dp).weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Add, contentDescription = null, tint = LocalQuietInk.current.accent, modifier = Modifier.size(22.dp))
                    Text(
                        if (all.isEmpty()) "What needs doing today?" else "Add a task",
                        style = MaterialTheme.typography.bodyLarge.copy(shadow = shadow), color = fg.copy(alpha = 0.8f), modifier = Modifier.padding(start = 12.dp),
                    )
                }
                val hidden = ordered.size - shown.size
                if (onLess != null) {
                    Pill("Show less", "Show fewer tasks", onLess)
                } else if (hidden > 0) {
                    Pill("$hidden more", "Show all tasks", onMore)
                }
            }
        }
    }
}

@Composable
private fun TaskRow(task: QuietTask, shadow: Shadow?, onToggle: () -> Unit, onEdit: () -> Unit) {
    val fg = LocalContentColor.current
    val ink = LocalQuietInk.current
    val on by animateFloatAsState(if (task.done) 1f else 0f, spring(stiffness = 600f), label = "task")
    Row(Modifier.heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
        // A finger-sized target around a small circle, lined up with the text above.
        Box(
            Modifier.offset(x = (-11).dp).size(44.dp).clip(CircleShape)
                .toggleable(task.done, role = Role.Checkbox, onValueChange = { onToggle() }),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.size(22.dp).clip(CircleShape).background(ink.accent.copy(alpha = on)).border(1.6.dp, ink.accent.copy(alpha = 0.85f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Outlined.Check, contentDescription = null, tint = ink.onAccent,
                    modifier = Modifier.size(15.dp).graphicsLayer { alpha = on; scaleX = on; scaleY = on },
                )
            }
        }
        Text(
            task.text,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Normal, shadow = shadow, textDecoration = if (task.done) TextDecoration.LineThrough else null),
            color = fg.copy(alpha = fg.alpha * (1f - 0.45f * on)), maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.offset(x = (-10).dp).weight(1f).plainClick("Edit", onEdit).padding(vertical = 10.dp),
        )
    }
}

/** One line to type in. Done saves and empties it for the next one; closing the keyboard keeps what you typed too. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TaskField(initial: String, shadow: Shadow?, onDone: (String) -> Unit, onLeave: (String) -> Unit = onDone) {
    val fg = LocalContentColor.current
    val style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Normal, shadow = shadow)
    var value by remember { mutableStateOf(TextFieldValue(initial, TextRange(initial.length))) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val keyboard = WindowInsets.isImeVisible
    var seen by remember { mutableStateOf(false) }
    LaunchedEffect(keyboard) { if (keyboard) seen = true else if (seen) onLeave(value.text) }
    Row(Modifier.heightIn(min = 44.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(22.dp).border(1.6.dp, fg.copy(alpha = 0.5f), CircleShape))
        Box(Modifier.weight(1f).padding(start = 12.dp), contentAlignment = Alignment.CenterStart) {
            if (value.text.isEmpty()) Text("Type a task", style = style, color = fg.copy(alpha = 0.6f))
            BasicTextField(
                value = value,
                onValueChange = { value = it },
                singleLine = true,
                textStyle = style.copy(color = fg),
                cursorBrush = SolidColor(LocalQuietInk.current.accent),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = {
                    val text = value.text
                    value = TextFieldValue("")
                    onDone(text)
                }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        }
    }
}

// ---------------------------------------------------------------- apps and search

/** Your apps as words, in two columns so there is room for the day above them. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppNames(picks: List<Pair<AppItem, () -> Unit>>, actions: HomeActions, shadow: Shadow?) {
    val fg = LocalContentColor.current
    picks.chunked(2).forEach { pair ->
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            pair.forEach { (app, onMenu) ->
                var bounds: Rect? = null
                Text(
                    app.label,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Normal, shadow = shadow),
                    color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .onGloballyPositioned { bounds = it.boundsInRoot() }
                        .combinedClickable(onClick = { actions.launch(app, bounds) }, onLongClick = onMenu)
                        .padding(vertical = 10.dp),
                )
            }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun QuietSearch(onSearch: () -> Unit, shadow: Shadow?) {
    val fg = LocalContentColor.current
    Row(
        Modifier.padding(top = 14.dp).fillMaxWidth().height(50.dp).clip(CircleShape).background(fg.copy(alpha = 0.10f)).border(1.dp, fg.copy(alpha = 0.12f), CircleShape)
            .clickable(onClickLabel = "Search", onClick = onSearch).padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Search, contentDescription = null, tint = LocalQuietInk.current.accent, modifier = Modifier.size(20.dp))
        Text("Search", style = MaterialTheme.typography.bodyLarge, color = fg.copy(alpha = 0.85f), modifier = Modifier.padding(start = 12.dp))
    }
    Text(
        "Swipe up for all apps · long-press to leave",
        style = MaterialTheme.typography.labelMedium.copy(shadow = shadow), color = fg.copy(alpha = 0.65f),
        modifier = Modifier.padding(top = 12.dp, bottom = 14.dp),
    )
}
