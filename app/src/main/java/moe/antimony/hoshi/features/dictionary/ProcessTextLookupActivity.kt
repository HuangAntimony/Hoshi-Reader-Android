package moe.antimony.hoshi.features.dictionary

import androidx.core.graphics.drawable.toDrawable
import moe.antimony.hoshi.features.display.DisplayAccentSource
import moe.antimony.hoshi.features.reader.ReaderSettingsHostError
import moe.antimony.hoshi.features.reader.ReaderSettingsHostViewModel
import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.webkit.WebView
import android.widget.Toast
import androidx.compose.runtime.DisposableEffect
import moe.antimony.hoshi.ui.theme.HoshiWebView
import androidx.appcompat.app.AppCompatActivity
import moe.antimony.hoshi.ui.theme.SystemThemeObserver
import moe.antimony.hoshi.ui.theme.nativeThemeReady
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBars
import moe.antimony.hoshi.ui.theme.LocalHoshiDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.manhhao.hoshi.LookupResult
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import moe.antimony.hoshi.ProcessTextLookupRequest
import moe.antimony.hoshi.MainActivity
import moe.antimony.hoshi.R
import moe.antimony.hoshi.content.ContentLanguageProfile
import moe.antimony.hoshi.features.audio.AudioRequestHandler
import moe.antimony.hoshi.features.audio.AudioSettings
import moe.antimony.hoshi.features.audio.withLocalizedSourceNames
import moe.antimony.hoshi.features.audio.WordAudioPlayer
import moe.antimony.hoshi.features.anki.AnkiViewModel
import moe.antimony.hoshi.features.anki.withAnkiMiningContext
import moe.antimony.hoshi.features.anki.AnkiOperationErrorDialog
import moe.antimony.hoshi.features.anki.AnkiMiningContext
import moe.antimony.hoshi.features.reader.ReaderLookupPopupBridgeCallbackHolder
import moe.antimony.hoshi.features.reader.nextLookupPopupResultKey
import moe.antimony.hoshi.features.reader.ReaderLookupPopupBridgeCallbacks
import moe.antimony.hoshi.features.reader.ReaderLookupPopupBridgeMessage
import moe.antimony.hoshi.features.reader.ReaderLookupPopupFramePayload
import moe.antimony.hoshi.features.reader.RefreshAnkiPopupDuplicates
import moe.antimony.hoshi.features.reader.readerPopupAnkiDuplicatesJson
import moe.antimony.hoshi.features.reader.ReaderLookupPopupIframeSync
import moe.antimony.hoshi.features.reader.ReaderLookupPopupResourceHandler
import moe.antimony.hoshi.features.reader.ReaderLookupPopupViewport
import moe.antimony.hoshi.features.reader.ReaderLookupPopupWebBridge
import moe.antimony.hoshi.features.reader.ReaderPopupHistoryCounts
import moe.antimony.hoshi.features.reader.ReaderFontManager
import moe.antimony.hoshi.features.reader.ReaderSelectionData
import moe.antimony.hoshi.features.reader.ReaderSelectionRect
import moe.antimony.hoshi.features.reader.ReaderSettings
import moe.antimony.hoshi.features.reader.readerLookupPopupFramePayloads
import moe.antimony.hoshi.features.reader.readerLookupPopupIframeUrl
import moe.antimony.hoshi.features.reader.usesDarkInterface
import moe.antimony.hoshi.features.reader.usesDarkSystemBarIcons
import moe.antimony.hoshi.profiles.ProfileRepository
import moe.antimony.hoshi.ui.UiText
import moe.antimony.hoshi.ui.withErrorDetails
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import moe.antimony.hoshi.webview.applyHoshiWebViewSecurityDefaults
import kotlin.math.min

internal class ProcessTextLookupDependencies @Inject constructor(
    val audioRequestHandler: AudioRequestHandler,
    val searchRepository: DictionarySearchRepository,
    val readerFontManager: ReaderFontManager,
    val profileRepository: ProfileRepository,
    val lookupHistory: DictionaryLookupHistory,
)

