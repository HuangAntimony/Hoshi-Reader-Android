package moe.antimony.hoshi.features.reader

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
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
import moe.antimony.hoshi.R
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReaderSheetSliderTest {
    @get:Rule val compose = createComposeRule()

    @Test fun trackSwipeDoesNotChangeValue() = checkGestures(LayoutDirection.Ltr)
    @Test fun mirroredTrackSwipeDoesNotChangeValue() = checkGestures(LayoutDirection.Rtl)

    @Test fun playbackTrackSwipeChangesTabWithoutSeeking() = checkGestures(LayoutDirection.Ltr, fixedPlayer = true)

    private enum class Tab(val label: Int) { Chapters(R.string.reader_chapters), Settings(R.string.settings_title) }

    private fun checkGestures(direction: LayoutDirection, fixedPlayer: Boolean = false) {
        val value = mutableFloatStateOf(5f)
        var finishes = 0
        lateinit var pager: PagerState
        val selected = mutableStateOf(Tab.Chapters)
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                val tabs = Tab.entries
                pager = rememberReaderSheetPager(tabs, selected.value) { selected.value = it }
                val slider: @Composable (String) -> Unit = { tag ->
                    ReaderSheetSlider(
                        value = value.floatValue,
                        onValueChange = { value.floatValue = it },
                        onValueChangeFinished = { finishes++ },
                        valueRange = 0f..10f, steps = 9, colors = SliderDefaults.colors(),
                        modifier = Modifier.fillMaxWidth().testTag(tag),
                    )
                }
                ReaderAudioPanelLayout(
                    modifier = Modifier.width(280.dp),
                    player = if (fixedPlayer) ({ slider("player") }) else null,
                    pager = pager,
                ) {
                    ReaderSheetTabPager(tabs, pager, { it.label }) { tab ->
                        Box(Modifier.fillMaxSize()) {
                            if (!fixedPlayer) slider(tab.name)
                        }
                    }
                }
            }
        }
        fun fraction(f: Float) = if (direction == LayoutDirection.Ltr) f else 1f - f
        val first = compose.onNodeWithTag(if (fixedPlayer) "player" else Tab.Chapters.name)
        first.performTouchInput {
            swipe(Offset(width * fraction(.93f), centerY), Offset(width * fraction(.07f), centerY))
        }
        compose.runOnIdle {
            assertEquals(1, pager.settledPage)
            assertEquals(Tab.Settings, selected.value)
            assertEquals(5f, value.floatValue, 0f)
            assertEquals(0, finishes)
        }

        val second = compose.onNodeWithTag(if (fixedPlayer) "player" else Tab.Settings.name)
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
