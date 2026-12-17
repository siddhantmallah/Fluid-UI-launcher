package app.kite.launcher.ui.linux

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.TextFieldValue
import app.kite.launcher.AppItem
import app.kite.launcher.system.SystemHistory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ---------------------------------------------------------------- output model

@Immutable
class Seg(val text: String, val tone: Tone = Tone.Fg, val bold: Boolean = false)

@Immutable
class TermLine(val id: Long, val segs: List<Seg>) {
    val plain: String get() = segs.joinToString("") { it.text }
}

class LineBuilder {
    val segs = mutableListOf<Seg>()
    fun t(text: String, tone: Tone = Tone.Fg, bold: Boolean = false) {
        if (text.isNotEmpty()) segs += Seg(text, tone, bold)
    }
}

/** What a command prints; flushed into the scrollback after optional `| grep` / `| head` filters. */
class ShellOutput {
    val lines = mutableListOf<List<Seg>>()
    fun line(block: LineBuilder.() -> Unit) {
        lines += LineBuilder().apply(block).segs.toList()
    }
    fun text(s: String, tone: Tone = Tone.Fg, bold: Boolean = false) = s.split('\n').forEach { l -> line { t(l, tone, bold) } }
    fun blank() {
        lines += emptyList<Seg>()
    }
    fun kv(key: String, value: String, keyTone: Tone = Tone.Accent, width: Int = 12) = line {
        t(key.padEnd(width), keyTone, bold = true)
        t(value)
    }
    fun err(s: String) = text(s, Tone.Red)
}

// ---------------------------------------------------------------- state

/** Scrollback, input and history. Hoisted above the pager so it survives switching workspaces. */
@Stable
class TerminalState {
    private var nextId = 0L
    val lines = mutableStateListOf<TermLine>()
    val history = mutableStateListOf<String>()
    var historyCursor = -1
    var input by mutableStateOf(TextFieldValue(""))
    var cwd by mutableStateOf(HOME)
    /** Last measured terminal width in characters (for commands run from other workspaces). */
    var cols = 48
    /** Desktop style: picks the prompt (Kali style uses the two-line prompt). */
    var style by mutableStateOf(DesktopStyle.Fluid)
    /** Background commands still streaming output (ping, dig, curl…); ^C cancels them. */
    var running by mutableIntStateOf(0)
    internal val jobs = mutableListOf<Job>()

    /** ^C: cancels every running background command. */
    fun interrupt(): Boolean {
        if (jobs.isEmpty()) return false
        jobs.toList().forEach { it.cancel() }
        return true
    }

    fun append(segs: List<Seg>) {
        lines += TermLine(nextId++, segs)
        if (lines.size > MAX_LINES) lines.removeRange(0, lines.size - MAX_LINES)
    }

    fun clear() = lines.clear()

    fun setInput(text: String) {
        input = TextFieldValue(text, androidx.compose.ui.text.TextRange(text.length))
    }

    /** ↑ / ↓ through history like bash. */
    fun recall(older: Boolean) {
        if (history.isEmpty()) return
        historyCursor = when {
            older && historyCursor < 0 -> history.lastIndex
            older -> (historyCursor - 1).coerceAtLeast(0)
            historyCursor < 0 -> return
            else -> historyCursor + 1
        }
        if (historyCursor > history.lastIndex) {
            historyCursor = -1
            setInput("")
        } else setInput(history[historyCursor])
    }

    val displayCwd: String get() = if (cwd.startsWith(HOME)) "~" + cwd.removePrefix(HOME) else cwd

    companion object {
        const val HOME = "/home/otter"
        const val MAX_LINES = 800
    }
}

