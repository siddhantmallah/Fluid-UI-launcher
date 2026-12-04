package app.kite.launcher.system

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.TrafficStats
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.Process
import android.os.StatFs
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

/** One CPU core: its clock now, its range, and how busy it was over the last sample (null when the phone hides idle time). */
data class CoreReading(val index: Int, val curMHz: Int, val minMHz: Int, val maxMHz: Int, val busy: Float?) {
    /** 0..1: real busy time when known, otherwise how far up its clock range the core is running. */
    val load: Float
        get() = busy ?: if (maxMHz > minMHz) ((curMHz - minMHz).toFloat() / (maxMHz - minMHz)).coerceIn(0f, 1f) else 0f
}

/** Battery as Android reports it. Current is in mA, positive while charging. */
data class BatteryReading(
    val percent: Int = 0,
    val charging: Boolean = false,
    val full: Boolean = false,
    /** "AC", "USB", "Wireless", "Dock" or null when unplugged. */
    val plug: String? = null,
    val tempC: Float? = null,
    val voltageMv: Int? = null,
    val currentMa: Int? = null,
    /** Android's own estimate of time to 100 % (null when unknown or not charging). */
    val timeToFullMs: Long? = null,
    val health: String = "Unknown",
    val technology: String? = null,
    val cycles: Int? = null,
)

/** A point-in-time reading of the whole phone. Everything optional is null when this phone doesn't expose it to apps. */
data class SystemSnapshot(
    val time: Long = 0L,
    /** 0..1 overall CPU load. */
    val cpu: Float = 0f,
    /** True when [cpu] comes from real idle time; false when it is estimated from clock speeds. */
    val cpuMeasured: Boolean = false,
    val cores: List<CoreReading> = emptyList(),
    val gpu: Float? = null,
    val gpuMHz: Int? = null,
    val gpuName: String? = null,
    val ramUsed: Long = 0L,
    val ramTotal: Long = 1L,
    val lowMemory: Boolean = false,
    val storageUsed: Long = 0L,
    val storageTotal: Long = 1L,
    val battery: BatteryReading = BatteryReading(),
    /** PowerManager.THERMAL_STATUS_* (0 = none … 6 = shutdown). */
    val thermalStatus: Int = 0,
    /** 0..1+ how close to throttling (1 = at the limit); null on older phones. */
    val thermalHeadroom: Float? = null,
    val uptimeMs: Long = 0L,
    val netRxBps: Long = 0L,
    val netTxBps: Long = 0L,
    /** Fluid AI's own share of one CPU, 0..1. */
    val selfCpu: Float = 0f,
) {
    val ram: Float get() = (ramUsed.toFloat() / ramTotal.coerceAtLeast(1)).coerceIn(0f, 1f)
    val storage: Float get() = (storageUsed.toFloat() / storageTotal.coerceAtLeast(1)).coerceIn(0f, 1f)
    val thermalLabel: String
        get() = when (thermalStatus) {
            0 -> "Cool"
            1 -> "Light"
            2 -> "Moderate"
            3 -> "Severe"
            4 -> "Critical"
            5 -> "Emergency"
            else -> "Shutdown"
        }

    /** 0..100 overall health: low when hot, memory-starved, nearly full or the battery is low. */
    val healthScore: Int
        get() {
            var s = 100f
            s -= cpu * 18f
            s -= (gpu ?: 0f) * 8f
            s -= ((ram - 0.6f).coerceAtLeast(0f) / 0.4f) * 18f
            s -= ((storage - 0.8f).coerceAtLeast(0f) / 0.2f) * 14f
            s -= thermalStatus.coerceAtMost(4) * 8f
            s -= ((battery.tempC ?: 30f) - 38f).coerceAtLeast(0f) * 2f
            if (!battery.charging) s -= ((20 - battery.percent).coerceAtLeast(0)) * 0.8f
            if (lowMemory) s -= 10f
            return s.toInt().coerceIn(0, 100)
        }
}

