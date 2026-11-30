package kz.nokia.shell.telecom

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhoneAccountSelectorTest {

    @Test
    fun `prefers explicit default outgoing account when present in candidates`() {
        val candidates = listOf(
            PhoneAccountCandidate(id = "899970100000000001", isSimSubscription = true),
            PhoneAccountCandidate(id = "899970200000000002", isSimSubscription = true)
        )
        val sims = listOf(
            ActiveSimHint(subscriptionId = 1, iccId = "899970100000000001", simSlotIndex = 0),
            ActiveSimHint(subscriptionId = 2, iccId = "899970200000000002", simSlotIndex = 1)
        )

        val selected = PhoneAccountSelector.selectPreferredAccount(
            candidates = candidates,
            defaultOutgoingAccountId = "899970200000000002",
            defaultVoiceSubscriptionId = 1,
            activeSims = sims
        )

        assertEquals("899970200000000002", selected?.id)
    }

    @Test
    fun `matches defaultVoiceSubscriptionId by subscription id or case-insensitive iccId prefix`() {
        val bySubIdCandidates = listOf(
            PhoneAccountCandidate(id = "sip:work@example.kz", isSimSubscription = false),
            PhoneAccountCandidate(id = "11", isSimSubscription = true),
            PhoneAccountCandidate(id = "22", isSimSubscription = true)
        )
        val bySubId = PhoneAccountSelector.selectPreferredAccount(
            candidates = bySubIdCandidates,
            defaultOutgoingAccountId = "stale-removed-id",
            defaultVoiceSubscriptionId = 22,
            activeSims = listOf(
                ActiveSimHint(subscriptionId = 11, iccId = "icc-1", simSlotIndex = 0),
                ActiveSimHint(subscriptionId = 22, iccId = null, simSlotIndex = 1)
            )
        )
        assertEquals("22", bySubId?.id)

        val byIccIdCandidates = listOf(
            PhoneAccountCandidate(id = "899970111111111111", isSimSubscription = true),
            PhoneAccountCandidate(id = "899970222222222222F", isSimSubscription = true)
        )
        val byIccId = PhoneAccountSelector.selectPreferredAccount(
            candidates = byIccIdCandidates,
            defaultOutgoingAccountId = null,
            defaultVoiceSubscriptionId = 7,
            activeSims = listOf(
                ActiveSimHint(subscriptionId = 3, iccId = "899970111111111111", simSlotIndex = 0),
                ActiveSimHint(subscriptionId = 7, iccId = "899970222222222222f", simSlotIndex = 1)
            )
        )
        assertEquals("899970222222222222F", byIccId?.id)
    }

    @Test
    fun `selects slot 0 SIM under Dual SIM always-ask mode even when SIM 2 or VoIP appears first`() {
        val candidates = listOf(
            PhoneAccountCandidate(id = "sip:voip", isSimSubscription = false),
            PhoneAccountCandidate(id = "899970200000000002", isSimSubscription = true),
            PhoneAccountCandidate(id = "899970100000000001", isSimSubscription = true)
        )
        val sims = listOf(
            ActiveSimHint(subscriptionId = 2, iccId = "899970200000000002", simSlotIndex = 1),
            ActiveSimHint(subscriptionId = 1, iccId = "899970100000000001", simSlotIndex = 0)
        )

        val selected = PhoneAccountSelector.selectPreferredAccount(
            candidates = candidates,
            defaultOutgoingAccountId = null,
            defaultVoiceSubscriptionId = -1,
            activeSims = sims
        )

        assertEquals("899970100000000001", selected?.id)
    }

    @Test
    fun `prefers SIM subscription over non-SIM VoIP when active SIM hints unavailable and handles non-SIM or empty lists`() {
        val mixedCandidates = listOf(
            PhoneAccountCandidate(id = "voip-account", isSimSubscription = false),
            PhoneAccountCandidate(id = "sim-fallback", isSimSubscription = true)
        )
        assertEquals(
            "sim-fallback",
            PhoneAccountSelector.selectPreferredAccount(mixedCandidates)?.id
        )

        val voipOnly = listOf(
            PhoneAccountCandidate(id = "voip-1", isSimSubscription = false),
            PhoneAccountCandidate(id = "voip-2", isSimSubscription = false)
        )
        assertEquals(
            "voip-1",
            PhoneAccountSelector.selectPreferredAccount(voipOnly)?.id
        )

        assertNull(PhoneAccountSelector.selectPreferredAccountIndex(emptyList()))
        assertNull(PhoneAccountSelector.selectPreferredAccount(emptyList()))
    }
}