/** Everything a command may touch outside the terminal. */
class ShellEnv(
    val context: Context,
    val apps: List<AppItem>,
    val stats: () -> SystemHistory,
    val cols: Int,
    val palette: LinuxPalette,
    val launch: (AppItem) -> Unit,
    val exit: () -> Unit,
    val openSettings: () -> Unit,
    val openNotifications: () -> Unit,
    val showWorkspace: (Int) -> Unit,
    val setTheme: (LinuxPalette) -> Unit,
    val matrix: () -> Unit,
    val activities: () -> Unit,
    val style: DesktopStyle = DesktopStyle.Fluid,
    val setStyle: (DesktopStyle) -> Unit = {},
    /** Scope for commands that stream output (network tools); cancelled when Linux mode closes. */
    val scope: CoroutineScope? = null,
)

class Cmd(
    val names: List<String>,
    val usage: String,
    val help: String,
    val group: String,
    val run: ShellCall.() -> Unit,
)

class ShellCall(val env: ShellEnv, val state: TerminalState, val out: ShellOutput, val args: List<String>, val raw: String) {
    var clear = false
    val rest: String get() = raw.trim().substringAfter(' ', "").trim()

    /**
     * Runs [block] in the background, streaming lines into the terminal as they arrive. Network work inside hops to
     * Dispatchers.IO with timeouts; ^C (or leaving Linux mode) cancels it.
     */
    fun stream(block: suspend StreamOut.() -> Unit) {
        val scope = env.scope
        if (scope == null) {
            out.err("${raw.trim().substringBefore(' ')}: background jobs are unavailable here")
            return
        }
        val name = raw.trim().substringBefore(' ')
        val so = StreamOut(state)
        state.running++
        lateinit var job: Job
        job = scope.launch {
            try {
                block(so)
            } catch (e: CancellationException) {
                withContext(NonCancellable) { state.append(listOf(Seg("^C", Tone.Dim, bold = true))) }
                throw e
            } catch (e: Throwable) {
                so.err("$name: ${describeError(e)}")
            } finally {
                state.running = (state.running - 1).coerceAtLeast(0)
                state.jobs.remove(job)
            }
        }
        if (job.isActive) state.jobs += job
    }
}

/** Output sink for [ShellCall.stream]: each call lands in the scrollback right away (on the main thread). */
class StreamOut(private val state: TerminalState) {
    suspend fun line(block: LineBuilder.() -> Unit) {
        val segs = LineBuilder().apply(block).segs.toList()
        withContext(Dispatchers.Main.immediate) { state.append(segs) }
    }
    suspend fun text(s: String, tone: Tone = Tone.Fg, bold: Boolean = false) {
        for (l in s.split('\n')) line { t(l, tone, bold) }
    }
    suspend fun blank() = line {}
    suspend fun kv(key: String, value: String, keyTone: Tone = Tone.Accent, width: Int = 12, valueTone: Tone = Tone.Fg) = line {
        t(key.padEnd(width), keyTone, bold = true)
        t(value, valueTone)
    }
    suspend fun err(s: String) = text(s, Tone.Red)
}

// ---------------------------------------------------------------- helpers

/** "Google Chrome" → "google-chrome": apps shown as executables. */
fun execName(label: String): String = label.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "app" }

private fun isSubsequence(q: String, s: String): Boolean {
    var i = 0
    for (c in s) if (i < q.length && q[i] == c) i++
    return i == q.length
}

/** 0 = no match, higher is better. */
fun appScore(query: String, app: AppItem): Int {
    val q = query.trim().lowercase()
    if (q.isEmpty()) return 0
    val qe = execName(q)
    val e = execName(app.label)
    val l = app.label.lowercase()
    return when {
        e == qe || l == q -> 100
        e.startsWith(qe) || l.startsWith(q) -> 80
        l.split(' ', '-', '.').any { it.startsWith(q) } -> 70
        e.contains(qe) || l.contains(q) -> 60
        app.entry.packageName.lowercase().contains(q.replace(" ", "")) -> 40
        qe.length >= 3 && isSubsequence(qe.replace("-", ""), e.replace("-", "")) -> 20
        else -> 0
    }
}

fun bestApp(query: String, apps: List<AppItem>, minScore: Int = 20): AppItem? =
    apps.map { it to appScore(query, it) }.filter { it.second >= minScore }
        .maxWithOrNull(compareBy<Pair<AppItem, Int>> { it.second }.thenBy { -it.first.label.length })?.first

