package app.kite.launcher.search

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.AirplanemodeActive
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.BatteryStd
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.BrightnessMedium
import androidx.compose.material.icons.outlined.DeveloperMode
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Nfc
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Settings as SettingsIcon
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Wallpaper
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.ui.graphics.vector.ImageVector
import app.kite.launcher.system.SystemActions

data class SettingShortcut(
    val title: String,
    val keywords: String,
    val icon: ImageVector,
    private val intents: () -> List<Intent>,
) {
    fun open(context: Context) {
        if (intents().none { SystemActions.start(context, it) }) {
            SystemActions.start(context, Intent(Settings.ACTION_SETTINGS))
        }
    }
}

/** Jump straight to a system settings page: type "wifi", "battery", "dark", "developer"… */
object SettingsShortcuts {
    private fun of(action: String) = listOf(Intent(action))

    val all = listOf(
        SettingShortcut("Wi-Fi", "wifi wireless network internet", Icons.Outlined.Wifi) {
            if (Build.VERSION.SDK_INT >= 29) listOf(Intent(Settings.Panel.ACTION_WIFI), Intent(Settings.ACTION_WIFI_SETTINGS))
            else of(Settings.ACTION_WIFI_SETTINGS)
        },
        SettingShortcut("Internet", "mobile data network sim cellular hotspot", Icons.Outlined.Public) {
            if (Build.VERSION.SDK_INT >= 29) listOf(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY), Intent(Settings.ACTION_WIRELESS_SETTINGS))
            else of(Settings.ACTION_WIRELESS_SETTINGS)
        },
        SettingShortcut("Bluetooth", "bt pair headphones earbuds", Icons.Outlined.Bluetooth) { of(Settings.ACTION_BLUETOOTH_SETTINGS) },
        SettingShortcut("Display", "brightness screen dark theme mode font size", Icons.Outlined.BrightnessMedium) { of(Settings.ACTION_DISPLAY_SETTINGS) },
        SettingShortcut("Sound & vibration", "volume ringtone vibrate silent dnd", Icons.AutoMirrored.Outlined.VolumeUp) {
            if (Build.VERSION.SDK_INT >= 29) listOf(Intent(Settings.Panel.ACTION_VOLUME), Intent(Settings.ACTION_SOUND_SETTINGS))
            else of(Settings.ACTION_SOUND_SETTINGS)
        },
        SettingShortcut("Battery", "power saver usage charge", Icons.Outlined.BatteryStd) {
            listOf(Intent(Intent.ACTION_POWER_USAGE_SUMMARY), Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))
        },
        SettingShortcut("Apps", "applications manage installed", Icons.Outlined.Apps) { of(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS) },
        SettingShortcut("Notifications", "alerts do not disturb", Icons.Outlined.Notifications) {
            listOf(Intent("android.settings.NOTIFICATION_SETTINGS"), Intent(Settings.ACTION_SETTINGS))
        },
        SettingShortcut("Storage", "space files memory clean", Icons.Outlined.Storage) { of(Settings.ACTION_INTERNAL_STORAGE_SETTINGS) },
        SettingShortcut("Location", "gps", Icons.Outlined.LocationOn) { of(Settings.ACTION_LOCATION_SOURCE_SETTINGS) },
        SettingShortcut("Security", "lock screen password pin fingerprint face unlock", Icons.Outlined.Security) { of(Settings.ACTION_SECURITY_SETTINGS) },
        SettingShortcut("Privacy", "permissions", Icons.Outlined.PrivacyTip) { of(Settings.ACTION_PRIVACY_SETTINGS) },
        SettingShortcut("Accessibility", "a11y talkback magnification", Icons.Outlined.AccessibilityNew) { of(Settings.ACTION_ACCESSIBILITY_SETTINGS) },
        SettingShortcut("Date & time", "clock timezone", Icons.Outlined.Schedule) { of(Settings.ACTION_DATE_SETTINGS) },
        SettingShortcut("Languages", "language keyboard input locale", Icons.Outlined.Language) { of(Settings.ACTION_LOCALE_SETTINGS) },
        SettingShortcut("Airplane mode", "flight", Icons.Outlined.AirplanemodeActive) { of(Settings.ACTION_AIRPLANE_MODE_SETTINGS) },
        SettingShortcut("NFC", "tap pay contactless", Icons.Outlined.Nfc) { of(Settings.ACTION_NFC_SETTINGS) },
        SettingShortcut("Default apps", "home launcher browser", Icons.Outlined.Home) { of(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS) },
        SettingShortcut("Developer options", "usb debugging adb", Icons.Outlined.DeveloperMode) { of(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS) },
        SettingShortcut("Wallpaper", "background style", Icons.Outlined.Wallpaper) { listOf(Intent(Intent.ACTION_SET_WALLPAPER)) },
        SettingShortcut("Settings", "system preferences", Icons.Outlined.SettingsIcon) { of(Settings.ACTION_SETTINGS) },
    )

    fun search(query: String): List<SettingShortcut> {
        val q = Matcher.normalize(query)
        if (q.length < 2) return emptyList()
        return all.mapNotNull { s ->
            val title = Matcher.score(Matcher.normalize(s.title), q)
            val keyword = if (s.keywords.split(' ').any { it.startsWith(q) }) 50 else 0
            val score = maxOf(title, keyword)
            if (score > 0) s to score else null
        }.sortedByDescending { it.second }.take(3).map { it.first }
    }
}
