package moe.antimony.hoshi.features.reader

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color as AndroidColor
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.os.SystemClock
import android.view.ActionMode
import android.view.Gravity
import android.view.InputDevice
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import androidx.compose.ui.platform.LocalResources
import androidx.core.graphics.drawable.toDrawable
import androidx.core.net.toUri
import moe.antimony.hoshi.ui.theme.HoshiWebView
import android.webkit.WebViewClient
import android.webkit.ValueCallback
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import moe.antimony.hoshi.ui.theme.hoshiSurfaces
import moe.antimony.hoshi.ui.theme.LocalHoshiDarkTheme
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.ScriptHandler
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.UUID
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt
import moe.antimony.hoshi.R
import moe.antimony.hoshi.content.ContentLanguageProfile
import moe.antimony.hoshi.epub.EpubBook
import moe.antimony.hoshi.epub.HighlightColor
import moe.antimony.hoshi.features.dictionary.DictionarySettings
import moe.antimony.hoshi.features.dictionary.openPopupExternalLink
import moe.antimony.hoshi.features.sasayaki.SasayakiSettings
import moe.antimony.hoshi.webview.applyHoshiWebViewSecurityDefaults
import moe.antimony.hoshi.webview.clearTouchListener

@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@Composable
internal fun ChapterWebView(
    pageSheet: ReaderPageSheet,
    book: EpubBook,
    chapterPosition: ReaderChapterPosition,
    chapterFragment: String?,
    webViewViewportSize: IntSize,
    onReaderViewportSizeChanged: (IntSize) -> Unit,
    modifier: Modifier = Modifier,
    onPageChanged: (Int) -> Unit = {},
    onWebViewReady: (WebView) -> Unit,
    onRendererTerminated: (WebView) -> Unit,
    isWebViewRestoring: Boolean,
    webViewRestoreEpoch: Int,
    isRestoreCurrent: () -> Boolean,
    onRestoreStarted: () -> Unit,
    onBeforeDocumentLoad: () -> Unit = {},
    onRestoreCompleted: () -> Unit,
    onSaveBookmark: (progress: Double) -> Unit,
    onContinuousPosition: (ReaderChapterPosition, restoreEpoch: Int, settled: Boolean) -> Unit,
    onInternalLink: (ReaderInternalLinkTarget) -> Unit,
    scanNonJapaneseText: Boolean,
    selectionScanLength: Int,
    contentLanguageProfile: ContentLanguageProfile,
    readerSettings: ReaderSettings,
    chapterHighlightsJson: String?,
    chapterSasayakiCuesJson: String?,
    chapterCuesReady: Boolean = true,
    chapterCuesVersion: Any? = null,
    onNavigatePage: (ReaderNavigationDirection, ReaderPageTurnStart?) -> Boolean,
    previewHighlights: (Int) -> String?,
    onPageCuesReady: (WebView) -> Unit,
    sasayakiTextColor: Long,
    sasayakiBackgroundColor: Long,
    onTextSelected: (ReaderSelectionData, selectionRects: (Int, (List<ReaderSelectionRect>) -> Unit) -> Unit) -> Unit,
    onClearLookupPopup: () -> Unit,
    onReaderTapOutside: () -> Unit,
    onReaderInteraction: () -> Unit,
    onReaderInput: () -> Unit = {},
    onImageTapped: (String) -> Unit,
    onHighlightChanged: (HighlightColor, String, ReaderHighlightResult) -> Unit,
    ttsEnabled: Boolean = false,
    onTtsReplacementSelected: (ReaderSelectionData) -> Unit = {},
    readerPopupBridgeHolder: ReaderLookupPopupBridgeCallbackHolder,
    readerPopupResourceHandler: ReaderLookupPopupResourceHandler,
    readerPopupFrames: List<ReaderLookupPopupFramePayload>,
    fontManager: ReaderFontManager,
    documentCache: ReaderBookDocumentCache? = null,
    chromeBackdrop: () -> ReaderChromeBackdrop,
    systemDark: Boolean,
    onBeforeRestoreVisible: (WebView) -> ReaderRestoreBeforeVisibleAction? = { null },
) {
    val currentOnPageChanged = rememberUpdatedState(onPageChanged)
    val currentPageReporting = rememberUpdatedState(readerSettings.usesPageCounts)
    val currentOnNavigatePage = rememberUpdatedState(onNavigatePage)
    val currentOnPageCuesReady = rememberUpdatedState(onPageCuesReady)
    val currentChapterCuesVersion = rememberUpdatedState(chapterCuesVersion)
    val currentChapterCues = rememberUpdatedState(if (chapterCuesReady) chapterSasayakiCuesJson ?: "[]" else null)
    val currentOnRendererTerminated = rememberUpdatedState(onRendererTerminated)
    val currentOnTextSelected = rememberUpdatedState(onTextSelected)
    val currentOnSaveBookmark = rememberUpdatedState(onSaveBookmark)
    val currentOnContinuousPosition = rememberUpdatedState(onContinuousPosition)
    val currentOnClearLookupPopup = rememberUpdatedState(onClearLookupPopup)
    val currentOnReaderTapOutside = rememberUpdatedState(onReaderTapOutside)
    val currentOnReaderInput = rememberUpdatedState(onReaderInput)
    val currentOnReaderInteraction = rememberUpdatedState(onReaderInteraction)
    val currentOnImageTapped = rememberUpdatedState(onImageTapped)
    val currentOnTtsReplacementSelected = rememberUpdatedState(onTtsReplacementSelected)
    val currentOnHighlightChanged = rememberUpdatedState(onHighlightChanged)
    val currentReaderPopupResourceHandler = rememberUpdatedState(readerPopupResourceHandler)
    val currentReaderPopupFrames = rememberUpdatedState(readerPopupFrames)
    val currentIsWebViewRestoring = rememberUpdatedState(isWebViewRestoring)
    val currentWebViewRestoreEpoch = rememberUpdatedState(webViewRestoreEpoch)
    val currentOnBeforeDocumentLoad = rememberUpdatedState(onBeforeDocumentLoad)
    val currentOnRestoreStarted = rememberUpdatedState(onRestoreStarted)
    val currentOnRestoreCompleted = rememberUpdatedState(onRestoreCompleted)
    val currentOnBeforeRestoreVisible = rememberUpdatedState(onBeforeRestoreVisible)
    val currentChromeBackdrop = rememberUpdatedState(chromeBackdrop)
    val nativePopupSurfaces = hoshiSurfaces
    val nativePopupDark = LocalHoshiDarkTheme.current
    val nativePopupEInk = LocalHoshiEInkMode.current
    val context = LocalContext.current
    val readerWebAssets = remember(context) { ReaderWebAssets.load(context) }
    val viewportDensity = LocalResources.current.displayMetrics.density.coerceAtLeast(1f)
    val webViewViewportCssSize = remember(webViewViewportSize, viewportDensity) {
        IntSize(
            width = androidPixelsToCssPixels(webViewViewportSize.width.toFloat(), viewportDensity).roundToInt()
                .coerceAtLeast(1),
            height = androidPixelsToCssPixels(webViewViewportSize.height.toFloat(), viewportDensity).roundToInt()
                .coerceAtLeast(1),
        )
    }
    val chapter = book.chapters[chapterPosition.index]
    var readerWebView by remember { mutableStateOf<WebView?>(null) }
    val fontLibraryState by fontManager.libraryState.collectAsState()
    val fontRenderSpec = remember(
        readerSettings.selectedFont,
        readerSettings.selectedFontFamilyId,
        readerSettings.selectedFontVariantId,
        fontLibraryState.revision,
    ) {
        fontManager.resolveRenderSpec(
            selectedFont = readerSettings.selectedFont,
            familyId = readerSettings.selectedFontFamilyId,
            variantId = readerSettings.selectedFontVariantId,
        )
    }
    val fontFaceUrl = fontRenderSpec.faces.firstOrNull()?.url
    val wholeBook = readerSettings.viewMode == ReaderViewMode.Continuous
    val baseUrl = if (wholeBook) READER_BOOK_URL else "https://appassets.androidplatform.net/epub/${chapter.href}"
    val readerContentReloadKey = remember(readerSettings) {
        readerSettings.readerContentReloadKey()
    }
    val appearanceUpdateKey = readerAppearanceUpdateKey(
        settings = readerSettings,
        systemDark = systemDark,
        sasayakiTextColor = sasayakiTextColor,
        sasayakiBackgroundColor = sasayakiBackgroundColor,
    )
    val readerAppearanceScript = remember(appearanceUpdateKey) {
        readerAppearanceScript(appearanceUpdateKey)
    }
    val readerSetupReloadKey = remember(
        chapterPosition.progress,
        chapterFragment,
        scanNonJapaneseText,
        contentLanguageProfile,
        fontFaceUrl,
        fontRenderSpec.familyId,
        fontRenderSpec.variantId,
        fontRenderSpec.revision,
    ) {
        ReaderWebViewSetupReloadKey(
            initialProgress = chapterPosition.progress,
            initialFragment = chapterFragment,
            scanNonJapaneseText = scanNonJapaneseText,
            contentLanguageProfile = contentLanguageProfile,
            fontFaceUrl = fontFaceUrl,
            fontFamilyId = fontRenderSpec.familyId,
            fontVariantId = fontRenderSpec.variantId,
            fontRevision = fontRenderSpec.revision,
        )
    }
    val loadKey = readerWebViewLoadKey(
        baseUrl = baseUrl,
        readerContentReloadKey = readerContentReloadKey,
        readerSetupReloadKey = readerSetupReloadKey,
        webViewViewportSize = webViewViewportSize,
    )
    val bookLayoutKey = if (wholeBook) ContinuousBookLayout(
        readerContentReloadKey, readerSetupReloadKey.copy(initialProgress = 0.0, initialFragment = null),
        webViewViewportSize,
    ) else null
    val restoreToken = readerWebViewRestoreToken(loadKey, webViewRestoreEpoch)
    // Include in-place changes which don't replace the primary document.
    val snapshotKey = remember(
        book, chapterPosition.index, restoreToken, appearanceUpdateKey, readerSettings.blurImages, chapterHighlightsJson,
    ) { Any() }
    val currentRestoreToken = rememberUpdatedState(restoreToken)
    val currentRestoreCheck = rememberUpdatedState<(String) -> Boolean> { token ->
        token == restoreToken && isRestoreCurrent()
    }
    fun setupScript(preview: ReaderChapterPosition? = null, token: String = restoreToken) = readerSetupScript(
        initialProgress = preview?.progress ?: chapterPosition.progress,
        initialFragment = if (preview == null) chapterFragment else null,
        settings = readerSettings,
        fontFaceUrl = fontFaceUrl,
        fontRenderSpec = fontRenderSpec,
        systemDark = systemDark,
        scanNonJapaneseText = scanNonJapaneseText,
        contentLanguageProfile = contentLanguageProfile,
        webViewViewportCssSize = webViewViewportCssSize,
        sasayakiTextColor = sasayakiTextColor,
        sasayakiBackgroundColor = sasayakiBackgroundColor,
        sasayakiCuesJson = if (preview == null) chapterSasayakiCuesJson else null,
        highlightsJson = if (preview == null) chapterHighlightsJson else previewHighlights(preview.index),
        restoreToken = token,
        assets = readerWebAssets,
        initialChapterIndex = preview?.index ?: chapterPosition.index,
        previewOnly = preview != null,
    )
    LaunchedEffect(readerWebView, readerAppearanceScript, isWebViewRestoring) {
        if (!isWebViewRestoring) readerWebView?.evaluateJavascript(readerAppearanceScript, null)
    }
    LaunchedEffect(readerWebView, wholeBook, readerSettings.blurImages, isWebViewRestoring) {
        if (wholeBook && !isWebViewRestoring) {
            readerWebView?.evaluateJavascript("window.hoshiReaderMediaSemantics?.setImageBlur(${readerSettings.blurImages})", null)
        }
    }
    LaunchedEffect(readerWebView, restoreToken, readerSettings.usesPageCounts, isWebViewRestoring) {
        readerWebView?.evaluateJavascript("window.hoshiReaderPageReporting = ${readerSettings.usesPageCounts}; window.hoshiReader?.notifyPageChanged?.();", null)
    }
    val currentOnRestoreAccepted = rememberUpdatedState<(WebView, String) -> ReaderRestoreCompletionAction?> { restoredWebView, reportedRestoreToken ->
        if (!restoredWebView.acceptsReaderUpdates()) return@rememberUpdatedState null
        if (restoredWebView != readerWebView || reportedRestoreToken != restoreToken) return@rememberUpdatedState null
        (restoredWebView as HoshiReaderWebView).continuousDocumentKey = bookLayoutKey
        readerRestoreCompletionAfterVisibleAction(
            chapterFragment = chapterFragment,
            evaluateProgress = { callback ->
                restoredWebView.evaluateJavascript(ReaderPaginationScripts.progressInvocation(), callback)
            },
            onSaveProgress = currentOnSaveBookmark.value,
            onRestoreCompleted = currentOnRestoreCompleted.value,
            beforeVisible = currentOnBeforeRestoreVisible.value(restoredWebView),
        )
    }
    LaunchedEffect(readerWebView, restoreToken, chapterSasayakiCuesJson, chapterCuesReady, chapterCuesVersion, isWebViewRestoring) {
        val webView = readerWebView ?: return@LaunchedEffect
        val cuesJson = chapterSasayakiCuesJson ?: "[]"
        if (isWebViewRestoring || !chapterCuesReady) return@LaunchedEffect
        if (webView.tag != restoreToken) return@LaunchedEffect
        webView.applyReaderSasayakiCues(restoreToken, cuesJson, chapterCuesVersion) {
            if (webView.tag == restoreToken && !currentIsWebViewRestoring.value && currentChapterCues.value == cuesJson && currentChapterCuesVersion.value === chapterCuesVersion) {
                currentOnPageCuesReady.value(webView)
            }
        }
    }
    LaunchedEffect(readerWebView, wholeBook, restoreToken, isWebViewRestoring, chapterHighlightsJson) {
        val webView = readerWebView ?: return@LaunchedEffect
        if (wholeBook && !isWebViewRestoring && webView.tag == restoreToken) {
            webView.evaluateJavascript("window.hoshiHighlights?.reconcileBookHighlights(${chapterHighlightsJson ?: "{}"})", null)
        }
    }
    val handleRendererTerminated: (WebView) -> Unit = { view ->
        val readerView = view as HoshiReaderWebView
        if (!readerView.isReleased) {
            if (readerWebView === view) readerWebView = null
            currentOnRendererTerminated.value(view)
            releaseReaderWebView(readerView)
        }
    }
    AndroidView(
        modifier = modifier
            .onSizeChanged(onReaderViewportSizeChanged)
            .background(Color(readerSettings.backgroundColor(systemDark))),
        factory = { context ->
            val host = ReaderPageTurnHost(context, pageSheet) { direction ->
                currentOnNavigatePage.value(direction, null)
            }
            host.reader.apply {
                this.onReaderInput = { currentOnReaderInput.value() }
                applyHoshiWebViewSecurityDefaults()
                installDocumentPreparation(readerWebAssets.readerDocumentPreparationJs)
                isVerticalScrollBarEnabled = false
                isHorizontalScrollBarEnabled = false
                this.onHighlightChanged = { color, id, result ->
                    currentOnHighlightChanged.value(color, id, result)
                }
                this.onTtsReplacementSelected = { selection -> currentOnTtsReplacementSelected.value(selection) }
                hideForReaderRestore()
                setBackgroundColor(android.graphics.Color.TRANSPARENT)
                addJavascriptInterface(ReaderPageBridge(this, { currentRestoreToken.value },
                    { currentPageReporting.value }, { currentOnPageChanged.value(it) }), "HoshiReaderPage")
                addJavascriptInterface(
                    ReaderSelectionBridge(this) { selection, selectionRects ->
                        if (acceptsReaderUpdates) currentOnTextSelected.value(selection, selectionRects)
                    },
                    "HoshiTextSelection",
                )
                addJavascriptInterface(
                    ReaderRestoreBridge(
                        this,
                        { currentChromeBackdrop.value() },
                        { token -> currentRestoreCheck.value(token) },
                    ) { restoredWebView, restoreToken ->
                        currentOnRestoreAccepted.value(restoredWebView, restoreToken)
                    },
                    "HoshiReaderRestore",
                )
                addJavascriptInterface(
                    ReaderImageTapBridge(this) { sourceUrl ->
                        if (acceptsReaderUpdates) currentOnImageTapped.value(sourceUrl)
                    },
                    "HoshiReaderImage",
                )
                ReaderLookupPopupWebBridge.install(this, readerPopupBridgeHolder, isActive = { acceptsReaderUpdates })
                readerWebView = this
                onWebViewReady(this)
            }
            host
        },
        update = { host ->
            val webView = host.reader
            if (!webView.acceptsReaderUpdates) return@AndroidView
            host.bind(
                readerSettings, readerSettings.backgroundColor(systemDark).toInt(),
                chapterPosition.index, restoreToken, webViewRestoreEpoch, isWebViewRestoring, snapshotKey,
            ) { direction ->
                val target = when (direction) {
                    ReaderNavigationDirection.Forward -> chapterPosition.nextOrNull(book.chapters.lastIndex)
                    ReaderNavigationDirection.Backward -> chapterPosition.previousOrNull()
                } ?: return@bind null
                ReaderChapterPreview(
                    host, target, "https://appassets.androidplatform.net/epub/${book.chapters[target.index].href}",
                    readerWebAssets, ReaderWebResourceBridge(book, fontManager),
                    setupScript = { token -> setupScript(target, token) },
                    onRendererGone = host::onPreviewRendererGone,
                )
            }
            webView.ttsEnabled = ttsEnabled
            webView.updateNativePopupTheme(nativePopupDark, nativePopupEInk, nativePopupSurfaces.overlay.toArgb(), nativePopupSurfaces.outline.toArgb())
            fun selectAt(x: Float, y: Float, onBlankTap: () -> Unit) {
                val density = webView.resources.displayMetrics.density
                webView.evaluateJavascript(
                    ReaderSelectionCommand.SelectText(
                        x = androidPixelsToCssPixels(x, density),
                        y = androidPixelsToCssPixels(y, density),
                        maxLength = selectionScanLength,
                    ).source,
                ) { result ->
                    val selectionResult = ReaderSelectionResult.fromWebViewResult(result)
                    when {
                        selectionResult.isImageTap || selectionResult.isLinkTap -> Unit
                        selectionResult.isTextTap -> currentOnClearLookupPopup.value()
                        selectionResult.selectedNothing -> onBlankTap()
                    }
                }
            }
            fun shouldIgnoreReaderGestureEvent(event: MotionEvent): Boolean {
                // A visible chapter cover owns input until the primary is ready.
                // Its swipe listener can track the next drag without touching the DOM.
                if ((currentIsWebViewRestoring.value && !host.coveringChapter) || webView.isNativeSelectionActive()) {
                    return true
                }
                val density = webView.resources.displayMetrics.density
                return readerLookupPopupTouchBlocksReaderGesture(
                    popups = currentReaderPopupFrames.value,
                    x = androidPixelsToCssPixels(event.x, density).toDouble(),
                    y = androidPixelsToCssPixels(event.y, density).toDouble(),
                )
            }
            when (readerSettings.viewMode) {
                ReaderViewMode.Continuous -> {
                    webView.bindReaderTouchListener(readerSettings to selectionScanLength) {
                        ContinuousScrollTouchListener(
                            shouldIgnoreReaderGesture = ::shouldIgnoreReaderGestureEvent,
                            onTap = { x, y -> selectAt(x, y) { currentOnReaderTapOutside.value() } },
                            onScrollGesture = { currentOnReaderInteraction.value() },
                        )
                    }
                    webView.setOnScrollChangeListener(null)
                    webView.onContinuousScroll = { position, settled ->
                        if (!currentIsWebViewRestoring.value && position.index in book.chapters.indices) {
                            if (currentReaderPopupFrames.value.isNotEmpty()) currentOnClearLookupPopup.value()
                            val epoch = currentWebViewRestoreEpoch.value
                            webView.pendingContinuousSave = if (settled) null else {
                                { currentOnContinuousPosition.value(position, epoch, true) }
                            }
                            currentOnContinuousPosition.value(position, epoch, settled)
                        }
                    }
                }
                ReaderViewMode.Paginated,
                -> {
                    webView.pendingContinuousSave = null
                    webView.setOnScrollChangeListener(null)
                    webView.onContinuousScroll = null
                    webView.bindReaderTouchListener(readerSettings to selectionScanLength) {
                        val ordinary = object : SwipePageTouchListener(
                            configuration = ViewConfiguration.get(webView.context),
                            swipesEnabled = !readerSettings.disablePageSwipes,
                        ) {
                            override fun shouldIgnoreReaderGesture(event: MotionEvent): Boolean =
                                shouldIgnoreReaderGestureEvent(event)

                            override fun onTap(x: Float, y: Float) {
                                selectAt(x, y) {
                                    if (readerSettings.paragraphMode && readerSettings.paragraphClickAdvance &&
                                        currentReaderPopupFrames.value.isEmpty()
                                    ) {
                                        currentOnReaderInteraction.value()
                                        currentOnClearLookupPopup.value()
                                        currentOnNavigatePage.value(ReaderNavigationDirection.Forward, null)
                                    } else {
                                        currentOnReaderTapOutside.value()
                                    }
                                }
                            }

                            override fun onLeftSwipe() {
                                currentOnReaderInteraction.value()
                                currentOnClearLookupPopup.value()
                                val direction = readerNavigationDirectionForSwipe(
                                    isVerticalWriting = readerSettings.verticalWriting,
                                    swipeDirection = ReaderSwipeDirection.Left,
                                )
                                currentOnNavigatePage.value(direction, null)
                            }

                            override fun onRightSwipe() {
                                currentOnReaderInteraction.value()
                                currentOnClearLookupPopup.value()
                                val direction = readerNavigationDirectionForSwipe(
                                    isVerticalWriting = readerSettings.verticalWriting,
                                    swipeDirection = ReaderSwipeDirection.Right,
                                )
                                currentOnNavigatePage.value(direction, null)
                            }
                        }
                        ReaderPageTurnTouchListener(
                            host, readerSettings.verticalWriting, ordinary,
                        ) { direction, drag -> currentOnNavigatePage.value(direction, drag) }
                    }
                }
            }
            if (!readerWebViewReadyToLoad(webViewViewportSize) || !chapterCuesReady) return@AndroidView
            if (webView.tag != restoreToken) {
                if (!currentIsWebViewRestoring.value) {
                    currentOnRestoreStarted.value()
                    return@AndroidView
                }
                val previousLayout = webView.continuousDocumentKey
                currentOnBeforeDocumentLoad.value()
                webView.prepareForDocument(restoreToken)
                // Ruby preparation changes text nodes for vertical writing. Changing direction needs a fresh DOM and indexes.
                if (bookLayoutKey != null && previousLayout?.content?.verticalWriting == bookLayoutKey.content.verticalWriting) {
                    val layout = if (previousLayout == bookLayoutKey) "" else {
                        val css = readerDocumentCss(readerSettings, webViewViewportCssSize, fontFaceUrl, fontRenderSpec,
                            systemDark, sasayakiTextColor, sasayakiBackgroundColor, contentLanguageProfile, readerWebAssets)
                        """document.querySelectorAll('ruby.furigana-hidden').forEach(ruby => ruby.classList.remove('furigana-hidden'));
                           document.getElementById('hoshi-reader-content-style').textContent = ${readerJavaScriptStringLiteral(css)};
                           window.hoshiSelection.setupFurigana(${readerJavaScriptStringLiteral(readerSettings.furiganaMode.name)});
                           window.scanNonJapaneseText = $scanNonJapaneseText;
                           ${ReaderPaginationScripts.configureContinuousViewportInvocation(readerSettings)};
                        """.trimIndent()
                    }
                    val fragment = chapterFragment?.let(::readerJavaScriptStringLiteral) ?: "null"
                    val token = readerJavaScriptStringLiteral(restoreToken)
                    webView.evaluateJavascript(
                        "$layout ${webView.stageChromeBackdrop(currentChromeBackdrop.value())} " +
                            "window.hoshiReader.jumpToChapter(${chapterPosition.index}, ${chapterPosition.progress}, $fragment, $token)",
                        null,
                    )
                    return@AndroidView
                }
                webView.continuousDocumentKey = null
                webView.hideForReaderRestore()
                webView.webViewClient = EpubWebViewClient(
                    book = book,
                    resources = ReaderWebResourceBridge(book, fontManager, documentCache),
                    onInternalLink = onInternalLink,
                    popupResourceHandler = { currentReaderPopupResourceHandler.value },
                    onRendererTerminated = handleRendererTerminated,
                ) { view ->
                    if (view.tag != restoreToken) return@EpubWebViewClient
                    val initialBackdrop = webView.stageChromeBackdrop(currentChromeBackdrop.value())
                    view.evaluateReaderSetupScript(
                        source = "$initialBackdrop\n${setupScript()}",
                        restoreToken = restoreToken,
                        sasayakiCuesJson = chapterSasayakiCuesJson,
                        cuesVersion = chapterCuesVersion,
                    )
                }
                webView.loadUrl(baseUrl)
            }
        },
        onRelease = { host ->
            val webView = host.reader
            if (readerWebView == webView) {
                readerWebView = null
            }
            releaseReaderWebView(webView)
        },
    )
}

