package moe.antimony.hoshi.features.anki

import android.content.ContextWrapper
import android.os.Process
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.net.ConnectException
import java.nio.file.Files
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import moe.antimony.hoshi.features.audio.LocalAudioRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AnkiConnectQueueDeviceTest {
    @Test
    fun offlineMiningKeepsMediaAndDuplicateStateAcrossRepositoryRestart() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val arguments = InstrumentationRegistry.getArguments()
        val phase = arguments.getString("ankiQueuePhase")
        val fixture = arguments.getString("ankiQueueFixture")
        val scratch = if (phase == null) {
            Files.createTempDirectory(context.noBackupFilesDir.toPath(), "anki-offline-test").toFile()
        } else {
            require(phase in setOf("enqueue", "resume"))
            require(fixture != null && fixture.matches(Regex("[0-9a-fA-F-]{36}")))
            context.noBackupFilesDir.resolve("anki-test-$fixture").also {
                if (phase == "enqueue") check(it.mkdir()) else check(it.isDirectory)
            }
        }
        val storage = object : ContextWrapper(context) {
            override fun getNoBackupFilesDir() = scratch
        }
        val deck = AnkiDeck(1, "Mining")
        val model = AnkiNoteType(2, "Basic", listOf("Front", "Audio"))
        val settings = object : AnkiSettingsRepository {
            override val settings = MutableStateFlow(AnkiSettings(
                backendKind = AnkiBackendKind.AnkiConnect,
                ankiConnectUrl = "https://anki.example.com",
                availableDecks = listOf(deck),
                availableNoteTypes = listOf(model),
                cardFormats = listOf(AnkiCardFormat("word", "Word", selectedDeckId = deck.id, selectedNoteTypeId = model.id,
                    fieldMappings = mapOf("Front" to "{expression}", "Audio" to "{sentence-audio}"))),
            ))
            override suspend fun update(transform: (AnkiSettings) -> AnkiSettings) {
                settings.value = transform(settings.value)
            }
        }
        var online = false
        val actions = mutableListOf<String>()
        val transport = AnkiConnectTransport { _, body, _ ->
            val request = Json.parseToJsonElement(body).jsonObject
            val action = request.getValue("action").jsonPrimitive.content
            actions += action
            if (!online) throw ConnectException("test endpoint offline")
            when (action) {
                "version" -> """{"result":6,"error":null}"""
                "storeMediaFile" -> {
                    val params = request.getValue("params").jsonObject
                    assertEquals("AQID", params.getValue("data").jsonPrimitive.content)
                    """{"result":${params.getValue("filename")},"error":null}"""
                }
                "addNote" -> {
                    val fields = request.getValue("params").jsonObject.getValue("note").jsonObject.getValue("fields").jsonObject
                    assertEquals("猫", fields.getValue("Front").jsonPrimitive.content)
                    assertTrue(fields.getValue("Audio").jsonPrimitive.content.startsWith("[sound:hoshi_sasayaki_"))
                    """{"result":123,"error":null}"""
                }
                else -> error("Unexpected request $action")
            }
        }
        fun createRepository() = AnkiRepository(
            context = storage,
            backend = AnkiDroidBackendAdapter(AndroidAnkiContentApi(storage)),
            settingsRepository = settings,
            localAudioRepository = LocalAudioRepository(scratch),
            ankiConnectBackendFactory = { endpoint, apiKey -> AnkiConnectBackend(endpoint, transport, apiKey = apiKey) },
        )
        val fixturePid = File(scratch, "fixture-pid")
        var keepFixture = false
        try {
            if (phase != "resume") {
                val source = File(scratch, "temporary.mp3").apply { writeBytes(byteArrayOf(1, 2, 3)) }
                val before = createRepository()
                assertTrue(before.mineEntry("""{"expression":"猫"}""", AnkiMiningContext("猫", sentenceAudioPath = source.path),
                    emptyList(), emptyList(), "word"))
                assertTrue(actions.isEmpty())
                assertTrue(source.delete())
                assertTrue(before.sendQueuedNotes())
                assertEquals(listOf("version"), actions)
                actions.clear()
            }
            if (phase == "enqueue") {
                fixturePid.writeText(Process.myPid().toString())
                keepFixture = true
                return@runBlocking
            }
            if (phase == "resume") assertFalse(fixturePid.readText().toInt() == Process.myPid())

            val restored = createRepository()
            val duplicates = restored.popupDuplicateStates(mapOf("{expression}" to "猫"), emptyList(), emptyList())
            assertEquals(AnkiDuplicateState(true, false), duplicates["word"])
            assertEquals(1, restored.queuedNotes.value.size)
            online = true
            assertFalse(restored.sendQueuedNotes())
            assertEquals(listOf("version", "storeMediaFile", "addNote"), actions)
            assertTrue(restored.queuedNotes.value.isEmpty())
            assertTrue(scratch.resolve("anki-connect-queue").listFiles().orEmpty().isEmpty())
        } finally {
            if (!keepFixture) scratch.deleteRecursively()
        }
    }
}
