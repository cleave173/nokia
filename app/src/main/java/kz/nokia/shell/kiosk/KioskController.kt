package kz.nokia.shell.kiosk

import android.Manifest
import android.app.Activity
import android.app.ActivityManager
import android.app.AlarmManager
import android.app.NotificationManager
import android.app.admin.DevicePolicyManager
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.telecom.TelecomManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class KioskSystemStatus(
    val isDefaultLauncher: Boolean = false,
    val isDefaultDialer: Boolean = false,
    val isDeviceOwner: Boolean = false,
    val isInLockTaskMode: Boolean = false,
    val isAdminPaused: Boolean = false,
    val hasContactsPermission: Boolean = false,
    val hasCallLogPermission: Boolean = false,
    val hasSmsPermission: Boolean = false,
    val hasCameraPermission: Boolean = false,
    val hasPhotosPermission: Boolean = false,
    val hasCallPhonePermission: Boolean = false,
    val hasPhoneStatePermission: Boolean = false,
    val hasNotificationsPermission: Boolean = false,
    val canUseFullScreenIntent: Boolean = false,
    val canScheduleExactAlarms: Boolean = false,
    val isIgnoringBatteryOptimizations: Boolean = false
)

enum class RevokePermissionsResult {
    SCHEDULED_ON_KILL,
    NO_GRANTED_PERMISSIONS,
    OPEN_APP_SETTINGS_FALLBACK
}

interface KioskController {
    val status: StateFlow<KioskSystemStatus>
    val isAdminPaused: Boolean

    fun isDeviceOwner(): Boolean
    fun isInLockTaskMode(): Boolean
    fun isDefaultLauncher(): Boolean
    fun isDefaultDialer(): Boolean
    fun syncLockTask(activity: Activity)
    fun pauseLockTaskForAdmin(activity: Activity)
    fun resumeLockTask(activity: Activity)
    fun refreshStatus()
    fun buildRequestDialerRoleIntent(): Intent
    fun buildRequestHomeRoleIntent(): Intent
    fun buildSystemSettingsIntent(): Intent
    fun buildAppDetailsSettingsIntent(): Intent
    fun missingRuntimePermissions(): Array<String>
    fun grantedRuntimePermissions(): List<String>
    fun revokeGrantedRuntimePermissions(): RevokePermissionsResult

    object NoOp : KioskController {
        private val _status = MutableStateFlow(KioskSystemStatus())
        override val status: StateFlow<KioskSystemStatus> = _status.asStateFlow()
        override val isAdminPaused: Boolean = false

        override fun isDeviceOwner(): Boolean = false
        override fun isInLockTaskMode(): Boolean = false
        override fun isDefaultLauncher(): Boolean = false
        override fun isDefaultDialer(): Boolean = false
        override fun syncLockTask(activity: Activity) = Unit
        override fun pauseLockTaskForAdmin(activity: Activity) = Unit
        override fun resumeLockTask(activity: Activity) = Unit
        override fun refreshStatus() = Unit
        override fun buildRequestDialerRoleIntent(): Intent = Intent()
        override fun buildRequestHomeRoleIntent(): Intent = Intent()
        override fun buildSystemSettingsIntent(): Intent = Intent()
        override fun buildAppDetailsSettingsIntent(): Intent = Intent()
        override fun missingRuntimePermissions(): Array<String> = emptyArray()
        override fun grantedRuntimePermissions(): List<String> = emptyList()
        override fun revokeGrantedRuntimePermissions(): RevokePermissionsResult =
            RevokePermissionsResult.NO_GRANTED_PERMISSIONS
    }
}

/**
 * Управляет Lock Task Mode (при Device Owner), ролями Default Launcher/Dialer и проверкой разрешений.
 * При отсутствии Device Owner работает безопасно без ограничений для обычного Launcher + Dialer.
 */
class AndroidKioskController(context: Context) : KioskController {

