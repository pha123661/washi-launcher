package io.github.pha123661.washi

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Isolated ephemeral process (:picker) for icon-pack XML streaming and 14k-icon browsing.
 * Terminates itself on exit so external APK Resources/resources.arsc never persist in Home PSS.
 */
class IconPickerActivity : Activity() {
    companion object {
        const val EXTRA_MODE = "mode"
        const val MODE_AUTO_SYNC = "auto_sync"
        const val MODE_PICK = "pick"
        const val EXTRA_COMPONENT = "component"
        const val EXTRA_LABEL = "label"
        const val EXTRA_PACK_PKG = "pack_pkg"
        const val EXTRA_NIGHT_MODE = "night_mode"
        const val EXTRA_COMPONENTS_ARRAY = "components"
        const val RESULT_PACK_PKG = "result_pack_pkg"
        const val RESULT_DRAWABLE = "result_drawable"
        const val RESULT_CLEARED = "result_cleared"
        private const val PAGE_SIZE = 16
    }

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    private var packs: List<IconPackInfo> = emptyList()
    private var currentPack: IconPackInfo? = null
    private var allNames: List<String> = emptyList()
    private var filteredNames: List<String> = emptyList()
    private var page = 0
    private var swipeDownX = 0f
    private var swipeDownY = 0f

    private var nightMode = false
    private val paper get() = if (nightMode) Color.BLACK else Color.WHITE
    private val ink get() = if (nightMode) Color.WHITE else Color.BLACK
    private val muted get() = if (nightMode) Color.LTGRAY else Color.DKGRAY

    private lateinit var targetComponent: String
    private lateinit var packButton: Button
    private lateinit var statusText: TextView
    private lateinit var pageText: TextView
    private lateinit var gridContainer: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFormat(PixelFormat.RGB_565)
        overridePendingTransition(0, 0)

        val mode = intent.getStringExtra(EXTRA_MODE) ?: MODE_PICK
        if (mode == MODE_AUTO_SYNC) {
            runAutoSync()
            return
        }

        targetComponent = intent.getStringExtra(EXTRA_COMPONENT).orEmpty()
        nightMode = intent.getBooleanExtra(EXTRA_NIGHT_MODE, false)
        if (targetComponent.isBlank()) {
            finishClean(RESULT_CANCELED)
            return
        }

