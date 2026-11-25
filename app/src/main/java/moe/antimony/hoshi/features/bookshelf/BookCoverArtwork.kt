package moe.antimony.hoshi.features.bookshelf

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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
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
    title: String,
    author: String?,
    coverSource: BookCoverSource?,
    coverMode: BookshelfCoverMode,
    modifier: Modifier = Modifier,
    neutralFallback: Boolean = false,
    threeDimensional: Boolean = true,
) {
    val eInk = LocalHoshiEInkMode.current
    val finish = if (threeDimensional) {
        Modifier.bookCover3D(eInk)
    } else {
        val shape = RoundedCornerShape(7.dp)
        val border = if (LocalHoshiDarkTheme.current) Color.White.copy(alpha = 0.18f) else Color.Black.copy(alpha = 0.06f)
        Modifier.clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f))
            .border(BorderStroke(1.dp, border), shape)
            .padding(3.dp)
            .clip(RoundedCornerShape(6.dp))
    }
    BookCoverFace(title, coverSource, coverMode, modifier.fillMaxWidth().aspectRatio(BookCoverAspectRatio).then(finish)) {
        BookCoverFallback(title, author, Modifier.fillMaxSize(), neutral = neutralFallback || eInk)
    }
}

@Composable
internal fun BookCoverFace(
    title: String,
    coverSource: BookCoverSource?,
    coverMode: BookshelfCoverMode,
    modifier: Modifier,
    fallback: @Composable () -> Unit = {},
) {
    val artwork = resolveBookCoverArtwork(coverMode, Build.VERSION.SDK_INT, coverSource)
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainer),
        contentAlignment = Alignment.Center,
    ) {
        val source = artwork.coverSource
        var showFallback by remember(source) { mutableStateOf(source == null) }
        if (showFallback) fallback()
        if (source != null) {
            val image: @Composable (Modifier) -> Unit = { imageModifier ->
                AsyncImage(
                    model = source,
                    contentDescription = if (showFallback) null else title,
                    contentScale = ContentScale.Crop,
                    onLoading = { showFallback = true },
                    onSuccess = { showFallback = false },
                    onError = { showFallback = true },
                    modifier = imageModifier.fillMaxSize(),
                )
            }
            if (artwork.blur) {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    image(Modifier.blur(maxWidth * CoverBlurRadiusFraction, BlurredEdgeTreatment.Rectangle))
                }
            } else {
                image(Modifier)
            }
        }
    }
}

@Composable
private fun BookCoverFallback(
    title: String,
    author: String?,
    modifier: Modifier = Modifier,
    neutral: Boolean = false,
) {
    val coverTextColor = if (neutral) MaterialTheme.colorScheme.onSurface else Color.White
    val background = if (neutral) {
        Modifier.background(MaterialTheme.colorScheme.surfaceContainer)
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
    BoxWithConstraints(modifier.then(background)) {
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
