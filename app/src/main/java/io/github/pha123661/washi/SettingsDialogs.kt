package io.github.pha123661.washi

import android.app.Dialog
import android.content.Context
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

private fun dpPx(ctx: Context, v: Int): Int = Math.round(v * ctx.resources.displayMetrics.density)

private fun monoBorder(paper: Int, ink: Int, filled: Boolean, strokePx: Int = 2): GradientDrawable =
    GradientDrawable().apply {
        setColor(if (filled) ink else paper)
        setStroke(strokePx, ink)
    }

private fun monoBtn(ctx: Context, label: String, paper: Int, ink: Int, filled: Boolean = false, onClick: () -> Unit): Button =
    Button(ctx).apply {
        text = label
        setTextColor(if (filled) paper else ink)
        textSize = 14f
        typeface = if (filled) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        isAllCaps = false
        background = monoBorder(paper, ink, filled)
        setPadding(dpPx(ctx, 14), dpPx(ctx, 10), dpPx(ctx, 14), dpPx(ctx, 10))
        minHeight = 0
        minimumHeight = 0
        minWidth = 0
        minimumWidth = 0
        setOnClickListener { onClick() }
    }

private fun monoHalo(ctx: Context, paper: Int, card: View): FrameLayout {
    val pad = dpPx(ctx, 7)
    return FrameLayout(ctx).apply {
        isClickable = true
        setBackgroundColor(paper)
        setPadding(pad, pad, pad, pad)
        addView(card, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }
}

fun showMonoMenu(
    context: Context,
    nightMode: Boolean,
    title: String,
    items: List<String>,
    subtitle: String? = null,
    activeIndex: Int = -1,
    onSelect: (Int) -> Unit
) {
    val paper = if (nightMode) Color.BLACK else Color.WHITE
    val ink = if (nightMode) Color.WHITE else Color.BLACK
    val muted = if (nightMode) Color.LTGRAY else Color.DKGRAY

    object : Dialog(context, R.style.YaelOverlayDialogTheme) {
        init {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            val backdrop = FrameLayout(context).apply { setOnClickListener { dismiss() } }
            val card = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                isClickable = true
                background = monoBorder(paper, ink, filled = false, strokePx = 3)
                setPadding(dpPx(context, 18), dpPx(context, 16), dpPx(context, 18), dpPx(context, 16))
            }

            val header = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val titleBox = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            titleBox.addView(TextView(context).apply {
                text = title
                setTextColor(ink)
                textSize = 18f
                typeface = Typeface.DEFAULT_BOLD
            })
            if (!subtitle.isNullOrBlank()) {
                titleBox.addView(TextView(context).apply {
                    text = subtitle
                    setTextColor(muted)
                    textSize = 11f
                    typeface = Typeface.MONOSPACE
                    setPadding(0, dpPx(context, 2), 0, 0)
                })
            }
            header.addView(titleBox)
            header.addView(monoBtn(context, "✕", paper, ink) { dismiss() }.apply {
                setPadding(dpPx(context, 12), dpPx(context, 6), dpPx(context, 12), dpPx(context, 6))
            })
            card.addView(header)

            card.addView(View(context).apply {
                setBackgroundColor(ink)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 2).apply {
                    topMargin = dpPx(context, 10)
                    bottomMargin = dpPx(context, 10)
                }
            })

            val listBox = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            items.forEachIndexed { idx, label ->
                val isActive = idx == activeIndex
                listBox.addView(monoBtn(context, label, paper, ink, filled = isActive) {
                    dismiss()
                    onSelect(idx)
                }.apply {
                    textSize = 16f
                    gravity = Gravity.START or Gravity.CENTER_VERTICAL
                    setPadding(dpPx(context, 14), dpPx(context, 13), dpPx(context, 14), dpPx(context, 13))
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        if (idx > 0) topMargin = dpPx(context, 6)
                    }
                })
            }
            if (items.size > 7) {
                card.addView(ScrollView(context).apply {
                    isVerticalScrollBarEnabled = false
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpPx(context, 380))
                    addView(listBox)
                })
            } else {
                card.addView(listBox)
            }

            val cardW = (context.resources.displayMetrics.widthPixels * 0.86f).toInt()
            backdrop.addView(monoHalo(context, paper, card), FrameLayout.LayoutParams(cardW, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
            setContentView(backdrop)
            window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            applyImmersiveFullScreen(window)
        }

        override fun onStart() {
            super.onStart()
            applyImmersiveFullScreen(window)
        }

        override fun onWindowFocusChanged(hasFocus: Boolean) {
            super.onWindowFocusChanged(hasFocus)
            if (hasFocus) applyImmersiveFullScreen(window)
        }
    }.show()
}

