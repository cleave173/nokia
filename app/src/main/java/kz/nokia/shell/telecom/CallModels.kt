package kz.nokia.shell.telecom

import android.os.Build
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.CallEndpoint
import androidx.annotation.RequiresApi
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
 * Определяет, должен ли удерживаться `PROXIMITY_SCREEN_OFF_WAKE_LOCK` для текущего вызова:
 * только при наборе/разговоре у уха (громкая связь выключена).
 */
fun shouldHoldProximityWakeLock(call: ActiveCallState?): Boolean {
    return call != null &&
        (call.phase == CallPhase.Dialing || call.phase == CallPhase.Active) &&
        !call.isSpeakerOn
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
 * Выбор аудиомаршрута и `CallEndpoint` для громкой связи и возврата к разговорному/гарнитурному выводу.
 */
object CallAudioRouteSelector {
    const val ENDPOINT_TYPE_EARPIECE = 1
    const val ENDPOINT_TYPE_BLUETOOTH = 2
    const val ENDPOINT_TYPE_WIRED_HEADSET = 3
    const val ENDPOINT_TYPE_SPEAKER = 4

    @Suppress("DEPRECATION")
    fun selectNonSpeakerRoute(supportedRouteMask: Int): Int {
        return if ((supportedRouteMask and CallAudioState.ROUTE_BLUETOOTH) != 0) {
            CallAudioState.ROUTE_BLUETOOTH
        } else {
            CallAudioState.ROUTE_WIRED_OR_EARPIECE
        }
    }

    /**
     * Выбирает целевой `CallEndpoint.TYPE_*` для Android 14+ (`TYPE_SPEAKER` либо приоритет
     * `TYPE_BLUETOOTH -> TYPE_WIRED_HEADSET -> TYPE_EARPIECE`).
     */
    fun selectTargetEndpointType(
        speakerOn: Boolean,
        availableEndpointTypes: Collection<Int>
    ): Int? {
        if (speakerOn) {
            return if (ENDPOINT_TYPE_SPEAKER in availableEndpointTypes) {
                ENDPOINT_TYPE_SPEAKER
            } else {
                null
            }
        }
        return when {
            ENDPOINT_TYPE_BLUETOOTH in availableEndpointTypes -> ENDPOINT_TYPE_BLUETOOTH
            ENDPOINT_TYPE_WIRED_HEADSET in availableEndpointTypes -> ENDPOINT_TYPE_WIRED_HEADSET
            ENDPOINT_TYPE_EARPIECE in availableEndpointTypes -> ENDPOINT_TYPE_EARPIECE
            else -> null
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    fun selectTargetCallEndpoint(
        speakerOn: Boolean,
        availableEndpoints: List<CallEndpoint>
    ): CallEndpoint? {
        val targetType = selectTargetEndpointType(
            speakerOn = speakerOn,
            availableEndpointTypes = availableEndpoints.map { it.endpointType }
        ) ?: return null
        return availableEndpoints.firstOrNull { it.endpointType == targetType }
    }

    /**
     * Возвращает состояние громкой связи с учётом оптимистичного выбора пользователя [desiredSpeakerOn].
     */
    fun resolveEffectiveSpeakerOn(
        desiredSpeakerOn: Boolean?,
        actualSpeakerOn: Boolean
    ): Boolean = desiredSpeakerOn ?: actualSpeakerOn
}

enum class CallScreenKey {
    LEFT_SOFT,
    RIGHT_SOFT,
    LONG_RIGHT_SOFT,
    OK,
    GREEN_CALL,
    RED_HANGUP,
    UP,
    DOWN
}

enum class CallKeyCommand {
    ANSWER,
    HANGUP_OR_REJECT,
    TOGGLE_SPEAKER,
    VOLUME_UP,
    VOLUME_DOWN,
    NONE
}

/**
 * Определяет действие аппаратной кнопки на экране звонка: во время исходящего вызова и разговора
 * (`phase != CallPhase.Incoming`) сброс выполняется только красной кнопкой (`RED_HANGUP`),
 * а правая софт-кнопка и `OK` отключены для предотвращения случайных нажатий.
 */
fun resolveCallKeyCommand(phase: CallPhase, key: CallScreenKey): CallKeyCommand {
    val isIncoming = phase == CallPhase.Incoming
    return when (key) {
        CallScreenKey.LEFT_SOFT -> if (isIncoming) CallKeyCommand.ANSWER else CallKeyCommand.TOGGLE_SPEAKER
        CallScreenKey.RIGHT_SOFT,
        CallScreenKey.LONG_RIGHT_SOFT -> if (isIncoming) CallKeyCommand.HANGUP_OR_REJECT else CallKeyCommand.NONE
        CallScreenKey.OK -> if (isIncoming) CallKeyCommand.ANSWER else CallKeyCommand.NONE
        CallScreenKey.GREEN_CALL -> if (isIncoming) CallKeyCommand.ANSWER else CallKeyCommand.NONE
        CallScreenKey.RED_HANGUP -> CallKeyCommand.HANGUP_OR_REJECT
        CallScreenKey.UP -> if (!isIncoming) CallKeyCommand.VOLUME_UP else CallKeyCommand.NONE
        CallScreenKey.DOWN -> if (!isIncoming) CallKeyCommand.VOLUME_DOWN else CallKeyCommand.NONE
    }
}
