package kz.nokia.shell.alarm

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmRingingPolicyTest {

    @Test
    fun `enforces 5-minute auto-stop and slightly longer wakelock timeout`() {
        assertEquals(5 * 60 * 1000L, AlarmRingingPolicy.AUTO_STOP_TIMEOUT_MS)
        assertTrue(AlarmRingingPolicy.WAKE_LOCK_TIMEOUT_MS > AlarmRingingPolicy.AUTO_STOP_TIMEOUT_MS)
    }

    @Test
    fun `silences alarm when incoming or active phone call is present`() {
        assertTrue(AlarmRingingPolicy.shouldSilenceForCall(hasActiveOrIncomingCall = true))
        assertFalse(AlarmRingingPolicy.shouldSilenceForCall(hasActiveOrIncomingCall = false))
    }

    @Test
    fun `recognizes hardware volume keys to dismiss alarm`() {
        assertTrue(AlarmRingingPolicy.isDismissVolumeKey(KeyEvent.KEYCODE_VOLUME_UP))
        assertTrue(AlarmRingingPolicy.isDismissVolumeKey(KeyEvent.KEYCODE_VOLUME_DOWN))
        assertTrue(AlarmRingingPolicy.isDismissVolumeKey(KeyEvent.KEYCODE_VOLUME_MUTE))
        assertFalse(AlarmRingingPolicy.isDismissVolumeKey(KeyEvent.KEYCODE_BACK))
        assertFalse(AlarmRingingPolicy.isDismissVolumeKey(KeyEvent.KEYCODE_HOME))
    }

    @Test
    fun `tracks ringing state updates`() {
        AlarmRingingState.setRinging(false)
        assertFalse(AlarmRingingState.isRinging.value)

        AlarmRingingState.setRinging(true)
        assertTrue(AlarmRingingState.isRinging.value)

        AlarmRingingState.setRinging(false)
        assertFalse(AlarmRingingState.isRinging.value)
    }
}
