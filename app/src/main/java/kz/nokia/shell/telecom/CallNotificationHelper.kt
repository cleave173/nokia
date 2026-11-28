package kz.nokia.shell.telecom

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kz.nokia.shell.CallActivity
import kz.nokia.shell.R

/**
 * Публикует тихое полноэкранное уведомление вызова (`FullScreenIntent`) для Android 15 / One UI 7,
 * не перехватывая и не дублируя нативный рингтон Samsung.
 */
class CallNotificationHelper(context: Context) {

    private val appContext = context.applicationContext
    private val notificationManager = appContext.getSystemService(NotificationManager::class.java)

    fun ensureChannel() {
        val existing = notificationManager?.getNotificationChannel(CHANNEL_ID)
        if (existing != null) return

        val channel = NotificationChannel(
            CHANNEL_ID,
            "Входящие и активные вызовы",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Экран вызова оболочки Nokia"
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        notificationManager?.createNotificationChannel(channel)
    }

    fun showCallNotification(call: ActiveCallState) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        ensureChannel()

        val callIntent = Intent(appContext, CallActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val fullScreenPendingIntent = PendingIntent.getActivity(
            appContext,
            REQUEST_CODE_FULL_SCREEN,
            callIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = when (call.phase) {
            CallPhase.Incoming -> "Входящий вызов"
            CallPhase.Dialing -> "Исходящий вызов"
            CallPhase.Active -> "Идёт разговор"
            CallPhase.Holding -> "На удержании"
            CallPhase.Disconnected -> "Завершение"
        }

        val builder = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_handset_call)
            .setContentTitle(title)
            .setContentText(call.displayName)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setContentIntent(fullScreenPendingIntent)

        if (call.phase == CallPhase.Incoming) {
            builder.setFullScreenIntent(fullScreenPendingIntent, true)
        }

        try {
            notificationManager?.notify(NOTIFICATION_ID, builder.build())
        } catch (_: SecurityException) {
            // Safe fallback if notification permission revoked mid-flight.
        }
    }

    fun cancelCallNotification() {
        notificationManager?.cancel(NOTIFICATION_ID)
    }

    companion object {
        const val CHANNEL_ID = "nokia_incoming_calls"
        const val NOTIFICATION_ID = 2001
        private const val REQUEST_CODE_FULL_SCREEN = 2002
    }
}
