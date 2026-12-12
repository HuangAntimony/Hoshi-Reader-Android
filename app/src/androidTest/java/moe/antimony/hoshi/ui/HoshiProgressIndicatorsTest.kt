package moe.antimony.hoshi.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.junit4.v2.createComposeRule
import moe.antimony.hoshi.features.update.AboutRow
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import org.junit.Rule
import org.junit.Test

class HoshiProgressIndicatorsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun quickCompletionCancelsFeedbackAndTheNextWaitStartsFresh() {
        val busy = mutableStateOf(true)
        val indicator = compose.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate))
        compose.mainClock.autoAdvance = false
        compose.setContent { HoshiReaderTheme { if (busy.value) HoshiPageLoading() } }
        compose.mainClock.advanceTimeBy(100)
        indicator.assertDoesNotExist()
        compose.runOnUiThread { busy.value = false }
        compose.mainClock.advanceTimeBy(250)
        indicator.assertDoesNotExist()
        compose.runOnUiThread { busy.value = true }
        compose.mainClock.advanceTimeBy(150)
        indicator.assertDoesNotExist()
        compose.mainClock.advanceTimeBy(100)
        indicator.assertIsDisplayed()
        compose.runOnUiThread { busy.value = false }
        compose.mainClock.advanceTimeByFrame()
        indicator.assertDoesNotExist()
    }

    @Test fun anUpdateShowsOneProgressBarOnlyWhileDownloading() {
        val downloading = mutableStateOf(true)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            HoshiReaderTheme {
                AboutRow("Preview", detail = "Version", busy = downloading.value, downloading = downloading.value)
            }
        }
        val indicator = compose.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate))
        compose.mainClock.advanceTimeBy(250)
        indicator.assertIsDisplayed()
        compose.runOnUiThread { downloading.value = false }
        compose.mainClock.advanceTimeByFrame()
        indicator.assertDoesNotExist()
    }

    @Test fun anActiveTransferKeepsItsTimerAcrossUpdatesAndShowsRealProgressInInk() {
        val fraction = mutableStateOf(.1f)
        val ink = mutableStateOf(false)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            HoshiReaderTheme(eInkMode = ink.value) {
                Column {
                    HoshiLoadingIndicator()
                    HoshiLinearProgressIndicator(progress = { fraction.value })
                }
            }
        }
        val indicator = compose.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate))
        compose.mainClock.advanceTimeBy(100)
        indicator.assertDoesNotExist()
        compose.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo(.1f, 0f..1f))).assertDoesNotExist()
        compose.runOnUiThread { fraction.value = .6f }
        compose.mainClock.advanceTimeBy(150)
        indicator.assertIsDisplayed()
        val bar = compose.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo(.6f, 0f..1f)))
        bar.assertIsDisplayed()
        compose.runOnUiThread { ink.value = true }
        compose.mainClock.advanceTimeBy(48)
        indicator.assertDoesNotExist()
        bar.assertIsDisplayed()
    }
}
