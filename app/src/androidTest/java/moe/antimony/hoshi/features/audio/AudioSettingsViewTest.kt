package moe.antimony.hoshi.features.audio

import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import moe.antimony.hoshi.LocalHoshiUiDependencies
import moe.antimony.hoshi.MainActivity
import moe.antimony.hoshi.R
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AudioSettingsViewTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun backgroundAudioRowShowsCurrentModeAndOpensAllChoices() {
        showAudioSettings()
        val label = composeRule.activity.getString(R.string.audio_background_audio)
        val modes = listOf(R.string.audio_playback_interrupt, R.string.audio_playback_duck, R.string.audio_playback_mix)
            .map { composeRule.activity.getString(it) }
        composeRule.waitUntil(5_000) { composeRule.onAllNodes(hasText(label)).fetchSemanticsNodes().isNotEmpty() }
        val row = composeRule.onNodeWithText(label)
        val current = modes.single { hasText(it).matches(row.fetchSemanticsNode()) }
        row.performTouchInput { click(percentOffset(.94f, .5f)) }
        modes.forEach { mode ->
            composeRule.onNode(hasText(mode) and hasAnyAncestor(isPopup())).assertIsDisplayed()
        }
        composeRule.onNode(hasText(current) and hasAnyAncestor(isPopup())).assertIsSelected()
    }

    @Test
    fun addSourceRequiresBothFieldsAndCancelDiscardsDraft() {
        showAudioSettings()
        val addSource = hasClickAction() and hasText(composeRule.activity.getString(R.string.audio_add_source))
        composeRule.waitUntil(5_000) { composeRule.onAllNodes(addSource).fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNode(addSource).performClick()

        val save = composeRule.onNodeWithText(composeRule.activity.getString(R.string.action_save))
        save.assertIsNotEnabled()
        composeRule.onNode(hasSetTextAction() and hasText(composeRule.activity.getString(R.string.audio_name)))
            .performTextInput("Test audio source")
        save.assertIsNotEnabled()
        composeRule.onNode(hasSetTextAction() and hasText(composeRule.activity.getString(R.string.audio_url)))
            .performTextInput("https://example.invalid/audio?term={term}&reading={reading}")
        save.assertIsEnabled()

        composeRule.onNodeWithText(composeRule.activity.getString(R.string.action_cancel)).performClick()
        save.assertDoesNotExist()
        composeRule.onNode(addSource).performClick()
        save.assertIsNotEnabled()
        composeRule.onNodeWithText("Test audio source").assertDoesNotExist()
    }

    private fun showAudioSettings() {
        composeRule.activityRule.scenario.onActivity { activity ->
            activity.setContent {
                CompositionLocalProvider(LocalHoshiUiDependencies provides activity.uiDependencies) {
                    HoshiReaderTheme { AudioSettingsView(onClose = {}) }
                }
            }
        }
    }
}
