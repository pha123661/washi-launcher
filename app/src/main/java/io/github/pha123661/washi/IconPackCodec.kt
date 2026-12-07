package io.github.pha123661.washi

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.drawable.Drawable
import android.util.Log
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

data class IconPackInfo(val packageName: String, val label: String)

object IconPackCodec {
    private val THEME_ACTIONS = listOf(
        "org.adw.launcher.THEMES",
        "com.novalauncher.THEME",
        "com.anddoes.launcher.THEME",
        "com.gau.go.launcherex.theme",
        "com.teslacoilsw.launcher.THEME",
        "ginlemon.smartlauncher.THEMES",
        "com.dlto.atom.launcher.THEME"
    )

    private const val BAKE_SIZE_PX = 160

    fun iconsDir(context: Context): File = File(context.filesDir, "icons").apply { mkdirs() }

    fun iconFileFor(context: Context, flatComponent: String): File {
        val digest = MessageDigest.getInstance("SHA-1").digest(flatComponent.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }.take(16)
        return File(iconsDir(context), "$hex.png")
    }

    fun loadBakedBitmap(context: Context, flatComponent: String): Bitmap? {
        val file = iconFileFor(context, flatComponent)
        if (!file.exists()) return null
        return runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
    }

    fun deleteBakedBitmap(context: Context, flatComponent: String) {
        runCatching { iconFileFor(context, flatComponent).delete() }
    }

    fun discoverIconPacks(context: Context): List<IconPackInfo> {
        val pm = context.packageManager
        val seen = LinkedHashMap<String, IconPackInfo>()
        for (action in THEME_ACTIONS) {
            val intent = Intent(action)
            val resolved = pm.queryIntentActivities(intent, 0)
            for (ri in resolved) {
                val pkg = ri.activityInfo?.packageName ?: continue
                if (pkg in seen) continue
                val label = runCatching {
                    pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
                }.getOrDefault(pkg)
                seen[pkg] = IconPackInfo(pkg, label)
            }
        }
        return seen.values.sortedBy { it.label.lowercase() }
    }

