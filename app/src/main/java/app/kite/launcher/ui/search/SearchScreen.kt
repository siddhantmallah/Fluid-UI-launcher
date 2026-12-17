package app.kite.launcher.ui.search

import android.content.pm.ShortcutInfo
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Shop
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kite.launcher.AppItem
import app.kite.launcher.LauncherViewModel
import app.kite.launcher.data.ProfileKind
import app.kite.launcher.data.Settings
import app.kite.launcher.kite
import app.kite.launcher.search.ContactHit
import app.kite.launcher.search.ContactsSearch
import app.kite.launcher.search.SearchProvider
import app.kite.launcher.ai.KiteAI
import app.kite.launcher.search.Matcher
import app.kite.launcher.search.QuickAction
import app.kite.launcher.search.SettingsShortcuts
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Directions
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.Brush
import kotlinx.coroutines.launch
import app.kite.launcher.system.SystemActions
import app.kite.launcher.ui.components.AppTile
import app.kite.launcher.ui.components.ShortcutIcon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** Universal search: apps, app shortcuts, contacts, settings pages, maths, quick actions and the web. */
@Composable
fun SearchScreen(
    vm: LauncherViewModel,
    settings: Settings,
    onClose: () -> Unit,
    onLaunch: (AppItem, Rect?) -> Unit,
    onAppLongPress: (AppItem) -> Unit,
    panel: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.surfaceContainerLow,
) {
    val context = LocalContext.current
    val kite = context.kite
    val allApps by vm.visibleApps.collectAsStateWithLifecycle()
    val profiles by vm.profiles.collectAsStateWithLifecycle()
    // A locked Private Space stays invisible: its apps and shortcuts only come up in search while it's unlocked.
    val privateUsers = remember(profiles) { profiles.filter { it.kind == ProfileKind.Private }.map { it.user }.toSet() }
    val privateLocked = remember(profiles) { profiles.any { it.kind == ProfileKind.Private && it.quiet } }
    val apps = remember(allApps, privateLocked) {
        if (privateLocked) allApps.filter { it.entry.profile != ProfileKind.Private } else allApps
    }
    // Fluid AI never sees Private Space apps, not even their names.
    val aiApps = remember(allApps) { allApps.filter { it.entry.profile != ProfileKind.Private } }
    val suggestions by vm.suggestions.collectAsStateWithLifecycle()
    val userData by vm.userData.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    val allShortcuts by produceState(emptyList<ShortcutInfo>()) { value = kite.apps.allShortcuts() }
    val shortcuts = remember(allShortcuts, privateLocked, privateUsers) {
        if (privateLocked) allShortcuts.filter { it.userHandle !in privateUsers } else allShortcuts
    }
    val contactsOn = settings.searchContacts && ContactsSearch.hasPermission(context)
    val contacts by produceState(emptyList<ContactHit>(), query, contactsOn) {
        value = if (!contactsOn || query.trim().length < 2) {
            emptyList()
        } else {
            delay(120) // debounce while typing
            withContext(Dispatchers.IO) { ContactsSearch.search(context, query) }
        }
    }
    val results = remember(query, apps, shortcuts, userData.stats) {
        SearchProvider.search(query, apps, shortcuts, userData.stats, kite.torch)
    }
    val appLabels = remember(apps) { apps.associate { it.entry.packageName to it.label } }

    // ---- Fluid AI (on-device Gemini Nano) ----
    val aiStatus by KiteAI.status.collectAsStateWithLifecycle()
    val aiReady = aiStatus == KiteAI.Status.Ready
    val looksLikeQuestion = remember(query) { isQuestion(query) }
    var answer by remember(query) { mutableStateOf<String?>(null) }
    var asking by remember(query) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    // Understands plain requests ("wake me at 6:30", "navigate home", "open the camera").
    // Commands understood by rules on every phone: "silence until my meeting ends", "open what I was reading last night".
    val commandActions by produceState(emptyList<QuickAction>(), query, apps) {
        val q = query.trim()
        value = if (q.length < 5) emptyList() else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            app.kite.launcher.ai.Commands.actions(context, q, apps) { app -> onLaunch(app, null) }
        }
    }
    val aiAction by produceState<QuickAction?>(null, query, aiReady, results.actions.isEmpty(), commandActions.isEmpty()) {
        value = null
        val q = query.trim()
        if (!aiReady || results.actions.isNotEmpty() || commandActions.isNotEmpty() || q.split(' ').size < 3 || looksLikeQuestion) return@produceState
        delay(650) // wait until typing pauses
        val intent = KiteAI.understand(q, aiApps.map { it.label }) ?: return@produceState
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { aiQuickAction(context, intent, apps, settings, onLaunch) }
    }

    // The icon rows come a frame after the page itself, so neither holds up the opening animation.
    var rowsIn by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        androidx.compose.runtime.withFrameNanos { }
        rowsIn = true
    }

    LaunchedEffect(Unit) {
        delay(60)
        focus.requestFocus()
        keyboard?.show()
    }

    val hideKeyboardOnScroll = remember(keyboard) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && abs(available.y) > 4f) keyboard?.hide()
                return Offset.Zero
            }
        }
    }

    // Enter runs whatever is at the top right now. The search field can keep an older copy of this function (it's
    // passed as a reference, which Compose may treat as unchanged), so it reads the latest results through these
    // instead of the values captured when the screen first opened, which made Enter web-search nearly everything.
    val latestResults by rememberUpdatedState(results)
    val latestEngine by rememberUpdatedState(settings.webEngine)
    fun runFirst() {
        val q = query.trim()
        val results = latestResults
        when {
            q.isEmpty() -> Unit
            commandActions.isNotEmpty() -> commandActions.first().run(context)
            results.apps.isNotEmpty() -> onLaunch(results.apps.first(), null)
            // Sums before actions: "10000-2500" also reads as a phone number, and Enter used to dial it. Dialing
            // stays one tap away on the Call row; Enter only ever copies the answer.
            results.calculation != null -> SystemActions.copy(context, results.calculation.result)
            results.actions.isNotEmpty() -> results.actions.first().run(context)
            else -> SystemActions.webSearch(context, q, latestEngine)
        }
    }

    val columns = settings.drawerColumns
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Surface(Modifier.fillMaxSize(), color = panel) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .imePadding(),
        ) {
            SearchField(
                query = query,
                onQueryChange = { query = it },
                focus = focus,
                onBack = onClose,
                onGo = ::runFirst,
                onVoice = { SystemActions.voiceSearch(context, settings.webEngine) },
            )
            LazyColumn(
                contentPadding = PaddingValues(bottom = navBottom + 24.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(hideKeyboardOnScroll),
            ) {
                val q = query.trim()
                if (q.isEmpty()) {
                    if (settings.showSuggestions && suggestions.isNotEmpty()) {
                        item { SectionTitle("Frequently used") }
                        if (rowsIn) item { AppRows(suggestions.take(columns * 2), columns, settings, onLaunch, onAppLongPress) }
                    } else {
                        item {
                            Text(
                                "Try an app name, a contact, \"wifi\", \"12*7\", \"timer 5m\" or anything to search the web.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(24.dp),
                            )
                        }
                    }
                    return@LazyColumn
                }

                aiAction?.let { action ->
                    item(key = "ai-action") {
                        ResultRow(action.icon, "✦ " + action.title, action.subtitle ?: "Fluid AI", emphasize = false, onClick = {
                            action.run(context)
                            onClose()
                        })
                    }
                }

                if (aiReady && looksLikeQuestion) {
                    item(key = "ask-kite") {
                        AskKiteCard(
                            question = q,
                            answer = answer,
                            asking = asking,
                            onAsk = {
                                asking = true
                                scope.launch {
                                    answer = KiteAI.answer(q) ?: "Fluid AI couldn't answer that on device — try searching the web."
                                    asking = false
                                }
                            },
                        )
                    }
                }

                if (results.apps.isNotEmpty()) {
                    item { AppRows(results.apps.take(columns * 2), columns, settings, onLaunch, onAppLongPress) }
                }

                results.calculation?.let { calc ->
                    item {
                        ResultRow(
                            icon = Icons.Outlined.Calculate,
                            title = "= ${calc.result}",
                            subtitle = "Tap to copy",
                            emphasize = true,
                            onClick = { SystemActions.copy(context, calc.result) },
                        )
                    }
                }

                items(commandActions) { action ->
                    ResultRow(action.icon, action.title, action.subtitle, emphasize = true, onClick = {
                        action.run(context)
                        onClose()
                    })
                }

                items(results.actions) { action ->
                    ResultRow(action.icon, action.title, action.subtitle, onClick = {
                        action.run(context)
                        onClose()
                    })
                }

                if (results.shortcuts.isNotEmpty()) {
                    item { SectionTitle("Shortcuts") }
                    items(results.shortcuts, key = { "sc:${it.`package`}/${it.id}/${it.userHandle.hashCode()}" }) { sc ->
                        ListItem(
                            headlineContent = { Text(sc.shortLabel?.toString().orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            supportingContent = appLabels[sc.`package`]?.let { { Text(it) } },
                            leadingContent = { ShortcutIcon(sc, 36.dp) },
                            colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                            modifier = Modifier.clickable {
                                kite.apps.startShortcut(sc, null)
                                onClose()
                            },
                        )
                    }
                }

                if (contacts.isNotEmpty()) {
                    item { SectionTitle("Contacts") }
                    items(contacts, key = { "c:${it.id}" }) { contact ->
                        ListItem(
                            headlineContent = { Text(contact.name) },
                            leadingContent = { Avatar(contact.name) },
                            colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                            modifier = Modifier.clickable { contact.open(context) },
                        )
                    }
                }

                if (results.settings.isNotEmpty()) {
                    item { SectionTitle("Settings") }
                    items(results.settings, key = { "s:${it.title}" }) { s ->
                        ResultRow(s.icon, s.title, "System settings", onClick = { s.open(context) })
                    }
                }

                item { SectionTitle("More") }
                item {
                    ResultRow(Icons.Outlined.Public, "Search the web for \"$q\"", settings.webEngine.label, onClick = {
                        SystemActions.webSearch(context, q, settings.webEngine)
                    })
                }
                item {
                    ResultRow(Icons.Outlined.Shop, "Find \"$q\" on Play Store", null, onClick = {
                        SystemActions.searchPlayStore(context, q)
                    })
                }
            }
        }
    }
}

@Composable
private fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    focus: FocusRequester,
    onBack: () -> Unit,
    onGo: () -> Unit,
    onVoice: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = CircleShape,
        color = cs.surfaceContainerHighest,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .height(56.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Close search") }
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text("Search your phone and the web", style = MaterialTheme.typography.bodyLarge, color = cs.onSurfaceVariant, maxLines = 1)
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = cs.onSurface),
                    cursorBrush = SolidColor(cs.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { onGo() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focus),
                )
            }
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) { Icon(Icons.Rounded.Close, contentDescription = "Clear") }
            } else {
                IconButton(onClick = onVoice) { Icon(Icons.Rounded.Mic, contentDescription = "Voice search") }
            }
        }
    }
}

