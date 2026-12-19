package dev.sam.asteroidsparts.features.actions

import dev.sam.asteroidsparts.features.actions.RingerMode.NORMAL
import dev.sam.asteroidsparts.features.actions.RingerMode.SILENT
import dev.sam.asteroidsparts.features.actions.RingerMode.VIBRATE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class RingerSwitcherTest {
    private val phone = Phone()

    @Test fun fixedModesSetThatModeAndReportAnUnchangedOne() {
        for ((action, mode) in listOf(
            RingerAction.SILENT to SILENT, RingerAction.VIBRATE to VIBRATE, RingerAction.NORMAL to NORMAL,
        )) {
            assertEquals(ActionResult.Requested, switcher().apply(action))
            assertEquals(mode, phone.mode)
            assertEquals(ActionResult.AlreadySet, switcher().apply(action))
        }
        assertEquals(3, phone.changes.size)
    }

    @Test fun flipOwnershipAndUnreadableSettingsLeaveTheModeAlone() {
        for (action in listOf(RingerAction.VIBRATE, RingerAction.SILENT)) {
            assertEquals(refused(ActionRefusal.FLIP_MANAGES_RINGER), switcher(flip = true).apply(action))
            assertEquals(refused(ActionRefusal.RINGER_SETTINGS_UNAVAILABLE), switcher(flip = null).apply(action))
        }
        assertTrue(phone.changes.isEmpty())
    }

    @Test fun aRefusalByThePhoneIsPassedOn() {
        phone.answer = refused(ActionRefusal.DO_NOT_DISTURB)
        assertEquals(phone.answer, switcher().apply(RingerAction.VIBRATE))
        assertEquals(phone.answer, switcher().apply(RingerAction.VIBRATE))
        phone.answer = null
        assertEquals(ActionResult.Requested, switcher().apply(RingerAction.VIBRATE))
        assertEquals(listOf(VIBRATE), phone.changes)
    }

    @Test fun missingServiceIsRefusedAndAPermissionErrorReachesTheDispatcher() {
        phone.mode = null
        assertEquals(refused(ActionRefusal.SERVICE_UNAVAILABLE), switcher().apply(RingerAction.VIBRATE))
        phone.mode = NORMAL
        phone.denied = true
        assertThrows(SecurityException::class.java) { switcher().apply(RingerAction.VIBRATE) }
        assertTrue(phone.changes.isEmpty())
    }

    private fun switcher(vibrator: Boolean = true, flip: Boolean? = false) =
        RingerSwitcher(phone, { vibrator }, flip)

    private fun refused(reason: ActionRefusal) = ActionResult.Refused(reason)

    private class Phone : RingerControl {
        var mode: RingerMode? = NORMAL
        var answer: ActionResult? = null
        var denied = false
        val changes = mutableListOf<RingerMode>()

        override fun mode() = mode

        override fun set(mode: RingerMode): ActionResult {
            if (denied) throw SecurityException()
            answer?.let { return it }
            this.mode = mode
            changes += mode
            return ActionResult.Requested
        }
    }
}
