package app.kite.launcher.update

import android.content.Context
import android.os.Build
import android.os.SystemClock
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import app.kite.launcher.BuildConfig
import app.kite.launcher.system.Gms
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.appupdate.testing.FakeAppUpdateManager
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * "Update available" through Google Play's In-App Updates: asks Play whether a newer version is ready for this
 * user (test tracks included), downloads it in the background when you tap, and restarts into it. Play does the
 * installing; the app never downloads or installs anything itself.
 *
 * Debug builds aren't installed by Play, so they use Play's fake update manager with an update always waiting —
 * that's how the prompt can be tried before a release.
 */
object PlayUpdates {
    sealed interface State {
        data object None : State
        data class Available(val versionCode: Int) : State
        data class Downloading(val percent: Int) : State
        data object Ready : State
    }

    private val _state = MutableStateFlow<State>(State.None)
    val state: StateFlow<State> = _state.asStateFlow()

    private var manager: AppUpdateManager? = null
    private var info: AppUpdateInfo? = null
    private var lastCheck = 0L

    private val listener = InstallStateUpdatedListener { s ->
        _state.value = when (s.installStatus()) {
            InstallStatus.PENDING, InstallStatus.DOWNLOADING -> {
                val total = s.totalBytesToDownload()
                State.Downloading(if (total > 0) (s.bytesDownloaded() * 100 / total).toInt() else 0)
            }
            InstallStatus.DOWNLOADED -> State.Ready
            InstallStatus.INSTALLED -> State.None
            // Cancelled or failed: offer it again.
            else -> info?.availableVersionCode()?.let { State.Available(it) } ?: State.None
        }
        fake?.let { simulateDownload(it, s.installStatus()) }
    }

    private val fake get() = manager as? FakeAppUpdateManager

    /** Null when Play's update service can't be reached (no Play Store or Play services, or they're turned off). */
    private fun manager(context: Context): AppUpdateManager? = manager ?: try {
        val app = context.applicationContext
        val m = if (BuildConfig.DEBUG) {
            FakeAppUpdateManager(app).apply { setUpdateAvailable(BuildConfig.VERSION_CODE + 1, AppUpdateType.FLEXIBLE) }
        } else {
            AppUpdateManagerFactory.create(app)
        }
        runCatching { m.registerListener(listener) }
        manager = m
        m
    } catch (t: Throwable) {
        android.util.Log.w("PlayUpdates", "In-app updates unavailable", t)
        null
    }

    /** Only builds Google Play installed can be updated by Play — and only while the Play Store is there and on. */
    private fun fromPlay(context: Context): Boolean {
        if (BuildConfig.DEBUG) return true
        val installer = runCatching {
            if (Build.VERSION.SDK_INT >= 30) context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName
            else @Suppress("DEPRECATION") context.packageManager.getInstallerPackageName(context.packageName)
        }.getOrNull()
        return installer == Gms.PLAY_STORE && Gms.playStore(context)
    }

    /** Ask Play what's waiting. Cheap, but at most every 30 minutes unless [force]d. */
    fun check(context: Context, force: Boolean = false) {
        if (!fromPlay(context)) {
            _state.value = State.None
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (!force && lastCheck != 0L && now - lastCheck < 30 * 60_000L) return
        lastCheck = now
        runCatching {
            val m = manager(context) ?: return
            m.appUpdateInfo
                .addOnSuccessListener { i ->
                    runCatching {
                        info = i
                        _state.value = when {
                            i.installStatus() == InstallStatus.DOWNLOADED -> State.Ready
                            i.installStatus() == InstallStatus.DOWNLOADING -> State.Downloading(0)
                            i.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE && i.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE) ->
                                State.Available(i.availableVersionCode())
                            else -> State.None
                        }
                    }
                }
                // Play missing, disabled, signed out or offline: just no update prompt.
                .addOnFailureListener { e ->
                    android.util.Log.w("PlayUpdates", "Update check failed", e)
                    info = null
                    _state.value = State.None
                }
        }
    }

    /** Shows Play's "Update?" sheet; after you accept, the download runs in the background. */
    fun start(launcher: ActivityResultLauncher<IntentSenderRequest>): Boolean {
        val m = manager ?: return false
        val i = info ?: return false
        val started = runCatching { m.startUpdateFlowForResult(i, launcher, AppUpdateOptions.newBuilder(AppUpdateType.FLEXIBLE).build()) }
            .getOrDefault(false)
        if (started) fake?.let { runCatching { it.userAcceptsUpdate(); it.downloadStarts() } }
        return started
    }

    /** Installs the downloaded update; the launcher restarts into the new version. */
    fun restart() {
        val m = manager ?: return
        runCatching { m.completeUpdate().addOnFailureListener { _state.value = State.None } }
            .onFailure { _state.value = State.None }
        fake?.let { runCatching { it.installCompletes() } }
    }

    // Debug only: walk the fake download along so the chip shows progress, then "Restart to update".
    private var fakeStep = 0
    private fun simulateDownload(f: FakeAppUpdateManager, status: Int) {
        if (status != InstallStatus.DOWNLOADING) return
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            fakeStep++
            if (fakeStep < 5) {
                f.setTotalBytesToDownload(100)
                f.setBytesDownloaded(fakeStep * 20L)
            } else {
                fakeStep = 0
                f.downloadCompletes()
            }
        }, 600)
    }
}
