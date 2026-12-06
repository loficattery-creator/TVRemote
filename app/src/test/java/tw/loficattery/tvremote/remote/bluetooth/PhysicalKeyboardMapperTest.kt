package tw.loficattery.tvremote.remote.bluetooth

import android.view.KeyEvent
import org.junit.Assert.*
import org.junit.Test

class PhysicalKeyboardMapperTest {
    @Test fun mapsLetterAndShift() {
        val event = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_A).let {
            KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_A, 0, KeyEvent.META_SHIFT_ON)
        }
        val report = PhysicalKeyboardMapper.map(event)!!
        assertEquals(2, report.modifiers)
        assertEquals(listOf(0x04), report.usages)
    }

    @Test fun keyUpReleasesUsage() {
        val event = KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER)
        val report = PhysicalKeyboardMapper.map(event)!!
        assertTrue(report.usages.isEmpty())
    }
    @Test fun mapsRightSideModifierIndependently() {
        val down = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SHIFT_RIGHT)
        val up = KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_SHIFT_RIGHT)
        assertEquals(0x20, PhysicalKeyboardMapper.map(down)!!.modifiers)
        assertEquals(0, PhysicalKeyboardMapper.map(up)!!.modifiers)
    }

    @Test fun preservesLeftAndRightModifierCombination() {
        val event = KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_A, 0,
            KeyEvent.META_CTRL_LEFT_ON or KeyEvent.META_SHIFT_RIGHT_ON)
        val report = PhysicalKeyboardMapper.map(event)!!
        assertEquals(0x21, report.modifiers)
        assertEquals(listOf(0x04), report.usages)
    }

}
