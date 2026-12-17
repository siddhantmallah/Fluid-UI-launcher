package app.kite.launcher.ui.linux

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kite.launcher.AppItem
import kotlinx.coroutines.delay

private val TermFont = 12.5.sp

/** Commands that are useless without an argument: tapping their chip fills the prompt instead of running. */
private val needsArg = setOf(
    "open", "run", "launch", "xdg-open", "start", "man", "cat", "cd", "echo", "apt", "apt-get", "pkg", "which",
    "whereis", "find", "search", "google", "calc", "bc", "expr", "sudo", "su", "doas", "rm", "dnf", "pacman",
    "ping", "ping6", "nslookup", "dig", "host", "curl", "tlscheck", "sslcheck", "headers", "secheaders", "hash", "md5sum",
    "sha1sum", "sha256sum", "sha512sum", "base64", "b64", "urlencode", "urldecode", "jwt",
)

/** A suggestion that is only a template ("hash sha256 ", "curl -I https://") fills the prompt instead of running. */
private fun isTemplate(s: String): Boolean = s.endsWith(' ') || s.endsWith("://") || (!s.contains(' ') && s in needsArg)

fun segsToAnnotated(segs: List<Seg>, p: LinuxPalette): AnnotatedString = buildAnnotatedString {
    for (s in segs) {
        withStyle(SpanStyle(color = p.tone(s.tone), fontWeight = if (s.bold) FontWeight.Bold else null)) { append(s.text) }
    }
}

/** Workspace 2: a tiling-terminal style window running otsh. */
@Composable
fun LinuxTerminal(
    state: TerminalState,
    apps: List<AppItem>,
    env: (cols: Int) -> ShellEnv,
    focusRequest: Boolean,
    onFocusHandled: () -> Unit,
    active: Boolean,
    onDesktop: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val p = LocalLinux.current
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val charPx = remember(density) { measurer.measure("0123456789", monoStyle(p.fg, TermFont)).size.width / 10f }

    LaunchedEffect(focusRequest) {
        if (focusRequest) {
            delay(220) // let the workspace slide in first
            runCatching { focus.requestFocus() }
            keyboard?.show()
            onFocusHandled()
        }
    }
    LaunchedEffect(active) { if (!active) focusManager.clearFocus() }
    LaunchedEffect(state.lines.size) {
        if (state.lines.isNotEmpty()) listState.animateScrollToItem(state.lines.lastIndex)
    }

    val tapToType = Modifier.clickable(remember { MutableInteractionSource() }, indication = null) {
        runCatching { focus.requestFocus() }
        keyboard?.show()
    }

    BoxWithConstraints(modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
        val cols = with(density) { ((maxWidth - 28.dp).toPx() / charPx).toInt() }.coerceAtLeast(20)
        SideEffect { state.cols = cols }
        fun run(cmd: String) {
            Shell.execute(cmd, state, env(cols))
            state.setInput("")
        }

        val style = LocalDesktopStyle.current
        val shape = panelShape()
        val window = when (style) {
            DesktopStyle.Elementary -> Modifier
                .shadow(8.dp, shape, ambientColor = Color.Black.copy(alpha = 0.3f), spotColor = Color.Black.copy(alpha = 0.35f))
                .clip(shape)
                .background(p.surface)
                .border(1.dp, p.border.copy(alpha = 0.7f), shape)
            DesktopStyle.Glass -> Modifier.glass(shape, strong = true)
            DesktopStyle.Ubuntu -> Modifier
                .clip(shape)
                .background(Color(0xFF2C0A22).copy(alpha = 0.97f)) // the classic aubergine terminal
                .border(1.dp, if (focused) p.accent.copy(alpha = 0.5f) else Color.White.copy(alpha = 0.08f), shape)
            DesktopStyle.Kali -> Modifier
                .clip(shape)
                .background(p.bg.copy(alpha = 0.95f))
                .border(1.dp, if (focused) p.accent.copy(alpha = 0.8f) else p.border, shape)
            DesktopStyle.Fluid -> Modifier
                .clip(shape)
                .background(Brush.verticalGradient(listOf(p.bg.copy(alpha = 0.92f), p.bg2.copy(alpha = 0.92f))))
                .border(1.dp, if (focused) p.accent.copy(alpha = 0.7f) else p.border, shape)
        }
        Column(Modifier.fillMaxSize().then(window)) {
            TitleBar(state, focused, onDesktop)
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth().then(tapToType),
                state = listState,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            ) {
                items(state.lines, key = { it.id }) { line ->
                    val text = remember(line.id, p) { segsToAnnotated(line.segs, p) }
                    Text(text, style = monoStyle(p.fg, TermFont), softWrap = true)
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(p.border.copy(alpha = 0.5f)))
            PromptRow(state, focused, focus, onFocus = { focused = it }, onRun = ::run)
            SuggestionBar(state, apps, onRun = ::run)
        }
    }
}