internal fun readerWebViewReadyToLoad(webViewViewportSize: IntSize): Boolean =
    webViewViewportSize != IntSize.Zero

internal fun readerRestoreCompletionAfterVisibleAction(
    chapterFragment: String?,
    evaluateProgress: (((String?) -> Unit) -> Unit),
    onSaveProgress: (Double) -> Unit,
    onRestoreCompleted: () -> Unit,
    beforeVisible: ReaderRestoreBeforeVisibleAction? = null,
): ReaderRestoreCompletionAction = { show ->
    fun completeAfterVisible() {
        if (chapterFragment != null) {
            evaluateProgress { progressResult ->
                ReaderPaginationScripts.doubleResult(progressResult)?.let(onSaveProgress)
                onRestoreCompleted()
            }
        } else {
            onRestoreCompleted()
        }
    }

    if (beforeVisible != null) {
        beforeVisible(show, ::completeAfterVisible)
    } else {
        show(::completeAfterVisible)
    }
}

internal typealias ReaderRestoreShowAction = (onShown: () -> Unit) -> Unit
internal typealias ReaderRestoreCompletionAction = (ReaderRestoreShowAction) -> Unit
internal typealias ReaderRestoreBeforeVisibleAction = (ReaderRestoreShowAction, () -> Unit) -> Unit

