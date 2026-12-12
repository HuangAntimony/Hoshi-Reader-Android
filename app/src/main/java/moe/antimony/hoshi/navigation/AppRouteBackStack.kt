package moe.antimony.hoshi.navigation

import androidx.navigation3.runtime.NavKey
import moe.antimony.hoshi.features.bookshelf.MainTab
import moe.antimony.hoshi.features.tts.TtsSettingsTab

internal fun legacyTtsSettingsTab(route: NavKey?): TtsSettingsTab? = when (route) {
    AppRoute.TtsVoiceSettingsRoute -> TtsSettingsTab.Voice
    AppRoute.TtsReplacementsSettingsRoute -> TtsSettingsTab.Replacements
    AppRoute.TtsReadingSettingsRoute -> TtsSettingsTab.Reading
    else -> null
}

internal fun MutableList<NavKey>.collapseLegacyTtsSettings() {
    // Use the restored child to select its tab and return directly to Advanced on Back.
    if (legacyTtsSettingsTab(lastOrNull()) != null && getOrNull(lastIndex - 1) == AppRoute.TtsSettingsRoute) {
        removeAt(lastIndex - 1)
    }
}

internal fun MutableList<NavKey>.handleMainTabClick(
    selectedTab: MainTab,
    requestedTab: MainTab,
    onSwitch: (MainTab) -> Unit,
    onBooksHome: () -> Unit,
    onDictionaryFocus: () -> Unit,
) {
    if (requestedTab != selectedTab) {
        onSwitch(requestedTab)
        return
    }
    when (selectedTab) {
        MainTab.Books -> onBooksHome()
        MainTab.Dictionary -> onDictionaryFocus()
        MainTab.Statistics, MainTab.Settings -> {
            // Keep the original root entry and its saved state. Readers hide the tab bar.
            if (size > 1 && !containsReaderRoute()) subList(1, size).clear()
        }
    }
}

internal fun MutableList<NavKey>.popAppRoute(
    onReaderRouteRemoved: () -> Unit = {},
) {
    val hadReaderRoute = containsReaderRoute()
    if (size > 1) {
        removeAt(lastIndex)
    }
    notifyReaderRouteRemoved(hadReaderRoute, onReaderRouteRemoved)
}

internal fun MutableList<NavKey>.returnFromAnkiFormatDuplicate() {
    if (lastOrNull() is AppRoute.AnkiCardFormatRoute) {
        removeAt(lastIndex)
    }
}

internal fun MutableList<NavKey>.replaceWithTopLevelRoute(
    route: AppRoute,
    onReaderRouteRemoved: () -> Unit = {},
) {
    val hadReaderRoute = containsReaderRoute()
    if (size == 1 && lastOrNull() == route) {
        return
    }
    clear()
    add(route)
    notifyReaderRouteRemoved(hadReaderRoute, onReaderRouteRemoved)
}

internal fun MutableList<NavKey>.openReaderRoute(bookId: String, skipSyncOnOpen: Boolean = false) {
    replaceWithTopLevelRoute(AppRoute.BooksRoute)
    add(AppRoute.ReaderRoute(bookId, skipSyncOnOpen))
}

internal fun MutableList<NavKey>.removeReaderRoutes(
    onReaderRouteRemoved: () -> Unit = {},
) {
    val hadReaderRoute = containsReaderRoute()
    removeAll { route -> route is AppRoute.ReaderRoute }
    notifyReaderRouteRemoved(hadReaderRoute, onReaderRouteRemoved)
}

internal fun MutableList<NavKey>.routeExternalBookImport(
    onReaderRouteRemoved: () -> Unit = {},
) {
    replaceWithTopLevelRoute(
        route = AppRoute.BooksRoute,
        onReaderRouteRemoved = onReaderRouteRemoved,
    )
}

internal fun MutableList<NavKey>.returnFromMediaSession(
    bookId: String,
    onReaderRouteRemoved: () -> Unit = {},
) {
    if ((lastOrNull() as? AppRoute.ReaderRoute)?.bookId == bookId) {
        return
    }
    replaceWithTopLevelRoute(
        route = AppRoute.BooksRoute,
        onReaderRouteRemoved = onReaderRouteRemoved,
    )
    add(AppRoute.ReaderRoute(bookId))
}

private fun List<NavKey>.containsReaderRoute(): Boolean =
    any { route -> route is AppRoute.ReaderRoute }

private fun List<NavKey>.notifyReaderRouteRemoved(
    hadReaderRoute: Boolean,
    onReaderRouteRemoved: () -> Unit,
) {
    if (hadReaderRoute && !containsReaderRoute()) {
        onReaderRouteRemoved()
    }
}
