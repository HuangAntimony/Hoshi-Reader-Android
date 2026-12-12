package moe.antimony.hoshi.features.tts

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import moe.antimony.hoshi.R
import moe.antimony.hoshi.features.settings.SettingsGroup
import moe.antimony.hoshi.features.settings.SettingsSection
import moe.antimony.hoshi.features.settings.SettingsSwitchRow
import moe.antimony.hoshi.ui.HoshiLoadingIndicator
import moe.antimony.hoshi.ui.HoshiMenuChoices
import moe.antimony.hoshi.ui.HoshiRemovalDialog
import moe.antimony.hoshi.ui.HoshiVerticalMenu

@Composable
internal fun TtsCustomSourceEditor(
    initial: TtsCustomSource, editing: Boolean,
    onTest: suspend (TtsCustomSource, String, Boolean) -> TtsError?,
    onSave: suspend (TtsCustomSource, String, Boolean) -> TtsError?,
    onDelete: suspend () -> TtsError?,
    onModels: suspend (TtsCustomSource, String, Boolean) -> List<String>,
    onDismiss: () -> Unit,
    selectedVoice: String = "",
) {
    var source by remember(initial.id) { mutableStateOf(initial) }
    var voiceIds by remember(initial.id) { mutableStateOf(initial.voiceIds.joinToString("\n")) }
    var key by remember(initial.id) { mutableStateOf("") }
    var removeKey by remember(initial.id) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<TtsError?>(null) }
    var verified by remember { mutableStateOf(false) }
    var models by remember { mutableStateOf<List<String>>(emptyList()) }
    var modelsLoaded by remember { mutableStateOf(false) }
    var modelsExpanded by remember { mutableStateOf(false) }
    var modelsLoading by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val update: (TtsCustomSource) -> Unit = { source = it; verified = false; failure = null }
    TtsSourceForm(
        title = stringResource(if (editing) R.string.tts_edit_service else R.string.tts_add_service),
        enabled = !busy, testing = testing, verified = verified, failure = failure,
        onBack = onDismiss,
        onTest = { scope.launch {
            busy = true; testing = true; failure = null; verified = false
            try { failure = onTest(source, key, removeKey); verified = failure == null }
            finally { busy = false; testing = false }
        } },
        onSave = { scope.launch {
            busy = true; failure = null
            try { failure = onSave(source, key, removeKey); if (failure == null) { key = ""; onDismiss() } }
            finally { busy = false }
        } },
    ) {
        val urlHint = if (source.protocol == TtsCustomProtocol.OpenAi) R.string.tts_service_url_openai else R.string.tts_service_url_vits
        SettingsSection(footer = stringResource(urlHint)) {
            TtsSourceField(R.string.tts_service_name, source.name, !busy) { update(source.copy(name = it)) }
            TtsChoice(stringResource(R.string.tts_service_protocol), stringResource(source.protocol.labelRes), source.protocol.name,
                TtsCustomProtocol.entries.map { TtsChoiceOption(it.name, stringResource(it.labelRes)) }, enabled = !busy) {
                if (!busy) {
                    val protocol = TtsCustomProtocol.valueOf(it)
                    if (protocol != source.protocol) {
                        update(source.copy(protocol = protocol, model = "", rate = 1f, preset = "", encryptedKey = "", voiceIds = emptyList()))
                        key = ""; removeKey = false; models = emptyList(); modelsLoaded = false; voiceIds = ""
                    }
                }
            }
            TtsSourceField(R.string.tts_service_url, source.baseUrl, !busy, KeyboardType.Uri) {
                update(source.copy(baseUrl = it)); modelsLoaded = false; models = emptyList()
            }
        }
        SettingsSection(footer = stringResource(R.string.tts_service_key_hint)) {
            TtsSourceField(R.string.tts_api_key, key, !busy, KeyboardType.Password) {
                key = it; removeKey = false; verified = false; failure = null
            }
            if (source.encryptedKey.isNotBlank()) {
                SettingsSwitchRow(stringResource(R.string.tts_service_clear_key), removeKey, enabled = !busy) {
                    removeKey = it; key = ""; verified = false; failure = null
                }
            }
        }
        if (source.protocol == TtsCustomProtocol.OpenAi) {
            SettingsSection(footer = stringResource(R.string.tts_service_voice_ids_hint)) {
                val modelHint = if (modelsLoaded && models.isEmpty()) stringResource(R.string.tts_service_no_models) else null
                TtsSourceField(R.string.tts_service_model, source.model, !busy, supportingText = modelHint, trailingIcon = {
                    Box {
                        IconButton(enabled = !busy, onClick = { scope.launch {
                            busy = true; modelsLoading = true; modelsLoaded = false; failure = null
                            try {
                                models = onModels(source, key, removeKey).map { it.trim() }.filter { it.isNotBlank() }.distinct()
                                modelsLoaded = true
                                modelsExpanded = models.isNotEmpty()
                            } catch (error: CancellationException) { throw error }
                            catch (error: Exception) { models = emptyList(); modelsLoaded = false; modelsExpanded = false; failure = error.toTtsError(TtsFailure.Network) }
                            finally { busy = false; modelsLoading = false }
                        } }) {
                            if (modelsLoading) HoshiLoadingIndicator(Modifier.size(20.dp))
                            else Icon(Icons.Rounded.ExpandMore, null)
                        }
                        HoshiVerticalMenu(modelsExpanded, onDismissRequest = { modelsExpanded = false }, modifier = Modifier.widthIn(max = 320.dp)) {
                            HoshiMenuChoices(
                                options = models,
                                selected = { it == source.model },
                                label = { it },
                            ) { model ->
                                modelsExpanded = false
                                update(source.copy(model = model))
                            }
                        }
                    }
                }) { update(source.copy(model = it)) }
                TtsSourceField(R.string.tts_service_voice_ids, voiceIds, !busy, multiline = true) {
                    voiceIds = it
                    update(source.copy(voiceIds = it.lineSequence().map { id -> id.trim() }.filter { id -> id.isNotEmpty() }.distinct().toList()))
                }
            }
        } else if (vitsSpeaker(selectedVoice.takeIf { source.protocol == initial.protocol }.orEmpty())?.first == "GPT-SOVITS") {
            SettingsSection(footer = stringResource(R.string.tts_service_preset_hint)) {
                TtsSourceField(R.string.tts_service_preset, source.preset, !busy) { update(source.copy(preset = it)) }
            }
        }
        if (editing) SettingsGroup {
            TtsSourceDeleteRow(R.string.tts_delete_service, !busy) { confirmDelete = true }
        }
    }
    if (confirmDelete) HoshiRemovalDialog(
        title = stringResource(R.string.tts_service_delete_title),
        message = stringResource(R.string.tts_service_delete_message, source.name),
        enabled = !busy, onDismiss = { confirmDelete = false },
    ) {
        scope.launch {
            busy = true
            try { failure = onDelete(); if (failure == null) onDismiss() } finally { busy = false }
        }
    }
}
