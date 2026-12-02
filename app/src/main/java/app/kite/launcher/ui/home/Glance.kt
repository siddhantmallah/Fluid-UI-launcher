package app.kite.launcher.ui.home

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.text.format.DateFormat
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.BatteryAlert
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Dehaze
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.DoNotDisturbOn
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material.icons.outlined.FlashlightOn
import androidx.compose.material.icons.outlined.Grain
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.outlined.WorkHistory
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.NightsStay
import androidx.compose.material.icons.outlined.Umbrella
import androidx.compose.material.icons.outlined.WbCloudy
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import app.kite.launcher.ui.fluid.FluidEnter
import app.kite.launcher.ui.fluid.LocalFluid
import app.kite.launcher.ui.fluid.liquidGlass
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kite.launcher.data.Settings
import app.kite.launcher.glance.Agenda
import app.kite.launcher.glance.AgendaEvent
import app.kite.launcher.glance.Travel
import app.kite.launcher.glance.Trip
import app.kite.launcher.glance.Weather
import app.kite.launcher.glance.WeatherRepository
import app.kite.launcher.glance.weatherLabel
import app.kite.launcher.kite
import app.kite.launcher.system.SystemActions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import kotlin.math.min

data class BatteryState(val level: Int, val charging: Boolean)

private data class GlanceChip(val icon: ImageVector, val text: String, val onClick: (() -> Unit)? = null)

private enum class Headline { Event, Music, Commute, Date }

/**
 * Context-aware "At a Glance", modelled on Pixel's: the first line shows whatever matters most right now —
 * an upcoming meeting, the music that's playing, your commute, or else the date and weather — and the
 * second line adds the useful extras (when to leave, rain soon, flashlight on, alarm, Do Not Disturb, charging).
 */
