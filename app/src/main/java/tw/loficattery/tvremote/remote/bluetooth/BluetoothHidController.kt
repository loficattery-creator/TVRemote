package tw.loficattery.tvremote.remote.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Build
import java.io.Closeable
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

@SuppressLint("MissingPermission", "NewApi")
/** Android 9+ Bluetooth HID Device profile controller. All calls requiring BLUETOOTH_CONNECT
 * must be made after the app has obtained the runtime permission on Android 12+. */
class BluetoothHidController(context: Context, private val listener: Listener = Listener.None) : Closeable {
    interface Listener {
        fun onProfileReady(ready: Boolean) {}
        fun onAppRegistered(registered: Boolean) {}
        fun onHostConnectionChanged(device: BluetoothDevice, state: Int) {}
        fun onError(message: String) {}
        data object None : Listener
    }

    private val appContext = context.applicationContext
    private val adapter: BluetoothAdapter? = appContext.getSystemService(android.bluetooth.BluetoothManager::class.java)?.adapter
    private val executorService: ExecutorService = Executors.newSingleThreadExecutor()
    @Volatile private var hid: BluetoothHidDevice? = null
    @Volatile private var connectedHost: BluetoothDevice? = null
    @Volatile private var registered = false

    val isSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && adapter != null
    val isProfileReady: Boolean get() = hid != null
    val isRegistered: Boolean get() = registered
    val host: BluetoothDevice? get() = connectedHost

