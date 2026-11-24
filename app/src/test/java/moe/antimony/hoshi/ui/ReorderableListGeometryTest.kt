package moe.antimony.hoshi.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class ReorderableListGeometryTest {
    @Test
    fun draggedCenterPastNextRowTargetsNextDictionary() {
        val target = ReorderableListGeometry.targetIndex(
            startIndex = 0,
            draggedCenterY = 150f,
            visibleRows = listOf(
                ReorderableListGeometry.RowBounds(index = 0, top = 0f, bottom = 100f),
                ReorderableListGeometry.RowBounds(index = 1, top = 100f, bottom = 200f),
            ),
        )

        assertEquals(1, target)
    }

    @Test
    fun draggedCenterBeforePreviousRowTargetsPreviousDictionary() {
        val target = ReorderableListGeometry.targetIndex(
            startIndex = 1,
            draggedCenterY = 50f,
            visibleRows = listOf(
                ReorderableListGeometry.RowBounds(index = 0, top = 0f, bottom = 100f),
                ReorderableListGeometry.RowBounds(index = 1, top = 100f, bottom = 200f),
            ),
        )

        assertEquals(0, target)
    }

    @Test
    fun missingVisibleRowsKeepOriginalIndex() {
        val target = ReorderableListGeometry.targetIndex(
            startIndex = 1,
            draggedCenterY = 500f,
            visibleRows = emptyList(),
        )

        assertEquals(1, target)
    }

    @Test
    fun draggedCenterAboveVisibleRowsTargetsFirstVisibleDictionary() {
        val target = ReorderableListGeometry.targetIndex(
            startIndex = 2,
            draggedCenterY = -200f,
            visibleRows = listOf(
                ReorderableListGeometry.RowBounds(index = 1, top = 100f, bottom = 200f),
                ReorderableListGeometry.RowBounds(index = 2, top = 200f, bottom = 300f),
            ),
        )

        assertEquals(1, target)
    }

    @Test
    fun draggedCenterBelowVisibleRowsTargetsLastVisibleDictionary() {
        val target = ReorderableListGeometry.targetIndex(
            startIndex = 0,
            draggedCenterY = 700f,
            visibleRows = listOf(
                ReorderableListGeometry.RowBounds(index = 0, top = 0f, bottom = 100f),
                ReorderableListGeometry.RowBounds(index = 1, top = 100f, bottom = 200f),
            ),
        )

        assertEquals(1, target)
    }

    @Test
    fun previewOrderMovesDraggedItemDown() {
        val order = ReorderableListGeometry.previewOrder(
            items = listOf("a", "b", "c", "d"),
            fromIndex = 0,
            toIndex = 2,
        )

        assertEquals(listOf("b", "c", "a", "d"), order)
    }

    @Test
    fun previewOrderMovesDraggedItemUp() {
        val order = ReorderableListGeometry.previewOrder(
            items = listOf("a", "b", "c", "d"),
            fromIndex = 3,
            toIndex = 1,
        )

        assertEquals(listOf("a", "d", "b", "c"), order)
    }

    @Test
    fun previewOrderKeepsOriginalOrderForInvalidIndexes() {
        val order = ReorderableListGeometry.previewOrder(
            items = listOf("a", "b"),
            fromIndex = 5,
            toIndex = 1,
        )

        assertEquals(listOf("a", "b"), order)
    }

    @Test
    fun autoScrollDeltaIsNegativeNearTopEdge() {
        val delta = ReorderableListGeometry.autoScrollDelta(
            pointerY = 12f,
            viewportStart = 0f,
            viewportEnd = 600f,
            edgeThreshold = 64f,
            maxDelta = 24f,
        )

        assertEquals(-19.5f, delta, 0.001f)
    }

    @Test
    fun autoScrollDeltaIsPositiveNearBottomEdge() {
        val delta = ReorderableListGeometry.autoScrollDelta(
            pointerY = 580f,
            viewportStart = 0f,
            viewportEnd = 600f,
            edgeThreshold = 80f,
            maxDelta = 20f,
        )

        assertEquals(15f, delta, 0.001f)
    }

    @Test
    fun autoScrollDeltaIsZeroAwayFromEdges() {
        val delta = ReorderableListGeometry.autoScrollDelta(
            pointerY = 300f,
            viewportStart = 0f,
            viewportEnd = 600f,
            edgeThreshold = 80f,
            maxDelta = 20f,
        )

        assertEquals(0f, delta, 0.001f)
    }

    @Test
    fun autoScrollContinuesWhenFingerOvershootsViewport() {
        assertEquals(-20f, ReorderableListGeometry.autoScrollDelta(-50f, 0f, 600f, 80f, 20f), 0f)
        assertEquals(20f, ReorderableListGeometry.autoScrollDelta(650f, 0f, 600f, 80f, 20f), 0f)
    }
}
