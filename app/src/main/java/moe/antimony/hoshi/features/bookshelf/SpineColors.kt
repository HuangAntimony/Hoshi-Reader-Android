package moe.antimony.hoshi.features.bookshelf

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.util.LruCache
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.createBitmap
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Precision
import coil3.size.Scale
import coil3.toBitmap
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

internal data class SpineColors(val paper: Color, val lettering: Color)

internal val SpineRibbonText = Color(0xFFFFF6E8)

internal fun spineRibbonColor(paper: Color): Color {
    val (lightness, a, b) = paper.convert(ColorSpaces.Oklab)
    return Color(
        red = (lightness * 0.68f).coerceIn(0.19f, 0.52f),
        green = a * 0.88f,
        blue = b * 0.88f,
        colorSpace = ColorSpaces.Oklab,
    ).convert(ColorSpaces.Srgb)
}

private val lightLettering = Color(0xFFEFE8DB)
private val darkLettering = Color(0xFF17130F)
private val uncoveredSpines = listOf(
    Color(0xFF2C3554), Color(0xFF5A2B22), Color(0xFF34452F), Color(0xFF4A2F47),
    Color(0xFF3A4046), Color(0xFF5C4520), Color(0xFF262329), Color(0xFF234447),
)
private val sampledSpines = LruCache<BookCoverSource, SpineColors>(512)

@Composable
internal fun fallbackSpineColors(id: String, coverMode: BookshelfCoverMode, ink: Boolean): SpineColors {
    if (ink || coverMode == BookshelfCoverMode.Hide) {
        val theme = MaterialTheme.colorScheme
        return SpineColors(theme.surfaceContainer, theme.onSurface)
    }
    val index = (id.hashCode().toUInt() % uncoveredSpines.size.toUInt()).toInt()
    return SpineColors(uncoveredSpines[index], lightLettering)
}

@Composable
internal fun rememberSpineColors(id: String, source: BookCoverSource?, coverMode: BookshelfCoverMode, ink: Boolean): SpineColors {
    if (source == null || ink || coverMode == BookshelfCoverMode.Hide) {
        return fallbackSpineColors(id, coverMode, ink)
    }
    val cached = remember(source) { sampledSpines.get(source) }
    if (cached != null) return cached
    val context = LocalContext.current
    val fallback = fallbackSpineColors(id, coverMode, ink)
    val colors = key(source) {
        produceState(fallback) {
            val loader = SingletonImageLoader.get(context)
            val palette = withContext(Dispatchers.IO) {
                cachedSpineColors(loader.diskCache, source) {
                    val request = ImageRequest.Builder(context)
                        .data(source)
                        .size(60, 96)
                        .scale(Scale.FIT)
                        .precision(Precision.EXACT)
                        .allowHardware(false)
                        .memoryCachePolicy(CachePolicy.DISABLED)
                        .build()
                    val result = loader.execute(request) as? SuccessResult ?: return@cachedSpineColors null
                    sampleSpineColors(result.image.toBitmap())
                }
            } ?: return@produceState
            sampledSpines.put(source, palette)
            value = palette
        }
    }
    return colors.value
}

/** Called on IO. The cover fingerprint invalidates both the thumbnail and its sampled color. */
internal suspend fun cachedSpineColors(
    disk: DiskCache?, source: BookCoverSource, sample: suspend () -> SpineColors?,
): SpineColors? {
    if (disk == null) return sample()
    val key = "hoshi-spine-color-v1:${source.cacheKey}"
    try {
        disk.openSnapshot(key)?.use { entry ->
            val argb = disk.fileSystem.read(entry.data) { readInt() }
            if (argb ushr 24 == 255) return spineColorsForPaper(Color(argb))
        }
    } catch (_: IOException) {
        // A missing or incomplete derivative can be sampled again.
    }
    val colors = sample() ?: return null
    try {
        disk.openEditor(key)?.let { editor ->
            try {
                disk.fileSystem.write(editor.data) { writeInt(colors.paper.toArgb()) }
                editor.commit()
            } catch (error: IOException) {
                editor.abort()
                throw error
            }
        }
    } catch (_: IOException) {
        // The live palette is still usable when the cache is full or unavailable.
    }
    return colors
}

/** The rightmost strip of a Japanese front cover meets the binding. */
internal fun sampleSpineColors(thumbnail: Bitmap): SpineColors? {
    val sample = createBitmap(4, 8)
    val pixels = IntArray(32)
    try {
        val strip = (thumbnail.width * 0.1f).roundToInt().coerceAtLeast(1)
        Canvas(sample).drawBitmap(thumbnail, Rect(thumbnail.width - strip, 0, thumbnail.width, thumbnail.height),
            Rect(0, 0, 4, 8), Paint(Paint.FILTER_BITMAP_FLAG))
        sample.getPixels(pixels, 0, 4, 0, 0, 4, 8)
    } finally {
        sample.recycle()
    }
    var red = 0
    var green = 0
    var blue = 0
    var totalAlpha = 0
    for (pixel in pixels) {
        val alpha = pixel ushr 24
        totalAlpha += alpha
        red += (pixel ushr 16 and 255) * alpha
        green += (pixel ushr 8 and 255) * alpha
        blue += (pixel and 255) * alpha
    }
    if (totalAlpha == 0) return null
    val paper = Color((red.toFloat() / totalAlpha).roundToInt(), (green.toFloat() / totalAlpha).roundToInt(),
        (blue.toFloat() / totalAlpha).roundToInt())
    return spineColorsForPaper(paper)
}

private fun spineColorsForPaper(paper: Color): SpineColors {
    val luma = 0.2126f * paper.red + 0.7152f * paper.green + 0.0722f * paper.blue
    return SpineColors(paper, if (luma > 0.55f) darkLettering else lightLettering)
}
