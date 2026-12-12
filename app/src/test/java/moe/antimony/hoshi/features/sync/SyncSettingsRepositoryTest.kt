package moe.antimony.hoshi.features.sync

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SyncSettingsRepositoryTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun emitsIosUploadBooksDefaultWhenNoSettingsWereSaved() = runBlocking {
        repository().use { repository ->
            val settings = repository.settings.first()

            assertEquals(SyncProvider.Gdrive, settings.provider)
            assertFalse(settings.enabled)
            assertTrue(settings.uploadBooks)
        }
    }

    @Test
    fun persistsAndBoundsBookTransferConcurrency() = runBlocking {
        repository().use { repository ->
            assertEquals(8, SyncSettings().transferConcurrency)
            assertEquals(8, repository.settings.first().transferConcurrency)
            for ((value, expected) in listOf(1 to 1, 2 to 2, 8 to 8, 0 to 1, 9 to 8)) {
                repository.update { it.copy(transferConcurrency = value) }
                assertEquals(expected, repository.settings.first().transferConcurrency)
            }
        }
    }

    @Test
    fun movesAnExistingLoginToTtuOnlyOnce() = runBlocking {
        repository(hasTtuLogin = { true }).use { repository ->
            assertEquals(SyncProvider.Ttu, repository.settings.first().provider)
            repository.update { it.copy(provider = SyncProvider.Gdrive) }
            assertEquals(SyncProvider.Gdrive, repository.settings.first().provider)
        }
    }

    @Test
    fun persistsUploadBooksDisabledOverride() = runBlocking {
        repository().use { repository ->
            repository.update { it.copy(uploadBooks = false) }

            assertFalse(repository.settings.first().uploadBooks)
        }
    }

    @Test
    fun remoteListingChangesForProviderConnectionAndCacheButNotTransferOptions() = runBlocking {
        repository().use { repository ->
            val revision = repository.remoteBooksRevision
            val initial = revision.value
            repository.update { it.copy(transferConcurrency = 2, autoSyncEnabled = true) }
            assertEquals(initial, revision.value)
            repository.update { it.copy(enabled = true) }
            assertEquals(initial + 1, revision.value)
            repository.update { it.copy(provider = SyncProvider.Ttu) }
            assertEquals(initial + 2, revision.value)
            repository.clearGoogleDriveCache()
            assertEquals(initial + 3, revision.value)
            repository.update { it.copy(enabled = false) }
            assertEquals(initial + 4, revision.value)
        }
    }

    @Test
    fun clearsGoogleDriveCacheThroughRepositoryBoundary() = runBlocking {
        val drive = FakeDriveSyncDataSource()
        repository(drive).use { repository ->
            repository.clearGoogleDriveCache()
        }

        assertEquals(1, drive.clearCacheCalls)
    }

    private fun repository(drive: DriveSyncDataSource = FakeDriveSyncDataSource(), hasTtuLogin: suspend () -> Boolean = { false }): RepositoryHandle {
        val scope = CoroutineScope(Dispatchers.IO + Job())
        val dataStore = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { tempFolder.newFile("sync-settings.preferences_pb") },
        )
        return RepositoryHandle(SyncSettingsRepository(dataStore, drive, hasTtuLogin = hasTtuLogin), scope)
    }

    private class RepositoryHandle(
        private val repository: SyncSettingsRepository,
        private val scope: CoroutineScope,
    ) : AutoCloseable {
        val settings = repository.settings
        val remoteBooksRevision = repository.remoteBooksRevision

        suspend fun update(transform: (SyncSettings) -> SyncSettings) {
            repository.update(transform)
        }

        suspend fun clearGoogleDriveCache() {
            repository.clearGoogleDriveCache()
        }

        override fun close() {
            scope.cancel()
        }
    }

    private class FakeDriveSyncDataSource : DriveSyncDataSource {
        var clearCacheCalls = 0

        override suspend fun findRootFolder(): String = "root"

        override suspend fun ensureBookFolder(
            bookTitle: String,
            rootFolderId: String,
            coverImageDataProvider: (suspend () -> ByteArray?)?,
        ): String = "folder"

        override suspend fun listSyncFiles(folderId: String): DriveSyncFiles =
            DriveSyncFiles(bookData = null, progress = null, statistics = null, audioBook = null)

        override suspend fun getProgressFile(fileId: String): TtuProgress =
            TtuProgress(dataId = 0, exploredCharCount = 0, progress = 0.0, lastBookmarkModified = 0L)

        override suspend fun getStatsFile(fileId: String): List<moe.antimony.hoshi.epub.ReadingStatistics> =
            emptyList()

        override suspend fun getAudioBookFile(fileId: String): TtuAudioBook =
            TtuAudioBook(title = "", playbackPosition = 0.0, lastAudioBookModified = 0L)

        override suspend fun updateProgressFile(folderId: String, fileId: String?, progress: TtuProgress) = Unit

        override suspend fun updateStatsFile(
            folderId: String,
            fileId: String?,
            stats: List<moe.antimony.hoshi.epub.ReadingStatistics>,
        ) = Unit

        override suspend fun updateAudioBookFile(folderId: String, fileId: String?, audioBook: TtuAudioBook) = Unit

        override fun clearCache() {
            clearCacheCalls += 1
        }
    }
}
