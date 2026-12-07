package io.github.pha123661.washi

import android.content.ComponentName
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.icu.text.Collator
import android.icu.util.ULocale
import android.os.Process
import android.os.UserHandle

data class AppEntry(
    val component: ComponentName,
    val packageName: String,
    val label: String,
    val firstInstallTime: Long = 0L,
    val isSystemApp: Boolean = false
) {
    val flatKey: String get() = component.flattenToShortString()
}

class AppCatalog(context: Context) {
    private val appContext = context.applicationContext
    private val launcherApps = appContext.getSystemService(LauncherApps::class.java)
    private val selfPkg = appContext.packageName
    private var cached: List<AppEntry> = emptyList()
    private var callback: LauncherApps.Callback? = null

    fun loadAll(forceRefresh: Boolean = false): List<AppEntry> {
        if (!forceRefresh && cached.isNotEmpty()) return cached
        val pm = appContext.packageManager
        val collator = collatorFor(CjkSortOrder.ZHUYIN)
        val items = launcherApps.getActivityList(null, Process.myUserHandle())
            .asSequence()
            .filter { it.componentName.packageName != selfPkg }
            .map { info ->
                val pkg = info.componentName.packageName
                val pkgInfo = runCatching { pm.getPackageInfo(pkg, 0) }.getOrNull()
                val isSys = ((pkgInfo?.applicationInfo?.flags ?: 0) and ApplicationInfo.FLAG_SYSTEM) != 0
                AppEntry(
                    component = info.componentName,
                    packageName = pkg,
                    label = info.label?.toString()?.trim().orEmpty().ifEmpty { pkg },
                    firstInstallTime = pkgInfo?.firstInstallTime ?: 0L,
                    isSystemApp = isSys
                )
            }
            .sortedWith { a, b -> collator.compare(a.label, b.label) }
            .toList()
        cached = items
        return items
    }

    fun sortApps(
        apps: List<AppEntry>,
        mode: AppSortMode,
        cjkOrder: CjkSortOrder,
        pinnedKeys: Set<String>
    ): List<AppEntry> {
        val collator = collatorFor(cjkOrder)
        return when (mode) {
            AppSortMode.NAME_ASC -> apps.sortedWith { a, b -> collator.compare(a.label, b.label) }
            AppSortMode.NAME_DESC -> apps.sortedWith { a, b -> collator.compare(b.label, a.label) }
            AppSortMode.PINNED_FIRST -> apps.sortedWith { a, b ->
                val ap = a.flatKey in pinnedKeys
                val bp = b.flatKey in pinnedKeys
                if (ap != bp) if (ap) -1 else 1 else collator.compare(a.label, b.label)
            }
            AppSortMode.RECENT_INSTALL -> apps.sortedWith { a, b ->
                val cmp = b.firstInstallTime.compareTo(a.firstInstallTime)
                if (cmp != 0) cmp else collator.compare(a.label, b.label)
            }
        }
    }

    private fun collatorFor(order: CjkSortOrder): Collator {
        val tag = when (order) {
            CjkSortOrder.ZHUYIN -> "zh-TW-u-co-zhuyin"
            CjkSortOrder.PINYIN -> "zh-CN-u-co-pinyin"
        }
        return Collator.getInstance(ULocale.forLanguageTag(tag)).apply {
            strength = Collator.PRIMARY
        }
    }

    fun findByFlatKey(flatKey: String): AppEntry? {
        val target = ComponentName.unflattenFromString(flatKey) ?: return null
        val list = loadAll()
        return list.firstOrNull { it.component == target }
            ?: list.firstOrNull { it.packageName == target.packageName }
    }

    fun launch(component: ComponentName): Boolean {
        return try {
            launcherApps.startMainActivity(component, Process.myUserHandle(), null, null)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun registerListener(onChanged: () -> Unit) {
        if (callback != null) return
        val cb = object : LauncherApps.Callback() {
            override fun onPackageRemoved(packageName: String, user: UserHandle) = notifyChanged()
            override fun onPackageAdded(packageName: String, user: UserHandle) = notifyChanged()
            override fun onPackageChanged(packageName: String, user: UserHandle) = notifyChanged()
            override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = notifyChanged()
            override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = notifyChanged()
            private fun notifyChanged() {
                cached = emptyList()
                onChanged()
            }
        }
        callback = cb
        launcherApps.registerCallback(cb)
    }

    fun unregisterListener() {
        callback?.let { launcherApps.unregisterCallback(it) }
        callback = null
    }
}
