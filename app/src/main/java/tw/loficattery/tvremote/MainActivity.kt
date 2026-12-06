package tw.loficattery.tvremote

import android.annotation.SuppressLint

import android.os.Bundle
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.InputDevice
import android.view.KeyEvent
import android.content.Intent
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothProfile
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import tw.loficattery.tvremote.remote.bluetooth.BluetoothHidController
import tw.loficattery.tvremote.remote.bluetooth.TouchpadMotionMapper
import tw.loficattery.tvremote.remote.bluetooth.GyroscopeMotionMapper
import tw.loficattery.tvremote.remote.bluetooth.PhysicalKeyboardMapper
import tw.loficattery.tvremote.remote.model.TvDevice
import tw.loficattery.tvremote.remote.session.ConnectionHealthCoordinator
import tw.loficattery.tvremote.remote.security.ClientIdentityStore
import tw.loficattery.tvremote.remote.security.TvCertificatePinStore
import tw.loficattery.tvremote.remote.wifi.RemoteMessageCodec
import tw.loficattery.tvremote.remote.wifi.TvDiscovery
import tw.loficattery.tvremote.remote.wifi.TvPairingClient
import tw.loficattery.tvremote.remote.wifi.TvRemoteClient

private val Background = Color(0xFF090D14)
private val SurfaceDark = Color(0xFF151D29)
private val Accent = Color(0xFF28C7E8)

@SuppressLint("RestrictedApi")
class MainActivity : ComponentActivity() {
    var externalKeyboardHandler: ((KeyEvent) -> Boolean)? = null

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val isPhysicalKeyboard = event.source and InputDevice.SOURCE_KEYBOARD == InputDevice.SOURCE_KEYBOARD
        if (isPhysicalKeyboard && externalKeyboardHandler?.invoke(event) == true) return true
        return super.dispatchKeyEvent(event)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { TvRemoteApp() }
    }
}

