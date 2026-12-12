package moe.antimony.hoshi.navigation

import androidx.navigation3.runtime.NavKey
import moe.antimony.hoshi.features.bookshelf.MainTab
import org.junit.Assert.assertEquals
import org.junit.Test

class AppShellTabSelectionTest {
    private val switches = mutableListOf<MainTab>()
    private var focusRequests = 0
    private var homeRequests = 0

    private fun MutableList<NavKey>.tap(selected: MainTab, requested: MainTab = selected) {
        handleMainTabClick(
            selected, requested, onSwitch = { switches += it },
            onBooksHome = { homeRequests++ }, onDictionaryFocus = { focusRequests++ },
        )
    }

    @Test fun onlyReselectingDictionaryRequestsSearchFocus() {
        val books = mutableListOf<NavKey>(AppRoute.BooksRoute)
        books.tap(MainTab.Books, MainTab.Dictionary)
        assertEquals(0, focusRequests)
        assertEquals(0, homeRequests)
        mutableListOf<NavKey>(AppRoute.DictionaryRoute).tap(MainTab.Dictionary)
        assertEquals(1, focusRequests)
        books.tap(MainTab.Books)
        assertEquals(1, homeRequests)
        assertEquals(1, focusRequests)
        assertEquals(listOf(MainTab.Dictionary), switches)
    }

    @Test fun settingsSwitchPreservesThePathAndReselectionPopsEveryLevel() {
        val path = listOf<NavKey>(
            AppRoute.SettingsRoute, AppRoute.SettingsDetailRoute(SettingsDetailSection.Advanced),
            AppRoute.SyncSettingsRoute, AppRoute.SyncQueueRoute,
        )
        val stack = path.toMutableList()
        stack.tap(MainTab.Settings, MainTab.Books)
        assertEquals(path, stack)
        stack.tap(MainTab.Settings)
        stack.tap(MainTab.Settings)
        assertEquals(listOf(AppRoute.SettingsRoute), stack)
        assertEquals(listOf(MainTab.Books), switches)
    }

    @Test fun statisticsReselectionReturnsFromBothRecordsAndSettings() {
        for (detail in listOf(AppRoute.StatisticsBookRoute("book"), AppRoute.StatisticsSettingsRoute)) {
            val stack = mutableListOf<NavKey>(AppRoute.StatisticsRoute, detail)
            stack.tap(MainTab.Statistics)
            assertEquals(listOf(AppRoute.StatisticsRoute), stack)
        }
    }
}
