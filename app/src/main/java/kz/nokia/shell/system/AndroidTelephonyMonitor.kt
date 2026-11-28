package kz.nokia.shell.system

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.telephony.ServiceState
import android.telephony.SignalStrength
import android.telephony.SubscriptionManager
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kz.nokia.shell.phone.KazakhstanPhoneUtils

/**
 * Безопасно читает имя оператора РК и уровень сигнала активной SIM через `TelephonyManager`
 * и `SubscriptionManager` с поддержкой Dual SIM и защитой от отсутствующих разрешений.
 */
class AndroidTelephonyMonitor(context: Context) {

    private val appContext = context.applicationContext
    private val baseTelephony = appContext.getSystemService(TelephonyManager::class.java)
    private val subscriptionManager = appContext.getSystemService(SubscriptionManager::class.java)

    private val _state = MutableStateFlow(NetworkState())
    val state: StateFlow<NetworkState> = _state.asStateFlow()

    private var registered = false
    private var subsListenerRegistered = false
    private var observedSubscriptionId: Int? = null
    private var observedTelephony: TelephonyManager? = null
    private var telephonyCallback: Any? = null
    private var legacyListener: Any? = null

    @Volatile
    private var latestSignalLevel: Int = 0

    @Volatile
    private var latestServiceState: Int? = null

    private val subscriptionsChangedListener =
        object : SubscriptionManager.OnSubscriptionsChangedListener() {
            override fun onSubscriptionsChanged() {
                refresh()
            }
        }

