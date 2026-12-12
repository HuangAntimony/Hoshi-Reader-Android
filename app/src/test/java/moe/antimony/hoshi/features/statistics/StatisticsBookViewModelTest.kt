package moe.antimony.hoshi.features.statistics

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.antimony.hoshi.epub.ReadingSession
import moe.antimony.hoshi.ui.resolve
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class StatisticsBookViewModelTest {
    @Test
    fun visibleBookReusesTheReadAndCatchesUpAfterHiddenChanges() = runTest {
        val repository = object : StatisticsRepositoryFake() {
            var reads = 0
            override suspend fun loadBookStatistics(folder: String): StatisticsBookRecords? {
                reads++
                return storedBook
            }
        }.apply { storedBook = book() }
        val model = StatisticsBookViewModel(repository, backgroundScope)
        val first = model.observeBook("book")
        runCurrent()
        first.cancel()
        val second = model.observeBook("book")
        runCurrent()
        assertEquals(1, repository.reads)
        model.edit("2026-09-17")
        model.changeDraft { it.copy(characters = "1234") }
        second.cancel()
        repository.statisticsRevision.value++
        repository.booksRevision.value++
        runCurrent()
        assertEquals(1, repository.reads)
        model.observeBook("book")
        runCurrent()
        assertEquals(2, repository.reads)
        assertEquals("1234", model.uiState.value.draft?.characters)
        repository.deleteSessions("book", listOf("2026-09-17"))
        repository.statisticsRevision.value++
        runCurrent()
        assertEquals(3, repository.reads)
        assertNull(model.uiState.value.draft)
    }

    @Test
    fun ownWriteReadsBackOnceAndALaterSyncDuringReadbackStillWins() = runTest {
        val gate = CompletableDeferred<Unit>()
        val repository = object : StatisticsRepositoryFake() {
            var reads = 0
            override suspend fun editSession(folder: String, id: String, characters: Int?, readingTime: Double?) {
                super.editSession(folder, id, characters, readingTime)
                statisticsRevision.value++
            }
            override suspend fun loadBookStatistics(folder: String): StatisticsBookRecords? {
                val snapshot = storedBook
                if (++reads == 3) gate.await()
                return snapshot
            }
        }.apply { storedBook = book() }
        val model = StatisticsBookViewModel(repository, backgroundScope)
        model.observeBook("book")
        runCurrent()
        model.edit("2026-09-17")
        model.changeDraft { it.copy(characters = "1234") }
        model.saveSession()
        runCurrent()
        assertEquals(2, repository.reads)
        model.edit("2026-09-17")
        model.changeDraft { it.copy(characters = "555") }
        model.saveSession()
        runCurrent()
        repository.storedBook = requireNotNull(repository.storedBook).copy(title = "Updated")
        repository.booksRevision.value++
        runCurrent()
        assertEquals(3, repository.reads)
        gate.complete(Unit)
        runCurrent()
        assertEquals(4, repository.reads)
        assertEquals("Updated", model.uiState.value.book?.title)
        assertFalse(model.uiState.value.isSaving)
    }

    @Test
    fun cloudDeletionWhileEditingClosesDraftAndSaveDoesNotRestoreSession() = runTest {
        val repository = StatisticsRepositoryFake().apply { storedBook = book() }
        val model = StatisticsBookViewModel(repository, backgroundScope)
        model.load("book")
        runCurrent()
        model.edit("2026-09-17")
        model.changeDraft { it.copy(characters = "1500") }
        repository.deleteSessions("book", listOf("2026-09-17"))
        model.load("book")
        runCurrent()
        model.saveSession()
        runCurrent()
        assertNull(model.uiState.value.draft)
        assertNull(repository.storedBook!!.sessions.getValue("2026-09-17").value)
        assertFalse(model.uiState.value.isSaving)
    }

    @Test
    fun refreshKeepsUnsavedInputWhenSessionStillExists() = runTest {
        val repository = StatisticsRepositoryFake().apply { storedBook = book() }
        val model = StatisticsBookViewModel(repository, backgroundScope)
        model.load("book")
        runCurrent()
        model.edit("2026-09-17")
        model.changeDraft { it.copy(characters = "1500") }
        model.load("book")
        runCurrent()
        assertEquals("1500", model.uiState.value.draft?.characters)
        model.saveSession()
        runCurrent()
        assertEquals(1500, repository.storedBook!!.sessions.getValue("2026-09-17").value!!.charactersRead)
    }

    @Test
    fun loadFailurePreservesUnderlyingDiagnosticCause() = runTest {
        val repository = object : StatisticsRepositoryFake() {
            override suspend fun loadBookStatistics(folder: String): StatisticsBookRecords? =
                throw java.io.IOException("Statistics read failed", IllegalStateException("Malformed daily record"))
        }
        val model = StatisticsBookViewModel(repository, backgroundScope)
        model.load("book")
        runCurrent()
        val message = requireNotNull(model.uiState.value.error).resolve(
            getString = { _, _ -> "Unable to update statistics." },
            getQuantityString = { _, _, _ -> "" },
        )
        assertTrue(message.startsWith("Unable to update statistics."))
        assertTrue(message.contains("Statistics read failed"))
        assertTrue(message.contains("Malformed daily record"))
    }

    @Test
    fun editRoundsMinutesAndSaveFailureKeepsDraft() = runTest {
        val repository = StatisticsRepositoryFake().apply { storedBook = book() }
        val model = StatisticsBookViewModel(repository, backgroundScope)
        model.load("book")
        runCurrent()
        model.edit("2026-09-17")
        assertEquals("1", model.uiState.value.draft?.hours)
        assertEquals("2", model.uiState.value.draft?.minutes)
        model.changeDraft { it.copy(characters = "1500") }
        repository.failWrites = true
        model.saveSession()
        runCurrent()
        assertEquals("1500", model.uiState.value.draft?.characters)
        assertNotNull(model.uiState.value.error)
        repository.failWrites = false
        model.saveSession()
        runCurrent()
        assertNull(model.uiState.value.draft)
        assertEquals(1500, model.uiState.value.book!!.sessions.values.single().value!!.charactersRead)
        assertEquals(3690.0, model.uiState.value.book!!.sessions.values.single().value!!.readingTime, 0.0)
    }

    @Test
    fun deletingFromAnInvalidDraftKeepsInputOnFailureAndClosesItOnSuccess() = runTest {
        val repository = StatisticsRepositoryFake().apply { storedBook = book() }
        val model = StatisticsBookViewModel(repository, backgroundScope)
        model.load("book")
        runCurrent()
        model.edit("2026-09-17")
        model.changeDraft { it.copy(characters = "") }
        repository.failWrites = true
        model.deleteSession("2026-09-17")
        runCurrent()
        assertEquals("", model.uiState.value.draft?.characters)
        assertEquals(1, model.uiState.value.book!!.sessions.size)
        assertNotNull(model.uiState.value.error)
        repository.failWrites = false
        model.deleteSession("2026-09-17")
        runCurrent()
        assertNull(model.uiState.value.draft)
        assertTrue(model.uiState.value.book!!.sessions.values.all { it.value == null })
        assertFalse(model.uiState.value.closeRequested)
    }

    @Test
    fun deletingLastArchivedDayReturnsToDashboard() = runTest {
        val repository = StatisticsRepositoryFake().apply { storedBook = book().copy(isArchived = true) }
        val model = StatisticsBookViewModel(repository, backgroundScope)
        model.load("book")
        runCurrent()
        model.edit("2026-09-17")
        model.deleteSession("2026-09-17")
        runCurrent()
        assertNull(model.uiState.value.draft)
        assertFalse(model.uiState.value.closeRequested)
    }

    @Test
    fun staleLoadCannotOverwriteASavedEditAndCancelDoesNotWrite() = runTest {
        val staleLoad = CompletableDeferred<StatisticsBookRecords?>()
        val repository = object : StatisticsRepositoryFake() {
            var loads = 0
            override suspend fun loadBookStatistics(folder: String): StatisticsBookRecords? {
                loads++
                return if (loads == 2) withContext(NonCancellable) { staleLoad.await() } else storedBook
            }
        }.apply { storedBook = book() }
        val model = StatisticsBookViewModel(repository, backgroundScope)
        model.load("book")
        runCurrent()
        model.edit("2026-09-17")
        model.changeDraft { it.copy(characters = "777") }
        model.cancelEdit()
        assertEquals(1000, repository.storedBook!!.sessions.values.single().value!!.charactersRead)
        assertNull(model.uiState.value.draft)
        model.load("book")
        runCurrent()
        model.edit("2026-09-17")
        model.changeDraft { it.copy(characters = "2000") }
        model.saveSession()
        runCurrent()
        staleLoad.complete(book())
        runCurrent()
        assertEquals(2000, model.uiState.value.book!!.sessions.values.single().value!!.charactersRead)
    }

    @Test
    fun invalidAndOverflowingDraftsCannotBeSaved() {
        assertFalse(StatisticsSessionDraft("2026-09-17", 0, "-1", "1", "0").canSave)
        assertFalse(StatisticsSessionDraft("2026-09-17", 0, "100", "1", "60").canSave)
        assertFalse(StatisticsSessionDraft("2026-09-17", 0, "100", "2147483647", "0").canSave)
        assertTrue(StatisticsSessionDraft("2026-09-17", 0, "0", "0", "0").canSave)
    }

    private fun book() = StatisticsBookRecords("book", "Book", false, mapOf(
        "2026-09-17" to moe.antimony.hoshi.features.sync.Timestamped<ReadingSession?>(1, ReadingSession(0, 3690000, charactersRead = 1000, readingTime = 3690.0)),
    ))
}
