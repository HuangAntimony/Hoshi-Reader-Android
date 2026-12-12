package moe.antimony.hoshi.features.tts

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.antimony.hoshi.R
import moe.antimony.hoshi.features.reader.ReaderSheetErrorMessage
import moe.antimony.hoshi.features.reader.ReaderAudioSettingsGroup
import moe.antimony.hoshi.features.reader.ReaderSheetTheme
import moe.antimony.hoshi.features.settings.SettingsDetailScaffold
import moe.antimony.hoshi.ui.asString
import moe.antimony.hoshi.features.settings.SettingsPageMargin
import moe.antimony.hoshi.features.settings.SettingsSwitchRow

@Composable
internal fun TtsSettingsView(
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TtsViewModel = hiltViewModel(),
    initialTab: TtsSettingsTab = TtsSettingsTab.Voice,
) {
    val state by viewModel.preferencesLoadState.collectAsStateWithLifecycle()
    val error by viewModel.toggleError.collectAsStateWithLifecycle()
    ReaderSheetTheme {
        SettingsDetailScaffold(state = state, title = stringResource(R.string.tts_title), onClose = onClose,
            onRetry = viewModel::retryPreferences, modifier = modifier) { padding, preferences ->
            val pager = rememberPagerState(initialPage = initialTab.ordinal) { TtsSettingsTab.entries.size }
            Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
                ReaderAudioSettingsGroup {
                    SettingsSwitchRow(
                        label = stringResource(R.string.tts_enabled),
                        checked = preferences.settings.enabled,
                        onCheckedChange = viewModel::enabled,
                    )
                }
                error?.let { ReaderSheetErrorMessage(it.message.asString(), Modifier.padding(horizontal = SettingsPageMargin)) }
                if (preferences.settings.enabled) {
                    TtsTabbedPanel(
                        viewModel = viewModel,
                        bookId = null,
                        onStart = null,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        preferences = preferences,
                        pager = pager,
                    )
                }
            }
        }
    }
}
