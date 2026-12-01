package app.kite.launcher.system

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Flashlight toggle for the "torch" quick action and At a Glance. Needs no permission. */
class Torch(context: Context) {
    private val cameras = context.getSystemService(CameraManager::class.java)
    private val cameraId: String? = runCatching {
        cameras.cameraIdList.firstOrNull { id ->
            cameras.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
    }.getOrNull()

    private val _on = MutableStateFlow(false)
    val on: StateFlow<Boolean> = _on.asStateFlow()

    val isOn: Boolean get() = _on.value

    val available: Boolean get() = cameraId != null

    init {
        if (cameraId != null) {
            cameras.registerTorchCallback(object : CameraManager.TorchCallback() {
                override fun onTorchModeChanged(id: String, enabled: Boolean) {
                    if (id == cameraId) _on.value = enabled
                }
            }, Handler(Looper.getMainLooper()))
        }
    }

    fun toggle(): Boolean {
        val id = cameraId ?: return false
        return runCatching { cameras.setTorchMode(id, !isOn) }.isSuccess
    }
}
