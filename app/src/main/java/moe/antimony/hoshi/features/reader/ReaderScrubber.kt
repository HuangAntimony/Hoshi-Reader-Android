package moe.antimony.hoshi.features.reader

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import java.util.TreeMap
import moe.antimony.hoshi.epub.EpubBook
import moe.antimony.hoshi.epub.EpubTocItem
import moe.antimony.hoshi.epub.tocCharacterStart

internal val ReaderScrubberTouchHeight = 44.dp
internal const val ReaderScrubberTrackTag = "readerScrubberTrack"
private const val HoldToScrubMillis = 100L

internal data class ReaderScrubPreview(
    val title: String,
    val progress: String,
)

internal class ReaderScrubIndex(private val book: EpubBook) {
    val totalCharacters get() = book.bookInfo.characterCount
    private data class ChapterTitle(val spineIndex: Int, val label: String)

    private val chapterTitles = TreeMap<Int, ChapterTitle>()

    init {
        fun visit(item: EpubTocItem) {
            if (item.href != null && item.label.isNotBlank()) indexTitle(item.href, item.label)
            item.children.forEach(::visit)
        }
        book.toc.forEach(::visit)
    }

    private fun indexTitle(href: String, label: String) {
        val spine = book.tocHrefIndex.chapterIndex(href) ?: return
        val info = book.bookInfo.chapterInfo[book.chapters[spine].href] ?: return
        val fragment = href.substringAfter('#', "").ifBlank { null }
        val start = book.tocCharacterStart(spine, fragment) ?: return
        if (start >= totalCharacters) return
        // An end anchor in a text file belongs to the preceding text. A zero-text title page
        // introduces the following text at this same offset.
        if (info.chapterCount > 0 && start == info.currentTotal + info.chapterCount) return
        val existing = chapterTitles[start]
        if (existing == null || spine > existing.spineIndex) chapterTitles[start] = ChapterTitle(spine, label)
    }

    fun positionAt(character: Int): ReaderChapterPosition = book.chapterPositionForCharacter(character)

    fun previewAt(
        character: Int,
        settings: ReaderSettings,
        progressDisplay: ReaderProgressDisplay,
        pageCounts: ReaderPageCounts,
    ): ReaderScrubPreview? {
        if (character !in 0 until totalCharacters) return null
        val position = positionAt(character)
        val pages = pageCounts.index?.takeIf { settings.usesPageCounts }?.let { index ->
            index.pageAt(character, position.index, preferSpineStart = position.progress == 0.0) to index.totalPages
        }
        return ReaderScrubPreview(
            title = chapterTitles.floorEntry(character)?.value?.label.orEmpty(),
            progress = readerProgressLine(character, totalCharacters, settings, progressDisplay, pages,
                pageCountsFailed = pageCounts.failed, full = true),
        )
    }
}

internal fun readerScrubCharacter(
    origin: Int,
    deltaPx: Float,
    trackWidthPx: Float,
    totalCharacters: Int,
    verticalWriting: Boolean,
): Int {
    val direction = if (verticalWriting) -1 else 1
    val delta = direction * deltaPx.toDouble() * totalCharacters / trackWidthPx
    return (origin + delta).toInt().coerceIn(0, totalCharacters - 1)
}

@Composable
internal fun ReaderScrubber(
    index: ReaderScrubIndex,
    origin: ReaderChapterPosition,
    originCharacter: Int,
    restoreEpoch: Int,
    settings: ReaderSettings,
    progressDisplay: ReaderProgressDisplay,
    pageCounts: ReaderPageCounts,
    colors: ReaderChromeColors,
    enabled: Boolean,
    onInput: () -> Unit,
    onJump: (ReaderChapterPosition) -> Unit,
    trackOffset: Dp = 0.dp,
) {
    if (index.totalCharacters <= 0) return
    val vertical = settings.verticalWriting
    var previewCharacter by remember(index, origin, restoreEpoch, vertical, enabled) { mutableStateOf<Int?>(null) }
    val preview = previewCharacter?.let { index.previewAt(it, settings, progressDisplay, pageCounts) }
    val currentOnInput by rememberUpdatedState(onInput)
    val currentOnJump by rememberUpdatedState(onJump)
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val restingWidth = minOf(maxWidth, 180.dp)
        val expandedWidth = minOf(maxWidth, 480.dp)
        val expandedWidthPx = with(LocalDensity.current) { expandedWidth.toPx() }
        val trackWidth = if (preview != null) expandedWidth else restingWidth
        val trackHeight = if (preview != null) 8.dp else 5.dp
        val fill = (previewCharacter ?: originCharacter).toFloat() / index.totalCharacters
        val color = Color(colors.infoText)
        Box(
            Modifier.offset(y = trackOffset).width(trackWidth).height(trackHeight)
                .clip(CircleShape).background(color.copy(alpha = 0.25f)),
            contentAlignment = if (vertical) AbsoluteAlignment.CenterRight else AbsoluteAlignment.CenterLeft,
        ) {
            Box(Modifier.fillMaxWidth(fill.coerceIn(0f, 1f)).fillMaxHeight().background(color))
        }
        if (enabled && expandedWidthPx > 0f) {
            Box(
                Modifier.width(restingWidth).fillMaxHeight().testTag(ReaderScrubberTrackTag)
                    .pointerInput(index, origin, restoreEpoch, vertical, expandedWidthPx, originCharacter) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            var heldAt = down.position
                            val releasedBeforeHold = withTimeoutOrNull(HoldToScrubMillis) {
                                while (true) {
                                    val change = awaitPointerEvent().changes.singleOrNull()
                                    if (change == null || change.id != down.id || !change.pressed || change.isConsumed ||
                                        (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                                    ) break
                                    heldAt = change.position
                                }
                                true
                            }
                            if (releasedBeforeHold == true) return@awaitEachGesture

                            val startCharacter = originCharacter.coerceIn(0, index.totalCharacters - 1)
                            currentOnInput()
                            previewCharacter = startCharacter
                            try {
                                while (true) {
                                    val change = awaitPointerEvent().changes.singleOrNull() ?: break
                                    if (change.id != down.id || change.isConsumed) break
                                    val character = readerScrubCharacter(
                                        originCharacter, change.position.x - heldAt.x, expandedWidthPx, index.totalCharacters, vertical,
                                    )
                                    change.consume()
                                    if (!change.pressed) {
                                        if (character != startCharacter) {
                                            currentOnJump(index.positionAt(character))
                                        }
                                        break
                                    }
                                    if (change.position != change.previousPosition) currentOnInput()
                                    previewCharacter = character
                                }
                            } finally {
                                previewCharacter = null
                            }
                        }
                    },
            )
        }
        if (preview != null) ReaderScrubberPreview(preview, colors)
    }
}

@Composable
private fun ReaderScrubberPreview(preview: ReaderScrubPreview, colors: ReaderChromeColors) {
    Popup(
        popupPositionProvider = ScrubberPreviewPosition,
        properties = PopupProperties(focusable = false, dismissOnClickOutside = false),
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 300.dp),
            shape = RoundedCornerShape(14.dp),
            color = Color(colors.menuContainer),
            contentColor = Color(colors.infoText),
            border = BorderStroke(readerBubbleBorderWidthDp(colors).dp, Color(colors.menuBorder)),
        ) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (preview.title.isNotBlank()) {
                    Text(preview.title, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(preview.progress, style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
        }
    }
}

private object ScrubberPreviewPosition : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset = IntOffset(
        x = (anchorBounds.center.x - popupContentSize.width / 2)
            .coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)),
        y = (anchorBounds.top - popupContentSize.height).coerceAtLeast(0),
    )
}
