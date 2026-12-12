package moe.antimony.hoshi.navigation

import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import kotlinx.coroutines.runBlocking
import moe.antimony.hoshi.features.dictionary.DictionarySettings
import moe.antimony.hoshi.features.reader.ReaderSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppShellCoordinatorTest {
    @Test
    fun mainShellIncludesSettingsAndStatisticsDetailsButExcludesReader() {
        assertTrue(appRouteUsesMainShell(AppRoute.MainRoute))
        assertTrue(appRouteUsesMainShell(AppRoute.BooksRoute))
        assertTrue(appRouteUsesMainShell(AppRoute.DictionaryRoute))
        assertTrue(appRouteUsesMainShell(AppRoute.StatisticsRoute))
        assertTrue(appRouteUsesMainShell(AppRoute.SettingsRoute))
        assertTrue(appRouteUsesMainShell(AppRoute.StatisticsSettingsRoute))
        assertTrue(appRouteUsesMainShell(AppRoute.StatisticsBookRoute("book-folder")))
        assertFalse(appRouteUsesMainShell(AppRoute.ReaderRoute("book-a")))
        SettingsDetailSection.entries.forEach { assertTrue(appRouteUsesMainShell(AppRoute.SettingsDetailRoute(it))) }
        assertTrue(appRouteUsesMainShell(AppRoute.AnkiCardFormatRoute("format")))
        assertTrue(appRouteUsesMainShell(AppRoute.AnkiAdvancedRoute))
        assertTrue(appRouteUsesMainShell(AppRoute.AnkiQueueRoute))
        assertTrue(appRouteUsesMainShell(AppRoute.AnkiConnectRoute))
        assertTrue(appRouteUsesMainShell(AppRoute.TtsSettingsRoute))
    }

    @Test
    fun mainShellRouteUsesOnlyCurrentStackTopRoute() {
        assertEquals(
            AppRoute.StatisticsRoute,
            appShellMainShellRoute(
                listOf(
                    testNavEntry(AppRoute.StatisticsRoute),
                ),
            ),
        )
        assertEquals(
            AppRoute.SettingsRoute,
            appShellMainShellRoute(
                listOf(
                    testNavEntry(AppRoute.SettingsRoute),
                ),
            ),
        )
        assertEquals(
            AppRoute.SettingsDetailRoute(SettingsDetailSection.About),
            appShellMainShellRoute(
                listOf(
                    testNavEntry(AppRoute.SettingsRoute),
                    testNavEntry(AppRoute.SettingsDetailRoute(SettingsDetailSection.About)),
                ),
            ),
        )
        assertNull(
            appShellMainShellRoute(
                listOf(
                    testNavEntry(AppRoute.BooksRoute),
                    testNavEntry(AppRoute.ReaderRoute("book-a")),
                ),
            ),
        )
    }

    @Test
    fun mainShellRouteMetadataKeepsContentKeySaveable() {
        val entry = testNavEntry(AppRoute.StatisticsRoute)

        assertTrue(entry.contentKey is String)
        assertEquals(AppRoute.StatisticsRoute, entry.metadata[AppShellRouteMetadataKey])
        assertEquals(AppRoute.StatisticsRoute, appShellMainShellRoute(listOf(entry)))
    }

    @Test
    fun dictionaryDefaultRouteAppliesOnceOnlyFromInitialBooksRoute() = runBlocking {
        val stateHolder = AppLaunchRouteStateHolder()
        val backStack = mutableListOf<NavKey>(AppRoute.BooksRoute)

        assertEquals(
            AppRoute.DictionaryRoute,
            stateHolder.defaultRouteAfterSettingsLoad(
                readerSettings = ReaderSettings(openLastReadBookOnLaunch = false),
                dictionarySettings = DictionarySettings(dictionaryTabDefault = true),
                hasPendingImport = false,
                isBooksTabSelected = true,
                backStack = backStack,
                recentBookIdProvider = { "book-a" },
            ),
        )
        assertNull(
            stateHolder.defaultRouteAfterSettingsLoad(
                readerSettings = ReaderSettings(openLastReadBookOnLaunch = false),
                dictionarySettings = DictionarySettings(dictionaryTabDefault = true),
                hasPendingImport = false,
                isBooksTabSelected = true,
                backStack = backStack,
                recentBookIdProvider = { "book-a" },
            ),
        )
    }

    @Test
    fun openLastReadBookRouteTakesPriorityOverDictionaryDefaultRoute() = runBlocking {
        val stateHolder = AppLaunchRouteStateHolder()

        assertEquals(
            AppRoute.ReaderRoute("book-a"),
            stateHolder.defaultRouteAfterSettingsLoad(
                readerSettings = ReaderSettings(openLastReadBookOnLaunch = true),
                dictionarySettings = DictionarySettings(dictionaryTabDefault = true),
                hasPendingImport = false,
                isBooksTabSelected = true,
                backStack = mutableListOf(AppRoute.BooksRoute),
                recentBookIdProvider = { "book-a" },
            ),
        )
    }

    @Test
    fun openLastReadBookRouteFallsBackToDictionaryDefaultWhenNoRecentBookExists() = runBlocking {
        val stateHolder = AppLaunchRouteStateHolder()

        assertEquals(
            AppRoute.DictionaryRoute,
            stateHolder.defaultRouteAfterSettingsLoad(
                readerSettings = ReaderSettings(openLastReadBookOnLaunch = true),
                dictionarySettings = DictionarySettings(dictionaryTabDefault = true),
                hasPendingImport = false,
                isBooksTabSelected = true,
                backStack = mutableListOf(AppRoute.BooksRoute),
                recentBookIdProvider = { null },
            ),
        )
    }

    @Test
    fun launchDefaultRouteDoesNotQueryRecentBookWhenInitialRouteIsProtected() = runBlocking {
        val pendingImportStateHolder = AppLaunchRouteStateHolder()
        val nestedRouteStateHolder = AppLaunchRouteStateHolder()
        var recentBookQueries = 0

        assertNull(
            pendingImportStateHolder.defaultRouteAfterSettingsLoad(
                readerSettings = ReaderSettings(openLastReadBookOnLaunch = true),
                dictionarySettings = DictionarySettings(dictionaryTabDefault = true),
                hasPendingImport = true,
                isBooksTabSelected = true,
                backStack = mutableListOf(AppRoute.BooksRoute),
                recentBookIdProvider = {
                    recentBookQueries += 1
                    "book-a"
                },
            ),
        )
        assertNull(
            nestedRouteStateHolder.defaultRouteAfterSettingsLoad(
                readerSettings = ReaderSettings(openLastReadBookOnLaunch = true),
                dictionarySettings = DictionarySettings(dictionaryTabDefault = true),
                hasPendingImport = false,
                isBooksTabSelected = true,
                backStack = mutableListOf(AppRoute.BooksRoute, AppRoute.ReaderRoute("book-a")),
                recentBookIdProvider = {
                    recentBookQueries += 1
                    "book-a"
                },
            ),
        )
        assertEquals(0, recentBookQueries)
    }

    @Test
    fun dictionaryDefaultRouteDoesNotOverridePendingImportOrNestedRoutes() = runBlocking {
        val pendingImportStateHolder = AppLaunchRouteStateHolder()
        val nestedRouteStateHolder = AppLaunchRouteStateHolder()

        assertNull(
            pendingImportStateHolder.defaultRouteAfterSettingsLoad(
                readerSettings = ReaderSettings(openLastReadBookOnLaunch = false),
                dictionarySettings = DictionarySettings(dictionaryTabDefault = true),
                hasPendingImport = true,
                isBooksTabSelected = true,
                backStack = mutableListOf(AppRoute.BooksRoute),
                recentBookIdProvider = { "book-a" },
            ),
        )
        assertNull(
            nestedRouteStateHolder.defaultRouteAfterSettingsLoad(
                readerSettings = ReaderSettings(openLastReadBookOnLaunch = false),
                dictionarySettings = DictionarySettings(dictionaryTabDefault = true),
                hasPendingImport = false,
                isBooksTabSelected = true,
                backStack = mutableListOf(AppRoute.BooksRoute, AppRoute.ReaderRoute("book-a")),
                recentBookIdProvider = { "book-a" },
            ),
        )
    }

    @Test
    fun launchDefaultRouteDoesNotOverridePendingDictionaryLookup() = runBlocking {
        val stateHolder = AppLaunchRouteStateHolder()
        var recentBookQueries = 0

        assertNull(
            stateHolder.defaultRouteAfterSettingsLoad(
                readerSettings = ReaderSettings(openLastReadBookOnLaunch = true),
                dictionarySettings = DictionarySettings(dictionaryTabDefault = true),
                hasPendingImport = false,
                hasPendingDictionaryLookup = true,
                isBooksTabSelected = true,
                backStack = mutableListOf(AppRoute.BooksRoute),
                recentBookIdProvider = {
                    recentBookQueries += 1
                    "book-a"
                },
            ),
        )
        assertEquals(0, recentBookQueries)
    }

    @Test
    fun dictionaryDefaultRouteDoesNotOverrideRestoredNonBooksTab() = runBlocking {
        val stateHolder = AppLaunchRouteStateHolder()

        assertNull(
            stateHolder.defaultRouteAfterSettingsLoad(
                readerSettings = ReaderSettings(openLastReadBookOnLaunch = true),
                dictionarySettings = DictionarySettings(dictionaryTabDefault = true),
                hasPendingImport = false,
                isBooksTabSelected = false,
                backStack = mutableListOf(AppRoute.BooksRoute),
                recentBookIdProvider = { "book-a" },
            ),
        )
    }

    @Test
    fun lateDiscoveryCannotOverrideNavigationOrFallBackToDictionary() = runBlocking {
        for (bookId in listOf("recent", null)) {
            val holder = AppLaunchRouteStateHolder()
            val result = holder.defaultRouteAfterSettingsLoad(
                readerSettings = ReaderSettings(openLastReadBookOnLaunch = true),
                dictionarySettings = DictionarySettings(dictionaryTabDefault = true),
                hasPendingImport = false,
                isBooksTabSelected = true,
                backStack = listOf(AppRoute.BooksRoute),
                recentBookIdProvider = {
                    holder.dismiss()
                    bookId
                },
            )
            assertNull(result)
        }
    }

    @Test
    fun openingAnotherBookWhileDiscoveringPreservesThatRoute() = runBlocking {
        val stack = mutableListOf<NavKey>(AppRoute.BooksRoute)
        val result = AppLaunchRouteStateHolder().defaultRouteAfterSettingsLoad(
            readerSettings = ReaderSettings(openLastReadBookOnLaunch = true),
            dictionarySettings = DictionarySettings(dictionaryTabDefault = true),
            hasPendingImport = false,
            isBooksTabSelected = true,
            backStack = stack,
            recentBookIdProvider = {
                stack.add(AppRoute.ReaderRoute("manual"))
                "recent"
            },
        )
        assertNull(result)
    }

    @Test
    fun pendingImportCoordinatorRoutesOnlyWhenImportIsPending() {
        val coordinator = PendingImportRouteCoordinator()
        val backStack = mutableListOf<NavKey>(AppRoute.SettingsRoute, AppRoute.ReaderRoute("book-a"))
        var readerRouteRemovedCount = 0

        coordinator.routePendingImport(hasPendingImport = false, backStack = backStack)
        assertEquals(listOf(AppRoute.SettingsRoute, AppRoute.ReaderRoute("book-a")), backStack)
        assertEquals(0, readerRouteRemovedCount)

        coordinator.routePendingImport(
            hasPendingImport = true,
            backStack = backStack,
            onReaderRouteRemoved = { readerRouteRemovedCount += 1 },
        )
        assertEquals(listOf(AppRoute.BooksRoute), backStack)
        assertEquals(1, readerRouteRemovedCount)
    }

}

private fun testNavEntry(route: AppRoute): NavEntry<NavKey> =
    NavEntry(route, metadata = appShellNavEntryMetadata(route)) {}
