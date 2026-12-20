package moe.antimony.hoshi.features.reader

import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import moe.antimony.hoshi.R
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ReaderBehaviorTest {
    @get:Rule val compose = createComposeRule()

    @Test fun groupsVolumeKeysWithAudioNavigationBeforeReadingAndAppControls() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val initial = ReaderSettings(volumeKeysSeekSasayaki = false)
        var updated = initial
        compose.setContent {
            HoshiReaderTheme(darkTheme = false, dynamicColor = false) {
                CompositionLocalProvider(LocalDensity provides Density(0.5f)) {
                    ReaderBehaviorContent(
                        settings = initial,
                        autoCheckUpdates = true,
                        onSettingsChange = { updated = it(initial) },
                        onAutoCheckUpdatesChange = { error("Unexpected update setting change") },
                        modifier = Modifier.requiredSize(360.dp, 1000.dp),
                    )
                }
            }
        }
        val tops = listOf(
            R.string.reader_behavior_volume_keys,
            R.string.reader_behavior_volume_keys_turn_pages,
            R.string.reader_behavior_volume_keys_navigate_popup_terms,
            R.string.reader_behavior_volume_keys_navigate_library,
            R.string.reader_behavior_volume_keys_seek_sasayaki,
            R.string.reader_behavior_reverse_volume_key_direction,
            R.string.reader_behavior_reading,
            R.string.reader_behavior_exit_reader_on_first_back,
            R.string.reader_behavior_keep_screen_on,
            R.string.reader_behavior_lock_current_orientation,
            R.string.reader_behavior_app,
            R.string.reader_behavior_open_last_read_book_on_launch,
            R.string.reader_behavior_auto_check_updates,
        ).map { compose.onNodeWithText(context.getString(it)).fetchSemanticsNode().boundsInRoot.top }
        assertTrue(tops.zipWithNext().all { (before, after) -> before < after })
        compose.onNodeWithText(context.getString(R.string.reader_behavior_volume_keys_seek_sasayaki))
            .performClick()
        compose.runOnIdle { assertEquals(initial.copy(volumeKeysSeekSasayaki = true), updated) }
        compose.onNodeWithText(context.getString(R.string.reader_behavior_volume_keys_navigate_library)).performClick()
        compose.runOnIdle { assertEquals(initial.copy(volumeKeysNavigateLibrary = true), updated) }
    }
}
