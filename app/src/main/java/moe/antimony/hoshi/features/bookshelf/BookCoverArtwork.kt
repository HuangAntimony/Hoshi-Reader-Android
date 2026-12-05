package moe.antimony.hoshi.features.bookshelf

import android.content.Context
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.maxBitmapSize
import coil3.size.Precision
import coil3.size.Scale
import coil3.size.Size
import moe.antimony.hoshi.ui.theme.LocalHoshiDarkTheme
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode

internal data class BookCoverArtwork(
    val coverSource: BookCoverSource?,
    val blur: Boolean,
)

internal fun resolveBookCoverArtwork(
    coverMode: BookshelfCoverMode,
    apiLevel: Int,
    coverSource: BookCoverSource?,
): BookCoverArtwork = when {
    coverSource == null -> BookCoverArtwork(coverSource = null, blur = false)
    coverMode == BookshelfCoverMode.Hide -> BookCoverArtwork(coverSource = null, blur = false)
    coverMode == BookshelfCoverMode.Blur && apiLevel < Build.VERSION_CODES.S ->
        BookCoverArtwork(coverSource = null, blur = false)
    coverMode == BookshelfCoverMode.Blur -> BookCoverArtwork(coverSource = coverSource, blur = true)
    else -> BookCoverArtwork(coverSource = coverSource, blur = false)
}

internal fun coverFallbackHash(title: String): ULong =
    title.encodeToByteArray().fold(FnvOffsetBasis) { hash, byte ->
        (hash xor byte.toUByte().toULong()) * FnvPrime
    }

@Composable
internal fun BookCoverCard(
    bookId: String,
    title: String,
    author: String?,
    coverSource: BookCoverSource?,
    coverMode: BookshelfCoverMode,
    modifier: Modifier = Modifier,
    neutralFallback: Boolean = false,
    threeDimensional: Boolean = true,
    bitmapLimit: Size? = null,
    dimmed: Boolean = false,
) = SizedBookCoverCard(
    bookId, title, author, coverSource, coverMode,
    modifier.fillMaxWidth().aspectRatio(BookCoverAspectRatio),
    neutralFallback, threeDimensional, bitmapLimit, dimmed,
)

@Composable
internal fun SizedBookCoverCard(
    bookId: String,
    title: String,
    author: String?,
    coverSource: BookCoverSource?,
    coverMode: BookshelfCoverMode,
    modifier: Modifier,
    neutralFallback: Boolean = false,
    threeDimensional: Boolean = true,
    bitmapLimit: Size? = null,
    dimmed: Boolean = false,
) {
    val eInk = LocalHoshiEInkMode.current
    val finish = if (threeDimensional) {
        if (eInk) Modifier else Modifier.bookCover3D()
    } else {
        val shape = RoundedCornerShape(7.dp)
        val border = if (LocalHoshiDarkTheme.current) Color.White.copy(alpha = 0.18f) else Color.Black.copy(alpha = 0.06f)
        Modifier.clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f))
            .border(BorderStroke(1.dp, border), shape)
            .padding(3.dp)
            .clip(RoundedCornerShape(6.dp))
    }
    BookCoverFace(
        title, author, coverSource, coverMode, modifier.then(finish).dimBookCover(dimmed),
        fallbackColors = fallbackSpineColors(bookId, coverMode, eInk),
        useGradientForHiddenCover = !neutralFallback && !eInk,
        bitmapLimit = bitmapLimit,
    )
}

internal fun Modifier.dimBookCover(dimmed: Boolean): Modifier = if (dimmed) drawWithContent {
    drawContent()
    drawRect(Color.Black.copy(alpha = 0.3f))
} else this

