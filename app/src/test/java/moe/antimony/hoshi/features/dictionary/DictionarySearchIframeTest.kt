package moe.antimony.hoshi.features.dictionary

import de.manhhao.hoshi.FrequencyEntry
import de.manhhao.hoshi.GlossaryEntry
import de.manhhao.hoshi.LookupResult
import de.manhhao.hoshi.PitchEntry
import de.manhhao.hoshi.TermResult
import moe.antimony.hoshi.features.reader.ReaderLookupPopupViewport
import moe.antimony.hoshi.features.reader.ReaderPopupHistoryCounts
import moe.antimony.hoshi.features.reader.ReaderSelectionData
import moe.antimony.hoshi.features.reader.ReaderSelectionRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DictionarySearchIframeTest {
    @Test
    fun rootPayloadSeedsOnlyTheFirstEntry() {
        val lookups = listOf(lookupResult("猫"), lookupResult("犬"), lookupResult("鳥"))
        val accesses = mutableListOf<Int>()
        val results = object : AbstractList<LookupResult>() {
            override val size: Int get() = lookups.size

            override fun get(index: Int): LookupResult {
                accesses += index
                return lookups[index]
            }
        }

        val payload = dictionarySearchRootFramePayload(
            content = DictionarySearchRootContent(results, sourceText = null),
            viewport = ReaderLookupPopupViewport(width = 390.0, height = 700.0),
            searchBarBottomDp = 86.0,
            darkMode = false,
            eInkMode = false,
            iframeUrl = "https://appassets.androidplatform.net/popup/iframe.html",
        )

        assertEquals(3, payload.entriesCount)
        assertEquals(LookupPopupHtml.entryJsonString(lookups[0]), payload.initialEntryJson)
        assertEquals(listOf(0), accesses)
    }

    @Test
    fun rootEntrySerializationIsReusedAcrossFrameUpdatesAndEntryRequests() {
        val lookups = listOf(lookupResult("猫"), lookupResult("犬"), lookupResult("鳥"))
        val serializedEntries = mutableListOf<String>()
        val content = DictionarySearchRootContent(lookups, sourceText = "猫と犬") { entry ->
            serializedEntries += entry.matched
            LookupPopupHtml.entryJsonString(entry)
        }

        val firstFrame = dictionarySearchRootFramePayload(
            content = content,
            viewport = ReaderLookupPopupViewport(390.0, 700.0),
            searchBarBottomDp = 86.0,
            darkMode = false,
            eInkMode = false,
            iframeUrl = "https://appassets.androidplatform.net/popup/iframe.html",
        )
        val updatedFrame = dictionarySearchIframePayloads(
            rootContent = content,
            childPopups = emptyList(),
            childHistories = emptyMap(),
            rootHistory = ReaderPopupHistoryCounts(backCount = 1, forwardCount = 2),
            viewport = ReaderLookupPopupViewport(700.0, 390.0),
            searchBarBottomDp = 92.0,
            darkMode = true,
            eInkMode = true,
            iframeUrl = "https://appassets.androidplatform.net/popup/iframe.html?v=2",
            rootClearSelectionSignal = 1,
            sourceSentenceOffset = 2,
        ).single()

        assertEquals(firstFrame.contentKey, updatedFrame.contentKey)
        assertEquals(firstFrame.initialEntryJson, updatedFrame.initialEntryJson)
        assertEquals(updatedFrame.initialEntryJson, content.entryJson(0))
        assertEquals(92.0, updatedFrame.frame.top, 0.0)
        assertEquals(2, updatedFrame.sourceSentenceOffset)
        assertEquals(listOf("猫"), serializedEntries)

        val expectedSecondEntry = LookupPopupHtml.entryJsonString(lookups[1])
        assertEquals(expectedSecondEntry, content.entryJson(1))
        assertEquals(expectedSecondEntry, content.entryJson(1))
        assertNull(content.entryJson(-1))
        assertNull(content.entryJson(3))
        assertEquals(listOf("猫", "犬"), serializedEntries)
    }

    @Test
    fun rootPayloadFillsAreaBelowMeasuredSearchBarWithoutActionBar() {
        val payload = dictionarySearchRootFramePayload(
            content = DictionarySearchRootContent(listOf(lookupResult("猫"), lookupResult("犬")), sourceText = null),
            viewport = ReaderLookupPopupViewport(width = 390.0, height = 700.0),
            searchBarBottomDp = 86.0,
            darkMode = true,
            eInkMode = false,
            iframeUrl = "https://appassets.androidplatform.net/popup/iframe.html?v=5",
        )

        assertEquals(DictionarySearchRootPopupId, payload.id)
        assertEquals(0.0, payload.frame.left, 0.0)
        assertEquals(86.0, payload.frame.top, 0.0)
        assertEquals(390.0, payload.frame.width, 0.0)
        assertEquals(614.0, payload.frame.height, 0.0)
        assertEquals(2, payload.entriesCount)
        assertEquals(LookupPopupHtml.entryJsonString(lookupResult("猫")), payload.initialEntryJson)
        assertFalse(payload.popupActionBar)
        assertFalse(payload.actionBarVisible)
        assertEquals(86.0, payload.selectionOffsetY, 0.0)
        assertEquals("https://appassets.androidplatform.net/popup/iframe.html?v=5", payload.iframeUrl)
    }

    @Test
    fun payloadsAppendChildPopupsAfterRootSearchResults() {
        val child = LookupPopupItem(
            id = "child",
            state = LookupPopupState(
                selection = ReaderSelectionData(
                    text = "犬",
                    sentence = "犬",
                    rect = ReaderSelectionRect(x = 120.0, y = 160.0, width = 16.0, height = 18.0),
                    normalizedOffset = null,
                ),
                results = listOf(lookupResult("犬")),
                width = 300,
                height = 220,
                topInset = 86.0,
            ),
        )

        val payloads = dictionarySearchIframePayloads(
            rootContent = DictionarySearchRootContent(listOf(lookupResult("猫")), sourceText = "猫と犬"),
            sourceSentenceOffset = 2,
            childPopups = listOf(child),
            childHistories = mapOf("child" to ReaderPopupHistoryCounts(backCount = 1, forwardCount = 2)),
            viewport = ReaderLookupPopupViewport(width = 390.0, height = 700.0),
            searchBarBottomDp = 86.0,
            darkMode = false,
            eInkMode = false,
            iframeUrl = "https://appassets.androidplatform.net/popup/iframe.html",
        )

        assertEquals(listOf(DictionarySearchRootPopupId, "child"), payloads.map { it.id })
        assertEquals("猫と犬", payloads[0].sourceText)
        assertEquals(2, payloads[0].sourceSentenceOffset)
        assertEquals(null, payloads[1].sourceSentenceOffset)
        assertEquals(null, payloads[1].sourceText)
        assertEquals(1, payloads[1].backCount)
        assertEquals(2, payloads[1].forwardCount)
    }

    @Test
    fun payloadsPassRootHistoryCountsToRootSearchResults() {
        val payloads = dictionarySearchIframePayloads(
            rootContent = DictionarySearchRootContent(listOf(lookupResult("猫")), sourceText = null),
            childPopups = emptyList(),
            childHistories = emptyMap(),
            rootHistory = ReaderPopupHistoryCounts(backCount = 2, forwardCount = 1),
            viewport = ReaderLookupPopupViewport(width = 390.0, height = 700.0),
            searchBarBottomDp = 86.0,
            darkMode = false,
            eInkMode = false,
            iframeUrl = "https://appassets.androidplatform.net/popup/iframe.html",
        )

        assertEquals(2, payloads.single().backCount)
        assertEquals(1, payloads.single().forwardCount)
    }

    @Test
    fun identicalResultsWithDifferentSourceTextReplaceIframeContent() {
        val results = listOf(lookupResult("猫"))
        assertNotEquals(
            DictionarySearchRootContent(results, sourceText = "猫がいる").contentKey,
            DictionarySearchRootContent(results, sourceText = "猫がいた").contentKey,
        )
    }

    @Test
    fun rootPayloadContentKeyCoversEntriesBeyondTheFirstResult() {
        val firstResults = listOf(lookupResult("猫"), lookupResult("犬"))
        val secondResults = listOf(lookupResult("猫"), lookupResult("鳥"))

        val firstPayload = dictionarySearchRootFramePayload(
            content = DictionarySearchRootContent(firstResults, sourceText = null),
            viewport = ReaderLookupPopupViewport(width = 390.0, height = 700.0),
            searchBarBottomDp = 86.0,
            darkMode = false,
            eInkMode = false,
            iframeUrl = "https://appassets.androidplatform.net/popup/iframe.html",
        )
        val secondPayload = dictionarySearchRootFramePayload(
            content = DictionarySearchRootContent(secondResults, sourceText = null),
            viewport = ReaderLookupPopupViewport(width = 390.0, height = 700.0),
            searchBarBottomDp = 86.0,
            darkMode = false,
            eInkMode = false,
            iframeUrl = "https://appassets.androidplatform.net/popup/iframe.html",
        )

        assertEquals(firstPayload.entriesCount, secondPayload.entriesCount)
        assertEquals(firstPayload.initialEntryJson, secondPayload.initialEntryJson)
        assertNotEquals(firstPayload.contentKey, secondPayload.contentKey)
    }

    @Test
    fun unmatchedSentenceStillProducesSourceOnlyFrameAndDistinctContentIdentity() {
        val sentence = "──今、猫がいる。\n次の行。"
        val payload = dictionarySearchIframePayloads(
            rootContent = DictionarySearchRootContent(emptyList(), sourceText = sentence),
            childPopups = emptyList(), childHistories = emptyMap(),
            viewport = ReaderLookupPopupViewport(390.0, 700.0), searchBarBottomDp = 86.0,
            darkMode = false, eInkMode = false, iframeUrl = "https://appassets.androidplatform.net/popup/iframe.html",
        ).single()
        assertEquals(sentence, payload.sourceText)
        assertEquals(0, payload.entriesCount)
        assertEquals(null, payload.initialEntryJson)
        assertNotEquals(null, payload.contentKey)
        assertNotEquals(payload.contentKey, DictionarySearchRootContent(emptyList(), sourceText = "──別の文章。").contentKey)
        assertEquals(emptyList<Any>(), dictionarySearchIframePayloads(
            rootContent = null, childPopups = emptyList(), childHistories = emptyMap(),
            viewport = ReaderLookupPopupViewport(390.0, 700.0), searchBarBottomDp = 86.0,
            darkMode = false, eInkMode = false, iframeUrl = "https://appassets.androidplatform.net/popup/iframe.html",
        ))
    }

    private fun lookupResult(matched: String): LookupResult = LookupResult(
        matched = matched,
        term = TermResult(
            expression = matched,
            reading = matched,
            rules = "",
            glossaries = arrayOf(
                GlossaryEntry(
                    dictName = "JMdict",
                    glossary = "glossary",
                    definitionTags = "",
                    termTags = "",
                ),
            ),
            frequencies = emptyArray<FrequencyEntry>(),
            pitches = emptyArray<PitchEntry>(),
        ),
        traceCandidates = emptyArray(),
    )
}
