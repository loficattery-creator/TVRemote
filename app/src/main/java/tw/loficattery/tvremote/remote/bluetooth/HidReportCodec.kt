package tw.loficattery.tvremote.remote.bluetooth

/** HID report IDs and byte layouts for the combined mouse + boot-style keyboard device. */
object HidReportCodec {
    const val MOUSE_REPORT_ID = 1
    const val KEYBOARD_REPORT_ID = 2
    const val MOUSE_REPORT_SIZE = 4 // buttons, X, Y, wheel
    const val KEYBOARD_REPORT_SIZE = 8 // modifiers, reserved, six usages
    data class KeyStroke(val modifiers: Int, val usage: Int)

    /** ASCII to USB HID keyboard usage. Non-ASCII characters need an IME/text protocol. */
    fun asciiKey(character: Char): KeyStroke? {
        if (character in 'a'..'z') return KeyStroke(0, 0x04 + character.code - 'a'.code)
        if (character in 'A'..'Z') return KeyStroke(0x02, 0x04 + character.code - 'A'.code)
        if (character in '1'..'9') return KeyStroke(0, 0x1E + character.code - '1'.code)
        if (character == '0') return KeyStroke(0, 0x27)
        return when (character) {
            ' ' -> KeyStroke(0, 0x2C)
            '\n', '\r' -> KeyStroke(0, 0x28)
            '\t' -> KeyStroke(0, 0x2B)
            '-' -> KeyStroke(0, 0x2D); '_' -> KeyStroke(0x02, 0x2D)
            '=' -> KeyStroke(0, 0x2E); '+' -> KeyStroke(0x02, 0x2E)
            '[' -> KeyStroke(0, 0x2F); '{' -> KeyStroke(0x02, 0x2F)
            ']' -> KeyStroke(0, 0x30); '}' -> KeyStroke(0x02, 0x30)
            '\\' -> KeyStroke(0, 0x31); '|' -> KeyStroke(0x02, 0x31)
            ';' -> KeyStroke(0, 0x33); ':' -> KeyStroke(0x02, 0x33)
            '\'' -> KeyStroke(0, 0x34); '"' -> KeyStroke(0x02, 0x34)
            '`' -> KeyStroke(0, 0x35); '~' -> KeyStroke(0x02, 0x35)
            ',' -> KeyStroke(0, 0x36); '<' -> KeyStroke(0x02, 0x36)
            '.' -> KeyStroke(0, 0x37); '>' -> KeyStroke(0x02, 0x37)
            '/' -> KeyStroke(0, 0x38); '?' -> KeyStroke(0x02, 0x38)
            '!' -> KeyStroke(0x02, 0x1E); '@' -> KeyStroke(0x02, 0x1F)
            '#' -> KeyStroke(0x02, 0x20); '$' -> KeyStroke(0x02, 0x21)
            '%' -> KeyStroke(0x02, 0x22); '^' -> KeyStroke(0x02, 0x23)
            '&' -> KeyStroke(0x02, 0x24); '*' -> KeyStroke(0x02, 0x25)
            '(' -> KeyStroke(0x02, 0x26); ')' -> KeyStroke(0x02, 0x27)
            else -> null
        }
    }

    /** Mouse buttons: bit 0 left, bit 1 right, bit 2 middle. Deltas are signed 8-bit values. */
    fun mouse(buttons: Int = 0, deltaX: Int = 0, deltaY: Int = 0, wheel: Int = 0): ByteArray = byteArrayOf(
        (buttons and 0x07).toByte(), clamp(deltaX).toByte(), clamp(deltaY).toByte(), clamp(wheel).toByte()
    )

    /** Keyboard modifier bits follow HID usage convention: Ctrl, Shift, Alt, GUI on left/right. */
    fun keyboard(modifiers: Int = 0, usages: List<Int> = emptyList()): ByteArray {
        require(usages.size <= 6) { "HID 鍵盤單次最多傳送 6 個按鍵" }
        require(usages.all { it in 0..255 }) { "HID usage 必須介於 0 到 255" }
        return ByteArray(KEYBOARD_REPORT_SIZE).also { report ->
            report[0] = (modifiers and 0xFF).toByte()
            report[1] = 0
            usages.forEachIndexed { index, usage -> report[index + 2] = usage.toByte() }
        }
    }

    fun releaseKeyboard(): ByteArray = keyboard()
    fun releaseMouse(): ByteArray = mouse()

    private fun clamp(value: Int): Int = value.coerceIn(-127, 127)

    /** Combined HID report descriptor: mouse report ID 1 and keyboard report ID 2. */
    val REPORT_DESCRIPTOR: ByteArray = byteArrayOf(
        // Mouse application collection
        0x05, 0x01, 0x09, 0x02, 0xA1.toByte(), 0x01,
        0x85.toByte(), 0x01, 0x09, 0x01, 0xA1.toByte(), 0x00,
        0x05, 0x09, 0x19, 0x01, 0x29, 0x03, 0x15, 0x00, 0x25, 0x01,
        0x95.toByte(), 0x03, 0x75, 0x01, 0x81.toByte(), 0x02,
        0x95.toByte(), 0x01, 0x75, 0x05, 0x81.toByte(), 0x01,
        0x05, 0x01, 0x09, 0x30, 0x09, 0x31, 0x09, 0x38,
        0x15, 0x81.toByte(), 0x25, 0x7F, 0x75, 0x08, 0x95.toByte(), 0x03, 0x81.toByte(), 0x06,
        0xC0.toByte(), 0xC0.toByte(),
        // Keyboard application collection
        0x05, 0x01, 0x09, 0x06, 0xA1.toByte(), 0x01, 0x85.toByte(), 0x02,
        0x05, 0x07, 0x19, 0xE0.toByte(), 0x29, 0xE7.toByte(), 0x15, 0x00, 0x25, 0x01,
        0x75, 0x01, 0x95.toByte(), 0x08, 0x81.toByte(), 0x02,
        0x75, 0x08, 0x95.toByte(), 0x01, 0x81.toByte(), 0x01,
        0x05, 0x07, 0x19, 0x00, 0x29, 0xFF.toByte(), 0x15, 0x00, 0x26, 0xFF.toByte(), 0x00,
        0x75, 0x08, 0x95.toByte(), 0x06, 0x81.toByte(), 0x00,
        // LED output report (Num/Caps/Scroll/etc.)
        0x05, 0x08, 0x19, 0x01, 0x29, 0x05, 0x75, 0x01, 0x95.toByte(), 0x05, 0x91.toByte(), 0x02,
        0x75, 0x03, 0x95.toByte(), 0x01, 0x91.toByte(), 0x01,
        0xC0.toByte()
    )
}
