package moe.antimony.hoshi.features.reader

import moe.antimony.hoshi.features.audio.AudioPlaybackMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderLookupPopupBridgeMessageTest {
    @Test
    fun popupSelectionMediaFallbackDependsOnEmptyTextRatherThanWhitespace() {
        for (selection in listOf("", " ", "猫")) {
            val message = ReaderLookupPopupBridgeMessage.fromJson(
                """{"name":"mineEntry","id":"1","popupId":"child","body":{"formatId":"word","payload":{"popupSelectionText":"$selection","selectedDictionary":"$selection"}}}""",
            ) as ReaderLookupPopupBridgeMessage.MineEntry
            assertEquals(selection.isNotEmpty(), message.hasPopupSelection)
            assertEquals(selection.isNotBlank(), message.hasSelectedGlossary)
        }
    }

    @Test
    fun preparedRedirectsCommitOnlyTheLatestMatchingResultForEachPopup() {
        val holder = ReaderLookupPopupBridgeCallbackHolder()
        val commits = mutableListOf<String>()
        fun prepare(popupId: String, resultKey: String) = holder.prepareLookupRedirect(
            ReaderLookupPopupBridgeMessage.LookupRedirect(popupId, "request-$resultKey", "犬", "current"),
            count = 2,
            firstEntryJson = """{"expression":"犬"}""",
            resultKey = resultKey,
        ) { commits += resultKey }

        prepare("root", "first")
        prepare("child", "child-request")
        assertEquals("""{"count":2,"firstEntry":{"expression":"犬"},"resultKey":"second"}""", prepare("root", "second"))
        holder.commitLookupRedirect(ReaderLookupPopupBridgeMessage.LookupRedirectCommitted("root", null, "first"))
        holder.commitLookupRedirect(ReaderLookupPopupBridgeMessage.LookupRedirectCommitted("other", null, "second"))
        assertEquals(emptyList<String>(), commits)

        val second = ReaderLookupPopupBridgeMessage.fromJson(
            """{"name":"lookupRedirectCommitted","popupId":"root","body":"second"}""",
        ) as ReaderLookupPopupBridgeMessage.LookupRedirectCommitted
        holder.commitLookupRedirect(second)
        holder.commitLookupRedirect(second)
        holder.commitLookupRedirect(ReaderLookupPopupBridgeMessage.LookupRedirectCommitted("child", null, "child-request"))
        assertEquals(listOf("second", "child-request"), commits)

        prepare("root", "closed")
        holder.discardLookupRedirectsExcept(emptySet())
        holder.commitLookupRedirect(ReaderLookupPopupBridgeMessage.LookupRedirectCommitted("root", null, "closed"))
        assertEquals(listOf("second", "child-request"), commits)
    }

    @Test
    fun parsesRestoredSourceOffsetsIncludingZeroAndNullButRejectsInvalidOffsets() {
        listOf(0, 4, null).forEach { offset ->
            assertEquals(
                ReaderLookupPopupBridgeMessage.SourceHistoryRestored("root", null, offset, "current"),
                ReaderLookupPopupBridgeMessage.fromJson(
                    """{"name":"sourceHistoryRestored","popupId":"root","body":{"sentenceOffset":$offset,"resultKey":"current"}}""",
                ),
            )
        }
        listOf("-1", "1.5", "\"bad\"").forEach { offset ->
            assertNull(ReaderLookupPopupBridgeMessage.fromJson(
                """{"name":"sourceHistoryRestored","popupId":"root","body":{"sentenceOffset":$offset,"resultKey":"current"}}""",
            ))
        }
    }

    @Test
    fun parsesHistoryCountsConfirmedByTheIframe() {
        assertEquals(
            ReaderLookupPopupBridgeMessage.HistoryNavigated("root", null, "current", ReaderPopupHistoryCounts(0, 2)),
            ReaderLookupPopupBridgeMessage.fromJson(
                """{"name":"historyNavigated","popupId":"root","body":{"backCount":0,"forwardCount":2,"resultKey":"current"}}""",
            ),
        )
        assertNull(ReaderLookupPopupBridgeMessage.fromJson(
            """{"name":"historyNavigated","popupId":"root","body":{"backCount":-1,"forwardCount":2,"resultKey":"current"}}""",
        ))
        assertNull(ReaderLookupPopupBridgeMessage.fromJson(
            """{"name":"historyNavigated","popupId":"root","body":{"backCount":0,"forwardCount":2}}""",
        ))
    }

    @Test
    fun parsesReaderPopupBridgeMessages() {
        assertEquals(
            ReaderLookupPopupBridgeMessage.OpenLink(
                popupId = "root",
                messageId = null,
                url = "https://example.com",
            ),
            ReaderLookupPopupBridgeMessage.fromJson(
                """{"name":"openLink","popupId":"root","body":"https://example.com"}""",
            ),
        )

        assertEquals(
            ReaderLookupPopupBridgeMessage.TapOutside(popupId = "root", messageId = null),
            ReaderLookupPopupBridgeMessage.fromJson("""{"name":"tapOutside","popupId":"root"}"""),
        )

        assertEquals(
            ReaderLookupPopupBridgeMessage.SwipeDismiss(popupId = "root", messageId = null),
            ReaderLookupPopupBridgeMessage.fromJson("""{"name":"swipeDismiss","popupId":"root"}"""),
        )

        assertEquals(
            ReaderLookupPopupBridgeMessage.PlayWordAudio(
                popupId = "root",
                messageId = null,
                url = "https://audio.example/word.mp3",
                mode = AudioPlaybackMode.Interrupt,
            ),
            ReaderLookupPopupBridgeMessage.fromJson(
                """
                    {
                      "name":"playWordAudio",
                      "popupId":"root",
                      "body":{"url":"https://audio.example/word.mp3","mode":"interrupt"}
                    }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun parsesSelectionAndAsyncRequestMessages() {
        val textSelected = ReaderLookupPopupBridgeMessage.fromJson(
            """
                {
                  "name":"textSelected",
                  "popupId":"root",
                  "body":{
                    "text":"食べる",
                    "sentence":"食べる。",
                    "rect":{"x":12.0,"y":34.0,"width":56.0,"height":18.0},
                    "normalizedOffset":3,
                    "sentenceOffset":1
                  }
                }
            """.trimIndent(),
        )

        assertTrue(textSelected is ReaderLookupPopupBridgeMessage.TextSelected)
        val selection = (textSelected as ReaderLookupPopupBridgeMessage.TextSelected).selection
        assertEquals("食べる", selection.text)
        assertEquals(12.0, selection.rect.x, 0.0)
        assertEquals(3, selection.normalizedOffset)

        assertEquals(
            ReaderLookupPopupBridgeMessage.DuplicateCheck(
                popupId = "child",
                messageId = "42",
                valuesByHandlebar = mapOf("{expression}" to "猫", "{reading}" to "ねこ"),
            ),
            ReaderLookupPopupBridgeMessage.fromJson(
                """{"name":"duplicateCheck","id":"42","popupId":"child","body":{"{expression}":"猫","{reading}":"ねこ"}}""",
            ),
        )
        assertEquals(
            ReaderLookupPopupBridgeMessage.LookupRedirect(
                popupId = "child",
                messageId = "43",
                query = "犬",
                resultKey = "current",
            ),
            ReaderLookupPopupBridgeMessage.fromJson(
                """{"name":"lookupRedirect","id":"43","popupId":"child","body":{"query":"犬","resultKey":"current"}}""",
            ),
        )
        assertEquals(
            ReaderLookupPopupBridgeMessage.KanjiRedirect(
                popupId = "child",
                messageId = "kanji-1",
                kanji = "星",
            ),
            ReaderLookupPopupBridgeMessage.fromJson(
                """{"name":"kanjiRedirect","id":"kanji-1","popupId":"child","body":"星"}""",
            ),
        )
        assertEquals(
            ReaderLookupPopupBridgeMessage.KanjiRedirectCommitted(
                popupId = "child",
                messageId = null,
                resultKey = "current",
            ),
            ReaderLookupPopupBridgeMessage.fromJson(
                """{"name":"kanjiRedirectCommitted","popupId":"child","body":"current"}""",
            ),
        )
        assertEquals(
            ReaderLookupPopupBridgeMessage.GetEntry(
                popupId = "child",
                messageId = "44",
                index = 2,
                resultKey = "current",
            ),
            ReaderLookupPopupBridgeMessage.fromJson(
                """{"name":"getEntry","id":"44","popupId":"child","body":{"index":2,"resultKey":"current"}}""",
            ),
        )
        assertEquals(
            ReaderLookupPopupBridgeMessage.MineEntry(
                popupId = "child",
                messageId = "45",
                formatId = "format-a",
                payloadJson = """{"expression":"猫"}""",
            ),
            ReaderLookupPopupBridgeMessage.fromJson(
                """{"name":"mineEntry","id":"45","popupId":"child","body":{"formatId":"format-a","payload":{"expression":"猫"}}}""",
            ),
        )
        assertEquals(
            ReaderLookupPopupBridgeMessage.ShowNotes(
                popupId = "child",
                messageId = "46",
                formatId = "format-a",
                valuesByHandlebar = mapOf("{expression}" to "猫"),
            ),
            ReaderLookupPopupBridgeMessage.fromJson(
                """{"name":"showNotes","id":"46","popupId":"child","body":{"formatId":"format-a","values":{"{expression}":"猫"}}}""",
            ),
        )
        assertEquals(
            ReaderLookupPopupBridgeMessage.ScrollState(
                popupId = "root",
                messageId = null,
                atTop = true,
                scrollTop = 0.0,
            ),
            ReaderLookupPopupBridgeMessage.fromJson(
                """{"name":"scrollState","popupId":"root","body":{"atTop":true,"scrollTop":0.0}}""",
            ),
        )
    }

    @Test
    fun rejectsMalformedReaderPopupMessages() {
        assertNull(ReaderLookupPopupBridgeMessage.fromJson("not-json"))
        assertNull(ReaderLookupPopupBridgeMessage.fromJson("""{"name":"unknown","popupId":"root"}"""))
        assertNull(ReaderLookupPopupBridgeMessage.fromJson("""{"name":"openLink","body":"https://example.com"}"""))
        assertNull(ReaderLookupPopupBridgeMessage.fromJson("""{"name":"textSelected","popupId":"root","body":{}}"""))
        assertNull(ReaderLookupPopupBridgeMessage.fromJson(
            """{"name":"getEntry","id":"1","popupId":"root","body":{"index":-1,"resultKey":"current"}}""",
        ))
        assertNull(ReaderLookupPopupBridgeMessage.fromJson(
            """{"name":"getEntry","id":"1","popupId":"root","body":{"index":1}}""",
        ))
        assertNull(ReaderLookupPopupBridgeMessage.fromJson(
            """{"name":"lookupRedirect","id":"1","popupId":"root","body":{"query":"犬"}}""",
        ))
    }
}
