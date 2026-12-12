package moe.antimony.hoshi.features.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import moe.antimony.hoshi.R
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SettingsGroupTest {
    @get:Rule val compose = createComposeRule()

    @Test fun languageMenuUsesTheThemeIconColorAndDispatchesOneSelection() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val selected = mutableListOf<AppLanguageMode>()
        var primary = 0
        compose.setContent {
            HoshiReaderTheme(darkTheme = false, dynamicColor = false) {
                primary = MaterialTheme.colorScheme.primary.toArgb()
                SettingsGroup(Modifier.testTag("language")) {
                    AppLanguageListItem(AppLanguageMode.English) { selected += it }
                }
            }
        }
        val pixels = compose.onNodeWithTag("language").captureToImage().toPixelMap()
        val iconEnd = with(compose.density) { 48.dp.roundToPx() }
        assertTrue((0 until iconEnd).any { x ->
            (0 until pixels.height).any { y -> pixels[x, y].toArgb() == primary }
        })
        compose.onNodeWithText(context.getString(R.string.settings_language)).performTouchInput { click() }
        compose.onNodeWithText(context.getString(R.string.language_simplified_chinese)).performTouchInput { click() }
        compose.runOnIdle { assertEquals(listOf(AppLanguageMode.SimplifiedChinese), selected) }
    }

    @Test fun removalUsesWarningColorAndCannotConfirmAnotherTarget() {
        var target by mutableStateOf("first")
        var warning = 0
        val removals = mutableListOf<String>()
        compose.setContent {
            HoshiReaderTheme(darkTheme = false, dynamicColor = false) {
                warning = MaterialTheme.colorScheme.error.toArgb()
                SettingsRemoveButton(target, "Delete", "Delete $target?", enabled = true) {
                    removals += target
                }
            }
        }
        val icon = compose.onNodeWithContentDescription("Delete")
        val pixels = icon.captureToImage().toPixelMap()
        assertTrue((0 until pixels.width).any { x ->
            (0 until pixels.height).any { y -> pixels[x, y].toArgb() == warning }
        })
        icon.performClick()
        compose.onNodeWithText("Delete first?").assertExists()
        compose.runOnIdle { target = "second" }
        compose.onNodeWithText("Delete").assertDoesNotExist()
        compose.runOnIdle { assertTrue(removals.isEmpty()) }
        icon.performClick()
        compose.onNodeWithText("Delete second?").assertExists()
        compose.onNodeWithText("Delete").performClick()
        compose.runOnIdle { assertEquals(listOf("second"), removals) }
    }

    @Test fun rowAndSwitchEachDispatchOnceAndRespectDisabledState() {
        var enabled by mutableStateOf(true)
        var checked by mutableStateOf(false)
        val changes = mutableListOf<Boolean>()
        compose.setContent {
            HoshiReaderTheme(eInkMode = true) {
                SettingsGroup {
                    SettingsSwitchRow("Playback", checked, supportingText = "Show controls", enabled = enabled) {
                        checked = it
                        changes += it
                    }
                }
            }
        }
        val row = compose.onNodeWithText("Playback")
        row.assertIsOff().performTouchInput { click(percentOffset(.15f, .5f)) }.assertIsOn()
        row.performTouchInput { click(percentOffset(.9f, .5f)) }.assertIsOff()
        compose.runOnIdle { enabled = false }
        row.assertIsNotEnabled().performTouchInput { click() }
        compose.runOnIdle { assertEquals(listOf(true, false), changes) }
    }

    @Test fun conditionalRowsKeepOuterCornersAndOnlyLeaveGapsBetweenVisibleItems() {
        var expanded by mutableStateOf(false)
        var gap = 0
        compose.setContent {
            HoshiReaderTheme(darkTheme = false, dynamicColor = false) {
                gap = with(LocalDensity.current) { ListItemDefaults.SegmentedGap.roundToPx() }
                Box(Modifier.width(300.dp).background(Color.Magenta).testTag("group")) {
                    SettingsGroup {
                        SettingsNavigationRow("Options") { expanded = !expanded }
                        if (expanded) SettingsSwitchRow("Extra", false) {}
                    }
                }
            }
        }
        val group = compose.onNodeWithTag("group")
        val options = compose.onNodeWithText("Options")
        val initial = group.captureToImage()
        val corner = with(compose.density) { 2.dp.roundToPx() }
        val background = Color.Magenta.toArgb()
        assertEquals(background, initial.toPixelMap()[corner, initial.height - corner].toArgb())
        options.performTouchInput { click() }
        val image = group.captureToImage().toPixelMap()
        val top = options.fetchSemanticsNode().boundsInRoot
        val bottom = compose.onNodeWithText("Extra").fetchSemanticsNode().boundsInRoot
        assertEquals(gap.toFloat(), bottom.top - top.bottom, 0.5f)
        assertEquals(background, image[initial.width / 2, initial.height + gap / 2].toArgb())
        assertNotEquals(background, image[corner, initial.height - corner].toArgb())
        assertEquals(background, image[corner, image.height - corner].toArgb())
        options.performTouchInput { click() }
        assertEquals(initial.height, group.captureToImage().height)
    }
}
