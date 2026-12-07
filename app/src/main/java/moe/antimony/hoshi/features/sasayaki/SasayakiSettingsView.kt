package moe.antimony.hoshi.features.sasayaki

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import moe.antimony.hoshi.LocalHoshiUiDependencies
import moe.antimony.hoshi.R
import moe.antimony.hoshi.features.reader.ReaderColorPickerDialog
import moe.antimony.hoshi.features.reader.ReaderSheetCard
import moe.antimony.hoshi.features.reader.ReaderSheetSwitchRow
import moe.antimony.hoshi.features.reader.ReaderSheetTheme
import moe.antimony.hoshi.features.settings.SettingsDetailScaffold
import moe.antimony.hoshi.features.settings.SettingsLoadState
import moe.antimony.hoshi.features.settings.rememberSettingsLoader
import moe.antimony.hoshi.ui.theme.hoshiSurfaces

@Composable
fun SasayakiSettingsView(
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val appContainer = LocalHoshiUiDependencies.current
    val scope = rememberCoroutineScope()
    val repository = appContainer.sasayakiSettingsRepository
    val settingsLoader = repository.settings.rememberSettingsLoader()
    val settings = (settingsLoader.state as? SettingsLoadState.Loaded)?.value
    var skipActionMenuExpanded by remember { mutableStateOf(false) }
    var colorDialogRow by remember { mutableStateOf<SasayakiColorRow?>(null) }

    fun save(update: SasayakiSettingsUpdate) {
        scope.launch {
            repository.update(update)
        }
    }

    ReaderSheetTheme {
        SettingsDetailScaffold(
            state = settingsLoader.state,
            title = stringResource(R.string.sasayaki_title),
            onClose = onClose,
            onRetry = settingsLoader.retry,
            modifier = modifier,
        ) { innerPadding, loadedSettings ->
            Column(
                modifier = Modifier.fillMaxSize().padding(innerPadding)
                    .verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
            ) {
                ReaderSheetCard(verticalPadding = 8.dp, horizontalPadding = 0.dp) {
                    ReaderSheetSwitchRow(
                        label = stringResource(R.string.action_enable),
                        checked = loadedSettings.enabled,
                        onCheckedChange = { save { current -> current.copy(enabled = it) } },
                    )
                    if (loadedSettings.enabled) SasayakiStorageSwitch(loadedSettings, ::save)
                }
                if (loadedSettings.enabled) {
                    SharedReaderPlaybackSettings(
                        settings = loadedSettings,
                        onSettingsChange = ::save,
                        onColorRowClick = { colorDialogRow = it },
                        includeAudiobookControls = true,
                        skipActionMenuExpanded = skipActionMenuExpanded,
                        onSkipActionMenuExpandedChange = { skipActionMenuExpanded = it },
                    )
                }
                Text(
                    text = stringResource(R.string.sasayaki_settings_description),
                    color = hoshiSurfaces.muted,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
            }
        }
        val currentSettings = settings
        val currentColorDialogRow = colorDialogRow
        if (currentSettings != null && currentColorDialogRow != null) {
            ReaderColorPickerDialog(
                title = stringResource(currentColorDialogRow.labelRes),
                initialColor = currentColorDialogRow.color(currentSettings),
                defaultColor = currentColorDialogRow.defaultColor,
                onColorChange = { color ->
                    save { current -> currentColorDialogRow.updated(current, color) }
                    colorDialogRow = null
                },
                onDismiss = { colorDialogRow = null },
            )
        }
    }
}