internal data class ContinuousBookLayout(
    val content: ReaderContentReloadKey,
    val setup: ReaderWebViewSetupReloadKey,
    val viewport: IntSize,
)

internal data class ReaderWebViewSetupReloadKey(
    val initialProgress: Double,
    val initialFragment: String?,
    val scanNonJapaneseText: Boolean,
    val contentLanguageProfile: ContentLanguageProfile,
    val fontFaceUrl: String?,
    val fontFamilyId: String? = null,
    val fontVariantId: String? = null,
    val fontRevision: Long = 0,
)

internal data class ReaderAppearanceUpdateKey(
    val backgroundColorCss: String,
    val textColorCss: String,
    val eInkLineColorCss: String,
    val eInkModeCss: String,
    val verticalWritingCss: String,
    val textAnimation: Boolean,
    val textSpeed: Int,
    val sasayakiTextColorCss: String,
    val sasayakiBackgroundColorCss: String,
)

internal fun readerAppearanceUpdateKey(
    settings: ReaderSettings,
    systemDark: Boolean,
    sasayakiTextColor: Long,
    sasayakiBackgroundColor: Long,
): ReaderAppearanceUpdateKey =
    ReaderAppearanceUpdateKey(
        backgroundColorCss = settings.backgroundColorCss(systemDark),
        textColorCss = settings.textColorCss(systemDark),
        eInkLineColorCss = if (settings.usesDarkInterface(systemDark)) "#fff" else "#000",
        eInkModeCss = if (settings.eInkMode) "1" else "0",
        verticalWritingCss = if (settings.verticalWriting) "1" else "0",
        textAnimation = settings.textAnimation,
        textSpeed = settings.textSpeed.coerceParagraphTextSpeed(),
        sasayakiTextColorCss = sasayakiTextColor.toReaderCssColor(),
        sasayakiBackgroundColorCss = sasayakiBackgroundColor.toReaderCssColor(includeAlpha = true),
    )