/** The last [SystemStats.HISTORY] samples, oldest first, for sparklines and graphs. */
data class SystemHistory(
    val now: SystemSnapshot = SystemSnapshot(),
    val cpu: List<Float> = emptyList(),
    val gpu: List<Float> = emptyList(),
    val ram: List<Float> = emptyList(),
    val tempC: List<Float> = emptyList(),
    val netRx: List<Long> = emptyList(),
    val netTx: List<Long> = emptyList(),
    /** Per-core load history: cores[i] is the history of core i. */
    val cores: List<List<Float>> = emptyList(),
) {
    val ready: Boolean get() = now.time != 0L
}

/**
 * Live phone health for the System health widget, the charging glow and Linux mode.
 * Sampling runs only while something on screen collects [history] (stops 3 s after the last one leaves),
 * reads only what Android lets ordinary apps read, and never leaves the phone.
 */
object SystemStats {
    const val HISTORY = 90
    private const val INTERVAL_MS = 1000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile private var shared: StateFlow<SystemHistory>? = null
    @Volatile private var batteryFlow: StateFlow<BatteryReading>? = null

    fun history(context: Context): StateFlow<SystemHistory> = shared ?: synchronized(this) {
        shared ?: sampler(context.applicationContext)
            .flowOn(Dispatchers.IO)
            .stateIn(scope, SharingStarted.WhileSubscribed(3000), SystemHistory())
            .also { shared = it }
    }

