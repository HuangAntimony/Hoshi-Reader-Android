package moe.antimony.hoshi.features.tts

import moe.antimony.hoshi.ui.asString

import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import moe.antimony.hoshi.R
import moe.antimony.hoshi.features.reader.ReaderBottomPanel
import moe.antimony.hoshi.features.settings.SectionTitle
import moe.antimony.hoshi.features.settings.SettingsActionRow
import moe.antimony.hoshi.features.settings.SettingsGroup
import moe.antimony.hoshi.features.settings.SettingsGroupSpacing
import moe.antimony.hoshi.features.settings.SettingsItem
import moe.antimony.hoshi.features.settings.SettingsPageMargin
import moe.antimony.hoshi.features.settings.settingsItems
import moe.antimony.hoshi.ui.theme.hoshiSurfaces
import moe.antimony.hoshi.ui.HoshiLinearProgressIndicator
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode

internal enum class TtsSourceGroup(val labelRes: Int) {
    Device(R.string.tts_group_device), Online(R.string.tts_group_online), Cloud(R.string.tts_group_cloud), Custom(R.string.tts_group_custom), Other(R.string.tts_group_other)
}
internal data class TtsSourceChoice(val id: String, val title: String, val group: TtsSourceGroup, val protocol: TtsCustomProtocol? = null)

internal sealed interface TtsSourceEditor {
    data class Cloud(val provider: TtsOnlineSource) : TtsSourceEditor
    data class Custom(val source: TtsCustomSource) : TtsSourceEditor
}

@Composable
private fun TtsPickerHeader(title: String, onDismiss: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = SettingsPageMargin, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, null, tint = hoshiSurfaces.muted) }
    }
}