        buildPickerUi(intent.getStringExtra(EXTRA_LABEL) ?: targetComponent)
        applyFullScreen()
        loadPacksAndIndex(intent.getStringExtra(EXTRA_PACK_PKG))
    }

    override fun onResume() {
        super.onResume()
        applyFullScreen()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyFullScreen()
    }

    @Deprecated("Reclaim isolated picker process on back")
    override fun onBackPressed() {
        finishClean(RESULT_CANCELED)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_PAGE_UP -> {
                if (page > 0) {
                    page--
                    renderPage()
                }
                return true
            }
            KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_PAGE_DOWN -> {
                val totalPages = ((filteredNames.size + PAGE_SIZE - 1) / PAGE_SIZE).coerceAtLeast(1)
                if (page + 1 < totalPages) {
                    page++
                    renderPage()
                }
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN ||
            keyCode == KeyEvent.KEYCODE_PAGE_UP || keyCode == KeyEvent.KEYCODE_PAGE_DOWN
        ) {
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.action) {
            MotionEvent.ACTION_DOWN -> {
                swipeDownX = ev.x
                swipeDownY = ev.y
            }
            MotionEvent.ACTION_UP -> {
                val dx = ev.x - swipeDownX
                val dy = ev.y - swipeDownY
                if (Math.abs(dx) > dp(60) && Math.abs(dx) > Math.abs(dy) * 1.5f) {
                    val cancel = MotionEvent.obtain(ev).apply { action = MotionEvent.ACTION_CANCEL }
                    super.dispatchTouchEvent(cancel)
                    cancel.recycle()
                    val totalPages = ((filteredNames.size + PAGE_SIZE - 1) / PAGE_SIZE).coerceAtLeast(1)
                    if (dx < 0 && page + 1 < totalPages) {
                        page++
                        renderPage()
                    } else if (dx > 0 && page > 0) {
                        page--
                        renderPage()
                    }
                    return true
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun applyFullScreen() {
        applyImmersiveFullScreen(window, paper)
    }

    private fun runAutoSync() {
        val packPkg = intent.getStringExtra(EXTRA_PACK_PKG).orEmpty()
        val flatList = intent.getStringArrayExtra(EXTRA_COMPONENTS_ARRAY).orEmpty()
        if (packPkg.isBlank() || flatList.isEmpty()) {
            finishClean(RESULT_CANCELED)
            return
        }
        executor.execute {
            val comps = flatList.mapNotNull { ComponentName.unflattenFromString(it) }.toSet()
            val matched = IconPackCodec.matchComponentsFromPack(this, packPkg, comps)
            val matchedKeys = ArrayList<String>()
            val matchedDrawables = ArrayList<String>()
            for ((comp, drawable) in matched) {
                val flat = comp.flattenToShortString()
                if (IconPackCodec.bakeDrawableToDisk(this, flat, packPkg, drawable)) {
                    matchedKeys.add(flat)
                    matchedDrawables.add(drawable)
                }
            }
            mainHandler.post {
                val data = Intent().apply {
                    putStringArrayListExtra("matched_keys", matchedKeys)
                    putStringArrayListExtra("matched_drawables", matchedDrawables)
                    putExtra(RESULT_PACK_PKG, packPkg)
                }
                finishClean(RESULT_OK, data)
            }
        }
    }

    private fun buildPickerUi(appLabel: String) {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(paper)
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(this).apply {
            text = "更換圖示 · $appLabel"
            setTextColor(ink)
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val clearBtn = monoButton("單字標記") {
            IconPackCodec.deleteBakedBitmap(this, targetComponent)
            val data = Intent().apply { putExtra(RESULT_CLEARED, true) }
            finishClean(RESULT_OK, data)
        }
        val closeBtn = monoButton("✕") { finishClean(RESULT_CANCELED) }
        header.addView(title)
        header.addView(clearBtn, marginLp(dp(6), 0))
        header.addView(closeBtn)
        root.addView(header)

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, dp(8))
        }
        packButton = monoButton("載入圖示包…") { showPackSelector() }
        val searchBox = EditText(this).apply {
            hint = "搜尋關鍵字（如 book / manga）"
            setTextColor(ink)
            setHintTextColor(muted)
            textSize = 15f
            isSingleLine = true
            background = borderBg()
            setPadding(dp(10), dp(6), dp(10), dp(6))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = dp(8)
            }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    applyFilter(s?.toString().orEmpty())
                }
            })
        }
        controls.addView(packButton)
        controls.addView(searchBox)
        root.addView(controls)

        statusText = TextView(this).apply {
            text = "索引載入中…"
            setTextColor(ink)
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setPadding(0, 0, 0, dp(6))
        }
        root.addView(statusText)

        gridContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        root.addView(gridContainer)

        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, 0)
        }
        val prevBtn = monoButton("← 上一頁") {
            if (page > 0) {
                page--
                renderPage()
            }
        }
        pageText = TextView(this).apply {
            text = "0 / 0"
            setTextColor(ink)
            textSize = 14f
            typeface = Typeface.MONOSPACE
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val nextBtn = monoButton("下一頁 →") {
            val totalPages = ((filteredNames.size + PAGE_SIZE - 1) / PAGE_SIZE).coerceAtLeast(1)
            if (page + 1 < totalPages) {
                page++
                renderPage()
            }
        }
        footer.addView(prevBtn)
        footer.addView(pageText)
        footer.addView(nextBtn)
        root.addView(footer)

        setContentView(root)
    }

    private fun loadPacksAndIndex(preferredPackPkg: String?) {
        executor.execute {
            val found = IconPackCodec.discoverIconPacks(this)
            val chosen = found.firstOrNull { it.packageName == preferredPackPkg }
                ?: found.firstOrNull { it.packageName.contains("arcticons", ignoreCase = true) }
                ?: found.firstOrNull()
            mainHandler.post {
                packs = found
                if (chosen == null) {
                    packButton.text = "無圖示包"
                    statusText.text = "未偵測到已安裝的圖示包（建議安裝 Arcticons Day/Night）"
                    return@post
                }
                selectPack(chosen)
            }
        }
    }

    private fun showPackSelector() {
        if (packs.isEmpty()) return
        val labels = packs.map { it.label }
        val activeIdx = packs.indexOfFirst { it.packageName == currentPack?.packageName }
        showMonoMenu(this, nightMode, "選擇圖示包", labels, activeIndex = activeIdx) { which ->
            selectPack(packs[which])
        }
    }

    private fun selectPack(pack: IconPackInfo) {
        currentPack = pack
        packButton.text = "${pack.label} ▾"
        statusText.text = "正在索引 ${pack.label}…"
        gridContainer.removeAllViews()
        executor.execute {
            val names = IconPackCodec.loadDrawableNames(this, pack.packageName)
            mainHandler.post {
                allNames = names
                filteredNames = names
                page = 0
                statusText.text = "${pack.label} · 共 ${String.format(Locale.US, "%,d", names.size)} 個圖示"
                renderPage()
            }
        }
    }

    private fun applyFilter(query: String) {
        val q = query.trim().lowercase()
        filteredNames = if (q.isEmpty()) allNames else allNames.filter { it.lowercase().contains(q) }
        page = 0
        statusText.text = "${currentPack?.label.orEmpty()} · 符合 ${String.format(Locale.US, "%,d", filteredNames.size)} / ${String.format(Locale.US, "%,d", allNames.size)}"
        renderPage()
    }

    private fun renderPage() {
        gridContainer.removeAllViews()
        val packPkg = currentPack?.packageName ?: return
        val totalPages = ((filteredNames.size + PAGE_SIZE - 1) / PAGE_SIZE).coerceAtLeast(1)
        page = page.coerceIn(0, totalPages - 1)
        pageText.text = "${page + 1} / $totalPages"

        val start = page * PAGE_SIZE
        val slice = filteredNames.subList(start, minOf(start + PAGE_SIZE, filteredNames.size))

        for (rowIdx in 0 until 4) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            }
            for (colIdx in 0 until 4) {
                val itemIdx = rowIdx * 4 + colIdx
                val cell = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    background = borderBg()
                    setPadding(dp(4), dp(4), dp(4), dp(4))
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                        setMargins(dp(2), dp(2), dp(2), dp(2))
                    }
                }
                if (itemIdx < slice.size) {
                    val drawableName = slice[itemIdx]
                    val iv = ImageView(this).apply {
                        layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        val d = IconPackCodec.loadPackDrawable(this@IconPickerActivity, packPkg, drawableName)
                        if (d != null) {
                            d.mutate().colorFilter = PorterDuffColorFilter(ink, PorterDuff.Mode.SRC_IN)
                            setImageDrawable(d)
                        }
                    }
                    val tv = TextView(this).apply {
                        text = drawableName
                        setTextColor(ink)
                        textSize = 11f
                        typeface = Typeface.MONOSPACE
                        maxLines = 1
                        gravity = Gravity.CENTER
                        setPadding(0, dp(4), 0, 0)
                    }
                    cell.addView(iv)
                    cell.addView(tv)
                    cell.setOnClickListener { pickIcon(packPkg, drawableName) }
                }
                row.addView(cell)
            }
            gridContainer.addView(row)
        }
    }

    private fun pickIcon(packPkg: String, drawableName: String) {
        statusText.text = "寫入圖示：$drawableName…"
        executor.execute {
            val ok = IconPackCodec.bakeDrawableToDisk(this, targetComponent, packPkg, drawableName)
            mainHandler.post {
                if (ok) {
                    val data = Intent().apply {
                        putExtra(RESULT_PACK_PKG, packPkg)
                        putExtra(RESULT_DRAWABLE, drawableName)
                    }
                    finishClean(RESULT_OK, data)
                } else {
                    statusText.text = "寫入失敗，請重試"
                }
            }
        }
    }

    private fun finishClean(resultCode: Int, data: Intent? = null) {
        if (data != null) setResult(resultCode, data) else setResult(resultCode)
        finish()
        overridePendingTransition(0, 0)
        // Reclaim 100% of external icon pack resources.arsc pages immediately after IPC result delivery.
        mainHandler.postDelayed({ Process.killProcess(Process.myPid()) }, 120)
    }

    private fun monoButton(label: String, onClick: () -> Unit): Button =
        Button(this).apply {
            text = label
            setTextColor(ink)
            textSize = 13f
            isAllCaps = false
            background = borderBg()
            setPadding(dp(10), dp(6), dp(10), dp(6))
            minHeight = 0
            minimumHeight = 0
            minWidth = 0
            minimumWidth = 0
            setOnClickListener { onClick() }
        }

    private fun borderBg(): GradientDrawable =
        GradientDrawable().apply {
            setColor(paper)
            setStroke(2, ink)
        }

    private fun marginLp(right: Int, bottom: Int) =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            rightMargin = right
            bottomMargin = bottom
        }

    private fun dp(v: Int): Int = Math.round(v * resources.displayMetrics.density)
}
