package tw.loficattery.tvremote.remote.wifi

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import tw.loficattery.tvremote.remote.model.TvDevice
import java.util.concurrent.atomic.AtomicBoolean

/** mDNS discovery only. Pairing, TLS and remote commands are separate stages. */
class TvDiscovery(context: Context) {
    interface Listener {
        fun onDeviceFound(device: TvDevice)
        fun onDiscoveryError(message: String)
        fun onDiscoveryStopped()
    }

    private val nsdManager =
        context.applicationContext.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val discovering = AtomicBoolean(false)
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private var activeListener: Listener? = null

    fun start(listener: Listener) {
        if (!discovering.compareAndSet(false, true)) return
        activeListener = listener

        val callback = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) = Unit

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (!serviceInfo.serviceType.contains(SERVICE_TYPE.trimEnd('.'))) return
                val resolver = object : NsdManager.ResolveListener {
                    override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) = Unit

                    override fun onServiceResolved(info: NsdServiceInfo) {
                        val host = if (Build.VERSION.SDK_INT >= 34) {
                            info.hostAddresses.firstOrNull()?.hostAddress
                        } else {
                            @Suppress("DEPRECATION")
                            info.host?.hostAddress
                        } ?: return
                        activeListener?.onDeviceFound(
                            TvDevice(info.serviceName, host, info.port)
                        )
                    }
                }
                try {
                    @Suppress("DEPRECATION")
                    nsdManager.resolveService(serviceInfo, resolver)
                } catch (_: Exception) { }
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) = Unit
            override fun onDiscoveryStopped(serviceType: String) {
                discovering.set(false)
                activeListener?.onDiscoveryStopped()
            }
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                discovering.set(false)
                activeListener?.onDiscoveryError("搜尋電視失敗（錯誤代碼：$errorCode）")
                try { nsdManager.stopServiceDiscovery(this) } catch (_: Exception) { }
            }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                activeListener?.onDiscoveryError("停止搜尋失敗（錯誤代碼：$errorCode）")
            }
        }
        discoveryListener = callback
        try {
            nsdManager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, callback)
        } catch (error: Exception) {
            discovering.set(false)
            listener.onDiscoveryError(error.localizedMessage ?: "無法啟動電視搜尋")
        }
    }

    fun stop() {
        val callback = discoveryListener ?: return
        try { nsdManager.stopServiceDiscovery(callback) }
        catch (_: Exception) { discovering.set(false) }
        discoveryListener = null
        activeListener = null
    }

    companion object {
        const val SERVICE_TYPE = "_androidtvremote2._tcp."
    }
}