    private val callback = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registeredNow: Boolean) {
            registered = registeredNow
            if (!registeredNow) connectedHost = null else if (pluggedDevice != null) connectedHost = pluggedDevice
            listener.onAppRegistered(registeredNow)
        }

        override fun onConnectionStateChanged(device: BluetoothDevice, state: Int) {
            if (state == BluetoothProfile.STATE_CONNECTED) connectedHost = device
            if (state == BluetoothProfile.STATE_DISCONNECTED) connectedHost = null
            listener.onHostConnectionChanged(device, state)
        }

        override fun onGetReport(device: BluetoothDevice, type: Byte, id: Byte, bufferSize: Int) {
            val report = when (id.toInt() and 0xFF) {
                HidReportCodec.MOUSE_REPORT_ID -> HidReportCodec.releaseMouse()
                HidReportCodec.KEYBOARD_REPORT_ID -> HidReportCodec.releaseKeyboard()
                else -> ByteArray(0)
            }
            runCatching { hid?.replyReport(device, type, id, report.copyOf(maxOf(report.size, bufferSize.coerceIn(0, 64)))) }
                .onFailure { listener.onError("無法回覆 HID 報告：${it.localizedMessage ?: "未知錯誤"}") }
        }

        override fun onSetReport(device: BluetoothDevice, type: Byte, id: Byte, data: ByteArray) = Unit
        override fun onSetProtocol(device: BluetoothDevice, protocol: Byte) = Unit
        override fun onInterruptData(device: BluetoothDevice, reportId: Byte, data: ByteArray) = Unit

        override fun onVirtualCableUnplug(device: BluetoothDevice) {
            connectedHost = null
            runCatching { hid?.disconnect(device) }
        }
    }

    private val profileListener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            if (profile == BluetoothProfile.HID_DEVICE) {
                hid = proxy as? BluetoothHidDevice
                listener.onProfileReady(hid != null)
            }
        }
        override fun onServiceDisconnected(profile: Int) {
            if (profile == BluetoothProfile.HID_DEVICE) {
                hid = null
                registered = false
                connectedHost = null
                listener.onProfileReady(false)
                listener.onAppRegistered(false)
            }
        }
    }

    fun initialize(): Boolean {
        if (!isSupported) {
            listener.onError("此手機不支援 Android Bluetooth HID Device（需要 Android 9 或更新版本）")
            return false
        }
        if (hid != null) return true
        return try {
            @Suppress("DEPRECATION")
            adapter?.getProfileProxy(appContext, profileListener, BluetoothProfile.HID_DEVICE) ?: false
        } catch (error: SecurityException) {
            listener.onError("缺少藍牙權限：${error.localizedMessage ?: "請允許藍牙權限"}")
            false
        }
    }

    fun register(): Boolean {
        check(Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) { "Bluetooth HID 需要 Android 9 或更新版本" }
        val profile = hid ?: run { listener.onError("藍牙 HID 服務尚未就緒，請稍後再試"); return false }
        return try {
            val settings = BluetoothHidDeviceAppSdpSettings(
                "智慧電視遙控器", "藍牙滑鼠與鍵盤", "loficattery", BluetoothHidDevice.SUBCLASS1_COMBO,
                HidReportCodec.REPORT_DESCRIPTOR
            )
            profile.registerApp(settings, null, null, executorService, callback)
        } catch (error: SecurityException) {
            listener.onError("無法註冊藍牙 HID：${error.localizedMessage ?: "權限不足"}")
            false
        }
    }

    fun bondedDevices(): List<BluetoothDevice> = try {
        adapter?.bondedDevices?.toList().orEmpty()
    } catch (error: SecurityException) {
        listener.onError("無法讀取已配對裝置，請允許附近裝置權限")
        emptyList()
    }

    fun connect(device: BluetoothDevice): Boolean {
        val profile = hid ?: run { listener.onError("藍牙 HID 服務尚未就緒"); return false }
        return try {
            if (!registered) { listener.onError("請先啟用 HID 服務"); return false }
            profile.connect(device)
        } catch (error: SecurityException) {
            listener.onError("無法連線藍牙主機：${error.localizedMessage ?: "權限不足"}")
            false
        }
    }

    fun sendMouse(buttons: Int = 0, deltaX: Int = 0, deltaY: Int = 0, wheel: Int = 0): Boolean =
        send(HidReportCodec.MOUSE_REPORT_ID, HidReportCodec.mouse(buttons, deltaX, deltaY, wheel))

    fun sendKeyboard(modifiers: Int = 0, usages: List<Int> = emptyList()): Boolean =
        send(HidReportCodec.KEYBOARD_REPORT_ID, HidReportCodec.keyboard(modifiers, usages))

    fun sendAsciiText(text: String, keyDelayMs: Long = 18): Int {
        var sent = 0
        text.forEach { character ->
            val stroke = HidReportCodec.asciiKey(character) ?: return@forEach
            if (sendKeyboard(stroke.modifiers, listOf(stroke.usage))) {
                sent++
                Thread.sleep(keyDelayMs.coerceIn(5, 80))
                sendKeyboard()
            }
        }
        return sent
    }

    fun releaseAll(): Boolean {
        val mouse = send(HidReportCodec.MOUSE_REPORT_ID, HidReportCodec.releaseMouse())
        val keyboard = send(HidReportCodec.KEYBOARD_REPORT_ID, HidReportCodec.releaseKeyboard())
        return mouse && keyboard
    }

    private fun send(reportId: Int, data: ByteArray): Boolean {
        val profile = hid ?: return false
        val device = connectedHost ?: return false
        return try { profile.sendReport(device, reportId, data) }
        catch (error: SecurityException) { listener.onError("HID 傳送失敗：${error.localizedMessage ?: "權限不足"}"); false }
    }

    fun disconnectHost(): Boolean {
        val device = connectedHost ?: return false
        return try {
            releaseAll()
            hid?.disconnect(device) ?: false
        }
        catch (error: SecurityException) { listener.onError("中斷 HID 連線失敗"); false }
    }

    override fun close() {
        runCatching { releaseAll() }
        runCatching { connectedHost?.let { hid?.disconnect(it) } }
        runCatching { if (registered) hid?.unregisterApp() }
        runCatching { hid?.let { adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, it) } }
        connectedHost = null
        registered = false
        hid = null
        executorService.shutdown()
    }
}