@AndroidEntryPoint
class ProcessTextLookupActivity : AppCompatActivity() {
    @Inject internal lateinit var dependencies: ProcessTextLookupDependencies

    @Inject lateinit var systemThemeObserver: SystemThemeObserver

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val deepLinkRequest = DictionaryDeepLinkRequest.fromIntent(intent)
        val profileId = deepLinkRequest?.profileId
        val profile = profileId?.let(dependencies.profileRepository.state.value::profileById)
        if (profileId != null && profile == null) {
            Toast.makeText(this, R.string.external_lookup_missing_profile, Toast.LENGTH_LONG).show()
            finish()
            return
        }
        if (deepLinkRequest?.destination == DictionaryDeepLinkDestination.MainApp) {
            startActivity(
                Intent(this, MainActivity::class.java).apply {
                    action = OpenDictionaryLookupAction
                    putExtra(OpenDictionaryLookupTextExtra, deepLinkRequest.text)
                    putExtra(OpenDictionaryLookupProfileExtra, profileId)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                },
            )
            finish()
            return
        }
        val request = deepLinkRequest
            ?.takeIf { it.destination == DictionaryDeepLinkDestination.Overlay }
            ?.let { ProcessTextLookupRequest(query = it.text.trim()) }
            ?: ProcessTextLookupRequest.fromIntent(intent)
            ?: run {
            finish()
            return
        }

        // Recreating this overlay re-renders the same request; only a fresh request
        // enters persistent history, never its subsequent word/character redirects.
        if (savedInstanceState == null) dependencies.lookupHistory.record(request.query)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.setBackgroundDrawable(Color.TRANSPARENT.toDrawable())
        setFinishOnTouchOutside(true)

        setContent {
            val historyState by dependencies.lookupHistory.state.collectAsStateWithLifecycle()
            val settingsViewModel: ReaderSettingsHostViewModel = hiltViewModel()
            val settingsState by settingsViewModel.uiState.collectAsStateWithLifecycle()
            val loadedReaderSettings = settingsState.settings
            val profileState by dependencies.profileRepository.state.collectAsStateWithLifecycle()
            val systemDark by systemThemeObserver.dark.collectAsStateWithLifecycle()
            val nativeReady = nativeThemeReady(loadedReaderSettings?.displaySettings, systemDark)
            HoshiReaderTheme(
                systemDarkTheme = systemDark,
                darkTheme = loadedReaderSettings?.usesDarkInterface(systemDark) ?: systemDark,
                eInkMode = loadedReaderSettings?.eInkMode ?: false,
                useDarkSystemBarIcons = loadedReaderSettings?.usesDarkSystemBarIcons(systemDark) ?: !systemDark,
                accentSeed = loadedReaderSettings?.displaySettings?.takeIf { it.accentSource == DisplayAccentSource.Custom }?.accentSeed,
            ) {
                DictionaryLookupError(historyState.operationError, dependencies.lookupHistory::dismissOperationError)
                ReaderSettingsHostError(settingsState, settingsViewModel)
                if (loadedReaderSettings == null || !nativeReady) return@HoshiReaderTheme
                val repository = remember(profile) {
                    profile?.let(dependencies.searchRepository::forProfile) ?: dependencies.searchRepository
                }
                DisposableEffect(repository) {
                    onDispose { if (profile != null) repository.close() }
                }
                ProcessTextLookupOverlay(
                    query = request.query,
                    repository = repository,
                    readerSettings = loadedReaderSettings,
                    contentLanguageProfile = profile?.contentLanguageProfile ?: profileState.effectiveContentLanguageProfile,
                    dependencies = dependencies,
                    onClose = ::finish,
                )
            }
        }
    }
}

