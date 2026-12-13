package moe.antimony.hoshi.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import moe.antimony.hoshi.content.ContentLanguageProfile
import moe.antimony.hoshi.navigation.MainShellLayoutSpec
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class HoshiSearchFieldTest {
    @get:Rule val compose = createComposeRule()

    @Test fun searchSpringsInBothDirectionsAndSkipsIntermediateWidthsInInk() {
        var ink by mutableStateOf(false)
        var active by mutableStateOf(false)
        compose.setContent {
            HoshiReaderTheme(eInkMode = ink) {
                HoshiSearchField(
                    state = rememberTextFieldState(),
                    placeholder = "Search",
                    contentLanguageProfile = ContentLanguageProfile.English,
                    expandOnFocus = true,
                    modifier = Modifier.requiredWidth(360.dp),
                    inputModifier = Modifier.testTag("input"),
                    active = active,
                    onOpen = { active = true },
                    onSubmit = { active = false },
                    onClear = {}, onClose = {},
                )
            }
        }
        val input = compose.onNodeWithTag("input")
        fun width() = input.fetchSemanticsNode().boundsInRoot.width
        fun framesAfter(action: () -> Unit): List<Float> {
            action()
            return List(28) {
                compose.mainClock.advanceTimeByFrame()
                width()
            }
        }
        val idle = width()
        compose.mainClock.autoAdvance = false
        try {
            val opening = framesAfter { input.performClick() }
            val expanded = opening.last()
            val closing = framesAfter { input.performImeAction() }
            assertTrue("Opening widths: $opening", opening.any { it > idle && it < expanded } && opening.max() > expanded)
            assertTrue("Closing widths: $closing", closing.any { it > idle && it < expanded } && closing.min() < idle)
            assertEquals(idle, closing.last())

            compose.runOnUiThread { ink = true }
            compose.mainClock.advanceTimeByFrame()
            val inkOpening = framesAfter { input.performClick() }
            val inkClosing = framesAfter { input.performImeAction() }
            assertEquals(expanded, inkOpening.last())
            assertEquals(idle, inkClosing.last())
            assertTrue((inkOpening + inkClosing).all { it == idle || it == expanded })
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test fun searchExpandsWithinItsPaneAndReturnsToTheSameWidthOnSubmit() {
        var width by mutableStateOf(360.dp)
        var active by mutableStateOf(false)
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f)) {
                Box(Modifier.consumeWindowInsets(WindowInsets.safeDrawing)) {
                    HoshiSearchField(
                        state = rememberTextFieldState(),
                        placeholder = "Search",
                        contentLanguageProfile = ContentLanguageProfile.English,
                        expandOnFocus = MainShellLayoutSpec.forWidthDp(width.value.toInt()).expandSearchOnFocus,
                        modifier = Modifier.requiredWidth(width).testTag("pane"),
                        inputModifier = Modifier.testTag("input"),
                        active = active,
                        onOpen = { active = true },
                        onSubmit = {}, onClear = {}, onClose = {},
                    )
                }
            }
        }
        val input = compose.onNodeWithTag("input")
        val hint = compose.onNode(hasText("Search") and !hasSetTextAction(), useUnmergedTree = true)
        val cases = mapOf(
            320 to 272, 360 to 312, 384 to 336, 476 to 428, 599 to 551,
            600 to 552, 624 to 576, 640 to 592, 1200 to 720, 1600 to 720,
        )
        for ((pane, expected) in cases) {
            compose.runOnIdle { width = pane.dp }
            val bar = compose.onNodeWithTag("pane").getUnclippedBoundsInRoot()
            val idle = input.getUnclippedBoundsInRoot()
            assertEquals(expected.dp, idle.right - idle.left)
            assertEquals((bar.left + bar.right).value, (idle.left + idle.right).value, 1f)
            assertEquals(56.dp, idle.bottom - idle.top)
            assertEquals(56.dp, hint.getUnclippedBoundsInRoot().left - idle.left)
            input.performClick()
            val focused = input.getUnclippedBoundsInRoot()
            assertEquals(56.dp, hint.getUnclippedBoundsInRoot().left - focused.left)
            if (pane < 600) {
                assertEquals(bar.left + 12.dp, focused.left)
                assertEquals(bar.right - 12.dp, focused.right)
                assertEquals(idle.top, focused.top)
                assertEquals(idle.bottom, focused.bottom)
            } else {
                assertEquals(idle, focused)
            }
            input.performImeAction()
            assertEquals(idle, input.getUnclippedBoundsInRoot())
        }
    }

    @Test fun inlineFilterKeepsTheFieldAndHintInPlaceOnFocus() {
        compose.setContent {
            HoshiReaderTheme {
                HoshiSearchInput(
                    state = rememberTextFieldState(), placeholder = "Search",
                    onSubmit = {}, onClear = {},
                )
            }
        }
        val input = compose.onNode(hasSetTextAction())
        val hint = compose.onNode(hasText("Search") and !hasSetTextAction(), useUnmergedTree = true)
        val idle = input.fetchSemanticsNode().boundsInRoot
        val start = hint.fetchSemanticsNode().boundsInRoot.left
        input.performClick()
        assertEquals(idle, input.fetchSemanticsNode().boundsInRoot)
        assertEquals(start, hint.fetchSemanticsNode().boundsInRoot.left, 1f)
        assertEquals(with(compose.density) { 56.dp.toPx() }, start - idle.left, 2f)
    }

    @Test fun searchInputUses56DpAndFitsEnlargedText() {
        var fontScale by mutableStateOf(1f)
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.FontScale(fontScale)) {
                HoshiReaderTheme {
                    HoshiSearchInput(
                        state = rememberTextFieldState(),
                        contentLanguageProfile = ContentLanguageProfile.Chinese,
                        placeholder = "查词",
                        onSubmit = {}, onClear = {}, onClose = {},
                    )
                }
            }
        }
        val input = compose.onNode(hasSetTextAction())
        input.performTextInput("书架 イリヤ gyp２")
        val normalHeight = input.fetchSemanticsNode().boundsInRoot.height
        val density = compose.density
        assertEquals(with(density) { 56.dp.roundToPx() }.toFloat(), normalHeight, 1f)
        var normalLineHeight = 0f
        for (scale in listOf(1f, 2f)) {
            compose.runOnIdle { fontScale = scale }
            val layouts = mutableListOf<TextLayoutResult>()
            input.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val height = input.fetchSemanticsNode().boundsInRoot.height
            val available = height - 2 * with(density) { 16.dp.roundToPx() }
            val line = layouts.single()
            assertEquals(scale, line.layoutInput.density.fontScale, 0.01f)
            val lineHeight = line.multiParagraph.height
            assertTrue("At $scale the line needs $lineHeight px, available $available px", lineHeight <= available + 1)
            if (scale == 1f) normalLineHeight = lineHeight
            else assertTrue("Enlarged line $lineHeight px, normal $normalLineHeight px", lineHeight > normalLineHeight)
        }
    }
}
