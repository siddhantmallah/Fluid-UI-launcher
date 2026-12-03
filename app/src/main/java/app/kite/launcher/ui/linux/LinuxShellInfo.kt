package app.kite.launcher.ui.linux

import android.content.Context
import android.os.Build
import android.view.WindowManager
import app.kite.launcher.system.SystemHistory
import app.kite.launcher.system.SystemStats
import java.net.NetworkInterface
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

// ---------------------------------------------------------------- neofetch

/** The otter mascot, ASCII only so every monospace font lines it up. */
val OtterArt = listOf(
    "  ,-.        ,-.  ",
    " ( (`-.____.-') ) ",
    "  `.  o    o  ,'  ",
    "  =|    __    |=  ",
    " ==|   (__)   |== ",
    "   \\   \\__/   /   ",
    "    `-.____.-'    ",
    "   /  /    \\  \\   ",
    "  (__/~~~~~~\\__)  ",
    " ~~~ ~~~~~~~~ ~~~ ",
)
const val OTTER_WIDTH = 18

/** Colours the otter per character: water cyan, eyes bright, whiskers dim, fur in the accent. */
fun otterLine(line: String): List<Seg> {
    fun toneOf(c: Char) = when (c) {
        '~' -> Tone.Cyan
        'o' -> Tone.White
        '=' -> Tone.Dim
        else -> Tone.Accent
    }
    val segs = mutableListOf<Seg>()
    var start = 0
    for (i in 1..line.length) {
        if (i == line.length || toneOf(line[i]) != toneOf(line[start])) {
            segs += Seg(line.substring(start, i), toneOf(line[start]), bold = true)
            start = i
        }
    }
    return segs
}

fun screenResolution(context: Context): String = runCatching {
    if (Build.VERSION.SDK_INT >= 30) {
        val b = context.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
        "${b.width()}x${b.height()}"
    } else {
        val dm = context.resources.displayMetrics
        "${dm.widthPixels}x${dm.heightPixels}"
    }
}.getOrElse {
    val dm = context.resources.displayMetrics
    "${dm.widthPixels}x${dm.heightPixels}"
}

fun deviceName(): String {
    val maker = Build.MANUFACTURER.replaceFirstChar { it.titlecase(Locale.ROOT) }
    return if (Build.MODEL.startsWith(Build.MANUFACTURER, ignoreCase = true)) Build.MODEL else "$maker ${Build.MODEL}"
}

fun kernelVersion(): String = System.getProperty("os.version") ?: "unknown"

/** neofetch's key/value list. */
fun neofetchInfo(context: Context, h: SystemHistory, palette: LinuxPalette, apps: Int, style: DesktopStyle = DesktopStyle.Fluid): List<Pair<String, String>> {
    val s = h.now
    val maxGhz = s.cores.maxOfOrNull { it.maxMHz }?.takeIf { it > 0 }?.let { " @ %.2fGHz".format(it / 1000f) } ?: ""
    val cores = s.cores.size.takeIf { it > 0 } ?: Runtime.getRuntime().availableProcessors()
    val b = s.battery
    return listOf(
        "OS" to "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) ${Build.SUPPORTED_ABIS.firstOrNull() ?: ""}".trim(),
        "Host" to deviceName(),
        "Kernel" to kernelVersion(),
        "Uptime" to SystemStats.formatDuration(s.uptimeMs),
        "Packages" to "$apps (android)",
        "Shell" to "otsh 1.0",
        "Resolution" to screenResolution(context),
        "DE" to if (style == DesktopStyle.Fluid) "Fluid AI · Linux mode" else "${style.title} (Fluid AI)",
        "Theme" to palette.title,
        "Terminal" to "fluid-term",
        "CPU" to "${SystemStats.chipName()} ($cores)$maxGhz",
        "GPU" to (s.gpuName ?: if (s.gpu == null) "hidden by this phone" else "integrated"),
        "Memory" to "${SystemStats.formatBytes(s.ramUsed)} / ${SystemStats.formatBytes(s.ramTotal)} (${pct(s.ram)})",
        "Disk (/)" to "${SystemStats.formatBytes(s.storageUsed)} / ${SystemStats.formatBytes(s.storageTotal)} (${pct(s.storage)})",
        "Battery" to "${b.percent}%" + if (b.charging) " [charging${b.plug?.let { ", $it" } ?: ""}]" else " [discharging]",
    )
}