internal fun readerWebViewLoadKey(
    baseUrl: String,
    readerContentReloadKey: ReaderContentReloadKey,
    readerSetupReloadKey: ReaderWebViewSetupReloadKey,
    webViewViewportSize: IntSize,
): String =
    "$baseUrl#${readerContentReloadKey.hashCode()}#${readerSetupReloadKey.hashCode()}#$webViewViewportSize"

internal fun readerWebViewRestoreToken(loadKey: String, restoreEpoch: Int): String =
    "$loadKey#$restoreEpoch"

internal fun readerShouldReserveSasayakiTopToggle(bookRoot: File?, settings: SasayakiSettings): Boolean =
    settings.enabled &&
        settings.showReaderToggle &&
        bookRoot?.resolve(ReaderSasayakiPlaybackFileName)?.isFile == true

internal fun readerSelectionMaxLength(settings: DictionarySettings): Int =
    settings.normalized().scanLength

internal fun WebView.readerNativeSelectionState(): StateFlow<Boolean>? =
    (this as? HoshiReaderWebView)?.nativeSelectionState

private fun WebView.acceptsReaderUpdates(): Boolean =
    (this as? HoshiReaderWebView)?.acceptsReaderUpdates != false

internal class ReaderPageBridge(
    private val webView: HoshiReaderWebView,
    private val expectedToken: () -> String,
    private val reporting: () -> Boolean,
    private val onPageChanged: (Int) -> Unit,
) {
    @JavascriptInterface fun postMessage(documentToken: String, page: Int) {
        webView.post {
            if (webView.acceptsReaderUpdates && webView.tag == documentToken &&
                expectedToken() == documentToken && reporting() && page >= 0) {
                onPageChanged(page)
            }
        }
    }
}

internal class HoshiReaderWebView(context: Context) : HoshiWebView(context) {
    var onReaderInput: () -> Unit = {}
    private var isClosing = false

    var isReleased = false
        private set

    val acceptsReaderUpdates: Boolean get() = !isClosing && !isReleased

    /** Close is separate from release: Compose still owns detachment and destruction. */
    fun beginClose() {
        if (!acceptsReaderUpdates) return
        pageTurnHost?.abort()
        isClosing = true
        animate().cancel()
        readerRestoreGenerations.remove(this)
        readerAppliedSasayakiCues.remove(this)
        readerPageTurnProgressRequestIds.remove(this)
    }

    private var documentPreparationScript: ScriptHandler? = null

    fun installDocumentPreparation(source: String) {
        if (!acceptsReaderUpdates || documentPreparationScript != null) return
        documentPreparationScript = installReaderPreparationScript(source)
    }

    override fun evaluateJavascript(script: String, resultCallback: ValueCallback<String?>?) {
        if (!acceptsReaderUpdates) return
        super.evaluateJavascript(script, resultCallback?.let { callback ->
            ValueCallback { result -> if (acceptsReaderUpdates) callback.onReceiveValue(result) }
        })
    }

    private var appliedChromeBackdrop: Pair<Any, ReaderChromeBackdrop>? = null
    var chromeBackdropReady by mutableStateOf(false)
        private set

    fun hasStagedChromeBackdrop(backdrop: ReaderChromeBackdrop): Boolean =
        appliedChromeBackdrop == (tag to backdrop)

    fun stageChromeBackdrop(backdrop: ReaderChromeBackdrop): String {
        appliedChromeBackdrop = tag?.let { it to backdrop }
        if (!backdrop.visible) chromeBackdropReady = false
        return ReaderPaginationScripts.chromeBackdropInvocation(backdrop)
    }

    fun markChromeBackdropReady() {
        chromeBackdropReady = appliedChromeBackdrop?.second?.visible == true
    }

    fun syncChromeBackdrop(backdrop: ReaderChromeBackdrop, restoring: Boolean) {
        val token = tag ?: return
        if (restoring || !acceptsReaderUpdates || hasStagedChromeBackdrop(backdrop)) return
        val update = stageChromeBackdrop(backdrop)
        val request = appliedChromeBackdrop
        evaluateJavascript(update) {
            if (tag != token || appliedChromeBackdrop !== request) return@evaluateJavascript
            postInvalidateOnAnimation()
            if (backdrop.visible && !chromeBackdropReady) {
                postVisualStateCallback(0L, object : VisualStateCallback() {
                    override fun onComplete(requestId: Long) {
                        if (acceptsReaderUpdates && tag == token && appliedChromeBackdrop === request) {
                            markChromeBackdropReady()
                        }
                    }
                })
            }
        }
    }

