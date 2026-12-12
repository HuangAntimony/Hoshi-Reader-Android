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
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = SettingsPagePadding,
            verticalArrangement = Arrangement.spacedBy(SettingsGroupSpacing),
        ) {
            item {
                SettingsSection(title = stringResource(R.string.reader_behavior_volume_keys)) {
                    SettingsSwitchRow(
                        label = stringResource(ReaderBehaviorRow.VolumeKeysTurnPages.labelRes),
                        checked = settings.volumeKeysTurnPages,
                        onCheckedChange = {
                            onSettingsChange { current -> current.copy(volumeKeysTurnPages = it) }
                        },
                    )
                    SettingsSwitchRow(
                        label = stringResource(ReaderBehaviorRow.VolumeKeysNavigatePopupTerms.labelRes),
                        checked = settings.volumeKeysNavigatePopupTerms,
                        onCheckedChange = {
                            onSettingsChange { current -> current.copy(volumeKeysNavigatePopupTerms = it) }
                        },
                    )
                    readerBehaviorSasayakiRows().forEach { labelRes ->
                        SettingsSwitchRow(
                            label = stringResource(labelRes),
                            checked = settings.volumeKeysSeekSasayaki,
                            onCheckedChange = {
                                onSettingsChange { current -> current.copy(volumeKeysSeekSasayaki = it) }
                            },
                        )
                    }
                    SettingsSwitchRow(
                        label = stringResource(ReaderBehaviorRow.ReverseVolumeKeyDirection.labelRes),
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
                        label = stringResource(ReaderBehaviorRow.ExitReaderOnFirstBack.labelRes),
                        checked = settings.exitReaderOnFirstBack,
                        onCheckedChange = {
                            onSettingsChange { current -> current.copy(exitReaderOnFirstBack = it) }
                        },
                    )
                    SettingsSwitchRow(
                        label = stringResource(ReaderBehaviorRow.KeepScreenOn.labelRes),
                        checked = settings.keepScreenOnWhileReading,
                        onCheckedChange = {
                            onSettingsChange { current -> current.copy(keepScreenOnWhileReading = it) }
                        },
                    )
                    SettingsSwitchRow(
                        label = stringResource(ReaderBehaviorRow.LockCurrentOrientation.labelRes),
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
                        label = stringResource(ReaderBehaviorRow.OpenLastReadBookOnLaunch.labelRes),
                        checked = settings.openLastReadBookOnLaunch,
                        onCheckedChange = {
                            onSettingsChange { current -> current.copy(openLastReadBookOnLaunch = it) }
                        },
                    )
                    SettingsSwitchRow(
                        label = stringResource(ReaderBehaviorRow.AutomaticallyCheckForUpdates.labelRes),
                        checked = loadedUpdateSettings.autoCheckUpdates,
                        onCheckedChange = { enabled ->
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
                    )
                }
            }
        }
    }
}

internal fun readerBehaviorSasayakiRows(): List<Int> =
    listOf(ReaderBehaviorRow.VolumeKeysSeekSasayaki.labelRes)

internal fun readerBehaviorRows(): List<Int> = ReaderBehaviorRow.entries.map { it.labelRes }

private enum class ReaderBehaviorRow(val labelRes: Int) {
    VolumeKeysTurnPages(R.string.reader_behavior_volume_keys_turn_pages),
    VolumeKeysNavigatePopupTerms(R.string.reader_behavior_volume_keys_navigate_popup_terms),
    VolumeKeysSeekSasayaki(R.string.reader_behavior_volume_keys_seek_sasayaki),
    ReverseVolumeKeyDirection(R.string.reader_behavior_reverse_volume_key_direction),
    ExitReaderOnFirstBack(R.string.reader_behavior_exit_reader_on_first_back),
    KeepScreenOn(R.string.reader_behavior_keep_screen_on),
    LockCurrentOrientation(R.string.reader_behavior_lock_current_orientation),
    OpenLastReadBookOnLaunch(R.string.reader_behavior_open_last_read_book_on_launch),
    AutomaticallyCheckForUpdates(R.string.reader_behavior_auto_check_updates),
}
