package moe.antimony.hoshi.features.bookshelf

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.core.DataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import moe.antimony.hoshi.epub.BookSortOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BookshelfSettingsRepositoryTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun emitsIosDefaultsWhenNoSettingsWereSaved() = runBlocking {
        repository().use { repository ->
            val settings = repository.settings.first()

            assertEquals(BookSortOption.Recent, settings.sortOption)
            assertFalse(settings.sortReversed)
            assertFalse(settings.showReading)
            assertEquals(BookshelfCoverMode.Show, settings.coverMode)
            assertEquals(BookshelfHomeLayout.Grid, settings.homeLayout)
            assertTrue(settings.showCompleted)
            assertTrue(settings.showSeries)
        }
    }

    @Test
    fun persistsSortOptionAndReadingShelfVisibility() = runBlocking {
        repository().use { repository ->
            repository.update { it.copy(sortOption = BookSortOption.Title, showReading = true) }

            val settings = repository.settings.first()

            assertEquals(BookSortOption.Title, settings.sortOption)
            assertTrue(settings.showReading)
        }
    }

    @Test
    fun explicitSortDirectionIsIdempotentForBothCriteria() {
        for (option in BookSortOption.entries) {
            val settings = BookshelfSettings(sortOption = option)
            val ascending = settings.withSortDirection(BookSortDirection.Ascending)
            val descending = settings.withSortDirection(BookSortDirection.Descending)
            assertEquals(option == BookSortOption.Recent, ascending.sortReversed)
            assertEquals(option == BookSortOption.Title, descending.sortReversed)
            assertEquals(ascending, ascending.withSortDirection(BookSortDirection.Ascending))
            assertEquals(descending, descending.withSortDirection(BookSortDirection.Descending))
        }
    }

    @Test
    fun persistsEveryBookshelfCoverMode() = runBlocking {
        repository().use { repository ->
            BookshelfCoverMode.entries.forEach { mode ->
                repository.update { it.copy(coverMode = mode) }

                assertEquals(mode, repository.settings.first().coverMode)
            }
        }
    }

    @Test
    fun invalidStoredCoverModeFallsBackToShow() = runBlocking {
        repository().use { repository ->
            repository.writeRawCoverMode("Unknown")

            assertEquals(BookshelfCoverMode.Show, repository.settings.first().coverMode)
        }
    }

    @Test
    fun restoresViewPreferencesAndPreservesThemAcrossOtherUpdates() = runBlocking {
        val file = tempFolder.newFile("restored-settings.preferences_pb")
        val firstJob = Job()
        val firstStore = PreferenceDataStoreFactory.create(
            scope = CoroutineScope(Dispatchers.IO + firstJob),
            produceFile = { file },
        )
        try {
            firstStore.edit { it[booleanPreferencesKey("bookshelfHideCollapsedShelfThumbnails")] = true }
            BookshelfSettingsRepository(firstStore).update {
                it.copy(homeLayout = BookshelfHomeLayout.List, showCompleted = false, showSeries = false, sortReversed = true)
            }
        } finally {
            firstJob.cancel()
            firstJob.join()
        }
        val secondJob = Job()
        val secondStore = PreferenceDataStoreFactory.create(
            scope = CoroutineScope(Dispatchers.IO + secondJob),
            produceFile = { file },
        )
        try {
            val restored = BookshelfSettingsRepository(secondStore)
            val initial = restored.settings.first()
            assertEquals(BookSortDirection.Ascending, initial.sortDirection)
            assertEquals(
                BookshelfSettings(homeLayout = BookshelfHomeLayout.List, showCompleted = false, showSeries = false, sortReversed = true),
                initial,
            )
            restored.update { it.copy(sortOption = BookSortOption.Title, showReading = true, coverMode = BookshelfCoverMode.Hide) }
            val settings = restored.settings.first()
            assertEquals(BookSortOption.Title, settings.sortOption)
            assertTrue(settings.sortReversed)
            assertEquals(BookSortDirection.Descending, settings.sortDirection)
            assertTrue(settings.showReading)
            assertEquals(BookshelfCoverMode.Hide, settings.coverMode)
            assertEquals(BookshelfHomeLayout.List, settings.homeLayout)
            assertFalse(settings.showCompleted)
            assertFalse(settings.showSeries)
        } finally {
            secondJob.cancel()
            secondJob.join()
        }
    }

    private fun repository(): RepositoryHandle {
        val scope = CoroutineScope(Dispatchers.IO + Job())
        val dataStore = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { tempFolder.newFile("bookshelf-settings.preferences_pb") },
        )
        return RepositoryHandle(BookshelfSettingsRepository(dataStore), dataStore, scope)
    }

    private class RepositoryHandle(
        private val repository: BookshelfSettingsRepository,
        private val dataStore: DataStore<Preferences>,
        private val scope: CoroutineScope,
    ) : AutoCloseable {
        val settings = repository.settings

        suspend fun update(transform: (BookshelfSettings) -> BookshelfSettings) {
            repository.update(transform)
        }

        suspend fun writeRawCoverMode(value: String) {
            dataStore.edit { preferences ->
                preferences[stringPreferencesKey("bookshelfCoverMode")] = value
            }
        }

        override fun close() {
            scope.cancel()
        }
    }
}
