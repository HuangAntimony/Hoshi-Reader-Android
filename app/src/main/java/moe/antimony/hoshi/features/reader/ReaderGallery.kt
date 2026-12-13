package moe.antimony.hoshi.features.reader

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.graphics.scale
import java.io.File
import java.net.URI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.antimony.hoshi.R
import moe.antimony.hoshi.epub.EpubBook
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode
import moe.antimony.hoshi.ui.theme.hoshiSurfaces

private const val ReaderGalleryMaxPixelSize = 1600
private const val ThumbnailMaxPixelSize = 200
private val ThumbnailWidth = 36.dp
private val ThumbnailShape = RoundedCornerShape(3.dp)
private val thumbnailDispatcher = Dispatchers.IO.limitedParallelism(2)

internal fun EpubBook.galleryResourceUrl(path: String): String? {
    val rawPath = path.trim().replace('\\', '/')
    if (rawPath.isBlank() || rawPath.startsWith('/') || rawPath.startsWith("//")) return null
    val normalized = File(rawPath).normalize().invariantSeparatorsPath
    if (normalized == ".." || normalized.startsWith("../")) return null
    return URI(
        "https",
        "appassets.androidplatform.net",
        "/epub/$normalized",
        null,
    ).toASCIIString()
}

@Composable
internal fun ReaderGalleryTab(
    book: EpubBook,
    onImageSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val images = book.bookInfo.images.orEmpty()
    if (images.isEmpty()) {
        ReaderGoToEmptyState(
            icon = Icons.Rounded.PhotoLibrary,
            text = stringResource(R.string.reader_no_images),
            modifier = modifier,
        )
        return
    }
    key(images) {
        val pager = rememberPagerState { images.size }
        BoxWithConstraints(modifier.padding(vertical = 8.dp)) {
            // The Contents header and tabs leave little height for an illustration on landscape phones.
            if (maxHeight < 240.dp && maxWidth >= 400.dp) {
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    ReaderGalleryPages(book, images, pager, onImageSelected, Modifier.weight(2f))
                    ReaderGalleryStrip(book, images, pager, Modifier.weight(1f))
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ReaderGalleryPages(book, images, pager, onImageSelected, Modifier.weight(1f))
                    ReaderGalleryStrip(book, images, pager, Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun ReaderGalleryPages(
    book: EpubBook,
    images: List<String>,
    pager: PagerState,
    onImageSelected: (String) -> Unit,
    modifier: Modifier,
) {
    HorizontalPager(pager, modifier.fillMaxSize()) { index ->
        ReaderGalleryImage(
            book = book,
            path = images[index],
            thumbnail = false,
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp).clickable {
                if (!pager.isScrollInProgress) onImageSelected(images[index])
            },
        )
    }
}

@Composable
private fun ReaderGalleryStrip(
    book: EpubBook,
    images: List<String>,
    pager: PagerState,
    modifier: Modifier,
) {
    val selected = pager.targetPage
    val selectPage = rememberReaderPagerSelection(pager, animateDistantPages = true)
    val strip = rememberLazyListState()
    val eInkMode = LocalHoshiEInkMode.current
    val thumbWidth = with(LocalDensity.current) { ThumbnailWidth.roundToPx() }
    var width by remember { mutableIntStateOf(0) }
    LaunchedEffect(selected, width, thumbWidth, eInkMode) {
        if (width == 0) return@LaunchedEffect
        val offset = (thumbWidth - width) / 2
        if (eInkMode) strip.scrollToItem(selected, offset) else strip.animateScrollToItem(selected, offset)
    }
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.reader_gallery_position, selected + 1, images.size),
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            color = hoshiSurfaces.muted,
        )
        LazyRow(
            state = strip,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).onSizeChanged { width = it.width },
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        ) {
            items(images.size) { index ->
                val active = index == selected
                val outline = if (active) Modifier.border(2.dp, hoshiSurfaces.content, ThumbnailShape) else Modifier
                ReaderGalleryImage(
                    book = book,
                    path = images[index],
                    thumbnail = true,
                    modifier = Modifier.size(ThumbnailWidth, 50.dp)
                        .alpha(if (active || eInkMode) 1f else 0.6f)
                        .then(outline)
                        .clip(ThumbnailShape)
                        .background(hoshiSurfaces.group)
                        .selectable(selected = active, onClick = { selectPage(index) }),
                )
            }
        }
    }
}

@Composable
private fun ReaderGalleryImage(
    book: EpubBook,
    path: String,
    thumbnail: Boolean,
    modifier: Modifier = Modifier,
) {
    var image by remember(book, path, thumbnail) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(book, path, thumbnail) {
        val maxSize = if (thumbnail) ThumbnailMaxPixelSize else ReaderGalleryMaxPixelSize
        image = withContext(if (thumbnail) thumbnailDispatcher else Dispatchers.IO) {
            book.readResource(path)?.decodeReaderGalleryBitmap(maxSize)?.asImageBitmap()
        }
    }
    Box(modifier) {
        image?.let { bitmap ->
            Image(
                bitmap = bitmap,
                contentDescription = if (thumbnail) null else stringResource(R.string.reader_gallery_image),
                contentScale = if (thumbnail) ContentScale.Crop else ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

private fun ByteArray.decodeReaderGalleryBitmap(maxPixelSize: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(this, 0, size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sampleSize = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sampleSize > maxPixelSize * 2) {
        sampleSize *= 2
    }
    val decoded = BitmapFactory.decodeByteArray(
        this,
        0,
        size,
        BitmapFactory.Options().apply { inSampleSize = sampleSize },
    ) ?: return null
    val longestEdge = maxOf(decoded.width, decoded.height)
    if (longestEdge <= maxPixelSize) return decoded
    val scale = maxPixelSize.toFloat() / longestEdge.toFloat()
    val scaled = decoded.scale(
        (decoded.width * scale).toInt().coerceAtLeast(1),
        (decoded.height * scale).toInt().coerceAtLeast(1),
        true,
    )
    if (scaled !== decoded) decoded.recycle()
    return scaled
}