@Composable
private fun AppRows(
    apps: List<AppItem>,
    columns: Int,
    settings: Settings,
    onLaunch: (AppItem, Rect?) -> Unit,
    onAppLongPress: (AppItem) -> Unit,
) {
    Column(Modifier.padding(horizontal = 8.dp)) {
        apps.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { app ->
                    AppTile(
                        app = app,
                        iconSize = settings.iconSize.dp.dp,
                        themed = settings.themedIcons,
                        showLabel = true,
                        onClick = { bounds -> onLaunch(app, bounds) },
                        onLongClick = { onAppLongPress(app) },
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun ResultRow(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
    emphasize: Boolean = false,
) {
    val cs = MaterialTheme.colorScheme
    ListItem(
        headlineContent = {
            Text(
                title,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = if (emphasize) MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Medium) else MaterialTheme.typography.bodyLarge,
            )
        },
        supportingContent = subtitle?.let { { Text(it) } },
        leadingContent = {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(cs.secondaryContainer),
            ) {
                Icon(icon, contentDescription = null, tint = cs.onSecondaryContainer, modifier = Modifier.size(22.dp))
            }
        },
        colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
        modifier = Modifier
            .padding(horizontal = 8.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick),
    )
}

@Composable
private fun Avatar(name: String) {
    val cs = MaterialTheme.colorScheme
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(cs.tertiaryContainer),
    ) {
        Text(
            name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?",
            style = MaterialTheme.typography.titleMedium,
            color = cs.onTertiaryContainer,
        )
    }
}

private val questionStarts = listOf(
    "what", "who", "how", "why", "when", "where", "which", "is ", "are ", "can ", "does ", "do ", "define", "explain",
    "tell me", "should", "could", "would", "meaning of",
)

private fun isQuestion(text: String): Boolean {
    val t = text.trim().lowercase()
    if (t.length < 6) return false
    return t.endsWith("?") || questionStarts.any { t.startsWith(it) }
}

/** Turns what Fluid AI understood into a one-tap action. */
private fun aiQuickAction(context: android.content.Context, intent: KiteAI.Intent, apps: List<AppItem>, settings: Settings, onLaunch: (AppItem, Rect?) -> Unit): QuickAction? {
    val value = intent.value.trim()
    return when (intent.action) {
        "silence" -> {
            val t = intent.time?.trim().orEmpty()
            val now = java.util.Calendar.getInstance()
            val until = when {
                t.contains("meeting", ignoreCase = true) -> app.kite.launcher.ai.Commands.Until.Meeting
                t.contains(':') -> app.kite.launcher.ai.Commands.parseSilence("silence until $t", now) ?: return null
                t.toIntOrNull() != null -> app.kite.launcher.ai.Commands.Until.At(now.timeInMillis + t.toInt().coerceIn(1, 1440) * 60_000L)
                else -> app.kite.launcher.ai.Commands.Until.At(now.timeInMillis + 60 * 60_000L)
            }
            app.kite.launcher.ai.Commands.silenceAction(context, until)
        }
        "recall" -> {
            val kind = app.kite.launcher.ai.Commands.Kind.entries.firstOrNull { value.startsWith(it.noun.take(4), ignoreCase = true) }
                ?: app.kite.launcher.ai.Commands.Kind.Using
            val whenPart = when (intent.time?.lowercase()) {
                "last_night" -> app.kite.launcher.ai.Commands.When.LastNight
                "this_morning" -> app.kite.launcher.ai.Commands.When.ThisMorning
                "yesterday" -> app.kite.launcher.ai.Commands.When.Yesterday
                "earlier" -> app.kite.launcher.ai.Commands.When.Earlier
                else -> app.kite.launcher.ai.Commands.When.Recently
            }
            app.kite.launcher.ai.Commands.recallAction(context, kind, whenPart, apps) { onLaunch(it, null) }
        }
        "open_app" -> {
            val app = Matcher.rank(apps, value, label = { it.label }).firstOrNull() ?: return null
            QuickAction("Open ${app.label}", "Fluid AI", Icons.Outlined.AutoAwesome) { onLaunch(app, null) }
        }
        "alarm" -> {
            val parts = intent.time?.split(":") ?: return null
            val h = parts.getOrNull(0)?.trim()?.toIntOrNull() ?: return null
            val m = parts.getOrNull(1)?.trim()?.take(2)?.toIntOrNull() ?: 0
            if (h !in 0..23 || m !in 0..59) return null
            QuickAction("Set an alarm for %d:%02d".format(h, m), "Fluid AI · Clock", Icons.Outlined.Alarm) { SystemActions.setAlarm(it, h, m) }
        }
        "timer" -> {
            val minutes = (intent.time ?: value).filter { it.isDigit() }.toIntOrNull()?.takeIf { it in 1..1440 } ?: return null
            QuickAction("Start a $minutes min timer", "Fluid AI · Clock", Icons.Outlined.Timer) { SystemActions.setTimer(it, minutes * 60) }
        }
        "call" -> if (value.isBlank()) null else QuickAction("Call $value", "Fluid AI · Phone", Icons.Outlined.Call) { ctx ->
            val number = value.filter { c -> c.isDigit() || c == '+' }
            if (number.length >= 6) SystemActions.dial(ctx, number)
            else SystemActions.start(ctx, android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("content://contacts/people/")))
        }
        "navigate" -> if (value.isBlank()) null else QuickAction("Directions to $value", "Fluid AI · Maps", Icons.Outlined.Directions) { ctx ->
            SystemActions.directions(ctx, value)
        }
        "web" -> if (value.isBlank()) null else QuickAction("Search the web for \"$value\"", "Fluid AI", Icons.Outlined.Public) { SystemActions.webSearch(it, value, settings.webEngine) }
        "settings" -> SettingsShortcuts.search(value).firstOrNull()?.let { st -> QuickAction("Open ${st.title} settings", "Fluid AI", st.icon) { st.open(it) } }
        else -> null
    }
}

