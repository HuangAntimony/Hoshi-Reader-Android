package moe.antimony.hoshi.features.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import moe.antimony.hoshi.ui.HoshiIcons
import moe.antimony.hoshi.R
import moe.antimony.hoshi.navigation.MainShellLayoutSpec
import moe.antimony.hoshi.navigation.MainTabHeadingScaffold

internal enum class SettingsDestination(@param:StringRes val labelRes: Int) {
    Profiles(R.string.settings_profiles),
    Dictionaries(R.string.settings_dictionaries),
    Anki(R.string.settings_anki),
    Display(R.string.settings_display),
    Appearance(R.string.settings_appearance),
    Behavior(R.string.settings_behavior),
    Statistics(R.string.reader_statistics),
    Advanced(R.string.settings_advanced),
    Diagnostics(R.string.settings_diagnostics),
    About(R.string.settings_about),
}

internal val settingsGroups = listOf(
    listOf(
        SettingsDestination.Profiles,
        SettingsDestination.Dictionaries,
        SettingsDestination.Anki,
        SettingsDestination.Display,
        SettingsDestination.Appearance,
        SettingsDestination.Behavior,
        SettingsDestination.Statistics,
        SettingsDestination.Advanced,
    ),
    listOf(
        SettingsDestination.Diagnostics,
        SettingsDestination.About,
    ),
)

@Composable
internal fun SettingsTab(
    onDestination: (SettingsDestination) -> Unit,
    layoutSpec: MainShellLayoutSpec,
    modifier: Modifier = Modifier,
) {
    MainTabHeadingScaffold(
        modifier = modifier,
        title = stringResource(R.string.main_tab_settings),
    ) {
        LazyColumn(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = layoutSpec.contentMaxWidthDp.dp)
                .fillMaxWidth(),
            contentPadding = PaddingValues(
                start = layoutSpec.pageHorizontalPaddingDp.dp,
                end = layoutSpec.pageHorizontalPaddingDp.dp,
                top = 16.dp,
                bottom = 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(SettingsGroupSpacing),
        ) {
            settingsGroups.forEach { group ->
                item {
                    SettingsGroup {
                        group.forEach { row ->
                            SettingsNavigationRow(
                                label = stringResource(row.labelRes),
                                leadingContent = { SettingsGlyph(row) },
                                onClick = { onDestination(row) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsGlyph(destination: SettingsDestination) {
    val icon = when (destination) {
        SettingsDestination.Dictionaries -> Icons.AutoMirrored.Rounded.MenuBook
        SettingsDestination.Anki -> Icons.Rounded.Style
        SettingsDestination.Profiles -> Icons.Rounded.Person
        SettingsDestination.Display -> Icons.Rounded.Palette
        SettingsDestination.Appearance -> Icons.Rounded.FormatSize
        SettingsDestination.Behavior -> Icons.Rounded.TouchApp
        SettingsDestination.Statistics -> HoshiIcons.Statistics
        SettingsDestination.Advanced -> Icons.Rounded.Build
        SettingsDestination.Diagnostics -> Icons.Rounded.BugReport
        SettingsDestination.About -> Icons.Rounded.Info
    }
    Icon(icon, null)
}
