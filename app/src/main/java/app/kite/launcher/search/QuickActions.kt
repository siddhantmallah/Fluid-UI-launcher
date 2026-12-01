package app.kite.launcher.search

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.FlashlightOff
import androidx.compose.material.icons.outlined.FlashlightOn
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.ui.graphics.vector.ImageVector
import app.kite.launcher.system.SystemActions
import app.kite.launcher.system.Torch

data class QuickAction(
    val title: String,
    val subtitle: String?,
    val icon: ImageVector,
    val run: (Context) -> Unit,
)

/** Tiny "do it now" actions recognised from what you type. */
object QuickActions {
    private val timer = Regex("^(?:set\\s+)?timer\\s+(?:for\\s+)?(\\d{1,4})\\s*(s|sec|secs|seconds?|m|min|mins|minutes?|h|hr|hrs|hours?)?$")
    private val timerSuffix = Regex("^(\\d{1,4})\\s*(s|sec|secs|seconds?|m|min|mins|minutes?|h|hr|hrs|hours?)\\s+timer$")
    private val alarm = Regex("^(?:set\\s+)?alarm\\s+(?:at\\s+|for\\s+)?(\\d{1,2})(?:[:.](\\d{2}))?\\s*(am|pm)?$")
    private val url = Regex("^(https?://)?([\\w-]+\\.)+[a-z]{2,}(/\\S*)?$", RegexOption.IGNORE_CASE)
    private val phone = Regex("^\\+?[\\d\\s()-]{6,}$")
    private val torchWords = listOf("torch", "flashlight", "flash light", "light")
    private val songWords = listOf("song", "identify song", "what song", "whats this song", "what's this song", "shazam", "now playing", "name that song")

    fun forQuery(query: String, torch: Torch): List<QuickAction> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        val actions = mutableListOf<QuickAction>()

        (timer.find(q) ?: timerSuffix.find(q))?.let { m ->
            val amount = m.groupValues[1].toInt()
            val unit = m.groupValues[2]
            val seconds = when {
                unit.startsWith("h") -> amount * 3600
                unit.startsWith("s") -> amount
                else -> amount * 60
            }
            if (seconds in 1..86_400) {
                actions += QuickAction("Start a ${describe(seconds)} timer", "Clock", Icons.Outlined.Timer) {
                    SystemActions.setTimer(it, seconds)
                }
            }
        }

        alarm.find(q)?.let { m ->
            var hour = m.groupValues[1].toInt()
            val minute = m.groupValues[2].ifEmpty { "0" }.toInt()
            when (m.groupValues[3]) {
                "pm" -> if (hour < 12) hour += 12
                "am" -> if (hour == 12) hour = 0
            }
            if (hour in 0..23 && minute in 0..59) {
                val text = "%d:%02d".format(hour, minute)
                actions += QuickAction("Set an alarm for $text", "Clock", Icons.Outlined.Alarm) {
                    SystemActions.setAlarm(it, hour, minute)
                }
            }
        }

        if (torch.available && torchWords.any { it.startsWith(q) || q.startsWith(it) } && q.length >= 3) {
            val on = torch.isOn
            actions += QuickAction(
                if (on) "Turn flashlight off" else "Turn flashlight on",
                null,
                if (on) Icons.Outlined.FlashlightOff else Icons.Outlined.FlashlightOn,
            ) { torch.toggle() }
        }

        if (q.length >= 3 && songWords.any { it.startsWith(q) || q.startsWith(it) }) {
            actions += QuickAction("Identify song playing nearby", "Google song search / Shazam", Icons.Outlined.GraphicEq) {
                SystemActions.identifySong(it)
            }
        }

        val raw = query.trim()
        if (!raw.contains(' ') && url.matches(raw)) {
            actions += QuickAction("Open $raw", "Browser", Icons.AutoMirrored.Outlined.OpenInNew) { SystemActions.openUrl(it, raw) }
        }

        if (phone.matches(raw) && raw.count { it.isDigit() } >= 6) {
            actions += QuickAction("Call $raw", "Phone", Icons.Outlined.Call) { SystemActions.dial(it, raw) }
        }

        return actions
    }

    private fun describe(seconds: Int): String = when {
        seconds % 3600 == 0 -> "${seconds / 3600} hr"
        seconds % 60 == 0 -> "${seconds / 60} min"
        else -> "$seconds sec"
    }
}
