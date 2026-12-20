package moe.antimony.hoshi.features.reader

import android.graphics.Bitmap
import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.WindowSize
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import moe.antimony.hoshi.ui.HoshiBlockingProgressOverlay
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.roundToInt

@OptIn(ExperimentalTestApi::class)
@Composable
internal fun ReaderSheetTestWindow(height: Dp = 800.dp, ink: Boolean = false, content: @Composable () -> Unit) {
    DeviceConfigurationOverride(DeviceConfigurationOverride.WindowSize(DpSize(360.dp, height))) {
        HoshiReaderTheme(darkTheme = false, eInkMode = ink, dynamicColor = false, content = content)
    }
}

@RunWith(AndroidJUnit4::class)
class ReaderSheetGestureTest {
    @get:Rule val compose = createComposeRule()

    @Test fun halfHeightRequiresAtLeast480Dp() = checkWindowHeight(ink = false)

    @Test fun inkHalfHeightRequiresAtLeast480Dp() = checkWindowHeight(ink = true)

    private fun checkWindowHeight(ink: Boolean) {
        val height = mutableStateOf(479.dp)
        val allowHalfHeight = mutableStateOf(true)
        compose.setContent {
            ReaderSheetTestWindow(height.value, ink) {
                ReaderBottomPanel(onDismiss = {}, allowHalfHeight = allowHalfHeight.value) {
                    Box(Modifier.fillMaxSize().testTag("panel")) {
                        Spacer(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(20.dp).testTag("bottom"))
                    }
                }
            }
        }
        val bottom = compose.onNodeWithTag("bottom")
        bottom.assertIsDisplayed()
        compose.runOnIdle { height.value = 480.dp }
        compose.onNodeWithTag("panel").assertIsDisplayed()
        bottom.assertIsNotDisplayed()
        compose.runOnIdle { height.value = 360.dp }
        bottom.assertIsDisplayed()
        compose.runOnIdle {
            height.value = 800.dp
            allowHalfHeight.value = false
        }
        bottom.assertIsDisplayed()
    }

    @Test fun progressStaysVisibleAboveHalfOpenPanel() = checkProgress(ink = false)

    @Test fun inkProgressStaysVisibleAboveHalfOpenPanel() = checkProgress(ink = true)

    @Test fun progressStaysVisibleAboveExpandedPanel() = checkProgress(ink = false, expanded = true)

    private fun checkProgress(ink: Boolean, expanded: Boolean = false) {
        val busy = mutableStateOf(false)
        var dismissals = 0
        var bodyTop = 0
        compose.setContent {
            ReaderSheetTestWindow(ink = ink) {
                ReaderBottomPanel(onDismiss = { dismissals++ }, allowHalfHeight = !expanded) {
                    Box(Modifier.fillMaxSize().testTag("panel").onGloballyPositioned {
                        bodyTop = it.positionOnScreen().y.roundToInt()
                    }) {
                        if (busy.value) HoshiBlockingProgressOverlay("Importing")
                    }
                }
            }
        }
        val panel = compose.onNodeWithTag("panel")
        panel.assertIsDisplayed()
        val initialTop = compose.runOnIdle { bodyTop }
        compose.runOnIdle { busy.value = true }
        val message = compose.onNodeWithText("Importing")
        message.assertIsDisplayed()
        // Send Back to the focused progress dialog, even with the sheet and activity underneath.
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        message.assertIsDisplayed()
        compose.runOnIdle { busy.value = false }
        message.assertDoesNotExist()
        panel.assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(0, dismissals)
            assertEquals(initialTop, bodyTop)
        }
    }

    @Test fun eInkOutlineFollowsTheSheetEdgeAcrossTheTopInset() {
        val backdrop = Color(0xFF336699)
        var sampleX = 0
        var bodyTop = 0
        var safeTop = 0
        compose.setContent {
            Box(Modifier.fillMaxSize().background(backdrop))
            ReaderSheetTestWindow(ink = true) {
                ReaderBottomPanel(onDismiss = {}) {
                    val insets = WindowInsets.safeDrawing
                    val density = LocalDensity.current
                    Box(
                        Modifier.fillMaxSize().testTag("body").onGloballyPositioned {
                            val position = it.positionOnScreen()
                            sampleX = (position.x + it.size.width * 0.35f).roundToInt()
                            bodyTop = position.y.roundToInt()
                            safeTop = insets.getTop(density)
                        }.verticalScroll(rememberScrollState()),
                    ) { Spacer(Modifier.height(200.dp)) }
                }
            }
        }
        val body = compose.onNodeWithTag("body")
        compose.waitForIdle()
        assumeTrue("Requires a visible top window inset", safeTop > 0)
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val sampleDepth = with(compose.density) { 4.dp.roundToPx() }
        fun captureSheet(backdropVisibleAboveSheet: Boolean): Bitmap {
            var screenshot: Bitmap? = null
            compose.waitUntil(timeoutMillis = 5_000) {
                val frame = automation.takeScreenshot() ?: return@waitUntil false
                screenshot?.recycle()
                screenshot = frame
                // Compose can finish layout before the dialog is on screen.
                bodyTop in 0 until frame.height &&
                    frame.getPixel(sampleX, bodyTop) == Color.White.toArgb() &&
                    (frame.getPixel(sampleX, safeTop) == backdrop.toArgb()) == backdropVisibleAboveSheet
            }
            return checkNotNull(screenshot)
        }
        fun assertMovingEdge() {
            val screenshot = captureSheet(backdropVisibleAboveSheet = true)
            val edge = (safeTop until bodyTop).first { screenshot.getPixel(sampleX, it) != backdrop.toArgb() }
            assertTrue(
                "The sheet outline must start where the backdrop ends",
                (edge until edge + sampleDepth).any { screenshot.getPixel(sampleX, it) == Color.Black.toArgb() },
            )
            screenshot.recycle()
        }

        assertMovingEdge()
        val halfTop = bodyTop
        body.performTouchInput { swipe(Offset(centerX, 200f), Offset(centerX, 10f), 100) }
        compose.waitForIdle()
        assertTrue("The sheet must expand before checking the inset", bodyTop < halfTop - safeTop)
        val screenshot = captureSheet(backdropVisibleAboveSheet = false)
        assertTrue(
            "The top inset should meet the handle background with no outline between them",
            (safeTop until safeTop + sampleDepth).all { screenshot.getPixel(sampleX, it) == Color.White.toArgb() },
        )
        screenshot.recycle()

        body.performTouchInput {
            down(center)
            moveBy(Offset(0f, safeTop + 36.dp.toPx()))
        }
        assertMovingEdge()
        body.performTouchInput { cancel() }
    }

    @Test fun horizontalControlsKeepTheirDragInsideTheSheet() {
        val value = mutableFloatStateOf(.3f)
        compose.setContent {
            HoshiReaderTheme {
                ReaderBottomPanel(onDismiss = {}, allowHalfHeight = false) {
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
            ReaderSheetTestWindow {
                ReaderBottomPanel(onDismiss = {}) {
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