    var onHighlightChanged: (HighlightColor, String, ReaderHighlightResult) -> Unit = { _, _, _ -> }
    var ttsEnabled: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            nativeSelectionActionMode?.invalidate()
        }
    var onTtsReplacementSelected: (ReaderSelectionData) -> Unit = {}
    fun captureTtsReplacementSelection(mode: ActionMode) {
        if (!ttsEnabled) return
        evaluateJavascript(ReaderSelectionCommand.NativeContext.source) { result ->
            val selection = ReaderSelectionBridgePayload.fromJson(result.orEmpty()) ?: return@evaluateJavascript
            mode.finish()
            if (ttsEnabled) onTtsReplacementSelected(selection)
        }
    }
    private var readerTouchListener: View.OnTouchListener? = null
    private var readerTouchListenerKey: Any? = null
    fun bindReaderTouchListener(key: Any, create: () -> View.OnTouchListener) {
        if (readerTouchListenerKey == key) return
        readerTouchListenerKey = key
        readerTouchListener = create()
        setOnTouchListener(readerTouchListener)
    }
    var onContinuousScroll: ((ReaderChapterPosition, Boolean) -> Unit)? = null
    var pendingContinuousSave: (() -> Unit)? = null
    var continuousDocumentKey: ContinuousBookLayout? = null
    private var documentHasSelection = false
    private val nativeSelectionActivity = MutableStateFlow(false)
    val nativeSelectionState: StateFlow<Boolean> get() = nativeSelectionActivity
    private var nativeSelectionActionMode: ActionMode? = null
    private var nativeSelectionContentRect: Rect? = null
    private var nativeSelectionFallbackRect: Rect? = null
    private var nativeSelectionAnchorRequested = false
    private var nativeSelectionAnchorGeneration = 0
    private data class SelectionMenuRecoveryRequest(val id: Int, val documentToken: String)
    private data class SelectionMenuRecoveryTouch(val downTime: Long, val x: Float, val y: Float)
    private var selectionMenuRecoveryRequest: SelectionMenuRecoveryRequest? = null
    private var selectionMenuRecoveryTouch: SelectionMenuRecoveryTouch? = null
    private val finishSelectionMenuRecoveryTouch = Runnable {
        val touch = selectionMenuRecoveryTouch ?: return@Runnable
        selectionMenuRecoveryTouch = null
        dispatchSelectionMenuRecoveryTouch(touch, MotionEvent.ACTION_UP)
    }
    private var highlightColorPopup: PopupWindow? = null
    private var selectionHighlightPending = false

    init {
        addJavascriptInterface(ReaderContinuousScrollBridge(this), "HoshiReaderScroll")
        addJavascriptInterface(object {
            @JavascriptInterface
            fun postMessage(active: Boolean, restoreToken: String) {
                post {
                    if (acceptsReaderUpdates && tag == restoreToken) {
                        documentHasSelection = active
                        if (!active) cancelSelectionMenuRecoveryTouch()
                        updateNativeSelectionActivity()
                    }
                }
            }
            @JavascriptInterface
            fun recoverMenu(request: Int, restoreToken: String) {
                post {
                    if (acceptsReaderUpdates && tag == restoreToken) recoverNativeSelectionMenu(request, restoreToken)
                }
            }

            @JavascriptInterface
            fun invalidateMenuAnchor(request: Int, restoreToken: String) {
                post {
                    if (acceptsReaderUpdates && tag == restoreToken && request == nativeSelectionAnchorGeneration) {
                        nativeSelectionFallbackRect = null
                        nativeSelectionAnchorGeneration++
                        cancelSelectionMenuRecoveryTouch()
                        // Do not remeasure while handles are moving. A new native
                        // ActionMode may request a fresh anchor after the gesture.
                        nativeSelectionActionMode?.invalidateContentRect()
                    }
                }
            }
        }, "HoshiNativeSelection")
    }

    fun isNativeSelectionActive(): Boolean = nativeSelectionActivity.value

    fun prepareForDocument(restoreToken: String) {
        if (!acceptsReaderUpdates) return
        pendingContinuousSave = null
        tag = restoreToken
        appliedChromeBackdrop = null
        chromeBackdropReady = false
        clearNativeSelectionState()
    }

    private fun clearNativeSelectionState() {
        cancelSelectionMenuRecoveryTouch()
        documentHasSelection = false
        selectionHighlightPending = false
        nativeSelectionActionMode?.finish()
        setNativeSelectionActionMode(null)
    }

    fun clearNativeSelectionActionMode(mode: ActionMode) {
        if (nativeSelectionActionMode === mode) setNativeSelectionActionMode(null)
    }
    fun setNativeSelectionActionMode(mode: ActionMode?) {
        nativeSelectionActionMode = mode
        nativeSelectionFallbackRect = null
        nativeSelectionAnchorRequested = false
        nativeSelectionAnchorGeneration++
        if (mode == null) {
            nativeSelectionContentRect = null
            dismissHighlightColorPopup()
        }
        updateNativeSelectionActivity()
    }

    private fun updateNativeSelectionActivity() {
        nativeSelectionActivity.value =
            documentHasSelection || nativeSelectionActionMode != null || selectionHighlightPending || highlightColorPopup != null
    }

    fun setNativeSelectionContentRect(rect: Rect) {
        nativeSelectionContentRect = Rect(rect)
    }

    fun resolveNativeSelectionContentRect(mode: ActionMode, rect: Rect) {
        if (!rect.isEmpty && Rect.intersects(rect, Rect(0, 0, width, height))) return
        nativeSelectionFallbackRect?.let { rect.set(it); return }
        if (nativeSelectionAnchorRequested || nativeSelectionActionMode !== mode) return
        nativeSelectionAnchorRequested = true
        val documentToken = tag
        val generation = nativeSelectionAnchorGeneration
        // A fresh delegate read cannot repair Chromium's empty/offscreen bounds.
        // Query the visible DOM selection once for this ActionMode instead.
        evaluateJavascript(ReaderSelectionCommand.NativeMenuRect(generation).source) { result ->
            if (tag != documentToken || nativeSelectionActionMode !== mode ||
                generation != nativeSelectionAnchorGeneration) return@evaluateJavascript
            val anchor = ReaderNativeSelectionMenuRect.fromJavascriptResult(result) ?: return@evaluateJavascript
            val scale = width / anchor.viewportWidth
            val fallback = Rect(
                (anchor.left * scale).roundToInt(), (anchor.top * scale).roundToInt(),
                (anchor.right * scale).roundToInt(), (anchor.bottom * scale).roundToInt(),
            )
            if (!fallback.intersect(0, 0, width, height)) return@evaluateJavascript
            nativeSelectionFallbackRect = fallback
            mode.invalidateContentRect()
        }
    }

    private fun recoverNativeSelectionMenu(request: Int, documentToken: String) {
        if (selectionMenuRecoveryTouch != null) return
        val recoveryRequest = SelectionMenuRecoveryRequest(request, documentToken)
        selectionMenuRecoveryRequest = recoveryRequest
        fun discardRequest() {
            if (selectionMenuRecoveryRequest === recoveryRequest) cancelSelectionMenuRecoveryTouch()
        }
        val mode = nativeSelectionActionMode
        val generation = nativeSelectionAnchorGeneration
        evaluateJavascript(ReaderSelectionCommand.TakeMenuRecovery(request, generation).source) { result ->
            if (selectionMenuRecoveryRequest !== recoveryRequest ||
                tag != documentToken || nativeSelectionActionMode !== mode ||
                generation != nativeSelectionAnchorGeneration ||
                selectionMenuRecoveryTouch != null ||
                !isAttachedToWindow || !hasWindowFocus()) {
                discardRequest()
                return@evaluateJavascript
            }
            val point = ReaderNativeSelectionMenuPoint.fromJavascriptResult(result) ?: run {
                discardRequest()
                return@evaluateJavascript
            }
            val scale = width / point.viewportWidth
            val x = (point.x * scale).toFloat()
            val y = (point.y * scale).toFloat()
            if (x !in 0f..<width.toFloat() || y !in 0f..<height.toFloat()) {
                discardRequest()
                return@evaluateJavascript
            }
            // A long press inside the selected range preserves it and lets WebView
            // own its ActionMode. Mouse events instead open a separate dropdown on
            // large screens, bypassing our Highlight/Replace ActionMode callback.
            val touch = SelectionMenuRecoveryTouch(SystemClock.uptimeMillis(), x, y)
            selectionMenuRecoveryTouch = touch
            dispatchSelectionMenuRecoveryTouch(touch, MotionEvent.ACTION_DOWN)
            // Chromium waits for tap timeout + long-press timeout. Ending at
            // that threshold can race its timer and turn recovery into a tap.
            val holdMillis = ViewConfiguration.getTapTimeout().toLong() + ViewConfiguration.getLongPressTimeout() + 100L
            postDelayed(finishSelectionMenuRecoveryTouch, holdMillis)
        }
    }

    private fun dispatchSelectionMenuRecoveryTouch(touch: SelectionMenuRecoveryTouch, action: Int) {
        val event = MotionEvent.obtain(touch.downTime, SystemClock.uptimeMillis(), action, 1,
            arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER }),
            arrayOf(MotionEvent.PointerCoords().apply {
                x = touch.x; y = touch.y
                pressure = if (action == MotionEvent.ACTION_DOWN) 1f else 0f
            }),
            0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
        // Bypass the app's page/tap listener; this gesture belongs to WebView.
        try { super.onTouchEvent(event) } finally { event.recycle() }
    }

    private fun cancelSelectionMenuRecoveryTouch() {
        // Cancel queued JS replies as well as an already-started touch.
        selectionMenuRecoveryRequest?.let { request ->
            selectionMenuRecoveryRequest = null
            if (acceptsReaderUpdates) evaluateJavascript(ReaderSelectionCommand.CancelMenuRecovery(request.id, request.documentToken).source, null)
        }
        val touch = selectionMenuRecoveryTouch ?: return
        selectionMenuRecoveryTouch = null
        removeCallbacks(finishSelectionMenuRecoveryTouch)
        dispatchSelectionMenuRecoveryTouch(touch, MotionEvent.ACTION_CANCEL)
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        onReaderInput()
        return super.dispatchTouchEvent(event)
    }

    // WebView handles clicks. This override only cancels pending selection recovery.
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        cancelSelectionMenuRecoveryTouch()
        return super.onTouchEvent(event)
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        if (!hasWindowFocus) cancelSelectionMenuRecoveryTouch()
        super.onWindowFocusChanged(hasWindowFocus)
    }

    fun prepareHighlightColorPicker(mode: ActionMode) {
        val anchor = nativeSelectionContentRect?.let { Rect(it) }
        evaluateJavascript(ReaderHighlightCommand.PrepareSelection.source) { result ->
            if (result?.trim() == "true") {
                selectionHighlightPending = true
                mode.finish()
                post { showHighlightColorPicker(anchor) }
            }
        }
    }

    private var nativePopupTheme: Pair<Boolean, Boolean>? = null
    private var nativePopupBackground = AndroidColor.WHITE
    private var nativePopupOutline = 0x22000000

    fun updateNativePopupTheme(dark: Boolean, eInk: Boolean, background: Int, outline: Int) {
        val next = dark to eInk
        if (nativePopupTheme != null && (nativePopupTheme != next || nativePopupBackground != background || nativePopupOutline != outline)) {
            nativeSelectionActionMode?.finish()
            dismissHighlightColorPopup()
        }
        nativePopupTheme = next
        nativePopupBackground = background
        nativePopupOutline = outline
    }

    fun showHighlightColorPicker(anchorRect: Rect? = nativeSelectionContentRect) {
        if (!acceptsReaderUpdates) return
        dismissHighlightColorPopup()
        val density = resources.displayMetrics.density
        val popupContent = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            background = GradientDrawable().apply {
                setColor(nativePopupBackground)
                cornerRadius = 20f * density
                setStroke((1f * density).toInt().coerceAtLeast(1), nativePopupOutline)
            }
            elevation = 8f * density
            val paddingHorizontal = (ReaderHighlightSelectionMenu.colorPickerHorizontalPaddingDp * density).toInt()
            val paddingVertical = (ReaderHighlightSelectionMenu.colorPickerVerticalPaddingDp * density).toInt()
            setPadding(paddingHorizontal, paddingVertical, paddingHorizontal, paddingVertical)
            ReaderHighlightSelectionMenu.colorItems.forEach { item ->
                addView(highlightColorButton(item, density))
            }
        }
        popupContent.measure(
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
        )
        highlightColorPopup = PopupWindow(
            popupContent,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            false,
        ).apply {
            isOutsideTouchable = true
            setBackgroundDrawable(AndroidColor.TRANSPARENT.toDrawable())
            elevation = 8f * density
            setOnDismissListener {
                highlightColorPopup = null
                updateNativeSelectionActivity()
            }
        }
        selectionHighlightPending = false
        updateNativeSelectionActivity()

        val location = IntArray(2)
        getLocationOnScreen(location)
        val margin = (16f * density).toInt()
        val screenWidth = resources.displayMetrics.widthPixels
        val screenHeight = resources.displayMetrics.heightPixels
        val popupWidth = popupContent.measuredWidth
        val popupHeight = popupContent.measuredHeight
        val anchor = anchorRect?.let {
            ReaderHighlightSelectionAnchor(
                left = it.left,
                top = it.top,
                right = it.right,
                bottom = it.bottom,
            )
        }
        val position = ReaderHighlightSelectionMenu.colorPickerPopupPosition(
            viewLeft = location[0],
            viewTop = location[1],
            viewWidth = width,
            screenWidth = screenWidth,
            screenHeight = screenHeight,
            popupWidth = popupWidth,
            popupHeight = popupHeight,
            margin = margin,
            anchor = anchor,
        )
        highlightColorPopup?.showAtLocation(this, Gravity.NO_GRAVITY, position.x, position.y)
    }

    private fun highlightColorButton(item: ReaderHighlightSelectionMenuItem, density: Float): TextView {
        val touchTargetSize = (ReaderHighlightSelectionMenu.colorPickerTouchTargetSizeDp * density).toInt()
        val swatchInset = (
            (ReaderHighlightSelectionMenu.colorPickerTouchTargetSizeDp - ReaderHighlightSelectionMenu.colorPickerSwatchSizeDp) *
                density / 2f
            ).toInt()
        val margin = (ReaderHighlightSelectionMenu.colorPickerButtonMarginDp * density).toInt()
        return TextView(context).apply {
            contentDescription = item.title
            background = InsetDrawable(
                GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(item.color.swatchArgb.toInt())
                },
                swatchInset,
            )
            setOnClickListener { createHighlightFromNativeSelection(item.color) }
            layoutParams = LinearLayout.LayoutParams(touchTargetSize, touchTargetSize).apply {
                setMargins(margin, 0, margin, 0)
            }
        }
    }

    fun createHighlightFromNativeSelection(color: HighlightColor) {
        if (!acceptsReaderUpdates) return
        val mode = nativeSelectionActionMode
        val id = UUID.randomUUID().toString()
        selectionHighlightPending = true
        dismissHighlightColorPopup()
        evaluateJavascript(ReaderHighlightCommand.Create(color, id).source) { result ->
            ReaderHighlightResult.fromWebViewResult(result)?.let { change ->
                onHighlightChanged(color, id, change)
            }
            mode?.finish()
            selectionHighlightPending = false
            updateNativeSelectionActivity()
        }
    }

    private fun dismissHighlightColorPopup() {
        highlightColorPopup?.dismiss()
        highlightColorPopup = null
        updateNativeSelectionActivity()
    }

    override fun startActionMode(callback: ActionMode.Callback): ActionMode? =
        super.startActionMode(ReaderHighlightActionModeCallback(this, callback))

    override fun startActionMode(callback: ActionMode.Callback, type: Int): ActionMode? =
        super.startActionMode(ReaderHighlightActionModeCallback(this, callback), type)

    fun releaseForDestroy() {
        isReleased = true
        documentPreparationScript?.removeReaderPreparationScript()
        documentPreparationScript = null
        removeJavascriptInterface("HoshiNativeSelection")
        removeJavascriptInterface("HoshiReaderScroll")
        onContinuousScroll = null
        readerTouchListener = null
        readerTouchListenerKey = null
        clearNativeSelectionState()
        onTtsReplacementSelected = {}
        onHighlightChanged = { _, _, _ -> }
    }
}

