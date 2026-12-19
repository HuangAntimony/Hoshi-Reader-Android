package moe.antimony.hoshi.features.tts

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.*
import org.junit.Test

class TtsRepositoryTest {
    @Test fun languagesRememberTheirOwnSourceAndNewSourcesStartAtDefaults() = runTest {
        val store = MemoryStore(preferencesOf())
        val language = MutableStateFlow("ja")
        val repository = TtsRepository(store, language)
        val edge = TtsOnlineSource.Edge.id
        val azure = TtsOnlineSource.Azure.id
        repository.settings { it.selectSource(edge).withVoice("nanami").withRate(1.25f)
            .updateSource { source -> source.copy(playbackRate = 2f, pitch = 30f, prefetchSentences = 9, sentencePauseMs = 350) }
            .withOptions(TtsSynthesisOptions(volume = 25f)) }
        val japanese = repository.preferences.first().settings
        language.value = "en"
        assertEquals("", repository.preferences.first().settings.engine)
        repository.settings { it.selectSource(edge) }
        val english = repository.preferences.first().settings
        assertEquals("", english.voice)
        assertEquals(1f, english.rate)
        assertEquals(1f, english.playbackRate)
        assertEquals(0f, english.pitch)
        assertEquals(5, english.prefetchSentences)
        assertEquals(0L, english.sentencePauseMs)
        assertEquals(TtsSynthesisOptions(), english.options())
        repository.settings { it.withVoice("aria").withRate(1.5f).updateSource { source -> source.copy(playbackRate = .75f, pitch = -6f) } }
        repository.settings { it.selectSource(azure).withOptions(TtsSynthesisOptions(style = "warm", leadingMs = 200)) }
        language.value = "ja"
        repository.settings { it.selectSource(azure) }
        assertEquals(TtsSynthesisOptions(), repository.preferences.first().settings.options())
        repository.settings { it.selectSource(edge) }
        val restored = TtsRepository(store, language).preferences.first().settings
        assertEquals(japanese.synthesisSettings(), restored.synthesisSettings())
        assertEquals(2f, restored.playbackRate)
        assertEquals(9, restored.prefetchSentences)
        assertEquals(350L, restored.sentencePauseMs)
        language.value = "en"
        assertEquals(azure, repository.preferences.first().settings.engine)
        assertEquals("warm", repository.preferences.first().settings.options().style)
        repository.settings { it.selectSource(edge) }
        assertEquals("aria", repository.preferences.first().settings.voice)
        assertEquals(-6f, repository.preferences.first().settings.pitch)
        assertEquals(.75f, repository.preferences.first().settings.playbackRate)
    }

    @Test fun savingSharedSettingsWithNoLanguageSlotsDoesNotTriggerLegacyMigration() = runTest {
        val store = MemoryStore(preferencesOf())
        val repository = TtsRepository(store)
        repository.enabled(true)
        repository.configure(TtsOnlineSource.GoogleCloud, TtsOnlineConfig(encryptedKey = "google-cipher"))
        val reloaded = TtsRepository(store).preferences.first().settings
        assertTrue(reloaded.languages.isEmpty())
        assertEquals("google-cipher", reloaded.online.getValue(TtsOnlineSource.GoogleCloud.id).encryptedKey)
    }

