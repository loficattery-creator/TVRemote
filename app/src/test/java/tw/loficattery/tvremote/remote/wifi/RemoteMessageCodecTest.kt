package tw.loficattery.tvremote.remote.wifi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteMessageCodecTest {
    @Test fun parsesConfigureFeatureFlags() {
        val msg = RemoteMessageCodec.parse(byteArrayOf(0x0A, 0x02, 0x08, 0x43))
        assertEquals(67, msg.configureFeatures)
    }

    @Test fun parsesActiveAndPingRequests() {
        assertEquals(3, RemoteMessageCodec.parse(byteArrayOf(0x12, 0x02, 0x08, 0x03)).setActive)
        assertEquals(123, RemoteMessageCodec.parse(byteArrayOf(0x42, 0x02, 0x08, 0x7B)).pingValue)
    }

    @Test fun parsesRemoteStartAsChannelReadyEvenWhenTvIsOff() {
        val msg = RemoteMessageCodec.parse(byteArrayOf(0xC2.toByte(), 0x02, 0x02, 0x08, 0x00))
        assertEquals(false, msg.started)
    }

    @Test fun parsesVolumeState() {
        val msg = RemoteMessageCodec.parse(byteArrayOf(0x92.toByte(), 0x03, 0x06, 0x30, 0x64, 0x38, 0x2A, 0x40, 0x01))
        assertEquals(RemoteMessageCodec.Volume(100, 42, true), msg.volume)
    }

    @Test fun keyCommandUsesRemoteKeyInjectEnvelope() {
        val bytes = RemoteMessageCodec.keyCommand(RemoteMessageCodec.Key.DPAD_UP)
        assertTrue(bytes.contentEquals(byteArrayOf(0x52, 0x04, 0x08, 0x13, 0x10, 0x03)))
    }

    @Test fun parsesImeCountersFromFocusedTextField() {
        val message = byteArrayOf(
            0xA2.toByte(), 0x01, 0x08, 0x0A, 0x02, 0x08, 0x07,
            0x12, 0x02, 0x08, 0x09
        )
        val parsed = RemoteMessageCodec.parse(message)
        assertEquals(7, parsed.imeCounter)
        assertEquals(9, parsed.imeFieldCounter)
    }

    @Test fun buildsUnicodeImeBatchEdit() {
        val text = "繁體中文🙂"
        val bytes = RemoteMessageCodec.textInput(text, 7, 9)
        assertEquals(0xAA.toByte(), bytes[0]) // RemoteMessage.remote_ime_batch_edit = 21
        assertTrue(bytes.toString(Charsets.ISO_8859_1).contains(String(text.toByteArray(Charsets.UTF_8), Charsets.ISO_8859_1)))
    }

    @Test fun parsesImeFieldCounterFromShowRequest() {
        val message = byteArrayOf(0xB2.toByte(), 0x01, 0x04, 0x12, 0x02, 0x08, 0x0B)
        assertEquals(11, RemoteMessageCodec.parse(message).imeFieldCounter)
    }

    @Test fun pingResponseEchoesValue() {
        assertTrue(RemoteMessageCodec.pingResponse(7).contentEquals(byteArrayOf(0x4A, 0x02, 0x08, 0x07)))
    }
}
