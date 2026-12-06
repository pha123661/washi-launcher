package dev.yael.launcher

import android.app.Activity
import android.app.AlertDialog
import android.app.role.RoleManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Choreographer
import android.view.KeyEvent
import android.view.View
import android.view.Window
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.EditText
import android.widget.Toast
import java.io.FileDescriptor
import java.io.PrintWriter

fun applyImmersiveFullScreen(window: Window?, bgColor: Int? = null) {
    if (window == null) return
    if (bgColor != null) {
        window.statusBarColor = bgColor
        window.navigationBarColor = bgColor
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        window.setDecorFitsSystemWindows(false)
        window.insetsController?.let { c ->
            c.hide(WindowInsets.Type.systemBars())
            c.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    } else {
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_FULLSCREEN
            )
    }
}

class MainActivity : Activity() {
    companion object {
        private const val REQ_PICK_ICON = 1001
        private const val REQ_AUTO_SYNC = 1002
        private const val REQ_ROLE_HOME = 1003
    }

    private lateinit var store: ConfigStore
    private lateinit var catalog: AppCatalog
    private lateinit var hardware: HardwareBridge
    private lateinit var broadsheet: BroadsheetView

    private var config = YaelConfig()
    private val iconCache = HashMap<String, Bitmap?>()
    private var masthead = MastheadState()
    private var wifiSsid: String? = null
    private var pendingIconSlotIndex: Int = -1
    private var statusReceiverRegistered = false
    private var wifiCallbackRegistered = false