@Composable
internal fun BookCoverFace(
    title: String,
    author: String?,
    coverSource: BookCoverSource?,
    coverMode: BookshelfCoverMode,
    modifier: Modifier,
    fallbackColors: SpineColors,
    useGradientForHiddenCover: Boolean = false,
    bitmapLimit: Size? = null,
) {
    val artwork = resolveBookCoverArtwork(coverMode, Build.VERSION.SDK_INT, coverSource)
    val surface = modifier.background(MaterialTheme.colorScheme.surfaceContainer)
    val source = artwork.coverSource
    if (source == null) {
        Box(surface, contentAlignment = Alignment.Center) {
            BookCoverFallback(title, author, if (coverSource != null && useGradientForHiddenCover) null else fallbackColors)
        }
        return
    }
    val model = if (bitmapLimit == null) source else {
        val context = LocalContext.current
        remember(context, source, bitmapLimit) {
            limitedCoverRequest(context, source, bitmapLimit)
        }
    }
    var loadFailed by remember(model, artwork.blur) { mutableStateOf(false) }
    val image: @Composable (Modifier) -> Unit = { imageModifier ->
        AsyncImage(
            model = model,
            contentDescription = if (loadFailed) null else title,
            contentScale = ContentScale.Crop,
            onError = { loadFailed = true },
            modifier = imageModifier,
        )
    }
    when {
        loadFailed -> Box(surface, contentAlignment = Alignment.Center) {
            BookCoverFallback(title, author, fallbackColors)
        }
        artwork.blur -> BoxWithConstraints(surface) {
            image(Modifier.fillMaxSize().blur(maxWidth * CoverBlurRadiusFraction, BlurredEdgeTreatment.Rectangle))
        }
        else -> image(surface)
    }
}

internal fun limitedCoverRequest(context: Context, source: BookCoverSource, limit: Size): ImageRequest =
    ImageRequest.Builder(context)
        .data(source)
        // Fit the portrait inside the bitmap limit. Filling a square makes Coil reject that
        // portrait on the next memory-cache lookup. The view still crops it to the cover face.
        .scale(Scale.FIT)
        .precision(Precision.INEXACT)
        .maxBitmapSize(limit)
        .memoryCacheKeyExtra("hoshi:bitmapLimit", limit.toString())
        .build()

@Composable
private fun BookCoverFallback(
    title: String,
    author: String?,
    colors: SpineColors?,
) {
    val coverTextColor = colors?.lettering ?: Color.White
    val background = if (colors != null) {
        Modifier.background(colors.paper)
    } else {
        val hue = (coverFallbackHash(title) % 3_600uL).toFloat() / 10f
        Modifier.background(
            Brush.linearGradient(
                listOf(
                    Color.hsv(hue, saturation = 0.42f, value = 0.6f),
                    Color.hsv((hue + 21.6f) % 360f, saturation = 0.58f, value = 0.366f),
                ),
            ),
        )
    }
    BoxWithConstraints(Modifier.fillMaxSize().then(background)) {
        val scale = maxWidth.value / 150f
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = (12f * scale).dp,
                    top = (20f * scale).dp,
                    end = (12f * scale).dp,
                    bottom = (12f * scale).dp,
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = title,
                color = coverTextColor,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                autoSize = TextAutoSize.StepBased(
                    minFontSize = (9f * scale).sp,
                    maxFontSize = (15f * scale).sp,
                    stepSize = (0.5f * scale).coerceAtLeast(0.1f).sp,
                ),
                maxLines = 5,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(
                Modifier
                    .weight(1f)
                    .heightIn(min = (12f * scale).dp),
            )
            author?.takeIf { it.isNotBlank() }?.let { value ->
                Text(
                    text = value,
                    color = coverTextColor.copy(alpha = 0.75f),
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    autoSize = TextAutoSize.StepBased(
                        minFontSize = (7.2f * scale).sp,
                        maxFontSize = (12f * scale).sp,
                        stepSize = (0.5f * scale).coerceAtLeast(0.1f).sp,
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

internal const val BookCoverAspectRatio = 0.709f
private const val CoverBlurRadiusFraction = 0.05f
private const val FnvOffsetBasis = 0xcbf29ce484222325uL
private const val FnvPrime = 0x100000001b3uL