@Composable
private fun ProcessTextLookupOverlay(
    query: String,
    repository: DictionarySearchRepository,
    readerSettings: ReaderSettings,
    contentLanguageProfile: ContentLanguageProfile,
    dependencies: ProcessTextLookupDependencies,
    onClose: () -> Unit,
) {
    var popups by remember(query) { mutableStateOf<List<LookupPopupItem>>(emptyList()) }
    var popupHistories by remember(query) { mutableStateOf<Map<String, ReaderPopupHistoryCounts>>(emptyMap()) }
    var error by remember(query) { mutableStateOf<UiText?>(null) }
    var ankiOperationError by remember(query) { mutableStateOf<Throwable?>(null) }
    var ankiSynchronizationWarning by remember(query) { mutableStateOf<Throwable?>(null) }
    AnkiOperationErrorDialog(ankiOperationError) { ankiOperationError = null }
    AnkiOperationErrorDialog(ankiSynchronizationWarning, R.string.anki_sync_failed) { ankiSynchronizationWarning = null }
    var iframeHostWebView by remember { mutableStateOf<WebView?>(null) }
    val context = LocalContext.current
    val darkMode = LocalHoshiDarkTheme.current
    val density = LocalDensity.current
    val topInset = with(density) {
        WindowInsets.statusBars.getTop(this).toDp().value
    }
    val ankiViewModel: AnkiViewModel = hiltViewModel()
    val ankiUiState by ankiViewModel.popupUiState.collectAsStateWithLifecycle()
    RefreshAnkiPopupDuplicates(iframeHostWebView, ankiViewModel, ankiUiState.popupSettings.useAnkiConnect)
    val assets = remember(context) { LookupPopupAssets.load(context) }
    val fontLibraryState by dependencies.readerFontManager.libraryState.collectAsStateWithLifecycle()
    val fontFaceCss = remember(dependencies.readerFontManager, fontLibraryState.revision) {
        dependencies.readerFontManager.popupFontFaceCss()
    }
    val popupSettings = popups.firstOrNull()?.state
    val noAudioFoundText = stringResource(R.string.audio_no_audio_found)
    val audioLoadingText = stringResource(R.string.loading)
    val popupAudioSettings = (popupSettings?.audioSettings ?: AudioSettings()).withLocalizedSourceNames()
    val readerPopupIframeDocument = remember(
        popupAudioSettings,
        popupSettings?.dictionaryStyles,
        popupSettings?.dictionarySettings,
        contentLanguageProfile,
        readerSettings.popupSwipeThreshold,
        readerSettings.popupReducedMotionScrolling,
        readerSettings.popupReducedMotionScrollPercent,
        readerSettings.popupReducedMotionSwipeThreshold,
        readerSettings.popupScale,
        ankiUiState.popupSettings,
        fontFaceCss,
        noAudioFoundText,
        audioLoadingText,
    ) {
        LookupPopupHtml.renderIframeDocument(
            assets = null,
            assetVersion = assets.hashCode(),
            dictionaryStyles = popupSettings?.dictionaryStyles.orEmpty(),
            settings = popupSettings?.dictionarySettings ?: DictionarySettings(),
            swipeToDismiss = true,
            swipeThreshold = readerSettings.popupSwipeThreshold,
            reducedMotionScrolling = readerSettings.popupReducedMotionScrolling,
            reducedMotionScrollPercent = readerSettings.popupReducedMotionScrollPercent,
            reducedMotionSwipeThreshold = readerSettings.popupReducedMotionSwipeThreshold,
            audioSettings = popupAudioSettings,
            noAudioFoundText = noAudioFoundText,
            audioLoadingText = audioLoadingText,
            ankiSettings = ankiUiState.popupSettings,
            fontFaceCss = fontFaceCss,
            popupScale = readerSettings.popupScale,
            contentLanguageProfile = contentLanguageProfile,
        )
    }
    val currentReaderPopupIframeDocument = rememberUpdatedState(readerPopupIframeDocument)
    val readerPopupIframeUrl = remember(readerPopupIframeDocument) {
        readerLookupPopupIframeUrl(readerPopupIframeDocument.hashCode())
    }
    val readerPopupResourceHandler = remember(
        context,
        assets,
        dependencies.readerFontManager,
        dependencies.audioRequestHandler,
        repository,
    ) {
        ReaderLookupPopupResourceHandler(
            context = context.applicationContext,
            assets = assets,
            fontManager = dependencies.readerFontManager,
            audioRequestHandler = dependencies.audioRequestHandler,
            imageRequestHandler = DictionaryImageRequestHandler(repository::dictionaryMedia),
            iframeDocument = { currentReaderPopupIframeDocument.value },
        )
    }
    val readerPopupBridgeHolder = remember { ReaderLookupPopupBridgeCallbackHolder() }

    LaunchedEffect(query, contentLanguageProfile, repository) {
        runCatching {
            withContext(Dispatchers.IO) {
                repository.ensureLookupQueryReady()
                val dictionarySettings = repository.dictionarySettings.first().normalized()
                val audioSettings = repository.audioSettings.first()
                val styles = repository.dictionaryStyles()
                val results = repository.lookup(
                    query,
                    dictionarySettings.maxResults,
                    dictionarySettings.scanLength,
                    dictionarySettings.lookupOptions(),
                )
                processTextLookupRoot(
                    query = query,
                    results = results,
                    dictionaryStyles = styles,
                    dictionarySettings = dictionarySettings,
                    audioSettings = audioSettings,
                    readerSettings = readerSettings,
                    darkMode = darkMode,
                    contentLanguageProfile = contentLanguageProfile,
                )
            }
        }.onSuccess { popup ->
            popups = listOf(popup)
        }.onFailure {
            error = UiText.Resource(R.string.dictionary_lookup_failed).withErrorDetails(it)
        }
    }

    DictionaryLookupError(error, onClose)
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(ComposeColor.Transparent),
    ) {
        val viewport = ReaderLookupPopupViewport(
            width = maxWidth.value.toDouble(),
            height = maxHeight.value.toDouble(),
        )
        val themedPopups = popups.withLookupPopupVisualOptions(
            darkMode = darkMode,
            eInkMode = readerSettings.eInkMode,
            audioSettings = popupSettings?.audioSettings ?: AudioSettings(),
            popupScale = readerSettings.popupScale,
        )
        val displayedPopups = processTextLookupDisplayedPopups(
            popups = themedPopups,
            viewport = viewport,
            topInset = topInset.toDouble(),
        )
        val iframePayloads = processTextLookupFramePayloads(
            query = query,
            popups = displayedPopups,
            histories = popupHistories,
            viewport = viewport,
            iframeUrl = readerPopupIframeUrl,
        )
        fun setIframePopups(next: List<LookupPopupItem>) {
            val activeIds = next.mapTo(mutableSetOf()) { it.id }
            readerPopupBridgeHolder.discardLookupRedirectsExcept(activeIds)
            popupHistories = popupHistories.filterKeys(activeIds::contains)
            if (next.isEmpty()) {
                onClose()
            } else {
                popups = next
            }
        }
        fun popupIndex(popupId: String): Int =
            popups.indexOfFirst { it.id == popupId }

        fun popupById(popupId: String): LookupPopupItem? =
            popups.firstOrNull { it.id == popupId }

        fun replyIframeMessage(popupId: String, messageId: String, bodyJson: String) {
            iframeHostWebView?.evaluateJavascript(
                """
                    window.hoshiReaderPopupHost &&
                    window.hoshiReaderPopupHost.resolveMessage(${org.json.JSONObject.quote(popupId)}, ${org.json.JSONObject.quote(messageId)}, $bodyJson)
                """.trimIndent(),
                null,
            )
        }
        fun highlightIframeSelection(popupId: String, highlightCount: Int) {
            iframeHostWebView?.evaluateJavascript(
                """
                    window.hoshiReaderPopupHost &&
                    window.hoshiReaderPopupHost.highlightSelection(${org.json.JSONObject.quote(popupId)}, $highlightCount)
                """.trimIndent(),
                null,
            )
        }
        fun lookupChildPopup(selection: ReaderSelectionData): Pair<LookupPopupItem, Int>? =
            createLookupPopupItem(
                selection = selection,
                dictionaryStyles = popupSettings?.dictionaryStyles ?: repository.dictionaryStyles(),
                lookup = { text, maxResults, scanLength ->
                    repository.lookup(text, maxResults, scanLength, (popupSettings?.dictionarySettings ?: DictionarySettings()).lookupOptions())
                },
                options = LookupPopupOptions(
                    isVertical = false,
                    isFullWidth = false,
                    width = readerSettings.popupWidth,
                    height = readerSettings.popupHeight,
                    swipeToDismiss = true,
                    swipeThreshold = readerSettings.popupSwipeThreshold,
                    reducedMotionScrolling = readerSettings.popupReducedMotionScrolling,
                    reducedMotionScrollPercent = readerSettings.popupReducedMotionScrollPercent,
                    reducedMotionSwipeThreshold = readerSettings.popupReducedMotionSwipeThreshold,
                    popupScale = readerSettings.popupScale,
                    dictionarySettings = popupSettings?.dictionarySettings ?: DictionarySettings(),
                    topInset = topInset.toDouble(),
                    darkMode = darkMode,
                    eInkMode = readerSettings.eInkMode,
                    audioSettings = popupSettings?.audioSettings ?: AudioSettings(),
                    popupActionBar = false,
                    contentLanguageProfile = contentLanguageProfile,
                ),
            )
        fun handleReaderPopupBridgeMessage(message: ReaderLookupPopupBridgeMessage) {
            when (message) {
                is ReaderLookupPopupBridgeMessage.OpenLink -> context.openPopupExternalLink(message.url)
                is ReaderLookupPopupBridgeMessage.TapOutside -> {
                    val index = popupIndex(message.popupId).takeIf { it >= 0 } ?: return
                    setIframePopups(closeChildPopupsAndClearSelection(popups, index))
                }
                is ReaderLookupPopupBridgeMessage.SwipeDismiss -> {
                    val index = popupIndex(message.popupId).takeIf { it >= 0 } ?: return
                    if (index == 0) {
                        onClose()
                    } else {
                        setIframePopups(dismissPopupAt(popups, index))
                    }
                }
                is ReaderLookupPopupBridgeMessage.TextSelected -> {
                    val index = popupIndex(message.popupId).takeIf { it >= 0 } ?: return
                    val nextPopups = closeChildPopups(popups, index)
                    val lookup = lookupChildPopup(message.selection)
                    if (lookup == null) {
                        highlightIframeSelection(message.popupId, 0)
                    } else {
                        val (childPopup, highlightCount) = lookup
                        setIframePopups(nextPopups + childPopup)
                        highlightIframeSelection(message.popupId, highlightCount)
                    }
                }
                is ReaderLookupPopupBridgeMessage.PlayWordAudio -> {
                    WordAudioPlayer.get(context).play(message.url, message.mode)
                }
                is ReaderLookupPopupBridgeMessage.MineEntry -> {
                    val popup = popupById(message.popupId) ?: return
                    val messageId = message.messageId ?: return
                    val miningContext = repository.miningContext(popup.state.ankiContext)
                    ankiViewModel.mineEntryAsync(message.formatId, message.payloadJson, miningContext,
                        onError = { ankiOperationError = it }, onWarning = { ankiSynchronizationWarning = it }) { mined ->
                        replyIframeMessage(message.popupId, messageId, mined.toString())
                    }
                }
                is ReaderLookupPopupBridgeMessage.DuplicateCheck -> {
                    val messageId = message.messageId ?: return
                    val miningContext = popupById(message.popupId)?.state?.ankiContext ?: return
                    ankiViewModel.duplicateStatesAsync(message.valuesByHandlebar.withAnkiMiningContext(miningContext)) { states ->
                        replyIframeMessage(message.popupId, messageId, readerPopupAnkiDuplicatesJson(states))
                    }
                }
                is ReaderLookupPopupBridgeMessage.ShowNotes -> {
                    val messageId = message.messageId ?: return
                    val miningContext = popupById(message.popupId)?.state?.ankiContext ?: return
                    ankiViewModel.showNotesAsync(
                        message.formatId, message.valuesByHandlebar.withAnkiMiningContext(miningContext),
                        onError = { ankiOperationError = it },
                    ) { shown ->
                        replyIframeMessage(message.popupId, messageId, shown.toString())
                    }
                }
                is ReaderLookupPopupBridgeMessage.LookupRedirect -> {
                    val messageId = message.messageId ?: return
                    val popup = popupById(message.popupId)
                    if (popup?.resultKey != message.resultKey) {
                        replyIframeMessage(message.popupId, messageId, "null")
                        return
                    }
                    val settings = popup.state.dictionarySettings.normalized()
                    val results = repository.lookup(
                        message.query,
                        settings.maxResults,
                        settings.scanLength,
                        settings.lookupOptions(),
                    )
                    val first = results.firstOrNull()?.let(LookupPopupHtml::entryJsonString)
                    val resultKey = nextLookupPopupResultKey()
                    val response = readerPopupBridgeHolder.prepareLookupRedirect(message, results.size, first, resultKey) {
                        if (popupById(popup.id)?.resultKey != popup.resultKey) return@prepareLookupRedirect
                        setIframePopups(
                            popups.map { existing ->
                                if (existing.id == message.popupId) {
                                    processTextLookupRedirect(
                                        popup = existing,
                                        query = message.query,
                                        results = results,
                                        isRoot = popupIndex(message.popupId) == 0,
                                    ).copy(resultKey = resultKey, redirectFirstEntryJson = first)
                                } else {
                                    existing
                                }
                            },
                        )
                        val current = popupHistories[message.popupId] ?: ReaderPopupHistoryCounts()
                        popupHistories = popupHistories + (
                            message.popupId to current.copy(
                                backCount = current.backCount + 1,
                                forwardCount = 0,
                            )
                            )
                    }
                    replyIframeMessage(message.popupId, messageId, response)
                }
                is ReaderLookupPopupBridgeMessage.LookupRedirectCommitted -> readerPopupBridgeHolder.commitLookupRedirect(message)
                is ReaderLookupPopupBridgeMessage.KanjiRedirect -> {
                    val messageId = message.messageId ?: return
                    val result = repository.lookupKanji(message.kanji)
                    replyIframeMessage(
                        message.popupId,
                        messageId,
                        if (result.entries.isEmpty()) "null" else LookupPopupHtml.kanjiJsonString(result),
                    )
                }
                is ReaderLookupPopupBridgeMessage.KanjiRedirectCommitted -> {
                    if (popupById(message.popupId)?.resultKey != message.resultKey) return
                    val current = popupHistories[message.popupId] ?: ReaderPopupHistoryCounts()
                    popupHistories = popupHistories + (
                        message.popupId to current.copy(
                            backCount = current.backCount + 1,
                            forwardCount = 0,
                        )
                    )
                }
                is ReaderLookupPopupBridgeMessage.GetEntry -> {
                    val entryJson = popupById(message.popupId)?.takeIf { it.resultKey == message.resultKey }?.entryJson(message.index)
                    replyIframeMessage(
                        popupId = message.popupId,
                        messageId = message.messageId ?: return,
                        bodyJson = entryJson ?: "null",
                    )
                }
                is ReaderLookupPopupBridgeMessage.PopupScrolled -> {
                    val index = popupIndex(message.popupId).takeIf { it >= 0 } ?: return
                    setIframePopups(closeChildPopupsForScrolledParent(popups, index))
                }
                is ReaderLookupPopupBridgeMessage.HistoryNavigated -> {
                    if (popupById(message.popupId)?.resultKey != message.resultKey) return
                    popupHistories = popupHistories + (message.popupId to message.counts)
                }
                is ReaderLookupPopupBridgeMessage.SourceHistoryRestored -> {
                    if (popups.firstOrNull()?.let { it.id == message.popupId && it.resultKey == message.resultKey } == true) {
                        setIframePopups(
                            popups.map { popup ->
                                processTextRestoreSourceHistory(popup, message.sentenceOffset, popup.id == message.popupId)
                            },
                        )
                    }
                }
                is ReaderLookupPopupBridgeMessage.ContentReady,
                is ReaderLookupPopupBridgeMessage.ScrollState,
                is ReaderLookupPopupBridgeMessage.SasayakiReplayCue,
                is ReaderLookupPopupBridgeMessage.SasayakiTogglePlayback,
                is ReaderLookupPopupBridgeMessage.TtsReplaySentence,
                is ReaderLookupPopupBridgeMessage.TtsTogglePlayback,
                is ReaderLookupPopupBridgeMessage.TtsPlayForward,
                is ReaderLookupPopupBridgeMessage.SasayakiPlayForward,
                -> Unit
            }
        }
        readerPopupBridgeHolder.callbacks = ReaderLookupPopupBridgeCallbacks(::handleReaderPopupBridgeMessage)
        if (error == null) {
            ProcessTextLookupIframeHost(
                callbackHolder = readerPopupBridgeHolder,
                resourceHandler = readerPopupResourceHandler,
                onWebViewChanged = { iframeHostWebView = it },
                modifier = Modifier.fillMaxSize(),
            )
            ReaderLookupPopupIframeSync(
                webView = iframeHostWebView,
                payloads = iframePayloads,
                rootHighlight = null,
            )
        }
    }
}

