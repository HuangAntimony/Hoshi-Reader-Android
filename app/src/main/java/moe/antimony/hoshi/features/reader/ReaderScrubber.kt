package moe.antimony.hoshi.features.reader

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import java.util.TreeMap
import kotlin.math.roundToInt
import moe.antimony.hoshi.epub.EpubBook
import moe.antimony.hoshi.epub.EpubTocItem
import moe.antimony.hoshi.epub.tocCharacterStart

internal val ReaderScrubberTouchHeight = 44.dp
internal val ReaderScrubberExpandedHeight = 12.dp
internal val ReaderScrubberInfoGap = 3.dp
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
    private var openingEntry: ChapterTitle? = null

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
        if (start == 0 && openingEntry == null) openingEntry = ChapterTitle(spine, label)
        if (start >= totalCharacters) return
        // An end anchor in a text file belongs to the preceding text. A zero-text title page
        // introduces the following text at this same offset.
        if (info.chapterCount > 0 && start == info.currentTotal + info.chapterCount) return
        val existing = chapterTitles[start]
        if (existing == null || spine > existing.spineIndex) chapterTitles[start] = ChapterTitle(spine, label)
    }

    fun positionAt(character: Int): ReaderChapterPosition {
        if (character == 0) openingEntry?.let { return ReaderChapterPosition(it.spineIndex, 0.0) }
        return book.chapterPositionForCharacter(character)
    }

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
            title = if (character == 0) openingEntry?.label.orEmpty() else chapterTitles.floorEntry(character)?.value?.label.orEmpty(),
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
    bottomInfo: (@Composable () -> Unit)? = null,
    onExpandedChange: (Boolean) -> Unit = {},
) {
    if (index.totalCharacters <= 0) return
    val vertical = settings.verticalWriting
    var previewCharacter by remember(index, origin, restoreEpoch, vertical, enabled) { mutableStateOf<Int?>(null) }
    val preview = previewCharacter?.let { index.previewAt(it, settings, progressDisplay, pageCounts) }
    val currentOnInput by rememberUpdatedState(onInput)
    val currentOnJump by rememberUpdatedState(onJump)
    val currentOnExpandedChange by rememberUpdatedState(onExpandedChange)
    val haptics = LocalHapticFeedback.current
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val sideInset = (readerBottomChromeMetrics(settings.bottomSafeAreaDp).buttonSizeDp + 8).dp
        val restingWidth = minOf((maxWidth - sideInset * 2).coerceAtLeast(0.dp), 180.dp)
        val expandedWidth = minOf(maxWidth, 480.dp)
        val expandedWidthPx = with(LocalDensity.current) { expandedWidth.toPx() }
        val trackWidth = if (preview != null) expandedWidth else restingWidth
        val trackHeight = if (preview != null) ReaderScrubberExpandedHeight else 5.dp
        val fill = (previewCharacter ?: originCharacter).toFloat() / index.totalCharacters
        val eInk = settings.eInkMode
        val color = Color(if (eInk) colors.buttonContent else colors.infoText)
        val shape = if (eInk) RoundedCornerShape(2.dp) else CircleShape
        val trackBackground = if (eInk) Color(colors.menuContainer) else color.copy(alpha = 0.25f)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.width(trackWidth).height(trackHeight).testTag("readerScrubberVisualTrack")) {
                Box(
                    Modifier.fillMaxSize().clip(shape).background(trackBackground)
                        .then(if (eInk) Modifier.border(1.dp, color, shape) else Modifier),
                    contentAlignment = if (vertical) AbsoluteAlignment.CenterRight else AbsoluteAlignment.CenterLeft,
                ) {
                    Box(Modifier.fillMaxWidth(fill.coerceIn(0f, 1f)).fillMaxHeight().background(color))
                }
                if (preview != null) {
                    val trackPx = with(LocalDensity.current) { trackWidth.roundToPx() }
                    val filledPx = (trackPx * fill).roundToInt().coerceIn(0, trackPx)
                    val tipX = if (vertical) trackPx - filledPx else filledPx
                    ReaderScrubberPreview(preview, colors, trackPx, tipX, eInk)
                }
            }
            if (bottomInfo != null) {
                Spacer(Modifier.height(ReaderScrubberInfoGap))
                // Keep the track anchored while the preview temporarily hides the measured labels.
                Box(Modifier.layout { measurable, constraints ->
                    val labels = measurable.measure(constraints)
                    layout(labels.width, labels.height) {
                        if (preview == null) labels.place(0, 0)
                    }
                }) { bottomInfo() }
            }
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
                            val reportExpansion = currentOnExpandedChange
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            currentOnInput()
                            previewCharacter = startCharacter
                            try {
                                reportExpansion(true)
                                while (true) {
                                    val change = awaitPointerEvent().changes.singleOrNull() ?: break
                                    if (change.id != down.id || change.isConsumed) break
                                    change.consume()
                                    if (!change.pressed) {
                                        val target = previewCharacter
                                        if (target != null && target != startCharacter) {
                                            currentOnJump(index.positionAt(target))
                                        }
                                        break
                                    }
                                    val dx = change.position.x - heldAt.x
                                    val slop = viewConfiguration.touchSlop
                                    val drag = when {
                                        dx > slop -> dx - slop
                                        dx < -slop -> dx + slop
                                        else -> 0f
                                    }
                                    val character = readerScrubCharacter(
                                        startCharacter, drag, expandedWidthPx, index.totalCharacters, vertical,
                                    )
                                    if (change.position != change.previousPosition) currentOnInput()
                                    previewCharacter = character
                                }
                            } finally {
                                previewCharacter = null
                                reportExpansion(false)
                            }
                        }
                    },
            )
        }
    }
}

