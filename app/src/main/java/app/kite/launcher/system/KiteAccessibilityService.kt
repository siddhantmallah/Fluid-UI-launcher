package app.kite.launcher.system

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent

/**
 * Optional helper. It runs two global actions on request — lock the screen (double-tap) and pull down the
 * notification shade (swipe down) — and, only when you pick a volume panel style, handles the volume keys
 * to show that panel. It looks at no other keys, subscribes to no events and cannot read screen content.
 */
class KiteAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() {
        instance = this
        VolumePanel.onStyleChanged = { android.os.Handler(mainLooper).post { updateKeyFilter() } }
        updateKeyFilter()
    }

    /** Only ask for key events while a custom volume panel is picked. */
    private fun updateKeyFilter() {
        val info = serviceInfo ?: return
        val want = VolumePanel.style != VolumeStyle.System
        val flag = android.accessibilityservice.AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
        val flags = if (want) info.flags or flag else info.flags and flag.inv()
        if (flags != info.flags) {
            info.flags = flags
            serviceInfo = info
        }
        if (!want) VolumePanel.dismiss(immediately = true)
    }

    override fun onKeyEvent(event: android.view.KeyEvent): Boolean = VolumePanel.onKey(this, event)

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        VolumePanel.onStyleChanged = null
        VolumePanel.dismiss(immediately = true)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    companion object {
        @SuppressLint("StaticFieldLeak")
        @Volatile private var instance: KiteAccessibilityService? = null

        fun perform(action: Int): Boolean = instance?.performGlobalAction(action) ?: false

        /** Settings: show the picked volume panel once so you can see it. */
        fun previewVolume(style: VolumeStyle) {
            val service = instance ?: return
            VolumePanel.style = style
            android.os.Handler(service.mainLooper).post { VolumePanel.show(service) }
        }

        fun isEnabled(context: Context): Boolean {
            if (instance != null) return true
            val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                ?: return false
            val me = ComponentName(context, KiteAccessibilityService::class.java)
            return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
        }
    }
}
