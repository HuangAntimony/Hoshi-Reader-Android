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
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.ReportProblem
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import moe.antimony.hoshi.R
import moe.antimony.hoshi.navigation.MainShellLayoutSpec
import moe.antimony.hoshi.navigation.MainTabScaffold
import moe.antimony.hoshi.ui.theme.hoshiSurfaces

internal enum class SettingsDestination(@param:StringRes val labelRes: Int) {
    Profiles(R.string.settings_profiles),
    Dictionaries(R.string.settings_dictionaries),
    Anki(R.string.settings_anki),
    Display(R.string.settings_display),
    Appearance(R.string.settings_appearance),
    Behavior(R.string.settings_behavior),
    Advanced(R.string.settings_advanced),
    ReportIssue(R.string.settings_report_issue),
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
        SettingsDestination.Advanced,
    ),
    listOf(
        SettingsDestination.ReportIssue,
        SettingsDestination.Diagnostics,
        SettingsDestination.About,
    ),
)

@Composable
@OptIn(ExperimentalMaterial3Api::class)
internal fun SettingsTab(
    onDestination: (SettingsDestination) -> Unit,
    layoutSpec: MainShellLayoutSpec,
    modifier: Modifier = Modifier,
) {
    MainTabScaffold(
        modifier = modifier,
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.main_tab_settings),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = hoshiSurfaces.page,
                    scrolledContainerColor = hoshiSurfaces.page,
                ),
            )
        },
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
                                external = row == SettingsDestination.ReportIssue,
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
        SettingsDestination.Anki -> Icons.Rounded.Inventory2
        SettingsDestination.Profiles -> Icons.Rounded.Person
        SettingsDestination.Display -> Icons.Rounded.Palette
        SettingsDestination.Appearance -> Icons.Rounded.FormatSize
        SettingsDestination.Behavior -> Icons.Rounded.Keyboard
        SettingsDestination.Advanced -> Icons.Rounded.Settings
        SettingsDestination.ReportIssue -> Icons.Rounded.ReportProblem
        SettingsDestination.Diagnostics -> Icons.Rounded.BugReport
        SettingsDestination.About -> Icons.Rounded.Info
    }
    Icon(icon, null)
}
