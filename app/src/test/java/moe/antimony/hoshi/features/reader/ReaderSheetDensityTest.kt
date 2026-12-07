package moe.antimony.hoshi.features.reader

import org.junit.Assert.assertEquals
import org.junit.Test

class ReaderSheetDensityTest {
    @Test
    fun readerSheetRowsUseCompactVerticalMetrics() {
        val metrics = readerSheetDensityMetrics()

        assertEquals(6, metrics.chapterRowVerticalPaddingDp)
        assertEquals(6, metrics.appearanceRowVerticalPaddingDp)
        assertEquals(6, metrics.sasayakiRowVerticalPaddingDp)
    }
}
