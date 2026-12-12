package moe.antimony.hoshi.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Translate
import moe.antimony.hoshi.R

internal enum class MainTab(@param:StringRes val labelRes: Int) {
    Books(R.string.main_tab_books),
    Dictionary(R.string.main_tab_dictionary),
    Statistics(R.string.main_tab_statistics),
    Settings(R.string.main_tab_settings),
}

internal fun MainTab.icon() = when (this) {
    MainTab.Books -> Icons.AutoMirrored.Rounded.MenuBook
    MainTab.Dictionary -> Icons.Rounded.Translate
    MainTab.Statistics -> Icons.AutoMirrored.Rounded.ShowChart
    MainTab.Settings -> Icons.Rounded.Settings
}