@Composable
internal fun TtsProviderPicker(
    choices: List<TtsSourceChoice>, selected: String, onSelected: (String) -> Unit,
    onConfigure: (TtsOnlineSource) -> Unit, onSystemSettings: () -> Unit, onDismiss: () -> Unit,
    onCustom: (String?) -> Unit = {},
    editor: (@Composable () -> Unit)? = null,
) {
    ReaderBottomPanel(onDismiss, allowHalfHeight = false) {
        val listState = rememberLazyListState()
        if (editor != null) {
            editor()
            return@ReaderBottomPanel
        }
        TtsPickerHeader(stringResource(R.string.tts_choose_source), onDismiss)
        LazyColumn(
            Modifier.fillMaxWidth().weight(1f).padding(horizontal = SettingsPageMargin),
            state = listState,
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            item(key = "system-settings") {
                SettingsGroup {
                    SettingsActionRow(
                        label = stringResource(R.string.tts_system_settings),
                        leadingContent = { Icon(Icons.Rounded.Settings, null) },
                        onClick = onSystemSettings,
                    )
                }
            }
            for (group in TtsSourceGroup.entries) {
                val entries = choices.filter { it.group == group }
                if (entries.isEmpty() && group != TtsSourceGroup.Custom) continue
                item(key = "group:$group") {
                    SectionTitle(stringResource(group.labelRes), Modifier.padding(top = SettingsGroupSpacing))
                }
                settingsItems(entries, key = { "provider:${it.id}" }) { choice, shapes ->
                    val source = TtsOnlineSource.from(choice.id)
                    val supporting = when {
                        choice.id.isBlank() -> R.string.tts_system_preferred
                        source?.needsKey == true -> R.string.tts_key_required
                        source != null -> R.string.tts_no_account
                        choice.group == TtsSourceGroup.Other -> R.string.tts_saved_source
                        else -> R.string.tts_installed_engine
                    }
                    TtsSelectionRow(
                        title = choice.title,
                        subtitle = stringResource(choice.protocol?.labelRes ?: supporting),
                        selected = choice.id == selected,
                        shapes = shapes,
                        onClick = { onSelected(choice.id) },
                        action = when {
                            choice.protocol != null -> ({
                                IconButton(onClick = { onCustom(choice.id) }) { Icon(Icons.Rounded.Edit, null) }
                            })
                            source?.needsKey == true -> ({
                                IconButton(onClick = { onConfigure(source) }) { Icon(Icons.Rounded.Settings, null) }
                            })
                            else -> null
                        },
                    )
                }
                if (group == TtsSourceGroup.Custom) item(key = "add-service") {
                    SettingsGroup(Modifier.padding(top = if (entries.isEmpty()) 0.dp else SettingsGroupSpacing)) {
                        SettingsActionRow(
                            label = stringResource(R.string.tts_add_service),
                            leadingContent = { Icon(Icons.Rounded.Add, null) },
                            onClick = { onCustom(null) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun TtsVoicePicker(
    title: String, voices: List<TtsVoiceInfo>, selected: String, busy: Boolean,
    failure: TtsError?, onSelected: (String) -> Unit, onPreviewVoice: (String) -> Unit,
    onRefresh: () -> Unit, onDismiss: () -> Unit,
) {
    val choices = voices.withSelectedVoice(selected)
    val missingSelection = choices.size > voices.size
    ReaderBottomPanel(onDismiss) {
        TtsPickerHeader(title, onDismiss)
        SettingsGroup(Modifier.padding(horizontal = SettingsPageMargin)) {
            SettingsActionRow(
                label = stringResource(R.string.tts_refresh_voices),
                enabled = !busy,
                leadingContent = { Icon(Icons.Rounded.Refresh, null) },
                onClick = onRefresh,
            )
        }
        if (busy) TtsCatalogLoading(Modifier.fillMaxWidth().padding(horizontal = SettingsPageMargin, vertical = 8.dp))
        LazyColumn(
            Modifier.fillMaxWidth().weight(1f).padding(horizontal = SettingsPageMargin),
            contentPadding = PaddingValues(top = SettingsGroupSpacing, bottom = 24.dp),
        ) {
            failure?.let { error ->
                item(key = "error") {
                    SelectionContainer {
                        Text(error.message.asString(), color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(SettingsPageMargin))
                    }
                }
            }
            settingsItems(
                count = choices.size + 1,
                key = { index -> if (index == 0) "automatic" else "voice:${choices[index - 1].id}" },
            ) { index, shapes ->
                val voice = choices.getOrNull(index - 1)
                val id = voice?.id.orEmpty()
                val label = voice?.label ?: stringResource(R.string.tts_system_default)
                val subtitle = when {
                    voice == null || (missingSelection && id == selected) -> null
                    label != id -> id
                    else -> stringResource(if (voice.network) R.string.tts_online else R.string.tts_offline)
                }
                TtsSelectionRow(label, subtitle, id == selected, shapes, onClick = { onSelected(id) }) {
                    IconButton(onClick = { onPreviewVoice(id) }) {
                        Icon(Icons.AutoMirrored.Rounded.VolumeUp, stringResource(R.string.tts_preview_named_voice, label))
                    }
                }
            }
        }
    }
}

internal fun List<TtsVoiceInfo>.withSelectedVoice(selected: String): List<TtsVoiceInfo> =
    if (selected.isBlank() || any { it.id == selected }) this else listOf(TtsVoiceInfo(selected, false)) + this

@Composable
private fun TtsSelectionRow(
    title: String,
    subtitle: String?,
    selected: Boolean,
    shapes: ListItemShapes,
    onClick: () -> Unit,
    action: (@Composable () -> Unit)? = null,
) {
    SettingsItem(
        shapes = shapes,
        onClick = onClick,
        leadingContent = { RadioButton(selected = selected, onClick = null) },
        headlineContent = { Text(title) },
        supportingContent = subtitle?.let { { Text(it) } },
        trailingContent = action,
    )
}

@Composable
internal fun TtsCatalogLoading(modifier: Modifier = Modifier) {
    if (LocalHoshiEInkMode.current) Text(stringResource(R.string.tts_loading_voices), modifier,
        style = MaterialTheme.typography.bodySmall, color = hoshiSurfaces.muted)
    else HoshiLinearProgressIndicator(modifier)
}
