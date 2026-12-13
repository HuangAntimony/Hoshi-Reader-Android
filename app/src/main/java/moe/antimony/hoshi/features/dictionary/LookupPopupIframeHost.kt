package moe.antimony.hoshi.features.dictionary

import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.net.toUri
import moe.antimony.hoshi.features.reader.ReaderLookupPopupResourceHandler

internal class LookupPopupIframeWebViewClient(
    private val resourceHandler: ReaderLookupPopupResourceHandler,
    private val onRendererGone: ((WebView) -> Boolean)? = null,
    private val onPageLoaded: ((WebView, String?) -> Unit)? = null,
) : WebViewClient() {
    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
        resourceHandler.handle(request.url)

    @Suppress("OVERRIDE_DEPRECATION")
    override fun shouldInterceptRequest(view: WebView, url: String): WebResourceResponse? =
        resourceHandler.handle(url.toUri())

    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean =
        onRendererGone?.invoke(view) ?: super.onRenderProcessGone(view, detail)

    override fun onPageFinished(view: WebView, url: String?) {
        onPageLoaded?.invoke(view, url)
    }
}

internal fun lookupPopupIframeHostHtml(
    dismissTopPopupOnOutsideTap: Boolean = false,
): String {
    val outsideTapFlag = if (dismissTopPopupOnOutsideTap) "true" else "false"
    return """
        <!DOCTYPE html>
        <html>
        <head>
            <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
            <style>
                html,
                body {
                    margin: 0;
                    width: 100%;
                    height: 100%;
                    background: transparent;
                    overflow: hidden;
                    overscroll-behavior: none;
                }
            </style>
            <script>
                window.__hoshiReaderPopupHostDismissTopPopupOnOutsideTap = $outsideTapFlag;
            </script>
            <script src="https://appassets.androidplatform.net/popup/reader-popup-host.js"></script>
        </head>
        <body></body>
        </html>
    """.trimIndent()
}
