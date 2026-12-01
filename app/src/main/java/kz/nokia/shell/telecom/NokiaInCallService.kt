package kz.nokia.shell.telecom

import android.app.KeyguardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.OutcomeReceiver
import android.os.Parcelable
import android.os.PowerManager
import android.os.SystemClock
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.CallEndpoint
import android.telecom.CallEndpointException
import android.telecom.InCallService
import android.telecom.PhoneAccountHandle
import android.telecom.PhoneAccountSuggestion
import android.telecom.VideoProfile
import android.util.Log
import androidx.annotation.RequiresApi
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
        var connectedElapsedMs: Long? = null,
        var phoneAccountSelectedOnce: Boolean = false,
        var disconnectedLocally: Boolean = false,
        var disconnectLogged: Boolean = false
    )

    private val trackedCalls = linkedMapOf<Call, TrackedCall>()
    private var primaryCall: Call? = null

    @Volatile
    private var desiredSpeakerOn: Boolean? = null
    private var availableCallEndpoints: List<CallEndpoint> = emptyList()
    private var currentCallEndpoint: CallEndpoint? = null
    private var currentMuted: Boolean = false
    private var speakerApplyInFlight: Boolean = false
    private var lastObservedPrimaryPhase: CallPhase? = null
    private var speakerReapplyCountForPhase: Int = 0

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
        resetAudioRoutingState()
        val app = application as NokiaApplication
        app.proximityController.release()
        app.volumeController.stopIncomingCallVibration()
        app.callNotificationHelper.cancelCallNotification()
        app.callStateRepository.detachControlPort(this)
        app.callStateRepository.clearAll()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)

        val state = readTelecomState(call)
        var tracked = trackedCalls[call]
        Log.i(TELECOM_LOG_TAG, "onCallAdded: telecomState=$state, existing=${tracked != null}")
        if (tracked == null) {
            tracked = TrackedCall(
                callId = UUID.randomUUID().toString(),
                call = call,
                connectedElapsedMs = resolveConnectedElapsedMs(call, state, null)
            )
            trackedCalls[call] = tracked
            call.registerCallback(callCallback)
        }

        val viable = maybeSelectPhoneAccount(call, tracked, state)
        val nextPrimary = selectPrimaryCall() ?: if (viable) call else null
        primaryCall = nextPrimary
        if (nextPrimary != null) {
            syncPrimaryCallToRepository()
            val primaryPhase = mapTelecomStateToPhase(readTelecomState(nextPrimary))
            if (viable && primaryPhase != CallPhase.Disconnected) {
                launchCallActivity()
            }
        }
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        call.unregisterCallback(callCallback)
        val removed = trackedCalls.remove(call)
        logDisconnectCauseIfPresent("onCallRemoved", call, removed)
        Log.i(TELECOM_LOG_TAG, "onCallRemoved: remaining=${trackedCalls.size}")

        val app = application as NokiaApplication
        if (!hasAnyIncomingCall()) {
            app.volumeController.stopIncomingCallVibration()
        }

        val remainingPrimary = selectPrimaryCall()
        if (remainingPrimary != null) {
            primaryCall = remainingPrimary
            syncPrimaryCallToRepository()
            return
        }

        primaryCall = null
        resetAudioRoutingState()
        app.proximityController.release()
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
        currentMuted = audioState.isMuted
        val actualSpeaker = if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            currentCallEndpoint != null
        ) {
            isEndpointSpeaker(currentCallEndpoint)
        } else {
            audioState.route == CallAudioState.ROUTE_SPEAKER
        }
        handleSystemAudioStateUpdated(actualSpeaker = actualSpeaker, isMuted = currentMuted)
    }

    override fun onAvailableCallEndpointsChanged(availableEndpoints: List<CallEndpoint>) {
        super.onAvailableCallEndpointsChanged(availableEndpoints)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
        availableCallEndpoints = availableEndpoints
        maybeReapplyDesiredSpeakerOnEvent()
    }

    override fun onCallEndpointChanged(callEndpoint: CallEndpoint) {
        super.onCallEndpointChanged(callEndpoint)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
        currentCallEndpoint = callEndpoint
        val actualSpeaker = isEndpointSpeaker(callEndpoint)
        handleSystemAudioStateUpdated(actualSpeaker = actualSpeaker, isMuted = currentMuted)
        maybeReapplyDesiredSpeakerOnEvent()
    }

    override fun onMuteStateChanged(isMuted: Boolean) {
        super.onMuteStateChanged(isMuted)
        currentMuted = isMuted
        val app = application as NokiaApplication
        val currentSpeaker = app.callStateRepository.activeCall.value?.isSpeakerOn ?: isActualSpeakerOn()
        app.callStateRepository.updateAudioState(isSpeakerOn = currentSpeaker, isMuted = isMuted)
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

    override fun setSpeakerEnabled(enabled: Boolean) {
        desiredSpeakerOn = enabled
        speakerReapplyCountForPhase = 0
        val app = application as NokiaApplication
        app.callStateRepository.updateAudioState(
            isSpeakerOn = enabled,
            isMuted = currentMuted
        )
        app.proximityController.updateForCall(app.callStateRepository.activeCall.value)
        applyDesiredSpeakerRoute(enabled)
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
        Log.i(TELECOM_LOG_TAG, "handleCallUpdated: telecomState=$telecomState")
        if (telecomState == Call.STATE_DISCONNECTED) {
            logDisconnectCauseIfPresent("onStateChanged", call, tracked)
        }
        if (!maybeSelectPhoneAccount(call, tracked, telecomState)) {
            val remainingPrimary = selectPrimaryCall()
            primaryCall = remainingPrimary
            if (remainingPrimary != null) {
                syncPrimaryCallToRepository()
            } else {
                val app = application as NokiaApplication
                resetAudioRoutingState()
                app.proximityController.release()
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

        primaryCall = selectPrimaryCall() ?: call
        syncPrimaryCallToRepository()
    }

    private fun maybeSelectPhoneAccount(
        call: Call,
        tracked: TrackedCall,
        telecomState: Int
    ): Boolean {
        if (telecomState != Call.STATE_SELECT_PHONE_ACCOUNT || tracked.phoneAccountSelectedOnce) {
            return !tracked.disconnectedLocally
        }

        val app = application as NokiaApplication
        val availableHandles = readAvailablePhoneAccounts(call, app.phoneAccountResolver)
        val selectedHandle = app.phoneAccountResolver.resolvePreferredOutgoingAccount(availableHandles)

        if (selectedHandle == null) {
            tracked.phoneAccountSelectedOnce = true
            tracked.disconnectedLocally = true
            Log.w(
                TELECOM_LOG_TAG,
                "STATE_SELECT_PHONE_ACCOUNT: no accounts available (candidates=${availableHandles.size}), disconnecting"
            )
            try {
                call.disconnect()
            } catch (e: RuntimeException) {
                Log.w(TELECOM_LOG_TAG, "disconnect after empty accounts failed: ${e.javaClass.simpleName}")
            }
            return false
        }

        tracked.phoneAccountSelectedOnce = true
        Log.i(
            TELECOM_LOG_TAG,
            "STATE_SELECT_PHONE_ACCOUNT: selecting phone account (candidates=${availableHandles.size})"
        )
        try {
            call.phoneAccountSelected(selectedHandle, false)
        } catch (e: RuntimeException) {
            Log.w(TELECOM_LOG_TAG, "phoneAccountSelected failed: ${e.javaClass.simpleName}")
        }
        return true
    }

    private fun readAvailablePhoneAccounts(
        call: Call,
        resolver: AndroidPhoneAccountResolver
    ): List<PhoneAccountHandle> {
        val details = call.details
        val fromExtras = extractParcelableAccounts(details?.intentExtras)
            ?: extractParcelableAccounts(details?.extras)
        if (!fromExtras.isNullOrEmpty()) return fromExtras
        return resolver.readCallCapableAccountsSafe()
    }

    private fun extractParcelableAccounts(bundle: Bundle?): List<PhoneAccountHandle>? {
        if (bundle == null) return null
        return try {
            @Suppress("DEPRECATION")
            val directAccounts = readParcelableList(
                bundle = bundle,
                key = Call.AVAILABLE_PHONE_ACCOUNTS,
                clazz = PhoneAccountHandle::class.java
            )
            if (!directAccounts.isNullOrEmpty()) return directAccounts

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val suggestions = readParcelableList(
                    bundle = bundle,
                    key = Call.EXTRA_SUGGESTED_PHONE_ACCOUNTS,
                    clazz = PhoneAccountSuggestion::class.java
                )
                return suggestions
                    ?.mapNotNull { it.phoneAccountHandle }
                    ?.takeIf { it.isNotEmpty() }
            }
            null
        } catch (_: RuntimeException) {
            null
        }
    }

    private fun <T : Parcelable> readParcelableList(
        bundle: Bundle,
        key: String,
        clazz: Class<T>
    ): List<T>? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            bundle.getParcelableArrayList(key, clazz)
        } else {
            @Suppress("DEPRECATION")
            bundle.getParcelableArrayList(key)
        }
    }

    private fun syncPrimaryCallToRepository() {
        val call = primaryCall ?: return
        val tracked = trackedCalls[call] ?: return
        val app = application as NokiaApplication
        val telecomState = readTelecomState(call)
        val phase = mapTelecomStateToPhase(telecomState)
        Log.i(TELECOM_LOG_TAG, "syncPrimaryCall: telecomState=$telecomState, phase=$phase")

        if (tracked.disconnectedLocally || phase == CallPhase.Disconnected) {
            if (!hasAnyIncomingCall()) {
                app.volumeController.stopIncomingCallVibration()
            }
            val fallback = selectPrimaryCall()
            if (fallback != null && fallback !== call) {
                primaryCall = fallback
                syncPrimaryCallToRepository()
            } else {
                resetAudioRoutingState()
                app.proximityController.release()
                app.callNotificationHelper.cancelCallNotification()
                app.callStateRepository.clearIfMatches(tracked.callId)
            }
            return
        }

        if (lastObservedPrimaryPhase != phase) {
            lastObservedPrimaryPhase = phase
            speakerReapplyCountForPhase = 0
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

        if (desiredSpeakerOn != null && (phase == CallPhase.Dialing || phase == CallPhase.Active)) {
            val effectiveSpeaker = resolveSpeakerForUi(
                actualSpeaker = isActualSpeakerOn(),
                phase = phase
            )
            app.callStateRepository.updateAudioState(
                isSpeakerOn = effectiveSpeaker,
                isMuted = currentMuted
            )
            maybeReapplyDesiredSpeakerOnEvent()
        }
        app.proximityController.updateForCall(app.callStateRepository.activeCall.value)

        if (phase == CallPhase.Incoming) {
            app.volumeController.startIncomingCallVibration()
            if (shouldShowIncomingCallNotification()) {
                app.callStateRepository.activeCall.value?.let { currentState ->
                    app.callNotificationHelper.showCallNotification(currentState)
                }
            } else {
                app.callNotificationHelper.cancelCallNotification()
            }
        } else {
            app.volumeController.stopIncomingCallVibration()
            app.callNotificationHelper.cancelCallNotification()
        }

        if (rawNumber.isNotBlank()) {
            serviceScope.launch {
                val resolved = app.contactsRepository.resolveContactName(rawNumber)
                if (!resolved.isNullOrBlank()) {
                    app.callStateRepository.updateResolvedName(tracked.callId, resolved)
                    val updated = app.callStateRepository.activeCall.value
                    if (updated != null &&
                        updated.callId == tracked.callId &&
                        updated.phase == CallPhase.Incoming &&
                        !CallActivity.isForeground
                    ) {
                        app.callNotificationHelper.showCallNotification(updated)
                    }
                }
            }
        }
    }

    private fun handleSystemAudioStateUpdated(actualSpeaker: Boolean, isMuted: Boolean) {
        val app = application as NokiaApplication
        val phase = app.callStateRepository.activeCall.value?.phase
        if (desiredSpeakerOn == actualSpeaker) {
            speakerApplyInFlight = false
        }
        val effectiveSpeaker = resolveSpeakerForUi(actualSpeaker = actualSpeaker, phase = phase)
        app.callStateRepository.updateAudioState(
            isSpeakerOn = effectiveSpeaker,
            isMuted = isMuted
        )
        app.proximityController.updateForCall(app.callStateRepository.activeCall.value)
    }

    private fun resolveSpeakerForUi(actualSpeaker: Boolean, phase: CallPhase?): Boolean {
        if (phase != CallPhase.Dialing && phase != CallPhase.Active) {
            return actualSpeaker
        }
        val desired = desiredSpeakerOn ?: return actualSpeaker
        if (desired == actualSpeaker) {
            return actualSpeaker
        }
        if (speakerApplyInFlight) {
            return desired
        }
        if (desired && speakerReapplyCountForPhase < MAX_SPEAKER_REAPPLY_PER_PHASE) {
            return true
        }
        desiredSpeakerOn = actualSpeaker
        return actualSpeaker
    }

    private fun maybeReapplyDesiredSpeakerOnEvent() {
        if (desiredSpeakerOn != true || speakerApplyInFlight) return
        val phase = (application as NokiaApplication).callStateRepository.activeCall.value?.phase
        if (phase != CallPhase.Active && phase != CallPhase.Dialing) return
        if (!isActualSpeakerOn() && speakerReapplyCountForPhase < MAX_SPEAKER_REAPPLY_PER_PHASE) {
            speakerReapplyCountForPhase++
            applyDesiredSpeakerRoute(true)
        }
    }

    private fun applyDesiredSpeakerRoute(enabled: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val targetEndpoint = CallAudioRouteSelector.selectTargetCallEndpoint(
                speakerOn = enabled,
                availableEndpoints = availableCallEndpoints
            )
            if (targetEndpoint != null) {
                requestModernEndpointChange(targetEndpoint, enabled)
                return
            }
        }
        setSpeakerRouteLegacy(enabled)
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun requestModernEndpointChange(targetEndpoint: CallEndpoint, enabled: Boolean) {
        if (currentCallEndpoint?.endpointType == targetEndpoint.endpointType) {
            speakerApplyInFlight = false
            return
        }
        speakerApplyInFlight = true
        try {
            requestCallEndpointChange(
                targetEndpoint,
                mainExecutor,
                object : OutcomeReceiver<Void, CallEndpointException> {
                    override fun onResult(result: Void?) {
                        speakerApplyInFlight = false
                    }

                    override fun onError(error: CallEndpointException) {
                        speakerApplyInFlight = false
                        Log.w(TELECOM_LOG_TAG, "requestCallEndpointChange failed: ${error.message}")
                    }
                }
            )
        } catch (_: RuntimeException) {
            speakerApplyInFlight = false
            setSpeakerRouteLegacy(enabled)
        }
    }

    @Suppress("DEPRECATION")
    private fun setSpeakerRouteLegacy(enabled: Boolean) {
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

    private fun isActualSpeakerOn(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && currentCallEndpoint != null) {
            return isEndpointSpeaker(currentCallEndpoint)
        }
        @Suppress("DEPRECATION")
        return callAudioState?.route == CallAudioState.ROUTE_SPEAKER
    }

    private fun isEndpointSpeaker(endpoint: CallEndpoint?): Boolean {
        if (endpoint == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return false
        }
        return endpoint.endpointType == CallEndpoint.TYPE_SPEAKER
    }

    private fun resetAudioRoutingState() {
        desiredSpeakerOn = null
        availableCallEndpoints = emptyList()
        currentCallEndpoint = null
        currentMuted = false
        speakerApplyInFlight = false
        lastObservedPrimaryPhase = null
        speakerReapplyCountForPhase = 0
    }

    private fun logDisconnectCauseIfPresent(origin: String, call: Call, tracked: TrackedCall?) {
        if (tracked?.disconnectLogged == true) return
        val cause = try {
            call.details?.disconnectCause
        } catch (_: RuntimeException) {
            null
        } ?: return
        tracked?.disconnectLogged = true
        Log.i(
            TELECOM_LOG_TAG,
            "$origin disconnectCause: code=${cause.code}, label=${cause.label}, reason=${cause.reason}"
        )
    }

    private fun hasAnyIncomingCall(): Boolean = trackedCalls.values.any { entry ->
        !entry.disconnectedLocally &&
            mapTelecomStateToPhase(readTelecomState(entry.call)) == CallPhase.Incoming
    }

    private fun shouldShowIncomingCallNotification(): Boolean {
        return isDeviceLockedOrScreenOff() || !CallActivity.isForeground
    }

    private fun isDeviceLockedOrScreenOff(): Boolean {
        val keyguardManager = getSystemService(KeyguardManager::class.java)
        val powerManager = getSystemService(PowerManager::class.java)
        val locked = try {
            keyguardManager?.isKeyguardLocked == true
        } catch (_: RuntimeException) {
            false
        }
        val interactive = try {
            powerManager?.isInteractive ?: true
        } catch (_: RuntimeException) {
            true
        }
        return locked || !interactive
    }

    private fun selectPrimaryCall(): Call? {
        val activeTracked = trackedCalls.values
            .filter { !it.disconnectedLocally }
            .map { it.call to mapTelecomStateToPhase(readTelecomState(it.call)) }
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
        const val MAX_SPEAKER_REAPPLY_PER_PHASE = 2
    }
}
