package moe.antimony.hoshi.features.reader

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.net.toUri
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.lifecycleScope
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import moe.antimony.hoshi.ui.theme.HoshiWebView
import moe.antimony.hoshi.webview.applyHoshiWebViewSecurityDefaults

/** A short-lived, non-interactive face at a chapter boundary. The primary
 * WebView keeps its document until the user actually accepts the turn. */
@SuppressLint("SetJavaScriptEnabled")
internal class ReaderChapterPreview(
    private val host: ViewGroup,
    val chapter: ReaderChapterPosition,
    url: String,
    assets: ReaderWebAssets,
    resources: ReaderWebResourceBridge,
    private val setupScript: (String) -> String,
    onRendererGone: (ReaderChapterPreview) -> Unit,
) {
    private val token = UUID.randomUUID().toString()
    private var closed = false
    private val loaded = CompletableDeferred<Boolean>()
    private val restored = CompletableDeferred<Boolean>()
    val view = HoshiWebView(host.context)
    private val preparation = view.installReaderPreparationScript(assets.readerDocumentPreparationJs)

    init {
        view.applyHoshiWebViewSecurityDefaults()
        view.setBackgroundColor(android.graphics.Color.TRANSPARENT)
        view.isEnabled = false
        view.isFocusable = false
        view.isVerticalScrollBarEnabled = false
        view.isHorizontalScrollBarEnabled = false
        view.addJavascriptInterface(object {
            @JavascriptInterface
            fun postMessage(message: String) {
                if (message == token) host.post { if (!closed) restored.complete(true) }
            }
        }, "HoshiReaderRestore")
        view.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                resources.resourceForUrl(request.url.toString())?.toWebResourceResponse()

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true

            override fun onPageFinished(view: WebView, finished: String?) {
                // Chromium percent-encodes Unicode chapter names and spaces.
                // There is only one load and all subsequent navigations are blocked.
                if (finished?.toUri()?.host == "appassets.androidplatform.net") loaded.complete(true)
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) loaded.complete(false)
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                if (!closed) {
                    onRendererGone(this@ReaderChapterPreview)
                    close()
                }
                return true
            }
        }
        host.addView(view, 0, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        view.loadUrl(url)
    }

    // Own setup separately so a cancelled drag or expired preview can detach
    // immediately, even while a worker is still building the setup script.
    val ready = requireNotNull(host.findViewTreeLifecycleOwner()).lifecycleScope.async {
        // Build the immutable setup string while Chromium reads the chapter.
        val script = withContext(Dispatchers.Default) { setupScript(token) }
        if (!loaded.await() || closed) return@async false
        view.evaluateJavascript(script, null)
        if (!restored.await() || closed) return@async false
        view.awaitTurnPaint()
        !closed
    }

    fun close(restoredPrimary: Boolean = false) {
        if (closed) return
        closed = true
        ready.cancel()
        loaded.complete(false)
        restored.complete(false)
        // Detach immediately. On a successful handoff, let the primary draw
        // before tearing Chromium down on the same UI thread.
        val handler = host.handler
        host.removeView(view)
        if (!restoredPrimary || handler?.post { dispose() } != true) dispose()
    }

    private fun dispose() {
        preparation?.removeReaderPreparationScript()
        view.webViewClient = WebViewClient()
        view.removeJavascriptInterface("HoshiReaderRestore")
        view.stopLoading()
        view.destroy()
    }
}
