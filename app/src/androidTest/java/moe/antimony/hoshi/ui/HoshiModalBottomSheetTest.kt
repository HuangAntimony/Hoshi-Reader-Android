package moe.antimony.hoshi.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class HoshiModalBottomSheetTest {
    @get:Rule val compose = createComposeRule()

    @Test fun standaloneProgressEscapesSmallParent() {
        compose.setContent {
            HoshiReaderTheme {
                Box(Modifier.size(1.dp)) { HoshiBlockingProgressOverlay("Importing") }
            }
        }
        compose.onNodeWithText("Importing").assertIsDisplayed()
    }

    @Test fun sheetAndProgressShareOneScrim() = checkSheet(ink = false)

    @Test fun sheetAndProgressLeaveInkBackgroundUntouched() = checkSheet(ink = true)

    private fun checkSheet(ink: Boolean) {
        val parent = BlockingProgressHost()
        val busy = mutableStateOf(false)
        // A single 32% scrim over 200 produces 136, representable even on 4-bit displays.
        val background = if (ink) Color.White else Color(0xFFC8C8C8)
        var x = 0
        var y = 0
        compose.setContent {
            HoshiReaderTheme(darkTheme = false, eInkMode = ink, dynamicColor = false) {
                Box(Modifier.fillMaxSize().background(background).onGloballyPositioned {
                    val origin = it.positionOnScreen()
                    x = origin.x.toInt() + it.size.width / 4
                    y = origin.y.toInt() + it.size.height / 6
                })
                CompositionLocalProvider(LocalBlockingProgressHost provides parent) {
                    HoshiModalBottomSheet(onDismissRequest = {}) {
                        Box(Modifier.size(1.dp)) {
                            if (busy.value) HoshiBlockingProgressOverlay("Importing")
                        }
                    }
                }
            }
        }
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        fun checkBackdrop() {
            compose.waitForIdle()
            // Capture the composited windows, including any accidental second layer of dimming.
            compose.waitUntil(5_000) {
                val frame = automation.takeScreenshot() ?: return@waitUntil false
                // A single pixel can land on a dither dot in a system screenshot.
                val red = List(25) { i ->
                    android.graphics.Color.red(frame.getPixel(x + i % 5, y + i / 5))
                }.sorted()[12]
                frame.recycle()
                if (ink) red == 255 else red in 134..138
            }
        }
        checkBackdrop()
        compose.runOnIdle { busy.value = true }
        val message = compose.onNodeWithText("Importing")
        message.assertIsDisplayed()
        compose.runOnIdle { assertNull(parent.current) }
        checkBackdrop()
        compose.runOnIdle { busy.value = false }
        message.assertDoesNotExist()
        checkBackdrop()
    }
}