@Composable
fun GlanceWidget(settings: Settings, color: Color, shadow: Shadow?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val kite = context.kite
    val now by rememberMinuteTicker()
    val fiveMinuteSlot = now / (5 * 60_000L)
    val battery by rememberBattery()
    val nextAlarm by rememberNextAlarm()
    val doNotDisturb by rememberDoNotDisturb()
    val torchOn by kite.torch.on.collectAsStateWithLifecycle()
    val media by kite.media.state.collectAsStateWithLifecycle()
    val weather by rememberWeatherState(settings.weather)
    val headphones by rememberHeadphones()
    val workNow = app.kite.launcher.system.WorkHours.isNow(settings)

    val event by produceState<AgendaEvent?>(null, settings.calendarEvents, now / 60_000) {
        value = if (settings.calendarEvents) withContext(Dispatchers.IO) { Agenda.next(context, now) } else null
    }
    // A meeting counts from 90 minutes before it starts until it ends.
    val soon = event?.takeIf { it.begin - now <= 90 * 60_000L }
    val eventTrip by produceState<Trip?>(null, soon?.id, soon?.location, settings.travelTimes, settings.trafficKey, fiveMinuteSlot) {
        val place = soon?.location
        value = if (settings.travelTimes && place != null) Travel.trip(context, place, settings.trafficKey)?.takeIf { it.minutes > 0 } else null
    }
    val commute = commuteFor(settings, now)
    val commuteTrip by produceState<Trip?>(null, commute, settings.trafficKey, fiveMinuteSlot) {
        value = commute?.let { Travel.trip(context, it.second, settings.trafficKey) }?.takeIf { it.minutes > 0 }
    }
    val music = media?.takeIf { settings.nowPlaying }
    val update by app.kite.launcher.update.PlayUpdates.state.collectAsStateWithLifecycle()
    val updateFlow = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult(),
    ) { }

    val locale = LocalConfiguration.current.locales[0]
    val is24h = DateFormat.is24HourFormat(context)
    val dateFormat = remember(locale) { SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "EEEMMMd"), locale) }
    val timeFormat = remember(locale, is24h) { SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, if (is24h) "Hm" else "hma"), locale) }
    val noRipple = remember { MutableInteractionSource() }
    fun Modifier.tap(action: () -> Unit) = clickable(noRipple, null, onClick = action)

    val live = rememberLiveTime()
    val headlineStyle = TextStyle(fontSize = 27.sp, lineHeight = 32.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.3).sp, color = color, shadow = shadow)
    val detailStyle = TextStyle(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium, color = color, shadow = shadow)

    val headline = when {
        soon != null -> Headline.Event
        music?.playing == true -> Headline.Music
        commuteTrip != null -> Headline.Commute
        else -> Headline.Date
    }

    // Second-line extras, most important first.
    val chips = buildList {
        if (soon != null && soon.joinUrl != null && soon.begin - now <= 10 * 60_000L) {
            // Meeting about to start (or running) with a video link: one tap joins it.
            add(GlanceChip(Icons.Outlined.Videocam, if (soon.begin <= now) "Join now" else "Join") { soon.join(context) })
        }
        if (soon != null) {
            val text = if (soon.begin <= now) "Now · until ${timeFormat.format(Date(soon.end))}"
            else "In ${((soon.begin - now) / 60_000L).coerceAtLeast(1)} min" + (soon.location?.let { " · $it" } ?: "")
            add(GlanceChip(Icons.Outlined.Event, text) { soon.open(context) })
            eventTrip?.let { trip ->
                val leaveAt = soon.begin - trip.minutes * 60_000L
                val leave = if (leaveAt <= now) "Leave now" else "Leave by ${timeFormat.format(Date(leaveAt))}"
                add(GlanceChip(Icons.Outlined.DirectionsCar, "$leave · ${tripText(trip)}") { Travel.openDirections(context, trip.dest) })
            }
        }
        // A newer version on Google Play: one tap downloads it in the background, a second restarts into it.
        when (val u = update) {
            is app.kite.launcher.update.PlayUpdates.State.Available ->
                add(GlanceChip(Icons.Outlined.SystemUpdate, "Update available") { app.kite.launcher.update.PlayUpdates.start(updateFlow) })
            is app.kite.launcher.update.PlayUpdates.State.Downloading ->
                add(GlanceChip(Icons.Outlined.SystemUpdate, "Updating · ${u.percent}%"))
            app.kite.launcher.update.PlayUpdates.State.Ready ->
                add(GlanceChip(Icons.Outlined.SystemUpdate, "Restart to update") { app.kite.launcher.update.PlayUpdates.restart() })
            app.kite.launcher.update.PlayUpdates.State.None -> Unit
        }
        if (headline == Headline.Commute) {
            commuteTrip?.delayMinutes?.let { delay ->
                add(GlanceChip(Icons.Outlined.DirectionsCar, if (delay >= 2) "+$delay min traffic" else "Light traffic") { Travel.openDirections(context, commuteTrip!!.dest) })
            }
        }
        // Headphones just went in and nothing is playing: offer to pick up the music.
        if (headphones && music?.playing != true) {
            add(
                GlanceChip(Icons.Outlined.Headphones, if (music != null) "Resume ${music.title}" else "Headphones in · Music") {
                    if (music != null) kite.media.playPause() else SystemActions.openMusic(context)
                },
            )
        }
        if (workNow) {
            add(GlanceChip(Icons.Outlined.WorkHistory, "Work · until ${timeFormat.format(Date(workEndsAt(settings, now)))}"))
        }
        if (music != null && headline != Headline.Music && music.playing) {
            add(GlanceChip(Icons.Outlined.MusicNote, music.title) { kite.media.open(context) })
        }
        val w = weather
        if (w != null && headline != Headline.Date) add(GlanceChip(weatherIcon(w), "${w.temperature}${w.unit}") { openWeather(context, settings) })
        if (w?.rainAt != null && w.rainAt - now < 3 * 3_600_000L) {
            val text = if (w.rainAt <= now) "Rain likely soon" else "Rain likely at ${timeFormat.format(Date(w.rainAt))}"
            add(GlanceChip(Icons.Outlined.Umbrella, text) { openWeather(context, settings) })
        }
        if (torchOn) add(GlanceChip(Icons.Outlined.FlashlightOn, "Flashlight on · tap to turn off") { kite.torch.toggle() })
        val alarm = nextAlarm
        if (alarm != null && alarm - now in 0..12 * 3_600_000L) {
            // Late evening: how much sleep you'd get if you went to bed now.
            val hour = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY)
            val sleep = if (hour >= 21 || hour < 3) {
                val mins = (alarm - now) / 60_000L
                " · ${mins / 60}h ${mins % 60}m sleep"
            } else {
                ""
            }
            add(GlanceChip(Icons.Outlined.Alarm, timeFormat.format(Date(alarm)) + sleep) { SystemActions.openClock(context) })
        }
        if (doNotDisturb) add(GlanceChip(Icons.Outlined.DoNotDisturbOn, "Do Not Disturb"))
        val b = battery
        if (b != null && (b.charging || b.level <= 20)) {
            when {
                b.charging && b.level >= 100 -> add(GlanceChip(Icons.Outlined.BatteryChargingFull, "Charged"))
                b.charging -> add(GlanceChip(Icons.Outlined.BatteryChargingFull, "Charging · ${b.level}%"))
                // Low and not charging: one tap to Battery Saver.
                else -> add(GlanceChip(Icons.Outlined.BatteryAlert, "${b.level}% · Battery saver") { SystemActions.openBatterySaver(context) })
            }
        }
    }.take(if (headline == Headline.Music) 2 else 3)

    val fluid = LocalFluid.current
    // Bold type straight on the wallpaper (no boxes) — the chips below carry the glass.
    val pill = Modifier
    Column(modifier.fillMaxSize().padding(horizontal = if (fluid) 8.dp else 16.dp), verticalArrangement = Arrangement.Center) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (fluid) 8.dp else 0.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically, modifier = pill) {
            when (headline) {
                Headline.Event -> {
                    // The ring fills as the meeting gets closer.
                    val untilStart = (soon!!.begin - now).coerceAtLeast(0)
                    CountdownRing(1f - untilStart / (90 * 60_000f), color, Modifier.size(24.dp))
                    Text(
                        soon.title,
                        style = headlineStyle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 10.dp).tap { soon.open(context) },
                    )
                }
                Headline.Music -> Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.tap { kite.media.open(context) }) {
                    val art = music!!.art
                    if (art != null) {
                        Image(art, contentDescription = null, modifier = Modifier.size(26.dp).clip(RoundedCornerShape(6.dp)))
                    } else {
                        Icon(Icons.Outlined.MusicNote, contentDescription = null, tint = color, modifier = Modifier.size(24.dp))
                    }
                    Text(music.title, style = headlineStyle, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 10.dp).weight(1f, fill = false))
                    EqualizerBars(live, music.playing, color, Modifier.padding(start = 10.dp).size(18.dp, 16.dp))
                }
                Headline.Commute -> {
                    val trip = commuteTrip!!
                    Icon(Icons.Outlined.DirectionsCar, contentDescription = null, tint = color, modifier = Modifier.size(24.dp))
                    Text(
                        "${trip.minutes} min to ${commute!!.first}",
                        style = headlineStyle,
                        maxLines = 1,
                        modifier = Modifier.padding(start = 8.dp).tap { Travel.openDirections(context, trip.dest) },
                    )
                }
                Headline.Date -> {
                    Text(dateFormat.format(Date(now)), style = headlineStyle, maxLines = 1, modifier = Modifier.tap { SystemActions.openCalendar(context) })
                    weather?.let { w -> WeatherInline(w, live, headlineStyle, color, Modifier.padding(start = 14.dp).tap { openWeather(context, settings) }) }
                }
            }
          }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(top = if (fluid) 8.dp else 2.dp),
        ) {
            if (headline == Headline.Music && music != null) {
                Text(music.artist ?: appLabel(context, music.packageName), style = detailStyle, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                MediaButton(if (music.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (music.playing) "Pause" else "Play", color) { kite.media.playPause() }
                MediaButton(Icons.Rounded.SkipNext, "Next track", color) { kite.media.next() }
            }
            chips.forEachIndexed { index, chip ->
                key(chip.text) {
                    FluidEnter(index + 2) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = (if (fluid) Modifier.liquidGlass(CircleShape, fill = 0.14f, rim = 0.45f).padding(horizontal = 10.dp, vertical = 5.dp) else Modifier)
                                .then(if (chip.onClick != null) Modifier.tap(chip.onClick) else Modifier),
                        ) {
                            Icon(chip.icon, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
                            Text(chip.text, style = detailStyle, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 4.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaButton(icon: ImageVector, label: String, color: Color, onClick: () -> Unit) {
    Icon(
        icon,
        contentDescription = label,
        tint = color,
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .padding(3.dp),
    )
}

private fun tripText(trip: Trip): String {
    val delay = trip.delayMinutes
    return when {
        delay != null && delay >= 2 -> "${trip.minutes} min (+$delay traffic)"
        else -> "${trip.minutes} min drive"
    }
}

/** Weekday mornings → work, weekday evenings → home (when those addresses are set). */
private fun commuteFor(s: Settings, now: Long): Pair<String, String>? {
    if (!s.travelTimes) return null
    val cal = Calendar.getInstance().apply { timeInMillis = now }
    val day = cal.get(Calendar.DAY_OF_WEEK)
    if (day == Calendar.SATURDAY || day == Calendar.SUNDAY) return null
    val hour = cal.get(Calendar.HOUR_OF_DAY)
    return when {
        hour in 6..10 && s.workAddress.isNotBlank() -> "work" to s.workAddress
        hour in 16..20 && s.homeAddress.isNotBlank() -> "home" to s.homeAddress
        else -> null
    }
}

private fun appLabel(context: Context, pkg: String): String = runCatching {
    context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(pkg, 0)).toString()
}.getOrDefault("")

private fun openWeather(context: Context, settings: Settings) {
    SystemActions.webSearch(context, "weather", settings.webEngine)
}

@Composable
private fun WeatherInline(weather: Weather, live: LiveTime, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier) {
        // Animated: rays turn, clouds drift, rain falls — for a few seconds each time you come home.
        WeatherGlyph(weather.code, weather.isDay, live, color, Modifier.size(with(LocalDensity.current) { style.fontSize.toDp() * 1.25f }))
        Text(" ${weather.temperature}°", style = style)
    }
}

private fun weatherIcon(w: Weather): ImageVector = when (w.code) {
    0, 1 -> if (w.isDay) Icons.Outlined.WbSunny else Icons.Outlined.NightsStay
    2 -> Icons.Outlined.WbCloudy
    3 -> Icons.Outlined.Cloud
    45, 48 -> Icons.Outlined.Dehaze
    in 51..57 -> Icons.Outlined.Grain
    in 61..67, in 80..82 -> Icons.Outlined.Umbrella
    in 71..77, 85, 86 -> Icons.Outlined.AcUnit
    in 95..99 -> Icons.Outlined.FlashOn
    else -> Icons.Outlined.Cloud
}

@Composable
internal fun rememberWeatherState(enabled: Boolean): State<Weather?> {
    val context = LocalContext.current
    val state = remember { mutableStateOf(if (enabled) WeatherRepository.cached() else null) }
    val scope = rememberCoroutineScope()
    LifecycleResumeEffect(enabled) {
        val job = if (enabled) {
            scope.launch { state.value = WeatherRepository.refresh(context.applicationContext) }
        } else {
            state.value = null
            null
        }
        onPauseOrDispose { job?.cancel() }
    }
    return state
}

/** Big, resizable clock. Stacks hours over minutes when it's taller than it is wide. */
@Composable
fun ClockWidget(color: Color, shadow: Shadow?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val now by rememberMinuteTicker()
    val locale = LocalConfiguration.current.locales[0]
    val is24h = DateFormat.is24HourFormat(context)
    val hourFormat = remember(locale, is24h) { SimpleDateFormat(if (is24h) "HH" else "h", locale) }
    val minuteFormat = remember(locale) { SimpleDateFormat("mm", locale) }
    val noRipple = remember { MutableInteractionSource() }

    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .clickable(noRipple, null) { SystemActions.openClock(context) }
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        val hours = hourFormat.format(Date(now))
        val minutes = minuteFormat.format(Date(now))
        val stacked = maxWidth < maxHeight * 1.15f
        val text = if (stacked) "$hours\n$minutes" else "$hours:$minutes"
        val lines = if (stacked) 2 else 1
        val chars = if (stacked) 2 else text.length
        val byHeight = maxHeight.value / lines * 0.82f
        val byWidth = maxWidth.value / (chars * 0.58f)
        val size = min(byHeight, byWidth).coerceAtLeast(12f)
        Text(
            text,
            style = TextStyle(
                fontSize = size.sp,
                lineHeight = (size * 0.98f).sp,
                fontWeight = FontWeight.Light,
                letterSpacing = (-size * 0.03f).sp,
                color = color,
                shadow = shadow,
            ),
        )
    }
}

// ---- system state as Compose state ------------------------------------------------------------

@Composable
private fun rememberReceiver(actions: List<String>, onReceive: (Intent?) -> Unit) {
    val context = LocalContext.current
    DisposableEffect(context, actions) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) = onReceive(intent)
        }
        val filter = IntentFilter().apply { actions.forEach(::addAction) }
        val sticky = ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onReceive(sticky)
        onDispose { context.unregisterReceiver(receiver) }
    }
}

@Composable
fun rememberMinuteTicker(): State<Long> {
    val state = remember { mutableLongStateOf(System.currentTimeMillis()) }
    rememberReceiver(listOf(Intent.ACTION_TIME_TICK, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED)) {
        state.longValue = System.currentTimeMillis()
    }
    LifecycleResumeEffect(Unit) {
        state.longValue = System.currentTimeMillis()
        onPauseOrDispose { }
    }
    return state
}

@Composable
private fun rememberBattery(): State<BatteryState?> {
    val state = remember { mutableStateOf<BatteryState?>(null) }
    rememberReceiver(listOf(Intent.ACTION_BATTERY_CHANGED)) { intent ->
        if (intent == null) return@rememberReceiver
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        if (level >= 0) state.value = BatteryState(level * 100 / scale, charging)
    }
    return state
}

/** True while wired, USB or Bluetooth headphones are the audio output. */
@Composable
private fun rememberHeadphones(): State<Boolean> {
    val context = LocalContext.current
    val state = remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        val audio = context.getSystemService(android.media.AudioManager::class.java)
        val types = setOf(
            android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET,
            android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            android.media.AudioDeviceInfo.TYPE_USB_HEADSET,
        ) + (if (android.os.Build.VERSION.SDK_INT >= 31) setOf(android.media.AudioDeviceInfo.TYPE_BLE_HEADSET) else emptySet())
        fun check() {
            state.value = audio?.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS)?.any { it.type in types } == true
        }
        val callback = object : android.media.AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out android.media.AudioDeviceInfo>?) = check()
            override fun onAudioDevicesRemoved(removed: Array<out android.media.AudioDeviceInfo>?) = check()
        }
        check()
        audio?.registerAudioDeviceCallback(callback, null)
        onDispose { audio?.unregisterAudioDeviceCallback(callback) }
    }
    return state
}

/** When today's work hours end (the next end time from now). */
private fun workEndsAt(s: Settings, now: Long): Long {
    val c = Calendar.getInstance().apply {
        timeInMillis = now
        set(Calendar.HOUR_OF_DAY, s.workEnd / 60)
        set(Calendar.MINUTE, s.workEnd % 60)
        set(Calendar.SECOND, 0)
    }
    if (c.timeInMillis <= now) c.add(Calendar.DAY_OF_YEAR, 1)
    return c.timeInMillis
}

@Composable
private fun rememberNextAlarm(): State<Long?> {
    val context = LocalContext.current
    val state = remember { mutableStateOf<Long?>(null) }
    rememberReceiver(listOf(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED)) {
        state.value = context.getSystemService(AlarmManager::class.java)?.nextAlarmClock?.triggerTime
    }
    return state
}

@Composable
private fun rememberDoNotDisturb(): State<Boolean> {
    val context = LocalContext.current
    val state = remember { mutableStateOf(false) }
    rememberReceiver(listOf(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED)) {
        val filter = context.getSystemService(NotificationManager::class.java)?.currentInterruptionFilter
        state.value = filter != null && filter != NotificationManager.INTERRUPTION_FILTER_ALL && filter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
    }
    return state
}
