package kz.nokia.shell

import android.app.Application
import kz.nokia.shell.system.AndroidBatteryMonitor
import kz.nokia.shell.system.AndroidClockMonitor
import kz.nokia.shell.system.AndroidShellFeedback
import kz.nokia.shell.system.AndroidTelephonyMonitor

/**
 * Контейнер системных мониторов уровня приложения, устойчивый к пересозданию Activity.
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

    override fun onCreate() {
        super.onCreate()
        batteryMonitor = AndroidBatteryMonitor(this)
        telephonyMonitor = AndroidTelephonyMonitor(this)
        clockMonitor = AndroidClockMonitor(this)
        shellFeedback = AndroidShellFeedback(this)
    }

    override fun onTerminate() {
        shellFeedback.release()
        super.onTerminate()
    }
}
