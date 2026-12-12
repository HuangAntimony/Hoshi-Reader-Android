package moe.antimony.hoshi.features.bookshelf

import androidx.compose.ui.unit.dp
import moe.antimony.hoshi.navigation.MainShellLayoutSpec
import moe.antimony.hoshi.navigation.MainShellWidth

internal val BookGridTopPadding = 8.dp
internal val BookGridVerticalSpacing = 6.dp
internal const val CollapsedShelfCoverTargetWidthDp = 80
internal const val CollapsedShelfCoverSpacingDp = 12

internal val MainShellLayoutSpec.bookGridSpacingDp: Int
    get() = when (width) {
        MainShellWidth.Compact -> 16
        MainShellWidth.Medium -> 20
        MainShellWidth.Expanded -> 24
    }

internal fun MainShellLayoutSpec.bookGridColumns(contentWidthDp: Int): Int {
    val minCellWidth = if (width == MainShellWidth.Expanded) 176 else 148
    val maxColumns = when (width) {
        MainShellWidth.Compact -> 2
        MainShellWidth.Medium -> 3
        MainShellWidth.Expanded -> 5
    }
    val available = contentWidthDp - pageHorizontalPaddingDp * 2
    return ((available + bookGridSpacingDp) / (minCellWidth + bookGridSpacingDp)).coerceIn(1, maxColumns)
}

internal fun MainShellLayoutSpec.collapsedShelfPreviewColumns(contentWidthDp: Int): Int {
    val available = (contentWidthDp - pageHorizontalPaddingDp * 2).coerceAtLeast(CollapsedShelfCoverTargetWidthDp)
    val adaptiveColumns =
        ((available + CollapsedShelfCoverSpacingDp) / (CollapsedShelfCoverTargetWidthDp + CollapsedShelfCoverSpacingDp))
            .coerceAtLeast(1)
    val minimumPreviewColumns = (bookGridColumns(contentWidthDp) + 2).coerceAtLeast(4)
    return maxOf(adaptiveColumns, minimumPreviewColumns)
}

internal fun MainShellLayoutSpec.collapsedShelfPreviewCoverWidthDp(contentWidthDp: Int): Int {
    val available = (contentWidthDp - pageHorizontalPaddingDp * 2).coerceAtLeast(CollapsedShelfCoverTargetWidthDp)
    val columns = collapsedShelfPreviewColumns(contentWidthDp)
    return ((available - CollapsedShelfCoverSpacingDp * (columns - 1)) / columns).coerceAtLeast(1)
}
