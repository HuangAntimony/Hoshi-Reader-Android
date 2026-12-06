package moe.antimony.hoshi.features.reader

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReaderSheetGestureTest {
    @get:Rule val compose = createComposeRule()

    @Test fun horizontalControlsKeepTheirDragInsideTheSheet() {
        val value = mutableFloatStateOf(.3f)
        compose.setContent {
            HoshiReaderTheme {
                ReaderBottomPanel(readerSheetStyle(), onDismiss = {}, allowHalfHeight = false) {
                    Slider(value.floatValue, { value.floatValue = it }, Modifier.fillMaxWidth().testTag("seek"))
                    HorizontalPager(rememberPagerState { 2 }, Modifier.fillMaxSize()) { page ->
                        Box(Modifier.fillMaxSize().testTag("page-$page"))
                    }
                }
            }
        }
        compose.onNodeWithTag("page-0").performTouchInput {
            swipe(Offset(width * .8f, centerY), Offset(width * .2f, centerY + 12.dp.toPx()), 180)
        }
        compose.onNodeWithTag("page-1").assertExists()
        compose.onNodeWithTag("seek").performTouchInput {
            swipe(Offset(width * .3f, centerY), Offset(width * .8f, centerY), 200)
        }
        compose.runOnIdle { assertTrue(value.floatValue > .7f) }
    }

    @Test fun sidewaysFlingAcrossScrollableContentKeepsTheExpandedSheetInPlace() {
        var top = 0f
        var largestTop = 0f
        compose.setContent {
            HoshiReaderTheme {
                ReaderBottomPanel(readerSheetStyle(), onDismiss = {}) {
                    Box(
                        Modifier.fillMaxSize().testTag("body").onGloballyPositioned {
                            top = it.positionInWindow().y
                            largestTop = maxOf(largestTop, top)
                        }.verticalScroll(rememberScrollState()),
                    ) { Spacer(Modifier.height(200.dp)) }
                }
            }
        }
        val body = compose.onNodeWithTag("body")
        compose.waitForIdle()
        val half = top
        body.performTouchInput { swipe(Offset(centerX, 200f), Offset(centerX, 10f), 100) }
        compose.waitForIdle()
        val full = top
        assertTrue("The test must start the side swipe from full height", half > full + 50f)
        largestTop = top
        body.performTouchInput {
            val start = Offset(width * .75f, height * .68f)
            // The finger crosses horizontal slop first, then curves down just before release.
            down(start)
            moveTo(start + Offset(-9.dp.toPx(), 1.dp.toPx()), 33)
            moveTo(start + Offset(-43.dp.toPx(), 6.dp.toPx()), 25)
            moveTo(start + Offset(-85.dp.toPx(), 13.dp.toPx()), 17)
            moveTo(start + Offset(-118.dp.toPx(), 21.dp.toPx()), 16)
            moveTo(start + Offset(-150.dp.toPx(), 34.dp.toPx()), 17)
            up()
        }
        compose.waitForIdle()
        assertEquals("Side swipe displaced the sheet", full, largestTop, 1f)
        body.performTouchInput { swipe(center, center + Offset(0f, 90.dp.toPx()), 120) }
        compose.waitForIdle()
        assertEquals("A new downward gesture must still collapse the sheet", half, top, 1f)
    }
}
