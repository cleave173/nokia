package kz.nokia.shell.telecom

import android.telecom.Call
import android.telecom.CallAudioState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
        assertEquals("+7 701 234-56-78", incoming.formattedNumber)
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
}