    @Test fun migratingLegacySettingsRetainsEachVoiceAndSeedsOnlyKnownSources() = runTest {
        val key = stringPreferencesKey("preferences")
        val legacy = """{"settings":{
            "enabled":true,"engine":"online:edge","rate":1.75,"pitch":35,"playbackRate":1.5,
            "prefetchSentences":11,"sentencePauseMs":450,"useRubyReadings":false,
            "online":{"online:azure":{"encryptedKey":"azure-cipher"},"online:google-cloud":{"encryptedKey":"google-cipher"}},
            "parameters":{"online:azure":{"volume":-15,"format":"Wav","style":"sad"}},
            "customSources":[{"id":"custom:one","name":"Local","rate":3.5,"format":"Wav","encryptedKey":"local-cipher"}],
            "routingBySource":{"online:edge":{"narration":"old"},"device":{"narration":"legacy"}},
            "routingByLanguageAndSource":{"ja":{"online:edge":{"narration":"nanami"}},
                "en":{"online:edge":{"enabled":true,"narration":"aria","dialogue":"guy"}}}
        }}"""
        val store = MemoryStore(preferencesOf(key to legacy))
        val language = MutableStateFlow("zh")
        val repository = TtsRepository(store, language)
        for ((id, voice) in mapOf("ja" to "nanami", "en" to "aria", "ko" to "", "zh" to "")) {
            language.value = id
            val settings = repository.preferences.first().settings
            assertEquals(TtsOnlineSource.Edge.id, settings.engine)
            assertEquals(voice, settings.voice)
            assertEquals(if (id == "en") "guy" else "", settings.routing().dialogue)
            assertEquals(if (id == "ja") "legacy" else "", settings.routing("device").narration)
            assertEquals(1.75f, settings.rate)
            assertEquals(35f, settings.pitch)
            assertEquals(1.5f, settings.playbackRate)
            assertEquals(11, settings.prefetchSentences)
            assertEquals(450L, settings.sentencePauseMs)
            assertFalse(settings.useRubyReadings)
            val azure = settings.selectSource(TtsOnlineSource.Azure.id)
            assertEquals(0f, azure.pitch)
            assertEquals("sad", azure.options().style)
            assertEquals(-15f, azure.options().volume)
            assertEquals("wav", azure.audioExtension())
            val google = settings.selectSource(TtsOnlineSource.GoogleCloud.id)
            assertEquals("", google.voice)
            assertEquals(1.75f, google.rate)
            assertEquals(1.5f, google.playbackRate)
            assertEquals(0f, google.pitch)
            assertEquals(11, google.prefetchSentences)
            assertEquals(450L, google.sentencePauseMs)
            val custom = settings.selectSource("custom:one")
            assertEquals(3.5f, custom.rate)
            assertEquals("wav", custom.audioExtension())
            assertEquals(11, custom.prefetchSentences)
            assertEquals(TtsSourceSettings(), settings.source("device.new"))
        }
        assertEquals(legacy, store.data.value[key])
        repository.save(TtsWord("rule", "一", "いち"))
        val saved = Json.parseToJsonElement(store.data.value[key]!!).jsonObject.getValue("settings").jsonObject
        assertEquals(setOf("ja", "en", "zh", "ko"), saved.getValue("languages").jsonObject.keys)
        assertTrue(saved.keys.intersect(setOf("engine", "rate", "pitch", "parameters", "routingBySource", "routingByLanguageAndSource")).isEmpty())
        val definition = saved.getValue("customSources").jsonArray.single().jsonObject
        assertFalse("rate" in definition || "format" in definition)
        assertEquals("local-cipher", definition.getValue("encryptedKey").jsonPrimitive.content)
        repository.settings { it.selectSource("custom:one").withRate(.75f).withOptions(TtsSynthesisOptions()) }
        val reloaded = TtsRepository(store, language)
        assertEquals(.75f, reloaded.preferences.first().settings.rate)
        assertEquals("mp3", reloaded.preferences.first().settings.audioExtension())
        language.value = "ja"
        val japanese = reloaded.preferences.first().settings
        assertEquals("nanami", japanese.voice)
        assertEquals("azure-cipher", japanese.online.getValue(TtsOnlineSource.Azure.id).encryptedKey)
        assertEquals("google-cipher", japanese.online.getValue(TtsOnlineSource.GoogleCloud.id).encryptedKey)
        assertEquals(1.75f, japanese.selectSource(TtsOnlineSource.GoogleCloud.id).rate)
        assertEquals(3.5f, japanese.selectSource("custom:one").rate)
        assertEquals("wav", japanese.selectSource("custom:one").audioExtension())
    }

