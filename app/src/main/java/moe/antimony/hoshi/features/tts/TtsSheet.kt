package moe.antimony.hoshi.features.tts

import android.content.Intent
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.UUID
import moe.antimony.hoshi.ui.HoshiMenuChoice
import moe.antimony.hoshi.ui.HoshiVerticalMenu
import moe.antimony.hoshi.R
import moe.antimony.hoshi.features.reader.ReaderAudioPanelLayout
import moe.antimony.hoshi.features.reader.ReaderAudioPlayerCard
import moe.antimony.hoshi.features.reader.ReaderAudioTransport
import moe.antimony.hoshi.features.reader.ReaderBottomPanel
import moe.antimony.hoshi.features.reader.ReaderColorPickerDialog
import moe.antimony.hoshi.features.reader.ReaderSheetErrorMessage
import moe.antimony.hoshi.features.reader.ReaderSheetCard
import moe.antimony.hoshi.features.reader.ReaderSheetSwitchRow
import moe.antimony.hoshi.features.reader.ReaderSheetTabPager
import moe.antimony.hoshi.features.reader.readerSheetStyle
import moe.antimony.hoshi.features.sasayaki.SasayakiColorRow
import moe.antimony.hoshi.features.sasayaki.SharedReaderPlaybackSettings
import moe.antimony.hoshi.features.settings.SettingsContent
import moe.antimony.hoshi.features.settings.SettingsLoadState
import moe.antimony.hoshi.ui.HoshiAddButton
import moe.antimony.hoshi.ui.HoshiButton
import moe.antimony.hoshi.ui.asString
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode
import moe.antimony.hoshi.ui.theme.hoshiContainerBorder
import moe.antimony.hoshi.ui.theme.hoshiSurfaces

internal enum class TtsSettingsTab(@param:StringRes val titleRes: Int) {
    Voice(R.string.tts_tab_voice), Replacements(R.string.tts_tab_dictionary), Reading(R.string.settings_title),
}

@Composable
fun TtsSheet(
    viewModel: TtsViewModel,
    bookId: String,
    onStart: () -> Unit,
    onDismiss: () -> Unit,
) {
    ReaderBottomPanel(sheetStyle = readerSheetStyle(), onDismiss = onDismiss) {
        TtsPanel(viewModel, bookId, onStart, Modifier.fillMaxWidth().weight(1f))
    }
}

@Composable
internal fun TtsPanel(viewModel: TtsViewModel, bookId: String?, onStart: (() -> Unit)?, modifier: Modifier) {
    val state by viewModel.preferencesLoadState.collectAsStateWithLifecycle()
    SettingsContent(state, modifier, viewModel::retryPreferences) { preferences ->
        if (preferences.settings.enabled) TtsTabbedPanel(viewModel, bookId, onStart, modifier, preferences)
    }
}

