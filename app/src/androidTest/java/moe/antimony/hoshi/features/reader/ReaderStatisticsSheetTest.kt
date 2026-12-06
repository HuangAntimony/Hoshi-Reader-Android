package moe.antimony.hoshi.features.reader

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import moe.antimony.hoshi.R
import moe.antimony.hoshi.epub.ReadingSession
import moe.antimony.hoshi.epub.ReadingTotal
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReaderStatisticsSheetTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun scrollsThroughAllThreePeriodsAndTogglesSessionTracking() {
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
        fun action(res: Int) = compose.onNodeWithContentDescription(context.getString(res))
        fun checkValue(text: String) = compose.onNodeWithText(text).performScrollTo().assertIsDisplayed()
        val list = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
        val heading = label(R.string.reader_statistics)
        val halfScreenTop = heading.fetchSemanticsNode().boundsInRoot.top
        list.performTouchInput { swipeUp() }
        heading.performScrollTo()
        assertTrue(heading.fetchSemanticsNode().boundsInRoot.top < halfScreenTop / 2)
        label(R.string.reader_statistics_session).assertIsDisplayed()
        checkValue("1m 0s")
        action(R.string.reader_statistics_start).performScrollTo().performClick()
        action(R.string.reader_statistics_pause).assertIsDisplayed()
        label(R.string.reader_statistics_time_to_finish_chapter).performScrollTo().assertIsDisplayed()
        label(R.string.reader_statistics_time_to_finish_book).performScrollTo().assertIsDisplayed()
        label(R.string.reader_statistics_today).performScrollTo().assertIsDisplayed()
        checkValue("4m 0s")
        checkValue("90")
        label(R.string.reader_statistics_all_time).performScrollTo().assertIsDisplayed()
        checkValue("30m 0s")
        checkValue("300")
        action(R.string.reader_statistics_pause).performScrollTo().assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, trackingChanges) }
        heading.performScrollTo()
        list.performTouchInput { swipeDown(startY = height * .05f, endY = height * .92f) }
        assertEquals(halfScreenTop, heading.fetchSemanticsNode().boundsInRoot.top, 2f)
        list.performTouchInput { swipeDown() }
        heading.assertDoesNotExist()
    }
}
