package moe.antimony.hoshi.features.audio

import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import moe.antimony.hoshi.LocalHoshiUiDependencies
import moe.antimony.hoshi.MainActivity
import moe.antimony.hoshi.R
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AudioSettingsViewTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun backgroundAudioSegmentsUseEqualSize() {
        composeRule.activityRule.scenario.onActivity { activity ->
            activity.setContent {
                CompositionLocalProvider(LocalHoshiUiDependencies provides activity.uiDependencies) {
                    HoshiReaderTheme { AudioSettingsView(onClose = {}) }
                }
            }
        }
        val interrupt = composeRule.activity.getString(R.string.audio_playback_interrupt)
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithText(interrupt).fetchSemanticsNodes().isNotEmpty() }
        val interruptBounds = composeRule.onNodeWithText(interrupt).getUnclippedBoundsInRoot()
        val lowerVolumeBounds = composeRule.onNodeWithText(composeRule.activity.getString(R.string.audio_playback_duck)).getUnclippedBoundsInRoot()
        val keepVolumeBounds = composeRule.onNodeWithText(composeRule.activity.getString(R.string.audio_playback_mix)).getUnclippedBoundsInRoot()

        assertEquals(lowerVolumeBounds.width, interruptBounds.width, 0.5f)
        assertEquals(lowerVolumeBounds.width, keepVolumeBounds.width, 0.5f)
        assertEquals(lowerVolumeBounds.height, interruptBounds.height, 0.5f)
        assertEquals(lowerVolumeBounds.height, keepVolumeBounds.height, 0.5f)
    }

    private val androidx.compose.ui.unit.DpRect.width: Float
        get() = (right - left).value

    private val androidx.compose.ui.unit.DpRect.height: Float
        get() = (bottom - top).value
}
