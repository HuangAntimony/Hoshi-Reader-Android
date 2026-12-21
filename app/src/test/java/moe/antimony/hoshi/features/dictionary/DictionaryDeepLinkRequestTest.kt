package moe.antimony.hoshi.features.dictionary

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DictionaryDeepLinkRequestTest {
    @Test
    fun profileIsOptionalAndRoundTripsForPopupAppAndSearchField() {
        for (destination in DictionaryDeepLinkDestination.entries) {
            val request = DictionaryDeepLinkRequest("猫", destination, "id + & #")
            val url = request.toUrl()
            assertEquals("id%20%2B%20%26%20%23", url.substringAfter("&profile="))
            assertEquals(request, DictionaryDeepLinkRequest.from("android.intent.action.VIEW", url))
        }
        val empty = DictionaryDeepLinkRequest("", DictionaryDeepLinkDestination.MainApp, "default-ja")
        assertEquals("hoshi://search?profile=default-ja", empty.toUrl())
        assertEquals(empty, DictionaryDeepLinkRequest.from("android.intent.action.VIEW", empty.toUrl()))
        fun parse(url: String) = DictionaryDeepLinkRequest.from("android.intent.action.VIEW", url)
        assertNull(parse("hoshi://search?text=cat&profile=%20")?.profileId)
        assertEquals("one", parse("hoshi://search?profile=one&profile=two&text=cat")?.profileId)
    }

    @Test
    fun lookupUrlsRoundTripUnicodeSpacesAndReservedCharacters() {
        val text = "猫 + C++ &mode=app#?%"
        val encoded = "hoshi://search?text=%E7%8C%AB%20%2B%20C%2B%2B%20%26mode%3Dapp%23%3F%25"
        for (destination in DictionaryDeepLinkDestination.entries) {
            val request = DictionaryDeepLinkRequest(text, destination)
            val url = request.toUrl()
            assertEquals(if (destination == DictionaryDeepLinkDestination.MainApp) "$encoded&mode=app" else encoded, url)
            assertEquals(request, DictionaryDeepLinkRequest.from("android.intent.action.VIEW", url))
        }
    }

    @Test
    fun blankLookupUrlsOpenDictionaryWithoutASearch() {
        for (text in listOf("", "  ")) {
            val url = DictionaryDeepLinkRequest(text, DictionaryDeepLinkDestination.MainApp).toUrl()
            assertEquals("hoshi://search", url)
            assertEquals(
                DictionaryDeepLinkRequest("", DictionaryDeepLinkDestination.MainApp),
                DictionaryDeepLinkRequest.from("android.intent.action.VIEW", url),
            )
        }
    }

    @Test
    fun plainAndEncodedJapaneseTextOpenTheSameOverlay() {
        for (value in listOf("食べる", "%E9%A3%9F%E3%81%B9%E3%82%8B")) {
            val request = DictionaryDeepLinkRequest.from(
                action = "android.intent.action.VIEW",
                uri = "hoshi://search?text=$value",
            )
            assertEquals("食べる", request?.text)
            assertEquals(DictionaryDeepLinkDestination.Overlay, request?.destination)
        }
    }

    @Test
    fun appModePreservesDecodedTextForDictionarySearch() {
        val request = DictionaryDeepLinkRequest.from(
            action = "android.intent.action.VIEW",
            uri = "hoshi://search?text=%20%E7%8C%AB%20&mode=app",
        )

        assertEquals(" 猫 ", request?.text)
        assertEquals(DictionaryDeepLinkDestination.MainApp, request?.destination)
    }

    @Test
    fun literalPlusIsPreservedAsLookupText() {
        val request = DictionaryDeepLinkRequest.from(
            action = "android.intent.action.VIEW",
            uri = "hoshi://search?text=C++",
        )

        assertEquals("C++", request?.text)
        assertEquals(DictionaryDeepLinkDestination.Overlay, request?.destination)
    }

    @Test
    fun missingOrBlankTextUsesMainApp() {
        assertEquals(
            DictionaryDeepLinkDestination.MainApp,
            DictionaryDeepLinkRequest.from(
                action = "android.intent.action.VIEW",
                uri = "hoshi://search",
            )?.destination,
        )
        assertEquals(
            DictionaryDeepLinkDestination.MainApp,
            DictionaryDeepLinkRequest.from(
                action = "android.intent.action.VIEW",
                uri = "hoshi://search?text=%20%20%20",
            )?.destination,
        )
    }

    @Test
    fun unknownModeKeepsDefaultOverlayAndFirstParameterWins() {
        val request = DictionaryDeepLinkRequest.from(
            action = "android.intent.action.VIEW",
            uri = "hoshi://search?mode=popup&text=%E7%8C%AB&text=%E7%8A%AC&ignored=value",
        )

        assertEquals("猫", request?.text)
        assertEquals(DictionaryDeepLinkDestination.Overlay, request?.destination)
    }

    @Test
    fun rejectsOtherActionsSchemesHostsAndMalformedUris() {
        assertNull(
            DictionaryDeepLinkRequest.from(
                action = "android.intent.action.SEND",
                uri = "hoshi://search?text=%E7%8C%AB",
            ),
        )
        assertNull(
            DictionaryDeepLinkRequest.from(
                action = "android.intent.action.VIEW",
                uri = "other://search?text=%E7%8C%AB",
            ),
        )
        assertNull(
            DictionaryDeepLinkRequest.from(
                action = "android.intent.action.VIEW",
                uri = "hoshi://other?text=%E7%8C%AB",
            ),
        )
        assertNull(
            DictionaryDeepLinkRequest.from(
                action = "android.intent.action.VIEW",
                uri = "hoshi://search?text=%ZZ",
            ),
        )
    }
}
