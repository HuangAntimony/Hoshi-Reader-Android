package moe.antimony.hoshi.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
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
import moe.antimony.hoshi.ui.theme.hoshiSurfaces

internal const val AppShellRouteMetadataKey = "moe.antimony.hoshi.navigation.AppRoute"

internal fun appShellNavEntryMetadata(route: AppRoute): Map<String, Any> =
    mapOf(AppShellRouteMetadataKey to route)

internal fun appRouteUsesMainShell(route: AppRoute): Boolean = when (route) {
    AppRoute.MainRoute,
    AppRoute.BooksRoute,
    AppRoute.DictionaryRoute,
    AppRoute.StatisticsRoute,
    AppRoute.SettingsRoute,
    is AppRoute.SettingsDetailRoute,
    is AppRoute.DiagnosticsRecordsRoute,
    AppRoute.SyncSettingsRoute, AppRoute.SyncQueueRoute,
    is AppRoute.AnkiCardFormatRoute,
    AppRoute.TtsSettingsRoute, AppRoute.TtsVoiceSettingsRoute, AppRoute.TtsReplacementsSettingsRoute,
    AppRoute.TtsReadingSettingsRoute, AppRoute.AnkiAdvancedRoute, AppRoute.AnkiConnectRoute, AppRoute.AnkiQueueRoute,
    -> true
    is AppRoute.ReaderRoute,
    AppRoute.StatisticsSettingsRoute,
    is AppRoute.StatisticsBookRoute,
    -> false
}

internal fun appShellMainShellRoute(entries: List<NavEntry<NavKey>>): AppRoute? =
    (entries.lastOrNull()?.metadata?.get(AppShellRouteMetadataKey) as? AppRoute)
        ?.takeIf(::appRouteUsesMainShell)

internal val LocalMainShellLayoutSpec = staticCompositionLocalOf<MainShellLayoutSpec> {
    error("Main shell layout spec is only available inside AppShell.")
}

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
            navigationSuiteType = type,
            navigationSuiteColors = NavigationSuiteDefaults.colors(
                shortNavigationBarContainerColor = hoshiSurfaces.navigation,
                wideNavigationRailColors = WideNavigationRailDefaults.colors(containerColor = hoshiSurfaces.navigation),
            ),
            containerColor = hoshiSurfaces.page,
            contentColor = MaterialTheme.colorScheme.onBackground,
            navigationItems = {
                CompositionLocalProvider(LocalRippleConfiguration provides null) {
                    MaterialTheme(motionScheme = HoshiInkMotion) {
                        visibleTabs.forEach { tab ->
                            val selected = tab == selectedTab
                            // Even a snap animation updates the indicator after the first frame.
                            key(tab, selected) {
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
