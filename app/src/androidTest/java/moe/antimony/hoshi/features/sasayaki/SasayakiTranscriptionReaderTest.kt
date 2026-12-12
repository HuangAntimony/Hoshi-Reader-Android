package moe.antimony.hoshi.features.sasayaki

import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import moe.antimony.hoshi.R
import moe.antimony.hoshi.epub.BookWorkRegistry
import moe.antimony.hoshi.epub.SasayakiMatchData
import moe.antimony.hoshi.epub.SasayakiPlaybackData
import moe.antimony.hoshi.features.reader.ReaderSheetTabPager
import moe.antimony.hoshi.features.reader.rememberReaderSheetPager
import moe.antimony.hoshi.features.sasayaki.transcription.SasayakiTranscriptionBackend
import moe.antimony.hoshi.features.sasayaki.transcription.SasayakiTranscriptionBatch
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SasayakiTranscriptionReaderTest {
    @get:Rule val compose = createComposeRule()

    @Test fun sourceTabsSwitchOnTapAndLeaveSwipesToTheAudiobookPages() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val mode = mutableStateOf(SasayakiTranscriptionUiState().mode)
        val page = mutableStateOf(SasayakiSheetTab.Resources)
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                HoshiReaderTheme {
                    val tabs = SasayakiSheetTab.entries
                    val pager = rememberReaderSheetPager(tabs, page.value) { page.value = it }
                    Column(Modifier.fillMaxSize()) {
                        ReaderSheetTabPager(tabs, pager, { it.labelRes }) { tab ->
                            if (tab == SasayakiSheetTab.Resources) {
                                SasayakiMatchModeControl(
                                    mode.value, enabled = true, onSelected = { mode.value = it },
                                    modifier = Modifier.testTag("match-source-tabs"),
                                )
                            }
                        }
                    }
                }
            }
        }

        val transcription = compose.onNodeWithText(context.getString(R.string.sasayaki_transcription))
        val subtitles = compose.onNodeWithText(context.getString(R.string.sasayaki_match_source_subtitles))
        assertTrue(transcription.fetchSemanticsNode().boundsInRoot.right <= subtitles.fetchSemanticsNode().boundsInRoot.left)
        transcription.assertIsSelected()
        subtitles.assertIsNotSelected().performClick().assertIsSelected()
        transcription.assertIsNotSelected()
        compose.runOnIdle { assertEquals(SasayakiSheetTab.Resources, page.value) }
        compose.onNodeWithTag("match-source-tabs").performTouchInput { swipeLeft() }
        compose.runOnIdle {
            assertEquals(SasayakiSheetTab.Chapters, page.value)
            assertEquals(SasayakiMatchMode.Subtitles, mode.value)
        }
        compose.onNodeWithText(context.getString(R.string.sasayaki_tab_resources)).performClick()
        subtitles.assertIsSelected()
    }

    @Test fun transcriptionRemainingTimeShowsSubMinuteLabelInBothLanguages() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val locale = mutableStateOf(Locale.ENGLISH)
        val state = mutableStateOf(SasayakiTranscriptionUiState(stage = SasayakiTranscriptionStage.Transcribing))
        compose.setContent {
            val configuration = Configuration(context.resources.configuration).apply { setLocale(locale.value) }
            val resources = context.createConfigurationContext(configuration).resources
            CompositionLocalProvider(LocalResources provides resources) {
                HoshiReaderTheme {
                    SasayakiTranscriptionSection(
                        state = state.value, enabled = true,
                        preset = SasayakiTranscriptionPreset.Balanced, onPresetChange = {},
                        onStart = {}, onPause = {}, onConfirmDownload = {},
                        onRequestClear = {}, onDismissClear = {}, onConfirmClear = {},
                    )
                }
            }
        }

        fun setRemaining(seconds: Double?, stage: SasayakiTranscriptionStage = SasayakiTranscriptionStage.Transcribing) {
            compose.runOnIdle { state.value = state.value.copy(remainingSeconds = seconds, stage = stage) }
        }

        setRemaining(60.0)
        compose.onNodeWithText("About 1 min left").assertIsDisplayed()
        setRemaining(60.01)
        compose.onNodeWithText("About 2 min left").assertIsDisplayed()
        for (seconds in listOf(59.99, 0.0)) {
            setRemaining(seconds)
            compose.onNodeWithText("Less than 1 min left").assertIsDisplayed()
        }

        for (seconds in listOf(null, -1.0, Double.NaN, Double.POSITIVE_INFINITY)) {
            setRemaining(seconds)
            compose.onNodeWithText(" min left", substring = true).assertDoesNotExist()
        }
        setRemaining(30.0, SasayakiTranscriptionStage.Aligning)
        compose.onNodeWithText(" min left", substring = true).assertDoesNotExist()

        setRemaining(30.0)
        compose.runOnIdle { locale.value = Locale.SIMPLIFIED_CHINESE }
        compose.onNodeWithText("剩余不到 1 分钟").assertIsDisplayed()
    }

    @Test fun sourceBecomesReadyAndTaskContinuesAcrossClosingAndReopeningControls() = withReader { reader ->
        compose.onNodeWithText(reader.text(R.string.sasayaki_transcription_start)).assertIsNotEnabled()
        compose.onNodeWithText(reader.text(R.string.action_open)).assertDoesNotExist()
        compose.runOnIdle { reader.playback.value = SasayakiPlaybackData(0.0, audioUri = "content://test/audiobook") }
        compose.waitUntil { reader.model.uiState.value.canStart }
        compose.onNodeWithText(reader.text(R.string.sasayaki_transcription_start)).assertIsEnabled().performClick()
        compose.waitUntil { reader.backend.runs == 1 }
        compose.runOnIdle { reader.visible.value = false }
        reader.batch(10.0)
        compose.waitUntil { reader.model.uiState.value.through == 10.0 && reader.matches.size == 1 }
        assertTrue("Matches arrive before pausing, with the controls sheet closed", reader.model.uiState.value.canPause)
        assertTrue(reader.repository.savedMatches.isEmpty())
        compose.runOnIdle {
            val remote = SasayakiMatchData(emptyList(), 3)
            assertEquals(reader.matches.last(), reader.model.matchForReader(reader.root, remote))
        }
        compose.runOnIdle { reader.visible.value = true }
        compose.onAllNodes(hasText("0:00:10 / 0:01:40", substring = true)).assertCountEquals(1)
        compose.onNodeWithText(reader.text(R.string.sasayaki_transcription_pause)).assertIsEnabled().performClick()
        compose.waitUntil { reader.model.uiState.value.canStart }
        assertEquals(listOf(reader.matches.last()), reader.repository.savedMatches)
        compose.onNodeWithText(reader.text(R.string.sasayaki_transcription_resume)).assertIsEnabled().performClick()
        compose.waitUntil { reader.backend.runs == 2 }
        assertEquals(10.0, reader.backend.resumedFrom, 0.0)
        compose.runOnIdle { reader.visible.value = false }
        reader.batch(100.0)
        reader.backend.batches.close()
        compose.waitUntil { reader.matches.size == 2 }
        compose.runOnIdle { reader.visible.value = true }
        compose.onNodeWithText(reader.text(R.string.sasayaki_transcription_realign)).assertIsEnabled()
        assertFalse(reader.model.uiState.value.controlsLocked)
    }

    @Test fun clearRequiresConfirmationAndKeepsTheTranscriptOnCancel() = withReader { reader ->
        compose.runOnIdle { reader.playback.value = SasayakiPlaybackData(0.0, audioUri = "content://test/audiobook") }
        compose.waitUntil { reader.model.uiState.value.canStart }
        compose.onNodeWithText(reader.text(R.string.sasayaki_transcription_start)).performClick()
        compose.waitUntil { reader.backend.runs == 1 }
        reader.batch(100.0)
        reader.backend.batches.close()
        compose.waitUntil { reader.model.uiState.value.run { hasTranscript && !controlsLocked } }
        val request = compose.onNodeWithText(reader.text(R.string.sasayaki_transcription_clear))
        request.performClick()
        compose.onNodeWithText(reader.text(R.string.action_cancel)).performClick()
        compose.runOnIdle { assertTrue(reader.repository.saved != null) }
        request.performClick()
        compose.onNodeWithText(reader.text(R.string.action_clear)).performClick()
        compose.waitUntil { !reader.model.uiState.value.hasTranscript }
        compose.runOnIdle { assertTrue(reader.repository.saved == null) }
    }

    @Test fun backgroundingDoesNotPauseAndReturningShowsCurrentProgress() = withReader { reader ->
        compose.runOnIdle { reader.playback.value = SasayakiPlaybackData(0.0, audioUri = "content://test/audiobook") }
        compose.waitUntil { reader.model.uiState.value.canStart }
        compose.onNodeWithText(reader.text(R.string.sasayaki_transcription_start)).performClick()
        reader.batch(10.0)
        compose.waitUntil { reader.model.uiState.value.through == 10.0 }
        compose.runOnIdle { reader.lifecycle.registry.currentState = Lifecycle.State.CREATED }
        compose.runOnIdle { assertTrue(reader.model.uiState.value.running) }
        reader.batch(30.0)
        compose.waitUntil { reader.model.uiState.value.through == 30.0 }
        compose.runOnIdle { reader.lifecycle.registry.currentState = Lifecycle.State.RESUMED }
        compose.onAllNodes(hasText("0:00:30 / 0:01:40", substring = true)).assertCountEquals(1)
        compose.onNodeWithText(reader.text(R.string.sasayaki_transcription_pause)).assertIsEnabled().performClick()
        compose.waitUntil { reader.model.uiState.value.canStart }
        assertEquals(30.0, reader.repository.saved!!.through, 0.0)
        compose.onNodeWithText(reader.text(R.string.sasayaki_transcription_resume)).assertIsEnabled()
        compose.runOnIdle { reader.playback.value = null }
        compose.waitUntil { !reader.model.uiState.value.hasSource }
        compose.onNodeWithText(reader.text(R.string.sasayaki_transcription_start)).assertIsNotEnabled()
    }

    @Test fun modelDownloadDialogAppearsOnDemandAndCancelOrBackgroundingDoesNotDownload() = withReader { reader ->
        compose.runOnIdle {
            reader.backend.needsDownload = true
            reader.playback.value = SasayakiPlaybackData(0.0, audioUri = "content://test/audiobook")
        }
        compose.waitUntil { reader.model.uiState.value.canStart }
        compose.onNodeWithText("MiB", substring = true).assertDoesNotExist()
        compose.onNodeWithText(reader.text(R.string.sasayaki_transcription_start)).performClick()
        compose.onNodeWithText(reader.text(R.string.sasayaki_transcription_download_title)).assertExists()
        compose.onNodeWithText("154 MiB", substring = true).assertExists()
        assertEquals(0, reader.backend.downloads)
        compose.onNode(hasText(reader.text(R.string.action_cancel)) and hasAnyAncestor(isDialog())).performClick()
        compose.waitUntil { reader.model.uiState.value.canStart }
        assertNull(reader.repository.saved)
        compose.onNodeWithText(reader.text(R.string.sasayaki_transcription_start)).performClick()
        compose.onNodeWithText(reader.text(R.string.sasayaki_transcription_download_title)).assertExists()
        compose.runOnIdle { reader.lifecycle.registry.currentState = Lifecycle.State.CREATED }
        compose.runOnIdle {
            assertEquals(SasayakiTranscriptionStage.AwaitingDownload, reader.coordinator.state.value.stage)
            assertEquals(0, reader.backend.downloads)
        }
        compose.runOnIdle { reader.lifecycle.registry.currentState = Lifecycle.State.RESUMED }
        compose.onNodeWithText(reader.text(R.string.sasayaki_transcription_download_title)).assertExists()
        compose.onNode(hasText(reader.text(R.string.action_cancel)) and hasAnyAncestor(isDialog())).performClick()
        compose.waitUntil { reader.model.uiState.value.canStart }
        assertEquals(0, reader.backend.downloads)
        assertNull(reader.repository.saved)
        compose.onNodeWithText(reader.text(R.string.sasayaki_transcription_start)).performClick()
        compose.onNodeWithText(reader.text(R.string.sasayaki_transcription_download_action)).performClick()
        compose.waitUntil { reader.backend.downloads == 1 }
        compose.onNodeWithText("MiB", substring = true).assertDoesNotExist()
        reader.batch(10.0)
        compose.waitUntil { reader.model.uiState.value.through == 10.0 }
        compose.onNodeWithText(reader.text(R.string.sasayaki_transcription_pause)).performClick()
        compose.waitUntil { reader.model.uiState.value.canStart }
        compose.onAllNodes(hasText("0:00:10 / 0:01:40", substring = true)).assertCountEquals(1)
        compose.onNodeWithText(reader.text(R.string.sasayaki_transcription_resume)).performClick()
        compose.waitUntil { reader.backend.runs == 4 }
        compose.onNodeWithText(reader.text(R.string.sasayaki_transcription_download_title)).assertDoesNotExist()
        assertEquals(1, reader.backend.downloads)
    }

    @Test fun presetSelectionIsLockedWhileRunningAndResumeUsesTheNewPreset() = withReader { reader ->
        compose.runOnIdle { reader.playback.value = SasayakiPlaybackData(0.0, audioUri = "content://test/audiobook") }
        compose.waitUntil { reader.model.uiState.value.canStart }
        compose.onNodeWithText(reader.text(R.string.sasayaki_transcription_performance)).assertExists()
        compose.onNodeWithText(reader.text(R.string.sasayaki_transcription_fast)).performClick()
        compose.onNodeWithText(reader.text(R.string.sasayaki_transcription_fast_description)).assertExists()
        compose.onNodeWithText(reader.text(R.string.sasayaki_transcription_start)).performClick()
        compose.waitUntil { reader.backend.runs == 1 }
        assertEquals(3, reader.backend.parallelism)
        compose.onNodeWithText(reader.text(R.string.sasayaki_transcription_light)).assertIsNotEnabled()
        reader.batch(10.0)
        compose.waitUntil { reader.model.uiState.value.through == 10.0 }
        compose.runOnIdle { reader.visible.value = false }
        compose.runOnIdle { reader.visible.value = true }
        compose.onNodeWithText(reader.text(R.string.sasayaki_transcription_fast_description)).assertExists()
        compose.onNodeWithText(reader.text(R.string.sasayaki_transcription_pause)).performClick()
        compose.waitUntil { reader.model.uiState.value.canStart }
        compose.onNodeWithText(reader.text(R.string.sasayaki_transcription_light)).assertIsEnabled().performClick()
        compose.onNodeWithText(reader.text(R.string.sasayaki_transcription_resume)).performClick()
        compose.waitUntil { reader.backend.runs == 2 }
        assertEquals(1, reader.backend.parallelism)
        assertEquals(10.0, reader.backend.resumedFrom, 0.0)
    }

    private fun withReader(test: (Reader) -> Unit) {
        val reader = Reader()
        try {
            compose.runOnIdle { reader.lifecycle.registry.currentState = Lifecycle.State.RESUMED }
            compose.setContent {
                CompositionLocalProvider(LocalLifecycleOwner provides reader.lifecycle) {
                    val state = rememberSasayakiTranscriptionState(
                        reader.root, reader.audioRepository, reader.playback.value, reader.model, reader.matches::add,
                    )
                    HoshiReaderTheme {
                        if (reader.visible.value) {
                            SasayakiTranscriptionSection(
                                state = state, enabled = true,
                                preset = reader.preset.value, onPresetChange = { reader.preset.value = it },
                                onStart = { reader.model.start(reader.preset.value) }, onPause = reader.model::pause,
                                onConfirmDownload = reader.model::confirmDownload,
                                onRequestClear = reader.model::requestClear, onDismissClear = reader.model::dismissClear,
                                onConfirmClear = reader.model::confirmClear,
                            )
                        }
                    }
                }
            }
            test(reader)
        } finally {
            compose.runOnIdle { reader.model.pause() }
            compose.waitUntil { !reader.model.uiState.value.running }
            reader.scope.cancel()
            reader.root.deleteRecursively()
        }
    }

    private class Reader {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val root = File(context.cacheDir, "transcription-reader-${System.nanoTime()}").apply { mkdirs() }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val repository = MemoryRepository()
        val backend = Backend()
        val coordinator = SasayakiTranscriptionCoordinator(backend, repository, BookWorkRegistry(), scope, Dispatchers.Main.immediate)
        val model = SasayakiTranscriptionViewModel(coordinator, repository, scope)
        val audioRepository = SasayakiAudioRepository(root)
        val playback = mutableStateOf<SasayakiPlaybackData?>(null)
        val visible = mutableStateOf(true)
        val preset = mutableStateOf(SasayakiTranscriptionPreset.Balanced)
        val matches = mutableListOf<SasayakiMatchData>()
        val lifecycle = ReaderLifecycle()
        fun text(id: Int) = context.getString(id)
        fun batch(through: Double) {
            backend.batches.trySend(SasayakiTranscriptionBatch(listOf(SasayakiToken("本文", through - 2, through - 1)), through)).getOrThrow()
        }
    }

    private class ReaderLifecycle : LifecycleOwner {
        val registry = LifecycleRegistry(this)
        override val lifecycle get() = registry
    }

    private class Backend : SasayakiTranscriptionBackend {
        val batches = Channel<SasayakiTranscriptionBatch>(Channel.UNLIMITED)
        @Volatile var runs = 0
        @Volatile var parallelism = 0
        @Volatile var resumedFrom = 0.0
        @Volatile var needsDownload = false
        @Volatile var downloads = 0
        override suspend fun duration(source: String) = 100.0
        override suspend fun transcribe(source: String, from: Double, onDownloadRequired: suspend (Long) -> Unit, onDownload: suspend (Double) -> Unit, onBatch: suspend (SasayakiTranscriptionBatch) -> Unit, parallelism: Int) {
            resumedFrom = from
            this.parallelism = parallelism
            runs++
            if (needsDownload) {
                onDownloadRequired(161_016_054)
                downloads++
                onDownload(0.5)
                needsDownload = false
                onDownload(1.0)
            }
            for (batch in batches) onBatch(batch)
        }
    }

    private class MemoryRepository : SasayakiTranscriptionRepository {
        var saved: SasayakiTranscript? = null
        override suspend fun load(root: File) = saved
        override suspend fun save(root: File, transcript: SasayakiTranscript) { saved = transcript }
        val savedMatches = mutableListOf<SasayakiMatchData>()
        override suspend fun saveMatch(root: File, match: SasayakiMatchData) { savedMatches += match }
        override suspend fun clear(root: File) { saved = null }
        override suspend fun openAlignment(root: File) = SasayakiTranscriptionAlignment { _ -> SasayakiMatchData(emptyList(), 0) }
    }
}