    @Test fun delayedChangesTargetTheDisplayedSourceWithoutReselectingItOrRecreatingRemovedSettings() = runTest {
        val language = MutableStateFlow("en")
        val repository = TtsRepository(MemoryStore(preferencesOf()), language)
        val service = TtsCustomSource("custom:one", "Local", baseUrl = "https://example.com/v1", model = "tts")
        repository.saveSource(service, "ja")
        assertEquals("", repository.preferences.first().settings.engine)
        language.value = "ja"
        val displayed = repository.preferences.first().settings
        assertEquals(service.id, displayed.engine)
        val change = displayed.sourceEdit { it.copy(playbackRate = 1.75f, rate = 3.5f) }
        repository.settings { it.withVoice("alice").selectSource("device.one") }
        language.value = "en"
        repository.settings { it.selectSource(service.id).withVoice("bob") }
        repository.settings(displayed.languageId, change)
        val english = repository.preferences.first().settings
        assertEquals(1f, english.playbackRate)
        assertEquals("bob", english.voice)
        language.value = "ja"
        val japanese = repository.preferences.first().settings
        assertEquals("device.one", japanese.engine)
        assertEquals(1f, japanese.playbackRate)
        assertEquals(1.75f, japanese.source(service.id).playbackRate)
        assertEquals("alice", japanese.routing(service.id).narration)
        repository.saveSource(service.copy(protocol = TtsCustomProtocol.Vits))
        repository.settings(displayed.languageId, change)
        assertEquals(1f, repository.preferences.first().settings.source(service.id).rate)
        repository.deleteSource(service.id)
        repository.settings(displayed.languageId, change)
        assertTrue(repository.preferences.first().settings.languages.values.none { service.id in it.sources })
        assertEquals("device.one", repository.preferences.first().settings.engine)
        language.value = "en"
        assertEquals("", repository.preferences.first().settings.engine)
    }

    @Test fun globalSwitchDefaultsOffAndPreservesConfigurationAcrossReload() = runTest {
        val store = MemoryStore(preferencesOf(stringPreferencesKey("preferences") to
            """{"settings":{"engine":"online:edge","rate":1.5}}"""))
        val repository = TtsRepository(store)
        assertFalse(repository.preferences.first().settings.enabled)
        repository.save(TtsWord("word", "今日", "きょう"))
        val before = repository.preferences.first()
        repository.enabled(true)
        assertTrue(TtsRepository(store).preferences.first().settings.enabled)
        repository.enabled(false)
        assertEquals(before, TtsRepository(store).preferences.first())
        assertEquals(before.settings.synthesisSettings(), before.settings.copy(enabled = true).synthesisSettings())
    }

    @Test fun disabledWorkDoesNotRunAndTurningOffCancelsPendingWork() = runTest {
        val repository = TtsRepository(MemoryStore(preferencesOf()))
        assertNull(repository.whileEnabled { error("Disabled work must not run") })
        repository.enabled(true)
        val started = kotlinx.coroutines.CompletableDeferred<Unit>()
        var cancelled = false
        val job = async {
            repository.whileEnabled {
                started.complete(Unit)
                try { kotlinx.coroutines.awaitCancellation() } finally { cancelled = true }
            }
        }
        started.await()
        repository.enabled(false)
        assertNull(job.await())
        assertTrue(cancelled)
    }

    @Test fun removingOneCloudKeyPersistsWithoutChangingOtherPreferences() = runTest {
        val store = MemoryStore(preferencesOf())
        val repository = TtsRepository(store)
        repository.configure(TtsOnlineSource.Azure, TtsOnlineConfig("eastasia", "azure-cipher"))
        repository.configure(TtsOnlineSource.GoogleCloud, TtsOnlineConfig(encryptedKey = "google-cipher"))
        repository.settings { it.selectSource(TtsOnlineSource.Azure.id).withVoice("saved-voice").updateSource { source -> source.copy(playbackRate = 2f) } }
        repository.save(TtsWord("word", "今日", "きょう"))
        val before = repository.preferences.first()
        repository.removeOnlineKey(TtsOnlineSource.Azure)
        val restored = TtsRepository(store).preferences.first()
        assertEquals(TtsOnlineConfig("eastasia", ""), restored.settings.online.getValue(TtsOnlineSource.Azure.id))
        assertEquals(TtsOnlineConfig(encryptedKey = "google-cipher"), restored.settings.online.getValue(TtsOnlineSource.GoogleCloud.id))
        assertEquals(before.settings, restored.settings.copy(online = before.settings.online))
        assertEquals(before.words, restored.words)
        assertFalse(store.data.value[stringPreferencesKey("preferences")]!!.contains("azure-cipher"))
        repository.removeOnlineKey(TtsOnlineSource.Azure)
        repository.removeOnlineKey(TtsOnlineSource.Edge)
        assertEquals(restored, repository.preferences.first())
    }