fun levenshtein(a: String, b: String): Int {
    val dp = IntArray(b.length + 1) { it }
    for (i in 1..a.length) {
        var prev = dp[0]
        dp[0] = i
        for (j in 1..b.length) {
            val tmp = dp[j]
            dp[j] = minOf(dp[j] + 1, dp[j - 1] + 1, prev + if (a[i - 1] == b[j - 1]) 0 else 1)
            prev = tmp
        }
    }
    return dp[b.length]
}

/** Splits on spaces, honouring "double" and 'single' quotes. */
fun tokenize(line: String): List<String> {
    val out = mutableListOf<String>()
    val cur = StringBuilder()
    var quote: Char? = null
    var has = false
    for (c in line) {
        when {
            quote != null && c == quote -> quote = null
            quote == null && (c == '"' || c == '\'') -> { quote = c; has = true }
            quote == null && c.isWhitespace() -> if (cur.isNotEmpty() || has) { out += cur.toString(); cur.clear(); has = false }
            else -> cur.append(c)
        }
    }
    if (cur.isNotEmpty() || has) out += cur.toString()
    return out
}

fun Context.startSafely(intent: Intent): Boolean =
    runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess

/** Tiny arithmetic evaluator for `calc` (+ - * / % ^, parentheses, decimals). */
fun evalMath(expr: String): Double? = runCatching {
    var pos = 0
    val s = expr.replace(" ", "").replace('x', '*').replace('×', '*').replace('÷', '/')
    fun peek() = if (pos < s.length) s[pos] else '\u0000'
    lateinit var parseSum: () -> Double
    fun parseAtom(): Double {
        if (peek() == '-') { pos++; return -parseAtom() }
        if (peek() == '+') { pos++; return parseAtom() }
        if (peek() == '(') {
            pos++
            val v = parseSum()
            require(peek() == ')')
            pos++
            return v
        }
        val start = pos
        while (peek().isDigit() || peek() == '.') pos++
        require(pos > start)
        return s.substring(start, pos).toDouble()
    }
    fun parsePow(): Double {
        val b = parseAtom()
        return if (peek() == '^') { pos++; Math.pow(b, parsePow()) } else b
    }
    fun parseProd(): Double {
        var v = parsePow()
        while (peek() == '*' || peek() == '/' || peek() == '%') {
            val op = s[pos++]
            val r = parsePow()
            v = when (op) { '*' -> v * r; '/' -> v / r; else -> v % r }
        }
        return v
    }
    parseSum = {
        var v = parseProd()
        while (peek() == '+' || peek() == '-') {
            val op = s[pos++]
            val r = parseProd()
            v = if (op == '+') v + r else v - r
        }
        v
    }
    val r = parseSum()
    require(pos == s.length)
    r
}.getOrNull()

// ---------------------------------------------------------------- the shell

object Shell {
    const val USER = "otter"
    const val HOST = "fluid"

    /** Kali style's first prompt line, `┌──(otter㉿fluid)-[~]`; null for the one-line bash prompt. */
    fun promptHeader(state: TerminalState): List<Seg>? =
        if (state.style != DesktopStyle.Kali) null else listOf(
            Seg("┌──(", Tone.Green),
            Seg("$USER㉿$HOST", Tone.Blue, bold = true),
            Seg(")-[", Tone.Green),
            Seg(state.displayCwd, Tone.Fg, bold = true),
            Seg("]", Tone.Green),
        )

    /** The line the command is typed on: `└─$ ` (Kali style) or `otter@fluid:~$ `. */
    fun prompt(state: TerminalState, command: String): List<Seg> =
        if (state.style == DesktopStyle.Kali) listOf(
            Seg("└─", Tone.Green),
            Seg("$ ", Tone.Blue, bold = true),
            Seg(command, Tone.Fg),
        ) else listOf(
            Seg("$USER@$HOST", Tone.Green, bold = true),
            Seg(":", Tone.Fg),
            Seg(state.displayCwd, Tone.Blue, bold = true),
            Seg("$ ", Tone.Fg),
            Seg(command, Tone.Fg),
        )

