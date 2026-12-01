package kz.nokia.shell

import android.app.Application
import kz.nokia.shell.alarm.AlarmNotificationHelper
import kz.nokia.shell.alarm.AndroidAlarmScheduler
import kz.nokia.shell.alarm.SharedPreferencesAlarmStore
import kz.nokia.shell.data.AndroidCallLogRepository
import kz.nokia.shell.data.AndroidContactsRepository
import kz.nokia.shell.data.AndroidPhotosRepository
import kz.nokia.shell.data.AndroidRingerModeController
import kz.nokia.shell.data.AndroidSmsRepository
import kz.nokia.shell.data.SharedPreferencesSpeedDialStore
import kz.nokia.shell.data.SmsBroadcastReceiver
import kz.nokia.shell.kiosk.AndroidKioskController
import kz.nokia.shell.kiosk.SharedPreferencesAdminPinStore
import kz.nokia.shell.system.AndroidBatteryMonitor
import kz.nokia.shell.system.AndroidClockMonitor
import kz.nokia.shell.system.AndroidFlashlightController
import kz.nokia.shell.system.AndroidShellFeedback
import kz.nokia.shell.system.AndroidTelephonyMonitor
import kz.nokia.shell.system.AndroidVolumeController
import kz.nokia.shell.telecom.AndroidPhoneAccountResolver
import kz.nokia.shell.telecom.CallNotificationHelper
import kz.nokia.shell.telecom.CallStateRepository
import kz.nokia.shell.telecom.PhoneCallController
import kz.nokia.shell.telecom.ProximityWakeLockController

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
    lateinit var smsRepository: AndroidSmsRepository
        private set
    lateinit var photosRepository: AndroidPhotosRepository
        private set
    lateinit var smsBroadcastReceiver: SmsBroadcastReceiver
        private set
    lateinit var speedDialStore: SharedPreferencesSpeedDialStore
        private set
    lateinit var ringerModeController: AndroidRingerModeController
        private set
    lateinit var volumeController: AndroidVolumeController
        private set
    lateinit var flashlightController: AndroidFlashlightController
        private set
    lateinit var alarmStore: SharedPreferencesAlarmStore
        private set
    lateinit var alarmScheduler: AndroidAlarmScheduler
        private set
    lateinit var adminPinStore: SharedPreferencesAdminPinStore
        private set
    lateinit var kioskController: AndroidKioskController
        private set

    lateinit var callStateRepository: CallStateRepository
        private set
    lateinit var callNotificationHelper: CallNotificationHelper
        private set
    lateinit var phoneAccountResolver: AndroidPhoneAccountResolver
        private set
    lateinit var phoneCallController: PhoneCallController
        private set
    lateinit var proximityController: ProximityWakeLockController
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
        smsRepository = AndroidSmsRepository(this, contactsRepository)
        photosRepository = AndroidPhotosRepository(this)
        smsBroadcastReceiver = SmsBroadcastReceiver(this) {
            smsRepository.refreshAfterIncomingSms()
            volumeController.vibrateForIncomingSms()
        }
        speedDialStore = SharedPreferencesSpeedDialStore(this)
        ringerModeController = AndroidRingerModeController(this)
        volumeController = AndroidVolumeController(this)
        flashlightController = AndroidFlashlightController(this)
        alarmStore = SharedPreferencesAlarmStore(this)
        alarmScheduler = AndroidAlarmScheduler(this)
        AlarmNotificationHelper(this).ensureChannel()
        adminPinStore = SharedPreferencesAdminPinStore(this)
        kioskController = AndroidKioskController(this)

        callStateRepository = CallStateRepository()
        callNotificationHelper = CallNotificationHelper(this).apply {
            ensureChannel()
        }
        phoneAccountResolver = AndroidPhoneAccountResolver(this)
        phoneCallController = PhoneCallController(this, telephonyMonitor, phoneAccountResolver)
        proximityController = ProximityWakeLockController(this)
    }

    @Synchronized
    fun retainMonitors() {
        if (activeMonitorClients == 0) {
            batteryMonitor.start()
            telephonyMonitor.start()
            clockMonitor.start()
            smsBroadcastReceiver.start()
            ringerModeController.startMonitoring()
            volumeController.startMonitoring()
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
            smsBroadcastReceiver.stop()
            ringerModeController.stopMonitoring()
            volumeController.stopMonitoring()
            shellFeedback.release()
        }
    }

    override fun onTerminate() {
        proximityController.release()
        flashlightController.release()
        shellFeedback.release()
        super.onTerminate()
    }
}
