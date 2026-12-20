package moe.antimony.hoshi.features.reader

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import moe.antimony.hoshi.features.display.AppDisplaySettings
import moe.antimony.hoshi.features.display.DisplayPalettePreset
import moe.antimony.hoshi.features.display.DisplayPaletteSelection
import moe.antimony.hoshi.features.display.DisplayPaletteSlot
import moe.antimony.hoshi.profiles.ProfileRepository
import moe.antimony.hoshi.testing.CountingCoroutineDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.CoroutineContext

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
        val profiles = ProfileRepository(tempFolder.newFolder("count-profile"))
        val file = profiles.readerSettingsFile().apply { parentFile!!.mkdirs() }
        file.writeText("""{"showCharacters":false}""")
        repository(profileRepository = profiles).use { handle ->
            assertEquals(ReaderProgressCount.Off, handle.settings.first().progressCount)
            assertEquals(ReaderProgressCount.Off, Json.decodeFromString<ReaderSettings>(file.readText()).progressCount)
            assertFalse(file.readText().contains("showCharacters"))
            handle.update { it.copy(progressCount = ReaderProgressCount.Pages) }
            assertEquals(ReaderProgressCount.Pages, handle.settings.first().progressCount)
        }
        file.writeText("""{"progressCount":"Pages","showCharacters":false}""")
        repository(profileRepository = profiles, fileName = "count-profile.preferences_pb").use { handle ->
            assertEquals(ReaderProgressCount.Pages, handle.settings.first().progressCount)
            assertFalse(file.readText().contains("showCharacters"))
        }
    }

    @Test fun statisticsReadsGlobalResetTimeWithoutLoadingDisplayOrProfile() = runBlocking {
        val root = tempFolder.newFolder("statistics-global")
        val profiles = ProfileRepository(root)
        repository(
            profileRepository = profiles,
            displaySettings = flow { error("statistics must not load display settings") },
        ).use { handle ->
            handle.editPreferences { this[intPreferencesKey("statisticsResetMinutes")] = 105 }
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
    fun displayMigrationSeesTheOriginalProfileBeforeAppearanceIsRewritten() = runBlocking {
        val profiles = ProfileRepository(tempFolder.newFolder("migration-order"))
        val original = """{"showCharacters":false,"theme":"Dark"}"""
        val file = profiles.readerSettingsFile().apply {
            parentFile?.mkdirs()
            writeText(original)
        }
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
            assertEquals(original, file.readText())
            displayReady.complete(Unit)
            assertEquals(ReaderProgressCount.Off, first.await().progressCount)
            assertFalse(file.readText().contains("showCharacters"))
        }
    }

    @Test
    fun onlyAppearanceEditsCreateProfileJsonAndNeverStoreGlobalPreferences() = runBlocking {
        val profiles = ProfileRepository(tempFolder.newFolder("global-settings"))
        val file = profiles.readerSettingsFile()
        repository(profileRepository = profiles).use { handle ->
            handle.settings.first()
            handle.update { it.copy(statisticsResetMinutes = 105, volumeKeysTurnPages = true, volumeKeysNavigateLibrary = true) }
            assertFalse(file.exists())
            handle.update { it.copy(fontSize = 29, viewMode = ReaderViewMode.Continuous) }
            val text = file.readText()
            val saved = Json.decodeFromString<ReaderSettings>(text)
            assertEquals(29, saved.fontSize)
            assertTrue(saved.continuousMode)
            assertFalse(text.contains("continuousMode"))
            assertFalse(text.contains("displaySettings"))
            assertFalse(text.contains("volumeKeysTurnPages"))
            assertFalse(text.contains("volumeKeysNavigateLibrary"))
            assertFalse(text.contains("statisticsResetMinutes"))
            assertTrue(handle.settings.first().volumeKeysTurnPages)
            assertEquals(105, handle.settings.first().statisticsResetMinutes)
            handle.update { it.copy(volumeKeysTurnPages = false) }
            assertEquals(text, file.readText())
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

        val storedProfile = Json.decodeFromString<ReaderSettings>(profileFile.readText())
        assertEquals(27, storedProfile.fontSize)
        assertEquals(0xFF112233L, storedProfile.customBackgroundColor)
        assertEquals(0xFF445566L, storedProfile.customTextColor)
        assertEquals(0xFF778899L, storedProfile.customInfoColor)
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
                this[booleanPreferencesKey("enableStatistics")] = false
                this[booleanPreferencesKey("showStatisticsTab")] = false
                this[booleanPreferencesKey("statisticsEnableSync")] = false
            }
            repository.update { it.copy(showReadingSpeed = true) }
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
    fun missingAppearanceUsesDefaultsForTheCapturedProfileWithoutCreatingAFile() = runBlocking {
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
            assertFalse(profiles.readerSettingsFile(firstId).exists())
            assertEquals(18, repository.settings.first().fontSize)
        }
    }

    @Test
    fun emitsDefaultSettingsForANewProfile() = runBlocking {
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
            assertTrue(settings.centerText)
            assertFalse(settings.paragraphClickAdvance)
            assertFalse(settings.textAnimation)
            assertFalse(settings.blurImages)
            assertFalse(settings.statisticsAutostartOnBookOpen)
            assertFalse(settings.statisticsAutostartOnPageTurn)
            assertEquals(0, settings.statisticsResetMinutes)
            assertFalse(settings.showStatisticsToggle)
            assertFalse(settings.showReadingSpeed)
            assertFalse(settings.showReadingTime)
            assertFalse(settings.disablePageSwipes)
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
            assertFalse(settings.volumeKeysNavigateLibrary)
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
                    rawValue?.let { this[stringPreferencesKey("statisticsAutostartMode")] = it }
                }

                val migrated = repository.settings.first()
                val stored = repository.preferences()

                assertEquals(expected.first, migrated.statisticsAutostartOnBookOpen)
                assertEquals(expected.second, migrated.statisticsAutostartOnPageTurn)
                if (rawValue != null) {
                    assertEquals(expected.first, stored[booleanPreferencesKey("statisticsAutostartOnBookOpen")])
                    assertEquals(expected.second, stored[booleanPreferencesKey("statisticsAutostartOnPageTurn")])
                } else {
                    assertTrue(stored.asMap().isEmpty())
                }
                assertNull(stored[stringPreferencesKey("statisticsAutostartMode")])
            }
        }
    }

    @Test
    fun existingAutostartTriggerWinsWhileMissingTriggerMigratesFromLegacyMode() = runBlocking {
        repository().use { repository ->
            repository.editPreferences {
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
    fun oldSwipeThresholdMigratesOnceAndNeverOverridesTheSwitch() = runBlocking {
        for ((i, entry) in listOf(
            "0" to true, "72" to false, "360" to false, "0,\"disablePageSwipes\":false" to false,
        ).withIndex()) {
            val profiles = ProfileRepository(tempFolder.newFolder("swipe-$i"))
            val file = profiles.readerSettingsFile().apply { parentFile?.mkdirs() }
            file.writeText("""{"pageSwipeThresholdPx":${entry.first},"fontSize":21}""")
            repository(profileRepository = profiles, fileName = "swipe-$i.preferences_pb").use { handle ->
                val settings = handle.settings.first()
                assertEquals(entry.second, settings.disablePageSwipes)
                assertEquals(21, settings.fontSize)
                assertFalse("pageSwipeThresholdPx" in file.readText())
                assertTrue("disablePageSwipes" in file.readText())
            }
        }
    }

    @Test
    fun profileClampsAppearanceAndIgnoresEmbeddedGlobalValues() = runBlocking {
        val profiles = ProfileRepository(tempFolder.newFolder("appearance-ranges"))
        val file = profiles.readerSettingsFile().apply { parentFile?.mkdirs() }
        file.writeText(
            """{"viewMode":"Continuous","pageSwipeThresholdPx":500,"topSafeAreaDp":100,"bottomSafeAreaDp":0,
                "maxSentencesPerPage":12,"textSpeed":37,"popupScale":4,"popupSwipeThreshold":120,
                "popupReducedMotionScrollPercent":1,"popupReducedMotionSwipeThreshold":200,
                "volumeKeysTurnPages":true,"statisticsResetMinutes":105}""",
        )
        repository(profileRepository = profiles).use { handle ->
            val settings = handle.settings.first()
            assertTrue(settings.continuousMode)
            assertFalse(settings.disablePageSwipes)
            assertEquals(72, settings.topSafeAreaDp)
            assertEquals(18, settings.bottomSafeAreaDp)
            assertEquals(10, settings.maxSentencesPerPage)
            assertTrue(settings.centerText)
            assertEquals(35, settings.textSpeed)
            assertEquals(2.0, settings.popupScale, 0.0)
            assertEquals(60, settings.popupSwipeThreshold)
            assertEquals(40, settings.popupReducedMotionScrollPercent)
            assertEquals(100, settings.popupReducedMotionSwipeThreshold)
            assertFalse(settings.volumeKeysTurnPages)
            assertEquals(0, settings.statisticsResetMinutes)
            assertTrue(handle.preferences().asMap().isEmpty())
        }
    }

    @Test
    fun updatePersistsSettingsAndPreservesReaderStoreTypes() = runBlocking {
        repository().use { repository ->
            repository.update { current ->
                current.copy(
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
                    disablePageSwipes = true,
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
                    volumeKeysNavigateLibrary = true,
                    volumeKeysSeekSasayaki = true,
                    reverseVolumeKeyDirection = true,
                    keepScreenOnWhileReading = true,
                    lockCurrentOrientation = true,
                    openLastReadBookOnLaunch = true,
                )
            }

            val saved = repository.settings.first()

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
            assertTrue(saved.disablePageSwipes)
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
            assertTrue(saved.volumeKeysNavigateLibrary)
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
                    fontSize = 30,
                    furiganaMode = FuriganaMode.Toggle,
                    popupWidth = 440,
                    disablePageSwipes = true,
                    topSafeAreaDp = 46,
                    bottomSafeAreaDp = 44,
                    paragraphMode = true,
                    maxSentencesPerPage = 4,
                    splitDialogue = true,
                    centerText = false,
                    textSpeed = 70,
                    paragraphClickAdvance = true,
                    textAnimation = true,
                    volumeKeysTurnPages = true,
                    volumeKeysNavigatePopupTerms = true,
                    volumeKeysNavigateLibrary = true,
                    volumeKeysSeekSasayaki = true,
                    lockCurrentOrientation = true,
                    openLastReadBookOnLaunch = true,
                    exitReaderOnFirstBack = true,
                )
            }

            val english = profileRepository.createProfile("English", "en")
            profileRepository.activateGlobal(english.id)
            val inherited = repository.settings.first()
            assertEquals(30, inherited.fontSize)
            assertEquals(FuriganaMode.Toggle, inherited.furiganaMode)
            assertEquals(440, inherited.popupWidth)
            assertTrue(inherited.disablePageSwipes)
            assertEquals(46, inherited.topSafeAreaDp)
            assertEquals(44, inherited.bottomSafeAreaDp)
            assertTrue(inherited.paragraphMode)
            assertEquals(4, inherited.maxSentencesPerPage)
            assertTrue(inherited.splitDialogue)
            assertFalse(inherited.centerText)
            assertEquals(70, inherited.textSpeed)
            assertTrue(inherited.paragraphClickAdvance)
            assertTrue(inherited.textAnimation)
            assertTrue(inherited.volumeKeysTurnPages)
            assertTrue(inherited.volumeKeysNavigatePopupTerms)
            assertTrue(inherited.volumeKeysNavigateLibrary)
            assertTrue(inherited.volumeKeysSeekSasayaki)
            assertTrue(inherited.lockCurrentOrientation)
            assertTrue(inherited.openLastReadBookOnLaunch)
            assertTrue(inherited.exitReaderOnFirstBack)

            repository.update {
                it.copy(
                    fontSize = 18,
                    furiganaMode = FuriganaMode.Dimmed,
                    popupWidth = 280,
                    disablePageSwipes = false,
                    topSafeAreaDp = 58,
                    bottomSafeAreaDp = 60,
                    paragraphMode = false,
                    maxSentencesPerPage = 2,
                    splitDialogue = false,
                    centerText = true,
                    textSpeed = 35,
                    paragraphClickAdvance = false,
                    textAnimation = false,
                    volumeKeysTurnPages = false,
                    volumeKeysNavigatePopupTerms = false,
                    volumeKeysNavigateLibrary = false,
                    volumeKeysSeekSasayaki = false,
                    lockCurrentOrientation = false,
                    openLastReadBookOnLaunch = false,
                    exitReaderOnFirstBack = false,
                )
            }

            profileRepository.activateGlobal(profileRepository.state.value.defaultProfileId)
            val japanese = repository.settings.first()
            assertEquals(30, japanese.fontSize)
            assertEquals(FuriganaMode.Toggle, japanese.furiganaMode)
            assertEquals(440, japanese.popupWidth)
            assertTrue(japanese.disablePageSwipes)
            assertEquals(46, japanese.topSafeAreaDp)
            assertEquals(44, japanese.bottomSafeAreaDp)
            assertTrue(japanese.paragraphMode)
            assertEquals(4, japanese.maxSentencesPerPage)
            assertTrue(japanese.splitDialogue)
            assertFalse(japanese.centerText)
            assertEquals(70, japanese.textSpeed)
            assertTrue(japanese.paragraphClickAdvance)
            assertTrue(japanese.textAnimation)
            assertFalse(japanese.volumeKeysTurnPages)
            assertFalse(japanese.volumeKeysNavigatePopupTerms)
            assertFalse(japanese.volumeKeysNavigateLibrary)
            assertFalse(japanese.volumeKeysSeekSasayaki)
            assertFalse(japanese.lockCurrentOrientation)
            assertFalse(japanese.openLastReadBookOnLaunch)
            assertFalse(japanese.exitReaderOnFirstBack)
        }
    }

    @Test
    fun explicitFuriganaModeWinsAndAllModesRoundTrip() = runBlocking {
        val profiles = ProfileRepository(tempFolder.newFolder("explicit-furigana"))
        val file = profiles.readerSettingsFile().apply { parentFile?.mkdirs() }
        file.writeText("""{"furiganaMode":"Toggle","hideFurigana":true}""")
        repository(profileRepository = profiles).use { repository ->
            assertEquals(FuriganaMode.Toggle, repository.settings.first().furiganaMode)
            assertFalse(file.readText().contains("hideFurigana"))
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
    fun paragraphModeMigratesOnceAndNewProfileValuesWin() = runBlocking {
        val profiles = ProfileRepository(tempFolder.newFolder("paragraph-values"))
        val file = profiles.readerSettingsFile().apply { parentFile?.mkdirs() }
        file.writeText(
            """{"viewMode":"visualNovel","visualNovelScreenMode":"sentences","visualNovelSentencesPerScreen":12,
                "visualNovelRevealSpeed":0,"visualNovelClickAdvance":true,"paragraphClickAdvance":false}""",
        )
        repository(profileRepository = profiles).use { repository ->
            val settings = repository.settings.first()
            assertEquals(ReaderViewMode.Paginated, settings.viewMode)
            assertTrue(settings.paragraphMode)
            assertEquals(10, settings.maxSentencesPerPage)
            assertTrue(settings.splitDialogue)
            assertFalse(settings.textAnimation)
            assertEquals(35, settings.textSpeed)
            assertFalse(settings.paragraphClickAdvance)
            assertFalse(file.readText().contains("visualNovel"))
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
        profileRepository: ProfileRepository = ProfileRepository(tempFolder.newFolder()),
        displaySettings: Flow<AppDisplaySettings> = flowOf(AppDisplaySettings()),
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