/** One window-control button: a small circle (or square for Kali style) with a glyph. */
@Composable
private fun WinButton(glyph: String, bg: Color, fg: Color, square: Boolean = false) {
    Box(
        Modifier.size(20.dp).clip(if (square) RoundedCornerShape(3.dp) else CircleShape).background(bg),
        contentAlignment = Alignment.Center,
    ) { Text(glyph, style = monoStyle(fg, 11.sp, bold = true)) }
}

@Composable
private fun TitleBar(state: TerminalState, focused: Boolean, onDesktop: () -> Unit) {
    val p = LocalLinux.current
    val style = LocalDesktopStyle.current
    val title = "${Shell.USER}@${Shell.HOST}: ${state.displayCwd}"
    if (style != DesktopStyle.Fluid) {
        val bar = when (style) {
            DesktopStyle.Elementary -> p.surfaceHi
            DesktopStyle.Ubuntu -> Color(0xFF303030)
            DesktopStyle.Glass -> p.fg.copy(alpha = 0.05f)
            else -> p.surfaceHi.copy(alpha = 0.9f)
        }
        val titleColor = if (style == DesktopStyle.Ubuntu) Color(0xFFF2F2F2) else p.fg
        Box(Modifier.fillMaxWidth().background(bar).padding(horizontal = 10.dp, vertical = 8.dp)) {
            when (style) {
                // Pantheon: close on the left, maximise on the right.
                DesktopStyle.Elementary -> {
                    Box(Modifier.align(Alignment.CenterStart)) { WinButton("×", p.dim.copy(alpha = if (focused) 0.9f else 0.5f), p.surfaceHi) }
                    Box(Modifier.align(Alignment.CenterEnd)) { WinButton("+", p.dim.copy(alpha = if (focused) 0.6f else 0.35f), p.surfaceHi) }
                }
                DesktopStyle.Glass -> Box(Modifier.align(Alignment.CenterStart)) { WindowLights(onDesktop) }
                // GNOME/Yaru: buttons on the right, orange close.
                DesktopStyle.Ubuntu -> Row(Modifier.align(Alignment.CenterEnd), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WinButton("–", Color.White.copy(alpha = 0.1f), Color(0xFFDDDDDD))
                    WinButton("□", Color.White.copy(alpha = 0.1f), Color(0xFFDDDDDD))
                    WinButton("×", if (focused) p.accent else p.accent.copy(alpha = 0.7f), Color.White)
                }
                // Xfce: terminal glyph left, flat square buttons right.
                else -> {
                    Text(">_", style = monoStyle(p.accent, 12.sp, bold = true), modifier = Modifier.align(Alignment.CenterStart))
                    Row(Modifier.align(Alignment.CenterEnd), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        WinButton("–", Color.Transparent, p.dim, square = true)
                        WinButton("□", Color.Transparent, p.dim, square = true)
                        WinButton("×", if (focused) p.red.copy(alpha = 0.85f) else Color.Transparent, if (focused) Color.White else p.dim, square = true)
                    }
                }
            }
            Text(
                title,
                style = uiStyle(titleColor, 12.sp, bold = true),
                modifier = Modifier.align(Alignment.Center).padding(horizontal = 76.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        return
    }
    Row(
        Modifier.fillMaxWidth().background(p.surfaceHi.copy(alpha = 0.6f)).padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf(p.red, p.yellow, p.green).forEach { c ->
            Box(Modifier.size(11.dp).clip(CircleShape).background(if (focused) c else c.copy(alpha = 0.45f)))
            Spacer(Modifier.width(7.dp))
        }
        Text(
            "${Shell.USER}@${Shell.HOST}: ${state.displayCwd}",
            style = monoStyle(p.fg, 12.sp, bold = true),
            modifier = Modifier.weight(1f).padding(start = 6.dp),
            maxLines = 1,
        )
        Pill("otsh", p.accent)
    }
}

@Composable
private fun PromptRow(
    state: TerminalState,
    focused: Boolean,
    focus: FocusRequester,
    onFocus: (Boolean) -> Unit,
    onRun: (String) -> Unit,
) {
    val p = LocalLinux.current
    val on by androidx.compose.runtime.produceState(1f) {
        while (true) {
            kotlinx.coroutines.delay(530)
            value = 1f - value
        }
    }
    val prompt = remember(state.displayCwd, state.style, p) { segsToAnnotated(Shell.prompt(state, ""), p) }
    val header = remember(state.displayCwd, state.style, p) { Shell.promptHeader(state)?.let { segsToAnnotated(it, p) } }
    if (header != null) {
        Text(header, style = monoStyle(p.fg, TermFont), maxLines = 1, modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 8.dp))
    }
    Row(
        Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = if (header != null) 2.dp else 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(prompt, style = monoStyle(p.fg, TermFont), maxLines = 1)
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            BasicTextField(
                value = state.input,
                onValueChange = { state.input = it },
                singleLine = true,
                textStyle = monoStyle(p.fg, TermFont),
                cursorBrush = SolidColor(p.accent),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Text,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { onRun(state.input.text) }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus).onFocusChanged { onFocus(it.isFocused) },
            )
            if (!focused && state.input.text.isEmpty()) {
                Box(Modifier.size(width = 8.dp, height = 15.dp).alpha(on).background(p.accent))
            }
        }
    }
}