    val commands: List<Cmd> by lazy { coreCommands() + infoCommands() + netCommands() + toolCommands() + handoffCommands() }
    private val byName: Map<String, Cmd> by lazy { commands.flatMap { c -> c.names.map { it to c } }.toMap() }
    val allNames: List<String> by lazy { commands.flatMap { it.names }.filter { it.length > 1 }.sorted() }

    fun find(name: String): Cmd? = byName[name.lowercase()]

    fun motd(state: TerminalState) {
        val o = ShellOutput()
        o.line { t("Fluid AI Launcher ", Tone.Accent, bold = true); t("· otsh 1.0 (otter shell)", Tone.Dim) }
        o.line { t("Type ", Tone.Dim); t("help", Tone.Yellow, bold = true); t(" for commands, ", Tone.Dim); t("neofetch", Tone.Yellow, bold = true); t(" for a hello, or any app name to launch it.", Tone.Dim) }
        o.blank()
        o.lines.forEach(state::append)
    }

    /** Runs one input line: echoes the prompt, handles `!!` and simple pipes, prints the output. */
    fun execute(input: String, state: TerminalState, env: ShellEnv) {
        var line = input.trim()
        state.historyCursor = -1
        if (line == "!!") line = state.history.lastOrNull() ?: ""
        promptHeader(state)?.let(state::append)
        state.append(prompt(state, line))
        if (line.isEmpty()) return
        if (state.history.lastOrNull() != line) state.history += line
        if (state.history.size > 200) state.history.removeAt(0)

        val stages = line.split('|').map { it.trim() }
        val main = stages.first()
        val tokens = tokenize(main)
        if (tokens.isEmpty()) return
        val out = ShellOutput()
        val call = ShellCall(env, state, out, tokens.drop(1), main)
        val cmd = find(tokens.first())
        if (cmd != null) {
            runCatching { cmd.run(call) }.onFailure { out.err("${tokens.first()}: ${it.message ?: "failed"}") }
        } else {
            notFound(tokens.first(), main, env, out)
        }
        if (call.clear) {
            state.clear()
            return
        }
        var lines: List<List<Seg>> = out.lines
        for (stage in stages.drop(1)) {
            val t = tokenize(stage)
            when (t.firstOrNull()) {
                "grep" -> {
                    val inv = t.contains("-v")
                    val ci = t.contains("-i")
                    val pat = t.drop(1).firstOrNull { !it.startsWith("-") } ?: ""
                    lines = lines.filter { l -> l.joinToString("") { it.text }.contains(pat, ignoreCase = ci) != inv }
                }
                "head" -> lines = lines.take(t.getOrNull(2)?.toIntOrNull() ?: t.getOrNull(1)?.removePrefix("-")?.toIntOrNull() ?: 10)
                "tail" -> lines = lines.takeLast(t.getOrNull(2)?.toIntOrNull() ?: t.getOrNull(1)?.removePrefix("-")?.toIntOrNull() ?: 10)
                "wc" -> lines = listOf(listOf(Seg("${lines.size}")))
                "sort" -> lines = lines.sortedBy { l -> l.joinToString("") { it.text }.lowercase() }
                null -> {}
                else -> lines = lines + listOf(listOf(Seg("otsh: pipe: ${t.first()}: only grep, head, tail, sort and wc are supported", Tone.Red)))
            }
        }
        lines.forEach(state::append)
    }

