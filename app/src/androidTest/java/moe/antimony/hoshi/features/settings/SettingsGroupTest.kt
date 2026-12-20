package moe.antimony.hoshi.features.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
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

    @Test fun inkGroupSeparatesRowsAndCompoundControlsOnlyInsideTheOutline() {
        var expanded by mutableStateOf(true)
        compose.setContent {
            HoshiReaderTheme(darkTheme = false, eInkMode = true) {
                SettingsGroup(Modifier.width(300.dp).testTag("group")) {
                    SettingsNavigationRow("Options") { expanded = !expanded }
                    if (expanded) Box(Modifier.settingsSegment().height(64.dp))
                    SettingsSwitchRow("Extra", false) {}
                }
            }
        }
        val group = compose.onNodeWithTag("group")
        assertInkGroup(group.captureToImage().toPixelMap(), dividers = 2)
        compose.onNodeWithText("Options").performClick()
        assertInkGroup(group.captureToImage().toPixelMap(), dividers = 1)
    }

    @Test fun lazyInkGroupKeepsAContinuousOutlineWhenTheFirstRowIsRemoved() {
        var rows by mutableStateOf(listOf("One", "Two", "Three"))
        compose.setContent {
            HoshiReaderTheme(darkTheme = true, eInkMode = true) {
                LazyColumn(Modifier.width(300.dp).testTag("rows")) {
                    settingsItems(rows, key = { it }) { label, shapes ->
                        SettingsItem(shapes = shapes, headlineContent = { Text(label) })
                    }
                }
            }
        }
        val group = compose.onNodeWithTag("rows")
        assertInkGroup(group.captureToImage().toPixelMap(), dividers = 2, dark = true)
        compose.runOnIdle { rows = listOf("Three") }
        assertInkGroup(group.captureToImage().toPixelMap(), dividers = 0, dark = true)
    }

    private fun assertInkGroup(pixels: PixelMap, dividers: Int, dark: Boolean = false) = with(compose.density) {
        val ink = if (dark) Color.White else Color.Black
        val paper = if (dark) Color.Black else Color.White
        val middle = pixels.width / 2
        val inset = 16.dp.roundToPx()
        val interior = inset until pixels.height - inset
        // The compositor can shift a divider by one 4-bit gray level. Keep its bounds exact.
        fun isDivider(pixel: Color): Boolean {
            val level = pixel.red
            return pixel.alpha == 1f && pixel.green == level && pixel.blue == level &&
                kotlin.math.abs(level - ink.red) <= 1f / 15
        }
        val lines = interior.filter { isDivider(pixels[middle, it]) }
        assertEquals(dividers * 1.dp.roundToPx(), lines.size)
        assertEquals(dividers, lines.count { it - 1 !in lines })
        for (y in interior) {
            assertEquals(ink.toArgb(), pixels[0, y].toArgb())
            assertEquals(ink.toArgb(), pixels[pixels.width - 1, y].toArgb())
            assertEquals(paper.toArgb(), pixels[inset - 1, y].toArgb())
            assertEquals(paper.toArgb(), pixels[pixels.width - inset, y].toArgb())
        }
        for (y in lines) {
            assertTrue(isDivider(pixels[inset, y]))
            assertTrue(isDivider(pixels[pixels.width - inset - 1, y]))
        }
        assertEquals(ink.toArgb(), pixels[middle, 0].toArgb())
        assertEquals(ink.toArgb(), pixels[middle, pixels.height - 1].toArgb())
    }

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

    @Test fun copyActionsRespondAcrossTheRowAndRespectTheFormatLimit() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val duplicate = context.getString(R.string.anki_duplicate_format)
        val copyCode = context.getString(R.string.action_copy_code)
        var canDuplicate by mutableStateOf(true)
        val actions = mutableListOf<String>()
        compose.setContent {
            HoshiReaderTheme(eInkMode = true) {
                SettingsGroup {
                    SettingsCopyRow(duplicate, enabled = canDuplicate) { actions += duplicate }
                    SettingsCopyRow(copyCode) { actions += copyCode }
                }
            }
        }
        val row = compose.onNodeWithText(duplicate)
        row.performTouchInput { click(percentOffset(.95f, .5f)) }
        compose.runOnIdle { canDuplicate = false }
        row.assertIsNotEnabled().performTouchInput { click(percentOffset(.95f, .5f)) }
        compose.onNodeWithText(copyCode).performTouchInput { click(percentOffset(.95f, .5f)) }
        compose.runOnIdle { assertEquals(listOf(duplicate, copyCode), actions) }
    }

    @Test fun removalUsesWarningColorAndCannotConfirmAnotherTarget() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val delete = context.getString(R.string.action_delete)
        val iconLabel = context.getString(R.string.audio_delete_source)
        var target by mutableStateOf("first")
        var warning = 0
        val removals = mutableListOf<String>()
        compose.setContent {
            HoshiReaderTheme(darkTheme = false, dynamicColor = false) {
                warning = MaterialTheme.colorScheme.error.toArgb()
                SettingsRemoveButton(target, "Delete $target?", enabled = true, iconLabel = iconLabel) {
                    removals += target
                }
            }
        }
        val icon = compose.onNodeWithContentDescription(iconLabel)
        val pixels = icon.captureToImage().toPixelMap()
        assertTrue((0 until pixels.width).any { x ->
            (0 until pixels.height).any { y -> pixels[x, y].toArgb() == warning }
        })
        icon.performClick()
        compose.onNodeWithText("Delete first?").assertExists()
        compose.runOnIdle { target = "second" }
        compose.onNodeWithText(delete).assertDoesNotExist()
        compose.runOnIdle { assertTrue(removals.isEmpty()) }
        icon.performClick()
        compose.onNodeWithText("Delete second?").assertExists()
        compose.onNodeWithText(iconLabel).assertDoesNotExist()
        compose.onNodeWithText(delete).performClick()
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

    @Test fun lazyGroupsKeepGapsWithinEachSectionAndRecomputeAfterRemoval() {
        var rows by mutableStateOf(listOf("First", "Second"))
        var gap = 0
        compose.setContent {
            HoshiReaderTheme {
                gap = with(LocalDensity.current) { ListItemDefaults.SegmentedGap.roundToPx() }
                LazyColumn {
                    settingsItems(rows, key = { it }) { label, shapes ->
                        SettingsItem(shapes = shapes, headlineContent = { Text(label) }, onClick = {})
                    }
                    settingsItems(listOf("Next"), key = { it }) { label, shapes ->
                        SettingsItem(shapes = shapes, headlineContent = { Text(label) }, onClick = {})
                    }
                }
            }
        }
        fun bounds(label: String) = compose.onNodeWithText(label).fetchSemanticsNode().boundsInRoot
        val top = bounds("First").top
        assertEquals(gap.toFloat(), bounds("Second").top - bounds("First").bottom, 1f)
        assertEquals(bounds("Second").bottom, bounds("Next").top, 1f)
        compose.runOnIdle { rows = listOf("Second") }
        assertEquals(top, bounds("Second").top, 1f)
        assertEquals(bounds("Second").bottom, bounds("Next").top, 1f)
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