internal fun processTextLookupDisplayedPopups(
    popups: List<LookupPopupItem>,
    viewport: ReaderLookupPopupViewport,
    topInset: Double,
): List<LookupPopupItem> =
    popups.mapIndexed { index, popup ->
        if (index != 0) {
            popup
        } else {
            val centeredSelection = popup.state.selection.copy(
                rect = ProcessTextLookupOverlayLayout.rootSelectionRect(
                    screenWidth = viewport.width,
                    screenHeight = viewport.height,
                    popupMaxWidth = popup.state.width.toDouble(),
                    popupMaxHeight = popup.state.height.toDouble(),
                    topInset = topInset,
                    bottomInset = popup.state.bottomInset,
                ),
            )
            popup.copy(
                state = popup.state.copy(
                    selection = centeredSelection,
                    topInset = topInset,
                ),
            )
        }
    }

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun ProcessTextLookupIframeHost(
    callbackHolder: ReaderLookupPopupBridgeCallbackHolder,
    resourceHandler: ReaderLookupPopupResourceHandler,
    onWebViewChanged: (WebView) -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentOnWebViewChanged = rememberUpdatedState(onWebViewChanged)
    AndroidView(
        modifier = modifier.fillMaxSize(),
        factory = { viewContext ->
            HoshiWebView(viewContext).apply {
                applyHoshiWebViewSecurityDefaults()
                isVerticalScrollBarEnabled = false
                isHorizontalScrollBarEnabled = false
                setBackgroundColor(android.graphics.Color.TRANSPARENT)
                ReaderLookupPopupWebBridge.install(this, callbackHolder)
                webViewClient = LookupPopupIframeWebViewClient(resourceHandler)
                loadDataWithBaseURL(
                    "https://appassets.androidplatform.net/process-text/iframe-host.html",
                    lookupPopupIframeHostHtml(dismissTopPopupOnOutsideTap = true),
                    "text/html",
                    "UTF-8",
                    null,
                )
                currentOnWebViewChanged.value(this)
            }
        },
        update = { webView ->
            webView.webViewClient = LookupPopupIframeWebViewClient(resourceHandler)
            currentOnWebViewChanged.value(webView)
        },
    )
}

