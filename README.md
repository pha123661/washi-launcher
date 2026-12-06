# YAEL — Yet Another E-Ink Launcher

專為 7 吋黑白墨水屏閱讀器（實測於 **momoBOOK / 墨案 EPD108_A03**，Android 11，2 GB RAM）打造的瑞士報版極簡桌面。

**175 KB Release APK · 0 KB Graphics 記憶體 · 無 AndroidX / Compose 依賴 · 100% 純黑白軟體渲染（`RGB_565`）**

<table>
  <tr>
    <td><img src="docs/home.png" alt="首頁" width="220"/></td>
    <td><img src="docs/allapps.png" alt="所有程式" width="220"/></td>
    <td><img src="docs/settings.png" alt="設定" width="220"/></td>
    <td><img src="docs/frontlight.png" alt="前光與設定檔" width="220"/></td>
  </tr>
  <tr>
    <td align="center"><sub>首頁（極簡月曆 + 5 格報版）</sub></td>
    <td align="center"><sub>所有程式（注音/拼音排序 + 隱藏）</sub></td>
    <td align="center"><sub>空間對應報版設定</sub></td>
    <td align="center"><sub>長按前光：即時亮度色溫</sub></td>
  </tr>
</table>

---

## 核心特色

- **3–7 格專屬瑞士報版構圖**：依實際格數自動切換 3C / 4A / 5A / 6C / 7A 幾何網格（4px 外框＋單次 2px 內線），扁寬格自動橫排圖文；未滿 3 格自動補上極簡 `+` 佔位。
- **內建極簡月曆小工具**：零行程雜訊、週日開頭、反黑標示今日；依格子尺寸自動在完整月曆／橫向週條／撕頁日曆間切換。首頁顯示月曆時，頂欄自動隱藏重複日期。
- **孤立進程圖示包（`:picker`）**：支援標準 Android 圖示包（如 Arcticons Day/Night）。解析 `appfilter.xml` 與烘焙 1-bit PNG 全在獨立 `:picker` 進程完成，關閉即 `killProcess()` 回收，**絕不把 29 MB 外部 APK 的 `resources.arsc` 常駐進 Home 記憶體**。
- **實體按鍵自由錄製**：不寫死上下鍵假設，直接錄製任意硬體 `keyCode`（自動免疫系統反轉開關、180° 旋轉與藍牙翻頁器），單頁即時擷取並指派開啟 App 或硬體工具。
- **可自訂底欄與長按互動**：右側固定錨定 25% `工具`（長按直進設定），左側 75% 依啟用動作數動態均分；支援全刷、前光、Wi-Fi（即時顯示 SSID）、休眠、夜間反白。
- **All-Apps 清單**：零搜尋列干擾、細分隔線、支援注音／拼音中文排序、一鍵 `★` 釘選首頁、隱藏程式與一鍵切換顯示全部，支援實體鍵翻頁。

---

## 硬體與系統 Hook 架構

YAEL 以零背景輪詢為原則，所有硬體操作集中在 [`HardwareBridge.kt`](app/src/main/java/dev/yael/launcher/HardwareBridge.kt)，只在互動當下或前景事件觸發：

```mermaid
flowchart LR
    UI["BroadsheetView / Dialogs<br/>(主進程 · RGB_565 · 0 KB Graphics)"]

    subgraph Hooks["Hardware & System Hooks"]
        EINK["全刷 FULL_REFRESH<br/>EinkManager.sendOneFullFrame()"]
        LED["雙色溫前光 FRONTLIGHT<br/>MoanLedParam 查表 → su 寫入 /proc/aw99703*"]
        WIFI["Wi-Fi 狀態與切換<br/>NetworkCallback + su cmd wifi status / svc wifi"]
        SLEEP["休眠 SLEEP<br/>su input keyevent 223"]
        KEYS["實體鍵錄製與攔截<br/>KeyEvent keyCode → Map 查表"]
    end

    PICKER["IconPickerActivity (:picker)<br/>串流解析 APK → 烘焙 PNG → killProcess()"]

    UI -->|零 Root| EINK
    UI -->|單擊循環 / 長按即時滑桿| LED
    UI -->|僅前景監聽，背景退訂| WIFI
    UI -->|單擊休眠| SLEEP
    UI -->|主畫面直達 / 清單翻頁| KEYS
    UI -.->|IPC 啟動| PICKER
    PICKER -.->|寫入 filesDir/icons/*.png| UI
```

| Hook | 實作介面 | 權限需求 | 備註 |
| --- | --- | --- | --- |
| **硬體全刷** | `getSystemService("eink").sendOneFullFrame()` | 無（失敗退回 `setprop`） | 耗時 ~1 ms |
| **雙色溫前光** | `android.os.MoanLedParam` 查表 + `/proc/aw99703{,_sec}/*` + `mogu_*_led_*` | Root (`su`) | 同步寫入 `led_*_val_last`，休眠喚醒不跑位 |
| **Wi-Fi 切換 / SSID** | `svc wifi enable\|disable` + `cmd wifi status` + `ConnectivityManager.NetworkCallback` | Root (`su`)（無 Root 退回系統面板） | 定位關閉時仍可顯示真實 SSID |
| **螢幕休眠** | `input keyevent 223` (`KEYCODE_SLEEP`) | Root (`su`) | 避開 `KEYCODE_POWER` 誤喚醒競態 |
| **圖示包烘焙** | `android:process=":picker"` 獨立進程 | 無 | 避免外部 `resources.arsc` 常駐污染 Home PSS |

---

## 編譯與安裝

需要 JDK 17 與 Android SDK（API 30）：

```bash
export JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home
./gradlew assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

AOT 編譯並設為預設桌面（選用）：

```bash
adb shell cmd package compile -m speed -f dev.yael.launcher
adb shell cmd package set-home-activity dev.yael.launcher/.MainActivity
```

> **Root 說明**：前光、Wi-Fi 靜默開關／SSID 顯示與休眠需 Magisk 授權 `dev.yael.launcher`；未 Root 裝置仍可正常使用桌面、全刷、圖示包、月曆與實體鍵啟動。

---

## 檔案結構

```text
app/src/main/java/dev/yael/launcher/
├── MainActivity.kt        # 生命週期、前景廣播與網路監聽、事件分派
├── BroadsheetView.kt      # 1-bit 軟體繪製主畫面（頂欄 / 報版網格 / 月曆 / 底欄）
├── LayoutSpec.kt          # 3–7 格幾何版面定義表（3C / 4A / 5A / 6C / 7A）
├── AllAppsDialog.kt       # 所有程式清單、隱藏切換、注音/拼音排序、底部設定欄
├── SettingsDialogs.kt     # 報版設定頁、單頁即時按鍵錄製器、前光與設定檔面板
├── HardwareBridge.kt      # 全刷、雙色溫前光、Wi-Fi、休眠硬體橋接
├── ConfigStore.kt         # AtomicFile JSON 設定持久化與啟動看門狗
├── AppCatalog.kt          # LauncherApps 查詢與 ICU 注音／拼音排序
├── IconPackCodec.kt       # 圖示包 XML 串流解析與 1-bit 單色 PNG 烘焙
└── IconPickerActivity.kt  # :picker 獨立進程圖示選擇與自動同步
```
