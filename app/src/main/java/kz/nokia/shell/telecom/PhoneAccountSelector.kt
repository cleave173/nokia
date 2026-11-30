package kz.nokia.shell.telecom

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.SubscriptionManager
import androidx.core.content.ContextCompat

internal const val TELECOM_LOG_TAG = "NokiaTelecom"

/**
 * Кандидат аккаунта вызова без привязки к Android SDK для чистого unit-тестирования.
 */
data class PhoneAccountCandidate(
    val id: String,
    val isSimSubscription: Boolean
)

/**
 * Описание активной SIM-подписки (`SubscriptionInfo`) для сопоставления с `PhoneAccountHandle`.
 */
data class ActiveSimHint(
    val subscriptionId: Int,
    val iccId: String? = null,
    val simSlotIndex: Int = Int.MAX_VALUE
)

/**
 * Чистый селектор исходящего телефонного аккаунта для Dual SIM и смешанных аккаунтов.
 */
object PhoneAccountSelector {

    fun selectPreferredAccountIndex(
        candidates: List<PhoneAccountCandidate>,
        defaultOutgoingAccountId: String? = null,
        defaultVoiceSubscriptionId: Int = -1,
        activeSims: List<ActiveSimHint> = emptyList()
    ): Int? {
        if (candidates.isEmpty()) return null

        val cleanDefaultId = defaultOutgoingAccountId?.takeIf { it.isNotBlank() }
        if (cleanDefaultId != null) {
            val defaultIdx = candidates.indexOfFirst { it.id == cleanDefaultId }
            if (defaultIdx >= 0) return defaultIdx
        }

        if (defaultVoiceSubscriptionId >= 0) {
            val defaultHint = activeSims.firstOrNull { it.subscriptionId == defaultVoiceSubscriptionId }
            findMatchingCandidateIndex(
                candidates = candidates,
                subscriptionId = defaultVoiceSubscriptionId,
                iccId = defaultHint?.iccId
            )?.let { return it }
        }

        val sortedSims = activeSims.sortedWith(
            compareBy<ActiveSimHint> { it.simSlotIndex }.thenBy { it.subscriptionId }
        )
        for (sim in sortedSims) {
            findMatchingCandidateIndex(
                candidates = candidates,
                subscriptionId = sim.subscriptionId,
                iccId = sim.iccId
            )?.let { return it }
        }

        val firstSimIdx = candidates.indexOfFirst { it.isSimSubscription }
        if (firstSimIdx >= 0) return firstSimIdx

        return 0
    }

    fun selectPreferredAccount(
        candidates: List<PhoneAccountCandidate>,
        defaultOutgoingAccountId: String? = null,
        defaultVoiceSubscriptionId: Int = -1,
        activeSims: List<ActiveSimHint> = emptyList()
    ): PhoneAccountCandidate? {
        val index = selectPreferredAccountIndex(
            candidates = candidates,
            defaultOutgoingAccountId = defaultOutgoingAccountId,
            defaultVoiceSubscriptionId = defaultVoiceSubscriptionId,
            activeSims = activeSims
        ) ?: return null
        return candidates[index]
    }

    private fun findMatchingCandidateIndex(
        candidates: List<PhoneAccountCandidate>,
        subscriptionId: Int,
        iccId: String?
    ): Int? {
        val simIdx = candidates.indexOfFirst { candidate ->
            candidate.isSimSubscription && matchesSubscription(candidate.id, subscriptionId, iccId)
        }
        if (simIdx >= 0) return simIdx

        val anyIdx = candidates.indexOfFirst { candidate ->
            matchesSubscription(candidate.id, subscriptionId, iccId)
        }
        return anyIdx.takeIf { it >= 0 }
    }

    private fun matchesSubscription(
        candidateId: String,
        subscriptionId: Int,
        iccId: String?
    ): Boolean {
        val cleanId = candidateId.trim()
        if (cleanId.isEmpty()) return false
        if (subscriptionId >= 0 && cleanId == subscriptionId.toString()) {
            return true
        }
        val cleanIccId = iccId?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        return cleanId.equals(cleanIccId, ignoreCase = true) ||
            cleanId.startsWith(cleanIccId, ignoreCase = true) ||
            cleanIccId.startsWith(cleanId, ignoreCase = true)
    }
}

