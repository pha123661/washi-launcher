package io.github.pha123661.washi

import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

data class Capabilities(
    val hasEinkService: Boolean,
    val hasMoanLed: Boolean,
    val suPath: String?
)

class HardwareBridge(context: Context) {
    private val appContext = context.applicationContext
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val hookLog = ArrayDeque<String>(8)

    val capabilities: Capabilities = probe()

    private fun probe(): Capabilities {
        val einkSvc = runCatching { appContext.getSystemService("eink") != null }.getOrDefault(false)
        val moanLed = runCatching {
            Class.forName("android.os.MoanLedParam")
            true
        }.getOrDefault(false)
        val suPath = listOf("/debug_ramdisk/su", "/system/bin/su", "/sbin/su")
            .firstOrNull { File(it).canExecute() }
        val caps = Capabilities(einkSvc, moanLed, suPath)
        Log.i("YAEL.Probe", "caps=$caps")
        return caps
    }

    fun isWifiEnabled(): Boolean {
        val wm = appContext.getSystemService(WifiManager::class.java)
        return wm?.isWifiEnabled == true
    }

    fun probeWifiSsid(onResult: (enabled: Boolean, ssid: String?) -> Unit) {
        val enabledNow = isWifiEnabled()
        if (!enabledNow) {
            mainHandler.post { onResult(false, null) }
            return
        }
        executor.execute {
            val ssid = readConnectedSsidViaRoot()
            val stillEnabled = isWifiEnabled()
            mainHandler.post { onResult(stillEnabled, if (stillEnabled) ssid else null) }
        }
    }

    private fun readConnectedSsidViaRoot(): String? {
        val su = capabilities.suPath ?: return null
        return try {
            val proc = ProcessBuilder(su, "-c", "cmd wifi status").redirectErrorStream(true).start()
            val text = proc.inputStream.bufferedReader().use { it.readText() }
            if (!proc.waitFor(1000, TimeUnit.MILLISECONDS)) {
                proc.destroyForcibly()
                return null
            }
            val marker = "Wifi is connected to \""
            val idx = text.indexOf(marker)
            if (idx < 0) return null
            val start = idx + marker.length
            val end = text.indexOf('"', start)
            if (end <= start) return null
            text.substring(start, end).takeIf { it.isNotBlank() && it != "<unknown ssid>" }
        } catch (_: Exception) {
            null
        }
    }

    fun fullRefresh(onFallbackFlash: () -> Unit = {}) {
        executor.execute {
            val t0 = System.currentTimeMillis()
            val ok = try {
                val svc = appContext.getSystemService("eink")
                if (svc != null) {
                    svc.javaClass.getMethod("sendOneFullFrame").invoke(svc)
                    true
                } else {
                    false
                }
            } catch (e: Exception) {
                Log.w("YAEL.Hooks", "EinkManager.sendOneFullFrame failed", e)
                false
            }
            if (ok) {
                record("fullRefresh(eink) ok ${System.currentTimeMillis() - t0}ms")
                return@execute
            }
            mainHandler.post { onFallbackFlash() }
        }
    }

    fun applyFrontlight(brightness: Int, warmth: Int, label: String = "", onDone: (Boolean) -> Unit = {}) {
        val b = brightness.coerceIn(0, 24)
        val w = warmth.coerceIn(0, 24)
        executor.execute {
            val t0 = System.currentTimeMillis()
            val ok = try {
                val paramCls = Class.forName("android.os.MoanLedParam")
                val getCur = paramCls.getMethod("getCurrent", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
                val getBri = paramCls.getMethod("getBrightness", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
                val warmCur = getCur.invoke(null, b, w, 1) as Int
                val warmBri = getBri.invoke(null, b, w, 1) as Int
                val lightCur = getCur.invoke(null, b, w, 0) as Int
                val lightBri = getBri.invoke(null, b, w, 0) as Int
                val status = if (b > 0) 1 else 0
                // MoanLedControl maps brightness -> mogu_warm_led_value and warmth -> mogu_cold_led_value;
                // SELinux labels /proc/aw99703* as proc:s0 so untrusted_app writes through su.
                val cmd = "echo $warmCur > /proc/aw99703/led_current; " +
                    "echo $warmBri > /proc/aw99703/led_brightness; " +
                    "echo $lightCur > /proc/aw99703_sec/led_current; " +
                    "echo $lightBri > /proc/aw99703_sec/led_brightness; " +
                    "settings put global mogu_warm_led_status $status; " +
                    "settings put global mogu_cold_led_status $status; " +
                    "settings put global mogu_warm_led_value $b; " +
                    "settings put global mogu_cold_led_value $w; " +
                    "settings put global led_light_level_val_last $b; " +
                    "settings put global led_warm_level_val_last $w"
                runRoot(cmd)
            } catch (e: Exception) {
                Log.w("YAEL.Hooks", "Frontlight update failed", e)
                false
            }
            if (ok) {
                val tag = if (label.isNotBlank()) "$label " else ""
                record("frontlight(${tag}$b/$w) ok ${System.currentTimeMillis() - t0}ms")
            }
            mainHandler.post { onDone(ok) }
        }
    }

    fun toggleWifi(activityContext: Context, onDone: () -> Unit = {}) {
        val targetOn = !isWifiEnabled()
        executor.execute {
            val cmd = if (targetOn) "svc wifi enable" else "svc wifi disable"
            val ok = runRoot(cmd)
            mainHandler.post {
                if (!ok) {
                    val action = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        Settings.Panel.ACTION_WIFI
                    } else {
                        Settings.ACTION_WIFI_SETTINGS
                    }
                    runCatching { activityContext.startActivity(Intent(action)) }
                }
                onDone()
            }
        }
    }

    fun sleepScreen(onError: (String) -> Unit = {}) {
        executor.execute {
            // KEYCODE_SLEEP (223) avoids KEYCODE_POWER (26) accidentally waking a sleeping screen.
            val ok = runRoot("input keyevent 223")
            if (!ok) mainHandler.post { onError("休眠需 Root 授權") }
        }
    }

    private fun runRoot(cmd: String): Boolean {
        val su = capabilities.suPath ?: return false
        val t0 = System.currentTimeMillis()
        return try {
            val proc = ProcessBuilder(su, "-c", cmd).redirectErrorStream(true).start()
            val finished = proc.waitFor(1500, TimeUnit.MILLISECONDS)
            if (!finished) {
                proc.destroyForcibly()
                record("su($cmd) timeout")
                return false
            }
            val code = proc.exitValue()
            record("su($cmd) rc=$code ${System.currentTimeMillis() - t0}ms")
            code == 0
        } catch (e: Exception) {
            record("su($cmd) err=${e.message}")
            false
        }
    }

    @Synchronized
    private fun record(entry: String) {
        if (hookLog.size >= 6) hookLog.removeFirst()
        hookLog.addLast(entry)
    }

    @Synchronized
    fun recentLogs(): List<String> = hookLog.toList()
}
