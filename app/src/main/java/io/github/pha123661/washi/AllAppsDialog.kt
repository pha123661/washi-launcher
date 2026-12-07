package io.github.pha123661.washi

import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

private class EyeToggleIconView(
    context: Context,
    private var open: Boolean,
    private var fg: Int
) : View(context) {
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 2.4f
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    fun update(open: Boolean, fg: Int) {
        this.open = open
        this.fg = fg
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val rx = width * 0.42f
        val ry = height * 0.34f
        stroke.color = fg
        fill.color = fg

        val eye = Path().apply {
            moveTo(cx - rx, cy)
            quadTo(cx, cy - ry * 1.45f, cx + rx, cy)
            quadTo(cx, cy + ry * 1.45f, cx - rx, cy)
            close()
        }
        canvas.drawPath(eye, stroke)
        canvas.drawCircle(cx, cy, minOf(rx, ry) * 0.34f, fill)
        if (!open) {
            canvas.drawLine(cx - rx * 0.80f, cy + ry * 0.90f, cx + rx * 0.80f, cy - ry * 0.90f, stroke)
        }
    }
}

class AllAppsDialog(
    private val host: MainActivity,
    private val catalog: AppCatalog,
    private val nightMode: Boolean,
    private val pickTitle: String? = null,
    private val onPickApp: ((AppEntry) -> Unit)? = null
) : Dialog(host, R.style.YaelTheme) {

    private val pageSize = 8
    private val isPickMode = onPickApp != null

    private var allApps: List<AppEntry> = emptyList()
    private var visibleApps: List<AppEntry> = emptyList()
    private var showHidden: Boolean = isPickMode
    private var page = 0
    private var swipeDownX = 0f
    private var swipeDownY = 0f

    private lateinit var sortBtn: Button
    private lateinit var hiddenBtn: LinearLayout
    private lateinit var hiddenIcon: EyeToggleIconView
    private lateinit var hiddenText: TextView
    private lateinit var listContainer: LinearLayout
    private lateinit var pagerRow: LinearLayout
    private lateinit var pageLabel: TextView

    private val paper get() = if (nightMode) Color.BLACK else Color.WHITE
    private val ink get() = if (nightMode) Color.WHITE else Color.BLACK

    init {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        allApps = catalog.loadAll()
        setContentView(buildContent())
        window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        applyList()
    }

    override fun onStart() {
        super.onStart()
        applyFullScreen()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyFullScreen()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        when (event.keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_PAGE_UP -> {
                if (event.action == KeyEvent.ACTION_DOWN) prevPage()
                return true
            }
            KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_PAGE_DOWN -> {
                if (event.action == KeyEvent.ACTION_DOWN) nextPage()
                return true
            }
        }
        return super.dispatchKeyEvent(event)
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
                    if (dx < 0) nextPage() else prevPage()
                    return true
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun applyFullScreen() {
        applyImmersiveFullScreen(window, paper)
    }

    private fun buildContent(): LinearLayout {
        val root = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(paper)
            setPadding(dp(20), dp(22), dp(20), dp(18))
        }

        // Proposal #3 Top Bar: Title + compact Sort + Eye Hidden Toggle + Close
        val header = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(10)
            }
        }
        header.addView(TextView(host).apply {
            text = pickTitle ?: "所有程式"
            setTextColor(ink)
            textSize = 21f
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })

        sortBtn = monoButton("") { showSortPicker() }.apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                rightMargin = dp(8)
            }
        }
        header.addView(sortBtn)

        hiddenIcon = EyeToggleIconView(host, open = false, fg = ink).apply {
            layoutParams = LinearLayout.LayoutParams(dp(20), dp(16)).apply {
                rightMargin = dp(5)
            }
        }
        hiddenText = TextView(host).apply {
            text = "隱藏"
            setTextColor(ink)
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
        }
        hiddenBtn = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = borderBg(false)
            setPadding(dp(11), dp(8), dp(12), dp(8))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                rightMargin = dp(8)
            }
            addView(hiddenIcon)
            addView(hiddenText)
            setOnClickListener {
                showHidden = !showHidden
                page = 0
                applyList()
            }
        }
        if (!isPickMode) {
            header.addView(hiddenBtn)
        }

        header.addView(monoButton("✕") { dismiss() })
        root.addView(header)

        // 2px hairline rule separating top bar from list
        root.addView(View(host).apply {
            setBackgroundColor(ink)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 2).apply {
                bottomMargin = dp(4)
            }
        })

        listContainer = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        root.addView(listContainer)

        // Compact pager (only visible when > 1 page)
        pagerRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, dp(10))
        }
        val prevBtn = monoButton("← 上一頁") { prevPage() }
        pageLabel = TextView(host).apply {
            setTextColor(ink)
            textSize = 14f
            typeface = Typeface.MONOSPACE
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val nextBtn = monoButton("下一頁 →") { nextPage() }
        pagerRow.addView(prevBtn)
        pagerRow.addView(pageLabel)
        pagerRow.addView(nextBtn)
        root.addView(pagerRow)

        // Proposal #3 Thumb-Reachable Bottom Colophon mirroring Home (only in normal mode)
        if (!isPickMode) {
            val colophon = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                background = GradientDrawable().apply {
                    setColor(paper)
                    setStroke(3, ink)
                }
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)).apply {
                    topMargin = dp(6)
                }
            }
            val yaelBtn = colophonAction("Washi 設定") {
                host.showYaelSettings()
                dismiss()
            }
            val divider = View(host).apply {
                setBackgroundColor(ink)
                layoutParams = LinearLayout.LayoutParams(2, ViewGroup.LayoutParams.MATCH_PARENT)
            }
            val sysBtn = colophonAction("系統設定") {
                host.launchFromDrawer {
                    runCatching { host.startActivity(Intent(Settings.ACTION_SETTINGS)) }.isSuccess
                }
            }
            colophon.addView(yaelBtn)
            colophon.addView(divider)
            colophon.addView(sysBtn)
            root.addView(colophon)
        }

        return root
    }

    private fun colophonAction(label: String, onClick: () -> Unit): TextView =
        TextView(host).apply {
            text = label
            setTextColor(ink)
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            setOnClickListener { onClick() }
        }

    private fun prevPage() {
        if (page > 0) {
            page--
            renderPage()
        }
    }

    private fun nextPage() {
        val total = ((visibleApps.size + pageSize - 1) / pageSize).coerceAtLeast(1)
        if (page + 1 < total) {
            page++
            renderPage()
        }
    }

    private fun showSortPicker() {
        showSortSheet(host) {
            page = 0
            applyList()
        }
    }

    private fun compactSortLabel(mode: AppSortMode): String = when (mode) {
        AppSortMode.NAME_ASC -> "⇅ A–Z ▾"
        AppSortMode.NAME_DESC -> "⇅ Z–A ▾"
        AppSortMode.PINNED_FIRST -> "⇅ 釘選 ▾"
        AppSortMode.RECENT_INSTALL -> "⇅ 最新 ▾"
    }

    fun refreshCatalog() {
        if (!isShowing) return
        allApps = catalog.loadAll(forceRefresh = true)
        applyList()
    }

    private fun applyList() {
        val pinnedSet = host.currentPinnedComponents()
        val hiddenSet = host.currentHiddenPackages()
        val mode = host.currentSortMode()

        sortBtn.text = compactSortLabel(mode)
        if (!isPickMode) {
            val fg = if (showHidden) paper else ink
            hiddenBtn.background = borderBg(showHidden)
            hiddenIcon.update(open = showHidden, fg = fg)
            hiddenText.text = if (showHidden) "全部" else "隱藏"
            hiddenText.setTextColor(fg)
        }

        val base = catalog.sortApps(allApps, mode, host.currentCjkSortOrder(), pinnedSet)
        visibleApps = base.filter { app -> showHidden || app.packageName !in hiddenSet }
        renderPage()
    }

    private fun renderPage() {
        listContainer.removeAllViews()
        val totalPages = ((visibleApps.size + pageSize - 1) / pageSize).coerceAtLeast(1)
        page = page.coerceIn(0, totalPages - 1)
        pagerRow.visibility = if (totalPages > 1) View.VISIBLE else View.GONE
        pageLabel.text = "${page + 1} / $totalPages"

        val start = page * pageSize
        val slice = visibleApps.subList(start, minOf(start + pageSize, visibleApps.size))
        val pinnedSet = host.currentPinnedComponents()
        val hiddenSet = host.currentHiddenPackages()

        val dividerColor = if (nightMode) Color.DKGRAY else Color.LTGRAY
        for ((rowIdx, app) in slice.withIndex()) {
            val isPinned = app.flatKey in pinnedSet
            val isHidden = app.packageName in hiddenSet
            val row = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(8), dp(8), dp(4), dp(8))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            }
            val nameTv = TextView(host).apply {
                text = if (isHidden) "${app.label}（隱藏）" else app.label
                setTextColor(ink)
                textSize = 18f
                typeface = if (isPinned) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                maxLines = 1
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            row.addView(nameTv)

            if (isPickMode) {
                row.setOnClickListener {
                    dismiss()
                    onPickApp?.invoke(app)
                }
            } else {
                val starBtn = monoButton(if (isPinned) "★" else "☆") {
                    if (isPinned) {
                        host.unpinApp(app.flatKey)
                        applyList()
                    } else {
                        host.pinAppAuto(app) { applyList() }
                    }
                }.apply {
                    textSize = 18f
                    setPadding(dp(14), dp(8), dp(14), dp(8))
                    styleButton(this, active = isPinned)
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        rightMargin = dp(8)
                    }
                }
                val manageBtn = monoButton("管理") { showAppActions(app, isHidden) }.apply {
                    textSize = 15f
                    setPadding(dp(16), dp(10), dp(16), dp(10))
                }
                row.addView(starBtn)
                row.addView(manageBtn)
                row.setOnClickListener {
                    host.launchFromDrawer { catalog.launch(app.component) }
                }
                row.setOnLongClickListener {
                    showAppActions(app, isHidden)
                    true
                }
            }
            listContainer.addView(row)
            if (rowIdx < slice.lastIndex) {
                listContainer.addView(View(host).apply {
                    setBackgroundColor(dividerColor)
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 2)
                })
            }
        }

        for (i in slice.size until pageSize) {
            listContainer.addView(
                LinearLayout(host).apply {
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
                }
            )
        }
    }

    private fun showAppActions(app: AppEntry, isHidden: Boolean) {
        val actions = listOf(
            if (isHidden) "取消隱藏" else "隱藏此程式",
            "應用程式資訊",
            "解除安裝"
        )
        showMonoMenu(host, nightMode, app.label, actions, subtitle = app.packageName) { which ->
            when (which) {
                0 -> {
                    host.toggleHiddenPackage(app.packageName)
                    applyList()
                }
                1 -> host.launchFromDrawer {
                    runCatching {
                        host.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.packageName}"))
                        )
                    }.isSuccess
                }
                2 -> host.launchFromDrawer {
                    runCatching {
                        host.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.packageName}")))
                    }.isSuccess
                }
            }
        }
    }

    private fun monoButton(label: String, onClick: () -> Unit): Button =
        Button(host).apply {
            text = label
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            isAllCaps = false
            setPadding(dp(12), dp(8), dp(12), dp(8))
            minHeight = 0
            minimumHeight = 0
            minWidth = 0
            minimumWidth = 0
            styleButton(this, active = false)
            setOnClickListener { onClick() }
        }

    private fun styleButton(btn: Button, active: Boolean) {
        btn.setTextColor(if (active) paper else ink)
        btn.background = borderBg(active)
    }

    private fun borderBg(filled: Boolean): GradientDrawable =
        GradientDrawable().apply {
            setColor(if (filled) ink else paper)
            setStroke(2, ink)
        }

    private fun dp(v: Int): Int = Math.round(v * host.resources.displayMetrics.density)
}
