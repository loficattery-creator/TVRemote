# Android TV Remote v2 — 遙控通道實作筆記

本文件記錄本專案使用的 Remote v2 訊息欄位。協定研究參考 `tronikos/androidtvremote2`（Apache-2.0）公開實作及其 `remotemessage.proto`；本專案採用獨立 Kotlin wire codec，並未複製其 Python 程式碼。

## 傳輸

- 遙控 TLS/TCP 連接埠：`6466`
- 配對 TLS/TCP 連接埠：`6467`（由前一階段處理）
- 每個 Protobuf 訊息前置 unsigned Varint 長度。
- 遙控通道必須使用已配對電視的 SHA-256 憑證指紋；憑證不符即拒絕連線。

## 握手

1. 電視傳送 `RemoteMessage.remote_configure`（外層欄位 1）。
2. 用戶端讀取電視 `code1` 支援旗標，與本機支援旗標取交集，再回傳 `remote_configure`。
3. 用戶端 `RemoteDeviceInfo` 提供 `unknown1=1`、`unknown2="1"`、套件識別及版本資訊。
4. 電視傳送 `remote_set_active`（外層欄位 2），用戶端回傳已啟用功能旗標。
5. 電視傳送 `remote_start`（外層欄位 40），代表遙控通道已初始化；其 `started` 布林值另代表電視電源狀態，不能用來判斷通道是否可用。

## 已支援功能旗標

| 功能 | 位元值 |
|---|---:|
| PING | 1 |
| KEY | 2 |
| POWER | 32 |
| IME | 4 |
| VOLUME | 64 |

## 訊息欄位

| 用途 | RemoteMessage 外層欄位 | 內容 |
|---|---:|---|
| 設定協商 | 1 | code1、device_info |
| 啟用協商 | 2 | active |
| Ping request | 8 | val1、val2 |
| Ping response | 9 | 回傳相同 val1 |
| Key inject | 10 | key_code、direction |
| IME key inject | 20 | app_info.counter、text_field_status.counter_field |
| IME batch edit | 21 | ime_counter、field_counter、edit_info（insert、start、end、value） |
| IME show request | 22 | remote_text_field_status.counter_field |
| TV 啟動／電源狀態 | 40 | started |
| 音量狀態 | 50 | volume_max、volume_level、volume_muted |

## 目前按鍵映射

- 方向：DPAD_UP 19、DPAD_DOWN 20、DPAD_LEFT 21、DPAD_RIGHT 22、DPAD_CENTER 23
- 系統：HOME 3、BACK 4、MENU 82、POWER 26、ENTER 66
- 音量：VOLUME_UP 24、VOLUME_DOWN 25、VOLUME_MUTE 164
- 媒體：PLAY_PAUSE 85、STOP 86、NEXT 87、PREVIOUS 88、REWIND 89、FAST_FORWARD 90、PLAY 126、PAUSE 127
- 按鍵方向：START_LONG 1、END_LONG 2、SHORT 3

## 尚待驗證

- 不同 Android TV / Google TV 廠牌對 feature flags、device_info 及按鍵支援的差異。
- 實際電視的握手、長時間連線、睡眠／喚醒、斷線重連行為。
- 音量控制目前接收電視回報的音量狀態；尚未實作 Remote v2 的音量調整訊息。
- IME batch edit 已依公開 schema 實作；仍需在不同 Android TV / Google TV 文字欄位實機確認計數器與 Unicode 組字行為。
