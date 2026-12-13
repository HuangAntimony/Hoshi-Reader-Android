package moe.antimony.hoshi.features.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.test.platform.app.InstrumentationRegistry
import moe.antimony.hoshi.R
import moe.antimony.hoshi.features.anki.AnkiDeck
import moe.antimony.hoshi.features.anki.AnkiFormatIcon
import moe.antimony.hoshi.features.anki.AnkiFormatIconRow
import moe.antimony.hoshi.features.anki.AnkiNoteType
import moe.antimony.hoshi.features.anki.AnkiQueueDestination
import moe.antimony.hoshi.features.anki.AnkiQueueScreen
import moe.antimony.hoshi.features.anki.AnkiQueueUiState
import moe.antimony.hoshi.features.anki.AnkiQueuedNote
import moe.antimony.hoshi.features.reader.ReaderColorPickerDialog
import moe.antimony.hoshi.features.reader.ReaderColorSettingRow
import moe.antimony.hoshi.features.sasayaki.SasayakiReaderSkipButtonAction
import moe.antimony.hoshi.features.sasayaki.SasayakiSettings
import moe.antimony.hoshi.features.sasayaki.SharedReaderPlaybackSettings
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SettingsActionsTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private fun text(id: Int) = compose.onNodeWithText(context.getString(id))

    @Test fun colorRowShowsHexBelowLabelAndOpensFromEitherEnd() {
        var clicks = 0
        var color by mutableStateOf(0x6687CEEBL)
        compose.setContent {
            HoshiReaderTheme {
                SettingsGroup {
                    ReaderColorSettingRow("Color", color) { clicks++ }
                    SettingsMenuRow(
                        label = "Menu", value = "Value", options = listOf("Value"),
                        isSelected = { true }, itemLabel = { it }, onSelect = {},
                    )
                }
            }
        }
        val row = compose.onNodeWithText("Color")
        val label = compose.onNodeWithText("Color", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val hex = compose.onNodeWithText("#87CEEB66", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue(hex.top >= label.bottom)
        assertEquals(label.left, hex.left, 1f)
        val menu = compose.onNodeWithText("Menu").fetchSemanticsNode().boundsInRoot
        assertEquals(menu.height, row.fetchSemanticsNode().boundsInRoot.height, 1f)
        row.performTouchInput { click(percentOffset(.94f, .5f)) }
        compose.runOnIdle { color = 0xFF87CEEBL }
        compose.onNodeWithText("#87CEEB").assertIsDisplayed()
        row.performTouchInput { click(percentOffset(.1f, .5f)) }
        compose.runOnIdle { assertEquals(2, clicks) }
    }

    @Test fun colorSlidersUpdateTheHexDraftAndSaveAllFourChannels() {
        var saved: Long? = null
        compose.setContent {
            HoshiReaderTheme {
                ReaderColorPickerDialog(
                    title = "Color", initialColor = 0x6687CEEBL, defaultColor = 0xFF000000L,
                    onColorChange = { saved = it }, onDismiss = {},
                )
            }
        }
        fun changeChannel(from: Int, to: Int) {
            compose.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo(from.toFloat(), 0f..255f, 254)))
                .performScrollTo()
                .performSemanticsAction(SemanticsActions.SetProgress) { it(to.toFloat()) }
        }
        changeChannel(0x66, 0x80)
        changeChannel(0x87, 0x01)
        changeChannel(0xCE, 0x02)
        changeChannel(0xEB, 0x03)
        compose.onNodeWithText("#01020380").assertExists()
        compose.runOnIdle { assertEquals(null, saved) }
        text(R.string.action_save).performClick()
        compose.runOnIdle { assertEquals(0x80010203L, saved) }
    }

    @Test fun formatMenuUpdatesTheSelectedIconAndLabel() {
        var icon by mutableStateOf(AnkiFormatIcon.Square)
        compose.setContent {
            HoshiReaderTheme(darkTheme = false, dynamicColor = false) {
                SettingsGroup { AnkiFormatIconRow(icon) { icon = it } }
            }
        }
        text(R.string.anki_icon_square).assertIsDisplayed()
        text(R.string.anki_format_icon).performTouchInput { click(percentOffset(.94f, .5f)) }
        text(R.string.anki_icon_diamond_small).performClick()
        compose.runOnIdle { assertEquals(AnkiFormatIcon.DiamondSmall, icon) }
        text(R.string.anki_icon_square).assertDoesNotExist()
        text(R.string.anki_icon_diamond_small).assertIsDisplayed()
    }

    @Test fun audiobookSkipMenuUpdatesOnlyTheSkipChoice() {
        val initial = SasayakiSettings(showReaderBottomPlaybackControls = false)
        var settings by mutableStateOf(initial)
        compose.setContent {
            HoshiReaderTheme(eInkMode = true) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    SharedReaderPlaybackSettings(
                        settings = settings,
                        onSettingsChange = { settings = it(settings) },
                        onColorRowClick = {},
                        includeAudiobookControls = true,
                    )
                }
            }
        }
        text(R.string.sasayaki_skip_action).performScrollTo().performTouchInput { click(percentOffset(.2f, .5f)) }
        val seconds = compose.onNodeWithText(context.resources.getQuantityString(R.plurals.sasayaki_skip_seconds_format, 15, 15))
        seconds.performClick()
        text(R.string.sasayaki_skip_cue).assertDoesNotExist()
        seconds.assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(initial.copy(readerSkipButtonAction = SasayakiReaderSkipButtonAction.Seconds15), settings)
        }
    }

    @Test fun queueRemovalIsDisabledWhileSendingAndStillRequiresConfirmation() {
        val destination = AnkiQueueDestination("profile", "test")
        val note = AnkiQueuedNote(
            id = "note", destination = destination, addedAtMillis = 1, word = "fixture",
            deck = AnkiDeck(1, "deck"), noteType = AnkiNoteType(2, "basic", listOf("front")),
            fields = mapOf("front" to "fixture"), tags = emptySet(), media = emptyList(),
        )
        var queue by mutableStateOf(AnkiQueueUiState("profile", listOf(note), destination, isSending = true))
        var sends = 0
        val removed = mutableListOf<Pair<String, String>>()
        compose.setContent {
            HoshiReaderTheme {
                AnkiQueueScreen(
                    state = SettingsLoadState.Loaded(queue), removalError = null, onClose = {}, onRetry = {},
                    onSend = { sends++ }, onRemove = { profile, id -> removed += profile to id },
                )
            }
        }
        val remove = compose.onNodeWithContentDescription(context.getString(R.string.anki_queue_remove))
        val send = text(R.string.anki_queue_send_now)
        send.assertIsNotEnabled()
        remove.assertIsNotEnabled()
        text(R.string.anki_queue_remove).assertDoesNotExist()
        compose.runOnIdle { queue = queue.copy(isSending = false) }
        send.performTouchInput { click(percentOffset(.95f, .5f)) }
        compose.runOnIdle { assertEquals(1, sends) }
        remove.performClick()
        text(R.string.action_cancel).performClick()
        compose.runOnIdle { assertTrue(removed.isEmpty()) }
        remove.performClick()
        text(R.string.anki_queue_remove).assertDoesNotExist()
        text(R.string.action_remove).performClick()
        compose.runOnIdle { assertEquals(listOf("profile" to "note"), removed) }
    }
}
