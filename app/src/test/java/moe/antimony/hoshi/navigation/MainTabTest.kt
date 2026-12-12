package moe.antimony.hoshi.navigation

import moe.antimony.hoshi.R
import org.junit.Assert.assertEquals
import org.junit.Test

class MainTabTest {
    @Test
    fun mainTabsMatchIosOrder() {
        assertEquals(listOf(MainTab.Books, MainTab.Dictionary, MainTab.Statistics, MainTab.Settings), MainTab.entries)
        assertEquals(
            listOf(
                R.string.main_tab_books,
                R.string.main_tab_dictionary,
                R.string.main_tab_statistics,
                R.string.main_tab_settings,
            ),
            MainTab.entries.map { it.labelRes },
        )
    }
}
