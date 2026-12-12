package moe.antimony.hoshi.features.anki

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class AnkiDroidClientTest {
    @Test fun oldSettingsDefaultToOfficialClientAndKumaRoundTrips() {
        val old = Json.decodeFromString<AnkiSettings>("""{"schemaVersion":2,"cardFormats":[{"id":"one","name":"One"}]}""")
        assertEquals(AnkiDroidClient.AnkiDroid, old.ankiDroidClient)
        val kuma = old.copy(ankiDroidClient = AnkiDroidClient.Kuma3)
        assertEquals(kuma, Json.decodeFromString<AnkiSettings>(Json.encodeToString(kuma)))
        assertEquals(2, kuma.schemaVersion)
    }

    @Test fun switchingClearsBindingsButKeepsFormatMetadataAndOtherPreferences() {
        val format = AnkiCardFormat("one", "Mining", AnkiFormatIcon.Circle, 1, "Deck", 2, "Basic", mapOf("Front" to "{expression}"), "custom")
        val original = AnkiSettings(
            cardFormats = listOf(format),
            availableDecks = listOf(AnkiDeck(1, "Deck")),
            availableNoteTypes = listOf(AnkiNoteType(2, "Basic", listOf("Front"))),
            allowDupes = true,
            ankiConnectUrl = "http://localhost:8765",
        )
        val switched = original.withAnkiDroidClient(AnkiDroidClient.Kuma3)
        assertEquals(AnkiDroidClient.Kuma3, switched.ankiDroidClient)
        assertEquals(format.copy(selectedDeckId = null, selectedDeckName = null, selectedNoteTypeId = null, selectedNoteTypeName = null), switched.cardFormats.single())
        assertTrue(switched.availableDecks.isEmpty())
        assertTrue(switched.availableNoteTypes.isEmpty())
        assertTrue(switched.allowDupes)
        assertEquals(original.ankiConnectUrl, switched.ankiConnectUrl)
        assertEquals(original, original.withAnkiDroidClient(AnkiDroidClient.AnkiDroid))
        assertNotEquals(original.connectionIdentity, switched.withAnkiDroidClient(AnkiDroidClient.AnkiDroid).connectionIdentity)
    }

    @Test fun clientsUseSeparatePermissionsProvidersAndExplicitIntentTargets() {
        for (client in AnkiDroidClient.entries) {
            assertEquals("${client.packageName}.flashcards", client.authority)
            assertEquals("${client.packageName}.permission.READ_WRITE_DATABASE", client.readWritePermission)
            assertEquals(client.packageName, ankiDroidSyncIntentSpec(client.packageName).packageName)
            assertEquals("com.ichi2.anki.DO_SYNC", ankiDroidSyncIntentSpec(client.packageName).action)
            assertEquals(client.packageName, ankiDroidBrowserIntentSpec("猫", client.packageName).packageName)
        }
        assertEquals("io.github.pedrubik2000.kuma3", AnkiDroidClient.Kuma3.packageName)
    }
}
