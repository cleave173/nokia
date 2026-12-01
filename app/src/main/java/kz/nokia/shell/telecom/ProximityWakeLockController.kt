package kz.nokia.shell.telecom

import android.content.Context
import android.os.PowerManager

/**
 * Управляет датчиком приближения (`PROXIMITY_SCREEN_OFF_WAKE_LOCK`) во время разговора
 * и гарантированно освобождает блокировку при громкой связи, завершении или уничтожении UI.
 */
class ProximityWakeLockController(context: Context) {

    private val powerManager = context.applicationContext.getSystemService(PowerManager::class.java)
    private var wakeLock: PowerManager.WakeLock? = null

    fun isWakeLockSupported(): Boolean {
        val pm = powerManager ?: return false
        return try {
            pm.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)
        } catch (_: RuntimeException) {
            false
        }
    }

    fun updateForCall(call: ActiveCallState?) {
        if (shouldHoldProximityWakeLock(call)) {
            acquire()
        } else {
            release()
        }
    }

    fun acquire() {
        val pm = powerManager ?: return
        try {
            if (!pm.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) {
                return
            }
            val lock = wakeLock ?: pm.newWakeLock(
                PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK,
                "kz.nokia.shell:ProximityCallLock"
            ).apply {
                setReferenceCounted(false)
                wakeLock = this
            }
            if (!lock.isHeld) {
                lock.acquire(MAX_HOLD_MS)
            }
        } catch (_: SecurityException) {
            // Ignore wake lock failures if policy restricts it.
        } catch (_: RuntimeException) {
            // Ignore hardware sensor wake lock errors.
        }
    }

    fun release() {
        val lock = wakeLock ?: return
        try {
            if (lock.isHeld) {
                lock.release(PowerManager.RELEASE_FLAG_WAIT_FOR_NO_PROXIMITY)
            }
        } catch (_: RuntimeException) {
            // Safe cleanup if already released.
        }
    }

    private companion object {
        const val MAX_HOLD_MS = 4 * 60 * 60 * 1000L
    }
}
