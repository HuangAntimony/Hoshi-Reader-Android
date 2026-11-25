package moe.antimony.hoshi.features.bookshelf

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BookSpineProjectionTest {
    @Test
    fun spineThicknessInterpolatesByCharacterCountAndCapsLongBooks() {
        val shelf = SpineShelfDimensions(328, 14.dp)
        val cases = listOf(
            null to 49, -1 to 49, 0 to 37, 2_000 to 37, 50_000 to 41, 85_000 to 44,
            100_000 to 47, 120_000 to 51, 150_000 to 57, 175_000 to 61, 200_000 to 65,
            225_000 to 67, 249_999 to 68, 250_000 to 69, 250_001 to 69, Int.MAX_VALUE to 69,
        )
        for ((characters, width) in cases) {
            assertEquals("Width for $characters characters", width, shelf.slotWidthDp(characters))
        }
    }

    @Test
    fun thickerBooksKeepTheirRelativeWidthsAsTheShelfGrows() {
        val books = listOf(0, 85_000, 150_000, 200_000, 250_000, 300_000)
        fun widths(rowWidth: Int) = books.map(SpineShelfDimensions(rowWidth, 14.dp)::slotWidthDp)
        assertEquals(listOf(37, 44, 57, 65, 69, 69), widths(328))
        assertEquals(listOf(42, 50, 65, 75, 79, 79), widths(504))
        assertEquals(listOf(44, 53, 68, 78, 83, 83), widths(568))
        assertEquals(widths(568), widths(900))
    }

    @Test
    fun heightKeepsThePhoneToTabletScaleRange() {
        fun height(rowWidth: Int) = SpineShelfDimensions(rowWidth, 14.dp).bookHeight.value
        assertEquals(245f, height(320), 0.1f)
        assertEquals(250f, height(352), 0.2f)
        assertEquals(281f, height(504), 0.2f)
        assertEquals(294f, height(568), 0.1f)
        assertEquals(height(568), height(900), 0f)
    }

    @Test
    fun variableWidthsWrapInOrderAndCollapsedShelvesUseTheSameFirstRow() {
        val books = listOf(0, 120_000, 2_000_000, null, 5_000)
        val rowWidth = 37 + 51
        fun pack(width: Int, collapsed: Boolean) =
            packSpineRows(books, SpineShelfDimensions(width, 14.dp), firstRowOnly = collapsed) { it }
        val rows = pack(rowWidth, false)
        assertEquals(listOf(0, 120_000), rows.first().map { it.entry })
        assertEquals(listOf(0, 37), rows.first().map { it.startDp })
        assertTrue(rows.all { it.first().startDp == 0 })
        assertEquals(books, rows.flatten().map { it.entry })
        assertTrue(rows.all { row -> row.sumOf { it.widthDp } <= rowWidth })
        assertEquals(rows.take(1), pack(rowWidth, true))
        assertEquals(listOf(0), pack(rowWidth - 1, true).single().map { it.entry })
        assertEquals(12, pack(12, true).single().single().widthDp)
    }

    @Test
    fun spineStartsInItsSlotAndBothFacesRotateAboutTheSameEdge() {
        val rest = PulledBookGeometry(36f, 180f, 0f)
        assertArrayEquals(floatArrayOf(0f, 0f, 36f, 0f, 36f, 180f, 0f, 180f), rest.corners(false), 0.001f)
        for (progress in listOf(0f, 0.1f, 0.5f, 1f)) {
            val book = PulledBookGeometry(36f, 180f, progress)
            val cover = book.corners(true)
            val spine = book.corners(false)
            assertEquals(cover[2], spine[0], 0f)
            assertEquals(cover[3], spine[1], 0f)
            assertEquals(cover[4], spine[6], 0f)
            assertEquals(cover[5], spine[7], 0f)
            if (progress > 0f) assertTrue(cover[0] < spine[0] && spine[0] < spine[2])
        }
    }

    @Test
    fun pullFitsBothRowEdgesThroughoutTheAnimation() {
        for (progress in listOf(0f, 0.25f, 0.5f, 0.75f, 1f)) {
            val natural = PulledBookGeometry(36f, 204f, progress)
            for (slotLeft in listOf(0f, 37f, 150f, 303f)) {
                val fitted = PulledBookGeometry(36f, 204f, progress, -slotLeft, 340f - slotLeft)
                val cover = fitted.corners(true)
                val spine = fitted.corners(false)
                assertTrue(minOf(cover[0], spine[0]) + slotLeft >= -0.001f)
                assertTrue(spine[2] + slotLeft <= 340.001f)
                assertEquals(cover[2], spine[0], 0f)
                assertEquals(natural.corners(true)[2] - natural.corners(true)[0], cover[2] - cover[0], 0.001f)
                if (progress == 0f || slotLeft == 150f) {
                    assertArrayEquals(natural.corners(false), spine, 0.001f)
                }
            }
        }
        val narrow = PulledBookGeometry(36f, 204f, 1f, 0f, 80f)
        assertEquals(0f, narrow.corners(true)[0], 0.001f)
        assertEquals(80f, narrow.corners(false)[2], 0.001f)
    }

    @Test
    fun fullPullTurnsTheCoverTowardTheReaderWithTheSpineOnTheRight() {
        val book = PulledBookGeometry(36f, 212f, 1f)
        assertArrayEquals(floatArrayOf(-76.212f, -11.697f, 36.320f, -21.779f,
            36.320f, 207.790f, -76.212f, 199.759f), book.corners(true), 0.002f)
        assertArrayEquals(floatArrayOf(36.320f, -21.779f, 59.171f, -18.308f,
            59.171f, 205.025f, 36.320f, 207.790f), book.corners(false), 0.002f)
    }
}