    @Test fun requestLocalVoiceOverrideKeepsSourceConfigurationAndSavedRouting() {
        val profile = TtsCustomSource("custom:test", "Local")
        val original = TtsSettings(customSources = listOf(profile)).selectSource(profile.id).withRate(1.5f)
            .withRouting(TtsVoiceRouting(true, "narration", "dialogue"))
        val preview = original.forVoice(original.voice)
        assertEquals("narration", preview.voice)
        assertFalse(preview.routing().enabled)
        val dialogue = original.forVoice("dialogue")
        assertEquals("dialogue", dialogue.voice)
        assertEquals(1.5f, dialogue.rate)
        assertEquals(profile, dialogue.customSource())
        assertEquals(TtsVoiceRouting(true, "narration", "dialogue"), original.routing())
    }

    @Test fun changingCustomProtocolDropsIncompatibleVoicesButRenamingDoesNot() = runTest {
        val repository = TtsRepository(MemoryStore(preferencesOf()))
        val source = TtsCustomSource("custom:test", "Local", baseUrl = "https://example.com/v1/", model = "tts")
        repository.saveSource(source)
        repository.settings { it.withRouting(TtsVoiceRouting(true, "narration", "dialogue")) }
        repository.saveSource(source.copy(name = "Renamed"))
        assertEquals("dialogue", repository.preferences.first().settings.routing().dialogue)
        repository.saveSource(source.copy(protocol = TtsCustomProtocol.Vits))
        assertEquals("", repository.preferences.first().settings.voice)
        assertFalse(repository.preferences.first().settings.routing().enabled)
    }

    @Test fun delayedSettingEditsPreserveOtherSettingsAndNewlyConfiguredSources() = runTest {
        val store = MemoryStore(preferencesOf())
        val repository = TtsRepository(store)
        val changeRate: TtsSettingsUpdate = { it.withRate(1.5f) }
        val changePause: TtsSettingsUpdate = { it.updateSource { source -> source.copy(sentencePauseMs = 300) } }
        repository.configure(TtsOnlineSource.Azure, TtsOnlineConfig("eastasia", "encrypted"))
        repository.useRubyReadings(false)
        repository.settings(changeRate)
        repository.settings(changePause)
        val saved = TtsRepository(store).preferences.first().settings
        assertEquals(1.5f, saved.rate)
        assertEquals(300L, saved.sentencePauseMs)
        assertFalse(saved.useRubyReadings)
        assertEquals("encrypted", saved.online.getValue(TtsOnlineSource.Azure.id).encryptedKey)
    }

    @Test fun activeAndInactiveSourceSelectionsSurviveEditingAndReload() = runTest {
        val store = MemoryStore(preferencesOf())
        val repository = TtsRepository(store)
        val first = TtsCustomSource("custom:one", "One", baseUrl = "https://one.example/v1/",
            model = "tts", encryptedKey = "local-cipher")
        val second = TtsCustomSource("custom:two", "Two", baseUrl = "https://two.example/v1/",
            model = "other")
        repository.saveSource(first)
        repository.settings { it.withRate(1.5f).withRouting(TtsVoiceRouting(true, "alice", "carol")) }
        repository.saveSource(second)
        repository.settings { it.withVoice("bob").withRate(2f).withOptions(TtsSynthesisOptions(format = TtsAudioFormat.Wav)) }
        repository.settings { it.selectSource(TtsOnlineSource.Edge.id).withVoice("ja-JP-NanamiNeural") }
        repository.configure(TtsOnlineSource.Azure, TtsOnlineConfig("eastasia", "cloud-cipher"))
        repository.settings { it.selectSource(first.id).updateSource { source -> source.copy(playbackRate = 2.5f) } }
        repository.save(TtsWord("word", "々", ""))
        repository.saveSource(first.copy(name = "Renamed"))
        val restored = TtsRepository(store).preferences.first()
        assertEquals("alice", restored.settings.voice)
        assertEquals(1.5f, restored.settings.rate)
        assertEquals("carol", restored.settings.routing().dialogue)
        assertEquals("bob", restored.settings.selectSource(second.id).voice)
        assertEquals(2f, restored.settings.selectSource(second.id).rate)
        assertEquals(TtsAudioFormat.Wav, restored.settings.selectSource(second.id).options().format)
        assertEquals("ja-JP-NanamiNeural", restored.settings.selectSource(TtsOnlineSource.Edge.id).voice)
        assertEquals("cloud-cipher", restored.settings.online.getValue(TtsOnlineSource.Azure.id).encryptedKey)
        assertEquals("local-cipher", restored.settings.customSource()!!.encryptedKey)
        assertEquals(2.5f, restored.settings.playbackRate)
        assertEquals("", restored.words.single().replacement)
    }

