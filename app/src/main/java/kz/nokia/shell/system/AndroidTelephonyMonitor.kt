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
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Безопасно читает имя оператора РК и уровень сигнала одной или двух активных SIM
 * через `TelephonyManager` и `SubscriptionManager` с защитой от отсутствующих разрешений.
 */
class AndroidTelephonyMonitor(context: Context) {

    private val appContext = context.applicationContext
    private val baseTelephony = appContext.getSystemService(TelephonyManager::class.java)
    private val subscriptionManager = appContext.getSystemService(SubscriptionManager::class.java)

    private val _state = MutableStateFlow(NetworkState())
    val state: StateFlow<NetworkState> = _state.asStateFlow()

    private class ObservedSimBinding(
        val subscriptionId: Int,
        val telephony: TelephonyManager,
        var callback: Any? = null,
        var legacyListener: Any? = null,
        @Volatile var latestSignalLevel: Int = 0,
        @Volatile var latestServiceState: Int? = null
    )

    private val bindingsLock = Any()
    private val observedBindings = linkedMapOf<Int, ObservedSimBinding>()

    @Volatile
    private var registered = false
    private var subsListenerRegistered = false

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
        registered = false
        try {
            appContext.unregisterReceiver(broadcastReceiver)
        } catch (_: IllegalArgumentException) {
            // Already unregistered.
        }
        unregisterSubscriptionsListener()
        clearAllBindings()
    }

    fun refresh() {
        val activeSubs = readSortedActiveSubscriptions()
        val primarySubId = resolveActiveSubscriptionId(activeSubs)
        val primaryTelephony = resolveTelephonyForSubscription(primarySubId)

        val desiredTargets = buildList {
            if (activeSubs.isNotEmpty()) {
                activeSubs.take(MAX_TRACKED_SIM_SLOTS).forEach { info ->
                    resolveTelephonyForSubscription(info.subscriptionId)?.let { tm ->
                        add(info.subscriptionId to tm)
                    }
                }
            } else if (primaryTelephony != null) {
                add(primarySubId to primaryTelephony)
            }
        }
        if (registered) {
            syncBindings(desiredTargets)
        }

        val hasAnySim = activeSubs.isNotEmpty() || hasActiveSim(primaryTelephony, activeSubs)
        if (isAirplaneModeOn()) {
            _state.value = NetworkState(
                operatorName = "Авиарежим",
                signalBars = 0,
                hasSim = hasAnySim,
                simSlots = emptyList()
            )
            return
        }

        if (hasReadPhoneStatePermission() && activeSubs.size >= MAX_TRACKED_SIM_SLOTS) {
            val twoSubs = activeSubs.take(MAX_TRACKED_SIM_SLOTS)
            var primarySlotNumber: Int? = null
            val slots = twoSubs.mapIndexed { index, info ->
                val slotNumber = if (info.simSlotIndex >= 0) info.simSlotIndex + 1 else index + 1
                if (info.subscriptionId == primarySubId) {
                    primarySlotNumber = slotNumber
                }
                val binding = synchronized(bindingsLock) { observedBindings[info.subscriptionId] }
                val tm = binding?.telephony ?: resolveTelephonyForSubscription(info.subscriptionId)
                val cachedSignal = binding?.latestSignalLevel ?: 0
                val cachedServiceState = binding?.latestServiceState
                val currentServiceState = cachedServiceState ?: tm?.let { readServiceStateSafe(it) }
                val rawOperator = readOperatorNameSafe(
                    tm = tm,
                    fallbackCarrierName = info.carrierName?.toString()
                )
                val bars = if (tm != null) readSignalLevel(tm, cachedSignal) else cachedSignal
                TelephonySignalMapper.resolveSimSlotState(
                    slotNumber = slotNumber,
                    serviceState = currentServiceState,
                    rawOperatorName = rawOperator,
                    signalBars = bars
                )
            }
            _state.value = TelephonySignalMapper.resolveDualSimNetworkState(
                slots = slots,
                primarySlotNumber = primarySlotNumber
            )
            return
        }

        if (primaryTelephony == null) {
            _state.value = NetworkState()
            return
        }

        val simPresent = hasActiveSim(primaryTelephony, activeSubs)
        if (!simPresent) {
            _state.value = NetworkState(
                operatorName = "Нет SIM",
                signalBars = 0,
                hasSim = false
            )
            return
        }

        val binding = synchronized(bindingsLock) { observedBindings[primarySubId] }
        val cachedSignal = binding?.latestSignalLevel ?: 0
        val currentServiceState = binding?.latestServiceState ?: readServiceStateSafe(primaryTelephony)
        val rawOperator = readOperatorNameSafe(
            tm = primaryTelephony,
            fallbackCarrierName = activeSubs.firstOrNull { it.subscriptionId == primarySubId }
                ?.carrierName
                ?.toString()
        )
        val bars = readSignalLevel(primaryTelephony, cachedSignal)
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

    @SuppressLint("MissingPermission")
    private fun readSortedActiveSubscriptions(): List<SubscriptionInfo> {
        if (!hasReadPhoneStatePermission()) return emptyList()
        return try {
            subscriptionManager?.activeSubscriptionInfoList
                .orEmpty()
                .sortedWith(compareBy<SubscriptionInfo>({ it.simSlotIndex }, { it.subscriptionId }))
        } catch (_: SecurityException) {
            emptyList()
        } catch (_: RuntimeException) {
            emptyList()
        }
    }

    private fun resolveActiveSubscriptionId(
        preloadedSubs: List<SubscriptionInfo>? = null
    ): Int {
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
                        val activeList = preloadedSubs ?: readSortedActiveSubscriptions()
                        activeList.firstOrNull()?.subscriptionId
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

    private fun hasActiveSim(
        tm: TelephonyManager?,
        preloadedSubs: List<SubscriptionInfo>? = null
    ): Boolean {
        if (tm == null) return false
        if (hasReadPhoneStatePermission()) {
            val subs = preloadedSubs ?: readSortedActiveSubscriptions()
            if (subs.isNotEmpty()) return true
        }
        return try {
            tm.simState != TelephonyManager.SIM_STATE_ABSENT &&
                tm.simState != TelephonyManager.SIM_STATE_UNKNOWN
        } catch (_: SecurityException) {
            false
        }
    }

    private fun readOperatorNameSafe(
        tm: TelephonyManager?,
        fallbackCarrierName: String? = null
    ): String? {
        val fromTelephony = try {
            tm?.networkOperatorName
                ?.takeIf { it.isNotBlank() }
                ?: tm?.simOperatorName?.takeIf { it.isNotBlank() }
        } catch (_: SecurityException) {
            null
        }
        return fromTelephony ?: fallbackCarrierName?.takeIf { it.isNotBlank() }
    }

    private fun readSignalLevel(tm: TelephonyManager, fallbackLevel: Int): Int {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                tm.signalStrength?.let { extractSignalLevel(it) } ?: fallbackLevel
            } else {
                fallbackLevel
            }
        } catch (_: SecurityException) {
            fallbackLevel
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

    private fun syncBindings(desiredTargets: List<Pair<Int, TelephonyManager>>) {
        val desiredBySubId = linkedMapOf<Int, TelephonyManager>().apply {
            desiredTargets.forEach { (subId, tm) -> put(subId, tm) }
        }
        val toRegister = mutableListOf<ObservedSimBinding>()
        val toUnregister = mutableListOf<ObservedSimBinding>()

        synchronized(bindingsLock) {
            val existingKeys = observedBindings.keys.toList()
            for (subId in existingKeys) {
                if (subId !in desiredBySubId) {
                    observedBindings.remove(subId)?.let { toUnregister += it }
                }
            }
            for ((subId, tm) in desiredBySubId) {
                if (subId !in observedBindings) {
                    val binding = ObservedSimBinding(subscriptionId = subId, telephony = tm)
                    observedBindings[subId] = binding
                    toRegister += binding
                }
            }
        }

        toUnregister.forEach { unregisterBinding(it) }
        toRegister.forEach { registerBinding(it) }
    }

    private fun clearAllBindings() {
        val toUnregister = synchronized(bindingsLock) {
            observedBindings.values.toList().also {
                observedBindings.clear()
            }
        }
        toUnregister.forEach { unregisterBinding(it) }
    }

    private fun registerBinding(binding: ObservedSimBinding) {
        val tm = binding.telephony
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val callback = object : TelephonyCallback(),
                    TelephonyCallback.SignalStrengthsListener,
                    TelephonyCallback.ServiceStateListener {
                    override fun onSignalStrengthsChanged(signalStrength: SignalStrength) {
                        binding.latestSignalLevel = extractSignalLevel(signalStrength)
                        refresh()
                    }

                    override fun onServiceStateChanged(serviceState: ServiceState) {
                        binding.latestServiceState = serviceState.state
                        refresh()
                    }
                }
                tm.registerTelephonyCallback(appContext.mainExecutor, callback)
                binding.callback = callback
            } else {
                registerLegacyPhoneStateListener(binding)
            }
        } catch (_: SecurityException) {
            // Safe fallback: status still updates via refresh/broadcasts.
        } catch (_: IllegalStateException) {
            // Safe fallback if executor/looper unavailable.
        }
    }

    @Suppress("DEPRECATION")
    private fun registerLegacyPhoneStateListener(binding: ObservedSimBinding) {
        val listener = object : android.telephony.PhoneStateListener() {
            @Deprecated("Deprecated in Java")
            @Suppress("OVERRIDE_DEPRECATION")
            override fun onSignalStrengthsChanged(signalStrength: SignalStrength?) {
                if (signalStrength != null) {
                    binding.latestSignalLevel = extractSignalLevel(signalStrength)
                }
                refresh()
            }

            @Deprecated("Deprecated in Java")
            @Suppress("OVERRIDE_DEPRECATION")
            override fun onServiceStateChanged(serviceState: ServiceState?) {
                binding.latestServiceState = serviceState?.state
                refresh()
            }
        }
        binding.telephony.listen(
            listener,
            android.telephony.PhoneStateListener.LISTEN_SIGNAL_STRENGTHS or
                android.telephony.PhoneStateListener.LISTEN_SERVICE_STATE
        )
        binding.legacyListener = listener
    }

    @Suppress("DEPRECATION")
    private fun unregisterBinding(binding: ObservedSimBinding) {
        val tm = binding.telephony
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val callback = binding.callback as? TelephonyCallback
                if (callback != null) {
                    tm.unregisterTelephonyCallback(callback)
                }
            } else {
                val listener = binding.legacyListener as? android.telephony.PhoneStateListener
                if (listener != null) {
                    tm.listen(listener, android.telephony.PhoneStateListener.LISTEN_NONE)
                }
            }
        } catch (_: Exception) {
            // Ignore cleanup errors.
        } finally {
            binding.callback = null
            binding.legacyListener = null
        }
    }

    private companion object {
        const val MAX_TRACKED_SIM_SLOTS = 2
    }
}
