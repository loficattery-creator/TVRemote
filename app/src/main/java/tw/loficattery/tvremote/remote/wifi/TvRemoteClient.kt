package tw.loficattery.tvremote.remote.wifi

import tw.loficattery.tvremote.remote.security.ClientIdentityStore
import tw.loficattery.tvremote.remote.security.PairingTlsTransport
import tw.loficattery.tvremote.remote.security.TvCertificatePinStore
import java.io.Closeable
import java.io.EOFException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** Android TV Remote v2 command channel over pinned TLS/TCP 6466. Invoke blocking APIs on Dispatchers.IO. */
class TvRemoteClient(
    private val host: String,
    private val deviceKey: String,
    private val identity: ClientIdentityStore.Identity,
    private val pinStore: TvCertificatePinStore,
    private val listener: Listener = Listener.None
) : Closeable {
    interface Listener {
        fun onReady() {}
        fun onDisconnected(error: Throwable?) {}
        fun onVolumeChanged(volume: RemoteMessageCodec.Volume) {}
        fun onPowerStateChanged(isOn: Boolean) {}
        data object None : Listener
    }

    private val closed = AtomicBoolean(false)
    private val readyLatch = CountDownLatch(1)
    @Volatile private var activeFeatures = 0
    @Volatile private var imeCounter = 0
    @Volatile private var imeFieldCounter = 0
    @Volatile private var transport: PairingTlsTransport.Connected? = null
    @Volatile private var ready = false
    val isReady: Boolean get() = ready

    @Synchronized
    fun connect(timeoutMs: Long = 12_000): Boolean {
        check(!closed.get()) { "遙控連線已關閉" }
        if (ready) return true
        val connection = PairingTlsTransport.connectPairedRemote(host, deviceKey, identity, pinStore)
        transport = connection
        Thread({ readLoop(connection) }, "TVRemote-$host").apply { isDaemon = true; start() }
        if (!readyLatch.await(timeoutMs, TimeUnit.MILLISECONDS)) {
            close()
            throw java.net.SocketTimeoutException("電視遙控服務啟動逾時")
        }
        if (!ready) throw EOFException("電視已中斷遙控連線")
        return true
    }

    fun sendKey(key: RemoteMessageCodec.Key) = send(RemoteMessageCodec.keyCommand(key))

    /** Send committed text through the TV Remote v2 IME channel (supports Unicode/Traditional Chinese). */
    fun sendText(text: String) {
        check(activeFeatures and RemoteMessageCodec.FEATURE_IME != 0) { "電視不支援 Remote v2 IME 文字輸入；請確認電視端 Android TV Remote Service 版本與輸入欄位支援" }
        send(RemoteMessageCodec.textInput(text, imeCounter, imeFieldCounter))
    }
    fun sendLongPressStart(key: RemoteMessageCodec.Key) = send(RemoteMessageCodec.keyCommand(key, RemoteMessageCodec.Direction.START_LONG))
    fun sendLongPressEnd(key: RemoteMessageCodec.Key) = send(RemoteMessageCodec.keyCommand(key, RemoteMessageCodec.Direction.END_LONG))

    private fun send(payload: ByteArray) {
        check(ready && !closed.get()) { "尚未連線至電視" }
        write(payload)
    }

    private fun readLoop(connection: PairingTlsTransport.Connected) {
        var failure: Throwable? = null
        try {
            while (!closed.get()) {
                val incoming = RemoteMessageCodec.parse(VarintFrameCodec.read(connection.socket.inputStream))
                incoming.configureFeatures?.let { features ->
                    activeFeatures = features and RemoteMessageCodec.SUPPORTED_FEATURES
                    write(RemoteMessageCodec.configureResponse(activeFeatures))
                }
                incoming.setActive?.let { write(RemoteMessageCodec.setActiveResponse(activeFeatures)) }
                incoming.pingValue?.let { write(RemoteMessageCodec.pingResponse(it)) }
                incoming.imeCounter?.let { imeCounter = it }
                incoming.imeFieldCounter?.let { imeFieldCounter = it }
                incoming.volume?.let(listener::onVolumeChanged)
                incoming.started?.let { isOn ->
                    // remote_start means the command channel is initialized; started is TV power state.
                    ready = true
                    readyLatch.countDown()
                    listener.onReady()
                    listener.onPowerStateChanged(isOn)
                }
            }
        } catch (error: Throwable) {
            if (!closed.get()) failure = error
        } finally {
            ready = false
            readyLatch.countDown()
            runCatching { connection.close() }
            if (transport === connection) transport = null
            if (!closed.get()) listener.onDisconnected(failure)
        }
    }

    private fun write(payload: ByteArray) {
        val socket = transport?.socket ?: throw EOFException("遙控連線不存在")
        synchronized(socket) { VarintFrameCodec.write(socket.outputStream, payload) }
    }

    @Synchronized
    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        ready = false
        runCatching { transport?.close() }
        transport = null
        readyLatch.countDown()
    }
}
