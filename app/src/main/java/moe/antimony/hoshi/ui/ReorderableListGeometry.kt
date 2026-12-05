package moe.antimony.hoshi.ui

import androidx.compose.ui.geometry.Offset

internal object ReorderableListGeometry {
    data class ItemCenter(val index: Int, val position: Offset)

    fun targetIndex(
        startIndex: Int,
        draggedCenter: Offset,
        visibleItems: List<ItemCenter>,
    ): Int = visibleItems.minByOrNull { item ->
        (item.position - draggedCenter).getDistanceSquared()
    }?.index ?: startIndex

    fun <T> previewOrder(
        items: List<T>,
        fromIndex: Int,
        toIndex: Int,
    ): List<T> {
        if (items.isEmpty() || fromIndex !in items.indices || toIndex !in items.indices) {
            return items
        }
        if (fromIndex == toIndex) return items
        val reordered = items.toMutableList()
        val moved = reordered.removeAt(fromIndex)
        reordered.add(toIndex, moved)
        return reordered
    }

    fun autoScrollDelta(
        pointerY: Float,
        viewportStart: Float,
        viewportEnd: Float,
        edgeThreshold: Float,
        maxDelta: Float,
    ): Float {
        if (edgeThreshold <= 0f || maxDelta <= 0f || viewportEnd <= viewportStart) return 0f
        val edge = edgeThreshold.coerceAtMost((viewportEnd - viewportStart) / 2f)
        val top = ((viewportStart + edge - pointerY) / edge).coerceIn(0f, 1f)
        val bottom = ((pointerY - (viewportEnd - edge)) / edge).coerceIn(0f, 1f)
        return maxDelta * (bottom - top)
    }
}
