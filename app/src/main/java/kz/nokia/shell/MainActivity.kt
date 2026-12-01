package kz.nokia.shell

import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.media.AudioManager
import android.os.Bundle
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kz.nokia.shell.kiosk.RevokePermissionsResult
import kz.nokia.shell.shell.AdminHostAction
import kz.nokia.shell.shell.ShellAction
import kz.nokia.shell.shell.ShellViewModel
import kz.nokia.shell.ui.hideSystemBars
import kz.nokia.shell.ui.screens.NokiaShellScreen
import kz.nokia.shell.ui.theme.NokiaShellTheme

/**
 * Определяет действие для `MainActivity` при переходе в `ON_STOP`:
 * - если экран погас (`!isScreenInteractive`), возвращает на главный экран [ShellAction.ReturnHome];
 * - если экран включён и не открыт системный диалог администратора, закрывает админ-меню;
 * - при активном системном диалоге админ-меню на включённом экране возвращает `null`.
 */
internal fun resolveOnStopShellAction(
    keepAdminOpenOnNextStop: Boolean,
    isScreenInteractive: Boolean
): ShellAction? = when {
    !isScreenInteractive -> ShellAction.ReturnHome
    !keepAdminOpenOnNextStop -> ShellAction.CloseAdminIfOpen
    else -> null
}

class MainActivity : ComponentActivity() {

