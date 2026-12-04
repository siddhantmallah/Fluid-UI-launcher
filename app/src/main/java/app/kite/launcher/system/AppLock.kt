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
 *
 * With no screen lock on the phone there is nothing to check "it's you" against, so app lock is paused rather than
 * pretending: locked apps open, with a note saying so (once per screen-on), Settings shows it as paused, and no new
 * app can be locked until a screen lock is set. Blocking instead would protect nothing, since a lock can't be checked
 * when it's removed either, and it would only shut you out of your own apps.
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
    private var appContext: Context? = null

    /** Told (on the main thread) whenever what's locked or unlocked changes, so locked widgets can cover up. */
    private val listeners = java.util.concurrent.CopyOnWriteArraySet<() -> Unit>()

    fun addListener(listener: () -> Unit) { listeners += listener }

    fun removeListener(listener: () -> Unit) { listeners -= listener }

    private fun changed() = listeners.forEach { it() }

    fun start(app: Application, prefs: Prefs) {
        appContext = app
        userManager = app.getSystemService(UserManager::class.java)
        keyguard = app.getSystemService(KeyguardManager::class.java)
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).launch {
            prefs.userData.map { it.locked }.distinctUntilChanged().collect {
                _locked.value = it
                changed()
            }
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

    /** Locked and not unlocked since the screen last turned off: opening it now would ask first. */
    fun needsUnlock(key: String): Boolean = key in _locked.value && key !in unlocked

    /** App lock needs a screen lock (PIN, pattern, password) to fall back on. */
    fun canLock(context: Context): Boolean =
        context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true

    fun relock() {
        unlocked.clear()
        changed()
    }

    /** Runs [open] now if [key] isn't locked (or was unlocked since the screen went off), otherwise after you unlock. */
    fun open(key: String, label: String, open: () -> Unit) {
        if (key !in _locked.value || key in unlocked) {
            open()
            return
        }
        val ctx = appContext
        if (ctx != null && !canLock(ctx)) {
            // Paused (no screen lock): say so instead of quietly waving the app through, then let it open.
            unlocked += key
            changed()
            android.widget.Toast.makeText(ctx, "App lock is paused — set a screen lock to guard $label", android.widget.Toast.LENGTH_LONG).show()
            open()
            return
        }
        val activity = current?.get()?.takeUnless { it.isFinishing || it.isDestroyed }
        if (activity == null) {
            android.util.Log.w(TAG, "No activity to show the unlock prompt")
            return
        }
        authenticate(activity, "Unlock $label") { ok ->
            if (ok) {
                unlocked += key
                changed()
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
     * screen lock set there is nothing to check against, so it lets you through (app lock is paused then, see above).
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
