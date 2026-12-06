# YAEL

**Yet Another E-Ink Launcher** — 給墨水屏閱讀器的極簡黑白桌面。

純黑白、零動畫、無廣告、~175 KB，適用各種尺寸的 Android 墨水屏裝置。

<p align="center">
  <img src="docs/home.png" alt="YAEL 首頁" width="440"/>
  <br/>
  <sub>截圖使用 <a href="https://github.com/Arcticons-Team/Arcticons">Arcticons Day/Night</a> 圖示包。</sub>
</p>

---

## 特色

- **墨水屏優先**：純黑白顯示、無過場動畫、支援白紙黑墨與夜間反白。
- **3–7 格自適應首頁**：依放置數量自動排版，可放入常用程式或內建極簡月曆。
- **支援圖示包**：相容標準 Android 圖示包（例如截圖使用的 Arcticons Day/Night），可個別替換圖示與名稱。
- **實體按鍵快捷**：自由錄製側邊翻頁鍵或藍牙翻頁器，直接啟動程式或觸發工具；在程式清單亦可實體鍵翻頁。
- **可自訂底欄**：自由配置全刷、前光、Wi-Fi（即時顯示連線名稱）、休眠、反白；長按各項皆可進入細部設定。
- **極致輕量**：175 KB APK、零第三方框架、無網路存取權限，低記憶體閱讀器也能順暢常駐。

## 程式清單與設定

<table>
  <tr>
    <td align="center"><img src="docs/allapps.png" alt="所有程式" width="380"/></td>
    <td align="center"><img src="docs/settings.png" alt="設定" width="380"/></td>
  </tr>
  <tr>
    <td align="center"><sub>所有程式</sub></td>
    <td align="center"><sub>設定</sub></td>
  </tr>
</table>

---

## 硬體與系統 Hook

前光、靜默 Wi-Fi 切換與休眠透過系統介面串接（已實測於墨案 / Rockchip 平台）；未 Root 裝置仍可完整使用桌面、月曆、圖示包與實體鍵啟動。

```mermaid
flowchart LR
    YAEL["YAEL 主程式"]
    YAEL -->|原生服務| EINK["硬體全刷<br/>EinkManager.sendOneFullFrame()"]
    YAEL -->|Root| LED["雙色溫前光<br/>MoanLedParam → /proc/aw99703*"]
    YAEL -->|前景監聽 + Root| WIFI["Wi-Fi 切換與 SSID<br/>NetworkCallback / svc wifi / cmd wifi"]
    YAEL -->|Root| SLEEP["立即休眠<br/>input keyevent 223"]
    YAEL -.->|獨立進程，用畢釋放| PICKER["圖示包瀏覽與轉檔 (:picker)"]
```

<p align="center">
  <img src="docs/frontlight.png" alt="前光與設定檔" width="380"/>
  <br/>
  <sub>長按底欄前光開啟即時亮度／色溫與自訂設定檔</sub>
</p>

---

## 編譯與安裝

需要 JDK 17 與 Android SDK（API 30）：

```bash
./gradlew assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

可選：設為預設桌面並預編譯加速啟動：

```bash
adb shell cmd package set-home-activity dev.yael.launcher/.MainActivity
adb shell cmd package compile -m speed -f dev.yael.launcher
```
