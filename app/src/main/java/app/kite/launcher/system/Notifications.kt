package app.kite.launcher.system

import android.annotation.SuppressLint
import android.app.ActivityOptions
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import android.os.UserHandle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import app.kite.launcher.data.AppEntry
import app.kite.launcher.kite
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** One notification that counts towards an app's dot (ongoing ones and group summaries don't). */
data class AppNotification(
    val key: String,
    val packageName: String,
    val user: UserHandle,
    val title: String?,
    val text: String?,
    val postTime: Long,
    val count: Int,
    val clearable: Boolean,
    internal val contentIntent: PendingIntent?,
) {
    @SuppressLint("NewApi")
    fun open(context: Context) {
        val pending = contentIntent ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= 34) {
                @Suppress("DEPRECATION")
                val options = ActivityOptions.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                    .toBundle()
                pending.send(context, 0, null, null, null, null, options)
            } else {
                pending.send()
            }
        }
    }
}

/** Live notification state for dots, counts and the long-press preview. Kept in memory only. */
class NotificationCenter {
    private val _byApp = MutableStateFlow<Map<String, List<AppNotification>>>(emptyMap())
    val byApp: StateFlow<Map<String, List<AppNotification>>> = _byApp.asStateFlow()

    fun keyOf(packageName: String, user: UserHandle) = "$packageName#${user.hashCode()}"

    fun forApp(entry: AppEntry): List<AppNotification> = _byApp.value[keyOf(entry.packageName, entry.user)].orEmpty()

    internal fun replaceAll(list: List<AppNotification>) {
        _byApp.value = list.sortedByDescending { it.postTime }.groupBy { keyOf(it.packageName, it.user) }
    }

    fun dismiss(notification: AppNotification) {
        KiteNotificationListener.dismiss(notification.key)
    }
}

/**
 * Android only shares media sessions and notification counts with notification listeners.
 * Kite uses this for Now Playing and notification dots. It never stores or sends notifications anywhere.
 */
class KiteNotificationListener : NotificationListenerService() {
    override fun onListenerConnected() {
        instance = this
        applicationContext.kite.media.start()
        refresh()
    }

    override fun onListenerDisconnected() {
        if (instance === this) instance = null
        applicationContext.kite.notifications.replaceAll(emptyList())
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?, rankingMap: RankingMap?) = refresh()

    override fun onNotificationRemoved(sbn: StatusBarNotification?, rankingMap: RankingMap?) = refresh()

    override fun onNotificationRankingUpdate(rankingMap: RankingMap?) = refresh()

    private fun refresh() {
        val active = runCatching { activeNotifications }.getOrNull() ?: return
        val ranking = runCatching { currentRanking }.getOrNull()
        val scratch = Ranking()
        val list = active.mapNotNull { sbn ->
            val n = sbn.notification
            if (sbn.packageName == packageName) return@mapNotNull null
            if (n.flags and Notification.FLAG_ONGOING_EVENT != 0) return@mapNotNull null
            if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return@mapNotNull null
            // Respect the app's "show notification dot" channel setting, like the system launcher.
            if (ranking != null && ranking.getRanking(sbn.key, scratch) && !scratch.canShowBadge()) return@mapNotNull null
            val extras = n.extras
            AppNotification(
                key = sbn.key,
                packageName = sbn.packageName,
                user = sbn.user,
                title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
                text = (extras?.getCharSequence(Notification.EXTRA_TEXT) ?: extras?.getCharSequence(Notification.EXTRA_BIG_TEXT))?.toString(),
                postTime = sbn.postTime,
                count = n.number.takeIf { it > 0 } ?: 1,
                clearable = sbn.isClearable,
                contentIntent = n.contentIntent,
            )
        }
        applicationContext.kite.notifications.replaceAll(list)
    }

    companion object {
        @SuppressLint("StaticFieldLeak")
        @Volatile private var instance: KiteNotificationListener? = null

        fun dismiss(key: String) {
            runCatching { instance?.cancelNotification(key) }
        }
    }
}