    /** Battery only (cheap: Android pushes changes), for the charging glow. */
    fun battery(context: Context): StateFlow<BatteryReading> = batteryFlow ?: synchronized(this) {
        val app = context.applicationContext
        batteryFlow ?: callbackFlow {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(c: Context, intent: Intent) {
                    trySend(readBattery(app, intent))
                }
            }
            val sticky = app.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            sticky?.let { trySend(readBattery(app, it)) }
            // Android's time-to-full estimate changes without a broadcast; refresh it while charging. Unplugged,
            // the broadcast covers everything shown, and a re-read would only change the current draw and
            // recompose the buddy and the charging glow every 30 s for nothing.
            val ticker = launch {
                while (true) {
                    delay(30_000)
                    val now = app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: continue
                    val reading = readBattery(app, now)
                    if (reading.charging) trySend(reading)
                }
            }
            awaitClose {
                ticker.cancel()
                runCatching { app.unregisterReceiver(receiver) }
            }
        }.stateIn(scope, SharingStarted.WhileSubscribed(3000), BatteryReading()).also { batteryFlow = it }
    }

    private fun sampler(context: Context) = flow {
        val cpuCount = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        var prevIdle = LongArray(cpuCount) { -1L }
        var prevProc: LongArray? = null
        var prevWall = SystemClock.elapsedRealtimeNanos()
        var prevSelf = Process.getElapsedCpuTime()
        var prevRx = TrafficStats.getTotalRxBytes()
        var prevTx = TrafficStats.getTotalTxBytes()
        var gpuPrev: Pair<Long, Long>? = null
        var headroom: Float? = null
        var tick = 0
        var hist = SystemHistory()
        val am = context.getSystemService(ActivityManager::class.java)
        val pm = context.getSystemService(PowerManager::class.java)
        val gpuName = readGpuName()
        while (true) {
            val wall = SystemClock.elapsedRealtimeNanos()
            val wallUs = ((wall - prevWall) / 1000L).coerceAtLeast(1L)

            // CPU: /proc/stat when allowed (older Android), else per-core idle time, else clock speeds.
            var measured = false
            var overall: Float? = null
            val proc = readProcStat()
            if (proc != null && prevProc != null) {
                val busy = (proc[0] - prevProc[0]).toFloat()
                val total = (proc[1] - prevProc[1]).toFloat()
                if (total > 0) {
                    overall = (busy / total).coerceIn(0f, 1f)
                    measured = true
                }
            }
            prevProc = proc
            val idleNow = LongArray(cpuCount) { readIdleUs(it) }
            val cores = (0 until cpuCount).map { i ->
                val cur = readInt("/sys/devices/system/cpu/cpu$i/cpufreq/scaling_cur_freq")
                val min = readInt("/sys/devices/system/cpu/cpu$i/cpufreq/cpuinfo_min_freq")
                val max = readInt("/sys/devices/system/cpu/cpu$i/cpufreq/cpuinfo_max_freq")
                val online = cur != null
                // cpuidle times only advance when a core wakes, so a core asleep the whole second shows no idle
                // time and would read 100 % busy. When the counter didn't move, judge by the clock instead.
                val idleDelta = idleNow[i] - prevIdle[i]
                val busy = if (idleNow[i] >= 0 && prevIdle[i] >= 0 && idleDelta > 0) {
                    (1f - idleDelta.toFloat() / wallUs).coerceIn(0f, 1f)
                } else if (!online) 0f else null
                CoreReading(i, (cur ?: 0) / 1000, (min ?: 0) / 1000, (max ?: 0) / 1000, busy)
            }
            prevIdle = idleNow
            if (overall == null) {
                if (cores.count { it.busy != null } * 2 >= cores.size && cores.isNotEmpty()) measured = true
                // Weight big cores more: they do most of the work.
                val weights = cores.map { it.maxMHz.coerceAtLeast(1).toFloat() }
                val sum = weights.sum().coerceAtLeast(1f)
                overall = cores.indices.sumOf { (cores[it].load * weights[it]).toDouble() }.toFloat() / sum
            }

            // GPU (Adreno / Mali) — many phones hide it; then it stays null.
            var gpu: Float? = readGpuPercent()
            val busyTotal = readGpuBusyPair()
            if (gpu == null && busyTotal != null) {
                val p = gpuPrev
                gpu = when {
                    busyTotal.second > 0 && p == null -> busyTotal.first.toFloat() / busyTotal.second
                    p != null && busyTotal.second - p.second > 0 -> (busyTotal.first - p.first).toFloat() / (busyTotal.second - p.second)
                    busyTotal.second > 0 -> busyTotal.first.toFloat() / busyTotal.second
                    else -> null
                }?.coerceIn(0f, 1f)
            }
            gpuPrev = busyTotal

            val mem = ActivityManager.MemoryInfo().also { runCatching { am?.getMemoryInfo(it) } }
            val stat = runCatching { StatFs(Environment.getDataDirectory().path) }.getOrNull()
            val storageTotal = stat?.totalBytes ?: 1L
            val storageUsed = storageTotal - (stat?.availableBytes ?: 0L)

            val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                ?.let { readBattery(context, it) } ?: BatteryReading()

            val thermal = if (Build.VERSION.SDK_INT >= 29) runCatching { pm?.currentThermalStatus ?: 0 }.getOrDefault(0) else 0
            // getThermalHeadroom is rate-limited by Android; every 5 s is plenty.
            if (Build.VERSION.SDK_INT >= 30 && tick % 5 == 0) {
                headroom = runCatching { pm?.getThermalHeadroom(10) }.getOrNull()?.takeIf { !it.isNaN() } ?: headroom
            }

            val self = Process.getElapsedCpuTime()
            val selfCpu = ((self - prevSelf) * 1000f / wallUs).coerceIn(0f, 1f)
            prevSelf = self
            val rx = TrafficStats.getTotalRxBytes()
            val tx = TrafficStats.getTotalTxBytes()
            val secs = wallUs / 1_000_000f
            val rxBps = if (rx >= 0 && prevRx >= 0) ((rx - prevRx) / secs).toLong().coerceAtLeast(0) else 0L
            val txBps = if (tx >= 0 && prevTx >= 0) ((tx - prevTx) / secs).toLong().coerceAtLeast(0) else 0L
            prevRx = rx
            prevTx = tx
            prevWall = wall

            val snap = SystemSnapshot(
                time = System.currentTimeMillis(),
                cpu = overall ?: 0f,
                cpuMeasured = measured,
                cores = cores,
                gpu = gpu,
                gpuMHz = readGpuMHz(),
                gpuName = gpuName,
                ramUsed = mem.totalMem - mem.availMem,
                ramTotal = mem.totalMem.coerceAtLeast(1),
                lowMemory = mem.lowMemory,
                storageUsed = storageUsed,
                storageTotal = storageTotal,
                battery = battery,
                thermalStatus = thermal,
                thermalHeadroom = headroom,
                uptimeMs = SystemClock.elapsedRealtime(),
                netRxBps = rxBps,
                netTxBps = txBps,
                selfCpu = selfCpu,
            )
            fun <T> List<T>.push(v: T) = (this + v).takeLast(HISTORY)
            hist = SystemHistory(
                now = snap,
                cpu = hist.cpu.push(snap.cpu),
                gpu = if (snap.gpu != null) hist.gpu.push(snap.gpu) else hist.gpu,
                ram = hist.ram.push(snap.ram),
                tempC = snap.battery.tempC?.let { hist.tempC.push(it) } ?: hist.tempC,
                netRx = hist.netRx.push(rxBps),
                netTx = hist.netTx.push(txBps),
                cores = cores.indices.map { i -> hist.cores.getOrElse(i) { emptyList() }.push(cores[i].load) },
            )
            emit(hist)
            tick++
            delay(INTERVAL_MS)
        }
    }

    fun readBattery(context: Context, intent: Intent): BatteryReading {
        val bm = context.getSystemService(BatteryManager::class.java)
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || (plugged != 0 && status == BatteryManager.BATTERY_STATUS_FULL)
        val plug = when (plugged) {
            BatteryManager.BATTERY_PLUGGED_AC -> "AC"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
            8 -> "Dock" // BATTERY_PLUGGED_DOCK (API 33)
            else -> null
        }
        val temp = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE).takeIf { it != Int.MIN_VALUE }?.div(10f)
        val volt = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1).takeIf { it > 0 }
        // CURRENT_NOW is µA on most phones (mA on a few); sign conventions differ, so trust the charging state.
        val rawCurrent = runCatching { bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) }.getOrNull()
            ?.takeIf { it != Int.MIN_VALUE && it != 0 }
        val currentMa = rawCurrent?.let { raw ->
            val ma = if (kotlin.math.abs(raw) > 20_000) raw / 1000 else raw
            if (charging) kotlin.math.abs(ma) else -kotlin.math.abs(ma)
        }
        val left = if (charging && Build.VERSION.SDK_INT >= 28) {
            runCatching { bm?.computeChargeTimeRemaining() }.getOrNull()?.takeIf { it > 0 }
        } else null
        val health = when (intent.getIntExtra(BatteryManager.EXTRA_HEALTH, 0)) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheating"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over voltage"
            BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
            BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "Failure"
            else -> "Unknown"
        }
        val cycles = if (Build.VERSION.SDK_INT >= 34) intent.getIntExtra(BatteryManager.EXTRA_CYCLE_COUNT, -1).takeIf { it >= 0 } else null
        return BatteryReading(
            percent = if (level >= 0) (level * 100 / scale) else 0,
            charging = charging,
            full = status == BatteryManager.BATTERY_STATUS_FULL,
            plug = plug,
            tempC = temp,
            voltageMv = volt,
            currentMa = currentMa,
            timeToFullMs = left,
            health = health,
            technology = intent.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY),
            cycles = cycles,
        )
    }

    // ---- /proc and /sys readers: every read is optional, SELinux blocks many of them on newer phones ----

    private fun readText(path: String): String? = runCatching { File(path).readText().trim() }.getOrNull()?.takeIf { it.isNotEmpty() }

    private fun readInt(path: String): Int? = readText(path)?.toIntOrNull()

    /** [busy, total] jiffies from the first line of /proc/stat, or null when Android blocks it (8.0+). */
    private fun readProcStat(): LongArray? {
        val line = runCatching { File("/proc/stat").bufferedReader().use { it.readLine() } }.getOrNull() ?: return null
        val parts = line.split(Regex("\\s+")).drop(1).mapNotNull { it.toLongOrNull() }
        if (parts.size < 4) return null
        val idle = parts[3] + (parts.getOrNull(4) ?: 0L)
        val total = parts.sum()
        return longArrayOf(total - idle, total)
    }

    /** Total time core [i] spent idle, in µs (sum of its cpuidle states), or -1 when hidden. */
    private fun readIdleUs(i: Int): Long {
        val dir = File("/sys/devices/system/cpu/cpu$i/cpuidle")
        val states = runCatching { dir.listFiles { f -> f.name.startsWith("state") } }.getOrNull() ?: return -1L
        if (states.isEmpty()) return -1L
        var sum = 0L
        for (s in states) {
            val t = runCatching { File(s, "time").readText().trim().toLong() }.getOrNull() ?: return -1L
            sum += t
        }
        return sum
    }

    private val gpuPercentPaths = listOf(
        "/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage", // Adreno: "37 %"
        "/sys/kernel/gpu/gpu_busy", // Samsung (Mali / Xclipse): "37" or "37 %"
        "/sys/devices/platform/gpu/utilization",
        "/sys/class/misc/mali0/device/utilization",
    )

    private fun readGpuPercent(): Float? {
        for (p in gpuPercentPaths) {
            val t = readText(p) ?: continue
            val n = t.filter { it.isDigit() || it == '.' }.toFloatOrNull() ?: continue
            return (n / 100f).coerceIn(0f, 1f)
        }
        return null
    }

    /** Adreno "busy total" counters. */
    private fun readGpuBusyPair(): Pair<Long, Long>? {
        val t = readText("/sys/class/kgsl/kgsl-3d0/gpubusy") ?: return null
        val n = t.split(Regex("\\s+")).mapNotNull { it.toLongOrNull() }
        return if (n.size >= 2) n[0] to n[1] else null
    }

    private fun readGpuMHz(): Int? {
        readText("/sys/class/kgsl/kgsl-3d0/gpuclk")?.toLongOrNull()?.let { return (it / 1_000_000).toInt() }
        readText("/sys/class/kgsl/kgsl-3d0/devfreq/cur_freq")?.toLongOrNull()?.let { return (it / 1_000_000).toInt() }
        readText("/sys/kernel/gpu/gpu_clock")?.toLongOrNull()?.let { return if (it > 100_000) (it / 1000).toInt() else it.toInt() }
        return null
    }

    private fun readGpuName(): String? =
        readText("/sys/class/kgsl/kgsl-3d0/gpu_model")
            ?: readText("/sys/kernel/gpu/gpu_model")
            ?: if (Build.VERSION.SDK_INT >= 31) Build.SOC_MODEL.takeIf { it.isNotBlank() && it != Build.UNKNOWN } else null

    /** "Snapdragon …" / SoC model for neofetch-style readouts. */
    fun chipName(): String = if (Build.VERSION.SDK_INT >= 31) {
        listOf(Build.SOC_MANUFACTURER, Build.SOC_MODEL).filter { it.isNotBlank() && it != Build.UNKNOWN }.joinToString(" ").ifBlank { Build.HARDWARE }
    } else Build.HARDWARE

    fun formatBytes(bytes: Long): String {
        val b = bytes.toDouble()
        return when {
            b >= 1e12 -> "%.1f TB".format(b / 1e12)
            b >= 1e9 -> "%.1f GB".format(b / 1e9)
            b >= 1e6 -> "%.1f MB".format(b / 1e6)
            b >= 1e3 -> "%.0f KB".format(b / 1e3)
            else -> "${bytes} B"
        }
    }

    fun formatRate(bps: Long): String = formatBytes(bps) + "/s"

    fun formatDuration(ms: Long): String {
        val totalMin = (ms / 60_000L).coerceAtLeast(0)
        val d = totalMin / (60 * 24)
        val h = (totalMin / 60) % 24
        val m = totalMin % 60
        return when {
            d > 0 -> "${d}d ${h}h"
            h > 0 -> "${h}h ${m}m"
            else -> "${m}m"
        }
    }
}
