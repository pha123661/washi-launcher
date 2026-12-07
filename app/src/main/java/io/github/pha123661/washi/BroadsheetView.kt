package io.github.pha123661.washi

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class RenderSlot(
    val index: Int,
    val slot: PinnedSlot?,
    val title: String,
    val icon: Bitmap?
) {
    val isCalendarWidget: Boolean get() = slot?.component == WIDGET_CALENDAR

    companion object {
        const val WIDGET_CALENDAR = "widget:calendar"
    }
}

data class MastheadState(
    val timeText: String = "0:00",
    val dateText: String = "DEC 7",
    val batteryPct: Int = 100,
    val charging: Boolean = false,
    val showBattery: Boolean = true,
    val wifiOn: Boolean = false,
    val frontlightOn: Boolean = false
)

data class ColophonButton(
    val id: UtilityId?,
    val label: String,
    val isTools: Boolean = false
)

class BroadsheetView(
    context: Context,
    private val onSlotTap: (Int) -> Unit,
    private val onSlotLongPress: (Int) -> Unit,
    private val onSlotSwap: (Int, Int) -> Unit,
    private val onUtilityTap: (Int, UtilityId) -> Unit,
    private val onUtilityLongPress: (Int, UtilityId) -> Unit,
    private val onToolsTap: () -> Unit,
    private val onToolsLongPress: () -> Unit
) : View(context) {

    private var nightMode = false
    private var flashBlack = false
    private var masthead = MastheadState()
    private var slots: List<RenderSlot> = emptyList()
    private var colophon: List<ColophonButton> = emptyList()

    private var mastheadRect = Rect()
    private var gridRect = Rect()
    private var colophonRect = Rect()
    private var colophonFrameRect = Rect()
    private var cellRects: List<Pair<Rect, SlotTier>> = emptyList()
    private var colophonRects: List<Rect> = emptyList()

    private var pressedSlotIdx: Int = -1
    private var dragSourceIdx: Int = -1
    private var dragTargetIdx: Int = -1
    private var pressedColophonIdx: Int = -1
    private var longPressFired = false
    private var touchDownX = 0f
    private var touchDownY = 0f
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val longPressTimeout = ViewConfiguration.getLongPressTimeout().toLong()

    private val longPressRunnable = Runnable {
        if (pressedSlotIdx >= 0) {
            longPressFired = true
            val idx = pressedSlotIdx
            val item = slots.getOrNull(idx)
            if (item?.slot != null) {
                // Enter drag-or-release-for-menu state with unmistakable 1-bit double-frame feedback.
                dragSourceIdx = idx
                dragTargetIdx = idx
                pressedSlotIdx = -1
                invalidate()
            } else {
                pressedSlotIdx = -1
                invalidate()
                onSlotLongPress(idx)
            }
            return@Runnable
        }
        if (pressedColophonIdx >= 0) {
            longPressFired = true
            val idx = pressedColophonIdx
            val btn = colophon.getOrNull(idx)
            pressedColophonIdx = -1
            invalidate()
            if (btn != null) {
                if (btn.isTools) onToolsLongPress()
                else if (btn.id != null) onUtilityLongPress(idx, btn.id)
            }
        }
    }

    private val lightSans = Typeface.create("sans-serif-light", Typeface.NORMAL)
    private val boldSans = Typeface.create("sans-serif", Typeface.BOLD)
    private val mediumSans = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val regularSans = Typeface.create("sans-serif", Typeface.NORMAL)
    private val monoSans = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)

    private val fillPaint = Paint().apply { style = Paint.Style.FILL; isAntiAlias = false }
    private val smoothFillPaint = Paint().apply { style = Paint.Style.FILL; isAntiAlias = true }
    private val rulePaint = Paint().apply { style = Paint.Style.STROKE; isAntiAlias = false }
    private val vectorPaint = Paint().apply {
        style = Paint.Style.STROKE
        isAntiAlias = true
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val textPaint = Paint().apply { isAntiAlias = true; isSubpixelText = false }
    private val iconPaint = Paint().apply { isFilterBitmap = true }

    private fun paperColor(): Int = if (nightMode) Color.BLACK else Color.WHITE
    private fun inkColor(): Int = if (nightMode) Color.WHITE else Color.BLACK

    fun updateState(
        nightMode: Boolean,
        masthead: MastheadState,
        slots: List<RenderSlot>,
        colophon: List<ColophonButton>
    ) {
        this.nightMode = nightMode
        this.masthead = masthead
        this.slots = slots
        this.colophon = colophon
        recomputeGeometry(width, height)
        invalidate()
    }

    fun updateMasthead(masthead: MastheadState) {
        this.masthead = masthead
        invalidate()
    }

    fun clearPress() {
        if (pressedSlotIdx != -1 || pressedColophonIdx != -1 || dragSourceIdx != -1 || dragTargetIdx != -1) {
            pressedSlotIdx = -1
            pressedColophonIdx = -1
            dragSourceIdx = -1
            dragTargetIdx = -1
            invalidate()
        }
    }

    fun flashSoftwareRefresh() {
        flashBlack = true
        invalidate()
        postDelayed({
            flashBlack = false
            invalidate()
        }, 180)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        recomputeGeometry(w, h)
    }

    private fun recomputeGeometry(w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        val marginX = Math.round(w * 0.044f)
        val marginTop = Math.round(h * 0.032f)
        val marginBottom = Math.round(h * 0.028f)
        val innerLeft = marginX
        val innerRight = w - marginX

        val mastheadH = Math.round(h * 0.078f)
        val colophonH = Math.round(h * 0.076f)
        val gapTop = Math.round(h * 0.018f)
        val gapBottom = Math.round(h * 0.018f)

        mastheadRect = Rect(innerLeft, marginTop, innerRight, marginTop + mastheadH)
        colophonRect = Rect(innerLeft, h - marginBottom - colophonH, innerRight, h - marginBottom)
        gridRect = Rect(innerLeft, mastheadRect.bottom + gapTop, innerRight, colophonRect.top - gapBottom)

        cellRects = LayoutSpec.resolveRects(slots.size, gridRect)

        val colW = colophonRect.width()
        val toolsW = Math.round(colW * 0.25f)
        val leftW = colW - toolsW
        val utilCount = (colophon.size - 1).coerceAtLeast(0)
        val toolsRect = Rect(colophonRect.left + leftW, colophonRect.top, colophonRect.right, colophonRect.bottom)
        if (utilCount == 0) {
            colophonRects = listOf(toolsRect)
            colophonFrameRect = toolsRect
        } else {
            val utilRects = List(utilCount) { i ->
                val l = colophonRect.left + Math.round(leftW * i / utilCount.toFloat())
                val r = colophonRect.left + Math.round(leftW * (i + 1) / utilCount.toFloat())
                Rect(l, colophonRect.top, r, colophonRect.bottom)
            }
            colophonRects = utilRects + toolsRect
            colophonFrameRect = colophonRect
        }
    }

    override fun onDraw(canvas: Canvas) {
        val paper = paperColor()
        val ink = inkColor()
        if (flashBlack) {
            canvas.drawColor(ink)
            return
        }
        canvas.drawColor(paper)
        drawMasthead(canvas, ink)
        drawEditorialGrid(canvas, paper, ink)
        drawColophon(canvas, paper, ink)
    }

    private fun drawMasthead(canvas: Canvas, ink: Int) {
        val r = mastheadRect
        if (r.isEmpty) return

        // D + 5: Print Masthead with crisp light clock on left, pure typographic date + battery on right, hairline rule below
        val ruleY = (r.bottom - 2).toFloat()
        val contentCenterY = (r.top + ruleY - 12f) / 2f

        textPaint.color = ink
        textPaint.typeface = lightSans
        textPaint.fontFeatureSettings = "tnum"
        textPaint.letterSpacing = -0.025f
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.textSize = r.height() * 0.56f
        val fmClock = textPaint.fontMetrics
        val clockBaseline = contentCenterY - (fmClock.ascent + fmClock.descent) / 2f
        canvas.drawText(masthead.timeText, r.left.toFloat(), clockBaseline, textPaint)
        textPaint.letterSpacing = 0f

        val showDate = slots.none { it.isCalendarWidget }
        var cursorRight = r.right.toFloat()
        if (masthead.showBattery) {
            val pctStr = "${masthead.batteryPct.coerceIn(0, 100)}%"
            textPaint.typeface = monoSans
            textPaint.fontFeatureSettings = "tnum"
            textPaint.textAlign = Paint.Align.RIGHT
            textPaint.textSize = r.height() * 0.235f
            val fmBat = textPaint.fontMetrics
            val batBase = contentCenterY - (fmBat.ascent + fmBat.descent) / 2f
            canvas.drawText(pctStr, cursorRight, batBase, textPaint)
            cursorRight -= textPaint.measureText(pctStr)

            if (masthead.charging) {
                val bx = cursorRight - 11f
                val by = contentCenterY
                val h2 = r.height() * 0.105f
                val bolt = Path().apply {
                    moveTo(bx + 2.5f, by - h2)
                    lineTo(bx - 6.5f, by + 1.5f)
                    lineTo(bx - 0.5f, by + 1.5f)
                    lineTo(bx - 2.5f, by + h2)
                    lineTo(bx + 6.5f, by - 1.5f)
                    lineTo(bx + 0.5f, by - 1.5f)
                    close()
                }
                smoothFillPaint.color = ink
                canvas.drawPath(bolt, smoothFillPaint)
                cursorRight -= 24f
            }

            if (showDate) {
                val sep = "  ·  "
                textPaint.typeface = regularSans
                textPaint.textAlign = Paint.Align.RIGHT
                textPaint.textSize = r.height() * 0.22f
                val fmSep = textPaint.fontMetrics
                canvas.drawText(sep, cursorRight, contentCenterY - (fmSep.ascent + fmSep.descent) / 2f, textPaint)
                cursorRight -= textPaint.measureText(sep)
            }
        }

        if (showDate) {
            textPaint.typeface = mediumSans
            textPaint.fontFeatureSettings = "tnum"
            textPaint.letterSpacing = 0.04f
            textPaint.textAlign = Paint.Align.RIGHT
            textPaint.textSize = r.height() * 0.225f
            val fmDate = textPaint.fontMetrics
            canvas.drawText(masthead.dateText, cursorRight, contentCenterY - (fmDate.ascent + fmDate.descent) / 2f, textPaint)
            textPaint.letterSpacing = 0f
        }

        // 2px crisp integer-snapped hairline rule beneath the print masthead
        rulePaint.color = ink
        rulePaint.strokeWidth = 2f
        canvas.drawLine(r.left.toFloat(), ruleY, r.right.toFloat(), ruleY, rulePaint)
    }

    private fun drawEditorialGrid(canvas: Canvas, paper: Int, ink: Int) {
        if (gridRect.isEmpty) return

        for (i in cellRects.indices) {
            val (rect, tier) = cellRects[i]
            val item = slots.getOrNull(i)
            val isDragSrc = (i == dragSourceIdx)
            val isDragDropTarget = (dragSourceIdx >= 0 && i == dragTargetIdx && i != dragSourceIdx)
            val inverted = (i == pressedSlotIdx) || isDragDropTarget
            val cellBg = if (inverted) ink else paper
            val cellFg = if (inverted) paper else ink

            fillPaint.color = cellBg
            canvas.drawRect(rect, fillPaint)

            when {
                item == null || item.slot == null -> drawFillerCell(canvas, rect, cellFg)
                item.isCalendarWidget -> drawCalendarWidgetCell(canvas, rect, cellBg, cellFg)
                else -> drawAppCell(canvas, rect, tier, item, cellFg)
            }

            if (isDragSrc) {
                rulePaint.color = ink
                rulePaint.strokeWidth = 8f
                canvas.drawRect(rect.left + 8f, rect.top + 8f, rect.right - 8f, rect.bottom - 8f, rulePaint)
            }
        }

        // Single-pass 2px interior dividers (never doubled) + crisp 4px outer frame
        fillPaint.color = ink
        for ((rect, _) in cellRects) {
            if (rect.right < gridRect.right) {
                canvas.drawRect((rect.right - 1).toFloat(), rect.top.toFloat(), (rect.right + 1).toFloat(), rect.bottom.toFloat(), fillPaint)
            }
            if (rect.bottom < gridRect.bottom) {
                canvas.drawRect(rect.left.toFloat(), (rect.bottom - 1).toFloat(), rect.right.toFloat(), (rect.bottom + 1).toFloat(), fillPaint)
            }
        }

        rulePaint.color = ink
        rulePaint.strokeWidth = 4f
        canvas.drawRect(
            gridRect.left + 2f,
            gridRect.top + 2f,
            gridRect.right - 2f,
            gridRect.bottom - 2f,
            rulePaint
        )
    }

    private fun drawCalendarWidgetCell(
        canvas: Canvas,
        rect: Rect,
        bg: Int,
        fg: Int
    ) {
        val padX = Math.round(rect.width() * 0.075f).coerceIn(26, 48)
        val padY = Math.round(rect.height() * 0.08f).coerceIn(22, 42)
        val cal = Calendar.getInstance()
        val today = cal.get(Calendar.DAY_OF_MONTH)
        val monthYear = SimpleDateFormat("MMM yyyy", Locale.US).format(cal.time).uppercase(Locale.US)
        val weekday = SimpleDateFormat("EEEE", Locale.US).format(cal.time).uppercase(Locale.US)
        val weekLabels = arrayOf("S", "M", "T", "W", "T", "F", "S")

        val isHorizontal = rect.width() > rect.height() * 1.35f
        if (isHorizontal) {
            // Left: bold day number + weekday/month; Right: clean 7-day current week strip
            val leftX = (rect.left + padX).toFloat()
            textPaint.color = fg
            textPaint.typeface = boldSans
            textPaint.fontFeatureSettings = "tnum"
            textPaint.textAlign = Paint.Align.LEFT
            textPaint.textSize = (rect.height() * 0.44f).coerceIn(56f, 112f)
            val fmDay = textPaint.fontMetrics
            val dayStr = today.toString()
            val dayBaseline = rect.centerY() - (fmDay.ascent + fmDay.descent) / 2f
            canvas.drawText(dayStr, leftX, dayBaseline, textPaint)
            val dayW = textPaint.measureText(dayStr)

            val metaLeft = leftX + dayW + padX * 0.65f
            textPaint.typeface = mediumSans
            textPaint.textSize = (rect.height() * 0.13f).coerceIn(22f, 34f)
            val fmSub = textPaint.fontMetrics
            canvas.drawText(monthYear, metaLeft, rect.centerY() - (fmSub.ascent + fmSub.descent) / 2f, textPaint)

            // Current week Sun..Sat strip on right half
            val stripLeft = rect.left + rect.width() * 0.50f
            val stripRight = (rect.right - padX).toFloat()
            val colW = (stripRight - stripLeft) / 7f
            val sunday = (cal.clone() as Calendar).apply {
                add(Calendar.DAY_OF_MONTH, -(get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY))
            }
            val hdrY = rect.centerY() - 22f
            val numY = rect.centerY() + 34f
            for (c in 0 until 7) {
                val cx = stripLeft + colW * (c + 0.5f)
                val dNum = sunday.get(Calendar.DAY_OF_MONTH)
                val isToday = dNum == today && sunday.get(Calendar.MONTH) == cal.get(Calendar.MONTH)
                textPaint.typeface = regularSans
                textPaint.textAlign = Paint.Align.CENTER
                textPaint.textSize = 21f
                textPaint.color = fg
                canvas.drawText(weekLabels[c], cx, hdrY, textPaint)

                if (isToday) {
                    val rPill = minOf(colW * 0.42f, 26f)
                    smoothFillPaint.color = fg
                    canvas.drawCircle(cx, numY - 9f, rPill, smoothFillPaint)
                    textPaint.color = bg
                    textPaint.typeface = boldSans
                } else {
                    textPaint.color = fg
                    textPaint.typeface = mediumSans
                }
                textPaint.textSize = 25f
                canvas.drawText(dNum.toString(), cx, numY, textPaint)
                sunday.add(Calendar.DAY_OF_MONTH, 1)
            }
            return
        }

        // Compact vertical cell: Braun tear-off day card (avoids cramped 7x6 calendar grid)
        if (rect.height() < 430 || rect.width() < 430) {
            val leftX = (rect.left + padX).toFloat()
            textPaint.color = fg
            textPaint.typeface = mediumSans
            textPaint.textAlign = Paint.Align.LEFT
            textPaint.textSize = (rect.width() * 0.062f).coerceIn(22f, 30f)
            val fmTop = textPaint.fontMetrics
            canvas.drawText(monthYear, leftX, rect.top + padY - fmTop.ascent, textPaint)

            textPaint.typeface = boldSans
            textPaint.fontFeatureSettings = "tnum"
            textPaint.textSize = (minOf(rect.width(), rect.height()) * 0.38f).coerceIn(72f, 136f)
            val fmBig = textPaint.fontMetrics
            val cy = rect.centerY() - (fmBig.ascent + fmBig.descent) / 2f + 4f
            canvas.drawText(today.toString(), leftX, cy, textPaint)

            textPaint.typeface = regularSans
            textPaint.textSize = (rect.width() * 0.056f).coerceIn(20f, 28f)
            canvas.drawText(weekday, leftX, (rect.bottom - padY).toFloat(), textPaint)
            return
        }

        // Vertical cell (HERO / MEDIUM): Month header + minimal 7-col calendar grid (no redundant weekday label)
        val innerL = (rect.left + padX).toFloat()
        val innerR = (rect.right - padX).toFloat()
        val innerW = innerR - innerL

        textPaint.color = fg
        textPaint.typeface = boldSans
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.textSize = (rect.width() * 0.068f).coerceIn(26f, 44f)
        val fmH = textPaint.fontMetrics
        val headerY = rect.top + padY - fmH.ascent
        canvas.drawText(monthYear, innerL, headerY, textPaint)

        val ruleY = headerY + fmH.descent + 16f
        rulePaint.color = fg
        rulePaint.strokeWidth = 2f
        canvas.drawLine(innerL, ruleY, innerR, ruleY, rulePaint)

        val firstOfMonth = (cal.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, 1) }
        val leadBlanks = firstOfMonth.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY
        val daysInMonth = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val rows = ((leadBlanks + daysInMonth + 6) / 7).coerceAtLeast(5)

        val gridTop = ruleY + 18f
        val gridBottom = (rect.bottom - padY).toFloat()
        val totalRows = rows + 1 // weekday header + date rows
        val rowH = (gridBottom - gridTop) / totalRows
        val colW = innerW / 7f

        textPaint.textAlign = Paint.Align.CENTER
        textPaint.typeface = boldSans
        textPaint.textSize = (minOf(colW, rowH) * 0.36f).coerceIn(17f, 26f)
        textPaint.color = fg
        val dowCenterY = gridTop + rowH * 0.5f
        val fmDow = textPaint.fontMetrics
        val dowBase = dowCenterY - (fmDow.ascent + fmDow.descent) / 2f
        for (c in 0 until 7) {
            canvas.drawText(weekLabels[c], innerL + colW * (c + 0.5f), dowBase, textPaint)
        }

        val numSize = (minOf(colW, rowH) * 0.42f).coerceIn(19f, 32f)
        for (d in 1..daysInMonth) {
            val idx = leadBlanks + (d - 1)
            val rIdx = idx / 7
            val cIdx = idx % 7
            val cx = innerL + colW * (cIdx + 0.5f)
            val cy = gridTop + rowH * (rIdx + 1.5f)
            val isToday = (d == today)
            if (isToday) {
                val rad = minOf(colW, rowH) * 0.40f
                smoothFillPaint.color = fg
                canvas.drawCircle(cx, cy, rad, smoothFillPaint)
                textPaint.color = bg
                textPaint.typeface = boldSans
            } else {
                textPaint.color = fg
                textPaint.typeface = regularSans
            }
            textPaint.fontFeatureSettings = "tnum"
            textPaint.textSize = numSize
            val fmN = textPaint.fontMetrics
            canvas.drawText(d.toString(), cx, cy - (fmN.ascent + fmN.descent) / 2f, textPaint)
        }
    }

    private fun drawAppCell(
        canvas: Canvas,
        rect: Rect,
        tier: SlotTier,
        item: RenderSlot,
        fg: Int
    ) {
        val padX = Math.round(rect.width() * 0.085f).coerceIn(24, 52)
        val padY = Math.round(rect.height() * 0.085f).coerceIn(20, 48)

        val isHorizontal = rect.width() > rect.height() * 1.35f
        if (isHorizontal) {
            val iconSize = Math.round(rect.height() * 0.42f).coerceIn(58, 132)
            val iconLeft = rect.left + padX
            val iconTop = rect.centerY() - iconSize / 2
            drawIconOrMonogram(canvas, Rect(iconLeft, iconTop, iconLeft + iconSize, iconTop + iconSize), item, fg)

            val textLeft = iconLeft + iconSize + Math.round(padX * 0.65f)
            val availW = (rect.right - padX - textLeft).coerceAtLeast(80)
            val maxTitlePx = when {
                tier == SlotTier.WIDE_HERO -> 58f
                rect.height() < 300 -> 40f
                else -> 48f
            }
            textPaint.color = fg
            textPaint.typeface = mediumSans
            textPaint.textAlign = Paint.Align.LEFT
            textPaint.textSize = fitTextSize(textPaint, item.title, maxTitlePx, 28f, availW.toFloat())
            val fm = textPaint.fontMetrics
            val titleY = rect.centerY() - (fm.ascent + fm.descent) / 2f
            canvas.drawText(ellipsize(textPaint, item.title, availW.toFloat()), textLeft.toFloat(), titleY, textPaint)
            return
        }

        val iconFrac = when (tier) {
            SlotTier.HERO -> 0.25f
            SlotTier.MEDIUM -> 0.30f
            else -> 0.30f
        }
        val iconSize = Math.round(minOf(rect.width(), rect.height()) * iconFrac).coerceIn(64, 156)
        val iconLeft = rect.left + padX
        val iconTop = rect.top + padY
        drawIconOrMonogram(canvas, Rect(iconLeft, iconTop, iconLeft + iconSize, iconTop + iconSize), item, fg)

        val availW = (rect.width() - padX * 2).coerceAtLeast(60).toFloat()
        val maxTitlePx = when (tier) {
            SlotTier.HERO -> 62f
            SlotTier.MEDIUM -> 46f
            else -> 42f
        }
        textPaint.color = fg
        textPaint.typeface = mediumSans
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.textSize = fitTextSize(textPaint, item.title, maxTitlePx, 26f, availW)
        val titleBaseline = (rect.bottom - padY).toFloat()
        canvas.drawText(ellipsize(textPaint, item.title, availW), (rect.left + padX).toFloat(), titleBaseline, textPaint)
    }

    private fun drawIconOrMonogram(canvas: Canvas, box: Rect, item: RenderSlot, fg: Int) {
        val bmp = item.icon
        if (bmp != null) {
            iconPaint.colorFilter = PorterDuffColorFilter(fg, PorterDuff.Mode.SRC_IN)
            canvas.drawBitmap(bmp, null, box, iconPaint)
            return
        }
        vectorPaint.color = fg
        vectorPaint.strokeWidth = 3f
        canvas.drawRoundRect(RectF(box), 12f, 12f, vectorPaint)
        val mark = item.title.trim().take(1).uppercase(Locale.getDefault()).ifEmpty { "?" }
        textPaint.color = fg
        textPaint.typeface = Typeface.create(Typeface.SERIF, Typeface.NORMAL)
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = box.height() * 0.52f
        val fm = textPaint.fontMetrics
        val baseline = box.centerY() - (fm.ascent + fm.descent) / 2f
        canvas.drawText(mark, box.centerX().toFloat(), baseline, textPaint)
    }

    private fun drawFillerCell(canvas: Canvas, rect: Rect, fg: Int) {
        val cx = rect.centerX().toFloat()
        val cy = rect.centerY().toFloat()
        val arm = minOf(rect.width(), rect.height()) * 0.07f
        vectorPaint.color = fg
        vectorPaint.strokeWidth = 2.8f
        canvas.drawLine(cx - arm, cy, cx + arm, cy, vectorPaint)
        canvas.drawLine(cx, cy - arm, cx, cy + arm, vectorPaint)
    }

    private fun drawColophon(canvas: Canvas, paper: Int, ink: Int) {
        if (colophonFrameRect.isEmpty) return

        for (i in colophonRects.indices) {
            val r = colophonRects[i]
            val btn = colophon.getOrNull(i) ?: continue
            val inverted = (i == pressedColophonIdx)
            val bg = if (inverted) ink else paper
            val fg = if (inverted) paper else ink

            fillPaint.color = bg
            canvas.drawRect(r, fillPaint)

            if (btn.isTools || (btn.id != null && btn.id != UtilityId.NONE)) {
                drawColophonItem(canvas, r, btn, fg)
            }

            if (i > 0) {
                fillPaint.color = ink
                canvas.drawRect((r.left - 1).toFloat(), r.top.toFloat(), (r.left + 1).toFloat(), r.bottom.toFloat(), fillPaint)
            }
        }

        rulePaint.color = ink
        rulePaint.strokeWidth = 3f
        canvas.drawRect(
            colophonFrameRect.left + 1.5f,
            colophonFrameRect.top + 1.5f,
            colophonFrameRect.right - 1.5f,
            colophonFrameRect.bottom - 1.5f,
            rulePaint
        )
    }

    private fun drawColophonItem(canvas: Canvas, r: Rect, btn: ColophonButton, fg: Int) {
        val iconSize = (r.height() * 0.28f).coerceIn(26f, 36f)
        val gap = 14f

        textPaint.color = fg
        textPaint.typeface = if (btn.isTools) mediumSans else regularSans
        textPaint.textAlign = Paint.Align.LEFT
        val maxTextW = (r.width() - iconSize - gap - 28f).coerceAtLeast(40f)
        textPaint.textSize = fitTextSize(textPaint, btn.label, 30f, 20f, maxTextW)
        val shownLabel = ellipsize(textPaint, btn.label, maxTextW)
        val textW = textPaint.measureText(shownLabel)
        val totalW = iconSize + gap + textW

        val startX = r.centerX() - totalW / 2f
        val cy = r.centerY().toFloat()
        val iconCx = startX + iconSize / 2f
        drawVectorUtilityIcon(canvas, btn, iconCx, cy, iconSize / 2f, fg)

        val fm = textPaint.fontMetrics
        val baseline = cy - (fm.ascent + fm.descent) / 2f
        canvas.drawText(shownLabel, startX + iconSize + gap, baseline, textPaint)
    }

    private fun drawVectorUtilityIcon(canvas: Canvas, btn: ColophonButton, cx: Float, cy: Float, rad: Float, fg: Int) {
        vectorPaint.color = fg
        vectorPaint.strokeWidth = 2.6f
        smoothFillPaint.color = fg

        if (btn.isTools) {
            val d = rad * 0.65f
            canvas.drawLine(cx - rad * 0.85f, cy - d, cx + rad * 0.85f, cy - d, vectorPaint)
            canvas.drawLine(cx - rad * 0.85f, cy, cx + rad * 0.85f, cy, vectorPaint)
            canvas.drawLine(cx - rad * 0.85f, cy + d, cx + rad * 0.85f, cy + d, vectorPaint)
            return
        }

        when (btn.id) {
            UtilityId.FULL_REFRESH -> {
                val rArc = rad * 0.80f
                val oval = RectF(cx - rArc, cy - rArc, cx + rArc, cy + rArc)
                canvas.drawArc(oval, 45f, 275f, false, vectorPaint)
                val ax = cx + rArc * 0.766f
                val ay = cy - rArc * 0.643f
                canvas.drawLine(ax, ay, ax - rad * 0.40f, ay - rad * 0.04f, vectorPaint)
                canvas.drawLine(ax, ay, ax - rad * 0.02f, ay - rad * 0.42f, vectorPaint)
            }
            UtilityId.FRONTLIGHT -> {
                val innerR = rad * 0.42f
                canvas.drawCircle(cx, cy, innerR, vectorPaint)
                if (masthead.frontlightOn) {
                    for (k in 0 until 8) {
                        val ang = Math.toRadians(k * 45.0)
                        val r1 = rad * 0.64f
                        val r2 = rad * 0.94f
                        canvas.drawLine(
                            cx + (Math.cos(ang) * r1).toFloat(),
                            cy + (Math.sin(ang) * r1).toFloat(),
                            cx + (Math.cos(ang) * r2).toFloat(),
                            cy + (Math.sin(ang) * r2).toFloat(),
                            vectorPaint
                        )
                    }
                } else {
                    canvas.drawLine(cx - rad * 0.72f, cy + rad * 0.72f, cx + rad * 0.72f, cy - rad * 0.72f, vectorPaint)
                }
            }
            UtilityId.WIFI -> {
                val base = cy + rad * 0.55f
                canvas.drawCircle(cx, base, 2.5f, smoothFillPaint)
                for (scale in floatArrayOf(0.55f, 0.95f)) {
                    val rr = rad * scale
                    val oval = RectF(cx - rr, base - rr, cx + rr, base + rr)
                    canvas.drawArc(oval, -135f, 90f, false, vectorPaint)
                }
                if (!masthead.wifiOn) {
                    canvas.drawLine(cx - rad * 0.75f, cy + rad * 0.65f, cx + rad * 0.75f, cy - rad * 0.65f, vectorPaint)
                }
            }
            UtilityId.SLEEP -> {
                val rArc = rad * 0.80f
                val oval = RectF(cx - rArc, cy - rArc, cx + rArc, cy + rArc)
                val startX = cx + rArc * 0.707f
                val startY = cy + rArc * 0.707f
                val moon = Path().apply {
                    arcTo(oval, 45f, 240f, true)
                    quadTo(cx - rad * 0.16f, cy + rad * 0.16f, startX, startY)
                    close()
                }
                canvas.drawPath(moon, vectorPaint)
            }
            UtilityId.POLARITY -> {
                val oval = RectF(cx - rad * 0.80f, cy - rad * 0.80f, cx + rad * 0.80f, cy + rad * 0.80f)
                canvas.drawOval(oval, vectorPaint)
                canvas.drawArc(oval, -90f, 180f, true, smoothFillPaint)
            }
            else -> Unit
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x.toInt()
        val y = event.y.toInt()
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                longPressFired = false
                touchDownX = event.x
                touchDownY = event.y
                pressedSlotIdx = cellRects.indexOfFirst { it.first.contains(x, y) }
                pressedColophonIdx = if (pressedSlotIdx < 0) colophonRects.indexOfFirst { it.contains(x, y) } else -1
                if (pressedSlotIdx >= 0 || pressedColophonIdx >= 0) {
                    postDelayed(longPressRunnable, longPressTimeout)
                    invalidate()
                    return true
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (dragSourceIdx >= 0) {
                    val hovered = cellRects.indexOfFirst { it.first.contains(x, y) }
                    val validTarget = if (hovered >= 0 && slots.getOrNull(hovered)?.slot != null) hovered else dragSourceIdx
                    if (validTarget != dragTargetIdx) {
                        dragTargetIdx = validTarget
                        invalidate()
                    }
                    return true
                }
                if (Math.hypot((event.x - touchDownX).toDouble(), (event.y - touchDownY).toDouble()) > touchSlop) {
                    removeCallbacks(longPressRunnable)
                    clearPress()
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(longPressRunnable)
                clearPress()
            }
            MotionEvent.ACTION_UP -> {
                removeCallbacks(longPressRunnable)
                if (dragSourceIdx >= 0) {
                    val src = dragSourceIdx
                    val dst = dragTargetIdx
                    dragSourceIdx = -1
                    dragTargetIdx = -1
                    longPressFired = false
                    invalidate()
                    if (dst >= 0 && dst != src) {
                        onSlotSwap(src, dst)
                    } else {
                        onSlotLongPress(src)
                    }
                    return true
                }
                if (longPressFired) {
                    longPressFired = false
                    return true
                }
                if (pressedSlotIdx >= 0) {
                    val idx = pressedSlotIdx
                    onSlotTap(idx)
                    return true
                }
                if (pressedColophonIdx >= 0) {
                    val idx = pressedColophonIdx
                    val btn = colophon.getOrNull(idx)
                    pressedColophonIdx = -1
                    invalidate()
                    if (btn != null) {
                        if (btn.isTools) onToolsTap()
                        else if (btn.id != null && btn.id != UtilityId.NONE) onUtilityTap(idx, btn.id)
                    }
                    return true
                }
            }
        }
        return super.onTouchEvent(event)
    }

    private fun fitTextSize(paint: Paint, text: String, maxPx: Float, minPx: Float, maxWidth: Float): Float {
        var size = maxPx
        paint.textSize = size
        while (size > minPx && paint.measureText(text) > maxWidth) {
            size -= 2f
            paint.textSize = size
        }
        return size
    }

    private fun ellipsize(paint: Paint, text: String, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 1 && paint.measureText(text.substring(0, end) + "…") > maxWidth) {
            end--
        }
        return text.substring(0, end) + "…"
    }

    companion object {
        fun formatTime(is24Hour: Boolean = true): String =
            SimpleDateFormat(if (is24Hour) "H:mm" else "h:mm", Locale.US).format(Date())
        fun formatDate(): String = SimpleDateFormat("MMM d", Locale.US).format(Date()).uppercase(Locale.US)
    }
}