/** Side-by-side when the terminal is wide enough, otter on top otherwise. */
fun neofetchLines(context: Context, h: SystemHistory, palette: LinuxPalette, apps: Int, cols: Int, style: DesktopStyle = DesktopStyle.Fluid): List<List<Seg>> {
    val info = mutableListOf<List<Seg>>()
    info += listOf(Seg(Shell.USER, Tone.Accent, true), Seg("@", Tone.Fg), Seg(Shell.HOST, Tone.Accent, true))
    info += listOf(Seg("-".repeat(Shell.USER.length + Shell.HOST.length + 1), Tone.Dim))
    val sideBySide = cols >= OTTER_WIDTH + 28
    val room = (if (sideBySide) cols - OTTER_WIDTH else cols).coerceAtLeast(16)
    for ((k, v) in neofetchInfo(context, h, palette, apps, style)) {
        val value = v.let { val max = room - k.length - 2; if (it.length > max) it.take((max - 1).coerceAtLeast(1)) + "…" else it }
        info += listOf(Seg(k, Tone.Accent, true), Seg(": ", Tone.Fg), Seg(value, Tone.Fg))
    }
    info += emptyList<Seg>()
    val tones = listOf(Tone.Red, Tone.Green, Tone.Yellow, Tone.Blue, Tone.Magenta, Tone.Cyan, Tone.Accent, Tone.Fg)
    info += tones.map { Seg("███", it) }
    if (!sideBySide) return OtterArt.map(::otterLine) + listOf(emptyList<Seg>()) + info
    val rows = maxOf(OtterArt.size, info.size)
    return (0 until rows).map { i ->
        val art = OtterArt.getOrNull(i)?.let(::otterLine) ?: listOf(Seg(" ".repeat(OTTER_WIDTH)))
        art + info.getOrElse(i) { emptyList() }
    }
}

// ---------------------------------------------------------------- virtual file system

object VirtualFs {
    private const val HOME = TerminalState.HOME
    private val dirs = mapOf(
        "/" to listOf("bin", "dev", "etc", "home", "proc", "sdcard", "sys", "usr"),
        "/usr" to listOf("bin", "share"),
        "/home" to listOf("otter"),
        HOME to listOf("Applications", "Desktop", "Documents", "readme.txt"),
        "/proc" to listOf("cpuinfo", "loadavg", "meminfo", "uptime", "version"),
        "/etc" to listOf("hostname", "motd", "os-release"),
    )
    private val appDirs = setOf("/usr/bin", "/bin", "$HOME/Applications")
    private val denied = setOf("/dev", "/sys", "/sdcard", "/usr/share", "$HOME/Documents")

    fun resolve(cwd: String, arg: String): String {
        val a = when {
            arg == "~" -> HOME
            arg.startsWith("~/") -> HOME + arg.substring(1)
            else -> arg
        }
        val raw = if (a.startsWith("/")) a else "$cwd/$a"
        val parts = ArrayDeque<String>()
        for (p in raw.split('/')) when (p) {
            "", "." -> {}
            ".." -> parts.removeLastOrNull()
            else -> parts.addLast(p)
        }
        return "/" + parts.joinToString("/")
    }

    fun isDir(path: String) = path in dirs || path in appDirs || path in denied || path == "$HOME/Desktop"

    private fun columns(names: List<String>, cols: Int, tone: Tone, out: ShellOutput) {
        if (names.isEmpty()) return
        val w = (names.maxOf { it.length } + 2).coerceAtMost(28)
        val per = (cols / w).coerceAtLeast(1)
        val rows = (names.size + per - 1) / per
        for (r in 0 until rows) out.line {
            for (c in 0 until per) {
                val n = names.getOrNull(c * rows + r) ?: continue
                val shown = if (n.length > w - 2) n.take(w - 3) + "…" else n
                t(shown.padEnd(w), tone, bold = tone == Tone.Green)
            }
        }
    }

