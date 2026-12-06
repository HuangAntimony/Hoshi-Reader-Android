package moe.antimony.hoshi.features.reader

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppearanceSliderTest {
    @get:Rule val compose = createComposeRule()

    @Test fun trackSwipeDoesNotChangeValue() = checkGestures(LayoutDirection.Ltr)
    @Test fun mirroredTrackSwipeDoesNotChangeValue() = checkGestures(LayoutDirection.Rtl)

    private fun checkGestures(direction: LayoutDirection) {
        val value = mutableFloatStateOf(5f)
        var finishes = 0
        lateinit var pager: PagerState
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                pager = rememberPagerState { 2 }
                Box(Modifier.width(280.dp)) {
                    HorizontalPager(pager) { page ->
                        AppearanceSlider(
                            value = value.floatValue,
                            onValueChange = { value.floatValue = it },
                            onValueChangeFinished = { finishes++ },
                            valueRange = 0f..10f, steps = 9, colors = SliderDefaults.colors(),
                            modifier = Modifier.fillMaxWidth().testTag("slider-$page"),
                        )
                    }
                }
            }
        }
        fun fraction(f: Float) = if (direction == LayoutDirection.Ltr) f else 1f - f
        val first = compose.onNodeWithTag("slider-0")
        first.performTouchInput {
            swipe(Offset(width * fraction(.93f), centerY), Offset(width * fraction(.07f), centerY))
        }
        compose.runOnIdle {
            assertEquals(1, pager.currentPage)
            assertEquals(5f, value.floatValue, 0f)
            assertEquals(0, finishes)
        }

        val second = compose.onNodeWithTag("slider-1")
        second.performTouchInput { click(Offset(width * fraction(.8f), centerY)) }
        compose.runOnIdle {
            assertEquals(8f, value.floatValue, 0f)
            assertEquals(1, finishes)
        }
        second.performTouchInput {
            swipe(Offset(width * fraction(.8f), centerY), Offset(width * fraction(.3f), centerY))
        }
        compose.runOnIdle {
            assertEquals(1, pager.currentPage)
            assertEquals(3f, value.floatValue, 0f)
            assertEquals(2, finishes)
        }

        second.performTouchInput { longClick(Offset(width * fraction(.9f), centerY)) }

        // At the last page a swipe cannot advance. Coming back to the down position is still a drag.
        second.performTouchInput {
            val start = Offset(width * fraction(.95f), centerY)
            down(start)
            moveTo(Offset(width * fraction(.55f), centerY))
            moveTo(start)
            up()
        }
        compose.runOnIdle {
            assertEquals(3f, value.floatValue, 0f)
            assertEquals(2, finishes)
        }
    }
}
