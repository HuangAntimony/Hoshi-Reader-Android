package moe.antimony.hoshi.features.tts

import androidx.compose.runtime.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import kotlinx.coroutines.launch
import moe.antimony.hoshi.R
import moe.antimony.hoshi.features.settings.SettingsSection
import moe.antimony.hoshi.ui.HoshiRemovalDialog

@Composable
internal fun TtsSourceConfiguration(
    source: TtsOnlineSource, config: TtsOnlineConfig, viewModel: TtsViewModel, settings: TtsSettings, onDismiss: () -> Unit,
) {
    val sample = stringResource(settings.sampleRes(dialogue = false))
    TtsProviderConfiguration(source, config,
        onTest = { region, key -> viewModel.testConfiguration(source, region, key, sample, settings.languageId) },
        onSave = { region, key -> viewModel.configure(source, region, key) }, onDismiss = onDismiss,
        onDelete = { viewModel.removeKey(source) })
}

@Composable
internal fun TtsProviderConfiguration(
    source: TtsOnlineSource, config: TtsOnlineConfig,
    onTest: suspend (String, String) -> TtsError?, onSave: suspend (String, String) -> TtsError?, onDismiss: () -> Unit,
    onDelete: suspend () -> TtsError?,
) {
    var region by remember(source) { mutableStateOf(config.region) }
    // Plaintext credentials stay out of saveable state; saved keys are never decrypted into the field.
    var apiKey by remember(source) { mutableStateOf("") }
    var busy by remember(source) { mutableStateOf(false) }
    var testing by remember(source) { mutableStateOf(false) }
    var failure by remember(source) { mutableStateOf<TtsError?>(null) }
    var tested by remember(source) { mutableStateOf(false) }
    var confirmDelete by remember(source) { mutableStateOf(false) }
    val regionReady = source != TtsOnlineSource.Azure || TtsAzureRegion.from(region) != null
    val scope = rememberCoroutineScope()
    TtsSourceForm(
        title = stringResource(source.labelRes),
        enabled = !busy && regionReady, testing = testing, verified = tested, failure = failure,
        onBack = onDismiss,
        onTest = { scope.launch {
            busy = true; testing = true; tested = false; failure = null
            try { failure = onTest(region, apiKey); tested = failure == null }
            finally { busy = false; testing = false }
        } },
        onSave = { scope.launch {
            busy = true; failure = null
            try { failure = onSave(region, apiKey); if (failure == null) { apiKey = ""; onDismiss() } }
            finally { busy = false }
        } },
    ) {
        if (source == TtsOnlineSource.Azure) {
            SettingsSection(footer = stringResource(R.string.tts_azure_region_hint)) {
                val regions = remember { TtsAzureRegion.entries.map { TtsChoiceOption(it.id, it.id) } }
                TtsChoice(stringResource(R.string.tts_azure_region),
                    regions.firstOrNull { it.id == region }?.label ?: stringResource(R.string.tts_azure_region_select),
                    region, regions, enabled = !busy, compact = true,
                ) { region = it; tested = false; failure = null }
            }
        }
        val hasKey = config.encryptedKey.isNotBlank()
        val keyHint = stringResource(if (hasKey) R.string.tts_key_saved_hint else R.string.tts_key_device_hint)
        SettingsSection(footer = keyHint + "\n" + stringResource(R.string.tts_cloud_credentials_hint)) {
            TtsSourceField(R.string.tts_api_key, apiKey, !busy, KeyboardType.Password) {
                apiKey = it; tested = false; failure = null
            }
            if (hasKey) TtsSourceDeleteRow(R.string.tts_delete_key, !busy) { confirmDelete = true }
        }
    }
    if (confirmDelete) HoshiRemovalDialog(
        title = stringResource(R.string.tts_delete_key_title),
        message = stringResource(R.string.tts_delete_key_message),
        onDismiss = { confirmDelete = false },
        enabled = !busy,
    ) {
        busy = true; tested = false; failure = null
        scope.launch {
            try { failure = onDelete(); if (failure == null) apiKey = "" }
            finally { busy = false }
        }
    }
}