fun showMonoConfirm(
    context: Context,
    nightMode: Boolean,
    title: String,
    confirmLabel: String,
    onConfirm: () -> Unit
) {
    val paper = if (nightMode) Color.BLACK else Color.WHITE
    val ink = if (nightMode) Color.WHITE else Color.BLACK

    object : Dialog(context, R.style.YaelOverlayDialogTheme) {
        init {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            val backdrop = FrameLayout(context).apply { setOnClickListener { dismiss() } }
            val card = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                isClickable = true
                background = monoBorder(paper, ink, filled = false, strokePx = 3)
                setPadding(dpPx(context, 20), dpPx(context, 18), dpPx(context, 20), dpPx(context, 18))
            }
            card.addView(TextView(context).apply {
                text = title
                setTextColor(ink)
                textSize = 18f
                typeface = Typeface.DEFAULT_BOLD
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dpPx(context, 16)
                }
            })
            val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(monoBtn(context, "取消", paper, ink, filled = false) { dismiss() }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    rightMargin = dpPx(context, 8)
                }
            })
            row.addView(monoBtn(context, confirmLabel, paper, ink, filled = true) {
                dismiss()
                onConfirm()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            card.addView(row)

            val cardW = (context.resources.displayMetrics.widthPixels * 0.82f).toInt()
            backdrop.addView(monoHalo(context, paper, card), FrameLayout.LayoutParams(cardW, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
            setContentView(backdrop)
            window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            applyImmersiveFullScreen(window)
        }

        override fun onStart() {
            super.onStart()
            applyImmersiveFullScreen(window)
        }

        override fun onWindowFocusChanged(hasFocus: Boolean) {
            super.onWindowFocusChanged(hasFocus)
            if (hasFocus) applyImmersiveFullScreen(window)
        }
    }.show()
}

fun showMonoInput(
    context: Context,
    nightMode: Boolean,
    title: String,
    initial: String = "",
    hint: String = "",
    confirmLabel: String = "套用",
    onConfirm: (String) -> Unit
) {
    val paper = if (nightMode) Color.BLACK else Color.WHITE
    val ink = if (nightMode) Color.WHITE else Color.BLACK
    val muted = if (nightMode) Color.LTGRAY else Color.DKGRAY

    object : Dialog(context, R.style.YaelOverlayDialogTheme) {
        init {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            val backdrop = FrameLayout(context).apply { setOnClickListener { dismiss() } }
            val card = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                isClickable = true
                background = monoBorder(paper, ink, filled = false, strokePx = 3)
                setPadding(dpPx(context, 20), dpPx(context, 18), dpPx(context, 20), dpPx(context, 18))
            }
            card.addView(TextView(context).apply {
                text = title
                setTextColor(ink)
                textSize = 18f
                typeface = Typeface.DEFAULT_BOLD
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dpPx(context, 12)
                }
            })
            val input = EditText(context).apply {
                setText(initial)
                this.hint = hint
                setTextColor(ink)
                setHintTextColor(muted)
                textSize = 16f
                isSingleLine = true
                background = monoBorder(paper, ink, filled = false)
                setPadding(dpPx(context, 12), dpPx(context, 10), dpPx(context, 12), dpPx(context, 10))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dpPx(context, 14)
                }
            }
            card.addView(input)

            val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(monoBtn(context, "取消", paper, ink, filled = false) { dismiss() }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    rightMargin = dpPx(context, 8)
                }
            })
            row.addView(monoBtn(context, confirmLabel, paper, ink, filled = true) {
                val v = input.text.toString()
                dismiss()
                onConfirm(v)
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            card.addView(row)

            val cardW = (context.resources.displayMetrics.widthPixels * 0.86f).toInt()
            backdrop.addView(monoHalo(context, paper, card), FrameLayout.LayoutParams(cardW, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
            setContentView(backdrop)
            window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            applyImmersiveFullScreen(window)
        }

        override fun onStart() {
            super.onStart()
            applyImmersiveFullScreen(window)
        }

        override fun onWindowFocusChanged(hasFocus: Boolean) {
            super.onWindowFocusChanged(hasFocus)
            if (hasFocus) applyImmersiveFullScreen(window)
        }
    }.show()
}

fun showSortSheet(host: MainActivity, onChanged: () -> Unit) {
    val night = host.isNightMode()
    val paper = if (night) Color.BLACK else Color.WHITE
    val ink = if (night) Color.WHITE else Color.BLACK
    val muted = if (night) Color.LTGRAY else Color.DKGRAY

    object : Dialog(host, R.style.YaelOverlayDialogTheme) {
        private val bodyBox: LinearLayout

        init {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            val backdrop = FrameLayout(host).apply { setOnClickListener { dismiss() } }
            val card = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                isClickable = true
                background = monoBorder(paper, ink, filled = false, strokePx = 3)
                setPadding(dpPx(host, 18), dpPx(host, 16), dpPx(host, 18), dpPx(host, 16))
            }
            val header = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            header.addView(TextView(host).apply {
                text = "排序方式"
                setTextColor(ink)
                textSize = 18f
                typeface = Typeface.DEFAULT_BOLD
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            header.addView(monoBtn(host, "✕", paper, ink) { dismiss() }.apply {
                setPadding(dpPx(host, 12), dpPx(host, 6), dpPx(host, 12), dpPx(host, 6))
            })
            card.addView(header)
            card.addView(View(host).apply {
                setBackgroundColor(ink)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 2).apply {
                    topMargin = dpPx(host, 10)
                    bottomMargin = dpPx(host, 10)
                }
            })

            bodyBox = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }
            card.addView(bodyBox)
            render()

            val cardW = (host.resources.displayMetrics.widthPixels * 0.86f).toInt()
            backdrop.addView(monoHalo(host, paper, card), FrameLayout.LayoutParams(cardW, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
            setContentView(backdrop)
            window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            applyImmersiveFullScreen(window)
        }

        private fun render() {
            bodyBox.removeAllViews()
            val curMode = host.currentSortMode()
            val curCjk = host.currentCjkSortOrder()

            AppSortMode.values().forEachIndexed { idx, mode ->
                bodyBox.addView(monoBtn(host, mode.label, paper, ink, filled = mode == curMode) {
                    host.setAppSortMode(mode)
                    onChanged()
                    dismiss()
                }.apply {
                    textSize = 16f
                    gravity = Gravity.START or Gravity.CENTER_VERTICAL
                    setPadding(dpPx(host, 14), dpPx(host, 12), dpPx(host, 14), dpPx(host, 12))
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        if (idx > 0) topMargin = dpPx(host, 6)
                    }
                })
            }

            bodyBox.addView(TextView(host).apply {
                text = "中文排序"
                setTextColor(muted)
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                setPadding(0, dpPx(host, 14), 0, dpPx(host, 6))
            })
            val cjkRow = LinearLayout(host).apply { orientation = LinearLayout.HORIZONTAL }
            CjkSortOrder.values().forEachIndexed { i, order ->
                cjkRow.addView(monoBtn(host, order.label, paper, ink, filled = order == curCjk) {
                    host.setCjkSortOrder(order)
                    onChanged()
                    render()
                }.apply {
                    textSize = 15f
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (i > 0) leftMargin = dpPx(host, 8)
                    }
                })
            }
            bodyBox.addView(cjkRow)
        }

        override fun onStart() {
            super.onStart()
            applyImmersiveFullScreen(window)
        }
    }.show()
}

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
            setPadding(dp(22), dp(22), dp(22), dp(18))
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
                bottomMargin = dp(8)
            }
        }
        header.addView(TextView(host).apply {
            text = "設定"
            setTextColor(ink)
            textSize = 23f
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        header.addView(monoBtn(host, "✕", paper, ink) { dismiss() }.apply {
            textSize = 15f
            setPadding(dp(13), dp(6), dp(13), dp(6))
        })
        contentContainer.addView(header)
        contentContainer.addView(View(host).apply {
            setBackgroundColor(ink)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 2).apply {
                bottomMargin = dp(14)
            }
        })

        lastIsDefault = host.isDefaultLauncher()
        if (!lastIsDefault) {
            contentContainer.addView(monoBtn(host, "設為預設桌面", paper, ink, filled = true) {
                host.requestDefaultLauncher()
            }.apply {
                textSize = 15f
                setPadding(dp(14), dp(12), dp(14), dp(12))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    setMargins(dp(2), 0, dp(2), dp(14))
                }
            })
        }

        addSectionTitle("外觀與顯示")
        val r1 = horizontalRow(0)
        r1.addView(matrixTile("預設圖示包", host.currentIconPackLabel(), false, 72) {
            host.showGlobalIconPackDialog { refresh() }
        })
        r1.addView(matrixTile("首頁極簡月曆", if (hasCal) "已開啟" else "已關閉", hasCal, 72) {
            host.toggleCalendarWidget()
            refresh()
        })
        contentContainer.addView(r1)

        val r2 = horizontalRow(14)
        r2.addView(matrixTile("頂欄顯示電量", if (cfg.showBattery) "已開啟" else "已關閉", cfg.showBattery, 72) {
            host.toggleBatteryPct()
            refresh()
        })
        r2.addView(matrixTile("顯示極性", if (cfg.nightMode) "夜間反白" else "白紙黑墨", cfg.nightMode, 72) {
            host.togglePolarity()
            refresh()
        })
        contentContainer.addView(r2)

        addSectionTitle("底欄按鈕")
        val colRow = horizontalRow(14)
        val posLabels = arrayOf("左", "中", "右")
        for (i in 0 until 3) {
            val uid = cfg.colophon[i]
            colRow.addView(
                matrixTile(posLabels[i], uid.label, false, 92, uid.longPressHint) {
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
                    layoutParams = LinearLayout.LayoutParams(0, dp(80), 1f).apply {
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
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            isAllCaps = false
            background = dashedBg()
            setPadding(dp(12), dp(10), dp(12), dp(10))
            minHeight = 0
            minimumHeight = 0
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                setMargins(dp(2), dp(4), dp(2), dp(14))
            }
            setOnClickListener {
                KeyRecorderDialog(host, editingKeyCode = null) { refresh() }.show()
            }
        }
        contentContainer.addView(addKeyBtn)

        val resetBtn = monoBtn(host, "重設為預設配置", paper, ink, filled = false) {
            showMonoConfirm(host, night, "重設為預設配置？", "重設") {
                host.resetToDefaults()
                refresh()
            }
        }.apply {
            setTextColor(muted)
            textSize = 14f
            background = GradientDrawable().apply {
                setColor(paper)
                setStroke(2, muted)
            }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                setMargins(dp(2), dp(2), dp(2), 0)
            }
        }
        contentContainer.addView(resetBtn)
    }

    private fun addSectionTitle(title: String) {
        contentContainer.addView(TextView(host).apply {
            text = title
            setTextColor(muted)
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.08f
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(6)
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
            background = monoBorder(paper, ink, inverted)
            setPadding(dp(12), dp(10), dp(10), dp(10))
            layoutParams = LinearLayout.LayoutParams(0, dp(heightDp), 1f).apply {
                setMargins(dp(2), dp(2), dp(2), dp(2))
            }
            addView(TextView(host).apply {
                text = kicker
                setTextColor(subFg)
                textSize = 11.5f
                maxLines = 1
            })
            addView(View(host).apply {
                layoutParams = LinearLayout.LayoutParams(1, 0, 1f)
            })
            addView(TextView(host).apply {
                text = value
                setTextColor(fg)
                textSize = 16f
                typeface = Typeface.DEFAULT_BOLD
                maxLines = 1
            })
            if (hint != null) {
                addView(TextView(host).apply {
                    text = hint
                    setTextColor(subFg)
                    textSize = 10.5f
                    maxLines = 1
                    setPadding(0, dp(3), 0, 0)
                })
            }
            setOnClickListener { onClick() }
        }
    }

    private fun keyTile(keyCode: Int, actionLabel: String, onClick: () -> Unit): LinearLayout {
        return LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = monoBorder(paper, ink, false)
            setPadding(dp(12), dp(10), dp(10), dp(10))
            layoutParams = LinearLayout.LayoutParams(0, dp(80), 1f).apply {
                setMargins(dp(2), dp(2), dp(2), dp(2))
            }
            addView(TextView(host).apply {
                text = "KEY $keyCode"
                setTextColor(paper)
                setBackgroundColor(ink)
                textSize = 11f
                typeface = Typeface.MONOSPACE
                setPadding(dp(6), dp(2), dp(6), dp(2))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            })
            addView(View(host).apply {
                layoutParams = LinearLayout.LayoutParams(1, 0, 1f)
            })
            addView(TextView(host).apply {
                text = actionLabel
                setTextColor(ink)
                textSize = 16f
                typeface = Typeface.DEFAULT_BOLD
                maxLines = 1
            })
            setOnClickListener { onClick() }
        }
    }

    private fun dashedBg() = GradientDrawable().apply {
        setColor(paper)
        setStroke(2, ink, dp(6).toFloat(), dp(4).toFloat())
    }

    private fun dp(v: Int): Int = dpPx(host, v)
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
        applyImmersiveFullScreen(window)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyImmersiveFullScreen(window)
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

    private fun buildBackdrop(): FrameLayout {
        val backdrop = FrameLayout(host).apply { setOnClickListener { dismiss() } }
        val card = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            background = monoBorder(paper, ink, false, strokePx = 3)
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
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        header.addView(monoBtn(host, "✕", paper, ink) { dismiss() }.apply {
            setPadding(dp(12), dp(6), dp(12), dp(6))
        })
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

        val cardW = (host.resources.displayMetrics.widthPixels * 0.90f).toInt()
        backdrop.addView(monoHalo(host, paper, card), FrameLayout.LayoutParams(cardW, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        return backdrop
    }

    private fun renderCaptureState() {
        val code = capturedKeyCode
        val ready = code != null
        if (ready) {
            captureBanner.text = "KEY $code"
            captureBanner.setTextColor(paper)
            captureBanner.background = monoBorder(paper, ink, filled = true)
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
        val knownTokens = choices.map { it.second }.toSet()
        var i = 0
        while (i < choices.size) {
            val row = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(6)
                }
            }
            val (l1, t1) = choices[i]
            val active1 = ready && isActionSelected(t1, activeToken, knownTokens)
            row.addView(actionButton(l1, t1, ready, active1))
            if (i + 1 < choices.size) {
                val (l2, t2) = choices[i + 1]
                val active2 = ready && isActionSelected(t2, activeToken, knownTokens)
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
            val removeBtn = monoBtn(host, "移除此按鍵", paper, ink) {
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

    private fun isActionSelected(token: String, activeToken: String?, knownTokens: Set<String>): Boolean {
        if (activeToken == null) return false
        if (token == "__pick_app__") return activeToken.startsWith("app:") && activeToken !in knownTokens
        return token == activeToken
    }

    private fun actionButton(label: String, token: String, ready: Boolean, active: Boolean): Button =
        Button(host).apply {
            text = label
            setTextColor(when {
                !ready -> dimStroke
                active -> paper
                else -> ink
            })
            textSize = 15f
            typeface = if (active) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            isAllCaps = false
            isEnabled = ready
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                setColor(if (active && ready) ink else paper)
                setStroke(2, if (ready) ink else dimStroke)
            }
            setPadding(dp(14), dp(12), dp(12), dp(12))
            minHeight = 0
            minimumHeight = 0
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                val code = capturedKeyCode ?: return@setOnClickListener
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
            }
        }

    private fun dp(v: Int): Int = dpPx(host, v)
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
        applyImmersiveFullScreen(window)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyImmersiveFullScreen(window)
    }

    private fun buildBackdrop(): FrameLayout {
        val backdrop = FrameLayout(host).apply { setOnClickListener { dismiss() } }
        val root = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            background = monoBorder(paper, ink, false, strokePx = 3)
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
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        header.addView(monoBtn(host, "✕", paper, ink) { dismiss() }.apply {
            setPadding(dp(12), dp(6), dp(12), dp(6))
        })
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

        val addBtn = monoBtn(host, "+ 新增設定檔", paper, ink) { promptAddPreset() }.apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(10)
            }
        }
        root.addView(addBtn)

        val cardW = (host.resources.displayMetrics.widthPixels * 0.92f).toInt()
        backdrop.addView(monoHalo(host, paper, root), FrameLayout.LayoutParams(cardW, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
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
        val minusBtn = monoBtn(host, "−", paper, ink) {
            val next = (bar.progress - 1).coerceIn(0, 24)
            bar.progress = next
            valueTv.text = "$next / 24"
            onValue(next)
        }.apply { setPadding(dp(12), dp(7), dp(12), dp(7)) }
        val plusBtn = monoBtn(host, "+", paper, ink) {
            val next = (bar.progress + 1).coerceIn(0, 24)
            bar.progress = next
            valueTv.text = "$next / 24"
            onValue(next)
        }.apply { setPadding(dp(12), dp(7), dp(12), dp(7)) }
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
                background = monoBorder(paper, ink, isActive)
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
            row.addView(monoBtn(host, "調整", paper, ink) { showPresetMenu(idx, preset) }.apply {
                textSize = 13f
                setPadding(dp(12), dp(7), dp(12), dp(7))
            })
            presetContainer.addView(row)
        }
    }

    private fun showPresetMenu(idx: Int, preset: FrontlightPreset) {
        val list = host.currentConfig().frontlightPresets
        val items = mutableListOf("覆寫為 $curBrightness / $curWarmth", "重新命名")
        if (list.size > 1) items += "刪除"

        showMonoMenu(host, night, preset.name, items) { which ->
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
    }

    private fun promptRenamePreset(idx: Int, preset: FrontlightPreset) {
        showMonoInput(host, night, "設定檔名稱", initial = preset.name, confirmLabel = "儲存") { raw ->
            val name = raw.trim()
            if (name.isNotEmpty()) {
                val updated = host.currentConfig().frontlightPresets.toMutableList()
                updated[idx] = preset.copy(name = name)
                host.saveFrontlightPresets(updated, host.currentConfig().frontlightStep)
                refreshPresets()
                onChanged()
            }
        }
    }

    private fun promptAddPreset() {
        showMonoInput(host, night, "新增設定檔（$curBrightness / $curWarmth）", hint = "名稱", confirmLabel = "新增") { raw ->
            val name = raw.trim().ifEmpty { "自訂" }
            val updated = host.currentConfig().frontlightPresets + FrontlightPreset(name, curBrightness, curWarmth)
            host.saveFrontlightPresets(updated, updated.lastIndex)
            refreshPresets()
            onChanged()
        }
    }

    private fun dp(v: Int): Int = dpPx(host, v)
}
