package app.kite.launcher.system

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalDate

/**
 * Quiet mode's focus timer. While it runs the phone is on Do Not Disturb (only if you allowed that), and at the end
 * it gives two soft buzzes. It survives the launcher being closed: the end is an alarm, not a running task.
 */
object Focus {
    data class Session(val start: Long, val end: Long) {
        val minutes: Int get() = ((end - start) / 60_000L).toInt()
    }

    private val _session = MutableStateFlow<Session?>(null)
    val session: StateFlow<Session?> = _session.asStateFlow()

    /** Finished focus minutes today. */
    private val _today = MutableStateFlow(0)
    val today: StateFlow<Int> = _today.asStateFlow()

    private fun prefs(context: Context) = context.getSharedPreferences("focus", Context.MODE_PRIVATE)
    private fun day() = LocalDate.now().toEpochDay()

    fun canSilence(context: Context): Boolean =
        context.getSystemService(NotificationManager::class.java)?.isNotificationPolicyAccessGranted == true

    /** Reads the saved state; ends a session whose time has passed. Cheap, call it whenever the home screen shows. */
    fun refresh(context: Context) {
        val p = prefs(context)
        val end = p.getLong("end", 0L)
        if (end in 1..System.currentTimeMillis()) return finish(context, completed = true, buzz = true)
        _session.value = if (end > 0L) Session(p.getLong("start", end), end) else null
        if (end > 0L && armedFor != end) arm(context.applicationContext, end)
        _today.value = if (p.getLong("day", 0L) == day()) p.getInt("minutes", 0) else 0
    }

    fun start(context: Context, minutes: Int) {
        val now = System.currentTimeMillis()
        val end = now + minutes * 60_000L
        prefs(context).edit().putLong("start", now).putLong("end", end).apply()
        silence(context)
        refresh(context)
    }

    private var armedFor = 0L
    private var onTime: AlarmManager.OnAlarmListener? = null

    /**
     * Two alarms for the end. The first is exact and needs no permission, but only works while the launcher's process
     * lives (as the home app it nearly always does). The second survives that, but Android may run it minutes late.
     */
    private fun arm(context: Context, end: Long) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        onTime?.let { am.cancel(it) }
        val listener = AlarmManager.OnAlarmListener { if (prefs(context).getLong("end", 0L) == end) finish(context, completed = true, buzz = true) }
        runCatching { am.setExact(AlarmManager.RTC_WAKEUP, end, "focus", listener, Handler(Looper.getMainLooper())) }
        runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, end, pending(context)) }
        onTime = listener
        armedFor = end
    }

    /** Do Not Disturb for the running session (priority only: alarms and starred contacts still get through). */
    fun silence(context: Context) {
        if (!canSilence(context)) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        // Already silenced by you or a command: leave it alone, now and at the end.
        if (nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL) return
        if (runCatching { nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY) }.isSuccess) {
            prefs(context).edit().putBoolean("silenced", true).apply()
        }
    }

    fun stop(context: Context) = finish(context, completed = false, buzz = false)

    private fun finish(context: Context, completed: Boolean, buzz: Boolean) {
        val p = prefs(context)
        val start = p.getLong("start", 0L)
        val end = p.getLong("end", 0L)
        if (end == 0L) return
        val silenced = p.getBoolean("silenced", false)
        val edit = p.edit().remove("start").remove("end").remove("silenced")
        if (completed) {
            val before = if (p.getLong("day", 0L) == day()) p.getInt("minutes", 0) else 0
            edit.putLong("day", day()).putInt("minutes", before + ((end - start) / 60_000L).toInt())
        }
        edit.apply()
        runCatching {
            val am = context.getSystemService(AlarmManager::class.java)
            am.cancel(pending(context))
            onTime?.let { am.cancel(it) }
        }
        onTime = null
        armedFor = 0L
        val nm = context.getSystemService(NotificationManager::class.java)
        if (silenced && nm != null && nm.isNotificationPolicyAccessGranted && nm.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_PRIORITY) {
            runCatching { nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL) }
        }
        // Found long after the end (the phone was off): no late buzz.
        if (buzz && System.currentTimeMillis() - end < 10 * 60_000L) buzz(context)
        refresh(context)
    }

    private fun pending(context: Context) = PendingIntent.getBroadcast(
        context, 1, Intent(context, EndReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    @Suppress("DEPRECATION")
    private fun buzz(context: Context) {
        val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
        val effect = VibrationEffect.createWaveform(longArrayOf(0, 260, 180, 420), intArrayOf(0, 110, 0, 160), -1)
        runCatching {
            if (Build.VERSION.SDK_INT >= 33) vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
            else vibrator.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
        }
    }

    class EndReceiver : BroadcastReceiver() {
        // Not early: an old alarm for a session you already ended must not finish the new one.
        override fun onReceive(context: Context, intent: Intent) {
            val end = prefs(context).getLong("end", 0L)
            if (end > 0L && System.currentTimeMillis() >= end - 5_000L) finish(context, completed = true, buzz = true)
        }
    }
}
