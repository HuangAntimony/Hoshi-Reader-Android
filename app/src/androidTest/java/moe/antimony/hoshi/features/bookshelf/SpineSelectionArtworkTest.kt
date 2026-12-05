package moe.antimony.hoshi.features.bookshelf

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import androidx.test.ext.junit.runners.AndroidJUnit4
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SpineSelectionArtworkTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun onlyUnselectedSpinesDimAndEInkKeepsTheirTextAndMarkersReadable() {
        var selected by mutableStateOf<Boolean?>(null)
        var ink by mutableStateOf(false)
        var dark by mutableStateOf(false)
        val title = "春の光"
        compose.setContent {
            HoshiReaderTheme(darkTheme = dark, eInkMode = ink) {
                ShelfSpineItem(
                    book = SpineBook(
                        title = title, author = null, cover = null, progress = 0.0,
                        cloudOnly = false, downloadProgress = null, selected = selected,
                    ),
                    bookId = "selection-art", shelf = remember { SpineShelfDimensions(328, 14.dp) },
                    widthDp = 40, startDp = 0, gestures = remember { BookshelfSpineGestures() },
                    menuBookId = null, coverMode = BookshelfCoverMode.Show, enabled = true,
                    onClick = {}, onLongClick = null, menu = {},
                )
            }
        }
        val spine = compose.onNodeWithContentDescription(title)
        fun capture(selection: Boolean?): Bitmap {
            compose.runOnIdle { selected = selection }
            return spine.captureToImage().asAndroidBitmap()
        }
        val paper = capture(null).paper()
        assertTrue(ColorUtils.calculateLuminance(capture(false).paper()) < ColorUtils.calculateLuminance(paper))
        spine.assertIsOff()
        assertEquals(paper, capture(true).paper())
        spine.assertIsOn()
        assertEquals(paper, capture(null).paper())

        for (darkTheme in listOf(false, true)) {
            compose.runOnIdle {
                ink = true
                dark = darkTheme
            }
            val normal = capture(null).paper()
            val dimmed = capture(false)
            val dimmedPaper = dimmed.paper()
            val normalLuminance = ColorUtils.calculateLuminance(normal)
            val dimmedLuminance = ColorUtils.calculateLuminance(dimmedPaper)
            assertTrue("Expected E-ink paper to change in selection mode (dark=$darkTheme)",
                if (darkTheme) dimmedLuminance > normalLuminance else dimmedLuminance < normalLuminance)
            val titleIsReadable = (dimmed.width / 4 until dimmed.width * 3 / 4).any { x ->
                (dimmed.height / 4 until dimmed.height * 3 / 4).any { y ->
                    ColorUtils.calculateContrast(dimmed.getPixel(x, y), dimmedPaper) >= 7
                }
            }
            assertTrue("Expected visible title pixels on dimmed E-ink paper (dark=$darkTheme)", titleIsReadable)
            val marker = compose.onNodeWithTag("book-selection-indicator", useUnmergedTree = true)
                .captureToImage().asAndroidBitmap()
            assertEquals("Expected the marker background to keep full strength (dark=$darkTheme)",
                if (darkTheme) Color.BLACK else Color.WHITE, marker.getPixel(marker.width / 2, marker.height / 2))
            assertEquals(normal, capture(true).paper())
            assertEquals(normal, capture(null).paper())
        }
    }

    private fun Bitmap.paper(): Int = getPixel(width / 2, height / 12)
}