@Composable
private fun AskKiteCard(question: String, answer: String?, asking: Boolean, onAsk: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(cs.primaryContainer.copy(alpha = 0.85f), cs.tertiaryContainer.copy(alpha = 0.7f))))
            .clickable(enabled = answer == null && !asking, onClick = onAsk)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = cs.onPrimaryContainer, modifier = Modifier.size(18.dp))
            Text(
                when {
                    answer != null -> "Fluid AI (on-device)"
                    asking -> "Thinking…"
                    else -> "Ask Fluid AI"
                },
                style = MaterialTheme.typography.labelLarge,
                color = cs.onPrimaryContainer,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        Text(
            answer ?: question,
            style = if (answer != null) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium,
            color = cs.onPrimaryContainer.copy(alpha = if (answer != null) 1f else 0.75f),
            modifier = Modifier.padding(top = 6.dp),
        )
        if (answer != null) {
            var reporting by remember { mutableStateOf(false) }
            if (reporting) app.kite.launcher.ui.components.AiReportDialog(question, answer, onDismiss = { reporting = false })
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                Text(
                    "Generated on your phone by Gemini Nano. It can be wrong.",
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onPrimaryContainer.copy(alpha = 0.6f),
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "Report",
                    style = MaterialTheme.typography.labelMedium,
                    color = cs.onPrimaryContainer,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { reporting = true }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
    }
}
