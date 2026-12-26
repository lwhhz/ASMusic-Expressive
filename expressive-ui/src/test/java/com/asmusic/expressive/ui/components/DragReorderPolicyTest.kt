package com.asmusic.expressive.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class DragReorderPolicyTest {
    private val order = listOf("a", "b", "c", "d")

    @Test
    fun moveKeyMovesDraggedItemToTargetSlot() {
        assertEquals(listOf("a", "c", "d", "b"), DragReorderPolicy.moveKey(order, "b", "d"))
        assertEquals(listOf("d", "a", "b", "c"), DragReorderPolicy.moveKey(order, "d", "a"))
    }

    @Test
    fun moveKeyKeepsOriginalOrderForSameOrMissingKeys() {
        assertSame(order, DragReorderPolicy.moveKey(order, "b", "b"))
        assertSame(order, DragReorderPolicy.moveKey(order, "missing", "a"))
        assertSame(order, DragReorderPolicy.moveKey(order, "a", "missing"))
        assertEquals(emptyList<String>(), DragReorderPolicy.moveKey(emptyList(), "a", "b"))
    }

    @Test
    fun targetKeyAtMatchesHalfOpenRowBounds() {
        val slots = listOf(TrackDragSlot("a", 0, 100), TrackDragSlot("b", 100, 200))

        assertEquals("a", DragReorderPolicy.targetKeyAt(slots, 0f))
        assertEquals("a", DragReorderPolicy.targetKeyAt(slots, 99.9f))
        assertEquals("b", DragReorderPolicy.targetKeyAt(slots, 100f))
        assertEquals("b", DragReorderPolicy.targetKeyAt(slots, 199f))
        assertNull(DragReorderPolicy.targetKeyAt(slots, 200f))
        assertNull(DragReorderPolicy.targetKeyAt(slots, -1f))
    }

    @Test
    fun targetKeyForDragFallsBackToNearestRowOutsideBoundsAndGaps() {
        val slots = listOf(TrackDragSlot("a", 0, 100), TrackDragSlot("b", 120, 220))

        assertEquals("a", DragReorderPolicy.targetKeyForDrag(slots, -40f))
        assertEquals("a", DragReorderPolicy.targetKeyForDrag(slots, 50f))
        assertEquals("a", DragReorderPolicy.targetKeyForDrag(slots, 105f))
        assertEquals("b", DragReorderPolicy.targetKeyForDrag(slots, 115f))
        assertEquals("b", DragReorderPolicy.targetKeyForDrag(slots, 400f))
        assertNull(DragReorderPolicy.targetKeyForDrag(emptyList(), 10f))
    }

    @Test
    fun autoScrollOnlyTriggersInTopAndBottomThirds() {
        val viewportTop = 0f
        val viewportBottom = 900f
        val maxStep = 30f

        assertEquals(0f, DragReorderPolicy.autoScrollSpeed(450f, viewportTop, viewportBottom, maxStep), 0.001f)
        assertEquals(0f, DragReorderPolicy.autoScrollSpeed(300f, viewportTop, viewportBottom, maxStep), 0.001f)
        assertEquals(0f, DragReorderPolicy.autoScrollSpeed(600f, viewportTop, viewportBottom, maxStep), 0.001f)
        assertTrue(DragReorderPolicy.autoScrollSpeed(150f, viewportTop, viewportBottom, maxStep) < 0f)
        assertTrue(DragReorderPolicy.autoScrollSpeed(750f, viewportTop, viewportBottom, maxStep) > 0f)
        // 进入触发区即有最小初速，向边缘线性加速；中点速度 = maxStep * (0.08 + 0.92 * 0.5) = 16.2。
        assertEquals(-16.2f, DragReorderPolicy.autoScrollSpeed(150f, viewportTop, viewportBottom, maxStep), 0.001f)
        assertEquals(16.2f, DragReorderPolicy.autoScrollSpeed(750f, viewportTop, viewportBottom, maxStep), 0.001f)
        assertEquals(-2.49f, DragReorderPolicy.autoScrollSpeed(299f, viewportTop, viewportBottom, maxStep), 0.01f)
        assertEquals(-maxStep, DragReorderPolicy.autoScrollSpeed(-60f, viewportTop, viewportBottom, maxStep), 0.001f)
        assertEquals(maxStep, DragReorderPolicy.autoScrollSpeed(1000f, viewportTop, viewportBottom, maxStep), 0.001f)
    }

    @Test
    fun shouldSwapToTargetRequiresCrossingMidpointWithHysteresis() {
        val rowHeight = 100f
        val deadband = rowHeight * 0.25f
        val ownCenter = 150f
        val nextCenter = 250f

        // 卡片中心刚过槽位中线但未越过滞回阈值（212.5）：不换位。
        assertTrue(!DragReorderPolicy.shouldSwapToTarget(155f, ownCenter, nextCenter, deadband))
        assertTrue(!DragReorderPolicy.shouldSwapToTarget(205f, ownCenter, nextCenter, deadband))
        // 越过阈值后才换位。
        assertTrue(DragReorderPolicy.shouldSwapToTarget(215f, ownCenter, nextCenter, deadband))
        // 换位后新当前槽位中心在 250；卡片位于 215 属于稳定区间，不会立即换回。
        assertTrue(!DragReorderPolicy.shouldSwapToTarget(215f, 250f, 150f, deadband))
        // 反向回拖超过对称阈值（187.5）才换回上一槽位。
        assertTrue(DragReorderPolicy.shouldSwapToTarget(180f, 250f, 150f, deadband))
    }
}