@Composable
internal fun TtsTabbedPanel(
    viewModel: TtsViewModel,
    bookId: String?,
    onStart: (() -> Unit)?,
    modifier: Modifier,
    preferences: TtsPreferences,
    pager: PagerState = rememberPagerState { TtsSettingsTab.entries.size },
) {
    val readingSettingsState by viewModel.readingSettingsLoadState.collectAsStateWithLifecycle()
    val readingSettings = (readingSettingsState as? SettingsLoadState.Loaded)?.value
    var colorRow by remember { mutableStateOf<SasayakiColorRow?>(null) }
    val catalog by viewModel.catalog.collectAsStateWithLifecycle()
    val engines by viewModel.engines.collectAsStateWithLifecycle()
    val playback by viewModel.playback.state.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val catalogLoading by viewModel.catalogLoading.collectAsStateWithLifecycle()
    val preview by viewModel.previewState.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val readingError by viewModel.readingError.collectAsStateWithLifecycle()
    val tabs = TtsSettingsTab.entries
    var editor by remember { mutableStateOf<TtsWord?>(null) }
    var customEditor by remember { mutableStateOf<TtsCustomSource?>(null) }
    var configureSource by remember { mutableStateOf<TtsOnlineSource?>(null) }
    val context = LocalContext.current
    val sample = stringResource(preferences.settings.sampleRes())
    if (pager.settledPage == TtsSettingsTab.Voice.ordinal) {
        LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }
    }
    DisposableEffect(viewModel) { onDispose { viewModel.stopPreview() } }
    val tabContent: @Composable (TtsSettingsTab) -> Unit = { tab ->
        if (tab == TtsSettingsTab.Replacements) {
            TtsDictionaryList(
                words = preferences.words.filter { bookId == null || it.bookId == null || it.bookId == bookId },
                onAdd = { editor = TtsWord(UUID.randomUUID().toString(), "", "") },
                onEdit = { editor = it }, modifier = Modifier.fillMaxSize(),
            )
        } else if (tab == TtsSettingsTab.Reading) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 28.dp)) {
                SettingsContent(readingSettingsState, Modifier.fillMaxWidth().padding(20.dp), viewModel::retryReadingSettings) { settings ->
                    ReaderSheetCard(verticalPadding = 8.dp, horizontalPadding = 0.dp) {
                        ReaderSheetSwitchRow(stringResource(R.string.tts_use_ruby), preferences.settings.useRubyReadings,
                            onCheckedChange = viewModel::useRubyReadings)
                        ReaderSheetSwitchRow(
                            label = stringResource(R.string.tts_split_clauses),
                            checked = preferences.settings.splitAtClausePunctuation,
                            supportingText = stringResource(R.string.tts_split_clauses_hint),
                            onCheckedChange = { enabled ->
                                viewModel.settings(preferences.settings.languageId) { it.copy(splitAtClausePunctuation = enabled) }
                            },
                        )
                    }
                    SharedReaderPlaybackSettings(settings, viewModel::readingSettings, { colorRow = it })
                }
                readingError?.let { failure ->
                    ReaderSheetErrorMessage(failure.message.asString(), Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
                }
            }
        } else {
            val singleVoiceSample = stringResource(preferences.settings.sampleRes(dialogue = false))
            TtsVoiceSettings(preferences.settings, catalog, engines, busy, preview, error ?: playback.error,
                onSettings = { viewModel.settings(preferences.settings.languageId, it) },
                onPreview = { viewModel.preview(TtsSentence(0, 0, 0, sample), bookId, preferences) },
                onPreviewVoice = { id ->
                    val audition = preferences.copy(settings = preferences.settings.forVoice(id))
                    viewModel.preview(TtsSentence(0, 0, 0, singleVoiceSample), bookId, audition)
                }, onStopPreview = viewModel::stopPreview,
                onRetry = { viewModel.dismissError(); viewModel.refresh(force = true) }, onConfigure = { configureSource = it },
                onSystemSettings = {
                    try { context.startActivity(Intent("com.android.settings.TTS_SETTINGS")) }
                    catch (_: android.content.ActivityNotFoundException) { context.startActivity(Intent(android.provider.Settings.ACTION_SETTINGS)) }
                }, modifier = Modifier.fillMaxSize(), onCustom = { id ->
                    customEditor = preferences.settings.customSources.firstOrNull { it.id == id }
                        ?: TtsCustomSource("custom:${UUID.randomUUID()}")
                }, catalogLoading = catalogLoading)
        }
    }
    ReaderAudioPanelLayout(modifier, player = onStart?.let { start ->
        {
            TtsPlaybackControls(
                state = playback,
                busy = busy,
                onPrevious = { viewModel.stopPreview(); viewModel.playback.previous() },
                onNext = { viewModel.stopPreview(); viewModel.playback.next() },
                onRepeat = { viewModel.stopPreview(); viewModel.playback.repeat() },
                onToggle = {
                    viewModel.stopPreview()
                    when {
                        playback.playing -> viewModel.playback.pause()
                        playback.started -> viewModel.playback.play()
                        else -> start()
                    }
                },
            )
        }
    }) {
        ReaderSheetTabPager(
            tabs, pager, { it.titleRes },
            Modifier.padding(start = 20.dp, end = 20.dp, top = if (onStart == null) 12.dp else 0.dp, bottom = 10.dp),
            content = tabContent,
        )
    }
    customEditor?.let { source ->
        TtsCustomSourceEditor(source, preferences.settings.customSources.any { it.id == source.id },
            onTest = { draft, key, remove -> viewModel.testSource(draft, key, remove, sample, preferences.settings.languageId) },
            onSave = viewModel::saveSource, onDelete = { viewModel.deleteSource(source.id) }, onModels = viewModel::sourceModels,
            onDismiss = { customEditor = null }, selectedVoice = preferences.settings.routing(source.id).narration)
    }
    configureSource?.let { source ->
        TtsSourceConfigurationSheet(source, preferences.settings.online[source.id] ?: TtsOnlineConfig(), viewModel, preferences.settings) { configureSource = null }
    }
    colorRow?.let { row ->
        readingSettings?.let { settings ->
            ReaderColorPickerDialog(title = stringResource(row.labelRes), initialColor = row.color(settings),
                defaultColor = row.defaultColor,
                onColorChange = { viewModel.readingSettings { current -> row.updated(current, it) }; colorRow = null },
                onDismiss = { colorRow = null })
        }
    }
    editor?.let { word -> TtsWordEditor(viewModel, word, bookId ?: word.bookId, null, { editor = null }) }
}

