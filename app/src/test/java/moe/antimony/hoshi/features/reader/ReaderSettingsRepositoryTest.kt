package moe.antimony.hoshi.features.reader

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.channels.Channel
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.CoroutineContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import moe.antimony.hoshi.profiles.ProfileRepository
import moe.antimony.hoshi.testing.CountingCoroutineDispatcher
import moe.antimony.hoshi.features.display.AppDisplaySettings
import moe.antimony.hoshi.features.display.DisplayPalettePreset
import moe.antimony.hoshi.features.display.DisplayPaletteSlot
import moe.antimony.hoshi.features.display.DisplayPaletteSelection

class ReaderSettingsRepositoryTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test fun progressScrubberDefaultsOnAndCanBeDisabledPerProfile() = runBlocking {
        val profiles = ProfileRepository(tempFolder.newFolder("scrubber-profiles"))
        val defaultId = profiles.state.value.defaultProfileId
        val other = profiles.createProfile("Other", "en")
        for (id in listOf(defaultId, other.id)) {
            profiles.readerSettingsFile(id).apply {
                parentFile!!.mkdirs()
                writeText("""{"showProgress":true,"showProgressTop":false}""")
            }
        }
        profiles.activateGlobal(defaultId)
        repository(profileRepository = profiles).use { handle ->
            assertTrue(handle.settings.first().showProgressScrubber)
            handle.update { it.copy(showProgressScrubber = false) }
            profiles.activateGlobal(other.id)
            assertTrue(handle.settings.first().showProgressScrubber)
        }
        profiles.activateGlobal(defaultId)
        repository(profileRepository = profiles, fileName = "scrubber-reopened.preferences_pb").use { handle ->
            val settings = handle.settings.first()
            assertFalse(settings.showProgressScrubber)
            assertTrue(settings.showProgress)
            assertFalse(settings.showProgressTop)
        }
    }

    @Test fun countPreferenceMigratesOnceAndProfilePagesWinOverLegacyVisibility() = runBlocking {
        repository().use { handle ->
            handle.editPreferences {
                this[booleanPreferencesKey("readerSettingsMigratedFromSharedPreferences")] = true
                this[booleanPreferencesKey("readerShowCharacters")] = false
            }
            assertEquals(ReaderProgressCount.Off, handle.settings.first().progressCount)
            assertEquals("Off", handle.preferences()[stringPreferencesKey("readerProgressCount")])
            assertNull(handle.preferences()[booleanPreferencesKey("readerShowCharacters")])
            handle.repository.update { it.copy(progressCount = ReaderProgressCount.Pages) }
            assertEquals(ReaderProgressCount.Pages, handle.settings.first().progressCount)
        }
        val profiles = ProfileRepository(tempFolder.newFolder("count-profile"))
        val file = profiles.readerSettingsFile().apply { parentFile!!.mkdirs() }
        file.writeText("""{"progressCount":"Pages","showCharacters":false}""")
        repository(profileRepository = profiles, fileName = "count-profile.preferences_pb").use { handle ->
            assertEquals(ReaderProgressCount.Pages, handle.settings.first().progressCount)
            val saved = kotlinx.serialization.json.Json.parseToJsonElement(file.readText()).toString()
            assertFalse(saved.contains("showCharacters"))
        }
    }

    @Test fun statisticsReadsGlobalResetTimeWithoutLoadingDisplayOrProfile() = runBlocking {
        val root = tempFolder.newFolder("statistics-global")
        val profiles = ProfileRepository(root)
        val legacy = FakeLegacyReaderSettingsSource(ReaderSettings(statisticsResetMinutes = 105))
        repository(legacySource = legacy, profileRepository = profiles,
            displaySettings = flow { error("statistics must not load display settings") }).use { handle ->
            val statistics = moe.antimony.hoshi.epub.BookStatisticsStore(
                root, Dispatchers.IO, handle.repository, moe.antimony.hoshi.epub.BookStorageLock(),
            )
            assertFalse(statistics.hasLiveSessions("unread"))
            assertEquals(105, statistics.resetMinutes())
            handle.editPreferences { this[intPreferencesKey("statisticsResetMinutes")] = 135 }
            assertEquals(135, statistics.resetMinutes())
            assertFalse(profiles.readerSettingsFile().exists())
        }
    }

    @Test
    fun displayMigrationFinishesBeforeCreatingProfileAppearanceFile() = runBlocking {
        val profiles = ProfileRepository(tempFolder.newFolder("migration-order"))
        val displayReady = CompletableDeferred<Unit>()
        val displayStarted = CompletableDeferred<Unit>()
        val display = flow {
            displayStarted.complete(Unit)
            displayReady.await()
            emit(AppDisplaySettings())
        }
        repository(profileRepository = profiles, displaySettings = display).use { repository ->
            val first = async { repository.settings.first() }
            displayStarted.await()
            delay(150)
            val prematurelyCreated = profiles.readerSettingsFile().exists()
            displayReady.complete(Unit)
            first.await()
            assertFalse(prematurelyCreated)
            assertTrue(profiles.readerSettingsFile().exists())
        }
    }

    @Test
    fun productionStyleRepositoryCombinesGlobalDisplaySettingsIntoEveryEmission() = runBlocking {
        val display = MutableStateFlow(
            AppDisplaySettings(
                autoSwitch = false,
                manualPaletteSlot = DisplayPaletteSlot.Dark,
                darkPalette = DisplayPaletteSelection(DisplayPalettePreset.DarkSepia),
            ),
        )
        repository(displaySettings = display).use { repository ->
            assertEquals(DisplayPalettePreset.DarkSepia, moe.antimony.hoshi.features.display.resolveDisplaySettings(repository.settings.first().displaySettings!!, false).palette)

            display.value = display.value.copy(
                manualPaletteSlot = DisplayPaletteSlot.Light,
            )

            assertEquals(DisplayPalettePreset.Light, moe.antimony.hoshi.features.display.resolveDisplaySettings(repository.settings.first().displaySettings!!, false).palette)
        }
    }

    @Test
    fun profileUpdateDoesNotWriteGlobalDisplayProjectionIntoLegacyProfileColors() = runBlocking {
        val profileRepository = ProfileRepository(tempFolder.newFolder("projection-profiles"))
        val profileFile = profileRepository.readerSettingsFile()
        profileFile.parentFile?.mkdirs()
        profileFile.writeText(
            """{"theme":"Custom","customBackgroundColor":4279312947,"customTextColor":4282668390,"customInfoColor":4286023833,"fontSize":22}""",
        )
        val display = MutableStateFlow(
            AppDisplaySettings(
                autoSwitch = false,
                lightPalette = DisplayPaletteSelection(
                    preset = DisplayPalettePreset.Custom,
                    customBackgroundColor = 0xFFABCDEF,
                    customTextColor = 0xFF123456,
                    customInfoColor = 0xFF654321,
                ),
            ),
        )
        repository(
            profileRepository = profileRepository,
            displaySettings = display,
            fileName = "projection-reader.preferences_pb",
        ).use { repository ->
            val runtime = repository.settings.first()
            assertEquals(0xFFABCDEFL, runtime.customBackgroundColor)

            repository.update { it.copy(fontSize = 27) }
        }

        repository(
            profileRepository = profileRepository,
            fileName = "projection-reopen.preferences_pb",
        ).use { repository ->
            val storedProfile = repository.settings.first()
            assertEquals(27, storedProfile.fontSize)
            assertEquals(0xFF112233L, storedProfile.customBackgroundColor)
            assertEquals(0xFF445566L, storedProfile.customTextColor)
            assertEquals(0xFF778899L, storedProfile.customInfoColor)
        }
    }

    @Test
    fun statisticsSyncDefaultsOnWithoutStartingTrackingOrChangingDisplayPreferences() = runBlocking {
        repository().use { repository ->
            val settings = repository.settings.first()
            assertTrue(settings.statisticsSyncEnabled)
            assertFalse(settings.statisticsAutostartOnBookOpen)
            assertFalse(settings.statisticsAutostartOnPageTurn)
            assertFalse(settings.showStatisticsToggle)
            assertFalse(settings.showReadingSpeed)
            assertFalse(settings.showReadingTime)
        }
    }

    @Test
    fun obsoleteDisabledStatisticsPreferencesDoNotChangeOtherPreferences() = runBlocking {
        repository().use { repository ->
            repository.editPreferences {
                this[booleanPreferencesKey("readerSettingsMigratedFromSharedPreferences")] = true
                this[booleanPreferencesKey("enableStatistics")] = false
                this[booleanPreferencesKey("showStatisticsTab")] = false
                this[booleanPreferencesKey("statisticsEnableSync")] = false
                this[booleanPreferencesKey("readerShowReadingSpeed")] = true
            }
            val before = repository.settings.first()
            assertFalse(before.statisticsSyncEnabled)
            assertTrue(before.showReadingSpeed)
            assertFalse(before.showReadingTime)
            repository.update { it.copy(statisticsResetMinutes = 270) }
            val after = repository.settings.first()
            assertEquals(270, after.statisticsResetMinutes)
            assertFalse(after.statisticsSyncEnabled)
            assertTrue(after.showReadingSpeed)
            assertFalse(after.showReadingTime)
        }
    }

    @Test
    fun storedStatisticsSyncOptOutSurvivesUnrelatedSettingsUpdates() = runBlocking {
        repository().use { repository ->
            repository.update { it.copy(statisticsSyncEnabled = false) }
            repository.update { it.copy(fontSize = 28) }
            assertFalse(repository.settings.first().statisticsSyncEnabled)
        }
    }

    @Test
    fun profileAppearanceReadsAndWritesUseInjectedIoDispatcher() = runBlocking {
        CountingCoroutineDispatcher().use { ioDispatcher ->
            val profileRepository = ProfileRepository(
                filesDir = tempFolder.newFolder("files"),
                ioDispatcher = ioDispatcher,
            )
            repository(
                profileRepository = profileRepository,
                ioDispatcher = ioDispatcher,
            ).use { repository ->
                val beforeProfileAccess = ioDispatcher.dispatchCount

                repository.update { it.copy(fontSize = 28) }
                assertEquals(28, repository.settings.first().fontSize)

                assertTrue(ioDispatcher.dispatchCount >= beforeProfileAccess + 2)
            }
        }
    }

    @Test
    fun profileUpdateKeepsItsTargetWhenTheProfileChangesAfterTransform() = runBlocking {
        val profiles = ProfileRepository(tempFolder.newFolder("profile-save-boundary"))
        val firstId = profiles.currentEffectiveProfileId
        val second = profiles.createProfile("English", "en")
        profiles.readerSettingsFile(firstId).apply { parentFile?.mkdirs() }.writeText("""{"fontSize":30,"furiganaMode":"Hidden"}""")
        profiles.readerSettingsFile(second.id).apply { parentFile?.mkdirs() }.writeText("""{"fontSize":18,"furiganaMode":"Off"}""")
        val io = PausingReaderIoDispatcher()
        repository(profileRepository = profiles, ioDispatcher = io).use { repository ->
            val update = async {
                repository.update { current ->
                    io.pauseNextDispatch()
                    current.copy(fontSize = 32)
                }
            }
            val resumeSave = io.awaitPausedDispatch()
            try {
                profiles.activateGlobal(second.id)
            } finally {
                resumeSave.run()
            }
            update.await()

            val untouchedSecond = repository.settings.first()
            assertEquals(18, untouchedSecond.fontSize)
            assertEquals(FuriganaMode.Off, untouchedSecond.furiganaMode)
            profiles.activateGlobal(firstId)
            val updatedFirst = repository.settings.first()
            assertEquals(32, updatedFirst.fontSize)
            assertEquals(FuriganaMode.Hidden, updatedFirst.furiganaMode)
        }
    }

    @Test
    fun profileUpdateCapturesItsTargetBeforeTheFirstReadDispatch() = runBlocking {
        val profiles = ProfileRepository(tempFolder.newFolder("profile-read-boundary"))
        val firstId = profiles.currentEffectiveProfileId
        val second = profiles.createProfile("English", "en")
        profiles.readerSettingsFile(firstId).apply { parentFile?.mkdirs() }.writeText("""{"fontSize":30}""")
        profiles.readerSettingsFile(second.id).apply { parentFile?.mkdirs() }.writeText("""{"fontSize":18}""")
        val io = PausingReaderIoDispatcher()
        repository(profileRepository = profiles, ioDispatcher = io).use { repository ->
            io.pauseNextDispatch()
            var transformedSize: Int? = null
            val update = async {
                repository.update { current ->
                    transformedSize = current.fontSize
                    current.copy(fontSize = current.fontSize + 2)
                }
            }
            val resumeRead = io.awaitPausedDispatch()
            try {
                profiles.activateGlobal(second.id)
            } finally {
                resumeRead.run()
            }
            update.await()

            assertEquals(30, transformedSize)
            assertEquals(18, repository.settings.first().fontSize)
            profiles.activateGlobal(firstId)
            assertEquals(32, repository.settings.first().fontSize)
        }
    }

    @Test
    fun missingProfileAppearanceMigrationKeepsTheProfileCapturedBeforeReadIo() = runBlocking {
        val profiles = ProfileRepository(tempFolder.newFolder("profile-migration-boundary"))
        val firstId = profiles.currentEffectiveProfileId
        val second = profiles.createProfile("English", "en")
        profiles.readerSettingsFile(second.id).apply { parentFile?.mkdirs() }.writeText("""{"fontSize":18}""")
        val io = PausingReaderIoDispatcher()
        repository(profileRepository = profiles, ioDispatcher = io).use { repository ->
            io.pauseNextDispatch()
            val reading = async { repository.settings.first() }
            val resumeRead = io.awaitPausedDispatch()
            try {
                profiles.activateGlobal(second.id)
            } finally {
                resumeRead.run()
            }

            assertEquals(22, reading.await().fontSize)
            assertTrue(profiles.readerSettingsFile(firstId).isFile)
            assertEquals(18, repository.settings.first().fontSize)
        }
    }

    @Test
    fun emitsDefaultSettingsWhenThereIsNoLegacyStore() = runBlocking {
        repository().use { repository ->
            val settings = repository.settings.first()

            assertEquals(ReaderTheme.System, settings.theme)
            assertFalse(settings.eInkMode)
            assertFalse(settings.systemLightSepia)
            assertFalse(settings.sepiaInvertInDark)
            assertEquals(ReaderInterfaceTheme.System, settings.uiTheme)
            assertEquals(0xFFFFFFFFL, settings.customBackgroundColor)
            assertEquals(0xFF000000L, settings.customTextColor)
            assertEquals(0xFF999999L, settings.customInfoColor)
            assertTrue(settings.verticalWriting)
            assertEquals(ReaderFontManager.defaultMinchoFont, settings.selectedFont)
            assertEquals(null, settings.selectedFontFamilyId)
            assertEquals(null, settings.selectedFontVariantId)
            assertTrue(settings.fontVariantSelections.isEmpty())
            assertEquals(22, settings.fontSize)
            assertEquals(FuriganaMode.Off, settings.furiganaMode)
            assertEquals(ReaderViewMode.Paginated, settings.viewMode)
            assertFalse(settings.continuousMode)
            assertEquals(35, settings.textSpeed)
            assertEquals(0, settings.maxSentencesPerPage)
            assertFalse(settings.splitDialogue)
            assertFalse(settings.paragraphClickAdvance)
            assertFalse(settings.textAnimation)
            assertFalse(settings.blurImages)
            assertFalse(settings.statisticsAutostartOnBookOpen)
            assertFalse(settings.statisticsAutostartOnPageTurn)
            assertEquals(0, settings.statisticsResetMinutes)
            assertFalse(settings.showStatisticsToggle)
            assertFalse(settings.showReadingSpeed)
            assertFalse(settings.showReadingTime)
            assertEquals(72, settings.pageSwipeThresholdPx)
            assertEquals(5, settings.horizontalPadding)
            assertEquals(0, settings.verticalPadding)
            assertEquals(30, settings.topSafeAreaDp)
            assertEquals(18, settings.bottomSafeAreaDp)
            assertFalse(settings.avoidPageBreak)
            assertFalse(settings.justifyText)
            assertFalse(settings.layoutAdvanced)
            assertEquals(1.65, settings.lineHeight, 0.000001)
            assertEquals(0.0, settings.characterSpacing, 0.0)
            assertEquals(0.0, settings.paragraphSpacing, 0.0)
            assertTrue(settings.showTitle)
            assertTrue(settings.showProgress)
            assertFalse(settings.showChapterProgress)
            assertEquals(ReaderProgressCount.Characters, settings.progressCount)
            assertTrue(settings.showPercentage)
            assertTrue(settings.alwaysShowProgress)
            assertTrue(settings.showProgressTop)
            assertTrue(settings.showReaderBackButton)
            assertEquals(500, settings.popupWidth)
            assertEquals(500, settings.popupHeight)
            assertEquals(1.0, settings.popupScale, 0.000001)
            assertFalse(settings.popupActionBar)
            assertFalse(settings.popupFullWidth)
            assertTrue(settings.popupSwipeToDismiss)
            assertEquals(30, settings.popupSwipeThreshold)
            assertFalse(settings.volumeKeysTurnPages)
            assertFalse(settings.volumeKeysNavigatePopupTerms)
            assertFalse(settings.volumeKeysSeekSasayaki)
            assertFalse(settings.reverseVolumeKeyDirection)
            assertFalse(settings.keepScreenOnWhileReading)
            assertFalse(settings.lockCurrentOrientation)
            assertFalse(settings.openLastReadBookOnLaunch)
            assertFalse(settings.exitReaderOnFirstBack)
        }
    }

    @Test
    fun legacyDataStoreAutostartModesMigrateWithoutChangingBehavior() = runBlocking {
        val cases = listOf(
            null to (false to false),
            "Off" to (false to false),
            "On" to (true to false),
            "Page Turn" to (false to true),
            "Unexpected" to (false to false),
        )

        cases.forEachIndexed { index, (rawValue, expected) ->
            repository(fileName = "reader-settings-$index.preferences_pb").use { repository ->
                repository.editPreferences {
                    this[booleanPreferencesKey("readerSettingsMigratedFromSharedPreferences")] = true
                    rawValue?.let { this[stringPreferencesKey("statisticsAutostartMode")] = it }
                }

                val migrated = repository.settings.first()
                val stored = repository.preferences()

                assertEquals(expected.first, migrated.statisticsAutostartOnBookOpen)
                assertEquals(expected.second, migrated.statisticsAutostartOnPageTurn)
                assertEquals(expected.first, stored[booleanPreferencesKey("statisticsAutostartOnBookOpen")])
                assertEquals(expected.second, stored[booleanPreferencesKey("statisticsAutostartOnPageTurn")])
                assertNull(stored[stringPreferencesKey("statisticsAutostartMode")])
            }
        }
    }

    @Test
    fun existingAutostartTriggerWinsWhileMissingTriggerMigratesFromLegacyMode() = runBlocking {
        repository().use { repository ->
            repository.editPreferences {
                this[booleanPreferencesKey("readerSettingsMigratedFromSharedPreferences")] = true
                this[stringPreferencesKey("statisticsAutostartMode")] = "Page Turn"
                this[booleanPreferencesKey("statisticsAutostartOnBookOpen")] = true
            }

            val migrated = repository.settings.first()
            val stored = repository.preferences()

            assertTrue(migrated.statisticsAutostartOnBookOpen)
            assertTrue(migrated.statisticsAutostartOnPageTurn)
            assertEquals(true, stored[booleanPreferencesKey("statisticsAutostartOnBookOpen")])
            assertEquals(true, stored[booleanPreferencesKey("statisticsAutostartOnPageTurn")])
            assertNull(stored[stringPreferencesKey("statisticsAutostartMode")])
        }
    }

    @Test
    fun persistsEveryStatisticsAutostartTriggerCombination() = runBlocking {
        repository().use { repository ->
            val combinations = listOf(
                false to false,
                true to false,
                false to true,
                true to true,
            )

            combinations.forEach { (onBookOpen, onPageTurn) ->
                repository.update {
                    it.copy(
                        statisticsAutostartOnBookOpen = onBookOpen,
                        statisticsAutostartOnPageTurn = onPageTurn,
                    )
                }

                val saved = repository.settings.first()
                assertEquals(onBookOpen, saved.statisticsAutostartOnBookOpen)
                assertEquals(onPageTurn, saved.statisticsAutostartOnPageTurn)
            }
        }
    }

    @Test
    fun migratesLegacySharedPreferencesSettingsOnceAndKeepsLoadNormalization() = runBlocking {
        val legacy = FakeLegacyReaderSettingsSource(
            ReaderSettings(
                theme = ReaderTheme.Dark,
                eInkMode = true,
                uiTheme = ReaderInterfaceTheme.Dark,
                customBackgroundColor = 0xFF112233,
                customTextColor = 0xFF445566,
                customInfoColor = 0xFF778899,
                selectedFont = ReaderFontManager.defaultMinchoFont,
                fontSize = 29,
                viewMode = ReaderViewMode.Continuous,
                pageSwipeThresholdPx = 500,
                topSafeAreaDp = 100,
                bottomSafeAreaDp = 100,
                lineHeight = 1.9,
                paragraphSpacing = 2.2,
                popupSwipeThreshold = 120,
                volumeKeysTurnPages = true,
                volumeKeysNavigatePopupTerms = true,
                volumeKeysSeekSasayaki = true,
                keepScreenOnWhileReading = true,
                lockCurrentOrientation = true,
                openLastReadBookOnLaunch = true,
                exitReaderOnFirstBack = true,
            ),
        )

        repository(legacy).use { repository ->
            val migrated = repository.settings.first()

            assertEquals(ReaderTheme.Dark, migrated.theme)
            assertTrue(migrated.eInkMode)
            assertEquals(ReaderInterfaceTheme.Dark, migrated.uiTheme)
            assertEquals(0xFF112233, migrated.customBackgroundColor)
            assertEquals(0xFF445566, migrated.customTextColor)
            assertEquals(0xFF778899, migrated.customInfoColor)
            assertEquals(ReaderFontManager.defaultMinchoFont, migrated.selectedFont)
            assertEquals(29, migrated.fontSize)
            assertEquals(ReaderViewMode.Continuous, migrated.viewMode)
            assertTrue(migrated.continuousMode)
            assertEquals(360, migrated.pageSwipeThresholdPx)
            assertEquals(72, migrated.topSafeAreaDp)
            assertEquals(72, migrated.bottomSafeAreaDp)
            assertEquals(1.9, migrated.lineHeight, 0.000001)
            assertEquals(2.2, migrated.paragraphSpacing, 0.000001)
            assertEquals(60, migrated.popupSwipeThreshold)
            assertTrue(migrated.volumeKeysTurnPages)
            assertTrue(migrated.volumeKeysNavigatePopupTerms)
            assertTrue(migrated.volumeKeysSeekSasayaki)
            assertTrue(migrated.keepScreenOnWhileReading)
            assertTrue(migrated.lockCurrentOrientation)
            assertTrue(migrated.openLastReadBookOnLaunch)
            assertTrue(migrated.exitReaderOnFirstBack)

            repository.update { it.copy(fontSize = 31) }
            assertEquals(31, repository.settings.first().fontSize)
            assertEquals(1, legacy.loadCount)
        }
    }

    @Test
    fun updatePersistsSettingsAndPreservesReaderStoreTypes() = runBlocking {
        repository().use { repository ->
            repository.update { current ->
                current.copy(
                    theme = ReaderTheme.Sepia,
                    uiTheme = ReaderInterfaceTheme.Dark,
                    systemLightSepia = true,
                    sepiaInvertInDark = true,
                    customBackgroundColor = 0xFF102030,
                    customTextColor = 0xFF405060,
                    customInfoColor = 0xFF708090,
                    verticalWriting = false,
                    selectedFont = ReaderFontManager.defaultGothicFont,
                    selectedFontFamilyId = ReaderFontManager.systemGothicFamilyId,
                    selectedFontVariantId = "wght-600-normal",
                    fontVariantSelections = mapOf(
                        ReaderFontManager.systemGothicFamilyId to "wght-600-normal",
                        "recommended:kleeone" to "wght-400-normal",
                    ),
                    fontSize = 24,
                    furiganaMode = FuriganaMode.Hidden,
                    paragraphMode = true,
                    textSpeed = 80,
                    maxSentencesPerPage = 3,
                    splitDialogue = true,
                    paragraphClickAdvance = false,
                    textAnimation = true,
                    blurImages = true,
                    statisticsAutostartOnBookOpen = true,
                    statisticsAutostartOnPageTurn = true,
                    showStatisticsToggle = true,
                    showReadingSpeed = true,
                    showReadingTime = true,
                    pageSwipeThresholdPx = 108,
                    horizontalPadding = 12,
                    verticalPadding = 6,
                    topSafeAreaDp = 40,
                    bottomSafeAreaDp = 40,
                    avoidPageBreak = true,
                    justifyText = true,
                    layoutAdvanced = true,
                    lineHeight = 1.8,
                    characterSpacing = 0.03,
                    paragraphSpacing = 1.7,
                    showTitle = false,
                    showProgress = false,
                    showChapterProgress = true,
                    progressCount = ReaderProgressCount.Off,
                    showPercentage = false,
                    alwaysShowProgress = false,
                    showProgressTop = false,
                    showReaderBackButton = false,
                    popupWidth = 420,
                    popupHeight = 300,
                    popupScale = 1.25,
                    popupActionBar = true,
                    popupFullWidth = true,
                    popupSwipeToDismiss = false,
                    popupSwipeThreshold = 35,
                    volumeKeysTurnPages = true,
                    volumeKeysNavigatePopupTerms = true,
                    volumeKeysSeekSasayaki = true,
                    reverseVolumeKeyDirection = true,
                    keepScreenOnWhileReading = true,
                    lockCurrentOrientation = true,
                    openLastReadBookOnLaunch = true,
                )
            }

            val saved = repository.settings.first()

            assertEquals(ReaderTheme.Sepia, saved.theme)
            assertEquals(ReaderInterfaceTheme.Dark, saved.uiTheme)
            assertTrue(saved.systemLightSepia)
            assertTrue(saved.sepiaInvertInDark)
            assertEquals(0xFF102030, saved.customBackgroundColor)
            assertEquals(0xFF405060, saved.customTextColor)
            assertEquals(0xFF708090, saved.customInfoColor)
            assertFalse(saved.verticalWriting)
            assertEquals(ReaderFontManager.defaultGothicFont, saved.selectedFont)
            assertEquals(ReaderFontManager.systemGothicFamilyId, saved.selectedFontFamilyId)
            assertEquals("wght-600-normal", saved.selectedFontVariantId)
            assertEquals("wght-400-normal", saved.fontVariantSelections["recommended:kleeone"])
            assertEquals(24, saved.fontSize)
            assertEquals(FuriganaMode.Hidden, saved.furiganaMode)
            assertEquals(ReaderViewMode.Paginated, saved.viewMode)
            assertFalse(saved.continuousMode)
            assertEquals(80, saved.textSpeed)
            assertEquals(3, saved.maxSentencesPerPage)
            assertTrue(saved.splitDialogue)
            assertFalse(saved.paragraphClickAdvance)
            assertTrue(saved.textAnimation)
            assertTrue(saved.blurImages)
            assertTrue(saved.statisticsAutostartOnBookOpen)
            assertTrue(saved.statisticsAutostartOnPageTurn)
            assertTrue(saved.showStatisticsToggle)
            assertTrue(saved.showReadingSpeed)
            assertTrue(saved.showReadingTime)
            assertEquals(108, saved.pageSwipeThresholdPx)
            assertEquals(12, saved.horizontalPadding)
            assertEquals(6, saved.verticalPadding)
            assertEquals(40, saved.topSafeAreaDp)
            assertEquals(40, saved.bottomSafeAreaDp)
            assertTrue(saved.avoidPageBreak)
            assertTrue(saved.justifyText)
            assertTrue(saved.layoutAdvanced)
            assertEquals(1.8, saved.lineHeight, 0.000001)
            assertEquals(0.03, saved.characterSpacing, 0.000001)
            assertEquals(1.7, saved.paragraphSpacing, 0.000001)
            assertFalse(saved.showTitle)
            assertFalse(saved.showProgress)
            assertTrue(saved.showChapterProgress)
            assertEquals(ReaderProgressCount.Off, saved.progressCount)
            assertFalse(saved.showPercentage)
            assertFalse(saved.alwaysShowProgress)
            assertFalse(saved.showProgressTop)
            assertFalse(saved.showReaderBackButton)
            assertEquals(420, saved.popupWidth)
            assertEquals(300, saved.popupHeight)
            assertEquals(1.25, saved.popupScale, 0.000001)
            assertTrue(saved.popupActionBar)
            assertTrue(saved.popupFullWidth)
            assertFalse(saved.popupSwipeToDismiss)
            assertEquals(35, saved.popupSwipeThreshold)
            assertTrue(saved.volumeKeysTurnPages)
            assertTrue(saved.volumeKeysNavigatePopupTerms)
            assertTrue(saved.volumeKeysSeekSasayaki)
            assertTrue(saved.reverseVolumeKeyDirection)
            assertTrue(saved.keepScreenOnWhileReading)
            assertTrue(saved.lockCurrentOrientation)
            assertTrue(saved.openLastReadBookOnLaunch)
        }
    }

    @Test
    fun popupScalePersistsUpToTwoPointZero() = runBlocking {
        repository().use { repository ->
            repository.update { it.copy(popupScale = 2.0) }

            val saved = repository.settings.first()

            assertEquals(2.0, saved.popupScale, 0.000001)
        }
    }

    @Test
    fun statisticsResetMinutesPersistAsMinuteOfDay() = runBlocking {
        repository().use { repository ->
            repository.update { it.copy(statisticsResetMinutes = 105) }

            assertEquals(105, repository.settings.first().statisticsResetMinutes)
        }
    }

    @Test
    fun firstBackPreferenceDefaultsOffForExistingSettingsAndPersistsBothValues() = runBlocking {
        repository().use { repository ->
            repository.editPreferences {
                this[booleanPreferencesKey("readerSettingsMigratedFromSharedPreferences")] = true
            }
            assertFalse(repository.settings.first().exitReaderOnFirstBack)

            for (enabled in listOf(true, false)) {
                repository.update { it.copy(exitReaderOnFirstBack = enabled) }

                assertEquals(enabled, repository.settings.first().exitReaderOnFirstBack)
                assertEquals(enabled, repository.preferences()[booleanPreferencesKey("exitReaderOnFirstBack")])
            }
        }
    }

    @Test
    fun profileModeScopesAppearanceFieldsButKeepsBehaviorFieldsGlobal() = runBlocking {
        val profileRepository = ProfileRepository(tempFolder.newFolder("files"))
        repository(profileRepository = profileRepository).use { repository ->
            repository.update {
                it.copy(
                    theme = ReaderTheme.Dark,
                    fontSize = 30,
                    furiganaMode = FuriganaMode.Toggle,
                    popupWidth = 440,
                    pageSwipeThresholdPx = 96,
                    topSafeAreaDp = 46,
                    bottomSafeAreaDp = 44,
                    paragraphMode = true,
                    maxSentencesPerPage = 4,
                    splitDialogue = true,
                    textSpeed = 70,
                    paragraphClickAdvance = true,
                    textAnimation = true,
                    volumeKeysTurnPages = true,
                    volumeKeysNavigatePopupTerms = true,
                    volumeKeysSeekSasayaki = true,
                    lockCurrentOrientation = true,
                    openLastReadBookOnLaunch = true,
                    exitReaderOnFirstBack = true,
                )
            }

            val english = profileRepository.createProfile("English", "en")
            profileRepository.activateGlobal(english.id)
            val inherited = repository.settings.first()
            assertEquals(ReaderTheme.Dark, inherited.theme)
            assertEquals(30, inherited.fontSize)
            assertEquals(FuriganaMode.Toggle, inherited.furiganaMode)
            assertEquals(440, inherited.popupWidth)
            assertEquals(96, inherited.pageSwipeThresholdPx)
            assertEquals(46, inherited.topSafeAreaDp)
            assertEquals(44, inherited.bottomSafeAreaDp)
            assertTrue(inherited.paragraphMode)
            assertEquals(4, inherited.maxSentencesPerPage)
            assertTrue(inherited.splitDialogue)
            assertEquals(70, inherited.textSpeed)
            assertTrue(inherited.paragraphClickAdvance)
            assertTrue(inherited.textAnimation)
            assertTrue(inherited.volumeKeysTurnPages)
            assertTrue(inherited.volumeKeysNavigatePopupTerms)
            assertTrue(inherited.volumeKeysSeekSasayaki)
            assertTrue(inherited.lockCurrentOrientation)
            assertTrue(inherited.openLastReadBookOnLaunch)
            assertTrue(inherited.exitReaderOnFirstBack)

            repository.update {
                it.copy(
                    theme = ReaderTheme.Light,
                    fontSize = 18,
                    furiganaMode = FuriganaMode.Dimmed,
                    popupWidth = 280,
                    pageSwipeThresholdPx = 120,
                    topSafeAreaDp = 58,
                    bottomSafeAreaDp = 60,
                    paragraphMode = false,
                    maxSentencesPerPage = 2,
                    splitDialogue = false,
                    textSpeed = 35,
                    paragraphClickAdvance = false,
                    textAnimation = false,
                    volumeKeysTurnPages = false,
                    volumeKeysNavigatePopupTerms = false,
                    volumeKeysSeekSasayaki = false,
                    lockCurrentOrientation = false,
                    openLastReadBookOnLaunch = false,
                    exitReaderOnFirstBack = false,
                )
            }

            profileRepository.activateGlobal(profileRepository.state.value.defaultProfileId)
            val japanese = repository.settings.first()
            assertEquals(ReaderTheme.Dark, japanese.theme)
            assertEquals(30, japanese.fontSize)
            assertEquals(FuriganaMode.Toggle, japanese.furiganaMode)
            assertEquals(440, japanese.popupWidth)
            assertEquals(96, japanese.pageSwipeThresholdPx)
            assertEquals(46, japanese.topSafeAreaDp)
            assertEquals(44, japanese.bottomSafeAreaDp)
            assertTrue(japanese.paragraphMode)
            assertEquals(4, japanese.maxSentencesPerPage)
            assertTrue(japanese.splitDialogue)
            assertEquals(70, japanese.textSpeed)
            assertTrue(japanese.paragraphClickAdvance)
            assertTrue(japanese.textAnimation)
            assertFalse(japanese.volumeKeysTurnPages)
            assertFalse(japanese.volumeKeysNavigatePopupTerms)
            assertFalse(japanese.volumeKeysSeekSasayaki)
            assertFalse(japanese.lockCurrentOrientation)
            assertFalse(japanese.openLastReadBookOnLaunch)
            assertFalse(japanese.exitReaderOnFirstBack)
        }
    }

    @Test
    fun legacyFuriganaMigratesAndExplicitModeWins() = runBlocking {
        repository().use { repository ->
            repository.editPreferences {
                this[booleanPreferencesKey("readerSettingsMigratedFromSharedPreferences")] = true
                this[booleanPreferencesKey("readerHideFurigana")] = true
            }
            assertEquals(FuriganaMode.Hidden, repository.settings.first().furiganaMode)
            repository.update { it.copy(furiganaMode = FuriganaMode.Toggle) }
            assertEquals(FuriganaMode.Toggle, repository.settings.first().furiganaMode)
            repository.editPreferences {
                this[booleanPreferencesKey("readerHideFurigana")] = true
            }
            assertEquals(FuriganaMode.Toggle, repository.settings.first().furiganaMode)
            for (mode in FuriganaMode.entries) {
                repository.update { it.copy(furiganaMode = mode) }
                assertEquals(mode, repository.settings.first().furiganaMode)
            }
        }
    }

    @Test
    fun legacyProfileFuriganaMigratesAndPersistsNewMode() = runBlocking {
        val profiles = ProfileRepository(tempFolder.newFolder("furigana-profiles"))
        val file = profiles.readerSettingsFile()
        file.parentFile?.mkdirs()
        file.writeText("""{"hideFurigana":true}""")
        repository(profileRepository = profiles).use { repository ->
            assertEquals(FuriganaMode.Hidden, repository.settings.first().furiganaMode)
            repository.update { it.copy(furiganaMode = FuriganaMode.Dimmed) }
        }
        repository(profileRepository = profiles, fileName = "furigana-reopened.preferences_pb").use { repository ->
            assertEquals(FuriganaMode.Dimmed, repository.settings.first().furiganaMode)
        }
    }

    @Test
    fun oldDataStoreValuesMigrateOnceAndNewValuesWin() = runBlocking {
        repository().use { repository ->
            repository.editPreferences {
                this[booleanPreferencesKey("readerSettingsMigratedFromSharedPreferences")] = true
                this[stringPreferencesKey("readerViewMode")] = "visualNovel"
                this[stringPreferencesKey("visualNovelScreenMode")] = "sentences"
                this[intPreferencesKey("visualNovelSentencesPerScreen")] = 12
                this[intPreferencesKey("visualNovelRevealSpeed")] = 0
                this[booleanPreferencesKey("visualNovelClickAdvance")] = true
                this[booleanPreferencesKey("paragraphClickAdvance")] = false
                this[intPreferencesKey("chapterSwipeDistance")] = 20
            }
            val settings = repository.settings.first()
            assertEquals(ReaderViewMode.Paginated, settings.viewMode)
            assertTrue(settings.paragraphMode)
            assertEquals(10, settings.maxSentencesPerPage)
            assertTrue(settings.splitDialogue)
            assertFalse(settings.textAnimation)
            assertEquals(35, settings.textSpeed)
            assertFalse(settings.paragraphClickAdvance)
            assertFalse(repository.preferences().asMap().keys.any { it.name.startsWith("visualNovel") })
            assertEquals(settings, repository.settings.first())
        }
    }

    @Test
    fun restoredLegacyProfileIsDecodedBeforeEnumAndWrittenWithNewKeys() = runBlocking {
        val profiles = ProfileRepository(tempFolder.newFolder("paragraph-backup"))
        val file = profiles.readerSettingsFile()
        file.parentFile?.mkdirs()
        file.writeText("""{"viewMode":"VisualNovel","fontSize":31,"visualNovelRevealSpeed":0,"visualNovelClickAdvance":false}""")
        repository(profileRepository = profiles).use { repository ->
            val migrated = repository.settings.first()
            assertEquals(31, migrated.fontSize)
            assertTrue(migrated.paragraphMode)
            assertFalse(migrated.paragraphClickAdvance)
            assertFalse(migrated.textAnimation)
            assertFalse(file.readText().contains("visualNovel"))
            assertTrue(file.readText().contains("paragraphClickAdvance"))
        }
    }

    private fun repository(
        legacySource: ReaderSettingsLegacySource? = null,
        profileRepository: ProfileRepository? = null,
        displaySettings: Flow<AppDisplaySettings>? = null,
        ioDispatcher: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.IO,
        fileName: String = "reader-settings.preferences_pb",
    ): RepositoryHandle {
        val scope = CoroutineScope(Dispatchers.IO + Job())
        val dataStore = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { tempFolder.newFile(fileName) },
        )
        return RepositoryHandle(
            repository = ReaderSettingsRepository(
                dataStore = dataStore,
                legacySource = legacySource,
                profileRepository = profileRepository,
                displaySettings = displaySettings,
                ioDispatcher = ioDispatcher,
            ),
            dataStore = dataStore,
            scope = scope,
        )
    }

    private class RepositoryHandle(
        val repository: ReaderSettingsRepository,
        private val dataStore: DataStore<Preferences>,
        private val scope: CoroutineScope,
    ) : AutoCloseable {
        val settings: Flow<ReaderSettings>
            get() = repository.settings

        suspend fun update(transform: (ReaderSettings) -> ReaderSettings) {
            repository.update(transform)
        }

        suspend fun editPreferences(transform: suspend MutablePreferences.() -> Unit) {
            dataStore.edit { preferences -> preferences.transform() }
        }

        suspend fun preferences(): Preferences = dataStore.data.first()

        override fun close() {
            scope.cancel()
        }
    }

    private class FakeLegacyReaderSettingsSource(
        private val settings: ReaderSettings,
    ) : ReaderSettingsLegacySource {
        var loadCount = 0
            private set

        override fun load(): ReaderSettings {
            loadCount += 1
            return settings
        }
    }

    private class PausingReaderIoDispatcher : CoroutineDispatcher() {
        private val pauseNext = AtomicBoolean(false)
        private val pausedDispatches = Channel<Runnable>(Channel.UNLIMITED)

        fun pauseNextDispatch() {
            check(pauseNext.compareAndSet(false, true))
        }

        suspend fun awaitPausedDispatch(): Runnable = pausedDispatches.receive()

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            if (pauseNext.compareAndSet(true, false)) {
                check(pausedDispatches.trySend(Runnable { Dispatchers.IO.dispatch(context, block) }).isSuccess)
            } else {
                Dispatchers.IO.dispatch(context, block)
            }
        }
    }
}
