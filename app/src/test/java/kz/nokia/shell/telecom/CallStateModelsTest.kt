package kz.nokia.shell.telecom

import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.CallEndpoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CallStateModelsTest {

    @Test
    fun `formats call duration in MM SS`() {
        assertEquals("00:00", formatCallDuration(0))
        assertEquals("00:14", formatCallDuration(14))
        assertEquals("01:05", formatCallDuration(65))
        assertEquals("61:05", formatCallDuration(3665))
        assertEquals("00:00", formatCallDuration(-5))
    }

    @Test
    fun `maps telecom states to shell call phases`() {
        assertEquals(CallPhase.Incoming, mapTelecomStateToPhase(Call.STATE_RINGING))
        assertEquals(CallPhase.Dialing, mapTelecomStateToPhase(Call.STATE_DIALING))
        assertEquals(CallPhase.Dialing, mapTelecomStateToPhase(Call.STATE_CONNECTING))
        assertEquals(CallPhase.Active, mapTelecomStateToPhase(Call.STATE_ACTIVE))
        assertEquals(CallPhase.Holding, mapTelecomStateToPhase(Call.STATE_HOLDING))
        assertEquals(CallPhase.Disconnected, mapTelecomStateToPhase(Call.STATE_DISCONNECTED))
        assertEquals(CallPhase.Disconnected, mapTelecomStateToPhase(Call.STATE_DISCONNECTING))
    }

    @Test
    fun `call state repository updates active call, audio route, dtmf, and clears on disconnect`() {
        val repo = CallStateRepository()
        assertNull(repo.activeCall.value)

        repo.updateCall(
            callId = "call-1",
            rawNumber = "+77012345678",
            resolvedName = "Анна Петровна Иванова",
            phase = CallPhase.Incoming,
            connectedAtElapsedMs = null
        )

        val incoming = repo.activeCall.value!!
        assertEquals("Анна Петровна Иванова", incoming.displayName)
        assertEquals("+7 701 234 56 78", incoming.formattedNumber)
        assertEquals(CallPhase.Incoming, incoming.phase)

        repo.updateCall(
            callId = "call-1",
            rawNumber = "+77012345678",
            resolvedName = "Анна Петровна Иванова",
            phase = CallPhase.Active,
            connectedAtElapsedMs = 12345L
        )
        repo.updateAudioState(isSpeakerOn = true, isMuted = false)
        repo.appendDtmfDigit('2')
        repo.appendDtmfDigit('#')

        val active = repo.activeCall.value!!
        assertEquals(CallPhase.Active, active.phase)
        assertEquals(12345L, active.connectedAtElapsedMs)
        assertEquals(true, active.isSpeakerOn)
        assertEquals("2#", active.dtmfDigits)

        repo.updateCall(
            callId = "call-1",
            rawNumber = "+77012345678",
            resolvedName = "Анна Петровна Иванова",
            phase = CallPhase.Disconnected,
            connectedAtElapsedMs = 12345L
        )
        assertNull(repo.activeCall.value)
    }

    @Test
    @Suppress("DEPRECATION")
    fun `selects bluetooth route when supported upon leaving speakerphone`() {
        assertEquals(
            CallAudioState.ROUTE_BLUETOOTH,
            CallAudioRouteSelector.selectNonSpeakerRoute(
                CallAudioState.ROUTE_EARPIECE or CallAudioState.ROUTE_SPEAKER or CallAudioState.ROUTE_BLUETOOTH
            )
        )
        assertEquals(
            CallAudioState.ROUTE_WIRED_OR_EARPIECE,
            CallAudioRouteSelector.selectNonSpeakerRoute(
                CallAudioState.ROUTE_EARPIECE or CallAudioState.ROUTE_SPEAKER
            )
        )
    }

    @Test
    fun `evaluates proximity wake lock retention for dialing and active ear calls only`() {
        val base = ActiveCallState(
            callId = "call-1",
            rawNumber = "+77012345678",
            displayName = "Мама",
            phase = CallPhase.Dialing,
            isSpeakerOn = false
        )

        assertTrue(shouldHoldProximityWakeLock(base))
        assertTrue(shouldHoldProximityWakeLock(base.copy(phase = CallPhase.Active)))
        assertFalse(shouldHoldProximityWakeLock(base.copy(phase = CallPhase.Dialing, isSpeakerOn = true)))
        assertFalse(shouldHoldProximityWakeLock(base.copy(phase = CallPhase.Active, isSpeakerOn = true)))
        assertFalse(shouldHoldProximityWakeLock(base.copy(phase = CallPhase.Incoming)))
        assertFalse(shouldHoldProximityWakeLock(base.copy(phase = CallPhase.Holding)))
        assertFalse(shouldHoldProximityWakeLock(base.copy(phase = CallPhase.Disconnected)))
        assertFalse(shouldHoldProximityWakeLock(null))
    }

    @Test
    fun `selects CallEndpoint priority and preserves desiredSpeakerOn optimistically`() {
        assertEquals(
            CallEndpoint.TYPE_SPEAKER,
            CallAudioRouteSelector.selectTargetEndpointType(
                speakerOn = true,
                availableEndpointTypes = listOf(CallEndpoint.TYPE_EARPIECE, CallEndpoint.TYPE_SPEAKER)
            )
        )
        assertNull(
            CallAudioRouteSelector.selectTargetEndpointType(
                speakerOn = true,
                availableEndpointTypes = listOf(CallEndpoint.TYPE_EARPIECE)
            )
        )
        assertEquals(
            CallEndpoint.TYPE_BLUETOOTH,
            CallAudioRouteSelector.selectTargetEndpointType(
                speakerOn = false,
                availableEndpointTypes = listOf(
                    CallEndpoint.TYPE_EARPIECE,
                    CallEndpoint.TYPE_WIRED_HEADSET,
                    CallEndpoint.TYPE_BLUETOOTH,
                    CallEndpoint.TYPE_SPEAKER
                )
            )
        )
        assertEquals(
            CallEndpoint.TYPE_WIRED_HEADSET,
            CallAudioRouteSelector.selectTargetEndpointType(
                speakerOn = false,
                availableEndpointTypes = listOf(
                    CallEndpoint.TYPE_EARPIECE,
                    CallEndpoint.TYPE_WIRED_HEADSET,
                    CallEndpoint.TYPE_SPEAKER
                )
            )
        )
        assertEquals(
            CallEndpoint.TYPE_EARPIECE,
            CallAudioRouteSelector.selectTargetEndpointType(
                speakerOn = false,
                availableEndpointTypes = listOf(
                    CallEndpoint.TYPE_EARPIECE,
                    CallEndpoint.TYPE_SPEAKER
                )
            )
        )

        assertTrue(CallAudioRouteSelector.resolveEffectiveSpeakerOn(desiredSpeakerOn = true, actualSpeakerOn = false))
        assertFalse(CallAudioRouteSelector.resolveEffectiveSpeakerOn(desiredSpeakerOn = false, actualSpeakerOn = true))
        assertTrue(CallAudioRouteSelector.resolveEffectiveSpeakerOn(desiredSpeakerOn = null, actualSpeakerOn = true))
        assertFalse(CallAudioRouteSelector.resolveEffectiveSpeakerOn(desiredSpeakerOn = null, actualSpeakerOn = false))
    }

    @Test
    fun `call keys disable RightSoft, LongRightSoft and Ok during active or dialing calls`() {
        listOf(CallPhase.Dialing, CallPhase.Active, CallPhase.Holding).forEach { phase ->
            assertEquals(CallKeyCommand.NONE, resolveCallKeyCommand(phase, CallScreenKey.RIGHT_SOFT))
            assertEquals(CallKeyCommand.NONE, resolveCallKeyCommand(phase, CallScreenKey.LONG_RIGHT_SOFT))
            assertEquals(CallKeyCommand.NONE, resolveCallKeyCommand(phase, CallScreenKey.OK))
            assertEquals(CallKeyCommand.NONE, resolveCallKeyCommand(phase, CallScreenKey.GREEN_CALL))
            assertEquals(CallKeyCommand.HANGUP_OR_REJECT, resolveCallKeyCommand(phase, CallScreenKey.RED_HANGUP))
            assertEquals(CallKeyCommand.TOGGLE_SPEAKER, resolveCallKeyCommand(phase, CallScreenKey.LEFT_SOFT))
            assertEquals(CallKeyCommand.VOLUME_UP, resolveCallKeyCommand(phase, CallScreenKey.UP))
            assertEquals(CallKeyCommand.VOLUME_DOWN, resolveCallKeyCommand(phase, CallScreenKey.DOWN))
        }

        assertEquals(CallKeyCommand.ANSWER, resolveCallKeyCommand(CallPhase.Incoming, CallScreenKey.LEFT_SOFT))
        assertEquals(CallKeyCommand.ANSWER, resolveCallKeyCommand(CallPhase.Incoming, CallScreenKey.OK))
        assertEquals(CallKeyCommand.ANSWER, resolveCallKeyCommand(CallPhase.Incoming, CallScreenKey.GREEN_CALL))
        assertEquals(
            CallKeyCommand.HANGUP_OR_REJECT,
            resolveCallKeyCommand(CallPhase.Incoming, CallScreenKey.RIGHT_SOFT)
        )
        assertEquals(
            CallKeyCommand.HANGUP_OR_REJECT,
            resolveCallKeyCommand(CallPhase.Incoming, CallScreenKey.LONG_RIGHT_SOFT)
        )
        assertEquals(
            CallKeyCommand.HANGUP_OR_REJECT,
            resolveCallKeyCommand(CallPhase.Incoming, CallScreenKey.RED_HANGUP)
        )
        assertEquals(CallKeyCommand.NONE, resolveCallKeyCommand(CallPhase.Incoming, CallScreenKey.UP))
        assertEquals(CallKeyCommand.NONE, resolveCallKeyCommand(CallPhase.Incoming, CallScreenKey.DOWN))
    }
}
