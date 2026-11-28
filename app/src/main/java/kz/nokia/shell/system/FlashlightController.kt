package kz.nokia.shell.system

import android.content.Context
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Управление фонариком (вспышкой задней камеры) с взаимной безопасностью для CameraX.
 */
interface FlashlightController {
    val isOn: StateFlow<Boolean>
    val isAvailable: StateFlow<Boolean>

    fun toggle(): Boolean
    fun setEnabled(enabled: Boolean): Boolean
    fun turnOffForCamera()
    fun release() {}

    object NoOp : FlashlightController {
        private val _isOn = MutableStateFlow(false)
        private val _isAvailable = MutableStateFlow(true)
        override val isOn: StateFlow<Boolean> = _isOn.asStateFlow()
        override val isAvailable: StateFlow<Boolean> = _isAvailable.asStateFlow()

        override fun toggle(): Boolean {
            _isOn.value = !_isOn.value
            return _isOn.value
        }

        override fun setEnabled(enabled: Boolean): Boolean {
            _isOn.value = enabled
            return enabled
        }

        override fun turnOffForCamera() {
            _isOn.value = false
        }
    }
}

class AndroidFlashlightController(context: Context) : FlashlightController {

    private val appContext = context.applicationContext
    private val cameraManager = appContext.getSystemService(CameraManager::class.java)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var flashCameraId: String? = resolveFlashCameraId()

    private val _isOn = MutableStateFlow(false)
    override val isOn: StateFlow<Boolean> = _isOn.asStateFlow()

    private val _isAvailable = MutableStateFlow(flashCameraId != null)
    override val isAvailable: StateFlow<Boolean> = _isAvailable.asStateFlow()

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (cameraId == flashCameraId) {
                _isOn.value = enabled
            }
        }

        override fun onTorchModeUnavailable(cameraId: String) {
            if (cameraId == flashCameraId) {
                _isOn.value = false
            }
        }
    }

    init {
        try {
            cameraManager?.registerTorchCallback(torchCallback, mainHandler)
        } catch (_: RuntimeException) {
            // Safe fallback on devices without camera service.
        }
    }

    override fun toggle(): Boolean = setEnabled(!_isOn.value)

    override fun setEnabled(enabled: Boolean): Boolean {
        val cm = cameraManager ?: return false
        val camId = flashCameraId ?: resolveFlashCameraId().also { flashCameraId = it }
        _isAvailable.value = camId != null
        if (camId == null) {
            _isOn.value = false
            return false
        }
        return try {
            cm.setTorchMode(camId, enabled)
            _isOn.value = enabled
            enabled
        } catch (_: CameraAccessException) {
            _isOn.value = false
            false
        } catch (_: SecurityException) {
            _isOn.value = false
            false
        } catch (_: IllegalArgumentException) {
            _isOn.value = false
            false
        }
    }

    override fun turnOffForCamera() {
        if (_isOn.value) {
            setEnabled(false)
        }
    }

    override fun release() {
        try {
            cameraManager?.unregisterTorchCallback(torchCallback)
        } catch (_: RuntimeException) {
            // Ignore cleanup failure.
        }
    }

    private fun resolveFlashCameraId(): String? {
        val cm = cameraManager ?: return null
        return try {
            var fallbackId: String? = null
            for (id in cm.cameraIdList) {
                val chars = cm.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                if (!hasFlash) continue
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                if (facing == CameraCharacteristics.LENS_FACING_BACK) {
                    return id
                }
                if (fallbackId == null) {
                    fallbackId = id
                }
            }
            fallbackId
        } catch (_: CameraAccessException) {
            null
        } catch (_: RuntimeException) {
            null
        }
    }
}
