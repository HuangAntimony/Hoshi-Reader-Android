package moe.antimony.hoshi.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import moe.antimony.hoshi.features.settings.SettingsGroup
import moe.antimony.hoshi.features.settings.SettingsMenuRow
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class HoshiVerticalMenuTest {
    @get:Rule val compose = createComposeRule()
    private val modes = listOf("Expand All", "Collapse All", "Custom")

    @Test fun shortMenuKeepsAllFourCornersAsActionsScrollPastDividers() {
        compose.setContent {
            HoshiReaderTheme(darkTheme = false, eInkMode = true) {
                Box(Modifier.height(80.dp).background(Color.Magenta).testTag("menu")) {
                    HoshiMenuGroup {
                        modes.forEachIndexed { index, label ->
                            if (index > 0) HoshiMenuDivider()
                            HoshiMenuChoice(label, false, index, modes.size) {}
                        }
                    }
                }
            }
        }
        fun checkCorners() {
            val image = compose.onNodeWithTag("menu").captureToImage().asAndroidBitmap()
            for (y in listOf(0, image.height - 1)) {
                assertEquals(Color.Magenta.toArgb(), image.getPixel(0, y))
                assertEquals(Color.Magenta.toArgb(), image.getPixel(image.width - 1, y))
                assertTrue(image.getPixel(image.width / 2, y) != Color.Magenta.toArgb())
            }
        }
        val last = compose.onNodeWithText(modes.last())
        last.assertIsNotDisplayed()
        checkCorners()
        last.performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(modes.first()).assertIsNotDisplayed()
        checkCorners()
    }

    @Test fun selectionAppliesImmediatelyButTheClosingPopupKeepsItsPreviousChoice() {
        var selected by mutableStateOf("Custom")
        compose.setContent {
            HoshiReaderTheme(eInkMode = false) {
                SettingsGroup {
                    SettingsMenuRow(
                        label = "Mode", value = selected, options = modes,
                        isSelected = { it == selected }, itemLabel = { it },
                    ) { selected = it }
                }
            }
        }
        fun option(label: String) = compose.onNode(hasText(label) and hasAnyAncestor(isPopup()))
        compose.onNodeWithText("Mode").performClick()
        option("Custom").assertIsSelected()
        compose.mainClock.autoAdvance = false
        option("Collapse All").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals("Collapse All", selected)
        repeat(4) {
            compose.mainClock.advanceTimeByFrame()
            option("Custom").assertIsSelected()
            option("Collapse All").assertIsNotSelected()
        }
        compose.mainClock.autoAdvance = true
        compose.onNode(isPopup()).assertDoesNotExist()
        compose.onNodeWithText("Mode").performClick()
        option("Collapse All").assertIsSelected()
        option("Custom").assertIsNotSelected()
    }

    @Test fun inkSelectionClosesThePopupOnTheFirstFrame() {
        var selected by mutableStateOf("Custom")
        compose.setContent {
            HoshiReaderTheme(eInkMode = true) {
                SettingsGroup {
                    SettingsMenuRow(
                        label = "Mode", value = selected, options = modes,
                        isSelected = { it == selected }, itemLabel = { it },
                    ) { selected = it }
                }
            }
        }
        compose.onNodeWithText("Mode").performClick()
        compose.onNode(isPopup()).assertExists()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("Collapse All").performSemanticsAction(SemanticsActions.OnClick)
        compose.mainClock.advanceTimeByFrame()
        compose.onNode(isPopup()).assertDoesNotExist()
        compose.onNodeWithText("Collapse All").assertIsDisplayed()
    }

    @Test fun selectionKeepsLabelPositionsAndMenuWidthDuringTheTransition() {
        var selected by mutableStateOf("Custom")
        compose.setContent {
            HoshiReaderTheme(eInkMode = false) {
                HoshiMenuGroup {
                    HoshiMenuChoices(modes, { it == selected }, { it }) { selected = it }
                }
            }
        }
        fun labels() = modes.map { compose.onNodeWithText(it, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot }
        fun menuWidth() = compose.onNodeWithText("Custom").fetchSemanticsNode().boundsInRoot.width
        val before = labels()
        val width = menuWidth()
        assertEquals(1, before.map { it.left }.distinct().size)
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("Collapse All").performSemanticsAction(SemanticsActions.OnClick)
        compose.mainClock.advanceTimeBy(64)
        assertEquals(before, labels())
        assertEquals(width, menuWidth())
        compose.mainClock.autoAdvance = true
        assertEquals(before, labels())
        assertEquals(width, menuWidth())
    }

    @Test fun trailingCheckReplacesDownloadAndKeepsTheLeadingIcon() {
        var selected by mutableStateOf(false)
        compose.setContent {
            HoshiReaderTheme(darkTheme = false, eInkMode = true) {
                HoshiMenuGroup {
                    HoshiMenuChoice(
                        "Font", selected, 0, 1,
                        leadingIcon = { Icon(Icons.Rounded.Person, "Profile") },
                        unselectedTrailingIcon = { Icon(Icons.Rounded.Download, "Download") },
                    ) { selected = true }
                }
            }
        }
        val row = compose.onNodeWithText("Font")
        val leading = compose.onNodeWithContentDescription("Profile", useUnmergedTree = true)
        val download = compose.onNodeWithContentDescription("Download", useUnmergedTree = true)
        val leadingBounds = leading.fetchSemanticsNode().boundsInRoot
        val slot = download.fetchSemanticsNode().boundsInRoot
        val label = compose.onNodeWithText("Font", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue(leadingBounds.right < label.left && label.right < slot.left)
        row.performClick()
        download.assertDoesNotExist()
        assertEquals(leadingBounds, leading.fetchSemanticsNode().boundsInRoot)
        val bounds = row.fetchSemanticsNode().boundsInRoot
        val bitmap = row.captureToImage().asAndroidBitmap()
        // The selected ink row is black. Its white check occupies the former download slot.
        val x = (slot.left - bounds.left).toInt()
        val y = (slot.top - bounds.top).toInt()
        val pixels = IntArray(slot.width.toInt() * slot.height.toInt())
        bitmap.getPixels(pixels, 0, slot.width.toInt(), x, y, slot.width.toInt(), slot.height.toInt())
        assertTrue(pixels.any { android.graphics.Color.red(it) > 223 })
    }

    @Test fun lightInkTextAndBackgroundSwitchTogether() = checkSelection(dark = false)
    @Test fun darkInkTextAndBackgroundSwitchTogether() = checkSelection(dark = true)

    private fun checkSelection(dark: Boolean) {
        var selected by mutableStateOf("Custom")
        compose.setContent {
            HoshiReaderTheme(darkTheme = dark, eInkMode = true) {
                HoshiMenuGroup {
                    Column {
                        HoshiMenuChoices(modes, { it == selected }, { it }, supportingText = { "Help for $it" }) {
                            selected = it
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { selected = "Collapse All" }
        compose.mainClock.advanceTimeByFrame()
        for (label in listOf("Collapse All", "Custom", "Help for Collapse All", "Help for Custom")) {
            // Inspect the text bounds, excluding rounded corners and the trailing checkmark.
            val image = compose.onNodeWithText(label, useUnmergedTree = true).captureToImage().asAndroidBitmap()
            val pixels = IntArray(image.width * image.height)
            image.getPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
            assertTrue("$label lacks black ink", pixels.any { android.graphics.Color.red(it) < 32 })
            assertTrue("$label lacks white ink", pixels.any { android.graphics.Color.red(it) > 223 })
        }
    }
}
