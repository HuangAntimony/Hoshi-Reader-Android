package moe.antimony.hoshi.features.dictionary

import moe.antimony.hoshi.navigation.MainTabScaffold
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode
import moe.antimony.hoshi.ui.theme.hoshiSurfaces
import moe.antimony.hoshi.ui.theme.hoshiContainerBorder
import android.annotation.SuppressLint
import android.view.MotionEvent
import android.webkit.WebView
import android.widget.Toast
import moe.antimony.hoshi.ui.theme.HoshiWebView
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.Modifier
import moe.antimony.hoshi.ui.theme.LocalHoshiDarkTheme
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.antimony.hoshi.LocalHoshiUiDependencies
import moe.antimony.hoshi.R
import moe.antimony.hoshi.content.ContentLanguageProfile
import moe.antimony.hoshi.features.audio.AudioSettings
import moe.antimony.hoshi.features.audio.withLocalizedSourceNames
import moe.antimony.hoshi.features.audio.WordAudioPlayer
import moe.antimony.hoshi.features.anki.AnkiViewModel
import moe.antimony.hoshi.features.anki.withAnkiMiningContext
import moe.antimony.hoshi.features.anki.AnkiOperationErrorDialog
import moe.antimony.hoshi.features.reader.ReaderLookupPopupBridgeCallbackHolder
import moe.antimony.hoshi.features.reader.nextLookupPopupResultKey
import moe.antimony.hoshi.features.reader.ReaderLookupPopupBridgeCallbacks
import moe.antimony.hoshi.features.reader.ReaderLookupPopupBridgeMessage
import moe.antimony.hoshi.features.reader.RefreshAnkiPopupDuplicates
import moe.antimony.hoshi.features.reader.readerPopupAnkiDuplicatesJson
import moe.antimony.hoshi.features.reader.ReaderLookupPopupFramePayload
import moe.antimony.hoshi.features.reader.ReaderLookupPopupIframeSync
import moe.antimony.hoshi.features.reader.ReaderLookupPopupResourceHandler
import moe.antimony.hoshi.features.reader.ReaderLookupPopupWebBridge
import moe.antimony.hoshi.features.reader.ReaderLookupPopupViewport
import moe.antimony.hoshi.features.reader.ReaderPopupHistoryCounts
import moe.antimony.hoshi.features.reader.ReaderSettings
import moe.antimony.hoshi.features.reader.androidPixelsToCssPixels
import moe.antimony.hoshi.features.reader.readerLookupPopupIframeUrl
import moe.antimony.hoshi.navigation.LocalMainShellLayoutSpec
import moe.antimony.hoshi.profiles.ProfileState
import moe.antimony.hoshi.ui.HoshiSearchField
import moe.antimony.hoshi.ui.asString
import moe.antimony.hoshi.ui.rememberSyncedTextFieldState
import moe.antimony.hoshi.webview.applyHoshiWebViewSecurityDefaults
import org.json.JSONObject.quote
import kotlin.math.abs

private const val DictionaryPopupTopInset = 118.0
private const val DictionaryPopupBottomInset = 0.0
private val DictionaryPullResetThreshold = DictionaryPullResetTriggerDistanceDp.dp

internal enum class DictionaryExternalLookupFocus {
    Request,
    Clear,
}

internal fun dictionaryExternalLookupFocus(query: String): DictionaryExternalLookupFocus =
    if (query.isBlank()) DictionaryExternalLookupFocus.Request else DictionaryExternalLookupFocus.Clear

internal fun dictionarySearchTextStyle(
    baseStyle: TextStyle,
    color: Color,
    contentLanguageProfile: ContentLanguageProfile = ContentLanguageProfile.Default,
): TextStyle = baseStyle.copy(
    color = color,
    localeList = LocaleList(Locale(contentLanguageProfile.composeLocaleTag)),
)

internal fun dictionarySearchPopupOptions(
    readerSettings: ReaderSettings,
    dictionarySettings: DictionarySettings,
    darkMode: Boolean,
    audioSettings: AudioSettings,
    contentLanguageProfile: ContentLanguageProfile = ContentLanguageProfile.Default,
    topInset: Double = DictionaryPopupTopInset,
): LookupPopupOptions = LookupPopupOptions(
    isVertical = false,
    isFullWidth = false,
    width = readerSettings.popupWidth,
    height = readerSettings.popupHeight,
    swipeToDismiss = readerSettings.popupSwipeToDismiss,
    swipeThreshold = readerSettings.popupSwipeThreshold,
    reducedMotionScrolling = readerSettings.popupReducedMotionScrolling,
    reducedMotionScrollPercent = readerSettings.popupReducedMotionScrollPercent,
    reducedMotionSwipeThreshold = readerSettings.popupReducedMotionSwipeThreshold,
    popupScale = readerSettings.popupScale,
    popupActionBar = false,
    topInset = topInset,
    bottomInset = DictionaryPopupBottomInset,
    dictionarySettings = dictionarySettings,
    darkMode = darkMode,
    eInkMode = readerSettings.eInkMode,
    audioSettings = audioSettings,
    contentLanguageProfile = contentLanguageProfile,
)