internal fun processTextLookupRoot(
    query: String,
    results: List<LookupResult>,
    dictionaryStyles: Map<String, String>,
    dictionarySettings: DictionarySettings,
    audioSettings: AudioSettings,
    readerSettings: ReaderSettings,
    darkMode: Boolean,
    contentLanguageProfile: ContentLanguageProfile,
): LookupPopupItem {
    val selection = ReaderSelectionData(
        text = query,
        sentence = query,
        rect = ReaderSelectionRect(x = 0.0, y = 0.0, width = 1.0, height = 1.0),
        normalizedOffset = 0,
        sentenceOffset = 0,
    )
    return LookupPopupItem(
        state = LookupPopupState(
            selection = selection,
            results = results,
            dictionaryStyles = dictionaryStyles,
            dictionarySettings = dictionarySettings,
            isVertical = false,
            isFullWidth = false,
            width = readerSettings.popupWidth,
            height = readerSettings.popupHeight,
            swipeToDismiss = true,
            swipeThreshold = readerSettings.popupSwipeThreshold,
            reducedMotionScrolling = readerSettings.popupReducedMotionScrolling,
            reducedMotionScrollPercent = readerSettings.popupReducedMotionScrollPercent,
            reducedMotionSwipeThreshold = readerSettings.popupReducedMotionSwipeThreshold,
            popupScale = readerSettings.popupScale,
            topInset = 0.0,
            darkMode = darkMode,
            eInkMode = readerSettings.eInkMode,
            audioSettings = audioSettings,
            popupActionBar = false,
            contentLanguageProfile = contentLanguageProfile,
            ankiContext = AnkiMiningContext(sentence = query, sentenceOffset = 0),
        ),
    )
}

