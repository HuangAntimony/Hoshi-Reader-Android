package moe.antimony.hoshi.features.reader

import android.content.Context
import android.webkit.WebView
import androidx.webkit.ScriptHandler
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import moe.antimony.hoshi.webview.SelectionLanguageAssets
import moe.antimony.hoshi.content.ContentLanguageProfile

internal data class ReaderWebAssets(
    val languageAssets: SelectionLanguageAssets = SelectionLanguageAssets { "" },
    val selectionJs: String,
    val readerPaginatedJs: String,
    val readerContinuousJs: String,
    val readerParagraphJs: String,
    val readerViewportJs: String,
    val readerDocumentPreparationJs: String,
    val readerTextSemanticsJs: String,
    val readerDomTextJs: String,
    val readerMediaSemanticsJs: String,
    val readerSasayakiJs: String,
    val highlightsJs: String,
    val readerCss: String,
) {
    // Bound to this immutable asset snapshot; copy() gets its own compiled templates.
    internal val paginationSource by lazy { ReaderPaginationAssetSource.from(this) }

    companion object {
        @Volatile
        private var cached: ReaderWebAssets? = null

        fun load(context: Context): ReaderWebAssets =
            cached ?: synchronized(this) {
                cached ?: read(context.applicationContext).also { cached = it }
            }

        private fun read(context: Context): ReaderWebAssets =
            ReaderWebAssets(
                languageAssets = SelectionLanguageAssets.load(context),
                selectionJs = context.readAsset("hoshi-web/shared/selection.js"),
                readerPaginatedJs = context.readAsset("hoshi-web/reader/reader-paginated.js"),
                readerContinuousJs = context.readAsset("hoshi-web/reader/reader-continuous.js"),
                readerParagraphJs = context.readAsset("hoshi-web/reader/reader-paragraph.js"),
                readerViewportJs = context.readAsset("hoshi-web/reader/reader-viewport.js"),
                readerDocumentPreparationJs = context.readAsset("hoshi-web/reader/reader-document-preparation.js"),
                readerTextSemanticsJs = context.readAsset("hoshi-web/reader/reader-text-semantics.js"),
                readerDomTextJs = context.readAsset("hoshi-web/reader/reader-dom-text.js"),
                readerMediaSemanticsJs = context.readAsset("hoshi-web/reader/reader-media-semantics.js"),
                readerSasayakiJs = context.readAsset("hoshi-web/reader/reader-sasayaki.js"),
                highlightsJs = context.readAsset("hoshi-web/reader/highlights.js"),
                readerCss = context.readAsset("hoshi-web/reader/reader.css"),
            )

        private fun Context.readAsset(path: String): String =
            assets.open(path)
                .bufferedReader()
                .use { it.readText() }
    }

    fun selectionSupportJs(contentLanguageProfile: ContentLanguageProfile): String =
        when (contentLanguageProfile.dictionaryLanguageId) {
            ContentLanguageProfile.EnglishLanguageId -> "${languageAssets.languageJapaneseJs}\n${languageAssets.selectionEnglishJs}"
            ContentLanguageProfile.ChineseLanguageId -> "${languageAssets.languageCjkJs}\n${languageAssets.selectionChineseJs}"
            ContentLanguageProfile.KoreanLanguageId -> "${languageAssets.languageCjkJs}\n${languageAssets.selectionKoreanJs}"
            else -> "${languageAssets.languageJapaneseJs}\n${languageAssets.selectionJapaneseJs}"
        }
}

internal fun WebView.installReaderPreparationScript(source: String): ScriptHandler? {
    if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return null
    return WebViewCompat.addDocumentStartJavaScript(this, source, setOf("https://appassets.androidplatform.net"))
}

internal fun ScriptHandler.removeReaderPreparationScript() {
    if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) remove()
}