@Composable
internal fun DictionarySearchView(
    session: DictionarySearchSession,
    isActive: Boolean,
    readerSettings: ReaderSettings,
    profileState: ProfileState,
    modifier: Modifier = Modifier,
    focusRequestKey: Int = 0,
    pendingLookupRequest: PendingDictionaryLookupRequest? = null,
    onPendingLookupConsumed: () -> Unit = {},
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val appContainer = LocalHoshiUiDependencies.current
    val assets = remember(context) { LookupPopupAssets.load(context) }
    val searchViewModel: DictionarySearchViewModel = hiltViewModel()
    val ankiViewModel: AnkiViewModel = hiltViewModel()
    val uiState by rememberDictionarySearchState(session, searchViewModel)
    val historyState by searchViewModel.historyState.collectAsStateWithLifecycle()
    if (isActive) DictionaryLookupError(historyState.operationError, searchViewModel::dismissHistoryError)
    val ankiUiState by ankiViewModel.popupUiState.collectAsStateWithLifecycle()
    var ankiOperationError by remember { mutableStateOf<Throwable?>(null) }
    var ankiSynchronizationWarning by remember { mutableStateOf<Throwable?>(null) }
    AnkiOperationErrorDialog(ankiOperationError) { ankiOperationError = null }
    AnkiOperationErrorDialog(ankiSynchronizationWarning, R.string.anki_sync_failed) { ankiSynchronizationWarning = null }
    var rootIframeAtTop by session.rootAtTop
    var childHistories by session.childHistories
    val iframeHostWebView = session.webView
    RefreshAnkiPopupDuplicates(iframeHostWebView, ankiViewModel, ankiUiState.popupSettings.useAnkiConnect && isActive)
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var searchBarHeightPx by remember { mutableIntStateOf(0) }
    val searchBarBottomDp = with(density) { searchBarHeightPx.toDp().value.toDouble() }
    var pullDistancePx by remember(session, session.rendererVersion) { mutableFloatStateOf(0f) }
    var localFocusRequestKey by remember { mutableIntStateOf(0) }
    val initialFocusRequestKey = remember { focusRequestKey }
    var suppressAutomaticFocus by remember {
        mutableStateOf(pendingLookupRequest?.query?.isNotBlank() == true)
    }
    val fontManager = appContainer.readerFontManager
    val fontLibraryState by fontManager.libraryState.collectAsStateWithLifecycle()
    val fontFaceCss = remember(fontManager, fontLibraryState.revision) { fontManager.popupFontFaceCss() }
    val lookupProfile = uiState.lookupProfile?.let { profileState.profileById(it.id) }
    val rootContentLanguageProfile = lookupProfile?.contentLanguageProfile ?: profileState.effectiveContentLanguageProfile
    val readerPopupBridgeHolder = session.bridge
    val popupDarkMode = LocalHoshiDarkTheme.current
    val popupOptions = dictionarySearchPopupOptions(
        readerSettings = readerSettings,
        dictionarySettings = uiState.dictionarySettings,
        darkMode = popupDarkMode,
        audioSettings = uiState.audioSettings,
        contentLanguageProfile = rootContentLanguageProfile,
        topInset = searchBarBottomDp,
    )
    val viewport = remember(viewportSize, density) {
        ReaderLookupPopupViewport(
            width = with(density) { viewportSize.width.toDp().value.toDouble() },
            height = with(density) { viewportSize.height.toDp().value.toDouble() },
        )
    }
    val themedPopups = remember(
        uiState.popups,
        popupDarkMode,
        readerSettings.eInkMode,
        uiState.audioSettings,
        readerSettings.popupScale,
    ) {
        uiState.popups.withLookupPopupVisualOptions(
            darkMode = popupDarkMode,
            eInkMode = readerSettings.eInkMode,
            audioSettings = uiState.audioSettings,
            popupScale = readerSettings.popupScale,
        )
    }
    val noAudioFoundText = stringResource(R.string.audio_no_audio_found)
    val audioLoadingText = stringResource(R.string.loading)
    val popupAudioSettings = uiState.audioSettings.withLocalizedSourceNames()
    val readerPopupIframeDocument = remember(
        uiState.dictionaryStyles,
        uiState.dictionarySettings,
        readerSettings.popupSwipeToDismiss,
        readerSettings.popupSwipeThreshold,
        readerSettings.popupReducedMotionScrolling,
        readerSettings.popupReducedMotionScrollPercent,
        readerSettings.popupReducedMotionSwipeThreshold,
        popupAudioSettings,
        ankiUiState.popupSettings,
        fontFaceCss,
        readerSettings.popupScale,
        rootContentLanguageProfile,
        noAudioFoundText,
        audioLoadingText,
    ) {
        LookupPopupHtml.renderIframeDocument(
            assets = null,
            assetVersion = assets.hashCode(),
            dictionaryStyles = uiState.dictionaryStyles,
            settings = uiState.dictionarySettings,
            swipeToDismiss = readerSettings.popupSwipeToDismiss,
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
            contentLanguageProfile = rootContentLanguageProfile,
        )
    }
    val currentReaderPopupIframeDocument = rememberUpdatedState(readerPopupIframeDocument)
    val readerPopupIframeUrl = remember(readerPopupIframeDocument) {
        readerLookupPopupIframeUrl(readerPopupIframeDocument.hashCode())
    }
    val readerPopupResourceHandler = remember(context, assets, fontManager, appContainer.audioRequestHandler, searchViewModel) {
        ReaderLookupPopupResourceHandler(
            context = context.applicationContext,
            assets = assets,
            fontManager = fontManager,
            audioRequestHandler = appContainer.audioRequestHandler,
            imageRequestHandler = DictionaryImageRequestHandler(searchViewModel::dictionaryMedia),
            iframeDocument = { currentReaderPopupIframeDocument.value },
        )
    }
    val rootContent = uiState.rootContent.takeIf { uiState.hasLookupContent }
    val iframePayloads = remember(
        rootContent,
        uiState.sentenceOffset,
        themedPopups,
        childHistories,
        viewport,
        searchBarBottomDp,
        popupDarkMode,
        readerSettings.eInkMode,
        readerPopupIframeUrl,
        uiState.resultClearSelectionSignal,
        uiState.backCount,
        uiState.forwardCount,
    ) {
        dictionarySearchIframePayloads(
            rootContent = rootContent,
            sourceSentenceOffset = uiState.sentenceOffset,
            childPopups = themedPopups,
            childHistories = childHistories,
            rootHistory = ReaderPopupHistoryCounts(
                backCount = uiState.backCount,
                forwardCount = uiState.forwardCount,
            ),
            viewport = viewport,
            searchBarBottomDp = searchBarBottomDp,
            darkMode = popupDarkMode,
            eInkMode = readerSettings.eInkMode,
            iframeUrl = readerPopupIframeUrl,
            rootClearSelectionSignal = uiState.resultClearSelectionSignal,
        )
    }
    fun requestSearchFocus() {
        localFocusRequestKey += 1
    }
    fun clearQueryAndFocus() {
        searchViewModel.updateQuery("")
        suppressAutomaticFocus = false
        requestSearchFocus()
    }
    LaunchedEffect(isActive) {
        if (isActive) {
            session.allowRendererRetry()
            requestSearchFocus()
        } else {
            suppressAutomaticFocus = false
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        }
    }
    val runLookup = {
        childHistories = emptyMap()
        rootIframeAtTop = true
        searchViewModel.runLookup()
    }
    LaunchedEffect(focusRequestKey) {
        if (focusRequestKey != initialFocusRequestKey) {
            suppressAutomaticFocus = false
        }
    }
    LaunchedEffect(uiState.lookupProfile, lookupProfile) {
        if (uiState.lookupProfile != null && lookupProfile == null) session.clearLookup()
    }
    // The retained tab can receive a link before it becomes visible. Sync the shell's
    // current profile first so a delayed profile change cannot clear the new lookup.
    LaunchedEffect(isActive, profileState.effectiveProfile.id, pendingLookupRequest?.requestId) {
        if (!isActive) return@LaunchedEffect
        if (session.profileId != profileState.effectiveProfile.id) {
            session.profileId = profileState.effectiveProfile.id
            childHistories = emptyMap()
            rootIframeAtTop = true
            pullDistancePx = 0f
        }
        searchViewModel.onEffectiveProfileChanged(profileState.effectiveProfile.id)
        val request = pendingLookupRequest ?: return@LaunchedEffect
        val profile = request.profileId?.let(profileState::profileById)
        if (request.profileId != null && profile == null) {
            Toast.makeText(context, R.string.external_lookup_missing_profile, Toast.LENGTH_LONG).show()
            onPendingLookupConsumed()
            return@LaunchedEffect
        }
        childHistories = emptyMap()
        rootIframeAtTop = true
        pullDistancePx = 0f
        searchViewModel.applyExternalLookup(request.query, profile)
        when (dictionaryExternalLookupFocus(request.query)) {
            DictionaryExternalLookupFocus.Request -> {
                suppressAutomaticFocus = false
                requestSearchFocus()
            }
            DictionaryExternalLookupFocus.Clear -> {
                suppressAutomaticFocus = true
                focusManager.clearFocus(force = true)
                keyboardController?.hide()
            }
        }
        onPendingLookupConsumed()
    }
    val lookupPopup = { selection: moe.antimony.hoshi.features.reader.ReaderSelectionData ->
        searchViewModel.createPopup(
            selection = selection,
            options = popupOptions,
        )
    }
    fun setIframePopups(next: List<LookupPopupItem>) {
        val activeIds = next.mapTo(mutableSetOf(DictionarySearchRootPopupId)) { it.id }
        readerPopupBridgeHolder.discardLookupRedirectsExcept(activeIds)
        childHistories = childHistories.filterKeys(activeIds::contains)
        searchViewModel.setPopups(next)
    }
    fun popupIndex(popupId: String): Int =
        uiState.popups.indexOfFirst { it.id == popupId }

    fun popupById(popupId: String): LookupPopupItem? =
        uiState.popups.firstOrNull { it.id == popupId }

    fun resultKeyForPopup(popupId: String): String? {
        val state = searchViewModel.uiState.value
        return if (popupId == DictionarySearchRootPopupId) state.rootContent?.contentKey
        else state.popups.firstOrNull { it.id == popupId }?.resultKey
    }
    fun highlightIframeSelection(popupId: String, highlightCount: Int) {
        session.webView?.evaluateJavascript(
            """
                window.hoshiReaderPopupHost &&
                window.hoshiReaderPopupHost.highlightSelection(${quote(popupId)}, $highlightCount)
            """.trimIndent(),
            null,
        )
    }
    fun navigateRootIframeBack() {
        iframeHostWebView?.takeIf(session::ownsWebView)?.evaluateJavascript(
            "window.hoshiReaderPopupHost && window.hoshiReaderPopupHost.navigateBack(${quote(DictionarySearchRootPopupId)})",
            null,
        )
    }
    fun navigateRootIframeForward() {
        iframeHostWebView?.takeIf(session::ownsWebView)?.evaluateJavascript(
            "window.hoshiReaderPopupHost && window.hoshiReaderPopupHost.navigateForward(${quote(DictionarySearchRootPopupId)})",
            null,
        )
    }
    fun handleReaderPopupBridgeMessage(message: ReaderLookupPopupBridgeMessage) {
        val origin = session.webView ?: return
        fun replyIframeMessage(popupId: String, messageId: String, bodyJson: String) {
            if (!session.ownsWebView(origin)) return
            origin.evaluateJavascript(
                """
                    window.hoshiReaderPopupHost &&
                    window.hoshiReaderPopupHost.resolveMessage(${quote(popupId)}, ${quote(messageId)}, $bodyJson)
                """.trimIndent(),
                null,
            )
        }
        when (message) {
            is ReaderLookupPopupBridgeMessage.OpenLink -> context.openPopupExternalLink(message.url)
            is ReaderLookupPopupBridgeMessage.TapOutside -> {
                if (message.popupId == DictionarySearchRootPopupId) {
                    childHistories = emptyMap()
                    searchViewModel.dismissRootPopup()
                } else {
                    val index = popupIndex(message.popupId).takeIf { it >= 0 } ?: return
                    setIframePopups(closeChildPopupsAndClearSelection(uiState.popups, index))
                }
            }
            is ReaderLookupPopupBridgeMessage.SwipeDismiss -> {
                if (message.popupId == DictionarySearchRootPopupId) {
                    searchViewModel.dismissRootPopup()
                } else {
                    val dismissal = dictionarySearchIframePopupsAfterSwipeDismiss(
                        popups = uiState.popups,
                        popupId = message.popupId,
                    )
                    if (dismissal.clearRootSelection) {
                        childHistories = emptyMap()
                        searchViewModel.dismissRootPopup()
                    } else {
                        setIframePopups(dismissal.popups)
                    }
                }
            }
            is ReaderLookupPopupBridgeMessage.TextSelected -> {
                if (message.popupId == DictionarySearchRootPopupId) {
                    val highlightCount = searchViewModel.openRootPopup(message.selection, popupOptions)
                    highlightIframeSelection(message.popupId, highlightCount ?: 0)
                    return
                }
                val index = popupIndex(message.popupId).takeIf { it >= 0 } ?: return
                val nextPopups = closeChildPopups(uiState.popups, index)
                val lookup = lookupPopup(message.selection)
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
                val messageId = message.messageId ?: return
                val miningContext = searchViewModel.miningContextForPopup(message.popupId) ?: return
                ankiViewModel.mineEntryAsync(message.formatId, message.payloadJson, miningContext,
                    onError = { ankiOperationError = it }, onWarning = { ankiSynchronizationWarning = it }) { mined ->
                    replyIframeMessage(message.popupId, messageId, mined.toString())
                }
            }
            is ReaderLookupPopupBridgeMessage.DuplicateCheck -> {
                val messageId = message.messageId ?: return
                val miningContext = searchViewModel.miningContextForPopup(message.popupId) ?: return
                ankiViewModel.duplicateStatesAsync(message.valuesByHandlebar.withAnkiMiningContext(miningContext)) { states ->
                    replyIframeMessage(message.popupId, messageId, readerPopupAnkiDuplicatesJson(states))
                }
            }
            is ReaderLookupPopupBridgeMessage.ShowNotes -> {
                val messageId = message.messageId ?: return
                val miningContext = searchViewModel.miningContextForPopup(message.popupId) ?: return
                ankiViewModel.showNotesAsync(
                    message.formatId, message.valuesByHandlebar.withAnkiMiningContext(miningContext),
                    onError = { ankiOperationError = it },
                ) { shown ->
                    replyIframeMessage(message.popupId, messageId, shown.toString())
                }
            }
            is ReaderLookupPopupBridgeMessage.LookupRedirect -> {
                val messageId = message.messageId ?: return
                if (resultKeyForPopup(message.popupId) != message.resultKey) {
                    replyIframeMessage(message.popupId, messageId, "null")
                    return
                }
                val response = if (message.popupId == DictionarySearchRootPopupId) {
                    val previous = searchViewModel.uiState.value.rootContent
                    val next = searchViewModel.prepareRootRedirect(message.query)
                    readerPopupBridgeHolder.prepareLookupRedirect(message, next?.results?.size ?: 0, next?.entryJson(0), next?.contentKey) {
                        if (next != null && searchViewModel.uiState.value.rootContent === previous) {
                            childHistories = emptyMap()
                            searchViewModel.commitRootRedirect(previous, next)
                        }
                    }
                } else {
                    val popup = popupById(message.popupId) ?: return
                    val redirected = searchViewModel.lookupRedirect(message.query)
                    val first = redirected.firstOrNull()?.let(LookupPopupHtml::entryJsonString)
                    val resultKey = nextLookupPopupResultKey()
                    readerPopupBridgeHolder.prepareLookupRedirect(message, redirected.size, first, resultKey) {
                        val currentPopups = searchViewModel.uiState.value.popups
                        val currentPopup = currentPopups.firstOrNull { it.id == popup.id }
                        if (currentPopup?.resultKey != popup.resultKey) return@prepareLookupRedirect
                        setIframePopups(
                            currentPopups.map { existing ->
                                if (existing.id == popup.id) {
                                    existing.copy(
                                        resultKey = resultKey,
                                        redirectFirstEntryJson = first,
                                        state = existing.state.copy(results = redirected),
                                    )
                                } else {
                                    existing
                                }
                            },
                        )
                        val current = childHistories[popup.id] ?: ReaderPopupHistoryCounts()
                        childHistories = childHistories + (popup.id to current.copy(backCount = current.backCount + 1, forwardCount = 0))
                    }
                }
                replyIframeMessage(message.popupId, messageId, response)
            }
            is ReaderLookupPopupBridgeMessage.LookupRedirectCommitted -> readerPopupBridgeHolder.commitLookupRedirect(message)
            is ReaderLookupPopupBridgeMessage.KanjiRedirect -> {
                val messageId = message.messageId ?: return
                val result = searchViewModel.lookupKanji(message.kanji)
                replyIframeMessage(
                    message.popupId,
                    messageId,
                    if (result.entries.isEmpty()) "null" else LookupPopupHtml.kanjiJsonString(result),
                )
            }
            is ReaderLookupPopupBridgeMessage.KanjiRedirectCommitted -> {
                if (resultKeyForPopup(message.popupId) != message.resultKey) return
                if (message.popupId == DictionarySearchRootPopupId) {
                    searchViewModel.recordLookupRedirected(1)
                } else {
                    val current = childHistories[message.popupId] ?: ReaderPopupHistoryCounts()
                    childHistories = childHistories + (
                        message.popupId to current.copy(
                            backCount = current.backCount + 1,
                            forwardCount = 0,
                        )
                    )
                }
            }
            is ReaderLookupPopupBridgeMessage.GetEntry -> {
                val entryJson = searchViewModel.entryJsonForPopup(message.popupId, message.resultKey, message.index)
                replyIframeMessage(
                    popupId = message.popupId,
                    messageId = message.messageId ?: return,
                    bodyJson = entryJson ?: "null",
                )
            }
            is ReaderLookupPopupBridgeMessage.ContentReady -> {
                if (message.popupId == DictionarySearchRootPopupId) session.markRootContentReady(origin)
            }
            is ReaderLookupPopupBridgeMessage.PopupScrolled -> {
                if (message.popupId == DictionarySearchRootPopupId) {
                    if (uiState.popups.isNotEmpty()) {
                        childHistories = emptyMap()
                        searchViewModel.dismissRootPopup()
                    } else {
                        searchViewModel.closePopups()
                    }
                } else {
                    val index = popupIndex(message.popupId).takeIf { it >= 0 } ?: return
                    setIframePopups(closeChildPopupsForScrolledParent(uiState.popups, index))
                }
            }
            is ReaderLookupPopupBridgeMessage.ScrollState -> {
                if (message.popupId == DictionarySearchRootPopupId) {
                    rootIframeAtTop = message.atTop
                }
            }
            is ReaderLookupPopupBridgeMessage.HistoryNavigated -> {
                if (resultKeyForPopup(message.popupId) != message.resultKey) return
                if (message.popupId == DictionarySearchRootPopupId) {
                    searchViewModel.restoreRootPopupHistory(message.counts.backCount, message.counts.forwardCount)
                } else {
                    childHistories = childHistories + (message.popupId to message.counts)
                }
            }
            is ReaderLookupPopupBridgeMessage.SourceHistoryRestored -> {
                if (message.popupId == DictionarySearchRootPopupId && resultKeyForPopup(message.popupId) == message.resultKey) {
                    searchViewModel.restoreRootSourceHistory(message.sentenceOffset)
                }
            }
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

    MainTabScaffold(modifier) {
        when {
            uiState.hasLookupContent -> {
                DictionarySearchIframeHost(
                    session = session,
                    isActive = isActive,
                    callbackHolder = readerPopupBridgeHolder,
                    resourceHandler = readerPopupResourceHandler,
                    rootAtTop = rootIframeAtTop,
                    popupFrames = iframePayloads,
                    onPullStarted = { keyboardController?.hide() },
                    onPullDistance = { distance -> pullDistancePx = distance },
                    onPullReleased = { distance ->
                        when (
                            dictionaryPullResetAction(
                                distancePx = distance,
                                thresholdPx = with(density) { DictionaryPullResetThreshold.toPx() },
                                hasQuery = uiState.query.isNotEmpty(),
                            )
                        ) {
                            DictionaryPullResetAction.ClearQueryAndFocus -> clearQueryAndFocus()
                            DictionaryPullResetAction.FocusOnly -> {
                                suppressAutomaticFocus = false
                                requestSearchFocus()
                            }
                            DictionaryPullResetAction.None -> Unit
                        }
                        pullDistancePx = 0f
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .observeDictionaryHistorySwipe(
                            backCount = uiState.backCount,
                            forwardCount = uiState.forwardCount,
                            canStart = { position ->
                                dictionarySearchHistorySwipeGestureCanStart(
                                    popups = iframePayloads,
                                    x = with(density) { position.x.toDp().value.toDouble() },
                                    y = with(density) { position.y.toDp().value.toDouble() },
                                )
                            },
                            onBack = ::navigateRootIframeBack,
                            onForward = ::navigateRootIframeForward,
                        ),
                )
            }
            uiState.errorMessage != null -> DictionarySearchMessage(
                text = requireNotNull(uiState.errorMessage).asString(),
                modifier = Modifier.fillMaxSize(),
            )
            uiState.hasSearched && !uiState.isSearching && !uiState.showLookupHistory -> DictionarySearchMessage(
                text = "",
                modifier = Modifier.fillMaxSize(),
            )
        }
        // Reentry starts before layout: never collapse the retained iframe to a zero-size
        // placeholder. Empty/profile resets still need to clear its stack immediately.
        if (iframePayloads.isEmpty() || (viewport.width > 0 && viewport.height > 0 && searchBarBottomDp > 0)) {
            ReaderLookupPopupIframeSync(
                webView = iframeHostWebView.takeIf { session.readyToSync },
                payloads = iframePayloads,
                rootHighlight = null,
                isCurrentWebView = session::ownsWebView,
            )
        }
        if (uiState.hasLookupContent && pullDistancePx > 1f) {
            DictionaryPullResetIndicator(
                distancePx = pullDistancePx,
                thresholdPx = with(density) { DictionaryPullResetThreshold.toPx() },
                topPaddingDp = searchBarBottomDp,
                hasQuery = uiState.query.isNotEmpty(),
                modifier = Modifier.align(Alignment.TopCenter),
            )
        }
        // The overlay and WebView share the safe viewport. Keep all iframe coordinates
        // local to it, even when the system bars move to a different edge.
        Column(Modifier.fillMaxSize().onSizeChanged { viewportSize = it }) {
            DictionarySearchTopBar(
                active = !suppressAutomaticFocus || !uiState.showLookupHistory,
                onOpen = { suppressAutomaticFocus = false },
                query = uiState.query,
                onQueryChange = searchViewModel::updateQuery,
                onClear = ::clearQueryAndFocus,
                onClose = {
                    suppressAutomaticFocus = true
                    focusManager.clearFocus(force = true)
                    keyboardController?.hide()
                    pullDistancePx = 0f
                    session.clearLookup()
                },
                onSubmit = {
                    session.allowRendererRetry()
                    runLookup()
                },
                focusRequestKey = if (!isActive || suppressAutomaticFocus) {
                    null
                } else {
                    focusRequestKey to localFocusRequestKey
                },
                contentLanguageProfile = rootContentLanguageProfile,
                lookupProfileName = lookupProfile?.name,
                modifier = Modifier.fillMaxWidth().background(hoshiSurfaces.page)
                    .onSizeChanged { searchBarHeightPx = it.height },
            )
            DictionaryLookupHistoryContent(
                searchState = uiState,
                historyState = historyState,
                onSelect = { text ->
                    childHistories = emptyMap()
                    rootIframeAtTop = true
                    pullDistancePx = 0f
                    suppressAutomaticFocus = true
                    focusManager.clearFocus(force = true)
                    keyboardController?.hide()
                    searchViewModel.updateQuery(text)
                    searchViewModel.runLookup()
                },
                onDelete = searchViewModel::deleteHistory,
                onClear = searchViewModel::clearHistory,
                onRetry = searchViewModel::retryHistoryLoad,
                modifier = Modifier.fillMaxSize().imePadding(),
            )
        }
    }
}

private const val DictionarySearchIframeHostUrl = "https://appassets.androidplatform.net/dictionary/iframe-host.html"

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun DictionarySearchIframeHost(
    session: DictionarySearchSession,
    isActive: Boolean,
    callbackHolder: ReaderLookupPopupBridgeCallbackHolder,
    resourceHandler: ReaderLookupPopupResourceHandler,
    rootAtTop: Boolean,
    popupFrames: List<ReaderLookupPopupFramePayload>,
    onPullStarted: () -> Unit,
    onPullDistance: (Float) -> Unit,
    onPullReleased: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentRootAtTop = rememberUpdatedState(rootAtTop)
    val currentPopupFrames = rememberUpdatedState(popupFrames)
    val currentOnPullStarted = rememberUpdatedState(onPullStarted)
    val currentOnPullDistance = rememberUpdatedState(onPullDistance)
    val currentOnPullReleased = rememberUpdatedState(onPullReleased)
    val client = remember(resourceHandler, session) {
        LookupPopupIframeWebViewClient(
            resourceHandler = resourceHandler,
            onRendererGone = session::recoverRenderer,
            onPageLoaded = { view, url ->
                if (url == DictionarySearchIframeHostUrl) session.markRendererReady(view)
            },
        )
    }
    DictionarySearchSessionWebView(
        session = session,
        isActive = isActive,
        modifier = modifier.fillMaxSize(),
        factory = { viewContext ->
            HoshiWebView(viewContext).apply {
                applyHoshiWebViewSecurityDefaults()
                isVerticalScrollBarEnabled = false
                isHorizontalScrollBarEnabled = false
                setBackgroundColor(android.graphics.Color.TRANSPARENT)
                ReaderLookupPopupWebBridge.install(this, callbackHolder, isActive = { session.ownsWebView(this) })
                webViewClient = client
                loadDataWithBaseURL(
                    DictionarySearchIframeHostUrl,
                    lookupPopupIframeHostHtml(),
                    "text/html",
                    "UTF-8",
                    null,
                )
            }
        },
        onAttach = { webView ->
            webView.installDictionaryPullTouchObserver(
                rootAtTop = { currentRootAtTop.value },
                pullGestureCanStart = { event ->
                    val density = webView.resources.displayMetrics.density
                    dictionarySearchPullGestureCanStart(
                        popups = currentPopupFrames.value,
                        x = androidPixelsToCssPixels(event.x, density).toDouble(),
                        y = androidPixelsToCssPixels(event.y, density).toDouble(),
                    )
                },
                onPullStarted = { currentOnPullStarted.value() },
                onPullDistance = { currentOnPullDistance.value(it) },
                onPullReleased = { currentOnPullReleased.value(it) },
            )
        },
        update = { webView ->
            if (webView.webViewClient !== client) webView.webViewClient = client
        },
    )
}

@SuppressLint("ClickableViewAccessibility")
private fun WebView.installDictionaryPullTouchObserver(
    rootAtTop: () -> Boolean,
    pullGestureCanStart: (MotionEvent) -> Boolean,
    onPullStarted: () -> Unit,
    onPullDistance: (Float) -> Unit,
    onPullReleased: (Float) -> Unit,
) {
    var downY = 0f
    var canStart = false
    var active = false
    var lastDistance = 0f
    setOnTouchListener { _, event ->
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downY = event.y
                canStart = rootAtTop() && pullGestureCanStart(event)
                active = false
                lastDistance = 0f
            }
            MotionEvent.ACTION_MOVE -> {
                val distance = event.y - downY
                if (canStart && rootAtTop() && distance > 0f) {
                    if (!active && distance > 8f) {
                        active = true
                        onPullStarted()
                    }
                    if (active) {
                        lastDistance = distance
                        onPullDistance(distance)
                    }
                } else if (active) {
                    active = false
                    lastDistance = 0f
                    onPullDistance(0f)
                }
            }
            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL,
            -> {
                if (active) {
                    onPullReleased(lastDistance)
                } else {
                    onPullDistance(0f)
                }
                active = false
                canStart = false
                lastDistance = 0f
            }
        }
        false
    }
}

@Composable
private fun DictionaryPullResetIndicator(
    distancePx: Float,
    thresholdPx: Float,
    topPaddingDp: Double,
    hasQuery: Boolean,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val reached = distancePx >= thresholdPx
    val label = when {
        hasQuery && reached -> R.string.dictionary_release_clear
        hasQuery -> R.string.dictionary_pull_clear
        reached -> R.string.dictionary_release_show_keyboard
        else -> R.string.dictionary_pull_show_keyboard
    }
    Surface(
        modifier = modifier.padding(top = topPaddingDp.dp + 8.dp),
        shape = CircleShape,
        color = hoshiSurfaces.group,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = hoshiContainerBorder(),
        shadowElevation = if (LocalHoshiEInkMode.current) 0.dp else 2.dp,
    ) {
        Text(
            text = stringResource(label),
            modifier = Modifier.padding(
                horizontal = 14.dp,
                vertical = with(density) {
                    (distancePx.coerceAtMost(thresholdPx) / 10f).toDp().coerceAtLeast(6.dp)
                },
            ),
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

private fun Modifier.observeDictionaryHistorySwipe(
    backCount: Int,
    forwardCount: Int,
    canStart: (Offset) -> Boolean = { true },
    onBack: () -> Unit,
    onForward: () -> Unit,
): Modifier = pointerInput(backCount, forwardCount, canStart) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        if (!canStart(down.position)) {
            do {
                val event = awaitPointerEvent(pass = PointerEventPass.Final)
            } while (event.changes.any { it.pressed })
            return@awaitEachGesture
        }
        var lastPosition = down.position
        var totalX = 0f
        var totalY = 0f
        do {
            val event = awaitPointerEvent(pass = PointerEventPass.Final)
            val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
            if (change != null) {
                val currentPosition = change.position
                val delta = currentPosition - lastPosition
                totalX += delta.x
                totalY += delta.y
                lastPosition = currentPosition
            }
        } while (event.changes.any { it.pressed })

        if (abs(totalX) > 30f && abs(totalX) > abs(totalY) * 1.75f) {
            if (totalX > 0 && backCount > 0) {
                onBack()
            } else if (totalX < 0 && forwardCount > 0) {
                onForward()
            }
        }
    }
}

@Composable
private fun DictionarySearchTopBar(
    active: Boolean,
    onOpen: () -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit,
    onClose: () -> Unit,
    onSubmit: () -> Unit,
    focusRequestKey: Any?,
    contentLanguageProfile: ContentLanguageProfile,
    lookupProfileName: String?,
    modifier: Modifier = Modifier,
) {
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val scrollState = rememberScrollState()
    val field = rememberSyncedTextFieldState(query, onQueryChange, scrollState)

    val focusManager = LocalFocusManager.current
    Column(modifier) {
        HoshiSearchField(
            state = field,
            expandOnFocus = LocalMainShellLayoutSpec.current?.expandSearchOnFocus == true,
            modifier = Modifier.fillMaxWidth(),
            active = active,
            onOpen = onOpen,
            contentLanguageProfile = contentLanguageProfile,
            placeholder = stringResource(R.string.dictionary_search_placeholder),
            onSubmit = onSubmit,
            onClear = onClear,
            onClose = onClose,
            inputModifier = Modifier.focusRequester(focusRequester)
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyUp && event.key == Key.Enter) {
                        focusManager.clearFocus()
                        onSubmit()
                        true
                    } else false
                },
            textStyle = dictionarySearchTextStyle(
                baseStyle = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                contentLanguageProfile = contentLanguageProfile,
            ),
            scrollState = scrollState,
        )
        if (lookupProfileName != null) {
            Text(
                stringResource(R.string.external_lookup_active_profile, lookupProfileName),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 6.dp),
            )
        }
    }
    LaunchedEffect(focusRequestKey, field) {
        if (focusRequestKey != null) {
            focusRequester.requestFocus()
            field.selectAllText()
            keyboard?.show()
        }
    }
}

private fun TextFieldState.selectAllText() {
    edit {
        selection = TextRange(0, length)
    }
}

@Composable
private fun DictionarySearchMessage(text: String, modifier: Modifier = Modifier) {
    if (text.isBlank()) return
    Column(
        modifier = modifier.padding(top = 112.dp, start = 28.dp, end = 28.dp),
    ) {
        Text(text = text, color = MaterialTheme.colorScheme.error)
    }
}
