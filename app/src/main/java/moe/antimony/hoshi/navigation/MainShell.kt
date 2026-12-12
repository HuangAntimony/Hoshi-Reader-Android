package moe.antimony.hoshi.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Text
import androidx.compose.material3.WideNavigationRailDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteItem
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import moe.antimony.hoshi.features.bookshelf.MainShellLayoutSpec
import moe.antimony.hoshi.features.bookshelf.MainShellNavigationLayout
import moe.antimony.hoshi.features.bookshelf.MainTab
import moe.antimony.hoshi.ui.HoshiInkMotion
import moe.antimony.hoshi.ui.BlockingProgressHost
import moe.antimony.hoshi.ui.BlockingProgressScrim
import moe.antimony.hoshi.ui.LocalBlockingProgressHost
import moe.antimony.hoshi.ui.LocalTabTextMeasurer
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode
import moe.antimony.hoshi.ui.theme.hoshiSurfaces

internal const val AppShellRouteMetadataKey = "moe.antimony.hoshi.navigation.AppRoute"

internal fun appShellNavEntryMetadata(route: AppRoute): Map<String, Any> =
    mapOf(AppShellRouteMetadataKey to route)

internal fun appRouteUsesMainShell(route: AppRoute): Boolean = route !is AppRoute.ReaderRoute

internal fun appShellMainShellRoute(entries: List<NavEntry<NavKey>>): AppRoute? =
    (entries.lastOrNull()?.metadata?.get(AppShellRouteMetadataKey) as? AppRoute)
        ?.takeIf(::appRouteUsesMainShell)

// Standalone settings hosts have no navigation rail or shell width constraints.
internal val LocalMainShellLayoutSpec = staticCompositionLocalOf<MainShellLayoutSpec?> { null }

@Composable
internal fun HoshiMainShell(
    selectedTab: MainTab,
    onSelectedTabChange: (MainTab) -> Unit,
    modifier: Modifier = Modifier,
    showNavigation: Boolean = true,
    visibleTabs: List<MainTab> = MainTab.entries,
    content: @Composable () -> Unit,
) {
    val blockingProgress = remember { BlockingProgressHost() }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val layout = MainShellLayoutSpec.forWidthDp(maxWidth.value.toInt())
        val type = when {
            !showNavigation -> NavigationSuiteType.None
            layout.navigationLayout == MainShellNavigationLayout.BottomBar -> NavigationSuiteType.ShortNavigationBarCompact
            else -> NavigationSuiteType.WideNavigationRailCollapsed
        }
        NavigationSuiteScaffold(
            // Android restores the gesture bar after the reader leaves composition.
            // Consume its final inset now so the bottom bar starts in its resting position.
            modifier = if (type == NavigationSuiteType.ShortNavigationBarCompact) {
                Modifier.background(hoshiSurfaces.navigation).windowInsetsPadding(
                    WindowInsets.navigationBarsIgnoringVisibility.only(WindowInsetsSides.Bottom),
                )
            } else {
                Modifier
            },
            navigationSuiteType = type,
            navigationSuiteColors = NavigationSuiteDefaults.colors(
                shortNavigationBarContainerColor = hoshiSurfaces.navigation,
                wideNavigationRailColors = WideNavigationRailDefaults.colors(containerColor = hoshiSurfaces.navigation),
            ),
            containerColor = hoshiSurfaces.page,
            contentColor = MaterialTheme.colorScheme.onBackground,
            navigationItems = {
                val ink = LocalHoshiEInkMode.current
                // The press ripple and the selected indicator occupy the same pill.
                CompositionLocalProvider(LocalRippleConfiguration provides null) {
                    MaterialTheme(motionScheme = if (ink) HoshiInkMotion else MotionScheme.expressive()) {
                        visibleTabs.forEach { tab ->
                            val selected = tab == selectedTab
                            // Only E-ink recreates the indicator to avoid a one-frame delay with snap().
                            key(tab, ink && selected) {
                                NavigationSuiteItem(
                                    navigationSuiteType = type,
                                    selected = selected,
                                    onClick = { if (blockingProgress.current == null) onSelectedTabChange(tab) },
                                    icon = { Icon(tab.icon(), contentDescription = null) },
                                    label = { Text(stringResource(tab.labelRes)) },
                                )
                            }
                        }
                    }
                }
            },
        ) {
            CompositionLocalProvider(
                LocalMainShellLayoutSpec provides layout,
                LocalTabTextMeasurer provides rememberTextMeasurer(cacheSize = 24),
                LocalBlockingProgressHost provides blockingProgress.takeIf { showNavigation },
            ) {
                Box(Modifier.fillMaxSize()) { content() }
            }
        }
        blockingProgress.current?.let { BlockingProgressScrim(it.value) }
    }
}

private fun MainTab.icon() = when (this) {
    MainTab.Books -> Icons.AutoMirrored.Rounded.MenuBook
    MainTab.Dictionary -> Icons.Rounded.Translate
    MainTab.Statistics -> Icons.AutoMirrored.Rounded.ShowChart
    MainTab.Settings -> Icons.Rounded.Settings
}
