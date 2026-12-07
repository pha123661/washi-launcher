package io.github.pha123661.washi

import android.graphics.Rect

enum class SlotTier { HERO, WIDE_HERO, WIDE, MEDIUM, COMPACT }

data class CellSpec(
    val x0: Float,
    val y0: Float,
    val x1: Float,
    val y1: Float,
    val tier: SlotTier
)

object LayoutSpec {
    private val templates: Map<Int, List<CellSpec>> = mapOf(
        // 3C: Three horizontal editorial bands
        3 to listOf(
            CellSpec(0.00f, 0.00f, 1.00f, 0.42f, SlotTier.WIDE_HERO),
            CellSpec(0.00f, 0.42f, 1.00f, 0.71f, SlotTier.WIDE),
            CellSpec(0.00f, 0.71f, 1.00f, 1.00f, SlotTier.WIDE)
        ),
        // 4A: Broadsheet feature + right 2-stack + bottom wide
        4 to listOf(
            CellSpec(0.00f, 0.00f, 0.58f, 0.66f, SlotTier.HERO),
            CellSpec(0.58f, 0.00f, 1.00f, 0.33f, SlotTier.COMPACT),
            CellSpec(0.58f, 0.33f, 1.00f, 0.66f, SlotTier.COMPACT),
            CellSpec(0.00f, 0.66f, 1.00f, 1.00f, SlotTier.WIDE)
        ),
        // 5A: Broadsheet 3+2
        5 to listOf(
            CellSpec(0.00f, 0.00f, 0.58f, 0.64f, SlotTier.HERO),
            CellSpec(0.58f, 0.00f, 1.00f, 0.32f, SlotTier.COMPACT),
            CellSpec(0.58f, 0.32f, 1.00f, 0.64f, SlotTier.COMPACT),
            CellSpec(0.00f, 0.64f, 0.50f, 1.00f, SlotTier.MEDIUM),
            CellSpec(0.50f, 0.64f, 1.00f, 1.00f, SlotTier.MEDIUM)
        ),
        // 6C: Broadsheet hero + right 3-stack + bottom 2-col (no narrow 1/3 squeeze)
        6 to listOf(
            CellSpec(0.00f, 0.00f, 0.56f, 0.64f, SlotTier.HERO),
            CellSpec(0.56f, 0.00f, 1.00f, 0.213f, SlotTier.COMPACT),
            CellSpec(0.56f, 0.213f, 1.00f, 0.426f, SlotTier.COMPACT),
            CellSpec(0.56f, 0.426f, 1.00f, 0.64f, SlotTier.COMPACT),
            CellSpec(0.00f, 0.64f, 0.50f, 1.00f, SlotTier.MEDIUM),
            CellSpec(0.50f, 0.64f, 1.00f, 1.00f, SlotTier.MEDIUM)
        ),
        // 7A: Broadsheet 3+2+2 (short-wide cells auto-orient horizontally)
        7 to listOf(
            CellSpec(0.00f, 0.00f, 0.55f, 0.42f, SlotTier.HERO),
            CellSpec(0.55f, 0.00f, 1.00f, 0.21f, SlotTier.COMPACT),
            CellSpec(0.55f, 0.21f, 1.00f, 0.42f, SlotTier.COMPACT),
            CellSpec(0.00f, 0.42f, 0.50f, 0.71f, SlotTier.MEDIUM),
            CellSpec(0.50f, 0.42f, 1.00f, 0.71f, SlotTier.MEDIUM),
            CellSpec(0.00f, 0.71f, 0.50f, 1.00f, SlotTier.MEDIUM),
            CellSpec(0.50f, 0.71f, 1.00f, 1.00f, SlotTier.MEDIUM)
        )
    )

    fun resolveRects(pinnedCount: Int, bounds: Rect): List<Pair<Rect, SlotTier>> {
        val visualCount = pinnedCount.coerceIn(YaelConfig.MIN_VISUAL_SLOTS, YaelConfig.MAX_PINNED)
        val specs = templates.getValue(visualCount)
        val w = bounds.width()
        val h = bounds.height()
        return specs.map { c ->
            val r = Rect(
                bounds.left + Math.round(c.x0 * w),
                bounds.top + Math.round(c.y0 * h),
                bounds.left + Math.round(c.x1 * w),
                bounds.top + Math.round(c.y1 * h)
            )
            r to c.tier
        }
    }
}
