package io.github.pha123661.washi

import android.content.ComponentName
import android.content.Context
import android.util.AtomicFile
import android.util.Log
import android.view.KeyEvent
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class UtilityId(val label: String, val longPressHint: String) {
    FULL_REFRESH("全刷", "長按：顯示設定"),
    FRONTLIGHT("前光", "長按：亮度與色溫"),
    WIFI("Wi-Fi", "長按：Wi-Fi 設定"),
    SLEEP("休眠", "長按：休眠與顯示"),
    POLARITY("反白", "長按：顯示設定"),
    NONE("留空", "不顯示於底欄");

    companion object {
        fun fromName(name: String?, fallback: UtilityId): UtilityId =
            values().firstOrNull { it.name == name } ?: fallback
    }
}

enum class CjkSortOrder(val label: String) {
    ZHUYIN("注音"),
    PINYIN("拼音");

    companion object {
        fun fromName(name: String?): CjkSortOrder =
            values().firstOrNull { it.name == name } ?: ZHUYIN
    }
}

enum class AppSortMode(val label: String) {
    NAME_ASC("名稱 A–Z"),
    NAME_DESC("名稱 Z–A"),
    PINNED_FIRST("釘選優先"),
    RECENT_INSTALL("最新安裝");

    companion object {
        fun fromName(name: String?): AppSortMode =
            values().firstOrNull { it.name == name } ?: NAME_ASC
    }
}

data class FrontlightPreset(
    val name: String,
    val brightness: Int,
    val warmth: Int
)

data class PinnedSlot(
    val component: String,
    val customLabel: String? = null,
    val iconPackPkg: String? = null,
    val iconDrawable: String? = null
) {
    fun componentName(): ComponentName? = ComponentName.unflattenFromString(component)
}

data class YaelConfig(
    val schemaVersion: Int = 1,
    val pinned: List<PinnedSlot> = emptyList(),
    val colophon: List<UtilityId> = listOf(UtilityId.FULL_REFRESH, UtilityId.FRONTLIGHT, UtilityId.WIFI),
    val globalIconPack: String? = DEFAULT_ICON_PACK,
    val nightMode: Boolean = false,
    val showBattery: Boolean = true,
    val frontlightStep: Int = 0,
    val frontlightPresets: List<FrontlightPreset> = DEFAULT_FRONTLIGHT_PRESETS,
    val appSortMode: AppSortMode = AppSortMode.NAME_ASC,
    val cjkSortOrder: CjkSortOrder = CjkSortOrder.ZHUYIN,
    val hiddenPackages: Set<String> = emptySet(),
    val keyBindings: Map<Int, String> = DEFAULT_KEY_BINDINGS,
    val initialized: Boolean = false
) {
    companion object {
        const val MIN_VISUAL_SLOTS = 3
        const val MAX_PINNED = 7
        const val DEFAULT_ICON_PACK = "com.donnnno.arcticons.daynight"
        val DEFAULT_KEY_BINDINGS: Map<Int, String> = linkedMapOf(
            KeyEvent.KEYCODE_VOLUME_UP to "slot:0",
            KeyEvent.KEYCODE_VOLUME_DOWN to "slot:1"
        )
        val DEFAULT_FRONTLIGHT_PRESETS = listOf(
            FrontlightPreset("關燈", 0, 0),
            FrontlightPreset("暖讀", 10, 20),
            FrontlightPreset("日間", 14, 8),
            FrontlightPreset("高亮", 20, 12)
        )
    }
}

class ConfigStore(context: Context) {
    private val configFile = File(context.filesDir, "yael_config.json")
    private val watchdogFile = File(context.filesDir, "boot_watchdog")

