package moe.antimony.hoshi.features.anki

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class AnkiConnectBackendTest {
    @Test
    fun terminalActionsPreserveOriginalServiceFailures() {
        for ((action, invoke) in terminalActions()) {
            val backend = AnkiConnectBackend("https://anki.example.com", FakeAnkiConnectTransport(
                """{"result":null,"error":"collection database is locked"}""",
            ))

            val error = runCatching { invoke(backend) }.exceptionOrNull()

            org.junit.Assert.assertNotNull("$action must retain the service failure", error)
            assertEquals("collection database is locked", error?.message)
        }
    }

    @Test
    fun terminalActionsPropagateCancellation() {
        for ((action, invoke) in terminalActions()) {
            val cancelled = kotlinx.coroutines.CancellationException("cancelled")
            val backend = AnkiConnectBackend("https://anki.example.com", AnkiConnectTransport { _, _, _ -> throw cancelled })

            org.junit.Assert.assertSame("$action must propagate cancellation", cancelled, runCatching { invoke(backend) }.exceptionOrNull())
        }
    }

    @Test
    fun automaticChecksPropagateCancellation() {
        val cancelled = kotlinx.coroutines.CancellationException("cancelled")
        val backend = AnkiConnectBackend("https://anki.example.com", AnkiConnectTransport { _, _, _ -> throw cancelled })

        org.junit.Assert.assertSame(cancelled, runCatching { backend.isAvailable() }.exceptionOrNull())
        org.junit.Assert.assertSame(cancelled, runCatching {
            backend.isDuplicate(AnkiDeck(1L, "Mining"), AnkiNoteType(2L, "Basic", listOf("Front")), "猫", AnkiDuplicateScope.Collection, false)
        }.exceptionOrNull())
    }

    private fun terminalActions(): List<Pair<String, (AnkiConnectBackend) -> Any?>> {
        val deck = AnkiDeck(1L, "Mining")
        val noteType = AnkiNoteType(2L, "Basic", listOf("Front"))
        return listOf(
            "addNote" to { backend: AnkiConnectBackend -> backend.addNote(deck, noteType, mapOf("Front" to "猫"), emptySet(), true, AnkiDuplicateScope.Collection, false) },
            "storeMediaFile" to { backend: AnkiConnectBackend -> backend.addMediaFromBytes(byteArrayOf(1, 2), "audio.mp3", "audio/mpeg") },
            "sync" to { backend: AnkiConnectBackend -> backend.sync() },
            "guiBrowse" to { backend: AnkiConnectBackend -> backend.openNotes(deck, noteType, "猫", AnkiDuplicateScope.Collection, false) },
        )
    }

    @Test
    fun cancellationIsNotReclassifiedAsAProviderFailure() {
        val cancelled = kotlinx.coroutines.CancellationException("cancelled")
        val backend = AnkiConnectBackend("https://anki.example.com", AnkiConnectTransport { _, _, _ -> throw cancelled })

        org.junit.Assert.assertSame(cancelled, runCatching { backend.fetchDecks() }.exceptionOrNull())
    }

    @Test
    fun serviceErrorKeepsRejectionReasonWithoutEchoingTheSubmittedKey() {
        val backend = AnkiConnectBackend("https://anki.example.com", FakeAnkiConnectTransport(
            """{"result":null,"error":"key echoed-anki-secret rejected for this operation"}""",
        ), apiKey = "echoed-anki-secret")

        val error = runCatching { backend.fetchDecks() }.exceptionOrNull()!!

        assertFalse(error.message.orEmpty().contains("echoed-anki-secret"))
            val stack = java.io.StringWriter().also { error.printStackTrace(java.io.PrintWriter(it)) }.toString()
            assertFalse(stack.contains("echoed-anki-secret"))
        assertTrue(error.message.orEmpty().contains("rejected for this operation"))
    }

    @Test
    fun httpErrorKeepsStatusAndReasonWithoutEchoingTheSubmittedKey() {
        okhttp3.mockwebserver.MockWebServer().use { server ->
            server.enqueue(okhttp3.mockwebserver.MockResponse().setResponseCode(403)
                .setBody("key echoed-anki-secret rejected for this operation"))
            val backend = AnkiConnectBackend(server.url("/").toString(), apiKey = "echoed-anki-secret")

            val error = runCatching { backend.fetchDecks() }.exceptionOrNull()!!

            assertFalse(error.message.orEmpty().contains("echoed-anki-secret"))
            val stack = java.io.StringWriter().also { error.printStackTrace(java.io.PrintWriter(it)) }.toString()
            assertFalse(stack.contains("echoed-anki-secret"))
            assertTrue(error.message.orEmpty().contains("403"))
            assertTrue(error.message.orEmpty().contains("rejected for this operation"))
        }
    }

    @Test
    fun pingUsesVersionAction() {
        val transport = FakeAnkiConnectTransport("""{"result":6,"error":null}""")
        val backend = AnkiConnectBackend("https://anki.example.com", transport)

        assertTrue(backend.isAvailable())
        assertEquals(listOf("version"), transport.actions)
    }

    @Test
    fun requestsIncludeApiKeyWhenConfigured() {
        val transport = FakeAnkiConnectTransport("""{"result":6,"error":null}""")
        val backend = AnkiConnectBackend(
            endpoint = "https://anki.example.com",
            transport = transport,
            apiKey = "hoshi-secret",
        )

        assertTrue(backend.isAvailable())

        assertEquals("hoshi-secret", transport.lastBody().getValue("key").jsonPrimitive.content)
    }

    @Test
    fun requestsOmitEmptyApiKey() {
        val transport = FakeAnkiConnectTransport("""{"result":6,"error":null}""")
        val backend = AnkiConnectBackend(
            endpoint = "https://anki.example.com",
            transport = transport,
            apiKey = "",
        )

        assertTrue(backend.isAvailable())

        assertFalse("key" in transport.lastBody())
    }

    @Test
    fun requestsIncludeWhitespaceApiKeyWhenConfigured() {
        val transport = FakeAnkiConnectTransport("""{"result":6,"error":null}""")
        val backend = AnkiConnectBackend(
            endpoint = "https://anki.example.com",
            transport = transport,
            apiKey = " ",
        )

        assertTrue(backend.isAvailable())

        assertEquals(" ", transport.lastBody().getValue("key").jsonPrimitive.content)
    }

    @Test
    fun fetchesDecksAndNoteTypesFromAnkiConnect() {
        val transport = FakeAnkiConnectTransport(
            """{"result":["Default","Mining"],"error":null}""",
            """{"result":["Basic","Lapis"],"error":null}""",
            """{"result":["Front","Back"],"error":null}""",
            """{"result":["Expression","Sentence"],"error":null}""",
        )
        val backend = AnkiConnectBackend("https://anki.example.com", transport)

        assertEquals(listOf("Default", "Mining"), backend.fetchDecks().map { it.name })
        assertEquals(
            listOf(
                AnkiNoteType(
                    id = ankiConnectStableId("model", "Basic"),
                    name = "Basic",
                    fields = listOf("Front", "Back"),
                ),
                AnkiNoteType(
                    id = ankiConnectStableId("model", "Lapis"),
                    name = "Lapis",
                    fields = listOf("Expression", "Sentence"),
                ),
            ),
            backend.fetchNoteTypes(),
        )
        assertEquals(
            listOf("deckNames", "modelNames", "modelFieldNames", "modelFieldNames"),
            transport.actions,
        )
    }

    @Test
    fun sortsDecksFetchedFromAnkiConnect() {
        val transport = FakeAnkiConnectTransport(
            """{"result":["Mining::Light Novel","Zulu","Mining","Default","Mining::Grammar"],"error":null}""",
        )
        val backend = AnkiConnectBackend("https://anki.example.com", transport)

        assertEquals(
            listOf(
                "Default",
                "Mining",
                "Mining::Grammar",
                "Mining::Light Novel",
                "Zulu",
            ),
            backend.fetchDecks().map { it.name },
        )
    }

    @Test
    fun duplicateCheckSendsDeckRootAndAllModelsOptions() {
        val transport = FakeAnkiConnectTransport(
            """{"result":[{"canAdd":false,"error":"duplicate"}],"error":null}""",
        )
        val backend = AnkiConnectBackend("https://anki.example.com", transport)

        assertTrue(
            backend.isDuplicate(
                deck = AnkiDeck(id = 1L, name = "Mining::Light Novel"),
                noteType = AnkiNoteType(id = 2L, name = "Lapis", fields = listOf("Expression")),
                key = "食べる",
                duplicateScope = AnkiDuplicateScope.DeckRoot,
                checkDuplicatesAcrossAllModels = true,
            ),
        )

        val note = transport.lastBody()
            .getValue("params")
            .jsonObject
            .getValue("notes")
            .jsonArray[0]
            .jsonObject
        val options = note.getValue("options").jsonObject
        val scopeOptions = options.getValue("duplicateScopeOptions").jsonObject
        assertEquals("deck", options.getValue("duplicateScope").jsonPrimitive.content)
        assertEquals("Mining", scopeOptions.getValue("deckName").jsonPrimitive.content)
        assertTrue(scopeOptions.getValue("checkChildren").jsonPrimitive.content.toBoolean())
        assertTrue(scopeOptions.getValue("checkAllModels").jsonPrimitive.content.toBoolean())
    }

    @Test
    fun addNoteStoresMediaAndCanSync() {
        val transport = FakeAnkiConnectTransport(
            """{"result":"hoshi_dict_image.png","error":null}""",
            """{"result":123,"error":null}""",
            """{"result":null,"error":null}""",
        )
        val backend = AnkiConnectBackend(
            endpoint = "https://anki.example.com",
            transport = transport,
            apiKey = "hoshi-secret",
        )

        assertEquals(
            """<img src="hoshi_dict_image.png">""",
            backend.addMediaFromBytes(
                bytes = byteArrayOf(1, 2, 3),
                preferredName = "hoshi_dict_image.png",
                mimeType = "image/png",
            ),
        )
        assertTrue(
            backend.addNote(
                deck = AnkiDeck(id = 1L, name = "Mining"),
                noteType = AnkiNoteType(id = 2L, name = "Lapis", fields = listOf("Expression", "Picture")),
                fieldsByName = mapOf("Expression" to "食べる", "Picture" to "hoshi_dict_image.png"),
                tags = setOf("hoshi", "reader"),
                allowDupes = false,
                duplicateScope = AnkiDuplicateScope.Collection,
                checkDuplicatesAcrossAllModels = false,
            ),
        )
        assertTrue(backend.sync())

        assertEquals(listOf("storeMediaFile", "addNote", "sync"), transport.actions)
        transport.bodies.forEach { body ->
            assertEquals("hoshi-secret", body.getValue("key").jsonPrimitive.content)
        }
        val mediaParams = transport.bodies.first().getValue("params").jsonObject
        assertEquals("hoshi_dict_image.png", mediaParams.getValue("filename").jsonPrimitive.content)
        assertEquals("AQID", mediaParams.getValue("data").jsonPrimitive.content)
        val addNote = transport.bodies[1].getValue("params").jsonObject.getValue("note").jsonObject
        assertEquals("Mining", addNote.getValue("deckName").jsonPrimitive.content)
        assertEquals("Lapis", addNote.getValue("modelName").jsonPrimitive.content)
        assertFalse(addNote.getValue("options").jsonObject.getValue("allowDuplicate").jsonPrimitive.content.toBoolean())
        assertEquals(listOf("hoshi", "reader"), addNote.getValue("tags").jsonArray.map { tag ->
            tag.jsonPrimitive.content
        })
    }

    @Test
    fun mediaUploadNeedsAnAcknowledgementOfTheReferencedFilename() {
        for (result in listOf("null", "\"different.mp3\"")) {
            val backend = AnkiConnectBackend("https://anki.example.com",
                FakeAnkiConnectTransport("""{"result":$result,"error":null}"""))
            val error = runCatching { backend.addMediaFromBytes(byteArrayOf(1), "audio.mp3", "audio/mpeg") }.exceptionOrNull()
            assertTrue(error is java.io.IOException)
        }
    }

    @Test
    fun existingCoverSkipsUploadAndReturnsTheImageReference() = runBlocking {
        val transport = FakeAnkiConnectTransport("""{"result":["$CoverName"],"error":null}""")
        val backend = AnkiConnectBackend("https://anki.example.com", transport, apiKey = "hoshi-secret")

        assertEquals("""<img src="$CoverName">""", backend.addCoverFromBytes(byteArrayOf(1, 2, 3), CoverName, "image/png"))

        assertEquals(listOf("getMediaFilesNames"), transport.actions)
        val request = transport.lastBody()
        assertEquals(CoverName, request.getValue("params").jsonObject.getValue("pattern").jsonPrimitive.content)
        assertEquals("hoshi-secret", request.getValue("key").jsonPrimitive.content)
    }

    @Test
    fun missingCoverOrFailedLookupFallsBackToUpload() = runBlocking {
        for (lookupResponse in listOf(
            """{"result":[],"error":null}""",
            """{"result":["other_$CoverName"],"error":null}""",
            """{"result":null,"error":"unsupported action"}""",
            """{"result":false,"error":null}""",
        )) {
            val transport = FakeAnkiConnectTransport(lookupResponse, """{"result":"$CoverName","error":null}""")
            val backend = AnkiConnectBackend("https://anki.example.com", transport)

            assertEquals("""<img src="$CoverName">""", backend.addCoverFromBytes(byteArrayOf(1, 2, 3), CoverName, "image/png"))

            assertEquals(listOf("getMediaFilesNames", "storeMediaFile"), transport.actions)
            val upload = transport.lastBody().getValue("params").jsonObject
            assertEquals(CoverName, upload.getValue("filename").jsonPrimitive.content)
            assertEquals("AQID", upload.getValue("data").jsonPrimitive.content)
        }
    }

    @Test
    fun cancelledCoverLookupDoesNotUpload() = runBlocking {
        val cancelled = CancellationException("cover lookup cancelled")
        val actions = mutableListOf<String>()
        val backend = AnkiConnectBackend("https://anki.example.com", AnkiConnectTransport { _, body, _ ->
            actions += Json.parseToJsonElement(body).jsonObject.getValue("action").jsonPrimitive.content
            throw cancelled
        })

        val error = runCatching {
            backend.addCoverFromBytes(byteArrayOf(1, 2, 3), CoverName, "image/png")
        }.exceptionOrNull()

        assertSame(cancelled, error)
        assertEquals(listOf("getMediaFilesNames"), actions)
    }

    @Test
    fun addNoteIgnoresFieldsOutsideSelectedNoteType() {
        val transport = FakeAnkiConnectTransport("""{"result":123,"error":null}""")
        val backend = AnkiConnectBackend("https://anki.example.com", transport)

        assertTrue(
            backend.addNote(
                deck = AnkiDeck(id = 1L, name = "Mining"),
                noteType = AnkiNoteType(id = 2L, name = "Basic", fields = listOf("Front", "Back")),
                fieldsByName = mapOf(
                    "Expression" to "食べる",
                    "Front" to "食べる",
                    "Back" to "eat",
                    "Picture" to "cover.png",
                ),
                tags = emptySet(),
                allowDupes = false,
                duplicateScope = AnkiDuplicateScope.Collection,
                checkDuplicatesAcrossAllModels = false,
            ),
        )

        val fields = transport.lastBody()
            .getValue("params")
            .jsonObject
            .getValue("note")
            .jsonObject
            .getValue("fields")
            .jsonObject
        assertEquals(setOf("Front", "Back"), fields.keys)
        assertEquals("食べる", fields.getValue("Front").jsonPrimitive.content)
        assertEquals("eat", fields.getValue("Back").jsonPrimitive.content)
    }

    @Test
    fun openNotesUsesGuiBrowseWithFirstFieldModelAndDeckRootQuery() {
        val transport = FakeAnkiConnectTransport("""{"result":[],"error":null}""")
        val backend = AnkiConnectBackend("https://anki.example.com", transport)

        assertTrue(
            backend.openNotes(
                deck = AnkiDeck(1L, "Mining::Light Novel"),
                noteType = AnkiNoteType(2L, "Lapis", listOf("Expression")),
                key = "食べ\"る",
                duplicateScope = AnkiDuplicateScope.DeckRoot,
                checkDuplicatesAcrossAllModels = false,
            ),
        )

        assertEquals("guiBrowse", transport.actions.single())
        assertEquals(
            "\"Expression:食べる\" \"note:Lapis\" \"deck:Mining\"",
            transport.lastBody()
                .getValue("params")
                .jsonObject
                .getValue("query")
                .jsonPrimitive
                .content,
        )
    }

    @Test
    fun ankiConnectErrorBecomesFetchExceptionMessage() {
        val transport = FakeAnkiConnectTransport("""{"result":null,"error":"permission denied"}""")
        val backend = AnkiConnectBackend("https://anki.example.com", transport)

        val error = try {
            backend.fetchDecks()
            throw AssertionError("Expected fetch to fail.")
        } catch (error: AnkiFetchException) {
            error
        }

        assertEquals("permission denied", error.message)
    }

    private class FakeAnkiConnectTransport(
        vararg responses: String,
    ) : AnkiConnectTransport {
        private val responses = ArrayDeque(responses.toList())
        val bodies = mutableListOf<JsonObject>()
        val actions: List<String>
            get() = bodies.map { it.getValue("action").jsonPrimitive.content }

        override fun post(url: String, body: String, timeoutMillis: Int): String {
            assertEquals("https://anki.example.com", url)
            assertEquals(10_000, timeoutMillis)
            bodies += json.parseToJsonElement(body).jsonObject
            return responses.removeFirst()
        }

        fun lastBody(): JsonObject = bodies.last()

        private companion object {
            val json = Json { ignoreUnknownKeys = true }
        }
    }

    private companion object {
        const val CoverName = "hoshi_cover_7037807198c22a7d2b0807371d763779a84fdfcf.png"
    }
}
