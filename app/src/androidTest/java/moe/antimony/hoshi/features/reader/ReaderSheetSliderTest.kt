package moe.antimony.hoshi.features.reader

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import moe.antimony.hoshi.R
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReaderSheetSliderTest {
    @get:Rule val compose = createComposeRule()

    @Test fun trackSwipeDoesNotChangeValue() = checkGestures(LayoutDirection.Ltr)
    @Test fun mirroredTrackSwipeDoesNotChangeValue() = checkGestures(LayoutDirection.Rtl)

    @Test fun integerRowCommitsOnceOnReleaseAndStepsWithinBounds() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val value = mutableIntStateOf(5)
        val commits = mutableListOf<Int>()
        compose.setContent {
            HoshiReaderTheme(darkTheme = false, dynamicColor = false) {
                ReaderSheetIntegerSliderRow("Margin", value.intValue, 0..10, suffix = " dp") { change ->
                    value.intValue = change(value.intValue)
                    commits += value.intValue
                }
            }
        }
        val slider = compose.onNodeWithContentDescription("Margin")
        slider.performTouchInput {
            down(center)
            moveTo(Offset(width * .7f, centerY))
            moveTo(Offset(width.toFloat() - 1f, centerY))
        }
        compose.onNodeWithText("10 dp").assertExists()
        compose.runOnIdle { assertEquals(emptyList<Int>(), commits) }
        slider.performTouchInput { up() }
        compose.onNodeWithContentDescription(context.getString(R.string.action_increase)).assertIsNotEnabled()
        compose.onNodeWithContentDescription(context.getString(R.string.action_decrease)).performClick()
        compose.runOnIdle { assertEquals(listOf(10, 9), commits) }
    }

    @Test fun fixedPlayerDragsStayOutsideThePager() {
        val position = mutableFloatStateOf(5f)
        var seeks = 0
        val selected = mutableStateOf(Tab.Chapters)
        compose.setContent {
            val tabs = Tab.entries
            val pager = rememberReaderSheetPager(tabs, selected.value) { selected.value = it }
            ReaderAudioPanelLayout(modifier = Modifier.width(280.dp), player = {
                Spacer(Modifier.fillMaxWidth().height(32.dp).testTag("header"))
                ReaderSheetSlider(
                    value = position.floatValue,
                    onValueChange = { position.floatValue = it },
                    onValueChangeFinished = { seeks++ },
                    valueRange = 0f..10f, steps = 9, colors = SliderDefaults.colors(),
                    modifier = Modifier.fillMaxWidth().testTag("playback"),
                )
            }) {
                ReaderSheetTabPager(tabs, pager, { it.label }) { Box(Modifier.fillMaxSize()) }
            }
        }
        compose.onNodeWithTag("header").performTouchInput {
            swipe(Offset(width * .9f, centerY), Offset(width * .2f, centerY))
        }
        compose.runOnIdle {
            assertEquals(Tab.Chapters, selected.value)
            assertEquals(0, seeks)
        }
        compose.onNodeWithTag("playback").performTouchInput {
            swipe(Offset(width * .9f, centerY), Offset(width * .2f, centerY))
        }
        compose.runOnIdle {
            assertEquals(Tab.Chapters, selected.value)
            assertEquals(2f, position.floatValue, 0f)
            assertEquals(1, seeks)
        }
    }

    private enum class Tab(val label: Int) { Chapters(R.string.reader_chapters), Settings(R.string.settings_title) }

    private fun checkGestures(direction: LayoutDirection) {
        val value = mutableFloatStateOf(5f)
        var finishes = 0
        lateinit var pager: PagerState
        val selected = mutableStateOf(Tab.Chapters)
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                val tabs = Tab.entries
                pager = rememberReaderSheetPager(tabs, selected.value) { selected.value = it }
                Column(Modifier.width(280.dp)) {
                    ReaderSheetTabPager(tabs, pager, { it.label }) { tab ->
                        Box(Modifier.fillMaxSize()) {
                            ReaderSheetSlider(
                                value = value.floatValue,
                                onValueChange = { value.floatValue = it },
                                onValueChangeFinished = { finishes++ },
                                valueRange = 0f..10f, steps = 9, colors = SliderDefaults.colors(),
                                modifier = Modifier.fillMaxWidth().testTag(tab.name),
                            )
                        }
                    }
                }
            }
        }
        fun fraction(f: Float) = if (direction == LayoutDirection.Ltr) f else 1f - f
        val first = compose.onNodeWithTag(Tab.Chapters.name)
        first.performTouchInput {
            swipe(Offset(width * fraction(.93f), centerY), Offset(width * fraction(.07f), centerY))
        }
        compose.runOnIdle {
            assertEquals(1, pager.settledPage)
            assertEquals(Tab.Settings, selected.value)
            assertEquals(5f, value.floatValue, 0f)
            assertEquals(0, finishes)
        }

        val second = compose.onNodeWithTag(Tab.Settings.name)
        second.performTouchInput { click(Offset(width * fraction(.8f), centerY)) }
        compose.runOnIdle {
            assertEquals(8f, value.floatValue, 0f)
            assertEquals(1, finishes)
        }
        second.performTouchInput {
            swipe(Offset(width * fraction(.8f), centerY), Offset(width * fraction(.3f), centerY))
        }
        compose.runOnIdle {
            assertEquals(1, pager.settledPage)
            assertEquals(Tab.Settings, selected.value)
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
