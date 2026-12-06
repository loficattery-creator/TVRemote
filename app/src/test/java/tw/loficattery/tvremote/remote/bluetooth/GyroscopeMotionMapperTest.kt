package tw.loficattery.tvremote.remote.bluetooth

import org.junit.Assert.*
import org.junit.Test

class GyroscopeMotionMapperTest {
    @Test fun firstSampleOnlyInitializesClock() {
        val mapper = GyroscopeMotionMapper()
        assertNull(mapper.map(1f, 1f, 1_000_000_000L))
    }

    @Test fun yawProducesHorizontalMotion() {
        val mapper = GyroscopeMotionMapper(sensitivity = 1f)
        mapper.map(0f, 0f, 1_000_000_000L)
        val result = mapper.map(0f, 1f, 1_020_000_000L)
        assertNotNull(result)
        assertTrue(result!!.first > 0)
    }

    @Test fun largeTimeGapIsCapped() {
        val mapper = GyroscopeMotionMapper()
        mapper.map(0f, 0f, 1_000_000_000L)
        val result = mapper.map(0f, 100f, 2_000_000_000L)
        assertNotNull(result)
        assertTrue(kotlin.math.abs(result!!.first) <= 127)
    }
}
