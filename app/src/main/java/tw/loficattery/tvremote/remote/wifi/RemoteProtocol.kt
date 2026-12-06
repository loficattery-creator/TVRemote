package tw.loficattery.tvremote.remote.wifi

/**
 * Android TV Remote v2 transport constants.
 *
 * Pairing and remote control are separate TLS sessions:
 * 6467 = pairing; 6466 = remote control.
 */
object RemoteProtocol {
    const val PAIRING_PORT = 6467
    const val REMOTE_PORT = 6466
    const val DISCOVERY_SERVICE_TYPE = "_androidtvremote2._tcp."
}

enum class PairingStage {
    IDLE,
    CONNECTING,
    WAITING_FOR_TV_OPTIONS,
    WAITING_FOR_USER_PIN,
    VERIFYING_PIN,
    PAIRING_COMPLETE,
    FAILED
}

sealed interface PairingEvent {
    data object Started : PairingEvent
    data object TvOptionsReceived : PairingEvent
    data class PinSubmitted(val pin: String) : PairingEvent
    data object PinAccepted : PairingEvent
    data class Failed(val reason: String) : PairingEvent
}
