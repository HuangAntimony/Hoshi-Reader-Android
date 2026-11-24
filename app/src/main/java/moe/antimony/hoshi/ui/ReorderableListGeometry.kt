package moe.antimony.hoshi.ui

internal object ReorderableListGeometry {
    data class RowBounds(
        val index: Int,
        val top: Float,
        val bottom: Float,
    )

    fun targetIndex(
        startIndex: Int,
        draggedCenterY: Float,
        visibleRows: List<RowBounds>,
    ): Int {
        if (visibleRows.isEmpty()) return startIndex
        return visibleRows
            .minBy { row ->
                val center = (row.top + row.bottom) / 2f
                kotlin.math.abs(center - draggedCenterY)
            }
            .index
    }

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
