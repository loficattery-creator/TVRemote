package tw.loficattery.tvremote.remote.bluetooth

import org.junit.Assert.assertEquals
import org.junit.Test

class TouchpadMotionMapperTest {
    @Test fun cursorDeltaAppliesSensitivityAndRetainsFractions() {
        val mapper = TouchpadMotionMapper(1.5f)
        assertEquals(3 to -3, mapper.cursorDelta(2f, -2f))
        assertEquals(1 to -1, mapper.cursorDelta(1f, -1f))
    }

    @Test fun wheelRequiresAccumulatedFingerTravelAndUsesExpectedDirection() {
        val mapper = TouchpadMotionMapper()
        assertEquals(0, mapper.wheelDelta(10f))
        assertEquals(-1, mapper.wheelDelta(14f))
        assertEquals(1, mapper.wheelDelta(-24f))
    }

    @Test fun sensitivityIsClamped() {
        val mapper = TouchpadMotionMapper(10f)
        assertEquals(3f, mapper.sensitivity)
        mapper.sensitivity = 0f
        assertEquals(.35f, mapper.sensitivity)
    }
}
