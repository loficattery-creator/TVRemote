# TV Remote — Android TV / Google TV 遙控器

> **目前版本：v0.9.0（GitHub Actions Debug 建置已成功）**。這是全新獨立專案，不依賴或移植任何舊 Remote 專案。

## 專案方向

- Android 手機控制 Android TV / Google TV。
- Wi-Fi：Android TV Remote Protocol v2，支援搜尋、PIN 配對、TLS 憑證鎖定、方向鍵、系統按鍵、音量與媒體控制。
- Bluetooth HID：手機透過 Android BluetoothHidDevice Profile 提供真正的藍牙滑鼠與鍵盤報告。
- 觸控板、手機內建輸入法文字輸入、Bluetooth HID 鍵盤與滑鼠；外接實體鍵盤轉送與陀螺儀空中滑鼠已加入；仍待不同手機與電視實機驗收。
- 全繁體中文（台灣用語）。
- 不加入 App 內更新檢查、更新提示或更新下載入口；GitHub Release 仍可作為正式 APK 發布渠道。

## 第八階段已整合

- Android NSD/mDNS 搜尋 `_androidtvremote2._tcp.`，列出同一網路找到的 Android TV / Google TV。
- 點選未配對裝置，透過 TLS 6467 啟動配對，輸入電視顯示的 6 位十六進位 PIN。
- 成功配對後保存電視憑證 SHA-256 指紋，並自動連接 TLS 6466 遙控通道。
- 已配對裝置再次搜尋到時，可直接以保存的指紋驗證連線。
- 遙控 UI 已接上 D-Pad、確認、返回、首頁、選單、音量加減、靜音、上一首、播放/暫停、下一首及中斷連線。
- 顯示連線狀態、裝置名稱、錯誤訊息與可取得的音量狀態。
- 配對及連線阻塞式 I/O 移至背景執行緒。
- GitHub Actions 加入單元測試步驟；版本號 0.3.0（versionCode 3）。

## 第九階段已加入：Bluetooth HID 基礎

- 新增 `BluetoothHidController`：取得 Android Bluetooth HID Device Profile、註冊 HID SDP、監聽主機連線狀態、連線已配對藍牙主機、傳送滑鼠／鍵盤報告。
- 新增 `HidReportCodec`：合併滑鼠與鍵盤的 HID Report Descriptor；滑鼠 Report ID 1（按鍵、X/Y 位移、滾輪），鍵盤 Report ID 2（修飾鍵與最多 6 個按鍵 usage）。
- UI 新增「藍牙 HID」頁籤：初始化 HID、註冊服務、開啟可被搜尋模式、跳轉系統藍牙設定、列出已配對裝置、連線及測試觸控區／鍵盤快捷鍵。
- Android 12+ 會要求 `BLUETOOTH_CONNECT` 與 `BLUETOOTH_ADVERTISE` 權限；Bluetooth HID Device Profile 需 Android 9+。
- 電視端配對方式：先啟用 HID，讓手機進入可被搜尋模式，再由電視的藍牙設定搜尋並配對手機；配對後回到 App 更新已配對裝置並連線。
- 加入 HID report codec 單元測試：報告長度、位移範圍、鍵盤按鍵槽及 Report ID。

## 第十階段已加入：多點觸控板

- 新增獨立「觸控板」頁籤，與 Bluetooth HID 連線狀態連動。
- 單指滑動轉換為 HID X/Y 游標位移，支援可調整游標速度（50%–250%）及小數位移累積。
- 雙指滑動轉換為 HID 滾輪報告，保留小幅移動累積，降低細微手勢遺失。
- 單指點擊送出左鍵；雙指點擊送出右鍵。
- 拖曳鎖定可持續按住左鍵，搭配單指滑動完成拖曳操作。
- 藍牙 HID 頁面同步使用同一觸控板手勢元件。
- 新增 `TouchpadMotionMapper` 單元測試，驗證游標速度、滾輪方向及靈敏度範圍。
- 版本更新為 0.4.0（versionCode 4）。


## 第十一階段已加入：手機內建輸入法

