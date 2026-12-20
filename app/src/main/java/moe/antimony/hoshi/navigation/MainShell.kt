package moe.antimony.hoshi.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.WideNavigationRailDefaults
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteItem
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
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
internal val LocalBottomBarHeight = compositionLocalOf { 0.dp }

// WideNavigationRail places its header at the start and doesn't expose its collapsed width.
private val CollapsedRailWidth = 96.dp

// The Books entry owns the callbacks. Only its mounted lifetime can change shell controls.
private class BooksNavigation {
    var selecting by mutableStateOf<State<Boolean>?>(null)
    var railAction by mutableStateOf<(@Composable () -> Unit)?>(null)
}

private val LocalBooksNavigation = staticCompositionLocalOf<BooksNavigation?> { null }

// Subscribe to the same snapshot as Books. Copying a Boolean in an effect would
// leave the old navigation and its insets on screen for one more frame.
@Composable
internal fun BooksSelectionMode(isSelecting: () -> Boolean) {
    val navigation = LocalBooksNavigation.current ?: return
    DisposableEffect(navigation, isSelecting) {
        navigation.selecting = derivedStateOf(structuralEqualityPolicy(), isSelecting)
        onDispose { navigation.selecting = null }
    }
}

@Composable
internal fun BooksRailAction(railAction: @Composable () -> Unit) {
    val navigation = LocalBooksNavigation.current ?: return
    DisposableEffect(navigation, railAction) {
        navigation.railAction = railAction
        onDispose { navigation.railAction = null }
    }
}

@Composable
internal fun HoshiMainShell(
    selectedTab: MainTab,
    onSelectedTabChange: (MainTab) -> Unit,
    modifier: Modifier = Modifier,
    showNavigation: Boolean = true,
    content: @Composable () -> Unit,
) {
    val blockingProgress = remember { BlockingProgressHost() }
    val books = remember { BooksNavigation() }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val layout = MainShellLayoutSpec.forWidthDp(
            maxWidth.value.toInt(), maxHeight.value.toInt(), currentWindowAdaptiveInfoV2().windowPosture.isTabletop,
        )
        val rail = layout.navigationLayout == MainShellNavigationLayout.NavigationRail
        val shellHeight = maxHeight
        val bottomInset = WindowInsets.navigationBarsIgnoringVisibility.only(WindowInsetsSides.Bottom)
        val booksVisible = showNavigation && selectedTab == MainTab.Books
        val selecting = booksVisible && books.selecting?.value == true
        val type = when {
            !showNavigation || (!rail && selecting) -> NavigationSuiteType.None
            rail -> NavigationSuiteType.WideNavigationRailCollapsed
            layout.navigationLayout == MainShellNavigationLayout.BottomBar -> NavigationSuiteType.ShortNavigationBarCompact
            else -> NavigationSuiteType.ShortNavigationBarMedium
        }
        NavigationSuiteScaffold(
            // Android restores the gesture bar after the reader leaves composition.
            // Consume its final inset now so the bottom bar starts in its resting position.
            modifier = if (showNavigation && !rail) {
                val background = if (type == NavigationSuiteType.None) hoshiSurfaces.page else hoshiSurfaces.navigation
                Modifier.background(background).windowInsetsPadding(bottomInset)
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
            navigationItemVerticalArrangement = Arrangement.Center,
            primaryActionContent = {
                if (booksVisible && rail && !selecting && blockingProgress.current == null) {
                    Box(Modifier.width(CollapsedRailWidth), contentAlignment = Alignment.Center) {
                        books.railAction?.invoke()
                    }
                }
            },
            navigationItems = {
                val ink = LocalHoshiEInkMode.current
                // The press ripple and the selected indicator occupy the same pill.
                CompositionLocalProvider(LocalRippleConfiguration provides null) {
                    MainTab.entries.forEach { tab ->
                        val selected = tab == selectedTab
                        // Only E-ink recreates the indicator to avoid a one-frame delay with snap().
                        key(tab, ink && selected) {
                            NavigationSuiteItem(
                                navigationSuiteType = type,
                                selected = selected,
                                onClick = { if (blockingProgress.current == null) onSelectedTabChange(tab) },
                                icon = { Icon(tab.icon(selected), contentDescription = null) },
                                label = { Text(stringResource(tab.labelRes)) },
                            )
                        }
                    }
                }
            },
        ) {
            CompositionLocalProvider(
                LocalMainShellLayoutSpec provides layout,
                LocalBooksNavigation provides books,
                LocalTabTextMeasurer provides rememberTextMeasurer(cacheSize = 24),
                LocalBlockingProgressHost provides blockingProgress.takeIf { showNavigation },
            ) {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    // Books needs just the height freed by hiding bottom navigation.
                    // The system inset stays in place during selection.
                    val barHeight = if (showNavigation && !rail && !selecting) {
                        (shellHeight - maxHeight - bottomInset.asPaddingValues().calculateBottomPadding()).coerceAtLeast(0.dp)
                    } else 0.dp
                    CompositionLocalProvider(LocalBottomBarHeight provides barHeight) { content() }
                }
            }
        }
        blockingProgress.current?.let { progress ->
            // The shell draws in the activity window, so the scrim alone cannot consume Back.
            BackHandler { }
            BlockingProgressScrim(progress.value)
        }
    }
}
