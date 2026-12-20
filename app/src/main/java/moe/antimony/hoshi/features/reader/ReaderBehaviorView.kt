package moe.antimony.hoshi.features.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.launch
import moe.antimony.hoshi.LocalHoshiUiDependencies
import moe.antimony.hoshi.R
import moe.antimony.hoshi.features.settings.SettingsLoadState
import moe.antimony.hoshi.features.settings.SettingsPagePadding
import moe.antimony.hoshi.features.settings.combineSettingsLoadStates
import moe.antimony.hoshi.features.settings.SettingsDetailScaffold
import moe.antimony.hoshi.features.settings.SettingsLoader
import moe.antimony.hoshi.features.update.UpdateSettings
import moe.antimony.hoshi.features.settings.SettingsGroupSpacing
import moe.antimony.hoshi.features.settings.SettingsSection
import moe.antimony.hoshi.features.settings.SettingsSwitchRow

@Composable
internal fun ReaderBehaviorScreen(
    updateSettingsLoader: SettingsLoader<UpdateSettings>,
    settings: SettingsLoadState<ReaderSettings>,
    onRetrySettings: () -> Unit,
    onSettingsChange: ((ReaderSettings) -> ReaderSettings) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val appContainer = LocalHoshiUiDependencies.current
    val scope = rememberCoroutineScope()
    SettingsDetailScaffold(
        state = combineSettingsLoadStates(settings, updateSettingsLoader.state) { reader, update -> reader to update },
        onRetry = {
            if (settings is SettingsLoadState.Failed) onRetrySettings()
            if (updateSettingsLoader.state is SettingsLoadState.Failed) updateSettingsLoader.retry()
        },
        title = stringResource(R.string.settings_behavior),
        onClose = onClose,
        modifier = modifier,
    ) { innerPadding, (settings, loadedUpdateSettings) ->
        ReaderBehaviorContent(
            settings = settings,
            autoCheckUpdates = loadedUpdateSettings.autoCheckUpdates,
            onSettingsChange = onSettingsChange,
            onAutoCheckUpdatesChange = { enabled ->
                scope.launch {
                    appContainer.updateSettingsRepository.update {
                        it.copy(autoCheckUpdates = enabled)
                    }
                    if (enabled) {
                        appContainer.updateScheduler.schedule()
                        appContainer.updateScheduler.scheduleImmediateCheck()
                    } else {
                        appContainer.updateScheduler.cancel()
                    }
                }
            },
            modifier = Modifier.fillMaxSize().padding(innerPadding),
        )
    }
}

@Composable
internal fun ReaderBehaviorContent(
    settings: ReaderSettings,
    autoCheckUpdates: Boolean,
    onSettingsChange: ((ReaderSettings) -> ReaderSettings) -> Unit,
    onAutoCheckUpdatesChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = SettingsPagePadding,
        verticalArrangement = Arrangement.spacedBy(SettingsGroupSpacing),
    ) {
        item {
            SettingsSection(title = stringResource(R.string.reader_behavior_volume_keys)) {
                SettingsSwitchRow(
                    label = stringResource(R.string.reader_behavior_volume_keys_turn_pages),
                    checked = settings.volumeKeysTurnPages,
                    onCheckedChange = {
                        onSettingsChange { current -> current.copy(volumeKeysTurnPages = it) }
                    },
                )
                SettingsSwitchRow(
                    label = stringResource(R.string.reader_behavior_volume_keys_navigate_popup_terms),
                    checked = settings.volumeKeysNavigatePopupTerms,
                    onCheckedChange = {
                        onSettingsChange { current -> current.copy(volumeKeysNavigatePopupTerms = it) }
                    },
                )
                SettingsSwitchRow(
                    label = stringResource(R.string.reader_behavior_volume_keys_navigate_library),
                    checked = settings.volumeKeysNavigateLibrary,
                    onCheckedChange = {
                        onSettingsChange { current -> current.copy(volumeKeysNavigateLibrary = it) }
                    },
                )
                SettingsSwitchRow(
                    label = stringResource(R.string.reader_behavior_volume_keys_seek_sasayaki),
                    checked = settings.volumeKeysSeekSasayaki,
                    onCheckedChange = {
                        onSettingsChange { current -> current.copy(volumeKeysSeekSasayaki = it) }
                    },
                )
                SettingsSwitchRow(
                    label = stringResource(R.string.reader_behavior_reverse_volume_key_direction),
                    checked = settings.reverseVolumeKeyDirection,
                    onCheckedChange = {
                        onSettingsChange { current -> current.copy(reverseVolumeKeyDirection = it) }
                    },
                )
            }
        }
        item {
            SettingsSection(title = stringResource(R.string.reader_behavior_reading)) {
                SettingsSwitchRow(
                    label = stringResource(R.string.reader_behavior_exit_reader_on_first_back),
                    checked = settings.exitReaderOnFirstBack,
                    onCheckedChange = {
                        onSettingsChange { current -> current.copy(exitReaderOnFirstBack = it) }
                    },
                )
                SettingsSwitchRow(
                    label = stringResource(R.string.reader_behavior_keep_screen_on),
                    checked = settings.keepScreenOnWhileReading,
                    onCheckedChange = {
                        onSettingsChange { current -> current.copy(keepScreenOnWhileReading = it) }
                    },
                )
                SettingsSwitchRow(
                    label = stringResource(R.string.reader_behavior_lock_current_orientation),
                    checked = settings.lockCurrentOrientation,
                    onCheckedChange = {
                        onSettingsChange { current -> current.copy(lockCurrentOrientation = it) }
                    },
                )
            }
        }
        item {
            SettingsSection(title = stringResource(R.string.reader_behavior_app)) {
                SettingsSwitchRow(
                    label = stringResource(R.string.reader_behavior_open_last_read_book_on_launch),
                    checked = settings.openLastReadBookOnLaunch,
                    onCheckedChange = {
                        onSettingsChange { current -> current.copy(openLastReadBookOnLaunch = it) }
                    },
                )
                SettingsSwitchRow(
                    label = stringResource(R.string.reader_behavior_auto_check_updates),
                    checked = autoCheckUpdates,
                    onCheckedChange = onAutoCheckUpdatesChange,
                )
            }
        }
    }
}
