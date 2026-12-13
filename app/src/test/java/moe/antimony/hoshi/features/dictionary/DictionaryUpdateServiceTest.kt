package moe.antimony.hoshi.features.dictionary

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import moe.antimony.hoshi.dictionary.DictionaryIndex
import moe.antimony.hoshi.dictionary.DictionaryImportDataSource
import moe.antimony.hoshi.dictionary.DictionaryLookupQueryService
import moe.antimony.hoshi.dictionary.DictionaryNativeBridge
import moe.antimony.hoshi.dictionary.DictionaryRemoteDataSource
import moe.antimony.hoshi.dictionary.DictionaryRepository
import moe.antimony.hoshi.dictionary.DictionaryStorageDataSource
import moe.antimony.hoshi.dictionary.DictionaryType
import moe.antimony.hoshi.dictionary.DictionaryUpdateStage
import moe.antimony.hoshi.dictionary.NativeDictionaryImportResult
import moe.antimony.hoshi.features.anki.AnkiSettings
import moe.antimony.hoshi.features.anki.AnkiCardFormat
import moe.antimony.hoshi.features.anki.AnkiSettingsRepository
import moe.antimony.hoshi.features.anki.ProfileAnkiSettingsRepository
import moe.antimony.hoshi.profiles.ProfileRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DictionaryUpdateServiceTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun automaticUpdateForcesLowRamWhenSettingIsOff() = verifyLowRamPolicy(true, false)

    @Test
    fun automaticUpdateUsesLowRamWhenSettingIsOn() = verifyLowRamPolicy(true, true)

    @Test
    fun manualUpdatePreservesDisabledLowRamSetting() = verifyLowRamPolicy(false, false)

    @Test
    fun manualUpdatePreservesEnabledLowRamSetting() = verifyLowRamPolicy(false, true)

    private fun verifyLowRamPolicy(automatic: Boolean, lowRamSetting: Boolean) = runBlocking {
        settingsRepository().use { settingsHandle ->
            settingsHandle.repository.update { it.copy(lowRamDictionaryImport = lowRamSetting) }
            val filesDir = temporaryFolder.newFolder("low-ram-files")
            val storage = DictionaryStorageDataSource(filesDir, ProfileRepository(filesDir))
            val installed = updatableIndex("Dictionary", "old")
            val replacement = installed.copy(revision = "new")
            writeDictionary(storage.typeDirectory(DictionaryType.Term), installed.title, installed)
            storage.saveConfigFromStorage()
            val bridge = ImportingDictionaryNativeBridge()
            val coordinator = DictionaryMutationCoordinator()
            val service = DictionaryUpdateService(
                dictionaryRepository = DictionaryRepository(
                    storage, DictionaryImportDataSource(bridge),
                    DictionaryLookupQueryService(NoOpDictionaryNativeBridge),
                    FakeDictionaryRemoteDataSource(
                        indexes = mapOf(installed.indexUrl to replacement),
                        archives = mapOf(replacement.downloadUrl to dictionaryArchive(replacement)),
                    ),
                ),
                dictionarySettingsRepository = settingsHandle.repository,
                ankiSettingsRepository = InMemoryAnkiSettingsRepository(),
                ioDispatcher = Dispatchers.Unconfined,
                clock = FakeDictionaryUpdateClock(1_900_000_000_000L),
                mutationCoordinator = coordinator,
            )
            val summary = service.updateDictionaries(operation = if (automatic) DictionaryMutationOperation.AutoUpdate else DictionaryMutationOperation.ManualUpdate)
            assertEquals(1, summary.updatedCount)
            assertEquals(listOf(automatic || lowRamSetting), bridge.lowRamCalls)
            assertEquals(lowRamSetting, settingsHandle.repository.settings.first().lowRamDictionaryImport)
            assertEquals(DictionaryMutationState(completedChangeVersion = 1L), coordinator.state.value)
        }
    }

    @Test
    fun successfulUpdateRecordsLastUpdateAndMigratesDictionaryTitleReferences() = runBlocking {
        settingsRepository().use { settingsHandle ->
            val filesDir = temporaryFolder.newFolder("service-files")
            val storage = DictionaryStorageDataSource(filesDir, ProfileRepository(filesDir))
            val installed = updatableIndex("JMdict [2026-01-01]", "rev-2026")
            val remoteIndex = installed.copy(
                title = "JMdict [2099-01-01]",
                revision = "rev-2099",
                downloadUrl = "https://example.invalid/jmdict-2099.zip",
            )
            writeDictionary(storage.typeDirectory(DictionaryType.Term), installed.title, installed)
            storage.saveConfigFromStorage()
            settingsHandle.repository.update {
                it.copy(
                    collapsedDictionaries = setOf(installed.title, "Other"),
                    lowRamDictionaryImport = true,
                )
            }
            val ankiRepository = InMemoryAnkiSettingsRepository(
                AnkiSettings(
                    cardFormats = listOf(
                        AnkiCardFormat(
                            id = "format",
                            name = "Default",
                            fieldMappings = mapOf(
                                "MainDefinition" to "{single-glossary-${installed.title}}",
                                "BriefDefinition" to "{single-glossary-${installed.title}-brief}",
                                "CleanDefinition" to "{single-glossary-${installed.title}-no-dictionary}",
                                "Sentence" to "{sentence}",
                            ),
                        ),
                    ),
                ),
            )
            val coordinator = DictionaryMutationCoordinator()
            val service = DictionaryUpdateService(
                dictionaryRepository = DictionaryRepository(
                    storage,
                    DictionaryImportDataSource(ImportingDictionaryNativeBridge()),
                    DictionaryLookupQueryService(NoOpDictionaryNativeBridge),
                    FakeDictionaryRemoteDataSource(
                        indexes = mapOf(installed.indexUrl to remoteIndex),
                        archives = mapOf(remoteIndex.downloadUrl to dictionaryArchive(remoteIndex)),
                    ),
                ),
                dictionarySettingsRepository = settingsHandle.repository,
                ankiSettingsRepository = ankiRepository,
                ioDispatcher = Dispatchers.Unconfined,
                clock = FakeDictionaryUpdateClock(1_900_000_000_000L),
                mutationCoordinator = coordinator,
            )

            val summary = service.updateDictionaries()

            assertEquals(1, summary.successfulCount)
            assertEquals(1L, coordinator.state.value.completedChangeVersion)
            val savedSettings = settingsHandle.repository.settings.first()
            assertEquals(1_900_000_000_000L, savedSettings.lastDictionaryUpdateEpochMillis)
            assertEquals(setOf(remoteIndex.title, "Other"), savedSettings.collapsedDictionaries)
            assertEquals("{sentence}", ankiRepository.settings.first().cardFormats.single().fieldMappings["Sentence"])
            assertEquals(
                "{single-glossary-${remoteIndex.title}}",
                ankiRepository.settings.first().cardFormats.single().fieldMappings["MainDefinition"],
            )
            assertEquals(
                "{single-glossary-${remoteIndex.title}-brief}",
                ankiRepository.settings.first().cardFormats.single().fieldMappings["BriefDefinition"],
            )
            assertEquals(
                "{single-glossary-${remoteIndex.title}-no-dictionary}",
                ankiRepository.settings.first().cardFormats.single().fieldMappings["CleanDefinition"],
            )
        }
    }

    @Test
    fun cancellationDuringNextCheckStillMigratesCompletedRenames() = runBlocking {
        settingsRepository().use { handle ->
            val dir = temporaryFolder.newFolder("cancelled-batch")
            val storage = DictionaryStorageDataSource(dir, ProfileRepository(dir))
            val first = updatableIndex("Before", "old")
            val next = updatableIndex("Later", "later")
            val replacement = updatableIndex("After", "new")
            writeDictionary(storage.typeDirectory(DictionaryType.Term), first.title, first)
            writeDictionary(storage.typeDirectory(DictionaryType.Frequency), next.title, next)
            storage.saveConfigFromStorage()
            handle.repository.update { it.copy(collapsedDictionaries = setOf(first.title)) }
            val anki = InMemoryAnkiSettingsRepository(
                AnkiSettings(selectedGlossaryFallback = "{single-glossary-Before}"),
            )
            val service = DictionaryUpdateService(
                DictionaryRepository(
                    storage,
                    DictionaryImportDataSource(ImportingDictionaryNativeBridge()),
                    DictionaryLookupQueryService(NoOpDictionaryNativeBridge),
                    FakeDictionaryRemoteDataSource(
                        indexes = mapOf(first.indexUrl to replacement),
                        archives = mapOf(replacement.downloadUrl to dictionaryArchive(replacement)),
                    ),
                ),
                handle.repository, anki, Dispatchers.Unconfined, FakeDictionaryUpdateClock(98765),
                DictionaryMutationCoordinator(),
            )

            val failure = runCatching {
                service.updateDictionaries(onProgress = {
                    if (it.stage == DictionaryUpdateStage.Checking && it.title == next.title) {
                        throw CancellationException("cancel after first replacement")
                    }
                })
            }.exceptionOrNull()

            assertTrue(failure is CancellationException)
            val saved = handle.repository.settings.first()
            assertEquals(setOf("After"), saved.collapsedDictionaries)
            assertTrue(saved.lastDictionaryUpdateEpochMillis != 98765L)
            assertEquals("{single-glossary-After}", anki.settings.first().selectedGlossaryFallback)
        }
    }

    @Test
    fun successfulProfileUpdateMigratesDictionaryTitleReferencesForEveryProfile() = runBlocking {
        profileSettingsRepositories().use { settingsHandle ->
            val filesDir = settingsHandle.filesDir
            val profileRepository = settingsHandle.profileRepository
            val storage = DictionaryStorageDataSource(filesDir, profileRepository = profileRepository)
            val installed = updatableIndex("JMdict [2026-01-01]", "rev-2026")
            val remoteIndex = installed.copy(
                title = "JMdict [2099-01-01]",
                revision = "rev-2099",
                downloadUrl = "https://example.invalid/jmdict-2099.zip",
            )
            writeDictionary(storage.typeDirectory(DictionaryType.Term), installed.title, installed)
            storage.saveConfigFromStorage()
            settingsHandle.dictionaryRepository.update {
                it.copy(collapsedDictionaries = setOf(installed.title, "Japanese only"))
            }
            settingsHandle.ankiRepository.update {
                it.copy(
                    selectedGlossaryFallback = "{single-glossary-${installed.title}-brief}",
                    popupSelectionTextFallback = "{single-glossary-${installed.title}-no-dictionary}",
                    cardFormats = listOf(
                        AnkiCardFormat(
                            "one", "One",
                            fieldMappings = mapOf("MainDefinition" to "{single-glossary-${installed.title}}"),
                            tags = "tag {single-glossary-${installed.title}}",
                        ),
                    ),
                )
            }
            val englishProfile = profileRepository.createProfile("English", "en")
            profileRepository.activateGlobal(englishProfile.id)
            settingsHandle.dictionaryRepository.update {
                it.copy(collapsedDictionaries = setOf(installed.title, "English only"))
            }
            settingsHandle.ankiRepository.update {
                it.copy(
                    selectedGlossaryFallback = "{single-glossary-${installed.title}-brief}",
                    popupSelectionTextFallback = "{single-glossary-${installed.title}-no-dictionary}",
                    cardFormats = listOf(
                        AnkiCardFormat(
                            "one", "One",
                            fieldMappings = mapOf("BriefDefinition" to "{single-glossary-${installed.title}-brief}"),
                            tags = "tag {single-glossary-${installed.title}}",
                        ),
                    ),
                )
            }
            profileRepository.activateGlobal(ProfileRepository.DefaultProfileId)
            val service = DictionaryUpdateService(
                dictionaryRepository = DictionaryRepository(
                    storage,
                    DictionaryImportDataSource(ImportingDictionaryNativeBridge()),
                    DictionaryLookupQueryService(NoOpDictionaryNativeBridge),
                    FakeDictionaryRemoteDataSource(
                        indexes = mapOf(installed.indexUrl to remoteIndex),
                        archives = mapOf(remoteIndex.downloadUrl to dictionaryArchive(remoteIndex)),
                    ),
                ),
                dictionarySettingsRepository = settingsHandle.dictionaryRepository,
                ankiSettingsRepository = settingsHandle.ankiRepository,
                ioDispatcher = Dispatchers.Unconfined,
                clock = FakeDictionaryUpdateClock(1_900_000_000_000L),
                mutationCoordinator = DictionaryMutationCoordinator(),
            )

            service.updateDictionaries()

            assertEquals(
                setOf(remoteIndex.title, "Japanese only"),
                settingsHandle.dictionaryRepository.settings.first().collapsedDictionaries,
            )
            assertEquals(
                "{single-glossary-${remoteIndex.title}}",
                settingsHandle.ankiRepository.settings.first().cardFormats.single().fieldMappings["MainDefinition"],
            )
            with(settingsHandle.ankiRepository.settings.first()) {
                assertEquals("{single-glossary-${remoteIndex.title}-brief}", selectedGlossaryFallback)
                assertEquals("{single-glossary-${remoteIndex.title}-no-dictionary}", popupSelectionTextFallback)
                assertEquals("tag {single-glossary-${remoteIndex.title}}", cardFormats.single().tags)
            }
            profileRepository.activateGlobal(englishProfile.id)
            assertEquals(
                setOf(remoteIndex.title, "English only"),
                settingsHandle.dictionaryRepository.settings.first().collapsedDictionaries,
            )
            assertEquals(
                "{single-glossary-${remoteIndex.title}-brief}",
                settingsHandle.ankiRepository.settings.first().cardFormats.single().fieldMappings["BriefDefinition"],
            )
            with(settingsHandle.ankiRepository.settings.first()) {
                assertEquals("{single-glossary-${remoteIndex.title}-brief}", selectedGlossaryFallback)
                assertEquals("{single-glossary-${remoteIndex.title}-no-dictionary}", popupSelectionTextFallback)
                assertEquals("tag {single-glossary-${remoteIndex.title}}", cardFormats.single().tags)
            }
        }
    }

    @Test
    fun frequencyUpdateMigratesSelectedDictionaryForEveryProfile() = runBlocking {
        profileSettingsRepositories().use { settingsHandle ->
            val filesDir = settingsHandle.filesDir
            val profileRepository = settingsHandle.profileRepository
            val storage = DictionaryStorageDataSource(filesDir, profileRepository = profileRepository)
            val installed = updatableIndex("JMdict [2026-01-01]", "rev-2026")
            val remoteIndex = installed.copy(
                title = "JMdict [2099-01-01]",
                revision = "rev-2099",
                downloadUrl = "https://example.invalid/jmdict-2099.zip",
            )
            writeDictionary(storage.typeDirectory(DictionaryType.Frequency), installed.title, installed)
            writeDictionary(storage.typeDirectory(DictionaryType.Term), installed.title, installed.copy(isUpdatable = false))
            storage.saveConfigFromStorage()
            settingsHandle.dictionaryRepository.update {
                it.copy(collapsedDictionaries = setOf(installed.title, "Japanese only"), frequencySortDictionary = installed.title)
            }
            settingsHandle.ankiRepository.update {
                it.copy(cardFormats = listOf(AnkiCardFormat("one", "One", fieldMappings = mapOf("MainDefinition" to "{single-glossary-${installed.title}}"))))
            }
            val englishProfile = profileRepository.createProfile("English", "en")
            profileRepository.activateGlobal(englishProfile.id)
            settingsHandle.dictionaryRepository.update {
                it.copy(collapsedDictionaries = setOf(installed.title, "English only"), frequencySortDictionary = installed.title)
            }
            settingsHandle.ankiRepository.update {
                it.copy(cardFormats = listOf(AnkiCardFormat("one", "One", fieldMappings = mapOf("BriefDefinition" to "{single-glossary-${installed.title}-brief}"))))
            }
            profileRepository.activateGlobal(ProfileRepository.DefaultProfileId)
            val service = DictionaryUpdateService(
                dictionaryRepository = DictionaryRepository(
                    storage,
                    DictionaryImportDataSource(ImportingDictionaryNativeBridge()),
                    DictionaryLookupQueryService(NoOpDictionaryNativeBridge),
                    FakeDictionaryRemoteDataSource(
                        indexes = mapOf(installed.indexUrl to remoteIndex),
                        archives = mapOf(remoteIndex.downloadUrl to dictionaryArchive(remoteIndex)),
                    ),
                ),
                dictionarySettingsRepository = settingsHandle.dictionaryRepository,
                ankiSettingsRepository = settingsHandle.ankiRepository,
                ioDispatcher = Dispatchers.Unconfined,
                clock = FakeDictionaryUpdateClock(1_900_000_000_000L),
                mutationCoordinator = DictionaryMutationCoordinator(),
            )

            service.updateDictionaries()

            assertEquals(remoteIndex.title, settingsHandle.dictionaryRepository.settings.first().frequencySortDictionary)
            assertEquals(
                setOf(installed.title, "Japanese only"),
                settingsHandle.dictionaryRepository.settings.first().collapsedDictionaries,
            )
            assertEquals(
                "{single-glossary-${installed.title}}",
                settingsHandle.ankiRepository.settings.first().cardFormats.single().fieldMappings["MainDefinition"],
            )
            profileRepository.activateGlobal(englishProfile.id)
            assertEquals(remoteIndex.title, settingsHandle.dictionaryRepository.settings.first().frequencySortDictionary)
            assertEquals(
                setOf(installed.title, "English only"),
                settingsHandle.dictionaryRepository.settings.first().collapsedDictionaries,
            )
            assertEquals(
                "{single-glossary-${installed.title}-brief}",
                settingsHandle.ankiRepository.settings.first().cardFormats.single().fieldMappings["BriefDefinition"],
            )
        }
    }

    @Test
    fun failedUpdateDoesNotRecordLastUpdate() = runBlocking {
        settingsRepository().use { settingsHandle ->
            val filesDir = temporaryFolder.newFolder("service-failure-files")
            val storage = DictionaryStorageDataSource(filesDir, ProfileRepository(filesDir))
            val installed = updatableIndex("JMdict [2026-01-01]", "rev-2026")
            writeDictionary(storage.typeDirectory(DictionaryType.Term), installed.title, installed)
            storage.saveConfigFromStorage()
            val coordinator = DictionaryMutationCoordinator()
            val service = DictionaryUpdateService(
                dictionaryRepository = DictionaryRepository(
                    storage,
                    DictionaryImportDataSource(ImportingDictionaryNativeBridge()),
                    DictionaryLookupQueryService(NoOpDictionaryNativeBridge),
                    FakeDictionaryRemoteDataSource(
                        indexes = emptyMap(),
                        archives = emptyMap(),
                        failedIndexUrls = setOf(installed.indexUrl),
                    ),
                ),
                dictionarySettingsRepository = settingsHandle.repository,
                ankiSettingsRepository = InMemoryAnkiSettingsRepository(),
                ioDispatcher = Dispatchers.Unconfined,
                clock = FakeDictionaryUpdateClock(1_900_000_000_000L),
                mutationCoordinator = coordinator,
            )

            val summary = service.updateDictionaries()

            assertEquals(0, summary.successfulCount)
            assertEquals(0L, coordinator.state.value.completedChangeVersion)
            assertEquals(null, settingsHandle.repository.settings.first().lastDictionaryUpdateEpochMillis)
        }
    }

    @Test
    fun autoUpdatePublishesMutationStateAndProgress() = runBlocking {
        settingsRepository().use { settingsHandle ->
            val filesDir = temporaryFolder.newFolder("service-auto-files")
            val storage = DictionaryStorageDataSource(filesDir, ProfileRepository(filesDir))
            val installed = updatableIndex("JMdict [2026-01-01]", "rev-2026")
            val remoteIndex = installed.copy(
                title = "JMdict [2099-01-01]",
                revision = "rev-2099",
                downloadUrl = "https://example.invalid/jmdict-2099.zip",
            )
            writeDictionary(storage.typeDirectory(DictionaryType.Term), installed.title, installed)
            storage.saveConfigFromStorage()
            val coordinator = DictionaryMutationCoordinator()
            val service = DictionaryUpdateService(
                dictionaryRepository = DictionaryRepository(
                    storage,
                    DictionaryImportDataSource(ImportingDictionaryNativeBridge()),
                    DictionaryLookupQueryService(NoOpDictionaryNativeBridge),
                    FakeDictionaryRemoteDataSource(
                        indexes = mapOf(installed.indexUrl to remoteIndex),
                        archives = mapOf(remoteIndex.downloadUrl to dictionaryArchive(remoteIndex)),
                    ),
                ),
                dictionarySettingsRepository = settingsHandle.repository,
                ankiSettingsRepository = InMemoryAnkiSettingsRepository(),
                ioDispatcher = Dispatchers.Unconfined,
                clock = FakeDictionaryUpdateClock(1_900_000_000_000L),
                mutationCoordinator = coordinator,
            )
            val observedOperations = mutableListOf<DictionaryMutationOperation?>()
            val observedProgressTitles = mutableListOf<String?>()

            service.updateDictionaries(
                operation = DictionaryMutationOperation.AutoUpdate,
                onProgress = {
                observedOperations += coordinator.state.value.operation
                observedProgressTitles += coordinator.state.value.progress?.title
                },
            )

            assertTrue(observedOperations.all { it == DictionaryMutationOperation.AutoUpdate })
            assertTrue(observedProgressTitles.contains(installed.title))
            assertTrue(observedProgressTitles.contains(remoteIndex.title))
            assertEquals(DictionaryMutationState(completedChangeVersion = 1L), coordinator.state.value)
        }
    }

    @Test
    fun busyMutationSkipsUpdateWithoutTouchingRepository() = runBlocking {
        settingsRepository().use { settingsHandle ->
            val filesDir = temporaryFolder.newFolder("service-busy-files")
            val storage = DictionaryStorageDataSource(filesDir, ProfileRepository(filesDir))
            val installed = updatableIndex("JMdict [2026-01-01]", "rev-2026")
            writeDictionary(storage.typeDirectory(DictionaryType.Term), installed.title, installed)
            storage.saveConfigFromStorage()
            val remote = FakeDictionaryRemoteDataSource(
                indexes = mapOf(installed.indexUrl to installed),
                archives = emptyMap(),
            )
            val coordinator = DictionaryMutationCoordinator()
            val service = DictionaryUpdateService(
                dictionaryRepository = DictionaryRepository(
                    storage,
                    DictionaryImportDataSource(ImportingDictionaryNativeBridge()),
                    DictionaryLookupQueryService(NoOpDictionaryNativeBridge),
                    remote,
                ),
                dictionarySettingsRepository = settingsHandle.repository,
                ankiSettingsRepository = InMemoryAnkiSettingsRepository(),
                ioDispatcher = Dispatchers.Unconfined,
                clock = FakeDictionaryUpdateClock(1_900_000_000_000L),
                mutationCoordinator = coordinator,
            )
            val entered = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val running = async {
                coordinator.runExclusive(DictionaryMutationOperation.Import) {
                    entered.complete(Unit)
                    release.await()
                }
            }
            entered.await()

            val summary = service.updateDictionaries()

            release.complete(Unit)
            running.await()
            assertEquals(0, summary.checkedCount)
            assertEquals(0, remote.fetchCount)
            assertEquals(null, settingsHandle.repository.settings.first().lastDictionaryUpdateEpochMillis)
        }
    }

    @Test
    fun unchangedPartialSuccessRecordsLastUpdateWithoutCompletedChangeVersion() = runBlocking {
        settingsRepository().use { settingsHandle ->
            val filesDir = temporaryFolder.newFolder("service-partial-files")
            val storage = DictionaryStorageDataSource(filesDir, ProfileRepository(filesDir))
            val unchanged = updatableIndex("JMdict [2026-01-01]", "rev-2026")
            val failing = updatableIndex("Jiten [2026-01-01]", "rev-failing")
            writeDictionary(storage.typeDirectory(DictionaryType.Term), unchanged.title, unchanged)
            writeDictionary(storage.typeDirectory(DictionaryType.Frequency), failing.title, failing)
            storage.saveConfigFromStorage()
            val coordinator = DictionaryMutationCoordinator()
            val service = DictionaryUpdateService(
                dictionaryRepository = DictionaryRepository(
                    storage,
                    DictionaryImportDataSource(ImportingDictionaryNativeBridge()),
                    DictionaryLookupQueryService(NoOpDictionaryNativeBridge),
                    FakeDictionaryRemoteDataSource(
                        indexes = mapOf(unchanged.indexUrl to unchanged),
                        archives = emptyMap(),
                        failedIndexUrls = setOf(failing.indexUrl),
                    ),
                ),
                dictionarySettingsRepository = settingsHandle.repository,
                ankiSettingsRepository = InMemoryAnkiSettingsRepository(),
                ioDispatcher = Dispatchers.Unconfined,
                clock = FakeDictionaryUpdateClock(1_900_000_000_000L),
                mutationCoordinator = coordinator,
            )

            val summary = service.updateDictionaries()

            assertEquals(1, summary.successfulCount)
            assertEquals(0, summary.updatedCount)
            assertEquals(1, summary.failures.size)
            assertEquals(1_900_000_000_000L, settingsHandle.repository.settings.first().lastDictionaryUpdateEpochMillis)
            assertEquals(0L, coordinator.state.value.completedChangeVersion)
        }
    }

    private fun profileSettingsRepositories(): ProfileSettingsHandle {
        val scope = CoroutineScope(Dispatchers.IO + Job())
        val filesDir = temporaryFolder.newFolder("profile-service-files")
        val profileRepository = ProfileRepository(filesDir)
        val dictionaryDataStore = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { temporaryFolder.newFile("profile-dictionary-update-service.preferences_pb") },
        )
        return ProfileSettingsHandle(
            filesDir = filesDir,
            profileRepository = profileRepository,
            dictionaryRepository = DictionarySettingsRepository(
                dataStore = dictionaryDataStore,
                profileRepository = profileRepository,
                ioDispatcher = Dispatchers.Unconfined,
            ),
            ankiRepository = ProfileAnkiSettingsRepository(
                profileRepository = profileRepository,
                ioDispatcher = Dispatchers.Unconfined,
            ),
            scope = scope,
        )
    }

    private class ProfileSettingsHandle(
        val filesDir: File,
        val profileRepository: ProfileRepository,
        val dictionaryRepository: DictionarySettingsRepository,
        val ankiRepository: ProfileAnkiSettingsRepository,
        private val scope: CoroutineScope,
    ) : AutoCloseable {
        override fun close() {
            scope.cancel()
        }
    }

    private fun settingsRepository(): SettingsHandle {
        val scope = CoroutineScope(Dispatchers.IO + Job())
        val dataStore = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { temporaryFolder.newFile("dictionary-update-service.preferences_pb") },
        )
        val profiles = ProfileRepository(temporaryFolder.newFolder())
        return SettingsHandle(DictionarySettingsRepository(dataStore, profiles), scope)
    }

    private class SettingsHandle(
        val repository: DictionarySettingsRepository,
        private val scope: CoroutineScope,
    ) : AutoCloseable {
        override fun close() {
            scope.cancel()
        }
    }

    private fun updatableIndex(title: String, revision: String): DictionaryIndex =
        DictionaryIndex(
            title = title,
            format = 3,
            revision = revision,
            isUpdatable = true,
            indexUrl = "https://example.invalid/$revision.json",
            downloadUrl = "https://example.invalid/$revision.zip",
        )

    private fun writeDictionary(typeDirectory: File, fileName: String, index: DictionaryIndex) {
        val dictionaryDir = typeDirectory.resolve(fileName)
        dictionaryDir.mkdirs()
        dictionaryDir.resolve("index.json").writeText(
            kotlinx.serialization.json.Json.encodeToString(DictionaryIndex.serializer(), index),
        )
    }

    private fun dictionaryArchive(index: DictionaryIndex): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry("index.json"))
            zip.write(kotlinx.serialization.json.Json.encodeToString(DictionaryIndex.serializer(), index).toByteArray())
            zip.closeEntry()
        }
        return output.toByteArray()
    }

    private class FakeDictionaryRemoteDataSource(
        private val indexes: Map<String, DictionaryIndex>,
        private val archives: Map<String, ByteArray>,
        private val failedIndexUrls: Set<String> = emptySet(),
    ) : DictionaryRemoteDataSource {
        var fetchCount = 0
            private set

        override fun fetchIndex(url: String): DictionaryIndex {
            fetchCount += 1
            if (url in failedIndexUrls) error("fetch failed")
            return indexes.getValue(url)
        }

        override fun downloadArchive(url: String): InputStream =
            ByteArrayInputStream(archives.getValue(url))
    }

    private class ImportingDictionaryNativeBridge : DictionaryNativeBridge {
        val lowRamCalls = mutableListOf<Boolean>()
        override fun importDictionary(zipPath: String, outputDir: String, lowRam: Boolean): NativeDictionaryImportResult {
            lowRamCalls += lowRam
            val index = ZipFile(File(zipPath)).use { zip ->
                zip.getInputStream(zip.getEntry("index.json")).use { input ->
                    kotlinx.serialization.json.Json.decodeFromString<DictionaryIndex>(input.readBytes().decodeToString())
                }
            }
            File(outputDir, "${index.title}/index.json").also { file ->
                file.parentFile!!.mkdirs()
                file.writeText(kotlinx.serialization.json.Json.encodeToString(DictionaryIndex.serializer(), index))
            }
            return NativeDictionaryImportResult(
                success = true,
                title = index.title,
                termCount = 1,
                metaCount = 0,
                freqCount = 0,
                pitchCount = 0,
                mediaCount = 0,
            )
        }

        override fun rebuildQuery(session: Long, termPaths: Array<String>, freqPaths: Array<String>, pitchPaths: Array<String>, kanjiPaths: Array<String>) = Unit
    }

    private object NoOpDictionaryNativeBridge : DictionaryNativeBridge {
        override fun importDictionary(zipPath: String, outputDir: String, lowRam: Boolean): NativeDictionaryImportResult =
            error("No imports expected.")

        override fun rebuildQuery(session: Long, termPaths: Array<String>, freqPaths: Array<String>, pitchPaths: Array<String>, kanjiPaths: Array<String>) = Unit
    }

    private class FakeDictionaryUpdateClock(private val now: Long) : DictionaryUpdateClock {
        override fun currentTimeMillis(): Long = now
    }

    private class InMemoryAnkiSettingsRepository(
        initialSettings: AnkiSettings = AnkiSettings(),
    ) : AnkiSettingsRepository {
        override val settings = MutableStateFlow(initialSettings)

        override suspend fun update(transform: (AnkiSettings) -> AnkiSettings) {
            settings.value = transform(settings.value)
        }
    }
}