@Composable
private fun TtsPlaybackControls(
    state: TtsPlaybackState, busy: Boolean,
    onPrevious: () -> Unit, onNext: () -> Unit, onRepeat: () -> Unit, onToggle: () -> Unit,
) {
    ReaderAudioPlayerCard {
        val hasTitle = state.title.isNotBlank()
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.RecordVoiceOver, null, Modifier.size(18.dp))
            Text(
                stringResource(R.string.tts_title),
                style = if (hasTitle) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleLarge,
            )
            if (state.preparing && LocalHoshiEInkMode.current) {
                Text(stringResource(R.string.loading), style = MaterialTheme.typography.labelMedium)
            }
        }
        if (hasTitle) {
            Text(
                text = state.title,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
        }
        if (state.canStart) {
            val sentence = state.sentence
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = sentence?.text.orEmpty(),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    minLines = 2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    if (state.started && sentence != null) {
                        IconButton(onClick = onRepeat) {
                            Icon(Icons.Rounded.Replay, stringResource(R.string.reader_restart_sentence))
                        }
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().padding(top = 10.dp), contentAlignment = Alignment.Center) {
            ReaderAudioTransport(
                playing = state.playing,
                preparing = state.preparing,
                previousIcon = Icons.Rounded.SkipPrevious,
                nextIcon = Icons.Rounded.SkipNext,
                previousLabel = stringResource(R.string.tts_previous_sentence),
                toggleLabel = stringResource(if (state.playing) R.string.tts_pause else R.string.tts_play),
                nextLabel = stringResource(R.string.tts_next_sentence),
                previousEnabled = state.started && state.hasPrevious,
                toggleEnabled = !busy && state.canStart,
                nextEnabled = state.started && state.hasNext,
                onPrevious = onPrevious,
                onToggle = onToggle,
                onNext = onNext,
            )
        }
    }
}