    fun list(path: String, env: ShellEnv, out: ShellOutput, long: Boolean) {
        when {
            path in appDirs -> {
                val names = env.apps.map { execName(it.label) }
                if (long) {
                    out.text("total ${names.size}", Tone.Dim)
                    env.apps.forEach { a ->
                        out.line { t("-rwxr-xr-x ", Tone.Dim); t("otter ", Tone.Yellow); t(execName(a.label), Tone.Green, bold = true); t("  ${a.entry.packageName}", Tone.Dim) }
                    }
                } else columns(names, env.cols, Tone.Green, out)
            }
            path == "$HOME/Desktop" -> columns(env.apps.take(12).map { execName(it.label) + ".desktop" }, env.cols, Tone.Fg, out)
            path == HOME && !long -> out.line {
                t("Applications", Tone.Cyan, bold = true); t("  "); t("Desktop", Tone.Blue, bold = true); t("  ")
                t("Documents", Tone.Blue, bold = true); t("  "); t("readme.txt")
            }
            path in dirs -> {
                val kids = dirs.getValue(path)
                if (long) kids.forEach { k ->
                    val d = isDir(resolve(path, k))
                    out.line { t(if (d) "drwxr-xr-x " else "-rw-r--r-- ", Tone.Dim); t("otter ", Tone.Yellow); t(k, if (d) Tone.Blue else Tone.Fg, bold = d) }
                } else out.line { kids.forEach { k -> t(k + "  ", if (isDir(resolve(path, k))) Tone.Blue else Tone.Fg, bold = isDir(resolve(path, k))) } }
            }
            path in denied -> out.err("ls: cannot open directory '$path': Permission denied (Android app sandbox)")
            fileExists(path, env) -> out.text(path.substringAfterLast('/'))
            else -> out.err("ls: cannot access '$path': No such file or directory")
        }
    }

    private fun fileExists(path: String, env: ShellEnv): Boolean {
        val parent = path.substringBeforeLast('/').ifEmpty { "/" }
        val name = path.substringAfterLast('/')
        return dirs[parent]?.contains(name) == true || (parent in appDirs && env.apps.any { execName(it.label) == name })
    }

    /** Prints a virtual file; false when it doesn't exist. */
    fun cat(path: String, env: ShellEnv, out: ShellOutput): Boolean {
        val h = env.stats()
        val s = h.now
        when (path) {
            "/proc/cpuinfo" -> {
                s.cores.forEach { c ->
                    out.kv("processor", ": ${c.index}", width = 16)
                    out.kv("cpu MHz", ": ${c.curMHz}.000", width = 16)
                    out.kv("cpu max MHz", ": ${c.maxMHz}", width = 16)
                    out.blank()
                }
                out.kv("Hardware", ": ${SystemStats.chipName()}", width = 16)
            }
            "/proc/meminfo" -> {
                out.kv("MemTotal:", "%12d kB".format(s.ramTotal / 1024), width = 16)
                out.kv("MemAvailable:", "%12d kB".format((s.ramTotal - s.ramUsed) / 1024), width = 16)
                out.kv("MemUsed:", "%12d kB".format(s.ramUsed / 1024), width = 16)
            }
            "/proc/uptime" -> out.text("%.2f".format(s.uptimeMs / 1000.0))
            "/proc/loadavg" -> loadAverages(h).let { (a, b, c) -> out.text("%.2f %.2f %.2f 1/${s.cores.size} ${android.os.Process.myPid()}".format(a, b, c)) }
            "/proc/version" -> out.text("Linux version ${kernelVersion()} (android-build) #1 SMP PREEMPT ${Build.SUPPORTED_ABIS.firstOrNull() ?: ""}")
            "/etc/hostname" -> out.text(Shell.HOST)
            "/etc/motd" -> out.text("Welcome to Fluid AI Linux mode. Be kind to otters.", Tone.Accent)
            "/etc/os-release" -> {
                out.text("NAME=\"Fluid Linux mode\"")
                out.text("PRETTY_NAME=\"Fluid AI on Android ${Build.VERSION.RELEASE}\"")
                out.text("ID=fluid")
                out.text("ID_LIKE=android")
                out.text("VERSION_ID=\"${Build.VERSION.SDK_INT}\"")
                out.text("HOME_URL=\"market://details?id=app.fluidai.launcher\"")
            }
            "$HOME/readme.txt" -> {
                out.text("# Fluid AI · Linux mode", Tone.Accent, bold = true)
                out.text("- Swipe left/right to switch workspaces (Desktop · Terminal · Monitor).")
                out.text("- Type an app name to launch it. `ls` lists everything in /usr/bin.")
                out.text("- `theme elementary`, `theme ubuntu`, `theme kali` switch the desktop style; `theme matrix`… recolours it.")
                out.text("- Network tools: ping, dig, myip, curl -I, tlscheck, headers. Crypto: hash, base64, jwt, passgen.")
                out.text("- `termux` and `nethunter` hand off to real Linux environments when installed.")
                out.text("- `exit` returns to the normal home screen.")
            }
            else -> {
                val parent = path.substringBeforeLast('/')
                val app = env.apps.firstOrNull { execName(it.label) == path.substringAfterLast('/') }
                if (parent in appDirs && app != null) {
                    out.err("cat: ${path.substringAfterLast('/')}: binary file (Android package ${app.entry.packageName})")
                } else return false
            }
        }
        return true
    }
}

