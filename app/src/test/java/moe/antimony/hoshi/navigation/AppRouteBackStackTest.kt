package moe.antimony.hoshi.navigation

import androidx.navigation3.runtime.NavKey
import moe.antimony.hoshi.features.tts.TtsSettingsTab
import org.junit.Assert.assertEquals
import org.junit.Test
import moe.antimony.hoshi.features.settings.AdvancedDestination

class AppRouteBackStackTest {
    @Test fun everyAdvancedPageRestoresAndPopsToTheMenu() {
        val menu = AppRoute.SettingsDetailRoute(SettingsDetailSection.Advanced)
        val routes = AdvancedDestination.entries.map { it.route() }
        assertEquals(routes.size, routes.distinct().size)
        for (route in routes) {
            val saved = kotlinx.serialization.json.Json.encodeToString(AppRoute.serializer(), route)
            val restored = kotlinx.serialization.json.Json.decodeFromString(AppRoute.serializer(), saved)
            assertEquals(route, restored)
            val stack = mutableListOf<NavKey>(AppRoute.SettingsRoute, menu, restored)
            stack.popAppRoute()
            assertEquals(listOf(AppRoute.SettingsRoute, menu), stack)
        }
    }

    @Test fun queueRestoresAndReturnsThroughSyncSettings() {
        val routes = listOf(
            AppRoute.SettingsRoute,
            AppRoute.SettingsDetailRoute(SettingsDetailSection.Advanced),
            AppRoute.SyncSettingsRoute,
            AppRoute.SyncQueueRoute,
        )
        val restored = routes.mapTo(mutableListOf<NavKey>()) {
            kotlinx.serialization.json.Json.decodeFromString(AppRoute.serializer(),
                kotlinx.serialization.json.Json.encodeToString(AppRoute.serializer(), it))
        }
        assertEquals(routes, restored)
        org.junit.Assert.assertTrue(appRouteUsesMainShell(AppRoute.SyncQueueRoute))
        org.junit.Assert.assertTrue(appRouteUsesMainShell(AppRoute.SyncSettingsRoute))
        restored.popAppRoute()
        assertEquals(AppRoute.SyncSettingsRoute, restored.last())
        restored.popAppRoute()
        assertEquals(AppRoute.SettingsDetailRoute(SettingsDetailSection.Advanced), restored.last())
    }

    @Test fun legacyTtsSectionsRestoreTheirTabAndReturnToAdvanced() {
        val advanced = AppRoute.SettingsDetailRoute(SettingsDetailSection.Advanced)
        listOf(
            AppRoute.TtsVoiceSettingsRoute to TtsSettingsTab.Voice,
            AppRoute.TtsReplacementsSettingsRoute to TtsSettingsTab.Replacements,
            AppRoute.TtsReadingSettingsRoute to TtsSettingsTab.Reading,
        ).forEach { (route, tab) ->
            val serialized = kotlinx.serialization.json.Json.encodeToString(AppRoute.serializer(), route)
            val restored = kotlinx.serialization.json.Json.decodeFromString(AppRoute.serializer(), serialized)
            val stack = mutableListOf<NavKey>(AppRoute.SettingsRoute, advanced, AppRoute.TtsSettingsRoute, restored)
            stack.collapseLegacyTtsSettings()
            assertEquals(listOf(AppRoute.SettingsRoute, advanced, route), stack)
            assertEquals(tab, legacyTtsSettingsTab(stack.last()))

            stack.collapseLegacyTtsSettings()
            stack.popAppRoute(onReaderRouteRemoved = { error("TTS settings must not remove a reader") })
            assertEquals(listOf(AppRoute.SettingsRoute, advanced), stack)
        }
    }

    @Test
    fun statisticsDetailsPopBackToTheirOwnRoot() {
        listOf(
            AppRoute.StatisticsRoute to AppRoute.StatisticsBookRoute("folder"),
            AppRoute.SettingsRoute to AppRoute.StatisticsSettingsRoute,
        ).forEach { (root, route) ->
            val backStack = mutableListOf<NavKey>(root, route)
            backStack.popAppRoute(onReaderRouteRemoved = { error("Statistics must not remove a reader") })
            assertEquals(listOf(root), backStack)
        }
    }

    @Test
    fun duplicateCompletionReturnsFromTheSourceFormatToTheFormatList() {
        val backStack = mutableListOf<NavKey>(
            AppRoute.SettingsRoute,
            AppRoute.SettingsDetailRoute(SettingsDetailSection.Anki),
            AppRoute.AnkiCardFormatRoute("source"),
        )

        backStack.returnFromAnkiFormatDuplicate()

        assertEquals(
            listOf(
                AppRoute.SettingsRoute,
                AppRoute.SettingsDetailRoute(SettingsDetailSection.Anki),
            ),
            backStack,
        )
    }

    @Test
    fun externalBookImportReturnsToBooksBeforeTheBookshelfConsumesTheUri() {
        val backStack = mutableListOf<NavKey>(
            AppRoute.BooksRoute,
            AppRoute.ReaderRoute("book-a"),
        )
        var readerRouteRemoved = false

        backStack.routeExternalBookImport(onReaderRouteRemoved = { readerRouteRemoved = true })

        assertEquals(listOf(AppRoute.BooksRoute), backStack)
        assertEquals(true, readerRouteRemoved)
    }

    @Test
    fun readerOpenKeepsBooksAsTheSingleReturnDestination() {
        val backStack = mutableListOf<NavKey>(
            AppRoute.SettingsRoute,
            AppRoute.SettingsDetailRoute(SettingsDetailSection.Appearance),
        )

        backStack.openReaderRoute("book-a")

        assertEquals(
            listOf(AppRoute.BooksRoute, AppRoute.ReaderRoute("book-a")),
            backStack,
        )
    }

    @Test
    fun removingReaderRoutesKeepsStatisticsTopLevelRoute() {
        val backStack = mutableListOf<NavKey>(
            AppRoute.StatisticsRoute,
            AppRoute.ReaderRoute("book-a"),
        )
        var readerRouteRemoved = false

        backStack.removeReaderRoutes(onReaderRouteRemoved = { readerRouteRemoved = true })

        assertEquals(listOf(AppRoute.StatisticsRoute), backStack)
        assertEquals(true, readerRouteRemoved)
    }

    @Test
    fun backPopClearsReaderProfileWhenReaderRouteIsRemoved() {
        val backStack = mutableListOf<NavKey>(
            AppRoute.BooksRoute,
            AppRoute.ReaderRoute("book-a"),
        )
        var readerRouteRemoved = false

        backStack.popAppRoute(onReaderRouteRemoved = { readerRouteRemoved = true })

        assertEquals(listOf(AppRoute.BooksRoute), backStack)
        assertEquals(true, readerRouteRemoved)
    }

    @Test
    fun mediaSessionReturnDoesNotNeedAnAppRouteMutation() {
        val backStack = mutableListOf<NavKey>(
            AppRoute.BooksRoute,
            AppRoute.ReaderRoute("book-a"),
        )

        backStack.returnFromMediaSession("book-a")

        assertEquals(
            listOf(AppRoute.BooksRoute, AppRoute.ReaderRoute("book-a")),
            backStack,
        )
    }

    @Test
    fun mediaSessionReturnOpensActiveBookReaderFromBookshelf() {
        val backStack = mutableListOf<NavKey>(AppRoute.BooksRoute)

        backStack.returnFromMediaSession("book-a")

        assertEquals(
            listOf(AppRoute.BooksRoute, AppRoute.ReaderRoute("book-a")),
            backStack,
        )
    }
}