@SuppressLint("MissingPermission", "ContextCastToActivity")
@Composable
private fun TvRemoteApp() {
    val activity = LocalContext.current as? MainActivity
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val discovery = remember { TvDiscovery(context) }
    val identityStore = remember { ClientIdentityStore(context) }
    val pinStore = remember { TvCertificatePinStore(context) }
    var devices by remember { mutableStateOf<List<TvDevice>>(emptyList()) }
    var selectedDevice by remember { mutableStateOf<TvDevice?>(null) }
    var pendingPairing by remember { mutableStateOf<TvPairingClient.PendingPairing?>(null) }
    var pinCode by remember { mutableStateOf("") }
    var showPinDialog by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("尚未連線") }
    var detail by remember { mutableStateOf("請搜尋附近的 Android TV / Google TV") }
    var busy by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableStateOf("遙控器") }
    var remoteClient by remember { mutableStateOf<TvRemoteClient?>(null) }
    var pairedHost by remember { mutableStateOf<String?>(null) }
    var volumeInfo by remember { mutableStateOf<RemoteMessageCodec.Volume?>(null) }
    var hidProfileReady by remember { mutableStateOf(false) }
    var hidRegistered by remember { mutableStateOf(false) }
    var hidHost by remember { mutableStateOf<BluetoothDevice?>(null) }
    var hidDevices by remember { mutableStateOf<List<BluetoothDevice>>(emptyList()) }
    var hidMessage by remember { mutableStateOf("尚未啟用藍牙 HID") }
    var dragLocked by remember { mutableStateOf(false) }
    var forwardExternalKeyboard by remember { mutableStateOf(false) }
    var hidController by remember { mutableStateOf<BluetoothHidController?>(null) }
    fun post(block: () -> Unit) { mainHandler.post { block() } }
    val hidPermissions = if (Build.VERSION.SDK_INT >= 31) arrayOf(
        android.Manifest.permission.BLUETOOTH_CONNECT,
        android.Manifest.permission.BLUETOOTH_ADVERTISE
    ) else emptyArray()
    val hidPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.all { it }) {
            val controller = hidController ?: BluetoothHidController(context, object : BluetoothHidController.Listener {
                override fun onProfileReady(ready: Boolean) { post { hidProfileReady = ready; hidMessage = if (ready) "藍牙 HID 服務已就緒" else "藍牙 HID 服務未就緒" } }
                override fun onAppRegistered(registered: Boolean) { post { hidRegistered = registered; hidMessage = if (registered) "HID 已啟用，請到電視藍牙設定配對手機" else "HID 尚未啟用"; hidDevices = runCatching { hidController?.bondedDevices().orEmpty() }.getOrDefault(emptyList()) } }
                override fun onHostConnectionChanged(device: BluetoothDevice, state: Int) { post { hidHost = if (state == BluetoothProfile.STATE_CONNECTED) device else null; hidMessage = when (state) { BluetoothProfile.STATE_CONNECTED -> "已連線：${runCatching { device.name }.getOrNull() ?: "電視"}"; BluetoothProfile.STATE_CONNECTING -> "正在連線電視…"; BluetoothProfile.STATE_DISCONNECTED -> "電視已中斷藍牙連線"; else -> "藍牙連線狀態已更新" } } }
                override fun onError(message: String) { post { hidMessage = message } }
            }).also { hidController = it }
            controller.initialize()
        } else hidMessage = "請允許附近裝置／藍牙權限，才能使用 HID"
    }
    fun prepareHid() {
        if (Build.VERSION.SDK_INT < 28) {
            hidMessage = "藍牙滑鼠／鍵盤 HID 需要 Android 9 或更新版本；Wi-Fi 遙控仍可使用"
            return
        }
        val controller = hidController ?: BluetoothHidController(context, object : BluetoothHidController.Listener {
            override fun onProfileReady(ready: Boolean) { post { hidProfileReady = ready; hidMessage = if (ready) "藍牙 HID 服務已就緒" else "藍牙 HID 服務未就緒" } }
            override fun onAppRegistered(registered: Boolean) { post { hidRegistered = registered; hidMessage = if (registered) "HID 已啟用，請到電視藍牙設定配對手機" else "HID 尚未啟用"; hidDevices = runCatching { hidController?.bondedDevices().orEmpty() }.getOrDefault(emptyList()) } }
            override fun onHostConnectionChanged(device: BluetoothDevice, state: Int) { post { hidHost = if (state == BluetoothProfile.STATE_CONNECTED) device else null; hidMessage = if (state == BluetoothProfile.STATE_CONNECTED) "已連線藍牙主機" else "藍牙主機連線狀態已更新" } }
            override fun onError(message: String) { post { hidMessage = message } }
        }).also { hidController = it }
        if (Build.VERSION.SDK_INT >= 31 && hidPermissions.any { context.checkSelfPermission(it) != android.content.pm.PackageManager.PERMISSION_GRANTED }) {
            hidPermissionLauncher.launch(hidPermissions)
        } else controller.initialize()
    }

    DisposableEffect(activity, hidController, hidHost, forwardExternalKeyboard) {
        activity?.externalKeyboardHandler = if (forwardExternalKeyboard && hidHost != null) handler@{ event ->
            val report = PhysicalKeyboardMapper.map(event) ?: return@handler false
            hidController?.sendKeyboard(report.modifiers, report.usages) == true
        } else null
        onDispose { activity?.externalKeyboardHandler = null }
    }

    fun startDiscovery() {
        devices = emptyList()
        status = "搜尋中"
        detail = "正在搜尋同一個 Wi-Fi 網路中的電視…"
        discovery.start(object : TvDiscovery.Listener {
            override fun onDeviceFound(device: TvDevice) = post {
                if (devices.none { it.hostAddress == device.hostAddress }) devices = devices + device
                detail = "找到 ${devices.size} 台裝置"
            }
            override fun onDiscoveryError(message: String) = post { status = "搜尋失敗"; detail = message }
            override fun onDiscoveryStopped() = Unit
        })
    }
    fun connectRemote(device: TvDevice) {
        busy = true
        status = "正在連線"
        detail = "正在驗證已配對的電視…"
        scope.launch {
            try {
                val key = device.hostAddress
                val identity = withContext(Dispatchers.IO) { identityStore.getOrCreate() }
                val client = TvRemoteClient(device.hostAddress, key, identity, pinStore,
                    object : TvRemoteClient.Listener {
                        override fun onReady() = post { status = "已連線"; detail = device.serviceName }
                        override fun onDisconnected(error: Throwable?) = post {
                            if (remoteClient != null) { status = "已中斷"; detail = error?.localizedMessage ?: "電視已中斷連線" }
                        }
                        override fun onVolumeChanged(volume: RemoteMessageCodec.Volume) = post { volumeInfo = volume }
                    })
                withContext(Dispatchers.IO) { client.connect() }
                remoteClient?.close()
                remoteClient = client
                selectedDevice = device
                pairedHost = device.hostAddress
                status = "已連線"
                detail = device.serviceName
            } catch (error: Exception) {
                status = "連線失敗"
                detail = error.localizedMessage ?: "無法連接電視"
            } finally { busy = false }
        }
    }
    fun beginPairing(device: TvDevice) {
        busy = true
        selectedDevice = device
        status = "等待配對"
        detail = "請確認電視已開啟 Android TV Remote 服務"
        scope.launch {
            try {
                val pending = withContext(Dispatchers.IO) {
                    TvPairingClient(identityStore, pinStore).begin(device.hostAddress, device.hostAddress)
                }
                pendingPairing = pending
                pinCode = ""
                showPinDialog = true
                status = "等待輸入配對碼"
                detail = "請輸入電視畫面顯示的 6 位配對碼"
            } catch (error: Exception) {
                status = "配對連線失敗"
                detail = error.localizedMessage ?: "無法開始配對"
            } finally { busy = false }
        }
    }
    fun submitPin() {
        val pending = pendingPairing ?: return
        if (!pinCode.matches(Regex("[0-9A-Fa-f]{6}"))) { detail = "請輸入 6 位十六進位配對碼"; return }
        busy = true
        status = "驗證配對碼"
        scope.launch {
            val result = withContext(Dispatchers.IO) { pending.submitPin(pinCode) }
            busy = false
            status = when (result.stage) {
                TvPairingClient.Stage.PAIRED -> "配對成功"
                TvPairingClient.Stage.WAITING_FOR_PIN -> "配對碼錯誤"
                else -> "配對失敗"
            }
            detail = result.message
            if (result.stage == TvPairingClient.Stage.PAIRED) {
                showPinDialog = false
                pendingPairing = null
                selectedDevice?.let(::connectRemote)
            }
        }
    }

    DisposableEffect(discovery) { onDispose { discovery.stop() } }
    DisposableEffect(remoteClient) { onDispose { remoteClient?.close() } }
    DisposableEffect(pendingPairing) { onDispose { pendingPairing?.close() } }
    DisposableEffect(Unit) { onDispose { hidController?.close() } }

    MaterialTheme(colorScheme = darkColorScheme(primary = Accent, background = Background, surface = SurfaceDark,
        onBackground = Color.White, onSurface = Color.White)) {
        Scaffold(containerColor = Background) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("TV REMOTE", color = Accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Text("智慧電視遙控器", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    }
                    Surface(color = if (remoteClient?.isReady == true || hidHost != null) Color(0xFF123D38) else SurfaceDark, shape = RoundedCornerShape(50)) {
                        Text(if (remoteClient?.isReady == true && hidHost != null) "雙通道連線" else if (remoteClient?.isReady == true) "Wi-Fi 已連線" else if (hidHost != null) "藍牙已連線" else status,
                            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            color = if (remoteClient?.isReady == true || hidHost != null) Color(0xFF74E2C2) else Color.LightGray, fontSize = 12.sp)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChannelStatusChip("Wi-Fi Remote", remoteClient?.isReady == true)
                    ChannelStatusChip("Bluetooth HID", hidHost != null)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(onClick = { startDiscovery() }, enabled = !busy, colors = ButtonDefaults.buttonColors(containerColor = Accent)) {
                        Text("搜尋電視", color = Color(0xFF061018))
                    }
                    Text(detail, color = Color.Gray, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                }
                if (devices.isNotEmpty()) {
                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 142.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(devices, key = { it.hostAddress }) { device ->
                            Surface(color = SurfaceDark, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().clickable(enabled = !busy) {
                                discovery.stop()
                                if (pinStore.getFingerprint(device.hostAddress) != null) connectRemote(device) else beginPairing(device)
                            }) {
                                Row(Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(device.serviceName, color = Color.White, fontWeight = FontWeight.SemiBold)
                                        Text(device.hostAddress, color = Color.Gray, fontSize = 11.sp)
                                    }
                                    Text(if (pinStore.getFingerprint(device.hostAddress) != null) "已配對 · 連線" else "點選配對", color = Accent, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("遙控器", "藍牙 HID", "觸控板", "鍵盤", "空中滑鼠").forEach { tab ->
                        FilterChip(selected = selectedTab == tab, onClick = { selectedTab = tab }, label = { Text(tab, fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Accent.copy(alpha = .18f), selectedLabelColor = Accent))
                    }
                }
                when (selectedTab) {
                    "遙控器" -> RemotePanel(
                        connected = remoteClient?.isReady == true,
                        volume = volumeInfo,
                        onKey = { key ->
                            scope.launch {
                                try { withContext(Dispatchers.IO) { remoteClient?.sendKey(key) } }
                                catch (error: Exception) { detail = error.localizedMessage ?: "尚未連線" }
                            }
                        },
                        onDisconnect = { remoteClient?.close(); remoteClient = null; status = "尚未連線"; detail = "已手動中斷" }
                    )
                    "藍牙 HID" -> BluetoothHidPanel(
                        supported = Build.VERSION.SDK_INT >= 28,
                        profileReady = hidProfileReady,
                        registered = hidRegistered,
                        connectedHost = hidHost,
                        devices = hidDevices,
                        message = hidMessage,
                        dragLocked = dragLocked,
                        externalKeyboardForwarding = forwardExternalKeyboard,
                        onExternalKeyboardForwarding = { forwardExternalKeyboard = it },
                        onPrepare = { prepareHid() },
                        onRegister = { if (hidProfileReady) { if (hidController?.register() == true) hidMessage = "正在啟用 HID 服務…" } else hidMessage = "請先初始化藍牙服務" },
                        onDiscoverable = { runCatching { context.startActivity(Intent(android.bluetooth.BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).putExtra(android.bluetooth.BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 300).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { hidMessage = it.localizedMessage ?: "無法開啟可被搜尋模式" } },
                        onSettings = { context.startActivity(Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) },
                        onRefresh = { hidDevices = hidController?.bondedDevices().orEmpty() },
                        onConnect = { device -> hidController?.connect(device); hidMessage = "已送出連線要求" },
                        onMouse = { dx, dy -> hidController?.sendMouse(deltaX = dx, deltaY = dy) },
                        onClickMouse = { hidController?.sendMouse(buttons = 1); scope.launch { delay(50); hidController?.sendMouse(buttons = if (dragLocked) 1 else 0) } },
                        onRightClick = { hidController?.sendMouse(buttons = 2); scope.launch { delay(55); hidController?.sendMouse(buttons = if (dragLocked) 1 else 0) } },
                        onDragLock = { enabled -> dragLocked = enabled; hidController?.sendMouse(buttons = if (enabled) 1 else 0) },
                        onScroll = { amount -> hidController?.sendMouse(wheel = amount) },
                        onKey = { usage -> scope.launch { hidController?.sendKeyboard(usages = listOf(usage)); delay(45); hidController?.sendKeyboard() } },
                        onText = { value -> scope.launch(Dispatchers.IO) { hidController?.sendAsciiText(value) } },
                        onDisconnect = { hidController?.disconnectHost() }
                    )
                    "觸控板" -> TouchpadPanel(
                        connected = hidHost != null,
                        dragLocked = dragLocked,
                        onDragLock = { enabled -> dragLocked = enabled; hidController?.sendMouse(buttons = if (enabled) 1 else 0) },
                        onMouse = { dx, dy -> hidController?.sendMouse(deltaX = dx, deltaY = dy) },
                        onClickMouse = { hidController?.sendMouse(buttons = 1); scope.launch { delay(55); hidController?.sendMouse(buttons = if (dragLocked) 1 else 0) } },
                        onRightClick = { hidController?.sendMouse(buttons = 2); scope.launch { delay(55); hidController?.sendMouse(buttons = if (dragLocked) 1 else 0) } },
                        onScroll = { amount -> if (amount != 0) hidController?.sendMouse(wheel = amount) }
                    )
                    "鍵盤" -> PhoneKeyboardPanel(
                        connected = remoteClient?.isReady == true,
                        onSend = { text ->
                            try {
                                withContext(Dispatchers.IO) { remoteClient?.sendText(text) ?: error("請先連線電視") }
                                detail = "文字已送出至電視"
                                true
                            } catch (error: Exception) {
                                detail = error.localizedMessage ?: "文字傳送失敗"
                                false
                            }
                        },
                        onKey = { key ->
                            scope.launch { try { withContext(Dispatchers.IO) { remoteClient?.sendKey(key) ?: error("請先連線電視") } }
                                catch (error: Exception) { detail = error.localizedMessage ?: "按鍵傳送失敗" } }
                        }
                    )
                    else -> AirMousePanel(connected = hidHost != null, onMouse = { dx, dy -> hidController?.sendMouse(deltaX = dx, deltaY = dy) })
                }
                Spacer(Modifier.weight(1f))
                Text("Wi-Fi 遙控／手機內建輸入法可獨立使用；Bluetooth HID 需另行配對", color = Color.Gray, fontSize = 11.sp)
            }
        }
    }

    if (showPinDialog) {
        Dialog(onDismissRequest = { if (!busy) { pendingPairing?.close(); pendingPairing = null; showPinDialog = false } },
            properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(color = SurfaceDark, shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth(.88f)) {
                Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("電視配對驗證", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text("請輸入電視畫面顯示的 6 位十六進位配對碼", color = Color.LightGray, fontSize = 13.sp)
                    OutlinedTextField(value = pinCode, onValueChange = { pinCode = it.filter { c -> c.isDigit() || c.lowercaseChar() in 'a'..'f' }.take(6) },
                        label = { Text("配對碼") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Accent, focusedLabelColor = Accent))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        TextButton(onClick = { pendingPairing?.close(); pendingPairing = null; showPinDialog = false }, enabled = !busy) { Text("取消") }
                        Spacer(Modifier.weight(1f))
                        Button(onClick = { submitPin() }, enabled = !busy && pinCode.length == 6, colors = ButtonDefaults.buttonColors(containerColor = Accent)) {
                            Text(if (busy) "驗證中…" else "確認配對", color = Color(0xFF061018))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RemotePanel(connected: Boolean, volume: RemoteMessageCodec.Volume?, onKey: (RemoteMessageCodec.Key) -> Unit, onDisconnect: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(SurfaceDark, RoundedCornerShape(22.dp)).padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(if (connected) "電視已就緒" else "請先搜尋並連線電視", color = if (connected) Accent else Color.LightGray, fontSize = 13.sp)
        Text("方向控制", color = Color.Gray, fontSize = 12.sp)
        DpadButton("▲") { onKey(RemoteMessageCodec.Key.DPAD_UP) }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            DpadButton("◀") { onKey(RemoteMessageCodec.Key.DPAD_LEFT) }
            Button(onClick = { onKey(RemoteMessageCodec.Key.DPAD_CENTER) }, shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Accent.copy(alpha = .22f))) {
                Text("確認", color = Accent, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
            }
            DpadButton("▶") { onKey(RemoteMessageCodec.Key.DPAD_RIGHT) }
        }
        DpadButton("▼") { onKey(RemoteMessageCodec.Key.DPAD_DOWN) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            TextButton(onClick = { onKey(RemoteMessageCodec.Key.BACK) }) { Text("返回") }
            TextButton(onClick = { onKey(RemoteMessageCodec.Key.HOME) }) { Text("首頁") }
            TextButton(onClick = { onKey(RemoteMessageCodec.Key.MENU) }) { Text("選單") }
        }
        HorizontalDivider(color = Color(0xFF2B394B))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { onKey(RemoteMessageCodec.Key.VOLUME_DOWN) }) { Text("音量 −") }
            Text(if (volume != null) "${volume.level}/${volume.max}${if (volume.muted) " · 靜音" else ""}" else "音量", color = Color.Gray, fontSize = 11.sp)
            TextButton(onClick = { onKey(RemoteMessageCodec.Key.VOLUME_UP) }) { Text("音量 +") }
            TextButton(onClick = { onKey(RemoteMessageCodec.Key.VOLUME_MUTE) }) { Text("靜音") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            TextButton(onClick = { onKey(RemoteMessageCodec.Key.MEDIA_PREVIOUS) }) { Text("上一首") }
            TextButton(onClick = { onKey(RemoteMessageCodec.Key.MEDIA_PLAY_PAUSE) }) { Text("播放／暫停") }
            TextButton(onClick = { onKey(RemoteMessageCodec.Key.MEDIA_NEXT) }) { Text("下一首") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDisconnect, enabled = connected) { Text("中斷連線", color = Color(0xFFFF8A80)) }
        }
    }
}

@Composable
private fun DpadButton(label: String, onClick: () -> Unit) {
    Surface(color = Color(0xFF263448), shape = RoundedCornerShape(16.dp), modifier = Modifier.size(54.dp).clickable(onClick = onClick)) {
        Box(contentAlignment = Alignment.Center) { Text(label, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold) }
    }
}


@Composable
private fun ChannelStatusChip(label: String, connected: Boolean) {
    Surface(
        color = if (connected) Color(0xFF123D38) else SurfaceDark,
        shape = RoundedCornerShape(8.dp)
    ) {
        Row(Modifier.padding(horizontal = 9.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Surface(color = if (connected) Color(0xFF74E2C2) else Color.Gray, shape = RoundedCornerShape(50), modifier = Modifier.size(6.dp)) {}
            Text("$label · ${if (connected) "已連線" else "未連線"}", color = if (connected) Color(0xFFB7F5E5) else Color.LightGray, fontSize = 10.sp)
        }
    }
}

@Composable
private fun BluetoothHidPanel(
    supported: Boolean,
    profileReady: Boolean,
    registered: Boolean,
    connectedHost: BluetoothDevice?,
    devices: List<BluetoothDevice>,
    message: String,
    dragLocked: Boolean,
    externalKeyboardForwarding: Boolean,
    onExternalKeyboardForwarding: (Boolean) -> Unit,
    onPrepare: () -> Unit,
    onRegister: () -> Unit,
    onDiscoverable: () -> Unit,
    onSettings: () -> Unit,
    onRefresh: () -> Unit,
    onConnect: (BluetoothDevice) -> Unit,
    onMouse: (Int, Int) -> Unit,
    onClickMouse: () -> Unit,
    onRightClick: () -> Unit,
    onDragLock: (Boolean) -> Unit,
    onScroll: (Int) -> Unit,
    onKey: (Int) -> Unit,
    onText: (String) -> Unit,
    onDisconnect: () -> Unit
) {
    var keyboardText by remember { mutableStateOf("") }
    var sensitivity by remember { mutableFloatStateOf(1f) }
    Column(Modifier.fillMaxWidth().background(SurfaceDark, RoundedCornerShape(22.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Bluetooth HID 滑鼠／鍵盤", color = Accent, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text(if (!supported) "此功能需要 Android 9 或更新版本" else message, color = Color.LightGray, fontSize = 12.sp)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) { Text("外接實體鍵盤直送電視", color = Color.White, fontSize = 13.sp); Text("開啟後，連接手機的 USB／藍牙實體鍵盤會直接控制電視", color = Color.Gray, fontSize = 10.sp) }
            Switch(checked = externalKeyboardForwarding, onCheckedChange = onExternalKeyboardForwarding, enabled = connectedHost != null)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(onClick = onPrepare, enabled = supported) { Text(if (profileReady) "服務已就緒" else "啟用藍牙服務") }
            OutlinedButton(onClick = onRegister, enabled = profileReady && !registered) { Text(if (registered) "HID 已啟用" else "註冊 HID") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = onDiscoverable, enabled = registered) { Text("讓電視搜尋手機") }
            OutlinedButton(onClick = onSettings) { Text("藍牙設定") }
            OutlinedButton(onClick = onRefresh, enabled = registered) { Text("更新裝置") }
        }
        Text("已配對藍牙裝置", color = Color.Gray, fontSize = 12.sp)
        if (devices.isEmpty()) Text("尚無已配對裝置。先啟用 HID，再讓電視到藍牙設定搜尋並配對此手機。", color = Color.Gray, fontSize = 12.sp)
        devices.forEach { device ->
            val name = runCatching { device.name }.getOrNull() ?: "未知藍牙裝置"
            Surface(color = Color(0xFF263448), shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth().clickable { onConnect(device) }) {
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text(name, color = Color.White); Text(runCatching { device.address }.getOrDefault(""), color = Color.Gray, fontSize = 10.sp) }
                    Text("連線", color = Accent, fontSize = 12.sp)
                }
            }
        }
        if (connectedHost != null) {
            Text("已連線：${runCatching { connectedHost.name }.getOrNull() ?: "藍牙主機"}", color = Accent, fontSize = 12.sp)
            Text("觸控板：單指移動、雙指捲動、單指點擊、雙指右鍵", color = Color.Gray, fontSize = 12.sp)
            TouchpadSurface(
                modifier = Modifier.fillMaxWidth().height(168.dp),
                sensitivity = sensitivity,
                onMouse = onMouse,
                onClickMouse = onClickMouse,
                onRightClick = onRightClick,
                onScroll = onScroll
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("靈敏度", color = Color.Gray, fontSize = 12.sp)
                Slider(value = sensitivity, onValueChange = { sensitivity = it }, valueRange = .5f..2.5f, modifier = Modifier.weight(1f))
                Text("${(sensitivity * 100).toInt()}%", color = Accent, fontSize = 11.sp)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                TextButton(onClick = { onDragLock(!dragLocked) }) { Text(if (dragLocked) "解除拖曳" else "拖曳鎖定") }
                TextButton(onClick = onDisconnect) { Text("中斷") }
            }
            Text("鍵盤文字輸入（英文／數字／基本符號）", color = Color.Gray, fontSize = 12.sp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = keyboardText, onValueChange = { keyboardText = it }, modifier = Modifier.weight(1f), singleLine = true, label = { Text("輸入文字") })
                Button(onClick = { onText(keyboardText); keyboardText = "" }, enabled = keyboardText.isNotEmpty()) { Text("送出") }
            }
            Text("鍵盤快捷鍵", color = Color.Gray, fontSize = 12.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                TextButton(onClick = { onKey(0x50) }) { Text("←") }
                TextButton(onClick = { onKey(0x52) }) { Text("↑") }
                TextButton(onClick = { onKey(0x51) }) { Text("↓") }
                TextButton(onClick = { onKey(0x4F) }) { Text("→") }
                TextButton(onClick = { onKey(0x28) }) { Text("Enter") }
                TextButton(onClick = { onKey(0x29) }) { Text("Esc") }
            }
        }
        Text("注意：部分手機廠商未開放 HID Device Profile。電視端需先從藍牙設定配對手機；是否支援取決於手機系統與電視型號。", color = Color.Gray, fontSize = 11.sp)
    }
}

@Composable
private fun AirMousePanel(connected: Boolean, onMouse: (Int, Int) -> Unit) {
    val context = LocalContext.current
    val sensorManager = remember { context.getSystemService(SensorManager::class.java) }
    val gyro = remember(sensorManager) { sensorManager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE) }
    val mapper = remember { GyroscopeMotionMapper() }
    var enabled by remember { mutableStateOf(false) }
    var sensitivity by remember { mutableFloatStateOf(1f) }
    mapper.sensitivity = sensitivity

    DisposableEffect(enabled, connected, gyro, sensorManager) {
        if (enabled && connected && gyro != null && sensorManager != null) {
            mapper.reset()
            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    val delta = mapper.map(event.values[0], event.values[1], event.timestamp)
                    if (delta != null && (delta.first != 0 || delta.second != 0)) onMouse(delta.first, delta.second)
                }
                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            }
            sensorManager.registerListener(listener, gyro, SensorManager.SENSOR_DELAY_GAME)
            onDispose { sensorManager.unregisterListener(listener) }
        } else onDispose { mapper.reset() }
    }

    Column(Modifier.fillMaxWidth().background(SurfaceDark, RoundedCornerShape(22.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("陀螺儀空中滑鼠", color = Accent, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(when { !connected -> "請先連線藍牙 HID 電視"; gyro == null -> "此手機沒有可用的陀螺儀感測器"; else -> "移動手機即可控制電視上的滑鼠游標" }, color = Color.LightGray, fontSize = 12.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text("啟用空中滑鼠", color = Color.White); Text("以手機旋轉方向控制游標", color = Color.Gray, fontSize = 11.sp) }
            Switch(checked = enabled, onCheckedChange = { enabled = it }, enabled = connected && gyro != null)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("靈敏度", color = Color.Gray, fontSize = 12.sp)
            Slider(value = sensitivity, onValueChange = { sensitivity = it }, valueRange = .25f..3f, modifier = Modifier.weight(1f), enabled = connected && gyro != null)
            Text("${(sensitivity * 100).toInt()}%", color = Accent, fontSize = 11.sp)
        }
        OutlinedButton(onClick = { mapper.reset() }, enabled = connected && gyro != null) { Text("重新校正起始位置") }
        Text("使用陀螺儀角速度換算相對游標位移；暫停開關可停止感測。建議先以低靈敏度測試，再依電視游標速度調整。", color = Color.Gray, fontSize = 11.sp, lineHeight = 17.sp)
    }
}

@Composable
private fun PhoneKeyboardPanel(
    connected: Boolean,
    onSend: suspend (String) -> Boolean,
    onKey: (RemoteMessageCodec.Key) -> Unit
) {
    var text by remember { mutableStateOf("") }
    val keyboardScope = rememberCoroutineScope()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        Text("手機內建鍵盤輸入", color = Accent, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text("點選下方輸入框，使用手機原本的注音、拼音或其他輸入法；完成選字後按「傳送到電視」。請先讓電視上的搜尋或文字欄位取得焦點。", color = Color.LightGray, fontSize = 12.sp)
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("輸入繁體中文、英文或符號") },
            placeholder = { Text("使用手機內建輸入法…") },
            minLines = 2,
            maxLines = 4,
            enabled = connected,
            keyboardOptions = KeyboardOptions.Default,
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Accent, focusedLabelColor = Accent)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(onClick = { if (text.isNotEmpty()) keyboardScope.launch { if (onSend(text)) text = "" } }, enabled = connected && text.isNotEmpty(), modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Accent)) {
                Text("傳送到電視", color = Color(0xFF061018))
            }
            OutlinedButton(onClick = { text = "" }, enabled = text.isNotEmpty()) { Text("清除") }
        }
        Text("快捷按鍵", color = Color.Gray, fontSize = 12.sp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            TextButton(enabled = connected, onClick = { onKey(RemoteMessageCodec.Key.BACK) }) { Text("返回") }
            TextButton(enabled = connected, onClick = { onKey(RemoteMessageCodec.Key.DPAD_LEFT) }) { Text("←") }
            TextButton(enabled = connected, onClick = { onKey(RemoteMessageCodec.Key.DPAD_RIGHT) }) { Text("→") }
            TextButton(enabled = connected, onClick = { onKey(RemoteMessageCodec.Key.ENTER) }) { Text("Enter") }
        }
        if (!connected) Text("請先透過 Wi-Fi 搜尋並連線電視。", color = Color(0xFFFFC56E), fontSize = 12.sp)
        Text("文字透過 Android TV Remote v2 IME 通道傳送，不會逐字模擬英文按鍵；中文選字由手機內建輸入法完成。若電視端未提供 IME 功能，手機內建輸入法的中文文字無法保證透過 HID 傳送；HID 僅提供一般鍵盤按鍵事件。", color = Color.Gray, fontSize = 11.sp)
    }
}

@Composable
private fun TouchpadPanel(
    connected: Boolean,
    dragLocked: Boolean,
    onDragLock: (Boolean) -> Unit,
    onMouse: (Int, Int) -> Unit,
    onClickMouse: () -> Unit,
    onRightClick: () -> Unit,
    onScroll: (Int) -> Unit
) {
    var sensitivity by remember { mutableFloatStateOf(1f) }
    Column(Modifier.fillMaxWidth().background(SurfaceDark, RoundedCornerShape(22.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("觸控板", color = Accent, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(if (connected) "藍牙滑鼠已連線" else "請先在「藍牙 HID」頁面完成電視配對與連線", color = if (connected) Accent else Color.LightGray, fontSize = 12.sp)
        TouchpadSurface(
            modifier = Modifier.fillMaxWidth().height(270.dp),
            sensitivity = sensitivity,
            enabled = connected,
            onMouse = onMouse,
            onClickMouse = onClickMouse,
            onRightClick = onRightClick,
            onScroll = onScroll
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("游標速度", color = Color.Gray, fontSize = 12.sp)
            Slider(value = sensitivity, onValueChange = { sensitivity = it }, valueRange = .5f..2.5f, modifier = Modifier.weight(1f), enabled = connected)
            Text("${(sensitivity * 100).toInt()}%", color = Accent, fontSize = 11.sp)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { onDragLock(!dragLocked) }, enabled = connected, modifier = Modifier.weight(1f)) { Text(if (dragLocked) "解除拖曳鎖定" else "按住左鍵拖曳") }
            OutlinedButton(onClick = onRightClick, enabled = connected, modifier = Modifier.weight(1f)) { Text("右鍵") }
        }
        Text("操作：單指滑動移動游標；單指點一下為左鍵；雙指滑動捲動畫面；雙指點一下為右鍵。拖曳鎖定可持續按住左鍵，再滑動選取或拖曳。", color = Color.Gray, fontSize = 11.sp, lineHeight = 17.sp)
    }
}

@Composable
private fun TouchpadSurface(
    modifier: Modifier = Modifier,
    sensitivity: Float,
    enabled: Boolean = true,
    onMouse: (Int, Int) -> Unit,
    onClickMouse: () -> Unit,
    onRightClick: () -> Unit,
    onScroll: (Int) -> Unit
) {
    val mapper = remember { TouchpadMotionMapper(sensitivity) }
    SideEffect { mapper.sensitivity = sensitivity }
    Box(
        modifier.background(Color(0xFF0D1520), RoundedCornerShape(16.dp))
            .pointerInput(enabled, sensitivity) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val firstDown = awaitFirstDown(requireUnconsumed = false)
                    var maxFingerCount = 1
                    var moved = false
                    var previousPositions = mutableMapOf(firstDown.id to firstDown.position)
                    var accumulatedSingle = 0f
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        val pressed = event.changes.filter { it.pressed }
                        maxFingerCount = maxOf(maxFingerCount, pressed.size)
                        if (pressed.isEmpty()) {
                            event.changes.forEach { it.consume() }
                            break
                        }
                        if (pressed.size == 1 && maxFingerCount == 1) {
                            val change = pressed.first()
                            val delta = change.positionChange()
                            accumulatedSingle += kotlin.math.abs(delta.x) + kotlin.math.abs(delta.y)
                            if (accumulatedSingle > viewConfiguration.touchSlop) moved = true
                            if (moved) {
                                val mapped = mapper.cursorDelta(delta.x, delta.y)
                                if (mapped.first != 0 || mapped.second != 0) onMouse(mapped.first, mapped.second)
                            }
                        } else if (pressed.size >= 2) {
                            val active = pressed.filter { previousPositions.containsKey(it.id) }
                            if (active.isNotEmpty()) {
                                val averageY = active.map { it.positionChange().y }.average().toFloat()
                                val wheel = mapper.wheelDelta(averageY)
                                if (wheel != 0) { moved = true; onScroll(wheel) }
                            }
                        }
                        event.changes.forEach { change ->
                            if (change.pressed) previousPositions[change.id] = change.position else previousPositions.remove(change.id)
                            change.consume()
                        }
                    }
                    if (!moved) {
                        if (maxFingerCount >= 2) onRightClick() else onClickMouse()
                    }
                    mapper.reset()
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("◎", color = if (enabled) Accent else Color.Gray, fontSize = 34.sp)
            Text(if (enabled) "在此區域操作電視游標" else "尚未連線", color = Color.LightGray, fontSize = 13.sp)
            Text("單指移動・雙指捲動", color = Color.Gray, fontSize = 11.sp)
        }
    }
}

@Composable
private fun PlaceholderPanel(title: String, description: String) {
    Column(Modifier.fillMaxWidth().background(SurfaceDark, RoundedCornerShape(22.dp)).padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, color = Accent, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(description, color = Color.LightGray, fontSize = 14.sp, lineHeight = 22.sp)
        Text("此功能尚未完成，請勿視為已可使用", color = Color.Gray, fontSize = 12.sp)
    }
}
