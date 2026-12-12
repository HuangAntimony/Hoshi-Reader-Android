package moe.antimony.hoshi.features.reader

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Test

class ReaderFullscreenImageTransformTest {
    private val viewport = Size(width = 1000f, height = 800f)

    @Test
    fun doubleTapZoomCentersTappedImagePointLikeIosZoomRect() {
        val fittedImage = Size(width = 1000f, height = 800f)

        val zoomed = ReaderFullscreenImageTransform().doubleTapZoomTo(
            targetScale = 3f,
            centroid = Offset(x = 250f, y = 300f),
            viewport = viewport,
            fittedImage = fittedImage,
        )

        assertEquals(3f, zoomed.scale, 0.001f)
        assertEquals(750f, zoomed.offset.x, 0.001f)
        assertEquals(300f, zoomed.offset.y, 0.001f)
    }

    @Test
    fun doubleTapNearImageEdgeStopsAtContentBoundary() {
        val fittedImage = Size(width = 1000f, height = 800f)

        val zoomed = ReaderFullscreenImageTransform().doubleTapZoomTo(
            targetScale = 3f,
            centroid = Offset(x = 50f, y = 40f),
            viewport = viewport,
            fittedImage = fittedImage,
        )

        assertEquals(1000f, zoomed.offset.x, 0.001f)
        assertEquals(800f, zoomed.offset.y, 0.001f)
    }

    @Test
    fun pinchZoomUsesGestureCentroidAndPanAsItsAnchor() {
        val fittedImage = Size(width = 1000f, height = 800f)

        val zoomed = ReaderFullscreenImageTransform().transformBy(
            centroid = Offset(x = 260f, y = 300f),
            pan = Offset(x = 10f, y = 0f),
            zoomChange = 2f,
            viewport = viewport,
            fittedImage = fittedImage,
        )

        assertEquals(260f, zoomed.offset.x, 0.001f)
        assertEquals(100f, zoomed.offset.y, 0.001f)
    }

    @Test
    fun panWithoutMarginIsLimitedToTheScaledImageEdges() {
        val fittedImage = Size(width = 1000f, height = 800f)
        val zoomed = ReaderFullscreenImageTransform(scale = 3f)

        val dragged = zoomed.transformBy(
            centroid = Offset.Zero,
            pan = Offset(x = 4000f, y = -4000f),
            zoomChange = 1f,
            viewport = viewport,
            fittedImage = fittedImage,
        )

        assertEquals(1000f, dragged.offset.x, 0.001f)
        assertEquals(-800f, dragged.offset.y, 0.001f)
    }

    @Test
    fun fittedImageThatRemainsSmallerThanViewportCannotLeaveItsCenteredAxis() {
        val fittedImage = Size(width = 400f, height = 800f)
        val zoomed = ReaderFullscreenImageTransform(scale = 2f)

        val dragged = zoomed.transformBy(
            centroid = Offset.Zero,
            pan = Offset(x = 500f, y = 500f),
            zoomChange = 1f,
            viewport = viewport,
            fittedImage = fittedImage,
        )

        assertEquals(0f, dragged.offset.x, 0.001f)
        assertEquals(400f, dragged.offset.y, 0.001f)
    }

    @Test
    fun fittedSizePreservesAspectRatioInsideViewport() {
        assertEquals(
            Size(width = 400f, height = 800f),
            readerFullscreenFittedImageSize(
                image = Size(width = 600f, height = 1200f),
                viewport = viewport,
            ),
        )
    }

    @Test
    fun slightZoomAllowsEqualRoomOnOppositeEdgesAndCountsExistingSpace() {
        val zoomed = ReaderFullscreenImageTransform(scale = 1.1f)
        fun drag(direction: Float, fittedImage: Size) = zoomed.transformBy(
            centroid = Offset.Zero,
            pan = Offset(4000f, 4000f) * direction,
            zoomChange = 1f,
            viewport = viewport,
            fittedImage = fittedImage,
            panMargin = Size(24f, 36f),
        ).offset

        for (direction in listOf(-1f, 1f)) {
            assertEquals(Offset(74f, 76f) * direction, drag(direction, viewport))
            assertEquals(Offset(74f, 21f) * direction, drag(direction, Size(1000f, 700f)))
            assertEquals(0f, drag(direction, Size(1000f, 600f)).y, 0.001f)
        }
    }

    @Test
    fun draggingDuringCornerZoomTakesOverWithoutSnappingToTheLetterbox() {
        val frame = ReaderFullscreenImageTransform(scale = 1.5f, offset = Offset(250f, 80f))
        fun drag(pan: Offset, zoom: Float = 1f) = frame.transformBy(
            centroid = Offset(500f, 400f),
            pan = pan,
            zoomChange = zoom,
            viewport = viewport,
            fittedImage = Size(1000f, 500f),
            panMargin = Size(24f, 24f),
        ).offset

        assertEquals(Offset(240f, 80f), drag(Offset(-10f, 0f)))
        assertEquals(80f, drag(Offset(0f, 100f)).y, 0.001f)
        assertEquals(60f, drag(Offset(0f, -20f)).y, 0.001f)
        assertEquals(0f, drag(Offset(0f, -400f)).y, 0.001f)
        assertEquals(40f, drag(Offset.Zero, zoom = 1.25f / 1.5f).y, 0.001f)
    }

    @Test
    fun unzoomedImageResetsBothOffsets() {
        val centered = ReaderFullscreenImageTransform(offset = Offset(100f, -200f)).constrainedTo(
            viewport = viewport,
            fittedImage = viewport,
            panMargin = Size(24f, 36f),
        )

        assertEquals(ReaderFullscreenImageTransform(), centered)
    }
}
