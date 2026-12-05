package moe.antimony.hoshi.ui

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Test

class ReorderableListGeometryTest {
    @Test
    fun draggedCenterPastNextRowTargetsNextDictionary() {
        val target = ReorderableListGeometry.targetIndex(
            startIndex = 0,
            draggedCenter = Offset(0f, 150f),
            visibleItems = listOf(
                ReorderableListGeometry.ItemCenter(0, Offset(0f, 50f)),
                ReorderableListGeometry.ItemCenter(1, Offset(0f, 150f)),
            ),
        )

        assertEquals(1, target)
    }

    @Test
    fun draggedCenterBeforePreviousRowTargetsPreviousDictionary() {
        val target = ReorderableListGeometry.targetIndex(
            startIndex = 1,
            draggedCenter = Offset(0f, 50f),
            visibleItems = listOf(
                ReorderableListGeometry.ItemCenter(0, Offset(0f, 50f)),
                ReorderableListGeometry.ItemCenter(1, Offset(0f, 150f)),
            ),
        )

        assertEquals(0, target)
    }

    @Test
    fun missingVisibleRowsKeepOriginalIndex() {
        val target = ReorderableListGeometry.targetIndex(
            startIndex = 1,
            draggedCenter = Offset(0f, 500f),
            visibleItems = emptyList(),
        )

        assertEquals(1, target)
    }

    @Test
    fun draggedCenterAboveVisibleRowsTargetsFirstVisibleDictionary() {
        val target = ReorderableListGeometry.targetIndex(
            startIndex = 2,
            draggedCenter = Offset(0f, -200f),
            visibleItems = listOf(
                ReorderableListGeometry.ItemCenter(1, Offset(0f, 150f)),
                ReorderableListGeometry.ItemCenter(2, Offset(0f, 250f)),
            ),
        )

        assertEquals(1, target)
    }

    @Test
    fun draggedCenterBelowVisibleRowsTargetsLastVisibleDictionary() {
        val target = ReorderableListGeometry.targetIndex(
            startIndex = 0,
            draggedCenter = Offset(0f, 700f),
            visibleItems = listOf(
                ReorderableListGeometry.ItemCenter(0, Offset(0f, 50f)),
                ReorderableListGeometry.ItemCenter(1, Offset(0f, 150f)),
            ),
        )

        assertEquals(1, target)
    }

    @Test
    fun gridTargetUsesHorizontalAndVerticalDistance() {
        val items = listOf(
            ReorderableListGeometry.ItemCenter(0, Offset(50f, 50f)),
            ReorderableListGeometry.ItemCenter(1, Offset(150f, 50f)),
            ReorderableListGeometry.ItemCenter(2, Offset(50f, 160f)),
            ReorderableListGeometry.ItemCenter(3, Offset(150f, 160f)),
        )

        assertEquals(1, ReorderableListGeometry.targetIndex(0, Offset(135f, 50f), items))
        assertEquals(2, ReorderableListGeometry.targetIndex(0, Offset(75f, 125f), items))
        assertEquals(3, ReorderableListGeometry.targetIndex(0, Offset(135f, 125f), items))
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