@Composable
private fun TtsDictionaryList(words: List<TtsWord>, onAdd: () -> Unit, onEdit: (TtsWord) -> Unit, modifier: Modifier) {
    LazyColumn(modifier.fillMaxWidth(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 28.dp)) {
        item {
            Row(
                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    stringResource(R.string.tts_dictionary),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                if (words.isNotEmpty()) {
                    HoshiAddButton(text = stringResource(R.string.tts_add_word), onClick = onAdd)
                }
            }
        }
        if (words.isEmpty()) item {
            Surface(
                modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge,
                color = hoshiSurfaces.group, border = hoshiContainerBorder(),
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.MenuBook, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.primary)
                    Text(stringResource(R.string.tts_dictionary_empty), style = MaterialTheme.typography.bodyMedium, color = hoshiSurfaces.muted)
                    HoshiButton(onClick = onAdd) { Text(stringResource(R.string.tts_add_word)) }
                }
            }
        }
        items(words, key = { it.id }) { word ->
            Surface(
                onClick = { onEdit(word) },
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                shape = MaterialTheme.shapes.medium,
                color = hoshiSurfaces.group,
                border = hoshiContainerBorder(),
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(word.surface, style = MaterialTheme.typography.titleMedium)
                        Text(word.replacement.ifBlank { stringResource(R.string.tts_replacement_deleted) }, style = MaterialTheme.typography.bodyMedium, color = hoshiSurfaces.muted)
                        if (word.regex) Text(stringResource(R.string.tts_regex_pattern), style = MaterialTheme.typography.labelSmall, color = hoshiSurfaces.muted)
                    }
                    Text(stringResource(if (word.bookId == null) R.string.tts_global else R.string.tts_book),
                        style = MaterialTheme.typography.labelMedium, color = hoshiSurfaces.muted)
                    Icon(Icons.Rounded.ChevronRight, null, Modifier.size(18.dp), tint = hoshiSurfaces.muted)
                }
            }
        }
    }
}

@Composable
internal fun TtsChoice(
    label: String, value: String, selected: String, choices: List<TtsChoiceOption>,
    supporting: String? = null, singleLine: Boolean = false, enabled: Boolean = true, compact: Boolean = false, onSelected: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val valueMaxWidth = (maxWidth * .65f - 32.dp).coerceAtLeast(0.dp)
        Row(Modifier.fillMaxWidth().clickable(enabled = enabled) { expanded = true }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Column(Modifier.widthIn(max = valueMaxWidth), verticalArrangement = Arrangement.spacedBy(3.dp), horizontalAlignment = Alignment.End) {
                Text(value, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.End,
                    maxLines = if (singleLine) 1 else 2,
                    overflow = if (singleLine) TextOverflow.MiddleEllipsis else TextOverflow.Ellipsis)
                supporting?.let { Text(it, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.End, color = hoshiSurfaces.muted) }
            }
            Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.ExpandMore, null, Modifier.size(20.dp), tint = hoshiSurfaces.muted)
                HoshiVerticalMenu(expanded, onDismissRequest = { expanded = false }, modifier = Modifier.widthIn(max = 320.dp)
                    .then(if (compact) Modifier.heightIn(max = 320.dp) else Modifier)) {
                    choices.forEachIndexed { index, choice ->
                        HoshiMenuChoice(
                            label = choice.label,
                            selected = choice.id == selected,
                            index = index,
                            count = choices.size,
                            supportingText = choice.supporting?.let { { Text(it) } },
                        ) {
                            expanded = false
                            onSelected(choice.id)
                        }
                    }
                }
            }
        }
    }
}

internal data class TtsChoiceOption(val id: String, val label: String, val supporting: String? = null)


internal fun TtsFailure.messageRes(): Int = when (this) {
    TtsFailure.PrivateHttp -> R.string.tts_private_http_error
    TtsFailure.Configuration -> R.string.tts_configuration_error
    TtsFailure.Authentication -> R.string.tts_authentication_error
    TtsFailure.RateLimited -> R.string.tts_rate_limit_error
    TtsFailure.Network -> R.string.tts_network_error
    TtsFailure.InvalidResponse -> R.string.tts_response_error
    TtsFailure.Storage -> R.string.tts_storage_error
    TtsFailure.NoEngine -> R.string.tts_no_engine
    TtsFailure.MissingLanguage -> R.string.tts_missing_language
    TtsFailure.EngineUnavailable -> R.string.tts_engine_unavailable
    TtsFailure.Timeout -> R.string.tts_timeout
    TtsFailure.EmptyText -> R.string.tts_empty_text
    TtsFailure.Synthesis, TtsFailure.AudioUnavailable -> R.string.tts_failed
}
