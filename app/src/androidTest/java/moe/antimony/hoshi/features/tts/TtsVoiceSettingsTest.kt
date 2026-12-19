package moe.antimony.hoshi.features.tts

import androidx.compose.foundation.layout.height
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.compose.ui.unit.dp
import moe.antimony.hoshi.R
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Stateless UI fixtures: no device preferences, credentials, audio or network. */
@RunWith(AndroidJUnit4::class)
class TtsVoiceSettingsTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private fun text(id: Int) = context.getString(id)
    private fun voiceStatus(status: Int) = context.getString(R.string.tts_voice_status, text(R.string.tts_voice), text(status))

    @Test fun previewRemainsVisibleWhileExpandedParametersScroll() {
        var starts = 0
        compose.setContent {
            HoshiReaderTheme(darkTheme = false, dynamicColor = false) {
                TtsVoiceSettings(TtsSettings().selectSource(TtsOnlineSource.Azure.id), null, emptyList(), false,
                    TtsPreviewState.Idle, null, {}, { starts++ }, {}, {}, {}, { _, _ -> }, {}, Modifier.height(360.dp))
            }
        }
        val preview = compose.onNodeWithText(text(R.string.tts_preview_voice)).assertIsDisplayed()
        val position = preview.fetchSemanticsNode().boundsInRoot
        compose.onNodeWithText(text(R.string.tts_output_format)).performScrollTo().assertIsDisplayed()
        preview.assertIsDisplayed().performClick()
        assertEquals(position, preview.fetchSemanticsNode().boundsInRoot)
        compose.onNodeWithText(text(R.string.tts_source)).performScrollTo().assertIsDisplayed()
        preview.assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(2, starts) }
    }

    @Test fun customFormatSelectionPreservesOtherServersAndVoice() {
        val first = TtsCustomSource("custom:first", "Local", TtsCustomProtocol.Vits, "http://127.0.0.1:8080")
        val other = first.copy(id = "custom:other", name = "Other")
        val settings = mutableStateOf(TtsSettings(customSources = listOf(first, other)).selectSource(first.id)
            .withVoice("VITS:3").withOptions(TtsSynthesisOptions(format = TtsAudioFormat.Wav)))
        compose.setContent {
            HoshiReaderTheme(darkTheme = false, dynamicColor = false) {
                TtsVoiceSettings(settings.value, null, emptyList(), false, TtsPreviewState.Idle, null,
                    { update -> settings.value = update(settings.value) }, {}, {}, {}, {}, { _, _ -> }, {})
            }
        }
        compose.onNodeWithText(text(R.string.tts_output_format)).performScrollTo().performClick()
        compose.onNodeWithText(text(R.string.tts_format_mp3)).performClick()
        compose.runOnIdle {
            assertEquals(TtsAudioFormat.Mp3, settings.value.options().format)
            assertEquals(other, settings.value.customSources.last())
            assertEquals("VITS:3", settings.value.voice)
        }
    }

    @Test fun einkCatalogLoadingUsesReadableStatusInThePanelAndVoicePicker() {
        val picker = mutableStateOf(false)
        compose.setContent {
            HoshiReaderTheme(darkTheme = false, eInkMode = true, dynamicColor = false) {
                if (picker.value) TtsVoicePicker("Fixture", emptyList(), "", true, null, {}, {}, {}, {})
                else TtsVoiceSettings(TtsSettings().selectSource(TtsOnlineSource.Edge.id), null, emptyList(), true,
                    TtsPreviewState.Idle, null, {}, {}, {}, {}, {}, { _, _ -> }, {})
            }
        }
        compose.onNodeWithText(text(R.string.tts_loading_voices)).assertIsDisplayed()
        compose.runOnIdle { picker.value = true }
        compose.onNodeWithText(text(R.string.tts_loading_voices)).assertIsDisplayed()
        compose.onAllNodes(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.ProgressBarRangeInfo,
            androidx.compose.ui.semantics.ProgressBarRangeInfo.Indeterminate)).assertCountEquals(0)
    }

    @Test fun playbackSpeedRemainsIndependentOfTwoStateEngineRate() {
        val settings = mutableStateOf(TtsSettings().selectSource(TtsOnlineSource.GoogleTranslate.id).withRate(.5f))
        compose.setContent {
            HoshiReaderTheme(darkTheme = false, dynamicColor = false) {
                TtsVoiceSettings(settings.value, null, emptyList(), false, TtsPreviewState.Idle, null,
                    { update -> settings.value = update(settings.value) }, {}, {}, {}, {}, { _, _ -> }, {})
            }
        }
        compose.onNodeWithText(text(R.string.tts_rate_label)).assertExists()
        compose.onNodeWithText(text(R.string.tts_playback_rate)).assertExists()
        val slider = compose.onNode(SemanticsMatcher("Hoshi playback speed range") {
            it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ProgressBarRangeInfo)?.range == ttsPlaybackRateRange
        })
        slider.performScrollTo().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress) { it(3f) }
        compose.runOnIdle { assertEquals(3f, settings.value.playbackRate); assertEquals(.5f, settings.value.rate) }
        slider.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress) { it(.5f) }
        compose.runOnIdle { assertEquals(.5f, settings.value.playbackRate); assertEquals(.5f, settings.value.rate) }
    }

    @Test fun providerPickerGroupsInstalledThirdPartyAndOnlineSourcesAndPreservesSelectionIds() {
        val settings = mutableStateOf(TtsSettings().selectSource(TtsOnlineSource.Edge.id).withVoice("ja-JP-NanamiNeural"))
        compose.setContent {
            HoshiReaderTheme(darkTheme = false, dynamicColor = false) {
                TtsVoiceSettings(settings.value, TtsCatalog(settings.value.engine, listOf(TtsVoiceInfo("ja-JP-NanamiNeural", true))),
                    listOf(TtsEngineInfo("third.party", "Third party engine")), false, TtsPreviewState.Idle, null,
                    { update -> settings.value = update(settings.value) }, {}, {}, {}, {}, { _, _ -> }, {})
            }
        }
        compose.onNodeWithText(text(R.string.tts_source)).assertExists()
        compose.onNodeWithText(voiceStatus(R.string.tts_online)).assertExists()
        compose.onNodeWithText("ja-JP-NanamiNeural").assertExists()
        compose.onNodeWithText(text(R.string.tts_source_edge)).performClick()
        compose.onNodeWithText(text(R.string.tts_choose_source)).assertExists()
        compose.onNodeWithText(text(R.string.tts_group_device)).assertExists()
        compose.onNodeWithText("Third party engine").assertExists()
        compose.onNodeWithText(text(R.string.tts_source_microsoft_translator)).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(TtsOnlineSource.MicrosoftTranslator.id, settings.value.engine); assertEquals("", settings.value.voice) }
    }

    @Test fun largeVoiceListSelectsRawIdentifierAndRetainsUnknownSavedVoice() {
        var selected = ""
        val namedVoice = TtsVoiceInfo("zh-CN-XiaochenNeural", true, label = "晓辰")
        val voices = (1..399).map { TtsVoiceInfo("custom-voice-$it", true) } + namedVoice
        compose.setContent {
            HoshiReaderTheme(darkTheme = true, dynamicColor = false) {
                TtsVoicePicker("Fixture source", voices, "saved-voice-not-in-catalog", false, null,
                    onSelected = { selected = it }, onPreviewVoice = {}, onRefresh = {}, onDismiss = {})
            }
        }
        compose.onNodeWithText("saved-voice-not-in-catalog").assertExists()
        compose.onNodeWithText(text(R.string.tts_system_default)).assertExists()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(namedVoice.label))
        compose.onNodeWithText(text(R.string.tts_refresh_voices)).assertIsDisplayed()
        compose.onNodeWithText(namedVoice.id).assertIsDisplayed()
        compose.onNodeWithText(namedVoice.label).performClick()
        compose.runOnIdle { assertEquals(namedVoice.id, selected) }
    }

    @Test fun installedVoiceSelectionUpdatesItsNetworkRequirement() {
        val settings = mutableStateOf(TtsSettings().selectSource("fixture.engine").withVoice("offline-voice"))
        val voices = listOf(TtsVoiceInfo("offline-voice", false), TtsVoiceInfo("online-voice", true))
        compose.setContent {
            HoshiReaderTheme(darkTheme = false, dynamicColor = false) {
                TtsVoiceSettings(settings.value, TtsCatalog("fixture.engine", voices),
                    listOf(TtsEngineInfo("fixture.engine", "Fixture engine")), false, TtsPreviewState.Idle, null,
                    { update -> settings.value = update(settings.value) }, {}, {}, {}, {}, { _, _ -> }, {})
            }
        }
        compose.onNodeWithText(text(R.string.tts_source)).assertExists()
        compose.onNodeWithText(voiceStatus(R.string.tts_offline)).assertExists()
        compose.onNodeWithText("offline-voice").performClick()
        compose.onNodeWithText("online-voice").performClick()
        compose.onNodeWithText(voiceStatus(R.string.tts_online)).assertExists()
        compose.runOnIdle { assertEquals("online-voice", settings.value.voice) }
        compose.onNodeWithText("online-voice").performClick()
        compose.onNodeWithText(text(R.string.tts_system_default)).performClick()
        compose.onNodeWithText(voiceStatus(R.string.tts_offline)).assertExists()
        compose.runOnIdle { settings.value = settings.value.withVoice("unknown-saved-voice") }
        compose.onNodeWithText(text(R.string.tts_voice)).assertExists()
        compose.onNodeWithText("unknown-saved-voice").assertExists()
    }

    @Test fun previewButtonCanCancelPreparationAndStopPlayback() {
        val preview = mutableStateOf(TtsPreviewState.Preparing)
        var stops = 0
        var starts = 0
        compose.setContent {
            HoshiReaderTheme(darkTheme = false, eInkMode = true, dynamicColor = false) {
                TtsVoiceSettings(TtsSettings(), null, emptyList(), preview.value == TtsPreviewState.Preparing, preview.value, null,
                    {}, { starts++ }, {}, { stops++ }, {}, { _, _ -> }, {})
            }
        }
        compose.onNodeWithText(text(R.string.tts_stop_preview)).assertIsEnabled().performClick()
        compose.runOnIdle { preview.value = TtsPreviewState.Playing }
        compose.onNodeWithText(text(R.string.tts_stop_preview)).performClick()
        compose.runOnIdle { preview.value = TtsPreviewState.Idle }
        compose.onNodeWithText(text(R.string.tts_preview_voice)).performClick()
        compose.runOnIdle { assertEquals(2, stops); assertEquals(1, starts) }
    }

    @Test fun cloudConfigurationActionDoesNotSelectOrChangeThatSource() {
        var selected: String? = null
        var configured: TtsOnlineSource? = null
        compose.setContent {
            HoshiReaderTheme(darkTheme = false, dynamicColor = false) {
                TtsProviderPicker(listOf(TtsSourceChoice(TtsOnlineSource.Azure.id, "Azure TTS", TtsSourceGroup.Cloud)),
                    TtsOnlineSource.Edge.id, { selected = it }, { configured = it }, {}, {})
            }
        }
        compose.onNode(hasClickAction() and hasAnyAncestor(hasText("Azure TTS"))).performClick()
        compose.runOnIdle { assertEquals(TtsOnlineSource.Azure, configured); assertNull(selected) }
    }
}
