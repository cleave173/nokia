package kz.nokia.shell.telecom

import android.telecom.Call
import android.telecom.CallAudioState
import kz.nokia.shell.phone.KazakhstanPhoneUtils

enum class CallPhase {
    Incoming,
    Dialing,
    Active,
    Holding,
    Disconnected
}

data class ActiveCallState(
    val callId: String,
    val rawNumber: String,
    val displayName: String,
    val phase: CallPhase,
    val connectedAtElapsedMs: Long? = null,
    val isSpeakerOn: Boolean = false,
    val isMuted: Boolean = false,
    val dtmfDigits: String = ""
) {
    val formattedNumber: String
        get() = KazakhstanPhoneUtils.formatForLcd(rawNumber)
}

/**
 * Форматирует длительность активного разговора в `MM:SS` (например, `00:14`).
 */
fun formatCallDuration(elapsedSeconds: Long): String {
    val safeSeconds = elapsedSeconds.coerceAtLeast(0L)
    val minutes = safeSeconds / 60L
    val seconds = safeSeconds % 60L
    return "%02d:%02d".format(minutes, seconds)
}

/**
 * Преобразует системный статус `android.telecom.Call.STATE_*` в фазу UI оболочки.
 */
fun mapTelecomStateToPhase(telecomState: Int): CallPhase = when (telecomState) {
    Call.STATE_RINGING -> CallPhase.Incoming
    Call.STATE_DIALING,
    Call.STATE_CONNECTING,
    Call.STATE_SELECT_PHONE_ACCOUNT,
    Call.STATE_PULLING_CALL -> CallPhase.Dialing
    Call.STATE_ACTIVE -> CallPhase.Active
    Call.STATE_HOLDING -> CallPhase.Holding
    Call.STATE_DISCONNECTED,
    Call.STATE_DISCONNECTING -> CallPhase.Disconnected
    else -> CallPhase.Dialing
}

/**
 * Выбор аудиомаршрута при выключении громкой связи: Bluetooth при наличии в `supportedRouteMask`.
 */
object CallAudioRouteSelector {
    @Suppress("DEPRECATION")
    fun selectNonSpeakerRoute(supportedRouteMask: Int): Int {
        return if ((supportedRouteMask and CallAudioState.ROUTE_BLUETOOTH) != 0) {
            CallAudioState.ROUTE_BLUETOOTH
        } else {
            CallAudioState.ROUTE_WIRED_OR_EARPIECE
        }
    }
}
