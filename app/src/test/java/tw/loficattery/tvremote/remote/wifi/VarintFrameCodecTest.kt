package tw.loficattery.tvremote.remote.wifi

import java.io.ByteArrayInputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class VarintFrameCodecTest {
    @Test fun roundTripsShortPayload() {
        val payload = byteArrayOf(1, 2, 3, 4)
        assertArrayEquals(payload, VarintFrameCodec.read(
            ByteArrayInputStream(VarintFrameCodec.encode(payload))
        ))
    }

    @Test fun supportsLengthAbove127Bytes() {
        val payload = ByteArray(300) { (it % 251).toByte() }
        val framed = VarintFrameCodec.encode(payload)
        assertEquals(0xAC, framed[0].toInt() and 0xff)
        assertEquals(0x02, framed[1].toInt() and 0xff)
        assertArrayEquals(payload, VarintFrameCodec.read(ByteArrayInputStream(framed)))
    }

    @Test fun supportsEmptyPayload() {
        assertArrayEquals(
            byteArrayOf(),
            VarintFrameCodec.read(ByteArrayInputStream(VarintFrameCodec.encode(byteArrayOf())))
        )
    }
}
