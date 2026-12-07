package moe.antimony.hoshi.features.reader

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toSize
import java.io.IOException
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val ReaderFullscreenMaxBitmapEdge = 4096
private const val ReaderFullscreenMaxBitmapBytes = 32 * 1024 * 1024
// Wide-gamut decoding can return RGBA_F16.
private const val ReaderFullscreenMaxPixels = ReaderFullscreenMaxBitmapBytes / 8
// A running native decode can outlive cancellation during a viewport change.
private val readerFullscreenBitmapDispatcher = Dispatchers.Default.limitedParallelism(1)

internal suspend fun decodeReaderFullscreenBitmap(
    data: ByteArray,
    viewport: IntSize,
): Bitmap = withContext(readerFullscreenBitmapDispatcher) {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
    val sampleSize = readerFullscreenImageSampleSize(IntSize(bounds.outWidth, bounds.outHeight), viewport)
        ?: throw IOException("Invalid raster image dimensions: ${bounds.outWidth} × ${bounds.outHeight}")
    val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
    val bitmap = BitmapFactory.decodeByteArray(data, 0, data.size, options)
        ?: throw IOException("BitmapFactory could not decode the raster image")
    if (maxOf(bitmap.width, bitmap.height) > ReaderFullscreenMaxBitmapEdge ||
        bitmap.byteCount > ReaderFullscreenMaxBitmapBytes
    ) {
        val details = "Decoded bitmap exceeds the display budget: ${bitmap.width} × ${bitmap.height}, ${bitmap.byteCount} bytes"
        bitmap.recycle()
        throw IOException(details)
    }
    bitmap
}

internal fun readerFullscreenImageSampleSize(image: IntSize, viewport: IntSize): Int? {
    if (image.width <= 0 || image.height <= 0 || viewport.width <= 0 || viewport.height <= 0) return null
    val fitted = readerFullscreenFittedImageSize(image.toSize(), viewport.toSize())
    val maxEdge = (fitted.maxDimension * ReaderFullscreenImageTransform.MAX_SCALE)
        .roundToInt().coerceIn(1, ReaderFullscreenMaxBitmapEdge)
    var sampleSize = 1
    var sampledWidth = image.width
    var sampledHeight = image.height
    while (maxOf(sampledWidth, sampledHeight) > maxEdge ||
        sampledWidth.toLong() * sampledHeight > ReaderFullscreenMaxPixels
    ) {
        sampleSize *= 2
        // Round up to allow for partial blocks at the edges.
        sampledWidth = (image.width - 1) / sampleSize + 1
        sampledHeight = (image.height - 1) / sampleSize + 1
    }
    return sampleSize
}
