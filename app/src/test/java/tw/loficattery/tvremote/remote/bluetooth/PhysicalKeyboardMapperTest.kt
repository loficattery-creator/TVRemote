package tw.loficattery.tvremote.remote.bluetooth

import android.view.KeyEvent
import org.junit.Assert.*
import org.junit.Test

class PhysicalKeyboardMapperTest {
    @Test fun mapsLetterAndShift() {
        val report = PhysicalKeyboardMapper.map(
            KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_A, KeyEvent.META_SHIFT_ON
        )!!
        assertEquals(2, report.modifiers)
        assertEquals(listOf(0x04), report.usages)
    }

    @Test fun keyUpReleasesUsage() {
        val report = PhysicalKeyboardMapper.map(
            KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER, 0
        )!!
        assertTrue(report.usages.isEmpty())
    }

    @Test fun mapsRightSideModifierIndependently() {
        val down = PhysicalKeyboardMapper.map(
            KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SHIFT_RIGHT, 0
        )!!
        val up = PhysicalKeyboardMapper.map(
            KeyEvent.ACTION_UP, KeyEvent.KEYCODE_SHIFT_RIGHT, 0
        )!!
        assertEquals(0x20, down.modifiers)
        assertEquals(0, up.modifiers)
    }

    @Test fun preservesLeftAndRightModifierCombination() {
        val report = PhysicalKeyboardMapper.map(
            KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_A,
            KeyEvent.META_CTRL_LEFT_ON or KeyEvent.META_SHIFT_RIGHT_ON
        )!!
        assertEquals(0x21, report.modifiers)
        assertEquals(listOf(0x04), report.usages)
    }
}