    fun load(): YaelConfig {
        if (!configFile.exists()) return YaelConfig()
        return try {
            val root = JSONObject(AtomicFile(configFile).readFully().toString(Charsets.UTF_8))
            val pinnedArr = root.optJSONArray("pinned") ?: JSONArray()
            val pinned = buildList {
                for (i in 0 until minOf(pinnedArr.length(), YaelConfig.MAX_PINNED)) {
                    val o = pinnedArr.optJSONObject(i) ?: continue
                    val comp = o.optString("component", "")
                    if (comp.isBlank()) continue
                    add(
                        PinnedSlot(
                            component = comp,
                            customLabel = o.optString("customLabel", "").ifBlank { null },
                            iconPackPkg = o.optString("iconPackPkg", "").ifBlank { null },
                            iconDrawable = o.optString("iconDrawable", "").ifBlank { null }
                        )
                    )
                }
            }
            val colArr = root.optJSONArray("colophon")
            val defaults = listOf(UtilityId.FULL_REFRESH, UtilityId.FRONTLIGHT, UtilityId.WIFI)
            val colophon = List(3) { idx ->
                UtilityId.fromName(colArr?.optString(idx), defaults[idx])
            }
            val presetsArr = root.optJSONArray("frontlightPresets")
            val presets = if (presetsArr != null && presetsArr.length() > 0) {
                buildList {
                    for (i in 0 until presetsArr.length()) {
                        val o = presetsArr.optJSONObject(i) ?: continue
                        val name = o.optString("name", "").trim()
                        if (name.isEmpty()) continue
                        add(
                            FrontlightPreset(
                                name = name,
                                brightness = o.optInt("brightness", 0).coerceIn(0, 24),
                                warmth = o.optInt("warmth", 0).coerceIn(0, 24)
                            )
                        )
                    }
                }.ifEmpty { YaelConfig.DEFAULT_FRONTLIGHT_PRESETS }
            } else {
                YaelConfig.DEFAULT_FRONTLIGHT_PRESETS
            }
            val hiddenArr = root.optJSONArray("hiddenPackages") ?: JSONArray()
            val hidden = buildSet {
                for (i in 0 until hiddenArr.length()) {
                    val pkg = hiddenArr.optString(i, "")
                    if (pkg.isNotBlank()) add(pkg)
                }
            }
            val bindings = linkedMapOf<Int, String>()
            val kbObj = root.optJSONObject("keyBindings")
            if (kbObj != null) {
                val keys = kbObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val code = k.toIntOrNull() ?: continue
                    val act = kbObj.optString(k, "")
                    if (act.isNotBlank()) bindings[code] = act
                }
            } else if (root.has("keyUpAction") || root.has("keyDownAction")) {
                val up = root.optString("keyUpAction", "")
                val down = root.optString("keyDownAction", "")
                if (up.isNotBlank()) bindings[KeyEvent.KEYCODE_VOLUME_UP] = up
                if (down.isNotBlank()) bindings[KeyEvent.KEYCODE_VOLUME_DOWN] = down
            } else {
                bindings.putAll(YaelConfig.DEFAULT_KEY_BINDINGS)
            }
            YaelConfig(
                schemaVersion = root.optInt("schemaVersion", 1),
                pinned = pinned,
                colophon = colophon,
                globalIconPack = root.optString("globalIconPack", "").ifBlank { null },
                nightMode = root.optBoolean("nightMode", false),
                showBattery = root.optBoolean("showBattery", true),
                frontlightStep = root.optInt("frontlightStep", 0).coerceIn(0, presets.lastIndex),
                frontlightPresets = presets,
                appSortMode = AppSortMode.fromName(root.optString("appSortMode", "")),
                cjkSortOrder = CjkSortOrder.fromName(root.optString("cjkSortOrder", "")),
                hiddenPackages = hidden,
                keyBindings = bindings,
                initialized = root.optBoolean("initialized", true)
            )
        } catch (e: Exception) {
            Log.e("YAEL.Config", "Corrupt config, falling back to defaults", e)
            YaelConfig()
        }
    }

    fun save(config: YaelConfig) {
        val root = JSONObject().apply {
            put("schemaVersion", config.schemaVersion)
            put("initialized", config.initialized)
            put("nightMode", config.nightMode)
            put("showBattery", config.showBattery)
            put("frontlightStep", config.frontlightStep.coerceIn(0, config.frontlightPresets.lastIndex.coerceAtLeast(0)))
            put("frontlightPresets", JSONArray().apply {
                config.frontlightPresets.forEach { p ->
                    put(JSONObject().apply {
                        put("name", p.name)
                        put("brightness", p.brightness.coerceIn(0, 24))
                        put("warmth", p.warmth.coerceIn(0, 24))
                    })
                }
            })
            put("appSortMode", config.appSortMode.name)
            put("cjkSortOrder", config.cjkSortOrder.name)
            put("keyBindings", JSONObject().apply {
                config.keyBindings.forEach { (code, act) -> put(code.toString(), act) }
            })
            put("hiddenPackages", JSONArray().apply { config.hiddenPackages.sorted().forEach { put(it) } })
            put("globalIconPack", config.globalIconPack ?: "")
            put("colophon", JSONArray().apply { config.colophon.take(3).forEach { put(it.name) } })
            put("pinned", JSONArray().apply {
                config.pinned.take(YaelConfig.MAX_PINNED).forEach { s ->
                    put(JSONObject().apply {
                        put("component", s.component)
                        if (s.customLabel != null) put("customLabel", s.customLabel)
                        if (s.iconPackPkg != null) put("iconPackPkg", s.iconPackPkg)
                        if (s.iconDrawable != null) put("iconDrawable", s.iconDrawable)
                    })
                }
            })
        }
        val atomic = AtomicFile(configFile)
        val out = atomic.startWrite()
        try {
            out.write(root.toString(2).toByteArray(Charsets.UTF_8))
            atomic.finishWrite(out)
        } catch (e: Exception) {
            atomic.failWrite(out)
            Log.e("YAEL.Config", "Failed atomic config write", e)
        }
    }

    fun markRenderPending(): Boolean {
        val prev = runCatching { watchdogFile.readText().trim().toInt() }.getOrDefault(0)
        runCatching { watchdogFile.writeText((prev + 1).toString()) }
        return prev >= 2
    }

    fun clearRenderPending() {
        runCatching { if (watchdogFile.exists()) watchdogFile.delete() }
    }
}