private class ReaderHighlightActionModeCallback(
    private val webView: HoshiReaderWebView,
    private val delegate: ActionMode.Callback,
) : ActionMode.Callback2() {
    override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
        addHighlightMenu(menu)
        val created = delegate.onCreateActionMode(mode, menu)
        if (created) {
            webView.setNativeSelectionActionMode(mode)
            addHighlightMenu(menu)
        }
        return created
    }

    override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean {
        addHighlightMenu(menu)
        return delegate.onPrepareActionMode(mode, menu)
    }

    override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
        if (item.itemId == 0x484920) {
            webView.captureTtsReplacementSelection(mode)
            return true
        }
        if (item.itemId == ReaderHighlightSelectionMenu.parentItemId) {
            webView.prepareHighlightColorPicker(mode)
            return true
        }
        val color = ReaderHighlightSelectionMenu.colorForItemId(item.itemId)
        if (color != null) {
            webView.createHighlightFromNativeSelection(color)
            return true
        }
        return delegate.onActionItemClicked(mode, item)
    }

    override fun onDestroyActionMode(mode: ActionMode) {
        webView.clearNativeSelectionActionMode(mode)
        delegate.onDestroyActionMode(mode)
    }

    override fun onGetContentRect(mode: ActionMode, view: View, outRect: Rect) {
        if (delegate is ActionMode.Callback2) {
            delegate.onGetContentRect(mode, view, outRect)
        } else {
            super.onGetContentRect(mode, view, outRect)
        }
        webView.resolveNativeSelectionContentRect(mode, outRect)
        webView.setNativeSelectionContentRect(outRect)
    }

    private fun addHighlightMenu(menu: Menu) {
        if (!webView.ttsEnabled) menu.removeItem(0x484920)
        else if (menu.findItem(0x484920) == null) menu.add(ReaderHighlightSelectionMenu.groupId, 0x484920, 1, R.string.tts_replace).setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
        if (menu.findItem(ReaderHighlightSelectionMenu.parentItemId) != null) return
        ReaderHighlightSelectionMenu.actionModeItems.forEach { item ->
            menu.add(
                ReaderHighlightSelectionMenu.groupId,
                item.id,
                item.order,
                webView.context.getString(R.string.reader_highlight_action),
            ).setShowAsAction(item.showAsAction)
        }
    }
}

internal class EpubWebViewClient(
    private val book: EpubBook,
    private val resources: ReaderWebResourceBridge,
    private val onInternalLink: (ReaderInternalLinkTarget) -> Unit,
    private val popupResourceHandler: () -> ReaderLookupPopupResourceHandler?,
    private val onRendererTerminated: (WebView) -> Unit,
    private val onReaderPageFinished: (WebView) -> Unit,
) : WebViewClient() {

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
        if (!view.acceptsReaderUpdates()) return true
        val uri = request.url ?: return false
        if (isExternalReaderWebLink(uri.scheme, uri.host)) {
            if (request.isForMainFrame && request.hasGesture()) view.context.openPopupExternalLink(uri.toString())
            return true
        }
        val target = book.resolveInternalReaderLink(uri.toString()) ?: return false
        onInternalLink(target)
        return true
    }

    override fun onPageFinished(view: WebView, url: String?) {
        if (!view.acceptsReaderUpdates()) return
        super.onPageFinished(view, url)
        if ((url ?: return).toUri().host == "appassets.androidplatform.net") {
            onReaderPageFinished(view)
        }
    }

    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
        val uri = request.url ?: return null
        return popupResourceHandler()?.handle(uri)
            ?: resources.resourceForUrl(uri.toString())?.toWebResourceResponse()
    }

    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
        onRendererTerminated(view)
        return true
    }
}

private fun readerDocumentCss(
    settings: ReaderSettings,
    webViewViewportCssSize: IntSize,
    fontFaceUrl: String?,
    fontRenderSpec: ReaderFontRenderSpec?,
    systemDark: Boolean,
    sasayakiTextColor: Long,
    sasayakiBackgroundColor: Long,
    contentLanguageProfile: ContentLanguageProfile,
    assets: ReaderWebAssets,
): String {
    val viewportLayout = readerViewportCssLayout(
        settings = settings,
        viewportCssWidth = webViewViewportCssSize.width,
        viewportCssHeight = webViewViewportCssSize.height,
    )
    return ReaderContentStyles.css(
        settings = settings,
        fontFaceUrl = fontFaceUrl,
        fontRenderSpec = fontRenderSpec,
        systemDark = systemDark,
        sasayakiTextColor = sasayakiTextColor,
        sasayakiBackgroundColor = sasayakiBackgroundColor,
        contentLanguageProfile = contentLanguageProfile,
        readerCssTemplate = assets.readerCss,
    ).let { css ->
        "${viewportLayout.cssVariables()}\n$css"
    }
}

internal fun readerSetupScript(
    initialProgress: Double,
    initialFragment: String?,
    settings: ReaderSettings,
    fontFaceUrl: String?,
    fontRenderSpec: ReaderFontRenderSpec?,
    systemDark: Boolean,
    scanNonJapaneseText: Boolean,
    contentLanguageProfile: ContentLanguageProfile,
    webViewViewportCssSize: IntSize,
    sasayakiTextColor: Long,
    sasayakiBackgroundColor: Long,
    sasayakiCuesJson: String?,
    highlightsJson: String?,
    restoreToken: String,
    assets: ReaderWebAssets,
    measurementOnly: Boolean = false,
    initialChapterIndex: Int = 0,
    previewOnly: Boolean = false,
): String {
    val eInkMode = readerJavaScriptStringLiteral(if (settings.eInkMode) "true" else "false")
    val contentLanguageTag = readerJavaScriptStringLiteral(contentLanguageProfile.htmlLang)
    val selectionLanguageId = readerJavaScriptStringLiteral(contentLanguageProfile.dictionaryLanguageId)
    val css = readerJavaScriptStringLiteral(readerDocumentCss(settings, webViewViewportCssSize, fontFaceUrl, fontRenderSpec,
        systemDark, sasayakiTextColor, sasayakiBackgroundColor, contentLanguageProfile, assets))
    val selectionSupportScript = assets.selectionSupportJs(contentLanguageProfile)
    val selectionScript = assets.selectionJs
    val paginationScript = ReaderPaginationScripts.shellScriptWithRestoreToken(
        initialProgress = initialProgress,
        initialFragment = initialFragment,
        settings = settings,
        sasayakiCuesJson = sasayakiCuesJson,
        highlightsJson = highlightsJson,
        restoreToken = restoreToken,
        assets = assets,
        measurementOnly = measurementOnly,
        initialChapterIndex = initialChapterIndex,
    ).scriptTagBody()
    return """
        (async function() {
          document.documentElement.dataset.hoshiReaderEinkMode = $eInkMode;
          document.documentElement.lang = $contentLanguageTag;
          document.documentElement.dataset.hoshiContentLanguage = $contentLanguageTag;
          var style = document.createElement('style');
          style.id = 'hoshi-reader-content-style';
          style.textContent = $css;
          document.head.appendChild(style);
          window.scanNonJapaneseText = $scanNonJapaneseText;
          $selectionSupportScript
          $selectionScript
          if (!${measurementOnly || previewOnly}) {
            window.hoshiSelection.configure({
              bridge: 'android-reader',
              nativeSelectionToken: ${readerJavaScriptStringLiteral(restoreToken)},
              language: $selectionLanguageId,
              linkTapResult: 'link',
              imageTapResult: 'image',
              rubyAwareRects: true,
              scaleRects: false
            });
            if (!document.getElementById('hoshi-reader-popup-host-script')) {
              var popupHostScript = document.createElement('script');
              popupHostScript.id = 'hoshi-reader-popup-host-script';
              popupHostScript.src = 'https://appassets.androidplatform.net/popup/reader-popup-host.js';
              document.head.appendChild(popupHostScript);
            }
          }
          window.hoshiReaderPageReporting = ${settings.usesPageCounts && !measurementOnly && !previewOnly};
          window.hoshiPageTurnPreview = $previewOnly;
          window.hoshiSelection.setupFurigana(${readerJavaScriptStringLiteral(settings.furiganaMode.name)});
          $paginationScript
        })();
    """
}