    private val broadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refresh()
        }
    }

    fun start() {
        if (!registered) {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED)
                addAction("android.intent.action.SIM_STATE_CHANGED")
                addAction(TelephonyManager.ACTION_PHONE_STATE_CHANGED)
            }
            ContextCompat.registerReceiver(
                appContext,
                broadcastReceiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED
            )
            registered = true
        }
        registerSubscriptionsListener()
        refresh()
    }

    fun stop() {
        if (registered) {
            try {
                appContext.unregisterReceiver(broadcastReceiver)
            } catch (_: IllegalArgumentException) {
                // Already unregistered.
            } finally {
                registered = false
            }
        }
        unregisterSubscriptionsListener()
        unregisterTelephonyListener()
    }

    fun refresh() {
        val activeSubId = resolveActiveSubscriptionId()
        val activeTelephony = resolveTelephonyForSubscription(activeSubId)
        rebindListenerIfNeeded(activeSubId, activeTelephony)

        if (isAirplaneModeOn()) {
            _state.value = NetworkState(
                operatorName = "Авиарежим",
                signalBars = 0,
                hasSim = hasActiveSim(activeTelephony)
            )
            return
        }

        if (activeTelephony == null) {
            _state.value = NetworkState()
            return
        }

        val simPresent = hasActiveSim(activeTelephony)
        if (!simPresent) {
            _state.value = NetworkState(
                operatorName = "Нет SIM",
                signalBars = 0,
                hasSim = false
            )
            return
        }

        val currentServiceState = latestServiceState ?: readServiceStateSafe(activeTelephony)
        val rawOperator = try {
            activeTelephony.networkOperatorName
                ?.takeIf { it.isNotBlank() }
                ?: activeTelephony.simOperatorName?.takeIf { it.isNotBlank() }
        } catch (_: SecurityException) {
            null
        }

        val bars = readSignalLevel(activeTelephony)
        _state.value = TelephonySignalMapper.resolveNetworkState(
            serviceState = currentServiceState,
            rawOperatorName = rawOperator,
            signalBars = bars,
            hasSim = true
        )
    }

    fun activeSubscriptionId(): Int = resolveActiveSubscriptionId()

    fun activeTelephonyManager(): TelephonyManager? =
        resolveTelephonyForSubscription(resolveActiveSubscriptionId())

    private fun resolveActiveSubscriptionId(): Int {
        if (!hasReadPhoneStatePermission()) {
            return SubscriptionManager.INVALID_SUBSCRIPTION_ID
        }

        return try {
            val defaultVoiceSub = SubscriptionManager.getDefaultVoiceSubscriptionId()
            when {
                defaultVoiceSub != SubscriptionManager.INVALID_SUBSCRIPTION_ID -> defaultVoiceSub
                else -> {
                    val defaultSub = SubscriptionManager.getDefaultSubscriptionId()
                    if (defaultSub != SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
                        defaultSub
                    } else {
                        @SuppressLint("MissingPermission")
                        val activeList = subscriptionManager?.activeSubscriptionInfoList
                        activeList?.firstOrNull()?.subscriptionId
                            ?: SubscriptionManager.INVALID_SUBSCRIPTION_ID
                    }
                }
            }
        } catch (_: SecurityException) {
            SubscriptionManager.INVALID_SUBSCRIPTION_ID
        }
    }

    private fun resolveTelephonyForSubscription(subId: Int): TelephonyManager? {
        val tm = baseTelephony ?: return null
        if (subId == SubscriptionManager.INVALID_SUBSCRIPTION_ID || !hasReadPhoneStatePermission()) {
            return tm
        }
        return try {
            tm.createForSubscriptionId(subId)
        } catch (_: SecurityException) {
            tm
        }
    }

    private fun hasActiveSim(tm: TelephonyManager?): Boolean {
        if (tm == null) return false
        if (hasReadPhoneStatePermission()) {
            try {
                @SuppressLint("MissingPermission")
                val subs = subscriptionManager?.activeSubscriptionInfoList
                if (!subs.isNullOrEmpty()) return true
            } catch (_: SecurityException) {
                // Fallback to simState below.
            }
        }
        return try {
            tm.simState != TelephonyManager.SIM_STATE_ABSENT &&
                tm.simState != TelephonyManager.SIM_STATE_UNKNOWN
        } catch (_: SecurityException) {
            false
        }
    }

    private fun readSignalLevel(tm: TelephonyManager): Int {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                tm.signalStrength?.let { extractSignalLevel(it) } ?: latestSignalLevel
            } else {
                latestSignalLevel
            }
        } catch (_: SecurityException) {
            latestSignalLevel
        }
    }

    @SuppressLint("MissingPermission")
    private fun readServiceStateSafe(tm: TelephonyManager): Int? {
        return try {
            tm.serviceState?.state
        } catch (_: SecurityException) {
            null
        } catch (_: RuntimeException) {
            null
        }
    }

    private fun extractSignalLevel(signalStrength: SignalStrength): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            signalStrength.level.coerceIn(0, 4)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            signalStrength.level.coerceIn(0, 4)
        } else {
            @Suppress("DEPRECATION")
            TelephonySignalMapper.mapGsmAsuToBars(signalStrength.gsmSignalStrength)
        }
    }

    private fun registerSubscriptionsListener() {
        if (subsListenerRegistered) return
        val sm = subscriptionManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                sm.addOnSubscriptionsChangedListener(appContext.mainExecutor, subscriptionsChangedListener)
            } else {
                @Suppress("DEPRECATION")
                sm.addOnSubscriptionsChangedListener(subscriptionsChangedListener)
            }
            subsListenerRegistered = true
        } catch (_: SecurityException) {
            // Безопасно продолжаем обновление через broadcast-события.
        } catch (_: RuntimeException) {
            // Игнорируем отсутствие Looper/Executor.
        }
    }

    private fun unregisterSubscriptionsListener() {
        if (!subsListenerRegistered) return
        try {
            subscriptionManager?.removeOnSubscriptionsChangedListener(subscriptionsChangedListener)
        } catch (_: RuntimeException) {
            // Ignore cleanup failure.
        } finally {
            subsListenerRegistered = false
        }
    }

    private fun isAirplaneModeOn(): Boolean {
        return try {
            Settings.Global.getInt(
                appContext.contentResolver,
                Settings.Global.AIRPLANE_MODE_ON,
                0
            ) != 0
        } catch (_: Exception) {
            false
        }
    }

    private fun hasReadPhoneStatePermission(): Boolean =
        ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED

    private fun rebindListenerIfNeeded(subId: Int, tm: TelephonyManager?) {
        if (tm == null) {
            unregisterTelephonyListener()
            return
        }
        if (observedTelephony != null && observedSubscriptionId == subId) {
            return
        }
        unregisterTelephonyListener()

        latestSignalLevel = 0
        latestServiceState = null
        observedSubscriptionId = subId
        observedTelephony = tm
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val callback = object : TelephonyCallback(),
                    TelephonyCallback.SignalStrengthsListener,
                    TelephonyCallback.ServiceStateListener {
                    override fun onSignalStrengthsChanged(signalStrength: SignalStrength) {
                        latestSignalLevel = extractSignalLevel(signalStrength)
                        refresh()
                    }

                    override fun onServiceStateChanged(serviceState: ServiceState) {
                        latestServiceState = serviceState.state
                        refresh()
                    }
                }
                tm.registerTelephonyCallback(appContext.mainExecutor, callback)
                telephonyCallback = callback
            } else {
                registerLegacyPhoneStateListener(tm)
            }
        } catch (_: SecurityException) {
            // Safe fallback: status still updates via refresh/broadcasts.
        } catch (_: IllegalStateException) {
            // Safe fallback if executor/looper unavailable.
        }
    }

    @Suppress("DEPRECATION")
    private fun registerLegacyPhoneStateListener(tm: TelephonyManager) {
        val listener = object : android.telephony.PhoneStateListener() {
            @Deprecated("Deprecated in Java")
            @Suppress("OVERRIDE_DEPRECATION")
            override fun onSignalStrengthsChanged(signalStrength: SignalStrength?) {
                if (signalStrength != null) {
                    latestSignalLevel = extractSignalLevel(signalStrength)
                }
                refresh()
            }

            @Deprecated("Deprecated in Java")
            @Suppress("OVERRIDE_DEPRECATION")
            override fun onServiceStateChanged(serviceState: ServiceState?) {
                latestServiceState = serviceState?.state
                refresh()
            }
        }
        tm.listen(
            listener,
            android.telephony.PhoneStateListener.LISTEN_SIGNAL_STRENGTHS or
                android.telephony.PhoneStateListener.LISTEN_SERVICE_STATE
        )
        legacyListener = listener
    }

    @Suppress("DEPRECATION")
    private fun unregisterTelephonyListener() {
        val tm = observedTelephony ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val callback = telephonyCallback as? TelephonyCallback
                if (callback != null) {
                    tm.unregisterTelephonyCallback(callback)
                }
            } else {
                val listener = legacyListener as? android.telephony.PhoneStateListener
                if (listener != null) {
                    tm.listen(listener, android.telephony.PhoneStateListener.LISTEN_NONE)
                }
            }
        } catch (_: Exception) {
            // Ignore cleanup errors.
        } finally {
            telephonyCallback = null
            legacyListener = null
            observedTelephony = null
            observedSubscriptionId = null
        }
    }
}