internal fun processTextLookupRedirect(
    popup: LookupPopupItem,
    query: String,
    results: List<LookupResult>,
    isRoot: Boolean,
): LookupPopupItem {
    if (results.isEmpty()) return popup
    val state = popup.state
    if (!isRoot) return popup.copy(state = state.copy(results = results))
    val originalSentence = state.selection.sentence
    val sentenceOffset = if (originalSentence.endsWith(query)) originalSentence.length - query.length else null
    return popup.copy(
        state = state.copy(
            results = results,
            selection = state.selection.copy(text = query, sentenceOffset = sentenceOffset),
            ankiContext = state.ankiContext.copy(sentence = originalSentence, sentenceOffset = sentenceOffset),
        ),
    )
}

internal fun processTextRestoreSourceHistory(
    popup: LookupPopupItem,
    sentenceOffset: Int?,
    isRoot: Boolean,
): LookupPopupItem {
    if (!isRoot) return popup
    val state = popup.state
    val sentence = state.selection.sentence
    if (sentenceOffset != null && sentenceOffset !in 0..sentence.length) return popup
    return popup.copy(
        state = state.copy(
            selection = state.selection.copy(
                text = sentenceOffset?.let(sentence::substring) ?: state.selection.text,
                sentenceOffset = sentenceOffset,
            ),
            ankiContext = state.ankiContext.copy(sentenceOffset = sentenceOffset),
        ),
    )
}