    @Test fun firstEnableInheritsTheVoiceChosenWhileDisabledButReenableKeepsDialogue() {
        var settings = TtsSettings().selectSource(TtsOnlineSource.Edge.id)
        settings = settings.withRouting(settings.routing().copy(narration = "chosen"))
        settings = settings.withRouting(settings.routing().copy(enabled = true))
        assertEquals("chosen", settings.routing().dialogue)
        settings = settings.withRouting(settings.routing().copy(dialogue = "other"))
        settings = settings.withRouting(settings.routing().copy(enabled = false))
        settings = settings.withRouting(settings.routing().copy(narration = "new-narration"))
        settings = settings.withRouting(settings.routing().copy(enabled = true))
        assertEquals("other", settings.routing().dialogue)
    }

    @Test fun dialogueRoutingDefaultsOffAndRestoresEachSourceIndependently() = runTest {
        val store = MemoryStore(preferencesOf())
        val repository = TtsRepository(store)
        assertFalse(repository.preferences.first().settings.routing().enabled)
        val first = TtsSettings().selectSource(TtsOnlineSource.Edge.id).withVoice("narrator")
            .withRouting(TtsVoiceRouting(true, "narrator", "dialogue"))
        repository.settings { first }
        repository.settings { it.selectSource(TtsOnlineSource.Azure.id).withVoice("azure")
            .withRouting(TtsVoiceRouting(true, "azure", "other")) }
        val restored = TtsRepository(store).preferences.first().settings.selectSource(TtsOnlineSource.Edge.id)
        assertEquals("narrator", restored.voice)
        assertEquals(TtsVoiceRouting(true, "narrator", "dialogue"), restored.routing())
        repository.settings { restored.withRouting(restored.routing().copy(enabled = false)) }
        val disabled = repository.preferences.first().settings
        assertEquals("dialogue", disabled.routing().dialogue)
        assertEquals(TtsVoiceRouting(true, "azure", "other"), disabled.selectSource(TtsOnlineSource.Azure.id).routing())
        assertEquals(first.synthesisSettings(), first.updateSource("unselected") { it.withRouting(TtsVoiceRouting(true, "a", "b")) }.synthesisSettings())
    }

    @Test fun legacyRoutesMigrateOnlyToJapaneseAndWritesRetainTheirCapturedLanguage() = runTest {
        val key = stringPreferencesKey("preferences")
        val store = MemoryStore(preferencesOf(key to """{"settings":{"engine":"online:edge","routingBySource":{"online:edge":{"narration":"nanami"}}}}"""))
        val language = MutableStateFlow("en")
        val repository = TtsRepository(store, language)
        assertEquals("en", repository.preferences.first().settings.languageId)
        assertEquals("", repository.preferences.first().settings.voice)
        repository.settings("en") { it.withVoice("aria") }
        language.value = "ko"
        repository.settings("en") { it.withRouting(it.routing().copy(dialogue = "guy", enabled = true, initialized = true)) }
        assertEquals("", repository.preferences.first().settings.voice)
        repository.settings("ko") { it.withVoice("sunhi").copy(splitAtClausePunctuation = true) }
        language.value = "ja"
        assertEquals("nanami", repository.preferences.first().settings.voice)
        language.value = "en"
        val english = repository.preferences.first().settings
        assertEquals("aria", english.voice)
        assertEquals("guy", english.routing().dialogue)
        assertTrue(english.splitAtClausePunctuation)
        val persisted = store.data.value[key]!!
        assertFalse(persisted.contains("routingBySource"))
        assertFalse(persisted.contains("languageId"))
        assertEquals("aria", TtsRepository(store, MutableStateFlow("en")).preferences.first().settings.voice)
    }