internal data class ReaderViewportCssLayout(
    val pageHeightPx: Int,
    val visibleHeightPx: Int,
    val pageWidthPx: Int,
    val verticalPaddingBlockPx: Double,
    val verticalPaddingGapPx: Double,
    val imageMaxWidthPx: Int,
    val imageMaxHeightPx: Int,
) {
    fun cssVariables(): String =
        """
        :root {
            --page-height: ${pageHeightPx}px;
            --hoshi-reader-visible-height: ${visibleHeightPx}px;
            --page-width: ${pageWidthPx}px;
            --hoshi-vertical-padding-block: ${verticalPaddingBlockPx.cssNumber()}px;
            --hoshi-vertical-padding-gap: ${verticalPaddingGapPx.cssNumber()}px;
            --hoshi-image-max-width: ${imageMaxWidthPx}px;
            --hoshi-image-max-height: ${imageMaxHeightPx}px;
        }
        """.trimIndent()
}

internal fun readerViewportCssLayout(
    settings: ReaderSettings,
    viewportCssWidth: Int,
    viewportCssHeight: Int,
): ReaderViewportCssLayout {
    val width = viewportCssWidth.coerceAtLeast(1)
    val height = viewportCssHeight.coerceAtLeast(1)
    val generatedLayout = ReaderGeneratedLayout.from(settings)
    val contentWidth = width * (1 - generatedLayout.viewportHorizontalPaddingRatio * 2)
    val contentHeight = height * (1 - generatedLayout.viewportVerticalPaddingRatio * 2)
    val imageMaxWidth = max(
        1,
        floor(contentWidth * generatedLayout.imageWidthViewportRatio).toInt() - generatedLayout.imageWidthReductionPx,
    )
    return ReaderViewportCssLayout(
        pageHeightPx = height,
        visibleHeightPx = contentHeight.roundToInt(),
        pageWidthPx = width,
        verticalPaddingBlockPx = height * (settings.verticalPadding / 200.0),
        verticalPaddingGapPx = height * (settings.verticalPadding / 100.0),
        imageMaxWidthPx = imageMaxWidth,
        imageMaxHeightPx = max(1, floor(contentHeight * generatedLayout.imageHeightViewportRatio).toInt()),
    )
}

private fun readerAppearanceScript(
    appearanceUpdateKey: ReaderAppearanceUpdateKey,
): String {
    val backgroundColor = readerJavaScriptStringLiteral(appearanceUpdateKey.backgroundColorCss)
    val textColor = readerJavaScriptStringLiteral(appearanceUpdateKey.textColorCss)
    val eInkLineColor = readerJavaScriptStringLiteral(appearanceUpdateKey.eInkLineColorCss)
    val eInkMode = readerJavaScriptStringLiteral(appearanceUpdateKey.eInkModeCss)
    val verticalWriting = readerJavaScriptStringLiteral(appearanceUpdateKey.verticalWritingCss)
    val textAnimation = appearanceUpdateKey.textAnimation
    val textSpeed = appearanceUpdateKey.textSpeed
    val sasayakiText = readerJavaScriptStringLiteral(appearanceUpdateKey.sasayakiTextColorCss)
    val sasayakiBackground = readerJavaScriptStringLiteral(appearanceUpdateKey.sasayakiBackgroundColorCss)
    return """
        (function() {
          document.documentElement.style.setProperty('--hoshi-background-color', $backgroundColor);
          document.documentElement.style.setProperty('--hoshi-text-color', $textColor);
          document.documentElement.style.setProperty('--hoshi-eink-line-color', $eInkLineColor);
          document.documentElement.style.setProperty('--hoshi-reader-eink-mode', $eInkMode);
          document.documentElement.dataset.hoshiReaderEinkMode = $eInkMode === '1' ? 'true' : 'false';
          document.documentElement.style.setProperty('--hoshi-reader-vertical-writing', $verticalWriting);
          window.hoshiParagraph?.configureAnimation($textAnimation, $textSpeed);
          document.documentElement.style.setProperty('--hoshi-sasayaki-text-color', $sasayakiText);
          document.documentElement.style.setProperty('--hoshi-sasayaki-background-color', $sasayakiBackground);
          window.hoshiReader?.refreshSasayakiCuePresentation?.();
        })();
    """.trimIndent()
}

private fun String.scriptTagBody(): String =
    substringAfter("<script>").substringBeforeLast("</script>").trim()

internal fun readerJavaScriptStringLiteral(value: String): String =
    buildString(value.length + 2) {
        append('"')
        value.forEach { ch ->
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> append(ch)
            }
        }
        append('"')
    }

internal fun File.mediaType(): String = when (extension.lowercase()) {
    "ttf" -> "font/ttf"
    "otf" -> "font/otf"
    "woff" -> "font/woff"
    "woff2" -> "font/woff2"
    else -> "application/octet-stream"
}

internal fun WebView.navigatePage(
    direction: ReaderNavigationDirection,
    onLimit: () -> Boolean,
    onDisplayedProgress: (progress: Double) -> Unit,
    onSaveProgress: (progress: Double) -> Unit,
    drag: ReaderPageTurnStart? = null,
    clearOverlays: Boolean = false,
    canCommit: () -> Boolean = { true },
    onTurnAccepted: () -> Unit = {},
    onTurnCompleted: () -> Unit = {},
): Boolean {
    fun commit(kind: ReaderTurnCommit): Boolean {
        if (!canCommit()) return false
        if (kind == ReaderTurnCommit.Chapter) return onLimit()
        commitPage(direction, kind == ReaderTurnCommit.Preview, onLimit, onDisplayedProgress, onSaveProgress,
            onTurnAccepted, onTurnCompleted)
        return true
    }
    return pageTurnHost?.begin(direction, drag, clearOverlays, ::commit) ?: commit(ReaderTurnCommit.Direct)
}

private fun WebView.commitPage(
    direction: ReaderNavigationDirection,
    fromPreview: Boolean,
    onLimit: () -> Boolean,
    onDisplayedProgress: (Double) -> Unit,
    onSaveProgress: (Double) -> Unit,
    onTurnAccepted: () -> Unit,
    onTurnCompleted: () -> Unit,
) {
    val documentToken = tag
    val previewCommitted = if (fromPreview) pageTurnHost?.previewCommitCallback() else null
    val requestId = nextReaderPageTurnProgressRequestId()
    readerPageTurnProgressRequestIds[this] = requestId
    val command = if (fromPreview) ReaderPaginationScripts.commitTurn(direction) else ReaderPaginationScripts.paginateInvocation(direction)
    evaluateJavascript(command) { result ->
        if (tag != documentToken) return@evaluateJavascript
        val navigationResult = ReaderPaginationScripts.navigationResult(result)
        // A later blocked/limit request cannot undo an actual turn's audio pause.
        if (navigationResult == ReaderNavigationResult.Advanced) onTurnAccepted()
        if (readerPageTurnProgressRequestIds[this] != requestId) return@evaluateJavascript
        readerPageTurnProgressRequestIds.remove(this)
        when (navigationResult) {
            ReaderNavigationResult.Advanced -> {
                val progress = ReaderPaginationScripts.doubleResult(result) ?: return@evaluateJavascript
                onTurnCompleted()
                onDisplayedProgress(progress)
                onSaveProgress(progress)
            }
            ReaderNavigationResult.Blocked -> Unit
            ReaderNavigationResult.Limit -> {
                if (!fromPreview) onLimit()
            }
        }
        previewCommitted?.invoke(navigationResult == ReaderNavigationResult.Advanced)
    }
}

private fun nextReaderPageTurnProgressRequestId(): Long {
    readerPageTurnProgressRequestId += 1
    return readerPageTurnProgressRequestId
}

internal fun WebView.flushPendingProgressSave() {
    val view = this as? HoshiReaderWebView ?: return
    val save = view.pendingContinuousSave
    view.pendingContinuousSave = null
    save?.invoke()
}

