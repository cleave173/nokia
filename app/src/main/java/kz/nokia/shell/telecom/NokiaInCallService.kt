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

    private data class TrackedCall(
        val callId: String,
        val call: Call,
        var connectedElapsedMs: Long? = null
    )

    private val trackedCalls = linkedMapOf<Call, TrackedCall>()
    private var primaryCall: Call? = null

    private val stopDtmfRunnable = Runnable {
        try {
            primaryCall?.stopDtmfTone()
        } catch (_: RuntimeException) {
            // Ignore if call already disconnected.
        }
    }

    private val callCallback = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) {
            handleCallUpdated(call, state)
        }

        override fun onDetailsChanged(call: Call, details: Call.Details) {
            handleCallUpdated(call, readTelecomState(call))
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
        trackedCalls.keys.toList().forEach { call ->
            try {
                call.unregisterCallback(callCallback)
            } catch (_: RuntimeException) {
                // Ignore cleanup failure.
            }
        }
        trackedCalls.clear()
        primaryCall = null
        val app = application as NokiaApplication
        app.callNotificationHelper.cancelCallNotification()
        app.callStateRepository.detachControlPort(this)
        app.callStateRepository.clearAll()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)

        val existing = trackedCalls[call]
        if (existing == null) {
            val state = readTelecomState(call)
            val tracked = TrackedCall(
                callId = UUID.randomUUID().toString(),
                call = call,
                connectedElapsedMs = resolveConnectedElapsedMs(call, state, null)
            )
            trackedCalls[call] = tracked
            call.registerCallback(callCallback)
        }

        val nextPrimary = selectPrimaryCall() ?: call
        primaryCall = nextPrimary
        syncPrimaryCallToRepository()

        val primaryPhase = mapTelecomStateToPhase(readTelecomState(nextPrimary))
        if (primaryPhase != CallPhase.Disconnected) {
            launchCallActivity()
        }
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        call.unregisterCallback(callCallback)
        val removed = trackedCalls.remove(call)

        val remainingPrimary = selectPrimaryCall()
        if (remainingPrimary != null) {
            primaryCall = remainingPrimary
            syncPrimaryCallToRepository()
            return
        }

        primaryCall = null
        val app = application as NokiaApplication
        app.callNotificationHelper.cancelCallNotification()
        if (removed != null) {
            app.callStateRepository.clearIfMatches(removed.callId)
        } else {
            app.callStateRepository.clearAll()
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
        val target = primaryCall ?: selectPrimaryCall() ?: return
        try {
            target.answer(VideoProfile.STATE_AUDIO_ONLY)
        } catch (_: RuntimeException) {
            // Ignore if call state changed concurrently.
        }
    }

    override fun rejectOrDisconnectCall() {
        val call = primaryCall ?: selectPrimaryCall() ?: return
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
                val supportedMask = callAudioState?.supportedRouteMask ?: 0
                CallAudioRouteSelector.selectNonSpeakerRoute(supportedMask)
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
        val call = primaryCall ?: selectPrimaryCall() ?: return
        try {
            mainHandler.removeCallbacks(stopDtmfRunnable)
            call.playDtmfTone(symbol)
            mainHandler.postDelayed(stopDtmfRunnable, DTMF_TONE_DURATION_MS)
        } catch (_: RuntimeException) {
            // Safe fallback if DTMF unsupported in current call state.
        }
    }

    private fun handleCallUpdated(call: Call, telecomState: Int) {
        val tracked = trackedCalls[call] ?: return
        tracked.connectedElapsedMs = resolveConnectedElapsedMs(
            call = call,
            telecomState = telecomState,
            existingElapsedMs = tracked.connectedElapsedMs
        )

        primaryCall = selectPrimaryCall() ?: call
        syncPrimaryCallToRepository()
    }

    private fun syncPrimaryCallToRepository() {
        val call = primaryCall ?: return
        val tracked = trackedCalls[call] ?: return
        val app = application as NokiaApplication
        val telecomState = readTelecomState(call)
        val phase = mapTelecomStateToPhase(telecomState)

        if (phase == CallPhase.Disconnected) {
            val fallback = selectPrimaryCall()
            if (fallback != null && fallback !== call) {
                primaryCall = fallback
                syncPrimaryCallToRepository()
            } else {
                app.callNotificationHelper.cancelCallNotification()
                app.callStateRepository.clearIfMatches(tracked.callId)
            }
            return
        }

        tracked.connectedElapsedMs = resolveConnectedElapsedMs(
            call = call,
            telecomState = telecomState,
            existingElapsedMs = tracked.connectedElapsedMs
        )

        val rawNumber = call.details?.handle?.schemeSpecificPart.orEmpty()
        val callerDisplay = call.details?.callerDisplayName?.takeIf { it.isNotBlank() }
        val cachedName = app.contactsRepository.findCachedContactName(rawNumber) ?: callerDisplay

        app.callStateRepository.updateCall(
            callId = tracked.callId,
            rawNumber = rawNumber,
            resolvedName = cachedName,
            phase = phase,
            connectedAtElapsedMs = tracked.connectedElapsedMs
        )

        app.callStateRepository.activeCall.value?.let { currentState ->
            app.callNotificationHelper.showCallNotification(currentState)
        }

        if (rawNumber.isNotBlank()) {
            serviceScope.launch {
                val resolved = app.contactsRepository.resolveContactName(rawNumber)
                if (!resolved.isNullOrBlank()) {
                    app.callStateRepository.updateResolvedName(tracked.callId, resolved)
                    app.callStateRepository.activeCall.value?.let { updated ->
                        app.callNotificationHelper.showCallNotification(updated)
                    }
                }
            }
        }
    }

    private fun selectPrimaryCall(): Call? {
        val activeTracked = trackedCalls.values.map { it.call to mapTelecomStateToPhase(readTelecomState(it.call)) }
            .filter { (_, phase) -> phase != CallPhase.Disconnected }
        if (activeTracked.isEmpty()) return null

        activeTracked.firstOrNull { (_, phase) -> phase == CallPhase.Incoming }?.let { return it.first }
        primaryCall?.let { current ->
            val currentPhase = activeTracked.firstOrNull { it.first === current }?.second
            if (currentPhase == CallPhase.Active || currentPhase == CallPhase.Dialing) {
                return current
            }
        }
        return activeTracked.firstOrNull { (_, phase) -> phase == CallPhase.Active || phase == CallPhase.Dialing }?.first
            ?: activeTracked.firstOrNull { (_, phase) -> phase == CallPhase.Holding }?.first
            ?: activeTracked.first().first
    }

    private fun resolveConnectedElapsedMs(
        call: Call,
        telecomState: Int,
        existingElapsedMs: Long?
    ): Long? {
        if (existingElapsedMs != null) return existingElapsedMs
        val phase = mapTelecomStateToPhase(telecomState)
        if (phase != CallPhase.Active) return null

        val connectTimeWallMs = call.details?.connectTimeMillis ?: 0L
        return if (connectTimeWallMs > 0L) {
            val elapsedSinceConnect = (System.currentTimeMillis() - connectTimeWallMs).coerceAtLeast(0L)
            (SystemClock.elapsedRealtime() - elapsedSinceConnect).coerceAtLeast(0L)
        } else {
            SystemClock.elapsedRealtime()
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
