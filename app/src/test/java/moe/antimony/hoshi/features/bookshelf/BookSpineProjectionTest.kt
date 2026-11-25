package moe.antimony.hoshi.features.bookshelf

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BookSpineProjectionTest {
    @Test
    fun variableWidthsWrapInOrderAndCollapsedShelvesUseTheSameFirstRow() {
        val books = listOf(0, 120_000, 2_000_000, null, 5_000)
        val rows = packSpineRows(books, 72, firstRowOnly = false) { it }
        assertEquals(listOf(0, 120_000), rows.first().map { it.entry })
        assertEquals(books, rows.flatten().map { it.entry })
        assertTrue(rows.all { row -> row.sumOf { it.widthDp } <= 72 })
        assertEquals(rows.take(1), packSpineRows(books, 72, firstRowOnly = true) { it })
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
    fun titleLengthChangesRestingHeightButFullCoverPreviewsShareOneFormat() {
        val short = spineHeight(0f)
        val long = spineHeight(1_000f)
        assertEquals(16f, long - short, 0.001f)
        assertTrue(spineHeight(80f) in (short + 1f)..(long - 1f))
        fun projectedHeight(height: Float): Float {
            val cover = PulledBookGeometry(32f, height, 1f).corners(true)
            return cover[5] - cover[3]
        }
        assertEquals(projectedHeight(short), projectedHeight(long), 0.25f)
    }

    @Test
    fun fullPullMatchesTheReferencePerspectiveWithTheFrontCoverOnTheLeft() {
        val book = PulledBookGeometry(36f, 180f, 1f)
        assertArrayEquals(floatArrayOf(-47.249f, -11.343f, 33.802f, -20.221f,
            33.802f, 174.287f, -47.249f, 167.497f), book.corners(true), 0.002f)
        assertArrayEquals(floatArrayOf(33.802f, -20.221f, 61.678f, -17.673f,
            61.678f, 172.338f, 33.802f, 174.287f), book.corners(false), 0.002f)
    }
}
