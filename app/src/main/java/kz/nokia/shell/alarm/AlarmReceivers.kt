package kz.nokia.shell.alarm

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kz.nokia.shell.AlarmRingActivity
import kz.nokia.shell.R

class AlarmNotificationHelper(context: Context) {

    private val appContext = context.applicationContext
    private val notificationManager = appContext.getSystemService(NotificationManager::class.java)

    fun ensureChannel() {
        val existing = notificationManager?.getNotificationChannel(CHANNEL_ID)
        if (existing != null) return

        val channel = NotificationChannel(
            CHANNEL_ID,
            "Будильник",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Сигнал будильника оболочки Nokia"
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        notificationManager?.createNotificationChannel(channel)
    }

    fun showAlarmNotification(hour: Int, minute: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        ensureChannel()

        val ringIntent = Intent(appContext, AlarmRingActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(AlarmRingActivity.EXTRA_HOUR, hour)
            putExtra(AlarmRingActivity.EXTRA_MINUTE, minute)
        }
        val fullScreenPendingIntent = PendingIntent.getActivity(
            appContext,
            REQUEST_CODE_FULL_SCREEN,
            ringIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_handset_call)
            .setContentTitle("Будильник")
            .setContentText(AlarmTimeCalculator.formatAlarmTime(hour, minute))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(fullScreenPendingIntent)
            .setFullScreenIntent(fullScreenPendingIntent, true)
            .build()

        try {
            notificationManager?.notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Safe fallback if notifications revoked.
        }
    }

    fun cancelAlarmNotification() {
        notificationManager?.cancel(NOTIFICATION_ID)
    }

    companion object {
        const val CHANNEL_ID = "nokia_alarm_ring"
        const val NOTIFICATION_ID = 3003
        private const val REQUEST_CODE_FULL_SCREEN = 3004
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val store = SharedPreferencesAlarmStore(context)
        val config = store.config.value
        if (!config.enabled) return

        AndroidAlarmScheduler(context).scheduleNext(config)
        AlarmNotificationHelper(context).showAlarmNotification(config.hour, config.minute)

        val ringIntent = Intent(context, AlarmRingActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(AlarmRingActivity.EXTRA_HOUR, config.hour)
            putExtra(AlarmRingActivity.EXTRA_MINUTE, config.minute)
        }
        try {
            context.startActivity(ringIntent)
        } catch (_: RuntimeException) {
            // FullScreenIntent handles lockscreen wake on Android 15.
        }
    }
}

class AlarmBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (
            action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_TIME_CHANGED ||
            action == Intent.ACTION_TIMEZONE_CHANGED
        ) {
            val config = SharedPreferencesAlarmStore(context).config.value
            AndroidAlarmScheduler(context).sync(config)
        }
    }
}
