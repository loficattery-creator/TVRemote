# 建置與交付狀態 — v0.9.0

| 項目 | 狀態 | 說明 |
|---|---|---|
| Android 原始碼整理 | 已完成 | 第十五階段完整程式碼快照 |
| Gradle 建置設定 | 已設定 | AGP 8.7.3、Kotlin 2.0.21、Gradle 8.9 |
| GitHub Actions 工作流程 | 已設定 | 單元測試、Lint、Debug／Release APK |
| APK SHA-256／建置資訊 | 已加入 | Workflow Artifact |
| keystore 排除規則 | 已加入 | `.gitignore` 排除私密金鑰 |
| GitHub Repository | 尚未建立 | 目標 `loficattery-creator/TVRemote` |
| GitHub Actions 執行 | 尚未執行 | Repository 建立並推送後才會觸發 |
| 完整 Android Gradle Build | 尚未驗證 | 本地環境缺少 Android SDK／Gradle |
| 正式簽章 APK | 尚未產生 | 等待擁有者設定正式 keystore Secrets |
| 手機／電視實機驗收 | 尚未完成 | Bluetooth HID、IME、Wi-Fi Remote v2 |

**請勿將「CI 設定完成」視為「APK 已成功建置」。**