internal fun processTextLookupFramePayloads(
    query: String,
    popups: List<LookupPopupItem>,
    histories: Map<String, ReaderPopupHistoryCounts>,
    viewport: ReaderLookupPopupViewport,
    iframeUrl: String,
): List<ReaderLookupPopupFramePayload> = readerLookupPopupFramePayloads(
    popups = popups,
    histories = histories,
    viewport = viewport,
    sasayakiWasPaused = false,
    sasayakiIsPlaying = false,
    iframeUrl = iframeUrl,
    rootSelectionHighlight = null,
).mapIndexed { index, payload ->
    if (index == 0) payload.copy(
        sourceText = query,
        sourceSentenceOffset = popups[index].state.ankiContext.sentenceOffset,
    ) else payload
}

internal object ProcessTextLookupOverlayLayout {
    fun rootSelectionRect(
        screenWidth: Double,
        screenHeight: Double,
        popupMaxWidth: Double,
        popupMaxHeight: Double,
        topInset: Double,
        bottomInset: Double,
    ): ReaderSelectionRect {
        val popupWidth = min(screenWidth - ScreenBorderPadding * 2.0, popupMaxWidth)
        val popupHeight = min(screenHeight - ScreenBorderPadding * 2.0, popupMaxHeight)
        val availableHeight = screenHeight - topInset - bottomInset
        val safeCenterY = topInset + availableHeight / 2.0
        return ReaderSelectionRect(
            x = screenWidth / 2.0 - popupWidth / 2.0,
            y = safeCenterY - popupHeight / 2.0 - PopupPadding - SyntheticSelectionSize,
            width = SyntheticSelectionSize,
            height = SyntheticSelectionSize,
        )
    }

    private const val PopupPadding = 4.0
    private const val ScreenBorderPadding = 6.0
    private const val SyntheticSelectionSize = 1.0
}
