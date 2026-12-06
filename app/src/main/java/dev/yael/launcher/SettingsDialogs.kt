package dev.yael.launcher

import android.app.AlertDialog
import android.app.Dialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView

class YaelSettingsDialog(private val host: MainActivity) : Dialog(host, R.style.YaelTheme) {

    private lateinit var rootLayout: LinearLayout
    private lateinit var contentContainer: LinearLayout
    private var lastIsDefault = false

    private val night get() = host.isNightMode()
    private val paper get() = if (night) Color.BLACK else Color.WHITE
    private val ink get() = if (night) Color.WHITE else Color.BLACK
    private val muted get() = if (night) Color.LTGRAY else Color.DKGRAY

    init {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        setContentView(buildShell())
        window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        applyImmersiveFullScreen(window, paper)
        refresh()
    }

    override fun onStart() {
        super.onStart()
        hideBars()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            hideBars()
            if (lastIsDefault != host.isDefaultLauncher()) refresh()
        }
    }

    private fun hideBars() {
        applyImmersiveFullScreen(window, paper)
    }

    private fun buildShell(): LinearLayout {
        rootLayout = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(26), dp(24), dp(22))
        }
        contentContainer = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        val scroll = ScrollView(host).apply {
            isVerticalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            addView(contentContainer)
        }
        rootLayout.addView(scroll)
        return rootLayout
    }

    fun refresh() {
        hideBars()
        rootLayout.setBackgroundColor(paper)
        contentContainer.removeAllViews()

        val cfg = host.currentConfig()
        val hasCal = cfg.pinned.any { it.component == RenderSlot.WIDGET_CALENDAR }

        val header = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(10)
            }
        }
        header.addView(TextView(host).apply {
            text = "設定"
            setTextColor(ink)
            textSize = 24f
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        header.addView(Button(host).apply {
            text = "✕"
            setTextColor(ink)
            textSize = 16f
            isAllCaps = false
            background = borderBg(false)
            setPadding(dp(14), dp(7), dp(14), dp(7))
            minHeight = 0
            minimumHeight = 0
            minWidth = 0
            minimumWidth = 0
            setOnClickListener { dismiss() }
        })
        contentContainer.addView(header)
        contentContainer.addView(View(host).apply {
            setBackgroundColor(ink)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 2).apply {
                bottomMargin = dp(16)
            }
        })

        lastIsDefault = host.isDefaultLauncher()
        if (!lastIsDefault) {
            contentContainer.addView(Button(host).apply {
                text = "設為預設桌面"
                setTextColor(paper)
                textSize = 16f
                typeface = Typeface.DEFAULT_BOLD
                isAllCaps = false
                background = borderBg(true)
                setPadding(dp(14), dp(13), dp(14), dp(13))
                minHeight = 0
                minimumHeight = 0
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    setMargins(dp(2), 0, dp(2), dp(16))
                }
                setOnClickListener { host.requestDefaultLauncher() }
            })
        }

        addSectionTitle("外觀與顯示")
        val r1 = horizontalRow(0)
        r1.addView(matrixTile("預設圖示包", host.currentIconPackLabel(), false, 80) {
            host.showGlobalIconPackDialog { refresh() }
        })
        r1.addView(matrixTile("首頁極簡月曆", if (hasCal) "已開啟" else "已關閉", hasCal, 80) {
            host.toggleCalendarWidget()
            refresh()
        })
        contentContainer.addView(r1)

        val r2 = horizontalRow(18)
        r2.addView(matrixTile("頂欄顯示電量", if (cfg.showBattery) "已開啟" else "已關閉", cfg.showBattery, 80) {
            host.toggleBatteryPct()
            refresh()
        })
        r2.addView(matrixTile("顯示極性", if (cfg.nightMode) "夜間反白" else "白紙黑墨", cfg.nightMode, 80) {
            host.togglePolarity()
            refresh()
        })
        contentContainer.addView(r2)

        addSectionTitle("底欄按鈕")
        val colRow = horizontalRow(18)
        val posLabels = arrayOf("左", "中", "右")
        for (i in 0 until 3) {
            val uid = cfg.colophon[i]
            colRow.addView(
                matrixTile(posLabels[i], uid.label, false, 102, uid.longPressHint) {
                    host.showUtilitySlotPicker(i) { refresh() }
                }
            )
        }
        contentContainer.addView(colRow)

        addSectionTitle("實體按鍵")
        val entries = cfg.keyBindings.entries.toList()
        var idx = 0
        while (idx < entries.size) {
            val row = horizontalRow(4)
            val first = entries[idx]
            row.addView(keyTile(first.key, host.describeKeyAction(first.value)) {
                KeyRecorderDialog(host, editingKeyCode = first.key) { refresh() }.show()
            })
            if (idx + 1 < entries.size) {
                val second = entries[idx + 1]
                row.addView(keyTile(second.key, host.describeKeyAction(second.value)) {
                    KeyRecorderDialog(host, editingKeyCode = second.key) { refresh() }.show()
                })
            } else {
                row.addView(View(host).apply {
                    layoutParams = LinearLayout.LayoutParams(0, dp(88), 1f).apply {
                        setMargins(dp(2), dp(2), dp(2), dp(2))
                    }
                })
            }
            contentContainer.addView(row)
            idx += 2
        }

        val addKeyBtn = Button(host).apply {
            text = "+ 錄製按鍵"
            setTextColor(ink)
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            isAllCaps = false
            background = dashedBg()
            setPadding(dp(12), dp(12), dp(12), dp(12))
            minHeight = 0
            minimumHeight = 0
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                setMargins(dp(2), dp(4), dp(2), dp(18))
            }
            setOnClickListener {
                KeyRecorderDialog(host, editingKeyCode = null) { refresh() }.show()
            }
        }
        contentContainer.addView(addKeyBtn)

        addSectionTitle("系統")
        val sysRow = horizontalRow(0)
        sysRow.addView(matrixTile("中文排序", cfg.cjkSortOrder.label, false, 78) {
            host.toggleCjkSortOrder()
            refresh()
        })
        sysRow.addView(matrixTile("配置", "重設預設配置", false, 78) {
            AlertDialog.Builder(host)
                .setTitle("重設為預設配置？")
                .setPositiveButton("重設") { _, _ ->
                    host.resetToDefaults()
                    refresh()
                }
                .setNegativeButton("取消", null)
                .show()
        })
        contentContainer.addView(sysRow)
    }

    private fun addSectionTitle(title: String) {
        contentContainer.addView(TextView(host).apply {
            text = title
            setTextColor(muted)
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.08f
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(8)
            }
        })
    }

    private fun horizontalRow(bottomMarginDp: Int): LinearLayout =
        LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(bottomMarginDp)
            }
        }

    private fun matrixTile(
        kicker: String,
        value: String,
        inverted: Boolean,
        heightDp: Int,
        hint: String? = null,
        onClick: () -> Unit
    ): LinearLayout {
        val fg = if (inverted) paper else ink
        val subFg = if (inverted) paper else muted
        return LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = borderBg(inverted)
            setPadding(dp(14), dp(12), dp(12), dp(12))
            layoutParams = LinearLayout.LayoutParams(0, dp(heightDp), 1f).apply {
                setMargins(dp(2), dp(2), dp(2), dp(2))
            }
            addView(TextView(host).apply {
                text = kicker
                setTextColor(subFg)
                textSize = 12f
                maxLines = 1
            })
            addView(View(host).apply {
                layoutParams = LinearLayout.LayoutParams(1, 0, 1f)
            })
            addView(TextView(host).apply {
                text = value
                setTextColor(fg)
                textSize = 17f
                typeface = Typeface.DEFAULT_BOLD
                maxLines = 1
            })
            if (hint != null) {
                addView(TextView(host).apply {
                    text = hint
                    setTextColor(subFg)
                    textSize = 11f
                    maxLines = 1
                    setPadding(0, dp(4), 0, 0)
                })
            }
            setOnClickListener { onClick() }
        }
    }

    private fun keyTile(keyCode: Int, actionLabel: String, onClick: () -> Unit): LinearLayout {
        return LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = borderBg(false)
            setPadding(dp(14), dp(12), dp(12), dp(12))
            layoutParams = LinearLayout.LayoutParams(0, dp(88), 1f).apply {
                setMargins(dp(2), dp(2), dp(2), dp(2))
            }
            addView(TextView(host).apply {
                text = "KEY $keyCode"
                setTextColor(paper)
                setBackgroundColor(ink)
                textSize = 11f
                typeface = Typeface.MONOSPACE
                setPadding(dp(7), dp(2), dp(7), dp(2))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            })
            addView(View(host).apply {
                layoutParams = LinearLayout.LayoutParams(1, 0, 1f)
            })
            addView(TextView(host).apply {
                text = actionLabel
                setTextColor(ink)
                textSize = 17f
                typeface = Typeface.DEFAULT_BOLD
                maxLines = 1
            })
            setOnClickListener { onClick() }
        }
    }

    private fun borderBg(filled: Boolean) = GradientDrawable().apply {
        setColor(if (filled) ink else paper)
        setStroke(2, ink)
    }

    private fun dashedBg() = GradientDrawable().apply {
        setColor(paper)
        setStroke(2, ink, dp(6).toFloat(), dp(4).toFloat())
    }

    private fun dp(v: Int): Int = Math.round(v * host.resources.displayMetrics.density)
}

