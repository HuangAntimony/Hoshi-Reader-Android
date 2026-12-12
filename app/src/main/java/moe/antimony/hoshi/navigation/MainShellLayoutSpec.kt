package moe.antimony.hoshi.navigation

internal enum class MainShellNavigationLayout { BottomBar, NavigationRail }

internal enum class MainShellWidth { Compact, Medium, Expanded }

internal data class MainShellLayoutSpec(
    val width: MainShellWidth,
    val pageHorizontalPaddingDp: Int,
    val contentMaxWidthDp: Int,
) {
    val navigationLayout: MainShellNavigationLayout
        get() = when (width) {
            MainShellWidth.Compact -> MainShellNavigationLayout.BottomBar
            MainShellWidth.Medium, MainShellWidth.Expanded -> MainShellNavigationLayout.NavigationRail
        }

    fun constrainedContentWidthDp(windowWidthDp: Int): Int =
        windowWidthDp.coerceAtMost(contentMaxWidthDp)

    companion object {
        fun forWidthDp(widthDp: Int): MainShellLayoutSpec = when {
            widthDp < 600 -> MainShellLayoutSpec(MainShellWidth.Compact, 16, widthDp)
            widthDp < 840 -> MainShellLayoutSpec(MainShellWidth.Medium, 24, 640)
            else -> MainShellLayoutSpec(MainShellWidth.Expanded, 32, 1040)
        }
    }
}
