package kz.nokia.shell

import android.app.Application
import kz.nokia.shell.data.AndroidCallLogRepository
import kz.nokia.shell.data.AndroidContactsRepository
import kz.nokia.shell.data.AndroidRingerModeController
import kz.nokia.shell.data.SharedPreferencesSpeedDialStore
import kz.nokia.shell.system.AndroidBatteryMonitor
import kz.nokia.shell.system.AndroidClockMonitor
import kz.nokia.shell.system.AndroidShellFeedback
import kz.nokia.shell.system.AndroidTelephonyMonitor
import kz.nokia.shell.telecom.CallNotificationHelper
import kz.nokia.shell.telecom.CallStateRepository
import kz.nokia.shell.telecom.PhoneCallController

/**
 * Контейнер системных мониторов, репозиториев и контроллеров звонков уровня приложения.
 */
class NokiaApplication : Application() {

    lateinit var batteryMonitor: AndroidBatteryMonitor
        private set
    lateinit var telephonyMonitor: AndroidTelephonyMonitor
        private set
    lateinit var clockMonitor: AndroidClockMonitor
        private set
    lateinit var shellFeedback: AndroidShellFeedback
        private set

    lateinit var contactsRepository: AndroidContactsRepository
        private set
    lateinit var callLogRepository: AndroidCallLogRepository
        private set
    lateinit var speedDialStore: SharedPreferencesSpeedDialStore
        private set
    lateinit var ringerModeController: AndroidRingerModeController
        private set

    lateinit var callStateRepository: CallStateRepository
        private set
    lateinit var callNotificationHelper: CallNotificationHelper
        private set
    lateinit var phoneCallController: PhoneCallController
        private set

    private var activeMonitorClients = 0

    override fun onCreate() {
        super.onCreate()
        batteryMonitor = AndroidBatteryMonitor(this)
        telephonyMonitor = AndroidTelephonyMonitor(this)
        clockMonitor = AndroidClockMonitor(this)
        shellFeedback = AndroidShellFeedback(this)

        contactsRepository = AndroidContactsRepository(this)
        callLogRepository = AndroidCallLogRepository(this, contactsRepository)
        speedDialStore = SharedPreferencesSpeedDialStore(this)
        ringerModeController = AndroidRingerModeController(this)

        callStateRepository = CallStateRepository()
        callNotificationHelper = CallNotificationHelper(this).apply {
            ensureChannel()
        }
        phoneCallController = PhoneCallController(this, telephonyMonitor)
    }

    @Synchronized
    fun retainMonitors() {
        if (activeMonitorClients == 0) {
            batteryMonitor.start()
            telephonyMonitor.start()
            clockMonitor.start()
        }
        activeMonitorClients++
    }

    @Synchronized
    fun releaseMonitors() {
        if (activeMonitorClients <= 0) return
        activeMonitorClients--
        if (activeMonitorClients == 0) {
            batteryMonitor.stop()
            telephonyMonitor.stop()
            clockMonitor.stop()
        }
    }

    override fun onTerminate() {
        shellFeedback.release()
        super.onTerminate()
    }
}
