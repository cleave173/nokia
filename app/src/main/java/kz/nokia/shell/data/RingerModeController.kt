package kz.nokia.shell.data

import android.content.Context
import android.media.AudioManager

/**
 * Синхронизация беззвучного режима оболочки (`#`) с системным `AudioManager`.
 */
interface RingerModeController {
    fun isSystemSilent(): Boolean
    fun setSilentMode(silent: Boolean): Boolean

    object NoOp : RingerModeController {
        override fun isSystemSilent(): Boolean = false
        override fun setSilentMode(silent: Boolean): Boolean = true
    }
}

class AndroidRingerModeController(context: Context) : RingerModeController {

    private val audioManager = context.applicationContext.getSystemService(AudioManager::class.java)

    override fun isSystemSilent(): Boolean {
        val mode = audioManager?.ringerMode ?: return false
        return mode == AudioManager.RINGER_MODE_SILENT || mode == AudioManager.RINGER_MODE_VIBRATE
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
            true
        } catch (_: SecurityException) {
            // On Android 15 DND restriction, keep internal shell silent state without crashing.
            false
        } catch (_: RuntimeException) {
            false
        }
    }
}