@Composable
private fun ReaderScrubberPreview(
    preview: ReaderScrubPreview,
    colors: ReaderChromeColors,
    trackWidthPx: Int,
    tipX: Int,
    eInk: Boolean,
) {
    Surface(
        // Place the preview above the track during its own layout pass, including on chapter changes.
        modifier = Modifier.layout { measurable, constraints ->
            val maxWidth = minOf(216.dp.roundToPx(), (trackWidthPx * 0.7f).roundToInt())
            val bubble = measurable.measure(Constraints(maxWidth = maxWidth))
            layout(constraints.maxWidth, constraints.maxHeight) {
                bubble.place(scrubBubbleLeft(tipX, trackWidthPx, bubble.width), -bubble.height)
            }
        },
        shape = remember(tipX, trackWidthPx, eInk) { ScrubBubbleShape(tipX, trackWidthPx, eInk) },
        color = Color(colors.menuContainer),
        contentColor = Color(colors.menuContent),
        border = BorderStroke(if (eInk) 1.dp else readerBubbleBorderWidthDp(colors).dp, Color(colors.menuBorder)),
    ) {
        Column(
            Modifier.padding(start = 12.dp, end = 12.dp, top = 7.dp, bottom = 7.dp + ScrubCaretHeight),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (preview.title.isNotBlank()) {
                Text(preview.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(preview.progress, color = Color(colors.infoText), style = MaterialTheme.typography.labelMedium)
        }
    }
}

private val ScrubCaretHeight = 7.dp

private fun scrubBubbleLeft(tipX: Int, trackWidth: Int, bubbleWidth: Int) =
    (tipX - bubbleWidth / 2).coerceIn(0, trackWidth - bubbleWidth)

private class ScrubBubbleShape(private val tipX: Int, private val trackWidth: Int, private val eInk: Boolean) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline = with(density) {
        val bodyHeight = size.height - ScrubCaretHeight.toPx()
        val radius = minOf((if (eInk) 4.dp else 12.dp).toPx(), size.width / 4, bodyHeight / 2)
        val halfBase = minOf(7.dp.toPx(), size.width / 2 - radius)
        val tip = (tipX - scrubBubbleLeft(tipX, trackWidth, size.width.roundToInt())).toFloat()
        val base = tip.coerceIn(radius + halfBase, size.width - radius - halfBase)
        val body = Path().apply {
            addRoundRect(RoundRect(0f, 0f, size.width, bodyHeight, CornerRadius(radius)))
        }
        val caret = Path().apply {
            moveTo(base - halfBase, bodyHeight - 1f)
            lineTo(tip, size.height)
            lineTo(base + halfBase, bodyHeight - 1f)
            close()
        }
        Outline.Generic(Path.combine(PathOperation.Union, body, caret))
    }
}