    private fun notFound(word: String, raw: String, env: ShellEnv, out: ShellOutput) {
        // An app name typed straight into the shell launches it, like running a binary on $PATH.
        val q = raw.trim()
        val app = bestApp(q, env.apps, minScore = if (q.length >= 3) 80 else 100)
        if (app != null) {
            out.line { t("→ ", Tone.Accent); t("exec ", Tone.Dim); t(execName(app.label), Tone.Green, bold = true); t("  (${app.entry.packageName})", Tone.Dim) }
            env.launch(app)
            return
        }
        out.line { t("otsh: ", Tone.Red); t(word, Tone.Fg, bold = true); t(": command not found", Tone.Red) }
        val w = word.lowercase()
        val cmd = allNames.minByOrNull { levenshtein(w, it) }
        val cmdDist = cmd?.let { levenshtein(w, it) } ?: Int.MAX_VALUE
        val fuzzyApp = bestApp(raw, env.apps, minScore = 20)
        when {
            cmd != null && cmdDist <= maxOf(1, w.length / 3) ->
                out.line { t("did you mean ", Tone.Dim); t(cmd, Tone.Yellow, bold = true); t("?", Tone.Dim) }
            fuzzyApp != null ->
                out.line { t("did you mean ", Tone.Dim); t("open ${execName(fuzzyApp.label)}", Tone.Yellow, bold = true); t("?", Tone.Dim) }
            else -> out.line { t("try ", Tone.Dim); t("help", Tone.Yellow, bold = true); t(" or ", Tone.Dim); t("ls", Tone.Yellow, bold = true) }
        }
    }

    /** Suggestions for the chip bar above the keyboard. */
    fun suggestions(input: String, apps: List<AppItem>): List<String> {
        val text = input.trimStart()
        if (text.isBlank()) return listOf("neofetch", "htop", "ls", "help", "theme", "ip a", "myip", "passgen", "free -h", "sensors", "matrix", "ottersay hi")
        val parts = text.split(' ')
        if (parts.size == 1) {
            val p = parts[0].lowercase()
            val cmds = allNames.filter { it.startsWith(p) && it != p }.take(6)
            val appHits = apps.filter { appScore(p, it) >= 60 }.sortedByDescending { appScore(p, it) }.take(6).map { execName(it.label) }
            return (cmds + appHits).distinct().take(10)
        }
        val head = parts[0].lowercase()
        val arg = text.substringAfter(' ').trim()
        return when (head) {
            "open", "run", "launch", "xdg-open", "which", "find" ->
                apps.filter { arg.isEmpty() || appScore(arg, it) >= 20 }.sortedByDescending { appScore(arg, it) }.take(10).map { "$head ${execName(it.label)}" }
            "theme", "colors", "style" ->
                (DesktopStyle.entries.map { "theme ${it.id}" } + listOf("theme light", "theme dark") + LinuxPalettes.all.map { "theme ${it.id}" })
                    .filter { arg.isEmpty() || it.removePrefix("theme ").startsWith(arg) }
            "hash" -> listOf("md5", "sha1", "sha256", "sha512").filter { arg.isEmpty() || it.startsWith(arg) }.map { "hash $it " }
            "base64" -> listOf("base64 -e ", "base64 -d ")
            "ping", "ping6" -> listOf("$head -c 4 ", "$head 1.1.1.1", "$head -c 3 example.com")
            "nslookup", "dig", "host" -> listOf("$head example.com", "$head example.com AAAA")
            "curl" -> listOf("curl -I https://", "curl -I -L https://")
            "tlscheck", "sslcheck" -> listOf("$head example.com", "$head example.com:443")
            "headers" -> listOf("headers https://")
            "passgen", "pwgen" -> listOf("$head 16", "$head 24", "$head 32 -c", "$head 20 -s")
            "termux" -> listOf("termux", "termux pkg update", "termux pkg install python")
            "nethunter" -> listOf("nethunter", "nethunter term")
            "man" -> allNames.filter { it.startsWith(arg) }.take(10).map { "man $it" }
            "cat" -> listOf("/proc/cpuinfo", "/proc/meminfo", "/proc/version", "/etc/os-release", "~/readme.txt").map { "cat $it" }
            "cd" -> listOf("~", "/", "/usr/bin", "/proc", "/etc", "~/Desktop").map { "cd $it" }
            else -> emptyList()
        }
    }

    // ------------------------------------------------------------ core commands