// ---------------------------------------------------------------- info commands

private val fortunes = listOf(
    "Otters hold hands while they sleep so they don't drift apart. Commit often.",
    "A clean desktop is a sign of a well-indexed drawer.",
    "There are 10 kinds of otters: those who read binary and those who nap.",
    "If it compiles on the first try, check you saved the file.",
    "The river does not hurry, yet everything gets wet.",
    "Real otters use tabs. For their snacks.",
    "Your battery would like a word about that screen brightness.",
    "Uptime is a state of mind.",
)

internal fun infoCommands(): List<Cmd> = listOf(
    Cmd(listOf("neofetch", "fastfetch", "screenfetch"), "neofetch", "system info with an otter", "system") {
        neofetchLines(env.context, env.stats(), env.palette, env.apps.size, env.cols, env.style).forEach { out.lines += it }
    },
    Cmd(listOf("free"), "free [-h]", "memory usage", "system") {
        val s = env.stats().now
        val human = args.any { it.contains('h') }
        fun f(v: Long) = if (human) SystemStats.formatBytes(v) else "${v / 1024}"
        out.line { t("%-6s%11s%11s%11s".format("", "total", "used", "free"), Tone.Dim, bold = true) }
        out.line { t("Mem:  ", Tone.Accent, bold = true); t("%11s%11s%11s".format(f(s.ramTotal), f(s.ramUsed), f(s.ramTotal - s.ramUsed))) }
        out.line { t("Swap: ", Tone.Accent, bold = true); t("%11s%11s%11s".format(f(0), f(0), f(0))) }
        if (s.lowMemory) out.text("warning: Android reports low memory", Tone.Yellow)
    },
    Cmd(listOf("df"), "df [-h]", "disk usage", "system") {
        val s = env.stats().now
        fun f(v: Long) = SystemStats.formatBytes(v)
        out.line { t("%-10s%9s%9s%9s%5s  %s".format("Filesystem", "Size", "Used", "Avail", "Use%", "Mounted on"), Tone.Dim, bold = true) }
        out.line {
            t("%-10s".format("/dev/dm-0"), Tone.Accent)
            t("%9s%9s%9s".format(f(s.storageTotal), f(s.storageUsed), f(s.storageTotal - s.storageUsed)))
            t("%5s".format(pct(s.storage)), if (s.storage > 0.9f) Tone.Red else Tone.Green, bold = true)
            t("  /data")
        }
    },
    Cmd(listOf("uptime"), "uptime", "how long since boot", "system") {
        val h = env.stats()
        val (a, b, c) = loadAverages(h)
        val now = ZonedDateTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss"))
        out.line {
            t(" $now ", Tone.Fg, bold = true); t("up ${SystemStats.formatDuration(h.now.uptimeMs)}, ", Tone.Accent)
            t("1 user, load average: "); t("%.2f, %.2f, %.2f".format(a, b, c), Tone.Yellow)
        }
    },
    Cmd(listOf("acpi", "battery", "upower"), "acpi [-V]", "battery status", "system") {
        val b = env.stats().now.battery
        out.line {
            t("Battery 0: ", Tone.Accent, bold = true)
            t(if (b.full) "Full" else if (b.charging) "Charging" else "Discharging", if (b.charging) Tone.Green else Tone.Yellow)
            t(", ${b.percent}%")
            b.timeToFullMs?.let { t(", ${SystemStats.formatDuration(it)} until charged", Tone.Dim) }
        }
        if (args.any { it.contains('V') || it.contains('v') } || raw.startsWith("battery") || raw.startsWith("upower")) {
            out.kv("adapter", b.plug?.let { "on-line ($it)" } ?: "off-line")
            b.tempC?.let { out.kv("thermal", "%.1f °C".format(it)) }
            b.voltageMv?.let { out.kv("voltage", "%.3f V".format(it / 1000f)) }
            b.currentMa?.let { out.kv("current", "%+d mA".format(it)) }
            out.kv("health", b.health)
            b.technology?.let { out.kv("technology", it) }
            b.cycles?.let { out.kv("cycles", "$it") }
        }
    },
    Cmd(listOf("sensors"), "sensors", "temperatures and clocks", "system") {
        val s = env.stats().now
        out.text("battery-virtual-0", Tone.Yellow, bold = true)
        out.text("Adapter: Virtual device", Tone.Dim)
        out.line { t("temp1:".padEnd(12)); t(s.battery.tempC?.let { "+%.1f°C".format(it) } ?: "N/A", Tone.Red, bold = true); t("  (high = +45.0°C)", Tone.Dim) }
        out.blank()
        out.text("thermal-service", Tone.Yellow, bold = true)
        out.line { t("status:".padEnd(12)); t(s.thermalLabel, if (s.thermalStatus <= 1) Tone.Green else Tone.Red, bold = true) }
        out.line { t("headroom:".padEnd(12)); t(s.thermalHeadroom?.let { "%.0f%% of limit".format(it * 100f) } ?: "N/A") }
        out.blank()
        out.text("cpufreq", Tone.Yellow, bold = true)
        s.cores.forEach { c -> out.line { t("cpu${c.index}:".padEnd(12)); t("%5d MHz".format(c.curMHz), Tone.Accent, bold = true); t("  (${c.minMHz} - ${c.maxMHz})", Tone.Dim) } }
        s.gpuMHz?.let { out.line { t("gpu:".padEnd(12)); t("%5d MHz".format(it), Tone.Magenta, bold = true) } }
    },
    Cmd(listOf("uname"), "uname [-a]", "kernel name", "system") {
        val arch = Build.SUPPORTED_ABIS.firstOrNull()?.let { if (it.startsWith("arm64")) "aarch64" else it } ?: "unknown"
        out.text(
            when {
                args.any { it.contains('a') } -> "Linux ${Shell.HOST} ${kernelVersion()} #1 SMP PREEMPT $arch Android"
                args.any { it.contains('r') } -> kernelVersion()
                args.any { it.contains('m') } -> arch
                else -> "Linux"
            },
        )
    },
    Cmd(listOf("lscpu"), "lscpu", "CPU architecture", "system") {
        val s = env.stats().now
        out.kv("Architecture:", Build.SUPPORTED_ABIS.joinToString(", "), width = 16)
        out.kv("CPU(s):", "${s.cores.size.takeIf { it > 0 } ?: Runtime.getRuntime().availableProcessors()}", width = 16)
        out.kv("Model name:", SystemStats.chipName(), width = 16)
        if (Build.VERSION.SDK_INT >= 31) out.kv("Vendor ID:", Build.SOC_MANUFACTURER, width = 16)
        out.kv("Board:", Build.BOARD, width = 16)
        out.kv("Byte Order:", "Little Endian", width = 16)
        clusters(s).forEach { out.kv("Cluster:", it, width = 16) }
    },
    Cmd(listOf("ps"), "ps [aux]", "processes you're allowed to see", "system") {
        val s = env.stats().now
        val rss = Runtime.getRuntime().let { it.totalMemory() - it.freeMemory() }
        out.line { t("%6s %-8s %5s %8s %s".format("PID", "USER", "%CPU", "RSS", "COMMAND"), Tone.Dim, bold = true) }
        out.line { t("%6d %-8s %5.1f %8s ".format(android.os.Process.myPid(), Shell.USER, s.selfCpu * 100f, SystemStats.formatBytes(rss))); t("fluid-launcher", Tone.Green, bold = true) }
        out.line { t("%6d %-8s %5.1f %8s ".format(android.os.Process.myPid(), Shell.USER, 0f, "-")); t("otsh", Tone.Accent) }
        out.text("(other processes are hidden by the Android sandbox)", Tone.Dim)
    },
    Cmd(listOf("ip", "ifconfig"), "ip a", "network interfaces", "system") {
        val s = env.stats().now
        val ifaces = runCatching { NetworkInterface.getNetworkInterfaces()?.toList().orEmpty() }.getOrDefault(emptyList())
            .filter { runCatching { it.isUp }.getOrDefault(false) }
        if (ifaces.isEmpty()) out.text("no interfaces visible", Tone.Dim)
        ifaces.forEachIndexed { i, nif ->
            out.line { t("${i + 1}: ", Tone.Dim); t(nif.name, Tone.Accent, bold = true); t(": <UP> mtu ${runCatching { nif.mtu }.getOrDefault(0)}", Tone.Dim) }
            nif.interfaceAddresses.forEach { a ->
                val addr = a.address?.hostAddress?.substringBefore('%') ?: return@forEach
                out.line { t("    " + if (addr.contains(':')) "inet6 " else "inet  ", Tone.Dim); t("$addr/${a.networkPrefixLength}", Tone.Fg) }
            }
        }
        out.line { t("rx ", Tone.Green, bold = true); t(SystemStats.formatRate(s.netRxBps)); t("   tx ", Tone.Cyan, bold = true); t(SystemStats.formatRate(s.netTxBps)) }
    },
    Cmd(listOf("date"), "date", "current date and time", "time") {
        out.text(ZonedDateTime.now().format(DateTimeFormatter.ofPattern("EEE MMM d HH:mm:ss zzz yyyy", Locale.getDefault())))
    },
    Cmd(listOf("cal", "calendar"), "cal", "this month's calendar", "time") {
        val today = LocalDate.now()
        val first = today.withDayOfMonth(1)
        val title = "${first.month.getDisplayName(TextStyle.FULL, Locale.getDefault())} ${first.year}"
        out.line { t(" ".repeat(((20 - title.length) / 2).coerceAtLeast(0)) + title, Tone.Accent, bold = true) }
        out.line { t("Su Mo Tu We Th Fr Sa", Tone.Dim, bold = true) }
        val offset = first.dayOfWeek.value % 7
        val days = first.lengthOfMonth()
        var day = 1 - offset
        while (day <= days) {
            out.line {
                for (c in 0 until 7) {
                    val d = day + c
                    val cell = if (d in 1..days) "%2d".format(d) else "  "
                    when {
                        d == today.dayOfMonth -> t(cell, Tone.Accent2, bold = true)
                        c == 0 || c == 6 -> t(cell, Tone.Dim)
                        else -> t(cell)
                    }
                    if (c < 6) t(" ")
                }
            }
            day += 7
        }
    },
    Cmd(listOf("fortune"), "fortune", "words of otter wisdom", "fun") {
        out.text(fortunes[(System.nanoTime() % fortunes.size).toInt().let { if (it < 0) -it else it }], Tone.Yellow)
    },
    Cmd(listOf("ottersay", "cowsay"), "ottersay <text>", "the otter speaks", "fun") {
        val msg = rest.ifBlank { fortunes.random() }
        val width = (env.cols - 6).coerceIn(12, 40)
        val wrapped = msg.chunked(width)
        val w = wrapped.maxOf { it.length }
        out.text(" " + "_".repeat(w + 2), Tone.Fg)
        wrapped.forEachIndexed { i, l ->
            val (a, b) = when {
                wrapped.size == 1 -> "<" to ">"
                i == 0 -> "/" to "\\"
                i == wrapped.lastIndex -> "\\" to "/"
                else -> "|" to "|"
            }
            out.line { t("$a "); t(l.padEnd(w), Tone.Yellow); t(" $b") }
        }
        out.text(" " + "-".repeat(w + 2))
        out.text("     \\", Tone.Fg)
        out.text("      \\", Tone.Fg)
        OtterArt.take(7).forEach { out.lines += listOf(Seg("      ")) + otterLine(it) }
    },
)
