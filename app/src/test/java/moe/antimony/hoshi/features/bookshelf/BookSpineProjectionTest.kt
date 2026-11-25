package moe.antimony.hoshi.features.bookshelf

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BookSpineProjectionTest {
    @Test
    fun spineThicknessInterpolatesByCharacterCountAndCapsLongBooks() {
        val cases = listOf(
            null to 40, -1 to 40, 0 to 28, 2_000 to 28, 50_000 to 32, 85_000 to 35,
            100_000 to 38, 120_000 to 42, 150_000 to 48, 175_000 to 52, 200_000 to 56,
            225_000 to 58, 249_999 to 59, 250_000 to 60, 250_001 to 60, Int.MAX_VALUE to 60,
        )
        for ((characters, width) in cases) {
            assertEquals("Width for $characters characters", width, spineWidth(characters))
        }
    }

    @Test
    fun thickerBooksKeepTheirRelativeWidthsAsTheShelfGrows() {
        val books = listOf(150_000, 200_000, 250_000, 300_000)
        fun widths(rowWidth: Int) = packSpineRows(books, rowWidth, firstRowOnly = false) { it }
            .single().map { it.widthDp }
        assertEquals(listOf(48, 56, 60, 60), widths(328))
        assertEquals(listOf(55, 64, 69, 69), widths(504))
        assertEquals(listOf(58, 67, 72, 72), widths(568))
        assertEquals(widths(568), widths(900))
        assertEquals(9, packSpineRows(List(10) { 150_000 }, 504, firstRowOnly = true) { it }.single().size)
    }

    @Test
    fun variableWidthsWrapInOrderAndCollapsedShelvesUseTheSameFirstRow() {
        val books = listOf(0, 120_000, 2_000_000, null, 5_000)
        val rowWidth = spineWidth(0) + spineWidth(120_000)
        val rows = packSpineRows(books, rowWidth, firstRowOnly = false) { it }
        assertEquals(listOf(0, 120_000), rows.first().map { it.entry })
        assertEquals(listOf(0, 28), rows.first().map { it.startDp })
        assertTrue(rows.all { it.first().startDp == 0 })
        assertEquals(books, rows.flatten().map { it.entry })
        assertTrue(rows.all { row -> row.sumOf { it.widthDp } <= rowWidth })
        assertEquals(rows.take(1), packSpineRows(books, rowWidth, firstRowOnly = true) { it })
        assertEquals(listOf(0), packSpineRows(books, rowWidth - 1, firstRowOnly = true) { it }.single().map { it.entry })
        assertEquals(12, packSpineRows(books, 12, firstRowOnly = true) { it }.single().single().widthDp)
        assertTrue(spineWidth(120_000) < spineWidth(2_000_000))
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
