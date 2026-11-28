package kz.nokia.shell.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Реактивная синхронизация беззвучного режима оболочки (`#` и боковые клавиши громкости) с `AudioManager`.
 */
interface RingerModeController {
    val isSilent: StateFlow<Boolean>

    fun isSystemSilent(): Boolean
    fun setSilentMode(silent: Boolean): Boolean
    fun refresh() {}
    fun startMonitoring() {}
    fun stopMonitoring() {}

    object NoOp : RingerModeController {
        private val _isSilent = MutableStateFlow(false)
        override val isSilent: StateFlow<Boolean> = _isSilent.asStateFlow()

        override fun isSystemSilent(): Boolean = _isSilent.value
        override fun setSilentMode(silent: Boolean): Boolean {
            _isSilent.value = silent
            return true
        }
    }
}

class AndroidRingerModeController(context: Context) : RingerModeController {

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(AudioManager::class.java)

    private val _isSilent = MutableStateFlow(readSystemSilent())
    override val isSilent: StateFlow<Boolean> = _isSilent.asStateFlow()

    private var registered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.RINGER_MODE_CHANGED_ACTION) {
                refresh()
            }
        }
    }

    override fun startMonitoring() {
        if (registered) return
        val filter = IntentFilter(AudioManager.RINGER_MODE_CHANGED_ACTION)
        ContextCompat.registerReceiver(
            appContext,
            receiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED
        )
        registered = true
        refresh()
    }

    override fun stopMonitoring() {
        if (!registered) return
        try {
            appContext.unregisterReceiver(receiver)
        } catch (_: IllegalArgumentException) {
            // Already unregistered.
        } finally {
            registered = false
        }
    }

    override fun refresh() {
        _isSilent.value = readSystemSilent()
    }

    override fun isSystemSilent(): Boolean {
        val current = readSystemSilent()
        _isSilent.value = current
        return current
    }

    override fun setSilentMode(silent: Boolean): Boolean {
        val am = audioManager ?: return false
        val targetMode = if (silent) {
            AudioManager.RINGER_MODE_VIBRATE
        } else {
            AudioManager.RINGER_MODE_NORMAL
        }
        return try {
            am.ringerMode = targetMode
            _isSilent.value = readSystemSilent()
            true
        } catch (_: SecurityException) {
            // On Android 15 DND restriction, keep internal shell silent state without crashing.
            false
        } catch (_: RuntimeException) {
            false
        }
    }

    private fun readSystemSilent(): Boolean {
        val mode = audioManager?.ringerMode ?: return false
        return mode == AudioManager.RINGER_MODE_SILENT || mode == AudioManager.RINGER_MODE_VIBRATE
    }
}