- 新增 Remote v2 IME 功能協商（Feature IME = 4），只有電視宣告支援時才啟用文字輸入。
- 新增 `RemoteMessageCodec.textInput()`，使用 `remote_ime_batch_edit`（RemoteMessage 欄位 21）送出已完成組字的文字，支援 UTF-8／Unicode，包括繁體中文與 emoji。
- 解析電視回傳的 `remote_ime_key_inject` 與 `remote_ime_show_request`，取得目前輸入欄位的 IME counter / field counter。
- 「鍵盤」頁面改用手機原生輸入框；點選輸入框後直接呼叫手機目前設定的輸入法（例如注音、倉頡、拼音、Gboard 等），完成選字後按「傳送到電視」。不自行製作注音鍵盤。
- 加入返回、左右方向及 Enter 快捷鍵；傳送文字前需先連線電視，並讓電視上的搜尋／文字欄位取得焦點。
- 若電視 Remote v2 服務未宣告 IME 功能，會提示檢查電視端服務版本；Bluetooth HID 僅傳送一般鍵盤按鍵事件，不能保證傳送手機注音選字後的中文文字。
- 版本更新為 0.5.0（versionCode 5）。

## 第十六階段：GitHub Actions 建置驗證

- Repository：`loficattery-creator/TVRemote`，預設分支 `main`。
- GitHub Actions Run #21 已成功完成單元測試、Android Lint、Debug APK 建置及 Artifact 上傳。
- 成功建置的版本為 `0.9.0`（versionCode 9），Artifact 名稱：`TVRemote-v0.9.0-debug`。
- 建置 commit：`48337b594877cd6cf9a7a3935c80b27f4044ad1b`。
- CI 使用 JDK 17、Gradle 8.9；目前 workflow 直接建置 Repository 內的原始碼，不再於建置時解壓舊匯入 ZIP。
- Debug APK 是測試用途；尚未建立正式 GitHub Release，也尚未取得正式簽章 keystore。

## 開發階段紀錄

1. **Android 專案骨架**：Kotlin、Jetpack Compose、Material 3、繁體中文暗色介面與 CI 初始設定。
2. **Wi-Fi 裝置探索**：NSD/mDNS 搜尋 Android TV Remote v2 服務。
3. **配對封包基礎**：Varint length-delimited Protobuf framing 與配對狀態定義。
4. **用戶端身分安全**：Android Keystore RSA 私鑰及加密保存的用戶端憑證。
5. **PIN 配對協定**：Polo Protobuf 封包、PIN digest/check-byte 驗證。
6. **TLS 配對基礎**：6467 配對流程、配對成功後保存電視憑證指紋。
7. **Remote v2 遙控通道**：6466 TLS 連線、功能協商、啟動握手、Ping 回應、按鍵及音量狀態訊息。
8. **Wi-Fi UI 整合**：搜尋、配對、連線及主要遙控按鍵接入 Compose UI。
9. **Bluetooth HID 基礎**：HID Device profile、滑鼠／鍵盤報告、配對入口、游標控制區及 ASCII 鍵盤輸入。
10. **多點觸控板手勢**：單指游標、雙指捲動、點擊／右鍵、拖曳鎖定及速度調整。
11. **手機內建輸入法**：使用系統 IME 完成注音／拼音選字，透過 Remote v2 IME batch edit 傳送 Unicode 文字。

## 平台策略

- Android 8+（API 26）：Wi-Fi 遙控目標支援。
- Android 9+（API 28）：Bluetooth HID 目標支援；仍需依手機廠商、Bluetooth HID profile 與電視型號實測。

## 安全設計

- 用戶端 RSA 私鑰由 Android Keystore 管理，不匯出。
- 初次配對使用電視畫面 PIN 衍生的 secret 驗證；成功後保存電視憑證 SHA-256 指紋。
- 6466 遙控連線必須比對已保存的電視憑證指紋；憑證變更時拒絕連線。
- 不在程式碼或一般偏好設定中保存私鑰或 PIN。

## 建置方式

使用 Android Studio、JDK 17、Android SDK 35 開啟專案。現行 GitHub Actions workflow：`.github/workflows/import-and-build.yml`。

```bash
gradle --no-daemon :app:testDebugUnitTest
gradle --no-daemon :app:lintDebug
gradle --no-daemon :app:assembleDebug
gradle --no-daemon :app:assembleRelease
```

目前已驗證的 CI 流程使用 JDK 17 與 Gradle 8.9，依序執行單元測試、Android Lint、Debug APK 建置，並上傳 Debug APK Artifact（保留 30 天）。現行 workflow 尚未執行 Release APK 建置；Gradle 由 `gradle/actions/setup-gradle@v4` 安裝 8.9。