    private lateinit var viewModel: ShellViewModel
    private var keepAdminOpenOnNextStop = false
    private var screenOffReceiverRegistered = false

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != Intent.ACTION_SCREEN_OFF) return
            keepAdminOpenOnNextStop = false
            if (::viewModel.isInitialized) {
                viewModel.dispatch(ShellAction.ReturnHome, emitFeedback = false)
            }
        }
    }

    private val roleLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val app = application as NokiaApplication
        app.kioskController.refreshStatus()
        viewModel.setServiceMenuNotice("Статус ролей обновлён")
    }

    private val permissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        val app = application as NokiaApplication
        app.kioskController.refreshStatus()
        app.telephonyMonitor.refresh()
        app.contactsRepository.refreshAsync()
        app.callLogRepository.refreshAsync()
        app.smsRepository.refreshAsync()
        app.photosRepository.refreshAsync()
        viewModel.setServiceMenuNotice("Разрешения обновлены")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        hideSystemBars()
        volumeControlStream = AudioManager.STREAM_RING

        val app = application as NokiaApplication
        val factory = ShellViewModel.Factory(
            batteryFlow = app.batteryMonitor.state,
            networkFlow = app.telephonyMonitor.state,
            clockFlow = app.clockMonitor.state,
            contactsFlow = app.contactsRepository.state,
            callLogFlow = app.callLogRepository.state,
            smsFlow = app.smsRepository.state,
            photosFlow = app.photosRepository.state,
            speedDialStore = app.speedDialStore,
            ringerModeController = app.ringerModeController,
            flashlightController = app.flashlightController,
            volumeController = app.volumeController,
            alarmStore = app.alarmStore,
            alarmScheduler = app.alarmScheduler,
            adminPinStore = app.adminPinStore,
            kioskController = app.kioskController,
            callExecutor = { rawNumber -> app.phoneCallController.placeVoiceCall(rawNumber) },
            ussdExecutor = { code, onResult -> app.phoneCallController.sendUssd(code, onResult) },
            dataRefresher = {
                app.contactsRepository.refreshAsync()
                app.callLogRepository.refreshAsync()
                app.smsRepository.refreshAsync()
                app.photosRepository.refreshAsync()
            },
            photosRefresher = { app.photosRepository.refreshAsync() },
            contactAdder = { name, phone -> app.contactsRepository.addContact(name, phone) },
            feedback = app.shellFeedback
        )
        viewModel = ViewModelProvider(this, factory)[ShellViewModel::class.java]

        ContextCompat.registerReceiver(
            this,
            screenOffReceiver,
            IntentFilter(Intent.ACTION_SCREEN_OFF),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        screenOffReceiverRegistered = true

        lifecycle.addObserver(
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_START -> {
                        app.retainMonitors()
                    }

                    Lifecycle.Event.ON_RESUME -> {
                        keepAdminOpenOnNextStop = false
                        hideSystemBars()
                        app.contactsRepository.refreshAsync()
                        app.callLogRepository.refreshAsync()
                        app.smsRepository.refreshAsync()
                        app.photosRepository.refreshAsync()
                        viewModel.syncSilentFromSystem()
                        app.kioskController.syncLockTask(this)
                    }

                    Lifecycle.Event.ON_STOP -> {
                        val isScreenInteractive = getSystemService(PowerManager::class.java)?.isInteractive ?: true
                        val stopAction = resolveOnStopShellAction(
                            keepAdminOpenOnNextStop = keepAdminOpenOnNextStop,
                            isScreenInteractive = isScreenInteractive
                        )
                        if (stopAction == ShellAction.ReturnHome) {
                            keepAdminOpenOnNextStop = false
                        }
                        if (stopAction != null) {
                            viewModel.dispatch(stopAction, emitFeedback = false)
                        }
                        app.releaseMonitors()
                    }

                    else -> Unit
                }
            }
        )

        handleIntent(intent)

        setContent {
            NokiaShellTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()

                LaunchedEffect(Unit) {
                    viewModel.adminHostActions.collect { hostAction ->
                        handleAdminHostAction(app, hostAction)
                    }
                }

                BackHandler(enabled = true) {
                    viewModel.dispatch(ShellAction.PressSystemBack)
                }

                NokiaShellScreen(
                    state = uiState,
                    onAction = { action ->
                        viewModel.dispatch(action, emitFeedback = false)
                    },
                    onKeyTouchDown = { symbol ->
                        viewModel.emitKeyTouchFeedback(symbol)
                    },
                    getCachedPhotoBitmap = { uriString, maxDimensionPx ->
                        app.photosRepository.getCachedPreviewBitmap(uriString, maxDimensionPx)
                    },
                    loadPhotoBitmap = { uriString, maxDimensionPx ->
                        app.photosRepository.loadPreviewBitmap(uriString, maxDimensionPx)
                    },
                    onPhotoSaved = {
                        viewModel.onPhotoSavedToGallery()
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            hideSystemBars()
        }
    }

    override fun onDestroy() {
        if (screenOffReceiverRegistered) {
            try {
                unregisterReceiver(screenOffReceiver)
            } catch (_: IllegalArgumentException) {
                // Already unregistered.
            } finally {
                screenOffReceiverRegistered = false
            }
        }
        super.onDestroy()
    }

    private fun handleAdminHostAction(app: NokiaApplication, action: AdminHostAction) {
        when (action) {
            AdminHostAction.RequestDialerRole -> {
                if (app.kioskController.isDefaultDialer()) {
                    viewModel.setServiceMenuNotice("Звонилка уже назначена")
                    return
                }
                keepAdminOpenOnNextStop = true
                try {
                    roleLauncher.launch(app.kioskController.buildRequestDialerRoleIntent())
                } catch (_: ActivityNotFoundException) {
                    keepAdminOpenOnNextStop = false
                    viewModel.setServiceMenuNotice("Откройте Настройки Android")
                }
            }

            AdminHostAction.RequestHomeRole -> {
                if (app.kioskController.isDefaultLauncher()) {
                    viewModel.setServiceMenuNotice("Лаунчер уже назначен")
                    return
                }
                keepAdminOpenOnNextStop = true
                try {
                    roleLauncher.launch(app.kioskController.buildRequestHomeRoleIntent())
                } catch (_: ActivityNotFoundException) {
                    try {
                        roleLauncher.launch(Intent(Settings.ACTION_HOME_SETTINGS))
                    } catch (_: ActivityNotFoundException) {
                        keepAdminOpenOnNextStop = false
                        viewModel.setServiceMenuNotice("Откройте Настройки Android")
                    }
                }
            }

            AdminHostAction.RequestRuntimePermissions -> {
                val missing = app.kioskController.missingRuntimePermissions()
                if (missing.isEmpty()) {
                    viewModel.setServiceMenuNotice("Все права уже выданы")
                } else {
                    keepAdminOpenOnNextStop = true
                    try {
                        permissionsLauncher.launch(missing)
                    } catch (_: ActivityNotFoundException) {
                        keepAdminOpenOnNextStop = false
                        viewModel.setServiceMenuNotice("Откройте Настройки Android")
                    }
                }
            }

            AdminHostAction.RevokeRuntimePermissions -> {
                when (app.kioskController.revokeGrantedRuntimePermissions()) {
                    RevokePermissionsResult.SCHEDULED_ON_KILL -> {
                        if (app.kioskController.isDeviceOwner() && !app.kioskController.isAdminPaused) {
                            app.kioskController.pauseLockTaskForAdmin(this)
                        }
                        viewModel.setServiceMenuNotice("Отзыв прав и перезапуск...")
                        window.decorView.postDelayed(
                            {
                                finishAndRemoveTask()
                                Process.killProcess(Process.myPid())
                            },
                            350L
                        )
                    }

                    RevokePermissionsResult.NO_GRANTED_PERMISSIONS -> {
                        viewModel.setServiceMenuNotice("Права уже сняты")
                        openAppDetailsSettings(app)
                    }

                    RevokePermissionsResult.OPEN_APP_SETTINGS_FALLBACK -> {
                        viewModel.setServiceMenuNotice("Отключите права в Настройках")
                        openAppDetailsSettings(app)
                    }
                }
            }

            AdminHostAction.ToggleKioskMode -> {
                if (!app.kioskController.isDeviceOwner()) {
                    viewModel.setServiceMenuNotice("Device Owner не активен")
                } else if (app.kioskController.isAdminPaused) {
                    app.kioskController.resumeLockTask(this)
                    viewModel.setServiceMenuNotice("Киоск включён")
                } else {
                    app.kioskController.pauseLockTaskForAdmin(this)
                    viewModel.setServiceMenuNotice("Киоск на паузе")
                }
            }

            AdminHostAction.OpenAndroidSettings -> {
                if (app.kioskController.isDeviceOwner()) {
                    app.kioskController.pauseLockTaskForAdmin(this)
                }
                keepAdminOpenOnNextStop = true
                try {
                    startActivity(app.kioskController.buildSystemSettingsIntent())
                } catch (_: ActivityNotFoundException) {
                    keepAdminOpenOnNextStop = false
                    viewModel.setServiceMenuNotice("Настройки недоступны")
                }
            }
        }
    }

    private fun openAppDetailsSettings(app: NokiaApplication) {
        if (app.kioskController.isDeviceOwner()) {
            app.kioskController.pauseLockTaskForAdmin(this)
        }
        keepAdminOpenOnNextStop = true
        try {
            startActivity(app.kioskController.buildAppDetailsSettingsIntent())
        } catch (_: ActivityNotFoundException) {
            keepAdminOpenOnNextStop = false
            viewModel.setServiceMenuNotice("Настройки недоступны")
        }
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        val action = intent.action
        if (action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_HOME)) {
            viewModel.dispatch(ShellAction.ReturnHome, emitFeedback = false)
            return
        }
        if (action == Intent.ACTION_DIAL || action == Intent.ACTION_VIEW) {
            val number = intent.data
                ?.takeIf { it.scheme.equals("tel", ignoreCase = true) }
                ?.schemeSpecificPart
                .orEmpty()
            viewModel.dispatch(
                ShellAction.OpenDialerWithNumber(number),
                emitFeedback = false
            )
        }
    }
}
