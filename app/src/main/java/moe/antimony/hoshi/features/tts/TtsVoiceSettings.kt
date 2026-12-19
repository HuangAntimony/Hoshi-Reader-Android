package moe.antimony.hoshi.features.tts

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.util.UUID
import moe.antimony.hoshi.R
import moe.antimony.hoshi.features.reader.ReaderSheetErrorMessage
import moe.antimony.hoshi.features.reader.ReaderSheetSliderRow
import moe.antimony.hoshi.features.reader.ReaderAudioSettingsGroup
import moe.antimony.hoshi.ui.HoshiButton
import moe.antimony.hoshi.ui.asString
import moe.antimony.hoshi.ui.theme.hoshiSurfaces
import moe.antimony.hoshi.features.settings.SettingsPageMargin
import moe.antimony.hoshi.features.settings.SettingsSwitchRow
import moe.antimony.hoshi.ui.HoshiLoadingIndicator
import moe.antimony.hoshi.features.settings.SettingsItem

@Composable
internal fun TtsVoiceSettings(
    settings: TtsSettings, catalog: TtsCatalog?, engines: List<TtsEngineInfo>, busy: Boolean,
    preview: TtsPreviewState, failure: TtsError?, onSettings: (TtsSettingsUpdate) -> Unit,
    onPreview: () -> Unit, onPreviewVoice: (String) -> Unit, onStopPreview: () -> Unit, onRetry: () -> Unit,
    editorContent: @Composable (TtsSourceEditor, onBack: () -> Unit) -> Unit,
    onSystemSettings: () -> Unit, modifier: Modifier = Modifier,
    catalogLoading: Boolean = busy && preview == TtsPreviewState.Idle,
) {
    var sourcePicker by remember(settings.languageId) { mutableStateOf(false) }
    var editor by remember(settings.languageId) { mutableStateOf<TtsSourceEditor?>(null) }
    var voicePicker by remember(settings.languageId, settings.engine) { mutableStateOf<TtsTextRole?>(null) }
    val edit: (TtsSourceSettingsUpdate) -> Unit = { onSettings(settings.sourceEdit(it)) }
    val routing = settings.routing()
    val source = TtsOnlineSource.from(settings.engine)
    val custom = settings.customSource()
    val automatic = stringResource(R.string.tts_system_default)
    val sourceTitle = if (settings.engine.isBlank()) {
        engines.firstOrNull { it.id == catalog?.selectedEngine }?.label ?: automatic
    } else {
        engines.firstOrNull { it.id == settings.engine }?.label
            ?: source?.let { stringResource(it.labelRes) }
            ?: custom?.name
            ?: settings.engine
    }
    val voices = catalog?.voices.orEmpty()
    val voice = if (settings.voice.isBlank()) voices.firstOrNull() else voices.firstOrNull { it.id == settings.voice }
    val voiceTitle = if (settings.voice.isBlank()) automatic else voice?.label ?: settings.voice
    val connection = when {
        voice?.network == true -> stringResource(R.string.tts_online)
        voice != null -> stringResource(R.string.tts_offline)
        else -> null
    }
    val dialogueVoice = if (routing.dialogue.isBlank()) voices.firstOrNull() else voices.firstOrNull { it.id == routing.dialogue }
    val dialogueConnection = dialogueVoice?.let { stringResource(if (it.network) R.string.tts_online else R.string.tts_offline) }
    Column(modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
            val language = moe.antimony.hoshi.content.ContentLanguageProfile.fromDictionaryLanguageId(settings.languageId)
                ?: moe.antimony.hoshi.content.ContentLanguageProfile.Default
            ReaderAudioSettingsGroup(stringResource(R.string.tts_profile_language, stringResource(language.displayNameRes))) {
                TtsCurrentVoiceRow(stringResource(R.string.tts_source), sourceTitle, null, Icons.Rounded.GraphicEq) { sourcePicker = true }
                SettingsSwitchRow(stringResource(R.string.tts_dialogue_routing), routing.enabled, onCheckedChange = { enabled ->
                    edit { it.withRouting(it.routing.copy(enabled = enabled)) }
                })
                TtsCurrentVoiceRow(stringResource(if (routing.enabled) R.string.tts_narration_voice else R.string.tts_voice), voiceTitle, connection) {
                    voicePicker = TtsTextRole.Narration
                }
                if (routing.enabled) {
                    TtsCurrentVoiceRow(stringResource(R.string.tts_dialogue_voice), if (routing.dialogue.isBlank()) automatic else dialogueVoice?.label ?: routing.dialogue,
                        dialogueConnection) { voicePicker = TtsTextRole.Dialogue }
                }
            }
            if (busy && preview == TtsPreviewState.Idle) TtsCatalogLoading(Modifier.fillMaxWidth().padding(horizontal = SettingsPageMargin, vertical = 4.dp))
            failure?.let {
                Column(Modifier.padding(horizontal = SettingsPageMargin, vertical = 8.dp)) {
                    ReaderSheetErrorMessage(it.message.asString())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (custom != null) TextButton(onClick = { editor = TtsSourceEditor.Custom(custom) }) { Text(stringResource(R.string.tts_configure_source)) }
                        if (source?.needsKey == true) TextButton(onClick = { editor = TtsSourceEditor.Cloud(source) }) { Text(stringResource(R.string.tts_configure_source)) }
                        TextButton(onClick = onRetry, enabled = !busy) { Text(stringResource(R.string.tts_retry)) }
                    }
                }
            }
            key(settings.languageId, settings.engine) {
                ReaderAudioSettingsGroup {
                    var rate by remember(settings.rate) { mutableFloatStateOf(settings.rate) }
                    if (source == TtsOnlineSource.GoogleTranslate) {
                        TtsChoice(stringResource(R.string.tts_rate_label), stringResource(if (rate < 1f) R.string.tts_rate_slow else R.string.tts_rate_normal),
                            if (rate < 1f) "slow" else "normal",
                            listOf(TtsChoiceOption("normal", stringResource(R.string.tts_rate_normal)), TtsChoiceOption("slow", stringResource(R.string.tts_rate_slow))),
                        ) { value -> edit { it.copy(rate = if (value == "slow") .5f else 1f) } }
                    } else if (settings.supportsSharedRate(voices)) {
                        val range = custom?.rateRange ?: (if (source == TtsOnlineSource.GoogleCloud) .25f else .5f)..(if (source == TtsOnlineSource.GoogleCloud || source?.usesAzureRest == true) 2f else 3f)
                        ReaderSheetSliderRow(stringResource(R.string.tts_rate_label), stringResource(R.string.tts_rate_value, rate), rate, range,
                            steps = if (custom != null) ((range.endInclusive - range.start) * 20).toInt() - 1 else when (source) { TtsOnlineSource.GoogleCloud -> 34; TtsOnlineSource.Azure, TtsOnlineSource.MicrosoftTranslator -> 29; else -> 49 },
                            onValueChange = { rate = it }, onValueChangeFinished = { val value = rate; edit { it.copy(rate = value) } })
                    }
                    var playbackRate by remember(settings.playbackRate) { mutableFloatStateOf(settings.playbackRate) }
                    ReaderSheetSliderRow(stringResource(R.string.tts_playback_rate), stringResource(R.string.tts_rate_value, playbackRate),
                        playbackRate, ttsPlaybackRateRange, steps = 49, onValueChange = { playbackRate = it },
                        onValueChangeFinished = { val value = playbackRate; edit { it.copy(playbackRate = value) } })
                    settings.sharedPitchRange(voices)?.let { range ->
                        var pitch by remember(settings.pitch) { mutableFloatStateOf(settings.pitch) }
                        ReaderSheetSliderRow(stringResource(R.string.tts_pitch), pitchLabel(source, pitch.toInt()), pitch, range,
                            steps = (range.endInclusive - range.start).toInt() - 1, onValueChange = { pitch = it },
                            onValueChangeFinished = { val value = pitch; edit { it.copy(pitch = value) } })
                    }
                }
                ReaderAudioSettingsGroup { TtsSynthesisControls(settings, settings.sharedVoice(voices), edit) }
            }
            source?.let {
                Text(stringResource(if (it.needsKey) R.string.tts_cloud_source_hint else R.string.tts_unofficial_hint),
                    style = MaterialTheme.typography.bodySmall, color = hoshiSurfaces.muted, modifier = Modifier.padding(horizontal = SettingsPageMargin))
            }
        }
        HorizontalDivider(color = hoshiSurfaces.divider)
        Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = SettingsPageMargin, vertical = 12.dp)) {
            HoshiButton(onClick = if (preview == TtsPreviewState.Idle) onPreview else onStopPreview,
                enabled = preview != TtsPreviewState.Idle || !busy,
                modifier = Modifier.fillMaxWidth().height(48.dp)) {
                if (preview == TtsPreviewState.Preparing) HoshiLoadingIndicator(Modifier.size(18.dp), color = LocalContentColor.current)
                else Icon(if (preview == TtsPreviewState.Playing) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.VolumeUp, null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(if (preview == TtsPreviewState.Idle) R.string.tts_preview_voice else R.string.tts_stop_preview))
            }
        }
    }
    // A configuration opened from an error has no picker to return to.
    if (sourcePicker || editor != null) {
        val choices = buildList {
            add(TtsSourceChoice("", automatic, TtsSourceGroup.Device))
            engines.forEach { add(TtsSourceChoice(it.id, it.label, TtsSourceGroup.Device)) }
            TtsOnlineSource.entries.forEach {
                val group = if (it.needsKey) TtsSourceGroup.Cloud else TtsSourceGroup.Online
                add(TtsSourceChoice(it.id, stringResource(it.labelRes), group))
            }
            settings.customSources.forEach { add(TtsSourceChoice(it.id, it.name, TtsSourceGroup.Custom, it.protocol)) }
            if (settings.engine.isNotBlank() && none { it.id == settings.engine }) {
                add(TtsSourceChoice(settings.engine, settings.engine, TtsSourceGroup.Other))
            }
        }
        TtsProviderPicker(
            choices = choices,
            selected = settings.engine,
            onSelected = { id ->
                sourcePicker = false
                onSettings { current ->
                    if (id.startsWith("custom:") && current.customSource(id) == null) current
                    else current.selectSource(id)
                }
            },
            onConfigure = { editor = TtsSourceEditor.Cloud(it) },
            onCustom = { id ->
                val draft = settings.customSources.firstOrNull { it.id == id } ?: TtsCustomSource("custom:${UUID.randomUUID()}")
                editor = TtsSourceEditor.Custom(draft)
            },
            onSystemSettings = { sourcePicker = false; onSystemSettings() },
            onDismiss = { editor = null; sourcePicker = false },
            editor = editor?.let { current -> { editorContent(current) { editor = null } } },
        )
    }
    voicePicker?.let { role -> TtsVoicePicker(sourceTitle, voices, if (role == TtsTextRole.Narration) settings.voice else routing.dialogue, catalogLoading, failure,
        onSelected = { id ->
            voicePicker = null
            edit { current ->
                current.withRouting(if (role == TtsTextRole.Dialogue) current.routing.copy(dialogue = id)
                    else current.routing.copy(narration = id))
            }
        }, onPreviewVoice = onPreviewVoice, onRefresh = onRetry, onDismiss = { voicePicker = null }) }
}

@Composable
private fun TtsCurrentVoiceRow(
    label: String,
    value: String,
    status: String?,
    icon: ImageVector = Icons.Rounded.RecordVoiceOver,
    onClick: () -> Unit,
) {
    SettingsItem(
        headlineContent = { Text(if (status == null) label else stringResource(R.string.tts_voice_status, label, status)) },
        supportingContent = { Text(value) },
        leadingContent = { Icon(icon, null) },
        onClick = onClick,
    )
}

@Composable
private fun pitchLabel(source: TtsOnlineSource?, value: Int): String = stringResource(when {
    source == TtsOnlineSource.Edge && value == 0 -> R.string.tts_pitch_zero_hz
    source == TtsOnlineSource.Edge -> R.string.tts_pitch_hz
    value == 0 -> R.string.tts_pitch_zero
    else -> R.string.tts_pitch_short
}, value)
