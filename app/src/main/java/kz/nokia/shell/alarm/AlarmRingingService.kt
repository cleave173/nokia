package kz.nokia.shell.alarm

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kz.nokia.shell.AlarmRingActivity
import kz.nokia.shell.NokiaApplication
import kotlinx.coroutines.flow.StateFlow

/**
 * Foreground-сервис воспроизведения сигнала будильника (`mediaPlayback`).
 * Держит звук/вибро и WakeLock до отключения, входящего звонка или истечения 5-минутного таймаута.
 */
class AlarmRingingService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var mediaPlayer: MediaPlayer? = null
    private var fallbackRingtone: Ringtone? = null
    private var vibrator: Vibrator? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private var autoStopJob: Job? = null
    private var callMonitorJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_START
        if (action == ACTION_DISMISS) {
            stopRingingAndSelf()
            return START_NOT_STICKY
        }

        val app = application as NokiaApplication
        val fallbackConfig = app.alarmStore.config.value
        val hour = intent?.getIntExtra(AlarmRingActivity.EXTRA_HOUR, fallbackConfig.hour) ?: fallbackConfig.hour
        val minute = intent?.getIntExtra(AlarmRingActivity.EXTRA_MINUTE, fallbackConfig.minute) ?: fallbackConfig.minute

        val notification = AlarmNotificationHelper(this).buildAlarmNotification(hour, minute)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                AlarmNotificationHelper.NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else {
            startForeground(AlarmNotificationHelper.NOTIFICATION_ID, notification)
        }

        // Не перекрываем активный или входящий телефонный вызов сигналом будильника.
        if (AlarmRingingPolicy.shouldSilenceForCall(app.callStateRepository.activeCall.value != null)) {
            stopRingingAndSelf()
            return START_NOT_STICKY
        }

        AlarmRingingState.setRinging(true)
        acquireWakeLock()
        startAlarmPlayback()
        scheduleAutoStop()
        observeIncomingCalls(app)

        return START_NOT_STICKY
    }

    override fun onDestroy() {
        cleanupResources()
        AlarmRingingState.setRinging(false)
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun scheduleAutoStop() {
        autoStopJob?.cancel()
        autoStopJob = serviceScope.launch {
            delay(AlarmRingingPolicy.AUTO_STOP_TIMEOUT_MS)
            stopRingingAndSelf()
        }
    }

    private fun observeIncomingCalls(app: NokiaApplication) {
        callMonitorJob?.cancel()
        callMonitorJob = serviceScope.launch {
            app.callStateRepository.activeCall.collect { activeCall ->
                if (AlarmRingingPolicy.shouldSilenceForCall(activeCall != null)) {
                    stopRingingAndSelf()
                }
            }
        }
    }

    private fun stopRingingAndSelf() {
        cleanupResources()
        AlarmRingingState.setRinging(false)
        stopForeground(STOP_FOREGROUND_REMOVE)
        AlarmNotificationHelper(this).cancelAlarmNotification()
        stopSelf()
    }

    private fun startAlarmPlayback() {
        releasePlayback()

        val alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)

        val alarmAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        var startedPlayer = false
        if (alarmUri != null) {
            try {
                mediaPlayer = MediaPlayer().apply {
                    setAudioAttributes(alarmAttrs)
                    setDataSource(this@AlarmRingingService, alarmUri)
                    isLooping = true
                    prepare()
                    start()
                }
                startedPlayer = true
            } catch (_: Exception) {
                mediaPlayer?.release()
                mediaPlayer = null
            }

            if (!startedPlayer) {
                try {
                    fallbackRingtone = RingtoneManager.getRingtone(this, alarmUri)?.apply {
                        audioAttributes = alarmAttrs
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                            isLooping = true
                        }
                        play()
                    }
                } catch (_: RuntimeException) {
                    fallbackRingtone = null
                }
            }
        }

        try {
            val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(VIBRATOR_SERVICE) as? Vibrator
            }
            vibrator = vib
            if (vib != null && vib.hasVibrator()) {
                vib.vibrate(VibrationEffect.createWaveform(longArrayOf(0L, 500L, 400L), 0))
            }
        } catch (_: RuntimeException) {
            // Безопасное продолжение, если вибромотор недоступен.
        }
    }

    private fun acquireWakeLock() {
        val pm = getSystemService(PowerManager::class.java) ?: return
        try {
            val lock = wakeLock ?: pm.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                WAKE_LOCK_TAG
            ).apply {
                setReferenceCounted(false)
                wakeLock = this
            }
            lock.acquire(AlarmRingingPolicy.WAKE_LOCK_TIMEOUT_MS)
        } catch (_: SecurityException) {
            // Игнорируем, если системная политика запретила WakeLock.
        } catch (_: RuntimeException) {
            // Безопасный fallback.
        }
    }

    private fun releaseWakeLock() {
        val lock = wakeLock ?: return
        try {
            if (lock.isHeld) {
                lock.release()
            }
        } catch (_: RuntimeException) {
            // Игнорируем повторное освобождение.
        } finally {
            wakeLock = null
        }
    }

    private fun releasePlayback() {
        try {
            mediaPlayer?.stop()
        } catch (_: RuntimeException) {
            // Игнорируем состояние остановки.
        }
        try {
            mediaPlayer?.release()
        } catch (_: RuntimeException) {
            // Игнорируем освобождение.
        } finally {
            mediaPlayer = null
        }

        try {
            fallbackRingtone?.stop()
        } catch (_: RuntimeException) {
            // Игнорируем.
        } finally {
            fallbackRingtone = null
        }

        try {
            vibrator?.cancel()
        } catch (_: RuntimeException) {
            // Игнорируем.
        } finally {
            vibrator = null
        }
    }

    private fun cleanupResources() {
        autoStopJob?.cancel()
        autoStopJob = null
        callMonitorJob?.cancel()
        callMonitorJob = null
        releasePlayback()
        releaseWakeLock()
    }

    companion object {
        const val ACTION_START = "kz.nokia.shell.alarm.ACTION_START"
        const val ACTION_DISMISS = "kz.nokia.shell.alarm.ACTION_DISMISS"
        private const val WAKE_LOCK_TAG = "kz.nokia.shell:AlarmRingingLock"

        val isRinging: StateFlow<Boolean>
            get() = AlarmRingingState.isRinging

        fun start(context: Context, hour: Int, minute: Int) {
            val intent = Intent(context, AlarmRingingService::class.java).apply {
                action = ACTION_START
                putExtra(AlarmRingActivity.EXTRA_HOUR, hour)
                putExtra(AlarmRingActivity.EXTRA_MINUTE, minute)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun dismiss(context: Context) {
            val intent = Intent(context, AlarmRingingService::class.java).apply {
                action = ACTION_DISMISS
            }
            try {
                context.startService(intent)
            } catch (_: RuntimeException) {
                AlarmNotificationHelper(context).cancelAlarmNotification()
                AlarmRingingState.setRinging(false)
            }
        }
    }
}
