package app.kite.launcher.system

import android.app.Activity
import android.app.Application
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.UserHandle
import android.os.UserManager
import androidx.core.content.ContextCompat
import app.kite.launcher.data.AppEntry
import app.kite.launcher.data.Prefs
import java.lang.ref.WeakReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * App lock: locked apps ask for your fingerprint, face or screen lock PIN before Fluid AI opens them (from home, the
 * dock, the drawer, folders, search and app shortcuts). Once unlocked, an app stays open to you until the screen
 * turns off.
 *
 * Locks are kept per app and profile as "package#userSerial", so every activity and shortcut of the app is covered.
 * Android only lets the phone's own lock screen guard apps everywhere; notifications and Recents can still open a
 * locked app, which Settings says plainly.
 */
object AppLock {
    const val REQUEST_UNLOCK = 0x4B2
    private const val TAG = "AppLock"

    private val _locked = MutableStateFlow<Set<String>>(emptySet())
    val locked: StateFlow<Set<String>> = _locked.asStateFlow()

    /** Unlocked since the screen last turned off. */
    private val unlocked = mutableSetOf<String>()
    private var current: WeakReference<Activity>? = null
    private var pending: ((Boolean) -> Unit)? = null
    private var userManager: UserManager? = null
    private var keyguard: KeyguardManager? = null

    fun start(app: Application, prefs: Prefs) {
        userManager = app.getSystemService(UserManager::class.java)
        keyguard = app.getSystemService(KeyguardManager::class.java)
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).launch {
            prefs.userData.map { it.locked }.distinctUntilChanged().collect { _locked.value = it }
        }
        ContextCompat.registerReceiver(
            app,
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) = relock()
            },
            IntentFilter(Intent.ACTION_SCREEN_OFF),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        // The prompt needs an activity; remember whichever of ours is showing.
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) { current = WeakReference(activity) }
            override fun onActivityDestroyed(activity: Activity) { if (current?.get() === activity) current = null }
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityStarted(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
        })
    }

    fun keyFor(entry: AppEntry): String = "${entry.packageName}#${entry.key.substringAfterLast('#')}"

    fun keyFor(packageName: String, user: UserHandle): String =
        "$packageName#${userManager?.getSerialNumberForUser(user) ?: 0L}"

    fun keyFor(packageName: String, userSerial: Long): String = "$packageName#$userSerial"

    fun isLocked(key: String): Boolean = key in _locked.value

    fun isLocked(packageName: String, user: UserHandle): Boolean = _locked.value.isNotEmpty() && isLocked(keyFor(packageName, user))

    /** App lock needs a screen lock (PIN, pattern, password) to fall back on. */
    fun canLock(context: Context): Boolean =
        context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true

    fun relock() = unlocked.clear()

    /** Runs [open] now if [key] isn't locked (or was unlocked since the screen went off), otherwise after you unlock. */
    fun open(key: String, label: String, open: () -> Unit) {
        if (key !in _locked.value || key in unlocked) {
            open()
            return
        }
        val activity = current?.get()?.takeUnless { it.isFinishing || it.isDestroyed }
        if (activity == null) {
            android.util.Log.w(TAG, "No activity to show the unlock prompt for $key")
            return
        }
        authenticate(activity, "Unlock $label") { ok ->
            if (ok) {
                unlocked += key
                open()
            }
        }
    }

    /** Asks for your fingerprint, face or PIN in whichever Fluid AI screen is showing (used to remove a lock). */
    fun confirm(title: String, onResult: (Boolean) -> Unit) {
        val activity = current?.get()?.takeUnless { it.isFinishing || it.isDestroyed } ?: return onResult(false)
        authenticate(activity, title, onResult)
    }

    /**
     * Shows the system unlock sheet: fingerprint or face, with your PIN, pattern or password as the fallback. With no
     * screen lock set there is nothing to check against, so it lets you through.
     */
    fun authenticate(activity: Activity, title: String, onResult: (Boolean) -> Unit) {
        if (!canLock(activity)) {
            onResult(true)
            return
        }
        if (Build.VERSION.SDK_INT >= 29) {
            val builder = BiometricPrompt.Builder(activity)
                .setTitle(title)
                .setSubtitle("Fluid AI app lock")
                .setConfirmationRequired(false)
            if (Build.VERSION.SDK_INT >= 30) {
                builder.setAllowedAuthenticators(
                    BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL,
                )
            } else {
                @Suppress("DEPRECATION")
                builder.setDeviceCredentialAllowed(true)
            }
            var done = false
            fun finish(ok: Boolean) {
                if (done) return
                done = true
                onResult(ok)
            }
            runCatching {
                builder.build().authenticate(
                    CancellationSignal(),
                    activity.mainExecutor,
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) = finish(true)
                        override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                            android.util.Log.i(TAG, "Unlock prompt closed: $errorCode $errString")
                            finish(false)
                        }
                        // onAuthenticationFailed = one wrong finger; the sheet stays up for another try.
                    },
                )
            }.onFailure {
                android.util.Log.w(TAG, "Unlock prompt failed", it)
                finish(false)
            }
        } else {
            // Android 8 – 9: the lock screen's own "confirm your PIN" screen.
            @Suppress("DEPRECATION")
            val intent = keyguard?.createConfirmDeviceCredentialIntent(title, "Fluid AI app lock")
            if (intent == null) {
                onResult(true)
                return
            }
            pending = onResult
            runCatching { activity.startActivityForResult(intent, REQUEST_UNLOCK) }.onFailure {
                pending = null
                onResult(false)
            }
        }
    }

    /** Activities forward results here (only used on Android 8 – 9). */
    fun onActivityResult(requestCode: Int, resultCode: Int): Boolean {
        if (requestCode != REQUEST_UNLOCK) return false
        val callback = pending
        pending = null
        callback?.invoke(resultCode == Activity.RESULT_OK)
        return true
    }
}
