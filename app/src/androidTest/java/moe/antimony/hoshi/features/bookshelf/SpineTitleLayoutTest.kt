package moe.antimony.hoshi.features.bookshelf

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SpineTitleLayoutTest {
    @Test
    fun revisitingTitlesReusesLayoutsWithTheSameTypesettingInputs() {
        val shelf = SpineShelfDimensions(328, 14.dp)
        val width = shelf.twoColumnWidthDp
        val original = shelf.titleLayout("春の光", 14f, 211f, width)
        assertNotSame(original, shelf.titleLayout("冬の光", 14f, 211f, width))
        assertNotSame(original, shelf.titleLayout("春の光", 16f, 211f, width))
        assertNotSame(original, shelf.titleLayout("春の光", 14f, 190f, width))
        assertNotSame(original, shelf.titleLayout("春の光", 14f, 211f, width - 1))
        assertSame(original, shelf.titleLayout("春の光", 14f, 211f, width + 1))
    }

    private fun inkBounds(text: String): Rect {
        val bitmap = Bitmap.createBitmap(96, 128, Bitmap.Config.ARGB_8888)
        SpineTitleLayout(text, 64f, bitmap.height.toFloat()).draw(Canvas(bitmap), 48f, 16f, Color.BLACK)
        val ink = Rect()
        for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) {
            if (Color.alpha(bitmap.getPixel(x, y)) > 64) ink.union(x, y, x + 1, y + 1)
        }
        assertTrue("Missing ink for $text", !ink.isEmpty)
        return ink
    }

    @Test
    fun japaneseBracketsDotsAndVowelMarkUseTheirVerticalForms() {
        for (text in listOf("（", "）", "(", ")")) {
            val bounds = inkBounds(text)
            assertTrue("$text should span the column horizontally: $bounds", bounds.width() > 2 * bounds.height())
        }
        assertTrue(inkBounds("（").centerY() > inkBounds("）").centerY())
        for (text in listOf("、", "。")) {
            val bounds = inkBounds(text)
            assertTrue("$text should sit in the upper right of its em: $bounds",
                bounds.centerX() > 48 && bounds.centerY() < 48)
        }
        val vowel = inkBounds("ー")
        assertTrue("Long vowel should run down the column: $vowel", vowel.height() > 2 * vowel.width())
    }

    @Test
    fun longTitleReadsRightToLeftAndTheSecondColumnDoesNotStartWithAStop() {
        val size = 50f
        val limit = 3 * size + 1
        fun bitmap() = Bitmap.createBitmap(180, 185, Bitmap.Config.ARGB_8888)
        val actual = bitmap()
        val expected = bitmap()
        SpineTitleLayout("春夏秋。冬", size, limit, twoColumns = true).draw(Canvas(actual), 90f, 10f, Color.BLACK)
        val canvas = Canvas(expected)
        SpineTitleLayout("春夏", size, limit).draw(canvas, 121f, 10f, Color.BLACK)
        SpineTitleLayout("秋。冬", size, limit).draw(canvas, 59f, 10f, Color.BLACK)
        assertTrue(actual.sameAs(expected))
    }

    @Test
    fun spineColorUsesOnlyTheBindingEdgeAndChoosesContrastingType() {
        val cover = Bitmap.createBitmap(60, 80, Bitmap.Config.ARGB_8888)
        cover.eraseColor(Color.RED)
        val edge = IntArray(6 * 80)
        for (color in listOf(Color.WHITE, Color.BLACK)) {
            edge.fill(color)
            cover.setPixels(edge, 0, 6, 54, 0, 6, 80)
            val sample = requireNotNull(sampleSpineColors(cover))
            assertEquals(androidx.compose.ui.graphics.Color(color), sample.paper)
            assertEquals(color == Color.BLACK, sample.lettering.red > 0.5f)
        }
        edge.fill(Color.TRANSPARENT)
        cover.setPixels(edge, 0, 6, 54, 0, 6, 80)
        assertEquals(null, sampleSpineColors(cover))
    }

    @Test
    fun volumeRibbonFollowsEachPaperColorAndKeepsItsLightNumeralsReadable() {
        val papers = listOf(0xFF7D88AA, 0xFF8E838C, 0xFF82604C, 0xFFC4B2A1, 0xFF897F98, 0xFF464F64)
        val ribbons = papers.map { spineRibbonColor(ComposeColor(it.toInt())) }
        assertEquals(papers.size, ribbons.distinct().size)
        assertTrue(ribbons[0].blue > ribbons[0].red)
        assertTrue(ribbons[2].red > ribbons[2].blue)
        for (paper in papers + listOf(0xFFFFFFFF, 0xFF000000, 0xFFFFFF00, 0xFF00FFFF)) {
            val ribbon = spineRibbonColor(ComposeColor(paper.toInt()))
            assertTrue(ColorUtils.calculateContrast(SpineRibbonText.toArgb(), ribbon.toArgb()) >= 4.5)
        }
    }

    @Test
    fun voicedKanaStayInOneCellAndLatinUsesAWordRun() {
        fun height(text: String) = SpineTitleLayout(text, 64f, 1000f).height
        assertEquals(height("が"), height("か\u3099"), 1f)
        assertTrue(height("日本ii") < height("日本語"))
    }

    @Test
    fun shortTitlesGrowWithinTheBindingAndLongTitlesKeepTheirTypesetting() {
        fun layout(text: String, twoColumns: Boolean = false) = SpineTitleLayout(text, 14f, 211f, twoColumns)
        fun SpineTitleLayout.fontSize(width: Float, height: Float = 211f) = 14f * scaleToFit(width, height, 18f)
        val short = layout("こころ")
        assertEquals(18f, short.fontSize(28f), 0.01f)
        assertEquals(16f, short.fontSize(20f), 0.01f)
        assertTrue(layout("春夏秋冬".repeat(3)).fontSize(28f) in 14.1f..17.9f)
        assertTrue(layout("i".repeat(15)).fontSize(28f) > layout("春".repeat(15)).fontSize(28f))
        for (twoColumns in listOf(true, false)) {
            assertEquals(14f, layout("春夏秋冬".repeat(5), twoColumns).fontSize(60f), 0f)
        }
        assertEquals(14f, layout("").fontSize(28f), 0f)
    }
}