/**
 * Безопасный Android-резолвер предпочтительного `PhoneAccountHandle` для Dual-SIM устройств
 * (учитывает `READ_PHONE_STATE`, `SecurityException`, системный выбор SIM и слоты 0/1).
 */
class AndroidPhoneAccountResolver(context: Context) {

    private val appContext = context.applicationContext
    private val telecomManager = appContext.getSystemService(TelecomManager::class.java)
    private val subscriptionManager = appContext.getSystemService(SubscriptionManager::class.java)

    fun resolvePreferredOutgoingAccount(
        availableHandles: List<PhoneAccountHandle>? = null
    ): PhoneAccountHandle? {
        val handles = availableHandles?.takeIf { it.isNotEmpty() }
            ?: readCallCapableAccountsSafe()
        if (handles.isEmpty()) return null

        val candidates = handles.map { handle ->
            PhoneAccountCandidate(
                id = handle.id.orEmpty(),
                isSimSubscription = readIsSimSubscriptionSafe(handle)
            )
        }

        val hasPhoneState = hasReadPhoneStatePermission()
        val defaultOutgoingId = if (hasPhoneState) readDefaultOutgoingIdSafe() else null
        val defaultVoiceSubId = if (hasPhoneState) readDefaultVoiceSubscriptionIdSafe() else -1
        val activeSims = if (hasPhoneState) readActiveSimHintsSafe() else emptyList()

        val selectedIndex = PhoneAccountSelector.selectPreferredAccountIndex(
            candidates = candidates,
            defaultOutgoingAccountId = defaultOutgoingId,
            defaultVoiceSubscriptionId = defaultVoiceSubId,
            activeSims = activeSims
        ) ?: return null

        return handles[selectedIndex]
    }

    @SuppressLint("MissingPermission")
    fun readCallCapableAccountsSafe(): List<PhoneAccountHandle> {
        val tm = telecomManager ?: return emptyList()
        if (!hasReadPhoneStatePermission()) return emptyList()
        return try {
            tm.callCapablePhoneAccounts.orEmpty()
        } catch (_: SecurityException) {
            emptyList()
        } catch (_: RuntimeException) {
            emptyList()
        }
    }

    private fun readIsSimSubscriptionSafe(handle: PhoneAccountHandle): Boolean {
        val tm = telecomManager ?: return false
        return try {
            tm.getPhoneAccount(handle)?.hasCapabilities(PhoneAccount.CAPABILITY_SIM_SUBSCRIPTION) == true
        } catch (_: SecurityException) {
            false
        } catch (_: RuntimeException) {
            false
        }
    }

    @SuppressLint("MissingPermission")
    private fun readDefaultOutgoingIdSafe(): String? {
        val tm = telecomManager ?: return null
        return try {
            tm.getDefaultOutgoingPhoneAccount(PhoneAccount.SCHEME_TEL)?.id
        } catch (_: SecurityException) {
            null
        } catch (_: RuntimeException) {
            null
        }
    }

    private fun readDefaultVoiceSubscriptionIdSafe(): Int {
        return try {
            SubscriptionManager.getDefaultVoiceSubscriptionId()
                .takeIf { it != SubscriptionManager.INVALID_SUBSCRIPTION_ID } ?: -1
        } catch (_: SecurityException) {
            -1
        } catch (_: RuntimeException) {
            -1
        }
    }

    @SuppressLint("MissingPermission")
    private fun readActiveSimHintsSafe(): List<ActiveSimHint> {
        val sm = subscriptionManager ?: return emptyList()
        return try {
            sm.activeSubscriptionInfoList.orEmpty().map { info ->
                ActiveSimHint(
                    subscriptionId = info.subscriptionId,
                    iccId = info.iccId?.takeIf { it.isNotBlank() },
                    simSlotIndex = info.simSlotIndex
                )
            }
        } catch (_: SecurityException) {
            emptyList()
        } catch (_: RuntimeException) {
            emptyList()
        }
    }

    private fun hasReadPhoneStatePermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED
    }
}
