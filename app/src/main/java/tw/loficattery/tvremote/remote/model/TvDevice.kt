package tw.loficattery.tvremote.remote.model

data class TvDevice(
    val serviceName: String,
    val hostAddress: String,
    val port: Int,
    val serviceType: String = "_androidtvremote2._tcp."
)
