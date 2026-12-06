package tw.loficattery.tvremote.remote.bluetooth

import org.junit.Assert.*
import org.junit.Test

class HidReportCodecTest {
    @Test fun mouseReportHasFourBytesAndClampsMovement() {
        val report = HidReportCodec.mouse(buttons = 0xFF, deltaX = 300, deltaY = -300, wheel = 4)
        assertArrayEquals(byteArrayOf(7, 127, (-127).toByte(), 4), report)
        assertEquals(HidReportCodec.MOUSE_REPORT_SIZE, report.size)
    }

    @Test fun keyboardReportHasModifierAndSixUsageSlots() {
        val report = HidReportCodec.keyboard(modifiers = 2, usages = listOf(0x04, 0x05))
        assertEquals(HidReportCodec.KEYBOARD_REPORT_SIZE, report.size)
        assertEquals(2, report[0].toInt())
        assertEquals(0, report[1].toInt())
        assertEquals(4, report[2].toInt())
        assertEquals(5, report[3].toInt())
        assertEquals(0, report[7].toInt())
    }

    @Test fun keyboardRejectsMoreThanSixKeys() {
        try {
            HidReportCodec.keyboard(usages = (1..7).toList())
            fail("expected IllegalArgumentException")
        } catch (_: IllegalArgumentException) { }
    }

    @Test fun asciiMappingSupportsUppercaseDigitsAndRejectsChinese() {
        assertEquals(HidReportCodec.KeyStroke(0, 0x04), HidReportCodec.asciiKey('a'))
        assertEquals(HidReportCodec.KeyStroke(0x02, 0x04), HidReportCodec.asciiKey('A'))
        assertEquals(HidReportCodec.KeyStroke(0, 0x27), HidReportCodec.asciiKey('0'))
        assertNull(HidReportCodec.asciiKey('中'))
    }

    @Test fun descriptorContainsSeparateMouseAndKeyboardReportIds() {
        val descriptor = HidReportCodec.REPORT_DESCRIPTOR.map { it.toInt() and 0xFF }
        assertTrue(descriptor.windowed(2).any { it == listOf(0x85, HidReportCodec.MOUSE_REPORT_ID) })
        assertTrue(descriptor.windowed(2).any { it == listOf(0x85, HidReportCodec.KEYBOARD_REPORT_ID) })
    }
}