### Release 簽章設定

Release build 僅在提供以下四個 GitHub Actions Secrets 時簽章：

- `TVREMOTE_KEYSTORE_BASE64`：正式 keystore 檔案的 Base64 內容（目前 `app/build.gradle.kts` 使用的是 `TVREMOTE_STORE_FILE` 環境變數；需先將 workflow 的 Secret 解碼步驟接通，才能完成簽章建置）。
- `TVREMOTE_STORE_PASSWORD`
- `TVREMOTE_KEY_ALIAS`
- `TVREMOTE_KEY_PASSWORD`

正式簽章流程尚未接入目前的 workflow；在完成 Secret 解碼與環境變數設定前，不應宣稱 Release APK 已簽章。請勿把 keystore 或密碼寫入 Repository。未提供完整簽章資料時，`assembleRelease` 只會產生**未簽章 Release 候選 APK**，不可當作正式可安裝發布檔。Debug APK 由 Android Gradle Plugin 的 debug key 簽署，只供測試，不可作為正式發布簽章。正式發布前需由專案擁有者安全管理自己的 keystore，且不可將 keystore 或密碼提交到 Git。

### 建置版本

- versionName：`0.9.0`
- versionCode：`9`
- applicationId：`tw.loficattery.tvremote`
- minSdk：`26`（Android 8）
- targetSdk／compileSdk：`35`
- Java／Kotlin bytecode target：`17`

## 尚未完成與驗收限制

- Bluetooth HID 基礎及多點觸控板手勢已加入，但尚未在不同手機品牌及 Android TV 實機完成配對／連線驗收；外接實體鍵盤全域轉送及陀螺儀空中滑鼠已加入，仍待不同手機與電視實機驗收。
- 手機內建輸入法整合已完成程式碼與協定 codec；不同電視 Remote v2 服務對 IME 功能支援程度不同，仍需實機驗證繁體中文輸入。語音控制及自動斷線重連尚未加入。
- 尚未在真實 Android TV / Google TV 上完成 PIN 配對與按鍵驗收。
- GitHub Actions Run #21 已成功完成單元測試、Lint 與 Debug APK 建置；尚未完成正式簽章 Release APK。
- 尚未建立 GitHub Release；目前 Debug APK 透過 Actions Artifact 提供下載。
- NSD 探索需要手機與電視位於可互通的區域網路；訪客網路、AP 隔離或 VLAN 規則可能阻擋探索與連線。

## Bluetooth HID 平台參考

- Android 官方 `BluetoothHidDevice` API（API 28 起）：https://developer.android.com/reference/android/bluetooth/BluetoothHidDevice
- `BluetoothHidDeviceAppSdpSettings` SDP 設定：https://developer.android.com/reference/android/bluetooth/BluetoothHidDeviceAppSdpSettings
- Android 官方說明：HID 應用需保持前景，否則系統可能自動解除註冊；不同 OEM 對 HID Device profile 的實作仍須實機確認。

## 協定研究參考

Remote v2 協定研究參考 `tronikos/androidtvremote2`（Apache-2.0）公開實作。本專案使用獨立 Kotlin Protobuf wire codec，沒有複製其 Python 原始碼。IME 欄位與計數器處理依據其公開的 `remotemessage.proto` 與 `remote.py` 協定行為實作。協定筆記位於 `docs/protocol/remote-v2-notes.md`。


## 第十二階段：外接鍵盤與陀螺儀空中滑鼠（v0.6.0）

- 外接實體鍵盤直送：在「藍牙 HID」頁面連線電視後，開啟「外接實體鍵盤直送電視」，手機連接的 USB／藍牙實體鍵盤按鍵會轉為 USB HID keyboard report。支援英文字母、數字、常用標點、方向鍵、Enter、Esc、Backspace、Tab、功能鍵及 Ctrl／Shift／Alt／Meta 修飾鍵。
- 陀螺儀空中滑鼠：使用手機陀螺儀角速度換算相對滑鼠位移，可開關、調整靈敏度及重新校正起始位置。
- 實體鍵盤轉送預設關閉，避免影響手機本身輸入；啟用後建議使用手機以外接鍵盤操作電視。
- 中文文字仍使用手機內建輸入法，經 Wi-Fi Remote v2 IME 通道傳送；Bluetooth HID 僅傳送一般鍵盤按鍵，不會把中文注音組字轉成 HID 字元。
- 新增 GyroscopeMotionMapper 與 PhysicalKeyboardMapper 單元測試。
- 版本更新為 0.6.0（versionCode 6）。

