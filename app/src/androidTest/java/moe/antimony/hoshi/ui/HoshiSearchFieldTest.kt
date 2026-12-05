package moe.antimony.hoshi.ui

import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import moe.antimony.hoshi.content.ContentLanguageProfile
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class HoshiSearchFieldTest {
    @get:Rule val compose = createComposeRule()

    @Test fun compactSearchKeepsTheHintAtTheSameInsetWhenActivated() {
        var active by mutableStateOf(false)
        compose.setContent {
            HoshiReaderTheme {
                if (active) {
                    HoshiSearchField(
                        state = rememberTextFieldState(), placeholder = "Search",
                        contentLanguageProfile = ContentLanguageProfile.English,
                        onSubmit = {}, onClear = {}, onClose = {}, compact = true,
                    )
                } else HoshiSearchButton("Search", onOpen = { active = true }, compact = true)
            }
        }
        val hint = compose.onNode(hasText("Search") and !hasSetTextAction(), useUnmergedTree = true)
        val idleStart = hint.fetchSemanticsNode().boundsInRoot.left
        compose.onNode(hasText("Search")).performClick()
        val activeStart = hint.fetchSemanticsNode().boundsInRoot.left
        assertEquals(idleStart, activeStart, 1f)
        assertTrue("Compact text starts at $activeStart px", activeStart <= with(compose.density) { 41.dp.toPx() })
    }

    @Test fun compactFieldUses48DpAndFitsEnlargedText() {
        var fontScale by mutableStateOf(1f)
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.FontScale(fontScale)) {
                HoshiReaderTheme {
                    HoshiSearchField(
                        state = rememberTextFieldState(),
                        contentLanguageProfile = ContentLanguageProfile.Chinese,
                        placeholder = "查词",
                        onSubmit = {}, onClear = {}, onClose = {},
                        compact = true,
                    )
                }
            }
        }
        val input = compose.onNode(hasSetTextAction())
        input.performTextInput("书架 イリヤ gyp２")
        val normalHeight = input.fetchSemanticsNode().boundsInRoot.height
        val density = compose.density
        assertEquals(with(density) { 48.dp.roundToPx() }.toFloat(), normalHeight, 1f)
        var normalLineHeight = 0f
        for (scale in listOf(1f, 2f)) {
            compose.runOnIdle { fontScale = scale }
            val layouts = mutableListOf<TextLayoutResult>()
            input.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val height = input.fetchSemanticsNode().boundsInRoot.height
            val available = height - 2 * with(density) { 8.dp.roundToPx() }
            val line = layouts.single()
            assertEquals(scale, line.layoutInput.density.fontScale, 0.01f)
            val lineHeight = line.multiParagraph.height
            assertTrue("At $scale the line needs $lineHeight px, available $available px", lineHeight <= available + 1)
            if (scale == 1f) normalLineHeight = lineHeight
            else assertTrue("Enlarged line $lineHeight px, normal $normalLineHeight px", lineHeight > normalLineHeight)
        }
    }
}
