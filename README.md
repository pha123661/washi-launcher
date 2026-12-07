# 和紙 · Washi Launcher

**給墨水屏閱讀器的極簡黑白桌面。**

像和紙一樣安靜、純粹。純黑白、零動畫、無廣告、94 KB，適用各種尺寸與有無 Root 的 Android 墨水屏裝置。

<p align="center">
  <img src="docs/home.png" alt="Washi Launcher 首頁" width="440"/>
  <br/>
  <sub>截圖使用 <a href="https://github.com/Arcticons-Team/Arcticons">Arcticons Day/Night</a> 圖示包。</sub>
</p>

---

## 特色

- **墨水屏優先**：純黑白顯示、無過場動畫、支援白紙黑墨與夜間反白，頂欄時鐘自動同步系統 12／24 小時制。
- **3–7 格自適應首頁**：依放置數量自動排版，可放入常用程式或內建極簡月曆，長按直接拖曳換位。
- **支援圖示包**：相容標準 Android 圖示包（例如截圖使用的 Arcticons Day/Night），可個別替換圖示與名稱。
- **直覺翻頁與實體鍵**：所有程式與圖示選擇器支援左右滑動或實體鍵翻頁；可自由錄製側邊翻頁鍵或藍牙翻頁器直接啟動程式。
- **可自訂底欄**：依裝置支援度自由配置全刷、前光、Wi-Fi、休眠、反白；長按各項皆可進入細部設定。
- **極致輕量**：94 KB APK、零第三方框架、無網路存取權限，低記憶體閱讀器也能順暢常駐。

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

## 硬體與系統整合

前光、靜默 Wi-Fi 切換與休眠會自動偵測裝置權限與介面（已實測於 Boox 與墨案／Rockchip 平台）；未 Root 裝置仍可完整使用桌面、月曆、圖示包與實體鍵啟動。

```mermaid
flowchart LR
    WASHI["和紙 · Washi Launcher"]
    WASHI -->|原生服務 / 軟體回退| EINK["全刷<br/>EinkManager / 黑白清殘影"]
    WASHI -->|Root（可選）| LED["雙色溫前光<br/>MoanLedParam → /proc/aw99703*"]
    WASHI -->|前景監聽 / 系統面板| WIFI["Wi-Fi 切換與狀態<br/>NetworkCallback / Wi-Fi 面板"]
    WASHI -->|Root（可選）| SLEEP["立即休眠<br/>input keyevent 223"]
    WASHI -.->|獨立進程，用畢釋放| PICKER["圖示包瀏覽與轉檔 (:picker)"]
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