### 尚待驗收

本階段尚未在 Android SDK／Gradle 環境完成完整 Android 建置，亦未在實機確認各廠牌陀螺儀軸向、外接鍵盤事件來源及電視 HID 相容性。Android HID profile 仍需手機廠商支援。


## 第十三階段：雙通道整合與連線健康管理（v0.7.0）

- 首頁同時顯示 Wi-Fi Remote v2 與 Bluetooth HID 的獨立連線狀態，不再用單一「已連線」狀態掩蓋另一通道的斷線。
- 新增 `ConnectionHealthCoordinator`，分別管理 Wi-Fi 與 Bluetooth 通道狀態，並提供偏好通道與可用通道回退判斷。
- 新增 `ReconnectBackoff` 有界指數退避計算（1 秒起始、最高 30 秒），供後續安全重連流程使用；本版尚未自動重連，以免覆蓋使用者手動中斷。
- 新增連線狀態與退避策略單元測試。
- Wi-Fi 與藍牙仍可獨立使用；Wi-Fi IME 中文文字輸入與 Bluetooth HID 按鍵／滑鼠輸入維持各自傳輸通道。
- 版本更新為 0.7.0（versionCode 7）。

### 第十三階段驗收限制

本階段完成連線狀態整合與重連退避策略基礎，但尚未啟用自動重連；需先在實機確認不同 OEM 的 Bluetooth HID 前景限制、Wi-Fi Remote v2 斷線行為及手動斷線語意，再實作不會意外重新連線的自動恢復。完整 Android Gradle 建置與電視實機測試仍待執行。


## 第十四階段：整合稽核與輸入安全修正（v0.8.0）

- 完成 Wi-Fi Remote v2、Bluetooth HID、觸控板、手機原生 IME、外接鍵盤與陀螺儀模組的整合稽核。
- 修正實體鍵盤左右側 Ctrl／Shift／Alt／Meta 修飾鍵辨識，優先使用 Android 左右側 MetaState，並以實際 modifier KeyEvent 的 down/up 更新對應 HID bit，避免右側修飾鍵被誤判成左側。
- Bluetooth HID 中斷及控制器關閉前，先送出滑鼠／鍵盤 release report，降低電視端游標按鍵或鍵盤按鍵卡住的風險。
- 新增左右側修飾鍵及左右修飾鍵同時按下的單元測試。
- 版本更新為 0.8.0（versionCode 8）。

### 第十四階段驗收狀態

- 已完成原始碼靜態稽核與上述修正。
- 純 Kotlin 模組（HID report codec、觸控板／陀螺儀轉換、連線退避邏輯）可獨立編譯驗證。
- 尚未完成 Android Gradle 全專案建置、Android 單元測試完整執行及手機／電視實機驗收；不得視為正式 APK 已建置。
- 外接鍵盤全域轉送需在實機確認不同 Android 廠牌的 KeyEvent 與修飾鍵 MetaState 行為。
- 自動重連仍未啟用；使用者手動中斷不會觸發自動重連。


## 第十五階段：正式建置流程準備（v0.9.0）

- App 版本更新為 `0.9.0`（versionCode 9）。
- 明確加入 `kotlinx-coroutines-android` 依賴，避免主程式依賴其他 AndroidX 套件的傳遞依賴提供 Coroutine API。
- GitHub Actions 固定 JDK 17、Gradle 8.9，依序執行單元測試、Android Lint、Debug APK 與 Release APK 建置。
- CI 分別上傳 Debug APK 與 Release APK 候選檔，保存 30 天。
- 加入以 GitHub Secrets 提供的 keystore 簽章設定；沒有完整簽章資料時，Release APK 明確視為未簽章候選檔。
- 沒有將任何 keystore、密碼或私人簽章資料放入原始碼。

### 第十五階段驗收限制

- GitHub Actions 已成功完成 Run #21 的單元測試、Lint 與 Debug APK 建置。
- 尚未取得專案擁有者的正式 Release keystore；即使 CI 成功建置 Release variant，也不能在沒有簽章資料時視為正式發布 APK。
- 手機與電視實機配對、藍牙 HID、觸控板、空中滑鼠及中文 IME 驗收仍待執行。
