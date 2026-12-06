package tw.loficattery.tvremote.remote.bluetooth

/** Converts gyroscope angular velocity (rad/s) into relative HID mouse deltas. */
class GyroscopeMotionMapper(var sensitivity: Float = 1f, private val gain: Float = 520f) {
    private var lastTimestampNanos: Long = 0L
    private var xRemainder = 0f
    private var yRemainder = 0f

    fun reset() {
        lastTimestampNanos = 0L
        xRemainder = 0f
        yRemainder = 0f
    }

    /** Returns null for the first sample; subsequent samples produce (horizontal, vertical). */
    fun map(angularVelocityX: Float, angularVelocityY: Float, timestampNanos: Long): Pair<Int, Int>? {
        if (lastTimestampNanos == 0L) {
            lastTimestampNanos = timestampNanos
            return null
        }
        val dt = ((timestampNanos - lastTimestampNanos).coerceAtLeast(0L) / 1_000_000_000f).coerceAtMost(.05f)
        lastTimestampNanos = timestampNanos
        if (dt <= 0f) return null
        // Phone yaw controls horizontal cursor; pitch controls vertical cursor.
        xRemainder += angularVelocityY * dt * gain * sensitivity.coerceIn(.25f, 3f)
        yRemainder += -angularVelocityX * dt * gain * sensitivity.coerceIn(.25f, 3f)
        val x = xRemainder.toInt()
        val y = yRemainder.toInt()
        xRemainder -= x
        yRemainder -= y
        return if (x == 0 && y == 0) null else x.coerceIn(-127, 127) to y.coerceIn(-127, 127)
    }
}
