package tw.loficattery.tvremote.remote.session

/** Keeps Wi-Fi Remote v2 and Bluetooth HID health independent. A healthy channel must never
 * imply that the other channel is connected or usable. */
class ConnectionHealthCoordinator {
    enum class ChannelState { DISCONNECTED, CONNECTING, CONNECTED, RECONNECT_WAIT, ERROR }
    enum class InputRoute { WIFI_REMOTE, BLUETOOTH_HID }

    data class Snapshot(
        val wifi: ChannelState = ChannelState.DISCONNECTED,
        val bluetooth: ChannelState = ChannelState.DISCONNECTED,
        val preferredRoute: InputRoute = InputRoute.WIFI_REMOTE,
        val lastError: String? = null
    ) {
        val wifiAvailable: Boolean get() = wifi == ChannelState.CONNECTED
        val bluetoothAvailable: Boolean get() = bluetooth == ChannelState.CONNECTED
        val anyAvailable: Boolean get() = wifiAvailable || bluetoothAvailable
        val activeRoute: InputRoute?
            get() = when (preferredRoute) {
                InputRoute.WIFI_REMOTE -> if (wifiAvailable) InputRoute.WIFI_REMOTE else if (bluetoothAvailable) InputRoute.BLUETOOTH_HID else null
                InputRoute.BLUETOOTH_HID -> if (bluetoothAvailable) InputRoute.BLUETOOTH_HID else if (wifiAvailable) InputRoute.WIFI_REMOTE else null
            }
        val summary: String get() = when {
            wifiAvailable && bluetoothAvailable -> "Wi-Fi 與藍牙皆已連線"
            wifiAvailable -> "Wi-Fi 遙控已連線 · 藍牙未連線"
            bluetoothAvailable -> "藍牙 HID 已連線 · Wi-Fi 未連線"
            wifi == ChannelState.CONNECTING || bluetooth == ChannelState.CONNECTING -> "正在建立連線…"
            else -> "尚未連線"
        }
    }

    @Volatile private var current = Snapshot()
    fun snapshot(): Snapshot = current

    @Synchronized fun updateWifi(state: ChannelState, error: String? = null): Snapshot {
        current = current.copy(wifi = state, lastError = error ?: current.lastError)
        return current
    }

    @Synchronized fun updateBluetooth(state: ChannelState, error: String? = null): Snapshot {
        current = current.copy(bluetooth = state, lastError = error ?: current.lastError)
        return current
    }

    @Synchronized fun prefer(route: InputRoute): Snapshot {
        current = current.copy(preferredRoute = route)
        return current
    }

    @Synchronized fun clearError(): Snapshot {
        current = current.copy(lastError = null)
        return current
    }
}

/** Bounded exponential retry schedule. Callers must still decide whether retry is safe and
 * whether the user has requested a manual disconnect. */
object ReconnectBackoff {
    fun delayMillis(attempt: Int, baseMillis: Long = 1_000L, maxMillis: Long = 30_000L): Long {
        require(attempt >= 0) { "attempt must not be negative" }
        require(baseMillis > 0 && maxMillis >= baseMillis) { "invalid backoff bounds" }
        val shift = attempt.coerceAtMost(30)
        val scaled = if (baseMillis > (Long.MAX_VALUE shr shift)) Long.MAX_VALUE else baseMillis shl shift
        return minOf(scaled, maxMillis)
    }
}
