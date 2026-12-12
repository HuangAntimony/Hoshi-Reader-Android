package moe.antimony.hoshi.features.update

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UpdateCheckServiceTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val update = AvailableUpdate(
        versionName = "0.3.5",
        releaseUrl = "https://example.com/releases/tag/v0.3.5",
        assetName = "Hoshi-Reader-v0.3.5-arm64-v8a.apk",
        downloadUrl = "https://example.com/Hoshi-Reader-v0.3.5-arm64-v8a.apk",
        sha256 = "7977f9e95adec03fce35ef0640fdd2fe662c6521d625dc12242df5b66fb2254b",
    )

    @Test
    fun checkRecordsAvailableUpdateWithoutStartingDownload() = runBlocking {
        updateStore().use { store ->
            val downloads = FakeUpdateDownloadController()
            val promptEvents = UpdatePromptEvents(this, Dispatchers.IO) { null }
            val service = service(
                downloadController = downloads,
                updateStore = store.store,
                updatePromptEvents = promptEvents,
            )

            val outcome = service.check()

            assertTrue(outcome is UpdateCheckOutcome.Available)
            assertEquals(0, downloads.startedDownloads)
            assertEquals(UpdateDownloadRecordStatus.Available, store.store.load()?.status)
            assertNull(promptEvents.currentPrompt(store.store)?.promptKey())
        }
    }

    @Test
    fun automaticCheckSignalsPromptForNewAvailableUpdate() = runBlocking {
        updateStore().use { store ->
            val promptEvents = UpdatePromptEvents(this, Dispatchers.IO) { null }
            val service = service(
                downloadController = FakeUpdateDownloadController(),
                updateStore = store.store,
                updatePromptEvents = promptEvents,
            )

            val outcome = service.check(notifyAvailable = true)

            assertTrue(outcome is UpdateCheckOutcome.Available)
            assertEquals(update.promptKey(), promptEvents.currentPrompt(store.store)?.promptKey())
        }
    }

    @Test
    fun skippedUpdateDoesNotSurfaceAutomaticallyButManualChecksCanShowIt() = runBlocking {
        updateStore().use { store ->
            store.store.skip(update)
            val promptEvents = UpdatePromptEvents(this, Dispatchers.IO) { null }
            val service = service(
                downloadController = FakeUpdateDownloadController(),
                updateStore = store.store,
                updatePromptEvents = promptEvents,
            )

            val automatic = service.check(notifyAvailable = true)
            val manual = service.check(ignoreSkipped = true)

            assertTrue(automatic is UpdateCheckOutcome.Skipped)
            assertTrue(manual is UpdateCheckOutcome.Available)
            assertEquals(UpdateDownloadRecordStatus.Skipped, store.store.load()?.status)
            assertNull(promptEvents.currentPrompt(store.store)?.promptKey())
        }
    }

    @Test
    fun manualCheckAndPromptCollectionWaitForOneBackgroundStartupRead() = runTest {
        updateStore().use { store ->
            val started = CompletableDeferred<Unit>()
            val resume = CompletableDeferred<Unit>()
            var calls = 0
            val events = UpdatePromptEvents(this, StandardTestDispatcher(testScheduler)) {
                calls++
                started.complete(Unit)
                resume.await()
                store.store.load()
            }
            val check = async { service(FakeUpdateDownloadController(), store.store, events).check() }
            val prompt = async { events.currentPrompt(store.store) }
            started.await()
            testScheduler.runCurrent()
            assertFalse(check.isCompleted)
            assertFalse(prompt.isCompleted)
            resume.complete(Unit)
            assertTrue(check.await() is UpdateCheckOutcome.Available)
            assertNull(prompt.await())
            assertNull(events.currentPrompt(store.store))
            assertEquals(1, calls)
        }
    }

    @Test
    fun startupPromptsOnlyForTheSamePendingReleaseAndAnExistingDownload() = runBlocking {
        updateStore().use { store ->
            val records = store.store
            records.saveAvailable(update)
            val events = UpdatePromptEvents(this, Dispatchers.IO) { records.load() }
            assertEquals(update.promptKey(), events.currentPrompt(records)?.promptKey())
            records.skip(update)
            assertNull(events.currentPrompt(records))
            val later = update.copy(versionName = "0.3.6")
            records.saveAvailable(later)
            assertNull(events.currentPrompt(records))
            events.notifyAvailable(later)
            events.consumeAvailablePrompt(update.promptKey())
            assertEquals(later.promptKey(), events.currentPrompt(records)?.promptKey())
            events.consumeAvailablePrompt(later.promptKey())
            assertNull(events.currentPrompt(records))
            records.saveDownloading(later, "update.apk", 1L, later.downloadUrl)
            assertNull(events.currentPrompt(records))
            records.markDownloaded(1L)
            assertNull(events.currentPrompt(records))
            val downloaded = events.prompts(records.record, "0.3.4") { it == "update.apk" }.first()
            assertEquals(UpdateDownloadRecordStatus.Downloaded, downloaded?.status)
        }
    }

    @Test
    fun failedCleanupStillAllowsAutomaticChecksAndLivePrompts() = runBlocking {
        updateStore().use { store ->
            val events = UpdatePromptEvents(this, Dispatchers.IO) { throw IOException("APK unavailable") }
            service(FakeUpdateDownloadController(), store.store, events).check(notifyAvailable = true)
            assertEquals(update.promptKey(), events.currentPrompt(store.store)?.promptKey())
        }
    }

    @Test
    fun cleanupNeverClearsAReplacementSkipOrAnActiveDownloadWithTheSameFilename() = runBlocking {
        updateStore().use { store ->
            val records = store.store
            val file = tempFolder.newFile(AndroidUpdateDownloadManager.UpdateFileName)
            records.saveDownloading(update, file.name, 42L, update.downloadUrl)
            records.removeInstalledApks(listOf(file)) { error("Active download") }
            assertTrue(file.exists())
            records.markDownloaded(42L)
            val old = requireNotNull(records.load())
            records.skip(update.copy(versionName = "0.4.0"))
            records.clear(expected = old)
            records.removeInstalledApks(listOf(file)) { true }
            assertFalse(file.exists())
            assertEquals(UpdateDownloadRecordStatus.Skipped, records.load()?.status)
            file.createNewFile()
            records.saveDownloading(update, file.name, 43L, update.downloadUrl)
            records.markDownloaded(43L)
            records.removeInstalledApks(listOf(file)) { true }
            assertFalse(file.exists())
            assertNull(records.load())
        }
    }

    private suspend fun UpdatePromptEvents.currentPrompt(store: UpdateDownloadStore): UpdateDownloadRecord? =
        prompts(store.record, "0.3.4") { false }.first()

    private fun service(
        downloadController: UpdateDownloadController,
        updateStore: UpdateDownloadStore,
        updatePromptEvents: UpdatePromptEvents,
    ): UpdateCheckService =
        UpdateCheckService(
            currentVersionName = "0.3.4",
            releaseRepository = FakeReleaseRepository(update),
            downloadController = downloadController,
            updateStore = updateStore,
            updatePromptEvents = updatePromptEvents,
        )

    private fun updateStore(): StoreHandle {
        val scope = CoroutineScope(Dispatchers.IO + Job())
        val dataStore = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { tempFolder.newFile("update-downloads.preferences_pb") },
        )
        return StoreHandle(UpdateDownloadStore(dataStore), scope)
    }

    private class StoreHandle(
        val store: UpdateDownloadStore,
        private val scope: CoroutineScope,
    ) : AutoCloseable {
        override fun close() {
            scope.cancel()
        }
    }

    private class FakeReleaseRepository(
        private val update: AvailableUpdate,
    ) : ReleaseUpdateRepository {
        override val supportedAbis = listOf("arm64-v8a")

        override suspend fun latestRelease(): GitHubRelease =
            GitHubRelease(
                tagName = "v${update.versionName}",
                htmlUrl = update.releaseUrl,
                assets = listOf(
                    GitHubReleaseAsset(
                        name = update.assetName,
                        browserDownloadUrl = update.downloadUrl,
                        digest = update.sha256?.let { "sha256:$it" },
                    ),
                ),
            )
    }

    private class FakeUpdateDownloadController : UpdateDownloadController {
        var startedDownloads = 0
            private set

        override suspend fun statusFor(update: AvailableUpdate): UpdateDownloadStatus = UpdateDownloadStatus.None

        override suspend fun enqueue(update: AvailableUpdate): Long {
            startedDownloads += 1
            return 42L
        }
    }
}
