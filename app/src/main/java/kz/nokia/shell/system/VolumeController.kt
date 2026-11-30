package kz.nokia.shell.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt

enum class VolumeChannel {
    RING,
    CALL,
    NOTIFICATION
}

data class VolumeState(
    val ringLevel: Int = 5,
    val ringMax: Int = 7,
    val callLevel: Int = 5,
    val callMax: Int = 7,
    val notificationLevel: Int = 5,
    val notificationMax: Int = 7,
    val isRingSilent: Boolean = false,
    val isNotificationSilent: Boolean = false,
    val vibrateOnCall: Boolean = true,
    val vibrateOnNotification: Boolean = true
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
 * Контроллер системной громкости (`STREAM_RING`, `STREAM_VOICE_CALL`, `STREAM_NOTIFICATION`)
 * и параметров виброотклика на звонки и входящие SMS.
 */
interface VolumeController {
    val state: StateFlow<VolumeState>

    fun startMonitoring() {}
    fun stopMonitoring() {}
    fun refresh() {}
    fun adjust(channel: VolumeChannel, delta: Int, showSystemUi: Boolean = false) {}
    fun toggleVibrateOnCall() {}
    fun toggleVibrateOnNotification() {}
    fun vibrateForIncomingSms() {}
    fun startIncomingCallVibration() {}
    fun stopIncomingCallVibration() {}

    object NoOp : VolumeController {
        private val _state = MutableStateFlow(VolumeState())
        override val state: StateFlow<VolumeState> = _state.asStateFlow()
    }
}

class AndroidVolumeController(context: Context) : VolumeController {

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(AudioManager::class.java)
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val vibrator: Vibrator? by lazy { resolveVibrator() }

    private val _state = MutableStateFlow(readVolumeState())
    override val state: StateFlow<VolumeState> = _state.asStateFlow()

    private var registered = false

    @Volatile
    private var incomingCallVibrating = false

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
            VolumeChannel.RING -> adjustRingerAwareStream(am, AudioManager.STREAM_RING, delta, flags)
            VolumeChannel.NOTIFICATION -> adjustRingerAwareStream(am, AudioManager.STREAM_NOTIFICATION, delta, flags)
            VolumeChannel.CALL -> adjustCallVolume(am, delta, flags)
        }
        refresh()
    }

    override fun toggleVibrateOnCall() {
        val next = !prefs.getBoolean(KEY_VIBRATE_ON_CALL, true)
        prefs.edit().putBoolean(KEY_VIBRATE_ON_CALL, next).apply()
        if (Settings.System.canWrite(appContext)) {
            try {
                Settings.System.putInt(
                    appContext.contentResolver,
                    SYSTEM_VIBRATE_WHEN_RINGING,
                    if (next) 1 else 0
                )
            } catch (_: SecurityException) {
                // Keep app preference even if system setting write is rejected.
            } catch (_: RuntimeException) {
                // Ignore provider errors.
            }
        }
        if (next) {
            vibrateTestPulse()
        }
        refresh()
    }

    override fun toggleVibrateOnNotification() {
        val next = !prefs.getBoolean(KEY_VIBRATE_ON_NOTIFICATION, true)
        prefs.edit().putBoolean(KEY_VIBRATE_ON_NOTIFICATION, next).apply()
        if (next) {
            vibrateTestPulse()
        }
        refresh()
    }

    override fun vibrateForIncomingSms() {
        val enabled = prefs.getBoolean(KEY_VIBRATE_ON_NOTIFICATION, true)
        if (!enabled) return
        val ringerMode = audioManager?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL
        if (ringerMode == AudioManager.RINGER_MODE_SILENT) return

        vibrateWaveform(
            timings = SMS_VIBRATION_PATTERN,
            repeat = -1,
            vibrationUsage = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                VibrationAttributes.USAGE_NOTIFICATION
            } else {
                0
            },
            audioUsage = AudioAttributes.USAGE_NOTIFICATION
        )
    }

    override fun startIncomingCallVibration() {
        val enabled = prefs.getBoolean(KEY_VIBRATE_ON_CALL, true)
        if (!enabled) {
            stopIncomingCallVibration()
            return
        }
        val ringerMode = audioManager?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL
        if (ringerMode == AudioManager.RINGER_MODE_SILENT) return

        val systemAlreadyVibrating = try {
            Settings.System.getInt(
                appContext.contentResolver,
                SYSTEM_VIBRATE_WHEN_RINGING,
                0
            ) == 1 && ringerMode == AudioManager.RINGER_MODE_NORMAL
        } catch (_: RuntimeException) {
            false
        }
        if (systemAlreadyVibrating || incomingCallVibrating) return

        incomingCallVibrating = true
        vibrateWaveform(
            timings = CALL_VIBRATION_PATTERN,
            repeat = 0,
            vibrationUsage = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                VibrationAttributes.USAGE_RINGTONE
            } else {
                0
            },
            audioUsage = AudioAttributes.USAGE_NOTIFICATION_RINGTONE
        )
    }

    override fun stopIncomingCallVibration() {
        incomingCallVibrating = false
        try {
            vibrator?.cancel()
        } catch (_: RuntimeException) {
            // Ignore vibrator cancellation failures.
        }
    }

    private fun adjustRingerAwareStream(
        am: AudioManager,
        streamType: Int,
        delta: Int,
        flags: Int
    ) {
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
                am.adjustStreamVolume(streamType, AudioManager.ADJUST_RAISE, flags)
            } catch (_: SecurityException) {
                // Ignore DND block.
            } catch (_: RuntimeException) {
                // Ignore audio runtime failure.
            }
            return
        }

        try {
            am.adjustStreamVolume(streamType, AudioManager.ADJUST_LOWER, flags)
        } catch (_: SecurityException) {
            // Reducing stream to 0 can trigger DND transition on Android 14/15; keep >= 1 safely.
            try {
                val cur = am.getStreamVolume(streamType)
                am.setStreamVolume(streamType, (cur - 1).coerceAtLeast(1), flags)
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

    private fun vibrateTestPulse() {
        try {
            val vib = vibrator ?: return
            if (!vib.hasVibrator()) return
            vib.vibrate(
                VibrationEffect.createOneShot(
                    TEST_VIBRATION_MS,
                    VibrationEffect.DEFAULT_AMPLITUDE
                )
            )
        } catch (_: SecurityException) {
            // Ignore missing permission edge case.
        } catch (_: RuntimeException) {
            // Ignore hardware vibrator failures.
        }
    }

    private fun vibrateWaveform(
        timings: LongArray,
        repeat: Int,
        vibrationUsage: Int,
        audioUsage: Int
    ) {
        try {
            val vib = vibrator ?: return
            if (!vib.hasVibrator()) return
            val effect = VibrationEffect.createWaveform(timings, repeat)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                vib.vibrate(effect, VibrationAttributes.createForUsage(vibrationUsage))
            } else {
                val attrs = AudioAttributes.Builder()
                    .setUsage(audioUsage)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                @Suppress("DEPRECATION")
                vib.vibrate(effect, attrs)
            }
        } catch (_: SecurityException) {
            // Ignore.
        } catch (_: RuntimeException) {
            // Ignore hardware vibrator failures.
        }
    }

    private fun resolveVibrator(): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            appContext.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    private fun readVolumeState(): VolumeState {
        val vibrateCall = prefs.getBoolean(KEY_VIBRATE_ON_CALL, true)
        val vibrateNotification = prefs.getBoolean(KEY_VIBRATE_ON_NOTIFICATION, true)
        val am = audioManager ?: return VolumeState(
            vibrateOnCall = vibrateCall,
            vibrateOnNotification = vibrateNotification
        )
        return try {
            val ringerMode = am.ringerMode
            val ringMax = am.getStreamMaxVolume(AudioManager.STREAM_RING).coerceAtLeast(1)
            val ringLevel = am.getStreamVolume(AudioManager.STREAM_RING).coerceIn(0, ringMax)
            val callMax = am.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL).coerceAtLeast(1)
            val callLevel = am.getStreamVolume(AudioManager.STREAM_VOICE_CALL).coerceIn(0, callMax)
            val notifMax = am.getStreamMaxVolume(AudioManager.STREAM_NOTIFICATION).coerceAtLeast(1)
            val notifLevel = am.getStreamVolume(AudioManager.STREAM_NOTIFICATION).coerceIn(0, notifMax)
            VolumeState(
                ringLevel = ringLevel,
                ringMax = ringMax,
                callLevel = callLevel,
                callMax = callMax,
                notificationLevel = notifLevel,
                notificationMax = notifMax,
                isRingSilent = ringerMode != AudioManager.RINGER_MODE_NORMAL || ringLevel == 0,
                isNotificationSilent = ringerMode != AudioManager.RINGER_MODE_NORMAL || notifLevel == 0,
                vibrateOnCall = vibrateCall,
                vibrateOnNotification = vibrateNotification
            )
        } catch (_: RuntimeException) {
            VolumeState(
                vibrateOnCall = vibrateCall,
                vibrateOnNotification = vibrateNotification
            )
        }
    }

    private companion object {
        const val PREFS_NAME = "nokia_sound_prefs"
        const val KEY_VIBRATE_ON_CALL = "vibrate_on_call"
        const val KEY_VIBRATE_ON_NOTIFICATION = "vibrate_on_notification"
        const val SYSTEM_VIBRATE_WHEN_RINGING = "vibrate_when_ringing"
        const val VOLUME_CHANGED_ACTION = "android.media.VOLUME_CHANGED_ACTION"
        const val TEST_VIBRATION_MS = 90L
        val SMS_VIBRATION_PATTERN = longArrayOf(0L, 180L, 120L, 180L)
        val CALL_VIBRATION_PATTERN = longArrayOf(0L, 650L, 650L)
    }
}