    fun matchComponentsFromPack(
        context: Context,
        packPkg: String,
        targets: Set<ComponentName>
    ): Map<ComponentName, String> {
        if (targets.isEmpty()) return emptyMap()
        val res = runCatching { context.packageManager.getResourcesForApplication(packPkg) }.getOrNull()
            ?: return emptyMap()
        val exactTargets = targets.associateBy { it.flattenToString() }
        val pkgTargets = targets.groupBy { it.packageName }
        val exactMatches = HashMap<ComponentName, String>()
        val pkgMatches = HashMap<ComponentName, String>()

        val parser = openXml(res, packPkg, "appfilter") ?: return emptyMap()
        try {
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && parser.name == "item") {
                    val compAttr = parser.getAttributeValue(null, "component")
                    val drawable = parser.getAttributeValue(null, "drawable")
                    if (!compAttr.isNullOrBlank() && !drawable.isNullOrBlank()) {
                        val inner = extractComponentInner(compAttr)
                        if (inner != null) {
                            exactTargets[inner]?.let { exactMatches[it] = drawable }
                            val slash = inner.indexOf('/')
                            if (slash > 0) {
                                val pkg = inner.substring(0, slash)
                                pkgTargets[pkg]?.forEach { target ->
                                    if (target !in pkgMatches) pkgMatches[target] = drawable
                                }
                            }
                        }
                    }
                }
                event = parser.next()
            }
        } catch (e: Exception) {
            Log.w("YAEL.Icons", "appfilter parse error for $packPkg", e)
        } finally {
            if (parser is AutoCloseable) runCatching { parser.close() }
        }

        val result = HashMap<ComponentName, String>()
        for (t in targets) {
            val match = exactMatches[t] ?: pkgMatches[t]
            if (match != null) result[t] = match
        }
        return result
    }

    fun loadDrawableNames(context: Context, packPkg: String): List<String> {
        val pm = context.packageManager
        val versionCode = runCatching { pm.getPackageInfo(packPkg, 0).longVersionCode }.getOrDefault(0L)
        val idxDir = File(context.cacheDir, "pack_idx").apply { mkdirs() }
        val idxFile = File(idxDir, "${packPkg}_$versionCode.txt")
        if (idxFile.exists() && idxFile.length() > 0) {
            return runCatching { idxFile.readLines().filter { it.isNotBlank() } }.getOrDefault(emptyList())
        }

        val res = runCatching { pm.getResourcesForApplication(packPkg) }.getOrNull() ?: return emptyList()
        val names = LinkedHashSet<String>()

        fun parseTag(xmlName: String) {
            val parser = openXml(res, packPkg, xmlName) ?: return
            try {
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    if (event == XmlPullParser.START_TAG && parser.name == "item") {
                        val d = parser.getAttributeValue(null, "drawable")
                        if (!d.isNullOrBlank()) names.add(d)
                    }
                    event = parser.next()
                }
            } catch (e: Exception) {
                Log.w("YAEL.Icons", "$xmlName parse error for $packPkg", e)
            } finally {
                if (parser is AutoCloseable) runCatching { parser.close() }
            }
        }

        parseTag("drawable")
        if (names.isEmpty()) parseTag("appfilter")

        val sorted = names.sorted()
        runCatching {
            idxDir.listFiles { f -> f.name.startsWith("${packPkg}_") }?.forEach { it.delete() }
            idxFile.writeText(sorted.joinToString("\n"))
        }
        return sorted
    }

    fun loadPackDrawable(context: Context, packPkg: String, drawableName: String): Drawable? {
        val res = runCatching { context.packageManager.getResourcesForApplication(packPkg) }.getOrNull()
            ?: return null
        val id = res.getIdentifier(drawableName, "drawable", packPkg)
        if (id == 0) return null
        return runCatching { res.getDrawable(id, null) }.getOrNull()
    }

    fun bakeDrawableToDisk(
        context: Context,
        flatComponent: String,
        packPkg: String,
        drawableName: String
    ): Boolean {
        val drawable = loadPackDrawable(context, packPkg, drawableName) ?: return false
        return bakeRawDrawable(context, flatComponent, drawable)
    }

    private fun bakeRawDrawable(context: Context, flatComponent: String, drawable: Drawable): Boolean {
        val bmp = Bitmap.createBitmap(BAKE_SIZE_PX, BAKE_SIZE_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val mutated = drawable.mutate()
        // Tint monochrome line icons to exact #000000 while preserving alpha; Night Mode re-tints on draw.
        mutated.colorFilter = PorterDuffColorFilter(Color.BLACK, PorterDuff.Mode.SRC_IN)
        val pad = (BAKE_SIZE_PX * 0.08f).toInt()
        mutated.setBounds(pad, pad, BAKE_SIZE_PX - pad, BAKE_SIZE_PX - pad)
        mutated.draw(canvas)

        val outFile = iconFileFor(context, flatComponent)
        val tmpFile = File(outFile.parentFile, "${outFile.name}.tmp")
        return try {
            FileOutputStream(tmpFile).use { fos ->
                bmp.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
            bmp.recycle()
            tmpFile.renameTo(outFile)
        } catch (e: Exception) {
            bmp.recycle()
            tmpFile.delete()
            Log.e("YAEL.Icons", "Failed baking icon for $flatComponent", e)
            false
        }
    }

    private fun openXml(res: Resources, packPkg: String, baseName: String): XmlPullParser? {
        val resId = res.getIdentifier(baseName, "xml", packPkg)
        if (resId != 0) {
            runCatching { return res.getXml(resId) }
        }
        return runCatching {
            val stream = res.assets.open("$baseName.xml")
            val factory = XmlPullParserFactory.newInstance()
            val parser = factory.newPullParser()
            parser.setInput(stream, "UTF-8")
            parser
        }.getOrNull()
    }

    private fun extractComponentInner(attr: String): String? {
        val start = attr.indexOf('{')
        val end = attr.lastIndexOf('}')
        if (start < 0 || end <= start + 1) return null
        return attr.substring(start + 1, end)
    }
}