    @Test fun protocolChangeAndDeletionRemoveRoutesInEveryLanguage() = runTest {
        val language = MutableStateFlow("ja")
        val repository = TtsRepository(MemoryStore(preferencesOf()), language)
        val source = TtsCustomSource("custom:test", "Local", baseUrl = "https://example.com/v1", model = "tts")
        repository.saveSource(source)
        for (id in listOf("ja", "en", "zh", "ko")) repository.settings(id) { it.selectSource(source.id).withVoice(id) }
        repository.saveSource(source.copy(protocol = TtsCustomProtocol.Vits))
        for (id in listOf("ja", "en", "zh", "ko")) {
            language.value = id
            assertEquals("", repository.preferences.first().settings.voice)
            repository.settings(id) { it.selectSource(source.id).withVoice("VITS:1") }
        }
        repository.deleteSource(source.id)
        assertTrue(repository.preferences.first().settings.languages.values.all { source.id !in it.sources && it.engine != source.id })
    }

    private class MemoryStore(initial: Preferences) : DataStore<Preferences> {
        override val data = MutableStateFlow(initial)
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
            transform(data.value).also { data.value = it }
    }

    @Test fun creatingSourceSelectsItAtomicallyAndEditingAnotherKeepsSelection() = runTest {
        val store = MemoryStore(preferencesOf())
        val repository = TtsRepository(store)
        repository.settings { TtsSettings().selectSource(TtsOnlineSource.Edge.id).updateSource { it.copy(playbackRate = 2f) }.withVoice("old-voice") }
        val first = TtsCustomSource("custom:first", "First", baseUrl = "http://127.0.0.1/v1", model = "tts")
        repository.saveSource(first)
        repository.settings { it.withVoice("first-voice").withRate(1.5f) }
        val selected = TtsRepository(store).preferences.first().settings
        assertEquals(first.id, selected.engine)
        assertEquals("first-voice", selected.voice)
        assertEquals(1.5f, selected.rate)
        assertEquals(1f, selected.playbackRate)
        assertEquals(2f, selected.selectSource(TtsOnlineSource.Edge.id).playbackRate)
        val second = first.copy(id = "custom:second", name = "Second")
        repository.saveSource(second)
        repository.settings { it.withVoice("second-voice").withRate(.75f) }
        repository.saveSource(first.copy(name = "Renamed", model = "different"))
        val restored = TtsRepository(store).preferences.first().settings
        assertEquals(second.id, restored.engine)
        assertEquals("second-voice", restored.voice)
        assertEquals(.75f, restored.rate)
        assertEquals("Renamed", restored.customSources.first { it.id == first.id }.name)
    }

    @Test fun newSourcesDefaultToMp3AndPersistEitherFormatAcrossReload() = runTest {
        val store = MemoryStore(preferencesOf())
        val repository = TtsRepository(store)
        for (source in listOf(TtsOnlineSource.Azure, TtsOnlineSource.GoogleCloud, TtsOnlineSource.MicrosoftTranslator)) {
            assertEquals(TtsAudioFormat.Mp3, TtsSettings().selectSource(source.id).options().format)
        }
        val custom = TtsCustomSource("custom:format", "Local", baseUrl = "http://127.0.0.1/v1", model = "tts")
        repository.saveSource(custom)
        assertEquals("mp3", repository.preferences.first().settings.audioExtension())
        for (format in listOf(TtsAudioFormat.Wav, TtsAudioFormat.Mp3)) {
            repository.settings { it.selectSource(custom.id).withOptions(TtsSynthesisOptions(format = format)).selectSource(TtsOnlineSource.Azure.id)
                .withOptions(TtsSynthesisOptions(format = format)) }
            val restored = TtsRepository(store).preferences.first().settings
            assertEquals(format, restored.options().format)
            assertEquals(format, restored.selectSource(custom.id).options().format)
        }
    }