class KeyRecorderDialog(
    private val host: MainActivity,
    private val editingKeyCode: Int?,
    private val onSaved: () -> Unit
) : Dialog(host, R.style.YaelOverlayDialogTheme) {

    private var capturedKeyCode: Int? = editingKeyCode
    private lateinit var captureBanner: TextView
    private lateinit var actionsContainer: LinearLayout

    private val night get() = host.isNightMode()
    private val paper get() = if (night) Color.BLACK else Color.WHITE
    private val ink get() = if (night) Color.WHITE else Color.BLACK
    private val dimStroke get() = if (night) Color.DKGRAY else Color.LTGRAY

    companion object {
        private val RESERVED_KEYS = setOf(
            KeyEvent.KEYCODE_POWER,
            KeyEvent.KEYCODE_HOME,
            KeyEvent.KEYCODE_BACK,
            KeyEvent.KEYCODE_SLEEP,
            KeyEvent.KEYCODE_WAKEUP,
            KeyEvent.KEYCODE_APP_SWITCH
        )
    }

    init {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        setContentView(buildBackdrop())
        window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        applyImmersiveFullScreen(window)
        renderCaptureState()
    }

    override fun onStart() {
        super.onStart()
        hideBars()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideBars()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode
        if (code in RESERVED_KEYS) return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_DOWN) {
            capturedKeyCode = code
            renderCaptureState()
        }
        return true
    }

    private fun hideBars() {
        applyImmersiveFullScreen(window)
    }

    private fun buildBackdrop(): FrameLayout {
        val backdrop = FrameLayout(host).apply {
            setOnClickListener { dismiss() }
        }
        val card = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            background = GradientDrawable().apply {
                setColor(paper)
                setStroke(3, ink)
            }
            setPadding(dp(20), dp(18), dp(20), dp(18))
        }

        val header = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(12)
            }
        }
        header.addView(TextView(host).apply {
            text = "錄製按鍵"
            setTextColor(ink)
            textSize = 19f
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        header.addView(monoButton("✕", enabled = true) { dismiss() })
        card.addView(header)

        captureBanner = TextView(host).apply {
            gravity = Gravity.CENTER
            textSize = 18f
            typeface = Typeface.MONOSPACE
            setPadding(dp(12), dp(16), dp(12), dp(16))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(14)
            }
        }
        card.addView(captureBanner)

        actionsContainer = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }
        card.addView(actionsContainer)

        val cardW = (host.resources.displayMetrics.widthPixels * 0.88f).toInt()
        backdrop.addView(
            card,
            FrameLayout.LayoutParams(cardW, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
        )
        return backdrop
    }

    private fun renderCaptureState() {
        val code = capturedKeyCode
        val ready = code != null
        if (ready) {
            captureBanner.text = "KEY $code"
            captureBanner.setTextColor(paper)
            captureBanner.background = GradientDrawable().apply {
                setColor(ink)
                setStroke(2, ink)
            }
        } else {
            captureBanner.text = "按下實體鍵"
            captureBanner.setTextColor(ink)
            captureBanner.background = GradientDrawable().apply {
                setColor(paper)
                setStroke(2, ink, dp(6).toFloat(), dp(4).toFloat())
            }
        }

        actionsContainer.removeAllViews()
        val activeToken = code?.let { host.currentConfig().keyBindings[it] }
        val choices = host.buildKeyActionChoices()
        var i = 0
        while (i < choices.size) {
            val row = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(6)
                }
            }
            val (l1, t1) = choices[i]
            val active1 = ready && isActionSelected(t1, activeToken)
            row.addView(actionButton(l1, t1, ready, active1))
            if (i + 1 < choices.size) {
                val (l2, t2) = choices[i + 1]
                val active2 = ready && isActionSelected(t2, activeToken)
                row.addView(actionButton(l2, t2, ready, active2).apply {
                    (layoutParams as LinearLayout.LayoutParams).leftMargin = dp(6)
                })
            } else {
                row.addView(View(host).apply {
                    layoutParams = LinearLayout.LayoutParams(0, 1, 1f).apply { leftMargin = dp(6) }
                })
            }
            actionsContainer.addView(row)
            i += 2
        }

        if (editingKeyCode != null) {
            val removeBtn = monoButton("移除此按鍵", enabled = true) {
                host.removeKeyBinding(editingKeyCode)
                dismiss()
                onSaved()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(8)
                }
            }
            actionsContainer.addView(removeBtn)
        }
    }

    private fun isActionSelected(token: String, activeToken: String?): Boolean {
        if (activeToken == null) return false
        if (token == "__pick_app__") return activeToken.startsWith("app:")
        return token == activeToken
    }

    private fun actionButton(label: String, token: String, ready: Boolean, active: Boolean): Button =
        monoButton(label, enabled = ready, filled = active) {
            val code = capturedKeyCode ?: return@monoButton
            if (token == "__pick_app__") {
                dismiss()
                host.pickAppForKey { app ->
                    host.saveKeyBinding(editingKeyCode, code, "app:${app.flatKey}")
                    onSaved()
                }
            } else {
                host.saveKeyBinding(editingKeyCode, code, token)
                dismiss()
                onSaved()
            }
        }.apply {
            textSize = 15f
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(12), dp(12), dp(12))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

    private fun monoButton(label: String, enabled: Boolean, filled: Boolean = false, onClick: () -> Unit): Button =
        Button(host).apply {
            text = label
            setTextColor(when {
                !enabled -> dimStroke
                filled -> paper
                else -> ink
            })
            textSize = 14f
            typeface = if (filled) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            isAllCaps = false
            isEnabled = enabled
            background = GradientDrawable().apply {
                setColor(if (filled && enabled) ink else paper)
                setStroke(2, if (enabled) ink else dimStroke)
            }
            setPadding(dp(12), dp(7), dp(12), dp(7))
            minHeight = 0
            minimumHeight = 0
            minWidth = 0
            minimumWidth = 0
            setOnClickListener { onClick() }
        }

    private fun dp(v: Int): Int = Math.round(v * host.resources.displayMetrics.density)
}

