package moe.antimony.hoshi.navigation

internal enum class MainShellNavigationLayout { BottomBar, MediumBottomBar, NavigationRail }

internal enum class MainShellWidth { Compact, Medium, Expanded }

internal data class MainShellLayoutSpec(
    val width: MainShellWidth,
    val pageHorizontalPaddingDp: Int,
    val contentMaxWidthDp: Int,
    val navigationLayout: MainShellNavigationLayout,
    val compactHeight: Boolean,
    val isLandscape: Boolean,
) {
    val expandSearchOnFocus: Boolean get() = width == MainShellWidth.Compact

    fun constrainedContentWidthDp(windowWidthDp: Int): Int =
        windowWidthDp.coerceAtMost(contentMaxWidthDp)

    companion object {
        const val ExpandedContentMaxWidthDp = 1040

        fun forWidthDp(widthDp: Int, heightDp: Int = Int.MAX_VALUE, tabletop: Boolean = false): MainShellLayoutSpec {
            val isLandscape = widthDp > heightDp
            val compactHeight = heightDp < 480 || tabletop
            val navigation = when {
                widthDp < 600 -> MainShellNavigationLayout.BottomBar
                widthDp < 840 || compactHeight -> MainShellNavigationLayout.MediumBottomBar
                else -> MainShellNavigationLayout.NavigationRail
            }
            return when {
                widthDp < 600 -> MainShellLayoutSpec(MainShellWidth.Compact, 16, widthDp, navigation, compactHeight, isLandscape)
                widthDp < 840 -> MainShellLayoutSpec(MainShellWidth.Medium, 24, 640, navigation, compactHeight, isLandscape)
                else -> MainShellLayoutSpec(MainShellWidth.Expanded, 32, ExpandedContentMaxWidthDp, navigation, compactHeight, isLandscape)
            }
        }
    }
}
