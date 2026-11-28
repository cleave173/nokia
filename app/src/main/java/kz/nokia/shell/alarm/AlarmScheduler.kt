package kz.nokia.shell.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import kz.nokia.shell.MainActivity

interface AlarmScheduler {
    fun sync(config: AlarmConfig)
    fun scheduleNext(config: AlarmConfig)
    fun cancel()

    object NoOp : AlarmScheduler {
        override fun sync(config: AlarmConfig) = Unit
        override fun scheduleNext(config: AlarmConfig) = Unit
        override fun cancel() = Unit
    }
}

/**
 * Планировщик ежедневного будильника через `AlarmManager.setAlarmClock(...)`,
 * устойчивый к агрессивному энергосбережению One UI 7 на Samsung Galaxy A07.
 */
class AndroidAlarmScheduler(context: Context) : AlarmScheduler {

    private val appContext = context.applicationContext
    private val alarmManager = appContext.getSystemService(AlarmManager::class.java)

    override fun sync(config: AlarmConfig) {
        if (config.enabled) {
            scheduleNext(config)
        } else {
            cancel()
        }
    }

    override fun scheduleNext(config: AlarmConfig) {
        val am = alarmManager ?: return
        val triggerAt = AlarmTimeCalculator.nextTriggerMillis(
            hour = config.hour,
            minute = config.minute,
            nowMillis = System.currentTimeMillis()
        )
        val triggerIntent = createAlarmPendingIntent()
        val showIntent = createShowPendingIntent()

        try {
            val info = AlarmManager.AlarmClockInfo(triggerAt, showIntent)
            am.setAlarmClock(info, triggerIntent)
            return
        } catch (_: SecurityException) {
            // Fallback below if exact alarm permission is denied.
        } catch (_: RuntimeException) {
            // Fallback below.
        }

        try {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, triggerIntent)
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, triggerIntent)
        }
    }

    override fun cancel() {
        alarmManager?.cancel(createAlarmPendingIntent())
    }

    private fun createAlarmPendingIntent(): PendingIntent {
        val intent = Intent(appContext, AlarmReceiver::class.java)
        return PendingIntent.getBroadcast(
            appContext,
            REQUEST_CODE_ALARM,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun createShowPendingIntent(): PendingIntent {
        val intent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        return PendingIntent.getActivity(
            appContext,
            REQUEST_CODE_SHOW,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private companion object {
        const val REQUEST_CODE_ALARM = 3001
        const val REQUEST_CODE_SHOW = 3002
    }
}