    private fun coreCommands(): List<Cmd> = listOf(
        Cmd(listOf("help", "?"), "help", "show this list", "shell") {
            val groups = Shell.commands.groupBy { it.group }
            for ((g, cs) in groups) {
                out.line { t("# $g", Tone.Yellow, bold = true) }
                cs.forEach { c ->
                    // Long usages get their description on the next line, so the two never run together.
                    if (c.usage.length > 17) {
                        out.line { t("  " + c.usage, Tone.Accent, bold = true) }
                        out.line { t("      " + c.help, Tone.Dim) }
                    } else {
                        out.line { t("  " + c.usage.padEnd(19), Tone.Accent, bold = true); t(c.help, Tone.Dim) }
                    }
                }
            }
            out.line { t("Pipes: ", Tone.Dim); t("cmd | grep x | head -5", Tone.Fg); t("  ·  ", Tone.Dim); t("!!", Tone.Fg); t(" repeats the last command", Tone.Dim) }
            out.line { t("Network tools stream in the background (output isn't piped); tap ", Tone.Dim); t("^C", Tone.Fg, bold = true); t(" to stop them.", Tone.Dim) }
            out.line { t("They only contact the host you type. No scanning or discovery tools, by design.", Tone.Dim) }
        },
        Cmd(listOf("man"), "man <cmd>", "manual page for a command", "shell") {
            val c = args.firstOrNull()?.let { Shell.find(it) }
            if (c == null) out.err("What manual page do you want?") else {
                out.line { t(c.names.first().uppercase() + "(1)", Tone.Yellow, bold = true); t("            otsh manual", Tone.Dim) }
                out.line { t("NAME", Tone.Fg, bold = true) }
                out.line { t("    ${c.names.joinToString(", ")} - ${c.help}") }
                out.line { t("SYNOPSIS", Tone.Fg, bold = true) }
                out.line { t("    ${c.usage}", Tone.Accent) }
            }
        },
        Cmd(listOf("clear", "cls", "reset"), "clear", "clear the screen", "shell") { clear = true },
        Cmd(listOf("history"), "history", "previous commands", "shell") {
            state.history.forEachIndexed { i, h -> out.line { t("%4d  ".format(i + 1), Tone.Dim); t(h) } }
        },
        Cmd(listOf("echo"), "echo <text>", "print text", "shell") {
            val txt = rest.replace("\$USER", USER).replace("\$HOME", TerminalState.HOME).replace("\$SHELL", "/bin/otsh")
                .replace("\$PWD", state.cwd).replace("\$HOSTNAME", HOST)
            out.text(txt.removeSurrounding("\"").removeSurrounding("'"))
        },
        Cmd(listOf("whoami"), "whoami", "current user", "shell") { out.text(USER) },
        Cmd(listOf("hostname"), "hostname", "machine name", "shell") { out.text(HOST) },
        Cmd(listOf("id"), "id", "user and groups", "shell") {
            out.text("uid=1000($USER) gid=1000($USER) groups=1000($USER),27(launcher),44(video),100(users)")
        },
        Cmd(listOf("pwd"), "pwd", "print working directory", "files") { out.text(state.cwd) },
        Cmd(listOf("cd"), "cd <dir>", "change directory", "files") {
            val target = VirtualFs.resolve(state.cwd, args.firstOrNull() ?: "~")
            if (VirtualFs.isDir(target)) state.cwd = target else out.err("cd: ${args.firstOrNull()}: No such file or directory")
        },
        Cmd(listOf("ls", "dir", "ll"), "ls [-l] [dir]", "list files (apps live in /usr/bin)", "files") {
            val long = args.any { it.startsWith("-") && it.contains('l') } || raw.startsWith("ll")
            val target = VirtualFs.resolve(state.cwd, args.firstOrNull { !it.startsWith("-") } ?: ".")
            VirtualFs.list(target, env, out, long)
        },
        Cmd(listOf("cat", "less", "more"), "cat <file>", "print a file (/proc/cpuinfo, /etc/os-release…)", "files") {
            val f = args.firstOrNull()
            if (f == null) out.err("cat: missing file operand") else {
                val path = VirtualFs.resolve(state.cwd, f)
                if (!VirtualFs.cat(path, env, out)) {
                    out.err(if (VirtualFs.isDir(path)) "cat: $f: Is a directory" else "cat: $f: No such file or directory")
                }
            }
        },
        Cmd(listOf("open", "run", "launch", "xdg-open", "start"), "open <app>", "launch an app (fuzzy match)", "apps") {
            if (args.isEmpty()) out.err("usage: open <app>") else {
                val app = bestApp(rest, env.apps)
                if (app == null) out.err("open: no app matches '$rest' (try: ls | grep ${args.first()})") else {
                    out.line { t("→ ", Tone.Accent); t("launching ", Tone.Dim); t(execName(app.label), Tone.Green, bold = true) }
                    env.launch(app)
                }
            }
        },
        Cmd(listOf("which", "whereis", "find"), "which <app>", "find an app and its package", "apps") {
            val hits = env.apps.map { it to appScore(rest, it) }.filter { it.second >= 20 }.sortedByDescending { it.second }.take(12)
            if (hits.isEmpty()) out.err("${args.firstOrNull() ?: ""} not found") else hits.forEach { (a, _) ->
                out.line { t("/usr/bin/", Tone.Dim); t(execName(a.label), Tone.Green, bold = true); t("  ${a.entry.packageName}", Tone.Dim) }
            }
        },
        Cmd(listOf("activities", "apps", "menu"), "activities", "open the app overview", "apps") {
            out.text("opening Activities…", Tone.Dim)
            env.activities()
        },
        Cmd(listOf("apt", "apt-get", "pkg", "dnf", "pacman", "snap", "flatpak"), "apt install <name>", "find an app on Google Play", "apps") {
            val verbs = setOf("install", "search", "-S", "add", "get")
            val q = args.filter { it !in verbs && !it.startsWith("-") }.joinToString(" ")
            when {
                args.firstOrNull() in setOf("update", "upgrade", "-Syu") -> {
                    out.text("Hit:1 play://store stable InRelease", Tone.Dim)
                    out.text("All packages are up to date. (Google Play updates your apps.)", Tone.Green)
                }
                q.isBlank() -> out.err("usage: apt install <name>")
                else -> {
                    out.line { t("Reading package lists… ", Tone.Dim); t("Done", Tone.Green) }
                    out.line { t("Opening Google Play for ", Tone.Dim); t(q, Tone.Accent, bold = true) }
                    val ok = env.context.startSafely(Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=" + Uri.encode(q))))
                    if (!ok) out.err("E: Unable to locate a store on this phone")
                }
            }
        },
        Cmd(listOf("search", "google", "ddg", "www"), "search <query>", "web search", "apps") {
            if (rest.isBlank()) out.err("usage: search <query>") else {
                val ok = env.context.startSafely(Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, rest))
                if (!ok) out.err("search: no browser found")
            }
        },
        Cmd(listOf("desktop", "home"), "desktop", "go to workspace 1 (desktop)", "desktop") { env.showWorkspace(0) },
        Cmd(listOf("htop", "top", "btop", "monitor"), "htop", "go to the system monitor", "desktop") {
            out.text("switching to workspace 3: system monitor", Tone.Dim)
            env.showWorkspace(2)
        },
        Cmd(listOf("theme", "colors", "style"), "theme [name]", "desktop style (glass/elementary/ubuntu/kali/fluid) or palette", "desktop") {
            val n = args.firstOrNull()?.lowercase()
            val style = n?.let { DesktopStyle.find(it) }
            val pal = n?.let { LinuxPalettes.find(it) }
            when {
                n == null -> {
                    out.text("desktop styles:", Tone.Dim)
                    DesktopStyle.entries.forEach { st ->
                        out.line {
                            t(if (st == env.style) " * " else "   ", Tone.Accent, bold = true)
                            t(st.id.padEnd(12), Tone.Accent, bold = true)
                            t(st.title, Tone.Fg)
                        }
                        out.line { t("               " + st.blurb, Tone.Dim) }
                    }
                    out.text("colour palettes:", Tone.Dim)
                    LinuxPalettes.all.forEach { pp ->
                        out.line {
                            t(if (pp.id == env.palette.id) " * " else "   ", Tone.Accent, bold = true)
                            t(pp.id.padEnd(16), Tone.Accent, bold = true)
                            t(pp.title, Tone.Dim)
                        }
                    }
                    out.line { t("usage: ", Tone.Dim); t("theme kali", Tone.Yellow); t(" · ", Tone.Dim); t("theme matrix", Tone.Yellow); t(" · ", Tone.Dim); t("theme dark", Tone.Yellow) }
                }
                n == "light" || n == "dark" -> {
                    val id = if (n == "light") env.style.lightPalette else env.style.darkPalette
                    val target = id?.let { LinuxPalettes.find(it) }
                    if (target == null) out.err("theme: ${env.style.title} has no $n variant (glass and elementary have both)") else {
                        env.setTheme(target)
                        out.line { t("✓ ", Tone.Green, bold = true); t("palette set to ", Tone.Dim); t(target.title, Tone.Accent, bold = true) }
                    }
                }
                style != null -> {
                    env.setStyle(style)
                    out.line { t("✓ ", Tone.Green, bold = true); t("desktop style set to ", Tone.Dim); t(style.title, Tone.Accent, bold = true) }
                    out.text("  " + style.blurb, Tone.Dim)
                }
                pal != null -> {
                    env.setTheme(pal)
                    out.line { t("✓ ", Tone.Green, bold = true); t("palette set to ", Tone.Dim); t(pal.title, Tone.Accent, bold = true) }
                }
                else -> out.err("theme: unknown '$n' (styles: ${DesktopStyle.entries.joinToString(" ") { it.id }} · palettes: ${LinuxPalettes.all.joinToString(" ") { it.id }})")
            }
        },
        Cmd(listOf("matrix", "cmatrix"), "matrix", "wake up, otter…", "desktop") {
            out.text("Follow the white otter.", Tone.Green)
            env.matrix()
        },
        Cmd(listOf("settings", "gnome-control-center", "systemsettings"), "settings", "launcher settings", "desktop") { env.openSettings() },
        Cmd(listOf("notifications", "notify", "notify-send"), "notifications", "pull down the notification shade", "desktop") { env.openNotifications() },
        Cmd(listOf("exit", "logout", "quit"), "exit", "leave Linux mode", "desktop") {
            out.text("logout", Tone.Dim)
            env.exit()
        },
        Cmd(listOf("sudo", "su", "doas"), "sudo <cmd>", "become root (good luck)", "fun") {
            val lines = listOf(
                "$USER is not in the sudoers file. This incident will be reported to the head otter.",
                "Nice try. Root lives in a locked shell at the bottom of the river.",
                "[sudo] password for $USER: ********\nSorry, otters can't hold keys. Paws.",
            )
            out.err(lines[(rest.hashCode() and 0x7fffffff) % lines.size])
        },
        Cmd(listOf("rm"), "rm <file>", "remove files", "fun") {
            if (rest.contains("-rf") && rest.contains("/")) out.err("rm: refusing to remove '/': the otter is still in the river")
            else out.err("rm: cannot remove '$rest': Read-only file system (uninstall apps from the normal home screen)")
        },
        Cmd(listOf("reboot", "shutdown", "poweroff", "halt"), "reboot", "power options", "fun") {
            out.err("$raw: must be superuser. Hold the power button instead.")
        },
        Cmd(listOf("calc", "bc", "expr"), "calc <expr>", "calculator: calc (2+3)*4^2", "fun") {
            val v = evalMath(rest)
            if (v == null) out.err("calc: syntax error") else out.line {
                t("= ", Tone.Dim)
                t(if (v == Math.floor(v) && !v.isInfinite() && kotlin.math.abs(v) < 1e15) v.toLong().toString() else "%.8g".format(v), Tone.Accent, bold = true)
            }
        },
    )
}