    private val statusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == WifiManager.WIFI_STATE_CHANGED_ACTION ||
                intent.action == WifiManager.NETWORK_STATE_CHANGED_ACTION
            ) {
                refreshWifiAsync()
            } else {
                refreshMasthead(intent)
            }
        }
    }

    private val wifiNetworkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = runOnUiThread { refreshWifiAsync() }
        override fun onLost(network: Network) = runOnUiThread { refreshWifiAsync() }
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) =
            runOnUiThread { refreshWifiAsync() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFormat(PixelFormat.RGB_565)
        overridePendingTransition(0, 0)

        store = ConfigStore(this)
        catalog = AppCatalog(this)
        hardware = HardwareBridge(this)

        val safeModeTriggered = store.markRenderPending()
        config = if (safeModeTriggered) {
            YaelConfig(initialized = true).also { store.save(it) }
        } else {
            store.load()
        }

        if (!config.initialized) {
            seedInitialConfig()
        } else {
            reconcilePinnedPackages()
        }

        broadsheet = BroadsheetView(
            context = this,
            onSlotTap = ::handleSlotTap,
            onSlotLongPress = ::handleSlotLongPress,
            onUtilityTap = ::handleUtilityTap,
            onUtilityLongPress = ::handleUtilityLongPress,
            onToolsTap = { AllAppsDialog(this, catalog, config.nightMode).show() },
            onToolsLongPress = { showYaelSettings() }
        )
        setContentView(broadsheet)
        applySystemBars()

        catalog.registerListener {
            runOnUiThread {
                reconcilePinnedPackages()
                renderAll()
            }
        }

        reloadIconBitmaps()
        refreshMasthead(null)
        renderAll()

        Choreographer.getInstance().postFrameCallback { store.clearRenderPending() }

        val appSlots = config.pinned.filterNot { it.component.startsWith("widget:") }
        if (appSlots.isNotEmpty() && appSlots.all { it.iconDrawable == null } && !config.globalIconPack.isNullOrBlank()) {
            triggerAutoSyncIcons()
        }
    }

    override fun onStart() {
        super.onStart()
        if (!statusReceiverRegistered) {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_TIME_TICK)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_BATTERY_CHANGED)
                addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
                addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION)
            }
            registerReceiver(statusReceiver, filter)
            statusReceiverRegistered = true
        }
        if (!wifiCallbackRegistered) {
            runCatching {
                val cm = getSystemService(ConnectivityManager::class.java)
                val req = NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                    .build()
                cm?.registerNetworkCallback(req, wifiNetworkCallback)
                wifiCallbackRegistered = true
            }
        }
        refreshMasthead(null)
        refreshWifiAsync()
    }

    override fun onResume() {
        super.onResume()
        applySystemBars()
        broadsheet.clearPress()
        refreshMasthead(null)
        refreshWifiAsync()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applySystemBars()
    }

    override fun onStop() {
        super.onStop()
        if (statusReceiverRegistered) {
            runCatching { unregisterReceiver(statusReceiver) }
            statusReceiverRegistered = false
        }
        if (wifiCallbackRegistered) {
            runCatching {
                getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(wifiNetworkCallback)
            }
            wifiCallbackRegistered = false
        }
    }

    override fun onDestroy() {
        catalog.unregisterListener()
        iconCache.values.forEach { it?.recycle() }
        iconCache.clear()
        super.onDestroy()
    }

    @Deprecated("Suppress back button on Home launcher")
    override fun onBackPressed() {
        broadsheet.clearPress()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val action = config.keyBindings[keyCode] ?: return super.onKeyDown(keyCode, event)
        if (event.repeatCount == 0) executeKeyAction(action)
        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        return if (keyCode in config.keyBindings) true else super.onKeyUp(keyCode, event)
    }

    private fun executeKeyAction(action: String) {
        when {
            action.startsWith("slot:") -> {
                val idx = action.removePrefix("slot:").toIntOrNull() ?: return
                handleSlotTap(idx)
            }
            action.startsWith("app:") -> {
                val entry = catalog.findByFlatKey(action.removePrefix("app:"))
                if (entry == null || !catalog.launch(entry.component)) notifyError("無法開啟程式")
            }
            action.startsWith("util:") -> {
                val uid = UtilityId.fromName(action.removePrefix("util:"), UtilityId.NONE)
                if (uid != UtilityId.NONE) handleUtilityTap(-1, uid)
            }
            action == "tools" -> AllAppsDialog(this, catalog, config.nightMode).show()
        }
    }

    private fun seedInitialConfig() {
        val all = catalog.loadAll(forceRefresh = true)
        val packs = IconPackCodec.discoverIconPacks(this)
        val packPkgs = packs.map { it.packageName }.toSet()
        val userApps = all
            .filter { !it.isSystemApp && it.packageName !in packPkgs }
            .sortedByDescending { it.firstInstallTime }
            .take(4)
        val seeded = userApps.map { PinnedSlot(component = it.flatKey) }
        val defaultPack = packs.firstOrNull { it.packageName == YaelConfig.DEFAULT_ICON_PACK }?.packageName
            ?: packs.firstOrNull { it.packageName.contains("arcticons", ignoreCase = true) }?.packageName
            ?: packs.firstOrNull()?.packageName
        val defaultColophon = if (hardware.capabilities.hasMoanLed && hardware.capabilities.suPath != null) {
            listOf(UtilityId.FULL_REFRESH, UtilityId.FRONTLIGHT, UtilityId.WIFI)
        } else {
            listOf(UtilityId.FULL_REFRESH, UtilityId.POLARITY, UtilityId.WIFI)
        }
        config = config.copy(
            pinned = seeded,
            colophon = defaultColophon,
            globalIconPack = defaultPack,
            initialized = true
        )
        store.save(config)
    }

    private fun reconcilePinnedPackages() {
        val installed = catalog.loadAll(forceRefresh = true)
        val valid = config.pinned.filter { slot ->
            if (slot.component.startsWith("widget:")) return@filter true
            val comp = slot.componentName() ?: return@filter false
            installed.any { it.component == comp || it.packageName == comp.packageName }
        }
        if (valid.size != config.pinned.size) {
            config = config.copy(pinned = valid)
            store.save(config)
        }
    }

    private fun reloadIconBitmaps() {
        iconCache.values.forEach { it?.recycle() }
        iconCache.clear()
        for (slot in config.pinned) {
            if (slot.component.startsWith("widget:")) continue
            iconCache[slot.component] = IconPackCodec.loadBakedBitmap(this, slot.component)
        }
    }

    private fun applySystemBars() {
        val bg = if (config.nightMode) Color.BLACK else Color.WHITE
        applyImmersiveFullScreen(window, bg)
    }

    private fun activePreset(): FrontlightPreset {
        val list = config.frontlightPresets.ifEmpty { YaelConfig.DEFAULT_FRONTLIGHT_PRESETS }
        return list[config.frontlightStep.coerceIn(0, list.lastIndex)]
    }

    private fun refreshMasthead(batteryIntent: Intent?) {
        val bat = batteryIntent?.takeIf { it.action == Intent.ACTION_BATTERY_CHANGED }
            ?: registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = bat?.getIntExtra(BatteryManager.EXTRA_LEVEL, 100) ?: 100
        val scale = bat?.getIntExtra(BatteryManager.EXTRA_SCALE, 100)?.coerceAtLeast(1) ?: 100
        val status = bat?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val prevWifi = masthead.wifiOn
        val wifiNow = hardware.isWifiEnabled()
        if (!wifiNow) wifiSsid = null
        masthead = masthead.copy(
            timeText = BroadsheetView.formatTime(),
            dateText = BroadsheetView.formatDate(),
            batteryPct = (level * 100) / scale,
            charging = charging,
            showBattery = config.showBattery,
            wifiOn = wifiNow,
            frontlightOn = activePreset().brightness > 0
        )
        if (prevWifi != wifiNow) renderAll() else broadsheet.updateMasthead(masthead)
    }

    private fun refreshWifiAsync() {
        hardware.probeWifiSsid { enabled, ssid ->
            val changed = (masthead.wifiOn != enabled) || (wifiSsid != ssid)
            masthead = masthead.copy(wifiOn = enabled)
            wifiSsid = ssid
            if (changed) renderAll()
        }
    }

    private fun notifyError(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    private fun renderAll() {
        val visualCount = config.pinned.size.coerceIn(YaelConfig.MIN_VISUAL_SLOTS, YaelConfig.MAX_PINNED)
        val renderSlots = List(visualCount) { idx ->
            val slot = config.pinned.getOrNull(idx)
            when {
                slot == null -> RenderSlot(idx, null, "", null)
                slot.component == RenderSlot.WIDGET_CALENDAR -> RenderSlot(idx, slot, "極簡月曆", null)
                else -> {
                    val entry = catalog.findByFlatKey(slot.component)
                    val title = slot.customLabel ?: entry?.label ?: slot.component.substringBefore('/')
                    RenderSlot(idx, slot, title, iconCache[slot.component])
                }
            }
        }
        val preset = activePreset()
        val colophonBtns = config.colophon
            .filter { it != UtilityId.NONE }
            .map { uid ->
                val label = when (uid) {
                    UtilityId.FULL_REFRESH -> "全刷"
                    UtilityId.FRONTLIGHT -> preset.name
                    UtilityId.WIFI -> when {
                        !masthead.wifiOn -> "離線"
                        !wifiSsid.isNullOrBlank() -> wifiSsid!!
                        else -> "Wi-Fi"
                    }
                    UtilityId.SLEEP -> "休眠"
                    UtilityId.POLARITY -> if (config.nightMode) "白紙" else "反白"
                    UtilityId.NONE -> ""
                }
                ColophonButton(uid, label, isTools = false)
            } + ColophonButton(null, "工具", isTools = true)

        broadsheet.updateState(config.nightMode, masthead, renderSlots, colophonBtns)
    }

    private fun handleSlotTap(index: Int) {
        val slot = config.pinned.getOrNull(index)
        if (slot == null) {
            broadsheet.clearPress()
            AllAppsDialog(this, catalog, config.nightMode, "釘選至第 ${index + 1} 格") { app ->
                pinAppAt(app, index)
            }.show()
            return
        }
        if (slot.component == RenderSlot.WIDGET_CALENDAR) {
            broadsheet.clearPress()
            return
        }
        val entry = catalog.findByFlatKey(slot.component)
        val ok = entry != null && catalog.launch(entry.component)
        if (!ok) {
            broadsheet.clearPress()
            notifyError("無法開啟程式")
        }
    }

    fun isDefaultLauncher(): Boolean {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolved = packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        return resolved?.activityInfo?.packageName == packageName
    }

    fun requestDefaultLauncher() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME) && !rm.isRoleHeld(RoleManager.ROLE_HOME)) {
                @Suppress("DEPRECATION")
                startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_HOME), REQ_ROLE_HOME)
                return
            }
        }
        val opened = runCatching {
            startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
            true
        }.getOrDefault(false)
        if (!opened) {
            runCatching { startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) }
        }
    }

    private fun handleSlotLongPress(index: Int) {
        val slot = config.pinned.getOrNull(index)
        if (slot == null) {
            AllAppsDialog(this, catalog, config.nightMode, "釘選至第 ${index + 1} 格") { app ->
                pinAppAt(app, index)
            }.show()
            return
        }
        if (slot.component == RenderSlot.WIDGET_CALENDAR) {
            val actions = arrayOf("調換版面位置", "從首頁移除")
            AlertDialog.Builder(this)
                .setTitle("極簡月曆")
                .setItems(actions) { _, which ->
                    when (which) {
                        0 -> showSwapDialog(index)
                        1 -> unpinApp(slot.component)
                    }
                }
                .show()
            return
        }
        val entry = catalog.findByFlatKey(slot.component)
        val title = slot.customLabel ?: entry?.label ?: slot.component
        val actions = arrayOf(
            "更換圖示",
            "調換版面位置",
            "自訂顯示名稱",
            "從首頁移除釘選",
            "應用程式資訊",
            "解除安裝"
        )
        AlertDialog.Builder(this)
            .setTitle(title)
            .setItems(actions) { _, which ->
                when (which) {
                    0 -> launchIconPicker(index, slot, title)
                    1 -> showSwapDialog(index)
                    2 -> showRenameDialog(index, slot, title)
                    3 -> unpinApp(slot.component)
                    4 -> entry?.let {
                        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${it.packageName}")))
                    }
                    5 -> entry?.let {
                        startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:${it.packageName}")))
                    }
                }
            }
            .show()
    }

    private fun handleUtilityTap(@Suppress("UNUSED_PARAMETER") slotIdx: Int, utility: UtilityId) {
        when (utility) {
            UtilityId.FULL_REFRESH -> hardware.fullRefresh { broadsheet.flashSoftwareRefresh() }
            UtilityId.FRONTLIGHT -> {
                if (!hardware.capabilities.hasMoanLed || hardware.capabilities.suPath == null) {
                    runCatching { startActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS)) }
                    return
                }
                val list = config.frontlightPresets.ifEmpty { YaelConfig.DEFAULT_FRONTLIGHT_PRESETS }
                val next = (config.frontlightStep + 1) % list.size
                selectFrontlightPreset(next)
            }
            UtilityId.WIFI -> hardware.toggleWifi(this) {
                broadsheet.postDelayed({ refreshWifiAsync() }, 700)
                broadsheet.postDelayed({ refreshWifiAsync() }, 2400)
            }
            UtilityId.SLEEP -> hardware.sleepScreen { notifyError(it) }
            UtilityId.POLARITY -> togglePolarity()
            UtilityId.NONE -> Unit
        }
    }

    private fun handleUtilityLongPress(slotIdx: Int, utility: UtilityId) {
        when (utility) {
            UtilityId.FRONTLIGHT -> {
                if (hardware.capabilities.hasMoanLed && hardware.capabilities.suPath != null) {
                    FrontlightDialog(this).show()
                } else {
                    runCatching { startActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS)) }
                }
            }
            UtilityId.WIFI -> runCatching { startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) }
            UtilityId.FULL_REFRESH, UtilityId.POLARITY, UtilityId.SLEEP ->
                runCatching { startActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS)) }
            UtilityId.NONE -> showUtilitySlotPicker(slotIdx) {}
        }
    }

    private fun launchIconPicker(slotIdx: Int, slot: PinnedSlot, title: String) {
        pendingIconSlotIndex = slotIdx
        val intent = Intent(this, IconPickerActivity::class.java).apply {
            putExtra(IconPickerActivity.EXTRA_MODE, IconPickerActivity.MODE_PICK)
            putExtra(IconPickerActivity.EXTRA_COMPONENT, slot.component)
            putExtra(IconPickerActivity.EXTRA_LABEL, title)
            putExtra(IconPickerActivity.EXTRA_PACK_PKG, slot.iconPackPkg ?: config.globalIconPack)
            putExtra(IconPickerActivity.EXTRA_NIGHT_MODE, config.nightMode)
        }
        @Suppress("DEPRECATION")
        startActivityForResult(intent, REQ_PICK_ICON)
    }

    private fun triggerAutoSyncIcons() {
        val packPkg = config.globalIconPack ?: return
        val components = config.pinned
            .filterNot { it.component.startsWith("widget:") }
            .map { it.component }
            .toTypedArray()
        if (components.isEmpty()) return
        val intent = Intent(this, IconPickerActivity::class.java).apply {
            putExtra(IconPickerActivity.EXTRA_MODE, IconPickerActivity.MODE_AUTO_SYNC)
            putExtra(IconPickerActivity.EXTRA_PACK_PKG, packPkg)
            putExtra(IconPickerActivity.EXTRA_COMPONENTS_ARRAY, components)
        }
        @Suppress("DEPRECATION")
        startActivityForResult(intent, REQ_AUTO_SYNC)
    }

    @Deprecated("Framework Activity result without androidx")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data == null) return
        when (requestCode) {
            REQ_PICK_ICON -> {
                val idx = pendingIconSlotIndex
                if (idx !in config.pinned.indices) return
                val cleared = data.getBooleanExtra(IconPickerActivity.RESULT_CLEARED, false)
                val updated = config.pinned.toMutableList()
                updated[idx] = if (cleared) {
                    updated[idx].copy(iconPackPkg = null, iconDrawable = null)
                } else {
                    updated[idx].copy(
                        iconPackPkg = data.getStringExtra(IconPickerActivity.RESULT_PACK_PKG),
                        iconDrawable = data.getStringExtra(IconPickerActivity.RESULT_DRAWABLE)
                    )
                }
                config = config.copy(pinned = updated)
                store.save(config)
                reloadIconBitmaps()
                renderAll()
            }
            REQ_AUTO_SYNC -> {
                val keys = data.getStringArrayListExtra("matched_keys").orEmpty()
                val drawables = data.getStringArrayListExtra("matched_drawables").orEmpty()
                val packPkg = data.getStringExtra(IconPickerActivity.RESULT_PACK_PKG)
                val map = keys.zip(drawables).toMap()
                val updated = config.pinned.map { slot ->
                    val d = map[slot.component]
                    if (d != null) slot.copy(iconPackPkg = packPkg, iconDrawable = d) else slot
                }
                config = config.copy(pinned = updated)
                store.save(config)
                reloadIconBitmaps()
                renderAll()
            }
        }
    }

    private fun slotDisplayName(slot: PinnedSlot): String =
        if (slot.component == RenderSlot.WIDGET_CALENDAR) "極簡月曆"
        else slot.customLabel ?: catalog.findByFlatKey(slot.component)?.label ?: slot.component

    private fun showSwapDialog(fromIdx: Int) {
        if (config.pinned.size < 2) return
        val labels = config.pinned.mapIndexed { i, s -> "${i + 1} · ${slotDisplayName(s)}" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("與哪一格交換位置？")
            .setItems(labels) { _, toIdx ->
                if (toIdx != fromIdx) {
                    val list = config.pinned.toMutableList()
                    val tmp = list[fromIdx]
                    list[fromIdx] = list[toIdx]
                    list[toIdx] = tmp
                    config = config.copy(pinned = list)
                    store.save(config)
                    renderAll()
                }
            }
            .show()
    }

    private fun showRenameDialog(index: Int, slot: PinnedSlot, current: String) {
        val input = EditText(this).apply { setText(current) }
        AlertDialog.Builder(this)
            .setTitle("自訂名稱（留空恢復原名）")
            .setView(input)
            .setPositiveButton("套用") { _, _ ->
                val list = config.pinned.toMutableList()
                list[index] = slot.copy(customLabel = input.text.toString().trim().ifEmpty { null })
                config = config.copy(pinned = list)
                store.save(config)
                renderAll()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    fun currentConfig(): YaelConfig = config
    fun isNightMode(): Boolean = config.nightMode
    fun currentIconPackLabel(): String {
        val pkg = config.globalIconPack ?: return "單字標記"
        return runCatching {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
        }.getOrElse { pkg.substringAfterLast('.') }
    }
    fun currentPinnedComponents(): Set<String> = config.pinned.map { it.component }.toSet()
    fun currentSortMode(): AppSortMode = config.appSortMode
    fun currentCjkSortOrder(): CjkSortOrder = config.cjkSortOrder
    fun currentHiddenPackages(): Set<String> = config.hiddenPackages

    fun setAppSortMode(mode: AppSortMode) {
        config = config.copy(appSortMode = mode)
        store.save(config)
    }

    fun toggleCjkSortOrder() {
        val next = if (config.cjkSortOrder == CjkSortOrder.ZHUYIN) CjkSortOrder.PINYIN else CjkSortOrder.ZHUYIN
        config = config.copy(cjkSortOrder = next)
        store.save(config)
    }

    fun toggleHiddenPackage(pkg: String) {
        val next = config.hiddenPackages.toMutableSet()
        if (!next.add(pkg)) next.remove(pkg)
        config = config.copy(hiddenPackages = next)
        store.save(config)
    }

    fun toggleBatteryPct() {
        config = config.copy(showBattery = !config.showBattery)
        store.save(config)
        refreshMasthead(null)
        renderAll()
    }

    fun togglePolarity() {
        config = config.copy(nightMode = !config.nightMode)
        store.save(config)
        applySystemBars()
        renderAll()
    }

    fun toggleCalendarWidget() {
        val exists = config.pinned.any { it.component == RenderSlot.WIDGET_CALENDAR }
        if (exists) {
            unpinApp(RenderSlot.WIDGET_CALENDAR)
            return
        }
        if (config.pinned.size >= YaelConfig.MAX_PINNED) {
            notifyError("首頁最多 7 格，請先移除一格")
            return
        }
        config = config.copy(pinned = config.pinned + PinnedSlot(component = RenderSlot.WIDGET_CALENDAR))
        store.save(config)
        renderAll()
    }

    fun selectFrontlightPreset(index: Int) {
        val list = config.frontlightPresets.ifEmpty { YaelConfig.DEFAULT_FRONTLIGHT_PRESETS }
        val safeIdx = index.coerceIn(0, list.lastIndex)
        val preset = list[safeIdx]
        config = config.copy(frontlightStep = safeIdx)
        store.save(config)
        masthead = masthead.copy(frontlightOn = preset.brightness > 0)
        renderAll()
        hardware.applyFrontlight(preset.brightness, preset.warmth, preset.name) { ok ->
            if (!ok) notifyError("前光需 Root 授權")
        }
    }

    fun previewFrontlight(brightness: Int, warmth: Int) {
        masthead = masthead.copy(frontlightOn = brightness > 0)
        broadsheet.updateMasthead(masthead)
        hardware.applyFrontlight(brightness, warmth)
    }

    fun saveFrontlightPresets(presets: List<FrontlightPreset>, activeIdx: Int) {
        val safe = presets.ifEmpty { YaelConfig.DEFAULT_FRONTLIGHT_PRESETS }
        val idx = activeIdx.coerceIn(0, safe.lastIndex)
        config = config.copy(frontlightPresets = safe, frontlightStep = idx)
        store.save(config)
        val p = safe[idx]
        masthead = masthead.copy(frontlightOn = p.brightness > 0)
        renderAll()
        hardware.applyFrontlight(p.brightness, p.warmth, p.name)
    }

    fun pinAppAt(app: AppEntry, index: Int) {
        val list = config.pinned.toMutableList()
        if (list.any { it.component == app.flatKey }) return
        val newSlot = PinnedSlot(component = app.flatKey)
        if (index < list.size) {
            list[index] = newSlot
        } else if (list.size < YaelConfig.MAX_PINNED) {
            list.add(newSlot)
        } else {
            notifyError("首頁最多 7 格")
            return
        }
        config = config.copy(pinned = list)
        store.save(config)
        reloadIconBitmaps()
        renderAll()
        if (!config.globalIconPack.isNullOrBlank()) triggerAutoSyncIcons()
    }

    fun pinAppAuto(app: AppEntry, onDone: () -> Unit = {}) {
        if (config.pinned.size < YaelConfig.MAX_PINNED) {
            pinAppAt(app, config.pinned.size)
            onDone()
            return
        }
        val labels = config.pinned.mapIndexed { i, s -> "取代 ${i + 1} · ${slotDisplayName(s)}" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("首頁已滿（上限 7 格）")
            .setItems(labels) { _, which ->
                pinAppAt(app, which)
                onDone()
            }
            .show()
    }

    fun unpinApp(flatKey: String) {
        config = config.copy(pinned = config.pinned.filterNot { it.component == flatKey })
        store.save(config)
        renderAll()
    }

    fun resetToDefaults() {
        IconPackCodec.iconsDir(this).listFiles()?.forEach { it.delete() }
        config = YaelConfig(initialized = false)
        seedInitialConfig()
        reloadIconBitmaps()
        applySystemBars()
        refreshMasthead(null)
        renderAll()
        triggerAutoSyncIcons()
    }

    fun showYaelSettings() {
        YaelSettingsDialog(this).show()
    }

    fun describeKeyAction(action: String): String = when {
        action.isBlank() -> "未指派"
        action.startsWith("slot:") -> {
            val idx = action.removePrefix("slot:").toIntOrNull()
            val slot = idx?.let { config.pinned.getOrNull(it) }
            if (slot != null) slotDisplayName(slot) else "首頁格"
        }
        action.startsWith("app:") -> catalog.findByFlatKey(action.removePrefix("app:"))?.label ?: "指定程式"
        action.startsWith("util:") -> UtilityId.fromName(action.removePrefix("util:"), UtilityId.NONE).label
        action == "tools" -> "所有程式"
        else -> "未指派"
    }

    fun buildKeyActionChoices(): List<Pair<String, String>> {
        val options = mutableListOf<Pair<String, String>>()
        config.pinned.forEachIndexed { idx, slot ->
            if (!slot.component.startsWith("widget:")) {
                options += slotDisplayName(slot) to "slot:$idx"
            }
        }
        options += "全刷" to "util:FULL_REFRESH"
        options += "前光" to "util:FRONTLIGHT"
        options += "Wi-Fi" to "util:WIFI"
        options += "休眠" to "util:SLEEP"
        options += "反白" to "util:POLARITY"
        options += "所有程式" to "tools"
        options += "其他程式" to "__pick_app__"
        return options
    }

    fun pickAppForKey(onPicked: (AppEntry) -> Unit) {
        AllAppsDialog(this, catalog, config.nightMode, "選擇程式", onPicked).show()
    }

    fun saveKeyBinding(oldKeyCode: Int?, newKeyCode: Int, action: String) {
        val map = LinkedHashMap(config.keyBindings)
        if (oldKeyCode != null && oldKeyCode != newKeyCode) map.remove(oldKeyCode)
        map[newKeyCode] = action
        config = config.copy(keyBindings = map)
        store.save(config)
    }

    fun removeKeyBinding(keyCode: Int) {
        val map = LinkedHashMap(config.keyBindings)
        map.remove(keyCode)
        config = config.copy(keyBindings = map)
        store.save(config)
    }

    fun showGlobalIconPackDialog(onUpdated: () -> Unit = {}) {
        val packs = IconPackCodec.discoverIconPacks(this)
        val labels = (listOf("單字標記（不使用圖示包）") + packs.map { it.label }).toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("選擇預設圖示包")
            .setItems(labels) { _, which ->
                val chosenPkg = if (which == 0) null else packs[which - 1].packageName
                config = config.copy(
                    globalIconPack = chosenPkg,
                    pinned = config.pinned.map { it.copy(iconPackPkg = null, iconDrawable = null) }
                )
                IconPackCodec.iconsDir(this).listFiles()?.forEach { it.delete() }
                store.save(config)
                reloadIconBitmaps()
                renderAll()
                onUpdated()
                if (chosenPkg != null) triggerAutoSyncIcons()
            }
            .show()
    }

    fun showUtilitySlotPicker(slotIndex: Int, onUpdated: () -> Unit = {}) {
        val all = UtilityId.values()
        val labels = all.map { it.label }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("底欄按鈕 ${slotIndex + 1}")
            .setItems(labels) { _, which ->
                val list = config.colophon.toMutableList()
                list[slotIndex] = all[which]
                config = config.copy(colophon = list)
                store.save(config)
                renderAll()
                onUpdated()
            }
            .show()
    }

    override fun dump(prefix: String, fd: FileDescriptor?, writer: PrintWriter, args: Array<out String>?) {
        super.dump(prefix, fd, writer, args)
        writer.println("${prefix}YAEL Diagnostics:")
        writer.println("${prefix}  pinnedCount=${config.pinned.size}, nightMode=${config.nightMode}, pack=${config.globalIconPack}")
        config.pinned.forEachIndexed { i, s ->
            writer.println("${prefix}  slot[$i]=${s.component} label=${s.customLabel} icon=${s.iconPackPkg}/${s.iconDrawable}")
        }
        val iconBytes = IconPackCodec.iconsDir(this).listFiles()?.sumOf { it.length() } ?: 0L
        writer.println("${prefix}  bakedIconDiskBytes=$iconBytes")
        writer.println("${prefix}  capabilities=${hardware.capabilities}")
        hardware.recentLogs().forEach { writer.println("${prefix}  hook: $it") }
    }
}
