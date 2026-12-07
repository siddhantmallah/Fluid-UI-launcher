package app.kite.launcher.ui.settings

import android.text.format.DateFormat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.WorkHistory
import androidx.compose.material.icons.outlined.WorkOff
import androidx.compose.material.icons.outlined.Wifi
import app.kite.launcher.ui.fluid.FluidAlertDialog as AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kite.launcher.data.Keys
import app.kite.launcher.data.ProfileKind
import app.kite.launcher.data.Settings
import app.kite.launcher.kite
import app.kite.launcher.system.WorkHours
import java.text.DateFormatSymbols
import kotlinx.coroutines.launch

/** Work hours: schedule, pause work apps after hours, and Focus at work. */
@Composable
fun WorkHoursSection(settings: Settings) {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    fun <T> put(key: Preferences.Key<T>, value: T) {
        scope.launch { context.kite.prefs.put(key, value) }
    }
    val profiles by context.kite.apps.profiles.collectAsStateWithLifecycle()
    val hasWork = profiles.any { it.kind == ProfileKind.Work }
    val is24 = DateFormat.is24HourFormat(context)
    val now = WorkHours.isNow(settings)
    val atHome = remember(settings.homeNetwork) { app.kite.launcher.system.ContextHomes.isAtHome(context, settings) == true }

    if (!settingsMatch("Work hours", "work profile focus pause schedule home wifi")) return
    Column(Modifier.settingsTile()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.clickable(role = Role.Switch) {
                put(Keys.workPhase, "")
                put(Keys.workHours, !settings.workHours)
            },
        ) {
            ListItem(
                headlineContent = { Text("Work hours") },
                supportingContent = {
                    Text(
                        if (!settings.workHours) {
                            if (hasWork) "Open on your Work apps during work, pause them after" else "Open on work apps and keep distractions away during work"
                        } else {
                            "${WorkHours.format(settings.workStart, is24)} – ${WorkHours.format(settings.workEnd, is24)}" +
                                when {
                                    now && atHome -> " · off at home"
                                    now -> " · on now"
                                    else -> ""
                                }
                        },
                    )
                },
                leadingContent = { IconBadge(Icons.Outlined.WorkHistory, "Work hours") },
                trailingContent = { Switch(checked = settings.workHours, onCheckedChange = null) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            )
        }
        if (!settings.workHours) return@Column

        Row(Modifier.padding(start = 72.dp, end = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TimeChip("Starts", settings.workStart, is24) { put(Keys.workPhase, ""); put(Keys.workStart, it) }
            TimeChip("Ends", settings.workEnd, is24) { put(Keys.workPhase, ""); put(Keys.workEnd, it) }
        }
        val names = DateFormatSymbols.getInstance().weekdays
        Row(
            Modifier.padding(start = 72.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            WorkHours.DayLetters.forEach { (day, letter) ->
                val on = day in settings.workDays
                Surface(
                    shape = CircleShape,
                    color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(36.dp)
                        .semantics {
                            contentDescription = names.getOrElse(day) { letter }
                            selected = on
                        }
                        .clickable(role = Role.Checkbox) {
                            val days = if (on) settings.workDays - day else settings.workDays + day
                            put(Keys.workPhase, "")
                            put(Keys.workDays, days.sorted().joinToString(""))
                        },
                ) {
                    androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
                        Text(letter, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
        if (hasWork) {
            SmallSwitch("Pause work apps after hours", "Resume them when work starts", Icons.Outlined.WorkOff, settings.workAutoPause) {
                put(Keys.workPhase, "")
                put(Keys.workAutoPause, it)
            }
        }
        SmallSwitch("Focus at work", "Hide games, video, shopping and social feeds from the drawer during work", Icons.Outlined.CenterFocusStrong, settings.workFocus) {
            put(Keys.workFocus, it)
        }
        if (settings.workFocus || settings.contextHomes) {
            // Working hours at home aren't work: on this Wi-Fi, focus stays off and the Work home doesn't show.
            val wifiSet = settings.homeNetwork.isNotBlank()
            ListItem(
                headlineContent = { Text(if (wifiSet) "Home Wi-Fi is set" else "Use this Wi-Fi as home") },
                supportingContent = {
                    Text(
                        if (wifiSet) "On it, work hours don't apply. Tap to replace it with the Wi-Fi you're on"
                        else "On your home Wi-Fi, work hours don't apply: nothing is hidden and home stays as it is",
                    )
                },
                leadingContent = { Icon(Icons.Outlined.Wifi, contentDescription = null) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier
                    .padding(start = 40.dp)
                    .clickable {
                        val print = app.kite.launcher.system.ContextHomes.wifiFingerprint(context)
                        if (print == null) {
                            app.kite.launcher.system.SystemActions.toast(context, "Connect to your home Wi-Fi first")
                        } else {
                            put(Keys.homeNetwork, print)
                            app.kite.launcher.system.SystemActions.toast(context, "This Wi-Fi is now home")
                        }
                    },
            )
        }
    }
}

@Composable
private fun TimeChip(label: String, minute: Int, is24: Boolean, onPick: (Int) -> Unit) {
    var picking by remember { mutableStateOf(false) }
    if (picking) TimeDialog(label, minute, is24, onDismiss = { picking = false }) { picking = false; onPick(it) }
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = Modifier.clickable { picking = true },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Icon(Icons.Outlined.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
            Column(Modifier.padding(start = 8.dp)) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(WorkHours.format(minute, is24), style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}

/** Material 3 clock picker, so it matches Settings and follows dark mode (the platform dialog doesn't). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(label: String, minute: Int, is24: Boolean, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val state = rememberTimePickerState(initialHour = minute / 60, initialMinute = minute % 60, is24Hour = is24)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (label == "Starts") "Work starts" else "Work ends") },
        text = { TimePicker(state = state) },
        confirmButton = { TextButton(onClick = { onPick(state.hour * 60 + state.minute) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun SmallSwitch(title: String, subtitle: String, icon: ImageVector, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(subtitle) },
        leadingContent = { Icon(icon, contentDescription = null) },
        trailingContent = { Switch(checked = checked, onCheckedChange = null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier
            .padding(start = 40.dp)
            .clickable(role = Role.Switch) { onChange(!checked) },
    )
}