    @Test fun omittedFormatsUseTheSameMp3DefaultForEverySource() = runTest {
        val store = MemoryStore(preferencesOf(stringPreferencesKey("preferences") to """{"settings":{
          "engine":"online:azure","parameters":{"online:azure":{},"online:google-cloud":{"format":"Wav"}},
          "customSources":[{"id":"custom:test","name":"Local","baseUrl":"http://127.0.0.1/v1","model":"tts"}]}}
        """))
        val repository = TtsRepository(store)
        val settings = repository.preferences.first().settings
        assertEquals(TtsAudioFormat.Mp3, settings.options().format)
        assertEquals(TtsAudioFormat.Mp3, settings.selectSource("custom:test").options().format)
        assertEquals(TtsAudioFormat.Wav, settings.selectSource(TtsOnlineSource.GoogleCloud.id).options().format)
        assertEquals(TtsAudioFormat.Mp3, settings.selectSource(TtsOnlineSource.MicrosoftTranslator.id).options().format)
        repository.settings { it.updateSource { source -> source.copy(playbackRate = 2f) } }
        assertEquals(settings.updateSource { source -> source.copy(playbackRate = 2f) }, TtsRepository(store).preferences.first().settings)
    }

    @Test fun rubyDefaultsOnAndIsPersistedGloballyAcrossSourceChanges() = runTest {
        val store = MemoryStore(preferencesOf())
        val repository = TtsRepository(store)
        repository.settings { it.withRate(1.5f) }
        assertTrue(repository.preferences.first().settings.useRubyReadings)
        repository.useRubyReadings(false)
        assertNull(repository.save(TtsWord("fixture", "今日", "きょう", "book")))
        val restored = TtsRepository(store).preferences.first()
        assertFalse(restored.settings.useRubyReadings)
        assertEquals(1.5f, restored.settings.rate)
        repository.settings { restored.settings.selectSource(TtsOnlineSource.Edge.id) }
        assertFalse(TtsRepository(store).preferences.first().settings.useRubyReadings)
    }

    @Test fun playbackDefaultsToNormalAndPersistsIndependentlyOfEngineRate() = runTest {
        val store = MemoryStore(preferencesOf())
        val repository = TtsRepository(store)
        repository.settings { it.selectSource(TtsOnlineSource.GoogleTranslate.id).withRate(.5f) }
        val original = repository.preferences.first().settings
        assertEquals(1f, original.playbackRate)
        repository.settings { original.updateSource { source -> source.copy(playbackRate = 2.5f) } }
        val restored = TtsRepository(store).preferences.first().settings
        assertEquals(2.5f, restored.playbackRate)
        assertEquals(.5f, restored.rate)
    }

    @Test fun outOfRangePlaybackRateIsClampedBeforeReachingPlayersOrUi() = runTest {
        val key = stringPreferencesKey("preferences")
        for ((value, expected) in listOf(-10 to .5f, 10 to 3f)) {
            val repository = TtsRepository(MemoryStore(preferencesOf(key to """{"settings":{"playbackRate":$value}}""")))
            assertEquals(expected, repository.preferences.first().settings.playbackRate)
        }
    }

    @Test fun playbackRateIsBoundedAndNonFiniteValuesResetToNormal() = runTest {
        val repository = TtsRepository(MemoryStore(preferencesOf()))
        for ((rate, expected) in listOf(-1f to .5f, .5f to .5f, 1.75f to 1.75f, 3f to 3f, 10f to 3f,
            Float.NaN to 1f, Float.POSITIVE_INFINITY to 1f)) {
            repository.settings { TtsSettings().updateSource { it.copy(playbackRate = rate) } }
            assertEquals(expected, repository.preferences.first().settings.playbackRate)
        }
    }

    @Test fun prefetchDefaultsToFiveAndConfiguredCountSurvivesReload() = runTest {
        val store = MemoryStore(preferencesOf())
        val repository = TtsRepository(store)
        repository.settings { it.withRate(1.5f) }
        val initial = repository.preferences.first().settings
        assertEquals(5, initial.prefetchSentences)
        repository.settings { initial.updateSource { source -> source.copy(prefetchSentences = 6) } }
        val restored = TtsRepository(store).preferences.first().settings
        assertEquals(6, restored.prefetchSentences)
        assertEquals(1.5f, restored.rate)
    }

