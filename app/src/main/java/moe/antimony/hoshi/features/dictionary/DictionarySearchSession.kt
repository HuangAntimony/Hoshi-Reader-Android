package moe.antimony.hoshi.features.dictionary

import android.content.Context
import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.antimony.hoshi.features.reader.ReaderLookupPopupBridgeCallbackHolder
import moe.antimony.hoshi.features.reader.ReaderLookupPopupBridgeCallbacks
import moe.antimony.hoshi.features.reader.ReaderPopupHistoryCounts
import moe.antimony.hoshi.webview.clearTouchListener

/** UI-owned session: survives tab removal, but never outlives the shell's Activity composition. */
internal class DictionarySearchSession {
    var webView by mutableStateOf<WebView?>(null)
        private set
    val bridge = ReaderLookupPopupBridgeCallbackHolder()
    val rootAtTop = mutableStateOf(true)
    val childHistories = mutableStateOf<Map<String, ReaderPopupHistoryCounts>>(emptyMap())
    var profileId: String? = null
    var resetSearch: (() -> Unit)? = null
    var resetRendererState: (() -> Unit)? = null
    internal val resetVersion = mutableIntStateOf(0)
    var rendererVersion by mutableIntStateOf(0)
        private set
    private var readyRendererVersion by mutableIntStateOf(0)
    val readyToSync: Boolean get() = readyRendererVersion == rendererVersion
    private var contentReadyRendererVersion = 0
    private var rendererRetryAllowed by mutableStateOf(true)

    fun canAttachWebView(isActive: Boolean): Boolean =
        webView != null || (isActive && rendererRetryAllowed)

    fun allowRendererRetry() {
        rendererRetryAllowed = true
    }

    fun obtainWebView(context: Context, factory: (Context) -> WebView): WebView =
        webView ?: factory(context).also { webView = it }

    fun ownsWebView(view: WebView): Boolean = webView === view

    fun markRendererReady(view: WebView) {
        if (ownsWebView(view)) readyRendererVersion = rendererVersion
    }

    fun markRootContentReady(view: WebView) {
        if (ownsWebView(view)) contentReadyRendererVersion = rendererVersion
    }

    fun clearLookup() {
        bridge.discardLookupRedirect()
        resetSearch?.invoke()
        resetPresentation()
        webView?.evaluateJavascript(
            """
                (function() {
                    var empty = { popups: [] };
                    if (window.hoshiReaderPopupHost) {
                        window.hoshiReaderPopupHost.renderStack(empty);
                    } else {
                        window.__hoshiPendingReaderPopupStack = empty;
                    }
                })();
            """.trimIndent(),
            null,
        )
    }

    fun recoverRenderer(view: WebView): Boolean {
        // Late callbacks from a released host have already been handled.
        if (!ownsWebView(view)) return true
        bridge.discardLookupRedirect()
        releaseWebView(view)
        resetRendererState?.invoke()
        resetPresentation()
        // Replace a failed renderer once. A new renderer earns another automatic
        // replacement after its result has rendered.
        rendererRetryAllowed = contentReadyRendererVersion == rendererVersion
        rendererVersion += 1
        return true
    }

    fun dispose() {
        resetSearch = null
        resetRendererState = null
        bridge.discardLookupRedirect()
        bridge.callbacks = ReaderLookupPopupBridgeCallbacks()
        webView?.let(::releaseWebView)
    }

    private fun resetPresentation() {
        rootAtTop.value = true
        childHistories.value = emptyMap()
        resetVersion.intValue += 1
    }

    private fun releaseWebView(view: WebView) {
        webView = null
        view.clearTouchListener()
        (view.parent as? ViewGroup)?.removeView(view)
        view.destroy()
    }
}

@Composable
internal fun rememberDictionarySearchState(
    session: DictionarySearchSession,
    viewModel: DictionarySearchViewModel,
): State<DictionarySearchUiState> {
    DisposableEffect(session, viewModel) {
        session.resetSearch = viewModel::resetSearch
        session.resetRendererState = viewModel::resetRendererState
        onDispose {
            session.resetSearch = null
            session.resetRendererState = null
        }
    }
    // A hidden tab has stopped collecting. Restart from the current StateFlow value
    // immediately so later profile updates cannot resubmit its old popup payload.
    return key(session.resetVersion.intValue) {
        viewModel.uiState.collectAsStateWithLifecycle()
    }
}

@Composable
internal fun rememberDictionarySearchSession(): DictionarySearchSession {
    val session = remember { DictionarySearchSession() }
    DisposableEffect(session) {
        onDispose { session.dispose() }
    }
    return session
}

@Composable
internal fun DictionarySearchSessionWebView(
    session: DictionarySearchSession,
    factory: (Context) -> WebView,
    update: (WebView) -> Unit,
    modifier: Modifier = Modifier,
    onAttach: (WebView) -> Unit = {},
    isActive: Boolean = true,
) {
    if (!session.canAttachWebView(isActive)) return
    val lifecycleOwner = LocalLifecycleOwner.current
    val webView = session.webView
    LifecycleResumeEffect(webView) {
        if (webView != null && session.ownsWebView(webView)) webView.onResume()
        onPauseOrDispose {
            if (webView != null && session.ownsWebView(webView)) webView.onPause()
        }
    }
    key(session.rendererVersion) {
        AndroidView(
            modifier = modifier,
            factory = { context ->
                session.obtainWebView(context, factory).also { view ->
                    if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                        view.onResume()
                    } else {
                        view.onPause()
                    }
                    onAttach(view)
                }
            },
            update = { view ->
                if (session.ownsWebView(view)) update(view)
            },
            onRelease = { view ->
                if (session.ownsWebView(view)) {
                    view.clearTouchListener()
                    view.onPause()
                }
            },
        )
    }
}
