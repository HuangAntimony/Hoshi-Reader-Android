package moe.antimony.hoshi.features.dictionary

import de.manhhao.hoshi.LookupResult
import moe.antimony.hoshi.features.reader.ReaderLookupPopupFramePayload
import moe.antimony.hoshi.features.reader.ReaderLookupPopupFrameRect
import moe.antimony.hoshi.features.reader.ReaderLookupPopupViewport
import moe.antimony.hoshi.features.reader.ReaderPopupHistoryCounts
import moe.antimony.hoshi.features.reader.nextLookupPopupResultKey

internal const val DictionarySearchRootPopupId = "dictionary-search-root"

/**
 * Owns one lookup's read-only results and memoizes entries for the UI and popup bridge.
 * [sentenceOffset] is the offset for these results. The iframe can show an older offset while browsing its history.
 */
internal class DictionarySearchRootContent(
    val results: List<LookupResult>,
    val sourceText: String?,
    val sentenceOffset: Int? = null,
    private val serializeEntry: (LookupResult) -> String = LookupPopupHtml::entryJsonString,
) {
    val contentKey: String = nextLookupPopupResultKey()
    private val serializedEntries = arrayOfNulls<String>(results.size)

    fun entryJson(index: Int): String? {
        if (index !in serializedEntries.indices) return null
        return serializedEntries[index] ?: serializeEntry(results[index]).also { serializedEntries[index] = it }
    }
}

internal fun dictionarySearchRootFramePayload(
    content: DictionarySearchRootContent,
    viewport: ReaderLookupPopupViewport,
    searchBarBottomDp: Double,
    darkMode: Boolean,
    eInkMode: Boolean,
    iframeUrl: String,
    clearSelectionSignal: Int = 0,
    rootHistory: ReaderPopupHistoryCounts = ReaderPopupHistoryCounts(),
    sourceSentenceOffset: Int? = null,
): ReaderLookupPopupFramePayload {
    val top = searchBarBottomDp.coerceIn(0.0, viewport.height)
    return ReaderLookupPopupFramePayload(
        id = DictionarySearchRootPopupId,
        frame = ReaderLookupPopupFrameRect(
            left = 0.0,
            top = top,
            width = viewport.width,
            height = (viewport.height - top).coerceAtLeast(0.0),
        ),
        entriesCount = content.results.size,
        initialEntryJson = content.entryJson(0),
        popupActionBar = false,
        actionBarVisible = false,
        backCount = rootHistory.backCount,
        forwardCount = rootHistory.forwardCount,
        sasayakiVisible = false,
        sasayakiWasPaused = false,
        sasayakiIsPlaying = false,
        darkMode = darkMode,
        eInkMode = eInkMode,
        clearSelectionSignal = clearSelectionSignal,
        selectionOffsetY = top,
        iframeUrl = iframeUrl,
        contentKey = content.contentKey,
        sourceText = content.sourceText,
        sourceSentenceOffset = sourceSentenceOffset,
    )
}

internal fun dictionarySearchIframePayloads(
    rootContent: DictionarySearchRootContent?,
    childPopups: List<LookupPopupItem>,
    childHistories: Map<String, ReaderPopupHistoryCounts>,
    rootHistory: ReaderPopupHistoryCounts = ReaderPopupHistoryCounts(),
    viewport: ReaderLookupPopupViewport,
    searchBarBottomDp: Double,
    darkMode: Boolean,
    eInkMode: Boolean,
    iframeUrl: String,
    rootClearSelectionSignal: Int = 0,
    sourceSentenceOffset: Int? = null,
): List<ReaderLookupPopupFramePayload> {
    if (rootContent == null) return emptyList()
    return listOf(
        dictionarySearchRootFramePayload(
            content = rootContent,
            viewport = viewport,
            searchBarBottomDp = searchBarBottomDp,
            darkMode = darkMode,
            eInkMode = eInkMode,
            iframeUrl = iframeUrl,
            clearSelectionSignal = rootClearSelectionSignal,
            rootHistory = rootHistory,
            sourceSentenceOffset = sourceSentenceOffset,
        ),
    ) + childPopups.mapIndexed { index, popup ->
        val history = childHistories[popup.id] ?: ReaderPopupHistoryCounts()
        ReaderLookupPopupFramePayload.fromPopup(
            popup = popup,
            popupIndex = index + 1,
            viewport = viewport,
            backCount = history.backCount,
            forwardCount = history.forwardCount,
            iframeUrl = iframeUrl,
        )
    }
}