    @Test fun pausesStayWithinTheRangesAvailableInTheControls() = runTest {
        val repository = TtsRepository(MemoryStore(preferencesOf()))
        repository.settings { it.selectSource(TtsOnlineSource.Azure.id).updateSource { source -> source.copy(sentencePauseMs = 5000) }
            .withOptions(TtsSynthesisOptions(leadingMs = 20000, trailingMs = -50)) }
        val settings = repository.preferences.first().settings
        assertEquals(2000L, settings.sentencePauseMs)
        assertEquals(1000, settings.options().leadingMs)
        assertEquals(-1, settings.options().trailingMs)
    }

    @Test fun savingPrefetchCountClampsToSupportedBounds() = runTest {
        val repository = TtsRepository(MemoryStore(preferencesOf()))
        for ((count, expected) in listOf(-5 to 1, 1 to 1, 6 to 6, 20 to 20, 1000 to 20)) {
            repository.settings { TtsSettings().updateSource { it.copy(prefetchSentences = count) } }
            assertEquals(expected, repository.preferences.first().settings.prefetchSentences)
        }
    }

    @Test fun emptyReplacementRulesSurviveReload() = runTest {
        val store = MemoryStore(preferencesOf())
        val repository = TtsRepository(store)
        val rules = listOf(TtsWord("literal", "注", ""), TtsWord("regex", "[0-9]+", "", "book", regex = true))
        rules.forEach { assertNull(repository.save(it)) }
        assertEquals(rules, TtsRepository(store).preferences.first().words)
    }

    @Test fun scopedReplacementsPreserveTextAndPersistAcrossSettingsEdits() = runTest {
        val key = stringPreferencesKey("preferences")
        val store = MemoryStore(preferencesOf())
        val repository = TtsRepository(store)
        val pronunciation = TtsWord("pronunciation", "東京", "とうきょう", "book")
        val global = TtsWord("global", "――", "。")
        val local = TtsWord("local", "――", " \n、 ", "book")
        listOf(pronunciation, global, local).forEach { assertNull(repository.save(it)) }
        assertEquals(TtsWordError.Duplicate, repository.save(local.copy(id = "duplicate")))
        repository.settings { it.withRate(1.5f) }

        val reloaded = TtsRepository(store).preferences.first()
        assertEquals(listOf(pronunciation, global, local), reloaded.words)
        assertEquals(1.5f, reloaded.settings.rate)
        val sentence = TtsText.chapter(0, "<p>東京――続く。</p>").single()
        assertEquals("とうきょう \n、 続く。", TtsText.spoken(sentence, "book", reloaded.words))
        assertEquals("東京。続く。", TtsText.spoken(sentence, "other", reloaded.words))
        val saved = Json.parseToJsonElement(store.data.value[key]!!).jsonObject.getValue("words").jsonArray
        assertEquals(" \n、 ", saved.last().jsonObject.getValue("reading").jsonPrimitive.content)
        repository.delete(local.id)
        assertEquals("とうきょう。続く。", TtsText.spoken(sentence, "book", repository.preferences.first().words))
    }

    @Test fun literalIsTheDefaultAndRegexEntriesPersistIndependently() = runTest {
        val store = MemoryStore(preferencesOf())
        val repository = TtsRepository(store)
        assertNull(repository.save(TtsWord("literal", "(時)々", "\$1\$1")))
        assertFalse(repository.preferences.first().words.single().regex)
        val regex = TtsWord("new", "(時)々", "\$1\$1", regex = true)
        assertNull(repository.save(regex))
        val restored = TtsRepository(store).preferences.first()
        assertEquals(2, restored.words.size)
        assertEquals("時時", TtsText.spoken(TtsSentence(0, 0, 2, "時々"), null, restored.words))
        assertEquals(TtsWordError.Duplicate, repository.save(regex.copy(id = "duplicate")))
        assertNull(repository.save(regex.copy(id = "book", bookId = "book")))
        assertEquals(TtsWordError.RegexPattern, repository.save(regex.copy(id = "invalid", surface = "[")))
        assertEquals(3, repository.preferences.first().words.size)
    }

}