internal class ContinuousScrollTouchListener(
    private val shouldIgnoreReaderGesture: (MotionEvent) -> Boolean,
    private val onTap: (Float, Float) -> Unit,
    private val onScrollGesture: () -> Unit,
) : View.OnTouchListener {
    private var downX = 0f
    private var downY = 0f
    private var downTime = 0L
    private var currentGestureIgnored = true
    private var gestureDocumentToken: Any? = null
    private val focusTracker = ReaderContinuousScrollFocusTracker()

    // This observer always returns false so WebView retains the gesture.
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouch(view: View, event: MotionEvent): Boolean {
        val webView = view as? HoshiReaderWebView ?: return false
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            gestureDocumentToken = webView.tag
            downX = event.x
            downY = event.y
            downTime = event.eventTime
            currentGestureIgnored = shouldIgnoreReaderGesture(event)
            focusTracker.onDown()
            return false
        }
        if (currentGestureIgnored || event.actionMasked == MotionEvent.ACTION_CANCEL ||
            event.actionMasked == MotionEvent.ACTION_POINTER_DOWN || webView.tag != gestureDocumentToken ||
            shouldIgnoreReaderGesture(event)
        ) {
            currentGestureIgnored = true
            return false
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                val panStarted = (0 until event.historySize).any { sample ->
                    focusTracker.onMove(event.getHistoricalX(sample) - downX, event.getHistoricalY(sample) - downY)
                } || focusTracker.onMove(event.x - downX, event.y - downY)
                if (panStarted) {
                    onScrollGesture()
                }
            }
            MotionEvent.ACTION_UP -> {
                currentGestureIgnored = true
                val dx = event.x - downX
                val dy = event.y - downY
                val elapsedMs = event.eventTime - downTime
                if (
                    !focusTracker.scrollGestureStarted &&
                    elapsedMs <= CONTINUOUS_READER_MAX_TAP_DURATION_MS &&
                    abs(dx) < CONTINUOUS_READER_TAP_SLOP &&
                    abs(dy) < CONTINUOUS_READER_TAP_SLOP
                ) {
                    onTap(event.x, event.y)
                }
            }
        }
        return false
    }
}

private const val CONTINUOUS_READER_TAP_SLOP = 12f
private const val CONTINUOUS_READER_MAX_TAP_DURATION_MS = 500L

internal class ReaderContinuousScrollFocusTracker {
    var scrollGestureStarted = false
        private set

    fun onDown() {
        scrollGestureStarted = false
    }

    fun onMove(dx: Float, dy: Float): Boolean {
        if (scrollGestureStarted) return false
        if (abs(dx) < CONTINUOUS_READER_TAP_SLOP && abs(dy) < CONTINUOUS_READER_TAP_SLOP) return false
        scrollGestureStarted = true
        return true
    }
}

internal class ReaderContinuousScrollBridge(private val webView: HoshiReaderWebView) {
    @JavascriptInterface
    fun postProgress(restoreToken: String, chapterIndex: Int, progress: Double, settled: Boolean) {
        webView.post {
            if (webView.acceptsReaderUpdates && webView.tag == restoreToken && progress.isFinite()) {
                webView.onContinuousScroll?.invoke(ReaderChapterPosition(chapterIndex, progress.coerceIn(0.0, 1.0)), settled)
            }
        }
    }
}

internal class ReaderRestoreBridge(
    private val webView: HoshiReaderWebView,
    private val chromeBackdrop: () -> ReaderChromeBackdrop,
    private val isRestoreCurrent: (String) -> Boolean,
    private val onRestoreAccepted: (WebView, String) -> ReaderRestoreCompletionAction?,
) {
    @JavascriptInterface
    fun postMessage(message: String) {
        webView.post {
            if (!webView.acceptsReaderUpdates || webView.tag != message || !isRestoreCurrent(message)) return@post
            val restoreCompletion = onRestoreAccepted(webView, message) ?: return@post
            webView.showAfterReaderRestore(chromeBackdrop, { isRestoreCurrent(message) }, restoreCompletion)
        }
    }
}

private class ReaderImageTapBridge(
    private val webView: WebView,
    private val onImageTapped: (String) -> Unit,
) {
    @JavascriptInterface
    fun postMessage(sourceUrl: String) {
        webView.post {
            onImageTapped(sourceUrl)
        }
    }
}

internal fun WebView.hideForReaderRestore() {
    animate().cancel()
    readerRestoreGenerations[this] = (readerRestoreGenerations[this] ?: 0L) + 1L
    alpha = 0f
}

private fun HoshiReaderWebView.showAfterReaderRestore(
    chromeBackdrop: () -> ReaderChromeBackdrop,
    isRestoreCurrent: () -> Boolean,
    restoreCompletion: ReaderRestoreCompletionAction,
) {
    animate().cancel()
    val generation = readerRestoreGenerations[this] ?: return
    val token = tag
    fun isCurrent() = acceptsReaderUpdates && tag == token &&
        readerRestoreGenerations[this] == generation && isRestoreCurrent()
    fun awaitBackdropPaint(onPaint: (ReaderChromeBackdrop) -> Unit) {
        if (!isCurrent()) return
        val backdrop = chromeBackdrop()
        if (!hasStagedChromeBackdrop(backdrop)) {
            evaluateJavascript(stageChromeBackdrop(backdrop)) { awaitBackdropPaint(onPaint) }
            return
        }
        postVisualStateCallback(generation, object : WebView.VisualStateCallback() {
            override fun onComplete(requestId: Long) {
                post { if (isCurrent()) onPaint(backdrop) }
            }
        })
        postInvalidateOnAnimation()
    }
    awaitBackdropPaint { paintedBackdrop ->
        restoreCompletion { onShown ->
            fun reveal(readyBackdrop: ReaderChromeBackdrop) {
                if (!isCurrent()) return
                // Narration can prepare a cue while focus and chrome settings change.
                if (readyBackdrop != chromeBackdrop() || !hasStagedChromeBackdrop(readyBackdrop)) {
                    awaitBackdropPaint(::reveal)
                    return
                }
                animate().cancel()
                alpha = 1f
                markChromeBackdropReady()
                onShown()
            }
            reveal(paintedBackdrop)
        }
    }
}

internal fun WebView.evaluateReaderSetupScript(
    source: String,
    restoreToken: String,
    sasayakiCuesJson: String? = null,
    cuesVersion: Any? = null,
) {
    if (!acceptsReaderUpdates()) return
    // Setup installs this snapshot before reporting restore completion; a missing
    // payload starts with empty cue state. Post-restore delivery must not repeat
    // that installation and invalidate the chapter's warmed text geometry.
    // A changed payload/version still takes the normal update path below.
    val snapshot = ReaderAppliedSasayakiCues(restoreToken, sasayakiCuesJson ?: "[]", cuesVersion)
    readerAppliedSasayakiCues[this] = ReaderSasayakiCueInstallation(snapshot)
    evaluateJavascript(source, null)
}

internal fun WebView.applyReaderSasayakiCues(loadKey: String, cuesJson: String, version: Any? = null, onReady: () -> Unit) {
    if (!acceptsReaderUpdates()) return
    val snapshot = ReaderAppliedSasayakiCues(loadKey, cuesJson, version)
    val current = readerAppliedSasayakiCues[this]
    if (current?.snapshot == snapshot) {
        val waiting = current.waiting
        if (waiting == null) onReady() else waiting += onReady
        return
    }
    val callbacks = mutableListOf(onReady)
    val installation = ReaderSasayakiCueInstallation(snapshot, callbacks)
    readerAppliedSasayakiCues[this] = installation
    evaluateJavascript(ReaderPaginationScripts.applySasayakiCuesInvocation(cuesJson)) {
        installation.waiting = null
        for (callback in callbacks) {
            if (!acceptsReaderUpdates() || readerAppliedSasayakiCues[this] !== installation) break
            callback()
        }
    }
}

private fun releaseReaderWebView(webView: HoshiReaderWebView) {
    if (webView.isReleased) return
    webView.pageTurnHost?.abort()
    webView.animate().cancel()
    webView.pendingContinuousSave = null
    readerRestoreGenerations.remove(webView)
    readerAppliedSasayakiCues.remove(webView)
    readerPageTurnProgressRequestIds.remove(webView)
    webView.releaseForDestroy()
    webView.clearTouchListener()
    webView.setOnScrollChangeListener(null)
    webView.webViewClient = WebViewClient()
    webView.removeJavascriptInterface("HoshiTextSelection")
    webView.removeJavascriptInterface("HoshiReaderPage")
    webView.removeJavascriptInterface("HoshiReaderRestore")
    webView.removeJavascriptInterface("HoshiReaderImage")
    webView.evaluateJavascript("window.hoshiParagraph?.finishTextAnimation()", null)
    webView.stopLoading()
    (webView.parent as? ViewGroup)?.removeView(webView)
    webView.destroy()
}

private data class ReaderAppliedSasayakiCues(
    val loadKey: String,
    val cuesJson: String,
    val version: Any?,
)

private class ReaderSasayakiCueInstallation(
    val snapshot: ReaderAppliedSasayakiCues,
    var waiting: MutableList<() -> Unit>? = null,
)

private val readerRestoreGenerations = WeakHashMap<WebView, Long>()
private val readerAppliedSasayakiCues = WeakHashMap<WebView, ReaderSasayakiCueInstallation>()
private val readerPageTurnProgressRequestIds = WeakHashMap<WebView, Long>()
private var readerPageTurnProgressRequestId = 0L


private const val ReaderSasayakiMatchFileName = "sasayaki_match.json"
private const val ReaderSasayakiPlaybackFileName = "sasayaki_playback.json"

internal fun androidPixelsToCssPixels(value: Float, density: Float): Float =
    value / density.coerceAtLeast(1f)
