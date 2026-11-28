package kz.nokia.shell.telecom

import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService
import android.telecom.VideoProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kz.nokia.shell.CallActivity
import kz.nokia.shell.NokiaApplication
import java.util.UUID

/**
 * Системный `InCallService` (для `RoleManager.ROLE_DIALER`) без перехвата системного рингтона Samsung.
 */
class NokiaInCallService : InCallService(), CallControlPort {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var currentCall: Call? = null
    private var currentCallId: String? = null
    private var connectedElapsedMs: Long? = null

    private val stopDtmfRunnable = Runnable {
        try {
            currentCall?.stopDtmfTone()
        } catch (_: RuntimeException) {
            // Ignore if call already disconnected.
        }
    }

    private val callCallback = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) {
            syncCallToRepository(call, state)
        }

        override fun onDetailsChanged(call: Call, details: Call.Details) {
            syncCallToRepository(call, readTelecomState(call))
        }
    }

    override fun onCreate() {
        super.onCreate()
        val app = application as NokiaApplication
        app.callStateRepository.attachControlPort(this)
        app.contactsRepository.refreshAsync()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(stopDtmfRunnable)
        currentCall?.unregisterCallback(callCallback)
        currentCall = null
        currentCallId = null
        val app = application as NokiaApplication
        app.callNotificationHelper.cancelCallNotification()
        app.callStateRepository.detachControlPort(this)
        app.callStateRepository.clearAll()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)

        currentCall?.unregisterCallback(callCallback)
        val callId = UUID.randomUUID().toString()
        currentCall = call
        currentCallId = callId
        connectedElapsedMs = null

        call.registerCallback(callCallback)
        val state = readTelecomState(call)
        syncCallToRepository(call, state)

        val phase = mapTelecomStateToPhase(state)
        if (phase != CallPhase.Disconnected) {
            launchCallActivity()
        }
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        call.unregisterCallback(callCallback)
        if (currentCall === call) {
            val removedId = currentCallId
            currentCall = null
            currentCallId = null
            connectedElapsedMs = null

            val remaining = calls.firstOrNull { readTelecomState(it) != Call.STATE_DISCONNECTED }
            if (remaining != null) {
                onCallAdded(remaining)
            } else {
                val app = application as NokiaApplication
                app.callNotificationHelper.cancelCallNotification()
                if (removedId != null) {
                    app.callStateRepository.clearIfMatches(removedId)
                } else {
                    app.callStateRepository.clearAll()
                }
            }
        }
    }

    @Deprecated("Deprecated in Java")
    @Suppress("OVERRIDE_DEPRECATION", "DEPRECATION")
    override fun onCallAudioStateChanged(audioState: CallAudioState?) {
        super.onCallAudioStateChanged(audioState)
        if (audioState == null) return
        val app = application as NokiaApplication
        val isSpeaker = audioState.route == CallAudioState.ROUTE_SPEAKER
        app.callStateRepository.updateAudioState(
            isSpeakerOn = isSpeaker,
            isMuted = audioState.isMuted
        )
    }

    override fun answerCall() {
        try {
            currentCall?.answer(VideoProfile.STATE_AUDIO_ONLY)
        } catch (_: RuntimeException) {
            // Ignore if call state changed concurrently.
        }
    }

    override fun rejectOrDisconnectCall() {
        val call = currentCall ?: return
        try {
            val state = readTelecomState(call)
            if (state == Call.STATE_RINGING) {
                call.reject(false, null)
            } else {
                call.disconnect()
            }
        } catch (_: RuntimeException) {
            // Ignore if call already removed.
        }
    }

    @Suppress("DEPRECATION")
    override fun setSpeakerEnabled(enabled: Boolean) {
        try {
            val targetRoute = if (enabled) {
                CallAudioState.ROUTE_SPEAKER
            } else {
                CallAudioState.ROUTE_WIRED_OR_EARPIECE
            }
            setAudioRoute(targetRoute)
        } catch (_: RuntimeException) {
            // Safe fallback if audio route unavailable.
        }
    }

    override fun setCallMuted(muted: Boolean) {
        try {
            @Suppress("DEPRECATION")
            setMuted(muted)
        } catch (_: RuntimeException) {
            // Safe fallback.
        }
    }

    override fun sendDtmf(symbol: Char) {
        val call = currentCall ?: return
        try {
            mainHandler.removeCallbacks(stopDtmfRunnable)
            call.playDtmfTone(symbol)
            mainHandler.postDelayed(stopDtmfRunnable, DTMF_TONE_DURATION_MS)
        } catch (_: RuntimeException) {
            // Safe fallback if DTMF unsupported in current call state.
        }
    }

    private fun syncCallToRepository(call: Call, telecomState: Int) {
        val app = application as NokiaApplication
        val callId = currentCallId ?: return
        val phase = mapTelecomStateToPhase(telecomState)

        if (phase == CallPhase.Disconnected) {
            app.callNotificationHelper.cancelCallNotification()
            app.callStateRepository.clearIfMatches(callId)
            return
        }

        if (phase == CallPhase.Active && connectedElapsedMs == null) {
            connectedElapsedMs = SystemClock.elapsedRealtime()
        }

        val rawNumber = call.details?.handle?.schemeSpecificPart.orEmpty()
        val callerDisplay = call.details?.callerDisplayName?.takeIf { it.isNotBlank() }
        val cachedName = app.contactsRepository.findCachedContactName(rawNumber) ?: callerDisplay

        app.callStateRepository.updateCall(
            callId = callId,
            rawNumber = rawNumber,
            resolvedName = cachedName,
            phase = phase,
            connectedAtElapsedMs = connectedElapsedMs
        )

        app.callStateRepository.activeCall.value?.let { currentState ->
            app.callNotificationHelper.showCallNotification(currentState)
        }

        if (rawNumber.isNotBlank()) {
            serviceScope.launch {
                val resolved = app.contactsRepository.resolveContactName(rawNumber)
                if (!resolved.isNullOrBlank()) {
                    app.callStateRepository.updateResolvedName(callId, resolved)
                    app.callStateRepository.activeCall.value?.let { updated ->
                        app.callNotificationHelper.showCallNotification(updated)
                    }
                }
            }
        }
    }

    private fun launchCallActivity() {
        val intent = Intent(this, CallActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        try {
            startActivity(intent)
        } catch (_: RuntimeException) {
            // Android 15 background launch restriction fallback relies on FullScreenIntent notification.
        }
    }

    private fun readTelecomState(call: Call): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            call.details?.state ?: Call.STATE_NEW
        } else {
            @Suppress("DEPRECATION")
            call.state
        }
    }

    private companion object {
        const val DTMF_TONE_DURATION_MS = 180L
    }
}
