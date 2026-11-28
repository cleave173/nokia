package kz.nokia.shell.telecom

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kz.nokia.shell.phone.KazakhstanPhoneUtils

/**
 * Интерфейс управления активным системным вызовом через `InCallService`.
 */
interface CallControlPort {
    fun answerCall()
    fun rejectOrDisconnectCall()
    fun setSpeakerEnabled(enabled: Boolean)
    fun setCallMuted(muted: Boolean)
    fun sendDtmf(symbol: Char)
}

/**
 * Центральный поток состояния текущего звонка для `CallActivity` и уведомлений.
 */
class CallStateRepository {

    private val _activeCall = MutableStateFlow<ActiveCallState?>(null)
    val activeCall: StateFlow<ActiveCallState?> = _activeCall.asStateFlow()

    @Volatile
    private var controlPort: CallControlPort? = null

    fun attachControlPort(port: CallControlPort) {
        controlPort = port
    }

    fun detachControlPort(port: CallControlPort) {
        if (controlPort === port) {
            controlPort = null
        }
    }

    fun updateCall(
        callId: String,
        rawNumber: String,
        resolvedName: String?,
        phase: CallPhase,
        connectedAtElapsedMs: Long?
    ) {
        if (phase == CallPhase.Disconnected) {
            clearIfMatches(callId)
            return
        }

        val fallbackName = KazakhstanPhoneUtils.formatForLcd(rawNumber).ifEmpty { "Неизвестный" }
        val displayName = resolvedName?.trim()?.takeIf { it.isNotEmpty() } ?: fallbackName

        _activeCall.update { current ->
            val preserveAudio = current != null && current.callId == callId
            ActiveCallState(
                callId = callId,
                rawNumber = rawNumber,
                displayName = displayName,
                phase = phase,
                connectedAtElapsedMs = connectedAtElapsedMs ?: if (preserveAudio) current?.connectedAtElapsedMs else null,
                isSpeakerOn = if (preserveAudio) current!!.isSpeakerOn else false,
                isMuted = if (preserveAudio) current!!.isMuted else false,
                dtmfDigits = if (preserveAudio) current!!.dtmfDigits else ""
            )
        }
    }

    fun updateResolvedName(callId: String, resolvedName: String?) {
        val clean = resolvedName?.trim()?.takeIf { it.isNotEmpty() } ?: return
        _activeCall.update { current ->
            if (current != null && current.callId == callId) {
                current.copy(displayName = clean)
            } else {
                current
            }
        }
    }

    fun updateAudioState(isSpeakerOn: Boolean, isMuted: Boolean) {
        _activeCall.update { current ->
            current?.copy(isSpeakerOn = isSpeakerOn, isMuted = isMuted)
        }
    }

    fun appendDtmfDigit(symbol: Char) {
        _activeCall.update { current ->
            if (current == null) null
            else current.copy(dtmfDigits = (current.dtmfDigits + symbol).takeLast(12))
        }
    }

    fun clearIfMatches(callId: String) {
        _activeCall.update { current ->
            if (current?.callId == callId) null else current
        }
    }

    fun clearAll() {
        _activeCall.value = null
    }

    fun answer() {
        controlPort?.answerCall()
    }

    fun hangupOrReject() {
        controlPort?.rejectOrDisconnectCall()
    }

    fun toggleSpeaker() {
        val current = _activeCall.value ?: return
        controlPort?.setSpeakerEnabled(!current.isSpeakerOn)
    }

    fun sendDtmf(symbol: Char) {
        val current = _activeCall.value ?: return
        if (current.phase == CallPhase.Active || current.phase == CallPhase.Dialing) {
            appendDtmfDigit(symbol)
            controlPort?.sendDtmf(symbol)
        }
    }
}
