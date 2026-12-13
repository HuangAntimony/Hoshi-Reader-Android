package moe.antimony.hoshi.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.FindInPage
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.FindInPage
import androidx.compose.material.icons.rounded.Settings
import moe.antimony.hoshi.R
import moe.antimony.hoshi.ui.HoshiIcons

internal enum class MainTab(@param:StringRes val labelRes: Int) {
    Books(R.string.main_tab_books),
    Dictionary(R.string.main_tab_dictionary),
    Statistics(R.string.main_tab_statistics),
    Settings(R.string.main_tab_settings),
}

internal fun MainTab.icon(selected: Boolean) = when (this) {
    MainTab.Books -> if (selected) Icons.Rounded.AutoStories else Icons.Outlined.AutoStories
    MainTab.Dictionary -> if (selected) Icons.Rounded.FindInPage else Icons.Outlined.FindInPage
    MainTab.Statistics -> if (selected) HoshiIcons.Statistics else Icons.Outlined.Analytics
    MainTab.Settings -> if (selected) Icons.Rounded.Settings else Icons.Outlined.Settings
}
