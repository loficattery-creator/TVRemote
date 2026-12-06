package tw.loficattery.tvremote.remote.session

import org.junit.Assert.*
import org.junit.Test

class ConnectionHealthCoordinatorTest {
    @Test fun channelsRemainIndependent() {
        val manager = ConnectionHealthCoordinator()
        manager.updateWifi(ConnectionHealthCoordinator.ChannelState.CONNECTED)
        assertTrue(manager.snapshot().wifiAvailable)
        assertFalse(manager.snapshot().bluetoothAvailable)
        assertEquals(ConnectionHealthCoordinator.InputRoute.WIFI_REMOTE, manager.snapshot().activeRoute)
    }

    @Test fun preferredRouteFallsBackOnlyWhenUnavailable() {
        val manager = ConnectionHealthCoordinator()
        manager.updateWifi(ConnectionHealthCoordinator.ChannelState.CONNECTED)
        manager.updateBluetooth(ConnectionHealthCoordinator.ChannelState.CONNECTED)
        manager.prefer(ConnectionHealthCoordinator.InputRoute.BLUETOOTH_HID)
        assertEquals(ConnectionHealthCoordinator.InputRoute.BLUETOOTH_HID, manager.snapshot().activeRoute)
        manager.updateBluetooth(ConnectionHealthCoordinator.ChannelState.DISCONNECTED)
        assertEquals(ConnectionHealthCoordinator.InputRoute.WIFI_REMOTE, manager.snapshot().activeRoute)
    }

    @Test fun summaryDoesNotConfuseSingleChannelWithBoth() {
        val manager = ConnectionHealthCoordinator()
        manager.updateBluetooth(ConnectionHealthCoordinator.ChannelState.CONNECTED)
        assertEquals("藍牙 HID 已連線 · Wi-Fi 未連線", manager.snapshot().summary)
    }

    @Test fun retryDelayIsBounded() {
        assertEquals(1_000L, ReconnectBackoff.delayMillis(0))
        assertEquals(2_000L, ReconnectBackoff.delayMillis(1))
        assertEquals(30_000L, ReconnectBackoff.delayMillis(8))
        assertEquals(30_000L, ReconnectBackoff.delayMillis(40))
    }

    @Test(expected = IllegalArgumentException::class)
    fun negativeAttemptRejected() { ReconnectBackoff.delayMillis(-1) }
}
