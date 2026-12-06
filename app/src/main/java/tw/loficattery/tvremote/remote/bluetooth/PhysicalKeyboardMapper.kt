package tw.loficattery.tvremote.remote.bluetooth

import android.view.KeyEvent

/** Maps Android physical keyboard events to USB HID keyboard reports. */
object PhysicalKeyboardMapper {
    data class Report(val modifiers: Int, val usages: List<Int>)

    fun map(event: KeyEvent): Report? =
        map(event.action, event.keyCode, event.metaState)

    /** Pure mapping entry point so unit tests do not need Android framework KeyEvent instances. */
    fun map(action: Int, keyCode: Int, metaState: Int): Report? {
        var modifiers = buildModifiers(metaState)
        val modifierBit = modifierBitFor(keyCode)
        if (modifierBit != 0) {
            modifiers = if (action == KeyEvent.ACTION_DOWN) {
                modifiers or modifierBit
            } else {
                modifiers and modifierBit.inv()
            }
            return Report(modifiers, emptyList())
        }
        val usage = usageFor(keyCode)
        if (usage == null && modifiers == 0) return null
        return if (action == KeyEvent.ACTION_DOWN && usage != null) {
            Report(modifiers, listOf(usage))
        } else {
            Report(modifiers, emptyList())
        }
    }

    private fun modifierBitFor(code: Int): Int = when (code) {
        KeyEvent.KEYCODE_CTRL_LEFT -> 0x01
        KeyEvent.KEYCODE_SHIFT_LEFT -> 0x02
        KeyEvent.KEYCODE_ALT_LEFT -> 0x04
        KeyEvent.KEYCODE_META_LEFT -> 0x08
        KeyEvent.KEYCODE_CTRL_RIGHT -> 0x10
        KeyEvent.KEYCODE_SHIFT_RIGHT -> 0x20
        KeyEvent.KEYCODE_ALT_RIGHT -> 0x40
        KeyEvent.KEYCODE_META_RIGHT -> 0x80
        else -> 0
    }

    private fun buildModifiers(meta: Int): Int {
        var result = 0
        if (meta and KeyEvent.META_CTRL_LEFT_ON != 0) result = result or 0x01
        if (meta and KeyEvent.META_SHIFT_LEFT_ON != 0) result = result or 0x02
        if (meta and KeyEvent.META_ALT_LEFT_ON != 0) result = result or 0x04
        if (meta and KeyEvent.META_META_LEFT_ON != 0) result = result or 0x08
        if (meta and KeyEvent.META_CTRL_RIGHT_ON != 0) result = result or 0x10
        if (meta and KeyEvent.META_SHIFT_RIGHT_ON != 0) result = result or 0x20
        if (meta and KeyEvent.META_ALT_RIGHT_ON != 0) result = result or 0x40
        if (meta and KeyEvent.META_META_RIGHT_ON != 0) result = result or 0x80
        // Some keyboards report only the aggregate modifier bit; treat it as left-side.
        if (meta and KeyEvent.META_CTRL_ON != 0 && result and 0x11 == 0) result = result or 0x01
        if (meta and KeyEvent.META_SHIFT_ON != 0 && result and 0x22 == 0) result = result or 0x02
        if (meta and KeyEvent.META_ALT_ON != 0 && result and 0x44 == 0) result = result or 0x04
        if (meta and KeyEvent.META_META_ON != 0 && result and 0x88 == 0) result = result or 0x08
        return result
    }

    private fun usageFor(code: Int): Int? = when (code) {
        in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z -> 0x04 + code - KeyEvent.KEYCODE_A
        in KeyEvent.KEYCODE_1..KeyEvent.KEYCODE_9 -> 0x1E + code - KeyEvent.KEYCODE_1
        KeyEvent.KEYCODE_0 -> 0x27
        KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> 0x28
        KeyEvent.KEYCODE_ESCAPE -> 0x29
        KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_FORWARD_DEL -> 0x2A
        KeyEvent.KEYCODE_TAB -> 0x2B
        KeyEvent.KEYCODE_SPACE -> 0x2C
        KeyEvent.KEYCODE_MINUS -> 0x2D
        KeyEvent.KEYCODE_EQUALS -> 0x2E
        KeyEvent.KEYCODE_LEFT_BRACKET -> 0x2F
        KeyEvent.KEYCODE_RIGHT_BRACKET -> 0x30
        KeyEvent.KEYCODE_BACKSLASH -> 0x31
        KeyEvent.KEYCODE_SEMICOLON -> 0x33
        KeyEvent.KEYCODE_APOSTROPHE -> 0x34
        KeyEvent.KEYCODE_GRAVE -> 0x35
        KeyEvent.KEYCODE_COMMA -> 0x36
        KeyEvent.KEYCODE_PERIOD -> 0x37
        KeyEvent.KEYCODE_SLASH -> 0x38
        KeyEvent.KEYCODE_DPAD_RIGHT -> 0x4F
        KeyEvent.KEYCODE_DPAD_LEFT -> 0x50
        KeyEvent.KEYCODE_DPAD_DOWN -> 0x51
        KeyEvent.KEYCODE_DPAD_UP -> 0x52
        KeyEvent.KEYCODE_HOME -> 0x4A
        KeyEvent.KEYCODE_PAGE_UP -> 0x4B
        KeyEvent.KEYCODE_PAGE_DOWN -> 0x4E
        KeyEvent.KEYCODE_INSERT -> 0x49
        KeyEvent.KEYCODE_MOVE_HOME -> 0x4A
        KeyEvent.KEYCODE_MOVE_END -> 0x4D
        KeyEvent.KEYCODE_F1 -> 0x3A
        in KeyEvent.KEYCODE_F2..KeyEvent.KEYCODE_F12 -> 0x3B + code - KeyEvent.KEYCODE_F2
        else -> null
    }
}
