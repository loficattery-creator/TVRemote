# GitHub 匯入與 CI 啟動（TV Remote v0.9.0）

目標 Repository：`loficattery-creator/TVRemote`  
建議可見度：Public  
預設分支：`main`

## 1. 建立空 Repository

目前 GitHub 連線工具沒有建立 Repository 的操作，因此需要由 Repository 擁有者在 GitHub 建立：

1. 登入 `loficattery-creator` 帳號。
2. 開啟 https://github.com/new
3. Repository name 填入 `TVRemote`。
4. 選擇 Public。
5. README、.gitignore、License 都先不要勾選，建立空 Repository。

## 2. 匯入原始碼

1. 解壓縮本 ZIP。
2. 進入 `TVRemote-Integration-Audit` 專案根目錄（確認可以看到 `settings.gradle.kts`、`app/`、`.github/`）。
3. 使用 GitHub Desktop 或本機 Git 將整個目錄內容推送至 `main`；不要把外層 ZIP 解壓資料夾再多包一層。
4. 確認 GitHub 網頁根目錄直接顯示 `settings.gradle.kts`、`app/`、`.github/workflows/android-ci.yml`。

## 3. 啟動自動建置

推送 `main` 後，開啟 Repository 的 Actions 頁面，選擇 `Android CI`。工作流程會執行：

- JDK 17 與 Gradle 8.9 環境設定
- `:app:testDebugUnitTest`
- `:app:lintDebug`
- `:app:assembleDebug`
- `:app:assembleRelease`
- APK SHA-256 清單與建置資訊

成功後，在該次 Workflow run 的 Artifacts 下載 Debug APK、Release APK 候選檔及建置報告。

## 4. 正式簽章（可稍後設定）

不要把 `.jks`、`.keystore` 或密碼提交到 Git。若要產生正式簽章 Release APK，請在 Repository Settings → Secrets and variables → Actions 新增：

- `TVREMOTE_KEYSTORE_BASE64`：keystore 檔案的 Base64 內容
- `TVREMOTE_STORE_PASSWORD`：keystore 密碼
- `TVREMOTE_KEY_ALIAS`：金鑰別名
- `TVREMOTE_KEY_PASSWORD`：金鑰密碼

Workflow 會在 Runner 暫存目錄還原 keystore，工作完成後由 GitHub Runner 回收。請自行安全備份原始 keystore；遺失可能影響未來 APK 更新簽章連續性。

## 5. 本階段限制

- GitHub Repository 尚未由工具建立；需要擁有者建立空 Repository。
- 尚未有 GitHub Actions 實際執行結果。
- 本機工作環境沒有 Android SDK／Gradle，尚未完成完整 Android Gradle 建置。
- 沒有正式 keystore 時，Release APK 是未簽章候選檔，不是正式可發布版本。
- Bluetooth HID、手機原生輸入法及 Android TV Remote v2 仍需不同手機與電視實機驗收。