class FrontlightDialog(
    private val host: MainActivity,
    private val onChanged: () -> Unit = {}
) : Dialog(host, R.style.YaelOverlayDialogTheme) {

    private var curBrightness: Int
    private var curWarmth: Int

    private lateinit var briValueTv: TextView
    private lateinit var warmValueTv: TextView
    private lateinit var briBar: SeekBar
    private lateinit var warmBar: SeekBar
    private lateinit var presetScroll: ScrollView
    private lateinit var presetContainer: LinearLayout

    private val night get() = host.isNightMode()
    private val paper get() = if (night) Color.BLACK else Color.WHITE
    private val ink get() = if (night) Color.WHITE else Color.BLACK

    init {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        val cfg = host.currentConfig()
        val active = cfg.frontlightPresets.getOrElse(cfg.frontlightStep) { FrontlightPreset("關燈", 0, 0) }
        curBrightness = active.brightness
        curWarmth = active.warmth

        setContentView(buildBackdrop())
        window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        applyImmersiveFullScreen(window)
        refreshPresets()
    }

    override fun onStart() {
        super.onStart()
        hideBars()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideBars()
    }

    private fun hideBars() {
        applyImmersiveFullScreen(window)
    }

    private fun buildBackdrop(): FrameLayout {
        val backdrop = FrameLayout(host).apply {
            setOnClickListener { dismiss() }
        }
        val root = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            background = GradientDrawable().apply {
                setColor(paper)
                setStroke(3, ink)
            }
            setPadding(dp(20), dp(18), dp(20), dp(18))
        }

        val header = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(12)
            }
        }
        header.addView(TextView(host).apply {
            text = "前光"
            setTextColor(ink)
            textSize = 19f
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        header.addView(monoButton("✕") { dismiss() })
        root.addView(header)

        briValueTv = TextView(host)
        briBar = SeekBar(host)
        root.addView(buildSliderSection("亮度", curBrightness, briValueTv, briBar) { v ->
            curBrightness = v
            host.previewFrontlight(curBrightness, curWarmth)
        })

        warmValueTv = TextView(host)
        warmBar = SeekBar(host)
        root.addView(buildSliderSection("色溫", curWarmth, warmValueTv, warmBar) { v ->
            curWarmth = v
            host.previewFrontlight(curBrightness, curWarmth)
        })

        root.addView(TextView(host).apply {
            text = "設定檔"
            setTextColor(ink)
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(8), 0, dp(8))
        })

        presetContainer = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }
        presetScroll = ScrollView(host).apply {
            isVerticalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            addView(presetContainer)
        }
        root.addView(presetScroll)

        val addBtn = monoButton("+ 新增設定檔") { promptAddPreset() }.apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(10)
            }
        }
        root.addView(addBtn)

        val cardW = (host.resources.displayMetrics.widthPixels * 0.90f).toInt()
        backdrop.addView(
            root,
            FrameLayout.LayoutParams(cardW, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
        )
        return backdrop
    }

    private fun buildSliderSection(
        label: String,
        initial: Int,
        valueTv: TextView,
        bar: SeekBar,
        onValue: (Int) -> Unit
    ): LinearLayout {
        val box = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(10)
            }
        }
        val top = LinearLayout(host).apply { orientation = LinearLayout.HORIZONTAL }
        top.addView(TextView(host).apply {
            text = label
            setTextColor(ink)
            textSize = 15f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        valueTv.apply {
            text = "$initial / 24"
            setTextColor(ink)
            textSize = 14f
            typeface = Typeface.MONOSPACE
        }
        top.addView(valueTv)
        box.addView(top)

        val row = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, 0)
        }
        val minusBtn = monoButton("−") {
            val next = (bar.progress - 1).coerceIn(0, 24)
            bar.progress = next
            valueTv.text = "$next / 24"
            onValue(next)
        }
        val plusBtn = monoButton("+") {
            val next = (bar.progress + 1).coerceIn(0, 24)
            bar.progress = next
            valueTv.text = "$next / 24"
            onValue(next)
        }
        bar.apply {
            max = 24
            progress = initial
            progressTintList = ColorStateList.valueOf(ink)
            thumbTintList = ColorStateList.valueOf(ink)
            progressBackgroundTintList = ColorStateList.valueOf(if (night) Color.DKGRAY else Color.LTGRAY)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = dp(8)
                rightMargin = dp(8)
            }
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar, progress: Int, fromUser: Boolean) {
                    valueTv.text = "$progress / 24"
                    if (fromUser) onValue(progress)
                }
                override fun onStartTrackingTouch(sb: SeekBar) = Unit
                override fun onStopTrackingTouch(sb: SeekBar) = Unit
            })
        }
        row.addView(minusBtn)
        row.addView(bar)
        row.addView(plusBtn)
        box.addView(row)
        return box
    }

    private fun refreshPresets() {
        presetContainer.removeAllViews()
        val cfg = host.currentConfig()
        val lp = presetScroll.layoutParams
        lp.height = if (cfg.frontlightPresets.size > 5) dp(260) else ViewGroup.LayoutParams.WRAP_CONTENT
        presetScroll.layoutParams = lp
        cfg.frontlightPresets.forEachIndexed { idx, preset ->
            val isActive = idx == cfg.frontlightStep
            val row = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = borderBg(isActive)
                setPadding(dp(12), dp(8), dp(8), dp(8))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(6)
                }
                setOnClickListener {
                    curBrightness = preset.brightness
                    curWarmth = preset.warmth
                    briBar.progress = curBrightness
                    warmBar.progress = curWarmth
                    briValueTv.text = "$curBrightness / 24"
                    warmValueTv.text = "$curWarmth / 24"
                    host.selectFrontlightPreset(idx)
                    refreshPresets()
                    onChanged()
                }
            }
            val fg = if (isActive) paper else ink
            row.addView(TextView(host).apply {
                text = preset.name
                setTextColor(fg)
                textSize = 15f
                typeface = if (isActive) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            row.addView(TextView(host).apply {
                text = "${preset.brightness} / ${preset.warmth}"
                setTextColor(fg)
                textSize = 12f
                typeface = Typeface.MONOSPACE
                setPadding(0, 0, dp(10), 0)
            })
            row.addView(monoButton("調整") { showPresetMenu(idx, preset) })
            presetContainer.addView(row)
        }
    }

    private fun showPresetMenu(idx: Int, preset: FrontlightPreset) {
        val list = host.currentConfig().frontlightPresets
        val items = mutableListOf("覆寫為 ${curBrightness} / ${curWarmth}", "重新命名")
        if (list.size > 1) items += "刪除"

        AlertDialog.Builder(host)
            .setTitle(preset.name)
            .setItems(items.toTypedArray()) { _, which ->
                when (which) {
                    0 -> {
                        val updated = list.toMutableList()
                        updated[idx] = preset.copy(brightness = curBrightness, warmth = curWarmth)
                        host.saveFrontlightPresets(updated, idx)
                        refreshPresets()
                        onChanged()
                    }
                    1 -> promptRenamePreset(idx, preset)
                    2 -> {
                        val updated = list.toMutableList().apply { removeAt(idx) }
                        val nextIdx = host.currentConfig().frontlightStep.coerceIn(0, updated.lastIndex)
                        host.saveFrontlightPresets(updated, nextIdx)
                        refreshPresets()
                        onChanged()
                    }
                }
            }
            .show()
    }

    private fun promptRenamePreset(idx: Int, preset: FrontlightPreset) {
        val input = EditText(host).apply { setText(preset.name) }
        AlertDialog.Builder(host)
            .setTitle("設定檔名稱")
            .setView(input)
            .setPositiveButton("儲存") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) {
                    val updated = host.currentConfig().frontlightPresets.toMutableList()
                    updated[idx] = preset.copy(name = name)
                    host.saveFrontlightPresets(updated, host.currentConfig().frontlightStep)
                    refreshPresets()
                    onChanged()
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun promptAddPreset() {
        val input = EditText(host).apply { hint = "名稱" }
        AlertDialog.Builder(host)
            .setTitle("新增設定檔（${curBrightness} / ${curWarmth}）")
            .setView(input)
            .setPositiveButton("新增") { _, _ ->
                val name = input.text.toString().trim().ifEmpty { "自訂" }
                val updated = host.currentConfig().frontlightPresets + FrontlightPreset(name, curBrightness, curWarmth)
                host.saveFrontlightPresets(updated, updated.lastIndex)
                refreshPresets()
                onChanged()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun monoButton(label: String, onClick: () -> Unit): Button =
        Button(host).apply {
            text = label
            setTextColor(ink)
            textSize = 13f
            isAllCaps = false
            background = borderBg(false)
            setPadding(dp(12), dp(7), dp(12), dp(7))
            minHeight = 0
            minimumHeight = 0
            minWidth = 0
            minimumWidth = 0
            setOnClickListener { onClick() }
        }

    private fun borderBg(filled: Boolean) = GradientDrawable().apply {
        setColor(if (filled) ink else paper)
        setStroke(2, ink)
    }

    private fun dp(v: Int): Int = Math.round(v * host.resources.displayMetrics.density)
}