    private val appContext = context.applicationContext
    private val dpm = appContext.getSystemService(DevicePolicyManager::class.java)
    private val activityManager = appContext.getSystemService(ActivityManager::class.java)
    private val telecomManager = appContext.getSystemService(TelecomManager::class.java)
    private val notificationManager = appContext.getSystemService(NotificationManager::class.java)
    private val alarmManager = appContext.getSystemService(AlarmManager::class.java)
    private val powerManager = appContext.getSystemService(PowerManager::class.java)
    private val roleManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        appContext.getSystemService(RoleManager::class.java)
    } else {
        null
    }
    private val adminComponent = ComponentName(appContext, NokiaDeviceAdminReceiver::class.java)

    override var isAdminPaused: Boolean = false
        private set

    private val _status = MutableStateFlow(KioskSystemStatus())
    override val status: StateFlow<KioskSystemStatus> = _status.asStateFlow()

    override fun isDeviceOwner(): Boolean {
        return try {
            dpm?.isDeviceOwnerApp(appContext.packageName) == true
        } catch (_: RuntimeException) {
            false
        }
    }

    override fun isInLockTaskMode(): Boolean {
        return try {
            val mode = activityManager?.lockTaskModeState ?: ActivityManager.LOCK_TASK_MODE_NONE
            mode != ActivityManager.LOCK_TASK_MODE_NONE
        } catch (_: RuntimeException) {
            false
        }
    }

    override fun isDefaultLauncher(): Boolean {
        return try {
            val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            val resolved = appContext.packageManager.resolveActivity(
                homeIntent,
                PackageManager.MATCH_DEFAULT_ONLY
            )
            resolved?.activityInfo?.packageName == appContext.packageName
        } catch (_: RuntimeException) {
            false
        }
    }

    override fun isDefaultDialer(): Boolean {
        return try {
            val roleHeld = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                roleManager?.isRoleHeld(RoleManager.ROLE_DIALER) == true
            } else {
                false
            }
            roleHeld || telecomManager?.defaultDialerPackage == appContext.packageName
        } catch (_: RuntimeException) {
            false
        }
    }

    override fun syncLockTask(activity: Activity) {
        if (isDeviceOwner() && !isAdminPaused) {
            try {
                dpm?.setLockTaskPackages(adminComponent, arrayOf(appContext.packageName))
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    dpm?.setLockTaskFeatures(
                        adminComponent,
                        DevicePolicyManager.LOCK_TASK_FEATURE_GLOBAL_ACTIONS
                    )
                }
                if (!isInLockTaskMode()) {
                    activity.startLockTask()
                }
            } catch (_: SecurityException) {
                // Ignore if device policy blocks lock task concurrently.
            } catch (_: IllegalStateException) {
                // Ignore if activity state does not allow startLockTask yet.
            }
        }
        refreshStatus()
    }

    override fun pauseLockTaskForAdmin(activity: Activity) {
        isAdminPaused = true
        try {
            if (isInLockTaskMode()) {
                activity.stopLockTask()
            }
        } catch (_: SecurityException) {
            // Ignore.
        } catch (_: IllegalStateException) {
            // Ignore.
        }
        refreshStatus()
    }

    override fun resumeLockTask(activity: Activity) {
        isAdminPaused = false
        syncLockTask(activity)
    }

    override fun refreshStatus() {
        _status.value = KioskSystemStatus(
            isDefaultLauncher = isDefaultLauncher(),
            isDefaultDialer = isDefaultDialer(),
            isDeviceOwner = isDeviceOwner(),
            isInLockTaskMode = isInLockTaskMode(),
            isAdminPaused = isAdminPaused,
            hasContactsPermission = isGranted(Manifest.permission.READ_CONTACTS),
            hasCallLogPermission = isGranted(Manifest.permission.READ_CALL_LOG),
            hasSmsPermission = isGranted(Manifest.permission.READ_SMS),
            hasCameraPermission = isGranted(Manifest.permission.CAMERA),
            hasPhotosPermission = hasPhotosPermission(),
            hasCallPhonePermission = isGranted(Manifest.permission.CALL_PHONE),
            hasPhoneStatePermission = isGranted(Manifest.permission.READ_PHONE_STATE),
            hasNotificationsPermission = hasNotificationsPermission(),
            canUseFullScreenIntent = canUseFullScreenIntent(),
            canScheduleExactAlarms = canScheduleExactAlarms(),
            isIgnoringBatteryOptimizations = isIgnoringBatteryOptimizations()
        )
    }

    private fun hasNotificationsPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            isGranted(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            true
        }
    }

    private fun canUseFullScreenIntent(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            try {
                notificationManager?.canUseFullScreenIntent() == true
            } catch (_: RuntimeException) {
                false
            }
        } else {
            true
        }
    }

    private fun canScheduleExactAlarms(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                alarmManager?.canScheduleExactAlarms() == true
            } catch (_: RuntimeException) {
                false
            }
        } else {
            true
        }
    }

    private fun isIgnoringBatteryOptimizations(): Boolean {
        return try {
            powerManager?.isIgnoringBatteryOptimizations(appContext.packageName) == true
        } catch (_: RuntimeException) {
            false
        }
    }

    override fun buildRequestDialerRoleIntent(): Intent {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = roleManager
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_DIALER)) {
                return rm.createRequestRoleIntent(RoleManager.ROLE_DIALER)
            }
        }
        return Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER).putExtra(
            TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME,
            appContext.packageName
        )
    }

    override fun buildRequestHomeRoleIntent(): Intent {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = roleManager
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME)) {
                return rm.createRequestRoleIntent(RoleManager.ROLE_HOME)
            }
        }
        return Intent(Settings.ACTION_HOME_SETTINGS)
    }

    override fun buildSystemSettingsIntent(): Intent =
        Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    override fun buildAppDetailsSettingsIntent(): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", appContext.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    override fun missingRuntimePermissions(): Array<String> {
        val candidates = BASE_RUNTIME_PERMISSIONS.toMutableList()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            candidates += Manifest.permission.POST_NOTIFICATIONS
            if (!hasPhotosPermission()) {
                candidates += Manifest.permission.READ_MEDIA_IMAGES
            }
        } else {
            candidates += Manifest.permission.READ_EXTERNAL_STORAGE
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                candidates += Manifest.permission.WRITE_EXTERNAL_STORAGE
            }
        }

        return candidates.filterNot { isGranted(it) }.toTypedArray()
    }

    override fun grantedRuntimePermissions(): List<String> {
        val candidates = BASE_RUNTIME_PERMISSIONS.toMutableList()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            candidates += Manifest.permission.POST_NOTIFICATIONS
            candidates += Manifest.permission.READ_MEDIA_IMAGES
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                candidates += Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            }
        } else {
            candidates += Manifest.permission.READ_EXTERNAL_STORAGE
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                candidates += Manifest.permission.WRITE_EXTERNAL_STORAGE
            }
        }
        return candidates.filter { isGranted(it) }
    }

    override fun revokeGrantedRuntimePermissions(): RevokePermissionsResult {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return RevokePermissionsResult.OPEN_APP_SETTINGS_FALLBACK
        }
        val granted = grantedRuntimePermissions()
        if (granted.isEmpty()) {
            return RevokePermissionsResult.NO_GRANTED_PERMISSIONS
        }
        return try {
            appContext.revokeSelfPermissionsOnKill(granted)
            RevokePermissionsResult.SCHEDULED_ON_KILL
        } catch (_: RuntimeException) {
            RevokePermissionsResult.OPEN_APP_SETTINGS_FALLBACK
        }
    }

    private companion object {
        val BASE_RUNTIME_PERMISSIONS = listOf(
            Manifest.permission.READ_PHONE_STATE,
            Manifest.permission.CALL_PHONE,
            Manifest.permission.READ_CALL_LOG,
            Manifest.permission.WRITE_CALL_LOG,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.WRITE_CONTACTS,
            Manifest.permission.READ_SMS,
            Manifest.permission.RECEIVE_SMS,
            Manifest.permission.CAMERA
        )
    }

    private fun hasPhotosPermission(): Boolean {
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
                isGranted(Manifest.permission.READ_MEDIA_IMAGES) ||
                    isGranted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
                isGranted(Manifest.permission.READ_MEDIA_IMAGES)
            }
            else -> {
                isGranted(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
        }
    }

    private fun isGranted(permission: String): Boolean =
        ContextCompat.checkSelfPermission(appContext, permission) == PackageManager.PERMISSION_GRANTED
}
