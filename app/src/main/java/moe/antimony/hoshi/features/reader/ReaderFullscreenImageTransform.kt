package moe.antimony.hoshi.features.reader

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

internal data class ReaderFullscreenImageTransform(
    val scale: Float = MIN_SCALE,
    val offset: Offset = Offset.Zero,
) {
    fun doubleTapZoomTo(
        targetScale: Float,
        centroid: Offset,
        viewport: Size,
        fittedImage: Size,
    ): ReaderFullscreenImageTransform {
        val nextScale = targetScale.coerceIn(MIN_SCALE, MAX_SCALE)
        if (nextScale <= MIN_SCALE) return ReaderFullscreenImageTransform()

        val center = Offset(viewport.width / 2f, viewport.height / 2f)
        val tappedImagePoint = (centroid - center - offset) / scale
        val nextOffset = tappedImagePoint * -nextScale
        return ReaderFullscreenImageTransform(nextScale, nextOffset).constrainedTo(viewport, fittedImage)
    }

    fun transformBy(
        centroid: Offset,
        pan: Offset,
        zoomChange: Float,
        viewport: Size,
        fittedImage: Size,
        panMargin: Size = Size.Zero,
    ): ReaderFullscreenImageTransform {
        val nextScale = (scale * zoomChange).coerceIn(MIN_SCALE, MAX_SCALE)
        if (nextScale <= MIN_SCALE) return ReaderFullscreenImageTransform()

        val ratio = nextScale / scale
        val center = Offset(viewport.width / 2f, viewport.height / 2f)
        val anchor = centroid - center
        val nextOffset = (offset - anchor) * ratio + anchor + pan * ratio
        return ReaderFullscreenImageTransform(nextScale, nextOffset).constrainedTo(
            viewport, fittedImage, panMargin, previous = this,
        )
    }

    fun constrainedTo(
        viewport: Size,
        fittedImage: Size,
        panMargin: Size = Size.Zero,
        previous: ReaderFullscreenImageTransform? = null,
    ): ReaderFullscreenImageTransform {
        if (scale <= MIN_SCALE) return ReaderFullscreenImageTransform()

        fun clamp(value: Float, before: Float, image: Float, space: Float): Float {
            // Space already visible around a fitted image counts towards the margin.
            fun limit(atScale: Float) = max(0f, (image * atScale - space) / 2f)
            val bound = limit(scale)
            if (previous == null || previous.scale <= MIN_SCALE || abs(before) <= limit(previous.scale)) {
                return value.coerceIn(-bound, bound)
            }
            // A corner zoom can be interrupted outside the normal bounds. Let the gesture
            // move back from that frame without a jump or dragging the image farther out.
            val held = before * min(1f, (scale - MIN_SCALE) / (previous.scale - MIN_SCALE))
            return value.coerceIn(min(-bound, held), max(bound, held))
        }

        val before = previous?.offset ?: Offset.Zero
        return copy(
            offset = Offset(
                x = clamp(offset.x, before.x, fittedImage.width, viewport.width - 2f * panMargin.width),
                y = clamp(offset.y, before.y, fittedImage.height, viewport.height - 2f * panMargin.height),
            ),
        )
    }

    companion object {
        const val MIN_SCALE = 1f
        const val MAX_SCALE = 5f
    }
}

internal fun readerFullscreenFittedImageSize(image: Size, viewport: Size): Size {
    if (image.width <= 0f || image.height <= 0f || viewport.width <= 0f || viewport.height <= 0f) {
        return Size.Zero
    }
    val fittedScale = min(viewport.width / image.width, viewport.height / image.height)
    return Size(width = image.width * fittedScale, height = image.height * fittedScale)
}
