package kz.nokia.shell.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt

enum class VolumeChannel {
    RING,
    CALL
}

data class VolumeState(
    val ringLevel: Int = 5,
    val ringMax: Int = 7,
    val callLevel: Int = 5,
    val callMax: Int = 7,
    val isRingSilent: Boolean = false
)

/**
 * Преобразует уровень громкости [level] из [max] в количество заполненных делений из [totalSegments].
 */
fun volumeSegmentsFor(level: Int, max: Int, totalSegments: Int = 7): Int {
    if (totalSegments <= 0 || max <= 0 || level <= 0) return 0
    if (level >= max) return totalSegments
    return ((level.toFloat() / max.toFloat()) * totalSegments)
        .roundToInt()
        .coerceIn(1, totalSegments)
}

/**
 * Контроллер системной громкости звонка (`STREAM_RING`) и разговора (`STREAM_VOICE_CALL`).
 */
interface VolumeController {
    val state: StateFlow<VolumeState>

    fun startMonitoring() {}
    fun stopMonitoring() {}
    fun refresh() {}
    fun adjust(channel: VolumeChannel, delta: Int, showSystemUi: Boolean = false) {}

    object NoOp : VolumeController {
        private val _state = MutableStateFlow(VolumeState())
        override val state: StateFlow<VolumeState> = _state.asStateFlow()
    }
}

class AndroidVolumeController(context: Context) : VolumeController {

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(AudioManager::class.java)

    private val _state = MutableStateFlow(readVolumeState())
    override val state: StateFlow<VolumeState> = _state.asStateFlow()

    private var registered = false

    private val volumeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            if (action == VOLUME_CHANGED_ACTION || action == AudioManager.RINGER_MODE_CHANGED_ACTION) {
                refresh()
            }
        }
    }

    override fun startMonitoring() {
        if (registered) return
        val filter = IntentFilter().apply {
            addAction(VOLUME_CHANGED_ACTION)
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
        }
        ContextCompat.registerReceiver(
            appContext,
            volumeReceiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED
        )
        registered = true
        refresh()
    }

    override fun stopMonitoring() {
        if (!registered) return
        try {
            appContext.unregisterReceiver(volumeReceiver)
        } catch (_: IllegalArgumentException) {
            // Already unregistered.
        } finally {
            registered = false
        }
    }

    override fun refresh() {
        _state.value = readVolumeState()
    }

    override fun adjust(channel: VolumeChannel, delta: Int, showSystemUi: Boolean) {
        val am = audioManager ?: return
        if (delta == 0) {
            refresh()
            return
        }

        val flags = if (showSystemUi) {
            AudioManager.FLAG_PLAY_SOUND or AudioManager.FLAG_SHOW_UI
        } else {
            AudioManager.FLAG_PLAY_SOUND
        }

        when (channel) {
            VolumeChannel.RING -> adjustRingVolume(am, delta, flags)
            VolumeChannel.CALL -> adjustCallVolume(am, delta, flags)
        }
        refresh()
    }

    private fun adjustRingVolume(am: AudioManager, delta: Int, flags: Int) {
        if (delta > 0) {
            try {
                if (am.ringerMode != AudioManager.RINGER_MODE_NORMAL) {
                    am.ringerMode = AudioManager.RINGER_MODE_NORMAL
                }
            } catch (_: SecurityException) {
                // DND restriction on some Android builds.
            } catch (_: RuntimeException) {
                // Ignore audio policy runtime failures.
            }
            try {
                am.adjustStreamVolume(AudioManager.STREAM_RING, AudioManager.ADJUST_RAISE, flags)
            } catch (_: SecurityException) {
                // Ignore DND block.
            } catch (_: RuntimeException) {
                // Ignore audio runtime failure.
            }
            return
        }

        try {
            am.adjustStreamVolume(AudioManager.STREAM_RING, AudioManager.ADJUST_LOWER, flags)
        } catch (_: SecurityException) {
            // Reducing STREAM_RING to 0 triggers DND transition on Android 14/15; keep >= 1 safely.
            try {
                val cur = am.getStreamVolume(AudioManager.STREAM_RING)
                am.setStreamVolume(AudioManager.STREAM_RING, (cur - 1).coerceAtLeast(1), flags)
            } catch (_: RuntimeException) {
                // Ignore.
            }
        } catch (_: RuntimeException) {
            // Ignore.
        }
    }

    private fun adjustCallVolume(am: AudioManager, delta: Int, flags: Int) {
        val direction = if (delta > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
        try {
            am.adjustStreamVolume(AudioManager.STREAM_VOICE_CALL, direction, flags)
        } catch (_: SecurityException) {
            // Ignore.
        } catch (_: RuntimeException) {
            // Ignore.
        }
    }

    private fun readVolumeState(): VolumeState {
        val am = audioManager ?: return VolumeState()
        return try {
            val ringMax = am.getStreamMaxVolume(AudioManager.STREAM_RING).coerceAtLeast(1)
            val ringLevel = am.getStreamVolume(AudioManager.STREAM_RING).coerceIn(0, ringMax)
            val callMax = am.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL).coerceAtLeast(1)
            val callLevel = am.getStreamVolume(AudioManager.STREAM_VOICE_CALL).coerceIn(0, callMax)
            val isRingSilent = am.ringerMode != AudioManager.RINGER_MODE_NORMAL || ringLevel == 0
            VolumeState(
                ringLevel = ringLevel,
                ringMax = ringMax,
                callLevel = callLevel,
                callMax = callMax,
                isRingSilent = isRingSilent
            )
        } catch (_: RuntimeException) {
            VolumeState()
        }
    }

    private companion object {
        const val VOLUME_CHANGED_ACTION = "android.media.VOLUME_CHANGED_ACTION"
    }
}
