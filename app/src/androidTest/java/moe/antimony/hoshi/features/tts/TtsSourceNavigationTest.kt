package moe.antimony.hoshi.features.tts

import android.view.KeyEvent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import moe.antimony.hoshi.R
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class TtsSourceNavigationTest {
    @get:Rule val compose = createComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private fun label(id: Int) = instrumentation.targetContext.getString(id)
    private fun text(id: Int) = compose.onNodeWithText(label(id))
    private val service = TtsCustomSource("custom:local", name = "Fixture server")
    private var saves = 0
    private var deletes = 0

    private fun showVoice(ink: Boolean = false, failed: Boolean = false) {
        val settings = TtsSettings(customSources = listOf(service)).selectSource(TtsOnlineSource.Edge.id)
        compose.setContent {
            HoshiReaderTheme(eInkMode = ink, dynamicColor = false) {
                TtsVoiceSettings(
                    if (failed) settings.selectSource(service.id) else settings,
                    null, List(12) { TtsEngineInfo("engine-$it", "Engine $it") }, false,
                    TtsPreviewState.Idle, if (failed) TtsFailure.Configuration.toError() else null,
                    onSettings = { error("Configuring a source must not select it") },
                    onPreview = {}, onPreviewVoice = {}, onStopPreview = {}, onRetry = {}, onSystemSettings = {},
                    editorContent = { target, back ->
                        when (target) {
                            is TtsSourceEditor.Cloud -> TtsProviderConfiguration(
                                target.provider, TtsOnlineConfig("eastasia"), { _, _ -> null },
                                { _, _ -> saves++; null }, back, { null },
                            )
                            is TtsSourceEditor.Custom -> TtsCustomSourceEditor(
                                target.source, target.source.id == service.id,
                                { _, _, _ -> null }, { _, _, _ -> saves++; null },
                                { deletes++; null }, { _, _, _ -> emptyList() }, back,
                            )
                        }
                    },
                )
            }
        }
    }

    private fun openPicker() {
        text(R.string.tts_source).performClick()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(label(R.string.tts_add_service)))
    }

    @Test fun backAndSaveRestoreTheSameSourceListPosition() {
        showVoice()
        openPicker()
        val add = text(R.string.tts_add_service)
        val y = add.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top
        val configure = compose.onNode(hasClickAction() and hasAnyAncestor(hasText(label(R.string.tts_source_azure))))
        configure.performClick()
        text(R.string.tts_azure_region).assertIsDisplayed()
        text(R.string.tts_choose_source).assertDoesNotExist()
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        assertEquals(y, add.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top, 1f)
        compose.runOnIdle { assertEquals(0, saves) }
        configure.performClick()
        text(R.string.action_save).performClick()
        assertEquals(y, add.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top, 1f)
        compose.runOnIdle { assertEquals(1, saves) }
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        text(R.string.tts_choose_source).assertDoesNotExist()
    }

    @Test fun addEditAndConfirmedRemovalReturnToPickerInInkMode() {
        showVoice(ink = true)
        openPicker()
        text(R.string.tts_add_service).performClick()
        text(R.string.tts_service_name).assertIsDisplayed()
        text(R.string.tts_delete_service).assertDoesNotExist()
        compose.onNodeWithContentDescription(label(R.string.action_back)).performClick()
        compose.onNode(hasClickAction() and hasAnyAncestor(hasText(service.name))).performClick()
        text(R.string.tts_delete_service).performScrollTo().performClick()
        text(R.string.action_cancel).performClick()
        compose.runOnIdle { assertEquals(0, deletes) }
        text(R.string.tts_delete_service).performClick()
        text(R.string.action_delete).performClick()
        text(R.string.tts_add_service).assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, deletes) }
    }

    @Test fun configuringFromAnErrorReturnsDirectlyToVoice() {
        showVoice(failed = true)
        text(R.string.tts_configure_source).performScrollTo().performClick()
        text(R.string.tts_service_name).assertIsDisplayed()
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        text(R.string.tts_choose_source).assertDoesNotExist()
        text(R.string.tts_service_name).assertDoesNotExist()
        text(R.string.tts_configure_source).assertIsDisplayed()
    }
}
