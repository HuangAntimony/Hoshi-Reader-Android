package moe.antimony.hoshi.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.FindInPage
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.FindInPage
import androidx.compose.material.icons.rounded.Settings
import moe.antimony.hoshi.R
import org.junit.Assert.assertEquals
import org.junit.Test

class MainTabTest {
    @Test
    fun navigationUsesOutlinedAndSolidPairsForEveryDestination() {
        assertEquals(
            listOf(Icons.Outlined.AutoStories, Icons.Outlined.FindInPage, Icons.Outlined.Analytics, Icons.Outlined.Settings),
            MainTab.entries.map { it.icon(selected = false) },
        )
        assertEquals(
            listOf(Icons.Rounded.AutoStories, Icons.Rounded.FindInPage, Icons.Rounded.Analytics, Icons.Rounded.Settings),
            MainTab.entries.map { it.icon(selected = true) },
        )
    }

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
