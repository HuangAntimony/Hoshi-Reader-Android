package moe.antimony.hoshi.features.reader

import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReaderFullscreenBitmapTest {
    private val phoneViewport = IntSize(1080, 2400)

    @Test
    fun spreadIsSampledBeforeDecoding() {
        assertEquals(4, readerFullscreenImageSampleSize(IntSize(8956, 6400), phoneViewport))
    }

    @Test
    fun longThinImageIsLimitedEvenWhenItsPixelCountFits() {
        assertEquals(4, readerFullscreenImageSampleSize(IntSize(8193, 60), phoneViewport))
    }

    @Test
    fun squareImageIsSampledWhenTheEdgeFitsButTheByteBudgetDoesNot() {
        assertEquals(2, readerFullscreenImageSampleSize(IntSize(4096, 4096), phoneViewport))
    }

    @Test
    fun ordinaryImageKeepsDetailForZoom() {
        assertEquals(1, readerFullscreenImageSampleSize(IntSize(1800, 1200), phoneViewport))
    }

    @Test
    fun smallViewportLimitsResolutionToDetailThatCanBeShownAtFullZoom() {
        assertEquals(2, readerFullscreenImageSampleSize(IntSize(1600, 1200), IntSize(160, 120)))
    }

    @Test
    fun invalidImageOrPendingLayoutCannotStartDecode() {
        assertNull(readerFullscreenImageSampleSize(IntSize(-1, -1), phoneViewport))
        assertNull(readerFullscreenImageSampleSize(IntSize(200, 300), IntSize(1080, 0)))
    }
}
