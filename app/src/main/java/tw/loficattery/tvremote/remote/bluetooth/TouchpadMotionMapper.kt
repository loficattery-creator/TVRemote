package tw.loficattery.tvremote.remote.bluetooth

/** Converts touch surface pixel deltas into signed HID mouse reports. */
class TouchpadMotionMapper(sensitivity: Float = 1f, private val pixelsPerWheelStep: Float = 24f) {
    var sensitivity: Float = sensitivity.coerceIn(0.35f, 3f)
        set(value) { field = value.coerceIn(0.35f, 3f) }

    private var xRemainder = 0f
    private var yRemainder = 0f
    private var wheelRemainder = 0f

    fun cursorDelta(deltaX: Float, deltaY: Float): Pair<Int, Int> {
        xRemainder += deltaX * sensitivity
        yRemainder += deltaY * sensitivity
        val x = xRemainder.toInt()
        val y = yRemainder.toInt()
        xRemainder -= x
        yRemainder -= y
        return x.coerceIn(-127, 127) to y.coerceIn(-127, 127)
    }

    /** Finger moving down scrolls the page down, therefore emits a negative HID wheel value. */
    fun wheelDelta(fingerDeltaY: Float): Int {
        wheelRemainder += -fingerDeltaY / pixelsPerWheelStep
        val ticks = wheelRemainder.toInt()
        wheelRemainder -= ticks
        return ticks.coerceIn(-127, 127)
    }

    fun reset() {
        xRemainder = 0f
        yRemainder = 0f
        wheelRemainder = 0f
    }
}
