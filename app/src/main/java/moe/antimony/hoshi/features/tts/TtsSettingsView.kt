package moe.antimony.hoshi.features.tts

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.antimony.hoshi.R
import moe.antimony.hoshi.features.reader.ReaderSheetCard
import moe.antimony.hoshi.features.reader.ReaderSheetErrorMessage
import moe.antimony.hoshi.features.reader.ReaderSheetSwitchRow
import moe.antimony.hoshi.features.reader.ReaderSheetTheme
import moe.antimony.hoshi.features.settings.SettingsDetailScaffold
import moe.antimony.hoshi.features.settings.SettingsLoadState
import moe.antimony.hoshi.ui.asString

enum class TtsSettingsSection(@param:StringRes val titleRes: Int) {
    Voice(R.string.tts_tab_voice), Replacements(R.string.tts_tab_dictionary), Reading(R.string.settings_title),
}

@Composable
fun TtsSettingsView(
    onClose: () -> Unit,
    onOpenSection: (TtsSettingsSection) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TtsViewModel = hiltViewModel(),
) {
    val state by viewModel.preferencesLoadState.collectAsStateWithLifecycle()
    val error by viewModel.toggleError.collectAsStateWithLifecycle()
    ReaderSheetTheme {
        SettingsDetailScaffold(state = state, title = stringResource(R.string.tts_title), onClose = onClose,
            onRetry = viewModel::retryPreferences, modifier = modifier) { padding, preferences ->
            Column(
                Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)
                    .verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
            ) {
                ReaderSheetCard(verticalPadding = 8.dp, horizontalPadding = 0.dp) {
                    ReaderSheetSwitchRow(
                        label = stringResource(R.string.tts_enabled),
                        checked = preferences.settings.enabled,
                        onCheckedChange = viewModel::enabled,
                    )
                }
                error?.let { ReaderSheetErrorMessage(it.message.asString(), Modifier.padding(horizontal = 20.dp)) }
                if (preferences.settings.enabled) {
                    ReaderSheetCard(verticalPadding = 4.dp, horizontalPadding = 0.dp) {
                        TtsSettingsSection.entries.forEach { section ->
                            ListItem(
                                modifier = Modifier.clickable { onOpenSection(section) },
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                leadingContent = {
                                    Icon(when (section) {
                                        TtsSettingsSection.Voice -> Icons.Rounded.RecordVoiceOver
                                        TtsSettingsSection.Replacements -> Icons.AutoMirrored.Rounded.MenuBook
                                        TtsSettingsSection.Reading -> Icons.Rounded.Tune
                                    }, null, tint = MaterialTheme.colorScheme.primary)
                                },
                                headlineContent = { Text(stringResource(section.titleRes)) },
                                trailingContent = { Icon(Icons.Rounded.ChevronRight, null) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TtsSettingsSectionView(section: TtsSettingsSection, onClose: () -> Unit, viewModel: TtsViewModel = hiltViewModel()) {
    val state by viewModel.preferencesLoadState.collectAsStateWithLifecycle()
    val enabled = (state as? SettingsLoadState.Loaded)?.value?.settings?.enabled
    LaunchedEffect(enabled) { if (enabled == false) onClose() }
    ReaderSheetTheme {
        SettingsDetailScaffold(state = state, title = stringResource(section.titleRes), onClose = onClose,
            onRetry = viewModel::retryPreferences) { padding, preferences ->
            if (preferences.settings.enabled) TtsPanel(viewModel, null, null,
                Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding), section)
        }
    }
}
