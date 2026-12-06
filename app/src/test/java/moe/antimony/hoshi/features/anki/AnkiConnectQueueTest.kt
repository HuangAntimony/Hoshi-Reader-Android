package moe.antimony.hoshi.features.anki

import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AnkiConnectQueueTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun committedCardsAndMediaSurviveReopeningAndAreRemovedTogether() = runBlocking {
        val root = temporary.newFolder()
        val queue = AnkiConnectQueue(root, Dispatchers.IO)
        val note = checkNotNull(enqueue(queue))
        queue.update(note.copy(addStarted = true))
        val restored = AnkiConnectQueue(root, Dispatchers.IO)
        restored.load()
        val pending = restored.notes.value.single()
        assertTrue(pending.addStarted)
        assertEquals("猫", pending.fields["Front"])
        val media = restored.mediaFile(pending, pending.media.single())
        assertEquals("audio", media.readText())
        restored.remove(note.id)
        assertFalse(media.exists())
        val reopened = AnkiConnectQueue(root, Dispatchers.IO)
        reopened.load()
        assertTrue(reopened.notes.value.isEmpty())
    }

    @Test fun pendingDuplicateUsesCanonicalWordAndDeckRootAndRespectsDestination() {
        val note = AnkiQueuedNote(
            "id", AnkiQueueDestination("p", "host"), 0, "Café",
            AnkiDeck(1, "Mining::Books"), AnkiNoteType(2, "Basic", listOf("Front")),
            mapOf("Front" to "Café"), emptySet(), emptyList(),
        )
        val deck = AnkiDeck(3, "mining::Other")
        val model = AnkiNoteType(4, "Other", listOf("Word"))
        val settings = AnkiSettings(duplicateScope = AnkiDuplicateScope.DeckRoot, checkDuplicatesAcrossAllModels = true)
        assertTrue(note.matches(note.destination, deck, model, "Cafe\u0301", settings))
        assertFalse(note.matches(note.destination, deck, model, "Café", settings.copy(duplicateScope = AnkiDuplicateScope.Deck)))
        assertFalse(note.matches(note.destination.copy(profileId = "other"), deck, model, "Café", settings))
        assertFalse(note.matches(note.destination.copy(endpointHash = "other"), deck, model, "Café", settings))
        assertFalse(note.matches(note.destination, deck, model, "Café", settings.copy(checkDuplicatesAcrossAllModels = false)))
    }

    private suspend fun enqueue(queue: AnkiConnectQueue) = queue.enqueue { id, directory ->
        File(directory, "audio.mp3").writeText("audio")
        AnkiQueuedNote(
            id, AnkiQueueDestination("p", "host"), 0L, "猫",
            AnkiDeck(1, "Mining"), AnkiNoteType(2, "Basic", listOf("Front")),
            mapOf("Front" to "猫"),
            emptySet(), listOf(AnkiQueuedMedia("audio.mp3", "audio/mpeg")),
        )
    }
}
