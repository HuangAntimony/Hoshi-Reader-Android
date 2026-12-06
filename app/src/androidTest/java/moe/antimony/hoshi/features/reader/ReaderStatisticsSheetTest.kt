package moe.antimony.hoshi.features.reader

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import moe.antimony.hoshi.R
import moe.antimony.hoshi.epub.ReadingSession
import moe.antimony.hoshi.epub.ReadingTotal
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReaderStatisticsSheetTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun timeRangeSelectsItsOwnTotalsAndOnlySessionControlsTracking() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var trackingChanges = 0
        compose.setContent {
            var tracking by remember { mutableStateOf(false) }
            var open by remember { mutableStateOf(true) }
            HoshiReaderTheme {
                if (open) ReaderStatisticsSheet(
                    state = ReaderStatisticsState(
                        isTracking = tracking,
                        session = ReadingSession(0, 0, 24, 60.0),
                        today = ReadingTotal(90, 240.0),
                        allTime = ReadingTotal(300, 1_800.0),
                    ),
                    currentCharacter = 24,
                    currentChapterEndCharacter = 36,
                    totalCharacters = 480,
                    onToggleTracking = {
                        tracking = !tracking
                        trackingChanges++
                    },
                    onDismiss = { open = false },
                )
            }
        }
        fun label(res: Int) = compose.onNodeWithText(context.getString(res))
        compose.onNodeWithText("1m 0s").assertIsDisplayed()
        label(R.string.reader_statistics_start).performClick()
        label(R.string.reader_statistics_pause).assertIsDisplayed()
        label(R.string.reader_statistics_today).performClick()
        compose.onNodeWithText("4m 0s").assertIsDisplayed()
        label(R.string.reader_statistics_pause).assertDoesNotExist()
        label(R.string.reader_statistics_all_time).performClick()
        compose.onNodeWithText("30m 0s").assertIsDisplayed()
        label(R.string.reader_statistics_session).performClick()
        label(R.string.reader_statistics_pause).assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, trackingChanges) }
        pressBack()
        label(R.string.reader_statistics).assertDoesNotExist()
    }
}