@Composable
private fun SuggestionBar(state: TerminalState, apps: List<AppItem>, onRun: (String) -> Unit) {
    val p = LocalLinux.current
    val text = state.input.text
    val suggestions = remember(text, apps) { Shell.suggestions(text, apps) }
    LazyRow(
        Modifier.fillMaxWidth().background(p.surface.copy(alpha = 0.7f)),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item { KeyChip("↑", p.accent2) { state.recall(older = true) } }
        item { KeyChip("↓", p.accent2) { state.recall(older = false) } }
        item {
            KeyChip("⇥", p.accent2) {
                val first = suggestions.firstOrNull()
                if (first != null) state.setInput(if (first.substringBefore(' ') in needsArg && !first.contains(' ')) "$first " else first)
            }
        }
        // ^C stops streaming network tools; with nothing running it abandons the typed line, like bash.
        item {
            KeyChip("^C", if (state.running > 0) p.red else p.accent2) {
                if (!state.interrupt()) state.setInput("")
            }
        }
        item { KeyChip("^L", p.accent2) { onRun("clear") } }
        item { KeyChip("|", p.accent2) { state.setInput(state.input.text.trimEnd() + " | grep ") } }
        items(suggestions) { s ->
            SuggestChip(s) {
                when {
                    !s.contains(' ') && s in needsArg -> state.setInput("$s ")
                    isTemplate(s) -> state.setInput(s)
                    else -> onRun(s)
                }
            }
        }
    }
}

@Composable
private fun KeyChip(label: String, color: Color, onClick: () -> Unit) {
    val p = LocalLinux.current
    Box(
        Modifier.clip(RoundedCornerShape(8.dp)).background(p.bg.copy(alpha = 0.7f))
            .border(1.dp, p.border, RoundedCornerShape(8.dp)).clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, style = monoStyle(color, 12.sp, bold = true)) }
}

@Composable
private fun SuggestChip(label: String, onClick: () -> Unit) {
    val p = LocalLinux.current
    Box(
        Modifier.clip(RoundedCornerShape(50)).background(p.accent.copy(alpha = 0.12f))
            .border(1.dp, p.accent.copy(alpha = 0.4f), RoundedCornerShape(50)).clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) { Text(label, style = monoStyle(p.accent, 12.sp), maxLines = 1) }
}
