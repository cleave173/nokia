package kz.nokia.shell.system

import android.telephony.ServiceState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class SystemModelsTest {

    @Test
    fun `maps battery percentage to 5 LCD segments`() {
        assertEquals(0, batterySegmentsForPercent(0))
        assertEquals(1, batterySegmentsForPercent(14))
        assertEquals(1, batterySegmentsForPercent(20))
        assertEquals(2, batterySegmentsForPercent(35))
        assertEquals(3, batterySegmentsForPercent(55))
        assertEquals(4, batterySegmentsForPercent(64))
        assertEquals(5, batterySegmentsForPercent(87))
        assertEquals(5, batterySegmentsForPercent(100))
    }

    @Test
    fun `formats clock in 24h time, full Russian weekday, and ddMMyyyy date`() {
        val sample = LocalDateTime.of(2026, 11, 28, 14, 30)
        val formatted = formatClockState(sample)
        assertEquals("14:30", formatted.timeFormatted)
        assertEquals("Суббота", formatted.weekdayFormatted)
        assertEquals("28.11.2026", formatted.dateFormatted)
    }

    @Test
    fun `maps ServiceState out-of-service and emergency-only accurately without leaking SIM name`() {
        val outOfService = TelephonySignalMapper.resolveNetworkState(
            serviceState = ServiceState.STATE_OUT_OF_SERVICE,
            rawOperatorName = "Beeline KZ",
            signalBars = 4,
            hasSim = true
        )
        assertEquals("Нет сети", outOfService.operatorName)
        assertEquals(0, outOfService.signalBars)
        assertTrue(outOfService.hasSim)

        val powerOff = TelephonySignalMapper.resolveNetworkState(
            serviceState = ServiceState.STATE_POWER_OFF,
            rawOperatorName = "Kcell",
            signalBars = 3,
            hasSim = true
        )
        assertEquals("Нет сети", powerOff.operatorName)
        assertEquals(0, powerOff.signalBars)

        val emergencyOnly = TelephonySignalMapper.resolveNetworkState(
            serviceState = ServiceState.STATE_EMERGENCY_ONLY,
            rawOperatorName = "Tele2",
            signalBars = 2,
            hasSim = true
        )
        assertEquals("Экстр.", emergencyOnly.operatorName)
        assertEquals(0, emergencyOnly.signalBars)

        val inService = TelephonySignalMapper.resolveNetworkState(
            serviceState = ServiceState.STATE_IN_SERVICE,
            rawOperatorName = "Beeline KZ",
            signalBars = 4,
            hasSim = true
        )
        assertEquals("Beeline", inService.operatorName)
        assertEquals(4, inService.signalBars)

        assertEquals(0, TelephonySignalMapper.mapGsmAsuToBars(99))
        assertEquals(1, TelephonySignalMapper.mapGsmAsuToBars(3))
        assertEquals(4, TelephonySignalMapper.mapGsmAsuToBars(24))
    }

    @Test
    fun `resolves per-slot SIM state and combines Dual SIM operators without duplicate`() {
        val sim1 = TelephonySignalMapper.resolveSimSlotState(
            slotNumber = 1,
            serviceState = ServiceState.STATE_IN_SERVICE,
            rawOperatorName = "Beeline KZ",
            signalBars = 4
        )
        val sim2 = TelephonySignalMapper.resolveSimSlotState(
            slotNumber = 2,
            serviceState = ServiceState.STATE_IN_SERVICE,
            rawOperatorName = "TELE2 KZ",
            signalBars = 2
        )
        val sim2SameOperator = TelephonySignalMapper.resolveSimSlotState(
            slotNumber = 2,
            serviceState = ServiceState.STATE_IN_SERVICE,
            rawOperatorName = "beeline",
            signalBars = 3
        )
        val sim2OutOfService = TelephonySignalMapper.resolveSimSlotState(
            slotNumber = 2,
            serviceState = ServiceState.STATE_OUT_OF_SERVICE,
            rawOperatorName = "Kcell",
            signalBars = 4
        )
        val sim1Emergency = TelephonySignalMapper.resolveSimSlotState(
            slotNumber = 1,
            serviceState = ServiceState.STATE_EMERGENCY_ONLY,
            rawOperatorName = "Activ",
            signalBars = 3
        )
        val sim1OutOfService = TelephonySignalMapper.resolveSimSlotState(
            slotNumber = 1,
            serviceState = ServiceState.STATE_POWER_OFF,
            rawOperatorName = "Altel",
            signalBars = 3
        )

        assertTrue(sim1.inService)
        assertEquals("Beeline", sim1.operatorName)
        assertEquals(4, sim1.signalBars)
        assertFalse(sim2OutOfService.inService)
        assertEquals("Нет сети", sim2OutOfService.operatorName)
        assertEquals(0, sim2OutOfService.signalBars)
        assertFalse(sim1Emergency.inService)
        assertEquals("Экстр.", sim1Emergency.operatorName)
        assertEquals(0, sim1Emergency.signalBars)

        // Different KZ operators: unsorted input still orders 1 -> 2, primarySlotNumber drives signalBars
        val distinct = TelephonySignalMapper.resolveDualSimNetworkState(
            slots = listOf(sim2, sim1),
            primarySlotNumber = 2
        )
        assertEquals("Beeline/Tele2", distinct.operatorName)
        assertEquals(2, distinct.signalBars)
        assertTrue(distinct.hasSim)
        assertEquals(listOf(1, 2), distinct.simSlots.map { it.slotNumber })

        // Duplicate operators case-insensitively deduplicated
        val duplicate = TelephonySignalMapper.resolveDualSimNetworkState(
            slots = listOf(sim1, sim2SameOperator),
            primarySlotNumber = 1
        )
        assertEquals("Beeline", duplicate.operatorName)
        assertEquals(4, duplicate.signalBars)

        // One SIM in service, second out of service -> shows active operator only
        val singleLive = TelephonySignalMapper.resolveDualSimNetworkState(
            slots = listOf(sim1, sim2OutOfService)
        )
        assertEquals("Beeline", singleLive.operatorName)
        assertEquals(4, singleLive.signalBars)

        // Neither in service, one emergency only -> "Экстр."
        val emergencyFallback = TelephonySignalMapper.resolveDualSimNetworkState(
            slots = listOf(sim1Emergency, sim2OutOfService)
        )
        assertEquals("Экстр.", emergencyFallback.operatorName)
        assertEquals(0, emergencyFallback.signalBars)

        // Both out of service -> "Нет сети"
        val bothOffline = TelephonySignalMapper.resolveDualSimNetworkState(
            slots = listOf(sim1OutOfService, sim2OutOfService)
        )
        assertEquals("Нет сети", bothOffline.operatorName)
        assertEquals(0, bothOffline.signalBars)
        assertTrue(bothOffline.hasSim)

        // Searching placeholder ignored in favor of active second slot operator
        val sim1Searching = TelephonySignalMapper.resolveSimSlotState(
            slotNumber = 1,
            serviceState = ServiceState.STATE_IN_SERVICE,
            rawOperatorName = "Поиск...",
            signalBars = 1
        )
        val searchingWithLiveSecond = TelephonySignalMapper.resolveDualSimNetworkState(
            slots = listOf(sim1Searching, sim2),
            primarySlotNumber = 2
        )
        assertEquals("Tele2", searchingWithLiveSecond.operatorName)
        assertEquals(2, searchingWithLiveSecond.signalBars)
    }

    @Test
    fun `allows retrying ToneGenerator initialization after cooldown`() {
        assertTrue(ToneRetryPolicy.shouldAttemptInit(null, 500L))
        assertFalse(ToneRetryPolicy.shouldAttemptInit(10_000L, 19_999L))
        assertTrue(ToneRetryPolicy.shouldAttemptInit(10_000L, 20_000L))
    }
}
